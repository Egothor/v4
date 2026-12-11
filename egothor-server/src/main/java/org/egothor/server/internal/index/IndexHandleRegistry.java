/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

package org.egothor.server.internal.index;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Single-process runtime registry of open resident kernel handles.
 */
final class IndexHandleRegistry implements AutoCloseable {

    private final ConcurrentHashMap<String, HandleEntry> handles;

    IndexHandleRegistry() {
        this.handles = new ConcurrentHashMap<>();
    }

    void register(final String indexId, final IndexRuntimeHandle kernel, final Instant now) {
        final String validated = IndexValidation.validateIndexId(indexId);
        final HandleEntry previous = handles.putIfAbsent(
                validated,
                new HandleEntry(Objects.requireNonNull(kernel, "kernel"), Objects.requireNonNull(now, "now")));
        if (previous != null) {
            throw new IndexLifecycleException("Index is already open.");
        }
    }

    IndexRuntimeHandle remove(final String indexId) {
        final HandleEntry removed = handles.remove(IndexValidation.validateIndexId(indexId));
        return removed == null ? null : removed.handle();
    }

    void closeAndRemove(final String indexId) {
        final String validated = IndexValidation.validateIndexId(indexId);
        final HandleEntry entry = handles.get(validated);
        if (entry == null) {
            return;
        }
        entry.closeIfInactive();
        handles.remove(validated, entry);
    }

    void removeAndCloseForDeletion(final String indexId) {
        final String validated = IndexValidation.validateIndexId(indexId);
        final HandleEntry entry = handles.remove(validated);
        if (entry != null) {
            entry.closeForRemoval();
        }
    }

    boolean isOpen(final String indexId) {
        return handles.containsKey(IndexValidation.validateIndexId(indexId));
    }

    int openCount() {
        return handles.size();
    }

    IndexRuntimeHandleLease acquire(final String indexId, final Instant now) {
        final HandleEntry entry = handles.get(IndexValidation.validateIndexId(indexId));
        if (entry == null) {
            return null;
        }
        return entry.acquire(Objects.requireNonNull(now, "now"));
    }

    boolean markUsed(final String indexId, final Instant now) {
        final HandleEntry entry = handles.get(IndexValidation.validateIndexId(indexId));
        if (entry == null) {
            return false;
        }
        return entry.markUsed(Objects.requireNonNull(now, "now"));
    }

    IndexRuntimeIdleCloseResult closeIfIdle(
            final String indexId,
            final Instant now,
            final Duration timeout) {
        final String validated = IndexValidation.validateIndexId(indexId);
        final HandleEntry entry = handles.get(validated);
        if (entry == null) {
            return IndexRuntimeIdleCloseResult.missing();
        }
        final IndexRuntimeIdleCloseResult result = entry.closeIfIdle(now, timeout);
        if (result.outcome() == IndexRuntimeIdleCloseOutcome.CLOSED) {
            handles.remove(validated, entry);
        }
        return result;
    }

    List<String> listOpen() {
        final ArrayList<String> ids = new ArrayList<>(handles.keySet());
        ids.sort(Comparator.naturalOrder());
        return List.copyOf(ids);
    }

    @Override
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public void close() {
        final ArrayList<HandleEntry> entries = new ArrayList<>(handles.values());
        handles.clear();
        RuntimeException failure = null;
        for (final HandleEntry entry : entries) {
            try {
                entry.closeForRemoval();
            } catch (final RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private static final class HandleEntry {

        private final IndexRuntimeHandle handle;
        private final ReentrantLock lock;
        private Instant lastUsedAt;
        private int activeOperations;
        private boolean closing;

        HandleEntry(final IndexRuntimeHandle handle, final Instant now) {
            this.handle = handle;
            this.lock = new ReentrantLock();
            this.lastUsedAt = now;
        }

        IndexRuntimeHandle handle() {
            return handle;
        }

        IndexRuntimeHandleLease acquire(final Instant now) {
            lock.lock();
            try {
                if (closing) {
                    return null;
                }
                activeOperations = Math.addExact(activeOperations, 1);
                lastUsedAt = now;
            } finally {
                lock.unlock();
            }
            return new IndexRuntimeHandleLease(handle, this::release);
        }

        boolean markUsed(final Instant now) {
            lock.lock();
            try {
                if (closing) {
                    return false;
                }
                lastUsedAt = now;
                return true;
            } finally {
                lock.unlock();
            }
        }

        void closeIfInactive() {
            lock.lock();
            try {
                if (activeOperations > 0) {
                    throw new IndexLifecycleException("Index runtime handle has active operations.");
                }
                markClosing();
            } finally {
                lock.unlock();
            }
            boolean success = false;
            try {
                handle.close();
                success = true;
            } finally {
                if (!success) {
                    lock.lock();
                    try {
                        markOpen();
                    } finally {
                        lock.unlock();
                    }
                }
            }
        }

        void closeForRemoval() {
            lock.lock();
            try {
                markClosing();
            } finally {
                lock.unlock();
            }
            handle.close();
        }

        IndexRuntimeIdleCloseResult closeIfIdle(final Instant now, final Duration timeout) {
            Objects.requireNonNull(now, "now");
            Objects.requireNonNull(timeout, "timeout");
            final Duration idleDuration;
            lock.lock();
            try {
                if (activeOperations > 0) {
                    return IndexRuntimeIdleCloseResult.active();
                }
                if (closing) {
                    return IndexRuntimeIdleCloseResult.lifecycle();
                }
                idleDuration = Duration.between(lastUsedAt, now);
                if (idleDuration.compareTo(timeout) < 0) {
                    return IndexRuntimeIdleCloseResult.notIdle(idleDuration);
                }
                markClosing();
            } finally {
                lock.unlock();
            }
            boolean success = false;
            try {
                handle.close();
                success = true;
                return IndexRuntimeIdleCloseResult.closed(idleDuration);
            } finally {
                if (!success) {
                    lock.lock();
                    try {
                        markOpen();
                    } finally {
                        lock.unlock();
                    }
                }
            }
        }

        private void release() {
            lock.lock();
            try {
                if (activeOperations == 0) {
                    throw new IndexLifecycleException("Index runtime handle active operation count underflow.");
                }
                activeOperations--;
            } finally {
                lock.unlock();
            }
        }

        private void markClosing() {
            closing = true;
        }

        private void markOpen() {
            closing = false;
        }
    }
}

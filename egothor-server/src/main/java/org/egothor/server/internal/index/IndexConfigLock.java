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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Coordinates independent search readers and exclusive index configuration changes.
 *
 * <p>All same-JVM readers of one canonical lock path share a single OS shared file lock. Their
 * queries do not hold the admission mutex and may execute concurrently. A writer obtains local
 * exclusivity before opening a channel or requesting an OS exclusive lock. This prevents closing
 * a second channel from invalidating another same-JVM file lock on platforms with process-wide
 * file-lock release semantics. Lock files remain outside physical index directories and are never
 * unlinked, including across delete and recreate.</p>
 */
final class IndexConfigLock implements AutoCloseable {

    private static final ConcurrentHashMap<Path, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static final long FILE_RETRY_NANOS = TimeUnit.MILLISECONDS.toNanos(2L);

    private final Path path;
    private final Entry entry;
    private final boolean shared;
    private final AtomicBoolean closed = new AtomicBoolean();

    private IndexConfigLock(final Path path, final Entry entry, final boolean shared) {
        this.path = path;
        this.entry = entry;
        this.shared = shared;
    }

    /** Acquires an exclusive, fail-fast configuration or deletion lease. */
    static IndexConfigLock acquire(final Path lockFile) {
        final Path path = canonicalPath(lockFile);
        final Entry entry = register(path);
        boolean transition = false;
        boolean installed = false;
        try {
            entry.mutex.lock();
            try {
                if (entry.readers != 0 || entry.writer || entry.transition || entry.poisoned) {
                    throw unavailable();
                }
                entry.transition = true;
                transition = true;
            } finally {
                entry.mutex.unlock();
            }
            final OwnedLock owned = openLock(path, false, 0L, 0L);
            install(entry, owned, false);
            transition = false;
            installed = true;
            return new IndexConfigLock(path, entry, false);
        } catch (final UncertainLockReleaseException exception) {
            poison(entry);
            transition = false;
            throw exception;
        } finally {
            if (transition) {
                clearTransition(entry);
            }
            if (!installed) {
                unregister(path, entry);
            }
        }
    }

    /**
     * Acquires a shared search lease without serializing concurrent queries.
     *
     * @param lockFile stable detached per-index lock file
     * @param maximumWait total bound for local admission and cross-process file locking
     * @return shared search lease, closed after the query or materialization
     */
    @SuppressWarnings("PMD.DoNotUseThreads") // Interruption must be observed during bounded file-lock admission.
    static IndexConfigLock acquireShared(final Path lockFile, final Duration maximumWait) {
        Objects.requireNonNull(maximumWait, "maximumWait");
        final long waitNanos = maximumWait.toNanos();
        if (waitNanos <= 0L) {
            throw new IllegalArgumentException("Search lock wait must be positive.");
        }
        final long started = System.nanoTime();
        final Path path = canonicalPath(lockFile);
        final Entry entry = register(path);
        boolean transition = false;
        boolean installed = false;
        try {
            entry.mutex.lockInterruptibly();
            try {
                while (entry.writer || entry.transition) {
                    if (entry.poisoned) {
                        throw unavailable();
                    }
                    final long remaining = remaining(started, waitNanos);
                    if (remaining == 0L) {
                        throw unavailable();
                    }
                    entry.available.awaitNanos(remaining);
                }
                if (entry.poisoned) {
                    throw unavailable();
                }
                if (entry.readers > 0) {
                    entry.readers += 1;
                    installed = true;
                    return new IndexConfigLock(path, entry, true);
                }
                entry.transition = true;
                transition = true;
            } finally {
                entry.mutex.unlock();
            }
            final OwnedLock owned = openLock(path, true, started, waitNanos);
            install(entry, owned, true);
            transition = false;
            installed = true;
            return new IndexConfigLock(path, entry, true);
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IndexLifecycleException("Search lock wait was interrupted.", exception);
        } catch (final UncertainLockReleaseException exception) {
            poison(entry);
            transition = false;
            throw exception;
        } finally {
            if (transition) {
                clearTransition(entry);
            }
            if (!installed) {
                unregister(path, entry);
            }
        }
    }

    private static Path canonicalPath(final Path lockFile) {
        Objects.requireNonNull(lockFile, "lockFile");
        try {
            final Path absolute = lockFile.toAbsolutePath().normalize();
            Files.createDirectories(absolute.getParent());
            if (Files.isSymbolicLink(absolute)) {
                throw new IndexLifecycleException("Index configuration lock path is not a regular path.");
            }
            return absolute.getParent().toRealPath().resolve(absolute.getFileName());
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to prepare index configuration lock path.", exception);
        }
    }

    private static Entry register(final Path path) {
        return ENTRIES.compute(path, (ignored, current) -> {
            final Entry selected = current == null ? new Entry() : current;
            selected.users += 1;
            return selected;
        });
    }

    @SuppressWarnings("PMD.CompareObjectsWithEquals") // The map must still contain this exact coordinator instance.
    private static void unregister(final Path path, final Entry entry) {
        ENTRIES.computeIfPresent(path, (ignored, current) -> {
            if (current != entry) {
                throw new IllegalStateException("Index lock coordinator changed during use.");
            }
            current.users -= 1;
            return current.users == 0 && !current.poisoned ? null : current;
        });
    }

    @SuppressWarnings("PMD.DoNotUseThreads") // A bounded OS-lock retry must honor thread interruption.
    private static OwnedLock openLock(
            final Path path,
            final boolean shared,
            final long started,
            final long waitNanos) {
        FileChannel channel = null;
        FileLock lock = null;
        boolean success = false;
        try {
            channel = FileChannel.open(path,
                    StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
            lock = channel.tryLock(0L, Long.MAX_VALUE, shared);
            while (lock == null && shared && remaining(started, waitNanos) > 0L) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new IndexLifecycleException("Search lock wait was interrupted.");
                }
                LockSupport.parkNanos(Math.min(FILE_RETRY_NANOS, remaining(started, waitNanos)));
                lock = channel.tryLock(0L, Long.MAX_VALUE, true);
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new IndexLifecycleException("Search lock wait was interrupted.");
            }
            if (lock == null) {
                throw unavailable();
            }
            if (shared && !lock.isShared()) {
                throw new IndexLifecycleException("Shared index search locks are unavailable.");
            }
            success = true;
            return new OwnedLock(channel, lock);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to acquire index configuration lock.", exception);
        } finally {
            if (!success) {
                releasePartial(lock, channel);
            }
        }
    }

    private static void releasePartial(final FileLock lock, final FileChannel channel) {
        IOException failure = null;
        if (lock != null) {
            try {
                lock.release();
            } catch (final IOException exception) {
                failure = exception;
            }
        }
        if (channel != null) {
            try {
                channel.close();
            } catch (final IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null) {
            throw new UncertainLockReleaseException(failure);
        }
    }

    private static void install(final Entry entry, final OwnedLock owned, final boolean shared) {
        entry.mutex.lock();
        try {
            entry.owned = owned;
            entry.readers = shared ? 1 : 0;
            entry.writer = !shared;
            entry.transition = false;
            entry.available.signalAll();
        } finally {
            entry.mutex.unlock();
        }
    }

    private static void clearTransition(final Entry entry) {
        entry.mutex.lock();
        try {
            if (!entry.poisoned) {
                entry.transition = false;
                entry.available.signalAll();
            }
        } finally {
            entry.mutex.unlock();
        }
    }

    private static void poison(final Entry entry) {
        entry.mutex.lock();
        try {
            entry.poisoned = true;
            entry.transition = true;
            entry.available.signalAll();
        } finally {
            entry.mutex.unlock();
        }
    }

    private static long remaining(final long started, final long limit) {
        return Math.max(0L, limit - (System.nanoTime() - started));
    }

    private static IndexLifecycleException unavailable() {
        return new IndexLifecycleException("Index configuration lock is not available.");
    }

    @Override
    @SuppressWarnings("PMD.NullAssignment") // The last lease must release its channel and lock references.
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        OwnedLock release = null;
        entry.mutex.lock();
        try {
            if (shared) {
                entry.readers -= 1;
                if (entry.readers == 0) {
                    entry.transition = true;
                    release = entry.owned;
                }
            } else {
                entry.writer = false;
                entry.transition = true;
                release = entry.owned;
            }
        } finally {
            entry.mutex.unlock();
        }
        boolean released = false;
        try {
            if (release != null) {
                releasePartial(release.lock(), release.channel());
            }
            released = true;
        } finally {
            if (release != null) {
                entry.mutex.lock();
                try {
                    if (released) {
                        entry.owned = null;
                        entry.transition = false;
                    } else {
                        entry.poisoned = true;
                        entry.transition = true;
                    }
                    entry.available.signalAll();
                } finally {
                    entry.mutex.unlock();
                }
            }
            unregister(path, entry);
        }
    }

    private record OwnedLock(FileChannel channel, FileLock lock) {
    }

    private static final class UncertainLockReleaseException extends UncheckedIOException {

        private static final long serialVersionUID = 1L;

        private UncertainLockReleaseException(final IOException cause) {
            super("Failed to release index configuration lock.", cause);
        }
    }

    private static final class Entry {
        private final ReentrantLock mutex = new ReentrantLock();
        private final Condition available = mutex.newCondition();
        private int users;
        private int readers;
        private boolean writer;
        private boolean transition;
        private boolean poisoned;
        private OwnedLock owned;
    }
}

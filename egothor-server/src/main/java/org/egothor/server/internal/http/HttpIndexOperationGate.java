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

package org.egothor.server.internal.http;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

final class HttpIndexOperationGate {

    private final Map<String, IndexState> states;
    private final ReentrantLock lock;
    private final Condition drained;
    private final int maxActiveOperationsPerIndex;

    HttpIndexOperationGate() {
        this(HttpTransportLimits.defaults().maxActiveOperationsPerIndex());
    }

    HttpIndexOperationGate(final int maxActiveOperationsPerIndex) {
        if (maxActiveOperationsPerIndex < 1) {
            throw new IllegalArgumentException("maxActiveOperationsPerIndex must be positive.");
        }
        this.states = new HashMap<>();
        this.lock = new ReentrantLock();
        this.drained = lock.newCondition();
        this.maxActiveOperationsPerIndex = maxActiveOperationsPerIndex;
    }

    OperationLease beginRead(final String indexId) {
        lock.lock();
        try {
            final IndexState state = state(indexId);
            if (state.draining || state.active >= maxActiveOperationsPerIndex) {
                return OperationLease.rejected();
            }
            state.active++;
            return OperationLease.accepted(this, indexId, false);
        } finally {
            lock.unlock();
        }
    }

    OperationLease beginWrite(final String indexId) {
        lock.lock();
        try {
            final IndexState state = state(indexId);
            if (state.draining || state.writerActive || state.active >= maxActiveOperationsPerIndex) {
                return OperationLease.rejected();
            }
            state.active++;
            state.writerActive = true;
            return OperationLease.accepted(this, indexId, true);
        } finally {
            lock.unlock();
        }
    }

    DrainLease beginDrain(final String indexId, final Duration timeout) throws InterruptedException {
        lock.lock();
        try {
            final IndexState state = state(indexId);
            state.draining = true;
            long remainingNanos = Objects.requireNonNull(timeout, "timeout").toNanos();
            final long deadline = System.nanoTime() + remainingNanos;
            while (state.active > 0) {
                if (remainingNanos <= 0L) {
                    state.draining = false;
                    return DrainLease.rejected();
                }
                remainingNanos = drained.awaitNanos(remainingNanos);
                if (remainingNanos <= 0L) {
                    remainingNanos = deadline - System.nanoTime();
                }
            }
            return DrainLease.accepted(this, indexId);
        } finally {
            lock.unlock();
        }
    }

    private void endOperation(final String indexId, final boolean writer) {
        lock.lock();
        try {
            final IndexState state = state(indexId);
            state.active--;
            if (writer) {
                state.writerActive = false;
            }
            drained.signalAll();
        } finally {
            lock.unlock();
        }
    }

    private void endDrain(final String indexId) {
        lock.lock();
        try {
            final IndexState state = state(indexId);
            state.draining = false;
            drained.signalAll();
        } finally {
            lock.unlock();
        }
    }

    private IndexState state(final String indexId) {
        return states.computeIfAbsent(Objects.requireNonNull(indexId, "indexId"), ignored -> new IndexState());
    }

    static final class OperationLease implements AutoCloseable {

        private final HttpIndexOperationGate owner;
        private final String indexId;
        private final boolean writer;
        private final boolean accepted;
        private boolean closed;

        private OperationLease(
                final HttpIndexOperationGate owner,
                final String indexId,
                final boolean writer,
                final boolean accepted) {
            this.owner = owner;
            this.indexId = indexId;
            this.writer = writer;
            this.accepted = accepted;
        }

        static OperationLease accepted(final HttpIndexOperationGate owner, final String indexId, final boolean writer) {
            return new OperationLease(owner, indexId, writer, true);
        }

        static OperationLease rejected() {
            return new OperationLease(null, "", false, false);
        }

        boolean accepted() {
            return accepted;
        }

        @Override
        public void close() {
            if (accepted && !closed) {
                closed = true;
                owner.endOperation(indexId, writer);
            }
        }
    }

    static final class DrainLease implements AutoCloseable {

        private final HttpIndexOperationGate owner;
        private final String indexId;
        private final boolean accepted;
        private boolean closed;

        private DrainLease(final HttpIndexOperationGate owner, final String indexId, final boolean accepted) {
            this.owner = owner;
            this.indexId = indexId;
            this.accepted = accepted;
        }

        static DrainLease accepted(final HttpIndexOperationGate owner, final String indexId) {
            return new DrainLease(owner, indexId, true);
        }

        static DrainLease rejected() {
            return new DrainLease(null, "", false);
        }

        boolean accepted() {
            return accepted;
        }

        @Override
        public void close() {
            if (accepted && !closed) {
                closed = true;
                owner.endDrain(indexId);
            }
        }
    }

    private static final class IndexState {

        private int active;
        private boolean writerActive;
        private boolean draining;
    }
}

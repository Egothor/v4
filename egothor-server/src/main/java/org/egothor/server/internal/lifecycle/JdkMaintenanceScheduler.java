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

package org.egothor.server.internal.lifecycle;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

@SuppressWarnings("PMD.DoNotUseThreads")
final class JdkMaintenanceScheduler implements MaintenanceScheduler {

    private final ScheduledExecutorService executor;
    private final List<ScheduledFuture<?>> futures;
    private final AtomicBoolean stopped;
    private final ReentrantLock futuresLock;

    JdkMaintenanceScheduler(final ThreadFactory threadFactory) {
        this.executor = Executors.newSingleThreadScheduledExecutor(Objects.requireNonNull(threadFactory, "threadFactory"));
        this.futures = new ArrayList<>();
        this.stopped = new AtomicBoolean();
        this.futuresLock = new ReentrantLock();
    }

    @Override
    public void scheduleAtFixedRate(
            final String taskName,
            final Runnable command,
            final Duration interval) {
        Objects.requireNonNull(taskName, "taskName");
        Objects.requireNonNull(command, "command");
        final long intervalMillis = validateInterval(interval).toMillis();
        if (stopped.get()) {
            throw new IllegalStateException("Maintenance scheduler is stopped.");
        }
        futuresLock.lock();
        try {
            futures.add(executor.scheduleAtFixedRate(
                    command,
                    intervalMillis,
                    intervalMillis,
                    TimeUnit.MILLISECONDS));
        } finally {
            futuresLock.unlock();
        }
    }

    @Override
    public void stop(final Duration timeout) {
        final long timeoutMillis = validateTimeout(timeout).toMillis();
        if (!stopped.compareAndSet(false, true)) {
            return;
        }
        futuresLock.lock();
        try {
            for (final ScheduledFuture<?> future : futures) {
                future.cancel(false);
            }
        } finally {
            futuresLock.unlock();
        }
        executor.shutdown();
        awaitStop(timeoutMillis);
    }

    private void awaitStop(final long timeoutMillis) {
        try {
            if (!executor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
                if (!executor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)) {
                    throw new IllegalStateException("Maintenance scheduler did not stop within the configured timeout.");
                }
            }
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
            throw new IllegalStateException("Interrupted while stopping maintenance scheduler.", exception);
        }
    }

    private static Duration validateInterval(final Duration interval) {
        final Duration validated = Objects.requireNonNull(interval, "interval");
        if (validated.isZero() || validated.isNegative()) {
            throw new IllegalArgumentException("Maintenance task interval must be positive.");
        }
        if (validated.toMillis() <= 0L) {
            throw new IllegalArgumentException("Maintenance task interval must be at least one millisecond.");
        }
        return validated;
    }

    private static Duration validateTimeout(final Duration timeout) {
        final Duration validated = Objects.requireNonNull(timeout, "timeout");
        if (validated.isZero() || validated.isNegative()) {
            throw new IllegalArgumentException("Maintenance scheduler stop timeout must be positive.");
        }
        if (validated.toMillis() <= 0L) {
            throw new IllegalArgumentException("Maintenance scheduler stop timeout must be at least one millisecond.");
        }
        return validated;
    }
}

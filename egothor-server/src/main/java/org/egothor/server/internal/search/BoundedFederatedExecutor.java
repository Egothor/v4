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

package org.egothor.server.internal.search;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Server-owned bounded worker pool for independent physical search branches.
 *
 * <p>Each request submits at most its configured per-request concurrency, consumes one completed
 * batch before submitting another, and drains all already submitted branches after a failure.
 * A branch owns and closes its own search lease. The completion queue therefore holds no more
 * than the per-request bound, while the shared pool has a bounded admission queue. A deadline is
 * soft: queued branches are skipped, no further result is disclosed, and running branches finish
 * safe cleanup. Closing the pool waits for all admitted tasks to finish before index runtime
 * shutdown.</p>
 */
@SuppressWarnings("PMD.DoNotUseThreads") // This class is the explicitly owned bounded worker pool.
final class BoundedFederatedExecutor implements AutoCloseable {

    private final ThreadPoolExecutor workers;
    private final int perRequestLimit;
    private final Clock clock;

    BoundedFederatedExecutor(
            final int globalActiveLimit,
            final int globalQueueLimit,
            final int perRequestLimit,
            final Clock clock) {
        if (globalActiveLimit < 1 || globalQueueLimit < 1 || perRequestLimit < 1
                || perRequestLimit > globalActiveLimit) {
            throw new IllegalArgumentException("Federated worker limits are invalid.");
        }
        this.clock = Objects.requireNonNull(clock, "clock");
        this.perRequestLimit = perRequestLimit;
        this.workers = new ThreadPoolExecutor(
                globalActiveLimit, globalActiveLimit, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(globalQueueLimit),
                new ThreadPoolExecutor.AbortPolicy());
    }

    @SuppressWarnings({"PMD.AvoidInstantiatingObjectsInLoops", "PMD.AvoidCatchingGenericException"})
    // One bounded task object per selected member; consumer failures discard the whole result.
    <T, R> boolean consume(
            final List<T> members,
            final Instant deadline,
            final Function<T, R> branch,
            final BiConsumer<T, R> consumer) {
        Objects.requireNonNull(members, "members");
        Objects.requireNonNull(deadline, "deadline");
        Objects.requireNonNull(branch, "branch");
        Objects.requireNonNull(consumer, "consumer");
        final CompletionService<Completed<T, R>> completions = new ExecutorCompletionService<>(workers);
        final ArrayList<BranchTask<T, R>> tasks = new ArrayList<>(Math.min(perRequestLimit, members.size()));
        int next = 0;
        int active = 0;
        boolean failed = false;
        boolean interrupted = false;
        boolean queuedCancelled = false;
        while (next < members.size() || active > 0) {
            while (!failed && next < members.size() && active < perRequestLimit) {
                if (!clock.instant().isBefore(deadline)) {
                    failed = true;
                    break;
                }
                final T member = members.get(next);
                final BranchTask<T, R> task = new BranchTask<>(member, branch, clock, deadline);
                try {
                    completions.submit(task);
                    tasks.add(task);
                    next++;
                    active++;
                } catch (final RejectedExecutionException exception) {
                    failed = true;
                    break;
                }
            }
            if (active == 0) {
                break;
            }
            if (failed && !queuedCancelled) {
                active -= cancelQueued(tasks);
                queuedCancelled = true;
                if (active == 0) {
                    break;
                }
            }
            final Future<Completed<T, R>> completed;
            try {
                if (failed) {
                    completed = completions.take();
                } else {
                    final Duration remaining = Duration.between(clock.instant(), deadline);
                    if (remaining.isNegative() || remaining.isZero()) {
                        failed = true;
                        continue;
                    }
                    completed = completions.poll(boundedNanos(remaining), TimeUnit.NANOSECONDS);
                }
            } catch (final InterruptedException exception) {
                interrupted = true;
                failed = true;
                continue;
            }
            if (completed == null) {
                failed = true;
                continue;
            }
            try {
                final Completed<T, R> result = completed.get();
                if (result.cancelledBeforeStart()) {
                    continue;
                }
                active--;
                if (result.value() == null) {
                    failed = true;
                } else if (!failed) {
                    consumer.accept(result.member(), result.value());
                }
            } catch (final InterruptedException exception) {
                active--;
                interrupted = true;
                failed = true;
            } catch (final ExecutionException | RuntimeException exception) {
                active--;
                failed = true;
            }
        }
        // A completed branch can race with caller interruption after the last blocking wait.
        final boolean interruptedOnExit = interrupted || Thread.currentThread().isInterrupted();
        if (interruptedOnExit) {
            Thread.currentThread().interrupt();
        }
        return !interruptedOnExit && !failed && next == members.size() && clock.instant().isBefore(deadline);
    }

    private static long boundedNanos(final Duration remaining) {
        try {
            return remaining.toNanos();
        } catch (final ArithmeticException exception) {
            return Long.MAX_VALUE;
        }
    }

    private static <T, R> int cancelQueued(final List<BranchTask<T, R>> tasks) {
        int cancelled = 0;
        for (final BranchTask<T, R> task : tasks) {
            if (task.cancelBeforeStart()) {
                cancelled++;
            }
        }
        return cancelled;
    }

    @Override
    public void close() {
        workers.close();
    }

    private record Completed<T, R>(T member, R value, boolean cancelledBeforeStart) {
    }

    private static final class BranchTask<T, R> implements Callable<Completed<T, R>> {

        private static final int QUEUED = 0;
        private static final int RUNNING = 1;
        private static final int COMPLETED = 2;
        private static final int CANCELLED = 3;

        private final T member;
        private final Function<T, R> branch;
        private final Clock clock;
        private final Instant deadline;
        private final AtomicInteger state = new AtomicInteger(QUEUED);

        private BranchTask(
                final T member,
                final Function<T, R> branch,
                final Clock clock,
                final Instant deadline) {
            this.member = member;
            this.branch = branch;
            this.clock = clock;
            this.deadline = deadline;
        }

        @Override
        public Completed<T, R> call() {
            if (!state.compareAndSet(QUEUED, RUNNING)) {
                return new Completed<>(member, null, true);
            }
            try {
                if (!clock.instant().isBefore(deadline)) {
                    return new Completed<>(member, null, false);
                }
                return new Completed<>(member, branch.apply(member), false);
            } finally {
                state.set(COMPLETED);
            }
        }

        private boolean cancelBeforeStart() {
            return state.compareAndSet(QUEUED, CANCELLED);
        }
    }
}

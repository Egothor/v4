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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

@SuppressWarnings("PMD.DoNotUseThreads") // Concurrency gate uses bounded test-owned executors and latches.
final class BoundedFederatedExecutorTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void consumesCompletedBatchesWithinGlobalAndRequestLimit() throws Exception {
        final CountDownLatch twoStarted = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();
        final ArrayList<Integer> consumed = new ArrayList<>();
        try (BoundedFederatedExecutor workers = new BoundedFederatedExecutor(2, 4, 2, CLOCK);
                ExecutorService caller = Executors.newSingleThreadExecutor()) {
            final Future<Boolean> result = caller.submit(() -> workers.consume(
                    List.of(1, 2, 3, 4), NOW.plusSeconds(60), member -> {
                        final int current = active.incrementAndGet();
                        peak.accumulateAndGet(current, Math::max);
                        twoStarted.countDown();
                        try {
                            release.await();
                        } catch (final InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            return null;
                        } finally {
                            active.decrementAndGet();
                        }
                        return member * 2;
                    }, (member, value) -> consumed.add(value)));
            assertTrue(twoStarted.await(5L, TimeUnit.SECONDS));
            assertEquals(2, peak.get());
            release.countDown();
            assertTrue(result.get(5L, TimeUnit.SECONDS));
            assertEquals(0, active.get());
            consumed.sort(Integer::compareTo);
            assertEquals(List.of(2, 4, 6, 8), consumed);
        }
    }

    @Test
    void branchFailureDrainsAlreadyStartedSiblingBeforeReturning() throws Exception {
        final CountDownLatch bothStarted = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger completed = new AtomicInteger();
        final ArrayList<Integer> consumed = new ArrayList<>();
        try (BoundedFederatedExecutor workers = new BoundedFederatedExecutor(2, 2, 2, CLOCK);
                ExecutorService caller = Executors.newSingleThreadExecutor()) {
            final Future<Boolean> result = caller.submit(() -> workers.consume(
                    List.of(1, 2), NOW.plusSeconds(60), member -> {
                        bothStarted.countDown();
                        try {
                            if (member == 2) {
                                release.await();
                            } else {
                                bothStarted.await();
                            }
                            return member == 1 ? null : member;
                        } catch (final InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            return null;
                        } finally {
                            completed.incrementAndGet();
                        }
                    }, (member, value) -> consumed.add(value)));
            assertTrue(bothStarted.await(5L, TimeUnit.SECONDS));
            release.countDown();
            assertFalse(result.get(5L, TimeUnit.SECONDS));
            assertEquals(2, completed.get());
            assertTrue(consumed.isEmpty() || consumed.equals(List.of(2)));
        }
    }

    @Test
    void expiredDeadlineStartsNoBranch() {
        final AtomicInteger called = new AtomicInteger();
        try (BoundedFederatedExecutor workers = new BoundedFederatedExecutor(1, 1, 1, CLOCK)) {
            assertFalse(workers.consume(List.of(1), NOW, member -> {
                called.incrementAndGet();
                return member;
            }, (member, value) -> {
            }));
            assertEquals(0, called.get());
        }
    }

    @Test
    void expirySkipsQueuedBranchAndDrainsRunningBranch() throws Exception {
        final MutableClock clock = new MutableClock(NOW);
        final CountDownLatch backgroundStarted = new CountDownLatch(1);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger calls = new AtomicInteger();
        final AtomicInteger completed = new AtomicInteger();
        try (BoundedFederatedExecutor workers = new BoundedFederatedExecutor(2, 2, 2, clock);
                ExecutorService caller = Executors.newFixedThreadPool(2)) {
            final Future<Boolean> background = caller.submit(() -> workers.consume(
                    List.of(99), NOW.plusSeconds(60), member -> {
                        backgroundStarted.countDown();
                        try {
                            release.await();
                            return member;
                        } catch (final InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            return null;
                        }
                    }, (member, value) -> {
                    }));
            assertTrue(backgroundStarted.await(5L, TimeUnit.SECONDS));
            final Future<Boolean> result = caller.submit(() -> workers.consume(
                    List.of(1, 2), NOW.plusSeconds(60), member -> {
                        calls.incrementAndGet();
                        started.countDown();
                        try {
                            release.await();
                            return member;
                        } catch (final InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            return null;
                        } finally {
                            completed.incrementAndGet();
                        }
                    }, (member, value) -> {
                    }));
            assertTrue(started.await(5L, TimeUnit.SECONDS));
            clock.set(NOW.plusSeconds(61));
            release.countDown();
            assertFalse(result.get(5L, TimeUnit.SECONDS));
            assertEquals(1, calls.get());
            assertEquals(1, completed.get());
            assertFalse(background.get(5L, TimeUnit.SECONDS));
        }
    }

    @Test
    void farFutureDeadlineDoesNotOverflowWhileBranchRuns() throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        try (BoundedFederatedExecutor workers = new BoundedFederatedExecutor(1, 1, 1, CLOCK);
                ExecutorService caller = Executors.newSingleThreadExecutor()) {
            final Future<Boolean> result = caller.submit(() -> workers.consume(
                    List.of(1), Instant.MAX, member -> {
                        started.countDown();
                        try {
                            release.await();
                        } catch (final InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            return null;
                        }
                        return member;
                    }, (member, value) -> {
                    }));
            assertTrue(started.await(5L, TimeUnit.SECONDS));
            release.countDown();
            assertTrue(result.get(5L, TimeUnit.SECONDS));
        }
    }

    @Test
    void expiredQueuedOnlyRequestReturnsBeforeOccupiedWorkerIsReleased() throws Exception {
        final MutableClock clock = new MutableClock(NOW);
        final CountDownLatch occupied = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger queuedCalls = new AtomicInteger();
        try (BoundedFederatedExecutor workers = new BoundedFederatedExecutor(1, 1, 1, clock);
                ExecutorService callers = Executors.newFixedThreadPool(2)) {
            final Future<Boolean> background = callers.submit(() -> workers.consume(
                    List.of(99), NOW.plusSeconds(60), member -> {
                        occupied.countDown();
                        try {
                            release.await();
                            return member;
                        } catch (final InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            return null;
                        }
                    }, (member, value) -> {
                    }));
            assertTrue(occupied.await(5L, TimeUnit.SECONDS));
            clock.expireAfterReads(1);
            final Future<Boolean> queued = callers.submit(() -> workers.consume(
                    List.of(1), NOW.plusSeconds(60), member -> {
                        queuedCalls.incrementAndGet();
                        return member;
                    }, (member, value) -> {
                    }));
            assertFalse(queued.get(5L, TimeUnit.SECONDS));
            assertEquals(0, queuedCalls.get());
            release.countDown();
            assertFalse(background.get(5L, TimeUnit.SECONDS));
            assertEquals(0, queuedCalls.get());
        }
    }

    @Test
    void interruptionDrainsStartedBranchAndRestoresCallerStatus() throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch callerFinished = new CountDownLatch(1);
        final AtomicInteger branchFinished = new AtomicInteger();
        final AtomicReference<Boolean> interruptedAfterReturn = new AtomicReference<>(false);
        try (BoundedFederatedExecutor workers = new BoundedFederatedExecutor(1, 1, 1, CLOCK)) {
            final Thread caller = new Thread(() -> {
                assertFalse(workers.consume(List.of(1), NOW.plusSeconds(60), member -> {
                    started.countDown();
                    try {
                        release.await();
                        return member;
                    } catch (final InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        return null;
                    } finally {
                        branchFinished.incrementAndGet();
                    }
                }, (member, value) -> {
                }));
                interruptedAfterReturn.set(Thread.currentThread().isInterrupted());
                callerFinished.countDown();
            });
            caller.start();
            assertTrue(started.await(5L, TimeUnit.SECONDS));
            caller.interrupt();
            release.countDown();
            assertTrue(callerFinished.await(5L, TimeUnit.SECONDS));
            assertEquals(1, branchFinished.get());
            assertTrue(interruptedAfterReturn.get());
        }
    }

    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> instant;
        private final AtomicInteger freshReads = new AtomicInteger(Integer.MAX_VALUE);

        private MutableClock(final Instant initial) {
            this.instant = new AtomicReference<>(initial);
        }

        private void set(final Instant current) {
            instant.set(current);
        }

        private void expireAfterReads(final int count) {
            freshReads.set(count);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(final ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            final int remaining = freshReads.getAndUpdate(value -> value > 0 ? value - 1 : 0);
            return remaining > 0 ? instant.get() : instant.get().plusSeconds(61);
        }
    }
}

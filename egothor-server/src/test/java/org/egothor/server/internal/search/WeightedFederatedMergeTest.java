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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

final class WeightedFederatedMergeTest {

    private static final int[] MEMBER_CASES = {1, 8, 64};
    private static final int[] WINDOW_CASES = {1, 20, 100};
    private static final int[] FANOUT_CONCURRENCY_CASES = {1, 4};
    private static final int[] FANOUT_WINDOW_CASES = {1, 20};

    @Test
    void matchesFullSortForWeightsTiesAndWindows() {
        final double[] a = {6.0d, 4.0d};
        final double[] b = {5.0d, 2.0d};
        final WeightedFederatedMerge first = new WeightedFederatedMerge(0, 4, 100);
        first.offerMember("phys-b", BigDecimal.ONE, batch(b, 2L));
        first.offerMember("phys-a", BigDecimal.ONE, batch(a, 1L));
        assertWindowMatchesReference(first.finish(), reference(a, BigDecimal.ONE, b, BigDecimal.ONE), 0, 4);

        final WeightedFederatedMerge weighted = new WeightedFederatedMerge(1, 2, 100);
        weighted.offerMember("phys-a", BigDecimal.ONE, batch(a, 1L));
        weighted.offerMember("phys-b", BigDecimal.valueOf(2L), batch(b, 2L));
        assertWindowMatchesReference(weighted.finish(),
                reference(a, BigDecimal.ONE, b, BigDecimal.valueOf(2L)), 1, 2);

        final WeightedFederatedMerge lastPage = new WeightedFederatedMerge(3, 1, 100);
        lastPage.offerMember("phys-b", BigDecimal.ONE, batch(b, 2L));
        lastPage.offerMember("phys-a", BigDecimal.ONE, batch(a, 1L));
        assertWindowMatchesReference(lastPage.finish(), reference(a, BigDecimal.ONE, b, BigDecimal.ONE), 3, 1);

        final WeightedFederatedMerge roundedTie = new WeightedFederatedMerge(0, 3, 100);
        roundedTie.offerMember("phys-a", new BigDecimal("0.000001"), batch(new double[] {1.0d, 0.0d}, 1L));
        roundedTie.offerMember("phys-b", BigDecimal.ONE, batch(new double[] {0.000001d}, 2L));
        final WeightedFederatedMerge.RankedWindow rounded = roundedTie.finish();
        assertEquals("phys-a", rounded.sourceId(0));
        assertEquals("phys-b", rounded.sourceId(1));
        assertEquals(0.000001d, rounded.weightedScore(0));
        assertEquals(3, rounded.pageSize());

        final double largerSubnormal = Double.MIN_VALUE * 2.0d;
        final double smallerSubnormal = Double.MIN_VALUE;
        assertTrue(largerSubnormal > smallerSubnormal);
        final WeightedFederatedMerge collision = new WeightedFederatedMerge(0, 2, 100);
        collision.offerMember("phys-a", new BigDecimal("0.000001"),
                batch(new double[] {largerSubnormal, smallerSubnormal}, 3L));
        final WeightedFederatedMerge.RankedWindow collisionWindow = collision.finish();
        assertEquals(0.0d, collisionWindow.weightedScore(0));
        assertEquals(0.0d, collisionWindow.weightedScore(1));
        assertEquals(0, collisionWindow.localRank(0));
        assertEquals(1, collisionWindow.localRank(1));

        final WeightedFederatedMerge empty = new WeightedFederatedMerge(3, 2, 100);
        empty.offerMember("phys-a", BigDecimal.ONE, batch(new double[] {1.0d}, 1L));
        assertEquals(0, empty.finish().pageSize());
    }

    @Test
    void weightOnePreservesSingleIndexOrdering() {
        final double[] scores = {8.0d, 8.0d, 0.0d, -0.0d, -3.0d};
        final WeightedFederatedMerge merge = new WeightedFederatedMerge(0, scores.length, 100);
        merge.offerMember("phys-a", BigDecimal.ONE, batch(scores, 7L));
        final WeightedFederatedMerge.RankedWindow window = merge.finish();
        for (int position = 0; position < scores.length; position++) {
            assertEquals(position, window.localRank(position));
            assertEquals(scores[position] == 0.0d ? 0.0d : scores[position], window.weightedScore(position));
            assertEquals(position + 1L, window.globalRank(position));
            assertEquals(position / 2, window.barrelOrder(position));
            assertEquals(7L, window.manifestGeneration(position));
        }
    }

    @Test
    void keepsDistinctHitsWithDuplicateKeys() {
        final WeightedFederatedMerge merge = new WeightedFederatedMerge(0, 3, 100);
        merge.offerMember("phys-a", BigDecimal.ONE, batch(new double[] {4.0d, 3.0d}, 1L));
        merge.offerMember("phys-b", BigDecimal.ONE, batch(new double[] {4.0d}, 2L));
        final WeightedFederatedMerge.RankedWindow window = merge.finish();
        assertEquals(3, window.size());
        assertEquals("phys-a", window.sourceId(0));
        assertEquals("phys-b", window.sourceId(1));
        assertEquals("phys-a", window.sourceId(2));
        assertEquals(0, window.localDocId(0));
        assertEquals(0, window.localDocId(1));
        assertEquals(0L, window.barrelId(0));
        assertEquals(0L, window.barrelId(1));
    }

    @Test
    void enforcesCountDisclosureAndLimits() {
        assertThrows(IllegalArgumentException.class, () -> new WeightedFederatedMerge(Integer.MAX_VALUE, 2, 100));
        assertThrows(IllegalArgumentException.class, () -> new WeightedFederatedMerge(0, 101, 100));
        final WeightedFederatedMerge badWeight = new WeightedFederatedMerge(0, 1, 100);
        assertThrows(IllegalArgumentException.class,
                () -> badWeight.offerMember("phys-a", BigDecimal.ZERO, batch(new double[] {1.0d}, 1L)));
        assertThrows(IllegalStateException.class, badWeight::finish);
        final WeightedFederatedMerge excessScale = new WeightedFederatedMerge(0, 1, 100);
        assertThrows(IllegalArgumentException.class,
                () -> excessScale.offerMember("phys-a", new BigDecimal("1.0000001"),
                        batch(new double[] {1.0d}, 1L)));

        final WeightedFederatedMerge badScore = new WeightedFederatedMerge(0, 2, 100);
        assertThrows(IllegalArgumentException.class,
                () -> badScore.offerMember("phys-a", BigDecimal.ONE,
                        batch(new double[] {2.0d, Double.NEGATIVE_INFINITY}, 1L)));
        assertThrows(IllegalStateException.class, badScore::finish);
        final WeightedFederatedMerge badProduct = new WeightedFederatedMerge(0, 2, 100);
        assertThrows(IllegalArgumentException.class,
                () -> badProduct.offerMember("phys-a", new BigDecimal("1000000"),
                        batch(new double[] {2.0d, -Double.MAX_VALUE}, 1L)));
        assertThrows(IllegalStateException.class, badProduct::finish);
        verifyInvalidTailOrder(true);
        verifyInvalidTailOrder(false);

        final WeightedFederatedMerge unstable = new WeightedFederatedMerge(0, 2, 100);
        unstable.offerMember("phys-a", BigDecimal.ONE, batch(new double[] {3.0d}, 1L));
        assertThrows(IllegalStateException.class,
                () -> unstable.offerMember("phys-b", BigDecimal.ONE, new FailingBatch()));
        assertThrows(IllegalStateException.class, unstable::finish);
        final WeightedFederatedMerge valid = new WeightedFederatedMerge(0, 1, 100);
        valid.offerMember("phys-a", BigDecimal.ONE, batch(new double[] {1.0d}, 1L));
        final WeightedFederatedMerge.RankedWindow window = valid.finish();
        assertEquals(1, window.pageSize());
        assertThrows(IllegalStateException.class, valid::finish);
    }

    @Test
    void boundsRetainedCandidates(final TestReporter reporter) {
        for (final int members : MEMBER_CASES) {
            for (final int count : WINDOW_CASES) {
                assertBoundedCase(members, count);
            }
        }
        for (final int members : MEMBER_CASES) {
            for (final int concurrency : FANOUT_CONCURRENCY_CASES) {
                for (final int window : FANOUT_WINDOW_CASES) {
                    assertBoundedFanoutCase(members, concurrency, window, reporter);
                }
            }
        }
    }

    @Test
    void prefetchRetainsMoreCandidatesThanFirstDisplayedPage() {
        final WeightedFederatedMerge merge = new WeightedFederatedMerge(0, 1, 4L, 10);
        merge.offerMember("phys-a", BigDecimal.ONE, batch(new double[] {6.0d, 4.0d}, 1L));
        merge.offerMember("phys-b", BigDecimal.ONE, batch(new double[] {5.0d, 2.0d}, 2L));
        final WeightedFederatedMerge.RankedWindow first = merge.finish();
        assertEquals(4, first.size());
        assertEquals(1, first.pageSize());
        assertEquals("phys-a", first.sourceId(first.pageStart()));
        final WeightedFederatedMerge.RankedWindow second = first.pageAt(1, 1);
        assertEquals(1, second.pageSize());
        assertEquals("phys-b", second.sourceId(second.pageStart()));
        assertEquals(5.0d, second.weightedScore(second.pageStart()));
        assertThrows(IllegalArgumentException.class, () -> first.pageAt(4, 1));
        assertThrows(IllegalArgumentException.class, () -> new WeightedFederatedMerge(0, 2, 1L, 10));
    }

    private static void verifyInvalidTailOrder(final boolean invalidMemberFirst) {
        final WeightedFederatedMerge merge = new WeightedFederatedMerge(0, 2, 100);
        if (!invalidMemberFirst) {
            merge.offerMember("phys-a", BigDecimal.ONE, batch(new double[] {10.0d}, 1L));
        }
        assertThrows(IllegalArgumentException.class,
                () -> merge.offerMember("phys-b", BigDecimal.valueOf(1_000_000L),
                        batch(new double[] {100.0d, -Double.MAX_VALUE}, 2L)));
        assertThrows(IllegalStateException.class, merge::finish);
    }

    private static void assertBoundedCase(final int members, final int count) {
        final double[] scores = new double[count];
        for (int position = 0; position < count; position++) {
            scores[position] = count - position;
        }
        final WeightedFederatedMerge merge = new WeightedFederatedMerge(0, count, count);
        for (int member = 0; member < members; member++) {
            merge.offerMember("phys-" + member, BigDecimal.ONE, batch(scores, member));
        }
        assertEquals((long) members * count, merge.offeredCount());
        assertEquals(count, merge.maximumRetained());
        assertEquals(count, merge.finish().size());
    }

    private static void assertBoundedFanoutCase(
            final int memberCount,
            final int concurrency,
            final int window,
            final TestReporter reporter) {
        final Instant now = Instant.parse("2030-01-01T00:00:00Z");
        final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        final ArrayList<Integer> members = new ArrayList<>(memberCount);
        for (int member = 0; member < memberCount; member++) {
            members.add(member);
        }
        final AtomicInteger liveBatches = new AtomicInteger();
        final AtomicInteger maximumLiveBatches = new AtomicInteger();
        final AtomicInteger retainedCandidates = new AtomicInteger();
        final AtomicInteger maximumLiveCandidates = new AtomicInteger();
        final WeightedFederatedMerge merge = new WeightedFederatedMerge(0, window, window);
        try (BoundedFederatedExecutor workers = new BoundedFederatedExecutor(
                concurrency, 64, concurrency, clock)) {
            assertTrue(workers.consume(members, now.plusSeconds(60), member -> {
                final double[] scores = new double[window];
                for (int position = 0; position < window; position++) {
                    scores[position] = window - position;
                }
                final int current = liveBatches.incrementAndGet();
                maximumLiveBatches.accumulateAndGet(current, Math::max);
                maximumLiveCandidates.accumulateAndGet(
                        current * window + retainedCandidates.get(), Math::max);
                return batch(scores, member);
            }, (member, completed) -> {
                try {
                    merge.offerMember("phys-" + member, BigDecimal.ONE, completed);
                    retainedCandidates.set(merge.maximumRetained());
                    maximumLiveCandidates.accumulateAndGet(
                            liveBatches.get() * window + retainedCandidates.get(), Math::max);
                } finally {
                    liveBatches.decrementAndGet();
                }
            }));
        }
        assertEquals(0, liveBatches.get());
        assertTrue(maximumLiveBatches.get() <= Math.min(memberCount, concurrency));
        assertEquals((long) memberCount * window, merge.offeredCount());
        assertEquals(window, merge.maximumRetained());
        assertTrue(maximumLiveCandidates.get() <= (concurrency + 1) * window);
        reporter.publishEntry("fanout A=" + memberCount + " C=" + concurrency + " W=" + window,
                "offered=" + merge.offeredCount()
                        + ", peakCompletedBatches=" + maximumLiveBatches.get()
                        + ", peakLiveCandidates=" + maximumLiveCandidates.get());
        assertEquals(window, merge.finish().size());
    }

    private static List<ReferenceHit> reference(
            final double[] a,
            final BigDecimal aWeight,
            final double[] b,
            final BigDecimal bWeight) {
        final ArrayList<ReferenceHit> hits = new ArrayList<>();
        for (int rank = 0; rank < a.length; rank++) {
            hits.add(new ReferenceHit("phys-a", rank, aWeight.doubleValue() * a[rank]));
        }
        for (int rank = 0; rank < b.length; rank++) {
            hits.add(new ReferenceHit("phys-b", rank, bWeight.doubleValue() * b[rank]));
        }
        hits.sort(Comparator.comparingDouble(ReferenceHit::score).reversed()
                .thenComparing(ReferenceHit::sourceId)
                .thenComparingInt(ReferenceHit::rank));
        return hits;
    }

    private static void assertWindowMatchesReference(
            final WeightedFederatedMerge.RankedWindow actual,
            final List<ReferenceHit> expected,
            final int offset,
            final int limit) {
        final int end = Math.min(expected.size(), offset + limit);
        assertEquals(Math.min(offset, expected.size()), actual.pageStart());
        assertEquals(end - Math.min(offset, expected.size()), actual.pageSize());
        for (int position = offset; position < end; position++) {
            final ReferenceHit expectedHit = expected.get(position);
            assertEquals(expectedHit.sourceId(), actual.sourceId(position));
            assertEquals(expectedHit.rank(), actual.localRank(position));
            assertEquals(expectedHit.score(), actual.weightedScore(position));
        }
    }

    private static WeightedFederatedMerge.CandidateBatch batch(final double[] scores, final long generation) {
        return new TestBatch(scores, generation);
    }

    private record ReferenceHit(String sourceId, int rank, double score) {
    }

    private record TestBatch(double[] scores, long generation) implements WeightedFederatedMerge.CandidateBatch {
        @Override
        public int size() {
            return scores.length;
        }

        @Override
        public long manifestGeneration() {
            return generation;
        }

        @Override
        public long barrelId(final int position) {
            return position / 2L;
        }

        @Override
        public int barrelOrder(final int position) {
            return position / 2;
        }

        @Override
        public long barrelGeneration(final int position) {
            return 1L;
        }

        @Override
        public int localDocId(final int position) {
            return position % 2;
        }

        @Override
        public double score(final int position) {
            return scores[position];
        }
    }

    private static final class FailingBatch implements WeightedFederatedMerge.CandidateBatch {
        @Override
        public int size() {
            return 2;
        }

        @Override
        public long manifestGeneration() {
            return 1L;
        }

        @Override
        public long barrelId(final int position) {
            return 0L;
        }

        @Override
        public int barrelOrder(final int position) {
            return 0;
        }

        @Override
        public long barrelGeneration(final int position) {
            return 1L;
        }

        @Override
        public int localDocId(final int position) {
            return position;
        }

        @Override
        public double score(final int position) {
            if (position == 1) {
                throw new IllegalStateException("Synthetic candidate read failure.");
            }
            return 2.0d;
        }
    }
}

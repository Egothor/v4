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

package org.egothor.kernel.query.execution.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

final class ScoreAwareTopNCollectorTest {

    @Test
    void perfP22ExtractsPartialWindow() {
        for (final int count : new int[] {0, 3, 96, 128}) {
            for (final int first : new int[] {0, 2, 90, 99}) {
                final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(100);
                final java.util.ArrayList<Integer> oracle = new java.util.ArrayList<>();
                assertFalse(collector.offer(Double.NaN, 0, 0L, 0L, 0));
                for (int id = count - 1; id >= 0; id--) {
                    collector.offer(windowScore(id), id % 2, 9L, 2L, id, id + 1, count);
                    oracle.add(id);
                }
                oracle.sort(java.util.Comparator.<Integer>comparingDouble(ScoreAwareTopNCollectorTest::windowScore)
                        .reversed().thenComparingInt(id -> id % 2).thenComparingInt(Integer::intValue));
                final int retained = Math.min(100, count);
                final List<Integer> expected = oracle.subList(Math.min(first, retained), retained);
                final List<ScoreAwareTopNCollector.Hit> page = collector.hits(first);
                assertEquals(expected, page.stream().map(ScoreAwareTopNCollector.Hit::localDocId).toList());
                assertEquals(page, collector.hits(first));
                assertEquals(oracle.subList(0, retained),
                        collector.hits().stream().map(ScoreAwareTopNCollector.Hit::localDocId).toList());
                final int[] ids = new int[retained];
                collector.copyRetainedHits(new double[retained], new int[retained], new long[retained],
                        new long[retained], ids);
                for (int i = 0; i < retained; i++) {
                    assertEquals(oracle.get(i).intValue(), ids[i]);
                }
                assertEquals(1L, collector.status().droppedNaNScoreCount());
                assertThrows(IllegalStateException.class, () -> collector.offer(0, 0, 0, 0, 0));
            }
        }
    }

    private static double windowScore(final int id) {
        return switch (id % 8) {
            case 0 -> Double.NEGATIVE_INFINITY;
            case 1 -> Double.POSITIVE_INFINITY;
            default -> id % 5;
        };
    }

    @Test
    void reviewF0025LegacyCollectorRejectsInvalidRetainedHitsBeforeWindow() {
        final ExactBooleanTopNCollector invalidScore = new ExactBooleanTopNCollector(1);
        invalidScore.offer(1L, 0, 1L, 0, Double.NaN);
        assertThrows(IllegalArgumentException.class, () -> invalidScore.hits(1));
        final ExactBooleanTopNCollector invalidIdentity = new ExactBooleanTopNCollector(1);
        invalidIdentity.offer(1L, 0, 1L, -1, 0.0);
        assertThrows(IllegalArgumentException.class, () -> invalidIdentity.hits(1));
    }

    @Test
    void reviewF0025HeapExtractionPreservesRankAndEvidenceAtAllSizes() {
        for (final int count : new int[] {1, 128, 4096}) {
            final ScoreAwareTopNCollector scores = new ScoreAwareTopNCollector(count);
            final ExactBooleanTopNCollector legacy = new ExactBooleanTopNCollector(count);
            for (int id = count - 1; id >= 0; id--) {
                final int barrel = id % 2;
                scores.offer(1.0, barrel, barrel, 4L, id, id + 1, count);
                legacy.offer(barrel, barrel, 4L, id, 1.0);
            }
            final List<ScoreAwareTopNCollector.Hit> hits = scores.hits();
            final List<org.egothor.kernel.query.execution.ExactBooleanExecutionHit> booleanHits = legacy.hits();
            for (int rank = 0; rank < count; rank++) {
                final int half = (count + 1) / 2;
                final int expected = rank < half ? rank * 2 : 1 + (rank - half) * 2;
                assertEquals(expected, hits.get(rank).localDocId());
                assertEquals(expected + 1, hits.get(rank).termFrequency());
                assertEquals(expected, booleanHits.get(rank).localDocId());
            }
            assertEquals(booleanHits, legacy.hits());
        }
    }

    @Test
    void ordersByScoreThenDeterministicPhysicalTieBreaks() {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(8);

        collector.offer(3.0D, 2, 10L, 1L, 1);
        collector.offer(3.0D, 1, 20L, 1L, 1);
        collector.offer(3.0D, 1, 10L, 2L, 1);
        collector.offer(3.0D, 1, 10L, 1L, 2);
        collector.offer(4.0D, 7, 99L, 9L, 9);
        collector.offer(3.0D, 1, 10L, 1L, 1);

        final List<ScoreAwareTopNCollector.Hit> hits = collector.hits();

        assertEquals(4.0D, hits.get(0).score());
        assertHit(hits.get(1), 3.0D, 1, 10L, 1L, 1);
        assertHit(hits.get(2), 3.0D, 1, 10L, 1L, 2);
        assertHit(hits.get(3), 3.0D, 1, 10L, 2L, 1);
        assertHit(hits.get(4), 3.0D, 1, 20L, 1L, 1);
        assertHit(hits.get(5), 3.0D, 2, 10L, 1L, 1);
    }

    @Test
    void tieBreakOrderIsStableAcrossInsertionOrder() {
        final int[] forward = orderedLocalDocIds(true);
        final int[] reverse = orderedLocalDocIds(false);

        assertEquals(forward.length, reverse.length);
        for (int index = 0; index < forward.length; index++) {
            assertEquals(forward[index], reverse[index]);
        }
    }

    @Test
    void acceptsNegativeZeroAndPositiveScores() {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(4);

        collector.offer(-2.0D, 0, 1L, 0L, 0);
        collector.offer(0.0D, 0, 1L, 0L, 1);
        collector.offer(5.0D, 0, 1L, 0L, 2);
        collector.offer(-0.0D, 0, 1L, 0L, 3);

        final List<ScoreAwareTopNCollector.Hit> hits = collector.hits();

        assertEquals(5.0D, hits.get(0).score());
        assertEquals(1, hits.get(1).localDocId());
        assertEquals(3, hits.get(2).localDocId());
        assertEquals(-2.0D, hits.get(3).score());
        assertEquals(4L, collector.status().totalAcceptedHitCount());
    }

    @Test
    void dropsNaNAndRetainsInfinitiesWithCounters() {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(4);

        assertFalse(collector.offer(Double.NaN, 0, 1L, 0L, 0));
        assertTrue(collector.offer(Double.NEGATIVE_INFINITY, 0, 1L, 0L, 1));
        assertTrue(collector.offer(2.0D, 0, 1L, 0L, 2));
        assertTrue(collector.offer(Double.POSITIVE_INFINITY, 0, 1L, 0L, 3));

        final List<ScoreAwareTopNCollector.Hit> hits = collector.hits();
        final ScoreAwareTopNCollector.Status status = collector.status();

        assertEquals(Double.POSITIVE_INFINITY, hits.get(0).score());
        assertEquals(2.0D, hits.get(1).score());
        assertEquals(Double.NEGATIVE_INFINITY, hits.get(2).score());
        assertEquals(4L, status.offeredHitCount());
        assertEquals(3L, status.totalAcceptedHitCount());
        assertEquals(1L, status.droppedNaNScoreCount());
        assertEquals(1L, status.positiveInfinityScoreCount());
        assertEquals(1L, status.negativeInfinityScoreCount());
        assertEquals(2L, status.infiniteScoreCount());
    }

    @Test
    void capacityRetainsOnlyBestNAndTopNZeroCountsWithoutRetention() {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(2);

        collector.offer(1.0D, 0, 1L, 0L, 0);
        collector.offer(7.0D, 0, 1L, 0L, 1);
        collector.offer(-4.0D, 0, 1L, 0L, 2);
        collector.offer(3.0D, 0, 1L, 0L, 3);

        final List<ScoreAwareTopNCollector.Hit> hits = collector.hits();

        assertEquals(2, hits.size());
        assertEquals(7.0D, hits.get(0).score());
        assertEquals(3.0D, hits.get(1).score());
        assertEquals(4L, collector.status().totalAcceptedHitCount());
        assertEquals(2, collector.status().retainedHitCount());

        final ScoreAwareTopNCollector zeroLimit = new ScoreAwareTopNCollector(0);
        zeroLimit.offer(1.0D, 0, 1L, 0L, 0);
        zeroLimit.offer(Double.NEGATIVE_INFINITY, 0, 1L, 0L, 1);

        assertEquals(0, zeroLimit.retainedHitCount());
        assertEquals(0, zeroLimit.hits().size());
        assertEquals(2L, zeroLimit.status().totalAcceptedHitCount());
    }

    @Test
    void copyRetainedHitsUsesPrimitiveBuffersForFinalization() {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(3);
        final double[] scores = new double[3];
        final int[] barrelOrders = new int[3];
        final long[] barrelIds = new long[3];
        final long[] barrelGenerations = new long[3];
        final int[] localDocIds = new int[3];

        collector.offer(2.0D, 2, 20L, 5L, 4);
        collector.offer(9.0D, 1, 10L, 4L, 3);
        collector.offer(2.0D, 1, 10L, 4L, 2);

        collector.copyRetainedHits(scores, barrelOrders, barrelIds, barrelGenerations, localDocIds);

        assertEquals(9.0D, scores[0]);
        assertEquals(1, barrelOrders[0]);
        assertEquals(10L, barrelIds[0]);
        assertEquals(4L, barrelGenerations[0]);
        assertEquals(3, localDocIds[0]);
        assertEquals(2.0D, scores[1]);
        assertEquals(1, barrelOrders[1]);
        assertEquals(2, localDocIds[1]);
        assertEquals(2.0D, scores[2]);
        assertEquals(2, barrelOrders[2]);
        assertEquals(4, localDocIds[2]);
    }

    @Test
    void validatesCapacityCoordinatesHitAndCopyTargets() {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(1);

        assertThrows(IllegalArgumentException.class, () -> new ScoreAwareTopNCollector(-1));
        assertThrows(IllegalArgumentException.class, () -> collector.offer(1.0D, -1, 1L, 1L, 1));
        assertThrows(IllegalArgumentException.class, () -> collector.offer(1.0D, 1, -1L, 1L, 1));
        assertThrows(IllegalArgumentException.class, () -> collector.offer(1.0D, 1, 1L, -1L, 1));
        assertThrows(IllegalArgumentException.class, () -> collector.offer(1.0D, 1, 1L, 1L, -1));
        assertThrows(IllegalArgumentException.class, () -> new ScoreAwareTopNCollector.Hit(
                Double.NaN,
                1,
                1L,
                1L,
                1));
        collector.offer(1.0D, 1, 1L, 1L, 1);
        assertThrows(
                IllegalArgumentException.class,
                () -> collector.copyRetainedHits(new double[0], new int[1], new long[1], new long[1], new int[1]));
    }

    @Test
    void finalizationIsTerminalForLaterOffers() {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(2);

        collector.offer(1.0D, 0, 1L, 0L, 0);
        collector.offer(2.0D, 0, 1L, 0L, 1);

        assertEquals(2, collector.hits().size());
        assertThrows(IllegalStateException.class, () -> collector.offer(3.0D, 0, 1L, 0L, 2));
        assertEquals(2, collector.hits().size());
    }

    @Test
    void statusRejectsInconsistentCounterRelationships() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ScoreAwareTopNCollector.Status(2L, 2L, 1L, 0L, 0L, 1));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ScoreAwareTopNCollector.Status(2L, 1L, 1L, 1L, 1L, 1));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ScoreAwareTopNCollector.Status(2L, 1L, 1L, 0L, 0L, 2));
    }

    private static int[] orderedLocalDocIds(final boolean forward) {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(4);
        if (forward) {
            collector.offer(1.0D, 0, 1L, 0L, 3);
            collector.offer(1.0D, 0, 1L, 0L, 1);
            collector.offer(1.0D, 0, 1L, 0L, 2);
            collector.offer(1.0D, 0, 1L, 0L, 0);
        } else {
            collector.offer(1.0D, 0, 1L, 0L, 0);
            collector.offer(1.0D, 0, 1L, 0L, 2);
            collector.offer(1.0D, 0, 1L, 0L, 1);
            collector.offer(1.0D, 0, 1L, 0L, 3);
        }

        final List<ScoreAwareTopNCollector.Hit> hits = collector.hits();
        final int[] localDocIds = new int[hits.size()];
        for (int index = 0; index < hits.size(); index++) {
            localDocIds[index] = hits.get(index).localDocId();
        }
        return localDocIds;
    }

    private static void assertHit(
            final ScoreAwareTopNCollector.Hit hit,
            final double score,
            final int barrelOrder,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId) {
        assertEquals(score, hit.score());
        assertEquals(barrelOrder, hit.barrelOrder());
        assertEquals(barrelId, hit.barrelId());
        assertEquals(barrelGeneration, hit.barrelGeneration());
        assertEquals(localDocId, hit.localDocId());
    }
}

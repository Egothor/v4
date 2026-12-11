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

package org.egothor.kernel.query.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.term.FieldTermKey;
import org.junit.jupiter.api.Test;

final class ExactTermExecutorTest {

    private static final FieldTermKey KEY = new FieldTermKey(2, 11L, 13L);
    private static final FieldTermKey MISSING_KEY = new FieldTermKey(2, 17L, 19L);

    @Test
    void perfP05StreamsOrderedFilterWindow() {
        final int count = 97;
        final int[] docs = new int[count];
        final int[] frequencies = new int[count];
        final boolean[] live = new boolean[count];
        java.util.Arrays.setAll(docs, index -> index);
        java.util.Arrays.setAll(frequencies, index -> index + 1);
        java.util.Arrays.fill(live, true);
        live[0] = false;
        final ExecutionSnapshot source = snapshot(new FakeBarrel(7, 3, docs, frequencies, live, new int[count]));
        final ExactTermExecutor executor = new ExactTermExecutor();
        for (final int rank : new int[] {1, 1000, 1_000_000}) {
            final ExactTermExecutionRequest request = new ExactTermExecutionRequest(
                    KEY, rank, ScoringOptions.booleanFilter(), rank - 1);
            assertEquals(0, executor.execute(snapshot(), request).totalHits());
            final ExactTermExecutionResult result = executor.execute(source, request);
            assertEquals(96, result.totalHits());
            assertEquals(rank == 1 ? 1 : 0, result.hits().size());
        }
        final ExactTermExecutionResult page = executor.execute(source,
                new ExactTermExecutionRequest(KEY, 100, ScoringOptions.booleanFilter(), 90));
        assertEquals(96, page.totalHits());
        assertEquals(6, page.hits().size());
        for (int index = 0; index < 6; index++) {
            final ExactTermExecutionHit hit = page.hits().get(index);
            assertEquals(91 + index, hit.localDocId());
            assertEquals(92 + index, hit.frequency());
            assertEquals(7, hit.barrelId());
            assertEquals(3, hit.barrelGeneration());
            assertEquals(0L, Double.doubleToRawLongBits(hit.score()));
        }
    }

    @Test
    void reviewF0021FilterRequiresOnlyPostingMembershipAndReturnsPositiveZero() {
        final FakeBarrel barrel = new FakeBarrel(4, new int[] {0, 1, 2}, new int[] {2, 1, 4},
                new boolean[] {true, false, true}, new int[3]) {
            @Override
            public ExecutionScoringStatistics scoringStatistics() {
                throw new AssertionError("Filter accessed relevance statistics.");
            }
        };
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(snapshot(barrel),
                new ExactTermExecutionRequest(KEY, 2, ScoringOptions.booleanFilter(), 1));
        assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
        assertEquals(2, result.totalHits());
        assertEquals(2, result.hits().getFirst().localDocId());
        assertEquals(4, result.hits().getFirst().frequency());
        assertEquals(0L, Double.doubleToRawLongBits(result.hits().getFirst().score()));
    }

    @Test
    void reviewF0019ExactTermUsesOneForwardPredicateAcrossTheBarrel() {
        final int[] opens = new int[1];
        final FakeBarrel barrel = new FakeBarrel(4, new int[] {0, 1, 2}, new int[] {2, 1, 4},
                new boolean[] {true, false, true}, new int[] {2, 2, 4}) {
            @Override
            public java.util.function.IntPredicate ascendingLiveDocs() {
                opens[0]++;
                return doc -> doc != 1;
            }

            @Override
            public boolean isLive(final int doc) {
                throw new AssertionError("Random liveDocs lookup in a monotone traversal.");
            }
        };
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(snapshot(barrel),
                new ExactTermExecutionRequest(KEY, 2, ScoringOptions.tfIdf()));
        assertEquals(2, result.totalHits());
        assertEquals(1, opens[0]);
    }

    @Test
    void reviewF0026DeepWindowMaterializesOnlyRequestedExecutionHits() {
        final int count = 8192;
        final int[] ids = new int[count];
        final int[] ones = new int[count];
        final boolean[] live = new boolean[count];
        for (int index = 0; index < count; index++) {
            ids[index] = index;
            ones[index] = 1;
            live[index] = true;
        }
        final ExecutionSnapshot snapshot = snapshot(new FakeBarrel(4L, ids, ones, live, ones));
        final ExactTermExecutor executor = new ExactTermExecutor();
        for (final int offset : new int[] {count - 2, count - 1, count}) {
            final ExactTermExecutionResult result = executor.execute(snapshot,
                    new ExactTermExecutionRequest(KEY, offset + 1, ScoringOptions.defaults(), offset));
            assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
            assertEquals(count, result.totalHits());
            assertEquals(offset == count ? 0 : 1, result.hits().size());
            if (offset < count) {
                assertEquals(offset, result.hits().getFirst().localDocId());
            }
        }
    }

    @Test
    void executesSingleExactTermWithFrequencyAndFieldLengthScore() {
        final ExactTermExecutor executor = new ExactTermExecutor();
        final ExecutionSnapshot snapshot = snapshot(new FakeBarrel(
                3L,
                new int[] {0, 1, 2},
                new int[] {1, 3, 2},
                new boolean[] {true, true, true},
                new int[] {1, 9, 4}));

        final ExactTermExecutionResult result = executor.execute(snapshot, new ExactTermExecutionRequest(KEY, 10));

        assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
        assertEquals(3L, result.totalHits());
        assertEquals(3, result.hits().size());
        assertEquals(3L, result.hits().get(0).barrelId());
        assertEquals(0, result.hits().get(0).barrelOrder());
        assertExactEvidence(result, 0, 1, 1);
        assertExactEvidence(result, 1, 3, 9);
        assertExactEvidence(result, 2, 2, 4);
        assertTrue(Double.isFinite(result.hits().get(0).score()));
    }

    @Test
    void frequencyAffectsScoreOrdering() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(new FakeBarrel(
                        3L,
                        new int[] {0, 1},
                        new int[] {1, 3},
                        new boolean[] {true, true, false, false, false, false, false, false, false, false},
                        new int[] {1, 1, 1, 1, 1, 1, 1, 1, 1, 1})),
                new ExactTermExecutionRequest(KEY, 10));

        assertEquals(1, result.hits().get(0).localDocId());
        assertEquals(0, result.hits().get(1).localDocId());
        assertTrue(result.hits().get(0).score() > result.hits().get(1).score());
    }

    @Test
    void fieldLengthAffectsScoreOrdering() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(new FakeBarrel(
                        3L,
                        new int[] {0, 1},
                        new int[] {2, 2},
                        new boolean[] {true, true, false, false, false, false, false, false, false, false},
                        new int[] {1, 4, 1, 1, 1, 1, 1, 1, 1, 1})),
                new ExactTermExecutionRequest(KEY, 10));

        assertEquals(0, result.hits().get(0).localDocId());
        assertEquals(1, result.hits().get(1).localDocId());
        assertTrue(result.hits().get(0).score() > result.hits().get(1).score());
    }

    @Test
    void zeroFieldLengthFailsClosedForBm25() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(new FakeBarrel(
                        3L,
                        new int[] {0},
                        new int[] {2},
                        new boolean[] {true},
                        new int[] {0})),
                new ExactTermExecutionRequest(KEY, 10));

        assertEquals(ExactTermExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE, result.status());
        assertEquals(0, result.hits().size());
    }

    @Test
    void unavailableFieldLengthFailsClosedWithoutPartialHits() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(new FakeBarrel(
                        3L,
                        new int[] {0, 1},
                        new int[] {1, 1},
                        new boolean[] {true, true},
                        new int[] {1, ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE})),
                new ExactTermExecutionRequest(KEY, 10));

        assertEquals(ExactTermExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE, result.status());
        assertEquals(0L, result.totalHits());
        assertEquals(0, result.hits().size());
        assertEquals(3L, result.failureBarrelId());
        assertEquals(1, result.failureLocalDocId());
        assertEquals(KEY.fieldId(), result.failureFieldId());
    }

    @Test
    void deletedHitsAreFilteredBeforeScoringAndFailureChecks() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(new FakeBarrel(
                        3L,
                        new int[] {0, 1, 2},
                        new int[] {1, 1, 1},
                        new boolean[] {true, false, true},
                        new int[] {1, ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE, 1})),
                new ExactTermExecutionRequest(KEY, 10));

        assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertEquals(0, result.hits().get(0).localDocId());
        assertEquals(2, result.hits().get(1).localDocId());
    }

    @Test
    void noHitExactTermReturnsSuccessfulEmptyResult() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(new FakeBarrel(3L, new int[] {0}, new int[] {1}, new boolean[] {true}, new int[] {1})),
                new ExactTermExecutionRequest(MISSING_KEY, 10));

        assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
        assertEquals(0L, result.totalHits());
        assertEquals(0, result.hits().size());
    }

    @Test
    void topNLimitAndTieBreakingAreDeterministic() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(
                        new FakeBarrel(4L, new int[] {1, 0}, new int[] {1, 1}, new boolean[] {true, true},
                                new int[] {1, 1}),
                        new FakeBarrel(2L, new int[] {0}, new int[] {1}, new boolean[] {true}, new int[] {1})),
                new ExactTermExecutionRequest(KEY, 2));

        assertEquals(3L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertEquals(4L, result.hits().get(0).barrelId());
        assertEquals(0, result.hits().get(0).localDocId());
        assertEquals(4L, result.hits().get(1).barrelId());
        assertEquals(1, result.hits().get(1).localDocId());
    }

    @Test
    void tieBreakingIncludesBarrelGeneration() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(
                        new FakeBarrel(4L, 3L, new int[] {0}, new int[] {1}, new boolean[] {true}, new int[] {1}),
                        new FakeBarrel(4L, 1L, new int[] {0}, new int[] {1}, new boolean[] {true}, new int[] {1})),
                new ExactTermExecutionRequest(KEY, 2));

        assertEquals(3L, result.hits().get(0).barrelGeneration());
        assertEquals(1L, result.hits().get(1).barrelGeneration());
    }

    @Test
    void executorWorksWithAdvanceBackedCursorImplementation() {
        final FakeBarrel barrel = new FakeBarrel(
                3L,
                new int[] {0, 2},
                new int[] {1, 1},
                new boolean[] {true, true, true},
                new int[] {1, 0, 1});
        barrel.useAdvanceBackedCursor();

        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(barrel),
                new ExactTermExecutionRequest(KEY, 10));

        assertEquals(2L, result.totalHits());
        assertEquals(0, result.hits().get(0).localDocId());
        assertEquals(2, result.hits().get(1).localDocId());
    }

    @Test
    void requestAndScoringValidationRejectInvalidInputs() {
        assertThrows(NullPointerException.class, () -> new ExactTermExecutionRequest(null, 1));
        assertEquals(0, new ExactTermExecutionRequest(KEY, 0).topN());
        assertThrows(IllegalArgumentException.class, () -> new ExactTermExecutionRequest(KEY, -1));
        assertThrows(NullPointerException.class, () -> new ExactTermExecutionRequest(KEY, 1, null));
        assertThrows(IllegalArgumentException.class, () -> ExactTermExecutor.baselineScore(0, 1));
        assertThrows(IllegalArgumentException.class, () -> ExactTermExecutor.baselineScore(1, -1));
    }

    @Test
    void tfIdfDoesNotRequireFieldLengthEvidence() {
        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(new FakeBarrel(
                        3L,
                        new int[] {0},
                        new int[] {2},
                        new boolean[] {true, false, false},
                        new int[] {ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE, 1, 1})),
                new ExactTermExecutionRequest(KEY, 10, ScoringOptions.tfIdf()));

        assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
        assertEquals(1L, result.totalHits());
        assertEquals((1.0D + Math.log(2.0D)) * Math.log(3.0D), result.hits().get(0).score());
    }

    private static ExecutionSnapshot snapshot(final ExecutionBarrel... barrels) {
        return new FakeSnapshot(barrels);
    }

    private static void assertExactEvidence(
            final ExactTermExecutionResult result,
            final int localDocId,
            final int frequency,
            final int fieldLength) {
        for (final ExactTermExecutionHit hit : result.hits()) {
            if (hit.localDocId() == localDocId) {
                assertEquals(frequency, hit.frequency());
                assertEquals(fieldLength, hit.fieldLength());
                return;
            }
        }
        throw new AssertionError("Missing retained hit for localDocId " + localDocId);
    }

    private static final class FakeSnapshot implements ExecutionSnapshot {

        private final ExecutionBarrel[] barrels;

        private FakeSnapshot(final ExecutionBarrel[] barrels) {
            this.barrels = barrels;
        }

        @Override
        public int barrelCount() {
            return this.barrels.length;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            return this.barrels[index];
        }
    }

    private static class FakeBarrel implements ExecutionBarrel {

        private final long barrelId;
        private final long barrelGeneration;
        private final int[] localDocIds;
        private final int[] frequencies;
        private final boolean[] liveDocs;
        private final int[] fieldLengths;
        private boolean advanceBackedCursor;

        private FakeBarrel(
                final long barrelId,
                final int[] localDocIds,
                final int[] frequencies,
                final boolean[] liveDocs,
                final int[] fieldLengths) {
            this(barrelId, 0L, localDocIds, frequencies, liveDocs, fieldLengths);
        }

        private FakeBarrel(
                final long barrelId,
                final long barrelGeneration,
                final int[] localDocIds,
                final int[] frequencies,
                final boolean[] liveDocs,
                final int[] fieldLengths) {
            this.barrelId = barrelId;
            this.barrelGeneration = barrelGeneration;
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
            this.liveDocs = liveDocs;
            this.fieldLengths = fieldLengths;
        }

        private void useAdvanceBackedCursor() {
            this.advanceBackedCursor = true;
        }

        @Override
        public long barrelId() {
            return this.barrelId;
        }

        @Override
        public long barrelGeneration() {
            return this.barrelGeneration;
        }

        @Override
        public int maxDoc() {
            return this.liveDocs.length;
        }

        @Override
        public ExecutionTermEntry bindExactTerm(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            if (fieldId == MISSING_KEY.fieldId()
                    && termHashHigh == MISSING_KEY.termHashHigh()
                    && termHashLow == MISSING_KEY.termHashLow()) {
                return ExecutionTermEntry.absent(fieldId, termHashHigh, termHashLow);
            }
            return new FakeTermEntry(fieldId, termHashHigh, termHashLow, this.localDocIds, this.frequencies,
                    this.advanceBackedCursor);
        }

        @Override
        public boolean isLive(final int localDocId) {
            return this.liveDocs[localDocId];
        }

        @Override
        public ExecutionScoringStatistics scoringStatistics() {
            return TestExecutionScoringStatistics.measured(maxDoc(), new FakeFieldLengths(this.fieldLengths));
        }

        @Override
        public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
            sink.accept(this.barrelId, 0L, localDocId);
        }
    }

    private static final class FakeFieldLengths implements ExecutionFieldLengths {

        private final int[] fieldLengths;

        private FakeFieldLengths(final int[] fieldLengths) {
            this.fieldLengths = fieldLengths;
        }

        @Override
        public int lengthOrUnavailable(final int localDocId) {
            return this.fieldLengths[localDocId];
        }
    }

    private static final class FakeTermEntry implements ExecutionTermEntry {

        private final int fieldId;
        private final long termHashHigh;
        private final long termHashLow;
        private final int[] localDocIds;
        private final int[] frequencies;
        private final boolean advanceBackedCursor;

        private FakeTermEntry(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int[] localDocIds,
                final int[] frequencies,
                final boolean advanceBackedCursor) {
            this.fieldId = fieldId;
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
            this.advanceBackedCursor = advanceBackedCursor;
        }

        @Override
        public int fieldId() {
            return this.fieldId;
        }

        @Override
        public long termHashHigh() {
            return this.termHashHigh;
        }

        @Override
        public long termHashLow() {
            return this.termHashLow;
        }

        @Override
        public boolean present() {
            return this.localDocIds.length > 0;
        }

        @Override
        public long termDocumentFrequency() {
            return this.localDocIds.length;
        }

        @Override
        public ExecutionPostingCursor openCursor() {
            return new FakeCursor(this.localDocIds, this.frequencies, this.advanceBackedCursor);
        }
    }

    private static final class FakeCursor implements ExecutionPostingCursor {

        private final int[] localDocIds;
        private final int[] frequencies;
        private final boolean nextUsesAdvanceTo;
        private int index;
        private int currentLocalDocId = NO_MORE_DOCS;
        private int currentFrequency;
        private boolean exhausted;

        private FakeCursor(final int[] localDocIds, final int[] frequencies, final boolean nextUsesAdvanceTo) {
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
            this.nextUsesAdvanceTo = nextUsesAdvanceTo;
            this.exhausted = localDocIds.length == 0;
        }

        @Override
        public int next() {
            if (this.nextUsesAdvanceTo) {
                final int target = this.currentLocalDocId == NO_MORE_DOCS ? 0 : this.currentLocalDocId + 1;
                return advanceTo(target);
            }
            if (this.exhausted || this.index >= this.localDocIds.length) {
                markExhausted();
                return NO_MORE_DOCS;
            }
            setCurrent(this.index);
            this.index++;
            return this.currentLocalDocId;
        }

        @Override
        public int advanceTo(final int targetLocalDocId) {
            if (this.exhausted) {
                return NO_MORE_DOCS;
            }
            if (this.currentLocalDocId >= targetLocalDocId) {
                return this.currentLocalDocId;
            }
            while (this.index < this.localDocIds.length && this.localDocIds[this.index] < targetLocalDocId) {
                this.index++;
            }
            if (this.index >= this.localDocIds.length) {
                markExhausted();
                return NO_MORE_DOCS;
            }
            setCurrent(this.index);
            this.index++;
            return this.currentLocalDocId;
        }

        @Override
        public int localDocId() {
            return this.currentLocalDocId;
        }

        @Override
        public int frequency() {
            return this.currentFrequency;
        }

        @Override
        public boolean exhausted() {
            return this.exhausted;
        }

        private void setCurrent(final int sourceIndex) {
            this.currentLocalDocId = this.localDocIds[sourceIndex];
            this.currentFrequency = this.frequencies[sourceIndex];
        }

        private void markExhausted() {
            this.currentLocalDocId = NO_MORE_DOCS;
            this.currentFrequency = 0;
            this.exhausted = true;
        }
    }
}

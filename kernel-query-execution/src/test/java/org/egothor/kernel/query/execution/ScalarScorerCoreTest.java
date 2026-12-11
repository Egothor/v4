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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Objects;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.junit.jupiter.api.Test;

final class ScalarScorerCoreTest {

    private static final int FIELD_ID = 3;
    private static final long TERM_HIGH = 11L;
    private static final long TERM_LOW = 13L;
    private static final double EPSILON = 1.0E-12D;

    @Test
    void perfP29SharesSnapshotBarrelOrder() throws ReflectiveOperationException {
        final java.lang.reflect.Field contextField = PreparedTermScorer.class.getDeclaredField("snapshotContext");
        final java.lang.reflect.Field orderField = ScoringSnapshotContext.class.getDeclaredField("barrels");
        contextField.setAccessible(true);
        orderField.setAccessible(true);
        for (final int count : new int[] {1, 16, 64}) {
            for (final int fields : new int[] {1, 4, 16}) {
                final FakeBarrel[] barrels = new FakeBarrel[count];
                final int[] binds = {0};
                final boolean[] bad = {false};
                for (int i = 0; i < count; i++) {
                    final int ordinal = i;
                    barrels[i] = new FakeBarrel(3, ExecutionScoringFieldStatistics.measured(3, 6), 1,
                            measuredLengths(1, 2, 3), true) {
                        @Override
                        public long barrelId() {
                            return ordinal;
                        }

                        @Override
                        public ExecutionTermEntry bindExactTerm(final int field, final long high, final long low) {
                            binds[0]++;
                            return new FakeTermEntry(field, high, low,
                                    bad[0] && ordinal == count - 1 && field == fields - 1 ? -2 : 1, true);
                        }
                    };
                }
                final java.util.List<BoundExactBooleanQuery> terms = new java.util.ArrayList<>();
                for (int i = 0; i < fields; i++) {
                    terms.add(new BoundExactBooleanQuery.BoundExactTerm(i, TERM_HIGH, TERM_LOW, i));
                }
                final BoundExactBooleanQuery query = fields == 1 ? terms.getFirst()
                        : new BoundExactBooleanQuery.BoundExactOr(terms);
                final ExactBooleanScoringContext context = ExactBooleanScoringContext.prepare(
                        snapshot(barrels), query, ScoringOptions.defaults());
                final java.util.Set<Object> orders = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                for (final BoundExactBooleanQuery term : terms) {
                    final PreparedTermScorer scorer = context.scorer((BoundExactBooleanQuery.BoundExactTerm) term);
                    final ScoringSnapshotContext field = (ScoringSnapshotContext) contextField.get(scorer);
                    assertEquals(3L * count, field.fieldContext().fieldDocumentCount());
                    assertEquals(count, scorer.termContext().documentFrequency());
                    orders.add(orderField.get(field));
                }
                assertEquals(fields * count, binds[0]);
                for (final FakeBarrel barrel : barrels) {
                    assertEquals(fields, barrel.statistics.fieldStatisticsCalls);
                }
                assertEquals(1, orders.size(), "distinct pinned barrel arrays");
                for (final BoundExactBooleanQuery term : terms) {
                    final BoundExactBooleanQuery.BoundExactTerm leaf = (BoundExactBooleanQuery.BoundExactTerm) term;
                    final ScoringSnapshotContext separate = ScoringSnapshotContext.prepare(
                            snapshot(barrels), leaf.fieldId(), ScoringOptions.defaults());
                    final PreparedTermScorer reference = PreparedTermScorer.prepareExactTerm(separate, TERM_HIGH, TERM_LOW);
                    assertEquals(Double.doubleToRawLongBits(reference.score(2, 3)),
                            Double.doubleToRawLongBits(context.scorer(leaf).score(2, 3)));
                }
                bad[0] = true;
                final ExactBooleanExecutionResult failure = ExactBooleanScoringContext.prepare(snapshot(barrels),
                        query, ScoringOptions.defaults()).failureResult();
                assertEquals(ExactBooleanExecutionStatus.SCORING_STATISTICS_INVALID, failure.status());
                assertEquals(count - 1, failure.failureBarrelId());
                assertEquals(fields - 1, failure.failureFieldId());
            }
        }
    }

    @Test
    void bm25UsesDefaultParametersAndStandardRsjIdf() {
        final PreparedTermScorer scorer = prepareBm25(
                barrel(10, ExecutionScoringFieldStatistics.measured(10L, 50L), 2L, measuredLengths(5)));

        final double expectedIdf = Math.log((10.0D - 2.0D + 0.5D) / (2.0D + 0.5D));
        final double expected = expectedIdf * ((3.0D * (1.2D + 1.0D))
                / (3.0D + 1.2D * (1.0D - 0.75D + 0.75D * 5.0D / 5.0D)));

        assertEquals(ScalarScorerPreparationStatus.SUCCESS, scorer.status());
        assertClose(expectedIdf, scorer.termContext().inverseDocumentFrequency());
        assertClose(expected, scorer.score(3, 5));
    }

    @Test
    void bm25AcceptsNegativeIdfAndNegativeScores() {
        final PreparedTermScorer scorer = prepareBm25(
                barrel(10, ExecutionScoringFieldStatistics.measured(10L, 50L), 9L, measuredLengths(5)));

        final double score = scorer.score(1, 5);

        assertTrue(scorer.termContext().inverseDocumentFrequency() < 0.0D);
        assertTrue(score < 0.0D);
        assertEquals(ScalarScoreStatus.FINITE, ScalarScoreStatus.classify(score));
    }

    @Test
    void bm25RejectsInvalidTermAndFieldStatisticsDuringPreparation() {
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                prepareBm25(barrel(2, ExecutionScoringFieldStatistics.measured(2L, 4L), 3L, measuredLengths(2)))
                        .status());
        assertEquals(
                ScalarScorerPreparationStatus.TERM_STATISTICS_ABSENT,
                prepareBm25(barrel(2, ExecutionScoringFieldStatistics.measured(2L, 4L), 0L, measuredLengths(2)))
                        .status());
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                ScoringSnapshotContext.prepare(
                        snapshot(barrel(0, ExecutionScoringFieldStatistics.measured(0L, 0L), 0L, measuredLengths())),
                        FIELD_ID,
                        ScoringOptions.defaults()).status());
    }

    @Test
    void bm25UsesMeasuredDocumentLengthAndRejectsMeasuredZeroLength() {
        final FakeBarrel barrel = barrel(
                3,
                ExecutionScoringFieldStatistics.measured(3L, 9L),
                1L,
                measuredLengths(0, 3, 6));
        final ScoringSnapshotContext context = ScoringSnapshotContext.prepare(
                snapshot(barrel),
                FIELD_ID,
                ScoringOptions.defaults());
        final PreparedTermScorer scorer = PreparedTermScorer.prepareExactTerm(context, TERM_HIGH, TERM_LOW);

        assertThrows(IllegalArgumentException.class, () -> scorer.score(1, 0));
        assertEquals(ScalarScoreStatus.FINITE, ScalarScoreStatus.classify(scorer.score(1, 3)));
    }

    @Test
    void bm25ConstantLengthProfileProvidesConstantDlAndAvgdl() {
        final FakeBarrel barrel = barrel(4, ExecutionScoringFieldStatistics.constant(4L, 7), 2L, constantLength(7));
        final ScoringSnapshotContext context = ScoringSnapshotContext.prepare(
                snapshot(barrel),
                FIELD_ID,
                ScoringOptions.defaults());
        final PreparedTermScorer scorer = PreparedTermScorer.prepareExactTerm(context, TERM_HIGH, TERM_LOW);
        final ExecutionFieldLengthView view = new ExecutionFieldLengthView();
        assertTrue(barrel.scoringStatistics().bindFieldLengthView(FIELD_ID, view));

        assertEquals(ScalarScorerPreparationStatus.SUCCESS, context.status());
        assertClose(7.0D, context.fieldContext().averageFieldLength());
        assertEquals(7, view.lengthOrUnavailable(3));
        assertClose(scorer.score(2, 7), scorer.score(2, view.lengthOrUnavailable(0)));
    }

    @Test
    void tfIdfUsesSimpleUnnormalizedLogFormula() {
        final PreparedTermScorer scorer = prepareTfIdf(
                barrel(10, ExecutionScoringFieldStatistics.measured(10L, 50L), 2L, measuredLengths(5)));

        final double expected = (1.0D + Math.log(4.0D)) * Math.log(10.0D / 2.0D);

        assertEquals(ScalarScorerPreparationStatus.SUCCESS, scorer.status());
        assertClose(Math.log(5.0D), scorer.termContext().inverseDocumentFrequency());
        assertClose(expected, scorer.score(4, 0));
    }

    @Test
    void tfIdfRejectsInvalidDfAndNWithoutClaimingVectorNormalization() {
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                prepareTfIdf(barrel(3, ExecutionScoringFieldStatistics.measured(3L, 9L), 4L, measuredLengths(3)))
                        .status());
        assertEquals(
                ScalarScorerPreparationStatus.TERM_STATISTICS_ABSENT,
                prepareTfIdf(barrel(3, ExecutionScoringFieldStatistics.measured(3L, 9L), 0L, measuredLengths(3)))
                        .status());
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                ScoringSnapshotContext.prepare(
                        snapshot(barrel(0, ExecutionScoringFieldStatistics.measured(0L, 0L), 0L, measuredLengths())),
                        FIELD_ID,
                        ScoringOptions.tfIdf()).status());
    }

    @Test
    void preparationAggregatesSnapshotGlobalFieldAndTermStatistics() {
        final FakeBarrel first = barrel(
                2,
                ExecutionScoringFieldStatistics.measured(2L, 4L),
                1L,
                measuredLengths(1, 3));
        final FakeBarrel second = barrel(
                8,
                ExecutionScoringFieldStatistics.measured(8L, 24L),
                3L,
                measuredLengths(2, 2, 3, 3, 3, 3, 4, 4));

        final ScoringSnapshotContext context = ScoringSnapshotContext.prepare(
                snapshot(first, second),
                FIELD_ID,
                ScoringOptions.defaults());
        final PreparedTermScorer scorer = PreparedTermScorer.prepareExactTerm(context, TERM_HIGH, TERM_LOW);

        assertEquals(10L, context.fieldContext().fieldDocumentCount());
        assertEquals(28L, context.fieldContext().fieldLengthSum());
        assertClose(2.8D, context.fieldContext().averageFieldLength());
        assertEquals(4L, scorer.termContext().documentFrequency());
        assertClose(Math.log((10.0D - 4.0D + 0.5D) / (4.0D + 0.5D)),
                scorer.termContext().inverseDocumentFrequency());
    }

    @Test
    void preparationExposesStatusesForMissingUnsupportedAndUnknownInputs() {
        assertEquals(
                ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT,
                ScoringSnapshotContext.prepare(
                        snapshot(barrel(2, ExecutionScoringFieldStatistics.absent(), 0L, measuredLengths(1, 1))),
                        FIELD_ID,
                        ScoringOptions.defaults()).status());
        assertEquals(
                ScalarScorerPreparationStatus.FIELD_STATISTICS_UNAVAILABLE,
                ScoringSnapshotContext.prepare(
                        snapshot(barrel(2, ExecutionScoringFieldStatistics.unavailable(), 0L, measuredLengths(1, 1))),
                        FIELD_ID,
                        ScoringOptions.defaults()).status());
        assertEquals(
                ScalarScorerPreparationStatus.FIELD_LENGTH_VIEW_UNSUPPORTED,
                ScoringSnapshotContext.prepare(
                        snapshot(new FakeBarrel(
                                2,
                                ExecutionScoringFieldStatistics.measured(2L, 2L),
                                1L,
                                measuredLengths(1, 1),
                                false)),
                        FIELD_ID,
                        ScoringOptions.defaults()).status());
        assertEquals(
                ScalarScorerPreparationStatus.TERM_STATISTICS_UNAVAILABLE,
                PreparedTermScorer.prepareExactTerm(
                        ScoringSnapshotContext.prepare(
                                snapshot(barrel(
                                        2,
                                        ExecutionScoringFieldStatistics.measured(2L, 2L),
                                        ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN,
                                        measuredLengths(1, 1))),
                                FIELD_ID,
                                ScoringOptions.defaults()),
                        TERM_HIGH,
                        TERM_LOW).status());
        assertEquals(
                ScalarScorerPreparationStatus.UNSUPPORTED_MODEL,
                ScoringSnapshotContext.prepare(
                        snapshot(barrel(2, ExecutionScoringFieldStatistics.measured(2L, 2L), 1L, measuredLengths(1, 1))),
                        FIELD_ID,
                        ScoringOptions.booleanFilter()).status());
    }

    @Test
    void preparationRejectsMalformedBoundTermEntries() {
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                prepareWithTermEntry(new FakeTermEntry(FIELD_ID + 1, TERM_HIGH, TERM_LOW, 1L, true)).status());
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                prepareWithTermEntry(new FakeTermEntry(FIELD_ID, TERM_HIGH + 1L, TERM_LOW, 1L, true)).status());
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                prepareWithTermEntry(new FakeTermEntry(FIELD_ID, TERM_HIGH, TERM_LOW + 1L, 1L, true)).status());
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                prepareWithTermEntry(new FakeTermEntry(FIELD_ID, TERM_HIGH, TERM_LOW, 0L, true)).status());
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                prepareWithTermEntry(new FakeTermEntry(FIELD_ID, TERM_HIGH, TERM_LOW, 1L, false)).status());
    }

    @Test
    void preparationRejectsDefectiveFieldLengthViewBindings() {
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                ScoringSnapshotContext.prepare(
                        snapshot(new FakeBarrel(
                                2,
                                ExecutionScoringFieldStatistics.measured(2L, 2L),
                                1L,
                                measuredLengths(1, 1),
                                ProbeMode.TRUE_UNBOUND)),
                        FIELD_ID,
                        ScoringOptions.defaults()).status());
        assertEquals(
                ScalarScorerPreparationStatus.INVALID_STATISTICS,
                ScoringSnapshotContext.prepare(
                        snapshot(new FakeBarrel(
                                2,
                                ExecutionScoringFieldStatistics.measured(2L, 2L),
                                1L,
                                measuredLengths(1, 1),
                                ProbeMode.MISMATCHED_PROFILE)),
                        FIELD_ID,
                        ScoringOptions.defaults()).status());
    }

    @Test
    void scoringDoesNotPerformAdditionalBindingOrStatisticsLookups() {
        final FakeBarrel barrel = barrel(
                5,
                ExecutionScoringFieldStatistics.measured(5L, 15L),
                2L,
                measuredLengths(3, 3, 3, 3, 3));
        final ScoringSnapshotContext context = ScoringSnapshotContext.prepare(
                snapshot(barrel),
                FIELD_ID,
                ScoringOptions.defaults());
        final PreparedTermScorer scorer = PreparedTermScorer.prepareExactTerm(context, TERM_HIGH, TERM_LOW);

        assertEquals(1, barrel.bindCount);
        assertEquals(1, barrel.statistics.fieldStatisticsCalls);
        assertEquals(1, barrel.statistics.bindFieldLengthViewCalls);
        assertSame(barrel.termEntry, scorer.termEntry(0));

        scorer.score(1, 3);
        scorer.score(2, 3);

        assertEquals(1, barrel.bindCount);
        assertEquals(1, barrel.statistics.fieldStatisticsCalls);
        assertEquals(1, barrel.statistics.bindFieldLengthViewCalls);
    }

    @Test
    void scoreStatusClassifiesInvalidAndExtremeScores() {
        assertEquals(ScalarScoreStatus.NAN, ScalarScoreStatus.classify(Double.NaN));
        assertEquals(ScalarScoreStatus.INFINITE, ScalarScoreStatus.classify(Double.POSITIVE_INFINITY));
        assertEquals(ScalarScoreStatus.INFINITE, ScalarScoreStatus.classify(Double.NEGATIVE_INFINITY));
        assertEquals(ScalarScoreStatus.FINITE, ScalarScoreStatus.classify(-1.0D));
    }

    @Test
    void batchScoringUsesPreparedPrimitiveInputs() {
        final PreparedTermScorer scorer = prepareBm25(
                barrel(10, ExecutionScoringFieldStatistics.measured(10L, 50L), 2L, measuredLengths(5)));
        final double[] scores = new double[3];

        scorer.scoreBatch(new int[] {1, 2, 3}, new int[] {5, 5, 5}, scores, 3);

        assertClose(scorer.score(1, 5), scores[0]);
        assertClose(scorer.score(2, 5), scores[1]);
        assertClose(scorer.score(3, 5), scores[2]);
    }

    private static PreparedTermScorer prepareBm25(final ExecutionBarrel... barrels) {
        final ScoringSnapshotContext context = ScoringSnapshotContext.prepare(
                snapshot(barrels),
                FIELD_ID,
                ScoringOptions.defaults());
        return PreparedTermScorer.prepareExactTerm(context, TERM_HIGH, TERM_LOW);
    }

    private static PreparedTermScorer prepareTfIdf(final ExecutionBarrel... barrels) {
        final ScoringSnapshotContext context = ScoringSnapshotContext.prepare(
                snapshot(barrels),
                FIELD_ID,
                ScoringOptions.tfIdf());
        return PreparedTermScorer.prepareExactTerm(context, TERM_HIGH, TERM_LOW);
    }

    private static PreparedTermScorer prepareWithTermEntry(final FakeTermEntry termEntry) {
        final FakeBarrel barrel = new FakeBarrel(
                2,
                ExecutionScoringFieldStatistics.measured(2L, 2L),
                1L,
                measuredLengths(1, 1),
                ProbeMode.NORMAL);
        barrel.termEntry = termEntry;
        return prepareBm25(barrel);
    }

    private static ExecutionSnapshot snapshot(final ExecutionBarrel... barrels) {
        return new FakeSnapshot(barrels);
    }

    private static FakeBarrel barrel(
            final int maxDoc,
            final ExecutionScoringFieldStatistics fieldStatistics,
            final long documentFrequency,
            final ExecutionFieldLengths fieldLengths) {
        return new FakeBarrel(maxDoc, fieldStatistics, documentFrequency, fieldLengths, true);
    }

    private static ExecutionFieldLengths measuredLengths(final int... lengths) {
        return localDocId -> lengths[localDocId];
    }

    private static ExecutionFieldLengths constantLength(final int length) {
        return localDocId -> length;
    }

    private static void assertClose(final double expected, final double actual) {
        assertEquals(expected, actual, EPSILON);
    }

    private static final class FakeSnapshot implements ExecutionSnapshot {

        private final ExecutionBarrel[] barrels;

        private FakeSnapshot(final ExecutionBarrel[] barrels) {
            this.barrels = Objects.requireNonNull(barrels, "barrels");
        }

        @Override
        public int barrelCount() {
            return this.barrels.length;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            Objects.checkIndex(index, this.barrels.length);
            return this.barrels[index];
        }
    }

    private static class FakeBarrel implements ExecutionBarrel {

        private final int maxDoc;
        private final FakeStatistics statistics;
        private FakeTermEntry termEntry;
        private int bindCount;

        private FakeBarrel(
                final int maxDoc,
                final ExecutionScoringFieldStatistics fieldStatistics,
                final long documentFrequency,
                final ExecutionFieldLengths fieldLengths,
                final boolean fieldLengthViewSupported) {
            this(maxDoc, fieldStatistics, documentFrequency, fieldLengths,
                    fieldLengthViewSupported ? ProbeMode.NORMAL : ProbeMode.UNSUPPORTED);
        }

        private FakeBarrel(
                final int maxDoc,
                final ExecutionScoringFieldStatistics fieldStatistics,
                final long documentFrequency,
                final ExecutionFieldLengths fieldLengths,
                final ProbeMode probeMode) {
            this.maxDoc = maxDoc;
            this.statistics = new FakeStatistics(maxDoc, fieldStatistics, fieldLengths, probeMode);
            this.termEntry = new FakeTermEntry(FIELD_ID, TERM_HIGH, TERM_LOW, documentFrequency,
                    documentFrequency > 0L);
        }

        @Override
        public long barrelId() {
            return 1L;
        }

        @Override
        public long barrelGeneration() {
            return 1L;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public ExecutionTermEntry bindExactTerm(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            this.bindCount++;
            return this.termEntry;
        }

        @Override
        public boolean isLive(final int localDocId) {
            return true;
        }

        @Override
        public ExecutionScoringStatistics scoringStatistics() {
            return this.statistics;
        }

        @Override
        public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
            sink.accept(barrelId(), barrelGeneration(), localDocId);
        }
    }

    private static final class FakeStatistics implements ExecutionScoringStatistics {

        private final int maxDoc;
        private final ExecutionScoringFieldStatistics fieldStatistics;
        private final ExecutionFieldLengths fieldLengths;
        private final ProbeMode probeMode;
        private int fieldStatisticsCalls;
        private int bindFieldLengthViewCalls;

        private FakeStatistics(
                final int maxDoc,
                final ExecutionScoringFieldStatistics fieldStatistics,
                final ExecutionFieldLengths fieldLengths,
                final ProbeMode probeMode) {
            this.maxDoc = maxDoc;
            this.fieldStatistics = Objects.requireNonNull(fieldStatistics, "fieldStatistics");
            this.fieldLengths = Objects.requireNonNull(fieldLengths, "fieldLengths");
            this.probeMode = Objects.requireNonNull(probeMode, "probeMode");
        }

        @Override
        public ExecutionScoringBarrelStatistics barrelStatistics() {
            return ExecutionScoringBarrelStatistics.unavailable();
        }

        @Override
        public ExecutionScoringFieldStatistics fieldStatistics(final int fieldId) {
            this.fieldStatisticsCalls++;
            return this.fieldStatistics;
        }

        @Override
        public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
            return ExecutionDocumentFieldStatistics.measuredInt32FieldLength();
        }

        @Override
        public long termDocumentFrequency(final int fieldId, final long termHashHigh, final long termHashLow) {
            throw new AssertionError("G9c preparation must use bound ExecutionTermEntry document frequency.");
        }

        @Override
        public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
            this.bindFieldLengthViewCalls++;
            if (this.probeMode == ProbeMode.UNSUPPORTED) {
                target.clear();
                return false;
            }
            if (this.probeMode == ProbeMode.TRUE_UNBOUND) {
                target.clear();
                return true;
            }
            if (this.probeMode == ProbeMode.MISMATCHED_PROFILE) {
                target.bindConstantLength(this.maxDoc, 1);
                return true;
            }
            if (this.fieldStatistics.documentFieldProfile()
                    == ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH) {
                target.bindConstantLength(this.maxDoc, this.fieldStatistics.constantLength());
            } else {
                target.bindMeasuredInt32(this.maxDoc, this.fieldLengths);
            }
            return true;
        }
    }

    private enum ProbeMode {
        NORMAL,
        UNSUPPORTED,
        TRUE_UNBOUND,
        MISMATCHED_PROFILE
    }

    private static final class FakeTermEntry implements ExecutionTermEntry {

        private final int fieldId;
        private final long termHashHigh;
        private final long termHashLow;
        private final long documentFrequency;
        private final boolean present;

        private FakeTermEntry(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final long documentFrequency,
                final boolean present) {
            this.fieldId = fieldId;
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.documentFrequency = documentFrequency;
            this.present = present;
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
            return this.present;
        }

        @Override
        public long termDocumentFrequency() {
            return this.documentFrequency;
        }

        @Override
        public ExecutionPostingCursor openCursor() {
            return EmptyCursor.INSTANCE;
        }
    }

    private enum EmptyCursor implements ExecutionPostingCursor {
        INSTANCE;

        @Override
        public int next() {
            return NO_MORE_DOCS;
        }

        @Override
        public int advanceTo(final int targetLocalDocId) {
            return NO_MORE_DOCS;
        }

        @Override
        public int localDocId() {
            return NO_MORE_DOCS;
        }

        @Override
        public int frequency() {
            return 0;
        }

        @Override
        public boolean exhausted() {
            return true;
        }
    }
}

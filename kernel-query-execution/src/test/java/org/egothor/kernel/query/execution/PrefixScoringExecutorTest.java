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
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.term.FieldTermKey;
import org.junit.jupiter.api.Test;

final class PrefixScoringExecutorTest {

    private static final int FIELD_ID = 2;
    private static final long HASH_HIGH = 0L;
    private static final long ALPHA = 11L;
    private static final long ALPINE = 13L;
    private static final long BETA = 17L;
    private static final double EPSILON = 1.0E-12D;

    @Test
    void perfP02MergesOnlyContributingTerms() {
        for (final int width : new int[] {2, 8, 32, 128}) {
            for (final boolean overlap : new boolean[] {false, true}) {
                final int maxDoc = 4 * width + 1;
                final long[] lows = new long[width];
                final TermData[] lists = new TermData[width + 1];
                final double[] contributions = new double[maxDoc];
                final int[] merged = new int[maxDoc];
                double absent = 1.0;
                for (int term = 0; term < width; term++) {
                    final int[] ids = new int[4];
                    final int[] frequencies = new int[4];
                    for (int j = 0; j < 4; j++) {
                        ids[j] = overlap ? j : width * j + term;
                        frequencies[j] = 1 + (term + j) % 7;
                        contributions[ids[j]] += (1 + Math.log(frequencies[j])) * Math.log(maxDoc / 4.0);
                        merged[ids[j]] += frequencies[j];
                    }
                    lows[term] = 100 + term;
                    lists[term] = term(lows[term], ids, frequencies, 4L);
                    absent *= 1.0 - 4.0 / maxDoc;
                }
                lists[width] = term(ALPHA, new int[] {0, maxDoc - 1}, new int[] {1, 1}, 2);
                final int[] lengths = new int[maxDoc];
                java.util.Arrays.fill(lengths, 8);
                final ExecutionSnapshot snapshot = snapshot(new FakeBarrel(lengths, lists));
                assertEquals(1, snapshot.barrelCount());
                for (final PrefixScoringMode mode : PrefixScoringMode.values()) {
                    final PrefixExpansionResult expansion = PrefixExpansionResult.success(FIELD_ID, mode, width,
                            new long[width], lows, new boolean[] {true}, SearchDiagnostics.empty());
                    final ExactBooleanExecutionResult result = new PrefixScoringExecutor().execute(snapshot, expansion,
                            maxDoc, ScoringOptions.tfIdf());
                    assertEquals(overlap ? 4 : 4 * width, result.totalHits());
                    final boolean[] seen = new boolean[maxDoc];
                    for (final ExactBooleanExecutionHit hit : result.hits()) {
                        final int doc = hit.localDocId();
                        assertEquals(false, seen[doc]);
                        seen[doc] = true;
                        final double expected = mode == PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY
                                ? contributions[doc] : (1 + Math.log(merged[doc])) * Math.log(maxDoc / (maxDoc * (1 - absent)));
                        assertEquals(Double.doubleToRawLongBits(expected), Double.doubleToRawLongBits(hit.score()));
                    }
                    final BoundExactBooleanQuery prefix = new BoundExactBooleanQuery.BoundPrefix(FIELD_ID, expansion, 1);
                    final BoundExactBooleanQuery anchor = new BoundExactBooleanQuery.BoundExactTerm(key(ALPHA), 0);
                    for (final boolean negative : new boolean[] {false, true}) {
                        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(anchor,
                                negative ? new BoundExactBooleanQuery.BoundExactNot(prefix) : prefix));
                        final ExactBooleanExecutionResult filtered = new ExactBooleanExecutor().execute(snapshot, query,
                                maxDoc, ScoringOptions.booleanFilter(), null);
                        assertEquals(1, filtered.totalHits());
                        assertEquals(negative ? maxDoc - 1 : 0, filtered.hits().getFirst().localDocId());
                    }
                }
            }
        }
    }

    @Test
    void independentPrefixScoringSumsAcceptedTermContributions() {
        final PrefixScoringExecutor executor = new PrefixScoringExecutor();
        final FakeBarrel barrel = new FakeBarrel(
                new int[] {3, 1, 1},
                term(ALPHA, new int[] {0, 1}, new int[] {2, 1}, 2L),
                term(ALPINE, new int[] {0, 2}, new int[] {1, 1}, 2L));

        final ExactBooleanExecutionResult result = executor.execute(
                snapshot(barrel),
                expansion(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY),
                10,
                ScoringOptions.defaults());

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(3L, result.totalHits());
        assertEquals(0L, result.estimatedPrefixDocumentFrequencyCount());
        assertClose(
                bm25(3.0D, 2.0D, 3.0D, 2.0D, 5.0D / 3.0D)
                        + bm25(3.0D, 2.0D, 3.0D, 1.0D, 5.0D / 3.0D),
                scoreFor(result, 0));
    }

    @Test
    void mergedPrefixScoringUsesEstimatedUnionDfAndDiffersFromIndependentMode() {
        final PrefixScoringExecutor executor = new PrefixScoringExecutor();
        final ExecutionSnapshot snapshot = snapshot(new FakeBarrel(
                new int[] {3, 1, 1},
                term(ALPHA, new int[] {0, 1}, new int[] {2, 1}, 2L),
                term(ALPINE, new int[] {0, 2}, new int[] {1, 1}, 2L)));

        final ExactBooleanExecutionResult independent = executor.execute(
                snapshot,
                expansion(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY),
                10,
                ScoringOptions.defaults());
        final ExactBooleanExecutionResult merged = executor.execute(
                snapshot,
                expansion(PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES),
                10,
                ScoringOptions.defaults());

        final double estimatedDf = 3.0D * (1.0D - (1.0D - 2.0D / 3.0D) * (1.0D - 2.0D / 3.0D));
        assertEquals(ExactBooleanExecutionStatus.SUCCESS, merged.status());
        assertEquals(1L, merged.estimatedPrefixDocumentFrequencyCount());
        assertClose(bm25(3.0D, estimatedDf, 3.0D, 3.0D, 5.0D / 3.0D), scoreFor(merged, 0));
        assertNotEquals(scoreFor(independent, 0), scoreFor(merged, 0));
    }

    @Test
    void tfIdfPrefixScoringDoesNotRequireFieldLengthView() {
        final PrefixScoringExecutor executor = new PrefixScoringExecutor();
        final FakeBarrel barrel = new FakeBarrel(
                new int[] {ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE, 1, 1},
                false,
                term(ALPHA, new int[] {0, 1}, new int[] {2, 1}, 2L),
                term(ALPINE, new int[] {0, 2}, new int[] {1, 1}, 2L));

        final ExactBooleanExecutionResult result = executor.execute(
                snapshot(barrel),
                expansion(PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES),
                10,
                ScoringOptions.tfIdf());

        final double estimatedDf = 3.0D * (1.0D - (1.0D - 2.0D / 3.0D) * (1.0D - 2.0D / 3.0D));
        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertClose((1.0D + Math.log(3.0D)) * Math.log(3.0D / estimatedDf), scoreFor(result, 0));
    }

    @Test
    void bm25PrefixScoringFailsWhenFieldLengthViewIsUnavailable() {
        final PrefixScoringExecutor executor = new PrefixScoringExecutor();
        final FakeBarrel barrel = new FakeBarrel(
                new int[] {1, 1, 1},
                false,
                term(ALPHA, new int[] {0}, new int[] {1}, 1L),
                term(ALPINE, new int[] {1}, new int[] {1}, 1L));

        final ExactBooleanExecutionResult result = executor.execute(
                snapshot(barrel),
                expansion(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY),
                10,
                ScoringOptions.defaults());

        assertEquals(ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE, result.status());
    }

    @Test
    void negativePrefixClauseIsMatcherOnlyAndDoesNotRequireScoringStatistics() {
        final BoundExactBooleanQuery exact = new BoundExactBooleanQuery.BoundExactTerm(key(ALPHA), 0);
        final BoundExactBooleanQuery negativePrefix = new BoundExactBooleanQuery.BoundExactNot(
                new BoundExactBooleanQuery.BoundPrefix(
                        FIELD_ID,
                        PrefixExpansionResult.success(
                                FIELD_ID,
                                PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY,
                                1,
                                new long[] {HASH_HIGH},
                                new long[] {BETA},
                                new boolean[] {true},
                                SearchDiagnostics.empty()),
                        1));
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(exact, negativePrefix));
        final FakeBarrel barrel = new FakeBarrel(
                new int[] {1, 1},
                term(ALPHA, new int[] {0, 1}, new int[] {1, 1}, 2L),
                term(BETA, new int[] {1}, new int[] {1}, ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN));

        final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(
                snapshot(barrel),
                query,
                10,
                ScoringOptions.tfIdf(),
                null);

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(1L, result.totalHits());
        assertEquals(0, result.hits().get(0).localDocId());
    }

    private static PrefixExpansionResult expansion(final PrefixScoringMode scoringMode) {
        return PrefixExpansionResult.success(
                FIELD_ID,
                scoringMode,
                2,
                new long[] {HASH_HIGH, HASH_HIGH},
                new long[] {ALPHA, ALPINE},
                new boolean[] {true},
                SearchDiagnostics.empty());
    }

    private static FieldTermKey key(final long termHashLow) {
        return new FieldTermKey(FIELD_ID, HASH_HIGH, termHashLow);
    }

    private static TermData term(
            final long termHashLow,
            final int[] localDocIds,
            final int[] frequencies,
            final long documentFrequency) {
        return new TermData(termHashLow, localDocIds, frequencies, documentFrequency);
    }

    private static ExecutionSnapshot snapshot(final ExecutionBarrel barrel) {
        return new SingleBarrelSnapshot(barrel);
    }

    private static double bm25(
            final double fieldDocumentCount,
            final double documentFrequency,
            final double documentFieldLength,
            final double termFrequency,
            final double averageFieldLength) {
        final double idf = Math.log((fieldDocumentCount - documentFrequency + 0.5D)
                / (documentFrequency + 0.5D));
        return idf * ((termFrequency * (1.2D + 1.0D))
                / (termFrequency + 1.2D * (1.0D - 0.75D + 0.75D * documentFieldLength / averageFieldLength)));
    }

    private static double scoreFor(final ExactBooleanExecutionResult result, final int localDocId) {
        for (final ExactBooleanExecutionHit hit : result.hits()) {
            if (hit.localDocId() == localDocId) {
                return hit.score();
            }
        }
        throw new AssertionError("Missing hit for localDocId " + localDocId);
    }

    private static void assertClose(final double expected, final double actual) {
        assertEquals(expected, actual, EPSILON);
    }

    private record TermData(
            long termHashLow,
            int[] localDocIds,
            int[] frequencies,
            long documentFrequency) {
    }

    private static final class SingleBarrelSnapshot implements ExecutionSnapshot {

        private final ExecutionBarrel barrel;

        private SingleBarrelSnapshot(final ExecutionBarrel barrel) {
            this.barrel = Objects.requireNonNull(barrel, "barrel");
        }

        @Override
        public int barrelCount() {
            return 1;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            Objects.checkIndex(index, 1);
            return this.barrel;
        }
    }

    private static final class FakeBarrel implements ExecutionBarrel {

        private final int[] fieldLengths;
        private final boolean bindFieldLengthView;
        private final TermData[] terms;

        private FakeBarrel(final int[] fieldLengths, final TermData... terms) {
            this(fieldLengths, true, terms);
        }

        private FakeBarrel(
                final int[] fieldLengths,
                final boolean bindFieldLengthView,
                final TermData... terms) {
            this.fieldLengths = fieldLengths;
            this.bindFieldLengthView = bindFieldLengthView;
            this.terms = terms;
        }

        @Override
        public long barrelId() {
            return 7L;
        }

        @Override
        public long barrelGeneration() {
            return 1L;
        }

        @Override
        public int maxDoc() {
            return this.fieldLengths.length;
        }

        @Override
        public ExecutionTermEntry bindExactTerm(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            for (final TermData term : this.terms) {
                if (fieldId == FIELD_ID && termHashHigh == HASH_HIGH && term.termHashLow == termHashLow) {
                    return new FakeTermEntry(fieldId, termHashHigh, termHashLow, term);
                }
            }
            return ExecutionTermEntry.absent(fieldId, termHashHigh, termHashLow);
        }

        @Override
        public boolean isLive(final int localDocId) {
            return true;
        }

        @Override
        public ExecutionScoringStatistics scoringStatistics() {
            return new FakeScoringStatistics(this.fieldLengths, this.bindFieldLengthView);
        }

        @Override
        public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
            sink.accept(barrelId(), 0L, localDocId);
        }
    }

    private static final class FakeScoringStatistics implements ExecutionScoringStatistics {

        private final int[] fieldLengths;
        private final boolean bindFieldLengthView;

        private FakeScoringStatistics(final int[] fieldLengths, final boolean bindFieldLengthView) {
            this.fieldLengths = fieldLengths;
            this.bindFieldLengthView = bindFieldLengthView;
        }

        @Override
        public ExecutionScoringBarrelStatistics barrelStatistics() {
            return ExecutionScoringBarrelStatistics.unavailable();
        }

        @Override
        public ExecutionScoringFieldStatistics fieldStatistics(final int fieldId) {
            long lengthSum = 0L;
            for (final int fieldLength : this.fieldLengths) {
                lengthSum = Math.addExact(lengthSum, Math.max(1, fieldLength));
            }
            return ExecutionScoringFieldStatistics.measured(this.fieldLengths.length, lengthSum);
        }

        @Override
        public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
            return ExecutionDocumentFieldStatistics.measuredInt32FieldLength();
        }

        @Override
        public long termDocumentFrequency(final int fieldId, final long termHashHigh, final long termHashLow) {
            return ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN;
        }

        @Override
        public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
            Objects.requireNonNull(target, "target");
            if (!this.bindFieldLengthView) {
                return false;
            }
            target.bindMeasuredInt32(this.fieldLengths.length, localDocId -> this.fieldLengths[localDocId]);
            return true;
        }
    }

    private static final class FakeTermEntry implements ExecutionTermEntry {

        private final int fieldId;
        private final long termHashHigh;
        private final long termHashLow;
        private final TermData term;

        private FakeTermEntry(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final TermData term) {
            this.fieldId = fieldId;
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.term = term;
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
            return this.term.localDocIds.length > 0;
        }

        @Override
        public long termDocumentFrequency() {
            return this.term.documentFrequency;
        }

        @Override
        public ExecutionPostingCursor openCursor() {
            return new FakeCursor(this.term.localDocIds, this.term.frequencies);
        }
    }

    private static final class FakeCursor implements ExecutionPostingCursor {

        private final int[] localDocIds;
        private final int[] frequencies;
        private int index;
        private int currentLocalDocId = NO_MORE_DOCS;
        private int currentFrequency;
        private boolean exhausted;

        private FakeCursor(final int[] localDocIds, final int[] frequencies) {
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
            this.exhausted = localDocIds.length == 0;
        }

        @Override
        public int next() {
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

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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.TermBindingContext;
import org.egothor.kernel.query.parser.ast.SourceSpan;
import org.junit.jupiter.api.Test;

final class ExecutionTermEntryBindingTest {

    private static final int FIELD_ID = 2;
    private static final long ALPHA = 11L;
    private static final long BETA = 13L;
    private static final long GAMMA = 17L;

    @Test
    void perfP19SharesLengthAcrossScorers() {
        for (final int fields : new int[] {1, 2}) {
            final ArrayList<BoundExactBooleanQuery> nodes = new ArrayList<>();
            for (int i = 0; i < fields; i++) {
                final int field = FIELD_ID + i;
                nodes.add(new BoundExactBooleanQuery.BoundExactTerm(field, 0, ALPHA, i));
                nodes.add(new BoundExactBooleanQuery.BoundPrefix(field, PrefixExpansionResult.success(field,
                        PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES, 1, new long[1], new long[] {BETA},
                        new boolean[] {true, true}, SearchDiagnostics.empty()), i));
                nodes.add(new BoundExactBooleanQuery.BoundPhraseProximity(new BoundPhraseProximityClause.BoundPhrase(
                        field, i, 0, new SourceSpan(0, 1), new long[2], new long[] {ALPHA, BETA}, 2)));
            }
            final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactOr(nodes);
            for (final ScoringOptions options : List.of(ScoringOptions.defaults(), ScoringOptions.tfIdf(),
                    ScoringOptions.booleanFilter())) {
                for (final boolean missing : new boolean[] {false, true}) {
                    final int[][] reads = new int[2][fields];
                    final int[][] binds = new int[2][fields];
                    final ExecutionBarrel[] barrels = new ExecutionBarrel[2];
                    for (int b = 0; b < barrels.length; b++) {
                        final int ordinal = b;
                        barrels[b] = new CountingBarrel() {
                            @Override
                            public long barrelId() {
                                return 7L + ordinal;
                            }

                            @Override
                            public ExecutionTermEntry bindExactTerm(final int field, final long high, final long low) {
                                return new CountingTermEntry(field, high, low, new int[] {1});
                            }

                            @Override
                            public ExecutionScoringStatistics scoringStatistics() {
                                return new TestExecutionScoringStatistics(3, doc -> 2) {
                                    @Override
                                    public boolean bindFieldLengthView(final int field, final ExecutionFieldLengthView view) {
                                        binds[ordinal][field - FIELD_ID]++;
                                        view.bindMeasuredInt32(3, doc -> {
                                            assertEquals(1, doc);
                                            reads[ordinal][field - FIELD_ID]++;
                                            return missing && ordinal == 1 ? ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE
                                                    : 2 + ordinal + field - FIELD_ID;
                                        });
                                        return true;
                                    }
                                };
                            }
                        };
                    }
                    final ExecutionPositionalSnapshot snapshot = new ExecutionPositionalSnapshot() {
                        @Override
                        public int barrelCount() {
                            return barrels.length;
                        }

                        @Override
                        public ExecutionBarrel barrel(final int index) {
                            return barrels[index];
                        }

                        @Override
                        public ExecutionPositionAccess openPositionAccess(final int ordinal) {
                            return BooleanPhraseProximityScaffoldTest.adjacentPositions(ALPHA, BETA, 1, ordinal);
                        }
                    };
                    try (PhraseProximityExecutionContext context = PhraseProximityExecutionContext.forQuery(snapshot,
                            org.egothor.kernel.api.query.PhraseProximityOptions.defaults(), query)) {
                        final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot, query,
                                2, options, context);
                        final boolean bm25 = options.model() == org.egothor.kernel.api.scoring.ScoringModel.BM25;
                        if (missing && bm25) {
                            assertEquals(ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE, result.status());
                            assertEquals(8L, result.failureBarrelId());
                        } else {
                            assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
                            assertEquals(2, result.totalHits());
                            for (final ExactBooleanExecutionHit hit : result.hits()) {
                                assertEquals(1, hit.localDocId());
                            }
                        }
                        for (int b = 0; b < barrels.length; b++) {
                            for (int f = 0; f < fields; f++) {
                                assertEquals(bm25 ? 2 : 0, binds[b][f]);
                                assertEquals(bm25 && (!missing || b == 0 || f == 0) ? 1 : 0, reads[b][f]);
                            }
                        }
                        if (!result.hits().isEmpty()) {
                            final long[] expected = switch (options.model()) {
                                case BM25 -> fields == 1 ? new long[] {4612755299786632872L, 4611808961505886852L}
                                        : new long[] {4616785730273630358L, 4615763909302839763L};
                                case TF_IDF -> fields == 1 ? new long[] {4616164812332864269L, 4616164812332864269L}
                                        : new long[] {4620668411960234764L, 4620668411960234764L};
                                case BOOLEAN_FILTER -> new long[2];
                            };
                            for (int rank = 0; rank < expected.length; rank++) {
                                assertEquals(7L + rank, result.hits().get(rank).barrelId());
                                assertEquals(expected[rank], Double.doubleToRawLongBits(result.hits().get(rank).score()));
                            }
                        }
                        System.out.println("fields=" + fields + " model=" + options.model() + " missing=" + missing
                                + " binds=" + java.util.Arrays.deepToString(binds)
                                + " reads=" + java.util.Arrays.deepToString(reads) + " bits=" + result.hits().stream()
                                        .map(hit -> Double.doubleToRawLongBits(hit.score())).toList());
                    }
                }
            }
        }
    }

    @Test
    void perfP17BindsClauseAndFieldSlots() {
        for (final int count : new int[] {1, 4, 16}) {
            for (final boolean repeat : new boolean[] {false, true}) {
                final CountingBarrel barrel = new CountingBarrel() {
                    @Override
                    public ExecutionTermEntry bindExactTerm(final int field, final long high, final long low) {
                        return new CountingTermEntry(field, high, low, new int[] {1});
                    }
                };
                final ExecutionSnapshot snapshot = snapshot(barrel);
                final ArrayList<BoundExactBooleanQuery> nodes = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    final int field = FIELD_ID + (repeat ? 0 : i / 2);
                    final PrefixScoringMode mode = repeat || i % 2 == 0 ? PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES
                            : PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY;
                    nodes.add(new BoundExactBooleanQuery.BoundPrefix(field, PrefixExpansionResult.success(field, mode, 2,
                            new long[2], new long[] {ALPHA, BETA}, new boolean[] {true}, SearchDiagnostics.empty()), i));
                    nodes.add(new BoundExactBooleanQuery.BoundPhraseProximity(new BoundPhraseProximityClause.BoundPhrase(
                            field, i, 2 * i, new SourceSpan(0, 1), new long[2], new long[] {ALPHA, BETA}, 2,
                            new int[] {0, repeat ? 1 : 1 + i % 2})));
                }
                final ExactBooleanScoringContext context = ExactBooleanScoringContext.prepare(snapshot,
                        new BoundExactBooleanQuery.BoundExactOr(nodes), ScoringOptions.defaults());
                assertTrue(context.prepared());
                for (int i = 0; i < count; i++) {
                    final BoundExactBooleanQuery.BoundPrefix prefix = (BoundExactBooleanQuery.BoundPrefix) nodes.get(2 * i);
                    final BoundExactBooleanQuery.BoundPhraseProximity phrase =
                            (BoundExactBooleanQuery.BoundPhraseProximity) nodes.get(2 * i + 1);
                    final PreparedPrefixScorer ps = context.prefixScorer(prefix);
                    final PreparedPhraseProximityScorer qs = context.phraseProximityScorer(phrase);
                    if (i > 0) {
                        final PreparedPrefixScorer firstPrefix = context.prefixScorer(
                                (BoundExactBooleanQuery.BoundPrefix) nodes.getFirst());
                        final PreparedPhraseProximityScorer firstPhrase = context.phraseProximityScorer(
                                (BoundExactBooleanQuery.BoundPhraseProximity) nodes.get(1));
                        assertEquals(repeat, firstPrefix == ps);
                        assertEquals(repeat, firstPhrase == qs);
                    }
                    assertEquals(i, phrase.clause().clauseId());
                    assertEquals(prefix.fieldId(), ps.fieldId());
                    assertEquals(phrase.clause().fieldId(), qs.fieldId());
                    assertEquals(prefix.expansion().scoringMode(), ps.scoringMode());
                    assertEquals(1, ps.termEntry(0, 0).termDocumentFrequency());
                    assertEquals(1, qs.termEntry(1, 0).termDocumentFrequency());
                    final ExactBooleanScoringContext reference = ExactBooleanScoringContext.prepare(snapshot,
                            new BoundExactBooleanQuery.BoundExactOr(List.of(prefix, phrase)), ScoringOptions.defaults());
                    assertEquals(Double.doubleToRawLongBits(reference.phraseProximityScorer(phrase).score(1, 2)),
                            Double.doubleToRawLongBits(qs.score(1, 2)));
                    final PreparedPrefixScorer expected = reference.prefixScorer(prefix);
                    assertEquals(Double.doubleToRawLongBits(prefixScore(expected)), Double.doubleToRawLongBits(prefixScore(ps)));
                }
                assertEquals(count, context.estimatedPhraseProximityDocumentFrequencyCount());
                assertEquals(repeat ? count : (count + 1) / 2, context.estimatedPrefixDocumentFrequencyCount());
            }
        }
    }

    private static double prefixScore(final PreparedPrefixScorer scorer) {
        return scorer.estimatedDocumentFrequency() ? scorer.scoreMerged(1, 2) : scorer.scoreIndependent(0, 1, 2);
    }

    @Test
    void reviewF0011SharesThePositionedCursorForMatchingAndScoring() {
        final CountingBarrel barrel = new CountingBarrel();
        final BoundExactBooleanQuery term = exact(ALPHA, 0);
        final ExecutionSnapshot snapshot = snapshot(barrel);
        final ExactBooleanScoringContext context = ExactBooleanScoringContext.prepare(snapshot, term, ScoringOptions.tfIdf());
        final BoundExactBooleanQuery.G9BarrelScorer scorer = BoundExactBooleanQuery.g9Scorer(term, context,
                new TermBindingContext(barrel, 1), 0, null);
        for (final int doc : new int[] {0, 2}) {
            assertEquals(doc, scorer.advanceCandidate(doc));
            assertTrue(scorer.matches(doc));
            final double score = scorer.score(doc);
            assertTrue(scorer.matches(doc));
            assertEquals(score, scorer.score(doc));
        }
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, scorer.advanceCandidate(3));
        assertEquals(1, barrel.entry(ALPHA).openCursorCount);
    }

    @Test
    void reviewF0012MissingLastOperandOpensNoCursors() {
        final CountingBarrel barrel = new CountingBarrel();
        final ExactBooleanExecutor executor = new ExactBooleanExecutor();
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                exact(ALPHA, 0), exact(BETA, 1), exact(GAMMA, 2)));
        assertEquals(0L, executor.execute(snapshot(barrel), query, 10).totalHits());
        assertEquals(0, barrel.entry(ALPHA).openCursorCount);
        assertEquals(0, barrel.entry(BETA).openCursorCount);
        assertEquals(0, barrel.entry(GAMMA).openCursorCount);
    }

    @Test
    void reviewF0027UsesOneLengthPerDistinctFieldAndMatchingDocument() {
        final int[] reads = {0};
        final CountingBarrel barrel = new CountingBarrel() {
            @Override
            public ExecutionScoringStatistics scoringStatistics() {
                return TestExecutionScoringStatistics.measured(maxDoc(), doc -> {
                    reads[0]++;
                    return 2;
                });
            }

            @Override
            public ExecutionTermEntry bindExactTerm(final int field, final long high, final long low) {
                return new CountingTermEntry(field, high, low, new int[] {1});
            }
        };
        final BoundExactBooleanQuery and = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                exact(ALPHA, 0), exact(BETA, 1), new BoundExactBooleanQuery.BoundExactTerm(
                        FIELD_ID + 1, 0L, GAMMA, 2)));
        final ExactBooleanExecutor executor = new ExactBooleanExecutor();
        assertEquals(1L, executor.execute(snapshot(barrel), and, 1).totalHits());
        // The statistics fixture also scans maxDoc lengths once for each field during preparation.
        assertEquals(2 * barrel.maxDoc() + 2, reads[0]);
        reads[0] = 0;
        assertEquals(1L, executor.execute(snapshot(barrel), and, 1, ScoringOptions.tfIdf(), null).totalHits());
        assertEquals(2 * barrel.maxDoc(), reads[0]);
    }

    @Test
    void reviewF0013BindsUniqueStructuralKeysOnceForWideConjunctions() {
        for (final int count : new int[] {16, 64, 256}) {
            final ArrayList<BoundExactBooleanQuery> terms = new ArrayList<>();
            final int[] binds = new int[count];
            final CountingBarrel barrel = new CountingBarrel() {
                @Override
                public ExecutionTermEntry bindExactTerm(final int field, final long high, final long low) {
                    binds[Math.toIntExact(low) * 2 + field - FIELD_ID]++;
                    return new CountingTermEntry(field, high, low, new int[] {1});
                }
            };
            for (int index = 0; index < count; index++) {
                terms.add(new BoundExactBooleanQuery.BoundExactTerm(
                        FIELD_ID + index % 2, 0L, index / 2, index));
            }
            final ExactBooleanExecutor executor = new ExactBooleanExecutor();
            final BoundExactBooleanQuery and = new BoundExactBooleanQuery.BoundExactAnd(terms);
            final ExactBooleanExecutionResult result = executor.execute(snapshot(barrel), and, 2);
            assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
            assertEquals(1L, result.totalHits());
            for (final int bindCount : binds) {
                assertEquals(1, bindCount);
            }
            terms.add(new BoundExactBooleanQuery.BoundExactTerm(FIELD_ID, 0L, 0L, count));
            final ExactBooleanScoringContext context = ExactBooleanScoringContext.prepare(snapshot(barrel),
                    new BoundExactBooleanQuery.BoundExactAnd(terms), ScoringOptions.defaults());
            assertEquals(count, context.uniqueTermCount());
            assertEquals(context.scorer((BoundExactBooleanQuery.BoundExactTerm) terms.getFirst()),
                    context.scorer((BoundExactBooleanQuery.BoundExactTerm) terms.getLast()));
        }
    }

    @Test
    void exactTermExecutorBindsTermOnceAndOpensCursorFromBinding() {
        final CountingBarrel barrel = new CountingBarrel();

        final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                snapshot(barrel),
                new ExactTermExecutionRequest(key(ALPHA), 10));

        assertEquals(ExactTermExecutionStatus.SUCCESS, result.status());
        assertEquals(1, barrel.bindCount(ALPHA));
        assertEquals(1, barrel.entry(ALPHA).openCursorCount);
    }

    @Test
    void booleanExactExecutionReusesOneBindingForCandidateAndScorerPreparation() {
        final CountingBarrel barrel = new CountingBarrel();
        final BoundExactBooleanQuery query = exact(ALPHA, 0);

        final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot(barrel), query, 10);

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(1, barrel.bindCount(ALPHA));
        assertEquals(1, barrel.entry(ALPHA).openCursorCount);
    }

    @Test
    void prefixExecutionBindsEachAcceptedTermOncePerBarrel() {
        final CountingBarrel barrel = new CountingBarrel();
        final PrefixExpansionResult expansion = PrefixExpansionResult.success(
                FIELD_ID,
                PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES,
                2,
                new long[] {0L, 0L},
                new long[] {ALPHA, BETA},
                new boolean[] {true},
                SearchDiagnostics.empty());
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundPrefix(FIELD_ID, expansion, 0);

        final ExactBooleanExecutionResult result = new ExactBooleanExecutor().execute(snapshot(barrel), query, 10);

        assertEquals(ExactBooleanExecutionStatus.SUCCESS, result.status());
        assertEquals(1, barrel.bindCount(ALPHA));
        assertEquals(1, barrel.bindCount(BETA));
        assertEquals(1, barrel.entry(ALPHA).openCursorCount);
        assertEquals(1, barrel.entry(BETA).openCursorCount);
    }

    @Test
    void phrasePreparationReusesComponentBindingsForCandidateAndScorerPreparation() {
        final CountingBarrel barrel = new CountingBarrel();
        final BoundExactBooleanQuery.BoundPhraseProximity query =
                new BoundExactBooleanQuery.BoundPhraseProximity(new BoundPhraseProximityClause.BoundPhrase(
                        FIELD_ID,
                        0,
                        0,
                        new SourceSpan(0, 1),
                        new long[] {0L, 0L},
                        new long[] {ALPHA, BETA},
                        2));
        final TermBindingContext bindings = new TermBindingContext(barrel, 2);
        final ArrayList<ExecutionTermEntry> candidates = new ArrayList<>(1);

        query.collectCandidateTerms(bindings, 0, candidates);
        query.scorer(bindings, 0, null);

        assertEquals(1, barrel.bindCount(ALPHA));
        assertEquals(1, barrel.bindCount(BETA));
        assertEquals(1, candidates.size());
    }

    @Test
    void scoringPreparationReusesSharedExactAndPhraseComponentTerm() {
        final CountingBarrel barrel = new CountingBarrel();
        final BoundExactBooleanQuery query = new BoundExactBooleanQuery.BoundExactAnd(List.of(
                exact(ALPHA, 0),
                new BoundExactBooleanQuery.BoundPhraseProximity(new BoundPhraseProximityClause.BoundPhrase(
                        FIELD_ID,
                        0,
                        1,
                        new SourceSpan(0, 1),
                        new long[] {0L, 0L},
                        new long[] {ALPHA, BETA},
                        2))));

        final ExactBooleanScoringContext context = ExactBooleanScoringContext.prepare(
                snapshot(barrel),
                query,
                ScoringOptions.defaults());

        assertEquals(ScalarScorerPreparationStatus.SUCCESS, context.status());
        assertEquals(1, barrel.bindCount(ALPHA));
        assertEquals(1, barrel.bindCount(BETA));
    }

    @Test
    void missingBoundTermIsDeterministicAndDoesNotUseLegacyLookupPaths() {
        final CountingBarrel barrel = new CountingBarrel();

        final ExecutionTermEntry entry = barrel.bindExactTerm(FIELD_ID, 0L, GAMMA);
        final ExecutionPostingCursor cursor = entry.openCursor();

        assertEquals(1, barrel.bindCount(GAMMA));
        assertEquals(0L, entry.termDocumentFrequency());
        assertEquals(ExecutionPostingCursor.NO_MORE_DOCS, cursor.next());
    }

    @Test
    void executionBarrelExposesNoLegacyStatisticsOrEstimateMethods() {
        for (final Method method : ExecutionBarrel.class.getMethods()) {
            final String name = method.getName();

            assertFalse("fieldLengths".equals(name), "ExecutionBarrel must not expose fieldLengths.");
            assertFalse("fieldLengthOrUnavailable".equals(name),
                    "ExecutionBarrel must not expose fieldLengthOrUnavailable.");
            assertFalse("postingCountEstimate".equals(name),
                    "ExecutionBarrel must not expose postingCountEstimate.");
            assertFalse("openExactCursor".equals(name), "ExecutionBarrel must not expose direct cursor opening.");
        }
    }

    private static BoundExactBooleanQuery.BoundExactTerm exact(final long termHashLow, final int sourceOrder) {
        return new BoundExactBooleanQuery.BoundExactTerm(key(termHashLow), sourceOrder);
    }

    private static FieldTermKey key(final long termHashLow) {
        return new FieldTermKey(FIELD_ID, 0L, termHashLow);
    }

    private static ExecutionSnapshot snapshot(final ExecutionBarrel barrel) {
        return new SingleBarrelSnapshot(barrel);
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

    private static class CountingBarrel implements ExecutionBarrel {

        private final CountingTermEntry alpha = new CountingTermEntry(FIELD_ID, 0L, ALPHA, new int[] {0, 2});
        private final CountingTermEntry beta = new CountingTermEntry(FIELD_ID, 0L, BETA, new int[] {1, 2});
        private final CountingTermEntry gamma = new CountingTermEntry(FIELD_ID, 0L, GAMMA, new int[0]);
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
            return 3;
        }

        @Override
        public ExecutionTermEntry bindExactTerm(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            return entry(termHashLow).bind();
        }

        @Override
        public boolean isLive(final int localDocId) {
            return true;
        }

        @Override
        public ExecutionScoringStatistics scoringStatistics() {
            return TestExecutionScoringStatistics.constant(maxDoc(), 1);
        }

        @Override
        public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
            sink.accept(barrelId(), barrelGeneration(), localDocId);
        }

        private CountingTermEntry entry(final long termHashLow) {
            if (termHashLow == ALPHA) {
                return this.alpha;
            }
            if (termHashLow == BETA) {
                return this.beta;
            }
            return this.gamma;
        }

        private int bindCount(final long termHashLow) {
            return entry(termHashLow).bindCount;
        }
    }

    private static final class CountingTermEntry implements ExecutionTermEntry {

        private final int fieldId;
        private final long termHashHigh;
        private final long termHashLow;
        private final int[] localDocIds;
        private int bindCount;
        private int openCursorCount;

        private CountingTermEntry(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int[] localDocIds) {
            this.fieldId = fieldId;
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.localDocIds = localDocIds;
        }

        private CountingTermEntry bind() {
            this.bindCount++;
            return this;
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
            this.openCursorCount++;
            return new ArrayPostingCursor(this.localDocIds);
        }
    }

    private static final class ArrayPostingCursor implements ExecutionPostingCursor {

        private final int[] localDocIds;
        private int index;
        private int currentLocalDocId = NO_MORE_DOCS;

        private ArrayPostingCursor(final int[] localDocIds) {
            this.localDocIds = localDocIds;
        }

        @Override
        public int next() {
            if (this.index >= this.localDocIds.length) {
                this.currentLocalDocId = NO_MORE_DOCS;
                return NO_MORE_DOCS;
            }
            this.currentLocalDocId = this.localDocIds[this.index];
            this.index++;
            return this.currentLocalDocId;
        }

        @Override
        public int advanceTo(final int targetLocalDocId) {
            if (this.currentLocalDocId != NO_MORE_DOCS && this.currentLocalDocId >= targetLocalDocId) {
                return this.currentLocalDocId;
            }
            while (this.index < this.localDocIds.length && this.localDocIds[this.index] < targetLocalDocId) {
                this.index++;
            }
            return next();
        }

        @Override
        public int localDocId() {
            return this.currentLocalDocId;
        }

        @Override
        public int frequency() {
            return this.currentLocalDocId == NO_MORE_DOCS ? 0 : 1;
        }

        @Override
        public boolean exhausted() {
            return this.currentLocalDocId == NO_MORE_DOCS && this.index >= this.localDocIds.length;
        }
    }
}

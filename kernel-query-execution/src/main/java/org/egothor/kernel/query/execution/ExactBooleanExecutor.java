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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.IntPredicate;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BarrelScorer;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundExactAnd;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundExactTerm;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.G9BarrelScorer;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.TermBindingContext;
import org.egothor.kernel.query.execution.internal.ExactBooleanTopNCollector;
import org.egothor.kernel.query.execution.internal.ScoreAwareTopNCollector;

/**
 * Executes one bound exact, prefix, phrase, or proximity Boolean query over an
 * {@link ExecutionSnapshot}.
 *
 * <p>This executor drives storage-provided exact posting cursors for bound exact atoms, accepted
 * prefix-expanded term identities, and phrase/proximity component exact terms. The executor
 * enumerates only positive candidate posting streams, applies negative clauses as membership
 * filters, enforces {@code liveDocs}, verifies phrase/proximity relationships only through an
 * explicit optional positional context, and uses the G9 score-aware collector for supported
 * BM25/TF-IDF exact, prefix, phrase, and proximity scoring plans. It does not parse query strings,
 * normalize raw query text, perform prefix expansion, execute general wildcard clauses, apply phrase
 * boosts, build CNF optimizer plans, materialize complement lists, or execute full-scan
 * pure-negative queries.</p>
 *
 * <p>Instances are immutable and thread-safe. Each execution allocates query-local primitive
 * collector state and per-barrel cursor state. G9 scoring paths use explicit match state and
 * primitive scored physical hits. Cursor traversal and scoring create no heap objects per posting
 * or per score. Ranking materializes hits after selection. Ordered filters materialize a hit when
 * its rank falls inside the requested window.</p>
 */
final class ExactBooleanExecutor {

    /**
     * Creates a Boolean executor for already-bound exact, prefix, phrase, and proximity clauses.
     */
    ExactBooleanExecutor() {
        // Stateless executor.
    }

    /**
     * Executes a bound exact or exact-plus-prefix Boolean query against a pinned execution
     * snapshot.
     *
     * <p>This source-compatible overload is intended for position-free exact and prefix plans.
     * Bound phrase/proximity plans require the overload that receives an explicit
     * {@link PhraseProximityExecutionContext}.</p>
     *
     * @param snapshot execution snapshot to search
     * @param query bound Boolean plan
     * @param topN positive retained-hit limit
     * @return successful result or a fail-closed field-length-unavailable result
     * @throws NullPointerException if {@code snapshot} or {@code query} is {@code null}
     * @throws IllegalArgumentException if {@code topN} is not positive or {@code query} has no
     *         positive anchor
     */
    ExactBooleanExecutionResult execute(
            final ExecutionSnapshot snapshot,
            final BoundExactBooleanQuery query,
            final int topN) {
        return execute(snapshot, query, topN, ScoringOptions.defaults(), null);
    }

    ExactBooleanExecutionResult execute(
            final ExecutionSnapshot snapshot,
            final BoundExactBooleanQuery query,
            final int topN,
            final PhraseProximityExecutionContext phraseProximityContext) {
        return execute(snapshot, query, topN, ScoringOptions.defaults(), phraseProximityContext);
    }

    ExactBooleanExecutionResult execute(
            final ExecutionSnapshot snapshot,
            final BoundExactBooleanQuery query,
            final int topN,
            final ScoringOptions scoringOptions,
            final PhraseProximityExecutionContext phraseProximityContext) {
        return execute(snapshot, query, topN, 0, scoringOptions, phraseProximityContext);
    }

    ExactBooleanExecutionResult execute(
            final ExecutionSnapshot snapshot,
            final BoundExactBooleanQuery query,
            final int topN,
            final int fromIndex,
            final ScoringOptions scoringOptions,
            final PhraseProximityExecutionContext phraseProximityContext) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(scoringOptions, "scoringOptions");
        if (topN <= 0) {
            throw new IllegalArgumentException("topN must be positive: " + topN);
        }
        if (!query.hasPositiveAnchor()) {
            throw new IllegalArgumentException("Bound Boolean query requires a positive anchor.");
        }
        if (scoringOptions.model() == ScoringModel.BOOLEAN_FILTER) {
            return executeG9(snapshot, query, topN, fromIndex, scoringOptions, phraseProximityContext);
        }
        if (phraseProximityContext != null && query.hasPrefixClause() && !query.supportsG9ExactScoring()) {
            return ExactBooleanExecutionResult.scoringFailure(
                    ExactBooleanExecutionStatus.PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED,
                    -1L,
                    -1L,
                    -1,
                    -1);
        }
        if (query.supportsG9ExactScoring()) {
            return executeG9(snapshot, query, topN, fromIndex, scoringOptions, phraseProximityContext);
        }
        return executeLegacy(snapshot, query, topN, fromIndex, phraseProximityContext);
    }

    private ExactBooleanExecutionResult executeLegacy(
            final ExecutionSnapshot snapshot,
            final BoundExactBooleanQuery query,
            final int topN,
            final int fromIndex,
            final PhraseProximityExecutionContext phraseProximityContext) {
        final ExactBooleanTopNCollector collector = new ExactBooleanTopNCollector(topN);
        final ArrayList<ExecutionTermEntry> candidateTerms = new ArrayList<>(4);
        long totalHits = 0L;

        final int barrelCount = snapshot.barrelCount();
        final TermBindingContext bindings =
                barrelCount == 0 ? null : new TermBindingContext(snapshot, snapshot.barrel(0), 8);
        for (int barrelIndex = 0; barrelIndex < barrelCount; barrelIndex++) {
            final PhraseProximityExecutionContext.BarrelScope scope = phraseProximityContext == null
                    ? null : phraseProximityContext.enterBarrel(barrelIndex);
            try (scope) {
                final ExecutionBarrel barrel;
                if (barrelIndex == 0) {
                    barrel = bindings.barrel();
                } else {
                    barrel = snapshot.barrel(barrelIndex);
                    bindings.reset(barrel);
                }
                final IntPredicate live = barrel.ascendingLiveDocs();
                candidateTerms.clear();
                query.collectCandidateTerms(bindings, barrelIndex, candidateTerms);
                if (candidateTerms.isEmpty()) {
                    continue;
                }
                final CandidateCursorSet candidateCursors = CandidateCursorSet.open(candidateTerms);
                if (candidateCursors.isEmpty()) {
                    continue;
                }
                final BarrelScorer scorer = query.scorer(bindings, barrelIndex, phraseProximityContext);
                int localDocId = candidateCursors.firstLocalDocId();
                while (localDocId != ExecutionPostingCursor.NO_MORE_DOCS) {
                    if (live.test(localDocId)) {
                        final boolean matched = scorer.matches(localDocId);
                        final ExactBooleanExecutionStatus failureStatus = scorer.failureStatus();
                        if (failureStatus == ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE) {
                            return PhraseProximityExecutionContext.finishFailure(phraseProximityContext, ExactBooleanExecutionResult.fieldLengthUnavailable(
                                    barrel.barrelId(),
                                    barrel.barrelGeneration(),
                                    localDocId,
                                    scorer.failureFieldId()));
                        }
                        if (failureStatus != ExactBooleanExecutionStatus.SUCCESS) {
                            return PhraseProximityExecutionContext.finishFailure(phraseProximityContext, ExactBooleanExecutionResult.positionalFailure(
                                    failureStatus,
                                    barrel.barrelId(),
                                    barrel.barrelGeneration(),
                                    localDocId,
                                    scorer.failureFieldId()));
                        }
                        if (matched) {
                            final double score = scorer.score(localDocId);
                            final ExactBooleanExecutionStatus postScoreStatus = scorer.failureStatus();
                            if (postScoreStatus == ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE) {
                                return PhraseProximityExecutionContext.finishFailure(phraseProximityContext, ExactBooleanExecutionResult.fieldLengthUnavailable(
                                        barrel.barrelId(),
                                        barrel.barrelGeneration(),
                                        localDocId,
                                        scorer.failureFieldId()));
                            }
                            if (postScoreStatus != ExactBooleanExecutionStatus.SUCCESS) {
                                return PhraseProximityExecutionContext.finishFailure(phraseProximityContext, ExactBooleanExecutionResult.positionalFailure(
                                        postScoreStatus,
                                        barrel.barrelId(),
                                        barrel.barrelGeneration(),
                                        localDocId,
                                        scorer.failureFieldId()));
                            }
                            collector.offer(barrel.barrelId(), barrelIndex, barrel.barrelGeneration(), localDocId, score);
                            totalHits++;
                        }
                    }
                    localDocId = candidateCursors.advancePast(localDocId);
                }
            }
        }

        return ExactBooleanExecutionResult.success(collector.hits(fromIndex), totalHits);
    }

    private ExactBooleanExecutionResult executeG9(
            final ExecutionSnapshot snapshot,
            final BoundExactBooleanQuery query,
            final int topN,
            final int fromIndex,
            final ScoringOptions scoringOptions,
            final PhraseProximityExecutionContext phraseProximityContext) {
        final boolean membershipOnly = scoringOptions.model() == ScoringModel.BOOLEAN_FILTER;
        final ExactBooleanScoringContext scoringContext = membershipOnly ? null : ExactBooleanScoringContext.prepare(
                snapshot,
                query,
                scoringOptions);
        if (scoringContext != null && !scoringContext.prepared()) {
            return scoringContext.failureResult();
        }
        final ScoreAwareTopNCollector collector = membershipOnly ? null : new ScoreAwareTopNCollector(topN);
        final ArrayList<ExactBooleanExecutionHit> page = membershipOnly ? new ArrayList<>() : null;
        final BoundExactAnd exactAnd = membershipOnly ? null : distinctExactAnd(query, scoringContext);
        long totalHits = 0L;

        final int barrelCount = snapshot.barrelCount();
        final TermBindingContext bindings =
                barrelCount == 0 ? null : new TermBindingContext(snapshot, snapshot.barrel(0), 8);
        for (int barrelIndex = 0; barrelIndex < barrelCount; barrelIndex++) {
            final PhraseProximityExecutionContext.BarrelScope scope = phraseProximityContext == null
                    ? null : phraseProximityContext.enterBarrel(barrelIndex);
            try (scope) {
                final ExecutionBarrel barrel;
                if (barrelIndex == 0) {
                    barrel = bindings.barrel();
                } else {
                    barrel = snapshot.barrel(barrelIndex);
                    bindings.reset(barrel);
                }
                final IntPredicate live = barrel.ascendingLiveDocs();
                if (exactAnd != null) {
                    final ExactAndCursorSet exactAndCursors = ExactAndCursorSet.open(exactAnd, scoringContext, barrelIndex);
                    if (exactAndCursors == null) {
                        continue;
                    }
                    int localDocId = exactAndCursors.advanceTo(0);
                    while (localDocId != ExecutionPostingCursor.NO_MORE_DOCS) {
                        if (live.test(localDocId)) {
                            final ExactBooleanExecutionStatus preScoreStatus = exactAndCursors.failureStatus();
                            if (preScoreStatus != ExactBooleanExecutionStatus.SUCCESS) {
                                return PhraseProximityExecutionContext.finishFailure(phraseProximityContext, g9Failure(
                                        preScoreStatus,
                                        barrel.barrelId(),
                                        barrel.barrelGeneration(),
                                        localDocId,
                                        exactAndCursors.failureFieldId()));
                            }
                            final double score = exactAndCursors.score(localDocId);
                            final ExactBooleanExecutionStatus postScoreStatus = exactAndCursors.failureStatus();
                            if (postScoreStatus != ExactBooleanExecutionStatus.SUCCESS) {
                                return PhraseProximityExecutionContext.finishFailure(phraseProximityContext, g9Failure(
                                        postScoreStatus,
                                        barrel.barrelId(),
                                        barrel.barrelGeneration(),
                                        localDocId,
                                        exactAndCursors.failureFieldId()));
                            }
                            collector.offer(score, barrelIndex, barrel.barrelId(), barrel.barrelGeneration(), localDocId);
                            totalHits++;
                        }
                        if (localDocId == Integer.MAX_VALUE) {
                            break;
                        }
                        localDocId = exactAndCursors.advanceTo(localDocId + 1);
                    }
                    continue;
                }
                final G9BarrelScorer scorer = membershipOnly
                        ? BoundExactBooleanQuery.g9Matcher(query, bindings, barrelIndex, phraseProximityContext)
                        : BoundExactBooleanQuery.g9Scorer(
                        query,
                        scoringContext,
                        bindings,
                        barrelIndex,
                        phraseProximityContext);
                int localDocId = scorer.advanceCandidate(0);
                while (localDocId != ExecutionPostingCursor.NO_MORE_DOCS) {
                    if (live.test(localDocId)) {
                        final boolean matched = scorer.matches(localDocId);
                        final ExactBooleanExecutionStatus preScoreStatus = scorer.failureStatus();
                        if (preScoreStatus != ExactBooleanExecutionStatus.SUCCESS) {
                            return PhraseProximityExecutionContext.finishFailure(phraseProximityContext, g9Failure(
                                    preScoreStatus,
                                    barrel.barrelId(),
                                    barrel.barrelGeneration(),
                                    localDocId,
                                    scorer.failureFieldId()));
                        }
                        if (matched && membershipOnly) {
                            if (totalHits >= fromIndex && totalHits < topN) {
                                page.add(new ExactBooleanExecutionHit(barrel.barrelId(), barrelIndex,
                                        barrel.barrelGeneration(), localDocId, 0.0D));
                            }
                            totalHits++;
                        } else if (matched) {
                            final double score = scorer.score(localDocId);
                            final ExactBooleanExecutionStatus postScoreStatus = scorer.failureStatus();
                            if (postScoreStatus != ExactBooleanExecutionStatus.SUCCESS) {
                                return PhraseProximityExecutionContext.finishFailure(phraseProximityContext, g9Failure(
                                        postScoreStatus,
                                        barrel.barrelId(),
                                        barrel.barrelGeneration(),
                                        localDocId,
                                        scorer.failureFieldId()));
                            }
                            collector.offer(score, barrelIndex, barrel.barrelId(), barrel.barrelGeneration(), localDocId);
                            totalHits++;
                        }
                    }
                    localDocId = localDocId == Integer.MAX_VALUE ? ExecutionPostingCursor.NO_MORE_DOCS
                            : scorer.advanceCandidate(localDocId + 1);
                }
            }
        }

        if (membershipOnly) {
            return ExactBooleanExecutionResult.success(page, totalHits);
        }
        final ScoreAwareTopNCollector.Status status = collector.status();
        return ExactBooleanExecutionResult.success(
                booleanHits(collector.hits(fromIndex)),
                totalHits,
                status.droppedNaNScoreCount(),
                status.positiveInfinityScoreCount(),
                status.negativeInfinityScoreCount(),
                scoringContext.estimatedPrefixDocumentFrequencyCount(),
                scoringContext.estimatedPhraseProximityDocumentFrequencyCount());
    }

    private static ExactBooleanExecutionResult g9Failure(
            final ExactBooleanExecutionStatus status,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final int fieldId) {
        return switch (status) {
            case SCORING_FIELD_STATISTICS_UNAVAILABLE,
                    SCORING_TERM_STATISTICS_UNAVAILABLE,
                    SCORING_FIELD_LENGTH_UNAVAILABLE,
                    SCORING_STATISTICS_INVALID,
                    SCORING_MODEL_UNSUPPORTED,
                    SCORING_RESULT_NON_FINITE,
                    PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE,
                    PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE,
                    PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED ->
                    ExactBooleanExecutionResult.scoringFailure(
                            status,
                            barrelId,
                            barrelGeneration,
                            localDocId,
                            fieldId);
            case FIELD_LENGTH_UNAVAILABLE -> ExactBooleanExecutionResult.fieldLengthUnavailable(
                    barrelId,
                    barrelGeneration,
                    localDocId,
                    fieldId);
            case POSITIONAL_EVIDENCE_UNAVAILABLE,
                    POSITIONAL_EVIDENCE_MALFORMED,
                    POSITIONAL_ACCESS_FAILURE,
                    DECODED_POSITION_LIMIT_EXCEEDED,
                    VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                    UNSUPPORTED_POSITION_STATUS,
                    PHRASE_PROXIMITY_VERIFICATION_FAILED -> ExactBooleanExecutionResult.positionalFailure(
                            status,
                            barrelId,
                            barrelGeneration,
                            localDocId,
                            fieldId);
            case SUCCESS -> throw new IllegalArgumentException("status must describe a G9 execution failure.");
        };
    }

    private static java.util.List<ExactBooleanExecutionHit> booleanHits(
            final java.util.List<ScoreAwareTopNCollector.Hit> retainedHits) {
        final java.util.ArrayList<ExactBooleanExecutionHit> hits =
                new java.util.ArrayList<>(retainedHits.size());
        for (final ScoreAwareTopNCollector.Hit hit : retainedHits) {
            hits.add(new ExactBooleanExecutionHit(
                    hit.barrelId(),
                    hit.barrelOrder(),
                    hit.barrelGeneration(),
                    hit.localDocId(),
                    hit.score()));
        }
        return hits;
    }

    private static BoundExactAnd distinctExactAnd(
            final BoundExactBooleanQuery query, final ExactBooleanScoringContext context) {
        if (!(query instanceof BoundExactAnd and) || and.operands().size() < 2) {
            return null;
        }
        if (context.uniqueTermCount() != and.operands().size()) {
            return null;
        }
        for (final BoundExactBooleanQuery operand : and.operands()) {
            if (!(operand instanceof BoundExactTerm)) {
                return null;
            }
        }
        return and;
    }

    private static final class ExactAndCursorSet {

        private final ExecutionPostingCursor[] cursors;
        private final PreparedTermScorer[] scorers;
        private final ExecutionFieldLengthView[] fieldLengths;
        private final int[] fieldIds;
        private final long[] navigationOrder;
        private final int[] lengthSlots;
        private final int[] currentLengths;
        private final boolean lengthRequired;
        private ExactBooleanExecutionStatus failureStatus = ExactBooleanExecutionStatus.SUCCESS;
        private int failureFieldId = -1;

        private ExactAndCursorSet(
                final ExecutionPostingCursor[] cursors,
                final PreparedTermScorer[] scorers,
                final ExecutionFieldLengthView[] fieldLengths,
                final int[] fieldIds,
                final boolean lengthRequired) {
            this.cursors = cursors;
            this.scorers = scorers;
            this.fieldLengths = fieldLengths;
            this.fieldIds = fieldIds;
            this.lengthRequired = lengthRequired;
            this.navigationOrder = new long[cursors.length];
            this.lengthSlots = new int[cursors.length];
            this.currentLengths = new int[cursors.length];
        }

        private static ExactAndCursorSet open(
                final BoundExactAnd and,
                final ExactBooleanScoringContext context,
                final int barrelIndex) {
            final ExecutionPostingCursor[] cursors = new ExecutionPostingCursor[and.operands().size()];
            final PreparedTermScorer[] scorers = new PreparedTermScorer[cursors.length];
            final ExecutionFieldLengthView[] lengths = new ExecutionFieldLengthView[cursors.length];
            final int[] fieldIds = new int[cursors.length];
            final boolean lengthRequired = context.lengthRequired();
            final ExactAndCursorSet set = new ExactAndCursorSet(cursors, scorers, lengths, fieldIds, lengthRequired);
            for (int index = 0; index < cursors.length; index++) {
                final BoundExactTerm term = (BoundExactTerm) and.operands().get(index);
                final PreparedTermScorer scorer = context.scorer(term);
                if (scorer == null) {
                    return null;
                }
                final ExecutionTermEntry entry = scorer.termEntry(barrelIndex);
                final long df = entry.termDocumentFrequency();
                if (df == 0L) {
                    return null;
                }
                final long bound = df < 0 ? Integer.MAX_VALUE : Math.min(Integer.MAX_VALUE, df);
                set.navigationOrder[index] = (bound << Integer.SIZE) | index;
                scorers[index] = scorer;
                fieldIds[index] = term.fieldId();
            }
            Arrays.sort(set.navigationOrder);
            final FieldTermSlots fields = lengthRequired ? new FieldTermSlots(cursors.length) : null;
            for (int index = 0; index < cursors.length; index++) {
                cursors[index] = scorers[index].termEntry(barrelIndex).openCursor();
                if (lengthRequired) {
                    final int slot = fields.intern(fieldIds[index], 0L, 0L);
                    set.lengthSlots[index] = slot;
                    if (lengths[slot] == null) {
                        lengths[slot] = new ExecutionFieldLengthView();
                        if (!context.barrel(barrelIndex).scoringStatistics().bindFieldLengthView(
                                fieldIds[index], lengths[slot]) && set.failureStatus == ExactBooleanExecutionStatus.SUCCESS) {
                            set.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                            set.failureFieldId = fieldIds[index];
                        }
                    }
                }
            }
            return set;
        }

        private double score(final int localDocId) {
            if (this.failureStatus != ExactBooleanExecutionStatus.SUCCESS) {
                return 0.0D;
            }
            if (this.lengthRequired) {
                for (int slot = 0; slot < this.fieldLengths.length && this.fieldLengths[slot] != null; slot++) {
                    this.currentLengths[slot] = this.fieldLengths[slot].lengthOrUnavailable(localDocId);
                }
            }
            double score = 0.0D;
            for (int index = 0; index < this.cursors.length; index++) {
                final int fieldLength;
                if (this.lengthRequired) {
                    fieldLength = this.currentLengths[this.lengthSlots[index]];
                    if (fieldLength <= 0 || fieldLength == ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE) {
                        this.failureStatus = ExactBooleanExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
                        this.failureFieldId = this.fieldIds[index];
                        return 0.0D;
                    }
                } else {
                    fieldLength = 0;
                }
                try {
                    score += this.scorers[index].score(this.cursors[index].frequency(), fieldLength);
                } catch (final ArithmeticException exception) {
                    this.failureStatus = ExactBooleanExecutionStatus.SCORING_RESULT_NON_FINITE;
                    this.failureFieldId = this.fieldIds[index];
                    return 0.0D;
                } catch (final IllegalArgumentException exception) {
                    this.failureStatus = ExactBooleanExecutionStatus.SCORING_STATISTICS_INVALID;
                    this.failureFieldId = this.fieldIds[index];
                    return 0.0D;
                }
            }
            return score;
        }

        private ExactBooleanExecutionStatus failureStatus() {
            return this.failureStatus;
        }

        private int failureFieldId() {
            return this.failureFieldId;
        }

        private int advanceTo(final int firstLocalDocId) {
            int target = firstLocalDocId;
            while (true) {
                boolean aligned = true;
                for (final long order : this.navigationOrder) {
                    final int index = (int) order;
                    final int localDocId = this.cursors[index].advanceTo(target);
                    if (localDocId == ExecutionPostingCursor.NO_MORE_DOCS) {
                        return ExecutionPostingCursor.NO_MORE_DOCS;
                    }
                    if (localDocId > target) {
                        target = localDocId;
                        aligned = false;
                        break;
                    }
                }
                if (aligned) {
                    return target;
                }
            }
        }
    }

    private static final class CandidateCursorSet {

        private final ExecutionPostingCursor[] cursors;
        private final int[] localDocIds;
        private final int count;

        private CandidateCursorSet(
                final ExecutionPostingCursor[] cursors,
                final int[] localDocIds,
                final int count) {
            this.cursors = cursors;
            this.localDocIds = localDocIds;
            this.count = count;
        }

        private static CandidateCursorSet open(final ArrayList<ExecutionTermEntry> terms) {
            final ExecutionPostingCursor[] cursors = new ExecutionPostingCursor[terms.size()];
            final int[] localDocIds = new int[terms.size()];
            int count = 0;
            for (final ExecutionTermEntry term : terms) {
                if (term.termDocumentFrequency() != 0L) {
                    final ExecutionPostingCursor cursor = term.openCursor();
                    final int localDocId = cursor.next();
                    if (localDocId != ExecutionPostingCursor.NO_MORE_DOCS) {
                        cursors[count] = cursor;
                        localDocIds[count] = localDocId;
                        count++;
                    }
                }
            }
            return new CandidateCursorSet(cursors, localDocIds, count);
        }

        private boolean isEmpty() {
            return this.count == 0;
        }

        private int firstLocalDocId() {
            return minimumLocalDocId();
        }

        private int advancePast(final int localDocId) {
            for (int index = 0; index < this.count; index++) {
                if (this.localDocIds[index] == localDocId) {
                    this.localDocIds[index] = this.cursors[index].next();
                }
            }
            return minimumLocalDocId();
        }

        private int minimumLocalDocId() {
            int minimum = ExecutionPostingCursor.NO_MORE_DOCS;
            for (int index = 0; index < this.count; index++) {
                final int localDocId = this.localDocIds[index];
                if (localDocId != ExecutionPostingCursor.NO_MORE_DOCS
                        && (minimum == ExecutionPostingCursor.NO_MORE_DOCS || localDocId < minimum)) {
                    minimum = localDocId;
                }
            }
            return minimum;
        }
    }
}

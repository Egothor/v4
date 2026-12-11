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

import java.util.Objects;
import org.egothor.kernel.query.execution.BoundExactBooleanQuery.BoundPhraseProximity;

final class PreparedPhraseProximityScorer {

    private static final PreparedTermScorer[] EMPTY_TERM_SCORERS = new PreparedTermScorer[0];

    private final ScalarScorerPreparationStatus status;
    private final ExactBooleanExecutionStatus executionStatus;
    private final BoundPhraseProximity clause;
    private final ScoringSnapshotContext fieldContext;
    private final PreparedTermScorer[] componentScorers;
    private final PreparedVirtualScorer virtualScorer;
    private final int failureBarrelIndex;
    private final int failureFieldId;

    private PreparedPhraseProximityScorer(
            final ScalarScorerPreparationStatus status,
            final ExactBooleanExecutionStatus executionStatus,
            final BoundPhraseProximity clause,
            final ScoringSnapshotContext fieldContext,
            final PreparedTermScorer[] componentScorers,
            final PreparedVirtualScorer virtualScorer,
            final int failureBarrelIndex,
            final int failureFieldId) {
        this.status = Objects.requireNonNull(status, "status");
        this.executionStatus = Objects.requireNonNull(executionStatus, "executionStatus");
        this.clause = Objects.requireNonNull(clause, "clause");
        this.fieldContext = Objects.requireNonNull(fieldContext, "fieldContext");
        this.componentScorers = Objects.requireNonNull(componentScorers, "componentScorers");
        this.virtualScorer = virtualScorer;
        this.failureBarrelIndex = failureBarrelIndex;
        this.failureFieldId = failureFieldId;
    }

    static PreparedPhraseProximityScorer prepare(
            final ScoringSnapshotContext fieldContext,
            final BoundPhraseProximity clause,
            final ExactBooleanScoringContext.PreparedTermScorerCache preparedTerms) {
        Objects.requireNonNull(fieldContext, "fieldContext");
        Objects.requireNonNull(clause, "clause");
        Objects.requireNonNull(preparedTerms, "preparedTerms");
        if (!fieldContext.prepared()) {
            return failure(
                    fieldContext,
                    clause,
                    fieldContext.status(),
                    ExactBooleanScoringContext.executionStatus(fieldContext.status()),
                    fieldContext.failureBarrelIndex(),
                    clause.clause().fieldId());
        }
        final int retainedTermCount = clause.retainedTermCount();
        final PreparedTermScorer[] componentScorers = new PreparedTermScorer[retainedTermCount];
        for (int index = 0; index < retainedTermCount; index++) {
            final PreparedTermScorer scorer = preparedTerms.scorer(
                    fieldContext,
                    clause.clause().fieldId(),
                    clause.clause().termHashHigh(index),
                    clause.clause().termHashLow(index));
            if (scorer.status() == ScalarScorerPreparationStatus.TERM_STATISTICS_ABSENT) {
                return new PreparedPhraseProximityScorer(
                        ScalarScorerPreparationStatus.SUCCESS,
                        ExactBooleanExecutionStatus.SUCCESS,
                        clause,
                        fieldContext,
                        EMPTY_TERM_SCORERS,
                        null,
                        -1,
                        -1);
            }
            if (!scorer.prepared()) {
                return failure(
                        fieldContext,
                        clause,
                        scorer.status(),
                        ExactBooleanScoringContext.executionStatus(scorer.status()),
                        scorer.failureBarrelIndex(),
                        clause.clause().fieldId());
            }
            componentScorers[index] = scorer;
        }
        final double estimatedDocumentFrequency = estimatedDocumentFrequency(
                fieldContext.fieldContext().fieldDocumentCount(),
                componentScorers);
        if (!Double.isFinite(estimatedDocumentFrequency)) {
            return failure(
                    fieldContext,
                    clause,
                    ScalarScorerPreparationStatus.INVALID_STATISTICS,
                    ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE,
                    -1,
                    clause.clause().fieldId());
        }
        final PreparedVirtualScorer virtualScorer = PreparedVirtualScorer.prepare(
                fieldContext,
                estimatedDocumentFrequency);
        if (virtualScorer == null) {
            return failure(
                    fieldContext,
                    clause,
                    ScalarScorerPreparationStatus.INVALID_STATISTICS,
                    ExactBooleanExecutionStatus.PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE,
                    -1,
                    clause.clause().fieldId());
        }
        return new PreparedPhraseProximityScorer(
                ScalarScorerPreparationStatus.SUCCESS,
                ExactBooleanExecutionStatus.SUCCESS,
                clause,
                fieldContext,
                componentScorers,
                virtualScorer,
                -1,
                -1);
    }

    private static double estimatedDocumentFrequency(
            final long fieldDocumentCount,
            final PreparedTermScorer[] componentScorers) {
        if (fieldDocumentCount <= 0L || componentScorers.length == 0) {
            return Double.NaN;
        }
        double patternProbability = 1.0D;
        long minimumComponentDocumentFrequency = Long.MAX_VALUE;
        for (final PreparedTermScorer scorer : componentScorers) {
            final long documentFrequency = scorer.termContext().documentFrequency();
            if (documentFrequency <= 0L || documentFrequency > fieldDocumentCount) {
                return Double.NaN;
            }
            patternProbability *= (double) documentFrequency / (double) fieldDocumentCount;
            if (!Double.isFinite(patternProbability)) {
                return Double.NaN;
            }
            minimumComponentDocumentFrequency = Math.min(minimumComponentDocumentFrequency, documentFrequency);
        }
        double estimatedDocumentFrequency = (double) fieldDocumentCount * patternProbability;
        if (!Double.isFinite(estimatedDocumentFrequency)) {
            return Double.NaN;
        }
        if (estimatedDocumentFrequency < 1.0D) {
            estimatedDocumentFrequency = 1.0D;
        }
        if (estimatedDocumentFrequency > (double) fieldDocumentCount) {
            estimatedDocumentFrequency = (double) fieldDocumentCount;
        }
        if (estimatedDocumentFrequency > (double) minimumComponentDocumentFrequency) {
            estimatedDocumentFrequency = (double) minimumComponentDocumentFrequency;
        }
        return estimatedDocumentFrequency;
    }

    private static PreparedPhraseProximityScorer failure(
            final ScoringSnapshotContext fieldContext,
            final BoundPhraseProximity clause,
            final ScalarScorerPreparationStatus status,
            final ExactBooleanExecutionStatus executionStatus,
            final int failureBarrelIndex,
            final int failureFieldId) {
        return new PreparedPhraseProximityScorer(
                status,
                executionStatus,
                clause,
                fieldContext,
                EMPTY_TERM_SCORERS,
                null,
                failureBarrelIndex,
                failureFieldId);
    }

    boolean prepared() {
        return this.status == ScalarScorerPreparationStatus.SUCCESS;
    }

    boolean hasScoringEvidence() {
        return this.componentScorers.length > 0 && this.virtualScorer != null;
    }

    ScalarScorerPreparationStatus status() {
        return this.status;
    }

    ExactBooleanExecutionStatus executionStatus() {
        return this.executionStatus;
    }

    int failureBarrelIndex() {
        return this.failureBarrelIndex;
    }

    int failureFieldId() {
        return this.failureFieldId;
    }

    boolean lengthRequired() {
        return this.fieldContext.options().model() == org.egothor.kernel.api.scoring.ScoringModel.BM25;
    }

    int fieldId() {
        return this.clause.clause().fieldId();
    }

    int retainedTermCount() {
        return this.componentScorers.length;
    }

    ExecutionTermEntry termEntry(final int termIndex, final int barrelIndex) {
        Objects.checkIndex(termIndex, this.componentScorers.length);
        return this.componentScorers[termIndex].termEntry(barrelIndex);
    }

    long candidateCost(final int barrelIndex) {
        if (!hasScoringEvidence()) {
            return 0L;
        }
        long bestCost = BoundExactBooleanQuery.UNKNOWN_COST;
        for (final PreparedTermScorer scorer : this.componentScorers) {
            final long estimate = scorer.termEntry(barrelIndex).termDocumentFrequency();
            if (estimate == 0L) {
                return 0L;
            }
            final long cost = estimate == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN
                    ? BoundExactBooleanQuery.UNKNOWN_COST
                    : estimate;
            if (cost < bestCost) {
                bestCost = cost;
            }
        }
        return bestCost;
    }

    void collectCandidateTerms(final int barrelIndex, final java.util.ArrayList<ExecutionTermEntry> terms) {
        if (!hasScoringEvidence()) {
            return;
        }
        ExecutionTermEntry bestTerm = null;
        long bestCost = BoundExactBooleanQuery.UNKNOWN_COST;
        for (final PreparedTermScorer scorer : this.componentScorers) {
            final ExecutionTermEntry entry = scorer.termEntry(barrelIndex);
            final long estimate = entry.termDocumentFrequency();
            if (estimate == 0L) {
                return;
            }
            final long cost = estimate == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN
                    ? BoundExactBooleanQuery.UNKNOWN_COST
                    : estimate;
            if (bestTerm == null || cost < bestCost) {
                bestTerm = entry;
                bestCost = cost;
            }
        }
        if (bestTerm != null) {
            terms.add(bestTerm);
        }
    }

    double score(final int matchCount, final int documentFieldLength) {
        if (this.virtualScorer == null) {
            throw new IllegalStateException("Phrase/proximity virtual scorer is not prepared.");
        }
        return this.virtualScorer.score(matchCount, documentFieldLength);
    }
}

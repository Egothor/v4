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
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.scoring.ScoringModel;

final class PreparedPrefixScorer {

    private static final PreparedTermScorer[] EMPTY_TERM_SCORERS = new PreparedTermScorer[0];

    private final ScalarScorerPreparationStatus status;
    private final ExactBooleanExecutionStatus executionStatus;
    private final PrefixExpansionResult expansion;
    private final PrefixTermCoverage coverage;
    private final ScoringSnapshotContext fieldContext;
    private final PreparedTermScorer[] termScorers;
    private final PreparedVirtualScorer virtualScorer;
    private final int failureBarrelIndex;
    private final int failureFieldId;
    private final boolean estimatedDocumentFrequency;

    private PreparedPrefixScorer(
            final ScalarScorerPreparationStatus status,
            final ExactBooleanExecutionStatus executionStatus,
            final PrefixExpansionResult expansion, final PrefixTermCoverage coverage,
            final ScoringSnapshotContext fieldContext,
            final PreparedTermScorer[] termScorers,
            final PreparedVirtualScorer virtualScorer,
            final int failureBarrelIndex,
            final int failureFieldId,
            final boolean estimatedDocumentFrequency) {
        this.status = Objects.requireNonNull(status, "status");
        this.executionStatus = Objects.requireNonNull(executionStatus, "executionStatus");
        this.coverage = coverage;
        this.expansion = Objects.requireNonNull(expansion, "expansion");
        this.fieldContext = Objects.requireNonNull(fieldContext, "fieldContext");
        this.termScorers = Objects.requireNonNull(termScorers, "termScorers");
        this.virtualScorer = virtualScorer;
        this.failureBarrelIndex = failureBarrelIndex;
        this.failureFieldId = failureFieldId;
        this.estimatedDocumentFrequency = estimatedDocumentFrequency;
    }

    static PreparedPrefixScorer prepare(
            final ScoringSnapshotContext fieldContext,
            final PrefixExpansionResult expansion, final PrefixTermCoverage coverage,
            final ExactBooleanScoringContext.PreparedTermScorerCache preparedTerms) {
        Objects.requireNonNull(fieldContext, "fieldContext");
        Objects.requireNonNull(expansion, "expansion");
        Objects.requireNonNull(preparedTerms, "preparedTerms");
        if (!fieldContext.prepared()) {
            return failure(
                    fieldContext,
                    expansion, coverage,
                    fieldContext.status(),
                    ExactBooleanScoringContext.executionStatus(fieldContext.status()),
                    fieldContext.failureBarrelIndex(),
                    expansion.fieldId());
        }
        if (expansion.acceptedTermCount() == 0) {
            return new PreparedPrefixScorer(
                    ScalarScorerPreparationStatus.SUCCESS,
                    ExactBooleanExecutionStatus.SUCCESS,
                    expansion, coverage,
                    fieldContext,
                    EMPTY_TERM_SCORERS,
                    null,
                    -1,
                    -1,
                    false);
        }
        final PreparedTermScorer[] termScorers = new PreparedTermScorer[expansion.acceptedTermCount()];
        for (int index = 0; index < termScorers.length; index++) {
            final PreparedTermScorer scorer = preparedTerms.scorer(
                    fieldContext,
                    expansion.fieldId(),
                    expansion.termHashHigh(index),
                    expansion.termHashLow(index), coverage, index);
            if (!scorer.prepared()) {
                return failure(
                        fieldContext,
                        expansion, coverage,
                        scorer.status(),
                        ExactBooleanScoringContext.executionStatus(scorer.status()),
                        scorer.failureBarrelIndex(),
                        expansion.fieldId());
            }
            termScorers[index] = scorer;
        }
        if (expansion.scoringMode() == PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES) {
            final PreparedVirtualScorer virtualScorer = prepareMergedScorer(fieldContext, termScorers);
            if (virtualScorer == null) {
                return failure(
                        fieldContext,
                        expansion, coverage,
                        ScalarScorerPreparationStatus.INVALID_STATISTICS,
                        ExactBooleanExecutionStatus.PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE,
                        -1,
                        expansion.fieldId());
            }
            return new PreparedPrefixScorer(
                    ScalarScorerPreparationStatus.SUCCESS,
                    ExactBooleanExecutionStatus.SUCCESS,
                    expansion, coverage,
                    fieldContext,
                    termScorers,
                    virtualScorer,
                    -1,
                    -1,
                    true);
        }
        return new PreparedPrefixScorer(
                ScalarScorerPreparationStatus.SUCCESS,
                ExactBooleanExecutionStatus.SUCCESS,
                expansion, coverage,
                fieldContext,
                termScorers,
                null,
                -1,
                -1,
                false);
    }

    private static PreparedPrefixScorer failure(
            final ScoringSnapshotContext fieldContext,
            final PrefixExpansionResult expansion, final PrefixTermCoverage coverage,
            final ScalarScorerPreparationStatus status,
            final ExactBooleanExecutionStatus executionStatus,
            final int failureBarrelIndex,
            final int failureFieldId) {
        return new PreparedPrefixScorer(
                status,
                executionStatus,
                expansion, coverage,
                fieldContext,
                EMPTY_TERM_SCORERS,
                null,
                failureBarrelIndex,
                failureFieldId,
                false);
    }

    private static PreparedVirtualScorer prepareMergedScorer(
            final ScoringSnapshotContext fieldContext,
            final PreparedTermScorer[] termScorers) {
        final long fieldDocumentCount = fieldContext.fieldContext().fieldDocumentCount();
        if (fieldDocumentCount <= 0L || termScorers.length == 0) {
            return null;
        }
        double absentProduct = 1.0D;
        for (final PreparedTermScorer scorer : termScorers) {
            final long documentFrequency = scorer.termContext().documentFrequency();
            if (documentFrequency <= 0L || documentFrequency > fieldDocumentCount) {
                return null;
            }
            final double absentProbability = 1.0D - ((double) documentFrequency / (double) fieldDocumentCount);
            absentProduct *= absentProbability;
            if (!Double.isFinite(absentProduct)) {
                return null;
            }
        }
        double estimatedDocumentFrequency = (double) fieldDocumentCount * (1.0D - absentProduct);
        if (!Double.isFinite(estimatedDocumentFrequency)) {
            return null;
        }
        if (estimatedDocumentFrequency < 1.0D) {
            estimatedDocumentFrequency = 1.0D;
        } else if (estimatedDocumentFrequency > (double) fieldDocumentCount) {
            estimatedDocumentFrequency = (double) fieldDocumentCount;
        }
        return PreparedVirtualScorer.prepare(fieldContext, estimatedDocumentFrequency);
    }

    boolean prepared() {
        return this.status == ScalarScorerPreparationStatus.SUCCESS;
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
        return this.fieldContext.options().model() == ScoringModel.BM25;
    }

    boolean estimatedDocumentFrequency() {
        return this.estimatedDocumentFrequency;
    }

    PrefixScoringMode scoringMode() {
        return this.expansion.scoringMode();
    }

    int fieldId() {
        return this.expansion.fieldId();
    }

    int acceptedTermCount() {
        return this.termScorers.length;
    }

    boolean barrelParticipates(final int barrelIndex) {
        return this.expansion.participates(barrelIndex, this.coverage);
    }

    ExecutionTermEntry termEntry(final int termIndex, final int barrelIndex) {
        Objects.checkIndex(termIndex, this.termScorers.length);
        return this.termScorers[termIndex].termEntry(barrelIndex);
    }

    int localCount(final int barrel) {
        return this.coverage == null ? acceptedTermCount() : this.coverage.localCount(barrel);
    }

    int localTerm(final int barrel, final int slot) {
        return this.coverage == null ? slot : this.coverage.localTerm(barrel, slot);
    }

    ExecutionTermEntry localEntry(final int barrel, final int slot) {
        if (this.coverage == null) {
            return termEntry(slot, barrel);
        }
        return this.termScorers[localTerm(barrel, slot)].knownEntry(barrel, this.coverage, this.coverage.termRank(barrel, slot));
    }

    long candidateCost(final int barrelIndex) {
        if (!barrelParticipates(barrelIndex) || this.termScorers.length == 0) {
            return 0L;
        }
        long cost = 0L;
        for (int slot = 0; slot < localCount(barrelIndex); slot++) {
            final long estimate = localEntry(barrelIndex, slot).termDocumentFrequency();
            if (estimate == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN
                    || estimate > Long.MAX_VALUE - cost) {
                return BoundExactBooleanQuery.UNKNOWN_COST;
            }
            cost += estimate;
        }
        return cost;
    }

    double scoreIndependent(final int termIndex, final int termFrequency, final int documentFieldLength) {
        Objects.checkIndex(termIndex, this.termScorers.length);
        return this.termScorers[termIndex].score(termFrequency, documentFieldLength);
    }

    double scoreMerged(final int mergedTermFrequency, final int documentFieldLength) {
        if (this.virtualScorer == null) {
            throw new IllegalStateException("Merged prefix scorer is not prepared.");
        }
        return this.virtualScorer.score(mergedTermFrequency, documentFieldLength);
    }

}

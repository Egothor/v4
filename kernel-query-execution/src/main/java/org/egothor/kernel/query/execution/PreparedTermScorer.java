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
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.scoring.ScoringOptions;

abstract sealed class PreparedTermScorer
        permits Bm25PreparedTermScorer, TfIdfPreparedTermScorer, FailedPreparedTermScorer {

    private final ScalarScorerPreparationStatus status;
    private final ScoringSnapshotContext snapshotContext;
    private final ScoringTermContext termContext;
    private final TermEntries termEntries;
    private final int failureBarrelIndex;

    PreparedTermScorer(
            final ScalarScorerPreparationStatus status,
            final ScoringSnapshotContext snapshotContext,
            final ScoringTermContext termContext,
            final TermEntries termEntries,
            final int failureBarrelIndex) {
        this.status = Objects.requireNonNull(status, "status");
        this.snapshotContext = Objects.requireNonNull(snapshotContext, "snapshotContext");
        this.termContext = termContext;
        this.termEntries = Objects.requireNonNull(termEntries, "termEntries");
        this.failureBarrelIndex = failureBarrelIndex;
    }

    static PreparedTermScorer prepareExactTerm(
            final ScoringSnapshotContext snapshotContext,
            final long termHashHigh,
            final long termHashLow) {
        return prepareExactTerm(snapshotContext, termHashHigh, termHashLow, null, -1);
    }

    static PreparedTermScorer prepareExactTerm(final ScoringSnapshotContext snapshotContext,
            final long termHashHigh, final long termHashLow, final PrefixTermCoverage coverage, final int term) {
        Objects.requireNonNull(snapshotContext, "snapshotContext");
        if (!snapshotContext.prepared()) {
            return failure(snapshotContext, snapshotContext.status(), -1);
        }

        final int barrelCount = snapshotContext.barrelCount();
        final int known = coverage == null ? barrelCount : coverage.barrelCount(term);
        final int unknown = coverage == null ? 0 : coverage.fallbackCount();
        final int count = known + unknown;
        final TermEntries termEntries = new TermEntries(count, coverage, term, coverage == null ? null
                : ExecutionTermEntry.absent(snapshotContext.fieldId(), termHashHigh, termHashLow));
        long documentFrequency = 0L;
        int observed = 0;
        int fallback = 0;
        for (int i = 0; i < count; i++) {
            final int barrelIndex;
            final int entryIndex;
            if (coverage == null) {
                barrelIndex = i;
                entryIndex = i;
            } else if (fallback == unknown || (observed < known && coverage.barrelAt(term, observed) < coverage.fallbackAt(fallback))) {
                barrelIndex = coverage.barrelAt(term, observed);
                entryIndex = observed;
                observed++;
            } else {
                barrelIndex = coverage.fallbackAt(fallback);
                entryIndex = known + fallback;
                fallback++;
            }
            final ExecutionBarrel barrel = snapshotContext.barrel(barrelIndex);
            final ExecutionTermEntry termEntry = barrel.bindExactTerm(
                    snapshotContext.fieldId(),
                    termHashHigh,
                    termHashLow);
            if (termEntry == null) {
                return failure(
                        snapshotContext,
                        termEntries,
                        ScalarScorerPreparationStatus.INVALID_STATISTICS,
                        barrelIndex);
            }
            termEntries.values[entryIndex] = termEntry;
            final long localDocumentFrequency = termEntry.termDocumentFrequency();
            if (localDocumentFrequency == ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN) {
                return failure(
                        snapshotContext,
                        termEntries,
                        ScalarScorerPreparationStatus.TERM_STATISTICS_UNAVAILABLE,
                        barrelIndex);
            }
            if (localDocumentFrequency < 0L) {
                return failure(
                        snapshotContext,
                        termEntries,
                        ScalarScorerPreparationStatus.INVALID_STATISTICS,
                        barrelIndex);
            }
            if (!termEntryMatches(
                    termEntry,
                    snapshotContext.fieldId(),
                    termHashHigh,
                    termHashLow,
                    localDocumentFrequency)) {
                return failure(
                        snapshotContext,
                        termEntries,
                        ScalarScorerPreparationStatus.INVALID_STATISTICS,
                        barrelIndex);
            }
            try {
                documentFrequency = Math.addExact(documentFrequency, localDocumentFrequency);
            } catch (final ArithmeticException exception) {
                return failure(
                        snapshotContext,
                        termEntries,
                        ScalarScorerPreparationStatus.INVALID_STATISTICS,
                        barrelIndex);
            }
        }

        if (documentFrequency == 0L) {
            return failure(
                    snapshotContext,
                    termEntries,
                    ScalarScorerPreparationStatus.TERM_STATISTICS_ABSENT,
                    -1);
        }
        final ScoringFieldContext fieldContext = snapshotContext.fieldContext();
        if (documentFrequency > fieldContext.fieldDocumentCount()) {
            return failure(
                    snapshotContext,
                    termEntries,
                    ScalarScorerPreparationStatus.INVALID_STATISTICS,
                    -1);
        }

        final ScoringOptions options = snapshotContext.options();
        final double inverseDocumentFrequency = inverseDocumentFrequency(
                options.model(),
                fieldContext.fieldDocumentCount(),
                documentFrequency);
        if (!Double.isFinite(inverseDocumentFrequency)) {
            return failure(
                    snapshotContext,
                    termEntries,
                    ScalarScorerPreparationStatus.INVALID_STATISTICS,
                    -1);
        }
        final ScoringTermContext termContext = new ScoringTermContext(
                fieldContext.fieldId(),
                termHashHigh,
                termHashLow,
                fieldContext.fieldDocumentCount(),
                documentFrequency,
                inverseDocumentFrequency);
        if (options.model() == ScoringModel.BM25) {
            final double k1 = options.bm25K1();
            final double b = options.bm25B();
            return new Bm25PreparedTermScorer(
                    snapshotContext,
                    termContext,
                    termEntries,
                    k1 + 1.0D,
                    k1 * (1.0D - b),
                    k1 * b / fieldContext.averageFieldLength(),
                    -1);
        }
        return new TfIdfPreparedTermScorer(
                snapshotContext,
                termContext,
                termEntries,
                -1);
    }

    private static double inverseDocumentFrequency(
            final ScoringModel model,
            final long fieldDocumentCount,
            final long documentFrequency) {
        return switch (model) {
            case BM25 -> Math.log(
                    ((double) fieldDocumentCount - (double) documentFrequency + 0.5D)
                            / ((double) documentFrequency + 0.5D));
            case TF_IDF -> Math.log((double) fieldDocumentCount / (double) documentFrequency);
            case BOOLEAN_FILTER -> Double.NaN;
        };
    }

    private static boolean termEntryMatches(
            final ExecutionTermEntry termEntry,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final long documentFrequency) {
        if (termEntry.fieldId() != fieldId
                || termEntry.termHashHigh() != termHashHigh
                || termEntry.termHashLow() != termHashLow) {
            return false;
        }
        return termEntry.present() == (documentFrequency > 0L);
    }

    private static PreparedTermScorer failure(
            final ScoringSnapshotContext snapshotContext,
            final ScalarScorerPreparationStatus status,
            final int failureBarrelIndex) {
        return failure(snapshotContext, new TermEntries(0, null, -1, null), status, failureBarrelIndex);
    }

    private static PreparedTermScorer failure(
            final ScoringSnapshotContext snapshotContext,
            final TermEntries termEntries,
            final ScalarScorerPreparationStatus status,
            final int failureBarrelIndex) {
        return new FailedPreparedTermScorer(status, snapshotContext, termEntries, failureBarrelIndex);
    }

    ScalarScorerPreparationStatus status() {
        return this.status;
    }

    boolean prepared() {
        return this.status == ScalarScorerPreparationStatus.SUCCESS;
    }

    ScoringFieldContext fieldContext() {
        return this.snapshotContext.fieldContext();
    }

    ScoringTermContext termContext() {
        if (this.termContext == null) {
            throw new IllegalStateException("Prepared term scorer is not successful.");
        }
        return this.termContext;
    }

    /** Bound dictionary entries in barrel order, optionally restricted to proven incidences. */
    static final class TermEntries {
        private final ExecutionTermEntry[] values;
        private final PrefixTermCoverage coverage;
        private final int term;
        private final ExecutionTermEntry absent;

        TermEntries(final int count, final PrefixTermCoverage coverage, final int term, final ExecutionTermEntry absent) {
            this.values = new ExecutionTermEntry[count];
            this.coverage = coverage;
            this.term = term;
            this.absent = absent;
        }
    }

    ExecutionTermEntry knownEntry(final int barrel, final PrefixTermCoverage scope, final int rank) {
        return Objects.equals(this.termEntries.coverage, scope) ? this.termEntries.values[rank] : termEntry(barrel);
    }

    ExecutionTermEntry termEntry(final int barrelIndex) {
        Objects.checkIndex(barrelIndex, this.snapshotContext.barrelCount());
        if (this.termEntries.coverage == null) {
            return this.termEntries.values[barrelIndex];
        }
        final int rank = this.termEntries.coverage.rankOf(this.termEntries.term, barrelIndex);
        return rank < 0 ? this.termEntries.absent : this.termEntries.values[rank];
    }

    int failureBarrelIndex() {
        return this.failureBarrelIndex;
    }

    abstract double score(int termFrequency, int documentFieldLength);

    abstract void scoreBatch(int[] termFrequencies, int[] documentFieldLengths, double[] scores, int count);

    void validateScoreInputs(
            final int[] termFrequencies,
            final int[] documentFieldLengths,
            final double[] scores,
            final int count) {
        Objects.requireNonNull(termFrequencies, "termFrequencies");
        Objects.requireNonNull(documentFieldLengths, "documentFieldLengths");
        Objects.requireNonNull(scores, "scores");
        if (count < 0 || count > termFrequencies.length || count > documentFieldLengths.length || count > scores.length) {
            throw new IllegalArgumentException("count must be within all supplied buffer ranges.");
        }
    }

    void validateTermFrequency(final int termFrequency) {
        if (!prepared()) {
            throw new IllegalStateException("Prepared term scorer is not successful: " + this.status);
        }
        if (termFrequency <= 0) {
            throw new IllegalArgumentException("termFrequency must be positive: " + termFrequency);
        }
    }
}

final class Bm25PreparedTermScorer extends PreparedTermScorer {

    private final double bm25NumeratorFactor;
    private final double bm25DenominatorBase;
    private final double bm25LengthFactor;

    Bm25PreparedTermScorer(
            final ScoringSnapshotContext snapshotContext,
            final ScoringTermContext termContext,
            final TermEntries termEntries,
            final double bm25NumeratorFactor,
            final double bm25DenominatorBase,
            final double bm25LengthFactor,
            final int failureBarrelIndex) {
        super(
                ScalarScorerPreparationStatus.SUCCESS,
                snapshotContext,
                termContext,
                termEntries,
                failureBarrelIndex);
        this.bm25NumeratorFactor = bm25NumeratorFactor;
        this.bm25DenominatorBase = bm25DenominatorBase;
        this.bm25LengthFactor = bm25LengthFactor;
    }

    @Override
    double score(final int termFrequency, final int documentFieldLength) {
        validateTermFrequency(termFrequency);
        if (documentFieldLength <= 0) {
            throw new IllegalArgumentException("documentFieldLength must be positive for BM25: " + documentFieldLength);
        }
        final double denominator = (double) termFrequency
                + this.bm25DenominatorBase
                + this.bm25LengthFactor * (double) documentFieldLength;
        final double score = termContext().inverseDocumentFrequency()
                * (((double) termFrequency * this.bm25NumeratorFactor) / denominator);
        if (ScalarScoreStatus.classify(score) == ScalarScoreStatus.NAN) {
            throw new ArithmeticException("BM25 score evaluated to NaN.");
        }
        return score;
    }

    @Override
    void scoreBatch(
            final int[] termFrequencies,
            final int[] documentFieldLengths,
            final double[] scores,
            final int count) {
        validateScoreInputs(termFrequencies, documentFieldLengths, scores, count);
        for (int index = 0; index < count; index++) {
            scores[index] = score(termFrequencies[index], documentFieldLengths[index]);
        }
    }
}

final class TfIdfPreparedTermScorer extends PreparedTermScorer {

    TfIdfPreparedTermScorer(
            final ScoringSnapshotContext snapshotContext,
            final ScoringTermContext termContext,
            final TermEntries termEntries,
            final int failureBarrelIndex) {
        super(
                ScalarScorerPreparationStatus.SUCCESS,
                snapshotContext,
                termContext,
                termEntries,
                failureBarrelIndex);
    }

    @Override
    double score(final int termFrequency, final int documentFieldLength) {
        validateTermFrequency(termFrequency);
        final double score = (1.0D + Math.log((double) termFrequency)) * termContext().inverseDocumentFrequency();
        if (ScalarScoreStatus.classify(score) == ScalarScoreStatus.NAN) {
            throw new ArithmeticException("TF-IDF score evaluated to NaN.");
        }
        return score;
    }

    @Override
    void scoreBatch(
            final int[] termFrequencies,
            final int[] documentFieldLengths,
            final double[] scores,
            final int count) {
        validateScoreInputs(termFrequencies, documentFieldLengths, scores, count);
        for (int index = 0; index < count; index++) {
            scores[index] = score(termFrequencies[index], 0);
        }
    }
}

final class FailedPreparedTermScorer extends PreparedTermScorer {

    FailedPreparedTermScorer(
            final ScalarScorerPreparationStatus status,
            final ScoringSnapshotContext snapshotContext,
            final TermEntries termEntries,
            final int failureBarrelIndex) {
        super(status, snapshotContext, null, termEntries, failureBarrelIndex);
    }

    @Override
    double score(final int termFrequency, final int documentFieldLength) {
        throw new IllegalStateException("Prepared term scorer is not successful: " + status());
    }

    @Override
    void scoreBatch(
            final int[] termFrequencies,
            final int[] documentFieldLengths,
            final double[] scores,
            final int count) {
        validateScoreInputs(termFrequencies, documentFieldLengths, scores, count);
        throw new IllegalStateException("Prepared term scorer is not successful: " + status());
    }
}

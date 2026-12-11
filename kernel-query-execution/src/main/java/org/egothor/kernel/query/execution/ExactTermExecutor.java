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
import java.util.function.IntPredicate;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.query.execution.internal.ScoreAwareTopNCollector;

/**
 * Executes one pre-bound exact term over an {@link ExecutionSnapshot}.
 *
 * <p>This executor drives storage-provided exact posting cursors, enforces {@code liveDocs},
 * prepares G9 scalar scorer inputs, computes the selected built-in scalar score, and retains
 * deterministic top-N physical hits. It does not parse query strings, bind G6 AST nodes, normalize
 * raw query text, expand prefixes, evaluate Boolean operators, read positions, build CNF plans, or
 * optimize query trees.</p>
 *
 * <p>Instances are immutable and thread-safe. Each execution allocates bounded primitive collector
 * state for ranking. Ordered filters count every live match and retain only the requested window.</p>
 */
public final class ExactTermExecutor {

    /**
     * Creates an exact-term executor.
     */
    public ExactTermExecutor() {
        // Stateless executor.
    }

    /**
     * Executes a pre-bound exact term against a pinned execution snapshot.
     *
     * @param snapshot execution snapshot to search
     * @param request pre-bound exact-term request
     * @return successful result or a fail-closed scoring result
     * @throws NullPointerException if {@code snapshot} or {@code request} is {@code null}
     */
    public ExactTermExecutionResult execute(
            final ExecutionSnapshot snapshot,
            final ExactTermExecutionRequest request) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(request, "request");
        if (request.scoringOptions().model() == ScoringModel.BOOLEAN_FILTER) {
            return filter(snapshot, request);
        }
        final int fieldId = request.key().fieldId();
        final long termHashHigh = request.key().termHashHigh();
        final long termHashLow = request.key().termHashLow();
        final ScoringSnapshotContext scoringContext = ScoringSnapshotContext.prepare(
                snapshot,
                fieldId,
                request.scoringOptions());
        if (scoringContext.status() == ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT) {
            return ExactTermExecutionResult.success(java.util.List.of(), 0L);
        }
        if (!scoringContext.prepared()) {
            return exactScoringFailure(scoringContext.status(), snapshot, scoringContext.failureBarrelIndex(), fieldId);
        }
        final PreparedTermScorer scorer = PreparedTermScorer.prepareExactTerm(
                scoringContext,
                termHashHigh,
                termHashLow);
        if (scorer.status() == ScalarScorerPreparationStatus.TERM_STATISTICS_ABSENT) {
            return ExactTermExecutionResult.success(java.util.List.of(), 0L);
        }
        if (!scorer.prepared()) {
            return exactScoringFailure(scorer.status(), snapshot, scorer.failureBarrelIndex(), fieldId);
        }
        final boolean lengthRequired = request.scoringOptions().model() == ScoringModel.BM25;
        final ExecutionFieldLengthView fieldLengthWorkspace = lengthRequired ? new ExecutionFieldLengthView() : null;
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(request.topN());
        long totalHits = 0L;

        final int barrelCount = snapshot.barrelCount();
        for (int barrelIndex = 0; barrelIndex < barrelCount; barrelIndex++) {
            final ExecutionBarrel barrel = snapshot.barrel(barrelIndex);
            final ExecutionTermEntry termEntry = scorer.termEntry(barrelIndex);
            if (termEntry.termDocumentFrequency() == 0L) {
                continue;
            }
            final ExecutionFieldLengthView fieldLengths;
            if (lengthRequired) {
                fieldLengths = fieldLengthWorkspace;
                fieldLengths.clear();
                if (!barrel.scoringStatistics().bindFieldLengthView(fieldId, fieldLengths)) {
                    return ExactTermExecutionResult.scoringFailure(
                            ExactTermExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE,
                            barrel.barrelId(),
                            barrel.barrelGeneration(),
                            -1,
                            fieldId);
                }
            } else {
                fieldLengths = null;
            }
            final IntPredicate live = barrel.ascendingLiveDocs();
            final ExecutionPostingCursor cursor = termEntry.openCursor();
            int localDocId = cursor.next();
            while (localDocId != ExecutionPostingCursor.NO_MORE_DOCS) {
                if (live.test(localDocId)) {
                    final int fieldLength;
                    if (lengthRequired) {
                        fieldLength = fieldLengths.lengthOrUnavailable(localDocId);
                        if (fieldLength <= 0 || fieldLength == ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE) {
                            return ExactTermExecutionResult.scoringFailure(
                                    ExactTermExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE,
                                    barrel.barrelId(),
                                    barrel.barrelGeneration(),
                                    localDocId,
                                    fieldId);
                        }
                    } else {
                        fieldLength = 0;
                    }
                    final double score;
                    try {
                        score = scorer.score(cursor.frequency(), fieldLength);
                    } catch (final ArithmeticException exception) {
                        return ExactTermExecutionResult.scoringFailure(
                                ExactTermExecutionStatus.SCORING_RESULT_NON_FINITE,
                                barrel.barrelId(),
                                barrel.barrelGeneration(),
                                localDocId,
                                fieldId);
                    } catch (final IllegalArgumentException exception) {
                        return ExactTermExecutionResult.scoringFailure(
                                ExactTermExecutionStatus.SCORING_STATISTICS_INVALID,
                                barrel.barrelId(),
                                barrel.barrelGeneration(),
                                localDocId,
                                fieldId);
                    }
                    collector.offer(
                            score,
                            barrelIndex,
                            barrel.barrelId(),
                            barrel.barrelGeneration(),
                            localDocId,
                            cursor.frequency(),
                            fieldLength);
                    totalHits++;
                }
                localDocId = cursor.next();
            }
        }

        final ScoreAwareTopNCollector.Status status = collector.status();
        return ExactTermExecutionResult.success(
                exactHits(collector.hits(request.fromIndex())),
                totalHits,
                status.droppedNaNScoreCount(),
                status.positiveInfinityScoreCount(),
                status.negativeInfinityScoreCount());
    }

    private static ExactTermExecutionResult filter(final ExecutionSnapshot snapshot,
            final ExactTermExecutionRequest request) {
        final java.util.ArrayList<ExactTermExecutionHit> page = new java.util.ArrayList<>();
        long hits = 0L;
        for (int ordinal = 0; ordinal < snapshot.barrelCount(); ordinal++) {
            final ExecutionBarrel barrel = snapshot.barrel(ordinal);
            final ExecutionTermEntry entry = barrel.bindExactTerm(request.key().fieldId(),
                    request.key().termHashHigh(), request.key().termHashLow());
            if (entry.termDocumentFrequency() != 0) {
                final ExecutionPostingCursor cursor = entry.openCursor();
                final IntPredicate live = barrel.ascendingLiveDocs();
                for (int doc = cursor.next(); doc >= 0; doc = cursor.next()) {
                    if (live.test(doc)) {
                        if (hits >= request.fromIndex() && hits < request.topN()) {
                            page.add(new ExactTermExecutionHit(barrel.barrelId(), ordinal, barrel.barrelGeneration(),
                                    doc, cursor.frequency(), 0, 0.0D));
                        }
                        hits++;
                    }
                }
            }
        }
        return ExactTermExecutionResult.success(page, hits);
    }

    /**
     * Computes the G7 baseline exact-term score.
     *
     * @param frequency positive matched term frequency
     * @param fieldLength non-negative measured field length
     * @return scalar G7 baseline score
     * @throws IllegalArgumentException if {@code frequency} is not positive or {@code fieldLength}
     *         is negative
     */
    public static double baselineScore(final int frequency, final int fieldLength) {
        if (frequency <= 0) {
            throw new IllegalArgumentException("frequency must be positive: " + frequency);
        }
        if (fieldLength < 0) {
            throw new IllegalArgumentException("fieldLength must be non-negative: " + fieldLength);
        }
        return frequency / Math.sqrt(Math.max(1, fieldLength));
    }

    private static java.util.List<ExactTermExecutionHit> exactHits(
            final java.util.List<ScoreAwareTopNCollector.Hit> retainedHits) {
        final java.util.ArrayList<ExactTermExecutionHit> hits = new java.util.ArrayList<>(retainedHits.size());
        for (final ScoreAwareTopNCollector.Hit hit : retainedHits) {
            hits.add(new ExactTermExecutionHit(
                    hit.barrelId(),
                    hit.barrelOrder(),
                    hit.barrelGeneration(),
                    hit.localDocId(),
                    hit.termFrequency(),
                    hit.documentFieldLength(),
                    hit.score()));
        }
        return hits;
    }

    private static ExactTermExecutionResult exactScoringFailure(
            final ScalarScorerPreparationStatus status,
            final ExecutionSnapshot snapshot,
            final int failureBarrelIndex,
            final int fieldId) {
        final ExactTermExecutionStatus executionStatus = switch (status) {
            case FIELD_STATISTICS_ABSENT, FIELD_STATISTICS_UNAVAILABLE ->
                    ExactTermExecutionStatus.SCORING_FIELD_STATISTICS_UNAVAILABLE;
            case TERM_STATISTICS_ABSENT, TERM_STATISTICS_UNAVAILABLE ->
                    ExactTermExecutionStatus.SCORING_TERM_STATISTICS_UNAVAILABLE;
            case FIELD_LENGTH_VIEW_UNSUPPORTED ->
                    ExactTermExecutionStatus.SCORING_FIELD_LENGTH_UNAVAILABLE;
            case INVALID_STATISTICS -> ExactTermExecutionStatus.SCORING_STATISTICS_INVALID;
            case UNSUPPORTED_MODEL -> ExactTermExecutionStatus.SCORING_MODEL_UNSUPPORTED;
            case SUCCESS -> throw new IllegalArgumentException("Successful scorer preparation has no failure status.");
        };
        if (failureBarrelIndex >= 0 && failureBarrelIndex < snapshot.barrelCount()) {
            final ExecutionBarrel barrel = snapshot.barrel(failureBarrelIndex);
            return ExactTermExecutionResult.scoringFailure(
                    executionStatus,
                    barrel.barrelId(),
                    barrel.barrelGeneration(),
                    -1,
                    fieldId);
        }
        return ExactTermExecutionResult.scoringFailure(executionStatus, -1L, -1L, -1, fieldId);
    }
}

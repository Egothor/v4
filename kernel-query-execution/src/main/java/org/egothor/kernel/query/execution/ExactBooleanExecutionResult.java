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

import java.util.List;
import java.util.Objects;

/**
 * Result of executing a bound exact, prefix, or internal positional Boolean plan.
 *
 * <p>A successful result owns an immutable list of retained physical hits and the total number of
 * live documents that matched the Boolean plan before top-N retention. A fail-closed result
 * exposes no partial hits and records the first safe physical location where scoring or positional
 * verification could not proceed. Public multi-term phrase/proximity query-string execution uses
 * the positional failure surface when candidate-driven verification cannot complete safely.
 * Instances are immutable, thread-safe, resource-free, and contain no document keys, metadata,
 * stored fields, raw query text, or storage-owned mutable state.</p>
 *
 * @param status terminal execution status
 * @param hits retained top-N hits, empty on failure
 * @param totalHits total matching live documents before top-N retention
 * @param failureBarrelId source barrel for a fail-closed failure, or {@code -1}
 * @param failureBarrelGeneration source barrel generation for a fail-closed failure, or {@code -1}
 * @param failureLocalDocId local document id for a fail-closed failure, or {@code -1}
 * @param failureFieldId field id associated with the fail-closed failure, or {@code -1}
 * @param droppedNaNScoreCount number of candidate scores dropped because they were {@code NaN}
 * @param positiveInfinityScoreCount number of accepted positive-infinity scores
 * @param negativeInfinityScoreCount number of accepted negative-infinity scores
 * @param estimatedPrefixDocumentFrequencyCount number of prefix clauses scored with estimated
 *        merged-frequency document frequency
 * @param estimatedPhraseProximityDocumentFrequencyCount number of phrase/proximity scoring clauses
 *        prepared with estimated virtual-term document frequency
 */
public record ExactBooleanExecutionResult(
        ExactBooleanExecutionStatus status,
        List<ExactBooleanExecutionHit> hits,
        long totalHits,
        long failureBarrelId,
        long failureBarrelGeneration,
        int failureLocalDocId,
        int failureFieldId,
        long droppedNaNScoreCount,
        long positiveInfinityScoreCount,
        long negativeInfinityScoreCount,
        long estimatedPrefixDocumentFrequencyCount,
        long estimatedPhraseProximityDocumentFrequencyCount) {

    /**
     * Creates a validated immutable Boolean execution result.
     *
     * @throws NullPointerException if {@code status}, {@code hits}, or any hit is {@code null}
     * @throws IllegalArgumentException if success/failure fields are inconsistent
     */
    public ExactBooleanExecutionResult {
        status = Objects.requireNonNull(status, "status");
        Objects.requireNonNull(hits, "hits");
        for (int index = 0; index < hits.size(); index++) {
            Objects.requireNonNull(hits.get(index), "hits[" + index + "]");
        }
        hits = List.copyOf(hits);
        if (totalHits < 0L) {
            throw new IllegalArgumentException("totalHits must be non-negative: " + totalHits);
        }
        if (droppedNaNScoreCount < 0L
                || positiveInfinityScoreCount < 0L
                || negativeInfinityScoreCount < 0L
                || estimatedPrefixDocumentFrequencyCount < 0L
                || estimatedPhraseProximityDocumentFrequencyCount < 0L) {
            throw new IllegalArgumentException("Score diagnostic counters must be non-negative.");
        }
        if (status == ExactBooleanExecutionStatus.SUCCESS) {
            if (failureBarrelId != -1L || failureBarrelGeneration != -1L
                    || failureLocalDocId != -1 || failureFieldId != -1) {
                throw new IllegalArgumentException("Successful Boolean execution must not carry failure ids.");
            }
            if (totalHits < hits.size()) {
                throw new IllegalArgumentException("totalHits must be greater than or equal to retained hit count.");
            }
        } else {
            if (!hits.isEmpty() || totalHits != 0L) {
                throw new IllegalArgumentException("Failed Boolean execution must not expose partial hits.");
            }
            if (failureBarrelId < -1L || failureBarrelGeneration < -1L
                    || failureLocalDocId < -1 || failureFieldId < -1) {
                throw new IllegalArgumentException("Failure location fields must be -1 or non-negative.");
            }
        }
    }

    /**
     * Creates a successful result.
     *
     * @param hits retained top-N hits
     * @param totalHits total matching live documents before top-N retention
     * @return immutable successful result
     */
    public static ExactBooleanExecutionResult success(
            final List<ExactBooleanExecutionHit> hits,
            final long totalHits) {
        return new ExactBooleanExecutionResult(
                ExactBooleanExecutionStatus.SUCCESS,
                hits,
                totalHits,
                -1L,
                -1L,
                -1,
                -1,
                0L,
                0L,
                0L,
                0L,
                0L);
    }

    static ExactBooleanExecutionResult success(
            final List<ExactBooleanExecutionHit> hits,
            final long totalHits,
            final long droppedNaNScoreCount,
            final long positiveInfinityScoreCount,
            final long negativeInfinityScoreCount) {
        return success(
                hits,
                totalHits,
                droppedNaNScoreCount,
                positiveInfinityScoreCount,
                negativeInfinityScoreCount,
                0L);
    }

    static ExactBooleanExecutionResult success(
            final List<ExactBooleanExecutionHit> hits,
            final long totalHits,
            final long droppedNaNScoreCount,
            final long positiveInfinityScoreCount,
            final long negativeInfinityScoreCount,
            final long estimatedPrefixDocumentFrequencyCount) {
        return success(
                hits,
                totalHits,
                droppedNaNScoreCount,
                positiveInfinityScoreCount,
                negativeInfinityScoreCount,
                estimatedPrefixDocumentFrequencyCount,
                0L);
    }

    static ExactBooleanExecutionResult success(
            final List<ExactBooleanExecutionHit> hits,
            final long totalHits,
            final long droppedNaNScoreCount,
            final long positiveInfinityScoreCount,
            final long negativeInfinityScoreCount,
            final long estimatedPrefixDocumentFrequencyCount,
            final long estimatedPhraseProximityDocumentFrequencyCount) {
        return new ExactBooleanExecutionResult(
                ExactBooleanExecutionStatus.SUCCESS,
                hits,
                totalHits,
                -1L,
                -1L,
                -1,
                -1,
                droppedNaNScoreCount,
                positiveInfinityScoreCount,
                negativeInfinityScoreCount,
                estimatedPrefixDocumentFrequencyCount,
                estimatedPhraseProximityDocumentFrequencyCount);
    }

    /**
     * Creates a fail-closed result for unavailable field-length evidence.
     *
     * @param barrelId source barrel id
     * @param barrelGeneration source barrel generation
     * @param localDocId local document id
     * @param fieldId field whose measured length evidence was unavailable
     * @return immutable fail-closed result
     */
    public static ExactBooleanExecutionResult fieldLengthUnavailable(
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final int fieldId) {
        return new ExactBooleanExecutionResult(
                ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE,
                List.of(),
                0L,
                barrelId,
                barrelGeneration,
                localDocId,
                fieldId,
                0L,
                0L,
                0L,
                0L,
                0L);
    }

    /**
     * Creates a fail-closed result for positional phrase/proximity verification.
     *
     * @param status positional fail-closed status
     * @param barrelId source barrel id
     * @param barrelGeneration source barrel generation
     * @param localDocId local document id
     * @param fieldId field whose positional evidence was being verified
     * @return immutable fail-closed result
     * @throws IllegalArgumentException if {@code status} is not a positional fail-closed status
     */
    public static ExactBooleanExecutionResult positionalFailure(
            final ExactBooleanExecutionStatus status,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final int fieldId) {
        if (status == ExactBooleanExecutionStatus.SUCCESS
                || status == ExactBooleanExecutionStatus.FIELD_LENGTH_UNAVAILABLE
                || isScoringFailure(status)) {
            throw new IllegalArgumentException("status must be a positional fail-closed status: " + status);
        }
        return new ExactBooleanExecutionResult(
                status,
                List.of(),
                0L,
                barrelId,
                barrelGeneration,
                localDocId,
                fieldId,
                0L,
                0L,
                0L,
                0L,
                0L);
    }

    /**
     * Creates a fail-closed result for G9 scoring preparation or score handling.
     *
     * @param status scoring fail-closed status
     * @param barrelId source barrel id, or {@code -1} when unavailable
     * @param barrelGeneration source barrel generation, or {@code -1}
     * @param localDocId local document id, or {@code -1}
     * @param fieldId field id associated with the failure, or {@code -1}
     * @return immutable fail-closed result
     * @throws IllegalArgumentException if {@code status} is not a scoring fail-closed status
     */
    public static ExactBooleanExecutionResult scoringFailure(
            final ExactBooleanExecutionStatus status,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final int fieldId) {
        if (!isScoringFailure(status)) {
            throw new IllegalArgumentException("status must be a scoring fail-closed status: " + status);
        }
        return new ExactBooleanExecutionResult(
                status,
                List.of(),
                0L,
                barrelId,
                barrelGeneration,
                localDocId,
                fieldId,
                0L,
                0L,
                0L,
                0L,
                0L);
    }

    private static boolean isScoringFailure(final ExactBooleanExecutionStatus status) {
        return switch (status) {
            case SCORING_FIELD_STATISTICS_UNAVAILABLE,
                    SCORING_TERM_STATISTICS_UNAVAILABLE,
                    SCORING_FIELD_LENGTH_UNAVAILABLE,
                    SCORING_STATISTICS_INVALID,
                    SCORING_MODEL_UNSUPPORTED,
                    SCORING_RESULT_NON_FINITE,
                    PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE,
                    PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE,
                    PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED -> true;
            case SUCCESS,
                    FIELD_LENGTH_UNAVAILABLE,
                    POSITIONAL_EVIDENCE_UNAVAILABLE,
                    POSITIONAL_EVIDENCE_MALFORMED,
                    POSITIONAL_ACCESS_FAILURE,
                    DECODED_POSITION_LIMIT_EXCEEDED,
                    VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                    UNSUPPORTED_POSITION_STATUS,
                    PHRASE_PROXIMITY_VERIFICATION_FAILED -> false;
        };
    }
}

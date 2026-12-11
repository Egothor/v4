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
 * Provisional result for one pre-bound exact-term execution.
 *
 * <p>A successful result contains a bounded top-N hit list ordered by descending score with
 * deterministic tie handling. A failure is fail-closed: it carries no retained hits and identifies
 * the safest available physical location, when one exists.</p>
 *
 * <p>The result is immutable and thread-safe. It owns only heap value objects created after query
 * execution has finished.</p>
 *
 * @param status terminal execution status
 * @param hits retained hits; empty for failures
 * @param totalHits exact live-hit count for successful execution
 * @param failureBarrelId barrel id for a field-length failure, or {@code -1}
 * @param failureBarrelGeneration barrel generation for a field-length failure, or {@code -1}
 * @param failureLocalDocId local document id for a field-length failure, or {@code -1}
 * @param failureFieldId field id for a field-length failure, or {@code -1}
 * @param droppedNaNScoreCount number of candidate scores dropped because they were {@code NaN}
 * @param positiveInfinityScoreCount number of accepted positive-infinity scores
 * @param negativeInfinityScoreCount number of accepted negative-infinity scores
 */
public record ExactTermExecutionResult(
        ExactTermExecutionStatus status,
        List<ExactTermExecutionHit> hits,
        long totalHits,
        long failureBarrelId,
        long failureBarrelGeneration,
        int failureLocalDocId,
        int failureFieldId,
        long droppedNaNScoreCount,
        long positiveInfinityScoreCount,
        long negativeInfinityScoreCount) {

    /**
     * Creates a validated exact execution result.
     *
     * @throws NullPointerException if {@code status}, {@code hits}, or a hit element is
     *         {@code null}
     * @throws IllegalArgumentException if the status-specific fields are inconsistent
     */
    public ExactTermExecutionResult {
        status = Objects.requireNonNull(status, "status");
        Objects.requireNonNull(hits, "hits");
        for (int index = 0; index < hits.size(); index++) {
            Objects.requireNonNull(hits.get(index), "hits[" + index + "]");
        }
        if (totalHits < 0L) {
            throw new IllegalArgumentException("totalHits must be non-negative: " + totalHits);
        }
        if (droppedNaNScoreCount < 0L || positiveInfinityScoreCount < 0L || negativeInfinityScoreCount < 0L) {
            throw new IllegalArgumentException("Score diagnostic counters must be non-negative.");
        }
        if (status == ExactTermExecutionStatus.SUCCESS) {
            validateSuccess(hits, totalHits, failureBarrelId, failureBarrelGeneration, failureLocalDocId, failureFieldId);
        } else if (status != ExactTermExecutionStatus.SUCCESS) {
            validateFailure(hits, totalHits, failureBarrelId, failureBarrelGeneration, failureLocalDocId, failureFieldId);
        }
        hits = List.copyOf(hits);
    }

    /**
     * Creates a successful execution result.
     *
     * @param hits retained hits in deterministic result order
     * @param totalHits exact live-hit count
     * @return successful exact execution result
     */
    public static ExactTermExecutionResult success(final List<ExactTermExecutionHit> hits, final long totalHits) {
        return new ExactTermExecutionResult(
                ExactTermExecutionStatus.SUCCESS,
                hits,
                totalHits,
                -1L,
                -1L,
                -1,
                -1,
                0L,
                0L,
                0L);
    }

    static ExactTermExecutionResult success(
            final List<ExactTermExecutionHit> hits,
            final long totalHits,
            final long droppedNaNScoreCount,
            final long positiveInfinityScoreCount,
            final long negativeInfinityScoreCount) {
        return new ExactTermExecutionResult(
                ExactTermExecutionStatus.SUCCESS,
                hits,
                totalHits,
                -1L,
                -1L,
                -1,
                -1,
                droppedNaNScoreCount,
                positiveInfinityScoreCount,
                negativeInfinityScoreCount);
    }

    /**
     * Creates a fail-closed field-length-unavailable result.
     *
     * @param barrelId barrel containing the first live match without measured length evidence
     * @param barrelGeneration generation of the failing barrel
     * @param localDocId failing local document id
     * @param fieldId target field id
     * @return field-length-unavailable execution result
     */
    public static ExactTermExecutionResult fieldLengthUnavailable(
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final int fieldId) {
        return new ExactTermExecutionResult(
                ExactTermExecutionStatus.FIELD_LENGTH_UNAVAILABLE,
                List.of(),
                0L,
                barrelId,
                barrelGeneration,
                localDocId,
                fieldId,
                0L,
                0L,
                0L);
    }

    /**
     * Creates a fail-closed scoring result.
     *
     * @param status scoring failure status
     * @param barrelId source barrel id, or {@code -1} when the failure occurred before a specific
     *        barrel was selected
     * @param barrelGeneration source barrel generation, or {@code -1}
     * @param localDocId local document id, or {@code -1}
     * @param fieldId field id associated with the failure, or {@code -1}
     * @return fail-closed exact execution result
     */
    public static ExactTermExecutionResult scoringFailure(
            final ExactTermExecutionStatus status,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final int fieldId) {
        if (status == ExactTermExecutionStatus.SUCCESS || status == ExactTermExecutionStatus.FIELD_LENGTH_UNAVAILABLE) {
            throw new IllegalArgumentException("status must be a scoring failure status: " + status);
        }
        return new ExactTermExecutionResult(
                status,
                List.of(),
                0L,
                barrelId,
                barrelGeneration,
                localDocId,
                fieldId,
                0L,
                0L,
                0L);
    }

    private static void validateSuccess(
            final List<ExactTermExecutionHit> hits,
            final long totalHits,
            final long failureBarrelId,
            final long failureBarrelGeneration,
            final int failureLocalDocId,
            final int failureFieldId) {
        if (totalHits < hits.size()) {
            throw new IllegalArgumentException("totalHits must be greater than or equal to retained hit count.");
        }
        if (failureBarrelId != -1L
                || failureBarrelGeneration != -1L
                || failureLocalDocId != -1
                || failureFieldId != -1) {
            throw new IllegalArgumentException("Successful exact execution must not carry failure location fields.");
        }
    }

    private static void validateFailure(
            final List<ExactTermExecutionHit> hits,
            final long totalHits,
            final long failureBarrelId,
            final long failureBarrelGeneration,
            final int failureLocalDocId,
            final int failureFieldId) {
        if (!hits.isEmpty() || totalHits != 0L) {
            throw new IllegalArgumentException("Fail-closed exact execution must not expose partial hits.");
        }
        if (failureBarrelId < -1L || failureBarrelGeneration < -1L || failureLocalDocId < -1 || failureFieldId < -1) {
            throw new IllegalArgumentException("Failure location fields must be -1 or non-negative.");
        }
    }
}

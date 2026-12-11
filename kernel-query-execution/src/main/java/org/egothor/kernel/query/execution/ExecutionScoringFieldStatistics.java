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

/**
 * Immutable barrel-local field-scope scoring statistics for one field.
 *
 * <p>The record stores mergeable accumulator inputs, not a precomputed floating-point average.
 * Later scorers compute average field length from {@code fieldLengthSum / fieldDocumentCount}
 * after aggregating compatible active-barrel values when the selected document-field profile
 * contributes a length sum. The profile identity and fixed-cell width are included so scorer
 * preparation can verify compatible {@link ExecutionScoringStatisticScope#FIELD} and
 * {@link ExecutionScoringStatisticScope#DOCUMENT_FIELD} evidence before posting traversal.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param status availability status for this field
 * @param documentFieldProfile document-field profile when {@code status} is {@code PRESENT}
 * @param documentFieldRecordSizeBytes fixed document-field cell width in bytes
 * @param fieldDocumentCount physical document count in the field statistics population
 * @param fieldLengthSum sum of scoring field lengths in the field statistics population
 * @param constantLength positive constant length for {@code CONSTANT}, or {@code 0} otherwise
 */
public record ExecutionScoringFieldStatistics(
        ExecutionScoringFieldStatisticsStatus status,
        ExecutionDocumentFieldStatisticsProfile documentFieldProfile,
        int documentFieldRecordSizeBytes,
        long fieldDocumentCount,
        long fieldLengthSum,
        int constantLength) {

    /**
     * Creates a validated field statistics descriptor.
     *
     * @param status availability status for this field
     * @param documentFieldProfile document-field profile when {@code status} is {@code PRESENT}
     * @param documentFieldRecordSizeBytes fixed document-field cell width in bytes
     * @param fieldDocumentCount physical document count in the field statistics population
     * @param fieldLengthSum sum of scoring field lengths in the field statistics population
     * @param constantLength positive constant length for {@code CONSTANT}, or {@code 0} otherwise
     * @throws NullPointerException if a required enum value is {@code null}
     * @throws IllegalArgumentException if the status, policy, and accumulator values are
     *         inconsistent
     */
    public ExecutionScoringFieldStatistics {
        status = Objects.requireNonNull(status, "status");
        if (status == ExecutionScoringFieldStatisticsStatus.PRESENT) {
            documentFieldProfile = Objects.requireNonNull(documentFieldProfile, "documentFieldProfile");
            if (documentFieldRecordSizeBytes < 0) {
                throw new IllegalArgumentException(
                        "documentFieldRecordSizeBytes must be non-negative: " + documentFieldRecordSizeBytes);
            }
            if (fieldDocumentCount < 0L) {
                throw new IllegalArgumentException("fieldDocumentCount must be non-negative: " + fieldDocumentCount);
            }
            if (fieldLengthSum < 0L) {
                throw new IllegalArgumentException("fieldLengthSum must be non-negative: " + fieldLengthSum);
            }
            if (documentFieldProfile == ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH) {
                if (documentFieldRecordSizeBytes != 0) {
                    throw new IllegalArgumentException("CONSTANT_LENGTH field statistics require recordSizeBytes 0.");
                }
                if (constantLength <= 0) {
                    throw new IllegalArgumentException(
                            "CONSTANT_LENGTH field statistics require a positive constantLength: " + constantLength);
                }
                long expectedLengthSum;
                try {
                    expectedLengthSum = Math.multiplyExact(fieldDocumentCount, (long) constantLength);
                } catch (final ArithmeticException exception) {
                    throw new IllegalArgumentException(
                            "CONSTANT_LENGTH field statistics length sum overflows.", exception);
                }
                if (fieldLengthSum != expectedLengthSum) {
                    throw new IllegalArgumentException(
                            "CONSTANT_LENGTH field statistics length sum must match count times constantLength.");
                }
            } else if (documentFieldRecordSizeBytes != Integer.BYTES) {
                throw new IllegalArgumentException("MEASURED_INT32_FIELD_LENGTH field statistics require recordSizeBytes 4.");
            } else if (constantLength != 0) {
                throw new IllegalArgumentException(
                        "MEASURED_INT32_FIELD_LENGTH field statistics must use constantLength 0.");
            } else if (fieldDocumentCount == 0L && fieldLengthSum != 0L) {
                throw new IllegalArgumentException(
                        "MEASURED_INT32_FIELD_LENGTH with no scoring-present documents must have length sum 0.");
            } else if (fieldDocumentCount > 0L && fieldLengthSum < fieldDocumentCount) {
                throw new IllegalArgumentException(
                        "MEASURED_INT32_FIELD_LENGTH length sum must be at least the positive document count.");
            }
        } else {
            if (documentFieldProfile != null
                    || documentFieldRecordSizeBytes != 0
                    || fieldDocumentCount != 0L
                    || fieldLengthSum != 0L
                    || constantLength != 0) {
                throw new IllegalArgumentException("Unavailable or absent field statistics must not carry values.");
            }
        }
    }

    /**
     * Returns present measured field statistics.
     *
     * @param fieldDocumentCount physical documents with positive measured field length
     * @param fieldLengthSum sum of positive measured field lengths
     * @return present measured statistics
     */
    public static ExecutionScoringFieldStatistics measured(
            final long fieldDocumentCount,
            final long fieldLengthSum) {
        return new ExecutionScoringFieldStatistics(
                ExecutionScoringFieldStatisticsStatus.PRESENT,
                ExecutionDocumentFieldStatisticsProfile.MEASURED_INT32_FIELD_LENGTH,
                Integer.BYTES,
                fieldDocumentCount,
                fieldLengthSum,
                0);
    }

    /**
     * Returns present constant field statistics.
     *
     * @param fieldDocumentCount physical document count in the constant population
     * @param constantLength positive constant scoring length
     * @return present constant statistics
     */
    public static ExecutionScoringFieldStatistics constant(
            final long fieldDocumentCount,
            final int constantLength) {
        final long fieldLengthSum;
        try {
            fieldLengthSum = Math.multiplyExact(fieldDocumentCount, (long) constantLength);
        } catch (final ArithmeticException exception) {
            throw new IllegalArgumentException("CONSTANT_LENGTH field statistics length sum overflows.", exception);
        }
        return new ExecutionScoringFieldStatistics(
                ExecutionScoringFieldStatisticsStatus.PRESENT,
                ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH,
                0,
                fieldDocumentCount,
                fieldLengthSum,
                constantLength);
    }

    /**
     * Returns a descriptor for a field that is validly absent from this barrel's scoring schema.
     *
     * @return absent field statistics descriptor
     */
    public static ExecutionScoringFieldStatistics absent() {
        return new ExecutionScoringFieldStatistics(
                ExecutionScoringFieldStatisticsStatus.ABSENT,
                null,
                0,
                0L,
                0L,
                0);
    }

    /**
     * Returns a fail-closed descriptor for unavailable scoring statistics.
     *
     * @return unavailable field statistics descriptor
     */
    public static ExecutionScoringFieldStatistics unavailable() {
        return new ExecutionScoringFieldStatistics(
                ExecutionScoringFieldStatisticsStatus.UNAVAILABLE,
                null,
                0,
                0L,
                0L,
                0);
    }
}

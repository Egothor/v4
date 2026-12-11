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
 * Immutable descriptor for one field's document-field statistics profile.
 *
 * <p>The descriptor describes the fixed-cell profile available for a field. It does not expose raw
 * bytes and does not perform scoring. A {@code recordSizeBytes} value of zero means that no
 * per-local-document artifact exists for the field and supported views obtain values from
 * configured profile constants.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param status availability status
 * @param profile document-field statistics profile when present
 * @param recordSizeBytes fixed cell width in bytes; zero means no per-local-document cells
 * @param constantLength configured positive length for {@code CONSTANT_LENGTH}, or {@code 0}
 */
public record ExecutionDocumentFieldStatistics(
        ExecutionScoringFieldStatisticsStatus status,
        ExecutionDocumentFieldStatisticsProfile profile,
        int recordSizeBytes,
        int constantLength) {

    /**
     * Creates a validated document-field statistics descriptor.
     *
     * @param status availability status
     * @param profile document-field statistics profile when present
     * @param recordSizeBytes fixed cell width in bytes
     * @param constantLength configured positive length for {@code CONSTANT_LENGTH}, or {@code 0}
     * @throws NullPointerException if a required enum value is {@code null}
     * @throws IllegalArgumentException if the status, profile, record size, and constant values are
     *         inconsistent
     */
    public ExecutionDocumentFieldStatistics {
        status = Objects.requireNonNull(status, "status");
        if (status == ExecutionScoringFieldStatisticsStatus.PRESENT) {
            profile = Objects.requireNonNull(profile, "profile");
            if (profile == ExecutionDocumentFieldStatisticsProfile.MEASURED_INT32_FIELD_LENGTH) {
                if (recordSizeBytes != Integer.BYTES) {
                    throw new IllegalArgumentException("MEASURED_INT32_FIELD_LENGTH requires recordSizeBytes 4.");
                }
                if (constantLength != 0) {
                    throw new IllegalArgumentException("MEASURED_INT32_FIELD_LENGTH must use constantLength 0.");
                }
            } else if (profile == ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH) {
                if (recordSizeBytes != 0) {
                    throw new IllegalArgumentException("CONSTANT_LENGTH requires recordSizeBytes 0.");
                }
                if (constantLength <= 0) {
                    throw new IllegalArgumentException(
                            "CONSTANT_LENGTH requires a positive constantLength: " + constantLength);
                }
            }
        } else if (profile != null || recordSizeBytes != 0 || constantLength != 0) {
            throw new IllegalArgumentException("Unavailable or absent document-field statistics must not carry values.");
        }
    }

    /**
     * Returns a present measured {@code int32} field-length profile descriptor.
     *
     * @return measured document-field statistics descriptor
     */
    public static ExecutionDocumentFieldStatistics measuredInt32FieldLength() {
        return new ExecutionDocumentFieldStatistics(
                ExecutionScoringFieldStatisticsStatus.PRESENT,
                ExecutionDocumentFieldStatisticsProfile.MEASURED_INT32_FIELD_LENGTH,
                Integer.BYTES,
                0);
    }

    /**
     * Returns a present zero-byte constant-length profile descriptor.
     *
     * @param constantLength configured positive length
     * @return constant document-field statistics descriptor
     */
    public static ExecutionDocumentFieldStatistics constantLength(final int constantLength) {
        return new ExecutionDocumentFieldStatistics(
                ExecutionScoringFieldStatisticsStatus.PRESENT,
                ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH,
                0,
                constantLength);
    }

    /**
     * Returns a descriptor for a field validly absent from this barrel.
     *
     * @return absent descriptor
     */
    public static ExecutionDocumentFieldStatistics absent() {
        return new ExecutionDocumentFieldStatistics(ExecutionScoringFieldStatisticsStatus.ABSENT, null, 0, 0);
    }

    /**
     * Returns a fail-closed descriptor for unavailable evidence.
     *
     * @return unavailable descriptor
     */
    public static ExecutionDocumentFieldStatistics unavailable() {
        return new ExecutionDocumentFieldStatistics(ExecutionScoringFieldStatisticsStatus.UNAVAILABLE, null, 0, 0);
    }
}

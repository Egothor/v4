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
 * Immutable BARREL-scope statistics root descriptor.
 *
 * <p>The descriptor is physical and snapshot-local. First Gamma G9 statistics are not
 * liveDocs-aware; deletes are reflected only when replacement publishes a new physical barrel. The
 * descriptor is intended for scorer preparation, diagnostics, and validation, not per-posting hot
 * loops.</p>
 *
 * @param status availability status
 * @param barrelId barrel identifier
 * @param barrelGeneration barrel generation
 * @param maxDoc physical document count represented by local document ids
 * @param formatVersion statistics root format version
 * @param layoutId statistics root layout identity
 * @param supportedScopeMask bit mask of supported {@link ExecutionScoringStatisticScope} ordinals
 * @param fieldStatisticsCount number of field-scope rows
 * @param termStatisticsCount number of term-scope rows
 * @param documentFieldProfileCount number of document-field profile rows
 * @param documentFieldStatisticsBytes total bytes used by positive-width document-field records
 * @param compatibilityIdentity stable root compatibility identity
 */
public record ExecutionScoringBarrelStatistics(
        ExecutionScoringFieldStatisticsStatus status,
        long barrelId,
        long barrelGeneration,
        int maxDoc,
        int formatVersion,
        String layoutId,
        int supportedScopeMask,
        int fieldStatisticsCount,
        int termStatisticsCount,
        int documentFieldProfileCount,
        long documentFieldStatisticsBytes,
        String compatibilityIdentity) {

    /**
     * Creates a validated BARREL-scope statistics descriptor.
     *
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if counts, ids, or byte sizes are invalid
     */
    public ExecutionScoringBarrelStatistics {
        status = Objects.requireNonNull(status, "status");
        layoutId = Objects.requireNonNull(layoutId, "layoutId");
        compatibilityIdentity = Objects.requireNonNull(compatibilityIdentity, "compatibilityIdentity");
        if (status == ExecutionScoringFieldStatisticsStatus.PRESENT) {
            if (barrelId < 0L || barrelGeneration < 0L || maxDoc < 0 || formatVersion < 0) {
                throw new IllegalArgumentException("Present BARREL statistics require non-negative identity values.");
            }
            if (layoutId.isBlank() || compatibilityIdentity.isBlank()) {
                throw new IllegalArgumentException("Present BARREL statistics require non-blank identity strings.");
            }
            if (fieldStatisticsCount < 0 || termStatisticsCount < 0 || documentFieldProfileCount < 0
                    || documentFieldStatisticsBytes < 0L) {
                throw new IllegalArgumentException("BARREL statistics counts and byte sizes must be non-negative.");
            }
        } else if (barrelId != -1L
                || barrelGeneration != -1L
                || maxDoc != 0
                || formatVersion != 0
                || supportedScopeMask != 0
                || fieldStatisticsCount != 0
                || termStatisticsCount != 0
                || documentFieldProfileCount != 0
                || documentFieldStatisticsBytes != 0L
                || !layoutId.isEmpty()
                || !compatibilityIdentity.isEmpty()) {
            throw new IllegalArgumentException("Unavailable BARREL statistics must not carry values.");
        }
    }

    /**
     * Returns a fail-closed BARREL-scope descriptor.
     *
     * @return unavailable descriptor
     */
    public static ExecutionScoringBarrelStatistics unavailable() {
        return new ExecutionScoringBarrelStatistics(
                ExecutionScoringFieldStatisticsStatus.UNAVAILABLE,
                -1L,
                -1L,
                0,
                0,
                "",
                0,
                0,
                0,
                0,
                0L,
                "");
    }
}

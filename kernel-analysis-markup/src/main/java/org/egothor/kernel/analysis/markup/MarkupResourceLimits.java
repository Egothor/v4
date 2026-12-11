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

package org.egothor.kernel.analysis.markup;

/**
 * Immutable resource limits for baseline markup extraction.
 *
 * @param maxInputBytes maximum input size in UTF-8 bytes
 * @param maxExtractedChars maximum total extracted characters
 * @param maxFieldValueCount maximum number of extracted field/value streams
 * @param maxFieldValueChars maximum characters in one extracted field/value stream
 * @param maxNestingDepth maximum parser nesting depth
 * @param maxZoneCount maximum number of emitted zones
 * @param maxDiagnostics maximum retained diagnostics
 * @param maxMalformedRecoveryEvents maximum malformed-input recovery events
 * @param maxEntityExpansionChars maximum entity or expansion output characters
 */
public record MarkupResourceLimits(
        long maxInputBytes,
        int maxExtractedChars,
        int maxFieldValueCount,
        int maxFieldValueChars,
        int maxNestingDepth,
        int maxZoneCount,
        int maxDiagnostics,
        int maxMalformedRecoveryEvents,
        int maxEntityExpansionChars) {

    private static final long DEFAULT_MAX_INPUT_BYTES = 1_048_576L;
    private static final int DEFAULT_MAX_EXTRACTED_CHARS = 1_048_576;
    private static final int DEFAULT_MAX_FIELD_VALUE_COUNT = 4_096;
    private static final int DEFAULT_MAX_FIELD_VALUE_CHARS = 262_144;
    private static final int DEFAULT_MAX_NESTING_DEPTH = 128;
    private static final int DEFAULT_MAX_ZONE_COUNT = 8_192;
    private static final int DEFAULT_MAX_DIAGNOSTICS = 64;
    private static final int DEFAULT_MAX_MALFORMED_RECOVERY_EVENTS = 128;
    private static final int DEFAULT_MAX_ENTITY_EXPANSION_CHARS = 262_144;

    /**
     * Creates resource limits.
     *
     * @param maxInputBytes maximum input size in UTF-8 bytes
     * @param maxExtractedChars maximum total extracted characters
     * @param maxFieldValueCount maximum number of extracted values
     * @param maxFieldValueChars maximum characters in one value
     * @param maxNestingDepth maximum parser nesting depth
     * @param maxZoneCount maximum emitted zone count
     * @param maxDiagnostics maximum retained diagnostics
     * @param maxMalformedRecoveryEvents maximum recovery events
     * @param maxEntityExpansionChars maximum entity or expansion output characters
     * @throws IllegalArgumentException if a positive limit is zero or negative, or a recovery limit
     *         is negative
     */
    public MarkupResourceLimits {
        requirePositive(maxInputBytes, "maxInputBytes");
        requirePositive(maxExtractedChars, "maxExtractedChars");
        requirePositive(maxFieldValueCount, "maxFieldValueCount");
        requirePositive(maxFieldValueChars, "maxFieldValueChars");
        requirePositive(maxNestingDepth, "maxNestingDepth");
        requirePositive(maxZoneCount, "maxZoneCount");
        requirePositive(maxDiagnostics, "maxDiagnostics");
        requireNonNegative(maxMalformedRecoveryEvents, "maxMalformedRecoveryEvents");
        requirePositive(maxEntityExpansionChars, "maxEntityExpansionChars");
    }

    /**
     * Returns conservative default limits for baseline markup extraction.
     *
     * @return default limits
     */
    public static MarkupResourceLimits defaults() {
        return new MarkupResourceLimits(
                DEFAULT_MAX_INPUT_BYTES,
                DEFAULT_MAX_EXTRACTED_CHARS,
                DEFAULT_MAX_FIELD_VALUE_COUNT,
                DEFAULT_MAX_FIELD_VALUE_CHARS,
                DEFAULT_MAX_NESTING_DEPTH,
                DEFAULT_MAX_ZONE_COUNT,
                DEFAULT_MAX_DIAGNOSTICS,
                DEFAULT_MAX_MALFORMED_RECOVERY_EVENTS,
                DEFAULT_MAX_ENTITY_EXPANSION_CHARS);
    }

    private static void requirePositive(final long value, final String name) {
        if (value <= 0L) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
    }
}

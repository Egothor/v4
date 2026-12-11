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

package org.egothor.kernel.analysis.document;

/**
 * Immutable resource limits for baseline document-source extraction.
 *
 * @param maxInputBytes maximum accepted source bytes
 * @param maxExtractedCharacters maximum total extracted characters retained in results
 * @param maxFieldValueCount maximum number of extracted field/value records
 * @param maxFieldValueCharacters maximum characters in one field/value record
 * @param maxMetadataCharacters maximum safe metadata/provenance characters
 * @param maxDiagnostics maximum retained diagnostics
 * @param maxNestingDepth maximum XML or package nesting depth where applicable
 * @param maxEmbeddedObjectCount maximum embedded object count; T18d baseline extractors require zero
 * @param maxContainerEntries maximum archive/container entries
 * @param maxExpansionRatio maximum uncompressed-to-compressed expansion ratio
 * @param maxTemporaryBytes maximum temporary bytes; T18d baseline in-process extractors require zero
 * @param timeoutNanos timeout budget in nanoseconds, or zero when no timeout is configured
 */
public record ExtractionResourceLimits(
        long maxInputBytes,
        int maxExtractedCharacters,
        int maxFieldValueCount,
        int maxFieldValueCharacters,
        int maxMetadataCharacters,
        int maxDiagnostics,
        int maxNestingDepth,
        int maxEmbeddedObjectCount,
        int maxContainerEntries,
        double maxExpansionRatio,
        long maxTemporaryBytes,
        long timeoutNanos) {

    private static final long DEFAULT_MAX_INPUT_BYTES = 20_971_520L;
    private static final int DEFAULT_MAX_EXTRACTED_CHARACTERS = 1_048_576;
    private static final int DEFAULT_MAX_FIELD_VALUE_COUNT = 16;
    private static final int DEFAULT_MAX_FIELD_VALUE_CHARACTERS = 1_048_576;
    private static final int DEFAULT_MAX_METADATA_CHARACTERS = 4_096;
    private static final int DEFAULT_MAX_DIAGNOSTICS = 32;
    private static final int DEFAULT_MAX_NESTING_DEPTH = 128;
    private static final int DEFAULT_MAX_EMBEDDED_OBJECT_COUNT = 0;
    private static final int DEFAULT_MAX_CONTAINER_ENTRIES = 1_024;
    private static final double DEFAULT_MAX_EXPANSION_RATIO = 64.0d;
    private static final long DEFAULT_MAX_TEMPORARY_BYTES = 0L;
    private static final long DEFAULT_TIMEOUT_NANOS = 0L;

    /**
     * Creates resource limits.
     *
     * @param maxInputBytes maximum accepted source bytes
     * @param maxExtractedCharacters maximum retained extracted characters
     * @param maxFieldValueCount maximum field/value records
     * @param maxFieldValueCharacters maximum characters in one field/value record
     * @param maxMetadataCharacters maximum safe metadata/provenance characters
     * @param maxDiagnostics maximum retained diagnostics
     * @param maxNestingDepth maximum nesting depth
     * @param maxEmbeddedObjectCount maximum embedded object count; must be zero for T18d baseline
     *         extractors because embedded objects are rejected before text extraction
     * @param maxContainerEntries maximum package entries
     * @param maxExpansionRatio maximum expansion ratio
     * @param maxTemporaryBytes maximum temporary bytes; must be zero because T18d baseline
     *         extractors do not create temporary files
     * @param timeoutNanos timeout budget in nanoseconds, or zero when disabled
     * @throws IllegalArgumentException if any required positive limit is not positive or a
     *         non-negative limit is negative
     */
    public ExtractionResourceLimits {
        requirePositive(maxInputBytes, "maxInputBytes");
        requirePositive(maxExtractedCharacters, "maxExtractedCharacters");
        requirePositive(maxFieldValueCount, "maxFieldValueCount");
        requirePositive(maxFieldValueCharacters, "maxFieldValueCharacters");
        requirePositive(maxMetadataCharacters, "maxMetadataCharacters");
        requirePositive(maxDiagnostics, "maxDiagnostics");
        requirePositive(maxNestingDepth, "maxNestingDepth");
        requireZero(maxEmbeddedObjectCount, "maxEmbeddedObjectCount");
        requirePositive(maxContainerEntries, "maxContainerEntries");
        if (!Double.isFinite(maxExpansionRatio) || maxExpansionRatio < 1.0d) {
            throw new IllegalArgumentException("maxExpansionRatio must be finite and at least 1.0.");
        }
        requireZero(maxTemporaryBytes, "maxTemporaryBytes");
        requireNonNegative(timeoutNanos, "timeoutNanos");
    }

    /**
     * Returns conservative default limits for baseline in-process extraction.
     *
     * @return default extraction limits
     */
    public static ExtractionResourceLimits defaults() {
        return new ExtractionResourceLimits(
                DEFAULT_MAX_INPUT_BYTES,
                DEFAULT_MAX_EXTRACTED_CHARACTERS,
                DEFAULT_MAX_FIELD_VALUE_COUNT,
                DEFAULT_MAX_FIELD_VALUE_CHARACTERS,
                DEFAULT_MAX_METADATA_CHARACTERS,
                DEFAULT_MAX_DIAGNOSTICS,
                DEFAULT_MAX_NESTING_DEPTH,
                DEFAULT_MAX_EMBEDDED_OBJECT_COUNT,
                DEFAULT_MAX_CONTAINER_ENTRIES,
                DEFAULT_MAX_EXPANSION_RATIO,
                DEFAULT_MAX_TEMPORARY_BYTES,
                DEFAULT_TIMEOUT_NANOS);
    }

    private static void requirePositive(final long value, final String name) {
        if (value <= 0L) {
            throw new IllegalArgumentException(name + " must be positive.");
        }
    }

    private static void requirePositive(final int value, final String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive.");
        }
    }

    private static void requireNonNegative(final long value, final String name) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must not be negative.");
        }
    }

    private static void requireZero(final long value, final String name) {
        if (value != 0L) {
            throw new IllegalArgumentException(name + " must be zero for baseline extraction.");
        }
    }

    private static void requireZero(final int value, final String name) {
        if (value != 0) {
            throw new IllegalArgumentException(name + " must be zero for baseline extraction.");
        }
    }
}

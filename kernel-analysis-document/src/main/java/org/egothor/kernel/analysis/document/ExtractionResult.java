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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable closed result envelope for one extraction operation.
 *
 * <p>The result owns only copied strings, records, provenance, and diagnostics. It does not expose
 * parser workspaces, dependency-specific objects, mutable buffers, raw bytes, stack traces, local
 * paths, credentials, or unbounded metadata.</p>
 */
public final class ExtractionResult {

    private final ExtractionStatus status;
    private final List<ExtractedFieldValue> values;
    private final ExtractionProvenance provenance;
    private final ExtractionDiagnostics diagnostics;
    private final boolean truncated;
    private final boolean partial;

    private ExtractionResult(
            final ExtractionStatus status,
            final List<ExtractedFieldValue> values,
            final ExtractionProvenance provenance,
            final ExtractionDiagnostics diagnostics,
            final boolean truncated,
            final boolean partial) {
        this.status = status;
        this.values = List.copyOf(values);
        this.provenance = provenance;
        this.diagnostics = diagnostics;
        this.truncated = truncated;
        this.partial = partial;
    }

    /**
     * Creates a bounded immutable extraction result.
     *
     * @param status closed result status
     * @param values ordered extracted field/value streams
     * @param provenance safe provenance summary
     * @param diagnostics bounded diagnostics
     * @param limits resource limits
     * @param truncated truncation flag
     * @param partial partial-output flag
     * @return immutable extraction result
     * @throws NullPointerException if a required argument or retained value is {@code null}
     * @throws IllegalArgumentException if values exceed configured limits or the status is
     *         inconsistent with output values
     */
    public static ExtractionResult bounded(
            final ExtractionStatus status,
            final List<ExtractedFieldValue> values,
            final ExtractionProvenance provenance,
            final ExtractionDiagnostics diagnostics,
            final ExtractionResourceLimits limits,
            final boolean truncated,
            final boolean partial) {
        final ExtractionStatus checkedStatus = Objects.requireNonNull(status, "status");
        final List<ExtractedFieldValue> sourceValues = Objects.requireNonNull(values, "values");
        final ExtractionProvenance checkedProvenance = Objects.requireNonNull(provenance, "provenance");
        final ExtractionDiagnostics checkedDiagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        final ExtractionResourceLimits checkedLimits = Objects.requireNonNull(limits, "limits");
        if (isRejected(checkedStatus) && !sourceValues.isEmpty()) {
            throw new IllegalArgumentException("rejected extraction results must not contain values.");
        }
        if (metadataCharacters(checkedProvenance) > checkedLimits.maxMetadataCharacters()) {
            throw new IllegalArgumentException("extraction provenance exceeds maxMetadataCharacters.");
        }
        final int sourceSize = sourceValues.size();
        if (sourceSize > checkedLimits.maxFieldValueCount()) {
            throw new IllegalArgumentException("extracted field/value count exceeds maxFieldValueCount.");
        }
        final ArrayList<ExtractedFieldValue> copiedValues = new ArrayList<>(sourceSize);
        long totalCharacters = 0L;
        for (int index = 0; index < sourceSize; index++) {
            final ExtractedFieldValue value = Objects.requireNonNull(sourceValues.get(index), "values element");
            if (value.text().length() > checkedLimits.maxFieldValueCharacters()) {
                throw new IllegalArgumentException("extracted value exceeds maxFieldValueCharacters.");
            }
            totalCharacters += value.text().length();
            if (totalCharacters > checkedLimits.maxExtractedCharacters()) {
                throw new IllegalArgumentException("extracted text exceeds maxExtractedCharacters.");
            }
            copiedValues.add(value);
        }
        return new ExtractionResult(
                checkedStatus,
                copiedValues,
                checkedProvenance,
                checkedDiagnostics,
                truncated,
                partial);
    }

    /**
     * Returns the closed extraction status.
     *
     * @return extraction status
     */
    public ExtractionStatus status() {
        return this.status;
    }

    /**
     * Returns ordered extracted field/value streams.
     *
     * @return immutable extracted values
     */
    public List<ExtractedFieldValue> values() {
        return this.values;
    }

    /**
     * Returns safe extraction provenance.
     *
     * @return provenance summary
     */
    public ExtractionProvenance provenance() {
        return this.provenance;
    }

    /**
     * Returns bounded extraction diagnostics.
     *
     * @return diagnostics
     */
    public ExtractionDiagnostics diagnostics() {
        return this.diagnostics;
    }

    /**
     * Returns whether any output was truncated.
     *
     * @return {@code true} when output was truncated
     */
    public boolean truncated() {
        return this.truncated;
    }

    /**
     * Returns whether the result is explicitly partial.
     *
     * @return {@code true} when output is partial
     */
    public boolean partial() {
        return this.partial;
    }

    static boolean isRejected(final ExtractionStatus status) {
        return status != ExtractionStatus.EXTRACTED && status != ExtractionStatus.PARTIAL_WITH_DIAGNOSTICS;
    }

    private static int metadataCharacters(final ExtractionProvenance provenance) {
        return provenance.extractorKind().length()
                + provenance.extractorVersion().length()
                + provenance.extractorDescriptorFingerprint().length()
                + provenance.sourceFormat().name().length()
                + provenance.policyId().length()
                + provenance.sourceContentFingerprint().length();
    }
}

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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable result of a markup extraction operation.
 *
 * <p>Instances are created through {@link #bounded(List, MarkupDiagnostics, MarkupResourceLimits)}
 * so extraction results are validated against the same resource limits that govern the extractor.
 * Values are retained in deterministic insertion order and are defensively copied. The class does
 * not represent analyzer tokens, term hashes, posting evidence, or persistent storage.</p>
 *
 * <p>This class is immutable and thread-safe after construction. It retains copied {@link String}
 * and record values only; it must not retain parser workspaces or caller-owned mutable
 * collections.</p>
 */
public final class ExtractedMarkupDocument {

    private final List<ExtractedMarkupValue> values;
    private final MarkupDiagnostics diagnostics;

    private ExtractedMarkupDocument(
            final List<ExtractedMarkupValue> values,
            final MarkupDiagnostics diagnostics) {
        this.values = List.copyOf(values);
        this.diagnostics = diagnostics;
    }

    /**
     * Creates a bounded immutable extraction result.
     *
     * @param values ordered extracted field/value streams
     * @param diagnostics bounded extraction diagnostics
     * @param limits resource limits that constrain the result
     * @return immutable bounded extraction result
     * @throws NullPointerException if an argument or value element is {@code null}
     * @throws IllegalArgumentException if the extracted values exceed configured value count,
     *         per-value character, total character, or zone count limits
     */
    public static ExtractedMarkupDocument bounded(
            final List<ExtractedMarkupValue> values,
            final MarkupDiagnostics diagnostics,
            final MarkupResourceLimits limits) {
        final List<ExtractedMarkupValue> source = Objects.requireNonNull(values, "values");
        final MarkupDiagnostics checkedDiagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        final MarkupResourceLimits checkedLimits = Objects.requireNonNull(limits, "limits");
        final int sourceSize = source.size();
        if (sourceSize > checkedLimits.maxFieldValueCount()) {
            throw new IllegalArgumentException("extracted value count exceeds maxFieldValueCount.");
        }
        final ArrayList<ExtractedMarkupValue> copied = new ArrayList<>(sourceSize);
        long totalChars = 0L;
        int zoneCount = 0;
        for (int index = 0; index < sourceSize; index++) {
            final ExtractedMarkupValue value = Objects.requireNonNull(source.get(index), "values element");
            if (value.text().length() > checkedLimits.maxFieldValueChars()) {
                throw new IllegalArgumentException("extracted value exceeds maxFieldValueChars.");
            }
            totalChars += value.text().length();
            if (totalChars > checkedLimits.maxExtractedChars()) {
                throw new IllegalArgumentException("extracted text exceeds maxExtractedChars.");
            }
            if (value.zoneKind() != MarkupZoneKind.UNKNOWN) {
                zoneCount++;
                if (zoneCount > checkedLimits.maxZoneCount()) {
                    throw new IllegalArgumentException("extracted zone count exceeds maxZoneCount.");
                }
            }
            copied.add(value);
        }
        return new ExtractedMarkupDocument(copied, checkedDiagnostics);
    }

    /**
     * Returns ordered extracted field/value streams.
     *
     * @return immutable extracted values
     */
    public List<ExtractedMarkupValue> values() {
        return this.values;
    }

    /**
     * Returns bounded extraction diagnostics.
     *
     * @return diagnostics retained for this extraction
     */
    public MarkupDiagnostics diagnostics() {
        return this.diagnostics;
    }
}

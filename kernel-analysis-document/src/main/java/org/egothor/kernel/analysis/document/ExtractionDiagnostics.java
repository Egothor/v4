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
 * Immutable bounded diagnostic collection for an extraction result.
 */
public final class ExtractionDiagnostics {

    private static final ExtractionDiagnostics EMPTY = new ExtractionDiagnostics(List.of(), 0);

    private final List<ExtractionDiagnostic> diagnostics;
    private final int discardedDiagnosticCount;

    private ExtractionDiagnostics(
            final List<ExtractionDiagnostic> diagnostics,
            final int discardedDiagnosticCount) {
        this.diagnostics = List.copyOf(diagnostics);
        this.discardedDiagnosticCount = discardedDiagnosticCount;
    }

    /**
     * Returns an empty diagnostics collection.
     *
     * @return empty diagnostics
     */
    public static ExtractionDiagnostics empty() {
        return EMPTY;
    }

    /**
     * Copies diagnostics while enforcing the configured diagnostic limit.
     *
     * @param diagnostics diagnostics supplied by an extractor
     * @param limits resource limits defining the retained count
     * @return immutable bounded diagnostics
     * @throws NullPointerException if a required argument or retained element is {@code null}
     */
    public static ExtractionDiagnostics bounded(
            final List<ExtractionDiagnostic> diagnostics,
            final ExtractionResourceLimits limits) {
        final List<ExtractionDiagnostic> source = Objects.requireNonNull(diagnostics, "diagnostics");
        final ExtractionResourceLimits checkedLimits = Objects.requireNonNull(limits, "limits");
        final int sourceSize = source.size();
        if (sourceSize == 0) {
            return EMPTY;
        }
        final int retainedCount = Math.min(sourceSize, checkedLimits.maxDiagnostics());
        final ArrayList<ExtractionDiagnostic> retained = new ArrayList<>(retainedCount);
        for (int index = 0; index < retainedCount; index++) {
            retained.add(Objects.requireNonNull(source.get(index), "diagnostics element"));
        }
        return new ExtractionDiagnostics(retained, sourceSize - retainedCount);
    }

    /**
     * Returns retained diagnostics in deterministic insertion order.
     *
     * @return immutable retained diagnostics
     */
    public List<ExtractionDiagnostic> all() {
        return this.diagnostics;
    }

    /**
     * Returns the retained diagnostic count.
     *
     * @return diagnostic count
     */
    public int size() {
        return this.diagnostics.size();
    }

    /**
     * Returns whether no diagnostics were retained.
     *
     * @return {@code true} when no diagnostics are retained
     */
    public boolean isEmpty() {
        return this.diagnostics.isEmpty();
    }

    /**
     * Returns the number of diagnostics discarded by the configured limit.
     *
     * @return discarded diagnostic count
     */
    public int discardedDiagnosticCount() {
        return this.discardedDiagnosticCount;
    }
}

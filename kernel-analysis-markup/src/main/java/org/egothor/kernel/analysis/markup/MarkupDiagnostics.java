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
 * Immutable bounded collection of markup extraction diagnostics.
 */
public final class MarkupDiagnostics {

    private static final MarkupDiagnostics EMPTY = new MarkupDiagnostics(List.of(), 0);

    private final List<MarkupDiagnostic> diagnostics;
    private final int discardedDiagnosticCount;

    private MarkupDiagnostics(
            final List<MarkupDiagnostic> diagnostics,
            final int discardedDiagnosticCount) {
        this.diagnostics = List.copyOf(diagnostics);
        this.discardedDiagnosticCount = discardedDiagnosticCount;
    }

    /**
     * Returns an empty diagnostics collection.
     *
     * @return empty diagnostics
     */
    public static MarkupDiagnostics empty() {
        return EMPTY;
    }

    /**
     * Copies diagnostics while enforcing the configured maximum diagnostic count.
     *
     * <p>The method retains at most {@link MarkupResourceLimits#maxDiagnostics()} elements and does
     * not materialize a full defensive copy before applying that bound. Only retained elements are
     * dereferenced and validated.</p>
     *
     * @param diagnostics diagnostics supplied by an extractor
     * @param limits resource limits that define the diagnostic bound
     * @return immutable bounded diagnostics
     * @throws NullPointerException if an argument or retained diagnostic element is {@code null}
     */
    public static MarkupDiagnostics bounded(
            final List<MarkupDiagnostic> diagnostics,
            final MarkupResourceLimits limits) {
        Objects.requireNonNull(limits, "limits");
        final List<MarkupDiagnostic> source = Objects.requireNonNull(diagnostics, "diagnostics");
        final int maxDiagnostics = limits.maxDiagnostics();
        final int sourceSize = source.size();
        if (sourceSize == 0) {
            return EMPTY;
        }
        final int retainedCount = Math.min(sourceSize, maxDiagnostics);
        final ArrayList<MarkupDiagnostic> retained = new ArrayList<>(retainedCount);
        for (int index = 0; index < retainedCount; index++) {
            retained.add(Objects.requireNonNull(source.get(index), "diagnostics element"));
        }
        return new MarkupDiagnostics(retained, sourceSize - retainedCount);
    }

    static MarkupDiagnostics retained(
            final List<MarkupDiagnostic> diagnostics,
            final int discardedDiagnosticCount) {
        final List<MarkupDiagnostic> source = Objects.requireNonNull(diagnostics, "diagnostics");
        if (discardedDiagnosticCount < 0) {
            throw new IllegalArgumentException("discardedDiagnosticCount must not be negative.");
        }
        if (source.isEmpty() && discardedDiagnosticCount == 0) {
            return EMPTY;
        }
        final ArrayList<MarkupDiagnostic> retained = new ArrayList<>(source.size());
        for (MarkupDiagnostic diagnostic : source) {
            retained.add(Objects.requireNonNull(diagnostic, "diagnostics element"));
        }
        return new MarkupDiagnostics(retained, discardedDiagnosticCount);
    }

    /**
     * Returns immutable diagnostics retained after bounding.
     *
     * @return diagnostics in deterministic insertion order
     */
    public List<MarkupDiagnostic> all() {
        return this.diagnostics;
    }

    /**
     * Returns the number of retained diagnostics.
     *
     * @return retained diagnostic count
     */
    public int size() {
        return this.diagnostics.size();
    }

    /**
     * Returns whether no diagnostics were retained.
     *
     * @return {@code true} when the retained diagnostic list is empty
     */
    public boolean isEmpty() {
        return this.diagnostics.isEmpty();
    }

    /**
     * Returns the number of diagnostics discarded because of resource limits.
     *
     * @return discarded diagnostic count
     */
    public int discardedDiagnosticCount() {
        return this.discardedDiagnosticCount;
    }
}

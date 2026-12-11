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

package org.egothor.kernel.api.query;

import java.util.List;
import java.util.Objects;

/**
 * Immutable public diagnostics associated with a {@link SearchResult} or query failure.
 *
 * <p>The record is intentionally query-scoped. Implementations must not use it as mutable
 * process-global state, a last-query side channel, or a holder for mutable execution workspaces.
 * Instances are immutable, thread-safe, own no I/O resources, and may be shared between threads or
 * retained after the corresponding request completes.</p>
 *
 * <p>Prefix expansion diagnostics cover direct prefix clauses and supported trailing-prefix
 * wildcard clauses. Exact numeric queries normally have empty diagnostics because exact lookup does
 * not require lexicon enumeration. When diagnostics are disabled in {@link PrefixExpansionOptions},
 * successful results may contain no prefix diagnostics even though prefix expansion occurred.
 * Explicit degraded prefix execution is the exception: if unavailable barrels are omitted, a safe
 * aggregate diagnostic must remain visible so incomplete recall is not silent. Such a safety
 * diagnostic does not expose accepted terms; disclosure policy is honored only when ordinary prefix
 * diagnostics are enabled. Implementations must treat diagnostics as observational state that does
 * not affect scoring or result ordering.</p>
 *
 * @param prefixExpansions prefix and supported wildcard expansion diagnostics; must not be
 *        {@code null} and must not contain {@code null}
 * @param queryDiagnostics parser, binder, unsupported-shape, analyzer, and execution diagnostics;
 *        must not be {@code null} and must not contain {@code null}
 */
public record SearchDiagnostics(
        List<PrefixExpansionDiagnostics> prefixExpansions,
        List<SearchQueryDiagnostic> queryDiagnostics) {

    private static final SearchDiagnostics EMPTY = new SearchDiagnostics(List.of(), List.of());

    /**
     * Creates validated immutable search diagnostics with no query-string diagnostics.
     *
     * @param prefixExpansions prefix and supported wildcard expansion diagnostics; must not be
     *        {@code null} and must not contain {@code null}
     * @throws NullPointerException if {@code prefixExpansions} or any element is {@code null}
     */
    public SearchDiagnostics(final List<PrefixExpansionDiagnostics> prefixExpansions) {
        this(prefixExpansions, List.of());
    }

    /**
     * Creates validated immutable search diagnostics.
     *
     * <p>The supplied list is defensively copied with {@code List.copyOf}. Later caller
     * mutation of the input list cannot affect this object. Construction is {@code O(n)} in the
     * number of diagnostic entries.</p>
     *
     * @param prefixExpansions prefix and supported wildcard expansion diagnostics; must not be
     *        {@code null} and must not contain {@code null}
     * @param queryDiagnostics parser, binder, unsupported-shape, analyzer, and execution
     *        diagnostics; must not be {@code null} and must not contain {@code null}
     * @throws NullPointerException if either list or any element is {@code null}
     */
    public SearchDiagnostics {
        Objects.requireNonNull(prefixExpansions, "prefixExpansions");
        for (int index = 0; index < prefixExpansions.size(); index++) {
            Objects.requireNonNull(prefixExpansions.get(index), "prefixExpansions[" + index + "]");
        }
        prefixExpansions = List.copyOf(prefixExpansions);
        Objects.requireNonNull(queryDiagnostics, "queryDiagnostics");
        for (int index = 0; index < queryDiagnostics.size(); index++) {
            Objects.requireNonNull(queryDiagnostics.get(index), "queryDiagnostics[" + index + "]");
        }
        queryDiagnostics = List.copyOf(queryDiagnostics);
    }

    /**
     * Returns an empty diagnostics object.
     *
     * <p>The returned singleton is immutable and safe to share. It represents either a query path
     * with no public diagnostics or a failure path where no safe query diagnostics were available.</p>
     *
     * @return immutable empty diagnostics
     */
    public static SearchDiagnostics empty() {
        return EMPTY;
    }

    /**
     * Returns whether this diagnostics object contains no query-family diagnostics.
     *
     * @return {@code true} when no diagnostics are present
     */
    public boolean isEmpty() {
        return this.prefixExpansions.isEmpty() && this.queryDiagnostics.isEmpty();
    }
}

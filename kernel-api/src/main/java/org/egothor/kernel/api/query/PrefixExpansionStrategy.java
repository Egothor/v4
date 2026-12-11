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

/**
 * Selects how a prefix-capable query chooses globally unique expanded terms before posting
 * execution.
 *
 * <p>The strategy is a query-time policy for {@link PrefixQuery} and supported trailing-prefix
 * {@link WildcardQuery} execution. It does not introduce a mandatory global term lexicon and it
 * does not change exact query execution, which remains numeric {@code FieldTermKey} lookup by the
 * implementation. Accepted terms selected by any strategy must still execute through ordinary
 * posting lookup with mandatory {@code liveDocs} filtering.</p>
 *
 * <p>Bounded strategies reduce expansion cost and retained candidate memory by keeping only a
 * caller-limited number of globally unique terms. They can intentionally reduce recall relative to
 * {@link #COMPLETE}. Enum constants are immutable, thread-safe, allocate no per-query state, and
 * perform no I/O.</p>
 */
public enum PrefixExpansionStrategy {

    /**
     * Expands every matching globally unique term, subject to the implementation hard maximum.
     *
     * <p>This is the default strategy. It is the only strategy whose caller-supplied expansion
     * limit is {@code 0}. If the implementation hard maximum would be exceeded, execution must fail
     * closed before posting execution rather than silently truncating the expansion.</p>
     */
    COMPLETE,

    /**
     * Keeps the first {@code N} globally unique terms in deterministic lexicographic order.
     *
     * <p>The requested expansion limit is mandatory and positive for this strategy. Recall may be
     * intentionally pruned by the caller's limit, but all accepted terms still execute through exact
     * numeric posting lookup with live-document filtering. Implementations should avoid
     * materializing more candidate state than is required for deterministic first-N selection and
     * hash-collision validation of accepted terms.</p>
     */
    FIRST_N,

    /**
     * Keeps the top {@code N} globally most selective terms by the implementation's documented
     * IDF-like snapshot statistic.
     *
     * <p>The requested expansion limit is mandatory and positive for this strategy. The resident
     * implementation uses summed physical posting counts over the active snapshot and resolves ties
     * deterministically by canonical term bytes and term hash. Those statistics may include
     * documents that are later filtered by {@code liveDocs}; result visibility is still enforced
     * during posting execution. Streaming implementations may rescan lexicon cursors to validate
     * that retained terms cannot match pruned same-hash candidates during exact posting lookup.</p>
     */
    GLOBAL_IDF_TOP_N
}

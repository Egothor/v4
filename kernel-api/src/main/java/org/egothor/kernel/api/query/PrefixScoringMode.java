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
 * Selects how accepted expanded terms from one prefix-capable query clause contribute to document
 * scores.
 *
 * <p>The mode applies to direct {@link PrefixQuery} execution, supported trailing
 * {@link WildcardQuery} forms that an implementation translates to prefix execution, and
 * query-string prefix atoms. It does not change exact query lookup, prefix expansion strategy,
 * accepted-term disclosure, degraded execution policy, or mandatory {@code liveDocs} filtering.
 * Supported Gamma mixed exact, prefix, phrase, and proximity plans apply the selected prefix
 * scoring mode when phrase/proximity scoring context is present. Unsupported future query forms,
 * such as prefix or wildcard syntax inside a phrase or proximity clause, remain outside this
 * contract and must fail closed where applicable.</p>
 *
 * <p>Enum constants are immutable, thread-safe, allocate no per-query state, and perform no I/O.
 * Gamma G9 scalar BM25 and TF-IDF scoring preserve this distinction; implementations must not
 * silently execute one mode as the other under non-linear or document-frequency-aware scorers.</p>
 */
public enum PrefixScoringMode {

    /**
     * Scores each accepted expanded term as an ordinary exact term in a logical disjunction.
     *
     * <p>A document that matches more than one accepted expanded term must still appear at most once
     * in the public result set. Each matching expanded term contributes its own exact-term score,
     * and those contributions are summed.</p>
     */
    EXPANDED_TERMS_SCORE_INDEPENDENTLY,

    /**
     * Merges frequencies from all accepted expanded terms per document before scoring the prefix
     * clause.
     *
     * <p>This mode models the prefix clause as one logical prefix token for the scoring step. The
     * document remains represented by one public hit, and the merged frequency is still filtered by
     * {@code liveDocs} before the document can be scored. G9 scalar scoring uses an estimated union
     * document frequency for this logical token until exact prefix-union statistics are available.</p>
     */
    MERGE_EXPANDED_TERM_FREQUENCIES
}

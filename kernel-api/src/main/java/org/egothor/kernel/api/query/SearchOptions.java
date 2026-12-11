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

import java.util.Objects;
import org.egothor.kernel.api.scoring.ScoringOptions;

/**
 * Immutable query execution options for {@link SearchRequest} and public query-string search.
 *
 * <p>Prefix options apply to {@link PrefixQuery} and to supported trailing {@link WildcardQuery}
 * shapes that an implementation explicitly translates to prefix execution. The prefix scoring mode
 * held by those options affects only accepted expanded terms and must not alter exact numeric query
 * results. Query-string options apply only to public query-string entry points and do not change
 * pre-bound query objects. Phrase/proximity options define bounded Gamma G8 query-string parsing,
 * binding, diagnostics, and positional execution policy for phrase and proximity clauses. Scoring
 * options select the Gamma G9 scoring contract and model parameters for execution paths that support
 * final Gamma scoring. Skip usage controls optional posting skip-directory traversal where a
 * storage implementation provides trusted rebuildable skip metadata; it does not change query
 * matching, scoring, or live-document filtering semantics. The search window selects the one-based
 * kernel-ranked result range to return; it has no user-interface, authorization, audit, redaction,
 * cache, or product-profile semantics.</p>
 *
 * <p>Gamma G9 execution paths consume {@link #scoringOptions()} for the supported exact, Boolean,
 * prefix, phrase, and proximity scoring families. Legacy compatibility fallbacks, where explicitly
 * documented by a storage adapter, must surface diagnostics rather than silently replacing the
 * selected scoring contract.</p>
 *
 * <p>Instances are immutable, thread-safe, and resource-free. They hold only policy values and can
 * be reused across requests without synchronization. Construction performs structural validation
 * only and does not allocate query execution workspaces, open barrels, enumerate local lexicons, or
 * read postings.</p>
 *
 * @param prefixExpansionOptions prefix expansion policy; must not be {@code null}
 * @param queryStringOptions query-string parse and binding policy; must not be {@code null}
 * @param phraseProximityOptions phrase/proximity parser and execution limit policy; must not be
 *        {@code null}
 * @param scoringOptions scoring model and parameter policy; must not be {@code null}
 * @param skipUsagePolicy optional posting skip-directory traversal policy; must not be {@code null}
 * @param window one-based ranked result window; must not be {@code null}
 */
public record SearchOptions(
        PrefixExpansionOptions prefixExpansionOptions,
        QueryStringSearchOptions queryStringOptions,
        PhraseProximityOptions phraseProximityOptions,
        ScoringOptions scoringOptions,
        SkipUsagePolicy skipUsagePolicy,
        SearchWindow window) {

    /**
     * Creates validated immutable search options with default query-string policy.
     *
     * @param prefixExpansionOptions prefix expansion policy; must not be {@code null}
     * @throws NullPointerException if {@code prefixExpansionOptions} is {@code null}
     */
    public SearchOptions(final PrefixExpansionOptions prefixExpansionOptions) {
        this(
                prefixExpansionOptions,
                QueryStringSearchOptions.defaults(),
                PhraseProximityOptions.defaults(),
                ScoringOptions.defaults(),
                SkipUsagePolicy.ENABLED_AUTO,
                SearchWindow.first(SearchWindow.DEFAULT_MAX_HITS));
    }

    /**
     * Creates validated immutable search options with default phrase/proximity policy.
     *
     * <p>This constructor is retained for source compatibility with Gamma G7 callers that supplied
     * prefix and query-string options before G8a introduced phrase/proximity limits.</p>
     *
     * @param prefixExpansionOptions prefix expansion policy; must not be {@code null}
     * @param queryStringOptions query-string parse and binding policy; must not be {@code null}
     * @throws NullPointerException if either argument is {@code null}
     */
    public SearchOptions(
            final PrefixExpansionOptions prefixExpansionOptions,
            final QueryStringSearchOptions queryStringOptions) {
        this(
                prefixExpansionOptions,
                queryStringOptions,
                PhraseProximityOptions.defaults(),
                ScoringOptions.defaults(),
                SkipUsagePolicy.ENABLED_AUTO,
                SearchWindow.first(SearchWindow.DEFAULT_MAX_HITS));
    }

    /**
     * Creates validated immutable search options with default scoring policy.
     *
     * <p>This constructor is retained for source compatibility with Gamma G8 callers that supplied
     * prefix, query-string, and phrase/proximity options before G9a introduced scoring options.</p>
     *
     * @param prefixExpansionOptions prefix expansion policy; must not be {@code null}
     * @param queryStringOptions query-string parse and binding policy; must not be {@code null}
     * @param phraseProximityOptions phrase/proximity parser and execution limit policy; must not be
     *        {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    public SearchOptions(
            final PrefixExpansionOptions prefixExpansionOptions,
            final QueryStringSearchOptions queryStringOptions,
            final PhraseProximityOptions phraseProximityOptions) {
        this(
                prefixExpansionOptions,
                queryStringOptions,
                phraseProximityOptions,
                ScoringOptions.defaults(),
                SkipUsagePolicy.ENABLED_AUTO,
                SearchWindow.first(SearchWindow.DEFAULT_MAX_HITS));
    }

    /**
     * Creates validated immutable search options with default skip traversal policy.
     *
     * <p>This constructor is retained for source compatibility with Gamma G9 callers that supplied
     * scoring options before Epsilon E1a introduced optional posting skip-directory traversal.</p>
     *
     * @param prefixExpansionOptions prefix expansion policy; must not be {@code null}
     * @param queryStringOptions query-string parse and binding policy; must not be {@code null}
     * @param phraseProximityOptions phrase/proximity parser and execution limit policy; must not be
     *        {@code null}
     * @param scoringOptions scoring model and parameter policy; must not be {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    public SearchOptions(
            final PrefixExpansionOptions prefixExpansionOptions,
            final QueryStringSearchOptions queryStringOptions,
            final PhraseProximityOptions phraseProximityOptions,
            final ScoringOptions scoringOptions) {
        this(
                prefixExpansionOptions,
                queryStringOptions,
                phraseProximityOptions,
                scoringOptions,
                SkipUsagePolicy.ENABLED_AUTO,
                SearchWindow.first(SearchWindow.DEFAULT_MAX_HITS));
    }

    /**
     * Creates validated immutable search options with the default first ranked result window.
     *
     * <p>This constructor is retained for source compatibility with Epsilon callers that supplied
     * skip traversal policy before ranked window selection was added.</p>
     *
     * @param prefixExpansionOptions prefix expansion policy; must not be {@code null}
     * @param queryStringOptions query-string parse and binding policy; must not be {@code null}
     * @param phraseProximityOptions phrase/proximity parser and execution limit policy; must not be
     *        {@code null}
     * @param scoringOptions scoring model and parameter policy; must not be {@code null}
     * @param skipUsagePolicy optional posting skip-directory traversal policy; must not be
     *        {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    public SearchOptions(
            final PrefixExpansionOptions prefixExpansionOptions,
            final QueryStringSearchOptions queryStringOptions,
            final PhraseProximityOptions phraseProximityOptions,
            final ScoringOptions scoringOptions,
            final SkipUsagePolicy skipUsagePolicy) {
        this(
                prefixExpansionOptions,
                queryStringOptions,
                phraseProximityOptions,
                scoringOptions,
                skipUsagePolicy,
                SearchWindow.first(SearchWindow.DEFAULT_MAX_HITS));
    }

    /**
     * Creates validated immutable search options.
     *
     * @param prefixExpansionOptions prefix expansion policy; must not be {@code null}
     * @param queryStringOptions query-string parse and binding policy; must not be {@code null}
     * @param phraseProximityOptions phrase/proximity parser and execution limit policy; must not be
     *        {@code null}
     * @param scoringOptions scoring model and parameter policy; must not be {@code null}
     * @param skipUsagePolicy optional posting skip-directory traversal policy; must not be
     *        {@code null}
     * @param window one-based ranked result window; must not be {@code null}
     * @throws NullPointerException if any component is {@code null}
     */
    public SearchOptions {
        prefixExpansionOptions = Objects.requireNonNull(prefixExpansionOptions, "prefixExpansionOptions");
        queryStringOptions = Objects.requireNonNull(queryStringOptions, "queryStringOptions");
        phraseProximityOptions = Objects.requireNonNull(phraseProximityOptions, "phraseProximityOptions");
        scoringOptions = Objects.requireNonNull(scoringOptions, "scoringOptions");
        skipUsagePolicy = Objects.requireNonNull(skipUsagePolicy, "skipUsagePolicy");
        window = Objects.requireNonNull(window, "window");
    }

    /**
     * Returns default fail-closed search options.
     *
     * <p>The default policy requests complete prefix expansion, fails closed when required prefix
     * capability or required local lexicon evidence is unavailable, emits aggregate diagnostics, and
     * hides accepted expanded terms. The returned value has no mutable state and may be freely
     * shared. Phrase/proximity options use conservative G8 defaults that bound parser,
     * normalization, positional verification, diagnostics, and reusable position-window sizes.
     * Scoring options select the Gamma G9 default BM25 contract with {@code k1 = 1.2} and
     * {@code b = 0.75}.</p>
     *
     * @return immutable default search options
     */
    public static SearchOptions defaults() {
        return new SearchOptions(
                PrefixExpansionOptions.defaults(),
                QueryStringSearchOptions.defaults(),
                PhraseProximityOptions.defaults(),
                ScoringOptions.defaults(),
                SkipUsagePolicy.ENABLED_AUTO,
                SearchWindow.first(SearchWindow.DEFAULT_MAX_HITS));
    }

    /**
     * Returns a copy with the supplied prefix expansion options.
     *
     * <p>The receiver is not modified. The returned object shares no mutable state with the
     * receiver or the supplied options.</p>
     *
     * @param options prefix expansion options; must not be {@code null}
     * @return immutable search options
     * @throws NullPointerException if {@code options} is {@code null}
     */
    public SearchOptions withPrefixExpansionOptions(final PrefixExpansionOptions options) {
        return new SearchOptions(
                options,
                this.queryStringOptions,
                this.phraseProximityOptions,
                this.scoringOptions,
                this.skipUsagePolicy,
                this.window);
    }

    /**
     * Returns a copy with the supplied query-string search options.
     *
     * <p>The receiver is not modified. The returned object shares no mutable state with the
     * receiver or the supplied options.</p>
     *
     * @param options query-string search options; must not be {@code null}
     * @return immutable search options
     * @throws NullPointerException if {@code options} is {@code null}
     */
    public SearchOptions withQueryStringOptions(final QueryStringSearchOptions options) {
        return new SearchOptions(
                this.prefixExpansionOptions,
                options,
                this.phraseProximityOptions,
                this.scoringOptions,
                this.skipUsagePolicy,
                this.window);
    }

    /**
     * Returns a copy with the supplied phrase/proximity options.
     *
     * <p>The receiver is not modified. The returned object shares no mutable state with the
     * receiver or the supplied options. Supplying phrase/proximity options changes query-string
     * parsing limits, binding limits, diagnostic caps, and positional execution limits; phrase and
     * proximity clauses still require an execution context with compatible analyzers, positional
     * field capability, and positional evidence.</p>
     *
     * @param options phrase/proximity options; must not be {@code null}
     * @return immutable search options
     * @throws NullPointerException if {@code options} is {@code null}
     */
    public SearchOptions withPhraseProximityOptions(final PhraseProximityOptions options) {
        return new SearchOptions(
                this.prefixExpansionOptions,
                this.queryStringOptions,
                options,
                this.scoringOptions,
                this.skipUsagePolicy,
                this.window);
    }

    /**
     * Returns a copy with the supplied scoring options.
     *
     * <p>The receiver is not modified. The returned object shares no mutable state with the
     * receiver or the supplied options. Supplying scoring options selects the requested G9 scoring
     * contract and parameters for execution paths that have implemented final Gamma scoring; it
     * does not allocate scorer instances or resolve query statistics.</p>
     *
     * @param options scoring options; must not be {@code null}
     * @return immutable search options
     * @throws NullPointerException if {@code options} is {@code null}
     */
    public SearchOptions withScoringOptions(final ScoringOptions options) {
        return new SearchOptions(
                this.prefixExpansionOptions,
                this.queryStringOptions,
                this.phraseProximityOptions,
                options,
                this.skipUsagePolicy,
                this.window);
    }

    /**
     * Returns a copy with the supplied skip usage policy.
     *
     * <p>The receiver is not modified. Supplying {@link SkipUsagePolicy#DISABLED} forces storage
     * implementations to use ordinary posting traversal for this query even when trusted skip
     * metadata exists. Results must remain identical to {@link SkipUsagePolicy#ENABLED_AUTO}.</p>
     *
     * @param policy skip usage policy; must not be {@code null}
     * @return immutable search options
     * @throws NullPointerException if {@code policy} is {@code null}
     */
    public SearchOptions withSkipUsagePolicy(final SkipUsagePolicy policy) {
        return new SearchOptions(
                this.prefixExpansionOptions,
                this.queryStringOptions,
                this.phraseProximityOptions,
                this.scoringOptions,
                policy,
                this.window);
    }

    /**
     * Returns a copy with the supplied ranked result window.
     *
     * <p>The receiver is not modified. Supplying a later window changes only which kernel-ranked
     * hits are returned to the caller; it must not change matching, scoring, live-document
     * filtering, diagnostics, or product policy.</p>
     *
     * @param searchWindow one-based ranked result window; must not be {@code null}
     * @return immutable search options
     * @throws NullPointerException if {@code searchWindow} is {@code null}
     */
    public SearchOptions withWindow(final SearchWindow searchWindow) {
        return new SearchOptions(
                this.prefixExpansionOptions,
                this.queryStringOptions,
                this.phraseProximityOptions,
                this.scoringOptions,
                this.skipUsagePolicy,
                searchWindow);
    }
}

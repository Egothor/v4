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

/**
 * Immutable search request evaluated against one active manifest snapshot.
 *
 * <p>A search implementation evaluates the {@link #query()} against the manifest generation pinned
 * for the request or for the enclosing reader snapshot. Posting execution must enforce barrel
 * {@code liveDocs} visibility for every query family, including exact, prefix-expanded, and
 * trailing-wildcard-derived posting paths. A successful result therefore must not return documents
 * that were deleted before the evaluated snapshot was observed.</p>
 *
 * <p>The {@link #options()} value owns the one-based ranked result window returned to the caller.
 * The legacy {@link #topK()} and convenience {@link #window()} accessors remain source-compatible
 * with earlier top-N callers and are derived from {@link SearchOptions#window()}. Implementations
 * that need to compute a later window use {@link #rankingHitLimit()} as the bounded internal
 * retention limit, then return only hits whose ranks fall inside {@link #window()}. The request
 * object itself owns no I/O resources, starts no background work, and is safe to share between
 * threads.</p>
 *
 * <p>The two-argument constructor uses {@link SearchOptions#defaults()}, which preserves fail-closed
 * prefix and supported trailing-wildcard behavior, enables aggregate diagnostics, and hides accepted
 * expanded terms. Default prefix scoring uses
 * {@link PrefixScoringMode#MERGE_EXPANDED_TERM_FREQUENCIES}; exact query scoring and result order
 * are unaffected by prefix options.</p>
 *
 * @param query root query expression; must not be {@code null}
 * @param topK maximum number of hits to return; must be positive and must not exceed
 *        {@link SearchWindow#MAX_MAX_HITS}
 * @param options immutable query execution options; must not be {@code null}
 * @see SearchOptions#defaults()
 */
public record SearchRequest(Query query, int topK, SearchOptions options) {

    /**
     * Creates a validated immutable search request with default execution options.
     *
     * <p>This constructor is equivalent to
     * {@code new SearchRequest(query, topK, SearchOptions.defaults())}.</p>
     *
     * @param query root query expression; must not be {@code null}
     * @param topK maximum number of first-window hits to return; must be positive and must not
     *        exceed {@link SearchWindow#MAX_MAX_HITS}
     * @throws NullPointerException if {@code query} is {@code null}
     * @throws IllegalArgumentException if {@code topK} is zero, negative, or greater than
     *         {@link SearchWindow#MAX_MAX_HITS}
     */
    public SearchRequest(final Query query, final int topK) {
        this(query, topK, SearchOptions.defaults());
    }

    /**
     * Creates a validated immutable search request for the supplied ranked result window and
     * default execution options.
     *
     * @param query root query expression; must not be {@code null}
     * @param window one-based ranked result window; must not be {@code null}
     * @throws NullPointerException if {@code query} or {@code window} is {@code null}
     */
    public SearchRequest(final Query query, final SearchWindow window) {
        this(query, window, SearchOptions.defaults());
    }

    /**
     * Creates a validated immutable search request for the supplied ranked result window.
     *
     * <p>The retained public hit count exposed through {@link #topK()} is the window's
     * {@link SearchWindow#maxHits()}. The implementation retention bound for later windows is
     * exposed through {@link #rankingHitLimit()}.</p>
     *
     * @param query root query expression; must not be {@code null}
     * @param window one-based ranked result window; must not be {@code null}
     * @param options immutable query execution options; must not be {@code null}
     * @throws NullPointerException if {@code query}, {@code window}, or {@code options} is
     *         {@code null}
     */
    public SearchRequest(final Query query, final SearchWindow window, final SearchOptions options) {
        this(query, requireOptions(options).withWindow(requireWindow(window)));
    }

    /**
     * Creates a validated immutable search request from options that already contain a ranked
     * result window.
     *
     * @param query root query expression; must not be {@code null}
     * @param options immutable query execution options with the desired window; must not be
     *        {@code null}
     * @throws NullPointerException if {@code query} or {@code options} is {@code null}
     */
    public SearchRequest(final Query query, final SearchOptions options) {
        this(query, requireOptions(options).window().maxHits(), options);
    }

    /**
     * Creates a validated immutable search request.
     *
     * <p>The canonical record constructor is retained for framework and advanced callers that
     * instantiate records by component. Legacy top-N callers may continue to pass a {@code topK}
     * value that differs from the window currently stored in {@code options}; in that case the
     * constructor normalizes {@code options} to {@link SearchWindow#first(int)} for the supplied
     * {@code topK}. Callers that need a later window should use
     * {@link #SearchRequest(Query, SearchWindow, SearchOptions)} or pass options whose window
     * already has {@code maxHits == topK}.</p>
     *
     * @param query root query expression; must not be {@code null}
     * @param topK legacy first-window hit count; must be positive and must not exceed
     *        {@link SearchWindow#MAX_MAX_HITS}. If {@code topK} differs from
     *        {@code options.window().maxHits()}, it is normalized to
     *        {@link SearchWindow#first(int)} so legacy top-N construction maps to ranks
     *        {@code 1} through {@code topK}.
     * @param options immutable query execution options; must not be {@code null}
     * @throws NullPointerException if {@code query} or {@code options} is {@code null}
     * @throws IllegalArgumentException if {@code topK} is zero, negative, or greater than
     *         {@link SearchWindow#MAX_MAX_HITS}
     */
    public SearchRequest {
        query = Objects.requireNonNull(query, "query");
        options = Objects.requireNonNull(options, "options");
        if (topK <= 0) {
            throw new IllegalArgumentException("topK must be positive: " + topK);
        }
        if (topK != options.window().maxHits()) {
            options = options.withWindow(SearchWindow.first(topK));
        }
    }

    /**
     * Returns the one-based ranked result window carried by {@link #options()}.
     *
     * @return one-based ranked result window
     */
    public SearchWindow window() {
        return this.options.window();
    }

    /**
     * Returns the one-based inclusive first rank requested by {@link #window()}.
     *
     * @return one-based inclusive first rank
     */
    public int firstRankInclusive() {
        return this.options.window().firstRankInclusive();
    }

    /**
     * Returns the maximum number of hits requested for this result window.
     *
     * @return maximum public hits to return
     */
    public int maxHits() {
        return this.options.window().maxHits();
    }

    /**
     * Returns the bounded internal ranked-hit retention limit required to produce
     * {@link #window()}.
     *
     * @return inclusive ranked-hit retention limit
     */
    public int rankingHitLimit() {
        return this.options.window().rankingHitLimit();
    }

    private static SearchWindow requireWindow(final SearchWindow window) {
        return Objects.requireNonNull(window, "window");
    }

    private static SearchOptions requireOptions(final SearchOptions options) {
        return Objects.requireNonNull(options, "options");
    }
}

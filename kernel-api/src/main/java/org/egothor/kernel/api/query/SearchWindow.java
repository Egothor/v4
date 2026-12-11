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
 * Immutable one-based ranked result window requested by a search caller.
 *
 * <p>A search window identifies the first rank to return and the maximum number of hits to
 * include in the returned list. Ranks are one-based and inclusive: {@code firstRankInclusive = 1}
 * and {@code maxHits = 10} requests ranks {@code 1} through {@code 10}; {@code firstRankInclusive
 * = 11} and {@code maxHits = 10} requests ranks {@code 11} through {@code 20}. The window is a
 * kernel ranking contract only. It does not model user interface pages, product profiles,
 * authorization, auditing, result redaction, source-document materialization, or cache policy.</p>
 *
 * <p>Instances are immutable, thread-safe, and resource-free. Construction performs only numeric
 * validation and overflow-safe end-rank computation. Implementations may need to retain internal
 * ranking evidence up to {@link #rankingHitLimit()} in order to return a later window, but public
 * result materialization should allocate returned {@link SearchHit} objects only for ranks inside
 * the requested window.</p>
 *
 * @param firstRankInclusive one-based inclusive first rank to return
 * @param maxHits maximum number of ranked hits to return
 */
public record SearchWindow(int firstRankInclusive, int maxHits) {

    /**
     * Minimum accepted one-based rank.
     */
    public static final int MIN_FIRST_RANK_INCLUSIVE = 1;
    /**
     * Maximum accepted one-based first rank.
     */
    public static final int MAX_FIRST_RANK_INCLUSIVE = 1_000_000;
    /**
     * Minimum accepted returned hit count.
     */
    public static final int MIN_MAX_HITS = 1;
    /**
     * Maximum accepted returned hit count.
     */
    public static final int MAX_MAX_HITS = 100_000;
    /**
     * Maximum inclusive rank that an implementation is required to retain for one request.
     */
    public static final int MAX_END_RANK_INCLUSIVE = 1_000_000;
    /**
     * Default first-window size used by search options that are not yet attached to a legacy
     * top-N adapter.
     */
    public static final int DEFAULT_MAX_HITS = 10;

    /**
     * Creates a validated immutable search window.
     *
     * @param firstRankInclusive one-based inclusive first rank to return
     * @param maxHits maximum number of ranked hits to return
     * @throws IllegalArgumentException if either argument is outside its documented bounds or if
     *         the inclusive end rank would exceed {@link #MAX_END_RANK_INCLUSIVE}
     */
    public SearchWindow {
        if (firstRankInclusive < MIN_FIRST_RANK_INCLUSIVE
                || firstRankInclusive > MAX_FIRST_RANK_INCLUSIVE) {
            throw new IllegalArgumentException(
                    "firstRankInclusive must be between "
                            + MIN_FIRST_RANK_INCLUSIVE
                            + " and "
                            + MAX_FIRST_RANK_INCLUSIVE
                            + ": "
                            + firstRankInclusive);
        }
        if (maxHits < MIN_MAX_HITS || maxHits > MAX_MAX_HITS) {
            throw new IllegalArgumentException(
                    "maxHits must be between " + MIN_MAX_HITS + " and " + MAX_MAX_HITS + ": " + maxHits);
        }
        final long endRank = (long) firstRankInclusive + (long) maxHits - 1L;
        if (endRank > MAX_END_RANK_INCLUSIVE) {
            throw new IllegalArgumentException(
                    "Search window end rank must not exceed " + MAX_END_RANK_INCLUSIVE + ": " + endRank);
        }
    }

    /**
     * Returns a first-window request for the supplied number of hits.
     *
     * @param maxHits maximum number of ranked hits to return
     * @return search window for ranks {@code 1} through {@code maxHits}
     * @throws IllegalArgumentException if {@code maxHits} is outside the accepted range
     */
    public static SearchWindow first(final int maxHits) {
        return new SearchWindow(MIN_FIRST_RANK_INCLUSIVE, maxHits);
    }

    /**
     * Returns a search window for the supplied one-based rank and maximum hit count.
     *
     * @param firstRankInclusive one-based inclusive first rank to return
     * @param maxHits maximum number of ranked hits to return
     * @return validated search window
     * @throws IllegalArgumentException if the supplied values do not form a valid window
     */
    public static SearchWindow of(final int firstRankInclusive, final int maxHits) {
        return new SearchWindow(firstRankInclusive, maxHits);
    }

    /**
     * Returns the inclusive one-based final rank that can be returned by this window.
     *
     * @return inclusive one-based end rank
     */
    public int endRankInclusive() {
        return this.firstRankInclusive + this.maxHits - 1;
    }

    /**
     * Returns the number of ranked hits an implementation must retain internally to produce this
     * window.
     *
     * <p>For a first window this value is equal to {@link #maxHits()}. For later windows it is the
     * inclusive end rank, because ranks before {@link #firstRankInclusive()} still affect global
     * ordering but are not returned.</p>
     *
     * @return internal ranked-hit retention limit
     */
    public int rankingHitLimit() {
        return endRankInclusive();
    }

    /**
     * Returns the zero-based inclusive index of the first retained hit to expose from an internal
     * sorted ranking buffer.
     *
     * @return zero-based start index for public materialization
     */
    public int zeroBasedStartIndex() {
        return this.firstRankInclusive - 1;
    }
}

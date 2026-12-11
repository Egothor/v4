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
 * Immutable ranked-window search result returned by tanker-level fan-out and merge.
 *
 * <p>The hit list is defensively copied and must contain only hits visible through the evaluated
 * snapshot's {@code liveDocs}. Implementations must order hits according to their documented
 * ranking and tie-break policy, normally descending score with deterministic tie handling. When a
 * request uses a later {@link SearchWindow}, the first element of {@link #hits()} is the first
 * requested rank, not necessarily rank {@code 1}. The record does not own posting cursors, reader
 * snapshots, file handles, memory mappings, or other execution resources.</p>
 *
 * <p>The {@link #totalHits()} value is a non-negative value whose precision is described by
 * {@link #totalHitRelation()}. When the relation is {@link TotalHitRelation#UNKNOWN}, the value is
 * a lower bound that is at least {@code hits().size()}. This contract lets implementations avoid
 * full hit counting when doing so would add latency or allocation unrelated to the retained
 * result window.</p>
 *
 * <p>Diagnostics are query-scoped and immutable. Prefix diagnostics may report incomplete recall
 * when the caller explicitly allowed degraded execution and one or more query-time local lexicon
 * sources were omitted. Diagnostics and accepted-term disclosure are observational: enabling them
 * must not change scores, retained hits, or result ordering.</p>
 *
 * @param hits descending-score hit list retained for the requested window; elements must not be
 *        {@code null}
 * @param totalHits non-negative reported total-hit value; must be at least the retained hit count
 * @param totalHitRelation relationship between {@code totalHits} and the actual number of matching
 *        live documents; must not be {@code null}
 * @param diagnostics immutable query diagnostics; must not be {@code null}
 */
public record SearchResult(
        List<SearchHit> hits,
        long totalHits,
        TotalHitRelation totalHitRelation,
        SearchDiagnostics diagnostics) {

    /**
     * Creates a validated immutable search result with empty diagnostics.
     *
     * @param hits descending-score hit list retained for the requested window; elements must not be
     *        {@code null}
     * @param totalHits non-negative reported total-hit value; must be at least the retained hit
     *        count and is reported with {@link TotalHitRelation#UNKNOWN}
     * @throws NullPointerException if {@code hits} or any hit element is {@code null}
     * @throws IllegalArgumentException if {@code totalHits} is negative or smaller than
     *         {@code hits.size()}
     */
    public SearchResult(final List<SearchHit> hits, final long totalHits) {
        this(hits, totalHits, TotalHitRelation.UNKNOWN, SearchDiagnostics.empty());
    }

    /**
     * Creates a validated immutable search result with empty diagnostics.
     *
     * @param hits descending-score hit list retained for the requested window; elements must not be
     *        {@code null}
     * @param totalHits non-negative reported total-hit value; must be at least the retained hit
     *        count
     * @param totalHitRelation relationship between {@code totalHits} and the actual number of
     *        matching live documents; must not be {@code null}
     * @throws NullPointerException if {@code hits}, any hit element, or {@code totalHitRelation} is
     *         {@code null}
     * @throws IllegalArgumentException if {@code totalHits} is negative or smaller than
     *         {@code hits.size()}
     */
    public SearchResult(
            final List<SearchHit> hits,
            final long totalHits,
            final TotalHitRelation totalHitRelation) {
        this(hits, totalHits, totalHitRelation, SearchDiagnostics.empty());
    }

    /**
     * Creates a validated immutable search result with unknown total-hit precision.
     *
     * <p>This constructor is retained for source compatibility with callers that predate explicit
     * total-hit relation metadata. The relation is {@link TotalHitRelation#UNKNOWN}; callers must
     * not infer exactness from this overload.</p>
     *
     * @param hits descending-score hit list retained for the requested window; elements must not be
     *        {@code null}
     * @param totalHits non-negative reported total-hit value; must be at least the retained hit
     *        count and is reported with {@link TotalHitRelation#UNKNOWN}
     * @param diagnostics immutable query diagnostics; must not be {@code null}
     * @throws NullPointerException if {@code hits}, any hit element, or {@code diagnostics} is
     *         {@code null}
     * @throws IllegalArgumentException if {@code totalHits} is negative or smaller than
     *         {@code hits.size()}
     */
    public SearchResult(
            final List<SearchHit> hits,
            final long totalHits,
            final SearchDiagnostics diagnostics) {
        this(hits, totalHits, TotalHitRelation.UNKNOWN, diagnostics);
    }

    /**
     * Creates a validated immutable search result.
     *
     * <p>The hit list is copied with {@code List.copyOf}. Later caller mutation of the input
     * list cannot change this result. The copied list is safe for concurrent readers.</p>
     *
     * @param hits descending-score hit list retained for the requested window; elements must not be
     *        {@code null}
     * @param totalHits non-negative reported total-hit value; must be at least the retained hit
     *        count
     * @param totalHitRelation relationship between {@code totalHits} and the actual number of
     *        matching live documents; must not be {@code null}
     * @param diagnostics immutable query diagnostics; must not be {@code null}
     * @throws NullPointerException if {@code hits}, any hit element, {@code totalHitRelation}, or
     *         {@code diagnostics} is {@code null}
     * @throws IllegalArgumentException if {@code totalHits} is negative or smaller than
     *         {@code hits.size()}
     */
    public SearchResult {
        Objects.requireNonNull(hits, "hits");
        for (int index = 0; index < hits.size(); index++) {
            Objects.requireNonNull(hits.get(index), "hits[" + index + "]");
        }
        if (totalHits < 0L) {
            throw new IllegalArgumentException("totalHits must be non-negative: " + totalHits);
        }
        if (totalHits < hits.size()) {
            throw new IllegalArgumentException("totalHits must be greater than or equal to retained hit count.");
        }
        hits = List.copyOf(hits);
        totalHitRelation = Objects.requireNonNull(totalHitRelation, "totalHitRelation");
        diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }
}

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.egothor.kernel.api.term.FieldTermKey;
import org.junit.jupiter.api.Test;

final class SearchWindowTest {

    @Test
    void oneBasedWindowSemanticsAreExplicit() {
        final SearchWindow first = SearchWindow.of(1, 10);
        final SearchWindow second = SearchWindow.of(11, 10);

        assertEquals(1, first.firstRankInclusive());
        assertEquals(10, first.endRankInclusive());
        assertEquals(10, first.rankingHitLimit());
        assertEquals(0, first.zeroBasedStartIndex());
        assertEquals(11, second.firstRankInclusive());
        assertEquals(20, second.endRankInclusive());
        assertEquals(20, second.rankingHitLimit());
        assertEquals(10, second.zeroBasedStartIndex());
    }

    @Test
    void invalidWindowsFailClosed() {
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.of(0, 10));
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.of(-1, 10));
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.of(1, 0));
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.of(1, -1));
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.of(1, SearchWindow.MAX_MAX_HITS + 1));
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.of(
                SearchWindow.MAX_END_RANK_INCLUSIVE,
                2));
    }

    @Test
    void boundaryWindowsAndLegacyTopKCapAreExplicit() {
        final SearchWindow largestFirstWindow = SearchWindow.first(SearchWindow.MAX_MAX_HITS);
        final SearchWindow deepWindow = SearchWindow.of(900_001, 10);

        assertEquals(SearchWindow.MAX_MAX_HITS, largestFirstWindow.maxHits());
        assertEquals(900_010, deepWindow.rankingHitLimit());
        assertEquals(SearchWindow.MAX_MAX_HITS, new SearchRequest(
                query(),
                SearchWindow.MAX_MAX_HITS).topK());
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.first(SearchWindow.MAX_MAX_HITS + 1));
        assertThrows(IllegalArgumentException.class, () -> new SearchRequest(
                query(),
                SearchWindow.MAX_MAX_HITS + 1));
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.of(900_001, 100_001));
        assertThrows(IllegalArgumentException.class, () -> SearchWindow.of(
                SearchWindow.MAX_END_RANK_INCLUSIVE - 5,
                10));
    }

    @Test
    void searchRequestPreservesLegacyLimitAsFirstWindow() {
        final SearchRequest request = new SearchRequest(query(), 10);

        assertEquals(10, request.topK());
        assertEquals(10, request.maxHits());
        assertEquals(1, request.firstRankInclusive());
        assertEquals(10, request.rankingHitLimit());
        assertEquals(SearchWindow.first(10), request.window());
    }

    @Test
    void searchRequestAcceptsExplicitWindowAndNormalizesLegacyTopK() {
        final SearchWindow window = SearchWindow.of(11, 10);
        final SearchRequest request = new SearchRequest(query(), window);
        final SearchRequest canonical = new SearchRequest(
                query(),
                10,
                SearchOptions.defaults().withWindow(window));
        final SearchRequest legacy = new SearchRequest(
                query(),
                20,
                SearchOptions.defaults().withWindow(window));

        assertEquals(10, request.topK());
        assertEquals(10, request.maxHits());
        assertEquals(11, request.firstRankInclusive());
        assertEquals(20, request.rankingHitLimit());
        assertEquals(window, request.window());
        assertEquals(window, canonical.window());
        assertEquals(SearchWindow.first(20), legacy.window());
    }

    private static ExactTermQuery query() {
        return new ExactTermQuery(FieldTermKey.of(1, new org.egothor.kernel.api.term.TermHash(1L, 2L)));
    }
}

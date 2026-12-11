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

package org.egothor.server.internal.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.egothor.server.internal.search.ServerSearchLimits;
import org.junit.jupiter.api.Test;

final class HttpSearchRequestTest {

    @Test
    void defaultsOffsetAndLimitForSearchPages() {
        final HttpSearchRequest request = HttpSearchRequest.parse(
                Map.of("query", "alpha"),
                HttpTransportLimits.defaults(),
                ServerSearchLimits.defaults());

        assertEquals(0, request.offset());
        assertEquals(10, request.limit());
        assertEquals(1, request.firstRankInclusive());
        assertEquals(ServerSearchLimits.defaults().maxWindowEndRankInclusive(), request.resultWindowLimit());
    }

    @Test
    void acceptsBoundedOffsetWindow() {
        final HttpSearchRequest request = HttpSearchRequest.parse(
                Map.of("query", "alpha", "offset", Long.valueOf(90L), "limit", Long.valueOf(10L)),
                HttpTransportLimits.defaults(),
                ServerSearchLimits.defaults());

        assertEquals(90, request.offset());
        assertEquals(10, request.limit());
        assertEquals(91, request.firstRankInclusive());
    }

    @Test
    void acceptsLegacyMaxHitsAlias() {
        final HttpSearchRequest request = HttpSearchRequest.parse(
                Map.of("query", "alpha", "maxHits", Long.valueOf(10L)),
                HttpTransportLimits.defaults(),
                ServerSearchLimits.defaults());

        assertEquals(0, request.offset());
        assertEquals(10, request.limit());
        assertEquals(1, request.firstRankInclusive());
    }

    @Test
    void acceptsMatchingLimitAndLegacyMaxHits() {
        final HttpSearchRequest request = HttpSearchRequest.parse(
                Map.of("query", "alpha", "limit", Long.valueOf(7L), "maxHits", Long.valueOf(7L)),
                HttpTransportLimits.defaults(),
                ServerSearchLimits.defaults());

        assertEquals(7, request.limit());
    }

    @Test
    void acceptsOptionalDocumentServerMaterializationEvidence() {
        final HttpSearchRequest request = HttpSearchRequest.parse(
                Map.of(
                        "query",
                        "alpha",
                        "documentServerToken",
                        "bounded-document-server-token",
                        "documentServerFileEntryId",
                        "fle-main"),
                HttpTransportLimits.defaults(),
                ServerSearchLimits.defaults());

        assertEquals("bounded-document-server-token", request.documentServerToken());
        assertEquals("fle-main", request.documentServerFileEntryId());
    }

    @Test
    void rejectsInvalidResultWindows() {
        assertThrows(
                HttpSearchRequest.SearchWindowValidationException.class,
                () -> HttpSearchRequest.parse(
                        Map.of("query", "alpha", "offset", Long.valueOf(-1L), "limit", Long.valueOf(10L)),
                        HttpTransportLimits.defaults(),
                        ServerSearchLimits.defaults()));
        assertThrows(
                HttpSearchRequest.SearchWindowValidationException.class,
                () -> HttpSearchRequest.parse(
                        Map.of("query", "alpha", "offset", Long.valueOf(0L), "limit", Long.valueOf(0L)),
                        HttpTransportLimits.defaults(),
                        ServerSearchLimits.defaults()));
        assertThrows(
                HttpSearchRequest.SearchWindowValidationException.class,
                () -> HttpSearchRequest.parse(
                        Map.of("query", "alpha", "offset", Long.valueOf(0L), "limit", Long.valueOf(101L)),
                        HttpTransportLimits.defaults(),
                        ServerSearchLimits.defaults()));
        assertThrows(
                HttpSearchRequest.SearchWindowValidationException.class,
                () -> HttpSearchRequest.parse(
                        Map.of("query", "alpha", "offset", Long.valueOf(4_995L), "limit", Long.valueOf(10L)),
                        HttpTransportLimits.defaults(),
                        ServerSearchLimits.defaults()));
        assertThrows(
                HttpSearchRequest.SearchWindowValidationException.class,
                () -> HttpSearchRequest.parse(
                        Map.of("query", "alpha", "offset", Long.MAX_VALUE, "limit", Long.valueOf(10L)),
                        HttpTransportLimits.defaults(),
                        ServerSearchLimits.defaults()));
        assertThrows(
                HttpSearchRequest.SearchWindowValidationException.class,
                () -> HttpSearchRequest.parse(
                        Map.of("query", "alpha", "limit", Long.valueOf(10L), "maxHits", Long.valueOf(9L)),
                        HttpTransportLimits.defaults(),
                        ServerSearchLimits.defaults()));
    }
}

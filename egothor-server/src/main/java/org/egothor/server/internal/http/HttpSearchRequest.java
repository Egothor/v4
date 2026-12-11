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

import java.util.Map;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService;
import org.egothor.server.internal.search.ServerSearchLimits;

record HttpSearchRequest(
        String query,
        String defaultField,
        int offset,
        int limit,
        int firstRankInclusive,
        int resultWindowLimit,
        String documentServerToken,
        String documentServerDomain,
        String documentServerFileEntryId) {

    private static final int DEFAULT_LIMIT = 10;

    HttpSearchRequest {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Search query is required.");
        }
        if (defaultField == null) {
            defaultField = "";
        }
        if (offset < 0) {
            throw new IllegalArgumentException("Search offset must be non-negative.");
        }
        if (limit < 1) {
            throw new IllegalArgumentException("Search limit must be positive.");
        }
        if (firstRankInclusive != offset + 1) {
            throw new IllegalArgumentException("Search first rank does not match offset.");
        }
        if (resultWindowLimit < 1) {
            throw new IllegalArgumentException("Search result-window limit must be positive.");
        }
        documentServerDomain = documentServerDomain == null
                ? DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN
                : documentServerDomain;
        if (documentServerDomain.isBlank()) {
            throw new IllegalArgumentException("Document-server domain selector must not be blank.");
        }
    }

    static HttpSearchRequest parse(
            final Map<String, Object> object,
            final HttpTransportLimits httpLimits,
            final ServerSearchLimits searchLimits) {
        final String query = HttpTransportJson.requireString(object, "query", httpLimits.maxQueryBytes());
        final String defaultField = HttpTransportJson.optionalString(object, "defaultField", 96);
        final long offset = HttpTransportJson.optionalLong(object, "offset", 0L);
        final long limit = HttpTransportJson.optionalLong(object, "limit", DEFAULT_LIMIT);
        final String documentServerToken = HttpTransportJson.optionalString(object, "documentServerToken", 32_768);
        final String documentServerDomain = HttpTransportJson.optionalString(object, "documentServerDomain", 128);
        final String documentServerFileEntryId = HttpTransportJson.optionalString(
                object,
                "documentServerFileEntryId",
                96);
        final long legacyMaxHits = HttpTransportJson.optionalLong(object, "maxHits", limit);
        if (object.containsKey("limit") && object.containsKey("maxHits") && legacyMaxHits != limit) {
            throw new SearchWindowValidationException();
        }
        return validate(
                query,
                defaultField,
                offset,
                legacyMaxHits,
                httpLimits,
                searchLimits,
                documentServerToken,
                documentServerDomain,
                documentServerFileEntryId);
    }

    private static HttpSearchRequest validate(
            final String query,
            final String defaultField,
            final long offset,
            final long limit,
            final HttpTransportLimits httpLimits,
            final ServerSearchLimits searchLimits,
            final String documentServerToken,
            final String documentServerDomain,
            final String documentServerFileEntryId) {
        final int maximumLimit = Math.min(
                Math.min(httpLimits.maxSearchHits(), searchLimits.maxHits()),
                searchLimits.maxReturnedHits());
        final int resultWindowLimit = searchLimits.maxWindowEndRankInclusive();
        if (offset < 0L || limit <= 0L || limit > maximumLimit) {
            throw new SearchWindowValidationException();
        }
        if (offset > Integer.MAX_VALUE - 1L || limit > Integer.MAX_VALUE) {
            throw new SearchWindowValidationException();
        }
        if (offset > Long.MAX_VALUE - limit) {
            throw new SearchWindowValidationException();
        }
        final long exclusiveEnd = offset + limit;
        if (exclusiveEnd > resultWindowLimit) {
            throw new SearchWindowValidationException();
        }
        final int firstRankInclusive = Math.toIntExact(offset + 1L);
        if (firstRankInclusive > searchLimits.maxFirstRankInclusive()) {
            throw new SearchWindowValidationException();
        }
        return new HttpSearchRequest(
                query,
                defaultField,
                Math.toIntExact(offset),
                Math.toIntExact(limit),
                firstRankInclusive,
                resultWindowLimit,
                documentServerToken,
                documentServerDomain,
                documentServerFileEntryId);
    }

    static final class SearchWindowValidationException extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }
}

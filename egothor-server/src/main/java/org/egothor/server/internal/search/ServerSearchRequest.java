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

package org.egothor.server.internal.search;

import java.util.Objects;
import org.egothor.kernel.api.query.Query;

/**
 * Immutable internal T12 search request.
 *
 * <p>The request carries either a public kernel query string or a public kernel {@link Query} DTO.
 * T12 never parses query strings itself; query-string syntax and analyzer binding remain owned by
 * public kernel search APIs. Raw query text is accepted only for kernel execution and is redacted
 * from {@link #toString()}, audit payloads, failures, and diagnostics.</p>
 *
 * @param indexId target index id
 * @param requestId caller-supplied bounded request id
 * @param correlationId caller-supplied bounded correlation id
 * @param mode public kernel search mode
 * @param query public kernel query DTO for {@link ServerSearchMode#PUBLIC_QUERY}, or {@code null}
 * @param queryString query string for {@link ServerSearchMode#QUERY_STRING}, or {@code null}
 * @param defaultFieldName optional query-string default field name
 * @param firstRankInclusive one-based inclusive first rank
 * @param maxHits maximum hits to return
 * @param resultPolicy result shaping policy
 * @param explainRequested whether explainability was requested
 */
public record ServerSearchRequest(
        String indexId,
        String requestId,
        String correlationId,
        ServerSearchMode mode,
        Query query,
        String queryString,
        String defaultFieldName,
        int firstRankInclusive,
        int maxHits,
        ServerSearchResultPolicy resultPolicy,
        boolean explainRequested) {

    /**
     * Creates a validated internal search request.
     */
    public ServerSearchRequest {
        indexId = ServerSearchValidation.requireIndexId(indexId);
        requestId = ServerSearchValidation.requireText(requestId, "requestId", 128);
        correlationId = ServerSearchValidation.requireText(correlationId, "correlationId", 128);
        mode = Objects.requireNonNull(mode, "mode");
        defaultFieldName = ServerSearchValidation.optionalText(defaultFieldName, "defaultFieldName", 96);
        resultPolicy = resultPolicy == null ? ServerSearchResultPolicy.defaults() : resultPolicy;
        if (mode == ServerSearchMode.QUERY_STRING) {
            queryString = ServerSearchValidation.requireQueryString(queryString);
            if (query != null) {
                throw new IllegalArgumentException("query must be null for query-string search.");
            }
        } else {
            query = Objects.requireNonNull(query, "query");
            if (queryString != null) {
                throw new IllegalArgumentException("queryString must be null for public-query search.");
            }
        }
    }

    /**
     * Returns a query-string search request.
     *
     * @param indexId target index id
     * @param requestId request id
     * @param correlationId correlation id
     * @param queryString raw query string passed only to the public kernel API
     * @param defaultFieldName optional default field name
     * @param firstRankInclusive one-based inclusive first rank
     * @param maxHits maximum hits to return
     * @param resultPolicy result shaping policy
     * @return search request
     */
    public static ServerSearchRequest queryString(
            final String indexId,
            final String requestId,
            final String correlationId,
            final String queryString,
            final String defaultFieldName,
            final int firstRankInclusive,
            final int maxHits,
            final ServerSearchResultPolicy resultPolicy) {
        return new ServerSearchRequest(
                indexId,
                requestId,
                correlationId,
                ServerSearchMode.QUERY_STRING,
                null,
                queryString,
                defaultFieldName,
                firstRankInclusive,
                maxHits,
                resultPolicy,
                false);
    }

    /**
     * Returns a public-query search request.
     *
     * @param indexId target index id
     * @param requestId request id
     * @param correlationId correlation id
     * @param query public kernel query object
     * @param firstRankInclusive one-based inclusive first rank
     * @param maxHits maximum hits to return
     * @param resultPolicy result shaping policy
     * @return search request
     */
    public static ServerSearchRequest publicQuery(
            final String indexId,
            final String requestId,
            final String correlationId,
            final Query query,
            final int firstRankInclusive,
            final int maxHits,
            final ServerSearchResultPolicy resultPolicy) {
        return new ServerSearchRequest(
                indexId,
                requestId,
                correlationId,
                ServerSearchMode.PUBLIC_QUERY,
                query,
                null,
                "",
                firstRankInclusive,
                maxHits,
                resultPolicy,
                false);
    }

    @Override
    public String toString() {
        return "ServerSearchRequest[indexId=" + indexId
                + ", requestId=" + requestId
                + ", correlationId=" + correlationId
                + ", mode=" + mode
                + ", query=<redacted-query>"
                + ", firstRankInclusive=" + firstRankInclusive
                + ", maxHits=" + maxHits
                + ", explainRequested=" + explainRequested + ']';
    }
}

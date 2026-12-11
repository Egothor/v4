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

import java.util.List;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueResult;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.search.ServerSearchHit;
import org.egothor.server.internal.search.ServerSearchHitCount;
import org.egothor.server.internal.search.ServerSearchHitCountKind;
import org.egothor.server.internal.search.ServerSearchResponse;

final class HttpSearchResponseJson {

    private HttpSearchResponseJson() {
    }

    static String success(
            final HttpRequestIdentity identity,
            final String indexId,
            final HttpSearchRequest request,
            final ServerSearchResponse response,
            final DocumentServerBackendIndexFromSourceService documentServerIndexFromSourceService) {
        return success(
                identity,
                indexId,
                request,
                response,
                null,
                null,
                null,
                documentServerIndexFromSourceService);
    }

    static String success(
            final HttpRequestIdentity identity,
            final String indexId,
            final HttpSearchRequest request,
            final ServerSearchResponse response,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer tokenIssuer,
            final DocumentServerBackendIndexFromSourceService documentServerIndexFromSourceService) {
        final StringBuilder builder = new StringBuilder(256 + response.hits().size() * 256);
        builder.append("{\"requestId\":").append(HttpTransportJson.quote(identity.requestId()))
                .append(",\"correlationId\":").append(HttpTransportJson.quote(identity.correlationId()))
                .append(",\"indexId\":").append(HttpTransportJson.quote(indexId))
                .append(",\"offset\":").append(request.offset())
                .append(",\"limit\":").append(request.limit())
                .append(",\"returnedCount\":").append(response.hits().size())
                .append(",\"resultWindowLimit\":").append(request.resultWindowLimit());
        appendHitCount(builder, response.hitCount());
        builder.append(",\"hits\":[");
        final DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer effectiveTokenIssuer =
                perResponseTokenIssuer(request, tokenIssuer);
        for (int index = 0; index < response.hits().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendHit(
                    builder,
                    response.hits().get(index),
                    request.offset() + index + 1,
                    request,
                    identity,
                    session,
                    snapshot,
                    effectiveTokenIssuer,
                    documentServerIndexFromSourceService);
        }
        builder.append("]}");
        return builder.toString();
    }

    private static void appendHitCount(
            final StringBuilder builder,
            final ServerSearchHitCount hitCount) {
        if (hitCount == null || hitCount.kind() == ServerSearchHitCountKind.OMITTED) {
            builder.append(",\"totalCountDisclosure\":\"NOT_DISCLOSED\"");
            return;
        }
        builder.append(",\"totalCountDisclosure\":").append(HttpTransportJson.quote(hitCount.kind().name()))
                .append(",\"totalCount\":").append(hitCount.value());
    }

    private static void appendHit(
            final StringBuilder builder,
            final ServerSearchHit hit,
            final int rank,
            final HttpSearchRequest request,
            final HttpRequestIdentity identity,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer tokenIssuer,
            final DocumentServerBackendIndexFromSourceService documentServerIndexFromSourceService) {
        final org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime.MaterializationResult
                materialization = hit.documentKey() == null
                ? null
                : documentServerIndexFromSourceService.materialize(
                        hit.documentKey(),
                        request.documentServerFileEntryId(),
                        request.documentServerToken(),
                        request.documentServerDomain(),
                        session,
                        snapshot,
                        tokenIssuer,
                        identity.requestId(),
                        identity.correlationId());
        final HttpSearchDisplayProjection.DisplayMetadata display = displayMetadata(hit, materialization);
        builder.append("{\"rank\":").append(rank)
                .append(",\"fallbackText\":").append(HttpTransportJson.quote("Result " + rank));
        if (!hit.documentKeyMarker().isEmpty()) {
            builder.append(",\"documentKeyMarker\":\"DOCUMENT_KEY_PRESENT\"");
        }
        if (!hit.scorePlainDecimal().isEmpty()) {
            builder.append(",\"score\":").append(HttpTransportJson.quote(hit.scorePlainDecimal()));
        }
        builder.append(",\"displayMetadata\":").append(display.toJson())
                .append(",\"documentServerResultCard\":").append(resultCardJson(materialization))
                .append('}');
    }

    private static HttpSearchDisplayProjection.DisplayMetadata displayMetadata(
            final ServerSearchHit hit,
            final org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime.MaterializationResult
                    materialization) {
        final HttpSearchDisplayProjection.DisplayMetadata documentServerDisplay =
                documentServerDisplayMetadata(materialization);
        if (documentServerDisplay != null) {
            return documentServerDisplay;
        }
        return hit.metadata() == null
                ? HttpSearchDisplayProjection.DisplayMetadata.stateOnly(
                        HttpSearchDisplayProjection.DisplayMetadataState.NOT_RETURNED)
                : HttpSearchDisplayProjection.project(hit.metadata());
    }

    private static HttpSearchDisplayProjection.DisplayMetadata documentServerDisplayMetadata(
            final org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime.MaterializationResult result) {
        if (result == null) {
            return null;
        }
        if (result.metadata() == null) {
            return HttpSearchDisplayProjection.DisplayMetadata.stateOnly(
                    HttpSearchDisplayProjection.DisplayMetadataState.NOT_RETURNED);
        }
        final org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime.Metadata metadata = result.metadata();
        final org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime.ResultCardMetadata resultCard =
                metadata.resultCard();
        return new HttpSearchDisplayProjection.DisplayMetadata(
                HttpSearchDisplayProjection.DisplayMetadataState.AVAILABLE,
                "egothor.document-server-result-card.v1",
                availableValue(resultCard.url()),
                availableValue(resultCard.title()),
                availableValue(resultCard.description()),
                metadata.sourceKeyFingerprint(),
                availableValue(resultCard.storedAt()),
                availableValue(resultCard.contentType()),
                List.of());
    }

    private static String resultCardJson(
            final org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime.MaterializationResult result) {
        if (result == null) {
            return "{\"state\":\"NOT_REQUESTED\"}";
        }
        final StringBuilder builder = new StringBuilder(256);
        builder.append("{\"state\":").append(HttpTransportJson.quote(resultCardState(result)))
                .append(",\"status\":").append(HttpTransportJson.quote(result.status()))
                .append(",\"reason\":").append(HttpTransportJson.quote(result.reason()))
                .append(",\"authorityReason\":").append(HttpTransportJson.quote(result.authorityReason()))
                .append(",\"authorizationReason\":").append(HttpTransportJson.quote(result.authorizationReason()));
        if (result.metadata() != null) {
            final org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime.Metadata metadata = result.metadata();
            builder.append(",\"sourceKeyFingerprint\":")
                    .append(HttpTransportJson.quote(metadata.sourceKeyFingerprint()))
                    .append(",\"resultCard\":").append(k11jResultCardJson(metadata.resultCard()));
        }
        builder.append('}');
        return builder.toString();
    }

    private static String resultCardState(
            final org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime.MaterializationResult result) {
        if ("MATERIALIZED".equals(result.status())) {
            return "MATERIALIZED";
        }
        if ("AUDIT_UNAVAILABLE".equals(result.status())
                || "DOCUMENT_SERVER_TOKEN_UNAVAILABLE".equals(result.reason())) {
            return "UNAVAILABLE";
        }
        if ("DENIED".equals(result.status())) {
            return "DENIED";
        }
        if ("UNSUPPORTED".equals(result.status())) {
            return "UNSUPPORTED";
        }
        return "UNAVAILABLE";
    }

    private static DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer perResponseTokenIssuer(
            final HttpSearchRequest request,
            final DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer tokenIssuer) {
        if (request.documentServerToken() != null && !request.documentServerToken().isBlank()) {
            return tokenIssuer;
        }
        return tokenIssuer == null ? null : new PerResponseBackendMaterializationTokenIssuer(tokenIssuer);
    }

    private static final class PerResponseBackendMaterializationTokenIssuer
            implements DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer {

        private final DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer delegate;
        private DocumentServerTokenIssueResult result;

        private PerResponseBackendMaterializationTokenIssuer(
                final DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer delegate) {
            this.delegate = delegate;
        }

        @Override
        public DocumentServerTokenIssueResult issueBackendSearchResultMaterializationToken(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final String requestId,
                final String correlationId) {
            if (result == null) {
                result = delegate.issueBackendSearchResultMaterializationToken(
                        session,
                        snapshot,
                        requestId,
                        correlationId);
            }
            return result;
        }
    }

    private static String k11jResultCardJson(
            final org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime.ResultCardMetadata resultCard) {
        final StringBuilder builder = new StringBuilder(256);
        builder.append("{\"title\":").append(fieldJson(resultCard.title()))
                .append(",\"url\":").append(fieldJson(resultCard.url()))
                .append(",\"displayUrl\":").append(fieldJson(resultCard.displayUrl()))
                .append(",\"storedAt\":").append(fieldJson(resultCard.storedAt()))
                .append(",\"contentType\":").append(fieldJson(resultCard.contentType()))
                .append(",\"sourceType\":").append(fieldJson(resultCard.sourceType()))
                .append(",\"description\":").append(fieldJson(resultCard.description()))
                .append(",\"snippetStatus\":").append(HttpTransportJson.quote(resultCard.snippetStatus()))
                .append(",\"snippetReason\":").append(HttpTransportJson.quote(resultCard.snippetReason()))
                .append(",\"snippetText\":").append(fieldJson(resultCard.snippetText()))
                .append('}');
        return builder.toString();
    }

    private static String fieldJson(
            final org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime.ResultCardField field) {
        final StringBuilder builder = new StringBuilder(64);
        builder.append("{\"status\":").append(HttpTransportJson.quote(field.status()));
        if (field.value() != null) {
            builder.append(",\"value\":").append(HttpTransportJson.quote(field.value()));
        }
        builder.append('}');
        return builder.toString();
    }

    private static String availableValue(
            final org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime.ResultCardField field) {
        return "AVAILABLE".equals(field.status()) ? field.value() : null;
    }
}

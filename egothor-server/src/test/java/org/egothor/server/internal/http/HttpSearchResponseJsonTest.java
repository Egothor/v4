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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.internal.identity.DocumentServerBackedIndexingAccess;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueStatus;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.search.ServerSearchHit;
import org.egothor.server.internal.search.ServerSearchHitCount;
import org.egothor.server.internal.search.ServerSearchHitCountKind;
import org.egothor.server.internal.search.ServerSearchResponse;
import org.egothor.server.internal.search.ServerSearchStatus;
import org.junit.jupiter.api.Test;

final class HttpSearchResponseJsonTest {

    private static final DocumentServerBackendIndexFromSourceService NO_DOCUMENT_SERVER_MATERIALIZATION =
            DocumentServerBackendIndexFromSourceService.disabledForSearchOnly();
    private static final String MATERIALIZATION_TOKEN =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String SECOND_MATERIALIZATION_TOKEN =
            "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";

    @Test
    void projectsAuthorizedDisplayMetadataWithoutRawPayload() {
        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest("alpha", "body", 10, 2, 11, 5_000, null, null, null),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(
                                new ServerSearchHit(
                                        "",
                                        null,
                                        DocumentMetadata.utf8(
                                                "{\"schema\":\"egothor.search-result.v1\","
                                                        + "\"url\":\"https://example.invalid/doc\","
                                                        + "\"title\":\"Safe title\","
                                                        + "\"description\":\"Safe description\","
                                                        + "\"source\":\"Safe source\","
                                                        + "\"contentType\":\"text/html\"}"),
                                        "1.25")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.REPORTED, 12L),
                        List.of()),
                NO_DOCUMENT_SERVER_MATERIALIZATION);

        assertTrue(body.contains("\"offset\":10"));
        assertTrue(body.contains("\"limit\":2"));
        assertTrue(body.contains("\"returnedCount\":1"));
        assertTrue(body.contains("\"rank\":11"));
        assertTrue(body.contains("\"score\":\"1.25\""));
        assertTrue(body.contains("\"totalCountDisclosure\":\"REPORTED\""));
        assertTrue(body.contains("\"totalCount\":12"));
        assertTrue(body.contains("\"state\":\"AVAILABLE\""));
        assertTrue(body.contains("\"url\":\"https://example.invalid/doc\""));
        assertTrue(body.contains("\"title\":\"Safe title\""));
        assertTrue(body.contains("\"documentServerResultCard\":{\"state\":\"NOT_REQUESTED\"}"));
        assertFalse(body.contains("rawPayload"));
        assertFalse(body.contains("alpha"));
    }

    @Test
    void malformedMetadataStillProducesGuaranteedFallback() {
        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest("alpha", "", 0, 10, 1, 5_000, null, null, null),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(new ServerSearchHit(
                                "INTERNAL_KEY_MARKER",
                                null,
                                DocumentMetadata.utf8("{\"schema\":\"egothor.search-result.v1\""),
                                "")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.OMITTED, 0L),
                        List.of()),
                NO_DOCUMENT_SERVER_MATERIALIZATION);

        assertTrue(body.contains("\"fallbackText\":\"Result 1\""));
        assertTrue(body.contains("\"documentKeyMarker\":\"DOCUMENT_KEY_PRESENT\""));
        assertTrue(body.contains("\"displayMetadata\":{\"state\":\"MALFORMED\""));
        assertTrue(body.contains("\"totalCountDisclosure\":\"NOT_DISCLOSED\""));
        assertFalse(body.contains("INTERNAL_KEY_MARKER"));
        assertFalse(body.contains("alpha"));
    }

    @Test
    void markerOnlyHitCannotTriggerKappaMaterialization() {
        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-marker", "corr-marker"),
                "idx-search",
                new HttpSearchRequest("alpha", "body", 0, 1, 1, 5_000,
                        "document-server-token", null, "main"),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(new ServerSearchHit("<document-key-present>", null, null, "1.0")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.OMITTED, 0L),
                        List.of()),
                NO_DOCUMENT_SERVER_MATERIALIZATION);
        assertTrue(body.contains("\"documentKeyMarker\":\"DOCUMENT_KEY_PRESENT\""));
        assertTrue(body.contains("\"documentServerResultCard\":{\"state\":\"NOT_REQUESTED\""));
        assertFalse(body.contains("document-server-token"));
    }

    @Test
    void projectsVersionTwoDemoMetadataShapes() {
        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest("alpha", "body", 0, 2, 1, 5_000, null, null, null),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(
                                new ServerSearchHit(
                                        "",
                                        null,
                                        DocumentMetadata.utf8(
                                                "{\"schema\":\"egothor.search-result.v2\","
                                                        + "\"display\":{\"title\":\"Canonical title\","
                                                        + "\"description\":\"Canonical description\"},"
                                                        + "\"source\":{\"label\":\"docs/canonical.md\","
                                                        + "\"contentType\":\"text/markdown\"}}"),
                                        ""),
                                new ServerSearchHit(
                                        "",
                                        null,
                                        DocumentMetadata.utf8(
                                                "{\"schema\":\"egothor.search-result.v2\","
                                                        + "\"title\":\"Legacy demo title\","
                                                        + "\"description\":\"Legacy demo description\","
                                                        + "\"source\":{\"label\":\"docs/legacy.md\"},"
                                                        + "\"contentType\":\"text/markdown\"}"),
                                        "")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.REPORTED, 2L),
                        List.of()),
                NO_DOCUMENT_SERVER_MATERIALIZATION);

        assertTrue(body.contains("\"title\":\"Canonical title\""));
        assertTrue(body.contains("\"description\":\"Canonical description\""));
        assertTrue(body.contains("\"source\":\"docs/canonical.md\""));
        assertTrue(body.contains("\"contentType\":\"text/markdown\""));
        assertTrue(body.contains("\"title\":\"Legacy demo title\""));
        assertTrue(body.contains("\"description\":\"Legacy demo description\""));
        assertTrue(body.contains("\"source\":\"docs/legacy.md\""));
        assertFalse(body.contains("rawPayload"));
    }

    @Test
    void projectsDocumentServerResultCardStatusesWithoutUnsafeMaterial() {
        final DocumentServerBackendIndexFromSourceService service = DocumentServerBackendIndexFromSourceService.forClient(
                new DocumentServerBackendIndexFromSourceService.RemoteDocumentServerClient() {
                    @Override
                    public DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult indexCurrent(
                            final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        throw new UnsupportedOperationException("Search response tests do not index sources.");
                    }

                    @Override
                    public DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
                            final DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                                "MATERIALIZED",
                                "NONE",
                                "NONE",
                                "ALLOWED",
                                "request-remote",
                                "correlation-remote",
                                new DocumentServerSourceKeyRuntime.Metadata(
                                        "sha256:0123456789abcdef",
                                        false,
                                        noProjectionResultCard()));
                    }
                },
                (indexId, documentInput, context) -> {
                    throw new UnsupportedOperationException("Search response tests do not mutate targets.");
                });
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey(
                "default-document-key",
                MATERIALIZATION_TOKEN,
                new TermHash(3L, 5L));
        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest("metadata", "body", 0, 10, 1, 5_000, "document-server-token", null, "main"),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(new ServerSearchHit("INTERNAL_KEY_MARKER", key, null, "")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.REPORTED, 1L),
                        List.of()),
                service);

        assertTrue(body.contains("\"documentServerResultCard\":{\"state\":\"MATERIALIZED\""));
        assertTrue(body.contains("\"sourceKeyFingerprint\":\"sha256:0123456789abcdef\""));
        assertTrue(body.contains("\"profile\":\"egothor.document-server-result-card.v1\""));
        assertTrue(body.contains("\"title\":{\"status\":\"UNAVAILABLE\"}"));
        assertTrue(body.contains("\"snippetStatus\":\"NO_PROJECTION\""));
        assertFalse(body.contains("repo-doc:"));
        assertFalse(body.contains("document-server-token"));
        assertFalse(body.contains("INTERNAL_KEY_MARKER"));
        assertFalse(body.contains("rawPayload"));
        assertFalse(body.contains("localDocId"));
    }

    @Test
    void normalBrowserEquivalentSearchWithoutDocumentServerTokenDomainOrFileEntryResolvesResultCards() {
        final String[] bearer = new String[1];
        final int[] issuedTokens = new int[1];
        final ArrayList<DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest> requests =
                new ArrayList<>();
        final DocumentServerBackendIndexFromSourceService service = DocumentServerBackendIndexFromSourceService.forClient(
                new DocumentServerBackendIndexFromSourceService.RemoteDocumentServerClient() {
                    @Override
                    public DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult indexCurrent(
                            final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        throw new UnsupportedOperationException("Search response tests do not index sources.");
                    }

                    @Override
                    public DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
                            final DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        bearer[0] = bearerToken;
                        requests.add(request);
                        return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                                "MATERIALIZED",
                                "NONE",
                                "NONE",
                                "ALLOWED",
                                "request-remote",
                                "correlation-remote",
                                new DocumentServerSourceKeyRuntime.Metadata(
                                        "sha256:0123456789abcdef",
                                        false,
                                        noProjectionResultCard()));
                    }
                },
                (indexId, documentInput, context) -> {
                    throw new UnsupportedOperationException("Search response tests do not mutate targets.");
                });
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey(
                "default-document-key",
                MATERIALIZATION_TOKEN,
                new TermHash(3L, 5L));
        final DocumentKey secondKey = DocumentServerBackedIndexingAccess.documentKey(
                "default-document-key",
                SECOND_MATERIALIZATION_TOKEN,
                new TermHash(7L, 11L));
        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest("metadata", "body", 0, 10, 1, 5_000, null, null, null),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(
                                new ServerSearchHit("INTERNAL_KEY_MARKER", key, null, ""),
                                new ServerSearchHit("INTERNAL_KEY_MARKER", secondKey, null, "")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.REPORTED, 2L),
                        List.of()),
                session(),
                snapshot(),
                (session, snapshot, requestId, correlationId) -> {
                    issuedTokens[0]++;
                    return issuedToken("backend-substitute-token");
                },
                service);

        assertEquals("backend-substitute-token", bearer[0]);
        assertEquals(1, issuedTokens[0]);
        assertEquals(2, requests.size());
        assertEquals(MATERIALIZATION_TOKEN, requests.get(0).materializationToken());
        assertEquals(SECOND_MATERIALIZATION_TOKEN, requests.get(1).materializationToken());
        assertNull(requests.get(0).fileEntryId());
        assertNull(requests.get(1).fileEntryId());
        assertTrue(body.contains("\"documentServerResultCard\":{\"state\":\"MATERIALIZED\""));
        assertTrue(body.contains("\"profile\":\"egothor.document-server-result-card.v1\""));
        assertTrue(body.contains("\"rank\":1"));
        assertTrue(body.contains("\"rank\":2"));
        assertFalse(body.contains("backend-substitute-token"));
        assertFalse(body.contains("documentServerToken"));
        assertFalse(body.contains("documentServerFileEntryId"));
        assertFalse(body.contains("domain-a"));
        assertFalse(body.contains("INTERNAL_KEY_MARKER"));
        assertFalse(body.contains("localDocId"));
    }

    @Test
    void explicitDefaultSearchDomainMaterializesLikeOmittedDomain() {
        final int[] remoteCalls = new int[1];
        final DocumentServerBackendIndexFromSourceService service = DocumentServerBackendIndexFromSourceService.forClient(
                new DocumentServerBackendIndexFromSourceService.RemoteDocumentServerClient() {
                    @Override
                    public DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult indexCurrent(
                            final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        throw new UnsupportedOperationException("Search response tests do not index sources.");
                    }

                    @Override
                    public DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
                            final DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        remoteCalls[0]++;
                        return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                                "MATERIALIZED",
                                "NONE",
                                "NONE",
                                "ALLOWED",
                                "request-remote",
                                "correlation-remote",
                                new DocumentServerSourceKeyRuntime.Metadata(
                                        "sha256:0123456789abcdef",
                                        false,
                                        noProjectionResultCard()));
                    }
                },
                (indexId, documentInput, context) -> {
                    throw new UnsupportedOperationException("Search response tests do not mutate targets.");
                });
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey(
                "default-document-key",
                MATERIALIZATION_TOKEN,
                new TermHash(3L, 5L));

        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest(
                        "metadata",
                        "body",
                        0,
                        10,
                        1,
                        5_000,
                        null,
                        DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN,
                        null),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(new ServerSearchHit("INTERNAL_KEY_MARKER", key, null, "")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.REPORTED, 1L),
                        List.of()),
                session(),
                snapshot(),
                (session, snapshot, requestId, correlationId) -> issuedToken("backend-substitute-token"),
                service);

        assertEquals(1, remoteCalls[0]);
        assertTrue(body.contains("\"documentServerResultCard\":{\"state\":\"MATERIALIZED\""));
        assertFalse(body.contains("backend-substitute-token"));
        assertFalse(body.contains("documentServerDomain"));
    }

    @Test
    void explicitNonDefaultSearchDomainYieldsUnsupportedResultCardWithoutRemoteCall() {
        final int[] remoteCalls = new int[1];
        final int[] issuedTokens = new int[1];
        final DocumentServerBackendIndexFromSourceService service = DocumentServerBackendIndexFromSourceService.forClient(
                new DocumentServerBackendIndexFromSourceService.RemoteDocumentServerClient() {
                    @Override
                    public DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult indexCurrent(
                            final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        throw new UnsupportedOperationException("Search response tests do not index sources.");
                    }

                    @Override
                    public DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
                            final DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        remoteCalls[0]++;
                        return null;
                    }
                },
                (indexId, documentInput, context) -> {
                    throw new UnsupportedOperationException("Search response tests do not mutate targets.");
                });
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey(
                "default-document-key",
                MATERIALIZATION_TOKEN,
                new TermHash(3L, 5L));

        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest("metadata", "body", 0, 10, 1, 5_000, null, "domain-a", null),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(new ServerSearchHit("INTERNAL_KEY_MARKER", key, null, "1.0")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.REPORTED, 1L),
                        List.of()),
                session(),
                snapshot(),
                (session, snapshot, requestId, correlationId) -> {
                    issuedTokens[0]++;
                    return issuedToken("backend-substitute-token");
                },
                service);

        assertEquals(0, remoteCalls[0]);
        assertEquals(0, issuedTokens[0]);
        assertTrue(body.contains("\"rank\":1"));
        assertTrue(body.contains("\"documentServerResultCard\":{\"state\":\"UNSUPPORTED\""));
        assertTrue(body.contains("\"status\":\"UNSUPPORTED\""));
        assertTrue(body.contains("\"reason\":\"UNSUPPORTED_DOMAIN\""));
        assertFalse(body.contains("backend-substitute-token"));
        assertFalse(body.contains("domain-a"));
    }

    @Test
    void materializationDeniedKeepsSearchHitsAndOrderWithClosedResultCardState() {
        final int[] remoteCalls = new int[1];
        final DocumentServerBackendIndexFromSourceService service = DocumentServerBackendIndexFromSourceService.forClient(
                new DocumentServerBackendIndexFromSourceService.RemoteDocumentServerClient() {
                    @Override
                    public DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult indexCurrent(
                            final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        throw new UnsupportedOperationException("Search response tests do not index sources.");
                    }

                    @Override
                    public DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
                            final DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest request,
                            final String bearerToken,
                            final String requestId,
                            final String correlationId) {
                        remoteCalls[0]++;
                        return null;
                    }
                },
                (indexId, documentInput, context) -> {
                    throw new UnsupportedOperationException("Search response tests do not mutate targets.");
                });
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey(
                "default-document-key",
                MATERIALIZATION_TOKEN,
                new TermHash(3L, 5L));
        final DocumentKey secondKey = DocumentServerBackedIndexingAccess.documentKey(
                "default-document-key",
                SECOND_MATERIALIZATION_TOKEN,
                new TermHash(7L, 11L));

        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest("metadata", "body", 0, 10, 1, 5_000, null, null, null),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(
                                new ServerSearchHit("INTERNAL_KEY_MARKER", key, null, "1.0"),
                                new ServerSearchHit("INTERNAL_KEY_MARKER", secondKey, null, "0.5")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.REPORTED, 2L),
                        List.of()),
                session(),
                snapshot(),
                (session, snapshot, requestId, correlationId) -> new DocumentServerTokenIssueResult(
                        DocumentServerTokenIssueStatus.DENIED,
                        SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED,
                        "not-issued",
                        "absent",
                        "not-issued",
                        "absent",
                        "absent",
                        "absent",
                        "absent",
                        Instant.EPOCH,
                        Instant.EPOCH,
                        Instant.EPOCH,
                        "not-issued",
                        "not-issued",
                        List.of(),
                        List.of(),
                        "not-issued",
                        0L,
                        "absent",
                        "absent",
                        requestId,
                        correlationId),
                service);

        assertEquals(0, remoteCalls[0]);
        assertEquals(2, count(body, "\"state\":\"DENIED\""));
        assertTrue(body.indexOf("\"rank\":1") < body.indexOf("\"rank\":2"));
        assertTrue(body.indexOf("\"score\":\"1.0\"") < body.indexOf("\"score\":\"0.5\""));
        assertFalse(body.contains("not-issued"));
        assertFalse(body.contains("INTERNAL_KEY_MARKER"));
        assertFalse(body.contains("localDocId"));
    }

    private static int count(final String text, final String needle) {
        int count = 0;
        int offset = 0;
        while (offset >= 0) {
            final int found = text.indexOf(needle, offset);
            if (found < 0) {
                return count;
            }
            count++;
            offset = found + needle.length();
        }
        return count;
    }

    private static DocumentServerSourceKeyRuntime.ResultCardMetadata noProjectionResultCard() {
        final DocumentServerSourceKeyRuntime.ResultCardField unavailable =
                new DocumentServerSourceKeyRuntime.ResultCardField("UNAVAILABLE", null);
        return new DocumentServerSourceKeyRuntime.ResultCardMetadata(
                unavailable,
                unavailable,
                unavailable,
                unavailable,
                unavailable,
                unavailable,
                unavailable,
                "NO_PROJECTION",
                "NO_SAFE_PROJECTION",
                unavailable);
    }

    @Test
    void metadataNotReturnedUsesClosedGenericState() {
        final String body = HttpSearchResponseJson.success(
                new HttpRequestIdentity("req-search", "corr-search"),
                "idx-search",
                new HttpSearchRequest("alpha", "", 0, 10, 1, 5_000, null, null, null),
                new ServerSearchResponse(
                        ServerSearchStatus.SUCCESS,
                        null,
                        List.of(new ServerSearchHit("INTERNAL_KEY_MARKER", null, null, "")),
                        new ServerSearchHitCount(ServerSearchHitCountKind.OMITTED, 0L),
                        List.of()),
                NO_DOCUMENT_SERVER_MATERIALIZATION);

        assertTrue(body.contains("\"fallbackText\":\"Result 1\""));
        assertTrue(body.contains("\"documentKeyMarker\":\"DOCUMENT_KEY_PRESENT\""));
        assertTrue(body.contains("\"displayMetadata\":{\"state\":\"NOT_RETURNED\""));
        assertFalse(body.contains("UNAUTHORIZED"));
        assertFalse(body.contains("INTERNAL_KEY_MARKER"));
    }

    private static SubjectSession session() {
        return new SubjectSession(
                "session-11111111-1111-1111-1111-111111111111",
                "sub-11111111-1111-1111-1111-111111111111",
                "default",
                AuthenticationMethod.API_KEY,
                "api-key",
                Instant.parse("2026-01-01T00:00:00Z"),
                null,
                "SECRET",
                3,
                List.of(),
                "TRUSTED",
                2,
                List.of(),
                List.of(),
                Set.of());
    }

    private static IdentityRepositorySnapshot snapshot() {
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                0L,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static DocumentServerTokenIssueResult issuedToken(final String tokenValue) {
        return new DocumentServerTokenIssueResult(
                DocumentServerTokenIssueStatus.SUCCESS,
                SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_ISSUED,
                tokenValue,
                "Bearer",
                "kid-test",
                "EdDSA",
                "egothor-server",
                "egothor-document-server",
                "sub-11111111-1111-1111-1111-111111111111",
                Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-01-01T00:01:00Z"),
                "jti-test",
                "sha256:0123456789abcdef",
                List.of(DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN),
                List.of(
                        "DOCUMENT_MATERIALIZE_RESULT",
                        "DOCUMENT_READ_METADATA",
                        "DOCUMENT_READ_SNIPPET"),
                "sha256:policy",
                1L,
                "zeroecho",
                "sha256:provider",
                "request-a",
                "correlation-a");
    }
}

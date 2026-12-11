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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.internal.identity.DocumentServerBackedIndexingAccess;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.server.configuration.EgothorDocumentServerIndexFromSourceConfiguration;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueStatus;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.junit.jupiter.api.Test;

final class DocumentServerBackendIndexFromSourceServiceTest {

    private static final String TOKEN = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String LOOPBACK = "127" + ".0.0.1";
    private static final TermHash KEY_HASH = new TermHash(11L, 17L);

    @Test
    void indexFromSourceCallsRemoteBoundaryBeforeTrustedTargetWrite() {
        final RecordingRemoteClient remoteClient = new RecordingRemoteClient();
        remoteClient.indexResult = new DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult(
                "SUCCEEDED",
                "NONE",
                "NONE",
                "ALLOWED",
                "request-remote",
                "correlation-remote",
                TOKEN,
                "external-remote",
                "body",
                "remote payload".getBytes(StandardCharsets.UTF_8),
                true);
        final RecordingTargetWriter writer = new RecordingTargetWriter();
        final DocumentServerBackendIndexFromSourceService service =
                DocumentServerBackendIndexFromSourceService.forClient(remoteClient, writer);

        final DocumentServerBackendIndexFromSourceService.IndexFromSourceResponse response = service.index(
                "idx-demo",
                request(),
                context());

        assertEquals("COMPLETED", response.status());
        assertEquals(1, response.indexedSourceCount());
        assertEquals(0, response.failedSourceCount());
        assertEquals(1, remoteClient.indexCalls);
        assertEquals("document-server-token", remoteClient.lastBearerToken);
        assertEquals("repo-doc:docs/example.md", remoteClient.lastIndexRequest.sourceKey());
        assertEquals(1, writer.inputs.size());
        final DocumentInput input = writer.inputs.getFirst();
        assertEquals("external-remote", input.externalId());
        assertEquals("body", input.fields().getFirst().fieldName());
        assertEquals("remote payload", new String(input.fields().getFirst().value(), StandardCharsets.UTF_8));
        assertTrue(DocumentKey.hasDocumentServerBackedIndexingPrefix(input.documentKey().copyNormalizedKeyBytes()));
        assertFalse(response.results().getFirst().sourceKeyFingerprint().contains("repo-doc"));
    }

    @Test
    void indexFromSourceDoesNotWriteTargetWhenDocumentServerDenies() {
        final RecordingRemoteClient remoteClient = new RecordingRemoteClient();
        remoteClient.indexResult = DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult.failed(
                "AUTHORITY_DENIED",
                "INSUFFICIENT_PERMISSION",
                "INSUFFICIENT_OPERATION_PERMISSION",
                "request-remote",
                "correlation-remote");
        final RecordingTargetWriter writer = new RecordingTargetWriter();
        final DocumentServerBackendIndexFromSourceService service =
                DocumentServerBackendIndexFromSourceService.forClient(remoteClient, writer);

        final DocumentServerBackendIndexFromSourceService.IndexFromSourceResponse response = service.index(
                "idx-demo",
                request(),
                context());

        assertEquals(0, response.indexedSourceCount());
        assertEquals(1, response.failedSourceCount());
        assertEquals(1, remoteClient.indexCalls);
        assertEquals(0, writer.inputs.size());
        assertEquals("AUTHORITY_DENIED", response.results().getFirst().reason());
    }

    @Test
    void materializationUsesRemoteBoundaryForTrustedDocumentServerHit() {
        final RecordingRemoteClient remoteClient = new RecordingRemoteClient();
        remoteClient.materializationResult = new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                "MATERIALIZED",
                "NONE",
                "NONE",
                "ALLOWED",
                "request-remote",
                "correlation-remote",
                null);
        final DocumentServerBackendIndexFromSourceService service =
                DocumentServerBackendIndexFromSourceService.forClient(remoteClient, new RecordingTargetWriter());
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey("default-document-key", TOKEN, KEY_HASH);

        final DocumentServerIndexFromSourceRuntime.MaterializationResult result =
                service.materialize(key, "file-entry-a", "document-server-token", "request-a", "correlation-a");

        assertNotNull(result);
        assertEquals("MATERIALIZED", result.status());
        assertEquals(1, remoteClient.materializeCalls);
        assertEquals("document-server-token", remoteClient.lastBearerToken);
        assertEquals(TOKEN, remoteClient.lastMaterializationRequest.materializationToken());
        assertEquals("file-entry-a", remoteClient.lastMaterializationRequest.fileEntryId());
    }

    @Test
    void materializationPreservesCallerSuppliedTokenWithoutBackendSubstituteIssuance() {
        final RecordingRemoteClient remoteClient = new RecordingRemoteClient();
        final RecordingBackendTokenIssuer issuer = new RecordingBackendTokenIssuer();
        remoteClient.materializationResult = new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                "MATERIALIZED",
                "NONE",
                "NONE",
                "ALLOWED",
                "request-remote",
                "correlation-remote",
                null);
        final DocumentServerBackendIndexFromSourceService service =
                DocumentServerBackendIndexFromSourceService.forClient(remoteClient, new RecordingTargetWriter());
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey("default-document-key", TOKEN, KEY_HASH);
        final DocumentMutationContext context = context();

        final DocumentServerIndexFromSourceRuntime.MaterializationResult result = service.materialize(
                key,
                "file-entry-a",
                "caller-supplied-token",
                context.session(),
                context.identitySnapshot(),
                issuer,
                "request-a",
                "correlation-a");

        assertEquals("MATERIALIZED", result.status());
        assertEquals(0, issuer.calls);
        assertEquals(1, remoteClient.materializeCalls);
        assertEquals("caller-supplied-token", remoteClient.lastBearerToken);
    }

    @Test
    void materializationUsesBackendSubstituteTokenWithoutCallerFileEntryWhenCallerTokenIsAbsent() {
        final RecordingRemoteClient remoteClient = new RecordingRemoteClient();
        final RecordingBackendTokenIssuer issuer = new RecordingBackendTokenIssuer();
        remoteClient.materializationResult = new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                "MATERIALIZED",
                "NONE",
                "NONE",
                "ALLOWED",
                "request-remote",
                "correlation-remote",
                null);
        final DocumentServerBackendIndexFromSourceService service =
                DocumentServerBackendIndexFromSourceService.forClient(remoteClient, new RecordingTargetWriter());
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey("default-document-key", TOKEN, KEY_HASH);
        final DocumentMutationContext context = context();

        final DocumentServerIndexFromSourceRuntime.MaterializationResult result = service.materialize(
                key,
                null,
                "",
                context.session(),
                context.identitySnapshot(),
                issuer,
                "request-a",
                "correlation-a");

        assertEquals("MATERIALIZED", result.status());
        assertEquals(1, issuer.calls);
        assertEquals(1, remoteClient.materializeCalls);
        assertEquals("backend-substitute-token", remoteClient.lastBearerToken);
        assertNull(remoteClient.lastMaterializationRequest.fileEntryId());
    }

    @Test
    void materializationRejectsNonDefaultDomainSelectorWithoutTokenOrRemoteCall() {
        final RecordingRemoteClient remoteClient = new RecordingRemoteClient();
        final RecordingBackendTokenIssuer issuer = new RecordingBackendTokenIssuer();
        final DocumentServerBackendIndexFromSourceService service =
                DocumentServerBackendIndexFromSourceService.forClient(remoteClient, new RecordingTargetWriter());
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey("default-document-key", TOKEN, KEY_HASH);
        final DocumentMutationContext context = context();

        final DocumentServerIndexFromSourceRuntime.MaterializationResult result = service.materialize(
                key,
                null,
                "",
                "domain-a",
                context.session(),
                context.identitySnapshot(),
                issuer,
                "request-a",
                "correlation-a");

        assertEquals("UNSUPPORTED", result.status());
        assertEquals("UNSUPPORTED_DOMAIN", result.reason());
        assertEquals("INCOMPATIBLE_AUTHORITY_EVIDENCE", result.authorizationReason());
        assertEquals(0, issuer.calls);
        assertEquals(0, remoteClient.materializeCalls);
    }

    @Test
    void materializationDenialFromBackendSubstituteIssuancePreservesClosedResultWithoutRemoteCall() {
        final RecordingRemoteClient remoteClient = new RecordingRemoteClient();
        final RecordingBackendTokenIssuer issuer = new RecordingBackendTokenIssuer();
        issuer.result = failedIssue(
                DocumentServerTokenIssueStatus.DENIED,
                SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED);
        final DocumentServerBackendIndexFromSourceService service =
                DocumentServerBackendIndexFromSourceService.forClient(remoteClient, new RecordingTargetWriter());
        final DocumentKey key = DocumentServerBackedIndexingAccess.documentKey("default-document-key", TOKEN, KEY_HASH);
        final DocumentMutationContext context = context();

        final DocumentServerIndexFromSourceRuntime.MaterializationResult result = service.materialize(
                key,
                "file-entry-a",
                null,
                context.session(),
                context.identitySnapshot(),
                issuer,
                "request-a",
                "correlation-a");

        assertEquals("DENIED", result.status());
        assertEquals("AUTHORITY_DENIED", result.reason());
        assertEquals("DOCUMENT_SERVER_TOKEN_SCOPE_DENIED", result.authorityReason());
        assertEquals("INSUFFICIENT_OPERATION_PERMISSION", result.authorizationReason());
        assertEquals(1, issuer.calls);
        assertEquals(0, remoteClient.materializeCalls);
    }

    @Test
    void materializationIgnoresOrdinaryDocumentKeyWithoutRemoteCall() {
        final RecordingRemoteClient remoteClient = new RecordingRemoteClient();
        final DocumentServerBackendIndexFromSourceService service =
                DocumentServerBackendIndexFromSourceService.forClient(remoteClient, new RecordingTargetWriter());
        final DocumentKey ordinary = DocumentKey.fromUtf8("default-document-key", "ordinary-key", KEY_HASH);

        final DocumentServerIndexFromSourceRuntime.MaterializationResult result =
                service.materialize(ordinary, "file-entry-a", "document-server-token", "request-a", "correlation-a");

        assertNull(result);
        assertEquals(0, remoteClient.materializeCalls);
    }

    @Test
    void jdkClientCallsConfiguredHttpEndpointWithBearerHeader() throws Exception {
        final String[] authorization = new String[1];
        final String[] requestBody = new String[1];
        final HttpServer server = server(exchange -> {
            authorization[0] = exchange.getRequestHeaders().getFirst("Authorization");
            requestBody[0] = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            final String response = "{\"status\":\"SUCCEEDED\",\"reason\":\"NONE\","
                    + "\"authorityReason\":\"NONE\",\"authorizationReason\":\"ALLOWED\","
                    + "\"requestId\":\"request-remote\",\"correlationId\":\"correlation-remote\","
                    + "\"materializationToken\":\"" + TOKEN + "\","
                    + "\"document\":{\"externalId\":\"external-remote\",\"indexFieldName\":\"body\","
                    + "\"payloadBase64\":\""
                    + Base64.getEncoder().encodeToString("payload".getBytes(StandardCharsets.UTF_8))
                    + "\",\"payloadBytes\":7}}";
            write(exchange, 200, "application/json; charset=utf-8", response);
        });
        try {
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration(server));

            final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult result = client.indexCurrent(
                    new DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest(
                            "repo-doc:docs/example.md",
                            "file-entry-a",
                            "body",
                            "default-document-key"),
                    "document-server-token",
                    "request-a",
                    "correlation-a");

            assertTrue(result.sourceDisclosed());
            assertEquals("Bearer document-server-token", authorization[0]);
            assertTrue(requestBody[0].contains("repo-doc:docs/example.md"));
            assertEquals("payload", new String(result.payloadCopy(), StandardCharsets.UTF_8));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void jdkClientOmitsFileEntryIdForTrustedRegistryMaterialization() throws Exception {
        final String[] authorization = new String[1];
        final String[] requestBody = new String[1];
        final HttpServer server = server(exchange -> {
            authorization[0] = exchange.getRequestHeaders().getFirst("Authorization");
            requestBody[0] = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            final String response = "{\"status\":\"MATERIALIZED\",\"reason\":\"NONE\","
                    + "\"authorityReason\":\"NONE\",\"authorizationReason\":\"ALLOWED\","
                    + "\"requestId\":\"request-remote\",\"correlationId\":\"correlation-remote\"}";
            write(exchange, 200, "application/json; charset=utf-8", response);
        });
        try {
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration(server));

            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = client.materialize(
                    new DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest(
                            "default-document-key",
                            TOKEN,
                            KEY_HASH,
                            null),
                    "document-server-token",
                    "request-a",
                    "correlation-a");

            assertEquals("MATERIALIZED", result.status());
            assertEquals("Bearer document-server-token", authorization[0]);
            assertTrue(requestBody[0].contains("\"materializationToken\":\"" + TOKEN + "\""));
            assertFalse(requestBody[0].contains("fileEntryId"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void jdkClientRetriesOneMaterializationTransportFailure() throws Exception {
        final AtomicInteger requests = new AtomicInteger();
        final HttpServer server = server(exchange -> {
            exchange.getRequestBody().readAllBytes();
            if (requests.incrementAndGet() == 1) {
                exchange.close();
                return;
            }
            write(exchange, 200, "application/json; charset=utf-8",
                    "{\"status\":\"MATERIALIZED\",\"reason\":\"NONE\","
                            + "\"authorityReason\":\"NONE\",\"authorizationReason\":\"ALLOWED\","
                            + "\"requestId\":\"request-remote\",\"correlationId\":\"correlation-remote\"}");
        });
        try {
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration(server));
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = client.materialize(
                    new DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest(
                            "default-document-key", TOKEN, KEY_HASH, null),
                    "document-server-token", "request-a", "correlation-a");

            assertEquals("MATERIALIZED", result.status());
            assertEquals(2, requests.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void jdkClientFailsClosedOnMalformedDocumentServerResponse() throws Exception {
        final HttpServer server = server(exchange -> write(
                exchange,
                200,
                "application/json; charset=utf-8",
                "{\"status\":\"SUCCEEDED\""));
        try {
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration(server));

            final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult result = client.indexCurrent(
                    new DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest(
                            "repo-doc:docs/example.md",
                            "file-entry-a",
                            "body",
                            "default-document-key"),
                    "document-server-token",
                    "request-a",
                    "correlation-a");

            assertFalse(result.sourceDisclosed());
            assertEquals("MALFORMED_DOCUMENT_SERVER_RESPONSE", result.reason());
        } finally {
            server.stop(0);
        }
    }

    private static DocumentServerBackendIndexFromSourceService.IndexFromSourceRequest request() {
        return new DocumentServerBackendIndexFromSourceService.IndexFromSourceRequest(
                "document-server-token",
                "body",
                "default-document-key",
                List.of(new DocumentServerBackendIndexFromSourceService.SourceEntry(
                        "repo-doc:docs/example.md",
                        "file-entry-a")));
    }

    private static DocumentMutationContext context() {
        return new DocumentMutationContext(
                new SubjectSession(
                        "ses-11111111-1111-1111-1111-111111111111",
                        "sub-11111111-1111-1111-1111-111111111111",
                        "domain-default",
                        AuthenticationMethod.LOCAL_PASSWORD_MFA,
                        "provider-local",
                        Instant.parse("2026-01-01T00:00:00Z"),
                        null,
                        "PUBLIC",
                        1,
                        List.of(),
                        "REVIEWED",
                        1,
                        List.of(),
                        List.of(),
                        Set.of()),
                new IdentityRepositorySnapshot(
                        "idr-11111111-1111-1111-1111-111111111111",
                        0L,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()),
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                Instant.parse("2026-01-01T00:00:01Z"),
                "request-a",
                "correlation-a",
                null);
    }

    private static HttpServer server(final ExchangeHandler handler) throws IOException {
        final HttpServer server = HttpServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
        server.createContext("/v1/documents/source-key/index-current", handler::handle);
        server.createContext("/v1/documents/source-key/materialize-result", handler::handle);
        server.start();
        return server;
    }

    private static EgothorDocumentServerIndexFromSourceConfiguration configuration(final HttpServer server) {
        return new EgothorDocumentServerIndexFromSourceConfiguration(
                true,
                URI.create("http://" + LOOPBACK + ":" + server.getAddress().getPort()),
                Duration.ofSeconds(2L),
                Duration.ofSeconds(2L),
                4_096,
                8_192);
    }

    private static void write(
            final HttpExchange exchange,
            final int statusCode,
            final String contentType,
            final String body) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    @FunctionalInterface
    private interface ExchangeHandler {

        void handle(HttpExchange exchange) throws IOException;
    }

    private static final class RecordingRemoteClient
            implements DocumentServerBackendIndexFromSourceService.RemoteDocumentServerClient {

        private int indexCalls;
        private int materializeCalls;
        private String lastBearerToken;
        private DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest lastIndexRequest;
        private DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest lastMaterializationRequest;
        private DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult indexResult;
        private DocumentServerIndexFromSourceRuntime.MaterializationResult materializationResult;

        @Override
        public DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult indexCurrent(
                final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest request,
                final String bearerToken,
                final String requestId,
                final String correlationId) {
            indexCalls++;
            lastBearerToken = bearerToken;
            lastIndexRequest = request;
            return indexResult;
        }

        @Override
        public DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
                final DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest request,
                final String bearerToken,
                final String requestId,
                final String correlationId) {
            materializeCalls++;
            lastBearerToken = bearerToken;
            lastMaterializationRequest = request;
            return materializationResult;
        }
    }

    private static final class RecordingBackendTokenIssuer
            implements DocumentServerBackendIndexFromSourceService.BackendMaterializationTokenIssuer {

        private int calls;
        private DocumentServerTokenIssueResult result = issuedToken("backend-substitute-token");

        @Override
        public DocumentServerTokenIssueResult issueBackendSearchResultMaterializationToken(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final String requestId,
                final String correlationId) {
            calls++;
            return result;
        }
    }

    private static final class RecordingTargetWriter
            implements DocumentServerBackendIndexFromSourceService.TrustedTargetWriter {

        private final ArrayList<DocumentInput> inputs = new ArrayList<>();

        @Override
        public DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult write(
                final String indexId,
                final DocumentInput documentInput,
                final DocumentMutationContext context) {
            inputs.add(documentInput);
            return DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.succeeded();
        }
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

    private static DocumentServerTokenIssueResult failedIssue(
            final DocumentServerTokenIssueStatus status,
            final SecurityAdministrationReason reason) {
        return new DocumentServerTokenIssueResult(
                status,
                reason,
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
                "request-a",
                "correlation-a");
    }
}

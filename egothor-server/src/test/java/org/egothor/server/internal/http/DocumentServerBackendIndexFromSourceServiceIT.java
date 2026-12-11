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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.server.configuration.EgothorDocumentServerIndexFromSourceConfiguration;
import org.junit.jupiter.api.Test;

/** Local HTTP integration coverage for transport retries at the document-server boundary. */
final class DocumentServerBackendIndexFromSourceServiceIT {

    private static final String TOKEN = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    void exhaustedMaterializationTransportIsUnavailableWhileIndexMutationIsNotRetried() throws IOException {
        final AtomicInteger materializationRequests = new AtomicInteger();
        final AtomicInteger indexingRequests = new AtomicInteger();
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/documents/source-key/materialize-result", exchange -> {
            exchange.getRequestBody().readAllBytes();
            materializationRequests.incrementAndGet();
            exchange.close();
        });
        server.createContext("/v1/documents/source-key/index-current", exchange -> {
            exchange.getRequestBody().readAllBytes();
            indexingRequests.incrementAndGet();
            exchange.close();
        });
        server.start();
        try {
            final EgothorDocumentServerIndexFromSourceConfiguration configuration =
                    new EgothorDocumentServerIndexFromSourceConfiguration(
                            true, serverUri(server),
                            Duration.ofSeconds(2L), Duration.ofSeconds(2L), 4_096, 8_192);
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration);
            final DocumentServerIndexFromSourceRuntime.MaterializationResult materialized = client.materialize(
                    new DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest(
                            "default-document-key", TOKEN, new TermHash(0L, 0L), null),
                    "document-server-token", "request-test", "correlation-test");
            final DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentResult indexed = client.indexCurrent(
                    new DocumentServerBackendIndexFromSourceService.RemoteIndexCurrentRequest(
                            "repo-doc:docs/example.md", "file-entry-a", "body", "default-document-key"),
                    "document-server-token", "request-test", "correlation-test");

            assertEquals("UNAVAILABLE", materialized.status());
            assertEquals("DOCUMENT_SERVER_UNAVAILABLE", materialized.reason());
            assertEquals(2, materializationRequests.get());
            assertFalse(indexed.sourceDisclosed());
            assertEquals(1, indexingRequests.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void explicitHttpDenialDoesNotRetryMaterialization() throws IOException {
        final AtomicInteger requests = new AtomicInteger();
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/documents/source-key/materialize-result", exchange -> {
            exchange.getRequestBody().readAllBytes();
            requests.incrementAndGet();
            final byte[] response = ("{\"status\":\"DENIED\",\"reason\":\"AUTHORITY_DENIED\","
                    + "\"authorityReason\":\"NONE\","
                    + "\"authorizationReason\":\"INSUFFICIENT_OPERATION_PERMISSION\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(403, response.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        server.start();
        try {
            final EgothorDocumentServerIndexFromSourceConfiguration configuration =
                    new EgothorDocumentServerIndexFromSourceConfiguration(
                            true, serverUri(server),
                            Duration.ofSeconds(2L), Duration.ofSeconds(2L), 4_096, 8_192);
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration);
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = client.materialize(
                    new DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest(
                            "default-document-key", TOKEN, new TermHash(0L, 0L), null),
                    "document-server-token", "request-test", "correlation-test");

            assertEquals("DENIED", result.status());
            assertEquals("AUTHORITY_DENIED", result.reason());
            assertEquals(1, requests.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void http5xxIsUnavailableWithoutRetry() throws IOException {
        final AtomicInteger requests = new AtomicInteger();
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/documents/source-key/materialize-result", exchange -> {
            exchange.getRequestBody().readAllBytes();
            final int requestNumber = requests.incrementAndGet();
            final int status = requestNumber == 1 ? 503 : 500;
            final String reason = requestNumber == 1 ? "MAPPING_UNAVAILABLE" : "SERVER_FAILURE";
            final byte[] response = ("{\"status\":\"UNAVAILABLE\",\"reason\":\"" + reason + "\","
                    + "\"authorityReason\":\"NONE\",\"authorizationReason\":\"ALLOWED\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type",
                    requestNumber == 3 ? "text/plain" : "application/json; charset=utf-8");
            exchange.sendResponseHeaders(status, response.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        server.start();
        try {
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration(server,
                            Duration.ofSeconds(2L)));
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = materialize(client);
            final DocumentServerIndexFromSourceRuntime.MaterializationResult genericFailure = materialize(client);
            final DocumentServerIndexFromSourceRuntime.MaterializationResult malformedFailure = materialize(client);

            assertEquals("UNAVAILABLE", result.status());
            assertEquals("MAPPING_UNAVAILABLE", result.reason());
            assertEquals("UNAVAILABLE", genericFailure.status());
            assertEquals("SERVER_FAILURE", genericFailure.reason());
            assertEquals("UNAVAILABLE", malformedFailure.status());
            assertEquals("UNSUPPORTED_CONTENT_TYPE", malformedFailure.reason());
            assertEquals(3, requests.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void responseBodyStallHonorsTheOriginalRequestDeadline() throws Exception {
        final AtomicInteger requests = new AtomicInteger();
        final CountDownLatch headersSent = new CountDownLatch(1);
        final CountDownLatch releaseBody = new CountDownLatch(1);
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/documents/source-key/materialize-result", exchange -> {
            exchange.getRequestBody().readAllBytes();
            requests.incrementAndGet();
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, 256);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write('{');
                output.flush();
                headersSent.countDown();
                try {
                    releaseBody.await();
                } catch (final InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        server.start();
        final ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration(server,
                            Duration.ofMillis(200L)));
            final Future<DocumentServerIndexFromSourceRuntime.MaterializationResult> pending = executor.submit(
                    () -> materialize(client));
            assertTrue(headersSent.await(2L, TimeUnit.SECONDS));
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = pending.get(2L, TimeUnit.SECONDS);

            assertEquals("UNAVAILABLE", result.status());
            assertEquals("DOCUMENT_SERVER_UNAVAILABLE", result.reason());
            assertEquals(1, requests.get());
        } finally {
            releaseBody.countDown();
            executor.shutdownNow();
            server.stop(0);
        }
    }

    @Test
    void declaredAndChunkedOversizedResponsesKeepBoundedFailureReason() throws IOException {
        final AtomicInteger requests = new AtomicInteger();
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/documents/source-key/materialize-result", exchange -> {
            exchange.getRequestBody().readAllBytes();
            final int requestNumber = requests.incrementAndGet();
            final byte[] response = "x".repeat(8_194).getBytes(StandardCharsets.US_ASCII);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, requestNumber == 1 ? response.length : 0);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        server.start();
        try {
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration(server,
                            Duration.ofSeconds(2L)));
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = materialize(client);
            final DocumentServerIndexFromSourceRuntime.MaterializationResult chunked = materialize(client);

            assertEquals("DENIED", result.status());
            assertEquals("RESPONSE_TOO_LARGE", result.reason());
            assertEquals("DENIED", chunked.status());
            assertEquals("RESPONSE_TOO_LARGE", chunked.reason());
            assertEquals(2, requests.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void noHeaderStallRetriesOnFreshConnectionWithinOneDeadline() throws Exception {
        final AtomicInteger requests = new AtomicInteger();
        final CountDownLatch releaseFirst = new CountDownLatch(1);
        final ExecutorService serverExecutor = Executors.newFixedThreadPool(2);
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(serverExecutor);
        server.createContext("/v1/documents/source-key/materialize-result", exchange -> {
            exchange.getRequestBody().readAllBytes();
            if (requests.incrementAndGet() == 1) {
                try {
                    releaseFirst.await(3L, TimeUnit.SECONDS);
                } catch (final InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
                exchange.close();
                return;
            }
            final byte[] response = ("{\"status\":\"MATERIALIZED\",\"reason\":\"NONE\","
                    + "\"authorityReason\":\"NONE\",\"authorizationReason\":\"ALLOWED\","
                    + "\"requestId\":\"request-test\",\"correlationId\":\"correlation-test\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        server.start();
        try {
            final EgothorDocumentServerIndexFromSourceConfiguration configuration =
                    new EgothorDocumentServerIndexFromSourceConfiguration(
                            true, serverUri(server), Duration.ofMillis(200L), Duration.ofSeconds(2L),
                            4_096, 8_192);
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client =
                    new DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient(configuration);
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = materialize(client);

            assertEquals("MATERIALIZED", result.status());
            assertEquals(2, requests.get());
        } finally {
            releaseFirst.countDown();
            server.stop(0);
            serverExecutor.shutdownNow();
        }
    }

    private static DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
            final DocumentServerBackendIndexFromSourceService.JdkRemoteDocumentServerClient client) {
        return client.materialize(
                new DocumentServerBackendIndexFromSourceService.RemoteMaterializationRequest(
                        "default-document-key", TOKEN, new TermHash(0L, 0L), null),
                "document-server-token", "request-test", "correlation-test");
    }

    private static EgothorDocumentServerIndexFromSourceConfiguration configuration(
            final HttpServer server, final Duration requestTimeout) {
        return new EgothorDocumentServerIndexFromSourceConfiguration(
                true, serverUri(server), Duration.ofSeconds(2L), requestTimeout, 4_096, 8_192);
    }

    private static URI serverUri(final HttpServer server) {
        final String hostAddress = server.getAddress().getAddress().getHostAddress();
        final String host = hostAddress.indexOf(':') >= 0 ? '[' + hostAddress + ']' : hostAddress;
        return URI.create("http://" + host + ':' + server.getAddress().getPort());
    }
}

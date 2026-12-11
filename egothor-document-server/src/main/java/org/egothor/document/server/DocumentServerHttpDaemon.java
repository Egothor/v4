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

package org.egothor.document.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadinessReport;

final class DocumentServerHttpDaemon {

    private static final String LIVE_PATH = "/v1/health/live";
    private static final String READY_PATH = "/v1/health/ready";
    private static final String CONTENT_TYPE = "application/json; charset=utf-8";

    private final HttpServer server;
    @SuppressWarnings("PMD.DoNotUseThreads")
    private final ExecutorService executor;

    @SuppressWarnings("PMD.DoNotUseThreads")
    DocumentServerHttpDaemon(
            final String bindHost,
            final int port,
            final Supplier<DocumentServerVerificationReadinessReport> readinessSupplier,
            final DocumentServerSourceKeyRuntime sourceKeyRuntime,
            final DocumentServerIndexFromSourceRuntime indexFromSourceRuntime) {
        Objects.requireNonNull(readinessSupplier, "readinessSupplier");
        try {
            server = HttpServer.create(new InetSocketAddress(bindHost, port), 0);
        } catch (final IOException exception) {
            throw new IllegalStateException("Document-server HTTP listener cannot be created.", exception);
        }
        server.createContext("/", new Handler(readinessSupplier, sourceKeyRuntime, indexFromSourceRuntime));
        executor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual()
                .name("egothor-document-server-http-", 0)
                .factory());
        server.setExecutor(executor);
    }

    void start() {
        server.start();
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    void stop() {
        server.stop(0);
        executor.close();
    }

    int port() {
        return server.getAddress().getPort();
    }

    private static final class Handler implements HttpHandler {

        private final Supplier<DocumentServerVerificationReadinessReport> readinessSupplier;
        private final DocumentServerSourceKeyHttpRoutes sourceKeyRoutes;
        private final DocumentServerIndexFromSourceHttpRoutes indexFromSourceRoutes;

        Handler(
                final Supplier<DocumentServerVerificationReadinessReport> readinessSupplier,
                final DocumentServerSourceKeyRuntime sourceKeyRuntime,
                final DocumentServerIndexFromSourceRuntime indexFromSourceRuntime) {
            this.readinessSupplier = Objects.requireNonNull(readinessSupplier, "readinessSupplier");
            this.sourceKeyRoutes = new DocumentServerSourceKeyHttpRoutes(sourceKeyRuntime);
            this.indexFromSourceRoutes = new DocumentServerIndexFromSourceHttpRoutes(indexFromSourceRuntime);
        }

        @Override
        public void handle(final HttpExchange exchange) throws IOException {
            try (exchange) {
                final String path = exchange.getRequestURI().getPath();
                if (LIVE_PATH.equals(path)) {
                    handleLive(exchange);
                    return;
                }
                if (READY_PATH.equals(path)) {
                    handleReady(exchange);
                    return;
                }
                if (sourceKeyRoutes.handle(exchange)) {
                    return;
                }
                if (indexFromSourceRoutes.handle(exchange)) {
                    return;
                }
                write(exchange, 404, "{\"status\":\"NOT_FOUND\",\"reason\":\"route\"}");
            }
        }

        private static void handleLive(final HttpExchange exchange) throws IOException {
            if (!"GET".equals(exchange.getRequestMethod())) {
                write(exchange, 405, "{\"status\":\"METHOD_NOT_ALLOWED\",\"reason\":\"method\"}");
                return;
            }
            write(exchange, 200, "{\"status\":\"LIVE\",\"service\":\"egothor-document-server\"}");
        }

        private void handleReady(final HttpExchange exchange) throws IOException {
            if (!"GET".equals(exchange.getRequestMethod())) {
                write(exchange, 405, "{\"status\":\"METHOD_NOT_ALLOWED\",\"reason\":\"method\"}");
                return;
            }
            final DocumentServerVerificationReadinessReport report = readinessSupplier.get();
            final int status = report.ready() ? 200 : 503;
            write(exchange, status, readinessJson(report));
        }

        private static String readinessJson(final DocumentServerVerificationReadinessReport report) {
            final StringBuilder builder = new StringBuilder(384);
            builder.append('{');
            appendField(builder, "status", report.ready() ? "READY" : "NOT_READY");
            builder.append(',');
            appendField(builder, "state", report.state().name());
            builder.append(',');
            appendField(builder, "reason", report.reason().name());
            builder.append(',');
            appendField(builder, "sourceKind", report.sourceKind().name());
            builder.append(',');
            appendNumber(builder, "attemptCount", report.attemptCount());
            builder.append(',');
            appendNumber(builder, "nextRetryDelayMillis", report.nextRetryDelay().toMillis());
            if (!report.keyId().isEmpty()) {
                builder.append(',');
                appendField(builder, "kid", report.keyId());
            }
            if (!report.algorithm().isEmpty()) {
                builder.append(',');
                appendField(builder, "algorithm", report.algorithm());
            }
            if (!report.issuer().isEmpty()) {
                builder.append(',');
                appendField(builder, "issuer", report.issuer());
            }
            if (!report.audience().isEmpty()) {
                builder.append(',');
                appendField(builder, "audience", report.audience());
            }
            if (!report.publicKeyFingerprint().isEmpty()) {
                builder.append(',');
                appendField(builder, "publicKeyFingerprint", report.publicKeyFingerprint());
            }
            builder.append('}');
            return builder.toString();
        }

        private static void appendField(final StringBuilder builder, final String name, final String value) {
            builder.append('"').append(name).append("\":\"");
            appendJsonString(builder, value);
            builder.append('"');
        }

        private static void appendNumber(final StringBuilder builder, final String name, final long value) {
            builder.append('"').append(name).append("\":").append(value);
        }

        private static void appendJsonString(final StringBuilder builder, final String value) {
            for (int index = 0; index < value.length(); index++) {
                final char character = value.charAt(index);
                if (character == '"' || character == '\\') {
                    builder.append('\\').append(character);
                } else if (character >= 0x20 && character <= 0x7e) {
                    builder.append(character);
                } else {
                    builder.append("\\u");
                    final String hex = Integer.toHexString(character);
                    for (int padding = hex.length(); padding < 4; padding++) {
                        builder.append('0');
                    }
                    builder.append(hex);
                }
            }
        }

        private static void write(final HttpExchange exchange, final int status, final String json) throws IOException {
            final byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", CONTENT_TYPE);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        }
    }
}

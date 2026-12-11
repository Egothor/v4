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
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.term.TermHash;

final class DocumentServerIndexFromSourceHttpRoutes {

    static final int MAX_REQUEST_BODY_BYTES = 131_072;
    private static final int MAX_TOKEN_BYTES = 32_768;
    private static final String INDEX_CURRENT_PATH = "/v1/documents/source-key/index-current";
    private static final String MATERIALIZE_PATH = "/v1/documents/source-key/materialize-result";
    private static final String CONTENT_TYPE = "application/json; charset=utf-8";

    private final DocumentServerIndexFromSourceRuntime runtime;

    DocumentServerIndexFromSourceHttpRoutes(final DocumentServerIndexFromSourceRuntime runtime) {
        this.runtime = runtime;
    }

    boolean handle(final HttpExchange exchange) throws IOException {
        final String path = exchange.getRequestURI().getPath();
        if (INDEX_CURRENT_PATH.equals(path)) {
            handleIndexCurrent(exchange);
            return true;
        }
        if (MATERIALIZE_PATH.equals(path)) {
            handleMaterialize(exchange);
            return true;
        }
        return false;
    }

    private void handleIndexCurrent(final HttpExchange exchange) throws IOException {
        if (!post(exchange)) {
            return;
        }
        if (runtime == null) {
            write(exchange, 503, error("UNAVAILABLE", "index-from-source", requestId(exchange), correlationId(exchange)));
            return;
        }
        try {
            final Map<String, Object> object = body(exchange);
            final CapturingWriter writer = new CapturingWriter();
            final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult result = runtime.indexCurrent(
                    new DocumentServerIndexFromSourceRuntime.IndexCurrentRequest(
                            DocumentServerJson.requireString(object, "sourceKey", 16_384),
                            DocumentServerJson.requireString(object, "fileEntryId", 96),
                            DocumentServerJson.requireString(object, "documentKeyPolicyId", 128),
                            new TermHash(0L, 0L),
                            DocumentServerJson.requireString(object, "indexFieldName", 128)),
                    bearer(exchange),
                    requestId(exchange),
                    correlationId(exchange),
                    writer);
            write(exchange, statusCode(result), indexResultJson(result, writer.documentInput()));
        } catch (final SecurityException exception) {
            write(exchange, 401, error("DENIED", "authority", requestId(exchange), correlationId(exchange)));
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            write(exchange, 400, error("BAD_REQUEST", "request", requestId(exchange), correlationId(exchange)));
        }
    }

    private void handleMaterialize(final HttpExchange exchange) throws IOException {
        if (!post(exchange)) {
            return;
        }
        if (runtime == null) {
            write(exchange, 503, error("UNAVAILABLE", "materialization", requestId(exchange), correlationId(exchange)));
            return;
        }
        try {
            final Map<String, Object> object = body(exchange);
            final String domainId = DocumentServerJson.optionalString(object, "domainId", 128);
            if (domainId != null
                    && !DocumentServerIndexFromSourceRuntime.DEFAULT_DOCUMENT_STORE_DOMAIN.equals(domainId)) {
                write(exchange, 400, error("UNSUPPORTED", "domain", requestId(exchange), correlationId(exchange)));
                return;
            }
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = runtime.materializeToken(
                    new DocumentServerIndexFromSourceRuntime.MaterializationTokenRequest(
                            DocumentServerJson.requireString(object, "documentKeyPolicyId", 128),
                            DocumentServerJson.requireString(object, "materializationToken", 64),
                            new TermHash(
                                    DocumentServerJson.requireLong(object, "documentKeyHashHigh"),
                                    DocumentServerJson.requireLong(object, "documentKeyHashLow")),
                            DocumentServerJson.optionalString(object, "fileEntryId", 96)),
                    bearer(exchange),
                    requestId(exchange),
                    correlationId(exchange));
            write(exchange, materializationStatusCode(result), materializationJson(result));
        } catch (final SecurityException exception) {
            write(exchange, 401, error("DENIED", "authority", requestId(exchange), correlationId(exchange)));
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            write(exchange, 400, error("BAD_REQUEST", "request", requestId(exchange), correlationId(exchange)));
        }
    }

    private boolean post(final HttpExchange exchange) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            write(exchange, 405, error("METHOD_NOT_ALLOWED", "method", requestId(exchange), correlationId(exchange)));
            return false;
        }
        return true;
    }

    private static Map<String, Object> body(final HttpExchange exchange) throws IOException {
        final byte[] bytes = readBody(exchange, MAX_REQUEST_BODY_BYTES);
        return DocumentServerJson.parseObject(new String(bytes, StandardCharsets.UTF_8));
    }

    private static byte[] readBody(final HttpExchange exchange, final int maxBytes) throws IOException {
        try (InputStream input = exchange.getRequestBody()) {
            final byte[] bytes = input.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) {
                throw new IllegalArgumentException("Request body exceeds the supported bound.");
            }
            return bytes;
        }
    }

    private static String bearer(final HttpExchange exchange) {
        final String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new SecurityException("Bearer token is required.");
        }
        final String token = header.substring("Bearer ".length()).trim();
        if (token.isEmpty() || token.length() > MAX_TOKEN_BYTES) {
            throw new SecurityException("Bearer token is outside the supported bound.");
        }
        return token;
    }

    private static String requestId(final HttpExchange exchange) {
        return headerToken(exchange, "X-Request-Id", "request-unassigned");
    }

    private static String correlationId(final HttpExchange exchange) {
        return headerToken(exchange, "X-Correlation-Id", "correlation-unassigned");
    }

    private static String headerToken(
            final HttpExchange exchange,
            final String headerName,
            final String fallback) {
        final String value = exchange.getRequestHeaders().getFirst(headerName);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        final String trimmed = value.trim();
        if (trimmed.length() > 128) {
            return fallback;
        }
        for (int index = 0; index < trimmed.length(); index++) {
            if (Character.isISOControl(trimmed.charAt(index))) {
                return fallback;
            }
        }
        return trimmed;
    }

    static int statusCode(final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult result) {
        if ("SUCCEEDED".equals(result.status())) {
            return 200;
        }
        if ("AUDIT_UNAVAILABLE".equals(result.status())
                || "MAPPING_UNAVAILABLE".equals(result.reason())) {
            return 503;
        }
        if (!"NONE".equals(result.authorityReason())) {
            return 401;
        }
        if ("PAYLOAD_TOO_LARGE".equals(result.reason())) {
            return 413;
        }
        if ("SOURCE_MAPPING_CONFLICT".equals(result.reason())) {
            return 409;
        }
        if ("DENIED".equals(result.status())) {
            return 404;
        }
        return 422;
    }

    static int materializationStatusCode(
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result) {
        if ("MATERIALIZED".equals(result.status())) {
            return 200;
        }
        if ("AUDIT_UNAVAILABLE".equals(result.status())
                || "MAPPING_UNAVAILABLE".equals(result.reason())) {
            return 503;
        }
        if (!"NONE".equals(result.authorityReason())) {
            return 401;
        }
        return 404;
    }

    private static String indexResultJson(
            final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult result,
            final DocumentInput documentInput) {
        final StringBuilder builder = new StringBuilder(512);
        builder.append('{');
        field(builder, "status", result.status());
        field(builder, "reason", result.reason());
        field(builder, "authorityReason", result.authorityReason());
        field(builder, "authorizationReason", result.authorizationReason());
        field(builder, "targetIndexReason", result.targetIndexReason());
        field(builder, "requestId", result.requestId());
        field(builder, "correlationId", result.correlationId());
        if (result.indexed() && documentInput != null) {
            field(builder, "materializationToken", result.materializationToken());
            document(builder, documentInput);
        }
        builder.append('}');
        return builder.toString();
    }

    private static void document(final StringBuilder builder, final DocumentInput documentInput) {
        comma(builder);
        builder.append("\"document\":{");
        field(builder, "externalId", documentInput.externalId());
        final DocumentField field = documentInput.fields().get(0);
        final byte[] payload = field.value();
        field(builder, "indexFieldName", field.fieldName());
        field(builder, "payloadBase64", Base64.getEncoder().encodeToString(payload));
        comma(builder);
        builder.append("\"payloadBytes\":").append(payload.length).append('}');
    }

    private static String materializationJson(
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result) {
        final StringBuilder builder = new StringBuilder(768);
        builder.append('{');
        field(builder, "status", result.status());
        field(builder, "reason", result.reason());
        field(builder, "authorityReason", result.authorityReason());
        field(builder, "authorizationReason", result.authorizationReason());
        field(builder, "requestId", result.requestId());
        field(builder, "correlationId", result.correlationId());
        if (result.metadata() != null) {
            DocumentServerSourceKeyHttpRoutes.metadata(builder, result.metadata());
        }
        builder.append('}');
        return builder.toString();
    }

    private static String error(
            final String status,
            final String reason,
            final String requestId,
            final String correlationId) {
        return "{\"status\":\"" + DocumentServerJson.quote(status)
                + "\",\"reason\":\"" + DocumentServerJson.quote(reason)
                + "\",\"requestId\":\"" + DocumentServerJson.quote(requestId)
                + "\",\"correlationId\":\"" + DocumentServerJson.quote(correlationId) + "\"}";
    }

    private static void field(final StringBuilder builder, final String name, final String value) {
        comma(builder);
        builder.append('"').append(name).append("\":\"").append(DocumentServerJson.quote(value)).append('"');
    }

    private static void comma(final StringBuilder builder) {
        if (builder.length() > 1 && builder.charAt(builder.length() - 1) != '{') {
            builder.append(',');
        }
    }

    private static void write(final HttpExchange exchange, final int status, final String json) throws IOException {
        final byte[] bytes = Objects.requireNonNull(json, "json").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", CONTENT_TYPE);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static final class CapturingWriter implements DocumentServerIndexFromSourceRuntime.TargetIndexWriter {

        private DocumentInput documentInput;

        @Override
        public DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult index(final DocumentInput input) {
            this.documentInput = Objects.requireNonNull(input, "input");
            return DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.succeeded();
        }

        DocumentInput documentInput() {
            return documentInput;
        }
    }
}

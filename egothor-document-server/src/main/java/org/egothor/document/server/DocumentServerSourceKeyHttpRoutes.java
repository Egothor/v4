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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;

final class DocumentServerSourceKeyHttpRoutes {

    static final int MAX_REQUEST_BODY_BYTES = 131_072;
    private static final int MAX_TOKEN_BYTES = 32_768;
    private static final String STORE_PATH = "/v1/documents/source-key";
    private static final String CURRENT_PATH = "/v1/documents/source-key/current";
    private static final String VERSIONS_PATH = "/v1/documents/source-key/versions";
    private static final String HISTORICAL_PATH = "/v1/documents/source-key/versions/read";
    private static final String METADATA_PATH = "/v1/documents/source-key/metadata";
    private static final String SNIPPET_PATH = "/v1/documents/source-key/snippet";
    private static final String CONTENT_TYPE = "application/json; charset=utf-8";

    private final DocumentServerSourceKeyRuntime runtime;

    DocumentServerSourceKeyHttpRoutes(final DocumentServerSourceKeyRuntime runtime) {
        this.runtime = runtime;
    }

    boolean handle(final HttpExchange exchange) throws IOException {
        final String path = exchange.getRequestURI().getPath();
        if (STORE_PATH.equals(path)) {
            handleStore(exchange);
            return true;
        }
        if (CURRENT_PATH.equals(path)) {
            handleCurrent(exchange);
            return true;
        }
        if (VERSIONS_PATH.equals(path)) {
            handleVersions(exchange);
            return true;
        }
        if (HISTORICAL_PATH.equals(path)) {
            handleHistorical(exchange);
            return true;
        }
        if (METADATA_PATH.equals(path)) {
            handleMetadata(exchange);
            return true;
        }
        if (SNIPPET_PATH.equals(path)) {
            handleSnippet(exchange);
            return true;
        }
        return false;
    }

    private void handleStore(final HttpExchange exchange) throws IOException {
        if (!"PUT".equals(exchange.getRequestMethod()) && !"POST".equals(exchange.getRequestMethod())) {
            write(exchange, 405, error("METHOD_NOT_ALLOWED", "method", requestId(exchange), correlationId(exchange)));
            return;
        }
        if (runtime == null) {
            write(exchange, 503, error("UNAVAILABLE", "source-key-routes", requestId(exchange), correlationId(exchange)));
            return;
        }
        try {
            final Map<String, Object> object = body(exchange);
            final byte[] payload = decodePayload(DocumentServerJson.requireString(
                    object,
                    "payloadBase64",
                    MAX_REQUEST_BODY_BYTES));
            final DocumentServerSourceKeyRuntime.OperationResult result = runtime.store(
                    new DocumentServerSourceKeyRuntime.StoreRequest(
                            DocumentServerJson.requireString(object, "sourceKey", 16_384),
                            DocumentServerJson.requireString(object, "itemVersionId", 96),
                            DocumentServerJson.requireString(object, "fileEntryId", 96),
                            DocumentServerJson.requireString(object, "fileVersionId", 96),
                            payload),
                    bearer(exchange),
                    requestId(exchange),
                    correlationId(exchange));
            write(exchange, statusCode(result, 201, true), resultJson(result));
        } catch (final SecurityException exception) {
            write(exchange, 401, error("DENIED", "authority", requestId(exchange), correlationId(exchange)));
        } catch (final IllegalArgumentException exception) {
            write(exchange, 400, error("BAD_REQUEST", "request", requestId(exchange), correlationId(exchange)));
        }
    }

    private void handleCurrent(final HttpExchange exchange) throws IOException {
        if (!post(exchange)) {
            return;
        }
        if (runtime == null) {
            write(exchange, 503, error("UNAVAILABLE", "source-key-routes", requestId(exchange), correlationId(exchange)));
            return;
        }
        try {
            final Map<String, Object> object = body(exchange);
            final DocumentServerSourceKeyRuntime.OperationResult result = runtime.readCurrent(
                    new DocumentServerSourceKeyRuntime.CurrentReadRequest(
                            DocumentServerJson.requireString(object, "sourceKey", 16_384),
                            DocumentServerJson.requireString(object, "fileEntryId", 96)),
                    bearer(exchange),
                    requestId(exchange),
                    correlationId(exchange));
            write(exchange, statusCode(result, 200, false), resultJson(result));
        } catch (final SecurityException exception) {
            write(exchange, 401, error("DENIED", "authority", requestId(exchange), correlationId(exchange)));
        } catch (final IllegalArgumentException exception) {
            write(exchange, 400, error("BAD_REQUEST", "request", requestId(exchange), correlationId(exchange)));
        }
    }

    private void handleVersions(final HttpExchange exchange) throws IOException {
        if (!post(exchange)) {
            return;
        }
        if (runtime == null) {
            write(exchange, 503, error("UNAVAILABLE", "source-key-routes", requestId(exchange), correlationId(exchange)));
            return;
        }
        try {
            final Map<String, Object> object = body(exchange);
            final DocumentServerSourceKeyRuntime.OperationResult result = runtime.listVersions(
                    new DocumentServerSourceKeyRuntime.VersionListRequest(
                            DocumentServerJson.requireString(object, "sourceKey", 16_384)),
                    bearer(exchange),
                    requestId(exchange),
                    correlationId(exchange));
            write(exchange, statusCode(result, 200, false), resultJson(result));
        } catch (final SecurityException exception) {
            write(exchange, 401, error("DENIED", "authority", requestId(exchange), correlationId(exchange)));
        } catch (final IllegalArgumentException exception) {
            write(exchange, 400, error("BAD_REQUEST", "request", requestId(exchange), correlationId(exchange)));
        }
    }

    private void handleHistorical(final HttpExchange exchange) throws IOException {
        if (!post(exchange)) {
            return;
        }
        if (runtime == null) {
            write(exchange, 503, error("UNAVAILABLE", "source-key-routes", requestId(exchange), correlationId(exchange)));
            return;
        }
        try {
            final Map<String, Object> object = body(exchange);
            final DocumentServerSourceKeyRuntime.OperationResult result = runtime.readHistorical(
                    new DocumentServerSourceKeyRuntime.HistoricalReadRequest(
                            DocumentServerJson.requireString(object, "sourceKey", 16_384),
                            DocumentServerJson.requireString(object, "versionId", 96),
                            DocumentServerJson.requireString(object, "fileEntryId", 96)),
                    bearer(exchange),
                    requestId(exchange),
                    correlationId(exchange));
            write(exchange, statusCode(result, 200, false), resultJson(result));
        } catch (final SecurityException exception) {
            write(exchange, 401, error("DENIED", "authority", requestId(exchange), correlationId(exchange)));
        } catch (final IllegalArgumentException exception) {
            write(exchange, 400, error("BAD_REQUEST", "request", requestId(exchange), correlationId(exchange)));
        }
    }

    private void handleMetadata(final HttpExchange exchange) throws IOException {
        if (!post(exchange)) {
            return;
        }
        if (runtime == null) {
            write(exchange, 503, error("UNAVAILABLE", "source-key-routes", requestId(exchange), correlationId(exchange)));
            return;
        }
        try {
            final Map<String, Object> object = body(exchange);
            final DocumentServerSourceKeyRuntime.OperationResult result = runtime.readMetadata(
                    new DocumentServerSourceKeyRuntime.MetadataRequest(
                            DocumentServerJson.requireString(object, "sourceKey", 16_384)),
                    bearer(exchange),
                    requestId(exchange),
                    correlationId(exchange));
            write(exchange, statusCode(result, 200, false), resultJson(result));
        } catch (final SecurityException exception) {
            write(exchange, 401, error("DENIED", "authority", requestId(exchange), correlationId(exchange)));
        } catch (final IllegalArgumentException exception) {
            write(exchange, 400, error("BAD_REQUEST", "request", requestId(exchange), correlationId(exchange)));
        }
    }

    private void handleSnippet(final HttpExchange exchange) throws IOException {
        if (!post(exchange)) {
            return;
        }
        if (runtime == null) {
            write(exchange, 503, error("UNAVAILABLE", "source-key-routes", requestId(exchange), correlationId(exchange)));
            return;
        }
        try {
            final Map<String, Object> object = body(exchange);
            final List<String> selectedTokens = DocumentServerJson.optionalStringList(
                    object,
                    "selectedTokens",
                    128,
                    128);
            final DocumentServerSourceKeyRuntime.OperationResult result = runtime.snippet(
                    new DocumentServerSourceKeyRuntime.SnippetRouteRequest(
                            DocumentServerJson.requireString(object, "sourceKey", 16_384),
                            DocumentServerJson.requireString(object, "fileEntryId", 96),
                            selectedTokens),
                    bearer(exchange),
                    requestId(exchange),
                    correlationId(exchange));
            write(exchange, statusCode(result, 200, false), resultJson(result));
        } catch (final SecurityException exception) {
            write(exchange, 401, error("DENIED", "authority", requestId(exchange), correlationId(exchange)));
        } catch (final IllegalArgumentException exception) {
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

    private static byte[] decodePayload(final String encoded) {
        final byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(encoded);
        } catch (final IllegalArgumentException exception) {
            throw new IllegalArgumentException("Payload is not base64.", exception);
        }
        final String canonical = Base64.getEncoder().encodeToString(decoded);
        if (!canonical.equals(encoded)) {
            throw new IllegalArgumentException("Payload base64 is not canonical.");
        }
        return decoded;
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

    private static int statusCode(
            final DocumentServerSourceKeyRuntime.OperationResult result,
            final int successStatus,
            final boolean mutation) {
        if ("SUCCEEDED".equals(result.status())) {
            return successStatus;
        }
        if ("COMMITTED_WITH_AUDIT_WARNING".equals(result.status())) {
            return 202;
        }
        if ("AUDIT_UNAVAILABLE".equals(result.status())) {
            return 503;
        }
        if ("DENIED".equals(result.status()) && !"NONE".equals(result.authorityReason())) {
            return 401;
        }
        if ("DENIED".equals(result.status())) {
            return mutation ? 403 : 404;
        }
        if ("PAYLOAD_TOO_LARGE".equals(result.reason()) || "SNIPPET_TOKEN_LIMIT_EXCEEDED".equals(result.reason())) {
            return 413;
        }
        return 422;
    }

    private static String resultJson(final DocumentServerSourceKeyRuntime.OperationResult result) {
        final StringBuilder builder = new StringBuilder(1024);
        builder.append('{');
        field(builder, "status", result.status());
        field(builder, "reason", result.reason());
        field(builder, "authorityReason", result.authorityReason());
        field(builder, "authorizationReason", result.authorizationReason());
        field(builder, "requestId", result.requestId());
        field(builder, "correlationId", result.correlationId());
        if (result.payload().length > 0) {
            field(builder, "payloadBase64", Base64.getEncoder().encodeToString(result.payload()));
            number(builder, "payloadBytes", result.payload().length);
        }
        if (!result.versionIds().isEmpty()) {
            array(builder, "versionIds", result.versionIds());
            bool(builder, "truncated", result.truncated());
        }
        if (result.metadata() != null) {
            metadata(builder, result.metadata());
        }
        if (result.snippet() != null) {
            snippet(builder, result.snippet());
        }
        builder.append('}');
        return builder.toString();
    }

    static void metadata(
            final StringBuilder builder,
            final DocumentServerSourceKeyRuntime.Metadata metadata) {
        comma(builder);
        builder.append("\"metadata\":{");
        rawField(builder, "sourceKeyFingerprint", metadata.sourceKeyFingerprint());
        comma(builder);
        builder.append("\"rawPayloadRead\":").append(metadata.rawPayloadRead());
        resultCard(builder, metadata.resultCard());
        builder.append('}');
    }

    private static void resultCard(
            final StringBuilder builder,
            final DocumentServerSourceKeyRuntime.ResultCardMetadata metadata) {
        comma(builder);
        builder.append("\"resultCard\":{");
        resultCardField(builder, "title", metadata.title());
        resultCardField(builder, "url", metadata.url());
        resultCardField(builder, "displayUrl", metadata.displayUrl());
        resultCardField(builder, "storedAt", metadata.storedAt());
        resultCardField(builder, "contentType", metadata.contentType());
        resultCardField(builder, "sourceType", metadata.sourceType());
        resultCardField(builder, "description", metadata.description());
        field(builder, "snippetStatus", metadata.snippetStatus());
        field(builder, "snippetReason", metadata.snippetReason());
        resultCardField(builder, "snippetText", metadata.snippetText());
        builder.append('}');
    }

    private static void resultCardField(
            final StringBuilder builder,
            final String name,
            final DocumentServerSourceKeyRuntime.ResultCardField field) {
        comma(builder);
        builder.append('"').append(name).append("\":{");
        rawField(builder, "status", field.status());
        if (field.value() != null) {
            field(builder, "value", field.value());
        }
        builder.append('}');
    }

    private static void snippet(
            final StringBuilder builder,
            final DocumentServerSourceKeyRuntime.SnippetSummary snippet) {
        comma(builder);
        builder.append("\"snippet\":{");
        rawField(builder, "status", snippet.status());
        comma(builder);
        rawField(builder, "reason", snippet.reason());
        builder.append('}');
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
        rawField(builder, name, value);
    }

    private static void rawField(final StringBuilder builder, final String name, final String value) {
        builder.append('"').append(name).append("\":\"").append(DocumentServerJson.quote(value)).append('"');
    }

    private static void number(final StringBuilder builder, final String name, final long value) {
        comma(builder);
        builder.append('"').append(name).append("\":").append(value);
    }

    private static void bool(final StringBuilder builder, final String name, final boolean value) {
        comma(builder);
        builder.append('"').append(name).append("\":").append(value);
    }

    private static void array(final StringBuilder builder, final String name, final List<String> values) {
        comma(builder);
        builder.append('"').append(name).append("\":[");
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append('"').append(DocumentServerJson.quote(values.get(index))).append('"');
        }
        builder.append(']');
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
}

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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

final class HttpTransportRouter implements HttpHandler {

    private final Map<RouteKey, RouteRegistration> exactRoutes;
    private final List<RoutePattern> patterns;
    private final HttpTransportLimits limits;
    private final ActiveRequestRegistry activeRequests;

    HttpTransportRouter(
            final HttpTransportLimits limits,
            final ActiveRequestRegistry activeRequests) {
        this.exactRoutes = new LinkedHashMap<>();
        this.patterns = new ArrayList<>();
        this.limits = Objects.requireNonNull(limits, "limits");
        this.activeRequests = Objects.requireNonNull(activeRequests, "activeRequests");
    }

    void route(
            final String method,
            final String path,
            final HttpConcurrencyLimiter.HttpEndpointFamily family,
            final HttpTransportHandler handler) {
        exactRoutes.put(
                new RouteKey(method, path),
                new RouteRegistration(path, family, handler));
    }

    void routePattern(
            final String method,
            final String pathTemplate,
            final HttpConcurrencyLimiter.HttpEndpointFamily family,
            final HttpTransportHandler handler) {
        patterns.add(new RoutePattern(method, pathTemplate, family, handler));
    }

    @Override
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public void handle(final HttpExchange incoming) throws IOException {
        final HttpExchange exchange = new RequestScopedHttpExchange(incoming);
        final HttpRequestIdentity identity = requestIdentity(exchange);
        final String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        try (ActiveRequestRegistry.ActiveRequestHandle activeRequest = activeRequests.register(identity.requestId(), method)) {
            final String requestId = activeRequest.requestId();
            HttpTransportResponse response;
            try {
                if (!withinBodyLimit(exchange)) {
                    response = error(413, "BODY_TOO_LARGE", "Request body is too large.", identity, true);
                } else {
                    final String path = exchange.getRequestURI().getPath();
                    RouteRegistration registration = exactRoutes.get(new RouteKey(method, path));
                    if (registration == null) {
                        registration = patternHandler(method, path, exchange);
                    }
                    if (registration == null) {
                        activeRequests.unmatched(requestId);
                        response = error(404, "ROUTE_NOT_FOUND", "Route is not available.", identity, false);
                    } else {
                        activeRequests.route(requestId, registration.family, registration.routeIdentifier);
                        response = registration.handler.handle(exchange, identity);
                    }
                }
            } catch (final IllegalArgumentException exception) {
                response = error(400, "MALFORMED_REQUEST", "Request shape is invalid.", identity, false);
            } catch (final RuntimeException exception) {
                response = error(500, "INTERNAL_FAILURE", "Internal request processing failed.", identity, true);
            }
            activeRequests.state(requestId, ActiveRequestState.COMPLETING);
            write(exchange, response, identity);
        }
    }

    static HttpTransportResponse error(
            final int status,
            final String code,
            final String message,
            final HttpRequestIdentity identity,
            final boolean retryable) {
        final HttpErrorEnvelope envelope = new HttpErrorEnvelope(
                code,
                message,
                identity.requestId(),
                identity.correlationId(),
                retryable,
                List.of(code));
        return HttpTransportResponse.json(status, envelope.toJson());
    }

    private boolean withinBodyLimit(final HttpExchange exchange) {
        final String lengthHeader = exchange.getRequestHeaders().getFirst("Content-Length");
        if (lengthHeader == null || lengthHeader.isBlank()) {
            return true;
        }
        try {
            return Long.parseLong(lengthHeader) <= limits.maxRequestBodyBytes();
        } catch (final NumberFormatException exception) {
            return false;
        }
    }

    private HttpRequestIdentity requestIdentity(final HttpExchange exchange) {
        final String requestId = activeRequests.newRequestId();
        final String correlation = HttpTransportValidation.sanitizeCorrelationId(
                exchange.getRequestHeaders().getFirst("X-Correlation-Id"));
        return new HttpRequestIdentity(requestId, correlation);
    }

    private RouteRegistration patternHandler(
            final String method,
            final String path,
        final HttpExchange exchange) {
        for (final RoutePattern pattern : patterns) {
            if (pattern.method.equals(method)) {
                final RouteRegistration registration = pattern.match(path, exchange);
                if (registration != null) {
                    return registration;
                }
            }
        }
        return null;
    }

    private static void write(
            final HttpExchange exchange,
            final HttpTransportResponse response,
            final HttpRequestIdentity identity) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", response.contentType());
        exchange.getResponseHeaders().set("X-Request-Id", identity.requestId());
        if (!"none".equals(identity.correlationId())) {
            exchange.getResponseHeaders().set("X-Correlation-Id", identity.correlationId());
        }
        for (final Map.Entry<String, List<String>> header : response.headers().entrySet()) {
            for (final String value : header.getValue()) {
                exchange.getResponseHeaders().add(header.getKey(), value);
            }
        }
        final byte[] body = response.body();
        exchange.sendResponseHeaders(response.statusCode(), body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private record RouteKey(String method, String path) {

        RouteKey {
            method = HttpTransportValidation.safeToken(method, "method", 12);
            path = Objects.requireNonNull(path, "path");
        }
    }

    private static final class RouteRegistration {

        private final String routeIdentifier;
        private final HttpConcurrencyLimiter.HttpEndpointFamily family;
        private final HttpTransportHandler handler;

        RouteRegistration(
                final String routeIdentifier,
                final HttpConcurrencyLimiter.HttpEndpointFamily family,
                final HttpTransportHandler handler) {
            this.routeIdentifier = Objects.requireNonNull(routeIdentifier, "routeIdentifier");
            this.family = Objects.requireNonNull(family, "family");
            this.handler = Objects.requireNonNull(handler, "handler");
        }
    }

    private static final class RoutePattern {

        private final String method;
        private final String template;
        private final String prefix;
        private final String suffix;
        private final String variableName;
        private final RouteRegistration registration;

        RoutePattern(
                final String method,
                final String pathTemplate,
                final HttpConcurrencyLimiter.HttpEndpointFamily family,
                final HttpTransportHandler handler) {
            this.method = HttpTransportValidation.safeToken(method, "method", 12);
            this.template = Objects.requireNonNull(pathTemplate, "pathTemplate");
            final int marker = pathTemplate.indexOf('{');
            final int end = pathTemplate.indexOf('}', marker + 1);
            if (marker < 0 || end <= marker + 1 || pathTemplate.indexOf('{', marker + 1) >= 0) {
                throw new IllegalArgumentException("Route pattern must contain exactly one path variable.");
            }
            this.prefix = pathTemplate.substring(0, marker);
            this.suffix = pathTemplate.substring(end + 1);
            this.variableName = HttpTransportValidation.safeIdentifier(
                    pathTemplate.substring(marker + 1, end),
                    "pathVariable",
                    32);
            this.registration = new RouteRegistration(template, family, handler);
        }

        RouteRegistration match(final String path, final HttpExchange exchange) {
            if (!path.startsWith(prefix) || !path.endsWith(suffix)) {
                return null;
            }
            final String value = path.substring(prefix.length(), path.length() - suffix.length());
            if (value.isBlank() || value.contains("/")) {
                return null;
            }
            exchange.setAttribute(variableName, value);
            return registration;
        }
    }
}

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

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

record HttpTransportResponse(int statusCode, String contentType, byte[] body, Map<String, List<String>> headers) {

    static HttpTransportResponse json(final int statusCode, final String body) {
        return new HttpTransportResponse(
                statusCode,
                "application/json; charset=utf-8",
                Objects.requireNonNull(body, "body").getBytes(StandardCharsets.UTF_8),
                Map.of());
    }

    static HttpTransportResponse json(
            final int statusCode,
            final String body,
            final Map<String, List<String>> headers) {
        return new HttpTransportResponse(
                statusCode,
                "application/json; charset=utf-8",
                Objects.requireNonNull(body, "body").getBytes(StandardCharsets.UTF_8),
                headers);
    }

    static HttpTransportResponse noContent() {
        return new HttpTransportResponse(204, "application/octet-stream", new byte[0], Map.of());
    }

    HttpTransportResponse withHeader(final String name, final String value) {
        final LinkedHashMap<String, List<String>> next = new LinkedHashMap<>(headers);
        next.put(Objects.requireNonNull(name, "name"), List.of(Objects.requireNonNull(value, "value")));
        return new HttpTransportResponse(statusCode, contentType, body, next);
    }

    HttpTransportResponse {
        if (statusCode < 100 || statusCode > 599) {
            throw new IllegalArgumentException("statusCode must be an HTTP status code.");
        }
        contentType = Objects.requireNonNull(contentType, "contentType");
        body = body.clone();
        headers = copyHeaders(headers);
    }

    @Override
    public byte[] body() {
        return body.clone();
    }

    private static Map<String, List<String>> copyHeaders(final Map<String, List<String>> value) {
        final Map<String, List<String>> source = Objects.requireNonNull(value, "headers");
        final LinkedHashMap<String, List<String>> copy = new LinkedHashMap<>(source.size());
        for (final Map.Entry<String, List<String>> entry : source.entrySet()) {
            final String name = Objects.requireNonNull(entry.getKey(), "headerName");
            if (name.isBlank()) {
                throw new IllegalArgumentException("HTTP response header name must not be blank.");
            }
            copy.put(name, List.copyOf(Objects.requireNonNull(entry.getValue(), "headerValues")));
        }
        return Map.copyOf(copy);
    }
}

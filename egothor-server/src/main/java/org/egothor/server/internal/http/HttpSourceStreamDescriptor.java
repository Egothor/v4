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

import java.util.Map;
import java.util.Objects;
import java.util.Set;

record HttpSourceStreamDescriptor(
        String clientRecordId,
        String documentKey,
        String documentKeyStrategy,
        String sourceUrl,
        String displayUrl,
        String contentType,
        long contentLength,
        String lastModified,
        String descriptorJson) {

    private static final int MAX_DESCRIPTOR_JSON_BYTES = 16_384;
    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "clientRecordId",
            "documentKey",
            "documentKeyStrategy",
            "sourceUrl",
            "displayUrl",
            "contentType",
            "contentLength",
            "lastModified",
            "seedMetadata");

    HttpSourceStreamDescriptor {
        clientRecordId = HttpTransportValidation.safeIdentifier(clientRecordId, "clientRecordId", 128);
        documentKey = requireSafeDocumentKey(documentKey);
        documentKeyStrategy = HttpTransportValidation.safeToken(documentKeyStrategy, "documentKeyStrategy", 64);
        sourceUrl = requireSafeUrl(sourceUrl, "sourceUrl");
        displayUrl = displayUrl == null ? sourceUrl : requireSafeUrl(displayUrl, "displayUrl");
        contentType = contentType == null ? "" : requireSafeContentType(contentType);
        lastModified = lastModified == null ? "" : requireSafeInstantText(lastModified);
        descriptorJson = Objects.requireNonNull(descriptorJson, "descriptorJson");
        if (descriptorJson.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_DESCRIPTOR_JSON_BYTES) {
            throw new IllegalArgumentException("Source descriptor exceeds the descriptor byte limit.");
        }
        if (contentLength < 0L || contentLength > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Source content length is outside supported bounds.");
        }
    }

    static HttpSourceStreamDescriptor parse(final byte[] descriptorBytes, final long payloadLength) {
        if (descriptorBytes.length == 0 || descriptorBytes.length > MAX_DESCRIPTOR_JSON_BYTES) {
            throw new IllegalArgumentException("Source descriptor length is invalid.");
        }
        final String descriptorJson = new String(descriptorBytes, java.nio.charset.StandardCharsets.UTF_8);
        final Map<String, Object> object = HttpTransportJson.parseObject(descriptorJson);
        for (final String name : object.keySet()) {
            if (!ALLOWED_FIELDS.contains(name)) {
                throw new IllegalArgumentException("Source descriptor contains an unsupported field.");
            }
        }
        final String clientRecordId = HttpTransportJson.requireString(object, "clientRecordId", 128);
        final String documentKey = HttpTransportJson.requireString(object, "documentKey", 4_096);
        final String documentKeyStrategy = HttpTransportJson.requireString(object, "documentKeyStrategy", 64);
        final String sourceUrl = HttpTransportJson.requireString(object, "sourceUrl", 2_048);
        final String displayUrl = HttpTransportJson.optionalString(object, "displayUrl", 2_048);
        final String contentType = HttpTransportJson.optionalString(object, "contentType", 128);
        final String lastModified = HttpTransportJson.optionalString(object, "lastModified", 64);
        final long contentLength = HttpTransportJson.optionalLong(object, "contentLength", -1L);
        if (contentLength != payloadLength) {
            throw new IllegalArgumentException("Source descriptor content length does not match frame payload length.");
        }
        return new HttpSourceStreamDescriptor(
                clientRecordId,
                documentKey,
                documentKeyStrategy,
                sourceUrl,
                displayUrl,
                contentType,
                contentLength,
                lastModified,
                descriptorJson);
    }

    private static String requireSafeUrl(final String value, final String name) {
        final String text = Objects.requireNonNull(value, name);
        if (text.isBlank() || text.length() > 2_048 || text.indexOf('\u0000') >= 0) {
            throw new IllegalArgumentException("Source URL is invalid.");
        }
        final java.net.URI uri = java.net.URI.create(text);
        final String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("Source URL scheme is unsupported.");
        }
        if (uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Source URL fragments are not supported.");
        }
        return text;
    }

    private static String requireSafeContentType(final String value) {
        if (value.isBlank() || value.length() > 128 || value.indexOf('\u0000') >= 0) {
            throw new IllegalArgumentException("Content type is invalid.");
        }
        return value;
    }

    private static String requireSafeDocumentKey(final String value) {
        final String text = Objects.requireNonNull(value, "documentKey");
        if (text.isBlank()
                || text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 4_096
                || text.indexOf('\u0000') >= 0) {
            throw new IllegalArgumentException("Document key is invalid.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) < 0x20) {
                throw new IllegalArgumentException("Document key is invalid.");
            }
        }
        return text;
    }

    private static String requireSafeInstantText(final String value) {
        if (value.isBlank() || value.length() > 64 || value.indexOf('\u0000') >= 0) {
            throw new IllegalArgumentException("Last-modified value is invalid.");
        }
        java.time.Instant.parse(value);
        return value;
    }
}

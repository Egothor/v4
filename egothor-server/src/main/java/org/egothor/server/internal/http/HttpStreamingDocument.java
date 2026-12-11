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
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.server.internal.document.DocumentMutationField;

record HttpStreamingDocument(
        String externalId,
        String documentKey,
        List<DocumentMutationField> fields,
        DocumentMetadata metadata,
        int uncompressedBytes) {

    private static final int MAX_METADATA_PAYLOAD_BYTES = 65_536;

    @SuppressWarnings("PMD.NullAssignment")
    HttpStreamingDocument {
        externalId = HttpTransportValidation.safeIdentifier(externalId, "externalId", 128);
        String normalizedDocumentKey;
        if (documentKey == null) {
            normalizedDocumentKey = null;
        } else {
            normalizedDocumentKey = HttpTransportValidation.safeIdentifier(documentKey, "documentKey", 128);
        }
        documentKey = normalizedDocumentKey;
        fields = List.copyOf(fields);
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("Streaming document must contain at least one field.");
        }
        if (documentKey == null && metadata == null) {
            throw new IllegalArgumentException("Transport document must carry a document key, metadata, or both.");
        }
        if (uncompressedBytes < 1) {
            throw new IllegalArgumentException("Streaming document byte count must be positive.");
        }
    }

    static ParsedMetadata parseMetadata(final Map<String, Object> object) {
        final Object value = object.get("metadata");
        if (value == null) {
            return new ParsedMetadata(null, 0);
        }
        final Map<String, Object> metadata = HttpTransportJson.requireObject(value);
        final String format = HttpTransportJson.requireString(metadata, "format", 16);
        final String text = HttpTransportJson.requireString(metadata, "value", 65_536);
        if (!"UTF8".equals(format) || text.isBlank()) {
            throw new IllegalArgumentException("Document metadata is outside the supported transport contract.");
        }
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_METADATA_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("Document metadata is outside the supported transport contract.");
        }
        return new ParsedMetadata(DocumentMetadata.utf8(bytes), bytes.length);
    }

    record ParsedMetadata(DocumentMetadata metadata, int payloadBytes) {
    }
}

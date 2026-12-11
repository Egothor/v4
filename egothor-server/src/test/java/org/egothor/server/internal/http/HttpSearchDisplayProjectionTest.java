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
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.kernel.api.doc.DocumentMetadata;
import org.junit.jupiter.api.Test;

final class HttpSearchDisplayProjectionTest {

    @Test
    void projectsValidSearchResultMetadataAsSafeText() {
        final String json = HttpSearchDisplayProjection.project(DocumentMetadata.utf8(
                "{\"schema\":\"egothor.search-result.v1\","
                        + "\"url\":\"https://example.invalid/doc\","
                        + "\"title\":\"Safe title\","
                        + "\"description\":\"Safe description\","
                        + "\"source\":\"Safe source\","
                        + "\"modifiedAt\":\"2026-06-14T00:00:00Z\","
                        + "\"contentType\":\"text/html\"}")).toJson();

        assertTrue(json.contains("\"state\":\"AVAILABLE\""));
        assertTrue(json.contains("\"profile\":\"egothor.search-result.v1\""));
        assertTrue(json.contains("\"url\":\"https://example.invalid/doc\""));
        assertTrue(json.contains("\"title\":\"Safe title\""));
        assertFalse(json.contains("rawPayload"));
    }

    @Test
    void projectsLegacyProfileDiscriminatorAsV1Metadata() {
        final String json = HttpSearchDisplayProjection.project(DocumentMetadata.utf8(
                "{\"profile\":\"egothor.search-result.v1\","
                        + "\"url\":\"https://example.invalid/doc\","
                        + "\"title\":\"Legacy title\"}")).toJson();

        assertTrue(json.contains("\"state\":\"AVAILABLE\""));
        assertTrue(json.contains("\"profile\":\"egothor.search-result.v1\""));
        assertTrue(json.contains("\"title\":\"Legacy title\""));
    }

    @Test
    void projectsV2SearchResultEnvelopeAsSafeText() {
        final String json = HttpSearchDisplayProjection.project(DocumentMetadata.utf8(
                "{\"schema\":\"egothor.search-result.v2\","
                        + "\"source\":{\"url\":\"https://example.invalid/doc.odt\","
                        + "\"displayUrl\":\"https://example.invalid/doc.odt\","
                        + "\"contentType\":\"application/vnd.oasis.opendocument.text\","
                        + "\"sourceType\":\"ODT\","
                        + "\"lastModified\":\"2026-06-14T00:00:00Z\"},"
                        + "\"display\":{\"title\":\"V2 title\","
                        + "\"description\":\"V2 description\"},"
                        + "\"metadata\":{\"status\":\"AVAILABLE\",\"truncated\":false},"
                        + "\"extraction\":{\"status\":\"EXTRACTED\",\"sourceFormat\":\"ODT\"}}")).toJson();

        assertTrue(json.contains("\"state\":\"AVAILABLE\""));
        assertTrue(json.contains("\"profile\":\"egothor.search-result.v2\""));
        assertTrue(json.contains("\"url\":\"https://example.invalid/doc.odt\""));
        assertTrue(json.contains("\"title\":\"V2 title\""));
        assertTrue(json.contains("\"description\":\"V2 description\""));
        assertTrue(json.contains("\"source\":\"ODT\""));
        assertTrue(json.contains("\"contentType\":\"application/vnd.oasis.opendocument.text\""));
        assertFalse(json.contains("sourceBytes"));
    }

    @Test
    void rejectsUnsafeUrlsWithoutRejectingSafeTextFields() {
        final String json = HttpSearchDisplayProjection.project(DocumentMetadata.utf8(
                "{\"schema\":\"egothor.search-result.v1\","
                        + "\"url\":\"javascript:alert(1)\","
                        + "\"title\":\"Safe title\"}")).toJson();

        assertTrue(json.contains("\"state\":\"AVAILABLE\""));
        assertTrue(json.contains("\"title\":\"Safe title\""));
        assertTrue(json.contains("\"warnings\":[\"UNSAFE_URL_REJECTED\"]"));
        assertFalse(json.contains("javascript"));
    }

    @Test
    void malformedOrUnsupportedMetadataProducesClosedStatesOnly() {
        assertTrue(HttpSearchDisplayProjection.project(DocumentMetadata.utf8(
                "{\"schema\":\"egothor.search-result.v1\",\"title\":\"unsafe\\btitle\"}"))
                .toJson().contains("\"state\":\"MALFORMED\""));
        assertTrue(HttpSearchDisplayProjection.project(DocumentMetadata.utf8(
                "{\"schema\":\"egothor.search-result.v1\",\"title\":\"unsafe\\ftitle\"}"))
                .toJson().contains("\"state\":\"MALFORMED\""));
        assertTrue(HttpSearchDisplayProjection.project(DocumentMetadata.binary(new byte[] {1, 2, 3}))
                .toJson()
                .contains("\"state\":\"UNSUPPORTED_FORMAT\""));
        assertTrue(HttpSearchDisplayProjection.project(DocumentMetadata.utf8("{\"schema\":\"other\"}"))
                .toJson()
                .contains("\"state\":\"UNSUPPORTED_SCHEMA\""));
        assertTrue(HttpSearchDisplayProjection.project(DocumentMetadata.utf8("{\"schema\":\"egothor.search-result.v1\""))
                .toJson()
                .contains("\"state\":\"MALFORMED\""));
        assertFalse(HttpSearchDisplayProjection.project(DocumentMetadata.utf8(
                "{\"schema\":\"egothor.search-result.v1\",\"title\":\"" + "x".repeat(161) + "\"}"))
                .toJson()
                .contains("xxx"));
        assertTrue(HttpSearchDisplayProjection.project(DocumentMetadata.utf8(
                "{\"schema\":\"egothor.search-result.v2\",\"display\":{\"title\":\"" + "x".repeat(161) + "\"}}"))
                .toJson()
                .contains("\"state\":\"MALFORMED\""));
    }
}

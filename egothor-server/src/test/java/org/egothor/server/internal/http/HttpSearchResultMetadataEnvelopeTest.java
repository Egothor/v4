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

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.egothor.kernel.analysis.document.BaselineDocumentExtractors;
import org.egothor.kernel.analysis.document.DocumentByteSource;
import org.egothor.kernel.analysis.document.DocumentFormatExtractor;
import org.egothor.kernel.analysis.document.DocumentSourceDescriptor;
import org.egothor.kernel.analysis.document.DocumentSourceFormat;
import org.egothor.kernel.analysis.document.DocumentSourceKind;
import org.egothor.kernel.analysis.document.ExtractedFieldValue;
import org.egothor.kernel.analysis.document.ExtractedValueKind;
import org.egothor.kernel.analysis.document.ExtractionCancellation;
import org.egothor.kernel.analysis.document.ExtractionDiagnostics;
import org.egothor.kernel.analysis.document.ExtractionProvenance;
import org.egothor.kernel.analysis.document.ExtractionRequest;
import org.egothor.kernel.analysis.document.ExtractionResourceLimits;
import org.egothor.kernel.analysis.document.ExtractionResult;
import org.egothor.kernel.analysis.document.ExtractionStatus;
import org.junit.jupiter.api.Test;

final class HttpSearchResultMetadataEnvelopeTest {

    @Test
    void realBaselineExtractorsFeedV2MetadataForPdfDocAndDocx() throws Exception {
        assertRealExtractorMetadata(
                DocumentSourceFormat.PDF,
                "application/pdf",
                HttpDocumentSourceTestFixtures.pdf("PDF extractor metadata text"),
                "PDF extractor metadata text");
        assertRealExtractorMetadata(
                DocumentSourceFormat.DOC,
                "application/msword",
                HttpDocumentSourceTestFixtures.doc(),
                "Legacy DOC baseline fixture text.");
        assertRealExtractorMetadata(
                DocumentSourceFormat.DOCX,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                HttpDocumentSourceTestFixtures.docx("DOCX extractor metadata text"),
                "DOCX extractor metadata text");
    }

    @Test
    void createsBoundedV2MetadataForSelectedI21Formats() {
        for (final DocumentSourceFormat format : List.of(
                DocumentSourceFormat.PDF,
                DocumentSourceFormat.DOC,
                DocumentSourceFormat.DOCX,
                DocumentSourceFormat.ODT)) {
            final String metadata = HttpSearchResultMetadataEnvelope.rawSourceMetadata(
                    descriptor("https://docs.example.test/reports/Quarterly%20Plan."
                            + format.name().toLowerCase(Locale.ROOT)),
                    format,
                    extraction(format, "Quarterly plan title\nThis is a bounded description."));

            final Map<String, Object> object = HttpTransportJson.parseObject(metadata);
            final Map<String, Object> source = object(object, "source");
            final Map<String, Object> display = object(object, "display");
            final Map<String, Object> status = object(object, "metadata");
            final Map<String, Object> extraction = object(object, "extraction");

            assertEquals(HttpSearchResultMetadataEnvelope.SCHEMA, object.get("schema"));
            assertEquals(format.name(), source.get("sourceType"));
            assertEquals("application/octet-stream", source.get("contentType"));
            assertEquals("Quarterly plan title", display.get("title"));
            assertEquals("Quarterly plan title This is a bounded description.", display.get("description"));
            assertEquals("EXTRACTED_TEXT", display.get("titleSource"));
            assertEquals("EXTRACTED_TEXT", display.get("descriptionSource"));
            assertEquals("AVAILABLE", status.get("status"));
            assertEquals(Boolean.FALSE, status.get("truncated"));
            assertEquals(format.name(), extraction.get("sourceFormat"));
            assertFalse(metadata.contains("sourceDescriptor"));
            assertFalse(metadata.contains("seedMetadata"));
            assertFalse(metadata.contains("documentKey"));
        }
    }

    @Test
    void fallsBackFromSourceUrlWhenExtractedTitleIsBlank() {
        final String metadata = HttpSearchResultMetadataEnvelope.rawSourceMetadata(
                descriptor("https://docs.example.test/source/Quarterly_Report.odt"),
                DocumentSourceFormat.ODT,
                extraction(DocumentSourceFormat.ODT, " \n\t "));

        final Map<String, Object> display = object(HttpTransportJson.parseObject(metadata), "display");
        final Map<String, Object> status = object(HttpTransportJson.parseObject(metadata), "metadata");

        assertEquals("Quarterly Report", display.get("title"));
        assertEquals("SOURCE_URL", display.get("titleSource"));
        assertFalse(display.containsKey("description"));
        assertEquals("FALLBACK_ONLY", status.get("status"));
    }

    @Test
    void truncatesLongTitleAndDescriptionWithClosedFlags() {
        final String text = "x".repeat(500);
        final String metadata = HttpSearchResultMetadataEnvelope.rawSourceMetadata(
                descriptor("https://docs.example.test/source/long.odt"),
                DocumentSourceFormat.ODT,
                extraction(DocumentSourceFormat.ODT, text));

        final Map<String, Object> display = object(HttpTransportJson.parseObject(metadata), "display");
        final Map<String, Object> status = object(HttpTransportJson.parseObject(metadata), "metadata");

        assertEquals(160, ((String) display.get("title")).length());
        assertEquals(320, ((String) display.get("description")).length());
        assertEquals(Boolean.TRUE, status.get("truncated"));
        assertEquals(Boolean.TRUE, status.get("titleTruncated"));
        assertEquals(Boolean.TRUE, status.get("descriptionTruncated"));
        assertFalse(metadata.contains("x".repeat(321)));
    }

    private static HttpSourceStreamDescriptor descriptor(final String sourceUrl) {
        return new HttpSourceStreamDescriptor(
                "record-1",
                sourceUrl,
                "CANONICAL_PUBLIC_URL_UTF8_V1",
                sourceUrl,
                sourceUrl,
                "application/octet-stream",
                32L,
                "2026-06-07T12:00:00Z",
                "{}");
    }

    private static ExtractionResult extraction(
            final DocumentSourceFormat format,
            final String text) {
        final List<ExtractedFieldValue> values = List.of(new ExtractedFieldValue(
                "body",
                ExtractedValueKind.TEXT,
                text,
                false));
        return ExtractionResult.bounded(
                ExtractionStatus.EXTRACTED,
                values,
                new ExtractionProvenance(
                        "baseline",
                        "1",
                        "fingerprint",
                        format,
                        "i19-default-source-extraction",
                        "source-fingerprint",
                        values.size(),
                        0,
                        false,
                        false),
                ExtractionDiagnostics.empty(),
                ExtractionResourceLimits.defaults(),
                false,
                false);
    }

    private static void assertRealExtractorMetadata(
            final DocumentSourceFormat format,
            final String contentType,
            final byte[] bytes,
            final String expectedText) {
        final ExtractionResult result = extractor(format).extract(new ExtractionRequest(
                new DocumentSourceDescriptor(
                        DocumentSourceKind.SUPPLIED_BYTES,
                        format,
                        "record-" + format.name(),
                        bytes.length,
                        "i21-test-source-extraction"),
                DocumentByteSource.copyOf(bytes),
                ExtractionResourceLimits.defaults(),
                ExtractionCancellation.none()));
        assertEquals(ExtractionStatus.EXTRACTED, result.status());
        final String metadata = HttpSearchResultMetadataEnvelope.rawSourceMetadata(
                descriptor("https://docs.example.test/source." + format.name().toLowerCase(Locale.ROOT),
                        contentType,
                        bytes.length),
                format,
                result);
        final Map<String, Object> object = HttpTransportJson.parseObject(metadata);
        final Map<String, Object> source = object(object, "source");
        final Map<String, Object> display = object(object, "display");

        assertEquals(HttpSearchResultMetadataEnvelope.SCHEMA, object.get("schema"));
        assertEquals(format.name(), source.get("sourceType"));
        assertEquals(contentType, source.get("contentType"));
        assertEquals(expectedText, display.get("title"));
        assertEquals(expectedText, display.get("description"));
        assertFalse(metadata.contains("sourceDescriptor"));
        assertFalse(metadata.contains("seedMetadata"));
        assertFalse(metadata.contains("documentKey"));
    }

    private static DocumentFormatExtractor extractor(final DocumentSourceFormat format) {
        return switch (format) {
            case PDF -> BaselineDocumentExtractors.pdf();
            case DOC -> BaselineDocumentExtractors.doc();
            case DOCX -> BaselineDocumentExtractors.docx();
            case ODT -> BaselineDocumentExtractors.odt();
            case UNKNOWN -> throw new IllegalArgumentException("Unknown format has no baseline extractor.");
        };
    }

    private static HttpSourceStreamDescriptor descriptor(
            final String sourceUrl,
            final String contentType,
            final int contentLength) {
        return new HttpSourceStreamDescriptor(
                "record-1",
                sourceUrl,
                "CANONICAL_PUBLIC_URL_UTF8_V1",
                sourceUrl,
                sourceUrl,
                contentType,
                contentLength,
                "2026-06-07T12:00:00Z",
                "{}");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(
            final Map<String, Object> object,
            final String name) {
        return (Map<String, Object>) object.get(name);
    }
}

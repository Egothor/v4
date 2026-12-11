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

package org.egothor.kernel.analysis.markup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

final class XmlMarkupExtractorTest {

    @Test
    void extractsDirectTextCdataAndDropsUnmatchedText() {
        final XmlMarkupExtractor extractor = extractor(List.of(
                XmlMarkupFieldMapping.of("root.article.title", "title"),
                XmlMarkupFieldMapping.of("root.article.body", "body")));

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<root><article><title>Hello</title><body><![CDATA[Body text]]></body>"
                        + "<ignored>drop</ignored><!-- comment --><?pi ignored?></article></root>"));

        assertEquals("Hello", value(document, "title"));
        assertEquals("Body text", value(document, "body"));
        assertFalse(hasField(document, "ignored"));
    }

    @Test
    void extractsSubtreesAndOverlappingMappings() {
        final XmlMarkupExtractor extractor = extractor(List.of(
                XmlMarkupFieldMapping.of("root.tag1.subtag.**", "fieldA"),
                XmlMarkupFieldMapping.of("root.tag2.**", "fieldB"),
                XmlMarkupFieldMapping.of("root.**", "all_text")));

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<root><tag1><subtag><a>alpha</a><b>beta</b></subtag></tag1>"
                        + "<tag2><inner>gamma</inner></tag2></root>"));

        assertEquals("alpha beta", value(document, "fieldA"));
        assertEquals("gamma", value(document, "fieldB"));
        assertEquals("alpha beta gamma", value(document, "all_text"));
    }

    @Test
    void suppressesDuplicateMappingToSameFieldForOneTextEvent() {
        final XmlMarkupExtractor extractor = extractor(List.of(
                XmlMarkupFieldMapping.of("root.article.title", "title"),
                XmlMarkupFieldMapping.of("root.article.*", "title")));

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<root><article><title>Hello</title></article></root>"));

        assertEquals("Hello", value(document, "title"));
    }

    @Test
    void usesBoundarySafeWhitespace() {
        final XmlMarkupExtractor extractor = extractor(List.of(XmlMarkupFieldMapping.of("root.**", "all_text")));

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<root><a>alpha\nbeta</a><b>gamma</b><c>delta</c></root>"));

        assertEquals("alpha beta gamma delta", value(document, "all_text"));
    }

    @Test
    void enforcesResourceLimits() {
        final MarkupResourceLimits limits = new MarkupResourceLimits(128L, 12, 1, 32, 2, 4, 2, 0, 8);
        final XmlMarkupExtractionConfig config = new XmlMarkupExtractionConfig(
                List.of(XmlMarkupFieldMapping.of("root.**", "all_text")),
                XmlNamespacePolicy.IGNORE_NAMESPACES,
                XmlTextNodePolicy.TEXT_AND_CDATA,
                XmlWhitespacePolicy.BOUNDARY_SAFE,
                XmlUnmatchedTextPolicy.DROP_UNMATCHED,
                limits,
                4,
                4);
        final XmlMarkupExtractor extractor = new XmlMarkupExtractor(config);

        assertThrows(XmlMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<root><a><b><c>too deep</c></b></a></root>")));
        assertThrows(XmlMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<root><a>this text exceeds limit</a></root>")));
        assertThrows(XmlMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<root>" + "a".repeat(129) + "</root>")));
    }

    @Test
    void validatesMappingCountAndTargetFieldCount() {
        final MarkupResourceLimits limits = new MarkupResourceLimits(128L, 128, 1, 128, 8, 8, 2, 0, 8);

        assertThrows(IllegalArgumentException.class, () -> new XmlMarkupExtractionConfig(
                List.of(
                        XmlMarkupFieldMapping.of("root.a", "a"),
                        XmlMarkupFieldMapping.of("root.b", "b")),
                XmlNamespacePolicy.IGNORE_NAMESPACES,
                XmlTextNodePolicy.TEXT_AND_CDATA,
                XmlWhitespacePolicy.BOUNDARY_SAFE,
                XmlUnmatchedTextPolicy.DROP_UNMATCHED,
                limits,
                2,
                2));
        assertThrows(IllegalArgumentException.class, () -> new XmlMarkupExtractionConfig(
                List.of(XmlMarkupFieldMapping.of("root.a", "a"), XmlMarkupFieldMapping.of("root.b", "a")),
                XmlNamespacePolicy.IGNORE_NAMESPACES,
                XmlTextNodePolicy.TEXT_AND_CDATA,
                XmlWhitespacePolicy.BOUNDARY_SAFE,
                XmlUnmatchedTextPolicy.DROP_UNMATCHED,
                limits,
                1,
                2));
    }

    @Test
    void failsClosedForMalformedXmlAndUnsupportedMalformedPolicy() {
        final XmlMarkupExtractor extractor = extractor(List.of(XmlMarkupFieldMapping.of("root.**", "all_text")));
        final XmlMarkupExtractionException malformed = assertThrows(XmlMarkupExtractionException.class,
                () -> extractor.extract(new MarkupExtractionInput("fixture", "<root><a></root>")));
        assertEquals(MarkupDiagnosticCode.MALFORMED_INPUT, malformed.diagnostics().all().get(0).code());
        assertFalse(malformed.getMessage().contains("<root>"));
        assertEquals(null, malformed.getCause());

        final MarkupExtractionProfile degraded = new MarkupExtractionProfile(
                XmlMarkupExtractionConfig.EXTRACTOR_KIND,
                XmlMarkupExtractionConfig.EXTRACTOR_VERSION,
                extractor.config().resourceLimits(),
                MarkupMalformedInputPolicy.BOUNDED_DEGRADED,
                false,
                true,
                extractor.config().toMarkupExtractionProfile().options());
        assertThrows(XmlMarkupExtractionException.class,
                () -> extractor.extract(new MarkupExtractionInput("fixture", "<root/>"), degraded));
    }

    @Test
    void ignoresNamespacePrefixesByDefault() {
        final XmlMarkupExtractor extractor = extractor(List.of(XmlMarkupFieldMapping.of("root.article.title", "title")));

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<ns:root xmlns:ns=\"urn:test\"><ns:article><ns:title>Hello</ns:title></ns:article></ns:root>"));

        assertEquals("Hello", value(document, "title"));
    }

    @Test
    void rejectsDtdAndExternalEntityInputWithoutEmittingEntityContent() {
        final XmlMarkupExtractor extractor = extractor(List.of(XmlMarkupFieldMapping.of("root.**", "all_text")));

        final XmlMarkupExtractionException exception = assertThrows(XmlMarkupExtractionException.class,
                () -> extractor.extract(new MarkupExtractionInput(
                        "fixture",
                        "<!DOCTYPE root [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><root>&xxe;</root>")));

        assertEquals(MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT, exception.diagnostics().all().get(0).code());
        assertFalse(exception.getMessage().contains("passwd"));
        assertEquals(null, exception.getCause());
    }

    @Test
    void rejectsEntityReferenceEventsWithoutReturningPartialText() {
        final XmlMarkupExtractor extractor = extractor(List.of(XmlMarkupFieldMapping.of("root.**", "all_text")));

        final XmlMarkupExtractionException exception = assertThrows(XmlMarkupExtractionException.class,
                () -> extractor.extract(new MarkupExtractionInput("fixture", "<root>a&foo;b</root>")));

        assertEquals(MarkupDiagnosticSeverity.ERROR, exception.diagnostics().all().get(0).severity());
        assertFalse(exception.getMessage().contains("&foo;"));
    }

    private static XmlMarkupExtractor extractor(final List<XmlMarkupFieldMapping> mappings) {
        return new XmlMarkupExtractor(XmlMarkupExtractionConfig.defaults(mappings));
    }

    private static String value(final ExtractedMarkupDocument document, final String fieldName) {
        for (ExtractedMarkupValue value : document.values()) {
            if (value.fieldName().equals(fieldName)) {
                return value.text();
            }
        }
        throw new AssertionError("missing field: " + fieldName);
    }

    private static boolean hasField(final ExtractedMarkupDocument document, final String fieldName) {
        for (ExtractedMarkupValue value : document.values()) {
            if (value.fieldName().equals(fieldName)) {
                return true;
            }
        }
        return false;
    }
}

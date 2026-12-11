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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

final class MarkdownMarkupExtractorTest {

    @Test
    void extractsAtxSetextHeadingsAndParagraphsWithBoundarySpaces() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "# Title ###\n\nParagraph line\ncontinues here\n\nSecondary\n---\n"));

        assertEquals("Title Paragraph line continues here Secondary", value(document, "all_text"));
        assertEquals("Title Secondary", value(document, "heading"));
    }

    @Test
    void extractsUnorderedOrderedNestedListsAndContinuationText() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "- one\n  continuation\n  - nested\n1. ordered\n2) second ordered\n"));

        assertEquals("one continuation nested ordered second ordered", value(document, "all_text"));
        assertTrue(value(document, "all_text").contains("nested"));
    }

    @Test
    void extractsBlockquoteText() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "> quoted line\nordinary body\n"));

        assertEquals("quoted line ordinary body", value(document, "all_text"));
    }

    @Test
    void extractsFencedCodeAndDoesNotParseMarkdownInsideFence() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "```java\n# not heading\n[not a link](target)\n```\n~~~text\nsecond fence\n~~~\n"));

        assertEquals("# not heading [not a link](target) second fence", value(document, "code"));
        assertEquals("# not heading [not a link](target) second fence", value(document, "all_text"));
        assertFalse(hasField(document, "link_text"));
        assertFalse(hasField(document, "heading"));
    }

    @Test
    void extractsMermaidFenceAsSearchableCode() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "```mermaid\nflowchart TD\nA[Start] --> B[End]\n```\n"));

        assertEquals("flowchart TD A[Start] --> B[End]", value(document, "code"));
        assertEquals("flowchart TD A[Start] --> B[End]", value(document, "all_text"));
    }

    @Test
    void handlesUnterminatedFenceAccordingToMalformedPolicy() {
        final MarkdownMarkupExtractor degraded = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = degraded.extract(new MarkupExtractionInput(
                "fixture",
                "```text\nstill searchable\n"));

        assertEquals("still searchable", value(document, "code"));
        assertEquals(1, document.diagnostics().size());
        assertEquals(MarkupDiagnosticCode.MALFORMED_INPUT, document.diagnostics().all().get(0).code());

        final MarkdownMarkupExtractor strict = new MarkdownMarkupExtractor(strictConfig());
        assertThrows(MarkdownMarkupExtractionException.class, () -> strict.extract(new MarkupExtractionInput(
                "fixture",
                "```text\nstrict failure\n")));
    }

    @Test
    void extractsInlineCodeLinksImagesEmphasisAndPreservesPlaceholders() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "Use `FieldTermKey`, [read docs](docs/index.md), ![Logo Alt](logo.png), "
                        + "**strong text**, *emphasis*, and <path> placeholders.\n"
                        + "<img src=\"banner.png\" alt='Banner Alt' />\n"
                        + "Broken [visible](target text stays searchable.\n"));

        assertTrue(value(document, "all_text").contains("FieldTermKey"));
        assertTrue(value(document, "all_text").contains("read docs"));
        assertTrue(value(document, "all_text").contains("Logo Alt"));
        assertTrue(value(document, "all_text").contains("strong text"));
        assertTrue(value(document, "all_text").contains("<path> placeholders"));
        assertTrue(value(document, "all_text").contains("Banner Alt"));
        assertTrue(value(document, "all_text").contains("visible"));
        assertEquals("FieldTermKey", value(document, "code"));
        assertEquals("read docs", value(document, "link_text"));
        assertEquals("Logo Alt Banner Alt", value(document, "image_alt"));
    }

    @Test
    void rejectsOverLimitLinkAndImageSpansInsteadOfIndexingTargets() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(markdownLimitConfig(
                4_096L,
                32,
                4,
                4,
                64));

        assertThrows(MarkdownMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "[too long label](ok)\n")));
        assertThrows(MarkdownMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "[ok](target-too-long)\n")));
        assertThrows(MarkdownMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "![long alt](ok)\n")));
    }

    @Test
    void preservesNonImageHtmlLikePlaceholdersAndRejectsOnlyStandaloneImgAlt() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<image alt=\"not image\"> <img-placeholder alt=\"not image\"> "
                        + "<img data-alt=\"not alt\"> <path>\n"));

        assertFalse(hasField(document, "image_alt"));
        assertTrue(value(document, "all_text").contains("<image alt=\"not image\">"));
        assertTrue(value(document, "all_text").contains("<img-placeholder alt=\"not image\">"));
        assertTrue(value(document, "all_text").contains("data-alt=\"not alt\""));
        assertTrue(value(document, "all_text").contains("<path>"));
    }

    @Test
    void extractsPipeTableCellsAndIgnoresSeparatorAndHorizontalRule() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "| Command | Guide |\n"
                        + "|---|---|\n"
                        + "| `help` | [guide](getting-started.md) |\n"
                        + "---\n"));

        assertEquals("Command Guide help guide", value(document, "table"));
        assertEquals("help", value(document, "code"));
        assertEquals("guide", value(document, "link_text"));
        assertFalse(value(document, "all_text").contains("---"));
    }

    @Test
    void tableScanningDoesNotDoubleAccountFollowingBodyLine() {
        final String source = "| A | B |\n|---|---|\n| one | two |\nbody\n";
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(markdownLimitConfig(
                source.getBytes(StandardCharsets.UTF_8).length,
                128,
                64,
                64,
                128));

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput("fixture", source));

        assertEquals("A B one two", value(document, "table"));
        assertTrue(value(document, "all_text").contains("body"));
    }

    @Test
    void enforcesMarkdownSpecificResourceLimits() {
        final MarkupResourceLimits limits = new MarkupResourceLimits(256L, 256, 8, 256, 4, 16, 2, 2, 16);
        final MarkdownMarkupExtractionConfig config = new MarkdownMarkupExtractionConfig(
                "all_text",
                "heading",
                "code",
                "table",
                "link_text",
                "image_alt",
                true,
                true,
                true,
                true,
                true,
                true,
                limits,
                MarkupMalformedInputPolicy.BOUNDED_DEGRADED,
                16,
                2,
                8,
                8,
                16,
                32);
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(config);

        assertThrows(MarkdownMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "this line is longer than sixteen characters\n")));
        assertThrows(MarkdownMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "| a | b | c |\n|---|---|---|\n| 1 | 2 | 3 |\n")));
        assertThrows(MarkdownMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "```this-info-string-is-too-long\nx\n```\n")));
    }

    @Test
    void duplicateEnabledFieldNamesShareOneDeterministicAccumulator() {
        final MarkdownMarkupExtractionConfig config = new MarkdownMarkupExtractionConfig(
                "content",
                "content",
                "content",
                "content",
                "content",
                "content",
                true,
                true,
                true,
                true,
                true,
                true,
                MarkupResourceLimits.defaults(),
                MarkupMalformedInputPolicy.BOUNDED_DEGRADED,
                16_384,
                128,
                128,
                1_024,
                2_048,
                2_048);
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(config);

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "# Title\n\nUse `FieldTermKey` and [read docs](index.md).\n"));

        assertEquals(1, document.values().size());
        assertEquals("content", document.values().get(0).fieldName());
        assertEquals("Title Use FieldTermKey and read docs .", document.values().get(0).text());
    }

    @Test
    void configurationIdentityIsDeterministicAndOptionSensitive() {
        final MarkdownMarkupExtractionConfig left = MarkdownMarkupExtractionConfig.defaults();
        final MarkdownMarkupExtractionConfig right = MarkdownMarkupExtractionConfig.defaults();
        final MarkdownMarkupExtractionConfig changed = strictConfig();

        assertEquals(left.identityFingerprint(), right.identityFingerprint());
        assertNotEquals(left.identityFingerprint(), changed.identityFingerprint());
        assertTrue(left.toMarkupExtractionProfile().options().containsKey("markdown.config.fingerprint"));
    }

    @Test
    void corpusStyleFixturesRemainSearchable() {
        final MarkdownMarkupExtractor extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());
        final String source = "<img src=\"Ev4-banner.png\" width=\"100%\" alt=\"EGOTHORv4 logo\" />\n\n"
                + "# Guidance Examples documentation\n\n"
                + "New users should start with the onboarding path:\n\n"
                + "- [onboarding/index.md](onboarding/index.md)\n\n"
                + "```bash\n./gradlew --no-daemon :guidance-examples:run --args='help'\n```\n\n"
                + "| Command | Purpose |\n|---|---|\n| `help` | Show command availability |\n\n"
                + "```mermaid\nflowchart TD\nA[Caller] --> B[Index]\n```\n";

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput("fixture", source));

        assertTrue(value(document, "all_text").contains("EGOTHORv4 logo"));
        assertTrue(value(document, "heading").contains("Guidance Examples documentation"));
        assertTrue(value(document, "link_text").contains("onboarding/index.md"));
        assertTrue(value(document, "code").contains("./gradlew"));
        assertTrue(value(document, "code").contains("flowchart TD"));
        assertTrue(value(document, "table").contains("Command Purpose help Show command availability"));
    }

    private static MarkdownMarkupExtractionConfig strictConfig() {
        return new MarkdownMarkupExtractionConfig(
                "all_text",
                "heading",
                "code",
                "table",
                "link_text",
                "image_alt",
                true,
                true,
                true,
                true,
                true,
                true,
                MarkupResourceLimits.defaults(),
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                16_384,
                128,
                128,
                1_024,
                2_048,
                2_048);
    }

    private static MarkdownMarkupExtractionConfig markdownLimitConfig(
            final long maxInputBytes,
            final int maxLineChars,
            final int maxLinkLabelChars,
            final int maxLinkTargetChars,
            final int maxHtmlTagChars) {
        return new MarkdownMarkupExtractionConfig(
                "all_text",
                "heading",
                "code",
                "table",
                "link_text",
                "image_alt",
                true,
                true,
                true,
                true,
                true,
                true,
                new MarkupResourceLimits(maxInputBytes, 512, 8, 512, 8, 32, 8, 8, 64),
                MarkupMalformedInputPolicy.BOUNDED_DEGRADED,
                maxLineChars,
                8,
                32,
                maxLinkLabelChars,
                maxLinkTargetChars,
                maxHtmlTagChars);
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

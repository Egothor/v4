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

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class HtmlMarkupExtractorTest {

    @Test
    void extractsTitleHeadingsBodyContainersAndIgnoresCommentAndDoctype() {
        final ExtractedMarkupDocument document = extract("""
                <!doctype html><!-- ignored --><html><head><title>Example title</title></head>
                <body><header>Top</header><main><h1>Main heading</h1><h2>Sub heading</h2>
                <p>First paragraph<br>second line</p><div>Div text</div><section>Section text</section>
                <article>Article text</article><footer>Footer text</footer><nav>Navigation text</nav></main></body></html>
                """);

        assertEquals("Example title", value(document, "title"));
        assertEquals("Main heading Sub heading", value(document, "headings"));
        assertTrue(value(document, "body").contains("First paragraph second line"));
        assertTrue(value(document, "body").contains("Div text"));
        assertTrue(value(document, "body").contains("Navigation text"));
        assertFalse(value(document, "all_text").contains("ignored"));
        assertFalse(value(document, "all_text").contains("doctype"));
    }

    @Test
    void extractsListsAndTablesInDeterministicOrder() {
        final ExtractedMarkupDocument document = extract("""
                <ul><li>one<ol><li>nested</li></ol></li><li>two</li></ul>
                <table><caption>Cap</caption><thead><tr><th>H</th></tr></thead>
                <tbody><tr><td>A</td><td>B</td></tr></tbody></table>
                """);

        assertTrue(value(document, "body").contains("one nested two"));
        assertEquals("Cap H A B", value(document, "table"));
        assertTrue(value(document, "all_text").contains("one nested two"));
        assertTrue(value(document, "all_text").contains("Cap H A B"));
    }

    @Test
    void extractsLinksImageAltMetadataCodeAndNoscriptButNotTargetsOrTemplate() {
        final ExtractedMarkupDocument document = extract("""
                <head><meta name="description" content="Search description">
                <meta name="keywords" content="alpha, beta"></head>
                <a href="https://example.invalid/secret">visible link</a>
                <img src="/secret.png" alt="Logo alt">
                <pre>pre text</pre><code>inline code</code><noscript>No script body</noscript>
                <template>template hidden</template><script>alert('hidden')</script><style>.hidden{}</style>
                """);

        assertEquals("visible link", value(document, "links"));
        assertEquals("Logo alt", value(document, "image_alt"));
        assertEquals("Search description alpha, beta", value(document, "metadata"));
        assertEquals("pre text inline code", value(document, "code"));
        assertTrue(value(document, "body").contains("No script body"));
        assertFalse(value(document, "all_text").contains("https://example.invalid"));
        assertFalse(value(document, "all_text").contains("/secret.png"));
        assertFalse(value(document, "all_text").contains("template hidden"));
        assertFalse(value(document, "all_text").contains("alert"));
    }

    @Test
    void metadataCanBeDisabled() {
        final HtmlMarkupExtractionConfig defaults = HtmlMarkupExtractionConfig.defaults();
        final HtmlMarkupExtractionConfig config = new HtmlMarkupExtractionConfig(
                defaults.resourceLimits(),
                defaults.malformedInputPolicy(),
                defaults.zoneMappings(),
                false,
                false,
                defaults.charsetConflictPolicy(),
                defaults.defaultCharsetName(),
                defaults.maxTagNameChars(),
                defaults.maxTagChars(),
                defaults.maxAttributesPerTag(),
                defaults.maxAttributeNameChars(),
                defaults.maxAttributeValueChars(),
                defaults.maxEntityNameChars(),
                defaults.maxOpenElementDepth(),
                defaults.maxSkippedRawTextChars(),
                defaults.maxCharsetRestarts(),
                defaults.maxMetadataChars());
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(config);

        final ExtractedMarkupDocument document = extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<meta name=\"description\" content=\"hidden\"><p>body</p>"));

        assertFalse(hasField(document, "metadata"));
        assertEquals("body", value(document, "body"));
    }

    @Test
    void decodesNumericCoreAndCentralEuropeanEntities() {
        final ExtractedMarkupDocument document = extract("""
                <p>&#160;&#x41; &amp; &lt; &gt; &quot; &apos;
                &aacute; &Aacute; &ccaron; &Ccaron; &dcaron; &Dcaron; &ecaron; &Ecaron;
                &ncaron; &Ncaron; &rcaron; &Rcaron; &scaron; &Scaron; &tcaron; &Tcaron;
                &uacute; &Uacute; &uring; &Uring; &yacute; &Yacute; &zcaron; &Zcaron;
                &lcaron; &Lcaron; &lstrok; &Lstrok; &oacute; &Oacute; &auml; &Auml;
                &ouml; &Ouml; &uuml; &Uuml; &OElig; &oelig; &Dstrok; &dstrok;</p>
                """);

        final String body = value(document, "body");
        assertTrue(body.contains("A & < > \" '"));
        assertTrue(body.contains("á Á č Č ď Ď ě Ě"));
        assertTrue(body.contains("ň Ň ř Ř š Š ť Ť"));
        assertTrue(body.contains("ú Ú ů Ů ý Ý ž Ž"));
        assertTrue(body.contains("ľ Ľ ł Ł ó Ó ä Ä ö Ö ü Ü"));
        assertTrue(body.contains("Œ œ Đ đ"));
    }

    @Test
    void malformedRecoveryIsDefaultAndStrictModeFailsClosed() {
        final HtmlMarkupExtractor degraded = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());
        final ExtractedMarkupDocument document = degraded.extract(new MarkupExtractionInput(
                "fixture",
                "<div><p>visible</div><span broken=\"value><b>still visible"));

        assertTrue(value(document, "body").contains("visible"));
        assertFalse(document.diagnostics().isEmpty());

        final HtmlMarkupExtractor strict = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.strictDefaults());
        assertThrows(HtmlMarkupExtractionException.class, () -> strict.extract(new MarkupExtractionInput(
                "fixture",
                "<div><p>visible</div>")));
    }

    @Test
    void unclosedRawTextSectionsAreSkippedWithDiagnostic() {
        final ExtractedMarkupDocument document = extract("<p>before</p><script>ignored forever");

        assertEquals("before", value(document, "body"));
        assertFalse(document.diagnostics().isEmpty());
    }

    @Test
    void malformedTagLikeConstructsRecoverWithoutSwallowingVisibleText() {
        assertBodyContains("alpha < beta", "alpha", "beta");
        assertBodyContains("before <div after", "before", "after");
        assertBodyContains("before <span broken text after", "before", "broken text after");
        assertBodyContains("<p>Hello</q>World", "Hello", "World");
        assertBodyContains("<p>Hello<div>World", "Hello", "World");
    }

    @Test
    void brokenQuotedAttributeRecoversBeforeFollowingNormalText() {
        final ExtractedMarkupDocument document = extract("<img alt=\"Broken alt><p>After</p>");

        assertEquals("After", value(document, "body"));
        assertFalse(hasField(document, "image_alt"));
        assertFalse(document.diagnostics().isEmpty());
    }

    @Test
    void quotedAttributeLessThanAndGreaterThanSignsDoNotCorruptLinkStructure() {
        final ExtractedMarkupDocument lessThanDocument = extract("<a title=\"x<y\">Label</a>");
        final ExtractedMarkupDocument greaterThanDocument = extract("<a href=\"x>y\">Label</a>");

        assertEquals("Label", value(lessThanDocument, "links"));
        assertEquals("Label", value(greaterThanDocument, "links"));
        assertFalse(value(greaterThanDocument, "all_text").contains("x>y"));
    }

    @Test
    void unclosedCommentIsRecoveredAsSearchablePlaceholderText() {
        final ExtractedMarkupDocument document = extract("before <!-- unfinished comment after");

        assertTrue(value(document, "body").contains("before"));
        assertTrue(value(document, "body").contains("unfinished comment after"));
        assertFalse(document.diagnostics().isEmpty());
    }

    @Test
    void closedScriptWithTagLikeContentIsSkippedAndAfterTextSurvives() {
        final ExtractedMarkupDocument document = extract("before <script>if (a < b && c > d) {}</script> after");

        final String body = value(document, "body");
        assertTrue(body.contains("before"));
        assertTrue(body.contains("after"));
        assertFalse(body.contains("alert"));
        assertFalse(body.contains("if"));
    }

    @Test
    void unknownPlaceholdersRemainSearchableText() {
        final ExtractedMarkupDocument placeholderDocument = extract("Use <path> and <NAME> here");
        final ExtractedMarkupDocument malformedPlaceholderDocument = extract("Use <path and then continue");

        assertTrue(value(placeholderDocument, "body").contains("path"));
        assertTrue(value(placeholderDocument, "body").contains("NAME"));
        assertTrue(value(malformedPlaceholderDocument, "body").contains("Use"));
        assertTrue(value(malformedPlaceholderDocument, "body").contains("path and then continue"));
        assertFalse(malformedPlaceholderDocument.diagnostics().isEmpty());
    }

    @Test
    void byteInputSupportsUtf8Windows1250Cp852AndIso88592() {
        assertTrue(value(extractBytes("<p>Příliš žluťoučký kůň</p>".getBytes(StandardCharsets.UTF_8)), "body")
                .contains("Příliš žluťoučký kůň"));
        assertTrue(value(extractBytes(htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250"))), "body")
                .contains("Příliš žluťoučký kůň"));
        assertTrue(value(extractBytes(htmlWithMeta("IBM852").getBytes(Charset.forName("IBM852"))), "body")
                .contains("Příliš žluťoučký kůň"));
        assertTrue(value(extractBytes(htmlWithMeta("ISO-8859-2").getBytes(Charset.forName("ISO-8859-2"))), "body")
                .contains("Příliš žluťoučký kůň"));
    }

    @Test
    void htmlMetaCharsetDifferentFromHintTriggersRestartWhenAllowed() {
        final byte[] bytes = htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250"));
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                bytes,
                StandardCharsets.UTF_8));

        assertTrue(value(document, "body").contains("Příliš žluťoučký kůň"));
    }

    @Test
    void metadataContentAndNonMetaElementsDoNotDeclareCharset() {
        final String html = """
                <metadata charset="windows-1250">not a meta tag</metadata>
                <meta name="description" content="charset=windows-1250">
                <p>Příliš žluťoučký kůň</p>
                """;
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                html.getBytes(StandardCharsets.UTF_8)));

        assertTrue(value(document, "body").contains("Příliš žluťoučký kůň"));
        assertEquals("charset=windows-1250", value(document, "metadata"));
    }

    @Test
    void httpEquivContentTypeDeclaresCharset() {
        final String html = """
                <meta http-equiv="content-type" content="text/html; charset=windows-1250">
                <p>Příliš žluťoučký kůň</p>
                """;
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                html.getBytes(Charset.forName("windows-1250")),
                StandardCharsets.UTF_8));

        assertTrue(value(document, "body").contains("Příliš žluťoučký kůň"));
    }

    @Test
    void quotedAttributeGreaterThanSignsDoNotLeakTargets() {
        final ExtractedMarkupDocument document = extract("""
                <a href="https://example.invalid/a>b">visible link</a>
                <img src="/secret>a.png" alt="Logo > alt">
                <meta name="description" content="Search > description">
                <p>body</p>
                """);

        assertEquals("visible link", value(document, "links"));
        assertEquals("Logo > alt", value(document, "image_alt"));
        assertEquals("Search > description", value(document, "metadata"));
        assertFalse(value(document, "all_text").contains("https://example.invalid"));
        assertFalse(value(document, "all_text").contains("/secret"));
    }

    @Test
    void pathByteSourceSupportsUtf8Windows1250AndRestart(@TempDir final Path tempDir) throws IOException {
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());
        final Path utf8Path = tempDir.resolve("utf8.html");
        final Path windows1250Path = tempDir.resolve("windows1250.html");
        Files.writeString(utf8Path, "<p>Příliš žluťoučký kůň</p>", StandardCharsets.UTF_8);
        Files.write(windows1250Path, htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250")));

        final ExtractedMarkupDocument utf8Document = extractor.extract(HtmlMarkupByteSource.restartablePath(
                "utf8-fixture",
                utf8Path));
        final ExtractedMarkupDocument restartedDocument = extractor.extract(HtmlMarkupByteSource.restartablePath(
                "windows-fixture",
                windows1250Path,
                StandardCharsets.UTF_8));

        assertTrue(value(utf8Document, "body").contains("Příliš žluťoučký kůň"));
        assertTrue(value(restartedDocument, "body").contains("Příliš žluťoučký kůň"));
    }

    @Test
    void generatedParserTechnologyIsExposedForBoundaryTests() {
        assertTrue(HtmlMarkupExtractor.parserTechnology().contains("ANTLR"));
        assertTrue(HtmlMarkupExtractor.parserTechnology().contains("4.9.3"));
        assertTrue(HtmlMarkupExtractor.parserTechnology().contains("src/main/antlr/HtmlBaselineLexer.g4"));
        assertTrue(HtmlMarkupExtractor.parserTechnology().contains("src/main/antlr/HtmlBaselineParser.g4"));
        assertTrue(HtmlMarkupExtractor.parserTechnology().contains("org.antlr:antlr4-runtime"));
    }

    @Test
    void strictByteInputSniffsAsciiCompatibleMetaBeforeDecoding() {
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.strictDefaults());

        assertTrue(value(extractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250")))), "body")
                .contains("Příliš žluťoučký kůň"));
        assertTrue(value(extractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                htmlWithMeta("IBM852").getBytes(Charset.forName("IBM852")))), "body")
                .contains("Příliš žluťoučký kůň"));
        assertTrue(value(extractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                htmlWithMeta("ISO-8859-2").getBytes(Charset.forName("ISO-8859-2")))), "body")
                .contains("Příliš žluťoučký kůň"));
    }

    @Test
    void utf8BomRemainsAuthoritativeWhenMetaOrBestScoreConflict() {
        final byte[] bytes = withUtf8Bom("<meta charset=\"windows-1250\"><p>Příliš žluťoučký kůň</p>"
                .getBytes(StandardCharsets.UTF_8));
        final HtmlMarkupExtractor declaredExtractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());
        final HtmlMarkupExtractor bestScoreExtractor = new HtmlMarkupExtractor(configWith(
                HtmlCharsetConflictPolicy.PREFER_BEST_SCORE,
                3));

        final ExtractedMarkupDocument declaredDocument = declaredExtractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                bytes));
        final ExtractedMarkupDocument bestScoreDocument = bestScoreExtractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                bytes));

        assertTrue(value(declaredDocument, "body").contains("Příliš žluťoučký kůň"));
        assertFalse(declaredDocument.diagnostics().isEmpty());
        assertTrue(value(bestScoreDocument, "body").contains("Příliš žluťoučký kůň"));
    }

    @Test
    void bestScorePolicyCanOverrideConflictingExternalHint() {
        final String html = "<p>Příliš žluťoučký kůň</p>";
        final byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        final HtmlMarkupExtractor defaultExtractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());
        final HtmlMarkupExtractor bestScoreExtractor = new HtmlMarkupExtractor(configWith(
                HtmlCharsetConflictPolicy.PREFER_BEST_SCORE,
                3));

        final ExtractedMarkupDocument defaultDocument = defaultExtractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                bytes,
                Charset.forName("windows-1250")));
        final ExtractedMarkupDocument bestScoreDocument = bestScoreExtractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                bytes,
                Charset.forName("windows-1250")));

        assertFalse(value(defaultDocument, "body").contains("Příliš žluťoučký kůň"));
        assertTrue(value(bestScoreDocument, "body").contains("Příliš žluťoučký kůň"));
    }

    @Test
    void charsetRestartLimitStopsRetryAndReportsDiagnostic() {
        final byte[] bytes = htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250"));
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(configWith(
                HtmlCharsetConflictPolicy.PREFER_DECLARED_CHARSET,
                0));

        final ExtractedMarkupDocument document = extractor.extract(HtmlMarkupByteInput.restartable(
                "fixture",
                bytes,
                StandardCharsets.UTF_8));

        assertFalse(value(document, "body").contains("Příliš žluťoučký kůň"));
        assertFalse(document.diagnostics().isEmpty());
    }

    @Test
    void nonRestartableByteInputStaysSinglePassAndReportsDiagnostic() {
        final byte[] bytes = htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250"));
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());

        final ExtractedMarkupDocument document = extractor.extract(HtmlMarkupByteInput.singlePass(
                "fixture",
                bytes,
                StandardCharsets.UTF_8));

        assertFalse(value(document, "body").contains("Příliš žluťoučký kůň"));
        assertFalse(document.diagnostics().isEmpty());
    }

    @Test
    void unquotedSelfClosingMetaCharsetIsRecognized() {
        final byte[] bytes = "<meta charset=windows-1250/><p>Příliš žluťoučký kůň</p>"
                .getBytes(Charset.forName("windows-1250"));
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.strictDefaults());

        final ExtractedMarkupDocument document = extractor.extract(HtmlMarkupByteInput.restartable("fixture", bytes));

        assertTrue(value(document, "body").contains("Příliš žluťoučký kůň"));
    }

    @Test
    void customMappingCanRedirectAndDisableZones() {
        final HtmlMarkupExtractionConfig defaults = HtmlMarkupExtractionConfig.defaults();
        final HtmlMarkupExtractionConfig config = new HtmlMarkupExtractionConfig(
                defaults.resourceLimits(),
                defaults.malformedInputPolicy(),
                List.of(new HtmlZoneFieldMapping(MarkupZoneKind.HEADING, List.of("headline"))),
                defaults.includeMetaDescription(),
                defaults.includeMetaKeywords(),
                defaults.charsetConflictPolicy(),
                defaults.defaultCharsetName(),
                defaults.maxTagNameChars(),
                defaults.maxTagChars(),
                defaults.maxAttributesPerTag(),
                defaults.maxAttributeNameChars(),
                defaults.maxAttributeValueChars(),
                defaults.maxEntityNameChars(),
                defaults.maxOpenElementDepth(),
                defaults.maxSkippedRawTextChars(),
                defaults.maxCharsetRestarts(),
                defaults.maxMetadataChars());

        final ExtractedMarkupDocument document = new HtmlMarkupExtractor(config).extract(new MarkupExtractionInput(
                "fixture",
                "<h1>Heading</h1><p>Body</p>"));

        assertEquals("Heading", value(document, "headline"));
        assertFalse(hasField(document, "body"));
        assertFalse(hasField(document, "all_text"));
    }

    @Test
    void zoneMappingsAffectProfileIdentityAndProfileValidation() {
        final HtmlMarkupExtractionConfig defaults = HtmlMarkupExtractionConfig.defaults();
        final HtmlMarkupExtractionConfig redirected = configWithMappings(List.of(new HtmlZoneFieldMapping(
                MarkupZoneKind.HEADING,
                List.of("headline"))));
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(defaults);

        assertNotEquals(defaults.profile().identityFingerprint(), redirected.profile().identityFingerprint());
        assertThrows(HtmlMarkupExtractionException.class, () -> extractor.extract(
                new MarkupExtractionInput("fixture", "<h1>Heading</h1>"),
                redirected.profile()));
    }

    private static HtmlMarkupExtractionConfig configWithMappings(final List<HtmlZoneFieldMapping> mappings) {
        final HtmlMarkupExtractionConfig defaults = HtmlMarkupExtractionConfig.defaults();
        return new HtmlMarkupExtractionConfig(
                defaults.resourceLimits(),
                defaults.malformedInputPolicy(),
                mappings,
                defaults.includeMetaDescription(),
                defaults.includeMetaKeywords(),
                defaults.charsetConflictPolicy(),
                defaults.defaultCharsetName(),
                defaults.maxTagNameChars(),
                defaults.maxTagChars(),
                defaults.maxAttributesPerTag(),
                defaults.maxAttributeNameChars(),
                defaults.maxAttributeValueChars(),
                defaults.maxEntityNameChars(),
                defaults.maxOpenElementDepth(),
                defaults.maxSkippedRawTextChars(),
                defaults.maxCharsetRestarts(),
                defaults.maxMetadataChars());
    }

    @Test
    void resourceLimitsFailClosed() {
        final MarkupResourceLimits limits = new MarkupResourceLimits(128L, 128, 8, 128, 2, 16, 2, 2, 16);
        final HtmlMarkupExtractionConfig config = new HtmlMarkupExtractionConfig(
                limits,
                MarkupMalformedInputPolicy.BOUNDED_DEGRADED,
                HtmlZoneFieldMapping.defaults(),
                true,
                true,
                HtmlCharsetConflictPolicy.PREFER_DECLARED_CHARSET,
                "UTF-8",
                4,
                24,
                1,
                8,
                8,
                4,
                2,
                16,
                1,
                16);
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(config);

        assertThrows(HtmlMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<toolongtagname>x</toolongtagname>")));
        assertThrows(HtmlMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<p a=\"1\" b=\"2\">x</p>")));
        assertThrows(HtmlMarkupExtractionException.class, () -> extractor.extract(new MarkupExtractionInput(
                "fixture",
                "<p>&thisentityistoolong;</p>")));
    }

    @Test
    void mismatchedRecoveryDoesNotLeakDiscardedZoneState() {
        final ExtractedMarkupDocument codeDocument = extract("<a><code>coded</a> body");
        final ExtractedMarkupDocument tableDocument = extract("<table><tr><td>cell</table> body");
        final ExtractedMarkupDocument titleDocument = extract("<title><h1>title</title> body");

        assertEquals("coded", value(codeDocument, "links"));
        assertEquals("body", value(codeDocument, "body"));
        assertEquals("cell", value(tableDocument, "table"));
        assertTrue(value(tableDocument, "body").contains("body"));
        assertTrue(value(titleDocument, "body").contains("body"));
    }

    @Test
    void resultAndConfigCollectionsAreImmutableAndInputsDefensivelyCopied() {
        final HtmlMarkupExtractionConfig config = HtmlMarkupExtractionConfig.defaults();
        assertThrows(UnsupportedOperationException.class, () -> config.zoneMappings().clear());
        assertThrows(IllegalArgumentException.class, () -> HtmlMarkupByteInput.restartable(
                "fixture",
                new byte[] {1, 2},
                1L));

        final byte[] bytes = "<p>body</p>".getBytes(StandardCharsets.UTF_8);
        final HtmlMarkupByteInput input = HtmlMarkupByteInput.restartable("fixture", bytes);
        bytes[3] = 'x';
        final HtmlMarkupExtractor extractor = new HtmlMarkupExtractor(config);
        final ExtractedMarkupDocument document = extractor.extract(input);

        assertEquals("body", value(document, "body"));
        assertThrows(UnsupportedOperationException.class, () -> document.values().clear());
        assertThrows(UnsupportedOperationException.class, () -> document.diagnostics().all().clear());
    }

    private static ExtractedMarkupDocument extract(final String html) {
        return new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults())
                .extract(new MarkupExtractionInput("fixture", html));
    }

    private static ExtractedMarkupDocument extractBytes(final byte[] bytes) {
        return new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults())
                .extract(HtmlMarkupByteInput.restartable("fixture", bytes));
    }

    private static void assertBodyContains(final String html, final String first, final String second) {
        final ExtractedMarkupDocument document = extract(html);
        final String body = value(document, "body");
        assertTrue(body.contains(first));
        assertTrue(body.contains(second));
    }

    private static String htmlWithMeta(final String charsetName) {
        return "<meta charset=\"" + charsetName + "\"><p>Příliš žluťoučký kůň</p>";
    }

    private static byte[] withUtf8Bom(final byte[] source) {
        final byte[] bytes = new byte[source.length + 3];
        bytes[0] = (byte) 0xef;
        bytes[1] = (byte) 0xbb;
        bytes[2] = (byte) 0xbf;
        System.arraycopy(source, 0, bytes, 3, source.length);
        return bytes;
    }

    private static HtmlMarkupExtractionConfig configWith(
            final HtmlCharsetConflictPolicy charsetConflictPolicy,
            final int maxCharsetRestarts) {
        final HtmlMarkupExtractionConfig defaults = HtmlMarkupExtractionConfig.defaults();
        return new HtmlMarkupExtractionConfig(
                defaults.resourceLimits(),
                defaults.malformedInputPolicy(),
                defaults.zoneMappings(),
                defaults.includeMetaDescription(),
                defaults.includeMetaKeywords(),
                charsetConflictPolicy,
                defaults.defaultCharsetName(),
                defaults.maxTagNameChars(),
                defaults.maxTagChars(),
                defaults.maxAttributesPerTag(),
                defaults.maxAttributeNameChars(),
                defaults.maxAttributeValueChars(),
                defaults.maxEntityNameChars(),
                defaults.maxOpenElementDepth(),
                defaults.maxSkippedRawTextChars(),
                maxCharsetRestarts,
                defaults.maxMetadataChars());
    }

    private static String value(final ExtractedMarkupDocument document, final String fieldName) {
        for (ExtractedMarkupValue value : document.values()) {
            if (value.fieldName().equals(fieldName)) {
                return value.text();
            }
        }
        throw new AssertionError("Missing field: " + fieldName + " in " + document.values());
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

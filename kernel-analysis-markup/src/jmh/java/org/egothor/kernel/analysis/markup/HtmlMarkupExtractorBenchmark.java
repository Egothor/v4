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

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH source coverage for the Epsilon E2h HTML baseline extractor.
 *
 * <p>These benchmarks cover representative decoded and byte-input extraction shapes, malformed
 * recovery, entity-heavy text, raw-section skipping, and the charset restart path. They are source
 * coverage for future performance analysis only and are not production qualification,
 * release-readiness evidence, or benchmark claims.</p>
 */
@State(Scope.Thread)
public class HtmlMarkupExtractorBenchmark {

    /**
     * HTML fixture shape used by the benchmark.
     */
    @Param({
            "decodedSimple",
            "byteUtf8",
            "byteWindows1250",
            "tableHeavy",
            "linkImageHeavy",
            "malformedRecovery",
            "entityHeavy",
            "scriptStyleSkipping",
            "charsetRestart",
            "pathUtf8",
            "pathWindows1250"
    })
    public String htmlShape;

    private HtmlMarkupExtractor extractor;
    private MarkupExtractionInput decodedInput;
    private HtmlMarkupByteSource byteSource;
    private Path temporaryPath;
    private boolean byteMode;

    /**
     * Initializes deterministic HTML fixtures and extractor configuration.
     *
     * @throws IOException if temporary path fixtures cannot be created
     */
    @Setup(Level.Trial)
    public void setUp() throws IOException {
        this.extractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());
        this.byteMode = this.htmlShape.startsWith("byte")
                || this.htmlShape.startsWith("path")
                || "charsetRestart".equals(this.htmlShape);
        if (this.byteMode) {
            this.byteSource = byteSourceForShape(this.htmlShape);
            this.decodedInput = new MarkupExtractionInput("benchmark", "");
        } else {
            this.decodedInput = new MarkupExtractionInput("benchmark", htmlForShape(this.htmlShape));
            this.byteSource = HtmlMarkupByteSource.restartableBytes("benchmark", new byte[0]);
        }
    }

    /**
     * Measures HTML extraction throughput for the configured shape.
     *
     * @param blackhole JMH blackhole receiving extracted output
     */
    @Benchmark
    public void extract(final Blackhole blackhole) {
        final ExtractedMarkupDocument document = this.byteMode
                ? this.extractor.extract(this.byteSource)
                : this.extractor.extract(this.decodedInput);
        blackhole.consume(document.values());
        blackhole.consume(document.diagnostics());
    }

    /**
     * Deletes temporary path fixtures created for path-source benchmark shapes.
     *
     * @throws IOException if the temporary path cannot be removed
     */
    @TearDown(Level.Trial)
    public void tearDown() throws IOException {
        if (this.temporaryPath != null) {
            Files.deleteIfExists(this.temporaryPath);
        }
    }

    private HtmlMarkupByteSource byteSourceForShape(final String shape) throws IOException {
        final String centralEuropeanHtml = "<meta charset=\"UTF-8\"><p>" + centralEuropeanText() + "</p>";
        return switch (shape) {
            case "byteUtf8" -> HtmlMarkupByteSource.restartableBytes(
                    "benchmark",
                    centralEuropeanHtml.getBytes(StandardCharsets.UTF_8));
            case "byteWindows1250" -> HtmlMarkupByteSource.restartableBytes(
                    "benchmark",
                    htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250")));
            case "charsetRestart" -> HtmlMarkupByteSource.restartableBytes(
                    "benchmark",
                    htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250")),
                    StandardCharsets.UTF_8);
            case "pathUtf8" -> pathSource(centralEuropeanHtml.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
            case "pathWindows1250" -> pathSource(
                    htmlWithMeta("windows-1250").getBytes(Charset.forName("windows-1250")),
                    StandardCharsets.UTF_8);
            default -> throw new IllegalArgumentException("Unsupported htmlShape: " + shape);
        };
    }

    private HtmlMarkupByteSource pathSource(final byte[] bytes, final Charset hint) throws IOException {
        final Path path = Files.createTempFile("egothor-html-markup-benchmark", ".html");
        Files.write(path, bytes);
        this.temporaryPath = path;
        return HtmlMarkupByteSource.restartablePath("benchmark", path, hint);
    }

    private static String htmlForShape(final String shape) {
        return switch (shape) {
            case "decodedSimple" -> "<!doctype html><title>Title</title><h1>Heading</h1><p>Body text<br>line</p>";
            case "tableHeavy" -> tableHeavyHtml();
            case "linkImageHeavy" -> linkImageHeavyHtml();
            case "malformedRecovery" -> "<div><p>first</div><span broken=\"value><b>second";
            case "entityHeavy" -> entityHeavyHtml();
            case "scriptStyleSkipping" -> scriptStyleHtml();
            default -> throw new IllegalArgumentException("Unsupported htmlShape: " + shape);
        };
    }

    private static String tableHeavyHtml() {
        final StringBuilder builder = new StringBuilder(4_096);
        builder.append("<table><caption>Results</caption><thead><tr><th>Name</th><th>Value</th></tr></thead><tbody>");
        for (int index = 0; index < 64; index++) {
            builder.append("<tr><td>row ").append(index).append("</td><td>value ")
                    .append(index).append("</td></tr>");
        }
        builder.append("</tbody></table>");
        return builder.toString();
    }

    private static String linkImageHeavyHtml() {
        final StringBuilder builder = new StringBuilder(4_096);
        for (int index = 0; index < 96; index++) {
            builder.append("<a href=\"https://example.invalid/").append(index)
                    .append("\">link ").append(index)
                    .append("</a><img src=\"/image").append(index)
                    .append(".png\" alt=\"image alt ").append(index).append("\">");
        }
        return builder.toString();
    }

    private static String entityHeavyHtml() {
        final StringBuilder builder = new StringBuilder(4_096);
        builder.append("<p>");
        for (int index = 0; index < 64; index++) {
            builder.append("&amp; &lt; &gt; &ccaron; &scaron; &zcaron; &#160; &#x41; ");
        }
        builder.append("</p>");
        return builder.toString();
    }

    private static String scriptStyleHtml() {
        final StringBuilder builder = new StringBuilder(8_192);
        builder.append("<p>visible before</p><script>");
        for (int index = 0; index < 128; index++) {
            builder.append("hiddenCall(").append(index).append(");");
        }
        builder.append("</script><style>");
        for (int index = 0; index < 128; index++) {
            builder.append(".hidden").append(index).append("{display:none}");
        }
        builder.append("</style><p>visible after</p>");
        return builder.toString();
    }

    private static String htmlWithMeta(final String charsetName) {
        return "<meta charset=\"" + charsetName + "\"><p>" + centralEuropeanText() + "</p>";
    }

    private static String centralEuropeanText() {
        return "P\u0159\u00edli\u0161 \u017elu\u0165ou\u010dk\u00fd k\u016f\u0148";
    }
}

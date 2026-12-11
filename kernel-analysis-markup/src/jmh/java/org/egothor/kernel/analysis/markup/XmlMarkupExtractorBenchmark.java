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

import java.util.List;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH source coverage for the Epsilon E2e JDK StAX XML baseline extractor.
 *
 * <p>These benchmarks cover representative extraction shapes and strict failure paths. They are
 * source coverage for future performance analysis only and are not production qualification,
 * release-readiness evidence, or benchmark claims.</p>
 */
@State(Scope.Thread)
public class XmlMarkupExtractorBenchmark {

    /**
     * XML fixture shape used by the benchmark.
     */
    @Param({"simple", "overlap", "cdata", "deep", "manyMappings", "malformedDtd"})
    public String xmlShape;

    private XmlMarkupExtractor extractor;
    private MarkupExtractionInput input;

    /**
     * Initializes deterministic XML fixtures and extractor configuration.
     */
    @Setup(Level.Trial)
    public void setUp() {
        final List<XmlMarkupFieldMapping> mappings = switch (this.xmlShape) {
            case "simple" -> List.of(
                    XmlMarkupFieldMapping.of("root.article.title", "title"),
                    XmlMarkupFieldMapping.of("root.article.body", "body"));
            case "overlap", "cdata", "deep", "malformedDtd" -> List.of(
                    XmlMarkupFieldMapping.of("root.**", "all_text"),
                    XmlMarkupFieldMapping.of("root.article.**", "article"));
            case "manyMappings" -> manyMappings();
            default -> throw new IllegalArgumentException("Unsupported xmlShape: " + this.xmlShape);
        };
        this.extractor = new XmlMarkupExtractor(XmlMarkupExtractionConfig.defaults(mappings));
        this.input = new MarkupExtractionInput("benchmark", xmlForShape(this.xmlShape));
    }

    /**
     * Measures XML extraction throughput for the configured shape.
     *
     * @param blackhole JMH blackhole receiving extracted output
     */
    @Benchmark
    public void extract(final Blackhole blackhole) {
        try {
            final ExtractedMarkupDocument document = this.extractor.extract(this.input);
            blackhole.consume(document.values());
            blackhole.consume(document.diagnostics());
        } catch (XmlMarkupExtractionException exception) {
            blackhole.consume(exception.diagnostics());
        }
    }

    private static List<XmlMarkupFieldMapping> manyMappings() {
        return List.of(
                XmlMarkupFieldMapping.of("root.item0.**", "item0"),
                XmlMarkupFieldMapping.of("root.item1.**", "item1"),
                XmlMarkupFieldMapping.of("root.item2.**", "item2"),
                XmlMarkupFieldMapping.of("root.item3.**", "item3"),
                XmlMarkupFieldMapping.of("root.item4.**", "item4"),
                XmlMarkupFieldMapping.of("root.**", "all_text"));
    }

    private static String xmlForShape(final String shape) {
        return switch (shape) {
            case "simple" -> "<root><article><title>Title</title><body>Body text</body></article></root>";
            case "overlap" -> "<root><article><p>alpha</p><p>beta</p></article><tail>gamma</tail></root>";
            case "cdata" -> "<root><article><![CDATA[alpha beta gamma]]></article></root>";
            case "deep" -> deepXml();
            case "manyMappings" -> manyMappingXml();
            case "malformedDtd" -> "<!DOCTYPE root [<!ENTITY xxe SYSTEM \"file:///tmp/secret\">]><root>&xxe;</root>";
            default -> throw new IllegalArgumentException("Unsupported xmlShape: " + shape);
        };
    }

    private static String deepXml() {
        final StringBuilder builder = new StringBuilder(256);
        builder.append("<root>");
        for (int index = 0; index < 32; index++) {
            builder.append("<article>");
        }
        builder.append("deep text");
        for (int index = 0; index < 32; index++) {
            builder.append("</article>");
        }
        builder.append("</root>");
        return builder.toString();
    }

    private static String manyMappingXml() {
        final StringBuilder builder = new StringBuilder(512);
        builder.append("<root>");
        for (int index = 0; index < 5; index++) {
            builder.append("<item").append(index).append(">value ").append(index).append("</item").append(index).append('>');
        }
        builder.append("</root>");
        return builder.toString();
    }
}

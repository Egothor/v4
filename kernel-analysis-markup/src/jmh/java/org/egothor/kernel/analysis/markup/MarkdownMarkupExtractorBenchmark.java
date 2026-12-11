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

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH source coverage for the Epsilon E2f Markdown baseline extractor.
 *
 * <p>These benchmarks cover representative project-documentation extraction shapes. They are
 * source coverage for future performance analysis only and are not production qualification,
 * release-readiness evidence, or benchmark claims.</p>
 */
@State(Scope.Thread)
public class MarkdownMarkupExtractorBenchmark {

    /**
     * Markdown fixture shape used by the benchmark.
     */
    @Param({"simple", "tableHeavy", "diagramHeavy", "largeMilestone", "inlineHeavy"})
    public String markdownShape;

    private MarkdownMarkupExtractor extractor;
    private MarkupExtractionInput input;

    /**
     * Initializes deterministic Markdown fixtures and extractor configuration.
     */
    @Setup(Level.Trial)
    public void setUp() {
        this.extractor = new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());
        this.input = new MarkupExtractionInput("benchmark", markdownForShape(this.markdownShape));
    }

    /**
     * Measures Markdown extraction throughput for the configured shape.
     *
     * @param blackhole JMH blackhole receiving extracted output
     */
    @Benchmark
    public void extract(final Blackhole blackhole) {
        final ExtractedMarkupDocument document = this.extractor.extract(this.input);
        blackhole.consume(document.values());
        blackhole.consume(document.diagnostics());
    }

    private static String markdownForShape(final String shape) {
        return switch (shape) {
            case "simple" -> simpleMarkdown();
            case "tableHeavy" -> tableHeavyMarkdown();
            case "diagramHeavy" -> diagramHeavyMarkdown();
            case "largeMilestone" -> largeMilestoneMarkdown();
            case "inlineHeavy" -> inlineHeavyMarkdown();
            default -> throw new IllegalArgumentException("Unsupported markdownShape: " + shape);
        };
    }

    private static String simpleMarkdown() {
        return "# Title\n\nParagraph text spans\nmultiple lines.\n\n- first\n- second\n";
    }

    private static String tableHeavyMarkdown() {
        final StringBuilder builder = new StringBuilder(1_024);
        builder.append("| Command | Purpose | Guide |\n|---|---|---|\n");
        for (int index = 0; index < 32; index++) {
            builder.append("| `command").append(index).append("` | Run example ")
                    .append(index).append(" | [guide](guide").append(index).append(".md) |\n");
        }
        return builder.toString();
    }

    private static String diagramHeavyMarkdown() {
        return "## Lifecycle diagram\n\n```mermaid\nflowchart TD\n"
                + "A[Caller] --> B[Open]\nB --> C[Index]\nC --> D[Search]\n```\n";
    }

    private static String largeMilestoneMarkdown() {
        final StringBuilder builder = new StringBuilder(8_192);
        builder.append("# Milestone\n\n");
        for (int section = 0; section < 48; section++) {
            final String sectionMarkdown = "## Section " + section
                    + "\n- accepted decision " + section
                    + "\n- validation command `./gradlew test" + section
                    + "`\n\nParagraph text for milestone section " + section
                    + " preserves boundary whitespace.\n\n";
            builder.append(sectionMarkdown);
        }
        return builder.toString();
    }

    private static String inlineHeavyMarkdown() {
        final StringBuilder builder = new StringBuilder(2_048);
        builder.append("<img src=\"banner.png\" alt=\"Banner Alt\" />\n\n");
        for (int index = 0; index < 64; index++) {
            builder.append("Use `FieldTermKey").append(index)
                    .append("`, [read docs](docs/index").append(index)
                    .append(".md), ![Logo ").append(index)
                    .append("](logo.png), **strong text** and <path> placeholders.\n");
        }
        return builder.toString();
    }
}

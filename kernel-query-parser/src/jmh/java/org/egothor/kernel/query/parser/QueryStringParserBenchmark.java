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

package org.egothor.kernel.query.parser;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH source coverage for the Gamma G6 query string parser.
 *
 * <p>These benchmarks cover parse throughput by query length, clause count, parser mode,
 * long-unary input, and malformed recovery input. The module configures the JMH {@code gc}
 * profiler so benchmark runs can capture allocation rate. These sources are milestone coverage
 * only and are not production performance evidence.</p>
 */
@State(Scope.Thread)
public class QueryStringParserBenchmark {

    /**
     * Query shape used by the benchmark.
     */
    @Param({"short", "long", "manyClauses", "longUnary", "malformed"})
    public String queryShape;

    /**
     * Parser mode used by the benchmark.
     */
    @Param({"STRICT", "RECOVERING"})
    public String parseMode;

    private String query;
    private QueryParseOptions options;

    /**
     * Initializes deterministic benchmark input.
     */
    @Setup(Level.Trial)
    public void setUp() {
        final QueryParseMode mode = QueryParseMode.valueOf(this.parseMode);
        this.options = QueryParseOptions.defaults().withMode(mode);
        this.query = switch (this.queryShape) {
            case "short" -> "title:alpha beta || +gamma -delta";
            case "long" -> longQuery();
            case "manyClauses" -> manyClausesQuery();
            case "longUnary" -> longUnaryQuery();
            case "malformed" -> "\"alpha beta a*b*c || field:(gamma delta";
            default -> throw new IllegalArgumentException("Unsupported queryShape: " + this.queryShape);
        };
    }

    /**
     * Measures complete parse throughput for the configured query shape and parser mode.
     *
     * @param blackhole JMH blackhole receiving parse output
     */
    @Benchmark
    public void parse(final Blackhole blackhole) {
        final QueryParseResult result = QueryStringParser.parse(this.query, this.options);
        blackhole.consume(result);
        blackhole.consume(result.status());
        blackhole.consume(result.hasRoot());
        blackhole.consume(result.diagnostics());
    }

    private static String longQuery() {
        final StringBuilder builder = new StringBuilder(512);
        builder.append("title:(alpha beta gamma) \"ordered phrase with several terms\" [near 3 term] ");
        for (int index = 0; index < 24; index++) {
            if (index > 0) {
                builder.append(' ');
            }
            builder.append("body").append(index).append(":token").append(index);
        }
        return builder.toString();
    }

    private static String manyClausesQuery() {
        final StringBuilder builder = new StringBuilder(768);
        for (int index = 0; index < 64; index++) {
            if (index > 0) {
                builder.append(" && ");
            }
            builder.append("term").append(index);
        }
        return builder.toString();
    }

    private static String longUnaryQuery() {
        final StringBuilder builder = new StringBuilder(256);
        for (int index = 0; index < 96; index++) {
            builder.append('+');
        }
        builder.append("required");
        return builder.toString();
    }
}

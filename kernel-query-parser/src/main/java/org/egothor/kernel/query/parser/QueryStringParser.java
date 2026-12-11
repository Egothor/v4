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

import java.util.Objects;
import org.egothor.kernel.query.parser.internal.QueryStringParserEngine;

/**
 * Parses query strings into immutable syntax trees.
 *
 * <p>This parser is deliberately syntax-only. It does not bind schema fields, normalize terms,
 * compute term hashes, expand prefixes, access local lexicons, traverse postings, verify
 * phrase/proximity matches, enforce {@code liveDocs}, score, collect top-N results, or fan out over
 * barrels. The returned {@link org.egothor.kernel.query.parser.ast.QueryExpression}
 * preserves unresolved syntax and source spans for subsequent query binding and execution.</p>
 *
 * <p>The parser is stateless, resource-free, and thread-safe. Each parse call allocates an
 * operation-local parser workspace bounded by {@link QueryParseOptions}.</p>
 *
 * <p>Example usage:</p>
 *
 * <pre>{@code
 * QueryParseResult result = QueryStringParser.parse("title:(alpha beta) || tag:gamma*");
 * if (result.status() == QueryParseStatus.SUCCESS && result.hasRoot()) {
 *     QueryExpression syntaxTree = result.root().orElseThrow();
 * }
 * }</pre>
 */
public final class QueryStringParser {

    private QueryStringParser() {
    }

    /**
     * Parses the supplied input using default strict parser options.
     *
     * <p>Strict parsing returns {@link QueryParseStatus#SUCCESS} with a root AST when the input is
     * syntactically valid. Syntax or resource-limit errors return {@link QueryParseStatus#FAILED}
     * and structured diagnostics. The default options bound input length, nesting depth, AST node
     * count, token sizes, phrase size, proximity distance, and diagnostic count.</p>
     *
     * @param input query string; must not be {@code null}
     * @return immutable parse result
     * @throws NullPointerException if {@code input} is {@code null}
     */
    public static QueryParseResult parse(final String input) {
        return parse(input, QueryParseOptions.defaults());
    }

    /**
     * Parses the supplied input using the supplied parser options.
     *
     * <p>In {@link QueryParseMode#STRICT}, syntax and resource-limit errors produce
     * {@link QueryParseStatus#FAILED}. In {@link QueryParseMode#RECOVERING}, local deterministic
     * recoveries produce {@link QueryParseStatus#RECOVERED} and warning diagnostics; fatal
     * resource-limit diagnostics still produce {@code FAILED}. A returned AST is immutable syntax
     * data only and is not an executable query plan.</p>
     *
     * @param input query string; must not be {@code null}
     * @param options parser options and resource bounds; must not be {@code null}
     * @return immutable parse result
     * @throws NullPointerException if {@code input} or {@code options} is {@code null}
     */
    public static QueryParseResult parse(final String input, final QueryParseOptions options) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(options, "options");
        return new QueryStringParserEngine(input, options).parse();
    }
}

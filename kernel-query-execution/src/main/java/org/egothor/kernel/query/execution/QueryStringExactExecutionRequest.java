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

package org.egothor.kernel.query.execution;

import java.util.Objects;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHashFunction;

/**
 * Request for Gamma query-string exact, prefix, phrase, and proximity execution.
 *
 * <p>The request binds public query text, top-N bound, public options, schema metadata, term hash
 * function, and exact analyzer normalization port. Prefix and phrase/proximity query-string
 * execution obtain their prefix normalizer, phrase/proximity normalizer, snapshot-bound expansion
 * port, and optional positional snapshot from {@link QueryStringExecutionContext}. The request owns
 * no reader snapshot, posting cursor, analyzer workspace, prefix workspace, position access, or I/O
 * resource. The execution snapshot or context is supplied separately so callers can manage snapshot
 * ownership and lifecycle.</p>
 *
 * @param query query string to parse
 * @param topN maximum number of retained Boolean hits; must be positive
 * @param options public search options
 * @param schemaSnapshot schema snapshot used for field and analyzer binding
 * @param termHashFunction deterministic term hash function
 * @param normalizer exact atom normalizer
 * @param fromIndex first retained rank to materialize, zero-based and at most {@code topN}
 */
public record QueryStringExactExecutionRequest(
        String query,
        int topN,
        SearchOptions options,
        SchemaSnapshot schemaSnapshot,
        TermHashFunction termHashFunction,
        ExactTermNormalizer normalizer,
        int fromIndex) {

    /**
     * Creates a request that returns the complete retained prefix.
     *
     * @param query query text
     * @param topN maximum retained hits
     * @param options query options
     * @param schemaSnapshot schema for binding the query
     * @param termHashFunction term identity function
     * @param normalizer exact atom normalizer
     * @throws NullPointerException if any reference argument is null
     * @throws IllegalArgumentException if the retention limit is not positive
     */
    public QueryStringExactExecutionRequest(final String query, final int topN, final SearchOptions options,
            final SchemaSnapshot schemaSnapshot, final TermHashFunction termHashFunction,
            final ExactTermNormalizer normalizer) {
        this(query, topN, options, schemaSnapshot, termHashFunction, normalizer, 0);
    }

    /**
     * Creates a validated request.
     *
     * @throws NullPointerException if any reference argument is {@code null}
     * @throws IllegalArgumentException if the rank bounds are invalid
     */
    public QueryStringExactExecutionRequest {
        query = Objects.requireNonNull(query, "query");
        if (fromIndex < 0 || fromIndex > topN) {
            throw new IllegalArgumentException("Rank offset must be within the retained prefix.");
        }
        if (topN <= 0) {
            throw new IllegalArgumentException("topN must be positive: " + topN);
        }
        options = Objects.requireNonNull(options, "options");
        schemaSnapshot = Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        termHashFunction = Objects.requireNonNull(termHashFunction, "termHashFunction");
        normalizer = Objects.requireNonNull(normalizer, "normalizer");
    }
}

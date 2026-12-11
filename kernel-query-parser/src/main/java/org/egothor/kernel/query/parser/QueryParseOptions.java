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

/**
 * Immutable parser options and resource limits for one query string parse operation.
 *
 * <p>The limits are deliberately conservative defaults for Gamma G6. They bound parser work,
 * diagnostic volume, AST size, nesting depth, token sizes, phrase content, and proximity distance.
 * A proximity distance value of {@code 0} is syntactically valid and represents adjacent ordered
 * proximity. Construction performs structural validation only and does not allocate parser
 * workspaces, bind fields, normalize terms, access lexicons, or read postings. Instances are
 * immutable, thread-safe, resource-free, and may be reused across parse calls.</p>
 *
 * @param mode parser error-handling mode; must not be {@code null}
 * @param maxQueryLength maximum accepted input length in Java {@code char} units
 * @param maxNestingDepth maximum parenthesized nesting depth
 * @param maxAstNodeCount maximum AST node count produced by one parse
 * @param maxDiagnosticsCount maximum diagnostic count retained in one parse result
 * @param maxTokenLength maximum exact, prefix, or field identifier token length in Java
 *        {@code char} units
 * @param maxPhraseContentLength maximum quoted phrase content length in Java {@code char} units
 * @param maxPhraseTokenCount maximum number of Unicode alphanumeric term runs in one phrase
 * @param maxProximityDistance maximum accepted non-negative proximity distance
 * @param maxProximityOperandLength maximum proximity operand length in Java {@code char} units
 */
public record QueryParseOptions(
        QueryParseMode mode,
        int maxQueryLength,
        int maxNestingDepth,
        int maxAstNodeCount,
        int maxDiagnosticsCount,
        int maxTokenLength,
        int maxPhraseContentLength,
        int maxPhraseTokenCount,
        int maxProximityDistance,
        int maxProximityOperandLength) {

    /**
     * Conservative default maximum input length.
     */
    public static final int DEFAULT_MAX_QUERY_LENGTH = 4096;

    /**
     * Conservative default maximum parenthesis nesting depth.
     */
    public static final int DEFAULT_MAX_NESTING_DEPTH = 32;

    /**
     * Conservative default maximum AST node count.
     */
    public static final int DEFAULT_MAX_AST_NODE_COUNT = 512;

    /**
     * Conservative default maximum retained diagnostics count.
     */
    public static final int DEFAULT_MAX_DIAGNOSTICS_COUNT = 64;

    /**
     * Conservative default maximum token length.
     */
    public static final int DEFAULT_MAX_TOKEN_LENGTH = 128;

    /**
     * Conservative default maximum phrase content length.
     */
    public static final int DEFAULT_MAX_PHRASE_CONTENT_LENGTH = 512;

    /**
     * Conservative default maximum phrase token count.
     */
    public static final int DEFAULT_MAX_PHRASE_TOKEN_COUNT = 64;

    /**
     * Conservative default maximum proximity distance.
     */
    public static final int DEFAULT_MAX_PROXIMITY_DISTANCE = 1024;

    /**
     * Conservative default maximum proximity operand length.
     */
    public static final int DEFAULT_MAX_PROXIMITY_OPERAND_LENGTH = 128;

    /**
     * Creates validated immutable parser options.
     *
     * @throws NullPointerException if {@code mode} is {@code null}
     * @throws IllegalArgumentException if any resource limit other than
     *         {@code maxProximityDistance} is less than one, or if {@code maxProximityDistance} is
     *         negative
     */
    public QueryParseOptions {
        mode = Objects.requireNonNull(mode, "mode");
        requirePositive("maxQueryLength", maxQueryLength);
        requirePositive("maxNestingDepth", maxNestingDepth);
        requirePositive("maxAstNodeCount", maxAstNodeCount);
        requirePositive("maxDiagnosticsCount", maxDiagnosticsCount);
        requirePositive("maxTokenLength", maxTokenLength);
        requirePositive("maxPhraseContentLength", maxPhraseContentLength);
        requirePositive("maxPhraseTokenCount", maxPhraseTokenCount);
        requireNonNegative("maxProximityDistance", maxProximityDistance);
        requirePositive("maxProximityOperandLength", maxProximityOperandLength);
    }

    /**
     * Returns default strict parser options.
     *
     * @return immutable default options using {@link QueryParseMode#STRICT}
     */
    public static QueryParseOptions defaults() {
        return strictDefaults();
    }

    /**
     * Returns default strict parser options.
     *
     * @return immutable default strict options
     */
    public static QueryParseOptions strictDefaults() {
        return defaultsFor(QueryParseMode.STRICT);
    }

    /**
     * Returns default recovering parser options.
     *
     * @return immutable default recovering options
     */
    public static QueryParseOptions recoveringDefaults() {
        return defaultsFor(QueryParseMode.RECOVERING);
    }

    /**
     * Returns a copy with the supplied parse mode.
     *
     * @param newMode parser mode for the returned options; must not be {@code null}
     * @return immutable copy with the supplied mode
     * @throws NullPointerException if {@code newMode} is {@code null}
     */
    public QueryParseOptions withMode(final QueryParseMode newMode) {
        return new QueryParseOptions(
                newMode,
                this.maxQueryLength,
                this.maxNestingDepth,
                this.maxAstNodeCount,
                this.maxDiagnosticsCount,
                this.maxTokenLength,
                this.maxPhraseContentLength,
                this.maxPhraseTokenCount,
                this.maxProximityDistance,
                this.maxProximityOperandLength);
    }

    private static QueryParseOptions defaultsFor(final QueryParseMode mode) {
        return new QueryParseOptions(
                mode,
                DEFAULT_MAX_QUERY_LENGTH,
                DEFAULT_MAX_NESTING_DEPTH,
                DEFAULT_MAX_AST_NODE_COUNT,
                DEFAULT_MAX_DIAGNOSTICS_COUNT,
                DEFAULT_MAX_TOKEN_LENGTH,
                DEFAULT_MAX_PHRASE_CONTENT_LENGTH,
                DEFAULT_MAX_PHRASE_TOKEN_COUNT,
                DEFAULT_MAX_PROXIMITY_DISTANCE,
                DEFAULT_MAX_PROXIMITY_OPERAND_LENGTH);
    }

    private static void requirePositive(final String name, final int value) {
        if (value < 1) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void requireNonNegative(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be zero or positive: " + value);
        }
    }
}

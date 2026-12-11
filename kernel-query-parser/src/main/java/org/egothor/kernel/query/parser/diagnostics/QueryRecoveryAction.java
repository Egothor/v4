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

package org.egothor.kernel.query.parser.diagnostics;

/**
 * Recovery action associated with a parse diagnostic.
 *
 * <p>Actions are syntax-layer metadata only. They report what the parser did; they do not authorize
 * later execution of a recovered AST.</p>
 */
public enum QueryRecoveryAction {
    /**
     * No recovery action was taken.
     */
    NONE,

    /**
     * An unmatched quote was ignored and recognized alphanumeric runs were preserved as exact-term
     * operands joined by {@code AND}.
     */
    IGNORED_UNMATCHED_QUOTE,

    /**
     * An invalid wildcard marker was treated as a delimiter.
     */
    SPLIT_INVALID_WILDCARD,

    /**
     * A leading wildcard marker was ignored.
     */
    IGNORED_INVALID_WILDCARD_MARKER,

    /**
     * A malformed proximity expression was not represented as proximity; recognized alphanumeric
     * runs were preserved as exact-term operands joined by {@code AND}.
     */
    DROPPED_MALFORMED_PROXIMITY,

    /**
     * An unmatched close parenthesis was ignored.
     */
    IGNORED_UNMATCHED_CLOSE_PARENTHESIS,

    /**
     * A missing close parenthesis was synthesized for structural recovery.
     */
    INSERTED_MISSING_CLOSE_PARENTHESIS,

    /**
     * An empty OR branch was dropped.
     */
    DROPPED_EMPTY_OR_BRANCH,

    /**
     * An empty AND branch was dropped.
     */
    DROPPED_EMPTY_AND_BRANCH,

    /**
     * A unary occurrence operator with no operand was ignored.
     */
    IGNORED_DANGLING_UNARY_OPERATOR,

    /**
     * A field prefix with no target was dropped.
     */
    DROPPED_MISSING_FIELD_TARGET,

    /**
     * Additional diagnostics were omitted after the configured diagnostic cap was reached.
     */
    TRUNCATED_DIAGNOSTICS
}

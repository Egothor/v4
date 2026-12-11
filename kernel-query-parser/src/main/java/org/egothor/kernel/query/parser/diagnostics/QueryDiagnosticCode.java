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
 * Stable machine-readable parser diagnostic code.
 *
 * <p>Codes identify parser outcomes that callers may switch on for policy decisions. The enum is
 * part of the public Gamma G6 parser contract; new codes may be added in later versions, but the
 * meaning of existing codes must remain compatible. Consumers should include a default branch when
 * switching over diagnostic codes. Diagnostic severity is reported separately by
 * {@link QueryParseDiagnostic#severity()} and is not implied by the code; the same syntax condition
 * can be an error in strict mode and a warning in recovering mode.</p>
 */
public enum QueryDiagnosticCode {
    /**
     * The input exceeded the configured maximum query length.
     */
    MAX_QUERY_LENGTH_EXCEEDED,

    /**
     * Parenthesis nesting exceeded the configured maximum depth.
     */
    MAX_NESTING_EXCEEDED,

    /**
     * AST construction exceeded the configured maximum node count.
     */
    MAX_NODE_COUNT_EXCEEDED,

    /**
     * Diagnostic retention reached the configured maximum.
     */
    MAX_DIAGNOSTICS_EXCEEDED,

    /**
     * A term, field, prefix, or proximity operand exceeded the configured maximum token length.
     */
    MAX_TOKEN_LENGTH_EXCEEDED,

    /**
     * Quoted phrase content exceeded the configured maximum length.
     */
    MAX_PHRASE_LENGTH_EXCEEDED,

    /**
     * Quoted phrase content exceeded the configured maximum token count.
     */
    MAX_PHRASE_TOKEN_COUNT_EXCEEDED,

    /**
     * A proximity distance was malformed or outside configured bounds.
     */
    MALFORMED_PROXIMITY,

    /**
     * A quoted phrase was not closed.
     */
    UNCLOSED_QUOTE,

    /**
     * A parenthesized expression was not closed.
     */
    UNMATCHED_OPEN_PARENTHESIS,

    /**
     * A close parenthesis had no matching open parenthesis.
     */
    UNMATCHED_CLOSE_PARENTHESIS,

    /**
     * A wildcard marker appeared in an unsupported shape.
     */
    INVALID_WILDCARD_SHAPE,

    /**
     * An OR operator was missing one branch.
     */
    DROPPED_EMPTY_OR_BRANCH,

    /**
     * A unary occurrence operator had no operand.
     */
    DANGLING_UNARY_OPERATOR,

    /**
     * A field prefix had no target atom or group.
     */
    MISSING_FIELD_TARGET,

    /**
     * An operator or punctuation sequence is unsupported by Gamma G6.
     */
    UNSUPPORTED_CONSTRUCT,

    /**
     * Reserved diagnostic code for future aggregate recovered-query reporting.
     */
    RECOVERED_QUERY
}

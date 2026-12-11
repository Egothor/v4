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

package org.egothor.kernel.api.query;

/**
 * Stable public query-string diagnostic code.
 *
 * <p>The codes are safe to expose to callers and logs. They describe parser, binder, unsupported
 * shape, analyzer normalization, and fail-closed execution outcomes without exposing stored fields,
 * document text, credentials, or execution internals.</p>
 */
public enum SearchQueryDiagnosticCode {
    /** Query-string parsing failed and no executable AST was available. */
    PARSER_FAILURE,
    /** The parser recovered malformed syntax and produced a bounded diagnostic. */
    PARSER_RECOVERED,
    /** Recovering parse execution was not enabled for this request. */
    RECOVERED_EXECUTION_DISABLED,
    /** The active query-string subset does not execute this AST shape. */
    UNSUPPORTED_QUERY_SHAPE,
    /** A legacy exact-only binding context rejected Boolean or multi-clause execution. */
    BOOLEAN_UNSUPPORTED_UNTIL_G7E,
    /** A query-string prefix atom reached an execution context without G7f prefix services. */
    PREFIX_UNSUPPORTED_UNTIL_G7F,
    /**
     * Phrase execution reached a legacy context without executable Gamma G8 phrase services, or a
     * recovered malformed phrase-like construct could not be executed safely.
     */
    PHRASE_UNSUPPORTED_UNTIL_G8,
    /**
     * Proximity execution reached a legacy context without executable Gamma G8 proximity services,
     * or a recovered malformed proximity-like construct could not be executed safely.
     */
    PROXIMITY_UNSUPPORTED_UNTIL_G8,
    /** Phrase or proximity execution is not available in the active execution context. */
    PHRASE_PROXIMITY_EXECUTION_UNAVAILABLE,
    /** The target field does not provide positional evidence required by phrase/proximity search. */
    PHRASE_PROXIMITY_NON_POSITIONAL_FIELD,
    /** Phrase/proximity query analysis retained no executable terms. */
    PHRASE_PROXIMITY_NO_EXECUTABLE_TERMS,
    /** A single-token phrase was treated as an exact literal term request. */
    SINGLE_TOKEN_PHRASE_EXACT_LITERAL,
    /** The query contains more phrase/proximity clauses than the configured limit permits. */
    TOO_MANY_PHRASE_PROXIMITY_CLAUSES,
    /** The query retained more phrase/proximity terms than the configured query-wide limit permits. */
    TOO_MANY_PHRASE_PROXIMITY_TERMS,
    /** One phrase retained more terms than the configured per-phrase limit permits. */
    TOO_MANY_PHRASE_TERMS,
    /** A proximity clause retained an invalid term count after query analysis. */
    PROXIMITY_TERM_COUNT_INVALID,
    /** A proximity distance was negative or exceeded the configured maximum. */
    PROXIMITY_DISTANCE_OUT_OF_RANGE,
    /** Prefix, wildcard, range, regex, fuzzy, or automaton syntax inside phrase/proximity is unsupported. */
    PHRASE_PROXIMITY_WILDCARD_UNSUPPORTED,
    /** Phrase/proximity analysis produced multiple alternatives for one retained query token. */
    PHRASE_PROXIMITY_MULTIPLE_ALTERNATIVES,
    /** Phrase/proximity analysis produced an unsupported token position length. */
    PHRASE_PROXIMITY_POSITION_LENGTH_UNSUPPORTED,
    /** Required positional evidence was unavailable for a candidate field or barrel. */
    POSITIONAL_EVIDENCE_UNAVAILABLE,
    /** Required positional evidence was malformed and the query failed closed. */
    POSITIONAL_EVIDENCE_MALFORMED,
    /** Phrase/proximity execution exceeded the configured decoded-position limit. */
    POSITION_LIMIT_EXCEEDED,
    /** Phrase/proximity execution exceeded the configured candidate-verification limit. */
    CANDIDATE_VERIFICATION_LIMIT_EXCEEDED,
    /** A legacy exact-only binding context rejected negative query execution. */
    NEGATIVE_UNSUPPORTED_UNTIL_G7E,
    /** General, leading, infix, range-like, regex-like, or fuzzy-like wildcard syntax is unsupported. */
    WILDCARD_UNSUPPORTED,
    /** Pure-negative query-string execution would require a full-scan universe. */
    PURE_NEGATIVE_UNSUPPORTED,
    /** An OR branch did not contain a positive executable exact, prefix, phrase, or proximity anchor. */
    OR_BRANCH_WITHOUT_POSITIVE_ANCHOR,
    /** A complement-root query would require complement posting lists or a full scan. */
    COMPLEMENT_ROOT_UNSUPPORTED,
    /** A prohibited prefix clause cannot use degraded omission without admitting false positives. */
    NEGATIVE_PREFIX_DEGRADED_UNSUPPORTED,
    /** An unscoped term was present but no default query field was configured. */
    MISSING_DEFAULT_FIELD,
    /** A field name did not resolve to exactly one schema field. */
    UNKNOWN_FIELD,
    /** The resolved field does not declare the capability required by the query. */
    FIELD_CAPABILITY_MISMATCH,
    /** Query analyzer compatibility with the target index analyzer failed closed. */
    ANALYZER_COMPATIBILITY_FAILURE,
    /** Exact-term or prefix normalization produced no canonical terms. */
    ZERO_NORMALIZED_TERMS,
    /** Exact-term or prefix normalization produced multiple terms, alternatives, or an unsupported shape. */
    MULTIPLE_NORMALIZED_TERMS,
    /** G7 Boolean execution found a live scoring candidate without authoritative field-length evidence. */
    FIELD_LENGTH_UNAVAILABLE,
    /** Query execution failed closed without exposing partial hits. */
    EXECUTION_FAILURE,
    /** A G9 scorer required term document-frequency or posting-count statistics that were unavailable. */
    SCORING_TERM_STATISTICS_UNAVAILABLE,
    /** A G9 scorer required field-level document-count or length-sum statistics that were unavailable. */
    SCORING_FIELD_STATISTICS_UNAVAILABLE,
    /** A G9 scorer found a candidate requiring authoritative field length that was unavailable. */
    SCORING_FIELD_LENGTH_UNAVAILABLE,
    /** A G9 scorer could not prepare average field length from valid numerator and denominator inputs. */
    SCORING_AVERAGE_FIELD_LENGTH_UNAVAILABLE,
    /** A G9 scorer rejected malformed, corrupt, or internally inconsistent scoring statistics. */
    SCORING_STATISTICS_INVALID,
    /** Scoring options contained model parameters rejected by the selected scorer. */
    SCORING_PARAMETERS_INVALID,
    /** A G9 scorer produced a NaN score that was dropped or an infinite score that was diagnosed. */
    SCORING_RESULT_NON_FINITE,
    /** The requested scoring model is not supported by the active execution path. */
    SCORING_MODEL_UNSUPPORTED,
    /** Prefix merged-frequency scoring could not obtain a safe document-frequency value. */
    PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE,
    /** Prefix merged-frequency scoring used an estimated union document frequency. */
    PREFIX_MERGED_FREQUENCY_DF_ESTIMATED,
    /**
     * Prefix scoring was requested in an unsupported positional plan that cannot use the integrated
     * Gamma G9 phrase/proximity scoring path.
     */
    PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED,
    /** Phrase/proximity virtual-term scoring could not obtain a safe estimated document frequency. */
    PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE,
    /** Phrase/proximity virtual-term scoring used an estimated document frequency. */
    PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED
}

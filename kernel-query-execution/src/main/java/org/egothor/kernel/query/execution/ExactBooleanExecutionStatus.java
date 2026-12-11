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

/**
 * Terminal status for bound exact, prefix, and internal positional Boolean execution.
 *
 * <p>The status describes only execution over already-bound Boolean plans. Parser, analyzer,
 * field, prefix expansion, and unsupported-shape failures are reported by query-string binding
 * before this status is produced. Positional fail-closed states are used by public
 * phrase/proximity execution when an explicit positional context is supplied. The enum is
 * immutable, thread-safe, and resource-free.</p>
 */
public enum ExactBooleanExecutionStatus {
    /**
     * Execution completed successfully and retained top-N hits may be inspected.
     */
    SUCCESS,
    /**
     * A live matching positive contribution had no authoritative measured field-length evidence.
     */
    FIELD_LENGTH_UNAVAILABLE,
    /**
     * Positional evidence required by a phrase/proximity clause was unavailable.
     */
    POSITIONAL_EVIDENCE_UNAVAILABLE,
    /**
     * Accessed positional evidence was structurally malformed.
     */
    POSITIONAL_EVIDENCE_MALFORMED,
    /**
     * Positional evidence could not be read through the execution access port.
     */
    POSITIONAL_ACCESS_FAILURE,
    /**
     * Phrase/proximity verification exceeded the query-wide decoded-position limit.
     */
    DECODED_POSITION_LIMIT_EXCEEDED,
    /**
     * Phrase/proximity verification exceeded the query-wide verified-candidate limit.
     */
    VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
    /**
     * A positional access adapter returned a status that cannot be interpreted safely.
     */
    UNSUPPORTED_POSITION_STATUS,
    /**
     * Phrase/proximity verification failed closed without a more specific status.
     */
    PHRASE_PROXIMITY_VERIFICATION_FAILED,
    /** Required field-level scoring statistics were absent or unavailable. */
    SCORING_FIELD_STATISTICS_UNAVAILABLE,
    /** Required term-level scoring statistics were unavailable. */
    SCORING_TERM_STATISTICS_UNAVAILABLE,
    /** A required BM25 field-length view or document length was unavailable. */
    SCORING_FIELD_LENGTH_UNAVAILABLE,
    /** Scoring statistics were malformed or internally inconsistent. */
    SCORING_STATISTICS_INVALID,
    /** The selected scoring model is not supported by this execution path. */
    SCORING_MODEL_UNSUPPORTED,
    /** A scorer produced a {@code NaN} score. */
    SCORING_RESULT_NON_FINITE,
    /** Prefix merged-frequency scoring could not prepare a safe estimated document frequency. */
    PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE,
    /** Phrase/proximity virtual-term scoring could not prepare a safe estimated document frequency. */
    PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE,
    /** Prefix scoring appeared in a positional Boolean plan shape unsupported by Gamma G9. */
    PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED
}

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
 * Verification status for Gamma G8 phrase/proximity candidate checks.
 *
 * <p>The status is a provisional query-execution data-plane contract. It represents normal
 * candidate-time outcomes without requiring exceptions for no-match, missing term evidence, or
 * resource-control paths. Status values that describe malformed, unavailable, or unsupported
 * positional evidence are fail-closed outcomes for future Boolean integration.</p>
 */
public enum PhraseProximityVerificationStatus {

    /**
     * The candidate has not yet been verified for the clause.
     */
    UNVERIFIED,

    /**
     * The candidate satisfies the phrase or ordered proximity relation.
     */
    MATCH,

    /**
     * The candidate has positional evidence but does not satisfy the relation.
     */
    NO_MATCH,

    /**
     * The target field is known not to support positional search.
     */
    FIELD_NOT_POSITIONAL,

    /**
     * No positional evidence is available for the target field, term, or candidate.
     */
    NO_POSITION_EVIDENCE,

    /**
     * The candidate does not carry one of the retained clause terms.
     */
    CANDIDATE_DOES_NOT_HAVE_TERM,

    /**
     * Manifest-referenced positional evidence is missing, corrupt, or unavailable.
     */
    MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE,

    /**
     * An accessed positional record is structurally malformed.
     */
    MALFORMED_ACCESSED_RECORD,

    /**
     * Storage could not read positional evidence because of an I/O or access failure.
     */
    IO_ACCESS_FAILURE,

    /**
     * The positional access adapter returned a status that the verifier cannot safely interpret.
     */
    UNSUPPORTED_POSITION_STATUS,

    /**
     * The query-wide verified-candidate limit has been exhausted.
     */
    VERIFIED_CANDIDATE_LIMIT_EXCEEDED,

    /**
     * The query-wide decoded-position limit has been exhausted.
     */
    DECODED_POSITION_LIMIT_EXCEEDED
}

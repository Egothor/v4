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

final class PhraseProximityVerificationClassifier {

    private PhraseProximityVerificationClassifier() {
        // Utility class.
    }

    static boolean isCandidateFalse(final PhraseProximityVerificationStatus status) {
        final PhraseProximityVerificationStatus checkedStatus = Objects.requireNonNull(status, "status");
        return checkedStatus == PhraseProximityVerificationStatus.NO_MATCH
                || checkedStatus == PhraseProximityVerificationStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
    }

    static boolean isFatal(final PhraseProximityVerificationStatus status) {
        final PhraseProximityVerificationStatus checkedStatus = Objects.requireNonNull(status, "status");
        return switch (checkedStatus) {
            case UNVERIFIED, MATCH, NO_MATCH, CANDIDATE_DOES_NOT_HAVE_TERM -> false;
            case FIELD_NOT_POSITIONAL,
                    NO_POSITION_EVIDENCE,
                    MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE,
                    MALFORMED_ACCESSED_RECORD,
                    IO_ACCESS_FAILURE,
                    UNSUPPORTED_POSITION_STATUS,
                    VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                    DECODED_POSITION_LIMIT_EXCEEDED -> true;
        };
    }

    static ExactBooleanExecutionStatus toExecutionStatus(final PhraseProximityVerificationStatus status) {
        final PhraseProximityVerificationStatus checkedStatus = Objects.requireNonNull(status, "status");
        return switch (checkedStatus) {
            case FIELD_NOT_POSITIONAL, NO_POSITION_EVIDENCE, MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE ->
                    ExactBooleanExecutionStatus.POSITIONAL_EVIDENCE_UNAVAILABLE;
            case MALFORMED_ACCESSED_RECORD -> ExactBooleanExecutionStatus.POSITIONAL_EVIDENCE_MALFORMED;
            case IO_ACCESS_FAILURE -> ExactBooleanExecutionStatus.POSITIONAL_ACCESS_FAILURE;
            case UNSUPPORTED_POSITION_STATUS -> ExactBooleanExecutionStatus.UNSUPPORTED_POSITION_STATUS;
            case VERIFIED_CANDIDATE_LIMIT_EXCEEDED ->
                    ExactBooleanExecutionStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED;
            case DECODED_POSITION_LIMIT_EXCEEDED -> ExactBooleanExecutionStatus.DECODED_POSITION_LIMIT_EXCEEDED;
            case UNVERIFIED, MATCH, NO_MATCH, CANDIDATE_DOES_NOT_HAVE_TERM ->
                    ExactBooleanExecutionStatus.SUCCESS;
        };
    }
}

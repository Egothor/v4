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
import org.egothor.kernel.api.query.PhraseProximityOptions;

final class PhraseProximityVerificationBudget {

    private final int maxDecodedPositions;
    private final int maxVerifiedCandidates;
    private int decodedPositions;
    private int verifiedCandidates;
    private PhraseProximityVerificationStatus status = PhraseProximityVerificationStatus.UNVERIFIED;

    PhraseProximityVerificationBudget(final PhraseProximityOptions options) {
        Objects.requireNonNull(options, "options");
        this.maxDecodedPositions = options.maxDecodedPositionsPerQuery();
        this.maxVerifiedCandidates = options.maxVerifiedCandidatesPerQuery();
    }

    boolean tryConsumeVerifiedCandidate() {
        if (this.status == PhraseProximityVerificationStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED
                || this.status == PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED) {
            return false;
        }
        if (this.verifiedCandidates >= this.maxVerifiedCandidates) {
            this.status = PhraseProximityVerificationStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED;
            return false;
        }
        this.verifiedCandidates++;
        return true;
    }

    boolean tryConsumeDecodedPositions(final int decodedPositionDelta) {
        if (decodedPositionDelta < 0) {
            throw new IllegalArgumentException("decodedPositionDelta must be non-negative: " + decodedPositionDelta);
        }
        if (this.status == PhraseProximityVerificationStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED
                || this.status == PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED) {
            return false;
        }
        if (decodedPositionDelta > this.maxDecodedPositions - this.decodedPositions) {
            this.status = PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED;
            return false;
        }
        this.decodedPositions += decodedPositionDelta;
        return true;
    }

    boolean tryConsumeDecodedPositionDelta(
            final int previousDecodedPositionCount,
            final int currentDecodedPositionCount) {
        if (previousDecodedPositionCount < 0) {
            throw new IllegalArgumentException(
                    "previousDecodedPositionCount must be non-negative: " + previousDecodedPositionCount);
        }
        if (currentDecodedPositionCount < previousDecodedPositionCount) {
            throw new IllegalArgumentException("currentDecodedPositionCount must not move backward.");
        }
        return tryConsumeDecodedPositions(currentDecodedPositionCount - previousDecodedPositionCount);
    }

    int remainingDecodedPositions() {
        return this.maxDecodedPositions - this.decodedPositions;
    }

    void markDecodedPositionLimitExceeded() {
        this.status = PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED;
    }

    int decodedPositions() {
        return this.decodedPositions;
    }

    int verifiedCandidates() {
        return this.verifiedCandidates;
    }

    PhraseProximityVerificationStatus status() {
        return this.status;
    }

    void reset() {
        this.decodedPositions = 0;
        this.verifiedCandidates = 0;
        this.status = PhraseProximityVerificationStatus.UNVERIFIED;
    }
}

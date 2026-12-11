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

package org.egothor.kernel.resident;

import java.util.Objects;

record ResidentGhostBarrelView(
        ResidentTransactionSourceId sourceId,
        ResidentTransactionSourceStatistics statistics,
        ResidentTransactionGhostValidationStatus validationStatus,
        int compatibilityClass) implements ResidentTransactionSourceView {

    ResidentGhostBarrelView {
        sourceId = Objects.requireNonNull(sourceId, "sourceId");
        statistics = Objects.requireNonNull(statistics, "statistics");
        validationStatus = Objects.requireNonNull(validationStatus, "validationStatus");
        if (compatibilityClass < 0) {
            throw new IllegalArgumentException("Transaction source compatibility class must be non-negative.");
        }
        if (!sourceId.ghostCandidate()) {
            throw new IllegalArgumentException("Ghost barrel view requires a ghost candidate source id.");
        }
        if (statistics.sourceKind() != ResidentTransactionSourceKind.GHOST_BARREL) {
            throw new IllegalArgumentException("Ghost barrel view requires ghost barrel statistics.");
        }
    }

    static ResidentGhostBarrelView create(
            final long candidateId,
            final int documentCount,
            final ResidentTransactionGhostValidationStatus validationStatus) {
        return create(candidateId, documentCount, validationStatus, 0);
    }

    static ResidentGhostBarrelView create(
            final long candidateId,
            final int documentCount,
            final ResidentTransactionGhostValidationStatus validationStatus,
            final int compatibilityClass) {
        return new ResidentGhostBarrelView(
                ResidentTransactionSourceId.ghostCandidate(candidateId),
                ResidentTransactionSourceStatistics.ghostBarrel(documentCount),
                validationStatus,
                compatibilityClass);
    }

    boolean mergeableOrAdoptable() {
        return this.validationStatus == ResidentTransactionGhostValidationStatus.COMPATIBLE;
    }

    @Override
    public ResidentTransactionSourceKind sourceKind() {
        return ResidentTransactionSourceKind.GHOST_BARREL;
    }

    @Override
    public ResidentTransactionSourcePhase phase() {
        return ResidentTransactionSourcePhase.POST_DELETE_GHOST_ADD;
    }
}

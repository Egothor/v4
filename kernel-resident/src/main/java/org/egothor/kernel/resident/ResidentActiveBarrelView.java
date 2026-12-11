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

record ResidentActiveBarrelView(
        ResidentTransactionSourceId sourceId,
        ResidentTransactionSourceStatistics statistics,
        int compatibilityClass) implements ResidentTransactionSourceView {

    ResidentActiveBarrelView {
        sourceId = Objects.requireNonNull(sourceId, "sourceId");
        statistics = Objects.requireNonNull(statistics, "statistics");
        if (compatibilityClass < 0) {
            throw new IllegalArgumentException("Transaction source compatibility class must be non-negative.");
        }
        if (!sourceId.activeBarrel()) {
            throw new IllegalArgumentException("Active barrel view requires an active barrel source id.");
        }
        if (statistics.sourceKind() != ResidentTransactionSourceKind.ACTIVE_BARREL) {
            throw new IllegalArgumentException("Active barrel view requires active barrel statistics.");
        }
    }

    static ResidentActiveBarrelView create(
            final long barrelId,
            final long barrelGeneration,
            final int physicalDocumentCount,
            final int baseLiveDocumentCount) {
        return create(barrelId, barrelGeneration, physicalDocumentCount, baseLiveDocumentCount, 0);
    }

    static ResidentActiveBarrelView create(
            final long barrelId,
            final long barrelGeneration,
            final int physicalDocumentCount,
            final int baseLiveDocumentCount,
            final int compatibilityClass) {
        return new ResidentActiveBarrelView(
                ResidentTransactionSourceId.activeBarrel(barrelId, barrelGeneration),
                ResidentTransactionSourceStatistics.activeBarrel(physicalDocumentCount, baseLiveDocumentCount),
                compatibilityClass);
    }

    @Override
    public ResidentTransactionSourceKind sourceKind() {
        return ResidentTransactionSourceKind.ACTIVE_BARREL;
    }

    @Override
    public ResidentTransactionSourcePhase phase() {
        return ResidentTransactionSourcePhase.BASE_SNAPSHOT;
    }
}

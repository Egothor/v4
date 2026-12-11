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

record ResidentActiveBarrelWithPendingDeletesView(
        ResidentTransactionSourceId sourceId,
        ResidentTransactionSourceStatistics statistics,
        ResidentPendingDeleteOverlay pendingDeleteOverlay,
        int compatibilityClass) implements ResidentTransactionSourceView {

    ResidentActiveBarrelWithPendingDeletesView {
        sourceId = Objects.requireNonNull(sourceId, "sourceId");
        statistics = Objects.requireNonNull(statistics, "statistics");
        pendingDeleteOverlay = Objects.requireNonNull(pendingDeleteOverlay, "pendingDeleteOverlay");
        if (compatibilityClass < 0) {
            throw new IllegalArgumentException("Transaction source compatibility class must be non-negative.");
        }
        if (!sourceId.activeBarrel()) {
            throw new IllegalArgumentException("Pending delete view requires an active barrel source id.");
        }
        if (statistics.sourceKind() != ResidentTransactionSourceKind.ACTIVE_BARREL_WITH_PENDING_DELETES) {
            throw new IllegalArgumentException("Pending delete view requires pending-delete statistics.");
        }
        if (statistics.baseLiveDocumentCount() != pendingDeleteOverlay.baseLiveDocumentCount()
                || statistics.pendingDeletedLiveDocumentCount()
                != pendingDeleteOverlay.pendingDeletedLiveDocumentCount()) {
            throw new IllegalArgumentException("Pending delete overlay and statistics must match.");
        }
    }

    static ResidentActiveBarrelWithPendingDeletesView create(
            final long barrelId,
            final long barrelGeneration,
            final int physicalDocumentCount,
            final ResidentPendingDeleteOverlay pendingDeleteOverlay) {
        return create(barrelId, barrelGeneration, physicalDocumentCount, pendingDeleteOverlay, 0);
    }

    static ResidentActiveBarrelWithPendingDeletesView create(
            final long barrelId,
            final long barrelGeneration,
            final int physicalDocumentCount,
            final ResidentPendingDeleteOverlay pendingDeleteOverlay,
            final int compatibilityClass) {
        return new ResidentActiveBarrelWithPendingDeletesView(
                ResidentTransactionSourceId.activeBarrel(barrelId, barrelGeneration),
                ResidentTransactionSourceStatistics.activeBarrelWithPendingDeletes(
                        physicalDocumentCount,
                        pendingDeleteOverlay),
                pendingDeleteOverlay,
                compatibilityClass);
    }

    @Override
    public ResidentTransactionSourceKind sourceKind() {
        return ResidentTransactionSourceKind.ACTIVE_BARREL_WITH_PENDING_DELETES;
    }

    @Override
    public ResidentTransactionSourcePhase phase() {
        return ResidentTransactionSourcePhase.BASE_SNAPSHOT_DELETE_OVERLAY;
    }
}

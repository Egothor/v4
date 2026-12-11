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

record ResidentTransactionSourceStatistics(
        ResidentTransactionSourceKind sourceKind,
        int physicalDocumentCount,
        int baseLiveDocumentCount,
        int pendingDeletedLiveDocumentCount,
        int effectiveLiveDocumentCount,
        int effectiveDeletedDocumentCount,
        int effectiveDeletedRatioBasisPoints,
        int ghostCandidateDocumentCount) {

    private static final int FULL_RATIO_BASIS_POINTS = 10_000;

    ResidentTransactionSourceStatistics {
        sourceKind = Objects.requireNonNull(sourceKind, "sourceKind");
        validateNonNegative(
                physicalDocumentCount,
                baseLiveDocumentCount,
                pendingDeletedLiveDocumentCount,
                effectiveLiveDocumentCount,
                effectiveDeletedDocumentCount,
                effectiveDeletedRatioBasisPoints,
                ghostCandidateDocumentCount);
        if (effectiveDeletedRatioBasisPoints > FULL_RATIO_BASIS_POINTS) {
            throw new IllegalArgumentException("Effective deleted ratio cannot exceed 10000 basis points.");
        }
        validateShape(
                sourceKind,
                physicalDocumentCount,
                baseLiveDocumentCount,
                pendingDeletedLiveDocumentCount,
                effectiveLiveDocumentCount,
                effectiveDeletedDocumentCount,
                effectiveDeletedRatioBasisPoints,
                ghostCandidateDocumentCount);
    }

    static ResidentTransactionSourceStatistics activeBarrel(
            final int physicalDocumentCount,
            final int baseLiveDocumentCount) {
        validatePhysicalAndBaseLive(physicalDocumentCount, baseLiveDocumentCount);
        final int effectiveDeleted = Math.subtractExact(physicalDocumentCount, baseLiveDocumentCount);
        return new ResidentTransactionSourceStatistics(
                ResidentTransactionSourceKind.ACTIVE_BARREL,
                physicalDocumentCount,
                baseLiveDocumentCount,
                0,
                baseLiveDocumentCount,
                effectiveDeleted,
                deletedRatioBasisPoints(physicalDocumentCount, effectiveDeleted),
                0);
    }

    static ResidentTransactionSourceStatistics activeBarrelWithPendingDeletes(
            final int physicalDocumentCount,
            final ResidentPendingDeleteOverlay pendingDeleteOverlay) {
        final ResidentPendingDeleteOverlay overlay = Objects.requireNonNull(pendingDeleteOverlay, "pendingDeleteOverlay");
        validatePhysicalAndBaseLive(physicalDocumentCount, overlay.baseLiveDocumentCount());
        final int effectiveLive = overlay.effectiveLiveDocumentCount();
        final int effectiveDeleted = Math.subtractExact(physicalDocumentCount, effectiveLive);
        return new ResidentTransactionSourceStatistics(
                ResidentTransactionSourceKind.ACTIVE_BARREL_WITH_PENDING_DELETES,
                physicalDocumentCount,
                overlay.baseLiveDocumentCount(),
                overlay.pendingDeletedLiveDocumentCount(),
                effectiveLive,
                effectiveDeleted,
                deletedRatioBasisPoints(physicalDocumentCount, effectiveDeleted),
                0);
    }

    static ResidentTransactionSourceStatistics ghostBarrel(final int documentCount) {
        if (documentCount < 0) {
            throw new IllegalArgumentException("Ghost document count must be non-negative.");
        }
        return new ResidentTransactionSourceStatistics(
                ResidentTransactionSourceKind.GHOST_BARREL,
                documentCount,
                0,
                0,
                documentCount,
                0,
                0,
                documentCount);
    }

    private static void validateNonNegative(
            final int physicalDocumentCount,
            final int baseLiveDocumentCount,
            final int pendingDeletedLiveDocumentCount,
            final int effectiveLiveDocumentCount,
            final int effectiveDeletedDocumentCount,
            final int effectiveDeletedRatioBasisPoints,
            final int ghostCandidateDocumentCount) {
        if (physicalDocumentCount < 0 || baseLiveDocumentCount < 0 || pendingDeletedLiveDocumentCount < 0
                || effectiveLiveDocumentCount < 0 || effectiveDeletedDocumentCount < 0
                || effectiveDeletedRatioBasisPoints < 0 || ghostCandidateDocumentCount < 0) {
            throw new IllegalArgumentException("Transaction source statistics counts must be non-negative.");
        }
    }

    private static void validateShape(
            final ResidentTransactionSourceKind sourceKind,
            final int physicalDocumentCount,
            final int baseLiveDocumentCount,
            final int pendingDeletedLiveDocumentCount,
            final int effectiveLiveDocumentCount,
            final int effectiveDeletedDocumentCount,
            final int effectiveDeletedRatioBasisPoints,
            final int ghostCandidateDocumentCount) {
        final int expectedRatio = deletedRatioBasisPoints(physicalDocumentCount, effectiveDeletedDocumentCount);
        if (effectiveDeletedRatioBasisPoints != expectedRatio) {
            throw new IllegalArgumentException("Effective deleted ratio does not match effective deleted count.");
        }
        if (Math.addExact(effectiveLiveDocumentCount, effectiveDeletedDocumentCount) != physicalDocumentCount) {
            throw new IllegalArgumentException("Effective live and deleted counts must add up to physical count.");
        }
        if (sourceKind == ResidentTransactionSourceKind.GHOST_BARREL) {
            validateGhostShape(
                    physicalDocumentCount,
                    baseLiveDocumentCount,
                    pendingDeletedLiveDocumentCount,
                    effectiveLiveDocumentCount,
                    effectiveDeletedDocumentCount,
                    ghostCandidateDocumentCount);
        } else {
            validateActiveShape(
                    sourceKind,
                    physicalDocumentCount,
                    baseLiveDocumentCount,
                    pendingDeletedLiveDocumentCount,
                    effectiveLiveDocumentCount,
                    ghostCandidateDocumentCount);
        }
    }

    private static void validateGhostShape(
            final int physicalDocumentCount,
            final int baseLiveDocumentCount,
            final int pendingDeletedLiveDocumentCount,
            final int effectiveLiveDocumentCount,
            final int effectiveDeletedDocumentCount,
            final int ghostCandidateDocumentCount) {
        if (baseLiveDocumentCount != 0 || pendingDeletedLiveDocumentCount != 0
                || effectiveDeletedDocumentCount != 0 || effectiveLiveDocumentCount != physicalDocumentCount
                || ghostCandidateDocumentCount != physicalDocumentCount) {
            throw new IllegalArgumentException("Ghost statistics must describe always-live post-delete evidence.");
        }
    }

    private static void validateActiveShape(
            final ResidentTransactionSourceKind sourceKind,
            final int physicalDocumentCount,
            final int baseLiveDocumentCount,
            final int pendingDeletedLiveDocumentCount,
            final int effectiveLiveDocumentCount,
            final int ghostCandidateDocumentCount) {
        validatePhysicalAndBaseLive(physicalDocumentCount, baseLiveDocumentCount);
        if (ghostCandidateDocumentCount != 0) {
            throw new IllegalArgumentException("Active source statistics cannot carry ghost document counts.");
        }
        if (pendingDeletedLiveDocumentCount > baseLiveDocumentCount) {
            throw new IllegalArgumentException("Pending deleted live count cannot exceed base live count.");
        }
        if (effectiveLiveDocumentCount != baseLiveDocumentCount - pendingDeletedLiveDocumentCount) {
            throw new IllegalArgumentException("Effective live count must equal base live minus pending deletes.");
        }
        if (sourceKind == ResidentTransactionSourceKind.ACTIVE_BARREL && pendingDeletedLiveDocumentCount != 0) {
            throw new IllegalArgumentException("Unmodified active source statistics cannot carry pending deletes.");
        }
        if (sourceKind == ResidentTransactionSourceKind.ACTIVE_BARREL_WITH_PENDING_DELETES
                && pendingDeletedLiveDocumentCount == 0) {
            throw new IllegalArgumentException("Pending-delete active source statistics must carry pending deletes.");
        }
    }

    private static void validatePhysicalAndBaseLive(
            final int physicalDocumentCount,
            final int baseLiveDocumentCount) {
        if (physicalDocumentCount < 0 || baseLiveDocumentCount < 0) {
            throw new IllegalArgumentException("Physical and base live document counts must be non-negative.");
        }
        if (baseLiveDocumentCount > physicalDocumentCount) {
            throw new IllegalArgumentException("Base live document count cannot exceed physical document count.");
        }
    }

    private static int deletedRatioBasisPoints(
            final int physicalDocumentCount,
            final int effectiveDeletedDocumentCount) {
        if (physicalDocumentCount == 0) {
            return 0;
        }
        return Math.toIntExact(((long) effectiveDeletedDocumentCount * FULL_RATIO_BASIS_POINTS)
                / physicalDocumentCount);
    }

    int effectiveLiveRatioBasisPoints() {
        if (this.physicalDocumentCount == 0) {
            return 0;
        }
        return Math.toIntExact(((long) this.effectiveLiveDocumentCount * FULL_RATIO_BASIS_POINTS)
                / this.physicalDocumentCount);
    }
}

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

record ResidentDocumentKeyTransactionDiagnostics(
        ResidentPlannerEventType plannerEventType,
        ResidentPlannerEventOperation plannerEventOperation,
        long baseGeneration,
        long committedGeneration,
        long requestedAddDocumentCount,
        long acceptedAddDocumentCount,
        long requestedDeleteKeyCount,
        long matchedLiveDeleteCandidateCount,
        long requestedDeleteQueryCount,
        long deleteQueryCount,
        long enumeratedQueryCandidateCount,
        long uniqueLiveDeleteCandidateCount,
        long duplicateDeleteCandidateCount,
        long actualDeletedLiveDocumentCount,
        long missingDeleteKeyCount,
        int ghostCandidateCount,
        int adoptedGhostCount,
        int retainedActiveBarrelCount,
        int liveDocsOnlyBarrelCount,
        int affectedBarrelCount,
        int emittedBarrelCount,
        int queryUnsupportedFailClosedCount,
        String plannerPolicyId,
        int kMergeK,
        int kMergeStratumCount,
        int kMergeSelectedStratumCount,
        int galambos1998CompatibilityPartitionCount,
        int galambos1998PlacementIterationCount,
        int galambos1998DiscardedZeroLiveSourceCount,
        int galambos1998LowFillSelfCompactionCount,
        int selectedMergeThresholdBasisPoints,
        int selectedMergeSourceCount,
        int selectedActiveSourceCount,
        int selectedActiveWithPendingDeleteSourceCount,
        int selectedGhostSourceCount,
        int mergeGroupCount,
        int consumedActiveBarrelCount,
        ResidentTransactionMergeSkippedReason mergeSkippedReason,
        boolean staleBaseFailure) {

    ResidentDocumentKeyTransactionDiagnostics {
        plannerEventType = java.util.Objects.requireNonNull(plannerEventType, "plannerEventType");
        plannerEventOperation = java.util.Objects.requireNonNull(plannerEventOperation, "plannerEventOperation");
        if (plannerEventOperation.eventType() != plannerEventType) {
            throw new IllegalArgumentException("Planner event operation does not match planner event type.");
        }
        requireNonNegative("baseGeneration", baseGeneration);
        if (committedGeneration < -1L) {
            throw new IllegalArgumentException("committedGeneration must be -1 or non-negative.");
        }
        requireNonNegative("requestedAddDocumentCount", requestedAddDocumentCount);
        requireNonNegative("acceptedAddDocumentCount", acceptedAddDocumentCount);
        requireNonNegative("requestedDeleteKeyCount", requestedDeleteKeyCount);
        requireNonNegative("matchedLiveDeleteCandidateCount", matchedLiveDeleteCandidateCount);
        requireNonNegative("requestedDeleteQueryCount", requestedDeleteQueryCount);
        requireNonNegative("deleteQueryCount", deleteQueryCount);
        requireNonNegative("enumeratedQueryCandidateCount", enumeratedQueryCandidateCount);
        requireNonNegative("uniqueLiveDeleteCandidateCount", uniqueLiveDeleteCandidateCount);
        requireNonNegative("duplicateDeleteCandidateCount", duplicateDeleteCandidateCount);
        requireNonNegative("actualDeletedLiveDocumentCount", actualDeletedLiveDocumentCount);
        requireNonNegative("missingDeleteKeyCount", missingDeleteKeyCount);
        requireNonNegative("ghostCandidateCount", ghostCandidateCount);
        requireNonNegative("adoptedGhostCount", adoptedGhostCount);
        requireNonNegative("retainedActiveBarrelCount", retainedActiveBarrelCount);
        requireNonNegative("liveDocsOnlyBarrelCount", liveDocsOnlyBarrelCount);
        requireNonNegative("affectedBarrelCount", affectedBarrelCount);
        requireNonNegative("emittedBarrelCount", emittedBarrelCount);
        requireNonNegative("queryUnsupportedFailClosedCount", queryUnsupportedFailClosedCount);
        plannerPolicyId = java.util.Objects.requireNonNull(plannerPolicyId, "plannerPolicyId");
        if (plannerPolicyId.isBlank()) {
            throw new IllegalArgumentException("plannerPolicyId must not be blank.");
        }
        if (kMergeK != 0 && kMergeK < ResidentKMergeTransactionPolicy.MINIMUM_K) {
            throw new IllegalArgumentException("kMergeK must be zero for non-k planners or at least two.");
        }
        requireNonNegative("kMergeStratumCount", kMergeStratumCount);
        requireNonNegative("kMergeSelectedStratumCount", kMergeSelectedStratumCount);
        requireNonNegative("galambos1998CompatibilityPartitionCount", galambos1998CompatibilityPartitionCount);
        requireNonNegative("galambos1998PlacementIterationCount", galambos1998PlacementIterationCount);
        requireNonNegative("galambos1998DiscardedZeroLiveSourceCount", galambos1998DiscardedZeroLiveSourceCount);
        requireNonNegative("galambos1998LowFillSelfCompactionCount", galambos1998LowFillSelfCompactionCount);
        requireNonNegative("selectedMergeThresholdBasisPoints", selectedMergeThresholdBasisPoints);
        requireNonNegative("selectedMergeSourceCount", selectedMergeSourceCount);
        requireNonNegative("selectedActiveSourceCount", selectedActiveSourceCount);
        requireNonNegative(
                "selectedActiveWithPendingDeleteSourceCount",
                selectedActiveWithPendingDeleteSourceCount);
        requireNonNegative("selectedGhostSourceCount", selectedGhostSourceCount);
        requireNonNegative("mergeGroupCount", mergeGroupCount);
        requireNonNegative("consumedActiveBarrelCount", consumedActiveBarrelCount);
        mergeSkippedReason = java.util.Objects.requireNonNull(mergeSkippedReason, "mergeSkippedReason");
        if (selectedMergeThresholdBasisPoints > 10_000) {
            throw new IllegalArgumentException("selectedMergeThresholdBasisPoints cannot exceed 10000.");
        }
        if (kMergeSelectedStratumCount > kMergeStratumCount) {
            throw new IllegalArgumentException("kMergeSelectedStratumCount cannot exceed kMergeStratumCount.");
        }
        if (acceptedAddDocumentCount > requestedAddDocumentCount) {
            throw new IllegalArgumentException("acceptedAddDocumentCount cannot exceed requestedAddDocumentCount.");
        }
        if (deleteQueryCount > requestedDeleteQueryCount) {
            throw new IllegalArgumentException("deleteQueryCount cannot exceed requestedDeleteQueryCount.");
        }
        if (uniqueLiveDeleteCandidateCount > enumeratedQueryCandidateCount) {
            throw new IllegalArgumentException(
                    "uniqueLiveDeleteCandidateCount cannot exceed enumeratedQueryCandidateCount.");
        }
        if (duplicateDeleteCandidateCount > enumeratedQueryCandidateCount) {
            throw new IllegalArgumentException(
                    "duplicateDeleteCandidateCount cannot exceed enumeratedQueryCandidateCount.");
        }
        if (adoptedGhostCount > ghostCandidateCount) {
            throw new IllegalArgumentException("adoptedGhostCount cannot exceed ghostCandidateCount.");
        }
        if (liveDocsOnlyBarrelCount > retainedActiveBarrelCount) {
            throw new IllegalArgumentException("liveDocsOnlyBarrelCount cannot exceed retainedActiveBarrelCount.");
        }
        if (selectedGhostSourceCount > ghostCandidateCount) {
            throw new IllegalArgumentException("selectedGhostSourceCount cannot exceed ghostCandidateCount.");
        }
        if (consumedActiveBarrelCount > selectedActiveSourceCount + selectedActiveWithPendingDeleteSourceCount) {
            throw new IllegalArgumentException("consumedActiveBarrelCount cannot exceed selected active source count.");
        }
    }

    ResidentDocumentKeyTransactionDiagnostics withCommittedGeneration(final long generation) {
        return new ResidentDocumentKeyTransactionDiagnostics(
                this.plannerEventType,
                this.plannerEventOperation,
                this.baseGeneration,
                generation,
                this.requestedAddDocumentCount,
                this.acceptedAddDocumentCount,
                this.requestedDeleteKeyCount,
                this.matchedLiveDeleteCandidateCount,
                this.requestedDeleteQueryCount,
                this.deleteQueryCount,
                this.enumeratedQueryCandidateCount,
                this.uniqueLiveDeleteCandidateCount,
                this.duplicateDeleteCandidateCount,
                this.actualDeletedLiveDocumentCount,
                this.missingDeleteKeyCount,
                this.ghostCandidateCount,
                this.adoptedGhostCount,
                this.retainedActiveBarrelCount,
                this.liveDocsOnlyBarrelCount,
                this.affectedBarrelCount,
                this.emittedBarrelCount,
                this.queryUnsupportedFailClosedCount,
                this.plannerPolicyId,
                this.kMergeK,
                this.kMergeStratumCount,
                this.kMergeSelectedStratumCount,
                this.galambos1998CompatibilityPartitionCount,
                this.galambos1998PlacementIterationCount,
                this.galambos1998DiscardedZeroLiveSourceCount,
                this.galambos1998LowFillSelfCompactionCount,
                this.selectedMergeThresholdBasisPoints,
                this.selectedMergeSourceCount,
                this.selectedActiveSourceCount,
                this.selectedActiveWithPendingDeleteSourceCount,
                this.selectedGhostSourceCount,
                this.mergeGroupCount,
                this.consumedActiveBarrelCount,
                this.mergeSkippedReason,
                false);
    }

    ResidentDocumentKeyTransactionDiagnostics withStaleBaseFailure() {
        return new ResidentDocumentKeyTransactionDiagnostics(
                this.plannerEventType,
                this.plannerEventOperation,
                this.baseGeneration,
                -1L,
                this.requestedAddDocumentCount,
                this.acceptedAddDocumentCount,
                this.requestedDeleteKeyCount,
                this.matchedLiveDeleteCandidateCount,
                this.requestedDeleteQueryCount,
                this.deleteQueryCount,
                this.enumeratedQueryCandidateCount,
                this.uniqueLiveDeleteCandidateCount,
                this.duplicateDeleteCandidateCount,
                this.actualDeletedLiveDocumentCount,
                this.missingDeleteKeyCount,
                this.ghostCandidateCount,
                this.adoptedGhostCount,
                this.retainedActiveBarrelCount,
                this.liveDocsOnlyBarrelCount,
                this.affectedBarrelCount,
                this.emittedBarrelCount,
                this.queryUnsupportedFailClosedCount,
                this.plannerPolicyId,
                this.kMergeK,
                this.kMergeStratumCount,
                this.kMergeSelectedStratumCount,
                this.galambos1998CompatibilityPartitionCount,
                this.galambos1998PlacementIterationCount,
                this.galambos1998DiscardedZeroLiveSourceCount,
                this.galambos1998LowFillSelfCompactionCount,
                this.selectedMergeThresholdBasisPoints,
                this.selectedMergeSourceCount,
                this.selectedActiveSourceCount,
                this.selectedActiveWithPendingDeleteSourceCount,
                this.selectedGhostSourceCount,
                this.mergeGroupCount,
                this.consumedActiveBarrelCount,
                this.mergeSkippedReason,
                true);
    }

    private static void requireNonNegative(final String name, final long value) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}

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

record ResidentTransactionPlannerResult(
        ResidentTransactionPlan plan,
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
        ResidentTransactionMergeSkippedReason skippedReason) {

    ResidentTransactionPlannerResult {
        plan = Objects.requireNonNull(plan, "plan");
        plannerPolicyId = Objects.requireNonNull(plannerPolicyId, "plannerPolicyId");
        skippedReason = Objects.requireNonNull(skippedReason, "skippedReason");
        if (plannerPolicyId.isBlank()) {
            throw new IllegalArgumentException("Transaction planner policy id must not be blank.");
        }
        if (kMergeK != 0 && kMergeK < ResidentKMergeTransactionPolicy.MINIMUM_K) {
            throw new IllegalArgumentException("K-merge k must be zero for non-k planners or at least two.");
        }
        if (kMergeStratumCount < 0
                || kMergeSelectedStratumCount < 0
                || galambos1998CompatibilityPartitionCount < 0
                || galambos1998PlacementIterationCount < 0
                || galambos1998DiscardedZeroLiveSourceCount < 0
                || galambos1998LowFillSelfCompactionCount < 0
                || selectedMergeThresholdBasisPoints < 0
                || selectedMergeSourceCount < 0
                || selectedActiveSourceCount < 0
                || selectedActiveWithPendingDeleteSourceCount < 0
                || selectedGhostSourceCount < 0) {
            throw new IllegalArgumentException("Transaction planner counts must be non-negative.");
        }
        if (kMergeSelectedStratumCount > kMergeStratumCount) {
            throw new IllegalArgumentException("Selected k-merge stratum count cannot exceed stratum count.");
        }
        if (selectedMergeThresholdBasisPoints > 10_000) {
            throw new IllegalArgumentException("Selected merge threshold cannot exceed 10000 basis points.");
        }
    }

    boolean hasMergeGroup() {
        return !this.plan.mergeGroups().isEmpty();
    }
}

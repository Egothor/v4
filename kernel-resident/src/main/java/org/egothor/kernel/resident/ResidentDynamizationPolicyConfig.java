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

/**
 * Internal bounded configuration for read-only G10b planners.
 */
record ResidentDynamizationPolicyConfig(
        int tieredK,
        int maxTargetGroups,
        long stratumWidth,
        int budgetedDeleteRatioThresholdBasisPoints,
        int budgetedActiveBarrelCountThreshold,
        long budgetedRewriteBudget) {

    static final int FULL_RATIO_BASIS_POINTS = 10_000;
    static final int MAX_TIERED_K = 1_024;
    static final int MAX_TARGET_GROUPS = 1_024;
    static final long MAX_STRATUM_WIDTH = 1_000_000_000L;
    static final int MAX_ACTIVE_BARREL_COUNT_THRESHOLD = 1_000_000;
    static final long MAX_REWRITE_BUDGET = 1_000_000_000L;

    static ResidentDynamizationPolicyConfig defaults() {
        return new ResidentDynamizationPolicyConfig(3, 16, 8L, 2_500, 8, 1_024L);
    }

    ResidentDynamizationPolicyConfig {
        if (tieredK < 2 || tieredK > MAX_TIERED_K) {
            throw new IllegalArgumentException("tieredK must be in the range 2..1024: " + tieredK);
        }
        if (maxTargetGroups <= 0 || maxTargetGroups > MAX_TARGET_GROUPS) {
            throw new IllegalArgumentException(
                    "maxTargetGroups must be in the range 1..1024: " + maxTargetGroups);
        }
        if (stratumWidth <= 0L || stratumWidth > MAX_STRATUM_WIDTH) {
            throw new IllegalArgumentException(
                    "stratumWidth must be in the range 1..1000000000: " + stratumWidth);
        }
        if (budgetedDeleteRatioThresholdBasisPoints <= 0
                || budgetedDeleteRatioThresholdBasisPoints > FULL_RATIO_BASIS_POINTS) {
            throw new IllegalArgumentException(
                    "budgetedDeleteRatioThresholdBasisPoints must be in the range 1..10000: "
                            + budgetedDeleteRatioThresholdBasisPoints);
        }
        if (budgetedActiveBarrelCountThreshold < 1
                || budgetedActiveBarrelCountThreshold > MAX_ACTIVE_BARREL_COUNT_THRESHOLD) {
            throw new IllegalArgumentException(
                    "budgetedActiveBarrelCountThreshold must be in the range 1..1000000: "
                            + budgetedActiveBarrelCountThreshold);
        }
        if (budgetedRewriteBudget < 0L || budgetedRewriteBudget > MAX_REWRITE_BUDGET) {
            throw new IllegalArgumentException("budgetedRewriteBudget must be in the range 0..1000000000: "
                    + budgetedRewriteBudget);
        }
    }
}

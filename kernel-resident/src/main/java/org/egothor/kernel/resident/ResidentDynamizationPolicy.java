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
 * Immutable policy input controlling replacement strategy selection.
 *
 * <p>The policy is evaluated against manifest snapshots to decide when to trigger compaction of
 * heavily deleted barrels versus fan-in merges of small barrels. Instances are immutable and
 * effectively thread-safe for concurrent evaluation.</p>
 */
final class ResidentDynamizationPolicy {

    /**
     * Basis-point divisor for deletion ratio validation.
     */
    private static final int FULL_RATIO_BASIS_POINTS = 10_000;

    /**
     * Maximum number of source barrels that can participate in one merge replacement.
     */
    private final int maxFanIn;
    /**
     * Deletion ratio threshold in basis points that triggers barrel compaction.
     */
    private final int deletedRatioThresholdBasisPoints;
    /**
     * Merge pressure is considered only when barrel count exceeds this threshold.
     */
    private final int activeBarrelCountThreshold;

    /**
     * Creates an immutable dynamization policy.
     *
     * @param maxFanIn maximum number of source barrels consumed by merge strategy
     * @param deletedRatioThresholdBasisPoints deletion ratio threshold in basis points
     * @param activeBarrelCountThreshold minimum active barrel count required before merge pressure is evaluated
     */
    ResidentDynamizationPolicy(
            final int maxFanIn,
            final int deletedRatioThresholdBasisPoints,
            final int activeBarrelCountThreshold) {
        if (maxFanIn < 2) {
            throw new IllegalArgumentException("maxFanIn must be at least two: " + maxFanIn);
        }
        if (deletedRatioThresholdBasisPoints <= 0
                || deletedRatioThresholdBasisPoints > FULL_RATIO_BASIS_POINTS) {
            throw new IllegalArgumentException(
                    "deletedRatioThresholdBasisPoints must be in the range 1..10000: "
                            + deletedRatioThresholdBasisPoints);
        }
        if (activeBarrelCountThreshold < 1) {
            throw new IllegalArgumentException(
                    "activeBarrelCountThreshold must be positive: " + activeBarrelCountThreshold);
        }
        this.maxFanIn = maxFanIn;
        this.deletedRatioThresholdBasisPoints = deletedRatioThresholdBasisPoints;
        this.activeBarrelCountThreshold = activeBarrelCountThreshold;
    }

    /**
     * Returns maximum source barrel count for a replacement merge.
     *
     * @return fan-in bound
     */
    int maxFanIn() {
        return this.maxFanIn;
    }

    /**
     * Returns the deletion ratio threshold in basis points.
     *
     * @return threshold ratio in basis points
     */
    int deletedRatioThresholdBasisPoints() {
        return this.deletedRatioThresholdBasisPoints;
    }

    /**
     * Returns the minimum active barrel count before merge planning is considered.
     *
     * @return active barrel threshold
     */
    int activeBarrelCountThreshold() {
        return this.activeBarrelCountThreshold;
    }
}

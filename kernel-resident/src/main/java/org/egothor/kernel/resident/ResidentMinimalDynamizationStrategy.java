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

/**
 * Internal strategy that converts manifest state into one replacement plan per invocation.
 *
 * <p>This class is immutable and thread-safe: it stores only policy configuration and performs
 * deterministic candidate selection from provided state.</p>
 */
final class ResidentMinimalDynamizationStrategy {

    /**
     * Strategy that proposes a replacement plan using a minimal heuristic over manifest state.
     *
     * <p>The strategy selects at most one compacting candidate when a barrel has
     * deletions above the configured ratio threshold; otherwise it falls back to
     * fan-in merge candidates among all barrels. The policy is stateless and can
     * be reused for multiple proposal attempts.</p>
     */
    private final ResidentDynamizationPolicy policy;

    /**
     * Creates a reuse-safe strategy instance bound to a single policy configuration.
     *
     * @param policy immutable dynamization policy used for candidate selection
     */
    ResidentMinimalDynamizationStrategy(final ResidentDynamizationPolicy policy) {
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    /**
     * Proposes a replacement plan for the provided manifest state snapshot.
     *
     * @param state current manifest snapshot used as input
     * @return a replacement plan when criteria are met, or {@code null} when no work is required
     */
    ResidentReplacementPlan proposeReplacementPlan(final ResidentManifestState state) {
        Objects.requireNonNull(state, "state");
        final ResidentDynamizationCandidateSet candidates = ResidentDynamizationCandidateSet.from(state);
        final int compactionIndex =
                candidates.selectDeletedRatioCompactionCandidate(this.policy.deletedRatioThresholdBasisPoints());
        if (compactionIndex >= 0) {
            return ResidentReplacementPlan.compact(
                    state.generation().value(),
                    state.nextBarrelId(),
                    this.policy.maxFanIn(),
                    candidates.barrelId(compactionIndex));
        }
        final long[] mergeCandidateIds = candidates.selectMergePressureCandidates(this.policy);
        if (mergeCandidateIds.length == 0) {
            return null;
        }
        return ResidentReplacementPlan.merge(
                state.generation().value(),
                state.nextBarrelId(),
                this.policy.maxFanIn(),
                mergeCandidateIds);
    }
}

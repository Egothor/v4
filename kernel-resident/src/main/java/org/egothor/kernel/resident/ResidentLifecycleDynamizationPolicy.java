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
 * Internal opt-in policy for synchronous lifecycle-origin G10d triggers.
 */
record ResidentLifecycleDynamizationPolicy(
        boolean enabled,
        ResidentDynamizationStrategyFamily strategyFamily,
        ResidentDynamizationPolicyConfig policyConfig,
        int maxSourceBarrelsPerPlan,
        int maxSourceBarrelsPerTargetGroup,
        boolean compactionAllowed,
        boolean runAfterNewBarrel,
        boolean runAfterDeletedDocumentSet,
        boolean runAfterUpdatedDocumentSet,
        boolean runOnManual) {

    static final int MAX_SOURCE_BARRELS_PER_PLAN_LIMIT = 4_096;
    static final int MAX_SOURCE_BARRELS_PER_TARGET_GROUP_LIMIT = 512;

    static ResidentLifecycleDynamizationPolicy disabled() {
        return new ResidentLifecycleDynamizationPolicy(
                false,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                ResidentDynamizationPolicyConfig.defaults(),
                MAX_SOURCE_BARRELS_PER_PLAN_LIMIT,
                MAX_SOURCE_BARRELS_PER_TARGET_GROUP_LIMIT,
                true,
                false,
                false,
                false,
                false);
    }

    ResidentLifecycleDynamizationPolicy {
        strategyFamily = Objects.requireNonNull(strategyFamily, "strategyFamily");
        policyConfig = Objects.requireNonNull(policyConfig, "policyConfig");
        if (maxSourceBarrelsPerPlan <= 0
                || maxSourceBarrelsPerPlan > MAX_SOURCE_BARRELS_PER_PLAN_LIMIT) {
            throw new IllegalArgumentException(
                    "maxSourceBarrelsPerPlan must be in the range 1..4096: "
                            + maxSourceBarrelsPerPlan);
        }
        if (maxSourceBarrelsPerTargetGroup <= 0
                || maxSourceBarrelsPerTargetGroup > MAX_SOURCE_BARRELS_PER_TARGET_GROUP_LIMIT) {
            throw new IllegalArgumentException(
                    "maxSourceBarrelsPerTargetGroup must be in the range 1..512: "
                            + maxSourceBarrelsPerTargetGroup);
        }
        if (maxSourceBarrelsPerTargetGroup > maxSourceBarrelsPerPlan) {
            throw new IllegalArgumentException(
                    "maxSourceBarrelsPerTargetGroup must not exceed maxSourceBarrelsPerPlan.");
        }
    }

    boolean enabledFor(final ResidentDynamizationTrigger trigger) {
        Objects.requireNonNull(trigger, "trigger");
        return switch (trigger) {
            case ON_NEW_BARREL -> this.runAfterNewBarrel;
            case ON_DELETED_DOCUMENT_SET -> this.runAfterDeletedDocumentSet;
            case ON_UPDATED_DOCUMENT_SET -> this.runAfterUpdatedDocumentSet;
            case ON_MANUAL_REORGANIZE -> this.runOnManual;
            case ON_REOPEN_DIAGNOSTIC, ON_ACTIVE_BARREL_COUNT_THRESHOLD, ON_DELETE_RATIO_THRESHOLD -> false;
        };
    }
}

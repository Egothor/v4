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

package org.egothor.kernel.resident.internal.posting;

import java.util.Arrays;

/**
 * Immutable non-persistent G5 planning probe result for resident build evidence.
 */
final class ResidentG5BuildPlanningResult {

    private static final ResidentG5LogicalPagePlanSet[] EMPTY_PLAN_SETS = new ResidentG5LogicalPagePlanSet[0];

    private final ResidentG5LogicalPagePlanSet[] planSets;

    ResidentG5BuildPlanningResult(final ResidentG5LogicalPagePlanSet[] planSets) {
        if (planSets == null) {
            throw new NullPointerException("planSets");
        }
        this.planSets = planSets.length == 0 ? EMPTY_PLAN_SETS : Arrays.copyOf(planSets, planSets.length);
        for (ResidentG5LogicalPagePlanSet planSet : this.planSets) {
            if (planSet == null) {
                throw new NullPointerException("planSet");
            }
            if (!planSet.owner().ordinaryFieldTerm()) {
                throw new ResidentG5PlanningException("Resident build planning probes support only field-term owners.");
            }
        }
    }

    int ownerCount() {
        return this.planSets.length;
    }

    ResidentG5PageOwner owner(final int ownerIndex) {
        return planSet(ownerIndex).owner();
    }

    ResidentG5LogicalPagePlanSet planSet(final int ownerIndex) {
        if (ownerIndex < 0 || ownerIndex >= this.planSets.length) {
            throw new IndexOutOfBoundsException("G5 build planning owner index is outside the result range.");
        }
        return this.planSets[ownerIndex];
    }

    int totalLogicalPageCount() {
        int count = 0;
        for (ResidentG5LogicalPagePlanSet planSet : this.planSets) {
            count = Math.addExact(count, planSet.pageCount());
        }
        return count;
    }

    ResidentG5LogicalPagePlanSet[] planSetsCopy() {
        return Arrays.copyOf(this.planSets, this.planSets.length);
    }
}

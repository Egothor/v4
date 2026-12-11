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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Read-only G10b reorganization plan. The plan is not executable by itself.
 */
record ResidentReorganizationPlan(
        long baseManifestGeneration,
        ResidentDynamizationStrategyFamily strategyFamily,
        ResidentDynamizationTrigger trigger,
        ResidentReorganizationPlanStatus status,
        long estimatedRewriteCost,
        long estimatedBenefit,
        long[] sourceBarrelIds,
        long[] retainedBarrelIds,
        List<ResidentReorganizationTargetGroup> targetGroups,
        ResidentDynamizationPlanningDiagnostics diagnostics,
        Set<ResidentReorganizationReason> reasonCodes) {

    ResidentReorganizationPlan {
        if (baseManifestGeneration < 0L) {
            throw new IllegalArgumentException("baseManifestGeneration must be non-negative.");
        }
        strategyFamily = Objects.requireNonNull(strategyFamily, "strategyFamily");
        trigger = Objects.requireNonNull(trigger, "trigger");
        status = Objects.requireNonNull(status, "status");
        if (estimatedRewriteCost < 0L || estimatedBenefit < 0L) {
            throw new IllegalArgumentException("Plan estimates must be non-negative.");
        }
        sourceBarrelIds = copySortedIds(sourceBarrelIds, "sourceBarrelIds");
        retainedBarrelIds = copySortedIds(retainedBarrelIds, "retainedBarrelIds");
        targetGroups = immutableTargetGroups(targetGroups);
        diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        reasonCodes = immutableReasons(reasonCodes);
        validateSourceUniqueness(targetGroups);
        validatePlanConsistency(status, sourceBarrelIds, retainedBarrelIds, targetGroups);
    }

    @Override
    public long[] sourceBarrelIds() {
        return this.sourceBarrelIds.clone();
    }

    @Override
    public long[] retainedBarrelIds() {
        return this.retainedBarrelIds.clone();
    }

    boolean hasTargetGroups() {
        return !this.targetGroups.isEmpty();
    }

    private static long[] copySortedIds(final long[] values, final String name) {
        Objects.requireNonNull(values, name);
        final long[] copy = values.clone();
        long previous = -1L;
        for (final long value : copy) {
            if (value < 0L) {
                throw new IllegalArgumentException(name + " must contain non-negative ids.");
            }
            if (value <= previous) {
                throw new IllegalArgumentException(name + " must be strictly increasing.");
            }
            previous = value;
        }
        return copy;
    }

    private static List<ResidentReorganizationTargetGroup> immutableTargetGroups(
            final List<ResidentReorganizationTargetGroup> input) {
        Objects.requireNonNull(input, "targetGroups");
        final ArrayList<ResidentReorganizationTargetGroup> copy = new ArrayList<>(input.size());
        for (final ResidentReorganizationTargetGroup targetGroup : input) {
            copy.add(Objects.requireNonNull(targetGroup, "targetGroup"));
        }
        return List.copyOf(copy);
    }

    private static Set<ResidentReorganizationReason> immutableReasons(
            final Set<ResidentReorganizationReason> input) {
        Objects.requireNonNull(input, "reasonCodes");
        if (input.isEmpty()) {
            return Set.of();
        }
        final EnumSet<ResidentReorganizationReason> copy = EnumSet.noneOf(ResidentReorganizationReason.class);
        copy.addAll(input);
        return Set.copyOf(copy);
    }

    private static void validateSourceUniqueness(final List<ResidentReorganizationTargetGroup> groups) {
        final ArrayList<Long> observed = new ArrayList<>();
        for (final ResidentReorganizationTargetGroup group : groups) {
            final long[] sourceIds = group.sourceBarrelIds();
            for (final long sourceId : sourceIds) {
                if (observed.contains(sourceId)) {
                    throw new IllegalArgumentException("Plan source barrel appears in multiple target groups.");
                }
                observed.add(sourceId);
            }
        }
    }

    private static void validatePlanConsistency(
            final ResidentReorganizationPlanStatus status,
            final long[] sourceBarrelIds,
            final long[] retainedBarrelIds,
            final List<ResidentReorganizationTargetGroup> groups) {
        if (groups.isEmpty() && status != ResidentReorganizationPlanStatus.NO_ACTION) {
            throw new IllegalArgumentException("Plan without target groups must have NO_ACTION status.");
        }
        if (!groups.isEmpty() && status != ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN) {
            throw new IllegalArgumentException("Plan with target groups must have VALID_READ_ONLY_PLAN status.");
        }
        if (!Arrays.equals(sourceBarrelIds, unionSourceIds(groups))) {
            throw new IllegalArgumentException("Top-level source ids must match target group sources.");
        }
        for (final long sourceBarrelId : sourceBarrelIds) {
            for (final long retainedBarrelId : retainedBarrelIds) {
                if (sourceBarrelId == retainedBarrelId) {
                    throw new IllegalArgumentException("Source and retained barrel ids must be disjoint.");
                }
            }
        }
    }

    private static long[] unionSourceIds(final List<ResidentReorganizationTargetGroup> groups) {
        int sourceCount = 0;
        for (final ResidentReorganizationTargetGroup group : groups) {
            sourceCount += group.sourceBarrelIds().length;
        }
        final long[] union = new long[sourceCount];
        int output = 0;
        for (final ResidentReorganizationTargetGroup group : groups) {
            final long[] sourceBarrelIds = group.sourceBarrelIds();
            for (final long sourceBarrelId : sourceBarrelIds) {
                union[output] = sourceBarrelId;
                output++;
            }
        }
        Arrays.sort(union);
        return union;
    }
}

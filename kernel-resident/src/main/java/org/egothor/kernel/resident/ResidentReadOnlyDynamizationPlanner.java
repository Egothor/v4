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
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;

/**
 * Internal read-only G10b planner for resident dynamization diagnostics.
 */
final class ResidentReadOnlyDynamizationPlanner {

    ResidentReorganizationPlan plan(
            final ResidentDynamizationSnapshot snapshot,
            final ResidentDynamizationStrategyFamily strategyFamily) {
        if (snapshot == null) {
            throw new NullPointerException("snapshot");
        }
        if (strategyFamily == null) {
            throw new NullPointerException("strategyFamily");
        }
        return switch (strategyFamily) {
            case TIERED_K_WAY -> planTiered(snapshot);
            case BUDGETED_STRATIFIED -> planBudgeted(snapshot);
            case K_MERGE_CAPACITY_STRATIFIED -> planKMergeCapacityStratified(snapshot);
            case GALAMBOS1998 -> planGalambos1998(snapshot);
        };
    }

    private ResidentReorganizationPlan planTiered(final ResidentDynamizationSnapshot snapshot) {
        final boolean[] selected = new boolean[snapshot.activeBarrelCount()];
        final ArrayList<ResidentReorganizationTargetGroup> groups = new ArrayList<>();
        final EnumSet<ResidentReorganizationReason> reasons = EnumSet.noneOf(ResidentReorganizationReason.class);
        while (groups.size() < snapshot.policyConfig().maxTargetGroups()) {
            final int first = firstTieredCandidate(snapshot, selected);
            if (first < 0) {
                break;
            }
            groups.add(targetGroup(
                    snapshot,
                    selected,
                    first,
                    snapshot.policyConfig().tieredK(),
                    ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS,
                    ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT));
            reasons.add(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT);
        }
        if (groups.isEmpty()) {
            reasons.add(ResidentReorganizationReason.INSUFFICIENT_COMPATIBLE_BARRELS);
        }
        return buildPlan(snapshot, ResidentDynamizationStrategyFamily.TIERED_K_WAY, groups, selected, reasons);
    }

    private ResidentReorganizationPlan planBudgeted(final ResidentDynamizationSnapshot snapshot) {
        final boolean[] selected = new boolean[snapshot.activeBarrelCount()];
        final ArrayList<ResidentReorganizationTargetGroup> groups = new ArrayList<>();
        final EnumSet<ResidentReorganizationReason> reasons = EnumSet.noneOf(ResidentReorganizationReason.class);
        final int deleteHeavy = deleteHeavyCandidate(snapshot);
        if (deleteHeavy >= 0) {
            final long rewriteCost = snapshot.barrels().get(deleteHeavy).plannerEstimate().estimatedRewriteCost();
            if (rewriteCost <= snapshot.policyConfig().budgetedRewriteBudget()) {
                groups.add(targetGroup(
                        snapshot,
                        selected,
                        deleteHeavy,
                        1,
                        ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL,
                        ResidentReorganizationReason.DELETE_RATIO_OVER_THRESHOLD));
                reasons.add(ResidentReorganizationReason.DELETE_RATIO_OVER_THRESHOLD);
                reasons.add(ResidentReorganizationReason.REWRITE_BUDGET_AVAILABLE);
                return buildPlan(
                        snapshot,
                        ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED,
                        groups,
                        selected,
                        reasons);
            }
            reasons.add(ResidentReorganizationReason.REWRITE_BUDGET_EXCEEDED);
        }
        if (snapshot.activeBarrelCount() > snapshot.policyConfig().budgetedActiveBarrelCountThreshold()) {
            final int first = firstBudgetedFanOutCandidate(snapshot);
            if (first >= 0) {
                final int count = budgetedFanOutCount(snapshot, first);
                if (count >= 2) {
                    groups.add(targetGroup(
                            snapshot,
                            selected,
                            first,
                            count,
                            ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS,
                            ResidentReorganizationReason.ACTIVE_BARREL_FAN_OUT_OVER_THRESHOLD));
                    reasons.add(ResidentReorganizationReason.ACTIVE_BARREL_FAN_OUT_OVER_THRESHOLD);
                    reasons.add(ResidentReorganizationReason.REWRITE_BUDGET_AVAILABLE);
                }
            }
        }
        if (groups.isEmpty() && reasons.isEmpty()) {
            reasons.add(ResidentReorganizationReason.NO_ELIGIBLE_SOURCE_BARRELS);
        }
        return buildPlan(
                snapshot,
                ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED,
                groups,
                selected,
                reasons);
    }

    private ResidentReorganizationPlan planKMergeCapacityStratified(final ResidentDynamizationSnapshot snapshot) {
        final boolean[] selected = new boolean[snapshot.activeBarrelCount()];
        final ArrayList<ResidentReorganizationTargetGroup> groups = new ArrayList<>();
        final EnumSet<ResidentReorganizationReason> reasons = EnumSet.noneOf(ResidentReorganizationReason.class);
        final ResidentKMergeTransactionPolicy kMergePolicy =
                ResidentKMergeTransactionPolicy.of(snapshot.policyConfig().tieredK());
        final ArrayList<ResidentTransactionSourceView> activeViews =
                new ArrayList<>(snapshot.activeBarrelCount());
        final HashMap<Long, ResidentBarrelDynamizationStatistics> rowsByBarrelId =
                new HashMap<>(snapshot.activeBarrelCount() * 2);
        int zeroLiveTargetCount = 0;
        for (final ResidentBarrelDynamizationStatistics row : snapshot.barrels()) {
            activeViews.add(ResidentActiveBarrelView.create(
                    row.staticStatistics().barrelId(),
                    row.staticStatistics().barrelGeneration(),
                    row.staticStatistics().maxDoc(),
                    row.generationStatistics().liveDocCount(),
                    row.compatibilityGroupId()));
            rowsByBarrelId.put(Long.valueOf(row.staticStatistics().barrelId()), row);
            if (row.generationStatistics().liveDocCount() == 0 && row.staticStatistics().maxDoc() > 0) {
                zeroLiveTargetCount++;
            }
        }
        final ResidentTransactionPlannerResult result = new ResidentKMergeTransactionPlanner(kMergePolicy).plan(
                snapshot.baseManifestGeneration(),
                activeViews,
                List.of(),
                ResidentTransactionMergePolicy.defaults());
        if (Math.addExact(zeroLiveTargetCount, result.plan().mergeGroups().size())
                > snapshot.policyConfig().maxTargetGroups()) {
            reasons.add(ResidentReorganizationReason.K_MERGE_GROUP_COUNT_OVER_POLICY_LIMIT);
            return buildPlan(
                    snapshot,
                    ResidentDynamizationStrategyFamily.K_MERGE_CAPACITY_STRATIFIED,
                    groups,
                    selected,
                    reasons);
        }

        for (final ResidentTransactionSourceView sourceView : result.plan().discardedZeroLiveActiveViews()) {
            if (sourceView.statistics().physicalDocumentCount() > 0) {
                groups.add(kMergeTargetGroup(
                        rowsByBarrelId,
                        selected,
                        List.of(sourceView),
                        kMergePolicy.k(),
                        ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL,
                        ResidentReorganizationReason.K_MERGE_ZERO_LIVE_RETIREMENT));
                reasons.add(ResidentReorganizationReason.K_MERGE_ZERO_LIVE_RETIREMENT);
            }
        }
        for (final ResidentTransactionMergeGroup mergeGroup : result.plan().mergeGroups()) {
                groups.add(kMergeTargetGroup(
                        rowsByBarrelId,
                        selected,
                        mergeGroup.sourceViews(),
                        kMergePolicy.k(),
                        ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS,
                        ResidentReorganizationReason.K_MERGE_CAPACITY_STRATUM_OVER_LIMIT));
            reasons.add(ResidentReorganizationReason.K_MERGE_CAPACITY_STRATUM_OVER_LIMIT);
        }
        if (groups.isEmpty() && reasons.isEmpty()) {
            reasons.add(ResidentReorganizationReason.NO_ELIGIBLE_SOURCE_BARRELS);
        }
        return buildPlan(
                snapshot,
                ResidentDynamizationStrategyFamily.K_MERGE_CAPACITY_STRATIFIED,
                groups,
                selected,
                reasons);
    }

    private ResidentReorganizationPlan planGalambos1998(final ResidentDynamizationSnapshot snapshot) {
        final boolean[] selected = new boolean[snapshot.activeBarrelCount()];
        final ArrayList<ResidentReorganizationTargetGroup> groups = new ArrayList<>();
        final EnumSet<ResidentReorganizationReason> reasons = EnumSet.noneOf(ResidentReorganizationReason.class);
        final ResidentGalambos1998TransactionPolicy galambosPolicy =
                ResidentGalambos1998TransactionPolicy.defaults();
        if (snapshot.activeBarrelCount() > galambosPolicy.maxSourceViews()) {
            reasons.add(ResidentReorganizationReason.SOURCE_COUNT_OVER_POLICY_LIMIT);
            return buildPlan(snapshot, ResidentDynamizationStrategyFamily.GALAMBOS1998, groups, selected, reasons);
        }

        final ArrayList<ResidentTransactionSourceView> activeViews =
                new ArrayList<>(snapshot.activeBarrelCount());
        for (final ResidentBarrelDynamizationStatistics row : snapshot.barrels()) {
            activeViews.add(ResidentActiveBarrelView.create(
                    row.staticStatistics().barrelId(),
                    row.staticStatistics().barrelGeneration(),
                    row.staticStatistics().maxDoc(),
                    row.generationStatistics().liveDocCount(),
                    row.compatibilityGroupId()));
        }
        final ResidentTransactionPlannerResult result = new ResidentGalambos1998TransactionPlanner(
                galambosPolicy).plan(
                        snapshot.baseManifestGeneration(),
                        activeViews,
                        List.of(),
                        ResidentTransactionMergePolicy.defaults());

        for (final ResidentTransactionSourceView sourceView : result.plan().discardedZeroLiveActiveViews()) {
            if (sourceView.statistics().physicalDocumentCount() > 0) {
                groups.add(galambosTargetGroup(
                        snapshot,
                        selected,
                        List.of(sourceView),
                        ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL,
                        ResidentReorganizationReason.GALAMBOS1998_ZERO_LIVE_RETIREMENT));
                reasons.add(ResidentReorganizationReason.GALAMBOS1998_ZERO_LIVE_RETIREMENT);
            }
        }
        for (final ResidentTransactionMergeGroup mergeGroup : result.plan().mergeGroups()) {
            final List<ResidentTransactionSourceView> sourceViews = mergeGroup.sourceViews();
            final ResidentReorganizationAction action = sourceViews.size() == 1
                    ? ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL
                    : ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS;
            final ResidentReorganizationReason reason = sourceViews.size() == 1
                    ? ResidentReorganizationReason.GALAMBOS1998_LOW_FILL_SELF_COMPACTION
                    : ResidentReorganizationReason.GALAMBOS1998_PLACEMENT_CONFLICT;
            groups.add(galambosTargetGroup(snapshot, selected, sourceViews, action, reason));
            reasons.add(reason);
        }
        if (groups.isEmpty() && reasons.isEmpty()) {
            reasons.add(ResidentReorganizationReason.NO_ELIGIBLE_SOURCE_BARRELS);
        }
        return buildPlan(snapshot, ResidentDynamizationStrategyFamily.GALAMBOS1998, groups, selected, reasons);
    }

    private int firstTieredCandidate(final ResidentDynamizationSnapshot snapshot, final boolean[] selected) {
        for (int index = 0; index < snapshot.activeBarrelCount(); index++) {
            if (selected[index]) {
                continue;
            }
            if (sameTieredCandidateCount(snapshot, selected, index) >= snapshot.policyConfig().tieredK()) {
                return index;
            }
        }
        return -1;
    }

    private int sameTieredCandidateCount(
            final ResidentDynamizationSnapshot snapshot,
            final boolean[] selected,
            final int first) {
        final ResidentBarrelDynamizationStatistics firstRow = snapshot.barrels().get(first);
        int count = 0;
        for (int index = first; index < snapshot.activeBarrelCount(); index++) {
            if (selected[index]) {
                continue;
            }
            final ResidentBarrelDynamizationStatistics row = snapshot.barrels().get(index);
            if (row.compatibilityGroupId() == firstRow.compatibilityGroupId()
                    && row.plannerEstimate().stratum() == firstRow.plannerEstimate().stratum()) {
                count++;
            }
        }
        return count;
    }

    private int deleteHeavyCandidate(final ResidentDynamizationSnapshot snapshot) {
        int selectedIndex = -1;
        int selectedRatio = -1;
        long selectedRewriteCost = Long.MAX_VALUE;
        for (int index = 0; index < snapshot.activeBarrelCount(); index++) {
            final ResidentBarrelDynamizationStatistics row = snapshot.barrels().get(index);
            final int ratio = row.generationStatistics().deletedRatioBasisPoints();
            if (ratio < snapshot.policyConfig().budgetedDeleteRatioThresholdBasisPoints()) {
                continue;
            }
            final long rewriteCost = row.plannerEstimate().estimatedRewriteCost();
            final long barrelId = row.staticStatistics().barrelId();
            if (selectedIndex < 0
                    || ratio > selectedRatio
                    || (ratio == selectedRatio && rewriteCost < selectedRewriteCost)
                    || (ratio == selectedRatio
                    && rewriteCost == selectedRewriteCost
                    && barrelId < snapshot.barrels().get(selectedIndex).staticStatistics().barrelId())) {
                selectedIndex = index;
                selectedRatio = ratio;
                selectedRewriteCost = rewriteCost;
            }
        }
        return selectedIndex;
    }

    private int firstBudgetedFanOutCandidate(final ResidentDynamizationSnapshot snapshot) {
        for (int index = 0; index < snapshot.activeBarrelCount(); index++) {
            if (budgetedFanOutCount(snapshot, index) >= 2) {
                return index;
            }
        }
        return -1;
    }

    private int budgetedFanOutCount(final ResidentDynamizationSnapshot snapshot, final int first) {
        final int compatibilityGroupId = snapshot.barrels().get(first).compatibilityGroupId();
        final long budget = snapshot.policyConfig().budgetedRewriteBudget();
        long cost = 0L;
        int count = 0;
        for (int index = first; index < snapshot.activeBarrelCount(); index++) {
            final ResidentBarrelDynamizationStatistics row = snapshot.barrels().get(index);
            if (row.compatibilityGroupId() != compatibilityGroupId) {
                continue;
            }
            final long nextCost = Math.addExact(cost, row.plannerEstimate().estimatedRewriteCost());
            if (nextCost > budget) {
                break;
            }
            cost = nextCost;
            count++;
            if (count == snapshot.policyConfig().tieredK()) {
                break;
            }
        }
        return count;
    }

    private ResidentReorganizationTargetGroup targetGroup(
            final ResidentDynamizationSnapshot snapshot,
            final boolean[] selected,
            final int first,
            final int count,
            final ResidentReorganizationAction action,
            final ResidentReorganizationReason reason) {
        final ResidentBarrelDynamizationStatistics firstRow = snapshot.barrels().get(first);
        final long[] sourceIds = new long[count];
        final long[] sourceGenerations = new long[count];
        long rewriteCost = 0L;
        long benefit = 0L;
        long documentBudget = 0L;
        long byteBudget = 0L;
        int output = 0;
        for (int index = first; index < snapshot.activeBarrelCount() && output < count; index++) {
            if (selected[index]) {
                continue;
            }
            final ResidentBarrelDynamizationStatistics row = snapshot.barrels().get(index);
            if (row.compatibilityGroupId() != firstRow.compatibilityGroupId()) {
                continue;
            }
            if (action == ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS
                    && reason == ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT
                    && row.plannerEstimate().stratum() != firstRow.plannerEstimate().stratum()) {
                continue;
            }
            selected[index] = true;
            sourceIds[output] = row.staticStatistics().barrelId();
            sourceGenerations[output] = row.staticStatistics().barrelGeneration();
            rewriteCost = Math.addExact(rewriteCost, row.plannerEstimate().estimatedRewriteCost());
            benefit = Math.addExact(benefit, row.plannerEstimate().estimatedBenefit());
            documentBudget = Math.addExact(documentBudget, row.generationStatistics().liveDocCount());
            byteBudget = Math.addExact(byteBudget, Math.max(0L, row.staticStatistics().totalOwnedBytes()));
            output++;
        }
        if (output != count) {
            throw new IllegalStateException("Planner selected fewer source barrels than requested.");
        }
        return new ResidentReorganizationTargetGroup(
                action,
                firstRow.compatibilityGroupId(),
                firstRow.plannerEstimate().stratum(),
                documentBudget,
                byteBudget,
                rewriteCost,
                benefit,
                sourceIds,
                sourceGenerations,
                EnumSet.of(reason));
    }

    private ResidentReorganizationTargetGroup kMergeTargetGroup(
            final HashMap<Long, ResidentBarrelDynamizationStatistics> rowsByBarrelId,
            final boolean[] selected,
            final List<ResidentTransactionSourceView> sourceViews,
            final int k,
            final ResidentReorganizationAction action,
            final ResidentReorganizationReason reason) {
        final int count = sourceViews.size();
        final long[] sourceIds = new long[count];
        final long[] sourceGenerations = new long[count];
        long rewriteCost = 0L;
        long benefit = 0L;
        long documentBudget = 0L;
        long byteBudget = 0L;
        int compatibilityGroupId = -1;
        for (int index = 0; index < count; index++) {
            final ResidentTransactionSourceView sourceView = sourceViews.get(index);
            final ResidentBarrelDynamizationStatistics row = rowsByBarrelId.get(
                    Long.valueOf(sourceView.sourceId().id()));
            if (row == null) {
                throw new IllegalArgumentException("K-merge ordinary source statistics are unavailable.");
            }
            if (compatibilityGroupId < 0) {
                compatibilityGroupId = row.compatibilityGroupId();
            } else if (compatibilityGroupId != row.compatibilityGroupId()) {
                throw new IllegalArgumentException("K-merge ordinary group crosses compatibility classes.");
            }
            if (selected[row.staticStatistics().manifestOrder()]) {
                throw new IllegalArgumentException("K-merge ordinary source appears in multiple target groups.");
            }
            selected[row.staticStatistics().manifestOrder()] = true;
            sourceIds[index] = row.staticStatistics().barrelId();
            sourceGenerations[index] = row.staticStatistics().barrelGeneration();
            rewriteCost = Math.addExact(rewriteCost, row.plannerEstimate().estimatedRewriteCost());
            benefit = Math.addExact(benefit, row.plannerEstimate().estimatedBenefit());
            documentBudget = Math.addExact(documentBudget, row.generationStatistics().liveDocCount());
            byteBudget = Math.addExact(byteBudget, Math.max(0L, row.staticStatistics().totalOwnedBytes()));
        }
        final long targetStratum = kMergeTargetStratum(k, action, documentBudget);
        return new ResidentReorganizationTargetGroup(
                action,
                compatibilityGroupId,
                targetStratum,
                documentBudget,
                byteBudget,
                rewriteCost,
                benefit,
                sourceIds,
                sourceGenerations,
                EnumSet.of(reason));
    }

    private static long kMergeTargetStratum(
            final int k,
            final ResidentReorganizationAction action,
            final long plannedLiveDocumentCount) {
        if (action == ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL) {
            return 0L;
        }
        if (plannedLiveDocumentCount <= 0L || plannedLiveDocumentCount > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("K-merge ordinary target capacity is outside the supported range.");
        }
        return ResidentKMergeTransactionPlanner.stratumIndex(k, (int) plannedLiveDocumentCount);
    }

    private ResidentReorganizationTargetGroup galambosTargetGroup(
            final ResidentDynamizationSnapshot snapshot,
            final boolean[] selected,
            final List<ResidentTransactionSourceView> sourceViews,
            final ResidentReorganizationAction action,
            final ResidentReorganizationReason reason) {
        final int count = sourceViews.size();
        final long[] sourceIds = new long[count];
        final long[] sourceGenerations = new long[count];
        long rewriteCost = 0L;
        long benefit = 0L;
        long documentBudget = 0L;
        long byteBudget = 0L;
        long targetStratum = 0L;
        int compatibilityGroupId = -1;
        for (int index = 0; index < count; index++) {
            final ResidentTransactionSourceView sourceView = sourceViews.get(index);
            final ResidentBarrelDynamizationStatistics row = snapshotStatistics(
                    snapshot,
                    sourceView.sourceId().id());
            if (compatibilityGroupId < 0) {
                compatibilityGroupId = row.compatibilityGroupId();
            } else if (compatibilityGroupId != row.compatibilityGroupId()) {
                throw new IllegalArgumentException("Galambos1998 ordinary group crosses compatibility classes.");
            }
            selected[row.staticStatistics().manifestOrder()] = true;
            sourceIds[index] = row.staticStatistics().barrelId();
            sourceGenerations[index] = row.staticStatistics().barrelGeneration();
            rewriteCost = Math.addExact(rewriteCost, row.plannerEstimate().estimatedRewriteCost());
            benefit = Math.addExact(benefit, row.plannerEstimate().estimatedBenefit());
            documentBudget = Math.addExact(documentBudget, row.generationStatistics().liveDocCount());
            byteBudget = Math.addExact(byteBudget, Math.max(0L, row.staticStatistics().totalOwnedBytes()));
            targetStratum = Math.max(targetStratum, row.plannerEstimate().stratum());
        }
        return new ResidentReorganizationTargetGroup(
                action,
                compatibilityGroupId,
                targetStratum,
                documentBudget,
                byteBudget,
                rewriteCost,
                benefit,
                sourceIds,
                sourceGenerations,
                EnumSet.of(reason));
    }

    private static ResidentBarrelDynamizationStatistics snapshotStatistics(
            final ResidentDynamizationSnapshot snapshot,
            final long barrelId) {
        for (final ResidentBarrelDynamizationStatistics statistics : snapshot.barrels()) {
            if (statistics.staticStatistics().barrelId() == barrelId) {
                return statistics;
            }
        }
        throw new IllegalArgumentException("Galambos1998 ordinary source statistics are unavailable.");
    }

    private ResidentReorganizationPlan buildPlan(
            final ResidentDynamizationSnapshot snapshot,
            final ResidentDynamizationStrategyFamily strategyFamily,
            final List<ResidentReorganizationTargetGroup> targetGroups,
            final boolean[] selected,
            final EnumSet<ResidentReorganizationReason> reasons) {
        final long[] sourceIds = selectedIds(snapshot, selected, true);
        final long[] retainedIds = selectedIds(snapshot, selected, false);
        if (retainedIds.length > 0) {
            reasons.add(ResidentReorganizationReason.RETAINED_NOT_SELECTED);
        }
        final long rewriteCost = sumRewriteCost(targetGroups);
        final long benefit = sumBenefit(targetGroups);
        final ResidentDynamizationPlanningDiagnostics diagnostics = new ResidentDynamizationPlanningDiagnostics(
                strategyFamily,
                snapshot.trigger(),
                snapshot.activeBarrelCount(),
                snapshot.compatibilityGroupCount(),
                sourceIds.length,
                targetGroups.size(),
                retainedIds.length,
                snapshot.unavailableStatisticsCount(),
                rejectedIncompatibleCandidateCount(snapshot, targetGroups, selected),
                rewriteCost,
                benefit,
                reasons);
        return new ResidentReorganizationPlan(
                snapshot.baseManifestGeneration(),
                strategyFamily,
                snapshot.trigger(),
                targetGroups.isEmpty()
                        ? ResidentReorganizationPlanStatus.NO_ACTION
                        : ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN,
                rewriteCost,
                benefit,
                sourceIds,
                retainedIds,
                targetGroups,
                diagnostics,
                reasons);
    }

    private static long[] selectedIds(
            final ResidentDynamizationSnapshot snapshot,
        final boolean[] selected,
        final boolean selectedValue) {
        int count = 0;
        for (final boolean selectedEntry : selected) {
            if (selectedEntry == selectedValue) {
                count++;
            }
        }
        final long[] ids = new long[count];
        int output = 0;
        for (int index = 0; index < selected.length; index++) {
            if (selected[index] == selectedValue) {
                ids[output] = snapshot.barrels().get(index).staticStatistics().barrelId();
                output++;
            }
        }
        return ids;
    }

    private static long sumRewriteCost(final List<ResidentReorganizationTargetGroup> targetGroups) {
        long sum = 0L;
        for (final ResidentReorganizationTargetGroup targetGroup : targetGroups) {
            sum = Math.addExact(sum, targetGroup.estimatedRewriteCost());
        }
        return sum;
    }

    private static long sumBenefit(final List<ResidentReorganizationTargetGroup> targetGroups) {
        long sum = 0L;
        for (final ResidentReorganizationTargetGroup targetGroup : targetGroups) {
            sum = Math.addExact(sum, targetGroup.estimatedBenefit());
        }
        return sum;
    }

    private static int rejectedIncompatibleCandidateCount(
            final ResidentDynamizationSnapshot snapshot,
            final List<ResidentReorganizationTargetGroup> targetGroups,
            final boolean[] selected) {
        if (snapshot.compatibilityGroupCount() <= 1 || targetGroups.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int index = 0; index < selected.length; index++) {
            if (!selected[index] && !hasSelectedCompatibilityGroup(
                    targetGroups,
                    snapshot.barrels().get(index).compatibilityGroupId())) {
                count++;
            }
        }
        return count;
    }

    private static boolean hasSelectedCompatibilityGroup(
            final List<ResidentReorganizationTargetGroup> targetGroups,
            final int compatibilityGroupId) {
        for (final ResidentReorganizationTargetGroup targetGroup : targetGroups) {
            if (targetGroup.compatibilityGroupId() == compatibilityGroupId) {
                return true;
            }
        }
        return false;
    }
}

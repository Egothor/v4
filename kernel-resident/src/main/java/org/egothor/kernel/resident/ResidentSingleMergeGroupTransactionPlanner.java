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
import java.util.List;
import java.util.Objects;

final class ResidentSingleMergeGroupTransactionPlanner {

    private ResidentSingleMergeGroupTransactionPlanner() {
    }

    static ResidentTransactionPlannerResult plan(
            final long baseManifestGeneration,
            final List<ResidentTransactionSourceView> activeViews,
            final List<ResidentGhostBarrelView> ghostViews,
            final ResidentTransactionMergePolicy policy) {
        Objects.requireNonNull(activeViews, "activeViews");
        Objects.requireNonNull(ghostViews, "ghostViews");
        final ResidentTransactionMergePolicy selectedPolicy = Objects.requireNonNull(policy, "policy");
        final ArrayList<ResidentTransactionSourceView> selectedSources = new ArrayList<>(activeViews.size());
        final ArrayList<ResidentActiveBarrelView> retainedUnchanged = new ArrayList<>(activeViews.size());
        final ArrayList<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnly =
                new ArrayList<>(activeViews.size());
        int selectedActive = 0;
        int selectedPending = 0;
        for (final ResidentTransactionSourceView sourceView : activeViews) {
            final ResidentTransactionSourceView view = Objects.requireNonNull(sourceView, "sourceView");
            if (selectedPolicy.selects(view.statistics())) {
                selectedSources.add(view);
                if (view instanceof ResidentActiveBarrelWithPendingDeletesView) {
                    selectedPending++;
                } else {
                    selectedActive++;
                }
            } else if (view instanceof ResidentActiveBarrelWithPendingDeletesView pendingView) {
                retainedLiveDocsOnly.add(pendingView);
            } else if (view instanceof ResidentActiveBarrelView activeView) {
                retainedUnchanged.add(activeView);
            } else {
                throw new IllegalArgumentException("Active source list contains a non-active transaction view.");
            }
        }
        if (selectedSources.isEmpty()) {
            final ResidentTransactionPlan plan = ResidentTransactionPlan.create(
                    baseManifestGeneration,
                    List.of(),
                    retainedUnchanged,
                    retainedLiveDocsOnly,
                    ghostViews,
                    List.of());
            return new ResidentTransactionPlannerResult(
                    plan,
                    "resident-single-live-ratio-v1",
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    selectedPolicy.liveDocumentRatioThresholdBasisPoints(),
                    0,
                    0,
                    0,
                    0,
                    ResidentTransactionMergeSkippedReason.NO_ACTIVE_SOURCE_BELOW_THRESHOLD);
        }
        if (ghostViews.isEmpty()) {
            retainUnmergedSelectedSources(selectedSources, retainedUnchanged, retainedLiveDocsOnly);
            final ResidentTransactionPlan plan = ResidentTransactionPlan.create(
                    baseManifestGeneration,
                    List.of(),
                    retainedUnchanged,
                    retainedLiveDocsOnly,
                    List.of(),
                    List.of());
            return new ResidentTransactionPlannerResult(
                    plan,
                    "resident-single-live-ratio-v1",
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    selectedPolicy.liveDocumentRatioThresholdBasisPoints(),
                    0,
                    0,
                    0,
                    0,
                    ResidentTransactionMergeSkippedReason.NO_GHOST_CANDIDATES);
        }
        selectedSources.addAll(ghostViews);
        final ResidentTransactionMergeGroup mergeGroup = new ResidentTransactionMergeGroup(0L, selectedSources);
        final ResidentTransactionPlan plan = ResidentTransactionPlan.create(
                baseManifestGeneration,
                List.of(mergeGroup),
                retainedUnchanged,
                retainedLiveDocsOnly,
                List.of(),
                List.of());
        return new ResidentTransactionPlannerResult(
                plan,
                "resident-single-live-ratio-v1",
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                selectedPolicy.liveDocumentRatioThresholdBasisPoints(),
                selectedSources.size(),
                selectedActive,
                selectedPending,
                ghostViews.size(),
                ResidentTransactionMergeSkippedReason.NONE);
    }

    private static void retainUnmergedSelectedSources(
            final List<ResidentTransactionSourceView> selectedSources,
            final ArrayList<ResidentActiveBarrelView> retainedUnchanged,
            final ArrayList<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnly) {
        for (final ResidentTransactionSourceView selectedSource : selectedSources) {
            if (selectedSource instanceof ResidentActiveBarrelWithPendingDeletesView pendingView) {
                retainedLiveDocsOnly.add(pendingView);
            } else if (selectedSource instanceof ResidentActiveBarrelView activeView) {
                retainedUnchanged.add(activeView);
            } else {
                throw new IllegalArgumentException("Selected source list contains a non-active transaction view.");
            }
        }
    }

}

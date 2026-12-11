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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;

final class ResidentKMergeTransactionPlanner implements ResidentTransactionPlanner {

    static final String POLICY_ID = "resident-k-merge-v2";

    private static final Comparator<CapacityObject> CAPACITY_OBJECT_ORDER =
            Comparator.comparingInt(CapacityObject::stratumIndex)
                    .thenComparingInt(CapacityObject::sourceOrderRank)
                    .thenComparingInt(CapacityObject::placementSize)
                    .thenComparing(CapacityObject::minimumSourceId);

    private final ResidentKMergeTransactionPolicy kMergePolicy;

    ResidentKMergeTransactionPlanner(final ResidentKMergeTransactionPolicy kMergePolicy) {
        this.kMergePolicy = Objects.requireNonNull(kMergePolicy, "kMergePolicy");
    }

    @Override
    public ResidentTransactionPlannerResult plan(
            final long baseManifestGeneration,
            final List<ResidentTransactionSourceView> activeViews,
            final List<ResidentGhostBarrelView> ghostViews,
            final ResidentTransactionMergePolicy policy) {
        Objects.requireNonNull(activeViews, "activeViews");
        Objects.requireNonNull(ghostViews, "ghostViews");
        final ResidentTransactionMergePolicy selectedPolicy = Objects.requireNonNull(policy, "policy");
        final NormalizedSources normalizedSources = normalizeSources(activeViews, ghostViews);
        final TreeMap<Integer, ArrayList<CapacityObject>> objectsByCompatibility = new TreeMap<>();
        for (final CapacityObject capacityObject : normalizedSources.capacityObjects()) {
            bucketFor(objectsByCompatibility, capacityObject.compatibilityClass()).add(capacityObject);
        }
        final ArrayList<ResidentTransactionMergeGroup> mergeGroups = new ArrayList<>();
        final HashSet<StratumKey> initialStrata = new HashSet<>();
        final HashSet<StratumKey> selectedStrata = new HashSet<>();
        long groupId = 0L;
        final ArrayList<ResidentActiveBarrelView> retainedUnchanged = new ArrayList<>(activeViews.size());
        final ArrayList<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnly =
                new ArrayList<>(activeViews.size());
        final ArrayList<ResidentGhostBarrelView> adoptedGhosts = new ArrayList<>(ghostViews.size());
        for (final ArrayList<CapacityObject> partitionObjects : objectsByCompatibility.values()) {
            recordInitialStrata(initialStrata, partitionObjects);
            final PartitionPlanningResult partitionResult = planPartition(partitionObjects, selectedStrata);
            for (final CapacityObject finalObject : partitionResult.finalObjects()) {
                if (finalObject.mergeOperation()) {
                    mergeGroups.add(new ResidentTransactionMergeGroup(groupId, finalObject.sourceViews()));
                    groupId = Math.addExact(groupId, 1L);
                } else {
                    retainFinalSource(finalObject.sourceViews().get(0), retainedUnchanged, retainedLiveDocsOnly,
                            adoptedGhosts);
                }
            }
        }

        final ResidentTransactionPlan plan = ResidentTransactionPlan.create(
                baseManifestGeneration,
                mergeGroups,
                retainedUnchanged,
                retainedLiveDocsOnly,
                normalizedSources.discardedZeroLiveActiveViews(),
                adoptedGhosts,
                normalizedSources.discardedGhostViews());
        final SelectedTransactionSourceCounts selectedCounts = selectedTransactionSourceCounts(mergeGroups);
        final HashSet<StratumKey> observedStrata = new HashSet<>(initialStrata);
        observedStrata.addAll(selectedStrata);
        return new ResidentTransactionPlannerResult(
                plan,
                POLICY_ID,
                this.kMergePolicy.k(),
                observedStrata.size(),
                selectedStrata.size(),
                0,
                0,
                0,
                0,
                selectedPolicy.liveDocumentRatioThresholdBasisPoints(),
                selectedCounts.total(),
                selectedCounts.active(),
                selectedCounts.activeWithPendingDeletes(),
                selectedCounts.ghost(),
                mergeGroups.isEmpty() ? ResidentTransactionMergeSkippedReason.NO_K_MERGE_GROUP
                        : ResidentTransactionMergeSkippedReason.NONE);
    }

    static int stratumIndex(final int k, final int placementSize) {
        if (k < ResidentKMergeTransactionPolicy.MINIMUM_K) {
            throw new IllegalArgumentException("K-merge k must be at least two.");
        }
        if (placementSize <= 0) {
            return -1;
        }
        if (placementSize == 1) {
            return 0;
        }
        int stratumIndex = 1;
        long upperBound = k;
        while (placementSize > upperBound) {
            stratumIndex = Math.addExact(stratumIndex, 1);
            upperBound = Math.multiplyExact(upperBound, (long) k);
        }
        return stratumIndex;
    }

    private NormalizedSources normalizeSources(
            final List<ResidentTransactionSourceView> activeViews,
            final List<ResidentGhostBarrelView> ghostViews) {
        final ArrayList<CapacityObject> capacityObjects = new ArrayList<>(
                Math.addExact(activeViews.size(), ghostViews.size()));
        final ArrayList<ResidentTransactionSourceView> discardedZeroLiveActiveViews = new ArrayList<>();
        final ArrayList<ResidentGhostBarrelView> discardedGhostViews = new ArrayList<>();
        for (final ResidentTransactionSourceView activeView : activeViews) {
            final ResidentTransactionSourceView sourceView = Objects.requireNonNull(activeView, "activeView");
            if (sourceView instanceof ResidentGhostBarrelView) {
                throw new IllegalArgumentException("Active source list contains a ghost transaction view.");
            }
            if (sourceView.statistics().effectiveLiveDocumentCount() == 0) {
                discardedZeroLiveActiveViews.add(sourceView);
            } else {
                capacityObjects.add(CapacityObject.source(sourceView, this.kMergePolicy.k()));
            }
        }
        for (final ResidentGhostBarrelView ghostView : ghostViews) {
            final ResidentGhostBarrelView sourceView = Objects.requireNonNull(ghostView, "ghostView");
            if (sourceView.statistics().effectiveLiveDocumentCount() == 0) {
                discardedGhostViews.add(sourceView);
            } else {
                capacityObjects.add(CapacityObject.source(sourceView, this.kMergePolicy.k()));
            }
        }
        return new NormalizedSources(capacityObjects, discardedZeroLiveActiveViews, discardedGhostViews);
    }

    private PartitionPlanningResult planPartition(
            final List<CapacityObject> initialObjects,
            final HashSet<StratumKey> selectedStrata) {
        ArrayList<CapacityObject> currentObjects = sortedObjects(initialObjects);
        int iterationCount = 0;
        while (true) {
            iterationCount = Math.addExact(iterationCount, 1);
            if (iterationCount > initialObjects.size() + 1) {
                throw new IllegalArgumentException("K-merge capacity planning iteration limit exceeded.");
            }
            final int overflowStart = firstOverflowStart(currentObjects);
            if (overflowStart < 0) {
                return new PartitionPlanningResult(currentObjects, iterationCount);
            }
            final int compatibilityClass = currentObjects.get(overflowStart).compatibilityClass();
            final int stratumIndex = currentObjects.get(overflowStart).stratumIndex();
            selectedStrata.add(new StratumKey(compatibilityClass, stratumIndex));
            final ArrayList<CapacityObject> nextObjects = remainingObjectsAfterGroup(
                    currentObjects,
                    overflowStart,
                    this.kMergePolicy.k());
            nextObjects.add(CapacityObject.mergeFromObjects(
                    currentObjects.subList(overflowStart, overflowStart + this.kMergePolicy.k()),
                    this.kMergePolicy.k(),
                    this.kMergePolicy.maxSourceFanIn()));
            currentObjects = sortedObjects(nextObjects);
        }
    }

    private static ArrayList<CapacityObject> remainingObjectsAfterGroup(
            final List<CapacityObject> objects,
            final int groupStart,
            final int groupSize) {
        final ArrayList<CapacityObject> remainingObjects = new ArrayList<>(objects.size());
        final int groupEnd = Math.addExact(groupStart, groupSize);
        for (int index = 0; index < objects.size(); index++) {
            if (index < groupStart || index >= groupEnd) {
                remainingObjects.add(objects.get(index));
            }
        }
        return remainingObjects;
    }

    private int firstOverflowStart(final List<CapacityObject> objects) {
        int index = 0;
        while (index < objects.size()) {
            final CapacityObject first = objects.get(index);
            final int compatibilityClass = first.compatibilityClass();
            final int stratumIndex = first.stratumIndex();
            final int start = index;
            while (index < objects.size()
                    && objects.get(index).compatibilityClass() == compatibilityClass
                    && objects.get(index).stratumIndex() == stratumIndex) {
                index++;
            }
            if (index - start > this.kMergePolicy.k()) {
                return start;
            }
        }
        return -1;
    }

    private static void retainFinalSource(
            final ResidentTransactionSourceView sourceView,
            final ArrayList<ResidentActiveBarrelView> retainedUnchanged,
            final ArrayList<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnly,
            final ArrayList<ResidentGhostBarrelView> adoptedGhosts) {
        if (sourceView instanceof ResidentGhostBarrelView ghostView) {
            adoptedGhosts.add(ghostView);
        } else if (sourceView instanceof ResidentActiveBarrelWithPendingDeletesView pendingView) {
            retainedLiveDocsOnly.add(pendingView);
        } else if (sourceView instanceof ResidentActiveBarrelView activeView) {
            retainedUnchanged.add(activeView);
        } else {
            throw new IllegalArgumentException("Unknown k-merge final source view type.");
        }
    }

    private static void recordInitialStrata(
            final HashSet<StratumKey> initialStrata,
            final List<CapacityObject> capacityObjects) {
        for (final CapacityObject capacityObject : capacityObjects) {
            initialStrata.add(new StratumKey(capacityObject.compatibilityClass(), capacityObject.stratumIndex()));
        }
    }

    private static ArrayList<CapacityObject> bucketFor(
            final TreeMap<Integer, ArrayList<CapacityObject>> buckets,
            final int key) {
        ArrayList<CapacityObject> bucket = buckets.get(Integer.valueOf(key));
        if (bucket == null) {
            bucket = new ArrayList<>();
            buckets.put(Integer.valueOf(key), bucket);
        }
        return bucket;
    }

    private static ArrayList<CapacityObject> sortedObjects(final List<CapacityObject> objects) {
        final ArrayList<CapacityObject> sorted = new ArrayList<>(objects.size());
        for (final CapacityObject object : objects) {
            sorted.add(Objects.requireNonNull(object, "object"));
        }
        sorted.sort(CAPACITY_OBJECT_ORDER);
        return sorted;
    }

    private static SelectedTransactionSourceCounts selectedTransactionSourceCounts(
            final List<ResidentTransactionMergeGroup> mergeGroups) {
        int total = 0;
        int active = 0;
        int pending = 0;
        int ghost = 0;
        for (final ResidentTransactionMergeGroup mergeGroup : mergeGroups) {
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                total++;
                if (sourceView instanceof ResidentGhostBarrelView) {
                    ghost++;
                } else if (sourceView instanceof ResidentActiveBarrelWithPendingDeletesView) {
                    pending++;
                } else {
                    active++;
                }
            }
        }
        return new SelectedTransactionSourceCounts(total, active, pending, ghost);
    }

    private record NormalizedSources(
            List<CapacityObject> capacityObjects,
            List<ResidentTransactionSourceView> discardedZeroLiveActiveViews,
            List<ResidentGhostBarrelView> discardedGhostViews) {

        private NormalizedSources {
            capacityObjects = List.copyOf(capacityObjects);
            discardedZeroLiveActiveViews = List.copyOf(discardedZeroLiveActiveViews);
            discardedGhostViews = List.copyOf(discardedGhostViews);
        }
    }

    private record PartitionPlanningResult(
            List<CapacityObject> finalObjects,
            int iterationCount) {

        private PartitionPlanningResult {
            finalObjects = List.copyOf(finalObjects);
            if (iterationCount <= 0) {
                throw new IllegalArgumentException("K-merge capacity planning iteration count must be positive.");
            }
        }
    }

    private record SelectedTransactionSourceCounts(
            int total,
            int active,
            int activeWithPendingDeletes,
            int ghost) {
    }

    private record StratumKey(
            int compatibilityClass,
            int stratumIndex) {
    }

    private record CapacityObject(
            List<ResidentTransactionSourceView> sourceViews,
            int placementSize,
            int stratumIndex,
            int compatibilityClass,
            boolean mergeOperation) {

        private CapacityObject {
            sourceViews = List.copyOf(sourceViews);
            if (sourceViews.isEmpty()) {
                throw new IllegalArgumentException("K-merge capacity object must contain a source view.");
            }
            if (placementSize <= 0 || compatibilityClass < 0) {
                throw new IllegalArgumentException("K-merge capacity object has invalid shape.");
            }
            if (stratumIndex < 0) {
                throw new IllegalArgumentException("K-merge capacity object stratum must be non-negative.");
            }
        }

        private static CapacityObject source(final ResidentTransactionSourceView sourceView, final int k) {
            final ResidentTransactionSourceView view = Objects.requireNonNull(sourceView, "sourceView");
            final int placementSize = view.statistics().physicalDocumentCount();
            return new CapacityObject(
                    List.of(view),
                    placementSize,
                    ResidentKMergeTransactionPlanner.stratumIndex(k, placementSize),
                    view.compatibilityClass(),
                    false);
        }

        private static CapacityObject mergeFromObjects(
                final List<CapacityObject> objects,
                final int k,
                final int maxSourceFanIn) {
            if (objects.isEmpty()) {
                throw new IllegalArgumentException("K-merge flat merge requires at least one object.");
            }
            final int compatibilityClass = objects.get(0).compatibilityClass();
            final ArrayList<ResidentTransactionSourceView> sources = new ArrayList<>();
            int plannedSize = 0;
            for (final CapacityObject object : objects) {
                final CapacityObject requiredObject = Objects.requireNonNull(object, "object");
                if (requiredObject.compatibilityClass() != compatibilityClass) {
                    throw new IllegalArgumentException("K-merge cannot merge across compatibility classes.");
                }
                for (final ResidentTransactionSourceView sourceView : requiredObject.sourceViews()) {
                    sources.add(sourceView);
                    plannedSize = Math.addExact(
                            plannedSize,
                            sourceView.statistics().effectiveLiveDocumentCount());
                }
            }
            if (sources.size() > maxSourceFanIn) {
                throw new IllegalArgumentException("K-merge flat merge fan-in exceeds policy limit.");
            }
            return new CapacityObject(
                    sources,
                    plannedSize,
                    ResidentKMergeTransactionPlanner.stratumIndex(k, plannedSize),
                    compatibilityClass,
                    true);
        }

        private int sourceOrderRank() {
            if (this.mergeOperation) {
                return 2;
            }
            final ResidentTransactionSourceView firstSource = this.sourceViews.get(0);
            if (firstSource instanceof ResidentGhostBarrelView) {
                return 3;
            }
            if (firstSource instanceof ResidentActiveBarrelWithPendingDeletesView) {
                return 1;
            }
            return 0;
        }

        private ResidentTransactionSourceId minimumSourceId() {
            ResidentTransactionSourceId minimum = this.sourceViews.get(0).sourceId();
            for (int index = 1; index < this.sourceViews.size(); index++) {
                final ResidentTransactionSourceId candidate = this.sourceViews.get(index).sourceId();
                if (candidate.compareTo(minimum) < 0) {
                    minimum = candidate;
                }
            }
            return minimum;
        }
    }
}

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
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;

final class ResidentGalambos1998TransactionPlanner implements ResidentTransactionPlanner {

    static final String POLICY_ID = "resident-galambos1998-v1";

    private static final int MAX_PLACEMENT_SLOT_INDEX = 33;
    private static final int ELIGIBLE_SLOT_SPAN = 3;
    private static final Comparator<PlacementObject> PLACEMENT_ORDER =
            Comparator.comparingInt(PlacementObject::sourceOrderRank)
                    .thenComparing(Comparator.comparingInt(PlacementObject::placementSize).reversed())
                    .thenComparing(PlacementObject::minimumSourceId);

    private final ResidentGalambos1998TransactionPolicy galambosPolicy;

    ResidentGalambos1998TransactionPlanner(final ResidentGalambos1998TransactionPolicy galambosPolicy) {
        this.galambosPolicy = Objects.requireNonNull(galambosPolicy, "galambosPolicy");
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
        final int sourceCount = Math.addExact(activeViews.size(), ghostViews.size());
        if (sourceCount > this.galambosPolicy.maxSourceViews()) {
            throw new IllegalArgumentException("Galambos1998 source count exceeds configured planner limit.");
        }

        final NormalizedSources normalizedSources = normalizeSources(activeViews, ghostViews);
        final ArrayList<ResidentTransactionMergeGroup> mergeGroups = new ArrayList<>();
        final TreeMap<Integer, ArrayList<PlacementObject>> objectsByCompatibility = new TreeMap<>();
        for (final PlacementObject placementObject : normalizedSources.placementObjects()) {
            bucketFor(objectsByCompatibility, placementObject.compatibilityClass()).add(placementObject);
        }

        int totalIterations = 0;
        long groupId = 0L;
        final ArrayList<ResidentActiveBarrelView> retainedUnchanged = new ArrayList<>(activeViews.size());
        final ArrayList<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnly =
                new ArrayList<>(activeViews.size());
        final ArrayList<ResidentGhostBarrelView> adoptedGhosts = new ArrayList<>(ghostViews.size());
        for (final ArrayList<PlacementObject> partitionObjects : objectsByCompatibility.values()) {
            final PartitionPlacementResult partitionResult = placePartition(partitionObjects);
            totalIterations = Math.addExact(totalIterations, partitionResult.iterationCount());
            for (final PlacementObject finalObject : partitionResult.finalObjects()) {
                if (finalObject.mergeOperation()) {
                    if (mergeGroups.size() >= this.galambosPolicy.maxMergeGroups()) {
                        throw new IllegalArgumentException("Galambos1998 merge group count exceeds policy limit.");
                    }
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
        return new ResidentTransactionPlannerResult(
                plan,
                POLICY_ID,
                0,
                0,
                0,
                objectsByCompatibility.size(),
                totalIterations,
                normalizedSources.discardedZeroLiveActiveViews().size()
                        + normalizedSources.discardedGhostViews().size(),
                normalizedSources.lowFillSelfCompactionCount(),
                selectedPolicy.liveDocumentRatioThresholdBasisPoints(),
                selectedCounts.total(),
                selectedCounts.active(),
                selectedCounts.activeWithPendingDeletes(),
                selectedCounts.ghost(),
                mergeGroups.isEmpty() ? ResidentTransactionMergeSkippedReason.NO_GALAMBOS1998_MERGE_GROUP
                        : ResidentTransactionMergeSkippedReason.NONE);
    }

    static int[] eligibleIndexes(final int placementSize) {
        final int preferredIndex = preferredEligibleIndex(placementSize);
        return new int[] {
                preferredIndex,
                Math.addExact(preferredIndex, 1),
                Math.addExact(preferredIndex, 2)
        };
    }

    static boolean moreThanOneEighthLive(final int effectiveLiveDocumentCount, final int maxDoc) {
        if (effectiveLiveDocumentCount < 0 || maxDoc < 0) {
            throw new IllegalArgumentException("Galambos1998 live and maxDoc counts must be non-negative.");
        }
        return Math.multiplyExact((long) effectiveLiveDocumentCount, 8L) > maxDoc;
    }

    private NormalizedSources normalizeSources(
            final List<ResidentTransactionSourceView> activeViews,
            final List<ResidentGhostBarrelView> ghostViews) {
        final ArrayList<PlacementObject> placementObjects = new ArrayList<>(
                Math.addExact(activeViews.size(), ghostViews.size()));
        final ArrayList<ResidentTransactionSourceView> discardedZeroLiveActiveViews = new ArrayList<>();
        final ArrayList<ResidentGhostBarrelView> discardedGhostViews = new ArrayList<>();
        int lowFillSelfCompactionCount = 0;
        for (final ResidentTransactionSourceView activeView : activeViews) {
            final ResidentTransactionSourceView view = Objects.requireNonNull(activeView, "activeView");
            if (view instanceof ResidentGhostBarrelView) {
                throw new IllegalArgumentException("Active source list contains a ghost transaction view.");
            }
            final int effectiveLiveDocumentCount = view.statistics().effectiveLiveDocumentCount();
            if (effectiveLiveDocumentCount == 0) {
                discardedZeroLiveActiveViews.add(view);
            } else if (!moreThanOneEighthLive(effectiveLiveDocumentCount, view.statistics().physicalDocumentCount())) {
                placementObjects.add(PlacementObject.merge(List.of(view), view.compatibilityClass(),
                        this.galambosPolicy.maxFlatMergeFanIn()));
                lowFillSelfCompactionCount++;
            } else {
                placementObjects.add(PlacementObject.source(view));
            }
        }
        for (final ResidentGhostBarrelView ghostView : ghostViews) {
            final ResidentGhostBarrelView view = Objects.requireNonNull(ghostView, "ghostView");
            if (view.statistics().effectiveLiveDocumentCount() == 0) {
                discardedGhostViews.add(view);
            } else {
                placementObjects.add(PlacementObject.source(view));
            }
        }
        return new NormalizedSources(
                placementObjects,
                discardedZeroLiveActiveViews,
                discardedGhostViews,
                lowFillSelfCompactionCount);
    }

    private PartitionPlacementResult placePartition(final List<PlacementObject> initialObjects) {
        ArrayList<PlacementObject> currentObjects = sortedObjects(initialObjects);
        int iterationCount = 0;
        while (true) {
            iterationCount = Math.addExact(iterationCount, 1);
            if (iterationCount > this.galambosPolicy.maxPlacementIterations()) {
                throw new IllegalArgumentException("Galambos1998 placement iteration limit exceeded.");
            }
            final PlacementPassResult passResult = placementPass(currentObjects);
            if (!passResult.auxiliaryBucketUsed()) {
                return new PartitionPlacementResult(passResult.finalObjects(), iterationCount);
            }
            if (passResult.finalObjects().size() >= currentObjects.size()) {
                throw new IllegalArgumentException("Galambos1998 placement did not reduce object count.");
            }
            currentObjects = sortedObjects(passResult.finalObjects());
        }
    }

    private PlacementPassResult placementPass(final List<PlacementObject> objects) {
        final PlacementObject[] mainArray = new PlacementObject[MAX_PLACEMENT_SLOT_INDEX + 1];
        final boolean[] consumedMainSlots = new boolean[mainArray.length];
        final TreeMap<Integer, ArrayList<PlacementObject>> auxiliaryBuckets = new TreeMap<>();
        boolean auxiliaryBucketUsed = false;
        for (final PlacementObject object : objects) {
            final int[] eligibleIndexes = eligibleIndexes(object.placementSize());
            boolean placed = false;
            for (final int index : eligibleIndexes) {
                if (mainArray[index] == null) {
                    mainArray[index] = object;
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                bucketFor(auxiliaryBuckets, eligibleIndexes[0]).add(object);
                auxiliaryBucketUsed = true;
            }
        }
        if (!auxiliaryBucketUsed) {
            return new PlacementPassResult(nonNullMainObjects(mainArray), false);
        }

        final ArrayList<PlacementObject> nextObjects = new ArrayList<>(objects.size());
        for (final Integer bucketIndex : auxiliaryBuckets.keySet()) {
            final ArrayList<PlacementObject> mergeInputs = auxiliaryBuckets.get(bucketIndex);
            final PlacementObject mainObject = mainArray[bucketIndex.intValue()];
            if (mainObject != null) {
                mergeInputs.add(mainObject);
                consumedMainSlots[bucketIndex.intValue()] = true;
            }
            nextObjects.add(PlacementObject.mergeFromObjects(
                    mergeInputs,
                    this.galambosPolicy.maxFlatMergeFanIn()));
        }
        for (int index = 0; index < mainArray.length; index++) {
            final PlacementObject object = mainArray[index];
            if (object != null) {
                if (!consumedMainSlots[index]) {
                    nextObjects.add(object);
                }
            }
        }
        return new PlacementPassResult(nextObjects, true);
    }

    private static ArrayList<PlacementObject> bucketFor(
            final TreeMap<Integer, ArrayList<PlacementObject>> buckets,
            final int key) {
        ArrayList<PlacementObject> bucket = buckets.get(Integer.valueOf(key));
        if (bucket == null) {
            bucket = new ArrayList<>();
            buckets.put(Integer.valueOf(key), bucket);
        }
        return bucket;
    }

    private static ArrayList<PlacementObject> sortedObjects(final List<PlacementObject> objects) {
        final ArrayList<PlacementObject> sorted = new ArrayList<>(objects.size());
        for (final PlacementObject object : objects) {
            sorted.add(Objects.requireNonNull(object, "object"));
        }
        sorted.sort(PLACEMENT_ORDER);
        return sorted;
    }

    private static ArrayList<PlacementObject> nonNullMainObjects(final PlacementObject[] mainArray) {
        final ArrayList<PlacementObject> objects = new ArrayList<>(mainArray.length);
        for (final PlacementObject object : mainArray) {
            if (object != null) {
                objects.add(object);
            }
        }
        return objects;
    }

    private static int preferredEligibleIndex(final int placementSize) {
        if (placementSize <= 0) {
            throw new IllegalArgumentException("Galambos1998 placement size must be positive.");
        }
        int index = 0;
        long upperBound = 1L;
        while (placementSize > upperBound) {
            index = Math.addExact(index, 1);
            upperBound <<= 1;
        }
        if (index + ELIGIBLE_SLOT_SPAN - 1 > MAX_PLACEMENT_SLOT_INDEX) {
            throw new IllegalArgumentException("Galambos1998 placement size exceeds supported slot range.");
        }
        return index;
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
            throw new IllegalArgumentException("Unknown Galambos1998 final source view type.");
        }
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
            List<PlacementObject> placementObjects,
            List<ResidentTransactionSourceView> discardedZeroLiveActiveViews,
            List<ResidentGhostBarrelView> discardedGhostViews,
            int lowFillSelfCompactionCount) {

        private NormalizedSources {
            placementObjects = List.copyOf(placementObjects);
            discardedZeroLiveActiveViews = List.copyOf(discardedZeroLiveActiveViews);
            discardedGhostViews = List.copyOf(discardedGhostViews);
            if (lowFillSelfCompactionCount < 0) {
                throw new IllegalArgumentException("Low-fill self-compaction count must be non-negative.");
            }
        }
    }

    private record PartitionPlacementResult(
            List<PlacementObject> finalObjects,
            int iterationCount) {

        private PartitionPlacementResult {
            finalObjects = List.copyOf(finalObjects);
            if (iterationCount <= 0) {
                throw new IllegalArgumentException("Galambos1998 iteration count must be positive.");
            }
        }
    }

    private record PlacementPassResult(
            List<PlacementObject> finalObjects,
            boolean auxiliaryBucketUsed) {

        private PlacementPassResult {
            finalObjects = List.copyOf(finalObjects);
        }
    }

    private record SelectedTransactionSourceCounts(
            int total,
            int active,
            int activeWithPendingDeletes,
            int ghost) {
    }

    private record PlacementObject(
            List<ResidentTransactionSourceView> sourceViews,
            int placementSize,
            int compatibilityClass,
            boolean mergeOperation) {

        private PlacementObject {
            sourceViews = List.copyOf(sourceViews);
            if (sourceViews.isEmpty()) {
                throw new IllegalArgumentException("Galambos1998 placement object must contain a source view.");
            }
            if (placementSize <= 0 || compatibilityClass < 0) {
                throw new IllegalArgumentException("Galambos1998 placement object has invalid shape.");
            }
        }

        private static PlacementObject source(final ResidentTransactionSourceView sourceView) {
            final ResidentTransactionSourceView view = Objects.requireNonNull(sourceView, "sourceView");
            return new PlacementObject(
                    List.of(view),
                    view.statistics().physicalDocumentCount(),
                    view.compatibilityClass(),
                    false);
        }

        private static PlacementObject merge(
                final List<ResidentTransactionSourceView> sourceViews,
                final int compatibilityClass,
                final int maxFlatMergeFanIn) {
            final ArrayList<ResidentTransactionSourceView> copy = new ArrayList<>(sourceViews.size());
            int plannedSize = 0;
            for (final ResidentTransactionSourceView sourceView : sourceViews) {
                final ResidentTransactionSourceView view = Objects.requireNonNull(sourceView, "sourceView");
                if (view.compatibilityClass() != compatibilityClass) {
                    throw new IllegalArgumentException("Galambos1998 cannot merge across compatibility classes.");
                }
                plannedSize = Math.addExact(plannedSize, view.statistics().effectiveLiveDocumentCount());
                copy.add(view);
            }
            if (copy.size() > maxFlatMergeFanIn) {
                throw new IllegalArgumentException("Galambos1998 flat merge fan-in exceeds policy limit.");
            }
            return new PlacementObject(copy, plannedSize, compatibilityClass, true);
        }

        private static PlacementObject mergeFromObjects(
                final List<PlacementObject> objects,
                final int maxFlatMergeFanIn) {
            if (objects.isEmpty()) {
                throw new IllegalArgumentException("Galambos1998 merge requires at least one object.");
            }
            final int compatibilityClass = objects.get(0).compatibilityClass();
            final ArrayList<ResidentTransactionSourceView> sources = new ArrayList<>();
            for (final PlacementObject object : objects) {
                final PlacementObject requiredObject = Objects.requireNonNull(object, "object");
                if (requiredObject.compatibilityClass() != compatibilityClass) {
                    throw new IllegalArgumentException("Galambos1998 cannot merge different compatibility classes.");
                }
                sources.addAll(requiredObject.sourceViews());
            }
            return merge(sources, compatibilityClass, maxFlatMergeFanIn);
        }

        private int sourceOrderRank() {
            if (!this.mergeOperation && this.sourceViews.get(0) instanceof ResidentGhostBarrelView) {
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

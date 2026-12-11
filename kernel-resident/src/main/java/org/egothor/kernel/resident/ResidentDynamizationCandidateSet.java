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

import java.util.Arrays;
import java.util.List;
import org.egothor.kernel.api.live.LiveDocsView;

/**
 * Immutable snapshot of per-barrel candidate metrics for dynamization planning.
 *
 * <p>All arrays are retained without copy and expected to remain aligned by index
 * (id, maxDoc, live count, deleted count).</p>
 */
final class ResidentDynamizationCandidateSet {

    /**
     * Basis points used to encode deletion ratio comparisons.
     */
    private static final int RATIO_BASIS_POINTS = 10_000;

    /**
     * Barrel identifiers aligned with {@link #maxDocs}, {@link #liveCounts}, and {@link #deletedCounts}.
     */
    private final long[] barrelIds;
    /**
     * Maximum document count per barrel at state time.
     */
    private final int[] maxDocs;
    /**
     * Number of live documents per barrel at state time.
     */
    private final int[] liveCounts;
    /**
     * Number of deleted documents per barrel at state time.
     */
    private final int[] deletedCounts;

    /**
     * Creates an immutable candidate snapshot from pre-collected barrel metadata arrays.
     *
     * @param barrelIds barrel identifiers captured from manifest order
     * @param maxDocs per-barrel maximum document counts
     * @param liveCounts per-barrel live-document counts
     * @param deletedCounts per-barrel deleted-document counts
     */
    private ResidentDynamizationCandidateSet(
            final long[] barrelIds,
            final int[] maxDocs,
            final int[] liveCounts,
            final int[] deletedCounts) {
        this.barrelIds = barrelIds;
        this.maxDocs = maxDocs;
        this.liveCounts = liveCounts;
        this.deletedCounts = deletedCounts;
    }

    /**
     * Computes candidate material for all barrels from current manifest state.
     *
     * @param state manifest snapshot to inspect
     * @return candidate set with per-barrel counts and ids, ordered by manifest order
     */
    static ResidentDynamizationCandidateSet from(final ResidentManifestState state) {
        final List<ResidentPublishedBarrel> barrels = state.barrels();
        final int size = barrels.size();
        final long[] barrelIds = new long[size];
        final int[] maxDocs = new int[size];
        final int[] liveCounts = new int[size];
        final int[] deletedCounts = new int[size];
        for (int index = 0; index < size; index++) {
            final ResidentPublishedBarrel barrel = barrels.get(index);
            final LiveDocsView liveDocs = barrel.liveDocs();
            barrelIds[index] = barrel.indexedBarrel().barrelId();
            maxDocs[index] = barrel.indexedBarrel().maxDoc();
            liveCounts[index] = liveDocs.liveCount();
            deletedCounts[index] = Math.subtractExact(liveDocs.maxDoc(), liveDocs.liveCount());
        }
        return new ResidentDynamizationCandidateSet(barrelIds, maxDocs, liveCounts, deletedCounts);
    }

    /**
     * Returns the number of candidate barrels available for replacement planning.
     *
     * @return candidate barrel count
     */
    int size() {
        return this.barrelIds.length;
    }

    /**
     * Returns barrel id for candidate at the given index.
     *
     * @param index candidate index
     * @return barrel id
     */
    long barrelId(final int index) {
        return this.barrelIds[index];
    }

    /**
     * Computes the deletion ratio in basis points for a candidate.
     *
     * <p>Zero max-doc barrels are treated as having zero ratio.</p>
     *
     * @param index candidate index
     * @return deletion ratio in basis points
     */
    int deletedRatioBasisPoints(final int index) {
        if (this.maxDocs[index] == 0) {
            return 0;
        }
        return Math.toIntExact(((long) this.deletedCounts[index] * RATIO_BASIS_POINTS) / this.maxDocs[index]);
    }

    /**
     * Selects the first compaction candidate whose deletion ratio meets the threshold.
     *
     * <p>Among qualifying candidates the barrel with the highest deletion ratio is selected,
     * with the oldest id used as a deterministic tie-breaker.</p>
     *
     * @param thresholdBasisPoints deletion-ratio threshold in basis points
     * @return selected candidate index or {@code -1} if no barrel qualifies
     */
    int selectDeletedRatioCompactionCandidate(final int thresholdBasisPoints) {
        int selectedIndex = -1;
        int selectedRatio = -1;
        for (int index = 0; index < this.barrelIds.length; index++) {
            if (this.deletedCounts[index] == 0) {
                continue;
            }
            final int ratio = deletedRatioBasisPoints(index);
            if (ratio < thresholdBasisPoints) {
                continue;
            }
            if (selectedIndex < 0
                    || ratio > selectedRatio
                    || (ratio == selectedRatio && this.barrelIds[index] < this.barrelIds[selectedIndex])) {
                selectedIndex = index;
                selectedRatio = ratio;
            }
        }
        return selectedIndex;
    }

    /**
     * Selects up to {@code policy.maxFanIn()} smallest barrels by live count for merge.
     *
     * @param policy policy controls active barrel threshold and fan-in bound
     * @return sorted array of selected barrel ids
     */
    long[] selectMergePressureCandidates(final ResidentDynamizationPolicy policy) {
        if (this.barrelIds.length <= policy.activeBarrelCountThreshold() || this.barrelIds.length < 2) {
            return new long[0];
        }
        final int fanIn = Math.min(policy.maxFanIn(), this.barrelIds.length);
        final int[] selectedIndexes = new int[fanIn];
        for (int index = 0; index < fanIn; index++) {
            selectedIndexes[index] = -1;
        }
        for (int sourceIndex = 0; sourceIndex < this.barrelIds.length; sourceIndex++) {
            insertSmallBarrelCandidate(selectedIndexes, sourceIndex);
        }
        final long[] selectedBarrelIds = new long[fanIn];
        for (int index = 0; index < fanIn; index++) {
            selectedBarrelIds[index] = this.barrelIds[selectedIndexes[index]];
        }
        Arrays.sort(selectedBarrelIds);
        return selectedBarrelIds;
    }

    /**
     * Inserts a candidate index into the fixed-size ordered selector.
     *
     * @param selectedIndexes ordered selection bucket
     * @param sourceIndex candidate index to insert
     */
    private void insertSmallBarrelCandidate(final int[] selectedIndexes, final int sourceIndex) {
        for (int position = 0; position < selectedIndexes.length; position++) {
            if (selectedIndexes[position] < 0 || isSmallerMergeCandidate(sourceIndex, selectedIndexes[position])) {
                final int elementsToMove = selectedIndexes.length - position - 1;
                if (elementsToMove > 0) {
                    System.arraycopy(
                            selectedIndexes,
                            position,
                            selectedIndexes,
                            position + 1,
                            elementsToMove);
                }
                selectedIndexes[position] = sourceIndex;
                return;
            }
        }
    }

    /**
     * Comparator used for small-barrel merge pressure.
     *
     * <p>Lower live count has priority, then lower max doc count, then lower barrel id.
     * Stable ordering is not required outside this method.</p>
     *
     * @param leftIndex first candidate index
     * @param rightIndex second candidate index
     * @return {@code true} when left candidate is preferred
     */
    private boolean isSmallerMergeCandidate(final int leftIndex, final int rightIndex) {
        if (this.liveCounts[leftIndex] != this.liveCounts[rightIndex]) {
            return this.liveCounts[leftIndex] < this.liveCounts[rightIndex];
        }
        if (this.maxDocs[leftIndex] != this.maxDocs[rightIndex]) {
            return this.maxDocs[leftIndex] < this.maxDocs[rightIndex];
        }
        return this.barrelIds[leftIndex] < this.barrelIds[rightIndex];
    }
}

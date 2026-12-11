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

package org.egothor.kernel.query.execution.internal;

import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.query.execution.ExactBooleanExecutionHit;

/**
 * Primitive bounded collector for legacy exact, prefix, phrase, and proximity Boolean execution.
 */
public final class ExactBooleanTopNCollector {

    private final long[] barrelIds;
    private final int[] barrelOrders;
    private final long[] barrelGenerations;
    private final int[] localDocIds;
    private final double[] scores;
    private int count;
    private boolean sorted;

    /**
     * Creates a bounded collector.
     *
     * @param topN positive retention limit
     */
    public ExactBooleanTopNCollector(final int topN) {
        if (topN <= 0) {
            throw new IllegalArgumentException("topN must be positive: " + topN);
        }
        this.barrelIds = new long[topN];
        this.barrelOrders = new int[topN];
        this.barrelGenerations = new long[topN];
        this.localDocIds = new int[topN];
        this.scores = new double[topN];
    }

    /**
     * Offers one scored candidate.
     *
     * @param barrelId source barrel id
     * @param barrelOrder deterministic snapshot barrel order
     * @param barrelGeneration source barrel generation
     * @param localDocId local document id
     * @param score computed score
     */
    public void offer(
            final long barrelId,
            final int barrelOrder,
            final long barrelGeneration,
            final int localDocId,
            final double score) {
        if (this.sorted) {
            for (int parent = this.count / 2 - 1; parent >= 0; parent--) {
                siftDown(parent, this.count);
            }
            this.sorted = false;
        }
        if (this.count < this.barrelIds.length) {
            final int index = this.count;
            this.count++;
            set(index, barrelId, barrelOrder, barrelGeneration, localDocId, score);
            siftUp(index);
            return;
        }
        if (isBetter(
                score,
                barrelOrder,
                barrelId,
                barrelGeneration,
                localDocId,
                this.scores[0],
                this.barrelOrders[0],
                this.barrelIds[0],
                this.barrelGenerations[0],
                this.localDocIds[0])) {
            set(0, barrelId, barrelOrder, barrelGeneration, localDocId, score);
            siftDown(0, this.count);
        }
    }

    /**
     * Returns retained hits in deterministic result order.
     *
     * @return retained hit value objects
     */
    public List<ExactBooleanExecutionHit> hits() {
        return hits(0);
    }

    /**
     * Materializes the retained ranks starting with a zero-based offset. An offset beyond the
     * last retained rank yields an empty list. Construction uses one hit object per returned rank.
     *
     * @param fromIndex first retained index to return, inclusive
     * @return hits at or after the requested rank in final deterministic order
     * @throws IllegalArgumentException if the index is negative
     */
    public List<ExactBooleanExecutionHit> hits(final int fromIndex) {
        if (fromIndex < 0) {
            throw new IllegalArgumentException("Rank offset must be non-negative.");
        }
        final int first = Math.min(fromIndex, this.count);
        if (!this.sorted) {
            sortRetained();
            this.sorted = true;
        }
        for (int index = 0; index < first; index++) {
            if (this.barrelIds[index] < 0L || this.barrelOrders[index] < 0 || this.barrelGenerations[index] < 0L
                    || this.localDocIds[index] < 0 || Double.isNaN(this.scores[index])) {
                throw new IllegalArgumentException("Invalid physical hit in retained Boolean ranks.");
            }
        }
        final ArrayList<ExactBooleanExecutionHit> hits = new ArrayList<>(this.count - first);
        for (int index = first; index < this.count; index++) {
            hits.add(new ExactBooleanExecutionHit(
                    this.barrelIds[index],
                    this.barrelOrders[index],
                    this.barrelGenerations[index],
                    this.localDocIds[index],
                    this.scores[index]));
        }
        return hits;
    }

    private void set(
            final int index,
            final long barrelId,
            final int barrelOrder,
            final long barrelGeneration,
            final int localDocId,
            final double score) {
        this.barrelIds[index] = barrelId;
        this.barrelOrders[index] = barrelOrder;
        this.barrelGenerations[index] = barrelGeneration;
        this.localDocIds[index] = localDocId;
        this.scores[index] = score;
    }

    private void sortRetained() {
        for (int end = this.count - 1; end > 0; end--) {
            swap(0, end);
            siftDown(0, end);
        }
    }

    private void siftUp(final int start) {
        int child = start;
        while (child > 0) {
            final int parent = (child - 1) >>> 1;
            if (!isWorse(child, parent)) {
                return;
            }
            swap(child, parent);
            child = parent;
        }
    }

    private void siftDown(final int start, final int heapSize) {
        int parent = start;
        while (parent < heapSize / 2) {
            final int leftChild = (parent << 1) + 1;
            int worstChild = leftChild;
            final int rightChild = leftChild + 1;
            if (rightChild < heapSize && isWorse(rightChild, leftChild)) {
                worstChild = rightChild;
            }
            if (!isWorse(worstChild, parent)) {
                return;
            }
            swap(parent, worstChild);
            parent = worstChild;
        }
    }

    private boolean isWorse(final int left, final int right) {
        return isBetter(
                this.scores[right],
                this.barrelOrders[right],
                this.barrelIds[right],
                this.barrelGenerations[right],
                this.localDocIds[right],
                this.scores[left],
                this.barrelOrders[left],
                this.barrelIds[left],
                this.barrelGenerations[left],
                this.localDocIds[left]);
    }

    private void swap(final int left, final int right) {
        final long barrelId = this.barrelIds[left];
        final int barrelOrder = this.barrelOrders[left];
        final long barrelGeneration = this.barrelGenerations[left];
        final int localDocId = this.localDocIds[left];
        final double score = this.scores[left];
        copy(right, left);
        set(right, barrelId, barrelOrder, barrelGeneration, localDocId, score);
    }

    private void copy(final int source, final int target) {
        this.barrelIds[target] = this.barrelIds[source];
        this.barrelOrders[target] = this.barrelOrders[source];
        this.barrelGenerations[target] = this.barrelGenerations[source];
        this.localDocIds[target] = this.localDocIds[source];
        this.scores[target] = this.scores[source];
    }

    private static boolean isBetter(
            final double leftScore,
            final int leftBarrelOrder,
            final long leftBarrelId,
            final long leftBarrelGeneration,
            final int leftLocalDocId,
            final double rightScore,
            final int rightBarrelOrder,
            final long rightBarrelId,
            final long rightBarrelGeneration,
            final int rightLocalDocId) {
        if (leftScore != rightScore) {
            return leftScore > rightScore;
        }
        if (leftBarrelOrder != rightBarrelOrder) {
            return leftBarrelOrder < rightBarrelOrder;
        }
        if (leftBarrelId != rightBarrelId) {
            return leftBarrelId < rightBarrelId;
        }
        if (leftBarrelGeneration != rightBarrelGeneration) {
            return leftBarrelGeneration < rightBarrelGeneration;
        }
        return leftLocalDocId < rightLocalDocId;
    }
}

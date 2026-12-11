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
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Primitive score-aware top-N collector for Gamma G9 scoring integration.
 *
 * <p>The collector retains only snapshot-local physical hit coordinates and a {@code double}
 * score. It does not own readers, posting cursors, document keys, document metadata, stored
 * fields, memory mappings, or other materialization resources. Public result materialization must
 * happen after final top-N selection by a caller that holds the corresponding snapshot lifetime.</p>
 *
 * <p>Instances are mutable, not thread-safe, and intended to be owned by one query execution
 * worker. The hot offer path stores data in primitive parallel arrays and performs no per-hit heap
 * allocation. The {@link #hits()} method allocates value objects only after collection has
 * completed.</p>
 */
public final class ScoreAwareTopNCollector {

    private double[] scores;
    private int[] barrelOrders;
    private long[] barrelIds;
    private long[] barrelGenerations;
    private int[] localDocIds;
    private int[] termFrequencies;
    private int[] documentFieldLengths;
    private int count;
    private final int retentionLimit;
    private int remainingHeapSize;
    private long offeredHitCount;
    private long totalAcceptedHitCount;
    private long droppedNaNScoreCount;
    private long positiveInfinityScoreCount;
    private long negativeInfinityScoreCount;
    private boolean finalized;

    /**
     * Creates a collector with the supplied retention limit.
     *
     * <p>A limit of zero is valid. In that mode the collector retains no hits but still counts
     * offered, accepted, NaN, and infinite scores.</p>
     *
     * @param topN maximum number of physical hits to retain; must be non-negative
     * @throws IllegalArgumentException if {@code topN} is negative
     */
    public ScoreAwareTopNCollector(final int topN) {
        if (topN < 0) {
            throw new IllegalArgumentException("topN must be non-negative: " + topN);
        }
        this.retentionLimit = topN;
        final int initialCapacity = Math.min(4, topN);
        this.scores = new double[initialCapacity];
        this.barrelOrders = new int[initialCapacity];
        this.barrelIds = new long[initialCapacity];
        this.barrelGenerations = new long[initialCapacity];
        this.localDocIds = new int[initialCapacity];
        this.termFrequencies = new int[initialCapacity];
        this.documentFieldLengths = new int[initialCapacity];
    }

    /**
     * Offers one scored physical hit to the collector.
     *
     * <p>{@code NaN} scores are dropped before heap comparison and counted in the collector status.
     * Finite scores, including negative and zero scores, are valid. Positive and negative infinity
     * are retained according to normal ordering and counted separately so later query integration
     * can surface bounded diagnostics.</p>
     *
     * @param score score for the physical hit; {@code NaN} is dropped, infinities are accepted
     * @param barrelOrder deterministic manifest or snapshot barrel order; must be non-negative
     * @param barrelId source barrel identifier; must be non-negative
     * @param barrelGeneration source barrel generation; must be non-negative
     * @param localDocId source barrel-local document identifier; must be non-negative
     * @return {@code true} if the hit had a non-NaN score and was accepted into the counted
     *         candidate universe, or {@code false} if it was dropped as {@code NaN}
     * @throws IllegalArgumentException if any physical coordinate is negative
     */
    public boolean offer(
            final double score,
            final int barrelOrder,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId) {
        return offer(score, barrelOrder, barrelId, barrelGeneration, localDocId, 0, 0);
    }

    /**
     * Offers one scored physical hit with optional exact-term scoring evidence.
     *
     * <p>The additional evidence fields are retained only for callers that need to preserve a
     * post-collection internal execution-hit contract. They are not used for ordering and are not
     * public result materialization payload.</p>
     *
     * @param score score for the physical hit; {@code NaN} is dropped, infinities are accepted
     * @param barrelOrder deterministic manifest or snapshot barrel order; must be non-negative
     * @param barrelId source barrel identifier; must be non-negative
     * @param barrelGeneration source barrel generation; must be non-negative
     * @param localDocId source barrel-local document identifier; must be non-negative
     * @param termFrequency matched term frequency, or {@code 0} when not retained
     * @param documentFieldLength document-field length used for scoring, or {@code 0} when unused
     * @return {@code true} if the hit had a non-NaN score and was accepted into the counted
     *         candidate universe, or {@code false} if it was dropped as {@code NaN}
     * @throws IllegalArgumentException if any physical coordinate or evidence value is negative
     */
    public boolean offer(
            final double score,
            final int barrelOrder,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final int termFrequency,
            final int documentFieldLength) {
        if (this.finalized) {
            throw new IllegalStateException("Collector has already been finalized.");
        }
        validatePhysicalHit(barrelOrder, barrelId, barrelGeneration, localDocId);
        validateEvidence(termFrequency, documentFieldLength);
        this.offeredHitCount = increment(this.offeredHitCount);
        if (Double.isNaN(score)) {
            this.droppedNaNScoreCount = increment(this.droppedNaNScoreCount);
            return false;
        }
        this.totalAcceptedHitCount = increment(this.totalAcceptedHitCount);
        if (score == Double.POSITIVE_INFINITY) {
            this.positiveInfinityScoreCount = increment(this.positiveInfinityScoreCount);
        } else if (score == Double.NEGATIVE_INFINITY) {
            this.negativeInfinityScoreCount = increment(this.negativeInfinityScoreCount);
        }
        if (this.retentionLimit == 0) {
            return true;
        }
        if (this.count < this.retentionLimit) {
            growIfFull();
            final int index = this.count;
            this.count++;
            set(index, score, barrelOrder, barrelId, barrelGeneration, localDocId, termFrequency, documentFieldLength);
            siftUp(index);
            return true;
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
            set(0, score, barrelOrder, barrelId, barrelGeneration, localDocId, termFrequency, documentFieldLength);
            siftDown(0, this.count);
        }
        return true;
    }

    /**
     * Returns immutable counters describing collector-level score handling.
     *
     * @return current collector status
     */
    public Status status() {
        return new Status(
                this.offeredHitCount,
                this.totalAcceptedHitCount,
                this.droppedNaNScoreCount,
                this.positiveInfinityScoreCount,
                this.negativeInfinityScoreCount,
                this.count);
    }

    /**
     * Returns the number of retained hits.
     *
     * @return retained hit count, never greater than the configured {@code topN}
     */
    public int retainedHitCount() {
        return this.count;
    }

    /**
     * Copies retained hits in final deterministic order into caller-owned primitive buffers.
     *
     * <p>This method is the allocation-free finalization path for callers that already own their
     * materialization buffers. The first {@link #retainedHitCount()} entries of every supplied
     * buffer are overwritten.</p>
     *
     * @param targetScores target score buffer
     * @param targetBarrelOrders target barrel-order buffer
     * @param targetBarrelIds target barrel-id buffer
     * @param targetBarrelGenerations target barrel-generation buffer
     * @param targetLocalDocIds target local-document-id buffer
     * @throws NullPointerException if any target buffer is {@code null}
     * @throws IllegalArgumentException if any target buffer is shorter than the retained hit count
     */
    public void copyRetainedHits(
            final double[] targetScores,
            final int[] targetBarrelOrders,
            final long[] targetBarrelIds,
            final long[] targetBarrelGenerations,
            final int[] targetLocalDocIds) {
        validateCopyTargets(
                targetScores,
                targetBarrelOrders,
                targetBarrelIds,
                targetBarrelGenerations,
                targetLocalDocIds);
        extractFrom(0);
        for (int index = 0; index < this.count; index++) {
            targetScores[index] = this.scores[index];
            targetBarrelOrders[index] = this.barrelOrders[index];
            targetBarrelIds[index] = this.barrelIds[index];
            targetBarrelGenerations[index] = this.barrelGenerations[index];
            targetLocalDocIds[index] = this.localDocIds[index];
        }
    }

    /**
     * Returns retained physical hits in final deterministic order.
     *
     * <p>The returned list and hit records are allocated after top-N selection. This method is
     * suitable for tests and for final materialization stages, but not for posting traversal hot
     * loops.</p>
     *
     * @return retained physical hit value objects
     */
    public List<Hit> hits() {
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
    public List<Hit> hits(final int fromIndex) {
        if (fromIndex < 0) {
            throw new IllegalArgumentException("Rank offset must be non-negative.");
        }
        final int first = Math.min(fromIndex, this.count);
        extractFrom(first);
        final ArrayList<Hit> hits = new ArrayList<>(this.count - first);
        for (int index = first; index < this.count; index++) {
            hits.add(new Hit(
                    this.scores[index],
                    this.barrelOrders[index],
                    this.barrelIds[index],
                    this.barrelGenerations[index],
                    this.localDocIds[index],
                    this.termFrequencies[index],
                    this.documentFieldLengths[index]));
        }
        return hits;
    }

    private void set(
            final int index,
            final double score,
            final int barrelOrder,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final int termFrequency,
            final int documentFieldLength) {
        this.scores[index] = score;
        this.barrelOrders[index] = barrelOrder;
        this.barrelIds[index] = barrelId;
        this.barrelGenerations[index] = barrelGeneration;
        this.localDocIds[index] = localDocId;
        this.termFrequencies[index] = termFrequency;
        this.documentFieldLengths[index] = documentFieldLength;
    }

    private void extractFrom(final int first) {
        if (!this.finalized) {
            this.remainingHeapSize = this.count;
            this.finalized = true;
        }
        // The extracted suffix stays in final rank order across repeated reads.
        while (this.remainingHeapSize > Math.max(1, first)) {
            this.remainingHeapSize--;
        final int end = this.remainingHeapSize;
            swap(0, end);
            siftDown(0, end);
        }
    }

    private void growIfFull() {
        if (this.count == this.scores.length) {
            final int capacity = (int) Math.min(this.retentionLimit, 2L * this.count);
            this.scores = Arrays.copyOf(this.scores, capacity);
            this.barrelOrders = Arrays.copyOf(this.barrelOrders, capacity);
            this.barrelIds = Arrays.copyOf(this.barrelIds, capacity);
            this.barrelGenerations = Arrays.copyOf(this.barrelGenerations, capacity);
            this.localDocIds = Arrays.copyOf(this.localDocIds, capacity);
            this.termFrequencies = Arrays.copyOf(this.termFrequencies, capacity);
            this.documentFieldLengths = Arrays.copyOf(this.documentFieldLengths, capacity);
        }
    }

    private void siftUp(final int start) {
        int child = start;
        while (child > 0) {
            final int parent = (child - 1) >>> 1;
            if (!isWorse(
                    this.scores[child],
                    this.barrelOrders[child],
                    this.barrelIds[child],
                    this.barrelGenerations[child],
                    this.localDocIds[child],
                    this.scores[parent],
                    this.barrelOrders[parent],
                    this.barrelIds[parent],
                    this.barrelGenerations[parent],
                    this.localDocIds[parent])) {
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
            if (rightChild < heapSize && isWorse(
                    this.scores[rightChild],
                    this.barrelOrders[rightChild],
                    this.barrelIds[rightChild],
                    this.barrelGenerations[rightChild],
                    this.localDocIds[rightChild],
                    this.scores[leftChild],
                    this.barrelOrders[leftChild],
                    this.barrelIds[leftChild],
                    this.barrelGenerations[leftChild],
                    this.localDocIds[leftChild])) {
                worstChild = rightChild;
            }
            if (!isWorse(
                    this.scores[worstChild],
                    this.barrelOrders[worstChild],
                    this.barrelIds[worstChild],
                    this.barrelGenerations[worstChild],
                    this.localDocIds[worstChild],
                    this.scores[parent],
                    this.barrelOrders[parent],
                    this.barrelIds[parent],
                    this.barrelGenerations[parent],
                    this.localDocIds[parent])) {
                return;
            }
            swap(parent, worstChild);
            parent = worstChild;
        }
    }

    private void swap(final int left, final int right) {
        final double score = this.scores[left];
        final int barrelOrder = this.barrelOrders[left];
        final long barrelId = this.barrelIds[left];
        final long barrelGeneration = this.barrelGenerations[left];
        final int localDocId = this.localDocIds[left];
        final int termFrequency = this.termFrequencies[left];
        final int documentFieldLength = this.documentFieldLengths[left];
        copy(right, left);
        set(right, score, barrelOrder, barrelId, barrelGeneration, localDocId, termFrequency, documentFieldLength);
    }

    private void copy(final int source, final int target) {
        this.scores[target] = this.scores[source];
        this.barrelOrders[target] = this.barrelOrders[source];
        this.barrelIds[target] = this.barrelIds[source];
        this.barrelGenerations[target] = this.barrelGenerations[source];
        this.localDocIds[target] = this.localDocIds[source];
        this.termFrequencies[target] = this.termFrequencies[source];
        this.documentFieldLengths[target] = this.documentFieldLengths[source];
    }

    private static void validatePhysicalHit(
            final int barrelOrder,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId) {
        if (barrelOrder < 0) {
            throw new IllegalArgumentException("barrelOrder must be non-negative: " + barrelOrder);
        }
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (barrelGeneration < 0L) {
            throw new IllegalArgumentException("barrelGeneration must be non-negative: " + barrelGeneration);
        }
        if (localDocId < 0) {
            throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
        }
    }

    private static void validateEvidence(final int termFrequency, final int documentFieldLength) {
        if (termFrequency < 0) {
            throw new IllegalArgumentException("termFrequency must be non-negative: " + termFrequency);
        }
        if (documentFieldLength < 0) {
            throw new IllegalArgumentException("documentFieldLength must be non-negative: " + documentFieldLength);
        }
    }

    private void validateCopyTargets(
            final double[] targetScores,
            final int[] targetBarrelOrders,
            final long[] targetBarrelIds,
            final long[] targetBarrelGenerations,
            final int[] targetLocalDocIds) {
        Objects.requireNonNull(targetScores, "targetScores");
        Objects.requireNonNull(targetBarrelOrders, "targetBarrelOrders");
        Objects.requireNonNull(targetBarrelIds, "targetBarrelIds");
        Objects.requireNonNull(targetBarrelGenerations, "targetBarrelGenerations");
        Objects.requireNonNull(targetLocalDocIds, "targetLocalDocIds");
        if (targetScores.length < this.count
                || targetBarrelOrders.length < this.count
                || targetBarrelIds.length < this.count
                || targetBarrelGenerations.length < this.count
                || targetLocalDocIds.length < this.count) {
            throw new IllegalArgumentException("All target buffers must hold the retained hit count.");
        }
    }

    private static long increment(final long value) {
        if (value == Long.MAX_VALUE) {
            return Long.MAX_VALUE;
        }
        return value + 1L;
    }

    private static boolean combinedCountExceedsLimit(
            final long left,
            final long right,
            final long limit) {
        if (limit == Long.MAX_VALUE) {
            return false;
        }
        return left > limit || right > limit - left;
    }

    private static boolean isWorse(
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
        return isBetter(
                rightScore,
                rightBarrelOrder,
                rightBarrelId,
                rightBarrelGeneration,
                rightLocalDocId,
                leftScore,
                leftBarrelOrder,
                leftBarrelId,
                leftBarrelGeneration,
                leftLocalDocId);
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
        if (leftScore > rightScore) {
            return true;
        }
        if (leftScore < rightScore) {
            return false;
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

    /**
     * Snapshot-local scored physical hit retained by {@link ScoreAwareTopNCollector}.
     *
     * <p>The record intentionally carries no public document identity, metadata, stored fields, or
     * reader reference. It is a post-collection transfer object for final materialization.</p>
     *
     * @param score retained score; may be finite or infinite, but not {@code NaN}
     * @param barrelOrder deterministic manifest or snapshot barrel order
     * @param barrelId source barrel identifier
     * @param barrelGeneration source barrel generation
     * @param localDocId source barrel-local document identifier
     * @param termFrequency retained matched term frequency, or {@code 0} when not supplied
     * @param documentFieldLength retained document-field length, or {@code 0} when not supplied
     */
    public record Hit(
            double score,
            int barrelOrder,
            long barrelId,
            long barrelGeneration,
            int localDocId,
            int termFrequency,
            int documentFieldLength) {

        /**
         * Creates a retained physical hit without auxiliary scoring evidence.
         *
         * @param score retained score; may be finite or infinite, but not {@code NaN}
         * @param barrelOrder deterministic manifest or snapshot barrel order
         * @param barrelId source barrel identifier
         * @param barrelGeneration source barrel generation
         * @param localDocId source barrel-local document identifier
         */
        public Hit(
                final double score,
                final int barrelOrder,
                final long barrelId,
                final long barrelGeneration,
                final int localDocId) {
            this(score, barrelOrder, barrelId, barrelGeneration, localDocId, 0, 0);
        }

        /**
         * Creates a validated retained physical hit.
         *
         * @throws IllegalArgumentException if {@code score} is {@code NaN} or if any physical
         *         coordinate is negative
         */
        public Hit {
            if (Double.isNaN(score)) {
                throw new IllegalArgumentException("score must not be NaN.");
            }
            validatePhysicalHit(barrelOrder, barrelId, barrelGeneration, localDocId);
            validateEvidence(termFrequency, documentFieldLength);
        }
    }

    /**
     * Immutable collector status with bounded invalid-score counters.
     *
     * @param offeredHitCount structurally valid offer calls observed by the collector
     * @param totalAcceptedHitCount non-NaN hits accepted into the counted candidate universe
     * @param droppedNaNScoreCount hits dropped because their score was {@code NaN}
     * @param positiveInfinityScoreCount accepted hits whose score was {@code +Infinity}
     * @param negativeInfinityScoreCount accepted hits whose score was {@code -Infinity}
     * @param retainedHitCount number of currently retained top-N hits
     */
    public record Status(
            long offeredHitCount,
            long totalAcceptedHitCount,
            long droppedNaNScoreCount,
            long positiveInfinityScoreCount,
            long negativeInfinityScoreCount,
            int retainedHitCount) {

        /**
         * Creates a validated collector status.
         *
         * @throws IllegalArgumentException if a count is negative, if retained hits are negative,
         *         or if the counter relationships are inconsistent
         */
        public Status {
            if (offeredHitCount < 0L
                    || totalAcceptedHitCount < 0L
                    || droppedNaNScoreCount < 0L
                    || positiveInfinityScoreCount < 0L
                    || negativeInfinityScoreCount < 0L
                    || retainedHitCount < 0) {
                throw new IllegalArgumentException("Collector status counts must be non-negative.");
            }
            if (totalAcceptedHitCount > offeredHitCount || droppedNaNScoreCount > offeredHitCount) {
                throw new IllegalArgumentException("Collector status counts are inconsistent.");
            }
            if (combinedCountExceedsLimit(totalAcceptedHitCount, droppedNaNScoreCount, offeredHitCount)) {
                throw new IllegalArgumentException("Collector status counts are inconsistent.");
            }
            if (combinedCountExceedsLimit(
                    positiveInfinityScoreCount,
                    negativeInfinityScoreCount,
                    totalAcceptedHitCount)) {
                throw new IllegalArgumentException("Collector status counts are inconsistent.");
            }
            if (totalAcceptedHitCount != Long.MAX_VALUE && retainedHitCount > totalAcceptedHitCount) {
                throw new IllegalArgumentException("Collector status counts are inconsistent.");
            }
        }

        /**
         * Returns accepted infinite-score hits regardless of sign.
         *
         * @return total accepted infinite-score hit count
         */
        public long infiniteScoreCount() {
            final long remaining = Long.MAX_VALUE - this.positiveInfinityScoreCount;
            if (this.negativeInfinityScoreCount > remaining) {
                return Long.MAX_VALUE;
            }
            return this.positiveInfinityScoreCount + this.negativeInfinityScoreCount;
        }
    }
}

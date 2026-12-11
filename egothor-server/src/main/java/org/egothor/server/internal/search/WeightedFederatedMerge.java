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

package org.egothor.server.internal.search;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Bounded, deterministic merge of detached local search candidates.
 *
 * <p>One completed source batch is consumed at a time. The collector retains only the best
 * {@code offset + limit} primitive candidates, including the evidence needed for later guarded
 * materialization. A caller must finish every selected source before publishing a result; a
 * selected source failure invalidates the entire collector.</p>
 */
final class WeightedFederatedMerge {

    private static final BigDecimal MIN_WEIGHT = new BigDecimal("0.000001");
    private static final BigDecimal MAX_WEIGHT = new BigDecimal("1000000");
    private static final int MAX_MEMBERS = 64;

    private final int offset;
    private final int limit;
    private final int capacity;
    private final String[] sourceIds;
    private final String[] heapSourceIds;
    private final int[] heapLocalRanks;
    private final long[] heapBarrelIds;
    private final int[] heapBarrelOrders;
    private final long[] heapBarrelGenerations;
    private final int[] heapLocalDocIds;
    private final long[] heapManifestGenerations;
    private final double[] heapWeightedScores;

    private int sourceCount;
    private int size;
    private long offeredCount;
    private int maximumRetained;
    private boolean finished;
    private boolean failed;

    WeightedFederatedMerge(final int offset, final int limit, final int maxWindow) {
        this(offset, limit, (long) offset + limit, maxWindow);
    }

    WeightedFederatedMerge(
            final int offset,
            final int limit,
            final long retainedTopW,
            final int maxWindow) {
        if (offset < 0 || limit <= 0 || maxWindow <= 0) {
            throw new IllegalArgumentException("Federated window bounds are invalid.");
        }
        final long endExclusive = (long) offset + limit;
        if (retainedTopW < endExclusive || retainedTopW > maxWindow
                || retainedTopW > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Federated window exceeds the configured limit.");
        }
        this.offset = offset;
        this.limit = limit;
        this.capacity = (int) retainedTopW;
        this.sourceIds = new String[MAX_MEMBERS];
        this.heapSourceIds = new String[capacity];
        this.heapLocalRanks = new int[capacity];
        this.heapBarrelIds = new long[capacity];
        this.heapBarrelOrders = new int[capacity];
        this.heapBarrelGenerations = new long[capacity];
        this.heapLocalDocIds = new int[capacity];
        this.heapManifestGenerations = new long[capacity];
        this.heapWeightedScores = new double[capacity];
    }

    /**
     * Consumes a single source's already sorted local top-W candidate batch.
     *
     * <p>Every candidate is checked before it is offered to the bounded heap. If a later candidate
     * fails validation, the collector becomes terminally unusable and cannot publish a partial
     * window, regardless of heap cutoff.</p>
     */
    void offerMember(final String sourceId, final BigDecimal weight, final CandidateBatch batch) {
        if (finished || failed) {
            throw new IllegalStateException("Federated merge is no longer usable.");
        }
        boolean completed = false;
        try {
            offerValidatedMember(sourceId, weight, batch);
            completed = true;
        } finally {
            if (!completed) {
                failed = true;
            }
        }
    }

    private void offerValidatedMember(final String sourceId, final BigDecimal weight, final CandidateBatch batch) {
        final String validatedId = Objects.requireNonNull(sourceId, "sourceId");
        if (validatedId.isBlank()) {
            throw new IllegalArgumentException("sourceId must not be blank.");
        }
        if (sourceCount >= MAX_MEMBERS) {
            throw new IllegalArgumentException("Federated member limit exceeded.");
        }
        for (int member = 0; member < sourceCount; member++) {
            if (sourceIds[member].equals(validatedId)) {
                throw new IllegalArgumentException("Federated member occurs more than once.");
            }
        }
        final BigDecimal validatedWeight = Objects.requireNonNull(weight, "weight");
        if (validatedWeight.scale() > 6
                || validatedWeight.compareTo(MIN_WEIGHT) < 0
                || validatedWeight.compareTo(MAX_WEIGHT) > 0) {
            throw new IllegalArgumentException("Federated member weight is outside the accepted range.");
        }
        final double binaryWeight = validatedWeight.doubleValue();
        final CandidateBatch candidates = Objects.requireNonNull(batch, "batch");
        final int count = candidates.size();
        final long manifestGeneration = candidates.manifestGeneration();
        if (count < 0 || count > capacity || manifestGeneration < 0L) {
            throw new IllegalArgumentException("Federated candidate batch bounds are invalid.");
        }
        sourceIds[sourceCount] = validatedId;
        sourceCount++;
        double previousLocalScore = Double.POSITIVE_INFINITY;
        for (int candidate = 0; candidate < count; candidate++) {
            final double localScore = candidates.score(candidate);
            final double product = binaryWeight * localScore;
            final long barrelId = candidates.barrelId(candidate);
            final int barrelOrder = candidates.barrelOrder(candidate);
            final long barrelGeneration = candidates.barrelGeneration(candidate);
            final int localDocId = candidates.localDocId(candidate);
            if (!Double.isFinite(localScore) || !Double.isFinite(product)
                    || localScore > previousLocalScore
                    || barrelId < 0L
                    || barrelOrder < 0
                    || barrelGeneration < 0L
                    || localDocId < 0) {
                throw new IllegalArgumentException("Federated candidate batch contains invalid evidence.");
            }
            previousLocalScore = localScore;
            offer(validatedId, candidate, product == 0.0d ? 0.0d : product,
                    barrelOrder, barrelId, barrelGeneration, localDocId, manifestGeneration);
        }
        offeredCount += count;
    }

    RankedWindow finish() {
        if (finished || failed) {
            throw new IllegalStateException("Federated merge is no longer usable.");
        }
        finished = true;
        for (int end = size - 1; end > 0; end--) {
            swap(0, end);
            siftDown(0, end);
        }
        return new RankedWindow(
                offset, limit, size, heapSourceIds, heapLocalRanks, heapBarrelOrders, heapBarrelIds,
                heapBarrelGenerations, heapLocalDocIds, heapManifestGenerations, heapWeightedScores);
    }

    long offeredCount() {
        return offeredCount;
    }

    int maximumRetained() {
        return maximumRetained;
    }

    private void offer(
            final String sourceId,
            final int localRank,
            final double score,
            final int barrelOrder,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final long manifestGeneration) {
        if (size == capacity) {
            if (compare(score, sourceId, localRank, 0) >= 0) {
                return;
            }
            write(0, sourceId, localRank, score,
                    barrelOrder, barrelId, barrelGeneration, localDocId, manifestGeneration);
            siftDown(0, size);
            return;
        }
        final int position = size;
        size++;
        write(position, sourceId, localRank, score,
                barrelOrder, barrelId, barrelGeneration, localDocId, manifestGeneration);
        siftUp(position);
        maximumRetained = Math.max(maximumRetained, size);
    }

    private void write(
            final int position,
            final String sourceId,
            final int localRank,
            final double score,
            final int barrelOrder,
            final long barrelId,
            final long barrelGeneration,
            final int localDocId,
            final long manifestGeneration) {
        heapSourceIds[position] = sourceId;
        heapLocalRanks[position] = localRank;
        heapBarrelOrders[position] = barrelOrder;
        heapBarrelIds[position] = barrelId;
        heapBarrelGenerations[position] = barrelGeneration;
        heapLocalDocIds[position] = localDocId;
        heapManifestGenerations[position] = manifestGeneration;
        heapWeightedScores[position] = score;
    }

    private void siftUp(final int initialPosition) {
        int position = initialPosition;
        while (position > 0) {
            final int parent = (position - 1) >>> 1;
            if (compare(position, parent) <= 0) {
                return;
            }
            swap(position, parent);
            position = parent;
        }
    }

    private void siftDown(final int initialPosition, final int endExclusive) {
        int position = initialPosition;
        while (true) {
            final int left = (position << 1) + 1;
            if (left >= endExclusive) {
                return;
            }
            final int right = left + 1;
            int worse = left;
            if (right < endExclusive && compare(right, left) > 0) {
                worse = right;
            }
            if (compare(worse, position) <= 0) {
                return;
            }
            swap(worse, position);
            position = worse;
        }
    }

    private int compare(final int first, final int second) {
        return compare(heapWeightedScores[first], heapSourceIds[first], heapLocalRanks[first], second);
    }

    private int compare(final double score, final String sourceId, final int localRank, final int second) {
        final int scoreOrder = Double.compare(heapWeightedScores[second], score);
        if (scoreOrder != 0) {
            return scoreOrder;
        }
        final int sourceOrder = sourceId.compareTo(heapSourceIds[second]);
        return sourceOrder != 0 ? sourceOrder : Integer.compare(localRank, heapLocalRanks[second]);
    }

    private void swap(final int first, final int second) {
        final String sourceId = heapSourceIds[first];
        heapSourceIds[first] = heapSourceIds[second];
        heapSourceIds[second] = sourceId;
        final int localRank = heapLocalRanks[first];
        heapLocalRanks[first] = heapLocalRanks[second];
        heapLocalRanks[second] = localRank;
        final long barrelId = heapBarrelIds[first];
        heapBarrelIds[first] = heapBarrelIds[second];
        heapBarrelIds[second] = barrelId;
        final int barrelOrder = heapBarrelOrders[first];
        heapBarrelOrders[first] = heapBarrelOrders[second];
        heapBarrelOrders[second] = barrelOrder;
        final long barrelGeneration = heapBarrelGenerations[first];
        heapBarrelGenerations[first] = heapBarrelGenerations[second];
        heapBarrelGenerations[second] = barrelGeneration;
        final int localDocId = heapLocalDocIds[first];
        heapLocalDocIds[first] = heapLocalDocIds[second];
        heapLocalDocIds[second] = localDocId;
        final long manifestGeneration = heapManifestGenerations[first];
        heapManifestGenerations[first] = heapManifestGenerations[second];
        heapManifestGenerations[second] = manifestGeneration;
        final double score = heapWeightedScores[first];
        heapWeightedScores[first] = heapWeightedScores[second];
        heapWeightedScores[second] = score;
    }

    /**
     * Detached source-owned primitive evidence for one immutable local top-W batch.
     *
     * <p>Implementations must return stable values for the duration of this call. No method may
     * expose mutable workspace storage, acquire a reader lease, or materialize a document key or
     * metadata. The merge copies only retained candidate fields into its own arrays.</p>
     */
    interface CandidateBatch {
        int size();

        long manifestGeneration();

        long barrelId(int position);

        int barrelOrder(int position);

        long barrelGeneration(int position);

        int localDocId(int position);

        double score(int position);
    }

    /** Immutable primitive-backed page evidence; accessors never expose mutable arrays. */
    static final class RankedWindow {

        private final int offset;
        private final int limit;
        private final int count;
        private final String[] sourceIds;
        private final int[] localRanks;
        private final long[] barrelIds;
        private final int[] barrelOrders;
        private final long[] barrelGenerations;
        private final int[] localDocIds;
        private final long[] manifestGenerations;
        private final double[] weightedScores;

        private RankedWindow(
                final int offset,
                final int limit,
                final int count,
                final String[] sourceIds,
                final int[] localRanks,
                final int[] barrelOrders,
                final long[] barrelIds,
                final long[] barrelGenerations,
                final int[] localDocIds,
                final long[] manifestGenerations,
                final double[] weightedScores) {
            this.offset = offset;
            this.limit = limit;
            this.count = count;
            this.sourceIds = sourceIds;
            this.localRanks = localRanks;
            this.barrelOrders = barrelOrders;
            this.barrelIds = barrelIds;
            this.barrelGenerations = barrelGenerations;
            this.localDocIds = localDocIds;
            this.manifestGenerations = manifestGenerations;
            this.weightedScores = weightedScores;
        }

        int size() {
            return count;
        }

        int pageStart() {
            return Math.min(offset, count);
        }

        int pageSize() {
            return Math.max(0, Math.min(limit, count - offset));
        }

        RankedWindow pageAt(final int requestedOffset, final int requestedLimit) {
            if (requestedOffset < 0 || requestedLimit <= 0
                    || (long) requestedOffset + requestedLimit > sourceIds.length) {
                throw new IllegalArgumentException("Page exceeds the retained candidate window.");
            }
            return new RankedWindow(requestedOffset, requestedLimit, count, sourceIds, localRanks,
                    barrelOrders, barrelIds, barrelGenerations, localDocIds,
                    manifestGenerations, weightedScores);
        }

        long globalRank(final int position) {
            return (long) position + 1L;
        }

        String sourceId(final int position) {
            return sourceIds[position];
        }

        int localRank(final int position) {
            return localRanks[position];
        }

        long barrelId(final int position) {
            return barrelIds[position];
        }

        int barrelOrder(final int position) {
            return barrelOrders[position];
        }

        long barrelGeneration(final int position) {
            return barrelGenerations[position];
        }

        int localDocId(final int position) {
            return localDocIds[position];
        }

        long manifestGeneration(final int position) {
            return manifestGenerations[position];
        }

        double weightedScore(final int position) {
            return weightedScores[position];
        }
    }
}

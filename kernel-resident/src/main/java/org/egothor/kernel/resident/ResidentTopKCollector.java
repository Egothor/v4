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
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchWindow;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.resident.internal.persistence.ResidentLiveDocsBatchFilter;
import org.egothor.kernel.resident.internal.persistence.ResidentLiveDocsHitSink;

/**
 * Bounded in-memory top-k collector with deterministic tie-breaking.
 *
 * <p>Uses a min-heap view for fast bulk insertion and in-place heap extraction to produce
 * descending-score output order. Query execution keeps a bounded internal buffer; result
 * materialization may allocate the returned list.</p>
 */
final class ResidentTopKCollector implements ResidentLiveDocsHitSink {

    /**
     * Barrel identifiers retained for the current top-k result set.
     */
    private long[] barrelIds;
    /**
     * Local document ids retained in parallel with {@link #barrelIds}.
     */
    private int[] localDocIds;
    /**
     * Scores retained in parallel with search hits.
     */
    private double[] scores;
    private int[] sourceIndexes;
    private final ResidentResultMaterializationObserver materializationObserver;
    /**
     * Number of retained hits.
     */
    private int count;
    private final int retentionLimit;
    private int remainingHeapSize;
    private boolean sorted;
    private int activeSourceIndex;
    private final boolean membershipOnly;

    /**
     * Creates a bounded top-k accumulator with deterministic live-doc filtering semantics.
     *
     * @param topK maximum number of results retained by this collector
     */
    ResidentTopKCollector(final int topK) {
        this(topK, ResidentResultMaterializationObserver.NONE);
    }

    ResidentTopKCollector(
            final int topK,
            final ResidentResultMaterializationObserver materializationObserver) {
        this(topK, materializationObserver, false);
    }

    ResidentTopKCollector(final int topK, final ResidentResultMaterializationObserver materializationObserver,
            final boolean membershipOnly) {
        this.membershipOnly = membershipOnly;
        if (topK <= 0) {
            throw new IllegalArgumentException("topK must be positive: " + topK);
        }
        this.retentionLimit = topK;
        final int initialCapacity = Math.min(4, topK);
        this.barrelIds = new long[initialCapacity];
        this.localDocIds = new int[initialCapacity];
        this.scores = new double[initialCapacity];
        this.sourceIndexes = new int[initialCapacity];
        this.materializationObserver = Objects.requireNonNull(materializationObserver, "materializationObserver");
        this.activeSourceIndex = -1;
    }

    /**
     * Clears the in-memory collector for reuse.
     */
    void reset() {
        this.count = 0;
        this.sorted = false;
    }

    /**
     * Offers a dense batch of decoded postings to the top-k retention heap.
     *
     * <p>The method applies live-doc filtering before insertion and returns the number of live hits
     * observed in the batch. Insertion is in-place and bounds-checked against the batch buffer
     * capacities.</p>
     *
     * @param barrelId source barrel identifier for emitted hits
     * @param batchLocalDocIds local document ids output from a posting cursor
     * @param batchFrequencies per-hit scores/frequencies aligned with {@code batchLocalDocIds}
     * @param liveDocs live-docs filter for query-time visibility
     * @param batchCount number of valid entries in the batch arrays
     * @return number of entries accepted by live-doc filtering
     */
    long offerBatch(
            final long barrelId,
            final int sourceIndex,
            final int[] batchLocalDocIds,
            final int[] batchFrequencies,
            final LiveDocsView liveDocs,
            final int batchCount) {
        Objects.requireNonNull(batchLocalDocIds, "batchLocalDocIds");
        Objects.requireNonNull(batchFrequencies, "batchFrequencies");
        Objects.requireNonNull(liveDocs, "liveDocs");
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (sourceIndex < 0) {
            throw new IllegalArgumentException("sourceIndex must be non-negative: " + sourceIndex);
        }
        if (batchCount < 0 || batchCount > batchLocalDocIds.length || batchCount > batchFrequencies.length) {
            throw new IllegalArgumentException("batchCount must be within the supplied buffer ranges.");
        }
        if (liveDocs instanceof ResidentLiveDocsBatchFilter batchFilter) {
            this.activeSourceIndex = sourceIndex;
            try {
                return batchFilter.offerLiveBatch(barrelId, batchLocalDocIds, batchFrequencies, batchCount, this);
            } finally {
                this.activeSourceIndex = -1;
            }
        }
        long liveHits = 0L;
        for (int index = 0; index < batchCount; index++) {
            final int localDocId = batchLocalDocIds[index];
            if (liveDocs.isLive(localDocId)) {
                offer(barrelId, sourceIndex, localDocId, this.membershipOnly ? 0.0D : batchFrequencies[index]);
                liveHits++;
            }
        }
        return liveHits;
    }

    /**
     * Offers already deduplicated scored local documents to the top-k retention heap.
     *
     * <p>Prefix disjunction execution uses this method after it has accumulated all accepted
     * expanded terms for one barrel and has already applied live-doc filtering. The method does not
     * inspect {@code liveDocs}; callers are responsible for supplying only visible documents.</p>
     *
     * @param barrelId source barrel identifier for emitted hits
     * @param scoredLocalDocIds local document ids with a positive score
     * @param scores scores aligned with {@code scoredLocalDocIds}
     * @param scoredCount number of valid entries in {@code scoredLocalDocIds}
     */
    void offerScoredDocuments(
            final long barrelId,
            final int sourceIndex,
            final int[] scoredLocalDocIds,
            final double[] scores,
            final int scoredCount) {
        Objects.requireNonNull(scoredLocalDocIds, "scoredLocalDocIds");
        Objects.requireNonNull(scores, "scores");
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (sourceIndex < 0) {
            throw new IllegalArgumentException("sourceIndex must be non-negative: " + sourceIndex);
        }
        if (scoredCount < 0 || scoredCount > scoredLocalDocIds.length || scoredCount > scores.length) {
            throw new IllegalArgumentException("scoredCount must be within the supplied scored document ranges.");
        }
        for (int index = 0; index < scoredCount; index++) {
            final int localDocId = scoredLocalDocIds[index];
            if (localDocId < 0) {
                throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
            }
            final double score = scores[index];
            if (score > 0.0D) {
                offer(barrelId, sourceIndex, localDocId, score);
            }
        }
    }

    @Override
    public void acceptLiveHit(final long barrelId, final int localDocId, final int frequency) {
        offer(barrelId, this.activeSourceIndex, localDocId, this.membershipOnly ? 0.0D : frequency);
    }

    private void offer(final long barrelId, final int sourceIndex, final int localDocId, final double score) {
        if (this.sorted) {
            for (int parent = this.count / 2 - 1; parent >= 0; parent--) {
                siftDown(parent, this.count);
            }
            this.sorted = false;
        }
        if (this.count < this.retentionLimit) {
            growIfFull();
            final int index = this.count;
            this.count++;
            this.barrelIds[index] = barrelId;
            this.sourceIndexes[index] = sourceIndex;
            this.localDocIds[index] = localDocId;
            this.scores[index] = score;
            siftUp(index);
            return;
        }

        if (isBetter(score, this.membershipOnly ? sourceIndex : barrelId, localDocId, this.scores[0],
                rankingBarrel(0), this.localDocIds[0])) {
            this.barrelIds[0] = barrelId;
            this.sourceIndexes[0] = sourceIndex;
            this.localDocIds[0] = localDocId;
            this.scores[0] = score;
            siftDown(0, this.count);
        }
    }

    /**
     * Returns the current top-k result set sorted by descending score.
     *
     * <p>The returned hits are copied into a new list but no additional posting allocations happen
     * during this step. The supplied {@code totalHits} value is propagated for caller-side
     * visibility.</p>
     *
     * @param totalHits total number of hits discovered before truncation
     * @return sorted top-k result window
     */
    SearchResult result(final long totalHits, final List<? extends BarrelReader> readers) {
        return result(totalHits, readers, SearchWindow.first(this.retentionLimit));
    }

    /**
     * Returns the requested ranked result window from the retained top-k result set.
     *
     * <p>The collector may retain prefix ranks required to compute a later window, but this method
     * materializes public {@link SearchHit} objects only for ranks inside {@code window}.</p>
     *
     * @param totalHits total number of hits discovered before truncation
     * @param readers barrel readers aligned with retained source indexes
     * @param window one-based ranked result window
     * @return sorted search result containing only requested public hits
     */
    SearchResult result(
            final long totalHits,
            final List<? extends BarrelReader> readers,
            final SearchWindow window) {
        Objects.requireNonNull(readers, "readers");
        Objects.requireNonNull(window, "window");
        final int startIndex = Math.min(window.zeroBasedStartIndex(), this.count);
        extractFrom(startIndex);
        final int endIndex = Math.min(this.count, startIndex + window.maxHits());
        final List<SearchHit> hits = new ArrayList<>(endIndex - startIndex);
        for (int index = startIndex; index < endIndex; index++) {
            final BarrelReader reader = readers.get(this.sourceIndexes[index]);
            final int localDocId = this.localDocIds[index];
            DocumentKey key = null;
            if (reader.hasDocumentKey(localDocId)) {
                this.materializationObserver.beforeDocumentKeyRead(this.barrelIds[index], localDocId);
                key = reader.documentKey(localDocId);
            }
            DocumentMetadata metadata = null;
            if (reader.hasDocumentMetadata(localDocId)) {
                this.materializationObserver.beforeMetadataRead(this.barrelIds[index], localDocId);
                metadata = reader.documentMetadata(localDocId);
            }
            hits.add(new SearchHit(this.barrelIds[index], localDocId, -1L, this.scores[index], key, metadata));
        }
        return new SearchResult(hits, totalHits);
    }

    private void extractFrom(final int first) {
        if (!this.sorted) {
            this.remainingHeapSize = this.count;
            this.sorted = true;
        }
        // The extracted suffix stays in final rank order across repeated reads.
        while (this.remainingHeapSize > Math.max(1, first)) {
            this.remainingHeapSize--;
        final int end = this.remainingHeapSize;
            swap(0, end);
            siftDown(0, end);
        }
    }

    private long rankingBarrel(final int index) {
        return this.membershipOnly ? this.sourceIndexes[index] : this.barrelIds[index];
    }

    private void growIfFull() {
        if (this.count == this.scores.length) {
            final int capacity = (int) Math.min(this.retentionLimit, 2L * this.count);
            this.barrelIds = Arrays.copyOf(this.barrelIds, capacity);
            this.localDocIds = Arrays.copyOf(this.localDocIds, capacity);
            this.scores = Arrays.copyOf(this.scores, capacity);
            this.sourceIndexes = Arrays.copyOf(this.sourceIndexes, capacity);
        }
    }

    private void siftUp(final int start) {
        int child = start;
        while (child > 0) {
            final int parent = (child - 1) >>> 1;
            if (!isWorse(this.scores[child], rankingBarrel(child), this.localDocIds[child],
                    this.scores[parent], rankingBarrel(parent), this.localDocIds[parent])) {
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
            if (rightChild < heapSize && isWorse(this.scores[rightChild], rankingBarrel(rightChild),
                    this.localDocIds[rightChild], this.scores[leftChild], rankingBarrel(leftChild),
                    this.localDocIds[leftChild])) {
                worstChild = rightChild;
            }
            if (!isWorse(this.scores[worstChild], rankingBarrel(worstChild), this.localDocIds[worstChild],
                    this.scores[parent], rankingBarrel(parent), this.localDocIds[parent])) {
                return;
            }
            swap(parent, worstChild);
            parent = worstChild;
        }
    }

    private void swap(final int left, final int right) {
        final long barrelId = this.barrelIds[left];
        final int sourceIndex = this.sourceIndexes[left];
        final int localDocId = this.localDocIds[left];
        final double score = this.scores[left];
        this.barrelIds[left] = this.barrelIds[right];
        this.sourceIndexes[left] = this.sourceIndexes[right];
        this.localDocIds[left] = this.localDocIds[right];
        this.scores[left] = this.scores[right];
        this.barrelIds[right] = barrelId;
        this.sourceIndexes[right] = sourceIndex;
        this.localDocIds[right] = localDocId;
        this.scores[right] = score;
    }

    private static boolean isWorse(
            final double leftScore,
            final long leftBarrelId,
            final int leftLocalDocId,
            final double rightScore,
            final long rightBarrelId,
            final int rightLocalDocId) {
        return isBetter(rightScore, rightBarrelId, rightLocalDocId, leftScore, leftBarrelId, leftLocalDocId);
    }

    private static boolean isBetter(
            final double leftScore,
            final long leftBarrelId,
            final int leftLocalDocId,
            final double rightScore,
            final long rightBarrelId,
            final int rightLocalDocId) {
        if (leftScore != rightScore) {
            return leftScore > rightScore;
        }
        if (leftBarrelId != rightBarrelId) {
            return leftBarrelId < rightBarrelId;
        }
        return leftLocalDocId < rightLocalDocId;
    }
}

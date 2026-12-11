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

package org.egothor.kernel.resident.internal.posting;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.live.LiveDocsView;

/**
 * Internal posting-evidence compaction and bounded merge engine.
 *
 * <p>The merger consumes encoded resident posting evidence and liveDocs only. It does not read
 * source documents, does not retain routing state, and does not publish manifests.</p>
 */
final class ResidentPostingEvidenceMerger {

    static final int DEFAULT_DECODE_BATCH_SIZE = 128;

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPostingEvidenceMerger() {
    }

    static ResidentPostingEvidenceMergeResult compact(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs) {
        return compact(
                postingIndex,
                liveDocs,
                Objects.requireNonNull(postingIndex, "postingIndex").canonicalTermEvidence());
    }

    static ResidentPostingEvidenceMergeResult compact(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs,
            final ResidentCanonicalTermEvidence canonicalTermEvidence) {
        return compact(
                postingIndex,
                liveDocs,
                canonicalTermEvidence,
                ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(canonicalTermEvidence));
    }

    static ResidentPostingEvidenceMergeResult compact(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentCanonicalTermEvidenceRequirement canonicalTermEvidenceRequirement) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(liveDocs, "liveDocs");
        Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
        Objects.requireNonNull(canonicalTermEvidenceRequirement, "canonicalTermEvidenceRequirement");
        return merge(
                List.of(new ResidentPostingEvidenceSource(
                        postingIndex,
                        liveDocs,
                        canonicalTermEvidence,
                        canonicalTermEvidenceRequirement)),
                1,
                postingIndex.pageTargetBytes(),
                DEFAULT_DECODE_BATCH_SIZE);
    }

    // SourceState allocation is bounded by caller-approved merge fan-in, not by posting count.
    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    static ResidentPostingEvidenceMergeResult merge(
            final List<ResidentPostingEvidenceSource> sources,
            final int maxInputBarrels,
            final int pageTargetBytes,
            final int decodeBatchSize) {
        Objects.requireNonNull(sources, "sources");
        if (maxInputBarrels <= 0) {
            throw new IllegalArgumentException("maxInputBarrels must be positive: " + maxInputBarrels);
        }
        if (sources.size() > maxInputBarrels) {
            throw new IllegalArgumentException("source count exceeds the bounded merge fan-in.");
        }
        if (decodeBatchSize <= 0) {
            throw new IllegalArgumentException("decodeBatchSize must be positive: " + decodeBatchSize);
        }
        final int validatedPageTargetBytes = ResidentMinimalPostingLayoutPlanner.validatePageTargetBytes(pageTargetBytes);
        if (sources.isEmpty()) {
            return ResidentPostingEvidenceMergeResult.noReplacement();
        }

        final SourceState[] states = new SourceState[sources.size()];
        long targetMaxDoc = 0L;
        try (SourceStateScope sourceStateScope = new SourceStateScope(states)) {
            for (int sourceIndex = 0; sourceIndex < sources.size(); sourceIndex++) {
                final ResidentPostingEvidenceSource source =
                        Objects.requireNonNull(sources.get(sourceIndex), "sources[" + sourceIndex + "]");
                final ResidentLocalDocIdRemapping remapping = ResidentLocalDocIdRemapping.build(source.liveDocs());
                if (remapping.maxDoc() != source.postingIndex().maxDoc()) {
                    throw new IllegalArgumentException("remapping maxDoc must match source posting index maxDoc.");
                }
                final int targetBaseLocalDocId = Math.toIntExact(targetMaxDoc);
                targetMaxDoc = Math.addExact(targetMaxDoc, (long) remapping.liveCount());
                if (!remapping.allDeleted() && source.postingIndex().termCount() > 0) {
                    final SourceState state = new SourceState(
                            sourceIndex,
                            source,
                            source.postingIndex().evidenceCursor(),
                            source.canonicalTermEvidence(),
                            source.canonicalTermEvidenceRequirement(),
                            remapping,
                            targetBaseLocalDocId,
                            decodeBatchSize);
                    if (state.advanceTerm()) {
                        sourceStateScope.add(state);
                    }
                }
            }
            final int targetMaxDocInt = Math.toIntExact(targetMaxDoc);
            if (targetMaxDocInt == 0) {
                return ResidentPostingEvidenceMergeResult.noReplacement();
            }

            final ResidentSortedPostingEvidenceBuilder builder = new ResidentSortedPostingEvidenceBuilder(
                    validatedPageTargetBytes,
                    targetMaxDocInt);
            final ResidentSortedPositionalEvidenceBuilder positionalBuilder =
                    new ResidentSortedPositionalEvidenceBuilder(targetMaxDocInt);
            final ResidentReplacementCanonicalTermEvidenceBuilder canonicalEvidenceBuilder =
                    new ResidentReplacementCanonicalTermEvidenceBuilder();
            final int stateCount = sourceStateScope.count();
            final TermHeap heap = new TermHeap(states, stateCount);
            final int[] group = new int[Math.max(stateCount, 1)];
            final boolean[] groupEmitted = new boolean[Math.max(stateCount, 1)];
            while (!heap.isEmpty()) {
                final int firstStateIndex = heap.removeFirst();
                final SourceState firstState = states[firstStateIndex];
                final int fieldId = firstState.fieldId();
                final long high = firstState.termHashHigh();
                final long low = firstState.termHashLow();
                int groupSize = 0;
                group[groupSize] = firstStateIndex;
                groupSize++;
                while (!heap.isEmpty() && sameKey(firstState, states[heap.first()])) {
                    group[groupSize] = heap.removeFirst();
                    groupSize++;
                }
                sortGroupBySourceOrder(group, groupSize, states);
                boolean termRequiresPositions = false;
                for (int groupIndex = 0; groupIndex < groupSize; groupIndex++) {
                    if (states[group[groupIndex]].hasLivePositionsForCurrentTerm()) {
                        termRequiresPositions = true;
                        break;
                    }
                }
                boolean termStarted = false;
                boolean positionalTermStarted = false;
                for (int groupIndex = 0; groupIndex < groupSize; groupIndex++) {
                    final SourceState state = states[group[groupIndex]];
                    boolean sourceEmitted = false;
                    int decoded = state.decodeNext();
                    while (decoded > 0) {
                        for (int postingIndex = 0; postingIndex < decoded; postingIndex++) {
                            final int targetLocalDocId = state.targetLocalDocId(postingIndex);
                            if (targetLocalDocId != ResidentLocalDocIdRemapping.DELETED) {
                                if (!termStarted) {
                                    builder.startTerm(fieldId, high, low);
                                    termStarted = true;
                                }
                                builder.appendPosting(targetLocalDocId, state.frequency(postingIndex));
                                if (termRequiresPositions) {
                                    if (!positionalTermStarted) {
                                        positionalBuilder.startTerm(fieldId, high, low);
                                        positionalTermStarted = true;
                                    }
                                    state.appendPositions(postingIndex, targetLocalDocId, positionalBuilder);
                                } else if (state.hasPositionsForCurrentTerm()) {
                                    state.skipDeletedOrNonTargetPosition(postingIndex);
                                }
                                sourceEmitted = true;
                            } else if (state.hasPositionsForCurrentTerm()) {
                                state.skipDeletedOrNonTargetPosition(postingIndex);
                            }
                        }
                        decoded = state.decodeNext();
                    }
                    groupEmitted[groupIndex] = sourceEmitted;
                    if (state.advanceTerm()) {
                        heap.add(group[groupIndex]);
                    }
                }
                if (termStarted) {
                    for (int groupIndex = 0; groupIndex < groupSize; groupIndex++) {
                        if (groupEmitted[groupIndex]) {
                            states[group[groupIndex]]
                                    .appendRequiredCanonicalEvidence(fieldId, high, low, canonicalEvidenceBuilder);
                            groupEmitted[groupIndex] = false;
                        }
                    }
                }
            }
            return ResidentPostingEvidenceMergeResult.replacement(
                    builder.build(canonicalEvidenceBuilder.build(), positionalBuilder.build()));
        }
    }

    /**
     * Owns active source states while a replacement merge is in progress.
     */
    private static final class SourceStateScope implements AutoCloseable {

        private final SourceState[] states;
        private int count;

        private SourceStateScope(final SourceState[] states) {
            this.states = states;
        }

        private void add(final SourceState state) {
            this.states[this.count] = state;
            this.count++;
        }

        private int count() {
            return this.count;
        }

        @Override
        public void close() {
            RuntimeException firstFailure = null;
            for (int index = 0; index < this.count; index++) {
                try {
                    this.states[index].closeExternalReader();
                } catch (final IllegalStateException | CorruptBarrelException exception) {
                    if (firstFailure == null) {
                        firstFailure = exception;
                    } else {
                        firstFailure.addSuppressed(exception);
                    }
                }
            }
            if (firstFailure != null) {
                throw firstFailure;
            }
        }
    }

    // The group is bounded by merge fan-in and keeps same-term postings in source order.
    @SuppressWarnings("PMD.AvoidArrayLoops")
    private static void sortGroupBySourceOrder(
            final int[] group,
            final int groupSize,
            final SourceState[] states) {
        for (int index = 1; index < groupSize; index++) {
            final int value = group[index];
            int insert = index - 1;
            while (insert >= 0 && states[group[insert]].sourceOrder() > states[value].sourceOrder()) {
                group[insert + 1] = group[insert];
                insert--;
            }
            group[insert + 1] = value;
        }
    }

    private static boolean sameKey(final SourceState left, final SourceState right) {
        return left.fieldId() == right.fieldId()
                && left.termHashHigh() == right.termHashHigh()
                && left.termHashLow() == right.termHashLow();
    }

    private static int compareKey(final SourceState left, final SourceState right) {
        if (left.fieldId() != right.fieldId()) {
            return Integer.compare(left.fieldId(), right.fieldId());
        }
        if (left.termHashHigh() != right.termHashHigh()) {
            return Long.compare(left.termHashHigh(), right.termHashHigh());
        }
        return Long.compare(left.termHashLow(), right.termHashLow());
    }

    /**
     * Per-source merge cursor state and decoding scratch for one evidence stream.
     *
     * <p>Each instance owns reusable posting buffers for decode batching, the source
     * order for deterministic tie-breaking, and mapping metadata to remap local document
     * ids into the destination merged namespace.</p>
     */
    private static final class SourceState {

        private final int sourceOrder;
        private final ResidentEncodedPostingEvidenceCursor cursor;
        private final SourceCanonicalEvidenceIndex canonicalEvidence;
        private final ResidentCanonicalTermEvidenceRequirement canonicalEvidenceRequirement;
        private final ResidentLocalDocIdRemapping remapping;
        private final int targetBaseLocalDocId;
        private final int[] localDocIds;
        private final int[] frequencies;
        private final int[] positionRecordOffsets;
        private final ResidentTrustedPositionReference trustedPositionReference;
        private final ResidentPostingEvidenceSource source;
        private ResidentExternalPositionRecordReader externalPositionReader;
        private ResidentPositionalPostingCursor ramPositionalCursor;
        private int[] positionScratch;
        private boolean currentTermHasRamPositions;
        private boolean currentTermHasLivePositions;
        private boolean currentTermHasPositions;

        /**
         * Creates an active merge source descriptor with bounded decode buffers.
         *
         * @param sourceOrder immutable source ordering used for stable tie-breaking
         * @param cursor posting evidence cursor positioned for the source stream
         * @param canonicalEvidence canonical term evidence owned by the source barrel
         * @param canonicalEvidenceRequirement fields that require canonical term evidence
         * @param remapping remapping helper from source local doc ids to target local doc ids
         * @param targetBaseLocalDocId base offset added to remapped ids for this source
         * @param decodeBatchSize maximum number of postings decoded per batch; must be positive
         */
        private SourceState(
                final int sourceOrder,
                final ResidentPostingEvidenceSource source,
                final ResidentEncodedPostingEvidenceCursor cursor,
                final ResidentCanonicalTermEvidence canonicalEvidence,
                final ResidentCanonicalTermEvidenceRequirement canonicalEvidenceRequirement,
                final ResidentLocalDocIdRemapping remapping,
                final int targetBaseLocalDocId,
                final int decodeBatchSize) {
            this.sourceOrder = sourceOrder;
            this.source = Objects.requireNonNull(source, "source");
            this.cursor = Objects.requireNonNull(cursor, "cursor");
            this.canonicalEvidence = new SourceCanonicalEvidenceIndex(canonicalEvidence);
            this.canonicalEvidenceRequirement =
                    Objects.requireNonNull(canonicalEvidenceRequirement, "canonicalEvidenceRequirement");
            this.remapping = Objects.requireNonNull(remapping, "remapping");
            this.targetBaseLocalDocId = targetBaseLocalDocId;
            this.localDocIds = new int[decodeBatchSize];
            this.frequencies = new int[decodeBatchSize];
            this.positionRecordOffsets = new int[decodeBatchSize];
            this.trustedPositionReference = new ResidentTrustedPositionReference();
            this.positionScratch = new int[0];
        }

        private boolean advanceTerm() {
            final boolean advanced = this.cursor.nextTerm();
            if (!advanced) {
                return false;
            }
            this.currentTermHasRamPositions = this.source.hasRamPositionalEvidenceForTerm(this.cursor.termIndex());
            if (this.currentTermHasRamPositions) {
                this.ramPositionalCursor = this.source.positionalCursor(
                        this.cursor.fieldId(),
                        this.cursor.termHashHigh(),
                        this.cursor.termHashLow());
            }
            this.currentTermHasLivePositions = this.source.hasLivePositionalEvidenceForTerm(
                    this.cursor.termIndex(),
                    this.remapping);
            this.currentTermHasPositions = this.source.hasPositionalEvidenceForTerm(this.cursor.termIndex());
            return true;
        }

        private int sourceOrder() {
            return this.sourceOrder;
        }

        private int fieldId() {
            return this.cursor.fieldId();
        }

        private long termHashHigh() {
            return this.cursor.termHashHigh();
        }

        private long termHashLow() {
            return this.cursor.termHashLow();
        }

        private int decodeNext() {
            return this.cursor.decodeNext(this.localDocIds, this.frequencies, this.positionRecordOffsets);
        }

        private int targetLocalDocId(final int postingIndex) {
            return this.remapping.targetLocalDocId(this.localDocIds[postingIndex], this.targetBaseLocalDocId);
        }

        private int frequency(final int postingIndex) {
            return this.frequencies[postingIndex];
        }

        private boolean hasLivePositionsForCurrentTerm() {
            return this.currentTermHasLivePositions;
        }

        private boolean hasPositionsForCurrentTerm() {
            return this.currentTermHasPositions;
        }

        private void appendPositions(
                final int postingIndex,
                final int targetLocalDocId,
                final ResidentSortedPositionalEvidenceBuilder positionalBuilder) {
            if (this.currentTermHasRamPositions && this.ramPositionalCursor.nextPosting()) {
                final int sourceLocalDocId = this.localDocIds[postingIndex];
                final int positionalLocalDocId = this.ramPositionalCursor.localDocId();
                if (positionalLocalDocId == sourceLocalDocId) {
                    final int positionCount = this.ramPositionalCursor.positionCount();
                    if (positionCount != this.frequencies[postingIndex]) {
                        throw new IllegalStateException(
                                "Source RAM positional count does not match posting occurrence count.");
                    }
                    ensurePositionScratch(positionCount);
                    this.ramPositionalCursor.copyPositions(this.positionScratch, 0);
                    positionalBuilder.appendPosting(targetLocalDocId, this.positionScratch, positionCount);
                    return;
                }
                if (positionalLocalDocId < sourceLocalDocId) {
                    throw new IllegalStateException("Source RAM positional cursor is behind posting evidence.");
                }
            }
            final int offset = this.positionRecordOffsets[postingIndex];
            final int expectedCount = this.frequencies[postingIndex];
            if (offset < -1) {
                ensurePositionScratch(expectedCount);
                final int decoded = this.source.postingIndex().copyInlinePositionRecordFromMarker(
                        offset,
                        expectedCount,
                        this.positionScratch);
                positionalBuilder.appendPosting(targetLocalDocId, this.positionScratch, decoded);
                return;
            }
            if (this.source.externalPositionRecordReaderFactory() != null) {
                if (offset < 0) {
                    throw new IllegalStateException(
                            "Source persistent positional posting is missing a position-reference offset.");
                }
                this.source.validateExternalPositionDecodeBufferValues(expectedCount);
                ensurePositionScratch(expectedCount);
                this.trustedPositionReference.resetFromPrimary(offset, expectedCount);
                final int decoded = externalPositionReader().readPositions(
                        this.trustedPositionReference,
                        this.positionScratch);
                positionalBuilder.appendPosting(targetLocalDocId, this.positionScratch, decoded);
                return;
            }
            throw new IllegalStateException("Live positional posting cannot be preserved by this replacement source.");
        }

        private void skipDeletedOrNonTargetPosition(final int postingIndex) {
            if (this.currentTermHasRamPositions) {
                final int sourceLocalDocId = this.localDocIds[postingIndex];
                if (!this.ramPositionalCursor.nextPosting()
                        || this.ramPositionalCursor.localDocId() != sourceLocalDocId) {
                    throw new IllegalStateException("Source RAM positional cursor is not aligned with posting evidence.");
                }
            }
        }

        private void ensurePositionScratch(final int required) {
            if (required <= this.positionScratch.length) {
                return;
            }
            this.positionScratch = new int[required];
        }

        private void closeExternalReader() {
            if (this.externalPositionReader != null) {
                this.externalPositionReader.close();
            }
        }

        private ResidentExternalPositionRecordReader externalPositionReader() {
            if (this.externalPositionReader == null) {
                this.externalPositionReader = this.source.openExternalPositionReader();
            }
            return this.externalPositionReader;
        }

        private void appendRequiredCanonicalEvidence(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final ResidentReplacementCanonicalTermEvidenceBuilder builder) {
            final int matchCount = this.canonicalEvidence.appendMatching(fieldId, termHashHigh, termHashLow, builder);
            if (matchCount == 0 && this.canonicalEvidenceRequirement.requiresField(fieldId)) {
                throw new IllegalArgumentException(
                        "Replacement source is missing required canonical term evidence for a surviving term.");
            }
        }
    }

    /**
     * Source-local evidence index ordered by {@code FieldTermKey} for replacement-time lookup.
     */
    private static final class SourceCanonicalEvidenceIndex {

        private final ResidentCanonicalTermEvidence evidence;
        private final int[] orderByTermKey;

        private SourceCanonicalEvidenceIndex(final ResidentCanonicalTermEvidence evidence) {
            this.evidence = Objects.requireNonNull(evidence, "evidence");
            this.orderByTermKey = new int[evidence.count()];
            for (int index = 0; index < this.orderByTermKey.length; index++) {
                this.orderByTermKey[index] = index;
            }
            sortByTermKey(this.orderByTermKey, evidence);
        }

        private int appendMatching(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final ResidentReplacementCanonicalTermEvidenceBuilder builder) {
            final int first = lowerBound(fieldId, termHashHigh, termHashLow);
            int matchCount = 0;
            for (int orderIndex = first; orderIndex < this.orderByTermKey.length; orderIndex++) {
                final int evidenceIndex = this.orderByTermKey[orderIndex];
                final int comparison = compareTermKey(
                        this.evidence.fieldIdAt(evidenceIndex),
                        this.evidence.hashHighAt(evidenceIndex),
                        this.evidence.hashLowAt(evidenceIndex),
                        fieldId,
                        termHashHigh,
                        termHashLow);
                if (comparison != 0) {
                    return matchCount;
                }
                builder.addFrom(this.evidence, evidenceIndex);
                matchCount++;
            }
            return matchCount;
        }

        private int lowerBound(final int fieldId, final long termHashHigh, final long termHashLow) {
            int low = 0;
            int high = this.orderByTermKey.length;
            while (low < high) {
                final int middle = (low + high) >>> 1;
                final int evidenceIndex = this.orderByTermKey[middle];
                final int comparison = compareTermKey(
                        this.evidence.fieldIdAt(evidenceIndex),
                        this.evidence.hashHighAt(evidenceIndex),
                        this.evidence.hashLowAt(evidenceIndex),
                        fieldId,
                        termHashHigh,
                        termHashLow);
                if (comparison < 0) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            return low;
        }

        private static void sortByTermKey(
                final int[] order,
                final ResidentCanonicalTermEvidence evidence) {
            for (int index = 1; index < order.length; index++) {
                final int value = order[index];
                int insert = index;
                while (insert > 0 && compareEvidence(evidence, order[insert - 1], value) > 0) {
                    insert--;
                }
                if (insert != index) {
                    System.arraycopy(order, insert, order, insert + 1, index - insert);
                    order[insert] = value;
                }
            }
        }

        private static int compareEvidence(
                final ResidentCanonicalTermEvidence evidence,
                final int left,
                final int right) {
            final int keyComparison = compareTermKey(
                    evidence.fieldIdAt(left),
                    evidence.hashHighAt(left),
                    evidence.hashLowAt(left),
                    evidence.fieldIdAt(right),
                    evidence.hashHighAt(right),
                    evidence.hashLowAt(right));
            if (keyComparison != 0) {
                return keyComparison;
            }
            final int analyzerComparison = evidence.analyzerIdAt(left).compareTo(evidence.analyzerIdAt(right));
            if (analyzerComparison != 0) {
                return analyzerComparison;
            }
            return evidence.compareBytesAt(left, right);
        }

        private static int compareTermKey(
                final int leftFieldId,
                final long leftHigh,
                final long leftLow,
                final int rightFieldId,
                final long rightHigh,
                final long rightLow) {
            if (leftFieldId != rightFieldId) {
                return Integer.compare(leftFieldId, rightFieldId);
            }
            if (leftHigh != rightHigh) {
                return Long.compare(leftHigh, rightHigh);
            }
            return Long.compare(leftLow, rightLow);
        }
    }

    /**
     * Min-heap over active {@link SourceState} indices used during merge fan-in.
     *
     * <p>The heap orders by term key and source order to keep merge output deterministic
     * under equal keys while remaining bounded by the requested fan-in.</p>
     */
    private static final class TermHeap {

        private final SourceState[] states;
        private final int[] heap;
        private int size;

        /**
         * Builds a heap for the active source window.
         *
         * @param states source cursor states backing heap indices
         * @param stateCount number of active source states to include initially
         */
        private TermHeap(final SourceState[] states, final int stateCount) {
            this.states = states;
            this.heap = new int[Math.max(stateCount, 1)];
            for (int index = 0; index < stateCount; index++) {
                this.heap[index] = index;
            }
            this.size = stateCount;
            for (int index = (this.size >>> 1) - 1; index >= 0; index--) {
                siftDown(index);
            }
        }

        private boolean isEmpty() {
            return this.size == 0;
        }

        private int first() {
            if (this.size == 0) {
                throw new IllegalStateException("Term heap is empty.");
            }
            return this.heap[0];
        }

        private int removeFirst() {
            final int result = first();
            this.size--;
            this.heap[0] = this.heap[this.size];
            if (this.size > 0) {
                siftDown(0);
            }
            return result;
        }

        private void add(final int stateIndex) {
            this.heap[this.size] = stateIndex;
            siftUp(this.size);
            this.size++;
        }

        private void siftUp(final int start) {
            int child = start;
            while (child > 0) {
                final int parent = (child - 1) >>> 1;
                if (compare(this.heap[child], this.heap[parent]) >= 0) {
                    return;
                }
                swap(child, parent);
                child = parent;
            }
        }

        private void siftDown(final int start) {
            int parent = start;
            while (true) {
                final int leftChild = (parent << 1) + 1;
                if (leftChild >= this.size) {
                    return;
                }
                int smallestChild = leftChild;
                final int rightChild = leftChild + 1;
                if (rightChild < this.size && compare(this.heap[rightChild], this.heap[leftChild]) < 0) {
                    smallestChild = rightChild;
                }
                if (compare(this.heap[parent], this.heap[smallestChild]) <= 0) {
                    return;
                }
                swap(parent, smallestChild);
                parent = smallestChild;
            }
        }

        private int compare(final int leftStateIndex, final int rightStateIndex) {
            final int keyComparison = compareKey(this.states[leftStateIndex], this.states[rightStateIndex]);
            if (keyComparison != 0) {
                return keyComparison;
            }
            return Integer.compare(
                    this.states[leftStateIndex].sourceOrder(),
                    this.states[rightStateIndex].sourceOrder());
        }

        private void swap(final int left, final int right) {
            final int value = this.heap[left];
            this.heap[left] = this.heap[right];
            this.heap[right] = value;
        }
    }
}

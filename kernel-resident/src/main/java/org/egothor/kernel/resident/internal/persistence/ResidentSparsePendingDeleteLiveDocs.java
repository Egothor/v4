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

package org.egothor.kernel.resident.internal.persistence;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.ResidentLiveDocsRepresentationPolicy;
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;

/**
 * Transaction-local liveDocs overlay for sparse pending deletes.
 *
 * <p>The overlay is not a persistent format and is not manifest referenced. It carries a sorted
 * primitive list of barrel-local document identifiers that were live in the transaction base
 * snapshot and are pending deletion in the transaction. Publication converts the overlay into the
 * existing generation-owned B6 liveDocs representations.</p>
 */
public final class ResidentSparsePendingDeleteLiveDocs implements LiveDocsView, ResidentLiveDocsBatchFilter {

    private final LiveDocsView baseLiveDocs;
    private final int[] pendingDeletedLocalDocIds;
    private final int liveCount;

    private ResidentSparsePendingDeleteLiveDocs(
            final LiveDocsView baseLiveDocs,
            final int[] pendingDeletedLocalDocIds) {
        this.baseLiveDocs = Objects.requireNonNull(baseLiveDocs, "baseLiveDocs");
        this.pendingDeletedLocalDocIds = Objects.requireNonNull(
                pendingDeletedLocalDocIds,
                "pendingDeletedLocalDocIds").clone();
        validatePendingDeletedLocalDocIds(this.baseLiveDocs, this.pendingDeletedLocalDocIds);
        this.liveCount = Math.subtractExact(this.baseLiveDocs.liveCount(), this.pendingDeletedLocalDocIds.length);
    }

    /**
     * Creates a sparse pending-delete liveDocs overlay.
     *
     * @param baseLiveDocs base snapshot liveDocs
     * @param pendingDeletedLocalDocIds sorted primitive pending deleted document ids
     * @param count number of valid pending entries
     * @param bounds resource bounds used to validate sparse pending-delete storage
     * @return sparse pending-delete overlay
     */
    public static ResidentSparsePendingDeleteLiveDocs create(
            final LiveDocsView baseLiveDocs,
            final int[] pendingDeletedLocalDocIds,
            final int count,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(baseLiveDocs, "baseLiveDocs");
        Objects.requireNonNull(pendingDeletedLocalDocIds, "pendingDeletedLocalDocIds");
        Objects.requireNonNull(bounds, "bounds");
        if (count < 0 || count > pendingDeletedLocalDocIds.length) {
            throw new IllegalArgumentException("count is outside the pending delete range.");
        }
        bounds.validateLiveDocsDecodedListRuntimeBytes(count);
        return new ResidentSparsePendingDeleteLiveDocs(
                baseLiveDocs,
                Arrays.copyOf(pendingDeletedLocalDocIds, count));
    }

    @Override
    public int maxDoc() {
        return this.baseLiveDocs.maxDoc();
    }

    @Override
    public int liveCount() {
        return this.liveCount;
    }

    java.util.function.IntPredicate ascendingLiveDocs() {
        return new ResidentAscendingLiveDocs(this.maxDoc(), this.pendingDeletedLocalDocIds,
                ResidentAscendingLiveDocs.open(this.baseLiveDocs));
    }

    @Override
    public boolean isLive(final int localDocId) {
        return this.baseLiveDocs.isLive(localDocId)
                && Arrays.binarySearch(this.pendingDeletedLocalDocIds, localDocId) < 0;
    }

    /**
     * Returns the base snapshot liveDocs view over which this pending-delete overlay is applied.
     *
     * @return base snapshot liveDocs
     */
    public LiveDocsView baseLiveDocs() {
        return this.baseLiveDocs;
    }

    /**
     * Returns the number of transaction-local pending deleted document identifiers.
     *
     * @return pending deleted document count
     */
    public int pendingDeletedLocalDocIdCount() {
        return this.pendingDeletedLocalDocIds.length;
    }

    /**
     * Returns a pending deleted document identifier by sorted list position.
     *
     * @param index zero-based pending-delete list index
     * @return barrel-local document identifier
     * @throws IndexOutOfBoundsException if {@code index} is outside the pending-delete list
     */
    public int pendingDeletedLocalDocIdAt(final int index) {
        return this.pendingDeletedLocalDocIds[index];
    }

    /**
     * Returns a defensive copy of the sorted pending deleted document identifiers.
     *
     * @return sorted pending deleted local document identifiers
     */
    public int[] pendingDeletedLocalDocIdsCopy() {
        return this.pendingDeletedLocalDocIds.clone();
    }

    @Override
    public long offerLiveBatch(
            final long barrelId,
            final int[] localDocIds,
            final int[] frequencies,
            final int batchCount,
            final ResidentLiveDocsHitSink sink) {
        Objects.requireNonNull(localDocIds, "localDocIds");
        Objects.requireNonNull(frequencies, "frequencies");
        Objects.requireNonNull(sink, "sink");
        if (batchCount < 0 || batchCount > localDocIds.length || batchCount > frequencies.length) {
            throw new IllegalArgumentException("batchCount must be within the supplied buffer ranges.");
        }
        long liveHits = 0L;
        int deletedIndex = 0;
        if (batchCount > 0) {
            final int foundIndex = Arrays.binarySearch(this.pendingDeletedLocalDocIds, localDocIds[0]);
            deletedIndex = foundIndex >= 0 ? foundIndex : -foundIndex - 1;
        }
        for (int index = 0; index < batchCount; index++) {
            final int localDocId = localDocIds[index];
            while (deletedIndex < this.pendingDeletedLocalDocIds.length
                    && this.pendingDeletedLocalDocIds[deletedIndex] < localDocId) {
                deletedIndex++;
            }
            if ((deletedIndex >= this.pendingDeletedLocalDocIds.length
                    || this.pendingDeletedLocalDocIds[deletedIndex] != localDocId)
                    && this.baseLiveDocs.isLive(localDocId)) {
                sink.acceptLiveHit(barrelId, localDocId, frequencies[index]);
                liveHits++;
            }
        }
        return liveHits;
    }

    ResidentPersistentLiveDocs toPersistentLiveDocs(final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(bounds, "bounds");
        if (this.baseLiveDocs.liveCount() == this.baseLiveDocs.maxDoc()) {
            return ResidentPersistentLiveDocs.fromDeletedDocIds(
                    this.baseLiveDocs.maxDoc(),
                    this.pendingDeletedLocalDocIds,
                    bounds);
        }
        if (this.baseLiveDocs instanceof ResidentPersistentLiveDocs persistentLiveDocs) {
            return combinePersistentBase(persistentLiveDocs, bounds);
        }
        return ResidentPersistentLiveDocs.fromLiveDocsByScanning(this, bounds, this.maxDoc());
    }

    private ResidentPersistentLiveDocs combinePersistentBase(
            final ResidentPersistentLiveDocs persistentLiveDocs,
            final ResidentPersistentResourceBounds bounds) {
        if (persistentLiveDocs.allLive()) {
            return ResidentPersistentLiveDocs.fromDeletedDocIds(
                    persistentLiveDocs.maxDoc(),
                    this.pendingDeletedLocalDocIds,
                    bounds);
        }
        if (persistentLiveDocs.representation() == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            final int finalDeletedCount = Math.addExact(
                    persistentLiveDocs.deletedDocIdCount(),
                    this.pendingDeletedLocalDocIds.length);
            final ResidentLiveDocsRepresentationPolicy policy = bounds.liveDocsRepresentationPolicy();
            if (policy.pack7DeletedListEnabled() && policy.allowsDecodedDeletedList(finalDeletedCount)) {
                final long bitsetBytes = Math.multiplyExact(
                        (long) ResidentPersistentLiveDocs.wordCount(persistentLiveDocs.maxDoc()),
                        (long) Long.BYTES);
                final int encodedBytes = encodedMergedDeletedDocIdListLength(
                        persistentLiveDocs,
                        this.pendingDeletedLocalDocIds);
                if (encodedBytes <= policy.maxScratchBytes()
                        && policy.prefersPack7(encodedBytes, bitsetBytes)) {
                    ResidentPersistentLiveDocs.validatePersistentFileSize(encodedBytes, bounds);
                    bounds.validateLiveDocsDecodedListRuntimeBytes(finalDeletedCount);
                    final int[] merged = mergeSortedDisjoint(
                            persistentLiveDocs,
                            this.pendingDeletedLocalDocIds,
                            finalDeletedCount);
                    return ResidentPersistentLiveDocs.fromDeletedDocIds(persistentLiveDocs.maxDoc(), merged, bounds);
                }
            }
            return persistentBitsetWithPendingDeletes(persistentLiveDocs, bounds);
        }
        return persistentBitsetWithPendingDeletes(persistentLiveDocs, bounds);
    }

    private ResidentPersistentLiveDocs persistentBitsetWithPendingDeletes(
            final ResidentPersistentLiveDocs persistentLiveDocs,
            final ResidentPersistentResourceBounds bounds) {
        bounds.validateLiveDocsBitsetPublicationBytes(persistentLiveDocs.maxDoc());
        final long[] words = persistentLiveDocs.wordsCopy();
        for (final int pendingDeletedLocalDocId : this.pendingDeletedLocalDocIds) {
            words[ResidentPersistentLiveDocs.wordIndex(pendingDeletedLocalDocId)] &=
                    ~ResidentPersistentLiveDocs.bitMask(pendingDeletedLocalDocId);
        }
        return ResidentPersistentLiveDocs.bitSet(persistentLiveDocs.maxDoc(), words);
    }

    private static int[] mergeSortedDisjoint(
            final ResidentPersistentLiveDocs left,
            final int[] right,
            final int mergedLength) {
        final int[] merged = new int[mergedLength];
        int leftIndex = 0;
        int rightIndex = 0;
        int mergedIndex = 0;
        while (leftIndex < left.deletedDocIdCount() && rightIndex < right.length) {
            final int leftValue = left.deletedDocIdAt(leftIndex);
            final int rightValue = right[rightIndex];
            if (leftValue < rightValue) {
                merged[mergedIndex] = leftValue;
                leftIndex++;
            } else if (rightValue < leftValue) {
                merged[mergedIndex] = rightValue;
                rightIndex++;
            } else {
                throw new IllegalArgumentException("Pending deletes must not duplicate base deleted documents.");
            }
            mergedIndex++;
        }
        while (leftIndex < left.deletedDocIdCount()) {
            merged[mergedIndex] = left.deletedDocIdAt(leftIndex);
            leftIndex++;
            mergedIndex++;
        }
        while (rightIndex < right.length) {
            final int remaining = right.length - rightIndex;
            System.arraycopy(right, rightIndex, merged, mergedIndex, remaining);
            mergedIndex += remaining;
            rightIndex = right.length;
        }
        return merged;
    }

    private static int encodedMergedDeletedDocIdListLength(
            final ResidentPersistentLiveDocs left,
            final int[] right) {
        int leftIndex = 0;
        int rightIndex = 0;
        int previous = -1;
        int length = 0;
        while (leftIndex < left.deletedDocIdCount() && rightIndex < right.length) {
            final int leftValue = left.deletedDocIdAt(leftIndex);
            final int rightValue = right[rightIndex];
            final int nextValue;
            if (leftValue < rightValue) {
                nextValue = leftValue;
                leftIndex++;
            } else if (rightValue < leftValue) {
                nextValue = rightValue;
                rightIndex++;
            } else {
                throw new IllegalArgumentException("Pending deletes must not duplicate base deleted documents.");
            }
            length = addEncodedDeltaLength(length, nextValue, previous);
            previous = nextValue;
        }
        while (leftIndex < left.deletedDocIdCount()) {
            final int nextValue = left.deletedDocIdAt(leftIndex);
            length = addEncodedDeltaLength(length, nextValue, previous);
            previous = nextValue;
            leftIndex++;
        }
        while (rightIndex < right.length) {
            final int nextValue = right[rightIndex];
            length = addEncodedDeltaLength(length, nextValue, previous);
            previous = nextValue;
            rightIndex++;
        }
        return length;
    }

    private static int addEncodedDeltaLength(
            final int currentLength,
            final int localDocId,
            final int previousLocalDocId) {
        final int delta = Math.subtractExact(localDocId, previousLocalDocId);
        return Math.addExact(currentLength, ResidentDeltaPack7CodecV0.encodedLength(delta));
    }

    private static void validatePendingDeletedLocalDocIds(
            final LiveDocsView baseLiveDocs,
            final int[] pendingDeletedLocalDocIds) {
        int previous = -1;
        for (final int localDocId : pendingDeletedLocalDocIds) {
            if (localDocId <= previous) {
                throw new IllegalArgumentException("Pending deleted localDocIds must be strictly increasing.");
            }
            if (!baseLiveDocs.isLive(localDocId)) {
                throw new IllegalArgumentException("Pending delete localDocId must be live in the base snapshot.");
            }
            previous = localDocId;
        }
    }
}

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
 * Immutable live-doc snapshot used during query fan-out and deletion enforcement.
 * <p>
 * Supports compact bitset or all-live fast path with no mutation; all membership checks are read-only.
 * </p>
 */
final class ResidentPersistentLiveDocs
        implements LiveDocsView, ResidentLiveDocsBatchFilter, ResidentLiveDocsMutationMaterialization {

    private static final int ADDRESS_BITS_PER_WORD = 6;
    private static final int BITS_PER_WORD = 1 << ADDRESS_BITS_PER_WORD;

    private final int maxDoc;
    private final int liveCount;
    private final ResidentPersistentLiveDocsRepresentation representation;
    private final int[] deletedDocIds;
    private final long[] words;

    /**
     * Creates an immutable persistent live-doc snapshot for one barrel generation.
     *
     * <p>When {@code allLive} is true, the payload is empty and ownership of live state is implicit;
     * otherwise {@code words} must represent the full live bitset and validate against {@code maxDoc}
     * including cardinality.</p>
     *
     * @param maxDoc local document count for the owning barrel
     * @param liveCount live count snapshot
     * @param representation persistent representation kind
     * @param deletedDocIds sorted deleted local doc ids for Pack7 deleted-list representation
     * @param words owned bitset words (copied internally for isolation)
     */
    private ResidentPersistentLiveDocs(
            final int maxDoc,
            final int liveCount,
            final ResidentPersistentLiveDocsRepresentation representation,
            final int[] deletedDocIds,
            final long[] words) {
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        ResidentPersistentFormat.validateDocumentCount("liveCount", liveCount);
        if (liveCount > maxDoc) {
            throw new IllegalArgumentException("liveCount must not exceed maxDoc.");
        }
        this.maxDoc = maxDoc;
        this.liveCount = liveCount;
        this.representation = Objects.requireNonNull(representation, "representation");
        this.deletedDocIds = Objects.requireNonNull(deletedDocIds, "deletedDocIds").clone();
        this.words = Objects.requireNonNull(words, "words").clone();
        if (this.representation == ResidentPersistentLiveDocsRepresentation.ALL_LIVE) {
            if (this.liveCount != this.maxDoc || this.deletedDocIds.length != 0 || this.words.length != 0) {
                throw new IllegalArgumentException("All-live persistent liveDocs must not carry bitset words.");
            }
        } else if (this.representation == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            validateDeletedDocIds(this.maxDoc, this.deletedCount(), this.deletedDocIds);
            if (this.words.length != 0) {
                throw new IllegalArgumentException("Deleted-list persistent liveDocs must not carry bitset words.");
            }
        } else if (this.representation == ResidentPersistentLiveDocsRepresentation.LIVE_BITSET) {
            if (this.deletedDocIds.length != 0) {
                throw new IllegalArgumentException("Bitset persistent liveDocs must not carry deleted-doc list.");
            }
            validateWords(this.maxDoc, this.liveCount, this.words);
        }
    }

    static ResidentPersistentLiveDocs allLive(final int maxDoc) {
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        return new ResidentPersistentLiveDocs(
                maxDoc,
                maxDoc,
                ResidentPersistentLiveDocsRepresentation.ALL_LIVE,
                new int[0],
                new long[0]);
    }

    static ResidentPersistentLiveDocs deletedDocIdList(final int maxDoc, final int[] deletedDocIds) {
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        final int[] copiedDeletedDocIds = Objects.requireNonNull(deletedDocIds, "deletedDocIds").clone();
        validateDeletedDocIds(maxDoc, copiedDeletedDocIds.length, copiedDeletedDocIds);
        return new ResidentPersistentLiveDocs(
                maxDoc,
                maxDoc - copiedDeletedDocIds.length,
                ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7,
                copiedDeletedDocIds,
                new long[0]);
    }

    static ResidentPersistentLiveDocs bitSet(final int maxDoc, final long[] words) {
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        final long[] copiedWords = Objects.requireNonNull(words, "words").clone();
        if (copiedWords.length != wordCount(maxDoc)) {
            throw new IllegalArgumentException("liveDocs bitset word count does not match maxDoc.");
        }
        final int liveCount = countLiveBits(maxDoc, copiedWords);
        return new ResidentPersistentLiveDocs(
                maxDoc,
                liveCount,
                ResidentPersistentLiveDocsRepresentation.LIVE_BITSET,
                new int[0],
                copiedWords);
    }

    static ResidentPersistentLiveDocs fromLiveDocs(final LiveDocsView view) {
        return fromLiveDocs(view, ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentLiveDocs fromLiveDocs(
            final LiveDocsView view,
            final ResidentPersistentResourceBounds bounds) {
        return fromLiveDocs(view, bounds, view.maxDoc());
    }

    static ResidentPersistentLiveDocs fromLiveDocs(
            final LiveDocsView view,
            final ResidentPersistentResourceBounds bounds,
            final int expectedMaxDoc) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(bounds, "bounds");
        if (view instanceof ResidentSparsePendingDeleteLiveDocs sparsePendingDeleteLiveDocs) {
            if (sparsePendingDeleteLiveDocs.maxDoc() != expectedMaxDoc) {
                throw new IllegalArgumentException("liveDocs maxDoc must match the referenced barrel maxDoc.");
            }
            return sparsePendingDeleteLiveDocs.toPersistentLiveDocs(bounds);
        }
        if (view instanceof ResidentPersistentLiveDocs persistentLiveDocs) {
            return fromPersistentLiveDocs(persistentLiveDocs, bounds, expectedMaxDoc);
        }
        return fromLiveDocsByScanning(view, bounds, expectedMaxDoc);
    }

    static ResidentPersistentLiveDocs fromLiveDocsByScanning(
            final LiveDocsView view,
            final ResidentPersistentResourceBounds bounds,
            final int expectedMaxDoc) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(bounds, "bounds");
        ResidentPersistentFormat.validateDocumentCount("expectedMaxDoc", expectedMaxDoc);
        if (view.maxDoc() != expectedMaxDoc) {
            throw new IllegalArgumentException("liveDocs maxDoc must match the referenced barrel maxDoc.");
        }
        final int maxDoc = view.maxDoc();
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        final int expectedLiveCount = ResidentPersistentFormat.validateDocumentCount("liveCount", view.liveCount());
        if (expectedLiveCount > maxDoc) {
            throw new IllegalArgumentException("liveCount must not exceed maxDoc.");
        }
        if (expectedLiveCount == maxDoc) {
            if (!(view instanceof ResidentPersistentLiveDocs persistentLiveDocs && persistentLiveDocs.allLive())) {
                for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
                    if (!view.isLive(localDocId)) {
                        throw new IllegalArgumentException("liveDocs liveCount does not match observed live bits.");
                    }
                }
            }
            validatePersistentFileSize(0, bounds);
            return allLive(maxDoc);
        }
        final int deletedCount = maxDoc - expectedLiveCount;
        final ResidentLiveDocsRepresentationPolicy policy = bounds.liveDocsRepresentationPolicy();
        if (policy.pack7DeletedListEnabled() && policy.allowsDecodedDeletedList(deletedCount)) {
            final int[] deletedDocIds = new int[deletedCount];
            int deletedIndex = 0;
            int countedLive = 0;
            for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
                if (view.isLive(localDocId)) {
                    countedLive++;
                } else {
                    deletedDocIds[deletedIndex] = localDocId;
                    deletedIndex++;
                }
            }
            if (countedLive != expectedLiveCount || deletedIndex != deletedCount) {
                throw new IllegalArgumentException("liveDocs liveCount does not match observed live bits.");
            }
            final int encodedBytes = encodedDeletedDocIdListLength(deletedDocIds);
            final long bitsetBytes = Math.multiplyExact((long) wordCount(maxDoc), (long) Long.BYTES);
            if (encodedBytes <= policy.maxScratchBytes() && policy.prefersPack7(encodedBytes, bitsetBytes)) {
                validatePersistentFileSize(encodedBytes, bounds);
                bounds.validateLiveDocsDecodedListRuntimeBytes(deletedCount);
                return deletedDocIdList(maxDoc, deletedDocIds);
            }
            bounds.validateLiveDocsBitsetPublicationBytes(maxDoc);
            final long[] fallbackWords = allLiveWords(maxDoc);
            for (final int deletedDocId : deletedDocIds) {
                fallbackWords[wordIndex(deletedDocId)] &= ~bitMask(deletedDocId);
            }
            return bitSet(maxDoc, fallbackWords);
        }
        bounds.validateLiveDocsBitsetPublicationBytes(maxDoc);
        final long[] words = new long[wordCount(maxDoc)];
        int countedLive = 0;
        for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
            if (view.isLive(localDocId)) {
                countedLive++;
                words[wordIndex(localDocId)] |= bitMask(localDocId);
            }
        }
        if (countedLive != expectedLiveCount) {
            throw new IllegalArgumentException("liveDocs liveCount does not match observed live bits.");
        }
        return bitSet(maxDoc, words);
    }

    static ResidentPersistentLiveDocs fromDeletedDocIds(
            final int maxDoc,
            final int[] deletedDocIds,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(deletedDocIds, "deletedDocIds");
        Objects.requireNonNull(bounds, "bounds");
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        validateDeletedDocIds(maxDoc, deletedDocIds.length, deletedDocIds);
        final ResidentLiveDocsRepresentationPolicy policy = bounds.liveDocsRepresentationPolicy();
        final long bitsetBytes = Math.multiplyExact((long) wordCount(maxDoc), (long) Long.BYTES);
        if (policy.pack7DeletedListEnabled() && policy.allowsDecodedDeletedList(deletedDocIds.length)) {
            final int encodedBytes = encodedDeletedDocIdListLength(deletedDocIds);
            if (encodedBytes <= policy.maxScratchBytes() && policy.prefersPack7(encodedBytes, bitsetBytes)) {
                validatePersistentFileSize(encodedBytes, bounds);
                bounds.validateLiveDocsDecodedListRuntimeBytes(deletedDocIds.length);
                return deletedDocIdList(maxDoc, deletedDocIds);
            }
        }
        bounds.validateLiveDocsBitsetPublicationBytes(maxDoc);
        final long[] fallbackWords = allLiveWords(maxDoc);
        for (final int deletedDocId : deletedDocIds) {
            fallbackWords[wordIndex(deletedDocId)] &= ~bitMask(deletedDocId);
        }
        return bitSet(maxDoc, fallbackWords);
    }

    private static ResidentPersistentLiveDocs fromPersistentLiveDocs(
            final ResidentPersistentLiveDocs liveDocs,
            final ResidentPersistentResourceBounds bounds,
            final int expectedMaxDoc) {
        ResidentPersistentFormat.validateDocumentCount("expectedMaxDoc", expectedMaxDoc);
        if (liveDocs.maxDoc() != expectedMaxDoc) {
            throw new IllegalArgumentException("liveDocs maxDoc must match the referenced barrel maxDoc.");
        }
        if (liveDocs.representation == ResidentPersistentLiveDocsRepresentation.ALL_LIVE) {
            validatePersistentFileSize(0, bounds);
            return allLive(liveDocs.maxDoc());
        }
        if (liveDocs.representation == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            return fromDeletedDocIds(liveDocs.maxDoc(), liveDocs.deletedDocIdsCopy(), bounds);
        }
        bounds.validateLiveDocsBitsetPublicationBytes(liveDocs.maxDoc());
        return bitSet(liveDocs.maxDoc(), liveDocs.words);
    }

    @Override
    public int maxDoc() {
        return this.maxDoc;
    }

    @Override
    public int liveCount() {
        return this.liveCount;
    }

    int deletedCount() {
        return this.maxDoc - this.liveCount;
    }

    long persistentFileLength() {
        return persistentFileLength(payloadLength());
    }

    boolean allLive() {
        return this.representation == ResidentPersistentLiveDocsRepresentation.ALL_LIVE;
    }

    ResidentPersistentLiveDocsRepresentation representation() {
        return this.representation;
    }

    @Override
    public boolean requiresMutableBitsetPreflight() {
        return this.representation != ResidentPersistentLiveDocsRepresentation.LIVE_BITSET;
    }

    int payloadLength() {
        if (this.representation == ResidentPersistentLiveDocsRepresentation.ALL_LIVE) {
            return 0;
        }
        if (this.representation == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            return encodedDeletedDocIdListLength(this.deletedDocIds);
        }
        return Math.multiplyExact(this.words.length, Long.BYTES);
    }

    java.util.function.IntPredicate ascendingLiveDocs() {
        if (this.representation == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            return new ResidentAscendingLiveDocs(this.maxDoc, this.deletedDocIds, null);
        }
        return this::isLive;
    }

    @Override
    public boolean isLive(final int localDocId) {
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the live-doc range: " + localDocId);
        }
        if (this.representation == ResidentPersistentLiveDocsRepresentation.ALL_LIVE) {
            return true;
        }
        if (this.representation == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            return Arrays.binarySearch(this.deletedDocIds, localDocId) < 0;
        }
        return (this.words[wordIndex(localDocId)] & bitMask(localDocId)) != 0L;
    }

    long[] wordsCopy() {
        if (this.representation == ResidentPersistentLiveDocsRepresentation.ALL_LIVE) {
            return new long[0];
        }
        if (this.representation == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            final long[] liveWords = allLiveWords(this.maxDoc);
            for (final int deletedDocId : this.deletedDocIds) {
                liveWords[wordIndex(deletedDocId)] &= ~bitMask(deletedDocId);
            }
            return liveWords;
        }
        return this.words.clone();
    }

    int[] deletedDocIdsCopy() {
        return this.deletedDocIds.clone();
    }

    int deletedDocIdCount() {
        return this.deletedDocIds.length;
    }

    int deletedDocIdAt(final int index) {
        return this.deletedDocIds[index];
    }

    @Override
    public long offerLiveBatch(
            final long barrelId,
            final int[] localDocIds,
            final int[] frequencies,
            final int batchCount,
            final ResidentLiveDocsHitSink sink) {
        if (this.representation == ResidentPersistentLiveDocsRepresentation.ALL_LIVE) {
            for (int index = 0; index < batchCount; index++) {
                sink.acceptLiveHit(barrelId, localDocIds[index], frequencies[index]);
            }
            return batchCount;
        }
        if (this.representation == ResidentPersistentLiveDocsRepresentation.DELETED_DOCID_LIST_PACK7) {
            return offerDeletedListBatch(barrelId, localDocIds, frequencies, batchCount, sink);
        }
        return offerBitsetBatch(barrelId, localDocIds, frequencies, batchCount, sink);
    }

    static int wordCount(final int maxDoc) {
        return (int) (((long) maxDoc + BITS_PER_WORD - 1L) >>> ADDRESS_BITS_PER_WORD);
    }

    static long tailMask(final int maxDoc) {
        final int usedBits = maxDoc & (BITS_PER_WORD - 1);
        if (usedBits == 0) {
            return -1L;
        }
        return (1L << usedBits) - 1L;
    }

    private long offerDeletedListBatch(
            final long barrelId,
            final int[] localDocIds,
            final int[] frequencies,
            final int batchCount,
            final ResidentLiveDocsHitSink sink) {
        long liveHits = 0L;
        int deletedIndex = 0;
        if (batchCount > 0) {
            checkLocalDocId(localDocIds[0], this.maxDoc);
            final int foundIndex = Arrays.binarySearch(this.deletedDocIds, localDocIds[0]);
            deletedIndex = foundIndex >= 0 ? foundIndex : -foundIndex - 1;
        }
        for (int index = 0; index < batchCount; index++) {
            final int localDocId = localDocIds[index];
            checkLocalDocId(localDocId, this.maxDoc);
            while (deletedIndex < this.deletedDocIds.length && this.deletedDocIds[deletedIndex] < localDocId) {
                deletedIndex++;
            }
            if (deletedIndex >= this.deletedDocIds.length || this.deletedDocIds[deletedIndex] != localDocId) {
                sink.acceptLiveHit(barrelId, localDocId, frequencies[index]);
                liveHits++;
            }
        }
        return liveHits;
    }

    private long offerBitsetBatch(
            final long barrelId,
            final int[] localDocIds,
            final int[] frequencies,
            final int batchCount,
            final ResidentLiveDocsHitSink sink) {
        long liveHits = 0L;
        for (int index = 0; index < batchCount; index++) {
            final int localDocId = localDocIds[index];
            checkLocalDocId(localDocId, this.maxDoc);
            if ((this.words[wordIndex(localDocId)] & bitMask(localDocId)) != 0L) {
                sink.acceptLiveHit(barrelId, localDocId, frequencies[index]);
                liveHits++;
            }
        }
        return liveHits;
    }

    static void validatePersistentFileSize(
            final long payloadBytes,
            final ResidentPersistentResourceBounds bounds) {
        bounds.validateLiveDocsBytes(persistentFileLength(payloadBytes));
    }

    private static long persistentFileLength(final long payloadBytes) {
        return Math.addExact(
                Math.addExact((long) ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES, payloadBytes),
                (long) ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
    }

    static int wordIndex(final int localDocId) {
        return localDocId >>> ADDRESS_BITS_PER_WORD;
    }

    static long bitMask(final int localDocId) {
        return 1L << (localDocId & (BITS_PER_WORD - 1));
    }

    private static void validateWords(final int maxDoc, final int liveCount, final long[] words) {
        if (words.length != wordCount(maxDoc)) {
            throw new IllegalArgumentException("liveDocs bitset word count does not match maxDoc.");
        }
        if (words.length > 0 && (words[words.length - 1] & ~tailMask(maxDoc)) != 0L) {
            throw new IllegalArgumentException("liveDocs bitset contains non-zero tail bits beyond maxDoc.");
        }
        final int countedLive = countLiveBits(maxDoc, words);
        if (countedLive != liveCount) {
            throw new IllegalArgumentException("liveDocs liveCount does not match bitset cardinality.");
        }
    }

    private static void validateDeletedDocIds(final int maxDoc, final int deletedCount, final int[] deletedDocIds) {
        if (deletedDocIds.length != deletedCount) {
            throw new IllegalArgumentException("Deleted-doc list length must match deletedCount.");
        }
        int previous = -1;
        for (final int deletedDocId : deletedDocIds) {
            if (deletedDocId < 0 || deletedDocId >= maxDoc) {
                throw new IllegalArgumentException("Deleted localDocId is outside the live-doc range.");
            }
            if (deletedDocId <= previous) {
                throw new IllegalArgumentException("Deleted localDocIds must be strictly increasing.");
            }
            previous = deletedDocId;
        }
    }

    private static long[] allLiveWords(final int maxDoc) {
        final long[] words = new long[wordCount(maxDoc)];
        Arrays.fill(words, -1L);
        if (words.length > 0) {
            words[words.length - 1] &= tailMask(maxDoc);
        }
        return words;
    }

    private static void checkLocalDocId(final int localDocId, final int maxDoc) {
        if (localDocId < 0 || localDocId >= maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the live-doc range: " + localDocId);
        }
    }

    static int encodedDeletedDocIdListLength(final int[] deletedDocIds) {
        int previous = -1;
        int length = 0;
        for (final int deletedDocId : deletedDocIds) {
            final int delta = Math.subtractExact(deletedDocId, previous);
            length = Math.addExact(length, ResidentDeltaPack7CodecV0.encodedLength(delta));
            previous = deletedDocId;
        }
        return length;
    }

    private static int countLiveBits(final int maxDoc, final long[] words) {
        int live = 0;
        for (int index = 0; index < words.length; index++) {
            long word = words[index];
            if (index == words.length - 1) {
                word &= tailMask(maxDoc);
            }
            live += Long.bitCount(word);
        }
        return live;
    }
}

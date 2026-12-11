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

import java.util.Arrays;

/**
 * Immutable columnar directory for posting slices and strict payload/page validation.
 *
 * <p>The directory stores each slice field in primitive arrays aligned by slice index and supports
 * rebuild-safe checks that validate payload bounds, logical page occupancy and local doc span
 * invariants.</p>
 */
final class ResidentPostingSliceDirectory {

    private static final int INITIAL_CAPACITY = 16;

    private final int[] termIndexes;
    private final int[] physicalPageIndexes;
    private final int[] payloadOffsets;
    private final int[] pageOffsets;
    private final int[] payloadLengths;
    private final int[] docPayloadLengths;
    private final int[] firstLocalDocIds;
    private final int[] lastLocalDocIds;
    private final int[] postingCounts;
    private final int[] codecKinds;
    private final int[] flags;

    /**
     * Builds an immutable posting slice directory from fully prepared columnar metadata arrays.
     *
     * <p>Callers must preserve index-aligned array lengths and ordering; validation occurs in
     * callers/builders before publication.</p>
     *
     * @param termIndexes term indexes owned by this directory, ordered by slice
     * @param physicalPageIndexes physical page index per slice
     * @param payloadOffsets absolute payload start offsets
     * @param pageOffsets page-local offsets from physical page starts
     * @param payloadLengths payload lengths per slice
     * @param docPayloadLengths doc-id stream lengths per slice
     * @param firstLocalDocIds first local document ids per slice
     * @param lastLocalDocIds last local document ids per slice
     * @param postingCounts posting counts per slice
     * @param codecKinds codec identifiers per slice
     * @param flags slice flags
     */
    private ResidentPostingSliceDirectory(
            final int[] termIndexes,
            final int[] physicalPageIndexes,
            final int[] payloadOffsets,
            final int[] pageOffsets,
            final int[] payloadLengths,
            final int[] docPayloadLengths,
            final int[] firstLocalDocIds,
            final int[] lastLocalDocIds,
            final int[] postingCounts,
            final int[] codecKinds,
            final int[] flags) {
        this.termIndexes = termIndexes;
        this.physicalPageIndexes = physicalPageIndexes;
        this.payloadOffsets = payloadOffsets;
        this.pageOffsets = pageOffsets;
        this.payloadLengths = payloadLengths;
        this.docPayloadLengths = docPayloadLengths;
        this.firstLocalDocIds = firstLocalDocIds;
        this.lastLocalDocIds = lastLocalDocIds;
        this.postingCounts = postingCounts;
        this.codecKinds = codecKinds;
        this.flags = flags;
    }

    int sliceCount() {
        return this.termIndexes.length;
    }

    int termIndex(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.termIndexes[sliceIndex];
    }

    int physicalPageIndex(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.physicalPageIndexes[sliceIndex];
    }

    int payloadOffset(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.payloadOffsets[sliceIndex];
    }

    int pageOffset(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.pageOffsets[sliceIndex];
    }

    int payloadLength(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.payloadLengths[sliceIndex];
    }

    int docPayloadLength(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.docPayloadLengths[sliceIndex];
    }

    int firstLocalDocId(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.firstLocalDocIds[sliceIndex];
    }

    int lastLocalDocId(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.lastLocalDocIds[sliceIndex];
    }

    int postingCount(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.postingCounts[sliceIndex];
    }

    int codecKind(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.codecKinds[sliceIndex];
    }

    int flags(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return this.flags[sliceIndex];
    }

    ResidentFrameDirectoryEntry frameEntry(final int sliceIndex) {
        checkSliceIndex(sliceIndex);
        return new ResidentFrameDirectoryEntry(
                sliceIndex,
                this.codecKinds[sliceIndex],
                this.payloadOffsets[sliceIndex],
                this.payloadLengths[sliceIndex]);
    }

    /**
     * Validates every slice against the current payload and page descriptors.
     *
     * <p>Checks slice ordering, per-page coverage, physical bounds, and validates each encoded slice
     * payload against local doc and posting invariants.</p>
     *
     * @param payload packed payload bytes
     * @param pageStarts logical page start offsets
     * @param pageUsedBytes logical page used byte counts
     * @param pageTargetBytes target logical page size
     * @param maxDoc maximum local document id (exclusive)
     */
    void validateAgainstPayload(
            final byte[] payload,
            final int[] pageStarts,
            final int[] pageUsedBytes,
            final int pageTargetBytes,
            final int maxDoc) {
        if (pageStarts == null) {
            throw new NullPointerException("pageStarts");
        }
        if (pageUsedBytes == null) {
            throw new NullPointerException("pageUsedBytes");
        }
        if (pageStarts.length != pageUsedBytes.length) {
            throw new IllegalArgumentException("Physical page arrays must have identical lengths.");
        }
        if (pageTargetBytes <= 0) {
            throw new IllegalArgumentException("pageTargetBytes must be positive: " + pageTargetBytes);
        }
        validatePhysicalPageDirectory(payload, pageStarts, pageUsedBytes, pageTargetBytes);
        final int[] coveredPageBytes = new int[pageStarts.length];
        final ResidentSliceDocuments documents = new ResidentSliceDocuments();
        int previousPhysicalPageIndex = -1;
        int previousTermIndex = -1;
        for (int index = 0; index < this.termIndexes.length; index++) {
            validateSliceBounds(
                    payload,
                    this.payloadOffsets[index],
                    this.payloadLengths[index],
                    this.docPayloadLengths[index],
                    this.postingCounts[index],
                    this.codecKinds[index]);
            validatePhysicalPageBounds(
                    pageStarts,
                    pageUsedBytes,
                    pageTargetBytes,
                    this.physicalPageIndexes[index],
                    this.payloadOffsets[index],
                    this.pageOffsets[index],
                    this.payloadLengths[index]);
            final int physicalPageIndex = this.physicalPageIndexes[index];
            if (physicalPageIndex < previousPhysicalPageIndex) {
                throw new IllegalArgumentException("Posting slice directory is not ordered by physical page.");
            }
            if (this.pageOffsets[index] != coveredPageBytes[physicalPageIndex]) {
                throw new IllegalArgumentException(
                        "Posting slices must cover each physical page without overlap or gaps.");
            }
            coveredPageBytes[physicalPageIndex] = Math.addExact(
                    coveredPageBytes[physicalPageIndex],
                    this.payloadLengths[index]);
            previousPhysicalPageIndex = physicalPageIndex;
            if (this.termIndexes[index] < previousTermIndex) {
                throw new IllegalArgumentException("Posting slice directory is not ordered by term index.");
            }
            previousTermIndex = this.termIndexes[index];
            validateDocumentLane(index, payload, maxDoc, documents);
        }
        for (int pageIndex = 0; pageIndex < coveredPageBytes.length; pageIndex++) {
            if (coveredPageBytes[pageIndex] != pageUsedBytes[pageIndex]) {
                throw new IllegalArgumentException(
                        "Posting slice directory does not cover each physical page used range exactly.");
            }
        }
    }

    private void validateDocumentLane(final int index, final byte[] payload, final int maxDoc,
            final ResidentSliceDocuments documents) {
        documents.reset(this, index);
        final int offset = this.payloadOffsets[index];
        final int end = offset + this.payloadLengths[index];
        int frequencyOffset = offset + this.docPayloadLengths[index];
        int last = -1;
        for (int ordinal = 0; ordinal < this.postingCounts[index]; ordinal++) {
            final int doc = documents.next(payload);
            if (doc <= last || doc >= maxDoc || ordinal == 0 && doc != this.firstLocalDocIds[index]) {
                throw new IllegalArgumentException("Resident posting is outside its declared document range.");
            }
            last = doc;
            final long frequency = ResidentDeltaPack7CodecV0.readUnsignedInt(payload, frequencyOffset, end);
            if (ResidentDeltaPack7CodecV0.decodedValue(frequency) <= 0) {
                throw new IllegalArgumentException("Resident posting frequency must be positive.");
            }
            frequencyOffset = ResidentDeltaPack7CodecV0.nextOffset(frequency);
        }
        if (frequencyOffset != end || !documents.exhausted() || last != this.lastLocalDocIds[index]) {
            throw new IllegalArgumentException("Resident posting payload does not match the slice directory.");
        }
    }

    /**
     * Validates logical page descriptors for contiguity and bounds against payload length.
     *
     * @param payload packed payload bytes
     * @param pageStarts logical page start offsets
     * @param pageUsedBytes used-byte counts per page
     * @param pageTargetBytes expected logical page target
     */
    static void validatePhysicalPageDirectory(
            final byte[] payload,
            final int[] pageStarts,
            final int[] pageUsedBytes,
            final int pageTargetBytes) {
        if (payload == null) {
            throw new NullPointerException("payload");
        }
        if (pageStarts == null) {
            throw new NullPointerException("pageStarts");
        }
        if (pageUsedBytes == null) {
            throw new NullPointerException("pageUsedBytes");
        }
        if (pageStarts.length != pageUsedBytes.length) {
            throw new IllegalArgumentException("Physical page arrays must have identical lengths.");
        }
        if (pageTargetBytes <= 0) {
            throw new IllegalArgumentException("pageTargetBytes must be positive: " + pageTargetBytes);
        }
        int expectedStart = 0;
        for (int pageIndex = 0; pageIndex < pageStarts.length; pageIndex++) {
            final int pageStart = pageStarts[pageIndex];
            final int pageUsed = pageUsedBytes[pageIndex];
            if (pageStart != expectedStart) {
                throw new IllegalArgumentException("Physical page starts must be contiguous and deterministic.");
            }
            if (pageUsed < 0 || pageUsed > pageTargetBytes) {
                throw new IllegalArgumentException("Physical page used byte count is outside the page target range.");
            }
            final long pageEnd = (long) pageStart + (long) pageUsed;
            if (pageEnd > payload.length) {
                throw new IllegalArgumentException("Physical page used range exceeds the backing payload length.");
            }
            expectedStart = Math.addExact(pageStart, pageUsed);
        }
        if (expectedStart != payload.length) {
            throw new IllegalArgumentException("Physical page directory does not cover the payload exactly.");
        }
    }

    static void validatePhysicalPageBounds(
            final int[] pageStarts,
            final int[] pageUsedBytes,
            final int pageTargetBytes,
            final int physicalPageIndex,
            final int payloadOffset,
            final int pageOffset,
            final int payloadLength) {
        if (pageStarts == null) {
            throw new NullPointerException("pageStarts");
        }
        if (pageUsedBytes == null) {
            throw new NullPointerException("pageUsedBytes");
        }
        if (pageStarts.length != pageUsedBytes.length) {
            throw new IllegalArgumentException("Physical page arrays must have identical lengths.");
        }
        if (pageTargetBytes <= 0) {
            throw new IllegalArgumentException("pageTargetBytes must be positive: " + pageTargetBytes);
        }
        if (physicalPageIndex < 0 || physicalPageIndex >= pageStarts.length) {
            throw new IllegalArgumentException("physicalPageIndex is outside the physical page range: "
                    + physicalPageIndex);
        }
        final int pageStart = pageStarts[physicalPageIndex];
        final int pageUsed = pageUsedBytes[physicalPageIndex];
        if (pageStart < 0) {
            throw new IllegalArgumentException("Physical page start must be non-negative: " + pageStart);
        }
        if (pageUsed < 0 || pageUsed > pageTargetBytes) {
            throw new IllegalArgumentException("Physical page used byte count is outside the page target range.");
        }
        if (pageOffset < 0) {
            throw new IllegalArgumentException("pageOffset must be non-negative: " + pageOffset);
        }
        final long expectedPayloadOffset = (long) pageStart + (long) pageOffset;
        if ((long) payloadOffset != expectedPayloadOffset) {
            throw new IllegalArgumentException("Posting slice page offset does not match its payload offset.");
        }
        final long pageEnd = (long) pageOffset + (long) payloadLength;
        if (pageEnd > pageUsed) {
            throw new IllegalArgumentException("Posting slice range exceeds its physical page used bytes.");
        }
    }

    static void validateSliceBounds(
            final byte[] payload,
            final int payloadOffset,
            final int payloadLength,
            final int docPayloadLength,
            final int postingCount,
            final int codecKind) {
        if (payload == null) {
            throw new NullPointerException("payload");
        }
        if (payloadOffset < 0) {
            throw new IllegalArgumentException("payloadOffset must be non-negative: " + payloadOffset);
        }
        if (payloadLength <= 0) {
            throw new IllegalArgumentException("payloadLength must be positive: " + payloadLength);
        }
        if (!ResidentSliceDocuments.validLength(codecKind, docPayloadLength) || docPayloadLength >= payloadLength) {
            throw new IllegalArgumentException("docPayloadLength is outside the payload range: " + docPayloadLength);
        }
        if (postingCount <= 0) {
            throw new IllegalArgumentException("postingCount must be positive: " + postingCount);
        }
        if (codecKind < ResidentSliceDocuments.DELTA || codecKind > ResidentSliceDocuments.BITMAP) {
            throw new IllegalArgumentException("Unsupported resident posting slice codec kind: " + codecKind);
        }
        final long end = (long) payloadOffset + (long) payloadLength;
        if (end > payload.length) {
            throw new IllegalArgumentException("Posting slice payload range exceeds the backing payload length.");
        }
    }

    private void checkSliceIndex(final int sliceIndex) {
        if (sliceIndex < 0 || sliceIndex >= this.termIndexes.length) {
            throw new IndexOutOfBoundsException("sliceIndex is outside the posting slice range: " + sliceIndex);
        }
    }

    /**
     * Mutable builder used by encoders to accumulate aligned slice metadata before freeze.
     *
     * <p>The builder performs structural growth and overlap-free indexing during encoding and is
     * consumed by construction of an immutable {@link ResidentPostingSliceDirectory}.</p>
     */
    static final class Builder {

        private int[] termIndexes = new int[INITIAL_CAPACITY];
        private int[] physicalPageIndexes = new int[INITIAL_CAPACITY];
        private int[] payloadOffsets = new int[INITIAL_CAPACITY];
        private int[] pageOffsets = new int[INITIAL_CAPACITY];
        private int[] payloadLengths = new int[INITIAL_CAPACITY];
        private int[] docPayloadLengths = new int[INITIAL_CAPACITY];
        private int[] firstLocalDocIds = new int[INITIAL_CAPACITY];
        private int[] lastLocalDocIds = new int[INITIAL_CAPACITY];
        private int[] postingCounts = new int[INITIAL_CAPACITY];
        private int[] codecKinds = new int[INITIAL_CAPACITY];
        private int[] flags = new int[INITIAL_CAPACITY];
        private int count;

        int count() {
            return this.count;
        }

        int add(final ResidentPostingSlice slice) {
            if (slice == null) {
                throw new NullPointerException("slice");
            }
            return add(
                    slice.termIndex(),
                    slice.physicalPageIndex(),
                    slice.payloadOffset(),
                    slice.pageOffset(),
                    slice.payloadLength(),
                    slice.docPayloadLength(),
                    slice.firstLocalDocId(),
                    slice.lastLocalDocId(),
                    slice.postingCount(),
                    slice.codecKind(),
                    slice.flags());
        }

        int add(
                final int termIndex,
                final int physicalPageIndex,
                final int payloadOffset,
                final int pageOffset,
                final int payloadLength,
                final int docPayloadLength,
                final int firstLocalDocId,
                final int lastLocalDocId,
                final int postingCount,
                final int codecKind,
                final int flags) {
            validateSlice(
                    termIndex,
                    physicalPageIndex,
                    payloadOffset,
                    pageOffset,
                    payloadLength,
                    docPayloadLength,
                    firstLocalDocId,
                    lastLocalDocId,
                    postingCount,
                    codecKind);
            ensureCapacity(this.count + 1);
            final int index = this.count;
            this.termIndexes[index] = termIndex;
            this.physicalPageIndexes[index] = physicalPageIndex;
            this.payloadOffsets[index] = payloadOffset;
            this.pageOffsets[index] = pageOffset;
            this.payloadLengths[index] = payloadLength;
            this.docPayloadLengths[index] = docPayloadLength;
            this.firstLocalDocIds[index] = firstLocalDocId;
            this.lastLocalDocIds[index] = lastLocalDocId;
            this.postingCounts[index] = postingCount;
            this.codecKinds[index] = codecKind;
            this.flags[index] = flags;
            this.count++;
            return index;
        }

        ResidentPostingSliceDirectory build() {
            return new ResidentPostingSliceDirectory(
                    Arrays.copyOf(this.termIndexes, this.count),
                    Arrays.copyOf(this.physicalPageIndexes, this.count),
                    Arrays.copyOf(this.payloadOffsets, this.count),
                    Arrays.copyOf(this.pageOffsets, this.count),
                    Arrays.copyOf(this.payloadLengths, this.count),
                    Arrays.copyOf(this.docPayloadLengths, this.count),
                    Arrays.copyOf(this.firstLocalDocIds, this.count),
                    Arrays.copyOf(this.lastLocalDocIds, this.count),
                    Arrays.copyOf(this.postingCounts, this.count),
                    Arrays.copyOf(this.codecKinds, this.count),
                    Arrays.copyOf(this.flags, this.count));
        }

        private void ensureCapacity(final int required) {
            if (required <= this.termIndexes.length) {
                return;
            }
            int capacity = this.termIndexes.length;
            while (capacity < required) {
                capacity += Math.max(capacity >>> 1, 1);
            }
            this.termIndexes = Arrays.copyOf(this.termIndexes, capacity);
            this.physicalPageIndexes = Arrays.copyOf(this.physicalPageIndexes, capacity);
            this.payloadOffsets = Arrays.copyOf(this.payloadOffsets, capacity);
            this.pageOffsets = Arrays.copyOf(this.pageOffsets, capacity);
            this.payloadLengths = Arrays.copyOf(this.payloadLengths, capacity);
            this.docPayloadLengths = Arrays.copyOf(this.docPayloadLengths, capacity);
            this.firstLocalDocIds = Arrays.copyOf(this.firstLocalDocIds, capacity);
            this.lastLocalDocIds = Arrays.copyOf(this.lastLocalDocIds, capacity);
            this.postingCounts = Arrays.copyOf(this.postingCounts, capacity);
            this.codecKinds = Arrays.copyOf(this.codecKinds, capacity);
            this.flags = Arrays.copyOf(this.flags, capacity);
        }

        private static void validateSlice(
                final int termIndex,
                final int physicalPageIndex,
                final int payloadOffset,
                final int pageOffset,
                final int payloadLength,
                final int docPayloadLength,
                final int firstLocalDocId,
                final int lastLocalDocId,
                final int postingCount,
                final int codecKind) {
            if (termIndex < 0) {
                throw new IllegalArgumentException("termIndex must be non-negative: " + termIndex);
            }
            if (physicalPageIndex < 0) {
                throw new IllegalArgumentException("physicalPageIndex must be non-negative: " + physicalPageIndex);
            }
            if (payloadOffset < 0) {
                throw new IllegalArgumentException("payloadOffset must be non-negative: " + payloadOffset);
            }
            if (pageOffset < 0) {
                throw new IllegalArgumentException("pageOffset must be non-negative: " + pageOffset);
            }
            if (payloadLength <= 0) {
                throw new IllegalArgumentException("payloadLength must be positive: " + payloadLength);
            }
            if (!ResidentSliceDocuments.validLength(codecKind, docPayloadLength) || docPayloadLength >= payloadLength) {
                throw new IllegalArgumentException("docPayloadLength is outside the payload range: " + docPayloadLength);
            }
            if (firstLocalDocId < 0) {
                throw new IllegalArgumentException("firstLocalDocId must be non-negative: " + firstLocalDocId);
            }
            if (lastLocalDocId < firstLocalDocId) {
                throw new IllegalArgumentException("lastLocalDocId must be greater than or equal to firstLocalDocId.");
            }
            if (postingCount <= 0) {
                throw new IllegalArgumentException("postingCount must be positive: " + postingCount);
            }
            if (codecKind < ResidentSliceDocuments.DELTA || codecKind > ResidentSliceDocuments.BITMAP) {
                throw new IllegalArgumentException("Unsupported resident posting slice codec kind: " + codecKind);
            }
        }
    }
}

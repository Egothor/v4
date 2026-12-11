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
import java.util.Objects;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;

/**
 * Immutable copy of an encoded resident posting index for internal persistence code.
 *
 * <p>This type is public only so that the sibling non-exported persistence package can
 * serialize and reconstruct encoded posting indexes without broadening module exports or
 * exposing mutable resident arrays. All array-valued accessors return defensive copies.</p>
 */
public final class ResidentEncodedPostingIndexSnapshot {

    private final int pageTargetBytes;
    private final int maxDoc;
    private final int[] fieldIds;
    private final long[] termHashHighs;
    private final long[] termHashLows;
    private final int[] firstSliceIndexes;
    private final int[] termSliceCounts;
    private final int[] termPostingCounts;
    private final int[] physicalPageStarts;
    private final int[] physicalPageUsedBytes;
    private final int[] sliceTermIndexes;
    private final int[] slicePhysicalPageIndexes;
    private final int[] slicePayloadOffsets;
    private final int[] slicePageOffsets;
    private final int[] slicePayloadLengths;
    private final int[] sliceDocPayloadLengths;
    private final int[] sliceFirstLocalDocIds;
    private final int[] sliceLastLocalDocIds;
    private final int[] slicePostingCounts;
    private final int[] sliceCodecKinds;
    private final int[] sliceFlags;
    private final byte[] payload;
    private final ResidentDocumentIdentityIndex identityIndex;
    private final ResidentDocumentMetadataIndex metadataIndex;
    private final ResidentCanonicalTermEvidence canonicalTermEvidence;
    private final ResidentFieldLengthEvidence fieldLengthEvidence;

    /**
     * Creates a defensive immutable snapshot of encoded posting index primitives.
     *
     * @param pageTargetBytes compact logical page target in bytes
     * @param maxDoc maximum local document id space size
     * @param fieldIds sorted term field ids
     * @param termHashHighs sorted term hash high words
     * @param termHashLows sorted term hash low words
     * @param firstSliceIndexes first slice index per term
     * @param termSliceCounts slice count per term
     * @param termPostingCounts posting count per term
     * @param physicalPageStarts compact physical page payload starts
     * @param physicalPageUsedBytes used bytes per compact logical page
     * @param sliceTermIndexes owner term index per slice
     * @param slicePhysicalPageIndexes physical page index per slice
     * @param slicePayloadOffsets payload offset per slice
     * @param slicePageOffsets page-local payload offset per slice
     * @param slicePayloadLengths payload length per slice
     * @param sliceDocPayloadLengths document stream payload length per slice
     * @param sliceFirstLocalDocIds first local document id per slice
     * @param sliceLastLocalDocIds last local document id per slice
     * @param slicePostingCounts posting count per slice
     * @param sliceCodecKinds codec kind per slice
     * @param sliceFlags slice flags
     * @param payload compact posting payload bytes
     */
    public ResidentEncodedPostingIndexSnapshot(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] termSliceCounts,
            final int[] termPostingCounts,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final int[] sliceTermIndexes,
            final int[] slicePhysicalPageIndexes,
            final int[] slicePayloadOffsets,
            final int[] slicePageOffsets,
            final int[] slicePayloadLengths,
            final int[] sliceDocPayloadLengths,
            final int[] sliceFirstLocalDocIds,
            final int[] sliceLastLocalDocIds,
            final int[] slicePostingCounts,
            final int[] sliceCodecKinds,
            final int[] sliceFlags,
            final byte[] payload) {
        this(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                termSliceCounts,
                termPostingCounts,
                physicalPageStarts,
                physicalPageUsedBytes,
                sliceTermIndexes,
                slicePhysicalPageIndexes,
                slicePayloadOffsets,
                slicePageOffsets,
                slicePayloadLengths,
                sliceDocPayloadLengths,
                sliceFirstLocalDocIds,
                sliceLastLocalDocIds,
                slicePostingCounts,
                sliceCodecKinds,
                sliceFlags,
                payload,
                ResidentDocumentIdentityIndex.empty(maxDoc),
                ResidentDocumentMetadataIndex.empty(maxDoc),
                ResidentCanonicalTermEvidence.EMPTY);
    }

    /**
     * Creates a defensive immutable snapshot with document identity metadata.
     *
     * @param pageTargetBytes compact logical page target in bytes
     * @param maxDoc maximum local document id space size
     * @param fieldIds sorted term field ids
     * @param termHashHighs sorted term hash high words
     * @param termHashLows sorted term hash low words
     * @param firstSliceIndexes first slice index per term
     * @param termSliceCounts slice count per term
     * @param termPostingCounts posting count per term
     * @param physicalPageStarts compact physical page payload starts
     * @param physicalPageUsedBytes used bytes per compact logical page
     * @param sliceTermIndexes owner term index per slice
     * @param slicePhysicalPageIndexes physical page index per slice
     * @param slicePayloadOffsets payload offset per slice
     * @param slicePageOffsets page-local payload offset per slice
     * @param slicePayloadLengths payload length per slice
     * @param sliceDocPayloadLengths document stream payload length per slice
     * @param sliceFirstLocalDocIds first local document id per slice
     * @param sliceLastLocalDocIds last local document id per slice
     * @param slicePostingCounts posting count per slice
     * @param sliceCodecKinds codec kind per slice
     * @param sliceFlags slice flags
     * @param payload compact posting payload bytes
     * @param identityIndex authoritative document identity metadata
     */
    public ResidentEncodedPostingIndexSnapshot(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] termSliceCounts,
            final int[] termPostingCounts,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final int[] sliceTermIndexes,
            final int[] slicePhysicalPageIndexes,
            final int[] slicePayloadOffsets,
            final int[] slicePageOffsets,
            final int[] slicePayloadLengths,
            final int[] sliceDocPayloadLengths,
            final int[] sliceFirstLocalDocIds,
            final int[] sliceLastLocalDocIds,
            final int[] slicePostingCounts,
            final int[] sliceCodecKinds,
            final int[] sliceFlags,
            final byte[] payload,
            final ResidentDocumentIdentityIndex identityIndex) {
        this(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                termSliceCounts,
                termPostingCounts,
                physicalPageStarts,
                physicalPageUsedBytes,
                sliceTermIndexes,
                slicePhysicalPageIndexes,
                slicePayloadOffsets,
                slicePageOffsets,
                slicePayloadLengths,
                sliceDocPayloadLengths,
                sliceFirstLocalDocIds,
                sliceLastLocalDocIds,
                slicePostingCounts,
                sliceCodecKinds,
                sliceFlags,
                payload,
                identityIndex,
                ResidentDocumentMetadataIndex.empty(maxDoc),
                ResidentCanonicalTermEvidence.EMPTY);
    }

    /**
     * Creates a defensive immutable snapshot with document identity and result metadata.
     *
     * @param pageTargetBytes compact logical page target in bytes
     * @param maxDoc maximum local document id space size
     * @param fieldIds sorted term field ids
     * @param termHashHighs sorted term hash high words
     * @param termHashLows sorted term hash low words
     * @param firstSliceIndexes first slice index per term
     * @param termSliceCounts slice count per term
     * @param termPostingCounts posting count per term
     * @param physicalPageStarts compact physical page payload starts
     * @param physicalPageUsedBytes used bytes per compact logical page
     * @param sliceTermIndexes owner term index per slice
     * @param slicePhysicalPageIndexes physical page index per slice
     * @param slicePayloadOffsets payload offset per slice
     * @param slicePageOffsets page-local payload offset per slice
     * @param slicePayloadLengths payload length per slice
     * @param sliceDocPayloadLengths document stream payload length per slice
     * @param sliceFirstLocalDocIds first local document id per slice
     * @param sliceLastLocalDocIds last local document id per slice
     * @param slicePostingCounts posting count per slice
     * @param sliceCodecKinds codec kind per slice
     * @param sliceFlags slice flags
     * @param payload compact posting payload bytes
     * @param identityIndex authoritative document identity metadata
     * @param metadataIndex authoritative document result metadata
     */
    public ResidentEncodedPostingIndexSnapshot(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] termSliceCounts,
            final int[] termPostingCounts,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final int[] sliceTermIndexes,
            final int[] slicePhysicalPageIndexes,
            final int[] slicePayloadOffsets,
            final int[] slicePageOffsets,
            final int[] slicePayloadLengths,
            final int[] sliceDocPayloadLengths,
            final int[] sliceFirstLocalDocIds,
            final int[] sliceLastLocalDocIds,
            final int[] slicePostingCounts,
            final int[] sliceCodecKinds,
            final int[] sliceFlags,
            final byte[] payload,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex) {
        this(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                termSliceCounts,
                termPostingCounts,
                physicalPageStarts,
                physicalPageUsedBytes,
                sliceTermIndexes,
                slicePhysicalPageIndexes,
                slicePayloadOffsets,
                slicePageOffsets,
                slicePayloadLengths,
                sliceDocPayloadLengths,
                sliceFirstLocalDocIds,
                sliceLastLocalDocIds,
                slicePostingCounts,
                sliceCodecKinds,
                sliceFlags,
                payload,
                identityIndex,
                metadataIndex,
                ResidentCanonicalTermEvidence.EMPTY);
    }

    /**
     * Creates a defensive immutable snapshot with document identity and canonical term evidence.
     *
     * @param pageTargetBytes compact logical page target in bytes
     * @param maxDoc maximum local document id space size
     * @param fieldIds sorted term field ids
     * @param termHashHighs sorted term hash high words
     * @param termHashLows sorted term hash low words
     * @param firstSliceIndexes first slice index per term
     * @param termSliceCounts slice count per term
     * @param termPostingCounts posting count per term
     * @param physicalPageStarts compact physical page payload starts
     * @param physicalPageUsedBytes used bytes per compact logical page
     * @param sliceTermIndexes owner term index per slice
     * @param slicePhysicalPageIndexes physical page index per slice
     * @param slicePayloadOffsets payload offset per slice
     * @param slicePageOffsets page-local payload offset per slice
     * @param slicePayloadLengths payload length per slice
     * @param sliceDocPayloadLengths document stream payload length per slice
     * @param sliceFirstLocalDocIds first local document id per slice
     * @param sliceLastLocalDocIds last local document id per slice
     * @param slicePostingCounts posting count per slice
     * @param sliceCodecKinds codec kind per slice
     * @param sliceFlags slice flags
     * @param payload compact posting payload bytes
     * @param identityIndex authoritative document identity metadata
     * @param metadataIndex authoritative document result metadata
     * @param canonicalTermEvidence canonical term evidence retained for future lazy lexicon rebuild
     */
    public ResidentEncodedPostingIndexSnapshot(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] termSliceCounts,
            final int[] termPostingCounts,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final int[] sliceTermIndexes,
            final int[] slicePhysicalPageIndexes,
            final int[] slicePayloadOffsets,
            final int[] slicePageOffsets,
            final int[] slicePayloadLengths,
            final int[] sliceDocPayloadLengths,
            final int[] sliceFirstLocalDocIds,
            final int[] sliceLastLocalDocIds,
            final int[] slicePostingCounts,
            final int[] sliceCodecKinds,
            final int[] sliceFlags,
            final byte[] payload,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence) {
        this(
                pageTargetBytes,
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                firstSliceIndexes,
                termSliceCounts,
                termPostingCounts,
                physicalPageStarts,
                physicalPageUsedBytes,
                sliceTermIndexes,
                slicePhysicalPageIndexes,
                slicePayloadOffsets,
                slicePageOffsets,
                slicePayloadLengths,
                sliceDocPayloadLengths,
                sliceFirstLocalDocIds,
                sliceLastLocalDocIds,
                slicePostingCounts,
                sliceCodecKinds,
                sliceFlags,
                payload,
                identityIndex,
                metadataIndex,
                canonicalTermEvidence,
                ResidentFieldLengthEvidence.unavailable(maxDoc));
    }

    /**
     * Creates a defensive immutable snapshot with all resident document evidence.
     *
     * @param pageTargetBytes compact logical page target in bytes
     * @param maxDoc maximum local document id space size
     * @param fieldIds sorted term field ids
     * @param termHashHighs sorted term hash high words
     * @param termHashLows sorted term hash low words
     * @param firstSliceIndexes first slice index per term
     * @param termSliceCounts slice count per term
     * @param termPostingCounts posting count per term
     * @param physicalPageStarts compact physical page payload starts
     * @param physicalPageUsedBytes used bytes per compact logical page
     * @param sliceTermIndexes owner term index per slice
     * @param slicePhysicalPageIndexes physical page index per slice
     * @param slicePayloadOffsets payload offset per slice
     * @param slicePageOffsets page-local payload offset per slice
     * @param slicePayloadLengths payload length per slice
     * @param sliceDocPayloadLengths document stream payload length per slice
     * @param sliceFirstLocalDocIds first local document id per slice
     * @param sliceLastLocalDocIds last local document id per slice
     * @param slicePostingCounts posting count per slice
     * @param sliceCodecKinds codec kind per slice
     * @param sliceFlags slice flags
     * @param payload compact posting payload bytes
     * @param identityIndex authoritative document identity metadata
     * @param metadataIndex authoritative document result metadata
     * @param canonicalTermEvidence canonical term evidence retained for future lazy lexicon rebuild
     * @param fieldLengthEvidence field-length evidence retained for future scoring substrates
     */
    public ResidentEncodedPostingIndexSnapshot(
            final int pageTargetBytes,
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] firstSliceIndexes,
            final int[] termSliceCounts,
            final int[] termPostingCounts,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final int[] sliceTermIndexes,
            final int[] slicePhysicalPageIndexes,
            final int[] slicePayloadOffsets,
            final int[] slicePageOffsets,
            final int[] slicePayloadLengths,
            final int[] sliceDocPayloadLengths,
            final int[] sliceFirstLocalDocIds,
            final int[] sliceLastLocalDocIds,
            final int[] slicePostingCounts,
            final int[] sliceCodecKinds,
            final int[] sliceFlags,
            final byte[] payload,
            final ResidentDocumentIdentityIndex identityIndex,
            final ResidentDocumentMetadataIndex metadataIndex,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentFieldLengthEvidence fieldLengthEvidence) {
        this.pageTargetBytes = pageTargetBytes;
        this.maxDoc = maxDoc;
        this.fieldIds = copy(fieldIds, "fieldIds");
        this.termHashHighs = copy(termHashHighs, "termHashHighs");
        this.termHashLows = copy(termHashLows, "termHashLows");
        this.firstSliceIndexes = copy(firstSliceIndexes, "firstSliceIndexes");
        this.termSliceCounts = copy(termSliceCounts, "termSliceCounts");
        this.termPostingCounts = copy(termPostingCounts, "termPostingCounts");
        this.physicalPageStarts = copy(physicalPageStarts, "physicalPageStarts");
        this.physicalPageUsedBytes = copy(physicalPageUsedBytes, "physicalPageUsedBytes");
        this.sliceTermIndexes = copy(sliceTermIndexes, "sliceTermIndexes");
        this.slicePhysicalPageIndexes = copy(slicePhysicalPageIndexes, "slicePhysicalPageIndexes");
        this.slicePayloadOffsets = copy(slicePayloadOffsets, "slicePayloadOffsets");
        this.slicePageOffsets = copy(slicePageOffsets, "slicePageOffsets");
        this.slicePayloadLengths = copy(slicePayloadLengths, "slicePayloadLengths");
        this.sliceDocPayloadLengths = copy(sliceDocPayloadLengths, "sliceDocPayloadLengths");
        this.sliceFirstLocalDocIds = copy(sliceFirstLocalDocIds, "sliceFirstLocalDocIds");
        this.sliceLastLocalDocIds = copy(sliceLastLocalDocIds, "sliceLastLocalDocIds");
        this.slicePostingCounts = copy(slicePostingCounts, "slicePostingCounts");
        this.sliceCodecKinds = copy(sliceCodecKinds, "sliceCodecKinds");
        this.sliceFlags = copy(sliceFlags, "sliceFlags");
        this.payload = copy(payload, "payload");
        this.identityIndex = Objects.requireNonNull(identityIndex, "identityIndex");
        this.metadataIndex = Objects.requireNonNull(metadataIndex, "metadataIndex");
        this.canonicalTermEvidence = Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
        this.fieldLengthEvidence = Objects.requireNonNull(fieldLengthEvidence, "fieldLengthEvidence");
        if (this.identityIndex.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("identityIndex maxDoc must match snapshot maxDoc.");
        }
        if (this.metadataIndex.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("metadataIndex maxDoc must match snapshot maxDoc.");
        }
        if (this.fieldLengthEvidence.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("fieldLengthEvidence maxDoc must match snapshot maxDoc.");
        }
        validateArrayShapes();
    }

    /**
     * Returns the compact logical page target in bytes.
     *
     * @return page target in bytes
     */
    public int pageTargetBytes() {
        return this.pageTargetBytes;
    }

    /**
     * Returns the local document id space size.
     *
     * @return maximum document count
     */
    public int maxDoc() {
        return this.maxDoc;
    }

    /**
     * Returns the number of sorted term rows.
     *
     * @return term count
     */
    public int termCount() {
        return this.fieldIds.length;
    }

    /**
     * Returns the number of compact logical pages.
     *
     * @return physical page count
     */
    public int physicalPageCount() {
        return this.physicalPageStarts.length;
    }

    /**
     * Returns the number of posting slices.
     *
     * @return slice count
     */
    public int sliceCount() {
        return this.sliceTermIndexes.length;
    }

    /**
     * Returns the compact payload length in bytes.
     *
     * @return payload length
     */
    public int payloadBytes() {
        return this.payload.length;
    }

    /**
     * Returns a defensive copy of sorted term field ids.
     *
     * @return defensive copy of sorted term field ids
     */
    public int[] fieldIdsCopy() {
        return Arrays.copyOf(this.fieldIds, this.fieldIds.length);
    }

    /**
     * Returns a defensive copy of sorted term hash high words.
     *
     * @return defensive copy of sorted term hash high words
     */
    public long[] termHashHighsCopy() {
        return Arrays.copyOf(this.termHashHighs, this.termHashHighs.length);
    }

    /**
     * Returns a defensive copy of sorted term hash low words.
     *
     * @return defensive copy of sorted term hash low words
     */
    public long[] termHashLowsCopy() {
        return Arrays.copyOf(this.termHashLows, this.termHashLows.length);
    }

    /**
     * Returns a defensive copy of first slice indexes.
     *
     * @return defensive copy of first slice indexes
     */
    public int[] firstSliceIndexesCopy() {
        return Arrays.copyOf(this.firstSliceIndexes, this.firstSliceIndexes.length);
    }

    /**
     * Returns a defensive copy of term slice counts.
     *
     * @return defensive copy of term slice counts
     */
    public int[] termSliceCountsCopy() {
        return Arrays.copyOf(this.termSliceCounts, this.termSliceCounts.length);
    }

    /**
     * Returns a defensive copy of term posting counts.
     *
     * @return defensive copy of term posting counts
     */
    public int[] termPostingCountsCopy() {
        return Arrays.copyOf(this.termPostingCounts, this.termPostingCounts.length);
    }

    /**
     * Returns a defensive copy of compact page starts.
     *
     * @return defensive copy of compact page starts
     */
    public int[] physicalPageStartsCopy() {
        return Arrays.copyOf(this.physicalPageStarts, this.physicalPageStarts.length);
    }

    /**
     * Returns a defensive copy of compact page used byte counts.
     *
     * @return defensive copy of compact page used byte counts
     */
    public int[] physicalPageUsedBytesCopy() {
        return Arrays.copyOf(this.physicalPageUsedBytes, this.physicalPageUsedBytes.length);
    }

    /**
     * Returns a defensive copy of slice owner term indexes.
     *
     * @return defensive copy of slice owner term indexes
     */
    public int[] sliceTermIndexesCopy() {
        return Arrays.copyOf(this.sliceTermIndexes, this.sliceTermIndexes.length);
    }

    /**
     * Returns a defensive copy of slice physical page indexes.
     *
     * @return defensive copy of slice physical page indexes
     */
    public int[] slicePhysicalPageIndexesCopy() {
        return Arrays.copyOf(this.slicePhysicalPageIndexes, this.slicePhysicalPageIndexes.length);
    }

    /**
     * Returns a defensive copy of slice payload offsets.
     *
     * @return defensive copy of slice payload offsets
     */
    public int[] slicePayloadOffsetsCopy() {
        return Arrays.copyOf(this.slicePayloadOffsets, this.slicePayloadOffsets.length);
    }

    /**
     * Returns a defensive copy of slice page offsets.
     *
     * @return defensive copy of slice page offsets
     */
    public int[] slicePageOffsetsCopy() {
        return Arrays.copyOf(this.slicePageOffsets, this.slicePageOffsets.length);
    }

    /**
     * Returns a defensive copy of slice payload lengths.
     *
     * @return defensive copy of slice payload lengths
     */
    public int[] slicePayloadLengthsCopy() {
        return Arrays.copyOf(this.slicePayloadLengths, this.slicePayloadLengths.length);
    }

    /**
     * Returns a defensive copy of slice document stream payload lengths.
     *
     * @return defensive copy of slice document stream payload lengths
     */
    public int[] sliceDocPayloadLengthsCopy() {
        return Arrays.copyOf(this.sliceDocPayloadLengths, this.sliceDocPayloadLengths.length);
    }

    /**
     * Returns a defensive copy of first local document ids per slice.
     *
     * @return defensive copy of first local document ids per slice
     */
    public int[] sliceFirstLocalDocIdsCopy() {
        return Arrays.copyOf(this.sliceFirstLocalDocIds, this.sliceFirstLocalDocIds.length);
    }

    /**
     * Returns a defensive copy of last local document ids per slice.
     *
     * @return defensive copy of last local document ids per slice
     */
    public int[] sliceLastLocalDocIdsCopy() {
        return Arrays.copyOf(this.sliceLastLocalDocIds, this.sliceLastLocalDocIds.length);
    }

    /**
     * Returns a defensive copy of posting counts per slice.
     *
     * @return defensive copy of posting counts per slice
     */
    public int[] slicePostingCountsCopy() {
        return Arrays.copyOf(this.slicePostingCounts, this.slicePostingCounts.length);
    }

    /**
     * Returns a defensive copy of codec kinds per slice.
     *
     * @return defensive copy of codec kinds per slice
     */
    public int[] sliceCodecKindsCopy() {
        return Arrays.copyOf(this.sliceCodecKinds, this.sliceCodecKinds.length);
    }

    /**
     * Returns a defensive copy of slice flags.
     *
     * @return defensive copy of slice flags
     */
    public int[] sliceFlagsCopy() {
        return Arrays.copyOf(this.sliceFlags, this.sliceFlags.length);
    }

    /**
     * Returns a defensive copy of compact posting payload bytes.
     *
     * @return defensive copy of compact posting payload bytes
     */
    public byte[] payloadCopy() {
        return Arrays.copyOf(this.payload, this.payload.length);
    }

    /**
     * Returns authoritative barrel-local identity metadata.
     *
     * @return identity metadata
     */
    public ResidentDocumentIdentityIndex identityIndex() {
        return this.identityIndex;
    }

    /**
     * Returns authoritative barrel-local result metadata.
     *
     * @return metadata index
     */
    public ResidentDocumentMetadataIndex metadataIndex() {
        return this.metadataIndex;
    }

    /**
     * Returns canonical term evidence retained by the resident build path for persistence.
     *
     * <p>The returned object is immutable and does not expose mutable internal arrays. Exact query
     * lookup remains independent of this evidence.</p>
     *
     * @return canonical term evidence, or an empty evidence snapshot
     */
    public ResidentCanonicalTermEvidence canonicalTermEvidence() {
        return this.canonicalTermEvidence;
    }

    /**
     * Returns field-length evidence retained by the resident build path for persistence.
     *
     * @return field-length evidence
     */
    public ResidentFieldLengthEvidence fieldLengthEvidence() {
        return this.fieldLengthEvidence;
    }

    private void validateArrayShapes() {
        final int termCount = this.fieldIds.length;
        requireLength("termHashHighs", this.termHashHighs.length, termCount);
        requireLength("termHashLows", this.termHashLows.length, termCount);
        requireLength("firstSliceIndexes", this.firstSliceIndexes.length, termCount);
        requireLength("termSliceCounts", this.termSliceCounts.length, termCount);
        requireLength("termPostingCounts", this.termPostingCounts.length, termCount);
        requireLength("physicalPageUsedBytes", this.physicalPageUsedBytes.length, this.physicalPageStarts.length);
        final int sliceCount = this.sliceTermIndexes.length;
        requireLength("slicePhysicalPageIndexes", this.slicePhysicalPageIndexes.length, sliceCount);
        requireLength("slicePayloadOffsets", this.slicePayloadOffsets.length, sliceCount);
        requireLength("slicePageOffsets", this.slicePageOffsets.length, sliceCount);
        requireLength("slicePayloadLengths", this.slicePayloadLengths.length, sliceCount);
        requireLength("sliceDocPayloadLengths", this.sliceDocPayloadLengths.length, sliceCount);
        requireLength("sliceFirstLocalDocIds", this.sliceFirstLocalDocIds.length, sliceCount);
        requireLength("sliceLastLocalDocIds", this.sliceLastLocalDocIds.length, sliceCount);
        requireLength("slicePostingCounts", this.slicePostingCounts.length, sliceCount);
        requireLength("sliceCodecKinds", this.sliceCodecKinds.length, sliceCount);
        requireLength("sliceFlags", this.sliceFlags.length, sliceCount);
    }

    private static void requireLength(final String name, final int actual, final int expected) {
        if (actual != expected) {
            throw new IllegalArgumentException(name + " length must be " + expected + ": " + actual);
        }
    }

    private static int[] copy(final int[] values, final String name) {
        Objects.requireNonNull(values, name);
        return Arrays.copyOf(values, values.length);
    }

    private static long[] copy(final long[] values, final String name) {
        Objects.requireNonNull(values, name);
        return Arrays.copyOf(values, values.length);
    }

    private static byte[] copy(final byte[] values, final String name) {
        Objects.requireNonNull(values, name);
        return Arrays.copyOf(values, values.length);
    }
}

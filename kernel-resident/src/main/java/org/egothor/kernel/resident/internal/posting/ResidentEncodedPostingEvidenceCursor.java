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

import java.util.Objects;

/**
 * Internal primitive iterator over encoded resident posting evidence.
 *
 * <p>The cursor walks encoded field-term rows in resident sort order and decodes the current
 * posting list into caller-owned primitive buffers. It does not allocate per posting and does not
 * materialize public descriptor records.</p>
 */
final class ResidentEncodedPostingEvidenceCursor {

    private final int[] fieldIds;
    private final long[] termHashHighs;
    private final long[] termHashLows;
    private final int[] postingCounts;
    private final int[] starts;
    private final int[] localDocIds;
    private final int[] frequencies;
    private final ResidentPositionMarkers positionRecordOffsets;
    private final byte[] payload;
    private final ResidentPostingSliceDirectory slices;
    private final int[] firstSliceIndexes;
    private final int[] sliceCounts;
    private int termIndex;
    private int currentTermIndex;
    private int endSliceIndex;
    private int sliceIndex;
    private final ResidentSliceDocuments documents = new ResidentSliceDocuments();
    private int frequencyPosition;
    private int frequencyLimit;
    private int remainingInSlice;
    private boolean positioned;
    private final boolean primitiveEvidence;
    private final ResidentG5SkipExecutionPostingCursor compactCursor;
    private final boolean compactEvidence;
    private int decodedForTerm;

    /**
     * Creates a cursor over encoded posting evidence for merge operations.
     *
     * @param fieldIds per-term field identifiers
     * @param termHashHighs high term-hash words
     * @param termHashLows low term-hash words
     * @param postingCounts per-term posting counts
     * @param starts start offsets per term in concatenated primitive posting evidence
     * @param localDocIds validated strictly increasing local document ids within each term
     * @param frequencies validated positive occurrence counts
     */
    ResidentEncodedPostingEvidenceCursor(
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] postingCounts,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final ResidentPositionMarkers positionRecordOffsets) {
        this.fieldIds = Objects.requireNonNull(fieldIds, "fieldIds");
        this.termHashHighs = Objects.requireNonNull(termHashHighs, "termHashHighs");
        this.termHashLows = Objects.requireNonNull(termHashLows, "termHashLows");
        this.postingCounts = Objects.requireNonNull(postingCounts, "postingCounts");
        this.starts = Objects.requireNonNull(starts, "starts");
        this.localDocIds = Objects.requireNonNull(localDocIds, "localDocIds");
        this.frequencies = Objects.requireNonNull(frequencies, "frequencies");
        this.positionRecordOffsets = Objects.requireNonNull(positionRecordOffsets, "positionRecordOffsets");
        this.payload = null;
        this.slices = null;
        this.firstSliceIndexes = null;
        this.sliceCounts = null;
        this.currentTermIndex = -1;
        this.primitiveEvidence = true;
        this.compactCursor = null;
        this.compactEvidence = false;
    }

    /**
     * Creates a cursor over encoded posting evidence for merge operations.
     *
     * @param fieldIds per-term field identifiers
     * @param termHashHighs high term-hash words
     * @param termHashLows low term-hash words
     * @param postingCounts per-term posting counts
     * @param payload encoded payload bytes for all slices
     * @param slices slice ownership metadata by term
     * @param firstSliceIndexes first slice index per term
     * @param sliceCounts number of slices per term
     */
    ResidentEncodedPostingEvidenceCursor(
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] postingCounts,
            final byte[] payload,
            final ResidentPostingSliceDirectory slices,
            final int[] firstSliceIndexes,
            final int[] sliceCounts) {
        this.fieldIds = Objects.requireNonNull(fieldIds, "fieldIds");
        this.termHashHighs = Objects.requireNonNull(termHashHighs, "termHashHighs");
        this.termHashLows = Objects.requireNonNull(termHashLows, "termHashLows");
        this.postingCounts = Objects.requireNonNull(postingCounts, "postingCounts");
        this.starts = null;
        this.localDocIds = null;
        this.frequencies = null;
        this.positionRecordOffsets = null;
        this.payload = Objects.requireNonNull(payload, "payload");
        this.slices = Objects.requireNonNull(slices, "slices");
        this.firstSliceIndexes = Objects.requireNonNull(firstSliceIndexes, "firstSliceIndexes");
        this.sliceCounts = Objects.requireNonNull(sliceCounts, "sliceCounts");
        this.currentTermIndex = -1;
        this.primitiveEvidence = false;
        this.compactCursor = null;
        this.compactEvidence = false;
    }

    ResidentEncodedPostingEvidenceCursor(
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] postingCounts,
            final int[] firstPageIndexes,
            final int[] pageCounts,
            final ResidentG5SkipExecutionPostingCursor compactCursor) {
        this.fieldIds = Objects.requireNonNull(fieldIds, "fieldIds");
        this.termHashHighs = Objects.requireNonNull(termHashHighs, "termHashHighs");
        this.termHashLows = Objects.requireNonNull(termHashLows, "termHashLows");
        this.postingCounts = Objects.requireNonNull(postingCounts, "postingCounts");
        this.starts = null;
        this.localDocIds = null;
        this.frequencies = null;
        this.positionRecordOffsets = null;
        this.payload = null;
        this.slices = null;
        this.firstSliceIndexes = Objects.requireNonNull(firstPageIndexes, "firstPageIndexes");
        this.sliceCounts = Objects.requireNonNull(pageCounts, "pageCounts");
        this.compactCursor = Objects.requireNonNull(compactCursor, "compactCursor");
        this.currentTermIndex = -1;
        this.primitiveEvidence = false;
        this.compactEvidence = true;
    }

    boolean nextTerm() {
        if (this.termIndex >= this.fieldIds.length) {
            this.positioned = false;
            this.currentTermIndex = -1;
            return false;
        }
        this.currentTermIndex = this.termIndex;
        this.termIndex++;
        if (this.primitiveEvidence) {
            this.sliceIndex = this.starts[this.currentTermIndex];
            this.endSliceIndex = this.starts[this.currentTermIndex + 1];
        } else {
            this.sliceIndex = this.firstSliceIndexes[this.currentTermIndex];
            this.endSliceIndex = this.sliceIndex + this.sliceCounts[this.currentTermIndex];
        }
        if (this.compactEvidence) {
            this.compactCursor.reset(this.currentTermIndex,
                    this.sliceCounts[this.currentTermIndex] == 0 ? 0 : this.sliceIndex,
                    this.sliceCounts[this.currentTermIndex]);
            this.decodedForTerm = 0;
        }
        this.remainingInSlice = 0;
        this.positioned = true;
        return true;
    }

    int termIndex() {
        ensurePositioned();
        return this.currentTermIndex;
    }

    int fieldId() {
        ensurePositioned();
        return this.fieldIds[this.currentTermIndex];
    }

    long termHashHigh() {
        ensurePositioned();
        return this.termHashHighs[this.currentTermIndex];
    }

    long termHashLow() {
        ensurePositioned();
        return this.termHashLows[this.currentTermIndex];
    }

    int postingCount() {
        ensurePositioned();
        return this.postingCounts[this.currentTermIndex];
    }

    int decodeNext(final int[] localDocIdsOut, final int[] frequenciesOut) {
        return decodeNext(localDocIdsOut, frequenciesOut, null);
    }

    int decodeNext(
            final int[] localDocIdsOut,
            final int[] frequenciesOut,
            final int[] positionRecordOffsetsOut) {
        ensurePositioned();
        Objects.requireNonNull(localDocIdsOut, "localDocIdsOut");
        Objects.requireNonNull(frequenciesOut, "frequenciesOut");
        if (localDocIdsOut.length != frequenciesOut.length) {
            throw new IllegalArgumentException("Output buffers must have identical lengths.");
        }
        if (positionRecordOffsetsOut != null && positionRecordOffsetsOut.length != localDocIdsOut.length) {
            throw new IllegalArgumentException("Position-reference output buffer length must match posting buffers.");
        }
        if (this.compactEvidence) {
            return decodeCompact(localDocIdsOut, frequenciesOut, positionRecordOffsetsOut);
        }
        if (this.sliceIndex >= this.endSliceIndex && this.remainingInSlice == 0) {
            return 0;
        }
        if (localDocIdsOut.length == 0) {
            throw new IllegalArgumentException("Output buffers must have positive length while the cursor is not exhausted.");
        }
        if (this.primitiveEvidence) {
            return decodePrimitive(localDocIdsOut, frequenciesOut, positionRecordOffsetsOut);
        }
        int decoded = 0;
        while (decoded < localDocIdsOut.length) {
            if (this.remainingInSlice == 0) {
                if (this.sliceIndex >= this.endSliceIndex) {
                    return decoded;
                }
                openSlice(this.sliceIndex);
                this.sliceIndex++;
            }
            final int localDocId = this.documents.next(this.payload);
            final long decodedFrequency = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.payload,
                    this.frequencyPosition,
                    this.frequencyLimit);
            final int frequency = ResidentDeltaPack7CodecV0.decodedValue(decodedFrequency);
            this.frequencyPosition = ResidentDeltaPack7CodecV0.nextOffset(decodedFrequency);
            if (frequency <= 0) {
                throw new IllegalArgumentException("Decoded frequency must be positive.");
            }
            localDocIdsOut[decoded] = localDocId;
            frequenciesOut[decoded] = frequency;
            if (positionRecordOffsetsOut != null) {
                positionRecordOffsetsOut[decoded] = -1;
            }

            this.remainingInSlice--;
            decoded++;
            if (this.remainingInSlice == 0) {
                validateSliceExhausted();
            }
        }
        return decoded;
    }

    private int decodeCompact(
            final int[] localDocIdsOut,
            final int[] frequenciesOut,
            final int[] positionRecordOffsetsOut) {
        if (this.decodedForTerm >= this.postingCounts[this.currentTermIndex]) {
            return 0;
        }
        if (localDocIdsOut.length == 0) {
            throw new IllegalArgumentException("Output buffers must have positive length while the cursor is not exhausted.");
        }
        int decoded = 0;
        while (decoded < localDocIdsOut.length
                && this.decodedForTerm < this.postingCounts[this.currentTermIndex]) {
            final int localDocId = this.compactCursor.next();
            if (localDocId == ResidentG5SkipExecutionPostingCursor.NO_MORE_DOCS) {
                throw new IllegalStateException("Validated G5 page range ended before the term posting count.");
            }
            localDocIdsOut[decoded] = localDocId;
            frequenciesOut[decoded] = this.compactCursor.frequency();
            if (positionRecordOffsetsOut != null) {
                positionRecordOffsetsOut[decoded] = this.compactCursor.positionMarker();
            }
            decoded++;
            this.decodedForTerm++;
        }
        return decoded;
    }

    private void openSlice(final int index) {
        final int payloadOffset = this.slices.payloadOffset(index);
        final int docPayloadLength = this.slices.docPayloadLength(index);
        final int payloadLength = this.slices.payloadLength(index);
        this.documents.reset(this.slices, index);

        this.frequencyPosition = payloadOffset + docPayloadLength;
        this.frequencyLimit = payloadOffset + payloadLength;
        this.remainingInSlice = this.slices.postingCount(index);


    }

    private void validateSliceExhausted() {
        if (!this.documents.exhausted() || this.frequencyPosition != this.frequencyLimit) {
            throw new IllegalArgumentException("Encoded posting slice was not consumed exactly.");
        }
    }

    private int decodePrimitive(
            final int[] localDocIdsOut,
            final int[] frequenciesOut,
            final int[] positionRecordOffsetsOut) {
        if (this.sliceIndex >= this.endSliceIndex) {
            return 0;
        }
        final int available = this.endSliceIndex - this.sliceIndex;
        final int decoded = Math.min(available, localDocIdsOut.length);
        for (int offset = 0; offset < decoded; offset++) {
            final int sourceIndex = this.sliceIndex + offset;
            localDocIdsOut[offset] = this.localDocIds[sourceIndex];
            frequenciesOut[offset] = this.frequencies[sourceIndex];
        }
        if (positionRecordOffsetsOut != null) {
            this.positionRecordOffsets.copy(this.sliceIndex, positionRecordOffsetsOut, decoded);
        }
        this.sliceIndex += decoded;
        return decoded;
    }

    private void ensurePositioned() {
        if (!this.positioned) {
            throw new IllegalStateException("Posting evidence cursor is not positioned on a term.");
        }
    }
}

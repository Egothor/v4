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
 * Cursor over encoded posting slices in the resident compact payload.
 *
 * <p>The cursor decodes one slice at a time, reading the selected document representation and its frequency lane and
 * enforcing exact consumption for each slice to preserve index consistency.</p>
 */
public final class ResidentEncodedPostingCursor implements ResidentReusablePostingCursor {

    private final byte[] payload;
    private final ResidentPostingSliceDirectory slices;
    private int endSliceIndex;
    private int sliceIndex;
    private final ResidentSliceDocuments documents = new ResidentSliceDocuments();
    private int frequencyPosition;
    private int frequencyLimit;
    private int remainingInSlice;

    /**
     * Creates a cursor over a contiguous range of posting slices.
     *
     * <p>The cursor retains read-only references to the shared payload and slice directory, while
     * maintaining an internal iterator state that is advanced by each decode call.</p>
     *
     * @param payload packed posting payload emitted by the same index layout
     * @param slices posting slice directory supplying byte and count metadata
     * @param firstSliceIndex first slice index in this term key's postings
     * @param sliceCount number of slices owned by this term key
     */
    ResidentEncodedPostingCursor(
            final byte[] payload,
            final ResidentPostingSliceDirectory slices,
            final int firstSliceIndex,
            final int sliceCount) {
        this.payload = Objects.requireNonNull(payload, "payload");
        this.slices = Objects.requireNonNull(slices, "slices");
        reset(firstSliceIndex, sliceCount);
    }

    ResidentEncodedPostingCursor(
            final byte[] payload,
            final ResidentPostingSliceDirectory slices) {
        this.payload = Objects.requireNonNull(payload, "payload");
        this.slices = Objects.requireNonNull(slices, "slices");
        resetExhausted();
    }

    void reset(final int firstSliceIndex, final int sliceCount) {
        if (firstSliceIndex < 0) {
            throw new IllegalArgumentException("firstSliceIndex must be non-negative: " + firstSliceIndex);
        }
        if (sliceCount <= 0) {
            throw new IllegalArgumentException("sliceCount must be positive: " + sliceCount);
        }
        this.sliceIndex = firstSliceIndex;
        this.endSliceIndex = Math.addExact(firstSliceIndex, sliceCount);


        this.frequencyPosition = 0;
        this.frequencyLimit = 0;
        this.remainingInSlice = 0;


    }

    void resetExhausted() {
        this.sliceIndex = 0;
        this.endSliceIndex = 0;


        this.frequencyPosition = 0;
        this.frequencyLimit = 0;
        this.remainingInSlice = 0;


    }

    @Override
    public int decodeNext(final int[] localDocIdsOut, final int[] frequenciesOut) {
        Objects.requireNonNull(localDocIdsOut, "localDocIdsOut");
        Objects.requireNonNull(frequenciesOut, "frequenciesOut");
        if (localDocIdsOut.length != frequenciesOut.length) {
            throw new IllegalArgumentException("Output buffers must have identical lengths.");
        }
        if (this.sliceIndex >= this.endSliceIndex && this.remainingInSlice == 0) {
            return 0;
        }
        if (localDocIdsOut.length == 0) {
            throw new IllegalArgumentException("Output buffers must have positive length while the cursor is not exhausted.");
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

            this.remainingInSlice--;
            decoded++;
            if (this.remainingInSlice == 0) {
                validateSliceExhausted();
            }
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
}

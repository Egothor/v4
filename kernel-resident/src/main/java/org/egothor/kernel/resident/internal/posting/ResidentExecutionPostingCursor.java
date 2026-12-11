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
import org.egothor.kernel.query.execution.ExecutionPostingCursor;

/**
 * Resident implementation of the provisional Gamma G7 primitive execution cursor.
 *
 * <p>The cursor is stateful and single-consumer. Array-backed posting evidence uses a primitive
 * lower-bound search for {@link #advanceTo(int)}. Compact encoded evidence skips unopened posting
 * slices by local document span and decodes within the selected slice.</p>
 */
public final class ResidentExecutionPostingCursor implements ExecutionPostingCursor {

    private static final int[] EMPTY_INTS = new int[0];

    private final int[] localDocIds;
    private final int[] frequencies;
    private final byte[] payload;
    private final ResidentPostingSliceDirectory slices;
    private final boolean encoded;
    private int arrayIndex;
    private int arrayEndExclusive;
    private int endSliceIndex;
    private int sliceIndex;
    private final ResidentSliceDocuments documents = new ResidentSliceDocuments();
    private int frequencyPosition;
    private int frequencyLimit;
    private int pendingFrequencies;
    private int remainingInSlice;
    private int currentLocalDocId;
    private int currentFrequency;
    private boolean exhausted;

    private ResidentExecutionPostingCursor(
            final int[] localDocIds,
            final int[] frequencies,
            final int startInclusive,
            final int postingCount) {
        this.localDocIds = Objects.requireNonNull(localDocIds, "localDocIds");
        this.frequencies = Objects.requireNonNull(frequencies, "frequencies");
        if (this.localDocIds.length != this.frequencies.length) {
            throw new IllegalArgumentException("Posting evidence arrays must have identical lengths.");
        }
        if (startInclusive < 0 || postingCount < 0 || startInclusive > this.localDocIds.length - postingCount) {
            throw new IllegalArgumentException("Posting evidence cursor range is outside the validated arrays.");
        }
        this.payload = null;
        this.slices = null;
        this.encoded = false;
        this.arrayIndex = startInclusive;
        this.arrayEndExclusive = Math.addExact(startInclusive, postingCount);
        this.currentLocalDocId = NO_MORE_DOCS;
        this.currentFrequency = 0;
        this.exhausted = postingCount == 0;
    }

    private ResidentExecutionPostingCursor(
            final byte[] payload,
            final ResidentPostingSliceDirectory slices,
            final int firstSliceIndex,
            final int sliceCount) {
        this.localDocIds = EMPTY_INTS;
        this.frequencies = EMPTY_INTS;
        this.payload = Objects.requireNonNull(payload, "payload");
        this.slices = Objects.requireNonNull(slices, "slices");
        if (firstSliceIndex < 0 || sliceCount < 0 || firstSliceIndex > slices.sliceCount() - sliceCount) {
            throw new IllegalArgumentException("Posting slice range is outside the validated slice directory.");
        }
        this.encoded = true;
        this.sliceIndex = firstSliceIndex;
        this.endSliceIndex = Math.addExact(firstSliceIndex, sliceCount);
        this.currentLocalDocId = NO_MORE_DOCS;
        this.currentFrequency = 0;

        this.exhausted = sliceCount == 0;
    }

    /**
     * Creates an exhausted resident execution cursor.
     *
     * @return exhausted cursor
     */
    public static ResidentExecutionPostingCursor empty() {
        return new ResidentExecutionPostingCursor(EMPTY_INTS, EMPTY_INTS, 0, 0);
    }

    /**
     * Creates a cursor over primitive sorted posting evidence arrays.
     *
     * @param localDocIds sorted local document ids
     * @param frequencies positive occurrence frequencies aligned with {@code localDocIds}
     * @param startInclusive first posting index for the selected term
     * @param postingCount posting count for the selected term
     * @return resident execution cursor
     */
    public static ResidentExecutionPostingCursor overArrays(
            final int[] localDocIds,
            final int[] frequencies,
            final int startInclusive,
            final int postingCount) {
        return new ResidentExecutionPostingCursor(localDocIds, frequencies, startInclusive, postingCount);
    }

    /**
     * Creates a cursor over compact encoded posting slices.
     *
     * @param payload packed posting payload
     * @param slices validated posting slice directory
     * @param firstSliceIndex first slice index for the selected term
     * @param sliceCount slice count for the selected term
     * @return resident execution cursor
     */
    public static ResidentExecutionPostingCursor overEncodedSlices(
            final byte[] payload,
            final ResidentPostingSliceDirectory slices,
            final int firstSliceIndex,
            final int sliceCount) {
        return new ResidentExecutionPostingCursor(payload, slices, firstSliceIndex, sliceCount);
    }

    @Override
    public int next() {
        if (this.exhausted) {
            return NO_MORE_DOCS;
        }
        if (this.encoded) {
            return nextEncoded();
        }
        return nextArray();
    }

    @Override
    public int advanceTo(final int targetLocalDocId) {
        if (targetLocalDocId < 0) {
            throw new IllegalArgumentException("targetLocalDocId must be non-negative: " + targetLocalDocId);
        }
        if (this.exhausted) {
            return NO_MORE_DOCS;
        }
        if (this.currentLocalDocId >= targetLocalDocId) {
            return this.currentLocalDocId;
        }
        if (this.encoded) {
            return advanceEncoded(targetLocalDocId);
        }
        return advanceArray(targetLocalDocId);
    }

    @Override
    public int localDocId() {
        return this.currentLocalDocId;
    }

    @Override
    public int frequency() {
        while (this.pendingFrequencies > 0) {
            final long packed = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.payload, this.frequencyPosition, this.frequencyLimit);
            this.currentFrequency = ResidentDeltaPack7CodecV0.decodedValue(packed);
            this.frequencyPosition = ResidentDeltaPack7CodecV0.nextOffset(packed);
            if (this.currentFrequency <= 0) {
                throw new IllegalStateException("Decoded frequency must be positive.");
            }
            this.pendingFrequencies--;
            if (this.pendingFrequencies == 0 && this.remainingInSlice == 0 && this.frequencyPosition != this.frequencyLimit) {
                throw new IllegalStateException("Encoded posting frequency lane was not consumed exactly.");
            }
        }
        return this.currentFrequency;
    }

    @Override
    public boolean exhausted() {
        return this.exhausted;
    }

    private int nextArray() {
        if (this.arrayIndex >= this.arrayEndExclusive) {
            markExhausted();
            return NO_MORE_DOCS;
        }
        this.currentLocalDocId = this.localDocIds[this.arrayIndex];
        this.currentFrequency = this.frequencies[this.arrayIndex];
        this.arrayIndex++;
        return this.currentLocalDocId;
    }

    private int advanceArray(final int targetLocalDocId) {
        if (this.arrayIndex == this.arrayEndExclusive || this.localDocIds[this.arrayIndex] >= targetLocalDocId) {
            return nextArray();
        }
        final int start = this.arrayIndex;
        int low = start + 1;
        long distance = 1L;
        while (start + distance < this.arrayEndExclusive
                && this.localDocIds[start + (int) distance] < targetLocalDocId) {
            low = start + (int) distance + 1;
            distance <<= 1;
        }
        int high = (int) Math.min(start + distance, (long) this.arrayEndExclusive);
        while (low < high) {
            final int middle = low + ((high - low) >>> 1);
            if (this.localDocIds[middle] < targetLocalDocId) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        if (low >= this.arrayEndExclusive) {
            markExhausted();
            return NO_MORE_DOCS;
        }
        this.currentLocalDocId = this.localDocIds[low];
        this.currentFrequency = this.frequencies[low];
        this.arrayIndex = low + 1;
        return this.currentLocalDocId;
    }

    private int nextEncoded() {
        if (this.remainingInSlice == 0) {
            if (this.sliceIndex >= this.endSliceIndex) {
                markExhausted();
                return NO_MORE_DOCS;
            }
            openSlice(this.sliceIndex);
            this.sliceIndex++;
        }
        final int localDocId = this.documents.next(this.payload);
        this.currentLocalDocId = localDocId;
        this.pendingFrequencies++;
        this.remainingInSlice--;
        if (this.remainingInSlice == 0 && !this.documents.exhausted()) {
            throw new IllegalStateException("Encoded posting document lane was not consumed exactly.");
        }
        return localDocId;
    }

    private int advanceEncoded(final int targetLocalDocId) {
        if (this.remainingInSlice > 0 && this.slices.lastLocalDocId(this.sliceIndex - 1) < targetLocalDocId) {
            this.remainingInSlice = 0;
        }
        if (this.remainingInSlice == 0 && this.sliceIndex < this.endSliceIndex
                && this.slices.lastLocalDocId(this.sliceIndex) < targetLocalDocId) {
            this.sliceIndex++;
            if (this.sliceIndex < this.endSliceIndex
                    && this.slices.lastLocalDocId(this.sliceIndex) < targetLocalDocId) {
                this.sliceIndex = findDistantSlice(targetLocalDocId);
            }
        }
        if (this.remainingInSlice == 0) {
            if (this.sliceIndex == this.endSliceIndex) {
                markExhausted();
                return NO_MORE_DOCS;
            }
            openSlice(this.sliceIndex);
            this.sliceIndex++;
        }
        final int skipped = this.documents.skipBefore(this.payload, targetLocalDocId);
        this.remainingInSlice -= skipped;
        this.pendingFrequencies += skipped;
        while (!this.exhausted) {
            final int localDocId = nextEncoded();
            if (localDocId == NO_MORE_DOCS || localDocId >= targetLocalDocId) {
                return localDocId;
            }
        }
        return NO_MORE_DOCS;
    }

    private int findDistantSlice(final int targetLocalDocId) {
        final int origin = this.sliceIndex;
        final int remaining = this.endSliceIndex - origin;
        int distance = 1;
        int low = origin + 1;
        while (distance < remaining && this.slices.lastLocalDocId(origin + distance) < targetLocalDocId) {
            low = origin + distance + 1;
            distance = (int) Math.min(remaining, 2L * distance);
        }
        int high = origin + distance;
        while (low < high) {
            final int middle = low + ((high - low) >>> 1);
            if (this.slices.lastLocalDocId(middle) < targetLocalDocId) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private void openSlice(final int index) {
        final int payloadOffset = this.slices.payloadOffset(index);
        final int docPayloadLength = this.slices.docPayloadLength(index);
        final int payloadLength = this.slices.payloadLength(index);
        this.documents.reset(this.slices, index);

        this.frequencyPosition = payloadOffset + docPayloadLength;
        this.frequencyLimit = payloadOffset + payloadLength;
        this.remainingInSlice = this.slices.postingCount(index);
        this.pendingFrequencies = 0;
    }

    private void markExhausted() {
        this.currentLocalDocId = NO_MORE_DOCS;
        this.currentFrequency = 0;
        this.pendingFrequencies = 0;
        this.exhausted = true;
    }
}

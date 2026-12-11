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
 * Append-only builder for packing posting payload bytes into fixed target-size logical pages.
 *
 * <p>This arena grows payload and page-index arrays as needed and never mutates already-written bytes,
 * so emitted offsets remain stable for a publish/build boundary.</p>
 */
final class ResidentPayloadArena {

    private static final int MINIMUM_PAGE_TARGET_BYTES = 16;
    private static final int INITIAL_PAYLOAD_BYTES = 256;
    private static final int INITIAL_PAGE_CAPACITY = 8;

    private final int pageTargetBytes;
    private byte[] payload;
    private int payloadLength;
    private int[] pageStarts;
    private int[] pageUsedBytes;
    private int pageCount;

    /**
     * Creates a new mutable arena with deterministic page sizing for encoded payload emission.
     *
     * <p>The arena owns and grows its internal arrays; callers must not retain references to the
     * mutable state after publication. Returned payload copies are isolated from future arena growth.</p>
     *
     * @param pageTargetBytes logical page target in bytes; must be at least the minimum threshold
     */
    ResidentPayloadArena(final int pageTargetBytes) {
        if (pageTargetBytes < MINIMUM_PAGE_TARGET_BYTES) {
            throw new IllegalArgumentException("pageTargetBytes must be at least "
                    + MINIMUM_PAGE_TARGET_BYTES + ": " + pageTargetBytes);
        }
        this.pageTargetBytes = pageTargetBytes;
        this.payload = new byte[INITIAL_PAYLOAD_BYTES];
        this.pageStarts = new int[INITIAL_PAGE_CAPACITY];
        this.pageUsedBytes = new int[INITIAL_PAGE_CAPACITY];
    }

    /**
     * Allocates a contiguous payload slice and returns its absolute start offset.
     *
     * <p>Starts or reuses a logical page as needed, then reserves a range that remains write-stable
     * until this arena instance is discarded.</p>
     *
     * @param sliceLength positive byte length
     * @return start offset in the arena payload
     */
    int reserveSlicePayload(final int sliceLength) {
        if (sliceLength <= 0) {
            throw new IllegalArgumentException("sliceLength must be positive: " + sliceLength);
        }
        if (sliceLength > this.pageTargetBytes) {
            throw new IllegalArgumentException("sliceLength exceeds the resident logical page target: " + sliceLength);
        }
        ensureWritablePage(sliceLength);
        final int pageIndex = this.pageCount - 1;
        ensurePayloadCapacity(this.payloadLength + sliceLength);
        final int payloadOffset = this.payloadLength;
        this.payloadLength += sliceLength;
        this.pageUsedBytes[pageIndex] += sliceLength;
        return payloadOffset;
    }

    void setDocumentBit(final int payloadOffset, final int relativeId) {
        this.payload[payloadOffset + (relativeId >>> 3)] |= (byte) (1 << (relativeId & 7));
    }

    /**
     * Encodes an unsigned integer at the provided offset using the Pack7 codec.
     *
     * @param value non-negative integer value
     * @param offset write offset
     * @param limitExclusive exclusive payload bound
     * @return first position after the encoded bytes
     */
    int writeUnsignedInt(
            final int value,
            final int offset,
            final int limitExclusive) {
        return ResidentDeltaPack7CodecV0.writeUnsignedInt(value, this.payload, offset, limitExclusive);
    }

    /**
     * Returns a defensive copy of all bytes written into the payload arena so far.
     *
     * @return copied payload bytes
     */
    byte[] payloadCopy() {
        return Arrays.copyOf(this.payload, this.payloadLength);
    }

    int pageCount() {
        return this.pageCount;
    }

    int remainingBytesForNextSlice() {
        if (this.pageCount == 0) {
            return this.pageTargetBytes;
        }
        final int usedBytes = this.pageUsedBytes[this.pageCount - 1];
        if (usedBytes == this.pageTargetBytes) {
            return this.pageTargetBytes;
        }
        return this.pageTargetBytes - usedBytes;
    }

    void startPageForNextSlice() {
        if (this.pageCount == 0 || this.pageUsedBytes[this.pageCount - 1] > 0) {
            startPage();
        }
    }

    int pageStart(final int pageIndex) {
        checkPageIndex(pageIndex);
        return this.pageStarts[pageIndex];
    }

    int pageUsedBytes(final int pageIndex) {
        checkPageIndex(pageIndex);
        return this.pageUsedBytes[pageIndex];
    }

    int[] pageStartsCopy() {
        return Arrays.copyOf(this.pageStarts, this.pageCount);
    }

    int[] pageUsedBytesCopy() {
        return Arrays.copyOf(this.pageUsedBytes, this.pageCount);
    }

    private void ensureWritablePage(final int sliceLength) {
        if (this.pageCount == 0) {
            startPage();
            return;
        }
        final int currentPage = this.pageCount - 1;
        final int usedBytes = this.pageUsedBytes[currentPage];
        if (usedBytes > 0 && (long) usedBytes + (long) sliceLength > this.pageTargetBytes) {
            startPage();
        }
    }

    private void startPage() {
        ensurePageCapacity(this.pageCount + 1);
        this.pageStarts[this.pageCount] = this.payloadLength;
        this.pageUsedBytes[this.pageCount] = 0;
        this.pageCount++;
    }

    private void ensurePayloadCapacity(final int required) {
        if (required <= this.payload.length) {
            return;
        }
        int capacity = this.payload.length;
        while (capacity < required) {
            capacity = grow(capacity);
        }
        this.payload = Arrays.copyOf(this.payload, capacity);
    }

    private void ensurePageCapacity(final int required) {
        if (required <= this.pageStarts.length) {
            return;
        }
        int capacity = this.pageStarts.length;
        while (capacity < required) {
            capacity = grow(capacity);
        }
        this.pageStarts = Arrays.copyOf(this.pageStarts, capacity);
        this.pageUsedBytes = Arrays.copyOf(this.pageUsedBytes, capacity);
    }

    private void checkPageIndex(final int pageIndex) {
        if (pageIndex < 0 || pageIndex >= this.pageCount) {
            throw new IndexOutOfBoundsException("pageIndex is outside the arena page range: " + pageIndex);
        }
    }

    private static int grow(final int current) {
        final int half = current >>> 1;
        final int next = current + Math.max(half, 1);
        if (next <= current) {
            throw new IllegalStateException("Resident payload arena capacity overflow.");
        }
        return next;
    }
}

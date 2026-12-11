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

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import org.egothor.kernel.api.posting.PostingCodecKind;

/** Cursor-local decoder for the document lane of a resident posting slice. */
final class ResidentSliceDocuments {
    static final int DELTA = ResidentDeltaPack7CodecV0.CODEC_KIND;
    static final int RANGE = 2;
    static final int BITMAP = 3;

    private static final VarHandle WORD = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    private int kind;
    private int start;
    private int limit;
    private int offset;
    private int first;
    private int previous;
    private int bits;

    static int laneBytes(final int first, final int last, final int count, final int deltaBytes) {
        final long span = (long) last - first + 1;
        return span == count ? 0 : (int) Math.min(deltaBytes, (span + 7) >>> 3);
    }

    static PostingCodecKind family(final int kind) {
        return switch (kind) {
            case RANGE -> PostingCodecKind.RUN_LENGTH;
            case BITMAP -> PostingCodecKind.BITSET_WITH_FREQ_STREAM;
            case DELTA -> PostingCodecKind.SPARSE_DELTA_PACKED;
            default -> throw new IllegalArgumentException("Unknown resident document codec: " + kind);
        };
    }

    static boolean validLength(final int kind, final int length) {
        return kind == RANGE ? length == 0 : length > 0;
    }

    void reset(final ResidentPostingSliceDirectory slices, final int index) {
        this.kind = slices.codecKind(index);
        this.start = slices.payloadOffset(index);
        this.offset = this.start;
        this.limit = this.start + slices.docPayloadLength(index);
        this.first = slices.firstLocalDocId(index);
        this.previous = -1;
        this.bits = 0;
    }

    /** Positions the dense lane immediately before the first remaining ID at or above target. */
    int skipBefore(final byte[] payload, final int target) {
        if (target <= this.first || this.kind == DELTA) {
            return 0;
        }
        if (this.kind == RANGE) {
            final int skipped = target - (this.previous < 0 ? this.first : this.previous + 1);
            this.previous = target - 1;
            return skipped;
        }
        final int distance = target - this.first;
        final int targetByte = this.start + (distance >>> 3);
        int skipped = 0;
        if (this.offset <= targetByte) {
            skipped = Integer.bitCount(this.bits);
            while (targetByte - this.offset >= Long.BYTES) {
                skipped += Long.bitCount((long) WORD.get(payload, this.offset));
                this.offset += Long.BYTES;
            }
            while (this.offset < targetByte) {
                skipped += Integer.bitCount(Byte.toUnsignedInt(payload[this.offset]));
                this.offset++;
            }
            this.bits = Byte.toUnsignedInt(payload[this.offset]);
            this.offset++;
        }
        final int retained = this.bits & (-1 << (distance & 7));
        skipped += Integer.bitCount(this.bits ^ retained);
        this.bits = retained;
        return skipped;
    }

    int next(final byte[] payload) {
        if (this.kind == RANGE) {
            this.previous = this.previous < 0 ? this.first : Math.incrementExact(this.previous);
        } else if (this.kind == BITMAP) {
            while (this.bits == 0 && this.offset < this.limit) {
                this.bits = Byte.toUnsignedInt(payload[this.offset]);
                this.offset++;
            }
            if (this.bits == 0) {
                throw new IllegalArgumentException("Resident bitmap contains too few postings.");
            }
            final long base = this.first + 8L * (this.offset - 1 - this.start);
            this.previous = Math.toIntExact(base + Integer.numberOfTrailingZeros(this.bits));
            this.bits &= this.bits - 1;
        } else {
            final long packed = ResidentDeltaPack7CodecV0.readUnsignedInt(payload, this.offset, this.limit);
            final int value = ResidentDeltaPack7CodecV0.decodedValue(packed);
            this.offset = ResidentDeltaPack7CodecV0.nextOffset(packed);
            if (this.previous >= 0 && value == 0) {
                throw new IllegalArgumentException("Resident posting delta must be positive.");
            }
            this.previous = this.previous < 0 ? value : Math.addExact(this.previous, value);
        }
        return this.previous;
    }

    boolean exhausted() {
        return this.offset == this.limit && this.bits == 0;
    }
}

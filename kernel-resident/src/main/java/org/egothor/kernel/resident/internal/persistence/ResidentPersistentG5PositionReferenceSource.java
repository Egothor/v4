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
import org.egothor.kernel.resident.internal.posting.ResidentPositionalRecordSource;

/**
 * Writer-side primitive view of {@code .gdbpos} record starts for G5 primary posting pages.
 *
 * <p>The source intentionally carries only positional record offsets and position counts in the
 * sequential order emitted by the positions artifact writer. It does not contain field ids, term
 * hashes, local document ids, lookup directories, or routing metadata.</p>
 */
final class ResidentPersistentG5PositionReferenceSource {

    static final ResidentPersistentG5PositionReferenceSource EMPTY =
            new ResidentPersistentG5PositionReferenceSource(new int[0], new int[0], new int[0], null);

    private final int[] recordOffsets;
    private final int[] positionCounts;
    private final int[] positionEncodedBytes;
    private final ResidentPositionalRecordSource positions;

    private ResidentPersistentG5PositionReferenceSource(
            final int[] recordOffsets,
            final int[] positionCounts,
            final int[] positionEncodedBytes,
            final ResidentPositionalRecordSource positions) {
        this.recordOffsets = recordOffsets;
        this.positionCounts = positionCounts;
        this.positionEncodedBytes = positionEncodedBytes;
        this.positions = positions;
    }

    static ResidentPersistentG5PositionReferenceSource fromRecordStarts(
            final int[] recordOffsets,
            final int[] positionCounts) {
        Objects.requireNonNull(recordOffsets, "recordOffsets");
        Objects.requireNonNull(positionCounts, "positionCounts");
        if (recordOffsets.length != positionCounts.length) {
            throw new IllegalArgumentException("Position reference offset and count arrays must have matching lengths.");
        }
        final int[] encodedBytes = new int[positionCounts.length];
        int previousOffset = -1;
        for (int index = 0; index < recordOffsets.length; index++) {
            final int offset = recordOffsets[index];
            final int positionCount = positionCounts[index];
            if (offset < 0) {
                throw new IllegalArgumentException("Position record offset must be non-negative: " + offset);
            }
            if (offset <= previousOffset) {
                throw new IllegalArgumentException("Position record offsets must be strictly increasing.");
            }
            if (positionCount <= 0) {
                throw new IllegalArgumentException("Position record count must be positive.");
            }
            encodedBytes[index] = 1;
            previousOffset = offset;
        }
        if (recordOffsets.length == 0) {
            return EMPTY;
        }
        return new ResidentPersistentG5PositionReferenceSource(
                Arrays.copyOf(recordOffsets, recordOffsets.length),
                Arrays.copyOf(positionCounts, positionCounts.length),
                encodedBytes,
                null);
    }

    static ResidentPersistentG5PositionReferenceSource fromRecordStarts(
            final int[] recordOffsets,
            final int[] positionCounts,
            final int[] positionEncodedBytes) {
        return fromRecordStarts(recordOffsets, positionCounts, positionEncodedBytes, null);
    }

    static ResidentPersistentG5PositionReferenceSource fromRecordStarts(
            final int[] recordOffsets,
            final int[] positionCounts,
            final int[] positionEncodedBytes,
            final ResidentPositionalRecordSource positions) {
        final ResidentPersistentG5PositionReferenceSource source = fromRecordStarts(recordOffsets, positionCounts);
        if (positionEncodedBytes.length != positionCounts.length) {
            throw new IllegalArgumentException("Position encoded-byte array length must match position counts.");
        }
        final int[] encodedBytes = Arrays.copyOf(positionEncodedBytes, positionEncodedBytes.length);
        for (final int encodedByteCount : encodedBytes) {
            if (encodedByteCount <= 0) {
                throw new IllegalArgumentException("Position encoded bytes must be positive.");
            }
        }
        return new ResidentPersistentG5PositionReferenceSource(
                Arrays.copyOf(source.recordOffsets, source.recordOffsets.length),
                Arrays.copyOf(source.positionCounts, source.positionCounts.length),
                encodedBytes,
                positions);
    }

    int recordCount() {
        return this.recordOffsets.length;
    }

    int recordOffsetAt(final int recordIndex) {
        return this.recordOffsets[recordIndex];
    }

    int positionCountAt(final int recordIndex) {
        return this.positionCounts[recordIndex];
    }

    int positionEncodedBytesAt(final int recordIndex) {
        return this.positionEncodedBytes[recordIndex];
    }

    int positionAt(final int recordIndex, final int positionIndex) {
        if (this.positions == null) {
            throw new IllegalStateException("Position values are not available for this reference source.");
        }
        return this.positions.positionAt(recordIndex, positionIndex);
    }
}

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

package org.egothor.kernel.ingest;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Immutable primitive snapshot of canonical normalized term evidence.
 *
 * <p>The snapshot owns parallel primitive metadata arrays and one byte arena. Entries are ordered by
 * field id, analyzer id, unsigned lexicographic canonical bytes, and term hash. The type is
 * package-private because B8b2 exposes only resident barrel accessors and does not define a stable
 * persistent evidence format.</p>
 */
final class CanonicalTermEvidenceSnapshot {

    static final CanonicalTermEvidenceSnapshot EMPTY = new CanonicalTermEvidenceSnapshot(
            new int[0],
            new AnalyzerId[0],
            new long[0],
            new long[0],
            new int[0],
            new int[0],
            new byte[0]);

    private final int[] fieldIds;
    private final AnalyzerId[] analyzerIds;
    private final long[] hashHighs;
    private final long[] hashLows;
    private final int[] byteOffsets;
    private final int[] byteLengths;
    private final byte[] byteArena;

    CanonicalTermEvidenceSnapshot(
            final int[] fieldIds,
            final AnalyzerId[] analyzerIds,
            final long[] hashHighs,
            final long[] hashLows,
            final int[] byteOffsets,
            final int[] byteLengths,
            final byte[] byteArena) {
        this(fieldIds, analyzerIds, hashHighs, hashLows, byteOffsets, byteLengths, byteArena, true);
    }

    static CanonicalTermEvidenceSnapshot fromOwnedArrays(
            final int[] fieldIds,
            final AnalyzerId[] analyzerIds,
            final long[] hashHighs,
            final long[] hashLows,
            final int[] byteOffsets,
            final int[] byteLengths,
            final byte[] byteArena) {
        return new CanonicalTermEvidenceSnapshot(
                fieldIds,
                analyzerIds,
                hashHighs,
                hashLows,
                byteOffsets,
                byteLengths,
                byteArena,
                false);
    }

    private CanonicalTermEvidenceSnapshot(
            final int[] fieldIds,
            final AnalyzerId[] analyzerIds,
            final long[] hashHighs,
            final long[] hashLows,
            final int[] byteOffsets,
            final int[] byteLengths,
            final byte[] byteArena,
            final boolean copyArrays) {
        this.fieldIds = ownedOrCopy(fieldIds, "fieldIds", copyArrays);
        this.analyzerIds = ownedOrCopy(analyzerIds, "analyzerIds", copyArrays);
        this.hashHighs = ownedOrCopy(hashHighs, "hashHighs", copyArrays);
        this.hashLows = ownedOrCopy(hashLows, "hashLows", copyArrays);
        this.byteOffsets = ownedOrCopy(byteOffsets, "byteOffsets", copyArrays);
        this.byteLengths = ownedOrCopy(byteLengths, "byteLengths", copyArrays);
        this.byteArena = ownedOrCopy(byteArena, "byteArena", copyArrays);
        validate();
    }

    int count() {
        return this.fieldIds.length;
    }

    int fieldIdAt(final int index) {
        checkIndex(index);
        return this.fieldIds[index];
    }

    AnalyzerId analyzerIdAt(final int index) {
        checkIndex(index);
        return this.analyzerIds[index];
    }

    long hashHighAt(final int index) {
        checkIndex(index);
        return this.hashHighs[index];
    }

    long hashLowAt(final int index) {
        checkIndex(index);
        return this.hashLows[index];
    }

    int byteLengthAt(final int index) {
        checkIndex(index);
        return this.byteLengths[index];
    }

    int copyBytes(final int index, final byte[] destination, final int offset) {
        checkIndex(index);
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || offset > destination.length) {
            throw new IndexOutOfBoundsException("offset is outside the destination byte array.");
        }
        final int length = this.byteLengths[index];
        if (length > destination.length - offset) {
            throw new IndexOutOfBoundsException("Destination byte array does not have enough remaining capacity.");
        }
        System.arraycopy(this.byteArena, this.byteOffsets[index], destination, offset, length);
        return length;
    }

    boolean bytesEqual(final int index, final byte[] bytes, final int offset, final int length) {
        checkIndex(index);
        Objects.requireNonNull(bytes, "bytes");
        if (offset < 0 || length <= 0 || offset > bytes.length - length) {
            throw new IndexOutOfBoundsException("Canonical term byte slice is outside the supplied byte array or empty.");
        }
        if (this.byteLengths[index] != length) {
            return false;
        }
        final int sourceOffset = this.byteOffsets[index];
        for (int byteIndex = 0; byteIndex < length; byteIndex++) {
            if (this.byteArena[sourceOffset + byteIndex] != bytes[offset + byteIndex]) {
                return false;
            }
        }
        return true;
    }

    int[] fieldsCopy() {
        return Arrays.copyOf(this.fieldIds, this.fieldIds.length);
    }

    AnalyzerId[] analyzersCopy() {
        return Arrays.copyOf(this.analyzerIds, this.analyzerIds.length);
    }

    long[] highsCopy() {
        return Arrays.copyOf(this.hashHighs, this.hashHighs.length);
    }

    long[] lowsCopy() {
        return Arrays.copyOf(this.hashLows, this.hashLows.length);
    }

    int[] offsetsCopy() {
        return Arrays.copyOf(this.byteOffsets, this.byteOffsets.length);
    }

    int[] lengthsCopy() {
        return Arrays.copyOf(this.byteLengths, this.byteLengths.length);
    }

    byte[] arenaCopy() {
        return Arrays.copyOf(this.byteArena, this.byteArena.length);
    }

    private void validate() {
        final int count = this.fieldIds.length;
        if (this.analyzerIds.length != count || this.hashHighs.length != count || this.hashLows.length != count
                || this.byteOffsets.length != count || this.byteLengths.length != count) {
            throw new IllegalArgumentException("Canonical term evidence arrays must have matching lengths.");
        }
        for (int index = 0; index < count; index++) {
            if (this.fieldIds[index] < 0) {
                throw new IllegalArgumentException("fieldId must be non-negative at evidence index " + index + '.');
            }
            Objects.requireNonNull(this.analyzerIds[index], "analyzerIds[" + index + "]");
            if (this.byteLengths[index] <= 0) {
                throw new IllegalArgumentException("Canonical term evidence byte length must be positive.");
            }
            if (this.byteOffsets[index] < 0 || this.byteOffsets[index] > this.byteArena.length - this.byteLengths[index]) {
                throw new IllegalArgumentException("Canonical term evidence byte range is outside the byte arena.");
            }
            if (index > 0 && compare(index - 1, index) >= 0) {
                throw new IllegalArgumentException("Canonical term evidence entries must be strictly ordered.");
            }
        }
    }

    private int compare(final int left, final int right) {
        if (this.fieldIds[left] != this.fieldIds[right]) {
            return this.fieldIds[left] < this.fieldIds[right] ? -1 : 1;
        }
        final int analyzerComparison = this.analyzerIds[left].compareTo(this.analyzerIds[right]);
        if (analyzerComparison != 0) {
            return analyzerComparison;
        }
        final int bytes = compareBytes(
                this.byteArena,
                this.byteOffsets[left],
                this.byteLengths[left],
                this.byteArena,
                this.byteOffsets[right],
                this.byteLengths[right]);
        if (bytes != 0) {
            return bytes;
        }
        if (this.hashHighs[left] != this.hashHighs[right]) {
            return Long.compare(this.hashHighs[left], this.hashHighs[right]);
        }
        return Long.compare(this.hashLows[left], this.hashLows[right]);
    }

    static int compareBytes(
            final byte[] leftBytes,
            final int leftOffset,
            final int leftLength,
            final byte[] rightBytes,
            final int rightOffset,
            final int rightLength) {
        final int shared = Math.min(leftLength, rightLength);
        for (int index = 0; index < shared; index++) {
            final int left = leftBytes[leftOffset + index] & 0xff;
            final int right = rightBytes[rightOffset + index] & 0xff;
            if (left != right) {
                return left < right ? -1 : 1;
            }
        }
        return Integer.compare(leftLength, rightLength);
    }

    private void checkIndex(final int index) {
        if (index < 0 || index >= this.fieldIds.length) {
            throw new IndexOutOfBoundsException("Canonical term evidence index is outside the snapshot range: " + index);
        }
    }

    private static int[] ownedOrCopy(final int[] values, final String name, final boolean copyArrays) {
        Objects.requireNonNull(values, name);
        return copyArrays ? Arrays.copyOf(values, values.length) : values;
    }

    private static AnalyzerId[] ownedOrCopy(
            final AnalyzerId[] values,
            final String name,
            final boolean copyArrays) {
        Objects.requireNonNull(values, name);
        return copyArrays ? Arrays.copyOf(values, values.length) : values;
    }

    private static long[] ownedOrCopy(final long[] values, final String name, final boolean copyArrays) {
        Objects.requireNonNull(values, name);
        return copyArrays ? Arrays.copyOf(values, values.length) : values;
    }

    private static byte[] ownedOrCopy(final byte[] values, final String name, final boolean copyArrays) {
        Objects.requireNonNull(values, name);
        return copyArrays ? Arrays.copyOf(values, values.length) : values;
    }
}

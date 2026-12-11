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
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.ingest.ResidentBarrel;

/**
 * Immutable primitive carrier for canonical normalized term evidence retained during resident
 * barrel build.
 *
 * <p>This type is public only so that sibling non-exported resident packages can persist B8
 * canonical evidence without exposing mutable arrays or making the persistent representation part
 * of the supported API. The evidence is stored once per distinct field/analyzer/canonical term
 * retained by the ingest policy. Exact query execution does not consult this structure.</p>
 */
public final class ResidentCanonicalTermEvidence {

    /** Empty canonical evidence snapshot used by exact-only barrels. */
    public static final ResidentCanonicalTermEvidence EMPTY = new ResidentCanonicalTermEvidence(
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

    /**
     * Creates immutable canonical term evidence from primitive arrays and a byte arena.
     *
     * @param fieldIds field identifiers, strictly ordered with the other evidence columns
     * @param analyzerIds analyzer identifiers
     * @param hashHighs high 64-bit term hash words
     * @param hashLows low 64-bit term hash words
     * @param byteOffsets offsets into {@code byteArena}
     * @param byteLengths positive canonical term byte lengths
     * @param byteArena canonical normalized term bytes
     * @throws NullPointerException if any array is {@code null}
     * @throws IllegalArgumentException if array lengths, byte ranges, or deterministic ordering are
     *         invalid
     */
    public ResidentCanonicalTermEvidence(
            final int[] fieldIds,
            final AnalyzerId[] analyzerIds,
            final long[] hashHighs,
            final long[] hashLows,
            final int[] byteOffsets,
            final int[] byteLengths,
            final byte[] byteArena) {
        this.fieldIds = copy(fieldIds, "fieldIds");
        this.analyzerIds = copy(analyzerIds, "analyzerIds");
        this.hashHighs = copy(hashHighs, "hashHighs");
        this.hashLows = copy(hashLows, "hashLows");
        this.byteOffsets = copy(byteOffsets, "byteOffsets");
        this.byteLengths = copy(byteLengths, "byteLengths");
        this.byteArena = copy(byteArena, "byteArena");
        validate();
    }

    /**
     * Copies canonical term evidence from an immutable resident barrel.
     *
     * @param barrel source barrel
     * @return immutable canonical evidence; {@link #EMPTY} when the barrel retains no evidence
     * @throws NullPointerException if {@code barrel} is {@code null}
     */
    public static ResidentCanonicalTermEvidence fromBarrel(final ResidentBarrel barrel) {
        Objects.requireNonNull(barrel, "barrel");
        final int count = barrel.canonicalTermEvidenceCount();
        if (count == 0) {
            return EMPTY;
        }
        final int[] fields = new int[count];
        final AnalyzerId[] analyzers = new AnalyzerId[count];
        final long[] highs = new long[count];
        final long[] lows = new long[count];
        final int[] offsets = new int[count];
        final int[] lengths = new int[count];
        int byteCount = 0;
        for (int index = 0; index < count; index++) {
            final int length = barrel.canonicalTermEvidenceByteLengthAt(index);
            if (length <= 0) {
                throw new IllegalArgumentException("Canonical term evidence byte length must be positive.");
            }
            offsets[index] = byteCount;
            lengths[index] = length;
            byteCount = Math.addExact(byteCount, length);
        }
        final byte[] arena = new byte[byteCount];
        for (int index = 0; index < count; index++) {
            fields[index] = barrel.canonicalTermEvidenceFieldIdAt(index);
            analyzers[index] = barrel.canonicalTermEvidenceAnalyzerIdAt(index);
            highs[index] = barrel.canonicalTermEvidenceHashHighAt(index);
            lows[index] = barrel.canonicalTermEvidenceHashLowAt(index);
            barrel.copyCanonicalTermEvidenceBytes(index, arena, offsets[index]);
        }
        return new ResidentCanonicalTermEvidence(fields, analyzers, highs, lows, offsets, lengths, arena);
    }

    /**
     * Returns the evidence entry count.
     *
     * @return non-negative entry count
     */
    public int count() {
        return this.fieldIds.length;
    }

    /**
     * Returns the total canonical term byte arena length.
     *
     * @return non-negative byte arena length
     */
    public int byteArenaLength() {
        return this.byteArena.length;
    }

    /**
     * Returns the field id at an evidence entry.
     *
     * @param index evidence entry index
     * @return non-negative field id
     * @throws IndexOutOfBoundsException if {@code index} is outside the evidence range
     */
    public int fieldIdAt(final int index) {
        checkIndex(index);
        return this.fieldIds[index];
    }

    /**
     * Returns the analyzer id at an evidence entry.
     *
     * @param index evidence entry index
     * @return full analyzer id
     * @throws IndexOutOfBoundsException if {@code index} is outside the evidence range
     */
    public AnalyzerId analyzerIdAt(final int index) {
        checkIndex(index);
        return this.analyzerIds[index];
    }

    /**
     * Returns the high 64 bits of the term hash at an evidence entry.
     *
     * @param index evidence entry index
     * @return term hash high word
     * @throws IndexOutOfBoundsException if {@code index} is outside the evidence range
     */
    public long hashHighAt(final int index) {
        checkIndex(index);
        return this.hashHighs[index];
    }

    /**
     * Returns the low 64 bits of the term hash at an evidence entry.
     *
     * @param index evidence entry index
     * @return term hash low word
     * @throws IndexOutOfBoundsException if {@code index} is outside the evidence range
     */
    public long hashLowAt(final int index) {
        checkIndex(index);
        return this.hashLows[index];
    }

    /**
     * Returns the byte offset in the canonical term byte arena.
     *
     * @param index evidence entry index
     * @return non-negative byte offset
     * @throws IndexOutOfBoundsException if {@code index} is outside the evidence range
     */
    public int byteOffsetAt(final int index) {
        checkIndex(index);
        return this.byteOffsets[index];
    }

    /**
     * Returns the canonical term byte length at an evidence entry.
     *
     * @param index evidence entry index
     * @return positive byte length
     * @throws IndexOutOfBoundsException if {@code index} is outside the evidence range
     */
    public int byteLengthAt(final int index) {
        checkIndex(index);
        return this.byteLengths[index];
    }

    /**
     * Copies canonical normalized term bytes into a caller-owned destination.
     *
     * @param index evidence entry index
     * @param destination destination byte array
     * @param offset first destination offset
     * @return number of copied bytes
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if the entry index or destination range is invalid
     */
    public int copyBytes(final int index, final byte[] destination, final int offset) {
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

    /**
     * Compares an evidence term with a byte slice using unsigned lexicographic byte order.
     *
     * @param index evidence entry index
     * @param bytes bytes to compare
     * @param offset first byte offset
     * @param length number of bytes to compare; zero is allowed
     * @return a negative value, zero, or a positive value as the evidence term is less than, equal
     *         to, or greater than the supplied byte slice
     * @throws NullPointerException if {@code bytes} is {@code null}
     * @throws IndexOutOfBoundsException if the entry index or byte slice is invalid
     */
    public int compareBytesAt(final int index, final byte[] bytes, final int offset, final int length) {
        checkIndex(index);
        checkByteSlice(bytes, offset, length);
        return compareBytes(
                this.byteArena,
                this.byteOffsets[index],
                this.byteLengths[index],
                bytes,
                offset,
                length);
    }

    /**
     * Compares two evidence terms using unsigned lexicographic byte order.
     *
     * @param leftIndex first evidence entry index
     * @param rightIndex second evidence entry index
     * @return a negative value, zero, or a positive value as the first term is less than, equal to,
     *         or greater than the second term
     * @throws IndexOutOfBoundsException if either index is outside the evidence range
     */
    public int compareBytesAt(final int leftIndex, final int rightIndex) {
        checkIndex(leftIndex);
        checkIndex(rightIndex);
        return compareBytes(
                this.byteArena,
                this.byteOffsets[leftIndex],
                this.byteLengths[leftIndex],
                this.byteArena,
                this.byteOffsets[rightIndex],
                this.byteLengths[rightIndex]);
    }

    /**
     * Tests whether an evidence term starts with the supplied byte prefix.
     *
     * @param index evidence entry index
     * @param prefix prefix bytes
     * @param offset first prefix byte offset
     * @param length number of prefix bytes; zero matches every term
     * @return {@code true} when the evidence term has the supplied prefix
     * @throws NullPointerException if {@code prefix} is {@code null}
     * @throws IndexOutOfBoundsException if the entry index or prefix slice is invalid
     */
    public boolean bytesHavePrefixAt(final int index, final byte[] prefix, final int offset, final int length) {
        checkIndex(index);
        checkByteSlice(prefix, offset, length);
        if (length > this.byteLengths[index]) {
            return false;
        }
        final int sourceOffset = this.byteOffsets[index];
        for (int byteIndex = 0; byteIndex < length; byteIndex++) {
            if (this.byteArena[sourceOffset + byteIndex] != prefix[offset + byteIndex]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns a defensive copy of the byte arena.
     *
     * @return canonical term byte arena copy
     */
    public byte[] byteArenaCopy() {
        return Arrays.copyOf(this.byteArena, this.byteArena.length);
    }

    private void validate() {
        final int count = this.fieldIds.length;
        requireLength("analyzerIds", this.analyzerIds.length, count);
        requireLength("hashHighs", this.hashHighs.length, count);
        requireLength("hashLows", this.hashLows.length, count);
        requireLength("byteOffsets", this.byteOffsets.length, count);
        requireLength("byteLengths", this.byteLengths.length, count);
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
            return Integer.compare(this.fieldIds[left], this.fieldIds[right]);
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

    private static int compareBytes(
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
            throw new IndexOutOfBoundsException("Canonical term evidence index is outside the range: " + index);
        }
    }

    private static void checkByteSlice(final byte[] bytes, final int offset, final int length) {
        Objects.requireNonNull(bytes, "bytes");
        if (offset < 0 || length < 0 || offset > bytes.length - length) {
            throw new IndexOutOfBoundsException("Canonical term byte slice is outside the supplied byte array.");
        }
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

    private static AnalyzerId[] copy(final AnalyzerId[] values, final String name) {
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

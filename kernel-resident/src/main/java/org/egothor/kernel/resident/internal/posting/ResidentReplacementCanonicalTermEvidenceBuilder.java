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

/**
 * Publication-time primitive collector for canonical term evidence emitted by replacement plans.
 *
 * <p>The collector is used only while building replacement barrels. It stores primitive metadata
 * and one byte arena, deduplicates entries deterministically, and rejects same-scope hash
 * collisions before the replacement barrel can be published.</p>
 */
final class ResidentReplacementCanonicalTermEvidenceBuilder {

    private static final int INITIAL_ENTRY_CAPACITY = 8;
    private static final int INITIAL_BYTE_CAPACITY = 128;

    private int[] fieldIds;
    private AnalyzerId[] analyzerIds;
    private long[] hashHighs;
    private long[] hashLows;
    private int[] byteOffsets;
    private int[] byteLengths;
    private byte[] byteArena;
    private int count;
    private int byteCount;

    ResidentReplacementCanonicalTermEvidenceBuilder() {
        this.fieldIds = new int[INITIAL_ENTRY_CAPACITY];
        this.analyzerIds = new AnalyzerId[INITIAL_ENTRY_CAPACITY];
        this.hashHighs = new long[INITIAL_ENTRY_CAPACITY];
        this.hashLows = new long[INITIAL_ENTRY_CAPACITY];
        this.byteOffsets = new int[INITIAL_ENTRY_CAPACITY];
        this.byteLengths = new int[INITIAL_ENTRY_CAPACITY];
        this.byteArena = new byte[INITIAL_BYTE_CAPACITY];
    }

    void addFrom(final ResidentCanonicalTermEvidence evidence, final int evidenceIndex) {
        Objects.requireNonNull(evidence, "evidence");
        final int length = evidence.byteLengthAt(evidenceIndex);
        ensureEntryCapacity(this.count + 1);
        ensureByteCapacity(Math.addExact(this.byteCount, length));
        this.fieldIds[this.count] = evidence.fieldIdAt(evidenceIndex);
        this.analyzerIds[this.count] = evidence.analyzerIdAt(evidenceIndex);
        this.hashHighs[this.count] = evidence.hashHighAt(evidenceIndex);
        this.hashLows[this.count] = evidence.hashLowAt(evidenceIndex);
        this.byteOffsets[this.count] = this.byteCount;
        this.byteLengths[this.count] = length;
        evidence.copyBytes(evidenceIndex, this.byteArena, this.byteCount);
        this.byteCount = Math.addExact(this.byteCount, length);
        this.count++;
    }

    ResidentCanonicalTermEvidence build() {
        if (this.count == 0) {
            return ResidentCanonicalTermEvidence.EMPTY;
        }
        final int[] order = sequentialOrder();
        sort(order, false);
        validateNoFieldHashCollision(order);
        sort(order, true);
        return buildSortedUnique(order);
    }

    private ResidentCanonicalTermEvidence buildSortedUnique(final int[] order) {
        int uniqueCount = 0;
        int uniqueBytes = 0;
        int previous = -1;
        for (final int source : order) {
            if (previous < 0 || compareCanonical(previous, source) != 0) {
                uniqueCount++;
                uniqueBytes = Math.addExact(uniqueBytes, this.byteLengths[source]);
                previous = source;
            }
        }
        final int[] fields = new int[uniqueCount];
        final AnalyzerId[] analyzers = new AnalyzerId[uniqueCount];
        final long[] highs = new long[uniqueCount];
        final long[] lows = new long[uniqueCount];
        final int[] offsets = new int[uniqueCount];
        final int[] lengths = new int[uniqueCount];
        final byte[] arena = new byte[uniqueBytes];
        int target = 0;
        int targetBytes = 0;
        previous = -1;
        for (final int source : order) {
            if (previous >= 0 && compareCanonical(previous, source) == 0) {
                continue;
            }
            fields[target] = this.fieldIds[source];
            analyzers[target] = this.analyzerIds[source];
            highs[target] = this.hashHighs[source];
            lows[target] = this.hashLows[source];
            offsets[target] = targetBytes;
            lengths[target] = this.byteLengths[source];
            System.arraycopy(this.byteArena, this.byteOffsets[source], arena, targetBytes, this.byteLengths[source]);
            targetBytes = Math.addExact(targetBytes, this.byteLengths[source]);
            target++;
            previous = source;
        }
        return new ResidentCanonicalTermEvidence(fields, analyzers, highs, lows, offsets, lengths, arena);
    }

    private void validateNoFieldHashCollision(final int[] order) {
        for (int orderIndex = 1; orderIndex < order.length; orderIndex++) {
            final int previous = order[orderIndex - 1];
            final int current = order[orderIndex];
            if (this.fieldIds[previous] == this.fieldIds[current]
                    && this.hashHighs[previous] == this.hashHighs[current]
                    && this.hashLows[previous] == this.hashLows[current]
                    && (!this.analyzerIds[previous].equals(this.analyzerIds[current])
                            || compareBytes(previous, current) != 0)) {
                throw new IllegalArgumentException(
                        "Canonical term evidence contains distinct terms with the same field and hash.");
            }
        }
    }

    private int[] sequentialOrder() {
        final int[] order = new int[this.count];
        for (int index = 0; index < order.length; index++) {
            order[index] = index;
        }
        return order;
    }

    private void sort(final int[] order, final boolean canonicalOrder) {
        for (int index = 1; index < order.length; index++) {
            final int value = order[index];
            int insert = index;
            while (insert > 0 && compareForSort(order[insert - 1], value, canonicalOrder) > 0) {
                insert--;
            }
            if (insert != index) {
                System.arraycopy(order, insert, order, insert + 1, index - insert);
                order[insert] = value;
            }
        }
    }

    private int compareForSort(final int left, final int right, final boolean canonicalOrder) {
        if (this.fieldIds[left] != this.fieldIds[right]) {
            return Integer.compare(this.fieldIds[left], this.fieldIds[right]);
        }
        final int firstAnalyzerComparison = this.analyzerIds[left].compareTo(this.analyzerIds[right]);
        if (firstAnalyzerComparison != 0) {
            if (canonicalOrder) {
                return firstAnalyzerComparison;
            }
        }
        final int hashComparison = compareHash(left, right);
        if (!canonicalOrder && hashComparison != 0) {
            return hashComparison;
        }
        final int analyzerComparison = this.analyzerIds[left].compareTo(this.analyzerIds[right]);
        if (analyzerComparison != 0) {
            return analyzerComparison;
        }
        final int bytesComparison = compareBytes(left, right);
        if (bytesComparison != 0) {
            return bytesComparison;
        }
        return hashComparison;
    }

    private int compareCanonical(final int left, final int right) {
        final int scopedBytes = compareForSort(left, right, true);
        if (scopedBytes != 0) {
            return scopedBytes;
        }
        return 0;
    }

    private int compareHash(final int left, final int right) {
        if (this.hashHighs[left] != this.hashHighs[right]) {
            return Long.compare(this.hashHighs[left], this.hashHighs[right]);
        }
        return Long.compare(this.hashLows[left], this.hashLows[right]);
    }

    private int compareBytes(final int left, final int right) {
        final int leftOffset = this.byteOffsets[left];
        final int rightOffset = this.byteOffsets[right];
        final int leftLength = this.byteLengths[left];
        final int rightLength = this.byteLengths[right];
        final int shared = Math.min(leftLength, rightLength);
        for (int index = 0; index < shared; index++) {
            final int leftByte = this.byteArena[leftOffset + index] & 0xff;
            final int rightByte = this.byteArena[rightOffset + index] & 0xff;
            if (leftByte != rightByte) {
                return leftByte < rightByte ? -1 : 1;
            }
        }
        return Integer.compare(leftLength, rightLength);
    }

    private void ensureEntryCapacity(final int required) {
        if (required <= this.fieldIds.length) {
            return;
        }
        final int capacity = grow(this.fieldIds.length, required);
        this.fieldIds = Arrays.copyOf(this.fieldIds, capacity);
        this.analyzerIds = Arrays.copyOf(this.analyzerIds, capacity);
        this.hashHighs = Arrays.copyOf(this.hashHighs, capacity);
        this.hashLows = Arrays.copyOf(this.hashLows, capacity);
        this.byteOffsets = Arrays.copyOf(this.byteOffsets, capacity);
        this.byteLengths = Arrays.copyOf(this.byteLengths, capacity);
    }

    private void ensureByteCapacity(final int required) {
        if (required <= this.byteArena.length) {
            return;
        }
        this.byteArena = Arrays.copyOf(this.byteArena, grow(this.byteArena.length, required));
    }

    private static int grow(final int current, final int required) {
        int capacity = current;
        while (capacity < required) {
            final int next = capacity + Math.max(capacity >>> 1, 1);
            if (next <= capacity) {
                throw new IllegalStateException("Canonical term evidence builder capacity overflow.");
            }
            capacity = next;
        }
        return capacity;
    }
}

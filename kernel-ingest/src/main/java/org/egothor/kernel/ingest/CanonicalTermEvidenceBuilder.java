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
 * Mutable primitive byte-arena builder for canonical normalized term evidence.
 */
final class CanonicalTermEvidenceBuilder {

    private static final float LOAD = 0.60f;
    private static final long FIELD_MULTIPLIER = 0x9e3779b97f4a7c15L;
    private static final long ANALYZER_MULTIPLIER = 0xc2b2ae3d27d4eb4fL;
    private static final long MIX_MULTIPLIER = 0xff51afd7ed558ccdL;

    private int[] table;
    private int[] fieldHashTable;
    private int[] fieldIds;
    private AnalyzerId[] analyzerIds;
    private long[] hashHighs;
    private long[] hashLows;
    private int[] byteOffsets;
    private int[] byteLengths;
    private byte[] byteArena;
    private int byteSize;
    private int count;

    CanonicalTermEvidenceBuilder(final int expectedEntries, final int expectedBytes) {
        int capacity = 1;
        final int minimum = Math.max(4, (int) Math.ceil(Math.max(1, expectedEntries) / LOAD));
        while (capacity < minimum) {
            capacity <<= 1;
        }
        this.table = new int[capacity];
        this.fieldHashTable = new int[capacity];
        Arrays.fill(this.table, -1);
        Arrays.fill(this.fieldHashTable, -1);
        final int entryCapacity = Math.max(4, expectedEntries);
        this.fieldIds = new int[entryCapacity];
        this.analyzerIds = new AnalyzerId[entryCapacity];
        this.hashHighs = new long[entryCapacity];
        this.hashLows = new long[entryCapacity];
        this.byteOffsets = new int[entryCapacity];
        this.byteLengths = new int[entryCapacity];
        this.byteArena = new byte[Math.max(16, expectedBytes)];
    }

    void clear() {
        if (this.count > 0) {
            Arrays.fill(this.table, -1);
            Arrays.fill(this.fieldHashTable, -1);
            this.count = 0;
        }
        this.byteSize = 0;
    }

    int count() {
        return this.count;
    }

    int countNewEvidence(final PreparedIngestDocument document) {
        int added = 0;
        for (int index = 0; index < document.canonicalTermEvidenceCount(); index++) {
            final int found = find(
                    document.canonicalTermEvidenceFieldIdAt(index),
                    document.canonicalTermEvidenceAnalyzerIdAt(index),
                    document.canonicalTermEvidenceHashHighAt(index),
                    document.canonicalTermEvidenceHashLowAt(index));
            if (found < 0) {
                verifyNoFieldHashCollision(
                        document.canonicalTermEvidenceFieldIdAt(index),
                        document.canonicalTermEvidenceAnalyzerIdAt(index),
                        document.canonicalTermEvidenceHashHighAt(index),
                        document.canonicalTermEvidenceHashLowAt(index),
                        document,
                        index);
                added++;
            } else {
                verifyExistingBytes(
                        found,
                        document,
                        index);
            }
        }
        return added;
    }

    void addFrom(final PreparedIngestDocument document) {
        for (int index = 0; index < document.canonicalTermEvidenceCount(); index++) {
            add(
                    document.canonicalTermEvidenceFieldIdAt(index),
                    document.canonicalTermEvidenceAnalyzerIdAt(index),
                    document.canonicalTermEvidenceHashHighAt(index),
                    document.canonicalTermEvidenceHashLowAt(index),
                    document,
                    index);
        }
    }

    void add(
            final int fieldId,
            final AnalyzerId analyzerId,
            final long hashHigh,
            final long hashLow,
            final byte[] bytes,
            final int offset,
            final int length) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        Objects.requireNonNull(analyzerId, "analyzerId");
        if (offset < 0 || length <= 0 || offset > bytes.length - length) {
            throw new IndexOutOfBoundsException("Canonical term byte slice is outside the supplied byte array or empty.");
        }
        final int existing = find(fieldId, analyzerId, hashHigh, hashLow);
        if (existing >= 0) {
            verifyExistingBytes(existing, bytes, offset, length);
            return;
        }
        verifyNoFieldHashCollision(fieldId, analyzerId, hashHigh, hashLow, bytes, offset, length);
        append(fieldId, analyzerId, hashHigh, hashLow, bytes, offset, length);
    }

    CanonicalTermEvidenceSnapshot snapshot() {
        if (this.count == 0) {
            return CanonicalTermEvidenceSnapshot.EMPTY;
        }
        final int[] fields = Arrays.copyOf(this.fieldIds, this.count);
        final AnalyzerId[] analyzers = Arrays.copyOf(this.analyzerIds, this.count);
        final long[] highs = Arrays.copyOf(this.hashHighs, this.count);
        final long[] lows = Arrays.copyOf(this.hashLows, this.count);
        final int[] offsets = Arrays.copyOf(this.byteOffsets, this.count);
        final int[] lengths = Arrays.copyOf(this.byteLengths, this.count);
        final byte[] arena = Arrays.copyOf(this.byteArena, this.byteSize);
        sort(fields, analyzers, highs, lows, offsets, lengths, arena);
        return CanonicalTermEvidenceSnapshot.fromOwnedArrays(fields, analyzers, highs, lows, offsets, lengths, arena);
    }

    private void add(
            final int fieldId,
            final AnalyzerId analyzerId,
            final long hashHigh,
            final long hashLow,
            final PreparedIngestDocument document,
            final int evidenceIndex) {
        final int existing = find(fieldId, analyzerId, hashHigh, hashLow);
        if (existing >= 0) {
            verifyExistingBytes(existing, document, evidenceIndex);
            return;
        }
        verifyNoFieldHashCollision(fieldId, analyzerId, hashHigh, hashLow, document, evidenceIndex);
        append(fieldId, analyzerId, hashHigh, hashLow, document, evidenceIndex);
    }

    private void append(
            final int fieldId,
            final AnalyzerId analyzerId,
            final long hashHigh,
            final long hashLow,
            final byte[] bytes,
            final int offset,
            final int length) {
        if (this.count + 1 > (int) (this.table.length * LOAD)) {
            rehash(this.table.length << 1);
        }
        ensureEntries(this.count + 1);
        ensureBytes(this.byteSize + length);
        final int index = this.count;
        this.count++;
        this.fieldIds[index] = fieldId;
        this.analyzerIds[index] = analyzerId;
        this.hashHighs[index] = hashHigh;
        this.hashLows[index] = hashLow;
        this.byteOffsets[index] = this.byteSize;
        this.byteLengths[index] = length;
        System.arraycopy(bytes, offset, this.byteArena, this.byteSize, length);
        this.byteSize += length;
        insert(index);
    }

    private void append(
            final int fieldId,
            final AnalyzerId analyzerId,
            final long hashHigh,
            final long hashLow,
            final PreparedIngestDocument document,
            final int evidenceIndex) {
        final int length = document.canonicalTermEvidenceByteLengthAt(evidenceIndex);
        if (this.count + 1 > (int) (this.table.length * LOAD)) {
            rehash(this.table.length << 1);
        }
        ensureEntries(this.count + 1);
        ensureBytes(this.byteSize + length);
        final int index = this.count;
        this.count++;
        this.fieldIds[index] = fieldId;
        this.analyzerIds[index] = analyzerId;
        this.hashHighs[index] = hashHigh;
        this.hashLows[index] = hashLow;
        this.byteOffsets[index] = this.byteSize;
        this.byteLengths[index] = length;
        document.copyCanonicalTermEvidenceBytes(evidenceIndex, this.byteArena, this.byteSize);
        this.byteSize += length;
        insert(index);
    }

    private int find(final int fieldId, final AnalyzerId analyzerId, final long hashHigh, final long hashLow) {
        final int mask = this.table.length - 1;
        int slot = spread(fieldId, analyzerId, hashHigh, hashLow) & mask;
        while (true) {
            final int index = this.table[slot];
            if (index < 0) {
                return -1;
            }
            if (this.fieldIds[index] == fieldId && this.analyzerIds[index].equals(analyzerId)
                    && this.hashHighs[index] == hashHigh && this.hashLows[index] == hashLow) {
                return index;
            }
            slot = (slot + 1) & mask;
        }
    }

    private void verifyNoFieldHashCollision(
            final int fieldId,
            final AnalyzerId analyzerId,
            final long hashHigh,
            final long hashLow,
            final byte[] bytes,
            final int offset,
            final int length) {
        final int existing = findFieldHash(fieldId, hashHigh, hashLow);
        if (existing >= 0 && (!this.analyzerIds[existing].equals(analyzerId)
                || !bytesEqual(existing, bytes, offset, length))) {
            throw collision();
        }
    }

    private void verifyNoFieldHashCollision(
            final int fieldId,
            final AnalyzerId analyzerId,
            final long hashHigh,
            final long hashLow,
            final PreparedIngestDocument document,
            final int evidenceIndex) {
        final int existing = findFieldHash(fieldId, hashHigh, hashLow);
        if (existing >= 0 && (!this.analyzerIds[existing].equals(analyzerId)
                || !bytesEqual(existing, document, evidenceIndex))) {
            throw collision();
        }
    }

    private void verifyExistingBytes(
            final int existing,
            final byte[] bytes,
            final int offset,
            final int length) {
        if (!bytesEqual(existing, bytes, offset, length)) {
            throw collision();
        }
    }

    private void verifyExistingBytes(
            final int existing,
            final PreparedIngestDocument document,
            final int evidenceIndex) {
        if (!bytesEqual(existing, document, evidenceIndex)) {
            throw collision();
        }
    }

    private boolean bytesEqual(
            final int existing,
            final byte[] bytes,
            final int offset,
            final int length) {
        if (this.byteLengths[existing] != length) {
            return false;
        }
        for (int index = 0; index < length; index++) {
            if (this.byteArena[this.byteOffsets[existing] + index] != bytes[offset + index]) {
                return false;
            }
        }
        return true;
    }

    private boolean bytesEqual(
            final int existing,
            final PreparedIngestDocument document,
            final int evidenceIndex) {
        final int length = document.canonicalTermEvidenceByteLengthAt(evidenceIndex);
        if (this.byteLengths[existing] != length) {
            return false;
        }
        return document.canonicalTermEvidenceBytesEqual(
                evidenceIndex,
                this.byteArena,
                this.byteOffsets[existing],
                length);
    }

    private void insert(final int index) {
        final int mask = this.table.length - 1;
        int slot = spread(
                this.fieldIds[index],
                this.analyzerIds[index],
                this.hashHighs[index],
                this.hashLows[index]) & mask;
        while (this.table[slot] >= 0) {
            slot = (slot + 1) & mask;
        }
        this.table[slot] = index;
        insertFieldHash(index);
    }

    private void rehash(final int capacity) {
        this.table = new int[capacity];
        this.fieldHashTable = new int[capacity];
        Arrays.fill(this.table, -1);
        Arrays.fill(this.fieldHashTable, -1);
        for (int index = 0; index < this.count; index++) {
            insert(index);
        }
    }

    private int findFieldHash(final int fieldId, final long hashHigh, final long hashLow) {
        final int mask = this.fieldHashTable.length - 1;
        int slot = spreadFieldHash(fieldId, hashHigh, hashLow) & mask;
        while (true) {
            final int index = this.fieldHashTable[slot];
            if (index < 0) {
                return -1;
            }
            if (this.fieldIds[index] == fieldId
                    && this.hashHighs[index] == hashHigh
                    && this.hashLows[index] == hashLow) {
                return index;
            }
            slot = (slot + 1) & mask;
        }
    }

    private void insertFieldHash(final int index) {
        final int mask = this.fieldHashTable.length - 1;
        int slot = spreadFieldHash(
                this.fieldIds[index],
                this.hashHighs[index],
                this.hashLows[index]) & mask;
        while (this.fieldHashTable[slot] >= 0) {
            slot = (slot + 1) & mask;
        }
        this.fieldHashTable[slot] = index;
    }

    private void ensureEntries(final int required) {
        if (required <= this.fieldIds.length) {
            return;
        }
        int capacity = this.fieldIds.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.fieldIds = Arrays.copyOf(this.fieldIds, capacity);
        this.analyzerIds = Arrays.copyOf(this.analyzerIds, capacity);
        this.hashHighs = Arrays.copyOf(this.hashHighs, capacity);
        this.hashLows = Arrays.copyOf(this.hashLows, capacity);
        this.byteOffsets = Arrays.copyOf(this.byteOffsets, capacity);
        this.byteLengths = Arrays.copyOf(this.byteLengths, capacity);
    }

    private void ensureBytes(final int required) {
        if (required <= this.byteArena.length) {
            return;
        }
        int capacity = this.byteArena.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.byteArena = Arrays.copyOf(this.byteArena, capacity);
    }

    private static void sort(
            final int[] fields,
            final AnalyzerId[] analyzers,
            final long[] highs,
            final long[] lows,
            final int[] offsets,
            final int[] lengths,
            final byte[] arena) {
        final int count = fields.length;
        for (int start = (count >>> 1) - 1; start >= 0; start--) {
            siftDown(fields, analyzers, highs, lows, offsets, lengths, arena, start, count);
        }
        for (int end = count - 1; end > 0; end--) {
            swap(fields, analyzers, highs, lows, offsets, lengths, 0, end);
            siftDown(fields, analyzers, highs, lows, offsets, lengths, arena, 0, end);
        }
    }

    private static void siftDown(
            final int[] fields,
            final AnalyzerId[] analyzers,
            final long[] highs,
            final long[] lows,
            final int[] offsets,
            final int[] lengths,
            final byte[] arena,
            final int start,
            final int end) {
        int root = start;
        while (true) {
            final int leftChild = (root << 1) + 1;
            if (leftChild >= end) {
                return;
            }
            int larger = root;
            if (less(fields, analyzers, highs, lows, offsets, lengths, arena, larger, leftChild)) {
                larger = leftChild;
            }
            final int rightChild = leftChild + 1;
            if (rightChild < end && less(fields, analyzers, highs, lows, offsets, lengths, arena, larger, rightChild)) {
                larger = rightChild;
            }
            if (larger == root) {
                return;
            }
            swap(fields, analyzers, highs, lows, offsets, lengths, root, larger);
            root = larger;
        }
    }

    private static boolean less(
            final int[] fields,
            final AnalyzerId[] analyzers,
            final long[] highs,
            final long[] lows,
            final int[] offsets,
            final int[] lengths,
            final byte[] arena,
            final int left,
            final int right) {
        return compare(fields, analyzers, highs, lows, offsets, lengths, arena, left, right) < 0;
    }

    private static int compare(
            final int[] fields,
            final AnalyzerId[] analyzers,
            final long[] highs,
            final long[] lows,
            final int[] offsets,
            final int[] lengths,
            final byte[] arena,
            final int left,
            final int right) {
        if (fields[left] != fields[right]) {
            return fields[left] < fields[right] ? -1 : 1;
        }
        final int analyzerComparison = analyzers[left].compareTo(analyzers[right]);
        if (analyzerComparison != 0) {
            return analyzerComparison;
        }
        final int bytes = CanonicalTermEvidenceSnapshot.compareBytes(
                arena,
                offsets[left],
                lengths[left],
                arena,
                offsets[right],
                lengths[right]);
        if (bytes != 0) {
            return bytes;
        }
        if (highs[left] != highs[right]) {
            return Long.compare(highs[left], highs[right]);
        }
        return Long.compare(lows[left], lows[right]);
    }

    private static void swap(
            final int[] fields,
            final AnalyzerId[] analyzers,
            final long[] highs,
            final long[] lows,
            final int[] offsets,
            final int[] lengths,
            final int left,
            final int right) {
        final int field = fields[left];
        fields[left] = fields[right];
        fields[right] = field;
        final AnalyzerId analyzer = analyzers[left];
        analyzers[left] = analyzers[right];
        analyzers[right] = analyzer;
        final long high = highs[left];
        highs[left] = highs[right];
        highs[right] = high;
        final long low = lows[left];
        lows[left] = lows[right];
        lows[right] = low;
        final int offset = offsets[left];
        offsets[left] = offsets[right];
        offsets[right] = offset;
        final int length = lengths[left];
        lengths[left] = lengths[right];
        lengths[right] = length;
    }

    private static int spread(final int fieldId, final AnalyzerId analyzerId, final long hashHigh, final long hashLow) {
        long value = hashHigh ^ Long.rotateLeft(hashLow, 17);
        value ^= (long) fieldId * FIELD_MULTIPLIER;
        value ^= analyzerId.highHigh() * ANALYZER_MULTIPLIER;
        value ^= Long.rotateLeft(analyzerId.highLow() * ANALYZER_MULTIPLIER, 13);
        value ^= Long.rotateLeft(analyzerId.lowHigh() * ANALYZER_MULTIPLIER, 29);
        value ^= Long.rotateLeft(analyzerId.lowLow() * ANALYZER_MULTIPLIER, 43);
        value ^= value >>> 33;
        value *= MIX_MULTIPLIER;
        value ^= value >>> 33;
        return (int) value;
    }

    private static int spreadFieldHash(final int fieldId, final long hashHigh, final long hashLow) {
        long value = hashHigh ^ Long.rotateLeft(hashLow, 17);
        value ^= (long) fieldId * FIELD_MULTIPLIER;
        value ^= value >>> 33;
        value *= MIX_MULTIPLIER;
        value ^= value >>> 33;
        return (int) value;
    }

    private static IllegalArgumentException collision() {
        return new IllegalArgumentException(
                "Canonical term evidence detected a same-field term-hash collision before hash-only aggregation.");
    }
}

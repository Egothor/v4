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
import org.egothor.kernel.ingest.ResidentBarrel;

/**
 * Primitive mutable build-side carrier for positional occurrence rows.
 *
 * <p>The carrier is bounded by an explicit row limit and stores one structure-of-arrays row per
 * selected positional occurrence. It is used only while constructing a sealed RAM barrel view; after
 * sealing, callers consume {@link ResidentSealedPositionalEvidence} through sequential grouped
 * access.</p>
 */
final class ResidentMutablePositionalEvidence {

    private final int maxRows;
    private int[] fieldIds;
    private long[] termHashHighs;
    private long[] termHashLows;
    private int[] localDocIds;
    private int[] positions;
    private int count;

    ResidentMutablePositionalEvidence(final int maxRows) {
        if (maxRows < 0) {
            throw new IllegalArgumentException("maxRows must be non-negative: " + maxRows);
        }
        this.maxRows = maxRows;
        final int initialCapacity = Math.min(Math.max(maxRows, 0), 64);
        this.fieldIds = new int[initialCapacity];
        this.termHashHighs = new long[initialCapacity];
        this.termHashLows = new long[initialCapacity];
        this.localDocIds = new int[initialCapacity];
        this.positions = new int[initialCapacity];
    }

    static ResidentSealedPositionalEvidence fromBarrel(
            final ResidentBarrel barrel,
            final ResidentPositionalFieldSet positionalFields) {
        Objects.requireNonNull(barrel, "barrel");
        Objects.requireNonNull(positionalFields, "positionalFields");
        if (positionalFields.isEmpty()) {
            return ResidentSealedPositionalEvidence.empty(barrel.localDocumentCount());
        }
        final int occurrenceCount = barrel.occurrenceCount();
        final ResidentMutablePositionalEvidence mutable = new ResidentMutablePositionalEvidence(occurrenceCount);
        for (int index = 0; index < occurrenceCount; index++) {
            final int termOrdinal = barrel.occurrenceTermOrdinalAt(index);
            final int fieldId = barrel.termFieldIdAt(termOrdinal);
            if (!positionalFields.contains(fieldId)) {
                continue;
            }
            mutable.append(
                    fieldId,
                    barrel.termHashHighAt(termOrdinal),
                    barrel.termHashLowAt(termOrdinal),
                    barrel.occurrenceLocalDocIdAt(index),
                    barrel.positionAt(index),
                    barrel.localDocumentCount());
        }
        return mutable.seal(barrel.localDocumentCount());
    }

    int count() {
        return this.count;
    }

    void append(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int localDocId,
            final int position,
            final int builderDocumentCount) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (builderDocumentCount < 0) {
            throw new IllegalArgumentException("builderDocumentCount must be non-negative: " + builderDocumentCount);
        }
        if (localDocId < 0 || localDocId >= builderDocumentCount) {
            throw new IllegalArgumentException("localDocId is outside the current builder document domain.");
        }
        if (position < 0) {
            throw new IllegalArgumentException("position must be non-negative: " + position);
        }
        if (this.count >= this.maxRows) {
            throw new IllegalStateException("Positional evidence row limit was exceeded.");
        }
        ensureCapacity(this.count + 1);
        this.fieldIds[this.count] = fieldId;
        this.termHashHighs[this.count] = termHashHigh;
        this.termHashLows[this.count] = termHashLow;
        this.localDocIds[this.count] = localDocId;
        this.positions[this.count] = position;
        this.count++;
    }

    ResidentSealedPositionalEvidence seal(final int maxDoc) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (this.count == 0) {
            return ResidentSealedPositionalEvidence.empty(maxDoc);
        }
        sortRows();
        final Counts counts = countSealedRows(maxDoc);
        final int[] sealedFieldIds = new int[counts.termCount];
        final long[] sealedHighs = new long[counts.termCount];
        final long[] sealedLows = new long[counts.termCount];
        final int[] postingGroupStarts = new int[counts.termCount + 1];
        final int[] sealedLocalDocIds = new int[counts.postingGroupCount];
        final int[] positionStarts = new int[counts.postingGroupCount + 1];
        final int[] positionCounts = new int[counts.postingGroupCount];
        final int[] sealedPositions = new int[counts.positionCount];
        fillSealedRows(
                maxDoc,
                sealedFieldIds,
                sealedHighs,
                sealedLows,
                postingGroupStarts,
                sealedLocalDocIds,
                positionStarts,
                positionCounts,
                sealedPositions);
        return new ResidentSealedPositionalEvidence(
                maxDoc,
                sealedFieldIds,
                sealedHighs,
                sealedLows,
                postingGroupStarts,
                sealedLocalDocIds,
                positionStarts,
                positionCounts,
                sealedPositions);
    }

    private Counts countSealedRows(final int maxDoc) {
        int termCount = 0;
        int postingGroupCount = 0;
        int positionCount = 0;
        int index = 0;
        while (index < this.count) {
            validateFinalDoc(index, maxDoc);
            termCount++;
            final int fieldId = this.fieldIds[index];
            final long high = this.termHashHighs[index];
            final long low = this.termHashLows[index];
            while (index < this.count && sameTerm(index, fieldId, high, low)) {
                final int localDocId = this.localDocIds[index];
                postingGroupCount++;
                int previousPosition = -1;
                while (index < this.count && sameTermDoc(index, fieldId, high, low, localDocId)) {
                    validateFinalDoc(index, maxDoc);
                    final int position = this.positions[index];
                    if (position != previousPosition) {
                        positionCount++;
                        previousPosition = position;
                    }
                    index++;
                }
            }
        }
        return new Counts(termCount, postingGroupCount, positionCount);
    }

    private void fillSealedRows(
            final int maxDoc,
            final int[] sealedFieldIds,
            final long[] sealedHighs,
            final long[] sealedLows,
            final int[] postingGroupStarts,
            final int[] sealedLocalDocIds,
            final int[] positionStarts,
            final int[] positionCounts,
            final int[] sealedPositions) {
        int termIndex = 0;
        int postingGroupIndex = 0;
        int positionIndex = 0;
        int index = 0;
        while (index < this.count) {
            validateFinalDoc(index, maxDoc);
            final int fieldId = this.fieldIds[index];
            final long high = this.termHashHighs[index];
            final long low = this.termHashLows[index];
            sealedFieldIds[termIndex] = fieldId;
            sealedHighs[termIndex] = high;
            sealedLows[termIndex] = low;
            postingGroupStarts[termIndex] = postingGroupIndex;
            termIndex++;
            while (index < this.count && sameTerm(index, fieldId, high, low)) {
                final int localDocId = this.localDocIds[index];
                sealedLocalDocIds[postingGroupIndex] = localDocId;
                positionStarts[postingGroupIndex] = positionIndex;
                int previousPosition = -1;
                while (index < this.count && sameTermDoc(index, fieldId, high, low, localDocId)) {
                    validateFinalDoc(index, maxDoc);
                    final int position = this.positions[index];
                    if (position != previousPosition) {
                        sealedPositions[positionIndex] = position;
                        positionIndex++;
                        previousPosition = position;
                    }
                    index++;
                }
                positionCounts[postingGroupIndex] = positionIndex - positionStarts[postingGroupIndex];
                postingGroupIndex++;
            }
        }
        postingGroupStarts[termIndex] = postingGroupIndex;
        positionStarts[postingGroupIndex] = positionIndex;
    }

    private boolean sameTerm(final int index, final int fieldId, final long high, final long low) {
        return this.fieldIds[index] == fieldId
                && this.termHashHighs[index] == high
                && this.termHashLows[index] == low;
    }

    private boolean sameTermDoc(
            final int index,
            final int fieldId,
            final long high,
            final long low,
            final int localDocId) {
        return sameTerm(index, fieldId, high, low) && this.localDocIds[index] == localDocId;
    }

    private void validateFinalDoc(final int index, final int maxDoc) {
        final int localDocId = this.localDocIds[index];
        if (localDocId < 0 || localDocId >= maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the final sealed document domain.");
        }
    }

    private void sortRows() {
        for (int start = (this.count >>> 1) - 1; start >= 0; start--) {
            siftDown(start, this.count);
        }
        for (int end = this.count - 1; end > 0; end--) {
            swapRows(0, end);
            siftDown(0, end);
        }
    }

    private void siftDown(final int start, final int end) {
        int root = start;
        while (true) {
            final int leftChild = (root << 1) + 1;
            if (leftChild >= end) {
                return;
            }
            int larger = root;
            if (compareRows(larger, leftChild) < 0) {
                larger = leftChild;
            }
            final int rightChild = leftChild + 1;
            if (rightChild < end && compareRows(larger, rightChild) < 0) {
                larger = rightChild;
            }
            if (larger == root) {
                return;
            }
            swapRows(root, larger);
            root = larger;
        }
    }

    private int compareRows(final int left, final int right) {
        final int termComparison = ResidentSealedPositionalEvidence.compareKey(
                this.fieldIds[left],
                this.termHashHighs[left],
                this.termHashLows[left],
                this.fieldIds[right],
                this.termHashHighs[right],
                this.termHashLows[right]);
        if (termComparison != 0) {
            return termComparison;
        }
        if (this.localDocIds[left] != this.localDocIds[right]) {
            return Integer.compare(this.localDocIds[left], this.localDocIds[right]);
        }
        return Integer.compare(this.positions[left], this.positions[right]);
    }

    private void swapRows(final int left, final int right) {
        int intValue = this.fieldIds[left];
        this.fieldIds[left] = this.fieldIds[right];
        this.fieldIds[right] = intValue;
        long longValue = this.termHashHighs[left];
        this.termHashHighs[left] = this.termHashHighs[right];
        this.termHashHighs[right] = longValue;
        longValue = this.termHashLows[left];
        this.termHashLows[left] = this.termHashLows[right];
        this.termHashLows[right] = longValue;
        intValue = this.localDocIds[left];
        this.localDocIds[left] = this.localDocIds[right];
        this.localDocIds[right] = intValue;
        intValue = this.positions[left];
        this.positions[left] = this.positions[right];
        this.positions[right] = intValue;
    }

    private void ensureCapacity(final int required) {
        if (required <= this.fieldIds.length) {
            return;
        }
        int capacity = this.fieldIds.length == 0 ? 1 : this.fieldIds.length;
        while (capacity < required) {
            capacity = Math.addExact(capacity, capacity);
        }
        this.fieldIds = Arrays.copyOf(this.fieldIds, capacity);
        this.termHashHighs = Arrays.copyOf(this.termHashHighs, capacity);
        this.termHashLows = Arrays.copyOf(this.termHashLows, capacity);
        this.localDocIds = Arrays.copyOf(this.localDocIds, capacity);
        this.positions = Arrays.copyOf(this.positions, capacity);
    }

    private record Counts(int termCount, int postingGroupCount, int positionCount) {
    }
}

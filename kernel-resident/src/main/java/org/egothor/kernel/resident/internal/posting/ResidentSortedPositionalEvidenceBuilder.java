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

/**
 * Builds sealed positional evidence in sorted replacement output order.
 *
 * <p>The builder is used only by resident replacement and merge publication. It owns primitive
 * arrays, appends {@code FieldTermKey -> localDocId -> positions} evidence in deterministic order,
 * and does not allocate per position.</p>
 */
final class ResidentSortedPositionalEvidenceBuilder {

    private static final int INITIAL_TERM_CAPACITY = 4;
    private static final int INITIAL_POSTING_CAPACITY = 16;
    private static final int INITIAL_POSITION_CAPACITY = 32;

    private final int maxDoc;
    private int[] fieldIds;
    private long[] termHashHighs;
    private long[] termHashLows;
    private int[] postingGroupStarts;
    private int[] localDocIds;
    private int[] positionStarts;
    private int[] positionCounts;
    private int[] positions;
    private int termCount;
    private int postingGroupCount;
    private int positionCount;
    private boolean termOpen;
    private int currentTermStart;
    private int previousLocalDocId;
    private int previousFieldId;
    private long previousTermHashHigh;
    private long previousTermHashLow;

    ResidentSortedPositionalEvidenceBuilder(final int maxDoc) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.maxDoc = maxDoc;
        this.fieldIds = new int[INITIAL_TERM_CAPACITY];
        this.termHashHighs = new long[INITIAL_TERM_CAPACITY];
        this.termHashLows = new long[INITIAL_TERM_CAPACITY];
        this.postingGroupStarts = new int[INITIAL_TERM_CAPACITY + 1];
        this.localDocIds = new int[INITIAL_POSTING_CAPACITY];
        this.positionStarts = new int[INITIAL_POSTING_CAPACITY + 1];
        this.positionCounts = new int[INITIAL_POSTING_CAPACITY];
        this.positions = new int[INITIAL_POSITION_CAPACITY];
        this.previousFieldId = Integer.MIN_VALUE;
        this.previousTermHashHigh = Long.MIN_VALUE;
        this.previousTermHashLow = Long.MIN_VALUE;
        this.previousLocalDocId = -1;
    }

    void startTerm(final int fieldId, final long termHashHigh, final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        closeCurrentTerm();
        if (this.termCount > 0 && ResidentSealedPositionalEvidence.compareKey(
                this.previousFieldId,
                this.previousTermHashHigh,
                this.previousTermHashLow,
                fieldId,
                termHashHigh,
                termHashLow) >= 0) {
            throw new IllegalArgumentException("Positional terms must be appended in FieldTermKey order.");
        }
        ensureTermCapacity(this.termCount + 1);
        this.postingGroupStarts[this.termCount] = this.postingGroupCount;
        this.fieldIds[this.termCount] = fieldId;
        this.termHashHighs[this.termCount] = termHashHigh;
        this.termHashLows[this.termCount] = termHashLow;
        this.termCount++;
        this.termOpen = true;
        this.currentTermStart = this.postingGroupCount;
        this.previousLocalDocId = -1;
        this.previousFieldId = fieldId;
        this.previousTermHashHigh = termHashHigh;
        this.previousTermHashLow = termHashLow;
    }

    void appendPosting(final int localDocId, final int[] sourcePositions, final int count) {
        Objects.requireNonNull(sourcePositions, "sourcePositions");
        if (!this.termOpen) {
            throw new IllegalStateException("A positional term must be started before appending postings.");
        }
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the target document range: " + localDocId);
        }
        if (localDocId <= this.previousLocalDocId) {
            throw new IllegalArgumentException("Positional postings must be appended in increasing localDocId order.");
        }
        if (count <= 0 || count > sourcePositions.length) {
            throw new IllegalArgumentException("position count is outside the supplied source range: " + count);
        }
        ensurePostingCapacity(this.postingGroupCount + 1);
        ensurePositionCapacity(this.positionCount + count);
        int previousPosition = -1;
        for (int index = 0; index < count; index++) {
            final int position = sourcePositions[index];
            if (position < 0 || position <= previousPosition) {
                throw new IllegalArgumentException("Replacement positions must be strictly increasing.");
            }
            this.positions[this.positionCount + index] = position;
            previousPosition = position;
        }
        this.localDocIds[this.postingGroupCount] = localDocId;
        this.positionStarts[this.postingGroupCount] = this.positionCount;
        this.positionCounts[this.postingGroupCount] = count;
        this.positionCount += count;
        this.postingGroupCount++;
        this.previousLocalDocId = localDocId;
    }

    ResidentSealedPositionalEvidence build() {
        closeCurrentTerm();
        if (this.termCount == 0) {
            return ResidentSealedPositionalEvidence.empty(this.maxDoc);
        }
        this.postingGroupStarts[this.termCount] = this.postingGroupCount;
        this.positionStarts[this.postingGroupCount] = this.positionCount;
        return new ResidentSealedPositionalEvidence(
                this.maxDoc,
                Arrays.copyOf(this.fieldIds, this.termCount),
                Arrays.copyOf(this.termHashHighs, this.termCount),
                Arrays.copyOf(this.termHashLows, this.termCount),
                Arrays.copyOf(this.postingGroupStarts, this.termCount + 1),
                Arrays.copyOf(this.localDocIds, this.postingGroupCount),
                Arrays.copyOf(this.positionStarts, this.postingGroupCount + 1),
                Arrays.copyOf(this.positionCounts, this.postingGroupCount),
                Arrays.copyOf(this.positions, this.positionCount));
    }

    private void closeCurrentTerm() {
        if (!this.termOpen) {
            return;
        }
        if (this.postingGroupCount == this.currentTermStart) {
            throw new IllegalStateException("A positional term must contain at least one posting.");
        }
        this.termOpen = false;
    }

    private void ensureTermCapacity(final int required) {
        if (required <= this.fieldIds.length) {
            return;
        }
        final int capacity = grow(this.fieldIds.length, required);
        this.fieldIds = Arrays.copyOf(this.fieldIds, capacity);
        this.termHashHighs = Arrays.copyOf(this.termHashHighs, capacity);
        this.termHashLows = Arrays.copyOf(this.termHashLows, capacity);
        this.postingGroupStarts = Arrays.copyOf(this.postingGroupStarts, capacity + 1);
    }

    private void ensurePostingCapacity(final int required) {
        if (required <= this.localDocIds.length) {
            return;
        }
        final int capacity = grow(this.localDocIds.length, required);
        this.localDocIds = Arrays.copyOf(this.localDocIds, capacity);
        this.positionStarts = Arrays.copyOf(this.positionStarts, capacity + 1);
        this.positionCounts = Arrays.copyOf(this.positionCounts, capacity);
    }

    private void ensurePositionCapacity(final int required) {
        if (required <= this.positions.length) {
            return;
        }
        this.positions = Arrays.copyOf(this.positions, grow(this.positions.length, required));
    }

    private static int grow(final int current, final int required) {
        int capacity = current;
        while (capacity < required) {
            final int next = capacity + Math.max(capacity >>> 1, 1);
            if (next <= capacity) {
                throw new IllegalStateException("Positional evidence builder capacity overflow.");
            }
            capacity = next;
        }
        return capacity;
    }
}

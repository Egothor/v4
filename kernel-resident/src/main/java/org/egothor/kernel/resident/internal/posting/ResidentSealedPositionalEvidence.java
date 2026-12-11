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
 * Immutable grouped RAM positional evidence for one sealed resident barrel.
 *
 * <p>The representation is semantic rather than physical. It exposes deterministic
 * {@code FieldTermKey -> localDocId -> positions} grouping for resident build and merge-facing
 * code, while persistent barrels remain free to use separate primary and positional artifacts in
 * later G5 slices.</p>
 */
final class ResidentSealedPositionalEvidence implements ResidentPositionalRecordSource {

    static ResidentSealedPositionalEvidence empty(final int maxDoc) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        return new ResidentSealedPositionalEvidence(
                maxDoc,
                new int[0],
                new long[0],
                new long[0],
                new int[] {0},
                new int[0],
                new int[] {0},
                new int[0],
                new int[0],
                false);
    }

    private final int maxDoc;
    private final int[] fieldIds;
    private final long[] termHashHighs;
    private final long[] termHashLows;
    private final int[] postingGroupStarts;
    private final int[] localDocIds;
    private final int[] positionStarts;
    private final int[] positionCounts;
    private final int[] positions;

    ResidentSealedPositionalEvidence(
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] postingGroupStarts,
            final int[] localDocIds,
            final int[] positionStarts,
            final int[] positionCounts,
            final int[] positions) {
        this(
                maxDoc,
                fieldIds,
                termHashHighs,
                termHashLows,
                postingGroupStarts,
                localDocIds,
                positionStarts,
                positionCounts,
                positions,
                true);
    }

    private ResidentSealedPositionalEvidence(
            final int maxDoc,
            final int[] fieldIds,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int[] postingGroupStarts,
            final int[] localDocIds,
            final int[] positionStarts,
            final int[] positionCounts,
            final int[] positions,
            final boolean copy) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.maxDoc = maxDoc;
        this.fieldIds = ownedOrCopy(fieldIds, "fieldIds", copy);
        this.termHashHighs = ownedOrCopy(termHashHighs, "termHashHighs", copy);
        this.termHashLows = ownedOrCopy(termHashLows, "termHashLows", copy);
        this.postingGroupStarts = ownedOrCopy(postingGroupStarts, "postingGroupStarts", copy);
        this.localDocIds = ownedOrCopy(localDocIds, "localDocIds", copy);
        this.positionStarts = ownedOrCopy(positionStarts, "positionStarts", copy);
        this.positionCounts = ownedOrCopy(positionCounts, "positionCounts", copy);
        this.positions = ownedOrCopy(positions, "positions", copy);
        validate();
    }

    @Override
    public boolean hasPositions() {
        return this.positions.length > 0;
    }

    @Override
    public int positionRecordCount() {
        return this.localDocIds.length;
    }

    @Override
    public int positionValueCount() {
        return this.positions.length;
    }

    @Override
    public int positionCountAt(final int recordIndex) {
        return postingPositionCount(recordIndex);
    }

    @Override
    public int positionAt(final int recordIndex, final int positionIndex) {
        return postingPositionAt(recordIndex, positionIndex);
    }

    int maxDoc() {
        return this.maxDoc;
    }

    int termCount() {
        return this.fieldIds.length;
    }

    int postingGroupCount() {
        return this.localDocIds.length;
    }

    int positionTotal() {
        return this.positions.length;
    }

    int termFieldId(final int termIndex) {
        checkTermIndex(termIndex);
        return this.fieldIds[termIndex];
    }

    long termHashHigh(final int termIndex) {
        checkTermIndex(termIndex);
        return this.termHashHighs[termIndex];
    }

    long termHashLow(final int termIndex) {
        checkTermIndex(termIndex);
        return this.termHashLows[termIndex];
    }

    int postingGroupStart(final int termIndex) {
        checkTermIndex(termIndex);
        return this.postingGroupStarts[termIndex];
    }

    int postingGroupEnd(final int termIndex) {
        checkTermIndex(termIndex);
        return this.postingGroupStarts[termIndex + 1];
    }

    int postingLocalDocId(final int postingGroupIndex) {
        checkPostingGroupIndex(postingGroupIndex);
        return this.localDocIds[postingGroupIndex];
    }

    int postingPositionCount(final int postingGroupIndex) {
        checkPostingGroupIndex(postingGroupIndex);
        return this.positionCounts[postingGroupIndex];
    }

    int postingPositionAt(final int postingGroupIndex, final int positionIndex) {
        checkPostingGroupIndex(postingGroupIndex);
        final int count = this.positionCounts[postingGroupIndex];
        if (positionIndex < 0 || positionIndex >= count) {
            throw new IndexOutOfBoundsException("position index is outside the posting group range: " + positionIndex);
        }
        return this.positions[this.positionStarts[postingGroupIndex] + positionIndex];
    }

    ResidentPositionalPostingCursor cursor(final int fieldId, final long termHashHigh, final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        final int termIndex = lookupTermIndex(fieldId, termHashHigh, termHashLow);
        if (termIndex < 0) {
            return new ResidentPositionalPostingCursor(
                    this.localDocIds,
                    this.positionStarts,
                    this.positionCounts,
                    this.positions,
                    0,
                    0);
        }
        return new ResidentPositionalPostingCursor(
                this.localDocIds,
                this.positionStarts,
                this.positionCounts,
                this.positions,
                this.postingGroupStarts[termIndex],
                this.postingGroupStarts[termIndex + 1]);
    }

    int postingGroupIndex(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int localDocId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (localDocId < 0) {
            throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
        }
        final int termIndex = lookupTermIndex(fieldId, termHashHigh, termHashLow);
        if (termIndex < 0) {
            return -1;
        }
        int low = this.postingGroupStarts[termIndex];
        int high = this.postingGroupStarts[termIndex + 1] - 1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int candidate = this.localDocIds[middle];
            if (candidate < localDocId) {
                low = middle + 1;
            } else if (candidate > localDocId) {
                high = middle - 1;
            } else {
                return middle;
            }
        }
        return -1;
    }

    void copyPostingPositions(
            final int postingGroupIndex,
            final int positionOffset,
            final int[] destination,
            final int destinationOffset,
            final int length) {
        checkPostingGroupIndex(postingGroupIndex);
        Objects.requireNonNull(destination, "destination");
        final int positionCount = this.positionCounts[postingGroupIndex];
        if (positionOffset < 0 || length < 0 || positionOffset > positionCount - length) {
            throw new IndexOutOfBoundsException("Requested position range is outside the posting group.");
        }
        if (destinationOffset < 0 || destinationOffset > destination.length - length) {
            throw new IndexOutOfBoundsException("Destination does not have enough remaining position capacity.");
        }
        System.arraycopy(
                this.positions,
                this.positionStarts[postingGroupIndex] + positionOffset,
                destination,
                destinationOffset,
                length);
    }

    int lookupTermIndex(final int fieldId, final long termHashHigh, final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        int low = 0;
        int high = this.fieldIds.length - 1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int comparison = compareKey(
                    this.fieldIds[middle],
                    this.termHashHighs[middle],
                    this.termHashLows[middle],
                    fieldId,
                    termHashHigh,
                    termHashLow);
            if (comparison < 0) {
                low = middle + 1;
            } else if (comparison > 0) {
                high = middle - 1;
            } else {
                return middle;
            }
        }
        return -1;
    }

    void validateOccurrenceCounts(
            final int[] sourceFieldIds,
            final long[] sourceTermHashHighs,
            final long[] sourceTermHashLows,
            final int[] sourceStarts,
            final int[] sourceLocalDocIds,
            final int[] sourceFrequencies) {
        Objects.requireNonNull(sourceFieldIds, "sourceFieldIds");
        Objects.requireNonNull(sourceTermHashHighs, "sourceTermHashHighs");
        Objects.requireNonNull(sourceTermHashLows, "sourceTermHashLows");
        Objects.requireNonNull(sourceStarts, "sourceStarts");
        Objects.requireNonNull(sourceLocalDocIds, "sourceLocalDocIds");
        Objects.requireNonNull(sourceFrequencies, "sourceFrequencies");
        if (sourceTermHashHighs.length != sourceFieldIds.length
                || sourceTermHashLows.length != sourceFieldIds.length
                || sourceStarts.length != sourceFieldIds.length + 1
                || sourceLocalDocIds.length != sourceFrequencies.length) {
            throw new IllegalArgumentException("Source occurrence-count evidence arrays have mismatched lengths.");
        }
        for (int termIndex = 0; termIndex < this.fieldIds.length; termIndex++) {
            final int sourceTermIndex = lookupSourceTermIndex(
                    sourceFieldIds,
                    sourceTermHashHighs,
                    sourceTermHashLows,
                    this.fieldIds[termIndex],
                    this.termHashHighs[termIndex],
                    this.termHashLows[termIndex]);
            if (sourceTermIndex < 0) {
                throw new IllegalArgumentException(
                        "Positional evidence references a term absent from occurrence-count evidence.");
            }
            validateTermOccurrenceCounts(
                    termIndex,
                    sourceStarts[sourceTermIndex],
                    sourceStarts[sourceTermIndex + 1],
                    sourceLocalDocIds,
                    sourceFrequencies);
        }
    }

    ResidentEncodedPostingIndex.AggregatedPostings applyPositionCounts(
            final ResidentEncodedPostingIndex.AggregatedPostings aggregated,
            final int[] sourceFieldIds,
            final long[] sourceTermHashHighs,
            final long[] sourceTermHashLows,
            final ResidentPositionalFieldSet positionalFields) {
        Objects.requireNonNull(aggregated, "aggregated");
        Objects.requireNonNull(positionalFields, "positionalFields");
        if (!hasPositions()) {
            requireNoMissingPositionalTerms(aggregated, sourceFieldIds, positionalFields);
            return aggregated;
        }
        final int[] frequencies = Arrays.copyOf(aggregated.frequencies(), aggregated.frequencies().length);
        final boolean[] covered = new boolean[frequencies.length];
        for (int termIndex = 0; termIndex < this.fieldIds.length; termIndex++) {
            final int sourceTermIndex = lookupSourceTermIndex(
                    sourceFieldIds,
                    sourceTermHashHighs,
                    sourceTermHashLows,
                    this.fieldIds[termIndex],
                    this.termHashHighs[termIndex],
                    this.termHashLows[termIndex]);
            if (sourceTermIndex < 0) {
                throw new IllegalArgumentException(
                        "Positional evidence references a term absent from posting evidence.");
            }
            applyTermPositionCounts(termIndex, aggregated, sourceTermIndex, frequencies, covered);
        }
        requireAllPositionalPostingsCovered(aggregated, sourceFieldIds, positionalFields, covered);
        return new ResidentEncodedPostingIndex.AggregatedPostings(
                aggregated.starts(),
                aggregated.localDocIds(),
                frequencies,
                aggregated.postingCounts());
    }

    private void applyTermPositionCounts(
            final int termIndex,
            final ResidentEncodedPostingIndex.AggregatedPostings aggregated,
            final int sourceTermIndex,
            final int[] frequencies,
            final boolean[] covered) {
        final int sourceStart = aggregated.starts()[sourceTermIndex];
        final int sourceEnd = aggregated.starts()[sourceTermIndex + 1];
        int sourceIndex = sourceStart;
        final int postingStart = this.postingGroupStarts[termIndex];
        final int postingEnd = this.postingGroupStarts[termIndex + 1];
        for (int postingGroupIndex = postingStart; postingGroupIndex < postingEnd; postingGroupIndex++) {
            final int localDocId = this.localDocIds[postingGroupIndex];
            while (sourceIndex < sourceEnd && aggregated.localDocIds()[sourceIndex] < localDocId) {
                sourceIndex++;
            }
            if (sourceIndex >= sourceEnd || aggregated.localDocIds()[sourceIndex] != localDocId) {
                throw new IllegalArgumentException(
                        "Positional evidence references a localDocId absent from posting evidence.");
            }
            frequencies[sourceIndex] = this.positionCounts[postingGroupIndex];
            covered[sourceIndex] = true;
        }
    }

    private void validateTermOccurrenceCounts(
            final int termIndex,
            final int sourceStart,
            final int sourceEnd,
            final int[] sourceLocalDocIds,
            final int[] sourceFrequencies) {
        int sourceIndex = sourceStart;
        final int postingStart = this.postingGroupStarts[termIndex];
        final int postingEnd = this.postingGroupStarts[termIndex + 1];
        for (int postingGroupIndex = postingStart; postingGroupIndex < postingEnd; postingGroupIndex++) {
            final int localDocId = this.localDocIds[postingGroupIndex];
            while (sourceIndex < sourceEnd && sourceLocalDocIds[sourceIndex] < localDocId) {
                sourceIndex++;
            }
            if (sourceIndex >= sourceEnd || sourceLocalDocIds[sourceIndex] != localDocId) {
                throw new IllegalArgumentException(
                        "Positional evidence references a localDocId absent from occurrence-count evidence.");
            }
            if (sourceFrequencies[sourceIndex] != this.positionCounts[postingGroupIndex]) {
                throw new IllegalArgumentException(
                        "Positional occurrence count does not match unique position count.");
            }
        }
    }

    private static void requireNoMissingPositionalTerms(
            final ResidentEncodedPostingIndex.AggregatedPostings aggregated,
            final int[] sourceFieldIds,
            final ResidentPositionalFieldSet positionalFields) {
        requireAllPositionalPostingsCovered(
                aggregated,
                sourceFieldIds,
                positionalFields,
                new boolean[aggregated.frequencies().length]);
    }

    private static void requireAllPositionalPostingsCovered(
            final ResidentEncodedPostingIndex.AggregatedPostings aggregated,
            final int[] sourceFieldIds,
            final ResidentPositionalFieldSet positionalFields,
            final boolean[] covered) {
        for (int termIndex = 0; termIndex < sourceFieldIds.length; termIndex++) {
            if (!positionalFields.contains(sourceFieldIds[termIndex])) {
                continue;
            }
            final int start = aggregated.starts()[termIndex];
            final int end = aggregated.starts()[termIndex + 1];
            for (int postingIndex = start; postingIndex < end; postingIndex++) {
                if (!covered[postingIndex]) {
                    throw new IllegalArgumentException(
                            "Positional-capable posting evidence is missing sealed positional positions.");
                }
            }
        }
    }

    private void validate() {
        final int termCount = this.fieldIds.length;
        if (this.termHashHighs.length != termCount
                || this.termHashLows.length != termCount
                || this.postingGroupStarts.length != termCount + 1
                || this.localDocIds.length != this.positionCounts.length
                || this.positionStarts.length != this.localDocIds.length + 1
                || this.positionStarts[0] != 0
                || this.positionStarts[this.localDocIds.length] != this.positions.length
                || this.postingGroupStarts[0] != 0
                || this.postingGroupStarts[termCount] != this.localDocIds.length) {
            throw new IllegalArgumentException("Sealed positional evidence arrays have inconsistent lengths.");
        }
        int previousFieldId = Integer.MIN_VALUE;
        long previousHigh = Long.MIN_VALUE;
        long previousLow = Long.MIN_VALUE;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            if (this.fieldIds[termIndex] < 0) {
                throw new IllegalArgumentException("Sealed positional field id must be non-negative.");
            }
            if (termIndex > 0 && compareKey(
                    previousFieldId,
                    previousHigh,
                    previousLow,
                    this.fieldIds[termIndex],
                    this.termHashHighs[termIndex],
                    this.termHashLows[termIndex]) >= 0) {
                throw new IllegalArgumentException("Sealed positional terms must be strictly ordered.");
            }
            if (this.postingGroupStarts[termIndex] >= this.postingGroupStarts[termIndex + 1]) {
                throw new IllegalArgumentException("Sealed positional terms must own at least one posting group.");
            }
            validatePostingGroups(termIndex);
            previousFieldId = this.fieldIds[termIndex];
            previousHigh = this.termHashHighs[termIndex];
            previousLow = this.termHashLows[termIndex];
        }
    }

    private void validatePostingGroups(final int termIndex) {
        int previousLocalDocId = -1;
        final int start = this.postingGroupStarts[termIndex];
        final int end = this.postingGroupStarts[termIndex + 1];
        for (int groupIndex = start; groupIndex < end; groupIndex++) {
            final int localDocId = this.localDocIds[groupIndex];
            if (localDocId < 0 || localDocId >= this.maxDoc || localDocId <= previousLocalDocId) {
                throw new IllegalArgumentException("Sealed positional localDocIds must be strictly increasing.");
            }
            final int positionStart = this.positionStarts[groupIndex];
            final int positionEnd = this.positionStarts[groupIndex + 1];
            final int count = this.positionCounts[groupIndex];
            if (count <= 0 || positionEnd - positionStart != count) {
                throw new IllegalArgumentException("Sealed positional posting group must contain positions.");
            }
            int previousPosition = -1;
            for (int positionIndex = positionStart; positionIndex < positionEnd; positionIndex++) {
                final int position = this.positions[positionIndex];
                if (position < 0 || position <= previousPosition) {
                    throw new IllegalArgumentException("Sealed positions must be strictly increasing.");
                }
                previousPosition = position;
            }
            previousLocalDocId = localDocId;
        }
    }

    private void checkTermIndex(final int termIndex) {
        if (termIndex < 0 || termIndex >= this.fieldIds.length) {
            throw new IndexOutOfBoundsException("termIndex is outside the sealed positional term range: " + termIndex);
        }
    }

    private void checkPostingGroupIndex(final int postingGroupIndex) {
        if (postingGroupIndex < 0 || postingGroupIndex >= this.localDocIds.length) {
            throw new IndexOutOfBoundsException(
                    "postingGroupIndex is outside the sealed positional group range: " + postingGroupIndex);
        }
    }

    private static int lookupSourceTermIndex(
            final int[] sourceFieldIds,
            final long[] sourceTermHashHighs,
            final long[] sourceTermHashLows,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        int low = 0;
        int high = sourceFieldIds.length - 1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int comparison = compareKey(
                    sourceFieldIds[middle],
                    sourceTermHashHighs[middle],
                    sourceTermHashLows[middle],
                    fieldId,
                    termHashHigh,
                    termHashLow);
            if (comparison < 0) {
                low = middle + 1;
            } else if (comparison > 0) {
                high = middle - 1;
            } else {
                return middle;
            }
        }
        return -1;
    }

    static int compareKey(
            final int leftFieldId,
            final long leftHigh,
            final long leftLow,
            final int rightFieldId,
            final long rightHigh,
            final long rightLow) {
        if (leftFieldId != rightFieldId) {
            return Integer.compare(leftFieldId, rightFieldId);
        }
        if (leftHigh != rightHigh) {
            return Long.compare(leftHigh, rightHigh);
        }
        return Long.compare(leftLow, rightLow);
    }

    private static int[] ownedOrCopy(final int[] values, final String name, final boolean copy) {
        Objects.requireNonNull(values, name);
        return copy ? Arrays.copyOf(values, values.length) : values;
    }

    private static long[] ownedOrCopy(final long[] values, final String name, final boolean copy) {
        Objects.requireNonNull(values, name);
        return copy ? Arrays.copyOf(values, values.length) : values;
    }
}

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
 * Builds an encoded posting index from sorted resident posting evidence.
 *
 * <p>Input must be ordered by {@code FieldTermKey} using resident signed hash ordering and by
 * strictly increasing target {@code localDocId} inside each term. The builder owns its primitive
 * buffers and does not expose mutable internal arrays.</p>
 */
final class ResidentSortedPostingEvidenceBuilder {

    private static final int INITIAL_TERM_CAPACITY = 8;
    private static final int INITIAL_POSTING_CAPACITY = 32;

    private final int pageTargetBytes;
    private final int maxDoc;
    private int[] fieldIds;
    private long[] termHashHighs;
    private long[] termHashLows;
    private int[] starts;
    private int[] localDocIds;
    private int[] frequencies;
    private int termCount;
    private int postingCount;
    private boolean termOpen;
    private int currentTermStart;
    private int previousLocalDocId;
    private int previousFieldId;
    private long previousTermHashHigh;
    private long previousTermHashLow;

    /**
     * Creates a builder with default internal capacities.
     *
     * @param pageTargetBytes target logical page size in bytes for layout planning
     * @param maxDoc expected target local-document count
     */
    ResidentSortedPostingEvidenceBuilder(final int pageTargetBytes, final int maxDoc) {
        this(pageTargetBytes, maxDoc, INITIAL_TERM_CAPACITY, INITIAL_POSTING_CAPACITY);
    }

    /**
     * Creates a builder with explicit capacity hints for terms and postings.
     *
     * @param pageTargetBytes target logical page size in bytes for layout planning
     * @param maxDoc expected target local-document count
     * @param estimatedTerms estimated number of terms to reserve
     * @param estimatedPostings estimated number of postings to reserve
     */
    ResidentSortedPostingEvidenceBuilder(
            final int pageTargetBytes,
            final int maxDoc,
            final int estimatedTerms,
            final int estimatedPostings) {
        this.pageTargetBytes = ResidentMinimalPostingLayoutPlanner.validatePageTargetBytes(pageTargetBytes);
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (estimatedTerms < 0 || estimatedPostings < 0) {
            throw new IllegalArgumentException("Estimated builder capacities must be non-negative.");
        }
        final int termCapacity = Math.max(estimatedTerms, INITIAL_TERM_CAPACITY);
        final int postingCapacity = Math.max(estimatedPostings, INITIAL_POSTING_CAPACITY);
        this.maxDoc = maxDoc;
        this.fieldIds = new int[termCapacity];
        this.termHashHighs = new long[termCapacity];
        this.termHashLows = new long[termCapacity];
        this.starts = new int[termCapacity + 1];
        this.localDocIds = new int[postingCapacity];
        this.frequencies = new int[postingCapacity];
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
        if (this.termCount > 0 && compareKey(
                this.previousFieldId,
                this.previousTermHashHigh,
                this.previousTermHashLow,
                fieldId,
                termHashHigh,
                termHashLow) >= 0) {
            throw new IllegalArgumentException("Terms must be appended in strictly increasing FieldTermKey order.");
        }
        ensureTermCapacity(this.termCount + 1);
        this.starts[this.termCount] = this.postingCount;
        this.fieldIds[this.termCount] = fieldId;
        this.termHashHighs[this.termCount] = termHashHigh;
        this.termHashLows[this.termCount] = termHashLow;
        this.termCount++;
        this.termOpen = true;
        this.currentTermStart = this.postingCount;
        this.previousLocalDocId = -1;
        this.previousFieldId = fieldId;
        this.previousTermHashHigh = termHashHigh;
        this.previousTermHashLow = termHashLow;
    }

    void appendPosting(final int localDocId, final int frequency) {
        if (!this.termOpen) {
            throw new IllegalStateException("A term must be started before appending postings.");
        }
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the target document range: " + localDocId);
        }
        if (localDocId <= this.previousLocalDocId) {
            throw new IllegalArgumentException("Postings must be appended in strictly increasing localDocId order.");
        }
        if (frequency <= 0) {
            throw new IllegalArgumentException("frequency must be positive: " + frequency);
        }
        ensurePostingCapacity(this.postingCount + 1);
        this.localDocIds[this.postingCount] = localDocId;
        this.frequencies[this.postingCount] = frequency;
        this.postingCount++;
        this.previousLocalDocId = localDocId;
    }

    ResidentEncodedPostingIndex build() {
        return build(ResidentCanonicalTermEvidence.EMPTY);
    }

    ResidentEncodedPostingIndex build(final ResidentCanonicalTermEvidence canonicalTermEvidence) {
        return build(canonicalTermEvidence, ResidentSealedPositionalEvidence.empty(this.maxDoc));
    }

    ResidentEncodedPostingIndex build(
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentSealedPositionalEvidence positionalEvidence) {
        closeCurrentTerm();
        this.starts[this.termCount] = this.postingCount;
        return ResidentEncodedPostingIndex.fromSortedEvidence(
                this.pageTargetBytes,
                this.maxDoc,
                Arrays.copyOf(this.fieldIds, this.termCount),
                Arrays.copyOf(this.termHashHighs, this.termCount),
                Arrays.copyOf(this.termHashLows, this.termCount),
                Arrays.copyOf(this.starts, this.termCount + 1),
                Arrays.copyOf(this.localDocIds, this.postingCount),
                Arrays.copyOf(this.frequencies, this.postingCount),
                canonicalTermEvidence,
                positionalEvidence);
    }

    private void closeCurrentTerm() {
        if (!this.termOpen) {
            return;
        }
        if (this.postingCount == this.currentTermStart) {
            throw new IllegalStateException("A sorted evidence term must contain at least one posting.");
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
        this.starts = Arrays.copyOf(this.starts, capacity + 1);
    }

    private void ensurePostingCapacity(final int required) {
        if (required <= this.localDocIds.length) {
            return;
        }
        final int capacity = grow(this.localDocIds.length, required);
        this.localDocIds = Arrays.copyOf(this.localDocIds, capacity);
        this.frequencies = Arrays.copyOf(this.frequencies, capacity);
    }

    private static int grow(final int current, final int required) {
        int capacity = current;
        while (capacity < required) {
            final int next = capacity + Math.max(capacity >>> 1, 1);
            if (next <= capacity) {
                throw new IllegalStateException("Sorted posting evidence builder capacity overflow.");
            }
            capacity = next;
        }
        return capacity;
    }

    private static int compareKey(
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
}

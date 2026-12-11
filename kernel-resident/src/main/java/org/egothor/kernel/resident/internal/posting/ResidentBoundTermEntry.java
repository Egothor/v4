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

import java.util.Objects;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.query.SkipUsagePolicy;
import org.egothor.kernel.query.execution.ExecutionPostingCursor;
import org.egothor.kernel.query.execution.ExecutionTermEntry;

/**
 * Resident term entry bound to one immutable posting-index row.
 *
 * <p>The row index is resident-internal, barrel-local, and derived from the authoritative sorted
 * {@code FieldTermKey} table. It is intentionally not exposed as a stable public term identity.</p>
 */
public final class ResidentBoundTermEntry implements ExecutionTermEntry {

    private final ResidentEncodedPostingIndex postingIndex;
    private final int fieldId;
    private final long termHashHigh;
    private final long termHashLow;
    private final int termIndex;
    private final int postingCount;
    private final int firstSliceIndex;
    private final int sliceCount;
    private final boolean fullHashBinding;
    private final SkipUsagePolicy skipUsagePolicy;

    ResidentBoundTermEntry(
            final ResidentEncodedPostingIndex postingIndex,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int termIndex,
            final int postingCount) {
        this(
                postingIndex,
                fieldId,
                termHashHigh,
                termHashLow,
                termIndex,
                postingCount,
                firstSliceIndex(postingIndex, termIndex),
                sliceCount(postingIndex, termIndex),
                false,
                SkipUsagePolicy.ENABLED_AUTO);
    }

    ResidentBoundTermEntry(
            final ResidentEncodedPostingIndex postingIndex,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int termIndex,
            final int postingCount,
            final SkipUsagePolicy skipUsagePolicy) {
        this(
                postingIndex,
                fieldId,
                termHashHigh,
                termHashLow,
                termIndex,
                postingCount,
                firstSliceIndex(postingIndex, termIndex),
                sliceCount(postingIndex, termIndex),
                false,
                skipUsagePolicy);
    }

    ResidentBoundTermEntry(
            final ResidentEncodedPostingIndex postingIndex,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int termIndex,
            final int postingCount,
            final int firstSliceIndex,
            final int sliceCount,
            final boolean fullHashBinding,
            final SkipUsagePolicy skipUsagePolicy) {
        this.postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (termIndex < -1) {
            throw new IllegalArgumentException("termIndex must be -1 or non-negative: " + termIndex);
        }
        if (postingCount < 0) {
            throw new IllegalArgumentException("postingCount must be non-negative: " + postingCount);
        }
        if (termIndex < 0) {
            if (firstSliceIndex != -1 || sliceCount != 0 || postingCount != 0 || fullHashBinding) {
                throw new IllegalArgumentException("Absent term entries must not carry posting metadata.");
            }
        } else if (postingCount > 0 && (firstSliceIndex < 0 || sliceCount <= 0)) {
            throw new IllegalArgumentException("Present term entries must carry a non-empty posting span.");
        }
        this.fieldId = fieldId;
        this.termHashHigh = termHashHigh;
        this.termHashLow = termHashLow;
        this.termIndex = termIndex;
        this.postingCount = postingCount;
        this.firstSliceIndex = firstSliceIndex;
        this.sliceCount = sliceCount;
        this.fullHashBinding = fullHashBinding;
        this.skipUsagePolicy = Objects.requireNonNull(skipUsagePolicy, "skipUsagePolicy");
    }

    private static int firstSliceIndex(final ResidentEncodedPostingIndex postingIndex, final int termIndex) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        if (termIndex < 0) {
            return -1;
        }
        return postingIndex.firstSliceIndexAtTermIndex(termIndex);
    }

    private static int sliceCount(final ResidentEncodedPostingIndex postingIndex, final int termIndex) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        if (termIndex < 0) {
            return 0;
        }
        return postingIndex.sliceCountAtTermIndex(termIndex);
    }

    /**
     * Returns an absent bound entry.
     *
     * @param postingIndex owning posting index
     * @param fieldId field identifier
     * @param termHashHigh high term hash bits
     * @param termHashLow low term hash bits
     * @return absent resident entry
     */
    static ResidentBoundTermEntry absent(
            final ResidentEncodedPostingIndex postingIndex,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        return absent(postingIndex, fieldId, termHashHigh, termHashLow, SkipUsagePolicy.ENABLED_AUTO);
    }

    static ResidentBoundTermEntry absent(
            final ResidentEncodedPostingIndex postingIndex,
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final SkipUsagePolicy skipUsagePolicy) {
        return new ResidentBoundTermEntry(postingIndex, fieldId, termHashHigh, termHashLow, -1, 0, skipUsagePolicy);
    }

    @Override
    public int fieldId() {
        return this.fieldId;
    }

    @Override
    public long termHashHigh() {
        return this.termHashHigh;
    }

    @Override
    public long termHashLow() {
        return this.termHashLow;
    }

    @Override
    public boolean present() {
        return this.termIndex >= 0 && this.postingCount > 0;
    }

    @Override
    public long termDocumentFrequency() {
        return this.postingCount;
    }

    @Override
    public ExecutionPostingCursor openCursor() {
        if (!present()) {
            return this.postingIndex.emptyExecutionCursor();
        }
        return this.postingIndex.executionCursorForBoundTerm(
                this.termIndex,
                this.postingCount,
                this.firstSliceIndex,
                this.sliceCount,
                this.skipUsagePolicy);
    }

    /**
     * Resets a resident reusable posting cursor to this entry.
     *
     * @param cursor reusable cursor created by the owning posting index
     * @return {@code true} when the cursor was bound to a non-empty posting list
     */
    public boolean resetCursor(final PostingCursor cursor) {
        Objects.requireNonNull(cursor, "cursor");
        if (!present()) {
            this.postingIndex.resetReusableCursorToExhausted(cursor);
            return false;
        }
        this.postingIndex.resetCursorToBoundTerm(
                cursor,
                this.termIndex,
                this.postingCount,
                this.firstSliceIndex,
                this.sliceCount);
        return true;
    }

    int termIndexForTesting() {
        return this.termIndex;
    }

    boolean fullHashBindingForTesting() {
        return this.fullHashBinding;
    }

    int firstSliceIndexForTesting() {
        return this.firstSliceIndex;
    }

    int sliceCountForTesting() {
        return this.sliceCount;
    }
}

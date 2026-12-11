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
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.ingest.ResidentBarrel;

/**
 * In-memory intermediate posting index for raw barrel evidence.
 *
 * <p>This structure sorts and groups barrel occurrence vectors by term ordinal and materializes two
 * compact arrays: start offsets and posting streams. It is a non-persistent, transient helper used
 * by the encoding pipeline.</p>
 */
final class ResidentPostingIndex {

    private static final long LOW_MASK = 0xffff_ffffL;

    private final int[] starts;
    private final int[] localDocIds;
    private final int[] frequencies;

    /**
     * Constructs the immutable raw posting index with pre-sorted term spans.
     *
     * <p>Callers must provide arrays that are already aligned as term start markers followed by posting
     * triples; callers are responsible for ensuring terms and arrays are length-consistent.</p>
     *
     * @param starts prefix-sum start offsets for each term, length {@code termCount + 1}
     * @param localDocIds local document identifiers for all postings, grouped by term
     * @param frequencies posting frequencies aligned to {@code localDocIds}
     */
    private ResidentPostingIndex(final int[] starts, final int[] localDocIds, final int[] frequencies) {
        this.starts = starts;
        this.localDocIds = localDocIds;
        this.frequencies = frequencies;
    }

    /**
     * Builds an immutable posting index from raw barrel occurrences.
     *
     * <p>Occurrences are packed into a single long key, sorted once, then expanded into term-aligned
     * starts and posting arrays; repeated (term, doc) pairs collapse into positive frequencies.</p>
     *
     * @param barrel immutable barrel evidence source
     * @return resident posting index
     */
    static ResidentPostingIndex build(final ResidentBarrel barrel) {
        final int termCount = barrel.uniqueTermCount();
        final int occurrenceCount = barrel.occurrenceCount();
        final int[] starts = new int[termCount + 1];
        if (occurrenceCount == 0) {
            return new ResidentPostingIndex(starts, new int[0], new int[0]);
        }

        final long[] termDocPairs = new long[occurrenceCount];
        for (int index = 0; index < occurrenceCount; index++) {
            final int termOrdinal = barrel.occurrenceTermOrdinalAt(index);
            final int localDocId = barrel.occurrenceLocalDocIdAt(index);
            if (termOrdinal < 0 || termOrdinal >= termCount) {
                throw new IllegalArgumentException("Resident occurrence references an invalid term ordinal.");
            }
            if (localDocId < 0 || localDocId >= barrel.localDocumentCount()) {
                throw new IllegalArgumentException("Resident occurrence references an invalid local document id.");
            }
            termDocPairs[index] = pack(termOrdinal, localDocId);
        }
        Arrays.sort(termDocPairs);

        final int[] counts = new int[termCount];
        int postingCount = 0;
        int index = 0;
        while (index < occurrenceCount) {
            final long pair = termDocPairs[index];
            counts[term(pair)]++;
            postingCount++;
            index++;
            while (index < occurrenceCount && termDocPairs[index] == pair) {
                index++;
            }
        }

        int running = 0;
        for (int term = 0; term < termCount; term++) {
            starts[term] = running;
            running += counts[term];
        }
        starts[termCount] = running;

        final int[] localDocIds = new int[postingCount];
        final int[] frequencies = new int[postingCount];
        final int[] next = Arrays.copyOf(starts, starts.length);
        index = 0;
        while (index < occurrenceCount) {
            final long pair = termDocPairs[index];
            final int termOrdinal = term(pair);
            final int destination = next[termOrdinal];
            next[termOrdinal] = destination + 1;
            localDocIds[destination] = localDoc(pair);
            int frequency = 1;
            index++;
            while (index < occurrenceCount && termDocPairs[index] == pair) {
                frequency++;
                index++;
            }
            frequencies[destination] = frequency;
        }

        return new ResidentPostingIndex(starts, localDocIds, frequencies);
    }

    /**
     * Opens a cursor over postings for a specific term ordinal.
     *
     * @param termOrdinal non-negative term ordinal
     * @return posting cursor for matching occurrences, or empty cursor if absent
     */
    PostingCursor cursor(final int termOrdinal) {
        if (termOrdinal < 0 || termOrdinal + 1 >= this.starts.length) {
            return PostingCursor.empty();
        }
        final int start = this.starts[termOrdinal];
        final int end = this.starts[termOrdinal + 1];
        if (start == end) {
            return PostingCursor.empty();
        }
        return new ResidentPostingCursor(this.localDocIds, this.frequencies, start, end);
    }

    /**
     * Returns posting cardinality for a term ordinal without allocating.
     *
     * @param termOrdinal non-negative term ordinal
     * @return posting count for term, or zero when absent
     */
    int postingCount(final int termOrdinal) {
        if (termOrdinal < 0 || termOrdinal + 1 >= this.starts.length) {
            return 0;
        }
        return this.starts[termOrdinal + 1] - this.starts[termOrdinal];
    }

    private static long pack(final int termOrdinal, final int localDocId) {
        return ((long) termOrdinal << 32) | ((long) localDocId & LOW_MASK);
    }

    private static int term(final long pair) {
        return (int) (pair >>> 32);
    }

    private static int localDoc(final long pair) {
        return (int) (pair & LOW_MASK);
    }
}

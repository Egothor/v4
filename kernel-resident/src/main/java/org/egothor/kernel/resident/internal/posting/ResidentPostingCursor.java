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

/**
 * Heap-free posting cursor over parallel primitive doc-id and frequency arrays.
 *
 * <p>The cursor is stateful and monotonic: repeated decode calls advance through the backing arrays
 * until slice end and then return zero.</p>
 */
final class ResidentPostingCursor implements PostingCursor {

    private final int[] localDocIds;
    private final int[] frequencies;
    private final int end;
    private int index;

    /**
     * Creates a cursor over an immutable posting span in primitive arrays.
     *
     * <p>The span is validated against array bounds and remains mutable only through cursor advancement.</p>
     *
     * @param localDocIds source local document identifiers, owned by caller and treated as immutable
     * @param frequencies source posting frequencies, owned by caller and treated as immutable
     * @param start inclusive start index for this posting list
     * @param end exclusive end index for this posting list
     */
    ResidentPostingCursor(final int[] localDocIds, final int[] frequencies, final int start, final int end) {
        this.localDocIds = Objects.requireNonNull(localDocIds, "localDocIds");
        this.frequencies = Objects.requireNonNull(frequencies, "frequencies");
        if (start < 0 || end < start || end > localDocIds.length || end > frequencies.length) {
            throw new IllegalArgumentException("Posting cursor slice is outside the backing arrays.");
        }
        this.index = start;
        this.end = end;
    }

    /**
     * Decodes up to {@code min(localDocIdsOut.length, frequenciesOut.length)} postings.
     *
     * <p>The arrays must be same length, and output buffers must be reusable across calls.
     * Reaching array bounds shortens output and advances the cursor.</p>
     */
    @Override
    public int decodeNext(final int[] localDocIdsOut, final int[] frequenciesOut) {
        Objects.requireNonNull(localDocIdsOut, "localDocIdsOut");
        Objects.requireNonNull(frequenciesOut, "frequenciesOut");
        if (localDocIdsOut.length != frequenciesOut.length) {
            throw new IllegalArgumentException("Output buffers must have identical lengths.");
        }
        if (this.index >= this.end) {
            return 0;
        }
        if (localDocIdsOut.length == 0) {
            throw new IllegalArgumentException("Output buffers must have positive length while the cursor is not exhausted.");
        }
        final int count = Math.min(localDocIdsOut.length, this.end - this.index);
        System.arraycopy(this.localDocIds, this.index, localDocIdsOut, 0, count);
        System.arraycopy(this.frequencies, this.index, frequenciesOut, 0, count);
        this.index += count;
        return count;
    }
}

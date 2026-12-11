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

/**
 * Reusable cursor over validated primitive posting evidence arrays.
 */
final class ResidentArrayPostingCursor implements ResidentReusablePostingCursor {

    private final int[] localDocIds;
    private final int[] frequencies;
    private int index;
    private int endExclusive;

    ResidentArrayPostingCursor(final int[] localDocIds, final int[] frequencies) {
        this.localDocIds = Objects.requireNonNull(localDocIds, "localDocIds");
        this.frequencies = Objects.requireNonNull(frequencies, "frequencies");
        if (localDocIds.length != frequencies.length) {
            throw new IllegalArgumentException("Posting evidence arrays must have identical lengths.");
        }
        resetExhausted();
    }

    ResidentArrayPostingCursor(
            final int[] localDocIds,
            final int[] frequencies,
            final int startInclusive,
            final int postingCount) {
        this(localDocIds, frequencies);
        reset(startInclusive, postingCount);
    }

    void reset(final int startInclusive, final int postingCount) {
        if (startInclusive < 0 || postingCount <= 0 || startInclusive > this.localDocIds.length - postingCount) {
            throw new IllegalArgumentException("Posting evidence cursor range is outside the validated arrays.");
        }
        this.index = startInclusive;
        this.endExclusive = Math.addExact(startInclusive, postingCount);
    }

    void resetExhausted() {
        this.index = 0;
        this.endExclusive = 0;
    }

    @Override
    public int decodeNext(final int[] localDocIdsOut, final int[] frequenciesOut) {
        Objects.requireNonNull(localDocIdsOut, "localDocIdsOut");
        Objects.requireNonNull(frequenciesOut, "frequenciesOut");
        if (localDocIdsOut.length != frequenciesOut.length) {
            throw new IllegalArgumentException("Output buffers must have identical lengths.");
        }
        if (this.index >= this.endExclusive) {
            return 0;
        }
        if (localDocIdsOut.length == 0) {
            throw new IllegalArgumentException("Output buffers must have positive length while the cursor is not exhausted.");
        }
        final int available = this.endExclusive - this.index;
        final int decoded = Math.min(available, localDocIdsOut.length);
        for (int offset = 0; offset < decoded; offset++) {
            final int sourceIndex = this.index + offset;
            localDocIdsOut[offset] = this.localDocIds[sourceIndex];
            frequenciesOut[offset] = this.frequencies[sourceIndex];
        }
        this.index += decoded;
        return decoded;
    }
}

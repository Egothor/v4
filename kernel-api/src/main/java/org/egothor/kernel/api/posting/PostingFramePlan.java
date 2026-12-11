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

package org.egothor.kernel.api.posting;

import java.util.Objects;

/**
 * Declares a planned codec frame inside a byte-oriented posting page.
 *
 * <p>A frame belongs to exactly one term and must not cross a posting-page boundary. The record is
 * immutable and thread-safe. It is a control-plane planning descriptor, not a decoder cursor.
 *
 * @param pageIndex zero-based posting page index containing this frame
 * @param firstLocalDocId first local document identifier represented by the frame
 * @param lastLocalDocId last local document identifier represented by the frame
 * @param postingCount number of postings represented by the frame
 * @param estimatedPayloadBytes estimated encoded payload bytes for this frame
 * @param codecKind selected codec family for the frame
 */
public record PostingFramePlan(int pageIndex, int firstLocalDocId, int lastLocalDocId, int postingCount,
                               int estimatedPayloadBytes, PostingCodecKind codecKind) {

    /**
     * Creates a validated frame-level layout decision.
     */
    public PostingFramePlan {
        if (pageIndex < 0) {
            throw new IllegalArgumentException("pageIndex must be non-negative: " + pageIndex);
        }
        if (firstLocalDocId < 0) {
            throw new IllegalArgumentException("firstLocalDocId must be non-negative: " + firstLocalDocId);
        }
        if (lastLocalDocId < firstLocalDocId) {
            throw new IllegalArgumentException("lastLocalDocId must be greater than or equal to firstLocalDocId.");
        }
        if (postingCount <= 0) {
            throw new IllegalArgumentException("postingCount must be positive: " + postingCount);
        }
        if (estimatedPayloadBytes < 0) {
            throw new IllegalArgumentException("estimatedPayloadBytes must be non-negative: " + estimatedPayloadBytes);
        }
        codecKind = Objects.requireNonNull(codecKind, "codecKind");
    }

    /**
     * Returns the inclusive local document id span covered by this frame.
     *
     * @return positive inclusive document span
     * @throws ArithmeticException if the span exceeds {@link Integer#MAX_VALUE}
     */
    public int docSpan() {
        return Math.addExact(Math.subtractExact(lastLocalDocId, firstLocalDocId), 1);
    }
}

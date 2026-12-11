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

/**
 * Buffer-oriented decoder cursor for posting evidence.
 *
 * <p>The caller owns output buffers and controls batch size. This contract avoids per-posting
 * object allocation and allows scalar and vector scoring kernels to consume primitive arrays
 * directly. Implementations must decode only barrel-local document identifiers.
 *
 * <p><strong>Thread safety:</strong> cursors are stateful and are not required to be thread-safe.
 * A cursor should be consumed by one thread unless a concrete implementation explicitly documents
 * stronger guarantees.
 */
public interface PostingCursor {

    /**
     * Returns a singleton empty cursor.
     *
     * <p>The empty cursor performs no I/O and always returns {@code 0}. It is immutable and
     * thread-safe, but callers should not synchronize on it or rely on object identity.
     *
     * @return non-null empty posting cursor
     */
    static PostingCursor empty() {
        return EmptyPostingCursor.INSTANCE;
    }

    /**
     * Decodes the next batch of posting evidence.
     *
     * <p>The number of valid output records is the returned value. Implementations must not write
     * past {@code min(localDocIdsOut.length, frequenciesOut.length)}. A return value of {@code 0}
     * means that the cursor is exhausted; subsequent calls must continue to return {@code 0} unless
     * the implementation documents an explicit reset capability outside this interface.
     *
     * @param localDocIdsOut destination buffer for decoded local document identifiers
     * @param frequenciesOut destination buffer for decoded frequencies aligned by index with
     *        {@code localDocIdsOut}
     * @return number of decoded postings in this batch, or {@code 0} when the cursor is exhausted
     * @throws NullPointerException if either output buffer is {@code null}
     * @throws IllegalArgumentException if the buffers have different lengths and the implementation
     *         requires equal-length score-ready batches
     */
    int decodeNext(int[] localDocIdsOut, int[] frequenciesOut);
}

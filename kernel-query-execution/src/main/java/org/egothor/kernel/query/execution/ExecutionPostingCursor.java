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

package org.egothor.kernel.query.execution;

/**
 * Stateful primitive cursor over one exact posting list in a single execution barrel.
 *
 * <p>This interface is a provisional Gamma G7 execution port. It is intended for Boolean
 * navigation and later scoring loops that must advance over postings without allocating heap
 * objects per posting or per hit. Implementations are mutable, single-consumer cursors. Unless an
 * implementation explicitly documents stronger guarantees, instances are not thread-safe and must
 * not be shared between concurrent consumers.</p>
 *
 * <p>Cursor exhaustion is a normal control-flow state. Implementations must return
 * {@link #NO_MORE_DOCS} from {@link #next()} or {@link #advanceTo(int)} when no matching posting
 * remains, and must not throw exceptions for normal end-of-list traversal.</p>
 */
public interface ExecutionPostingCursor {

    /**
     * Sentinel returned when a cursor has no current posting or has reached exhaustion.
     */
    int NO_MORE_DOCS = -1;

    /**
     * Advances the cursor to the next posting.
     *
     * @return the current local document id after advancement, or {@link #NO_MORE_DOCS} when the
     *         cursor is exhausted
     * @throws IllegalStateException if the backing posting evidence is malformed
     */
    int next();

    /**
     * Advances the cursor to the first posting with a local document id greater than or equal to
     * {@code targetLocalDocId}.
     *
     * <p>If the cursor is already positioned at a local document id greater than or equal to the
     * target, the cursor must remain at that posting. The method must never move backward.</p>
     *
     * @param targetLocalDocId non-negative target local document id
     * @return the current local document id after advancement, or {@link #NO_MORE_DOCS} when the
     *         cursor is exhausted
     * @throws IllegalArgumentException if {@code targetLocalDocId} is negative
     * @throws IllegalStateException if the backing posting evidence is malformed
     */
    int advanceTo(int targetLocalDocId);

    /**
     * Returns the current local document id.
     *
     * @return current local document id, or {@link #NO_MORE_DOCS} when the cursor is not positioned
     *         on a posting
     */
    int localDocId();

    /**
     * Returns the occurrence frequency associated with the current posting.
     *
     * @return positive frequency for a positioned cursor, or {@code 0} when the cursor is not
     *         positioned on a posting
     */
    int frequency();

    /**
     * Reports whether the cursor has reached end-of-list.
     *
     * @return {@code true} when no further posting can be produced
     */
    boolean exhausted();
}

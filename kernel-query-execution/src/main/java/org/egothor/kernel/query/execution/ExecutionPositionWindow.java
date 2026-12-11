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

import java.util.Objects;

/**
 * Caller-owned primitive window over one candidate's sorted positions.
 *
 * <p>The window is a mutable Gamma G8 provisional data-plane object. Phrase/proximity
 * verifiers fill it through {@link ExecutionPositionCursor} after a posting candidate is already
 * known. The caller owns the instance and the backing {@code int[]} buffer. Storage adapters may
 * write into that buffer while filling a window, but they must not retain it after the cursor call
 * returns.</p>
 *
 * <p>The backing array contains raw positions. A constant shift is carried separately so phrase
 * comparison code can compare transformed streams without rewriting the raw values. Instances are
 * not thread-safe and are intended for reuse by one query execution worker or phrase slot.</p>
 */
public final class ExecutionPositionWindow {

    private final int[] positions;
    private int count;
    private int shift;
    private int totalPositionCount;
    private int decodedPositionCount;
    private boolean exhausted = true;

    /**
     * Creates a reusable position window over a caller-owned primitive buffer.
     *
     * @param positions caller-owned raw-position buffer
     * @throws NullPointerException if {@code positions} is {@code null}
     * @throws IllegalArgumentException if {@code positions} has zero length
     */
    public ExecutionPositionWindow(final int[] positions) {
        this.positions = Objects.requireNonNull(positions, "positions");
        if (positions.length == 0) {
            throw new IllegalArgumentException("Position window buffer must have positive length.");
        }
    }

    /**
     * Returns the caller-owned raw-position buffer.
     *
     * <p>The returned array is intentionally mutable because it is the caller's work buffer. It is
     * not resident storage and must not be retained by an adapter after a fill operation returns.</p>
     *
     * @return mutable caller-owned primitive raw-position buffer
     */
    @SuppressWarnings("PMD.MethodReturnsInternalArray")
    public int[] positions() {
        return this.positions;
    }

    /**
     * Returns the number of valid positions currently stored in {@link #positions()}.
     *
     * @return current valid entry count
     */
    public int count() {
        return this.count;
    }

    /**
     * Returns the constant transformed-position shift for this window.
     *
     * @return transform shift applied by {@link #transformedPositionAt(int)}
     */
    public int shift() {
        return this.shift;
    }

    /**
     * Returns the total number of positions declared by the current record.
     *
     * @return non-negative total position count
     */
    public int totalPositionCount() {
        return this.totalPositionCount;
    }

    /**
     * Returns the number of positions decoded from the current record so far.
     *
     * @return non-negative decoded position count
     */
    public int decodedPositionCount() {
        return this.decodedPositionCount;
    }

    /**
     * Reports whether the cursor has reached the end of the current candidate record.
     *
     * @return {@code true} when no further refill can produce positions
     */
    public boolean exhausted() {
        return this.exhausted;
    }

    /**
     * Returns one raw position from the current window.
     *
     * @param index window-relative index
     * @return raw position at {@code index}
     * @throws IndexOutOfBoundsException if {@code index} is outside the valid window range
     */
    public int rawPositionAt(final int index) {
        validateIndex(index);
        return this.positions[index];
    }

    /**
     * Returns one shifted position from the current window.
     *
     * @param index window-relative index
     * @return {@code rawPositionAt(index) + shift()}
     * @throws IllegalStateException if the transformed value is outside the Java {@code int} range
     * @throws IndexOutOfBoundsException if {@code index} is outside the valid window range
     */
    public int transformedPositionAt(final int index) {
        validateIndex(index);
        final long transformed = (long) this.positions[index] + (long) this.shift;
        if (transformed < Integer.MIN_VALUE || transformed > Integer.MAX_VALUE) {
            throw new IllegalStateException("Transformed position is outside the Java int range.");
        }
        return (int) transformed;
    }

    /**
     * Replaces this window's visible state after a cursor refill.
     *
     * <p>Storage adapters call this method after writing sorted raw positions into the backing
     * array. The raw positions visible in {@code [0, newCount)} must be in ascending order, and
     * applying {@code newShift} to those positions must preserve the monotonic order used by phrase
     * and proximity comparison. {@code newDecodedPositionCount} is the cumulative number of
     * positions decoded from the current candidate record after the refill, not merely the number
     * written by this call. {@code newExhausted} indicates that no later refill can expose another
     * position for the same reset candidate; cursor implementations should make their
     * {@link ExecutionPositionCursor#status()} consistent with that state.</p>
     *
     * @param newCount number of valid raw positions in the backing buffer
     * @param newShift constant transform shift
     * @param newTotalPositionCount total positions declared by the current record
     * @param newDecodedPositionCount positions decoded through this refill
     * @param newExhausted whether a later refill can no longer expose positions in this record
     * @throws IllegalArgumentException if the supplied counts are inconsistent with the buffer
     */
    public void replaceState(
            final int newCount,
            final int newShift,
            final int newTotalPositionCount,
            final int newDecodedPositionCount,
            final boolean newExhausted) {
        if (newCount < 0 || newCount > this.positions.length) {
            throw new IllegalArgumentException("Position window count is outside the buffer capacity: " + newCount);
        }
        if (newTotalPositionCount < 0) {
            throw new IllegalArgumentException("Total position count must be non-negative: " + newTotalPositionCount);
        }
        if (newDecodedPositionCount < newCount || newDecodedPositionCount > newTotalPositionCount) {
            throw new IllegalArgumentException(
                    "Decoded position count is inconsistent with the current window: " + newDecodedPositionCount);
        }
        this.count = newCount;
        this.shift = newShift;
        this.totalPositionCount = newTotalPositionCount;
        this.decodedPositionCount = newDecodedPositionCount;
        this.exhausted = newExhausted;
    }

    private void validateIndex(final int index) {
        if (index < 0 || index >= this.count) {
            throw new IndexOutOfBoundsException("Position window index is outside the valid range: " + index);
        }
    }
}

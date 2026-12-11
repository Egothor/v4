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
 * Caller-owned primitive window over one G5 position record.
 *
 * <p>The window exposes a reusable {@code int[]} buffer so future phrase/proximity evaluators can
 * run tight scalar or vector-friendly loops without object iteration. The buffer stores raw
 * positions. A constant slot shift is carried separately and may be applied by
 * {@link #transformedPositionAt(int)} for phrase shapes that compare shifted position streams.</p>
 *
 * <p>This type is resident-internal, mutable, and not thread-safe. Callers own the instance and its
 * backing array for the lifetime of a query or replacement operation.</p>
 */
public final class ResidentPositionWindow {

    private static final int[] UNBOUND = {};
    private int[] positions = UNBOUND;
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
    public ResidentPositionWindow(final int[] positions) {
        this.positions = Objects.requireNonNull(positions, "positions");
        if (positions.length == 0) {
            throw new IllegalArgumentException("Position window buffer must have positive length.");
        }
    }

    /** Creates the external decoder's reusable, initially unbound output adapter. */
    ResidentPositionWindow() {
    }

    void resetForRecord(final int recordShift, final int positionCount) {
        this.count = 0;
        this.shift = recordShift;
        this.totalPositionCount = positionCount;
        this.decodedPositionCount = 0;
        this.exhausted = false;
    }

    void borrow(final int[] buffer) {
        this.positions = Objects.requireNonNull(buffer, "buffer");
    }

    void release() {
        this.positions = UNBOUND;
    }

    /**
     * Returns the caller-owned raw-position buffer.
     *
     * @return mutable primitive raw-position buffer
     */
    @SuppressWarnings("PMD.MethodReturnsInternalArray")
    public int[] positions() {
        return this.positions;
    }

    /**
     * Returns the number of valid entries currently stored in {@link #positions()}.
     *
     * @return current valid entry count
     */
    public int count() {
        return this.count;
    }

    /**
     * Returns the constant transform shift for this window.
     *
     * @return transform shift applied by {@link #transformedPositionAt(int)}
     */
    public int shift() {
        return this.shift;
    }

    /**
     * Returns the total number of positions declared by the referenced record.
     *
     * @return total record position count
     */
    public int totalPositionCount() {
        return this.totalPositionCount;
    }

    /**
     * Returns the number of positions decoded from the record so far.
     *
     * @return decoded position count including the current window
     */
    public int decodedPositionCount() {
        return this.decodedPositionCount;
    }

    /**
     * Reports whether the current record has been fully decoded.
     *
     * @return {@code true} when no further refills can produce positions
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
     * Returns one transformed position from the current window.
     *
     * <p>The transformation is {@code rawPosition + shift}. It is evaluated on demand so callers can
     * retain raw buffers while comparing phrase/proximity slots using shifted streams.</p>
     *
     * @param index window-relative index
     * @return transformed position at {@code index}
     * @throws IllegalStateException if the shifted value overflows {@code int}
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
     * Replaces this window's visible state after a reader refill.
     *
     * @param newCount number of valid raw positions in the backing buffer
     * @param newShift constant transform shift
     * @param newTotalPositionCount total positions declared by the record
     * @param newDecodedPositionCount total positions decoded through this refill
     * @param newExhausted whether the record has been fully decoded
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

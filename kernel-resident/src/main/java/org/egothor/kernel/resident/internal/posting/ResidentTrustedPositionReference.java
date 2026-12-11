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

/**
 * Reusable internal reference to one externally stored G5 position record.
 *
 * <p>The primary posting layer owns the {@code POSITION_EXTERNAL} lane and is responsible for
 * supplying these references for the current posting. This type is deliberately mutable so future
 * query execution can reuse one reference object per phrase/proximity slot instead of allocating a
 * value object for each candidate document.</p>
 *
 * <p>This is a trusted resident-internal handoff, not a public offset API. The external position
 * window layer validates the record at the supplied reference on demand, but exact proof that a
 * primary reference is in lockstep with a {@code .gdbpos} record start remains the responsibility
 * of writer validation, explicit primary/reference validation, replacement validation where
 * selected, or future deep validation.</p>
 */
public final class ResidentTrustedPositionReference {

    private int positionRecordOffset = -1;
    private int expectedPositionCount = -1;

    /**
     * Creates an uninitialized reusable trusted position reference.
     *
     * <p>Call {@link #resetFromPrimary(int, int)} before passing the reference to a position reader
     * or window cursor.</p>
     */
    public ResidentTrustedPositionReference() {
    }

    /**
     * Resets this reference from primary posting evidence.
     *
     * @param newPositionRecordOffset file-absolute {@code .gdbpos} record offset from the primary
     *        G5 position-reference lane
     * @param newExpectedPositionCount occurrence count from the primary value lane
     * @return this reference for caller-side reuse
     * @throws IllegalArgumentException if either value is outside the supported internal range
     */
    public ResidentTrustedPositionReference resetFromPrimary(
            final int newPositionRecordOffset,
            final int newExpectedPositionCount) {
        if (newPositionRecordOffset < 0) {
            throw new IllegalArgumentException(
                    "Position record offset must be non-negative: " + newPositionRecordOffset);
        }
        if (newExpectedPositionCount <= 0) {
            throw new IllegalArgumentException(
                    "Expected position count must be positive: " + newExpectedPositionCount);
        }
        this.positionRecordOffset = newPositionRecordOffset;
        this.expectedPositionCount = newExpectedPositionCount;
        return this;
    }

    /**
     * Returns the file-absolute {@code .gdbpos} record offset.
     *
     * @return non-negative record offset supplied by the primary posting layer
     * @throws IllegalStateException if this reference has not been initialized
     */
    public int positionRecordOffset() {
        ensureInitialized();
        return this.positionRecordOffset;
    }

    /**
     * Returns the expected position count from the primary posting value lane.
     *
     * @return positive expected position count
     * @throws IllegalStateException if this reference has not been initialized
     */
    public int expectedPositionCount() {
        ensureInitialized();
        return this.expectedPositionCount;
    }

    private void ensureInitialized() {
        if (this.positionRecordOffset < 0 || this.expectedPositionCount <= 0) {
            throw new IllegalStateException("Trusted position reference has not been initialized.");
        }
    }
}

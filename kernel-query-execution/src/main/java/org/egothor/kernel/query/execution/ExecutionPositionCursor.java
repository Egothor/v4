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
 * Stateful primitive cursor over one candidate document's positions for one term.
 *
 * <p>The cursor is a Gamma G8 provisional data-plane port. It is opened from an
 * {@link ExecutionPositionAccess} object and reset with primitive candidate coordinates after
 * posting coordination has already identified a candidate local document id. The primitive reset
 * form is intentional: phrase/proximity hot loops can reuse one cursor per slot without
 * allocating request objects per candidate. Implementations are mutable, single-consumer objects.
 * Unless a concrete adapter documents stronger guarantees, they are not thread-safe and must not
 * be shared between concurrent query workers.</p>
 *
 * <p>Normal states such as missing term evidence, exhausted position streams, and resource-limit
 * rejection are represented by {@link ExecutionPositionStatus}. Implementations must not throw
 * exceptions for those normal control-flow states. Invalid API use, such as using a cursor after
 * its owning access object is closed, may throw {@link IllegalStateException}.</p>
 */
public interface ExecutionPositionCursor {

    /**
     * Resets this cursor to the positional evidence for one candidate document.
     *
     * @param barrelOrdinal zero-based barrel ordinal in the owning execution snapshot
     * @param fieldId non-negative schema field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @param localDocId non-negative barrel-local candidate document identifier
     * @param positionShift constant transform shift applied by positional windows
     * @param maxDecodedPositions positive maximum number of positions that may be decoded for this
     *        candidate record
     * @return reset status
     * @throws IllegalArgumentException if {@code barrelOrdinal}, {@code fieldId}, or
     *         {@code localDocId} is negative, or if {@code maxDecodedPositions} is not positive
     */
    ExecutionPositionStatus reset(
            int barrelOrdinal,
            int fieldId,
            long termHashHigh,
            long termHashLow,
            int localDocId,
            int positionShift,
            int maxDecodedPositions);

    /**
     * Fills the next bounded position window from the current candidate record.
     *
     * If decoding fails during a refill, the window exposes zero valid positions and the cumulative
     * number of valid positions decoded before the failure, including skipped positions.
     *
     * @param window caller-owned primitive output window
     * @return number of positions filled, or {@code 0} when exhausted or not successfully reset
     * @throws NullPointerException if {@code window} is {@code null}
     */
    int fillNext(ExecutionPositionWindow window);

    /**
     * Advances to the first remaining transformed position greater than or equal to a target and
     * fills a bounded window from that point. A failed refill reports the same empty window and
     * cumulative decoded count as {@link #fillNext(ExecutionPositionWindow)}.
     *
     * @param transformedTarget target in shifted position space
     * @param window caller-owned primitive output window
     * @return number of positions filled, or {@code 0} when exhausted or not successfully reset
     * @throws NullPointerException if {@code window} is {@code null}
     */
    int advanceTo(int transformedTarget, ExecutionPositionWindow window);

    /**
     * Reports whether this record supports a seek limited by actual source reads. The result
     * may change on reset when an adapter selects a different physical representation.
     *
     * @return true if {@link #advanceWithinBudget} is available for the current record
     */
    default boolean supportsBudgetedSeek() {
        return false;
    }

    /**
     * Seeks to a transformed position with a limit on newly inspected values. Previously
     * inspected values may be returned with zero remaining allowance. If the limit interrupts
     * the seek before a result, publishes an empty window with the actual cumulative read count
     * and status {@link ExecutionPositionStatus#RESOURCE_LIMIT_EXCEEDED}. A nonempty partial
     * window remains consumable. The caller owns the output buffer.
     *
     * @param target lower bound in transformed position space
     * @param window caller-owned output window
     * @param remaining maximum number of additional source values that may be inspected
     * @return number of positions written to the window
     * @throws UnsupportedOperationException if the current record does not support bounded seeks
     * @throws NullPointerException if the window is null on a supported seek
     * @throws IllegalArgumentException if the allowance is negative on a supported seek
     */
    default int advanceWithinBudget(final int target, final ExecutionPositionWindow window, final int remaining) {
        throw new UnsupportedOperationException("The current position source does not support bounded seeks.");
    }

    /**
     * Returns the current cursor status.
     *
     * @return current status
     */
    ExecutionPositionStatus status();
}

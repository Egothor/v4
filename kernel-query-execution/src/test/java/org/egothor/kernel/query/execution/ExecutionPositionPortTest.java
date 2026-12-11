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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

final class ExecutionPositionPortTest {

    @Test
    void windowExposesCallerOwnedRawPositionsAndShiftedView() {
        final ExecutionPositionWindow window = new ExecutionPositionWindow(new int[3]);
        final int[] positions = window.positions();
        positions[0] = 2;
        positions[1] = 5;
        window.replaceState(2, 3, 4, 2, false);

        assertEquals(2, window.count());
        assertEquals(3, window.shift());
        assertEquals(4, window.totalPositionCount());
        assertEquals(2, window.decodedPositionCount());
        assertEquals(2, window.rawPositionAt(0));
        assertEquals(8, window.transformedPositionAt(1));
        assertThrows(IndexOutOfBoundsException.class, () -> window.rawPositionAt(2));
    }

    @Test
    void cursorUsesStatusesForNormalNoPositionStates() {
        final TestPositionCursor cursor = new TestPositionCursor();
        final ExecutionPositionWindow window = new ExecutionPositionWindow(new int[2]);

        assertEquals(ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM, cursor.reset(0, 1, 2L, 3L, 4, 0, 8));
        assertEquals(0, cursor.fillNext(window));
        assertEquals(ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM, cursor.status());
    }

    @Test
    void cursorFillsReusablePrimitiveWindows() {
        final TestPositionCursor cursor = new TestPositionCursor();
        final ExecutionPositionWindow window = new ExecutionPositionWindow(new int[2]);

        assertEquals(ExecutionPositionStatus.SUCCESS, cursor.reset(0, 1, 2L, 3L, 0, -1, 8));
        assertEquals(2, cursor.fillNext(window));
        assertArrayEquals(new int[] {1, 4}, Arrays.copyOf(window.positions(), window.count()));
        assertEquals(3, window.transformedPositionAt(1));
        assertEquals(1, cursor.advanceTo(8, window));
        assertArrayEquals(new int[] {9}, Arrays.copyOf(window.positions(), window.count()));
        assertEquals(ExecutionPositionStatus.EXHAUSTED, cursor.status());
    }

    private static final class TestPositionCursor implements ExecutionPositionCursor {

        private final int[] positions = {1, 4, 9};
        private int next;
        private int shift;
        private ExecutionPositionStatus status = ExecutionPositionStatus.EXHAUSTED;

        @Override
        public ExecutionPositionStatus reset(
                final int barrelOrdinal,
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int localDocId,
                final int positionShift,
                final int maxDecodedPositions) {
            if (localDocId != 0) {
                this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
                return this.status;
            }
            this.next = 0;
            this.shift = positionShift;
            this.status = ExecutionPositionStatus.SUCCESS;
            return this.status;
        }

        @Override
        public int fillNext(final ExecutionPositionWindow window) {
            return fill(window, false, 0);
        }

        @Override
        public int advanceTo(final int transformedTarget, final ExecutionPositionWindow window) {
            return fill(window, true, transformedTarget);
        }

        @Override
        public ExecutionPositionStatus status() {
            return this.status;
        }

        private int fill(
                final ExecutionPositionWindow window,
                final boolean advance,
                final int transformedTarget) {
            if (this.status != ExecutionPositionStatus.SUCCESS) {
                return 0;
            }
            if (advance) {
                while (this.next < this.positions.length
                        && (long) this.positions[this.next] + (long) this.shift < transformedTarget) {
                    this.next++;
                }
            }
            final int filled = Math.min(window.positions().length, this.positions.length - this.next);
            for (int index = 0; index < filled; index++) {
                window.positions()[index] = this.positions[this.next + index];
            }
            this.next += filled;
            final boolean exhausted = this.next == this.positions.length;
            window.replaceState(filled, this.shift, this.positions.length, this.next, exhausted);
            if (exhausted) {
                this.status = ExecutionPositionStatus.EXHAUSTED;
            }
            return filled;
        }
    }
}

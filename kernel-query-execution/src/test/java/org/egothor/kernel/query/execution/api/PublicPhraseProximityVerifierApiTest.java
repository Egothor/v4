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

package org.egothor.kernel.query.execution.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.query.execution.ExecutionPositionAccess;
import org.egothor.kernel.query.execution.ExecutionPositionCursor;
import org.egothor.kernel.query.execution.ExecutionPositionStatus;
import org.egothor.kernel.query.execution.ExecutionPositionWindow;
import org.egothor.kernel.query.execution.PhraseProximityVerificationStatus;
import org.egothor.kernel.query.execution.PhraseProximityVerifier;
import org.junit.jupiter.api.Test;

final class PublicPhraseProximityVerifierApiTest {

    @Test
    void publicCountModeExposesVerifiedMatchCount() {
        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(
                new PublicPositionAccess(),
                new PhraseProximityOptions(16, 64, 16, 16, 64, 256, 64, 4),
                1);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.countPhraseMatches(0, 2, new long[] {0L, 0L}, new long[] {11L, 13L}, 2, 0));
        assertEquals(2, verifier.matchCount(0));
    }

    private static final class PublicPositionAccess implements ExecutionPositionAccess {

        @Override
        public int barrelOrdinal() {
            return 0;
        }

        @Override
        public ExecutionPositionCursor openCursor() {
            return new PublicPositionCursor();
        }

        @Override
        public void close() {
        }
    }

    private static final class PublicPositionCursor implements ExecutionPositionCursor {

        private ExecutionPositionStatus status = ExecutionPositionStatus.EXHAUSTED;
        private int[] positions = new int[0];
        private int nextPositionIndex;
        private int decodedPositionCount;
        private int shift;

        @Override
        public ExecutionPositionStatus reset(
                final int barrelOrdinal,
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int localDocId,
                final int positionShift,
                final int maxDecodedPositions) {
            this.nextPositionIndex = 0;
            this.decodedPositionCount = 0;
            this.shift = positionShift;
            if (localDocId != 0 || termHashHigh != 0L) {
                this.positions = new int[0];
                this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
                return this.status;
            }
            if (termHashLow == 11L) {
                this.positions = new int[] {0, 3};
            } else if (termHashLow == 13L) {
                this.positions = new int[] {1, 4};
            } else {
                this.positions = new int[0];
                this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
                return this.status;
            }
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
                while (this.nextPositionIndex < this.positions.length
                        && this.positions[this.nextPositionIndex] + this.shift < transformedTarget) {
                    this.nextPositionIndex++;
                    this.decodedPositionCount++;
                }
            }
            final int remaining = this.positions.length - this.nextPositionIndex;
            if (remaining <= 0) {
                window.replaceState(0, this.shift, this.positions.length, this.decodedPositionCount, true);
                this.status = ExecutionPositionStatus.EXHAUSTED;
                return 0;
            }
            final int filled = Math.min(window.positions().length, remaining);
            System.arraycopy(this.positions, this.nextPositionIndex, window.positions(), 0, filled);
            this.nextPositionIndex += filled;
            this.decodedPositionCount += filled;
            final boolean exhausted = this.nextPositionIndex == this.positions.length;
            window.replaceState(filled, this.shift, this.positions.length, this.decodedPositionCount, exhausted);
            if (exhausted) {
                this.status = ExecutionPositionStatus.EXHAUSTED;
            }
            return filled;
        }
    }
}

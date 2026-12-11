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

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.query.parser.ast.SourceSpan;

sealed interface BoundPhraseProximityClause
        permits BoundPhraseProximityClause.BoundPhrase,
                BoundPhraseProximityClause.BoundOrderedProximity {

    int fieldId();

    int clauseId();

    int sourceOrder();

    SourceSpan sourceSpan();

    int retainedTermCount();

    long termHashHigh(final int index);

    long termHashLow(final int index);

    record BoundPhrase(
            int fieldId,
            int clauseId,
            int sourceOrder,
            SourceSpan sourceSpan,
            long[] termHashHighs,
            long[] termHashLows,
            int retainedTermCount,
            int[] relativePositions) implements BoundPhraseProximityClause {

        BoundPhrase(final int fieldId, final int clauseId, final int sourceOrder, final SourceSpan sourceSpan,
                final long[] highs, final long[] lows, final int count) {
            this(fieldId, clauseId, sourceOrder, sourceSpan, highs, lows, count,
                    PhraseProximityNormalizationResult.consecutive(count));
        }

        public BoundPhrase {
            validate(fieldId, clauseId, sourceOrder, sourceSpan, termHashHighs, termHashLows, retainedTermCount);
            if (relativePositions.length != retainedTermCount) {
                throw new IllegalArgumentException("Each retained term requires a relative position.");
            }
            relativePositions = relativePositions.clone();
            termHashHighs = Arrays.copyOf(termHashHighs, retainedTermCount);
            termHashLows = Arrays.copyOf(termHashLows, retainedTermCount);
        }

        int relativePosition(final int slot) {
            return this.relativePositions[slot];
        }

        @Override
        public int[] relativePositions() {
            return this.relativePositions.clone();
        }

        @Override
        public long termHashHigh(final int index) {
            Objects.checkIndex(index, this.retainedTermCount);
            return this.termHashHighs[index];
        }

        @Override
        public long termHashLow(final int index) {
            Objects.checkIndex(index, this.retainedTermCount);
            return this.termHashLows[index];
        }

        @Override
        public long[] termHashHighs() {
            return Arrays.copyOf(this.termHashHighs, this.retainedTermCount);
        }

        @Override
        public long[] termHashLows() {
            return Arrays.copyOf(this.termHashLows, this.retainedTermCount);
        }
    }

    record BoundOrderedProximity(
            int fieldId,
            int clauseId,
            int sourceOrder,
            SourceSpan sourceSpan,
            long leftTermHashHigh,
            long leftTermHashLow,
            long rightTermHashHigh,
            long rightTermHashLow,
            int distance) implements BoundPhraseProximityClause {

        public BoundOrderedProximity {
            validateMetadata(fieldId, clauseId, sourceOrder, sourceSpan);
            if (distance < 0) {
                throw new IllegalArgumentException("distance must be non-negative: " + distance);
            }
        }

        @Override
        public int retainedTermCount() {
            return 2;
        }

        @Override
        public long termHashHigh(final int index) {
            return switch (index) {
                case 0 -> this.leftTermHashHigh;
                case 1 -> this.rightTermHashHigh;
                default -> throw new IndexOutOfBoundsException("index: " + index);
            };
        }

        @Override
        public long termHashLow(final int index) {
            return switch (index) {
                case 0 -> this.leftTermHashLow;
                case 1 -> this.rightTermHashLow;
                default -> throw new IndexOutOfBoundsException("index: " + index);
            };
        }
    }

    private static void validate(
            final int fieldId,
            final int clauseId,
            final int sourceOrder,
            final SourceSpan sourceSpan,
            final long[] termHashHighs,
            final long[] termHashLows,
            final int retainedTermCount) {
        validateMetadata(fieldId, clauseId, sourceOrder, sourceSpan);
        Objects.requireNonNull(termHashHighs, "termHashHighs");
        Objects.requireNonNull(termHashLows, "termHashLows");
        if (retainedTermCount < 2) {
            throw new IllegalArgumentException("retainedTermCount must be at least two: " + retainedTermCount);
        }
        if (termHashHighs.length < retainedTermCount || termHashLows.length < retainedTermCount) {
            throw new IllegalArgumentException("term hash arrays must contain retainedTermCount entries.");
        }
    }

    private static void validateMetadata(
            final int fieldId,
            final int clauseId,
            final int sourceOrder,
            final SourceSpan sourceSpan) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (clauseId < 0) {
            throw new IllegalArgumentException("clauseId must be non-negative: " + clauseId);
        }
        if (sourceOrder < 0) {
            throw new IllegalArgumentException("sourceOrder must be non-negative: " + sourceOrder);
        }
        Objects.requireNonNull(sourceSpan, "sourceSpan");
    }
}

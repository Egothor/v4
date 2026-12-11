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

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * JMH source coverage for Gamma G5 RAM positional aggregation.
 *
 * <p>The measured build methods intentionally include mutable evidence allocation and sealing
 * because they cover build-side aggregation rather than steady-state query cursor loops.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentRamPositionalAggregationBenchmark {

    private static final int FIELD_ID = 2;

    /**
     * Measures append and seal of ordinary sorted positional groups.
     *
     * @param state deterministic RAM positional fixture
     * @return sealed evidence checksum
     */
    @Benchmark
    public long appendAndSealUniquePositions(final BuildState state) {
        final ResidentMutablePositionalEvidence evidence = new ResidentMutablePositionalEvidence(
                state.uniqueRowCount());
        state.appendUniqueRows(evidence);
        return checksum(evidence.seal(state.documentCount));
    }

    /**
     * Measures append and seal of same-position alternatives across different terms.
     *
     * @param state deterministic RAM positional fixture
     * @return sealed evidence checksum
     */
    @Benchmark
    public long appendAndSealSamePositionAlternatives(final BuildState state) {
        final ResidentMutablePositionalEvidence evidence = new ResidentMutablePositionalEvidence(
                state.alternativeRowCount());
        state.appendSamePositionAlternatives(evidence);
        return checksum(evidence.seal(state.documentCount));
    }

    /**
     * Measures append and seal of duplicate same-position rows for one term and document.
     *
     * @param state deterministic RAM positional fixture
     * @return sealed evidence checksum
     */
    @Benchmark
    public long appendAndSealDuplicateSamePositionRows(final BuildState state) {
        final ResidentMutablePositionalEvidence evidence = new ResidentMutablePositionalEvidence(
                state.duplicateRowCount());
        state.appendDuplicateRows(evidence);
        return checksum(evidence.seal(state.documentCount));
    }

    /**
     * Measures traversal of sealed RAM positional cursors.
     *
     * @param state deterministic sealed positional fixture
     * @return traversal checksum
     */
    @Benchmark
    public long traverseSealedPositionCursors(final TraversalState state) {
        long checksum = 0L;
        for (int termIndex = 0; termIndex < state.termCount; termIndex++) {
            final ResidentPositionalPostingCursor cursor =
                    state.evidence.cursor(FIELD_ID, hashHigh(termIndex), hashLow(termIndex));
            while (cursor.nextPosting()) {
                checksum = (checksum * 31L) + cursor.localDocId();
                final int count = cursor.positionCount();
                for (int positionIndex = 0; positionIndex < count; positionIndex++) {
                    checksum = (checksum * 17L) + cursor.positionAt(positionIndex);
                }
            }
        }
        return checksum;
    }

    private static long checksum(final ResidentSealedPositionalEvidence evidence) {
        long checksum = evidence.termCount();
        checksum = (checksum * 31L) + evidence.postingGroupCount();
        checksum = (checksum * 31L) + evidence.positionTotal();
        for (int recordIndex = 0; recordIndex < evidence.positionRecordCount(); recordIndex++) {
            checksum = (checksum * 31L) + evidence.positionCountAt(recordIndex);
            for (int positionIndex = 0; positionIndex < evidence.positionCountAt(recordIndex); positionIndex++) {
                checksum = (checksum * 17L) + evidence.positionAt(recordIndex, positionIndex);
            }
        }
        return checksum;
    }

    private static long hashHigh(final int termIndex) {
        return 0x6000_0000L + termIndex;
    }

    private static long hashLow(final int termIndex) {
        return 0x7000_0000L + (termIndex * 13L);
    }

    /**
     * Build-side RAM positional fixture.
     */
    @State(Scope.Thread)
    public static class BuildState {

        /** Number of local documents represented in the generated rows. */
        @Param({"64", "512"})
        public int documentCount;

        /** Number of positional terms represented in the generated rows. */
        @Param({"4", "16"})
        public int termCount;

        /** Number of positions per term/document posting. */
        @Param({"2", "8"})
        public int positionsPerPosting;

        final int uniqueRowCount() {
            return Math.multiplyExact(
                    Math.multiplyExact(this.documentCount, this.termCount),
                    this.positionsPerPosting);
        }

        final int alternativeRowCount() {
            return Math.multiplyExact(this.documentCount, Math.multiplyExact(this.termCount, 2));
        }

        final int duplicateRowCount() {
            return Math.addExact(this.uniqueRowCount(), Math.multiplyExact(this.documentCount, this.termCount));
        }

        final void appendUniqueRows(final ResidentMutablePositionalEvidence evidence) {
            for (int termIndex = 0; termIndex < this.termCount; termIndex++) {
                for (int localDocId = 0; localDocId < this.documentCount; localDocId++) {
                    appendPositions(evidence, termIndex, localDocId, false);
                }
            }
        }

        final void appendSamePositionAlternatives(final ResidentMutablePositionalEvidence evidence) {
            for (int termIndex = 0; termIndex < this.termCount; termIndex++) {
                for (int localDocId = 0; localDocId < this.documentCount; localDocId++) {
                    final int position = localDocId * 3;
                    evidence.append(FIELD_ID, hashHigh(termIndex), hashLow(termIndex), localDocId, position,
                            this.documentCount);
                    evidence.append(FIELD_ID, hashHigh(termIndex + this.termCount),
                            hashLow(termIndex + this.termCount), localDocId, position, this.documentCount);
                }
            }
        }

        final void appendDuplicateRows(final ResidentMutablePositionalEvidence evidence) {
            for (int termIndex = 0; termIndex < this.termCount; termIndex++) {
                for (int localDocId = 0; localDocId < this.documentCount; localDocId++) {
                    appendPositions(evidence, termIndex, localDocId, true);
                }
            }
        }

        private void appendPositions(
                final ResidentMutablePositionalEvidence evidence,
                final int termIndex,
                final int localDocId,
                final boolean duplicateFirstPosition) {
            final int basePosition = localDocId * Math.max(2, this.positionsPerPosting + 1);
            for (int positionIndex = 0; positionIndex < this.positionsPerPosting; positionIndex++) {
                final int position = basePosition + positionIndex;
                evidence.append(FIELD_ID, hashHigh(termIndex), hashLow(termIndex), localDocId, position,
                        this.documentCount);
                if (duplicateFirstPosition && positionIndex == 0) {
                    evidence.append(FIELD_ID, hashHigh(termIndex), hashLow(termIndex), localDocId, position,
                            this.documentCount);
                }
            }
        }
    }

    /**
     * Steady-state sealed RAM positional traversal fixture.
     */
    @State(Scope.Thread)
    public static class TraversalState extends BuildState {

        private ResidentSealedPositionalEvidence evidence;

        /**
         * Builds one reusable sealed positional evidence instance.
         */
        @Setup
        public void setup() {
            final ResidentMutablePositionalEvidence mutable = new ResidentMutablePositionalEvidence(uniqueRowCount());
            appendUniqueRows(mutable);
            this.evidence = mutable.seal(this.documentCount);
        }
    }
}

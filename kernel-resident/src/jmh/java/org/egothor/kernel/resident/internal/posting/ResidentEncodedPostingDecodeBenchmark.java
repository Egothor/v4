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
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Steady-state internal decode benchmarks for encoded resident posting slices.
 *
 * <p>Each invocation creates one stateful posting cursor and then decodes into reusable primitive
 * buffers. Cursor construction is therefore included once per measured operation, while posting
 * decode itself does not allocate per posting.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentEncodedPostingDecodeBenchmark {

    /**
     * Measures decode of dense-ish local document gaps with frequency one.
     *
     * @param state deterministic decode fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long decodeDensePostings(final DecodeState state) {
        return state.decode(state.denseIndex, state.denseKey);
    }

    /**
     * Measures decode of sparse local document gaps with frequency one.
     *
     * @param state deterministic decode fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long decodeSparsePostings(final DecodeState state) {
        return state.decode(state.sparseIndex, state.sparseKey);
    }

    /**
     * Measures decode of mixed local document gaps.
     *
     * @param state deterministic decode fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long decodeMixedGapPostings(final DecodeState state) {
        return state.decode(state.mixedGapIndex, state.mixedGapKey);
    }

    /**
     * Measures decode of postings with small-biased but heavier frequency streams.
     *
     * @param state deterministic decode fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long decodeFrequencyHeavyPostings(final DecodeState state) {
        return state.decode(state.frequencyHeavyIndex, state.frequencyHeavyKey);
    }

    /**
     * Measures decode sensitivity to caller-owned primitive batch size.
     *
     * @param state deterministic decode fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long decodeWithBatchSize(final DecodeState state) {
        return state.decode(state.parameterizedIndex, state.parameterizedKey);
    }

    /**
     * Benchmark state for encoded posting decode methods.
     */
    @State(Scope.Thread)
    public static class DecodeState {

        /** Baseline postings per decoded term. */
        @Param({"128", "1024"})
        public int postingsPerTerm;

        /** Parameterized local-doc gap profile for batch-size sensitivity. */
        @Param({"DENSE", "SPARSE", "MIXED"})
        public String gapPattern;

        /** Parameterized frequency profile for batch-size sensitivity. */
        @Param({"ALL_ONE", "SMALL_REPEATED", "FREQUENCY_HEAVY"})
        public String frequencyPattern;

        /** Reusable decode batch size. */
        @Param({"32", "128", "512"})
        public int decodeBatchSize;

        /** Compact resident physical page target in bytes. */
        @Param({"64", "256"})
        public int physicalPageSize;

        private ResidentEncodedPostingIndex denseIndex;
        private ResidentEncodedPostingIndex sparseIndex;
        private ResidentEncodedPostingIndex mixedGapIndex;
        private ResidentEncodedPostingIndex frequencyHeavyIndex;
        private ResidentEncodedPostingIndex parameterizedIndex;
        private FieldTermKey denseKey;
        private FieldTermKey sparseKey;
        private FieldTermKey mixedGapKey;
        private FieldTermKey frequencyHeavyKey;
        private FieldTermKey parameterizedKey;
        private int[] localDocIds;
        private int[] frequencies;

        /** Builds deterministic encoded posting fixtures and reusable decode buffers. */
        @Setup(Level.Trial)
        public void setup() {
            this.denseIndex = index(ResidentEncodedBenchmarkData.GAP_DENSE, ResidentEncodedBenchmarkData.FREQ_ALL_ONE);
            this.sparseIndex = index(ResidentEncodedBenchmarkData.GAP_SPARSE, ResidentEncodedBenchmarkData.FREQ_ALL_ONE);
            this.mixedGapIndex = index(ResidentEncodedBenchmarkData.GAP_MIXED, ResidentEncodedBenchmarkData.FREQ_SMALL_REPEATED);
            this.frequencyHeavyIndex = index(
                    ResidentEncodedBenchmarkData.GAP_MIXED,
                    ResidentEncodedBenchmarkData.FREQ_HEAVY);
            this.parameterizedIndex = index(this.gapPattern, this.frequencyPattern);
            this.denseKey = ResidentEncodedBenchmarkData.key(0);
            this.sparseKey = ResidentEncodedBenchmarkData.key(0);
            this.mixedGapKey = ResidentEncodedBenchmarkData.key(0);
            this.frequencyHeavyKey = ResidentEncodedBenchmarkData.key(0);
            this.parameterizedKey = ResidentEncodedBenchmarkData.key(0);
            this.localDocIds = new int[this.decodeBatchSize];
            this.frequencies = new int[this.decodeBatchSize];
        }

        long decode(final ResidentEncodedPostingIndex index, final FieldTermKey key) {
            final PostingCursor cursor = index.cursor(key);
            return ResidentEncodedBenchmarkData.decodeAll(cursor, this.localDocIds, this.frequencies);
        }

        private ResidentEncodedPostingIndex index(final String gapPattern, final String frequencyPattern) {
            final ResidentBarrel barrel = ResidentEncodedBenchmarkData.buildBarrel(
                    1,
                    this.postingsPerTerm,
                    0,
                    0,
                    gapPattern,
                    frequencyPattern);
            return ResidentEncodedPostingIndex.build(barrel, this.physicalPageSize);
        }
    }
}

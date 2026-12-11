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
 * Construction benchmarks for the resident encoded posting layout.
 *
 * <p>These methods measure heap-only M3a resident construction, compact page utilization, and
 * page-size sensitivity. The page metrics are intended as M3b/M4 planning evidence only; they do
 * not implement or claim persistent storage alignment, mmap behavior, reopen behavior, checksums,
 * fsync, or durable barrel files.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentEncodedPostingLayoutBenchmark {

    /**
     * Measures encoded resident posting index construction from a prebuilt resident barrel.
     *
     * @param state deterministic layout fixture
     * @return built encoded posting index
     */
    @Benchmark
    public ResidentEncodedPostingIndex buildEncodedIndex(final LayoutState state) {
        return ResidentEncodedPostingIndex.build(state.barrel, state.physicalPageSize);
    }

    /**
     * Consumes compact resident page utilization metrics from a prebuilt encoded layout.
     *
     * @param state deterministic layout fixture
     * @return utilization checksum over used and free bytes
     */
    @Benchmark
    public long measurePhysicalPageUtilization(final LayoutState state) {
        return ResidentEncodedBenchmarkData.layoutByteChecksum(state.encodedIndex)
                + state.pageUtilizationTargetPercent;
    }

    /**
     * Measures construction for a layout dominated by small term-owned slices.
     *
     * @param state deterministic layout fixture
     * @return built encoded posting index
     */
    @Benchmark
    public ResidentEncodedPostingIndex buildSmallTermPackedLayout(final LayoutState state) {
        return ResidentEncodedPostingIndex.build(state.smallTermBarrel, state.physicalPageSize);
    }

    /**
     * Measures construction for a layout containing large terms split across pages.
     *
     * @param state deterministic layout fixture
     * @return built encoded posting index
     */
    @Benchmark
    public ResidentEncodedPostingIndex buildLargeTermSplitLayout(final LayoutState state) {
        return ResidentEncodedPostingIndex.build(state.largeTermBarrel, state.physicalPageSize);
    }

    /**
     * Measures build sensitivity to the configured compact resident page target.
     *
     * @param state deterministic layout fixture
     * @return built encoded posting index
     */
    @Benchmark
    public ResidentEncodedPostingIndex buildWithPageSizeSensitivity(final LayoutState state) {
        return ResidentEncodedPostingIndex.build(state.pageSensitivityBarrel, state.physicalPageSize);
    }

    /**
     * Consumes final free bytes under the current compact in-memory page layout.
     *
     * @param state deterministic layout fixture
     * @return free-byte checksum
     */
    @Benchmark
    public long measureEndOfPageFreeBytes(final LayoutState state) {
        return ResidentEncodedBenchmarkData.freeByteChecksum(state.encodedIndex);
    }

    /**
     * Benchmark state for encoded layout construction and page-utilization methods.
     */
    @State(Scope.Thread)
    public static class LayoutState {

        /** Compact resident physical page target in bytes. */
        @Param({"64", "256", "4096"})
        public int physicalPageSize;

        /** Number of deterministic generated structural field-term keys. */
        @Param({"64", "256"})
        public int termCount;

        /** Baseline postings per normal term. */
        @Param({"16", "128"})
        public int postingsPerTerm;

        /** Percentage of terms using the small-term posting count profile. */
        @Param({"25"})
        public int smallTermRatio;

        /** Percentage of terms using the large-term posting count profile. */
        @Param({"10"})
        public int largeTermRatio;

        /** Deterministic local-doc gap profile. */
        @Param({"DENSE", "MIXED"})
        public String gapPattern;

        /** Deterministic frequency profile. */
        @Param({"ALL_ONE", "SMALL_REPEATED"})
        public String frequencyPattern;

        /** Target used only to label and consume compact utilization evidence. */
        @Param({"90"})
        public int pageUtilizationTargetPercent;

        private ResidentBarrel barrel;
        private ResidentBarrel smallTermBarrel;
        private ResidentBarrel largeTermBarrel;
        private ResidentBarrel pageSensitivityBarrel;
        private ResidentEncodedPostingIndex encodedIndex;

        /** Builds deterministic heap-only resident fixtures once per parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            this.barrel = ResidentEncodedBenchmarkData.buildBarrel(
                    this.termCount,
                    this.postingsPerTerm,
                    this.smallTermRatio,
                    this.largeTermRatio,
                    this.gapPattern,
                    this.frequencyPattern);
            this.smallTermBarrel = ResidentEncodedBenchmarkData.buildBarrel(
                    this.termCount,
                    Math.max(1, this.postingsPerTerm >>> 2),
                    100,
                    0,
                    ResidentEncodedBenchmarkData.GAP_DENSE,
                    ResidentEncodedBenchmarkData.FREQ_ALL_ONE);
            this.largeTermBarrel = ResidentEncodedBenchmarkData.buildBarrel(
                    Math.max(4, this.termCount >>> 2),
                    this.postingsPerTerm,
                    0,
                    50,
                    ResidentEncodedBenchmarkData.GAP_MIXED,
                    ResidentEncodedBenchmarkData.FREQ_SMALL_REPEATED);
            this.pageSensitivityBarrel = ResidentEncodedBenchmarkData.buildBarrel(
                    this.termCount,
                    this.postingsPerTerm,
                    this.smallTermRatio,
                    this.largeTermRatio,
                    ResidentEncodedBenchmarkData.GAP_SPARSE,
                    this.frequencyPattern);
            this.encodedIndex = ResidentEncodedPostingIndex.build(this.barrel, this.physicalPageSize);
        }
    }
}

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

package org.egothor.kernel.resident;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.resident.internal.posting.ResidentPostingEvidenceReplacementExecutor;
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
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * M5c posting-evidence compaction and merge substrate benchmarks.
 *
 * <p>These methods measure in-memory encoded posting evidence replacement execution. Merge cost
 * includes localDocId remapping, which scans source {@code maxDoc}, plus emitted posting merge
 * work; smoke results must not be cited as pure {@code O(N log k)} merge evidence.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPostingEvidenceMergeBenchmark {

    /** Measures one-barrel compaction over a deleted-ratio source. */
    @Benchmark
    public ResidentPostingEvidenceReplacementExecutor.Result compactOneBarrelByDeletedRatio(
            final CompactionState state) {
        final ResidentPublishedBarrel barrel = state.kernel.currentState().barrels().get(0);
        return ResidentPostingEvidenceReplacementExecutor.compact(
                barrel.indexedBarrel().postingIndex(),
                barrel.liveDocs());
    }

    /** Measures bounded merge when source barrels share one searched term. */
    @Benchmark
    public ResidentPostingEvidenceReplacementExecutor.Result mergeKBarrelsSharedTerms(final SharedMergeState state) {
        return ResidentPostingEvidenceReplacementExecutor.merge(state.sources, state.maxFanIn);
    }

    /** Measures bounded merge when source barrels contain disjoint evidence. */
    @Benchmark
    public ResidentPostingEvidenceReplacementExecutor.Result mergeKBarrelsDisjointTerms(
            final DisjointMergeState state) {
        return ResidentPostingEvidenceReplacementExecutor.merge(state.sources, state.maxFanIn);
    }

    /** Trial-scoped compaction fixture. */
    @State(Scope.Thread)
    public static class CompactionState {

        /** Source documents in the compacted barrel. */
        @Param({"8", "32"})
        public int documents;

        private ResidentTankerKernel kernel;

        /** Builds a deleted-ratio source. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.deletedRatioKernel(this.documents);
        }

        /** Closes the source kernel. */
        @TearDown(Level.Trial)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Trial-scoped shared-term merge fixture. */
    @State(Scope.Thread)
    public static class SharedMergeState {

        /** Bounded source fan-in. */
        @Param({"2", "4", "8", "16"})
        public int maxFanIn;

        private ResidentTankerKernel kernel;
        private List<ResidentPostingEvidenceReplacementExecutor.Source> sources;

        /** Builds source barrels with shared and unique terms. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.sharedTermKernel(this.maxFanIn);
            this.sources = ResidentDynamizationBenchmarkData.sources(this.kernel, this.maxFanIn);
        }

        /** Closes the source kernel. */
        @TearDown(Level.Trial)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Trial-scoped disjoint-term merge fixture. */
    @State(Scope.Thread)
    public static class DisjointMergeState {

        /** Bounded source fan-in. */
        @Param({"2", "4", "8", "16"})
        public int maxFanIn;

        private ResidentTankerKernel kernel;
        private List<ResidentPostingEvidenceReplacementExecutor.Source> sources;

        /** Builds source barrels with disjoint terms. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.disjointTermKernel(this.maxFanIn);
            this.sources = ResidentDynamizationBenchmarkData.sources(this.kernel, this.maxFanIn);
        }

        /** Closes the source kernel. */
        @TearDown(Level.Trial)
        public void tearDown() {
            this.kernel.close();
        }
    }
}

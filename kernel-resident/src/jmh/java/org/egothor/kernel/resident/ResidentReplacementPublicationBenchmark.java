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

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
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
 * M5c persistent replacement-publication benchmarks.
 *
 * <p>Invocation setup creates a deterministic persistent root because replacement publication
 * mutates durable manifest state. Measured methods include warm-cache file publication,
 * manifest/CURRENT replacement, liveDocs rewrite, and reopen validation. GC-profiler observations
 * are fixture-sensitive and smoke-only.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentReplacementPublicationBenchmark {

    /** Measures persistent publication of a strategy-selected compaction replacement. */
    @Benchmark
    public ResidentReplacementResult publishCompactionReplacement(final CompactionPublicationState state) {
        return state.kernel.applyReplacementPlan(state.plan);
    }

    /** Measures persistent publication of a strategy-selected bounded merge replacement. */
    @Benchmark
    public ResidentReplacementResult publishMergeReplacement(final MergePublicationState state) {
        return state.kernel.applyReplacementPlan(state.plan);
    }

    /** Invocation-scoped persistent compaction publication fixture. */
    @State(Scope.Thread)
    public static class CompactionPublicationState {

        /** Documents in the compacted source barrel. */
        @Param({"8"})
        public int documents;

        private Path root;
        private ResidentTankerKernel kernel;
        private ResidentReplacementPlan plan;

        /** Builds persistent state and a deleted-ratio compaction plan. */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            try {
                this.root = ResidentDynamizationBenchmarkData.createRoot("replacement-compaction");
                this.kernel = ResidentDynamizationBenchmarkData.persistentKernel(this.root, this.documents, 16);
                ResidentDynamizationBenchmarkData.addDocuments(this.kernel, 0, this.documents, "compact", false);
                this.kernel.deleteByQuery(ResidentDynamizationBenchmarkData.exactRequest("compact-0", 1).query());
                this.plan = ResidentDynamizationBenchmarkData.propose(
                        this.kernel,
                        ResidentDynamizationBenchmarkData.policy(4, 1, 64));
            } catch (IOException failure) {
                cleanAfterFailedSetup(failure);
                throw failure;
            }
        }

        /** Closes and removes the persistent root. */
        @TearDown(Level.Invocation)
        public void tearDown() throws IOException {
            if (this.kernel != null) {
                this.kernel.close();
            }
            ResidentDynamizationBenchmarkData.deleteRecursively(this.root);
        }

        private void cleanAfterFailedSetup(final IOException failure) {
            try {
                tearDown();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
    }

    /** Invocation-scoped persistent merge publication fixture. */
    @State(Scope.Thread)
    public static class MergePublicationState {

        /** Bounded merge fan-in. */
        @Param({"4"})
        public int maxFanIn;

        private Path root;
        private ResidentTankerKernel kernel;
        private ResidentReplacementPlan plan;

        /** Builds persistent state and an active-count pressure merge plan. */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            try {
                this.root = ResidentDynamizationBenchmarkData.createRoot("replacement-merge");
                this.kernel = ResidentDynamizationBenchmarkData.persistentKernel(this.root, 1, 16);
                ResidentDynamizationBenchmarkData.addDocuments(this.kernel, 0, this.maxFanIn + 1, "merge", true);
                this.plan = ResidentDynamizationBenchmarkData.propose(
                        this.kernel,
                        ResidentDynamizationBenchmarkData.policy(this.maxFanIn, 5000, this.maxFanIn));
            } catch (IOException failure) {
                cleanAfterFailedSetup(failure);
                throw failure;
            }
        }

        /** Closes and removes the persistent root. */
        @TearDown(Level.Invocation)
        public void tearDown() throws IOException {
            if (this.kernel != null) {
                this.kernel.close();
            }
            ResidentDynamizationBenchmarkData.deleteRecursively(this.root);
        }

        private void cleanAfterFailedSetup(final IOException failure) {
            try {
                tearDown();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
    }
}

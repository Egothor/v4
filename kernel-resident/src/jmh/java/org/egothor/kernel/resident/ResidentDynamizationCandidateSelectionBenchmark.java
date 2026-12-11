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
import org.openjdk.jmh.infra.Blackhole;

/**
 * M5c control-plane candidate-selection benchmarks.
 *
 * <p>These methods measure internal deterministic plan proposal only. They do not publish
 * replacement manifests, rebuild posting evidence, clean obsolete files, or claim long-term
 * performance from smoke results.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentDynamizationCandidateSelectionBenchmark {

    /** Measures all-live low-pressure candidate scanning that produces no plan. */
    @Benchmark
    public void candidateSelectionNoPlan(final NoPlanState state, final Blackhole blackhole) {
        blackhole.consume(state.strategy.proposeReplacementPlan(state.kernel.currentState()));
    }

    /** Measures deleted-ratio compaction candidate selection. */
    @Benchmark
    public void candidateSelectionDeletedRatioCompaction(final DeletedRatioState state, final Blackhole blackhole) {
        blackhole.consume(state.strategy.proposeReplacementPlan(state.kernel.currentState()));
    }

    /** Measures active-barrel-count pressure selection for bounded merge plans. */
    @Benchmark
    public void candidateSelectionActiveBarrelPressure(final ActivePressureState state, final Blackhole blackhole) {
        blackhole.consume(state.strategy.proposeReplacementPlan(state.kernel.currentState()));
    }

    /** Trial-scoped all-live state below the active-barrel pressure threshold. */
    @State(Scope.Thread)
    public static class NoPlanState {

        /** Active barrel count to scan. */
        @Param({"4", "16"})
        public int activeBarrelCount;

        private ResidentTankerKernel kernel;
        private ResidentMinimalDynamizationStrategy strategy;

        /** Builds an all-live low-pressure volatile kernel. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.allLiveKernel(1, this.activeBarrelCount, "no-plan");
            this.strategy = ResidentDynamizationBenchmarkData.strategy(
                    ResidentDynamizationBenchmarkData.policy(4, 5000, this.activeBarrelCount + 1));
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Trial)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Trial-scoped single-barrel state with deleted evidence. */
    @State(Scope.Thread)
    public static class DeletedRatioState {

        /** Documents in the compactable source barrel. */
        @Param({"8", "32"})
        public int documents;

        private ResidentTankerKernel kernel;
        private ResidentMinimalDynamizationStrategy strategy;

        /** Builds a deleted-ratio compaction fixture. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.deletedRatioKernel(this.documents);
            this.strategy = ResidentDynamizationBenchmarkData.strategy(
                    ResidentDynamizationBenchmarkData.policy(4, 1, 64));
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Trial)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Trial-scoped active-count pressure state. */
    @State(Scope.Thread)
    public static class ActivePressureState {

        /** Active one-document barrels in the fixture. */
        @Param({"8", "32"})
        public int activeBarrelCount;

        /** Bounded merge fan-in for the proposed plan. */
        @Param({"4"})
        public int maxFanIn;

        private ResidentTankerKernel kernel;
        private ResidentMinimalDynamizationStrategy strategy;

        /** Builds an active-count pressure fixture. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.allLiveKernel(1, this.activeBarrelCount, "pressure");
            this.strategy = ResidentDynamizationBenchmarkData.strategy(
                    ResidentDynamizationBenchmarkData.policy(this.maxFanIn, 5000, this.maxFanIn));
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Trial)
        public void tearDown() {
            this.kernel.close();
        }
    }
}

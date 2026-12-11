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
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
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
 * M5c search fan-out benchmarks before and after strategy-selected merge publication.
 *
 * <p>Trial setup builds logically equivalent before/after resident kernels and validates hit
 * counts once. Measured methods search existing heap-resident state only; they do not measure
 * replacement publication or persistent reopen.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentDynamizedSearchBenchmark {

    /** Measures search before merge, with one active barrel per generated document. */
    @Benchmark
    public SearchResult searchBeforeMerge(final SearchFanOutState state) {
        return state.beforeKernel.search(state.request);
    }

    /** Measures search after one bounded merge reduced active-barrel fan-out. */
    @Benchmark
    public SearchResult searchAfterMerge(final SearchFanOutState state) {
        return state.afterKernel.search(state.request);
    }

    /** Trial-scoped search fan-out fixture. */
    @State(Scope.Thread)
    public static class SearchFanOutState {

        /** Active barrels before the merge. */
        @Param({"8", "32"})
        public int activeBarrelCount;

        /** Bounded merge fan-in applied once in the after fixture. */
        @Param({"4"})
        public int maxFanIn;

        private ResidentTankerKernel beforeKernel;
        private ResidentTankerKernel afterKernel;
        private SearchRequest request;
        private long expectedHits;

        /** Builds before/after kernels and verifies query-visible equivalence. */
        @Setup(Level.Trial)
        public void setup() {
            this.beforeKernel = ResidentDynamizationBenchmarkData.sharedTermKernel(this.activeBarrelCount);
            this.afterKernel = ResidentDynamizationBenchmarkData.sharedTermKernel(this.activeBarrelCount);
            final ResidentReplacementPlan plan = ResidentDynamizationBenchmarkData.propose(
                    this.afterKernel,
                    ResidentDynamizationBenchmarkData.policy(this.maxFanIn, 5000, this.maxFanIn));
            this.afterKernel.applyReplacementPlan(plan);
            this.request = ResidentDynamizationBenchmarkData.sharedHitRequest(10);
            this.expectedHits = this.beforeKernel.search(this.request).totalHits();
            requireHits(this.afterKernel.search(this.request), this.expectedHits);
        }

        /** Closes both benchmark kernels. */
        @TearDown(Level.Trial)
        public void tearDown() {
            this.beforeKernel.close();
            this.afterKernel.close();
        }
    }

    private static void requireHits(final SearchResult result, final long expectedHits) {
        if (result.totalHits() != expectedHits) {
            throw new IllegalStateException("Unexpected dynamized search hit count: " + result.totalHits());
        }
    }
}

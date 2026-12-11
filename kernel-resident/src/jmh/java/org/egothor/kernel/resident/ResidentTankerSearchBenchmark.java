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
import org.egothor.kernel.api.query.ExactTermQuery;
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
import org.openjdk.jmh.annotations.Warmup;

/**
 * JMH benchmarks comparing M2 resident tanker search overhead with direct resident exact search.
 *
 * <p>The direct-search comparison uses the same readers, liveDocs, query, batch size, and topK as
 * the tanker path so the delta reflects tanker snapshot and dispatch overhead rather than different
 * search inputs. Public tanker methods provide public API allocation evidence; package-visible
 * snapshot search and direct search are labeled as package/internal resident evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentTankerSearchBenchmark {

    /** Measures public tanker search over the current manifest snapshot. */
    @Benchmark
    public SearchResult publicTankerSearchCurrentSnapshot(final TankerSearchState state) {
        return state.kernel.search(state.request);
    }

    /** Measures package-visible tanker search using an explicit retained snapshot. */
    @Benchmark
    public SearchResult packageTankerSearchWithExplicitSnapshot(final TankerSearchState state) {
        try (ResidentReaderSnapshot snapshot = state.kernel.currentState().acquireSnapshot()) {
            return state.kernel.search(state.request, snapshot);
        }
    }

    /** Measures direct resident exact search over equivalent readers and liveDocs. */
    @Benchmark
    public SearchResult directExactSearcherSearch(final TankerSearchState state) {
        return state.searcher.search(state.request, state.readers);
    }

    /** Measures snapshot acquisition and release without search execution. */
    @Benchmark
    public long snapshotAcquireReleaseOnly(final TankerSearchState state) {
        try (ResidentReaderSnapshot snapshot = state.kernel.currentState().acquireSnapshot()) {
            return snapshot.manifestSnapshot().generation().value();
        }
    }

    /** Trial-scoped deterministic state for resident tanker search benchmarks. */
    @State(Scope.Thread)
    public static class TankerSearchState {

        /** Initial M2 resident barrels created through the one-document-per-barrel public add path. */
        @Param({"4", "16"})
        public int initialOneDocumentBarrelCount;

        /** Density of the exact hit term in the resident fixture. */
        @Param({"DENSE", "SPARSE"})
        public String hitDensity;

        /** LiveDocs density retained for M2-JMH search matrix coverage. */
        @Param({"ALL", "SPARSE_DELETED"})
        public String liveDocsDensity;

        /** Number of retained hits. */
        @Param({"10", "100"})
        public int topK;

        /** Resident decode batch size. */
        @Param({"16", "128"})
        public int batchSize;

        private ResidentTankerKernel kernel;
        private ResidentExactSearcher searcher;
        private SearchRequest request;
        private List<ResidentBarrelReader> readers;

        /** Builds deterministic resident tanker state and equivalent direct readers. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.initialOneDocumentBarrelCount,
                    256,
                    this.hitDensity,
                    this.batchSize);
            if (!"ALL".equals(this.liveDocsDensity)) {
                this.kernel.deleteByQuery(new ExactTermQuery(ResidentLifecycleBenchmarkData.sparseDeleteKey()));
            }
            this.searcher = new ResidentExactSearcher(this.batchSize);
            this.request = ResidentLifecycleBenchmarkData.hitRequest(this.topK);
            this.readers = ResidentLifecycleBenchmarkData.readersFromKernel(this.kernel);
        }
    }
}

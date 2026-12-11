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

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.resident.ResidentExactSearcher;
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
 * Public query-path benchmarks for resident exact search over encoded postings.
 *
 * <p>These methods intentionally include public search-path allocation such as request-local
 * primitive buffers, collector storage, cursor allocation, and immutable result materialization.
 * Live-document filtering is supplied by the reader and remains outside immutable encoded posting
 * payload decoding.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentEncodedSearchBenchmark {

    /**
     * Measures exact search with all local documents live.
     *
     * @param state deterministic search fixture
     * @return immutable public search result
     */
    @Benchmark
    public SearchResult searchExactAllLive(final SearchState state) {
        return state.searcher.search(state.hitRequest, state.allLiveReaders);
    }

    /**
     * Measures exact search with sparse or half-live liveDocs filtering outside posting decoding.
     *
     * @param state deterministic search fixture
     * @return immutable public search result
     */
    @Benchmark
    public SearchResult searchExactSparseLiveDocs(final SearchState state) {
        return state.searcher.search(state.hitRequest, state.filteredReaders);
    }

    /**
     * Measures public exact search for a packed small-term posting slice.
     *
     * @param state deterministic search fixture
     * @return immutable public search result
     */
    @Benchmark
    public SearchResult searchExactPackedSmallTerm(final SearchState state) {
        return state.searcher.search(state.smallTermRequest, state.allLiveReaders);
    }

    /**
     * Measures public exact search for a large term that may span multiple compact resident pages.
     *
     * @param state deterministic search fixture
     * @return immutable public search result
     */
    @Benchmark
    public SearchResult searchExactLargeTerm(final SearchState state) {
        return state.searcher.search(state.largeTermRequest, state.allLiveReaders);
    }

    /**
     * Measures public exact search miss behavior over encoded resident indexes.
     *
     * @param state deterministic search fixture
     * @return immutable public empty search result
     */
    @Benchmark
    public SearchResult searchExactMiss(final SearchState state) {
        return state.searcher.search(state.missRequest, state.allLiveReaders);
    }

    /**
     * Benchmark state for public encoded resident search methods.
     */
    @State(Scope.Thread)
    public static class SearchState {

        /** Number of deterministic generated structural field-term keys. */
        @Param({"64", "256"})
        public int termCount;

        /** Baseline postings per normal term. */
        @Param({"32", "256"})
        public int postingsPerTerm;

        /** Percentage of terms using the small-term posting count profile. */
        @Param({"25"})
        public int smallTermRatio;

        /** Percentage of terms using the large-term posting count profile. */
        @Param({"10"})
        public int largeTermRatio;

        /** Compact resident physical page target in bytes for the benchmark-only reader. */
        @Param({"64", "256"})
        public int physicalPageSize;

        /** Resident exact search decode batch size. */
        @Param({"64", "256"})
        public int decodeBatchSize;

        /** LiveDocs density used by the filtered-search benchmark. */
        @Param({"SPARSE_DELETED", "HALF_LIVE"})
        public String liveDocsDensity;

        private ResidentExactSearcher searcher;
        private List<BarrelReader> allLiveReaders;
        private List<BarrelReader> filteredReaders;
        private SearchRequest hitRequest;
        private SearchRequest smallTermRequest;
        private SearchRequest largeTermRequest;
        private SearchRequest missRequest;

        /** Builds deterministic encoded readers and public search requests. */
        @Setup(Level.Trial)
        public void setup() {
            final ResidentBarrel barrel = ResidentEncodedBenchmarkData.buildBarrel(
                    this.termCount,
                    this.postingsPerTerm,
                    this.smallTermRatio,
                    this.largeTermRatio,
                    ResidentEncodedBenchmarkData.GAP_MIXED,
                    ResidentEncodedBenchmarkData.FREQ_SMALL_REPEATED);
            this.searcher = new ResidentExactSearcher(this.decodeBatchSize);
            this.allLiveReaders = List.of(ResidentEncodedBenchmarkData.benchmarkReader(
                    0L,
                    barrel,
                    this.physicalPageSize,
                    ResidentEncodedBenchmarkData.liveDocs(
                            barrel.localDocumentCount(),
                            ResidentEncodedBenchmarkData.LIVE_ALL)));
            this.filteredReaders = List.of(ResidentEncodedBenchmarkData.benchmarkReader(
                    0L,
                    barrel,
                    this.physicalPageSize,
                    ResidentEncodedBenchmarkData.liveDocs(barrel.localDocumentCount(), this.liveDocsDensity)));
            final FieldTermKey hitKey = ResidentEncodedBenchmarkData.key(0);
            final FieldTermKey smallKey = ResidentEncodedBenchmarkData.key(
                    ResidentEncodedBenchmarkData.smallTermIndex(this.termCount, this.smallTermRatio));
            final FieldTermKey largeKey = ResidentEncodedBenchmarkData.key(
                    ResidentEncodedBenchmarkData.largeTermIndex(this.termCount, this.largeTermRatio));
            this.hitRequest = request(hitKey);
            this.smallTermRequest = request(smallKey);
            this.largeTermRequest = request(largeKey);
            this.missRequest = request(ResidentEncodedBenchmarkData.missKey());
        }

        private static SearchRequest request(final FieldTermKey key) {
            return new SearchRequest(new ExactTermQuery(key), 10);
        }
    }
}

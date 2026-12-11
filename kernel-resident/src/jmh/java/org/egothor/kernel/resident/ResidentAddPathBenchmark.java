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
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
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
 * JMH benchmarks for the current M2 resident add path.
 *
 * <p>M2 intentionally publishes one newly sealed resident barrel per added document. That behavior
 * is a temporary lifecycle simplification, not a production performance target. Append batching,
 * placement, and dynamization policy are deferred to later milestones. Mutating methods are
 * setup-sensitive public lifecycle evidence for the M2-JMH milestone only; GC-profiler observations
 * include heap pressure from per-invocation fixture rebuilding around the measured lifecycle
 * operation.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentAddPathBenchmark {

    /** Measures public add of one document, which publishes one resident barrel in M2. */
    @Benchmark
    public IndexingResult addSingleDocumentPublishesOneBarrel(final MutatingAddState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final IndexingResult result = state.kernel.applyMutations(state.singleAdd);
        requireGenerationDelta(state.kernel, before, 1L);
        return result;
    }

    /** Measures public add batch where M2 publishes one resident barrel per document. */
    @Benchmark
    public IndexingResult addBatchPublishesOneBarrelPerDocument(final MutatingAddState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final IndexingResult result = state.kernel.applyMutations(state.addBatch);
        requireGenerationDelta(state.kernel, before, 1L);
        if (result.addedDocuments() != state.addBatchSize) {
            throw new IllegalStateException("Unexpected added document count: " + result.addedDocuments());
        }
        return result;
    }

    /** Measures public search after M2 one-document resident barrels have accumulated. */
    @Benchmark
    public SearchResult searchAfterBarrelGrowth(final GrowthState state) {
        return state.kernel.search(state.request);
    }

    /** Measures public delete fan-out after M2 one-document resident barrels have accumulated. */
    @Benchmark
    public long deleteAfterBarrelGrowth(final DeleteAfterGrowthState state) {
        return state.kernel.deleteByQuery(new ExactTermQuery(ResidentLifecycleBenchmarkData.hitKey()));
    }

    /** Invocation-scoped deterministic state for mutating add/delete path benchmarks. */
    @State(Scope.Thread)
    public static class MutatingAddState {

        /** Number of documents submitted by add-batch methods. */
        @Param({"1", "8"})
        public int addBatchSize;

        /** Initial M2 resident barrels created through the one-document-per-barrel public add path. */
        @Param({"0", "8"})
        public int initialOneDocumentBarrelCount;

        /** Number of background generated terms used by added documents. */
        @Param({"64", "256"})
        public int termCardinality;

        ResidentTankerKernel kernel;
        private List<DocumentMutation> singleAdd;
        List<DocumentMutation> addBatch;

        /** Rebuilds destructive add-path state outside the measured operation. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.initialOneDocumentBarrelCount,
                    this.termCardinality,
                    "DENSE",
                    ResidentExactSearcher.DEFAULT_BATCH_SIZE);
            final int firstNewDocument = this.initialOneDocumentBarrelCount;
            this.singleAdd = ResidentLifecycleBenchmarkData.addMutations(
                    firstNewDocument,
                    1,
                    this.termCardinality,
                    "DENSE");
            this.addBatch = ResidentLifecycleBenchmarkData.addMutations(
                    firstNewDocument + 1,
                    this.addBatchSize,
                    this.termCardinality,
                    "DENSE");
        }
    }

    /** Invocation-scoped state that pre-grows resident one-document barrels before delete timing. */
    @State(Scope.Thread)
    public static class DeleteAfterGrowthState extends MutatingAddState {

        /** Applies M2 barrel growth outside the measured delete operation. */
        @Override
        @Setup(Level.Invocation)
        public void setup() {
            super.setup();
            this.kernel.applyMutations(this.addBatch);
        }
    }

    /** Trial-scoped deterministic state for read behavior after barrel growth. */
    @State(Scope.Thread)
    public static class GrowthState {

        /** Number of documents added to grow resident one-document barrels. */
        @Param({"8", "64"})
        public int addBatchSize;

        /** Initial M2 resident barrels created through the one-document-per-barrel public add path. */
        @Param({"0", "8"})
        public int initialOneDocumentBarrelCount;

        /** Number of background generated terms used by added documents. */
        @Param({"64", "256"})
        public int termCardinality;

        /** Number of retained hits. */
        @Param({"10", "100"})
        public int topK;

        private ResidentTankerKernel kernel;
        private SearchRequest request;

        /** Builds grown resident state once per parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.initialOneDocumentBarrelCount,
                    this.termCardinality,
                    "DENSE",
                    ResidentExactSearcher.DEFAULT_BATCH_SIZE);
            final int firstNewDocument = this.initialOneDocumentBarrelCount;
            this.kernel.applyMutations(ResidentLifecycleBenchmarkData.addMutations(
                    firstNewDocument,
                    this.addBatchSize,
                    this.termCardinality,
                    "DENSE"));
            this.request = ResidentLifecycleBenchmarkData.hitRequest(this.topK);
        }
    }

    private static void requireGenerationDelta(
            final ResidentTankerKernel kernel,
            final long beforeGeneration,
            final long expectedDelta) {
        final long actualDelta = ResidentLifecycleBenchmarkData.generation(kernel) - beforeGeneration;
        if (actualDelta != expectedDelta) {
            throw new IllegalStateException("Unexpected manifest generation delta: " + actualDelta);
        }
    }
}

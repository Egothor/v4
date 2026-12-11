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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DeleteByQuery;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.indexing.UpdateDocument;
import org.egothor.kernel.api.query.ExactTermQuery;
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
 * JMH benchmarks for public M2 update mutation lifecycle behavior.
 *
 * <p>Update in the resident M2 lifecycle is delete plus add. These setup-sensitive benchmarks
 * rebuild deterministic kernels at invocation setup because the measured methods mutate manifest
 * state. Results are public lifecycle evidence that includes delete fan-out, replacement-document
 * ingest, assembler sealing, reader construction, and generation publication. GC-profiler
 * observations include heap pressure from per-invocation fixture rebuilding around the measured
 * update call; they are not query hot-path or steady-state allocation evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentUpdateMutationBenchmark {

    /** Measures a single public update command that deletes old evidence and adds replacement. */
    @Benchmark
    public IndexingResult updateSingleDocument(final UpdateState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final IndexingResult result = state.kernel.applyMutations(state.singleUpdate);
        requireGenerationDelta(state.kernel, before, 1L);
        return result;
    }

    /** Measures a public batch of update commands published as one resident generation. */
    @Benchmark
    public IndexingResult updateBatchDeleteAdd(final UpdateState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final IndexingResult result = state.kernel.applyMutations(state.updateBatch);
        requireGenerationDelta(state.kernel, before, 1L);
        return result;
    }

    /** Measures update miss semantics where no old document is deleted but replacement is added. */
    @Benchmark
    public IndexingResult updateMissAddsReplacement(final UpdateState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final IndexingResult result = state.kernel.applyMutations(state.updateMissBatch);
        requireGenerationDelta(state.kernel, before, 1L);
        return result;
    }

    /** Measures ordered add, delete, and update commands committed as one resident generation. */
    @Benchmark
    public IndexingResult mixedAddDeleteUpdateOneGeneration(final UpdateState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final IndexingResult result = state.kernel.applyMutations(state.mixedBatch);
        requireGenerationDelta(state.kernel, before, 1L);
        return result;
    }

    /** Invocation-scoped deterministic state for public update benchmarks. */
    @State(Scope.Thread)
    public static class UpdateState {

        /** Initial M2 resident barrels created through the one-document-per-barrel public add path. */
        @Param({"4", "16"})
        public int initialOneDocumentBarrelCount;

        /** Number of update commands submitted by batch methods. */
        @Param({"1", "8"})
        public int updateBatchSize;

        /** Density of the update delete term in the initial resident fixture. */
        @Param({"DENSE", "SPARSE"})
        public String hitDensity;

        /** Number of background generated terms used by replacement documents. */
        @Param({"64", "256"})
        public int termCardinality;

        private ResidentTankerKernel kernel;
        private List<DocumentMutation> singleUpdate;
        private List<DocumentMutation> updateBatch;
        private List<DocumentMutation> updateMissBatch;
        private List<DocumentMutation> mixedBatch;

        /** Rebuilds fresh state and immutable mutation command lists outside the measurement. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.initialOneDocumentBarrelCount,
                    this.termCardinality,
                    this.hitDensity,
                    ResidentExactSearcher.DEFAULT_BATCH_SIZE);
            final int firstNewDocument = this.initialOneDocumentBarrelCount;
            this.singleUpdate = ResidentLifecycleBenchmarkData.updateMutations(
                    firstNewDocument,
                    1,
                    this.termCardinality,
                    ResidentLifecycleBenchmarkData.hitKey());
            this.updateBatch = ResidentLifecycleBenchmarkData.updateMutations(
                    firstNewDocument + 1_000,
                    this.updateBatchSize,
                    this.termCardinality,
                    ResidentLifecycleBenchmarkData.hitKey());
            this.updateMissBatch = ResidentLifecycleBenchmarkData.updateMutations(
                    firstNewDocument + 2_000,
                    this.updateBatchSize,
                    this.termCardinality,
                    ResidentLifecycleBenchmarkData.missKey());
            this.mixedBatch = mixedBatch(firstNewDocument + 3_000);
        }

        private List<DocumentMutation> mixedBatch(final int firstNewDocument) {
            final ArrayList<DocumentMutation> mutations = new ArrayList<>(this.updateBatchSize + 2);
            mutations.add(new AddDocument(ResidentLifecycleBenchmarkData.document(
                    firstNewDocument,
                    this.termCardinality,
                    "DENSE",
                    1)));
            mutations.add(new DeleteByQuery(new ExactTermQuery(ResidentLifecycleBenchmarkData.sparseDeleteKey())));
            for (int index = 0; index < this.updateBatchSize; index++) {
                mutations.add(new UpdateDocument(
                        new ExactTermQuery(ResidentLifecycleBenchmarkData.hitKey()),
                        ResidentLifecycleBenchmarkData.document(
                                firstNewDocument + index + 1,
                                this.termCardinality,
                                "DENSE",
                                1)));
            }
            return List.copyOf(mutations);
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

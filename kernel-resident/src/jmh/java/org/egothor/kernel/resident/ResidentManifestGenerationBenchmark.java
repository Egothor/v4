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
 * JMH benchmarks for resident in-memory manifest generation publication.
 *
 * <p>These setup-sensitive benchmarks use {@link Setup Level.Invocation} because every measured
 * public mutation changes resident manifest state. The benchmark method is one public lifecycle
 * call that may publish one resident manifest generation, but GC-profiler observations include heap
 * pressure from per-invocation fixture rebuilding around the measured call. These methods therefore
 * provide setup-sensitive public lifecycle evidence, not steady-state hot-path allocation
 * evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentManifestGenerationBenchmark {

    /**
     * Measures one public add-batch mutation call that publishes one manifest generation.
     *
     * @param state deterministic invocation-scoped public mutation fixture
     * @return indexing result for the published generation
     */
    @Benchmark
    public IndexingResult publishAddBatchGeneration(final GenerationState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final IndexingResult result = state.kernel.applyMutations(state.addMutations);
        requireGenerationDelta(state.kernel, before, 1L);
        return result;
    }

    /**
     * Measures one public delete-by-query call that publishes a liveDocs-only generation.
     *
     * @param state deterministic invocation-scoped public mutation fixture
     * @return number of deleted documents
     */
    @Benchmark
    public long publishDeleteGeneration(final GenerationState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final long deleted = state.kernel.deleteByQuery(state.hitQuery);
        requirePositive(deleted, "delete benchmark generated no hits");
        requireGenerationDelta(state.kernel, before, 1L);
        return deleted;
    }

    /**
     * Measures one ordered mixed mutation batch that publishes exactly one manifest generation.
     *
     * @param state deterministic invocation-scoped public mutation fixture
     * @return indexing result for the mixed batch
     */
    @Benchmark
    public IndexingResult publishMixedMutationGeneration(final GenerationState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final IndexingResult result = state.kernel.applyMutations(state.mixedMutations);
        requireGenerationDelta(state.kernel, before, 1L);
        return result;
    }

    /**
     * Measures a public delete miss that fans out but does not publish a new manifest generation.
     *
     * @param state deterministic invocation-scoped public mutation fixture
     * @return zero deleted documents
     */
    @Benchmark
    public long deleteMissNoGenerationPublish(final GenerationState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final long deleted = state.kernel.deleteByQuery(state.missQuery);
        requireGenerationDelta(state.kernel, before, 0L);
        return deleted;
    }

    /**
     * Invocation-scoped state for public manifest generation mutation benchmarks.
     */
    @State(Scope.Thread)
    public static class GenerationState {

        /** Initial M2 resident barrels created through the one-document-per-barrel public add path. */
        @Param({"4", "16"})
        public int initialOneDocumentBarrelCount;

        /** Upper bound for update commands intentionally included in the mixed mutation batch. */
        @Param({"1", "4"})
        public int modifiedDocumentCount;

        /** Number of add or mixed mutation commands submitted by the measured call. */
        @Param({"1", "8"})
        public int mutationBatchSize;

        /** Density of the public hit term in the initial resident fixture. */
        @Param({"DENSE", "SPARSE"})
        public String hitDensity;

        private ResidentTankerKernel kernel;
        private List<DocumentMutation> addMutations;
        private List<DocumentMutation> mixedMutations;
        private ExactTermQuery hitQuery;
        private ExactTermQuery missQuery;

        /** Rebuilds the mutating fixture outside the measured operation. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.initialOneDocumentBarrelCount,
                    256,
                    this.hitDensity,
                    ResidentExactSearcher.DEFAULT_BATCH_SIZE);
            this.hitQuery = new ExactTermQuery(ResidentLifecycleBenchmarkData.hitKey());
            this.missQuery = new ExactTermQuery(ResidentLifecycleBenchmarkData.missKey());
            final int firstNewDocument = this.initialOneDocumentBarrelCount;
            this.addMutations = ResidentLifecycleBenchmarkData.addMutations(
                    firstNewDocument,
                    this.mutationBatchSize,
                    256,
                    "DENSE");
            this.mixedMutations = mixedMutations(firstNewDocument);
        }

        private List<DocumentMutation> mixedMutations(final int firstNewDocument) {
            final ArrayList<DocumentMutation> mutations = new ArrayList<>(this.mutationBatchSize + 2);
            mutations.add(new DeleteByQuery(this.hitQuery));
            final int updateCount = Math.max(1, Math.min(this.modifiedDocumentCount, this.mutationBatchSize));
            mutations.addAll(ResidentLifecycleBenchmarkData.updateMutations(
                    firstNewDocument + 10_000,
                    updateCount,
                    256,
                    ResidentLifecycleBenchmarkData.hitKey()));
            for (int index = mutations.size(); index < this.mutationBatchSize; index++) {
                mutations.add(new AddDocument(ResidentLifecycleBenchmarkData.document(
                        firstNewDocument + index,
                        256,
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

    private static void requirePositive(final long value, final String message) {
        if (value <= 0L) {
            throw new IllegalStateException(message);
        }
    }
}

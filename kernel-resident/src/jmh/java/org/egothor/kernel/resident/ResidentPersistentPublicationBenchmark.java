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
import org.egothor.kernel.api.indexing.IndexingResult;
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
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Public persistent mutation publication benchmarks for M4-JMH-a.
 *
 * <p>Each invocation rebuilds a deterministic persistent root before the measured call because the
 * measured operation mutates durable state. The benchmark methods measure public facade lifecycle
 * cost for one effective persistent mutation publication. GC-profiler observations include
 * invocation fixture setup and teardown around the measured public lifecycle call. These smoke
 * benchmarks are evidence, not long-term performance claims.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentPublicationBenchmark {

    /** Measures persistent add publication for a deterministic public mutation batch. */
    @Benchmark
    public IndexingResult persistentAddBatchPublishesGeneration(final PublicationState state) {
        final long before = state.kernel.commit();
        final IndexingResult result = state.kernel.applyMutations(ResidentPersistentBenchmarkData.addMutations(
                state.firstNewDocumentId,
                state.publicationBatchSize,
                state.termCardinality));
        requireGenerationDelta(state.kernel, before, 1L);
        requireAdded(result, state.publicationBatchSize);
        requireActiveBarrels(state.kernel, state.activeBarrelCount + state.publicationBatchSize);
        return result;
    }

    /** Measures liveDocs-only persistent delete publication through the public facade. */
    @Benchmark
    public long persistentDeletePublishesLiveDocsOnlyGeneration(final PublicationState state) {
        final long before = state.kernel.commit();
        final long deleted = state.kernel.deleteByQuery(new ExactTermQuery(ResidentPersistentBenchmarkData.hitKey()));
        requirePositive(deleted, "Persistent delete publication fixture produced no deleted documents.");
        requireGenerationDelta(state.kernel, before, 1L);
        requireActiveBarrels(state.kernel, state.activeBarrelCount);
        return deleted;
    }

    /** Measures persistent update publication as delete plus add in one durable generation. */
    @Benchmark
    public IndexingResult persistentOrderedUpdatePublishesGeneration(final PublicationState state) {
        final long before = state.kernel.commit();
        final IndexingResult result = state.kernel.applyMutations(ResidentPersistentBenchmarkData.updateMutations(
                state.firstNewDocumentId,
                state.publicationBatchSize,
                state.termCardinality));
        requireGenerationDelta(state.kernel, before, 1L);
        requireAdded(result, state.publicationBatchSize);
        return result;
    }

    /** Measures ordered add, delete, and update publication as one persistent generation. */
    @Benchmark
    public IndexingResult persistentOrderedMixedMutationPublishesGeneration(final PublicationState state) {
        final long before = state.kernel.commit();
        final IndexingResult result = state.kernel.applyMutations(ResidentPersistentBenchmarkData.mixedMutations(
                state.firstNewDocumentId,
                state.publicationBatchSize,
                state.termCardinality));
        requireGenerationDelta(state.kernel, before, 1L);
        requirePositive(result.addedDocuments(), "Persistent mixed publication added no documents.");
        return result;
    }

    /** Measures delete miss fan-out that does not publish a persistent generation. */
    @Benchmark
    public long persistentDeleteMissNoGenerationPublish(final PublicationState state) {
        final long before = state.kernel.commit();
        final long deleted = state.kernel.deleteByQuery(new ExactTermQuery(ResidentPersistentBenchmarkData.missKey()));
        requireGenerationDelta(state.kernel, before, 0L);
        return deleted + state.kernel.commit();
    }

    /** Invocation-scoped persistent publication fixture. */
    @State(Scope.Thread)
    public static class PublicationState {

        /** Existing one-document persistent barrels active before the measured mutation. */
        @Param({"1", "16"})
        public int activeBarrelCount;

        /** Number of add or replacement documents in the measured mutation batch. */
        @Param({"1", "4"})
        public int publicationBatchSize;

        /** Background deterministic term cardinality used by generated benchmark documents. */
        @Param({"128"})
        public int termCardinality;

        /** Search and delete decode batch size used by the public persistent kernel. */
        @Param({"16"})
        public int batchSize;

        private Path root;
        private ResidentTankerKernel kernel;
        private int firstNewDocumentId;

        /** Rebuilds a fresh persistent root outside the measured public mutation call. */
        @Setup(Level.Invocation)
        public void setup() throws IOException {
            try {
                this.root = ResidentPersistentBenchmarkData.createRoot("publication");
                this.kernel = ResidentPersistentBenchmarkData.seededKernel(
                        this.root,
                        this.activeBarrelCount,
                        this.termCardinality,
                        "DENSE",
                        this.batchSize);
                this.firstNewDocumentId = this.activeBarrelCount + 1_000;
            } catch (IOException failure) {
                cleanAfterFailedSetup(failure);
                throw failure;
            }
        }

        /** Closes the opened kernel and removes benchmark storage outside the measurement. */
        @TearDown(Level.Invocation)
        public void tearDown() throws IOException {
            if (this.kernel != null) {
                this.kernel.close();
            }
            ResidentPersistentBenchmarkData.deleteRecursively(this.root);
        }

        private void cleanAfterFailedSetup(final IOException failure) {
            try {
                tearDown();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
    }

    private static void requireGenerationDelta(
            final ResidentTankerKernel kernel,
            final long beforeGeneration,
            final long expectedDelta) {
        final long actualDelta = kernel.commit() - beforeGeneration;
        if (actualDelta != expectedDelta) {
            throw new IllegalStateException("Unexpected persistent generation delta: " + actualDelta);
        }
    }

    private static void requireAdded(final IndexingResult result, final int expectedAddedDocuments) {
        if (result.addedDocuments() != expectedAddedDocuments) {
            throw new IllegalStateException("Unexpected added document count: " + result.addedDocuments());
        }
    }

    private static void requireActiveBarrels(final ResidentTankerKernel kernel, final int expectedActiveBarrels) {
        final int activeBarrels = kernel.activeManifest().activeBarrels().size();
        if (activeBarrels != expectedActiveBarrels) {
            throw new IllegalStateException("Unexpected active barrel count: " + activeBarrels);
        }
    }

    private static void requirePositive(final long value, final String message) {
        if (value <= 0L) {
            throw new IllegalStateException(message);
        }
    }
}

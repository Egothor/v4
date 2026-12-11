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
import org.egothor.kernel.api.term.FieldTermKey;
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
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH benchmarks for M2 resident delete fan-out and liveDocs-only publication.
 *
 * <p>Public delete benchmarks rebuild deterministic resident state at invocation setup because
 * {@link ResidentTankerKernel#deleteByQuery(org.egothor.kernel.api.query.Query)} mutates the
 * current manifest generation. Those setup-sensitive methods provide public API lifecycle evidence;
 * GC-profiler observations include heap pressure from per-invocation fixture rebuilding around the
 * measured delete. The steady-state enumerator method uses prebuilt immutable resident barrels and
 * a reusable sink, and it intentionally excludes generation publication.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentDeleteFanOutBenchmark {

    /** Measures public delete-by-query for dense hits across resident barrels. */
    @Benchmark
    public long deleteDenseHitsAcrossBarrels(final PublicDeleteState state) {
        return state.delete(ResidentLifecycleBenchmarkData.hitKey());
    }

    /** Measures public delete-by-query for sparse hits across resident barrels. */
    @Benchmark
    public long deleteSparseHitsAcrossBarrels(final SparsePublicDeleteState state) {
        return state.delete(ResidentLifecycleBenchmarkData.hitKey());
    }

    /** Measures public delete fan-out for an exact-query miss that does not publish. */
    @Benchmark
    public long deleteMissHeavyFanOut(final PublicDeleteState state) {
        final long before = ResidentLifecycleBenchmarkData.generation(state.kernel);
        final long deleted = state.delete(ResidentLifecycleBenchmarkData.missKey());
        requireGenerationDelta(state.kernel, before, 0L);
        return deleted;
    }

    /** Measures public delete-by-query when all selected documents are live. */
    @Benchmark
    public long deleteWithAllLiveDocs(final PublicDeleteState state) {
        return state.delete(ResidentLifecycleBenchmarkData.hitKey());
    }

    /** Measures public delete-by-query when sparse documents were already deleted. */
    @Benchmark
    public long deleteWithSparseDeletedLiveDocs(final SparseDeletedPublicDeleteState state) {
        return state.delete(ResidentLifecycleBenchmarkData.hitKey());
    }

    /** Measures public delete-by-query when clustered liveDocs deletions were already published. */
    @Benchmark
    public long deleteWithClusteredDeletedLiveDocs(final ClusteredDeletedPublicDeleteState state) {
        return state.delete(ResidentLifecycleBenchmarkData.hitKey());
    }

    /** Measures that public delete enumeration is not limited by search {@code topK}. */
    @Benchmark
    public long deleteNotTopKTruncated(final PublicDeleteState state) {
        final long deleted = state.delete(ResidentLifecycleBenchmarkData.hitKey());
        if (deleted <= state.topK) {
            throw new IllegalStateException("Delete fan-out appeared topK-truncated: " + deleted);
        }
        return deleted;
    }

    /** Measures reusable internal delete enumeration without manifest publication. */
    @Benchmark
    public long steadyStateDeleteEnumerateOnly(
            final EnumeratorState state,
            final Blackhole blackhole) {
        state.sink.reset();
        long deleted = 0L;
        for (ResidentPublishedBarrel barrel : state.barrels) {
            deleted += state.enumerator.delete(state.query, barrel, state.sink);
        }
        blackhole.consume(state.sink);
        return deleted + state.sink.checksum;
    }

    /** Invocation-scoped state for public delete benchmarks. */
    @State(Scope.Thread)
    public static class PublicDeleteState {

        /** Initial M2 resident barrels created through the one-document-per-barrel public add path. */
        @Param({"4", "16"})
        public int initialOneDocumentBarrelCount;

        /** Resident delete decode batch size. */
        @Param({"16", "128"})
        public int batchSize;

        /** Search topK value used only to validate delete is not topK-truncated. */
        @Param({"1"})
        public int topK;

        private ResidentTankerKernel kernel;

        /** Rebuilds fresh public mutation state outside the measured operation. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentLifecycleBenchmarkData.populatedM2Kernel(
                    this.initialOneDocumentBarrelCount,
                    256,
                    hitDensity(),
                    this.batchSize);
            final FieldTermKey preDeleteKey = preDeleteKey();
            if (preDeleteKey != null) {
                this.kernel.deleteByQuery(new ExactTermQuery(preDeleteKey));
            }
        }

        final long delete(final FieldTermKey deleteKey) {
            return this.kernel.deleteByQuery(new ExactTermQuery(deleteKey));
        }

        String hitDensity() {
            return "DENSE";
        }

        FieldTermKey preDeleteKey() {
            return null;
        }
    }

    /** Invocation-scoped state for sparse public delete fan-out. */
    @State(Scope.Thread)
    public static class SparsePublicDeleteState extends PublicDeleteState {

        @Override
        String hitDensity() {
            return "SPARSE";
        }
    }

    /** Invocation-scoped state with sparse liveDocs deletions pre-published before measurement. */
    @State(Scope.Thread)
    public static class SparseDeletedPublicDeleteState extends PublicDeleteState {

        @Override
        FieldTermKey preDeleteKey() {
            return ResidentLifecycleBenchmarkData.sparseDeleteKey();
        }
    }

    /** Invocation-scoped state with clustered liveDocs deletions pre-published before measurement. */
    @State(Scope.Thread)
    public static class ClusteredDeletedPublicDeleteState extends PublicDeleteState {

        @Override
        FieldTermKey preDeleteKey() {
            return ResidentLifecycleBenchmarkData.clusteredDeleteKey();
        }
    }

    /** Trial-scoped state for internal steady-state delete enumeration. */
    @State(Scope.Thread)
    public static class EnumeratorState {

        /** Number of resident barrels participating in internal fan-out. */
        @Param({"4", "16"})
        public int barrelCount;

        /** Number of generated documents per resident barrel. */
        @Param({"8", "64"})
        public int docsPerBarrel;

        /** Posting hit density used by the internal query. */
        @Param({"DENSE", "SPARSE"})
        public String hitDensity;

        /** Resident delete decode batch size. */
        @Param({"16", "128"})
        public int batchSize;

        private List<ResidentPublishedBarrel> barrels;
        private ResidentDeleteEnumerator enumerator;
        private ExactTermQuery query;
        private CountingSink sink;

        /** Builds immutable readers and reusable buffers once per parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            this.barrels = ResidentLifecycleBenchmarkData.publishedBarrels(
                    this.barrelCount,
                    this.docsPerBarrel,
                    256,
                    this.hitDensity,
                    "ALL");
            this.enumerator = new ResidentDeleteEnumerator(this.batchSize);
            this.query = new ExactTermQuery(ResidentLifecycleBenchmarkData.hitKey());
            this.sink = new CountingSink();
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

    private static final class CountingSink implements ResidentDeleteEnumerator.LocalDocIdSink {

        private long checksum;

        @Override
        public boolean delete(final int localDocId) {
            this.checksum += localDocId;
            return true;
        }

        private void reset() {
            this.checksum = 0L;
        }
    }
}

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
 * Exact-search benchmarks over persistent state after eager public reopen.
 *
 * <p>Trial setup creates and reopens a persistent root before measurement. Legacy fixture states
 * use public persistent facade APIs; the selected B9j profile state uses package-private bridge
 * support to publish the documented active-barrel shape before ordinary reopen. The measured
 * methods search heap-resident reopened readers; they do not measure mmap, direct NIO search,
 * cold-cache I/O, auxiliary accelerators, multi-representation posting layouts, or lower-level
 * internal search attribution.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentExactSearchBenchmark {

    /**
     * Measures public exact search through the persistent resident facade after reopen.
     *
     * @param state trial-owned persistent search fixture
     * @return checked search result for the selected fixture query
     */
    @Benchmark
    public SearchResult publicPersistentSearchCurrentSnapshot(final SearchState state) {
        final SearchResult result = state.kernel.search(state.request);
        requireHits(result, state.expectedHits);
        return result;
    }

    /**
     * Measures public exact search with active-barrel scaling over reopened persistent state.
     *
     * @param state trial-owned active-barrel scaling fixture
     * @return checked search result for the selected fixture query
     */
    @Benchmark
    public SearchResult activeBarrelScalingPersistentSearch(final ScalingSearchState state) {
        final SearchResult result = state.kernel.search(state.request);
        requireHits(result, state.expectedHits);
        return result;
    }

    /**
     * Measures warm-cache exact search over the G11 {@code MEDIUM_PERSISTENT} profile shape.
     *
     * @param state trial-owned medium persistent profile fixture
     * @return checked search result for the selected fixture query
     */
    @Benchmark
    public SearchResult publicMediumPersistentProfileWarmSearch(final MediumPersistentProfileSearchState state) {
        final SearchResult result = state.kernel.search(state.request);
        requireHits(result, state.expectedHits);
        return result;
    }

    /** Trial-scoped reopened persistent search fixture. */
    @State(Scope.Thread)
    public static class SearchState {

        /** Number of active one-document persistent barrels in the reopened state. */
        @Param({"16"})
        public int activeBarrelCount;

        /** LiveDocs profile applied before the measured search methods. */
        @Param({"ALL", "SPARSE_DELETED"})
        public String liveDocsDensity;

        /** Query mode used by the measured search methods. */
        @Param({"HIT", "MISS"})
        public String queryMode;

        /** Number of retained top hits. */
        @Param({"10"})
        public int topK;

        /** Resident exact search decode batch size. */
        @Param({"16"})
        public int batchSize;

        /** Background deterministic term cardinality used by generated benchmark documents. */
        @Param({"128"})
        public int termCardinality;

        private Path root;
        private ResidentTankerKernel kernel;
        private SearchRequest request;
        private long expectedHits;

        /**
         * Builds persistent storage, optionally publishes deletes, and reopens it for search.
         *
         * @throws IOException if fixture publication or reopen fails
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.request = request(this.queryMode, this.topK);
            requireSupportedLiveDocsDensity(this.liveDocsDensity);
            try {
                this.root = ResidentPersistentBenchmarkData.createRoot("search");
                switch (this.liveDocsDensity) {
                    case "ALL" -> ResidentPersistentBenchmarkData.prepareSeededRoot(
                                this.root,
                                this.activeBarrelCount,
                                this.termCardinality,
                                "DENSE",
                                this.batchSize);
                    case "SPARSE_DELETED" -> ResidentPersistentBenchmarkData.prepareDeletedRoot(
                                this.root,
                                this.activeBarrelCount,
                                this.termCardinality,
                                this.batchSize);
                    default -> throw new IllegalStateException("Validated liveDocsDensity was not handled.");
                }
                this.kernel = ResidentPersistentBenchmarkData.openPersistent(this.root, this.batchSize, this.termCardinality);
                this.expectedHits = this.kernel.search(this.request).totalHits();
            } catch (IOException failure) {
                cleanAfterFailedSetup(failure);
                throw failure;
            }
        }

        /**
         * Closes reopened state and removes the benchmark root.
         *
         * @throws IOException if closing or cleanup fails
         */
        @TearDown(Level.Trial)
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

    /** Trial-scoped public facade search fixture focused on active-barrel scaling. */
    @State(Scope.Thread)
    public static class ScalingSearchState {

        /** Number of active one-document persistent barrels in the reopened state. */
        @Param({"1", "16", "64"})
        public int activeBarrelCount;

        /** Number of retained top hits. */
        @Param({"10"})
        public int topK;

        /** Resident exact search decode batch size. */
        @Param({"16"})
        public int batchSize;

        /** Background deterministic term cardinality used by generated benchmark documents. */
        @Param({"128"})
        public int termCardinality;

        private Path root;
        private ResidentTankerKernel kernel;
        private SearchRequest request;
        private long expectedHits;

        /**
         * Builds and reopens persistent storage for public active-barrel search scaling.
         *
         * @throws IOException if fixture publication or reopen fails
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.request = ResidentPersistentBenchmarkData.hitRequest(this.topK);
            try {
                this.root = ResidentPersistentBenchmarkData.createRoot("search-scaling");
                ResidentPersistentBenchmarkData.prepareSeededRoot(
                        this.root,
                        this.activeBarrelCount,
                        this.termCardinality,
                        "DENSE",
                        this.batchSize);
                this.kernel = ResidentPersistentBenchmarkData.openPersistent(this.root, this.batchSize, this.termCardinality);
                this.expectedHits = this.kernel.search(this.request).totalHits();
            } catch (IOException failure) {
                cleanAfterFailedSetup(failure);
                throw failure;
            }
        }

        /**
         * Closes reopened state and removes the benchmark root.
         *
         * @throws IOException if closing or cleanup fails
         */
        @TearDown(Level.Trial)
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

    /** Trial-scoped reopened persistent search fixture for the G11 {@code MEDIUM_PERSISTENT} profile. */
    @State(Scope.Thread)
    public static class MediumPersistentProfileSearchState {

        /** Number of retained top hits. */
        @Param({"10"})
        public int topK;

        /** Search decode batch size used by the reopened public persistent kernel. */
        @Param({"16"})
        public int batchSize;

        private Path root;
        private ResidentTankerKernel kernel;
        private SearchRequest request;
        private long expectedHits;

        /**
         * Builds the profile-shaped persistent root and reopens it for warm-cache exact search.
         *
         * @throws IOException if fixture publication or reopen fails
         */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.request = ResidentPersistentBenchmarkData.b9ExactCommonRequest(this.topK);
            try {
                this.root = ResidentPersistentBenchmarkData.createRoot("b9j-medium-persistent");
                ResidentPersistentBenchmarkData.prepareB9ProfileRoot(
                        this.root,
                        ResidentB9WorkloadProfiles.ProfileId.MEDIUM_PERSISTENT,
                        this.batchSize);
                this.kernel = ResidentPersistentBenchmarkData.openB9ProfilePersistent(
                        this.root,
                        ResidentB9WorkloadProfiles.ProfileId.MEDIUM_PERSISTENT,
                        this.batchSize);
                final ResidentB9WorkloadProfiles.WorkloadProfile profile =
                        ResidentB9WorkloadProfiles.profile(ResidentB9WorkloadProfiles.ProfileId.MEDIUM_PERSISTENT);
                ResidentB9PersistentProfileFixture.requireSidecarShape(
                        this.root,
                        this.kernel.activeManifest(),
                        profile);
                this.expectedHits = this.kernel.search(this.request).totalHits();
                if (this.expectedHits <= 0L) {
                    throw new IllegalStateException("B9j medium persistent profile produced no exact-search hits.");
                }
            } catch (IOException failure) {
                cleanAfterFailedSetup(failure);
                throw failure;
            }
        }

        /**
         * Closes reopened state and removes the benchmark root.
         *
         * @throws IOException if closing or cleanup fails
         */
        @TearDown(Level.Trial)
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

    private static SearchRequest request(final String queryMode, final int topK) {
        return switch (queryMode) {
            case "HIT" -> ResidentPersistentBenchmarkData.hitRequest(topK);
            case "MISS" -> ResidentPersistentBenchmarkData.missRequest(topK);
            default -> throw new IllegalArgumentException("Unsupported queryMode: " + queryMode);
        };
    }

    private static void requireSupportedLiveDocsDensity(final String liveDocsDensity) {
        switch (liveDocsDensity) {
            case "ALL", "SPARSE_DELETED" -> {
                return;
            }
            default -> throw new IllegalArgumentException("Unsupported liveDocsDensity: " + liveDocsDensity);
        }
    }

    private static void requireHits(final SearchResult result, final long expectedHits) {
        if (result.totalHits() != expectedHits) {
            throw new IllegalStateException("Unexpected persistent search hit count: " + result.totalHits());
        }
    }
}

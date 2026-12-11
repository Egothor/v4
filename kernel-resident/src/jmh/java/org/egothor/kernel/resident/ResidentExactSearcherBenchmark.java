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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddResult;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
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
 * JMH benchmarks for resident exact-query execution over immutable in-memory barrels.
 *
 * <p>The benchmark data is generated deterministically during trial setup. Public API benchmarks
 * deliberately include request-local buffers, collector construction, cursor allocation, and
 * {@link SearchResult} materialization. Steady-state benchmarks use prebuilt readers, precomputed
 * numeric field-term keys, reusable primitive decode buffers, and reusable collector storage so
 * measurements can distinguish public API allocation from resident exact-query hot-path work.
 * Allocation-sensitive runs should be executed with the JMH GC profiler, for example
 * {@code -prof gc}.</p>
 *
 * <p>The class-level JMH annotations are aligned with the module-local Gradle JMH configuration so
 * standalone, IDE, and Gradle executions use the same default fork count and time unit unless a
 * command line overrides them.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentExactSearcherBenchmark {

    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = analyzerId("resident-exact-searcher-benchmark");
    private static final String FIELD_NAME = "body";
    private static final String HIT_TERM = "alpha";
    private static final String MISS_TERM = "absentterm";
    private static final int DEFAULT_BATCH_SIZE = 128;

    private static AnalyzerId analyzerId(final String name) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of("fixture", name)),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();
    }

    /**
     * Measures resident posting index construction performed by {@link ResidentBarrelReader}.
     *
     * @param state deterministic sealed barrel fixture
     * @return reader whose construction built the resident posting index
     */
    @Benchmark
    public ResidentBarrelReader constructReaderFromSealedBarrel(final IndexBuildState state) {
        return new ResidentBarrelReader(1L, state.barrel);
    }

    /**
     * Measures exact hit lookup and primitive posting-slice decoding without result materialization.
     *
     * @param state lookup fixture with one resident reader
     * @return consumed posting checksum to prevent dead-code elimination
     */
    @Benchmark
    public long lookupAndDecodePostingSliceHit(final LookupState state) {
        final PostingCursor cursor = state.reader.lookup(state.hitKey);
        return decodeAll(cursor, state.localDocIds, state.frequencies);
    }

    /**
     * Measures exact miss lookup through the numeric dictionary and empty cursor path.
     *
     * @param state lookup fixture with one resident reader
     * @return consumed posting checksum, normally {@code 0}
     */
    @Benchmark
    public long lookupAndDecodePostingSliceMiss(final LookupState state) {
        final PostingCursor cursor = state.reader.lookup(state.missKey);
        return decodeAll(cursor, state.localDocIds, state.frequencies);
    }

    /**
     * Measures public API allocation for a single-barrel exact search where the query term is
     * present.
     *
     * @param state single-barrel search fixture
     * @return immutable search result produced by the resident exact searcher
     */
    @Benchmark
    public SearchResult publicApiSearchSingleBarrelHit(final SearchState state) {
        return state.searcher.search(state.hitRequest, state.readers);
    }

    /**
     * Measures public API allocation for a single-barrel exact search where the query term is
     * absent.
     *
     * @param state single-barrel search fixture
     * @return immutable empty search result produced by the resident exact searcher
     */
    @Benchmark
    public SearchResult publicApiSearchSingleBarrelMiss(final SearchState state) {
        return state.searcher.search(state.missRequest, state.readers);
    }

    /**
     * Measures public API allocation for fan-out over multiple resident readers with deterministic
     * hit/miss barrel mixes.
     *
     * @param state multi-reader fan-out fixture
     * @return immutable search result produced by the resident exact searcher
     */
    @Benchmark
    public SearchResult publicApiSearchFanOutMixedHitMiss(final FanOutState state) {
        return state.searcher.search(state.hitRequest, state.readers);
    }

    /**
     * Measures public API allocation for resident search with deterministic live-document
     * filtering.
     *
     * @param state live-document filtering fixture
     * @return immutable search result produced by the resident exact searcher
     */
    @Benchmark
    public SearchResult publicApiSearchWithLiveDocsFiltering(final LiveDocsState state) {
        return state.searcher.search(state.hitRequest, state.readers);
    }

    /**
     * Measures public API allocation for repeated term emissions aggregated into frequency-bearing
     * resident postings.
     *
     * @param state duplicate-frequency search fixture
     * @return immutable search result produced by the resident exact searcher
     */
    @Benchmark
    public SearchResult publicApiSearchDuplicateFrequency(final DuplicateFrequencyState state) {
        return state.searcher.search(state.hitRequest, state.readers);
    }

    /**
     * Measures steady-state resident exact search without public result materialization.
     *
     * <p>The benchmark reuses decode buffers and collector storage. It still includes the production
     * {@link ResidentBarrelReader#lookup(FieldTermKey)} cursor creation performed for each searched
     * reader.</p>
     *
     * @param state steady-state resident search fixture
     * @param blackhole JMH blackhole retaining mutable collector state
     * @return live hit count admitted from decoded posting batches
    */
    @Benchmark
    public long steadyStateExactSearchHit(final SteadyStateSearchState state, final Blackhole blackhole) {
        state.collector.reset();
        long totalHits = 0L;
        for (int readerIndex = 0; readerIndex < state.readers.size(); readerIndex++) {
            final ResidentBarrelReader reader = state.readers.get(readerIndex);
            final PostingCursor cursor = reader.lookup(state.hitKey);
            int decoded = cursor.decodeNext(state.localDocIds, state.frequencies);
            while (decoded > 0) {
                totalHits += state.collector.offerBatch(
                        reader.barrelId(),
                        readerIndex,
                        state.localDocIds,
                        state.frequencies,
                        reader.liveDocs(),
                        decoded);
                decoded = cursor.decodeNext(state.localDocIds, state.frequencies);
            }
        }
        blackhole.consume(state.collector);
        return totalHits;
    }

    /**
     * Measures construction and array zeroing cost for the resident top-K collector.
     *
     * @param state top-K collector fixture
     * @return newly constructed collector
     */
    @Benchmark
    public ResidentTopKCollector constructTopKCollector(final TopKState state) {
        return new ResidentTopKCollector(state.topK);
    }

    /**
     * Measures steady-state primitive batch admission into a reusable resident top-K collector.
     *
     * @param state top-K collector fixture
     * @param blackhole JMH blackhole used to retain collector state
     * @return live hit count admitted from the batch
     */
    @Benchmark
    public long steadyStateTopKCollectorBatchOfferSelection(final TopKState state, final Blackhole blackhole) {
        state.collector.reset();
        final long liveHits = state.collector.offerBatch(
                0L,
                0,
                state.localDocIds,
                state.frequencies,
                state.liveDocs,
                state.localDocIds.length);
        blackhole.consume(state.collector);
        return liveHits;
    }

    /**
     * State for measuring resident posting index construction cost.
     */
    @State(Scope.Thread)
    public static class IndexBuildState {

        /** Number of documents in the sealed resident barrel. */
        @Param({"1024", "4096"})
        public int documentsPerBarrel;

        /** Number of background terms used to vary document content. */
        @Param({"128", "512"})
        public int termCardinality;

        /** Number of repeated emissions of the exact hit term per hit document. */
        @Param({"1", "4"})
        public int duplicateTermFrequency;

        private ResidentBarrel barrel;

        /** Builds the immutable resident barrel fixture once for each parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            this.barrel = BenchmarkData.buildBarrel(
                    this.documentsPerBarrel,
                    this.termCardinality,
                    this.duplicateTermFrequency,
                    HitDistribution.DENSE);
        }
    }

    /**
     * State for numeric lookup and posting-slice decode benchmarks.
     */
    @State(Scope.Thread)
    public static class LookupState {

        /** Number of documents in the resident barrel. */
        @Param({"4096"})
        public int documentsPerBarrel;

        /** Number of background terms used to vary document content. */
        @Param({"512"})
        public int termCardinality;

        /** Number of repeated emissions of the exact hit term per hit document. */
        @Param({"1", "4"})
        public int duplicateTermFrequency;

        /** Posting density for the exact hit term inside the resident barrel. */
        @Param({"DENSE", "SPARSE"})
        public String postingDensity;

        /** Number of postings decoded per cursor call. */
        @Param({"16", "128", "512"})
        public int batchSize;

        private FieldTermKey hitKey;
        private FieldTermKey missKey;
        private ResidentBarrelReader reader;
        private int[] localDocIds;
        private int[] frequencies;

        /** Builds the lookup fixture once for each parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
            this.hitKey = BenchmarkData.key(hash, HIT_TERM);
            this.missKey = BenchmarkData.key(hash, MISS_TERM);
            final ResidentBarrel barrel = BenchmarkData.buildBarrel(
                    this.documentsPerBarrel,
                    this.termCardinality,
                    this.duplicateTermFrequency,
                    HitDistribution.valueOf(this.postingDensity));
            this.reader = new ResidentBarrelReader(1L, barrel);
            this.localDocIds = new int[this.batchSize];
            this.frequencies = new int[this.batchSize];
        }
    }

    /**
     * State for single-reader exact search benchmarks.
     */
    @State(Scope.Thread)
    public static class SearchState {

        /** Number of documents in the resident barrel. */
        @Param({"4096"})
        public int documentsPerBarrel;

        /** Number of background terms used to vary document content. */
        @Param({"512"})
        public int termCardinality;

        /** Number of repeated emissions of the exact hit term per hit document. */
        @Param({"1", "4"})
        public int duplicateTermFrequency;

        /** Posting density for the exact hit term inside the resident barrel. */
        @Param({"DENSE", "SPARSE"})
        public String postingDensity;

        /** Number of retained hits. */
        @Param({"10", "100"})
        public int topK;

        /** Number of postings decoded per cursor call. */
        @Param({"16", "128", "512"})
        public int batchSize;

        private SearchRequest hitRequest;
        private SearchRequest missRequest;
        private ResidentExactSearcher searcher;
        private List<ResidentBarrelReader> readers;

        /** Builds the single-reader search fixture once for each parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
            this.hitRequest = new SearchRequest(new ExactTermQuery(BenchmarkData.key(hash, HIT_TERM)), this.topK);
            this.missRequest = new SearchRequest(new ExactTermQuery(BenchmarkData.key(hash, MISS_TERM)), this.topK);
            this.searcher = new ResidentExactSearcher(this.batchSize);
            final ResidentBarrel barrel = BenchmarkData.buildBarrel(
                    this.documentsPerBarrel,
                    this.termCardinality,
                    this.duplicateTermFrequency,
                    HitDistribution.valueOf(this.postingDensity));
            this.readers = List.of(new ResidentBarrelReader(1L, barrel));
        }
    }

    /**
     * State for multi-reader fan-out search benchmarks.
     */
    @State(Scope.Thread)
    public static class FanOutState {

        /** Number of resident readers searched per request. */
        @Param({"1", "8", "32"})
        public int readerCount;

        /** Number of documents in each resident barrel. */
        @Param({"1024"})
        public int documentsPerBarrel;

        /** Number of background terms used to vary document content. */
        @Param({"256"})
        public int termCardinality;

        /** Hit distribution across searched barrels. */
        @Param({"ALL_HIT", "HALF_HIT", "SPARSE_HIT", "ALL_MISS"})
        public String hitMissQueryRatio;

        /** Number of retained hits. */
        @Param({"10"})
        public int topK;

        private SearchRequest hitRequest;
        private ResidentExactSearcher searcher;
        private List<ResidentBarrelReader> readers;

        /** Builds the fan-out fixture once for each parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
            this.hitRequest = new SearchRequest(new ExactTermQuery(BenchmarkData.key(hash, HIT_TERM)), this.topK);
            this.searcher = new ResidentExactSearcher(DEFAULT_BATCH_SIZE);
            final List<ResidentBarrelReader> builtReaders = new ArrayList<>(this.readerCount);
            for (int index = 0; index < this.readerCount; index++) {
                final HitDistribution distribution = distributionForReader(index, this.hitMissQueryRatio);
                final ResidentBarrel barrel = BenchmarkData.buildBarrel(
                        this.documentsPerBarrel,
                        this.termCardinality,
                        1,
                        distribution);
                builtReaders.add(new ResidentBarrelReader(index, barrel));
            }
            this.readers = List.copyOf(builtReaders);
        }
    }

    /**
     * State for steady-state resident exact search benchmarks.
     */
    @State(Scope.Thread)
    public static class SteadyStateSearchState {

        /** Number of resident readers searched per request. */
        @Param({"1", "8"})
        public int readerCount;

        /** Number of documents in each resident barrel. */
        @Param({"1024"})
        public int documentsPerBarrel;

        /** Number of background terms used to vary document content. */
        @Param({"256"})
        public int termCardinality;

        /** Number of repeated emissions of the exact hit term per hit document. */
        @Param({"1", "4"})
        public int duplicateTermFrequency;

        /** Posting density for the exact hit term inside hit barrels. */
        @Param({"DENSE", "SPARSE"})
        public String postingDensity;

        /** Live-document density applied to decoded postings. */
        @Param({"ALL", "EVERY_4_DELETED"})
        public String liveDocsDensity;

        /** Number of retained hits. */
        @Param({"10", "100"})
        public int topK;

        /** Number of postings decoded per cursor call. */
        @Param({"16", "128", "512"})
        public int batchSize;

        private FieldTermKey hitKey;
        private ResidentTopKCollector collector;
        private List<ResidentBarrelReader> readers;
        private int[] localDocIds;
        private int[] frequencies;

        /** Builds the steady-state exact search fixture once for each parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
            this.hitKey = BenchmarkData.key(hash, HIT_TERM);
            this.collector = new ResidentTopKCollector(this.topK);
            this.localDocIds = new int[this.batchSize];
            this.frequencies = new int[this.batchSize];
            final List<ResidentBarrelReader> builtReaders = new ArrayList<>(this.readerCount);
            for (int index = 0; index < this.readerCount; index++) {
                final ResidentBarrel barrel = BenchmarkData.buildBarrel(
                        this.documentsPerBarrel,
                        this.termCardinality,
                        this.duplicateTermFrequency,
                        HitDistribution.valueOf(this.postingDensity));
                final LiveDocsView liveDocs = BenchmarkData.liveDocs(this.documentsPerBarrel, this.liveDocsDensity);
                builtReaders.add(new ResidentBarrelReader(index, barrel, liveDocs));
            }
            this.readers = List.copyOf(builtReaders);
        }
    }

    /**
     * State for live-document filtering benchmarks.
     */
    @State(Scope.Thread)
    public static class LiveDocsState {

        /** Number of documents in the resident barrel. */
        @Param({"4096"})
        public int documentsPerBarrel;

        /** Live-document density applied to decoded postings. */
        @Param({"ALL", "EVERY_4_DELETED", "CLUSTERED_HALF_DELETED"})
        public String liveDocsDensity;

        /** Number of retained hits. */
        @Param({"100"})
        public int topK;

        private SearchRequest hitRequest;
        private ResidentExactSearcher searcher;
        private List<ResidentBarrelReader> readers;

        /** Builds the live-doc fixture once for each parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
            this.hitRequest = new SearchRequest(new ExactTermQuery(BenchmarkData.key(hash, HIT_TERM)), this.topK);
            this.searcher = new ResidentExactSearcher(DEFAULT_BATCH_SIZE);
            final ResidentBarrel barrel = BenchmarkData.buildBarrel(
                    this.documentsPerBarrel,
                    512,
                    1,
                    HitDistribution.DENSE);
            final LiveDocsView liveDocs = BenchmarkData.liveDocs(this.documentsPerBarrel, this.liveDocsDensity);
            this.readers = List.of(new ResidentBarrelReader(1L, barrel, liveDocs));
        }
    }

    /**
     * State for duplicate-frequency search benchmarks.
     */
    @State(Scope.Thread)
    public static class DuplicateFrequencyState {

        /** Number of documents in the resident barrel. */
        @Param({"4096"})
        public int documentsPerBarrel;

        /** Number of repeated emissions of the exact hit term per document. */
        @Param({"1", "4", "16"})
        public int duplicateTermFrequency;

        /** Number of retained hits. */
        @Param({"10", "100"})
        public int topK;

        private SearchRequest hitRequest;
        private ResidentExactSearcher searcher;
        private List<ResidentBarrelReader> readers;

        /** Builds the duplicate-frequency fixture once for each parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
            this.hitRequest = new SearchRequest(new ExactTermQuery(BenchmarkData.key(hash, HIT_TERM)), this.topK);
            this.searcher = new ResidentExactSearcher(DEFAULT_BATCH_SIZE);
            final ResidentBarrel barrel = BenchmarkData.buildBarrel(
                    this.documentsPerBarrel,
                    512,
                    this.duplicateTermFrequency,
                    HitDistribution.DENSE);
            this.readers = List.of(new ResidentBarrelReader(1L, barrel));
        }
    }

    /**
     * State for direct top-K batch admission benchmarks.
     */
    @State(Scope.Thread)
    public static class TopKState {

        /** Number of decoded records offered as one primitive batch. */
        @Param({"128", "4096"})
        public int batchCount;

        /** Number of retained hits. */
        @Param({"10", "100", "1000"})
        public int topK;

        /** Live-document density applied during collector admission. */
        @Param({"ALL", "EVERY_4_DELETED", "CLUSTERED_HALF_DELETED"})
        public String liveDocsDensity;

        private int[] localDocIds;
        private int[] frequencies;
        private LiveDocsView liveDocs;
        private ResidentTopKCollector collector;

        /** Builds the primitive top-K input batch once for each parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            this.localDocIds = new int[this.batchCount];
            this.frequencies = new int[this.batchCount];
            for (int index = 0; index < this.batchCount; index++) {
                this.localDocIds[index] = index;
                this.frequencies[index] = 1 + (index & 15);
            }
            this.liveDocs = BenchmarkData.liveDocs(this.batchCount, this.liveDocsDensity);
            this.collector = new ResidentTopKCollector(this.topK);
        }
    }

    private static long decodeAll(final PostingCursor cursor, final int[] localDocIds, final int[] frequencies) {
        long checksum = 0L;
        int decoded = cursor.decodeNext(localDocIds, frequencies);
        while (decoded > 0) {
            for (int index = 0; index < decoded; index++) {
                checksum += localDocIds[index];
                checksum += frequencies[index];
            }
            decoded = cursor.decodeNext(localDocIds, frequencies);
        }
        return checksum;
    }

    private static HitDistribution distributionForReader(final int index, final String hitMissQueryRatio) {
        return switch (hitMissQueryRatio) {
            case "ALL_HIT" -> HitDistribution.DENSE;
            case "HALF_HIT" -> (index & 1) == 0 ? HitDistribution.DENSE : HitDistribution.NONE;
            case "SPARSE_HIT" -> HitDistribution.SPARSE;
            case "ALL_MISS" -> HitDistribution.NONE;
            default -> throw new IllegalArgumentException("Unsupported hitMissQueryRatio: " + hitMissQueryRatio);
        };
    }

    /**
     * Synthetic hit-density model for benchmark corpus generation.
     *
     * <p>This controls whether synthetic documents are considered exact hits:
     * dense populations generate hits for every document, sparse populations
     * generate periodic hits, and none generates no hit terms.</p>
     */
    private enum HitDistribution {
        DENSE,
        SPARSE,
        NONE
    }

    /**
     * Shared fixture factory and utility surface for benchmark setup and input synthesis.
     *
     * <p>All benchmark states use this type for deterministic barrel construction,
     * synthetic document generation, and reusable document hash helpers.</p>
     */
    private static final class BenchmarkData {

        /**
         * Utility class; prevents instantiation.
         */
        private BenchmarkData() {
        }

        static ResidentBarrel buildBarrel(
                final int documentsPerBarrel,
                final int termCardinality,
                final int duplicateTermFrequency,
                final HitDistribution hitDistribution) {
            final long maxOccurrences = (long) documentsPerBarrel * (duplicateTermFrequency + 4L);
            final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(
                    documentsPerBarrel,
                    maxOccurrences,
                    termCardinality + 8));
            final DocumentIngestCompiler compiler = compiler(documentsPerBarrel, duplicateTermFrequency);
            for (int doc = 0; doc < documentsPerBarrel; doc++) {
                final DocumentInput document = document(doc, termCardinality, duplicateTermFrequency, hitDistribution);
                final BarrelAddResult result = assembler.tryAdd(compiler.compile(document));
                if (result.status() != BarrelAddStatus.ADDED) {
                    throw new IllegalStateException("Benchmark resident barrel capacity rejected generated document.");
                }
            }
            return assembler.seal();
        }

        static FieldTermKey key(final Fnv1aTermHashFunction hash, final String term) {
            final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
            final TermHash termHash = hash.hash(ANALYZER_ID, bytes, 0, bytes.length);
            return FieldTermKey.of(FIELD_ID, termHash);
        }

        static LiveDocsView liveDocs(final int maxDoc, final String liveDocsDensity) {
            return switch (liveDocsDensity) {
                case "ALL" -> new ResidentAllLiveDocs(maxDoc);
                case "EVERY_4_DELETED" -> new PatternLiveDocs(maxDoc, LivePattern.EVERY_4_DELETED);
                case "CLUSTERED_HALF_DELETED" -> new PatternLiveDocs(maxDoc, LivePattern.CLUSTERED_HALF_DELETED);
                default -> throw new IllegalArgumentException("Unsupported liveDocsDensity: " + liveDocsDensity);
            };
        }

        private static DocumentIngestCompiler compiler(
                final int documentsPerBarrel,
                final int duplicateTermFrequency) {
            final IngestProfile profile = new IngestProfile(
                    Math.max(32, duplicateTermFrequency + 4),
                    Math.max(1024, documentsPerBarrel * Math.max(8, duplicateTermFrequency + 4)),
                    8,
                    1023,
                    org.egothor.kernel.ingest.DroppedTokenPolicy.REMOVE_POSITION,
                    org.egothor.kernel.ingest.FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
            final StaticFieldProjectionPlan plan = new StaticFieldProjectionPlan(List.of(new FieldProjection(
                    FIELD_NAME,
                    FIELD_ID,
                    ANALYZER_ID,
                    0,
                    AcceptAllTokenAdmissionPolicy.INSTANCE,
                    IdentityVariantProducer.INSTANCE)));
            return DocumentIngestCompiler.create(plan, new Fnv1aTermHashFunction(), profile);
        }

        private static DocumentInput document(
                final int doc,
                final int termCardinality,
                final int duplicateTermFrequency,
                final HitDistribution hitDistribution) {
            final StringBuilder builder = new StringBuilder(96);
            if (hasHit(doc, hitDistribution)) {
                for (int repeat = 0; repeat < duplicateTermFrequency; repeat++) {
                    appendToken(builder, HIT_TERM);
                }
            }
            appendToken(builder, token(doc, termCardinality));
            appendToken(builder, token(doc * 31 + 7, termCardinality));
            appendToken(builder, token(doc * 17 + 11, termCardinality));
            return DocumentInput.withDocumentMetadata(
                    "doc-" + doc,
                    List.of(new DocumentField(FIELD_NAME, builder.toString().getBytes(StandardCharsets.UTF_8))),
                    DocumentMetadata.utf8("doc-" + doc));
        }

        private static boolean hasHit(final int doc, final HitDistribution hitDistribution) {
            return switch (hitDistribution) {
                case DENSE -> true;
                case SPARSE -> (doc & 7) == 0;
                case NONE -> false;
            };
        }

        private static String token(final int value, final int termCardinality) {
            return "term" + Math.floorMod(value, termCardinality);
        }

        private static void appendToken(final StringBuilder builder, final String token) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(token);
        }
    }

    /**
     * Synthetic live-document density profile used by the benchmark live-doc implementations.
     */
    private enum LivePattern {
        EVERY_4_DELETED,
        CLUSTERED_HALF_DELETED
    }

    /**
     * Deterministic live-doc projection used to model fixed live/deleted patterns.
     *
     * <p>Patterns are evaluated by index arithmetic, so the mapping is constant-time
     * and stable across benchmark runs.</p>
     */
    private static final class PatternLiveDocs implements LiveDocsView {

        private final int maxDoc;
        private final LivePattern pattern;
        private final int liveCount;

        /**
         * Creates a deterministic pattern-backed live-doc view.
         *
         * @param maxDoc maximum local document identifier plus one
         * @param pattern live/deleted pattern applied to every local document identifier
         */
        private PatternLiveDocs(final int maxDoc, final LivePattern pattern) {
            if (maxDoc < 0) {
                throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
            }
            this.maxDoc = maxDoc;
            this.pattern = pattern;
            this.liveCount = countLive(maxDoc, pattern);
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the benchmark live-doc range: " + localDocId);
            }
            return switch (this.pattern) {
                case EVERY_4_DELETED -> (localDocId & 3) != 0;
                case CLUSTERED_HALF_DELETED -> localDocId < (this.maxDoc >>> 1);
            };
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public int liveCount() {
            return this.liveCount;
        }

        private static int countLive(final int maxDoc, final LivePattern pattern) {
            int count = 0;
            for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
                final boolean live = switch (pattern) {
                    case EVERY_4_DELETED -> (localDocId & 3) != 0;
                    case CLUSTERED_HALF_DELETED -> localDocId < (maxDoc >>> 1);
                };
                if (live) {
                    count++;
                }
            }
            return count;
        }
    }
}

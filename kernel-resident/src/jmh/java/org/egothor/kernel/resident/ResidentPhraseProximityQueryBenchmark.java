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
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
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
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * JMH source coverage for Gamma G9 resident public phrase/proximity query-string scoring.
 *
 * <p>The benchmark fixtures build deterministic positional fields during setup. The in-memory
 * fixture covers resident adapter/provider execution without persistent I/O. The persistent fixture
 * writes positional evidence, reopens the index, and then measures public query-string phrase and
 * proximity searches over reopened `.gdbpos` random-access position records for candidate
 * documents. G9 phrase/proximity scoring uses verified match counts as tf and estimated virtual df
 * diagnostics; these sources are compile-only milestone coverage and do not claim production
 * benchmark results.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPhraseProximityQueryBenchmark {

    private static final int FIELD_ID = 2;
    private static final String FIELD_NAME = "body";
    private static final AnalyzerProfileDescriptor ANALYZER = analyzer();
    private static final AnalyzerId ANALYZER_ID = ANALYZER.analyzerId();
    private static final Fnv1aTermHashFunction HASH = new Fnv1aTermHashFunction();

    /**
     * Measures public in-memory phrase/proximity query-string execution through resident adapters.
     *
     * @param state deterministic in-memory resident fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult inMemoryPhraseProximitySearch(final InMemoryState state) {
        final SearchResult result = state.kernel.search(state.query, state.topK, state.options);
        requireHits(result, state.expectedHits);
        return result;
    }

    /**
     * Measures exact query-string search on positional fields as a position-free regression source.
     *
     * @param state deterministic in-memory resident fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult inMemoryExactPositionFreeRegression(final InMemoryState state) {
        final SearchResult result = state.kernel.search("alpha", state.topK, state.options);
        requirePositiveHits(result);
        return result;
    }

    /**
     * Measures public phrase/proximity query-string execution after persistent reopen.
     *
     * @param state deterministic reopened persistent fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult reopenedPersistentPhraseProximitySearch(final PersistentState state) {
        final SearchResult result = state.kernel.search(state.query, state.topK, state.options);
        requireHits(result, state.expectedHits);
        return result;
    }

    /**
     * Measures exact query-string search after persistent reopen with positional evidence present.
     *
     * @param state deterministic reopened persistent fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult reopenedPersistentExactPositionFreeRegression(final PersistentState state) {
        final SearchResult result = state.kernel.search("alpha", state.topK, state.options);
        requirePositiveHits(result);
        return result;
    }

    /**
     * Trial-scoped in-memory phrase/proximity query fixture.
     */
    @State(Scope.Thread)
    public static class InMemoryState {

        /** Query shape under measurement. */
        @Param({"PHRASE", "PROXIMITY", "NEGATIVE_FILTER", "EXACT_AND_PHRASE", "PREFIX_AND_PHRASE", "TOP_N_TIES"})
        public String queryShape;

        /** Active one-document barrel count. */
        @Param({"1", "8", "32"})
        public int activeBarrelCount;

        /** Live-document density applied after indexing. */
        @Param({"ALL_LIVE", "HALF_LIVE"})
        public String liveDocsDensity;

        /** Number of retained public hits. */
        @Param({"10", "100"})
        public int topK;

        private ResidentTankerKernel kernel;
        private SearchOptions options;
        private String query;
        private long expectedHits;

        /**
         * Builds deterministic in-memory positional barrels outside measured operations.
         */
        @Setup(Level.Trial)
        public void setUp() {
            this.options = options();
            this.query = queryForShape(this.queryShape);
            this.kernel = kernel();
            this.kernel.applyMutations(documents(this.activeBarrelCount, this.liveDocsDensity));
            applyDeletesIfNeeded(this.kernel, this.liveDocsDensity);
            this.expectedHits = this.kernel.search(this.query, this.topK, this.options).totalHits();
        }
    }

    /**
     * Trial-scoped reopened persistent phrase/proximity query fixture.
     */
    @State(Scope.Thread)
    public static class PersistentState {

        /** Query shape under measurement. */
        @Param({"PHRASE", "PROXIMITY", "NEGATIVE_FILTER", "EXACT_AND_PHRASE", "PREFIX_AND_PHRASE", "TOP_N_TIES"})
        public String queryShape;

        /** Active one-document barrel count. */
        @Param({"1", "8", "32"})
        public int activeBarrelCount;

        /** Live-document density applied before reopen. */
        @Param({"ALL_LIVE", "HALF_LIVE"})
        public String liveDocsDensity;

        /** Number of retained public hits. */
        @Param({"10", "100"})
        public int topK;

        private Path root;
        private ResidentTankerKernel kernel;
        private SearchOptions options;
        private String query;
        private long expectedHits;

        /**
         * Builds, closes, and reopens deterministic persistent positional barrels outside measured
         * operations.
         *
         * @throws IOException if persistent fixture setup fails
         */
        @Setup(Level.Trial)
        public void setUp() throws IOException {
            this.options = options();
            this.query = queryForShape(this.queryShape);
            this.root = ResidentPersistentBenchmarkData.createRoot("g9-phrase-proximity");
            try (ResidentTankerKernel writer = ResidentTankerKernel.openPersistent(this.root, persistentOptions())) {
                writer.applyMutations(documents(this.activeBarrelCount, this.liveDocsDensity));
                applyDeletesIfNeeded(writer, this.liveDocsDensity);
            }
            this.kernel = ResidentTankerKernel.openPersistent(this.root, persistentOptions());
            this.expectedHits = this.kernel.search(this.query, this.topK, this.options).totalHits();
        }

        /**
         * Closes the reopened kernel and removes the persistent root.
         *
         * @throws IOException if cleanup fails
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.kernel != null) {
                this.kernel.close();
            }
            ResidentPersistentBenchmarkData.deleteRecursively(this.root);
        }
    }

    private static ResidentTankerKernel kernel() {
        return new ResidentTankerKernel(
                projectionPlan(),
                HASH,
                IngestProfile.defaultProfile(),
                barrelConfig(),
                schema(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE);
    }

    private static ResidentPersistentOpenOptions persistentOptions() {
        return ResidentPersistentOpenOptions.defaults(
                projectionPlan(),
                HASH,
                IngestProfile.defaultProfile(),
                barrelConfig(),
                schema(),
                ResidentPersistentCompatibilityMetadata.derive(
                        schema(),
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "g9f-phrase-proximity-jmh",
                        IngestProfile.defaultProfile(),
                        barrelConfig()));
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static ResidentBarrelConfig barrelConfig() {
        return new ResidentBarrelConfig(1, 128, 64);
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        ANALYZER_ID,
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.PREFIX_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(),
                List.of(ANALYZER));
    }

    private static AnalyzerProfileDescriptor analyzer() {
        return new AnalyzerProfileDescriptor(
                "g8f-resident-jmh",
                FormatTokenizerDescriptor.plainText("g8f", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static SearchOptions options() {
        return SearchOptions.defaults().withQueryStringOptions(
                QueryStringSearchOptions.strictDefaultField(FIELD_NAME));
    }

    private static String queryForShape(final String queryShape) {
        return switch (queryShape) {
            case "PHRASE" -> "\"alpha beta\"";
            case "PROXIMITY" -> "[alpha 1 beta]";
            case "NEGATIVE_FILTER" -> "gamma -\"alpha beta\"";
            case "EXACT_AND_PHRASE" -> "gamma \"alpha beta\"";
            case "PREFIX_AND_PHRASE" -> "al* \"beta gamma\"";
            case "TOP_N_TIES" -> "\"alpha beta\" || \"gamma delta\"";
            default -> throw new IllegalArgumentException("Unsupported queryShape: " + queryShape);
        };
    }

    private static List<DocumentMutation> documents(
            final int activeBarrelCount,
            final String liveDocsDensity) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(activeBarrelCount);
        for (int index = 0; index < activeBarrelCount; index++) {
            mutations.add(new AddDocument(document(index, text(index, liveDocsDensity))));
        }
        return mutations;
    }

    private static String text(final int index, final String liveDocsDensity) {
        final String deletionMarker = "HALF_LIVE".equals(liveDocsDensity) && (index & 1) == 1 ? " delete" : "";
        return switch (index & 3) {
            case 0 -> "alpha beta gamma delta" + deletionMarker;
            case 1 -> "gamma alpha beta" + deletionMarker;
            case 2 -> "alpha x beta gamma" + deletionMarker;
            default -> "alpine beta gamma delta" + deletionMarker;
        };
    }

    private static DocumentInput document(final int ordinal, final String body) {
        final String externalId = "doc-" + ordinal;
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static void applyDeletesIfNeeded(
            final ResidentTankerKernel kernel,
            final String liveDocsDensity) {
        if ("HALF_LIVE".equals(liveDocsDensity)) {
            kernel.deleteByQuery(new ExactTermQuery(key("delete")));
        }
    }

    private static FieldTermKey key(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = HASH.hash(ANALYZER_ID, bytes, 0, bytes.length);
        return FieldTermKey.of(FIELD_ID, hash);
    }

    private static void requireHits(final SearchResult result, final long expectedHits) {
        if (result.totalHits() != expectedHits) {
            throw new IllegalStateException("Unexpected phrase/proximity hit count: " + result.totalHits());
        }
    }

    private static void requirePositiveHits(final SearchResult result) {
        if (result.totalHits() <= 0L) {
            throw new IllegalStateException("Expected positive exact-search hit count.");
        }
    }
}

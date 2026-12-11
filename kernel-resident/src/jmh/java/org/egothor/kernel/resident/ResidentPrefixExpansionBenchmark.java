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
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosurePolicy;
import org.egothor.kernel.api.query.PrefixExpansionDegradedExecutionPolicy;
import org.egothor.kernel.api.query.PrefixExpansionOptions;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.CanonicalTermEvidenceMode;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBridge;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadePublicationEntry;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentResourceBounds;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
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
 * JMH source coverage for B8 prefix expansion and Gamma G9 prefix scoring cost surfaces.
 *
 * <p>The fixture builds deterministic data during setup and measures query execution only in
 * benchmark methods. It is compileable benchmark coverage, not production benchmark evidence.
 * Allocation-sensitive runs should use the JMH GC profiler, for example {@code -prof gc}.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPrefixExpansionBenchmark {

    private static final int FIELD_ID = 2;
    private static final String FIELD_NAME = "body";
    private static final AnalyzerProfileDescriptor ANALYZER_PROFILE = analyzerProfile();
    private static final AnalyzerId ANALYZER_ID = ANALYZER_PROFILE.analyzerId();

    /**
     * Measures complete prefix expansion by prefix selectivity and active barrel count.
     *
     * @param state deterministic prefix query fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult completePrefixExpansionBySelectivity(final PrefixState state) {
        return state.kernel.search(state.completeRequest);
    }

    /**
     * Measures FIRST_N prefix expansion by top-N and active barrel count.
     *
     * @param state deterministic prefix query fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult firstNByTopNAndActiveBarrelCount(final PrefixState state) {
        return state.kernel.search(state.firstNRequest);
    }

    /**
     * Measures GLOBAL_IDF_TOP_N by top-N, duplicate-term ratio, and active barrel count.
     *
     * @param state deterministic prefix query fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult globalIdfTopNByDuplicateRatio(final PrefixState state) {
        return state.kernel.search(state.globalIdfRequest);
    }

    /**
     * Measures the explicit independent expanded-term scoring mode on a multi-term prefix query.
     *
     * <p>G9 default scoring intentionally distinguishes independent expanded-term scoring from
     * merged-frequency scoring. This source exists so compile-only and future GC-profiler runs
     * cover the public scoring option surface without claiming production benchmark evidence.</p>
     *
     * @param state deterministic prefix query fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult independentExpandedTermScoringMode(final PrefixState state) {
        return state.kernel.search(state.independentScoringRequest);
    }

    /**
     * Measures the explicit merged-frequency scoring mode on a multi-term prefix query.
     *
     * @param state deterministic prefix query fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult mergedFrequencyScoringMode(final PrefixState state) {
        return state.kernel.search(state.mergedScoringRequest);
    }

    /**
     * Measures diagnostics and accepted-term disclosure policy overhead.
     *
     * @param state deterministic prefix query fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult diagnosticsAndDisclosurePolicy(final PrefixState state) {
        return state.kernel.search(state.diagnosticsRequest);
    }

    /**
     * Measures broad-prefix top-K behavior after liveDocs filtering.
     *
     * @param state deterministic prefix query fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult broadPrefixTopKWithLiveDocsDensity(final PrefixState state) {
        return state.kernel.search(state.broadRequest);
    }

    /**
     * Measures explicit degraded execution over unavailable query-time lexicon barrels.
     *
     * @param state deterministic degraded fixture
     * @return incomplete-recall search result consumed by JMH
     */
    @Benchmark
    public SearchResult degradedUnavailableLexiconBarrels(final DegradedState state) {
        return state.kernel.search(state.request);
    }

    /**
     * Measures mandatory manifest-referenced local lexicon cursor execution.
     *
     * @param state mandatory persistent local lexicon fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult mandatoryLocalLexiconCursorPath(final MandatoryPersistentState state) {
        return state.kernel.search(state.request);
    }

    /**
     * Measures steady-state lazy local lexicon reuse after setup materialization.
     *
     * @param state lazy persistent local lexicon fixture
     * @return search result consumed by JMH
     */
    @Benchmark
    public SearchResult lazyLocalLexiconSteadyStateReusePath(final LazyPersistentState state) {
        return state.kernel.search(state.request);
    }

    /**
     * Exact-query baseline for public options that should not affect exact numeric lookup.
     *
     * @param state deterministic prefix query fixture
     * @return exact search result consumed by JMH
     */
    @Benchmark
    public SearchResult exactQueryBaselineWithPrefixOptionsPresent(final PrefixState state) {
        return state.kernel.search(state.exactRequest);
    }

    /**
     * Main resident prefix fixture.
     */
    @State(Scope.Thread)
    public static class PrefixState {

        /** Active barrel count. */
        @Param({"1", "8", "32"})
        public int activeBarrelCount;

        /** Number of matching prefix terms emitted into each barrel. */
        @Param({"2", "16"})
        public int termsPerPrefix;

        /** Duplicate ratio marker for global IDF top-N fixtures. */
        @Param({"LOW", "HIGH"})
        public String duplicateTermRatio;

        /** Live-document density marker. */
        @Param({"ALL_LIVE", "HALF_LIVE"})
        public String liveDocsDensity;

        /** Diagnostics and disclosure mode marker. */
        @Param({"DISABLED", "COUNTS", "DISCLOSE"})
        public String diagnosticsMode;

        private ResidentTankerKernel kernel;
        private SearchRequest completeRequest;
        private SearchRequest firstNRequest;
        private SearchRequest globalIdfRequest;
        private SearchRequest independentScoringRequest;
        private SearchRequest mergedScoringRequest;
        private SearchRequest diagnosticsRequest;
        private SearchRequest broadRequest;
        private SearchRequest exactRequest;

        /** Builds deterministic resident barrels once per trial. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = volatileKernel(evidenceProjectionPlan(), new ResidentBarrelConfig(1, 256, 128));
            addDocuments(this.kernel, this.activeBarrelCount, this.termsPerPrefix, this.duplicateTermRatio);
            if ("HALF_LIVE".equals(this.liveDocsDensity)) {
                deleteEverySecondDocument(this.kernel, this.activeBarrelCount);
            }
            final int topK = 16;
            final int firstNLimit = Math.min(8, this.termsPerPrefix);
            final SearchOptions firstNOptions = new SearchOptions(PrefixExpansionOptions.firstN(firstNLimit));
            final SearchOptions globalIdfOptions = new SearchOptions(PrefixExpansionOptions.globalIdfTopN(firstNLimit));
            final SearchOptions diagnosticsSearchOptions = diagnosticsOptions(this.diagnosticsMode);
            final SearchOptions broadSearchOptions = new SearchOptions(PrefixExpansionOptions.globalIdfTopN(8));
            this.completeRequest = new SearchRequest(prefix("pfx"), topK);
            this.firstNRequest = new SearchRequest(
                    prefix("pfx"),
                    topK,
                    firstNOptions);
            this.globalIdfRequest = new SearchRequest(
                    prefix("pfx"),
                    topK,
                    globalIdfOptions);
            this.independentScoringRequest = new SearchRequest(
                    prefix("pfx"),
                    topK,
                    new SearchOptions(PrefixExpansionOptions.defaults().withScoringMode(
                            PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY)));
            this.mergedScoringRequest = new SearchRequest(
                    prefix("pfx"),
                    topK,
                    new SearchOptions(PrefixExpansionOptions.defaults().withScoringMode(
                            PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES)));
            this.diagnosticsRequest = new SearchRequest(prefix("pfx"), topK, diagnosticsSearchOptions);
            this.broadRequest = new SearchRequest(prefix("p"), topK, broadSearchOptions);
            this.exactRequest = new SearchRequest(exact("pfx000"), topK, diagnosticsSearchOptions);
        }
    }

    /**
     * Degraded execution fixture with prefix-capable schema and hash-only resident barrels.
     */
    @State(Scope.Thread)
    public static class DegradedState {

        private ResidentTankerKernel kernel;
        private SearchRequest request;

        /** Builds barrels that cannot provide prefix lexicon evidence. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = volatileKernel(noEvidenceProjectionPlan(), new ResidentBarrelConfig(1, 256, 128));
            addDocuments(this.kernel, 8, 4, "LOW");
            final PrefixExpansionOptions options = PrefixExpansionOptions.defaults()
                    .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS);
            this.request = new SearchRequest(prefix("pfx"), 16, new SearchOptions(options));
        }
    }

    /**
     * Mandatory manifest-referenced local lexicon fixture.
     */
    @State(Scope.Thread)
    public static class MandatoryPersistentState extends PersistentState {

        /** Builds a persistent fixture with mandatory local lexicon references. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            setupPersistent(true);
        }

        /**
         * Closes the kernel and removes temporary benchmark files.
         *
         * @throws IOException if the persistent kernel or temporary benchmark directory cannot be
         * closed or removed
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            tearDownPersistent();
        }
    }

    /**
     * Lazy local lexicon reuse fixture.
     */
    @State(Scope.Thread)
    public static class LazyPersistentState extends PersistentState {

        /** Builds and warms a lazy local lexicon fixture. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            setupPersistent(false);
            this.kernel.search(this.request);
        }

        /**
         * Closes the kernel and removes temporary benchmark files.
         *
         * @throws IOException if the persistent kernel or temporary benchmark directory cannot be
         * closed or removed
         */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            tearDownPersistent();
        }
    }

    private static class PersistentState {

        protected Path directory;
        protected ResidentTankerKernel kernel;
        protected SearchRequest request;

        protected void setupPersistent(final boolean mandatory) throws IOException {
            this.directory = Files.createTempDirectory("gdbs-prefix-benchmark-");
            if (mandatory) {
                final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                        sealedBarrel(new ResidentBarrelConfig(16, 256, 128), "pfx000 pfx001 pfx002"));
                final Path barrelFile = ResidentPersistentFacadeBridge.writeEncodedBarrel(this.directory, 0L, 0L, index);
                ResidentPersistentFacadeBridge.publish(
                        this.directory,
                        0L,
                        -1L,
                        1L,
                        List.of(new ResidentPersistentFacadePublicationEntry(
                                0L,
                                0L,
                                barrelFile,
                                new ResidentAllLiveDocs(1),
                                true)),
                        resourceBounds(),
                        compatibility());
                this.kernel = ResidentTankerKernel.openPersistent(this.directory, persistentOptions());
            } else {
                this.kernel = ResidentTankerKernel.openPersistent(this.directory, persistentOptions());
                addDocuments(this.kernel, 1, 8, "LOW");
            }
            this.request = new SearchRequest(prefix("pfx"), 16);
        }

        protected void tearDownPersistent() throws IOException {
            if (this.kernel != null) {
                this.kernel.close();
            }
            if (this.directory != null) {
                deleteRecursively(this.directory);
            }
        }
    }

    private static SearchOptions diagnosticsOptions(final String mode) {
        PrefixExpansionOptions options = PrefixExpansionOptions.defaults();
        if ("DISABLED".equals(mode)) {
            options = options.withDiagnosticsEnabled(false);
        } else if ("DISCLOSE".equals(mode)) {
            options = options.withAcceptedTermDisclosurePolicy(
                    PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES);
        }
        return new SearchOptions(options);
    }

    private static ResidentTankerKernel volatileKernel(
            final FieldProjectionPlan projectionPlan,
            final ResidentBarrelConfig config) {
        return new ResidentTankerKernel(
                projectionPlan,
                hash(),
                IngestProfile.defaultProfile(),
                config,
                schema(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE);
    }

    private static void addDocuments(
            final ResidentTankerKernel kernel,
            final int documentCount,
            final int termsPerPrefix,
            final String duplicateTermRatio) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(documentCount);
        for (int documentIndex = 0; documentIndex < documentCount; documentIndex++) {
            mutations.add(new AddDocument(document("doc-" + documentIndex,
                    body(documentIndex, termsPerPrefix, duplicateTermRatio))));
        }
        kernel.applyMutations(mutations);
    }

    private static String body(
            final int documentIndex,
            final int termsPerPrefix,
            final String duplicateTermRatio) {
        final StringBuilder builder = new StringBuilder(termsPerPrefix * 8 + 16);
        for (int termIndex = 0; termIndex < termsPerPrefix; termIndex++) {
            if (termIndex > 0) {
                builder.append(' ');
            }
            final int suffix = "HIGH".equals(duplicateTermRatio) ? termIndex : documentIndex * termsPerPrefix + termIndex;
            appendTerm(builder, suffix);
        }
        if ((documentIndex & 1) == 0) {
            builder.append(" deletedmarker");
        }
        return builder.toString();
    }

    private static void appendTerm(final StringBuilder builder, final int suffix) {
        builder.append("pfx");
        final int hundreds = (suffix / 100) % 10;
        final int tens = (suffix / 10) % 10;
        final int ones = suffix % 10;
        builder.append((char) ('0' + hundreds))
                .append((char) ('0' + tens))
                .append((char) ('0' + ones));
    }

    private static void deleteEverySecondDocument(final ResidentTankerKernel kernel, final int activeBarrelCount) {
        if (activeBarrelCount > 0) {
            kernel.deleteByQuery(exact("deletedmarker"));
        }
    }

    private static ResidentBarrel sealedBarrel(final ResidentBarrelConfig config, final String body) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(config);
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                evidenceProjectionPlan(),
                hash(),
                IngestProfile.defaultProfile());
        if (assembler.tryAdd(compiler.compile(document("source-0", body))).status() != BarrelAddStatus.ADDED) {
            throw new IllegalStateException("Benchmark fixture document was not accepted.");
        }
        return assembler.seal();
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static PrefixQuery prefix(final String value) {
        return new PrefixQuery(FIELD_ID, value.getBytes(StandardCharsets.UTF_8));
    }

    private static ExactTermQuery exact(final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = hash().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return new ExactTermQuery(FieldTermKey.of(FIELD_ID, hash));
    }

    private static Fnv1aTermHashFunction hash() {
        return new Fnv1aTermHashFunction();
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        ANALYZER_ID,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.PREFIX_SEARCH))),
                List.of(new FieldGroup("_text", List.of(new FieldId(FIELD_ID)))),
                List.of(ANALYZER_PROFILE));
    }

    private static AnalyzerProfileDescriptor analyzerProfile() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("g1", Map.of("case", "preserve", "tokenizer", "whitespace")),
                List.of(TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.UNDEFINED)),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static FieldProjectionPlan noEvidenceProjectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static FieldProjectionPlan evidenceProjectionPlan() {
        return new EvidenceProjectionPlan();
    }

    private static ResidentPersistentOpenOptions persistentOptions() {
        final ResidentBarrelConfig config = new ResidentBarrelConfig(16, 256, 128);
        return ResidentPersistentOpenOptions.defaults(
                evidenceProjectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                config,
                schema(),
                compatibility());
    }

    private static ResidentPersistentCompatibilityMetadata compatibility() {
        final ResidentBarrelConfig config = new ResidentBarrelConfig(16, 256, 128);
        return ResidentPersistentCompatibilityMetadata.derive(
                schema(),
                "fnv1a-128",
                0,
                "fnv1a-default",
                "prefix-benchmark-projection-v1",
                IngestProfile.defaultProfile(),
                config);
    }

    private static ResidentPersistentResourceBounds resourceBounds() {
        return new ResidentPersistentResourceBounds(
                64,
                4096,
                4096,
                4096,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                64L * 1024L,
                1024L * 1024L,
                8L * 1024L * 1024L,
                64);
    }

    private static void deleteRecursively(final Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        if (Files.isDirectory(path)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(path)) {
                for (final Path child : stream) {
                    deleteRecursively(child);
                }
            }
        }
        Files.deleteIfExists(path);
    }

    private static final class EvidenceProjectionPlan implements FieldProjectionPlan {

        private final StaticFieldProjectionPlan delegate = new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));

        @Override
        public int routeCount(final String sourceFieldName) {
            return this.delegate.routeCount(sourceFieldName);
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            return this.delegate.route(sourceFieldName, routeOrdinal);
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(
                final int targetFieldId,
                final AnalyzerId analyzerId) {
            if (targetFieldId == FIELD_ID && analyzerId.equals(ANALYZER_ID)) {
                return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
            }
            return CanonicalTermEvidenceMode.NONE;
        }
    }
}

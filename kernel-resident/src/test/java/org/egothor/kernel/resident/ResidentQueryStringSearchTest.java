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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.query.execution.ExecutionScoringStatistics;
import org.egothor.kernel.api.query.SearchWindow;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.CanonicalTermEvidenceMode;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentQueryStringSearchTest {

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerProfileDescriptor ANALYZER = analyzer();
    private static final AnalyzerId ANALYZER_ID = ANALYZER.analyzerId();
    private static final Fnv1aTermHashFunction HASH = new Fnv1aTermHashFunction();
    private static final IngestProfile INGEST_PROFILE = IngestProfile.defaultProfile();
    private static final ResidentBarrelConfig BARREL_CONFIG = new ResidentBarrelConfig(16, 128, 64);

    @TempDir
    private Path tempDir;

    @Test
    void candidateSearchDefersPayloadUntilExactGenerationPageMaterialization() {
        try (ResidentTankerKernel kernel = kernel()) {
            addDocuments(kernel, "alpha", "alpha beta", "other");
            final SearchOptions firstTwo = options().withWindow(SearchWindow.first(2));
            final ResidentCandidateWindow candidates = kernel.searchCandidates("alpha", firstTwo);
            final SearchResult direct = kernel.search("alpha", firstTwo);
            assertEquals(2, candidates.size());
            assertEquals(direct.hits().get(0).score(), candidates.score(0));
            assertTrue(candidates.manifestGeneration() >= 0L);
            kernel.validateCandidateSnapshot(candidates.source(), candidates.manifestGeneration());
            assertThrows(NullPointerException.class,
                    () -> kernel.validateCandidateSnapshot(null, candidates.manifestGeneration()));
            assertThrows(IllegalArgumentException.class,
                    () -> kernel.validateCandidateSnapshot(candidates.source(), -1L));
            final ResidentCandidateReference first = new ResidentCandidateReference(
                    candidates.source(), candidates.manifestGeneration(),
                    candidates.barrelOrder(0), candidates.barrelId(0),
                    candidates.barrelGeneration(0), candidates.localDocId(0));
            final ResidentMaterializedCandidate scoreOnly = kernel.materializeCandidates(
                    List.of(first), false, false, false).getFirst();
            assertFalse(scoreOnly.documentKeyPresent());
            assertNull(scoreOnly.documentKey());
            assertNull(scoreOnly.metadata());
            final ResidentMaterializedCandidate withMetadata = kernel.materializeCandidates(
                    List.of(first), false, false, true).getFirst();
            assertNotNull(withMetadata.metadata());
            assertNull(withMetadata.documentKey());
            addDocuments(kernel, "alpha newer");
            assertThrows(IllegalStateException.class,
                    () -> kernel.validateCandidateSnapshot(candidates.source(), candidates.manifestGeneration()));
            assertThrows(IllegalStateException.class,
                    () -> kernel.materializeCandidates(List.of(first), false, false, true));
        }
    }

    @Test
    void candidateSearchRejectsDeepWindowsAndMalformedPageEvidence() {
        try (ResidentTankerKernel kernel = kernel()) {
            addDocuments(kernel, "alpha");
            assertThrows(IllegalArgumentException.class,
                    () -> kernel.searchCandidates("alpha", options().withWindow(SearchWindow.of(2, 1))));
            assertThrows(IllegalArgumentException.class,
                    () -> kernel.searchCandidates("alpha", options().withWindow(SearchWindow.first(1_001))));
            final ResidentCandidateWindow candidates = kernel.searchCandidates("alpha",
                    options().withWindow(SearchWindow.first(1)));
            assertEquals(1, candidates.size());
            final ResidentCandidateReference invalid = new ResidentCandidateReference(
                    candidates.source(), candidates.manifestGeneration(), 999, candidates.barrelId(0),
                    candidates.barrelGeneration(0), candidates.localDocId(0));
            assertThrows(IllegalStateException.class,
                    () -> kernel.materializeCandidates(List.of(invalid), false, false, true));
            assertThrows(IllegalArgumentException.class,
                    () -> kernel.materializeCandidates(List.of(invalid), false, true, false));
        }
    }

    @Test
    void candidateMaterializationSeparatesKeyMarkerFromKeyAndMetadataPayloads() {
        try (ResidentTankerKernel kernel = kernel()) {
            kernel.applyMutations(List.of(new AddDocument(DocumentInput.withDocumentKeyAndMetadata(
                    "doc-key", List.of(new DocumentField(FIELD_NAME,
                            "alpha".getBytes(StandardCharsets.UTF_8))),
                    compositionKey(1), DocumentMetadata.utf8("safe")))));
            final ResidentCandidateWindow candidates = kernel.searchCandidates("alpha",
                    options().withWindow(SearchWindow.first(1)));
            final ResidentCandidateReference first = new ResidentCandidateReference(
                    candidates.source(), candidates.manifestGeneration(),
                    candidates.barrelOrder(0), candidates.barrelId(0),
                    candidates.barrelGeneration(0), candidates.localDocId(0));
            final ResidentMaterializedCandidate marker = kernel.materializeCandidates(
                    List.of(first), true, false, false).getFirst();
            assertTrue(marker.documentKeyPresent());
            assertNull(marker.documentKey());
            assertNull(marker.metadata());
            final ResidentMaterializedCandidate full = kernel.materializeCandidates(
                    List.of(first), true, true, true).getFirst();
            assertTrue(full.documentKeyPresent());
            assertNotNull(full.documentKey());
            assertNotNull(full.metadata());
        }
    }

    @Test
    void candidateMaterializationRejectsAnotherKernelAtSameManifestGeneration() {
        try (ResidentTankerKernel firstKernel = kernel(); ResidentTankerKernel secondKernel = kernel()) {
            addDocuments(firstKernel, "alpha");
            addDocuments(secondKernel, "alpha");
            final ResidentCandidateWindow firstWindow = firstKernel.searchCandidates(
                    "alpha", options().withWindow(SearchWindow.first(1)));
            final ResidentCandidateWindow secondWindow = secondKernel.searchCandidates(
                    "alpha", options().withWindow(SearchWindow.first(1)));
            assertEquals(firstWindow.manifestGeneration(), secondWindow.manifestGeneration());
            assertThrows(IllegalStateException.class,
                    () -> secondKernel.validateCandidateSnapshot(
                            firstWindow.source(), firstWindow.manifestGeneration()));
            final ResidentCandidateReference reference = new ResidentCandidateReference(
                    firstWindow.source(), firstWindow.manifestGeneration(),
                    firstWindow.barrelOrder(0), firstWindow.barrelId(0),
                    firstWindow.barrelGeneration(0), firstWindow.localDocId(0));
            assertThrows(IllegalStateException.class,
                    () -> secondKernel.materializeCandidates(List.of(reference), true, false, false));
            assertEquals(1, firstKernel.materializeCandidates(
                    List.of(reference), true, false, false).size());
        }
    }

    private static AnalyzerProfileDescriptor gapAnalyzer() {
        return new AnalyzerProfileDescriptor("query-gap",
                ANALYZER.tokenizer(), List.of(org.egothor.kernel.api.analysis.TokenFilterDescriptor.stoplist(
                        "1", org.egothor.kernel.api.analysis.AnalyzerLanguage.ENGLISH,
                        "sha256:09fe40e75261a23630263893217c83f2d272b1e46292e36f8378a0b96030cb74", "phrase-stop.txt")),
                ANALYZER.unicodePolicy(), ANALYZER.weightPolicy());
    }

    @Test
    void perfCompositionPreservesSnapshotWindows() throws IOException {
        final String[] texts = {"must pref alpha x beta", "must pref alpha beta", "must pref pref alpha x beta erase",
                "must alpha x beta", "must pref pref pref alpha x beta", "pref alpha x beta",
                "must pref alpha x beta", "other"};
        final AnalyzerProfileDescriptor analyzer = gapAnalyzer();
        for (final int barrels : new int[] {1, 2}) {
            final int width = texts.length / barrels;
            final ResidentPersistentOpenOptions open = compositionOptions(analyzer, width);
            final Path path = this.tempDir.resolve("layout-" + barrels);
            try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(path, open)) {
                kernel.configureAddMutationBuffering(true);
                final List<DocumentMutation> adds = new ArrayList<>();
                for (int i = 0; i < texts.length; i++) {
                    final String id = "doc-" + i;
                    adds.add(new AddDocument(DocumentInput.withDocumentKeyAndMetadata(id,
                            List.of(new DocumentField(FIELD_NAME, texts[i].getBytes(StandardCharsets.UTF_8))),
                            compositionKey(i), DocumentMetadata.utf8(id))));
                }
                kernel.applyMutations(adds);
                try (ResidentReaderSnapshot old = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
                    assertEquals(barrels, old.manifestSnapshot().activeBarrels().size());
                    checkComposition(kernel, null, width, false);
                    final byte[] erase = "erase".getBytes(StandardCharsets.UTF_8);
                    assertEquals(1, kernel.deleteByQuery(new ExactTermQuery(FieldTermKey.of(FIELD_ID,
                            HASH.hash(analyzer.analyzerId(), erase, 0, erase.length)))));
                    checkComposition(kernel, old, width, false);
                    checkComposition(kernel, null, width, true);
                }
            }
            try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(path, open)) {
                checkComposition(reopened, null, width, true);
            }
        }
    }

    private static org.egothor.kernel.api.identity.DocumentKey compositionKey(final int i) {
        return org.egothor.kernel.api.identity.DocumentKey.fromUtf8(
                ResidentPersistentOpenOptions.defaultResolverProfile().identityPolicy().keyPolicyId(),
                "doc-" + i, new TermHash(0, i + 1L));
    }

    private static ResidentPersistentOpenOptions compositionOptions(final AnalyzerProfileDescriptor analyzer, final int width) {
        final SchemaSnapshot schema = new SchemaSnapshot(1, List.of(new FieldDefinition(new FieldId(FIELD_ID), FIELD_NAME,
                analyzer.analyzerId(), List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH,
                        FieldCapability.POSITIONAL_SEARCH, FieldCapability.PREFIX_SEARCH))), List.of(), List.of(analyzer));
        final FieldProjection route = new FieldProjection(FIELD_NAME, FIELD_ID, analyzer.analyzerId(), 0,
                AcceptAllTokenAdmissionPolicy.INSTANCE, IdentityVariantProducer.INSTANCE);
        final FieldProjectionPlan projection = new FieldProjectionPlan() {
            @Override
            public int routeCount(final String name) {
                return FIELD_NAME.equals(name) ? 1 : 0;
            }

            @Override
            public FieldProjection route(final String name, final int index) {
                return route;
            }

            @Override
            public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int field, final AnalyzerId id) {
                return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
            }
        };
        final ResidentBarrelConfig config = new ResidentBarrelConfig(width, 256, 64);
        return ResidentPersistentOpenOptions.defaults(projection, HASH, INGEST_PROFILE, config, schema,
                ResidentPersistentCompatibilityMetadata.derive(schema, "fnv1a-128", 0, "fnv1a-default",
                        "composition", INGEST_PROFILE, config));
    }

    private static void checkComposition(final ResidentTankerKernel kernel, final ResidentReaderSnapshot pinned,
            final int width, final boolean deleted) {
        assertEquals(8 / width, pinned == null ? kernel.activeManifest().activeBarrels().size()
                : pinned.manifestSnapshot().activeBarrels().size());
        final String query = "must && pre* && \"alpha stop beta\"";
        for (final ScoringOptions scoring : List.of(ScoringOptions.tfIdf(), ScoringOptions.booleanFilter())) {
            final int[] ranked = deleted ? new int[] {4, 0, 6} : new int[] {4, 2, 0, 6};
            final int[] filtered = deleted ? new int[] {0, 4, 6} : new int[] {0, 2, 4, 6};
            final int[] reference = scoring.model() == ScoringModel.BOOLEAN_FILTER ? filtered : ranked;
            for (final SearchWindow window : List.of(SearchWindow.of(1, 8), SearchWindow.of(2, 2))) {
                final SearchOptions options = options().withScoringOptions(scoring).withWindow(window);
                final SearchResult result = pinned == null ? kernel.search(query, options) : kernel.search(query, options, pinned);
                assertEquals(reference.length, result.totalHits());
                final int offset = window.zeroBasedStartIndex();
                assertEquals(Math.min(window.maxHits(), reference.length - offset), result.hits().size());
                for (int i = 0; i < result.hits().size(); i++) {
                    final int doc = reference[offset + i];
                    final SearchHit hit = result.hits().get(i);
                    assertEquals(compositionKey(doc), hit.documentKey());
                    assertEquals("doc-" + doc, hit.metadata().utf8Text());
                    assertEquals(doc / width, hit.barrelId());
                    assertEquals(doc % width, hit.localDocId());
                }
            }
        }
    }

    @Test
    void reviewCompositionPublicQueriesPreserveBarrelIdentityRankAndPhraseEvidence() {
        final String[] bodies = {"must red red red", "must rare", "must other", "must red blue red",
                "red red", "must red red erase", "must red red", "must rare red red",
                "must other", "must red red red red", "other rare", "must rare"};
        final String text = "must && (\"red red\" || rare || missing)";
        final Set<String> expected = new HashSet<>();
        final List<String> inPhysicalOrder = new ArrayList<>();
        for (int i = 0; i < bodies.length; i++) {
            if (bodies[i].contains("must") && !bodies[i].contains("erase")
                    && (bodies[i].contains("red red") || bodies[i].contains("rare"))) {
                expected.add("doc-" + i);
                inPhysicalOrder.add("doc-" + i);
            }
            // Equal token lengths make the BM25 length normalization one for either field profile.
            bodies[i] += " pad".repeat(8 - bodies[i].split(" ").length);
        }
        for (final int barrels : new int[] {1, 2}) {
            try (ResidentTankerKernel kernel = positionalKernel(new ResidentBarrelConfig(32, 512, 64))) {
                addDocuments(kernel, bodies);
                final int group = bodies.length / barrels;
                for (int part = 0; part < barrels; part++) {
                    final long[] sources = new long[group];
                    for (int i = 0; i < group; i++) {
                        sources[i] = (long) part * group + i;
                    }
                    kernel.applyReplacementPlan(ResidentReplacementPlan.merge(kernel.activeManifest().generation().value(),
                            kernel.currentState().nextBarrelId(), group, sources));
                }
                kernel.deleteByQuery(exact("erase"));
                try (ResidentQueryExecutionSnapshot snapshot = new ResidentQueryExecutionSnapshot(
                        (ResidentReaderSnapshot) kernel.acquireReaderSnapshot())) {
                    assertEquals(barrels, snapshot.barrelCount());
                    long population = 0L;
                    final long[] df = new long[3];
                    final String[] terms = {"must", "red", "rare"};
                    for (int ordinal = 0; ordinal < barrels; ordinal++) {
                        final ExecutionScoringStatistics statistics = snapshot.barrel(ordinal).scoringStatistics();
                        population += statistics.fieldStatistics(FIELD_ID).fieldDocumentCount();
                        for (int i = 0; i < terms.length; i++) {
                            final FieldTermKey term = key(terms[i]);
                            df[i] += statistics.termDocumentFrequency(FIELD_ID, term.termHashHigh(), term.termHashLow());
                        }
                    }
                    final double phraseDf = Math.max(1.0, population * Math.pow((double) df[1] / population, 2));
                    for (final ScoringOptions scoring : List.of(ScoringOptions.booleanFilter(), ScoringOptions.tfIdf(),
                            ScoringOptions.defaults())) {
                        final SearchOptions options = options().withScoringOptions(scoring);
                        final SearchResult result = kernel.search(text, bodies.length, options);
                        assertEquals(expected.size(), result.totalHits());
                        final Set<String> seen = new HashSet<>();
                        double previousScore = Double.POSITIVE_INFINITY;
                        for (final SearchHit hit : result.hits()) {
                            final String label = hit.metadata().utf8Text();
                            assertTrue(seen.add(label));
                            final int source = Integer.parseInt(label.substring(4));
                            assertEquals(snapshot.barrel(source / group).barrelId(), hit.barrelId());
                            assertEquals(source % group, hit.localDocId());
                            final String[] tokens = bodies[source].split(" ");
                            int phrases = 0;
                            for (int i = 1; i < tokens.length; i++) {
                                if (tokens[i - 1].equals("red") && tokens[i].equals("red")) {
                                    phrases++;
                                }
                            }
                            final double reference = referenceScore(scoring, population, df[0], 1)
                                    + referenceScore(scoring, population, phraseDf, phrases)
                                    + referenceScore(scoring, population, df[2], bodies[source].contains("rare") ? 1 : 0);
                            assertEquals(reference, hit.score(), 1e-12);
                            assertTrue(hit.score() <= previousScore);
                            previousScore = hit.score();
                        }
                        assertEquals(expected, seen);
                        if (scoring.model() == ScoringModel.BOOLEAN_FILTER) {
                            assertEquals(inPhysicalOrder, result.hits().stream().map(hit -> hit.metadata().utf8Text()).toList());
                            final SearchResult page = kernel.search(text, options.withWindow(SearchWindow.of(3, 2)));
                            assertEquals(result.totalHits(), page.totalHits());
                            assertEquals(result.hits().subList(2, 4), page.hits());
                        }
                    }
                }
            }
        }
    }

    private static double referenceScore(final ScoringOptions options, final long population, final double df,
            final int occurrences) {
        if (occurrences == 0 || options.model() == ScoringModel.BOOLEAN_FILTER) {
            return 0.0D;
        }
        if (options.model() == ScoringModel.TF_IDF) {
            return (1 + Math.log(occurrences)) * Math.log(population / df);
        }
        return Math.log((population - df + 0.5D) / (df + 0.5D)) * occurrences * (options.bm25K1() + 1)
                / (occurrences + options.bm25K1());
    }

    @Test
    void reviewF0002StopwordGapsPreserveRelativeOffsetsForExistenceAndCount() {
        final AnalyzerProfileDescriptor descriptor = gapAnalyzer();
        try (ResidentTankerKernel kernel = ResidentTankerKernelTest.positionalKernel(8, descriptor)) {
            addDocuments(kernel, "x ".repeat(10) + "alpha beta",
                    "x ".repeat(10) + "alpha gap beta " + "x ".repeat(7) + "alpha gap beta",
                    "x x x");
            assertDocs(kernel.search("\"alpha stop beta\"", 8, options()), "doc-1");
            assertDocs(kernel.search("\"alpha beta\"", 8, options()), "doc-0");
            assertEquals(3L, kernel.search("\"x stop x\"", 8, options()).totalHits());
            final SearchOptions tfIdf = options().withScoringOptions(
                    org.egothor.kernel.api.scoring.ScoringOptions.tfIdf());
            // The virtual phrase DF is N times the product of the component probabilities.
            final double inverseFrequency = Math.log(9.0 / 4.0);
            assertEquals(inverseFrequency * (1.0 + Math.log(2.0)),
                    kernel.search("\"alpha stop beta\"", 8, tfIdf).hits().getFirst().score(), 1e-12);
            assertEquals(inverseFrequency,
                    kernel.search("\"alpha beta\"", 8, tfIdf).hits().getFirst().score(), 1e-12);
        }
    }

    @Test
    void reviewF0020SharesAnalyzerOnlyWithinOneQueryAndSchema() {
        final ResidentQueryAnalyzers first = new ResidentQueryAnalyzers();
        final ResidentQueryAnalyzers second = new ResidentQueryAnalyzers();
        assertSame(first.forDescriptor(ANALYZER),
                first.forDescriptor(ANALYZER));
        assertNotSame(first.forDescriptor(ANALYZER).workspace(),
                second.forDescriptor(ANALYZER).workspace());
        assertNotSame(first.forDescriptor(ANALYZER).plan(),
                first.forDescriptor(analyzer()).plan());
        final SchemaSnapshot schema = new SchemaSnapshot(2L, List.of(new FieldDefinition(
                new FieldId(FIELD_ID), FIELD_NAME, ANALYZER_ID, List.of(FieldCapability.EXACT_TERM_SEARCH,
                        FieldCapability.FULL_TEXT_SEARCH, FieldCapability.POSITIONAL_SEARCH,
                        FieldCapability.PREFIX_SEARCH))), List.of(), List.of(ANALYZER));
        final StaticFieldProjectionPlan routes = projectionPlan();
        final FieldProjectionPlan projection = new FieldProjectionPlan() {
            @Override
            public int routeCount(final String name) {
                return routes.routeCount(name);
            }

            @Override
            public FieldProjection route(final String name, final int index) {
                return routes.route(name, index);
            }

            @Override
            public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int fieldId, final AnalyzerId id) {
                return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
            }
        };
        try (ResidentTankerKernel kernel = new ResidentTankerKernel(projection, HASH, INGEST_PROFILE,
                BARREL_CONFIG, schema, ResidentExactSearcher.DEFAULT_BATCH_SIZE)) {
            addDocuments(kernel, "alpha beta", "alpha x beta");
            assertDocs(kernel.search("alpha && bet* && \"alpha beta\"", 10, options()), "doc-0");
        } catch (UnsupportedQueryException failure) {
            throw new AssertionError(failure.diagnostics().toString(), failure);
        }
    }

    @Test
    void publicQueryStringSearchExecutesSupportedExactShapes() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha", "OR", "alpha beta");

        assertEquals(2L, kernel.search("alpha", 10, options()).totalHits());
        assertEquals(2L, kernel.search("body:alpha", 10, options()).totalHits());
        assertEquals(2L, kernel.search("+alpha", 10, options()).totalHits());
        assertEquals(2L, kernel.search("(alpha)", 10, options()).totalHits());
        assertEquals(2L, kernel.search("body:(alpha)", 10, options()).totalHits());
        assertEquals(1L, kernel.search("OR", 10, options()).totalHits());
    }

    @Test
    void publicQueryStringSearchExecutesExactBooleanShapes() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha beta gamma", "alpha", "beta", "gamma");

        assertDocs(kernel.search("alpha beta", 10, options()), "doc-0");
        assertDocs(kernel.search("alpha && beta", 10, options()), "doc-0");
        assertDocs(kernel.search("alpha || beta", 10, options()), "doc-0", "doc-1", "doc-2");
        assertDocs(kernel.search("alpha -beta", 10, options()), "doc-1");
        assertDocs(kernel.search("alpha !beta", 10, options()), "doc-1");
        assertDocs(kernel.search("alpha && !beta", 10, options()), "doc-1");
        assertDocs(kernel.search("(alpha || beta) gamma", 10, options()), "doc-0");
        assertDocs(kernel.search("(alpha || beta) -gamma", 10, options()), "doc-1", "doc-2");
        assertDocs(kernel.search("(alpha -beta) || gamma", 10, options()), "doc-0", "doc-1", "doc-3");
        assertDocs(kernel.search("gamma && !(alpha || beta)", 10, options()), "doc-3");
    }

    @Test
    void publicQueryStringSearchReturnsRequestedRankWindow() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha", "alpha", "alpha", "alpha", "alpha");

        final SearchResult secondWindow = kernel.search(
                "alpha",
                options().withWindow(SearchWindow.of(3, 2)));

        assertEquals(5L, secondWindow.totalHits());
        assertEquals(2, secondWindow.hits().size());
        assertEquals("doc-2", secondWindow.hits().get(0).metadata().utf8Text());
        assertEquals("doc-3", secondWindow.hits().get(1).metadata().utf8Text());
    }

    @Test
    void publicQueryStringSearchExecutesScopedBooleanGroups() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha beta", "alpha", "beta");

        assertDocs(kernel.search("body:alpha beta", 10, options()), "doc-0");
        assertDocs(kernel.search("body:(alpha beta)", 10, options()), "doc-0");
        assertDocs(kernel.search("body:(alpha || beta)", 10, options()), "doc-1", "doc-2", "doc-0");
    }

    @Test
    void publicQueryStringSearchHandlesNoHitAndG7eScoreOrder() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha alpha", "alpha", "beta");

        final SearchResult miss = kernel.search("gamma", 10, options());
        assertEquals(0L, miss.totalHits());
        assertTrue(miss.hits().isEmpty());

        final SearchResult topOne = kernel.search("alpha", 1, options());
        assertEquals(2L, topOne.totalHits());
        assertEquals("doc-1", topOne.hits().getFirst().metadata().utf8Text());
        assertTrue(Double.isFinite(topOne.hits().getFirst().score()));
        assertTrue(topOne.hits().getFirst().score() < 0.0D);

        final SearchResult booleanTopOne = kernel.search("alpha || beta", 1, options());
        assertEquals(3L, booleanTopOne.totalHits());
        assertEquals("doc-2", booleanTopOne.hits().getFirst().metadata().utf8Text());
    }

    @Test
    void publicQueryStringSearchExecutesSingleTokenPhraseAsExactLiteral() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha", "alpha beta", "gamma");

        final SearchResult result = kernel.search("\"alpha\"", 10, options());

        assertEquals(2L, result.totalHits());
        assertDocs(result, "doc-1", "doc-0");
        assertDiagnostic(result, SearchQueryDiagnosticCode.SINGLE_TOKEN_PHRASE_EXACT_LITERAL);
    }

    @Test
    void publicQueryStringSearchExecutesSimplePhraseHitAndMiss() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "alpha beta", "alpha gamma beta", "beta alpha");

        assertDocs(kernel.search("\"alpha beta\"", 10, options()), "doc-0");
        assertEquals(0L, kernel.search("\"gamma alpha\"", 10, options()).totalHits());
    }

    @Test
    void publicQueryStringPhraseSearchReturnsRequestedRankWindow() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "alpha beta", "alpha beta", "alpha beta", "alpha beta", "alpha beta");

        final SearchResult secondWindow = kernel.search(
                "\"alpha beta\"",
                options().withWindow(SearchWindow.of(3, 2)));

        assertEquals(5L, secondWindow.totalHits());
        assertEquals(2, secondWindow.hits().size());
        assertEquals("doc-2", secondWindow.hits().get(0).metadata().utf8Text());
        assertEquals("doc-3", secondWindow.hits().get(1).metadata().utf8Text());
    }

    @Test
    void publicQueryStringSearchExecutesFieldedPhraseAndProximity() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "alpha beta", "alpha gamma beta", "beta alpha");

        assertDocs(kernel.search("body:\"alpha beta\"", 10, options()), "doc-0");
        assertDocs(kernel.search("body:[alpha 0 beta]", 10, options()), "doc-0");
    }

    @Test
    void publicQueryStringSearchExecutesRepeatedPhraseAndAdjacentProximity() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "alpha beta alpha", "alpha beta gamma alpha", "alpha gamma beta");

        assertDocs(kernel.search("\"alpha beta alpha\"", 10, options()), "doc-0");
        assertDocs(kernel.search("[alpha 0 beta]", 10, options()), "doc-1", "doc-0");
    }

    @Test
    void publicQueryStringSearchHandlesOverlappingPhraseAndProximityBoundary() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "alpha alpha alpha", "alpha x beta", "alpha x y beta", "beta alpha");

        assertDocs(kernel.search("\"alpha alpha\"", 10, options()), "doc-0");
        assertDocs(kernel.search("[alpha 1 beta]", 10, options()), "doc-1");
    }

    @Test
    void publicQueryStringSearchExecutesNegativePhraseFilter() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "gamma alpha beta", "gamma alpha x beta", "gamma");

        assertDocs(kernel.search("gamma -\"alpha beta\"", 10, options()), "doc-1", "doc-2");
    }

    @Test
    void publicQueryStringSearchRejectsPureNegativePhraseAndProximity() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "alpha beta", "gamma");

        assertFailure(kernel, "-\"alpha beta\"", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertFailure(kernel, "![alpha 0 beta]", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertFailure(kernel, "!(\"alpha beta\")", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
    }

    @Test
    void publicQueryStringSearchPropagatesPhraseResourceLimits() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "alpha beta", "alpha beta");

        final SearchOptions decodedLimit = options().withPhraseProximityOptions(new PhraseProximityOptions(
                16,
                64,
                16,
                1,
                64,
                256,
                64,
                2));
        final UnsupportedQueryException decoded = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("\"alpha beta\"", 10, decodedLimit));
        assertDiagnostic(decoded, SearchQueryDiagnosticCode.POSITION_LIMIT_EXCEEDED);

        final SearchOptions candidateLimit = options().withPhraseProximityOptions(new PhraseProximityOptions(
                16,
                64,
                16,
                64,
                1,
                256,
                64,
                2));
        final UnsupportedQueryException candidates = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("\"alpha beta\"", 10, candidateLimit));
        assertDiagnostic(candidates, SearchQueryDiagnosticCode.CANDIDATE_VERIFICATION_LIMIT_EXCEEDED);
    }

    @Test
    void publicQueryStringSearchEnforcesLiveDocs() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha", "alpha", "beta");

        assertEquals(2L, kernel.deleteByQuery(exact("alpha")));

        assertEquals(0L, kernel.search("alpha", 10, options()).totalHits());
        assertEquals(1L, kernel.search("beta", 10, options()).totalHits());
        assertEquals(1L, kernel.search("alpha || beta", 10, options()).totalHits());
        assertEquals(0L, kernel.search("alpha beta", 10, options()).totalHits());
    }

    @Test
    void publicQueryStringPhraseSearchEnforcesLiveDocsBeforePositionVerification() {
        final ResidentTankerKernel kernel = positionalKernel();
        addDocuments(kernel, "alpha beta", "alpha beta", "gamma");

        assertEquals(2L, kernel.deleteByQuery(exact("alpha")));

        assertEquals(0L, kernel.search("\"alpha beta\"", 10, options()).totalHits());
        assertEquals(1L, kernel.search("gamma", 10, options()).totalHits());
    }

    @Test
    void publicQueryStringPhraseSearchFansOutAcrossActiveBarrels() {
        final ResidentTankerKernel kernel = positionalKernel(new ResidentBarrelConfig(1, 128, 64));
        addDocuments(kernel, "alpha beta", "gamma", "alpha beta");

        assertDocs(kernel.search("\"alpha beta\"", 10, options()), "doc-0", "doc-2");
    }

    @Test
    void persistentReopenSupportsPublicQueryStringExactSearch() throws IOException {
        final ResidentPersistentOpenOptions openOptions = persistentOptions();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, openOptions)) {
            addDocuments(kernel, "alpha beta", "alpha");
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, openOptions)) {
            final SearchResult result = reopened.search("alpha beta", 10, options());

            assertEquals(1L, result.totalHits());
            assertEquals("doc-0", result.hits().getFirst().metadata().utf8Text());
        }
    }

    @Test
    void persistentReopenSupportsPublicQueryStringPhraseSearch() throws IOException {
        final ResidentPersistentOpenOptions openOptions = persistentPositionalOptions();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, openOptions)) {
            addDocuments(kernel, "alpha beta", "alpha gamma beta");
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, openOptions)) {
            final SearchResult result = reopened.search("\"alpha beta\"", 10, options());

            assertEquals(1L, result.totalHits());
            assertEquals("doc-0", result.hits().getFirst().metadata().utf8Text());
        }
    }

    @Test
    void persistentReopenSupportsPublicQueryStringProximitySearch() throws IOException {
        final ResidentPersistentOpenOptions openOptions = persistentPositionalOptions();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, openOptions)) {
            addDocuments(kernel, "alpha beta", "alpha x beta", "beta alpha");
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, openOptions)) {
            assertDocs(reopened.search("[alpha 1 beta]", 10, options()), "doc-1", "doc-0");
        }
    }

    @Test
    void recoveredParseExecutionIsExplicit() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha");

        final UnsupportedQueryException strict = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("alpha ||", 10, options()));
        assertDiagnostic(strict, SearchQueryDiagnosticCode.RECOVERED_EXECUTION_DISABLED);

        final SearchOptions recovering = SearchOptions.defaults().withQueryStringOptions(
                QueryStringSearchOptions.recoveringDefaultField(FIELD_NAME));
        final SearchResult recovered = kernel.search("alpha ||", 10, recovering);

        assertEquals(1L, recovered.totalHits());
        assertDiagnostic(recovered, SearchQueryDiagnosticCode.PARSER_RECOVERED);

        final UnsupportedQueryException recoveredUnsupported = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("alpha*beta", 10, recovering));
        assertDiagnostic(recoveredUnsupported, SearchQueryDiagnosticCode.WILDCARD_UNSUPPORTED);

        final UnsupportedQueryException recoveredPhrase = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("\"alpha", 10, recovering));
        assertDiagnostic(recoveredPhrase, SearchQueryDiagnosticCode.PHRASE_UNSUPPORTED_UNTIL_G8);

        final UnsupportedQueryException recoveredProximity = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("[alpha 3", 10, recovering));
        assertDiagnostic(recoveredProximity, SearchQueryDiagnosticCode.PROXIMITY_UNSUPPORTED_UNTIL_G8);

        final UnsupportedQueryException recoveredUnsupportedConstruct = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("&& alpha", 10, recovering));
        assertDiagnostic(recoveredUnsupportedConstruct, SearchQueryDiagnosticCode.UNSUPPORTED_QUERY_SHAPE);
    }

    @Test
    void unsupportedAndBindingFailuresFailClosedWithDiagnostics() {
        final ResidentTankerKernel kernel = kernel();
        addDocuments(kernel, "alpha");

        assertFailure(kernel, "alpha*", SearchQueryDiagnosticCode.FIELD_CAPABILITY_MISMATCH);
        assertFailure(kernel, "\"alpha beta\"", SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD);
        assertFailure(kernel, "[alpha 3 beta]", SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD);
        assertFailure(kernel, "-alpha", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertFailure(kernel, "!alpha", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertFailure(kernel, "alpha !!beta", SearchQueryDiagnosticCode.PURE_NEGATIVE_UNSUPPORTED);
        assertFailure(kernel, "alpha || !beta", SearchQueryDiagnosticCode.OR_BRANCH_WITHOUT_POSITIVE_ANCHOR);
        assertFailure(kernel, "!(alpha || beta)", SearchQueryDiagnosticCode.COMPLEMENT_ROOT_UNSUPPORTED);
        assertFailure(kernel, "unknown:alpha", SearchQueryDiagnosticCode.UNKNOWN_FIELD);

        final UnsupportedQueryException missingDefault = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search("alpha", 10, SearchOptions.defaults()));
        assertDiagnostic(missingDefault, SearchQueryDiagnosticCode.MISSING_DEFAULT_FIELD);

        final ResidentTankerKernel capabilityKernel = kernelWithoutExactCapability();
        addDocuments(capabilityKernel, "alpha");
        assertFailure(capabilityKernel, "alpha", SearchQueryDiagnosticCode.FIELD_CAPABILITY_MISMATCH);
    }

    @Test
    void residentModuleDoesNotOwnParserDependency() throws IOException {
        final String moduleInfo = moduleInfo();

        assertFalse(moduleInfo.contains("requires org.egothor.kernel.query.parser"));
        assertFalse(moduleInfo.contains("requires transitive org.egothor.kernel.query.parser"));
    }

    private static void assertFailure(
            final ResidentTankerKernel kernel,
            final String query,
            final SearchQueryDiagnosticCode code) {
        final UnsupportedQueryException exception = assertThrows(
                UnsupportedQueryException.class,
                () -> kernel.search(query, 10, options()));
        assertDiagnostic(exception, code);
    }

    private static void assertDiagnostic(
            final UnsupportedQueryException exception,
            final SearchQueryDiagnosticCode code) {
        for (int index = 0; index < exception.diagnostics().queryDiagnostics().size(); index++) {
            if (exception.diagnostics().queryDiagnostics().get(index).code() == code) {
                return;
            }
        }
        throw new AssertionError("Missing diagnostic code: " + code);
    }

    private static void assertDiagnostic(
            final SearchResult result,
            final SearchQueryDiagnosticCode code) {
        for (int index = 0; index < result.diagnostics().queryDiagnostics().size(); index++) {
            if (result.diagnostics().queryDiagnostics().get(index).code() == code) {
                return;
            }
        }
        throw new AssertionError("Missing diagnostic code: " + code);
    }

    private static void assertDocs(final SearchResult result, final String... documentMetadata) {
        assertEquals(documentMetadata.length, result.totalHits());
        assertEquals(documentMetadata.length, result.hits().size());
        for (int index = 0; index < documentMetadata.length; index++) {
            assertEquals(documentMetadata[index], result.hits().get(index).metadata().utf8Text());
        }
    }

    private static ResidentTankerKernel kernel() {
        return new ResidentTankerKernel(
                projectionPlan(),
                HASH,
                INGEST_PROFILE,
                BARREL_CONFIG,
                schema(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE);
    }

    private static ResidentTankerKernel kernelWithoutExactCapability() {
        return new ResidentTankerKernel(
                projectionPlan(),
                HASH,
                INGEST_PROFILE,
                BARREL_CONFIG,
                schemaWithoutExactCapability(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE);
    }

    private static ResidentTankerKernel positionalKernel() {
        return positionalKernel(BARREL_CONFIG);
    }

    private static ResidentTankerKernel positionalKernel(final ResidentBarrelConfig barrelConfig) {
        return new ResidentTankerKernel(
                projectionPlan(),
                HASH,
                INGEST_PROFILE,
                barrelConfig,
                positionalSchema(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE);
    }

    private static void addDocuments(final ResidentTankerKernel kernel, final String... bodies) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(bodies.length);
        for (int index = 0; index < bodies.length; index++) {
            mutations.add(new AddDocument(document("doc-" + index, bodies[index])));
        }
        kernel.applyMutations(mutations);
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static ExactTermQuery exact(final String term) {
        return new ExactTermQuery(key(term));
    }

    private static FieldTermKey key(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = HASH.hash(ANALYZER_ID, bytes, 0, bytes.length);
        return FieldTermKey.of(FIELD_ID, hash);
    }

    private static SearchOptions options() {
        return SearchOptions.defaults().withQueryStringOptions(
                QueryStringSearchOptions.strictDefaultField(FIELD_NAME));
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        ANALYZER_ID,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH))),
                List.of(),
                List.of(ANALYZER));
    }

    private static SchemaSnapshot positionalSchema() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        ANALYZER_ID,
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(),
                List.of(ANALYZER));
    }

    private static SchemaSnapshot schemaWithoutExactCapability() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        ANALYZER_ID,
                        List.of(FieldCapability.FULL_TEXT_SEARCH))),
                List.of(),
                List.of(ANALYZER));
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

    static ResidentPersistentOpenOptions persistentOptions() {
        return ResidentPersistentOpenOptions.defaults(
                projectionPlan(),
                HASH,
                INGEST_PROFILE,
                BARREL_CONFIG,
                schema(),
                ResidentPersistentCompatibilityMetadata.derive(
                        schema(),
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "g7d-query-string-test",
                        INGEST_PROFILE,
                        BARREL_CONFIG));
    }

    private static ResidentPersistentOpenOptions persistentPositionalOptions() {
        return ResidentPersistentOpenOptions.defaults(
                projectionPlan(),
                HASH,
                INGEST_PROFILE,
                BARREL_CONFIG,
                positionalSchema(),
                ResidentPersistentCompatibilityMetadata.derive(
                        positionalSchema(),
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "g8e1-positional-query-string-test",
                        INGEST_PROFILE,
                        BARREL_CONFIG));
    }

    static AnalyzerProfileDescriptor analyzer() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        "64",
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "delimiter",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "delimiter",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "delimiter")),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static String moduleInfo() throws IOException {
        final Path projectRelativePath = Path.of("src/main/java/module-info.java");
        if (Files.exists(projectRelativePath)) {
            return Files.readString(projectRelativePath, StandardCharsets.UTF_8);
        }
        return Files.readString(
                Path.of("kernel-resident/src/main/java/module-info.java"),
                StandardCharsets.UTF_8);
    }
}

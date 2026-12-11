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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.ManifestCommitException;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DeleteByQuery;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.UpdateDocument;
import org.egothor.kernel.api.manifest.BarrelDescriptor;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.MatchAllQuery;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchWindow;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.storage.BarrelFileSet;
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
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBarrel;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeState;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentFieldTermKeyFullHashLookup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentTankerKernelTest {

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);

    @TempDir
    private Path temporaryDirectory;

    @Test
    void perfP23ReopensAndReplacesCompactEvidence() throws IOException {
        for (final int count : new int[] {4096, 32768}) {
            checkVolatileFlatEvidence(count);
            for (final boolean compact : new boolean[] {false, true}) {
                checkReopenedMixedEvidence(count, compact);
            }
        }
    }

    private static void checkVolatileFlatEvidence(final int count) {
        final AnalyzerProfileDescriptor analyzer = ResidentQueryStringSearchTest.analyzer();
        final FieldDefinition field = new FieldDefinition(new FieldId(FIELD_ID), FIELD_NAME, analyzer.analyzerId(),
                List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH));
        final SchemaSnapshot schema = new SchemaSnapshot(1, List.of(field), List.of(), List.of(analyzer));
        final StaticFieldProjectionPlan plan = new StaticFieldProjectionPlan(List.of(new FieldProjection(FIELD_NAME,
                FIELD_ID, analyzer.analyzerId(), 0, AcceptAllTokenAdmissionPolicy.INSTANCE, IdentityVariantProducer.INSTANCE)));
        final ExactTermQuery erase = new ExactTermQuery(key("erase", analyzer.analyzerId()));
        try (ResidentTankerKernel kernel = new ResidentTankerKernel(plan, new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile(), new ResidentBarrelConfig(count, 4L * count, 64), schema, 128)) {
            kernel.configureAddMutationBuffering(true);
            final ArrayList<DocumentInput> documents = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                final String id = "doc-" + i;
                final String text = i == count - 1 ? "erase" : "green ".repeat(1 + i % 3);
                documents.add(DocumentInput.withDocumentMetadata(id,
                        List.of(new DocumentField(FIELD_NAME, text.getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8(id)));
            }
            kernel.addOrUpdateDocumentsByDocumentKey(documents);
            assertEquals(1, kernel.currentState().barrels().size());
            final ResidentEncodedPostingIndex index = kernel.currentState().barrels().getFirst().indexedBarrel().postingIndex();
            assertFalse(index.g5PrimaryLayout());
            final int[] ids = index.evidenceLocalDocIdsCopy();
            final int[] frequencies = index.evidenceFrequenciesCopy();
            final int[] markers = index.externalPositionRecordOffsetsCopy();
            assertEquals(count, ids.length);
            final int green = index.termHashHigh(0) == key("green", analyzer.analyzerId()).termHashHigh()
                    && index.termHashLow(0) == key("green", analyzer.analyzerId()).termHashLow() ? 0 : 1;
            final int start = index.evidenceStartsCopy()[green];
            for (int i = 0; i < count - 1; i++) {
                assertEquals(i, ids[start + i]);
                assertEquals(1 + i % 3, frequencies[start + i]);
                assertEquals(-1, markers[start + i]);
            }
            final int last = start == 0 ? count - 1 : 0;
            assertEquals(count - 1, ids[last]);
            assertEquals(1, frequencies[last]);
            assertEquals(-1, markers[last]);
            assertThrows(UnsupportedQueryException.class, () -> kernel.search("body:\"green green\"", 1,
                    org.egothor.kernel.api.query.SearchOptions.defaults()));
            try (ResidentReaderSnapshot pin = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
                kernel.deleteByQuery(erase);
                kernel.applyReplacementPlan(ResidentReplacementPlan.compact(kernel.activeManifest().generation().value(),
                        kernel.currentState().nextBarrelId(), count, kernel.currentState().barrels().getFirst().indexedBarrel().barrelId()));
                assertEquals(1, kernel.currentState().barrels().size());
                assertEquals(1, kernel.search(new SearchRequest(erase, 1), pin).totalHits());
                assertEquals(0, kernel.search(new SearchRequest(erase, 1)).totalHits());
                assertEquals(count - 1L, kernel.search(new SearchRequest(new ExactTermQuery(key("green", analyzer.analyzerId())), 1)).totalHits());
            }
        }
    }

    private void checkReopenedMixedEvidence(final int count, final boolean compact) throws IOException {
        final AnalyzerProfileDescriptor analyzer = ResidentQueryStringSearchTest.analyzer();
        final FieldDefinition body = positionalSchema(analyzer).fields().getFirst();
        final FieldDefinition tag = new FieldDefinition(new FieldId(3), "tag", analyzer.analyzerId(),
                List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH));
        final SchemaSnapshot schema = new SchemaSnapshot(7, List.of(body, tag), List.of(), List.of(analyzer));
        final ResidentBarrelConfig config = new ResidentBarrelConfig(count, 4L * count, 64);
        final StaticFieldProjectionPlan plan = new StaticFieldProjectionPlan(List.of(
                new FieldProjection("body", FIELD_ID, analyzer.analyzerId(), 0, AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection("tag", 3, analyzer.analyzerId(), 0, AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE)));
        final IngestProfile ingest = IngestProfile.defaultProfile();
        final ResidentPersistentOpenOptions options = ResidentPersistentOpenOptions.defaults(plan,
                new Fnv1aTermHashFunction(), ingest, config, schema, ResidentPersistentCompatibilityMetadata.derive(
                        schema, "fnv1a-128", 0, "fnv1a-default", "mixed-fields", ingest, config));
        final Path path = this.temporaryDirectory.resolve(count + "-" + compact);
        try (ResidentTankerKernel writer = ResidentTankerKernel.openPersistent(path, options)) {
            writer.configureAddMutationBuffering(true);
            final List<DocumentMutation> adds = new ArrayList<>();
            for (int doc = 0; doc < count - 2; doc++) {
                final List<DocumentField> fields = new ArrayList<>();
                fields.add(new DocumentField("tag", "green green".getBytes(StandardCharsets.UTF_8)));
                if (doc == 0) {
                    fields.add(new DocumentField("body", "alpha beta".getBytes(StandardCharsets.UTF_8)));
                }
                final String id = "d" + doc;
                adds.add(new AddDocument(DocumentInput.withDocumentMetadata(id, fields, DocumentMetadata.utf8(id))));
            }
            writer.applyMutations(adds);
            assertEquals(1, writer.currentState().barrels().size());
        }
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(path, options.withCompactG5PostingEvidence(compact));
                ResidentReaderSnapshot pin = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            final ResidentEncodedPostingIndex index = kernel.currentState().barrels().getFirst().indexedBarrel().postingIndex();
            final int[] ids = index.evidenceLocalDocIdsCopy();
            final int[] tf = index.evidenceFrequenciesCopy();
            final int[] markers = index.externalPositionRecordOffsetsCopy();
            assertEquals(count, ids.length);
            assertEquals(count, tf.length);
            assertEquals(count, markers.length);
            for (int i = 0; i < count; i++) {
                assertEquals(i < 2 ? 0 : i - 2, ids[i]);
                assertEquals(i < 2 ? 1 : 2, tf[i]);
                assertEquals(i < 2, markers[i] != -1);
            }
            final String phrase = "body:\"alpha beta\" && tag:green";
            assertEquals(1, kernel.search(phrase, 1, org.egothor.kernel.api.query.SearchOptions.defaults()).totalHits());
            kernel.applyReplacementPlan(ResidentReplacementPlan.compact(kernel.activeManifest().generation().value(),
                    kernel.currentState().nextBarrelId(), count, kernel.currentState().barrels().getFirst().indexedBarrel().barrelId()));
            assertEquals(1, kernel.currentState().barrels().size());
            assertEquals("d0", kernel.search(phrase, 1, org.egothor.kernel.api.query.SearchOptions.defaults())
                    .hits().getFirst().metadata().utf8Text());
            assertEquals(1, kernel.search(new SearchRequest(new ExactTermQuery(key("alpha", analyzer.analyzerId())), 1), pin).totalHits());
        }
    }

    @Test
    void perfP05StreamsBooleanWindow() {
        final int count = 97;
        final AnalyzerProfileDescriptor analyzer = ResidentQueryStringSearchTest.analyzer();
        final org.egothor.kernel.api.query.SearchOptions options = org.egothor.kernel.api.query.SearchOptions.defaults()
                .withQueryStringOptions(org.egothor.kernel.api.query.QueryStringSearchOptions.strictDefaultField(FIELD_NAME))
                .withScoringOptions(org.egothor.kernel.api.scoring.ScoringOptions.booleanFilter());
        try (ResidentTankerKernel kernel = positionalKernel(count, analyzer)) {
            final String[] documents = repeated("alpha beta", count);
            documents[0] = "alpha beta removed";
            documents[1] = "alpha beta sparse";
            addDocuments(kernel, documents);
            final long[] sources = new long[count];
            java.util.Arrays.setAll(sources, index -> index);
            kernel.applyReplacementPlan(ResidentReplacementPlan.merge(kernel.activeManifest().generation().value(),
                    kernel.currentState().nextBarrelId(), count, sources));
            assertEquals(1, kernel.activeManifest().activeBarrels().size());
            assertEquals(1, kernel.deleteByQuery(new ExactTermQuery(key("removed", analyzer.analyzerId()))));
            for (final SearchWindow window : List.of(SearchWindow.of(1, 1), SearchWindow.of(1000, 1),
                    SearchWindow.of(1_000_000, 1), SearchWindow.of(91, 10))) {
                final SearchResult dense = kernel.search("alpha && beta", options.withWindow(window));
                final SearchResult sparse = kernel.search("alpha && sparse", options.withWindow(window));
                assertEquals(96, dense.totalHits());
                assertEquals(1, sparse.totalHits());
                final int first = window.zeroBasedStartIndex() + 1;
                final int size = Math.max(0, Math.min(window.maxHits(), 97 - first));
                assertEquals(size, dense.hits().size());
                assertEquals(first == 1 ? 1 : 0, sparse.hits().size());
                for (int index = 0; index < size; index++) {
                    assertEquals(first + index, dense.hits().get(index).localDocId());
                    assertEquals(0L, Double.doubleToRawLongBits(dense.hits().get(index).score()));
                }
            }
        }
    }

    @Test
    void reviewF0021PublicFilterReturnsStablePhysicalWindowsForBothBarrels() {
        final AnalyzerProfileDescriptor analyzer = ResidentQueryStringSearchTest.analyzer();
        try (ResidentTankerKernel kernel = positionalKernel(8, analyzer)) {
            addDocuments(kernel, "alpha beta alpha beta", "alpha beta");
            final org.egothor.kernel.api.query.SearchOptions options = org.egothor.kernel.api.query.SearchOptions.defaults()
                    .withQueryStringOptions(org.egothor.kernel.api.query.QueryStringSearchOptions.strictDefaultField(FIELD_NAME))
                    .withScoringOptions(org.egothor.kernel.api.scoring.ScoringOptions.booleanFilter());
            final SearchWindow second = SearchWindow.of(2, 1);
            final SearchResult exact = kernel.search(new SearchRequest(
                    new ExactTermQuery(key("alpha", analyzer.analyzerId())), second, options));
            assertEquals(2, exact.totalHits());
            assertEquals(0L, Double.doubleToRawLongBits(exact.hits().getFirst().score()));
            assertEquals("doc-1", exact.hits().getFirst().metadata().utf8Text());
            for (final String text : List.of("alpha", "alpha && beta", "alpha || missing", "\"alpha beta\"")) {
                final SearchResult result = kernel.search(text, options.withWindow(second));
                assertEquals(2, result.totalHits());
                assertEquals(exact.hits(), result.hits());
            }
        }
    }

    @Test
    void reviewF0023NonPositionalG5ReopensWithEquivalentEagerAndCompactEvidence() throws IOException {
        final ResidentPersistentOpenOptions options = ResidentQueryStringSearchTest.persistentOptions();
        try (ResidentTankerKernel writer = ResidentTankerKernel.openPersistent(this.temporaryDirectory, options)) {
            addDocuments(writer, "alpha alpha beta");
        }
        for (final boolean compact : new boolean[] {false, true}) {
            try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.temporaryDirectory,
                    options.withCompactG5PostingEvidence(compact))) {
                final ResidentEncodedPostingIndex index = reopened.currentState().barrels().getFirst()
                        .indexedBarrel().postingIndex();
                assertArrayEquals(new int[] {-1, -1}, index.externalPositionRecordOffsetsCopy());
                assertFalse(index.hasPersistentPositionReferences());
                assertArrayEquals(new int[] {0, 0}, index.evidenceLocalDocIdsCopy());
                assertEquals(3, java.util.Arrays.stream(index.evidenceFrequenciesCopy()).sum());
            }
        }
    }

    @Test
    void reviewF0023MixedFieldBarrelPreservesPhraseAfterReopen() throws IOException {
        final AnalyzerProfileDescriptor analyzer = ResidentQueryStringSearchTest.analyzer();
        final FieldDefinition body = positionalSchema(analyzer).fields().getFirst();
        final FieldDefinition tag = new FieldDefinition(new FieldId(3), "tag", analyzer.analyzerId(),
                List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH));
        final SchemaSnapshot schema = new SchemaSnapshot(7, List.of(body, tag), List.of(), List.of(analyzer));
        final ResidentBarrelConfig config = new ResidentBarrelConfig(8, 128, 64);
        final StaticFieldProjectionPlan plan = new StaticFieldProjectionPlan(List.of(
                new FieldProjection("body", FIELD_ID, analyzer.analyzerId(), 0, AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection("tag", 3, analyzer.analyzerId(), 0, AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE)));
        final IngestProfile ingest = IngestProfile.defaultProfile();
        final ResidentPersistentOpenOptions options = ResidentPersistentOpenOptions.defaults(plan,
                new Fnv1aTermHashFunction(), ingest, config, schema, ResidentPersistentCompatibilityMetadata.derive(
                        schema, "fnv1a-128", 0, "fnv1a-default", "mixed-fields", ingest, config));
        try (ResidentTankerKernel writer = ResidentTankerKernel.openPersistent(this.temporaryDirectory, options)) {
            writer.applyMutations(List.of(new AddDocument(DocumentInput.withDocumentMetadata("doc", List.of(
                    new DocumentField("body", "alpha beta".getBytes(StandardCharsets.UTF_8)),
                    new DocumentField("tag", "green".getBytes(StandardCharsets.UTF_8))), DocumentMetadata.utf8("doc")))));
        }
        for (final boolean compact : new boolean[] {false, true}) {
            try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.temporaryDirectory,
                    options.withCompactG5PostingEvidence(compact))) {
                assertEquals(1, kernel.currentState().barrels().size());
                final SearchResult result = kernel.search("body:\"alpha beta\" && tag:green", 1,
                        org.egothor.kernel.api.query.SearchOptions.defaults());
                assertEquals(1, result.totalHits());
                assertEquals("doc", result.hits().getFirst().metadata().utf8Text());
            }
        }
    }

    @Test
    void reviewF0026DeepPublicWindowsAgreeAcrossTypedAndTextSearch() {
        final int count = 8192;
        final AnalyzerProfileDescriptor analyzer = ResidentQueryStringSearchTest.analyzer();
        try (ResidentTankerKernel kernel = positionalKernel(count, analyzer)) {
            addDocuments(kernel, repeated("alpha beta", count));
            final long[] sources = new long[count];
            for (int index = 0; index < count; index++) {
                sources[index] = index;
            }
            kernel.applyReplacementPlan(ResidentReplacementPlan.merge(kernel.activeManifest().generation().value(),
                    kernel.currentState().nextBarrelId(), count, sources));
            assertEquals(1, kernel.activeManifest().activeBarrels().size());
            final org.egothor.kernel.api.query.SearchOptions options =
                    org.egothor.kernel.api.query.SearchOptions.defaults().withQueryStringOptions(
                            org.egothor.kernel.api.query.QueryStringSearchOptions.strictDefaultField(FIELD_NAME));
            for (final SearchWindow window : List.of(SearchWindow.of(count - 1, 1),
                    SearchWindow.of(count, 4), SearchWindow.of(count + 1, 1))) {
                final SearchResult exact = kernel.search(new SearchRequest(
                        new ExactTermQuery(key("alpha", analyzer.analyzerId())), window, options));
                final SearchResult text = kernel.search("alpha && beta", options.withWindow(window));
                final int start = window.zeroBasedStartIndex();
                final int width = Math.min(window.maxHits(), count - start);
                assertEquals(count, exact.totalHits());
                assertEquals(count, text.totalHits());
                assertMetadataRange(exact, start, width);
                assertMetadataRange(text, start, width);
            }
        }
    }

    @Test
    void destroyPersistentRemovesOwnedRootThroughPublicFacade() throws IOException {
        final Path root = temporaryDirectory.resolve("resident-root");
        Files.createDirectories(root.resolve("nested"));
        Files.writeString(root.resolve("nested").resolve("sample.bin"), "owned");

        ResidentTankerKernel.destroyPersistent(root);

        assertFalse(Files.exists(root));
        assertTrue(ResidentTankerKernel.featureSet().persistentDestroySupported());
        assertTrue(ResidentTankerKernel.featureSet().persistentFsckSupported());
    }

    @Test
    void fsckPersistentReturnsSafeAggregateForInvalidRoot() throws IOException {
        final Path root = temporaryDirectory.resolve("invalid-resident-root");
        Files.createDirectories(root);

        final ResidentPersistentFsckResult result = ResidentTankerKernel.fsckPersistent(root, 0);

        assertEquals(ResidentPersistentFsckStatus.ERROR, result.status());
        assertEquals(0, result.findingCount());
        assertEquals(1, result.truncatedFindingCount());
        assertFalse(result.toString().contains(root.toString()));
        assertFalse(result.toString().contains("CURRENT"));
        assertFalse(result.toString().contains(".gdb"));
    }

    @Test
    void readerSnapshotPinsManifestGenerationAcrossDelete() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta");
        try (ResidentReaderSnapshot oldSnapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            final long oldGeneration = oldSnapshot.manifestSnapshot().generation().value();

            assertEquals(1L, kernel.deleteByQuery(exact("alpha")));

            try (ResidentReaderSnapshot newSnapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            assertEquals(oldGeneration, oldSnapshot.manifestSnapshot().generation().value());
            assertEquals(oldGeneration + 1L, newSnapshot.manifestSnapshot().generation().value());
            assertEquals(1L, kernel.search(request("alpha", 10), oldSnapshot).totalHits());
            assertEquals(0L, kernel.search(request("alpha", 10), newSnapshot).totalHits());
            }
        }
    }

    @Test
    void oldSnapshotSearchIsUnaffectedByDelete() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta");
        try (ResidentReaderSnapshot snapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            kernel.deleteByQuery(exact("alpha"));

            assertEquals(1L, kernel.search(request("alpha", 10), snapshot).totalHits());
            assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
        }
    }

    @Test
    void deleteVisibilityExcludesDeletedDocumentsFromCurrentSearch() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "alpha", "beta");

        assertEquals(2L, kernel.deleteByQuery(exact("alpha")));

        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(1L, kernel.search(request("beta", 10)).totalHits());
    }

    @Test
    void deleteMissDoesNotAdvanceGeneration() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        final ResidentManifestState before = kernel.currentState();
        final long generation = before.generation().value();

        assertEquals(0L, kernel.deleteByQuery(exact("missing")));

        assertSame(before, kernel.currentState());
        assertEquals(generation, kernel.activeManifest().generation().value());
    }

    @Test
    void unsupportedDeleteQueryLeavesStateUnchanged() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        final ResidentManifestState before = kernel.currentState();

        assertThrows(UnsupportedQueryException.class, () -> kernel.deleteByQuery(new MatchAllQuery()));

        assertSame(before, kernel.currentState());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void updatePublishesDeletePlusAddAsOneGeneration() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "oldterm");
        final long generation = kernel.activeManifest().generation().value();

        kernel.applyMutations(List.of(new UpdateDocument(exact("oldterm"), document("replacement", "newterm"))));

        assertEquals(generation + 1L, kernel.activeManifest().generation().value());
        assertEquals(0L, kernel.search(request("oldterm", 10)).totalHits());
        assertEquals(1L, kernel.search(request("newterm", 10)).totalHits());
    }

    @Test
    void updateReplacementUsesNewLocalDocumentEvidence() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        final ResidentIndexedBarrel oldIndexed = kernel.currentState().barrels().get(0).indexedBarrel();

        kernel.applyMutations(List.of(new UpdateDocument(exact("alpha"), document("replacement", "beta"))));

        final SearchResult result = kernel.search(request("beta", 10));
        assertEquals(1L, result.totalHits());
        final SearchHit hit = result.hits().get(0);
        assertNotEquals(oldIndexed.barrelId(), hit.barrelId());
        assertEquals(0, hit.localDocId());
        assertSame(oldIndexed, kernel.currentState().barrels().get(0).indexedBarrel());
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void oldSnapshotUnaffectedByUpdate() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        try (ResidentReaderSnapshot snapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            kernel.applyMutations(List.of(new UpdateDocument(exact("alpha"), document("replacement", "beta"))));

            assertEquals(1L, kernel.search(request("alpha", 10), snapshot).totalHits());
            assertEquals(0L, kernel.search(request("beta", 10), snapshot).totalHits());
            assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
            assertEquals(1L, kernel.search(request("beta", 10)).totalHits());
        }
    }

    @Test
    void openFailureRetiresUnownedManifestStateAndSuppressesFullHashCloseFailure() {
        final ResidentEncodedPostingIndex postingIndex = ResidentEncodedPostingIndex.build(barrel("alpha"));
        final CloseTrackingFullHashLookup lookup = new CloseTrackingFullHashLookup(
                postingIndex.termFieldId(0),
                postingIndex.termHashHigh(0),
                postingIndex.termHashLow(0),
                postingIndex.termPostingCount(0),
                true);
        final ResidentEncodedPostingIndex fullHashIndex = postingIndex.withFieldTermFullHashLookup(lookup);
        final ResidentManifestState state = manifestState(publishedBarrel(0L, fullHashIndex));
        final IllegalArgumentException primaryFailure =
                new IllegalArgumentException("forced open validation failure");

        ResidentTankerKernel.retireManifestStateAfterOpenFailure(state, primaryFailure);

        assertEquals(1, lookup.closeCount());
        assertEquals(1, primaryFailure.getSuppressed().length);
        assertTrue(primaryFailure.getSuppressed()[0] instanceof IllegalStateException);
        assertSame(lookup.closeFailure(), primaryFailure.getSuppressed()[0].getCause());

        ResidentTankerKernel.retireManifestStateAfterOpenFailure(state, primaryFailure);

        assertEquals(1, lookup.closeCount());
        assertEquals(1, primaryFailure.getSuppressed().length);
    }

    @Test
    void openFailureClosesPreManifestPersistentStateAndSuppressesFullHashCloseFailure() {
        final ResidentEncodedPostingIndex postingIndex = ResidentEncodedPostingIndex.build(barrel("alpha"));
        final CloseTrackingFullHashLookup lookup = new CloseTrackingFullHashLookup(
                postingIndex.termFieldId(0),
                postingIndex.termHashHigh(0),
                postingIndex.termHashLow(0),
                postingIndex.termPostingCount(0),
                true);
        final ResidentEncodedPostingIndex fullHashIndex = postingIndex.withFieldTermFullHashLookup(lookup);
        final ResidentPersistentFacadeState persistentState = persistentFacadeState(fullHashIndex);
        final IllegalArgumentException primaryFailure =
                new IllegalArgumentException("forced pre-manifest open validation failure");

        ResidentTankerKernel.closePersistentStateAfterOpenFailure(persistentState, false, primaryFailure);

        assertEquals(1, lookup.closeCount());
        assertEquals(1, primaryFailure.getSuppressed().length);
        assertTrue(primaryFailure.getSuppressed()[0] instanceof IllegalStateException);
        assertSame(lookup.closeFailure(), primaryFailure.getSuppressed()[0].getCause());

        ResidentTankerKernel.closePersistentStateAfterOpenFailure(persistentState, false, primaryFailure);

        assertEquals(1, lookup.closeCount());
        assertEquals(1, primaryFailure.getSuppressed().length);
    }

    @Test
    void openFailureDoesNotClosePersistentStateAfterManifestStateOwnsResources() {
        final ResidentEncodedPostingIndex postingIndex = ResidentEncodedPostingIndex.build(barrel("alpha"));
        final CloseTrackingFullHashLookup lookup = new CloseTrackingFullHashLookup(
                postingIndex.termFieldId(0),
                postingIndex.termHashHigh(0),
                postingIndex.termHashLow(0),
                postingIndex.termPostingCount(0),
                false);
        final ResidentEncodedPostingIndex fullHashIndex = postingIndex.withFieldTermFullHashLookup(lookup);
        final ResidentPersistentFacadeState persistentState = persistentFacadeState(fullHashIndex);
        final IllegalArgumentException primaryFailure =
                new IllegalArgumentException("forced transferred-resource open validation failure");

        ResidentTankerKernel.closePersistentStateAfterOpenFailure(persistentState, true, primaryFailure);

        assertEquals(0, lookup.closeCount());
        assertEquals(0, primaryFailure.getSuppressed().length);
    }

    @Test
    void manifestRetirementDefersFullHashCloseUntilPinnedSnapshotReleased() {
        final ResidentEncodedPostingIndex postingIndex = ResidentEncodedPostingIndex.build(barrel("alpha"));
        final CloseTrackingFullHashLookup lookup = new CloseTrackingFullHashLookup(
                postingIndex.termFieldId(0),
                postingIndex.termHashHigh(0),
                postingIndex.termHashLow(0),
                postingIndex.termPostingCount(0),
                false);
        final ResidentManifestState state =
                manifestState(publishedBarrel(0L, postingIndex.withFieldTermFullHashLookup(lookup)));

        try (ResidentReaderSnapshot snapshot = state.acquireSnapshot()) {
            assertNotNull(snapshot);
            state.retire();

            assertEquals(0, lookup.closeCount());
        }

        assertEquals(1, lookup.closeCount());

        state.retire();

        assertEquals(1, lookup.closeCount());
    }

    @Test
    void deleteFansOutAcrossMultipleBarrels() {
        final ResidentTankerKernel kernel = kernel(2);
        addDocuments(kernel, "alpha", "alpha", "alpha", "alpha", "alpha");
        assertTrue(kernel.activeManifest().activeBarrels().size() > 1);

        assertEquals(5L, kernel.deleteByQuery(exact("alpha")));

        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void deleteIsNotTopKTruncated() {
        final ResidentTankerKernel kernel = kernel(32);
        addDocuments(kernel, repeated("alpha", 12));
        final SearchResult topThree = kernel.search(request("alpha", 3));
        assertEquals(12L, topThree.totalHits());
        assertEquals(3, topThree.hits().size());

        assertEquals(12L, kernel.deleteByQuery(exact("alpha")));

        assertEquals(0L, kernel.search(request("alpha", 3)).totalHits());
    }

    @Test
    void searchWindowsReturnRequestedRankRangesInOrder() {
        final ResidentTankerKernel kernel = kernel(64);
        addDocuments(kernel, repeated("alpha", 35));

        final SearchResult first = kernel.search(request("alpha", SearchWindow.of(1, 10)));
        final SearchResult second = kernel.search(request("alpha", SearchWindow.of(11, 10)));
        final SearchResult prefetch = kernel.search(request("alpha", SearchWindow.of(1, 30)));

        assertEquals(35L, first.totalHits());
        assertEquals(35L, second.totalHits());
        assertEquals(35L, prefetch.totalHits());
        assertMetadataRange(first, 0, 10);
        assertMetadataRange(second, 10, 10);
        assertMetadataRange(prefetch, 0, 30);
    }

    @Test
    void firstWindowMatchesLegacyTopNAndBeyondAvailableWindowIsEmpty() {
        final ResidentTankerKernel kernel = kernel(64);
        addDocuments(kernel, repeated("alpha", 12));

        final SearchResult legacy = kernel.search(request("alpha", 10));
        final SearchResult firstWindow = kernel.search(request("alpha", SearchWindow.of(1, 10)));
        final SearchResult beyondAvailable = kernel.search(request("alpha", SearchWindow.of(21, 10)));

        assertEquals(legacy.hits(), firstWindow.hits());
        assertEquals(12L, beyondAvailable.totalHits());
        assertTrue(beyondAvailable.hits().isEmpty());
    }

    @Test
    void deleteDoesNotUseGlobalRouting() {
        final ResidentTankerKernel kernel = kernel(2);
        addDocuments(kernel, "alpha route", "beta", "alpha route");

        assertEquals(2L, kernel.deleteByQuery(exact("route")));

        assertEquals(0L, kernel.search(request("route", 10)).totalHits());
    }

    @Test
    void allLiveDocsSearchPathReturnsAllMatches() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "alpha", "alpha");

        assertEquals(3L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void sparseLiveDocsFilteringExcludesSparseDeletedDocs() {
        final ResidentTankerKernel kernel = kernel(16);
        addDocuments(kernel, "alpha sparse", "alpha", "alpha sparse", "alpha", "alpha sparse", "alpha");

        assertEquals(3L, kernel.deleteByQuery(exact("sparse")));

        assertEquals(3L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void clusteredLiveDocsFilteringExcludesClusteredDeletedDocs() {
        final ResidentTankerKernel kernel = kernel(16);
        addDocuments(kernel, "alpha cluster", "alpha cluster", "alpha cluster", "alpha", "alpha", "alpha");

        assertEquals(3L, kernel.deleteByQuery(exact("cluster")));

        assertEquals(3L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void generationIncrementsMonotonicallyForEffectiveBatches() {
        final ResidentTankerKernel kernel = kernel(8);

        addDocuments(kernel, "alpha");
        assertEquals(1L, kernel.activeManifest().generation().value());
        kernel.deleteByQuery(exact("alpha"));
        assertEquals(2L, kernel.activeManifest().generation().value());
        kernel.applyMutations(List.of(new UpdateDocument(exact("missing"), document("replacement", "beta"))));
        assertEquals(3L, kernel.activeManifest().generation().value());
    }

    @Test
    void generationDoesNotChangeForEmptyOrNoopMutationBatch() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        final long generation = kernel.activeManifest().generation().value();

        assertEquals(new org.egothor.kernel.api.indexing.IndexingResult(0L, 0L, 0),
                kernel.applyMutations(List.of()));
        assertEquals(generation, kernel.activeManifest().generation().value());
        assertEquals(new org.egothor.kernel.api.indexing.IndexingResult(0L, 0L, 0),
                kernel.applyMutations(List.of(new DeleteByQuery(exact("missing")))));
        assertEquals(generation, kernel.activeManifest().generation().value());
    }

    @Test
    void orderedBatchAddThenDeleteRemovesAddedDocument() {
        final ResidentTankerKernel kernel = kernel(8);

        kernel.applyMutations(List.of(
                new AddDocument(document("added", "alpha")),
                new DeleteByQuery(exact("alpha"))));

        assertEquals(1L, kernel.activeManifest().generation().value());
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void orderedBatchAddThenUpdateDeletesAddedDocumentBeforeReplacement() {
        final ResidentTankerKernel kernel = kernel(8);

        kernel.applyMutations(List.of(
                new AddDocument(document("added", "alpha")),
                new UpdateDocument(exact("alpha"), document("replacement", "beta"))));

        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(1L, kernel.search(request("beta", 10)).totalHits());
    }

    @Test
    void orderedBatchUpdateThenDeleteCanRemoveReplacement() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");

        kernel.applyMutations(List.of(
                new UpdateDocument(exact("alpha"), document("replacement", "beta")),
                new DeleteByQuery(exact("beta"))));

        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(0L, kernel.search(request("beta", 10)).totalHits());
    }

    @Test
    void repeatedDeletesInOneBatchAreIdempotent() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");

        final org.egothor.kernel.api.indexing.IndexingResult result = kernel.applyMutations(List.of(
                new DeleteByQuery(exact("alpha")),
                new DeleteByQuery(exact("alpha"))));

        assertEquals(1L, result.deletedDocuments());
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void barrelIdsAreMonotonicAndNotReused() {
        final ResidentTankerKernel kernel = kernel(2);
        addDocuments(kernel, "alpha", "beta", "gamma", "delta", "epsilon");

        final List<BarrelDescriptor> descriptors = kernel.activeManifest().activeBarrels();
        for (int index = 0; index < descriptors.size(); index++) {
            assertEquals(index, descriptors.get(index).barrelId());
        }

        kernel.applyMutations(List.of(new UpdateDocument(exact("alpha"), document("replacement", "zeta"))));

        final List<BarrelDescriptor> updatedDescriptors = kernel.activeManifest().activeBarrels();
        assertEquals(descriptors.size(), updatedDescriptors.get(updatedDescriptors.size() - 1).barrelId());
    }

    @Test
    void activeBarrelOrderingIsDeterministic() {
        final ResidentTankerKernel kernel = kernel(2);
        addDocuments(kernel, "alpha", "beta", "gamma", "delta", "epsilon");
        long previous = -1L;
        for (BarrelDescriptor descriptor : kernel.activeManifest().activeBarrels()) {
            assertTrue(descriptor.barrelId() > previous);
            previous = descriptor.barrelId();
            assertFalse(descriptor.fileSet().files().get(0).isAbsolute());
        }
    }

    @Test
    void liveDocsOnlyGenerationDoesNotRebuildPostingIndex() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta");
        final ResidentIndexedBarrel indexedBefore = kernel.currentState().barrels().get(0).indexedBarrel();

        kernel.deleteByQuery(exact("alpha"));

        assertSame(indexedBefore, kernel.currentState().barrels().get(0).indexedBarrel());
    }

    @Test
    void diagnosticsDescribeEmptyResidentAlphaPolicies() {
        final ResidentTankerKernel kernel = kernel(8);

        final ResidentDiagnosticsSnapshot diagnostics = kernel.diagnostics();

        assertEquals(0L, diagnostics.manifest().generation());
        assertEquals(0, diagnostics.manifest().activeBarrelCount());
        assertEquals(0, diagnostics.manifest().liveDocumentCount());
        assertEquals(0, diagnostics.manifest().deletedDocumentCount());
        assertFalse(diagnostics.manifest().persistent());
        assertTrue(diagnostics.barrels().isEmpty());
        assertEquals(
                "ExactTermQuery, PrefixQuery, WildcardQuery trailing-prefix sugar, "
                        + "G7f/G8e exact-prefix-phrase-proximity Boolean query strings",
                diagnostics.query().supportedQueryRoot());
        assertFalse(diagnostics.query().unsupportedQueryRoots().contains("PrefixQuery"));
        assertFalse(diagnostics.query().unsupportedQueryRoots().contains("query-language prefix roots"));
        assertTrue(diagnostics.query().fanOutOverActiveBarrels());
        assertTrue(diagnostics.query().numericFieldTermKeyLookup());
        assertTrue(diagnostics.query().requiresLexiconLookup());
        assertTrue(diagnostics.query().liveDocsFiltering());
        assertTrue(diagnostics.storage().compactStorageImplemented());
        assertFalse(diagnostics.storage().alignedStorageImplemented());
        assertTrue(diagnostics.storage().atomicBoundaryPolicy().contains("Pack7"));
        assertTrue(diagnostics.dynamization().replacementPublicationImplemented());
        assertFalse(diagnostics.dynamization().publicControlApiAvailable());
        assertFalse(diagnostics.messages().isEmpty());
    }

    @Test
    void diagnosticsDescribeMultiBarrelDeletedAndCompactLayoutState() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta", "gamma");
        kernel.deleteByQuery(exact("beta"));

        final ResidentDiagnosticsSnapshot diagnostics = kernel.diagnostics();

        assertEquals(3, diagnostics.manifest().activeBarrelCount());
        assertEquals(3, diagnostics.manifest().maxDocCount());
        assertEquals(2, diagnostics.manifest().liveDocumentCount());
        assertEquals(1, diagnostics.manifest().deletedDocumentCount());
        assertEquals(3, diagnostics.barrels().size());
        assertEquals(1, diagnostics.barrels().get(1).deletedDocumentCount());
        assertTrue(diagnostics.storage().totalPageCount() >= 3);
        assertTrue(diagnostics.storage().totalSliceCount() >= 3);
        assertTrue(diagnostics.storage().totalPayloadBytes() > 0);
        assertEquals(0, diagnostics.storage().totalPaddingBytes());
        for (final ResidentDiagnosticsSnapshot.BarrelDiagnostics barrel : diagnostics.barrels()) {
            assertEquals(barrel.maxDoc(), barrel.liveDocumentCount() + barrel.deletedDocumentCount());
            assertTrue(barrel.pageUtilizationRatio() >= 0.0d);
            assertTrue(barrel.pageUtilizationRatio() <= 1.0d);
        }
    }

    @Test
    void diagnosticsAreSnapshotsAndReportPinnedReaders() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta");
        try (ResidentReaderSnapshot snapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            final ResidentDiagnosticsSnapshot before = kernel.diagnostics();

            kernel.deleteByQuery(exact("alpha"));
            final ResidentDiagnosticsSnapshot after = kernel.diagnostics();

            assertEquals(1, before.manifest().pinnedReaderSnapshotCount());
            assertEquals(1L, before.manifest().generation());
            assertEquals(2, before.manifest().liveDocumentCount());
            assertEquals(0, before.manifest().deletedDocumentCount());
            assertEquals(2L, after.manifest().generation());
            assertEquals(1, after.manifest().liveDocumentCount());
            assertEquals(1, after.manifest().deletedDocumentCount());
            assertEquals(1L, kernel.search(request("alpha", 10), snapshot).totalHits());
        }
    }

    @Test
    void diagnosticsSnapshotListsAreImmutableAndGenerationStable() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta");
        final ResidentDiagnosticsSnapshot diagnostics = kernel.diagnostics();

        assertThrows(UnsupportedOperationException.class, () -> diagnostics.barrels().clear());
        assertThrows(UnsupportedOperationException.class, () -> diagnostics.query().unsupportedQueryRoots().clear());
        assertThrows(UnsupportedOperationException.class, () -> diagnostics.messages().clear());

        kernel.deleteByQuery(exact("alpha"));

        assertEquals(1L, diagnostics.manifest().generation());
        assertEquals(2, diagnostics.manifest().liveDocumentCount());
        assertEquals(0, diagnostics.manifest().deletedDocumentCount());
        assertEquals(1L, kernel.diagnostics().manifest().deletedDocumentCount());
    }

    @Test
    void diagnosticsDescribeReplacementDynamizationAfterMerge() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta", "gamma");
        final ResidentReplacementPlan plan =
                ResidentReplacementPlan.merge(kernel.activeManifest().generation().value(), 3L, 3, 0L, 1L, 2L);

        final ResidentReplacementResult result = kernel.applyReplacementPlan(plan);
        final ResidentDiagnosticsSnapshot diagnostics = kernel.diagnostics();

        assertTrue(result.replacementPublished());
        assertEquals(1, diagnostics.manifest().activeBarrelCount());
        assertEquals(result.replacementBarrelId(), diagnostics.barrels().get(0).barrelId());
        assertTrue(diagnostics.dynamization().postingEvidenceCompactionImplemented());
        assertTrue(diagnostics.dynamization().multiBarrelMergeImplemented());
        assertTrue(diagnostics.dynamization().strategyOwnedCandidateSelection());
        assertTrue(diagnostics.dynamization().deletedRatioCompactionCandidate());
        assertTrue(diagnostics.dynamization().activeBarrelPressureMergeCandidate());
    }

    @Test
    void liveDocsOnlyDeleteDoesNotMutateSourceCanonicalEvidence() {
        final ResidentTankerKernel kernel = evidenceKernel(1);
        addDocuments(kernel, "alpha");
        final ResidentPublishedBarrel sourceBarrel = kernel.currentState().barrels().getFirst();
        final ResidentCanonicalTermEvidence sourceEvidence =
                sourceBarrel.indexedBarrel().postingIndex().canonicalTermEvidence();

        kernel.deleteByQuery(exact("alpha"));

        assertCanonicalTerms(sourceEvidence, "alpha");
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void multiBarrelMergeDeduplicatesReplacementCanonicalEvidence() {
        final ResidentTankerKernel kernel = evidenceKernel(1);
        addDocuments(kernel, "alpha", "alpha", "beta");
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();
        final List<ResidentPublishedBarrel> activeBarrels = kernel.currentState().barrels();

        kernel.applyReplacementPlan(ResidentReplacementPlan.merge(
                generation,
                nextBarrelId,
                4,
                activeBarrels.get(0).indexedBarrel().barrelId(),
                activeBarrels.get(1).indexedBarrel().barrelId(),
                activeBarrels.get(2).indexedBarrel().barrelId()));

        final ResidentEncodedPostingIndex replacementIndex =
                barrelById(kernel.currentState().barrels(), nextBarrelId).indexedBarrel().postingIndex();
        assertCanonicalTerms(replacementIndex.canonicalTermEvidence(), "alpha", "beta");
        assertEquals(2L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(1L, kernel.search(request("beta", 10)).totalHits());
    }

    @Test
    void exactOnlyReplacementDoesNotAddCanonicalEvidence() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta");
        kernel.deleteByQuery(exact("beta"));
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();

        kernel.applyReplacementPlan(ResidentReplacementPlan.compact(generation, nextBarrelId, 4, 0L));

        assertEquals(0, kernel.currentState()
                .barrels()
                .getFirst()
                .indexedBarrel()
                .postingIndex()
                .canonicalTermEvidence()
                .count());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void replacementCompactionPreservesAndRemapsMetadataForLiveDocuments() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();
        final long sourceBarrelId = kernel.currentState().barrels().getFirst().indexedBarrel().barrelId();

        kernel.applyReplacementPlan(ResidentReplacementPlan.compact(generation, nextBarrelId, 4, sourceBarrelId));

        final ResidentEncodedPostingIndex replacementIndex =
                barrelById(kernel.currentState().barrels(), nextBarrelId).indexedBarrel().postingIndex();
        assertEquals(1, replacementIndex.metadataIndex().metadataCount());
        assertEquals("doc-0", replacementIndex.metadataIndex().metadata(0).utf8Text());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void replacementMergePreservesMetadataInTargetLocalDocOrder() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta", "gamma");
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();

        kernel.applyReplacementPlan(ResidentReplacementPlan.merge(generation, nextBarrelId, 4, 0L, 1L, 2L));

        final ResidentEncodedPostingIndex replacementIndex =
                kernel.currentState().barrels().getFirst().indexedBarrel().postingIndex();
        assertEquals(3, replacementIndex.metadataIndex().metadataCount());
        assertEquals("doc-0", replacementIndex.metadataIndex().metadata(0).utf8Text());
        assertEquals("doc-1", replacementIndex.metadataIndex().metadata(1).utf8Text());
        assertEquals("doc-2", replacementIndex.metadataIndex().metadata(2).utf8Text());
    }

    @Test
    void replacementCompactionRemapsFieldLengthsForLiveDocuments() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha beta", "deleted deleted deleted", "gamma");
        assertEquals(1L, kernel.deleteByQuery(exact("deleted")));
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();

        kernel.applyReplacementPlan(ResidentReplacementPlan.compact(generation, nextBarrelId, 4, 0L));

        final ResidentEncodedPostingIndex replacementIndex =
                barrelById(kernel.currentState().barrels(), nextBarrelId).indexedBarrel().postingIndex();
        assertEquals(1, replacementIndex.maxDoc());
        assertEquals(2, replacementIndex.fieldLengthOrUnavailable(0, FIELD_ID));
    }

    @Test
    void replacementMergePreservesFieldLengthsInTargetLocalDocOrder() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha beta", "gamma", "delta epsilon zeta");
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();

        kernel.applyReplacementPlan(ResidentReplacementPlan.merge(generation, nextBarrelId, 4, 0L, 1L, 2L));

        final ResidentEncodedPostingIndex replacementIndex =
                kernel.currentState().barrels().getFirst().indexedBarrel().postingIndex();
        assertEquals(2, replacementIndex.fieldLengthOrUnavailable(0, FIELD_ID));
        assertEquals(1, replacementIndex.fieldLengthOrUnavailable(1, FIELD_ID));
        assertEquals(3, replacementIndex.fieldLengthOrUnavailable(2, FIELD_ID));
    }

    @Test
    void diagnosticsAfterZeroLiveReplacementRetirementReportEmptyActiveState() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        kernel.deleteByQuery(exact("alpha"));
        final ResidentReplacementResult result = kernel.applyReplacementPlan(ResidentReplacementPlan.compact(
                kernel.activeManifest().generation().value(),
                kernel.currentState().nextBarrelId(),
                2,
                0L));

        final ResidentDiagnosticsSnapshot diagnostics = kernel.diagnostics();

        assertFalse(result.replacementPublished());
        assertEquals(0, diagnostics.manifest().activeBarrelCount());
        assertEquals(0, diagnostics.manifest().maxDocCount());
        assertEquals(0, diagnostics.manifest().liveDocumentCount());
        assertEquals(0, diagnostics.manifest().deletedDocumentCount());
        assertEquals(0, diagnostics.storage().totalPageCount());
        assertEquals(0, diagnostics.storage().totalSliceCount());
        assertTrue(diagnostics.barrels().isEmpty());
        assertTrue(diagnostics.dynamization().zeroLiveRetirementImplemented());
    }

    @Test
    void staleReplacementPlanRejectionDoesNotChangeDiagnostics() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta", "gamma");
        final ResidentReplacementPlan stalePlan = ResidentReplacementPlan.merge(
                kernel.activeManifest().generation().value(),
                kernel.currentState().nextBarrelId(),
                3,
                0L,
                1L);

        addDocuments(kernel, "delta");
        final ResidentDiagnosticsSnapshot before = kernel.diagnostics();

        assertThrows(ManifestCommitException.class, () -> kernel.applyReplacementPlan(stalePlan));

        final ResidentDiagnosticsSnapshot after = kernel.diagnostics();
        assertEquals(before.manifest().generation(), after.manifest().generation());
        assertEquals(before.manifest().activeBarrelCount(), after.manifest().activeBarrelCount());
        assertEquals(before.manifest().liveDocumentCount(), after.manifest().liveDocumentCount());
        assertEquals(before.storage().totalPayloadBytes(), after.storage().totalPayloadBytes());
    }

    @Test
    void replacementPlanRejectsPreviouslyActiveRetiredInputWithoutStateChange() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        kernel.deleteByQuery(exact("alpha"));
        kernel.applyReplacementPlan(ResidentReplacementPlan.compact(
                kernel.activeManifest().generation().value(),
                kernel.currentState().nextBarrelId(),
                2,
                0L));
        final ResidentDiagnosticsSnapshot before = kernel.diagnostics();

        assertThrows(ManifestCommitException.class, () -> kernel.applyReplacementPlan(ResidentReplacementPlan.compact(
                kernel.activeManifest().generation().value(),
                kernel.currentState().nextBarrelId(),
                2,
                0L)));

        final ResidentDiagnosticsSnapshot after = kernel.diagnostics();
        assertEquals(before.manifest().generation(), after.manifest().generation());
        assertEquals(0, after.manifest().activeBarrelCount());
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void snapshotRemainsStableAcrossAddDeleteUpdatePublication() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        try (ResidentReaderSnapshot snapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            kernel.applyMutations(List.of(
                    new AddDocument(document("added-beta", "beta")),
                    new DeleteByQuery(exact("alpha")),
                    new UpdateDocument(exact("missing"), document("added-gamma", "gamma"))));
            final SnapshotObservation oldSnapshot = new SnapshotObservation(
                    snapshot.manifestSnapshot().generation().value(),
                    kernel.search(request("alpha", 10), snapshot).totalHits(),
                    kernel.search(request("beta", 10), snapshot).totalHits(),
                    kernel.search(request("gamma", 10), snapshot).totalHits());

            assertEquals(1L, oldSnapshot.generation());
            assertEquals(1L, oldSnapshot.alphaHits());
            assertEquals(0L, oldSnapshot.betaHits());
            assertEquals(0L, oldSnapshot.gammaHits());
            try (ResidentReaderSnapshot newSnapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
                assertEquals(2L, newSnapshot.manifestSnapshot().generation().value());
                assertEquals(0L, kernel.search(request("alpha", 10), newSnapshot).totalHits());
                assertEquals(1L, kernel.search(request("beta", 10), newSnapshot).totalHits());
                assertEquals(1L, kernel.search(request("gamma", 10), newSnapshot).totalHits());
            }
            assertEquals(2L, kernel.diagnostics().manifest().generation());
        }
    }

    @Test
    void snapshotRemainsStableAcrossReplacementPublication() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta", "gamma");
        try (ResidentReaderSnapshot snapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            final long generation = kernel.activeManifest().generation().value();
            final long nextBarrelId = kernel.currentState().nextBarrelId();
            kernel.applyReplacementPlan(ResidentReplacementPlan.merge(generation, nextBarrelId, 3, 0L, 1L, 2L));
            final SnapshotObservation oldSnapshot = new SnapshotObservation(
                    snapshot.manifestSnapshot().generation().value(),
                    kernel.search(request("alpha", 10), snapshot).totalHits(),
                    kernel.search(request("beta", 10), snapshot).totalHits(),
                    kernel.search(request("gamma", 10), snapshot).totalHits());

            assertEquals(generation, oldSnapshot.generation());
            assertEquals(1L, oldSnapshot.alphaHits());
            assertEquals(1L, oldSnapshot.betaHits());
            assertEquals(1L, oldSnapshot.gammaHits());
            assertEquals(1, kernel.diagnostics().manifest().activeBarrelCount());
            try (ResidentReaderSnapshot newSnapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
                assertEquals(generation + 1L, newSnapshot.manifestSnapshot().generation().value());
                assertEquals(1L, kernel.search(request("alpha", 10), newSnapshot).totalHits());
                assertEquals(1L, kernel.search(request("beta", 10), newSnapshot).totalHits());
                assertEquals(1L, kernel.search(request("gamma", 10), newSnapshot).totalHits());
            }
        }
    }

    @Test
    void reorganizationPlanPublishesMultipleTargetGroupsInOneGeneration() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta", "gamma", "delta");
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();
        final ResidentReorganizationPlan plan = tieredReorganizationPlan(kernel, 2, 2);

        try (ResidentReaderSnapshot snapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            final ResidentReorganizationExecutionResult result = kernel.applyReorganizationPlan(plan);

            assertEquals(ResidentReorganizationExecutionStatus.PUBLISHED, result.status());
            assertEquals(generation + 1L, result.generation());
            assertEquals(generation + 1L, kernel.activeManifest().generation().value());
            assertEquals(nextBarrelId + 2L, result.nextBarrelId());
            assertEquals(2, result.targetGroupCount());
            assertEquals(4, result.sourceCount());
            assertEquals(0, result.retainedCount());
            assertEquals(2, result.writtenTargetCount());
            assertArrayEquals(new long[] {nextBarrelId, nextBarrelId + 1L}, result.replacementBarrelIds());
            assertEquals(4L, kernel.search(request("alpha", 10), snapshot).totalHits()
                    + kernel.search(request("beta", 10), snapshot).totalHits()
                    + kernel.search(request("gamma", 10), snapshot).totalHits()
                    + kernel.search(request("delta", 10), snapshot).totalHits());
        }

        assertEquals(2, kernel.activeManifest().activeBarrels().size());
        assertEquals(nextBarrelId, kernel.activeManifest().activeBarrels().get(0).barrelId());
        assertEquals(nextBarrelId + 1L, kernel.activeManifest().activeBarrels().get(1).barrelId());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(1L, kernel.search(request("beta", 10)).totalHits());
        assertEquals(1L, kernel.search(request("gamma", 10)).totalHits());
        assertEquals(1L, kernel.search(request("delta", 10)).totalHits());
    }

    @Test
    void reorganizationPlanRejectsStaleBaseAndSourceGenerationMismatch() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta");
        final ResidentReorganizationPlan plan = tieredReorganizationPlan(kernel, 2, 1);
        final long generation = kernel.activeManifest().generation().value();
        final ResidentReorganizationTargetGroup sourceMismatch = new ResidentReorganizationTargetGroup(
                ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS,
                plan.targetGroups().getFirst().compatibilityGroupId(),
                0L,
                0L,
                0L,
                2L,
                2L,
                new long[] {0L, 1L},
                new long[] {0L, 99L},
                Set.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT));
        final ResidentReorganizationPlan sourceMismatchPlan = reorganizationPlan(
                generation,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                List.of(sourceMismatch),
                new long[] {0L, 1L},
                new long[0]);
        final ResidentReorganizationPlan stalePlan = reorganizationPlan(
                generation - 1L,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                plan.targetGroups(),
                plan.sourceBarrelIds(),
                plan.retainedBarrelIds());

        assertThrows(ManifestCommitException.class, () -> kernel.applyReorganizationPlan(stalePlan));
        assertThrows(ManifestCommitException.class, () -> kernel.applyReorganizationPlan(sourceMismatchPlan));
        assertEquals(generation, kernel.activeManifest().generation().value());
        assertEquals(2, kernel.activeManifest().activeBarrels().size());
    }

    @Test
    void reorganizationPlanCompactsDeleteHeavyBarrelAndRejectsAllLiveCompaction() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta", "gamma");
        assertEquals(1L, kernel.deleteByQuery(exact("beta")));
        final ResidentPublishedBarrel source = firstDeletedBarrel(kernel.currentState().barrels());
        assertEquals(0, source.liveDocs().liveCount());
        final long generation = kernel.activeManifest().generation().value();
        final ResidentReorganizationTargetGroup compactionGroup = new ResidentReorganizationTargetGroup(
                ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL,
                compatibilityGroupIdFor(kernel.currentState(), source.indexedBarrel().barrelId()),
                0L,
                0L,
                0L,
                1L,
                1L,
                new long[] {source.indexedBarrel().barrelId()},
                new long[] {source.indexedBarrel().barrelGeneration()},
                Set.of(ResidentReorganizationReason.DELETE_RATIO_OVER_THRESHOLD));
        final ResidentReorganizationPlan compactionPlan = reorganizationPlan(
                generation,
                ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED,
                List.of(compactionGroup),
                compactionGroup.sourceBarrelIds(),
                retainedIdsExcept(kernel.currentState().barrels(), source.indexedBarrel().barrelId()));

        final ResidentReorganizationExecutionResult result = kernel.applyReorganizationPlan(compactionPlan);

        assertEquals(ResidentReorganizationExecutionStatus.PUBLISHED, result.status());
        assertEquals(generation + 1L, result.generation());
        assertEquals(1, result.targetGroupCount());
        assertEquals(1, result.sourceCount());
        assertEquals(0, result.writtenTargetCount());
        assertEquals(0L, kernel.search(request("beta", 10)).totalHits());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(1L, kernel.search(request("gamma", 10)).totalHits());

        final ResidentReorganizationTargetGroup allLiveGroup = new ResidentReorganizationTargetGroup(
                ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL,
                ResidentDynamizationSnapshot.from(
                        kernel.currentState(),
                        ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                        ResidentDynamizationPolicyConfig.defaults()).barrels().getFirst().compatibilityGroupId(),
                0L,
                0L,
                0L,
                2L,
                1L,
                new long[] {kernel.activeManifest().activeBarrels().getFirst().barrelId()},
                new long[] {kernel.activeManifest().activeBarrels().getFirst().barrelGeneration()},
                Set.of(ResidentReorganizationReason.DELETE_RATIO_OVER_THRESHOLD));
        final ResidentReorganizationPlan allLivePlan = reorganizationPlan(
                kernel.activeManifest().generation().value(),
                ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED,
                List.of(allLiveGroup),
                allLiveGroup.sourceBarrelIds(),
                retainedIdsAfterFirst(kernel.currentState().barrels()));

        assertThrows(ManifestCommitException.class, () -> kernel.applyReorganizationPlan(allLivePlan));
    }

    @Test
    void minimalDynamizationStrategyReturnsNoPlanForLowPressureAllLiveState() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta");
        final ResidentManifestState before = kernel.currentState();
        final ResidentMinimalDynamizationStrategy strategy = strategy(2, 2500, 4);

        final ResidentReplacementPlan plan = strategy.proposeReplacementPlan(before);

        assertNull(plan);
        assertSame(before, kernel.currentState());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void minimalDynamizationStrategyProposesDeletedRatioCompactionWithoutMutation() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta", "gamma", "delta");
        kernel.deleteByQuery(exact("alpha"));
        final ResidentManifestState before = kernel.currentState();
        final ResidentMinimalDynamizationStrategy strategy = strategy(3, 2500, 8);

        final ResidentReplacementPlan plan = strategy.proposeReplacementPlan(before);

        assertSame(before, kernel.currentState());
        assertEquals(ResidentReplacementKind.ONE_BARREL_COMPACTION, plan.kind());
        assertEquals(before.generation().value(), plan.expectedBaseGeneration());
        assertEquals(before.nextBarrelId(), plan.expectedNextBarrelId());
        assertArrayEquals(new long[] {0L}, plan.inputBarrelIds());
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(1L, kernel.search(request("beta", 10)).totalHits());
    }

    @Test
    void minimalDynamizationStrategyProposesBoundedPressureMergeDeterministically() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta", "gamma", "delta", "epsilon");
        final ResidentManifestState before = kernel.currentState();
        final ResidentMinimalDynamizationStrategy strategy = strategy(3, 5000, 3);

        final ResidentReplacementPlan plan = strategy.proposeReplacementPlan(before);

        assertSame(before, kernel.currentState());
        assertEquals(ResidentReplacementKind.MULTI_BARREL_MERGE, plan.kind());
        assertArrayEquals(new long[] {0L, 1L, 2L}, plan.inputBarrelIds());
        assertEquals(3, plan.maxInputBarrels());
    }

    @Test
    void minimalDynamizationCompactionTieBreaksByLowestBarrelId() {
        final ResidentTankerKernel kernel = kernel(2);
        addDocuments(
                kernel,
                "drop-left alpha",
                "left-live",
                "drop-right beta",
                "right-live");
        kernel.deleteByQuery(exact("drop-left"));
        kernel.deleteByQuery(exact("drop-right"));

        final ResidentReplacementPlan plan = strategy(2, 5000, 8).proposeReplacementPlan(kernel.currentState());

        assertEquals(ResidentReplacementKind.ONE_BARREL_COMPACTION, plan.kind());
        assertArrayEquals(new long[] {0L}, plan.inputBarrelIds());
    }

    @Test
    void minimalDynamizationMergeSelectionUsesLiveCountBeforeBarrelId() {
        final ResidentManifestState state = manifestState(
                publishedBarrel(0L, new ResidentAllLiveDocs(4), "a0", "a1", "a2", "a3"),
                publishedBarrel(1L, new ResidentAllLiveDocs(2), "b0", "b1"),
                publishedBarrel(2L, new ResidentAllLiveDocs(4), "c0", "c1", "c2", "c3"));

        final ResidentReplacementPlan plan = strategy(2, 5000, 2).proposeReplacementPlan(state);

        assertEquals(ResidentReplacementKind.MULTI_BARREL_MERGE, plan.kind());
        assertArrayEquals(new long[] {0L, 1L}, plan.inputBarrelIds());
    }

    @Test
    void minimalDynamizationMergeSelectionUsesMaxDocBeforeBarrelId() {
        final ResidentManifestState state = manifestState(
                publishedBarrel(0L, liveDocs(4, 0), "a0", "a1", "a2", "a3"),
                publishedBarrel(1L, liveDocs(4, 0), "b0", "b1", "b2", "b3"),
                publishedBarrel(2L, new ResidentAllLiveDocs(3), "c0", "c1", "c2"));

        final ResidentReplacementPlan plan = strategy(2, 10_000, 2).proposeReplacementPlan(state);

        assertEquals(ResidentReplacementKind.MULTI_BARREL_MERGE, plan.kind());
        assertArrayEquals(new long[] {0L, 2L}, plan.inputBarrelIds());
    }

    @Test
    void minimalDynamizationPolicyRejectsInvalidBoundaries() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentDynamizationPolicy(1, 5000, 2));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDynamizationPolicy(2, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDynamizationPolicy(2, 10_001, 2));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDynamizationPolicy(2, 5000, 0));
    }

    @Test
    void minimalDynamizationStrategyPlanBecomesStaleAfterInterveningPublication() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta", "gamma", "delta");
        final ResidentReplacementPlan plan = strategy(2, 5000, 2).proposeReplacementPlan(kernel.currentState());

        addDocuments(kernel, "epsilon");

        assertThrows(ManifestCommitException.class, () -> kernel.applyReplacementPlan(plan));
        assertEquals(1L, kernel.search(request("epsilon", 10)).totalHits());
    }

    @Test
    void minimalDynamizationSelectedCompactionExecutesZeroLivePolicy() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        kernel.deleteByQuery(exact("alpha"));
        final ResidentReplacementPlan plan = strategy(2, 10_000, 8).proposeReplacementPlan(kernel.currentState());

        final ResidentReplacementResult result = kernel.applyReplacementPlan(plan);

        assertFalse(result.replacementPublished());
        assertTrue(kernel.activeManifest().activeBarrels().isEmpty());
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void minimalDynamizationSelectedMergeExecutesThroughReplacementPublication() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "alpha beta", "gamma", "delta");
        final ResidentMinimalDynamizationStrategy strategy = strategy(3, 5000, 2);
        try (ResidentReaderSnapshot snapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            final ResidentReplacementPlan plan = strategy.proposeReplacementPlan(kernel.currentState());

            final ResidentReplacementResult result = kernel.applyReplacementPlan(plan);

            assertTrue(result.replacementPublished());
            assertEquals(2, kernel.activeManifest().activeBarrels().size());
            assertEquals(2L, kernel.search(request("alpha", 10)).totalHits());
            assertEquals(1L, kernel.search(request("beta", 10)).totalHits());
            assertEquals(1L, kernel.search(request("gamma", 10), snapshot).totalHits());
        }
    }

    @Test
    void replacementPlanValidationRejectsStaleDuplicateMissingAndFanInErrors() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta");
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();

        assertThrows(ManifestCommitException.class, () -> kernel.applyReplacementPlan(
                ResidentReplacementPlan.compact(generation - 1L, nextBarrelId, 2, 0L)));
        assertThrows(ManifestCommitException.class, () -> kernel.applyReplacementPlan(
                ResidentReplacementPlan.compact(generation, 0L, 2, 0L)));
        assertThrows(ManifestCommitException.class, () -> kernel.applyReplacementPlan(
                ResidentReplacementPlan.merge(generation, nextBarrelId, 3, 0L, 0L)));
        assertThrows(ManifestCommitException.class, () -> kernel.applyReplacementPlan(
                ResidentReplacementPlan.merge(generation, nextBarrelId, 3, 0L, 99L)));
        assertThrows(ManifestCommitException.class, () -> kernel.applyReplacementPlan(
                ResidentReplacementPlan.merge(generation, nextBarrelId, 1, 0L, 1L)));
    }

    @Test
    void volatileMergeReplacementPreservesSearchAndSnapshots() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha alpha", "beta", "alpha gamma");
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();
        try (ResidentReaderSnapshot snapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
            final ResidentReplacementResult result = kernel.applyReplacementPlan(
                    ResidentReplacementPlan.merge(generation, nextBarrelId, 4, 0L, 1L, 2L));

            assertEquals(generation + 1L, result.generation());
            assertTrue(result.replacementPublished());
            assertEquals(nextBarrelId, result.replacementBarrelId());
            assertEquals(1L, kernel.search(request("beta", 10), snapshot).totalHits());
            assertEquals(2L, kernel.search(request("alpha", 10)).totalHits());
            assertEquals(1L, kernel.search(request("beta", 10)).totalHits());
            assertEquals(1L, kernel.search(request("gamma", 10)).totalHits());
            assertEquals(1, kernel.activeManifest().activeBarrels().size());
            assertEquals(nextBarrelId + 1L, kernel.currentState().nextBarrelId());
        }
    }

    @Test
    void volatileZeroLiveReplacementRetiresSourceWithoutReplacement() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        kernel.deleteByQuery(exact("alpha"));
        final long generation = kernel.activeManifest().generation().value();
        final long nextBarrelId = kernel.currentState().nextBarrelId();

        final ResidentReplacementResult result = kernel.applyReplacementPlan(
                ResidentReplacementPlan.compact(generation, nextBarrelId, 2, 0L));

        assertEquals(generation + 1L, result.generation());
        assertFalse(result.replacementPublished());
        assertEquals(-1L, result.replacementBarrelId());
        assertTrue(kernel.activeManifest().activeBarrels().isEmpty());
        assertEquals(nextBarrelId, kernel.currentState().nextBarrelId());
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void postingEvidenceUnchangedAfterDelete() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha");
        final ResidentIndexedBarrel indexedBefore = kernel.currentState().barrels().get(0).indexedBarrel();
        final ResidentBarrelReader allLiveReader = new ResidentBarrelReader(
                indexedBefore,
                new ResidentAllLiveDocs(indexedBefore.barrel().localDocumentCount()));

        kernel.deleteByQuery(exact("alpha"));

        assertEquals(1, allLiveReader.lookup(key("alpha")).decodeNext(new int[1], new int[1]));
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void schemaSelectedPositionalFieldBuildsSealedRamEvidenceOnVolatileAdd() {
        final AnalyzerProfileDescriptor analyzer = analyzerDescriptor();
        final ResidentTankerKernel kernel = positionalKernel(8, analyzer);

        addDocuments(kernel, "alpha beta alpha");

        final ResidentIndexedBarrel indexedBarrel = kernel.currentState().barrels().get(0).indexedBarrel();
        assertTrue(indexedBarrel.hasPositionalEvidence());
        assertEquals(1L, kernel.search(request("alpha", 10, analyzer.analyzerId())).totalHits());
    }

    private static ResidentTankerKernel kernel(final int maxDocumentsPerBarrel) {
        return new ResidentTankerKernel(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        FIELD_NAME,
                        FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(maxDocumentsPerBarrel, 128, 64));
    }

    static ResidentTankerKernel positionalKernel(
            final int maxDocumentsPerBarrel,
            final AnalyzerProfileDescriptor analyzer) {
        return new ResidentTankerKernel(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        FIELD_NAME,
                        FIELD_ID,
                        analyzer.analyzerId(),
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(maxDocumentsPerBarrel, 128, 64),
                positionalSchema(analyzer),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE);
    }

    private static ResidentTankerKernel evidenceKernel(final int maxDocumentsPerBarrel) {
        return new ResidentTankerKernel(
                new EvidenceProjectionPlan(),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(maxDocumentsPerBarrel, 128, 64));
    }

    private static ResidentManifestState manifestState(final ResidentPublishedBarrel... barrels) {
        long nextBarrelId = 0L;
        for (final ResidentPublishedBarrel barrel : barrels) {
            nextBarrelId = Math.max(nextBarrelId, barrel.indexedBarrel().barrelId() + 1L);
        }
        return new ResidentManifestState(
                new ManifestGeneration(7L),
                new SchemaSnapshot(0L, List.of(), List.of(), List.of()),
                List.of(barrels),
                nextBarrelId);
    }

    private static ResidentPublishedBarrel publishedBarrel(
            final long barrelId,
            final org.egothor.kernel.api.live.LiveDocsView liveDocs,
            final String... bodies) {
        return new ResidentPublishedBarrel(new ResidentIndexedBarrel(barrelId, barrelId, barrel(bodies)), liveDocs);
    }

    private static ResidentPublishedBarrel publishedBarrel(
            final long barrelId,
            final ResidentEncodedPostingIndex postingIndex) {
        return new ResidentPublishedBarrel(
                new ResidentIndexedBarrel(
                        barrelId,
                        barrelId,
                        postingIndex,
                        postingIndex.maxDoc(),
                        new BarrelFileSet(List.of(Path.of("resident", "barrels", "test-" + barrelId)))),
                new ResidentAllLiveDocs(postingIndex.maxDoc()));
    }

    private static ResidentPersistentFacadeState persistentFacadeState(final ResidentEncodedPostingIndex postingIndex) {
        return new ResidentPersistentFacadeState(
                7L,
                -1L,
                1L,
                List.of(new ResidentPersistentFacadeBarrel(
                        0L,
                        0L,
                        postingIndex,
                        new ResidentAllLiveDocs(postingIndex.maxDoc()),
                        postingIndex.maxDoc(),
                        postingIndex.maxDoc(),
                        0,
                        new BarrelFileSet(List.of(Path.of("barrel-0-0.gdbb"), Path.of("live-7-0.gdbld"))),
                        "barrel-0-0.gdbb",
                        "live-7-0.gdbld",
                        128L,
                        1L,
                        96L,
                        2L)));
    }

    private static ResidentBitSetLiveDocs liveDocs(final int maxDoc, final int... deletedLocalDocIds) {
        final ResidentBitSetLiveDocs.MutableCopy mutableLiveDocs =
                ResidentBitSetLiveDocs.allLive(maxDoc).mutableCopy();
        for (final int localDocId : deletedLocalDocIds) {
            assertTrue(mutableLiveDocs.delete(localDocId));
        }
        return mutableLiveDocs.freeze();
    }

    private static ResidentMinimalDynamizationStrategy strategy(
            final int maxFanIn,
            final int deletedRatioThresholdBasisPoints,
            final int activeBarrelCountThreshold) {
        return new ResidentMinimalDynamizationStrategy(new ResidentDynamizationPolicy(
                maxFanIn,
                deletedRatioThresholdBasisPoints,
                activeBarrelCountThreshold));
    }

    private static ResidentReorganizationPlan tieredReorganizationPlan(
            final ResidentTankerKernel kernel,
            final int tieredK,
            final int maxTargetGroups) {
        final ResidentDynamizationSnapshot snapshot = ResidentDynamizationSnapshot.from(
                kernel.currentState(),
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                new ResidentDynamizationPolicyConfig(tieredK, maxTargetGroups, 128L, 2_500, 8, 1_024L));
        return new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY);
    }

    private static ResidentReorganizationPlan reorganizationPlan(
            final long generation,
            final ResidentDynamizationStrategyFamily strategyFamily,
            final List<ResidentReorganizationTargetGroup> targetGroups,
            final long[] sourceIds,
            final long[] retainedIds) {
        return new ResidentReorganizationPlan(
                generation,
                strategyFamily,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN,
                0L,
                0L,
                sourceIds,
                retainedIds,
                targetGroups,
                new ResidentDynamizationPlanningDiagnostics(
                        strategyFamily,
                        ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                        Math.addExact(sourceIds.length, retainedIds.length),
                        1,
                        sourceIds.length,
                        targetGroups.size(),
                        retainedIds.length,
                        0,
                        0,
                        0L,
                        0L,
                        Set.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT)),
                Set.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT));
    }

    private static long[] retainedIdsAfterFirst(final List<ResidentPublishedBarrel> barrels) {
        final long[] retainedIds = new long[Math.max(0, barrels.size() - 1)];
        for (int index = 1; index < barrels.size(); index++) {
            retainedIds[index - 1] = barrels.get(index).indexedBarrel().barrelId();
        }
        return retainedIds;
    }

    private static long[] retainedIdsExcept(final List<ResidentPublishedBarrel> barrels, final long sourceBarrelId) {
        int retainedCount = 0;
        for (final ResidentPublishedBarrel barrel : barrels) {
            if (barrel.indexedBarrel().barrelId() != sourceBarrelId) {
                retainedCount++;
            }
        }
        final long[] retainedIds = new long[retainedCount];
        int output = 0;
        for (final ResidentPublishedBarrel barrel : barrels) {
            final long barrelId = barrel.indexedBarrel().barrelId();
            if (barrelId != sourceBarrelId) {
                retainedIds[output] = barrelId;
                output++;
            }
        }
        return retainedIds;
    }

    private static ResidentPublishedBarrel firstDeletedBarrel(final List<ResidentPublishedBarrel> barrels) {
        for (final ResidentPublishedBarrel barrel : barrels) {
            if (barrel.liveDocs().liveCount() < barrel.liveDocs().maxDoc()) {
                return barrel;
            }
        }
        throw new AssertionError("Expected at least one barrel with deleted documents.");
    }

    private static int compatibilityGroupIdFor(final ResidentManifestState state, final long barrelId) {
        final ResidentDynamizationSnapshot snapshot = ResidentDynamizationSnapshot.from(
                state,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                ResidentDynamizationPolicyConfig.defaults());
        for (final ResidentBarrelDynamizationStatistics statistics : snapshot.barrels()) {
            if (statistics.staticStatistics().barrelId() == barrelId) {
                return statistics.compatibilityGroupId();
            }
        }
        throw new AssertionError("Expected compatibility group for barrel: " + barrelId);
    }

    private static void addDocuments(final ResidentTankerKernel kernel, final String... bodies) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(bodies.length);
        for (int index = 0; index < bodies.length; index++) {
            mutations.add(new AddDocument(document("doc-" + index, bodies[index])));
        }
        kernel.applyMutations(mutations);
    }

    private static ResidentPublishedBarrel barrelById(
            final List<ResidentPublishedBarrel> barrels,
            final long barrelId) {
        for (final ResidentPublishedBarrel barrel : barrels) {
            if (barrel.indexedBarrel().barrelId() == barrelId) {
                return barrel;
            }
        }
        throw new AssertionError("Expected replacement barrel was not published: " + barrelId);
    }

    private static String[] repeated(final String body, final int count) {
        final String[] values = new String[count];
        for (int index = 0; index < count; index++) {
            values[index] = body;
        }
        return values;
    }

    private static ResidentBarrel barrel(final String... bodies) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(
                bodies.length,
                128,
                64));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        FIELD_NAME,
                        FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile());
        for (int index = 0; index < bodies.length; index++) {
            assertEquals(
                    BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("source-" + index, bodies[index]))).status());
        }
        return assembler.seal();
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static SearchRequest request(final String term, final int topK) {
        return new SearchRequest(new ExactTermQuery(key(term)), topK);
    }

    private static SearchRequest request(final String term, final SearchWindow window) {
        return new SearchRequest(new ExactTermQuery(key(term)), window);
    }

    private static SearchRequest request(final String term, final int topK, final AnalyzerId analyzerId) {
        return new SearchRequest(new ExactTermQuery(key(term, analyzerId)), topK);
    }

    private static void assertMetadataRange(
            final SearchResult result,
            final int firstDocumentIndex,
            final int expectedCount) {
        assertEquals(expectedCount, result.hits().size());
        for (int index = 0; index < expectedCount; index++) {
            assertEquals("doc-" + (firstDocumentIndex + index), result.hits().get(index).metadata().utf8Text());
        }
    }

    private static ExactTermQuery exact(final String term) {
        return new ExactTermQuery(key(term));
    }

    private static FieldTermKey key(final String term) {
        return key(term, ANALYZER_ID);
    }

    private static FieldTermKey key(final String term, final AnalyzerId analyzerId) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = new Fnv1aTermHashFunction().hash(analyzerId, bytes, 0, bytes.length);
        return FieldTermKey.of(FIELD_ID, termHash);
    }

    private static SchemaSnapshot positionalSchema(final AnalyzerProfileDescriptor analyzer) {
        return new SchemaSnapshot(
                7L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        analyzer.analyzerId(),
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(new FieldGroup("_text", List.of(new FieldId(FIELD_ID)))),
                List.of(analyzer));
    }

    private static AnalyzerProfileDescriptor analyzerDescriptor() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static void assertCanonicalTerms(
            final ResidentCanonicalTermEvidence evidence,
            final String... expectedTerms) {
        assertEquals(expectedTerms.length, evidence.count());
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        for (int index = 0; index < expectedTerms.length; index++) {
            final byte[] expected = expectedTerms[index].getBytes(StandardCharsets.UTF_8);
            final TermHash expectedHash = hash.hash(
                    ANALYZER_ID,
                    expected,
                    0,
                    expected.length);
            assertEquals(FIELD_ID, evidence.fieldIdAt(index));
            assertEquals(ANALYZER_ID, evidence.analyzerIdAt(index));
            assertEquals(0, evidence.compareBytesAt(index, expected, 0, expected.length));
            assertEquals(expectedHash.high(), evidence.hashHighAt(index));
            assertEquals(expectedHash.low(), evidence.hashLowAt(index));
        }
    }

    private static final class EvidenceProjectionPlan implements FieldProjectionPlan {

        private final FieldProjection projection = new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE);

        @Override
        public int routeCount(final String sourceFieldName) {
            if (FIELD_NAME.equals(sourceFieldName)) {
                return 1;
            }
            return 0;
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            if (!FIELD_NAME.equals(sourceFieldName) || routeOrdinal != 0) {
                throw new IndexOutOfBoundsException("No test route exists for the supplied source field.");
            }
            return this.projection;
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int targetFieldId, final AnalyzerId analyzerId) {
            return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
        }
    }

    private static final class CloseTrackingFullHashLookup implements ResidentFieldTermKeyFullHashLookup {

        private final int fieldId;
        private final long termHashHigh;
        private final long termHashLow;
        private final int postingCount;
        private final boolean throwOnClose;
        private final IOException closeFailure;
        private final AtomicInteger closeCount;

        CloseTrackingFullHashLookup(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int postingCount,
                final boolean throwOnClose) {
            this.fieldId = fieldId;
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.postingCount = postingCount;
            this.throwOnClose = throwOnClose;
            this.closeFailure = new IOException("tracked full-hash close failure");
            this.closeCount = new AtomicInteger();
        }

        @Override
        public int lookupBucket(final int fieldId, final long termHashHigh, final long termHashLow) {
            if (this.fieldId == fieldId && this.termHashHigh == termHashHigh && this.termHashLow == termHashLow) {
                return 0;
            }
            return MISSING_BUCKET;
        }

        @Override
        public int termCount() {
            return 1;
        }

        @Override
        public int bucketCount() {
            return 1;
        }

        @Override
        public int fieldIdAtBucket(final int bucket) {
            return this.fieldId;
        }

        @Override
        public long termHashHighAtBucket(final int bucket) {
            return this.termHashHigh;
        }

        @Override
        public long termHashLowAtBucket(final int bucket) {
            return this.termHashLow;
        }

        @Override
        public int postingCountAtBucket(final int bucket) {
            return this.postingCount;
        }

        @Override
        public int firstSliceIndexAtBucket(final int bucket) {
            return 0;
        }

        @Override
        public int sliceCountAtBucket(final int bucket) {
            return 1;
        }

        @Override
        public int termIndexAtBucket(final int bucket) {
            return 0;
        }

        @Override
        public int runtimeBytes() {
            return 64;
        }

        @Override
        public void close() throws IOException {
            this.closeCount.incrementAndGet();
            if (this.throwOnClose) {
                throw this.closeFailure;
            }
        }

        int closeCount() {
            return this.closeCount.get();
        }

        IOException closeFailure() {
            return this.closeFailure;
        }
    }

    private record SnapshotObservation(long generation, long alphaHits, long betaHits, long gammaHits) {
    }
}

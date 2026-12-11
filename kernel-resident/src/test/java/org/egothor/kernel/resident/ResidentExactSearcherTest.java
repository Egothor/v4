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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.lexicon.LocalLexicon;
import org.egothor.kernel.api.posting.PostingDirectory;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.MatchAllQuery;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchWindow;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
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
import org.junit.jupiter.api.Test;

final class ResidentExactSearcherTest {

    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);

    @Test
    void perfP22BoundsResidentRankingStorage() {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(140, 512, 32));
        final DocumentIngestCompiler compiler = compiler(new Fnv1aTermHashFunction());
        for (int id = 0; id < 128; id++) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document("doc-" + id, "alp"))).status());
        }
        try (ResidentBarrelReader reader = new ResidentBarrelReader(3L, assembler.seal())) {
            for (final int count : new int[] {0, 3, 96, 128}) {
                for (final int first : new int[] {0, 2, 90, 99}) {
                    final ResidentTopKCollector collector = new ResidentTopKCollector(100);
                    final int[] ids = new int[count];
                    final double[] scores = new double[count];
                    for (int i = 0; i < count; i++) {
                        ids[i] = count - 1 - i;
                        scores[i] = 1.0;
                    }
                    collector.offerScoredDocuments(3L, 0, ids, scores, count);
                    final SearchWindow window = SearchWindow.of(first + 1, 100 - first);
                    final SearchResult page = collector.result(count, List.of(reader), window);
                    final int retained = Math.min(count, 100);
                    assertEquals(Math.max(0, retained - first), page.hits().size());
                    for (int i = 0; i < page.hits().size(); i++) {
                        assertHit(page.hits().get(i), 3L, first + i, 1.0);
                    }
                    assertEquals(page.hits(), collector.result(count, List.of(reader), window).hits());
                    collector.offerScoredDocuments(3L, 0, new int[] {0}, new double[] {2.0}, 1);
                    assertHit(collector.result(count + 1L, List.of(reader)).hits().getFirst(), 3L, 0, 2.0);
                    collector.reset();
                    assertTrue(collector.result(0L, List.of(reader)).hits().isEmpty());
                }
            }
        }
    }

    @Test
    void reviewF0021GenericBarrelReaderFiltersWithoutFrequencyRankingOrLegacyWarning() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrelReader source = new ResidentBarrelReader(5, barrel(hash, "alpha", "alpha alpha"));
        final BarrelReader reader = new BarrelReader() {
            @Override
            public long barrelId() {
                return source.barrelId();
            }

            @Override
            public PostingDirectory postingDirectory() {
                return source.postingDirectory();
            }

            @Override
            public LiveDocsView liveDocs() {
                return source.liveDocs();
            }

            @Override
            public LocalLexicon localLexicon() {
                return source.localLexicon();
            }

            @Override
            public PostingCursor lookup(final FieldTermKey key) {
                return source.lookup(key);
            }

            @Override
            public boolean hasDocumentKey(final int doc) {
                return source.hasDocumentKey(doc);
            }

            @Override
            public DocumentKey documentKey(final int doc) {
                return source.documentKey(doc);
            }

            @Override
            public boolean hasDocumentMetadata(final int doc) {
                return source.hasDocumentMetadata(doc);
            }

            @Override
            public DocumentMetadata documentMetadata(final int doc) {
                return source.documentMetadata(doc);
            }

            @Override
            public void close() {
                source.close();
            }
        };
        try (reader; ResidentBarrelReader second = new ResidentBarrelReader(2, barrel(hash, "alpha"))) {
            final SearchResult result = new ResidentExactSearcher(1).search(new SearchRequest(
                    new ExactTermQuery(key(hash, "alpha")), 2,
                    SearchOptions.defaults().withScoringOptions(ScoringOptions.booleanFilter())), List.of(reader, second));
            assertEquals(3, result.totalHits());
            for (int i = 0; i < 2; i++) {
                assertEquals(5L, result.hits().get(i).barrelId());
                assertEquals(i, result.hits().get(i).localDocId());
                assertEquals(0L, Double.doubleToRawLongBits(result.hits().get(i).score()));
            }
            assertEquals(SearchDiagnostics.empty(), result.diagnostics());
        }
    }

    @Test
    void reviewF0025ResidentHeapExtractionRetainsBarrelTieBreak() {
        final ResidentBarrel source = barrel(new Fnv1aTermHashFunction(), "alpha");
        final List<ResidentBarrelReader> readers = List.of(
                new ResidentBarrelReader(3L, source), new ResidentBarrelReader(8L, source));
        for (final int count : new int[] {1, 128, 4096}) {
            final ResidentTopKCollector collector = new ResidentTopKCollector(count);
            for (int index = 0; index < count; index++) {
                final int reader = index % 2;
                collector.offerScoredDocuments(readers.get(reader).barrelId(), reader,
                        new int[] {0}, new double[] {1.0 + index / 2}, 1);
            }
            final SearchResult result = collector.result(count, readers);
            for (int rank = 0; rank < count; rank++) {
                final int group = (count - 1 - rank) / 2;
                final long barrelId = rank % 2 == 0 ? 3L : 8L;
                assertHit(result.hits().get(rank), barrelId, 0, group + 1.0);
            }
            assertEquals(result.hits(), collector.result(count, readers).hits());
        }
    }

    @Test
    void exactTermHitAndMissUseNumericLookup() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha beta", "beta gamma");
        final ResidentBarrelReader reader = new ResidentBarrelReader(7L, barrel);
        final ResidentExactSearcher searcher = new ResidentExactSearcher(2);

        final SearchResult hitResult = searcher.search(request(key(hash, "beta"), 10), List.of(reader));

        assertEquals(2L, hitResult.totalHits());
        assertEquals(2, hitResult.hits().size());
        assertHit(hitResult.hits().get(0), 7L, 0, 1.0D);
        assertHit(hitResult.hits().get(1), 7L, 1, 1.0D);
        assertDiagnostic(hitResult, SearchQueryDiagnosticCode.SCORING_FIELD_STATISTICS_UNAVAILABLE);

        final SearchResult missResult = searcher.search(request(key(hash, "missing"), 10), List.of(reader));

        assertEquals(0L, missResult.totalHits());
        assertTrue(missResult.hits().isEmpty());
    }

    @Test
    void currentFormatAbsentScoringFieldDoesNotUseLegacyBaseline() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha");
        final ResidentBarrelReader reader = new ResidentBarrelReader(
                13L,
                barrel,
                scoringSchemaForField(FIELD_ID + 1));
        final ResidentExactSearcher searcher = new ResidentExactSearcher(2);

        final SearchResult result = searcher.search(request(key(hash, "alpha"), 10), List.of(reader));

        assertEquals(0L, result.totalHits());
        assertTrue(result.hits().isEmpty());
        assertTrue(result.diagnostics().queryDiagnostics().isEmpty());
    }

    @Test
    void duplicateTermEmissionsBecomeOneFrequencyPostingPerDocument() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrelReader reader = new ResidentBarrelReader(4L, barrel(hash, "alpha alpha alpha", "alpha"));
        final ResidentExactSearcher searcher = new ResidentExactSearcher(4);

        final SearchResult result = searcher.search(request(key(hash, "alpha"), 10), List.of(reader));

        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertHit(result.hits().get(0), 4L, 0, 3.0D);
        assertHit(result.hits().get(1), 4L, 1, 1.0D);
    }

    @Test
    void cursorDecodesBoundedBatchesAndRejectsZeroCapacityBeforeExhaustion() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrelReader reader = new ResidentBarrelReader(1L, barrel(hash, "alpha", "alpha", "alpha"));
        final PostingCursor cursor = reader.lookup(key(hash, "alpha"));
        final int[] localDocIds = new int[1];
        final int[] frequencies = new int[1];

        assertEquals(1, cursor.decodeNext(localDocIds, frequencies));
        assertEquals(0, localDocIds[0]);
        assertEquals(1, frequencies[0]);
        assertEquals(1, cursor.decodeNext(localDocIds, frequencies));
        assertEquals(1, localDocIds[0]);
        assertEquals(1, cursor.decodeNext(localDocIds, frequencies));
        assertEquals(2, localDocIds[0]);
        assertEquals(0, cursor.decodeNext(localDocIds, frequencies));

        final PostingCursor zeroCapacityCursor = reader.lookup(key(hash, "alpha"));
        assertThrows(IllegalArgumentException.class, () -> zeroCapacityCursor.decodeNext(new int[0], new int[0]));
    }

    @Test
    void searchAlwaysAppliesLiveDocsFilteringPath() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha", "alpha", "alpha");
        final ResidentBarrelReader reader = new ResidentBarrelReader(2L, barrel, new FilteringLiveDocs(3, 1));
        final ResidentExactSearcher searcher = new ResidentExactSearcher(2);

        final SearchResult result = searcher.search(request(key(hash, "alpha"), 10), List.of(reader));

        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertHit(result.hits().get(0), 2L, 0, 1.0D);
        assertHit(result.hits().get(1), 2L, 2, 1.0D);
    }

    @Test
    void deterministicTopKOrderingIsScoreThenBarrelThenLocalDocument() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrelReader highScore = new ResidentBarrelReader(5L, barrel(hash, "alpha alpha"));
        final ResidentBarrelReader lowBarrel = new ResidentBarrelReader(2L, barrel(hash, "alpha"));
        final ResidentBarrelReader highBarrel = new ResidentBarrelReader(9L, barrel(hash, "alpha"));
        final ResidentBarrelReader twoDocs = new ResidentBarrelReader(7L, barrel(hash, "alpha", "alpha"));
        final ResidentExactSearcher searcher = new ResidentExactSearcher(1);

        final SearchResult result = searcher.search(
                request(key(hash, "alpha"), 4),
                List.of(highBarrel, twoDocs, highScore, lowBarrel));

        assertEquals(5L, result.totalHits());
        assertEquals(4, result.hits().size());
        assertHit(result.hits().get(0), 5L, 0, 2.0D);
        assertHit(result.hits().get(1), 2L, 0, 1.0D);
        assertHit(result.hits().get(2), 7L, 0, 1.0D);
        assertHit(result.hits().get(3), 7L, 1, 1.0D);
    }

    @Test
    void residentExactLookupDoesNotRequireLexicon() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrelReader reader = new ResidentBarrelReader(3L, barrel(hash, "alpha"));
        final int[] localDocIds = new int[4];
        final int[] frequencies = new int[4];

        assertNull(reader.localLexicon());
        assertTrue(reader.postingDirectory().contains(key(hash, "alpha")));
        assertEquals(1, reader.postingDirectory().descriptor(key(hash, "alpha")).postingCount());
        assertEquals(1, reader.lookup(key(hash, "alpha")).decodeNext(localDocIds, frequencies));
        assertEquals(0, localDocIds[0]);
        assertEquals(1, frequencies[0]);
    }

    @Test
    void residentExactLookupIgnoresCanonicalTermEvidence() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = evidenceBarrel(hash, "alpha alpha", "alpha beta");
        final ResidentBarrelReader reader = new ResidentBarrelReader(11L, barrel);
        final ResidentExactSearcher searcher = new ResidentExactSearcher(2);

        final SearchResult result = searcher.search(request(key(hash, "alpha"), 10), List.of(reader));

        assertEquals(2, barrel.canonicalTermEvidenceCount());
        assertNull(reader.localLexicon());
        assertEquals(2L, result.totalHits());
        assertEquals(2, result.hits().size());
        assertHit(result.hits().get(0), 11L, 0, 2.0D);
        assertHit(result.hits().get(1), 11L, 1, 1.0D);
    }

    @Test
    void searchResultMaterializesKeyMetadataAndMixedDocuments() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final DocumentKey firstKey = key("key-only");
        final DocumentKey mixedKey = key("mixed");
        final DocumentMetadata metadataOnly = DocumentMetadata.utf8("metadata-only");
        final DocumentMetadata mixedMetadata = DocumentMetadata.binary(new byte[] {9, 8, 7});
        final ResidentBarrel barrel = barrel(
                hash,
                DocumentInput.withDocumentKey(
                        "doc-0",
                        List.of(new DocumentField("body", "alpha".getBytes(StandardCharsets.UTF_8))),
                        firstKey),
                DocumentInput.withDocumentMetadata(
                        "doc-1",
                        List.of(new DocumentField("body", "alpha".getBytes(StandardCharsets.UTF_8))),
                        metadataOnly),
                DocumentInput.withDocumentKeyAndMetadata(
                        "doc-2",
                        List.of(new DocumentField("body", "alpha".getBytes(StandardCharsets.UTF_8))),
                        mixedKey,
                        mixedMetadata));
        final ResidentExactSearcher searcher = new ResidentExactSearcher(2);

        final SearchResult result = searcher.search(
                request(key(hash, "alpha"), 10),
                List.of(new ResidentBarrelReader(17L, barrel)));

        assertEquals(3L, result.totalHits());
        assertEquals(3, result.hits().size());
        assertEquals(firstKey, result.hits().get(0).documentKey());
        assertFalse(result.hits().get(0).hasMetadata());
        assertFalse(result.hits().get(1).hasDocumentKey());
        assertEquals(metadataOnly, result.hits().get(1).metadata());
        assertEquals(mixedKey, result.hits().get(2).documentKey());
        assertEquals(mixedMetadata, result.hits().get(2).metadata());
        for (final SearchHit hit : result.hits()) {
            assertTrue(hit.hasDocumentKey() || hit.hasMetadata());
        }
    }

    @Test
    void metadataMaterializationRunsOnlyForReturnedTopKHits() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final RecordingMaterializationObserver observer = new RecordingMaterializationObserver();
        final ResidentExactSearcher searcher = new ResidentExactSearcher(1, observer);
        final ResidentBarrel barrel = barrel(hash, "alpha alpha alpha", "alpha", "alpha");

        final SearchResult result = searcher.search(
                request(key(hash, "alpha"), 1),
                List.of(new ResidentBarrelReader(23L, barrel)));

        assertEquals(3L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertEquals(0, result.hits().getFirst().localDocId());
        assertEquals(List.of(0), observer.metadataLocalDocIds);
    }

    @Test
    void rejectsUnsupportedQueryRoots() {
        final ResidentExactSearcher searcher = new ResidentExactSearcher();

        assertThrows(UnsupportedQueryException.class,
                () -> searcher.search(new SearchRequest(new MatchAllQuery(), 10), List.of()));
    }

    @Test
    void validatesReaderInputsAndLiveDocsShape() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha");
        final ResidentExactSearcher searcher = new ResidentExactSearcher();
        final SearchRequest request = request(key(hash, "alpha"), 10);

        assertThrows(IllegalArgumentException.class, () -> new ResidentBarrelReader(-1L, barrel));
        assertThrows(IllegalArgumentException.class, () -> new ResidentBarrelReader(1L, barrel, new FilteringLiveDocs(2, 1)));
        assertThrows(NullPointerException.class, () -> searcher.search(request, List.of((ResidentBarrelReader) null)));
    }

    private static SearchRequest request(final FieldTermKey key, final int topK) {
        return new SearchRequest(new ExactTermQuery(key), topK);
    }

    private static ResidentBarrel barrel(final Fnv1aTermHashFunction hash, final String... documents) {
        final DocumentInput[] inputs = new DocumentInput[documents.length];
        for (int index = 0; index < documents.length; index++) {
            inputs[index] = document("doc-" + index, documents[index]);
        }
        return barrel(hash, inputs);
    }

    private static ResidentBarrel barrel(final Fnv1aTermHashFunction hash, final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(16, 128, 32));
        final DocumentIngestCompiler compiler = compiler(hash);
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static ResidentBarrel evidenceBarrel(final Fnv1aTermHashFunction hash, final String... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(16, 128, 32));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new EvidenceProjectionPlan(),
                hash,
                IngestProfile.defaultProfile());
        for (int index = 0; index < documents.length; index++) {
            assertEquals(BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("doc-" + index, documents[index]))).status());
        }
        return assembler.seal();
    }

    private static DocumentIngestCompiler compiler(final Fnv1aTermHashFunction hash) {
        return DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        "body",
                        FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                hash,
                IngestProfile.defaultProfile());
    }

    private static SchemaSnapshot scoringSchemaForField(final int fieldId) {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("resident-exact-g9e1-fixture", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        return new SchemaSnapshot(
                11L,
                List.of(new FieldDefinition(
                        new FieldId(fieldId),
                        "other",
                        analyzer.analyzerId(),
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                        FieldStatisticsProfile.measuredInt32FieldLength())),
                List.of(new FieldGroup("_other", List.of(new FieldId(fieldId)))),
                List.of(analyzer));
    }

    private static FieldTermKey key(final Fnv1aTermHashFunction hash, final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = hash.hash(ANALYZER_ID, bytes, 0, bytes.length);
        return FieldTermKey.of(FIELD_ID, termHash);
    }

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField("body", body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static DocumentKey key(final String value) {
        final byte[] keyBytes = value.getBytes(StandardCharsets.UTF_8);
        return DocumentKey.of("test-policy", keyBytes, new TermHash(0L, keyBytes.length));
    }

    private static void assertHit(
            final SearchHit hit,
            final long barrelId,
            final int localDocId,
            final double score) {
        assertEquals(barrelId, hit.barrelId());
        assertEquals(localDocId, hit.localDocId());
        assertEquals(-1L, hit.globalId());
        assertEquals(score, hit.score());
    }

    private static void assertDiagnostic(final SearchResult result, final SearchQueryDiagnosticCode code) {
        for (int index = 0; index < result.diagnostics().queryDiagnostics().size(); index++) {
            if (result.diagnostics().queryDiagnostics().get(index).code() == code) {
                return;
            }
        }
        throw new AssertionError("Missing diagnostic code: " + code);
    }

    private static final class FilteringLiveDocs implements LiveDocsView {

        private final int maxDoc;
        private final int deletedDoc;

        private FilteringLiveDocs(final int maxDoc, final int deletedDoc) {
            this.maxDoc = maxDoc;
            this.deletedDoc = deletedDoc;
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the test live-doc range: " + localDocId);
            }
            return localDocId != this.deletedDoc;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public int liveCount() {
            return this.maxDoc - 1;
        }
    }

    private static final class RecordingMaterializationObserver implements ResidentResultMaterializationObserver {

        private final List<Integer> metadataLocalDocIds = new ArrayList<>();

        @Override
        public void beforeMetadataRead(final long barrelId, final int localDocId) {
            this.metadataLocalDocIds.add(localDocId);
        }
    }

    private static final class EvidenceProjectionPlan implements FieldProjectionPlan {

        private final FieldProjection projection = new FieldProjection(
                "body",
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE);

        @Override
        public int routeCount(final String sourceFieldName) {
            if ("body".equals(sourceFieldName)) {
                return 1;
            }
            return 0;
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            if (!"body".equals(sourceFieldName) || routeOrdinal != 0) {
                throw new IndexOutOfBoundsException("No test route exists for the supplied source field.");
            }
            return this.projection;
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int targetFieldId, final AnalyzerId analyzerId) {
            return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
        }
    }
}

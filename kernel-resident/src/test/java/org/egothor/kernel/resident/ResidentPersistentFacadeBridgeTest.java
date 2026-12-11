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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.egothor.kernel.api.analysis.AnalyzerId;
import java.util.List;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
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
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBarrel;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeBridge;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadePublicationEntry;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentFacadeState;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentResourceBounds;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentFacadeBridgeTest {

    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);

    @TempDir
    private Path tempDir;

    @Test
    void reopenedBarrelCanBeRepresentedWithoutIngestResidentBarrel() throws IOException {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final Path barrelFile = writeBarrel(7L, 0L, hash, "alpha beta", "beta gamma");
        final LiveDocsView liveDocs = new FilteringLiveDocs(2, 1);

        final ResidentPersistentFacadeState state = ResidentPersistentFacadeBridge.publish(
                this.tempDir,
                0L,
                -1L,
                8L,
                List.of(new ResidentPersistentFacadePublicationEntry(7L, 0L, barrelFile, liveDocs)),
                ResidentPersistentResourceBounds.defaults());
        final ResidentPersistentFacadeBarrel facadeBarrel = state.activeBarrels().getFirst();
        assertEquals(Path.of(barrelFile.getFileName().toString()), facadeBarrel.fileSet().files().getFirst());
        assertEquals(Files.size(barrelFile), facadeBarrel.barrelFileLength());
        final ResidentIndexedBarrel indexedBarrel = new ResidentIndexedBarrel(
                facadeBarrel.barrelId(),
                facadeBarrel.barrelGeneration(),
                facadeBarrel.postingIndex(),
                facadeBarrel.maxDoc(),
                facadeBarrel.fileSet());
        final ResidentBarrelReader reader = new ResidentBarrelReader(indexedBarrel, facadeBarrel.liveDocs());

        final SearchResult result = new ResidentExactSearcher(2).search(request(hash, "beta"), List.of(reader));

        assertEquals(1L, result.totalHits());
        assertEquals(1, result.hits().size());
        assertHit(result.hits().getFirst(), 7L, 0);
        assertThrows(IllegalStateException.class, indexedBarrel::barrel);
    }

    @Test
    void reopenedFacadeStateRetainsCanonicalTermEvidenceDescriptor() throws IOException {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final Path barrelFile = writeEvidenceBarrel(9L, 0L, hash, "alpha beta");
        final ResidentPersistentFacadeState state = ResidentPersistentFacadeBridge.publish(
                this.tempDir,
                0L,
                -1L,
                10L,
                List.of(new ResidentPersistentFacadePublicationEntry(
                        9L,
                        0L,
                        barrelFile,
                        new FilteringLiveDocs(1, -1))),
                ResidentPersistentResourceBounds.defaults());
        final ResidentPersistentFacadeBarrel facadeBarrel = state.activeBarrels().getFirst();

        assertTrue(facadeBarrel.hasCanonicalTermEvidence());
        assertEquals(2, facadeBarrel.canonicalTermEvidenceEntryCount());
    }

    @Test
    void oldManifestStateAndLiveDocsRemainUsableAfterNewerReopen() throws IOException {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final Path barrelFile = writeBarrel(3L, 0L, hash, "alpha", "alpha");
        final ResidentPersistentFacadeState firstState = ResidentPersistentFacadeBridge.publish(
                this.tempDir,
                0L,
                -1L,
                4L,
                List.of(new ResidentPersistentFacadePublicationEntry(
                        3L,
                        0L,
                        barrelFile,
                        new FilteringLiveDocs(2, -1))),
                ResidentPersistentResourceBounds.defaults());
        final ResidentManifestState oldManifestState = manifestState(firstState);
        final LiveDocsView oldLiveDocs = firstState.activeBarrels().getFirst().liveDocs();

        final ResidentPersistentFacadeState secondState = ResidentPersistentFacadeBridge.publish(
                this.tempDir,
                1L,
                0L,
                4L,
                List.of(new ResidentPersistentFacadePublicationEntry(
                        3L,
                        0L,
                        barrelFile,
                        new FilteringLiveDocs(2, 1))),
                ResidentPersistentResourceBounds.defaults());

        assertEquals(2, oldLiveDocs.liveCount());
        assertEquals(2, search(oldManifestState, hash, "alpha").totalHits());
        assertEquals(1, search(manifestState(secondState), hash, "alpha").totalHits());
    }

    @Test
    void facadePublicationRejectsOversizedLiveDocsBeforeAllocation() throws IOException {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final Path barrelFile = writeBarrel(5L, 0L, hash, "alpha");
        final ResidentPersistentResourceBounds tinyBounds = new ResidentPersistentResourceBounds(
                16,
                1024,
                1024,
                1024,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                128L,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                16);

        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFacadeBridge.publish(
                this.tempDir,
                0L,
                -1L,
                6L,
                List.of(new ResidentPersistentFacadePublicationEntry(
                        5L,
                        0L,
                        barrelFile,
                        new HugeDeletedLiveDocs())),
                tinyBounds));
    }

    @Test
    void facadePublicationRejectsInconsistentLiveDocsCount() throws IOException {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final Path barrelFile = writeBarrel(6L, 0L, hash, "alpha", "alpha");

        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFacadeBridge.publish(
                this.tempDir,
                0L,
                -1L,
                7L,
                List.of(new ResidentPersistentFacadePublicationEntry(
                        6L,
                        0L,
                        barrelFile,
                        new InconsistentAllLiveDocs(2))),
                ResidentPersistentResourceBounds.defaults()));
    }

    private Path writeBarrel(
            final long barrelId,
            final long barrelGeneration,
            final Fnv1aTermHashFunction hash,
            final String... documents) throws IOException {
        final ResidentBarrel barrel = barrel(hash, documents);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel);
        return ResidentPersistentFacadeBridge.writeEncodedBarrel(this.tempDir, barrelId, barrelGeneration, index);
    }

    private Path writeEvidenceBarrel(
            final long barrelId,
            final long barrelGeneration,
            final Fnv1aTermHashFunction hash,
            final String... documents) throws IOException {
        final ResidentBarrel barrel = evidenceBarrel(hash, documents);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel);
        return ResidentPersistentFacadeBridge.writeEncodedBarrel(this.tempDir, barrelId, barrelGeneration, index);
    }

    private static ResidentManifestState manifestState(final ResidentPersistentFacadeState state) {
        final ResidentPersistentFacadeBarrel facadeBarrel = state.activeBarrels().getFirst();
        final ResidentIndexedBarrel indexedBarrel = new ResidentIndexedBarrel(
                facadeBarrel.barrelId(),
                facadeBarrel.barrelGeneration(),
                facadeBarrel.postingIndex(),
                facadeBarrel.maxDoc(),
                facadeBarrel.fileSet());
        final ResidentPublishedBarrel publishedBarrel = new ResidentPublishedBarrel(
                indexedBarrel,
                facadeBarrel.liveDocs());
        return new ResidentManifestState(
                new org.egothor.kernel.api.manifest.ManifestGeneration(state.manifestGeneration()),
                new SchemaSnapshot(0L, List.of(), List.of(), List.of()),
                List.of(publishedBarrel),
                state.nextBarrelId());
    }

    private static SearchResult search(
            final ResidentManifestState state,
            final Fnv1aTermHashFunction hash,
            final String term) {
        return new ResidentExactSearcher(2).search(request(hash, term), state.readers());
    }

    private static SearchRequest request(final Fnv1aTermHashFunction hash, final String term) {
        return new SearchRequest(new ExactTermQuery(key(hash, term)), 10);
    }

    private static ResidentBarrel barrel(final Fnv1aTermHashFunction hash, final String... documents) {
        return barrel(hash, new StaticFieldProjectionPlan(List.of(new FieldProjection(
                "body",
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE))), documents);
    }

    private static ResidentBarrel evidenceBarrel(final Fnv1aTermHashFunction hash, final String... documents) {
        return barrel(hash, new EvidenceProjectionPlan(), documents);
    }

    private static ResidentBarrel barrel(
            final Fnv1aTermHashFunction hash,
            final FieldProjectionPlan plan,
            final String... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(16, 128, 32));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                plan,
                hash,
                IngestProfile.defaultProfile());
        for (int index = 0; index < documents.length; index++) {
            assertEquals(BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("doc-" + index, documents[index]))).status());
        }
        return assembler.seal();
    }

    private static final class EvidenceProjectionPlan implements FieldProjectionPlan {

        private final StaticFieldProjectionPlan delegate = new StaticFieldProjectionPlan(List.of(new FieldProjection(
                "body",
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
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int targetFieldId, final AnalyzerId analyzerId) {
            return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
        }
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

    private static void assertHit(final SearchHit hit, final long barrelId, final int localDocId) {
        assertEquals(barrelId, hit.barrelId());
        assertEquals(localDocId, hit.localDocId());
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
            if (this.deletedDoc < 0) {
                return this.maxDoc;
            }
            return this.maxDoc - 1;
        }
    }

    private static final class HugeDeletedLiveDocs implements LiveDocsView {

        @Override
        public boolean isLive(final int localDocId) {
            return false;
        }

        @Override
        public int maxDoc() {
            return Integer.MAX_VALUE;
        }

        @Override
        public int liveCount() {
            return 0;
        }
    }

    private static final class InconsistentAllLiveDocs implements LiveDocsView {

        private final int maxDoc;

        private InconsistentAllLiveDocs(final int maxDoc) {
            this.maxDoc = maxDoc;
        }

        @Override
        public boolean isLive(final int localDocId) {
            return localDocId != 1;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public int liveCount() {
            return this.maxDoc;
        }
    }
}

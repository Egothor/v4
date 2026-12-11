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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentIdentityPolicy;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationResolutionStatus;
import org.egothor.kernel.api.identity.DocumentMutationResolverProfile;
import org.egothor.kernel.api.identity.DocumentMutationResolverStrategy;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.manifest.ManifestSnapshot;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentB9BoundedStressTest {

    private static final int SELECTED_DOCUMENTS = 10;
    private static final int SEARCH_TOP_K = 32;
    private static final Fnv1aTermHashFunction HASH = new Fnv1aTermHashFunction();

    @TempDir
    private Path tempDir;

    @Test
    void keyMutationReopenSnapshotAndCleanupStressIsBoundedAndDeterministic() throws IOException {
        final ResidentB9WorkloadProfiles.GeneratedCorpus corpus =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.SMALL_FUNCTIONAL);
        final List<DocumentInput> selectedDocuments = firstKeyedDocuments(corpus, SELECTED_DOCUMENTS);
        final ResidentPersistentOpenOptions options = options();
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            final IndexingResult seedResult = kernel.applyMutations(addMutations(selectedDocuments));
            final long initialGeneration = kernel.activeManifest().generation().value();
            final long initialLiveHits = selectedDocuments.size();

            assertEquals(new IndexingResult(initialLiveHits, 0L, selectedDocuments.size()), seedResult);
            assertEquals(1L, initialGeneration);
            assertEquals(selectedDocuments.size(), kernel.activeManifest().activeBarrels().size());
            assertExactHits(kernel, ResidentB9WorkloadProfiles.EXACT_COMMON_TERM, initialLiveHits);

            try (ResidentReaderSnapshot oldSnapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
                long expectedGeneration = initialGeneration;
                long expectedLiveHits = initialLiveHits;

                expectedGeneration =
                        updateByKey(kernel, selectedDocuments.get(0).documentKey(), 0, expectedGeneration);
                assertStableState(kernel, oldSnapshot, options, expectedGeneration, expectedLiveHits,
                        selectedDocuments.get(0).documentKey(), DocumentMutationResolutionStatus.UNIQUE_HIT);

                expectedGeneration = deleteByKey(kernel, selectedDocuments.get(1).documentKey(), expectedGeneration);
                expectedLiveHits--;
                assertStableState(kernel, oldSnapshot, options, expectedGeneration, expectedLiveHits,
                        selectedDocuments.get(1).documentKey(), DocumentMutationResolutionStatus.DELETED_CANDIDATE);

                expectedGeneration =
                        addOrUpdateByKey(kernel, selectedDocuments.get(1).documentKey(), 2, expectedGeneration);
                expectedLiveHits++;
                assertStableState(kernel, oldSnapshot, options, expectedGeneration, expectedLiveHits,
                        selectedDocuments.get(1).documentKey(), DocumentMutationResolutionStatus.UNIQUE_HIT);

                expectedGeneration =
                        updateByKey(kernel, selectedDocuments.get(2).documentKey(), 3, expectedGeneration);
                assertStableState(kernel, oldSnapshot, options, expectedGeneration, expectedLiveHits,
                        selectedDocuments.get(2).documentKey(), DocumentMutationResolutionStatus.UNIQUE_HIT);

                expectedGeneration = deleteByKey(kernel, selectedDocuments.get(3).documentKey(), expectedGeneration);
                expectedLiveHits--;
                assertStableState(kernel, oldSnapshot, options, expectedGeneration, expectedLiveHits,
                        selectedDocuments.get(3).documentKey(), DocumentMutationResolutionStatus.DELETED_CANDIDATE);

                expectedGeneration =
                        addOrUpdateByKey(kernel, selectedDocuments.get(3).documentKey(), 5, expectedGeneration);
                expectedLiveHits++;

                final ResidentPersistentCleanupResult dryRun = kernel.cleanupPersistentStorage(cleanupOptions(true));
                assertTrue(dryRun.dryRun());
                assertEquals(expectedGeneration, dryRun.currentGeneration());
                assertEquals(expectedGeneration, kernel.activeManifest().generation().value());

                final ResidentPersistentCleanupResult deleteMode = kernel.cleanupPersistentStorage(cleanupOptions(false));
                assertFalse(deleteMode.dryRun());
                assertEquals(expectedGeneration, deleteMode.currentGeneration());
                assertTrue(deleteMode.obsoleteCandidateCount() > 0);
                assertTrue(deleteMode.deletedFileCount() > 0);
                assertEquals(expectedGeneration, kernel.activeManifest().generation().value());

                assertStableState(kernel, oldSnapshot, options, expectedGeneration, expectedLiveHits,
                        selectedDocuments.get(3).documentKey(), DocumentMutationResolutionStatus.UNIQUE_HIT);
            }
        }
    }

    private static List<DocumentInput> firstKeyedDocuments(
            final ResidentB9WorkloadProfiles.GeneratedCorpus corpus,
            final int count) {
        final ArrayList<DocumentInput> selected = new ArrayList<>(count);
        for (DocumentInput document : corpus.documents()) {
            if (document.hasDocumentKey()) {
                selected.add(document);
                if (selected.size() == count) {
                    return List.copyOf(selected);
                }
            }
        }
        throw new AssertionError("B9 SMALL_FUNCTIONAL profile did not produce enough keyed documents.");
    }

    private static List<DocumentMutation> addMutations(final List<DocumentInput> documents) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(documents.size());
        for (DocumentInput document : documents) {
            mutations.add(new AddDocument(document));
        }
        return List.copyOf(mutations);
    }

    private static long updateByKey(
            final ResidentTankerKernel kernel,
            final DocumentKey key,
            final int round,
            final long expectedGeneration) {
        final IndexingResult result = kernel.updateByDocumentKey(key, replacementWithoutKey(round));

        assertEquals(new IndexingResult(1L, 1L, 2), result);
        assertEquals(expectedGeneration + 1L, kernel.activeManifest().generation().value());
        return expectedGeneration + 1L;
    }

    private static long deleteByKey(
            final ResidentTankerKernel kernel,
            final DocumentKey key,
            final long expectedGeneration) {
        assertEquals(1L, kernel.deleteByDocumentKey(key));
        assertEquals(expectedGeneration + 1L, kernel.activeManifest().generation().value());
        return expectedGeneration + 1L;
    }

    private static long addOrUpdateByKey(
            final ResidentTankerKernel kernel,
            final DocumentKey key,
            final int round,
            final long expectedGeneration) {
        final DocumentKeyAddOrUpdateResult result =
                kernel.addOrUpdateDocumentsByDocumentKey(List.of(replacementWithKey(key, round)));

        assertEquals(new DocumentKeyAddOrUpdateResult(1L, 1L, 0L, 0L, 0L, 1L, 1, 1, 2), result);
        assertEquals(expectedGeneration + 1L, kernel.activeManifest().generation().value());
        return expectedGeneration + 1L;
    }

    private void assertStableState(
            final ResidentTankerKernel kernel,
            final ResidentReaderSnapshot oldSnapshot,
            final ResidentPersistentOpenOptions options,
            final long expectedGeneration,
            final long expectedLiveHits,
            final DocumentKey checkedKey,
            final DocumentMutationResolutionStatus expectedKeyStatus) throws IOException {
        assertEquals(1L, oldSnapshot.manifestSnapshot().generation().value());
        assertEquals(expectedGeneration, kernel.activeManifest().generation().value());
        assertExactHits(kernel, ResidentB9WorkloadProfiles.EXACT_COMMON_TERM, expectedLiveHits);
        assertExactHits(kernel, oldSnapshot, ResidentB9WorkloadProfiles.EXACT_COMMON_TERM, SELECTED_DOCUMENTS);
        assertEquals(expectedKeyStatus, kernel.resolveDocumentKey(checkedKey).status());
        assertReopenState(options, expectedGeneration, expectedLiveHits, checkedKey, expectedKeyStatus);
    }

    private void assertReopenState(
            final ResidentPersistentOpenOptions options,
            final long expectedGeneration,
            final long expectedLiveHits,
            final DocumentKey checkedKey,
            final DocumentMutationResolutionStatus expectedKeyStatus) throws IOException {
        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            assertEquals(expectedGeneration, reopened.activeManifest().generation().value());
            assertExactHits(reopened, ResidentB9WorkloadProfiles.EXACT_COMMON_TERM, expectedLiveHits);
            assertEquals(expectedKeyStatus, reopened.resolveDocumentKey(checkedKey).status());
        }
    }

    private static void assertExactHits(
            final ResidentTankerKernel kernel,
            final String term,
            final long expectedHits) {
        assertEquals(expectedHits, kernel.search(request(term)).totalHits());
    }

    private static void assertExactHits(
            final ResidentTankerKernel kernel,
            final ResidentReaderSnapshot snapshot,
            final String term,
            final long expectedHits) {
        assertEquals(expectedHits, kernel.search(request(term), snapshot).totalHits());
    }

    private static SearchRequest request(final String term) {
        return new SearchRequest(new ExactTermQuery(fieldTermKey(term)), SEARCH_TOP_K);
    }

    private static FieldTermKey fieldTermKey(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = HASH.hash(ResidentB9WorkloadProfiles.ANALYZER, bytes, 0, bytes.length);
        return FieldTermKey.of(ResidentB9WorkloadProfiles.BODY_FIELD_ID, termHash);
    }

    private static DocumentInput replacementWithoutKey(final int round) {
        return DocumentInput.withDocumentMetadata(
                "b9f-update-" + round,
                List.of(bodyField(round)),
                DocumentMetadata.utf8("b9f-update-" + round));
    }

    private static DocumentInput replacementWithKey(final DocumentKey key, final int round) {
        return DocumentInput.withDocumentKey("b9f-add-or-update-" + round, List.of(bodyField(round)), key);
    }

    private static DocumentField bodyField(final int round) {
        return new DocumentField(
                ResidentB9WorkloadProfiles.BODY_FIELD,
                (ResidentB9WorkloadProfiles.EXACT_COMMON_TERM + " b9f_round_" + round)
                        .getBytes(StandardCharsets.UTF_8));
    }

    private static ResidentPersistentCleanupOptions cleanupOptions(final boolean dryRun) {
        return new ResidentPersistentCleanupOptions(dryRun, 0, Duration.ZERO, 16, true);
    }

    private static ResidentPersistentOpenOptions options() {
        return ResidentPersistentOpenOptions.defaults(
                projectionPlan(),
                HASH,
                IngestProfile.defaultProfile(),
                barrelConfig(),
                schema(),
                compatibility(),
                resolverProfile());
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                ResidentB9WorkloadProfiles.BODY_FIELD,
                ResidentB9WorkloadProfiles.BODY_FIELD_ID,
                ResidentB9WorkloadProfiles.ANALYZER,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static ResidentBarrelConfig barrelConfig() {
        return new ResidentBarrelConfig(16, 128, 64);
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(0L, List.of(), List.of(), List.of());
    }

    private static ResidentPersistentCompatibilityMetadata compatibility() {
        return ResidentPersistentCompatibilityMetadata.of(
                "schema-empty-v1",
                "analyzer-baseline-v1",
                "fnv1a-128",
                0,
                "fnv1a-default",
                "projection-body-field-2-analyzer-3-v1",
                "ingest-default-v1+b9f-stress",
                "barrel-16-128-64");
    }

    private static DocumentMutationResolverProfile resolverProfile() {
        return new DocumentMutationResolverProfile(
                identityPolicy(),
                List.of(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                16);
    }

    private static DocumentIdentityPolicy identityPolicy() {
        return DocumentIdentityPolicy.of(
                ResidentB9WorkloadProfiles.KEY_POLICY_ID,
                DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY);
    }
}

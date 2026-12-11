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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentIdentityPolicy;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationResolverProfile;
import org.egothor.kernel.api.identity.DocumentMutationResolverStrategy;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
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

final class ResidentB9nLocalStressSmokeTest {

    private static final int SELECTED_DOCUMENTS = 24;
    private static final int SEARCH_TOP_K = 64;
    private static final int SEARCH_OPERATIONS_PER_READER = 80;
    private static final int REOPEN_OPERATIONS = 24;
    private static final int MUTATION_OPERATIONS = 24;
    private static final Fnv1aTermHashFunction HASH = new Fnv1aTermHashFunction();

    @TempDir
    private Path tempDir;

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void sharedKernelSearchReopenSnapshotMutationAndCleanupStressSmoke() throws Exception {
        final ResidentB9WorkloadProfiles.GeneratedCorpus corpus =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.SMALL_FUNCTIONAL);
        final List<DocumentInput> selectedDocuments = firstKeyedDocuments(corpus, SELECTED_DOCUMENTS);
        final ResidentPersistentOpenOptions options = options();
        final SearchRequest commonRequest = request(ResidentB9WorkloadProfiles.EXACT_COMMON_TERM);
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            final IndexingResult seedResult = kernel.applyMutations(addMutations(selectedDocuments));

            assertEquals(new IndexingResult(SELECTED_DOCUMENTS, 0L, SELECTED_DOCUMENTS), seedResult);
            assertEquals(1L, kernel.activeManifest().generation().value());
            assertExactHits(kernel, commonRequest, SELECTED_DOCUMENTS);

            // This stress-smoke test intentionally exercises local concurrent lifecycle behavior;
            // it is not web-application code.
            try (ResidentReaderSnapshot pinnedSnapshot = (ResidentReaderSnapshot) kernel.acquireReaderSnapshot()) {
                final CountDownLatch start = new CountDownLatch(1);
                try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
                    final Future<Integer> currentSearches = executor.submit(
                            () -> runCurrentSearches(kernel, commonRequest, start));
                    final Future<Integer> pinnedSearches = executor.submit(
                            () -> runPinnedSnapshotSearches(kernel, pinnedSnapshot, commonRequest, start));
                    final Future<Integer> reopens = executor.submit(
                            () -> runReopenSearches(this.tempDir, options, commonRequest, start));
                    final Future<Integer> mutations = executor.submit(
                            () -> runSerializedUpdates(kernel, selectedDocuments, start));

                    start.countDown();

                    assertEquals(SEARCH_OPERATIONS_PER_READER, currentSearches.get());
                    assertEquals(SEARCH_OPERATIONS_PER_READER, pinnedSearches.get());
                    assertEquals(REOPEN_OPERATIONS, reopens.get());
                    assertEquals(MUTATION_OPERATIONS, mutations.get());
                }

                assertEquals(1L, pinnedSnapshot.manifestSnapshot().generation().value());
                assertExactHits(kernel, pinnedSnapshot, commonRequest, SELECTED_DOCUMENTS);
            }

            assertTrue(kernel.activeManifest().generation().value() > 1L);
            assertExactHits(kernel, commonRequest, SELECTED_DOCUMENTS);

            final ResidentPersistentCleanupResult dryRun = kernel.cleanupPersistentStorage(cleanupOptions(true));
            assertTrue(dryRun.dryRun());
            assertEquals(kernel.activeManifest().generation().value(), dryRun.currentGeneration());

            final ResidentPersistentCleanupResult deleteMode = kernel.cleanupPersistentStorage(cleanupOptions(false));
            assertFalse(deleteMode.dryRun());
            assertEquals(kernel.activeManifest().generation().value(), deleteMode.currentGeneration());
            assertTrue(deleteMode.obsoleteCandidateCount() > 0);
            assertTrue(deleteMode.deletedFileCount() > 0);
            assertExactHits(kernel, commonRequest, SELECTED_DOCUMENTS);
        }
    }

    private static int runCurrentSearches(
            final ResidentTankerKernel kernel,
            final SearchRequest request,
            final CountDownLatch start) throws InterruptedException {
        start.await();
        int completed = 0;
        for (int index = 0; index < SEARCH_OPERATIONS_PER_READER; index++) {
            assertTrue(kernel.search(request).totalHits() >= 0L);
            completed++;
        }
        return completed;
    }

    private static int runPinnedSnapshotSearches(
            final ResidentTankerKernel kernel,
            final ResidentReaderSnapshot snapshot,
            final SearchRequest request,
            final CountDownLatch start) throws InterruptedException {
        start.await();
        int completed = 0;
        for (int index = 0; index < SEARCH_OPERATIONS_PER_READER; index++) {
            assertExactHits(kernel, snapshot, request, SELECTED_DOCUMENTS);
            completed++;
        }
        return completed;
    }

    private static int runReopenSearches(
            final Path root,
            final ResidentPersistentOpenOptions options,
            final SearchRequest request,
            final CountDownLatch start) throws IOException, InterruptedException {
        start.await();
        int completed = 0;
        for (int index = 0; index < REOPEN_OPERATIONS; index++) {
            try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(root, options)) {
                assertTrue(reopened.activeManifest().generation().value() >= 1L);
                assertTrue(reopened.search(request).totalHits() >= 0L);
            }
            completed++;
        }
        return completed;
    }

    private static int runSerializedUpdates(
            final ResidentTankerKernel kernel,
            final List<DocumentInput> selectedDocuments,
            final CountDownLatch start) throws InterruptedException {
        start.await();
        int completed = 0;
        final IndexingResult expectedResult = new IndexingResult(1L, 1L, 2);
        for (int index = 0; index < MUTATION_OPERATIONS; index++) {
            final DocumentKey key = selectedDocuments.get(index % selectedDocuments.size()).documentKey();
            final IndexingResult result = kernel.updateByDocumentKey(key, replacementWithoutKey(index));
            assertEquals(expectedResult, result);
            completed++;
        }
        return completed;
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

    private static void assertExactHits(
            final ResidentTankerKernel kernel,
            final SearchRequest request,
            final long expectedHits) {
        assertEquals(expectedHits, kernel.search(request).totalHits());
    }

    private static void assertExactHits(
            final ResidentTankerKernel kernel,
            final ResidentReaderSnapshot snapshot,
            final SearchRequest request,
            final long expectedHits) {
        assertEquals(expectedHits, kernel.search(request, snapshot).totalHits());
    }

    private static SearchRequest request(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = HASH.hash(ResidentB9WorkloadProfiles.ANALYZER, bytes, 0, bytes.length);
        return new SearchRequest(
                new ExactTermQuery(FieldTermKey.of(ResidentB9WorkloadProfiles.BODY_FIELD_ID, termHash)),
                SEARCH_TOP_K);
    }

    private static DocumentInput replacementWithoutKey(final int round) {
        return DocumentInput.withDocumentMetadata(
                "b9n-update-" + round,
                List.of(bodyField(round)),
                DocumentMetadata.utf8("b9n-update-" + round));
    }

    private static DocumentField bodyField(final int round) {
        return new DocumentField(
                ResidentB9WorkloadProfiles.BODY_FIELD,
                (ResidentB9WorkloadProfiles.EXACT_COMMON_TERM + " b9n_round_" + round)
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
                "ingest-default-v1+b9n-stress",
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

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

package org.egothor.documentstore.internal.kappa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.egothor.documentstore.security.BellLaPadulaPolicy;
import org.egothor.documentstore.security.BellLaPadulaReadRule;
import org.egothor.documentstore.security.BellLaPadulaWriteRule;
import org.egothor.documentstore.security.BibaPolicy;
import org.egothor.documentstore.security.BibaReadRule;
import org.egothor.documentstore.security.BibaWriteRule;
import org.egothor.documentstore.security.DocumentSecurityCompartmentRule;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentTankerKernel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * K11h integration validation for the document-server-backed documentation indexing variant.
 *
 * <p>The variant is intentionally test-scoped: it demonstrates the K11e/K11g source-key path over
 * a bounded, deterministic subset of repository documentation without adding product CLI, HTTP,
 * OpenAPI, packaging, or route behavior.</p>
 */
final class KappaDocumentServerBackedDocumentationDemoVariantTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-k11h-demo");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT =
            KappaSha256Fingerprint.digestUtf8("k11h-demo-policy");
    private static final StoredFileEntryId FILE = new StoredFileEntryId("fle-k11h-demo-main");
    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 11L);
    private static final Fnv1aTermHashFunction HASH_FUNCTION = new Fnv1aTermHashFunction();
    private static final String KEY_POLICY_ID = "resident-document-key-disabled-v1";
    private static final String KNOWN_QUERY_TERM = "metadata";
    private static final int MAX_DOCUMENT_COUNT = 2;
    private static final long MAX_DOCUMENT_BYTES = 8_192L;
    private static final long MAX_CORPUS_BYTES = 16_384L;
    private static final List<String> SELECTED_DOCUMENTATION_PATHS = List.of(
            "guidance-examples/docs/examples/index-docs-corpus.md",
            "guidance-examples/docs/concepts/search-and-result-materialization.md");

    @TempDir
    private Path temporaryDirectory;

    @Test
    void documentServerBackedDocumentationDemoStoresIndexesSearchesAndMaterializesSafely() throws Exception {
        final List<DemoDocument> corpus = loadSelectedDocumentationCorpus();
        final KappaStorageRoot root = new KappaStorageRoot(temporaryDirectory.resolve("kappa-root"));
        final KappaDocumentServerBackedSourceRegistry registry = new KappaDocumentServerBackedSourceRegistry(
                KappaDocumentServerBackedIndexingAdapter.DEFAULT_SOURCE_REGISTRY_LIMIT, root, DOMAIN_ID);
        final List<AddDocument> mutations = new ArrayList<>(corpus.size());
        final CapturingAuditSink audit = new CapturingAuditSink();

        for (int index = 0; index < corpus.size(); index++) {
            final DemoDocument document = corpus.get(index);
            storeDocument(root, document, index, audit);
            final KappaDocumentServerBackedIndexingResult prepared = prepareDocument(root, document, audit);
            registry.register(prepared.entry());
            mutations.add(new AddDocument(prepared.entry().documentInput()));
            assertForgedDocumentServerBackedInputRejected(prepared.entry());
        }

        final ResidentTankerKernel kernel = kernel();
        kernel.applyMutations(List.copyOf(mutations));

        final SearchResult search = kernel.search(new SearchRequest(new ExactTermQuery(fieldTerm(KNOWN_QUERY_TERM)), 5));
        assertFalse(search.hits().isEmpty());
        final SearchHit hit = search.hits().get(0);
        final KappaDocumentServerBackedResultCard card = KappaDocumentServerBackedIndexingAdapter.materialize(
                hit,
                registry,
                root,
                DOMAIN_ID,
                FILE,
                authority(
                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));
        final String renderedDemoCard = renderDemoCard(card);

        assertEquals(MAX_DOCUMENT_COUNT, corpus.size());
        assertEquals(KappaDocumentServerBackedResultCardStatus.MATERIALIZED, card.status());
        assertTrue(card.metadata().sourceKeyFingerprint().startsWith("sha256:"));
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().displayUrl().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().title().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().storedAt().status());
        assertEquals("NO_PROJECTION", card.metadata().snippetStatus());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().snippetText().status());
        assertTrue(renderedDemoCard.contains("status=MATERIALIZED"));
        assertTrue(renderedDemoCard.contains("snippet=NO_PROJECTION"));
        assertFalse(renderedDemoCard.contains("guidance-examples/"));
        assertFalse(renderedDemoCard.contains("index-docs-corpus"));
        assertFalse(renderedDemoCard.contains("Search and result materialization"));
        assertFalse(renderedDemoCard.contains("barrelId"));
        assertFalse(renderedDemoCard.contains("localDocId"));
        assertFalse(audit.toString().contains("guidance-examples/"));
        assertFalse(audit.toString().contains("DocumentMetadata"));
        assertFalse(audit.toString().contains("Exact search request"));
        assertFalse(audit.toString().contains("index-docs-corpus"));
    }

    private static List<DemoDocument> loadSelectedDocumentationCorpus() throws IOException {
        if (SELECTED_DOCUMENTATION_PATHS.size() > MAX_DOCUMENT_COUNT) {
            throw new IllegalStateException("K11h documentation demo corpus selection is not bounded.");
        }
        final List<DemoDocument> documents = new ArrayList<>(SELECTED_DOCUMENTATION_PATHS.size());
        long totalBytes = 0L;
        for (final String relativePath : SELECTED_DOCUMENTATION_PATHS) {
            final Path relative = Path.of(relativePath);
            if (relative.isAbsolute() || relativePath.contains("..") || !relativePath.endsWith(".md")) {
                throw new IllegalStateException("K11h documentation demo corpus path is invalid.");
            }
            final Path path = resolveRepositoryPath(relative);
            if (!Files.isRegularFile(path)) {
                throw new IllegalStateException("K11h documentation demo corpus file is unavailable.");
            }
            final long byteCount = Files.size(path);
            if (byteCount <= 0L || byteCount > MAX_DOCUMENT_BYTES) {
                throw new IllegalStateException("K11h documentation demo corpus file violates byte bounds.");
            }
            totalBytes = Math.addExact(totalBytes, byteCount);
            if (totalBytes > MAX_CORPUS_BYTES) {
                throw new IllegalStateException("K11h documentation demo corpus violates total byte bounds.");
            }
            final String content = Files.readString(path, StandardCharsets.UTF_8);
            if (!content.contains(KNOWN_QUERY_TERM)) {
                throw new IllegalStateException("K11h documentation demo corpus does not contain the known query term.");
            }
            documents.add(new DemoDocument(relativePath, content));
        }
        return List.copyOf(documents);
    }

    private static Path resolveRepositoryPath(final Path relativePath) {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            final Path candidate = current.resolve(relativePath).normalize();
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        return relativePath;
    }

    private static void assertForgedDocumentServerBackedInputRejected(
            final KappaDocumentServerBackedIndexEntry entry) {
        final DocumentInput trustedInput = entry.documentInput();
        final DocumentKey trustedKey = trustedInput.documentKey();

        assertThrows(
                IllegalArgumentException.class,
                () -> DocumentInput.withDocumentKey(
                        "k11h-forged-document-server-backed-input",
                        List.of(new DocumentField(FIELD_NAME, bytes("forged"))),
                        trustedKey));
    }

    private static String renderDemoCard(final KappaDocumentServerBackedResultCard card) {
        return "k11h-document-server-backed-demo: status="
                + card.status()
                + ", fingerprint-present="
                + (card.metadata() != null)
                + ", display-url-present="
                + hasValue(card.metadata().displayUrl())
                + ", title-present="
                + hasValue(card.metadata().title())
                + ", stored-at-present="
                + hasValue(card.metadata().storedAt())
                + ", snippet="
                + card.metadata().snippetStatus()
                + ", snippet-text-present="
                + hasValue(card.metadata().snippetText());
    }

    private static boolean hasValue(final KappaResultCardField field) {
        return field.status() == KappaResultCardFieldStatus.AVAILABLE;
    }

    private static void storeDocument(
            final KappaStorageRoot root,
            final DemoDocument document,
            final int index,
            final CapturingAuditSink audit) {
        final KappaSourceKeyDocumentOperationResult result = KappaSourceKeyDocumentServerOperations.storeBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                document.sourceKey(),
                new StoredItemVersionId("ivn-k11h-demo-" + index),
                List.of(file(document.content(), index)),
                labelContext(ClassificationLevel.SECRET),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                trustedStorePolicy(),
                true,
                true,
                List.of("trusted-ingest"),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
    }

    private static KappaDocumentServerBackedIndexingResult prepareDocument(
            final KappaStorageRoot root,
            final DemoDocument document,
            final CapturingAuditSink audit) {
        final String token = KappaDocumentServerBackedIndexingAdapter.materializationToken(
                DOMAIN_ID,
                document.sourceKey(),
                FILE);
        final KappaDocumentServerBackedIndexingResult result =
                KappaDocumentServerBackedIndexingAdapter.prepareCurrentSourceForIndexing(
                        root,
                        DOMAIN_ID,
                        document.sourceKey(),
                        FILE,
                        KEY_POLICY_ID,
                        documentKeyHash(token),
                        FIELD_NAME,
                        authority(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE),
                        regulatedPolicy(),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.durable(audit));
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
        return result;
    }

    private static KappaStoreFileInput file(final String content, final int index) {
        return new KappaStoreFileInput(
                FILE,
                new StoredFileVersionId("fvn-k11h-demo-" + index),
                bytes(content));
    }

    private static KappaStoreSecurityLabelContext labelContext(final ClassificationLevel classificationLevel) {
        return KappaStoreSecurityLabelContext.regulated(
                label(classificationLevel, "item"),
                label(classificationLevel, "version"),
                List.of(label(classificationLevel, "file")));
    }

    private static SecurityDomainLabel label(final ClassificationLevel classificationLevel, final String suffix) {
        return new SecurityDomainLabel(
                DOMAIN_ID,
                "domain-" + suffix,
                classificationLevel,
                new CompartmentSet(List.of("finance")),
                IntegrityLevel.STANDARD,
                new ConflictDomain("client-" + suffix),
                new KeyRealmReference("realm-" + suffix, "erase-" + suffix),
                new CompartmentSet(List.of("need-to-know")),
                "security-regulated",
                "retention-full",
                "authority-regulated",
                7L,
                KappaSha256Fingerprint.digestUtf8("label-policy-" + suffix));
    }

    private static KappaDocumentServerAuthorizationPolicy regulatedPolicy() {
        return KappaDocumentServerAuthorizationPolicy.regulated(
                new BellLaPadulaPolicy(
                        true,
                        BellLaPadulaReadRule.NO_READ_UP,
                        BellLaPadulaWriteRule.SAME_LEVEL_WRITE,
                        DocumentSecurityCompartmentRule.REQUIRE_ALL),
                new BibaPolicy(
                        true,
                        BibaReadRule.READ_UNRESTRICTED,
                        BibaWriteRule.SAME_LEVEL_WRITE,
                        true,
                        List.of("trusted-ingest")),
                Integer.valueOf(ClassificationLevel.SECRET.code()),
                false,
                false);
    }

    private static KappaDocumentServerAuthorizationPolicy trustedStorePolicy() {
        return KappaDocumentServerAuthorizationPolicy.regulated(
                new BellLaPadulaPolicy(
                        true,
                        BellLaPadulaReadRule.NO_READ_UP,
                        BellLaPadulaWriteRule.TRUSTED_WRITE_ONLY,
                        DocumentSecurityCompartmentRule.REQUIRE_ALL),
                new BibaPolicy(
                        true,
                        BibaReadRule.READ_UNRESTRICTED,
                        BibaWriteRule.SAME_LEVEL_WRITE,
                        true,
                        List.of("trusted-ingest")),
                Integer.valueOf(ClassificationLevel.SECRET.code()),
                false,
                false);
    }

    private static KappaDocumentServerAuthorityEvidence authority(final KappaDocumentPermission... permissions) {
        return KappaDocumentServerAuthorityEvidence.accepted(new KappaDocumentServerSecurityContext(
                "subject",
                "security-domain",
                Set.of(permissions),
                List.of("document-user"),
                List.of("finance-users"),
                ClassificationLevel.SECRET.name(),
                ClassificationLevel.SECRET.code(),
                List.of("finance"),
                "STANDARD",
                IntegrityLevel.STANDARD.code(),
                "mfa",
                "aal2",
                POLICY_FINGERPRINT.toString(),
                "request",
                "correlation"));
    }

    private static ResidentTankerKernel kernel() {
        return ResidentTankerKernel.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        FIELD_NAME,
                        FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                HASH_FUNCTION,
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(8, 8_192, 4_096));
    }

    private static FieldTermKey fieldTerm(final String term) {
        final byte[] termBytes = bytes(term);
        return FieldTermKey.of(FIELD_ID, HASH_FUNCTION.hash(ANALYZER_ID, termBytes, 0, termBytes.length));
    }

    private static TermHash documentKeyHash(final String token) {
        final byte[] preimage = DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(KEY_POLICY_ID, token);
        return HASH_FUNCTION.hash(ANALYZER_ID, preimage, 0, preimage.length);
    }

    private static byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private record DemoDocument(String relativePath, String content) {

        private DemoDocument {
            if (!SELECTED_DOCUMENTATION_PATHS.contains(relativePath)) {
                throw new IllegalArgumentException("K11h documentation demo document path is not selected.");
            }
        }

        private DocumentSourceKey sourceKey() {
            return DocumentSourceKey.callerKey("repo-doc:" + relativePath);
        }
    }

    private static final class CapturingAuditSink implements KappaDocumentAuditSink {
        private final ArrayList<KappaDocumentAuditEvent> events = new ArrayList<>();

        @Override
        public void record(final KappaDocumentAuditEvent event) {
            events.add(event);
        }

        @Override
        public String toString() {
            return events.toString();
        }
    }
}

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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.FieldTermKey;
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
 * End-to-end tests for the K11g document-server-backed indexing and materialization adapter.
 */
final class KappaDocumentServerBackedIndexingAdapterTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-k11g");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT = KappaSha256Fingerprint.digestUtf8("k11g-policy");
    private static final DocumentSourceKey SOURCE_KEY = DocumentSourceKey.callerKey("https://example.invalid/k11g/a");
    private static final DocumentSourceKey OTHER_SOURCE_KEY =
            DocumentSourceKey.callerKey("https://example.invalid/k11g/b");
    private static final StoredItemVersionId VERSION_ONE = new StoredItemVersionId("ivn-k11g-v1");
    private static final StoredFileEntryId FILE = new StoredFileEntryId("fle-k11g-main");
    private static final StoredFileVersionId FILE_VERSION_ONE = new StoredFileVersionId("fvn-k11g-v1");
    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 11L);
    private static final Fnv1aTermHashFunction HASH_FUNCTION = new Fnv1aTermHashFunction();
    private static final String KEY_POLICY_ID = "resident-document-key-disabled-v1";
    private static final DocumentSourceKeyHashStrategy FORCED_HASH = (domainId, sourceKey) ->
            new DocumentSourceKeyHash(forcedHashBytes());

    @TempDir
    private Path temporaryDirectory;

    @Test
    void trustedDocumentServerBackedKeyCreationDoesNotReopenOrdinaryPrefixConstruction() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, "trusted construction source text");
        final KappaDocumentServerBackedIndexingResult prepared = prepare(root, SOURCE_KEY, "trusted");
        final String token = prepared.entry().materializationToken();
        final DocumentKey trusted = prepared.entry().documentInput().documentKey();

        assertTrue(DocumentKey.hasDocumentServerBackedIndexingPrefix(trusted.copyNormalizedKeyBytes()));
        assertEquals("ds:" + token, new String(trusted.copyNormalizedKeyBytes(), StandardCharsets.US_ASCII));
        assertFalse(trusted.toString().contains(token));
        assertFalse(new String(trusted.copyNormalizedKeyBytes(), StandardCharsets.US_ASCII).contains("example.invalid"));
        assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.fromUtf8(KEY_POLICY_ID, "ds:" + token, documentKeyHash(token)));
        assertThrows(
                NullPointerException.class,
                () -> DocumentKey.forDocumentServerBackedIndexing(
                        KEY_POLICY_ID,
                        token,
                        documentKeyHash(token),
                        null));
        assertThrows(
                IllegalArgumentException.class,
                () -> DocumentInput.withDocumentKey(
                        "ordinary-ds-forge",
                        List.of(new DocumentField(FIELD_NAME, bytes("forged"))),
                        trusted));
        assertThrows(
                IllegalArgumentException.class,
                () -> DocumentInput.withDocumentKeyAndMetadata(
                        "ordinary-ds-forge-with-metadata",
                        List.of(new DocumentField(FIELD_NAME, bytes("forged"))),
                        trusted,
                        DocumentMetadata.utf8("safe metadata")));
        assertThrows(
                IllegalArgumentException.class,
                () -> DocumentInput.withDocumentMetadata(
                                "ordinary-metadata-only",
                                List.of(new DocumentField(FIELD_NAME, bytes("forged"))),
                                DocumentMetadata.utf8("safe metadata"))
                        .withDocumentKey(trusted));
    }

    @Test
    void documentServerBackedIndexingSearchesAndMaterializesSafeResultCard() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, "alpha searchable document server text");
        final KappaDocumentServerBackedSourceRegistry registry = new KappaDocumentServerBackedSourceRegistry(
                KappaDocumentServerBackedIndexingAdapter.DEFAULT_SOURCE_REGISTRY_LIMIT, root, DOMAIN_ID);
        final KappaDocumentServerBackedIndexingResult prepared = prepare(root, SOURCE_KEY, "searchable");
        registry.register(prepared.entry());
        final ResidentTankerKernel kernel = kernel();
        kernel.applyMutations(List.of(new AddDocument(prepared.entry().documentInput())));

        final SearchResult search = kernel.search(new SearchRequest(new ExactTermQuery(fieldTerm("searchable")), 1));
        final SearchHit hit = search.hits().get(0);
        final CapturingAuditSink audit = new CapturingAuditSink();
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

        assertEquals(KappaDocumentServerBackedResultCardStatus.MATERIALIZED, card.status());
        assertTrue(card.metadata().sourceKeyFingerprint().startsWith("sha256:"));
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().displayUrl().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().title().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().storedAt().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().contentType().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().description().status());
        assertEquals("NO_PROJECTION", card.metadata().snippetStatus());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, card.metadata().snippetText().status());
        assertFalse(card.toString().contains("example.invalid"));
        assertFalse(audit.toString().contains("alpha searchable"));
    }

    @Test
    void ordinaryCallerSuppliedDocumentServerBackedKeyCannotBeIndexed() {
        final String token = KappaDocumentServerBackedIndexingAdapter.materializationToken(DOMAIN_ID, SOURCE_KEY, FILE);

        final IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.of(
                        KEY_POLICY_ID,
                        ("ds:" + token).getBytes(StandardCharsets.US_ASCII),
                        documentKeyHash(token)));

        assertFalse(failure.getMessage().contains(token));
    }

    @Test
    void materializationDeniesBeforeDisclosureWhenPermissionOrAuditFails() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, "beta materialized source text");
        final KappaDocumentServerBackedSourceRegistry registry = new KappaDocumentServerBackedSourceRegistry(
                KappaDocumentServerBackedIndexingAdapter.DEFAULT_SOURCE_REGISTRY_LIMIT, root, DOMAIN_ID);
        final KappaDocumentServerBackedIndexingResult prepared = prepare(root, SOURCE_KEY, "materialized");
        registry.register(prepared.entry());
        final ResidentTankerKernel kernel = kernel();
        kernel.applyMutations(List.of(new AddDocument(prepared.entry().documentInput())));
        final SearchHit hit = kernel.search(new SearchRequest(new ExactTermQuery(fieldTerm("materialized")), 1))
                .hits()
                .get(0);

        final KappaDocumentServerBackedResultCard denied = KappaDocumentServerBackedIndexingAdapter.materialize(
                hit,
                registry,
                root,
                DOMAIN_ID,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_METADATA, KappaDocumentPermission.DOCUMENT_READ_SNIPPET),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaDocumentServerBackedResultCard auditUnavailable = KappaDocumentServerBackedIndexingAdapter.materialize(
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
                KappaDocumentAuditSink.noOpForTests());

        assertEquals(KappaDocumentServerBackedResultCardStatus.DENIED, denied.status());
        assertNull(denied.metadata());
        assertEquals(KappaDocumentServerBackedResultCardStatus.AUDIT_UNAVAILABLE, auditUnavailable.status());
        assertNull(auditUnavailable.metadata());
        assertFalse(denied.toString().contains("beta materialized"));
        assertFalse(auditUnavailable.toString().contains("beta materialized"));
    }

    @Test
    void missingSourceMappingAndUnauthorizedSourceUseNonDisclosingResultShape() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, "gamma hidden source text");
        final KappaDocumentServerBackedIndexingResult prepared = prepare(root, SOURCE_KEY, "gamma");
        final ResidentTankerKernel kernel = kernel();
        kernel.applyMutations(List.of(new AddDocument(prepared.entry().documentInput())));
        final SearchHit hit = kernel.search(new SearchRequest(new ExactTermQuery(fieldTerm("gamma")), 1))
                .hits()
                .get(0);

        final KappaDocumentServerBackedResultCard missingMapping = KappaDocumentServerBackedIndexingAdapter.materialize(
                hit,
                new KappaDocumentServerBackedSourceRegistry(
                        KappaDocumentServerBackedIndexingAdapter.DEFAULT_SOURCE_REGISTRY_LIMIT, root, DOMAIN_ID),
                root,
                DOMAIN_ID,
                FILE,
                authority(
                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaDocumentServerBackedSourceRegistry registry = new KappaDocumentServerBackedSourceRegistry(
                KappaDocumentServerBackedIndexingAdapter.DEFAULT_SOURCE_REGISTRY_LIMIT, root, DOMAIN_ID);
        registry.register(prepared.entry());
        final KappaDocumentServerBackedResultCard unauthorized = KappaDocumentServerBackedIndexingAdapter.materialize(
                hit,
                registry,
                root,
                DOMAIN_ID,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(missingMapping, unauthorized);
        assertFalse(missingMapping.toString().contains("gamma hidden"));
        assertFalse(unauthorized.toString().contains("example.invalid"));
    }

    @Test
    void forcedSourceKeyHashCollisionDoesNotCollapseTrustedMaterializationMapping() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, "alpha collision source", FORCED_HASH);
        storeRegulated(root, OTHER_SOURCE_KEY, "bravo collision source", FORCED_HASH);
        final KappaDocumentServerBackedIndexingResult first = prepare(root, SOURCE_KEY, "alpha", FORCED_HASH);
        final KappaDocumentServerBackedIndexingResult second = prepare(root, OTHER_SOURCE_KEY, "bravo", FORCED_HASH);
        final KappaDocumentServerBackedSourceRegistry registry = new KappaDocumentServerBackedSourceRegistry(
                KappaDocumentServerBackedIndexingAdapter.DEFAULT_SOURCE_REGISTRY_LIMIT, root, DOMAIN_ID);
        registry.register(first.entry());
        registry.register(second.entry());
        final ResidentTankerKernel kernel = kernel();
        kernel.applyMutations(List.of(
                new AddDocument(first.entry().documentInput()),
                new AddDocument(second.entry().documentInput())));

        final SearchHit firstHit = kernel.search(new SearchRequest(new ExactTermQuery(fieldTerm("alpha")), 1))
                .hits()
                .get(0);
        final SearchHit secondHit = kernel.search(new SearchRequest(new ExactTermQuery(fieldTerm("bravo")), 1))
                .hits()
                .get(0);
        final KappaDocumentServerBackedResultCard firstCard = KappaDocumentServerBackedIndexingAdapter.materialize(
                firstHit,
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
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                FORCED_HASH);
        final KappaDocumentServerBackedResultCard secondCard = KappaDocumentServerBackedIndexingAdapter.materialize(
                secondHit,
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
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                FORCED_HASH);

        assertNotEquals(first.entry().materializationToken(), second.entry().materializationToken());
        assertEquals(SOURCE_KEY, registry.resolve(firstHit.documentKey()));
        assertEquals(OTHER_SOURCE_KEY, registry.resolve(secondHit.documentKey()));
        assertEquals(KappaDocumentServerBackedResultCardStatus.MATERIALIZED, firstCard.status());
        assertEquals(KappaDocumentServerBackedResultCardStatus.MATERIALIZED, secondCard.status());
    }

    @Test
    void durableRegistryCapacityIsEnforcedAfterReopen() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, "first capacity source");
        storeRegulated(root, OTHER_SOURCE_KEY, "second capacity source");
        final KappaDocumentServerBackedIndexingResult first = prepare(root, SOURCE_KEY, "first");
        final KappaDocumentServerBackedIndexingResult second = prepare(root, OTHER_SOURCE_KEY, "second");
        final KappaDocumentServerBackedSourceRegistry initial = new KappaDocumentServerBackedSourceRegistry(
                1, root, DOMAIN_ID);
        initial.register(first.entry());

        final KappaDocumentServerBackedSourceRegistry reopened = new KappaDocumentServerBackedSourceRegistry(
                1, root, DOMAIN_ID);
        assertThrows(KappaMaterializationMappingUnavailableException.class,
                () -> reopened.register(second.entry()));
        reopened.register(first.entry());
    }

    @Test
    void forgedFileEntryCannotReuseAnotherFilesToken() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, "original file entry source");
        final KappaDocumentServerBackedIndexEntry original = prepare(root, SOURCE_KEY, "original").entry();
        final KappaDocumentServerBackedSourceRegistry registry = new KappaDocumentServerBackedSourceRegistry(
                2, root, DOMAIN_ID);
        registry.register(original);
        final KappaDocumentServerBackedIndexEntry conflicting = new KappaDocumentServerBackedIndexEntry(
                original.documentInput(), original.sourceKey(), new StoredFileEntryId("fle-k11g-other"),
                original.materializationToken());

        assertThrows(KappaMaterializationMappingUnavailableException.class, () -> registry.register(conflicting));
        assertEquals(FILE, registry.resolveMaterialization(original.documentInput().documentKey()).fileEntryId());
        final KappaDocumentServerBackedSourceRegistry reopened = new KappaDocumentServerBackedSourceRegistry(
                2, root, DOMAIN_ID);
        assertEquals(FILE, reopened.resolveMaterialization(original.documentInput().documentKey()).fileEntryId());
    }

    @Test
    void uncertainMappingPublicationPoisonsWritesUntilReopen() throws Exception {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, "first publication source");
        storeRegulated(root, OTHER_SOURCE_KEY, "second publication source");
        final KappaDocumentServerBackedIndexEntry first = prepare(root, SOURCE_KEY, "first").entry();
        final KappaDocumentServerBackedIndexEntry second = prepare(root, OTHER_SOURCE_KEY, "second").entry();
        final KappaDocumentServerBackedSourceRegistry registry = new KappaDocumentServerBackedSourceRegistry(
                2, root, DOMAIN_ID);
        final Path mappingFile = registry.mappingFile(first.materializationToken());
        Files.createDirectories(mappingFile.getParent());
        final Path abandonedStaging = mappingFile.resolveSibling(first.materializationToken() + ".staging");
        Files.createSymbolicLink(abandonedStaging, temporaryDirectory);

        assertThrows(KappaMaterializationMappingUnavailableException.class, () -> registry.register(first));
        Files.delete(abandonedStaging);
        assertThrows(KappaMaterializationMappingUnavailableException.class, () -> registry.register(second));
        final KappaDocumentServerBackedSourceRegistry reopened = new KappaDocumentServerBackedSourceRegistry(
                2, root, DOMAIN_ID);
        reopened.register(first);
        assertEquals(FILE, reopened.resolveMaterialization(first.documentInput().documentKey()).fileEntryId());
    }

    private KappaStorageRoot root() {
        return new KappaStorageRoot(temporaryDirectory.resolve("kappa-root"));
    }

    private static KappaDocumentServerBackedIndexingResult prepare(
            final KappaStorageRoot root,
            final DocumentSourceKey sourceKey,
            final String indexedTerm) {
        return prepare(root, sourceKey, indexedTerm, DocumentSourceKeyHashStrategy.sha256());
    }

    private static KappaDocumentServerBackedIndexingResult prepare(
            final KappaStorageRoot root,
            final DocumentSourceKey sourceKey,
            final String indexedTerm,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        final String token = KappaDocumentServerBackedIndexingAdapter.materializationToken(DOMAIN_ID, sourceKey, FILE);
        final KappaDocumentServerBackedIndexingResult result =
                KappaDocumentServerBackedIndexingAdapter.prepareCurrentSourceForIndexing(
                        root,
                        DOMAIN_ID,
                        sourceKey,
                        FILE,
                        KEY_POLICY_ID,
                        documentKeyHash(token),
                        FIELD_NAME,
                        authority(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE),
                        regulatedPolicy(),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                        hashStrategy);
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status(), indexedTerm);
        return result;
    }

    private void storeRegulated(
            final KappaStorageRoot root,
            final DocumentSourceKey sourceKey,
            final String payload) {
        storeRegulated(root, sourceKey, payload, DocumentSourceKeyHashStrategy.sha256());
    }

    private void storeRegulated(
            final KappaStorageRoot root,
            final DocumentSourceKey sourceKey,
            final String payload,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        final KappaSourceKeyDocumentOperationResult result = KappaSourceKeyDocumentServerOperations.storeBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                VERSION_ONE,
                List.of(file(payload)),
                labelContext(ClassificationLevel.SECRET),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                trustedStorePolicy(),
                true,
                true,
                List.of("trusted-ingest"),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                hashStrategy);
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
    }

    private static KappaStoreFileInput file(final String payload) {
        return new KappaStoreFileInput(FILE, FILE_VERSION_ONE, bytes(payload));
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
                new ResidentBarrelConfig(16, 128, 64));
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

    private static byte[] forcedHashBytes() {
        final byte[] bytes = new byte[DocumentSourceKeyHash.BYTE_LENGTH];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) 0x5a;
        }
        return bytes;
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

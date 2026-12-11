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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for the K11e source-key document-server operation adapter.
 */
final class KappaSourceKeyDocumentServerOperationsTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-source-routes");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT = KappaSha256Fingerprint.digestUtf8("k11e-policy");
    private static final DocumentSourceKey SOURCE_KEY = DocumentSourceKey.callerKey("https://example.invalid/source/a");
    private static final DocumentSourceKey OTHER_SOURCE_KEY =
            DocumentSourceKey.callerKey("https://example.invalid/source/b");
    private static final StoredItemVersionId VERSION_ONE = new StoredItemVersionId("ivn-source-v1");
    private static final StoredItemVersionId VERSION_TWO = new StoredItemVersionId("ivn-source-v2");
    private static final StoredFileEntryId FILE = new StoredFileEntryId("fle-source-main");
    private static final StoredFileEntryId SECOND_FILE = new StoredFileEntryId("fle-source-second");
    private static final StoredFileVersionId FILE_VERSION_ONE = new StoredFileVersionId("fvn-source-v1");
    private static final StoredFileVersionId FILE_VERSION_TWO = new StoredFileVersionId("fvn-source-v2");
    private static final StoredFileVersionId SECOND_FILE_VERSION = new StoredFileVersionId("fvn-source-second-v1");
    private static final DocumentSourceKeyHashStrategy FORCED_HASH = (domainId, sourceKey) ->
            new DocumentSourceKeyHash(forcedHashBytes());

    @TempDir
    private Path temporaryDirectory;

    @Test
    void storeBySourceKeySucceedsWithAuthorizationLabelsAndStrictAudit() {
        final KappaStorageRoot root = root();
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaSourceKeyDocumentOperationResult result = store(
                root,
                SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "payload-secret"),
                labelContext(ClassificationLevel.SECRET),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                regulatedPolicy(),
                KappaDocumentAuditSink.durable(audit),
                DocumentSourceKeyHashStrategy.sha256());

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
        assertEquals(List.of(KappaDocumentAuditOutcome.AUTHORIZED, KappaDocumentAuditOutcome.SUCCEEDED),
                outcomes(audit));
        assertTrue(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).currentPointerFile()));
        assertFalse(audit.toString().contains("payload-secret"));
        assertFalse(audit.toString().contains("example.invalid"));
    }

    @Test
    void missingStorePermissionDeniesBeforeMutation() {
        final KappaStorageRoot root = root();
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaSourceKeyDocumentOperationResult result = store(
                root,
                SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "payload-secret"),
                labelContext(ClassificationLevel.SECRET),
                authority(),
                regulatedPolicy(),
                KappaDocumentAuditSink.durable(audit),
                DocumentSourceKeyHashStrategy.sha256());

        assertEquals(KappaDocumentOperationStatus.DENIED, result.status());
        assertEquals(KappaDocumentServerAuthorizationReason.INSUFFICIENT_OPERATION_PERMISSION,
                result.authorizationReason());
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).currentPointerFile()));
        assertEquals(List.of(KappaDocumentAuditOutcome.DENIED), outcomes(audit));
    }

    @Test
    void labelAuthorizationFailureDeniesBeforeMutation() {
        final KappaStorageRoot root = root();
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaSourceKeyDocumentOperationResult result = store(
                root,
                SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "payload-secret"),
                labelContext(ClassificationLevel.TOP_SECRET),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                regulatedPolicy(),
                KappaDocumentAuditSink.durable(audit),
                DocumentSourceKeyHashStrategy.sha256());

        assertEquals(KappaDocumentOperationStatus.DENIED, result.status());
        assertEquals(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_WRITE_DENIED,
                result.authorizationReason());
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).currentPointerFile()));
    }

    @Test
    void multiFileStoreAuthorizesEveryFileVersionLabelBeforeMutation() {
        final KappaStorageRoot root = root();
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaSourceKeyDocumentOperationResult result =
                KappaSourceKeyDocumentServerOperations.storeBySourceKey(
                        root,
                        DOMAIN_ID,
                        POLICY_FINGERPRINT,
                        SOURCE_KEY,
                        VERSION_ONE,
                        List.of(
                                file(FILE, FILE_VERSION_ONE, "allowed-file"),
                                file(SECOND_FILE, SECOND_FILE_VERSION, "blocked-file")),
                        KappaStoreSecurityLabelContext.regulated(
                                label(ClassificationLevel.SECRET, "item"),
                                label(ClassificationLevel.SECRET, "version"),
                                List.of(
                                        label(ClassificationLevel.SECRET, "file-one"),
                                        label(ClassificationLevel.TOP_SECRET, "file-two"))),
                        authority(KappaDocumentPermission.DOCUMENT_STORE),
                        regulatedPolicy(),
                        true,
                        true,
                        List.of("trusted-ingest"),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.durable(audit),
                        DocumentSourceKeyHashStrategy.sha256());

        assertEquals(KappaDocumentOperationStatus.DENIED, result.status());
        assertEquals(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_WRITE_DENIED,
                result.authorizationReason());
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).currentPointerFile()));
        assertFalse(audit.toString().contains("allowed-file"));
        assertFalse(audit.toString().contains("blocked-file"));
    }

    @Test
    void strictAuditUnavailableDeniesBeforeMutation() {
        final KappaStorageRoot root = root();

        final KappaSourceKeyDocumentOperationResult result = store(
                root,
                SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "payload-secret"),
                labelContext(ClassificationLevel.SECRET),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                regulatedPolicy(),
                KappaDocumentAuditSink.noOpForTests(),
                DocumentSourceKeyHashStrategy.sha256());

        assertEquals(KappaDocumentOperationStatus.AUDIT_UNAVAILABLE, result.status());
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).currentPointerFile()));
    }

    @Test
    void forcedSourceKeyHashCollisionStoresAndReadsDistinctObjects() {
        final KappaStorageRoot root = root();
        store(
                root,
                SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "alpha"),
                KappaStoreSecurityLabelContext.ordinary(),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                KappaDocumentServerAuthorizationPolicy.ordinary(),
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                FORCED_HASH);
        store(
                root,
                OTHER_SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "bravo"),
                KappaStoreSecurityLabelContext.ordinary(),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                KappaDocumentServerAuthorizationPolicy.ordinary(),
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                FORCED_HASH);

        final KappaSourceKeyDocumentOperationResult first = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                KappaDocumentServerAuthorizationPolicy.ordinary(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                FORCED_HASH);
        final KappaSourceKeyDocumentOperationResult second = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                OTHER_SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                KappaDocumentServerAuthorizationPolicy.ordinary(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                FORCED_HASH);

        assertArrayEquals(bytes("alpha"), first.payload().payload());
        assertArrayEquals(bytes("bravo"), second.payload().payload());
    }

    @Test
    void currentReadAuthorizesAndAuditsBeforePayloadDisclosure() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.SECRET, "current-secret");
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaSourceKeyDocumentOperationResult allowed = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));
        final KappaSourceKeyDocumentOperationResult denied = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, allowed.status());
        assertArrayEquals(bytes("current-secret"), allowed.payload().payload());
        assertEquals(KappaDocumentOperationStatus.DENIED, denied.status());
        assertNull(denied.payload());
        assertFalse(audit.toString().contains("current-secret"));
        assertFalse(denied.toString().contains("current-secret"));
    }

    @Test
    void missingReadPermissionDeniesBeforeSourceKeyExistenceLookup() {
        final KappaStorageRoot root = root();

        final KappaSourceKeyDocumentOperationResult result = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(KappaDocumentOperationStatus.DENIED, result.status());
        assertEquals(KappaDocumentServerAuthorizationReason.INSUFFICIENT_OPERATION_PERMISSION,
                result.authorizationReason());
        assertNull(result.payload());
    }

    @Test
    void currentReadDeniesNoReadUpBeforePayloadDisclosure() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.TOP_SECRET, "hidden");

        final KappaSourceKeyDocumentOperationResult result = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(KappaDocumentOperationStatus.DENIED, result.status());
        assertEquals(KappaDocumentServerAuthorizationReason.INSUFFICIENT_OPERATION_PERMISSION,
                result.authorizationReason());
        assertNull(result.payload());
    }

    @Test
    void currentReadNormalizesMissingSourceAndLabelDeniedSource() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.TOP_SECRET, "hidden");

        final KappaSourceKeyDocumentOperationResult missing = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                OTHER_SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaSourceKeyDocumentOperationResult denied = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertSameExternallyVisibleShape(missing, denied);
        assertNoDisclosure(missing, "hidden");
        assertNoDisclosure(denied, "hidden");
    }

    @Test
    void currentReadNormalizesMissingFileAndLabelDeniedFile() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.TOP_SECRET, "hidden-file");

        final KappaSourceKeyDocumentOperationResult missing = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                SECOND_FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaSourceKeyDocumentOperationResult denied = KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertSameExternallyVisibleShape(missing, denied);
        assertNoDisclosure(missing, FILE.value());
        assertNoDisclosure(denied, FILE_VERSION_ONE.value());
    }

    @Test
    void versionListFiltersHiddenHistoricalVersions() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.SECRET, "old");
        storeRegulated(root, SOURCE_KEY, VERSION_TWO, FILE_VERSION_TWO, ClassificationLevel.TOP_SECRET, "new");

        final KappaSourceKeyDocumentOperationResult result = KappaSourceKeyDocumentServerOperations.listVersionsBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                authority(KappaDocumentPermission.DOCUMENT_LIST_VERSIONS),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
        assertEquals(List.of(VERSION_ONE), result.itemVersionIds());
    }

    @Test
    void versionListNormalizesMissingSourceAndAllHiddenVersions() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.TOP_SECRET, "hidden-list");

        final KappaSourceKeyDocumentOperationResult missing = KappaSourceKeyDocumentServerOperations.listVersionsBySourceKey(
                root,
                DOMAIN_ID,
                OTHER_SOURCE_KEY,
                authority(KappaDocumentPermission.DOCUMENT_LIST_VERSIONS),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaSourceKeyDocumentOperationResult denied = KappaSourceKeyDocumentServerOperations.listVersionsBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                authority(KappaDocumentPermission.DOCUMENT_LIST_VERSIONS),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertSameExternallyVisibleShape(missing, denied);
        assertTrue(missing.itemVersionIds().isEmpty());
        assertTrue(denied.itemVersionIds().isEmpty());
    }

    @Test
    void selectedHistoricalReadRequiresHistoricalFileLabel() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.TOP_SECRET, "old-hidden");
        storeRegulated(root, SOURCE_KEY, VERSION_TWO, FILE_VERSION_TWO, ClassificationLevel.SECRET, "new-visible");

        final KappaSourceKeyDocumentOperationResult denied = KappaSourceKeyDocumentServerOperations.readHistoricalBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                VERSION_ONE,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaSourceKeyDocumentOperationResult allowed = KappaSourceKeyDocumentServerOperations.readHistoricalBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                VERSION_TWO,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(KappaDocumentOperationStatus.DENIED, denied.status());
        assertNull(denied.payload());
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, allowed.status());
        assertArrayEquals(bytes("new-visible"), allowed.payload().payload());
    }

    @Test
    void historicalReadNormalizesMissingVersionAndLabelDeniedVersion() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.TOP_SECRET, "old-hidden");

        final KappaSourceKeyDocumentOperationResult missing = KappaSourceKeyDocumentServerOperations.readHistoricalBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                VERSION_TWO,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaSourceKeyDocumentOperationResult denied = KappaSourceKeyDocumentServerOperations.readHistoricalBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                VERSION_ONE,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertSameExternallyVisibleShape(missing, denied);
        assertNoDisclosure(missing, VERSION_ONE.value());
        assertNoDisclosure(denied, "old-hidden");
    }

    @Test
    void historicalReadNormalizesMissingFileAndLabelDeniedFile() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.TOP_SECRET, "file-hidden");

        final KappaSourceKeyDocumentOperationResult missing = KappaSourceKeyDocumentServerOperations.readHistoricalBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                VERSION_ONE,
                SECOND_FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaSourceKeyDocumentOperationResult denied = KappaSourceKeyDocumentServerOperations.readHistoricalBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                VERSION_ONE,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertSameExternallyVisibleShape(missing, denied);
        assertNoDisclosure(missing, SECOND_FILE.value());
        assertNoDisclosure(denied, FILE_VERSION_ONE.value());
    }

    @Test
    void safeMetadataIsAuthorizedBoundedAndDoesNotReadPayload() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.SECRET, "metadata-secret");

        final KappaSourceKeyDocumentOperationResult result =
                KappaSourceKeyDocumentServerOperations.readSafeMetadataBySourceKey(
                        root,
                        DOMAIN_ID,
                        SOURCE_KEY,
                        authority(KappaDocumentPermission.DOCUMENT_READ_METADATA),
                        regulatedPolicy(),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
        assertFalse(result.metadata().rawPayloadRead());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, result.metadata().resultCardMetadata().title().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, result.metadata().resultCardMetadata().url().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, result.metadata().resultCardMetadata().storedAt().status());
        assertEquals("UNAVAILABLE", result.metadata().resultCardMetadata().snippetStatus());
        assertFalse(result.toString().contains("metadata-secret"));
        assertFalse(result.metadata().sourceKeyFingerprint().contains("example.invalid"));
    }

    @Test
    void safeMetadataDoesNotDiscloseHigherVersionOrFileExistence() {
        final KappaStorageRoot root = root();
        final KappaSourceKeyDocumentOperationResult storeResult = store(
                root,
                SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "metadata-hidden"),
                labelContext(
                        ClassificationLevel.SECRET,
                        ClassificationLevel.TOP_SECRET,
                        ClassificationLevel.TOP_SECRET),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                trustedStorePolicy(),
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                DocumentSourceKeyHashStrategy.sha256());
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, storeResult.status());

        final KappaSourceKeyDocumentOperationResult result =
                KappaSourceKeyDocumentServerOperations.readSafeMetadataBySourceKey(
                        root,
                        DOMAIN_ID,
                        SOURCE_KEY,
                        authority(KappaDocumentPermission.DOCUMENT_READ_METADATA),
                        regulatedPolicy(),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
        assertFalse(result.metadata().rawPayloadRead());
        assertFalse(result.toString().contains(VERSION_ONE.value()));
        assertFalse(result.toString().contains(FILE.value()));
        assertFalse(result.toString().contains(FILE_VERSION_ONE.value()));
        assertFalse(result.toString().contains("metadata-hidden"));
    }

    @Test
    void safeMetadataDoesNotDiscloseHigherFileExistenceWhenVersionIsVisible() {
        final KappaStorageRoot root = root();
        final KappaSourceKeyDocumentOperationResult storeResult = store(
                root,
                SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "file-hidden"),
                labelContext(
                        ClassificationLevel.SECRET,
                        ClassificationLevel.SECRET,
                        ClassificationLevel.TOP_SECRET),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                trustedStorePolicy(),
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                DocumentSourceKeyHashStrategy.sha256());
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, storeResult.status());

        final KappaSourceKeyDocumentOperationResult result =
                KappaSourceKeyDocumentServerOperations.readSafeMetadataBySourceKey(
                        root,
                        DOMAIN_ID,
                        SOURCE_KEY,
                        authority(KappaDocumentPermission.DOCUMENT_READ_METADATA),
                        regulatedPolicy(),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
        assertFalse(result.metadata().rawPayloadRead());
        assertFalse(result.toString().contains(FILE.value()));
        assertFalse(result.toString().contains(FILE_VERSION_ONE.value()));
        assertFalse(result.toString().contains("file-hidden"));
    }

    @Test
    void safeMetadataNormalizesMissingSourceAndLabelDeniedItem() {
        final KappaStorageRoot root = root();
        final KappaSourceKeyDocumentOperationResult storeResult = store(
                root,
                SOURCE_KEY,
                VERSION_ONE,
                file(FILE, FILE_VERSION_ONE, "metadata-hidden-item"),
                labelContext(
                        ClassificationLevel.TOP_SECRET,
                        ClassificationLevel.TOP_SECRET,
                        ClassificationLevel.TOP_SECRET),
                authorityWithClearance(ClassificationLevel.TOP_SECRET, KappaDocumentPermission.DOCUMENT_STORE),
                trustedStorePolicy(ClassificationLevel.TOP_SECRET),
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                DocumentSourceKeyHashStrategy.sha256());
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, storeResult.status());

        final KappaSourceKeyDocumentOperationResult missing =
                KappaSourceKeyDocumentServerOperations.readSafeMetadataBySourceKey(
                        root,
                        DOMAIN_ID,
                        OTHER_SOURCE_KEY,
                        authority(KappaDocumentPermission.DOCUMENT_READ_METADATA),
                        regulatedPolicy(),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaSourceKeyDocumentOperationResult denied =
                KappaSourceKeyDocumentServerOperations.readSafeMetadataBySourceKey(
                        root,
                        DOMAIN_ID,
                        SOURCE_KEY,
                        authority(KappaDocumentPermission.DOCUMENT_READ_METADATA),
                        regulatedPolicy(),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertSameExternallyVisibleShape(missing, denied);
        assertNull(missing.metadata());
        assertNull(denied.metadata());
        assertNoDisclosure(denied, "metadata-hidden-item");
    }

    @Test
    void strictAuditUnavailableDeniesMetadataBeforeDisclosure() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.SECRET, "metadata-secret");

        final KappaSourceKeyDocumentOperationResult result =
                KappaSourceKeyDocumentServerOperations.readSafeMetadataBySourceKey(
                        root,
                        DOMAIN_ID,
                        SOURCE_KEY,
                        authority(KappaDocumentPermission.DOCUMENT_READ_METADATA),
                        regulatedPolicy(),
                        KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                        KappaDocumentAuditSink.noOpForTests());

        assertEquals(KappaDocumentOperationStatus.AUDIT_UNAVAILABLE, result.status());
        assertNull(result.metadata());
        assertFalse(result.toString().contains("metadata-secret"));
    }

    @Test
    void snippetIsAuthorizedAndReturnsUnavailableWithoutRawPayloadScan() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.SECRET, "snippet-secret");

        final KappaSourceKeyDocumentOperationResult result = KappaSourceKeyDocumentServerOperations.snippetBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_SNIPPET),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
        assertEquals(SnippetStatus.NO_PROJECTION, result.snippetResult().status());
        assertFalse(result.snippetResult().requiresRawPayloadRead());
        assertFalse(result.toString().contains("snippet-secret"));
    }

    @Test
    void snippetNormalizesMissingSourceAndLabelDeniedSourceBeforeProjectionAvailability() {
        final KappaStorageRoot root = root();
        storeRegulated(root, SOURCE_KEY, VERSION_ONE, FILE_VERSION_ONE, ClassificationLevel.TOP_SECRET, "snippet-hidden");

        final KappaSourceKeyDocumentOperationResult missing = KappaSourceKeyDocumentServerOperations.snippetBySourceKey(
                root,
                DOMAIN_ID,
                OTHER_SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_SNIPPET),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));
        final KappaSourceKeyDocumentOperationResult denied = KappaSourceKeyDocumentServerOperations.snippetBySourceKey(
                root,
                DOMAIN_ID,
                SOURCE_KEY,
                FILE,
                authority(KappaDocumentPermission.DOCUMENT_READ_SNIPPET),
                regulatedPolicy(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(new CapturingAuditSink()));

        assertSameExternallyVisibleShape(missing, denied);
        assertNull(missing.snippetResult());
        assertNull(denied.snippetResult());
        assertNoDisclosure(denied, "snippet-hidden");
    }

    @Test
    void sourceKeyAdapterKeepsRouteScopeInternal() {
        final List<KappaDocumentServerOperation> operations = List.of(KappaDocumentServerOperation.values());

        assertTrue(operations.contains(KappaDocumentServerOperation.SOURCE_KEY_STORE));
        assertTrue(operations.contains(KappaDocumentServerOperation.SOURCE_KEY_READ_CURRENT));
        assertTrue(operations.contains(KappaDocumentServerOperation.SOURCE_KEY_LIST_VERSIONS));
        assertTrue(operations.contains(KappaDocumentServerOperation.SOURCE_KEY_READ_HISTORICAL));
        assertTrue(operations.contains(KappaDocumentServerOperation.SOURCE_KEY_READ_METADATA));
        assertTrue(operations.contains(KappaDocumentServerOperation.SOURCE_KEY_SNIPPET));
        assertTrue(operations.contains(KappaDocumentServerOperation.SOURCE_KEY_INDEX_FROM_SOURCE));
        assertTrue(operations.contains(KappaDocumentServerOperation.SOURCE_KEY_RESULT_MATERIALIZATION));
    }

    private KappaStorageRoot root() {
        return new KappaStorageRoot(temporaryDirectory.resolve("kappa-root"));
    }

    private void storeRegulated(
            final KappaStorageRoot root,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId versionId,
            final StoredFileVersionId fileVersionId,
            final ClassificationLevel classificationLevel,
            final String payload) {
        final KappaSourceKeyDocumentOperationResult result = store(
                root,
                sourceKey,
                versionId,
                file(FILE, fileVersionId, payload),
                labelContext(ClassificationLevel.SECRET, classificationLevel, classificationLevel),
                authority(KappaDocumentPermission.DOCUMENT_STORE),
                trustedStorePolicy(),
                KappaDocumentAuditSink.durable(new CapturingAuditSink()),
                DocumentSourceKeyHashStrategy.sha256());
        assertTrue(result.status() == KappaDocumentOperationStatus.SUCCEEDED
                || result.status() == KappaDocumentOperationStatus.COMMITTED_WITH_AUDIT_WARNING);
    }

    private static KappaSourceKeyDocumentOperationResult store(
            final KappaStorageRoot root,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId versionId,
            final KappaStoreFileInput file,
            final KappaStoreSecurityLabelContext labelContext,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        return KappaSourceKeyDocumentServerOperations.storeBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                versionId,
                List.of(file),
                labelContext,
                authorityEvidence,
                authorizationPolicy,
                true,
                true,
                List.of("trusted-ingest"),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                auditSink,
                hashStrategy);
    }

    private static KappaStoreFileInput file(
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId,
            final String payload) {
        return new KappaStoreFileInput(fileEntryId, fileVersionId, bytes(payload));
    }

    private static KappaStoreSecurityLabelContext labelContext(final ClassificationLevel classificationLevel) {
        return labelContext(classificationLevel, classificationLevel, classificationLevel);
    }

    private static KappaStoreSecurityLabelContext labelContext(
            final ClassificationLevel itemClassification,
            final ClassificationLevel versionClassification,
            final ClassificationLevel fileClassification) {
        return KappaStoreSecurityLabelContext.regulated(
                label(itemClassification, "item"),
                label(versionClassification, "version"),
                List.of(label(fileClassification, "file")));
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
        return trustedStorePolicy(ClassificationLevel.SECRET);
    }

    private static KappaDocumentServerAuthorizationPolicy trustedStorePolicy(
            final ClassificationLevel sourceClassification) {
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
                Integer.valueOf(sourceClassification.code()),
                false,
                false);
    }

    private static KappaDocumentServerAuthorityEvidence authority(final KappaDocumentPermission... permissions) {
        return authorityWithClearance(ClassificationLevel.SECRET, permissions);
    }

    private static KappaDocumentServerAuthorityEvidence authorityWithClearance(
            final ClassificationLevel clearance,
            final KappaDocumentPermission... permissions) {
        return KappaDocumentServerAuthorityEvidence.accepted(new KappaDocumentServerSecurityContext(
                "subject",
                "security-domain",
                Set.of(permissions),
                List.of("document-user"),
                List.of("finance-users"),
                clearance.name(),
                clearance.code(),
                List.of("finance"),
                "STANDARD",
                IntegrityLevel.STANDARD.code(),
                "mfa",
                "aal2",
                POLICY_FINGERPRINT.toString(),
                "request",
                "correlation"));
    }

    private static byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static List<KappaDocumentAuditOutcome> outcomes(final CapturingAuditSink audit) {
        final ArrayList<KappaDocumentAuditOutcome> outcomes = new ArrayList<>(audit.events.size());
        for (final KappaDocumentAuditEvent event : audit.events) {
            outcomes.add(event.outcome());
        }
        return List.copyOf(outcomes);
    }

    private static void assertSameExternallyVisibleShape(
            final KappaSourceKeyDocumentOperationResult expected,
            final KappaSourceKeyDocumentOperationResult actual) {
        assertEquals(expected.status(), actual.status());
        assertEquals(expected.reason(), actual.reason());
        assertEquals(expected.authorizationReason(), actual.authorizationReason());
        assertEquals(expected.snapshot() != null, actual.snapshot() != null);
        assertEquals(expected.payload() != null, actual.payload() != null);
        assertEquals(expected.itemVersionIds().size(), actual.itemVersionIds().size());
        assertEquals(expected.metadata() != null, actual.metadata() != null);
        assertEquals(expected.snippetResult() != null, actual.snippetResult() != null);
        assertEquals(expected.auditWarnings().size(), actual.auditWarnings().size());
        assertEquals(expected.toString(), actual.toString());
    }

    private static void assertNoDisclosure(
            final KappaSourceKeyDocumentOperationResult result,
            final String hiddenText) {
        assertFalse(result.toString().contains(hiddenText));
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

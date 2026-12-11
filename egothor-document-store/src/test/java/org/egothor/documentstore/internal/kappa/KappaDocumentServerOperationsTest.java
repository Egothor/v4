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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for the internal K3 authorized document-server operation layer.
 */
final class KappaDocumentServerOperationsTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-legal");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT =
            KappaSha256Fingerprint.digestUtf8("k3-policy");
    private static final StoredItemId ITEM = new StoredItemId("itm-case");
    private static final StoredItemVersionId VERSION_ONE = new StoredItemVersionId("ivn-case-v1");
    private static final StoredItemVersionId VERSION_TWO = new StoredItemVersionId("ivn-case-v2");
    private static final StoredFileEntryId FILE = new StoredFileEntryId("fle-evidence");
    private static final StoredFileVersionId FILE_VERSION_ONE = new StoredFileVersionId("fvn-evidence-v1");
    private static final StoredFileVersionId FILE_VERSION_TWO = new StoredFileVersionId("fvn-evidence-v2");

    @TempDir
    private Path temporaryDirectory;

    @Test
    void authorizedStoreSucceedsWhenStrictAuditIsAvailable() {
        final KappaStorageRoot root = root();
        final CapturingAuditSink audit = new CapturingAuditSink();
        final KappaStoreItemRequest request = request(VERSION_ONE, FILE_VERSION_ONE, "secret-payload");

        final KappaDocumentOperationResult result = KappaDocumentServerOperations.storeOrReplaceItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request,
                context(KappaDocumentPermission.DOCUMENT_STORE),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, result.status());
        assertEquals(KappaDocumentOperationReason.NONE, result.reason());
        assertEquals(2, audit.events.size());
        assertEquals(KappaDocumentAuditOutcome.AUTHORIZED, audit.events.get(0).outcome());
        assertEquals(KappaDocumentAuditOutcome.SUCCEEDED, audit.events.get(1).outcome());
        assertFalse(audit.toString().contains("secret-payload"));
        assertFalse(audit.toString().contains(".kpsg"));
        assertFalse(result.toString().contains("secret-payload"));
    }

    @Test
    void terminalStoreSuccessAuditFailureSurfacesCommittedWarningAfterPublication() {
        final KappaStorageRoot root = root();
        final FailingAfterFirstAuditSink audit = new FailingAfterFirstAuditSink();

        final KappaDocumentOperationResult result = KappaDocumentServerOperations.storeOrReplaceItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "terminal-secret"),
                context(KappaDocumentPermission.DOCUMENT_STORE),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));
        final CapturingAuditSink readAudit = new CapturingAuditSink();
        final KappaDocumentOperationResult read = KappaDocumentServerOperations.readCurrentFilePayload(
                root,
                DOMAIN_ID,
                ITEM,
                FILE,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(readAudit));

        assertEquals(KappaDocumentOperationStatus.COMMITTED_WITH_AUDIT_WARNING, result.status());
        assertEquals(KappaDocumentOperationReason.TERMINAL_AUDIT_UNAVAILABLE, result.reason());
        assertEquals(List.of("TERMINAL_SUCCESS_AUDIT_UNAVAILABLE"), result.auditWarnings());
        assertEquals(1, audit.events.size());
        assertEquals(KappaDocumentAuditOutcome.AUTHORIZED, audit.events.get(0).outcome());
        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, read.status());
        assertArrayEquals(bytes("terminal-secret"), read.payload().payload());
        assertFalse(result.toString().contains("terminal-secret"));
        assertFalse(result.toString().contains(".kpsg"));
        assertFalse(result.auditWarnings().toString().contains("terminal-secret"));
        assertFalse(result.auditWarnings().toString().contains(".kpsg"));
        assertFalse(result.auditWarnings().toString().contains("barrelId"));
        assertFalse(result.auditWarnings().toString().contains("localDocId"));
    }

    @Test
    void unauthorizedStoreFailsBeforeStorageMutationAndDoesNotDiscloseState() {
        final KappaStorageRoot root = root();
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaDocumentOperationResult result = KappaDocumentServerOperations.storeOrReplaceItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "secret-payload"),
                context(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));

        assertEquals(KappaDocumentOperationStatus.DENIED, result.status());
        assertEquals(KappaDocumentOperationReason.UNAUTHORIZED, result.reason());
        assertNull(result.snapshot());
        assertNull(result.payload());
        assertTrue(result.itemVersionIds().isEmpty());
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).segmentsDirectory()));
        assertEquals(List.of(KappaDocumentAuditOutcome.DENIED), outcomes(audit));
    }

    @Test
    void strictAuditUnavailableBlocksStoreBeforeGenerationPublication() {
        final KappaStorageRoot root = root();

        final KappaDocumentOperationResult result = KappaDocumentServerOperations.storeOrReplaceItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "secret-payload"),
                context(KappaDocumentPermission.DOCUMENT_STORE),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.noOpForTests());

        assertEquals(KappaDocumentOperationStatus.AUDIT_UNAVAILABLE, result.status());
        assertEquals(KappaDocumentOperationReason.AUDIT_UNAVAILABLE, result.reason());
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).currentPointerFile()));
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).segmentsDirectory()));
    }

    @Test
    void authorizedCurrentReadSucceedsAndUnauthorizedReadDoesNotDisclosePayload() throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "current-secret"));
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaDocumentOperationResult allowed = KappaDocumentServerOperations.readCurrentFilePayload(
                root,
                DOMAIN_ID,
                ITEM,
                FILE,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));
        final KappaDocumentOperationResult denied = KappaDocumentServerOperations.readCurrentFilePayload(
                root,
                DOMAIN_ID,
                ITEM,
                FILE,
                context(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, allowed.status());
        assertArrayEquals(bytes("current-secret"), allowed.payload().payload());
        assertEquals(KappaDocumentOperationStatus.DENIED, denied.status());
        assertNull(denied.payload());
        assertFalse(audit.toString().contains("current-secret"));
    }

    @Test
    void strictAuditUnavailableBlocksCurrentReadBeforePayloadDisclosure() throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "current-secret"));

        final KappaDocumentOperationResult result = KappaDocumentServerOperations.readCurrentFilePayload(
                root,
                DOMAIN_ID,
                ITEM,
                FILE,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.noOpForTests());

        assertEquals(KappaDocumentOperationStatus.AUDIT_UNAVAILABLE, result.status());
        assertNull(result.payload());
    }

    @Test
    void authorizedHistoricalReadSucceedsAndUnauthorizedHistoricalReadDoesNotDisclosePayload() throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "old-secret"));
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_TWO, FILE_VERSION_TWO, "new-secret"));
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaDocumentOperationResult allowed = KappaDocumentServerOperations.readHistoricalFilePayload(
                root,
                DOMAIN_ID,
                ITEM,
                VERSION_ONE,
                FILE,
                context(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));
        final KappaDocumentOperationResult denied = KappaDocumentServerOperations.readHistoricalFilePayload(
                root,
                DOMAIN_ID,
                ITEM,
                VERSION_ONE,
                FILE,
                context(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, allowed.status());
        assertArrayEquals(bytes("old-secret"), allowed.payload().payload());
        assertEquals(KappaDocumentOperationStatus.DENIED, denied.status());
        assertNull(denied.payload());
        assertFalse(audit.toString().contains("old-secret"));
        assertFalse(audit.toString().contains("new-secret"));
    }

    @Test
    void strictAuditUnavailableBlocksHistoricalReadBeforePayloadDisclosure() throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "old-secret"));

        final KappaDocumentOperationResult result = KappaDocumentServerOperations.readHistoricalFilePayload(
                root,
                DOMAIN_ID,
                ITEM,
                VERSION_ONE,
                FILE,
                context(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.noOpForTests());

        assertEquals(KappaDocumentOperationStatus.AUDIT_UNAVAILABLE, result.status());
        assertNull(result.payload());
    }

    @Test
    void authorizedVersionListingIsScopedToKnownItemAndUnauthorizedListingDoesNotDiscloseVersions()
            throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "old-secret"));
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_TWO, FILE_VERSION_TWO, "new-secret"));
        final CapturingAuditSink audit = new CapturingAuditSink();

        final KappaDocumentOperationResult allowed = KappaDocumentServerOperations.listItemVersions(
                root,
                DOMAIN_ID,
                ITEM,
                context(KappaDocumentPermission.DOCUMENT_LIST_VERSIONS),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));
        final KappaDocumentOperationResult denied = KappaDocumentServerOperations.listItemVersions(
                root,
                DOMAIN_ID,
                ITEM,
                context(),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.durable(audit));

        assertEquals(KappaDocumentOperationStatus.SUCCEEDED, allowed.status());
        assertEquals(List.of(VERSION_TWO, VERSION_ONE), allowed.itemVersionIds());
        assertEquals(KappaDocumentOperationStatus.DENIED, denied.status());
        assertTrue(denied.itemVersionIds().isEmpty());
    }

    @Test
    void strictAuditUnavailableBlocksVersionListingBeforeDisclosure() throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(VERSION_ONE, FILE_VERSION_ONE, "old-secret"));

        final KappaDocumentOperationResult result = KappaDocumentServerOperations.listItemVersions(
                root,
                DOMAIN_ID,
                ITEM,
                context(KappaDocumentPermission.DOCUMENT_LIST_VERSIONS),
                KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                KappaDocumentAuditSink.noOpForTests());

        assertEquals(KappaDocumentOperationStatus.AUDIT_UNAVAILABLE, result.status());
        assertTrue(result.itemVersionIds().isEmpty());
    }

    @Test
    void operationCatalogDoesNotExposeAllObjectListingOrCapabilityDiscovery() {
        final List<KappaDocumentServerOperation> operations = List.of(KappaDocumentServerOperation.values());

        assertEquals(12, operations.size());
        assertTrue(operations.contains(KappaDocumentServerOperation.STORE_OR_REPLACE_ITEM));
        assertTrue(operations.contains(KappaDocumentServerOperation.READ_CURRENT_FILE));
        assertTrue(operations.contains(KappaDocumentServerOperation.READ_HISTORICAL_FILE));
        assertTrue(operations.contains(KappaDocumentServerOperation.LIST_ITEM_VERSIONS));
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

    private static KappaStoreItemRequest request(
            final StoredItemVersionId itemVersionId,
            final StoredFileVersionId fileVersionId,
            final String payload) {
        return new KappaStoreItemRequest(
                ITEM,
                itemVersionId,
                List.of(new KappaStoreFileInput(FILE, fileVersionId, bytes(payload))));
    }

    private static KappaDocumentServerSecurityContext context(final KappaDocumentPermission... permissions) {
        return new KappaDocumentServerSecurityContext(
                "sub-alice",
                "sec-standard",
                Set.of(permissions),
                List.of("role-document-user"),
                List.of("grp-legal"),
                "PUBLIC",
                0,
                List.of("general"),
                "TRUSTED",
                1,
                "API_KEY",
                "STANDARD",
                POLICY_FINGERPRINT.toString(),
                "req-001",
                "cor-001");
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

    private static final class FailingAfterFirstAuditSink implements KappaDocumentAuditSink {
        private final ArrayList<KappaDocumentAuditEvent> events = new ArrayList<>();

        @Override
        public void record(final KappaDocumentAuditEvent event) throws IOException {
            if (!events.isEmpty()) {
                throw new IOException("terminal audit unavailable");
            }
            events.add(event);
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

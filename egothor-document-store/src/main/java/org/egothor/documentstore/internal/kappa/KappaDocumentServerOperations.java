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

import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * Internal K3 authorized document-server operation layer over the K2 Kappa store.
 */
final class KappaDocumentServerOperations {

    private KappaDocumentServerOperations() {
        throw new AssertionError("No instances of KappaDocumentServerOperations are allowed.");
    }

    static KappaDocumentOperationResult storeOrReplaceItem(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final KappaStoreItemRequest request,
            final KappaDocumentServerSecurityContext securityContext,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        Objects.requireNonNull(request, "request");
        final OperationGate gate = authorizeAndAudit(
                KappaDocumentServerOperation.STORE_OR_REPLACE_ITEM,
                KappaDocumentPermission.DOCUMENT_STORE,
                domainId,
                request.itemId(),
                request.itemVersionId(),
                null,
                securityContext,
                auditPolicy,
                auditSink);
        if (gate.result() != null) {
            return gate.result();
        }
        try {
            final KappaStoreItemResult result = KappaDomainStore.storeCurrentItem(
                    storageRoot,
                    domainId,
                    policyFingerprint,
                    request);
            final boolean terminalAuditRecorded = auditTerminal(
                    KappaDocumentServerOperation.STORE_OR_REPLACE_ITEM,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    request.itemId(),
                    request.itemVersionId(),
                    null,
                    totalPayloadBytes(request.files()),
                    0,
                    securityContext,
                    auditSink);
            if (!terminalAuditRecorded) {
                return KappaDocumentOperationResult.committedWithTerminalAuditWarning(result.snapshot());
            }
            return KappaDocumentOperationResult.succeededWithSnapshot(result.snapshot());
        } catch (final IllegalArgumentException exception) {
            auditTerminalFailure(
                    KappaDocumentServerOperation.STORE_OR_REPLACE_ITEM,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    request.itemId(),
                    request.itemVersionId(),
                    null,
                    securityContext,
                    auditSink);
            return KappaDocumentOperationResult.failed(KappaDocumentOperationReason.VALIDATION_FAILED);
        } catch (final IOException exception) {
            auditTerminalFailure(
                    KappaDocumentServerOperation.STORE_OR_REPLACE_ITEM,
                    KappaDocumentOperationReason.STORAGE_FAILURE,
                    domainId,
                    request.itemId(),
                    request.itemVersionId(),
                    null,
                    securityContext,
                    auditSink);
            return KappaDocumentOperationResult.failed(KappaDocumentOperationReason.STORAGE_FAILURE);
        }
    }

    static KappaDocumentOperationResult readCurrentFilePayload(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerSecurityContext securityContext,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        final OperationGate gate = authorizeAndAudit(
                KappaDocumentServerOperation.READ_CURRENT_FILE,
                KappaDocumentPermission.DOCUMENT_READ_CURRENT,
                domainId,
                itemId,
                null,
                fileEntryId,
                securityContext,
                auditPolicy,
                auditSink);
        if (gate.result() != null) {
            return gate.result();
        }
        try {
            final KappaCurrentFilePayload payload = KappaDomainStore.readCurrentFilePayload(
                    storageRoot,
                    domainId,
                    itemId,
                    fileEntryId);
            if (!auditTerminal(
                    KappaDocumentServerOperation.READ_CURRENT_FILE,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    itemId,
                    payload.itemVersionId(),
                    fileEntryId,
                    payload.payload().length,
                    0,
                    securityContext,
                    auditSink)) {
                return KappaDocumentOperationResult.auditUnavailable();
            }
            return KappaDocumentOperationResult.succeededWithPayload(payload);
        } catch (final IllegalArgumentException exception) {
            auditTerminalFailure(
                    KappaDocumentServerOperation.READ_CURRENT_FILE,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    itemId,
                    null,
                    fileEntryId,
                    securityContext,
                    auditSink);
            return KappaDocumentOperationResult.failed(KappaDocumentOperationReason.VALIDATION_FAILED);
        } catch (final IOException exception) {
            auditTerminalFailure(
                    KappaDocumentServerOperation.READ_CURRENT_FILE,
                    KappaDocumentOperationReason.STORAGE_FAILURE,
                    domainId,
                    itemId,
                    null,
                    fileEntryId,
                    securityContext,
                    auditSink);
            return KappaDocumentOperationResult.failed(KappaDocumentOperationReason.STORAGE_FAILURE);
        }
    }

    static KappaDocumentOperationResult readHistoricalFilePayload(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerSecurityContext securityContext,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        final OperationGate gate = authorizeAndAudit(
                KappaDocumentServerOperation.READ_HISTORICAL_FILE,
                KappaDocumentPermission.DOCUMENT_READ_HISTORICAL,
                domainId,
                itemId,
                itemVersionId,
                fileEntryId,
                securityContext,
                auditPolicy,
                auditSink);
        if (gate.result() != null) {
            return gate.result();
        }
        try {
            final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
            final KappaCurrentFilePayload payload = KappaDomainStore.readHistoricalFilePayload(
                    storageRoot,
                    snapshot,
                    itemId,
                    itemVersionId,
                    fileEntryId);
            if (!auditTerminal(
                    KappaDocumentServerOperation.READ_HISTORICAL_FILE,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    itemId,
                    itemVersionId,
                    fileEntryId,
                    payload.payload().length,
                    0,
                    securityContext,
                    auditSink)) {
                return KappaDocumentOperationResult.auditUnavailable();
            }
            return KappaDocumentOperationResult.succeededWithPayload(payload);
        } catch (final IllegalArgumentException exception) {
            auditTerminalFailure(
                    KappaDocumentServerOperation.READ_HISTORICAL_FILE,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    itemId,
                    itemVersionId,
                    fileEntryId,
                    securityContext,
                    auditSink);
            return KappaDocumentOperationResult.failed(KappaDocumentOperationReason.VALIDATION_FAILED);
        } catch (final IOException exception) {
            auditTerminalFailure(
                    KappaDocumentServerOperation.READ_HISTORICAL_FILE,
                    KappaDocumentOperationReason.STORAGE_FAILURE,
                    domainId,
                    itemId,
                    itemVersionId,
                    fileEntryId,
                    securityContext,
                    auditSink);
            return KappaDocumentOperationResult.failed(KappaDocumentOperationReason.STORAGE_FAILURE);
        }
    }

    static KappaDocumentOperationResult listItemVersions(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final KappaDocumentServerSecurityContext securityContext,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        final OperationGate gate = authorizeAndAudit(
                KappaDocumentServerOperation.LIST_ITEM_VERSIONS,
                KappaDocumentPermission.DOCUMENT_LIST_VERSIONS,
                domainId,
                itemId,
                null,
                null,
                securityContext,
                auditPolicy,
                auditSink);
        if (gate.result() != null) {
            return gate.result();
        }
        try {
            final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
            final List<StoredItemVersionId> versions = KappaDomainStore.listItemVersions(
                    storageRoot,
                    snapshot,
                    itemId);
            if (!auditTerminal(
                    KappaDocumentServerOperation.LIST_ITEM_VERSIONS,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    itemId,
                    null,
                    null,
                    0L,
                    versions.size(),
                    securityContext,
                    auditSink)) {
                return KappaDocumentOperationResult.auditUnavailable();
            }
            return KappaDocumentOperationResult.succeededWithVersions(versions);
        } catch (final IllegalArgumentException exception) {
            auditTerminalFailure(
                    KappaDocumentServerOperation.LIST_ITEM_VERSIONS,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    itemId,
                    null,
                    null,
                    securityContext,
                    auditSink);
            return KappaDocumentOperationResult.failed(KappaDocumentOperationReason.VALIDATION_FAILED);
        } catch (final IOException exception) {
            auditTerminalFailure(
                    KappaDocumentServerOperation.LIST_ITEM_VERSIONS,
                    KappaDocumentOperationReason.STORAGE_FAILURE,
                    domainId,
                    itemId,
                    null,
                    null,
                    securityContext,
                    auditSink);
            return KappaDocumentOperationResult.failed(KappaDocumentOperationReason.STORAGE_FAILURE);
        }
    }

    private static OperationGate authorizeAndAudit(
            final KappaDocumentServerOperation operation,
            final KappaDocumentPermission permission,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerSecurityContext securityContext,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(permission, "permission");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(securityContext, "securityContext");
        requireStrictAudit(auditPolicy);
        Objects.requireNonNull(auditSink, "auditSink");
        if (!securityContext.hasPermission(permission)) {
            if (!auditTerminal(
                    operation,
                    KappaDocumentAuditOutcome.DENIED,
                    KappaDocumentOperationReason.UNAUTHORIZED,
                    domainId,
                    itemId,
                    itemVersionId,
                    fileEntryId,
                    0L,
                    0,
                    securityContext,
                    auditSink)) {
                return new OperationGate(KappaDocumentOperationResult.auditUnavailable());
            }
            return new OperationGate(KappaDocumentOperationResult.denied());
        }
        if (!auditTerminal(
                operation,
                KappaDocumentAuditOutcome.AUTHORIZED,
                KappaDocumentOperationReason.NONE,
                domainId,
                itemId,
                itemVersionId,
                fileEntryId,
                0L,
                0,
                securityContext,
                auditSink)) {
            return new OperationGate(KappaDocumentOperationResult.auditUnavailable());
        }
        return new OperationGate(null);
    }

    private static void auditTerminalFailure(
            final KappaDocumentServerOperation operation,
            final KappaDocumentOperationReason reason,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerSecurityContext securityContext,
            final KappaDocumentAuditSink auditSink) {
        auditTerminal(
                operation,
                KappaDocumentAuditOutcome.FAILED,
                reason,
                domainId,
                itemId,
                itemVersionId,
                fileEntryId,
                0L,
                0,
                securityContext,
                auditSink);
    }

    private static boolean auditTerminal(
            final KappaDocumentServerOperation operation,
            final KappaDocumentAuditOutcome outcome,
            final KappaDocumentOperationReason reason,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final long byteCount,
            final int versionCount,
            final KappaDocumentServerSecurityContext securityContext,
            final KappaDocumentAuditSink auditSink) {
        if (auditSink.mode() != KappaDocumentAuditSinkMode.DURABLE) {
            return false;
        }
        try {
            auditSink.record(new KappaDocumentAuditEvent(
                    operation,
                    outcome,
                    reason,
                    securityContext.subjectId(),
                    securityContext.securityDomainId(),
                    domainId,
                    itemId,
                    itemVersionId,
                    fileEntryId,
                    byteCount,
                    versionCount,
                    securityContext.policyFingerprint(),
                    securityContext.requestId(),
                    securityContext.correlationId()));
            return true;
        } catch (final IOException exception) {
            return false;
        }
    }

    private static void requireStrictAudit(final KappaDocumentAuditPolicy auditPolicy) {
        if (Objects.requireNonNull(auditPolicy, "auditPolicy") != KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED) {
            throw new IllegalArgumentException("Kappa K3 currently supports only strict fail-closed audit.");
        }
    }

    private static long totalPayloadBytes(final List<KappaStoreFileInput> files) {
        long total = 0L;
        for (final KappaStoreFileInput file : files) {
            total = Math.addExact(total, file.payload().length);
        }
        return total;
    }

    private record OperationGate(KappaDocumentOperationResult result) {
    }
}

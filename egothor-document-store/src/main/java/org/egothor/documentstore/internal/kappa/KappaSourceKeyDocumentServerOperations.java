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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * K11e source-key document-server operation adapter.
 *
 * <p>This package-internal adapter is the supported Kappa-side operation surface for future
 * document-server routes. It resolves user-facing source keys through the K11a collision-safe
 * catalog, enforces K11d operation authorization over K11b stored labels, and records strict audit
 * before any mutation or disclosure. The class deliberately does not implement HTTP transport,
 * source-key route parsing, {@code ds:} handling, search, result materialization execution, parser
 * execution, raw-payload snippet scanning, indexing integration, or broad discovery.</p>
 */
final class KappaSourceKeyDocumentServerOperations {

    private KappaSourceKeyDocumentServerOperations() {
        throw new AssertionError("No instances of KappaSourceKeyDocumentServerOperations are allowed.");
    }

    static KappaSourceKeyDocumentOperationResult storeBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final List<KappaStoreFileInput> files,
            final KappaStoreSecurityLabelContext labelContext,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final boolean trustedWriteContext,
            final boolean trustedIngestContext,
            final List<String> ingestTrustProfiles,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return storeBySourceKey(
                storageRoot,
                domainId,
                policyFingerprint,
                sourceKey,
                itemVersionId,
                files,
                labelContext,
                authorityEvidence,
                authorizationPolicy,
                trustedWriteContext,
                trustedIngestContext,
                ingestTrustProfiles,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaSourceKeyDocumentOperationResult storeBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final List<KappaStoreFileInput> files,
            final KappaStoreSecurityLabelContext labelContext,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final boolean trustedWriteContext,
            final boolean trustedIngestContext,
            final List<String> ingestTrustProfiles,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        Objects.requireNonNull(files, "files");
        Objects.requireNonNull(labelContext, "labelContext");
        try {
            final KappaSourceKeyDocumentOperationResult preflight = preflightAuthority(
                    KappaDocumentServerOperation.SOURCE_KEY_STORE,
                    KappaDocumentServerOperationKind.STORE_NEW_OBJECT,
                    domainId,
                    authorityEvidence,
                    auditPolicy,
                    auditSink);
            if (preflight != null) {
                return preflight;
            }
            final DocumentSourceKeyResolution resolution = KappaDomainStore.resolveOrAssignSourceKeyForWritePreview(
                    storageRoot,
                    domainId,
                    sourceKey,
                    hashStrategy);
            final KappaStoreItemRequest request = new KappaStoreItemRequest(
                    resolution.itemId(),
                    itemVersionId,
                    files);
            final KappaDocumentServerOperationKind operationKind = resolution.newlyAssigned()
                    ? KappaDocumentServerOperationKind.STORE_NEW_OBJECT
                    : KappaDocumentServerOperationKind.CREATE_VERSION;
            final List<KappaDocumentServerAuthorizationTarget> targets = targetsFromWriteContext(
                    domainId,
                    request,
                    labelContext);
            final KappaSourceKeyDocumentOperationResult denied = authorizeStoreAndAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_STORE,
                    operationKind,
                    domainId,
                    resolution.itemId(),
                    itemVersionId,
                    firstFileEntryId(files),
                    authorityEvidence,
                    targets,
                    authorizationPolicy,
                    trustedWriteContext,
                    trustedIngestContext,
                    ingestTrustProfiles,
                    auditPolicy,
                    auditSink);
            if (denied != null) {
                return denied;
            }
            final KappaStoreItemResult result = KappaDomainStore.storeCurrentItemBySourceKey(
                    storageRoot,
                    domainId,
                    policyFingerprint,
                    sourceKey,
                    itemVersionId,
                    files,
                    hashStrategy,
                    labelContext);
            if (!audit(
                    KappaDocumentServerOperation.SOURCE_KEY_STORE,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    resolution.itemId(),
                    itemVersionId,
                    firstFileEntryId(files),
                    totalPayloadBytes(files),
                    0,
                    authorityEvidence,
                    auditSink)) {
                return KappaSourceKeyDocumentOperationResult.committedWithTerminalAuditWarning(result.snapshot());
            }
            return KappaSourceKeyDocumentOperationResult.succeededWithSnapshot(result.snapshot());
        } catch (final IllegalArgumentException exception) {
            return failureAfterAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_STORE,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    null,
                    null,
                    null,
                    authorityEvidence,
                    auditSink);
        } catch (final IOException exception) {
            return failureAfterAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_STORE,
                    KappaDocumentOperationReason.STORAGE_FAILURE,
                    domainId,
                    null,
                    null,
                    null,
                    authorityEvidence,
                    auditSink);
        }
    }

    static KappaSourceKeyDocumentOperationResult readCurrentBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return readCurrentBySourceKey(
                storageRoot,
                domainId,
                sourceKey,
                fileEntryId,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaSourceKeyDocumentOperationResult readCurrentBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        final KappaSourceKeyDocumentOperationResult preflight;
        try {
            preflight = preflightAuthority(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_CURRENT,
                    KappaDocumentServerOperationKind.READ_CURRENT,
                    domainId,
                    authorityEvidence,
                    auditPolicy,
                    auditSink);
        } catch (final IllegalArgumentException exception) {
            return failureAfterAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_CURRENT,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    null,
                    null,
                    null,
                    authorityEvidence,
                    auditSink);
        }
        if (preflight != null) {
            return preflight;
        }
        try {
            final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(
                    storageRoot,
                    domainId);
            final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                    storageRoot,
                    snapshot,
                    sourceKey,
                    hashStrategy);
            final KappaCatalogFileVersionEntry file = KappaScalableCatalogStore.currentFileVersionEntry(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    fileEntryId);
            final KappaDocumentServerAuthorizationTarget target = targetForFileVersion(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    file.itemVersionId(),
                    file.fileEntryId(),
                    file.fileVersionId());
            final KappaSourceKeyDocumentOperationResult denied = authorizeReadAndAuditHidden(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_CURRENT,
                    KappaDocumentServerOperationKind.READ_CURRENT,
                    domainId,
                    resolution.itemId(),
                    file.itemVersionId(),
                    file.fileEntryId(),
                    authorityEvidence,
                    target,
                    authorizationPolicy,
                    false,
                    false,
                    List.of(),
                    auditPolicy,
                    auditSink);
            if (denied != null) {
                return denied;
            }
            final KappaCurrentFilePayload payload = KappaScalableCatalogStore.readCurrentFilePayload(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    fileEntryId);
            if (!audit(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_CURRENT,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    resolution.itemId(),
                    payload.itemVersionId(),
                    payload.fileEntryId(),
                    payload.payload().length,
                    0,
                    authorityEvidence,
                    auditSink)) {
                return KappaSourceKeyDocumentOperationResult.auditUnavailable();
            }
            return KappaSourceKeyDocumentOperationResult.succeededWithPayload(payload);
        } catch (final IllegalArgumentException | IOException exception) {
            return hiddenResourceDenied(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_CURRENT,
                    domainId,
                    authorityEvidence,
                    auditSink);
        }
    }

    static KappaSourceKeyDocumentOperationResult listVersionsBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return listVersionsBySourceKey(
                storageRoot,
                domainId,
                sourceKey,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaSourceKeyDocumentOperationResult indexCurrentSourceBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return indexCurrentSourceBySourceKey(
                storageRoot,
                domainId,
                sourceKey,
                fileEntryId,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaSourceKeyDocumentOperationResult indexCurrentSourceBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        final KappaSourceKeyDocumentOperationResult preflight;
        try {
            preflight = preflightAuthority(
                    KappaDocumentServerOperation.SOURCE_KEY_INDEX_FROM_SOURCE,
                    KappaDocumentServerOperationKind.INDEX_FROM_SOURCE,
                    domainId,
                    authorityEvidence,
                    auditPolicy,
                    auditSink);
        } catch (final IllegalArgumentException exception) {
            return failureAfterAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_INDEX_FROM_SOURCE,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    null,
                    null,
                    null,
                    authorityEvidence,
                    auditSink);
        }
        if (preflight != null) {
            return preflight;
        }
        try {
            final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(
                    storageRoot,
                    domainId);
            final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                    storageRoot,
                    snapshot,
                    sourceKey,
                    hashStrategy);
            final KappaCatalogFileVersionEntry file = KappaScalableCatalogStore.currentFileVersionEntry(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    fileEntryId);
            final KappaDocumentServerAuthorizationTarget target = targetForFileVersion(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    file.itemVersionId(),
                    file.fileEntryId(),
                    file.fileVersionId());
            final KappaSourceKeyDocumentOperationResult denied = authorizeReadAndAuditHidden(
                    KappaDocumentServerOperation.SOURCE_KEY_INDEX_FROM_SOURCE,
                    KappaDocumentServerOperationKind.INDEX_FROM_SOURCE,
                    domainId,
                    resolution.itemId(),
                    file.itemVersionId(),
                    file.fileEntryId(),
                    authorityEvidence,
                    target,
                    authorizationPolicy,
                    false,
                    false,
                    List.of(),
                    auditPolicy,
                    auditSink);
            if (denied != null) {
                return denied;
            }
            final KappaCurrentFilePayload payload = KappaScalableCatalogStore.readCurrentFilePayload(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    fileEntryId);
            if (!audit(
                    KappaDocumentServerOperation.SOURCE_KEY_INDEX_FROM_SOURCE,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    resolution.itemId(),
                    payload.itemVersionId(),
                    payload.fileEntryId(),
                    payload.payload().length,
                    0,
                    authorityEvidence,
                    auditSink)) {
                return KappaSourceKeyDocumentOperationResult.auditUnavailable();
            }
            return KappaSourceKeyDocumentOperationResult.succeededWithPayload(payload);
        } catch (final IllegalArgumentException | IOException exception) {
            return hiddenResourceDenied(
                    KappaDocumentServerOperation.SOURCE_KEY_INDEX_FROM_SOURCE,
                    domainId,
                    authorityEvidence,
                    auditSink);
        }
    }

    static KappaSourceKeyDocumentOperationResult listVersionsBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        final KappaSourceKeyDocumentOperationResult preflight;
        try {
            preflight = preflightAuthority(
                    KappaDocumentServerOperation.SOURCE_KEY_LIST_VERSIONS,
                    KappaDocumentServerOperationKind.LIST_VERSIONS,
                    domainId,
                    authorityEvidence,
                    auditPolicy,
                    auditSink);
        } catch (final IllegalArgumentException exception) {
            return failureAfterAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_LIST_VERSIONS,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    null,
                    null,
                    null,
                    authorityEvidence,
                    auditSink);
        }
        if (preflight != null) {
            return preflight;
        }
        try {
            final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(
                    storageRoot,
                    domainId);
            final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                    storageRoot,
                    snapshot,
                    sourceKey,
                    hashStrategy);
            final List<StoredItemVersionId> versions = KappaScalableCatalogStore.itemVersions(
                    storageRoot,
                    snapshot,
                    resolution.itemId());
            final ArrayList<StoredItemVersionId> authorized = new ArrayList<>(versions.size());
            boolean deniedHiddenVersion = false;
            for (final StoredItemVersionId version : versions) {
                final KappaDocumentServerAuthorizationTarget target = targetForItemVersion(
                        storageRoot,
                        snapshot,
                        resolution.itemId(),
                        version);
                final KappaDocumentServerAuthorizationDecision decision = authorize(
                        KappaDocumentServerOperationKind.LIST_VERSIONS,
                        authorityEvidence,
                        target,
                        authorizationPolicy,
                        false,
                        false,
                        List.of());
                if (decision.allowed()) {
                    authorized.add(version);
                } else if (isStructuralAuthorizationFailure(decision.reason())) {
                    return hiddenResourceDenied(
                            KappaDocumentServerOperation.SOURCE_KEY_LIST_VERSIONS,
                            domainId,
                            authorityEvidence,
                            auditSink);
                } else {
                    deniedHiddenVersion = true;
                }
            }
            if (authorized.isEmpty() && deniedHiddenVersion) {
                return hiddenResourceDenied(
                        KappaDocumentServerOperation.SOURCE_KEY_LIST_VERSIONS,
                        domainId,
                        authorityEvidence,
                        auditSink);
            }
            if (!audit(
                    KappaDocumentServerOperation.SOURCE_KEY_LIST_VERSIONS,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    resolution.itemId(),
                    null,
                    null,
                    0L,
                    authorized.size(),
                    authorityEvidence,
                    auditSink)) {
                return KappaSourceKeyDocumentOperationResult.auditUnavailable();
            }
            return KappaSourceKeyDocumentOperationResult.succeededWithVersions(authorized);
        } catch (final IllegalArgumentException | IOException exception) {
            return hiddenResourceDenied(
                    KappaDocumentServerOperation.SOURCE_KEY_LIST_VERSIONS,
                    domainId,
                    authorityEvidence,
                    auditSink);
        }
    }

    static KappaSourceKeyDocumentOperationResult readHistoricalBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        final KappaSourceKeyDocumentOperationResult preflight;
        try {
            preflight = preflightAuthority(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_HISTORICAL,
                    KappaDocumentServerOperationKind.READ_HISTORICAL,
                    domainId,
                    authorityEvidence,
                    auditPolicy,
                    auditSink);
        } catch (final IllegalArgumentException exception) {
            return failureAfterAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_HISTORICAL,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    null,
                    itemVersionId,
                    fileEntryId,
                    authorityEvidence,
                    auditSink);
        }
        if (preflight != null) {
            return preflight;
        }
        try {
            final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(
                    storageRoot,
                    domainId);
            final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                    storageRoot,
                    snapshot,
                    sourceKey,
                    DocumentSourceKeyHashStrategy.sha256());
            final KappaCatalogFileVersionEntry file = KappaScalableCatalogStore.historicalFileVersionEntry(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    itemVersionId,
                    fileEntryId);
            final KappaDocumentServerAuthorizationTarget target = targetForFileVersion(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    file.itemVersionId(),
                    file.fileEntryId(),
                    file.fileVersionId());
            final KappaSourceKeyDocumentOperationResult denied = authorizeReadAndAuditHidden(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_HISTORICAL,
                    KappaDocumentServerOperationKind.READ_HISTORICAL,
                    domainId,
                    resolution.itemId(),
                    itemVersionId,
                    fileEntryId,
                    authorityEvidence,
                    target,
                    authorizationPolicy,
                    false,
                    false,
                    List.of(),
                    auditPolicy,
                    auditSink);
            if (denied != null) {
                return denied;
            }
            final KappaCurrentFilePayload payload = KappaScalableCatalogStore.readHistoricalFilePayload(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    itemVersionId,
                    fileEntryId);
            if (!audit(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_HISTORICAL,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    resolution.itemId(),
                    itemVersionId,
                    fileEntryId,
                    payload.payload().length,
                    0,
                    authorityEvidence,
                    auditSink)) {
                return KappaSourceKeyDocumentOperationResult.auditUnavailable();
            }
            return KappaSourceKeyDocumentOperationResult.succeededWithPayload(payload);
        } catch (final IllegalArgumentException | IOException exception) {
            return hiddenResourceDenied(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_HISTORICAL,
                    domainId,
                    authorityEvidence,
                    auditSink);
        }
    }

    static KappaSourceKeyDocumentOperationResult readSafeMetadataBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return readSafeMetadataBySourceKey(
                storageRoot,
                domainId,
                sourceKey,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaSourceKeyDocumentOperationResult readSafeMetadataBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        final KappaSourceKeyDocumentOperationResult preflight;
        try {
            preflight = preflightAuthority(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_METADATA,
                    KappaDocumentServerOperationKind.READ_SAFE_METADATA,
                    domainId,
                    authorityEvidence,
                    auditPolicy,
                    auditSink);
        } catch (final IllegalArgumentException exception) {
            return failureAfterAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_METADATA,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    null,
                    null,
                    null,
                    authorityEvidence,
                    auditSink);
        }
        if (preflight != null) {
            return preflight;
        }
        try {
            final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(
                    storageRoot,
                    domainId);
            final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                    storageRoot,
                    snapshot,
                    sourceKey,
                    hashStrategy);
            final KappaDocumentServerAuthorizationTarget target = targetForItem(
                    storageRoot,
                    snapshot,
                    resolution.itemId());
            final KappaSourceKeyDocumentOperationResult denied = authorizeReadAndAuditHidden(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_METADATA,
                    KappaDocumentServerOperationKind.READ_SAFE_METADATA,
                    domainId,
                    resolution.itemId(),
                    null,
                    null,
                    authorityEvidence,
                    target,
                    authorizationPolicy,
                    false,
                    false,
                    List.of(),
                    auditPolicy,
                    auditSink);
            if (denied != null) {
                return denied;
            }
            final KappaSourceKeyDocumentMetadata metadata = new KappaSourceKeyDocumentMetadata(
                    resolution.sourceKeyHash().toString(),
                    false);
            if (!audit(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_METADATA,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    resolution.itemId(),
                    null,
                    null,
                    0L,
                    0,
                    authorityEvidence,
                    auditSink)) {
                return KappaSourceKeyDocumentOperationResult.auditUnavailable();
            }
            return KappaSourceKeyDocumentOperationResult.succeededWithMetadata(metadata);
        } catch (final IllegalArgumentException | IOException exception) {
            return hiddenResourceDenied(
                    KappaDocumentServerOperation.SOURCE_KEY_READ_METADATA,
                    domainId,
                    authorityEvidence,
                    auditSink);
        }
    }

    static KappaSourceKeyDocumentOperationResult snippetBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return snippetBySourceKey(
                storageRoot,
                domainId,
                sourceKey,
                fileEntryId,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaSourceKeyDocumentOperationResult snippetBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        final KappaSourceKeyDocumentOperationResult preflight;
        try {
            preflight = preflightAuthority(
                    KappaDocumentServerOperation.SOURCE_KEY_SNIPPET,
                    KappaDocumentServerOperationKind.SNIPPET,
                    domainId,
                    authorityEvidence,
                    auditPolicy,
                    auditSink);
        } catch (final IllegalArgumentException exception) {
            return failureAfterAudit(
                    KappaDocumentServerOperation.SOURCE_KEY_SNIPPET,
                    KappaDocumentOperationReason.VALIDATION_FAILED,
                    domainId,
                    null,
                    null,
                    null,
                    authorityEvidence,
                    auditSink);
        }
        if (preflight != null) {
            return preflight;
        }
        try {
            final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(
                    storageRoot,
                    domainId);
            final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                    storageRoot,
                    snapshot,
                    sourceKey,
                    hashStrategy);
            final KappaCatalogFileVersionEntry file = KappaScalableCatalogStore.currentFileVersionEntry(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    fileEntryId);
            final KappaDocumentServerAuthorizationTarget target = targetForFileVersion(
                    storageRoot,
                    snapshot,
                    resolution.itemId(),
                    file.itemVersionId(),
                    file.fileEntryId(),
                    file.fileVersionId());
            final KappaSourceKeyDocumentOperationResult denied = authorizeReadAndAuditHidden(
                    KappaDocumentServerOperation.SOURCE_KEY_SNIPPET,
                    KappaDocumentServerOperationKind.SNIPPET,
                    domainId,
                    resolution.itemId(),
                    file.itemVersionId(),
                    file.fileEntryId(),
                    authorityEvidence,
                    target,
                    authorizationPolicy,
                    false,
                    false,
                    List.of(),
                    auditPolicy,
                    auditSink);
            if (denied != null) {
                return denied;
            }
            final SnippetResult snippet = new SnippetService().select(new SnippetRequest(
                    List.of(),
                    List.of(),
                    null,
                    SnippetPolicy.defaults(),
                    true));
            if (!audit(
                    KappaDocumentServerOperation.SOURCE_KEY_SNIPPET,
                    KappaDocumentAuditOutcome.SUCCEEDED,
                    KappaDocumentOperationReason.NONE,
                    domainId,
                    resolution.itemId(),
                    file.itemVersionId(),
                    file.fileEntryId(),
                    0L,
                    0,
                    authorityEvidence,
                    auditSink)) {
                return KappaSourceKeyDocumentOperationResult.auditUnavailable();
            }
            return KappaSourceKeyDocumentOperationResult.succeededWithSnippet(snippet);
        } catch (final IllegalArgumentException | IOException exception) {
            return hiddenResourceDenied(
                    KappaDocumentServerOperation.SOURCE_KEY_SNIPPET,
                    domainId,
                    authorityEvidence,
                    auditSink);
        }
    }

    private static List<KappaDocumentServerAuthorizationTarget> targetsFromWriteContext(
            final DocumentStoreDomainId domainId,
            final KappaStoreItemRequest request,
            final KappaStoreSecurityLabelContext labelContext) {
        if (!labelContext.requiresStoredLabels()) {
            return List.of(KappaDocumentServerAuthorizationTarget.empty());
        }
        final List<KappaStoredSecurityLabelEntry> entries = labelContext.entriesFor(domainId, request);
        final KappaStoredSecurityLabelEntry itemLabel = selectItemLabel(entries, request.itemId());
        final KappaStoredSecurityLabelEntry versionLabel = selectItemVersionLabel(
                entries,
                request.itemId(),
                request.itemVersionId());
        if (request.files().isEmpty()) {
            return List.of(KappaDocumentServerAuthorizationTarget.itemVersion(itemLabel, versionLabel));
        }
        final ArrayList<KappaDocumentServerAuthorizationTarget> targets = new ArrayList<>(request.files().size());
        for (final KappaStoreFileInput file : request.files()) {
            targets.add(KappaDocumentServerAuthorizationTarget.itemVersionFile(
                    KappaDocumentServerAuthorizationTarget.Binding.fileVersion(
                            domainId,
                            request.itemId(),
                            request.itemVersionId(),
                            file.fileEntryId(),
                            file.fileVersionId()),
                    itemLabel,
                    versionLabel,
                    selectFileVersionLabel(
                            entries,
                            request.itemId(),
                            request.itemVersionId(),
                            file.fileEntryId(),
                            file.fileVersionId())));
        }
        return List.copyOf(targets);
    }

    private static KappaDocumentServerAuthorizationTarget targetForItem(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        final List<KappaStoredSecurityLabelEntry> entries = KappaScalableCatalogStore.storedSecurityLabelEntries(
                storageRoot,
                snapshot,
                itemId);
        final KappaStoredSecurityLabelEntry itemLabel = selectItemLabel(entries, itemId);
        if (itemLabel == null) {
            return KappaDocumentServerAuthorizationTarget.empty();
        }
        return KappaDocumentServerAuthorizationTarget.item(itemLabel);
    }

    private static KappaDocumentServerAuthorizationTarget targetForItemVersion(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId) throws IOException {
        final List<KappaStoredSecurityLabelEntry> entries = KappaScalableCatalogStore.storedSecurityLabelEntries(
                storageRoot,
                snapshot,
                itemId);
        final KappaStoredSecurityLabelEntry itemLabel = selectItemLabel(entries, itemId);
        final KappaStoredSecurityLabelEntry versionLabel = selectItemVersionLabel(entries, itemId, itemVersionId);
        if (itemLabel == null && versionLabel == null) {
            return KappaDocumentServerAuthorizationTarget.empty();
        }
        if (versionLabel == null) {
            return itemLabel == null
                    ? KappaDocumentServerAuthorizationTarget.empty()
                    : KappaDocumentServerAuthorizationTarget.item(itemLabel);
        }
        return new KappaDocumentServerAuthorizationTarget(
                KappaDocumentServerAuthorizationTarget.Binding.itemVersion(
                        snapshot.domainId(),
                        itemId,
                        itemVersionId),
                itemLabel,
                versionLabel,
                null,
                false);
    }

    private static KappaDocumentServerAuthorizationTarget targetForFileVersion(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId) throws IOException {
        final List<KappaStoredSecurityLabelEntry> entries = KappaScalableCatalogStore.storedSecurityLabelEntries(
                storageRoot,
                snapshot,
                itemId);
        return new KappaDocumentServerAuthorizationTarget(
                KappaDocumentServerAuthorizationTarget.Binding.fileVersion(
                        snapshot.domainId(),
                        itemId,
                        itemVersionId,
                        fileEntryId,
                        fileVersionId),
                selectItemLabel(entries, itemId),
                selectItemVersionLabel(entries, itemId, itemVersionId),
                selectFileVersionLabel(entries, itemId, itemVersionId, fileEntryId, fileVersionId),
                false);
    }

    private static KappaStoredSecurityLabelEntry selectItemLabel(
            final List<KappaStoredSecurityLabelEntry> entries,
            final StoredItemId itemId) {
        for (final KappaStoredSecurityLabelEntry entry : entries) {
            if (entry.matchesItem(itemId)) {
                return entry;
            }
        }
        return null;
    }

    private static KappaStoredSecurityLabelEntry selectItemVersionLabel(
            final List<KappaStoredSecurityLabelEntry> entries,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId) {
        for (final KappaStoredSecurityLabelEntry entry : entries) {
            if (entry.matchesItemVersion(itemId, itemVersionId)) {
                return entry;
            }
        }
        return null;
    }

    private static KappaStoredSecurityLabelEntry selectFileVersionLabel(
            final List<KappaStoredSecurityLabelEntry> entries,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId) {
        for (final KappaStoredSecurityLabelEntry entry : entries) {
            if (entry.scope() == KappaStoredSecurityLabelScope.FILE_VERSION
                    && entry.itemId().equals(itemId)
                    && entry.itemVersionId().equals(itemVersionId)
                    && entry.fileEntryId().equals(fileEntryId)
                    && entry.fileVersionId().equals(fileVersionId)) {
                return entry;
            }
        }
        return null;
    }

    private static KappaSourceKeyDocumentOperationResult authorizeReadAndAuditHidden(
            final KappaDocumentServerOperation auditOperation,
            final KappaDocumentServerOperationKind operationKind,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationTarget target,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final boolean trustedWriteContext,
            final boolean trustedIngestContext,
            final List<String> ingestTrustProfiles,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        requireStrictAudit(auditPolicy);
        Objects.requireNonNull(auditSink, "auditSink");
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                operationKind,
                authorityEvidence,
                target,
                authorizationPolicy,
                trustedWriteContext,
                trustedIngestContext,
                ingestTrustProfiles);
        if (!decision.allowed()) {
            return hiddenResourceDenied(auditOperation, domainId, authorityEvidence, auditSink);
        }
        if (!audit(
                auditOperation,
                KappaDocumentAuditOutcome.AUTHORIZED,
                KappaDocumentOperationReason.NONE,
                domainId,
                itemId,
                itemVersionId,
                fileEntryId,
                0L,
                0,
                authorityEvidence,
                auditSink)) {
            return KappaSourceKeyDocumentOperationResult.auditUnavailable();
        }
        return null;
    }

    private static KappaSourceKeyDocumentOperationResult preflightAuthority(
            final KappaDocumentServerOperation auditOperation,
            final KappaDocumentServerOperationKind operationKind,
            final DocumentStoreDomainId domainId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        requireStrictAudit(auditPolicy);
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(auditSink, "auditSink");
        if (authorityEvidence == null) {
            return KappaSourceKeyDocumentOperationResult.denied(
                    KappaDocumentServerAuthorizationReason.MISSING_AUTHORITY_EVIDENCE);
        }
        if (!authorityEvidence.accepted()) {
            return KappaSourceKeyDocumentOperationResult.denied(authorityEvidence.rejectionReason());
        }
        if (!authorityEvidence.securityContext().hasPermission(operationKind.requiredPermission())) {
            if (!audit(
                    auditOperation,
                    KappaDocumentAuditOutcome.DENIED,
                    KappaDocumentOperationReason.UNAUTHORIZED,
                    domainId,
                    null,
                    null,
                    null,
                    0L,
                    0,
                    authorityEvidence,
                    auditSink)) {
                return KappaSourceKeyDocumentOperationResult.auditUnavailable();
            }
            return KappaSourceKeyDocumentOperationResult.denied(
                    KappaDocumentServerAuthorizationReason.INSUFFICIENT_OPERATION_PERMISSION);
        }
        return null;
    }

    private static KappaSourceKeyDocumentOperationResult hiddenResourceDenied(
            final KappaDocumentServerOperation operation,
            final DocumentStoreDomainId domainId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentAuditSink auditSink) {
        if (!audit(
                operation,
                KappaDocumentAuditOutcome.DENIED,
                KappaDocumentOperationReason.UNAUTHORIZED,
                domainId,
                null,
                null,
                null,
                0L,
                0,
                authorityEvidence,
                auditSink)) {
            return KappaSourceKeyDocumentOperationResult.auditUnavailable();
        }
        return KappaSourceKeyDocumentOperationResult.denied(
                KappaDocumentServerAuthorizationReason.INSUFFICIENT_OPERATION_PERMISSION);
    }

    private static KappaSourceKeyDocumentOperationResult authorizeStoreAndAudit(
            final KappaDocumentServerOperation auditOperation,
            final KappaDocumentServerOperationKind operationKind,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId firstFileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final List<KappaDocumentServerAuthorizationTarget> targets,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final boolean trustedWriteContext,
            final boolean trustedIngestContext,
            final List<String> ingestTrustProfiles,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        requireStrictAudit(auditPolicy);
        Objects.requireNonNull(auditSink, "auditSink");
        for (final KappaDocumentServerAuthorizationTarget target : targets) {
            final KappaDocumentServerAuthorizationDecision decision = authorize(
                    operationKind,
                    authorityEvidence,
                    target,
                    authorizationPolicy,
                    trustedWriteContext,
                    trustedIngestContext,
                    ingestTrustProfiles);
            if (!decision.allowed()) {
                auditDenied(
                        auditOperation,
                        domainId,
                        itemId,
                        itemVersionId,
                        firstFileEntryId,
                        authorityEvidence,
                        auditSink);
                return KappaSourceKeyDocumentOperationResult.denied(decision.reason());
            }
        }
        if (!audit(
                auditOperation,
                KappaDocumentAuditOutcome.AUTHORIZED,
                KappaDocumentOperationReason.NONE,
                domainId,
                itemId,
                itemVersionId,
                firstFileEntryId,
                0L,
                0,
                authorityEvidence,
                auditSink)) {
            return KappaSourceKeyDocumentOperationResult.auditUnavailable();
        }
        return null;
    }

    private static KappaDocumentServerAuthorizationDecision authorize(
            final KappaDocumentServerOperationKind operationKind,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationTarget target,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final boolean trustedWriteContext,
            final boolean trustedIngestContext,
            final List<String> ingestTrustProfiles) {
        return KappaDocumentServerOperationAuthorizer.authorize(new KappaDocumentServerAuthorizationRequest(
                operationKind,
                Objects.requireNonNull(authorityEvidence, "authorityEvidence"),
                Objects.requireNonNull(target, "target"),
                Objects.requireNonNull(authorizationPolicy, "authorizationPolicy"),
                trustedWriteContext,
                trustedIngestContext,
                ingestTrustProfiles));
    }

    private static KappaSourceKeyDocumentOperationResult failureAfterAudit(
            final KappaDocumentServerOperation operation,
            final KappaDocumentOperationReason reason,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentAuditSink auditSink) {
        audit(
                operation,
                KappaDocumentAuditOutcome.FAILED,
                reason,
                domainId,
                itemId,
                itemVersionId,
                fileEntryId,
                0L,
                0,
                authorityEvidence,
                auditSink);
        return KappaSourceKeyDocumentOperationResult.failed(reason);
    }

    private static void auditDenied(
            final KappaDocumentServerOperation operation,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentAuditSink auditSink) {
        audit(
                operation,
                KappaDocumentAuditOutcome.DENIED,
                KappaDocumentOperationReason.UNAUTHORIZED,
                domainId,
                itemId,
                itemVersionId,
                fileEntryId,
                0L,
                0,
                authorityEvidence,
                auditSink);
    }

    private static boolean audit(
            final KappaDocumentServerOperation operation,
            final KappaDocumentAuditOutcome outcome,
            final KappaDocumentOperationReason reason,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final long byteCount,
            final int versionCount,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentAuditSink auditSink) {
        if (auditSink == null || auditSink.mode() != KappaDocumentAuditSinkMode.DURABLE) {
            return false;
        }
        if (authorityEvidence == null || !authorityEvidence.accepted()) {
            return false;
        }
        try {
            final KappaDocumentServerSecurityContext context = authorityEvidence.securityContext();
            auditSink.record(new KappaDocumentAuditEvent(
                    operation,
                    outcome,
                    reason,
                    context.subjectId(),
                    context.securityDomainId(),
                    Objects.requireNonNull(domainId, "domainId"),
                    itemId,
                    itemVersionId,
                    fileEntryId,
                    byteCount,
                    versionCount,
                    context.policyFingerprint(),
                    context.requestId(),
                    context.correlationId()));
            return true;
        } catch (final IOException exception) {
            return false;
        }
    }

    private static boolean isStructuralAuthorizationFailure(final KappaDocumentServerAuthorizationReason reason) {
        return switch (reason) {
            case MISSING_AUTHORITY_EVIDENCE, MALFORMED_AUTHORITY_EVIDENCE, EXPIRED_AUTHORITY_EVIDENCE,
                    INCOMPATIBLE_AUTHORITY_EVIDENCE, INSUFFICIENT_OPERATION_PERMISSION, MISSING_STORED_LABEL,
                    MALFORMED_STORED_LABEL, UNSUPPORTED_POLICY, GOVERNANCE_OPERATION_DENIED -> true;
            case ALLOWED, BELL_LAPADULA_READ_DENIED, BELL_LAPADULA_COMPARTMENT_DENIED,
                    BELL_LAPADULA_WRITE_DENIED, BIBA_READ_DENIED, BIBA_WRITE_DENIED -> false;
        };
    }

    private static void requireStrictAudit(final KappaDocumentAuditPolicy auditPolicy) {
        if (Objects.requireNonNull(auditPolicy, "auditPolicy") != KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED) {
            throw new IllegalArgumentException("Kappa K11e currently supports only strict fail-closed audit.");
        }
    }

    private static StoredFileEntryId firstFileEntryId(final List<KappaStoreFileInput> files) {
        return files.isEmpty() ? null : files.get(0).fileEntryId();
    }

    private static long totalPayloadBytes(final List<KappaStoreFileInput> files) {
        long total = 0L;
        for (final KappaStoreFileInput file : files) {
            total = Math.addExact(total, file.payload().length);
        }
        return total;
    }
}

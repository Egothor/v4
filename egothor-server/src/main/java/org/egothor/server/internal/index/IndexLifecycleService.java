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

package org.egothor.server.internal.index;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.identity.DocumentIdentityPolicy;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationExactKeywordFallback;
import org.egothor.kernel.api.identity.DocumentMutationResolverProfile;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.LexicalVariantProducer;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentFeatureSet;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;
import org.egothor.kernel.resident.ResidentPersistentFsckResult;
import org.egothor.kernel.resident.ResidentPersistentFsckStatus;
import org.egothor.kernel.resident.ResidentPersistentOpenException;
import org.egothor.kernel.resident.ResidentPersistentOpenOptions;
import org.egothor.kernel.resident.ResidentTankerKernel;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.AuthorizationOutcome;
import org.egothor.server.internal.authorization.AuthorizationRequest;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogOfflineReason;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;
import org.egothor.server.internal.pipeline.PipelineTemplateRef;

/**
 * Internal T10 service for index lifecycle and index-local configuration.
 */
public final class IndexLifecycleService implements AutoCloseable {

    private static final ResidentBarrelConfig DEFAULT_BARREL_CONFIG = new ResidentBarrelConfig(128, 16_384, 4096);
    private static final IngestProfile DEFAULT_INGEST_PROFILE = IngestProfile.defaultProfile();
    private static final String DEFAULT_FIELD_PROJECTION_FINGERPRINT = "t10-default-field-projection-v1";

    private final Path serverRoot;
    private final IndexLocalConfigStore store;
    private final IndexCatalogRegistry catalogRegistry;
    private final IndexAuthorizationService authorizationService;
    private final IndexAuditSink auditSink;
    private final IndexPipelineSnapshotMaterializer pipelineSnapshotMaterializer;
    private final IndexHandleRegistry handles;
    private final IndexStorageDestroyer storageDestroyer;
    private final Clock clock;
    private final ReentrantLock auditWarningsLock;
    private final List<IndexAuditWarning> auditWarnings;

    IndexLifecycleService(
            final Path serverRoot,
            final IndexAuthorizationService authorizationService,
            final IndexAuditSink auditSink,
            final Clock clock) {
        this(
                serverRoot,
                authorizationService,
                auditSink,
                reference -> {
                    throw new IndexLifecycleException("T9 pipeline materializer is not configured.");
                },
                IndexStorageDestroyer.residentPersistent(),
                clock);
    }

    IndexLifecycleService(
            final Path serverRoot,
            final IndexAuthorizationService authorizationService,
            final IndexAuditSink auditSink,
            final IndexPipelineSnapshotMaterializer pipelineSnapshotMaterializer,
            final Clock clock) {
        this(serverRoot, authorizationService, auditSink, pipelineSnapshotMaterializer,
                IndexStorageDestroyer.residentPersistent(), clock);
    }

    IndexLifecycleService(
            final Path serverRoot,
            final IndexAuthorizationService authorizationService,
            final IndexAuditSink auditSink,
            final IndexPipelineSnapshotMaterializer pipelineSnapshotMaterializer,
            final IndexStorageDestroyer storageDestroyer,
            final Clock clock) {
        this.serverRoot = Objects.requireNonNull(serverRoot, "serverRoot").toAbsolutePath().normalize();
        this.store = new IndexLocalConfigStore(this.serverRoot);
        this.catalogRegistry = new IndexCatalogRegistry(this.serverRoot);
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.auditSink = auditSink == null ? IndexAuditSink.noOp() : auditSink;
        this.pipelineSnapshotMaterializer = Objects.requireNonNull(
                pipelineSnapshotMaterializer,
                "pipelineSnapshotMaterializer");
        this.handles = new IndexHandleRegistry();
        this.storageDestroyer = Objects.requireNonNull(storageDestroyer, "storageDestroyer");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.auditWarningsLock = new ReentrantLock();
        this.auditWarnings = new ArrayList<>();
    }

    IndexLocalConfig validateCreateDescriptor(final IndexCreateDescriptor descriptor) {
        return buildInitialConfig(descriptor, false);
    }

    IndexLocalConfig createIndex(final IndexCreateDescriptor descriptor, final SubjectSession session) {
        return createIndex(descriptor, session, IndexAutoStartQuotaPolicy.DEFAULT);
    }

    IndexLocalConfig createIndex(
            final IndexCreateDescriptor descriptor,
            final SubjectSession session,
            final IndexAutoStartQuotaPolicy quotaPolicy) {
        requireCreatePermission(session);
        if (!descriptor.ownerUnassigned()) {
            requireOwnedIndexQuota(descriptor.ownerSubjectId(), quotaPolicy, null);
        }
        try (IndexConfigLock lock = store.acquireLock(descriptor.indexId())) {
            Objects.requireNonNull(lock, "lock");
            return catalogRegistry.withExclusiveNamespace(() -> {
            if (catalogRegistry.containsMetaIndex(descriptor.indexId())) {
                throw new IndexLifecycleException("Index already exists.");
            }
            if (store.exists(descriptor.indexId()) && !catalogRegistry.containsIndex(descriptor.indexId())) {
                return completeInterruptedCreate(descriptor, session);
            }
            if (store.exists(descriptor.indexId()) || catalogRegistry.containsIndex(descriptor.indexId())) {
                throw new IndexLifecycleException("Index already exists.");
            }
            final IndexLocalConfig config = store.withFingerprint(buildInitialConfig(descriptor, true));
            emitPrecommit(session, descriptor.indexId(), IndexLifecycleOperation.CREATE, precommitPayload(config));
            if (config.payload().state() != CatalogIndexState.OFFLINE) {
                initializeEmptyKernel(config);
            }
            final IndexLocalConfig created = store.create(config);
            catalogRegistry.upsert(catalogRecord(created, descriptor.displayName(), descriptor.securityDescriptor()));
            emitAfterCommit(session, descriptor.indexId(), IndexLifecycleOperation.CREATE, "CREATED", Map.of(
                    "state", created.payload().state().name(),
                    "configFingerprint", created.payload().configFingerprint()));
            return created;
            });
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            emitFailureBestEffort(session, descriptor.indexId(), IndexLifecycleOperation.VALIDATION_FAILED,
                    "CREATE_VALIDATION_FAILED");
            emitFailureBestEffort(session, descriptor.indexId(), IndexLifecycleOperation.CREATE, "CREATE_FAILED");
            throw exception;
        }
    }

    IndexLocalConfig assignOwner(
            final String indexId,
            final String ownerSubjectId,
            final IndexOperationContext context) {
        return assignOwner(indexId, ownerSubjectId, context, IndexAutoStartQuotaPolicy.DEFAULT);
    }

    IndexLocalConfig assignOwner(
            final String indexId,
            final String ownerSubjectId,
            final IndexOperationContext context,
            final IndexAutoStartQuotaPolicy quotaPolicy) {
        final IndexAutoStartQuotaPolicy policy = Objects.requireNonNull(quotaPolicy, "quotaPolicy");
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(indexId, context, IndexOperation.INDEX_CONFIGURE_SECURITY);
            final IndexLocalConfig active = loaded.config();
            if (!IndexCreateDescriptor.OWNER_UNASSIGNED.equals(active.payload().ownerSubjectId())) {
                emitValidationFailure(context.session(), indexId, "OWNER_ALREADY_ASSIGNED");
                throw new IndexLifecycleException("Owner is already assigned.");
            }
            authorize(active, context, IndexOperation.INDEX_CONFIGURE_SECURITY);
            requireEnabledOwner(indexId, ownerSubjectId, context);
            requireOwnedIndexQuota(ownerSubjectId, policy, active.indexId());
            final boolean canBecomeClosed = active.payload().offlineReason() == CatalogOfflineReason.OWNER_UNASSIGNED
                    && !requiresUnsupportedProtectedDerivation(active.payload());
            final CatalogIndexState nextState = canBecomeClosed ? CatalogIndexState.CLOSED : active.payload().state();
            final CatalogOfflineReason nextOfflineReason = nextState == CatalogIndexState.OFFLINE
                    ? active.payload().offlineReason()
                    : null;
            final IndexLocalConfig proposed = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withOwner(ownerSubjectId, nextState, nextOfflineReason));
            final IndexLocalConfig stored = publishMutation(
                    proposed,
                    loaded.catalogRecord(),
                    context.session(),
                    IndexLifecycleOperation.ASSIGN_OWNER,
                    Map.of());
            emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.ASSIGN_OWNER, "OWNER_ASSIGNED", Map.of(
                    "state", stored.payload().state().name()));
            return stored;
        }
    }

    IndexLocalConfig replaceOwner(
            final String indexId,
            final String ownerSubjectId,
            final IndexOperationContext context,
            final boolean cisoOverride) {
        return replaceOwner(indexId, ownerSubjectId, context, cisoOverride, IndexAutoStartQuotaPolicy.DEFAULT);
    }

    IndexLocalConfig replaceOwner(
            final String indexId,
            final String ownerSubjectId,
            final IndexOperationContext context,
            final boolean cisoOverride,
            final IndexAutoStartQuotaPolicy quotaPolicy) {
        final IndexAutoStartQuotaPolicy policy = Objects.requireNonNull(quotaPolicy, "quotaPolicy");
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(indexId, context, IndexOperation.INDEX_CONFIGURE_SECURITY);
            final IndexLocalConfig active = loaded.config();
            authorize(active, context, IndexOperation.INDEX_CONFIGURE_SECURITY);
            requireEnabledOwner(indexId, ownerSubjectId, context);
            requireOwnedIndexQuota(ownerSubjectId, policy, active.indexId());
            final boolean compatible = ownerCompatible(ownerSubjectId, context);
            if (!compatible && !cisoOverride) {
                emit(context.session(), indexId, IndexLifecycleOperation.REPLACE_OWNER, "DENY", "OWNER_INCOMPATIBLE", Map.of());
                throw new IndexLifecycleException("Replacement owner is not compatible with index security policy.");
            }
            if (!compatible && !context.session().identityPermissions().contains(IdentityPermission.SECURITY_CISO_OVERRIDE)) {
                emit(context.session(), indexId, IndexLifecycleOperation.REPLACE_OWNER, "DENY", "CISO_OVERRIDE_REQUIRED", Map.of());
                throw new IndexLifecycleException("CISO override permission is required for incompatible owner replacement.");
            }
            final IndexLocalConfig proposed = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withOwner(ownerSubjectId, active.payload().state()));
            final IndexLocalConfig stored = publishMutation(
                    proposed,
                    loaded.catalogRecord(),
                    context.session(),
                    IndexLifecycleOperation.REPLACE_OWNER,
                    Map.of("override", Boolean.toString(cisoOverride)));
            emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.REPLACE_OWNER,
                    cisoOverride ? "CISO_OVERRIDE_USED" : "OWNER_REPLACED", Map.of(
                            "override", Boolean.toString(cisoOverride)));
            return stored;
        }
    }

    IndexLocalConfig openIndex(final String indexId, final IndexOperationContext context) {
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(indexId, context, IndexOperation.INDEX_OPEN);
            final IndexLocalConfig active = loaded.config();
            if (active.payload().state() == CatalogIndexState.OPEN && handles.isOpen(indexId)) {
                authorize(active, context, IndexOperation.INDEX_OPEN);
                handles.markUsed(indexId, clock.instant());
                emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.OPEN, "ALREADY_OPEN_REUSED", Map.of());
                return active;
            }
            if (active.payload().state() != CatalogIndexState.CLOSED
                    && active.payload().state() != CatalogIndexState.OPEN) {
                emitValidationFailure(context.session(), indexId, "OPEN_REQUIRES_CLOSED");
                throw new IndexLifecycleException("Only CLOSED or persisted OPEN indexes can be opened.");
            }
            authorize(active, context, IndexOperation.INDEX_OPEN);
            if (active.payload().state() == CatalogIndexState.OPEN) {
                requirePublishedKernel(active);
                emitPrecommit(context.session(), indexId, IndexLifecycleOperation.OPEN, precommitPayload(active));
            }
            IndexRuntimeHandle opened = null;
            boolean registered = false;
            try {
                if (handles.isOpen(indexId)) {
                    emitValidationFailure(context.session(), indexId, "ALREADY_OPEN");
                    throw new IndexLifecycleException("Index runtime handle is already open.");
                }
                opened = openKernel(active);
                handles.register(indexId, opened, clock.instant());
                registered = true;
                if (active.payload().state() == CatalogIndexState.OPEN) {
                    emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.OPEN,
                            "RESTORED_OPEN", Map.of());
                    return active;
                }
                final IndexLocalConfig proposed = new IndexLocalConfig(
                        active.indexId(),
                        active.sequence(),
                        active.payload().withState(CatalogIndexState.OPEN, null));
                final IndexLocalConfig stored = publishMutation(
                        proposed,
                        loaded.catalogRecord(),
                        context.session(),
                        IndexLifecycleOperation.OPEN,
                        Map.of());
                emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.OPEN, "OPENED", Map.of());
                return stored;
            } catch (final UncheckedIOException
                    | IllegalArgumentException
                    | IllegalStateException
                    | SecurityException exception) {
                if (registered) {
                    closeHandleBestEffort(indexId, exception);
                } else if (opened != null) {
                    closeBestEffort(opened, exception);
                }
                throw exception;
            }
        }
    }

    IndexLocalConfig closeIndex(final String indexId, final IndexOperationContext context) {
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(indexId, context, IndexOperation.INDEX_CLOSE);
            final IndexLocalConfig active = loaded.config();
            authorize(active, context, IndexOperation.INDEX_CLOSE);
            final IndexLocalConfig proposed = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withState(CatalogIndexState.CLOSED, null));
            final IndexLocalConfig fingerprinted = prepareMutation(
                    proposed,
                    context.session(),
                    IndexLifecycleOperation.CLOSE,
                    Map.of());
            handles.closeAndRemove(indexId);
            final IndexLocalConfig stored = publishPreparedMutation(fingerprinted, loaded.catalogRecord());
            emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.CLOSE, "CLOSED", Map.of());
            return stored;
        }
    }

    IndexLocalConfig archiveIndex(final String indexId, final IndexOperationContext context) {
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(indexId, context, IndexOperation.INDEX_ARCHIVE);
            final IndexLocalConfig active = loaded.config();
            authorize(active, context, IndexOperation.INDEX_ARCHIVE);
            final IndexLocalConfig proposed = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withState(CatalogIndexState.ARCHIVED, null));
            final IndexLocalConfig fingerprinted = prepareMutation(
                    proposed,
                    context.session(),
                    IndexLifecycleOperation.ARCHIVE,
                    Map.of());
            handles.closeAndRemove(indexId);
            final IndexLocalConfig stored = publishPreparedMutation(fingerprinted, loaded.catalogRecord());
            emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.ARCHIVE, "ARCHIVED", Map.of());
            return stored;
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    IndexDeletionResult deleteIndex(final String indexId, final IndexOperationContext context) {
        final String validatedIndexId = IndexValidation.validateIndexId(indexId);
        try (IndexConfigLock lock = store.acquireLock(validatedIndexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded;
            final IndexLocalConfig active;
            try {
                loaded = loadForMutation(validatedIndexId, context, IndexOperation.INDEX_DELETE_INDEX);
                active = loaded.config();
                authorize(active, context, IndexOperation.INDEX_DELETE_INDEX);
            } catch (final IndexLifecycleException exception) {
                emitFailureBestEffort(
                        context.session(),
                        validatedIndexId,
                        IndexLifecycleOperation.LOGICAL_DELETE,
                        "AUTHORIZATION_DENIED");
                return new IndexDeletionResult(
                        IndexDeletionStatus.DENIED,
                        IndexDeletionReason.AUTHORIZATION_DENIED,
                        "hidden",
                        List.of());
            }
            final IndexLocalConfig deletionOffline = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withState(CatalogIndexState.OFFLINE, CatalogOfflineReason.DELETE_IN_PROGRESS));
            final IndexLocalConfig storedOffline;
            try {
                storedOffline = catalogRegistry.withExclusiveNamespace(() -> {
                    if (!catalogRegistry.requireIndex(validatedIndexId).equals(loaded.catalogRecord())) {
                        throw new IndexLifecycleException("Index catalog changed before deletion transition.");
                    }
                    catalogRegistry.requireUnreferencedIndexForDeletion(validatedIndexId);
                    return publishMutation(
                            deletionOffline,
                            loaded.catalogRecord(),
                            context.session(),
                            IndexLifecycleOperation.LOGICAL_DELETE,
                            Map.of("deletePhase", "OFFLINE"));
                });
            } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException
                    | ServerCatalogFormatException exception) {
                emitFailureBestEffort(
                        context.session(),
                        validatedIndexId,
                        IndexLifecycleOperation.LOGICAL_DELETE,
                        IndexDeletionReason.OFFLINE_TRANSITION_FAILED.name());
                return new IndexDeletionResult(
                        IndexDeletionStatus.FAILED,
                        IndexDeletionReason.OFFLINE_TRANSITION_FAILED,
                        validatedIndexId,
                        List.of());
            }
            try {
                handles.removeAndCloseForDeletion(validatedIndexId);
            } catch (final RuntimeException exception) {
                markDeleteFailed(storedOffline, loaded.catalogRecord(), context, IndexDeletionReason.RUNTIME_CLOSE_FAILED);
                return new IndexDeletionResult(
                        IndexDeletionStatus.FAILED,
                        IndexDeletionReason.RUNTIME_CLOSE_FAILED,
                        validatedIndexId,
                        List.of());
            }
            try {
                storageDestroyer.destroy(kernelDirectory(storedOffline));
            } catch (final IOException | RuntimeException exception) {
                markDeleteFailed(storedOffline, loaded.catalogRecord(), context, IndexDeletionReason.TANKER_DESTROY_FAILED);
                return new IndexDeletionResult(
                        IndexDeletionStatus.FAILED,
                        IndexDeletionReason.TANKER_DESTROY_FAILED,
                        validatedIndexId,
                        List.of());
            }
            try {
                catalogRegistry.removeIndex(validatedIndexId);
            } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
                markDeleteFailed(storedOffline, loaded.catalogRecord(), context, IndexDeletionReason.CATALOG_UPDATE_FAILED);
                return new IndexDeletionResult(
                        IndexDeletionStatus.FAILED,
                        IndexDeletionReason.CATALOG_UPDATE_FAILED,
                        validatedIndexId,
                        List.of());
            }
            try {
                store.deleteIndexDirectory(validatedIndexId);
            } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
                emitAfterCommit(
                        context.session(),
                        validatedIndexId,
                        IndexLifecycleOperation.LOGICAL_DELETE,
                        IndexDeletionReason.INDEX_LOCAL_STATE_RETAINED.name(),
                        Map.of());
                return new IndexDeletionResult(
                        IndexDeletionStatus.SUCCESS,
                        IndexDeletionReason.DELETED,
                        validatedIndexId,
                        List.of(IndexDeletionReason.INDEX_LOCAL_STATE_RETAINED));
            }
            emitAfterCommit(
                    context.session(),
                    validatedIndexId,
                    IndexLifecycleOperation.LOGICAL_DELETE,
                    IndexDeletionReason.DELETED.name(),
                    Map.of());
            return new IndexDeletionResult(
                    IndexDeletionStatus.SUCCESS,
                    IndexDeletionReason.DELETED,
                    validatedIndexId,
                    List.of());
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    ResidentPersistentFsckResult fsckPersistent(
            final String indexId,
            final IndexOperationContext context) throws IOException {
        final String validatedIndexId = IndexValidation.validateIndexId(indexId);
        try (IndexConfigLock lock = store.acquireLock(validatedIndexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(validatedIndexId, context, IndexOperation.INDEX_READ_DIAGNOSTICS);
            final IndexLocalConfig active = loaded.config();
            authorize(active, context, IndexOperation.INDEX_READ_DIAGNOSTICS);
            final CatalogIndexState originalState = active.payload().state();
            final CatalogOfflineReason originalOfflineReason = active.payload().offlineReason();
            final IndexLocalConfig fsckOffline = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withState(CatalogIndexState.OFFLINE, CatalogOfflineReason.FSCK_IN_PROGRESS));
            final IndexLocalConfig storedOffline = publishMutation(
                    fsckOffline,
                    loaded.catalogRecord(),
                    context.session(),
                    IndexLifecycleOperation.FSCK,
                    Map.of("fsckPhase", "OFFLINE"));
            try {
                handles.removeAndCloseForDeletion(validatedIndexId);
            } catch (final RuntimeException exception) {
                markFsckFailed(storedOffline, loaded.catalogRecord(), context);
                throw exception;
            }
            final ResidentPersistentFsckResult fsckResult;
            try {
                fsckResult = ResidentTankerKernel.fsckPersistent(kernelDirectory(storedOffline), 0);
            } catch (final IOException | RuntimeException exception) {
                markFsckFailed(storedOffline, loaded.catalogRecord(), context);
                throw exception;
            }
            if (fsckResult.status() == ResidentPersistentFsckStatus.OK) {
                restoreAfterFsckPass(storedOffline, loaded.catalogRecord(), context, originalState, originalOfflineReason);
            } else {
                markFsckFailed(storedOffline, loaded.catalogRecord(), context);
            }
            return fsckResult;
        }
    }

    int openHandleCount() {
        return handles.openCount();
    }

    IndexRuntimeIdleCleanupResult cleanupIdleOpenIndexes(final Instant now) {
        Objects.requireNonNull(now, "now");
        final IndexRuntimeIdleCleanupResult.Builder result = IndexRuntimeIdleCleanupResult.builder();
        for (final String indexId : handles.listOpen()) {
            result.scanned();
            cleanupIdleOpenIndex(indexId, now, result);
        }
        return result.build();
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private void cleanupIdleOpenIndex(
            final String indexId,
            final Instant now,
            final IndexRuntimeIdleCleanupResult.Builder result) {
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final IndexLocalConfig active = loadConsistent(indexId);
            if (active.payload().state() != CatalogIndexState.OPEN) {
                result.record(IndexRuntimeIdleCloseOutcome.LIFECYCLE);
                return;
            }
            final Duration timeout = IndexRuntimeIdlePolicy.effectiveTimeout(
                    IndexRuntimeIdlePolicy.DEFAULT_GLOBAL_HARD_TIMEOUT,
                    active.payload().idleOpenHandleHardTimeoutMillis());
            final IndexLocalConfig proposed = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withState(CatalogIndexState.CLOSED, null));
            final IndexLocalConfig fingerprinted = store.withFingerprint(proposed);
            final IndexRuntimeIdleCloseResult closeResult = handles.closeIfIdle(indexId, now, timeout);
            if (closeResult.outcome() == IndexRuntimeIdleCloseOutcome.CLOSED) {
                publishPreparedMutation(fingerprinted, catalogRegistry.requireIndex(indexId));
            }
            result.record(closeResult.outcome());
        } catch (final IndexLifecycleException exception) {
            result.record(isConfigLockContention(exception)
                    ? IndexRuntimeIdleCloseOutcome.ACTIVE
                    : IndexRuntimeIdleCloseOutcome.FAILURE);
        } catch (final RuntimeException exception) {
            result.record(IndexRuntimeIdleCloseOutcome.FAILURE);
        }
    }

    private static boolean isConfigLockContention(final IndexLifecycleException exception) {
        final String message = exception.getMessage();
        return "Index configuration lock is not available.".equals(message)
                || "Index configuration lock is already held.".equals(message);
    }

    private void restoreAfterFsckPass(
            final IndexLocalConfig storedOffline,
            final CatalogIndexRecord activeCatalog,
            final IndexOperationContext context,
            final CatalogIndexState originalState,
            final CatalogOfflineReason originalOfflineReason) {
        final CatalogIndexState restoredState = originalState == CatalogIndexState.OPEN
                ? CatalogIndexState.CLOSED
                : originalState;
        final CatalogOfflineReason restoredReason = restoredState == CatalogIndexState.OFFLINE
                ? originalOfflineReason
                : null;
        final IndexLocalConfig restored = new IndexLocalConfig(
                storedOffline.indexId(),
                storedOffline.sequence(),
                storedOffline.payload().withState(restoredState, restoredReason));
        publishMutation(
                restored,
                activeCatalog,
                context.session(),
                IndexLifecycleOperation.FSCK,
                Map.of("fsckPhase", "RESTORE_ELIGIBLE"));
        emitAfterCommit(context.session(), storedOffline.indexId(), IndexLifecycleOperation.FSCK, "FSCK_PASSED", Map.of(
                "state", restoredState.name()));
    }

    private void markFsckFailed(
            final IndexLocalConfig storedOffline,
            final CatalogIndexRecord activeCatalog,
            final IndexOperationContext context) {
        final IndexLocalConfig failed = new IndexLocalConfig(
                storedOffline.indexId(),
                storedOffline.sequence(),
                storedOffline.payload().withState(CatalogIndexState.OFFLINE, CatalogOfflineReason.FSCK_FAILED));
        try {
            publishMutation(
                    failed,
                    activeCatalog,
                    context.session(),
                    IndexLifecycleOperation.FSCK,
                    Map.of("fsckPhase", "BLOCKED"));
            emitAfterCommit(context.session(), storedOffline.indexId(), IndexLifecycleOperation.FSCK, "FSCK_FAILED", Map.of());
        } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            emitFailureBestEffort(
                    context.session(),
                    storedOffline.indexId(),
                    IndexLifecycleOperation.FSCK,
                    "FSCK_BLOCK_FAILED");
        }
    }

    IndexLocalConfig restoreIndex(final String indexId, final IndexOperationContext context) {
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(indexId, context, IndexOperation.INDEX_RESTORE);
            final IndexLocalConfig active = loaded.config();
            authorize(active, context, IndexOperation.INDEX_RESTORE);
            if (active.payload().state() != CatalogIndexState.ARCHIVED) {
                emitValidationFailure(context.session(), indexId, "RESTORE_REQUIRES_ARCHIVED");
                throw new IndexLifecycleException("Only archived indexes can be restored.");
            }
            final IndexLocalConfig proposed = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withState(CatalogIndexState.CLOSED, null));
            final IndexLocalConfig stored = publishMutation(
                    proposed,
                    loaded.catalogRecord(),
                    context.session(),
                    IndexLifecycleOperation.RESTORE,
                    Map.of());
            emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.RESTORE, "RESTORED", Map.of());
            return stored;
        }
    }

    IndexLocalConfig updateIndexPipelineConfig(
            final String indexId,
            final List<PipelineTemplateRef> templateRefs,
            final List<IndexFieldDescriptor> fields,
            final IndexOperationContext context) {
        return updateIndexPipelineConfig(indexId, templateRefs, fields, context, false);
    }

    IndexLocalConfig bindIndexPipelineTemplate(
            final String indexId,
            final List<PipelineTemplateRef> templateRefs,
            final IndexOperationContext context) {
        return updateIndexPipelineConfig(indexId, templateRefs, List.of(), context, true);
    }

    private IndexLocalConfig updateIndexPipelineConfig(
            final String indexId,
            final List<PipelineTemplateRef> templateRefs,
            final List<IndexFieldDescriptor> fields,
            final IndexOperationContext context,
            final boolean preserveActiveFields) {
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(indexId, context, IndexOperation.INDEX_CONFIGURE_PIPELINE);
            final IndexLocalConfig active = loaded.config();
            authorize(active, context, IndexOperation.INDEX_CONFIGURE_PIPELINE);
            final List<IndexFieldDescriptor> selectedFields = preserveActiveFields
                    ? active.payload().fields()
                    : fields;
            final IndexLocalConfigPayload nextPayload;
            try {
                final List<IndexPipelineSnapshotRecord> snapshots =
                        materializeSnapshotRecords(templateRefs, pipelineSnapshotMaterializer);
                validateFieldSnapshotRefs(selectedFields, snapshots);
                nextPayload = new IndexLocalConfigPayload(
                        active.payload().state(),
                        active.payload().offlineReason(),
                        active.payload().ownerSubjectId(),
                        active.payload().productProfile(),
                        active.payload().retentionProfile(),
                        active.payload().dynamizationProfile(),
                        active.payload().termHashBinding(),
                        active.payload().kernelFeatures(),
                        active.payload().auditPolicy(),
                        active.payload().capabilities(),
                        snapshots,
                        selectedFields,
                        active.payload().createOffline(),
                        active.payload().riskAccepted(),
                        active.payload().idleOpenHandleHardTimeoutMillis(),
                        active.payload().autoStart(),
                        IndexLocalConfigPayload.CONFIG_FINGERPRINT_PLACEHOLDER);
                rejectKernelCompatibilityChange(active.payload(), nextPayload, context.session(), indexId);
            } catch (final IndexLifecycleException | IllegalArgumentException exception) {
                emitValidationFailure(context.session(), indexId, "PIPELINE_VALIDATION_FAILED");
                throw exception;
            }
            final IndexLocalConfig stored = publishMutation(
                    new IndexLocalConfig(active.indexId(), active.sequence(), nextPayload),
                    loaded.catalogRecord(),
                    context.session(),
                    IndexLifecycleOperation.PIPELINE_CONFIG_CHANGE,
                    Map.of("snapshotCount", Integer.toString(nextPayload.pipelineSnapshots().size())));
            emitAfterCommit(context.session(), indexId, IndexLifecycleOperation.PIPELINE_CONFIG_CHANGE, "PIPELINE_CHANGED", Map.of(
                    "configFingerprint", stored.payload().configFingerprint()));
            return stored;
        }
    }

    IndexLocalConfig configureAutoStart(
            final String indexId,
            final boolean autoStart,
            final IndexOperationContext context,
            final IndexAutoStartQuotaPolicy quotaPolicy) {
        final IndexAutoStartQuotaPolicy policy = Objects.requireNonNull(quotaPolicy, "quotaPolicy");
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            final ConsistentIndex loaded = loadForMutation(indexId, context, IndexOperation.INDEX_CONFIGURE_AUTOSTART);
            final IndexLocalConfig active = loaded.config();
            authorize(active, context, IndexOperation.INDEX_CONFIGURE_AUTOSTART);
            if (autoStart) {
                requireAutoStartQuota(active.payload().ownerSubjectId(), policy, active.indexId());
            }
            if (active.payload().autoStart() == autoStart) {
                emitAfterCommit(
                        context.session(),
                        indexId,
                        IndexLifecycleOperation.AUTOSTART_CONFIG_CHANGE,
                        "AUTOSTART_UNCHANGED",
                        Map.of("autoStart", Boolean.toString(autoStart)));
                return active;
            }
            final IndexLocalConfig proposed = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withAutoStart(autoStart));
            final IndexLocalConfig stored = publishMutation(
                    proposed,
                    loaded.catalogRecord(),
                    context.session(),
                    IndexLifecycleOperation.AUTOSTART_CONFIG_CHANGE,
                    Map.of("autoStart", Boolean.toString(autoStart)));
            emitAfterCommit(
                    context.session(),
                    indexId,
                    IndexLifecycleOperation.AUTOSTART_CONFIG_CHANGE,
                    autoStart ? "AUTOSTART_ENABLED" : "AUTOSTART_DISABLED",
                    Map.of("autoStart", Boolean.toString(autoStart)));
            return stored;
        }
    }

    IndexAutoStartReport autoStartConfiguredIndexes(
            final IndexOperationContext context,
            final IndexAutoStartQuotaPolicy quotaPolicy) {
        final IndexAutoStartQuotaPolicy policy = Objects.requireNonNull(quotaPolicy, "quotaPolicy");
        final IndexAutoStartReport.Builder report = IndexAutoStartReport.builder();
        final HashMap<String, Integer> openedByOwner = new HashMap<>();
        int openedGlobally = 0;
        for (final CatalogIndexRecord catalogRecord : catalogRegistry.initializeAndListIndexes()) {
            IndexLocalConfig active = null;
            try {
                active = loadConsistent(catalogRecord.indexId());
                if (!active.payload().autoStart()) {
                    report.record(decision(active, IndexAutoStartStatus.SKIPPED_DISABLED, "AUTOSTART_DISABLED"));
                    continue;
                }
                if (active.payload().state() == CatalogIndexState.OFFLINE
                        || active.payload().state() == CatalogIndexState.ARCHIVED) {
                    report.record(decision(active, IndexAutoStartStatus.SKIPPED_OFFLINE, "INDEX_NOT_STARTABLE"));
                    continue;
                }
                if (openedGlobally >= policy.maxAutoStartedIndexes()) {
                    report.record(decision(active, IndexAutoStartStatus.SKIPPED_BY_QUOTA, "GLOBAL_AUTOSTART_QUOTA"));
                    continue;
                }
                final int ownerOpened = openedByOwner.getOrDefault(active.payload().ownerSubjectId(), Integer.valueOf(0));
                if (ownerOpened >= policy.maxAutoStartedOwnedIndexesPerSubject()) {
                    report.record(decision(active, IndexAutoStartStatus.SKIPPED_BY_QUOTA, "OWNER_AUTOSTART_QUOTA"));
                    continue;
                }
                authorize(active, context, IndexOperation.INDEX_OPEN);
                openDuringStartup(active, catalogRecord, context);
                openedGlobally++;
                openedByOwner.put(active.payload().ownerSubjectId(), Integer.valueOf(ownerOpened + 1));
                report.record(decision(active, IndexAutoStartStatus.OPENED, "OPENED"));
            } catch (final IndexLifecycleException exception) {
                report.record(autoStartFailure(catalogRecord, active, exception));
            } catch (final UncheckedIOException | IllegalArgumentException | IllegalStateException | SecurityException exception) {
                report.record(autoStartFailure(catalogRecord, active, exception));
            }
        }
        return report.build();
    }

    void preauthorizeIndexPipelineConfiguration(
            final String indexId,
            final IndexOperationContext context) {
        final CatalogIndexRecord catalogRecord = catalogRegistry.requireIndex(indexId);
        authorizeCatalogRecord(catalogRecord, context, IndexOperation.INDEX_CONFIGURE_PIPELINE);
    }

    IndexLocalConfig getIndex(final String indexId, final IndexOperationContext context) {
        final CatalogIndexRecord catalogRecord = catalogRegistry.requireIndex(indexId);
        if (catalogRecord.security().authorization().conflictPolicy().enabled()) {
            emit(context.session(), indexId, lifecycleOperation(IndexOperation.INDEX_READ_METADATA),
                    "DENY", "AUTHORIZATION_DENIED", Map.of());
            throw new IndexLifecycleException("Index operation is not authorized.");
        }
        authorizeCatalogRecord(catalogRecord, context, IndexOperation.INDEX_READ_METADATA);
        final IndexLocalConfig active = loadConsistent(indexId);
        return active;
    }

    List<IndexVisibilitySummary> listIndexes(final IndexOperationContext context) {
        final ArrayList<IndexVisibilitySummary> result = new ArrayList<>();
        for (final CatalogIndexRecord index : catalogRegistry.initializeAndListIndexes()) {
            if (index.security().authorization().conflictPolicy().enabled()) {
                continue;
            }
            if (!isCatalogAuthorized(index, context, IndexOperation.INDEX_READ_METADATA)) {
                continue;
            }
            try {
                final IndexLocalConfig config = loadConsistent(index.indexId());
                result.add(new IndexVisibilitySummary(
                        config,
                        isCatalogSearchAuthorized(index, context) && handles.isOpen(index.indexId())));
            } catch (final IndexLifecycleException | UncheckedIOException | IllegalArgumentException exception) {
                emitValidationFailure(context.session(), index.indexId(), "INDEX_METADATA_UNAVAILABLE");
                throw new IndexLifecycleException("Authorized index metadata is unavailable.", exception);
            }
        }
        return List.copyOf(result);
    }

    record IndexVisibilitySummary(IndexLocalConfig config, boolean maySearch) {
    }

    List<IndexAuditWarning> auditWarnings() {
        auditWarningsLock.lock();
        try {
            return List.copyOf(auditWarnings);
        } finally {
            auditWarningsLock.unlock();
        }
    }

    boolean isOpen(final String indexId) {
        return handles.isOpen(indexId);
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    boolean isIndexDiagnosticsAuthorized(
            final String indexId,
            final IndexOperationContext context) {
        try {
            final String validatedIndexId = IndexValidation.validateIndexId(indexId);
            final CatalogIndexRecord catalogRecord = catalogRegistry.requireIndex(validatedIndexId);
            requirePhysicalPermit(catalogRecord, context);
            final AuthorizationDecision decision = authorizationDecision(
                    catalogRecord,
                    context,
                    IndexOperation.INDEX_READ_DIAGNOSTICS);
            return decision.outcome() == AuthorizationOutcome.ALLOW;
        } catch (final RuntimeException exception) {
            return false;
        }
    }

    IndexMutationAccess documentMutationAccess() {
        return new IndexMutationAccess(store, catalogRegistry, handles, clock);
    }

    IndexSearchAccess searchAccess() {
        return new IndexSearchAccess(store, catalogRegistry, handles, clock);
    }

    void replaceRuntimeHandleForTest(final String indexId, final IndexRuntimeHandle handle) {
        final IndexRuntimeHandle previous = handles.remove(indexId);
        if (previous != null) {
            previous.close();
        }
        handles.register(indexId, handle, clock.instant());
    }

    List<String> listOpen() {
        return handles.listOpen();
    }

    private IndexLocalConfig buildInitialConfig(final IndexCreateDescriptor descriptor, final boolean publishMode) {
        validateProfileAndCapabilities(descriptor);
        final ArrayList<IndexPipelineSnapshotRecord> snapshots = new ArrayList<>(descriptor.pipelineSnapshots().size());
        int snapshotOrdinal = 1;
        for (final PipelineSnapshotDescriptor snapshot : descriptor.pipelineSnapshots()) {
            snapshots.add(IndexPipelineSnapshotRecord.from("pipe-" + snapshotOrdinal, snapshot));
            snapshotOrdinal++;
        }
        validateFieldSnapshotRefs(descriptor.fields(), snapshots);
        final ResidentFeatureSet featureSet = ResidentTankerKernel.featureSet();
        if (!featureSet.emptyPersistentOpenSupported()) {
            throw new IndexLifecycleException("Kernel public API does not support empty persistent open.");
        }
        validateKernelCapabilities(descriptor, featureSet);
        final CatalogIndexState state;
        final CatalogOfflineReason offlineReason;
        if (requiresUnsupportedProtectedDerivation(descriptor)) {
            if (!descriptor.createOffline()) {
                throw new IndexLifecycleException("Selected profile requires unavailable protected term derivation.");
            }
            state = CatalogIndexState.OFFLINE;
            offlineReason = CatalogOfflineReason.KERNEL_API_GAP;
        } else if (descriptor.ownerUnassigned()) {
            state = CatalogIndexState.OFFLINE;
            offlineReason = CatalogOfflineReason.OWNER_UNASSIGNED;
        } else {
            state = CatalogIndexState.CLOSED;
            offlineReason = null;
        }
        final IndexTermHashBinding termHashBinding = IndexTermHashBinding.from(
                Fnv1aTermHashFunction.compatibilityDescriptor());
        final IndexLocalConfigPayload payload = new IndexLocalConfigPayload(
                state,
                offlineReason,
                descriptor.ownerSubjectId(),
                descriptor.productProfile(),
                descriptor.retentionProfile(),
                descriptor.dynamizationProfile(),
                termHashBinding,
                IndexKernelFeatureSummary.from(featureSet),
                descriptor.auditPolicy(),
                descriptor.capabilities(),
                snapshots,
                descriptor.fields(),
                descriptor.createOffline(),
                descriptor.riskAccepted(),
                IndexRuntimeIdlePolicy.UNSET_PER_INDEX_TIMEOUT_MILLIS,
                false,
                IndexLocalConfigPayload.CONFIG_FINGERPRINT_PLACEHOLDER);
        if (publishMode) {
            emitValidationMarker(descriptor);
        }
        return new IndexLocalConfig(descriptor.indexId(), 0L, payload);
    }

    private IndexLocalConfig completeInterruptedCreate(
            final IndexCreateDescriptor descriptor,
            final SubjectSession session) {
        final IndexLocalConfig active = store.load(descriptor.indexId());
        final IndexLocalConfig expected = store.withFingerprint(buildInitialConfig(descriptor, false));
        if (!active.payload().configFingerprint().equals(expected.payload().configFingerprint())
                || active.payload().state() != expected.payload().state()
                || active.payload().offlineReason() != expected.payload().offlineReason()) {
            throw new IndexLifecycleException("Interrupted index create state does not match the submitted descriptor.");
        }
        emitPrecommit(session, descriptor.indexId(), IndexLifecycleOperation.CREATE, Map.of(
                "state", active.payload().state().name(),
                "recovery", "catalog"));
        catalogRegistry.upsert(catalogRecord(active, descriptor.displayName(), descriptor.securityDescriptor()));
        emitAfterCommit(session, descriptor.indexId(), IndexLifecycleOperation.CREATE, "CREATE_RECOVERED", Map.of(
                "configFingerprint", active.payload().configFingerprint()));
        return active;
    }

    private void initializeEmptyKernel(final IndexLocalConfig config) {
        try (IndexRuntimeHandle kernel = openKernel(config)) {
            Objects.requireNonNull(kernel, "kernel");
            // Opening a missing persistent directory through public API initializes generation 0.
        }
    }

    private IndexRuntimeHandle openKernel(final IndexLocalConfig config) {
        try {
            java.nio.file.Files.createDirectories(kernelDirectory(config));
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to create kernel index directory.", exception);
        }
        try {
            return new ResidentIndexRuntimeHandle(ResidentTankerKernel.openPersistent(kernelDirectory(config), options(config)));
        } catch (final ResidentPersistentOpenException exception) {
            throw new IndexLifecycleException("Kernel public open failed for index.", exception);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Kernel public open failed for index.", exception);
        }
    }

    private void requirePublishedKernel(final IndexLocalConfig config) {
        final Path directory = kernelDirectory(config);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(directory.resolve("CURRENT"), LinkOption.NOFOLLOW_LINKS)) {
            throw new IndexLifecycleException("Published kernel state is unavailable for persisted OPEN index.");
        }
    }

    private ResidentPersistentOpenOptions options(final IndexLocalConfig config) {
        if (!config.payload().termHashBinding().matches(Fnv1aTermHashFunction.compatibilityDescriptor())) {
            throw new IndexLifecycleException("Index term-hash compatibility binding is unsupported.");
        }
        final StaticFieldProjectionPlan projectionPlan = projectionPlan(config.payload());
        final SchemaSnapshot schemaSnapshot = schemaSnapshot(config.payload());
        return ResidentPersistentOpenOptions.defaults(
                projectionPlan,
                new Fnv1aTermHashFunction(),
                DEFAULT_INGEST_PROFILE,
                DEFAULT_BARREL_CONFIG,
                schemaSnapshot,
                compatibilityMetadata(config.payload()),
                resolverProfile(config.payload()));
    }

    private ResidentPersistentCompatibilityMetadata compatibilityMetadata(final IndexLocalConfigPayload payload) {
        if (!payload.termHashBinding().matches(Fnv1aTermHashFunction.compatibilityDescriptor())) {
            throw new IndexLifecycleException("Index term-hash compatibility binding is unsupported.");
        }
        return ResidentPersistentOpenOptions.derivedDefaults(
                projectionPlan(payload),
                new Fnv1aTermHashFunction(),
                DEFAULT_INGEST_PROFILE,
                DEFAULT_BARREL_CONFIG,
                schemaSnapshot(payload),
                Fnv1aTermHashFunction.compatibilityDescriptor(),
                DEFAULT_FIELD_PROJECTION_FINGERPRINT).compatibilityMetadata();
    }

    private static DocumentMutationResolverProfile resolverProfile(final IndexLocalConfigPayload payload) {
        if (!payload.capabilities().contains(IndexCapability.DELETE_BY_KEY)
                && !payload.capabilities().contains(IndexCapability.DOCUMENT_KEY_REQUIRED)) {
            return ResidentPersistentOpenOptions.defaultResolverProfile();
        }
        return DocumentMutationResolverProfile.barrelLocalIndexWithExactKeywordFallback(
                DocumentIdentityPolicy.of(
                        payload.documentKeyPolicyId(),
                        DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                        DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK),
                new DocumentMutationExactKeywordFallback(0, true),
                1024);
    }

    private void rejectKernelCompatibilityChange(
            final IndexLocalConfigPayload active,
            final IndexLocalConfigPayload next,
            final SubjectSession session,
            final String indexId) {
        if (!compatibilityMetadata(active).equals(compatibilityMetadata(next))) {
            emitValidationFailure(session, indexId, "PIPELINE_REQUIRES_REINDEX");
            throw new IndexLifecycleException("Pipeline update changes resident kernel compatibility.");
        }
    }

    private StaticFieldProjectionPlan projectionPlan(final IndexLocalConfigPayload payload) {
        final ArrayList<FieldProjection> projections = new ArrayList<>(payload.fields().size());
        for (final IndexFieldDescriptor field : payload.fields()) {
            final IndexPipelineSnapshotRecord snapshot =
                    snapshotFor(field.pipelineSnapshotRef(), payload.pipelineSnapshots());
            projections.add(new FieldProjection(
                    field.fieldName(),
                    field.fieldId(),
                    analyzerId(snapshot),
                    0,
                    AcceptAllTokenAdmissionPolicy.INSTANCE,
                    variantProducer(snapshot)));
        }
        return new StaticFieldProjectionPlan(projections);
    }

    private SchemaSnapshot schemaSnapshot(final IndexLocalConfigPayload payload) {
        final ArrayList<FieldDefinition> fields = new ArrayList<>(payload.fields().size());
        for (final IndexFieldDescriptor field : payload.fields()) {
            fields.add(new FieldDefinition(
                    new FieldId(field.fieldId()),
                    field.fieldName(),
                    analyzerIdFor(field.pipelineSnapshotRef(), payload.pipelineSnapshots()),
                    kernelCapabilities(field.capabilities())));
        }
        return new SchemaSnapshot(1L, fields, List.of(), analyzerProfiles(payload));
    }

    private static List<AnalyzerProfileDescriptor> analyzerProfiles(final IndexLocalConfigPayload payload) {
        final List<IndexPipelineSnapshotRecord> snapshots = payload.pipelineSnapshots();
        final ArrayList<AnalyzerProfileDescriptor> profiles = new ArrayList<>(snapshots.size());
        for (final IndexPipelineSnapshotRecord snapshot : snapshots) {
            profiles.add(snapshot.descriptor().analyzerProfileDescriptor());
        }
        return List.copyOf(profiles);
    }

    private static LexicalVariantProducer variantProducer(final IndexPipelineSnapshotRecord snapshot) {
        if (snapshot.descriptor().tokenFilterComponentIds().contains("lowercase")) {
            return LowercaseVariantProducer.INSTANCE;
        }
        return IdentityVariantProducer.INSTANCE;
    }

    private static List<FieldCapability> kernelCapabilities(final Set<IndexCapability> capabilities) {
        final ArrayList<FieldCapability> result = new ArrayList<>();
        if (capabilities.contains(IndexCapability.EXACT_SEARCH)) {
            result.add(FieldCapability.EXACT_TERM_SEARCH);
        }
        if (capabilities.contains(IndexCapability.FULL_TEXT_SEARCH)) {
            result.add(FieldCapability.FULL_TEXT_SEARCH);
        }
        if (capabilities.contains(IndexCapability.PREFIX_SEARCH)) {
            result.add(FieldCapability.PREFIX_SEARCH);
        }
        if (capabilities.contains(IndexCapability.STORE_METADATA)) {
            result.add(FieldCapability.STORED_FIELD);
        }
        if (capabilities.contains(IndexCapability.RESULT_MATERIALIZATION)) {
            result.add(FieldCapability.DOC_VALUES);
        }
        return List.copyOf(result);
    }

    private static List<IndexPipelineSnapshotRecord> materializeSnapshotRecords(
            final List<PipelineTemplateRef> templateRefs,
            final IndexPipelineSnapshotMaterializer materializer) {
        Objects.requireNonNull(templateRefs, "templateRefs");
        Objects.requireNonNull(materializer, "materializer");
        if (templateRefs.isEmpty() || templateRefs.size() > IndexValidation.MAX_PIPELINE_SNAPSHOT_COUNT) {
            throw new IndexLifecycleException("pipeline template reference count is outside supported bounds.");
        }
        final ArrayList<IndexPipelineSnapshotRecord> snapshots = new ArrayList<>(templateRefs.size());
        int snapshotOrdinal = 1;
        for (final PipelineTemplateRef reference : templateRefs) {
            final PipelineSnapshotDescriptor snapshot = materializer.materialize(reference);
            snapshots.add(IndexPipelineSnapshotRecord.from("pipe-" + snapshotOrdinal, snapshot));
            snapshotOrdinal++;
        }
        return List.copyOf(snapshots);
    }

    private static AnalyzerId analyzerIdFor(
            final String snapshotId,
            final List<IndexPipelineSnapshotRecord> snapshots) {
        return analyzerId(snapshotFor(snapshotId, snapshots));
    }

    private static IndexPipelineSnapshotRecord snapshotFor(
            final String snapshotId,
            final List<IndexPipelineSnapshotRecord> snapshots) {
        for (final IndexPipelineSnapshotRecord snapshot : snapshots) {
            if (snapshot.snapshotId().equals(snapshotId)) {
                return snapshot;
            }
        }
        throw new IndexLifecycleException("Pipeline snapshot is missing.");
    }

    private static AnalyzerId analyzerId(final IndexPipelineSnapshotRecord snapshot) {
        return AnalyzerId.fromDigest(hexDigest(snapshot.analyzerId()));
    }

    private static byte[] hexDigest(final String value) {
        final String validated = IndexValidation.validateReference(value, "analyzerId");
        if (!validated.startsWith("sha256:") || validated.length() != 71) {
            throw new IndexLifecycleException("Analyzer id must be a sha256 fingerprint.");
        }
        final byte[] bytes = new byte[32];
        for (int index = 0; index < bytes.length; index++) {
            final int high = hex(validated.charAt(7 + index * 2));
            final int low = hex(validated.charAt(8 + index * 2));
            bytes[index] = (byte) ((high << 4) | low);
        }
        return bytes;
    }

    private static int hex(final char character) {
        if (character >= '0' && character <= '9') {
            return character - '0';
        }
        if (character >= 'a' && character <= 'f') {
            return 10 + character - 'a';
        }
        throw new IndexLifecycleException("Analyzer id contains non-hex character.");
    }

    private Path kernelDirectory(final IndexLocalConfig config) {
        return store.indexDirectory(config.indexId()).resolve("kernel").normalize();
    }

    private ConsistentIndex loadForMutation(
            final String indexId,
            final IndexOperationContext context,
            final IndexOperation requestedOperation) {
        try {
            requirePhysicalPermit(catalogRegistry.requireIndex(indexId), context);
        } catch (final ServerCatalogFormatException exception) {
            throw new IndexLifecycleException("Index is unavailable.", exception);
        }
        final IndexLocalConfig config = store.load(indexId);
        final CatalogIndexRecord catalogRecord = catalogRegistry.requireIndex(config.indexId());
        if (catalogMatchesConfig(catalogRecord, config)) {
            return new ConsistentIndex(config, catalogRecord);
        }
        authorizeCatalogRecord(catalogRecord, context, requestedOperation);
        emitPrecommit(context.session(), config.indexId(), IndexLifecycleOperation.CONFIG_CHANGE, Map.of(
                "repair", "catalogReplay",
                "requestedOperation", requestedOperation.name(),
                "state", config.payload().state().name(),
                "configFingerprint", config.payload().configFingerprint()));
        final CatalogIndexRecord repaired = catalogRecord(config, catalogRecord);
        final CatalogIndexRecord storedRepair = catalogRegistry.upsert(repaired);
        emitAfterCommit(context.session(), config.indexId(), IndexLifecycleOperation.CONFIG_CHANGE, "CATALOG_REPLAYED",
                Map.of("requestedOperation", requestedOperation.name()));
        return new ConsistentIndex(config, storedRepair);
    }

    private IndexLocalConfig loadConsistent(final String indexId) {
        final IndexLocalConfig config = store.load(indexId);
        final CatalogIndexRecord catalogRecord = catalogRegistry.requireIndex(config.indexId());
        if (catalogMatchesConfig(catalogRecord, config)) {
            return config;
        }
        throw new IndexLifecycleException("Catalog and index-local configuration differ.");
    }

    private static boolean catalogMatchesConfig(
            final CatalogIndexRecord catalogRecord,
            final IndexLocalConfig config) {
        return catalogRecord.configFingerprint().equals(config.payload().configFingerprint())
                && catalogRecord.state() == config.payload().state()
                && catalogRecord.ownerSubjectId().equals(config.payload().ownerSubjectId())
                && catalogRecord.offlineReason() == config.payload().offlineReason()
                && catalogRecord.termHashDerivation().derivationId().equals(termHashRef(config.payload()).derivationId())
                && catalogRecord.termHashDerivation().derivationKind().equals(termHashRef(config.payload()).derivationKind());
    }

    private void authorize(
            final IndexLocalConfig config,
            final IndexOperationContext context,
            final IndexOperation operation) {
        final CatalogIndexRecord current = catalogRecord(config, catalogRegistry.requireIndex(config.indexId()));
        requirePhysicalPermit(current, context);
        final AuthorizationDecision decision = authorizationDecision(current, context, operation);
        if (decision.outcome() != AuthorizationOutcome.ALLOW) {
            emit(
                    context.session(),
                    config.indexId(),
                    lifecycleOperation(operation),
                    "DENY",
                    "AUTHORIZATION_DENIED",
                    Map.of("authorizationReason", decision.reasonCode().name()));
            throw new PhysicalIndexAccessDeniedException();
        }
    }

    private void authorizeCatalogRecord(
            final CatalogIndexRecord catalogRecord,
            final IndexOperationContext context,
            final IndexOperation operation) {
        final AuthorizationDecision decision = authorizationDecision(catalogRecord, context, operation);
        if (decision.outcome() != AuthorizationOutcome.ALLOW) {
            emit(
                    context.session(),
                    catalogRecord.indexId(),
                    lifecycleOperation(operation),
                    "DENY",
                    "AUTHORIZATION_DENIED",
                    Map.of("authorizationReason", decision.reasonCode().name()));
            throw new PhysicalIndexAccessDeniedException();
        }
    }

    private void requirePhysicalPermit(
            final CatalogIndexRecord record,
            final IndexOperationContext context) {
        if (context.physicalExecutionPermit() != null
                && !context.physicalExecutionPermit().validFor(record, context.session(), clock.instant())
                || context.physicalExecutionPermit() == null
                    && record.security().authorization().conflictPolicy().enabled()) {
            throw new PhysicalIndexAccessDeniedException();
        }
    }

    private boolean isCatalogAuthorized(
            final CatalogIndexRecord catalogRecord,
            final IndexOperationContext context,
            final IndexOperation operation) {
        final AuthorizationDecision decision = authorizationDecision(catalogRecord, context, operation);
        if (decision.outcome() == AuthorizationOutcome.ALLOW) {
            return true;
        }
        emit(
                context.session(),
                catalogRecord.indexId(),
                lifecycleOperation(operation),
                "DENY",
                "AUTHORIZATION_DENIED",
                Map.of("authorizationReason", decision.reasonCode().name()));
        return false;
    }

    private boolean isCatalogSearchAuthorized(
            final CatalogIndexRecord catalogRecord,
            final IndexOperationContext context) {
        final AuthorizationDecision decision = authorizationDecision(catalogRecord, context, IndexOperation.INDEX_SEARCH);
        return decision.outcome() == AuthorizationOutcome.ALLOW;
    }

    private AuthorizationDecision authorizationDecision(
            final CatalogIndexRecord catalogRecord,
            final IndexOperationContext context,
            final IndexOperation operation) {
        return authorizationService.authorize(new AuthorizationRequest(
                context.session(),
                context.identitySnapshot(),
                catalogRecord,
                operation,
                context.requestedAt(),
                context.authenticationContext(),
                null,
                null,
                true,
                true,
                "t10-lifecycle",
                context.conflictContext(),
                "req-t10"));
    }

    private static IndexLifecycleOperation lifecycleOperation(final IndexOperation operation) {
        return switch (operation) {
            case INDEX_OPEN -> IndexLifecycleOperation.OPEN;
            case INDEX_CLOSE -> IndexLifecycleOperation.CLOSE;
            case INDEX_ARCHIVE -> IndexLifecycleOperation.ARCHIVE;
            case INDEX_DELETE_INDEX -> IndexLifecycleOperation.LOGICAL_DELETE;
            case INDEX_RESTORE -> IndexLifecycleOperation.RESTORE;
            case INDEX_CONFIGURE_PIPELINE -> IndexLifecycleOperation.PIPELINE_CONFIG_CHANGE;
            case INDEX_CONFIGURE_AUTOSTART -> IndexLifecycleOperation.AUTOSTART_CONFIG_CHANGE;
            case INDEX_CONFIGURE_SECURITY -> IndexLifecycleOperation.CONFIG_CHANGE;
            default -> IndexLifecycleOperation.CONFIG_CHANGE;
        };
    }

    private void openDuringStartup(
            final IndexLocalConfig loaded,
            final CatalogIndexRecord activeCatalog,
            final IndexOperationContext context) {
        try (IndexConfigLock lock = store.acquireLock(loaded.indexId())) {
            Objects.requireNonNull(lock, "lock");
            final IndexLocalConfig active = loadConsistent(loaded.indexId());
            if (handles.isOpen(active.indexId())) {
                handles.markUsed(active.indexId(), clock.instant());
                emitAfterCommit(
                        context.session(),
                        active.indexId(),
                        IndexLifecycleOperation.AUTOSTART_OPEN,
                        "ALREADY_OPEN_REUSED",
                        Map.of());
                return;
            }
            if (active.payload().state() != CatalogIndexState.CLOSED
                    && active.payload().state() != CatalogIndexState.OPEN) {
                throw new IndexLifecycleException("Auto-start requires CLOSED or OPEN index state.");
            }
            if (active.payload().state() == CatalogIndexState.OPEN) {
                requirePublishedKernel(active);
            }
            IndexRuntimeHandle opened = null;
            boolean registered = false;
            try {
                opened = openKernel(active);
                handles.register(active.indexId(), opened, clock.instant());
                registered = true;
                if (active.payload().state() == CatalogIndexState.CLOSED) {
                    final IndexLocalConfig proposed = new IndexLocalConfig(
                            active.indexId(),
                            active.sequence(),
                            active.payload().withState(CatalogIndexState.OPEN, null));
                    publishMutation(
                            proposed,
                            activeCatalog,
                            context.session(),
                            IndexLifecycleOperation.AUTOSTART_OPEN,
                            Map.of("autoStart", "true"));
                }
                emitAfterCommit(
                        context.session(),
                        active.indexId(),
                        IndexLifecycleOperation.AUTOSTART_OPEN,
                        "OPENED",
                        Map.of("autoStart", "true"));
            } catch (final UncheckedIOException
                    | IllegalArgumentException
                    | IllegalStateException
                    | SecurityException exception) {
                if (registered) {
                    closeHandleBestEffort(active.indexId(), exception);
                } else if (opened != null) {
                    closeBestEffort(opened, exception);
                }
                throw exception;
            }
        }
    }

    private void requireOwnedIndexQuota(
            final String ownerSubjectId,
            final IndexAutoStartQuotaPolicy quotaPolicy,
            final String excludedIndexId) {
        final String owner = IndexValidation.validateReference(ownerSubjectId, "ownerSubjectId");
        int owned = 0;
        for (final CatalogIndexRecord record : catalogRegistry.initializeAndListIndexes()) {
            if (record.ownerSubjectId().equals(owner)
                    && (excludedIndexId == null || !record.indexId().equals(excludedIndexId))) {
                owned++;
            }
        }
        if (owned >= quotaPolicy.maxOwnedIndexesPerSubject()) {
            throw new IndexLifecycleException("Per-subject owned-index quota is exhausted.");
        }
    }

    private void requireAutoStartQuota(
            final String ownerSubjectId,
            final IndexAutoStartQuotaPolicy quotaPolicy,
            final String excludedIndexId) {
        final String owner = IndexValidation.validateReference(ownerSubjectId, "ownerSubjectId");
        int globalAutoStart = 0;
        int ownerAutoStart = 0;
        for (final CatalogIndexRecord record : catalogRegistry.initializeAndListIndexes()) {
            if (excludedIndexId != null && excludedIndexId.equals(record.indexId())) {
                continue;
            }
            final IndexLocalConfig config = loadConsistent(record.indexId());
            if (config.payload().autoStart()) {
                globalAutoStart++;
                if (config.payload().ownerSubjectId().equals(owner)) {
                    ownerAutoStart++;
                }
            }
        }
        if (globalAutoStart >= quotaPolicy.maxAutoStartedIndexes()) {
            throw new IndexLifecycleException("Global auto-start quota is exhausted.");
        }
        if (ownerAutoStart >= quotaPolicy.maxAutoStartedOwnedIndexesPerSubject()) {
            throw new IndexLifecycleException("Per-subject auto-start quota is exhausted.");
        }
    }

    private static IndexAutoStartDecision decision(
            final IndexLocalConfig config,
            final IndexAutoStartStatus status,
            final String reason) {
        return new IndexAutoStartDecision(config.indexId(), config.payload().ownerSubjectId(), status, reason);
    }

    private static IndexAutoStartDecision autoStartFailure(
            final CatalogIndexRecord catalogRecord,
            final IndexLocalConfig config,
            final RuntimeException exception) {
        final String owner = config == null ? catalogRecord.ownerSubjectId() : config.payload().ownerSubjectId();
        final String message = exception.getMessage() == null ? "" : exception.getMessage();
        final IndexAutoStartStatus status;
        final String reason;
        if (message.contains("authorized")) {
            status = IndexAutoStartStatus.FAILED_AUTHORIZATION_POLICY;
            reason = "AUTHORIZATION_POLICY";
        } else if (message.contains("key") || message.contains("term-hash") || message.contains("provider")) {
            status = IndexAutoStartStatus.FAILED_KEY_PROVIDER;
            reason = "KEY_PROVIDER";
        } else if (config == null || message.contains("configuration") || message.contains("Catalog")) {
            status = IndexAutoStartStatus.FAILED_CONFIG;
            reason = "CONFIG";
        } else {
            status = IndexAutoStartStatus.FAILED_OPEN;
            reason = "OPEN";
        }
        return new IndexAutoStartDecision(catalogRecord.indexId(), owner, status, reason);
    }

    private CatalogIndexRecord catalogRecord(
            final IndexLocalConfig config,
            final String displayName,
            final CatalogSecurityDescriptor security) {
        return new CatalogIndexRecord(
                config.indexId(),
                displayName,
                "indexes/" + config.indexId(),
                config.payload().ownerSubjectId(),
                config.payload().state(),
                config.payload().offlineReason(),
                config.payload().configFingerprint(),
                security,
                termHashRef(config.payload()),
                new CatalogProfileRefs(
                        config.payload().auditPolicy().auditLifecycle() ? "AUDIT_LIFECYCLE" : "AUDIT_DISABLED",
                        "STANDARD",
                        config.payload().retentionProfile().name()),
                pipelineRefIds(config.payload().pipelineSnapshots()));
    }

    private CatalogIndexRecord catalogRecord(final IndexLocalConfig config, final CatalogIndexRecord active) {
        final CatalogIndexRecord proposed = catalogRecord(config, active.displayName(), active.security());
        return new CatalogIndexRecord(proposed.indexId(), proposed.displayName(),
                proposed.relativeStoragePath(), proposed.ownerSubjectId(), proposed.state(),
                proposed.offlineReason(), proposed.configFingerprint(), proposed.security(),
                proposed.termHashDerivation(), proposed.profileRefs(), proposed.pipelineRefs(),
                active.incarnationId());
    }

    private static CatalogTermHashDerivationRef termHashRef(final IndexLocalConfigPayload payload) {
        final IndexTermHashBinding binding = payload.termHashBinding();
        return new CatalogTermHashDerivationRef(
                binding.functionId(),
                "DEFAULT_UNKEYED",
                binding.functionVersion(),
                "GLOBAL",
                null,
                false);
    }

    private static List<String> pipelineRefIds(final List<IndexPipelineSnapshotRecord> snapshots) {
        final ArrayList<String> ids = new ArrayList<>(snapshots.size());
        for (final IndexPipelineSnapshotRecord snapshot : snapshots) {
            ids.add(snapshot.sourceTemplateId());
        }
        return List.copyOf(ids);
    }

    private static void requireCreatePermission(final SubjectSession session) {
        final Set<IdentityPermission> permissions = session.identityPermissions();
        if (!permissions.contains(IdentityPermission.INDEX_CREATE)
                && !permissions.contains(IdentityPermission.SERVER_ADMIN)
                && !permissions.contains(IdentityPermission.SECURITY_ADMIN)) {
            throw new IndexLifecycleException("Subject is not authorized to create indexes.");
        }
    }

    private static boolean ownerCompatible(final String ownerSubjectId, final IndexOperationContext context) {
        final IdentitySubjectRecord subject = context.identitySnapshot().subject(ownerSubjectId);
        return subject != null && subject.enabled();
    }

    private void requireEnabledOwner(
            final String indexId,
            final String ownerSubjectId,
            final IndexOperationContext context) {
        if (!ownerCompatible(ownerSubjectId, context)) {
            emitValidationFailure(context.session(), indexId, "OWNER_TARGET_UNAVAILABLE");
            throw new IndexLifecycleException("Target owner is unavailable.");
        }
    }

    private static boolean requiresUnsupportedProtectedDerivation(final IndexCreateDescriptor descriptor) {
        return descriptor.productProfile() == IndexProductProfile.REGULATED_KEYED
                || descriptor.retentionProfile() == IndexRetentionProfile.REGULATED_KEYED_NO_PLAINTEXT
                || descriptor.retentionProfile() == IndexRetentionProfile.HIGH_ASSURANCE_NO_PLAINTEXT
                || descriptor.productProfile() == IndexProductProfile.HIGH_ASSURANCE;
    }

    private static boolean requiresUnsupportedProtectedDerivation(final IndexLocalConfigPayload payload) {
        return payload.productProfile() == IndexProductProfile.REGULATED_KEYED
                || payload.retentionProfile() == IndexRetentionProfile.REGULATED_KEYED_NO_PLAINTEXT
                || payload.retentionProfile() == IndexRetentionProfile.HIGH_ASSURANCE_NO_PLAINTEXT
                || payload.productProfile() == IndexProductProfile.HIGH_ASSURANCE;
    }

    private static void validateProfileAndCapabilities(final IndexCreateDescriptor descriptor) {
        if (descriptor.dynamizationProfile() != IndexDynamizationProfile.STANDARD
                && !ResidentTankerKernel.featureSet().publicDynamizationControlApiAvailable()) {
            throw new IndexLifecycleException("Selected dynamization profile requires unavailable public kernel controls.");
        }
        if (descriptor.capabilities().contains(IndexCapability.LOCAL_LEXICON)
                && !ResidentTankerKernel.featureSet().publicPersistentLexiconApiAvailable()) {
            throw new IndexLifecycleException("LOCAL_LEXICON requires unavailable public persistent lexicon API.");
        }
        final boolean noPlaintext = descriptor.retentionProfile() != IndexRetentionProfile.STANDARD;
        if (noPlaintext
                && descriptor.capabilities().contains(IndexCapability.PREFIX_SEARCH)
                && !descriptor.riskAccepted()) {
            throw new IndexLifecycleException("No-plaintext profile requires risk acceptance for prefix capability.");
        }
    }

    private static void validateKernelCapabilities(
            final IndexCreateDescriptor descriptor,
            final ResidentFeatureSet featureSet) {
        if (descriptor.capabilities().contains(IndexCapability.DELETE_BY_KEY)
                && !featureSet.deleteByDocumentKeySupported()) {
            throw new IndexLifecycleException("DELETE_BY_KEY requires unavailable public kernel support.");
        }
        if (descriptor.capabilities().contains(IndexCapability.DELETE_BY_QUERY)
                && !featureSet.deleteByQuerySupported()) {
            throw new IndexLifecycleException("DELETE_BY_QUERY requires unavailable public kernel support.");
        }
        if (descriptor.capabilities().contains(IndexCapability.PREFIX_SEARCH)
                && !featureSet.prefixQuerySupported()) {
            throw new IndexLifecycleException("PREFIX_SEARCH requires unavailable public kernel support.");
        }
    }

    private static void validateFieldSnapshotRefs(
            final List<IndexFieldDescriptor> fields,
            final List<IndexPipelineSnapshotRecord> snapshots) {
        new IndexLocalConfigPayload(
                CatalogIndexState.CLOSED,
                null,
                "validation-owner",
                IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD,
                IndexDynamizationProfile.STANDARD,
                IndexTermHashBinding.from(Fnv1aTermHashFunction.compatibilityDescriptor()),
                IndexKernelFeatureSummary.from(ResidentTankerKernel.featureSet()),
                IndexAuditPolicy.lifecycleOnly(),
                EnumSet.noneOf(IndexCapability.class),
                snapshots,
                fields,
                false,
                false,
                IndexRuntimeIdlePolicy.UNSET_PER_INDEX_TIMEOUT_MILLIS,
                false,
                IndexLocalConfigPayload.CONFIG_FINGERPRINT_PLACEHOLDER);
    }

    private void emitValidationMarker(final IndexCreateDescriptor descriptor) {
        emitSynthetic(
                descriptor.indexId(),
                IndexLifecycleOperation.CREATE_VALIDATE,
                "SUCCESS",
                "VALIDATED",
                Map.of("productProfile", descriptor.productProfile().name()));
    }

    private void emitPrecommit(
            final SubjectSession session,
            final String indexId,
            final IndexLifecycleOperation operation,
            final Map<String, String> payload) {
        emit(session, indexId, operation, "SUCCESS", "PRECOMMIT", payload);
    }

    private IndexLocalConfig publishMutation(
            final IndexLocalConfig proposed,
            final CatalogIndexRecord activeCatalog,
            final SubjectSession session,
            final IndexLifecycleOperation operation,
            final Map<String, String> payload) {
        final IndexLocalConfig fingerprinted = prepareMutation(proposed, session, operation, payload);
        return publishPreparedMutation(fingerprinted, activeCatalog);
    }

    private IndexLocalConfig prepareMutation(
            final IndexLocalConfig proposed,
            final SubjectSession session,
            final IndexLifecycleOperation operation,
            final Map<String, String> payload) {
        final IndexLocalConfig fingerprinted = store.withFingerprint(proposed);
        final LinkedHashMap<String, String> precommitPayload = new LinkedHashMap<>(precommitPayload(fingerprinted));
        precommitPayload.putAll(payload);
        emitPrecommit(session, proposed.indexId(), operation, precommitPayload);
        return fingerprinted;
    }

    private IndexLocalConfig publishPreparedMutation(
            final IndexLocalConfig fingerprinted,
            final CatalogIndexRecord activeCatalog) {
        catalogRegistry.upsert(catalogRecord(fingerprinted, activeCatalog));
        return store.store(fingerprinted);
    }

    private static Map<String, String> precommitPayload(final IndexLocalConfig config) {
        final HashMap<String, String> payload = new HashMap<>();
        payload.put("state", config.payload().state().name());
        payload.put("owner", config.payload().ownerSubjectId());
        payload.put("configFingerprint", config.payload().configFingerprint());
        if (config.payload().offlineReason() != null) {
            payload.put("offlineReason", config.payload().offlineReason().name());
        }
        return payload;
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private void emitAfterCommit(
            final SubjectSession session,
            final String indexId,
            final IndexLifecycleOperation operation,
            final String reasonCode,
            final Map<String, String> payload) {
        try {
            emit(session, indexId, operation, "SUCCESS", reasonCode, payload);
        } catch (final RuntimeException exception) {
            recordAuditWarning(session, indexId, operation, reasonCode, exception);
        }
    }

    private void emitValidationFailure(
            final SubjectSession session,
            final String indexId,
            final String reasonCode) {
        emit(session, indexId, IndexLifecycleOperation.VALIDATION_FAILED, "FAILURE", reasonCode, Map.of());
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private void emitFailureBestEffort(
            final SubjectSession session,
            final String indexId,
            final IndexLifecycleOperation operation,
            final String reasonCode) {
        try {
            emit(session, indexId, operation, "FAILURE", reasonCode, Map.of());
        } catch (final RuntimeException exception) {
            emitBestEffortFailureSuppressed(exception);
        }
    }

    private static void emitBestEffortFailureSuppressed(final RuntimeException exception) {
        Objects.requireNonNull(exception, "exception");
    }

    private void recordAuditWarning(
            final SubjectSession session,
            final String indexId,
            final IndexLifecycleOperation operation,
            final String reasonCode,
            final RuntimeException exception) {
        Objects.requireNonNull(exception, "exception");
        auditWarningsLock.lock();
        try {
            if (auditWarnings.size() == 128) {
                auditWarnings.remove(0);
            }
            auditWarnings.add(new IndexAuditWarning(
                    clock.instant(),
                    session.subjectId(),
                    indexId,
                    operation,
                    reasonCode,
                    "POSTCOMMIT_AUDIT_FAILED"));
        } finally {
            auditWarningsLock.unlock();
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private void markDeleteFailed(
            final IndexLocalConfig active,
            final CatalogIndexRecord catalogRecord,
            final IndexOperationContext context,
            final IndexDeletionReason reason) {
        try {
            final IndexLocalConfig failed = new IndexLocalConfig(
                    active.indexId(),
                    active.sequence(),
                    active.payload().withState(CatalogIndexState.OFFLINE, CatalogOfflineReason.DELETE_FAILED));
            publishMutation(
                    failed,
                    catalogRecord,
                    context.session(),
                    IndexLifecycleOperation.LOGICAL_DELETE,
                    Map.of("deleteFailure", reason.name()));
            emitAfterCommit(
                    context.session(),
                    active.indexId(),
                    IndexLifecycleOperation.LOGICAL_DELETE,
                    reason.name(),
                    Map.of());
        } catch (final RuntimeException exception) {
            recordAuditWarning(context.session(), active.indexId(), IndexLifecycleOperation.LOGICAL_DELETE, reason.name(), exception);
        }
    }

    private void emit(
            final SubjectSession session,
            final String indexId,
            final IndexLifecycleOperation operation,
            final String outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        auditSink.record(new IndexAuditEvent(
                clock.instant(),
                operation,
                session.subjectId(),
                indexId,
                outcome,
                reasonCode,
                redactedPayload(payload)));
    }

    private void emitSynthetic(
            final String indexId,
            final IndexLifecycleOperation operation,
            final String outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        auditSink.record(new IndexAuditEvent(
                clock.instant(),
                operation,
                "system",
                indexId,
                outcome,
                reasonCode,
                redactedPayload(payload)));
    }

    private static Map<String, String> redactedPayload(final Map<String, String> payload) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        for (final Map.Entry<String, String> entry : payload.entrySet()) {
            result.put(
                    IndexValidation.validateReference(entry.getKey(), "payloadKey"),
                    IndexValidation.validateText(entry.getValue(), "payloadValue", 128, true));
        }
        return Map.copyOf(result);
    }

    private void closeHandleBestEffort(final String indexId, final RuntimeException cause) {
        final IndexRuntimeHandle removed = handles.remove(indexId);
        if (removed != null) {
            closeBestEffort(removed, cause);
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private static void closeBestEffort(final IndexRuntimeHandle kernel, final RuntimeException cause) {
        try {
            kernel.close();
        } catch (final RuntimeException closeException) {
            cause.addSuppressed(closeException);
        }
    }

    @Override
    public void close() {
        handles.close();
    }

    private record ConsistentIndex(IndexLocalConfig config, CatalogIndexRecord catalogRecord) {
    }
}

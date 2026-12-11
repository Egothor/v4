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

import org.egothor.server.internal.authorization.PhysicalIndexExecutionContext;
import org.egothor.server.internal.metaindex.SearchTargetAccess;
import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.egothor.kernel.resident.ResidentPersistentFsckResult;
import org.egothor.kernel.resident.ResidentPersistentFsckStatus;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepository;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.SecretProviderException;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.lifecycle.EgothorServerLifecycleState;
import org.egothor.server.lifecycle.EgothorServerReadinessSnapshot;

/**
 * Internal T15 operational health, readiness, diagnostics, fsck-discovery, and deletion service.
 *
 * <p>The service is internal product substrate only. It does not expose HTTP endpoints, transport
 * DTOs, OpenAPI contracts, support bundles, downloadable archives, storage directory listings,
 * cleanup dry-runs, repair, raw audit segments, persistent kernel parsing, or filesystem paths.</p>
 */
public final class OperationalService {

    private final Supplier<EgothorServerReadinessSnapshot> readinessSupplier;
    private final IndexCatalogRegistry catalogRegistry;
    private final IdentityRepository identityRepository;
    private final SecretProviderRegistry secretProviderRegistry;
    private final IndexDeletionService deletionService;
    private final OperationalAuditSink auditSink;
    private final Clock clock;

    /**
     * Creates an operational service.
     *
     * @param readinessSupplier server lifecycle readiness supplier
     * @param catalogRegistry catalog registry
     * @param identityRepository identity repository
     * @param secretProviderRegistry secret provider registry
     * @param lifecycleService shared index lifecycle service
     * @param auditSink operational audit sink, or {@code null} for explicit no-op
     * @param clock event clock
     */
    public OperationalService(
            final Supplier<EgothorServerReadinessSnapshot> readinessSupplier,
            final IndexCatalogRegistry catalogRegistry,
            final IdentityRepository identityRepository,
            final SecretProviderRegistry secretProviderRegistry,
            final IndexLifecycleService lifecycleService,
            final OperationalAuditSink auditSink,
            final Clock clock) {
        this.readinessSupplier = Objects.requireNonNull(readinessSupplier, "readinessSupplier");
        this.catalogRegistry = Objects.requireNonNull(catalogRegistry, "catalogRegistry");
        this.identityRepository = Objects.requireNonNull(identityRepository, "identityRepository");
        this.secretProviderRegistry = Objects.requireNonNull(secretProviderRegistry, "secretProviderRegistry");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.deletionService = new IndexDeletionService(
                Objects.requireNonNull(lifecycleService, "lifecycleService"),
                this.clock);
        this.auditSink = auditSink == null ? OperationalAuditSink.noOp() : auditSink;
    }

    /**
     * Returns minimal liveness without product state disclosure.
     *
     * @param actor authenticated caller
     * @return minimal alive result
     */
    public OperationalResult liveness(final SubjectSession actor) {
        final OperationalResult result = new OperationalResult(
                OperationalAction.LIVENESS_READ,
                OperationalStatus.SUCCESS,
                OperationalReason.OK,
                OperationalReadinessState.READY,
                "server",
                List.of(new OperationalComponentSummary(
                        OperationalComponent.PROCESS,
                        OperationalReadinessState.READY,
                        OperationalReason.OK,
                        1)),
                List.of());
        audit(actor, "server", "server", result, Map.of("component", OperationalComponent.PROCESS.name()));
        return result;
    }

    /**
     * Returns global or authorized detailed readiness.
     *
     * @param actor authenticated caller
     * @param detailed whether detailed component output is requested
     * @return readiness result
     */
    public OperationalResult readiness(final SubjectSession actor, final boolean detailed) {
        if (detailed && !hasDiagnosticsPermission(actor)) {
            final OperationalResult denied = denied(OperationalAction.READINESS_READ, "server");
            audit(actor, "server", "hidden", denied, Map.of());
            return denied;
        }
        final List<OperationalComponentSummary> components = readinessComponents();
        final OperationalReadinessState aggregate = aggregate(components);
        final OperationalReason reason = aggregate == OperationalReadinessState.READY
                ? OperationalReason.OK
                : OperationalReason.LIFECYCLE_NOT_READY;
        final OperationalResult result = new OperationalResult(
                OperationalAction.READINESS_READ,
                statusFor(aggregate),
                reason,
                aggregate,
                "server",
                detailed ? components : List.of(),
                List.of());
        audit(actor, "server", "server", result, Map.of(
                "componentCount", Integer.toString(components.size()),
                "readiness", aggregate.name()));
        return result;
    }

    /**
     * Returns bounded server diagnostics for authorized callers.
     *
     * @param actor authenticated caller
     * @return diagnostics result
     */
    public OperationalResult serverDiagnostics(final SubjectSession actor) {
        if (!hasDiagnosticsPermission(actor)) {
            final OperationalResult denied = denied(OperationalAction.SERVER_DIAGNOSTICS_READ, "server");
            audit(actor, "server", "hidden", denied, Map.of());
            return denied;
        }
        final List<OperationalComponentSummary> components = readinessComponents();
        final OperationalResult result = new OperationalResult(
                OperationalAction.SERVER_DIAGNOSTICS_READ,
                statusFor(aggregate(components)),
                OperationalReason.OK,
                aggregate(components),
                "server",
                components,
                List.of());
        audit(actor, "server", "server", result, Map.of("componentCount", Integer.toString(components.size())));
        return result;
    }

    /**
     * Returns bounded index diagnostics for authorized callers.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @return diagnostics result
     */
    public OperationalResult indexDiagnostics(final SubjectSession actor, final String indexId) {
        return indexDiagnostics(actor, indexId, PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Reads one index diagnostic with the verified physical execution context.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param execution current authentication and conflict evidence
     * @return bounded diagnostic result
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public OperationalResult indexDiagnostics(
            final SubjectSession actor,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        if (!hasDiagnosticsPermission(actor)) {
            final OperationalResult denied = denied(OperationalAction.INDEX_DIAGNOSTICS_READ, "hidden");
            audit(actor, "index", "hidden", denied, Map.of());
            return denied;
        }
        final IdentityRepositorySnapshot identitySnapshot;
        try {
            identitySnapshot = identityRepository.load();
        } catch (final RuntimeException exception) {
            final OperationalResult failed = identityFailure(OperationalAction.INDEX_DIAGNOSTICS_READ, "hidden");
            audit(actor, "index", "hidden", failed, Map.of(
                    "component", OperationalComponent.IDENTITY.name(),
                    "checkStatus", OperationalReason.IDENTITY_UNAVAILABLE.name()));
            return failed;
        }
        if (!deletionService.isIndexDiagnosticsAuthorized(indexId, actor, identitySnapshot, execution)) {
            final OperationalResult denied = denied(OperationalAction.INDEX_DIAGNOSTICS_READ, "hidden");
            audit(actor, "index", "hidden", denied, Map.of());
            return denied;
        }
        final CatalogIndexRecord record;
        try {
            record = catalogRegistry.requireIndex(indexId);
        } catch (final RuntimeException exception) {
            final OperationalResult denied = denied(OperationalAction.INDEX_DIAGNOSTICS_READ, "hidden");
            audit(actor, "index", "hidden", denied, Map.of());
            return denied;
        }
        final List<OperationalComponentSummary> components = List.of(
                new OperationalComponentSummary(
                        OperationalComponent.CATALOG,
                        OperationalReadinessState.READY,
                        OperationalReason.OK,
                        1),
                new OperationalComponentSummary(
                        OperationalComponent.INDEX_RUNTIME,
                        deletionService.isOpen(record.indexId())
                                ? OperationalReadinessState.READY
                                : OperationalReadinessState.DEGRADED,
                        deletionService.isOpen(record.indexId())
                                ? OperationalReason.OK
                                : OperationalReason.RUNTIME_DEGRADED,
                        1));
        final OperationalResult result = new OperationalResult(
                OperationalAction.INDEX_DIAGNOSTICS_READ,
                OperationalStatus.SUCCESS,
                OperationalReason.OK,
                aggregate(components),
                record.indexId(),
                components,
                List.of());
        try {
            final IdentityRepositorySnapshot refreshed = identityRepository.load();
            if (!SearchTargetAccess.currentSessionPermissionsMatch(actor, refreshed, clock.instant())
                    || !deletionService.isIndexDiagnosticsAuthorized(indexId, actor, refreshed, execution)
                    || !record.incarnationId().equals(catalogRegistry.requireIndex(indexId).incarnationId())) {
                final OperationalResult denied = denied(OperationalAction.INDEX_DIAGNOSTICS_READ, "hidden");
                audit(actor, "index", "hidden", denied, Map.of());
                return denied;
            }
        } catch (final RuntimeException exception) {
            final OperationalResult denied = denied(OperationalAction.INDEX_DIAGNOSTICS_READ, "hidden");
            audit(actor, "index", "hidden", denied, Map.of());
            return denied;
        }
        audit(actor, "index", record.indexId(), result, Map.of("componentCount", Integer.toString(components.size())));
        return result;
    }

    /**
     * Runs product-layer fsck orchestration through the lifecycle service and resident aggregate
     * facade.
     *
     * <p>The operation authorizes the caller, transitions the index to a non-serving offline state,
     * closes any runtime handle, invokes the resident read-only aggregate fsck facade, and then either
     * restores open eligibility after a pass or leaves the index offline and blocked after failure. It
     * is not repair, direct persistent-file parsing, or a full deep offline repair tool beyond the
     * implemented resident facade semantics.</p>
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @return bounded fsck result
     */
    public OperationalResult fsck(final SubjectSession actor, final String indexId) {
        return fsck(actor, indexId, PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Runs one physical index fsck with the verified execution context.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param execution current authentication and conflict evidence
     * @return bounded fsck result
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public OperationalResult fsck(
            final SubjectSession actor,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        if (!hasDiagnosticsPermission(actor)) {
            final OperationalResult denied = denied(OperationalAction.FSCK_REQUEST, "hidden");
            audit(actor, "index", "hidden", denied, Map.of());
            return denied;
        }
        final IdentityRepositorySnapshot identitySnapshot;
        try {
            identitySnapshot = identityRepository.load();
        } catch (final RuntimeException exception) {
            final OperationalResult failed = identityFailure(OperationalAction.FSCK_REQUEST, "hidden");
            audit(actor, "index", failed.targetId(), failed, Map.of(
                    "component", OperationalComponent.IDENTITY.name(),
                    "checkStatus", OperationalReason.IDENTITY_UNAVAILABLE.name()));
            return failed;
        }
        if (!deletionService.isIndexDiagnosticsAuthorized(indexId, actor, identitySnapshot, execution)) {
            final OperationalResult denied = denied(OperationalAction.FSCK_REQUEST, "hidden");
            audit(actor, "index", "hidden", denied, Map.of());
            return denied;
        }
        final String targetId = safeTarget(indexId);
        final ResidentPersistentFsckResult fsckResult;
        try {
            fsckResult = deletionService.fsckPersistent(targetId, actor, identitySnapshot, execution);
        } catch (final IOException | IllegalArgumentException | IllegalStateException exception) {
            if (!deletionService.isIndexDiagnosticsAuthorized(indexId, actor, identitySnapshot, execution)) {
                final OperationalResult denied = denied(OperationalAction.FSCK_REQUEST, "hidden");
                audit(actor, "index", "hidden", denied, Map.of());
                return denied;
            }
            final OperationalResult failed = fsckFailure(targetId, 0);
            audit(actor, "index", failed.targetId(), failed, Map.of(
                    "component", OperationalComponent.FSCK.name(),
                    "checkStatus", OperationalReason.FSCK_FAILED.name()));
            return failed;
        }
        final boolean passed = fsckResult.status() == ResidentPersistentFsckStatus.OK;
        final OperationalResult result = new OperationalResult(
                OperationalAction.FSCK_REQUEST,
                passed ? OperationalStatus.SUCCESS : OperationalStatus.FAILED,
                passed ? OperationalReason.FSCK_PASSED : OperationalReason.FSCK_FAILED,
                passed ? OperationalReadinessState.READY : OperationalReadinessState.NOT_READY,
                targetId,
                List.of(new OperationalComponentSummary(
                        OperationalComponent.FSCK,
                        passed ? OperationalReadinessState.READY : OperationalReadinessState.NOT_READY,
                        passed ? OperationalReason.FSCK_PASSED : OperationalReason.FSCK_FAILED,
                        safeFsckCount(fsckResult))),
                List.of());
        audit(actor, "index", result.targetId(), result, Map.of(
                "component", OperationalComponent.FSCK.name(),
                "checkStatus", fsckResult.status().name(),
                "errorCount", Integer.toString(fsckResult.errorCount()),
                "warningCount", Integer.toString(fsckResult.warningCount())));
        return result;
    }

    /**
     * Performs audited whole-index deletion through the T10 lifecycle service.
     *
     * @param actor authenticated caller
     * @param identitySnapshot active identity snapshot
     * @param indexId index identifier
     * @return operational deletion result
     */
    public OperationalResult deleteIndex(
            final SubjectSession actor,
            final IdentityRepositorySnapshot identitySnapshot,
            final String indexId) {
        return deleteIndex(actor, identitySnapshot, indexId, PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Deletes one physical index with the verified execution context.
     *
     * @param actor authenticated caller
     * @param identitySnapshot current identity repository snapshot
     * @param indexId physical index ID
     * @param execution current authentication and conflict evidence
     * @return bounded deletion result
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public OperationalResult deleteIndex(
            final SubjectSession actor,
            final IdentityRepositorySnapshot identitySnapshot,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        final OperationalResult precommit = new OperationalResult(
                OperationalAction.INDEX_DELETE,
                OperationalStatus.SUCCESS,
                OperationalReason.OK,
                OperationalReadinessState.READY,
                "hidden",
                List.of(),
                List.of());
        try {
            audit(actor, "index", precommit.targetId(), precommit, Map.of("status", OperationalStatus.SUCCESS.name()));
        } catch (final RuntimeException exception) {
            return new OperationalResult(
                    OperationalAction.INDEX_DELETE,
                    OperationalStatus.FAILED,
                    OperationalReason.AUDIT_UNAVAILABLE,
                    OperationalReadinessState.NOT_READY,
                    "hidden",
                    List.of(),
                    List.of());
        }
        final IndexDeletionResult deletion = deletionService.deleteIndex(indexId, actor, identitySnapshot, execution);
        final OperationalResult result = deletionResult(deletion);
        try {
            audit(actor, "index", result.targetId(), result, Map.of("reason", result.reason().name()));
            return result;
        } catch (final RuntimeException exception) {
            if (result.status() == OperationalStatus.SUCCESS) {
                return new OperationalResult(
                        result.action(),
                        OperationalStatus.DEGRADED,
                        result.reason(),
                        result.readiness(),
                        result.targetId(),
                        result.components(),
                        List.of(OperationalReason.POSTCOMMIT_AUDIT_FAILED));
            }
            throw exception;
        }
    }

    /**
     * Records a bounded active-request cancellation decision.
     *
     * <p>The current HTTP transport can report active requests but does not expose a safe
     * precommit cancellation primitive for arbitrary in-flight handlers. This method records the
     * administrator request and the selected safe outcome without interrupting execution or
     * implying rollback of durable work.</p>
     *
     * @param actor authenticated server administrator
     * @param requestId active request identifier
     * @param reason closed cancellation outcome reason selected by the transport
     * @return bounded operational result for the cancellation decision
     */
    public OperationalResult activeRequestCancellation(
            final SubjectSession actor,
            final String requestId,
            final OperationalReason reason) {
        final OperationalReason outcome = activeRequestCancellationReason(reason);
        final OperationalResult result = new OperationalResult(
                OperationalAction.ACTIVE_REQUEST_CANCEL,
                activeRequestCancellationStatus(outcome),
                outcome,
                outcome == OperationalReason.OK ? OperationalReadinessState.READY : OperationalReadinessState.DEGRADED,
                safeTarget(requestId),
                List.of(),
                List.of());
        audit(actor, "activeRequest", result.targetId(), result, Map.of("outcome", outcome.name()));
        return result;
    }

    private static OperationalReason activeRequestCancellationReason(final OperationalReason reason) {
        final OperationalReason checked = Objects.requireNonNull(reason, "reason");
        return switch (checked) {
            case OK, ACTIVE_REQUEST_NOT_FOUND, ACTIVE_REQUEST_NOT_CANCELLABLE -> checked;
            default -> throw new IllegalArgumentException("Unsupported active request cancellation reason.");
        };
    }

    private static OperationalStatus activeRequestCancellationStatus(final OperationalReason reason) {
        return switch (reason) {
            case OK -> OperationalStatus.SUCCESS;
            case ACTIVE_REQUEST_NOT_FOUND -> OperationalStatus.FAILED;
            case ACTIVE_REQUEST_NOT_CANCELLABLE -> OperationalStatus.UNSUPPORTED;
            default -> throw new IllegalArgumentException("Unsupported active request cancellation reason.");
        };
    }

    private List<OperationalComponentSummary> readinessComponents() {
        final ArrayList<OperationalComponentSummary> components = new ArrayList<>(6);
        components.add(serverLifecycleComponent());
        components.add(catalogComponent());
        components.add(identityComponent());
        components.add(auditSink.readinessComponent());
        components.add(secretProviderComponent());
        components.add(runtimeComponent());
        return List.copyOf(components);
    }

    private OperationalComponentSummary serverLifecycleComponent() {
        final EgothorServerReadinessSnapshot snapshot = readinessSupplier.get();
        if (snapshot.ready() && snapshot.state() == EgothorServerLifecycleState.RUNNING) {
            return new OperationalComponentSummary(
                    OperationalComponent.SERVER_LIFECYCLE,
                    OperationalReadinessState.READY,
                    OperationalReason.OK,
                    1);
        }
        return new OperationalComponentSummary(
                OperationalComponent.SERVER_LIFECYCLE,
                OperationalReadinessState.NOT_READY,
                OperationalReason.LIFECYCLE_NOT_READY,
                1);
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private OperationalComponentSummary catalogComponent() {
        try {
            final int count = catalogRegistry.initializeAndListIndexes().size();
            return new OperationalComponentSummary(
                    OperationalComponent.CATALOG,
                    OperationalReadinessState.READY,
                    OperationalReason.OK,
                    count);
        } catch (final RuntimeException exception) {
            return new OperationalComponentSummary(
                    OperationalComponent.CATALOG,
                    OperationalReadinessState.NOT_READY,
                    OperationalReason.CATALOG_UNAVAILABLE,
                    0);
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private OperationalComponentSummary identityComponent() {
        try {
            identityRepository.initializeIfAbsent();
            return new OperationalComponentSummary(
                    OperationalComponent.IDENTITY,
                    OperationalReadinessState.READY,
                    OperationalReason.OK,
                    1);
        } catch (final RuntimeException exception) {
            return new OperationalComponentSummary(
                    OperationalComponent.IDENTITY,
                    OperationalReadinessState.NOT_READY,
                    OperationalReason.IDENTITY_UNAVAILABLE,
                    0);
        }
    }

    private OperationalComponentSummary secretProviderComponent() {
        int available = 0;
        for (final KeyReferenceKind kind : KeyReferenceKind.values()) {
            try {
                secretProviderRegistry.provider(kind);
                available++;
            } catch (final SecretProviderException exception) {
                available += missingProviderContribution(exception);
            }
        }
        return new OperationalComponentSummary(
                OperationalComponent.SECRET_PROVIDERS,
                available > 0 ? OperationalReadinessState.READY : OperationalReadinessState.DEGRADED,
                available > 0 ? OperationalReason.OK : OperationalReason.PROVIDER_DEGRADED,
                available);
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private OperationalComponentSummary runtimeComponent() {
        try {
            int catalogOpen = 0;
            for (final CatalogIndexRecord record : catalogRegistry.initializeAndListIndexes()) {
                if (record.state() == CatalogIndexState.OPEN) {
                    catalogOpen++;
                }
            }
            final int handlesOpen = deletionService.openHandleCount();
            if (catalogOpen == handlesOpen) {
                return new OperationalComponentSummary(
                        OperationalComponent.INDEX_RUNTIME,
                        OperationalReadinessState.READY,
                        OperationalReason.OK,
                        handlesOpen);
            }
            return new OperationalComponentSummary(
                    OperationalComponent.INDEX_RUNTIME,
                    OperationalReadinessState.DEGRADED,
                    OperationalReason.RUNTIME_DEGRADED,
                    handlesOpen);
        } catch (final RuntimeException exception) {
            return new OperationalComponentSummary(
                    OperationalComponent.INDEX_RUNTIME,
                    OperationalReadinessState.DEGRADED,
                    OperationalReason.RUNTIME_DEGRADED,
                    0);
        }
    }

    private static int missingProviderContribution(final SecretProviderException exception) {
        Objects.requireNonNull(exception, "exception");
        return 0;
    }

    private OperationalResult deletionResult(final IndexDeletionResult deletion) {
        final OperationalStatus status = switch (deletion.status()) {
            case SUCCESS -> deletion.warnings().isEmpty() ? OperationalStatus.SUCCESS : OperationalStatus.DEGRADED;
            case DENIED -> OperationalStatus.DENIED;
            case FAILED -> OperationalStatus.FAILED;
        };
        final OperationalReason reason = switch (deletion.status()) {
            case SUCCESS -> OperationalReason.INDEX_DELETED;
            case DENIED -> OperationalReason.AUTHORIZATION_DENIED;
            case FAILED -> OperationalReason.INDEX_DELETE_FAILED;
        };
        return new OperationalResult(
                OperationalAction.INDEX_DELETE,
                status,
                reason,
                status == OperationalStatus.SUCCESS ? OperationalReadinessState.READY : OperationalReadinessState.NOT_READY,
                deletion.indexId(),
                List.of(),
                deletion.warnings().isEmpty() ? List.of() : List.of(OperationalReason.INDEX_LOCAL_STATE_RETAINED));
    }

    private void audit(
            final SubjectSession actor,
            final String targetKind,
            final String targetId,
            final OperationalResult result,
            final Map<String, String> payload) {
        final String actorSubjectId = actor == null ? "anonymous" : actor.subjectId();
        auditSink.record(new OperationalAuditEvent(
                clock.instant(),
                result.action(),
                actorSubjectId,
                targetKind,
                targetId,
                result.status(),
                result.reason(),
                payload));
    }

    private static OperationalResult denied(final OperationalAction action, final String targetId) {
        return new OperationalResult(
                action,
                OperationalStatus.DENIED,
                OperationalReason.AUTHORIZATION_DENIED,
                OperationalReadinessState.NOT_READY,
                targetId,
                List.of(),
                List.of());
    }

    private static OperationalResult fsckFailure(final String targetId, final int count) {
        return new OperationalResult(
                OperationalAction.FSCK_REQUEST,
                OperationalStatus.FAILED,
                OperationalReason.FSCK_FAILED,
                OperationalReadinessState.NOT_READY,
                targetId,
                List.of(new OperationalComponentSummary(
                        OperationalComponent.FSCK,
                        OperationalReadinessState.NOT_READY,
                        OperationalReason.FSCK_FAILED,
                        count)),
                List.of());
    }

    private static OperationalResult identityFailure(
            final OperationalAction action,
            final String targetId) {
        return new OperationalResult(
                action,
                OperationalStatus.FAILED,
                OperationalReason.IDENTITY_UNAVAILABLE,
                OperationalReadinessState.NOT_READY,
                targetId,
                List.of(new OperationalComponentSummary(
                        OperationalComponent.IDENTITY,
                        OperationalReadinessState.NOT_READY,
                        OperationalReason.IDENTITY_UNAVAILABLE,
                        0)),
                List.of());
    }

    private static int safeFsckCount(final ResidentPersistentFsckResult result) {
        return Math.addExact(
                Math.addExact(result.okCount(), result.infoCount()),
                Math.addExact(result.warningCount(), result.errorCount()));
    }

    private static OperationalStatus statusFor(final OperationalReadinessState state) {
        return switch (state) {
            case READY -> OperationalStatus.SUCCESS;
            case DEGRADED -> OperationalStatus.DEGRADED;
            case NOT_READY -> OperationalStatus.FAILED;
        };
    }

    private static OperationalReadinessState aggregate(final List<OperationalComponentSummary> components) {
        boolean degraded = false;
        for (final OperationalComponentSummary component : components) {
            if (component.state() == OperationalReadinessState.NOT_READY) {
                return OperationalReadinessState.NOT_READY;
            }
            if (component.state() == OperationalReadinessState.DEGRADED) {
                degraded = true;
            }
        }
        return degraded ? OperationalReadinessState.DEGRADED : OperationalReadinessState.READY;
    }

    private static boolean hasDiagnosticsPermission(final SubjectSession session) {
        if (session == null) {
            return false;
        }
        return session.identityPermissions().contains(IdentityPermission.DIAGNOSTICS_READ)
                || session.identityPermissions().contains(IdentityPermission.SECURITY_ADMIN)
                || session.identityPermissions().contains(IdentityPermission.SERVER_ADMIN);
    }

    private static String safeTarget(final String targetId) {
        return IndexValidation.validateReference(targetId, "targetId");
    }
}

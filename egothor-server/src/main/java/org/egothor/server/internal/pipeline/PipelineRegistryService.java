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

package org.egothor.server.internal.pipeline;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Internal service for global pipeline template registry operations.
 *
 * <p>The service manages only global templates. It can materialize detached snapshot descriptors
 * for future T10 index configuration, but it never attaches a snapshot to an index and never
 * mutates index catalog records.</p>
 */
final class PipelineRegistryService {

    private final PipelineRegistryStore store;
    private final PipelineComponentRegistry componentRegistry;
    private final PipelineAuthorizationService authorizationService;
    private final PipelineAuditSink auditSink;
    private final Clock clock;

    PipelineRegistryService(
            final PipelineRegistryStore store,
            final PipelineComponentRegistry componentRegistry,
            final PipelineAuthorizationService authorizationService,
            final PipelineAuditSink auditSink,
            final Clock clock) {
        this.store = Objects.requireNonNull(store, "store");
        this.componentRegistry = Objects.requireNonNull(componentRegistry, "componentRegistry");
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.auditSink = auditSink == null ? PipelineAuditSink.noOp() : auditSink;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    PipelineRegistrySnapshot initializeIfAbsent(final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_CREATE);
        final PipelineRegistrySnapshot snapshot = store.initializeIfAbsent(componentRegistry);
        emit(authorization, "registry", 0, "SUCCESS", "INITIALIZED", Map.of("templateCount",
                Integer.toString(snapshot.templates().size())));
        return snapshot;
    }

    PipelineRegistrySnapshot loadSnapshot(final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_READ);
        return store.load(componentRegistry);
    }

    PipelineTemplateRecord createDraftTemplate(
            final String pipelineId,
            final String displayName,
            final String description,
            final PipelineDescriptor descriptor,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_CREATE);
        try {
            componentRegistry.validateDescriptor(descriptor);
            final PipelineRegistrySnapshot active = store.load(componentRegistry);
            rejectExistingTemplate(active, pipelineId);
            final Instant now = clock.instant();
            final PipelineTemplateRecord template = new PipelineTemplateRecord(
                    pipelineId,
                    displayName,
                    description,
                    List.of(PipelineTemplateVersion.draft(1, descriptor, now)));
            store.store(active.withTemplate(template), componentRegistry);
            emit(authorization, template.pipelineId(), 1, "SUCCESS", "DRAFT_CREATED", Map.of(
                    "descriptorFingerprint", template.version(1).descriptorFingerprint().value()));
            return template;
        } catch (final PipelineRegistryFormatException exception) {
            emitValidationFailure(authorization, pipelineId, 1, "CREATE");
            throw exception;
        }
    }

    PipelineTemplateVersion updateDraftTemplate(
            final String pipelineId,
            final int version,
            final PipelineDescriptor descriptor,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT);
        try {
            componentRegistry.validateDescriptor(descriptor);
            final PipelineRegistrySnapshot active = store.load(componentRegistry);
            final PipelineTemplateRecord template = active.template(pipelineId);
            final PipelineTemplateVersion updated = template.version(version).withDescriptor(descriptor, clock.instant());
            store.store(active.withTemplate(template.withVersion(updated)), componentRegistry);
            emit(authorization, pipelineId, version, "SUCCESS", "DRAFT_UPDATED", Map.of(
                    "descriptorFingerprint", updated.descriptorFingerprint().value()));
            return updated;
        } catch (final PipelineRegistryFormatException exception) {
            emitValidationFailure(authorization, pipelineId, version, "UPDATE");
            throw exception;
        }
    }

    PipelineTemplateVersion createDraftTemplateVersion(
            final String pipelineId,
            final PipelineDescriptor descriptor,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_CREATE);
        try {
            componentRegistry.validateDescriptor(descriptor);
            final PipelineRegistrySnapshot active = store.load(componentRegistry);
            final PipelineTemplateRecord template = active.template(pipelineId);
            rejectExistingDraft(template);
            final int nextVersion = Math.addExact(template.latestVersion().version(), 1);
            final PipelineTemplateVersion draft =
                    PipelineTemplateVersion.draft(nextVersion, descriptor, clock.instant());
            store.store(active.withTemplate(template.withVersion(draft)), componentRegistry);
            emit(authorization, pipelineId, nextVersion, "SUCCESS", "DRAFT_VERSION_CREATED", Map.of(
                    "descriptorFingerprint", draft.descriptorFingerprint().value()));
            return draft;
        } catch (final PipelineRegistryFormatException exception) {
            emitValidationFailure(authorization, pipelineId, 0, "CREATE_VERSION");
            throw exception;
        }
    }

    PipelineTemplateVersion validateTemplate(
            final String pipelineId,
            final int version,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_VALIDATE);
        try {
            final PipelineTemplateVersion templateVersion = store.load(componentRegistry).template(pipelineId).version(version);
            componentRegistry.validateDescriptor(templateVersion.descriptor());
            emit(authorization, pipelineId, version, "SUCCESS", "VALIDATED", Map.of(
                    "descriptorFingerprint", templateVersion.descriptorFingerprint().value()));
            return templateVersion;
        } catch (final PipelineRegistryFormatException exception) {
            emitValidationFailure(authorization, pipelineId, version, "VALIDATE");
            throw exception;
        }
    }

    PipelineTemplateVersion activateTemplateVersion(
            final String pipelineId,
            final int version,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_ACTIVATE);
        final PipelineTemplateVersion activated = transition(
                pipelineId,
                version,
                PipelineTemplateState.ACTIVE,
                authorization,
                "ACTIVATED");
        if (activated.state() != PipelineTemplateState.ACTIVE) {
            throw new PipelineRegistryFormatException("Pipeline activation failed.");
        }
        return activated;
    }

    PipelineTemplateVersion deprecateTemplateVersion(
            final String pipelineId,
            final int version,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_DEPRECATE);
        return transition(pipelineId, version, PipelineTemplateState.DEPRECATED, authorization, "DEPRECATED");
    }

    PipelineTemplateVersion disableTemplateVersion(
            final String pipelineId,
            final int version,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_DISABLE);
        return transition(pipelineId, version, PipelineTemplateState.DISABLED, authorization, "DISABLED");
    }

    PipelineRegistrySnapshot deleteDraftTemplate(
            final String pipelineId,
            final int version,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_DELETE_DRAFT);
        final PipelineRegistrySnapshot active = store.load(componentRegistry);
        final PipelineTemplateRecord existing = active.template(pipelineId);
        final PipelineRegistrySnapshot proposed;
        if (existing.isSingleDraft(version)) {
            proposed = active.withoutTemplate(pipelineId);
        } else {
            proposed = active.withTemplate(existing.withoutDraft(version));
        }
        final PipelineRegistrySnapshot stored = store.store(proposed, componentRegistry);
        emit(authorization, pipelineId, version, "SUCCESS", "DRAFT_DELETED", Map.of());
        return stored;
    }

    PipelineTemplateVersion resolveTemplateRef(
            final PipelineTemplateRef reference,
            final PipelineOperationAuthorization authorization) {
        authorization.require(PipelineOperation.PIPELINE_CATALOG_READ);
        final PipelineTemplateVersion version =
                store.load(componentRegistry).template(reference.pipelineId()).version(reference.version());
        if (!version.descriptorFingerprint().equals(reference.descriptorFingerprint())) {
            throw new PipelineRegistryFormatException("Pipeline template reference fingerprint does not match.");
        }
        if (version.state() == PipelineTemplateState.DISABLED) {
            throw new PipelineRegistryFormatException("Disabled pipeline template cannot be selected.");
        }
        return version;
    }

    PipelineSnapshotDescriptor materializeSnapshotDescriptor(
            final PipelineTemplateRef reference,
            final PipelineOperationAuthorization authorization) {
        final PipelineTemplateVersion version = resolveTemplateRef(reference, authorization);
        if (version.state() != PipelineTemplateState.ACTIVE) {
            throw new PipelineRegistryFormatException("Only ACTIVE pipeline templates can be selected for new use.");
        }
        final PipelineDescriptorFingerprint fingerprint = version.descriptor().fingerprint();
        final PipelineSnapshotOrigin origin = new PipelineSnapshotOrigin(
                reference.pipelineId(),
                reference.version(),
                version.descriptorFingerprint(),
                fingerprint,
                clock.instant(),
                false);
        final PipelineSnapshotDescriptor snapshot =
                new PipelineSnapshotDescriptor(version.descriptor(), fingerprint, origin);
        emit(authorization, reference.pipelineId(), reference.version(), "SUCCESS", "SNAPSHOT_MATERIALIZED", Map.of(
                "snapshotFingerprint", snapshot.snapshotFingerprint().value()));
        return snapshot;
    }

    void validateSnapshotDescriptor(final PipelineSnapshotDescriptor snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        componentRegistry.validateDescriptor(snapshot.descriptor());
    }

    PipelineOperationAuthorization authorize(
            final org.egothor.server.internal.identity.SubjectSession session,
            final PipelineOperation operation) {
        return authorizationService.authorize(session, operation);
    }

    private PipelineTemplateVersion transition(
            final String pipelineId,
            final int version,
            final PipelineTemplateState nextState,
            final PipelineOperationAuthorization authorization,
            final String reasonCode) {
        try {
            final PipelineRegistrySnapshot active = store.load(componentRegistry);
            final PipelineTemplateRecord template = active.template(pipelineId);
            final PipelineTemplateVersion current = template.version(version);
            validateTransition(current.state(), nextState);
            componentRegistry.validateDescriptor(current.descriptor());
            final PipelineTemplateVersion updated = current.withState(nextState, clock.instant());
            store.store(active.withTemplate(template.withVersion(updated)), componentRegistry);
            emit(authorization, pipelineId, version, "SUCCESS", reasonCode, Map.of(
                    "descriptorFingerprint", updated.descriptorFingerprint().value()));
            return updated;
        } catch (final PipelineRegistryFormatException exception) {
            emitValidationFailure(authorization, pipelineId, version, reasonCode);
            throw exception;
        }
    }

    private static void validateTransition(
            final PipelineTemplateState current,
            final PipelineTemplateState next) {
        if (next == PipelineTemplateState.ACTIVE && current != PipelineTemplateState.DRAFT) {
            throw new PipelineRegistryFormatException("Only DRAFT pipeline versions can be activated.");
        }
        if (next == PipelineTemplateState.DEPRECATED && current != PipelineTemplateState.ACTIVE) {
            throw new PipelineRegistryFormatException("Only ACTIVE pipeline versions can be deprecated.");
        }
        if (next == PipelineTemplateState.DISABLED
                && current != PipelineTemplateState.ACTIVE
                && current != PipelineTemplateState.DEPRECATED) {
            throw new PipelineRegistryFormatException("Only ACTIVE or DEPRECATED pipeline versions can be disabled.");
        }
    }

    private static void rejectExistingTemplate(
            final PipelineRegistrySnapshot snapshot,
            final String pipelineId) {
        final String validated = PipelineValidation.validatePipelineId(pipelineId);
        for (final PipelineTemplateRecord template : snapshot.templates()) {
            if (template.pipelineId().equals(validated)) {
                throw new PipelineRegistryFormatException("Pipeline template already exists.");
            }
        }
    }

    private static void rejectExistingDraft(final PipelineTemplateRecord template) {
        for (final PipelineTemplateVersion version : template.versions()) {
            if (version.state() == PipelineTemplateState.DRAFT) {
                throw new PipelineRegistryFormatException("Pipeline template already has a DRAFT version.");
            }
        }
    }

    private void emit(
            final PipelineOperationAuthorization authorization,
            final String pipelineId,
            final int version,
            final String outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        final String targetPipelineId = safeAuditPipelineId(pipelineId);
        auditSink.record(new PipelineAuditEvent(
                clock.instant(),
                authorization.operation(),
                authorization.authorizedBy(),
                targetPipelineId,
                Math.max(0, version),
                outcome,
                reasonCode,
                payload));
    }

    private void emitValidationFailure(
            final PipelineOperationAuthorization authorization,
            final String pipelineId,
            final int version,
            final String failureStage) {
        emit(authorization, pipelineId, version, "FAILURE", "VALIDATION_FAILED", Map.of(
                "failureStage", PipelineValidation.validateReference(failureStage, "failureStage")));
    }

    private static String safeAuditPipelineId(final String pipelineId) {
        if ("registry".equals(pipelineId)) {
            return "registry-root";
        }
        try {
            return PipelineValidation.validatePipelineId(pipelineId);
        } catch (final PipelineRegistryFormatException exception) {
            return "registry-root";
        }
    }

    List<PipelineTemplateRecord> templates() {
        return new ArrayList<>(store.load(componentRegistry).templates());
    }
}

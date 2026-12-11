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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.SubjectSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for T9 pipeline registry service behavior.
 */
final class PipelineRegistryServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-04T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    private Path temporaryDirectory;

    @Test
    void authorizationUsesPipelinePermissionsAndRejectsIndexPermission() {
        final PipelineAuthorizationService authorizer = new PipelineAuthorizationService(CLOCK);

        assertEquals(PipelineOperation.PIPELINE_CATALOG_CREATE,
                authorizer.authorize(session(IdentityPermission.PIPELINE_MANAGE),
                        PipelineOperation.PIPELINE_CATALOG_CREATE).operation());
        assertThrows(PipelineRegistryFormatException.class, () -> authorizer.authorize(
                session(IdentityPermission.INDEX_CONFIGURE_PIPELINE),
                PipelineOperation.PIPELINE_CATALOG_CREATE));
        assertThrows(PipelineRegistryFormatException.class, () -> authorizer.authorize(
                session(IdentityPermission.INDEX_MANAGE),
                PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT));
        assertThrows(PipelineRegistryFormatException.class, () -> authorizer.authorize(
                session(IdentityPermission.INDEX_CONFIGURE_PIPELINE),
                PipelineOperation.PIPELINE_CATALOG_ACTIVATE));
        assertThrows(PipelineRegistryFormatException.class, () -> authorizer.authorize(
                session(IdentityPermission.INDEX_CONFIGURE_PIPELINE),
                PipelineOperation.PIPELINE_CATALOG_DISABLE));
    }

    @Test
    void draftStateTransitionsAndActiveImmutabilityWork() {
        final TestService service = newService();
        service.service.initializeIfAbsent(service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));
        final PipelineTemplateRecord created = service.service.createDraftTemplate(
                "custom-pipeline",
                "Custom pipeline",
                "",
                PipelineRegistryStoreTest.plainDescriptor(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));

        final PipelineTemplateVersion updated = service.service.updateDraftTemplate(
                "custom-pipeline",
                created.latestVersion().version(),
                PipelineRegistryStoreTest.lowercaseDescriptor("custom-pipeline-lower"),
                service.auth(PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT));
        final PipelineTemplateVersion active = service.service.activateTemplateVersion(
                "custom-pipeline",
                updated.version(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_ACTIVATE));

        assertEquals(PipelineTemplateState.ACTIVE, active.state());
        assertThrows(PipelineRegistryFormatException.class, () -> service.service.updateDraftTemplate(
                "custom-pipeline",
                active.version(),
                PipelineRegistryStoreTest.plainDescriptor(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT)));
        assertEquals(PipelineTemplateState.DEPRECATED, service.service.deprecateTemplateVersion(
                "custom-pipeline",
                active.version(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_DEPRECATE)).state());
        assertEquals(PipelineTemplateState.DISABLED, service.service.disableTemplateVersion(
                "custom-pipeline",
                active.version(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_DISABLE)).state());
        final PipelineTemplateVersion nextDraft = service.service.createDraftTemplateVersion(
                "custom-pipeline",
                PipelineRegistryStoreTest.plainDescriptor(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));
        assertEquals(2, nextDraft.version());
        assertEquals(PipelineTemplateState.DRAFT, nextDraft.state());
    }

    @Test
    void deleteDraftRejectsActiveAndValidateRequiresCorrectOperationProof() {
        final TestService service = newService();
        service.service.initializeIfAbsent(service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));
        service.service.createDraftTemplate(
                "delete-me",
                "Delete me",
                "",
                PipelineRegistryStoreTest.plainDescriptor(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));

        assertThrows(PipelineRegistryFormatException.class, () -> service.service.validateTemplate(
                "delete-me",
                1,
                service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE)));
        service.service.validateTemplate(
                "delete-me",
                1,
                service.auth(PipelineOperation.PIPELINE_CATALOG_VALIDATE));
        service.service.deleteDraftTemplate(
                "delete-me",
                1,
                service.auth(PipelineOperation.PIPELINE_CATALOG_DELETE_DRAFT));
    }

    @Test
    void snapshotMaterializationIsDetachedFromGlobalTemplateChanges() {
        final TestService service = newService();
        final PipelineRegistrySnapshot initialized =
                service.service.initializeIfAbsent(service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));
        final PipelineTemplateVersion source =
                initialized.template("plain-text-default").version(1);
        final PipelineTemplateRef reference = new PipelineTemplateRef(
                "plain-text-default",
                1,
                source.descriptorFingerprint());

        final PipelineSnapshotDescriptor snapshot = service.service.materializeSnapshotDescriptor(
                reference,
                service.auth(PipelineOperation.PIPELINE_CATALOG_READ));
        service.service.createDraftTemplate(
                "later-template",
                "Later",
                "",
                PipelineRegistryStoreTest.lowercaseDescriptor("later-template"),
                service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));

        assertEquals(source.descriptor(), snapshot.descriptor());
        assertEquals(source.descriptorFingerprint(), snapshot.origin().sourceTemplateFingerprint());
        assertEquals(snapshot.snapshotFingerprint(), snapshot.origin().snapshotFingerprint());
        assertTrue(service.events.stream().anyMatch(event -> "SNAPSHOT_MATERIALIZED".equals(event.reasonCode())));
    }

    @Test
    void auditSinkReceivesEventsForActivePipelineOperations() {
        final TestService service = newService();

        service.service.initializeIfAbsent(service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));
        service.service.createDraftTemplate(
                "audit-pipeline",
                "Audit pipeline",
                "",
                PipelineRegistryStoreTest.plainDescriptor(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));

        final EnumSet<PipelineOperation> operations = EnumSet.noneOf(PipelineOperation.class);
        for (final PipelineAuditEvent event : service.events) {
            operations.add(event.operation());
        }
        assertTrue(operations.contains(PipelineOperation.PIPELINE_CATALOG_CREATE));
        assertNotEquals(0, service.events.size());
    }

    @Test
    void validationFailuresEmitRedactedAuditEvents() {
        final TestService service = newService();
        service.service.initializeIfAbsent(service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));

        assertThrows(PipelineRegistryFormatException.class, () -> service.service.createDraftTemplate(
                "bad-create",
                "Bad create",
                "",
                invalidCharFilterDescriptor("bad-create"),
                service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE)));
        assertFailureEvent(service.events, PipelineOperation.PIPELINE_CATALOG_CREATE, "bad-create", "CREATE");

        service.service.createDraftTemplate(
                "bad-update",
                "Bad update",
                "",
                PipelineRegistryStoreTest.plainDescriptor(),
                service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));
        assertThrows(PipelineRegistryFormatException.class, () -> service.service.updateDraftTemplate(
                "bad-update",
                1,
                invalidCharFilterDescriptor("bad-update"),
                service.auth(PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT)));
        assertFailureEvent(service.events, PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT, "bad-update", "UPDATE");
    }

    @Test
    void validateAndActivateFailuresEmitRedactedAuditEvents() {
        final TestService service = newService();
        service.service.initializeIfAbsent(service.auth(PipelineOperation.PIPELINE_CATALOG_CREATE));

        assertThrows(PipelineRegistryFormatException.class, () -> service.service.validateTemplate(
                "missing-pipeline",
                1,
                service.auth(PipelineOperation.PIPELINE_CATALOG_VALIDATE)));
        assertFailureEvent(service.events, PipelineOperation.PIPELINE_CATALOG_VALIDATE, "missing-pipeline", "VALIDATE");

        assertThrows(PipelineRegistryFormatException.class, () -> service.service.activateTemplateVersion(
                "plain-text-default",
                1,
                service.auth(PipelineOperation.PIPELINE_CATALOG_ACTIVATE)));
        assertFailureEvent(service.events, PipelineOperation.PIPELINE_CATALOG_ACTIVATE, "plain-text-default", "ACTIVATED");
    }

    private TestService newService() {
        final PipelineComponentRegistry components = PipelineComponentRegistry.defaults();
        final PipelineRegistryStore store = new PipelineRegistryStore(temporaryDirectory, CLOCK);
        final PipelineAuthorizationService authorization = new PipelineAuthorizationService(CLOCK);
        final ArrayList<PipelineAuditEvent> events = new ArrayList<>();
        final PipelineRegistryService service = new PipelineRegistryService(
                store,
                components,
                authorization,
                events::add,
                CLOCK);
        return new TestService(service, authorization, events);
    }

    private static SubjectSession session(final IdentityPermission permission) {
        return new SubjectSession(
                "ses-11111111-1111-1111-1111-111111111111",
                "sub-11111111-1111-1111-1111-111111111111",
                "domain-default",
                AuthenticationMethod.LOCAL_PASSWORD_MFA,
                "local-provider",
                NOW,
                null,
                "PUBLIC",
                0,
                List.of(),
                "REVIEWED",
                1,
                List.of("role-admin"),
                List.of(),
                Set.of(permission));
    }

    private static PipelineDescriptor invalidCharFilterDescriptor(final String analyzerName) {
        return PipelineDescriptor.create(
                analyzerName,
                "plain-text",
                List.of("missing-char-filter"),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                Map.of());
    }

    private static void assertFailureEvent(
            final ArrayList<PipelineAuditEvent> events,
            final PipelineOperation operation,
            final String pipelineId,
            final String failureStage) {
        final PipelineAuditEvent event = events.get(events.size() - 1);
        assertEquals(operation, event.operation());
        assertEquals(pipelineId, event.pipelineId());
        assertEquals("FAILURE", event.outcome());
        assertEquals("VALIDATION_FAILED", event.reasonCode());
        assertEquals(failureStage, event.payload().get("failureStage"));
        assertFalse(event.toString().contains("missing-char-filter"));
        assertFalse(event.payload().toString().contains("https://"));
    }

    private record TestService(
            PipelineRegistryService service,
            PipelineAuthorizationService authorization,
            ArrayList<PipelineAuditEvent> events) {

        PipelineOperationAuthorization auth(final PipelineOperation operation) {
            return authorization.authorize(session(IdentityPermission.PIPELINE_MANAGE), operation);
        }
    }
}

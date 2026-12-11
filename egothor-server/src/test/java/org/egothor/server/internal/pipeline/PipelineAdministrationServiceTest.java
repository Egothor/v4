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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.SubjectSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for T18c pipeline administration behavior.
 */
final class PipelineAdministrationServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-10T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    private Path temporaryDirectory;

    @Test
    void componentDiscoveryIsAuthorizedAndSafe() {
        final TestService service = newService();

        final PipelineAdministrationService.ComponentInventoryResult denied =
                service.service.listComponents(session());
        assertEquals(PipelineAdministrationService.AdministrationStatus.DENIED, denied.status());
        assertEquals(List.of(), denied.components());

        final PipelineAdministrationService.ComponentInventoryResult allowed =
                service.service.listComponents(session(IdentityPermission.INDEX_CREATE));
        assertEquals(PipelineAdministrationService.AdministrationStatus.SUCCESS, allowed.status());
        assertTrue(allowed.components().stream().anyMatch(component -> "plain-text".equals(component.componentId())));
        assertTrue(allowed.components().stream().allMatch(component -> "ALLOWED".equals(component.simulationPolicy())));
        assertFalse(allowed.toString().contains("org.egothor"));
        assertFalse(allowed.toString().contains("/"));
    }

    @Test
    void templateLifecycleRejectsActiveDescriptorMutation() {
        final TestService service = newService();
        final SubjectSession manager = session(IdentityPermission.PIPELINE_MANAGE);

        final PipelineAdministrationService.TemplateMutationResult created = service.service.createTemplate(
                manager,
                "custom-template",
                "Custom template",
                "",
                plainDescriptor("custom-template"));
        assertEquals(PipelineAdministrationService.AdministrationStatus.SUCCESS, created.status());

        final PipelineAdministrationService.TemplateMutationResult activated = service.service.activateTemplate(
                manager,
                "custom-template",
                1);
        assertEquals("ACTIVE", activated.template().state());

        final PipelineAdministrationService.TemplateMutationResult rejected = service.service.updateTemplate(
                manager,
                "custom-template",
                1,
                lowerDescriptor("custom-template"));
        assertEquals(PipelineAdministrationService.AdministrationStatus.REJECTED, rejected.status());
        assertTrue(service.events.stream().anyMatch(event ->
                event.operation() == PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT
                        && "FAILURE".equals(event.outcome())));
    }

    @Test
    void fullTemplateLifecycleAndInvalidTransitionsAreDeterministic() {
        final TestService service = newService();
        final SubjectSession manager = session(IdentityPermission.PIPELINE_MANAGE);

        final PipelineAdministrationService.TemplateMutationResult created = service.service.createTemplate(
                manager,
                "transition-template",
                "Transition template",
                "",
                plainDescriptor("transition-template"));
        final PipelineAdministrationService.TemplateMutationResult updated = service.service.updateTemplate(
                manager,
                "transition-template",
                1,
                lowerDescriptor("transition-template"));
        final PipelineAdministrationService.TemplateMutationResult activated = service.service.activateTemplate(
                manager,
                "transition-template",
                1);
        final PipelineAdministrationService.TemplateMutationResult deprecated = service.service.deprecateTemplate(
                manager,
                "transition-template",
                1);
        final PipelineAdministrationService.TemplateMutationResult disabled = service.service.disableTemplate(
                manager,
                "transition-template",
                1);
        final PipelineAdministrationService.TemplateMutationResult invalidReactivate =
                service.service.activateTemplate(manager, "transition-template", 1);

        assertEquals(PipelineAdministrationService.AdministrationStatus.SUCCESS, created.status());
        assertEquals(PipelineAdministrationService.AdministrationStatus.SUCCESS, updated.status());
        assertEquals("ACTIVE", activated.template().state());
        assertEquals("DEPRECATED", deprecated.template().state());
        assertEquals("DISABLED", disabled.template().state());
        assertEquals(PipelineAdministrationService.AdministrationStatus.REJECTED, invalidReactivate.status());
        assertTrue(service.events.stream().anyMatch(event ->
                event.operation() == PipelineOperation.PIPELINE_CATALOG_DEPRECATE
                        && "SUCCESS".equals(event.outcome())));
        assertTrue(service.events.stream().anyMatch(event ->
                event.operation() == PipelineOperation.PIPELINE_CATALOG_DISABLE
                        && "SUCCESS".equals(event.outcome())));
    }

    @Test
    void disabledTemplateCannotBeBoundAndSnapshotsAreDetached() {
        final TestService service = newService();
        final SubjectSession manager = session(IdentityPermission.PIPELINE_MANAGE);
        final PipelineAdministrationService.TemplateDetailResult builtIn =
                service.service.templateDetail(manager, "lowercase-text", 0);
        final PipelineTemplateRef reference = new PipelineTemplateRef(
                "lowercase-text",
                builtIn.template().version(),
                new PipelineDescriptorFingerprint(builtIn.template().descriptorFingerprint()));

        final PipelineAdministrationService.TemplateBindingResult binding =
                service.service.materializeForBinding(manager, reference);
        assertEquals(PipelineAdministrationService.AdministrationStatus.SUCCESS, binding.status());
        assertNotNull(binding.snapshot());

        service.service.createTemplate(manager, "later-template", "Later", "", plainDescriptor("later-template"));
        assertEquals("lowercase-text", binding.snapshot().origin().sourceTemplateId());
        assertEquals(reference.descriptorFingerprint(), binding.snapshot().origin().sourceTemplateFingerprint());

        service.service.disableTemplate(manager, "lowercase-text", reference.version());
        final PipelineAdministrationService.TemplateBindingResult disabled =
                service.service.materializeForBinding(manager, reference);
        assertEquals(PipelineAdministrationService.AdministrationStatus.REJECTED, disabled.status());
        final PipelineAdministrationService.SimulationResult disabledSimulation =
                service.service.simulateTemplate(manager, "lowercase-text", "preview text");
        assertEquals(PipelineAdministrationService.AdministrationStatus.REJECTED, disabledSimulation.status());
    }

    @Test
    void simulationPolicyIsDurableAndAuditDoesNotContainRawInputOrTokens() {
        final TestService service = newService();
        final SubjectSession manager = session(IdentityPermission.PIPELINE_MANAGE);

        final PipelineAdministrationService.SimulationResult allowed =
                service.service.simulateTemplate(manager, "lowercase-text", "SecretToken MIXED");
        assertEquals(PipelineAdministrationService.AdministrationStatus.SUCCESS, allowed.status());
        assertEquals("secrettoken", allowed.tokens().get(0).token());

        final PipelineAdministrationService.ComponentPolicyMutationResult updated =
                service.service.updateSimulationPolicy(
                        manager,
                        "lowercase",
                        PipelineAdministrationService.SimulationPolicy.PROHIBITED);
        assertEquals(PipelineAdministrationService.AdministrationStatus.SUCCESS, updated.status());

        final TestService reloaded = newService();
        final PipelineAdministrationService.SimulationResult denied =
                reloaded.service.simulateTemplate(manager, "lowercase-text", "SecretToken MIXED");
        assertEquals(PipelineAdministrationService.AdministrationStatus.REJECTED, denied.status());
        assertEquals(PipelineAdministrationService.AdministrationReason.SIMULATION_PROHIBITED, denied.reason());
        assertFalse(service.events.toString().contains("SecretToken"));
        assertFalse(service.events.toString().contains("secrettoken"));
    }

    @Test
    void descriptorSimulationBoundsOutput() {
        final TestService service = newService();
        final StringBuilder input = new StringBuilder(800);
        for (int index = 0; index < 130; index++) {
            if (index > 0) {
                input.append(' ');
            }
            input.append("token").append(index);
        }

        final PipelineAdministrationService.SimulationResult result = service.service.simulateDescriptor(
                session(IdentityPermission.INDEX_CONFIGURE_PIPELINE),
                plainDescriptor("draft-descriptor"),
                input.toString());
        assertEquals(PipelineAdministrationService.AdministrationStatus.SUCCESS, result.status());
        assertEquals(100, result.tokenCount());
        assertTrue(result.truncated());
        assertEquals(List.of("TOKEN_LIMIT_REACHED"), result.diagnostics());
    }

    @Test
    void descriptorSimulationRejectsMalformedAndOverLimitInputSafely() {
        final TestService service = newService();
        final StringBuilder overlong = new StringBuilder(4_100);
        for (int index = 0; index < 4_100; index++) {
            overlong.append('a');
        }

        final PipelineAdministrationService.SimulationResult overLimit = service.service.simulateDescriptor(
                session(IdentityPermission.INDEX_CONFIGURE_PIPELINE),
                plainDescriptor("overlong-descriptor"),
                overlong.toString());
        assertEquals(PipelineAdministrationService.AdministrationStatus.REJECTED, overLimit.status());
        assertFalse(service.events.toString().contains("alpha"));
    }

    private TestService newService() {
        final ArrayList<PipelineAuditEvent> events = new ArrayList<>();
        return new TestService(
                new PipelineAdministrationService(temporaryDirectory, events::add, CLOCK),
                events);
    }

    private static PipelineDescriptor plainDescriptor(final String name) {
        return PipelineDescriptor.create(
                name,
                "plain-text",
                List.of(),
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

    private static PipelineDescriptor lowerDescriptor(final String name) {
        return PipelineDescriptor.create(
                name,
                "plain-text",
                List.of(),
                List.of("lowercase"),
                List.of(),
                "und",
                "LOWERCASE",
                "NONE",
                "",
                "",
                "",
                Map.of());
    }

    private static SubjectSession session(final IdentityPermission... permissions) {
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
                List.of(),
                List.of(),
                Set.of(permissions));
    }

    private record TestService(PipelineAdministrationService service, ArrayList<PipelineAuditEvent> events) {
    }
}

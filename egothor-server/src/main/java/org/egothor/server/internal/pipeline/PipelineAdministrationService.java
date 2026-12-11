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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.egothor.server.internal.audit.PipelineAuditBridge;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * HTTP-safe administration facade for T18c pipeline discovery, template lifecycle, and simulation.
 *
 * <p>The facade exposes bounded DTOs over the T9 registry and never returns internal registry
 * records, implementation class names, filesystem paths, script references, or raw simulation audit
 * material. Template mutation delegates to {@link PipelineRegistryService}, while read-only
 * discovery and simulation use the same descriptor validation and component registry.</p>
 */
public final class PipelineAdministrationService {

    private static final int MAX_SIMULATION_INPUT_CHARS = 4_096;
    private static final int MAX_SIMULATION_TOKENS = 100;
    private static final String FILTER_LOWERCASE = "lowercase";

    private final PipelineComponentRegistry componentRegistry;
    private final PipelineRegistryStore registryStore;
    private final PipelineAuthorizationService registryAuthorization;
    private final PipelineRegistryService registryService;
    private final PipelineSimulationPolicyStore simulationPolicyStore;
    private final PipelineAuditSink auditSink;
    private final Clock clock;

    /**
     * Creates a pipeline administration facade backed by the T9 registry store and regulated audit
     * sink.
     *
     * @param serverRoot server root containing the pipeline registry
     * @param clock deterministic event clock
     */
    public PipelineAdministrationService(
            final Path serverRoot,
            final Clock clock) {
        this(serverRoot, PipelineAuditBridge.regulated(serverRoot, clock), clock);
    }

    PipelineAdministrationService(
            final Path serverRoot,
            final PipelineAuditSink auditSink,
            final Clock clock) {
        this.componentRegistry = PipelineComponentRegistry.defaults();
        this.registryStore = new PipelineRegistryStore(serverRoot, clock);
        this.registryAuthorization = new PipelineAuthorizationService(clock);
        this.auditSink = auditSink == null ? PipelineAuditSink.noOp() : auditSink;
        this.registryService = new PipelineRegistryService(
                registryStore,
                componentRegistry,
                registryAuthorization,
                this.auditSink,
                clock);
        this.simulationPolicyStore = new PipelineSimulationPolicyStore(serverRoot);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.registryStore.initializeIfAbsent(this.componentRegistry);
    }

    /**
     * Lists safe component summaries for authorized callers.
     *
     * @param session authenticated caller
     * @return component inventory result
     */
    public ComponentInventoryResult listComponents(final SubjectSession session) {
        if (!canView(session)) {
            audit(PipelineOperation.PIPELINE_CATALOG_READ, session, "component-catalog", 0, "DENIED", "HIDDEN", Map.of());
            return ComponentInventoryResult.hidden();
        }
        final Map<String, SimulationPolicy> policies = simulationPolicyStore.load();
        final ArrayList<ComponentSummary> summaries = new ArrayList<>();
        for (final PipelineComponentDescriptor descriptor : componentRegistry.descriptors()) {
            summaries.add(componentSummary(descriptor, policies));
        }
        audit(PipelineOperation.PIPELINE_CATALOG_READ, session, "component-catalog", 0, "SUCCESS", "LISTED",
                Map.of("componentCount", Integer.toString(summaries.size())));
        return new ComponentInventoryResult(AdministrationStatus.SUCCESS, AdministrationReason.SUCCESS,
                List.copyOf(summaries));
    }

    /**
     * Lists safe pipeline template summaries for authorized callers.
     *
     * @param session authenticated caller
     * @return template inventory result
     */
    public TemplateInventoryResult listTemplates(final SubjectSession session) {
        if (!canView(session)) {
            audit(PipelineOperation.PIPELINE_CATALOG_READ, session, "hidden", 0, "DENIED", "HIDDEN", Map.of());
            return TemplateInventoryResult.hidden();
        }
        final ArrayList<TemplateSummary> summaries = new ArrayList<>();
        for (final PipelineTemplateRecord template : registryStore.load(componentRegistry).templates()) {
            summaries.add(summary(template, template.latestVersion(), false));
        }
        audit(PipelineOperation.PIPELINE_CATALOG_READ, session, "template-inventory", 0, "SUCCESS", "LISTED",
                Map.of("templateCount", Integer.toString(summaries.size())));
        return new TemplateInventoryResult(AdministrationStatus.SUCCESS, AdministrationReason.SUCCESS,
                List.copyOf(summaries));
    }

    /**
     * Returns safe details for one template version.
     *
     * @param session authenticated caller
     * @param templateId template id
     * @param version requested version, or {@code 0} for latest
     * @return template detail result
     */
    public TemplateDetailResult templateDetail(
            final SubjectSession session,
            final String templateId,
            final int version) {
        if (!canView(session)) {
            audit(PipelineOperation.PIPELINE_CATALOG_READ, session, "hidden", 0, "DENIED", "HIDDEN", Map.of());
            return TemplateDetailResult.hidden();
        }
        try {
            final PipelineTemplateRecord template = registryStore.load(componentRegistry).template(templateId);
            final PipelineTemplateVersion selected = version == 0 ? template.latestVersion() : template.version(version);
            audit(PipelineOperation.PIPELINE_CATALOG_READ, session, template.pipelineId(), selected.version(),
                    "SUCCESS", "DETAIL", Map.of("state", selected.state().name()));
            return new TemplateDetailResult(
                    AdministrationStatus.SUCCESS,
                    AdministrationReason.SUCCESS,
                    summary(template, selected, true));
        } catch (final PipelineRegistryFormatException | UncheckedIOException exception) {
            ignore(exception);
            audit(PipelineOperation.PIPELINE_CATALOG_READ, session, "hidden", 0, "FAILURE", "UNAVAILABLE", Map.of());
            return TemplateDetailResult.hidden();
        }
    }

    /**
     * Creates a draft pipeline template.
     *
     * @param session authenticated caller
     * @param templateId template id
     * @param displayName display name
     * @param description description
     * @param descriptor code-free pipeline descriptor
     * @return mutation result
     */
    public TemplateMutationResult createTemplate(
            final SubjectSession session,
            final String templateId,
            final String displayName,
            final String description,
            final PipelineDescriptor descriptor) {
        if (!canManage(session)) {
            audit(PipelineOperation.PIPELINE_CATALOG_CREATE, session, "hidden", 0, "DENIED", "HIDDEN", Map.of());
            return TemplateMutationResult.hidden();
        }
        try {
            final PipelineTemplateRecord template = registryService.createDraftTemplate(
                    templateId,
                    displayName,
                    description,
                    descriptor,
                    registryAuthorization.authorize(session, PipelineOperation.PIPELINE_CATALOG_CREATE));
            return TemplateMutationResult.success(summary(template, template.latestVersion(), true));
        } catch (final PipelineRegistryFormatException | UncheckedIOException exception) {
            ignore(exception);
            return TemplateMutationResult.rejected();
        }
    }

    /**
     * Updates a draft pipeline template descriptor.
     *
     * @param session authenticated caller
     * @param templateId template id
     * @param version draft version
     * @param descriptor replacement descriptor
     * @return mutation result
     */
    public TemplateMutationResult updateTemplate(
            final SubjectSession session,
            final String templateId,
            final int version,
            final PipelineDescriptor descriptor) {
        if (!canManage(session)) {
            audit(PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT, session, "hidden", 0, "DENIED", "HIDDEN", Map.of());
            return TemplateMutationResult.hidden();
        }
        try {
            final PipelineTemplateVersion updated = registryService.updateDraftTemplate(
                    templateId,
                    version,
                    descriptor,
                    registryAuthorization.authorize(session, PipelineOperation.PIPELINE_CATALOG_UPDATE_DRAFT));
            final PipelineTemplateRecord template = registryStore.load(componentRegistry).template(templateId);
            return TemplateMutationResult.success(summary(template, updated, true));
        } catch (final PipelineRegistryFormatException | UncheckedIOException exception) {
            ignore(exception);
            return TemplateMutationResult.rejected();
        }
    }

    /**
     * Activates a draft pipeline template version.
     *
     * @param session authenticated caller
     * @param templateId template id
     * @param version draft version
     * @return mutation result
     */
    public TemplateMutationResult activateTemplate(
            final SubjectSession session,
            final String templateId,
            final int version) {
        return transition(session, templateId, version, PipelineOperation.PIPELINE_CATALOG_ACTIVATE);
    }

    /**
     * Deprecates an active pipeline template version.
     *
     * @param session authenticated caller
     * @param templateId template id
     * @param version active version
     * @return mutation result
     */
    public TemplateMutationResult deprecateTemplate(
            final SubjectSession session,
            final String templateId,
            final int version) {
        return transition(session, templateId, version, PipelineOperation.PIPELINE_CATALOG_DEPRECATE);
    }

    /**
     * Disables an active or deprecated pipeline template version.
     *
     * @param session authenticated caller
     * @param templateId template id
     * @param version template version
     * @return mutation result
     */
    public TemplateMutationResult disableTemplate(
            final SubjectSession session,
            final String templateId,
            final int version) {
        return transition(session, templateId, version, PipelineOperation.PIPELINE_CATALOG_DISABLE);
    }

    /**
     * Verifies that the caller may bind the referenced template and returns a detached snapshot.
     *
     * @param session authenticated caller
     * @param reference template reference
     * @return binding result
     */
    public TemplateBindingResult materializeForBinding(
            final SubjectSession session,
            final PipelineTemplateRef reference) {
        if (!canUseTemplate(session)) {
            audit(PipelineOperation.PIPELINE_INDEX_BIND, session, "hidden", 0, "DENIED", "HIDDEN", Map.of());
            return TemplateBindingResult.hidden();
        }
        try {
            final PipelineTemplateVersion selected = registryStore.load(componentRegistry)
                    .template(reference.pipelineId())
                    .version(reference.version());
            if (!selected.descriptorFingerprint().equals(reference.descriptorFingerprint())) {
                audit(PipelineOperation.PIPELINE_INDEX_BIND, session, "hidden", 0, "FAILURE", "FINGERPRINT_MISMATCH",
                        Map.of());
                return TemplateBindingResult.rejected();
            }
            if (selected.state() != PipelineTemplateState.ACTIVE) {
                audit(PipelineOperation.PIPELINE_INDEX_BIND, session, reference.pipelineId(), reference.version(),
                        "FAILURE", "TEMPLATE_NOT_USABLE", Map.of("state", selected.state().name()));
                return TemplateBindingResult.rejected();
            }
            final PipelineSnapshotDescriptor snapshot = snapshot(reference, selected);
            return new TemplateBindingResult(AdministrationStatus.SUCCESS, AdministrationReason.SUCCESS, snapshot);
        } catch (final PipelineRegistryFormatException | UncheckedIOException exception) {
            ignore(exception);
            audit(PipelineOperation.PIPELINE_INDEX_BIND, session, "hidden", 0, "FAILURE", "UNAVAILABLE", Map.of());
            return TemplateBindingResult.hidden();
        }
    }

    /**
     * Materializes one template reference for an already-authorized index-local binding operation.
     *
     * @param reference template reference
     * @return detached snapshot descriptor
     */
    public PipelineSnapshotDescriptor materializeAuthorizedReference(final PipelineTemplateRef reference) {
        final PipelineTemplateVersion selected = registryStore.load(componentRegistry)
                .template(reference.pipelineId())
                .version(reference.version());
        if (!selected.descriptorFingerprint().equals(reference.descriptorFingerprint())
                || selected.state() != PipelineTemplateState.ACTIVE) {
            throw new PipelineRegistryFormatException("Pipeline template is not usable for binding.");
        }
        return snapshot(reference, selected);
    }

    /**
     * Simulates a stored pipeline template over bounded caller-supplied input.
     *
     * @param session authenticated caller
     * @param templateId template id
     * @param input caller-supplied simulation input
     * @return bounded simulation result
     */
    public SimulationResult simulateTemplate(
            final SubjectSession session,
            final String templateId,
            final String input) {
        if (!canUseTemplate(session)) {
            audit(PipelineOperation.PIPELINE_TEMPLATE_SIMULATE, session, "hidden", 0, "DENIED", "HIDDEN", Map.of());
            return SimulationResult.hidden();
        }
        try {
            final PipelineTemplateRecord template = registryStore.load(componentRegistry).template(templateId);
            final PipelineTemplateVersion selected = template.latestVersion();
            if (selected.state() == PipelineTemplateState.DISABLED) {
                audit(PipelineOperation.PIPELINE_TEMPLATE_SIMULATE, session, template.pipelineId(), selected.version(),
                        "DENIED", "TEMPLATE_NOT_USABLE", Map.of("state", selected.state().name()));
                return SimulationResult.rejected();
            }
            return simulateDescriptor(session, template.pipelineId(), selected.descriptor(), input);
        } catch (final PipelineRegistryFormatException | UncheckedIOException exception) {
            ignore(exception);
            return SimulationResult.hidden();
        }
    }

    /**
     * Simulates a draft descriptor over bounded caller-supplied input.
     *
     * @param session authenticated caller
     * @param descriptor draft descriptor
     * @param input caller-supplied simulation input
     * @return bounded simulation result
     */
    public SimulationResult simulateDescriptor(
            final SubjectSession session,
            final PipelineDescriptor descriptor,
            final String input) {
        if (!canUseTemplate(session)) {
            audit(PipelineOperation.PIPELINE_TEMPLATE_SIMULATE, session, "hidden", 0, "DENIED", "HIDDEN", Map.of());
            return SimulationResult.hidden();
        }
        return simulateDescriptor(session, "descriptor", descriptor, input);
    }

    /**
     * Updates the simulation policy for one registered component.
     *
     * @param session authenticated administrator
     * @param componentId component id
     * @param policy requested policy
     * @return mutation result
     */
    public ComponentPolicyMutationResult updateSimulationPolicy(
            final SubjectSession session,
            final String componentId,
            final SimulationPolicy policy) {
        if (!canManage(session)) {
            audit(PipelineOperation.PIPELINE_COMPONENT_SIMULATION_POLICY, session, "hidden", 0, "DENIED", "HIDDEN",
                    Map.of());
            return ComponentPolicyMutationResult.hidden();
        }
        try {
            final PipelineComponentDescriptor component = componentRegistry.descriptor(componentId);
            final java.util.TreeMap<String, SimulationPolicy> active =
                    new java.util.TreeMap<>(simulationPolicyStore.load());
            if (policy == SimulationPolicy.PROHIBITED) {
                active.put(component.componentId(), SimulationPolicy.PROHIBITED);
            } else {
                active.remove(component.componentId());
            }
            simulationPolicyStore.store(active);
            audit(PipelineOperation.PIPELINE_COMPONENT_SIMULATION_POLICY, session, component.componentId(), 0,
                    "SUCCESS", "UPDATED", Map.of("policy", policy.name()));
            return new ComponentPolicyMutationResult(
                    AdministrationStatus.SUCCESS,
                    AdministrationReason.SUCCESS,
                    componentSummary(component, active));
        } catch (final PipelineRegistryFormatException | IllegalArgumentException | UncheckedIOException exception) {
            ignore(exception);
            audit(PipelineOperation.PIPELINE_COMPONENT_SIMULATION_POLICY, session, "hidden", 0, "FAILURE",
                    "VALIDATION_FAILED", Map.of());
            return ComponentPolicyMutationResult.rejected();
        }
    }

    private TemplateMutationResult transition(
            final SubjectSession session,
            final String templateId,
            final int version,
            final PipelineOperation operation) {
        if (!canManage(session)) {
            audit(operation, session, "hidden", 0, "DENIED", "HIDDEN", Map.of());
            return TemplateMutationResult.hidden();
        }
        try {
            final PipelineOperationAuthorization authorization = registryAuthorization.authorize(session, operation);
            final PipelineTemplateVersion selected;
            if (operation == PipelineOperation.PIPELINE_CATALOG_ACTIVATE) {
                selected = registryService.activateTemplateVersion(templateId, version, authorization);
            } else if (operation == PipelineOperation.PIPELINE_CATALOG_DEPRECATE) {
                selected = registryService.deprecateTemplateVersion(templateId, version, authorization);
            } else {
                selected = registryService.disableTemplateVersion(templateId, version, authorization);
            }
            final PipelineTemplateRecord template = registryStore.load(componentRegistry).template(templateId);
            return TemplateMutationResult.success(summary(template, selected, true));
        } catch (final PipelineRegistryFormatException | UncheckedIOException exception) {
            ignore(exception);
            return TemplateMutationResult.rejected();
        }
    }

    private SimulationResult simulateDescriptor(
            final SubjectSession session,
            final String pipelineId,
            final PipelineDescriptor descriptor,
            final String input) {
        try {
            componentRegistry.validateDescriptor(descriptor);
            final String text = PipelineValidation.validateText(input, "simulationInput", MAX_SIMULATION_INPUT_CHARS, true);
            if (simulationProhibited(descriptor)) {
                audit(PipelineOperation.PIPELINE_TEMPLATE_SIMULATE, session, safePipelineId(pipelineId), 0,
                        "DENIED", "SIMULATION_PROHIBITED", Map.of("descriptorFingerprint",
                                descriptor.fingerprint().value()));
                return new SimulationResult(
                        AdministrationStatus.REJECTED,
                        AdministrationReason.SIMULATION_PROHIBITED,
                        descriptor.fingerprint().value(),
                        0,
                        false,
                        0,
                        List.of(),
                        List.of("SIMULATION_PROHIBITED"));
            }
            final ArrayList<TokenPreview> tokens = new ArrayList<>();
            int index = 0;
            while (index < text.length() && tokens.size() < MAX_SIMULATION_TOKENS) {
                while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
                    index++;
                }
                if (index >= text.length()) {
                    break;
                }
                final int start = index;
                while (index < text.length() && !Character.isWhitespace(text.charAt(index))) {
                    index++;
                }
                String token = text.substring(start, index);
                if (descriptor.tokenFilterComponentIds().contains(FILTER_LOWERCASE)) {
                    token = token.toLowerCase(java.util.Locale.ROOT);
                }
                tokens.add(new TokenPreview(token, start, index, "TERM"));
            }
            final boolean truncated = hasMoreTokens(text, index);
            final int diagnosticCount = truncated ? 1 : 0;
            final List<String> diagnostics = truncated ? List.of("TOKEN_LIMIT_REACHED") : List.of();
            audit(PipelineOperation.PIPELINE_TEMPLATE_SIMULATE, session, safePipelineId(pipelineId), 0,
                    "SUCCESS", "SIMULATED", Map.of(
                            "descriptorFingerprint", descriptor.fingerprint().value(),
                            "tokenCount", Integer.toString(tokens.size()),
                            "truncated", Boolean.toString(truncated),
                            "diagnosticCount", Integer.toString(diagnosticCount)));
            return new SimulationResult(
                    AdministrationStatus.SUCCESS,
                    AdministrationReason.SUCCESS,
                    descriptor.fingerprint().value(),
                    tokens.size(),
                    truncated,
                    diagnosticCount,
                    List.copyOf(tokens),
                    diagnostics);
        } catch (final PipelineRegistryFormatException | IllegalArgumentException | UncheckedIOException exception) {
            ignore(exception);
            audit(PipelineOperation.PIPELINE_TEMPLATE_SIMULATE, session, "hidden", 0, "FAILURE",
                    "VALIDATION_FAILED", Map.of());
            return SimulationResult.rejected();
        }
    }

    private boolean simulationProhibited(final PipelineDescriptor descriptor) {
        final Map<String, SimulationPolicy> policies = simulationPolicyStore.load();
        if (policyFor(descriptor.tokenizerComponentId(), policies) == SimulationPolicy.PROHIBITED) {
            return true;
        }
        for (final String componentId : descriptor.charFilterComponentIds()) {
            if (policyFor(componentId, policies) == SimulationPolicy.PROHIBITED) {
                return true;
            }
        }
        for (final String componentId : descriptor.tokenFilterComponentIds()) {
            if (policyFor(componentId, policies) == SimulationPolicy.PROHIBITED) {
                return true;
            }
        }
        for (final String componentId : descriptor.normalizerComponentIds()) {
            if (policyFor(componentId, policies) == SimulationPolicy.PROHIBITED) {
                return true;
            }
        }
        return false;
    }

    private SimulationPolicy policyFor(final String componentId, final Map<String, SimulationPolicy> policies) {
        componentRegistry.descriptor(componentId);
        return policies.getOrDefault(componentId, SimulationPolicy.ALLOWED);
    }

    private TemplateSummary summary(
            final PipelineTemplateRecord template,
            final PipelineTemplateVersion version,
            final boolean includeDescriptor) {
        final PipelineDescriptor descriptor = version.descriptor();
        final ArrayList<String> components = new ArrayList<>();
        components.add(descriptor.tokenizerComponentId());
        components.addAll(descriptor.charFilterComponentIds());
        components.addAll(descriptor.tokenFilterComponentIds());
        components.addAll(descriptor.normalizerComponentIds());
        return new TemplateSummary(
                template.pipelineId(),
                template.displayName(),
                template.description(),
                version.version(),
                version.state().name(),
                version.descriptorFingerprint().value(),
                descriptor.analyzerId(),
                List.copyOf(components),
                version.state() == PipelineTemplateState.ACTIVE,
                includeDescriptor ? DescriptorSummary.from(descriptor) : null);
    }

    private ComponentSummary componentSummary(
            final PipelineComponentDescriptor descriptor,
            final Map<String, SimulationPolicy> policies) {
        return new ComponentSummary(
                descriptor.componentId(),
                descriptor.kind().name(),
                descriptor.behaviorVersion(),
                descriptor.allowedOptionIds(),
                descriptor.descriptorFingerprint().value(),
                false,
                false,
                policies.getOrDefault(descriptor.componentId(), SimulationPolicy.ALLOWED).name());
    }

    private PipelineSnapshotDescriptor snapshot(
            final PipelineTemplateRef reference,
            final PipelineTemplateVersion selected) {
        return new PipelineSnapshotDescriptor(
                selected.descriptor(),
                selected.descriptorFingerprint(),
                new PipelineSnapshotOrigin(
                        reference.pipelineId(),
                        reference.version(),
                        selected.descriptorFingerprint(),
                        selected.descriptorFingerprint(),
                        clock.instant(),
                        false));
    }

    private boolean canView(final SubjectSession session) {
        final Set<IdentityPermission> permissions = session.identityPermissions();
        return permissions.contains(IdentityPermission.SERVER_ADMIN)
                || permissions.contains(IdentityPermission.SECURITY_ADMIN)
                || permissions.contains(IdentityPermission.PIPELINE_MANAGE)
                || permissions.contains(IdentityPermission.INDEX_CREATE)
                || permissions.contains(IdentityPermission.INDEX_CONFIGURE_PIPELINE);
    }

    private boolean canUseTemplate(final SubjectSession session) {
        return canView(session);
    }

    private boolean canManage(final SubjectSession session) {
        final Set<IdentityPermission> permissions = session.identityPermissions();
        return permissions.contains(IdentityPermission.SERVER_ADMIN)
                || permissions.contains(IdentityPermission.PIPELINE_MANAGE);
    }

    private void audit(
            final PipelineOperation operation,
            final SubjectSession session,
            final String pipelineId,
            final int version,
            final String outcome,
            final String reason,
            final Map<String, String> payload) {
        auditSink.record(new PipelineAuditEvent(
                clock.instant(),
                operation,
                session.subjectId(),
                safePipelineId(pipelineId),
                Math.max(0, version),
                outcome,
                reason,
                payload));
    }

    private static boolean hasMoreTokens(final String text, final int start) {
        for (int index = start; index < text.length(); index++) {
            if (!Character.isWhitespace(text.charAt(index))) {
                return true;
            }
        }
        return false;
    }

    private static String safePipelineId(final String pipelineId) {
        try {
            return PipelineValidation.validatePipelineId(pipelineId);
        } catch (final PipelineRegistryFormatException exception) {
            ignore(exception);
            return "hidden";
        }
    }

    private static void ignore(final Exception exception) {
        Objects.requireNonNull(exception, "exception");
    }

    /**
     * Closed administration status for pipeline operations.
     */
    public enum AdministrationStatus {
        /**
         * The operation completed and the response may contain the requested safe DTO payload.
         */
        SUCCESS,
        /**
         * The caller is not authorized; route adapters must preserve hidden/non-disclosing behavior.
         */
        DENIED,
        /**
         * The request was authorized but rejected by validation, lifecycle, or policy rules.
         */
        REJECTED
    }

    /**
     * Closed administration reason for pipeline operations.
     */
    public enum AdministrationReason {
        /**
         * The operation completed without a pipeline administration error.
         */
        SUCCESS,
        /**
         * The target or route capability is intentionally hidden from the caller.
         */
        HIDDEN,
        /**
         * The descriptor, template reference, or lifecycle request was invalid or not usable.
         */
        DESCRIPTOR_REJECTED,
        /**
         * The descriptor contains at least one component whose simulation policy is prohibited.
         */
        SIMULATION_PROHIBITED
    }

    /**
     * Simulation policy for a registered component.
     */
    public enum SimulationPolicy {
        /**
         * The component may participate in bounded caller-visible simulation.
         */
        ALLOWED,
        /**
         * The component must deny simulation for any descriptor that uses it.
         */
        PROHIBITED
    }

    /**
     * Safe component inventory result.
     *
     * @param status operation status
     * @param reason operation reason
     * @param components safe components
     */
    public record ComponentInventoryResult(
            AdministrationStatus status,
            AdministrationReason reason,
            List<ComponentSummary> components) {

        static ComponentInventoryResult hidden() {
            return new ComponentInventoryResult(AdministrationStatus.DENIED, AdministrationReason.HIDDEN, List.of());
        }
    }

    /**
     * Safe component summary.
     *
     * @param componentId component id
     * @param kind component kind
     * @param behaviorVersion behavior version
     * @param allowedOptionIds allowed option ids
     * @param descriptorFingerprint component descriptor fingerprint
     * @param deprecated whether deprecated
     * @param disabled whether disabled
     * @param simulationPolicy simulation policy
     */
    public record ComponentSummary(
            String componentId,
            String kind,
            String behaviorVersion,
            List<String> allowedOptionIds,
            String descriptorFingerprint,
            boolean deprecated,
            boolean disabled,
            String simulationPolicy) {
    }

    /**
     * Safe template inventory result.
     *
     * @param status operation status
     * @param reason operation reason
     * @param templates safe template summaries
     */
    public record TemplateInventoryResult(
            AdministrationStatus status,
            AdministrationReason reason,
            List<TemplateSummary> templates) {

        static TemplateInventoryResult hidden() {
            return new TemplateInventoryResult(AdministrationStatus.DENIED, AdministrationReason.HIDDEN, List.of());
        }
    }

    /**
     * Safe template detail result.
     *
     * @param status operation status
     * @param reason operation reason
     * @param template safe template summary
     */
    public record TemplateDetailResult(
            AdministrationStatus status,
            AdministrationReason reason,
            TemplateSummary template) {

        static TemplateDetailResult hidden() {
            return new TemplateDetailResult(AdministrationStatus.DENIED, AdministrationReason.HIDDEN, null);
        }
    }

    /**
     * Safe template mutation result.
     *
     * @param status operation status
     * @param reason operation reason
     * @param template mutated template summary
     */
    public record TemplateMutationResult(
            AdministrationStatus status,
            AdministrationReason reason,
            TemplateSummary template) {

        static TemplateMutationResult success(final TemplateSummary template) {
            return new TemplateMutationResult(AdministrationStatus.SUCCESS, AdministrationReason.SUCCESS, template);
        }

        static TemplateMutationResult hidden() {
            return new TemplateMutationResult(AdministrationStatus.DENIED, AdministrationReason.HIDDEN, null);
        }

        static TemplateMutationResult rejected() {
            return new TemplateMutationResult(
                    AdministrationStatus.REJECTED,
                    AdministrationReason.DESCRIPTOR_REJECTED,
                    null);
        }
    }

    /**
     * Safe template binding result.
     *
     * @param status operation status
     * @param reason operation reason
     * @param snapshot detached snapshot descriptor, present only on success
     */
    public record TemplateBindingResult(
            AdministrationStatus status,
            AdministrationReason reason,
            PipelineSnapshotDescriptor snapshot) {

        static TemplateBindingResult hidden() {
            return new TemplateBindingResult(AdministrationStatus.DENIED, AdministrationReason.HIDDEN, null);
        }

        static TemplateBindingResult rejected() {
            return new TemplateBindingResult(
                    AdministrationStatus.REJECTED,
                    AdministrationReason.DESCRIPTOR_REJECTED,
                    null);
        }
    }

    /**
     * Safe template summary.
     *
     * @param templateId template id
     * @param displayName display name
     * @param description description
     * @param version version
     * @param state lifecycle state
     * @param descriptorFingerprint descriptor fingerprint
     * @param analyzerId analyzer id
     * @param componentIds safe component ids
     * @param usableForNewBinding whether usable for new binding
     * @param descriptor descriptor summary when requested
     */
    public record TemplateSummary(
            String templateId,
            String displayName,
            String description,
            int version,
            String state,
            String descriptorFingerprint,
            String analyzerId,
            List<String> componentIds,
            boolean usableForNewBinding,
            DescriptorSummary descriptor) {
    }

    /**
     * Safe descriptor summary.
     *
     * @param analyzerName analyzer name
     * @param tokenizerComponentId tokenizer component id
     * @param tokenFilterComponentIds token filter component ids
     * @param languageTag language tag
     * @param caseFolding case folding
     * @param stemming stemming
     */
    public record DescriptorSummary(
            String analyzerName,
            String tokenizerComponentId,
            List<String> tokenFilterComponentIds,
            String languageTag,
            String caseFolding,
            String stemming) {

        static DescriptorSummary from(final PipelineDescriptor descriptor) {
            return new DescriptorSummary(
                    descriptor.analyzerName(),
                    descriptor.tokenizerComponentId(),
                    descriptor.tokenFilterComponentIds(),
                    descriptor.languageTag(),
                    descriptor.caseFolding(),
                    descriptor.stemming());
        }
    }

    /**
     * Safe simulation result.
     *
     * @param status operation status
     * @param reason operation reason
     * @param descriptorFingerprint descriptor fingerprint
     * @param tokenCount returned token count
     * @param truncated whether output was truncated
     * @param diagnosticCount diagnostic count
     * @param tokens bounded token previews
     * @param diagnostics bounded diagnostic codes
     */
    public record SimulationResult(
            AdministrationStatus status,
            AdministrationReason reason,
            String descriptorFingerprint,
            int tokenCount,
            boolean truncated,
            int diagnosticCount,
            List<TokenPreview> tokens,
            List<String> diagnostics) {

        static SimulationResult hidden() {
            return new SimulationResult(
                    AdministrationStatus.DENIED,
                    AdministrationReason.HIDDEN,
                    "",
                    0,
                    false,
                    0,
                    List.of(),
                    List.of());
        }

        static SimulationResult rejected() {
            return new SimulationResult(
                    AdministrationStatus.REJECTED,
                    AdministrationReason.DESCRIPTOR_REJECTED,
                    "",
                    0,
                    false,
                    0,
                    List.of(),
                    List.of());
        }
    }

    /**
     * Bounded simulation token preview.
     *
     * @param token token text
     * @param startOffset input start offset
     * @param endOffset input end offset
     * @param kind token kind
     */
    public record TokenPreview(String token, int startOffset, int endOffset, String kind) {
    }

    /**
     * Safe component simulation policy mutation result.
     *
     * @param status operation status
     * @param reason operation reason
     * @param component safe component summary
     */
    public record ComponentPolicyMutationResult(
            AdministrationStatus status,
            AdministrationReason reason,
            ComponentSummary component) {

        static ComponentPolicyMutationResult hidden() {
            return new ComponentPolicyMutationResult(AdministrationStatus.DENIED, AdministrationReason.HIDDEN, null);
        }

        static ComponentPolicyMutationResult rejected() {
            return new ComponentPolicyMutationResult(
                    AdministrationStatus.REJECTED,
                    AdministrationReason.DESCRIPTOR_REJECTED,
                    null);
        }
    }
}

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

package org.egothor.server.internal.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerRuntimeMode;

/**
 * Public-internal administration adapter for T6 external identity bindings.
 *
 * <p>The adapter is used by the T14 security-administration service after authorization has been
 * established. It keeps package-private external evidence records inside the identity package and
 * exposes only bounded request and summary records to other server control-plane packages.</p>
 *
 * <p>Instances are stateless apart from their repository and clock references. Thread-safety is
 * delegated to the supplied {@link IdentityRepository}; returned summaries are immutable.</p>
 */
public final class ExternalIdentityBindingAdministrationService {

    private static final String AUTHORIZATION_FINGERPRINT_DOMAIN =
            "egothor-external-binding-admin-authorization-v1";

    private final IdentityRepository repository;
    private final ExternalIdentityBindingService bindingService;

    /**
     * Creates an administration adapter.
     *
     * @param repository identity repository containing provider descriptors and mappings
     * @param clock deterministic operation clock
     */
    public ExternalIdentityBindingAdministrationService(
            final IdentityRepository repository,
            final Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository");
        final AuthenticationRuntimeContext runtimeContext = AuthenticationRuntimeContext.of(
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                Objects.requireNonNull(clock, "clock"),
                java.util.Map.of());
        this.bindingService = new ExternalIdentityBindingService(repository, runtimeContext);
    }

    /**
     * Lists safe summaries for all configured external identity bindings.
     *
     * @return immutable safe binding summaries
     */
    public List<ExternalIdentityBindingAdministrationSummary> listBindings() {
        final List<ExternalIdentityMappingRecord> mappings = repository.load().externalMappings();
        final ArrayList<ExternalIdentityBindingAdministrationSummary> summaries =
                new ArrayList<>(mappings.size());
        for (final ExternalIdentityMappingRecord mapping : mappings) {
            summaries.add(ExternalIdentityBindingAdministrationSummary.fromRecord(mapping));
        }
        summaries.sort(java.util.Comparator.comparing(ExternalIdentityBindingAdministrationSummary::mappingId));
        return List.copyOf(summaries);
    }

    /**
     * Creates an explicit external evidence binding for an enabled local subject.
     *
     * @param subjectId local subject identifier
     * @param request normalized external evidence
     * @param actorSubjectId authorized administrative actor
     * @return safe summary of the created binding
     */
    public ExternalIdentityBindingAdministrationSummary createBinding(
            final String subjectId,
            final ExternalIdentityBindingAdministrationRequest request,
            final String actorSubjectId) {
        final ExternalIdentityEvidence evidence = Objects.requireNonNull(request, "request").evidence();
        final IdentityOperationAuthorization authorization = authorization(
                IdentityOperation.CREATE_EXTERNAL_BINDING,
                actorSubjectId,
                subjectId,
                null,
                evidence.toSummary());
        return ExternalIdentityBindingAdministrationSummary.fromRecord(
                bindingService.createBinding(subjectId, evidence, authorization));
    }

    /**
     * Replaces normalized evidence and target subject for an existing binding.
     *
     * @param mappingId binding identifier
     * @param subjectId local subject identifier
     * @param request replacement normalized evidence
     * @param actorSubjectId authorized administrative actor
     * @return safe summary of the updated binding
     */
    public ExternalIdentityBindingAdministrationSummary updateBinding(
            final String mappingId,
            final String subjectId,
            final ExternalIdentityBindingAdministrationRequest request,
            final String actorSubjectId) {
        final ExternalIdentityEvidence evidence = Objects.requireNonNull(request, "request").evidence();
        final IdentityOperationAuthorization authorization = authorization(
                IdentityOperation.UPDATE_EXTERNAL_BINDING,
                actorSubjectId,
                subjectId,
                mappingId,
                evidence.toSummary());
        return ExternalIdentityBindingAdministrationSummary.fromRecord(
                bindingService.updateBinding(mappingId, subjectId, evidence, authorization));
    }

    /**
     * Disables an existing external identity binding.
     *
     * @param mappingId binding identifier
     * @param actorSubjectId authorized administrative actor
     * @return safe summary of the disabled binding
     */
    public ExternalIdentityBindingAdministrationSummary disableBinding(
            final String mappingId,
            final String actorSubjectId) {
        final ExternalIdentityMappingRecord existing = mapping(mappingId);
        final IdentityOperationAuthorization authorization = authorization(
                IdentityOperation.DISABLE_EXTERNAL_BINDING,
                actorSubjectId,
                existing.subjectId(),
                mappingId,
                existing.evidenceSummary());
        bindingService.disableBinding(mappingId, authorization);
        return ExternalIdentityBindingAdministrationSummary.fromRecord(existing.withEnabled(false));
    }

    private ExternalIdentityMappingRecord mapping(final String mappingId) {
        final String id = IdentityValidation.validateMachineId(mappingId, "mappingId");
        for (final ExternalIdentityMappingRecord mapping : repository.load().externalMappings()) {
            if (mapping.mappingId().equals(id)) {
                return mapping;
            }
        }
        throw new IdentityRepositoryFormatException("External binding does not exist.");
    }

    private static IdentityOperationAuthorization authorization(
            final IdentityOperation operation,
            final String actorSubjectId,
            final String subjectId,
            final String mappingId,
            final BindingEvidenceSummary evidence) {
        final String actor = IdentityValidation.validateSubjectId(actorSubjectId);
        return new IdentityOperationAuthorization(
                true,
                operation,
                actor,
                BindingAuthorizationKind.ADMIN_APPROVED,
                authorizationFingerprint(operation, actor, subjectId, mappingId, evidence));
    }

    private static String authorizationFingerprint(
            final IdentityOperation operation,
            final String actorSubjectId,
            final String subjectId,
            final String mappingId,
            final BindingEvidenceSummary evidence) {
        final StringBuilder canonical = new StringBuilder(512);
        canonical.append(AUTHORIZATION_FINGERPRINT_DOMAIN).append('\n');
        appendCanonical(canonical, "operation", operation.name());
        appendCanonical(canonical, "actorSubjectId", actorSubjectId);
        appendCanonical(canonical, "subjectId", subjectId);
        appendCanonical(canonical, "mappingId", mappingId);
        appendCanonical(canonical, "evidenceFingerprint", ExternalIdentityBindingService.evidenceFingerprint(evidence));
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return "sha256:" + HexFormat.of().formatHex(
                    digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 message digest is unavailable.", exception);
        }
    }

    private static void appendCanonical(
            final StringBuilder canonical,
            final String fieldName,
            final String value) {
        canonical.append(fieldName).append('=');
        if (value == null) {
            canonical.append("-1");
        } else {
            canonical.append(value.length()).append(':').append(value);
        }
        canonical.append('\n');
    }
}

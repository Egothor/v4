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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Immutable in-memory snapshot of the T6a local identity repository.
 *
 * <p>Disabled subjects may carry syntactically valid staged role and group identifiers, but enabled
 * subjects require existing enabled role and group records. External mappings always require an
 * existing provider descriptor with matching evidence schema and kind; enabled mappings additionally
 * require an enabled provider and enabled local subject.</p>
 *
 * @param repositoryId stable local identity repository identifier
 * @param sequence monotonic local sequence used for stale-write rejection
 * @param subjects subject records
 * @param groups group records
 * @param roles configurable role records
 * @param apiKeyCredentials API-key verifier records
 * @param localPasswordCredentials local username/password/MFA verifier records
 * @param externalProviders external provider descriptors
 * @param externalMappings external identity mappings
 * @param sessionAssurancePolicies durable session assurance reduction policies
 * @param localAccountRecoveries verifier-only local account recovery records
 * @param externalEnrollmentPolicies external enrollment policy records
 * @param pendingExternalEnrollments pending external enrollment records
 * @param documentServerDomainPermissionPolicies document-server domain permission policy records
 */
public record IdentityRepositorySnapshot(
        String repositoryId,
        long sequence,
        List<IdentitySubjectRecord> subjects,
        List<IdentityGroupRecord> groups,
        List<IdentityRoleRecord> roles,
        List<ApiKeyCredentialRecord> apiKeyCredentials,
        List<LocalPasswordCredentialRecord> localPasswordCredentials,
        List<ExternalProviderDescriptorRecord> externalProviders,
        List<ExternalIdentityMappingRecord> externalMappings,
        List<SessionAssurancePolicyRecord> sessionAssurancePolicies,
        List<LocalAccountRecoveryRecord> localAccountRecoveries,
        List<ExternalEnrollmentPolicyRecord> externalEnrollmentPolicies,
        List<PendingExternalEnrollmentRecord> pendingExternalEnrollments,
        List<DocumentServerDomainPermissionPolicyRecord> documentServerDomainPermissionPolicies) {

    static final String FORMAT = "egothor-server-identity";
    static final int VERSION = 2;

    /**
     * Creates a validated immutable identity repository snapshot.
     */
    public IdentityRepositorySnapshot {
        repositoryId = IdentityValidation.validateRepositoryId(repositoryId);
        sequence = IdentityValidation.validateNonNegativeLong(sequence, "sequence");
        subjects = sorted(subjects, Comparator.comparing(IdentitySubjectRecord::subjectId), "subjects");
        groups = sorted(groups, Comparator.comparing(IdentityGroupRecord::groupId), "groups");
        roles = sorted(roles, Comparator.comparing(IdentityRoleRecord::roleId), "roles");
        apiKeyCredentials = sorted(
                apiKeyCredentials,
                Comparator.comparing(ApiKeyCredentialRecord::credentialId),
                "apiKeyCredentials");
        localPasswordCredentials = sorted(
                localPasswordCredentials,
                Comparator.comparing(LocalPasswordCredentialRecord::credentialId),
                "localPasswordCredentials");
        externalProviders = sorted(
                externalProviders,
                Comparator.comparing(ExternalProviderDescriptorRecord::providerId),
                "externalProviders");
        externalMappings = sorted(
                externalMappings,
                Comparator.comparing(ExternalIdentityMappingRecord::mappingId),
                "externalMappings");
        sessionAssurancePolicies = sorted(
                sessionAssurancePolicies,
                Comparator.comparing(SessionAssurancePolicyRecord::policyId),
                "sessionAssurancePolicies");
        localAccountRecoveries = sorted(
                localAccountRecoveries,
                Comparator.comparing(LocalAccountRecoveryRecord::recoveryId),
                "localAccountRecoveries");
        externalEnrollmentPolicies = sorted(
                externalEnrollmentPolicies,
                Comparator.comparing(ExternalEnrollmentPolicyRecord::policyId),
                "externalEnrollmentPolicies");
        pendingExternalEnrollments = sorted(
                pendingExternalEnrollments,
                Comparator.comparing(PendingExternalEnrollmentRecord::enrollmentId),
                "pendingExternalEnrollments");
        documentServerDomainPermissionPolicies = sorted(
                documentServerDomainPermissionPolicies,
                Comparator.comparing(DocumentServerDomainPermissionPolicyRecord::domainId),
                "documentServerDomainPermissionPolicies");
        validateConsistency(
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    /**
     * Creates a validated immutable identity repository snapshot without document-server domain
     * permission policy records.
     *
     * @param repositoryId stable local identity repository identifier
     * @param sequence monotonic local sequence used for stale-write rejection
     * @param subjects subject records
     * @param groups group records
     * @param roles configurable role records
     * @param apiKeyCredentials API-key verifier records
     * @param localPasswordCredentials local username/password/MFA verifier records
     * @param externalProviders external provider descriptors
     * @param externalMappings external identity mappings
     * @param sessionAssurancePolicies durable session assurance reduction policies
     * @param localAccountRecoveries verifier-only local account recovery records
     * @param externalEnrollmentPolicies external enrollment policy records
     * @param pendingExternalEnrollments pending external enrollment records
     */
    public IdentityRepositorySnapshot(
            final String repositoryId,
            final long sequence,
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityGroupRecord> groups,
            final List<IdentityRoleRecord> roles,
            final List<ApiKeyCredentialRecord> apiKeyCredentials,
            final List<LocalPasswordCredentialRecord> localPasswordCredentials,
            final List<ExternalProviderDescriptorRecord> externalProviders,
            final List<ExternalIdentityMappingRecord> externalMappings,
            final List<SessionAssurancePolicyRecord> sessionAssurancePolicies,
            final List<LocalAccountRecoveryRecord> localAccountRecoveries,
            final List<ExternalEnrollmentPolicyRecord> externalEnrollmentPolicies,
            final List<PendingExternalEnrollmentRecord> pendingExternalEnrollments) {
        this(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                List.of());
    }

    /**
     * Returns redacted API-key credential summaries for administrative lifecycle inventory.
     *
     * <p>The returned summaries omit verifier salts, verifier values, verifier-secret references,
     * plaintext bearer tokens, provider custody paths, and authentication implementation details.</p>
     *
     * @return immutable redacted API-key credential summaries
     */
    public List<ApiKeyCredentialSummary> apiKeyCredentialSummaries() {
        final ArrayList<ApiKeyCredentialSummary> summaries = new ArrayList<>(apiKeyCredentials.size());
        for (final ApiKeyCredentialRecord credential : apiKeyCredentials) {
            summaries.add(new ApiKeyCredentialSummary(
                    credential.credentialId(),
                    credential.subjectId(),
                    credential.enabled(),
                    credential.notBefore(),
                    credential.notAfter()));
        }
        return List.copyOf(summaries);
    }

    /**
     * Reports whether this snapshot contains an enabled external provider with the supplied
     * deployment identifier.
     *
     * <p>The method intentionally returns only a boolean so anonymous capability-discovery routes
     * can enable safe UI affordances without exposing provider descriptors, policy attributes,
     * fingerprints, claim mapping internals, or custody details.</p>
     *
     * @param providerId provider identifier to check
     * @return {@code true} when the provider exists and is enabled
     */
    public boolean hasEnabledExternalProvider(final String providerId) {
        final String normalized = IdentityValidation.validateMachineId(providerId, "providerId");
        for (final ExternalProviderDescriptorRecord provider : externalProviders) {
            if (provider.enabled() && provider.providerId().equals(normalized)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reports whether this snapshot contains an enabled OIDC proxy provider descriptor for the
     * I15 NGINX OSS plus oauth2-proxy normalized evidence model.
     *
     * <p>The check is intentionally stricter than plain provider-id existence. Anonymous
     * capability discovery may enable browser provider buttons only when the matching descriptor
     * declares the provider kind, evidence schema, and evidence type expected by the route-backed
     * trusted-proxy OIDC integration.</p>
     *
     * @param providerId provider identifier to check
     * @return {@code true} when the provider is enabled and OIDC proxy compatible
     */
    public boolean hasEnabledOidcProxyProvider(final String providerId) {
        final String normalized = IdentityValidation.validateMachineId(providerId, "providerId");
        for (final ExternalProviderDescriptorRecord provider : externalProviders) {
            if (oidcProxyProvider(provider, normalized)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reports whether this snapshot contains an enabled SAML sidecar provider descriptor for a
     * selected concrete NGINX OSS plus SAML SP sidecar normalized evidence model.
     *
     * <p>The check is intentionally stricter than plain provider-id existence. Browser SAML
     * sign-in may be offered only when the matching descriptor declares the sidecar-owned SAML
     * provider kind, the EGOTHOR sidecar normalized evidence schema, and the evidence type emitted
     * by the NGINX OSS sidecar integration.</p>
     *
     * @param providerId provider identifier to check
     * @return {@code true} only when the provider descriptor matches the sidecar SAML evidence model
     */
    public boolean hasEnabledSamlSidecarProvider(final String providerId) {
        final String normalized = IdentityValidation.validateMachineId(providerId, "providerId");
        for (final ExternalProviderDescriptorRecord provider : externalProviders) {
            if (samlSidecarProvider(provider, normalized)) {
                return true;
            }
        }
        return false;
    }

    ExternalIdentityMappingRecord enabledExternalMappingForSession(
            final String providerId,
            final String stableExternalSubjectId,
            final String subjectId) {
        final String validatedProviderId = IdentityValidation.validateMachineId(providerId, "providerId");
        final String validatedExternalSubjectId = IdentityValidation.validateExternalSubjectId(stableExternalSubjectId);
        final String validatedSubjectId = IdentityValidation.validateSubjectId(subjectId);
        for (final ExternalIdentityMappingRecord mapping : externalMappings) {
            if (mapping.enabled()
                    && mapping.providerId().equals(validatedProviderId)
                    && mapping.stableExternalSubjectId().equals(validatedExternalSubjectId)
                    && mapping.subjectId().equals(validatedSubjectId)) {
                return mapping;
            }
        }
        return null;
    }

    boolean hasEnabledExternalSessionMapping(
            final String mappingId,
            final String subjectId,
            final String providerId) {
        final String validatedMappingId = IdentityValidation.validateMachineId(mappingId, "mappingId");
        final String validatedSubjectId = IdentityValidation.validateSubjectId(subjectId);
        final String validatedProviderId = IdentityValidation.validateMachineId(providerId, "providerId");
        for (final ExternalIdentityMappingRecord mapping : externalMappings) {
            if (mapping.enabled()
                    && mapping.mappingId().equals(validatedMappingId)
                    && mapping.subjectId().equals(validatedSubjectId)
                    && mapping.providerId().equals(validatedProviderId)
                    && hasEnabledExternalSessionProvider(
                            validatedProviderId,
                            mapping.evidenceSummary().evidenceKindId(),
                            mapping.evidenceSummary().evidenceSchemaId())) {
                return true;
            }
        }
        return false;
    }

    private boolean hasEnabledExternalSessionProvider(
            final String providerId,
            final String evidenceKindId,
            final String evidenceSchemaId) {
        if ("OIDC_AUTHENTICATED_SUBJECT".equals(evidenceKindId)
                && "egothor-oauth2-proxy-oidc-v1".equals(evidenceSchemaId)) {
            return hasEnabledOidcProxyProvider(providerId);
        }
        if ("SAML_AUTHENTICATED_SUBJECT".equals(evidenceKindId)
                && "egothor-saml-sidecar-v1".equals(evidenceSchemaId)) {
            return hasEnabledSamlSidecarProvider(providerId);
        }
        return false;
    }

    private static boolean oidcProxyProvider(
            final ExternalProviderDescriptorRecord provider,
            final String providerId) {
        return provider.providerId().equals(providerId)
                && provider.enabled()
                && "oidc".equals(provider.providerKindId())
                && "egothor-oauth2-proxy-oidc-v1".equals(provider.evidenceSchemaId())
                && provider.supportedEvidenceTypes().contains("OIDC_AUTHENTICATED_SUBJECT");
    }

    private static boolean samlSidecarProvider(
            final ExternalProviderDescriptorRecord provider,
            final String providerId) {
        return provider.providerId().equals(providerId)
                && provider.enabled()
                && "saml".equals(provider.providerKindId())
                && "egothor-saml-sidecar-v1".equals(provider.evidenceSchemaId())
                && provider.supportedEvidenceTypes().contains("SAML_AUTHENTICATED_SUBJECT");
    }

    /**
     * Creates a validated immutable identity repository snapshot without external enrollment
     * records.
     *
     * <p>This constructor preserves compatibility for call sites that predate the external
     * enrollment policy sections. New enrollment-aware code should use the canonical
     * constructor.</p>
     *
     * @param repositoryId stable local identity repository identifier
     * @param sequence monotonic local sequence used for stale-write rejection
     * @param subjects subject records
     * @param groups group records
     * @param roles configurable role records
     * @param apiKeyCredentials API-key verifier records
     * @param localPasswordCredentials local username/password/MFA verifier records
     * @param externalProviders external provider descriptors
     * @param externalMappings external identity mappings
     * @param sessionAssurancePolicies durable session assurance reduction policies
     * @param localAccountRecoveries verifier-only local account recovery records
     */
    public IdentityRepositorySnapshot(
            final String repositoryId,
            final long sequence,
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityGroupRecord> groups,
            final List<IdentityRoleRecord> roles,
            final List<ApiKeyCredentialRecord> apiKeyCredentials,
            final List<LocalPasswordCredentialRecord> localPasswordCredentials,
            final List<ExternalProviderDescriptorRecord> externalProviders,
            final List<ExternalIdentityMappingRecord> externalMappings,
            final List<SessionAssurancePolicyRecord> sessionAssurancePolicies,
            final List<LocalAccountRecoveryRecord> localAccountRecoveries) {
        this(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                List.of(),
                List.of());
    }

    /**
     * Creates a validated immutable identity repository snapshot without local recovery records.
     *
     * <p>This constructor preserves compatibility for call sites that predate the recovery record
     * section. New recovery-aware code should use the canonical constructor.</p>
     *
     * @param repositoryId stable local identity repository identifier
     * @param sequence monotonic local sequence used for stale-write rejection
     * @param subjects subject records
     * @param groups group records
     * @param roles configurable role records
     * @param apiKeyCredentials API-key verifier records
     * @param localPasswordCredentials local username/password/MFA verifier records
     * @param externalProviders external provider descriptors
     * @param externalMappings external identity mappings
     * @param sessionAssurancePolicies durable session assurance reduction policies
     */
    public IdentityRepositorySnapshot(
            final String repositoryId,
            final long sequence,
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityGroupRecord> groups,
            final List<IdentityRoleRecord> roles,
            final List<ApiKeyCredentialRecord> apiKeyCredentials,
            final List<LocalPasswordCredentialRecord> localPasswordCredentials,
            final List<ExternalProviderDescriptorRecord> externalProviders,
            final List<ExternalIdentityMappingRecord> externalMappings,
            final List<SessionAssurancePolicyRecord> sessionAssurancePolicies) {
        this(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                List.of());
    }

    /**
     * Creates a snapshot without session assurance policies.
     *
     * @param repositoryId stable local identity repository identifier
     * @param sequence monotonic local sequence used for stale-write rejection
     * @param subjects subject records
     * @param groups group records
     * @param roles configurable role records
     * @param apiKeyCredentials API-key verifier records
     * @param localPasswordCredentials local username/password/MFA verifier records
     * @param externalProviders external provider descriptors
     * @param externalMappings external identity mappings
     */
    public IdentityRepositorySnapshot(
            final String repositoryId,
            final long sequence,
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityGroupRecord> groups,
            final List<IdentityRoleRecord> roles,
            final List<ApiKeyCredentialRecord> apiKeyCredentials,
            final List<LocalPasswordCredentialRecord> localPasswordCredentials,
            final List<ExternalProviderDescriptorRecord> externalProviders,
            final List<ExternalIdentityMappingRecord> externalMappings) {
        this(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                List.of(),
                List.of());
    }

    static IdentityRepositorySnapshot createEmpty() {
        return new IdentityRepositorySnapshot(
                IdentityValidation.newRepositoryId(),
                0L,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    IdentityRepositorySnapshot withNextSequence() {
        return new IdentityRepositorySnapshot(
                repositoryId,
                Math.addExact(sequence, 1L),
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withSubject(final IdentitySubjectRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                replace(subjects, record, IdentitySubjectRecord::subjectId, record.subjectId()),
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withGroup(final IdentityGroupRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                replace(groups, record, IdentityGroupRecord::groupId, record.groupId()),
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withRole(final IdentityRoleRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                replace(roles, record, IdentityRoleRecord::roleId, record.roleId()),
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withApiKeyCredential(final ApiKeyCredentialRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                replace(apiKeyCredentials, record, ApiKeyCredentialRecord::credentialId, record.credentialId()),
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withLocalPasswordCredential(final LocalPasswordCredentialRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                replace(localPasswordCredentials, record, LocalPasswordCredentialRecord::credentialId,
                        record.credentialId()),
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withExternalProvider(final ExternalProviderDescriptorRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                replace(externalProviders, record, ExternalProviderDescriptorRecord::providerId, record.providerId()),
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withExternalMapping(final ExternalIdentityMappingRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                replace(externalMappings, record, ExternalIdentityMappingRecord::mappingId, record.mappingId()),
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withSessionAssurancePolicy(final SessionAssurancePolicyRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                replace(sessionAssurancePolicies, record, SessionAssurancePolicyRecord::policyId, record.policyId()),
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withLocalAccountRecovery(final LocalAccountRecoveryRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                replace(localAccountRecoveries, record, LocalAccountRecoveryRecord::recoveryId, record.recoveryId()),
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withExternalEnrollmentPolicy(final ExternalEnrollmentPolicyRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                replace(externalEnrollmentPolicies, record, ExternalEnrollmentPolicyRecord::policyId,
                        record.policyId()),
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withDocumentServerDomainPermissionPolicy(
            final DocumentServerDomainPermissionPolicyRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                replace(documentServerDomainPermissionPolicies, record,
                        DocumentServerDomainPermissionPolicyRecord::domainId, record.domainId()));
    }

    IdentityRepositorySnapshot withPendingExternalEnrollment(final PendingExternalEnrollmentRecord record) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                replace(pendingExternalEnrollments, record, PendingExternalEnrollmentRecord::enrollmentId,
                        record.enrollmentId()),
                documentServerDomainPermissionPolicies);
    }

    IdentityRepositorySnapshot withSubjectMappingAndPending(
            final IdentitySubjectRecord subject,
            final ExternalIdentityMappingRecord mapping,
            final PendingExternalEnrollmentRecord enrollment) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                replace(subjects, subject, IdentitySubjectRecord::subjectId, subject.subjectId()),
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                replace(externalMappings, mapping, ExternalIdentityMappingRecord::mappingId, mapping.mappingId()),
                sessionAssurancePolicies,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                enrollment == null
                        ? pendingExternalEnrollments
                        : replace(pendingExternalEnrollments, enrollment,
                                PendingExternalEnrollmentRecord::enrollmentId, enrollment.enrollmentId()),
                documentServerDomainPermissionPolicies);
    }

    /**
     * Returns a subject by identifier.
     *
     * @param subjectId subject identifier
     * @return the matching subject, or {@code null} when no such subject exists
     */
    public IdentitySubjectRecord subject(final String subjectId) {
        final String id = IdentityValidation.validateSubjectId(subjectId);
        for (final IdentitySubjectRecord subject : subjects) {
            if (subject.subjectId().equals(id)) {
                return subject;
            }
        }
        return null;
    }

    /**
     * Returns a document-server domain permission policy by document-store domain identifier.
     *
     * @param domainId document-store domain identifier
     * @return matching policy, or {@code null} when no policy exists
     */
    public DocumentServerDomainPermissionPolicyRecord documentServerDomainPermissionPolicy(final String domainId) {
        final String id = IdentityValidation.validateMachineId(domainId, "documentStoreDomainId");
        for (final DocumentServerDomainPermissionPolicyRecord policy : documentServerDomainPermissionPolicies) {
            if (policy.domainId().equals(id)) {
                return policy;
            }
        }
        return null;
    }

    ExternalIdentityMappingRecord resolveExternalMapping(
            final String providerId,
            final String stableExternalSubjectId) {
        final String validatedProviderId = IdentityValidation.validateMachineId(providerId, "providerId");
        final String validatedExternalSubjectId = IdentityValidation.validateExternalSubjectId(stableExternalSubjectId);
        ExternalIdentityMappingRecord resolved = null;
        for (final ExternalIdentityMappingRecord mapping : externalMappings) {
            if (mapping.enabled()
                    && mapping.providerId().equals(validatedProviderId)
                    && mapping.stableExternalSubjectId().equals(validatedExternalSubjectId)) {
                if (resolved != null) {
                    throw new IdentityRepositoryFormatException("External identity mapping is ambiguous.");
                }
                resolved = mapping;
            }
        }
        return resolved;
    }

    LocalAccountRecoveryRecord activeRecoveryForSubject(final String subjectId) {
        final String id = IdentityValidation.validateSubjectId(subjectId);
        LocalAccountRecoveryRecord resolved = null;
        for (final LocalAccountRecoveryRecord recovery : localAccountRecoveries) {
            if (recovery.enabled() && recovery.subjectId().equals(id)) {
                if (resolved != null) {
                    throw new IdentityRepositoryFormatException("Active local account recovery is ambiguous.");
                }
                resolved = recovery;
            }
        }
        return resolved;
    }

    LocalAccountRecoveryRecord activeRecoveryByRecoveryId(final String recoveryId) {
        final String id = IdentityValidation.validateMachineId(recoveryId, "recoveryId");
        int lowInclusive = 0;
        int highExclusive = localAccountRecoveries.size();
        while (lowInclusive < highExclusive) {
            final int mid = (lowInclusive + highExclusive) >>> 1;
            final LocalAccountRecoveryRecord recovery = localAccountRecoveries.get(mid);
            final int comparison = recovery.recoveryId().compareTo(id);
            if (comparison < 0) {
                lowInclusive = mid + 1;
            } else if (comparison > 0) {
                highExclusive = mid;
            } else {
                return recovery.enabled() ? recovery : null;
            }
        }
        return null;
    }

    LocalPasswordCredentialRecord localPasswordCredential(final String credentialId) {
        final String id = IdentityValidation.validateMachineId(credentialId, "credentialId");
        for (final LocalPasswordCredentialRecord credential : localPasswordCredentials) {
            if (credential.credentialId().equals(id)) {
                return credential;
            }
        }
        return null;
    }

    void validateConsistency() {
        validateConsistency(
                subjects,
                groups,
                roles,
                apiKeyCredentials,
                localPasswordCredentials,
                externalProviders,
                externalMappings,
                localAccountRecoveries,
                externalEnrollmentPolicies,
                pendingExternalEnrollments,
                documentServerDomainPermissionPolicies);
    }

    private static void validateConsistency(
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityGroupRecord> groups,
            final List<IdentityRoleRecord> roles,
            final List<ApiKeyCredentialRecord> apiKeyCredentials,
            final List<LocalPasswordCredentialRecord> localPasswordCredentials,
            final List<ExternalProviderDescriptorRecord> externalProviders,
            final List<ExternalIdentityMappingRecord> externalMappings,
            final List<LocalAccountRecoveryRecord> localAccountRecoveries,
            final List<ExternalEnrollmentPolicyRecord> externalEnrollmentPolicies,
            final List<PendingExternalEnrollmentRecord> pendingExternalEnrollments,
            final List<DocumentServerDomainPermissionPolicyRecord> documentServerDomainPermissionPolicies) {
        rejectDuplicate(subjects, IdentitySubjectRecord::subjectId, "subjectId");
        rejectDuplicate(groups, IdentityGroupRecord::groupId, "groupId");
        rejectDuplicate(roles, IdentityRoleRecord::roleId, "roleId");
        rejectDuplicate(apiKeyCredentials, ApiKeyCredentialRecord::credentialId, "credentialId");
        rejectDuplicate(localPasswordCredentials, LocalPasswordCredentialRecord::credentialId, "credentialId");
        rejectDuplicate(externalProviders, ExternalProviderDescriptorRecord::providerId, "providerId");
        rejectDuplicate(externalMappings, ExternalIdentityMappingRecord::mappingId, "mappingId");
        rejectDuplicate(localAccountRecoveries, LocalAccountRecoveryRecord::recoveryId, "recoveryId");
        rejectDuplicate(externalEnrollmentPolicies, ExternalEnrollmentPolicyRecord::policyId, "policyId");
        rejectDuplicate(pendingExternalEnrollments, PendingExternalEnrollmentRecord::enrollmentId, "enrollmentId");
        rejectDuplicate(documentServerDomainPermissionPolicies,
                DocumentServerDomainPermissionPolicyRecord::domainId, "documentStoreDomainId");
        validateSubjects(subjects, roles, groups);
        validateApiKeyCredentials(apiKeyCredentials, subjects);
        validateLocalPasswordCredentials(localPasswordCredentials, subjects, externalProviders);
        validateExternalProviders(externalProviders);
        validateExternalMappings(externalMappings, externalProviders, subjects);
        validateLocalAccountRecoveries(localAccountRecoveries, localPasswordCredentials, subjects);
        validateExternalEnrollmentPolicies(externalEnrollmentPolicies, externalProviders, roles, groups, subjects);
        validatePendingExternalEnrollments(pendingExternalEnrollments, externalEnrollmentPolicies);
        validateDocumentServerDomainPermissionPolicies(
                documentServerDomainPermissionPolicies,
                subjects,
                groups,
                roles);
    }

    private static void validateSubjects(
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityRoleRecord> roles,
            final List<IdentityGroupRecord> groups) {
        for (final IdentitySubjectRecord subject : subjects) {
            if (subject.enabled()) {
                for (final String roleId : subject.roleIds()) {
                    final IdentityRoleRecord role = role(roles, roleId);
                    if (role == null || !role.enabled()) {
                        throw new IdentityRepositoryFormatException(
                                "Enabled subject references a missing or disabled role.");
                    }
                }
                for (final String groupId : subject.groupIds()) {
                    final IdentityGroupRecord group = group(groups, groupId);
                    if (group == null || !group.enabled()) {
                        throw new IdentityRepositoryFormatException(
                                "Enabled subject references a missing or disabled group.");
                    }
                }
            }
        }
    }

    private static void validateApiKeyCredentials(
            final List<ApiKeyCredentialRecord> apiKeyCredentials,
            final List<IdentitySubjectRecord> subjects) {
        for (final ApiKeyCredentialRecord credential : apiKeyCredentials) {
            if (credential.enabled()) {
                final IdentitySubjectRecord subject = subject(subjects, credential.subjectId());
                if (subject == null || !subject.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled API-key credential references a missing or disabled subject.");
                }
            }
        }
    }

    private static void validateLocalPasswordCredentials(
            final List<LocalPasswordCredentialRecord> localPasswordCredentials,
            final List<IdentitySubjectRecord> subjects,
            final List<ExternalProviderDescriptorRecord> externalProviders) {
        final TreeMap<String, String> enabledUsernames = new TreeMap<>();
        for (final LocalPasswordCredentialRecord credential : localPasswordCredentials) {
            if (credential.enabled()) {
                final IdentitySubjectRecord subject = subject(subjects, credential.subjectId());
                if (subject == null || !subject.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled local credential references a missing or disabled subject.");
                }
                final ExternalProviderDescriptorRecord provider = provider(externalProviders, credential.providerId());
                if (provider == null || !provider.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled local credential references a missing or disabled provider.");
                }
                final String key = credential.providerId() + "\n" + credential.username();
                if (enabledUsernames.put(key, credential.credentialId()) != null) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled local credential username mapping is ambiguous.");
                }
            }
        }
    }

    private static void validateExternalProviders(final List<ExternalProviderDescriptorRecord> externalProviders) {
        for (final ExternalProviderDescriptorRecord provider : externalProviders) {
            if (provider.enabled()
                    && (provider.descriptorFingerprint().isEmpty()
                    || provider.implementationFingerprint().isEmpty())) {
                throw new IdentityRepositoryFormatException(
                        "Enabled external provider requires descriptor and implementation fingerprints.");
            }
        }
    }

    private static void validateExternalMappings(
            final List<ExternalIdentityMappingRecord> externalMappings,
            final List<ExternalProviderDescriptorRecord> externalProviders,
            final List<IdentitySubjectRecord> subjects) {
        final TreeMap<String, String> enabledMappingKeys = new TreeMap<>();
        for (final ExternalIdentityMappingRecord mapping : externalMappings) {
            final ExternalProviderDescriptorRecord provider = provider(externalProviders, mapping.providerId());
            if (provider == null) {
                throw new IdentityRepositoryFormatException(
                        "External mapping references a missing provider.");
            }
            validateMappingEvidence(mapping, provider);
            if (mapping.enabled()) {
                if (!provider.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled external mapping references a disabled provider.");
                }
                final IdentitySubjectRecord subject = subject(subjects, mapping.subjectId());
                if (subject == null || !subject.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled external mapping references a missing or disabled subject.");
                }
                final String key = mapping.providerId() + '\u0000' + mapping.stableExternalSubjectId();
                if (enabledMappingKeys.putIfAbsent(key, mapping.mappingId()) != null) {
                    throw new IdentityRepositoryFormatException("External identity mapping is ambiguous.");
                }
            }
        }
    }

    private static void validateLocalAccountRecoveries(
            final List<LocalAccountRecoveryRecord> recoveries,
            final List<LocalPasswordCredentialRecord> credentials,
            final List<IdentitySubjectRecord> subjects) {
        final TreeMap<String, String> activeSubjects = new TreeMap<>();
        for (final LocalAccountRecoveryRecord recovery : recoveries) {
            final IdentitySubjectRecord subject = subject(subjects, recovery.subjectId());
            final LocalPasswordCredentialRecord credential = localPasswordCredential(credentials, recovery.credentialId());
            if (credential == null || subject == null) {
                throw new IdentityRepositoryFormatException("Local account recovery references a missing account.");
            }
            if (!credential.subjectId().equals(subject.subjectId())) {
                throw new IdentityRepositoryFormatException("Local account recovery subject does not match credential.");
            }
            if (recovery.enabled()) {
                if (!subject.enabled() || !credential.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled local account recovery references a disabled account.");
                }
                if (activeSubjects.putIfAbsent(subject.subjectId(), recovery.recoveryId()) != null) {
                    throw new IdentityRepositoryFormatException("Active local account recovery is ambiguous.");
                }
            }
        }
    }

    private static void validateExternalEnrollmentPolicies(
            final List<ExternalEnrollmentPolicyRecord> policies,
            final List<ExternalProviderDescriptorRecord> externalProviders,
            final List<IdentityRoleRecord> roles,
            final List<IdentityGroupRecord> groups,
            final List<IdentitySubjectRecord> subjects) {
        for (final ExternalEnrollmentPolicyRecord policy : policies) {
            final ExternalProviderDescriptorRecord provider = provider(externalProviders, policy.providerId());
            if (provider == null) {
                throw new IdentityRepositoryFormatException("External enrollment policy references a missing provider.");
            }
            if (policy.enabled()) {
                if (!provider.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled external enrollment policy references a disabled provider.");
                }
                if (!provider.providerKindId().equals(policy.providerKindId())
                        || !provider.evidenceSchemaId().equals(policy.evidenceSchemaId())
                        || !provider.supportedEvidenceTypes().contains(policy.evidenceKindId())) {
                    throw new IdentityRepositoryFormatException(
                            "External enrollment policy is incompatible with provider evidence metadata.");
                }
            }
            validateExternalEnrollmentLowAssignments(policy, roles, groups);
            if (policy.targetSubjectId() != null) {
                final IdentitySubjectRecord target = subject(subjects, policy.targetSubjectId());
                if (target == null || !target.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "External enrollment policy references a missing or disabled target subject.");
                }
            }
        }
    }

    private static void validateExternalEnrollmentLowAssignments(
            final ExternalEnrollmentPolicyRecord policy,
            final List<IdentityRoleRecord> roles,
            final List<IdentityGroupRecord> groups) {
        for (final String roleId : policy.defaultRoleIds()) {
            final IdentityRoleRecord role = role(roles, roleId);
            if (role == null || !role.enabled()) {
                throw new IdentityRepositoryFormatException(
                        "External enrollment policy references a missing or disabled default role.");
            }
        }
        for (final String groupId : policy.defaultGroupIds()) {
            final IdentityGroupRecord group = group(groups, groupId);
            if (group == null || !group.enabled()) {
                throw new IdentityRepositoryFormatException(
                        "External enrollment policy references a missing or disabled default group.");
            }
        }
    }

    private static void validatePendingExternalEnrollments(
            final List<PendingExternalEnrollmentRecord> enrollments,
            final List<ExternalEnrollmentPolicyRecord> policies) {
        final TreeMap<String, String> pendingKeys = new TreeMap<>();
        for (final PendingExternalEnrollmentRecord enrollment : enrollments) {
            if (policy(policies, enrollment.policyId()) == null) {
                throw new IdentityRepositoryFormatException("Pending external enrollment references a missing policy.");
            }
            if (enrollment.state() == PendingExternalEnrollmentState.PENDING) {
                final String key = enrollment.policyId() + '\u0000' + enrollment.providerId()
                        + '\u0000' + enrollment.evidenceKindId()
                        + '\u0000' + enrollment.externalSubjectHash();
                if (pendingKeys.putIfAbsent(key, enrollment.enrollmentId()) != null) {
                    throw new IdentityRepositoryFormatException("Pending external enrollment is ambiguous.");
                }
            }
        }
    }

    private static void validateDocumentServerDomainPermissionPolicies(
            final List<DocumentServerDomainPermissionPolicyRecord> policies,
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityGroupRecord> groups,
            final List<IdentityRoleRecord> roles) {
        for (final DocumentServerDomainPermissionPolicyRecord policy : policies) {
            if (policy.enabled()) {
                validateEnabledDocumentServerPolicy(policy, subjects, groups, roles);
            }
        }
    }

    private static void validateEnabledDocumentServerPolicy(
            final DocumentServerDomainPermissionPolicyRecord policy,
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityGroupRecord> groups,
            final List<IdentityRoleRecord> roles) {
        for (final DocumentServerPermissionGrantRecord grant : policy.grants()) {
            if (grant.enabled()) {
                validateEnabledDocumentServerGrant(grant, subjects, groups, roles);
            }
        }
    }

    private static void validateEnabledDocumentServerGrant(
            final DocumentServerPermissionGrantRecord grant,
            final List<IdentitySubjectRecord> subjects,
            final List<IdentityGroupRecord> groups,
            final List<IdentityRoleRecord> roles) {
        switch (grant.principalKind()) {
            case SUBJECT -> {
                final IdentitySubjectRecord subject = subject(subjects, grant.principalId());
                if (subject == null || !subject.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled document-server policy grant references a missing or disabled subject.");
                }
            }
            case GROUP -> {
                final IdentityGroupRecord group = group(groups, grant.principalId());
                if (group == null || !group.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled document-server policy grant references a missing or disabled group.");
                }
            }
            case ROLE -> {
                final IdentityRoleRecord role = role(roles, grant.principalId());
                if (role == null || !role.enabled()) {
                    throw new IdentityRepositoryFormatException(
                            "Enabled document-server policy grant references a missing or disabled role.");
                }
            }
        }
    }

    private static void validateMappingEvidence(
            final ExternalIdentityMappingRecord mapping,
            final ExternalProviderDescriptorRecord provider) {
        final BindingEvidenceSummary evidence = mapping.evidenceSummary();
        if (!provider.evidenceSchemaId().equals(evidence.evidenceSchemaId())) {
            throw new IdentityRepositoryFormatException(
                    "External mapping evidence schema does not match provider descriptor.");
        }
        if (!provider.supportedEvidenceTypes().contains(evidence.evidenceKindId())) {
            throw new IdentityRepositoryFormatException(
                    "External mapping evidence kind is not supported by provider descriptor.");
        }
        validateMappingEvidencePolicy(
                provider,
                "required-issuer",
                evidence.issuer(),
                "External mapping evidence issuer does not match provider policy.");
        validateMappingEvidencePolicy(
                provider,
                "required-audience",
                evidence.audience(),
                "External mapping evidence audience does not match provider policy.");
        validateMappingEvidencePolicy(
                provider,
                "required-verification-component-id",
                evidence.verificationComponentId(),
                "External mapping evidence verification component does not match provider policy.");
        validateMappingEvidencePolicy(
                provider,
                "required-trust-anchor-fingerprint-summary",
                evidence.trustAnchorFingerprintSummary(),
                "External mapping evidence trust anchor does not match provider policy.");
        validateMappingEvidencePolicy(
                provider,
                "required-certificate-fingerprint-summary",
                evidence.certificateFingerprintSummary(),
                "External mapping evidence certificate fingerprint does not match provider policy.");
    }

    private static void validateMappingEvidencePolicy(
            final ExternalProviderDescriptorRecord provider,
            final String policyKey,
            final String actual,
            final String message) {
        final String expected = provider.policyAttributes().get(policyKey);
        if (expected != null && !expected.equals(actual)) {
            throw new IdentityRepositoryFormatException(message);
        }
    }

    private static IdentitySubjectRecord subject(final List<IdentitySubjectRecord> subjects, final String subjectId) {
        for (final IdentitySubjectRecord subject : subjects) {
            if (subject.subjectId().equals(subjectId)) {
                return subject;
            }
        }
        return null;
    }

    private static IdentityRoleRecord role(final List<IdentityRoleRecord> roles, final String roleId) {
        for (final IdentityRoleRecord role : roles) {
            if (role.roleId().equals(roleId)) {
                return role;
            }
        }
        return null;
    }

    private static IdentityGroupRecord group(final List<IdentityGroupRecord> groups, final String groupId) {
        for (final IdentityGroupRecord group : groups) {
            if (group.groupId().equals(groupId)) {
                return group;
            }
        }
        return null;
    }

    private static ExternalProviderDescriptorRecord provider(
            final List<ExternalProviderDescriptorRecord> externalProviders,
            final String providerId) {
        for (final ExternalProviderDescriptorRecord provider : externalProviders) {
            if (provider.providerId().equals(providerId)) {
                return provider;
            }
        }
        return null;
    }

    private static ExternalEnrollmentPolicyRecord policy(
            final List<ExternalEnrollmentPolicyRecord> policies,
            final String policyId) {
        for (final ExternalEnrollmentPolicyRecord policy : policies) {
            if (policy.policyId().equals(policyId)) {
                return policy;
            }
        }
        return null;
    }

    private static LocalPasswordCredentialRecord localPasswordCredential(
            final List<LocalPasswordCredentialRecord> credentials,
            final String credentialId) {
        for (final LocalPasswordCredentialRecord credential : credentials) {
            if (credential.credentialId().equals(credentialId)) {
                return credential;
            }
        }
        return null;
    }

    private static <T> List<T> sorted(final List<T> values, final Comparator<T> comparator, final String fieldName) {
        Objects.requireNonNull(values, fieldName);
        final ArrayList<T> copy = new ArrayList<>(values);
        IdentityValidation.validateCollectionSize(copy.size(), fieldName, IdentityValidation.MAX_RECORDS_PER_SECTION);
        copy.sort(comparator);
        return List.copyOf(copy);
    }

    private static <T> List<T> replace(
            final List<T> values,
            final T record,
            final RecordId<T> idExtractor,
            final String id) {
        Objects.requireNonNull(record, "record");
        final ArrayList<T> copy = new ArrayList<>(values.size() + 1);
        boolean replaced = false;
        for (final T existing : values) {
            if (idExtractor.id(existing).equals(id)) {
                copy.add(record);
                replaced = true;
            } else {
                copy.add(existing);
            }
        }
        if (!replaced) {
            copy.add(record);
        }
        return List.copyOf(copy);
    }

    private static <T> void rejectDuplicate(final List<T> values, final RecordId<T> idExtractor, final String field) {
        for (int index = 1; index < values.size(); index++) {
            if (idExtractor.id(values.get(index - 1)).equals(idExtractor.id(values.get(index)))) {
                throw new IdentityRepositoryFormatException("Identity repository contains duplicate " + field + ".");
            }
        }
    }

    @Override
    public String toString() {
        return "IdentityRepositorySnapshot[repositoryId=" + repositoryId
                + ",sequence=" + sequence
                + ",subjectCount=" + subjects.size()
                + ",groupCount=" + groups.size()
                + ",roleCount=" + roles.size()
                + ",apiKeyCredentialCount=" + apiKeyCredentials.size()
                + ",localPasswordCredentialCount=" + localPasswordCredentials.size()
                + ",externalProviderCount=" + externalProviders.size()
                + ",externalMappingCount=" + externalMappings.size()
                + ",externalEnrollmentPolicyCount=" + externalEnrollmentPolicies.size()
                + ",pendingExternalEnrollmentCount=" + pendingExternalEnrollments.size()
                + ",documentServerDomainPermissionPolicyCount=" + documentServerDomainPermissionPolicies.size()
                + "]";
    }

    @FunctionalInterface
    private interface RecordId<T> {

        String id(T value);
    }
}

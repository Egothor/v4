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

import java.nio.file.Path;
import java.util.Optional;
import java.util.Objects;

/**
 * File-backed implementation of the internal identity repository.
 *
 * <p>Each mutating operation loads the active snapshot, applies one deterministic record change,
 * validates the complete repository model, and publishes the next snapshot through an atomic
 * sequence-checked replacement. This is sufficient for T6a local and development use; it is not a
 * distributed transaction manager or cluster consensus mechanism.</p>
 */
public final class FileIdentityRepository implements IdentityRepository {

    private final IdentityRepositoryStore store;

    /**
     * Creates a file-backed repository rooted under the server root.
     *
     * @param serverRoot server root directory
     */
    public FileIdentityRepository(final Path serverRoot) {
        this.store = new IdentityRepositoryStore(serverRoot);
    }

    Path identityFile() {
        return store.identityFile();
    }

    @Override
    public IdentityRepositorySnapshot initializeIfAbsent() {
        return store.initializeIfAbsent();
    }

    @Override
    public IdentityRepositorySnapshot load() {
        return store.load();
    }

    @Override
    public IdentityRepositorySnapshot store(final IdentityRepositorySnapshot snapshot) {
        return store.store(snapshot);
    }

    @Override
    public IdentityRepositorySnapshot createSubject(final IdentitySubjectRecord subject) {
        return mutate(load().withSubject(requireAbsentSubject(subject)));
    }

    @Override
    public IdentityRepositorySnapshot updateSubject(final IdentitySubjectRecord subject) {
        requireExistingSubject(subject.subjectId());
        return mutate(load().withSubject(subject));
    }

    @Override
    public IdentityRepositorySnapshot disableSubject(final String subjectId) {
        final IdentityRepositorySnapshot snapshot = load();
        final IdentitySubjectRecord subject = requireSubject(snapshot, subjectId);
        IdentityRepositorySnapshot replacement = snapshot;
        final LocalAccountRecoveryRecord recovery = snapshot.activeRecoveryForSubject(subject.subjectId());
        if (recovery != null) {
            replacement = replacement.withLocalAccountRecovery(recovery.withInvalidated(java.time.Instant.EPOCH.toString()));
        }
        for (final ApiKeyCredentialRecord credential : snapshot.apiKeyCredentials()) {
            if (credential.enabled() && credential.subjectId().equals(subject.subjectId())) {
                replacement = replacement.withApiKeyCredential(credential.withEnabled(false));
            }
        }
        for (final LocalPasswordCredentialRecord credential : snapshot.localPasswordCredentials()) {
            if (credential.enabled() && credential.subjectId().equals(subject.subjectId())) {
                replacement = replacement.withLocalPasswordCredential(credential.withEnabled(false));
            }
        }
        replacement = replacement.withSubject(subject.withEnabled(false));
        return mutate(replacement);
    }

    @Override
    public Optional<IdentitySubjectRecord> findSubject(final String subjectId) {
        return Optional.ofNullable(load().subject(subjectId));
    }

    @Override
    public IdentityRepositorySnapshot createGroup(final IdentityGroupRecord group) {
        return mutate(load().withGroup(requireAbsentGroup(group)));
    }

    @Override
    public IdentityRepositorySnapshot updateGroup(final IdentityGroupRecord group) {
        requireExistingGroup(group.groupId());
        return mutate(load().withGroup(group));
    }

    @Override
    public IdentityRepositorySnapshot disableGroup(final String groupId) {
        final IdentityRepositorySnapshot snapshot = load();
        final IdentityGroupRecord group = requireGroup(snapshot, groupId);
        return mutate(snapshot.withGroup(group.withEnabled(false)));
    }

    @Override
    public IdentityRepositorySnapshot assignSubjectToGroup(final String subjectId, final String groupId) {
        final IdentityRepositorySnapshot snapshot = load();
        final IdentitySubjectRecord subject = requireSubject(snapshot, subjectId);
        requireGroup(snapshot, groupId);
        return mutate(snapshot.withSubject(subject.withGroupId(groupId)));
    }

    @Override
    public IdentityRepositorySnapshot createRole(final IdentityRoleRecord role) {
        return mutate(load().withRole(requireAbsentRole(role)));
    }

    @Override
    public IdentityRepositorySnapshot updateRole(final IdentityRoleRecord role) {
        requireExistingRole(role.roleId());
        return mutate(load().withRole(role));
    }

    @Override
    public IdentityRepositorySnapshot disableRole(final String roleId) {
        final IdentityRepositorySnapshot snapshot = load();
        final IdentityRoleRecord role = requireRole(snapshot, roleId);
        return mutate(snapshot.withRole(role.withEnabled(false)));
    }

    @Override
    public IdentityRepositorySnapshot assignRoleToSubject(final String subjectId, final String roleId) {
        final IdentityRepositorySnapshot snapshot = load();
        final IdentitySubjectRecord subject = requireSubject(snapshot, subjectId);
        requireRole(snapshot, roleId);
        return mutate(snapshot.withSubject(subject.withRoleId(roleId)));
    }

    @Override
    public IdentityRepositorySnapshot createApiKeyCredential(final ApiKeyCredentialRecord credential) {
        return mutate(load().withApiKeyCredential(requireAbsentCredential(credential)));
    }

    @Override
    public IdentityRepositorySnapshot updateApiKeyCredential(final ApiKeyCredentialRecord credential) {
        requireExistingCredential(credential.credentialId());
        return mutate(load().withApiKeyCredential(credential));
    }

    @Override
    public IdentityRepositorySnapshot disableApiKeyCredential(final String credentialId) {
        final IdentityRepositorySnapshot snapshot = load();
        final ApiKeyCredentialRecord credential = requireCredential(snapshot, credentialId);
        return mutate(snapshot.withApiKeyCredential(credential.withEnabled(false)));
    }

    @Override
    public IdentityRepositorySnapshot createLocalPasswordCredential(final LocalPasswordCredentialRecord credential) {
        return mutate(load().withLocalPasswordCredential(requireAbsentLocalPasswordCredential(credential)));
    }

    @Override
    public IdentityRepositorySnapshot updateLocalPasswordCredential(final LocalPasswordCredentialRecord credential) {
        requireExistingLocalPasswordCredential(credential.credentialId());
        return mutate(load().withLocalPasswordCredential(credential));
    }

    @Override
    public IdentityRepositorySnapshot disableLocalPasswordCredential(final String credentialId) {
        final IdentityRepositorySnapshot snapshot = load();
        final LocalPasswordCredentialRecord credential = requireLocalPasswordCredential(snapshot, credentialId);
        return mutate(snapshot.withLocalPasswordCredential(credential.withEnabled(false)));
    }

    @Override
    public IdentityRepositorySnapshot createExternalProvider(final ExternalProviderDescriptorRecord provider) {
        return mutate(load().withExternalProvider(requireAbsentProvider(provider)));
    }

    @Override
    public IdentityRepositorySnapshot updateExternalProvider(final ExternalProviderDescriptorRecord provider) {
        requireExistingProvider(provider.providerId());
        return mutate(load().withExternalProvider(provider));
    }

    @Override
    public IdentityRepositorySnapshot disableExternalProvider(final String providerId) {
        final IdentityRepositorySnapshot snapshot = load();
        final ExternalProviderDescriptorRecord provider = requireProvider(snapshot, providerId);
        return mutate(snapshot.withExternalProvider(provider.withEnabled(false)));
    }

    @Override
    public IdentityRepositorySnapshot createExternalMapping(final ExternalIdentityMappingRecord mapping) {
        return mutate(load().withExternalMapping(requireAbsentMapping(mapping)));
    }

    @Override
    public IdentityRepositorySnapshot updateExternalMapping(final ExternalIdentityMappingRecord mapping) {
        requireExistingMapping(mapping.mappingId());
        return mutate(load().withExternalMapping(mapping));
    }

    @Override
    public IdentityRepositorySnapshot disableExternalMapping(final String mappingId) {
        final IdentityRepositorySnapshot snapshot = load();
        final ExternalIdentityMappingRecord mapping = requireMapping(snapshot, mappingId);
        return mutate(snapshot.withExternalMapping(mapping.withEnabled(false)));
    }

    @Override
    public IdentityRepositorySnapshot updateSessionAssurancePolicy(final SessionAssurancePolicyRecord policy) {
        return mutate(load().withSessionAssurancePolicy(Objects.requireNonNull(policy, "policy")));
    }

    @Override
    public IdentityRepositorySnapshot updateExternalEnrollmentPolicy(final ExternalEnrollmentPolicyRecord policy) {
        return mutate(load().withExternalEnrollmentPolicy(Objects.requireNonNull(policy, "policy")));
    }

    @Override
    public IdentityRepositorySnapshot updatePendingExternalEnrollment(final PendingExternalEnrollmentRecord enrollment) {
        return mutate(load().withPendingExternalEnrollment(Objects.requireNonNull(enrollment, "enrollment")));
    }

    @Override
    public IdentityRepositorySnapshot updateDocumentServerDomainPermissionPolicy(
            final DocumentServerDomainPermissionPolicyRecord policy) {
        return mutate(load().withDocumentServerDomainPermissionPolicy(Objects.requireNonNull(policy, "policy")));
    }

    @Override
    public Optional<ExternalIdentityMappingRecord> resolveExternalMapping(
            final String providerId,
            final String stableExternalSubjectId) {
        return Optional.ofNullable(load().resolveExternalMapping(providerId, stableExternalSubjectId));
    }

    @Override
    public void validateRepositoryConsistency() {
        load().validateConsistency();
    }

    private IdentityRepositorySnapshot mutate(final IdentityRepositorySnapshot snapshot) {
        return store.store(snapshot);
    }

    private IdentitySubjectRecord requireAbsentSubject(final IdentitySubjectRecord subject) {
        Objects.requireNonNull(subject, "subject");
        if (load().subject(subject.subjectId()) != null) {
            throw new IdentityRepositoryFormatException("Subject already exists.");
        }
        return subject;
    }

    private IdentityGroupRecord requireAbsentGroup(final IdentityGroupRecord group) {
        Objects.requireNonNull(group, "group");
        if (group(load(), group.groupId()) != null) {
            throw new IdentityRepositoryFormatException("Group already exists.");
        }
        return group;
    }

    private IdentityRoleRecord requireAbsentRole(final IdentityRoleRecord role) {
        Objects.requireNonNull(role, "role");
        if (role(load(), role.roleId()) != null) {
            throw new IdentityRepositoryFormatException("Role already exists.");
        }
        return role;
    }

    private ApiKeyCredentialRecord requireAbsentCredential(final ApiKeyCredentialRecord credential) {
        Objects.requireNonNull(credential, "credential");
        if (credential(load(), credential.credentialId()) != null) {
            throw new IdentityRepositoryFormatException("API-key credential already exists.");
        }
        return credential;
    }

    private ExternalProviderDescriptorRecord requireAbsentProvider(final ExternalProviderDescriptorRecord provider) {
        Objects.requireNonNull(provider, "provider");
        if (provider(load(), provider.providerId()) != null) {
            throw new IdentityRepositoryFormatException("External provider already exists.");
        }
        return provider;
    }

    private LocalPasswordCredentialRecord requireAbsentLocalPasswordCredential(
            final LocalPasswordCredentialRecord credential) {
        Objects.requireNonNull(credential, "credential");
        if (localPasswordCredential(load(), credential.credentialId()) != null) {
            throw new IdentityRepositoryFormatException("Local password credential already exists.");
        }
        return credential;
    }

    private ExternalIdentityMappingRecord requireAbsentMapping(final ExternalIdentityMappingRecord mapping) {
        Objects.requireNonNull(mapping, "mapping");
        if (mapping(load(), mapping.mappingId()) != null) {
            throw new IdentityRepositoryFormatException("External mapping already exists.");
        }
        return mapping;
    }

    private void requireExistingSubject(final String subjectId) {
        requireSubject(load(), subjectId);
    }

    private void requireExistingGroup(final String groupId) {
        requireGroup(load(), groupId);
    }

    private void requireExistingRole(final String roleId) {
        requireRole(load(), roleId);
    }

    private void requireExistingCredential(final String credentialId) {
        requireCredential(load(), credentialId);
    }

    private void requireExistingLocalPasswordCredential(final String credentialId) {
        requireLocalPasswordCredential(load(), credentialId);
    }

    private void requireExistingProvider(final String providerId) {
        requireProvider(load(), providerId);
    }

    private void requireExistingMapping(final String mappingId) {
        requireMapping(load(), mappingId);
    }

    private static IdentitySubjectRecord requireSubject(
            final IdentityRepositorySnapshot snapshot,
            final String subjectId) {
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null) {
            throw new IdentityRepositoryFormatException("Subject does not exist.");
        }
        return subject;
    }

    private static IdentityGroupRecord requireGroup(final IdentityRepositorySnapshot snapshot, final String groupId) {
        final IdentityGroupRecord group = group(snapshot, groupId);
        if (group == null) {
            throw new IdentityRepositoryFormatException("Group does not exist.");
        }
        return group;
    }

    private static IdentityRoleRecord requireRole(final IdentityRepositorySnapshot snapshot, final String roleId) {
        final IdentityRoleRecord role = role(snapshot, roleId);
        if (role == null) {
            throw new IdentityRepositoryFormatException("Role does not exist.");
        }
        return role;
    }

    private static ApiKeyCredentialRecord requireCredential(
            final IdentityRepositorySnapshot snapshot,
            final String credentialId) {
        final ApiKeyCredentialRecord credential = credential(snapshot, credentialId);
        if (credential == null) {
            throw new IdentityRepositoryFormatException("API-key credential does not exist.");
        }
        return credential;
    }

    private static LocalPasswordCredentialRecord requireLocalPasswordCredential(
            final IdentityRepositorySnapshot snapshot,
            final String credentialId) {
        final LocalPasswordCredentialRecord credential = localPasswordCredential(snapshot, credentialId);
        if (credential == null) {
            throw new IdentityRepositoryFormatException("Local password credential does not exist.");
        }
        return credential;
    }

    private static ExternalProviderDescriptorRecord requireProvider(
            final IdentityRepositorySnapshot snapshot,
            final String providerId) {
        final ExternalProviderDescriptorRecord provider = provider(snapshot, providerId);
        if (provider == null) {
            throw new IdentityRepositoryFormatException("External provider does not exist.");
        }
        return provider;
    }

    private static ExternalIdentityMappingRecord requireMapping(
            final IdentityRepositorySnapshot snapshot,
            final String mappingId) {
        final ExternalIdentityMappingRecord mapping = mapping(snapshot, mappingId);
        if (mapping == null) {
            throw new IdentityRepositoryFormatException("External mapping does not exist.");
        }
        return mapping;
    }

    private static IdentityGroupRecord group(final IdentityRepositorySnapshot snapshot, final String groupId) {
        final String id = IdentityValidation.validateMachineId(groupId, "groupId");
        for (final IdentityGroupRecord group : snapshot.groups()) {
            if (group.groupId().equals(id)) {
                return group;
            }
        }
        return null;
    }

    private static IdentityRoleRecord role(final IdentityRepositorySnapshot snapshot, final String roleId) {
        final String id = IdentityValidation.validateMachineId(roleId, "roleId");
        for (final IdentityRoleRecord role : snapshot.roles()) {
            if (role.roleId().equals(id)) {
                return role;
            }
        }
        return null;
    }

    private static ApiKeyCredentialRecord credential(
            final IdentityRepositorySnapshot snapshot,
            final String credentialId) {
        final String id = IdentityValidation.validateMachineId(credentialId, "credentialId");
        for (final ApiKeyCredentialRecord credential : snapshot.apiKeyCredentials()) {
            if (credential.credentialId().equals(id)) {
                return credential;
            }
        }
        return null;
    }

    private static LocalPasswordCredentialRecord localPasswordCredential(
            final IdentityRepositorySnapshot snapshot,
            final String credentialId) {
        final String id = IdentityValidation.validateMachineId(credentialId, "credentialId");
        for (final LocalPasswordCredentialRecord credential : snapshot.localPasswordCredentials()) {
            if (credential.credentialId().equals(id)) {
                return credential;
            }
        }
        return null;
    }

    private static ExternalProviderDescriptorRecord provider(
            final IdentityRepositorySnapshot snapshot,
            final String providerId) {
        final String id = IdentityValidation.validateMachineId(providerId, "providerId");
        for (final ExternalProviderDescriptorRecord provider : snapshot.externalProviders()) {
            if (provider.providerId().equals(id)) {
                return provider;
            }
        }
        return null;
    }

    private static ExternalIdentityMappingRecord mapping(
            final IdentityRepositorySnapshot snapshot,
            final String mappingId) {
        final String id = IdentityValidation.validateMachineId(mappingId, "mappingId");
        for (final ExternalIdentityMappingRecord mapping : snapshot.externalMappings()) {
            if (mapping.mappingId().equals(id)) {
                return mapping;
            }
        }
        return null;
    }
}

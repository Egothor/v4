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

import java.util.Optional;

/**
 * Internal repository abstraction for local identity metadata.
 *
 * <p>The interface is intentionally independent of the JSON file implementation so a later Theta
 * milestone can replace the small-volume local store with a stronger local structure or external
 * database without changing authentication provider contracts.</p>
 */
public interface IdentityRepository {

    /**
     * Initializes the repository file if absent and returns the active snapshot.
     *
     * @return active repository snapshot
     */
    IdentityRepositorySnapshot initializeIfAbsent();

    /**
     * Loads the active repository snapshot.
     *
     * @return active repository snapshot
     */
    IdentityRepositorySnapshot load();

    /**
     * Stores a complete sequence-checked repository snapshot.
     *
     * @param snapshot proposed snapshot
     * @return stored snapshot
     */
    IdentityRepositorySnapshot store(IdentityRepositorySnapshot snapshot);

    /**
     * Creates a subject record.
     *
     * @param subject subject to create
     * @return stored snapshot
     */
    IdentityRepositorySnapshot createSubject(IdentitySubjectRecord subject);

    /**
     * Replaces a subject record.
     *
     * @param subject subject to replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateSubject(IdentitySubjectRecord subject);

    /**
     * Disables a subject record.
     *
     * @param subjectId subject identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot disableSubject(String subjectId);

    /**
     * Finds a subject from the active repository snapshot.
     *
     * @param subjectId subject identifier
     * @return matching subject, if present
     */
    Optional<IdentitySubjectRecord> findSubject(String subjectId);

    /**
     * Creates a group record.
     *
     * @param group group to create
     * @return stored snapshot
     */
    IdentityRepositorySnapshot createGroup(IdentityGroupRecord group);

    /**
     * Replaces a group record.
     *
     * @param group group to replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateGroup(IdentityGroupRecord group);

    /**
     * Disables a group record.
     *
     * @param groupId group identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot disableGroup(String groupId);

    /**
     * Assigns a subject to a group.
     *
     * @param subjectId subject identifier
     * @param groupId group identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot assignSubjectToGroup(String subjectId, String groupId);

    /**
     * Creates a role record.
     *
     * @param role role to create
     * @return stored snapshot
     */
    IdentityRepositorySnapshot createRole(IdentityRoleRecord role);

    /**
     * Replaces a role record.
     *
     * @param role role to replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateRole(IdentityRoleRecord role);

    /**
     * Disables a role record.
     *
     * @param roleId role identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot disableRole(String roleId);

    /**
     * Assigns a role to a subject.
     *
     * @param subjectId subject identifier
     * @param roleId role identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot assignRoleToSubject(String subjectId, String roleId);

    /**
     * Creates an API-key credential record.
     *
     * @param credential credential to create
     * @return stored snapshot
     */
    IdentityRepositorySnapshot createApiKeyCredential(ApiKeyCredentialRecord credential);

    /**
     * Replaces an API-key credential record.
     *
     * @param credential credential to replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateApiKeyCredential(ApiKeyCredentialRecord credential);

    /**
     * Disables an API-key credential record.
     *
     * @param credentialId credential identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot disableApiKeyCredential(String credentialId);

    /**
     * Creates a local password credential record.
     *
     * @param credential credential to create
     * @return stored snapshot
     */
    IdentityRepositorySnapshot createLocalPasswordCredential(LocalPasswordCredentialRecord credential);

    /**
     * Replaces a local password credential record.
     *
     * @param credential credential to replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateLocalPasswordCredential(LocalPasswordCredentialRecord credential);

    /**
     * Disables a local password credential record.
     *
     * @param credentialId credential identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot disableLocalPasswordCredential(String credentialId);

    /**
     * Creates an external provider descriptor.
     *
     * @param provider provider descriptor to create
     * @return stored snapshot
     */
    IdentityRepositorySnapshot createExternalProvider(ExternalProviderDescriptorRecord provider);

    /**
     * Replaces an external provider descriptor.
     *
     * @param provider provider descriptor to replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateExternalProvider(ExternalProviderDescriptorRecord provider);

    /**
     * Disables an external provider descriptor.
     *
     * @param providerId provider identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot disableExternalProvider(String providerId);

    /**
     * Creates an external identity mapping.
     *
     * @param mapping mapping to create
     * @return stored snapshot
     */
    IdentityRepositorySnapshot createExternalMapping(ExternalIdentityMappingRecord mapping);

    /**
     * Replaces an external identity mapping.
     *
     * @param mapping mapping to replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateExternalMapping(ExternalIdentityMappingRecord mapping);

    /**
     * Creates or replaces a durable session assurance policy.
     *
     * @param policy session assurance reduction policy
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateSessionAssurancePolicy(SessionAssurancePolicyRecord policy);

    /**
     * Disables an external identity mapping.
     *
     * @param mappingId mapping identifier
     * @return stored snapshot
     */
    IdentityRepositorySnapshot disableExternalMapping(String mappingId);

    /**
     * Creates or replaces an external enrollment policy.
     *
     * @param policy policy to create or replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateExternalEnrollmentPolicy(ExternalEnrollmentPolicyRecord policy);

    /**
     * Creates or replaces a pending external enrollment.
     *
     * @param enrollment pending enrollment to create or replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updatePendingExternalEnrollment(PendingExternalEnrollmentRecord enrollment);

    /**
     * Creates or replaces a document-server domain permission policy.
     *
     * @param policy policy to create or replace
     * @return stored snapshot
     */
    IdentityRepositorySnapshot updateDocumentServerDomainPermissionPolicy(
            DocumentServerDomainPermissionPolicyRecord policy);

    /**
     * Resolves a stable external subject identifier to a local mapping.
     *
     * @param providerId provider identifier
     * @param stableExternalSubjectId stable external subject identifier
     * @return matching enabled mapping, if present
     */
    Optional<ExternalIdentityMappingRecord> resolveExternalMapping(String providerId, String stableExternalSubjectId);

    /**
     * Validates repository consistency by loading and checking the active snapshot.
     */
    void validateRepositoryConsistency();
}

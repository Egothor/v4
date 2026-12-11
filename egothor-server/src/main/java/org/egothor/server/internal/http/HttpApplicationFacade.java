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

package org.egothor.server.internal.http;

import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;

interface HttpApplicationFacade {

    HttpTransportResponse currentSession(SubjectSession session, HttpRequestIdentity identity);

    HttpTransportResponse authenticatedTransportSession(SubjectSession session, HttpRequestIdentity identity);

    HttpTransportResponse anonymousCurrentSession(HttpRequestIdentity identity);

    HttpTransportResponse listIndexes(SubjectSession session, IdentityRepositorySnapshot snapshot, HttpRequestIdentity identity);

    HttpTransportResponse anonymousIndexList(HttpRequestIdentity identity);

    HttpTransportResponse createIndex(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse openIndex(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String indexId);

    HttpTransportResponse closeIndex(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String indexId);

    HttpTransportResponse configureAutoStart(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String indexId,
            String body);

    HttpTransportResponse putDocument(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String indexId,
            String body);

    HttpTransportResponse indexDocumentsFromSource(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String indexId,
            String body);

    HttpTransportResponse search(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String indexId,
            String body,
            HttpTransportLimits limits);

    HttpTransportResponse deleteByQuery(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String indexId,
            String body);

    HttpTransportResponse createSubject(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse listSubjects(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse disableSubject(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateSubjectSecurity(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateSubjectContact(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse issueSubjectRecovery(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse invalidateSubjectRecovery(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse subjectRecoveryState(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String subjectId);

    HttpTransportResponse requestRecovery(HttpRequestIdentity identity, String body);

    HttpTransportResponse confirmRecovery(HttpRequestIdentity identity, String body);

    HttpTransportResponse completeRecoveryPassword(HttpRequestIdentity identity, String body);

    HttpTransportResponse completeRecoveryTotp(HttpRequestIdentity identity, String body);

    HttpTransportResponse updateSessionAssurancePolicy(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse createGroup(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse listGroups(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse disableGroup(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse addSubjectToGroup(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse removeSubjectFromGroup(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse createRole(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse listRoles(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse disableRole(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateRolePermissions(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse assignRole(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse revokeRole(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse permissionCatalog(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse listExternalBindings(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse createExternalBinding(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateExternalBinding(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse disableExternalBinding(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse listExternalEnrollmentPolicies(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            int limit);

    HttpTransportResponse createExternalEnrollmentPolicy(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateExternalEnrollmentPolicy(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse disableExternalEnrollmentPolicy(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse listExternalEnrollments(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            int limit);

    HttpTransportResponse approveExternalEnrollment(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse rejectExternalEnrollment(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse expireExternalEnrollment(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse simulateExternalEnrollment(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse auditEvents(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            int limit,
            int offset);

    HttpTransportResponse listIndexSecurity(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse transferIndexOwner(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse grantIndexAcl(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse revokeIndexAcl(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateIndexConfidentiality(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateIndexIntegrity(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateIndexLevelRegistries(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateIndexConflict(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updateIndexAcceptedAuthentication(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse keyProviders(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse adminKeys(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse ownKeys(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse apiKeys(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse issueApiKey(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse issueDocumentServerToken(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse documentServerPermissionPolicy(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String documentStoreDomainId);

    HttpTransportResponse updateDocumentServerPermissionPolicy(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String documentStoreDomainId,
            String body);

    HttpTransportResponse disableApiKey(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse generateKey(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse importKey(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse assignKey(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse disableOwnKey(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse deleteOwnKey(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse pipelineComponents(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse pipelineTemplates(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity);

    HttpTransportResponse pipelineTemplate(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String templateId);

    HttpTransportResponse createPipelineTemplate(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updatePipelineTemplate(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse activatePipelineTemplate(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse deprecatePipelineTemplate(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse disablePipelineTemplate(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse bindPipelineTemplate(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String indexId,
            String body);

    HttpTransportResponse simulatePipelineTemplate(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String templateId,
            String body);

    HttpTransportResponse simulatePipelineDescriptor(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);

    HttpTransportResponse updatePipelineComponentSimulationPolicy(
            SubjectSession session,
            IdentityRepositorySnapshot snapshot,
            HttpRequestIdentity identity,
            String body);
}

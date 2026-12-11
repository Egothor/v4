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

import { HttpClient, HttpResponse } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';

import { egothorApiUrl } from '../../core/api/api-config';
import {
  ActiveRequestCancellationRequest,
  ActiveRequestCancellationResponse,
  ActiveRequestListResponse,
  ApiKeyDisableRequest,
  ApiKeyInventoryResponse,
  ApiKeyIssueRequest,
  ApiKeyIssueResponse,
  AuditEventInventoryResponse,
  BrowserSessionInventoryResponse,
  BrowserSessionInvalidateRequest,
  BrowserSessionMutationResponse,
  BrowserSubjectSessionInvalidateRequest,
  DocumentServerPermissionPolicyRequest,
  DocumentServerPermissionPolicyResponse,
  ExternalBindingEvidenceFields,
  ExternalBindingInventoryResponse,
  ExternalBindingMutationResponse,
  ExternalBindingRequest,
  ExternalBindingTargetRequest,
  ExternalBindingUpdateRequest,
  ExternalEnrollmentAdministrationResponse,
  ExternalEnrollmentDecisionRequest,
  ExternalEnrollmentPolicyRequest,
  ExternalEnrollmentPolicyTargetRequest,
  GroupCreateRequest,
  GroupInventoryResponse,
  GroupMembershipRequest,
  GroupTargetRequest,
  IndexAcceptedAuthenticationRequest,
  IndexAclMutationRequest,
  IndexAutoStartRequest,
  IndexConfidentialityRequest,
  IndexConflictRequest,
  IndexCreateRequest,
  IndexIntegrityRequest,
  IndexLevelRegistryRequest,
  IndexListResponse,
  IndexLifecycleMutationResponse,
  IndexOwnerTransferRequest,
  IndexSecurityInventoryResponse,
  KeyAssignmentRequest,
  KeyGenerateRequest,
  KeyInventoryResponse,
  KeyMonitoredImportRequest,
  KeyProviderInventoryResponse,
  KeyReferenceRequest,
  OperationalResult,
  PermissionCatalogResponse,
  PipelineComponentInventoryResponse,
  PipelineComponentPolicyResponse,
  PipelineComponentSimulationPolicyRequest,
  PipelineSimulationRequest,
  PipelineSimulationResponse,
  PipelineTemplateBindRequest,
  PipelineTemplateBindResponse,
  PipelineTemplateDetailResponse,
  PipelineTemplateInventoryResponse,
  PipelineTemplateMutationResponse,
  PipelineTemplateStateRequest,
  RecoveryAdministrationResponse,
  RecoveryContactUpdateRequest,
  RecoveryIssueRequest,
  RecoveryIssueResponse,
  RoleAssignmentRequest,
  RoleCreateRequest,
  RoleInventoryResponse,
  RolePermissionsRequest,
  RoleTargetRequest,
  SecurityMutationResponse,
  SessionAssurancePolicyRequest,
  SubjectCreateRequest,
  SubjectInventoryResponse,
  SubjectSecurityUpdateRequest,
  SubjectTargetRequest,
  parseActiveRequestCancellationResponse,
  parseActiveRequestListResponse,
  parseApiKeyInventoryResponse,
  parseApiKeyIssueResponse,
  parseAuditEventInventoryResponse,
  parseBrowserSessionInventoryResponse,
  parseBrowserSessionMutationResponse,
  parseDocumentServerPermissionPolicyResponse,
  parseExternalBindingInventoryResponse,
  parseExternalBindingMutationResponse,
  parseExternalEnrollmentAdministrationResponse,
  parseGroupInventoryResponse,
  parseIndexLifecycleMutationResponse,
  parseIndexListResponse,
  parseIndexSecurityInventoryResponse,
  parseKeyInventoryResponse,
  parseKeyProviderInventoryResponse,
  parseOperationalResult,
  parsePermissionCatalogResponse,
  parsePipelineComponentInventoryResponse,
  parsePipelineComponentPolicyResponse,
  parsePipelineSimulationResponse,
  parsePipelineTemplateBindResponse,
  parsePipelineTemplateDetailResponse,
  parsePipelineTemplateInventoryResponse,
  parsePipelineTemplateMutationResponse,
  parseRecoveryAdministrationResponse,
  parseRecoveryIssueResponse,
  parseRoleInventoryResponse,
  parseSecurityMutationResponse,
  parseSubjectInventoryResponse
} from './admin-api-contracts';
import { ApiResult, errorResult, parseUnknownHttpError, successResult } from '../../core/errors/redacted-error';
import {
  MetaIndexAdminList,
  MetaIndexAdminView,
  MetaIndexCandidateList,
  parseMetaIndexAdminList,
  parseMetaIndexAdminView,
  parseMetaIndexCandidateList
} from './metaindex-admin.contract';

@Injectable()
/** Validates bounded administration responses and returns redacted transport errors. */
export class AdminBackendApiService {
  public constructor(private readonly httpClient: HttpClient) {
  }

  /** Loads only metaindex definitions visible to the authenticated manager. */
  public listMetaIndexes(): Observable<ApiResult<MetaIndexAdminList>> {
    return this.getValidatedJson('/v1/admin/metaindexes', parseMetaIndexAdminList);
  }

  /** Loads the current safe partial view of one metaindex. */
  public getMetaIndex(id: string): Observable<ApiResult<MetaIndexAdminView>> {
    return this.getValidatedJson(`/v1/admin/metaindexes/${encodeURIComponent(id)}`, parseMetaIndexAdminView);
  }

  /** Loads physical indexes this manager may assign. */
  public metaIndexCandidates(): Observable<ApiResult<MetaIndexCandidateList>> {
    return this.getValidatedJson('/v1/admin/metaindexes/eligible-indexes', parseMetaIndexCandidateList);
  }

  /** Creates an empty owned definition. */
  public createMetaIndex(request: {
    readonly id: string; readonly name: string; readonly description: string; readonly prefetchPages: number;
  }): Observable<ApiResult<MetaIndexAdminView>> {
    return this.postValidatedJson('/v1/admin/metaindexes', request, parseMetaIndexAdminView);
  }

  /** Updates display fields at an exact revision and incarnation. */
  public updateMetaIndex(id: string, request: {
    readonly revision: number; readonly incarnationId: string; readonly name: string;
    readonly description: string; readonly prefetchPages: number;
  }): Observable<ApiResult<MetaIndexAdminView>> {
    return this.metaIndexMutation('PUT', `/v1/admin/metaindexes/${encodeURIComponent(id)}`,
      request, parseMetaIndexAdminView);
  }

  /** Adds a single currently manageable physical member. */
  public addMetaIndexMember(id: string, request: {
    readonly revision: number; readonly incarnationId: string;
    readonly physicalIndexId: string; readonly weight: string;
  }): Observable<ApiResult<MetaIndexAdminView>> {
    return this.postValidatedJson(`/v1/admin/metaindexes/${encodeURIComponent(id)}/members`,
      request, parseMetaIndexAdminView);
  }

  /** Changes only one member's weight. */
  public updateMetaIndexWeight(id: string, request: {
    readonly revision: number; readonly incarnationId: string;
    readonly physicalIndexId: string; readonly weight: string;
  }): Observable<ApiResult<MetaIndexAdminView>> {
    return this.metaIndexMutation('PUT', `/v1/admin/metaindexes/${encodeURIComponent(id)}/members`,
      request, parseMetaIndexAdminView);
  }

  /** Removes only one member; the physical index remains untouched. */
  public removeMetaIndexMember(id: string, request: {
    readonly revision: number; readonly incarnationId: string; readonly physicalIndexId: string;
  }): Observable<ApiResult<MetaIndexAdminView>> {
    return this.metaIndexMutation('DELETE', `/v1/admin/metaindexes/${encodeURIComponent(id)}/members`,
      request, parseMetaIndexAdminView);
  }

  /** Deletes only a metaindex definition after explicit operator confirmation. */
  public deleteMetaIndex(id: string, request: {
    readonly revision: number; readonly incarnationId: string; readonly confirmDefinitionOnly: true;
  }): Observable<ApiResult<boolean>> {
    return this.metaIndexMutation('DELETE', `/v1/admin/metaindexes/${encodeURIComponent(id)}`,
      request, (body: unknown) => body === null ? true : undefined);
  }

  private metaIndexMutation<T>(
    method: 'PUT' | 'DELETE',
    path: string,
    body: unknown,
    parser: (body: unknown) => T | undefined
  ): Observable<ApiResult<T>> {
    return this.httpClient.request<unknown>(method, egothorApiUrl(path), {
      body,
      observe: 'response'
    }).pipe(
      map((response: HttpResponse<unknown>) => {
        const parsed = parser(response.body);
        return parsed === undefined
          ? errorResult(response.status, invalidResponseError(response.status))
          : successResult(response.status, parsed);
      }),
      catchError((error: unknown) => of(errorResult(statusCodeFromUnknown(error), parseUnknownHttpError(error))))
    );
  }

  public live(): Observable<ApiResult<OperationalResult>> {
    return this.getValidatedJson('/v1/health/live', parseOperationalResult);
  }

  public readyWithDetails(): Observable<ApiResult<OperationalResult>> {
    return this.getValidatedJson('/v1/health/ready?details=true', parseOperationalResult);
  }

  public serverDiagnostics(): Observable<ApiResult<OperationalResult>> {
    return this.getValidatedJson('/v1/operations/diagnostics/server', parseOperationalResult);
  }

  public activeRequests(): Observable<ApiResult<ActiveRequestListResponse>> {
    return this.getValidatedJson('/v1/operations/requests/active', parseActiveRequestListResponse);
  }

  public cancelActiveRequest(
    request: ActiveRequestCancellationRequest
  ): Observable<ApiResult<ActiveRequestCancellationResponse>> {
    return this.postValidatedJson('/v1/operations/requests:cancel', request, parseActiveRequestCancellationResponse);
  }

  public auditEvents(limit = 20, offset = 0): Observable<ApiResult<AuditEventInventoryResponse>> {
    const boundedLimit = Number.isInteger(limit) && limit >= 1 && limit <= 100 ? limit : 20;
    const boundedOffset = Number.isInteger(offset) && offset >= 0 ? offset : 0;
    return this.getValidatedJson(
      `/v1/security/audit-events?limit=${encodeURIComponent(String(boundedLimit))}&offset=${encodeURIComponent(String(boundedOffset))}`,
      parseAuditEventInventoryResponse
    );
  }

  public listKeyProviders(): Observable<ApiResult<KeyProviderInventoryResponse>> {
    return this.getValidatedJson('/v1/security/key-providers', parseKeyProviderInventoryResponse);
  }

  public listAdminKeys(): Observable<ApiResult<KeyInventoryResponse>> {
    return this.getValidatedJson('/v1/security/keys', parseKeyInventoryResponse);
  }

  public listOwnKeys(): Observable<ApiResult<KeyInventoryResponse>> {
    return this.getValidatedJson('/v1/security/keys/own', parseKeyInventoryResponse);
  }

  public generateKey(request: KeyGenerateRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/keys:generate', request, parseSecurityMutationResponse);
  }

  public importMonitoredKey(request: KeyMonitoredImportRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/keys:import', request, parseSecurityMutationResponse);
  }

  public assignKey(request: KeyAssignmentRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/keys:assign', request, parseSecurityMutationResponse);
  }

  public disableOwnKey(request: KeyReferenceRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/keys:disable-own', request, parseSecurityMutationResponse);
  }

  public deleteOwnKey(request: KeyReferenceRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/keys:delete-own', request, parseSecurityMutationResponse);
  }

  public listApiKeys(): Observable<ApiResult<ApiKeyInventoryResponse>> {
    return this.getValidatedJson('/v1/security/api-keys', parseApiKeyInventoryResponse);
  }

  public issueApiKey(request: ApiKeyIssueRequest): Observable<ApiResult<ApiKeyIssueResponse>> {
    return this.postValidatedJson('/v1/security/api-keys:issue', request, parseApiKeyIssueResponse);
  }

  public disableApiKey(request: ApiKeyDisableRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/api-keys:disable', request, parseSecurityMutationResponse);
  }

  public listExternalBindings(): Observable<ApiResult<ExternalBindingInventoryResponse>> {
    return this.getValidatedJson('/v1/security/external-bindings', parseExternalBindingInventoryResponse);
  }

  public createExternalBinding(
    request: ExternalBindingRequest
  ): Observable<ApiResult<ExternalBindingMutationResponse>> {
    return this.postValidatedJson('/v1/security/external-bindings', request, parseExternalBindingMutationResponse);
  }

  public updateExternalBinding(
    request: ExternalBindingUpdateRequest
  ): Observable<ApiResult<ExternalBindingMutationResponse>> {
    return this.postValidatedJson('/v1/security/external-bindings:update', request, parseExternalBindingMutationResponse);
  }

  public disableExternalBinding(
    request: ExternalBindingTargetRequest
  ): Observable<ApiResult<ExternalBindingMutationResponse>> {
    return this.postValidatedJson('/v1/security/external-bindings:disable', request, parseExternalBindingMutationResponse);
  }

  public listExternalEnrollmentPolicies(
    limit = 20
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    const boundedLimit = Number.isInteger(limit) && limit >= 1 && limit <= 100 ? limit : 20;
    return this.getValidatedJson(
      `/v1/security/external-enrollment-policies?limit=${encodeURIComponent(String(boundedLimit))}`,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public createExternalEnrollmentPolicy(
    request: ExternalEnrollmentPolicyRequest
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/external-enrollment-policies',
      request,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public updateExternalEnrollmentPolicy(
    request: ExternalEnrollmentPolicyRequest
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/external-enrollment-policies:update',
      request,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public disableExternalEnrollmentPolicy(
    request: ExternalEnrollmentPolicyTargetRequest
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/external-enrollment-policies:disable',
      request,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public listPendingExternalEnrollments(
    limit = 20
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    const boundedLimit = Number.isInteger(limit) && limit >= 1 && limit <= 100 ? limit : 20;
    return this.getValidatedJson(
      `/v1/security/external-enrollments?limit=${encodeURIComponent(String(boundedLimit))}`,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public approveExternalEnrollment(
    request: ExternalEnrollmentDecisionRequest
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/external-enrollments:approve',
      request,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public rejectExternalEnrollment(
    request: ExternalEnrollmentDecisionRequest
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/external-enrollments:reject',
      request,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public expireExternalEnrollment(
    request: ExternalEnrollmentDecisionRequest
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/external-enrollments:expire',
      request,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public simulateExternalEnrollment(
    request: ExternalBindingEvidenceFields
  ): Observable<ApiResult<ExternalEnrollmentAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/external-enrollments:simulate',
      request,
      parseExternalEnrollmentAdministrationResponse
    );
  }

  public listPipelineComponents(): Observable<ApiResult<PipelineComponentInventoryResponse>> {
    return this.getValidatedJson('/v1/pipelines/components', parsePipelineComponentInventoryResponse);
  }

  public listPipelineTemplates(): Observable<ApiResult<PipelineTemplateInventoryResponse>> {
    return this.getValidatedJson('/v1/pipelines/templates', parsePipelineTemplateInventoryResponse);
  }

  public pipelineTemplate(templateId: string): Observable<ApiResult<PipelineTemplateDetailResponse>> {
    return this.getValidatedJson(
      `/v1/pipelines/templates/${encodeURIComponent(templateId)}`,
      parsePipelineTemplateDetailResponse
    );
  }

  public activatePipelineTemplate(
    request: PipelineTemplateStateRequest
  ): Observable<ApiResult<PipelineTemplateMutationResponse>> {
    return this.postValidatedJson('/v1/pipelines/templates:activate', request, parsePipelineTemplateMutationResponse);
  }

  public deprecatePipelineTemplate(
    request: PipelineTemplateStateRequest
  ): Observable<ApiResult<PipelineTemplateMutationResponse>> {
    return this.postValidatedJson('/v1/pipelines/templates:deprecate', request, parsePipelineTemplateMutationResponse);
  }

  public disablePipelineTemplate(
    request: PipelineTemplateStateRequest
  ): Observable<ApiResult<PipelineTemplateMutationResponse>> {
    return this.postValidatedJson('/v1/pipelines/templates:disable', request, parsePipelineTemplateMutationResponse);
  }

  public bindPipelineTemplate(
    indexId: string,
    request: PipelineTemplateBindRequest
  ): Observable<ApiResult<PipelineTemplateBindResponse>> {
    return this.postValidatedJson(
      `/v1/indexes/${encodeURIComponent(indexId)}/pipeline:bind-template`,
      request,
      parsePipelineTemplateBindResponse
    );
  }

  public simulatePipelineTemplate(
    templateId: string,
    request: PipelineSimulationRequest
  ): Observable<ApiResult<PipelineSimulationResponse>> {
    return this.postValidatedJson(
      `/v1/pipelines/templates/${encodeURIComponent(templateId)}:simulate`,
      request,
      parsePipelineSimulationResponse
    );
  }

  public updatePipelineComponentSimulationPolicy(
    request: PipelineComponentSimulationPolicyRequest
  ): Observable<ApiResult<PipelineComponentPolicyResponse>> {
    return this.postValidatedJson(
      '/v1/pipelines/components:update-simulation-policy',
      request,
      parsePipelineComponentPolicyResponse
    );
  }

  public createIndex(request: IndexCreateRequest): Observable<ApiResult<IndexLifecycleMutationResponse>> {
    return this.postValidatedJson('/v1/indexes', request, parseIndexLifecycleMutationResponse);
  }

  public listIndexes(): Observable<ApiResult<IndexListResponse>> {
    return this.getValidatedJson('/v1/indexes', parseIndexListResponse);
  }

  public openIndex(indexId: string): Observable<ApiResult<IndexLifecycleMutationResponse>> {
    return this.postValidatedJson(
      `/v1/indexes/${encodeURIComponent(indexId)}:open`,
      {},
      parseIndexLifecycleMutationResponse
    );
  }

  public closeIndex(indexId: string): Observable<ApiResult<IndexLifecycleMutationResponse>> {
    return this.postValidatedJson(
      `/v1/indexes/${encodeURIComponent(indexId)}:close`,
      {},
      parseIndexLifecycleMutationResponse
    );
  }

  public configureIndexAutoStart(
    indexId: string,
    request: IndexAutoStartRequest
  ): Observable<ApiResult<IndexLifecycleMutationResponse>> {
    return this.postValidatedJson(
      `/v1/indexes/${encodeURIComponent(indexId)}/auto-start`,
      request,
      parseIndexLifecycleMutationResponse
    );
  }

  public indexDiagnostics(indexId: string): Observable<ApiResult<OperationalResult>> {
    return this.getValidatedJson(
      `/v1/indexes/${encodeURIComponent(indexId)}/diagnostics`,
      parseOperationalResult
    );
  }

  public fsckIndex(indexId: string): Observable<ApiResult<OperationalResult>> {
    return this.postValidatedJson(
      `/v1/indexes/${encodeURIComponent(indexId)}/fsck`,
      {},
      parseOperationalResult
    );
  }

  public deleteIndex(indexId: string): Observable<ApiResult<OperationalResult>> {
    return this.deleteValidatedJson(
      `/v1/indexes/${encodeURIComponent(indexId)}`,
      parseOperationalResult
    );
  }

  public listSecuritySubjects(): Observable<ApiResult<SubjectInventoryResponse>> {
    return this.getValidatedJson('/v1/security/subjects', parseSubjectInventoryResponse);
  }

  public createSecuritySubject(request: SubjectCreateRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/subjects', request, parseSecurityMutationResponse);
  }

  public disableSecuritySubject(request: SubjectTargetRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/subjects:disable', request, parseSecurityMutationResponse);
  }

  public updateSubjectSecurity(
    request: SubjectSecurityUpdateRequest
  ): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/subjects:update-security', request, parseSecurityMutationResponse);
  }

  public updateSubjectRecoveryContact(
    request: RecoveryContactUpdateRequest
  ): Observable<ApiResult<RecoveryAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/subjects:update-contact',
      request,
      parseRecoveryAdministrationResponse
    );
  }

  public issueSubjectRecovery(request: RecoveryIssueRequest): Observable<ApiResult<RecoveryIssueResponse>> {
    return this.postValidatedJson('/v1/security/subjects:issue-recovery', request, parseRecoveryIssueResponse);
  }

  public invalidateSubjectRecovery(
    request: SubjectTargetRequest
  ): Observable<ApiResult<RecoveryAdministrationResponse>> {
    return this.postValidatedJson(
      '/v1/security/subjects:invalidate-recovery',
      request,
      parseRecoveryAdministrationResponse
    );
  }

  public subjectRecoveryState(subjectId: string): Observable<ApiResult<RecoveryAdministrationResponse>> {
    return this.getValidatedJson(
      `/v1/security/subjects/${encodeURIComponent(subjectId)}/recovery-state`,
      parseRecoveryAdministrationResponse
    );
  }

  public listBrowserSessions(limit = 50): Observable<ApiResult<BrowserSessionInventoryResponse>> {
    const boundedLimit = Number.isInteger(limit) && limit >= 1 && limit <= 100 ? limit : 50;
    return this.getValidatedJson(
      `/v1/security/browser-sessions?limit=${encodeURIComponent(String(boundedLimit))}`,
      parseBrowserSessionInventoryResponse
    );
  }

  public invalidateBrowserSession(
    request: BrowserSessionInvalidateRequest
  ): Observable<ApiResult<BrowserSessionMutationResponse>> {
    return this.postValidatedJson(
      '/v1/security/browser-sessions:invalidate',
      request,
      parseBrowserSessionMutationResponse
    );
  }

  public invalidateSubjectBrowserSessions(
    request: BrowserSubjectSessionInvalidateRequest
  ): Observable<ApiResult<BrowserSessionMutationResponse>> {
    return this.postValidatedJson(
      '/v1/security/browser-sessions:invalidate-subject',
      request,
      parseBrowserSessionMutationResponse
    );
  }

  public listSecurityGroups(): Observable<ApiResult<GroupInventoryResponse>> {
    return this.getValidatedJson('/v1/security/groups', parseGroupInventoryResponse);
  }

  public createSecurityGroup(request: GroupCreateRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/groups', request, parseSecurityMutationResponse);
  }

  public disableSecurityGroup(request: GroupTargetRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/groups:disable', request, parseSecurityMutationResponse);
  }

  public addSubjectToGroup(request: GroupMembershipRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/groups:add-subject', request, parseSecurityMutationResponse);
  }

  public removeSubjectFromGroup(request: GroupMembershipRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/groups:remove-subject', request, parseSecurityMutationResponse);
  }

  public listSecurityRoles(): Observable<ApiResult<RoleInventoryResponse>> {
    return this.getValidatedJson('/v1/security/roles', parseRoleInventoryResponse);
  }

  public createSecurityRole(request: RoleCreateRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/roles', request, parseSecurityMutationResponse);
  }

  public disableSecurityRole(request: RoleTargetRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/roles:disable', request, parseSecurityMutationResponse);
  }

  public updateRolePermissions(request: RolePermissionsRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/roles:update-permissions', request, parseSecurityMutationResponse);
  }

  public assignSecurityRole(request: RoleAssignmentRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/roles:assign', request, parseSecurityMutationResponse);
  }

  public revokeSecurityRole(request: RoleAssignmentRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/roles:revoke', request, parseSecurityMutationResponse);
  }

  public listSecurityPermissions(): Observable<ApiResult<PermissionCatalogResponse>> {
    return this.getValidatedJson('/v1/security/permissions', parsePermissionCatalogResponse);
  }

  public readDocumentServerPermissionPolicy(
    documentStoreDomainId: string
  ): Observable<ApiResult<DocumentServerPermissionPolicyResponse>> {
    return this.getValidatedJson(
      `/v1/document-server/domains/${encodeURIComponent(documentStoreDomainId)}/permission-policy`,
      parseDocumentServerPermissionPolicyResponse
    );
  }

  public updateDocumentServerPermissionPolicy(
    documentStoreDomainId: string,
    request: DocumentServerPermissionPolicyRequest
  ): Observable<ApiResult<DocumentServerPermissionPolicyResponse>> {
    return this.postValidatedJson(
      `/v1/document-server/domains/${encodeURIComponent(documentStoreDomainId)}/permission-policy`,
      request,
      parseDocumentServerPermissionPolicyResponse
    );
  }

  public updateSessionAssurancePolicy(
    request: SessionAssurancePolicyRequest
  ): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson(
      '/v1/security/session-assurance-policies',
      request,
      parseSecurityMutationResponse
    );
  }

  public listIndexSecurity(): Observable<ApiResult<IndexSecurityInventoryResponse>> {
    return this.getValidatedJson('/v1/security/indexes', parseIndexSecurityInventoryResponse);
  }

  public transferIndexOwner(request: IndexOwnerTransferRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/indexes:transfer-owner', request, parseSecurityMutationResponse);
  }

  public grantIndexAcl(request: IndexAclMutationRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/indexes:grant-acl', request, parseSecurityMutationResponse);
  }

  public revokeIndexAcl(request: IndexAclMutationRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/indexes:revoke-acl', request, parseSecurityMutationResponse);
  }

  public updateIndexConfidentiality(
    request: IndexConfidentialityRequest
  ): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson(
      '/v1/security/indexes:update-confidentiality',
      request,
      parseSecurityMutationResponse
    );
  }

  public updateIndexIntegrity(request: IndexIntegrityRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/indexes:update-integrity', request, parseSecurityMutationResponse);
  }

  public updateIndexLevelRegistries(
    request: IndexLevelRegistryRequest
  ): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson(
      '/v1/security/indexes:update-level-registries',
      request,
      parseSecurityMutationResponse
    );
  }

  public updateIndexConflict(request: IndexConflictRequest): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson('/v1/security/indexes:update-conflict', request, parseSecurityMutationResponse);
  }

  public updateIndexAcceptedAuthentication(
    request: IndexAcceptedAuthenticationRequest
  ): Observable<ApiResult<SecurityMutationResponse>> {
    return this.postValidatedJson(
      '/v1/security/indexes:update-accepted-authentication',
      request,
      parseSecurityMutationResponse
    );
  }

  private getValidatedJson<T>(
    path: string,
    parser: (body: unknown) => T | undefined
  ): Observable<ApiResult<T>> {
    return this.httpClient.get<unknown>(egothorApiUrl(path), {
      observe: 'response'
    }).pipe(
      map((response: HttpResponse<unknown>) => {
        const parsed = parser(response.body);
        if (parsed === undefined) {
          return errorResult(response.status, invalidResponseError(response.status));
        }
        return successResult(response.status, parsed);
      }),
      catchError((error: unknown) => of(errorResult(statusCodeFromUnknown(error), parseUnknownHttpError(error))))
    );
  }

  private postValidatedJson<T>(
    path: string,
    body: unknown,
    parser: (body: unknown) => T | undefined
  ): Observable<ApiResult<T>> {
    return this.httpClient.post<unknown>(egothorApiUrl(path), body, {
      observe: 'response'
    }).pipe(
      map((response: HttpResponse<unknown>) => {
        const parsed = parser(response.body);
        if (parsed === undefined) {
          return errorResult(response.status, invalidResponseError(response.status));
        }
        return successResult(response.status, parsed);
      }),
      catchError((error: unknown) => of(errorResult(statusCodeFromUnknown(error), parseUnknownHttpError(error))))
    );
  }

  private deleteValidatedJson<T>(
    path: string,
    parser: (body: unknown) => T | undefined
  ): Observable<ApiResult<T>> {
    return this.httpClient.delete<unknown>(egothorApiUrl(path), {
      observe: 'response'
    }).pipe(
      map((response: HttpResponse<unknown>) => {
        const parsed = parser(response.body);
        if (parsed === undefined) {
          return errorResult(response.status, invalidResponseError(response.status));
        }
        return successResult(response.status, parsed);
      }),
      catchError((error: unknown) => of(errorResult(statusCodeFromUnknown(error), parseUnknownHttpError(error))))
    );
  }
}

function statusCodeFromUnknown(error: unknown): number {
  if (typeof error === 'object' && error !== null && 'status' in error) {
    const status = (error as { readonly status: unknown }).status;
    if (typeof status === 'number' && Number.isInteger(status) && status >= 0 && status <= 599) {
      return status;
    }
  }
  return 0;
}

function invalidResponseError(statusCode: number) {
  return {
    title: 'Unexpected backend response',
    statusCode,
    message: 'The backend response could not be safely interpreted by this frontend version.',
    category: 'system' as const
  };
}

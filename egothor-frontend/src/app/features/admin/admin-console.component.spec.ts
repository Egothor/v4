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

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { describe, it } from 'node:test';
import '@angular/compiler';
import { parseTemplate } from '@angular/compiler';
import { Routes } from '@angular/router';
import { BehaviorSubject, Subject, of } from 'rxjs';

import { routes } from '../../app.routes';
import {
  ActiveRequestListResponse,
  ActiveRequestSummary,
  AdminCapabilities,
  ApiKeyInventoryResponse,
  ApiKeyIssueResponse,
  ApiKeySummary,
  AuditEventInventoryResponse,
  AuditEventSummary,
  BrowserSessionInventoryResponse,
  BrowserSessionMutationResponse,
  BrowserSessionSummary,
  DocumentServerPermissionGrant,
  DocumentServerPermissionName,
  DocumentServerPermissionPolicyResponse,
  DocumentServerPermissionPrincipalType,
  ExternalBindingInventoryResponse,
  ExternalBindingSummary,
  ExternalEnrollmentAdministrationResponse,
  ExternalEnrollmentPolicySummary,
  ExternalEnrollmentSimulationSummary,
  PendingExternalEnrollmentSummary,
  IndexCreateRequest,
  IndexLifecycleMutationResponse,
  IndexListResponse,
  KeyInventoryResponse,
  KeyProviderInventoryResponse,
  KeyProviderSummary,
  KeySummary,
  OperationalResult,
  PipelineComponentSummary,
  RecoveryAdministrationResponse,
  RecoveryIssueResponse,
  PipelineSimulationResponse,
  PipelineTemplateSummary,
  VisibleIndexSummary
} from './admin-api-contracts';
import { ApiResult, errorResult, RedactedError, successResult } from '../../core/errors/redacted-error';
import { translate } from '../../core/i18n/translations';
import { FrontendSessionState, anonymousSessionState } from '../../core/session/session-state';
import {
  AdminConsoleComponent,
  AdminAuditState,
  AdminInventoryState,
  AdminIndexLifecycleState,
  AdminKeyState,
  AdminExternalIdentityState,
  AdminOperationsState,
  AdminPipelineState,
  AdminRecoveryAdministrationState,
  AdminSessionAdministrationState,
  AdminConsoleNavigationItem,
  AdminOperationNotice,
  adminConsoleNavigationGroups
} from './admin-console.component';

interface TestAdminConsole {
  readonly navigationGroups: typeof adminConsoleNavigationGroups;
  readonly selectedItem: AdminConsoleNavigationItem;
  readonly mobileNavigationOpen: boolean;
  toggleMobileNavigation: () => void;
  closeMobileNavigation: () => void;
  readonly indexLifecycleState: AdminIndexLifecycleState;
  readonly selectedLifecycleIndexId: string;
  selectLifecycleIndex: (indexId: string) => void;
  selectedLifecycleIndex: () => VisibleIndexSummary | undefined;
  readonly operationsState: AdminOperationsState;
  readonly pipelineState: AdminPipelineState;
  readonly auditState: AdminAuditState;
  readonly keyState: AdminKeyState;
  readonly externalIdentityState: AdminExternalIdentityState;
  readonly sessionAdministrationState: AdminSessionAdministrationState;
  readonly recoveryAdministrationState: AdminRecoveryAdministrationState;
  readonly documentServerPolicyState: {
    readonly kind: 'idle' | 'loading' | 'ready' | 'unavailable';
    readonly policy?: DocumentServerPermissionPolicyResponse;
    readonly message?: string;
    readonly reference?: string;
  };
  readonly documentServerPermissionNames: readonly DocumentServerPermissionName[];
  readonly documentServerPolicyGrants: readonly DocumentServerPermissionGrant[];
  readonly apiKeyState: {
    readonly kind: 'idle' | 'loading' | 'ready' | 'unavailable';
    readonly apiKeys?: readonly ApiKeySummary[];
    readonly oneTimeSecret?: string;
    readonly issuedApiKey?: ApiKeySummary;
    readonly message?: string;
    readonly reference?: string;
  };
  readonly apiKeyOperationReview?: {
    readonly operation: 'issue' | 'disable';
    readonly subjectId?: string;
    readonly verificationSecretRef?: string;
    readonly credentialId?: string;
    readonly notBefore?: string;
    readonly notAfter?: string;
  };
  readonly keyOperationReview?: {
    readonly operation: 'generate' | 'import' | 'assign' | 'disableOwn' | 'deleteOwn';
    readonly keyReferenceId: string;
    readonly ownerSubjectId?: string;
    readonly providerKind?: string;
    readonly algorithmId?: string;
    readonly filename?: string;
  };
  readonly externalIdentityOperationReview?: {
    readonly operation: string;
    readonly mappingId?: string;
    readonly subjectId?: string;
    readonly providerId?: string;
    readonly certificateFingerprintSha256?: string;
    readonly evidenceKindId?: string;
    readonly evidenceSchemaId?: string;
    readonly policyId?: string;
    readonly mode?: string;
    readonly enrollmentId?: string;
  };
  readonly sessionOperationReview?: {
    readonly operation: 'invalidateSession' | 'invalidateSubject';
    readonly sessionId?: string;
    readonly subjectId?: string;
  };
  readonly recoveryOperationReview?: {
    readonly operation: 'updateContact' | 'issueRecovery' | 'invalidateRecovery';
    readonly subjectId: string;
    readonly contactValue?: string;
    readonly clearContact?: boolean;
    readonly validityMinutes?: number;
    readonly requireTotpRebind?: boolean;
  };
  readonly activeRequestCancellationReview?: {
    readonly requestId: string;
  };
  readonly pipelineBindingReview?: {
    readonly indexId: string;
    readonly templateId: string;
    readonly version: number;
    readonly descriptorFingerprint: string;
  };
  readonly subjectsState: AdminInventoryState<unknown>;
  readonly groupsState: AdminInventoryState<unknown>;
  readonly rolesState: AdminInventoryState<unknown>;
  readonly permissionsState: AdminInventoryState<unknown>;
  readonly indexSecurityState: AdminInventoryState<unknown>;
  readonly operationNotice: AdminOperationNotice | undefined;
  readonly operationResult: OperationalResult | undefined;
  operationLoading: string | undefined;
  readonly selectedOperationsRequestId: string;
  createSubjectId: string;
  createSubjectDisplayName: string;
  createDisplayName: string;
  createIndexId: string;
  createOwnerSubjectId: string;
  createGroupId: string;
  createRoleId: string;
  createRolePermissions: string;
  groupMembershipGroupId: string;
  groupMembershipSubjectId: string;
  indexAclIndexId: string;
  indexAclPermission: string;
  indexAclPrincipalId: string;
  indexAcceptedAuthAllowedEvidenceSchemaIds: string;
  indexAcceptedAuthAllowedMethods: string;
  indexAcceptedAuthAllowedProviderIds: string;
  indexAcceptedAuthAllowedProviderKindIds: string;
  indexAcceptedAuthIndexId: string;
  indexConfidentialityCompartments: string;
  indexConfidentialityIndexId: string;
  indexConfidentialityLevel: string;
  indexIntegrityAllowedIngestProfiles: string;
  indexIntegrityIndexId: string;
  indexIntegrityLevel: string;
  indexOwnerSubjectId: string;
  indexOwnerTransferConfirmation: string;
  indexOwnerTransferIndexId: string;
  pipelineBindIndexId: string;
  pipelineBindTemplateId: string;
  pipelineBindVersion: number;
  pipelineBindFingerprint: string;
  pipelinePolicyComponentId: string;
  pipelinePolicyConfirmation: string;
  pipelinePolicyValue: 'ALLOWED' | 'PROHIBITED';
  pipelineSimulationInput: string;
  pipelineSimulationTemplateId: string;
  keyGenerateOwnerSubjectId: string;
  keyGenerateReferenceId: string;
  keyGenerateProviderKind: string;
  keyGenerateAlgorithmId: string;
  keyImportFilename: string;
  keyImportOwnerSubjectId: string;
  keyImportReferenceId: string;
  keyImportProviderKind: string;
  keyImportAlgorithmId: string;
  keyAssignReferenceId: string;
  keyAssignOwnerSubjectId: string;
  keyOwnReferenceId: string;
  apiKeyIssueSubjectId: string;
  apiKeyIssueVerificationSecretRef: string;
  apiKeyIssueNotBefore: string;
  apiKeyIssueNotAfter: string;
  apiKeyDisableCredentialId: string;
  sessionInventoryLimit: number;
  sessionInvalidationSessionId: string;
  sessionInvalidationSubjectId: string;
  recoverySubjectId: string;
  recoveryContactValue: string;
  recoveryClearContact: boolean;
  recoveryIssueValidityMinutes: number;
  recoveryIssueRequireTotpRebind: boolean;
  recoveryStateSubjectId: string;
  documentServerPolicyDomainId: string;
  documentServerPolicyEnabled: boolean;
  documentServerGrantPrincipalType: DocumentServerPermissionPrincipalType;
  documentServerGrantPrincipalId: string;
  documentServerGrantPermissions: DocumentServerPermissionName[];
  externalBindingMappingId: string;
  externalBindingSubjectId: string;
  externalBindingProviderId: string;
  externalBindingCertificateFingerprint: string;
  externalBindingEvidenceKindId: string;
  externalBindingEvidenceSchemaId: string;
  externalPolicyId: string;
  externalPolicyProviderId: string;
  externalPolicyProviderKindId: string;
  externalPolicyEvidenceKindId: string;
  externalPolicyEvidenceSchemaId: string;
  externalEnrollmentDecisionId: string;
  externalEnrollmentDecisionSubjectId: string;
  externalSimulationProviderId: string;
  externalSimulationCertificateFingerprint: string;
  externalSimulationEvidenceKindId: string;
  externalSimulationEvidenceSchemaId: string;
  auditLimit: number;
  adminConsoleAvailable: (state: FrontendSessionState) => boolean;
  navigationItemAvailable: (item: AdminConsoleNavigationItem, state: FrontendSessionState) => boolean;
  navigationItemLabel: (item: AdminConsoleNavigationItem, language: 'en' | 'cs') => string;
  selectedNavigationItemAvailable: (state: FrontendSessionState) => boolean;
  authStatusSelected: () => boolean;
  operationsSelected: () => boolean;
  sessionAdministrationSelected: () => boolean;
  recoveryAdministrationSelected: () => boolean;
  pipelineAdministrationSelected: () => boolean;
  apiKeyLifecycleSelected: () => boolean;
  keyAdministrationSelected: () => boolean;
  externalIdentityAdministrationSelected: () => boolean;
  auditAdministrationSelected: () => boolean;
  accountSecuritySelected: () => boolean;
  documentServerPermissionPolicySelected: () => boolean;
  navigationGroupExpanded: (group: typeof adminConsoleNavigationGroups[number]) => boolean;
  toggleNavigationGroup: (group: typeof adminConsoleNavigationGroups[number]) => void;
  visibleNavigationItems: (group: typeof adminConsoleNavigationGroups[number]) => readonly AdminConsoleNavigationItem[];
  safePipelineDisplay: (value: string) => string;
  safePipelineDisplayList: (values: readonly string[]) => string;
  safeKeyDisplay: (value: string) => string;
  safeKeyDisplayList: (values: readonly string[]) => string;
  safeApiKeyDisplay: (value: string) => string;
  safeExternalIdentityDisplay: (value: string) => string;
  safeDocumentServerPolicyDisplay: (value: string) => string;
  safeAuditDisplay: (value: string) => string;
  roleAssignmentRoleId: string;
  roleAssignmentSubjectId: string;
  sessionAssuranceAllowedCompartments: string;
  sessionAssuranceAuthenticationMethods: string;
  sessionAssurancePolicyId: string;
  sessionAssuranceProviderIds: string;
  selectItem: (item: AdminConsoleNavigationItem) => void;
  ngOnInit: () => void;
  refreshOperationsList: () => void;
  selectOperationsRequest: (requestId: string) => void;
  selectedOperationsRequest: () => ActiveRequestSummary | undefined;
  reviewActiveRequestCancellation: (requestId: string) => void;
  cancelActiveRequestCancellationReview: () => void;
  confirmActiveRequestCancellation: () => void;
  refreshSessionAdministrationList: () => void;
  selectBrowserSession: (sessionId: string) => void;
  selectedBrowserSession: () => BrowserSessionSummary | undefined;
  browserSessionSelected: (sessionId: string) => boolean;
  reviewBrowserSessionInvalidation: (sessionId?: string) => void;
  reviewSubjectSessionInvalidation: () => void;
  cancelSessionOperationReview: () => void;
  confirmSessionOperation: () => void;
  refreshRecoveryState: () => void;
  loadDocumentServerPermissionPolicy: () => void;
  addDocumentServerPolicyGrant: () => void;
  removeDocumentServerPolicyGrant: (index: number) => void;
  saveDocumentServerPermissionPolicy: () => void;
  setDocumentServerGrantPermission: (permission: DocumentServerPermissionName, selected: boolean) => void;
  documentServerGrantPermissionSelected: (permission: DocumentServerPermissionName) => boolean;
  reviewRecoveryContactUpdate: () => void;
  reviewRecoveryIssue: () => void;
  reviewRecoveryInvalidation: () => void;
  cancelRecoveryOperationReview: () => void;
  confirmRecoveryOperation: () => void;
  refreshPipelineList: () => void;
  refreshAuditList: () => void;
  updateAuditLimit: (limit: number) => void;
  olderAuditPage: () => void;
  newerAuditPage: () => void;
  selectAuditEvent: (event: AuditEventSummary) => void;
  selectedAuditEvent: () => AuditEventSummary | undefined;
  auditEventSelected: (event: AuditEventSummary) => boolean;
  loadPipelineTemplate: (templateId: string) => void;
  setPipelineTemplateConfirmation: (templateId: string, value: string) => void;
  pipelineTemplateConfirmed: (template: PipelineTemplateSummary) => boolean;
  reviewPipelineTemplateBinding: () => void;
  cancelPipelineTemplateBindingReview: () => void;
  activatePipelineTemplate: (template: PipelineTemplateSummary) => void;
  deprecatePipelineTemplate: (template: PipelineTemplateSummary) => void;
  disablePipelineTemplate: (template: PipelineTemplateSummary) => void;
  bindPipelineTemplate: () => void;
  simulatePipelineTemplate: () => void;
  updatePipelineComponentSimulationPolicy: () => void;
  refreshKeyList: () => void;
  selectKeyProvider: (providerKind: string) => void;
  selectedKeyProvider: () => KeyProviderSummary | undefined;
  keyProviderSelected: (providerKind: string) => boolean;
  selectKey: (keyReferenceId: string) => void;
  selectedKey: () => KeySummary | undefined;
  keySelected: (keyReferenceId: string) => boolean;
  reviewKeyGeneration: () => void;
  reviewKeyImport: () => void;
  reviewKeyAssignment: () => void;
  reviewOwnKeyRetirement: (operation: 'disableOwn' | 'deleteOwn') => void;
  cancelKeyOperationReview: () => void;
  confirmKeyOperation: () => void;
  refreshApiKeyList: () => void;
  selectApiKey: (credentialId: string) => void;
  selectedApiKey: () => ApiKeySummary | undefined;
  apiKeySelected: (credentialId: string) => boolean;
  reviewApiKeyIssue: () => void;
  reviewApiKeyDisable: (credentialId?: string) => void;
  cancelApiKeyReview: () => void;
  confirmApiKeyOperation: () => void;
  refreshExternalIdentityList: () => void;
  selectExternalBinding: (mappingId: string) => void;
  selectedExternalBinding: () => ExternalBindingSummary | undefined;
  externalBindingSelected: (mappingId: string) => boolean;
  selectExternalPolicy: (policyId: string) => void;
  selectedExternalPolicy: () => ExternalEnrollmentPolicySummary | undefined;
  externalPolicySelected: (policyId: string) => boolean;
  selectExternalEnrollment: (enrollmentId: string) => void;
  selectedExternalEnrollment: () => PendingExternalEnrollmentSummary | undefined;
  externalEnrollmentSelected: (enrollmentId: string) => boolean;
  reviewExternalBinding: (operation: 'createBinding' | 'updateBinding' | 'disableBinding') => void;
  reviewExternalPolicy: (operation: 'createPolicy' | 'updatePolicy' | 'disablePolicy') => void;
  reviewExternalEnrollmentDecision: (operation: 'approveEnrollment' | 'rejectEnrollment' | 'expireEnrollment') => void;
  reviewExternalEnrollmentSimulation: () => void;
  cancelExternalIdentityReview: () => void;
  confirmExternalIdentityOperation: () => void;
  refreshIndexList: () => void;
  createIndex: () => void;
  createSubject: () => void;
  openIndex: (indexId: string) => void;
  closeIndex: (indexId: string) => void;
  setAutoStartValue: (indexId: string, value: boolean) => void;
  configureAutoStart: (indexId: string) => void;
  loadDiagnostics: (indexId: string) => void;
  runFsck: (indexId: string) => void;
  setDeleteConfirmation: (indexId: string, value: string) => void;
  deleteIndex: (indexId: string) => void;
  createGroup: () => void;
  addSubjectToGroup: () => void;
  createRole: () => void;
  assignRole: () => void;
  updateSessionAssurance: () => void;
  transferIndexOwner: () => void;
  grantIndexAcl: () => void;
  updateIndexAcceptedAuthentication: () => void;
  updateIndexConfidentiality: () => void;
  updateIndexIntegrity: () => void;
}

interface AdminApiCall {
  readonly method: string;
  readonly payload?: unknown;
}

interface LifecycleErrorCase {
  readonly label: string;
  readonly error: RedactedError;
  readonly expectedMessage: string;
}

interface OperationsFixtureOverrides {
  readonly activeRequests?: ActiveRequestListResponse;
  readonly diagnostics?: OperationalResult;
  readonly readiness?: OperationalResult;
  readonly liveness?: OperationalResult;
  readonly components?: readonly PipelineComponentSummary[];
  readonly templates?: readonly PipelineTemplateSummary[];
  readonly templateDetail?: PipelineTemplateSummary;
  readonly simulation?: PipelineSimulationResponse;
  readonly audit?: AuditEventInventoryResponse;
  readonly apiKeys?: ApiKeyInventoryResponse;
  readonly apiKeyIssue?: ApiKeyIssueResponse;
  readonly browserSessions?: BrowserSessionInventoryResponse;
  readonly browserSessionMutation?: BrowserSessionMutationResponse;
  readonly recoveryState?: RecoveryAdministrationResponse;
  readonly recoveryIssue?: RecoveryIssueResponse;
  readonly documentServerPolicy?: DocumentServerPermissionPolicyResponse;
  readonly externalBindings?: ExternalBindingInventoryResponse;
  readonly externalEnrollment?: ExternalEnrollmentAdministrationResponse;
  readonly keyProviders?: KeyProviderInventoryResponse;
  readonly adminKeys?: KeyInventoryResponse;
  readonly ownKeys?: KeyInventoryResponse;
}

describe('AdminConsoleComponent', () => {
  it('is wired as the administrator console route', async () => {
    const consoleRoute = routes.find((route) => route.path === 'console');
    const loadedRoutes = await consoleRoute?.loadChildren?.() as Routes;

    assert.equal(consoleRoute?.loadComponent, undefined);
    assert.equal(Array.isArray(loadedRoutes), true);
    assert.equal(loadedRoutes[0]?.component, AdminConsoleComponent);
    assert.equal(consoleRoute?.title, 'EGOTHOR Console');
  });

  it('renders the shell template with a return-to-search action', () => {
    const parsedTemplate = parseTemplate(adminConsoleTemplate, 'admin-console.component.html');

    assert.deepEqual(parsedTemplate.errors ?? [], []);
    assert.equal(adminConsoleTemplate.includes('routerLink="/"'), true);
    assert.equal(adminConsoleTemplate.includes('admin.returnToSearch'), true);
    assert.equal(adminConsoleTemplate.includes('admin.requiresAdminTitle'), true);
    assert.equal(adminConsoleTemplate.includes('admin.summary'), true);
    assert.equal(adminNavigationTemplate.includes('admin.limitedForSession'), true);
    assert.equal(adminConsoleTemplate.includes('admin.notAvailableTitle'), true);
    assert.equal(adminConsoleTemplate.includes('SECURITY_ADMIN'), false);
    assert.equal(adminConsoleTemplate.includes('SERVER_ADMIN'), false);
    assert.equal(adminConsoleTemplate.includes('permission:'), false);
    assert.equal(adminNavigationTemplate.includes('labels.item(item, language)'), true);
    assert.equal(adminNavigationTemplate.includes('labels.summary(item, language)'), true);
    assert.equal(adminNavigationTemplate.includes('admin.consoleNavigation'), true);
    assert.equal(adminConsoleTemplate.includes('admin.operationsEyebrow'), true);
    assert.equal(adminConsoleTemplate.includes('admin.operationsCancellationReviewTitle'), true);
    assert.equal(adminConsoleTemplate.includes('Review cancellation probe'), false);
    assert.equal(adminConsoleTemplate.includes('Not implemented in this UI slice'), false);
  });

  it('localizes administrator operations shell copy in English and Czech', () => {
    assert.equal(translate('admin.operationsEyebrow', 'en'), 'Operations administration');
    assert.equal(translate('admin.operationsEyebrow', 'cs'), 'Administrace operací');
    assert.equal(translate('admin.operationsTitle', 'cs'), 'Operační stav');
    assert.equal(translate('admin.operationsRefresh', 'cs'), 'Obnovit');
    assert.equal(translate('admin.operationsCancellationReviewTitle', 'cs'), 'Zkontrolovat sondu zrušení');
    assert.equal(translate('admin.operationsActiveRequestsLabel', 'cs'), 'Aktivní HTTP požadavky');
    assert.equal(adminConsoleTemplate.includes('Operations administration'), false);
    assert.equal(adminConsoleTemplate.includes('Operational status'), false);
    assert.equal(adminConsoleTemplate.includes('Active HTTP requests'), false);
  });

  it('defines grouped navigation for admin slices', () => {
    assert.deepEqual(adminConsoleNavigationGroups.map((group) => group.label), [
      'Overview and operations',
      'Index management',
      'Security administration',
      'Access policy',
      'Identity and credentials',
      'Pipelines and keys',
      'Audit'
    ]);
    assert.deepEqual(adminConsoleNavigationGroups.flatMap((group) => group.items.map((item) => item.label)), [
      'Overview',
      'Health and readiness',
      'Active requests',
      'Server diagnostics',
      'Indexes',
      'Metaindexes',
      'Create index',
      'Auto-start',
      'Subjects',
      'Groups',
      'Roles and permissions',
      'Session assurance',
      'Browser sessions',
      'Recovery administration',
      'Index ACLs',
      'Labels and integrity policy',
      'Conflict-of-interest policy',
      'Document-server permission policy',
      'API keys',
      'Account security',
      'External identity bindings',
      'Enrollment/provisioning',
      'mTLS / trusted proxy status',
      'Pipeline templates',
      'Index template bindings',
      'Key providers and key inventory',
      'Audit summaries'
    ]);
    const component = new AdminConsoleComponent(sessionService(authenticatedAdminState())) as unknown as TestAdminConsole;
    const translatedLabels = adminConsoleNavigationGroups.flatMap((group) =>
      group.items.map((item) => component.navigationItemLabel(item, 'en'))
    );
    assert.equal(new Set(translatedLabels).size, translatedLabels.length);
    assert.equal(adminConsoleNavigationGroups.flatMap((group) => group.items).length, 27);
    assert.equal(adminConsoleNavigationGroups.flatMap((group) => group.items).some((item) => item.id === 'evidence-diagnostics'), false);
    assert.equal(translatedLabels.includes('Reserved area'), false);
    assert.deepEqual(new Set(adminConsoleNavigationGroups.flatMap((group) => group.items.map((item) => item.capability))), new Set([
      'adminConsole',
      'metaIndexAdministration',
      'operationsAdministration',
      'indexLifecycle',
      'securityAdministration',
      'accessPolicyAdministration',
      'pipelineAdministration',
      'keyProviderAdministration',
      'auditRead'
    ]));
  });

  it('uses inventory-backed selectors for normal existing-entity workflows', () => {
    assert.equal(adminConsoleTemplate.includes('<mat-select name="createOwnerSubjectId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="subjectSecuritySubjectId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="groupMembershipGroupId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="groupMembershipSubjectId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="roleAssignmentSubjectId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="roleAssignmentRoleId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="rolePermissionsRoleId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="pipelineBindIndexId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="pipelineSimulationTemplateId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="pipelinePolicyComponentId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="apiKeyIssueSubjectId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="apiKeyDisableCredentialId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="keyAssignReferenceId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="keyOwnReferenceId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="indexAclIndexId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="indexAclPrincipalId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="documentServerGrantPrincipalId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="externalBindingMappingId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="externalEnrollmentDecisionId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="sessionInvalidationSessionId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="sessionInvalidationSubjectId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="recoveryStateSubjectId"'), true);
    assert.equal(adminConsoleTemplate.includes('<mat-select name="recoverySubjectId"'), true);
    assert.equal(adminConsoleTemplate.includes('<input matInput name="pipelineSimulationTemplateId"'), false);
    assert.equal(adminConsoleTemplate.includes('<input matInput name="pipelineBindIndexId"'), false);
    assert.equal(adminConsoleTemplate.includes('<input matInput name="indexAclPrincipalId"'), false);
    assert.equal(adminConsoleTemplate.includes('<input matInput name="documentServerGrantPrincipalId"'), false);
    assert.equal(adminConsoleTemplate.includes('<input matInput name="apiKeyDisableCredentialId"'), false);
    assert.equal(adminConsoleTemplate.includes('<input matInput name="keyOwnReferenceId"'), false);
    assert.equal(adminConsoleTemplate.includes('<input matInput name="sessionInvalidationSubjectId"'), false);
    assert.equal(adminConsoleTemplate.includes('<input matInput name="recoverySubjectId"'), false);
    assert.equal(adminConsoleTemplate.includes('pipelineTemplateOptionLabel(template)'), true);
    assert.equal(adminConsoleTemplate.includes('Advanced provider id fallback'), true);
  });

  it('renders route-backed document-server permission policy administration without token issuance UI', () => {
    assert.equal(adminConsoleTemplate.includes('Document-server permission policy'), true);
    assert.equal(adminConsoleTemplate.includes('documentServerPolicyDomainId'), true);
    assert.equal(adminConsoleTemplate.includes('documentServerGrantPrincipalType'), true);
    assert.equal(adminConsoleTemplate.includes('DOCUMENT_READ_CURRENT'), false);
    assert.equal(adminConsoleTemplate.includes('/v1/document-server/tokens'), false);
    assert.equal(adminConsoleTemplate.includes('document-server/tokens'), false);
    assert.equal(adminConsoleTemplate.includes('localStorage'), false);
    assert.equal(adminConsoleTemplate.includes('sessionStorage'), false);
  });

  it('loads and renders a document-server permission policy with subject group and role grants', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(navigationItemById('document-server-permission-policy'));
    component.documentServerPolicyDomainId = 'domain-alpha';
    component.loadDocumentServerPermissionPolicy();

    assert.equal(component.documentServerPermissionPolicySelected(), true);
    assert.equal(component.documentServerPolicyState.kind, 'ready');
    assert.equal(component.documentServerPolicyGrants.length, 3);
    assert.deepEqual(
      component.documentServerPolicyGrants.map((grant) => grant.principalType),
      ['SUBJECT', 'GROUP', 'ROLE']
    );
    assert.deepEqual(calls.filter((call) => call.method === 'readDocumentServerPermissionPolicy'), [{
      method: 'readDocumentServerPermissionPolicy',
      payload: 'domain-alpha'
    }]);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('stages subject group and role document-server grants from the closed permission list', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([])
    ) as unknown as TestAdminConsole;

    component.documentServerGrantPrincipalType = 'SUBJECT';
    component.documentServerGrantPrincipalId = 'subject-1';
    component.setDocumentServerGrantPermission('DOCUMENT_READ_CURRENT', true);
    component.addDocumentServerPolicyGrant();
    component.documentServerGrantPrincipalType = 'GROUP';
    component.documentServerGrantPrincipalId = 'group-1';
    component.setDocumentServerGrantPermission('DOCUMENT_LIST_VERSIONS', true);
    component.addDocumentServerPolicyGrant();
    component.documentServerGrantPrincipalType = 'ROLE';
    component.documentServerGrantPrincipalId = 'role-1';
    component.setDocumentServerGrantPermission('DOCUMENT_STORE', true);
    component.addDocumentServerPolicyGrant();

    assert.deepEqual(component.documentServerPermissionNames, [
      'DOCUMENT_STORE',
      'DOCUMENT_READ_CURRENT',
      'DOCUMENT_READ_HISTORICAL',
      'DOCUMENT_LIST_VERSIONS',
      'DOCUMENT_READ_METADATA',
      'DOCUMENT_READ_PROJECTION',
      'DOCUMENT_READ_SNIPPET',
      'DOCUMENT_REPORT_SOURCE_INDEXING_MARKER',
      'DOCUMENT_RECLASSIFY',
      'DOCUMENT_RETENTION_MUTATE',
      'DOCUMENT_PURGE',
      'DOCUMENT_TOKEN_ISSUE'
    ]);
    assert.equal(component.documentServerPolicyGrants.length, 3);
    assert.deepEqual(component.documentServerPolicyGrants.map((grant) => grant.principalType), ['SUBJECT', 'GROUP', 'ROLE']);
    assert.deepEqual(component.documentServerPolicyGrants[0]?.permissions, ['DOCUMENT_READ_CURRENT']);
    assert.deepEqual(component.documentServerPolicyGrants[1]?.permissions, ['DOCUMENT_LIST_VERSIONS']);
    assert.deepEqual(component.documentServerPolicyGrants[2]?.permissions, ['DOCUMENT_STORE']);
  });

  it('submits a bounded document-server permission policy DTO to the K10d POST route adapter', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.documentServerPolicyDomainId = 'domain-alpha';
    component.documentServerPolicyEnabled = true;
    component.documentServerGrantPrincipalType = 'GROUP';
    component.documentServerGrantPrincipalId = 'group-1';
    component.setDocumentServerGrantPermission('DOCUMENT_READ_CURRENT', true);
    component.setDocumentServerGrantPermission('DOCUMENT_READ_METADATA', true);
    component.addDocumentServerPolicyGrant();
    component.saveDocumentServerPermissionPolicy();

    const postCall = calls.find((call) => call.method === 'updateDocumentServerPermissionPolicy');
    assert.ok(postCall);
    assert.deepEqual(postCall.payload, {
      documentStoreDomainId: 'domain-alpha',
      request: {
        domainId: 'domain-alpha',
        enabled: true,
        grants: [{
          principalType: 'GROUP',
          principalId: 'group-1',
          enabled: true,
          permissions: ['DOCUMENT_READ_CURRENT', 'DOCUMENT_READ_METADATA']
        }]
      }
    });
    assert.equal(component.documentServerPolicyState.kind, 'ready');
    assert.equal(component.operationNotice?.kind, 'success');
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('blocks empty document-server policy domains and displays backend errors safely', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls, {
        title: 'Validation failed',
        message: 'The submitted document-server permission policy was rejected.',
        category: 'system',
        statusCode: 422,
        requestId: 'req-safe',
        correlationId: 'corr-safe',
        retryable: false
      })
    ) as unknown as TestAdminConsole;

    component.documentServerPolicyDomainId = ' ';
    component.loadDocumentServerPermissionPolicy();
    assert.equal(calls.some((call) => call.method === 'readDocumentServerPermissionPolicy'), false);
    assert.equal(component.documentServerPolicyState.kind, 'unavailable');
    component.documentServerPolicyDomainId = 'domain-alpha';
    component.loadDocumentServerPermissionPolicy();

    assert.equal(component.documentServerPolicyState.kind, 'unavailable');
    assert.equal(component.operationNotice?.kind, 'error');
    assert.equal(component.operationNotice?.reference, 'Request req-safe; correlation corr-safe');
    assert.equal(component.operationNotice?.message.includes('token'), false);
    assert.equal(component.operationNotice?.message.includes('Bearer'), false);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('uses safe current-session admin capabilities for console navigation only', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState())
    ) as unknown as TestAdminConsole;
    const indexItem = adminConsoleNavigationGroups[1].items[0];
    const authStatusItem = adminConsoleNavigationGroups[4].items[4];
    const pipelineItem = adminConsoleNavigationGroups[5].items[0];
    const noCapabilities = authenticatedAdminState(capabilitySet({}));
    const operationsOnly = authenticatedAdminState(capabilitySet({
      adminConsole: true,
      operationsAdministration: true
    }));
    const pipelineOnly = authenticatedAdminState(capabilitySet({
      adminConsole: true,
      pipelineAdministration: true
    }));

    assert.equal(component.adminConsoleAvailable(authenticatedAdminState()), true);
    assert.equal(component.adminConsoleAvailable(noCapabilities), false);
    assert.equal(component.navigationItemAvailable(indexItem, authenticatedAdminState()), true);
    assert.equal(component.navigationItemAvailable(indexItem, pipelineOnly), false);
    assert.equal(component.navigationItemAvailable(authStatusItem, operationsOnly), true);
    assert.equal(component.navigationItemAvailable(pipelineItem, pipelineOnly), true);

    component.selectItem(indexItem);

    assert.equal(component.selectedNavigationItemAvailable(pipelineOnly), false);
    component.selectItem(authStatusItem);
    assert.equal(component.authStatusSelected(), true);
    assert.equal(component.selectedNavigationItemAvailable(operationsOnly), true);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('expands only the active navigation section by default while allowing inactive sections to open', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState())
    ) as unknown as TestAdminConsole;
    const operationsGroup = adminConsoleNavigationGroups[0];
    const indexGroup = adminConsoleNavigationGroups[1];

    assert.equal(component.navigationGroupExpanded(operationsGroup), true);
    assert.equal(component.navigationGroupExpanded(indexGroup), false);
    assert.deepEqual(component.visibleNavigationItems(indexGroup), []);

    component.toggleNavigationGroup(indexGroup);

    assert.equal(component.navigationGroupExpanded(indexGroup), true);
    assert.equal(component.visibleNavigationItems(indexGroup).length, indexGroup.items.length);

    component.selectItem(indexGroup.items[0]);

    assert.equal(component.navigationGroupExpanded(indexGroup), true);
  });

  it('loads the default operations page on first component initialization', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.ngOnInit();

    assert.equal(component.operationsState.kind, 'ready');
    assert.deepEqual(calls.map((call) => call.method), [
      'activeRequests',
      'serverDiagnostics',
      'readyWithDetails',
      'live'
    ]);
  });

  it('does not refetch a selected deep link when the view initializes', () => {
    const calls: AdminApiCall[] = [];
    const queryParamMap = new BehaviorSubject({
      get: (key: string) => key === 'section' ? 'indexes' : null
    });
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls),
      undefined,
      { queryParamMap } as never
    );

    component.ngOnInit();

    assert.deepEqual(calls.map((call) => call.method), ['list', 'subjects']);
  });

  it('requests a view render after the first route-backed loader completes', () => {
    const calls: AdminApiCall[] = [];
    const renderRequests = {
      markForCheck: 0,
      detectChanges: 0
    };
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls),
      undefined,
      undefined,
      {
        markForCheck: () => {
          renderRequests.markForCheck += 1;
        },
        detectChanges: () => {
          renderRequests.detectChanges += 1;
        }
      } as never
    ) as unknown as TestAdminConsole;

    component.ngOnInit();

    assert.equal(component.operationsState.kind, 'ready');
    assert.equal(renderRequests.markForCheck > 0, true);
    assert.equal(renderRequests.detectChanges > 0, true);
  });

  it('does not request view rendering after the admin component is destroyed', () => {
    const calls: AdminApiCall[] = [];
    const renderRequests = {
      markForCheck: 0,
      detectChanges: 0
    };
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls),
      undefined,
      undefined,
      {
        markForCheck: () => {
          renderRequests.markForCheck += 1;
        },
        detectChanges: () => {
          renderRequests.detectChanges += 1;
        }
      } as never
    );

    component.ngOnInit();
    const markForCheckBeforeDestroy = renderRequests.markForCheck;
    const detectChangesBeforeDestroy = renderRequests.detectChanges;

    component.ngOnDestroy();

    assert.doesNotThrow(() => {
      (component as unknown as { requestViewRender: () => void }).requestViewRender();
    });
    assert.equal(renderRequests.markForCheck, markForCheckBeforeDestroy);
    assert.equal(renderRequests.detectChanges, detectChangesBeforeDestroy);
  });

  it('exposes account security as a recovery-backed local password lifecycle path', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState())
    ) as unknown as TestAdminConsole;
    const accountItem = adminConsoleNavigationGroups[4].items.find((item) => item.id === 'account-security');

    assert.notEqual(accountItem, undefined);
    component.selectItem(accountItem as AdminConsoleNavigationItem);

    assert.equal(component.accountSecuritySelected(), true);
    assert.equal(component.navigationItemLabel(accountItem as AdminConsoleNavigationItem, 'en'), 'Account security');
    assert.equal(component.navigationItemLabel(accountItem as AdminConsoleNavigationItem, 'cs'), 'Zabezpečení účtu');
    assert.equal(adminConsoleTemplate.includes('admin.accountSecurityOpenRecovery'), true);
    assert.equal(adminConsoleTemplate.includes('[(ngModel)]="currentPassword"'), false);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('selects account security from the shell account-menu route query', () => {
    const queryParamMap = new BehaviorSubject({
      get: (key: string) => key === 'section' ? 'account-security' : null
    });
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      undefined,
      undefined,
      {
        queryParamMap
      } as never
    ) as unknown as TestAdminConsole;

    assert.equal(component.accountSecuritySelected(), true);
    assert.equal(component.navigationGroupExpanded(adminConsoleNavigationGroups[4]), true);

    queryParamMap.next({
      get: (key: string) => key === 'section' ? 'indexes' : null
    });

    assert.equal(component.indexLifecycleSelected(), true);
    assert.equal(component.navigationGroupExpanded(adminConsoleNavigationGroups[1]), true);
  });

  it('keeps selected administration sections in URL history and closes the mobile menu', () => {
    const queryParamMap = new BehaviorSubject({
      get: (key: string) => key === 'section' ? 'overview' : null
    });
    const navigationCalls: Array<{ section: string; replaceUrl?: boolean }> = [];
    const router = {
      navigate: async (_commands: readonly string[], options: { queryParams: { section: string }; replaceUrl?: boolean }) => {
        navigationCalls.push({ section: options.queryParams.section, replaceUrl: options.replaceUrl });
        queryParamMap.next({ get: (key: string) => key === 'section' ? options.queryParams.section : null });
        return true;
      }
    };
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([]),
      undefined,
      { queryParamMap } as never,
      undefined,
      router as never
    ) as unknown as TestAdminConsole;
    let mobileFocusReturns = 0;
    (component as unknown as { navigationComponent: { focusMobileToggle: () => void } }).navigationComponent = {
      focusMobileToggle: () => { mobileFocusReturns += 1; }
    };

    component.toggleMobileNavigation();
    assert.equal(component.mobileNavigationOpen, true);
    component.closeMobileNavigation();
    assert.equal(component.mobileNavigationOpen, false);
    assert.equal(mobileFocusReturns, 1);
    component.toggleMobileNavigation();
    component.selectItem(adminConsoleNavigationGroups[1].items[2]);
    assert.deepEqual(navigationCalls, [{ section: 'create-index', replaceUrl: undefined }]);
    assert.equal(component.selectedItem.id, 'create-index');
    assert.equal(component.mobileNavigationOpen, false);
    assert.equal(mobileFocusReturns, 2);

    queryParamMap.next({ get: (key: string) => key === 'section' ? 'overview' : null });
    assert.equal(component.selectedItem.id, 'overview');
    assert.equal(adminNavigationTemplate.includes('[queryParams]="{ section: item.id }"'), true);
  });

  it('restores every retained destination with a distinct localized heading', () => {
    const queryParamMap = new BehaviorSubject({
      get: (key: string) => key === 'section' ? 'overview' : null
    });
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([]),
      undefined,
      { queryParamMap } as never
    ) as unknown as TestAdminConsole;
    const items = adminConsoleNavigationGroups.flatMap((group) => group.items);
    const englishLabels = new Set<string>();
    const czechLabels = new Set<string>();

    for (const item of items) {
      queryParamMap.next({ get: (key: string) => key === 'section' ? item.id : null });
      assert.equal(component.selectedItem.id, item.id);
      englishLabels.add(component.navigationItemLabel(item, 'en'));
      czechLabels.add(component.navigationItemLabel(item, 'cs'));
    }

    assert.equal(items.length, 27);
    assert.equal(englishLabels.size, items.length);
    assert.equal(czechLabels.size, items.length);
  });

  it('resolves invalid and unavailable deep links without loading inaccessible domains', () => {
    const calls: AdminApiCall[] = [];
    const queryParamMap = new BehaviorSubject({
      get: (key: string) => key === 'section' ? 'active-requests' : null
    });
    const corrections: string[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState(capabilitySet({ adminConsole: true, indexLifecycle: true }))),
      adminApi(calls),
      undefined,
      { queryParamMap } as never,
      undefined,
      { navigate: async (_commands: readonly string[], options: { queryParams: { section: string } }) => {
        corrections.push(options.queryParams.section);
        return true;
      } } as never
    ) as unknown as TestAdminConsole;

    assert.equal(component.selectedItem.id, 'indexes');
    assert.deepEqual(corrections, ['indexes']);
    assert.deepEqual(calls.map((call) => call.method), ['list', 'subjects']);
    queryParamMap.next({ get: (key: string) => key === 'section' ? 'unknown' : null });
    assert.equal(component.selectedItem.id, 'indexes');
    assert.deepEqual(corrections, ['indexes', 'indexes']);
    assert.equal(calls.some((call) => call.method === 'activeRequests'), false);
  });

  it('clears display-once API-key custody when browser history leaves its section', () => {
    const queryParamMap = new BehaviorSubject({
      get: (key: string) => key === 'section' ? 'api-keys' : null
    });
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      undefined,
      undefined,
      { queryParamMap } as never
    ) as unknown as TestAdminConsole;
    (component as unknown as { apiKeyState: unknown }).apiKeyState = {
      kind: 'ready',
      apiKeys: [],
      oneTimeSecret: 'display-once-value'
    };

    queryParamMap.next({ get: (key: string) => key === 'section' ? 'indexes' : null });

    assert.equal(component.selectedItem.id, 'indexes');
    assert.equal(component.apiKeyState.oneTimeSecret, undefined);
  });

  it('reaches the operations page and refreshes safe route-backed summaries', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;
    const operationsItem = adminConsoleNavigationGroups[0].items[0];

    assert.equal(component.operationsSelected(), true);
    component.selectItem(operationsItem);

    assert.equal(component.operationsState.kind, 'ready');
    if (component.operationsState.kind === 'ready') {
      assert.equal(component.operationsState.activeRequests[0]?.routeIdentifier, '/v1/operations/diagnostics/server');
      assert.equal(component.operationsState.diagnostics.action, 'serverDiagnostics');
      assert.equal(component.operationsState.readiness.action, 'readiness');
      assert.equal(component.operationsState.liveness.action, 'liveness');
      assert.equal(component.operationsState.reference, 'Request req-admin; correlation corr-admin');
    }
    assert.deepEqual(calls.map((call) => call.method), [
      'activeRequests',
      'serverDiagnostics',
      'readyWithDetails',
      'live'
    ]);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('keeps direct operations access limited when the operation hint is absent', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState(capabilitySet({
        adminConsole: true
      }))),
      adminApi([])
    ) as unknown as TestAdminConsole;

    assert.equal(component.selectedItem.label, 'Overview');
    assert.equal(component.selectedNavigationItemAvailable(authenticatedAdminState(capabilitySet({
      adminConsole: true
    }))), false);
    assert.equal(adminConsoleTemplate.includes('admin.limitedTitle'), true);
  });

  it('selects active request details without rendering unsafe operations fixtures', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.refreshOperationsList();
    component.selectOperationsRequest('req-1');

    assert.equal(component.selectedOperationsRequest()?.requestId, 'req-1');
    assert.equal(component.selectedOperationsRequestId, 'req-1');
    assert.equal(adminConsoleTemplate.includes('[title]="selectedRequest.principalId"'), true);
    for (const unsafeText of [
      'Bearer',
      'Authorization',
      'raw headers',
      'raw request bodies',
      'provider secret',
      'certificate material',
      'stack trace'
    ]) {
      assert.equal(adminConsoleTemplate.includes(unsafeText), false, unsafeText);
    }
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('runs reviewed active request cancellation probes through the operations route', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.refreshOperationsList();
    component.reviewActiveRequestCancellation('req-1');
    assert.equal(component.activeRequestCancellationReview?.requestId, 'req-1');
    component.cancelActiveRequestCancellationReview();
    assert.equal(component.activeRequestCancellationReview, undefined);
    component.reviewActiveRequestCancellation('req-1');
    component.confirmActiveRequestCancellation();

    assert.deepEqual(calls.map((call) => call.method), [
      'activeRequests',
      'serverDiagnostics',
      'readyWithDetails',
      'live',
      'activeRequestCancel',
      'activeRequests',
      'serverDiagnostics',
      'readyWithDetails',
      'live'
    ]);
    assert.deepEqual(calls.find((call) => call.method === 'activeRequestCancel')?.payload, {
      requestId: 'req-1'
    });
    assert.equal(component.operationNotice?.message.includes('NOT_CANCELLABLE'), true);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('does not render malicious diagnostics readiness or liveness allowed-field text', () => {
    const markers = [
      'Authorization: Bearer token-value',
      'rawQuery=secret-value',
      '/var/lib/egothor/private/index',
      'java.lang.IllegalStateException: stack trace',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----'
    ];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([], undefined, {
        diagnostics: sensitiveOperationalResult('serverDiagnostics', markers[0], markers),
        readiness: sensitiveOperationalResult('readiness', markers[2], markers),
        liveness: sensitiveOperationalResult('liveness', markers[3], markers)
      })
    ) as unknown as TestAdminConsole;

    component.refreshOperationsList();

    assert.equal(component.operationsState.kind, 'ready');
    const renderedText = simulatedOperationsDomText(component.operationsState);
    assert.equal(renderedText.includes('Liveness summary is available.'), true);
    assert.equal(renderedText.includes('Readiness summary is available.'), true);
    assert.equal(renderedText.includes('Server diagnostics summary is available.'), true);
    assert.equal(renderedText.includes('diagnostic warning(s) were returned.'), true);
    for (const marker of markers) {
      assert.equal(renderedText.includes(marker), false, marker);
    }
    assert.equal(adminConsoleTemplate.includes('operationsState.liveness.reason'), false);
    assert.equal(adminConsoleTemplate.includes('operationsState.readiness.reason'), false);
    assert.equal(adminConsoleTemplate.includes('operationsState.diagnostics.reason'), false);
    assert.equal(adminConsoleTemplate.includes('reported item count {{ component.count }}'), true);
  });

  it('maps operations backend errors to generic non-disclosing state', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([], {
        title: 'Forbidden',
        message: 'role SERVER_ADMIN denied for /secret/path',
        category: 'authorizationDenied',
        statusCode: 403,
        requestId: 'req-denied',
        correlationId: 'corr-denied'
      })
    ) as unknown as TestAdminConsole;

    component.refreshOperationsList();

    assert.equal(component.operationsState.kind, 'unavailable');
    if (component.operationsState.kind === 'unavailable') {
      assert.equal(component.operationsState.message, 'The operation is not available for the current session or selected index.');
      assert.equal(component.operationsState.reference, 'Request req-denied; correlation corr-denied');
      assert.equal(component.operationsState.message.includes('SERVER_ADMIN'), false);
      assert.equal(component.operationsState.message.includes('/secret/path'), false);
    }
  });

  it('reaches the pipeline administration page and refreshes route-backed inventories', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[5].items[0]);

    assert.equal(component.pipelineAdministrationSelected(), true);
    assert.equal(component.pipelineState.kind, 'ready');
    if (component.pipelineState.kind === 'ready') {
      assert.equal(component.pipelineState.components[0]?.componentId, 'plain-text');
      assert.equal(component.pipelineState.templates[0]?.templateId, 'plain-text-default');
    }
    assert.deepEqual(calls.map((call) => call.method), [
      'pipelineComponents',
      'pipelineTemplates',
      'list'
    ]);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('keeps direct pipeline access limited when the pipeline hint is absent', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState(capabilitySet({
        adminConsole: true
      }))),
      adminApi([])
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[5].items[0]);

    assert.equal(component.selectedNavigationItemAvailable(authenticatedAdminState(capabilitySet({
      adminConsole: true
    }))), false);
    assert.equal(adminConsoleTemplate.includes('admin.limitedTitle'), true);
  });

  it('runs confirmed pipeline lifecycle binding simulation and policy actions', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.refreshPipelineList();
    assert.equal(component.pipelineState.kind, 'ready');
    if (component.pipelineState.kind !== 'ready') {
      return;
    }
    const template = component.pipelineState.templates[0] as PipelineTemplateSummary;
    component.loadPipelineTemplate(template.templateId);
    component.activatePipelineTemplate(template);
    assert.equal(component.operationNotice?.kind, 'error');
    component.setPipelineTemplateConfirmation(template.templateId, template.templateId);
    component.activatePipelineTemplate(template);
    component.setPipelineTemplateConfirmation(template.templateId, template.templateId);
    component.deprecatePipelineTemplate(template);
    component.setPipelineTemplateConfirmation(template.templateId, template.templateId);
    component.disablePipelineTemplate(template);
    component.pipelineBindIndexId = 'public';
    component.pipelineBindTemplateId = template.templateId;
    component.pipelineBindVersion = template.version;
    component.pipelineBindFingerprint = template.descriptorFingerprint;
    component.bindPipelineTemplate();
    assert.equal(component.operationNotice?.kind, 'error');
    assert.equal(calls.some((call) => call.method === 'pipelineBind'), false);
    component.reviewPipelineTemplateBinding();
    assert.equal(component.pipelineBindingReview?.indexId, 'public');
    component.cancelPipelineTemplateBindingReview();
    assert.equal(component.pipelineBindingReview, undefined);
    component.reviewPipelineTemplateBinding();
    assert.equal(component.pipelineBindingReview?.templateId, template.templateId);
    assert.equal(component.pipelineBindingReview?.version, template.version);
    assert.equal(component.pipelineBindingReview?.descriptorFingerprint, template.descriptorFingerprint);
    assert.equal(component.operationNotice?.message.includes('Review'), true);
    component.bindPipelineTemplate();
    assert.equal(component.pipelineBindingReview, undefined);
    component.pipelineSimulationTemplateId = template.templateId;
    component.pipelineSimulationInput = 'sample text';
    component.simulatePipelineTemplate();
    component.pipelinePolicyComponentId = 'plain-text';
    component.pipelinePolicyValue = 'PROHIBITED';
    component.updatePipelineComponentSimulationPolicy();
    assert.equal(component.operationNotice?.kind, 'error');
    component.pipelinePolicyConfirmation = 'plain-text';
    component.updatePipelineComponentSimulationPolicy();

    assert.deepEqual(calls.map((call) => call.method), [
      'pipelineComponents',
      'pipelineTemplates',
      'pipelineDetail',
      'pipelineActivate',
      'pipelineDeprecate',
      'pipelineDisable',
      'pipelineBind',
      'pipelineSimulate',
      'pipelinePolicy'
    ]);
    assert.equal(component.pipelineSimulationInput, '');
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('clears the previous preview when a new pipeline simulation is denied', () => {
    let response: ApiResult<PipelineSimulationResponse> = successResult(200, pipelineSimulation());
    const api = Object.assign(adminApi([]), { simulatePipelineTemplate: () => of(response) });
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      api
    ) as unknown as TestAdminConsole;
    component.refreshPipelineList();
    component.pipelineSimulationTemplateId = 'plain-text-default';
    component.pipelineSimulationInput = 'first sample';
    component.simulatePipelineTemplate();
    assert.ok(simulatedPipelineDomText(component.pipelineState).includes('Simulation result'));

    response = errorResult(422, {
      title: 'Request failed',
      message: 'Pipeline simulation was rejected.',
      statusCode: 422,
      errorCode: 'SIMULATION_PROHIBITED',
      requestId: 'req-preview'
    });
    component.pipelineSimulationInput = 'second sample';
    component.simulatePipelineTemplate();

    assert.equal(component.pipelineSimulationInput, '');
    assert.equal(simulatedPipelineDomText(component.pipelineState).includes('Simulation result'), false);
    assert.equal(component.operationNotice?.reference, 'Request req-preview');
  });

  it('does not render unsafe pipeline fixture strings from simulation or descriptors', () => {
    const markers = [
      'Authorization: Bearer secret-token',
      'rawQuery=hidden',
      '/var/lib/egothor/private/template',
      'java.lang.IllegalStateException: stack trace',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      'org.egothor.internal.SecretComponent',
      '<script>alert(1)</script>',
      'https://plugins.example.invalid/component.jar',
      'file:///private/path'
    ];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([], undefined, {
        simulation: sensitivePipelineSimulation(markers)
      })
    ) as unknown as TestAdminConsole;

    component.refreshPipelineList();
    component.pipelineSimulationTemplateId = 'plain-text-default';
    component.pipelineSimulationInput = 'sample text';
    component.simulatePipelineTemplate();

    assert.equal(component.pipelineState.kind, 'ready');
    const renderedText = simulatedPipelineDomText(component.pipelineState);
    assert.equal(renderedText.includes('Simulation result'), true);
    assert.equal(renderedText.includes('Tokens: 10.'), true);
    for (const marker of markers) {
      assert.equal(renderedText.includes(marker), false, marker);
      assert.equal(adminConsoleTemplate.includes(marker), false, marker);
    }
    assert.equal(adminConsoleTemplate.includes('token.token'), false);
    assert.equal(adminConsoleTemplate.includes('className'), false);
    assert.equal(adminConsoleTemplate.includes('pluginUrl'), false);
  });

  it('does not render malicious pipeline markers from allowed component or template fields', () => {
    const markers = [
      'Authorization: Bearer secret-token',
      'rawQuery=hidden',
      '/var/lib/egothor/private/template',
      'java.lang.IllegalStateException: stack trace',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      'org.egothor.internal.SecretComponent',
      '<script>alert(1)</script>',
      'https://plugins.example.invalid/component.jar',
      'file:///private/path'
    ];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([], undefined, {
        components: [sensitivePipelineComponent(markers)],
        templates: [sensitivePipelineTemplate(markers)],
        templateDetail: sensitivePipelineTemplate(markers, true)
      })
    ) as unknown as TestAdminConsole;

    component.refreshPipelineList();
    component.loadPipelineTemplate(markers[0] as string);

    const renderedText = pipelineAdministrationDomText(component);
    assert.equal(renderedText.includes('[redacted]'), true);
    for (const marker of markers) {
      assert.equal(renderedText.includes(marker), false, marker);
    }
  });

  it('maps pipeline backend errors to generic non-disclosing state', () => {
    const rawBackendDetail =
      'template hidden-pipeline denied for role PIPELINE_ADMIN with Authorization: Bearer secret '
      + '/var/lib/egothor/private java.lang.IllegalStateException stack trace providerSecret=hidden';
    const testCases: readonly LifecycleErrorCase[] = [
      {
        label: '401',
        error: {
          title: 'Authentication required',
          message: rawBackendDetail,
          category: 'authenticationRequired',
          statusCode: 401,
          requestId: 'req-pipeline-auth',
          correlationId: 'corr-pipeline-auth'
        },
        expectedMessage: 'Sign in with an authorized administrator session before using this operation.'
      },
      {
        label: '403',
        error: {
          title: 'Forbidden',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 403,
          requestId: 'req-pipeline-denied',
          correlationId: 'corr-pipeline-denied'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '404',
        error: {
          title: 'Not found',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 404,
          requestId: 'req-pipeline-missing',
          correlationId: 'corr-pipeline-missing'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '429',
        error: {
          title: 'Rate limited',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 429,
          requestId: 'req-pipeline-throttle',
          correlationId: 'corr-pipeline-throttle'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '500',
        error: {
          title: 'Server error',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 500,
          requestId: 'req-pipeline-server',
          correlationId: 'corr-pipeline-server'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: 'network',
        error: {
          title: 'Backend unavailable',
          message: rawBackendDetail,
          category: 'backendUnavailable',
          statusCode: 0,
          requestId: 'req-pipeline-network',
          correlationId: 'corr-pipeline-network'
        },
        expectedMessage: 'The backend endpoint could not be reached through the current origin.'
      }
    ];

    for (const testCase of testCases) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls, testCase.error)
      ) as unknown as TestAdminConsole;

      component.refreshPipelineList();

      assert.equal(component.pipelineState.kind, 'unavailable', testCase.label);
      if (component.pipelineState.kind === 'unavailable') {
        assert.equal(component.pipelineState.message, testCase.expectedMessage, testCase.label);
        assert.equal(
          component.pipelineState.reference,
          `Request ${testCase.error.requestId}; correlation ${testCase.error.correlationId}`,
          testCase.label
        );
        assert.equal(component.pipelineState.message.includes('hidden-pipeline'), false, testCase.label);
        assert.equal(component.pipelineState.message.includes('PIPELINE_ADMIN'), false, testCase.label);
        assert.equal(component.pipelineState.message.includes('Authorization'), false, testCase.label);
        assert.equal(component.pipelineState.message.includes('/var/lib'), false, testCase.label);
        assert.equal(component.pipelineState.message.includes('stack trace'), false, testCase.label);
        assert.equal(component.pipelineState.message.includes('providerSecret'), false, testCase.label);
      }
      assert.deepEqual(calls, [
        { method: 'pipelineComponents' },
        { method: 'pipelineTemplates' }
      ], testCase.label);
      assert.equal(hasBrowserStorageCredentials(), false, testCase.label);
    }
  });

  it('reaches the key administration page and refreshes provider and key inventories', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[5].items[2]);

    assert.equal(component.keyAdministrationSelected(), true);
    assert.equal(component.keyState.kind, 'ready');
    if (component.keyState.kind === 'ready') {
      assert.equal(component.keyState.providers[0]?.providerKind, 'ZEROECHO');
      assert.equal(component.keyState.adminKeys[0]?.keyReferenceId, 'key-public-search');
      assert.equal(component.keyState.ownKeys[0]?.keyReferenceId, 'key-own');
      component.selectKeyProvider('ZEROECHO');
      assert.equal(component.selectedKeyProvider()?.referenceScheme, 'zeroecho');
      assert.equal(component.keyProviderSelected('ZEROECHO'), true);
      component.selectKey('key-public-search');
      assert.equal(component.selectedKey()?.providerKind, 'ZEROECHO');
      assert.equal(component.keySelected('key-public-search'), true);
    }
    assert.deepEqual(calls.map((call) => call.method), [
      'keyProviders',
      'adminKeys',
      'ownKeys',
      'subjects'
    ]);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('keeps direct key administration access limited when the key hint is absent', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState(capabilitySet({
        adminConsole: true
      }))),
      adminApi([])
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[5].items[2]);

    assert.equal(component.selectedNavigationItemAvailable(authenticatedAdminState(capabilitySet({
      adminConsole: true
    }))), false);
    assert.equal(adminConsoleTemplate.includes('admin.limitedTitle'), true);
  });

  it('runs reviewed key generation import assignment and own-key retirement actions', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.refreshKeyList();
    component.keyGenerateOwnerSubjectId = 'subject-1';
    component.keyGenerateReferenceId = 'key-generated';
    component.keyGenerateProviderKind = 'ZEROECHO';
    component.keyGenerateAlgorithmId = 'AES-256';
    component.confirmKeyOperation();
    assert.equal(component.operationNotice?.kind, 'error');
    assert.equal(calls.some((call) => call.method === 'keyGenerate'), false);
    component.reviewKeyGeneration();
    assert.equal(component.keyOperationReview?.operation, 'generate');
    component.cancelKeyOperationReview();
    assert.equal(component.keyOperationReview, undefined);
    component.reviewKeyGeneration();
    component.confirmKeyOperation();

    component.keyImportFilename = 'import-key.bin';
    component.keyImportOwnerSubjectId = 'subject-1';
    component.keyImportReferenceId = 'key-imported';
    component.keyImportProviderKind = 'ZEROECHO';
    component.keyImportAlgorithmId = 'AES-256';
    component.reviewKeyImport();
    component.confirmKeyOperation();

    component.keyAssignReferenceId = 'key-unowned';
    component.keyAssignOwnerSubjectId = 'subject-1';
    component.reviewKeyAssignment();
    component.confirmKeyOperation();

    component.keyOwnReferenceId = 'key-own';
    component.reviewOwnKeyRetirement('disableOwn');
    component.confirmKeyOperation();
    component.keyOwnReferenceId = 'key-own';
    component.reviewOwnKeyRetirement('deleteOwn');
    component.confirmKeyOperation();

    assert.deepEqual(calls.map((call) => call.method), [
      'keyProviders',
      'adminKeys',
      'ownKeys',
      'keyGenerate',
      'keyProviders',
      'adminKeys',
      'ownKeys',
      'keyImport',
      'keyProviders',
      'adminKeys',
      'ownKeys',
      'keyAssign',
      'keyProviders',
      'adminKeys',
      'ownKeys',
      'keyDisableOwn',
      'keyProviders',
      'adminKeys',
      'ownKeys',
      'keyDeleteOwn',
      'keyProviders',
      'adminKeys',
      'ownKeys'
    ]);
    assert.deepEqual(calls.find((call) => call.method === 'keyGenerate')?.payload, {
      ownerSubjectId: 'subject-1',
      keyReferenceId: 'key-generated',
      providerKind: 'ZEROECHO',
      algorithmId: 'AES-256'
    });
    assert.deepEqual(calls.find((call) => call.method === 'keyImport')?.payload, {
      filename: 'import-key.bin',
      ownerSubjectId: 'subject-1',
      keyReferenceId: 'key-imported',
      providerKind: 'ZEROECHO',
      algorithmId: 'AES-256'
    });
    assert.equal(component.keyGenerateReferenceId, '');
    assert.equal(component.keyImportFilename, '');
    assert.equal(component.keyAssignOwnerSubjectId, '');
    assert.equal(component.keyOwnReferenceId, '');
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('rejects unsafe monitored import filenames before mutation', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.keyImportFilename = '../secret.key';
    component.keyImportOwnerSubjectId = 'subject-1';
    component.keyImportReferenceId = 'key-imported';
    component.keyImportProviderKind = 'ZEROECHO';
    component.keyImportAlgorithmId = 'AES-256';
    component.reviewKeyImport();

    assert.equal(component.operationNotice?.kind, 'error');
    assert.equal(calls.some((call) => call.method === 'keyImport'), false);
  });

  it('rejects URL-like and shell-like monitored import filenames before mutation', () => {
    const unsafeFilenames = [
      'https://example.invalid/key.bin',
      'file:/tmp/key.bin',
      'mailto:key.bin',
      'import-key.bin?rawKeyMaterial=secret',
      'import-key.bin#fragment',
      'import-key.bin;rm',
      'import-key.bin&other',
      'import-key.bin|other',
      'import-key.bin`cat`',
      'import-key.bin$secret',
      'import-key.bin<script>',
      'import-key.bin(value)',
      'import-key.bin{value}',
      'import-key.bin[value]',
      'import-key.bin"quote',
      'import-key.bin*',
      'import-key.bin?',
      'import-key.bin\nnext',
      'import-key.bin\rnext',
      'import-key.bin\tnext',
      '.',
      ' import-key.bin',
      'import-key.bin '
    ];

    for (const unsafeFilename of unsafeFilenames) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls)
      ) as unknown as TestAdminConsole;

      component.keyImportFilename = unsafeFilename;
      component.keyImportOwnerSubjectId = 'subject-1';
      component.keyImportReferenceId = 'key-imported';
      component.keyImportProviderKind = 'ZEROECHO';
      component.keyImportAlgorithmId = 'AES-256';
      component.reviewKeyImport();

      assert.equal(component.operationNotice?.kind, 'error', unsafeFilename);
      if (unsafeFilename.length > 3) {
        assert.equal(component.operationNotice?.message.includes(unsafeFilename), false, unsafeFilename);
      }
      assert.equal(component.operationNotice?.message.includes('https://'), false, unsafeFilename);
      assert.equal(component.operationNotice?.message.includes('rawKeyMaterial'), false, unsafeFilename);
      assert.equal(component.operationNotice?.message.includes('rm'), false, unsafeFilename);
      assert.equal(calls.some((call) => call.method === 'keyImport'), false, unsafeFilename);
    }
  });

  it('disables key mutation controls and blocks mutation calls while key mutation is in flight', () => {
    for (const disabledBinding of [
      '(click)="reviewKeyGeneration()" [disabled]="operationLoading === \'keyMutation\'"',
      '(click)="reviewKeyImport()" [disabled]="operationLoading === \'keyMutation\'"',
      '(click)="reviewKeyAssignment()" [disabled]="operationLoading === \'keyMutation\'"',
      '(click)="reviewOwnKeyRetirement(\'disableOwn\')" [disabled]="operationLoading === \'keyMutation\'"',
      '(click)="reviewOwnKeyRetirement(\'deleteOwn\')" [disabled]="operationLoading === \'keyMutation\'"',
      '(click)="cancelKeyOperationReview()" [disabled]="operationLoading === \'keyMutation\'"',
      '(click)="confirmKeyOperation()" [disabled]="operationLoading === \'keyMutation\'"'
    ]) {
      assert.equal(adminConsoleTemplate.includes(disabledBinding), true, disabledBinding);
    }

    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.keyGenerateOwnerSubjectId = 'subject-1';
    component.keyGenerateReferenceId = 'key-generated';
    component.keyGenerateProviderKind = 'ZEROECHO';
    component.keyGenerateAlgorithmId = 'AES-256';
    component.reviewKeyGeneration();
    assert.equal(component.keyOperationReview?.operation, 'generate');
    component.operationLoading = 'keyMutation';
    component.confirmKeyOperation();
    assert.equal(calls.some((call) => call.method === 'keyGenerate'), false);

    component.keyImportFilename = 'import-key.bin';
    component.keyImportOwnerSubjectId = 'subject-1';
    component.keyImportReferenceId = 'key-imported';
    component.keyImportProviderKind = 'ZEROECHO';
    component.keyImportAlgorithmId = 'AES-256';
    component.reviewKeyImport();
    component.keyAssignReferenceId = 'key-unowned';
    component.keyAssignOwnerSubjectId = 'subject-1';
    component.reviewKeyAssignment();
    component.keyOwnReferenceId = 'key-own';
    component.reviewOwnKeyRetirement('disableOwn');
    component.reviewOwnKeyRetirement('deleteOwn');

    assert.equal(component.keyOperationReview?.operation, 'generate');
    assert.equal(calls.some((call) => call.method.startsWith('key')), false);
  });

  it('does not render malicious key provider or inventory markers', () => {
    const markers = [
      'RAW_KEY_MATERIAL=secret',
      'Authorization: Bearer token-value',
      'apiKey=secret',
      'rawQuery=hidden',
      '/var/lib/egothor/keyring',
      'java.lang.IllegalStateException: stack trace',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      'kms-internal-id-123',
      'fingerprint=raw',
      'hidden-provider-alpha',
      'hidden-key-alpha',
      'hidden-index-alpha',
      'hidden-subject-alpha'
    ];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([], undefined, {
        keyProviders: keyProviderInventoryBody({
          ...keyProvider(),
          providerKind: markers[0] as string,
          referenceScheme: markers[1] as string
        }),
        adminKeys: {
          status: 'SUCCESS',
          keyCount: 1,
          keys: [sensitiveKeySummary(markers)]
        },
        ownKeys: {
          status: 'SUCCESS',
          keyCount: 1,
          keys: [sensitiveKeySummary(markers)]
        }
      })
    ) as unknown as TestAdminConsole;

    component.refreshKeyList();
    component.selectKeyProvider(markers[0] as string);
    component.selectKey(markers[2] as string);

    const renderedText = keyAdministrationDomText(component);
    assert.equal(renderedText.includes('[redacted]'), true);
    assert.equal(adminConsoleTemplate.includes('Raw key material, source payloads, fingerprints, provider custody paths, and provider metadata are not shown.'), true);
    for (const marker of markers) {
      assert.equal(renderedText.includes(marker), false, marker);
      assert.equal(adminConsoleTemplate.includes(marker), false, marker);
    }
  });

  it('maps key backend errors to generic non-disclosing state', () => {
    const rawBackendDetail =
      'hidden-key denied with Authorization: Bearer secret rawKeyMaterial=hidden '
      + '/var/lib/egothor/keyring java.lang.IllegalStateException stack trace providerSecret=hidden';
    const testCases: readonly LifecycleErrorCase[] = [
      {
        label: '401',
        error: {
          title: 'Authentication required',
          message: rawBackendDetail,
          category: 'authenticationRequired',
          statusCode: 401,
          requestId: 'req-key-auth',
          correlationId: 'corr-key-auth'
        },
        expectedMessage: 'Sign in with an authorized administrator session before using this operation.'
      },
      {
        label: '403',
        error: {
          title: 'Forbidden',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 403,
          requestId: 'req-key-denied',
          correlationId: 'corr-key-denied'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '404',
        error: {
          title: 'Not found',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 404,
          requestId: 'req-key-missing',
          correlationId: 'corr-key-missing'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '409',
        error: {
          title: 'Conflict',
          message: rawBackendDetail,
          category: 'validation',
          statusCode: 409,
          requestId: 'req-key-conflict',
          correlationId: 'corr-key-conflict'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '422',
        error: {
          title: 'Validation',
          message: rawBackendDetail,
          category: 'validation',
          statusCode: 422,
          requestId: 'req-key-validation',
          correlationId: 'corr-key-validation'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '429',
        error: {
          title: 'Rate limited',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 429,
          requestId: 'req-key-throttle',
          correlationId: 'corr-key-throttle'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '500',
        error: {
          title: 'Server error',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 500,
          requestId: 'req-key-server',
          correlationId: 'corr-key-server'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: 'network',
        error: {
          title: 'Backend unavailable',
          message: rawBackendDetail,
          category: 'backendUnavailable',
          statusCode: 0,
          requestId: 'req-key-network',
          correlationId: 'corr-key-network'
        },
        expectedMessage: 'The backend endpoint could not be reached through the current origin.'
      }
    ];

    for (const testCase of testCases) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls, testCase.error)
      ) as unknown as TestAdminConsole;

      component.refreshKeyList();

      assert.equal(component.keyState.kind, 'unavailable', testCase.label);
      if (component.keyState.kind === 'unavailable') {
        assert.equal(component.keyState.message, testCase.expectedMessage, testCase.label);
        assert.equal(
          component.keyState.reference,
          `Request ${testCase.error.requestId}; correlation ${testCase.error.correlationId}`,
          testCase.label
        );
        assert.equal(component.keyState.message.includes('hidden-key'), false, testCase.label);
        assert.equal(component.keyState.message.includes('Authorization'), false, testCase.label);
        assert.equal(component.keyState.message.includes('rawKeyMaterial'), false, testCase.label);
        assert.equal(component.keyState.message.includes('/var/lib'), false, testCase.label);
        assert.equal(component.keyState.message.includes('stack trace'), false, testCase.label);
        assert.equal(component.keyState.message.includes('providerSecret'), false, testCase.label);
      }
      assert.deepEqual(calls, [
        { method: 'keyProviders' },
        { method: 'adminKeys' },
        { method: 'ownKeys' }
      ], testCase.label);
      assert.equal(hasBrowserStorageCredentials(), false, testCase.label);
    }
  });

  it('reaches the API-key lifecycle page and refreshes credential inventory', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;
    const item = apiKeyNavigationItem();

    component.selectItem(item);

    assert.equal(component.apiKeyLifecycleSelected(), true);
    assert.equal(component.apiKeyState.kind, 'ready');
    assert.equal(component.apiKeyState.apiKeys?.[0]?.credentialId, 'api-key-11111111-1111-1111-1111-111111111111');
    component.selectApiKey('api-key-11111111-1111-1111-1111-111111111111');
    assert.equal(component.selectedApiKey()?.subjectId, 'subject-1');
    assert.equal(component.apiKeySelected('api-key-11111111-1111-1111-1111-111111111111'), true);
    assert.deepEqual(calls.map((call) => call.method), ['apiKeys', 'subjects']);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('keeps direct API-key lifecycle access limited when the security hint is absent', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState(capabilitySet({
        adminConsole: true
      }))),
      adminApi([])
    ) as unknown as TestAdminConsole;
    const item = apiKeyNavigationItem();

    component.selectItem(item);

    assert.equal(component.selectedNavigationItemAvailable(authenticatedAdminState(capabilitySet({
      adminConsole: true
    }))), false);
    assert.equal(adminConsoleTemplate.includes('admin.limitedTitle'), true);
  });

  it('runs reviewed API-key issue and disable actions with one-time custody only in memory', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.refreshApiKeyList();
    component.confirmApiKeyOperation();
    assert.equal(calls.some((call) => call.method === 'apiKeyIssue'), false);

    component.apiKeyIssueSubjectId = 'subject-1';
    component.apiKeyIssueVerificationSecretRef = 'api-key-primary';
    component.apiKeyIssueNotAfter = '2026-06-09T00:00:00Z';
    component.reviewApiKeyIssue();
    assert.equal(component.apiKeyOperationReview?.operation, 'issue');
    component.cancelApiKeyReview();
    assert.equal(component.apiKeyOperationReview, undefined);
    component.reviewApiKeyIssue();
    component.confirmApiKeyOperation();

    assert.equal(component.apiKeyState.kind, 'ready');
    assert.equal(component.apiKeyState.oneTimeSecret, apiKeyOneTimeSecret());
    assert.equal(component.apiKeyIssueSubjectId, '');
    assert.equal(component.apiKeyIssueVerificationSecretRef, '');
    assert.equal(apiKeyLifecycleDomText(component).includes(apiKeyOneTimeSecret()), true);

    component.refreshApiKeyList();
    assert.equal(apiKeyLifecycleDomText(component).includes(apiKeyOneTimeSecret()), false);

    component.apiKeyDisableCredentialId = 'api-key-11111111-1111-1111-1111-111111111111';
    component.reviewApiKeyDisable();
    assert.equal(component.apiKeyOperationReview?.operation, 'disable');
    component.cancelApiKeyReview();
    component.reviewApiKeyDisable('api-key-11111111-1111-1111-1111-111111111111');
    component.confirmApiKeyOperation();

    assert.deepEqual(calls.map((call) => call.method), [
      'apiKeys',
      'apiKeyIssue',
      'apiKeys',
      'apiKeyDisable',
      'apiKeys'
    ]);
    assert.deepEqual(calls.find((call) => call.method === 'apiKeyIssue')?.payload, {
      subjectId: 'subject-1',
      verificationSecretRef: 'api-key-primary',
      notAfter: '2026-06-09T00:00:00Z'
    });
    assert.deepEqual(calls.find((call) => call.method === 'apiKeyDisable')?.payload, {
      credentialId: 'api-key-11111111-1111-1111-1111-111111111111'
    });
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('clears one-time API-key custody material when the session is lost', () => {
    const calls: AdminApiCall[] = [];
    const state$ = new BehaviorSubject<FrontendSessionState>(authenticatedAdminState());
    const component = new AdminConsoleComponent(
      mutableSessionService(state$),
      adminApi(calls)
    ) as unknown as TestAdminConsole & { ngOnDestroy: () => void };

    component.refreshApiKeyList();
    component.apiKeyIssueSubjectId = 'subject-1';
    component.apiKeyIssueVerificationSecretRef = 'api-key-primary';
    component.reviewApiKeyIssue();
    component.confirmApiKeyOperation();

    assert.equal(component.apiKeyState.kind, 'ready');
    assert.equal(component.apiKeyState.oneTimeSecret, apiKeyOneTimeSecret());
    assert.equal(apiKeyLifecycleDomText(component).includes(apiKeyOneTimeSecret()), true);

    state$.next(anonymousSessionState);

    assert.equal(component.apiKeyState.kind, 'ready');
    assert.equal(component.apiKeyState.oneTimeSecret, undefined);
    assert.equal(component.apiKeyState.issuedApiKey, undefined);
    assert.equal(apiKeyLifecycleDomText(component).includes(apiKeyOneTimeSecret()), false);
    assert.deepEqual(calls.map((call) => call.method), ['apiKeys', 'apiKeyIssue']);
    assert.equal(hasBrowserStorageCredentials(), false);

    component.ngOnDestroy();
  });

  it('rejects unsafe API-key lifecycle inputs before mutation', () => {
    const unsafeInputs = [
      'Authorization: Bearer token-value',
      'rawApiKey=secret',
      'verifierValue=secret',
      'rawQuery=hidden',
      '/var/lib/egothor/keyring',
      'java.lang.IllegalStateException',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      'hidden-subject-alpha',
      'subject one'
    ];

    for (const unsafeInput of unsafeInputs) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls)
      ) as unknown as TestAdminConsole;

      component.apiKeyIssueSubjectId = unsafeInput;
      component.apiKeyIssueVerificationSecretRef = 'api-key-primary';
      component.reviewApiKeyIssue();
      component.confirmApiKeyOperation();
      component.reviewApiKeyDisable(unsafeInput);
      component.confirmApiKeyOperation();

      assert.equal(component.operationNotice?.kind, 'error', unsafeInput);
      assert.equal(component.operationNotice?.message.includes(unsafeInput), false, unsafeInput);
      assert.equal(calls.some((call) => call.method === 'apiKeyIssue'), false, unsafeInput);
      assert.equal(calls.some((call) => call.method === 'apiKeyDisable'), false, unsafeInput);
    }
  });

  it('disables API-key mutation controls and blocks mutation calls while a mutation is in flight', () => {
    for (const disabledBinding of [
      '(click)="reviewApiKeyDisable(apiKey.credentialId)"',
      '[disabled]="apiKey.status === \'DISABLED\' || operationLoading === \'apiKeyMutation\'"',
      '(click)="reviewApiKeyIssue()"',
      '[disabled]="operationLoading === \'apiKeyMutation\'"',
      '(click)="reviewApiKeyDisable()"',
      '(click)="confirmApiKeyOperation()"'
    ]) {
      assert.equal(adminConsoleTemplate.includes(disabledBinding), true, disabledBinding);
    }

    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.apiKeyIssueSubjectId = 'subject-1';
    component.apiKeyIssueVerificationSecretRef = 'api-key-primary';
    component.reviewApiKeyIssue();
    component.operationLoading = 'apiKeyMutation';
    component.confirmApiKeyOperation();
    component.reviewApiKeyDisable('api-key-11111111-1111-1111-1111-111111111111');

    assert.equal(component.apiKeyOperationReview?.operation, 'issue');
    assert.equal(calls.some((call) => call.method.startsWith('apiKey')), false);
  });

  it('does not render malicious API-key lifecycle markers from inventory or detail fields', () => {
    const markers = [
      'Authorization: Bearer token-value',
      'rawApiKey=secret',
      'rawHeader=secret',
      'rawBody=secret',
      'rawQuery=hidden',
      '/var/lib/egothor/keyring',
      'java.lang.IllegalStateException: stack trace',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      'verifierValue=secret',
      'hidden-subject-alpha'
    ];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([], undefined, {
        apiKeys: apiKeyInventoryBody({
          ...apiKeySummary(markers[0] as string),
          subjectId: markers[1] as string,
          notBefore: markers[2] as string,
          notAfter: markers[3] as string
        })
      })
    ) as unknown as TestAdminConsole;

    component.refreshApiKeyList();
    component.selectApiKey(markers[0] as string);

    const renderedText = apiKeyLifecycleDomText(component);
    assert.equal(renderedText.includes('[redacted]'), true);
    assert.equal(adminConsoleTemplate.includes('They are not browser login credentials'), true);
    for (const marker of markers) {
      assert.equal(renderedText.includes(marker), false, marker);
      assert.equal(adminConsoleTemplate.includes(marker), false, marker);
    }
  });

  it('maps API-key lifecycle backend errors to generic non-disclosing state', () => {
    const rawBackendDetail =
      'hidden API credential denied with Authorization: Bearer secret rawApiKey=hidden '
      + 'verifierValue=hidden /var/lib/egothor/keyring java.lang.IllegalStateException stack trace';
    const testCases: readonly LifecycleErrorCase[] = [
      {
        label: '401',
        error: {
          title: 'Authentication required',
          message: rawBackendDetail,
          category: 'authenticationRequired',
          statusCode: 401,
          requestId: 'req-api-key-auth',
          correlationId: 'corr-api-key-auth'
        },
        expectedMessage: 'Sign in with an authorized administrator session before using this operation.'
      },
      {
        label: '403',
        error: {
          title: 'Forbidden',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 403,
          requestId: 'req-api-key-denied',
          correlationId: 'corr-api-key-denied'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '404',
        error: {
          title: 'Not found',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 404,
          requestId: 'req-api-key-missing',
          correlationId: 'corr-api-key-missing'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '409',
        error: {
          title: 'Conflict',
          message: rawBackendDetail,
          category: 'validation',
          statusCode: 409,
          requestId: 'req-api-key-conflict',
          correlationId: 'corr-api-key-conflict'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '422',
        error: {
          title: 'Validation',
          message: rawBackendDetail,
          category: 'validation',
          statusCode: 422,
          requestId: 'req-api-key-validation',
          correlationId: 'corr-api-key-validation'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '429',
        error: {
          title: 'Rate limited',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 429,
          requestId: 'req-api-key-throttle',
          correlationId: 'corr-api-key-throttle'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '500',
        error: {
          title: 'Server error',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 500,
          requestId: 'req-api-key-server',
          correlationId: 'corr-api-key-server'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: 'network',
        error: {
          title: 'Backend unavailable',
          message: rawBackendDetail,
          category: 'backendUnavailable',
          statusCode: 0,
          requestId: 'req-api-key-network',
          correlationId: 'corr-api-key-network'
        },
        expectedMessage: 'The backend endpoint could not be reached through the current origin.'
      }
    ];

    for (const testCase of testCases) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls, testCase.error)
      ) as unknown as TestAdminConsole;

      component.refreshApiKeyList();

      assert.equal(component.apiKeyState.kind, 'unavailable', testCase.label);
      assert.equal(component.apiKeyState.message, testCase.expectedMessage, testCase.label);
      assert.equal(
        component.apiKeyState.reference,
        `Request ${testCase.error.requestId}; correlation ${testCase.error.correlationId}`,
        testCase.label
      );
      assert.equal(component.apiKeyState.message?.includes('hidden'), false, testCase.label);
      assert.equal(component.apiKeyState.message?.includes('Authorization'), false, testCase.label);
      assert.equal(component.apiKeyState.message?.includes('rawApiKey'), false, testCase.label);
      assert.equal(component.apiKeyState.message?.includes('/var/lib'), false, testCase.label);
      assert.deepEqual(calls, [{ method: 'apiKeys' }], testCase.label);
      assert.equal(hasBrowserStorageCredentials(), false, testCase.label);
    }
  });

  it('inventories and invalidates browser sessions without credential custody', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[2].items[4]);

    assert.equal(component.sessionAdministrationSelected(), true);
    assert.equal(component.sessionAdministrationState.kind, 'ready');
    if (component.sessionAdministrationState.kind === 'ready') {
      assert.equal(component.sessionAdministrationState.sessions[0]?.sessionId, 'bss-00112233445566778899aabbccddeeff');
    }
    component.selectBrowserSession('bss-00112233445566778899aabbccddeeff');
    assert.equal(component.selectedBrowserSession()?.subjectId, 'subject-1');
    assert.equal(component.browserSessionSelected('bss-00112233445566778899aabbccddeeff'), true);
    component.reviewBrowserSessionInvalidation('bss-00112233445566778899aabbccddeeff');
    assert.equal(component.sessionOperationReview?.operation, 'invalidateSession');
    component.cancelSessionOperationReview();
    assert.equal(component.sessionOperationReview, undefined);
    component.reviewSubjectSessionInvalidation();
    assert.equal(component.operationNotice?.kind, 'error');
    component.sessionInvalidationSubjectId = 'subject-1';
    component.reviewSubjectSessionInvalidation();
    component.confirmSessionOperation();

    assert.deepEqual(calls.map((call) => call.method), [
      'browserSessions',
      'subjects',
      'subjectBrowserSessionsInvalidate',
      'browserSessions'
    ]);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('keeps session inventory refresh and confirmation from overlapping', () => {
    let inventory = new Subject<ApiResult<BrowserSessionInventoryResponse>>();
    const mutation = new Subject<ApiResult<BrowserSessionMutationResponse>>();
    let refreshes = 0;
    let invalidations = 0;
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      {
        listBrowserSessions: () => {
          refreshes += 1;
          return inventory;
        },
        listSecuritySubjects: () => of(successResult(200, { status: 'SUCCESS', subjects: [] })),
        invalidateSubjectBrowserSessions: () => {
          invalidations += 1;
          return mutation;
        }
      } as never
    ) as unknown as TestAdminConsole;
    component.selectItem(adminConsoleNavigationGroups[2].items[4]);
    component.sessionInvalidationSubjectId = 'subject-1';

    component.reviewSubjectSessionInvalidation();
    component.confirmSessionOperation();
    assert.equal(component.sessionOperationReview, undefined);
    assert.equal(invalidations, 0);
    assert.equal(refreshes, 1);
    inventory.next(successResult(200, browserSessionInventoryBody()));
    inventory.complete();
    inventory = new Subject<ApiResult<BrowserSessionInventoryResponse>>();

    component.reviewSubjectSessionInvalidation();
    component.confirmSessionOperation();
    component.refreshSessionAdministrationList();
    component.cancelSessionOperationReview();
    component.confirmSessionOperation();
    assert.equal(component.sessionOperationReview?.operation, 'invalidateSubject');
    assert.equal(invalidations, 1);
    assert.equal(refreshes, 1);
    mutation.next(successResult(200, browserSessionMutationBody()));
    mutation.complete();

    assert.equal(component.sessionOperationReview, undefined);
    assert.equal(refreshes, 2);
    inventory.next(successResult(200, browserSessionInventoryBody()));
    inventory.complete();
    component.reviewSubjectSessionInvalidation();
    assert.equal(component.sessionOperationReview?.operation, 'invalidateSubject');
  });

  it('runs recovery administration and clears one-time recovery custody on session loss', () => {
    const calls: AdminApiCall[] = [];
    const state$ = new BehaviorSubject<FrontendSessionState>(authenticatedAdminState());
    const component = new AdminConsoleComponent(
      mutableSessionService(state$),
      adminApi(calls)
    ) as unknown as TestAdminConsole & { ngOnDestroy: () => void };

    component.selectItem(adminConsoleNavigationGroups[2].items[5]);
    assert.equal(component.recoveryAdministrationSelected(), true);
    component.recoveryStateSubjectId = 'subject-1';
    component.refreshRecoveryState();
    assert.equal(component.recoveryAdministrationState.kind, 'ready');

    component.recoverySubjectId = 'subject-1';
    component.recoveryContactValue = 'operator@example.test';
    component.reviewRecoveryContactUpdate();
    assert.equal(component.recoveryOperationReview?.operation, 'updateContact');
    component.confirmRecoveryOperation();
    component.recoveryIssueValidityMinutes = 15;
    component.reviewRecoveryIssue();
    component.cancelRecoveryOperationReview();
    component.reviewRecoveryIssue();
    component.confirmRecoveryOperation();

    assert.equal(component.recoveryAdministrationState.kind, 'ready');
    if (component.recoveryAdministrationState.kind === 'ready') {
      assert.equal(component.recoveryAdministrationState.oneTimeIssue?.recoverySecret, recoveryOneTimeSecret());
    }
    component.reviewRecoveryInvalidation();
    component.confirmRecoveryOperation();
    assert.equal(component.recoveryAdministrationState.kind, 'ready');
    if (component.recoveryAdministrationState.kind === 'ready') {
      assert.equal(component.recoveryAdministrationState.oneTimeIssue, undefined);
    }
    component.reviewRecoveryIssue();
    component.confirmRecoveryOperation();
    state$.next(anonymousSessionState);
    if (component.recoveryAdministrationState.kind === 'ready') {
      assert.equal(component.recoveryAdministrationState.oneTimeIssue, undefined);
    }

    assert.deepEqual(calls.map((call) => call.method), [
      'subjects',
      'recoveryState',
      'recoveryContact',
      'recoveryIssue',
      'recoveryInvalidate',
      'recoveryIssue'
    ]);
    assert.equal(hasBrowserStorageCredentials(), false);
    component.ngOnDestroy();
  });

  it('reaches the external identity page and refreshes route-backed summaries', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(navigationItemById('external-bindings'));

    assert.equal(component.externalIdentityAdministrationSelected(), true);
    assert.equal(component.externalIdentityState.kind, 'ready');
    if (component.externalIdentityState.kind === 'ready') {
      assert.equal(component.externalIdentityState.bindings[0]?.mappingId, 'mapping-1');
      assert.equal(component.externalIdentityState.policies[0]?.policyId, 'policy-1');
      assert.equal(component.externalIdentityState.enrollments[0]?.enrollmentId, 'enrollment-1');
      component.selectExternalBinding('mapping-1');
      component.selectExternalPolicy('policy-1');
      component.selectExternalEnrollment('enrollment-1');
      assert.equal(component.selectedExternalBinding()?.subjectId, 'subject-1');
      assert.equal(component.selectedExternalPolicy()?.mode, 'PENDING_APPROVAL');
      assert.equal(component.selectedExternalEnrollment()?.state, 'PENDING');
    }
    assert.deepEqual(calls.map((call) => call.method), [
      'externalBindings',
      'externalPolicies',
      'externalEnrollments',
      'subjects'
    ]);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('keeps direct external identity access limited when the security hint is absent', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState(capabilitySet({
        adminConsole: true
      }))),
      adminApi([])
    ) as unknown as TestAdminConsole;

    component.selectItem(navigationItemById('external-bindings'));

    assert.equal(component.selectedNavigationItemAvailable(authenticatedAdminState(capabilitySet({
      adminConsole: true
    }))), false);
    assert.equal(adminConsoleTemplate.includes('admin.limitedTitle'), true);
  });

  it('runs reviewed external identity binding policy enrollment and simulation actions', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.refreshExternalIdentityList();
    component.confirmExternalIdentityOperation();
    assert.equal(calls.some((call) => call.method === 'externalBindingCreate'), false);

    component.externalBindingSubjectId = 'subject-1';
    component.externalBindingProviderId = 'trusted-proxy';
    component.externalBindingCertificateFingerprint = fingerprint('a');
    component.reviewExternalBinding('createBinding');
    assert.equal(component.externalIdentityOperationReview?.operation, 'createBinding');
    component.cancelExternalIdentityReview();
    assert.equal(component.externalIdentityOperationReview, undefined);
    component.reviewExternalBinding('createBinding');
    component.confirmExternalIdentityOperation();

    component.externalBindingMappingId = 'mapping-1';
    component.externalBindingSubjectId = 'subject-1';
    component.externalBindingProviderId = 'trusted-proxy';
    component.externalBindingCertificateFingerprint = fingerprint('a');
    component.reviewExternalBinding('updateBinding');
    component.confirmExternalIdentityOperation();
    component.externalBindingMappingId = 'mapping-1';
    component.reviewExternalBinding('disableBinding');
    component.confirmExternalIdentityOperation();

    component.externalPolicyId = 'policy-1';
    component.externalPolicyProviderId = 'trusted-proxy';
    component.reviewExternalPolicy('createPolicy');
    component.confirmExternalIdentityOperation();
    component.externalPolicyId = 'policy-1';
    component.externalPolicyProviderId = 'trusted-proxy';
    component.reviewExternalPolicy('updatePolicy');
    component.confirmExternalIdentityOperation();
    component.externalPolicyId = 'policy-1';
    component.reviewExternalPolicy('disablePolicy');
    component.confirmExternalIdentityOperation();

    component.externalEnrollmentDecisionId = 'enrollment-1';
    component.externalEnrollmentDecisionSubjectId = 'subject-1';
    component.reviewExternalEnrollmentDecision('approveEnrollment');
    component.confirmExternalIdentityOperation();
    component.externalEnrollmentDecisionId = 'enrollment-1';
    component.reviewExternalEnrollmentDecision('rejectEnrollment');
    component.confirmExternalIdentityOperation();
    component.externalEnrollmentDecisionId = 'enrollment-1';
    component.reviewExternalEnrollmentDecision('expireEnrollment');
    component.confirmExternalIdentityOperation();
    component.externalSimulationProviderId = 'trusted-proxy';
    component.externalSimulationCertificateFingerprint = fingerprint('a');
    component.reviewExternalEnrollmentSimulation();
    component.confirmExternalIdentityOperation();

    assert.deepEqual(calls.map((call) => call.method), [
      'externalBindings',
      'externalPolicies',
      'externalEnrollments',
      'externalBindingCreate',
      'externalBindings',
      'externalPolicies',
      'externalEnrollments',
      'externalBindingUpdate',
      'externalBindings',
      'externalPolicies',
      'externalEnrollments',
      'externalBindingDisable',
      'externalBindings',
      'externalPolicies',
      'externalEnrollments',
      'externalPolicyCreate',
      'externalPolicyUpdate',
      'externalPolicyDisable',
      'externalEnrollmentApprove',
      'externalEnrollmentReject',
      'externalEnrollmentExpire',
      'externalEnrollmentSimulate'
    ]);
    assert.deepEqual(calls.find((call) => call.method === 'externalEnrollmentApprove')?.payload, {
      enrollmentId: 'enrollment-1',
      subjectId: 'subject-1'
    });
    assert.equal(component.externalIdentityState.kind, 'ready');
    if (component.externalIdentityState.kind === 'ready') {
      assert.equal(component.externalIdentityState.simulation?.decision, 'PENDING');
    }
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('disables external identity mutation controls and blocks mutation calls while a mutation is in flight', () => {
    for (const disabledBinding of [
      '(click)="reviewExternalBinding(\'createBinding\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalBinding(\'updateBinding\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalBinding(\'disableBinding\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalPolicy(\'createPolicy\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalPolicy(\'updatePolicy\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalPolicy(\'disablePolicy\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalEnrollmentDecision(\'approveEnrollment\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalEnrollmentDecision(\'rejectEnrollment\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalEnrollmentDecision(\'expireEnrollment\')" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="reviewExternalEnrollmentSimulation()" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="cancelExternalIdentityReview()" [disabled]="operationLoading === \'externalIdentityMutation\'"',
      '(click)="confirmExternalIdentityOperation()" [disabled]="operationLoading === \'externalIdentityMutation\'"'
    ]) {
      assert.equal(adminConsoleTemplate.includes(disabledBinding), true, disabledBinding);
    }

    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.externalBindingSubjectId = 'subject-1';
    component.externalBindingProviderId = 'trusted-proxy';
    component.externalBindingCertificateFingerprint = fingerprint('a');
    component.reviewExternalBinding('createBinding');
    assert.equal(component.externalIdentityOperationReview?.operation, 'createBinding');
    component.operationLoading = 'externalIdentityMutation';
    component.confirmExternalIdentityOperation();

    component.externalBindingMappingId = 'mapping-1';
    component.reviewExternalBinding('updateBinding');
    component.reviewExternalBinding('disableBinding');
    component.externalPolicyId = 'policy-1';
    component.externalPolicyProviderId = 'trusted-proxy';
    component.reviewExternalPolicy('createPolicy');
    component.reviewExternalPolicy('updatePolicy');
    component.reviewExternalPolicy('disablePolicy');
    component.externalEnrollmentDecisionId = 'enrollment-1';
    component.externalEnrollmentDecisionSubjectId = 'subject-1';
    component.reviewExternalEnrollmentDecision('approveEnrollment');
    component.reviewExternalEnrollmentDecision('rejectEnrollment');
    component.reviewExternalEnrollmentDecision('expireEnrollment');
    component.externalSimulationProviderId = 'trusted-proxy';
    component.externalSimulationCertificateFingerprint = fingerprint('a');
    component.reviewExternalEnrollmentSimulation();

    assert.equal(component.externalIdentityOperationReview?.operation, 'createBinding');
    assert.equal(calls.some((call) => call.method.startsWith('externalBinding')), false);
    assert.equal(calls.some((call) => call.method.startsWith('externalPolicy')), false);
    assert.equal(calls.some((call) => call.method.startsWith('externalEnrollment')), false);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('does not render malicious external identity markers from allowed fields', () => {
    const markers = [
      'Authorization: Bearer token-value',
      'rawEvidence={"sub":"alice"}',
      'rawClaims=email=alice@example.test',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      '/var/lib/egothor/truststore',
      'java.lang.IllegalStateException: stack trace',
      'hidden-subject-alpha'
    ];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([], undefined, {
        externalBindings: externalBindingInventoryBody({
          ...externalBinding(),
          mappingId: markers[0] as string,
          subjectId: markers[1] as string
        }),
        externalEnrollment: externalEnrollmentBody(
          externalEnrollmentSimulation(),
          externalPolicy(markers[2] as string),
          pendingExternalEnrollment(markers[3] as string)
        )
      })
    ) as unknown as TestAdminConsole;

    component.refreshExternalIdentityList();
    component.selectExternalBinding(markers[0] as string);
    component.selectExternalPolicy(markers[2] as string);
    component.selectExternalEnrollment(markers[3] as string);

    const renderedText = externalIdentityDomText(component);
    assert.equal(renderedText.includes('[redacted]'), true);
    assert.equal(adminConsoleTemplate.includes('OIDC/SAML protocol flows'), true);
    assert.equal(adminConsoleTemplate.includes('provider sign-in buttons'), true);
    for (const marker of markers) {
      assert.equal(renderedText.includes(marker), false, marker);
      assert.equal(adminConsoleTemplate.includes(marker), false, marker);
    }
  });

  it('maps external identity backend errors to generic non-disclosing state', () => {
    const rawBackendDetail =
      'hidden external identity denied with Authorization: Bearer secret rawEvidence={claims} '
      + 'providerSecret=hidden /var/lib/egothor/truststore java.lang.IllegalStateException stack trace';
    const testCases: readonly LifecycleErrorCase[] = [
      {
        label: '401',
        error: {
          title: 'Authentication required',
          message: rawBackendDetail,
          category: 'authenticationRequired',
          statusCode: 401,
          requestId: 'req-external-auth',
          correlationId: 'corr-external-auth'
        },
        expectedMessage: 'Sign in with an authorized administrator session before using this operation.'
      },
      {
        label: '403',
        error: {
          title: 'Forbidden',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 403,
          requestId: 'req-external-denied',
          correlationId: 'corr-external-denied'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '404',
        error: {
          title: 'Not found',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 404,
          requestId: 'req-external-missing',
          correlationId: 'corr-external-missing'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '409',
        error: {
          title: 'Conflict',
          message: rawBackendDetail,
          category: 'validation',
          statusCode: 409,
          requestId: 'req-external-conflict',
          correlationId: 'corr-external-conflict'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '422',
        error: {
          title: 'Validation',
          message: rawBackendDetail,
          category: 'validation',
          statusCode: 422,
          requestId: 'req-external-validation',
          correlationId: 'corr-external-validation'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '429',
        error: {
          title: 'Rate limited',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 429,
          requestId: 'req-external-throttle',
          correlationId: 'corr-external-throttle'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '500',
        error: {
          title: 'Server error',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 500,
          requestId: 'req-external-server',
          correlationId: 'corr-external-server'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: 'network',
        error: {
          title: 'Backend unavailable',
          message: rawBackendDetail,
          category: 'backendUnavailable',
          statusCode: 0,
          requestId: 'req-external-network',
          correlationId: 'corr-external-network'
        },
        expectedMessage: 'The backend endpoint could not be reached through the current origin.'
      }
    ];

    for (const testCase of testCases) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls, testCase.error)
      ) as unknown as TestAdminConsole;

      component.refreshExternalIdentityList();

      assert.equal(component.externalIdentityState.kind, 'unavailable', testCase.label);
      if (component.externalIdentityState.kind === 'unavailable') {
        assert.equal(component.externalIdentityState.message, testCase.expectedMessage, testCase.label);
        assert.equal(
          component.externalIdentityState.reference,
          `Request ${testCase.error.requestId}; correlation ${testCase.error.correlationId}`,
          testCase.label
        );
        assert.equal(component.externalIdentityState.message.includes('hidden'), false, testCase.label);
        assert.equal(component.externalIdentityState.message.includes('Authorization'), false, testCase.label);
        assert.equal(component.externalIdentityState.message.includes('rawEvidence'), false, testCase.label);
        assert.equal(component.externalIdentityState.message.includes('/var/lib'), false, testCase.label);
      }
      assert.deepEqual(calls.map((call) => call.method), [
        'externalBindings',
        'externalPolicies',
        'externalEnrollments'
      ], testCase.label);
      assert.equal(hasBrowserStorageCredentials(), false, testCase.label);
    }
  });

  it('reaches the audit administration page and refreshes bounded summaries', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[6].items[0]);

    assert.equal(component.auditAdministrationSelected(), true);
    assert.equal(component.auditState.kind, 'ready');
    if (component.auditState.kind === 'ready') {
      assert.equal(component.auditState.chainValid, true);
      assert.equal(component.auditState.chainDiagnostic, 'CHAIN_OK');
      assert.equal(component.auditState.events[0]?.eventType, 'SECURITY_ADMIN_CHANGE');
      const event = component.auditState.events[0] as AuditEventSummary;
      component.selectAuditEvent(event);
      assert.equal(component.selectedAuditEvent()?.requestId, 'req-audit');
      assert.equal(component.auditEventSelected(event), true);
      component.selectAuditEvent(event);
      assert.equal(component.selectedAuditEvent(), undefined);
    }
    assert.deepEqual(calls, [
      {
        method: 'auditEvents',
        payload: {
          limit: 20,
          offset: 0
        }
      }
    ]);
    assert.equal(adminConsoleTemplate.includes('Raw audit payloads, JSONL records, exports, and filesystem chain state are not shown.'), true);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('keeps direct audit access limited when the audit hint is absent', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState(capabilitySet({
        adminConsole: true
      }))),
      adminApi([])
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[6].items[0]);

    assert.equal(component.selectedNavigationItemAvailable(authenticatedAdminState(capabilitySet({
      adminConsole: true
    }))), false);
    assert.equal(adminConsoleTemplate.includes('admin.limitedTitle'), true);
  });

  it('pages audit summaries newest first and reloads when page size changes', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[6].items[0]);
    component.olderAuditPage();
    component.updateAuditLimit(50);

    assert.deepEqual(calls, [
      {
        method: 'auditEvents',
        payload: {
          limit: 20,
          offset: 0
        }
      },
      {
        method: 'auditEvents',
        payload: {
          limit: 20,
          offset: 20
        }
      },
      {
        method: 'auditEvents',
        payload: {
          limit: 50,
          offset: 0
        }
      }
    ]);
  });

  it('does not render malicious audit markers from allowed summary fields', () => {
    const markers = [
      'Authorization: Bearer secret-token',
      'rawHeader=hidden',
      'rawBody=hidden',
      'rawQuery=hidden',
      'documentKey=secret',
      'document text hidden',
      'metadata=secret',
      '/var/lib/egothor/private/audit',
      'java.lang.IllegalStateException: stack trace',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      'externalEvidence=hidden',
      'rawClaim=hidden',
      'hashChain=secret',
      'canonical JSONL line hidden',
      'hidden-index-private',
      'hidden-subject-admin'
    ];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([], undefined, {
        audit: sensitiveAuditEventInventory(markers)
      })
    ) as unknown as TestAdminConsole;

    component.refreshAuditList();

    assert.equal(component.auditState.kind, 'ready');
    const renderedText = simulatedAuditDomText(component.auditState, component);
    assert.equal(renderedText.includes('[redacted]'), true);
    assert.equal(renderedText.includes('Raw audit payloads'), true);
    for (const marker of markers) {
      assert.equal(renderedText.includes(marker), false, marker);
      assert.equal(adminConsoleTemplate.includes(marker), false, marker);
    }
  });

  it('maps audit backend errors to generic non-disclosing state', () => {
    const rawBackendDetail =
      'audit hidden-index denied with Authorization: Bearer secret rawQuery=hidden '
      + '/var/lib/egothor/audit java.lang.IllegalStateException stack trace providerSecret=hidden';
    const testCases: readonly LifecycleErrorCase[] = [
      {
        label: '401',
        error: {
          title: 'Authentication required',
          message: rawBackendDetail,
          category: 'authenticationRequired',
          statusCode: 401,
          requestId: 'req-audit-auth',
          correlationId: 'corr-audit-auth'
        },
        expectedMessage: 'Sign in with an authorized administrator session before using this operation.'
      },
      {
        label: '403',
        error: {
          title: 'Forbidden',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 403,
          requestId: 'req-audit-denied',
          correlationId: 'corr-audit-denied'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '404',
        error: {
          title: 'Not found',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          statusCode: 404,
          requestId: 'req-audit-missing',
          correlationId: 'corr-audit-missing'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '429',
        error: {
          title: 'Rate limited',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 429,
          requestId: 'req-audit-throttle',
          correlationId: 'corr-audit-throttle'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '500',
        error: {
          title: 'Server error',
          message: rawBackendDetail,
          category: 'system',
          statusCode: 500,
          requestId: 'req-audit-server',
          correlationId: 'corr-audit-server'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: 'network',
        error: {
          title: 'Backend unavailable',
          message: rawBackendDetail,
          category: 'backendUnavailable',
          statusCode: 0,
          requestId: 'req-audit-network',
          correlationId: 'corr-audit-network'
        },
        expectedMessage: 'The backend endpoint could not be reached through the current origin.'
      }
    ];

    for (const testCase of testCases) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls, testCase.error)
      ) as unknown as TestAdminConsole;

      component.refreshAuditList();

      assert.equal(component.auditState.kind, 'unavailable', testCase.label);
      if (component.auditState.kind === 'unavailable') {
        assert.equal(component.auditState.message, testCase.expectedMessage, testCase.label);
        assert.equal(
          component.auditState.reference,
          `Request ${testCase.error.requestId}; correlation ${testCase.error.correlationId}`,
          testCase.label
        );
        assert.equal(component.auditState.message.includes('hidden-index'), false, testCase.label);
        assert.equal(component.auditState.message.includes('Authorization'), false, testCase.label);
        assert.equal(component.auditState.message.includes('/var/lib'), false, testCase.label);
        assert.equal(component.auditState.message.includes('stack trace'), false, testCase.label);
        assert.equal(component.auditState.message.includes('providerSecret'), false, testCase.label);
      }
      assert.deepEqual(calls, [
        {
          method: 'auditEvents',
          payload: {
            limit: 20,
            offset: 0
          }
        }
      ], testCase.label);
      assert.equal(hasBrowserStorageCredentials(), false, testCase.label);
    }
  });

  it('uses route-local placeholder selection without backend calls', () => {
    const calls: string[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState(), calls)
    ) as unknown as TestAdminConsole;
    const target = adminConsoleNavigationGroups[4].items[0];

    component.selectItem(target);

    assert.equal(component.selectedItem, target);
    assert.deepEqual(calls, []);
  });

  it('reaches the index lifecycle page and refreshes safe visible index data', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[1].items[0]);

    assert.equal(component.selectedItem.label, 'Indexes');
    assert.equal(component.indexLifecycleState.kind, 'ready');
    if (component.indexLifecycleState.kind === 'ready') {
      assert.deepEqual(component.indexLifecycleState.indexes, indexListBody().indexes);
    }
    assert.deepEqual(calls, [
      {
        method: 'list'
      },
      {
        method: 'subjects'
      }
    ]);
  });

  it('keeps index actions scoped to a selected inventory row', () => {
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi([])
    ) as unknown as TestAdminConsole;
    component.selectItem(adminConsoleNavigationGroups[1].items[0]);

    assert.equal(component.selectedLifecycleIndex(), undefined);
    component.selectLifecycleIndex('public');
    assert.equal(component.selectedLifecycleIndex()?.indexId, 'public');
    component.selectLifecycleIndex('public');
    assert.equal(component.selectedLifecycleIndex(), undefined);
    component.selectLifecycleIndex('missing');
    assert.equal(component.selectedLifecycleIndex(), undefined);
    assert.equal(adminConsoleTemplate.includes('Selected index actions'), true);
  });

  it('submits the exact supported create-index DTO after bounded validation', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.createIndex();
    component.createIndexId = 'public';
    component.createDisplayName = 'Public index';
    component.createOwnerSubjectId = 'owner-1';
    component.createIndex();

    assert.equal(component.operationNotice?.kind, 'success');
    assert.deepEqual(calls, [
      {
        method: 'create',
        payload: {
          indexId: 'public',
          displayName: 'Public index',
          ownerSubjectId: 'owner-1',
          preset: 'STANDARD_PLAIN_TEXT_V1'
        }
      },
      {
        method: 'list'
      }
    ]);
  });

  it('calls supported index lifecycle actions and blocks delete until confirmation matches', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.openIndex('public');
    component.closeIndex('public');
    component.setAutoStartValue('public', true);
    component.configureAutoStart('public');
    component.loadDiagnostics('public');
    component.runFsck('public');
    component.deleteIndex('public');
    component.setDeleteConfirmation('public', 'public');
    component.deleteIndex('public');

    assert.deepEqual(calls.map((call) => call.method), [
      'open',
      'list',
      'close',
      'list',
      'autoStart',
      'list',
      'diagnostics',
      'fsck',
      'list',
      'delete',
      'list'
    ]);
    assert.deepEqual(calls[4], {
      method: 'autoStart',
      payload: {
        indexId: 'public',
        autoStart: true
      }
    });
    assert.equal(component.operationResult?.targetId, 'public');
  });

  it('re-reads index state after failed fsck and clears the previous diagnostic result', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls, {
        title: 'Request failed',
        message: 'Operation did not complete.',
        category: 'system',
        statusCode: 503,
        errorCode: 'FSCK_FAILED',
        requestId: 'req-fsck'
      })
    ) as unknown as TestAdminConsole;

    component.loadDiagnostics('public');
    assert.equal(component.operationResult?.targetId, 'public');

    component.runFsck('public');

    assert.deepEqual(calls.map(call => call.method), ['diagnostics', 'fsck', 'list']);
    assert.equal(component.operationResult, undefined);
    assert.equal(component.operationNotice?.kind, 'error');
    assert.equal(component.operationNotice?.reference, 'Request req-fsck');
  });

  it('reaches I8 security administration panels and refreshes safe inventories', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.selectItem(adminConsoleNavigationGroups[2].items[0]);
    component.selectItem(adminConsoleNavigationGroups[2].items[1]);
    component.selectItem(adminConsoleNavigationGroups[2].items[2]);
    component.selectItem(adminConsoleNavigationGroups[3].items[0]);

    assert.equal(component.subjectsState.kind, 'ready');
    assert.equal(component.groupsState.kind, 'ready');
    assert.equal(component.rolesState.kind, 'ready');
    assert.equal(component.permissionsState.kind, 'ready');
    assert.equal(component.indexSecurityState.kind, 'ready');
    assert.deepEqual(calls.map((call) => call.method), [
      'subjects',
      'groups',
      'roles',
      'permissions',
      'indexSecurity'
    ]);
  });

  it('submits reviewed I8 identity and policy mutations with exact bounded DTOs', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.createSubjectId = 'subject-2';
    component.createSubjectDisplayName = 'Subject Two';
    component.createSubject();
    component.createGroupId = 'group-2';
    component.createGroup();
    component.groupMembershipGroupId = 'group-2';
    component.groupMembershipSubjectId = 'subject-2';
    component.addSubjectToGroup();
    component.createRoleId = 'role-2';
    component.createRolePermissions = 'INDEX_SEARCH, INDEX_READ_METADATA';
    component.createRole();
    component.roleAssignmentSubjectId = 'subject-2';
    component.roleAssignmentRoleId = 'role-2';
    component.assignRole();
    component.sessionAssurancePolicyId = 'api-low';
    component.updateSessionAssurance();
    component.indexOwnerTransferIndexId = 'public';
    component.indexOwnerSubjectId = 'subject-2';
    component.transferIndexOwner();
    component.indexOwnerTransferConfirmation = 'public';
    component.transferIndexOwner();
    component.indexAclIndexId = 'public';
    component.indexAclPrincipalId = 'subject-2';
    component.indexAclPermission = 'INDEX_SEARCH';
    component.grantIndexAcl();

    assert.deepEqual(calls.map((call) => call.method), [
      'createSubject',
      'subjects',
      'createGroup',
      'groups',
      'addSubjectToGroup',
      'groups',
      'createRole',
      'roles',
      'permissions',
      'assignRole',
      'subjects',
      'roles',
      'permissions',
      'sessionAssurance',
      'transferOwner',
      'indexSecurity',
      'grantAcl',
      'indexSecurity'
    ]);
    assert.deepEqual(calls[0]?.payload, {
      subjectId: 'subject-2',
      displayName: 'Subject Two',
      securityDomainId: 'default',
      maxClearanceLabel: 'PUBLIC',
      maxClearanceRank: 0,
      compartments: [],
      integrityLabel: 'ORDINARY',
      integrityRank: 0
    });
    assert.deepEqual(calls[6]?.payload, {
      roleId: 'role-2',
      permissions: ['INDEX_SEARCH', 'INDEX_READ_METADATA']
    });
    assert.deepEqual(calls[13]?.payload, {
      policyId: 'api-low',
      enabled: true,
      authenticationMethods: ['API_KEY'],
      providerIds: [],
      maxClearanceLabel: 'PUBLIC',
      maxClearanceRank: 0,
      allowedCompartments: []
    });
    assert.equal(component.operationNotice?.kind, 'success');
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('blocks invalid I8 list inputs before any backend call', () => {
    const oversizedItem = `unsafe-${'x'.repeat(129)}`;
    const cases: Array<{
      readonly label: string;
      readonly configure: (component: TestAdminConsole) => void;
      readonly submit: (component: TestAdminConsole) => void;
    }> = [
      {
        label: 'session provider id',
        configure: (component: TestAdminConsole) => {
          component.sessionAssurancePolicyId = 'api-low';
          component.sessionAssuranceProviderIds = oversizedItem;
        },
        submit: (component: TestAdminConsole) => component.updateSessionAssurance()
      },
      {
        label: 'confidentiality compartment',
        configure: (component: TestAdminConsole) => {
          component.indexConfidentialityIndexId = 'public';
          component.indexConfidentialityLevel = 'SECRET';
          component.indexConfidentialityCompartments = oversizedItem;
        },
        submit: (component: TestAdminConsole) => component.updateIndexConfidentiality()
      },
      {
        label: 'integrity ingest profile',
        configure: (component: TestAdminConsole) => {
          component.indexIntegrityIndexId = 'public';
          component.indexIntegrityLevel = 'APPROVED';
          component.indexIntegrityAllowedIngestProfiles = oversizedItem;
        },
        submit: (component: TestAdminConsole) => component.updateIndexIntegrity()
      },
      {
        label: 'accepted-authentication provider id',
        configure: (component: TestAdminConsole) => {
          component.indexAcceptedAuthIndexId = 'public';
          component.indexAcceptedAuthAllowedProviderIds = oversizedItem;
        },
        submit: (component: TestAdminConsole) => component.updateIndexAcceptedAuthentication()
      }
    ];

    for (const testCase of cases) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls)
      ) as unknown as TestAdminConsole;

      testCase.configure(component);
      testCase.submit(component);

      assert.equal(component.operationNotice?.kind, 'error', testCase.label);
      assert.equal(component.operationNotice?.message.includes('within the committed bounds'), true, testCase.label);
      assert.equal(component.operationNotice?.message.includes('unsafe-'), false, testCase.label);
      assert.deepEqual(calls, [], testCase.label);
      assert.equal(hasBrowserStorageCredentials(), false, testCase.label);
    }
  });

  it('preserves empty optional lists and submits valid non-empty I8 list DTOs', () => {
    const calls: AdminApiCall[] = [];
    const component = new AdminConsoleComponent(
      sessionService(authenticatedAdminState()),
      adminApi(calls)
    ) as unknown as TestAdminConsole;

    component.indexAcceptedAuthIndexId = 'public';
    component.updateIndexAcceptedAuthentication();
    component.sessionAssurancePolicyId = 'api-low';
    component.sessionAssuranceProviderIds = 'provider-a, provider-b';
    component.sessionAssuranceAllowedCompartments = 'ALPHA, BETA';
    component.updateSessionAssurance();
    component.indexConfidentialityIndexId = 'public';
    component.indexConfidentialityLevel = 'SECRET';
    component.indexConfidentialityCompartments = 'ALPHA, BETA';
    component.updateIndexConfidentiality();
    component.indexIntegrityIndexId = 'public';
    component.indexIntegrityLevel = 'APPROVED';
    component.indexIntegrityAllowedIngestProfiles = 'trusted, import';
    component.updateIndexIntegrity();
    component.indexAcceptedAuthAllowedProviderIds = 'provider-a';
    component.indexAcceptedAuthAllowedProviderKindIds = 'LOCAL';
    component.indexAcceptedAuthAllowedMethods = 'API_KEY';
    component.indexAcceptedAuthAllowedEvidenceSchemaIds = 'schema-a';
    component.updateIndexAcceptedAuthentication();

    assert.deepEqual(calls[0]?.payload, {
      indexId: 'public',
      allowedProviderIds: [],
      allowedProviderKindIds: [],
      allowedAuthenticationMethods: [],
      allowedEvidenceSchemaIds: [],
      minimumAssuranceRank: 0,
      requireMfa: false,
      allowDevelopmentProviders: false,
      requireProductionEligibleProvider: true,
      rejectPublicProviders: true,
      serviceOnly: false
    });
    assert.deepEqual(calls[2]?.payload, {
      policyId: 'api-low',
      enabled: true,
      authenticationMethods: ['API_KEY'],
      providerIds: ['provider-a', 'provider-b'],
      maxClearanceLabel: 'PUBLIC',
      maxClearanceRank: 0,
      allowedCompartments: ['ALPHA', 'BETA']
    });
    assert.deepEqual(calls[3]?.payload, {
      indexId: 'public',
      classificationLevel: 'SECRET',
      classificationRank: 0,
      compartments: ['ALPHA', 'BETA'],
      policy: {
        enabled: true,
        readRule: 'NO_READ_UP',
        writeRule: 'NO_WRITE_DOWN',
        compartmentRule: 'REQUIRE_ALL',
        classificationLabel: 'SECRET',
        classificationRank: 0,
        compartments: ['ALPHA', 'BETA']
      }
    });
    assert.deepEqual(calls[5]?.payload, {
      indexId: 'public',
      integrityLevel: 'APPROVED',
      integrityRank: 0,
      trustedIngestRequired: false,
      allowedIngestProfiles: ['trusted', 'import'],
      policy: {
        enabled: true,
        readRule: 'NO_READ_DOWN',
        writeRule: 'NO_WRITE_UP',
        integrityLabel: 'APPROVED',
        integrityRank: 0,
        trustedIngestRequired: false,
        allowedIngestProfiles: ['trusted', 'import']
      }
    });
    assert.deepEqual(calls[7]?.payload, {
      indexId: 'public',
      allowedProviderIds: ['provider-a'],
      allowedProviderKindIds: ['LOCAL'],
      allowedAuthenticationMethods: ['API_KEY'],
      allowedEvidenceSchemaIds: ['schema-a'],
      minimumAssuranceRank: 0,
      requireMfa: false,
      allowDevelopmentProviders: false,
      requireProductionEligibleProvider: true,
      rejectPublicProviders: true,
      serviceOnly: false
    });
    assert.deepEqual(calls.map((call) => call.method), [
      'updateAcceptedAuthentication',
      'indexSecurity',
      'sessionAssurance',
      'updateConfidentiality',
      'indexSecurity',
      'updateIntegrity',
      'indexSecurity',
      'updateAcceptedAuthentication',
      'indexSecurity'
    ]);
    assert.equal(component.operationNotice?.kind, 'success');
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('maps lifecycle failures to generic non-disclosing UI text', () => {
    const rawBackendDetail =
      'java.lang.SecurityException: hidden index /srv/indexes/private stack trace {"token":"secret","roles":["admin"],"claims":{"raw":true}}';
    const testCases: LifecycleErrorCase[] = [
      {
        label: '401',
        error: {
          statusCode: 401,
          title: 'Authentication required',
          message: rawBackendDetail,
          category: 'authenticationRequired',
          requestId: 'req-auth',
          correlationId: 'corr-auth'
        },
        expectedMessage: 'Sign in with an authorized administrator session before using this operation.'
      },
      {
        label: '403',
        error: {
          statusCode: 403,
          title: 'Forbidden',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          requestId: 'req-denied',
          correlationId: 'corr-denied'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '404',
        error: {
          statusCode: 404,
          title: 'Not found',
          message: rawBackendDetail,
          category: 'authorizationDenied',
          requestId: 'req-missing',
          correlationId: 'corr-missing'
        },
        expectedMessage: 'The operation is not available for the current session or selected index.'
      },
      {
        label: '409',
        error: {
          statusCode: 409,
          title: 'Conflict',
          message: rawBackendDetail,
          category: 'system',
          requestId: 'req-conflict',
          correlationId: 'corr-conflict'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '422',
        error: {
          statusCode: 422,
          title: 'Validation failed',
          message: rawBackendDetail,
          category: 'system',
          requestId: 'req-validation',
          correlationId: 'corr-validation'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '429',
        error: {
          statusCode: 429,
          title: 'Rate limited',
          message: rawBackendDetail,
          category: 'system',
          requestId: 'req-throttle',
          correlationId: 'corr-throttle'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: '500',
        error: {
          statusCode: 500,
          title: 'Server error',
          message: rawBackendDetail,
          category: 'system',
          requestId: 'req-server',
          correlationId: 'corr-server'
        },
        expectedMessage: 'The operation could not be completed. No raw backend details are shown.'
      },
      {
        label: 'network',
        error: {
          statusCode: 0,
          title: 'Backend unavailable',
          message: rawBackendDetail,
          category: 'backendUnavailable',
          requestId: 'req-network',
          correlationId: 'corr-network'
        },
        expectedMessage: 'The backend endpoint could not be reached through the current origin.'
      }
    ];

    for (const testCase of testCases) {
      const calls: AdminApiCall[] = [];
      const component = new AdminConsoleComponent(
        sessionService(authenticatedAdminState()),
        adminApi(calls, testCase.error)
      ) as unknown as TestAdminConsole;

      component.openIndex('private');

      assert.equal(component.operationNotice?.kind, 'error', testCase.label);
      assert.equal(component.operationNotice?.message, testCase.expectedMessage, testCase.label);
      assert.equal(component.operationNotice?.message.includes('SecurityException'), false, testCase.label);
      assert.equal(component.operationNotice?.message.includes('/srv/indexes'), false, testCase.label);
      assert.equal(component.operationNotice?.message.includes('stack trace'), false, testCase.label);
      assert.equal(component.operationNotice?.message.includes('token'), false, testCase.label);
      assert.equal(component.operationNotice?.message.includes('roles'), false, testCase.label);
      assert.equal(component.operationNotice?.message.includes('claims'), false, testCase.label);
      assert.equal(component.operationNotice?.message.includes('hidden index'), false, testCase.label);
      assert.equal(
        component.operationNotice?.reference,
        `Request ${testCase.error.requestId}; correlation ${testCase.error.correlationId}`,
        testCase.label
      );
      assert.equal(component.operationResult, undefined, testCase.label);
      assert.deepEqual(calls, [
        {
          method: 'open',
          payload: 'private'
        }
      ], testCase.label);
      assert.equal(hasBrowserStorageCredentials(), false, testCase.label);
    }
  });

  it('keeps anonymous and unavailable text non-disclosing', () => {
    const component = new AdminConsoleComponent(sessionService(anonymousSessionState)) as unknown as TestAdminConsole;

    assert.equal(component.selectedItem.label, 'Overview');
    assert.equal(adminConsoleTemplate.includes('Not implemented in this UI slice'), false);
    assert.equal(adminConsoleTemplate.includes('No administrative data is fetched for this selection.'), true);
    assert.equal(adminConsoleTemplate.includes('navigationItemLabel(selectedItem, language)'), true);
    assert.equal(adminConsoleTemplate.includes('STANDARD_PLAIN_TEXT_V1'), true);
    assert.equal(adminConsoleTemplate.includes('Confirm selected index'), true);
    assert.equal(adminConsoleTemplate.includes('fake'), false);
    assert.equal(adminConsoleTemplate.includes('Microsoft'), false);
    assert.equal(adminConsoleTemplate.includes('Google'), false);
    assert.equal(adminConsoleTemplate.includes('provider sign-in buttons'), true);
    assert.equal(adminConsoleTemplate.includes('OIDC/SAML protocol flows'), true);
    assert.equal(adminConsoleTemplate.includes('stack trace'), false);
    assert.equal(adminConsoleTemplate.includes('internal error'), false);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('uses default change detection for async route-backed admin state updates', () => {
    assert.equal(adminConsoleSource.includes('ChangeDetectionStrategy.OnPush'), false);
    assert.equal(adminConsoleSource.includes('changeDetection:'), false);
    assert.equal(adminConsoleSource.includes('ChangeDetectorRef'), true);
    assert.equal(adminConsoleSource.includes('requestViewRender'), true);
    assert.equal(adminConsoleSource.includes('.add(() => this.requestViewRender())'), true);
  });

  it('uses the restrained sidebar and selected-state styling from the admin visual direction', () => {
    assert.equal(/\.console-grid\s*\{[^}]*grid-template-columns:\s*minmax\(220px,\s*240px\)\s*minmax\(0,\s*1fr\);/u.test(adminConsoleStyles), true);
    assert.equal(/\.console-nav\s*\{[^}]*background:\s*linear-gradient\(180deg,\s*#ffffff\s*0%,\s*#f8fbff\s*100%\);/u.test(adminNavigationStyles), true);
    assert.equal(/\.nav-items \.selected\s*\{[^}]*background:\s*#e8f1fb;/u.test(adminNavigationStyles), true);
    assert.equal(/\.nav-items \.selected\s*\{[^}]*box-shadow:\s*inset 3px 0 0 #0b67c2;/u.test(adminNavigationStyles), true);
  });

  it('renders mTLS and trusted-proxy status from safe session summaries only', () => {
    const component = new AdminConsoleComponent(sessionService({
      kind: 'authenticated',
      subject: 'operator',
      authenticationMethodFamily: 'TRUSTED_PROXY_MTLS',
      mfaSatisfied: true,
      adminCapabilities: allAdminCapabilities()
    })) as unknown as TestAdminConsole;
    const authStatusItem = navigationItemById('mtls-trusted-proxy');

    component.selectItem(authStatusItem);

    assert.equal(component.authStatusSelected(), true);
    assert.equal(component.selectedItem.label, 'mTLS / trusted proxy status');
    assert.equal(adminConsoleTemplate.includes('admin.mtlsActive'), true);
    assert.equal(adminConsoleTemplate.includes('admin.noCertificateDetails'), true);
    assert.equal(adminConsoleTemplate.includes('admin.logoutBoundaryText'), true);
  });

  it('does not render raw certificate, proxy, or external-evidence markers in auth status UI', () => {
    for (const marker of [
      '-----BEGIN CERTIFICATE-----',
      'X-Forwarded-Client-Cert',
      'ssl_client_cert',
      'CN=hidden-user',
      'rawExternalEvidence',
      'providerSecret',
      'privateKey',
      'trustStorePath',
      '/etc/egothor/truststore.p12',
      'Authorization: Bearer'
    ]) {
      assert.equal(adminConsoleTemplate.includes(marker), false, marker);
    }
  });
});

const adminConsoleTemplate = readFileSync(new URL('./admin-console.component.html', import.meta.url), 'utf8');
const adminConsoleSource = readFileSync(new URL('./admin-console.component.ts', import.meta.url), 'utf8');
const adminConsoleStyles = readFileSync(new URL('./admin-console.component.scss', import.meta.url), 'utf8');
const adminNavigationTemplate = readFileSync(new URL('./admin-console-navigation.component.html', import.meta.url), 'utf8');
const adminNavigationStyles = readFileSync(new URL('./admin-console-navigation.component.scss', import.meta.url), 'utf8');

function authenticatedAdminState(capabilities: AdminCapabilities = allAdminCapabilities()): FrontendSessionState {
  return {
    kind: 'authenticated',
    subject: 'operator',
    authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
    mfaSatisfied: true,
    adminCapabilities: capabilities
  };
}

function allAdminCapabilities(): AdminCapabilities {
  return {
    adminConsole: true,
    metaIndexAdministration: true,
    indexLifecycle: true,
    securityAdministration: true,
    accessPolicyAdministration: true,
    operationsAdministration: true,
    keyProviderAdministration: true,
    pipelineAdministration: true,
    auditRead: true
  };
}

function capabilitySet(overrides: Partial<AdminCapabilities>): AdminCapabilities {
  return {
    adminConsole: false,
    metaIndexAdministration: false,
    indexLifecycle: false,
    securityAdministration: false,
    accessPolicyAdministration: false,
    operationsAdministration: false,
    keyProviderAdministration: false,
    pipelineAdministration: false,
    auditRead: false,
    ...overrides
  };
}

function sessionService(state: FrontendSessionState, calls: string[] = []): never {
  return {
    state$: of(state),
    refresh: () => calls.push('session')
  } as never;
}

function mutableSessionService(state$: BehaviorSubject<FrontendSessionState>): never {
  return {
    state$,
    refresh: () => undefined
  } as never;
}

function apiKeyNavigationItem(): AdminConsoleNavigationItem {
  const item = adminConsoleNavigationGroups
    .flatMap((group) => group.items)
    .find((candidate) => candidate.id === 'api-keys');
  assert.ok(item);
  return item;
}

function adminApi(
  calls: AdminApiCall[],
  failure?: RedactedError,
  operationsFixtureOverrides: OperationsFixtureOverrides = {}
): never {
  return {
    listKeyProviders: () => {
      calls.push({ method: 'keyProviders' });
      return operationsResult(failure, operationsFixtureOverrides.keyProviders ?? keyProviderInventoryBody());
    },
    listAdminKeys: () => {
      calls.push({ method: 'adminKeys' });
      return operationsResult(failure, operationsFixtureOverrides.adminKeys ?? keyInventoryBody());
    },
    listOwnKeys: () => {
      calls.push({ method: 'ownKeys' });
      return operationsResult(failure, operationsFixtureOverrides.ownKeys ?? keyInventoryBody('key-own'));
    },
    generateKey: (request: unknown) => {
      calls.push({
        method: 'keyGenerate',
        payload: request
      });
      return operationsResult(failure, securityMutationBody());
    },
    importMonitoredKey: (request: unknown) => {
      calls.push({
        method: 'keyImport',
        payload: request
      });
      return operationsResult(failure, securityMutationBody());
    },
    assignKey: (request: unknown) => {
      calls.push({
        method: 'keyAssign',
        payload: request
      });
      return operationsResult(failure, securityMutationBody());
    },
    disableOwnKey: (request: unknown) => {
      calls.push({
        method: 'keyDisableOwn',
        payload: request
      });
      return operationsResult(failure, securityMutationBody());
    },
    deleteOwnKey: (request: unknown) => {
      calls.push({
        method: 'keyDeleteOwn',
        payload: request
      });
      return operationsResult(failure, securityMutationBody());
    },
    listApiKeys: () => {
      calls.push({ method: 'apiKeys' });
      return operationsResult(failure, operationsFixtureOverrides.apiKeys ?? apiKeyInventoryBody());
    },
    issueApiKey: (request: unknown) => {
      calls.push({
        method: 'apiKeyIssue',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.apiKeyIssue ?? apiKeyIssueBody());
    },
    disableApiKey: (request: unknown) => {
      calls.push({
        method: 'apiKeyDisable',
        payload: request
      });
      return operationsResult(failure, securityMutationBody());
    },
    listExternalBindings: () => {
      calls.push({ method: 'externalBindings' });
      return operationsResult(failure, operationsFixtureOverrides.externalBindings ?? externalBindingInventoryBody());
    },
    createExternalBinding: (request: unknown) => {
      calls.push({
        method: 'externalBindingCreate',
        payload: request
      });
      return operationsResult(failure, externalBindingMutationBody());
    },
    updateExternalBinding: (request: unknown) => {
      calls.push({
        method: 'externalBindingUpdate',
        payload: request
      });
      return operationsResult(failure, externalBindingMutationBody());
    },
    disableExternalBinding: (request: unknown) => {
      calls.push({
        method: 'externalBindingDisable',
        payload: request
      });
      return operationsResult(failure, externalBindingMutationBody());
    },
    listExternalEnrollmentPolicies: (limit: number) => {
      calls.push({
        method: 'externalPolicies',
        payload: limit
      });
      return operationsResult(failure, operationsFixtureOverrides.externalEnrollment ?? externalEnrollmentBody());
    },
    createExternalEnrollmentPolicy: (request: unknown) => {
      calls.push({
        method: 'externalPolicyCreate',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.externalEnrollment ?? externalEnrollmentBody());
    },
    updateExternalEnrollmentPolicy: (request: unknown) => {
      calls.push({
        method: 'externalPolicyUpdate',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.externalEnrollment ?? externalEnrollmentBody());
    },
    disableExternalEnrollmentPolicy: (request: unknown) => {
      calls.push({
        method: 'externalPolicyDisable',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.externalEnrollment ?? externalEnrollmentBody());
    },
    listPendingExternalEnrollments: (limit: number) => {
      calls.push({
        method: 'externalEnrollments',
        payload: limit
      });
      return operationsResult(failure, operationsFixtureOverrides.externalEnrollment ?? externalEnrollmentBody());
    },
    approveExternalEnrollment: (request: unknown) => {
      calls.push({
        method: 'externalEnrollmentApprove',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.externalEnrollment ?? externalEnrollmentBody());
    },
    rejectExternalEnrollment: (request: unknown) => {
      calls.push({
        method: 'externalEnrollmentReject',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.externalEnrollment ?? externalEnrollmentBody());
    },
    expireExternalEnrollment: (request: unknown) => {
      calls.push({
        method: 'externalEnrollmentExpire',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.externalEnrollment ?? externalEnrollmentBody());
    },
    simulateExternalEnrollment: (request: unknown) => {
      calls.push({
        method: 'externalEnrollmentSimulate',
        payload: request
      });
      return operationsResult(failure, externalEnrollmentBody(externalEnrollmentSimulation()));
    },
    listPipelineComponents: () => {
      calls.push({ method: 'pipelineComponents' });
      return operationsResult(failure, {
        status: 'SUCCESS' as const,
        components: operationsFixtureOverrides.components ?? [pipelineComponent()]
      });
    },
    listPipelineTemplates: () => {
      calls.push({ method: 'pipelineTemplates' });
      return operationsResult(failure, {
        status: 'SUCCESS' as const,
        templates: operationsFixtureOverrides.templates ?? [pipelineTemplate()]
      });
    },
    pipelineTemplate: (templateId: string) => {
      calls.push({
        method: 'pipelineDetail',
        payload: templateId
      });
      return operationsResult(failure, {
        template: operationsFixtureOverrides.templateDetail ?? pipelineTemplate(true)
      });
    },
    activatePipelineTemplate: (request: unknown) => {
      calls.push({
        method: 'pipelineActivate',
        payload: request
      });
      return operationsResult(failure, {
        status: 'UPDATED' as const,
        template: {
          ...pipelineTemplate(true),
          state: 'ACTIVE' as const
        }
      });
    },
    deprecatePipelineTemplate: (request: unknown) => {
      calls.push({
        method: 'pipelineDeprecate',
        payload: request
      });
      return operationsResult(failure, {
        status: 'UPDATED' as const,
        template: {
          ...pipelineTemplate(true),
          state: 'DEPRECATED' as const
        }
      });
    },
    disablePipelineTemplate: (request: unknown) => {
      calls.push({
        method: 'pipelineDisable',
        payload: request
      });
      return operationsResult(failure, {
        status: 'UPDATED' as const,
        template: {
          ...pipelineTemplate(true),
          state: 'DISABLED' as const
        }
      });
    },
    bindPipelineTemplate: (indexId: string, request: unknown) => {
      calls.push({
        method: 'pipelineBind',
        payload: {
          indexId,
          request
        }
      });
      return operationsResult(failure, {
        status: 'BOUND_PIPELINE' as const,
        indexId,
        state: 'OPEN'
      });
    },
    simulatePipelineTemplate: (templateId: string, request: unknown) => {
      calls.push({
        method: 'pipelineSimulate',
        payload: {
          templateId,
          request
        }
      });
      return operationsResult(failure, operationsFixtureOverrides.simulation ?? pipelineSimulation());
    },
    updatePipelineComponentSimulationPolicy: (request: unknown) => {
      calls.push({
        method: 'pipelinePolicy',
        payload: request
      });
      return operationsResult(failure, {
        status: 'UPDATED' as const,
        component: {
          ...pipelineComponent(),
          simulationPolicy: 'PROHIBITED' as const
        }
      });
    },
    activeRequests: () => {
      calls.push({
        method: 'activeRequests'
      });
      return operationsResult(failure, operationsFixtureOverrides.activeRequests ?? activeRequestListBody());
    },
    cancelActiveRequest: (request: unknown) => {
      calls.push({
        method: 'activeRequestCancel',
        payload: request
      });
      return operationsResult(failure, {
        status: 'NOT_CANCELLABLE' as const,
        reason: 'CURRENT_TRANSPORT_HAS_NO_SAFE_PRECOMMIT_CANCELLATION',
        requestId: 'req-1',
        correlationId: 'corr-cancel'
      });
    },
    serverDiagnostics: () => {
      calls.push({
        method: 'serverDiagnostics'
      });
      return operationsResult(
        failure,
        operationsFixtureOverrides.diagnostics ?? operationalResultBody('serverDiagnostics')
      );
    },
    readyWithDetails: () => {
      calls.push({
        method: 'readyWithDetails'
      });
      return operationsResult(failure, operationsFixtureOverrides.readiness ?? operationalResultBody('readiness'));
    },
    live: () => {
      calls.push({
        method: 'live'
      });
      return operationsResult(failure, operationsFixtureOverrides.liveness ?? operationalResultBody('liveness'));
    },
    auditEvents: (limit: number, offset: number) => {
      calls.push({
        method: 'auditEvents',
        payload: {
          limit,
          offset
        }
      });
      return operationsResult(failure, operationsFixtureOverrides.audit ?? auditEventInventoryBody());
    },
    listIndexes: () => {
      calls.push({
        method: 'list'
      });
      return of(successResult(200, indexListBody()));
    },
    createIndex: (request: IndexCreateRequest) => {
      calls.push({
        method: 'create',
        payload: request
      });
      return of(successResult(201, lifecycleBody('CREATED', 'CLOSED')));
    },
    openIndex: (indexId: string) => {
      calls.push({
        method: 'open',
        payload: indexId
      });
      return lifecycleResult(failure, lifecycleBody('OPENED', 'OPEN'));
    },
    closeIndex: (indexId: string) => {
      calls.push({
        method: 'close',
        payload: indexId
      });
      return of(successResult(200, lifecycleBody('CLOSED', 'CLOSED')));
    },
    configureIndexAutoStart: (indexId: string, request: { readonly autoStart: boolean }) => {
      calls.push({
        method: 'autoStart',
        payload: {
          indexId,
          autoStart: request.autoStart
        }
      });
      return of(successResult(200, lifecycleBody('AUTOSTART_ENABLED', 'OPEN')));
    },
    indexDiagnostics: (indexId: string) => {
      calls.push({
        method: 'diagnostics',
        payload: indexId
      });
      return of(successResult(200, operationalResultBody('diagnostics')));
    },
    fsckIndex: (indexId: string) => {
      calls.push({
        method: 'fsck',
        payload: indexId
      });
      return operationsResult(failure, operationalResultBody('fsck'));
    },
    deleteIndex: (indexId: string) => {
      calls.push({
        method: 'delete',
        payload: indexId
      });
      return of(successResult(200, operationalResultBody('delete')));
    },
    listSecuritySubjects: () => {
      calls.push({
        method: 'subjects'
      });
      return of(successResult(200, {
        status: 'SUCCESS',
        subjects: [{
          subjectId: 'subject-1',
          enabled: true,
          displayName: 'Subject One',
          securityDomainId: 'default',
          maxClearanceLabel: 'PUBLIC',
          maxClearanceRank: 0,
          compartments: [],
          integrityLabel: 'LOW',
          integrityRank: 0,
          roleIds: ['role-1'],
          groupIds: ['group-1']
        }]
      }));
    },
    createSecuritySubject: (request: unknown) => {
      calls.push({
        method: 'createSubject',
        payload: request
      });
      return of(successResult(201, securityMutationBody()));
    },
    disableSecuritySubject: (request: unknown) => {
      calls.push({
        method: 'disableSubject',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    updateSubjectSecurity: (request: unknown) => {
      calls.push({
        method: 'updateSubjectSecurity',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    updateSubjectRecoveryContact: (request: unknown) => {
      calls.push({
        method: 'recoveryContact',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.recoveryState ?? recoveryAdministrationBody());
    },
    issueSubjectRecovery: (request: unknown) => {
      calls.push({
        method: 'recoveryIssue',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.recoveryIssue ?? recoveryIssueBody());
    },
    invalidateSubjectRecovery: (request: unknown) => {
      calls.push({
        method: 'recoveryInvalidate',
        payload: request
      });
      return operationsResult(failure, recoveryAdministrationBody({
        activeRecovery: false,
        totpRebindRequired: false
      }));
    },
    subjectRecoveryState: (subjectId: string) => {
      calls.push({
        method: 'recoveryState',
        payload: subjectId
      });
      return operationsResult(failure, operationsFixtureOverrides.recoveryState ?? recoveryAdministrationBody());
    },
    listBrowserSessions: (limit: number) => {
      calls.push({
        method: 'browserSessions',
        payload: limit
      });
      return operationsResult(failure, operationsFixtureOverrides.browserSessions ?? browserSessionInventoryBody());
    },
    invalidateBrowserSession: (request: unknown) => {
      calls.push({
        method: 'browserSessionInvalidate',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.browserSessionMutation ?? browserSessionMutationBody());
    },
    invalidateSubjectBrowserSessions: (request: unknown) => {
      calls.push({
        method: 'subjectBrowserSessionsInvalidate',
        payload: request
      });
      return operationsResult(failure, operationsFixtureOverrides.browserSessionMutation ?? browserSessionMutationBody());
    },
    listSecurityGroups: () => {
      calls.push({
        method: 'groups'
      });
      return of(successResult(200, {
        status: 'SUCCESS',
        groups: [{
          groupId: 'group-1',
          enabled: true,
          displayName: 'Group One',
          memberSubjectIds: ['subject-1']
        }]
      }));
    },
    createSecurityGroup: (request: unknown) => {
      calls.push({
        method: 'createGroup',
        payload: request
      });
      return of(successResult(201, securityMutationBody()));
    },
    disableSecurityGroup: (request: unknown) => {
      calls.push({
        method: 'disableGroup',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    addSubjectToGroup: (request: unknown) => {
      calls.push({
        method: 'addSubjectToGroup',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    removeSubjectFromGroup: (request: unknown) => {
      calls.push({
        method: 'removeSubjectFromGroup',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    listSecurityRoles: () => {
      calls.push({
        method: 'roles'
      });
      return of(successResult(200, {
        status: 'SUCCESS',
        roles: [{
          roleId: 'role-1',
          enabled: true,
          displayName: 'Role One',
          permissions: ['INDEX_SEARCH']
        }]
      }));
    },
    createSecurityRole: (request: unknown) => {
      calls.push({
        method: 'createRole',
        payload: request
      });
      return of(successResult(201, securityMutationBody()));
    },
    disableSecurityRole: (request: unknown) => {
      calls.push({
        method: 'disableRole',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    updateRolePermissions: (request: unknown) => {
      calls.push({
        method: 'updateRolePermissions',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    assignSecurityRole: (request: unknown) => {
      calls.push({
        method: 'assignRole',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    revokeSecurityRole: (request: unknown) => {
      calls.push({
        method: 'revokeRole',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    listSecurityPermissions: () => {
      calls.push({
        method: 'permissions'
      });
      return of(successResult(200, {
        status: 'SUCCESS',
        permissions: ['INDEX_SEARCH', 'INDEX_READ_METADATA']
      }));
    },
    readDocumentServerPermissionPolicy: (documentStoreDomainId: string) => {
      calls.push({
        method: 'readDocumentServerPermissionPolicy',
        payload: documentStoreDomainId
      });
      return operationsResult(
        failure,
        operationsFixtureOverrides.documentServerPolicy ?? documentServerPermissionPolicyBody(documentStoreDomainId)
      );
    },
    updateDocumentServerPermissionPolicy: (documentStoreDomainId: string, request: unknown) => {
      calls.push({
        method: 'updateDocumentServerPermissionPolicy',
        payload: {
          documentStoreDomainId,
          request
        }
      });
      return operationsResult(
        failure,
        documentServerPermissionPolicyBody(documentStoreDomainId, (request as { readonly grants?: readonly DocumentServerPermissionGrant[] }).grants)
      );
    },
    updateSessionAssurancePolicy: (request: unknown) => {
      calls.push({
        method: 'sessionAssurance',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    listIndexSecurity: () => {
      calls.push({
        method: 'indexSecurity'
      });
      return of(successResult(200, {
        status: 'SUCCESS',
        indexes: [{
          indexId: 'public',
          ownerSubjectId: 'subject-1',
          state: 'OPEN',
          aclEntries: [{
            principalKind: 'SUBJECT',
            principalId: 'subject-1',
            permissions: ['INDEX_SEARCH'],
            enabled: true
          }],
          confidentiality: {
            classificationLevel: 'PUBLIC',
            classificationRank: 0,
            compartments: [],
            policyEnabled: true,
            readRule: 'NO_READ_UP',
            writeRule: 'NO_WRITE_DOWN',
            compartmentRule: 'REQUIRE_ALL'
          },
          integrity: {
            integrityLevel: 'LOW',
            integrityRank: 0,
            trustedIngestRequired: false,
            allowedIngestProfiles: [],
            policyEnabled: true,
            readRule: 'NO_READ_DOWN',
            writeRule: 'NO_WRITE_UP'
          },
          conflict: {
            conflictClass: 'client',
            conflictGroup: 'alpha',
            policyEnabled: true
          },
          acceptedAuthentication: {
            allowedProviderIds: [],
            allowedProviderKindIds: [],
            allowedAuthenticationMethods: ['API_KEY'],
            allowedEvidenceSchemaIds: [],
            minimumAssuranceRank: 0,
            requireMfa: false,
            allowDevelopmentProviders: false,
            requireProductionEligibleProvider: true,
            rejectPublicProviders: true,
            serviceOnly: false
          },
          confidentialityLevels: [{ levelId: 'PUBLIC', rank: 0, enabled: true }],
          integrityLevels: [{ levelId: 'LOW', rank: 0, enabled: true }]
        }]
      }));
    },
    transferIndexOwner: (request: unknown) => {
      calls.push({
        method: 'transferOwner',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    grantIndexAcl: (request: unknown) => {
      calls.push({
        method: 'grantAcl',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    revokeIndexAcl: (request: unknown) => {
      calls.push({
        method: 'revokeAcl',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    updateIndexConfidentiality: (request: unknown) => {
      calls.push({
        method: 'updateConfidentiality',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    updateIndexIntegrity: (request: unknown) => {
      calls.push({
        method: 'updateIntegrity',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    updateIndexLevelRegistries: (request: unknown) => {
      calls.push({
        method: 'updateLevels',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    updateIndexConflict: (request: unknown) => {
      calls.push({
        method: 'updateConflict',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    },
    updateIndexAcceptedAuthentication: (request: unknown) => {
      calls.push({
        method: 'updateAcceptedAuthentication',
        payload: request
      });
      return of(successResult(200, securityMutationBody()));
    }
  } as never;
}

function securityMutationBody() {
  return {
    status: 'SUCCESS' as const,
    affectedCount: 1
  };
}

function documentServerPermissionPolicyBody(
  domainId = 'domain-alpha',
  grants: readonly DocumentServerPermissionGrant[] = documentServerPermissionPolicyGrants()
): DocumentServerPermissionPolicyResponse {
  return {
    status: 'SUCCESS',
    domainId,
    enabled: true,
    generation: 3,
    policyFingerprint: 'sha256:document-server-policy-alpha',
    grantCount: grants.length,
    grants,
    requestId: 'req-document-policy',
    correlationId: 'corr-document-policy'
  };
}

function documentServerPermissionPolicyGrants(): readonly DocumentServerPermissionGrant[] {
  return [
    {
      principalType: 'SUBJECT',
      principalId: 'subject-1',
      enabled: true,
      permissions: ['DOCUMENT_READ_CURRENT', 'DOCUMENT_READ_METADATA']
    },
    {
      principalType: 'GROUP',
      principalId: 'group-1',
      enabled: true,
      permissions: ['DOCUMENT_LIST_VERSIONS']
    },
    {
      principalType: 'ROLE',
      principalId: 'role-1',
      enabled: true,
      permissions: ['DOCUMENT_STORE']
    }
  ];
}

function keyProviderInventoryBody(provider: KeyProviderSummary = keyProvider()): KeyProviderInventoryResponse {
  return {
    status: 'SUCCESS',
    providerCount: 1,
    providers: [provider]
  };
}

function keyProvider(): KeyProviderSummary {
  return {
    providerKind: 'ZEROECHO',
    referenceScheme: 'zeroecho',
    configured: true,
    generateSupported: true,
    importSupported: true,
    disableSupported: true,
    deleteSupported: true,
    metadataSupported: true,
    discoveryStatus: 'CONFIGURED'
  };
}

function keyInventoryBody(keyReferenceId = 'key-public-search'): KeyInventoryResponse {
  return {
    status: 'SUCCESS',
    keyCount: 1,
    keys: [keySummary(keyReferenceId)]
  };
}

function keySummary(keyReferenceId = 'key-public-search'): KeySummary {
  return {
    keyReferenceId,
    ownerSubjectId: 'subject-1',
    providerKind: 'ZEROECHO',
    algorithmId: 'AES-256',
    state: 'ACTIVE',
    usageReferences: ['idx-public_TERM_HASH_DERIVATION']
  };
}

function apiKeyInventoryBody(summary: ApiKeySummary = apiKeySummary()): ApiKeyInventoryResponse {
  return {
    status: 'SUCCESS',
    apiKeyCount: 1,
    apiKeys: [summary]
  };
}

function apiKeyIssueBody(summary: ApiKeySummary = apiKeySummary()): ApiKeyIssueResponse {
  return {
    status: 'SUCCESS',
    apiKey: summary,
    oneTimeSecret: apiKeyOneTimeSecret(),
    custody: 'DISPLAY_ONCE'
  };
}

function apiKeySummary(credentialId = 'api-key-11111111-1111-1111-1111-111111111111'): ApiKeySummary {
  return {
    credentialId,
    subjectId: 'subject-1',
    status: 'ACTIVE',
    notAfter: '2026-06-09T00:00:00Z'
  };
}

function apiKeyOneTimeSecret(): string {
  return 'api-key-11111111-1111-1111-1111-111111111111.ABCDEFGHIJKLMNOPQRSTUVWXYZabcdef0123456789_-';
}

function browserSessionInventoryBody(): BrowserSessionInventoryResponse {
  return {
    status: 'SUCCESS',
    reason: 'BROWSER_SESSION_INVENTORY_READ',
    sessionCount: 1,
    requestId: 'req-sessions',
    correlationId: 'corr-sessions',
    sessions: [{
      sessionId: 'bss-00112233445566778899aabbccddeeff',
      subjectId: 'subject-1',
      authenticationMethod: 'LOCAL_PASSWORD_MFA',
      providerId: 'local-password-mfa',
      issuedAt: '2026-06-18T12:00:00Z',
      expiresAt: '2026-06-19T12:00:00Z',
      state: 'ACTIVE'
    }]
  };
}

function browserSessionMutationBody(): BrowserSessionMutationResponse {
  return {
    status: 'SUCCESS',
    reason: 'BROWSER_SESSION_INVALIDATED',
    affectedCount: 1,
    requestId: 'req-session-mutation',
    correlationId: 'corr-session-mutation'
  };
}

function recoveryAdministrationBody(
  overrides: Partial<RecoveryAdministrationResponse> = {}
): RecoveryAdministrationResponse {
  return {
    status: 'SUCCESS',
    affectedCount: 1,
    contactPresent: true,
    activeRecovery: true,
    totpRebindRequired: true,
    expiresAt: '2026-06-18T12:15:00Z',
    ...overrides
  };
}

function recoveryIssueBody(): RecoveryIssueResponse {
  return {
    ...recoveryAdministrationBody(),
    recoverySecret: recoveryOneTimeSecret(),
    contactValue: 'operator@example.test'
  };
}

function recoveryOneTimeSecret(): string {
  return 'recovery-11111111-1111-1111-1111-111111111111';
}

function externalBindingInventoryBody(binding: ExternalBindingSummary = externalBinding()): ExternalBindingInventoryResponse {
  return {
    status: 'SUCCESS',
    bindings: [binding]
  };
}

function externalBinding(): ExternalBindingSummary {
  return {
    mappingId: 'mapping-1',
    providerId: 'trusted-proxy',
    subjectId: 'subject-1',
    enabled: true,
    bindingMode: 'DIRECT_SUBJECT',
    evidenceKindId: 'TRUSTED_PROXY_EXTERNAL',
    evidenceSchemaId: 'egothor.external.normalized.v1',
    evidenceFingerprint: fingerprint('a'),
    certificateFingerprintSummary: 'sha256:aaaa...bbbb',
    trustAnchorFingerprintSummary: 'sha256:cccc...dddd',
    verifiedAt: '2026-06-18T12:00:00Z',
    verifiedBy: 'system'
  };
}

function externalBindingMutationBody() {
  return {
    status: 'SUCCESS' as const,
    affectedCount: 1,
    binding: externalBinding()
  };
}

function externalEnrollmentBody(
  simulation?: ExternalEnrollmentSimulationSummary,
  policy: ExternalEnrollmentPolicySummary = externalPolicy(),
  enrollment: PendingExternalEnrollmentSummary = pendingExternalEnrollment()
): ExternalEnrollmentAdministrationResponse {
  return {
    status: 'SUCCESS',
    reason: 'EXTERNAL_IDENTITY_ADMINISTRATION_UPDATED',
    affectedCount: 1,
    policies: [policy],
    enrollments: [enrollment],
    ...(simulation ? { simulation } : {})
  };
}

function externalPolicy(policyId = 'policy-1'): ExternalEnrollmentPolicySummary {
  return {
    policyId,
    enabled: true,
    mode: 'PENDING_APPROVAL',
    providerId: 'trusted-proxy',
    providerKindId: 'TRUSTED_PROXY',
    evidenceKindId: 'TRUSTED_PROXY_EXTERNAL',
    evidenceSchemaId: 'egothor.external.normalized.v1',
    matchMode: 'ANY',
    claimNames: ['subject'],
    defaultClearanceLabel: 'PUBLIC',
    defaultClearanceRank: 0,
    defaultIntegrityLabel: 'ORDINARY',
    defaultIntegrityRank: 0,
    defaultCompartments: [],
    defaultGroupIds: [],
    defaultRoleIds: [],
    fallbackToPending: true,
    pendingTtlMinutes: 1440,
    createdAt: '2026-06-18T12:00:00Z',
    updatedAt: '2026-06-18T12:00:00Z',
    createdBy: 'system',
    updatedBy: 'system',
    policyFingerprint: fingerprint('b')
  };
}

function pendingExternalEnrollment(enrollmentId = 'enrollment-1'): PendingExternalEnrollmentSummary {
  return {
    enrollmentId,
    policyId: 'policy-1',
    state: 'PENDING',
    providerId: 'trusted-proxy',
    evidenceKindId: 'TRUSTED_PROXY_EXTERNAL',
    evidenceSchemaId: 'egothor.external.normalized.v1',
    externalSubjectHash: fingerprint('c'),
    evidenceFingerprint: fingerprint('d'),
    claimsDigest: fingerprint('e'),
    claimNames: ['subject'],
    createdAt: '2026-06-18T12:00:00Z',
    lastSeenAt: '2026-06-18T12:01:00Z',
    expiresAt: '2026-06-19T12:00:00Z',
    attemptCount: 1
  };
}

function externalEnrollmentSimulation(): ExternalEnrollmentSimulationSummary {
  return {
    decision: 'PENDING',
    reason: 'MANUAL_REVIEW_REQUIRED',
    policyId: 'policy-1',
    defaultClearanceLabel: 'PUBLIC',
    defaultClearanceRank: 0,
    defaultIntegrityLabel: 'ORDINARY',
    defaultIntegrityRank: 0,
    defaultCompartments: [],
    defaultGroupIds: [],
    defaultRoleIds: []
  };
}

function lifecycleResult(
  failure: RedactedError | undefined,
  body: IndexLifecycleMutationResponse
) {
  if (failure) {
    return of(errorResult(failure.statusCode ?? 0, failure));
  }
  return of(successResult(200, body));
}

function operationsResult<T>(
  failure: RedactedError | undefined,
  body: T
) {
  if (failure) {
    return of(errorResult(failure.statusCode ?? 0, failure));
  }
  return of(successResult(200, body));
}

function indexListBody(): IndexListResponse {
  return {
    indexes: [
      {
        indexId: 'public',
        state: 'OPEN',
        maySearch: true
      },
      {
        indexId: 'closed',
        state: 'CLOSED',
        maySearch: false,
        searchUnavailableReason: 'INDEX_NOT_OPEN'
      }
    ]
  };
}

function activeRequestListBody(): ActiveRequestListResponse {
  return {
    requestId: 'req-admin',
    correlationId: 'corr-admin',
    activeRequests: [
      {
        requestId: 'req-1',
        principalId: 'operator',
        authMechanism: 'LOCAL_PASSWORD_MFA',
        routeFamily: 'OPERATIONS',
        routeIdentifier: '/v1/operations/diagnostics/server',
        method: 'GET',
        startedAt: '2026-01-01T00:00:00Z',
        elapsedMs: 25,
        state: 'RUNNING',
        deadlineClass: 'BOUNDED'
      }
    ]
  };
}

function auditEventInventoryBody(): AuditEventInventoryResponse {
  return {
    status: 'SUCCESS',
    chainValid: true,
    chainDiagnostic: 'CHAIN_OK',
    eventCount: 1,
    totalEventCount: 3,
    limit: 1,
    offset: 0,
    hasNewer: false,
    hasOlder: true,
    events: [auditEventSummary()]
  };
}

function auditEventSummary(): AuditEventSummary {
  return {
    eventTime: '2026-06-18T12:00:00Z',
    eventType: 'SECURITY_ADMIN_CHANGE',
    requestId: 'req-audit',
    correlationId: 'corr-audit',
    actor: 'subject-redacted',
    outcome: 'SUCCESS',
    reasonCode: 'AUDIT_READ_COMPLETED',
    redactionProfile: 'SUMMARY'
  };
}

function sensitiveAuditEventInventory(markers: readonly string[]): AuditEventInventoryResponse {
  return {
    status: 'SUCCESS',
    chainValid: true,
    chainDiagnostic: markers[13] as string,
    eventCount: 1,
    totalEventCount: 1,
    limit: 1,
    offset: 0,
    hasNewer: false,
    hasOlder: false,
    events: [
      {
        eventTime: '2026-06-18T12:00:00Z',
        eventType: markers[0] as string,
        requestId: markers[1] as string,
        correlationId: markers[2] as string,
        actor: markers[3] as string,
        outcome: markers[4] as string,
        reasonCode: markers[5] as string,
        redactionProfile: markers[6] as string
      },
      {
        eventTime: '2026-06-18T12:01:00Z',
        eventType: markers[7] as string,
        requestId: markers[8] as string,
        correlationId: markers[9] as string,
        actor: markers[10] as string,
        outcome: markers[11] as string,
        reasonCode: markers[12] as string,
        redactionProfile: markers[14] as string
      }
    ]
  };
}

function lifecycleBody(status: IndexLifecycleMutationResponse['status'], state: string): IndexLifecycleMutationResponse {
  return {
    status,
    indexId: 'public',
    state
  };
}

function pipelineComponent(): PipelineComponentSummary {
  return {
    componentId: 'plain-text',
    kind: 'TOKENIZER',
    behaviorVersion: '1',
    allowedOptionIds: ['languageTag'],
    descriptorFingerprint: fingerprint('1'),
    deprecated: false,
    disabled: false,
    simulationPolicy: 'ALLOWED'
  };
}

function pipelineTemplate(detail = false): PipelineTemplateSummary {
  return {
    templateId: 'plain-text-default',
    displayName: 'Plain text default',
    description: 'Built-in code-free plain text pipeline.',
    version: 1,
    state: 'DRAFT',
    descriptorFingerprint: fingerprint('2'),
    analyzerId: fingerprint('3'),
    componentIds: ['plain-text'],
    usableForNewBinding: true,
    descriptor: detail
      ? {
          analyzerName: 'Plain text',
          tokenizerComponentId: 'plain-text',
          tokenFilterComponentIds: ['lowercase'],
          languageTag: 'und',
          caseFolding: 'LOWER',
          stemming: 'NONE'
        }
      : undefined
  };
}

function sensitivePipelineComponent(markers: readonly string[]): PipelineComponentSummary {
  return {
    componentId: markers[0] as string,
    kind: 'TOKENIZER',
    behaviorVersion: markers[1] as string,
    allowedOptionIds: markers.slice(2, 5),
    descriptorFingerprint: fingerprint('1'),
    deprecated: false,
    disabled: false,
    simulationPolicy: 'ALLOWED'
  };
}

function sensitivePipelineTemplate(markers: readonly string[], detail = false): PipelineTemplateSummary {
  return {
    templateId: markers[0] as string,
    displayName: markers[1] as string,
    description: markers[2] as string,
    version: 1,
    state: 'DRAFT',
    descriptorFingerprint: fingerprint('2'),
    analyzerId: fingerprint('3'),
    componentIds: markers.slice(3, 6),
    usableForNewBinding: true,
    descriptor: detail
      ? {
          analyzerName: markers[3] as string,
          tokenizerComponentId: markers[4] as string,
          tokenFilterComponentIds: markers.slice(5),
          languageTag: markers[6] as string,
          caseFolding: markers[7] as string,
          stemming: markers[8] as string
        }
      : undefined
  };
}

function sensitiveKeySummary(markers: readonly string[]): KeySummary {
  return {
    keyReferenceId: markers[2] as string,
    ownerSubjectId: markers[3] as string,
    providerKind: markers[4] as string,
    algorithmId: markers[5] as string,
    state: markers[6] as string,
    usageReferences: markers.slice(7)
  };
}

function pipelineSimulation(): PipelineSimulationResponse {
  return {
    status: 'SIMULATED',
    descriptorFingerprint: fingerprint('2'),
    tokenCount: 1,
    truncated: false,
    diagnosticCount: 1,
    tokens: [
      {
        token: 'sample',
        startOffset: 0,
        endOffset: 6,
        kind: 'TERM'
      }
    ],
    diagnostics: ['bounded']
  };
}

function keyAdministrationDomText(component: TestAdminConsole): string {
  const state = component.keyState;
  if (state.kind !== 'ready') {
    return '';
  }
  const lines = [
    'Key providers and inventory',
    ...state.providers.map((item: KeyProviderSummary) =>
      `${component.safeKeyDisplay(item.providerKind)} ${component.safeKeyDisplay(item.referenceScheme)} ${item.discoveryStatus}`),
    ...state.adminKeys.map((item: KeySummary) =>
      `${component.safeKeyDisplay(item.keyReferenceId)} ${component.safeKeyDisplay(item.ownerSubjectId ?? 'unassigned')} `
      + `${component.safeKeyDisplay(item.providerKind)} ${component.safeKeyDisplay(item.algorithmId)} `
      + `${component.safeKeyDisplay(item.state)} ${component.safeKeyDisplayList(item.usageReferences)}`),
    ...state.ownKeys.map((item: KeySummary) =>
      `${component.safeKeyDisplay(item.keyReferenceId)} ${component.safeKeyDisplay(item.ownerSubjectId ?? 'unassigned')} `
      + `${component.safeKeyDisplay(item.providerKind)} ${component.safeKeyDisplay(item.algorithmId)} `
      + `${component.safeKeyDisplay(item.state)} ${component.safeKeyDisplayList(item.usageReferences)}`)
  ];
  const selectedProvider = component.selectedKeyProvider();
  if (selectedProvider) {
    lines.push(component.safeKeyDisplay(selectedProvider.providerKind));
    lines.push(component.safeKeyDisplay(selectedProvider.referenceScheme));
  }
  const selectedKey = component.selectedKey();
  if (selectedKey) {
    lines.push(component.safeKeyDisplay(selectedKey.keyReferenceId));
    lines.push(component.safeKeyDisplay(selectedKey.ownerSubjectId ?? 'unassigned'));
    lines.push(component.safeKeyDisplay(selectedKey.providerKind));
    lines.push(component.safeKeyDisplay(selectedKey.algorithmId));
    lines.push(component.safeKeyDisplay(selectedKey.state));
    lines.push(component.safeKeyDisplayList(selectedKey.usageReferences));
  }
  return lines.join('\n');
}

function apiKeyLifecycleDomText(component: TestAdminConsole): string {
  const state = component.apiKeyState;
  if (state.kind !== 'ready') {
    return '';
  }
  const lines = [
    'API-key lifecycle',
    ...(state.apiKeys ?? []).map((item: ApiKeySummary) =>
      `${component.safeApiKeyDisplay(item.credentialId)} ${component.safeApiKeyDisplay(item.subjectId)} `
      + `${component.safeApiKeyDisplay(item.status)} ${component.safeApiKeyDisplay(item.notBefore ?? 'unbounded')} `
      + `${component.safeApiKeyDisplay(item.notAfter ?? 'unbounded')}`)
  ];
  const selected = component.selectedApiKey();
  if (selected) {
    lines.push(component.safeApiKeyDisplay(selected.credentialId));
    lines.push(component.safeApiKeyDisplay(selected.subjectId));
    lines.push(component.safeApiKeyDisplay(selected.status));
    lines.push(component.safeApiKeyDisplay(selected.notBefore ?? 'No activation bound'));
    lines.push(component.safeApiKeyDisplay(selected.notAfter ?? 'No expiration bound'));
  }
  if (state.issuedApiKey) {
    lines.push(component.safeApiKeyDisplay(state.issuedApiKey.credentialId));
    lines.push(state.oneTimeSecret ?? '');
    lines.push('This value is returned once for operator custody.');
  }
  return lines.join('\n');
}

function externalIdentityDomText(component: TestAdminConsole): string {
  const state = component.externalIdentityState;
  if (state.kind !== 'ready') {
    return '';
  }
  const lines = [
    'External identity bindings and enrollment',
    ...state.bindings.map((item: ExternalBindingSummary) =>
      `${component.safeExternalIdentityDisplay(item.mappingId)} `
      + `${component.safeExternalIdentityDisplay(item.subjectId)} `
      + `${component.safeExternalIdentityDisplay(item.providerId)} `
      + `${component.safeExternalIdentityDisplay(item.evidenceKindId)}`),
    ...state.policies.map((item: ExternalEnrollmentPolicySummary) =>
      `${component.safeExternalIdentityDisplay(item.policyId)} `
      + `${component.safeExternalIdentityDisplay(item.providerId)} `
      + `${component.safeExternalIdentityDisplay(item.evidenceKindId)} ${item.mode}`),
    ...state.enrollments.map((item: PendingExternalEnrollmentSummary) =>
      `${component.safeExternalIdentityDisplay(item.enrollmentId)} `
      + `${component.safeExternalIdentityDisplay(item.policyId)} `
      + `${component.safeExternalIdentityDisplay(item.providerId)} ${item.state}`)
  ];
  const selectedBinding = component.selectedExternalBinding();
  if (selectedBinding) {
    lines.push(component.safeExternalIdentityDisplay(selectedBinding.mappingId));
    lines.push(component.safeExternalIdentityDisplay(selectedBinding.subjectId));
    lines.push(component.safeExternalIdentityDisplay(selectedBinding.evidenceFingerprint));
  }
  const selectedPolicy = component.selectedExternalPolicy();
  if (selectedPolicy) {
    lines.push(component.safeExternalIdentityDisplay(selectedPolicy.policyId));
    lines.push(component.safeExternalIdentityDisplay(selectedPolicy.evidenceSchemaId));
  }
  const selectedEnrollment = component.selectedExternalEnrollment();
  if (selectedEnrollment) {
    lines.push(component.safeExternalIdentityDisplay(selectedEnrollment.enrollmentId));
    lines.push(component.safeExternalIdentityDisplay(selectedEnrollment.evidenceFingerprint));
    lines.push(component.safeExternalIdentityDisplay(selectedEnrollment.claimsDigest ?? 'not returned'));
  }
  if (state.simulation) {
    lines.push(state.simulation.decision);
    lines.push(component.safeExternalIdentityDisplay(state.simulation.reason));
    lines.push(component.safeExternalIdentityDisplay(state.simulation.policyId ?? 'not returned'));
  }
  return lines.join('\n');
}

function pipelineAdministrationDomText(component: TestAdminConsole): string {
  const state = component.pipelineState;
  if (state.kind !== 'ready') {
    return '';
  }
  const lines = [
    'Pipeline templates and bindings',
    ...state.components.map((item: PipelineComponentSummary) =>
      `${component.safePipelineDisplay(item.componentId)} `
      + `${component.safePipelineDisplay(item.behaviorVersion)} `
      + component.safePipelineDisplayList(item.allowedOptionIds)),
    ...state.templates.map((item: PipelineTemplateSummary) =>
      `${component.safePipelineDisplay(item.templateId)} `
      + `${component.safePipelineDisplay(item.displayName)} `
      + `${component.safePipelineDisplay(item.description)} `
      + component.safePipelineDisplayList(item.componentIds))
  ];
  if (state.selectedTemplate) {
    lines.push(component.safePipelineDisplay(state.selectedTemplate.templateId));
    lines.push(component.safePipelineDisplay(state.selectedTemplate.displayName));
    const descriptor = state.selectedTemplate.descriptor;
    if (descriptor) {
      lines.push(component.safePipelineDisplay(descriptor.analyzerName));
      lines.push(component.safePipelineDisplay(descriptor.tokenizerComponentId));
      lines.push(component.safePipelineDisplayList(descriptor.tokenFilterComponentIds));
      lines.push(component.safePipelineDisplay(descriptor.languageTag));
      lines.push(component.safePipelineDisplay(descriptor.caseFolding));
      lines.push(component.safePipelineDisplay(descriptor.stemming));
    }
  }
  return lines.join('\n');
}

function sensitivePipelineSimulation(markers: readonly string[]): PipelineSimulationResponse {
  return {
    status: 'SIMULATED',
    descriptorFingerprint: fingerprint('2'),
    tokenCount: markers.length,
    truncated: false,
    diagnosticCount: markers.length,
    tokens: markers.map((marker: string, index: number) => ({
      token: marker,
      startOffset: index,
      endOffset: index + 1,
      kind: 'TERM' as const
    })),
    diagnostics: markers
  };
}

function simulatedPipelineDomText(state: AdminPipelineState): string {
  if (state.kind !== 'ready') {
    return '';
  }
  const lines = [
    'Pipeline templates and bindings',
    ...state.components.map((component: PipelineComponentSummary) =>
      `${component.componentId} ${component.kind} ${component.behaviorVersion} ${component.simulationPolicy}`),
    ...state.templates.map((template: PipelineTemplateSummary) =>
      `${template.templateId} ${template.displayName} ${template.state} ${template.version}`),
    'Template creation and descriptor simulation are not implemented in this UI slice.'
  ];
  if (state.simulation) {
    lines.push('Simulation result');
    lines.push(`Tokens: ${state.simulation.tokenCount}.`);
    lines.push(`Diagnostics: ${state.simulation.diagnosticCount}.`);
    for (const token of state.simulation.tokens) {
      lines.push(`${token.kind} offsets ${token.startOffset}-${token.endOffset}`);
    }
    if (state.simulation.diagnosticCount > 0) {
      lines.push(`${state.simulation.diagnosticCount} diagnostic message(s) were returned.`);
    }
  }
  return lines.join('\n');
}

function simulatedAuditDomText(state: AdminAuditState, component: TestAdminConsole): string {
  if (state.kind !== 'ready') {
    return '';
  }
  const lines = [
    'Audit summaries',
    `Status: ${state.chainValid ? 'valid' : 'not valid'}.`,
    `Diagnostic: ${component.safeAuditDisplay(state.chainDiagnostic)}.`,
    `Events: ${state.eventCount}.`,
    'Raw audit payloads, JSONL records, exports, and filesystem chain state are not shown.'
  ];
  for (const event of state.events) {
    lines.push(component.safeAuditDisplay(event.eventTime));
    lines.push(component.safeAuditDisplay(event.eventType));
    lines.push(component.safeAuditDisplay(event.outcome));
    lines.push(component.safeAuditDisplay(event.reasonCode));
    lines.push(component.safeAuditDisplay(event.requestId));
    lines.push(component.safeAuditDisplay(event.correlationId));
    lines.push(component.safeAuditDisplay(event.actor));
    lines.push(component.safeAuditDisplay(event.redactionProfile));
  }
  return lines.join('\n');
}

function operationalResultBody(action: string): OperationalResult {
  return {
    action,
    status: 'OK',
    reason: 'Completed',
    readiness: 'READY',
    targetId: 'public',
    components: [
      {
        component: 'catalog',
        state: 'OK',
        reason: 'Checked',
        count: 1
      }
    ],
    warnings: []
  };
}

function fingerprint(seed: string): string {
  return `sha256:${seed.repeat(64)}`;
}

function navigationItemById(id: string): AdminConsoleNavigationItem {
  const item = adminConsoleNavigationGroups
    .flatMap((group) => group.items)
    .find((candidate) => candidate.id === id);
  assert.notEqual(item, undefined);
  return item as AdminConsoleNavigationItem;
}

function sensitiveOperationalResult(
  action: string,
  reason: string,
  warnings: readonly string[]
): OperationalResult {
  return {
    action,
    status: 'OK',
    reason,
    readiness: 'READY',
    targetId: 'server',
    components: [
      {
        component: 'transport',
        state: 'OK',
        reason,
        count: 1
      }
    ],
    warnings
  };
}

function simulatedOperationsDomText(state: AdminOperationsState): string {
  if (state.kind !== 'ready') {
    return '';
  }
  const lines = [
    'Liveness',
    `Status: ${state.liveness.status}.`,
    `Readiness: ${state.liveness.readiness}.`,
    'Liveness summary is available.',
    'Readiness',
    `Status: ${state.readiness.status}.`,
    `Readiness: ${state.readiness.readiness}.`,
    'Readiness summary is available.',
    'Server diagnostics',
    `Status: ${state.diagnostics.status}.`,
    `Readiness: ${state.diagnostics.readiness}.`,
    'Server diagnostics summary is available.',
    'Diagnostics components'
  ];
  for (const component of state.diagnostics.components) {
    lines.push(`${component.component}: ${component.state}; reported item count ${component.count}`);
  }
  if (state.diagnostics.warnings.length > 0) {
    lines.push(`${state.diagnostics.warnings.length} diagnostic warning(s) were returned.`);
  }
  return lines.join('\n');
}

function hasBrowserStorageCredentials(): boolean {
  const browserGlobal = globalThis as typeof globalThis & {
    readonly localStorage?: Storage;
    readonly sessionStorage?: Storage;
  };
  return storageHasSensitiveEntry(browserGlobal.localStorage)
      || storageHasSensitiveEntry(browserGlobal.sessionStorage);
}

function storageHasSensitiveEntry(storage: Storage | undefined): boolean {
  if (!storage) {
    return false;
  }
  const names = ['token', 'session', 'password', 'totp', 'credential', 'recovery'];
  for (let index = 0; index < storage.length; index += 1) {
    const key = storage.key(index);
    if (key && names.some((name) => key.toLowerCase().includes(name))) {
      return true;
    }
  }
  return false;
}

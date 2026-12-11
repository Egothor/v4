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
import { ApiResult, errorResult, parseUnknownHttpError, successResult } from '../../core/errors/redacted-error';
import type {
  ActiveRequestCancellationRequest as GeneratedActiveRequestCancellationRequest,
  ActiveRequestCancellationResponse as GeneratedActiveRequestCancellationResponse,
  ActiveRequestList as GeneratedActiveRequestListResponse,
  ActiveRequestSnapshot as GeneratedActiveRequestSummary,
  BrowserSessionInventoryResponse as GeneratedBrowserSessionInventoryResponse,
  BrowserSessionInvalidateRequest as GeneratedBrowserSessionInvalidateRequest,
  BrowserSessionMutationResponse as GeneratedBrowserSessionMutationResponse,
  BrowserSessionSummary as GeneratedBrowserSessionSummary,
  BrowserSubjectSessionInvalidateRequest as GeneratedBrowserSubjectSessionInvalidateRequest
} from '../../generated/egothor-contract';

export interface OperationalComponent {
  readonly component: string;
  readonly state: string;
  readonly reason: string;
  readonly count: number;
}

export interface OperationalResult {
  readonly action: string;
  readonly status: string;
  readonly reason: string;
  readonly readiness: string;
  readonly targetId: string;
  readonly components: readonly OperationalComponent[];
  readonly warnings: readonly string[];
}

export type ActiveRequestSummary = GeneratedActiveRequestSummary;
export type ActiveRequestListResponse = GeneratedActiveRequestListResponse;
export type ActiveRequestCancellationRequest = GeneratedActiveRequestCancellationRequest;
export type ActiveRequestCancellationResponse = GeneratedActiveRequestCancellationResponse;
export type BrowserSessionSummary = GeneratedBrowserSessionSummary;
export type BrowserSessionInventoryResponse = GeneratedBrowserSessionInventoryResponse;
export type BrowserSessionInvalidateRequest = GeneratedBrowserSessionInvalidateRequest;
export type BrowserSubjectSessionInvalidateRequest = GeneratedBrowserSubjectSessionInvalidateRequest;
export type BrowserSessionMutationResponse = GeneratedBrowserSessionMutationResponse;

export interface AuditEventSummary {
  readonly eventTime: string;
  readonly eventType: string;
  readonly requestId: string;
  readonly correlationId: string;
  readonly actor: string;
  readonly outcome: string;
  readonly reasonCode: string;
  readonly redactionProfile: string;
}

export interface AuditEventInventoryResponse {
  readonly status: 'SUCCESS';
  readonly chainValid: boolean;
  readonly chainDiagnostic: string;
  readonly eventCount: number;
  readonly totalEventCount: number;
  readonly limit: number;
  readonly offset: number;
  readonly hasNewer: boolean;
  readonly hasOlder: boolean;
  readonly events: readonly AuditEventSummary[];
}

export interface KeyProviderSummary {
  readonly providerKind: string;
  readonly referenceScheme: string;
  readonly configured: boolean;
  readonly generateSupported: boolean;
  readonly importSupported: boolean;
  readonly disableSupported: boolean;
  readonly deleteSupported: boolean;
  readonly metadataSupported: boolean;
  readonly discoveryStatus: 'CONFIGURED' | 'CONFIGURED_UNSUPPORTED' | 'UNCONFIGURED';
}

export interface KeyProviderInventoryResponse {
  readonly status: 'SUCCESS';
  readonly providerCount: number;
  readonly providers: readonly KeyProviderSummary[];
}

export interface KeySummary {
  readonly keyReferenceId: string;
  readonly ownerSubjectId?: string;
  readonly providerKind: string;
  readonly algorithmId: string;
  readonly state: string;
  readonly usageReferences: readonly string[];
}

export interface KeyInventoryResponse {
  readonly status: 'SUCCESS';
  readonly keyCount: number;
  readonly keys: readonly KeySummary[];
}

export interface KeyGenerateRequest {
  readonly ownerSubjectId: string;
  readonly keyReferenceId: string;
  readonly providerKind: string;
  readonly algorithmId: string;
}

export interface KeyMonitoredImportRequest extends KeyGenerateRequest {
  readonly filename: string;
}

export interface KeyAssignmentRequest {
  readonly keyReferenceId: string;
  readonly ownerSubjectId: string;
}

export interface KeyReferenceRequest {
  readonly keyReferenceId: string;
}

export type ApiKeyLifecycleStatus = 'ACTIVE' | 'DISABLED' | 'NOT_ACTIVE' | 'EXPIRED';

export interface ApiKeySummary {
  readonly credentialId: string;
  readonly subjectId: string;
  readonly status: ApiKeyLifecycleStatus;
  readonly notBefore?: string;
  readonly notAfter?: string;
}

export interface ApiKeyInventoryResponse {
  readonly status: 'SUCCESS';
  readonly apiKeyCount: number;
  readonly apiKeys: readonly ApiKeySummary[];
}

export interface ApiKeyIssueRequest {
  readonly subjectId: string;
  readonly verificationSecretRef: string;
  readonly notBefore?: string;
  readonly notAfter?: string;
}

export interface ApiKeyDisableRequest {
  readonly credentialId: string;
}

export interface ExternalBindingSummary {
  readonly mappingId: string;
  readonly providerId: string;
  readonly subjectId: string;
  readonly enabled: boolean;
  readonly bindingMode: string;
  readonly evidenceKindId: string;
  readonly evidenceSchemaId: string;
  readonly evidenceFingerprint: string;
  readonly certificateFingerprintSummary?: string;
  readonly trustAnchorFingerprintSummary?: string;
  readonly verifiedAt: string;
  readonly verifiedBy: string;
  readonly expiresAt?: string;
}

export interface ExternalBindingInventoryResponse {
  readonly status: 'SUCCESS';
  readonly bindings: readonly ExternalBindingSummary[];
}

export interface ExternalBindingMutationResponse {
  readonly status: 'SUCCESS';
  readonly affectedCount: number;
  readonly binding?: ExternalBindingSummary;
}

export interface ExternalBindingEvidenceFields {
  readonly providerId: string;
  readonly certificateFingerprintSha256?: string;
  readonly evidenceKindId?: string;
  readonly evidenceSchemaId?: string;
  readonly issuer?: string;
  readonly audience?: string;
  readonly stableExternalSubjectId?: string;
  readonly verificationComponentId?: string;
  readonly proofFingerprint?: string;
  readonly observedAt?: string;
  readonly expiresAt?: string;
  readonly challengeOrNonceStatus?: string;
  readonly trustAnchorFingerprintSummary?: string;
  readonly certificateFingerprintSummary?: string;
  readonly claimsDigest?: string;
}

export interface ExternalBindingRequest extends ExternalBindingEvidenceFields {
  readonly subjectId: string;
}

export interface ExternalBindingUpdateRequest extends ExternalBindingRequest {
  readonly mappingId: string;
}

export interface ExternalBindingTargetRequest {
  readonly mappingId: string;
}

export type ExternalEnrollmentPolicyMode =
  | 'DISABLED'
  | 'PENDING_APPROVAL'
  | 'AUTO_CREATE_LOW'
  | 'AUTO_BIND_EXISTING_LOW';

export type ExternalEnrollmentMatchMode = 'ANY' | 'EXACT_SUBJECT_HASH';

export interface ExternalEnrollmentPolicyRequest {
  readonly policyId: string;
  readonly enabled?: boolean;
  readonly mode: ExternalEnrollmentPolicyMode;
  readonly providerId: string;
  readonly providerKindId: string;
  readonly evidenceKindId?: string;
  readonly evidenceSchemaId?: string;
  readonly issuer?: string;
  readonly audience?: string;
  readonly verificationComponentId?: string;
  readonly trustAnchorFingerprintSummary?: string;
  readonly certificateFingerprintSummary?: string;
  readonly matchMode?: ExternalEnrollmentMatchMode;
  readonly externalSubjectHash?: string;
  readonly claimNames?: readonly string[];
  readonly defaultSecurityDomainId?: string;
  readonly defaultClearanceLabel?: string;
  readonly defaultClearanceRank?: number;
  readonly defaultIntegrityLabel?: string;
  readonly defaultIntegrityRank?: number;
  readonly defaultCompartments?: readonly string[];
  readonly defaultGroupIds?: readonly string[];
  readonly defaultRoleIds?: readonly string[];
  readonly targetSubjectId?: string;
  readonly fallbackToPending?: boolean;
  readonly pendingTtlMinutes?: number;
}

export interface ExternalEnrollmentPolicyTargetRequest {
  readonly policyId: string;
}

export interface ExternalEnrollmentDecisionRequest {
  readonly enrollmentId: string;
  readonly subjectId?: string;
}

export interface ExternalEnrollmentPolicySummary {
  readonly policyId: string;
  readonly enabled: boolean;
  readonly mode: ExternalEnrollmentPolicyMode;
  readonly providerId: string;
  readonly providerKindId: string;
  readonly evidenceKindId: string;
  readonly evidenceSchemaId: string;
  readonly matchMode: ExternalEnrollmentMatchMode;
  readonly externalSubjectHash?: string;
  readonly claimNames: readonly string[];
  readonly defaultClearanceLabel: string;
  readonly defaultClearanceRank: number;
  readonly defaultIntegrityLabel: string;
  readonly defaultIntegrityRank: number;
  readonly defaultCompartments: readonly string[];
  readonly defaultGroupIds: readonly string[];
  readonly defaultRoleIds: readonly string[];
  readonly targetSubjectId?: string;
  readonly fallbackToPending: boolean;
  readonly pendingTtlMinutes: number;
  readonly createdAt?: string;
  readonly updatedAt?: string;
  readonly createdBy?: string;
  readonly updatedBy?: string;
  readonly policyFingerprint: string;
}

export type PendingExternalEnrollmentState = 'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED';

export interface PendingExternalEnrollmentSummary {
  readonly enrollmentId: string;
  readonly policyId: string;
  readonly state: PendingExternalEnrollmentState;
  readonly providerId: string;
  readonly evidenceKindId: string;
  readonly evidenceSchemaId: string;
  readonly externalSubjectHash: string;
  readonly evidenceFingerprint: string;
  readonly claimsDigest?: string;
  readonly claimNames: readonly string[];
  readonly createdAt: string;
  readonly lastSeenAt: string;
  readonly expiresAt: string;
  readonly attemptCount: number;
  readonly decidedAt?: string;
  readonly decidedBy?: string;
  readonly decisionReason?: string;
}

export type ExternalEnrollmentSimulationDecision = 'DENY' | 'PENDING' | 'AUTO_CREATE_LOW' | 'AUTO_BIND_EXISTING_LOW';

export interface ExternalEnrollmentSimulationSummary {
  readonly decision: ExternalEnrollmentSimulationDecision;
  readonly reason: string;
  readonly policyId?: string;
  readonly targetSubjectId?: string;
  readonly defaultClearanceLabel?: string;
  readonly defaultClearanceRank: number;
  readonly defaultIntegrityLabel?: string;
  readonly defaultIntegrityRank: number;
  readonly defaultCompartments: readonly string[];
  readonly defaultGroupIds: readonly string[];
  readonly defaultRoleIds: readonly string[];
}

export interface ExternalEnrollmentAdministrationResponse {
  readonly status: 'SUCCESS';
  readonly reason: string;
  readonly affectedCount: number;
  readonly policies: readonly ExternalEnrollmentPolicySummary[];
  readonly enrollments: readonly PendingExternalEnrollmentSummary[];
  readonly simulation?: ExternalEnrollmentSimulationSummary;
}

export interface ApiKeyIssueResponse {
  readonly status: 'SUCCESS';
  readonly apiKey: ApiKeySummary;
  readonly oneTimeSecret: string;
  readonly custody: 'DISPLAY_ONCE';
}

export type PipelineComponentKind = 'TOKENIZER' | 'CHAR_FILTER' | 'TOKEN_FILTER' | 'NORMALIZER';

export type PipelineSimulationPolicy = 'ALLOWED' | 'PROHIBITED';

export interface PipelineComponentSummary {
  readonly componentId: string;
  readonly kind: PipelineComponentKind;
  readonly behaviorVersion: string;
  readonly allowedOptionIds: readonly string[];
  readonly descriptorFingerprint: string;
  readonly deprecated: boolean;
  readonly disabled: boolean;
  readonly simulationPolicy: PipelineSimulationPolicy;
}

export interface PipelineComponentInventoryResponse {
  readonly status: 'SUCCESS';
  readonly components: readonly PipelineComponentSummary[];
}

export interface PipelineDescriptorSummary {
  readonly analyzerName: string;
  readonly tokenizerComponentId: string;
  readonly tokenFilterComponentIds: readonly string[];
  readonly languageTag: string;
  readonly caseFolding: string;
  readonly stemming: string;
}

export type PipelineTemplateState = 'DRAFT' | 'ACTIVE' | 'DEPRECATED' | 'DISABLED';

/** Bounded metadata for one version of a stored pipeline template. */
export interface PipelineTemplateSummary {
  readonly templateId: string;
  readonly displayName: string;
  /** Operator-supplied description, or an empty string when the creator omitted it. */
  readonly description: string;
  readonly version: number;
  readonly state: PipelineTemplateState;
  readonly descriptorFingerprint: string;
  readonly analyzerId: string;
  readonly componentIds: readonly string[];
  readonly usableForNewBinding: boolean;
  readonly descriptor?: PipelineDescriptorSummary;
}

export interface PipelineTemplateInventoryResponse {
  readonly status: 'SUCCESS';
  readonly templates: readonly PipelineTemplateSummary[];
}

export interface PipelineTemplateDetailResponse {
  readonly template: PipelineTemplateSummary;
}

export interface PipelineTemplateStateRequest {
  readonly templateId: string;
  readonly version: number;
}

export interface PipelineTemplateMutationResponse {
  readonly status: 'CREATED' | 'UPDATED';
  readonly template: PipelineTemplateSummary;
}

export interface PipelineTemplateBindRequest {
  readonly templateId: string;
  readonly version: number;
  readonly descriptorFingerprint: string;
}

export interface PipelineTemplateBindResponse {
  readonly status: 'BOUND_PIPELINE';
  readonly indexId: string;
  readonly state: string;
}

export interface PipelineSimulationRequest {
  readonly input: string;
}

export interface PipelineTokenPreview {
  readonly token: string;
  readonly startOffset: number;
  readonly endOffset: number;
  readonly kind: 'TERM';
}

export interface PipelineSimulationResponse {
  readonly status: 'SIMULATED';
  readonly descriptorFingerprint: string;
  readonly tokenCount: number;
  readonly truncated: boolean;
  readonly diagnosticCount: number;
  readonly tokens: readonly PipelineTokenPreview[];
  readonly diagnostics: readonly string[];
}

export interface PipelineComponentSimulationPolicyRequest {
  readonly componentId: string;
  readonly simulationPolicy: PipelineSimulationPolicy;
}

export interface PipelineComponentPolicyResponse {
  readonly status: 'UPDATED';
  readonly component: PipelineComponentSummary;
}

export type SessionStatusState = 'ANONYMOUS' | 'AUTHENTICATED' | 'UNAVAILABLE';

export type AuthenticationMethodFamily =
  | 'API_KEY'
  | 'TRUSTED_PROXY_MTLS'
  | 'LOCAL_PASSWORD_MFA'
  | 'EXTERNAL_OIDC'
  | 'EXTERNAL_SAML'
  | 'DEVELOPMENT_TRUSTED'
  | 'UNKNOWN';

export interface SessionSubjectSummary {
  readonly subjectId: string;
}

export interface AdminCapabilities {
  readonly adminConsole: boolean;
  readonly metaIndexAdministration?: boolean;
  readonly indexLifecycle: boolean;
  readonly securityAdministration: boolean;
  readonly accessPolicyAdministration: boolean;
  readonly operationsAdministration: boolean;
  readonly keyProviderAdministration: boolean;
  readonly pipelineAdministration: boolean;
  readonly auditRead: boolean;
}

export const emptyAdminCapabilities: AdminCapabilities = {
  adminConsole: false,
  metaIndexAdministration: false,
  indexLifecycle: false,
  securityAdministration: false,
  accessPolicyAdministration: false,
  operationsAdministration: false,
  keyProviderAdministration: false,
  pipelineAdministration: false,
  auditRead: false
};

export interface SessionStatusResponse {
  readonly state: SessionStatusState;
  readonly requestId: string;
  readonly correlationId: string;
  readonly subject?: SessionSubjectSummary;
  readonly authenticationMethodFamily?: AuthenticationMethodFamily;
  readonly mfaSatisfied?: boolean;
  readonly expiresAt?: string;
  readonly adminCapabilities?: AdminCapabilities;
}

export type SearchUnavailableReason =
  | 'INDEX_NOT_OPEN'
  | 'SEARCH_NOT_AVAILABLE';

export interface VisibleIndexSummary {
  readonly indexId: string;
  readonly state: string;
  readonly maySearch: boolean;
  readonly searchUnavailableReason?: SearchUnavailableReason;
}

export interface IndexListResponse {
  readonly indexes: readonly VisibleIndexSummary[];
}

export type IndexCreatePreset = 'STANDARD_PLAIN_TEXT_V1';

export interface IndexCreateRequest {
  readonly indexId: string;
  readonly displayName: string;
  readonly ownerSubjectId: string;
  readonly preset: IndexCreatePreset;
}

export interface IndexAutoStartRequest {
  readonly autoStart: boolean;
}

export type IndexLifecycleMutationStatus =
  | 'CREATED'
  | 'OPENED'
  | 'CLOSED'
  | 'AUTOSTART_ENABLED'
  | 'AUTOSTART_DISABLED';

export interface IndexLifecycleMutationResponse {
  readonly status: IndexLifecycleMutationStatus;
  readonly indexId: string;
  readonly state: string;
}

export interface SecurityMutationResponse {
  readonly status: 'SUCCESS';
  readonly affectedCount: number;
}

export interface RecoveryContactUpdateRequest {
  readonly subjectId: string;
  readonly contactValue?: string;
  readonly clearContact?: boolean;
}

export interface RecoveryIssueRequest {
  readonly subjectId: string;
  readonly validityMinutes?: number;
  readonly requireTotpRebind?: boolean;
}

export interface RecoveryAdministrationResponse {
  readonly status: 'SUCCESS';
  readonly affectedCount: number;
  readonly contactPresent: boolean;
  readonly activeRecovery: boolean;
  readonly totpRebindRequired: boolean;
  readonly expiresAt?: string;
}

export interface RecoveryIssueResponse extends RecoveryAdministrationResponse {
  readonly recoverySecret: string;
  readonly contactValue: string;
}

export interface SubjectCreateRequest {
  readonly subjectId: string;
  readonly displayName?: string;
  readonly description?: string;
  readonly securityDomainId?: string;
  readonly maxClearanceLabel?: string;
  readonly maxClearanceRank?: number;
  readonly compartments?: readonly string[];
  readonly integrityLabel?: string;
  readonly integrityRank?: number;
}

export interface SubjectTargetRequest {
  readonly subjectId: string;
}

export interface SubjectSecurityUpdateRequest {
  readonly subjectId: string;
  readonly maxClearanceLabel: string;
  readonly maxClearanceRank: number;
  readonly compartments: readonly string[];
  readonly integrityLabel: string;
  readonly integrityRank: number;
}

export interface SubjectSummary {
  readonly subjectId: string;
  readonly enabled: boolean;
  readonly displayName: string;
  readonly securityDomainId: string;
  readonly maxClearanceLabel: string;
  readonly maxClearanceRank: number;
  readonly compartments: readonly string[];
  readonly integrityLabel: string;
  readonly integrityRank: number;
  readonly roleIds: readonly string[];
  readonly groupIds: readonly string[];
}

export interface SubjectInventoryResponse {
  readonly status: 'SUCCESS';
  readonly subjects: readonly SubjectSummary[];
}

export interface GroupCreateRequest {
  readonly groupId: string;
  readonly displayName?: string;
  readonly description?: string;
}

export interface GroupTargetRequest {
  readonly groupId: string;
}

export interface GroupMembershipRequest {
  readonly subjectId: string;
  readonly groupId: string;
}

export interface GroupSummary {
  readonly groupId: string;
  readonly enabled: boolean;
  readonly displayName: string;
  readonly memberSubjectIds: readonly string[];
}

export interface GroupInventoryResponse {
  readonly status: 'SUCCESS';
  readonly groups: readonly GroupSummary[];
}

export interface RoleCreateRequest {
  readonly roleId: string;
  readonly permissions: readonly string[];
}

export interface RoleTargetRequest {
  readonly roleId: string;
}

export interface RolePermissionsRequest {
  readonly roleId: string;
  readonly permissions: readonly string[];
}

export interface RoleAssignmentRequest {
  readonly subjectId: string;
  readonly roleId: string;
}

export interface RoleSummary {
  readonly roleId: string;
  readonly enabled: boolean;
  readonly displayName: string;
  readonly permissions: readonly string[];
}

export interface RoleInventoryResponse {
  readonly status: 'SUCCESS';
  readonly roles: readonly RoleSummary[];
}

export interface PermissionCatalogResponse {
  readonly status: 'SUCCESS';
  readonly permissions: readonly string[];
}

export const documentServerPermissionNames = [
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
] as const;

export type DocumentServerPermissionName = typeof documentServerPermissionNames[number];

export type DocumentServerPermissionPrincipalType = 'SUBJECT' | 'GROUP' | 'ROLE';

export interface DocumentServerPermissionGrant {
  readonly principalType: DocumentServerPermissionPrincipalType;
  readonly principalId: string;
  readonly enabled?: boolean;
  readonly permissions: readonly DocumentServerPermissionName[];
}

export interface DocumentServerPermissionPolicyRequest {
  readonly domainId?: string;
  readonly enabled?: boolean;
  readonly grants: readonly DocumentServerPermissionGrant[];
}

export interface DocumentServerPermissionPolicyResponse {
  readonly status: 'SUCCESS';
  readonly domainId: string;
  readonly enabled: boolean;
  readonly generation: number;
  readonly policyFingerprint: string;
  readonly grantCount: number;
  readonly grants: readonly DocumentServerPermissionGrant[];
  readonly requestId: string;
  readonly correlationId: string;
}

export interface SessionAssurancePolicyRequest {
  readonly policyId: string;
  readonly enabled?: boolean;
  readonly authenticationMethods: readonly string[];
  readonly providerIds?: readonly string[];
  readonly maxClearanceLabel: string;
  readonly maxClearanceRank: number;
  readonly allowedCompartments: readonly string[];
}

export type IndexAclPrincipalKind = 'SUBJECT' | 'GROUP' | 'ROLE';

export interface IndexOwnerTransferRequest {
  readonly indexId: string;
  readonly ownerSubjectId: string;
}

export interface IndexAclMutationRequest {
  readonly indexId: string;
  readonly principalKind: IndexAclPrincipalKind;
  readonly principalId: string;
  readonly permission: string;
}

export type IndexConfidentialityReadRule = 'NO_READ_UP' | 'SAME_LEVEL_READ' | 'READ_DISABLED';
export type IndexConfidentialityWriteRule = 'NO_WRITE_DOWN' | 'SAME_LEVEL_WRITE' | 'TRUSTED_WRITE_ONLY' | 'WRITE_DISABLED';
export type IndexConfidentialityCompartmentRule = 'REQUIRE_ALL' | 'IGNORE';
export type IndexIntegrityReadRule = 'NO_READ_DOWN' | 'SAME_LEVEL_READ' | 'READ_UNRESTRICTED';
export type IndexIntegrityWriteRule = 'NO_WRITE_UP' | 'SAME_LEVEL_WRITE' | 'TRUSTED_WRITE_ONLY' | 'WRITE_DISABLED';

export interface IndexConfidentialityPolicyRequest {
  readonly enabled?: boolean;
  readonly readRule?: IndexConfidentialityReadRule;
  readonly writeRule?: IndexConfidentialityWriteRule;
  readonly compartmentRule?: IndexConfidentialityCompartmentRule;
  readonly classificationLabel?: string;
  readonly classificationRank?: number;
  readonly compartments?: readonly string[];
}

export interface IndexConfidentialityRequest {
  readonly indexId: string;
  readonly classificationLevel: string;
  readonly classificationRank: number;
  readonly compartments: readonly string[];
  readonly policy?: IndexConfidentialityPolicyRequest;
}

export interface IndexIntegrityPolicyRequest {
  readonly enabled?: boolean;
  readonly readRule?: IndexIntegrityReadRule;
  readonly writeRule?: IndexIntegrityWriteRule;
  readonly integrityLabel?: string;
  readonly integrityRank?: number;
  readonly trustedIngestRequired?: boolean;
  readonly allowedIngestProfiles?: readonly string[];
}

export interface IndexIntegrityRequest {
  readonly indexId: string;
  readonly integrityLevel: string;
  readonly integrityRank: number;
  readonly trustedIngestRequired?: boolean;
  readonly allowedIngestProfiles?: readonly string[];
  readonly policy?: IndexIntegrityPolicyRequest;
}

export interface AuthorizationLevelSummary {
  readonly levelId: string;
  readonly rank: number;
  readonly enabled: boolean;
}

export interface IndexLevelRegistryRequest {
  readonly indexId: string;
  readonly confidentialityLevels: readonly AuthorizationLevelSummary[];
  readonly integrityLevels: readonly AuthorizationLevelSummary[];
}

export interface IndexConflictPolicyRequest {
  readonly enabled?: boolean;
  readonly conflictClass?: string;
  readonly conflictGroup?: string;
}

export interface IndexConflictRequest {
  readonly indexId: string;
  readonly conflictClass: string;
  readonly conflictGroup: string;
  readonly policy?: IndexConflictPolicyRequest;
}

export interface IndexAcceptedAuthenticationRequest {
  readonly indexId: string;
  readonly allowedProviderIds?: readonly string[];
  readonly allowedProviderKindIds?: readonly string[];
  readonly allowedAuthenticationMethods?: readonly string[];
  readonly allowedEvidenceSchemaIds?: readonly string[];
  readonly minimumAssuranceRank?: number;
  readonly requireMfa?: boolean;
  readonly allowDevelopmentProviders?: boolean;
  readonly requireProductionEligibleProvider?: boolean;
  readonly rejectPublicProviders?: boolean;
  readonly serviceOnly?: boolean;
}

export interface IndexAclSummary {
  readonly principalKind: string;
  readonly principalId: string;
  readonly permissions: readonly string[];
  readonly enabled: boolean;
}

export interface IndexConfidentialitySummary {
  readonly classificationLevel: string;
  readonly classificationRank: number;
  readonly compartments: readonly string[];
  readonly policyEnabled: boolean;
  readonly readRule: string;
  readonly writeRule: string;
  readonly compartmentRule: string;
}

export interface IndexIntegritySummary {
  readonly integrityLevel: string;
  readonly integrityRank: number;
  readonly trustedIngestRequired: boolean;
  readonly allowedIngestProfiles: readonly string[];
  readonly policyEnabled: boolean;
  readonly readRule: string;
  readonly writeRule: string;
}

export interface IndexConflictSummary {
  readonly conflictClass: string;
  readonly conflictGroup: string;
  readonly policyEnabled: boolean;
}

export interface IndexAcceptedAuthenticationSummary {
  readonly allowedProviderIds: readonly string[];
  readonly allowedProviderKindIds: readonly string[];
  readonly allowedAuthenticationMethods: readonly string[];
  readonly allowedEvidenceSchemaIds: readonly string[];
  readonly minimumAssuranceRank: number;
  readonly requireMfa: boolean;
  readonly allowDevelopmentProviders: boolean;
  readonly requireProductionEligibleProvider: boolean;
  readonly rejectPublicProviders: boolean;
  readonly serviceOnly: boolean;
}

export interface IndexSecuritySummary {
  readonly indexId: string;
  readonly ownerSubjectId: string;
  readonly state: string;
  readonly aclEntries: readonly IndexAclSummary[];
  readonly confidentiality: IndexConfidentialitySummary;
  readonly integrity: IndexIntegritySummary;
  readonly conflict: IndexConflictSummary;
  readonly acceptedAuthentication: IndexAcceptedAuthenticationSummary;
  readonly confidentialityLevels: readonly AuthorizationLevelSummary[];
  readonly integrityLevels: readonly AuthorizationLevelSummary[];
}

export interface IndexSecurityInventoryResponse {
  readonly status: 'SUCCESS';
  readonly indexes: readonly IndexSecuritySummary[];
}

export interface LocalLoginRequest {
  readonly username: string;
  readonly password: string;
  readonly totpCode: string;
}

export interface LogoutResponse {
  readonly status: 'LOGGED_OUT';
  readonly requestId: string;
  readonly correlationId: string;
}

export interface RecoveryRequestInitiationRequest {
  readonly username: string;
}

export interface RecoveryRequestInitiationResponse {
  readonly status: 'ACCEPTED';
  readonly requestId: string;
  readonly correlationId: string;
}

export interface RecoveryConfirmRequest {
  readonly username: string;
  readonly recoverySecret: string;
}

export interface RecoveryConfirmResponse {
  readonly status: 'CONFIRMED';
  readonly passwordRecoveryToken: string;
  readonly totpRecoveryToken?: string;
  readonly expiresAt: string;
  readonly totpRequired: boolean;
}

export interface RecoveryPasswordCompleteRequest {
  readonly passwordRecoveryToken: string;
  readonly newPassword: string;
}

export interface RecoveryTotpCompleteRequest {
  readonly totpRecoveryToken: string;
}

export type RecoveryCompletionStatus = 'PASSWORD_RESET' | 'TOTP_REBOUND';

export interface RecoveryCompletionResponse {
  readonly status: RecoveryCompletionStatus;
  readonly totpPendingRebind: boolean;
  readonly totpProvisioningSecret?: string;
  readonly totpSecretRef?: string;
}

export type AuthTotpCapability = 'REQUIRED' | 'OPTIONAL' | 'SUPPORTED' | 'DISABLED';

export interface AuthLocalLoginCapability {
  readonly enabled: boolean;
  readonly usernamePassword: boolean;
  readonly totp: AuthTotpCapability;
}

export interface AuthBrowserSessionCapability {
  readonly enabled: boolean;
  readonly defaultLifetimeSeconds: number;
}

export type AuthRecoverySelfServiceRequestState =
  | 'ENABLED'
  | 'DISABLED'
  | 'UNAVAILABLE_MISSING_DELIVERY';

export type AuthRecoveryUserMessageCode =
  | 'ADMIN_ISSUED_RECOVERY_ONLY'
  | 'SELF_SERVICE_RECOVERY_AVAILABLE'
  | 'SELF_SERVICE_UNAVAILABLE_MISSING_DELIVERY';

export interface AuthRecoveryCapability {
  readonly adminIssuedCompletion: boolean;
  readonly selfServiceRequest: boolean;
  readonly selfServiceRequestState: AuthRecoverySelfServiceRequestState;
  readonly passwordCompletion: boolean;
  readonly totpCompletion: boolean;
  readonly elevatedAccountRequiresAdminRecovery: boolean;
  readonly userMessageCode: AuthRecoveryUserMessageCode;
}

export type AuthExternalIdentityProviderKind = 'OIDC' | 'SAML' | 'TRUSTED_PROXY';
export type AuthExternalIdentityProviderFamily = 'MICROSOFT_ENTRA' | 'GOOGLE' | 'GENERIC_OIDC' | 'SAML' | 'UNKNOWN';
export type AuthExternalIdentityProviderDisabledReason = 'NONE' | 'NOT_CONFIGURED' | 'UNAVAILABLE';

export interface AuthExternalIdentityProviderSummary {
  readonly providerKind: AuthExternalIdentityProviderKind;
  readonly providerId?: string;
  readonly providerFamily?: AuthExternalIdentityProviderFamily;
  readonly displayName?: string;
  readonly configured?: boolean;
  readonly enabled?: boolean;
  readonly loginPath?: string;
  readonly disabledReasonCode?: AuthExternalIdentityProviderDisabledReason;
}

export interface AuthExternalIdentityCapability {
  readonly enabled: boolean;
  readonly providers: readonly AuthExternalIdentityProviderSummary[];
}

export interface AuthApiKeyCapability {
  readonly browserLoginSupported: boolean;
}

export interface AuthTrustedProxyMtlsCapability {
  readonly supported: boolean;
}

export interface AuthCapabilitiesResponse {
  readonly requestId: string;
  readonly correlationId: string;
  readonly localLogin: AuthLocalLoginCapability;
  readonly browserSession: AuthBrowserSessionCapability;
  readonly recovery: AuthRecoveryCapability;
  readonly externalIdentity: AuthExternalIdentityCapability;
  readonly apiKey: AuthApiKeyCapability;
  readonly trustedProxyMtls: AuthTrustedProxyMtlsCapability;
}

export interface SearchRequest {
  readonly query: string;
  readonly defaultField?: string;
  readonly offset: number;
  readonly limit: number;
}

export type TotalCountDisclosure =
  | 'REPORTED'
  | 'CAPPED'
  | 'BUCKETED'
  | 'NOT_DISCLOSED';

export type SearchDisplayMetadataState =
  | 'ABSENT'
  | 'AVAILABLE'
  | 'NOT_RETURNED'
  | 'UNSUPPORTED_FORMAT'
  | 'MALFORMED'
  | 'UNSUPPORTED_SCHEMA';

export type SearchDisplayMetadataWarning = 'UNSAFE_URL_REJECTED';

export interface SearchDisplayMetadata {
  readonly state: SearchDisplayMetadataState;
  readonly profile?: 'egothor.search-result.v1' | 'egothor.search-result.v2';
  readonly url?: string;
  readonly title?: string;
  readonly description?: string;
  readonly source?: string;
  readonly modifiedAt?: string;
  readonly contentType?: string;
  readonly warnings?: readonly SearchDisplayMetadataWarning[];
}

export interface SearchHit {
  readonly rank: number;
  readonly fallbackText: string;
  readonly documentKeyMarker?: 'DOCUMENT_KEY_PRESENT';
  readonly score?: string;
  readonly displayMetadata: SearchDisplayMetadata;
}

export interface SearchResponse {
  readonly requestId: string;
  readonly correlationId: string;
  readonly indexId: string;
  readonly offset: number;
  readonly limit: number;
  readonly returnedCount: number;
  readonly resultWindowLimit: number;
  readonly totalCountDisclosure: TotalCountDisclosure;
  readonly totalCount?: number;
  readonly hits: readonly SearchHit[];
}

@Injectable({
  providedIn: 'root'
})
export class BackendApiService {
  public constructor(private readonly httpClient: HttpClient) {
  }

  public live(): Observable<ApiResult<OperationalResult>> {
    return this.getValidatedJson('/v1/health/live', parseOperationalResult);
  }

  public ready(): Observable<ApiResult<OperationalResult>> {
    return this.getValidatedJson('/v1/health/ready', parseOperationalResult);
  }

  public currentSession(): Observable<ApiResult<SessionStatusResponse>> {
    return this.getValidatedJson('/v1/session/current', parseSessionStatusResponse);
  }

  public listIndexes(): Observable<ApiResult<IndexListResponse>> {
    return this.getValidatedJson('/v1/indexes', parseIndexListResponse);
  }

  public authCapabilities(): Observable<ApiResult<AuthCapabilitiesResponse>> {
    return this.getValidatedJson('/v1/auth/capabilities', parseAuthCapabilitiesResponse);
  }

  public localLogin(request: LocalLoginRequest): Observable<ApiResult<SessionStatusResponse>> {
    return this.postValidatedJson('/v1/auth/local:login', request, parseSessionStatusResponse);
  }

  public logout(): Observable<ApiResult<LogoutResponse>> {
    return this.postValidatedJson('/v1/auth/session:logout', {}, parseLogoutResponse);
  }

  public requestRecovery(
    request: RecoveryRequestInitiationRequest
  ): Observable<ApiResult<RecoveryRequestInitiationResponse>> {
    return this.postValidatedJson('/v1/auth/recovery:request', request, parseRecoveryRequestInitiationResponse);
  }

  public confirmRecovery(request: RecoveryConfirmRequest): Observable<ApiResult<RecoveryConfirmResponse>> {
    return this.postValidatedJson('/v1/auth/recovery:confirm', request, parseRecoveryConfirmResponse);
  }

  public completeRecoveryPassword(
    request: RecoveryPasswordCompleteRequest
  ): Observable<ApiResult<RecoveryCompletionResponse>> {
    return this.postValidatedJson(
      '/v1/auth/recovery:complete-password',
      request,
      parseRecoveryCompletionResponse
    );
  }

  public completeRecoveryTotp(request: RecoveryTotpCompleteRequest): Observable<ApiResult<RecoveryCompletionResponse>> {
    return this.postValidatedJson('/v1/auth/recovery:complete-totp', request, parseRecoveryCompletionResponse);
  }

  public search(indexId: string, request: SearchRequest): Observable<ApiResult<SearchResponse>> {
    return this.postValidatedJson(`/v1/indexes/${encodeURIComponent(indexId)}/search`, request, parseSearchResponse);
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

export function parseSessionStatusResponse(body: unknown): SessionStatusResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const state = parseSessionStatusState(body['state']);
  const requestId = safeString(body['requestId']);
  const correlationId = safeString(body['correlationId']);
  if (!state || !requestId || !correlationId) {
    return undefined;
  }

  const subject = parseSessionSubjectSummary(body['subject']);
  if (state === 'AUTHENTICATED' && body['subject'] !== undefined && subject === undefined) {
    return undefined;
  }

  const authenticationMethodFamily = body['authenticationMethodFamily'] === undefined
    ? undefined
    : parseAuthenticationMethodFamily(body['authenticationMethodFamily']);

  const mfaSatisfied = body['mfaSatisfied'];
  if (mfaSatisfied !== undefined && typeof mfaSatisfied !== 'boolean') {
    return undefined;
  }

  const expiresAt = body['expiresAt'] === undefined ? undefined : safeBoundedString(body['expiresAt'], 64);
  if (body['expiresAt'] !== undefined && expiresAt === undefined) {
    return undefined;
  }
  const adminCapabilities = parseAdminCapabilities(body['adminCapabilities']);

  return {
    state,
    requestId,
    correlationId,
    subject,
    authenticationMethodFamily,
    mfaSatisfied,
    expiresAt,
    adminCapabilities
  };
}

function parseAdminCapabilities(value: unknown): AdminCapabilities | undefined {
  if (value === undefined) {
    return undefined;
  }

  if (!isRecord(value)) {
    return emptyAdminCapabilities;
  }

  return {
    adminConsole: booleanOrFalse(value['adminConsole']),
    metaIndexAdministration: booleanOrFalse(value['metaIndexAdministration']),
    indexLifecycle: booleanOrFalse(value['indexLifecycle']),
    securityAdministration: booleanOrFalse(value['securityAdministration']),
    accessPolicyAdministration: booleanOrFalse(value['accessPolicyAdministration']),
    operationsAdministration: booleanOrFalse(value['operationsAdministration']),
    keyProviderAdministration: booleanOrFalse(value['keyProviderAdministration']),
    pipelineAdministration: booleanOrFalse(value['pipelineAdministration']),
    auditRead: booleanOrFalse(value['auditRead'])
  };
}

function booleanOrFalse(value: unknown): boolean {
  return typeof value === 'boolean' ? value : false;
}

export function parseLogoutResponse(body: unknown): LogoutResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const status = body['status'];
  const requestId = safeString(body['requestId']);
  const correlationId = safeString(body['correlationId']);
  if (status !== 'LOGGED_OUT' || !requestId || !correlationId) {
    return undefined;
  }
  if ('revoked' in body || 'subjectId' in body || 'sessionId' in body || 'token' in body || 'digest' in body) {
    return undefined;
  }

  return {
    status,
    requestId,
    correlationId
  };
}

export function parseRecoveryRequestInitiationResponse(
  body: unknown
): RecoveryRequestInitiationResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const status = body['status'];
  const requestId = safeString(body['requestId']);
  const correlationId = safeString(body['correlationId']);
  if (status !== 'ACCEPTED' || !requestId || !correlationId) {
    return undefined;
  }
  if (containsUnsafeRecoveryDisclosure(body)) {
    return undefined;
  }

  return {
    status,
    requestId,
    correlationId
  };
}

export function parseRecoveryConfirmResponse(body: unknown): RecoveryConfirmResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const status = body['status'];
  const passwordRecoveryToken = safeBoundedString(body['passwordRecoveryToken'], 256);
  const totpRecoveryToken = optionalSafeString(body, 'totpRecoveryToken', 256);
  const expiresAt = safeBoundedString(body['expiresAt'], 64);
  const totpRequired = body['totpRequired'];
  if (status !== 'CONFIRMED'
      || !passwordRecoveryToken
      || expiresAt === undefined
      || typeof totpRequired !== 'boolean'
      || totpRecoveryToken === false) {
    return undefined;
  }
  if (totpRequired && totpRecoveryToken === undefined) {
    return undefined;
  }
  if (containsUnsafeRecoveryConfirmDisclosure(body)) {
    return undefined;
  }

  return {
    status,
    passwordRecoveryToken,
    totpRecoveryToken,
    expiresAt,
    totpRequired
  };
}

export function parseRecoveryCompletionResponse(body: unknown): RecoveryCompletionResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const status = parseRecoveryCompletionStatus(body['status']);
  const totpPendingRebind = body['totpPendingRebind'];
  const totpProvisioningSecret = optionalSafeString(body, 'totpProvisioningSecret', 128);
  const totpSecretRef = optionalSafeString(body, 'totpSecretRef', 64);
  if (status === undefined
      || typeof totpPendingRebind !== 'boolean'
      || totpProvisioningSecret === false
      || totpSecretRef === false) {
    return undefined;
  }
  if (containsUnsafeRecoveryCompletionDisclosure(body)) {
    return undefined;
  }

  return {
    status,
    totpPendingRebind,
    totpProvisioningSecret,
    totpSecretRef
  };
}

export function parseAuthCapabilitiesResponse(body: unknown): AuthCapabilitiesResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const requestId = safeString(body['requestId']);
  const correlationId = safeString(body['correlationId']);
  const localLogin = parseAuthLocalLoginCapability(body['localLogin']);
  const browserSession = parseAuthBrowserSessionCapability(body['browserSession']);
  const recovery = parseAuthRecoveryCapability(body['recovery']);
  const externalIdentity = parseAuthExternalIdentityCapability(body['externalIdentity']);
  const apiKey = parseAuthApiKeyCapability(body['apiKey']);
  const trustedProxyMtls = parseAuthTrustedProxyMtlsCapability(body['trustedProxyMtls']);
  if (!requestId
      || !correlationId
      || localLogin === undefined
      || browserSession === undefined
      || recovery === undefined
      || externalIdentity === undefined
      || apiKey === undefined
      || trustedProxyMtls === undefined) {
    return undefined;
  }

  return {
    requestId,
    correlationId,
    localLogin,
    browserSession,
    recovery,
    externalIdentity,
    apiKey,
    trustedProxyMtls
  };
}

export function parseIndexListResponse(body: unknown): IndexListResponse | undefined {
  if (!isRecord(body) || !Array.isArray(body['indexes'])) {
    return undefined;
  }

  const indexes: VisibleIndexSummary[] = [];
  for (const item of body['indexes']) {
    const parsed = parseVisibleIndexSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    indexes.push(parsed);
  }

  return {
    indexes
  };
}

export function parseOperationalResult(body: unknown): OperationalResult | undefined {
  if (!isRecord(body) || !Array.isArray(body['components']) || !Array.isArray(body['warnings'])) {
    return undefined;
  }

  const action = safeString(body['action']);
  const status = safeString(body['status']);
  const reason = safeString(body['reason']);
  const readiness = safeString(body['readiness']);
  const targetId = safeString(body['targetId']);
  if (!action || !status || !reason || !readiness || !targetId) {
    return undefined;
  }

  const components: OperationalComponent[] = [];
  for (const component of body['components']) {
    const parsed = parseOperationalComponent(component);
    if (parsed === undefined) {
      return undefined;
    }
    components.push(parsed);
  }

  const warnings: string[] = [];
  for (const warning of body['warnings']) {
    const parsed = safeString(warning);
    if (!parsed) {
      return undefined;
    }
    warnings.push(parsed);
  }

  if (containsUnsafeAdminOperationDisclosure(body)) {
    return undefined;
  }

  return {
    action,
    status,
    reason,
    readiness,
    targetId,
    components,
    warnings
  };
}

export function parseActiveRequestListResponse(body: unknown): ActiveRequestListResponse | undefined {
  if (!isRecord(body) || !Array.isArray(body['activeRequests'])) {
    return undefined;
  }

  const requestId = safeBoundedString(body['requestId'], 64);
  const correlationId = safeBoundedString(body['correlationId'], 64);
  if (!requestId || !correlationId) {
    return undefined;
  }

  const activeRequests: ActiveRequestSummary[] = [];
  for (const item of body['activeRequests']) {
    const parsed = parseActiveRequestSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    activeRequests.push(parsed);
  }

  return {
    requestId,
    correlationId,
    activeRequests
  };
}

export function parseActiveRequestCancellationResponse(
  body: unknown
): ActiveRequestCancellationResponse | undefined {
  if (!isRecord(body) || containsUnsafeActiveRequestDisclosure(body)) {
    return undefined;
  }

  const status = body['status'];
  const reason = parseActiveRequestCancellationReason(body['reason']);
  const requestId = safeBoundedString(body['requestId'], 64);
  const correlationId = safeBoundedString(body['correlationId'], 128);
  if ((status !== 'NOT_FOUND_OR_ALREADY_COMPLETED' && status !== 'NOT_CANCELLABLE')
      || reason === undefined
      || !requestId
      || !correlationId) {
    return undefined;
  }

  return {
    status,
    reason,
    requestId,
    correlationId
  };
}

export function parseBrowserSessionInventoryResponse(
  body: unknown
): BrowserSessionInventoryResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || !Array.isArray(body['sessions'])
      || containsUnsafeBrowserSessionDisclosure(body)) {
    return undefined;
  }

  const reason = parseBrowserSessionInventoryReason(body['reason']);
  const sessionCount = safeInteger(body['sessionCount'], 0);
  const requestId = safeBoundedString(body['requestId'], 128);
  const correlationId = safeBoundedString(body['correlationId'], 128);
  if (reason === undefined || sessionCount === undefined || !requestId || !correlationId) {
    return undefined;
  }

  const sessions: BrowserSessionSummary[] = [];
  for (const item of body['sessions']) {
    const parsed = parseBrowserSessionSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    sessions.push(parsed);
  }
  if (sessions.length !== sessionCount) {
    return undefined;
  }

  return {
    status: 'SUCCESS',
    reason,
    sessionCount,
    requestId,
    correlationId,
    sessions
  };
}

function parseBrowserSessionSummary(value: unknown): BrowserSessionSummary | undefined {
  if (!isRecord(value) || containsUnsafeBrowserSessionDisclosure(value)) {
    return undefined;
  }

  const sessionId = safeBoundedString(value['sessionId'], 64);
  const subjectId = safeBoundedString(value['subjectId'], 64);
  const authenticationMethod = parseBrowserSessionAuthenticationMethod(value['authenticationMethod']);
  const providerId = safeBoundedString(value['providerId'], 64);
  const issuedAt = safeBoundedString(value['issuedAt'], 64);
  const expiresAt = safeBoundedString(value['expiresAt'], 64);
  const state = parseBrowserSessionState(value['state']);
  if (!sessionId
      || !subjectId
      || authenticationMethod === undefined
      || !providerId
      || !issuedAt
      || !expiresAt
      || state === undefined) {
    return undefined;
  }

  return {
    sessionId,
    subjectId,
    authenticationMethod,
    providerId,
    issuedAt,
    expiresAt,
    state
  };
}

export function parseBrowserSessionMutationResponse(body: unknown): BrowserSessionMutationResponse | undefined {
  if (!isRecord(body) || containsUnsafeBrowserSessionDisclosure(body)) {
    return undefined;
  }

  const status = body['status'];
  const reason = parseBrowserSessionMutationReason(body['reason']);
  const affectedCount = safeInteger(body['affectedCount'], 0);
  const requestId = safeBoundedString(body['requestId'], 128);
  const correlationId = safeBoundedString(body['correlationId'], 128);
  if ((status !== 'SUCCESS' && status !== 'REJECTED')
      || reason === undefined
      || affectedCount === undefined
      || !requestId
      || !correlationId) {
    return undefined;
  }

  return {
    status,
    reason,
    affectedCount,
    requestId,
    correlationId
  };
}

function parseActiveRequestSummary(value: unknown): ActiveRequestSummary | undefined {
  if (!isRecord(value) || containsUnsafeActiveRequestDisclosure(value)) {
    return undefined;
  }

  const requestId = safeBoundedString(value['requestId'], 64);
  const principalId = safeBoundedString(value['principalId'], 96);
  const authMechanism = safeBoundedString(value['authMechanism'], 48);
  const routeFamily = safeBoundedString(value['routeFamily'], 64);
  const routeIdentifier = safeRouteIdentifier(value['routeIdentifier']);
  const method = safeBoundedString(value['method'], 12);
  const startedAt = safeBoundedString(value['startedAt'], 64);
  const elapsedMs = safeInteger(value['elapsedMs'], 0);
  const state = parseActiveRequestState(value['state']);
  const deadlineClass = parseActiveRequestDeadlineClass(value['deadlineClass']);
  if (!requestId
      || !principalId
      || !authMechanism
      || !routeFamily
      || !routeIdentifier
      || !method
      || !startedAt
      || elapsedMs === undefined
      || state === undefined
      || deadlineClass === undefined) {
    return undefined;
  }

  return {
    requestId,
    principalId,
    authMechanism,
    routeFamily,
    routeIdentifier,
    method,
    startedAt,
    elapsedMs,
    state,
    deadlineClass
  };
}

function parseActiveRequestCancellationReason(
  value: unknown
): ActiveRequestCancellationResponse['reason'] | undefined {
  if (value === 'NOT_FOUND_OR_ALREADY_COMPLETED'
      || value === 'CURRENT_TRANSPORT_HAS_NO_SAFE_PRECOMMIT_CANCELLATION') {
    return value;
  }
  return undefined;
}

function parseBrowserSessionInventoryReason(value: unknown): BrowserSessionInventoryResponse['reason'] | undefined {
  if (value === 'BROWSER_SESSION_INVENTORY_READ') {
    return value;
  }
  return undefined;
}

function parseBrowserSessionAuthenticationMethod(
  value: unknown
): BrowserSessionSummary['authenticationMethod'] | undefined {
  if (value === 'LOCAL_PASSWORD_MFA'
      || value === 'API_KEY'
      || value === 'EXTERNAL_EVIDENCE'
      || value === 'ANONYMOUS') {
    return value;
  }
  return undefined;
}

function parseBrowserSessionState(value: unknown): BrowserSessionSummary['state'] | undefined {
  if (value === 'ACTIVE') {
    return value;
  }
  return undefined;
}

function parseBrowserSessionMutationReason(value: unknown): BrowserSessionMutationResponse['reason'] | undefined {
  if (value === 'BROWSER_SESSION_INVALIDATED' || value === 'BROWSER_SESSION_NOT_FOUND') {
    return value;
  }
  return undefined;
}

function parseActiveRequestState(value: unknown): ActiveRequestSummary['state'] | undefined {
  if (value === 'RUNNING' || value === 'DRAINING' || value === 'COMPLETING') {
    return value;
  }
  return undefined;
}

function parseActiveRequestDeadlineClass(value: unknown): ActiveRequestSummary['deadlineClass'] | undefined {
  if (value === 'TRANSPORT_BOUNDARY') {
    return value;
  }
  return undefined;
}

export function parseAuditEventInventoryResponse(body: unknown): AuditEventInventoryResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || !Array.isArray(body['events'])
      || containsUnsafeAuditDisclosure(body)) {
    return undefined;
  }

  const chainValid = body['chainValid'];
  const chainDiagnostic = safeAuditText(body['chainDiagnostic'], 128);
  const eventCount = safeInteger(body['eventCount'], 0);
  const totalEventCount = body['totalEventCount'] === undefined
    ? eventCount
    : safeInteger(body['totalEventCount'], eventCount ?? 0);
  const limit = body['limit'] === undefined
    ? Math.max(eventCount ?? 1, 1)
    : safeInteger(body['limit'], 1);
  const offset = body['offset'] === undefined ? 0 : safeInteger(body['offset'], 0);
  const hasNewer = optionalBoolean(body['hasNewer'], offset !== undefined && offset > 0);
  const hasOlder = optionalBoolean(
    body['hasOlder'],
    offset !== undefined && eventCount !== undefined && totalEventCount !== undefined
      ? offset + eventCount < totalEventCount
      : false
  );
  if (typeof chainValid !== 'boolean'
      || !chainDiagnostic
      || eventCount === undefined
      || totalEventCount === undefined
      || limit === undefined
      || offset === undefined
      || hasNewer === undefined
      || hasOlder === undefined
      || eventCount > 100
      || limit > 100
      || body['events'].length > 100) {
    return undefined;
  }

  const events: AuditEventSummary[] = [];
  for (const item of body['events']) {
    const parsed = parseAuditEventSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    events.push(parsed);
  }

  return {
    status: 'SUCCESS',
    chainValid,
    chainDiagnostic,
    eventCount,
    totalEventCount,
    limit,
    offset,
    hasNewer,
    hasOlder,
    events
  };
}

function parseAuditEventSummary(value: unknown): AuditEventSummary | undefined {
  if (!isRecord(value) || containsUnsafeAuditDisclosure(value)) {
    return undefined;
  }

  const eventTime = safeAuditText(value['eventTime'], 64);
  const eventType = safeAuditText(value['eventType'], 96);
  const requestId = safeAuditText(value['requestId'], 64);
  const correlationId = safeAuditText(value['correlationId'], 64);
  const actor = safeAuditText(value['actor'], 96);
  const outcome = safeAuditText(value['outcome'], 64);
  const reasonCode = safeAuditText(value['reasonCode'], 128);
  const redactionProfile = safeAuditText(value['redactionProfile'], 64);
  if (!eventTime
      || !eventType
      || !requestId
      || !correlationId
      || !actor
      || !outcome
      || !reasonCode
      || !redactionProfile) {
    return undefined;
  }

  return {
    eventTime,
    eventType,
    requestId,
    correlationId,
    actor,
    outcome,
    reasonCode,
    redactionProfile
  };
}

export function parseKeyProviderInventoryResponse(body: unknown): KeyProviderInventoryResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || !Array.isArray(body['providers'])
      || containsUnsafeKeyProviderDisclosure(body)) {
    return undefined;
  }
  const providerCount = safeInteger(body['providerCount'], 0);
  if (providerCount === undefined || providerCount !== body['providers'].length || body['providers'].length > 32) {
    return undefined;
  }
  const providers: KeyProviderSummary[] = [];
  for (const item of body['providers']) {
    const parsed = parseKeyProviderSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    providers.push(parsed);
  }
  return {
    status: 'SUCCESS',
    providerCount,
    providers
  };
}

function parseKeyProviderSummary(value: unknown): KeyProviderSummary | undefined {
  if (!isRecord(value) || containsUnsafeKeyProviderDisclosure(value)) {
    return undefined;
  }
  const providerKind = safeKeyText(value['providerKind'], 32);
  const referenceScheme = safeKeyText(value['referenceScheme'], 32);
  const configured = value['configured'];
  const generateSupported = value['generateSupported'];
  const importSupported = value['importSupported'];
  const disableSupported = value['disableSupported'];
  const deleteSupported = value['deleteSupported'];
  const metadataSupported = value['metadataSupported'];
  const discoveryStatus = parseKeyProviderDiscoveryStatus(value['discoveryStatus']);
  if (!providerKind
      || !referenceScheme
      || typeof configured !== 'boolean'
      || typeof generateSupported !== 'boolean'
      || typeof importSupported !== 'boolean'
      || typeof disableSupported !== 'boolean'
      || typeof deleteSupported !== 'boolean'
      || typeof metadataSupported !== 'boolean'
      || discoveryStatus === undefined) {
    return undefined;
  }
  return {
    providerKind,
    referenceScheme,
    configured,
    generateSupported,
    importSupported,
    disableSupported,
    deleteSupported,
    metadataSupported,
    discoveryStatus
  };
}

export function parseKeyInventoryResponse(body: unknown): KeyInventoryResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || !Array.isArray(body['keys'])
      || containsUnsafeKeyProviderDisclosure(body)) {
    return undefined;
  }
  const keyCount = safeInteger(body['keyCount'], 0);
  if (keyCount === undefined || keyCount !== body['keys'].length || body['keys'].length > 256) {
    return undefined;
  }
  const keys: KeySummary[] = [];
  for (const item of body['keys']) {
    const parsed = parseKeySummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    keys.push(parsed);
  }
  return {
    status: 'SUCCESS',
    keyCount,
    keys
  };
}

function parseKeySummary(value: unknown): KeySummary | undefined {
  if (!isRecord(value) || containsUnsafeKeyProviderDisclosure(value)) {
    return undefined;
  }
  const keyReferenceId = safeKeyText(value['keyReferenceId'], 64);
  const ownerSubjectId = value['ownerSubjectId'] === null ? undefined : safeKeyText(value['ownerSubjectId'], 64);
  const providerKind = safeKeyText(value['providerKind'], 32);
  const algorithmId = safeKeyText(value['algorithmId'], 64);
  const state = safeKeyText(value['state'], 64);
  const usageReferences = parseKeyStringArray(value['usageReferences'], 128, 128);
  if (!keyReferenceId
      || !providerKind
      || !algorithmId
      || !state
      || usageReferences === undefined
      || ownerSubjectId === undefined && value['ownerSubjectId'] !== null) {
    return undefined;
  }
  return {
    keyReferenceId,
    ownerSubjectId,
    providerKind,
    algorithmId,
    state,
    usageReferences
  };
}

export function parseApiKeyInventoryResponse(body: unknown): ApiKeyInventoryResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || !Array.isArray(body['apiKeys'])
      || containsUnsafeApiKeyDisclosure(body)) {
    return undefined;
  }
  const apiKeyCount = safeInteger(body['apiKeyCount'], 0);
  if (apiKeyCount === undefined || apiKeyCount !== body['apiKeys'].length || body['apiKeys'].length > 256) {
    return undefined;
  }
  const apiKeys: ApiKeySummary[] = [];
  for (const item of body['apiKeys']) {
    const parsed = parseApiKeySummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    apiKeys.push(parsed);
  }
  return {
    status: 'SUCCESS',
    apiKeyCount,
    apiKeys
  };
}

export function parseApiKeyIssueResponse(body: unknown): ApiKeyIssueResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || body['custody'] !== 'DISPLAY_ONCE'
      || containsUnsafeApiKeyDisclosure(body, true)) {
    return undefined;
  }
  const apiKey = parseApiKeySummary(body['apiKey']);
  const oneTimeSecret = safeApiKeyOneTimeSecret(body['oneTimeSecret']);
  if (apiKey === undefined || oneTimeSecret === undefined) {
    return undefined;
  }
  return {
    status: 'SUCCESS',
    apiKey,
    oneTimeSecret,
    custody: 'DISPLAY_ONCE'
  };
}

function parseApiKeySummary(value: unknown): ApiKeySummary | undefined {
  if (!isRecord(value) || containsUnsafeApiKeyDisclosure(value)) {
    return undefined;
  }
  const credentialId = safeApiKeyText(value['credentialId'], 96);
  const subjectId = safeApiKeyText(value['subjectId'], 64);
  const status = parseApiKeyLifecycleStatus(value['status']);
  const notBefore = value['notBefore'] === null ? undefined : safeApiKeyText(value['notBefore'], 40);
  const notAfter = value['notAfter'] === null ? undefined : safeApiKeyText(value['notAfter'], 40);
  if (!credentialId
      || !subjectId
      || status === undefined
      || notBefore === undefined && value['notBefore'] !== null
      || notAfter === undefined && value['notAfter'] !== null) {
    return undefined;
  }
  return {
    credentialId,
    subjectId,
    status,
    notBefore,
    notAfter
  };
}

export function parseExternalBindingInventoryResponse(body: unknown): ExternalBindingInventoryResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || !Array.isArray(body['bindings'])
      || containsUnsafeExternalIdentityDisclosure(body)) {
    return undefined;
  }
  if (body['bindings'].length > 256) {
    return undefined;
  }
  const bindings: ExternalBindingSummary[] = [];
  for (const item of body['bindings']) {
    const parsed = parseExternalBindingSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    bindings.push(parsed);
  }
  return {
    status: 'SUCCESS',
    bindings
  };
}

export function parseExternalBindingMutationResponse(body: unknown): ExternalBindingMutationResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || containsUnsafeExternalIdentityDisclosure(body)) {
    return undefined;
  }
  const affectedCount = safeInteger(body['affectedCount'], 0);
  const binding = body['binding'] === undefined ? undefined : parseExternalBindingSummary(body['binding']);
  if (affectedCount === undefined || binding === undefined && body['binding'] !== undefined) {
    return undefined;
  }
  return {
    status: 'SUCCESS',
    affectedCount,
    binding
  };
}

function parseExternalBindingSummary(value: unknown): ExternalBindingSummary | undefined {
  if (!isRecord(value) || containsUnsafeExternalIdentityDisclosure(value)) {
    return undefined;
  }
  const mappingId = safeExternalIdentityText(value['mappingId'], 64);
  const providerId = safeExternalIdentityText(value['providerId'], 64);
  const subjectId = safeExternalIdentityText(value['subjectId'], 64);
  const enabled = value['enabled'];
  const bindingMode = safeExternalIdentityText(value['bindingMode'], 64);
  const evidenceKindId = safeExternalIdentityText(value['evidenceKindId'], 128);
  const evidenceSchemaId = safeExternalIdentityText(value['evidenceSchemaId'], 128);
  const evidenceFingerprint = safeExternalIdentityText(value['evidenceFingerprint'], 128);
  const certificateFingerprintSummary =
    value['certificateFingerprintSummary'] === null
      ? undefined
      : safeExternalIdentityText(value['certificateFingerprintSummary'], 128);
  const trustAnchorFingerprintSummary =
    value['trustAnchorFingerprintSummary'] === null
      ? undefined
      : safeExternalIdentityText(value['trustAnchorFingerprintSummary'], 128);
  const verifiedAt = safeExternalIdentityText(value['verifiedAt'], 64);
  const verifiedBy = safeExternalIdentityText(value['verifiedBy'], 128);
  const expiresAt = value['expiresAt'] === null ? undefined : safeExternalIdentityText(value['expiresAt'], 64);
  if (!mappingId
      || !providerId
      || !subjectId
      || typeof enabled !== 'boolean'
      || !bindingMode
      || !evidenceKindId
      || !evidenceSchemaId
      || !evidenceFingerprint
      || certificateFingerprintSummary === undefined && value['certificateFingerprintSummary'] !== null
      || trustAnchorFingerprintSummary === undefined && value['trustAnchorFingerprintSummary'] !== null
      || !verifiedAt
      || !verifiedBy
      || expiresAt === undefined && value['expiresAt'] !== null) {
    return undefined;
  }
  return {
    mappingId,
    providerId,
    subjectId,
    enabled,
    bindingMode,
    evidenceKindId,
    evidenceSchemaId,
    evidenceFingerprint,
    certificateFingerprintSummary,
    trustAnchorFingerprintSummary,
    verifiedAt,
    verifiedBy,
    expiresAt
  };
}

export function parseExternalEnrollmentAdministrationResponse(
  body: unknown
): ExternalEnrollmentAdministrationResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || !Array.isArray(body['policies'])
      || !Array.isArray(body['enrollments'])
      || containsUnsafeExternalIdentityDisclosure(body)) {
    return undefined;
  }
  const reason = safeExternalIdentityText(body['reason'], 128);
  const affectedCount = safeInteger(body['affectedCount'], 0);
  if (!reason || affectedCount === undefined || body['policies'].length > 100 || body['enrollments'].length > 100) {
    return undefined;
  }
  const policies: ExternalEnrollmentPolicySummary[] = [];
  for (const item of body['policies']) {
    const parsed = parseExternalEnrollmentPolicySummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    policies.push(parsed);
  }
  const enrollments: PendingExternalEnrollmentSummary[] = [];
  for (const item of body['enrollments']) {
    const parsed = parsePendingExternalEnrollmentSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    enrollments.push(parsed);
  }
  const simulation = body['simulation'] === undefined ? undefined : parseExternalEnrollmentSimulationSummary(body['simulation']);
  if (simulation === undefined && body['simulation'] !== undefined) {
    return undefined;
  }
  return {
    status: 'SUCCESS',
    reason,
    affectedCount,
    policies,
    enrollments,
    simulation
  };
}

function parseExternalEnrollmentPolicySummary(value: unknown): ExternalEnrollmentPolicySummary | undefined {
  if (!isRecord(value) || containsUnsafeExternalIdentityDisclosure(value)) {
    return undefined;
  }
  const policyId = safeExternalIdentityText(value['policyId'], 64);
  const enabled = value['enabled'];
  const mode = parseExternalEnrollmentPolicyMode(value['mode']);
  const providerId = safeExternalIdentityText(value['providerId'], 64);
  const providerKindId = safeExternalIdentityText(value['providerKindId'], 128);
  const evidenceKindId = safeExternalIdentityText(value['evidenceKindId'], 128);
  const evidenceSchemaId = safeExternalIdentityText(value['evidenceSchemaId'], 128);
  const matchMode = parseExternalEnrollmentMatchMode(value['matchMode']);
  const externalSubjectHash = value['externalSubjectHash'] === null
    ? undefined
    : safeExternalIdentityText(value['externalSubjectHash'], 128);
  const claimNames = parseExternalIdentityStringArray(value['claimNames'], 128, 32);
  const defaultClearanceLabel = safeExternalIdentityText(value['defaultClearanceLabel'], 128);
  const defaultClearanceRank = safeInteger(value['defaultClearanceRank'], 0);
  const defaultIntegrityLabel = safeExternalIdentityText(value['defaultIntegrityLabel'], 128);
  const defaultIntegrityRank = safeInteger(value['defaultIntegrityRank'], 0);
  const defaultCompartments = parseExternalIdentityStringArray(value['defaultCompartments'], 128, 32);
  const defaultGroupIds = parseExternalIdentityStringArray(value['defaultGroupIds'], 64, 32);
  const defaultRoleIds = parseExternalIdentityStringArray(value['defaultRoleIds'], 64, 32);
  const targetSubjectId = value['targetSubjectId'] === null
    ? undefined
    : safeExternalIdentityText(value['targetSubjectId'], 64);
  const fallbackToPending = value['fallbackToPending'];
  const pendingTtlMinutes = safeInteger(value['pendingTtlMinutes'], 1);
  const createdAt = value['createdAt'] === undefined ? undefined : safeExternalIdentityText(value['createdAt'], 64);
  const updatedAt = value['updatedAt'] === undefined ? undefined : safeExternalIdentityText(value['updatedAt'], 64);
  const createdBy = value['createdBy'] === undefined ? undefined : safeExternalIdentityText(value['createdBy'], 128);
  const updatedBy = value['updatedBy'] === undefined ? undefined : safeExternalIdentityText(value['updatedBy'], 128);
  const policyFingerprint = safeExternalIdentityText(value['policyFingerprint'], 128);
  if (!policyId
      || typeof enabled !== 'boolean'
      || mode === undefined
      || !providerId
      || !providerKindId
      || !evidenceKindId
      || !evidenceSchemaId
      || matchMode === undefined
      || externalSubjectHash === undefined && value['externalSubjectHash'] !== null
      || claimNames === undefined
      || !defaultClearanceLabel
      || defaultClearanceRank === undefined
      || !defaultIntegrityLabel
      || defaultIntegrityRank === undefined
      || defaultCompartments === undefined
      || defaultGroupIds === undefined
      || defaultRoleIds === undefined
      || targetSubjectId === undefined && value['targetSubjectId'] !== null
      || typeof fallbackToPending !== 'boolean'
      || pendingTtlMinutes === undefined
      || createdAt === undefined && value['createdAt'] !== undefined
      || updatedAt === undefined && value['updatedAt'] !== undefined
      || createdBy === undefined && value['createdBy'] !== undefined
      || updatedBy === undefined && value['updatedBy'] !== undefined
      || !policyFingerprint) {
    return undefined;
  }
  return {
    policyId,
    enabled,
    mode,
    providerId,
    providerKindId,
    evidenceKindId,
    evidenceSchemaId,
    matchMode,
    externalSubjectHash,
    claimNames,
    defaultClearanceLabel,
    defaultClearanceRank,
    defaultIntegrityLabel,
    defaultIntegrityRank,
    defaultCompartments,
    defaultGroupIds,
    defaultRoleIds,
    targetSubjectId,
    fallbackToPending,
    pendingTtlMinutes,
    createdAt,
    updatedAt,
    createdBy,
    updatedBy,
    policyFingerprint
  };
}

function parsePendingExternalEnrollmentSummary(value: unknown): PendingExternalEnrollmentSummary | undefined {
  if (!isRecord(value) || containsUnsafeExternalIdentityDisclosure(value)) {
    return undefined;
  }
  const enrollmentId = safeExternalIdentityText(value['enrollmentId'], 96);
  const policyId = safeExternalIdentityText(value['policyId'], 64);
  const state = parsePendingExternalEnrollmentState(value['state']);
  const providerId = safeExternalIdentityText(value['providerId'], 64);
  const evidenceKindId = safeExternalIdentityText(value['evidenceKindId'], 128);
  const evidenceSchemaId = safeExternalIdentityText(value['evidenceSchemaId'], 128);
  const externalSubjectHash = safeExternalIdentityText(value['externalSubjectHash'], 128);
  const evidenceFingerprint = safeExternalIdentityText(value['evidenceFingerprint'], 128);
  const claimsDigest = value['claimsDigest'] === null ? undefined : safeExternalIdentityText(value['claimsDigest'], 128);
  const claimNames = parseExternalIdentityStringArray(value['claimNames'], 128, 32);
  const createdAt = safeExternalIdentityText(value['createdAt'], 64);
  const lastSeenAt = safeExternalIdentityText(value['lastSeenAt'], 64);
  const expiresAt = safeExternalIdentityText(value['expiresAt'], 64);
  const attemptCount = safeInteger(value['attemptCount'], 0);
  const decidedAt = value['decidedAt'] === null ? undefined : safeExternalIdentityText(value['decidedAt'], 64);
  const decidedBy = value['decidedBy'] === null ? undefined : safeExternalIdentityText(value['decidedBy'], 128);
  const decisionReason = value['decisionReason'] === null
    ? undefined
    : safeExternalIdentityText(value['decisionReason'], 128);
  if (!enrollmentId
      || !policyId
      || state === undefined
      || !providerId
      || !evidenceKindId
      || !evidenceSchemaId
      || !externalSubjectHash
      || !evidenceFingerprint
      || claimsDigest === undefined && value['claimsDigest'] !== null
      || claimNames === undefined
      || !createdAt
      || !lastSeenAt
      || !expiresAt
      || attemptCount === undefined
      || decidedAt === undefined && value['decidedAt'] !== null
      || decidedBy === undefined && value['decidedBy'] !== null
      || decisionReason === undefined && value['decisionReason'] !== null) {
    return undefined;
  }
  return {
    enrollmentId,
    policyId,
    state,
    providerId,
    evidenceKindId,
    evidenceSchemaId,
    externalSubjectHash,
    evidenceFingerprint,
    claimsDigest,
    claimNames,
    createdAt,
    lastSeenAt,
    expiresAt,
    attemptCount,
    decidedAt,
    decidedBy,
    decisionReason
  };
}

function parseExternalEnrollmentSimulationSummary(value: unknown): ExternalEnrollmentSimulationSummary | undefined {
  if (!isRecord(value) || containsUnsafeExternalIdentityDisclosure(value)) {
    return undefined;
  }
  const decision = parseExternalEnrollmentSimulationDecision(value['decision']);
  const reason = safeExternalIdentityText(value['reason'], 128);
  const policyId = value['policyId'] === null ? undefined : safeExternalIdentityText(value['policyId'], 64);
  const targetSubjectId = value['targetSubjectId'] === null ? undefined : safeExternalIdentityText(value['targetSubjectId'], 64);
  const defaultClearanceLabel = value['defaultClearanceLabel'] === null
    ? undefined
    : safeExternalIdentityText(value['defaultClearanceLabel'], 128);
  const defaultClearanceRank = safeInteger(value['defaultClearanceRank'], 0);
  const defaultIntegrityLabel = value['defaultIntegrityLabel'] === null
    ? undefined
    : safeExternalIdentityText(value['defaultIntegrityLabel'], 128);
  const defaultIntegrityRank = safeInteger(value['defaultIntegrityRank'], 0);
  const defaultCompartments = parseExternalIdentityStringArray(value['defaultCompartments'], 128, 32);
  const defaultGroupIds = parseExternalIdentityStringArray(value['defaultGroupIds'], 64, 32);
  const defaultRoleIds = parseExternalIdentityStringArray(value['defaultRoleIds'], 64, 32);
  if (decision === undefined
      || !reason
      || policyId === undefined && value['policyId'] !== null
      || targetSubjectId === undefined && value['targetSubjectId'] !== null
      || defaultClearanceLabel === undefined && value['defaultClearanceLabel'] !== null
      || defaultClearanceRank === undefined
      || defaultIntegrityLabel === undefined && value['defaultIntegrityLabel'] !== null
      || defaultIntegrityRank === undefined
      || defaultCompartments === undefined
      || defaultGroupIds === undefined
      || defaultRoleIds === undefined) {
    return undefined;
  }
  return {
    decision,
    reason,
    policyId,
    targetSubjectId,
    defaultClearanceLabel,
    defaultClearanceRank,
    defaultIntegrityLabel,
    defaultIntegrityRank,
    defaultCompartments,
    defaultGroupIds,
    defaultRoleIds
  };
}

export function parsePipelineComponentInventoryResponse(
  body: unknown
): PipelineComponentInventoryResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'SUCCESS' || !Array.isArray(body['components'])) {
    return undefined;
  }
  const components: PipelineComponentSummary[] = [];
  for (const item of body['components']) {
    const parsed = parsePipelineComponentSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    components.push(parsed);
  }
  return {
    status: 'SUCCESS',
    components
  };
}

/**
 * Validates all stored template summaries in an inventory response.
 * @param body Untrusted response JSON.
 * @returns The validated inventory, or undefined if any entry is invalid.
 */
export function parsePipelineTemplateInventoryResponse(
  body: unknown
): PipelineTemplateInventoryResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'SUCCESS' || !Array.isArray(body['templates'])) {
    return undefined;
  }
  const templates: PipelineTemplateSummary[] = [];
  for (const item of body['templates']) {
    const parsed = parsePipelineTemplateSummary(item);
    if (parsed === undefined) {
      return undefined;
    }
    templates.push(parsed);
  }
  return {
    status: 'SUCCESS',
    templates
  };
}

/**
 * Validates a template detail response, including any projected descriptor.
 * @param body Untrusted response JSON.
 * @returns The validated detail, or undefined if the response is invalid.
 */
export function parsePipelineTemplateDetailResponse(body: unknown): PipelineTemplateDetailResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }
  const template = parsePipelineTemplateSummary(body['template']);
  if (template === undefined) {
    return undefined;
  }
  return {
    template
  };
}

/**
 * Validates the returned template after creation or a change.
 * @param body Untrusted response JSON.
 * @returns The validated mutation result, or undefined if the response is invalid.
 */
export function parsePipelineTemplateMutationResponse(
  body: unknown
): PipelineTemplateMutationResponse | undefined {
  if (!isRecord(body) || (body['status'] !== 'CREATED' && body['status'] !== 'UPDATED')) {
    return undefined;
  }
  const template = parsePipelineTemplateSummary(body['template']);
  if (template === undefined) {
    return undefined;
  }
  return {
    status: body['status'],
    template
  };
}

export function parsePipelineTemplateBindResponse(body: unknown): PipelineTemplateBindResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'BOUND_PIPELINE') {
    return undefined;
  }
  const indexId = safePipelineText(body['indexId'], 96);
  const state = safePipelineText(body['state'], 64);
  if (!indexId || !state || containsUnsafePipelineDisclosure(body)) {
    return undefined;
  }
  return {
    status: 'BOUND_PIPELINE',
    indexId,
    state
  };
}

export function parsePipelineSimulationResponse(body: unknown): PipelineSimulationResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SIMULATED'
      || !Array.isArray(body['tokens'])
      || !Array.isArray(body['diagnostics'])
      || containsUnsafePipelineDisclosure(body)) {
    return undefined;
  }
  const descriptorFingerprint = safeFingerprint(body['descriptorFingerprint']);
  const tokenCount = safeInteger(body['tokenCount'], 0);
  const truncated = body['truncated'];
  const diagnosticCount = safeInteger(body['diagnosticCount'], 0);
  if (!descriptorFingerprint
      || tokenCount === undefined
      || tokenCount > 100
      || typeof truncated !== 'boolean'
      || diagnosticCount === undefined
      || diagnosticCount > 16
      || body['tokens'].length > 100
      || body['diagnostics'].length > 16) {
    return undefined;
  }
  const tokens: PipelineTokenPreview[] = [];
  for (const item of body['tokens']) {
    const parsed = parsePipelineTokenPreview(item);
    if (parsed === undefined) {
      return undefined;
    }
    tokens.push(parsed);
  }
  const diagnostics = parsePipelineStringArray(body['diagnostics'], 256, 16);
  if (diagnostics === undefined) {
    return undefined;
  }
  return {
    status: 'SIMULATED',
    descriptorFingerprint,
    tokenCount,
    truncated,
    diagnosticCount,
    tokens,
    diagnostics
  };
}

export function parsePipelineComponentPolicyResponse(body: unknown): PipelineComponentPolicyResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'UPDATED') {
    return undefined;
  }
  const component = parsePipelineComponentSummary(body['component']);
  if (component === undefined) {
    return undefined;
  }
  return {
    status: 'UPDATED',
    component
  };
}

function parsePipelineComponentSummary(value: unknown): PipelineComponentSummary | undefined {
  if (!isRecord(value) || containsUnsafePipelineDisclosure(value)) {
    return undefined;
  }
  const componentId = safePipelineText(value['componentId'], 64);
  const kind = parsePipelineComponentKind(value['kind']);
  const behaviorVersion = safePipelineText(value['behaviorVersion'], 64);
  const allowedOptionIds = parsePipelineStringArray(value['allowedOptionIds'], 64, 64);
  const descriptorFingerprint = safeFingerprint(value['descriptorFingerprint']);
  const deprecated = value['deprecated'];
  const disabled = value['disabled'];
  const simulationPolicy = parsePipelineSimulationPolicy(value['simulationPolicy']);
  if (!componentId
      || kind === undefined
      || !behaviorVersion
      || allowedOptionIds === undefined
      || !descriptorFingerprint
      || typeof deprecated !== 'boolean'
      || typeof disabled !== 'boolean'
      || simulationPolicy === undefined) {
    return undefined;
  }
  return {
    componentId,
    kind,
    behaviorVersion,
    allowedOptionIds,
    descriptorFingerprint,
    deprecated,
    disabled,
    simulationPolicy
  };
}

function parsePipelineTemplateSummary(value: unknown): PipelineTemplateSummary | undefined {
  if (!isRecord(value) || containsUnsafePipelineDisclosure(value)) {
    return undefined;
  }
  const templateId = safePipelineText(value['templateId'], 64);
  const displayName = safePipelineText(value['displayName'], 256);
  const rawDescription = value['description'];
  const description = rawDescription === '' ? '' : safePipelineText(rawDescription, 512);
  const version = safeInteger(value['version'], 1);
  const state = parsePipelineTemplateState(value['state']);
  const descriptorFingerprint = safeFingerprint(value['descriptorFingerprint']);
  const analyzerId = safeFingerprint(value['analyzerId']);
  const componentIds = parsePipelineStringArray(value['componentIds'], 64, 64);
  const usableForNewBinding = value['usableForNewBinding'];
  const descriptor = value['descriptor'] === undefined
    ? undefined
    : parsePipelineDescriptorSummary(value['descriptor']);
  if (!templateId
      || !displayName
      || description === undefined
      || version === undefined
      || state === undefined
      || !descriptorFingerprint
      || !analyzerId
      || componentIds === undefined
      || typeof usableForNewBinding !== 'boolean'
      || descriptor === undefined && value['descriptor'] !== undefined) {
    return undefined;
  }
  return {
    templateId,
    displayName,
    description,
    version,
    state,
    descriptorFingerprint,
    analyzerId,
    componentIds,
    usableForNewBinding,
    descriptor
  };
}

function parsePipelineDescriptorSummary(value: unknown): PipelineDescriptorSummary | undefined {
  if (!isRecord(value) || containsUnsafePipelineDescriptorDisclosure(value)) {
    return undefined;
  }
  const analyzerName = safePipelineText(value['analyzerName'], 256);
  const tokenizerComponentId = safePipelineText(value['tokenizerComponentId'], 64);
  const tokenFilterComponentIds = parsePipelineStringArray(value['tokenFilterComponentIds'], 64, 64);
  const languageTag = safePipelineText(value['languageTag'], 64);
  const caseFolding = safePipelineText(value['caseFolding'], 64);
  const stemming = safePipelineText(value['stemming'], 64);
  if (!analyzerName || !tokenizerComponentId || tokenFilterComponentIds === undefined
      || !languageTag || !caseFolding || !stemming) {
    return undefined;
  }
  return {
    analyzerName,
    tokenizerComponentId,
    tokenFilterComponentIds,
    languageTag,
    caseFolding,
    stemming
  };
}

function parsePipelineTokenPreview(value: unknown): PipelineTokenPreview | undefined {
  if (!isRecord(value) || containsUnsafePipelineDisclosure(value)) {
    return undefined;
  }
  const token = safePipelineText(value['token'], 256);
  const startOffset = safeInteger(value['startOffset'], 0);
  const endOffset = safeInteger(value['endOffset'], 0);
  if (!token || startOffset === undefined || endOffset === undefined || value['kind'] !== 'TERM') {
    return undefined;
  }
  return {
    token,
    startOffset,
    endOffset,
    kind: 'TERM'
  };
}

export function parseIndexLifecycleMutationResponse(
  body: unknown
): IndexLifecycleMutationResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const status = parseIndexLifecycleMutationStatus(body['status']);
  const indexId = safeString(body['indexId']);
  const state = safeString(body['state']);
  if (!status || !indexId || !state) {
    return undefined;
  }
  if (containsUnsafeIndexLifecycleDisclosure(body)) {
    return undefined;
  }

  return {
    status,
    indexId,
    state
  };
}

export function parseSecurityMutationResponse(body: unknown): SecurityMutationResponse | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const status = body['status'];
  const affectedCount = safeInteger(body['affectedCount'], 0);
  if (status !== 'SUCCESS' || affectedCount === undefined || containsUnsafeSecurityAdminDisclosure(body)) {
    return undefined;
  }

  return {
    status,
    affectedCount
  };
}

export function parseRecoveryAdministrationResponse(body: unknown): RecoveryAdministrationResponse | undefined {
  return parseRecoveryAdministrationBody(body, false);
}

export function parseRecoveryIssueResponse(body: unknown): RecoveryIssueResponse | undefined {
  const base = parseRecoveryAdministrationBody(body, true);
  if (!base || !isRecord(body)) {
    return undefined;
  }

  const recoverySecret = safeBoundedString(body['recoverySecret'], 256);
  const contactValue = safeBoundedString(body['contactValue'], 254);
  if (!recoverySecret || !contactValue) {
    return undefined;
  }

  return {
    ...base,
    recoverySecret,
    contactValue
  };
}

function parseRecoveryAdministrationBody(
  body: unknown,
  allowOneTimeSecret: boolean
): RecoveryAdministrationResponse | undefined {
  if (!isRecord(body) || containsUnsafeRecoveryAdministrationDisclosure(body, allowOneTimeSecret)) {
    return undefined;
  }

  const status = body['status'];
  const affectedCount = safeInteger(body['affectedCount'], 0);
  const contactPresent = body['contactPresent'];
  const activeRecovery = body['activeRecovery'];
  const totpRebindRequired = body['totpRebindRequired'];
  const expiresAt = optionalSafeString(body, 'expiresAt', 64);
  if (status !== 'SUCCESS'
      || affectedCount === undefined
      || typeof contactPresent !== 'boolean'
      || typeof activeRecovery !== 'boolean'
      || typeof totpRebindRequired !== 'boolean'
      || expiresAt === false) {
    return undefined;
  }

  return {
    status,
    affectedCount,
    contactPresent,
    activeRecovery,
    totpRebindRequired,
    expiresAt
  };
}

export function parseSubjectInventoryResponse(body: unknown): SubjectInventoryResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'SUCCESS' || !Array.isArray(body['subjects'])) {
    return undefined;
  }
  if (containsUnsafeSecurityAdminDisclosure(body)) {
    return undefined;
  }

  const subjects: SubjectSummary[] = [];
  for (const subject of body['subjects']) {
    const parsed = parseSubjectSummary(subject);
    if (parsed === undefined) {
      return undefined;
    }
    subjects.push(parsed);
  }
  return {
    status: 'SUCCESS',
    subjects
  };
}

export function parseGroupInventoryResponse(body: unknown): GroupInventoryResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'SUCCESS' || !Array.isArray(body['groups'])) {
    return undefined;
  }
  if (containsUnsafeSecurityAdminDisclosure(body)) {
    return undefined;
  }

  const groups: GroupSummary[] = [];
  for (const group of body['groups']) {
    const parsed = parseGroupSummary(group);
    if (parsed === undefined) {
      return undefined;
    }
    groups.push(parsed);
  }
  return {
    status: 'SUCCESS',
    groups
  };
}

export function parseRoleInventoryResponse(body: unknown): RoleInventoryResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'SUCCESS' || !Array.isArray(body['roles'])) {
    return undefined;
  }
  if (containsUnsafeSecurityAdminDisclosure(body)) {
    return undefined;
  }

  const roles: RoleSummary[] = [];
  for (const role of body['roles']) {
    const parsed = parseRoleSummary(role);
    if (parsed === undefined) {
      return undefined;
    }
    roles.push(parsed);
  }
  return {
    status: 'SUCCESS',
    roles
  };
}

export function parsePermissionCatalogResponse(body: unknown): PermissionCatalogResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'SUCCESS') {
    return undefined;
  }
  if (containsUnsafeSecurityAdminDisclosure(body)) {
    return undefined;
  }
  const permissions = parseSafeStringArray(body['permissions'], 128);
  if (!permissions) {
    return undefined;
  }
  return {
    status: 'SUCCESS',
    permissions
  };
}

export function parseDocumentServerPermissionPolicyResponse(
  body: unknown
): DocumentServerPermissionPolicyResponse | undefined {
  if (!isRecord(body)
      || body['status'] !== 'SUCCESS'
      || !Array.isArray(body['grants'])
      || containsUnsafeDocumentServerPolicyDisclosure(body)) {
    return undefined;
  }
  const domainId = safeBoundedString(body['domainId'], 64);
  const enabled = body['enabled'];
  const generation = safeInteger(body['generation'], 0);
  const policyFingerprint = safeFingerprint(body['policyFingerprint']);
  const grantCount = safeInteger(body['grantCount'], 0);
  const requestId = safeBoundedString(body['requestId'], 128);
  const correlationId = safeBoundedString(body['correlationId'], 128);
  if (!domainId
      || typeof enabled !== 'boolean'
      || generation === undefined
      || !policyFingerprint
      || grantCount === undefined
      || grantCount !== body['grants'].length
      || body['grants'].length > 256
      || !requestId
      || !correlationId) {
    return undefined;
  }
  const grants: DocumentServerPermissionGrant[] = [];
  for (const item of body['grants']) {
    const parsed = parseDocumentServerPermissionGrant(item);
    if (parsed === undefined) {
      return undefined;
    }
    grants.push(parsed);
  }
  return {
    status: 'SUCCESS',
    domainId,
    enabled,
    generation,
    policyFingerprint,
    grantCount,
    grants,
    requestId,
    correlationId
  };
}

export function parseIndexSecurityInventoryResponse(body: unknown): IndexSecurityInventoryResponse | undefined {
  if (!isRecord(body) || body['status'] !== 'SUCCESS' || !Array.isArray(body['indexes'])) {
    return undefined;
  }
  if (containsUnsafeIndexSecurityDisclosure(body)) {
    return undefined;
  }

  const indexes: IndexSecuritySummary[] = [];
  for (const index of body['indexes']) {
    const parsed = parseIndexSecuritySummary(index);
    if (parsed === undefined) {
      return undefined;
    }
    indexes.push(parsed);
  }
  return {
    status: 'SUCCESS',
    indexes
  };
}

export function parseSearchResponse(body: unknown): SearchResponse | undefined {
  if (!isRecord(body) || !Array.isArray(body['hits'])) {
    return undefined;
  }

  const requestId = safeString(body['requestId']);
  const correlationId = safeString(body['correlationId']);
  const indexId = safeString(body['indexId']);
  const offset = safeInteger(body['offset'], 0);
  const limit = safeInteger(body['limit'], 1);
  const returnedCount = safeInteger(body['returnedCount'], 0);
  const resultWindowLimit = safeInteger(body['resultWindowLimit'], 1);
  const totalCountDisclosure = parseTotalCountDisclosure(body['totalCountDisclosure']);
  if (!requestId
      || !correlationId
      || !indexId
      || offset === undefined
      || limit === undefined
      || returnedCount === undefined
      || resultWindowLimit === undefined
      || totalCountDisclosure === undefined) {
    return undefined;
  }

  const totalCount = body['totalCount'] === undefined ? undefined : safeInteger(body['totalCount'], 0);
  if (body['totalCount'] !== undefined && totalCount === undefined) {
    return undefined;
  }

  const hits: SearchHit[] = [];
  for (const hit of body['hits']) {
    const parsed = parseSearchHit(hit);
    if (parsed === undefined) {
      return undefined;
    }
    hits.push(parsed);
  }
  if (hits.length !== returnedCount) {
    return undefined;
  }

  return {
    requestId,
    correlationId,
    indexId,
    offset,
    limit,
    returnedCount,
    resultWindowLimit,
    totalCountDisclosure,
    totalCount,
    hits
  };
}

function parseVisibleIndexSummary(value: unknown): VisibleIndexSummary | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  const indexId = safeString(value['indexId']);
  const state = safeString(value['state']);
  const maySearch = value['maySearch'];
  const searchUnavailableReason = parseSearchUnavailableReason(value['searchUnavailableReason']);
  if (!indexId || !state || typeof maySearch !== 'boolean') {
    return undefined;
  }
  if (value['searchUnavailableReason'] !== undefined && searchUnavailableReason === undefined) {
    return undefined;
  }

  return {
    indexId,
    state,
    maySearch,
    searchUnavailableReason
  };
}

function parseSubjectSummary(value: unknown): SubjectSummary | undefined {
  if (!isRecord(value) || containsUnsafeSecurityAdminDisclosure(value)) {
    return undefined;
  }

  const subjectId = safeString(value['subjectId']);
  const enabled = value['enabled'];
  const displayName = safeString(value['displayName']);
  const securityDomainId = safeString(value['securityDomainId']);
  const maxClearanceLabel = safeString(value['maxClearanceLabel']);
  const maxClearanceRank = safeInteger(value['maxClearanceRank'], 0);
  const compartments = parseSafeStringArray(value['compartments'], 128);
  const integrityLabel = safeString(value['integrityLabel']);
  const integrityRank = safeInteger(value['integrityRank'], 0);
  const roleIds = parseSafeStringArray(value['roleIds'], 128);
  const groupIds = parseSafeStringArray(value['groupIds'], 128);
  if (!subjectId
      || typeof enabled !== 'boolean'
      || !displayName
      || !securityDomainId
      || !maxClearanceLabel
      || maxClearanceRank === undefined
      || compartments === undefined
      || !integrityLabel
      || integrityRank === undefined
      || roleIds === undefined
      || groupIds === undefined) {
    return undefined;
  }

  return {
    subjectId,
    enabled,
    displayName,
    securityDomainId,
    maxClearanceLabel,
    maxClearanceRank,
    compartments,
    integrityLabel,
    integrityRank,
    roleIds,
    groupIds
  };
}

function parseGroupSummary(value: unknown): GroupSummary | undefined {
  if (!isRecord(value) || containsUnsafeSecurityAdminDisclosure(value)) {
    return undefined;
  }

  const groupId = safeString(value['groupId']);
  const enabled = value['enabled'];
  const displayName = safeString(value['displayName']);
  const memberSubjectIds = parseSafeStringArray(value['memberSubjectIds'], 128);
  if (!groupId || typeof enabled !== 'boolean' || !displayName || memberSubjectIds === undefined) {
    return undefined;
  }

  return {
    groupId,
    enabled,
    displayName,
    memberSubjectIds
  };
}

function parseRoleSummary(value: unknown): RoleSummary | undefined {
  if (!isRecord(value) || containsUnsafeSecurityAdminDisclosure(value)) {
    return undefined;
  }

  const roleId = safeString(value['roleId']);
  const enabled = value['enabled'];
  const displayName = safeString(value['displayName']);
  const permissions = parseSafeStringArray(value['permissions'], 128);
  if (!roleId || typeof enabled !== 'boolean' || !displayName || permissions === undefined) {
    return undefined;
  }

  return {
    roleId,
    enabled,
    displayName,
    permissions
  };
}

function parseDocumentServerPermissionGrant(value: unknown): DocumentServerPermissionGrant | undefined {
  if (!isRecord(value) || containsUnsafeDocumentServerPolicyDisclosure(value)) {
    return undefined;
  }

  const principalType = parseDocumentServerPermissionPrincipalType(value['principalType']);
  const principalId = safeBoundedString(value['principalId'], 128);
  const enabled = value['enabled'] === undefined ? undefined : value['enabled'];
  const permissions = parseDocumentServerPermissionNames(value['permissions']);
  if (principalType === undefined
      || !principalId
      || enabled !== undefined && typeof enabled !== 'boolean'
      || permissions === undefined) {
    return undefined;
  }

  return {
    principalType,
    principalId,
    enabled,
    permissions
  };
}

function parseIndexSecuritySummary(value: unknown): IndexSecuritySummary | undefined {
  if (!isRecord(value) || containsUnsafeIndexSecurityDisclosure(value)) {
    return undefined;
  }

  const indexId = safeString(value['indexId']);
  const ownerSubjectId = safeString(value['ownerSubjectId']);
  const state = safeString(value['state']);
  const aclEntries = parseIndexAclSummaries(value['aclEntries']);
  const confidentiality = parseIndexConfidentialitySummary(value['confidentiality']);
  const integrity = parseIndexIntegritySummary(value['integrity']);
  const conflict = parseIndexConflictSummary(value['conflict']);
  const acceptedAuthentication = parseIndexAcceptedAuthenticationSummary(value['acceptedAuthentication']);
  const confidentialityLevels = parseAuthorizationLevelSummaries(value['confidentialityLevels']);
  const integrityLevels = parseAuthorizationLevelSummaries(value['integrityLevels']);
  if (!indexId
      || !ownerSubjectId
      || !state
      || aclEntries === undefined
      || confidentiality === undefined
      || integrity === undefined
      || conflict === undefined
      || acceptedAuthentication === undefined
      || confidentialityLevels === undefined
      || integrityLevels === undefined) {
    return undefined;
  }

  return {
    indexId,
    ownerSubjectId,
    state,
    aclEntries,
    confidentiality,
    integrity,
    conflict,
    acceptedAuthentication,
    confidentialityLevels,
    integrityLevels
  };
}

function parseIndexAclSummaries(value: unknown): readonly IndexAclSummary[] | undefined {
  if (!Array.isArray(value)) {
    return undefined;
  }
  const entries: IndexAclSummary[] = [];
  for (const entry of value) {
    if (!isRecord(entry) || containsUnsafeIndexSecurityDisclosure(entry)) {
      return undefined;
    }
    const principalKind = safeString(entry['principalKind']);
    const principalId = safeString(entry['principalId']);
    const permissions = parseSafeStringArray(entry['permissions'], 128);
    const enabled = entry['enabled'];
    if (!principalKind || !principalId || permissions === undefined || typeof enabled !== 'boolean') {
      return undefined;
    }
    entries.push({
      principalKind,
      principalId,
      permissions,
      enabled
    });
  }
  return entries;
}

function parseIndexConfidentialitySummary(value: unknown): IndexConfidentialitySummary | undefined {
  if (!isRecord(value) || containsUnsafeIndexSecurityDisclosure(value)) {
    return undefined;
  }
  const classificationLevel = safeString(value['classificationLevel']);
  const classificationRank = safeInteger(value['classificationRank'], 0);
  const compartments = parseSafeStringArray(value['compartments'], 128);
  const policyEnabled = value['policyEnabled'];
  const readRule = safeString(value['readRule']);
  const writeRule = safeString(value['writeRule']);
  const compartmentRule = safeString(value['compartmentRule']);
  if (!classificationLevel
      || classificationRank === undefined
      || compartments === undefined
      || typeof policyEnabled !== 'boolean'
      || !readRule
      || !writeRule
      || !compartmentRule) {
    return undefined;
  }
  return {
    classificationLevel,
    classificationRank,
    compartments,
    policyEnabled,
    readRule,
    writeRule,
    compartmentRule
  };
}

function parseIndexIntegritySummary(value: unknown): IndexIntegritySummary | undefined {
  if (!isRecord(value) || containsUnsafeIndexSecurityDisclosure(value)) {
    return undefined;
  }
  const integrityLevel = safeString(value['integrityLevel']);
  const integrityRank = safeInteger(value['integrityRank'], 0);
  const trustedIngestRequired = value['trustedIngestRequired'];
  const allowedIngestProfiles = parseSafeStringArray(value['allowedIngestProfiles'], 128);
  const policyEnabled = value['policyEnabled'];
  const readRule = safeString(value['readRule']);
  const writeRule = safeString(value['writeRule']);
  if (!integrityLevel
      || integrityRank === undefined
      || typeof trustedIngestRequired !== 'boolean'
      || allowedIngestProfiles === undefined
      || typeof policyEnabled !== 'boolean'
      || !readRule
      || !writeRule) {
    return undefined;
  }
  return {
    integrityLevel,
    integrityRank,
    trustedIngestRequired,
    allowedIngestProfiles,
    policyEnabled,
    readRule,
    writeRule
  };
}

function parseIndexConflictSummary(value: unknown): IndexConflictSummary | undefined {
  if (!isRecord(value) || containsUnsafeIndexSecurityDisclosure(value)) {
    return undefined;
  }
  const conflictClass = safeString(value['conflictClass']);
  const conflictGroup = safeString(value['conflictGroup']);
  const policyEnabled = value['policyEnabled'];
  if (!conflictClass || !conflictGroup || typeof policyEnabled !== 'boolean') {
    return undefined;
  }
  return {
    conflictClass,
    conflictGroup,
    policyEnabled
  };
}

function parseIndexAcceptedAuthenticationSummary(value: unknown): IndexAcceptedAuthenticationSummary | undefined {
  if (!isRecord(value) || containsUnsafeIndexSecurityDisclosure(value)) {
    return undefined;
  }
  const allowedProviderIds = parseSafeStringArray(value['allowedProviderIds'], 128);
  const allowedProviderKindIds = parseSafeStringArray(value['allowedProviderKindIds'], 128);
  const allowedAuthenticationMethods = parseSafeStringArray(value['allowedAuthenticationMethods'], 128);
  const allowedEvidenceSchemaIds = parseSafeStringArray(value['allowedEvidenceSchemaIds'], 128);
  const minimumAssuranceRank = safeInteger(value['minimumAssuranceRank'], 0);
  const requireMfa = value['requireMfa'];
  const allowDevelopmentProviders = value['allowDevelopmentProviders'];
  const requireProductionEligibleProvider = value['requireProductionEligibleProvider'];
  const rejectPublicProviders = value['rejectPublicProviders'];
  const serviceOnly = value['serviceOnly'];
  if (allowedProviderIds === undefined
      || allowedProviderKindIds === undefined
      || allowedAuthenticationMethods === undefined
      || allowedEvidenceSchemaIds === undefined
      || minimumAssuranceRank === undefined
      || typeof requireMfa !== 'boolean'
      || typeof allowDevelopmentProviders !== 'boolean'
      || typeof requireProductionEligibleProvider !== 'boolean'
      || typeof rejectPublicProviders !== 'boolean'
      || typeof serviceOnly !== 'boolean') {
    return undefined;
  }
  return {
    allowedProviderIds,
    allowedProviderKindIds,
    allowedAuthenticationMethods,
    allowedEvidenceSchemaIds,
    minimumAssuranceRank,
    requireMfa,
    allowDevelopmentProviders,
    requireProductionEligibleProvider,
    rejectPublicProviders,
    serviceOnly
  };
}

function parseAuthorizationLevelSummaries(value: unknown): readonly AuthorizationLevelSummary[] | undefined {
  if (!Array.isArray(value)) {
    return undefined;
  }
  const levels: AuthorizationLevelSummary[] = [];
  for (const level of value) {
    if (!isRecord(level) || containsUnsafeIndexSecurityDisclosure(level)) {
      return undefined;
    }
    const levelId = safeBoundedString(level['levelId'], 128);
    const rank = safeInteger(level['rank'], 0);
    const enabled = level['enabled'];
    if (!levelId || rank === undefined || typeof enabled !== 'boolean') {
      return undefined;
    }
    levels.push({
      levelId,
      rank,
      enabled
    });
  }
  return levels;
}

function parseOperationalComponent(value: unknown): OperationalComponent | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  const component = safeString(value['component']);
  const state = safeString(value['state']);
  const reason = safeString(value['reason']);
  const count = safeInteger(value['count'], 0);
  if (!component || !state || !reason || count === undefined) {
    return undefined;
  }

  return {
    component,
    state,
    reason,
    count
  };
}

function parseSearchHit(value: unknown): SearchHit | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  const rank = safeInteger(value['rank'], 1);
  const fallbackText = safeString(value['fallbackText']);
  const displayMetadata = parseSearchDisplayMetadata(value['displayMetadata']);
  const documentKeyMarker = value['documentKeyMarker'];
  const score = value['score'] === undefined ? undefined : safeString(value['score']);
  if (rank === undefined || !fallbackText || displayMetadata === undefined) {
    return undefined;
  }
  if (documentKeyMarker !== undefined && documentKeyMarker !== 'DOCUMENT_KEY_PRESENT') {
    return undefined;
  }
  if (value['score'] !== undefined && score === undefined) {
    return undefined;
  }

  return {
    rank,
    fallbackText,
    documentKeyMarker,
    score,
    displayMetadata
  };
}

function parseSearchDisplayMetadata(value: unknown): SearchDisplayMetadata | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  const state = parseSearchDisplayMetadataState(value['state']);
  if (!state) {
    return undefined;
  }
  const profile = value['profile'];
  if (profile !== undefined
      && profile !== 'egothor.search-result.v1'
      && profile !== 'egothor.search-result.v2') {
    return undefined;
  }

  const url = optionalSafeString(value, 'url', 2048);
  const title = optionalSafeString(value, 'title', 160);
  const description = optionalSafeString(value, 'description', 320);
  const source = optionalSafeString(value, 'source', 120);
  const modifiedAt = optionalSafeString(value, 'modifiedAt', 64);
  const contentType = optionalSafeString(value, 'contentType', 80);
  if (url === false
      || title === false
      || description === false
      || source === false
      || modifiedAt === false
      || contentType === false) {
    return undefined;
  }

  const warnings = parseSearchDisplayMetadataWarnings(value['warnings']);
  if (value['warnings'] !== undefined && warnings === undefined) {
    return undefined;
  }

  return {
    state,
    profile,
    url,
    title,
    description,
    source,
    modifiedAt,
    contentType,
    warnings
  };
}

function parseSessionSubjectSummary(value: unknown): SessionSubjectSummary | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  const subjectId = safeString(value['subjectId']);
  if (!subjectId) {
    return undefined;
  }

  return {
    subjectId
  };
}

function parseAuthLocalLoginCapability(value: unknown): AuthLocalLoginCapability | undefined {
  if (!isRecord(value)) {
    return undefined;
  }
  const enabled = value['enabled'];
  const usernamePassword = value['usernamePassword'];
  const totp = parseAuthTotpCapability(value['totp']);
  if (typeof enabled !== 'boolean' || typeof usernamePassword !== 'boolean' || totp === undefined) {
    return undefined;
  }
  return {
    enabled,
    usernamePassword,
    totp
  };
}

function parseAuthBrowserSessionCapability(value: unknown): AuthBrowserSessionCapability | undefined {
  if (!isRecord(value)) {
    return undefined;
  }
  const enabled = value['enabled'];
  const defaultLifetimeSeconds = safeInteger(value['defaultLifetimeSeconds'], 0);
  if (typeof enabled !== 'boolean' || defaultLifetimeSeconds === undefined) {
    return undefined;
  }
  return {
    enabled,
    defaultLifetimeSeconds
  };
}

function parseAuthRecoveryCapability(value: unknown): AuthRecoveryCapability | undefined {
  if (!isRecord(value)) {
    return undefined;
  }
  const adminIssuedCompletion = value['adminIssuedCompletion'];
  const selfServiceRequest = value['selfServiceRequest'];
  const selfServiceRequestState = parseAuthRecoverySelfServiceRequestState(value['selfServiceRequestState']);
  const passwordCompletion = value['passwordCompletion'];
  const totpCompletion = value['totpCompletion'];
  const elevatedAccountRequiresAdminRecovery = value['elevatedAccountRequiresAdminRecovery'];
  const userMessageCode = parseAuthRecoveryUserMessageCode(value['userMessageCode']);
  if (typeof adminIssuedCompletion !== 'boolean'
      || typeof selfServiceRequest !== 'boolean'
      || selfServiceRequestState === undefined
      || typeof passwordCompletion !== 'boolean'
      || typeof totpCompletion !== 'boolean'
      || typeof elevatedAccountRequiresAdminRecovery !== 'boolean'
      || userMessageCode === undefined) {
    return undefined;
  }

  return {
    adminIssuedCompletion,
    selfServiceRequest,
    selfServiceRequestState,
    passwordCompletion,
    totpCompletion,
    elevatedAccountRequiresAdminRecovery,
    userMessageCode
  };
}

function parseAuthExternalIdentityCapability(value: unknown): AuthExternalIdentityCapability | undefined {
  if (!isRecord(value) || typeof value['enabled'] !== 'boolean' || !Array.isArray(value['providers'])) {
    return undefined;
  }
  const providers: AuthExternalIdentityProviderSummary[] = [];
  for (const provider of value['providers']) {
    const parsed = parseAuthExternalIdentityProviderSummary(provider);
    if (parsed === undefined) {
      return undefined;
    }
    providers.push(parsed);
  }
  return {
    enabled: value['enabled'],
    providers
  };
}

function parseAuthExternalIdentityProviderSummary(value: unknown): AuthExternalIdentityProviderSummary | undefined {
  if (!isRecord(value)) {
    return undefined;
  }
  const providerKind = parseAuthExternalIdentityProviderKind(value['providerKind']);
  if (providerKind === undefined) {
    return undefined;
  }
  const providerId = value['providerId'] === undefined ? undefined : safeKeyText(value['providerId'], 64);
  const providerFamily = value['providerFamily'] === undefined
    ? undefined
    : parseAuthExternalIdentityProviderFamily(value['providerFamily']);
  const displayName = value['displayName'] === undefined ? undefined : safeExternalIdentityText(value['displayName'], 80);
  const configured = value['configured'] === undefined ? undefined : safeBoolean(value['configured']);
  const enabled = value['enabled'] === undefined ? undefined : safeBoolean(value['enabled']);
  const loginPath = value['loginPath'] === undefined ? undefined : safeSameOriginLoginPath(value['loginPath']);
  const disabledReasonCode = value['disabledReasonCode'] === undefined
    ? undefined
    : parseAuthExternalIdentityProviderDisabledReason(value['disabledReasonCode']);
  if ((value['providerId'] !== undefined && providerId === undefined)
      || (value['providerFamily'] !== undefined && providerFamily === undefined)
      || (value['displayName'] !== undefined && displayName === undefined)
      || (value['configured'] !== undefined && configured === undefined)
      || (value['enabled'] !== undefined && enabled === undefined)
      || (value['loginPath'] !== undefined && loginPath === undefined)
      || (value['disabledReasonCode'] !== undefined && disabledReasonCode === undefined)) {
    return undefined;
  }
  if (enabled === true && loginPath === undefined) {
    return undefined;
  }
  return {
    providerKind,
    providerId,
    providerFamily,
    displayName,
    configured,
    enabled,
    loginPath,
    disabledReasonCode
  };
}

function parseAuthApiKeyCapability(value: unknown): AuthApiKeyCapability | undefined {
  if (!isRecord(value) || typeof value['browserLoginSupported'] !== 'boolean') {
    return undefined;
  }
  return {
    browserLoginSupported: value['browserLoginSupported']
  };
}

function parseAuthTrustedProxyMtlsCapability(value: unknown): AuthTrustedProxyMtlsCapability | undefined {
  if (!isRecord(value) || typeof value['supported'] !== 'boolean') {
    return undefined;
  }
  return {
    supported: value['supported']
  };
}

function parseSessionStatusState(value: unknown): SessionStatusState | undefined {
  if (value === 'ANONYMOUS' || value === 'AUTHENTICATED' || value === 'UNAVAILABLE') {
    return value;
  }
  return undefined;
}

function parseAuthenticationMethodFamily(value: unknown): AuthenticationMethodFamily | undefined {
  if (value === 'API_KEY'
      || value === 'TRUSTED_PROXY_MTLS'
      || value === 'LOCAL_PASSWORD_MFA'
      || value === 'EXTERNAL_OIDC'
      || value === 'EXTERNAL_SAML'
      || value === 'DEVELOPMENT_TRUSTED'
      || value === 'UNKNOWN') {
    return value;
  }
  return 'UNKNOWN';
}

function parseAuthTotpCapability(value: unknown): AuthTotpCapability | undefined {
  if (value === 'REQUIRED' || value === 'OPTIONAL' || value === 'SUPPORTED' || value === 'DISABLED') {
    return value;
  }
  return undefined;
}

function parseAuthRecoverySelfServiceRequestState(value: unknown): AuthRecoverySelfServiceRequestState | undefined {
  if (value === 'ENABLED' || value === 'DISABLED' || value === 'UNAVAILABLE_MISSING_DELIVERY') {
    return value;
  }
  return undefined;
}

function parseAuthRecoveryUserMessageCode(value: unknown): AuthRecoveryUserMessageCode | undefined {
  if (value === 'ADMIN_ISSUED_RECOVERY_ONLY'
      || value === 'SELF_SERVICE_RECOVERY_AVAILABLE'
      || value === 'SELF_SERVICE_UNAVAILABLE_MISSING_DELIVERY') {
    return value;
  }
  return undefined;
}

function parseRecoveryCompletionStatus(value: unknown): RecoveryCompletionStatus | undefined {
  if (value === 'PASSWORD_RESET' || value === 'TOTP_REBOUND') {
    return value;
  }
  return undefined;
}

function parseIndexLifecycleMutationStatus(value: unknown): IndexLifecycleMutationStatus | undefined {
  if (value === 'CREATED'
      || value === 'OPENED'
      || value === 'CLOSED'
      || value === 'AUTOSTART_ENABLED'
      || value === 'AUTOSTART_DISABLED') {
    return value;
  }
  return undefined;
}

function parseDocumentServerPermissionPrincipalType(
  value: unknown
): DocumentServerPermissionPrincipalType | undefined {
  if (value === 'SUBJECT' || value === 'GROUP' || value === 'ROLE') {
    return value;
  }
  return undefined;
}

function parseDocumentServerPermissionName(value: unknown): DocumentServerPermissionName | undefined {
  for (const permissionName of documentServerPermissionNames) {
    if (value === permissionName) {
      return permissionName;
    }
  }
  return undefined;
}

function parseAuthExternalIdentityProviderKind(value: unknown): AuthExternalIdentityProviderKind | undefined {
  if (value === 'OIDC' || value === 'SAML' || value === 'TRUSTED_PROXY') {
    return value;
  }
  return undefined;
}

function parseAuthExternalIdentityProviderFamily(value: unknown): AuthExternalIdentityProviderFamily | undefined {
  if (value === 'MICROSOFT_ENTRA'
      || value === 'GOOGLE'
      || value === 'GENERIC_OIDC'
      || value === 'SAML'
      || value === 'UNKNOWN') {
    return value;
  }
  return undefined;
}

function parseAuthExternalIdentityProviderDisabledReason(
  value: unknown
): AuthExternalIdentityProviderDisabledReason | undefined {
  if (value === 'NONE' || value === 'NOT_CONFIGURED' || value === 'UNAVAILABLE') {
    return value;
  }
  return undefined;
}

function safeBoolean(value: unknown): boolean | undefined {
  return typeof value === 'boolean' ? value : undefined;
}

function optionalBoolean(value: unknown, fallback: boolean): boolean | undefined {
  if (value === undefined) {
    return fallback;
  }
  return safeBoolean(value);
}

function containsUnsafeRecoveryDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'subjectId',
    'username',
    'canonicalUsername',
    'contact',
    'contactAddress',
    'deliveryTarget',
    'provider',
    'smtpHost',
    'recoverySecret',
    'transactionToken',
    'resetToken',
    'totpMaterial',
    'totpSeed',
    'policyReason',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeRecoveryConfirmDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'subjectId',
    'username',
    'canonicalUsername',
    'contact',
    'contactAddress',
    'deliveryTarget',
    'provider',
    'smtpHost',
    'recoverySecret',
    'resetToken',
    'totpMaterial',
    'totpSeed',
    'policyReason',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeRecoveryCompletionDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'subjectId',
    'username',
    'canonicalUsername',
    'contact',
    'contactAddress',
    'deliveryTarget',
    'provider',
    'smtpHost',
    'recoverySecret',
    'transactionToken',
    'resetToken',
    'passwordRecoveryToken',
    'totpRecoveryToken',
    'passwordResetToken',
    'totpResetToken',
    'policyReason',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeIndexLifecycleDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'path',
    'filesystemPath',
    'descriptorJson',
    'manifest',
    'current',
    'ownerSubjectId',
    'role',
    'roles',
    'group',
    'groups',
    'claims',
    'token',
    'apiKey',
    'policyReason',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeAdminOperationDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'path',
    'filesystemPath',
    'descriptorJson',
    'manifest',
    'current',
    'ownerSubjectId',
    'role',
    'roles',
    'group',
    'groups',
    'claims',
    'token',
    'apiKey',
    'secret',
    'policyReason',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeActiveRequestDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'authorization',
    'headers',
    'rawHeaders',
    'body',
    'rawBody',
    'query',
    'rawQuery',
    'path',
    'filesystemPath',
    'providerSecret',
    'certificateMaterial',
    'claims',
    'role',
    'roles',
    'group',
    'groups',
    'permissions',
    'token',
    'apiKey',
    'secret',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeAuditDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'authorization',
    'headers',
    'rawHeaders',
    'body',
    'rawBody',
    'query',
    'rawQuery',
    'documentKey',
    'documentText',
    'documentBody',
    'fieldValue',
    'metadata',
    'rawMetadata',
    'externalEvidence',
    'rawEvidence',
    'certificate',
    'certificateMaterial',
    'credential',
    'password',
    'totpSecret',
    'recoverySecret',
    'providerSecret',
    'path',
    'filesystemPath',
    'auditJsonl',
    'canonicalJson',
    'canonicalLine',
    'chainState',
    'hashChain',
    'previousHash',
    'currentHash',
    'claims',
    'rawClaims',
    'role',
    'roles',
    'group',
    'groups',
    'permissions',
    'policyInternals',
    'token',
    'apiKey',
    'secret',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafePipelineDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'authorization',
    'headers',
    'rawHeaders',
    'body',
    'rawBody',
    'query',
    'rawQuery',
    'path',
    'filesystemPath',
    'className',
    'implementationClass',
    'script',
    'jar',
    'jarUrl',
    'pluginUrl',
    'serviceLoader',
    'resourceUrl',
    'networkUrl',
    'filePath',
    'absolutePath',
    'providerSecret',
    'certificateMaterial',
    'claims',
    'role',
    'roles',
    'group',
    'groups',
    'permissions',
    'tokenMaterial',
    'apiKey',
    'secret',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafePipelineDescriptorDisclosure(body: Record<string, unknown>): boolean {
  return containsUnsafePipelineDisclosure(body)
      || 'componentOptions' in body
      || 'stopwordsRef' in body
      || 'synonymsRef' in body
      || 'charMapRef' in body;
}

function containsUnsafeSecurityAdminDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'path',
    'filesystemPath',
    'manifest',
    'current',
    'claims',
    'rawClaims',
    'certificate',
    'certificateMaterial',
    'evidence',
    'rawEvidence',
    'token',
    'apiKey',
    'secret',
    'credential',
    'password',
    'recoverySecret',
    'totpSeed',
    'providerSecret',
    'policyReason',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeIndexSecurityDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'path',
    'filesystemPath',
    'descriptorJson',
    'manifest',
    'current',
    'claims',
    'rawClaims',
    'certificate',
    'certificateMaterial',
    'evidence',
    'rawEvidence',
    'token',
    'apiKey',
    'secret',
    'credential',
    'password',
    'providerSecret',
    'policyReason',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeDocumentServerPolicyDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'path',
    'filesystemPath',
    'kappaPath',
    'kernelLocator',
    'claims',
    'rawClaims',
    'payloadJson',
    'claimsJson',
    'token',
    'rawToken',
    'accessToken',
    'bearer',
    'authorization',
    'cookie',
    'privateKey',
    'secret',
    'credential',
    'password',
    'rawEvidence',
    'sourceUrl',
    'policyInternals',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeKeyProviderDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'authorization',
    'headers',
    'rawHeaders',
    'body',
    'rawBody',
    'query',
    'rawQuery',
    'rawKey',
    'rawKeyMaterial',
    'keyMaterial',
    'plaintextKey',
    'secretKey',
    'privateKey',
    'source',
    'sourcePayload',
    'providerPath',
    'providerMetadata',
    'providerSecret',
    'custodyPath',
    'keyringPath',
    'kmsInternalId',
    'hsmInternalId',
    'fingerprint',
    'verificationValue',
    'externalEvidence',
    'rawEvidence',
    'certificate',
    'certificateMaterial',
    'credential',
    'password',
    'totpSecret',
    'recoverySecret',
    'path',
    'filesystemPath',
    'claims',
    'rawClaims',
    'role',
    'roles',
    'group',
    'groups',
    'permissions',
    'policyInternals',
    'token',
    'apiKey',
    'secret',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeApiKeyDisclosure(
  body: Record<string, unknown>,
  allowOneTimeSecret = false
): boolean {
  for (const name of [
    'authorization',
    'headers',
    'rawHeaders',
    'body',
    'rawBody',
    'query',
    'rawQuery',
    'rawApiKey',
    'rawToken',
    'bearerToken',
    'token',
    'verifier',
    'verifierValue',
    'salt',
    'hash',
    'digest',
    'verificationSecretRef',
    'providerSecret',
    'providerPath',
    'custodyPath',
    'keyringPath',
    'certificate',
    'certificateMaterial',
    'externalEvidence',
    'rawClaims',
    'password',
    'totpSecret',
    'recoverySecret',
    'filesystemPath',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return !allowOneTimeSecret && 'oneTimeSecret' in body;
}

function containsUnsafeBrowserSessionDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'authorization',
    'headers',
    'rawHeaders',
    'cookie',
    'cookies',
    'setCookie',
    'rawCookie',
    'body',
    'rawBody',
    'query',
    'rawQuery',
    'token',
    'rawToken',
    'sessionToken',
    'digest',
    'tokenDigest',
    'password',
    'totpSecret',
    'totpMaterial',
    'recoverySecret',
    'externalEvidence',
    'rawEvidence',
    'claims',
    'rawClaims',
    'providerSecret',
    'certificate',
    'certificateMaterial',
    'path',
    'filesystemPath',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function containsUnsafeRecoveryAdministrationDisclosure(
  body: Record<string, unknown>,
  allowOneTimeSecret: boolean
): boolean {
  for (const name of [
    'authorization',
    'headers',
    'rawHeaders',
    'body',
    'rawBody',
    'query',
    'rawQuery',
    'password',
    'totpSecret',
    'totpMaterial',
    'transactionToken',
    'resetToken',
    'passwordRecoveryToken',
    'totpRecoveryToken',
    'externalEvidence',
    'rawEvidence',
    'claims',
    'rawClaims',
    'providerSecret',
    'certificate',
    'certificateMaterial',
    'path',
    'filesystemPath',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return !allowOneTimeSecret && ('recoverySecret' in body || 'contactValue' in body);
}

function containsUnsafeExternalIdentityDisclosure(body: Record<string, unknown>): boolean {
  for (const name of [
    'authorization',
    'headers',
    'rawHeaders',
    'body',
    'rawBody',
    'query',
    'rawQuery',
    'rawEvidence',
    'externalEvidence',
    'evidence',
    'rawClaims',
    'claims',
    'claimValues',
    'token',
    'accessToken',
    'idToken',
    'refreshToken',
    'apiKey',
    'credential',
    'password',
    'totpSecret',
    'recoverySecret',
    'providerSecret',
    'clientSecret',
    'certificate',
    'certificateMaterial',
    'rawCertificate',
    'certificatePem',
    'privateKey',
    'trustStorePath',
    'providerPath',
    'path',
    'filesystemPath',
    'role',
    'roles',
    'group',
    'groups',
    'permissions',
    'policyInternals',
    'stackTrace',
    'exception'
  ]) {
    if (name in body) {
      return true;
    }
  }
  return false;
}

function parseSearchUnavailableReason(value: unknown): SearchUnavailableReason | undefined {
  if (value === 'INDEX_NOT_OPEN' || value === 'SEARCH_NOT_AVAILABLE') {
    return value;
  }
  return undefined;
}

function parseTotalCountDisclosure(value: unknown): TotalCountDisclosure | undefined {
  if (value === 'REPORTED' || value === 'CAPPED' || value === 'BUCKETED' || value === 'NOT_DISCLOSED') {
    return value;
  }
  return undefined;
}

function parseSearchDisplayMetadataState(value: unknown): SearchDisplayMetadataState | undefined {
  if (value === 'ABSENT'
      || value === 'AVAILABLE'
      || value === 'NOT_RETURNED'
      || value === 'UNSUPPORTED_FORMAT'
      || value === 'MALFORMED'
      || value === 'UNSUPPORTED_SCHEMA') {
    return value;
  }
  return undefined;
}

function parseSearchDisplayMetadataWarnings(value: unknown): readonly SearchDisplayMetadataWarning[] | undefined {
  if (value === undefined) {
    return undefined;
  }
  if (!Array.isArray(value)) {
    return undefined;
  }
  const warnings: SearchDisplayMetadataWarning[] = [];
  for (const warning of value) {
    if (warning !== 'UNSAFE_URL_REJECTED') {
      return undefined;
    }
    warnings.push(warning);
  }
  return warnings;
}

function invalidResponseError(statusCode: number) {
  return {
    title: 'Unexpected backend response',
    message: 'The backend response could not be safely interpreted by this frontend version.',
    category: 'system' as const,
    statusCode
  };
}

function safeString(value: unknown): string | undefined {
  if (typeof value !== 'string') {
    return undefined;
  }

  const trimmed = value.trim();
  if (trimmed.length === 0 || trimmed.length > 256) {
    return undefined;
  }
  return trimmed;
}

function optionalSafeString(
  object: Record<string, unknown>,
  name: string,
  maxLength: number
): string | undefined | false {
  if (object[name] === undefined) {
    return undefined;
  }
  return safeBoundedString(object[name], maxLength) ?? false;
}

function safeBoundedString(value: unknown, maxLength: number): string | undefined {
  if (typeof value !== 'string') {
    return undefined;
  }

  const trimmed = value.trim();
  if (trimmed.length === 0 || trimmed.length > maxLength) {
    return undefined;
  }
  return trimmed;
}

function safeRouteIdentifier(value: unknown): string | undefined {
  const routeIdentifier = safeBoundedString(value, 256);
  if (!routeIdentifier || routeIdentifier.includes('?') || routeIdentifier.includes('=')) {
    return undefined;
  }
  return routeIdentifier;
}

function safeSameOriginLoginPath(value: unknown): string | undefined {
  const path = safeBoundedString(value, 200);
  if (!path
      || !path.startsWith('/')
      || path.startsWith('//')
      || path.includes('\\')
      || path.includes('#')
      || path.includes('://')
      || containsSensitiveExternalIdentityText(path)) {
    return undefined;
  }
  for (let index = 0; index < path.length; index++) {
    const code = path.charCodeAt(index);
    if (code < 0x21 || code > 0x7e) {
      return undefined;
    }
  }
  return path;
}

function safeFingerprint(value: unknown): string | undefined {
  const fingerprint = safeBoundedString(value, 80);
  if (!fingerprint || !fingerprint.startsWith('sha256:')) {
    return undefined;
  }
  return fingerprint;
}

function safeInteger(value: unknown, minimum: number): number | undefined {
  if (typeof value === 'number' && Number.isInteger(value) && value >= minimum && value <= Number.MAX_SAFE_INTEGER) {
    return value;
  }
  return undefined;
}

function parsePipelineStringArray(
  value: unknown,
  maxLength: number,
  maxItems: number
): readonly string[] | undefined {
  if (!Array.isArray(value) || value.length > maxItems) {
    return undefined;
  }
  const items: string[] = [];
  for (const item of value) {
    const parsed = safePipelineText(item, maxLength);
    if (!parsed) {
      return undefined;
    }
    items.push(parsed);
  }
  return items;
}

function parseKeyStringArray(
  value: unknown,
  maxLength: number,
  maxItems: number
): readonly string[] | undefined {
  if (!Array.isArray(value) || value.length > maxItems) {
    return undefined;
  }
  const items: string[] = [];
  for (const item of value) {
    const parsed = safeKeyText(item, maxLength);
    if (!parsed) {
      return undefined;
    }
    items.push(parsed);
  }
  return items;
}

function safeKeyText(value: unknown, maxLength: number): string | undefined {
  const text = safeBoundedString(value, maxLength);
  if (!text || containsSensitiveKeyText(text)) {
    return undefined;
  }
  return text;
}

function safeApiKeyText(value: unknown, maxLength: number): string | undefined {
  const text = safeBoundedString(value, maxLength);
  if (!text || containsSensitiveApiKeyDisplayText(text)) {
    return undefined;
  }
  return text;
}

function safeApiKeyOneTimeSecret(value: unknown): string | undefined {
  const text = safeBoundedString(value, 256);
  if (!text || !/^api-key-[A-Za-z0-9-]{36}\.[A-Za-z0-9_-]{32,128}$/.test(text)) {
    return undefined;
  }
  return text;
}

function parseExternalIdentityStringArray(
  value: unknown,
  maxLength: number,
  maxItems: number
): readonly string[] | undefined {
  if (!Array.isArray(value) || value.length > maxItems) {
    return undefined;
  }
  const items: string[] = [];
  for (const item of value) {
    const parsed = safeExternalIdentityText(item, maxLength);
    if (!parsed) {
      return undefined;
    }
    items.push(parsed);
  }
  return items;
}

function safeExternalIdentityText(value: unknown, maxLength: number): string | undefined {
  const text = safeBoundedString(value, maxLength);
  if (!text || containsSensitiveExternalIdentityText(text)) {
    return undefined;
  }
  return text;
}

function safePipelineText(value: unknown, maxLength: number): string | undefined {
  const text = safeBoundedString(value, maxLength);
  if (!text || containsSensitivePipelineText(text)) {
    return undefined;
  }
  return text;
}

function safeAuditText(value: unknown, maxLength: number): string | undefined {
  const text = safeBoundedString(value, maxLength);
  if (!text || containsSensitiveAuditText(text)) {
    return undefined;
  }
  return text;
}

function containsSensitiveAuditText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('apikey')
      || lower.includes('api key')
      || lower.includes('rawquery')
      || lower.includes('raw query')
      || lower.includes('rawheader')
      || lower.includes('raw body')
      || lower.includes('documentkey')
      || lower.includes('document text')
      || lower.includes('metadata=')
      || lower.includes('externalevidence')
      || lower.includes('rawclaim')
      || lower.includes('stack trace')
      || lower.includes('providersecret')
      || lower.includes('totp')
      || lower.includes('recoverysecret')
      || lower.includes('begin certificate')
      || lower.includes('canonical json')
      || lower.includes('jsonl')
      || lower.includes('hashchain')
      || lower.includes('chainstate')
      || lower.includes('hidden-index')
      || lower.includes('hidden-subject')
      || lower.includes('file://')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitiveKeyText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('apikey')
      || lower.includes('api key')
      || lower.includes('rawkey')
      || lower.includes('raw_key')
      || lower.includes('raw key')
      || lower.includes('keymaterial')
      || lower.includes('key_material')
      || lower.includes('key material')
      || lower.includes('privatekey')
      || lower.includes('private key')
      || lower.includes('fingerprint=')
      || lower.includes('rawfingerprint')
      || lower.includes('raw fingerprint')
      || lower.includes('rawheader')
      || lower.includes('rawbody')
      || lower.includes('rawquery')
      || lower.includes('documentkey')
      || lower.includes('metadata=')
      || lower.includes('externalevidence')
      || lower.includes('rawclaim')
      || lower.includes('credential')
      || lower.includes('password')
      || lower.includes('totp')
      || lower.includes('recoverysecret')
      || lower.includes('providersecret')
      || lower.includes('custody')
      || lower.includes('keyring')
      || lower.includes('kms-internal')
      || lower.includes('hsm-internal')
      || lower.includes('begin certificate')
      || lower.includes('stack trace')
      || lower.includes('implementationclass')
      || lower.includes('hidden-provider')
      || lower.includes('hidden-key')
      || lower.includes('hidden-index')
      || lower.includes('hidden-subject')
      || lower.includes('file://')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitiveApiKeyDisplayText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('rawtoken')
      || lower.includes('raw token')
      || lower.includes('rawapikey')
      || lower.includes('raw api key')
      || lower.includes('verifiervalue')
      || lower.includes('salt=')
      || lower.includes('hash=')
      || lower.includes('digest=')
      || lower.includes('verificationsecret')
      || lower.includes('providersecret')
      || lower.includes('custody')
      || lower.includes('keyring')
      || lower.includes('fingerprint=')
      || lower.includes('begin certificate')
      || lower.includes('stack trace')
      || lower.includes('/etc/')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('hidden-provider')
      || lower.includes('hidden-key')
      || lower.includes('hidden-subject')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitiveExternalIdentityText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('rawtoken')
      || lower.includes('raw token')
      || lower.includes('access_token')
      || lower.includes('id_token')
      || lower.includes('refresh_token')
      || lower.includes('apikey')
      || lower.includes('api key')
      || lower.includes('rawheader')
      || lower.includes('raw header')
      || lower.includes('rawbody')
      || lower.includes('raw body')
      || lower.includes('rawquery')
      || lower.includes('raw query')
      || lower.includes('rawevidence')
      || lower.includes('raw evidence')
      || lower.includes('externalevidence')
      || lower.includes('external evidence')
      || lower.includes('rawclaim')
      || lower.includes('raw claim')
      || lower.includes('claimvalue')
      || lower.includes('<saml')
      || lower.includes('samlresponse')
      || lower.includes('relaystate')
      || lower.includes('assertion')
      || lower.includes('rawattribute')
      || lower.includes('raw attribute')
      || lower.includes('providersecret')
      || lower.includes('clientsecret')
      || lower.includes('password')
      || lower.includes('totp')
      || lower.includes('recoverysecret')
      || lower.includes('begin certificate')
      || lower.includes('certificate material')
      || lower.includes('private key')
      || lower.includes('truststore')
      || lower.includes('fingerprint=')
      || lower.includes('stack trace')
      || lower.includes('policyinternals')
      || lower.includes('hidden-provider')
      || lower.includes('hidden-subject')
      || lower.includes('hidden-binding')
      || lower.includes('hidden-policy')
      || lower.includes('hidden-enrollment')
      || lower.includes('file://')
      || lower.includes('/etc/')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitivePipelineText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('rawquery')
      || lower.includes('stack trace')
      || lower.includes('providersecret')
      || lower.includes('begin certificate')
      || lower.includes('<script')
      || lower.includes('pluginurl')
      || lower.includes('serviceLoader'.toLowerCase())
      || lower.includes('networkurl')
      || lower.includes('filepath')
      || lower.includes('classname')
      || lower.includes('implementationclass')
      || lower.includes('file://')
      || lower.includes('http://')
      || lower.includes('https://')
      || lower.includes('.jar')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function parsePipelineComponentKind(value: unknown): PipelineComponentKind | undefined {
  if (value === 'TOKENIZER' || value === 'CHAR_FILTER' || value === 'TOKEN_FILTER' || value === 'NORMALIZER') {
    return value;
  }
  return undefined;
}

function parseKeyProviderDiscoveryStatus(
  value: unknown
): 'CONFIGURED' | 'CONFIGURED_UNSUPPORTED' | 'UNCONFIGURED' | undefined {
  if (value === 'CONFIGURED' || value === 'CONFIGURED_UNSUPPORTED' || value === 'UNCONFIGURED') {
    return value;
  }
  return undefined;
}

function parseApiKeyLifecycleStatus(value: unknown): ApiKeyLifecycleStatus | undefined {
  if (value === 'ACTIVE' || value === 'DISABLED' || value === 'NOT_ACTIVE' || value === 'EXPIRED') {
    return value;
  }
  return undefined;
}

function parseExternalEnrollmentPolicyMode(value: unknown): ExternalEnrollmentPolicyMode | undefined {
  if (value === 'DISABLED'
      || value === 'PENDING_APPROVAL'
      || value === 'AUTO_CREATE_LOW'
      || value === 'AUTO_BIND_EXISTING_LOW') {
    return value;
  }
  return undefined;
}

function parseExternalEnrollmentMatchMode(value: unknown): ExternalEnrollmentMatchMode | undefined {
  if (value === 'ANY' || value === 'EXACT_SUBJECT_HASH') {
    return value;
  }
  return undefined;
}

function parsePendingExternalEnrollmentState(value: unknown): PendingExternalEnrollmentState | undefined {
  if (value === 'PENDING' || value === 'APPROVED' || value === 'REJECTED' || value === 'EXPIRED') {
    return value;
  }
  return undefined;
}

function parseExternalEnrollmentSimulationDecision(
  value: unknown
): ExternalEnrollmentSimulationDecision | undefined {
  if (value === 'DENY'
      || value === 'PENDING'
      || value === 'AUTO_CREATE_LOW'
      || value === 'AUTO_BIND_EXISTING_LOW') {
    return value;
  }
  return undefined;
}

function parsePipelineSimulationPolicy(value: unknown): PipelineSimulationPolicy | undefined {
  if (value === 'ALLOWED' || value === 'PROHIBITED') {
    return value;
  }
  return undefined;
}

function parsePipelineTemplateState(value: unknown): PipelineTemplateState | undefined {
  if (value === 'DRAFT' || value === 'ACTIVE' || value === 'DEPRECATED' || value === 'DISABLED') {
    return value;
  }
  return undefined;
}

function parseSafeStringArray(value: unknown, maxLength: number): readonly string[] | undefined {
  if (!Array.isArray(value)) {
    return undefined;
  }
  const items: string[] = [];
  for (const item of value) {
    const parsed = safeBoundedString(item, maxLength);
    if (!parsed) {
      return undefined;
    }
    items.push(parsed);
  }
  return items;
}

function parseDocumentServerPermissionNames(value: unknown): readonly DocumentServerPermissionName[] | undefined {
  if (!Array.isArray(value) || value.length === 0 || value.length > 16) {
    return undefined;
  }
  const seen = new Set<DocumentServerPermissionName>();
  const permissions: DocumentServerPermissionName[] = [];
  for (const item of value) {
    const parsed = parseDocumentServerPermissionName(item);
    if (parsed === undefined || seen.has(parsed)) {
      return undefined;
    }
    seen.add(parsed);
    permissions.push(parsed);
  }
  return permissions;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

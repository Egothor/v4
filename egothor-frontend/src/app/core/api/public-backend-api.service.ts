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

import { egothorApiUrl } from './api-config';
import { ApiResult, errorResult, parseUnknownHttpError, successResult } from '../errors/redacted-error';
import type {
  AuthApiKeyCapability,
  AuthBrowserSessionCapability,
  AuthCapabilitiesResponse,
  AuthExternalIdentityCapability,
  AuthExternalIdentityProviderSummary,
  AuthLocalLoginCapability,
  AuthRecoveryCapability,
  AuthRecoverySelfServiceRequestState,
  AuthRecoveryUserMessageCode,
  AuthTotpCapability,
  AuthTrustedProxyMtlsCapability,
  AuthenticationMethodFamily,
  LocalLoginRequest,
  LogoutResponse,
  SessionAdminCapabilities,
  SessionStatusResponse,
  SessionSubjectSummary
} from '../../generated/egothor-contract';

export type {
  AuthApiKeyCapability,
  AuthBrowserSessionCapability,
  AuthCapabilitiesResponse,
  AuthExternalIdentityCapability,
  AuthExternalIdentityProviderSummary,
  AuthLocalLoginCapability,
  AuthRecoveryCapability,
  AuthRecoverySelfServiceRequestState,
  AuthRecoveryUserMessageCode,
  AuthTotpCapability,
  AuthTrustedProxyMtlsCapability,
  AuthenticationMethodFamily,
  LocalLoginRequest,
  LogoutResponse,
  SessionStatusResponse,
  SessionSubjectSummary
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

export type SessionStatusState = SessionStatusResponse['state'];
export type AdminCapabilities = SessionAdminCapabilities;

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

export type SearchUnavailableReason = 'INDEX_NOT_OPEN' | 'SEARCH_NOT_AVAILABLE';

export interface VisibleIndexSummary {
  readonly indexId: string;
  readonly state: string;
  readonly maySearch: boolean;
  readonly searchUnavailableReason?: SearchUnavailableReason;
}

export interface IndexListResponse {
  readonly indexes: readonly VisibleIndexSummary[];
}

/** A server-authorized search target whose kind determines the public request route. */
export interface SearchTargetSummary {
  readonly kind: 'PHYSICAL_INDEX' | 'META_INDEX';
  readonly id: string;
  readonly label: string;
}

/** Safe search targets visible to the current authenticated browser session. */
export interface SearchTargetListResponse {
  readonly targets: readonly SearchTargetSummary[];
}

/** One federated query over a server-defined metaindex; the token is session-bound. */
export interface MetaIndexSearchRequest {
  readonly metaIndexId: string;
  readonly query: string;
  readonly offset: number;
  readonly limit: number;
  readonly pageToken?: string;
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

export type AuthExternalIdentityProviderKind = AuthExternalIdentityProviderSummary['providerKind'];
export type AuthExternalIdentityProviderFamily = NonNullable<AuthExternalIdentityProviderSummary['providerFamily']>;
export type AuthExternalIdentityProviderDisabledReason =
  NonNullable<AuthExternalIdentityProviderSummary['disabledReasonCode']>;

export interface SearchRequest {
  readonly query: string;
  readonly offset?: number;
  readonly limit?: number;
  readonly documentServerToken?: string;
  readonly documentServerDomain?: string;
  readonly documentServerFileEntryId?: string;
}

export type TotalCountDisclosure = 'REPORTED' | 'CAPPED' | 'BUCKETED' | 'NOT_DISCLOSED';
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
  readonly profile?: string;
  readonly url?: string;
  readonly title?: string;
  readonly description?: string;
  readonly source?: string;
  readonly modifiedAt?: string;
  readonly contentType?: string;
  readonly warnings?: readonly SearchDisplayMetadataWarning[];
}

export type DocumentServerResultCardState =
  | 'NOT_REQUESTED'
  | 'MATERIALIZED'
  | 'DENIED'
  | 'UNAVAILABLE'
  | 'UNSUPPORTED';

export interface DocumentServerResultCardField {
  readonly status: string;
  readonly value?: string;
}

export interface DocumentServerResultCardFields {
  readonly title?: DocumentServerResultCardField;
  readonly url?: DocumentServerResultCardField;
  readonly displayUrl?: DocumentServerResultCardField;
  readonly storedAt?: DocumentServerResultCardField;
  readonly contentType?: DocumentServerResultCardField;
  readonly sourceType?: DocumentServerResultCardField;
  readonly description?: DocumentServerResultCardField;
  readonly snippetStatus?: string;
  readonly snippetReason?: string;
  readonly snippetText?: DocumentServerResultCardField;
}

export interface DocumentServerSearchResultCard {
  readonly state: DocumentServerResultCardState;
  readonly status?: string;
  readonly reason?: string;
  readonly authorityReason?: string;
  readonly authorizationReason?: string;
  readonly sourceKeyFingerprint?: string;
  readonly resultCard?: DocumentServerResultCardFields;
}

export interface SearchHit {
  readonly rank: number;
  readonly fallbackText: string;
  readonly documentKeyMarker?: 'DOCUMENT_KEY_PRESENT';
  readonly score?: string | number;
  readonly displayMetadata: SearchDisplayMetadata;
  readonly documentServerResultCard?: DocumentServerSearchResultCard;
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
  readonly pageToken?: string;
  readonly paginationMode?: 'CACHED' | 'INDEPENDENT';
  readonly postcommitAuditWarning?: boolean;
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

  public listSearchTargets(): Observable<ApiResult<SearchTargetListResponse>> {
    return this.getValidatedJson('/v1/search-targets', parseSearchTargetListResponse);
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

  public searchMetaIndex(request: MetaIndexSearchRequest): Observable<ApiResult<SearchResponse>> {
    return this.postValidatedJson('/v1/search', request, parseMetaIndexSearchResponse);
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
  if (status !== 'ACCEPTED' || !requestId || !correlationId || containsUnsafeRecoveryDisclosure(body)) {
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
      || totpRecoveryToken === false
      || containsUnsafeRecoveryConfirmDisclosure(body)) {
    return undefined;
  }
  if (totpRequired && totpRecoveryToken === undefined) {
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
      || totpSecretRef === false
      || containsUnsafeRecoveryCompletionDisclosure(body)) {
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

/**
 * Validates the read-only target list, rejecting duplicate identifiers and unknown kinds.
 *
 * @param body untrusted JSON response body
 * @returns a bounded target list, or `undefined` if the response is malformed
 */
export function parseSearchTargetListResponse(body: unknown): SearchTargetListResponse | undefined {
  if (!isRecord(body) || !Array.isArray(body['targets']) || body['targets'].length > 4096) {
    return undefined;
  }
  const targets: SearchTargetSummary[] = [];
  const seen = new Set<string>();
  for (const item of body['targets']) {
    if (!isRecord(item) || (item['kind'] !== 'META_INDEX' && item['kind'] !== 'PHYSICAL_INDEX')) {
      return undefined;
    }
    const id = safeString(item['id']);
    const label = safeString(item['label']);
    if (!id || !label || id.length > 64 || label.length > 256 || seen.has(id)) {
      return undefined;
    }
    seen.add(id);
    targets.push({ kind: item['kind'], id, label });
  }
  return { targets };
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
  if (!action || !status || !reason || !readiness || !targetId || containsUnsafeOperationalDisclosure(body)) {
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

/**
 * Validates a weighted, source-redacted federated page.
 *
 * @param body untrusted JSON response body
 * @returns the bounded page, or `undefined` when its disclosure or token contract is invalid
 */
export function parseMetaIndexSearchResponse(body: unknown): SearchResponse | undefined {
  if (!isRecord(body) || !Array.isArray(body['hits']) || body['hits'].length > 100) {
    return undefined;
  }
  const allowedFields = new Set([
    'requestId', 'correlationId', 'metaIndexId', 'label', 'offset', 'limit', 'returnedCount',
    'totalCountDisclosure', 'paginationMode', 'pageToken', 'postcommitAuditWarning', 'hits'
  ]);
  if (Object.keys(body).some((key) => !allowedFields.has(key))) {
    return undefined;
  }
  const requestId = safeString(body['requestId']);
  const correlationId = safeString(body['correlationId']);
  const indexId = safeString(body['metaIndexId']);
  const offset = safeInteger(body['offset'], 0);
  const limit = safeInteger(body['limit'], 1);
  const returnedCount = safeInteger(body['returnedCount'], 0);
  const mode = body['paginationMode'];
  const pageToken = body['pageToken'] === undefined ? undefined : safeString(body['pageToken']);
  if (!requestId || !correlationId || !indexId || offset === undefined || limit === undefined
      || returnedCount === undefined || body['totalCountDisclosure'] !== 'NOT_DISCLOSED'
      || (mode !== 'CACHED' && mode !== 'INDEPENDENT')
      || (mode === 'CACHED' && !pageToken) || (mode === 'INDEPENDENT' && pageToken !== undefined)
      || (body['pageToken'] !== undefined && !pageToken)
      || typeof body['postcommitAuditWarning'] !== 'boolean'
      || limit > 100 || offset + limit > 100 || returnedCount > limit) {
    return undefined;
  }
  const hits: SearchHit[] = [];
  for (const item of body['hits']) {
    if (!isRecord(item) || Object.keys(item).some((key) =>
      key !== 'rank' && key !== 'score' && key !== 'fallbackText'
      && key !== 'displayMetadata' && key !== 'documentKeyMarker')) {
      return undefined;
    }
    const hit = parseSearchHit(item);
    if (!hit || typeof hit.score !== 'number' || !Number.isFinite(hit.score)
        || hit.rank !== offset + hits.length + 1) {
      return undefined;
    }
    hits.push(hit);
  }
  if (hits.length !== returnedCount) {
    return undefined;
  }
  return {
    requestId, correlationId, indexId, offset, limit, returnedCount,
    resultWindowLimit: 100, totalCountDisclosure: 'NOT_DISCLOSED', hits,
    paginationMode: mode, pageToken, postcommitAuditWarning: body['postcommitAuditWarning']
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

function parseOperationalComponent(value: unknown): OperationalComponent | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  const component = safeString(value['component']);
  const state = safeString(value['state']);
  const reason = safeString(value['reason']);
  const count = safeInteger(value['count'], 0);
  if (!component || !state || !reason || count === undefined || containsUnsafeOperationalDisclosure(value)) {
    return undefined;
  }

  return {
    component,
    state,
    reason,
    count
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

function parseSearchHit(value: unknown): SearchHit | undefined {
  if (!isRecord(value)) {
    return undefined;
  }

  const rank = safeInteger(value['rank'], 1);
  const fallbackText = safeString(value['fallbackText']);
  const displayMetadata = parseSearchDisplayMetadata(value['displayMetadata']);
  const documentKeyMarker = value['documentKeyMarker'];
  const score = value['score'] === undefined ? undefined
    : typeof value['score'] === 'number' && Number.isFinite(value['score'])
      ? value['score'] : safeString(value['score']);
  const documentServerResultCard = value['documentServerResultCard'] === undefined
    ? undefined
    : parseDocumentServerSearchResultCard(value['documentServerResultCard']);
  if (rank === undefined || !fallbackText || displayMetadata === undefined) {
    return undefined;
  }
  if (documentKeyMarker !== undefined && documentKeyMarker !== 'DOCUMENT_KEY_PRESENT') {
    return undefined;
  }
  if (value['score'] !== undefined && score === undefined) {
    return undefined;
  }
  if (value['documentServerResultCard'] !== undefined && documentServerResultCard === undefined) {
    return undefined;
  }

  return {
    rank,
    fallbackText,
    documentKeyMarker,
    score,
    displayMetadata,
    documentServerResultCard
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
      && profile !== 'egothor.search-result.v2'
      && profile !== 'egothor.document-server-result-card.v1') {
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

function parseDocumentServerSearchResultCard(value: unknown): DocumentServerSearchResultCard | undefined {
  if (!isRecord(value)) {
    return undefined;
  }
  const state = value['state'];
  if (state !== 'NOT_REQUESTED'
      && state !== 'MATERIALIZED'
      && state !== 'DENIED'
      && state !== 'UNAVAILABLE'
      && state !== 'UNSUPPORTED') {
    return undefined;
  }
  const status = optionalSafeString(value, 'status', 96);
  const reason = optionalSafeString(value, 'reason', 96);
  const authorityReason = optionalSafeString(value, 'authorityReason', 96);
  const authorizationReason = optionalSafeString(value, 'authorizationReason', 96);
  const sourceKeyFingerprint = optionalSafeString(value, 'sourceKeyFingerprint', 96);
  const resultCard = value['resultCard'] === undefined
    ? undefined
    : parseDocumentServerResultCardFields(value['resultCard']);
  if (status === false
      || reason === false
      || authorityReason === false
      || authorizationReason === false
      || sourceKeyFingerprint === false
      || resultCard === undefined && value['resultCard'] !== undefined) {
    return undefined;
  }
  if (state === 'NOT_REQUESTED'
      && (status !== undefined
      || reason !== undefined
      || authorityReason !== undefined
      || authorizationReason !== undefined
      || sourceKeyFingerprint !== undefined
      || resultCard !== undefined)) {
    return undefined;
  }
  return {
    state,
    status,
    reason,
    authorityReason,
    authorizationReason,
    sourceKeyFingerprint,
    resultCard
  };
}

function parseDocumentServerResultCardFields(value: unknown): DocumentServerResultCardFields | undefined {
  if (!isRecord(value)) {
    return undefined;
  }
  const title = optionalDocumentServerResultCardField(value, 'title');
  const url = optionalDocumentServerResultCardField(value, 'url');
  const displayUrl = optionalDocumentServerResultCardField(value, 'displayUrl');
  const storedAt = optionalDocumentServerResultCardField(value, 'storedAt');
  const contentType = optionalDocumentServerResultCardField(value, 'contentType');
  const sourceType = optionalDocumentServerResultCardField(value, 'sourceType');
  const description = optionalDocumentServerResultCardField(value, 'description');
  const snippetText = optionalDocumentServerResultCardField(value, 'snippetText');
  const snippetStatus = optionalSafeString(value, 'snippetStatus', 96);
  const snippetReason = optionalSafeString(value, 'snippetReason', 96);
  if (title === false
      || url === false
      || displayUrl === false
      || storedAt === false
      || contentType === false
      || sourceType === false
      || description === false
      || snippetText === false
      || snippetStatus === false
      || snippetReason === false) {
    return undefined;
  }
  return {
    title,
    url,
    displayUrl,
    storedAt,
    contentType,
    sourceType,
    description,
    snippetStatus,
    snippetReason,
    snippetText
  };
}

function optionalDocumentServerResultCardField(
  value: Record<string, unknown>,
  name: string
): DocumentServerResultCardField | false | undefined {
  if (value[name] === undefined) {
    return undefined;
  }
  return parseDocumentServerResultCardField(value[name]) ?? false;
}

function parseDocumentServerResultCardField(value: unknown): DocumentServerResultCardField | undefined {
  if (!isRecord(value)) {
    return undefined;
  }
  const status = safeBoundedString(value['status'], 96);
  const fieldValue = optionalSafeString(value, 'value', 1024);
  if (status === undefined || fieldValue === false) {
    return undefined;
  }
  return {
    status,
    value: fieldValue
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
  const providerId = value['providerId'] === undefined ? undefined : safeProviderText(value['providerId'], 64);
  const providerFamily = value['providerFamily'] === undefined
    ? undefined
    : parseAuthExternalIdentityProviderFamily(value['providerFamily']);
  const displayName = value['displayName'] === undefined ? undefined : safeProviderText(value['displayName'], 80);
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

function containsUnsafeOperationalDisclosure(body: Record<string, unknown>): boolean {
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
    'credential',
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

function invalidResponseError(statusCode: number) {
  return {
    title: 'Unexpected backend response',
    message: 'The backend response could not be safely interpreted by this frontend version.',
    category: 'system' as const,
    statusCode
  };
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

function booleanOrFalse(value: unknown): boolean {
  return typeof value === 'boolean' ? value : false;
}

function safeBoolean(value: unknown): boolean | undefined {
  return typeof value === 'boolean' ? value : undefined;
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

function safeString(value: unknown): string | undefined {
  return safeBoundedString(value, 256);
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

function safeProviderText(value: unknown, maxLength: number): string | undefined {
  const text = safeBoundedString(value, maxLength);
  if (!text || containsSensitiveProviderText(text)) {
    return undefined;
  }
  return text;
}

function safeSameOriginLoginPath(value: unknown): string | undefined {
  const path = safeBoundedString(value, 200);
  if (!path
      || !path.startsWith('/')
      || path.startsWith('//')
      || path.includes('\\')
      || path.includes('#')
      || path.includes('://')
      || containsSensitiveProviderText(path)) {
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

function safeInteger(value: unknown, minimum: number): number | undefined {
  if (typeof value === 'number' && Number.isInteger(value) && value >= minimum && value <= Number.MAX_SAFE_INTEGER) {
    return value;
  }
  return undefined;
}

function containsSensitiveProviderText(value: string): boolean {
  const normalized = value.toLowerCase();
  return normalized.includes('authorization:')
    || normalized.includes('bearer ')
    || normalized.includes('access_token')
    || normalized.includes('id_token')
    || normalized.includes('refresh_token')
    || normalized.includes('apikey')
    || normalized.includes('api key')
    || normalized.includes('rawheader')
    || normalized.includes('rawbody')
    || normalized.includes('rawquery')
    || normalized.includes('rawevidence')
    || normalized.includes('external evidence')
    || normalized.includes('rawclaim')
    || normalized.includes('claimvalue')
    || normalized.includes('<saml')
    || normalized.includes('samlresponse')
    || normalized.includes('relaystate')
    || normalized.includes('assertion')
    || normalized.includes('rawattribute')
    || normalized.includes('providersecret')
    || normalized.includes('clientsecret')
    || normalized.includes('begin certificate')
    || normalized.includes('certificate material')
    || normalized.includes('private key')
    || normalized.includes('truststore')
    || normalized.includes('fingerprint=')
    || normalized.includes('stack trace')
    || normalized.includes('policyinternals')
    || normalized.includes('hidden-provider')
    || normalized.includes('hidden-subject')
    || normalized.includes('hidden-binding')
    || normalized.includes('hidden-policy')
    || normalized.includes('hidden-enrollment')
    || normalized.includes('file://')
    || normalized.includes('/etc/')
    || normalized.includes('/var/')
    || normalized.includes('\\users\\')
    || normalized.includes('/private/')
    || /\borg\.[a-z0-9_.]+/i.test(value)
    || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

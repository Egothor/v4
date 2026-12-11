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
import { describe, it } from 'node:test';
import '@angular/compiler';
import { HttpResponse } from '@angular/common/http';
import { firstValueFrom, of } from 'rxjs';

import {
  BackendApiService,
  emptyAdminCapabilities,
  parseAuthCapabilitiesResponse,
  parseIndexListResponse,
  parseLogoutResponse,
  parseOperationalResult,
  parseRecoveryCompletionResponse,
  parseRecoveryConfirmResponse,
  parseRecoveryRequestInitiationResponse,
  parseSearchResponse,
  parseSessionStatusResponse
} from './public-backend-api.service';
import type {
  AuthCapabilitiesResponse,
  SessionStatusResponse
} from './public-backend-api.service';
import {
  parseActiveRequestListResponse,
  parseApiKeyInventoryResponse,
  parseApiKeyIssueResponse,
  parseAuditEventInventoryResponse,
  parseDocumentServerPermissionPolicyResponse,
  parseExternalBindingInventoryResponse,
  parseExternalBindingMutationResponse,
  parseExternalEnrollmentAdministrationResponse,
  parseGroupInventoryResponse,
  parseIndexSecurityInventoryResponse,
  parseIndexLifecycleMutationResponse,
  parseKeyInventoryResponse,
  parseKeyProviderInventoryResponse,
  parsePipelineComponentInventoryResponse,
  parsePipelineComponentPolicyResponse,
  parsePipelineSimulationResponse,
  parsePipelineTemplateBindResponse,
  parsePipelineTemplateDetailResponse,
  parsePipelineTemplateInventoryResponse,
  parsePipelineTemplateMutationResponse,
  parsePermissionCatalogResponse,
  parseRoleInventoryResponse,
  parseSecurityMutationResponse,
  parseSubjectInventoryResponse
} from '../../features/admin/admin-api-contracts';
import type {
  ActiveRequestListResponse,
  BrowserSessionInventoryResponse
} from '../../features/admin/admin-api-contracts';
import { AdminBackendApiService } from '../../features/admin/admin-backend-api.service';
import type {
  ActiveRequestList as GeneratedActiveRequestListResponse,
  AuthCapabilitiesResponse as GeneratedAuthCapabilitiesResponse,
  BrowserSessionInventoryResponse as GeneratedBrowserSessionInventoryResponse,
  SessionStatusResponse as GeneratedSessionStatusResponse
} from '../../generated/egothor-contract';

type AssertAssignable<Source extends Target, Target> = true;

const generatedOpenApiTypeChecks: readonly [
  AssertAssignable<SessionStatusResponse, GeneratedSessionStatusResponse>,
  AssertAssignable<GeneratedSessionStatusResponse, SessionStatusResponse>,
  AssertAssignable<AuthCapabilitiesResponse, GeneratedAuthCapabilitiesResponse>,
  AssertAssignable<GeneratedAuthCapabilitiesResponse, AuthCapabilitiesResponse>,
  AssertAssignable<ActiveRequestListResponse, GeneratedActiveRequestListResponse>,
  AssertAssignable<GeneratedActiveRequestListResponse, ActiveRequestListResponse>,
  AssertAssignable<BrowserSessionInventoryResponse, GeneratedBrowserSessionInventoryResponse>,
  AssertAssignable<GeneratedBrowserSessionInventoryResponse, BrowserSessionInventoryResponse>
] = [true, true, true, true, true, true, true, true];

describe('BackendApiService typed Iota contracts', () => {
  it('keeps migrated API DTOs backed by generated OpenAPI types', () => {
    assert.deepEqual(generatedOpenApiTypeChecks, [true, true, true, true, true, true, true, true]);
  });

  it('calls current-session status and never the legacy auth-session route', async () => {
    const requests: Array<{
      readonly url: string;
      readonly options: unknown;
    }> = [];
    const service = new BackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          url,
          options
        });
        return of(new HttpResponse({
          status: 200,
          body: {
            state: 'ANONYMOUS',
            requestId: 'req-1',
            correlationId: 'corr-1'
          }
        }));
      }
    } as never);

    const result = await firstValueFrom(service.currentSession());

    assert.equal(result.ok, true);
    assert.deepEqual(requests, [
      {
        url: '/v1/session/current',
        options: {
          observe: 'response'
        }
      }
    ]);
    assert.equal(requests.some((request) => request.url === '/v1/auth/session'), false);
    assert.equal('headers' in (requests[0].options as Record<string, unknown>), false);
  });

  it('calls the typed index-list route', async () => {
    const requests: string[] = [];
    const service = new BackendApiService({
      get: (url: string) => {
        requests.push(url);
        return of(new HttpResponse({
          status: 200,
          body: {
            indexes: []
          }
        }));
      }
    } as never);

    const result = await firstValueFrom(service.listIndexes());

    assert.equal(result.ok, true);
    assert.deepEqual(requests, ['/v1/indexes']);
  });

  it('calls exact index lifecycle routes without manual authorization headers', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly body?: unknown;
      readonly options: unknown;
    }> = [];
    const service = new AdminBackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          method: 'GET',
          url,
          options
        });
        return of(new HttpResponse({
          status: 200,
          body: operationalResultBody('diagnostics')
        }));
      },
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          method: 'POST',
          url,
          body,
          options
        });
        if (url === '/v1/indexes/public/fsck') {
          return of(new HttpResponse({
            status: 200,
            body: operationalResultBody('fsck')
          }));
        }
        return of(new HttpResponse({
          status: url === '/v1/indexes' ? 201 : 200,
          body: {
            status: url.endsWith('/auto-start') ? 'AUTOSTART_ENABLED' : 'OPENED',
            indexId: 'public',
            state: 'OPEN'
          }
        }));
      },
      delete: (url: string, options: unknown) => {
        requests.push({
          method: 'DELETE',
          url,
          options
        });
        return of(new HttpResponse({
          status: 200,
          body: operationalResultBody('delete')
        }));
      }
    } as never);

    await firstValueFrom(service.createIndex({
      indexId: 'public',
      displayName: 'Public',
      ownerSubjectId: 'owner-1',
      preset: 'STANDARD_PLAIN_TEXT_V1'
    }));
    await firstValueFrom(service.openIndex('public'));
    await firstValueFrom(service.closeIndex('public'));
    await firstValueFrom(service.configureIndexAutoStart('public', {
      autoStart: true
    }));
    await firstValueFrom(service.indexDiagnostics('public'));
    await firstValueFrom(service.fsckIndex('public'));
    await firstValueFrom(service.deleteIndex('public'));

    assert.deepEqual(requests, [
      {
        method: 'POST',
        url: '/v1/indexes',
        body: {
          indexId: 'public',
          displayName: 'Public',
          ownerSubjectId: 'owner-1',
          preset: 'STANDARD_PLAIN_TEXT_V1'
        },
        options: {
          observe: 'response'
        }
      },
      {
        method: 'POST',
        url: '/v1/indexes/public:open',
        body: {},
        options: {
          observe: 'response'
        }
      },
      {
        method: 'POST',
        url: '/v1/indexes/public:close',
        body: {},
        options: {
          observe: 'response'
        }
      },
      {
        method: 'POST',
        url: '/v1/indexes/public/auto-start',
        body: {
          autoStart: true
        },
        options: {
          observe: 'response'
        }
      },
      {
        method: 'GET',
        url: '/v1/indexes/public/diagnostics',
        options: {
          observe: 'response'
        }
      },
      {
        method: 'POST',
        url: '/v1/indexes/public/fsck',
        body: {},
        options: {
          observe: 'response'
        }
      },
      {
        method: 'DELETE',
        url: '/v1/indexes/public',
        options: {
          observe: 'response'
        }
      }
    ]);
    for (const request of requests) {
      assert.equal('headers' in (request.options as Record<string, unknown>), false);
    }
  });

  it('calls exact operations administration routes without manual authorization headers', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly options: unknown;
    }> = [];
    const service = new AdminBackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          method: 'GET',
          url,
          options
        });
        if (url === '/v1/operations/requests/active') {
          return of(new HttpResponse({
            status: 200,
            body: activeRequestListBody()
          }));
        }
        return of(new HttpResponse({
          status: 200,
          body: operationalResultBody(url)
        }));
      }
    } as never);

    await firstValueFrom(service.activeRequests());
    await firstValueFrom(service.serverDiagnostics());
    await firstValueFrom(service.readyWithDetails());
    await firstValueFrom(service.live());

    assert.deepEqual(requests, [
      {
        method: 'GET',
        url: '/v1/operations/requests/active',
        options: {
          observe: 'response'
        }
      },
      {
        method: 'GET',
        url: '/v1/operations/diagnostics/server',
        options: {
          observe: 'response'
        }
      },
      {
        method: 'GET',
        url: '/v1/health/ready?details=true',
        options: {
          observe: 'response'
        }
      },
      {
        method: 'GET',
        url: '/v1/health/live',
        options: {
          observe: 'response'
        }
      }
    ]);
    for (const request of requests) {
      assert.equal('headers' in (request.options as Record<string, unknown>), false);
    }
  });

  it('calls exact audit administration route without manual authorization headers', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly options: unknown;
    }> = [];
    const service = new AdminBackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          method: 'GET',
          url,
          options
        });
        return of(new HttpResponse({
          status: 200,
          body: auditEventInventoryBody()
        }));
      }
    } as never);

    const result = await firstValueFrom(service.auditEvents(50, 100));

    assert.equal(result.ok, true);
    assert.deepEqual(requests, [
      {
        method: 'GET',
        url: '/v1/security/audit-events?limit=50&offset=100',
        options: {
          observe: 'response'
        }
      }
    ]);
    assert.equal('headers' in (requests[0]?.options as Record<string, unknown>), false);
  });

  it('calls exact key-provider administration routes without manual authorization headers', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly body?: unknown;
      readonly options: unknown;
    }> = [];
    const service = new AdminBackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          method: 'GET',
          url,
          options
        });
        return of(new HttpResponse({
          status: 200,
          body: url.endsWith('/key-providers') ? keyProviderInventoryBody() : keyInventoryBody()
        }));
      },
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          method: 'POST',
          url,
          body,
          options
        });
        return of(new HttpResponse({
          status: url === '/v1/security/keys:generate' || url === '/v1/security/keys:import' ? 201 : 200,
          body: {
            status: 'SUCCESS',
            affectedCount: 1
          }
        }));
      }
    } as never);

    await firstValueFrom(service.listKeyProviders());
    await firstValueFrom(service.listAdminKeys());
    await firstValueFrom(service.listOwnKeys());
    await firstValueFrom(service.generateKey({
      ownerSubjectId: 'subject-1',
      keyReferenceId: 'key-1',
      providerKind: 'ZEROECHO',
      algorithmId: 'AES-256'
    }));
    await firstValueFrom(service.importMonitoredKey({
      filename: 'import-key.bin',
      ownerSubjectId: 'subject-1',
      keyReferenceId: 'key-2',
      providerKind: 'ZEROECHO',
      algorithmId: 'AES-256'
    }));
    await firstValueFrom(service.assignKey({
      keyReferenceId: 'key-3',
      ownerSubjectId: 'subject-1'
    }));
    await firstValueFrom(service.disableOwnKey({
      keyReferenceId: 'key-1'
    }));
    await firstValueFrom(service.deleteOwnKey({
      keyReferenceId: 'key-1'
    }));

    assert.deepEqual(requests, [
      { method: 'GET', url: '/v1/security/key-providers', options: { observe: 'response' } },
      { method: 'GET', url: '/v1/security/keys', options: { observe: 'response' } },
      { method: 'GET', url: '/v1/security/keys/own', options: { observe: 'response' } },
      {
        method: 'POST',
        url: '/v1/security/keys:generate',
        body: {
          ownerSubjectId: 'subject-1',
          keyReferenceId: 'key-1',
          providerKind: 'ZEROECHO',
          algorithmId: 'AES-256'
        },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/security/keys:import',
        body: {
          filename: 'import-key.bin',
          ownerSubjectId: 'subject-1',
          keyReferenceId: 'key-2',
          providerKind: 'ZEROECHO',
          algorithmId: 'AES-256'
        },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/security/keys:assign',
        body: {
          keyReferenceId: 'key-3',
          ownerSubjectId: 'subject-1'
        },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/security/keys:disable-own',
        body: {
          keyReferenceId: 'key-1'
        },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/security/keys:delete-own',
        body: {
          keyReferenceId: 'key-1'
        },
        options: { observe: 'response' }
      }
    ]);
    for (const request of requests) {
      assert.equal('headers' in (request.options as Record<string, unknown>), false);
    }
  });

  it('calls exact API-key lifecycle routes without manual authorization headers', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly body?: unknown;
      readonly options: unknown;
    }> = [];
    const service = new AdminBackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          method: 'GET',
          url,
          options
        });
        return of(new HttpResponse({
          status: 200,
          body: apiKeyInventoryBody()
        }));
      },
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          method: 'POST',
          url,
          body,
          options
        });
        return of(new HttpResponse({
          status: url === '/v1/security/api-keys:issue' ? 201 : 200,
          body: url === '/v1/security/api-keys:issue' ? apiKeyIssueBody() : securityMutationBody()
        }));
      }
    } as never);

    await firstValueFrom(service.listApiKeys());
    await firstValueFrom(service.issueApiKey({
      subjectId: 'subject-1',
      verificationSecretRef: 'api-key-primary',
      notAfter: '2026-06-09T00:00:00Z'
    }));
    await firstValueFrom(service.disableApiKey({
      credentialId: 'api-key-11111111-1111-1111-1111-111111111111'
    }));

    assert.deepEqual(requests, [
      {
        method: 'GET',
        url: '/v1/security/api-keys',
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/security/api-keys:issue',
        body: {
          subjectId: 'subject-1',
          verificationSecretRef: 'api-key-primary',
          notAfter: '2026-06-09T00:00:00Z'
        },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/security/api-keys:disable',
        body: {
          credentialId: 'api-key-11111111-1111-1111-1111-111111111111'
        },
        options: { observe: 'response' }
      }
    ]);
    for (const request of requests) {
      assert.equal('headers' in (request.options as Record<string, unknown>), false);
    }
  });

  it('calls exact external identity administration routes without manual authorization headers', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly body?: unknown;
      readonly options: unknown;
    }> = [];
    const service = new AdminBackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          method: 'GET',
          url,
          options
        });
        if (url === '/v1/security/external-bindings') {
          return of(new HttpResponse({ status: 200, body: externalBindingInventoryBody() }));
        }
        return of(new HttpResponse({ status: 200, body: externalEnrollmentAdministrationBody() }));
      },
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          method: 'POST',
          url,
          body,
          options
        });
        return of(new HttpResponse({
          status: url === '/v1/security/external-bindings' ? 201 : 200,
          body: url.startsWith('/v1/security/external-bindings')
            ? externalBindingMutationBody()
            : externalEnrollmentAdministrationBody()
        }));
      }
    } as never);

    const bindingRequest = {
      subjectId: 'subject-1',
      providerId: 'trusted-proxy',
      certificateFingerprintSha256: fingerprint('a'),
      evidenceKindId: 'TRUSTED_PROXY_EXTERNAL',
      evidenceSchemaId: 'egothor.external.normalized.v1'
    };
    const policyRequest = {
      policyId: 'policy-1',
      enabled: true,
      mode: 'PENDING_APPROVAL' as const,
      providerId: 'trusted-proxy',
      providerKindId: 'TRUSTED_PROXY',
      evidenceKindId: 'TRUSTED_PROXY_EXTERNAL',
      evidenceSchemaId: 'egothor.external.normalized.v1'
    };

    await firstValueFrom(service.listExternalBindings());
    await firstValueFrom(service.createExternalBinding(bindingRequest));
    await firstValueFrom(service.updateExternalBinding({
      ...bindingRequest,
      mappingId: 'mapping-1'
    }));
    await firstValueFrom(service.disableExternalBinding({ mappingId: 'mapping-1' }));
    await firstValueFrom(service.listExternalEnrollmentPolicies(20));
    await firstValueFrom(service.createExternalEnrollmentPolicy(policyRequest));
    await firstValueFrom(service.updateExternalEnrollmentPolicy(policyRequest));
    await firstValueFrom(service.disableExternalEnrollmentPolicy({ policyId: 'policy-1' }));
    await firstValueFrom(service.listPendingExternalEnrollments(20));
    await firstValueFrom(service.approveExternalEnrollment({
      enrollmentId: 'enrollment-1',
      subjectId: 'subject-1'
    }));
    await firstValueFrom(service.rejectExternalEnrollment({ enrollmentId: 'enrollment-1' }));
    await firstValueFrom(service.expireExternalEnrollment({ enrollmentId: 'enrollment-1' }));
    await firstValueFrom(service.simulateExternalEnrollment(bindingRequest));

    assert.deepEqual(requests.map((request) => [request.method, request.url]), [
      ['GET', '/v1/security/external-bindings'],
      ['POST', '/v1/security/external-bindings'],
      ['POST', '/v1/security/external-bindings:update'],
      ['POST', '/v1/security/external-bindings:disable'],
      ['GET', '/v1/security/external-enrollment-policies?limit=20'],
      ['POST', '/v1/security/external-enrollment-policies'],
      ['POST', '/v1/security/external-enrollment-policies:update'],
      ['POST', '/v1/security/external-enrollment-policies:disable'],
      ['GET', '/v1/security/external-enrollments?limit=20'],
      ['POST', '/v1/security/external-enrollments:approve'],
      ['POST', '/v1/security/external-enrollments:reject'],
      ['POST', '/v1/security/external-enrollments:expire'],
      ['POST', '/v1/security/external-enrollments:simulate']
    ]);
    assert.deepEqual(requests[1].body, bindingRequest);
    assert.deepEqual(requests[2].body, {
      ...bindingRequest,
      mappingId: 'mapping-1'
    });
    assert.deepEqual(requests[3].body, { mappingId: 'mapping-1' });
    assert.deepEqual(requests[9].body, {
      enrollmentId: 'enrollment-1',
      subjectId: 'subject-1'
    });
    for (const request of requests) {
      assert.equal('headers' in (request.options as Record<string, unknown>), false);
    }
  });

  it('calls exact pipeline administration routes without manual authorization headers', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly body?: unknown;
      readonly options: unknown;
    }> = [];
    const service = new AdminBackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          method: 'GET',
          url,
          options
        });
        if (url === '/v1/pipelines/components') {
          return of(new HttpResponse({ status: 200, body: pipelineComponentInventoryBody() }));
        }
        if (url === '/v1/pipelines/templates') {
          return of(new HttpResponse({ status: 200, body: pipelineTemplateInventoryBody() }));
        }
        return of(new HttpResponse({ status: 200, body: pipelineTemplateDetailBody() }));
      },
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          method: 'POST',
          url,
          body,
          options
        });
        if (url === '/v1/indexes/public/pipeline:bind-template') {
          return of(new HttpResponse({ status: 200, body: pipelineBindBody() }));
        }
        if (url.endsWith(':simulate')) {
          return of(new HttpResponse({ status: 200, body: pipelineSimulationBody() }));
        }
        if (url === '/v1/pipelines/components:update-simulation-policy') {
          return of(new HttpResponse({ status: 200, body: pipelineComponentPolicyBody() }));
        }
        return of(new HttpResponse({ status: 200, body: pipelineTemplateMutationBody() }));
      }
    } as never);

    await firstValueFrom(service.listPipelineComponents());
    await firstValueFrom(service.listPipelineTemplates());
    await firstValueFrom(service.pipelineTemplate('plain text'));
    await firstValueFrom(service.activatePipelineTemplate({ templateId: 'plain-text-default', version: 1 }));
    await firstValueFrom(service.deprecatePipelineTemplate({ templateId: 'plain-text-default', version: 1 }));
    await firstValueFrom(service.disablePipelineTemplate({ templateId: 'plain-text-default', version: 1 }));
    await firstValueFrom(service.bindPipelineTemplate('public', {
      templateId: 'plain-text-default',
      version: 1,
      descriptorFingerprint: fingerprint('2')
    }));
    await firstValueFrom(service.simulatePipelineTemplate('plain-text-default', { input: 'sample' }));
    await firstValueFrom(service.updatePipelineComponentSimulationPolicy({
      componentId: 'plain-text',
      simulationPolicy: 'PROHIBITED'
    }));

    assert.deepEqual(requests, [
      { method: 'GET', url: '/v1/pipelines/components', options: { observe: 'response' } },
      { method: 'GET', url: '/v1/pipelines/templates', options: { observe: 'response' } },
      { method: 'GET', url: '/v1/pipelines/templates/plain%20text', options: { observe: 'response' } },
      {
        method: 'POST',
        url: '/v1/pipelines/templates:activate',
        body: { templateId: 'plain-text-default', version: 1 },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/pipelines/templates:deprecate',
        body: { templateId: 'plain-text-default', version: 1 },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/pipelines/templates:disable',
        body: { templateId: 'plain-text-default', version: 1 },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/indexes/public/pipeline:bind-template',
        body: { templateId: 'plain-text-default', version: 1, descriptorFingerprint: fingerprint('2') },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/pipelines/templates/plain-text-default:simulate',
        body: { input: 'sample' },
        options: { observe: 'response' }
      },
      {
        method: 'POST',
        url: '/v1/pipelines/components:update-simulation-policy',
        body: { componentId: 'plain-text', simulationPolicy: 'PROHIBITED' },
        options: { observe: 'response' }
      }
    ]);
    for (const request of requests) {
      assert.equal('headers' in (request.options as Record<string, unknown>), false);
    }
  });

  it('calls exact security administration routes without manual authorization headers', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly body?: unknown;
      readonly options: unknown;
    }> = [];
    const service = new AdminBackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          method: 'GET',
          url,
          options
        });
        if (url === '/v1/security/subjects') {
          return of(new HttpResponse({ status: 200, body: subjectInventoryBody() }));
        }
        if (url === '/v1/security/groups') {
          return of(new HttpResponse({ status: 200, body: groupInventoryBody() }));
        }
        if (url === '/v1/security/roles') {
          return of(new HttpResponse({ status: 200, body: roleInventoryBody() }));
        }
        if (url === '/v1/security/permissions') {
          return of(new HttpResponse({ status: 200, body: permissionCatalogBody() }));
        }
        if (url === '/v1/document-server/domains/domain%20alpha/permission-policy') {
          return of(new HttpResponse({ status: 200, body: documentServerPermissionPolicyBody('domain alpha') }));
        }
        return of(new HttpResponse({ status: 200, body: indexSecurityInventoryBody() }));
      },
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          method: 'POST',
          url,
          body,
          options
        });
        return of(new HttpResponse({
          status: url === '/v1/security/subjects' || url === '/v1/security/groups' || url === '/v1/security/roles'
            ? 201
            : 200,
          body: url === '/v1/document-server/domains/domain%20alpha/permission-policy'
            ? documentServerPermissionPolicyBody('domain alpha')
            : securityMutationBody()
        }));
      }
    } as never);

    await firstValueFrom(service.listSecuritySubjects());
    await firstValueFrom(service.createSecuritySubject({ subjectId: 'subject-1' }));
    await firstValueFrom(service.disableSecuritySubject({ subjectId: 'subject-1' }));
    await firstValueFrom(service.updateSubjectSecurity({
      subjectId: 'subject-1',
      maxClearanceLabel: 'SECRET',
      maxClearanceRank: 4,
      compartments: ['ALPHA'],
      integrityLabel: 'APPROVED',
      integrityRank: 3
    }));
    await firstValueFrom(service.listSecurityGroups());
    await firstValueFrom(service.createSecurityGroup({ groupId: 'group-1' }));
    await firstValueFrom(service.disableSecurityGroup({ groupId: 'group-1' }));
    await firstValueFrom(service.addSubjectToGroup({ subjectId: 'subject-1', groupId: 'group-1' }));
    await firstValueFrom(service.removeSubjectFromGroup({ subjectId: 'subject-1', groupId: 'group-1' }));
    await firstValueFrom(service.listSecurityRoles());
    await firstValueFrom(service.createSecurityRole({ roleId: 'role-1', permissions: ['INDEX_SEARCH'] }));
    await firstValueFrom(service.disableSecurityRole({ roleId: 'role-1' }));
    await firstValueFrom(service.updateRolePermissions({ roleId: 'role-1', permissions: ['INDEX_SEARCH'] }));
    await firstValueFrom(service.assignSecurityRole({ subjectId: 'subject-1', roleId: 'role-1' }));
    await firstValueFrom(service.revokeSecurityRole({ subjectId: 'subject-1', roleId: 'role-1' }));
    await firstValueFrom(service.listSecurityPermissions());
    await firstValueFrom(service.readDocumentServerPermissionPolicy('domain alpha'));
    await firstValueFrom(service.updateDocumentServerPermissionPolicy('domain alpha', {
      domainId: 'domain alpha',
      enabled: true,
      grants: [{
        principalType: 'GROUP',
        principalId: 'group-1',
        enabled: true,
        permissions: ['DOCUMENT_READ_CURRENT']
      }]
    }));
    await firstValueFrom(service.updateSessionAssurancePolicy({
      policyId: 'api-low',
      enabled: true,
      authenticationMethods: ['API_KEY'],
      providerIds: ['api-key'],
      maxClearanceLabel: 'PUBLIC',
      maxClearanceRank: 0,
      allowedCompartments: []
    }));
    await firstValueFrom(service.listIndexSecurity());
    await firstValueFrom(service.transferIndexOwner({ indexId: 'public', ownerSubjectId: 'subject-2' }));
    await firstValueFrom(service.grantIndexAcl({
      indexId: 'public',
      principalKind: 'SUBJECT',
      principalId: 'subject-1',
      permission: 'INDEX_SEARCH'
    }));
    await firstValueFrom(service.revokeIndexAcl({
      indexId: 'public',
      principalKind: 'SUBJECT',
      principalId: 'subject-1',
      permission: 'INDEX_SEARCH'
    }));
    await firstValueFrom(service.updateIndexConfidentiality({
      indexId: 'public',
      classificationLevel: 'SECRET',
      classificationRank: 4,
      compartments: ['ALPHA'],
      policy: {
        enabled: true,
        readRule: 'NO_READ_UP',
        writeRule: 'NO_WRITE_DOWN',
        compartmentRule: 'REQUIRE_ALL'
      }
    }));
    await firstValueFrom(service.updateIndexIntegrity({
      indexId: 'public',
      integrityLevel: 'APPROVED',
      integrityRank: 3,
      trustedIngestRequired: true,
      allowedIngestProfiles: ['trusted']
    }));
    await firstValueFrom(service.updateIndexLevelRegistries({
      indexId: 'public',
      confidentialityLevels: [{ levelId: 'PUBLIC', rank: 0, enabled: true }],
      integrityLevels: [{ levelId: 'LOW', rank: 0, enabled: true }]
    }));
    await firstValueFrom(service.updateIndexConflict({
      indexId: 'public',
      conflictClass: 'client',
      conflictGroup: 'alpha',
      policy: { enabled: true }
    }));
    await firstValueFrom(service.updateIndexAcceptedAuthentication({
      indexId: 'public',
      allowedAuthenticationMethods: ['API_KEY'],
      minimumAssuranceRank: 1,
      requireMfa: false
    }));

    assert.deepEqual(requests.map((request) => `${request.method} ${request.url}`), [
      'GET /v1/security/subjects',
      'POST /v1/security/subjects',
      'POST /v1/security/subjects:disable',
      'POST /v1/security/subjects:update-security',
      'GET /v1/security/groups',
      'POST /v1/security/groups',
      'POST /v1/security/groups:disable',
      'POST /v1/security/groups:add-subject',
      'POST /v1/security/groups:remove-subject',
      'GET /v1/security/roles',
      'POST /v1/security/roles',
      'POST /v1/security/roles:disable',
      'POST /v1/security/roles:update-permissions',
      'POST /v1/security/roles:assign',
      'POST /v1/security/roles:revoke',
      'GET /v1/security/permissions',
      'GET /v1/document-server/domains/domain%20alpha/permission-policy',
      'POST /v1/document-server/domains/domain%20alpha/permission-policy',
      'POST /v1/security/session-assurance-policies',
      'GET /v1/security/indexes',
      'POST /v1/security/indexes:transfer-owner',
      'POST /v1/security/indexes:grant-acl',
      'POST /v1/security/indexes:revoke-acl',
      'POST /v1/security/indexes:update-confidentiality',
      'POST /v1/security/indexes:update-integrity',
      'POST /v1/security/indexes:update-level-registries',
      'POST /v1/security/indexes:update-conflict',
      'POST /v1/security/indexes:update-accepted-authentication'
    ]);
    assert.deepEqual(requests[3]?.body, {
      subjectId: 'subject-1',
      maxClearanceLabel: 'SECRET',
      maxClearanceRank: 4,
      compartments: ['ALPHA'],
      integrityLabel: 'APPROVED',
      integrityRank: 3
    });
    assert.deepEqual(requests[17]?.body, {
      domainId: 'domain alpha',
      enabled: true,
      grants: [{
        principalType: 'GROUP',
        principalId: 'group-1',
        enabled: true,
        permissions: ['DOCUMENT_READ_CURRENT']
      }]
    });
    assert.deepEqual(requests[21]?.body, {
      indexId: 'public',
      principalKind: 'SUBJECT',
      principalId: 'subject-1',
      permission: 'INDEX_SEARCH'
    });
    for (const request of requests) {
      assert.equal('headers' in (request.options as Record<string, unknown>), false);
    }
  });

  it('calls auth capabilities without authorization headers', async () => {
    const requests: Array<{ readonly url: string; readonly options: unknown }> = [];
    const service = new BackendApiService({
      get: (url: string, options: unknown) => {
        requests.push({
          url,
          options
        });
        return of(new HttpResponse({
          status: 200,
          body: authCapabilitiesBody(true)
        }));
      }
    } as never);

    const result = await firstValueFrom(service.authCapabilities());

    assert.equal(result.ok, true);
    assert.deepEqual(requests, [
      {
        url: '/v1/auth/capabilities',
        options: {
          observe: 'response'
        }
      }
    ]);
    assert.equal('headers' in (requests[0]?.options as Record<string, unknown>), false);
  });

  it('calls typed search with offset and limit and does not send maxHits', async () => {
    const requests: Array<{ readonly url: string; readonly body: unknown }> = [];
    const service = new BackendApiService({
      post: (url: string, body: unknown) => {
        requests.push({
          url,
          body
        });
        return of(new HttpResponse({
          status: 200,
          body: {
            requestId: 'req-search',
            correlationId: 'corr-search',
            indexId: 'public',
            offset: 20,
            limit: 10,
            returnedCount: 0,
            resultWindowLimit: 5000,
            totalCountDisclosure: 'NOT_DISCLOSED',
            hits: []
          }
        }));
      }
    } as never);

    const result = await firstValueFrom(service.search('public', {
      query: 'alpha',
      offset: 20,
      limit: 10
    }));

    assert.equal(result.ok, true);
    assert.deepEqual(requests, [
      {
        url: '/v1/indexes/public/search',
        body: {
          query: 'alpha',
          offset: 20,
          limit: 10
        }
      }
    ]);
    assert.equal('maxHits' in (requests[0]?.body as Record<string, unknown>), false);
  });

  it('calls local login and logout routes without the legacy auth-session route', async () => {
    const requests: Array<{
      readonly method: string;
      readonly url: string;
      readonly body: unknown;
      readonly options: unknown;
    }> = [];
    const service = new BackendApiService({
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          method: 'POST',
          url,
          body,
          options
        });
        if (url === '/v1/auth/local:login') {
          return of(new HttpResponse({
            status: 200,
            body: {
              state: 'AUTHENTICATED',
              requestId: 'req-login',
              correlationId: 'corr-login',
              subject: {
                subjectId: 'alice'
              },
              authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
              mfaSatisfied: true
            }
          }));
        }
        return of(new HttpResponse({
          status: 200,
          body: {
            status: 'LOGGED_OUT',
            requestId: 'req-logout',
            correlationId: 'corr-logout'
          }
        }));
      }
    } as never);

    const login = await firstValueFrom(service.localLogin({
      username: 'alice',
      password: 'secret',
      totpCode: '123456'
    }));
    const logout = await firstValueFrom(service.logout());

    assert.equal(login.ok, true);
    assert.equal(logout.ok, true);
    assert.deepEqual(requests, [
      {
        method: 'POST',
        url: '/v1/auth/local:login',
        body: {
          username: 'alice',
          password: 'secret',
          totpCode: '123456'
        },
        options: {
          observe: 'response'
        }
      },
      {
        method: 'POST',
        url: '/v1/auth/session:logout',
        body: {},
        options: {
          observe: 'response'
        }
      }
    ]);
    assert.equal('headers' in (requests[0]?.options as Record<string, unknown>), false);
    assert.equal('headers' in (requests[1]?.options as Record<string, unknown>), false);
    assert.equal(requests.some((request) => request.url === '/v1/auth/session'), false);
  });

  it('calls recovery request without authorization headers or token handling', async () => {
    const requests: Array<{
      readonly url: string;
      readonly body: unknown;
      readonly options: unknown;
    }> = [];
    const service = new BackendApiService({
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          url,
          body,
          options
        });
        return of(new HttpResponse({
          status: 202,
          body: {
            status: 'ACCEPTED',
            requestId: 'req-recovery',
            correlationId: 'corr-recovery'
          }
        }));
      }
    } as never);

    const result = await firstValueFrom(service.requestRecovery({
      username: 'alice'
    }));

    assert.equal(result.ok, true);
    assert.deepEqual(requests, [
      {
        url: '/v1/auth/recovery:request',
        body: {
          username: 'alice'
        },
        options: {
          observe: 'response'
        }
      }
    ]);
    assert.equal('headers' in (requests[0]?.options as Record<string, unknown>), false);
  });

  it('calls recovery completion routes with exact public DTOs and no subject id', async () => {
    const requests: Array<{
      readonly url: string;
      readonly body: unknown;
      readonly options: unknown;
    }> = [];
    const service = new BackendApiService({
      post: (url: string, body: unknown, options: unknown) => {
        requests.push({
          url,
          body,
          options
        });
        if (url === '/v1/auth/recovery:confirm') {
          return of(new HttpResponse({
            status: 200,
            body: {
              status: 'CONFIRMED',
              passwordRecoveryToken: 'password-transaction',
              totpRecoveryToken: 'totp-transaction',
              expiresAt: '2026-06-16T12:00:00Z',
              totpRequired: true
            }
          }));
        }
        if (url === '/v1/auth/recovery:complete-totp') {
          return of(new HttpResponse({
            status: 200,
            body: {
              status: 'TOTP_REBOUND',
              totpPendingRebind: false,
              totpProvisioningSecret: 'JBSWY3DPEHPK3PXP',
              totpSecretRef: 'mfa-totp-1'
            }
          }));
        }
        return of(new HttpResponse({
          status: 200,
          body: {
            status: 'PASSWORD_RESET',
            totpPendingRebind: true
          }
        }));
      }
    } as never);

    const confirm = await firstValueFrom(service.confirmRecovery({
      username: 'alice',
      recoverySecret: 'recovery-code'
    }));
    const password = await firstValueFrom(service.completeRecoveryPassword({
      passwordRecoveryToken: 'password-transaction',
      newPassword: 'updated-password'
    }));
    const totp = await firstValueFrom(service.completeRecoveryTotp({
      totpRecoveryToken: 'totp-transaction'
    }));

    assert.equal(confirm.ok, true);
    assert.equal(password.ok, true);
    assert.equal(totp.ok, true);
    assert.deepEqual(requests, [
      {
        url: '/v1/auth/recovery:confirm',
        body: {
          username: 'alice',
          recoverySecret: 'recovery-code'
        },
        options: {
          observe: 'response'
        }
      },
      {
        url: '/v1/auth/recovery:complete-password',
        body: {
          passwordRecoveryToken: 'password-transaction',
          newPassword: 'updated-password'
        },
        options: {
          observe: 'response'
        }
      },
      {
        url: '/v1/auth/recovery:complete-totp',
        body: {
          totpRecoveryToken: 'totp-transaction'
        },
        options: {
          observe: 'response'
        }
      }
    ]);
    for (const request of requests) {
      assert.equal('subjectId' in (request.body as Record<string, unknown>), false);
      assert.equal('headers' in (request.options as Record<string, unknown>), false);
    }
  });

  it('turns malformed current-session bodies into redacted API errors', async () => {
    const service = new BackendApiService({
      get: () => of(new HttpResponse({
        status: 200,
        body: {
          state: 'ANONYMOUS'
        }
      }))
    } as never);

    const result = await firstValueFrom(service.currentSession());

    assert.equal(result.ok, false);
    if (!result.ok) {
      assert.equal(result.statusCode, 200);
      assert.equal(result.error.title, 'Unexpected backend response');
      assert.equal(result.error.category, 'system');
    }
  });

  it('parses anonymous and authenticated session status responses', () => {
    assert.deepEqual(parseSessionStatusResponse({
      state: 'ANONYMOUS',
      requestId: 'req-1',
      correlationId: 'corr-1'
    }), {
      state: 'ANONYMOUS',
      requestId: 'req-1',
      correlationId: 'corr-1',
      subject: undefined,
      authenticationMethodFamily: undefined,
      mfaSatisfied: undefined,
      expiresAt: undefined,
      adminCapabilities: undefined
    });

    assert.deepEqual(parseSessionStatusResponse({
      state: 'AUTHENTICATED',
      requestId: 'req-2',
      correlationId: 'corr-2',
      subject: {
        subjectId: 'alice'
      },
      authenticationMethodFamily: 'API_KEY',
      mfaSatisfied: false,
      expiresAt: '2026-06-18T12:00:00Z',
      adminCapabilities: {
        adminConsole: true,
        metaIndexAdministration: true,
        indexLifecycle: true,
        securityAdministration: false,
        accessPolicyAdministration: false,
        operationsAdministration: true,
        keyProviderAdministration: false,
        pipelineAdministration: true,
        auditRead: false,
        rawRole: 'SECURITY_ADMIN',
        token: 'secret'
      }
    }), {
      state: 'AUTHENTICATED',
      requestId: 'req-2',
      correlationId: 'corr-2',
      subject: {
        subjectId: 'alice'
      },
      authenticationMethodFamily: 'API_KEY',
      mfaSatisfied: false,
      expiresAt: '2026-06-18T12:00:00Z',
      adminCapabilities: {
        adminConsole: true,
        metaIndexAdministration: true,
        indexLifecycle: true,
        securityAdministration: false,
        accessPolicyAdministration: false,
        operationsAdministration: true,
        keyProviderAdministration: false,
        pipelineAdministration: true,
        auditRead: false
      }
    });
  });

  it('collapses unknown or malformed authentication method status safely', () => {
    assert.deepEqual(parseSessionStatusResponse({
      state: 'AUTHENTICATED',
      requestId: 'req-mtls',
      correlationId: 'corr-mtls',
      subject: {
        subjectId: 'proxy-user'
      },
      authenticationMethodFamily: 'TRUSTED_PROXY_MTLS'
    })?.authenticationMethodFamily, 'TRUSTED_PROXY_MTLS');
    assert.deepEqual(parseSessionStatusResponse({
      state: 'AUTHENTICATED',
      requestId: 'req-future',
      correlationId: 'corr-future',
      subject: {
        subjectId: 'proxy-user'
      },
      authenticationMethodFamily: '-----BEGIN CERTIFICATE----- X-Forwarded-Client-Cert'
    })?.authenticationMethodFamily, 'UNKNOWN');
    assert.deepEqual(parseSessionStatusResponse({
      state: 'AUTHENTICATED',
      requestId: 'req-malformed',
      correlationId: 'corr-malformed',
      subject: {
        subjectId: 'proxy-user'
      },
      authenticationMethodFamily: {
        rawCertificate: '-----BEGIN CERTIFICATE-----',
        proxyHeader: 'X-Forwarded-Client-Cert'
      }
    })?.authenticationMethodFamily, 'UNKNOWN');
  });

  it('falls back safely for absent or malformed admin capability hints', () => {
    assert.equal(parseSessionStatusResponse({
      state: 'AUTHENTICATED',
      requestId: 'req-3',
      correlationId: 'corr-3'
    })?.adminCapabilities, undefined);
    assert.deepEqual(parseSessionStatusResponse({
      state: 'AUTHENTICATED',
      requestId: 'req-4',
      correlationId: 'corr-4',
      adminCapabilities: 'SECURITY_ADMIN'
    })?.adminCapabilities, emptyAdminCapabilities);
    assert.deepEqual(parseSessionStatusResponse({
      state: 'AUTHENTICATED',
      requestId: 'req-5',
      correlationId: 'corr-5',
      adminCapabilities: {
        adminConsole: true,
        indexLifecycle: 'true'
      }
    })?.adminCapabilities, {
      ...emptyAdminCapabilities,
      adminConsole: true
    });
  });

  it('rejects malformed login and logout response bodies safely', async () => {
    const loginService = new BackendApiService({
      post: () => of(new HttpResponse({
        status: 200,
        body: {
          state: 'AUTHENTICATED'
        }
      }))
    } as never);
    const logoutService = new BackendApiService({
      post: () => of(new HttpResponse({
        status: 200,
        body: {
          status: 'LOGGED_OUT',
          requestId: 'req-logout',
          correlationId: 'corr-logout',
          revoked: true
        }
      }))
    } as never);

    const login = await firstValueFrom(loginService.localLogin({
      username: 'alice',
      password: 'secret',
      totpCode: '123456'
    }));
    const logout = await firstValueFrom(logoutService.logout());

    assert.equal(login.ok, false);
    assert.equal(logout.ok, false);
  });

  it('parses non-disclosing logout responses', () => {
    assert.deepEqual(parseLogoutResponse({
      status: 'LOGGED_OUT',
      requestId: 'req-1',
      correlationId: 'corr-1'
    }), {
      status: 'LOGGED_OUT',
      requestId: 'req-1',
      correlationId: 'corr-1'
    });
    assert.equal(parseLogoutResponse({
      status: 'LOGGED_OUT',
      requestId: 'req-1',
      correlationId: 'corr-1',
      revoked: false
    }), undefined);
  });

  it('parses generic recovery request responses and rejects disclosure fields', () => {
    assert.deepEqual(parseRecoveryRequestInitiationResponse({
      status: 'ACCEPTED',
      requestId: 'req-recovery',
      correlationId: 'corr-recovery'
    }), {
      status: 'ACCEPTED',
      requestId: 'req-recovery',
      correlationId: 'corr-recovery'
    });
    for (const fieldName of [
      'subjectId',
      'username',
      'contactAddress',
      'deliveryTarget',
      'provider',
      'smtpHost',
      'recoverySecret',
      'transactionToken',
      'resetToken',
      'totpSeed',
      'policyReason',
      'stackTrace',
      'exception'
    ]) {
      assert.equal(parseRecoveryRequestInitiationResponse({
        status: 'ACCEPTED',
        requestId: 'req-recovery',
        correlationId: 'corr-recovery',
        [fieldName]: 'unsafe'
      }), undefined);
    }
  });

  it('parses recovery completion responses and rejects public subject disclosure', () => {
    assert.deepEqual(parseRecoveryConfirmResponse({
      status: 'CONFIRMED',
      passwordRecoveryToken: 'password-transaction',
      expiresAt: '2026-06-16T12:00:00Z',
      totpRequired: false
    }), {
      status: 'CONFIRMED',
      passwordRecoveryToken: 'password-transaction',
      totpRecoveryToken: undefined,
      expiresAt: '2026-06-16T12:00:00Z',
      totpRequired: false
    });
    assert.deepEqual(parseRecoveryConfirmResponse({
      status: 'CONFIRMED',
      passwordRecoveryToken: 'password-transaction',
      totpRecoveryToken: 'totp-transaction',
      expiresAt: '2026-06-16T12:00:00Z',
      totpRequired: true
    }), {
      status: 'CONFIRMED',
      passwordRecoveryToken: 'password-transaction',
      totpRecoveryToken: 'totp-transaction',
      expiresAt: '2026-06-16T12:00:00Z',
      totpRequired: true
    });
    assert.equal(parseRecoveryConfirmResponse({
      status: 'CONFIRMED',
      passwordRecoveryToken: 'password-transaction',
      expiresAt: '2026-06-16T12:00:00Z',
      totpRequired: true
    }), undefined);
    assert.equal(parseRecoveryConfirmResponse({
      status: 'CONFIRMED',
      passwordRecoveryToken: 'password-transaction',
      expiresAt: '2026-06-16T12:00:00Z',
      totpRequired: false,
      subjectId: 'alice'
    }), undefined);
    assert.equal(parseRecoveryConfirmResponse({
      status: 'CONFIRMED',
      passwordRecoveryToken: 'password-transaction',
      expiresAt: '2026-06-16T12:00:00Z',
      totpRequired: false,
      username: 'alice'
    }), undefined);

    assert.deepEqual(parseRecoveryCompletionResponse({
      status: 'PASSWORD_RESET',
      totpPendingRebind: true
    }), {
      status: 'PASSWORD_RESET',
      totpPendingRebind: true,
      totpProvisioningSecret: undefined,
      totpSecretRef: undefined
    });
    assert.deepEqual(parseRecoveryCompletionResponse({
      status: 'TOTP_REBOUND',
      totpPendingRebind: false,
      totpProvisioningSecret: 'JBSWY3DPEHPK3PXP',
      totpSecretRef: 'mfa-totp-1'
    }), {
      status: 'TOTP_REBOUND',
      totpPendingRebind: false,
      totpProvisioningSecret: 'JBSWY3DPEHPK3PXP',
      totpSecretRef: 'mfa-totp-1'
    });
    for (const fieldName of [
      'subjectId',
      'username',
      'contactAddress',
      'provider',
      'smtpHost',
      'recoverySecret',
      'transactionToken',
      'passwordRecoveryToken',
      'totpRecoveryToken',
      'policyReason',
      'stackTrace'
    ]) {
      assert.equal(parseRecoveryCompletionResponse({
        status: 'PASSWORD_RESET',
        totpPendingRebind: false,
        [fieldName]: 'unsafe'
      }), undefined);
    }
  });

  it('parses safe auth capabilities and rejects malformed provider data', () => {
    assert.deepEqual(parseAuthCapabilitiesResponse(authCapabilitiesBody(true)), authCapabilitiesBody(true));
    assert.deepEqual(parseAuthCapabilitiesResponse({
      ...authCapabilitiesBody(true),
      externalIdentity: {
        enabled: true,
        providers: [
          {
            providerKind: 'OIDC',
            providerId: 'microsoft-entra',
            providerFamily: 'MICROSOFT_ENTRA',
            displayName: 'Microsoft Entra ID',
            configured: true,
            enabled: true,
            loginPath: '/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session',
            disabledReasonCode: 'NONE'
          }
        ]
      }
    })?.externalIdentity.providers[0], {
      providerKind: 'OIDC',
      providerId: 'microsoft-entra',
      providerFamily: 'MICROSOFT_ENTRA',
      displayName: 'Microsoft Entra ID',
      configured: true,
      enabled: true,
      loginPath: '/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session',
      disabledReasonCode: 'NONE'
    });
    assert.deepEqual(parseAuthCapabilitiesResponse({
      ...authCapabilitiesBody(true),
      externalIdentity: {
        enabled: true,
        providers: [
          {
            providerKind: 'SAML',
            providerId: 'saml',
            providerFamily: 'SAML',
            displayName: 'SAML 2.0',
            configured: true,
            enabled: true,
            loginPath: '/saml/login?rd=/saml/session',
            disabledReasonCode: 'NONE'
          }
        ]
      }
    })?.externalIdentity.providers[0], {
      providerKind: 'SAML',
      providerId: 'saml',
      providerFamily: 'SAML',
      displayName: 'SAML 2.0',
      configured: true,
      enabled: true,
      loginPath: '/saml/login?rd=/saml/session',
      disabledReasonCode: 'NONE'
    });
    assert.equal(parseAuthCapabilitiesResponse({
      ...authCapabilitiesBody(true),
      externalIdentity: {
        enabled: true,
        providers: [
          {
            providerKind: 'GOOGLE',
            clientSecret: 'secret'
          }
        ]
      }
    }), undefined);
    assert.equal(parseAuthCapabilitiesResponse({
      ...authCapabilitiesBody(true),
      externalIdentity: {
        enabled: true,
        providers: [
          {
            providerKind: 'SAML',
            providerId: 'saml',
            providerFamily: 'SAML',
            displayName: '<saml:Assertion>raw</saml:Assertion>',
            configured: true,
            enabled: true,
            loginPath: '/saml/login?rd=/saml/session',
            disabledReasonCode: 'NONE'
          }
        ]
      }
    }), undefined);
    assert.equal(parseAuthCapabilitiesResponse({
      ...authCapabilitiesBody(true),
      externalIdentity: {
        enabled: true,
        providers: [
          {
            providerKind: 'OIDC',
            providerId: 'google',
            providerFamily: 'GOOGLE',
            displayName: 'Google',
            configured: true,
            enabled: true,
            loginPath: 'https://accounts.google.example/start',
            disabledReasonCode: 'NONE'
          }
        ]
      }
    }), undefined);
    assert.equal(parseAuthCapabilitiesResponse({
      ...authCapabilitiesBody(true),
      recovery: {
        adminIssuedCompletion: true,
        selfServiceRequest: true,
        selfServiceRequestState: 'RAW_DELIVERY_POLICY',
        passwordCompletion: true,
        totpCompletion: true,
        elevatedAccountRequiresAdminRecovery: true,
        userMessageCode: 'ADMIN_ISSUED_RECOVERY_ONLY'
      }
    }), undefined);
    assert.equal(parseAuthCapabilitiesResponse({
      ...authCapabilitiesBody(true),
      recovery: {
        passwordReset: true,
        totpReset: true
      }
    }), undefined);
    assert.equal(parseAuthCapabilitiesResponse({
      ...authCapabilitiesBody(true),
      localLogin: {
        enabled: true,
        usernamePassword: true,
        totp: 'RAW_POLICY'
      }
    }), undefined);
  });

  it('rejects malformed or unknown session status responses', () => {
    assert.equal(parseSessionStatusResponse({
      state: 'AUTHENTICATED',
      requestId: 'req-1',
      correlationId: 'corr-1',
      subject: {
        subjectId: 42
      }
    }), undefined);
    assert.equal(parseSessionStatusResponse({
      state: 'FUTURE_STATE',
      requestId: 'req-1',
      correlationId: 'corr-1'
    }), undefined);
    assert.equal(parseSessionStatusResponse({
      state: 'ANONYMOUS',
      requestId: 'req-1'
    }), undefined);
  });

  it('parses typed visible index list responses', () => {
    assert.deepEqual(parseIndexListResponse({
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
    }), {
      indexes: [
        {
          indexId: 'public',
          state: 'OPEN',
          maySearch: true,
          searchUnavailableReason: undefined
        },
        {
          indexId: 'closed',
          state: 'CLOSED',
          maySearch: false,
          searchUnavailableReason: 'INDEX_NOT_OPEN'
        }
      ]
    });
  });

  it('rejects malformed visible index list responses', () => {
    assert.equal(parseIndexListResponse({
      indexes: [
        {
          indexId: 'public',
          state: 'OPEN'
        }
      ]
    }), undefined);
    assert.equal(parseIndexListResponse({
      indexes: [
        {
          indexId: 'public',
          state: 'OPEN',
          maySearch: false,
          searchUnavailableReason: 'RAW_POLICY_DETAIL'
        }
      ]
    }), undefined);
  });

  it('parses index lifecycle and operational results without unsafe disclosure fields', () => {
    assert.deepEqual(parseIndexLifecycleMutationResponse({
      status: 'CREATED',
      indexId: 'public',
      state: 'CLOSED'
    }), {
      status: 'CREATED',
      indexId: 'public',
      state: 'CLOSED'
    });
    assert.deepEqual(parseOperationalResult(operationalResultBody('diagnostics')), {
      action: 'diagnostics',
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
    });
    for (const fieldName of [
      'filesystemPath',
      'manifest',
      'ownerSubjectId',
      'roles',
      'claims',
      'token',
      'apiKey',
      'policyReason',
      'stackTrace',
      'exception'
    ]) {
      assert.equal(parseIndexLifecycleMutationResponse({
        status: 'OPENED',
        indexId: 'public',
        state: 'OPEN',
        [fieldName]: 'unsafe'
      }), undefined);
      assert.equal(parseOperationalResult({
        ...operationalResultBody('diagnostics'),
        [fieldName]: 'unsafe'
      }), undefined);
    }
  });

  it('parses active request lists by allow-list and rejects unsafe route data', () => {
    assert.deepEqual(parseActiveRequestListResponse(activeRequestListBody()), {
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
          elapsedMs: 42,
          state: 'RUNNING',
          deadlineClass: 'TRANSPORT_BOUNDARY'
        }
      ]
    });
    assert.deepEqual(parseActiveRequestListResponse({
      ...activeRequestListBody(),
      ignored: {
        nested: 'value'
      },
      activeRequests: [
        {
          ...activeRequestListBody().activeRequests[0],
          ignoredField: 'ignored'
        }
      ]
    }), parseActiveRequestListResponse(activeRequestListBody()));
    assert.deepEqual(parseActiveRequestListResponse({
      ...activeRequestListBody(),
      activeRequests: [
        {
          ...activeRequestListBody().activeRequests[0],
          rawHeaders: 'Bearer secret'
        }
      ]
    }), undefined);
    assert.deepEqual(parseActiveRequestListResponse({
      ...activeRequestListBody(),
      activeRequests: [
        {
          ...activeRequestListBody().activeRequests[0],
          routeIdentifier: '/v1/search?q=secret'
        }
      ]
    }), undefined);
    assert.deepEqual(parseActiveRequestListResponse({
      ...activeRequestListBody(),
      activeRequests: [
        {
          ...activeRequestListBody().activeRequests[0],
          token: 'secret'
        }
      ]
    }), undefined);
  });

  it('parses audit event summaries by allow-list and rejects unsafe fields', () => {
    assert.deepEqual(parseAuditEventInventoryResponse(auditEventInventoryBody()), auditEventInventoryBody());
    assert.equal(parseAuditEventInventoryResponse({
      ...auditEventInventoryBody(),
      token: 'secret'
    }), undefined);
    assert.equal(parseAuditEventInventoryResponse({
      ...auditEventInventoryBody(),
      events: [{
        ...auditEventSummaryBody(),
        rawQuery: 'secret=1'
      }]
    }), undefined);
    assert.equal(parseAuditEventInventoryResponse({
      ...auditEventInventoryBody(),
      events: [{
        ...auditEventSummaryBody(),
        reasonCode: 'Authorization: Bearer secret-token'
      }]
    }), undefined);
    assert.equal(parseAuditEventInventoryResponse({
      ...auditEventInventoryBody(),
      eventCount: 101
    }), undefined);
  });

  it('parses key-provider administration responses and rejects unsafe fields', () => {
    assert.equal(parseKeyProviderInventoryResponse(keyProviderInventoryBody())?.providers[0]?.providerKind, 'ZEROECHO');
    assert.equal(parseKeyInventoryResponse(keyInventoryBody())?.keys[0]?.keyReferenceId, 'key-public-search');

    assert.deepEqual(parseKeyProviderInventoryResponse({
      ...keyProviderInventoryBody(),
      ignored: 'value',
      providers: [
        {
          ...keyProviderBody(),
          ignored: 'value'
        }
      ]
    }), parseKeyProviderInventoryResponse(keyProviderInventoryBody()));
    assert.deepEqual(parseKeyInventoryResponse({
      ...keyInventoryBody(),
      ignored: 'value',
      keys: [
        {
          ...keySummaryBody(),
          ignored: 'value'
        }
      ]
    }), parseKeyInventoryResponse(keyInventoryBody()));

    for (const fieldName of [
      'rawKeyMaterial',
      'plaintextKey',
      'providerSecret',
      'custodyPath',
      'keyringPath',
      'kmsInternalId',
      'hsmInternalId',
      'fingerprint',
      'certificateMaterial',
      'stackTrace',
      'apiKey',
      'sourcePayload'
    ]) {
      assert.equal(parseKeyProviderInventoryResponse({
        status: 'SUCCESS',
        providerCount: 1,
        providers: [
          {
            ...keyProviderBody(),
            [fieldName]: 'unsafe'
          }
        ]
      }), undefined, fieldName);
      assert.equal(parseKeyInventoryResponse({
        status: 'SUCCESS',
        keyCount: 1,
        keys: [
          {
            ...keySummaryBody(),
            [fieldName]: 'unsafe'
          }
        ]
      }), undefined, fieldName);
    }

    for (const marker of [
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
    ]) {
      assert.equal(parseKeyProviderInventoryResponse({
        status: 'SUCCESS',
        providerCount: 1,
        providers: [
          {
            ...keyProviderBody(),
            providerKind: marker
          }
        ]
      }), undefined, marker);
      assert.equal(parseKeyInventoryResponse({
        status: 'SUCCESS',
        keyCount: 1,
        keys: [
          {
            ...keySummaryBody(),
            keyReferenceId: marker
          }
        ]
      }), undefined, marker);
    }
  });

  it('parses API-key lifecycle responses and enforces one-time secret boundaries', () => {
    assert.equal(parseApiKeyInventoryResponse(apiKeyInventoryBody())?.apiKeys[0]?.credentialId,
      'api-key-11111111-1111-1111-1111-111111111111');
    assert.equal(parseApiKeyIssueResponse(apiKeyIssueBody())?.oneTimeSecret,
      apiKeyOneTimeSecret());

    assert.deepEqual(parseApiKeyInventoryResponse({
      ...apiKeyInventoryBody(),
      ignored: 'value',
      apiKeys: [
        {
          ...apiKeySummaryBody(),
          ignored: 'value'
        }
      ]
    }), parseApiKeyInventoryResponse(apiKeyInventoryBody()));
    assert.equal(parseApiKeyInventoryResponse({
      ...apiKeyInventoryBody(),
      oneTimeSecret: apiKeyOneTimeSecret()
    }), undefined);
    assert.equal(parseApiKeyIssueResponse({
      ...apiKeyIssueBody(),
      oneTimeSecret: 'not-a-credential-secret'
    }), undefined);

    for (const fieldName of [
      'rawApiKey',
      'bearerToken',
      'verifierValue',
      'salt',
      'hash',
      'digest',
      'verificationSecretRef',
      'providerSecret',
      'custodyPath',
      'certificateMaterial',
      'stackTrace',
      'password',
      'totpSecret',
      'recoverySecret'
    ]) {
      assert.equal(parseApiKeyInventoryResponse({
        status: 'SUCCESS',
        apiKeyCount: 1,
        apiKeys: [
          {
            ...apiKeySummaryBody(),
            [fieldName]: 'unsafe'
          }
        ]
      }), undefined, fieldName);
      assert.equal(parseApiKeyIssueResponse({
        ...apiKeyIssueBody(),
        apiKey: {
          ...apiKeySummaryBody(),
          [fieldName]: 'unsafe'
        }
      }), undefined, fieldName);
    }

    for (const marker of [
      'Authorization: Bearer token-value',
      'rawApiKey=secret',
      'verifierValue=secret',
      'salt=hidden',
      'hash=hidden',
      'providerSecret=hidden',
      '/var/lib/egothor/keyring',
      'java.lang.IllegalStateException: stack trace',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      'hidden-subject-alpha'
    ]) {
      assert.equal(parseApiKeyInventoryResponse({
        status: 'SUCCESS',
        apiKeyCount: 1,
        apiKeys: [
          {
            ...apiKeySummaryBody(),
            subjectId: marker
          }
        ]
      }), undefined, marker);
      assert.equal(parseApiKeyIssueResponse({
        ...apiKeyIssueBody(),
        apiKey: {
          ...apiKeySummaryBody(),
          credentialId: marker
        }
      }), undefined, marker);
    }
  });

  it('parses external identity administration responses and rejects raw evidence markers', () => {
    assert.equal(parseExternalBindingInventoryResponse(externalBindingInventoryBody())?.bindings[0]?.mappingId,
      'mapping-1');
    assert.equal(parseExternalBindingMutationResponse(externalBindingMutationBody())?.binding?.subjectId,
      'subject-1');
    assert.equal(parseExternalEnrollmentAdministrationResponse(
      externalEnrollmentAdministrationBody()
    )?.policies[0]?.policyId, 'policy-1');
    assert.equal(parseExternalEnrollmentAdministrationResponse(
      externalEnrollmentAdministrationBody(true)
    )?.simulation?.decision, 'PENDING');

    assert.deepEqual(parseExternalBindingInventoryResponse({
      ...externalBindingInventoryBody(),
      ignored: 'value',
      bindings: [
        {
          ...externalBindingSummaryBody(),
          ignored: 'value'
        }
      ]
    }), parseExternalBindingInventoryResponse(externalBindingInventoryBody()));

    for (const fieldName of [
      'rawEvidence',
      'externalEvidence',
      'rawClaims',
      'claims',
      'accessToken',
      'providerSecret',
      'certificateMaterial',
      'trustStorePath',
      'filesystemPath',
      'stackTrace'
    ]) {
      assert.equal(parseExternalBindingInventoryResponse({
        status: 'SUCCESS',
        bindings: [
          {
            ...externalBindingSummaryBody(),
            [fieldName]: 'unsafe'
          }
        ]
      }), undefined, fieldName);
      assert.equal(parseExternalEnrollmentAdministrationResponse({
        ...externalEnrollmentAdministrationBody(),
        policies: [
          {
            ...externalEnrollmentPolicyBody(),
            [fieldName]: 'unsafe'
          }
        ]
      }), undefined, fieldName);
      assert.equal(parseExternalEnrollmentAdministrationResponse({
        ...externalEnrollmentAdministrationBody(),
        enrollments: [
          {
            ...pendingExternalEnrollmentBody(),
            [fieldName]: 'unsafe'
          }
        ]
      }), undefined, fieldName);
    }

    for (const marker of [
      'Authorization: Bearer token-value',
      'rawEvidence={"sub":"alice"}',
      'rawClaims=email=alice@example.test',
      'providerSecret=hidden',
      '-----BEGIN CERTIFICATE----- hidden -----END CERTIFICATE-----',
      '/var/lib/egothor/truststore',
      'java.lang.IllegalStateException: stack trace',
      'hidden-subject-alpha'
    ]) {
      assert.equal(parseExternalBindingInventoryResponse({
        status: 'SUCCESS',
        bindings: [
          {
            ...externalBindingSummaryBody(),
            providerId: marker
          }
        ]
      }), undefined, marker);
      assert.equal(parseExternalEnrollmentAdministrationResponse({
        ...externalEnrollmentAdministrationBody(),
        policies: [
          {
            ...externalEnrollmentPolicyBody(),
            policyId: marker
          }
        ]
      }), undefined, marker);
      assert.equal(parseExternalEnrollmentAdministrationResponse({
        ...externalEnrollmentAdministrationBody(),
        enrollments: [
          {
            ...pendingExternalEnrollmentBody(),
            enrollmentId: marker
          }
        ]
      }), undefined, marker);
    }
  });

  it('rejects malformed external identity administration response shapes', () => {
    assert.equal(parseExternalBindingInventoryResponse({
      status: 'SUCCESS',
      bindings: {}
    }), undefined);
    assert.equal(parseExternalBindingInventoryResponse({
      status: 'SUCCESS',
      bindings: [
        {
          ...externalBindingSummaryBody(),
          mappingId: 42
        }
      ]
    }), undefined);
    assert.equal(parseExternalBindingInventoryResponse({
      status: 'SUCCESS',
      bindings: [
        {
          ...externalBindingSummaryBody(),
          subjectId: undefined
        }
      ]
    }), undefined);
    assert.equal(parseExternalBindingMutationResponse({
      status: 'SUCCESS',
      affectedCount: 'one',
      binding: externalBindingSummaryBody()
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(),
      policies: {}
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(),
      enrollments: {}
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(),
      affectedCount: 'one'
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(),
      policies: [
        {
          ...externalEnrollmentPolicyBody(),
          mode: 'RAW_CLAIMS_ACCEPTED'
        }
      ]
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(),
      policies: [
        {
          ...externalEnrollmentPolicyBody(),
          policyId: undefined
        }
      ]
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(),
      enrollments: [
        {
          ...pendingExternalEnrollmentBody(),
          state: 'TOKEN_CAPTURED'
        }
      ]
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(),
      enrollments: [
        {
          ...pendingExternalEnrollmentBody(),
          createdAt: 12345
        }
      ]
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(true),
      simulation: {
        ...externalEnrollmentSimulationBody(),
        decision: 'RAW_TOKEN_ALLOWED'
      }
    }), undefined);
    assert.equal(parseExternalEnrollmentAdministrationResponse({
      ...externalEnrollmentAdministrationBody(true),
      simulation: {
        ...externalEnrollmentSimulationBody(),
        reason: 'Authorization: Bearer raw-token'
      }
    }), undefined);
  });

  it('parses pipeline administration responses and rejects unsafe descriptor fields', () => {
    assert.equal(parsePipelineComponentInventoryResponse(pipelineComponentInventoryBody())?.components[0]?.componentId,
      'plain-text');
    assert.equal(parsePipelineTemplateInventoryResponse(pipelineTemplateInventoryBody())?.templates[0]?.templateId,
      'plain-text-default');
    assert.equal(parsePipelineTemplateDetailResponse(pipelineTemplateDetailBody())?.template.descriptor?.analyzerName,
      'Plain text');
    assert.equal(parsePipelineTemplateMutationResponse(pipelineTemplateMutationBody())?.template.state, 'ACTIVE');
    assert.equal(parsePipelineTemplateBindResponse(pipelineBindBody())?.status, 'BOUND_PIPELINE');
    assert.equal(parsePipelineSimulationResponse(pipelineSimulationBody())?.tokenCount, 1);
    assert.equal(parsePipelineComponentPolicyResponse(pipelineComponentPolicyBody())?.component.simulationPolicy,
      'PROHIBITED');

    assert.deepEqual(parsePipelineTemplateInventoryResponse({
      ...pipelineTemplateInventoryBody(),
      ignored: 'value',
      templates: [
        {
          ...pipelineTemplateBody(),
          ignored: 'value'
        }
      ]
    }), parsePipelineTemplateInventoryResponse(pipelineTemplateInventoryBody()));

    for (const fieldName of [
      'className',
      'implementationClass',
      'script',
      'jarUrl',
      'pluginUrl',
      'serviceLoader',
      'networkUrl',
      'filePath',
      'absolutePath',
      'stackTrace',
      'providerSecret',
      'certificateMaterial'
    ]) {
      assert.equal(parsePipelineTemplateDetailResponse({
        template: {
          ...pipelineTemplateBody(),
          descriptor: {
            ...pipelineDescriptorBody(),
            [fieldName]: 'unsafe'
          }
        }
      }), undefined, fieldName);
      assert.equal(parsePipelineComponentInventoryResponse({
        status: 'SUCCESS',
        components: [
          {
            ...pipelineComponentBody(),
            [fieldName]: 'unsafe'
          }
        ]
      }), undefined, fieldName);
    }
    for (const marker of [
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
    ]) {
      assert.equal(parsePipelineComponentInventoryResponse({
        status: 'SUCCESS',
        components: [
          {
            ...pipelineComponentBody(),
            componentId: marker
          }
        ]
      }), undefined, marker);
      assert.equal(parsePipelineTemplateInventoryResponse({
        status: 'SUCCESS',
        templates: [
          {
            ...pipelineTemplateBody(),
            displayName: marker
          }
        ]
      }), undefined, marker);
      assert.equal(parsePipelineTemplateDetailResponse({
        template: {
          ...pipelineTemplateBody(true),
          descriptor: {
            ...pipelineDescriptorBody(),
            analyzerName: marker
          }
        }
      }), undefined, marker);
    }
  });

  it('parses security administration inventories without unsafe disclosure fields', () => {
    assert.deepEqual(parseSecurityMutationResponse(securityMutationBody()), {
      status: 'SUCCESS',
      affectedCount: 1
    });
    assert.equal(parseSubjectInventoryResponse(subjectInventoryBody())?.subjects[0]?.subjectId, 'subject-1');
    assert.equal(parseGroupInventoryResponse(groupInventoryBody())?.groups[0]?.groupId, 'group-1');
    assert.equal(parseRoleInventoryResponse(roleInventoryBody())?.roles[0]?.roleId, 'role-1');
    assert.deepEqual(parsePermissionCatalogResponse(permissionCatalogBody())?.permissions, ['INDEX_SEARCH']);
    assert.equal(
      parseDocumentServerPermissionPolicyResponse(documentServerPermissionPolicyBody('domain-alpha'))?.grants[0]?.principalType,
      'GROUP'
    );
    assert.equal(parseIndexSecurityInventoryResponse(indexSecurityInventoryBody())?.indexes[0]?.ownerSubjectId, 'subject-1');

    for (const fieldName of [
      'filesystemPath',
      'claims',
      'certificateMaterial',
      'rawEvidence',
      'token',
      'apiKey',
      'secret',
      'policyReason',
      'stackTrace',
      'exception'
    ]) {
      assert.equal(parseSecurityMutationResponse({
        ...securityMutationBody(),
        [fieldName]: 'unsafe'
      }), undefined);
      assert.equal(parseSubjectInventoryResponse({
        ...subjectInventoryBody(),
        [fieldName]: 'unsafe'
      }), undefined);
      assert.equal(parseIndexSecurityInventoryResponse({
        ...indexSecurityInventoryBody(),
        [fieldName]: 'unsafe'
      }), undefined);
    }

    for (const fieldName of [
      'claims',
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
      'stackTrace',
      'exception'
    ]) {
      assert.equal(parseDocumentServerPermissionPolicyResponse({
        ...documentServerPermissionPolicyBody('domain-alpha'),
        [fieldName]: 'unsafe'
      }), undefined);
    }
  });

  it('parses typed search responses with safe display metadata', () => {
    assert.deepEqual(parseSearchResponse({
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'public',
      offset: 0,
      limit: 10,
      returnedCount: 2,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'REPORTED',
      totalCount: 2,
      hits: [
        {
          rank: 1,
          fallbackText: 'Result 1',
          displayMetadata: {
            state: 'AVAILABLE',
            profile: 'egothor.search-result.v1',
            url: 'https://example.invalid/doc',
            title: 'Safe title',
            description: 'Safe description',
            source: 'Safe source',
            warnings: ['UNSAFE_URL_REJECTED']
          }
        },
        {
          rank: 2,
          fallbackText: 'Result 2',
          documentKeyMarker: 'DOCUMENT_KEY_PRESENT',
          displayMetadata: {
            state: 'AVAILABLE',
            profile: 'egothor.search-result.v2',
            title: 'Safe v2 title',
            description: 'Safe v2 description',
            source: 'docs/example.md'
          }
        }
      ]
    })?.hits.length, 2);
  });

  it('parses document-server result-card search responses with closed statuses', () => {
    const parsed = parseSearchResponse({
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'idx-docs-demo',
      offset: 0,
      limit: 10,
      returnedCount: 1,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'REPORTED',
      totalCount: 1,
      hits: [
        {
          rank: 1,
          fallbackText: 'Result 1',
          documentKeyMarker: 'DOCUMENT_KEY_PRESENT',
          displayMetadata: {
            state: 'AVAILABLE',
            profile: 'egothor.document-server-result-card.v1',
            source: 'sha256:0123456789abcdef'
          },
          documentServerResultCard: {
            state: 'MATERIALIZED',
            status: 'MATERIALIZED',
            reason: 'NONE',
            authorityReason: 'NONE',
            authorizationReason: 'ALLOWED',
            sourceKeyFingerprint: 'sha256:0123456789abcdef',
            resultCard: {
              title: {
                status: 'UNAVAILABLE'
              },
              url: {
                status: 'UNAVAILABLE'
              },
              description: {
                status: 'UNAVAILABLE'
              },
              snippetStatus: 'NO_PROJECTION',
              snippetReason: 'NO_SAFE_PROJECTION',
              snippetText: {
                status: 'UNAVAILABLE'
              }
            }
          }
        }
      ]
    });

    assert.equal(parsed?.hits[0]?.documentServerResultCard?.state, 'MATERIALIZED');
    assert.equal(parsed?.hits[0]?.documentServerResultCard?.resultCard?.title?.status, 'UNAVAILABLE');
    assert.equal(parsed?.hits[0]?.documentServerResultCard?.resultCard?.snippetStatus, 'NO_PROJECTION');

    const denied = parseSearchResponse({
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'idx-docs-demo',
      offset: 0,
      limit: 10,
      returnedCount: 1,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'REPORTED',
      totalCount: 1,
      hits: [
        {
          rank: 1,
          fallbackText: 'Result 1',
          displayMetadata: {
            state: 'NOT_RETURNED'
          },
          documentServerResultCard: {
            state: 'DENIED',
            status: 'DENIED',
            reason: 'AUTHORITY_DENIED',
            authorityReason: 'DOCUMENT_SERVER_TOKEN_SCOPE_DENIED',
            authorizationReason: 'INSUFFICIENT_OPERATION_PERMISSION'
          }
        }
      ]
    });

    assert.equal(denied?.hits[0]?.documentServerResultCard?.state, 'DENIED');
  });

  it('rejects malformed typed search responses', () => {
    assert.equal(parseSearchResponse({
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'public',
      offset: 0,
      limit: 10,
      returnedCount: 1,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'NOT_DISCLOSED',
      hits: []
    }), undefined);
    assert.equal(parseSearchResponse({
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'public',
      offset: 0,
      limit: 10,
      returnedCount: 1,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'RAW_COUNT',
      hits: [
        {
          rank: 1,
          fallbackText: 'Result 1',
          displayMetadata: {
            state: 'AVAILABLE',
            profile: 'wrong'
          }
        }
      ]
    }), undefined);
    assert.equal(parseSearchResponse({
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'public',
      offset: 0,
      limit: 10,
      returnedCount: 1,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'NOT_DISCLOSED',
      hits: [
        {
          rank: 1,
          fallbackText: 'Result 1',
          displayMetadata: {
            state: 'AVAILABLE',
            profile: 'egothor.document-server-result-card.v1'
          },
          documentServerResultCard: {
            state: 'NOT_REQUESTED',
            status: 'MATERIALIZED'
          }
        }
      ]
    }), undefined);
  });
});

function securityMutationBody() {
  return {
    status: 'SUCCESS',
    affectedCount: 1
  };
}

function subjectInventoryBody() {
  return {
    status: 'SUCCESS',
    subjects: [
      {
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
      }
    ]
  };
}

function groupInventoryBody() {
  return {
    status: 'SUCCESS',
    groups: [
      {
        groupId: 'group-1',
        enabled: true,
        displayName: 'Group One',
        memberSubjectIds: ['subject-1']
      }
    ]
  };
}

function roleInventoryBody() {
  return {
    status: 'SUCCESS',
    roles: [
      {
        roleId: 'role-1',
        enabled: true,
        displayName: 'Role One',
        permissions: ['INDEX_SEARCH']
      }
    ]
  };
}

function permissionCatalogBody() {
  return {
    status: 'SUCCESS',
    permissions: ['INDEX_SEARCH']
  };
}

function documentServerPermissionPolicyBody(domainId: string) {
  return {
    status: 'SUCCESS',
    domainId,
    enabled: true,
    generation: 1,
    policyFingerprint: 'sha256:document-server-policy-alpha',
    grantCount: 1,
    grants: [{
      principalType: 'GROUP',
      principalId: 'group-1',
      enabled: true,
      permissions: ['DOCUMENT_READ_CURRENT']
    }],
    requestId: 'req-document-policy',
    correlationId: 'corr-document-policy'
  };
}

function indexSecurityInventoryBody() {
  return {
    status: 'SUCCESS',
    indexes: [
      {
        indexId: 'public',
        ownerSubjectId: 'subject-1',
        state: 'OPEN',
        aclEntries: [
          {
            principalKind: 'SUBJECT',
            principalId: 'subject-1',
            permissions: ['INDEX_SEARCH'],
            enabled: true
          }
        ],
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
          allowedProviderIds: ['api-key'],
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
        confidentialityLevels: [
          {
            levelId: 'PUBLIC',
            rank: 0,
            enabled: true
          }
        ],
        integrityLevels: [
          {
            levelId: 'LOW',
            rank: 0,
            enabled: true
          }
        ]
      }
    ]
  };
}

function authCapabilitiesBody(localLoginEnabled: boolean) {
  return {
    requestId: 'req-capabilities',
    correlationId: 'corr-capabilities',
    localLogin: {
      enabled: localLoginEnabled,
      usernamePassword: localLoginEnabled,
      totp: localLoginEnabled ? 'REQUIRED' as const : 'DISABLED' as const
    },
    browserSession: {
      enabled: localLoginEnabled,
      defaultLifetimeSeconds: localLoginEnabled ? 259200 : 0
    },
    recovery: {
      adminIssuedCompletion: true,
      selfServiceRequest: false,
      selfServiceRequestState: 'UNAVAILABLE_MISSING_DELIVERY' as const,
      passwordCompletion: true,
      totpCompletion: true,
      elevatedAccountRequiresAdminRecovery: true,
      userMessageCode: 'ADMIN_ISSUED_RECOVERY_ONLY' as const
    },
    externalIdentity: {
      enabled: false,
      providers: []
    },
    apiKey: {
      browserLoginSupported: false
    },
    trustedProxyMtls: {
      supported: false
    }
  };
}

function operationalResultBody(action: string) {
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

function activeRequestListBody() {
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
        elapsedMs: 42,
        state: 'RUNNING',
        deadlineClass: 'TRANSPORT_BOUNDARY'
      }
    ]
  };
}

function auditEventInventoryBody() {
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
    events: [auditEventSummaryBody()]
  };
}

function auditEventSummaryBody() {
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

function keyProviderInventoryBody() {
  return {
    status: 'SUCCESS',
    providerCount: 1,
    providers: [keyProviderBody()]
  };
}

function keyProviderBody() {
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

function keyInventoryBody() {
  return {
    status: 'SUCCESS',
    keyCount: 1,
    keys: [keySummaryBody()]
  };
}

function keySummaryBody() {
  return {
    keyReferenceId: 'key-public-search',
    ownerSubjectId: 'subject-1',
    providerKind: 'ZEROECHO',
    algorithmId: 'AES-256',
    state: 'ACTIVE',
    usageReferences: ['idx-public_TERM_HASH_DERIVATION']
  };
}

function apiKeyInventoryBody() {
  return {
    status: 'SUCCESS',
    apiKeyCount: 1,
    apiKeys: [apiKeySummaryBody()]
  };
}

function apiKeyIssueBody() {
  return {
    status: 'SUCCESS',
    apiKey: apiKeySummaryBody(),
    oneTimeSecret: apiKeyOneTimeSecret(),
    custody: 'DISPLAY_ONCE'
  };
}

function apiKeySummaryBody() {
  return {
    credentialId: 'api-key-11111111-1111-1111-1111-111111111111',
    subjectId: 'subject-1',
    status: 'ACTIVE',
    notBefore: null,
    notAfter: '2026-06-09T00:00:00Z'
  };
}

function apiKeyOneTimeSecret() {
  return 'api-key-11111111-1111-1111-1111-111111111111.ABCDEFGHIJKLMNOPQRSTUVWXYZabcdef0123456789_-';
}

function externalBindingInventoryBody() {
  return {
    status: 'SUCCESS',
    bindings: [externalBindingSummaryBody()]
  };
}

function externalBindingMutationBody() {
  return {
    status: 'SUCCESS',
    affectedCount: 1,
    binding: externalBindingSummaryBody()
  };
}

function externalBindingSummaryBody() {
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
    verifiedBy: 'system',
    expiresAt: null
  };
}

function externalEnrollmentAdministrationBody(withSimulation = false) {
  return {
    status: 'SUCCESS',
    reason: 'EXTERNAL_IDENTITY_ADMINISTRATION_UPDATED',
    affectedCount: 1,
    policies: [externalEnrollmentPolicyBody()],
    enrollments: [pendingExternalEnrollmentBody()],
    ...(withSimulation ? { simulation: externalEnrollmentSimulationBody() } : {})
  };
}

function externalEnrollmentPolicyBody() {
  return {
    policyId: 'policy-1',
    enabled: true,
    mode: 'PENDING_APPROVAL',
    providerId: 'trusted-proxy',
    providerKindId: 'TRUSTED_PROXY',
    evidenceKindId: 'TRUSTED_PROXY_EXTERNAL',
    evidenceSchemaId: 'egothor.external.normalized.v1',
    matchMode: 'ANY',
    externalSubjectHash: null,
    claimNames: ['subject'],
    defaultClearanceLabel: 'PUBLIC',
    defaultClearanceRank: 0,
    defaultIntegrityLabel: 'ORDINARY',
    defaultIntegrityRank: 0,
    defaultCompartments: [],
    defaultGroupIds: [],
    defaultRoleIds: [],
    targetSubjectId: null,
    fallbackToPending: true,
    pendingTtlMinutes: 1440,
    createdAt: '2026-06-18T12:00:00Z',
    updatedAt: '2026-06-18T12:00:00Z',
    createdBy: 'system',
    updatedBy: 'system',
    policyFingerprint: fingerprint('b')
  };
}

function pendingExternalEnrollmentBody() {
  return {
    enrollmentId: 'enrollment-1',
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
    attemptCount: 1,
    decidedAt: null,
    decidedBy: null,
    decisionReason: null
  };
}

function externalEnrollmentSimulationBody() {
  return {
    decision: 'PENDING',
    reason: 'MANUAL_REVIEW_REQUIRED',
    policyId: 'policy-1',
    targetSubjectId: null,
    defaultClearanceLabel: 'PUBLIC',
    defaultClearanceRank: 0,
    defaultIntegrityLabel: 'ORDINARY',
    defaultIntegrityRank: 0,
    defaultCompartments: [],
    defaultGroupIds: [],
    defaultRoleIds: []
  };
}

function pipelineComponentInventoryBody() {
  return {
    status: 'SUCCESS',
    components: [pipelineComponentBody()]
  };
}

function pipelineComponentBody() {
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

function pipelineTemplateInventoryBody() {
  return {
    status: 'SUCCESS',
    templates: [pipelineTemplateBody()]
  };
}

function pipelineTemplateDetailBody() {
  return {
    template: pipelineTemplateBody(true)
  };
}

function pipelineTemplateMutationBody() {
  return {
    status: 'UPDATED',
    template: {
      ...pipelineTemplateBody(true),
      state: 'ACTIVE'
    }
  };
}

function pipelineTemplateBody(detail = false) {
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
    ...(detail ? { descriptor: pipelineDescriptorBody() } : {})
  };
}

function pipelineDescriptorBody() {
  return {
    analyzerName: 'Plain text',
    tokenizerComponentId: 'plain-text',
    tokenFilterComponentIds: ['lowercase'],
    languageTag: 'und',
    caseFolding: 'LOWER',
    stemming: 'NONE'
  };
}

function pipelineBindBody() {
  return {
    status: 'BOUND_PIPELINE',
    indexId: 'public',
    state: 'OPEN'
  };
}

function pipelineSimulationBody() {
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

function pipelineComponentPolicyBody() {
  return {
    status: 'UPDATED',
    component: {
      ...pipelineComponentBody(),
      simulationPolicy: 'PROHIBITED'
    }
  };
}

function fingerprint(seed: string): string {
  return `sha256:${seed.repeat(64)}`;
}

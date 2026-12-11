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
import { filter, firstValueFrom, of } from 'rxjs';

import { errorResult, successResult } from '../errors/redacted-error';
import {
  AuthCapabilitiesService,
  authCapabilitiesStateFromResult,
  externalProviderCapabilityAvailable,
  localLoginCapabilityAvailable,
  recoveryCapabilityAvailable,
  recoveryTotpCompletionAvailable,
  selfServiceRecoveryRequestAvailable
} from './auth-capabilities.service';

describe('AuthCapabilitiesService', () => {
  it('loads anonymous-safe auth capabilities without storing token material', async () => {
    const calls: string[] = [];
    const service = new AuthCapabilitiesService({
      authCapabilities: () => {
        calls.push('capabilities');
        return of(successResult(200, authCapabilitiesBody(true)));
      }
    } as never);

    const state = await firstValueFrom(service.state$.pipe(
      filter((candidate) => candidate.kind !== 'loading')
    ));

    assert.deepEqual(calls, ['capabilities']);
    assert.equal(state.kind, 'ready');
    assert.equal(localLoginCapabilityAvailable(state), true);
    assert.equal(recoveryCapabilityAvailable(state), true);
    assert.equal(selfServiceRecoveryRequestAvailable(state), false);
    assert.equal(state.capabilities.recovery.selfServiceRequest, false);
    assert.equal(state.capabilities.recovery.selfServiceRequestState, 'UNAVAILABLE_MISSING_DELIVERY');
    assert.equal(externalProviderCapabilityAvailable(state), false);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('uses a conservative unavailable state when capability discovery fails', () => {
    const state = authCapabilitiesStateFromResult(errorResult(0, {
      title: 'Backend unavailable',
      message: 'The backend endpoint could not be reached through the current origin.',
      category: 'backendUnavailable',
      statusCode: 0
    }));

    assert.equal(state.kind, 'unavailable');
    assert.equal(localLoginCapabilityAvailable(state), false);
    assert.equal(recoveryCapabilityAvailable(state), false);
    assert.equal(selfServiceRecoveryRequestAvailable(state), false);
    assert.equal(externalProviderCapabilityAvailable(state), false);
  });

  it('shows self-service recovery only when the precise capability is enabled', () => {
    const disabled = authCapabilitiesStateFromResult(successResult(200, authCapabilitiesBody(true)));
    const enabled = authCapabilitiesStateFromResult(successResult(200, {
      ...authCapabilitiesBody(true),
      recovery: {
        ...authCapabilitiesBody(true).recovery,
        selfServiceRequest: true,
        selfServiceRequestState: 'ENABLED' as const,
        userMessageCode: 'SELF_SERVICE_RECOVERY_AVAILABLE' as const
      }
    }));

    assert.equal(selfServiceRecoveryRequestAvailable(disabled), false);
    assert.equal(selfServiceRecoveryRequestAvailable(enabled), true);
  });

  it('shows completion recovery only for admin-issued password completion', () => {
    const enabled = authCapabilitiesStateFromResult(successResult(200, authCapabilitiesBody(true)));
    const noAdminIssuedCompletion = authCapabilitiesStateFromResult(successResult(200, {
      ...authCapabilitiesBody(true),
      recovery: {
        ...authCapabilitiesBody(true).recovery,
        adminIssuedCompletion: false
      }
    }));
    const noCompletionRoute = authCapabilitiesStateFromResult(successResult(200, {
      ...authCapabilitiesBody(true),
      recovery: {
        ...authCapabilitiesBody(true).recovery,
        passwordCompletion: false,
        totpCompletion: false
      }
    }));
    const totpOnlyCompletion = authCapabilitiesStateFromResult(successResult(200, {
      ...authCapabilitiesBody(true),
      recovery: {
        ...authCapabilitiesBody(true).recovery,
        passwordCompletion: false,
        totpCompletion: true
      }
    }));
    const passwordOnlyCompletion = authCapabilitiesStateFromResult(successResult(200, {
      ...authCapabilitiesBody(true),
      recovery: {
        ...authCapabilitiesBody(true).recovery,
        passwordCompletion: true,
        totpCompletion: false
      }
    }));

    assert.equal(recoveryCapabilityAvailable(enabled), true);
    assert.equal(recoveryTotpCompletionAvailable(enabled), true);
    assert.equal(recoveryCapabilityAvailable(noAdminIssuedCompletion), false);
    assert.equal(recoveryTotpCompletionAvailable(noAdminIssuedCompletion), false);
    assert.equal(recoveryCapabilityAvailable(noCompletionRoute), false);
    assert.equal(recoveryTotpCompletionAvailable(noCompletionRoute), false);
    assert.equal(recoveryCapabilityAvailable(totpOnlyCompletion), false);
    assert.equal(recoveryTotpCompletionAvailable(totpOnlyCompletion), false);
    assert.equal(recoveryCapabilityAvailable(passwordOnlyCompletion), true);
    assert.equal(recoveryTotpCompletionAvailable(passwordOnlyCompletion), false);
  });

  it('does not accept legacy password-reset or TOTP-reset capability shapes', () => {
    const legacy = authCapabilitiesStateFromResult(errorResult(200, {
      title: 'Unexpected backend response',
      message: 'The backend response could not be safely interpreted by this frontend version.',
      category: 'system',
      statusCode: 200
    }));

    assert.equal(recoveryCapabilityAvailable(legacy), false);
    assert.equal(selfServiceRecoveryRequestAvailable(legacy), false);
  });

  it('does not infer local login or providers from generic future capability', () => {
    const state = authCapabilitiesStateFromResult(successResult(200, {
      ...authCapabilitiesBody(false),
      externalIdentity: {
        enabled: true,
        providers: []
      }
    }));

    assert.equal(state.kind, 'ready');
    assert.equal(localLoginCapabilityAvailable(state), false);
    assert.equal(externalProviderCapabilityAvailable(state), false);
  });
});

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
  const names = ['token', 'session', 'password', 'totp', 'credential'];
  for (let index = 0; index < storage.length; index += 1) {
    const key = storage.key(index);
    if (key && names.some((name) => key.toLowerCase().includes(name))) {
      return true;
    }
  }
  return false;
}

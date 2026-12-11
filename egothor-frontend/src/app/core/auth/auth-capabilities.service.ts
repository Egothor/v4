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

import { Injectable } from '@angular/core';
import { BehaviorSubject, Observable, map, shareReplay, startWith, switchMap } from 'rxjs';

import {
  AuthCapabilitiesResponse,
  AuthExternalIdentityProviderFamily,
  AuthExternalIdentityProviderSummary,
  BackendApiService
} from '../api/public-backend-api.service';
import { ApiResult, RedactedError } from '../errors/redacted-error';

export type FrontendAuthCapabilitiesState =
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly capabilities: AuthCapabilitiesResponse;
    }
  | {
      readonly kind: 'unavailable';
      readonly error?: RedactedError;
    };

export const loadingAuthCapabilitiesState: FrontendAuthCapabilitiesState = {
  kind: 'loading'
};

export const unavailableAuthCapabilitiesState: FrontendAuthCapabilitiesState = {
  kind: 'unavailable'
};

@Injectable({
  providedIn: 'root'
})
export class AuthCapabilitiesService {
  public readonly state$: Observable<FrontendAuthCapabilitiesState>;
  private readonly refreshSubject = new BehaviorSubject<void>(undefined);

  public constructor(private readonly backendApi: BackendApiService) {
    this.state$ = this.refreshSubject.pipe(
      switchMap(() => this.backendApi.authCapabilities().pipe(
        map(authCapabilitiesStateFromResult),
        startWith(loadingAuthCapabilitiesState)
      )),
      shareReplay({
        bufferSize: 1,
        refCount: true
      })
    );
  }

  public refresh(): void {
    this.refreshSubject.next(undefined);
  }
}

export function authCapabilitiesStateFromResult(
  result: ApiResult<AuthCapabilitiesResponse>
): FrontendAuthCapabilitiesState {
  if (!result.ok) {
    return {
      kind: 'unavailable',
      error: result.error
    };
  }
  return {
    kind: 'ready',
    capabilities: result.body
  };
}

export function localLoginCapabilityAvailable(state: FrontendAuthCapabilitiesState): boolean {
  if (state.kind !== 'ready') {
    return false;
  }
  return state.capabilities.localLogin.enabled
    && state.capabilities.localLogin.usernamePassword
    && state.capabilities.localLogin.totp !== 'DISABLED';
}

export function recoveryCapabilityAvailable(state: FrontendAuthCapabilitiesState): boolean {
  if (state.kind !== 'ready') {
    return false;
  }
  return state.capabilities.recovery.adminIssuedCompletion
    && state.capabilities.recovery.passwordCompletion;
}

export function recoveryTotpCompletionAvailable(state: FrontendAuthCapabilitiesState): boolean {
  if (state.kind !== 'ready') {
    return false;
  }
  return state.capabilities.recovery.adminIssuedCompletion
    && state.capabilities.recovery.passwordCompletion
    && state.capabilities.recovery.totpCompletion;
}

export function selfServiceRecoveryRequestAvailable(state: FrontendAuthCapabilitiesState): boolean {
  if (state.kind !== 'ready') {
    return false;
  }
  return state.capabilities.recovery.selfServiceRequest
    && state.capabilities.recovery.selfServiceRequestState === 'ENABLED';
}

export function externalProviderCapabilityAvailable(state: FrontendAuthCapabilitiesState): boolean {
  if (state.kind !== 'ready') {
    return false;
  }
  return state.capabilities.externalIdentity.enabled
    && state.capabilities.externalIdentity.providers.some((provider) => provider.enabled === true);
}

export function oidcProvider(
  state: FrontendAuthCapabilitiesState,
  family: AuthExternalIdentityProviderFamily
): AuthExternalIdentityProviderSummary | undefined {
  if (state.kind !== 'ready') {
    return undefined;
  }
  return state.capabilities.externalIdentity.providers.find((provider) => provider.providerFamily === family);
}

export function oidcProviderAvailable(
  state: FrontendAuthCapabilitiesState,
  family: AuthExternalIdentityProviderFamily
): boolean {
  const provider = oidcProvider(state, family);
  return provider?.providerKind === 'OIDC'
    && provider.enabled === true
    && provider.configured === true
    && provider.loginPath !== undefined;
}

export function samlProvider(state: FrontendAuthCapabilitiesState): AuthExternalIdentityProviderSummary | undefined {
  if (state.kind !== 'ready') {
    return undefined;
  }
  return state.capabilities.externalIdentity.providers.find((provider) => provider.providerFamily === 'SAML');
}

export function samlProviderAvailable(state: FrontendAuthCapabilitiesState): boolean {
  const provider = samlProvider(state);
  return provider?.providerKind === 'SAML'
    && provider.enabled === true
    && provider.configured === true
    && provider.loginPath !== undefined;
}

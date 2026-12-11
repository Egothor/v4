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

import { ApiResult, RedactedError } from '../errors/redacted-error';
import {
  AdminCapabilities,
  AuthenticationMethodFamily,
  SessionStatusResponse,
  emptyAdminCapabilities
} from '../api/public-backend-api.service';
import { UiLanguage, initialLanguage } from '../i18n/language-preferences';
import { translate, translateWithParams } from '../i18n/translations';
import { SafeSessionDisplay, SessionDisplayPolicy } from './session-display-policy';

export type FrontendSessionState =
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'anonymous';
    }
  | {
      readonly kind: 'authenticated';
      readonly subject: string;
      readonly authenticationMethodFamily?: AuthenticationMethodFamily;
      readonly mfaSatisfied?: boolean;
      readonly expiresAt?: string;
      readonly adminCapabilities: AdminCapabilities;
    }
  | {
      readonly kind: 'unavailable';
      readonly error: RedactedError;
    };

export const loadingSessionState: FrontendSessionState = {
  kind: 'loading'
};

export const anonymousSessionState: FrontendSessionState = {
  kind: 'anonymous'
};

export function sessionStateFromCurrentSessionResult(result: ApiResult<SessionStatusResponse>): FrontendSessionState {
  if (!result.ok) {
    if (result.statusCode === 401) {
      return anonymousSessionState;
    }

    return {
      kind: 'unavailable',
      error: result.error
    };
  }

  if (result.body.state === 'ANONYMOUS') {
    return anonymousSessionState;
  }

  if (result.body.state === 'UNAVAILABLE') {
    return {
      kind: 'unavailable',
      error: {
        title: 'Session unavailable',
        message: 'The backend reported that session status is unavailable.',
        category: 'system',
        requestId: result.body.requestId,
        correlationId: result.body.correlationId
      }
    };
  }

  if (result.body.state !== 'AUTHENTICATED') {
    return unsupportedSessionState();
  }

  const subject = safeDisplayText(result.body.subject?.subjectId) ?? 'Authenticated transport session';
  return {
    kind: 'authenticated',
    subject,
    authenticationMethodFamily: result.body.authenticationMethodFamily,
    mfaSatisfied: result.body.mfaSatisfied,
    expiresAt: safeDisplayText(result.body.expiresAt),
    adminCapabilities: result.body.adminCapabilities ?? emptyAdminCapabilities
  };
}

export function safeSessionDisplay(
  state: FrontendSessionState,
  policy: SessionDisplayPolicy,
  language: UiLanguage = initialLanguage
): SafeSessionDisplay {
  if (state.kind === 'loading') {
    return {
      primaryText: translate('sessionDisplay.checking', language)
    };
  }

  if (state.kind === 'anonymous') {
    return {
      primaryText: translate('sessionDisplay.anonymous', language),
      secondaryText: translate('sessionDisplay.localSignInAvailable', language)
    };
  }

  if (state.kind === 'unavailable') {
    return {
      primaryText: translate('sessionDisplay.unavailable', language),
      secondaryText: translate('sessionDisplay.statusUnavailable', language)
    };
  }

  if (policy === 'minimal') {
    return {
      primaryText: state.subject
    };
  }

  if (policy === 'conservative') {
    return {
      primaryText: state.subject,
      secondaryText: sessionSecondaryText(state, language)
    };
  }

  return {
    primaryText: state.subject,
    secondaryText: sessionSecondaryText(state, language),
    detailText: sessionDetailText(state, language)
  };
}

function unsupportedSessionState(): FrontendSessionState {
  return {
    kind: 'unavailable',
    error: {
      title: 'Session unavailable',
      message: 'The backend returned a session state this frontend cannot safely interpret.',
      category: 'system'
    }
  };
}

function authenticationMethodText(value: AuthenticationMethodFamily | undefined, language: UiLanguage): string {
  if (value === 'API_KEY') {
    return translate('sessionDisplay.apiKey', language);
  }
  if (value === 'TRUSTED_PROXY_MTLS') {
    return translate('sessionDisplay.mtls', language);
  }
  if (value === 'LOCAL_PASSWORD_MFA') {
    return translate('sessionDisplay.localMfa', language);
  }
  if (value === 'EXTERNAL_OIDC') {
    return translate('sessionDisplay.externalOidc', language);
  }
  if (value === 'EXTERNAL_SAML') {
    return translate('sessionDisplay.externalSaml', language);
  }
  if (value === 'DEVELOPMENT_TRUSTED') {
    return translate('sessionDisplay.developmentTrusted', language);
  }
  return translate('sessionDisplay.authenticatedTransport', language);
}

function sessionSecondaryText(
  state: Extract<FrontendSessionState, { readonly kind: 'authenticated' }>,
  language: UiLanguage
): string {
  if (state.authenticationMethodFamily === 'LOCAL_PASSWORD_MFA') {
    return translate('sessionDisplay.signedInLocalMfa', language);
  }
  return authenticationMethodText(state.authenticationMethodFamily, language);
}

function sessionDetailText(
  state: Extract<FrontendSessionState, { readonly kind: 'authenticated' }>,
  language: UiLanguage
): string {
  if (state.expiresAt) {
    return translateWithParams('sessionDisplay.expiresAt', {
      expiresAt: state.expiresAt
    }, language);
  }
  if (state.authenticationMethodFamily === 'TRUSTED_PROXY_MTLS') {
    return translate('sessionDisplay.mtlsDetail', language);
  }
  if (state.authenticationMethodFamily === 'EXTERNAL_OIDC' || state.authenticationMethodFamily === 'EXTERNAL_SAML') {
    return translate('sessionDisplay.externalDetail', language);
  }
  if (state.authenticationMethodFamily !== 'LOCAL_PASSWORD_MFA') {
    return translate('sessionDisplay.backendAuthoritative', language);
  }
  return translate('sessionDisplay.localMfaDetail', language);
}

function safeDisplayText(value: unknown): string | undefined {
  if (typeof value !== 'string') {
    return undefined;
  }

  const trimmed = value.trim();
  if (trimmed.length === 0) {
    return undefined;
  }

  if (trimmed.length > 128) {
    return trimmed.slice(0, 128);
  }

  return trimmed;
}

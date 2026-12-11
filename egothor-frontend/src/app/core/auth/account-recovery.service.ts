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
import { BehaviorSubject, Observable, of, tap } from 'rxjs';

import {
  BackendApiService,
  RecoveryCompletionResponse,
  RecoveryConfirmRequest,
  RecoveryConfirmResponse,
  RecoveryPasswordCompleteRequest,
  RecoveryRequestInitiationRequest,
  RecoveryRequestInitiationResponse,
  RecoveryTotpCompleteRequest
} from '../api/public-backend-api.service';
import { ApiResult, RedactedError, errorResult } from '../errors/redacted-error';

export type AccountRecoveryAction =
  | 'request'
  | 'confirm'
  | 'password'
  | 'totp';

export type AccountRecoveryActionState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
      readonly action: AccountRecoveryAction;
    }
  | {
      readonly kind: 'success';
      readonly action: 'request';
      readonly message: string;
    }
  | {
      readonly kind: 'passwordRequired';
      readonly message: string;
    }
  | {
      readonly kind: 'totpRequired';
      readonly message: string;
    }
  | {
      readonly kind: 'totpEnrollment';
      readonly message: string;
      readonly totpProvisioningSecret?: string;
      readonly totpSecretRef?: string;
    }
  | {
      readonly kind: 'complete';
      readonly message: string;
    }
  | {
      readonly kind: 'validationError';
      readonly message: string;
    }
  | {
      readonly kind: 'failed';
      readonly action: AccountRecoveryAction;
      readonly message: string;
      readonly error?: RedactedError;
    }
  | {
      readonly kind: 'unavailable';
      readonly action: AccountRecoveryAction;
      readonly message: string;
      readonly error?: RedactedError;
    };

export const idleAccountRecoveryActionState: AccountRecoveryActionState = {
  kind: 'idle'
};

export const genericRecoveryRequestAcceptedMessage =
  'If recovery is available for this account, instructions will be sent through the configured recovery channel.';
export const genericRecoveryConfirmFailedMessage = 'The recovery information could not be confirmed.';
export const genericRecoveryPasswordFailedMessage = 'Password recovery could not be completed.';
export const genericRecoveryTotpFailedMessage = 'TOTP recovery could not be completed.';
export const genericRecoveryCompleteMessage = 'Account recovery is complete. Sign in with your updated credentials.';

@Injectable({
  providedIn: 'root'
})
export class AccountRecoveryService {
  private readonly stateSubject = new BehaviorSubject<AccountRecoveryActionState>(idleAccountRecoveryActionState);
  private passwordRecoveryToken?: string;
  private totpRecoveryToken?: string;
  private totpProvisioningSecret?: string;
  private totpSecretRef?: string;

  public readonly state$: Observable<AccountRecoveryActionState> = this.stateSubject.asObservable();

  public constructor(private readonly backendApi: BackendApiService) {
  }

  public requestRecovery(username: string): Observable<ApiResult<RecoveryRequestInitiationResponse>> {
    const request = buildRecoveryRequest(username);
    if (typeof request === 'string') {
      this.stateSubject.next({
        kind: 'validationError',
        message: request
      });
      return of(errorResult(0, {
        title: 'Account recovery unavailable',
        message: request,
        category: 'system'
      }));
    }

    this.stateSubject.next({
      kind: 'loading',
      action: 'request'
    });
    return this.backendApi.requestRecovery(request).pipe(
      tap((result: ApiResult<RecoveryRequestInitiationResponse>) => {
        this.stateSubject.next(recoveryRequestStateFromResult(result));
      })
    );
  }

  public confirmRecovery(username: string, recoverySecret: string): Observable<ApiResult<RecoveryConfirmResponse>> {
    this.clearRecoveryTransactionState();
    const request = buildRecoveryConfirmRequest(username, recoverySecret);
    if (typeof request === 'string') {
      this.stateSubject.next({
        kind: 'validationError',
        message: request
      });
      return of(errorResult(0, {
        title: 'Account recovery unavailable',
        message: request,
        category: 'system'
      }));
    }

    this.stateSubject.next({
      kind: 'loading',
      action: 'confirm'
    });
    return this.backendApi.confirmRecovery(request).pipe(
      tap((result: ApiResult<RecoveryConfirmResponse>) => {
        this.stateSubject.next(this.recoveryConfirmStateFromResult(result));
      })
    );
  }

  public completePassword(
    newPassword: string,
    newPasswordConfirmation: string
  ): Observable<ApiResult<RecoveryCompletionResponse>> {
    const request = this.buildPasswordCompleteRequest(newPassword, newPasswordConfirmation);
    if (typeof request === 'string') {
      this.stateSubject.next({
        kind: 'validationError',
        message: request
      });
      return of(errorResult(0, {
        title: 'Account recovery unavailable',
        message: request,
        category: 'system'
      }));
    }

    this.stateSubject.next({
      kind: 'loading',
      action: 'password'
    });
    return this.backendApi.completeRecoveryPassword(request).pipe(
      tap((result: ApiResult<RecoveryCompletionResponse>) => {
        this.stateSubject.next(this.recoveryPasswordStateFromResult(result));
      })
    );
  }

  public completeTotp(): Observable<ApiResult<RecoveryCompletionResponse>> {
    const request = this.buildTotpCompleteRequest();
    if (typeof request === 'string') {
      this.stateSubject.next({
        kind: 'validationError',
        message: request
      });
      return of(errorResult(0, {
        title: 'Account recovery unavailable',
        message: request,
        category: 'system'
      }));
    }

    this.stateSubject.next({
      kind: 'loading',
      action: 'totp'
    });
    return this.backendApi.completeRecoveryTotp(request).pipe(
      tap((result: ApiResult<RecoveryCompletionResponse>) => {
        this.stateSubject.next(this.recoveryTotpStateFromResult(result));
      })
    );
  }

  public finishCompletion(): void {
    this.clearRecoveryTransactionState();
    this.stateSubject.next({
      kind: 'complete',
      message: genericRecoveryCompleteMessage
    });
  }

  public failTotpContinuationUnavailable(): void {
    this.clearRecoveryTransactionState();
    this.stateSubject.next({
      kind: 'unavailable',
      action: 'totp',
      message: genericRecoveryTotpFailedMessage
    });
  }

  public reset(): void {
    this.clearRecoveryTransactionState();
    this.stateSubject.next(idleAccountRecoveryActionState);
  }

  private recoveryConfirmStateFromResult(result: ApiResult<RecoveryConfirmResponse>): AccountRecoveryActionState {
    if (!result.ok) {
      this.clearRecoveryTransactionState();
      return recoveryCompletionFailureState(
        'confirm',
        result,
        genericRecoveryConfirmFailedMessage
      );
    }

    this.passwordRecoveryToken = result.body.passwordRecoveryToken;
    this.totpRecoveryToken = result.body.totpRecoveryToken;
    return {
      kind: 'passwordRequired',
      message: 'Enter a new password for this account recovery.'
    };
  }

  private buildPasswordCompleteRequest(
    newPassword: string,
    newPasswordConfirmation: string
  ): RecoveryPasswordCompleteRequest | string {
    if (!this.passwordRecoveryToken) {
      return 'Confirm the recovery information before setting a new password.';
    }
    if (newPassword.length === 0 || newPasswordConfirmation.length === 0) {
      return 'Enter and confirm the new password.';
    }
    if (newPassword.length > 256 || newPasswordConfirmation.length > 256) {
      return 'The new password is too long.';
    }
    if (newPassword !== newPasswordConfirmation) {
      return 'The password fields do not match.';
    }
    return {
      passwordRecoveryToken: this.passwordRecoveryToken,
      newPassword
    };
  }

  private recoveryPasswordStateFromResult(result: ApiResult<RecoveryCompletionResponse>): AccountRecoveryActionState {
    this.passwordRecoveryToken = undefined;
    if (!result.ok) {
      this.clearRecoveryTransactionState();
      return recoveryCompletionFailureState(
        'password',
        result,
        genericRecoveryPasswordFailedMessage
      );
    }

    if (result.body.totpPendingRebind) {
      if (!this.totpRecoveryToken) {
        this.clearRecoveryTransactionState();
        return {
          kind: 'failed',
          action: 'totp',
          message: genericRecoveryTotpFailedMessage
        };
      }
      return {
        kind: 'totpRequired',
        message: 'Complete TOTP recovery before signing in.'
      };
    }

    this.clearRecoveryTransactionState();
    return {
      kind: 'complete',
      message: genericRecoveryCompleteMessage
    };
  }

  private buildTotpCompleteRequest(): RecoveryTotpCompleteRequest | string {
    if (!this.totpRecoveryToken) {
      return 'Confirm the recovery information before completing TOTP recovery.';
    }
    return {
      totpRecoveryToken: this.totpRecoveryToken
    };
  }

  private recoveryTotpStateFromResult(result: ApiResult<RecoveryCompletionResponse>): AccountRecoveryActionState {
    this.totpRecoveryToken = undefined;
    if (!result.ok) {
      this.clearRecoveryTransactionState();
      return recoveryCompletionFailureState(
        'totp',
        result,
        genericRecoveryTotpFailedMessage
      );
    }

    this.totpProvisioningSecret = result.body.totpProvisioningSecret;
    this.totpSecretRef = result.body.totpSecretRef;
    if (this.totpProvisioningSecret || this.totpSecretRef) {
      return {
        kind: 'totpEnrollment',
        message: 'Add this recovery TOTP material to your authenticator before signing in.',
        totpProvisioningSecret: this.totpProvisioningSecret,
        totpSecretRef: this.totpSecretRef
      };
    }

    this.clearRecoveryTransactionState();
    return {
      kind: 'complete',
      message: genericRecoveryCompleteMessage
    };
  }

  private clearRecoveryTransactionState(): void {
    this.passwordRecoveryToken = undefined;
    this.totpRecoveryToken = undefined;
    this.totpProvisioningSecret = undefined;
    this.totpSecretRef = undefined;
  }
}

function buildRecoveryRequest(username: string): RecoveryRequestInitiationRequest | string {
  const trimmed = username.trim();
  if (trimmed.length === 0) {
    return 'Enter the account username.';
  }
  if (trimmed.length > 128) {
    return 'Account identifier is too long.';
  }
  return {
    username: trimmed
  };
}

function buildRecoveryConfirmRequest(username: string, recoverySecret: string): RecoveryConfirmRequest | string {
  const trimmedUsername = username.trim();
  const trimmedRecoverySecret = recoverySecret.trim();
  if (trimmedUsername.length === 0) {
    return 'Enter the account username.';
  }
  if (trimmedUsername.length > 128) {
    return 'Account identifier is too long.';
  }
  if (trimmedRecoverySecret.length === 0) {
    return 'Enter the recovery code.';
  }
  if (trimmedRecoverySecret.length > 256) {
    return 'Recovery code is too long.';
  }
  return {
    username: trimmedUsername,
    recoverySecret: trimmedRecoverySecret
  };
}

function recoveryRequestStateFromResult(
  result: ApiResult<RecoveryRequestInitiationResponse>
): AccountRecoveryActionState {
  if (result.ok) {
    return {
      kind: 'success',
      action: 'request',
      message: genericRecoveryRequestAcceptedMessage
    };
  }

  if (result.statusCode === 429) {
    return {
      kind: 'failed',
      action: 'request',
      message: 'Recovery requests are temporarily limited. Try again later.',
      error: result.error
    };
  }
  if (result.statusCode === 503) {
    return {
      kind: 'unavailable',
      action: 'request',
      message: 'Self-service recovery is not available in this deployment.',
      error: result.error
    };
  }
  if (result.statusCode === 400) {
    return {
      kind: 'validationError',
      message: 'Check the account identifier and try again.'
    };
  }
  if (result.statusCode === 0 || result.error.category === 'backendUnavailable') {
    return {
      kind: 'unavailable',
      action: 'request',
      message: 'Account recovery cannot be reached right now.',
      error: result.error
    };
  }

  return {
    kind: 'failed',
    action: 'request',
    message: 'Account recovery could not be requested.',
    error: result.error
  };
}

function recoveryCompletionFailureState(
  action: AccountRecoveryAction,
  result: ApiResult<unknown>,
  genericMessage: string
): AccountRecoveryActionState {
  if (result.ok) {
    return {
      kind: 'failed',
      action,
      message: genericMessage
    };
  }
  if (result.statusCode === 0 || result.error.category === 'backendUnavailable') {
    return {
      kind: 'unavailable',
      action,
      message: 'Account recovery cannot be reached right now.',
      error: result.error
    };
  }
  return {
    kind: 'failed',
    action,
    message: genericMessage,
    error: result.error
  };
}

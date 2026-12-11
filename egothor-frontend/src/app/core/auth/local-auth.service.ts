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

import { BackendApiService, LocalLoginRequest, LogoutResponse, SessionStatusResponse } from '../api/public-backend-api.service';
import { ApiResult, RedactedError, errorResult } from '../errors/redacted-error';

export type LocalAuthActionState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
      readonly action: 'login' | 'logout';
    }
  | {
      readonly kind: 'success';
      readonly action: 'login' | 'logout';
    }
  | {
      readonly kind: 'validationError';
      readonly message: string;
    }
  | {
      readonly kind: 'failed';
      readonly action: 'login' | 'logout';
      readonly message: string;
      readonly error?: RedactedError;
    }
  | {
      readonly kind: 'unavailable';
      readonly action: 'login' | 'logout';
      readonly error: RedactedError;
    };

export const idleLocalAuthActionState: LocalAuthActionState = {
  kind: 'idle'
};

@Injectable({
  providedIn: 'root'
})
export class LocalAuthService {
  private readonly stateSubject = new BehaviorSubject<LocalAuthActionState>(idleLocalAuthActionState);

  public readonly state$: Observable<LocalAuthActionState> = this.stateSubject.asObservable();

  public constructor(private readonly backendApi: BackendApiService) {
  }

  public login(request: LocalLoginRequest): Observable<ApiResult<SessionStatusResponse>> {
    const validationMessage = validateLoginRequest(request);
    if (validationMessage) {
      this.stateSubject.next({
        kind: 'validationError',
        message: validationMessage
      });
      return of(errorResult(0, {
        title: 'Sign in unavailable',
        message: validationMessage,
        category: 'system'
      }));
    }

    this.stateSubject.next({
      kind: 'loading',
      action: 'login'
    });
    return this.backendApi.localLogin(request).pipe(
      tap((result: ApiResult<SessionStatusResponse>) => {
        this.stateSubject.next(actionStateFromResult('login', result));
      })
    );
  }

  public logout(): Observable<ApiResult<LogoutResponse>> {
    this.stateSubject.next({
      kind: 'loading',
      action: 'logout'
    });
    return this.backendApi.logout().pipe(
      tap((result: ApiResult<LogoutResponse>) => {
        this.stateSubject.next(actionStateFromResult('logout', result));
      })
    );
  }

  public reset(): void {
    this.stateSubject.next(idleLocalAuthActionState);
  }
}

function validateLoginRequest(request: LocalLoginRequest): string | undefined {
  if (request.username.trim().length === 0
      || request.password.length === 0
      || request.totpCode.trim().length === 0) {
    return 'Enter username, password, and TOTP code.';
  }
  return undefined;
}

function actionStateFromResult<T>(
  action: 'login' | 'logout',
  result: ApiResult<T>
): LocalAuthActionState {
  if (result.ok) {
    return {
      kind: 'success',
      action
    };
  }

  if (result.statusCode === 0 || result.error.category === 'backendUnavailable') {
    return {
      kind: 'unavailable',
      action,
      error: result.error
    };
  }

  if (action === 'login') {
    return {
      kind: 'failed',
      action,
      message: 'Sign in failed. Check your credentials and TOTP code.',
      error: result.error
    };
  }

  return {
    kind: 'failed',
    action,
    message: 'Sign out could not be completed.',
    error: result.error
  };
}

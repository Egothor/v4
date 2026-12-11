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
import { firstValueFrom, of } from 'rxjs';

import { errorResult, successResult } from '../errors/redacted-error';
import { LocalAuthService } from './local-auth.service';

describe('LocalAuthService', () => {
  it('posts local login credentials without storing tokens or credentials', async () => {
    const calls: unknown[] = [];
    const service = new LocalAuthService({
      localLogin: (request: unknown) => {
        calls.push(request);
        return of(successResult(200, {
          state: 'AUTHENTICATED',
          requestId: 'req-login',
          correlationId: 'corr-login',
          subject: {
            subjectId: 'alice'
          },
          authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
          mfaSatisfied: true
        }));
      }
    } as never);

    const result = await firstValueFrom(service.login({
      username: 'alice',
      password: 'secret',
      totpCode: '123456'
    }));

    assert.equal(result.ok, true);
    assert.deepEqual(calls, [
      {
        username: 'alice',
        password: 'secret',
        totpCode: '123456'
      }
    ]);
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('uses generic non-enumerating login failure text', async () => {
    const service = new LocalAuthService({
      localLogin: () => of(errorResult(401, {
        title: 'Authentication required',
        message: 'The operation could not be completed.',
        category: 'authenticationRequired',
        statusCode: 401
      }))
    } as never);

    await firstValueFrom(service.login({
      username: 'unknown',
      password: 'wrong',
      totpCode: '000000'
    }));
    const state = await firstValueFrom(service.state$);

    assert.equal(state.kind, 'failed');
    if (state.kind === 'failed') {
      assert.equal(state.message, 'Sign in failed. Check your credentials and TOTP code.');
      assert.equal(state.message.includes('username'), false);
    }
  });

  it('turns backend unavailable login failures into unavailable state', async () => {
    const service = new LocalAuthService({
      localLogin: () => of(errorResult(0, {
        title: 'Backend unavailable',
        message: 'The backend endpoint could not be reached through the current origin.',
        category: 'backendUnavailable',
        statusCode: 0
      }))
    } as never);

    await firstValueFrom(service.login({
      username: 'alice',
      password: 'secret',
      totpCode: '123456'
    }));
    const state = await firstValueFrom(service.state$);

    assert.equal(state.kind, 'unavailable');
  });

  it('posts logout and does not expose live-session revocation state', async () => {
    const calls: string[] = [];
    const service = new LocalAuthService({
      logout: () => {
        calls.push('logout');
        return of(successResult(200, {
          status: 'LOGGED_OUT',
          requestId: 'req-logout',
          correlationId: 'corr-logout'
        }));
      }
    } as never);

    const result = await firstValueFrom(service.logout());
    const state = await firstValueFrom(service.state$);

    assert.equal(result.ok, true);
    assert.deepEqual(calls, ['logout']);
    assert.equal('revoked' in result.body, false);
    assert.deepEqual(state, {
      kind: 'success',
      action: 'logout'
    });
  });
});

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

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
import {
  AccountRecoveryService,
  genericRecoveryCompleteMessage,
  genericRecoveryConfirmFailedMessage,
  genericRecoveryPasswordFailedMessage,
  genericRecoveryTotpFailedMessage,
  genericRecoveryRequestAcceptedMessage
} from './account-recovery.service';

describe('AccountRecoveryService', () => {
  it('submits bounded recovery requests without storing credential material', async () => {
    const calls: unknown[] = [];
    const service = new AccountRecoveryService({
      requestRecovery: (request: unknown) => {
        calls.push(request);
        return of(successResult(202, {
          status: 'ACCEPTED',
          requestId: 'req-recovery',
          correlationId: 'corr-recovery'
        }));
      }
    } as never);

    const result = await firstValueFrom(service.requestRecovery(' alice '));

    assert.equal(result.ok, true);
    assert.deepEqual(calls, [
      {
        username: 'alice'
      }
    ]);
    assert.equal(await latestStateKind(service), 'success');
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('maps accepted, throttled, unavailable, validation, and backend failures to safe messages', async () => {
    const accepted = new AccountRecoveryService(backendWithResult(successResult(202, {
      status: 'ACCEPTED',
      requestId: 'req-recovery',
      correlationId: 'corr-recovery'
    })));
    await firstValueFrom(accepted.requestRecovery('alice'));
    assert.equal(await latestStateMessage(accepted), genericRecoveryRequestAcceptedMessage);

    const throttled = new AccountRecoveryService(backendWithResult(errorResult(429, {
      title: 'Request failed',
      message: 'raw throttle backend message with alice@example.test',
      category: 'system',
      statusCode: 429
    })));
    await firstValueFrom(throttled.requestRecovery('alice'));
    assert.equal(await latestStateMessage(throttled), 'Recovery requests are temporarily limited. Try again later.');

    const unavailable = new AccountRecoveryService(backendWithResult(errorResult(503, {
      title: 'Request failed',
      message: 'smtp.example.test failed',
      category: 'system',
      statusCode: 503
    })));
    await firstValueFrom(unavailable.requestRecovery('alice'));
    assert.equal(await latestStateMessage(unavailable), 'Self-service recovery is not available in this deployment.');

    const malformed = new AccountRecoveryService(backendWithResult(errorResult(400, {
      title: 'Request failed',
      message: 'username alice is invalid',
      category: 'system',
      statusCode: 400
    })));
    await firstValueFrom(malformed.requestRecovery('alice'));
    assert.equal(await latestStateMessage(malformed), 'Check the account identifier and try again.');

    const failed = new AccountRecoveryService(backendWithResult(errorResult(500, {
      title: 'Request failed',
      message: 'java.lang.IllegalStateException: /tmp/server-path',
      category: 'system',
      statusCode: 500
    })));
    await firstValueFrom(failed.requestRecovery('alice'));
    assert.equal(await latestStateMessage(failed), 'Account recovery could not be requested.');
  });

  it('rejects empty and oversized account identifiers before calling the backend', async () => {
    const calls: unknown[] = [];
    const service = new AccountRecoveryService({
      requestRecovery: (request: unknown) => {
        calls.push(request);
        return of(successResult(202, {
          status: 'ACCEPTED',
          requestId: 'req-recovery',
          correlationId: 'corr-recovery'
        }));
      }
    } as never);

    await firstValueFrom(service.requestRecovery(' '));
    assert.equal(await latestStateMessage(service), 'Enter the account username.');

    await firstValueFrom(service.requestRecovery('a'.repeat(129)));
    assert.equal(await latestStateMessage(service), 'Account identifier is too long.');
    assert.deepEqual(calls, []);
  });

  it('confirms recovery with username and recovery code, then completes password without subject id', async () => {
    const calls: Array<{
      readonly method: string;
      readonly request: unknown;
    }> = [];
    const service = new AccountRecoveryService({
      requestRecovery: () => of(successResult(202, {
        status: 'ACCEPTED',
        requestId: 'req-recovery',
        correlationId: 'corr-recovery'
      })),
      confirmRecovery: (request: unknown) => {
        calls.push({
          method: 'confirm',
          request
        });
        return of(successResult(200, {
          status: 'CONFIRMED',
          passwordRecoveryToken: 'password-transaction',
          expiresAt: '2026-06-16T12:00:00Z',
          totpRequired: false
        }));
      },
      completeRecoveryPassword: (request: unknown) => {
        calls.push({
          method: 'password',
          request
        });
        return of(successResult(200, {
          status: 'PASSWORD_RESET',
          totpPendingRebind: false
        }));
      },
      completeRecoveryTotp: () => {
        throw new Error('TOTP completion should not be called.');
      }
    } as never);

    const confirmed = await firstValueFrom(service.confirmRecovery(' alice ', ' recovery-code '));
    assert.equal(confirmed.ok, true);
    assert.equal(await latestStateKind(service), 'passwordRequired');

    const completed = await firstValueFrom(service.completePassword('new-password', 'new-password'));
    assert.equal(completed.ok, true);
    assert.equal(await latestStateMessage(service), genericRecoveryCompleteMessage);
    assert.deepEqual(calls, [
      {
        method: 'confirm',
        request: {
          username: 'alice',
          recoverySecret: 'recovery-code'
        }
      },
      {
        method: 'password',
        request: {
          passwordRecoveryToken: 'password-transaction',
          newPassword: 'new-password'
        }
      }
    ]);
    for (const call of calls) {
      assert.equal('subjectId' in (call.request as Record<string, unknown>), false);
    }
    assert.equal(hasBrowserStorageCredentials(), false);
  });

  it('keeps TOTP transaction material in memory only and clears it after reset', async () => {
    const calls: Array<{
      readonly method: string;
      readonly request: unknown;
    }> = [];
    const service = new AccountRecoveryService({
      confirmRecovery: (request: unknown) => {
        calls.push({
          method: 'confirm',
          request
        });
        return of(successResult(200, {
          status: 'CONFIRMED',
          passwordRecoveryToken: 'password-transaction',
          totpRecoveryToken: 'totp-transaction',
          expiresAt: '2026-06-16T12:00:00Z',
          totpRequired: true
        }));
      },
      completeRecoveryPassword: (request: unknown) => {
        calls.push({
          method: 'password',
          request
        });
        return of(successResult(200, {
          status: 'PASSWORD_RESET',
          totpPendingRebind: true
        }));
      },
      completeRecoveryTotp: (request: unknown) => {
        calls.push({
          method: 'totp',
          request
        });
        return of(successResult(200, {
          status: 'TOTP_REBOUND',
          totpPendingRebind: false,
          totpProvisioningSecret: 'JBSWY3DPEHPK3PXP',
          totpSecretRef: 'mfa-totp-1'
        }));
      }
    } as never);

    await firstValueFrom(service.confirmRecovery('alice', 'recovery-code'));
    await firstValueFrom(service.completePassword('new-password', 'new-password'));
    assert.equal(await latestStateKind(service), 'totpRequired');

    const completedTotp = await firstValueFrom(service.completeTotp());
    assert.equal(completedTotp.ok, true);
    assert.deepEqual(await latestStateSnapshot(service), {
      kind: 'totpEnrollment',
      message: 'Add this recovery TOTP material to your authenticator before signing in.',
      totpProvisioningSecret: 'JBSWY3DPEHPK3PXP',
      totpSecretRef: 'mfa-totp-1'
    });
    assert.deepEqual(calls, [
      {
        method: 'confirm',
        request: {
          username: 'alice',
          recoverySecret: 'recovery-code'
        }
      },
      {
        method: 'password',
        request: {
          passwordRecoveryToken: 'password-transaction',
          newPassword: 'new-password'
        }
      },
      {
        method: 'totp',
        request: {
          totpRecoveryToken: 'totp-transaction'
        }
      }
    ]);
    assert.equal(hasBrowserStorageCredentials(), false);

    service.reset();
    const afterReset = await firstValueFrom(service.completeTotp());
    assert.equal(afterReset.ok, false);
    assert.equal(calls.length, 3);
    assert.equal(await latestStateMessage(service), 'Confirm the recovery information before completing TOTP recovery.');
  });

  it('clears recovery transaction state when TOTP continuation is unavailable', async () => {
    const calls: string[] = [];
    const service = new AccountRecoveryService({
      confirmRecovery: () => of(successResult(200, {
        status: 'CONFIRMED',
        passwordRecoveryToken: 'password-transaction',
        totpRecoveryToken: 'totp-transaction',
        expiresAt: '2026-06-16T12:00:00Z',
        totpRequired: true
      })),
      completeRecoveryPassword: () => of(successResult(200, {
        status: 'PASSWORD_RESET',
        totpPendingRebind: true
      })),
      completeRecoveryTotp: () => {
        calls.push('totp');
        return of(successResult(200, {
          status: 'TOTP_REBOUND',
          totpPendingRebind: false
        }));
      }
    } as never);

    await firstValueFrom(service.confirmRecovery('alice', 'recovery-code'));
    await firstValueFrom(service.completePassword('new-password', 'new-password'));
    service.failTotpContinuationUnavailable();
    assert.equal(await latestStateKind(service), 'unavailable');
    assert.equal(await latestStateMessage(service), genericRecoveryTotpFailedMessage);

    const afterUnavailable = await firstValueFrom(service.completeTotp());

    assert.equal(afterUnavailable.ok, false);
    assert.deepEqual(calls, []);
    assert.equal(await latestStateMessage(service), 'Confirm the recovery information before completing TOTP recovery.');
  });

  it('maps completion failures to generic redacted messages without rendering raw backend details', async () => {
    const confirmFailed = new AccountRecoveryService({
      confirmRecovery: () => of(errorResult(422, {
        title: 'Request failed',
        message: 'raw backend says account alice is disabled',
        category: 'system',
        statusCode: 422
      }))
    } as never);
    await firstValueFrom(confirmFailed.confirmRecovery('alice', 'wrong-code'));
    assert.equal(await latestStateMessage(confirmFailed), genericRecoveryConfirmFailedMessage);

    const passwordFailed = new AccountRecoveryService({
      confirmRecovery: () => of(successResult(200, {
        status: 'CONFIRMED',
        passwordRecoveryToken: 'password-transaction',
        expiresAt: '2026-06-16T12:00:00Z',
        totpRequired: false
      })),
      completeRecoveryPassword: () => of(errorResult(500, {
        title: 'Request failed',
        message: 'java.lang.IllegalStateException: /tmp/server-path',
        category: 'system',
        statusCode: 500
      }))
    } as never);
    await firstValueFrom(passwordFailed.confirmRecovery('alice', 'recovery-code'));
    await firstValueFrom(passwordFailed.completePassword('new-password', 'new-password'));
    assert.equal(await latestStateMessage(passwordFailed), genericRecoveryPasswordFailedMessage);

    const totpFailed = new AccountRecoveryService({
      confirmRecovery: () => of(successResult(200, {
        status: 'CONFIRMED',
        passwordRecoveryToken: 'password-transaction',
        totpRecoveryToken: 'totp-transaction',
        expiresAt: '2026-06-16T12:00:00Z',
        totpRequired: true
      })),
      completeRecoveryPassword: () => of(successResult(200, {
        status: 'PASSWORD_RESET',
        totpPendingRebind: true
      })),
      completeRecoveryTotp: () => of(errorResult(400, {
        title: 'Request failed',
        message: 'totp token expired for subject alice',
        category: 'system',
        statusCode: 400
      }))
    } as never);
    await firstValueFrom(totpFailed.confirmRecovery('alice', 'recovery-code'));
    await firstValueFrom(totpFailed.completePassword('new-password', 'new-password'));
    await firstValueFrom(totpFailed.completeTotp());
    assert.equal(await latestStateMessage(totpFailed), genericRecoveryTotpFailedMessage);
  });
});

function backendWithResult(result: ReturnType<typeof successResult> | ReturnType<typeof errorResult>): never {
  return {
    requestRecovery: () => of(result)
  } as never;
}

async function latestStateKind(service: AccountRecoveryService): Promise<string> {
  const state = await firstValueFrom(service.state$);
  return state.kind;
}

async function latestStateMessage(service: AccountRecoveryService): Promise<string | undefined> {
  const state = await firstValueFrom(service.state$);
  return 'message' in state ? state.message : undefined;
}

async function latestStateSnapshot(service: AccountRecoveryService): Promise<unknown> {
  return firstValueFrom(service.state$);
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

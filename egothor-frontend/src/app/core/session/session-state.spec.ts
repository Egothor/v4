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

import { errorResult, successResult } from '../errors/redacted-error';
import {
  safeSessionDisplay,
  sessionStateFromCurrentSessionResult
} from './session-state';

describe('session state handling', () => {
  it('treats a 401 current-session response as anonymous', () => {
    const state = sessionStateFromCurrentSessionResult(errorResult(401, {
      title: 'Authentication required',
      message: 'Anonymous',
      statusCode: 401
    }));

    assert.equal(state.kind, 'anonymous');
  });

  it('uses the typed anonymous session response as anonymous state', () => {
    const state = sessionStateFromCurrentSessionResult(successResult(200, {
      state: 'ANONYMOUS',
      requestId: 'req-1',
      correlationId: 'corr-1'
    }));

    assert.equal(state.kind, 'anonymous');
  });

  it('represents an authenticated typed session with safe fields only', () => {
    const state = sessionStateFromCurrentSessionResult(successResult(200, {
      state: 'AUTHENTICATED',
      requestId: 'req-2',
      correlationId: 'corr-2',
      subject: {
        subjectId: 'alice'
      },
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      mfaSatisfied: true,
      expiresAt: '2026-06-18T12:00:00Z'
    }));

    assert.equal(state.kind, 'authenticated');
    if (state.kind === 'authenticated') {
      assert.equal(state.subject, 'alice');
      assert.equal(state.authenticationMethodFamily, 'LOCAL_PASSWORD_MFA');
      assert.equal(state.mfaSatisfied, true);
      assert.equal(state.expiresAt, '2026-06-18T12:00:00Z');
      assert.equal(state.adminCapabilities.adminConsole, false);
    }
  });

  it('uses display policy only to reduce safe backend-returned session data', () => {
    const state = sessionStateFromCurrentSessionResult(successResult(200, {
      state: 'AUTHENTICATED',
      requestId: 'req-3',
      correlationId: 'corr-3',
      subject: {
        subjectId: 'alice'
      },
      authenticationMethodFamily: 'API_KEY'
    }));

    assert.deepEqual(safeSessionDisplay(state, 'minimal'), {
      primaryText: 'alice'
    });
    assert.deepEqual(safeSessionDisplay(state, 'conservative'), {
      primaryText: 'alice',
      secondaryText: 'Authenticated transport: API key'
    });
  });

  it('displays local browser-session expiry only as safe text', () => {
    const state = sessionStateFromCurrentSessionResult(successResult(200, {
      state: 'AUTHENTICATED',
      requestId: 'req-5',
      correlationId: 'corr-5',
      subject: {
        subjectId: 'alice'
      },
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      mfaSatisfied: true,
      expiresAt: '2026-06-18T12:00:00Z'
    }));

    assert.deepEqual(safeSessionDisplay(state, 'full'), {
      primaryText: 'alice',
      secondaryText: 'Signed in with local password and MFA',
      detailText: 'Session expires at 2026-06-18T12:00:00Z'
    });
  });

  it('displays trusted proxy mTLS status without certificate details', () => {
    const state = sessionStateFromCurrentSessionResult(successResult(200, {
      state: 'AUTHENTICATED',
      requestId: 'req-mtls',
      correlationId: 'corr-mtls',
      subject: {
        subjectId: 'proxy-user'
      },
      authenticationMethodFamily: 'TRUSTED_PROXY_MTLS'
    }));

    assert.deepEqual(safeSessionDisplay(state, 'full'), {
      primaryText: 'proxy-user',
      secondaryText: 'Authenticated transport: trusted proxy mTLS',
      detailText: 'Trusted reverse proxy and backend own certificate validation; frontend shows only safe status.'
    });
    assert.equal(JSON.stringify(safeSessionDisplay(state, 'full')).includes('BEGIN CERTIFICATE'), false);
    assert.equal(JSON.stringify(safeSessionDisplay(state, 'full')).includes('X-Forwarded-Client-Cert'), false);
  });

  it('collapses unknown authentication mechanisms to generic safe status', () => {
    const state = sessionStateFromCurrentSessionResult(successResult(200, {
      state: 'AUTHENTICATED',
      requestId: 'req-unknown',
      correlationId: 'corr-unknown',
      subject: {
        subjectId: 'proxy-user'
      },
      authenticationMethodFamily: 'UNKNOWN'
    }));

    assert.deepEqual(safeSessionDisplay(state, 'full'), {
      primaryText: 'proxy-user',
      secondaryText: 'Authenticated transport session',
      detailText: 'Backend authentication remains authoritative for this transport.'
    });
  });

  it('falls back safely for an unsupported typed session state', () => {
    const state = sessionStateFromCurrentSessionResult(successResult(200, {
      state: 'FUTURE_STATE',
      requestId: 'req-4',
      correlationId: 'corr-4'
    } as never));

    assert.equal(state.kind, 'unavailable');
    if (state.kind === 'unavailable') {
      assert.equal(state.error.title, 'Session unavailable');
      assert.equal(state.error.category, 'system');
    }
  });
});

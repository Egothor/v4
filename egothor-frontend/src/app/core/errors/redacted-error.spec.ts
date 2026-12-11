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

import { hasOperationalReference, parseRedactedHttpError, RedactedError } from './redacted-error';

describe('redacted error utilities', () => {
  it('detects request or correlation references without inspecting raw details', () => {
    const error: RedactedError = {
      title: 'Request failed',
      message: 'The operation could not be completed.',
      requestId: 'req-123'
    };

    assert.equal(hasOperationalReference(error), true);
  });

  it('treats errors without safe ids as lacking an operational reference', () => {
    const error: RedactedError = {
      title: 'Request failed',
      message: 'The operation could not be completed.'
    };

    assert.equal(hasOperationalReference(error), false);
  });

  it('parses the backend error envelope without exposing raw details', () => {
    const error = parseRedactedHttpError({
      status: 403,
      body: {
        error: {
          code: 'INDEX_HIDDEN',
          message: 'The requested resource is not available.',
          requestId: 'req-safe',
          correlationId: 'corr-safe',
          retryable: false,
          details: [
            '/var/lib/egothor/indexes/private'
          ]
        }
      }
    });

    assert.equal(error.title, 'Not available');
    assert.equal(error.message, 'The requested resource is not available.');
    assert.equal(error.errorCode, 'INDEX_HIDDEN');
    assert.equal(error.requestId, 'req-safe');
    assert.equal(error.correlationId, 'corr-safe');
    assert.equal(error.retryable, false);
    assert.deepEqual(Object.keys(error).includes('details'), false);
  });

  it('turns transport failures into a backend unavailable error', () => {
    const error = parseRedactedHttpError({
      status: 0
    });

    assert.equal(error.category, 'backendUnavailable');
    assert.equal(error.message, 'The backend endpoint could not be reached through the current origin.');
  });
});

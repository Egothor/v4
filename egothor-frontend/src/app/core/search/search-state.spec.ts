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
  canMoveNext,
  defaultSearchLimit,
  nextOffset,
  previousOffset,
  requestFromInput,
  searchStateFromResult
} from './search-state';

describe('search state handling', () => {
  it('metaindex pagination preserves target', () => {
    const request = requestFromInput({
      selectedIndex: { kind: 'META_INDEX', id: 'group', label: 'Group', state: 'AVAILABLE', maySearch: true },
      query: 'alpha', offset: 10, limit: 10
    });
    assert.deepEqual(request, {
      indexId: 'group', targetKind: 'META_INDEX', query: 'alpha', offset: 10, limit: 10
    });
    assert.equal(typeof request, 'object');
    if (typeof request === 'string') {
      return;
    }
    const state = searchStateFromResult(request, successResult(200, {
      requestId: 'req-1', correlationId: 'corr-1', indexId: 'group', offset: 10, limit: 10,
      returnedCount: 10, resultWindowLimit: 100, totalCountDisclosure: 'NOT_DISCLOSED',
      pageToken: 'opaque', paginationMode: 'CACHED',
      hits: Array.from({ length: 10 }, (_value, index) => ({
        rank: index + 11, score: 3.5, fallbackText: `Result ${index + 11}`,
        displayMetadata: { state: 'NOT_RETURNED' as const }
      }))
    }));
    assert.equal(state.kind, 'success');
    assert.equal(nextOffset(state), 20);
    assert.equal(previousOffset(state), 0);
    if (state.kind === 'success') {
      assert.equal(state.response.pageToken, 'opaque');
      assert.equal(state.response.hits[0].score, 3.5);
      assert.equal(state.totalCountText, undefined);
    }
  });
  it('validates selected index and query before backend search', () => {
    assert.equal(requestFromInput({
      query: 'alpha'
    }), 'Select an available index before searching.');
    assert.equal(requestFromInput({
      selectedIndex: {
        id: 'closed',
        label: 'closed',
        state: 'CLOSED',
        maySearch: false
      },
      query: 'alpha'
    }), 'The selected index is not searchable at the current authentication or assurance level.');
    assert.equal(requestFromInput({
      selectedIndex: {
        id: 'public',
        label: 'public',
        state: 'OPEN',
        maySearch: true
      },
      query: '   '
    }), 'Enter a search query.');
  });

  it('builds canonical offset and limit requests', () => {
    const request = requestFromInput({
      selectedIndex: {
        id: 'public',
        label: 'public',
        state: 'OPEN',
        maySearch: true
      },
      query: ' alpha ',
      offset: 10,
      limit: 10
    });

    assert.deepEqual(request, {
      indexId: 'public',
      query: 'alpha',
      offset: 10,
      limit: defaultSearchLimit
    });
  });

  it('represents successful empty and non-empty search results', () => {
    const request = {
      indexId: 'public',
      query: 'alpha',
      offset: 0,
      limit: 10
    };
    const success = searchStateFromResult(request, successResult(200, {
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'public',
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
          }
        }
      ]
    }));
    const empty = searchStateFromResult(request, successResult(200, {
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'public',
      offset: 10,
      limit: 10,
      returnedCount: 0,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'NOT_DISCLOSED',
      hits: []
    }));

    assert.equal(success.kind, 'success');
    assert.equal(empty.kind, 'empty');
    assert.equal(success.kind === 'success' && success.totalCountText, '1 result');
  });

  it('separates backend redacted errors from network unavailability', () => {
    const request = {
      indexId: 'public',
      query: 'alpha',
      offset: 0,
      limit: 10
    };
    const backend = searchStateFromResult(request, errorResult(422, {
      title: 'Request failed',
      message: 'Search result window is outside the supported bounds.',
      category: 'system',
      statusCode: 422,
      errorCode: 'SEARCH_WINDOW_INVALID'
    }));
    const unavailable = searchStateFromResult(request, errorResult(0, {
      title: 'Backend unavailable',
      message: 'The backend endpoint could not be reached through the current origin.',
      category: 'backendUnavailable',
      statusCode: 0
    }));

    assert.equal(backend.kind, 'backendError');
    assert.equal(unavailable.kind, 'unavailable');
  });

  it('calculates bounded previous and next offsets without precise total inference', () => {
    const request = {
      indexId: 'public',
      query: 'alpha',
      offset: 10,
      limit: 10
    };
    const state = searchStateFromResult(request, successResult(200, {
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'public',
      offset: 10,
      limit: 10,
      returnedCount: 10,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'NOT_DISCLOSED',
      hits: Array.from({ length: 10 }, (_value, index) => ({
        rank: index + 11,
        fallbackText: `Result ${index + 11}`,
        displayMetadata: {
          state: 'NOT_RETURNED' as const
        }
      }))
    }));

    assert.equal(state.kind, 'success');
    assert.equal(canMoveNext(request, state.kind === 'success' ? state.response : neverResponse()), true);
    assert.equal(nextOffset(state), 20);
    assert.equal(previousOffset(state), 0);
  });

  it('caps public result navigation at ten pages', () => {
    const request = {
      indexId: 'public',
      query: 'alpha',
      offset: 90,
      limit: 10
    };
    const state = searchStateFromResult(request, successResult(200, {
      requestId: 'req-1',
      correlationId: 'corr-1',
      indexId: 'public',
      offset: 90,
      limit: 10,
      returnedCount: 10,
      resultWindowLimit: 5000,
      totalCountDisclosure: 'NOT_DISCLOSED',
      hits: Array.from({ length: 10 }, (_value, index) => ({
        rank: index + 91,
        fallbackText: `Result ${index + 91}`,
        displayMetadata: {
          state: 'NOT_RETURNED' as const
        }
      }))
    }));

    assert.equal(state.kind, 'success');
    assert.equal(canMoveNext(request, state.kind === 'success' ? state.response : neverResponse()), false);
    assert.equal(nextOffset(state), undefined);
    assert.equal(previousOffset(state), 80);
  });
});

function neverResponse(): never {
  throw new Error('Unexpected test branch.');
}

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
  hasSearchableIndexes,
  hasVisibleIndexes,
  indexListStateFromResult,
  selectableIndexes,
  searchTargetStateFromResult
} from './index-list-state';

describe('index list state handling', () => {
  it('projects server-authorized search targets and handles empty or failed discovery', () => {
    const ready = searchTargetStateFromResult(successResult(200, { targets: [
      { kind: 'META_INDEX', id: 'group', label: 'Allowed group' }
    ] }));
    assert.equal(ready.kind, 'ready');
    if (ready.kind === 'ready') {
      assert.deepEqual(ready.indexes, [{ kind: 'META_INDEX', id: 'group',
        label: 'Allowed group', state: 'AVAILABLE', maySearch: true }]);
    }
    assert.deepEqual(searchTargetStateFromResult(successResult(200, { targets: [] })), {
      kind: 'ready', indexes: []
    });
    assert.equal(searchTargetStateFromResult(errorResult(401, {
      title: 'Authentication required', message: 'Unavailable'
    })).kind, 'unavailable');
  });
  it('represents backend-searchable indexes as selectable options', () => {
    const state = indexListStateFromResult(successResult(200, {
      indexes: [
        {
          indexId: 'public',
          state: 'OPEN',
          maySearch: true
        }
      ]
    }));

    assert.equal(state.kind, 'ready');
    assert.equal(hasVisibleIndexes(state), true);
    assert.equal(hasSearchableIndexes(state), true);
    assert.deepEqual(selectableIndexes(state).map((index) => index.id), ['public']);
    if (state.kind === 'ready') {
      assert.deepEqual(state.indexes[0], {
        id: 'public',
        label: 'public',
        state: 'OPEN',
        maySearch: true,
        unavailableReason: undefined,
        unavailableText: undefined
      });
    }
  });

  it('keeps maySearch false indexes visible but unavailable', () => {
    const state = indexListStateFromResult(successResult(200, {
      indexes: [
        {
          indexId: 'closed',
          state: 'CLOSED',
          maySearch: false,
          searchUnavailableReason: 'INDEX_NOT_OPEN'
        }
      ]
    }));

    assert.equal(state.kind, 'ready');
    assert.equal(hasVisibleIndexes(state), true);
    assert.equal(hasSearchableIndexes(state), false);
    assert.deepEqual(selectableIndexes(state), []);
    if (state.kind === 'ready') {
      assert.equal(state.indexes[0]?.unavailableText, 'Index is not open');
    }
  });

  it('represents an empty anonymous-visible list without inventing hidden indexes', () => {
    const state = indexListStateFromResult(successResult(200, {
      indexes: []
    }));

    assert.equal(state.kind, 'ready');
    assert.equal(hasVisibleIndexes(state), false);
    assert.equal(hasSearchableIndexes(state), false);
    assert.deepEqual(selectableIndexes(state), []);
  });

  it('redacts index-list request failures', () => {
    const state = indexListStateFromResult(errorResult(0, {
      title: 'Backend unavailable',
      message: 'The backend endpoint could not be reached through the current origin.',
      category: 'backendUnavailable',
      statusCode: 0
    }));

    assert.equal(state.kind, 'unavailable');
    if (state.kind === 'unavailable') {
      assert.equal(state.error.title, 'Backend unavailable');
      assert.equal(state.error.category, 'backendUnavailable');
    }
  });
});

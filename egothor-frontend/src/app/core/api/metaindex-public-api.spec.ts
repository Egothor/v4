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
import { HttpResponse } from '@angular/common/http';
import { firstValueFrom, of } from 'rxjs';

import {
  BackendApiService,
  parseMetaIndexSearchResponse,
  parseSearchTargetListResponse
} from './public-backend-api.service';

describe('metaindex public API', () => {
  it('uses the authorized target route and accepts only distinct target ids', async () => {
    const urls: string[] = [];
    const service = new BackendApiService({
      get: (url: string) => {
        urls.push(url);
        return of(new HttpResponse({ status: 200, body: {
          targets: [{ kind: 'META_INDEX', id: 'group', label: 'Allowed group' }]
        } }));
      }
    } as never);
    const result = await firstValueFrom(service.listSearchTargets());
    assert.equal(result.ok, true);
    assert.deepEqual(urls, ['/v1/search-targets']);
    assert.deepEqual(parseSearchTargetListResponse({ targets: [] }), { targets: [] });
    assert.equal(parseSearchTargetListResponse({ targets: [
      { kind: 'META_INDEX', id: 'group', label: 'Group' },
      { kind: 'PHYSICAL_INDEX', id: 'group', label: 'Leaked duplicate' }
    ] }), undefined);
    assert.equal(parseSearchTargetListResponse({ targets: [
      { kind: 'UNKNOWN', id: 'idx-secret', label: 'Secret' }
    ] }), undefined);
  });

  it('posts one federated request and parses numeric weighted scores', async () => {
    const calls: unknown[] = [];
    const service = new BackendApiService({
      post: (url: string, body: unknown) => {
        calls.push({ url, body });
        return of(new HttpResponse({ status: 200, body: {
          requestId: 'r', correlationId: 'c', metaIndexId: 'group', label: 'Group',
          offset: 0, limit: 10, returnedCount: 1, totalCountDisclosure: 'NOT_DISCLOSED',
          paginationMode: 'CACHED', pageToken: 'opaque', postcommitAuditWarning: false,
          hits: [{ rank: 1, score: 3.5, fallbackText: 'Result 1',
            displayMetadata: { state: 'NOT_RETURNED' } }]
        } }));
      }
    } as never);
    const result = await firstValueFrom(service.searchMetaIndex({
      metaIndexId: 'group', query: 'alpha', offset: 0, limit: 10
    }));
    assert.deepEqual(calls, [{ url: '/v1/search',
      body: { metaIndexId: 'group', query: 'alpha', offset: 0, limit: 10 } }]);
    assert.equal(result.ok, true);
    if (result.ok) {
      assert.equal(result.body.hits[0].score, 3.5);
      assert.equal(result.body.pageToken, 'opaque');
      assert.equal(result.body.totalCount, undefined);
    }
    assert.equal(parseMetaIndexSearchResponse({
      requestId: 'r', correlationId: 'c', metaIndexId: 'group', offset: 0, limit: 10,
      returnedCount: 0, totalCountDisclosure: 'NOT_DISCLOSED',
      paginationMode: 'CACHED', postcommitAuditWarning: false, hits: []
    }), undefined);
    assert.equal(parseMetaIndexSearchResponse({
      requestId: 'r', correlationId: 'c', metaIndexId: 'group', offset: 0, limit: 1,
      returnedCount: 1, totalCountDisclosure: 'NOT_DISCLOSED', paginationMode: 'INDEPENDENT',
      postcommitAuditWarning: false, physicalIndexId: 'idx-secret',
      hits: [{ rank: 1, score: 1, fallbackText: 'Result 1', displayMetadata: { state: 'NOT_RETURNED' } }]
    }), undefined);
    assert.equal(parseMetaIndexSearchResponse({
      requestId: 'r', correlationId: 'c', metaIndexId: 'group', offset: 0, limit: 1,
      returnedCount: 1, totalCountDisclosure: 'NOT_DISCLOSED', paginationMode: 'INDEPENDENT',
      postcommitAuditWarning: false,
      hits: [{ rank: 2, score: 1, fallbackText: 'Result 2', displayMetadata: { state: 'NOT_RETURNED' } }]
    }), undefined);
  });
});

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
import { Subject, of } from 'rxjs';

import { errorResult, successResult } from '../errors/redacted-error';
import { SearchService } from './search.service';
import { FrontendSearchState } from './search-state';

describe('SearchService', () => {
  it('metaindex submits one authorized target', () => {
    const metaRequests: unknown[] = [];
    const directRequests: unknown[] = [];
    const service = new SearchService({
      searchMetaIndex: (request: unknown) => {
        metaRequests.push(request);
        return of(successResult(200, { ...emptyResponse(), indexId: 'group', paginationMode: 'INDEPENDENT' }));
      },
      search: (...args: unknown[]) => {
        directRequests.push(args);
        return of(successResult(200, emptyResponse()));
      }
    } as never);
    service.search({
      selectedIndex: { kind: 'META_INDEX', id: 'group', label: 'Group', state: 'AVAILABLE', maySearch: true },
      query: ' alpha ', offset: 0, limit: 10
    });
    assert.deepEqual(metaRequests, [{ metaIndexId: 'group', query: 'alpha', offset: 0, limit: 10 }]);
    assert.deepEqual(directRequests, []);
  });

  it('rotates and clears the cached metaindex token', () => {
    const calls: Array<Record<string, unknown>> = [];
    const service = new SearchService({
      searchMetaIndex: (request: Record<string, unknown>) => {
        calls.push(request);
        const offset = Number(request['offset']);
        return of(successResult(200, {
          ...responseWithHits(offset), indexId: 'group',
          paginationMode: 'CACHED' as const,
          pageToken: offset === 0 ? 'token-one' : 'token-two'
        }));
      }
    } as never);
    const target = { kind: 'META_INDEX' as const, id: 'group', label: 'Group',
      state: 'AVAILABLE', maySearch: true };
    service.search({ selectedIndex: target, query: 'alpha' });
    service.next();
    service.previous();
    assert.deepEqual(calls, [
      { metaIndexId: 'group', query: 'alpha', offset: 0, limit: 10 },
      { metaIndexId: 'group', query: 'alpha', offset: 10, limit: 10, pageToken: 'token-one' },
      { metaIndexId: 'group', query: 'alpha', offset: 0, limit: 10, pageToken: 'token-two' }
    ]);
    service.clear();
    assert.equal((service as unknown as { pageToken?: string }).pageToken, undefined);
  });

  it('invalid input cancels a previous metaindex request and its token', () => {
    const pending = new Subject<never>();
    const service = new SearchService({ searchMetaIndex: () => pending } as never);
    service.search({ selectedIndex: { kind: 'META_INDEX', id: 'group', label: 'Group',
      state: 'AVAILABLE', maySearch: true }, query: 'alpha' });
    service.search({ query: 'alpha' });
    pending.next({ ok: true, statusCode: 200, body: responseWithHits(0) } as never);
    let last: FrontendSearchState | undefined;
    service.state$.subscribe((state) => { last = state; }).unsubscribe();
    assert.equal(last?.kind, 'validationError');
    assert.equal((service as unknown as { pageToken?: string }).pageToken, undefined);
  });

  it('offers an explicit first-page restart after a stale cache token', () => {
    const calls: Array<Record<string, unknown>> = [];
    const service = new SearchService({
      searchMetaIndex: (request: Record<string, unknown>) => {
        calls.push(request);
        if (calls.length === 2) {
          return of(errorResult(409, { title: 'Request failed', message: 'Search window is unavailable',
            errorCode: 'STALE_SEARCH_WINDOW' }));
        }
        return of(successResult(200, { ...responseWithHits(Number(request['offset'])),
          indexId: 'group', paginationMode: 'CACHED' as const, pageToken: 'token-one' }));
      }
    } as never);
    service.search({ selectedIndex: { kind: 'META_INDEX', id: 'group', label: 'Group',
      state: 'AVAILABLE', maySearch: true }, query: 'alpha' });
    service.next();
    let last: FrontendSearchState | undefined;
    service.state$.subscribe((state) => { last = state; }).unsubscribe();
    assert.equal(last?.kind, 'staleWindow');
    assert.equal(calls.length, 2);
    service.restartFromFirstPage();
    assert.equal(calls.length, 3);
    assert.deepEqual(calls[2], { metaIndexId: 'group', query: 'alpha', offset: 0, limit: 10 });
  });
  it('does not call the backend for blank queries or unavailable indexes', () => {
    const calls: unknown[] = [];
    const service = new SearchService({
      search: (...args: unknown[]) => {
        calls.push(args);
        return of(successResult(200, emptyResponse()));
      }
    } as never);

    service.search({
      selectedIndex: {
        id: 'public',
        label: 'public',
        state: 'OPEN',
        maySearch: true
      },
      query: ' '
    });
    service.search({
      selectedIndex: {
        id: 'closed',
        label: 'closed',
        state: 'CLOSED',
        maySearch: false
      },
      query: 'alpha'
    });
    service.search({
      query: 'alpha'
    });

    assert.equal(calls.length, 0);
  });

  it('sends query offset and limit without maxHits', () => {
    const calls: Array<{ readonly indexId: string; readonly body: Record<string, unknown> }> = [];
    const service = new SearchService({
      search: (indexId: string, body: Record<string, unknown>) => {
        calls.push({
          indexId,
          body
        });
        return of(successResult(200, emptyResponse()));
      }
    } as never);

    service.search({
      selectedIndex: {
        id: 'public',
        label: 'public',
        state: 'OPEN',
        maySearch: true
      },
      query: 'alpha',
      offset: 10,
      limit: 10
    });

    assert.deepEqual(calls, [
      {
        indexId: 'public',
        body: {
          query: 'alpha',
          offset: 10,
          limit: 10
        }
      }
    ]);
    assert.equal('maxHits' in calls[0].body, false);
  });

  it('navigates result windows using offset and limit', () => {
    const calls: Array<{ readonly indexId: string; readonly body: Record<string, unknown> }> = [];
    const states: FrontendSearchState[] = [];
    const service = new SearchService({
      search: (indexId: string, body: Record<string, unknown>) => {
        calls.push({
          indexId,
          body
        });
        return of(successResult(200, responseWithHits(Number(body['offset']))));
      }
    } as never);
    service.state$.subscribe((state) => states.push(state));

    service.search({
      selectedIndex: {
        id: 'public',
        label: 'public',
        state: 'OPEN',
        maySearch: true
      },
      query: 'alpha'
    });
    service.next();
    service.previous();

    assert.deepEqual(calls.map((call) => call.body), [
      {
        query: 'alpha',
        offset: 0,
        limit: 10
      },
      {
        query: 'alpha',
        offset: 10,
        limit: 10
      },
      {
        query: 'alpha',
        offset: 0,
        limit: 10
      }
    ]);
    assert.equal(states.at(-1)?.kind, 'success');
  });

  it('clears prior search state after authentication context changes', () => {
    const states: FrontendSearchState[] = [];
    const service = new SearchService({
      search: () => of(successResult(200, responseWithHits(0)))
    } as never);
    service.state$.subscribe((state) => states.push(state));

    service.search({
      selectedIndex: {
        id: 'public',
        label: 'public',
        state: 'OPEN',
        maySearch: true
      },
      query: 'alpha'
    });
    service.clear();

    assert.equal(states.at(-1)?.kind, 'idle');
  });
});

function emptyResponse() {
  return {
    requestId: 'req-1',
    correlationId: 'corr-1',
    indexId: 'public',
    offset: 0,
    limit: 10,
    returnedCount: 0,
    resultWindowLimit: 5000,
    totalCountDisclosure: 'NOT_DISCLOSED' as const,
    hits: []
  };
}

function responseWithHits(offset: number) {
  return {
    requestId: 'req-1',
    correlationId: 'corr-1',
    indexId: 'public',
    offset,
    limit: 10,
    returnedCount: 10,
    resultWindowLimit: 5000,
    totalCountDisclosure: 'NOT_DISCLOSED' as const,
    hits: Array.from({ length: 10 }, (_value, index) => ({
      rank: offset + index + 1,
      fallbackText: `Result ${offset + index + 1}`,
      displayMetadata: {
        state: 'NOT_RETURNED' as const
      }
    }))
  };
}

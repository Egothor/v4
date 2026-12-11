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
import test from 'node:test';
import '@angular/compiler';
import { HttpClient, HttpResponse } from '@angular/common/http';
import { firstValueFrom, of } from 'rxjs';

import { AdminBackendApiService } from './admin-backend-api.service';

const group = {
  id: 'meta-a', incarnationId: 'inc-a', name: 'Group', description: '',
  revision: 1, prefetchPages: 2, members: []
};

test('admin backend metaindex methods use exact routes and revision bodies', async () => {
  const calls: Array<{ method: string; path: string; body: unknown }> = [];
  const response = (body: unknown, status = 200) => of(new HttpResponse({ body, status }));
  const client = {
    get: (path: string) => {
      calls.push({ method: 'GET', path, body: undefined });
      if (path.endsWith('/eligible-indexes')) {
        return response({ indexes: [{ indexId: 'idx-a', displayName: 'Index A' }] });
      }
      if (path.endsWith('/metaindexes')) {
        return response({ metaIndexes: [group] });
      }
      return response(group);
    },
    post: (path: string, body: unknown) => {
      calls.push({ method: 'POST', path, body });
      return response(group, 201);
    },
    request: (method: string, path: string, options: { body: unknown }) => {
      calls.push({ method, path, body: options.body });
      if (method === 'DELETE' && path.endsWith('/meta-a')) {
        return response(null, 204);
      }
      return response(group);
    }
  };
  const api = new AdminBackendApiService(client as unknown as HttpClient);
  assert.equal((await firstValueFrom(api.listMetaIndexes())).ok, true);
  assert.equal((await firstValueFrom(api.getMetaIndex('meta-a'))).ok, true);
  assert.equal((await firstValueFrom(api.metaIndexCandidates())).ok, true);
  assert.equal((await firstValueFrom(api.createMetaIndex({
    id: 'meta-a', name: 'Group', description: '', prefetchPages: 2
  }))).ok, true);
  const revision = { revision: 1, incarnationId: 'inc-a' };
  assert.equal((await firstValueFrom(api.updateMetaIndex('meta-a', {
    ...revision, name: 'Changed', description: '', prefetchPages: 2
  }))).ok, true);
  assert.equal((await firstValueFrom(api.addMetaIndexMember('meta-a', {
    ...revision, physicalIndexId: 'idx-a', weight: '1'
  }))).ok, true);
  assert.equal((await firstValueFrom(api.updateMetaIndexWeight('meta-a', {
    ...revision, physicalIndexId: 'idx-a', weight: '2'
  }))).ok, true);
  assert.equal((await firstValueFrom(api.removeMetaIndexMember('meta-a', {
    ...revision, physicalIndexId: 'idx-a'
  }))).ok, true);
  assert.equal((await firstValueFrom(api.deleteMetaIndex('meta-a', {
    ...revision, confirmDefinitionOnly: true
  }))).ok, true);
  assert.deepEqual(calls.map((call) => [call.method, call.path.split('/v1/')[1]]), [
    ['GET', 'admin/metaindexes'], ['GET', 'admin/metaindexes/meta-a'],
    ['GET', 'admin/metaindexes/eligible-indexes'], ['POST', 'admin/metaindexes'],
    ['PUT', 'admin/metaindexes/meta-a'], ['POST', 'admin/metaindexes/meta-a/members'],
    ['PUT', 'admin/metaindexes/meta-a/members'], ['DELETE', 'admin/metaindexes/meta-a/members'],
    ['DELETE', 'admin/metaindexes/meta-a']
  ]);
  assert.deepEqual(calls[7]?.body, { ...revision, physicalIndexId: 'idx-a' });
  assert.deepEqual(calls[8]?.body, { ...revision, confirmDefinitionOnly: true });
});

test('admin backend rejects malformed metaindex response', async () => {
  const client = { get: () => of(new HttpResponse({ body: { metaIndexes: [null] }, status: 200 })) };
  const api = new AdminBackendApiService(client as unknown as HttpClient);
  assert.equal((await firstValueFrom(api.listMetaIndexes())).ok, false);
});

test('pipeline template inventory accepts an empty description and rejects unsafe descriptions', async () => {
  const template = {
    templateId: 'draft-text',
    displayName: 'Draft text',
    description: '',
    version: 1,
    state: 'DRAFT',
    descriptorFingerprint: 'sha256:' + '1'.repeat(64),
    analyzerId: 'sha256:' + '2'.repeat(64),
    componentIds: ['plain-text'],
    usableForNewBinding: false
  };
  let description = '';
  const client = {
    get: () => of(new HttpResponse({
      body: { status: 'SUCCESS', templates: [{ ...template, description }] },
      status: 200
    }))
  };
  const api = new AdminBackendApiService(client as unknown as HttpClient);

  const valid = await firstValueFrom(api.listPipelineTemplates());
  assert.equal(valid.ok, true);
  if (valid.ok) {
    assert.equal(valid.body.templates[0]?.description, '');
  }

  description = 'Bearer unsafe-token';
  assert.equal((await firstValueFrom(api.listPipelineTemplates())).ok, false);
});

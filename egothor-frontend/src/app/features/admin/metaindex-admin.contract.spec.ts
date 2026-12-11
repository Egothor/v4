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

import {
  parseMetaIndexAdminList,
  parseMetaIndexAdminView,
  parseMetaIndexCandidateList,
  validMetaIndexWeight
} from './metaindex-admin.contract';

const group = {
  id: 'meta-a', incarnationId: 'inc-a', name: 'Group', description: '',
  revision: 0, prefetchPages: 1,
  members: [{ physicalIndexId: 'idx-a', displayName: 'Index A', weight: '1' }]
};

test('metaindex admin contract validates bounded group and candidate views', () => {
  assert.equal(parseMetaIndexAdminView(group)?.members[0]?.physicalIndexId, 'idx-a');
  assert.equal(parseMetaIndexAdminView({ ...group, members: [] })?.members.length, 0);
  assert.equal(parseMetaIndexAdminView({ ...group, revision: -1 }), undefined);
  assert.equal(parseMetaIndexAdminView({ ...group, members: [{ ...group.members[0], weight: '0' }] }), undefined);
  assert.deepEqual(parseMetaIndexAdminList({ metaIndexes: [] }), { metaIndexes: [] });
  assert.equal(parseMetaIndexAdminList({ metaIndexes: [group] })?.metaIndexes.length, 1);
  assert.equal(parseMetaIndexAdminList({ metaIndexes: [group, null] }), undefined);
  assert.deepEqual(parseMetaIndexCandidateList({ indexes: [] }), { indexes: [] });
  assert.deepEqual(parseMetaIndexCandidateList({ indexes: [{ indexId: 'idx-a', displayName: 'Index A' }] }), {
    indexes: [{ indexId: 'idx-a', displayName: 'Index A' }]
  });
  assert.equal(parseMetaIndexCandidateList({ indexes: [{ indexId: 7, displayName: 'Bad' }] }), undefined);
  assert.equal(validMetaIndexWeight('0.000001'), true);
  assert.equal(validMetaIndexWeight('1000000'), true);
  assert.equal(validMetaIndexWeight('0'), false);
  assert.equal(validMetaIndexWeight('1.0000001'), false);
  assert.equal(validMetaIndexWeight('1000000.000001'), false);
});

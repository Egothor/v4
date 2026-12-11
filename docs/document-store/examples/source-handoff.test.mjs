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

// Integration rehearsal against an isolated, source-enabled Compose deployment.
import assert from 'node:assert/strict';

const backend = 'http://127.0.0.1:18443';
const documents = 'http://127.0.0.1:18081';
const rootBearer = process.env.EGOTHOR_ROOT_API_KEY;
assert(process.env.EGOTHOR_HANDOFF_FIXTURE === 'disposable' && rootBearer,
  'Use a fresh disposable loopback deployment and provide its backend root credential.');

const index = 'idx-source-handoff-check';
const sourceKey = 'synthetic/source-handoff-check';
const fileEntryId = 'fle-handoff-main';
const content = 'handoffsample';
const members = [
  { label: 'writer', id: 'sub-52000000-0000-4000-8000-000000000001', clearance: 'TOP_SECRET', rank: 4, canWrite: true },
  { label: 'source-reader', id: 'sub-52000000-0000-4000-8000-000000000002', clearance: 'TOP_SECRET', rank: 4, canWrite: false },
  { label: 'lower-clearance', id: 'sub-52000000-0000-4000-8000-000000000003', clearance: 'SECRET', rank: 3, canWrite: true },
];
const route = '/v1/document-server/domains/default/permission-policy';
const memberScopes = ['DOCUMENT_READ_CURRENT', 'DOCUMENT_INDEX_FROM_SOURCE'];

async function call(base, path, method, bearer, body, correlation) {
  const headers = { Authorization: 'Bearer ' + bearer, 'Content-Type': 'application/json' };
  if (correlation) headers['X-Correlation-Id'] = correlation;
  const response = await fetch(base + path, { method, headers, redirect: 'error',
    body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(10_000) });
  return { status: response.status, body: await response.json() };
}

function checked({ status, body }, expected, label) {
  assert.equal(status, expected, label + ': ' + (body.error?.code ?? body.reason ?? body.status ?? 'unexpected response'));
  return body;
}

async function admin(path, body, expected) {
  return checked(await call(backend, path, 'POST', rootBearer, body), expected, path);
}

async function token(member, permissions) {
  const result = checked(await call(backend, '/v1/document-server/tokens', 'POST', member.bearer, {
    domainIds: ['default'], permissions, ttlSeconds: 300, audience: 'egothor-document-server',
    reason: 'isolated synthetic source handoff check',
  }), 201, member.label + ' source token');
  assert.equal(typeof result.accessToken, 'string');
  return result.accessToken;
}

async function count(member, expected) {
  const result = await call(backend, '/v1/indexes/' + index + '/search', 'POST', member.bearer, {
    query: content, defaultField: 'body', offset: 0, limit: 10,
  });
  const reply = checked(result, 200, member.label + ' query readback');
  assert.equal(reply.returnedCount, expected);
}

const root = checked(await call(backend, '/v1/session/current', 'GET', rootBearer), 200, 'root session');
await admin('/v1/indexes', {
  indexId: index, displayName: 'Synthetic source handoff', ownerSubjectId: root.subject.subjectId,
  preset: 'STANDARD_PLAIN_TEXT_V1',
}, 201);
await admin('/v1/indexes/' + index + ':open', undefined, 200);
await admin('/v1/security/roles', { roleId: 'handoff-source-reader',
  permissions: ['DOCUMENT_TOKEN_ISSUE', 'INDEX_SEARCH_DIRECT', ...memberScopes] }, 201);
await admin('/v1/security/roles', { roleId: 'handoff-source-store', permissions: ['DOCUMENT_STORE'] }, 201);
for (const member of members) {
  await admin('/v1/security/subjects', {
    subjectId: member.id, displayName: member.label, maxClearanceLabel: member.clearance,
    maxClearanceRank: member.rank, compartments: ['finance'], integrityLabel: 'HIGH', integrityRank: 3,
  }, 201);
  await admin('/v1/security/roles:assign', { subjectId: member.id, roleId: 'handoff-source-reader' }, 200);
  const credentials = await admin('/v1/security/api-keys:issue', {
    subjectId: member.id, verificationSecretRef: 'api-key-bootstrap-verifier',
  }, 201);
  member.bearer = credentials.oneTimeSecret;
  assert.equal(typeof member.bearer, 'string');
  const current = checked(await call(backend, '/v1/session/current', 'GET', member.bearer),
    200, member.label + ' session');
  assert.equal(current.subject.subjectId, member.id);
  const permissions = ['INDEX_SEARCH', 'INDEX_READ_METADATA'];
  if (member.canWrite) permissions.push('INDEX_ADD_DOCUMENT', 'INDEX_UPDATE_DOCUMENT');
  for (const permission of permissions) {
    await admin('/v1/security/indexes:grant-acl', {
      indexId: index, principalKind: 'SUBJECT', principalId: member.id, permission,
    }, 200);
  }
}

const [writer, reader, lower] = members;
await admin('/v1/security/roles:assign', { subjectId: writer.id, roleId: 'handoff-source-store' }, 200);
const existing = checked(await call(backend, route, 'GET', rootBearer), 200, 'read domain grants');
const grants = existing.grants.map(({ principalType, principalId, enabled, permissions }) =>
  ({ principalType, principalId, enabled, permissions }));
for (const member of members) {
  grants.push({ principalType: 'SUBJECT', principalId: member.id, enabled: true,
    permissions: member === writer ? [...memberScopes, 'DOCUMENT_STORE'] : memberScopes });
}
await admin(route, { domainId: 'default', enabled: true, grants }, 200);

const storeToken = await token(writer, ['DOCUMENT_STORE']);
checked(await call(documents, '/v1/documents/source-key', 'PUT', storeToken, {
  sourceKey, fileEntryId, itemVersionId: 'ivn-handoff-v1', fileVersionId: 'fvn-handoff-v1',
  payloadBase64: Buffer.from(content).toString('base64'),
}, 'handoff-store'), 201, 'store classified source');
const read = checked(await call(documents, '/v1/documents/source-key/current', 'POST',
  await token(reader, ['DOCUMENT_READ_CURRENT']), { sourceKey, fileEntryId }, 'handoff-direct-read'),
200, 'reader source access');
assert.equal(Buffer.from(read.payloadBase64, 'base64').toString('utf8'), content);
console.log('direct-source-read HTTP=200 bytesMatch=true');
await count(writer, 0);

async function handoff(member, options = {}) {
  const { field = 'body', label = member.label } = options;
  return call(backend, '/v1/indexes/' + index + '/documents:index-from-source', 'POST', member.bearer, {
    documentServerToken: await token(member, ['DOCUMENT_INDEX_FROM_SOURCE']),
    indexFieldName: field, sources: [{ sourceKey, fileEntryId }],
  }, 'handoff-' + label);
}
function report(label, result) {
  const { body, status } = result;
  const item = body.results?.[0];
  const output = { label, status, code: body.error?.code, indexed: item?.indexed,
    reason: item?.reason, targetIndexReason: item?.targetIndexReason,
    requestId: body.requestId ?? body.error?.requestId };
  assert(output.requestId);
  for (const field of ['payloadBase64', 'materializationToken', 'documentServerToken']) {
    assert(!JSON.stringify(body).includes(field), 'Unexpected disclosure field.');
  }
  assert(!JSON.stringify(body).includes(sourceKey), 'Unexpected source-key disclosure.');
  console.log(JSON.stringify(output));
}

const noTarget = await handoff(reader);
assert.equal(checked(noTarget, 404, 'target preflight').error.code, 'INDEX_UNAVAILABLE');
report('target-preflight', noTarget);
await count(writer, 0);

const noSource = await handoff(lower);
const sourceDenied = checked(noSource, 207, 'source disclosure');
assert.equal(sourceDenied.indexedSourceCount, 0);
assert.equal(sourceDenied.results[0].reason, 'UNAUTHORIZED');
assert.equal(sourceDenied.results[0].targetIndexReason, 'NOT_ATTEMPTED');
report('source-denied', noSource);
await count(writer, 0);

const invalidField = await handoff(writer, { field: 'unknownfixturefield', label: 'bad-field' });
const rejected = checked(invalidField, 207, 'target field validation');
report('target-validation', invalidField);
assert.equal(rejected.indexedSourceCount, 0);
assert.equal(rejected.results[0].targetIndexReason, 'FIELD_NOT_ALLOWED');
await count(writer, 0);

const success = await handoff(writer);
assert.equal(checked(success, 207, 'authorized handoff').indexedSourceCount, 1);
assert.equal(success.body.results[0].indexed, true);
report('indexed', success);
await count(writer, 1);
const audit = checked(await call(backend, '/v1/security/audit-events?limit=100', 'GET', rootBearer), 200, 'audit verification');
assert(audit.chainValid);
console.log('target-readback rejectedCases=0 authorized=1 backendAudit=VALID');

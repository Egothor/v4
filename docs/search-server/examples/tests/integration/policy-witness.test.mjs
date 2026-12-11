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

// Standalone witness for search policy, key custody and account recovery. Run from the repository root with
// Node.js 22+ after installing the server distribution. It creates a fresh local state root,
// stops its child server after the assertions, and prints only sanitized outcomes.
import { spawn, spawnSync } from 'node:child_process';
import { createHmac, randomBytes } from 'node:crypto';
import { chmodSync, existsSync, mkdtempSync, mkdirSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { once } from 'node:events';
import { createServer } from 'node:net';
import { createInterface } from 'node:readline';
import assert from 'node:assert/strict';
import { setTimeout as delay } from 'node:timers/promises';

const launcher = resolve(process.env.EGOTHOR_WITNESS_LAUNCHER
  ?? 'egothor-server/build/install/egothor-server/bin/egothor-server');
const port = Number(process.env.EGOTHOR_WITNESS_PORT ?? 18848);
assert(Number.isInteger(port) && port > 1024 && port <= 65535);
mkdirSync('build', { recursive: true });
const root = mkdtempSync(resolve('build/policy-witness-'));
const env = { ...process.env, EGOTHOR_ZEROECHO_KEYRING_PASSWORD: randomBytes(32).toString('hex') };
const options = ['--server-root', root, '--runtime-mode', 'PRODUCTION', '--access-mode', 'REQUIRED',
  '--bind-host', '127.0.0.1', '--port', String(port)];
const origin = `http://127.0.0.1:${port}`;
let server;
let smtp;

function cli(args, input) {
  const result = spawnSync(launcher, [...options, ...args], { env, input, encoding: 'utf8' });
  assert.equal(result.status, 0, `Launcher failed for ${args[0]}`);
  return result.stdout;
}

function outputField(output, name) {
  const row = output.split(/\r?\n/).find(line => line.startsWith(name + '='));
  assert(row, `Launcher did not return ${name}`);
  return row.slice(name.length + 1);
}

async function stop() {
  if (server?.exitCode === null && server.signalCode === null) {
    const exited = once(server, 'exit');
    server.kill('SIGTERM');
    await exited;
  }
}

async function start() {
  const check = createServer().listen({ host: '127.0.0.1', port, exclusive: true });
  await once(check, 'listening');
  await new Promise((resolve, reject) => check.close(error => error ? reject(error) : resolve()));
  server = spawn(launcher, [...options, '--daemon'], { env, stdio: 'ignore' });
  let spawnError;
  server.once('error', error => { spawnError = error; });
  for (let attempt = 0; attempt < 120; attempt++) {
    if (spawnError) throw spawnError;
    assert.equal(server.exitCode, null, 'Server exited before readiness');
    try {
      const response = await fetch(origin + '/v1/health/ready', {
        redirect: 'manual', signal: AbortSignal.timeout(1000)
      });
      if (response.status >= 300 && response.status < 400) throw new Error('Unexpected readiness redirect');
      if (response.ok) return;
    } catch (error) {
      if (!(error instanceof TypeError) && error.name !== 'TimeoutError') throw error;
    }
    await delay(250);
  }
  throw new Error('Server did not become ready');
}

async function call(method, path, headers, body) {
  const response = await fetch(origin + path, {
    method,
    redirect: 'error',
    headers: body === undefined ? headers : { ...headers, 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(10000)
  });
  return { status: response.status, json: await response.json(), headers: response.headers };
}

function expect(result, status, label) {
  assert.equal(result.status, status, `${label}: HTTP ${result.status}, ${result.json.error?.code ?? 'no error code'}`);
  return result.json;
}

function totp(encoded) {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  const values = [];
  let buffer = 0;
  let bits = 0;
  for (const character of encoded.toUpperCase().replace(/=+$/, '')) {
    const digit = alphabet.indexOf(character);
    assert(digit >= 0, 'Invalid TOTP provisioning encoding');
    buffer = (buffer << 5) | digit;
    bits += 5;
    if (bits >= 8) {
      bits -= 8;
      values.push((buffer >> bits) & 255);
    }
  }
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30000)));
  const digest = createHmac('sha1', Buffer.from(values)).update(counter).digest();
  return String((digest.readUInt32BE(digest.at(-1) & 15) & 0x7fffffff) % 1000000).padStart(6, '0');
}

// Minimal SMTP sink for the synthetic fixture. It accepts a message into memory and never relays it.
async function startSmtpSink() {
  const submissions = [];
  const sockets = new Set();
  const listener = createServer(socket => {
    sockets.add(socket);
    socket.setTimeout(5000, () => socket.destroy());
    socket.on('close', () => sockets.delete(socket));
    socket.on('error', () => socket.destroy());
    const lines = createInterface({ input: socket, crlfDelay: Infinity });
    let message = null;
    let expectedRecipient = false;
    socket.write('220 witness.example.test SMTP\r\n');
    lines.on('line', line => {
      if (message !== null) {
        if (line === '.') {
          submissions.push(message.join('\n'));
          message = null;
          socket.write('250 Message accepted\r\n');
        } else {
          message.push(line.startsWith('..') ? line.slice(1) : line);
        }
      } else if (/^(EHLO|HELO) /i.test(line) || /^MAIL FROM:/i.test(line)) {
        socket.write('250 OK\r\n');
      } else if (/^RCPT TO:\s*<witness@example\.test>$/i.test(line)) {
        expectedRecipient = true;
        socket.write('250 Recipient accepted\r\n');
      } else if (/^DATA$/i.test(line) && expectedRecipient) {
        message = [];
        socket.write('354 End with a single dot\r\n');
      } else if (/^QUIT$/i.test(line)) {
        socket.end('221 Closing\r\n');
      } else {
        socket.write('550 Outside the test fixture\r\n');
      }
    });
  }).listen(0, '127.0.0.1');
  await once(listener, 'listening');
  return {
    port: listener.address().port,
    submissions,
    async close() {
      for (const socket of sockets) socket.destroy();
      await new Promise(resolve => listener.close(resolve));
    }
  };
}

const actors = [
  { username: 'approved', clearance: ['SECRET', 4], integrity: ['APPROVED', 3] },
  { username: 'under-cleared', clearance: ['PUBLIC', 1], integrity: ['APPROVED', 3] },
  { username: 'higher-integrity', clearance: ['SECRET', 4], integrity: ['HIGH', 100] }
];
const indexes = ['idx-policy-witness', 'idx-conflict-alpha', 'idx-conflict-beta',
  'idx-write-integrity', 'idx-write-confidentiality'];

try {
  const suffix = randomBytes(32).toString('hex');
  const bootstrap = cli(['--init', '--bootstrap-token-stdin'], suffix + '\n');
  const rootId = outputField(bootstrap, 'rootSubjectId');
  const admin = { Authorization: 'Bearer ' + outputField(bootstrap, 'apiKeyCredentialId') + '.' + suffix };
  const change = async (path, body, status = 200) =>
    expect(await call('POST', path, admin, body), status, path);
  await start();
  for (const [position, actor] of actors.entries()) {
    actor.id = `sub-00000000-0000-4000-8000-${String(position + 1).padStart(12, '0')}`;
    await change('/v1/security/subjects', { subjectId: actor.id }, 201);
    await change('/v1/security/subjects:update-security', {
      subjectId: actor.id, maxClearanceLabel: actor.clearance[0], maxClearanceRank: actor.clearance[1],
      compartments: [], integrityLabel: actor.integrity[0], integrityRank: actor.integrity[1]
    });
  }
  await stop();
  for (const actor of actors) {
    actor.password = randomBytes(20).toString('hex');
    const output = cli(['--create-local-user', '--local-user-subject-id', actor.id,
      '--local-user-username', actor.username, '--local-user-password-stdin'], actor.password + '\n');
    actor.seed = outputField(output, 'totpProvisioningSecret');
  }
  await start();
  await change('/v1/security/roles', { roleId: 'witness-reader', permissions: ['INDEX_SEARCH_DIRECT'] }, 201);
  for (const actor of actors) {
    await change('/v1/security/roles:assign', { subjectId: actor.id, roleId: 'witness-reader' });
  }
  const levels = definitions => definitions.map(([levelId, rank]) => ({ levelId, rank, enabled: true }));
  for (const indexId of indexes) {
    await change('/v1/indexes', {
      indexId, displayName: indexId, ownerSubjectId: rootId, preset: 'STANDARD_PLAIN_TEXT_V1'
    }, 201);
    await change(`/v1/indexes/${indexId}:open`);
    await change(`/v1/indexes/${indexId}/documents:put`, {
      externalId: 'witness', documentKey: 'witness',
      fields: [{ name: 'body', type: 'TEXT', value: 'witness' }]
    }, 202);
    for (const actor of actors) {
      const permissions = ['INDEX_SEARCH', 'INDEX_READ_METADATA'];
      if (indexId.startsWith('idx-write-')) {
        permissions.push('INDEX_ADD_DOCUMENT', 'INDEX_UPDATE_DOCUMENT');
      }
      for (const permission of permissions) {
        await change('/v1/security/indexes:grant-acl', {
          indexId, principalKind: 'SUBJECT', principalId: actor.id, permission
        });
      }
    }
  }
  const indexId = indexes[0];
  await change('/v1/security/indexes:update-level-registries', {
    indexId,
    confidentialityLevels: levels([['ANONYMOUS', 0], ['PUBLIC', 1], ['SECRET', 4], ['TOP_SECRET', 100]]),
    integrityLevels: levels([['ANONYMOUS', 0], ['REVIEWED', 1], ['APPROVED', 3], ['HIGH', 100]])
  });
  await change('/v1/security/indexes:update-confidentiality', {
    indexId, classificationLevel: 'SECRET', classificationRank: 4, compartments: [],
    policy: { enabled: true, readRule: 'NO_READ_UP', writeRule: 'WRITE_DISABLED',
      compartmentRule: 'IGNORE', compartments: [] }
  });
  await change('/v1/security/indexes:update-integrity', {
    indexId, integrityLevel: 'APPROVED', integrityRank: 3,
    policy: { enabled: true, readRule: 'NO_READ_DOWN', writeRule: 'WRITE_DISABLED' }
  });
  for (const [protectedIndex, group] of [[indexes[1], 'alpha'], [indexes[2], 'beta']]) {
    await change('/v1/security/indexes:update-conflict', {
      indexId: protectedIndex, conflictClass: 'clients', conflictGroup: group,
      policy: { enabled: true, conflictClass: 'clients', conflictGroup: group }
    });
  }

  for (const actor of actors) {
    const login = await call('POST', '/v1/auth/local:login', {}, {
      username: actor.username, password: actor.password, totpCode: totp(actor.seed)
    });
    const session = expect(login, 200, `Login for ${actor.username}`);
    assert.equal(session.state, 'AUTHENTICATED');
    assert.equal(session.subject?.subjectId, actor.id);
    assert.equal(session.mfaSatisfied, true);
    const cookie = login.headers.get('set-cookie')?.split(';', 1)[0];
    assert(cookie, 'Login did not return a session cookie');
    actor.headers = { Cookie: cookie, Origin: origin };
  }

  async function search(actor, target, status, label) {
    const result = await call('POST', `/v1/indexes/${target}/search`, actor.headers, {
      query: 'witness', defaultField: 'body', offset: 0, limit: 1
    });
    const body = expect(result, status, label);
    if (status === 200) {
      assert.equal(body.hits.length, 1, label);
      console.log(`${label} HTTP=200 hits=1`);
    } else {
      assert.equal(body.error?.code, 'UNAUTHORIZED', label);
      console.log(`${label} HTTP=${status} code=${body.error.code}`);
    }
    return body;
  }
  await search(actors[0], indexId, 200, 'approved');
  const blp = await search(actors[1], indexId, 404, 'confidentiality');
  const biba = await search(actors[2], indexId, 404, 'integrity');
  const absent = await search(actors[1], 'idx-policy-absent', 404, 'absent');
  const stableDenial = ({ error: { code, message, retryable, details } }) =>
    ({ code, message, retryable, details });
  assert.deepEqual(stableDenial(blp), stableDenial(absent));
  assert.deepEqual(stableDenial(biba), stableDenial(absent));
  await search(actors[0], indexes[1], 200, 'first-alpha');
  await search(actors[0], indexes[2], 404, 'same-session-beta');
  await search(actors[1], indexes[2], 200, 'independent-beta');
  await search(actors[1], indexes[1], 404, 'independent-session-alpha');

  const [integrityTarget, confidentialityTarget] = indexes.slice(3);
  const writerAtHigh = actors[2];
  const writerAtApproved = actors[0];
  async function put(actor, target, key, status) {
    const body = expect(await call('POST', `/v1/indexes/${target}/documents:put`, actor.headers, {
      externalId: key, documentKey: key, fields: [{ name: 'body', type: 'TEXT', value: key }]
    }), status, key);
    if (status === 202) {
      assert.equal(body.acceptedCount, 1, key);
      assert.equal(body.failedCount, 0, key);
      console.log(`${key} HTTP=202 accepted=1 failed=0`);
    } else {
      assert.equal(body.error?.code, 'INDEX_UNAVAILABLE', key);
      console.log(`${key} HTTP=404 code=${body.error.code}`);
    }
  }
  await put(writerAtApproved, integrityTarget, 'beforeintegrity', 202);
  await put(writerAtHigh, confidentialityTarget, 'beforeconfidentiality', 202);
  await change('/v1/security/indexes:update-level-registries', {
    indexId: integrityTarget,
    confidentialityLevels: levels([['ANONYMOUS', 0], ['PUBLIC', 1], ['SECRET', 4], ['TOP_SECRET', 100]]),
    integrityLevels: levels([['ANONYMOUS', 0], ['REVIEWED', 1], ['APPROVED', 3], ['HIGH', 100]])
  });
  await change('/v1/security/indexes:update-integrity', {
    indexId: integrityTarget, integrityLevel: 'HIGH', integrityRank: 100,
    policy: { enabled: true, readRule: 'READ_UNRESTRICTED', writeRule: 'NO_WRITE_UP' }
  });
  await change('/v1/security/indexes:update-confidentiality', {
    indexId: confidentialityTarget, classificationLevel: 'PUBLIC', classificationRank: 1, compartments: [],
    policy: { enabled: true, readRule: 'NO_READ_UP', writeRule: 'NO_WRITE_DOWN',
      compartmentRule: 'IGNORE', compartments: [] }
  });
  await put(writerAtApproved, integrityTarget, 'rejectedbiba', 404);
  await put(writerAtHigh, integrityTarget, 'acceptedbiba', 202);
  await put(writerAtHigh, confidentialityTarget, 'rejectedmissinglabel', 404);

  for (const [target, query, hits] of [
    [integrityTarget, 'beforeintegrity', 1],
    [integrityTarget, 'acceptedbiba', 1],
    [integrityTarget, 'rejectedbiba', 0],
    [confidentialityTarget, 'beforeconfidentiality', 1],
    [confidentialityTarget, 'rejectedmissinglabel', 0]
  ]) {
    const body = expect(await call('POST', `/v1/indexes/${target}/search`, writerAtHigh.headers, {
      query, defaultField: 'body', offset: 0, limit: 1
    }), 200, query);
    assert.equal(body.hits.length, hits, query);
    console.log(`readback ${query} HTTP=200 hits=${hits}`);
  }

  const audit = expect(await call('GET', '/v1/security/audit-events?limit=100', admin), 200, 'audit');
  assert.equal(audit.chainValid, true);
  assert(audit.totalEventCount > 0);
  for (const actor of actors) {
    assert(audit.events.some(event =>
      event.actor === actor.id && event.reasonCode === 'LOCAL_SESSION_CREATED'), 'Missing login audit summary');
  }
  console.log(`audit HTTP=200 diagnostic=${audit.chainDiagnostic} verified=${audit.totalEventCount}`);

  // Use the real runtime provider and authenticate against the same server that issues the key.
  const providerInventory = expect(await call('GET', '/v1/security/key-providers', admin), 200, 'providers');
  const zeroecho = providerInventory.providers.find(provider => provider.providerKind === 'ZEROECHO');
  assert(zeroecho?.configured && zeroecho.generateSupported && zeroecho.deleteSupported);
  assert.equal(zeroecho.disableSupported, false);
  console.log('provider ZEROECHO configured=true generate=true delete=true disable=false');

  const owner = actors[0];
  const verifier = 'api-key-witness-verifier';
  const ordinaryKey = 'witness-provider-key';
  for (const keyReferenceId of [verifier, ordinaryKey]) {
    await change('/v1/security/keys:generate', {
      ownerSubjectId: owner.id, keyReferenceId, providerKind: 'ZEROECHO', algorithmId: 'AES-256'
    }, 201);
  }
  const issued = await change('/v1/security/api-keys:issue', {
    subjectId: owner.id, verificationSecretRef: verifier
  }, 201);
  assert(issued.custody === 'DISPLAY_ONCE' && typeof issued.oneTimeSecret === 'string');
  const credentialId = issued.apiKey.credentialId;
  assert(issued.oneTimeSecret.startsWith(credentialId + '.'));
  const witnessBearer = { Authorization: 'Bearer ' + issued.oneTimeSecret };
  console.log('credential issue HTTP=201 custody=DISPLAY_ONCE');

  async function checkCredential(expectedStatus) {
    const inventory = expect(await call('GET', '/v1/security/api-keys', admin), 200, 'credential inventory');
    const summary = inventory.apiKeys.find(entry => entry.credentialId === credentialId);
    assert(summary?.subjectId === owner.id && summary.status === expectedStatus);
    assert(Object.keys(summary).sort().join(',') === 'credentialId,notAfter,notBefore,status,subjectId');
    assert(!JSON.stringify(inventory).includes(issued.oneTimeSecret));
    console.log(`credential inventory HTTP=200 status=${expectedStatus} bearerReturned=false`);
  }
  async function checkBearer(expectedStatus) {
    const result = expect(await call('GET', '/v1/session/current', witnessBearer), expectedStatus, 'issued bearer');
    if (expectedStatus === 200) {
      assert.equal(result.subject?.subjectId, owner.id);
      console.log('issued bearer HTTP=200 subjectMatches=true');
    } else {
      assert.equal(result.error?.code, 'UNAUTHENTICATED');
      console.log('issued bearer HTTP=401 code=UNAUTHENTICATED');
    }
  }

  await checkCredential('ACTIVE');
  await checkBearer(200);
  const retirement = expect(await call('POST', '/v1/security/keys:delete-own', witnessBearer, {
    keyReferenceId: verifier
  }), 422, 'verifier retirement');
  assert.equal(retirement.error?.code, 'KEY_IN_USE');
  console.log('verifier retirement HTTP=422 code=KEY_IN_USE');
  await checkBearer(200);

  const deleted = expect(await call('POST', '/v1/security/keys:delete-own', witnessBearer, {
    keyReferenceId: ordinaryKey
  }), 200, 'ordinary key retirement');
  assert.equal(deleted.affectedCount, 1);
  const keys = expect(await call('GET', '/v1/security/keys/own', witnessBearer), 200, 'own keys');
  assert(keys.keys.some(key => key.keyReferenceId === verifier && key.state === 'ACTIVE'));
  assert(!keys.keys.some(key => key.keyReferenceId === ordinaryKey));
  console.log('ordinary key retirement HTTP=200 inventoryEntryRemoved=true');

  await change('/v1/security/api-keys:disable', { credentialId });
  console.log('credential disable HTTP=200');
  await checkCredential('DISABLED');
  await checkBearer(401);
  await stop();
  await start();
  console.log('server restarted after credential disable');
  await checkCredential('DISABLED');
  await checkBearer(401);

  // The import fixture uses synthetic AES material below the private state root.
  assert.equal(zeroecho.importSupported, true);
  const importDirectory = join(root, 'imports');
  mkdirSync(importDirectory, { mode: 0o700 });
  const filename = 'witness-import.bin';
  const importPath = join(importDirectory, filename);
  const importBody = {
    filename, ownerSubjectId: owner.id, keyReferenceId: 'api-key-witness-imported',
    providerKind: 'ZEROECHO', algorithmId: 'AES-128'
  };
  const keyBytes = randomBytes(16);
  try {
    writeFileSync(importPath, keyBytes, { flag: 'wx', mode: 0o600 });
  } finally {
    keyBytes.fill(0);
  }
  chmodSync(importPath, 0o640);
  const refusedImport = expect(await call('POST', '/v1/security/keys:import', admin, importBody),
    422, 'import with group-readable file');
  assert.equal(refusedImport.error?.code, 'IMPORT_FILE_CONTROL_REJECTED');
  assert(existsSync(importPath));
  const beforeImport = expect(await call('GET', '/v1/security/keys', admin), 200, 'keys before import');
  assert(!beforeImport.keys.some(key => key.keyReferenceId === importBody.keyReferenceId));
  console.log('import mode=0640 HTTP=422 code=IMPORT_FILE_CONTROL_REJECTED fileRetained=true');

  chmodSync(importPath, 0o600);
  const imported = await change('/v1/security/keys:import', importBody, 201);
  assert.equal(imported.affectedCount, 1);
  assert(!existsSync(importPath));
  assert.deepEqual(Object.keys(imported).sort(), ['affectedCount', 'status']);
  const afterImport = expect(await call('GET', '/v1/security/keys', admin), 200, 'keys after import');
  const importedKey = afterImport.keys.find(key => key.keyReferenceId === importBody.keyReferenceId);
  assert(importedKey?.ownerSubjectId === owner.id && importedKey.state === 'ACTIVE'
    && importedKey.providerKind === 'ZEROECHO' && importedKey.algorithmId === 'AES-128');
  console.log('import mode=0600 HTTP=201 fileRemoved=true ownerMatches=true state=ACTIVE');

  const importedCredential = await change('/v1/security/api-keys:issue', {
    subjectId: owner.id, verificationSecretRef: importBody.keyReferenceId
  }, 201);
  assert(importedCredential.custody === 'DISPLAY_ONCE' && typeof importedCredential.oneTimeSecret === 'string');
  const importBearer = { Authorization: 'Bearer ' + importedCredential.oneTimeSecret };
  const importedSession = async () => {
    const result = expect(await call('GET', '/v1/session/current', importBearer), 200, 'imported verifier bearer');
    assert.equal(result.subject?.subjectId, owner.id);
    console.log('imported verifier bearer HTTP=200 subjectMatches=true');
  };
  await importedSession();
  await stop();
  await start();
  console.log('server restarted after monitored import');
  await importedSession();
  await change('/v1/security/api-keys:disable', { credentialId: importedCredential.apiKey.credentialId });
  const disabledImport = expect(await call('GET', '/v1/session/current', importBearer), 401, 'disabled import bearer');
  assert.equal(disabledImport.error?.code, 'UNAUTHENTICATED');
  console.log('imported verifier bearer after disable HTTP=401 code=UNAUTHENTICATED');

  const requestRecovery = username => call('POST', '/v1/auth/recovery:request', {}, { username });
  const noRelay = expect(await requestRecovery(owner.username), 503, 'recovery before SMTP configuration');
  assert.equal(noRelay.error?.code, 'RECOVERY_REQUEST_UNAVAILABLE');
  console.log('recovery without relay HTTP=503 code=RECOVERY_REQUEST_UNAVAILABLE');
  await change('/v1/security/subjects:update-contact', {
    subjectId: owner.id, contactValue: 'witness@example.test'
  });
  await stop();
  smtp = await startSmtpSink();
  const configFile = join(root, 'witness-recovery.properties');
  writeFileSync(configFile, [
    'recovery.delivery.provider=SMTP_RELAY',
    'recovery.delivery.smtp.host=127.0.0.1',
    `recovery.delivery.smtp.port=${smtp.port}`,
    'recovery.delivery.smtp.tlsMode=DISABLED',
    'recovery.delivery.smtp.authMode=NONE',
    'recovery.delivery.smtp.fromAddress=recovery@example.test',
    ''
  ].join('\n'), { flag: 'wx', mode: 0o600 });
  options.push('--config', configFile);
  await start();

  const capability = expect(await call('GET', '/v1/auth/capabilities', {}), 200, 'recovery capability');
  assert.equal(capability.recovery?.selfServiceRequest, true);
  console.log('recovery capability HTTP=200 selfServiceRequest=true');
  const unknown = expect(await requestRecovery('unknown-witness'), 202, 'unknown recovery username');
  assert.equal(unknown.status, 'ACCEPTED');
  assert.equal(smtp.submissions.length, 0);
  console.log('unknown recovery username HTTP=202 relaySubmissions=0');
  const requested = expect(await requestRecovery(owner.username), 202, 'eligible recovery username');
  assert.equal(requested.status, 'ACCEPTED');
  assert.deepEqual(Object.keys(requested).sort(), Object.keys(unknown).sort());
  assert.equal(smtp.submissions.length, 1);
  console.log('eligible recovery username HTTP=202 relaySubmissions=1');

  const message = smtp.submissions.pop();
  const recoverySecret = /(?:^|\n)Recovery code:\n([A-Za-z0-9._-]+)(?=\n)/.exec(message)?.[1];
  assert(recoverySecret, 'No recovery code found in synthetic SMTP message');
  assert(!JSON.stringify(requested).includes(recoverySecret));
  const confirmationResult = await call('POST', '/v1/auth/recovery:confirm', {}, {
    username: owner.username, recoverySecret
  });
  const confirmation = expect(confirmationResult, 200, 'recovery confirmation');
  assert(confirmation.passwordRecoveryToken && confirmation.totpRequired === false);
  assert(!confirmationResult.headers.has('set-cookie'));
  console.log('recovery confirmation HTTP=200 totpRequired=false cookieIssued=false');
  const newPassword = randomBytes(20).toString('hex');
  const completed = expect(await call('POST', '/v1/auth/recovery:complete-password', {}, {
    passwordRecoveryToken: confirmation.passwordRecoveryToken, newPassword
  }), 200, 'password reset');
  assert.equal(completed.status, 'PASSWORD_RESET');
  assert.equal(completed.totpPendingRebind, false);
  console.log('password reset HTTP=200 status=PASSWORD_RESET totpPendingRebind=false');
  expect(await call('POST', '/v1/auth/recovery:confirm', {}, {
    username: owner.username, recoverySecret
  }), 422, 'consumed recovery secret');
  console.log('recovery secret replay HTTP=422');
  const loginWithPassword = password => call('POST', '/v1/auth/local:login', {}, {
    username: owner.username, password, totpCode: totp(owner.seed)
  });
  expect(await loginWithPassword(owner.password), 401, 'old recovery password');
  console.log('old password login HTTP=401');
  const recoveredLogin = expect(await loginWithPassword(newPassword), 200, 'new recovery password');
  assert(recoveredLogin.subject?.subjectId === owner.id && recoveredLogin.mfaSatisfied === true);
  console.log('new password and existing TOTP login HTTP=200 subjectMatches=true');
} finally {
  await stop();
  await smtp?.close();
}

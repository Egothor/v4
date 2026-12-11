#!/usr/bin/env node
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

/** Creates the demo identities, physical indexes, policies, and two named metaindexes. */
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { api, compose, demoRoot, loadConfig, rank, rootApiKey, run } from './lib.mjs';

await run(async () => {
  const config = loadConfig();
  const key = rootApiKey(config);
  const session = await api(config, key, 'GET', '/v1/session/current');
  const ownerSubjectId = session?.subject?.subjectId;
  if (!ownerSubjectId) throw new Error('Bootstrap key did not resolve to an authenticated subject.');

  const subjectInventory = await api(config, key, 'GET', '/v1/security/subjects');
  const knownSubjects = new Map((subjectInventory.subjects ?? []).map((item) => [item.subjectId, item]));
  for (const account of [...config.readers, ...config.indexers]) {
    const body = {
      subjectId: account.subjectId,
      displayName: account.displayName,
      description: 'Local security demonstration account',
      securityDomainId: 'default',
      maxClearanceLabel: account.clearance,
      maxClearanceRank: rank('clearance', account.clearance),
      compartments: [],
      integrityLabel: account.integrity ?? 'HIGH',
      integrityRank: rank('integrity', account.integrity ?? 'HIGH')
    };
    const existing = knownSubjects.get(account.subjectId);
    if (existing) {
      if (!existing.enabled || existing.maxClearanceLabel !== body.maxClearanceLabel
          || existing.integrityLabel !== body.integrityLabel) {
        throw new Error(`Existing subject ${account.subjectId} differs from demo policy.`);
      }
    } else {
      await api(config, key, 'POST', '/v1/security/subjects', body);
      console.log(`Created subject ${account.subjectId}.`);
    }
  }

  const keyInventory = await api(config, key, 'GET', '/v1/security/keys');
  const knownKeys = new Set((keyInventory.keys ?? []).map((item) => item.keyReferenceId));
  for (const indexer of config.indexers) {
    if (knownKeys.has(indexer.keyReferenceId)) continue;
    await api(config, key, 'POST', '/v1/security/keys:generate', {
      ownerSubjectId: indexer.subjectId,
      keyReferenceId: indexer.keyReferenceId,
      providerKind: 'ZEROECHO',
      algorithmId: 'AES-256'
    });
  }

  const indexInventory = await api(config, key, 'GET', '/v1/security/indexes');
  const existingIndexes = new Map((indexInventory.indexes ?? []).map((item) => [item.indexId, item]));
  for (const index of config.indexes) {
    if (!existingIndexes.has(index.id)) {
      await api(config, key, 'POST', '/v1/indexes', {
        indexId: index.id, displayName: index.name, ownerSubjectId, preset: 'STANDARD_PLAIN_TEXT_V1'
      });
      console.log(`Created physical index ${index.id}.`);
    }
    await api(config, key, 'POST', '/v1/security/indexes:update-level-registries', {
      indexId: index.id,
      confidentialityLevels: [
        { levelId: 'ANONYMOUS', rank: 0, enabled: true },
        { levelId: 'PUBLIC', rank: 1, enabled: true },
        { levelId: 'INTERNAL', rank: 2, enabled: true },
        { levelId: 'TOP_SECRET', rank: 100, enabled: true }
      ],
      integrityLevels: [
        { levelId: 'ANONYMOUS', rank: 0, enabled: true },
        { levelId: 'LOW', rank: 0, enabled: true },
        { levelId: 'REVIEWED', rank: 1, enabled: true },
        { levelId: 'APPROVED', rank: 3, enabled: true },
        { levelId: 'HIGH', rank: 100, enabled: true }
      ]
    });
    await api(config, key, 'POST', '/v1/security/indexes:update-confidentiality', {
      indexId: index.id,
      classificationLevel: index.clearance,
      classificationRank: rank('clearance', index.clearance),
      compartments: [],
      policy: { enabled: true, readRule: 'NO_READ_UP', writeRule: 'SAME_LEVEL_WRITE',
        compartmentRule: 'REQUIRE_ALL' }
    });
    await api(config, key, 'POST', '/v1/security/indexes:update-integrity', {
      indexId: index.id,
      integrityLevel: index.integrity,
      integrityRank: rank('integrity', index.integrity),
      trustedIngestRequired: false,
      allowedIngestProfiles: [],
      policy: { enabled: true, readRule: 'NO_READ_DOWN', writeRule: 'NO_WRITE_UP',
        trustedIngestRequired: false, allowedIngestProfiles: [] }
    });
    for (const reader of config.readers) {
      await api(config, key, 'POST', '/v1/security/indexes:grant-acl', {
        indexId: index.id, principalKind: 'SUBJECT', principalId: reader.subjectId,
        permission: 'INDEX_SEARCH'
      });
      await api(config, key, 'POST', '/v1/security/indexes:grant-acl', {
        indexId: index.id, principalKind: 'SUBJECT', principalId: reader.subjectId,
        permission: 'INDEX_READ_METADATA'
      });
    }
    await api(config, key, 'POST', '/v1/security/indexes:grant-acl', {
      indexId: index.id, principalKind: 'SUBJECT', principalId: index.indexer,
      permission: 'INDEX_ADD_DOCUMENT'
    });
    await api(config, key, 'POST', '/v1/security/indexes:grant-acl', {
      indexId: index.id, principalKind: 'SUBJECT', principalId: index.indexer,
      permission: 'INDEX_UPDATE_DOCUMENT'
    });
    await api(config, key, 'POST', `/v1/indexes/${encodeURIComponent(index.id)}/auto-start`, { autoStart: true });
    if (existingIndexes.get(index.id)?.state !== 'OPEN') {
      await api(config, key, 'POST', `/v1/indexes/${encodeURIComponent(index.id)}:open`);
    }
    console.log(`Applied BLP/Biba policy and ACLs for ${index.id}.`);
  }

  const metaInventory = await api(config, key, 'GET', '/v1/admin/metaindexes');
  const knownMeta = new Map((metaInventory.metaIndexes ?? []).map((item) => [item.id, item]));
  for (const meta of config.metaIndexes) {
    let view = knownMeta.get(meta.id);
    if (!view) {
      view = await api(config, key, 'POST', '/v1/admin/metaindexes', {
        id: meta.id, name: meta.name, description: meta.description, prefetchPages: 1
      });
    }
    for (const member of meta.members) {
      if ((view.members ?? []).some((item) => item.physicalIndexId === member)) continue;
      view = await api(config, key, 'POST', `/v1/admin/metaindexes/${encodeURIComponent(meta.id)}/members`, {
        revision: view.revision, incarnationId: view.incarnationId,
        physicalIndexId: member, weight: '1'
      });
    }
    console.log(`Configured metaindex ${meta.id}.`);
  }

  const stateDirectory = resolve(demoRoot, '.state');
  const markerFile = resolve(stateDirectory, 'accounts.json');
  mkdirSync(stateDirectory, { recursive: true, mode: 0o700 });
  let provisioned = {};
  try { provisioned = JSON.parse(readFileSync(markerFile, 'utf8')); } catch (error) {
    if (error.code !== 'ENOENT') throw error;
  }
  const accounts = [
    { type: 'admin', username: config.admin.username, passwordEnv: config.admin.passwordEnv },
    ...config.readers.map((reader) => ({
      type: 'user', username: reader.username, subjectId: reader.subjectId,
      passwordEnv: reader.passwordEnv
    }))
  ];
  const missingAccounts = accounts.filter((account) => !provisioned[account.username]);
  for (const account of missingAccounts) {
    const password = process.env[account.passwordEnv];
    if (!password || password.includes('\n')) throw new Error(`Set ${account.passwordEnv} to a private password.`);
  }
  // Restart after any key-provider changes; the running backend also owns an exclusive keyring lock.
  compose(config, ['stop', 'egothor-gateway', 'egothor-backend']);
  try {
    for (const account of missingAccounts) {
      const password = process.env[account.passwordEnv];
      const argumentsForAccount = account.type === 'admin'
        ? ['--create-local-admin', '--local-admin-username', account.username, '--local-admin-password-stdin']
        : ['--create-local-user', '--local-user-subject-id', account.subjectId,
          '--local-user-username', account.username, '--local-user-password-stdin'];
      const output = compose(config, ['run', '--rm', '--no-deps', '-T', '--entrypoint',
        '/opt/egothor/bin/egothor-server', 'egothor-backend',
        '--config', '/etc/egothor/server.properties', ...argumentsForAccount], `${password}\n`);
      const secret = /^totpProvisioningSecret=(\S+)$/m.exec(output)?.[1];
      if (!secret) throw new Error(`Credential provisioning for ${account.username} returned no TOTP seed.`);
      provisioned[account.username] = true;
      writeFileSync(markerFile, JSON.stringify(provisioned, null, 2) + '\n', { mode: 0o600 });
      console.log(`Enroll TOTP for ${account.username}: ${secret}`);
    }
  } finally {
    compose(config, ['up', '-d']);
  }
  console.log('Configuration complete. Enroll the displayed TOTP seeds before browser sign-in.');
});

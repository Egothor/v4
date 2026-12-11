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

/** Shared, bounded transport and configuration helpers for the local demo scripts. */
import { spawnSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

/** Absolute repository root used for bounded source-file resolution. */
export const repositoryRoot = resolve(fileURLToPath(new URL('..', import.meta.url)));
/** Absolute directory containing the demo configuration and scripts. */
export const demoRoot = resolve(repositoryRoot, 'demo');

/** Reads and validates the editable non-secret demo configuration.
 * @returns {object} validated configuration
 */
export function loadConfig() {
  const config = JSON.parse(readFileSync(resolve(demoRoot, 'config.json'), 'utf8'));
  if (config?.schema !== 'egothor.security-demo.v1') throw new Error('Unsupported demo configuration schema.');
  if (!Number.isInteger(config.deployment?.port) || config.deployment.port < 1024 || config.deployment.port > 65535) {
    throw new Error('deployment.port must be an unprivileged TCP port.');
  }
  if (!/^[a-z][a-z0-9-]{0,62}$/.test(config.deployment.projectName)) {
    throw new Error('deployment.projectName is invalid.');
  }
  for (const field of ['readers', 'indexers', 'indexes', 'metaIndexes']) {
    if (!Array.isArray(config[field]) || config[field].length === 0) throw new Error(`${field} must be a non-empty array.`);
  }
  if (!/^[a-z][a-z0-9-]{0,62}$/.test(config.admin?.username)
      || !/^[A-Z][A-Z0-9_]{2,63}$/.test(config.admin?.passwordEnv)) {
    throw new Error('admin username or passwordEnv is invalid.');
  }
  const ids = new Set();
  for (const item of [...config.readers, ...config.indexers, ...config.indexes, ...config.metaIndexes]) {
    if (typeof (item.subjectId ?? item.id) !== 'string') throw new Error('An account or index id is missing.');
    const id = item.subjectId ?? item.id;
    if (ids.has(id)) throw new Error(`Duplicate demo identifier: ${id}`);
    ids.add(id);
  }
  const indexIds = new Set(config.indexes.map((item) => item.id));
  const indexerIds = new Set(config.indexers.map((item) => item.subjectId));
  for (const index of config.indexes) {
    rank('clearance', index.clearance);
    rank('integrity', index.integrity);
    if (!indexerIds.has(index.indexer)) throw new Error(`Unknown indexer for ${index.id}.`);
    if (!Array.isArray(index.sources) || index.sources.length === 0) throw new Error(`No sources for ${index.id}.`);
    if (!Number.isInteger(index.maxDocuments) || index.maxDocuments < 1 || index.maxDocuments > 64) {
      throw new Error(`maxDocuments for ${index.id} must be between 1 and 64.`);
    }
  }
  for (const reader of config.readers) {
    rank('clearance', reader.clearance);
    rank('integrity', reader.integrity);
    if (!/^[A-Z][A-Z0-9_]{2,63}$/.test(reader.passwordEnv)) {
      throw new Error('Reader passwordEnv must name an environment variable.');
    }
  }
  for (const meta of config.metaIndexes) {
    if (!Array.isArray(meta.members) || !meta.members.every((id) => indexIds.has(id))) {
      throw new Error(`Invalid members for ${meta.id}.`);
    }
  }
  return config;
}

/** Resolves the fixed demonstration label ranks.
 * @param {'clearance'|'integrity'} kind label family
 * @param {string} label level identifier
 * @returns {number} rank
 */
export function rank(kind, label) {
  const levels = kind === 'clearance'
    ? { PUBLIC: 1, INTERNAL: 2, TOP_SECRET: 100 }
    : { LOW: 0, APPROVED: 3, HIGH: 100 };
  if (!Object.hasOwn(levels, label)) throw new Error(`Unknown ${kind} label.`);
  return levels[label];
}

/** Runs the Podman Compose deployment without a shell or secret-bearing arguments.
 * @param {object} config validated demo configuration
 * @param {string[]} args Compose arguments
 * @param {string | undefined} input optional standard input
 * @returns {string} captured standard output
 */
export function compose(config, args, input) {
  const result = spawnSync('podman-compose', ['-f', 'demo/compose.yaml', ...args], {
    cwd: repositoryRoot,
    env: { ...process.env, EGOTHOR_DEMO_PORT: String(config.deployment.port),
      EGOTHOR_DEMO_PROJECT: config.deployment.projectName },
    input,
    encoding: 'utf8',
    maxBuffer: 1024 * 1024
  });
  if (result.error || result.status !== 0) {
    throw new Error(`podman-compose ${args[0]} failed (exit ${result.status ?? 'unavailable'}).`);
  }
  return result.stdout;
}

/** Returns the root API key from operator custody or the first-start suffix and safe log id.
 * @param {object} config validated demo configuration
 * @returns {string} bearer credential held only in process memory
 */
export function rootApiKey(config) {
  if (process.env.EGOTHOR_ROOT_API_KEY) return process.env.EGOTHOR_ROOT_API_KEY;
  const suffix = process.env.EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX;
  if (!suffix) throw new Error('Set EGOTHOR_ROOT_API_KEY or EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX.');
  let credentialId;
  try {
    credentialId = readFileSync(resolve(demoRoot, '.state', 'bootstrap-id'), 'utf8').trim();
  } catch (error) {
    if (error.code !== 'ENOENT') throw error;
  }
  if (!credentialId) {
    const logs = compose(config, ['logs', 'egothor-backend']);
    credentialId = /apiKeyCredentialId=(api-key-[a-zA-Z0-9-]+)/.exec(logs)?.[1];
  }
  if (!/^api-key-[a-zA-Z0-9-]+$/.test(credentialId ?? '')) {
    throw new Error('Bootstrap API-key id is unavailable; set EGOTHOR_ROOT_API_KEY.');
  }
  return `${credentialId}.${suffix}`;
}

/** Calls a supported JSON route and reports only a bounded status/error code on failure.
 * @param {object} config validated demo configuration
 * @param {string} key caller-owned bearer credential
 * @param {string} method HTTP method
 * @param {string} path supported API path
 * @param {object | undefined} body optional JSON request
 * @returns {Promise<object>} parsed JSON response
 */
export async function api(config, key, method, path, body) {
  const response = await fetch(`http://127.0.0.1:${config.deployment.port}${path}`, {
    method,
    headers: { Authorization: `Bearer ${key}`, ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(15000)
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    const code = typeof data?.error?.code === 'string' ? data.error.code : 'UNKNOWN';
    throw new Error(`${method} ${path} failed: HTTP ${response.status} (${code}).`);
  }
  return data;
}

/** Executes a script main function without disclosing response bodies or credentials.
 * @param {() => Promise<void>} main script entry point
 * @returns {Promise<void>} completed entry point
 */
export async function run(main) {
  try {
    await main();
  } catch (error) {
    process.stderr.write(`Demo failed: ${error.message}\n`);
    process.exitCode = 1;
  }
}

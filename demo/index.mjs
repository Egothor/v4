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

/** Indexes bounded Markdown sources using short-lived credentials of dedicated writer subjects. */
import { createHash } from 'node:crypto';
import { lstatSync, readFileSync, readdirSync, realpathSync } from 'node:fs';
import { relative, resolve, sep } from 'node:path';
import { api, loadConfig, repositoryRoot, rootApiKey, run } from './lib.mjs';

await run(async () => {
  const config = loadConfig();
  const rootKey = rootApiKey(config);
  const keyInventory = await api(config, rootKey, 'GET', '/v1/security/keys');
  const knownKeys = new Set((keyInventory.keys ?? []).map((item) => item.keyReferenceId));
  for (const indexer of config.indexers) {
    if (!knownKeys.has(indexer.keyReferenceId)) throw new Error('Run demo/configure.mjs before indexing.');
    const issued = await api(config, rootKey, 'POST', '/v1/security/api-keys:issue', {
      subjectId: indexer.subjectId,
      verificationSecretRef: indexer.keyReferenceId,
      notAfter: new Date(Date.now() + 30 * 60 * 1000).toISOString()
    });
    const token = issued.oneTimeSecret;
    const credentialId = issued.apiKey?.credentialId;
    if (typeof token !== 'string' || typeof credentialId !== 'string') {
      throw new Error('API-key issue response did not contain one-time credential material.');
    }
    try {
      for (const index of config.indexes.filter((item) => item.indexer === indexer.subjectId)) {
        const lines = sourceFiles(index).map((source) => JSON.stringify(documentRecord(source)) + '\n');
        for (const line of lines) await ingest(config, token, index.id, line);
        console.log(`Indexed ${lines.length} documentation files into ${index.id}.`);
      }
    } finally {
      await api(config, rootKey, 'POST', '/v1/security/api-keys:disable', { credentialId });
    }
  }
  console.log('Indexing complete. Sign in through the frontend and search either named metaindex.');
});

function sourceFiles(index) {
  const found = new Set();
  const visit = (source) => {
    if (typeof source !== 'string' || source.includes('\\') || source.startsWith('/')
        || source.split('/').includes('..')) {
      throw new Error('A source path is not repository-relative.');
    }
    const path = resolve(repositoryRoot, source);
    const relativePath = relative(repositoryRoot, path);
    if (relativePath.startsWith('..') || relativePath.length === 0 || relativePath.startsWith(sep)
        || realpathSync(path) !== path) {
      throw new Error('A source path escapes the repository or uses a symbolic link.');
    }
    const stat = lstatSync(path);
    if (stat.isDirectory()) {
      for (const entry of readdirSync(path).sort()) visit(`${source}/${entry}`);
    } else if (stat.isFile() && source.endsWith('.md') && stat.size > 0 && stat.size <= 128 * 1024) {
      found.add(source);
    }
  };
  for (const source of index.sources) visit(source);
  const selected = [...found].sort().slice(0, index.maxDocuments);
  if (selected.length === 0) throw new Error(`No bounded Markdown documents selected for ${index.id}.`);
  return selected;
}

function documentRecord(source) {
  if (typeof source !== 'string' || !source.endsWith('.md') || source.includes('\\')
      || source.split('/').includes('..') || source.startsWith('/')) {
    throw new Error('A source path is not a repository-relative Markdown file.');
  }
  const path = resolve(repositoryRoot, source);
  const relativePath = relative(repositoryRoot, path);
  if (relativePath.startsWith('..') || relativePath.length === 0 || relativePath.startsWith(sep)) {
    throw new Error('A source path escapes the repository.');
  }
  const stat = lstatSync(path);
  if (!stat.isFile() || stat.size === 0 || stat.size > 128 * 1024
      || realpathSync(path) !== path) {
    throw new Error(`Source is not a bounded regular Markdown file: ${source}`);
  }
  const content = readFileSync(path, 'utf8');
  const hash = createHash('sha256').update(source, 'utf8').digest('hex').slice(0, 32);
  const title = content.split('\n').find((line) => /^# /.test(line))?.slice(2, 162) ?? source;
  return {
    externalId: `demo-${hash}`,
    documentKey: `doc-${hash}`,
    metadata: {
      format: 'UTF8',
      value: JSON.stringify({
        schema: 'egothor.search-result.v2',
        display: { title, description: `Documentation example: ${source}` },
        source: { label: source, contentType: 'text/markdown' }
      })
    },
    fields: [{ name: 'body', type: 'TEXT', value: content }]
  };
}

async function ingest(config, token, indexId, line) {
  const response = await fetch(`http://127.0.0.1:${config.deployment.port}/v1/indexes/${encodeURIComponent(indexId)}/documents:stream`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/x-ndjson' },
    body: line,
    signal: AbortSignal.timeout(30000)
  });
  const result = await response.json().catch(() => ({}));
  if (!response.ok || result.failedCount !== 0) {
    const code = typeof result?.error?.code === 'string' ? result.error.code : 'UNKNOWN';
    throw new Error(`Indexing ${indexId} failed: HTTP ${response.status} (${code}), ${result.failedCount ?? 'unknown'} failed records.`);
  }
}

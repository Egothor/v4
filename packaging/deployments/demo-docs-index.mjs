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

import { createHash } from 'node:crypto';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { request } from 'node:http';
import { join, relative, resolve, sep } from 'node:path';

const repositoryRoot = resolve(new URL('../..', import.meta.url).pathname);
const docsRoot = join(repositoryRoot, 'docs');
const baseUrl = new URL(process.env.EGOTHOR_BASE_URL ?? 'http://127.0.0.1:8443');
const rootApiKey = process.env.EGOTHOR_ROOT_API_KEY ?? '';
const indexId = process.env.EGOTHOR_DEMO_INDEX_ID ?? 'idx-docs-demo';
const maxFileBytes = 128 * 1024;
const maxBatchBytes = 512 * 1024;
const maxDescriptionChars = 260;

if (!rootApiKey) {
  throw new Error('Set EGOTHOR_ROOT_API_KEY to the assembled bootstrap API key before running demo indexing.');
}

const session = await jsonRequest('GET', '/v1/session/current');
const ownerSubjectId = session?.subject?.subjectId;
if (typeof ownerSubjectId !== 'string' || ownerSubjectId.length === 0) {
  throw new Error('Root API key did not produce an authenticated current-session subject.');
}

await jsonRequest('GET', '/v1/pipelines/templates');
if (await indexExists(indexId)) {
  console.log(`create index: ${indexId} already visible; continuing.`);
} else {
  await allowAlreadyExists('create index', () => jsonRequest('POST', '/v1/indexes', {
    indexId,
    displayName: 'EGOTHOR documentation demo',
    ownerSubjectId,
    preset: 'STANDARD_PLAIN_TEXT_V1'
  }));
}
await allowAlreadyOpen('open index', () => jsonRequest('POST', `/v1/indexes/${encodeURIComponent(indexId)}:open`));

const documents = markdownFiles(docsRoot).map((file) => documentRecord(file));
if (documents.length === 0) {
  throw new Error('No Markdown documents were found under docs/.');
}
let batches = 0;
for (const batch of documentBatches(documents)) {
  batches += 1;
  const ingest = await jsonRequest(
    'POST',
    `/v1/indexes/${encodeURIComponent(indexId)}/documents:stream`,
    batch,
    'application/x-ndjson');
  if (ingest.failedCount !== 0) {
    throw new Error(`Batch ${batches} failed ${ingest.failedCount} document records: ${safeResultReasons(ingest)}`);
  }
}
const search = await jsonRequest('POST', `/v1/indexes/${encodeURIComponent(indexId)}/search`, {
  query: 'EGOTHOR',
  defaultField: 'body',
  offset: 0,
  limit: 10
});

const hitCount = Array.isArray(search?.hits) ? search.hits.length : 0;
console.log(`Indexed ${documents.length} Markdown documents into ${indexId} across ${batches} bounded batch requests.`);
console.log(`Authenticated verification search returned ${hitCount} displayed hits.`);
console.log('Open http://127.0.0.1:8443/, sign in with the local admin account, select the docs demo index, and search for EGOTHOR.');
console.log('Anonymous browser search remains unavailable until a route-backed anonymous/public index policy exists.');

function markdownFiles(root) {
  const files = [];
  collect(root, files);
  files.sort((left, right) => left.localeCompare(right));
  return files;
}

function collect(directory, files) {
  for (const entry of readdirSync(directory).sort((left, right) => left.localeCompare(right))) {
    const path = join(directory, entry);
    const stats = statSync(path);
    if (stats.isDirectory()) {
      if (entry === 'codex' || entry === 'node_modules' || entry === '.git') {
        continue;
      }
      collect(path, files);
      continue;
    }
    if (entry.endsWith('.md') && entry !== 'AGENTS.md' && entry !== 'outline.md'
        && stats.size > 0 && stats.size <= maxFileBytes) {
      files.push(path);
    }
  }
}

function documentRecord(file) {
  const text = readFileSync(file, 'utf8');
  const relativePath = relative(repositoryRoot, file).split(sep).join('/');
  const documentHash = hash(relativePath);
  const title = firstHeading(text) ?? relativePath;
  const description = firstDescription(text) ?? `Demo documentation file ${relativePath}`;
  return {
    externalId: `demo-${documentHash}`,
    documentKey: `doc-${documentHash}`,
    metadata: {
      format: 'UTF8',
      value: JSON.stringify({
        schema: 'egothor.search-result.v2',
        display: {
          title,
          description
        },
        source: {
          label: relativePath,
          contentType: 'text/markdown'
        }
      })
    },
    fields: [
      {
        name: 'body',
        type: 'TEXT',
        value: text
      }
    ]
  };
}

function documentBatches(documents) {
  const batches = [];
  let current = '';
  for (const document of documents) {
    const line = JSON.stringify(document) + '\n';
    if (Buffer.byteLength(line, 'utf8') > maxBatchBytes) {
      throw new Error(`Document ${document.documentKey} exceeds the demo batch request limit.`);
    }
    if (current.length > 0 && Buffer.byteLength(current, 'utf8') + Buffer.byteLength(line, 'utf8') > maxBatchBytes) {
      batches.push(current);
      current = '';
    }
    current += line;
  }
  if (current.length > 0) {
    batches.push(current);
  }
  return batches;
}

function safeResultReasons(ingest) {
  if (!Array.isArray(ingest?.resultRecords)) {
    return 'no result records returned';
  }
  return ingest.resultRecords
    .filter((record) => record?.status === 'FAILED')
    .slice(0, 8)
    .map((record) => `record ${record.recordNumber ?? '?'} ${record.reason ?? 'UNKNOWN'}`)
    .join(', ') || 'failed record details unavailable';
}

function firstHeading(text) {
  for (const line of text.split(/\r?\n/)) {
    const match = /^#\s+(.{1,160})$/.exec(line.trim());
    if (match) {
      return match[1];
    }
  }
  return undefined;
}

function firstDescription(text) {
  const parts = [];
  for (const line of text.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (trimmed.length === 0
        || trimmed.startsWith('#')
        || trimmed.startsWith('```')
        || trimmed.startsWith('---')
        || trimmed.startsWith('|')) {
      continue;
    }
    parts.push(trimmed.replace(/[`*_#[\]()]/g, '').replace(/\s+/g, ' '));
    const candidate = parts.join(' ');
    if (candidate.length >= maxDescriptionChars) {
      return `${candidate.slice(0, maxDescriptionChars - 1).trimEnd()}...`;
    }
  }
  const candidate = parts.join(' ').trim();
  return candidate.length === 0 ? undefined : candidate;
}

function hash(value) {
  return createHash('sha256').update(value, 'utf8').digest('hex').slice(0, 32);
}

async function allowAlreadyExists(label, operation) {
  try {
    await operation();
  } catch (error) {
    if (safeErrorCode(error) !== 'ALREADY_EXISTS' && safeErrorCode(error) !== 'STORE_REJECTED') {
      throw error;
    }
    console.log(`${label}: already present or rejected as duplicate; continuing.`);
  }
}

async function indexExists(candidateIndexId) {
  const list = await jsonRequest('GET', '/v1/indexes');
  return Array.isArray(list?.indexes)
    && list.indexes.some((item) => item && item.indexId === candidateIndexId);
}

async function allowAlreadyOpen(label, operation) {
  try {
    await operation();
  } catch (error) {
    if (safeErrorCode(error) !== 'INDEX_ALREADY_OPEN' && safeErrorCode(error) !== 'STORE_REJECTED') {
      throw error;
    }
    console.log(`${label}: already open or already in requested state; continuing.`);
  }
}

function safeErrorCode(error) {
  if (error && typeof error === 'object' && 'code' in error && typeof error.code === 'string') {
    return error.code;
  }
  return '';
}

async function jsonRequest(method, path, payload, contentType = 'application/json') {
  const body = typeof payload === 'string'
    ? payload
    : payload === undefined
      ? undefined
      : JSON.stringify(payload);
  const response = await httpRequest(method, path, body, contentType);
  if (response.status < 200 || response.status >= 300) {
    const code = errorCode(response.body);
    const error = new Error(`${method} ${path} failed with HTTP ${response.status}${code ? ` (${code})` : ''}`);
    error.code = code;
    throw error;
  }
  if (response.body.length === 0) {
    return {};
  }
  return JSON.parse(response.body);
}

function errorCode(body) {
  try {
    const parsed = JSON.parse(body);
    if (typeof parsed.code === 'string') {
      return parsed.code;
    }
    return typeof parsed?.error?.code === 'string' ? parsed.error.code : '';
  } catch {
    return '';
  }
}

async function httpRequest(method, path, body, contentType) {
  const url = new URL(path, baseUrl);
  const headers = {
    Authorization: `Bearer ${rootApiKey}`
  };
  if (body !== undefined) {
    headers['Content-Type'] = contentType;
    headers['Content-Length'] = Buffer.byteLength(body, 'utf8');
  }
  return new Promise((resolveRequest, rejectRequest) => {
    const clientRequest = request(url, {
      method,
      headers
    }, (response) => {
      const chunks = [];
      response.setEncoding('utf8');
      response.on('data', (chunk) => chunks.push(chunk));
      response.on('end', () => {
        resolveRequest({
          status: response.statusCode ?? 0,
          body: chunks.join('')
        });
      });
    });
    clientRequest.on('error', rejectRequest);
    if (body !== undefined) {
      clientRequest.write(body, 'utf8');
    }
    clientRequest.end();
  });
}

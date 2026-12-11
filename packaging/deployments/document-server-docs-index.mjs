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
import { request as httpRequest } from 'node:http';
import { request as httpsRequest } from 'node:https';
import { relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { TextDecoder } from 'node:util';

const scriptRoot = resolve(fileURLToPath(new URL('../..', import.meta.url)));
const defaultBackendBaseUrl = 'http://127.0.0.1:8443';
const defaultDocumentServerBaseUrl = 'http://127.0.0.1:8081';
const defaultIndexId = 'idx-docs-demo';
const defaultSourceKeyPrefix = 'repo-doc:';
const defaultDocumentServerDomain = 'default';
const defaultFileEntryId = 'fle-main';
const defaultIndexFieldName = 'body';
const defaultDocumentKeyPolicyId = 'default-document-key';
const sourceKeyLookupHashDomainSeparator = 'egothor-kappa-source-key-lookup-hash-v1';
const sourceKeyKindCallerKey = 1;
const sourceKeyCanonicalizationExactUtf8V1 = 1;
const defaultMaxFiles = 256;
const defaultMaxFileBytes = 80 * 1024;
const defaultMaxTotalBytes = 4 * 1024 * 1024;
const defaultBatchSize = 64;
const maxStoreRequestBytes = 128 * 1024;
const maxBackendRequestBytes = 128 * 1024;
const maxResponseBytes = 256 * 1024;
const maxDisplayedItems = 12;
const httpRequestTimeoutMillis = 60_000;
const decoder = new TextDecoder('utf-8', {
  fatal: true
});

main().catch((error) => {
  console.error(`document-server-docs-index failed: ${safeErrorMessage(error)}`);
  process.exitCode = 1;
});

async function main() {
  const options = parseArguments(process.argv.slice(2));
  if (options.help) {
    printUsage();
    return;
  }

  const repositoryRoot = resolve(options.repositoryRoot ?? process.env.EGOTHOR_DOCS_ROOT ?? scriptRoot);
  const backendBaseUrl = safeUrl(options.backendBaseUrl ?? process.env.EGOTHOR_BASE_URL ?? defaultBackendBaseUrl);
  const documentServerBaseUrl = safeUrl(
    options.documentServerBaseUrl
      ?? process.env.EGOTHOR_DOCUMENT_SERVER_BASE_URL
      ?? defaultDocumentServerBaseUrl);
  const indexId = requireSafeIdentifier(options.indexId ?? process.env.EGOTHOR_DEMO_INDEX_ID ?? defaultIndexId, 'index id');
  const sourceKeyPrefix = requireSourceKeyPrefix(
    options.sourceKeyPrefix ?? process.env.EGOTHOR_DOCUMENT_SOURCE_KEY_PREFIX ?? defaultSourceKeyPrefix);
  const bounds = {
    maxFiles: parsePositiveInt(options.maxFiles, defaultMaxFiles, 1, 256, 'maximum file count'),
    maxFileBytes: parsePositiveInt(options.maxFileBytes, defaultMaxFileBytes, 1, defaultMaxFileBytes, 'maximum file bytes'),
    maxTotalBytes: parsePositiveInt(
      options.maxTotalBytes,
      defaultMaxTotalBytes,
      1,
      defaultMaxTotalBytes,
      'maximum total bytes'),
    batchSize: parsePositiveInt(options.batchSize, defaultBatchSize, 1, 256, 'batch size')
  };
  const backendApiKey = process.env.EGOTHOR_ROOT_API_KEY ?? '';
  const documentServerToken = process.env.EGOTHOR_DOCUMENT_SERVER_TOKEN ?? '';
  const corpus = collectCorpus(repositoryRoot, sourceKeyPrefix, bounds);

  printCorpusSummary(repositoryRoot, corpus);
  if (options.dryRun) {
    console.log('Dry run complete; no document-server storage or backend indexing request was sent.');
    return;
  }
  if (!backendApiKey) {
    throw new Error('Set EGOTHOR_ROOT_API_KEY through the environment before indexing.');
  }
  if (!documentServerToken) {
    throw new Error('Set EGOTHOR_DOCUMENT_SERVER_TOKEN through the environment before indexing.');
  }

  if (!options.noCreateIndex) {
    await prepareTargetIndex(backendBaseUrl, backendApiKey, indexId);
  }
  const stored = await storeSources(documentServerBaseUrl, documentServerToken, corpus.selected);
  const indexed = await indexStoredSources(backendBaseUrl, backendApiKey, documentServerToken, indexId, corpus.selected, bounds);

  console.log(`Stored ${stored.storedCount} document-server sources; failedSourceCount=${stored.failedCount}.`);
  console.log(`Indexed ${indexed.indexedCount} document-server sources into ${indexId}; failedSourceCount=${indexed.failedCount}.`);
  console.log('Run document-server-search-verify.mjs to verify live search and result-card materialization.');
}

function parseArguments(argv) {
  const parsed = {
    dryRun: false,
    noCreateIndex: false,
    help: false
  };
  for (let index = 0; index < argv.length; index++) {
    const argument = argv[index];
    switch (argument) {
      case '--dry-run':
        parsed.dryRun = true;
        break;
      case '--no-create-index':
        parsed.noCreateIndex = true;
        break;
      case '--help':
        parsed.help = true;
        break;
      case '--backend-base-url':
        index = requireNext(argv, index, argument);
        parsed.backendBaseUrl = argv[index];
        break;
      case '--document-server-base-url':
        index = requireNext(argv, index, argument);
        parsed.documentServerBaseUrl = argv[index];
        break;
      case '--index-id':
        index = requireNext(argv, index, argument);
        parsed.indexId = argv[index];
        break;
      case '--repo-root':
        index = requireNext(argv, index, argument);
        parsed.repositoryRoot = argv[index];
        break;
      case '--source-key-prefix':
        index = requireNext(argv, index, argument);
        parsed.sourceKeyPrefix = argv[index];
        break;
      case '--max-files':
        index = requireNext(argv, index, argument);
        parsed.maxFiles = argv[index];
        break;
      case '--max-file-bytes':
        index = requireNext(argv, index, argument);
        parsed.maxFileBytes = argv[index];
        break;
      case '--max-total-bytes':
        index = requireNext(argv, index, argument);
        parsed.maxTotalBytes = argv[index];
        break;
      case '--batch-size':
        index = requireNext(argv, index, argument);
        parsed.batchSize = argv[index];
        break;
      default:
        throw new Error(`Unsupported argument: ${argument}`);
    }
  }
  return parsed;
}

function requireNext(argv, index, argument) {
  const next = index + 1;
  if (next >= argv.length || argv[next].startsWith('--')) {
    throw new Error(`${argument} requires a value.`);
  }
  return next;
}

function printUsage() {
  console.log('Usage: node packaging/deployments/document-server-docs-index.mjs [options]');
  console.log('');
  console.log('Environment:');
  console.log('  EGOTHOR_ROOT_API_KEY                  Required backend API key unless --dry-run is used.');
  console.log('  EGOTHOR_DOCUMENT_SERVER_TOKEN         Required short-lived document-server token unless --dry-run is used.');
  console.log('  EGOTHOR_BASE_URL                      Backend base URL; default http://127.0.0.1:8443.');
  console.log('  EGOTHOR_DOCUMENT_SERVER_BASE_URL      Document-server base URL; default http://127.0.0.1:8081.');
  console.log('  EGOTHOR_DEMO_INDEX_ID                 Target index id; default idx-docs-demo.');
  console.log('  EGOTHOR_DOCS_ROOT                     Repository root for corpus discovery.');
  console.log('');
  console.log('Options:');
  console.log('  --dry-run                             Report selected corpus without storing or indexing.');
  console.log('  --no-create-index                     Require an existing open target index.');
  console.log('  --backend-base-url <url>              Override EGOTHOR_BASE_URL.');
  console.log('  --document-server-base-url <url>      Override EGOTHOR_DOCUMENT_SERVER_BASE_URL.');
  console.log('  --index-id <id>                       Override EGOTHOR_DEMO_INDEX_ID.');
  console.log('  --repo-root <path>                    Override EGOTHOR_DOCS_ROOT.');
  console.log('  --source-key-prefix <prefix>          Override repo-doc: source-key prefix.');
  console.log('  --max-files <count>                   Maximum selected file count, 1..256.');
  console.log('  --max-file-bytes <bytes>              Maximum selected file bytes, capped at 81920.');
  console.log('  --max-total-bytes <bytes>             Maximum aggregate selected bytes, capped at 4194304.');
  console.log('  --batch-size <count>                  Backend index-from-source batch size, 1..256.');
}

function collectCorpus(repositoryRoot, sourceKeyPrefix, bounds) {
  const candidates = [];
  collectRoot(repositoryRoot, 'docs', true, candidates);
  collectRoot(repositoryRoot, 'guidance-examples/docs', true, candidates);
  collectRoot(repositoryRoot, 'README.md', false, candidates);
  collectRoot(repositoryRoot, 'guidance-examples/README.md', false, candidates);
  candidates.sort((left, right) => left.relativePath.localeCompare(right.relativePath));

  const selected = [];
  const skipped = [];
  let totalBytes = 0;
  for (const candidate of candidates) {
    if (candidate.bytes <= 0) {
      skipped.push(skip(candidate, 'EMPTY'));
      continue;
    }
    if (candidate.bytes > bounds.maxFileBytes) {
      skipped.push(skip(candidate, 'FILE_TOO_LARGE'));
      continue;
    }
    if (selected.length >= bounds.maxFiles) {
      throw new Error(`Corpus file count would exceed the supported bound of ${bounds.maxFiles}.`);
    }
    if (totalBytes + candidate.bytes > bounds.maxTotalBytes) {
      throw new Error(`Corpus total bytes would exceed the supported bound of ${bounds.maxTotalBytes}.`);
    }
    const sourceKey = sourceKeyPrefix + candidate.relativePath;
    if (sourceKey.startsWith('ds:')) {
      throw new Error('Source-key prefix must not create reserved ds: document keys.');
    }
    if (Buffer.byteLength(sourceKey, 'utf8') > 8192) {
      throw new Error(`Source key for ${candidate.relativePath} exceeds the supported bound.`);
    }
    selected.push({
      ...candidate,
      sourceKey,
      sourceKeyFingerprint: sourceKeyLookupFingerprint(sourceKey, defaultDocumentServerDomain)
    });
    totalBytes += candidate.bytes;
  }
  if (selected.length === 0) {
    throw new Error('No bounded Markdown documentation files were selected.');
  }
  return {
    selected,
    skipped,
    totalBytes
  };
}

function collectRoot(repositoryRoot, rootRelativePath, recursive, candidates) {
  const root = resolve(repositoryRoot, rootRelativePath);
  const relativeRoot = safeRelative(repositoryRoot, root);
  if (relativeRoot === undefined) {
    return;
  }
  const rootStat = statSync(root, {
    throwIfNoEntry: false
  });
  if (!rootStat) {
    return;
  }
  if (rootStat.isDirectory() && recursive) {
    collectDirectory(repositoryRoot, root, candidates);
    return;
  }
  if (rootStat.isFile() && rootRelativePath.endsWith('.md')) {
    candidates.push(candidate(repositoryRoot, root, rootStat));
  }
}

function collectDirectory(repositoryRoot, directory, candidates) {
  const entries = readdirSync(directory).sort((left, right) => left.localeCompare(right));
  for (const entry of entries) {
    if (excludedEntry(entry)) {
      continue;
    }
    const path = resolve(directory, entry);
    const relativePath = safeRelative(repositoryRoot, path);
    if (relativePath === undefined || excludedRelativePath(relativePath)) {
      continue;
    }
    const stats = statSync(path);
    if (stats.isDirectory()) {
      collectDirectory(repositoryRoot, path, candidates);
      continue;
    }
    if (stats.isFile() && entry.endsWith('.md')) {
      candidates.push(candidate(repositoryRoot, path, stats));
    }
  }
}

function candidate(repositoryRoot, path, stats) {
  const relativePath = safeRelative(repositoryRoot, path);
  if (relativePath === undefined || !relativePath.endsWith('.md') || excludedRelativePath(relativePath)) {
    throw new Error('Corpus discovery produced an unsafe documentation path.');
  }
  return {
    path,
    relativePath,
    bytes: stats.size
  };
}

function safeRelative(repositoryRoot, path) {
  const resolvedRoot = resolve(repositoryRoot);
  const resolvedPath = resolve(path);
  const relativePath = relative(resolvedRoot, resolvedPath);
  if (relativePath.length === 0 || relativePath.startsWith('..') || relativePath.includes('\0')) {
    return undefined;
  }
  return relativePath.split(sep).join('/');
}

function excludedEntry(entry) {
  return entry === '.git'
    || entry === '.gradle'
    || entry === '.codex'
    || entry === '.agents'
    || entry === 'build'
    || entry === 'site'
    || entry === 'node_modules'
    || entry === 'dist'
    || entry === 'coverage';
}

function excludedRelativePath(relativePath) {
  return relativePath === '.codex-worktree-info'
    || relativePath === 'docs/AGENTS.md'
    || relativePath.endsWith('/AGENTS.md')
    || relativePath.endsWith('/outline.md')
    || relativePath.includes('/build/')
    || relativePath.includes('/site/')
    || relativePath.includes('/node_modules/')
    || relativePath.includes('/.git/')
    || relativePath.includes('/.gradle/')
    || relativePath.includes('/.codex/')
    || relativePath.includes('/.agents/');
}

function skip(candidate, reason) {
  return {
    relativePath: candidate.relativePath,
    bytes: candidate.bytes,
    reason
  };
}

function printCorpusSummary(repositoryRoot, corpus) {
  console.log(`Selected ${corpus.selected.length} Markdown documentation files from ${rootLabel(repositoryRoot)}.`);
  console.log(`Selected corpus bytes=${corpus.totalBytes}; skippedFileCount=${corpus.skipped.length}.`);
  for (const source of corpus.selected.slice(0, maxDisplayedItems)) {
    console.log(`  corpus ${source.relativePath} fingerprint=${source.sourceKeyFingerprint}`);
  }
  if (corpus.selected.length > maxDisplayedItems) {
    console.log(`  corpus entries truncated at ${maxDisplayedItems} displayed items.`);
  }
  for (const skipped of corpus.skipped.slice(0, maxDisplayedItems)) {
    console.log(`  skipped ${skipped.relativePath} reason=${skipped.reason} bytes=${skipped.bytes}`);
  }
  if (corpus.skipped.length > maxDisplayedItems) {
    console.log(`  skipped entries truncated at ${maxDisplayedItems} displayed items.`);
  }
}

function rootLabel(repositoryRoot) {
  return repositoryRoot === scriptRoot ? 'repository root' : 'configured documentation root';
}

async function prepareTargetIndex(backendBaseUrl, backendApiKey, indexId) {
  const session = await backendJsonRequest(backendBaseUrl, backendApiKey, 'GET', '/v1/session/current');
  const ownerSubjectId = session?.subject?.subjectId;
  if (typeof ownerSubjectId !== 'string' || ownerSubjectId.length === 0 || ownerSubjectId.length > 128) {
    throw new Error('Backend current-session response did not contain a safe subject identifier.');
  }
  await backendJsonRequest(backendBaseUrl, backendApiKey, 'GET', '/v1/pipelines/templates');
  if (await indexExists(backendBaseUrl, backendApiKey, indexId)) {
    console.log(`Target index ${indexId} already visible; continuing.`);
  } else {
    await allowCode('create index', ['ALREADY_EXISTS', 'STORE_REJECTED'], () => backendJsonRequest(
      backendBaseUrl,
      backendApiKey,
      'POST',
      '/v1/indexes',
      {
        indexId,
        displayName: 'EGOTHOR document-server documentation demo',
        ownerSubjectId,
        preset: 'STANDARD_PLAIN_TEXT_V1'
      }));
  }
  await allowCode('open index', ['INDEX_ALREADY_OPEN', 'STORE_REJECTED'], () => backendJsonRequest(
    backendBaseUrl,
    backendApiKey,
    'POST',
    `/v1/indexes/${encodeURIComponent(indexId)}:open`));
}

async function indexExists(backendBaseUrl, backendApiKey, indexId) {
  const response = await backendJsonRequest(backendBaseUrl, backendApiKey, 'GET', '/v1/indexes');
  return Array.isArray(response?.indexes)
    && response.indexes.some((item) => item && item.indexId === indexId);
}

async function allowCode(label, acceptedCodes, operation) {
  try {
    await operation();
  } catch (error) {
    if (!acceptedCodes.includes(error.code ?? '')) {
      throw error;
    }
    console.log(`${label}: already in requested state; continuing.`);
  }
}

async function storeSources(documentServerBaseUrl, documentServerToken, sources) {
  let storedCount = 0;
  let failedCount = 0;
  for (let index = 0; index < sources.length; index++) {
    const source = materializeSource(sources[index]);
    const body = JSON.stringify({
      sourceKey: source.sourceKey,
      itemVersionId: source.itemVersionId,
      fileEntryId: defaultFileEntryId,
      fileVersionId: source.fileVersionId,
      payloadBase64: source.payloadBase64
    });
    if (Buffer.byteLength(body, 'utf8') > maxStoreRequestBytes) {
      throw new Error(`Store request for ${source.relativePath} exceeds the supported bound.`);
    }
    const response = await storeSource(documentServerBaseUrl, documentServerToken, source, body);
    if (isStoreSuccess(response)) {
      storedCount += 1;
    } else {
      failedCount += 1;
      console.log(`  store failed path=${source.relativePath} fingerprint=${source.sourceKeyFingerprint} status=${safeStatus(response.status)} reason=${safeStatus(response.reason)}`);
    }
  }
  if (failedCount > 0) {
    throw new Error(`Document-server source storage failed for ${failedCount} selected files.`);
  }
  return {
    storedCount,
    failedCount
  };
}

async function storeSource(documentServerBaseUrl, documentServerToken, source, body) {
  try {
    return await documentServerJsonRequest(
      documentServerBaseUrl,
      documentServerToken,
      'PUT',
      '/v1/documents/source-key',
      body,
      requestId('store', source.relativePath),
      'k11m3-docs-index');
  } catch (error) {
    const bodyBytes = Buffer.byteLength(body, 'utf8');
    const detail = `path=${source.relativePath} fingerprint=${source.sourceKeyFingerprint} payloadBytes=${source.bytes} requestBytes=${bodyBytes}`;
    throw new Error(`${safeErrorMessage(error)}; ${detail}`);
  }
}

function materializeSource(source) {
  const bytes = readFileSync(source.path);
  if (bytes.length !== source.bytes) {
    throw new Error(`Source file size changed during indexing for ${source.relativePath}.`);
  }
  decoder.decode(bytes);
  const payloadHash = hashBytes(bytes);
  return {
    ...source,
    itemVersionId: `ivn-${hash(`${source.relativePath}:${payloadHash}`).slice(0, 32)}`,
    fileVersionId: `fvn-${hash(`file:${source.relativePath}:${payloadHash}`).slice(0, 32)}`,
    payloadBase64: bytes.toString('base64')
  };
}

function isStoreSuccess(response) {
  return response?.status === 'SUCCEEDED' || response?.status === 'COMMITTED_WITH_AUDIT_WARNING';
}

async function indexStoredSources(backendBaseUrl, backendApiKey, documentServerToken, indexId, sources, bounds) {
  let indexedCount = 0;
  let failedCount = 0;
  for (let start = 0; start < sources.length; start += bounds.batchSize) {
    const batch = sources.slice(start, start + bounds.batchSize);
    const body = JSON.stringify({
      documentServerToken,
      indexFieldName: defaultIndexFieldName,
      documentKeyPolicyId: defaultDocumentKeyPolicyId,
      sources: batch.map((source) => ({
        sourceKey: source.sourceKey,
        fileEntryId: defaultFileEntryId
      }))
    });
    if (Buffer.byteLength(body, 'utf8') > maxBackendRequestBytes) {
      throw new Error(`Backend index-from-source batch starting at ${start} exceeds the supported bound.`);
    }
    const response = await backendJsonRequest(
      backendBaseUrl,
      backendApiKey,
      'POST',
      `/v1/indexes/${encodeURIComponent(indexId)}/documents:index-from-source`,
      body,
      requestId('index', String(start)),
      'k11m3-docs-index');
    indexedCount += safeCount(response.indexedSourceCount);
    failedCount += safeCount(response.failedSourceCount);
    printIndexResults(response, batch, start);
  }
  if (failedCount > 0 || indexedCount !== sources.length) {
    throw new Error(`Backend index-from-source did not index the full selected corpus; indexed=${indexedCount}, failed=${failedCount}.`);
  }
  return {
    indexedCount,
    failedCount
  };
}

function printIndexResults(response, batch, offset) {
  console.log(`Index batch requestId=${safeToken(response.requestId)} correlationId=${safeToken(response.correlationId)} accepted=${safeCount(response.acceptedSourceCount)} indexed=${safeCount(response.indexedSourceCount)} failed=${safeCount(response.failedSourceCount)}.`);
  const results = Array.isArray(response.results) ? response.results : [];
  for (const result of results.slice(0, maxDisplayedItems)) {
    const sourceIndex = safeCount(result.sourceIndex);
    const source = batch[sourceIndex] ?? batch[sourceIndex - offset];
    const path = source ? source.relativePath : `source-${sourceIndex}`;
    console.log(`  index path=${path} fingerprint=${safeToken(result.sourceKeyFingerprint)} status=${safeStatus(result.status)} reason=${safeStatus(result.reason)} authority=${safeStatus(result.authorityReason)} authorization=${safeStatus(result.authorizationReason)} target=${safeStatus(result.targetIndexReason)} indexed=${result.indexed === true}`);
  }
  if (results.length > maxDisplayedItems) {
    console.log(`  index results truncated at ${maxDisplayedItems} displayed items.`);
  }
}

async function backendJsonRequest(baseUrl, token, method, path, payload, requestIdValue, correlationIdValue) {
  return jsonRequest(baseUrl, token, method, path, payload, requestIdValue, correlationIdValue, 'backend');
}

async function documentServerJsonRequest(baseUrl, token, method, path, payload, requestIdValue, correlationIdValue) {
  return jsonRequest(baseUrl, token, method, path, payload, requestIdValue, correlationIdValue, 'document-server');
}

async function jsonRequest(baseUrl, token, method, path, payload, requestIdValue, correlationIdValue, label) {
  const body = typeof payload === 'string'
    ? payload
    : payload === undefined
      ? undefined
      : JSON.stringify(payload);
  const headers = {
    Authorization: `Bearer ${token}`,
    Accept: 'application/json',
    'X-Request-Id': requestIdValue ?? requestId(method, path),
    'X-Correlation-Id': correlationIdValue ?? 'k11m3-docs-index'
  };
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    headers['Content-Length'] = Buffer.byteLength(body, 'utf8');
  }
  const response = await httpTransport(baseUrl, method, path, headers, body);
  if (response.body.length > 0 && !response.contentType.toLowerCase().includes('application/json')) {
    throw new Error(`${label} returned unsupported content type.`);
  }
  if (response.status < 200 || response.status >= 300) {
    const code = errorCode(response.body);
    const result = safeResultStatus(response.body);
    const detail = result.length === 0 ? '' : ` ${result}`;
    const error = new Error(`${label} ${method} ${path} failed with HTTP ${response.status}${code ? ` (${code})` : ''}${detail}`);
    error.code = code;
    throw error;
  }
  if (response.body.length === 0) {
    return {};
  }
  try {
    return JSON.parse(response.body);
  } catch {
    throw new Error(`${label} returned malformed JSON.`);
  }
}

async function httpTransport(baseUrl, method, path, headers, body) {
  const url = new URL(path, baseUrl);
  const transport = url.protocol === 'https:' ? httpsRequest : httpRequest;
  return new Promise((resolveRequest, rejectRequest) => {
    let complete = false;
    function finishSuccess(result) {
      if (!complete) {
        complete = true;
        resolveRequest(result);
      }
    }
    function finishFailure(error) {
      if (!complete) {
        complete = true;
        rejectRequest(error);
      }
    }
    const clientRequest = transport(url, {
      method,
      headers
    }, (response) => {
      const chunks = [];
      let totalBytes = 0;
      response.setEncoding('utf8');
      response.on('data', (chunk) => {
        totalBytes += Buffer.byteLength(chunk, 'utf8');
        if (totalBytes > maxResponseBytes) {
          finishFailure(new Error('HTTP response exceeded the supported bound.'));
          response.destroy(new Error('HTTP response exceeded the supported bound.'));
          return;
        }
        chunks.push(chunk);
      });
      response.on('end', () => {
        finishSuccess({
          status: response.statusCode ?? 0,
          contentType: responseContentType(response.headers['content-type']),
          body: chunks.join('')
        });
      });
      response.on('error', (error) => {
        finishFailure(error);
      });
    });
    clientRequest.setTimeout(httpRequestTimeoutMillis, () => {
      finishFailure(new Error('HTTP request timed out.'));
      clientRequest.destroy(new Error('HTTP request timed out.'));
    });
    clientRequest.on('error', (error) => {
      finishFailure(error);
    });
    if (body !== undefined) {
      clientRequest.write(body, 'utf8');
    }
    clientRequest.end();
  });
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

function safeResultStatus(body) {
  try {
    const parsed = JSON.parse(body);
    const status = safeStatus(parsed?.status);
    const reason = safeStatus(parsed?.reason);
    const authorityReason = safeStatus(parsed?.authorityReason);
    const authorizationReason = safeStatus(parsed?.authorizationReason);
    return `status=${status} reason=${reason} authorityReason=${authorityReason} authorizationReason=${authorizationReason}`;
  } catch {
    return '';
  }
}

function responseContentType(value) {
  if (Array.isArray(value)) {
    return value.join(',');
  }
  return typeof value === 'string' ? value : '';
}

function safeUrl(value) {
  const url = new URL(value);
  if (url.protocol !== 'http:' && url.protocol !== 'https:') {
    throw new Error('Endpoint URL must use http or https.');
  }
  return url;
}

function requireSafeIdentifier(value, label) {
  if (typeof value !== 'string' || !/^[A-Za-z0-9_.:-]{3,96}$/.test(value)) {
    throw new Error(`${label} must use 3..96 safe identifier characters.`);
  }
  return value;
}

function requireSourceKeyPrefix(value) {
  if (typeof value !== 'string'
      || value.length === 0
      || value.length > 96
      || value.startsWith('ds:')
      || /[\r\n\t]/.test(value)) {
    throw new Error('Source-key prefix must be bounded single-line text and must not start with ds:.');
  }
  return value;
}

function parsePositiveInt(value, fallback, minimum, maximum, label) {
  if (value === undefined) {
    return fallback;
  }
  if (!/^[0-9]{1,10}$/.test(value)) {
    throw new Error(`${label} must be a positive integer.`);
  }
  const parsed = Number.parseInt(value, 10);
  if (!Number.isSafeInteger(parsed) || parsed < minimum || parsed > maximum) {
    throw new Error(`${label} must be in the supported range ${minimum}..${maximum}.`);
  }
  return parsed;
}

function requestId(prefix, value) {
  return `k11m3-${prefix}-${hash(value).slice(0, 24)}`;
}

function hash(value) {
  return createHash('sha256').update(value, 'utf8').digest('hex');
}

function hashBytes(value) {
  return createHash('sha256').update(value).digest('hex');
}

function fingerprint(value) {
  return `sha256:${hash(value)}`;
}

function sourceKeyLookupFingerprint(sourceKey, domainId) {
  const digest = createHash('sha256');
  updateBytes(digest, Buffer.from(sourceKeyLookupHashDomainSeparator, 'utf8'));
  updateInt(digest, sourceKeyKindCallerKey);
  updateInt(digest, sourceKeyCanonicalizationExactUtf8V1);
  updateBytes(digest, Buffer.from(domainId, 'utf8'));
  updateBytes(digest, Buffer.from(sourceKey, 'utf8'));
  return `sha256:${digest.digest('hex')}`;
}

function updateBytes(digest, bytes) {
  updateInt(digest, bytes.length);
  digest.update(bytes);
}

function updateInt(digest, value) {
  const bytes = Buffer.alloc(4);
  bytes.writeInt32BE(value, 0);
  digest.update(bytes);
}

function safeToken(value) {
  if (typeof value !== 'string' || value.length === 0) {
    return 'UNAVAILABLE';
  }
  return value.length > 128 ? `${value.slice(0, 127)}` : value;
}

function safeStatus(value) {
  if (typeof value !== 'string' || !/^[A-Z0-9_:-]{1,96}$/.test(value)) {
    return 'UNKNOWN';
  }
  return value;
}

function safeCount(value) {
  return Number.isSafeInteger(value) && value >= 0 ? value : 0;
}

function safeErrorMessage(error) {
  if (!(error instanceof Error)) {
    return 'unknown failure';
  }
  return error.message.length > 240 ? `${error.message.slice(0, 239)}` : error.message;
}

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

import { request as httpRequest } from 'node:http';
import { request as httpsRequest } from 'node:https';
import { createHash } from 'node:crypto';

const defaultBackendBaseUrl = 'http://127.0.0.1:8443';
const defaultIndexId = 'idx-docs-demo';
const defaultQuery = 'rendered';
const defaultExpectedPath = 'guidance-examples/docs/troubleshooting/metadata-is-not-rendered.md';
const defaultSourceKeyPrefix = 'repo-doc:';
const defaultDocumentServerDomain = 'default';
const sourceKeyLookupHashDomainSeparator = 'egothor-kappa-source-key-lookup-hash-v1';
const sourceKeyKindCallerKey = 1;
const sourceKeyCanonicalizationExactUtf8V1 = 1;
const maxResponseBytes = 256 * 1024;
const maxSearchLimit = 10;

main().catch((error) => {
  console.error(`document-server-search-verify failed: ${safeErrorMessage(error)}`);
  process.exitCode = 1;
});

async function main() {
  const options = parseArguments(process.argv.slice(2));
  if (options.help) {
    printUsage();
    return;
  }

  const backendBaseUrl = safeUrl(options.backendBaseUrl ?? process.env.EGOTHOR_BASE_URL ?? defaultBackendBaseUrl);
  const indexId = requireSafeIdentifier(options.indexId ?? process.env.EGOTHOR_DEMO_INDEX_ID ?? defaultIndexId, 'index id');
  const query = requireSafeText(options.query ?? process.env.EGOTHOR_SEARCH_QUERY ?? defaultQuery, 'query', 256);
  const expectedPath = requireExpectedPath(
    options.expectedPath ?? process.env.EGOTHOR_DOCUMENT_SERVER_EXPECTED_PATH ?? defaultExpectedPath);
  const sourceKeyPrefix = requireSourceKeyPrefix(
    options.sourceKeyPrefix ?? process.env.EGOTHOR_DOCUMENT_SOURCE_KEY_PREFIX ?? defaultSourceKeyPrefix);
  const explicitDefaultDomain = options.explicitDefaultDomain === true;
  const callerTokenMode = options.useCallerDocumentServerToken === true;
  const limit = parsePositiveInt(options.limit, maxSearchLimit, 1, maxSearchLimit, 'search limit');
  const backendApiKey = process.env.EGOTHOR_ROOT_API_KEY ?? '';
  if (!backendApiKey) {
    throw new Error('Set EGOTHOR_ROOT_API_KEY through the environment before verification.');
  }
  const payload = {
    query,
    offset: 0,
    limit
  };
  if (explicitDefaultDomain) {
    payload.documentServerDomain = defaultDocumentServerDomain;
  }
  if (callerTokenMode) {
    const documentServerToken = process.env.EGOTHOR_DOCUMENT_SERVER_TOKEN ?? '';
    if (!documentServerToken) {
      throw new Error('Set EGOTHOR_DOCUMENT_SERVER_TOKEN for advanced caller-token verification mode.');
    }
    payload.documentServerToken = documentServerToken;
  }

  const response = await backendJsonRequest(
    backendBaseUrl,
    backendApiKey,
    'POST',
    `/v1/indexes/${encodeURIComponent(indexId)}/search`,
    payload);
  const expectedFingerprint = sourceKeyLookupFingerprint(sourceKeyPrefix + expectedPath, defaultDocumentServerDomain);
  const summary = verifySearchResponse(response, expectedFingerprint);
  const mode = callerTokenMode ? 'advanced-caller-token' : 'backend-held-default-domain';
  console.log(`Verified ${mode} backend search result-card path for ${indexId}; returnedCount=${summary.returnedCount}.`);
  console.log(`expectedSourceKeyFingerprint=${expectedFingerprint}; expectedCardState=${summary.expectedState}; materializedHitCount=${summary.materializedCount}.`);
  console.log(`unavailableFieldCount=${summary.unavailableFieldCount}; noProjectionCount=${summary.noProjectionCount}.`);
}

function parseArguments(argv) {
  const parsed = {
    help: false
  };
  for (let index = 0; index < argv.length; index++) {
    const argument = argv[index];
    switch (argument) {
      case '--help':
        parsed.help = true;
        break;
      case '--backend-base-url':
        index = requireNext(argv, index, argument);
        parsed.backendBaseUrl = argv[index];
        break;
      case '--index-id':
        index = requireNext(argv, index, argument);
        parsed.indexId = argv[index];
        break;
      case '--query':
        index = requireNext(argv, index, argument);
        parsed.query = argv[index];
        break;
      case '--expected-path':
        index = requireNext(argv, index, argument);
        parsed.expectedPath = argv[index];
        break;
      case '--source-key-prefix':
        index = requireNext(argv, index, argument);
        parsed.sourceKeyPrefix = argv[index];
        break;
      case '--explicit-default-domain':
        parsed.explicitDefaultDomain = true;
        break;
      case '--use-caller-document-server-token':
        parsed.useCallerDocumentServerToken = true;
        break;
      case '--limit':
        index = requireNext(argv, index, argument);
        parsed.limit = argv[index];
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
  console.log('Usage: node packaging/deployments/document-server-search-verify.mjs [options]');
  console.log('');
  console.log('Environment:');
  console.log('  EGOTHOR_ROOT_API_KEY                  Required backend API key.');
  console.log('  EGOTHOR_DOCUMENT_SERVER_TOKEN         Advanced caller-token mode only.');
  console.log('  EGOTHOR_BASE_URL                      Backend base URL; default http://127.0.0.1:8443.');
  console.log('  EGOTHOR_DEMO_INDEX_ID                 Target index id; default idx-docs-demo.');
  console.log('  EGOTHOR_SEARCH_QUERY                  Verification query; default rendered.');
  console.log('  EGOTHOR_DOCUMENT_SERVER_EXPECTED_PATH Expected docs-index corpus path.');
  console.log('');
  console.log('Options:');
  console.log('  --backend-base-url <url>              Override EGOTHOR_BASE_URL.');
  console.log('  --index-id <id>                       Override EGOTHOR_DEMO_INDEX_ID.');
  console.log('  --query <text>                        Override EGOTHOR_SEARCH_QUERY.');
  console.log('  --expected-path <path>                Expected repository-relative Markdown corpus path.');
  console.log('  --source-key-prefix <prefix>          Override repo-doc: source-key prefix.');
  console.log('  --explicit-default-domain             Send documentServerDomain=default.');
  console.log('  --use-caller-document-server-token    Advanced compatibility mode; ordinary verification omits it.');
  console.log('  --limit <count>                       Search limit, 1..10.');
}

async function backendJsonRequest(baseUrl, token, method, path, payload) {
  const body = JSON.stringify(payload);
  const response = await httpTransport(baseUrl, method, path, {
    Authorization: `Bearer ${token}`,
    Accept: 'application/json',
    'Content-Type': 'application/json',
    'Content-Length': Buffer.byteLength(body, 'utf8'),
    'X-Request-Id': 'k11m4-document-server-search-verify',
    'X-Correlation-Id': 'k11m4-document-server-search-verify'
  }, body);
  if (response.body.length > 0 && !response.contentType.toLowerCase().includes('application/json')) {
    throw new Error('Backend search returned unsupported content type.');
  }
  if (response.status < 200 || response.status >= 300) {
    throw new Error(`Backend search failed with HTTP ${response.status}.`);
  }
  try {
    return JSON.parse(response.body);
  } catch {
    throw new Error('Backend search returned malformed JSON.');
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
          finishFailure(new Error('Backend search response exceeded the supported bound.'));
          response.destroy(new Error('Backend search response exceeded the supported bound.'));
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
    clientRequest.setTimeout(10_000, () => {
      finishFailure(new Error('Backend search request timed out.'));
      clientRequest.destroy(new Error('Backend search request timed out.'));
    });
    clientRequest.on('error', (error) => {
      finishFailure(error);
    });
    clientRequest.write(body, 'utf8');
    clientRequest.end();
  });
}

function verifySearchResponse(response, expectedFingerprint) {
  if (!response || !Array.isArray(response.hits)) {
    throw new Error('Backend search response did not contain a bounded hits array.');
  }
  const returnedCount = safeCount(response.returnedCount);
  if (returnedCount === undefined || returnedCount !== response.hits.length) {
    throw new Error('Backend search response returned count does not match hit count.');
  }
  if (response.hits.length === 0) {
    throw new Error('Backend search returned no hits for the verification query.');
  }
  let materializedCount = 0;
  let unavailableFieldCount = 0;
  let noProjectionCount = 0;
  let missingCardCount = 0;
  let documentKeyMarkerCount = 0;
  const stateCounts = {};
  const materializedFingerprints = [];
  let expectedState;
  let expectedHitFound = false;
  for (const hit of response.hits) {
    assertNoUnsafeResponseFields(hit);
    if (hit?.documentKeyMarker === 'DOCUMENT_KEY_PRESENT') {
      documentKeyMarkerCount++;
    }
    const card = hit?.documentServerResultCard;
    if (!card || typeof card.state !== 'string') {
      missingCardCount++;
      continue;
    }
    stateCounts[card.state] = (stateCounts[card.state] ?? 0) + 1;
    if (card?.state === 'NOT_REQUESTED') {
      throw new Error(`Backend search returned NOT_REQUESTED document-server result-card state. ${stateSummary(stateCounts, missingCardCount, documentKeyMarkerCount, materializedFingerprints)}.`);
    }
    if (card?.state === 'DENIED' || card?.state === 'UNAVAILABLE' || card?.state === 'UNSUPPORTED') {
      const fingerprint = typeof card.sourceKeyFingerprint === 'string' ? card.sourceKeyFingerprint : '';
      if (fingerprint === expectedFingerprint) {
        throw new Error(`Expected document-server result-card was not materialized; state=${card.state}.`);
      }
    }
    if (card?.state !== 'MATERIALIZED') {
      continue;
    }
    materializedCount++;
    if (typeof card.sourceKeyFingerprint === 'string' && materializedFingerprints.length < maxSearchLimit) {
      materializedFingerprints.push(card.sourceKeyFingerprint);
    }
    if (card.sourceKeyFingerprint === expectedFingerprint) {
      expectedHitFound = true;
      expectedState = card.state;
    }
    const fields = card.resultCard;
    if (fields?.snippetStatus === 'NO_PROJECTION') {
      noProjectionCount++;
    }
    for (const field of [
      fields?.title,
      fields?.url,
      fields?.description,
      fields?.storedAt,
      fields?.contentType,
      fields?.snippetText
    ]) {
      if (field?.status === 'UNAVAILABLE') {
        unavailableFieldCount++;
      }
    }
  }
  if (materializedCount === 0) {
    throw new Error(`Backend search did not return materialized document-server result-card evidence; ${stateSummary(stateCounts, missingCardCount, documentKeyMarkerCount, materializedFingerprints)}.`);
  }
  if (!expectedHitFound) {
    throw new Error(`Backend search did not return the expected docs-index corpus result-card fingerprint. ${stateSummary(stateCounts, missingCardCount, documentKeyMarkerCount, materializedFingerprints)}.`);
  }
  return {
    returnedCount,
    materializedCount,
    unavailableFieldCount,
    noProjectionCount,
    expectedState
  };
}

function stateSummary(stateCounts, missingCardCount, documentKeyMarkerCount, materializedFingerprints) {
  const states = Object.keys(stateCounts)
    .sort()
    .map((state) => `${state}:${stateCounts[state]}`)
    .join(',');
  const fingerprints = materializedFingerprints.length === 0 ? 'none' : materializedFingerprints.join(',');
  return `states=${states || 'none'} missingCardCount=${missingCardCount} documentKeyMarkerCount=${documentKeyMarkerCount} materializedFingerprints=${fingerprints}`;
}

function assertNoUnsafeResponseFields(value) {
  if (Array.isArray(value)) {
    for (const item of value) {
      assertNoUnsafeResponseFields(item);
    }
    return;
  }
  if (typeof value === 'string') {
    if (looksLikeCompactBearerToken(value)) {
      throw new Error('Backend search response exposed token-shaped bearer material.');
    }
    return;
  }
  if (!value || typeof value !== 'object') {
    return;
  }
  for (const [key, nested] of Object.entries(value)) {
    const lower = key.toLowerCase();
    if (key !== 'authorizationReason'
        && (lower.includes('token')
        || lower.includes('credential')
        || lower.includes('authorization')
        || lower.includes('payload')
        || lower.includes('fileentry')
        || lower.includes('storeditemid')
        || lower.includes('barrel')
        || lower.includes('localdocid')
        || lower.includes('filesystem')
        || lower.includes('storagepath')
        || lower.includes('catalogpath')
        || lower.includes('stack'))) {
      throw new Error('Backend search response exposed an unsafe result-card field name.');
    }
    assertNoUnsafeResponseFields(nested);
  }
}

function looksLikeCompactBearerToken(value) {
  if (value.length < 48 || value.length > 4096) {
    return false;
  }
  const parts = value.split('.');
  if (parts.length !== 3) {
    return false;
  }
  for (const part of parts) {
    if (part.length < 8 || !/^[A-Za-z0-9_-]+$/.test(part)) {
      return false;
    }
  }
  return true;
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
    throw new Error('Backend URL must use http or https.');
  }
  return url;
}

function requireSafeIdentifier(value, label) {
  if (typeof value !== 'string' || !/^[A-Za-z0-9_.:-]{3,96}$/.test(value)) {
    throw new Error(`${label} must use 3..96 safe identifier characters.`);
  }
  return value;
}

function requireExpectedPath(value) {
  if (typeof value !== 'string'
      || value.length === 0
      || value.length > 512
      || value.includes('\\')
      || value.includes('\0')
      || value.startsWith('/')
      || value.split('/').includes('..')
      || !value.endsWith('.md')) {
    throw new Error('Expected corpus path must be a bounded repository-relative Markdown path.');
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

function requireSafeText(value, label, maxLength) {
  if (typeof value !== 'string' || value.trim().length === 0 || value.length > maxLength || /[\r\n\t]/.test(value)) {
    throw new Error(`${label} must be bounded single-line text.`);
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

function safeCount(value) {
  return Number.isSafeInteger(value) && value >= 0 ? value : undefined;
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

function safeErrorMessage(error) {
  if (!(error instanceof Error)) {
    return 'unknown failure';
  }
  return error.message.length > 1_200 ? error.message.slice(0, 1_200) : error.message;
}

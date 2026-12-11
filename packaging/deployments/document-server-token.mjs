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

const defaultBaseUrl = 'http://127.0.0.1:8443';
const defaultDomainId = 'default';
const defaultTokenTtlSeconds = 900;
const maxResponseBytes = 256 * 1024;
const indexPermissions = [
  'DOCUMENT_STORE',
  'DOCUMENT_READ_CURRENT',
  'DOCUMENT_INDEX_FROM_SOURCE'
];
const materializationPermissions = [
  'DOCUMENT_MATERIALIZE_RESULT',
  'DOCUMENT_READ_METADATA',
  'DOCUMENT_READ_SNIPPET'
];

const options = parseArguments(process.argv.slice(2));
if (options.help) {
  printUsage();
  process.exit(0);
}

const baseUrl = new URL(options.baseUrl ?? process.env.EGOTHOR_BASE_URL ?? defaultBaseUrl);
const rootApiKey = process.env.EGOTHOR_ROOT_API_KEY ?? '';
const domainId = requireSafeIdentifier(
  options.domainId ?? process.env.EGOTHOR_DOCUMENT_SERVER_DOMAIN_ID ?? defaultDomainId,
  'document-store domain');
const ttlSeconds = parseTtl(
  options.ttlSeconds ?? process.env.EGOTHOR_DOCUMENT_SERVER_TOKEN_TTL_SECONDS ?? `${defaultTokenTtlSeconds}`);
const reason = requireSafeReason(
  options.reason
    ?? process.env.EGOTHOR_DOCUMENT_SERVER_TOKEN_REASON
    ?? 'K11m2 document-server deployment token provisioning');
const requestedPermissions = sortedUnique([
  ...indexPermissions,
  ...(options.includeMaterialization ? materializationPermissions : [])
]);

if (!rootApiKey) {
  throw new Error('Set EGOTHOR_ROOT_API_KEY to the assembled backend root API key through the environment.');
}

const session = await jsonRequest('GET', '/v1/session/current');
const subjectId = requireSubjectId(session);

if (options.ensurePolicy) {
  const policy = await ensurePolicy(subjectId, requestedPermissions);
  console.log(`Document-server policy ready for ${domainId}; grantCount=${policy.grantCount}.`);
} else {
  console.log('Skipping policy update. Use --ensure-policy to merge the current subject grant first.');
}

const token = await issueToken(requestedPermissions);
console.log(`Document-server token issued for ${domainId}; expiresAt=${token.expiresAt}; permissions=${token.permissions.join(',')}.`);
console.log('Keep the token out of committed files, config examples, shell history, logs, and browser storage.');
if (options.printToken) {
  console.log(`DOCUMENT_SERVER_TOKEN=${token.accessToken}`);
} else {
  console.log('Run with --print-token only when operator custody requires displaying the token once.');
}

function parseArguments(argv) {
  const parsed = {
    ensurePolicy: false,
    includeMaterialization: false,
    printToken: false,
    help: false
  };
  for (let index = 0; index < argv.length; index++) {
    const argument = argv[index];
    switch (argument) {
      case '--ensure-policy':
        parsed.ensurePolicy = true;
        break;
      case '--include-materialization':
        parsed.includeMaterialization = true;
        break;
      case '--print-token':
        parsed.printToken = true;
        break;
      case '--help':
        parsed.help = true;
        break;
      case '--base-url':
        index = requireNext(argv, index, argument);
        parsed.baseUrl = argv[index];
        break;
      case '--domain':
        index = requireNext(argv, index, argument);
        parsed.domainId = argv[index];
        break;
      case '--ttl-seconds':
        index = requireNext(argv, index, argument);
        parsed.ttlSeconds = argv[index];
        break;
      case '--reason':
        index = requireNext(argv, index, argument);
        parsed.reason = argv[index];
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
  console.log('Usage: node packaging/deployments/document-server-token.mjs [options]');
  console.log('');
  console.log('Environment:');
  console.log('  EGOTHOR_ROOT_API_KEY                         Required backend API key.');
  console.log('  EGOTHOR_BASE_URL                             Backend base URL; default http://127.0.0.1:8443.');
  console.log('  EGOTHOR_DOCUMENT_SERVER_DOMAIN_ID            Document-store domain; baseline default only.');
  console.log('  EGOTHOR_DOCUMENT_SERVER_TOKEN_TTL_SECONDS    Token TTL, 1..900; default 900.');
  console.log('');
  console.log('Options:');
  console.log('  --ensure-policy              Merge a current-subject document-server domain grant first.');
  console.log('  --include-materialization    Add K11m4 materialization permissions to the token request.');
  console.log('  --print-token                Display the issued token once.');
  console.log('  --base-url <url>             Override EGOTHOR_BASE_URL.');
  console.log('  --domain <id>                Override EGOTHOR_DOCUMENT_SERVER_DOMAIN_ID.');
  console.log('  --ttl-seconds <seconds>      Override EGOTHOR_DOCUMENT_SERVER_TOKEN_TTL_SECONDS.');
  console.log('  --reason <text>              Safe bounded audit reason.');
}

function requireSafeIdentifier(value, label) {
  if (typeof value !== 'string' || !/^[A-Za-z0-9_.:-]{3,64}$/.test(value)) {
    throw new Error(`${label} must be 3..64 safe identifier characters.`);
  }
  if (value !== defaultDomainId) {
    throw new Error(`${label} must be ${defaultDomainId} in the baseline deployment.`);
  }
  return value;
}

function parseTtl(value) {
  if (!/^[0-9]{1,3}$/.test(value)) {
    throw new Error('Token TTL must be an integer from 1 through 900 seconds.');
  }
  const parsed = Number.parseInt(value, 10);
  if (!Number.isSafeInteger(parsed) || parsed < 1 || parsed > 900) {
    throw new Error('Token TTL must be an integer from 1 through 900 seconds.');
  }
  return parsed;
}

function requireSafeReason(value) {
  if (typeof value !== 'string' || value.length === 0 || value.length > 160) {
    throw new Error('Token reason must be 1..160 characters.');
  }
  if (/[\r\n\t]/.test(value)) {
    throw new Error('Token reason must be single-line text.');
  }
  return value;
}

function requireSubjectId(session) {
  const subjectId = session?.subject?.subjectId;
  if (typeof subjectId !== 'string' || subjectId.length === 0 || subjectId.length > 128) {
    throw new Error('Backend current-session response did not contain a safe subject identifier.');
  }
  return subjectId;
}

async function ensurePolicy(subjectId, permissions) {
  const existing = await readPolicy();
  const grantPermissions = sortedUnique([...permissions, 'DOCUMENT_TOKEN_ISSUE']);
  const grants = existing === undefined ? [] : normalizeGrants(existing.grants);
  let updated = false;
  for (const grant of grants) {
    if (grant.principalType === 'SUBJECT' && grant.principalId === subjectId) {
      grant.enabled = true;
      grant.permissions = sortedUnique([...grant.permissions, ...grantPermissions]);
      updated = true;
    }
  }
  if (!updated) {
    grants.push({
      principalType: 'SUBJECT',
      principalId: subjectId,
      enabled: true,
      permissions: grantPermissions
    });
  }
  if (grants.length > 256) {
    throw new Error('Document-server policy grant count would exceed the supported bound.');
  }
  return jsonRequest(
    'POST',
    `/v1/document-server/domains/${encodeURIComponent(domainId)}/permission-policy`,
    {
      domainId,
      enabled: true,
      grants
    });
}

async function readPolicy() {
  const response = await httpJsonRequest(
    'GET',
    `/v1/document-server/domains/${encodeURIComponent(domainId)}/permission-policy`);
  if (response.status === 404) {
    return undefined;
  }
  if (response.status === 422 && errorCode(response.body) === 'DOCUMENT_SERVER_PERMISSION_POLICY_UNAVAILABLE') {
    return undefined;
  }
  return parseSuccessfulJson(response, 'read document-server permission policy');
}

function normalizeGrants(rawGrants) {
  if (!Array.isArray(rawGrants)) {
    throw new Error('Document-server permission policy response did not contain bounded grants.');
  }
  return rawGrants.map((grant) => ({
    principalType: requireGrantField(grant, 'principalType'),
    principalId: requireGrantField(grant, 'principalId'),
    enabled: grant.enabled !== false,
    permissions: sortedUnique(requireStringArray(grant?.permissions, 'grant permissions'))
  }));
}

function requireGrantField(grant, field) {
  const value = grant?.[field];
  if (typeof value !== 'string' || value.length === 0 || value.length > 128) {
    throw new Error(`Document-server policy grant ${field} was not safe.`);
  }
  return value;
}

async function issueToken(permissions) {
  const response = await jsonRequest('POST', '/v1/document-server/tokens', {
    domainIds: [domainId],
    permissions,
    ttlSeconds,
    audience: 'egothor-document-server',
    reason
  });
  if (response.status !== 'SUCCESS'
      || response.tokenType !== 'Bearer'
      || typeof response.accessToken !== 'string'
      || response.accessToken.length === 0
      || !Array.isArray(response.permissions)) {
    throw new Error('Document-server token response did not match the supported shape.');
  }
  return {
    accessToken: response.accessToken,
    expiresAt: requireTokenField(response, 'expiresAt'),
    permissions: requireStringArray(response.permissions, 'token permissions')
  };
}

function requireTokenField(response, field) {
  const value = response?.[field];
  if (typeof value !== 'string' || value.length === 0 || value.length > 128) {
    throw new Error(`Document-server token response field ${field} was not safe.`);
  }
  return value;
}

async function jsonRequest(method, path, payload) {
  const response = await httpJsonRequest(method, path, payload);
  return parseSuccessfulJson(response, `${method} ${path}`);
}

function parseSuccessfulJson(response, label) {
  if (response.status < 200 || response.status >= 300) {
    const code = errorCode(response.body);
    throw new Error(`${label} failed with HTTP ${response.status}${code ? ` (${code})` : ''}`);
  }
  if (response.body.length === 0) {
    return {};
  }
  return JSON.parse(response.body);
}

async function httpJsonRequest(method, path, payload) {
  const body = payload === undefined ? undefined : JSON.stringify(payload);
  const headers = {
    Authorization: `Bearer ${rootApiKey}`
  };
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    headers['Content-Length'] = Buffer.byteLength(body, 'utf8');
  }
  return httpTransport(method, path, headers, body);
}

async function httpTransport(method, path, headers, body) {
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
          finishFailure(new Error('Backend response exceeded the supported bound.'));
          response.destroy(new Error('Backend response exceeded the supported bound.'));
          return;
        }
        chunks.push(chunk);
      });
      response.on('end', () => {
        finishSuccess({
          status: response.statusCode ?? 0,
          body: chunks.join('')
        });
      });
      response.on('error', (error) => {
        finishFailure(error);
      });
    });
    clientRequest.setTimeout(10_000, () => {
      finishFailure(new Error('Backend request timed out.'));
      clientRequest.destroy(new Error('Backend request timed out.'));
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

function requireStringArray(value, label) {
  if (!Array.isArray(value) || value.length === 0 || value.length > 32) {
    throw new Error(`${label} must be a bounded string array.`);
  }
  for (const item of value) {
    if (typeof item !== 'string' || item.length === 0 || item.length > 128) {
      throw new Error(`${label} contained an unsafe value.`);
    }
  }
  return value;
}

function sortedUnique(values) {
  return [...new Set(values)].sort((left, right) => left.localeCompare(right));
}

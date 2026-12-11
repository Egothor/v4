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
import { EventEmitter } from 'node:events';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import type { IncomingMessage, ServerResponse } from 'node:http';
import { join } from 'node:path';
import { after, before, describe, it } from 'node:test';
import { inflateRawSync } from 'node:zlib';
import { SAML, ValidateInResponseTo } from '@node-saml/node-saml';
import { SignedXml } from 'xml-crypto';

import { parseConfig, safeRedirectTarget, type SidecarConfig } from './config.js';
import { handleSidecarRequest } from './server.js';
import {
  createNodeSamlProtocol,
  normalizedEvidence,
  validateAcsDestination,
  type SamlProtocol
} from './saml-protocol.js';
import { BoundedRequestCache, SidecarSessionStore, type NormalizedEvidence } from './store.js';

describe('sidecar configuration validation', () => {
  it('accepts a minimal bounded valid configuration', () => {
    const config = testConfig();

    assert.equal(config.saml.providerId, 'saml');
    assert.equal(config.session.allowedRedirectPrefixes[0], '/saml/session');
  });

  it('rejects missing entity ID, unsafe redirect targets, and invalid bounds', () => {
    assert.throws(() => testConfig({ saml: { spEntityId: '' } }), /spEntityId/);
    assert.throws(() => testConfig({ session: { allowedRedirectPrefixes: ['https://evil.example/rd'] } }), /same-origin/);
    assert.throws(() => testConfig({ session: { maxActiveSessions: 0 } }), /maxActiveSessions/);
  });

  it('bounds redirect targets to configured same-origin prefixes', () => {
    assert.equal(safeRedirectTarget('/saml/session', ['/saml/session']), '/saml/session');
    assert.equal(safeRedirectTarget(undefined, ['/saml/session']), '/saml/session');
    assert.throws(() => safeRedirectTarget('/admin', ['/saml/session']), /not allowed/);
    assert.throws(() => safeRedirectTarget('https://evil.example/saml/session', ['/saml/session']), /same-origin/);
  });
});

describe('bounded request and session stores', () => {
  it('enforces max-size and expiry for request state', async () => {
    let now = 10;
    const cache = new BoundedRequestCache(10, 1, () => now);

    assert.ok(await cache.saveAsync('a', 'created'));
    assert.equal(await cache.saveAsync('b', 'blocked'), null);
    assert.equal(await cache.getAsync('a'), 'created');
    now = 21;
    assert.equal(await cache.getAsync('a'), null);
    assert.ok(await cache.saveAsync('b', 'created'));
  });

  it('returns normalized evidence only for live sidecar sessions', () => {
    let now = 100;
    const store = new SidecarSessionStore(10, 1, () => now);
    const token = store.create(testEvidence());

    assert.equal(store.get(token)?.subjectId, 'saml-user-001');
    assert.throws(() => store.create(testEvidence('saml-user-002')), /capacity/);
    now = 111;
    assert.equal(store.get(token), undefined);
    assert.ok(store.create(testEvidence('saml-user-002')));
  });
});

describe('SAML protocol normalization', () => {
  it('maps only allow-listed profile fields to normalized evidence', () => {
    const evidence = normalizedEvidence(testConfig(), {
      issuer: 'https://idp.example.test/metadata',
      nameID: 'name-id-fallback',
      nameIDFormat: 'urn:oasis:names:tc:SAML:1.1:nameid-format:unspecified',
      uid: 'saml-user-001',
      displayName: 'SAML User',
      mail: 'user@example.test',
      getAssertionXml: () => '<saml:Assertion>raw</saml:Assertion>',
      getSamlResponseXml: () => '<samlp:Response>raw</samlp:Response>'
    });

    assert.equal(evidence.providerId, 'saml');
    assert.equal(evidence.subjectId, 'saml-user-001');
    assert.equal(evidence.displayName, 'SAML User');
    assert.equal(evidence.email, 'user@example.test');
    assert.match(evidence.attributesDigest, /^[0-9a-f]{64}$/);
    assert.notEqual(evidence.attributesDigest.includes('Assertion'), true);
  });

  it('rejects malformed and unsigned SAML responses through node-saml', async () => {
    const saml = new SAML({
      entryPoint: 'https://idp.example.test/sso',
      issuer: 'egothor-saml-sp',
      callbackUrl: 'https://egothor.example.test/saml/acs',
      idpCert: TEST_PUBLIC_KEY,
      idpIssuer: 'https://idp.example.test/metadata',
      audience: 'egothor-saml-sp',
      validateInResponseTo: ValidateInResponseTo.never,
      wantAssertionsSigned: false,
      wantAuthnResponseSigned: false
    });
    const response = Buffer.from(unsignedSamlResponse()).toString('base64');

    await assert.rejects(() => bounded(saml.validatePostResponseAsync({ SAMLResponse: 'not-base64' })));
    await assert.rejects(() => bounded(saml.validatePostResponseAsync({ SAMLResponse: response })), /Invalid signature/);
  });

  it('accepts a deterministic signed SAML response through node-saml', async () => {
    const saml = testSamlValidator();
    const response = Buffer.from(signedSamlResponse()).toString('base64');

    const result = await bounded(saml.validatePostResponseAsync({ SAMLResponse: response }));

    assert.equal(result.loggedOut, false);
    assert.equal(result.profile?.issuer, 'https://idp.example.test/metadata');
    assert.equal(result.profile?.nameID, 'saml-user-001');
    assert.equal(result.profile?.uid, 'saml-user-001');
  });

  it('rejects signed responses with wrong issuer audience destination or expiry', async () => {
    const saml = testSamlValidator();

    const wrongIssuer = await bounded(saml.validatePostResponseAsync({
      SAMLResponse: Buffer.from(signedSamlResponse({ issuer: 'https://other-idp.example.test/metadata' })).toString('base64')
    }));
    assert.throws(() => normalizedEvidence(testConfig(), wrongIssuer.profile!), /issuer/);
    await assert.rejects(
      () => bounded(saml.validatePostResponseAsync({
        SAMLResponse: Buffer.from(signedSamlResponse({ audience: 'other-sp' })).toString('base64')
      })),
      /audience/
    );
    assert.throws(
      () => validateAcsDestination(testConfig(), Buffer.from(signedSamlResponse({
        destination: 'https://egothor.example.test/other/acs'
      })).toString('base64')),
      /destination|recipient/i
    );
    await assert.rejects(
      () => bounded(saml.validatePostResponseAsync({
        SAMLResponse: Buffer.from(signedSamlResponse({
          notBefore: '2026-01-01T00:00:00Z',
          notOnOrAfter: '2026-01-01T00:05:00Z'
        })).toString('base64')
      })),
      /expired|notonorafter/i
    );
  });

  it('rejects normalized profiles without a safe subject', () => {
    assert.throws(() => normalizedEvidence(testConfig(), {
      issuer: 'https://idp.example.test/metadata',
      nameID: '<saml:NameID>raw</saml:NameID>',
      nameIDFormat: 'urn:oasis:names:tc:SAML:1.1:nameid-format:unspecified',
      uid: '<saml:AttributeValue>raw</saml:AttributeValue>'
    }), /normalized subject/);
  });

  it('requires runtime InResponseTo request correlation before creating a sidecar session', async () => {
    const success = runtimeProtocolFixture();
    try {
      const login = await invokeRuntime(success, 'GET', '/saml/login?rd=/saml/session');
      const requestId = requestIdFromLoginRedirect(String(login.headers.location));
      const acs = await invokeRuntime(success, 'POST', '/saml/acs', {
        body: new URLSearchParams({
          SAMLResponse: Buffer.from(signedSamlResponse({ inResponseTo: requestId })).toString('base64'),
          RelayState: '/saml/session'
        }).toString(),
        headers: {
          'content-type': 'application/x-www-form-urlencoded'
        }
      });

      assert.equal(acs.status, 303);
      assert.equal(success.sessions.size(), 1);
    } finally {
      success.cleanup();
    }

    const missing = runtimeProtocolFixture();
    try {
      await invokeRuntime(missing, 'GET', '/saml/login?rd=/saml/session');
      const acs = await invokeRuntime(missing, 'POST', '/saml/acs', {
        body: new URLSearchParams({
          SAMLResponse: Buffer.from(signedSamlResponse()).toString('base64'),
          RelayState: '/saml/session'
        }).toString(),
        headers: {
          'content-type': 'application/x-www-form-urlencoded'
        }
      });

      assertSafeRejectedAcs(acs);
      assert.equal(missing.sessions.size(), 0);
    } finally {
      missing.cleanup();
    }

    const mismatched = runtimeProtocolFixture();
    try {
      await invokeRuntime(mismatched, 'GET', '/saml/login?rd=/saml/session');
      const acs = await invokeRuntime(mismatched, 'POST', '/saml/acs', {
        body: new URLSearchParams({
          SAMLResponse: Buffer.from(signedSamlResponse({ inResponseTo: '_mismatched_request' })).toString('base64'),
          RelayState: '/saml/session'
        }).toString(),
        headers: {
          'content-type': 'application/x-www-form-urlencoded'
        }
      });

      assertSafeRejectedAcs(acs);
      assert.equal(mismatched.sessions.size(), 0);
    } finally {
      mismatched.cleanup();
    }
  });
});

describe('HTTP sidecar runtime', () => {
  it('serves health and SP metadata endpoints', async () => {
    const live = await invoke('GET', '/health/live');
    const ready = await invoke('GET', '/health/ready');
    const metadata = await invoke('GET', '/saml/metadata');

    assert.equal(live.status, 200);
    assert.equal(ready.status, 200);
    assert.equal(metadata.status, 200);
    assert.match(metadata.body, /EntityDescriptor/);
  });

  it('starts SP-initiated login with a bounded RelayState target', async () => {
    const response = await invoke('GET', '/saml/login?rd=/saml/session');

    assert.equal(response.status, 303);
    assert.equal(response.headers.location, 'https://idp.example.test/sso?RelayState=%2Fsaml%2Fsession');
  });

  it('rejects unauthenticated auth_request checks without raw detail', async () => {
    const response = await invoke('GET', '/saml/auth');

    assert.equal(response.status, 401);
    assert.equal(response.body.includes('Assertion'), false);
    assert.equal(response.body.includes('SAMLResponse'), false);
  });

  it('accepts ACS success into a sidecar cookie and emits only normalized headers', async () => {
    const acs = await invoke('POST', '/saml/acs', {
      body: new URLSearchParams({
        SAMLResponse: 'deterministic-success',
        RelayState: '/saml/session'
      }).toString(),
      headers: {
        'content-type': 'application/x-www-form-urlencoded'
      }
    });
    const cookieHeader = acs.headers['set-cookie'];
    const cookie = Array.isArray(cookieHeader) ? cookieHeader[0] : cookieHeader;
    assert.equal(acs.status, 303);
    assert.equal(acs.headers.location, '/saml/session');
    assert.ok(cookie);

    const auth = await invoke('GET', '/saml/auth', {
      headers: {
        cookie
      }
    });
    assert.equal(auth.status, 204);
    assert.equal(auth.headers['x-saml-provider-id'], 'saml');
    assert.equal(auth.headers['x-saml-subject'], 'saml-user-001');
    assert.equal(auth.headers['x-saml-issuer'], 'https://idp.example.test/metadata');
    assert.equal(auth.headers['x-saml-audience'], 'egothor-saml-sp');
    assert.match(String(auth.headers['x-saml-attributes-sha256']), /^[0-9a-f]{64}$/);
    assert.equal(JSON.stringify(auth.headers).includes('Assertion'), false);
    assert.equal(JSON.stringify(auth.headers).includes('SAMLResponse'), false);
  });
});

describe('I17 customer authentication setup static validation', () => {
  it('keeps the customer setup hub and examples aligned on committed login paths', () => {
    const hub = readRepoFile('docs/integrations/identity-boundaries.md');
    const oidcReadme = readRepoFile('packaging/reverse-proxy/nginx/oauth2-proxy/README.md');
    const oidcNginx = readRepoFile('packaging/reverse-proxy/nginx/oauth2-proxy/nginx.conf');
    const samlReadme = readRepoFile('packaging/reverse-proxy/nginx/saml/README.md');
    const samlNginx = readRepoFile('packaging/reverse-proxy/nginx/saml/nginx.conf');
    const sidecarReadme = readRepoFile('egothor-saml-sidecar/README.md');
    const sidecarIndex = readRepoFile('egothor-saml-sidecar/src/index.ts');
    const requiredPaths = [
      '/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session',
      '/oauth2/google/start?rd=/oidc/google/session',
      '/oauth2/generic-oidc/start?rd=/oidc/generic-oidc/session',
      '/saml/login?rd=/saml/session',
      '/saml/acs',
      '/saml/metadata',
      '/saml/auth',
      '/saml/session'
    ];

    for (const path of requiredPaths) {
      assert.ok(hub.includes(path), 'missing setup hub path ' + path);
    }
    assert.ok(oidcReadme.includes('/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session'));
    assert.ok(oidcReadme.includes('/oauth2/google/start?rd=/oidc/google/session'));
    assert.ok(oidcReadme.includes('/oauth2/generic-oidc/start?rd=/oidc/generic-oidc/session'));
    assert.ok(oidcNginx.includes('location = /oidc/microsoft-entra/session'));
    assert.ok(oidcNginx.includes('auth_request /oauth2/microsoft-entra/auth'));
    assert.ok(oidcNginx.includes('location = /oidc/google/session'));
    assert.ok(oidcNginx.includes('auth_request /oauth2/google/auth'));
    assert.ok(oidcNginx.includes('location = /oidc/generic-oidc/session'));
    assert.ok(oidcNginx.includes('auth_request /oauth2/generic-oidc/auth'));
    assert.ok(samlReadme.includes('/saml/login?rd=/saml/session'));
    assert.ok(samlNginx.includes('location = /saml/session'));
    assert.ok(samlNginx.includes('auth_request /saml/auth'));
    assert.ok(hub.includes('./examples/saml-sidecar.example.json'));
    assert.ok(sidecarReadme.includes('./examples/saml-sidecar.example.json'));
    assert.ok(sidecarIndex.includes("join(process.cwd(), 'examples', 'saml-sidecar.example.json')"));
  });

  it('does not include obvious real secret material in I17 docs or examples', () => {
    for (const path of I17_STATIC_FILES) {
      const content = readRepoFile(path);
      assertNoMatch(path, content, /-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----/i);
      assertNoMatch(path, content, /-----BEGIN CERTIFICATE-----/i);
      assertNoMatch(path, content, /\bBearer\s+[A-Za-z0-9._~+/=-]{16,}/i);
      assertNoMatch(path, content, /\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b/);
      assertNoMatch(path, content, /\b[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}\b/i);
      assertNoMatch(path, content, /client-secret-(?!placeholder\b)[A-Za-z0-9_-]{8,}/i);
      assertNoMatch(path, content, /password\s*[:=]\s*["'][^"']+["']/i);
    }
    for (const path of OIDC_CFG_FILES) {
      const content = readRepoFile(path);
      for (const line of content.split('\n')) {
        if (line.trim().startsWith('client_secret') || line.trim().startsWith('cookie_secret')) {
          assert.match(line, /CHANGE_ME|placeholder|\$\{|SECRET/i, path + ' has non-placeholder secret line: ' + line);
        }
      }
    }
  });

  it('keeps forbidden proxy families and protocol ownership claims out of examples', () => {
    for (const path of I17_CONFIG_FILES) {
      const content = readRepoFile(path);
      assertNoMatch(path, content, /nginx\s*plus|nginx\+|httpd|apache/i);
    }
    const combinedDocs = I17_STATIC_FILES.map(readRepoFile).join('\n');
    assertNoMatch('I17 docs', combinedDocs, /\b(?:implements|adds|provides|exposes)\s+(?:a\s+)?backend-owned OIDC callback/i);
    assertNoMatch('I17 docs', combinedDocs, /\b(?:implements|adds|provides|exposes)\s+(?:a\s+)?backend-owned SAML ACS/i);
    assertNoMatch('I17 docs', combinedDocs, /frontend parses? (?:SAMLResponse|RelayState|assertions?|tokens?)/i);
    assertNoMatch('I17 docs', combinedDocs, /\b(?:is|are)\s+(?:production\s+ready|release\s+ready|certified|FIPS\s+validated|compliant)\b/i);
  });
});

interface HttpResponse {
  readonly status: number;
  readonly headers: Record<string, string | string[] | undefined>;
  readonly body: string;
}

function bounded<T>(promise: Promise<T>): Promise<T> {
  return Promise.race([
    promise,
    new Promise<T>((_, reject) => {
      setTimeout(() => reject(new Error('Timed out waiting for SAML validation.')), 1000);
    })
  ]);
}

const I17_STATIC_FILES = [
  'docs/integrations/identity-boundaries.md',
  'docs/search-server/authentication-http-api.md',
  'docs/search-server/external-provider-acceptance.md',
  'docs/search-server/deployment-architecture.md',
  'docs/search-server/external-enrollment-api.md',
  'packaging/reverse-proxy/nginx/oauth2-proxy/README.md',
  'packaging/reverse-proxy/nginx/oauth2-proxy/nginx.conf',
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-entra.example.cfg',
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-google.example.cfg',
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-generic-oidc.example.cfg',
  'packaging/reverse-proxy/nginx/saml/README.md',
  'packaging/reverse-proxy/nginx/saml/nginx.conf',
  'packaging/reverse-proxy/nginx/saml/saml-sidecar.example.json',
  'packaging/reverse-proxy/nginx/saml/docker-compose.example.yml',
  'egothor-saml-sidecar/README.md',
  'egothor-saml-sidecar/examples/saml-sidecar.example.json'
];

const I17_CONFIG_FILES = [
  'packaging/reverse-proxy/nginx/oauth2-proxy/nginx.conf',
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-entra.example.cfg',
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-google.example.cfg',
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-generic-oidc.example.cfg',
  'packaging/reverse-proxy/nginx/saml/nginx.conf',
  'packaging/reverse-proxy/nginx/saml/saml-sidecar.example.json',
  'packaging/reverse-proxy/nginx/saml/docker-compose.example.yml'
];

const OIDC_CFG_FILES = [
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-entra.example.cfg',
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-google.example.cfg',
  'packaging/reverse-proxy/nginx/oauth2-proxy/oauth2-proxy-generic-oidc.example.cfg'
];

function readRepoFile(path: string): string {
  return readFileSync(join(process.cwd(), '..', path), 'utf8');
}

function assertNoMatch(label: string, content: string, pattern: RegExp): void {
  assert.equal(pattern.test(content), false, label + ' matched forbidden pattern ' + pattern.source);
}

async function invoke(
  method: string,
  url: string,
  options: { readonly body?: string; readonly headers?: Record<string, string> } = {}
): Promise<HttpResponse> {
  const request = new FakeRequest(method, url, options.headers ?? {}, options.body ?? '');
  const response = new FakeResponse();
  await handleSidecarRequest(
    testConfig(),
    fakeProtocol(),
    sharedSessions,
    request as unknown as IncomingMessage,
    response as unknown as ServerResponse
  );
  return {
    status: response.status,
    headers: response.headers,
    body: response.body
  };
}

const sharedSessions = new SidecarSessionStore(3600 * 1000, 128);

interface RuntimeFixture {
  readonly config: SidecarConfig;
  readonly protocol: SamlProtocol;
  readonly sessions: SidecarSessionStore;
  cleanup(): void;
}

function runtimeProtocolFixture(): RuntimeFixture {
  const tempDirectory = mkdtempSync(join(process.cwd(), '.tmp-egothor-saml-sidecar-'));
  const certificatePath = join(tempDirectory, 'idp.crt');
  writeFileSync(certificatePath, TEST_SIGNING_PUBLIC_KEY, 'utf8');
  const config = testConfig({
    saml: {
      idpCertificatePath: certificatePath
    }
  });
  const cache = new BoundedRequestCache(config.session.requestTtlSeconds * 1000, config.session.maxActiveRequests);
  return {
    config,
    protocol: createNodeSamlProtocol(config, cache),
    sessions: new SidecarSessionStore(config.session.sessionTtlSeconds * 1000, config.session.maxActiveSessions),
    cleanup: () => {
      rmSync(tempDirectory, { recursive: true, force: true });
    }
  };
}

async function invokeRuntime(
  fixture: RuntimeFixture,
  method: string,
  url: string,
  options: { readonly body?: string; readonly headers?: Record<string, string> } = {}
): Promise<HttpResponse> {
  const request = new FakeRequest(method, url, options.headers ?? {}, options.body ?? '');
  const response = new FakeResponse();
  await handleSidecarRequest(
    fixture.config,
    fixture.protocol,
    fixture.sessions,
    request as unknown as IncomingMessage,
    response as unknown as ServerResponse
  ).catch(() => {
    response.writeHead(500, { 'content-type': 'text/plain; charset=utf-8' });
    response.end('Sidecar request failed.');
  });
  return {
    status: response.status,
    headers: response.headers,
    body: response.body
  };
}

function requestIdFromLoginRedirect(location: string): string {
  const redirect = new URL(location);
  const samlRequest = redirect.searchParams.get('SAMLRequest');
  assert.ok(samlRequest);
  const xml = inflateRawSync(Buffer.from(samlRequest, 'base64')).toString('utf8');
  const match = /\bID="([^"]+)"/.exec(xml);
  assert.ok(match);
  return match[1];
}

function assertSafeRejectedAcs(response: HttpResponse): void {
  assert.notEqual(response.status, 303);
  assert.equal(response.body.includes('Assertion'), false);
  assert.equal(response.body.includes('SAMLResponse'), false);
  assert.equal(response.body.includes('PRIVATE KEY'), false);
  assert.equal(response.body.includes('CERTIFICATE'), false);
  assert.equal(response.body.includes('saml-user-001'), false);
  assert.equal(response.body.includes('https://idp.example.test'), false);
  assert.equal(response.body.includes('egothor-saml-sp'), false);
  assert.equal(response.body.includes('Error:'), false);
}

class FakeRequest extends EventEmitter {
  public readonly method: string;
  public readonly url: string;
  public readonly headers: Record<string, string>;
  private readonly body: string;

  public constructor(method: string, url: string, headers: Record<string, string>, body: string) {
    super();
    this.method = method;
    this.url = url;
    this.headers = headers;
    this.body = body;
  }

  public setEncoding(_encoding: string): void {
    queueMicrotask(() => {
      if (this.body.length > 0) {
        this.emit('data', this.body);
      }
      this.emit('end');
    });
  }

  public destroy(): this {
    this.emit('end');
    return this;
  }
}

class FakeResponse {
  public status = 200;
  public headers: Record<string, string | string[] | undefined> = {};
  public body = '';
  public headersSent = false;

  public writeHead(status: number, headers: Record<string, string | string[]> = {}): this {
    this.status = status;
    this.headers = { ...this.headers, ...lowerHeaders(headers) };
    this.headersSent = true;
    return this;
  }

  public end(chunk?: string): this {
    if (chunk !== undefined) {
      this.body += chunk;
    }
    return this;
  }
}

function lowerHeaders(headers: Record<string, string | string[]>): Record<string, string | string[]> {
  const lowered: Record<string, string | string[]> = {};
  for (const [key, value] of Object.entries(headers)) {
    lowered[key.toLowerCase()] = value;
  }
  return lowered;
}

function testConfig(overrides: Record<string, Record<string, unknown>> = {}): SidecarConfig {
  return parseConfig({
    server: {
      host: '127.0.0.1',
      port: 8081,
      publicBaseUrl: 'https://egothor.example.test',
      ...overrides.server
    },
    session: {
      cookieName: '__Host-egothor_saml_sidecar',
      cookieSecure: true,
      cookieHttpOnly: true,
      cookieSameSite: 'lax',
      sessionTtlSeconds: 3600,
      requestTtlSeconds: 300,
      maxActiveSessions: 128,
      maxActiveRequests: 64,
      allowedRedirectPrefixes: ['/saml/session'],
      ...overrides.session
    },
    saml: {
      providerId: 'saml',
      spEntityId: 'egothor-saml-sp',
      acsUrl: 'https://egothor.example.test/saml/acs',
      idpEntryPoint: 'https://idp.example.test/sso',
      idpIssuer: 'https://idp.example.test/metadata',
      idpCertificatePath: '/run/secrets/idp.crt',
      acceptedClockSkewSeconds: 120,
      subjectAttributeName: 'uid',
      displayNameAttributeName: 'displayName',
      emailAttributeName: 'mail',
      ...overrides.saml
    }
  });
}

function testEvidence(subjectId = 'saml-user-001'): NormalizedEvidence {
  return {
    providerId: 'saml',
    subjectId,
    issuer: 'https://idp.example.test/metadata',
    audience: 'egothor-saml-sp',
    attributesDigest: 'a'.repeat(64)
  };
}

function fakeProtocol(): SamlProtocol {
  return {
    metadata: () => '<EntityDescriptor entityID="egothor-saml-sp"></EntityDescriptor>',
    loginUrl: async (relayState: string) => 'https://idp.example.test/sso?RelayState=' + encodeURIComponent(relayState),
    validateAcs: async (samlResponse: string) => {
      if (samlResponse !== 'deterministic-success') {
        throw new Error('invalid SAML fixture');
      }
      return testEvidence();
    }
  };
}

function unsignedSamlResponse(): string {
  return [
    '<samlp:Response xmlns:samlp="urn:oasis:names:tc:SAML:2.0:protocol"',
    ' xmlns:saml="urn:oasis:names:tc:SAML:2.0:assertion"',
    ' ID="_response" Version="2.0" IssueInstant="2026-01-01T00:00:00Z"',
    ' Destination="https://egothor.example.test/saml/acs">',
    '<saml:Issuer>https://idp.example.test/metadata</saml:Issuer>',
    '<samlp:Status><samlp:StatusCode Value="urn:oasis:names:tc:SAML:2.0:status:Success"/></samlp:Status>',
    '<saml:Assertion ID="_assertion" Version="2.0" IssueInstant="2026-01-01T00:00:00Z">',
    '<saml:Issuer>https://idp.example.test/metadata</saml:Issuer>',
    '<saml:Subject><saml:NameID>saml-user-001</saml:NameID>',
    '<saml:SubjectConfirmation Method="urn:oasis:names:tc:SAML:2.0:cm:bearer">',
    '<saml:SubjectConfirmationData Recipient="https://egothor.example.test/saml/acs"',
    ' NotOnOrAfter="2026-01-01T00:05:00Z"/></saml:SubjectConfirmation></saml:Subject>',
    '<saml:Conditions NotBefore="2025-12-31T23:59:00Z" NotOnOrAfter="2026-01-01T00:05:00Z">',
    '<saml:AudienceRestriction><saml:Audience>egothor-saml-sp</saml:Audience></saml:AudienceRestriction>',
    '</saml:Conditions></saml:Assertion></samlp:Response>'
  ].join('');
}

interface SignedResponseOptions {
  readonly issuer?: string;
  readonly destination?: string;
  readonly audience?: string;
  readonly subject?: string;
  readonly notBefore?: string;
  readonly notOnOrAfter?: string;
  readonly inResponseTo?: string;
  readonly subjectInResponseTo?: string;
}

function testSamlValidator(): SAML {
  return new SAML({
    entryPoint: 'https://idp.example.test/sso',
    issuer: 'egothor-saml-sp',
    callbackUrl: 'https://egothor.example.test/saml/acs',
    idpCert: TEST_SIGNING_PUBLIC_KEY,
    idpIssuer: 'https://idp.example.test/metadata',
    audience: 'egothor-saml-sp',
    validateInResponseTo: ValidateInResponseTo.never,
    wantAssertionsSigned: false,
    wantAuthnResponseSigned: false,
    acceptedClockSkewMs: 120000
  });
}

function signedSamlResponse(options: SignedResponseOptions = {}): string {
  const issuer = options.issuer ?? 'https://idp.example.test/metadata';
  const destination = options.destination ?? 'https://egothor.example.test/saml/acs';
  const audience = options.audience ?? 'egothor-saml-sp';
  const subject = options.subject ?? 'saml-user-001';
  const notBefore = options.notBefore ?? '2026-01-01T00:00:00Z';
  const notOnOrAfter = options.notOnOrAfter ?? '2099-01-01T00:05:00Z';
  const responseInResponseTo = options.inResponseTo === undefined ? '' : ' InResponseTo="' + options.inResponseTo + '"';
  const subjectInResponseTo = options.subjectInResponseTo ?? options.inResponseTo;
  const subjectInResponseToAttribute = subjectInResponseTo === undefined
    ? ''
    : ' InResponseTo="' + subjectInResponseTo + '"';
  const xml = [
    '<samlp:Response xmlns:samlp="urn:oasis:names:tc:SAML:2.0:protocol"',
    ' xmlns:saml="urn:oasis:names:tc:SAML:2.0:assertion"',
    ' ID="_signed_response" Version="2.0" IssueInstant="2026-01-01T00:00:00Z"',
    ' Destination="' + destination + '"' + responseInResponseTo + '>',
    '<saml:Issuer>' + issuer + '</saml:Issuer>',
    '<samlp:Status><samlp:StatusCode Value="urn:oasis:names:tc:SAML:2.0:status:Success"/></samlp:Status>',
    '<saml:Assertion ID="_signed_assertion" Version="2.0" IssueInstant="2026-01-01T00:00:00Z">',
    '<saml:Issuer>' + issuer + '</saml:Issuer>',
    '<saml:Subject><saml:NameID>' + subject + '</saml:NameID>',
    '<saml:SubjectConfirmation Method="urn:oasis:names:tc:SAML:2.0:cm:bearer">',
    '<saml:SubjectConfirmationData Recipient="' + destination + '"',
    ' NotOnOrAfter="' + notOnOrAfter + '"' + subjectInResponseToAttribute,
    '/></saml:SubjectConfirmation></saml:Subject>',
    '<saml:Conditions NotBefore="' + notBefore + '" NotOnOrAfter="' + notOnOrAfter + '">',
    '<saml:AudienceRestriction><saml:Audience>' + audience + '</saml:Audience></saml:AudienceRestriction>',
    '</saml:Conditions>',
    '<saml:AttributeStatement>',
    '<saml:Attribute Name="uid"><saml:AttributeValue>' + subject + '</saml:AttributeValue></saml:Attribute>',
    '</saml:AttributeStatement>',
    '</saml:Assertion></samlp:Response>'
  ].join('');
  const signature = new SignedXml({
    privateKey: TEST_SIGNING_PRIVATE_KEY,
    publicCert: TEST_SIGNING_PUBLIC_KEY,
    signatureAlgorithm: 'http://www.w3.org/2001/04/xmldsig-more#rsa-sha256',
    canonicalizationAlgorithm: 'http://www.w3.org/2001/10/xml-exc-c14n#'
  });
  signature.addReference({
    xpath: "//*[local-name(.)='Response']",
    transforms: [
      'http://www.w3.org/2000/09/xmldsig#enveloped-signature',
      'http://www.w3.org/2001/10/xml-exc-c14n#'
    ],
    digestAlgorithm: 'http://www.w3.org/2001/04/xmlenc#sha256'
  });
  signature.computeSignature(xml, {
    location: {
      reference: "/*[local-name(.)='Response']/*[local-name(.)='Issuer']",
      action: 'after'
    }
  });
  return signature.getSignedXml();
}

const TEST_PUBLIC_KEY = `-----BEGIN PUBLIC KEY-----
MFwwDQYJKoZIhvcNAQEBBQADSwAwSAJBAK46Z3N0pX8C8F3IVb09A27C4+nA0/VY
E1zZ8Vp87FFH4eyPVrY90M2SgzLy4VaPAdyQ6YPBWfKcg2Q6Qv9f0uUCAwEAAQ==
-----END PUBLIC KEY-----`;

// Test-only deterministic signing key. It is not a deployment credential.
const TEST_SIGNING_PRIVATE_KEY = `-----BEGIN PRIVATE KEY-----
MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQDeGvJPho4f1mhr
kn3x/lXg8o5oXSYsPU7QJg6iW7ucJMvgi6W12wkNKWnu+s9ADFwp4QQXsvfUW/bK
X5W7+tW6mDRsWXfiHBH+pmj7lVgU3/DWLXHGU2PW46zJKPwl1owDO9KLunFC0oEA
CJ6/U2FoCz6xbPrxJDDs7GZmU0AQBhluL525C/Ot3bQD4UsndFFGmqt7/eBtCa9q
IX4e0LDh5weGFgWc8VyxhLcTIcKGi+a036Xa562eSQO0KuyC18ftY72pVfkzPWNm
d4KnSeTxQQyr8lYyZNv9JxCbZzx72y8qO/oMHfJXCzeo4mvpJbwoES4cD3a2Wvbu
Oj98qsMfAgMBAAECggEAGDCJHsjXJnfcjDK6jXuXcNYZ/8XSstNuh6miww4ImHtC
ynmLGmD4/bpP85t/V54WVOf74R+NxvlzycYFRyGM24iuKkrIOBO55f52b/LA/W0H
ttvg3f/BCkC7qyD6l/MORrU3kMjv2EjtjHUOjQ87YZsv6x+lE6mkZnliDFeZd4/D
05o4dBapBJAsLuMQX1M62ZbpyuMbSbe7QOzcxcRkvnFextVxd0JIEfqxclVSwjpd
q8cd0l39JhzPYNzNCMvdwQNHcP3Ndgi6QpouphbVla3MpxMsV49sXVnoMiBLMjds
hPRZ/+3h6iQB+avRZH3cYOrHWOzAm+VLbEmu5yYT4QKBgQD6iMgGzibGzbWsdCCB
eFtUpKyaxfJMOgexiyaXgBDx8SQeAERW5XTR9yLX/oahiQ4TRIwRvBwIIFUeIrxj
XT/NVWAA8VqNE38yK2ccXtT3kvrGDmM1G8RCmtVmXtYCrdVkyyALPQlSC1/WIOsm
ZVNX36EOH9vwwls04+z3B9lh8QKBgQDi82QGWrKWn+nVvc7l1jrTgCogkjHaifVY
DPTKYgWVKZGyMq+D6lFY7LX8Z/FrWD15UGzd1/RxiteRoRxbux9y/RJwHGwY6Jwr
NJGCJCeo1W6Eg0mYCrE+Y1NRsa0kVqyKk316bOhNIiCcbDmV6mCzcoPjvaWzn4zF
myAPoGhmDwKBgQDKgTcVcRqcxPfc/jysCgngn/64V9nizWEcnDpEaQrJVT35VgPn
LS9A6/7pEd3mwe5zmouRZjhORTwn0LHvqxcANMsV2AB2WdUNS1Hb97cyqkYzQrvj
2J7Jq3dkeLGJltMO1rT/AIYBIBqF7TPFZE96jtMSpKPVtnOci8MlZd3LMQKBgAQv
y0OWvr6qmoy34K46woEOVzicmdDXRLBoJMfrAQFcb/SinLxJQVDrpPvQCxMY4KFx
S2DYUAkcL5ffKf/DNvRPGNz6mT/oYqElah3FfvnNXimRpnTolZZ6DJpwNap68tnn
mKP+iFaL76ATGwjZ9wi4bxhvcjQbGGS41OGU6vgfAoGAPMHrCmhgRv1kV+KUWS25
+Q+WIG347CAnlkMApItDepMt6fJPKl1feWTh7hSS7Qe4Nrcr+B9jF7VygC+3A732
Mhwq1HPb3WHWYZwgHy8Jf16rKlpnDMkIQZYaTuTzPJf5kSAfV2y9p7saD9I5QDQr
/l6e5t3qXDanHWRyrt1H+xo=
-----END PRIVATE KEY-----`;

const TEST_SIGNING_PUBLIC_KEY = `-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA3hryT4aOH9Zoa5J98f5V
4PKOaF0mLD1O0CYOolu7nCTL4IultdsJDSlp7vrPQAxcKeEEF7L31Fv2yl+Vu/rV
upg0bFl34hwR/qZo+5VYFN/w1i1xxlNj1uOsySj8JdaMAzvSi7pxQtKBAAiev1Nh
aAs+sWz68SQw7OxmZlNAEAYZbi+duQvzrd20A+FLJ3RRRpqre/3gbQmvaiF+HtCw
4ecHhhYFnPFcsYS3EyHChovmtN+l2uetnkkDtCrsgtfH7WO9qVX5Mz1jZneCp0nk
8UEMq/JWMmTb/ScQm2c8e9svKjv6DB3yVws3qOJr6SW8KBEuHA92tlr27jo/fKrD
HwIDAQAB
-----END PUBLIC KEY-----`;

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

import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import { URL } from 'node:url';

import { safeRedirectTarget, type SidecarConfig } from './config.js';
import type { SamlProtocol } from './saml-protocol.js';
import { SidecarSessionStore } from './store.js';

const FORM_LIMIT = 128 * 1024;

export interface SidecarApplication {
  readonly server: Server;
  readonly sessions: SidecarSessionStore;
}

export function createSidecarApplication(config: SidecarConfig, saml: SamlProtocol): SidecarApplication {
  const sessions = new SidecarSessionStore(
    config.session.sessionTtlSeconds * 1000,
    config.session.maxActiveSessions
  );
  const server = createServer((request, response) => {
    handleSidecarRequest(config, saml, sessions, request, response).catch(() => {
      safeText(response, 500, 'Sidecar request failed.');
    });
  });
  return { server, sessions };
}

export async function handleSidecarRequest(
  config: SidecarConfig,
  saml: SamlProtocol,
  sessions: SidecarSessionStore,
  request: IncomingMessage,
  response: ServerResponse
): Promise<void> {
  const url = new URL(request.url ?? '/', config.server.publicBaseUrl);
  if (request.method === 'GET' && url.pathname === '/health/live') {
    safeJson(response, 200, { state: 'LIVE' });
    return;
  }
  if (request.method === 'GET' && url.pathname === '/health/ready') {
    safeJson(response, 200, { state: 'READY' });
    return;
  }
  if (request.method === 'GET' && url.pathname === '/saml/metadata') {
    response.writeHead(200, { 'content-type': 'application/samlmetadata+xml; charset=utf-8' });
    response.end(saml.metadata());
    return;
  }
  if (request.method === 'GET' && url.pathname === '/saml/login') {
    const rd = safeRedirectTarget(url.searchParams.get('rd') ?? undefined, config.session.allowedRedirectPrefixes);
    const location = await saml.loginUrl(rd);
    response.writeHead(303, { location });
    response.end();
    return;
  }
  if (request.method === 'POST' && url.pathname === '/saml/acs') {
    const form = new URLSearchParams(await readBody(request));
    const samlResponse = form.get('SAMLResponse');
    const relayState = safeRedirectTarget(form.get('RelayState') ?? undefined, config.session.allowedRedirectPrefixes);
    if (samlResponse === null || samlResponse.length > FORM_LIMIT) {
      safeText(response, 400, 'SAML response is invalid.');
      return;
    }
    const evidence = await saml.validateAcs(samlResponse);
    const token = sessions.create(evidence);
    response.writeHead(303, {
      location: relayState,
      'set-cookie': sessionCookie(config, token)
    });
    response.end();
    return;
  }
  if (request.method === 'GET' && url.pathname === '/saml/auth') {
    const evidence = sessions.get(cookieValue(request, config.session.cookieName));
    if (evidence === undefined) {
      safeText(response, 401, 'SAML session is not authenticated.');
      return;
    }
    response.writeHead(204, {
      'x-saml-provider-id': evidence.providerId,
      'x-saml-subject': evidence.subjectId,
      'x-saml-issuer': evidence.issuer,
      'x-saml-audience': evidence.audience,
      'x-saml-attributes-sha256': evidence.attributesDigest
    });
    response.end();
    return;
  }
  safeText(response, 404, 'Route not found.');
}

function safeJson(response: ServerResponse, status: number, payload: Record<string, string>): void {
  response.writeHead(status, { 'content-type': 'application/json; charset=utf-8' });
  response.end(JSON.stringify(payload));
}

function safeText(response: ServerResponse, status: number, text: string): void {
  if (response.headersSent) {
    response.end();
    return;
  }
  response.writeHead(status, { 'content-type': 'text/plain; charset=utf-8' });
  response.end(text);
}

function readBody(request: IncomingMessage): Promise<string> {
  return new Promise((resolve, reject) => {
    let body = '';
    request.setEncoding('utf8');
    request.on('data', (chunk: string) => {
      body += chunk;
      if (body.length > FORM_LIMIT) {
        reject(new Error('Request body too large.'));
        request.destroy();
      }
    });
    request.on('end', () => resolve(body));
    request.on('error', reject);
  });
}

function sessionCookie(config: SidecarConfig, token: string): string {
  const parts = [
    config.session.cookieName + '=' + token,
    'Path=/saml',
    'HttpOnly',
    'SameSite=' + cookieSameSite(config.session.cookieSameSite),
    'Max-Age=' + config.session.sessionTtlSeconds
  ];
  if (config.session.cookieSecure) {
    parts.push('Secure');
  }
  return parts.join('; ');
}

function cookieSameSite(value: string): string {
  return value === 'none' ? 'None' : value === 'strict' ? 'Strict' : 'Lax';
}

function cookieValue(request: IncomingMessage, name: string): string | undefined {
  const header = request.headers.cookie;
  if (header === undefined) {
    return undefined;
  }
  for (const part of header.split(';')) {
    const [candidateName, ...candidateValue] = part.trim().split('=');
    if (candidateName === name) {
      return candidateValue.join('=');
    }
  }
  return undefined;
}

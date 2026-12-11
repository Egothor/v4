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

import { readFileSync } from 'node:fs';

export interface SidecarServerConfig {
  readonly host: string;
  readonly port: number;
  readonly publicBaseUrl: string;
}

export interface SidecarSessionConfig {
  readonly cookieName: string;
  readonly cookieSecure: boolean;
  readonly cookieHttpOnly: boolean;
  readonly cookieSameSite: 'lax' | 'strict' | 'none';
  readonly sessionTtlSeconds: number;
  readonly requestTtlSeconds: number;
  readonly maxActiveSessions: number;
  readonly maxActiveRequests: number;
  readonly allowedRedirectPrefixes: readonly string[];
}

export interface SidecarSamlConfig {
  readonly providerId: string;
  readonly spEntityId: string;
  readonly acsUrl: string;
  readonly idpEntryPoint: string;
  readonly idpIssuer: string;
  readonly idpCertificatePath: string;
  readonly spCertificatePath?: string;
  readonly spPrivateKeyPath?: string;
  readonly acceptedClockSkewSeconds: number;
  readonly subjectAttributeName?: string;
  readonly displayNameAttributeName?: string;
  readonly emailAttributeName?: string;
}

export interface SidecarConfig {
  readonly server: SidecarServerConfig;
  readonly session: SidecarSessionConfig;
  readonly saml: SidecarSamlConfig;
}

export function loadConfig(path: string): SidecarConfig {
  const text = readFileSync(path, 'utf8');
  return parseConfig(JSON.parse(text));
}

export function parseConfig(value: unknown): SidecarConfig {
  const root = record(value, 'configuration');
  const server = record(root.server, 'server');
  const session = record(root.session, 'session');
  const saml = record(root.saml, 'saml');
  const parsed: SidecarConfig = {
    server: {
      host: stringValue(server.host, 'server.host', 1, 128),
      port: integerValue(server.port, 'server.port', 1, 65535),
      publicBaseUrl: httpsUrl(server.publicBaseUrl, 'server.publicBaseUrl')
    },
    session: {
      cookieName: cookieName(session.cookieName, 'session.cookieName'),
      cookieSecure: booleanValue(session.cookieSecure, 'session.cookieSecure'),
      cookieHttpOnly: booleanValue(session.cookieHttpOnly, 'session.cookieHttpOnly'),
      cookieSameSite: sameSite(session.cookieSameSite, 'session.cookieSameSite'),
      sessionTtlSeconds: integerValue(session.sessionTtlSeconds, 'session.sessionTtlSeconds', 60, 86400),
      requestTtlSeconds: integerValue(session.requestTtlSeconds, 'session.requestTtlSeconds', 60, 1800),
      maxActiveSessions: integerValue(session.maxActiveSessions, 'session.maxActiveSessions', 1, 100000),
      maxActiveRequests: integerValue(session.maxActiveRequests, 'session.maxActiveRequests', 1, 100000),
      allowedRedirectPrefixes: stringArray(session.allowedRedirectPrefixes, 'session.allowedRedirectPrefixes')
        .map((prefix) => sameOriginPath(prefix, 'session.allowedRedirectPrefixes[]'))
    },
    saml: {
      providerId: machineId(saml.providerId, 'saml.providerId'),
      spEntityId: stringValue(saml.spEntityId, 'saml.spEntityId', 3, 256),
      acsUrl: httpsUrl(saml.acsUrl, 'saml.acsUrl'),
      idpEntryPoint: httpsUrl(saml.idpEntryPoint, 'saml.idpEntryPoint'),
      idpIssuer: stringValue(saml.idpIssuer, 'saml.idpIssuer', 3, 512),
      idpCertificatePath: pathPlaceholder(saml.idpCertificatePath, 'saml.idpCertificatePath'),
      spCertificatePath: optionalPathPlaceholder(saml.spCertificatePath, 'saml.spCertificatePath'),
      spPrivateKeyPath: optionalPathPlaceholder(saml.spPrivateKeyPath, 'saml.spPrivateKeyPath'),
      acceptedClockSkewSeconds: integerValue(saml.acceptedClockSkewSeconds, 'saml.acceptedClockSkewSeconds', 0, 600),
      subjectAttributeName: optionalAttributeName(saml.subjectAttributeName, 'saml.subjectAttributeName'),
      displayNameAttributeName: optionalAttributeName(saml.displayNameAttributeName, 'saml.displayNameAttributeName'),
      emailAttributeName: optionalAttributeName(saml.emailAttributeName, 'saml.emailAttributeName')
    }
  };
  if (parsed.session.allowedRedirectPrefixes.length === 0) {
    throw new Error('session.allowedRedirectPrefixes must contain at least one safe same-origin prefix.');
  }
  return parsed;
}

export function safeRedirectTarget(value: string | undefined, prefixes: readonly string[]): string {
  if (value === undefined || value === '') {
    return prefixes[0] ?? '/saml/session';
  }
  const normalized = sameOriginPath(value, 'rd');
  if (!prefixes.some((prefix) => normalized === prefix || normalized.startsWith(prefix + '/'))) {
    throw new Error('rd is not allowed.');
  }
  return normalized;
}

function record(value: unknown, name: string): Record<string, unknown> {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) {
    throw new Error(name + ' must be an object.');
  }
  return value as Record<string, unknown>;
}

function stringValue(value: unknown, name: string, min: number, max: number): string {
  if (typeof value !== 'string' || value.length < min || value.length > max || !visibleAscii(value)) {
    throw new Error(name + ' must be a bounded visible ASCII string.');
  }
  return value;
}

function booleanValue(value: unknown, name: string): boolean {
  if (typeof value !== 'boolean') {
    throw new Error(name + ' must be a boolean.');
  }
  return value;
}

function integerValue(value: unknown, name: string, min: number, max: number): number {
  if (typeof value !== 'number' || !Number.isInteger(value) || value < min || value > max) {
    throw new Error(name + ' must be an integer in range.');
  }
  return value;
}

function httpsUrl(value: unknown, name: string): string {
  const text = stringValue(value, name, 8, 2048);
  const url = new URL(text);
  if (url.protocol !== 'https:') {
    throw new Error(name + ' must be an HTTPS URL.');
  }
  return url.toString();
}

function machineId(value: unknown, name: string): string {
  const text = stringValue(value, name, 3, 64);
  if (!/^[a-z][a-z0-9-]*$/.test(text)) {
    throw new Error(name + ' must be a lower-case machine identifier.');
  }
  return text;
}

function sameOriginPath(value: unknown, name: string): string {
  const text = stringValue(value, name, 1, 512);
  if (!text.startsWith('/') || text.startsWith('//') || text.includes('\\') || text.includes('\u0000')) {
    throw new Error(name + ' must be a same-origin path.');
  }
  const parsed = new URL(text, 'https://egothor.invalid');
  if (parsed.origin !== 'https://egothor.invalid') {
    throw new Error(name + ' must stay same-origin.');
  }
  return parsed.pathname + parsed.search;
}

function cookieName(value: unknown, name: string): string {
  const text = stringValue(value, name, 3, 128);
  if (!/^[A-Za-z0-9_=-]+$/.test(text)) {
    throw new Error(name + ' must be a safe cookie name.');
  }
  return text;
}

function sameSite(value: unknown, name: string): 'lax' | 'strict' | 'none' {
  if (value === 'lax' || value === 'strict' || value === 'none') {
    return value;
  }
  throw new Error(name + ' must be lax, strict, or none.');
}

function stringArray(value: unknown, name: string): readonly string[] {
  if (!Array.isArray(value) || value.length > 32) {
    throw new Error(name + ' must be a bounded string array.');
  }
  return value.map((item) => stringValue(item, name + '[]', 1, 512));
}

function pathPlaceholder(value: unknown, name: string): string {
  const text = stringValue(value, name, 1, 1024);
  if (text.includes('\u0000')) {
    throw new Error(name + ' must be a safe path.');
  }
  return text;
}

function optionalPathPlaceholder(value: unknown, name: string): string | undefined {
  return value === undefined ? undefined : pathPlaceholder(value, name);
}

function optionalAttributeName(value: unknown, name: string): string | undefined {
  if (value === undefined) {
    return undefined;
  }
  const text = stringValue(value, name, 1, 128);
  if (!/^[A-Za-z0-9_.:-]+$/.test(text)) {
    throw new Error(name + ' must be an attribute identifier.');
  }
  return text;
}

function visibleAscii(value: string): boolean {
  for (let index = 0; index < value.length; index += 1) {
    const code = value.charCodeAt(index);
    if (code < 0x20 || code > 0x7e) {
      return false;
    }
  }
  return true;
}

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
import { readFileSync } from 'node:fs';
import { SAML, ValidateInResponseTo, type Profile } from '@node-saml/node-saml';
import { DOMParser } from '@xmldom/xmldom';

import type { SidecarConfig } from './config.js';
import type { BoundedRequestCache, NormalizedEvidence } from './store.js';

export interface SamlProtocol {
  metadata(): string;
  loginUrl(relayState: string): Promise<string>;
  validateAcs(samlResponse: string): Promise<NormalizedEvidence>;
}

export function createNodeSamlProtocol(config: SidecarConfig, cache: BoundedRequestCache): SamlProtocol {
  const idpCertificate = readFileSync(config.saml.idpCertificatePath, 'utf8');
  const spCertificate = config.saml.spCertificatePath === undefined
    ? undefined
    : readFileSync(config.saml.spCertificatePath, 'utf8');
  const spPrivateKey = config.saml.spPrivateKeyPath === undefined
    ? undefined
    : readFileSync(config.saml.spPrivateKeyPath, 'utf8');
  const saml = new SAML({
    entryPoint: config.saml.idpEntryPoint,
    issuer: config.saml.spEntityId,
    callbackUrl: config.saml.acsUrl,
    idpCert: idpCertificate,
    idpIssuer: config.saml.idpIssuer,
    audience: config.saml.spEntityId,
    acceptedClockSkewMs: config.saml.acceptedClockSkewSeconds * 1000,
    requestIdExpirationPeriodMs: config.session.requestTtlSeconds * 1000,
    validateInResponseTo: ValidateInResponseTo.always,
    cacheProvider: cache,
    wantAssertionsSigned: false,
    wantAuthnResponseSigned: false,
    disableRequestedAuthnContext: true,
    forceAuthn: false,
    skipRequestCompression: false,
    identifierFormat: null,
    ...(spPrivateKey === undefined ? {} : { privateKey: spPrivateKey }),
    ...(spCertificate === undefined ? {} : { publicCert: spCertificate })
  });
  return {
    metadata: () => saml.generateServiceProviderMetadata(null, spCertificate ?? null),
    loginUrl: (relayState: string) => saml.getAuthorizeUrlAsync(relayState, undefined, {}),
    validateAcs: async (samlResponse: string) => {
      validateAcsDestination(config, samlResponse);
      const result = await saml.validatePostResponseAsync({ SAMLResponse: samlResponse });
      if (result.profile === null || result.loggedOut) {
        throw new Error('SAML response did not contain an authenticated profile.');
      }
      return normalizedEvidence(config, result.profile);
    }
  };
}

export function validateAcsDestination(config: SidecarConfig, samlResponse: string): void {
  if (samlResponse.length < 1 || samlResponse.length > 2_000_000) {
    throw new Error('SAML response size is outside the accepted bounds.');
  }
  const xml = Buffer.from(samlResponse, 'base64').toString('utf8');
  if (xml.length < 1 || xml.length > 2_000_000) {
    throw new Error('SAML response XML size is outside the accepted bounds.');
  }
  const document = new DOMParser().parseFromString(xml, 'application/xml');
  const response = firstElementByLocalName(document, 'Response');
  if (response === undefined || response.getAttribute('Destination') !== config.saml.acsUrl) {
    throw new Error('SAML response destination is not accepted.');
  }
  const inResponseTo = response.getAttribute('InResponseTo');
  if (inResponseTo === null || inResponseTo.length < 1 || inResponseTo.length > 256) {
    throw new Error('SAML response request correlation is missing.');
  }
  const confirmation = firstElementByLocalName(document, 'SubjectConfirmationData');
  if (confirmation === undefined || confirmation.getAttribute('Recipient') !== config.saml.acsUrl) {
    throw new Error('SAML subject confirmation recipient is not accepted.');
  }
  const subjectInResponseTo = confirmation.getAttribute('InResponseTo');
  if (subjectInResponseTo !== inResponseTo) {
    throw new Error('SAML subject confirmation request correlation is not accepted.');
  }
}

export function normalizedEvidence(config: SidecarConfig, profile: Profile): NormalizedEvidence {
  const subject = profileValue(profile, config.saml.subjectAttributeName) ?? safeProfileString(profile.nameID);
  if (subject === undefined) {
    throw new Error('SAML profile did not contain a normalized subject.');
  }
  const issuer = safeProfileString(profile.issuer);
  if (issuer === undefined || issuer !== config.saml.idpIssuer) {
    throw new Error('SAML profile issuer is not accepted.');
  }
  const displayName = profileValue(profile, config.saml.displayNameAttributeName);
  const email = profileValue(profile, config.saml.emailAttributeName) ?? safeProfileString(profile.email);
  return {
    providerId: config.saml.providerId,
    subjectId: subject,
    issuer,
    audience: config.saml.spEntityId,
    attributesDigest: attributesDigest(profile, config, subject, displayName, email),
    displayName,
    email
  };
}

function firstElementByLocalName(
  document: ReturnType<DOMParser['parseFromString']>,
  localName: string
): ReturnType<ReturnType<DOMParser['parseFromString']>['createElement']> | undefined {
  const all = document.getElementsByTagName('*');
  for (let index = 0; index < all.length; index += 1) {
    const element = all.item(index);
    if (element !== null && element.localName === localName) {
      return element;
    }
  }
  return undefined;
}

function profileValue(profile: Profile, name: string | undefined): string | undefined {
  if (name === undefined) {
    return undefined;
  }
  return safeProfileValue(profile[name]);
}

function safeProfileValue(value: unknown): string | undefined {
  if (Array.isArray(value)) {
    return value.length === 1 ? safeProfileValue(value[0]) : undefined;
  }
  return safeProfileString(value);
}

function safeProfileString(value: unknown): string | undefined {
  if (typeof value !== 'string' || value.length < 1 || value.length > 512) {
    return undefined;
  }
  for (let index = 0; index < value.length; index += 1) {
    const code = value.charCodeAt(index);
    if (code < 0x20 || code > 0x7e) {
      return undefined;
    }
  }
  const lowered = value.toLowerCase();
  if (lowered.includes('<saml') || lowered.includes('samlresponse') || lowered.includes('assertion')) {
    return undefined;
  }
  return value;
}

function attributesDigest(
  profile: Profile,
  config: SidecarConfig,
  subject: string,
  displayName: string | undefined,
  email: string | undefined
): string {
  const canonical = [
    'egothor-saml-sidecar-normalized-attributes-v1',
    'provider=' + config.saml.providerId,
    'issuer=' + config.saml.idpIssuer,
    'audience=' + config.saml.spEntityId,
    'subject=' + subject,
    'displayName=' + (displayName ?? ''),
    'email=' + (email ?? ''),
    'sessionIndex=' + safeProfileString(profile.sessionIndex)
  ].join('\n');
  return createHash('sha256').update(canonical, 'utf8').digest('hex');
}

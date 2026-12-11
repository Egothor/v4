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
import { readFileSync } from 'node:fs';
import { describe, it } from 'node:test';

describe('frontend static security policy', () => {
  it('keeps reference reverse-proxy CSP strict and Trusted Types enforcing', () => {
    assertStrictSecurityHeaderPolicy(securityHeaderSource.contents);
    for (const config of reverseProxyConfigs) {
      if (config.contents.includes('Content-Security-Policy')) {
        assertStrictSecurityHeaderPolicy(config.contents);
      } else {
        assert.match(config.contents, /egothor-security-headers\.conf/, config.path);
      }
    }
  });

  it('does not introduce unsafe DOM sinks or remote frontend assets', () => {
    for (const source of frontendSources) {
      for (const forbidden of forbiddenFrontendPatterns) {
        assert.equal(forbidden.test(source.contents), false, `${source.path} matched ${forbidden}`);
      }
    }
  });
});

const reverseProxyConfigs = [
  source('../../../../../packaging/frontend/nginx.conf'),
  source('../../../../../packaging/proxy/nginx.conf'),
  source('../../../../../packaging/reverse-proxy/nginx/oauth2-proxy/nginx.conf'),
  source('../../../../../packaging/reverse-proxy/nginx/saml/nginx.conf'),
  source('../../../../../packaging/reverse-proxy/nginx/split/frontend-nginx.conf'),
  source('../../../../../packaging/reverse-proxy/nginx/split/backend-nginx.conf'),
  source('../../../../../packaging/reverse-proxy/nginx/split/oidc-gateway-nginx.conf'),
  source('../../../../../packaging/reverse-proxy/nginx/split/saml-gateway-nginx.conf'),
  source('../../../../../packaging/reverse-proxy/nginx/npm-managed/advanced-egothor-v4-snippet.conf')
];
const securityHeaderSource = source('../../../../../packaging/reverse-proxy/nginx/includes/egothor-security-headers.conf');

const frontendSources = [
  source('../../../index.html'),
  source('../../app.component.html'),
  source('../../features/search/search-home.component.html'),
  source('../../features/admin/admin-console.component.html'),
  source('../../features/search/search-result-display.ts')
];

const forbiddenFrontendPatterns: readonly RegExp[] = [
  /\[innerHTML]/,
  /bypassSecurityTrust/,
  /document\.write/,
  /eval\(/,
  /new Function/,
  /insertAdjacentHTML/,
  /src="https?:\/\//,
  /href="javascript:/,
  /googleapis/,
  /gstatic/,
  /analytics/,
  /tracker/
];

function source(relativePath: string): { readonly path: string; readonly contents: string } {
  return {
    path: relativePath,
    contents: readFileSync(new URL(relativePath, import.meta.url), 'utf8')
  };
}

function assertStrictSecurityHeaderPolicy(contents: string): void {
  assert.match(contents, /Content-Security-Policy/);
  assert.match(contents, /default-src 'self'/);
  assert.match(contents, /script-src 'self'/);
  assert.doesNotMatch(contents, /script-src[^;]*'unsafe-inline'/);
  assert.doesNotMatch(contents, /script-src[^;]*'unsafe-eval'/);
  assert.match(contents, /object-src 'none'/);
  assert.match(contents, /frame-ancestors 'none'/);
  assert.match(contents, /connect-src 'self'/);
  assert.match(contents, /require-trusted-types-for 'script'/);
  assert.match(contents, /trusted-types angular angular#bundler/);
  assert.match(contents, /X-Content-Type-Options "nosniff"/);
  assert.match(contents, /Referrer-Policy "no-referrer"/);
  assert.match(contents, /Permissions-Policy/);
}

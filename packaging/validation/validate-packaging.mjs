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

import { readFileSync, readdirSync, statSync } from 'node:fs';
import { dirname, isAbsolute, join, relative, resolve } from 'node:path';

const repositoryRoot = new URL('../..', import.meta.url).pathname;
const checkedRoots = [
  'packaging/container',
  'packaging/document-server',
  'packaging/frontend',
  'packaging/proxy',
  'packaging/reverse-proxy/nginx',
  'packaging/deployments'
];

const files = checkedRoots.flatMap((root) => collectFiles(join(repositoryRoot, root)));
const nginxFiles = files.filter((file) => file.endsWith('.conf'));
const composeFiles = files.filter((file) => file.endsWith('.yaml') || file.endsWith('.yml'));
const containerFiles = files.filter((file) => file.endsWith('Containerfile'));
const runtimeConfigFiles = files.filter((file) => file.endsWith('runtime-config.example.json')
  || file.endsWith('egothor-runtime-config.json'));
const invalidTemurinJdkReference = 'registry.access.redhat.com/' + 'eclipse-temurin:25-jdk';
const composeTrustedProxySubnet = '10.89.24.0/24';

const failures = [];

for (const file of files) {
  const contents = readFileSync(file, 'utf8');
  assertNoForbiddenText(file, contents);
}

for (const file of nginxFiles) {
  const contents = readFileSync(file, 'utf8');
  if (contents.includes('Content-Security-Policy')) {
    assertContains(file, contents, "script-src 'self'");
    assertDoesNotContain(file, contents, "script-src 'self' 'unsafe-inline'");
    assertDoesNotContain(file, contents, "'unsafe-eval'");
    assertContains(file, contents, "require-trusted-types-for 'script'");
    assertContains(file, contents, 'trusted-types angular angular#bundler');
    assertContains(file, contents, "object-src 'none'");
    assertContains(file, contents, "frame-ancestors 'none'");
  }
  assertDoesNotContain(file, contents, 'health_check ');
  assertDoesNotContain(file, contents, 'sticky ');
  assertDoesNotContain(file, contents, 'nginx-plus');
  assertDoesNotContain(file, contents, 'httpd');
  if (contents.includes('proxy_pass http://egothor') || contents.includes('proxy_pass http://saml')) {
    assertContains(file, contents, 'proxy_set_header X-Egothor-External-Evidence-Verified ""');
  }
  if (relative(repositoryRoot, file) === 'packaging/proxy/nginx.conf') {
    assertContains(file, contents, 'include /etc/nginx/conf.d/egothor-auth-upstreams.conf;');
    assertContains(file, contents, 'include /etc/nginx/conf.d/egothor-auth-routes.conf;');
    assertDoesNotContain(file, contents, 'server oauth2-proxy-');
    assertDoesNotContain(file, contents, 'server saml-sidecar:');
  }
}

for (const file of containerFiles) {
  const contents = readFileSync(file, 'utf8');
  const relativeFile = relative(repositoryRoot, file);
  assertDoesNotContain(file, contents, invalidTemurinJdkReference);
  assertDoesNotMatch(file, contents, /^FROM\s+eclipse-temurin:25-(?:jdk|jre)\b/m);
  assertContains(file, contents, 'USER ');
  assertDoesNotContain(file, contents, 'USER root');
  if (relativeFile === 'packaging/frontend/Containerfile' || relativeFile === 'packaging/proxy/Containerfile') {
    assertDoesNotContain(file, contents, 'COPY . .');
    assertDoesNotContain(file, contents, 'node_modules');
    assertDoesNotContain(file, contents, '.git');
  }
  if (relativeFile === 'packaging/container/Containerfile') {
    assertDoesNotContain(file, contents, '/var/lib/egothor/security');
    assertDoesNotContain(file, contents, '/var/lib/egothor/audit');
  }
  if (relativeFile === 'packaging/document-server/Containerfile') {
    assertContains(file, contents, ':egothor-document-server:installDist');
    assertContains(file, contents, 'ENTRYPOINT ["/opt/egothor/bin/egothor-document-server"]');
    assertContains(file, contents, 'EXPOSE 8081');
    assertDoesNotContain(file, contents, '/var/lib/egothor/security');
  }
}

for (const file of composeFiles) {
  const contents = readFileSync(file, 'utf8');
  assertDoesNotContain(file, contents, invalidTemurinJdkReference);
  if (file.endsWith('egothor-v4.compose.yaml')) {
    assertDoesNotContain(file, contents, '../container/');
    assertDoesNotContain(file, contents, '../proxy/');
    assertDoesNotContain(file, contents, '../reverse-proxy/');
    assertDoesNotContain(file, contents, './runtime-config.example.json');
    assertContains(file, contents, '${PWD}/packaging/container/server.properties.example:/etc/egothor/server.properties:ro,Z');
    assertContains(file, contents, '${PWD}/packaging/deployments/runtime-config.example.json:/usr/share/nginx/html/assets/config/egothor-runtime-config.json:ro,z');
  }
  validateComposeBindMounts(file, contents);
  if (file.endsWith('egothor-v4.compose.yaml')) {
    assertContains(file, contents, 'egothor-v4');
    assertContains(file, contents, `subnet: ${composeTrustedProxySubnet}`);
  }
  if (file.endsWith('egothor-v4-document-server.compose.yaml')) {
    validateDocumentServerCompose(file, contents);
  }
  const backendBlock = serviceBlock(contents, 'egothor-backend');
  assertDoesNotContain(file, backendBlock, 'ports:');
}

for (const file of files) {
  if (relative(repositoryRoot, file) === 'packaging/container/server.properties.example') {
    validateContainerBackendProperties(file);
  }
  if (relative(repositoryRoot, file) === 'packaging/deployments/server-document-server.properties.example') {
    validateDocumentServerBackendProperties(file);
  }
  if (relative(repositoryRoot, file) === 'packaging/deployments/document-server.properties.example') {
    validateDocumentServerProperties(file);
  }
  if (relative(repositoryRoot, file) === 'packaging/deployments/README.md') {
    const contents = readFileSync(file, 'utf8');
    assertContains(file, contents, 'wget -S -O- http://egothor-backend:8080/v1/session/current');
    assertContains(file, contents, 'packaging/deployments/create-local-admin.sh admin');
    assertContains(file, contents, 'node packaging/deployments/demo-docs-index.mjs');
    assertContains(file, contents, '<apiKeyCredentialId>.<EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX>');
    validateDeploymentReadme(file, contents);
  }
  if (relative(repositoryRoot, file) === 'packaging/deployments/document-server-token.mjs') {
    const contents = readFileSync(file, 'utf8');
    validateDocumentServerTokenScript(file, contents);
  }
  if (relative(repositoryRoot, file) === 'packaging/deployments/document-server-docs-index.mjs') {
    const contents = readFileSync(file, 'utf8');
    validateDocumentServerDocsIndexScript(file, contents);
  }
  if (relative(repositoryRoot, file) === 'packaging/deployments/document-server-search-verify.mjs') {
    const contents = readFileSync(file, 'utf8');
    validateDocumentServerSearchVerifyScript(file, contents);
  }
  if (relative(repositoryRoot, file) === 'packaging/deployments/document-server-demo-reset.mjs') {
    const contents = readFileSync(file, 'utf8');
    validateDocumentServerDemoResetScript(file, contents);
  }
  if (relative(repositoryRoot, file) === 'packaging/deployments/document-server-demo-smoke.mjs') {
    const contents = readFileSync(file, 'utf8');
    validateDocumentServerDemoSmokeScript(file, contents);
  }
}

for (const file of runtimeConfigFiles) {
  const parsed = JSON.parse(readFileSync(file, 'utf8'));
  assertEqual(file, parsed.schema, 'egothor.runtime-config.v1');
  assertNoSecretLikeValue(file, parsed);
}

if (failures.length > 0) {
  for (const failure of failures) {
    console.error(failure);
  }
  process.exitCode = 1;
}

function collectFiles(root) {
  const stat = statSync(root, {
    throwIfNoEntry: false
  });
  if (!stat) {
    return [];
  }
  if (stat.isFile()) {
    return [root];
  }
  return readdirSync(root)
    .flatMap((entry) => {
      const path = join(root, entry);
      const entryStat = statSync(path);
      if (entryStat.isDirectory()) {
        return collectFiles(path);
      }
      return [path];
    });
}

function assertNoForbiddenText(file, contents) {
  const forbiddenPatterns = [
    /-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----/,
    /Bearer\s+[A-Za-z0-9._~+/=-]{12,}/,
    /api[_-]?key\s*[:=]\s*["']?[A-Za-z0-9._~+/=-]{12,}/i,
    /client[_-]?secret\s*[:=]\s*["']?[A-Za-z0-9._~+/=-]{12,}/i,
    /tenant[_-]?id\s*[:=]\s*["']?[0-9a-f]{8}-[0-9a-f-]{27,}/i,
    /BEGIN CERTIFICATE/
  ];
  for (const pattern of forbiddenPatterns) {
    const sanitized = contents
      .replaceAll('CHANGE_ME_FROM_SECRET_STORE', 'PLACEHOLDER')
      .replaceAll('CHANGE_ME_32_BYTE_BASE64_SECRET', 'PLACEHOLDER')
      .replaceAll('CHANGE_ME_TENANT_ID', 'PLACEHOLDER')
      .replaceAll('EGOTHOR_ROOT_API_KEY="<apiKeyCredentialId>.$EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX"', 'PLACEHOLDER')
      .replaceAll('EGOTHOR_ROOT_API_KEY="<apiKeyCredentialId>.', 'PLACEHOLDER')
      .replaceAll('const rootApiKey = process.env.EGOTHOR_ROOT_API_KEY ?? \'\';', 'PLACEHOLDER')
      .replaceAll('const backendApiKey = process.env.EGOTHOR_ROOT_API_KEY ?? \'\';', 'PLACEHOLDER');
    assertDoesNotMatch(file, sanitized, pattern);
  }
}

function assertNoSecretLikeValue(file, value) {
  if (typeof value === 'string') {
    assertDoesNotMatch(file, value, /(?:secret|token|password|bearer|api[-_ ]?key|private[-_ ]?key|-----BEGIN)/i);
    return;
  }
  if (Array.isArray(value)) {
    for (const item of value) {
      assertNoSecretLikeValue(file, item);
    }
    return;
  }
  if (value && typeof value === 'object') {
    for (const item of Object.values(value)) {
      assertNoSecretLikeValue(file, item);
    }
  }
}

function validateComposeBindMounts(file, contents) {
  const lines = contents.split(/\r?\n/);
  const mounts = [];
  let service = '';
  let inServices = false;
  let inVolumes = false;
  let volumesIndent = 0;
  for (const line of lines) {
    if (/^services:\s*$/.test(line)) {
      inServices = true;
      service = '';
      inVolumes = false;
      continue;
    }
    if (inServices && /^\S/.test(line) && !/^services:\s*$/.test(line)) {
      inServices = false;
      service = '';
      inVolumes = false;
    }
    if (inServices) {
      const serviceMatch = /^  ([A-Za-z0-9_.-]+):\s*$/.exec(line);
      if (serviceMatch) {
        service = serviceMatch[1];
        inVolumes = false;
        continue;
      }
      const volumesMatch = /^(\s*)volumes:\s*$/.exec(line);
      if (volumesMatch && service.length > 0) {
        inVolumes = true;
        volumesIndent = volumesMatch[1].length;
        continue;
      }
      if (inVolumes) {
        const indent = line.search(/\S/);
        if (indent >= 0 && indent <= volumesIndent) {
          inVolumes = false;
        }
      }
      if (inVolumes) {
        const mountMatch = /^\s*-\s+(.+?)\s*$/.exec(line);
        if (mountMatch) {
          const mount = parseVolumeMount(file, service, mountMatch[1]);
          if (mount && mount.isBindMount) {
            mounts.push(mount);
          }
        }
      }
    }
  }
  const counts = new Map();
  for (const mount of mounts) {
    counts.set(mount.resolvedSource, (counts.get(mount.resolvedSource) ?? 0) + 1);
  }
  for (const mount of mounts) {
    validateBindMount(file, mount, counts.get(mount.resolvedSource) ?? 1);
  }
}

function parseVolumeMount(file, service, rawSpec) {
  if (rawSpec.startsWith('{')) {
    failures.push(`${relative(repositoryRoot, file)}: service ${service} uses long volume syntax; validator expects short syntax for reviewed compose binds.`);
    return undefined;
  }
  const parts = splitVolumeSpec(rawSpec);
  if (parts.length < 2) {
    return undefined;
  }
  const source = parts[0];
  const target = parts[1];
  const options = parts.length > 2 ? parts.slice(2).join(':').split(',').filter((option) => option.length > 0) : [];
  const resolvedSourceText = defaultedEnvironmentSource(source);
  const isBindMount = isHostBindSource(resolvedSourceText);
  if (!isBindMount) {
    return {
      isBindMount: false
    };
  }
  const resolvedSource = isAbsolute(resolvedSourceText)
    ? resolve(resolvedSourceText)
    : resolveRelativeBindSource(file, resolvedSourceText);
  return {
    isBindMount: true,
    service,
    source,
    resolvedSource,
    target,
    options
  };
}

function resolveRelativeBindSource(file, source) {
  if (source.startsWith('${PWD}/packaging/')) {
    return resolve(repositoryRoot, source.slice('${PWD}/'.length));
  }
  if (source.startsWith('./packaging/')) {
    return resolve(repositoryRoot, source);
  }
  return resolve(dirname(file), source);
}

function splitVolumeSpec(rawSpec) {
  const parts = [];
  let current = '';
  let braceDepth = 0;
  for (const character of rawSpec) {
    if (character === '$') {
      current += character;
      continue;
    }
    if (character === '{') {
      braceDepth += 1;
      current += character;
      continue;
    }
    if (character === '}' && braceDepth > 0) {
      braceDepth -= 1;
      current += character;
      continue;
    }
    if (character === ':' && braceDepth === 0) {
      parts.push(current);
      current = '';
      continue;
    }
    current += character;
  }
  parts.push(current);
  return parts;
}

function defaultedEnvironmentSource(source) {
  const defaultMatch = /^\$\{[A-Za-z_][A-Za-z0-9_]*(?::-|-)(.+)\}$/.exec(source);
  if (defaultMatch) {
    return defaultMatch[1];
  }
  return source;
}

function isHostBindSource(source) {
  return source.startsWith('.')
    || source.startsWith('/')
    || source.startsWith('~')
    || source.startsWith('${');
}

function validateBindMount(file, mount, sourceUseCount) {
  const relativeFile = relative(repositoryRoot, file);
  const relativeSource = relative(repositoryRoot, mount.resolvedSource);
  if (relativeSource.startsWith('..') || isAbsolute(relativeSource)) {
    failures.push(`${relativeFile}: service ${mount.service} bind source ${mount.source} resolves outside the repository: ${mount.resolvedSource}`);
    return;
  }
  const stat = statSync(mount.resolvedSource, {
    throwIfNoEntry: false
  });
  if (!stat) {
    failures.push(`${relativeFile}: service ${mount.service} bind source ${mount.source} for ${mount.target} does not exist at ${mount.resolvedSource}`);
  }
  const hasPrivateRelabel = mount.options.includes('Z');
  const hasSharedRelabel = mount.options.includes('z');
  if (!hasPrivateRelabel && !hasSharedRelabel) {
    failures.push(`${relativeFile}: service ${mount.service} bind ${mount.source}:${mount.target} is missing an SELinux relabel option (Z or z)`);
  }
  if (sourceUseCount > 1 && !hasSharedRelabel) {
    failures.push(`${relativeFile}: bind source ${mount.source} is mounted by multiple services and must use shared SELinux relabel option z`);
  }
  if (mount.target === '/etc/egothor/server.properties' && !hasPrivateRelabel && !hasSharedRelabel) {
    failures.push(`${relativeFile}: backend config bind ${mount.source}:${mount.target} must include an SELinux relabel option`);
  }
}

function validateContainerBackendProperties(file) {
  const properties = parseProperties(readFileSync(file, 'utf8'));
  const bindHost = properties.get('server.bindHost') ?? '';
  const trustedSources = properties.get('trustedProxy.trustedSources') ?? '';
  if (bindHost === '127.0.0.1' || bindHost.toLowerCase() === 'localhost') {
    failures.push(`${relative(repositoryRoot, file)}: container backend config must not bind only to loopback in compose/gateway profiles.`);
  }
  assertEqual(file, bindHost, '0.0.0.0');
  if (!trustedSources.split(',').map((item) => item.trim()).includes(composeTrustedProxySubnet)) {
    failures.push(`${relative(repositoryRoot, file)}: trustedProxy.trustedSources must include ${composeTrustedProxySubnet} for gateway-to-backend compose traffic.`);
  }
}

function validateDocumentServerCompose(file, contents) {
  assertContains(file, contents, 'egothor-v4-document-server');
  assertContains(file, contents, 'egothor-document-server:');
  assertContains(file, contents, 'dockerfile: packaging/document-server/Containerfile');
  assertContains(file, contents, 'egothor-document-server-store:');
  assertContains(file, contents, 'egothor-document-server-audit:');
  assertContains(file, contents, 'egothor-document-server-verification:');
  assertContains(file, contents, 'document-server.properties.example:/etc/egothor/document-server.properties:ro,Z');
  assertContains(
    file,
    contents,
    '${EGOTHOR_SERVER_CONFIG_FILE:-${PWD}/packaging/deployments/server-document-server.properties.example}:/etc/egothor/server.properties:ro,Z');
  const backendBlock = serviceBlock(contents, 'egothor-backend');
  const documentServerBlock = serviceBlock(contents, 'egothor-document-server');
  const gatewayBlock = serviceBlock(contents, 'egothor-gateway');
  assertDoesNotContain(file, backendBlock, '/var/lib/egothor-document-server/source-store');
  assertDoesNotContain(file, backendBlock, '/var/log/egothor-document-server');
  assertContains(file, documentServerBlock, 'expose:');
  assertContains(file, documentServerBlock, '"8081"');
  assertContains(file, documentServerBlock, '127.0.0.1:${EGOTHOR_DOCUMENT_SERVER_PORT:-8081}:8081');
  assertDoesNotContain(file, documentServerBlock, '0.0.0.0:');
  assertContains(file, gatewayBlock, 'ports:');
}

function validateDocumentServerBackendProperties(file) {
  const properties = parseProperties(readFileSync(file, 'utf8'));
  assertEqual(file, properties.get('server.root'), '/var/lib/egothor');
  assertEqual(file, properties.get('document-server.index-from-source.enabled'), 'true');
  assertEqual(
    file,
    properties.get('document-server.index-from-source.baseUri'),
    'http://egothor-document-server:8081');
  assertDoesNotContain(file, readFileSync(file, 'utf8'), 'document-server.source-key.storage.root');
  assertDoesNotContain(file, readFileSync(file, 'utf8'), 'document-server.source-key.audit.path');
}

function validateDocumentServerProperties(file) {
  const properties = parseProperties(readFileSync(file, 'utf8'));
  assertEqual(file, properties.get('server.bindHost'), '0.0.0.0');
  assertEqual(file, properties.get('server.port'), '8081');
  assertEqual(
    file,
    properties.get('document-server.verification-material.path'),
    '/var/lib/egothor-document-server-verification/public-verification.json');
  assertEqual(
    file,
    properties.get('document-server.source-key.policyFingerprint'),
    'sha256:8874e7485b288a99a3b67f1af7381b7275471dfa78675c0c9e97a4a859916af4');
  assertEqual(file, properties.get('document-server.source-key.routes.enabled'), 'true');
  assertEqual(file, properties.get('document-server.source-key.domainId'), 'default');
  assertEqual(
    file,
    properties.get('document-server.source-key.storage.root'),
    '/var/lib/egothor-document-server/source-store');
  assertEqual(
    file,
    properties.get('document-server.source-key.audit.path'),
    '/var/log/egothor-document-server/document-server-audit.jsonl');
}

function validateDeploymentReadme(file, contents) {
  assertContains(file, contents, 'The suffix is not a bearer token by itself.');
  assertContains(file, contents, '<apiKeyCredentialId printed by backend bootstrap>.<EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX>');
  assertContains(file, contents, 'clean bootstrap is skipped and exporting a new');
  assertContains(file, contents, 'normal container restart uses the existing named');
  assertContains(file, contents, 'does not store the bootstrap suffix or assembled root API key');
  assertContains(file, contents, 'recoverable');
  assertContains(file, contents, 'plaintext');
  assertContains(file, contents, 'cannot be recovered from `security/identity.json`');
  assertContains(file, contents, 'operator secret manager immediately after bootstrap');
  assertContains(file, contents, 'document-server-search-verify.mjs');
  assertContains(file, contents, 'document-server-demo-reset.mjs');
  assertContains(file, contents, 'document-server-demo-smoke.mjs');
  assertContains(file, contents, 'Podman-first');
  assertContains(file, contents, 'ordinary Gradle `test` or `check`');
  assertContains(file, contents, 'down -v --remove-orphans');
  assertContains(file, contents, 'destroys demo audit history');
  assertContains(file, contents, 'K11m closure review remains separate');
  assertContains(file, contents, 'backup/restore completeness');
  assertContains(file, contents, 'UNAVAILABLE');
  assertContains(file, contents, 'NO_PROJECTION');
}

function validateDocumentServerTokenScript(file, contents) {
  assertContains(file, contents, 'EGOTHOR_ROOT_API_KEY');
  assertContains(file, contents, '/v1/document-server/tokens');
  assertContains(file, contents, '/v1/document-server/domains/');
  assertContains(file, contents, 'DOCUMENT_STORE');
  assertContains(file, contents, 'DOCUMENT_READ_CURRENT');
  assertContains(file, contents, 'DOCUMENT_INDEX_FROM_SOURCE');
  assertContains(file, contents, 'DOCUMENT_MATERIALIZE_RESULT');
  assertContains(file, contents, '--ensure-policy');
  assertContains(file, contents, '--print-token');
  assertContains(file, contents, 'function finishSuccess(result)');
  assertContains(file, contents, 'function finishFailure(error)');
  assertContains(file, contents, "finishFailure(new Error('Backend response exceeded the supported bound.'))");
  assertDoesNotMatch(
    file,
    contents,
    /complete\s*=\s*true;\s*response\.destroy\(new Error\('Backend response exceeded the supported bound\.'\)\);/);
  assertDoesNotContain(file, contents, 'writeFile');
  assertDoesNotContain(file, contents, 'appendFile');
  assertDoesNotContain(file, contents, 'createWriteStream');
}

function validateDocumentServerDocsIndexScript(file, contents) {
  assertContains(file, contents, 'EGOTHOR_ROOT_API_KEY');
  assertContains(file, contents, 'EGOTHOR_DOCUMENT_SERVER_TOKEN');
  assertContains(file, contents, 'EGOTHOR_DOCUMENT_SERVER_BASE_URL');
  assertContains(file, contents, '/v1/documents/source-key');
  assertContains(file, contents, '/documents:index-from-source');
  assertContains(file, contents, 'repo-doc:');
  assertContains(file, contents, "const defaultFileEntryId = 'fle-main';");
  assertContains(file, contents, 'ivn-${hash');
  assertContains(file, contents, 'fvn-${hash');
  assertContains(file, contents, '--dry-run');
  assertContains(file, contents, 'function finishSuccess(result)');
  assertContains(file, contents, 'function finishFailure(error)');
  assertContains(file, contents, 'HTTP response exceeded the supported bound.');
  assertDoesNotContain(file, contents, '/documents:stream');
  assertDoesNotContain(file, contents, 'documentKey:');
  assertDoesNotContain(file, contents, 'writeFile');
  assertDoesNotContain(file, contents, 'appendFile');
  assertDoesNotContain(file, contents, 'createWriteStream');
}

function validateDocumentServerSearchVerifyScript(file, contents) {
  assertContains(file, contents, 'EGOTHOR_ROOT_API_KEY');
  assertContains(file, contents, 'EGOTHOR_DOCUMENT_SERVER_TOKEN');
  assertContains(file, contents, '/search');
  assertContains(file, contents, 'documentServerResultCard');
  assertContains(file, contents, 'NO_PROJECTION');
  assertContains(file, contents, 'UNAVAILABLE');
  assertContains(file, contents, 'function finishSuccess(result)');
  assertContains(file, contents, 'function finishFailure(error)');
  assertContains(file, contents, 'Backend search response exceeded the supported bound.');
  assertDoesNotContain(file, contents, '/v1/documents/source-key');
  assertDoesNotContain(file, contents, '/documents:index-from-source');
  assertDoesNotContain(file, contents, '/documents:stream');
  assertDoesNotContain(file, contents, 'writeFile');
  assertDoesNotContain(file, contents, 'appendFile');
  assertDoesNotContain(file, contents, 'createWriteStream');
}

function validateDocumentServerDemoResetScript(file, contents) {
  assertContains(file, contents, '--demo-root');
  assertContains(file, contents, '--confirm-reset');
  assertContains(file, contents, 'Dry run complete');
  assertContains(file, contents, 'requireSafeDemoRoot');
  assertContains(file, contents, 'dangerousBasenames');
  assertContains(file, contents, 'dangerousSystemRoots');
  assertContains(file, contents, 'supportedTargets');
  assertContains(file, contents, 'document-server-store');
  assertContains(file, contents, 'document-server-audit');
  assertContains(file, contents, 'verification-material');
  assertDoesNotContain(file, contents, "from 'node:child_process'");
  assertDoesNotContain(file, contents, 'exec(');
  assertDoesNotContain(file, contents, 'spawn(');
  assertDoesNotContain(file, contents, 'writeFile');
  assertDoesNotContain(file, contents, 'appendFile');
  assertDoesNotContain(file, contents, 'createWriteStream');
  assertDoesNotContain(file, contents, 'EGOTHOR_ROOT_API_KEY');
  assertDoesNotContain(file, contents, 'EGOTHOR_DOCUMENT_SERVER_TOKEN');
  assertDoesNotContain(file, contents, 'Authorization');
}

function validateDocumentServerDemoSmokeScript(file, contents) {
  assertContains(file, contents, '--plan');
  assertContains(file, contents, '--run');
  assertContains(file, contents, 'podman compose');
  assertContains(file, contents, 'podman-compose');
  assertContains(file, contents, 'docker compose');
  assertContains(file, contents, 'egothor-v4-document-server.compose.yaml');
  assertContains(file, contents, 'document-server-token.mjs');
  assertContains(file, contents, 'document-server-docs-index.mjs');
  assertContains(file, contents, 'document-server-search-verify.mjs');
  assertContains(file, contents, 'document-server-demo-reset.mjs');
  assertContains(file, contents, '/v1/health/ready');
  assertContains(file, contents, '/v1/security/keys:generate');
  assertContains(file, contents, 'document-token-signing-primary');
  assertContains(file, contents, 'EGOTHOR_SERVER_CONFIG_FILE');
  assertContains(file, contents, '--project-name');
  assertContains(file, contents, 'spawn(');
  assertContains(file, contents, 'shell: false');
  assertContains(file, contents, 'K11m6 document-server-enabled smoke PASS');
  assertDoesNotContain(file, contents, 'shell: true');
  assertDoesNotContain(file, contents, 'exec(');
  assertDoesNotContain(file, contents, 'execSync');
  assertDoesNotContain(file, contents, 'sudo');
  assertDoesNotContain(file, contents, 'appendFile');
  assertDoesNotContain(file, contents, 'createWriteStream');
  assertDoesNotContain(file, contents, 'console.log(`DOCUMENT_SERVER_TOKEN=');
  assertDoesNotContain(file, contents, 'console.log(`EGOTHOR_ROOT_API_KEY=');
}

function parseProperties(contents) {
  const properties = new Map();
  const lines = contents.split(/\r?\n/);
  for (const line of lines) {
    const trimmed = line.trim();
    if (trimmed.length === 0 || trimmed.startsWith('#')) {
      continue;
    }
    const separator = trimmed.indexOf('=');
    if (separator < 0) {
      continue;
    }
    properties.set(trimmed.slice(0, separator).trim(), trimmed.slice(separator + 1).trim());
  }
  return properties;
}

function assertContains(file, contents, expected) {
  if (!contents.includes(expected)) {
    failures.push(`${relative(repositoryRoot, file)}: missing ${expected}`);
  }
}

function assertDoesNotContain(file, contents, forbidden) {
  if (contents.includes(forbidden)) {
    failures.push(`${relative(repositoryRoot, file)}: contains forbidden ${forbidden}`);
  }
}

function assertDoesNotMatch(file, contents, forbidden) {
  if (forbidden.test(contents)) {
    failures.push(`${relative(repositoryRoot, file)}: matched forbidden pattern ${forbidden}`);
  }
}

function assertEqual(file, actual, expected) {
  if (actual !== expected) {
    failures.push(`${relative(repositoryRoot, file)}: expected ${expected}`);
  }
}

function serviceBlock(contents, serviceName) {
  const marker = `  ${serviceName}:\n`;
  const start = contents.indexOf(marker);
  if (start < 0) {
    return '';
  }
  const rest = contents.slice(start + marker.length);
  const nextService = rest.search(/\n  [A-Za-z0-9_-]+:\n/);
  if (nextService < 0) {
    return rest;
  }
  return rest.slice(0, nextService);
}

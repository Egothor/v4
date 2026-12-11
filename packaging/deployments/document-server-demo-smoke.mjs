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

import { spawn } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { request as httpRequest } from 'node:http';
import { request as httpsRequest } from 'node:https';
import { tmpdir } from 'node:os';
import { resolve } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

const repositoryRoot = resolve(fileURLToPath(new URL('../..', import.meta.url)));
const composeFile = 'packaging/deployments/egothor-v4-document-server.compose.yaml';
const composeProfile = 'document-server';
const serverConfigTemplate = 'packaging/deployments/server-document-server.properties.example';
const tokenScript = 'packaging/deployments/document-server-token.mjs';
const docsIndexScript = 'packaging/deployments/document-server-docs-index.mjs';
const searchVerifyScript = 'packaging/deployments/document-server-search-verify.mjs';
const resetScript = 'packaging/deployments/document-server-demo-reset.mjs';
const signingKeyId = 'document-token-signing-primary';
const defaultBackendBaseUrl = 'http://127.0.0.1:8443';
const defaultDocumentServerBaseUrl = 'http://127.0.0.1:8081';
const defaultGatewayBaseUrl = 'http://127.0.0.1:8443';
const defaultIndexId = 'idx-docs-demo';
const defaultQuery = 'rendered';
const smokeIndexBatchSize = 16;
const maxProcessOutputBytes = 8 * 1024 * 1024;
const maxHttpResponseBytes = 64 * 1024;

main().catch((error) => {
  console.error(`document-server-demo-smoke failed: ${safeErrorMessage(error)}`);
  process.exitCode = 1;
});

async function main() {
  const options = parseArguments(process.argv.slice(2));
  if (options.help) {
    printUsage();
    return;
  }
  if (!options.plan && !options.run) {
    throw new Error('Choose --plan for a non-starting preview or --run for live isolated smoke.');
  }
  const configuration = buildConfiguration(options);
  if (options.plan) {
    printPlan(configuration);
    return;
  }

  const compose = await selectComposeCommand(configuration);
  console.log(`K11m6 smoke using ${compose.displayName}; composeFile=${composeFile}; profile=${composeProfile}.`);
  const bootstrapSuffix = process.env.EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX || randomBytes(18).toString('hex');
  const composeEnvironment = {
    ...process.env,
    EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX: bootstrapSuffix,
    ...(configuration.projectName ? {
      EGOTHOR_COMPOSE_PROJECT_NAME: configuration.projectName
    } : {})
  };
  const bootstrapConfig = await createBootstrapServerConfig();
  const bootstrapEnvironment = {
    ...composeEnvironment,
    EGOTHOR_SERVER_CONFIG_FILE: bootstrapConfig.configFile
  };
  let started = false;
  try {
    await runCompose(
      compose,
      [
        'up',
        ...(configuration.buildImages ? ['--build'] : []),
        '-d',
        'egothor-document-server',
        'egothor-backend',
        'egothor-gateway'
      ],
      bootstrapEnvironment,
      600_000,
      configuration);
    started = true;
    await waitForHttp(configuration.gatewayBaseUrl, '/healthz', 'gateway health', configuration.readinessAttempts);
    await waitForHttp(configuration.backendBaseUrl, '/v1/session/current', 'backend session route', configuration.readinessAttempts);
    const backendCredential = process.env.EGOTHOR_ROOT_API_KEY
      || await backendCredentialFromLogs(compose, bootstrapEnvironment, bootstrapSuffix, configuration);
    await ensureDocumentServerSigningKey(configuration, backendCredential);
    await ensureDocumentServerPolicy(configuration, backendCredential);
    await runCompose(compose, ['stop', 'egothor-backend'], bootstrapEnvironment, 120_000, configuration);
    await runCompose(compose, ['up', '-d', 'egothor-backend', 'egothor-gateway'], composeEnvironment, 180_000, configuration);
    await waitForHttp(configuration.backendBaseUrl, '/v1/session/current', 'backend session route', configuration.readinessAttempts);
    await waitForHttp(
      configuration.documentServerBaseUrl,
      '/v1/health/ready',
      'document-server readiness',
      configuration.readinessAttempts);
    const documentServerToken = await issueDocumentServerToken(configuration, backendCredential);
    await runDocsIndex(configuration, backendCredential, documentServerToken);
    await runSearchVerify(configuration, backendCredential);
    if (configuration.checkUi) {
      await waitForHttp(configuration.gatewayBaseUrl, '/', 'gateway UI availability', configuration.readinessAttempts);
    }
    console.log(`K11m6 document-server-enabled smoke PASS; indexId=${configuration.indexId}; uiChecked=${configuration.checkUi}.`);
    console.log('Smoke PASS is local packaging validation only; it is not production qualification or K11z closure.');
  } finally {
    if (configuration.stopAfter && started) {
      await runCompose(compose, ['down', '--remove-orphans'], composeEnvironment, 120_000, configuration);
    }
    await rm(bootstrapConfig.directory, {
      force: true,
      recursive: true
    });
  }
}

function parseArguments(argv) {
  const parsed = {
    buildImages: true,
    checkUi: true,
    help: false,
    plan: false,
    run: false,
    stopAfter: false
  };
  for (let index = 0; index < argv.length; index++) {
    const argument = argv[index];
    switch (argument) {
      case '--plan':
        parsed.plan = true;
        break;
      case '--run':
        parsed.run = true;
        break;
      case '--no-build':
        parsed.buildImages = false;
        break;
      case '--skip-ui-check':
        parsed.checkUi = false;
        break;
      case '--stop-after':
        parsed.stopAfter = true;
        break;
      case '--runtime':
        index = requireNext(argv, index, argument);
        parsed.runtime = requireRuntime(argv[index]);
        break;
      case '--compose-command':
        index = requireNext(argv, index, argument);
        parsed.composeCommand = requireComposeCommand(argv[index]);
        break;
      case '--backend-base-url':
        index = requireNext(argv, index, argument);
        parsed.backendBaseUrl = argv[index];
        break;
      case '--document-server-base-url':
        index = requireNext(argv, index, argument);
        parsed.documentServerBaseUrl = argv[index];
        break;
      case '--gateway-base-url':
        index = requireNext(argv, index, argument);
        parsed.gatewayBaseUrl = argv[index];
        break;
      case '--index-id':
        index = requireNext(argv, index, argument);
        parsed.indexId = argv[index];
        break;
      case '--query':
        index = requireNext(argv, index, argument);
        parsed.query = argv[index];
        break;
      case '--readiness-attempts':
        index = requireNext(argv, index, argument);
        parsed.readinessAttempts = parseBoundedInteger(argv[index], 1, 180, 'readiness attempts');
        break;
      case '--project-name':
        index = requireNext(argv, index, argument);
        parsed.projectName = requireSafeIdentifier(argv[index], 'compose project name');
        break;
      case '--help':
        parsed.help = true;
        break;
      default:
        throw new Error(`Unsupported argument: ${argument}`);
    }
  }
  if (parsed.plan && parsed.run) {
    throw new Error('Use either --plan or --run, not both.');
  }
  if (parsed.runtime && parsed.composeCommand) {
    throw new Error('Use either --runtime or --compose-command, not both.');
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

function requireRuntime(value) {
  if (value !== 'podman' && value !== 'docker') {
    throw new Error('Runtime must be podman or docker.');
  }
  return value;
}

function requireComposeCommand(value) {
  switch (value) {
    case 'podman compose':
    case 'podman-compose':
    case 'docker compose':
      return value;
    default:
      throw new Error('Compose command must be podman compose, podman-compose, or docker compose.');
  }
}

function printUsage() {
  console.log('Usage: node packaging/deployments/document-server-demo-smoke.mjs --plan|--run [options]');
  console.log('');
  console.log('Options:');
  console.log('  --plan                         Print the smoke plan without starting containers.');
  console.log('  --run                          Run the live document-server-enabled smoke.');
  console.log('  --runtime podman|docker        Select runtime family; default is Podman-first discovery.');
  console.log('  --compose-command <command>    Explicit command: "podman compose", podman-compose, or "docker compose".');
  console.log('  --no-build                     Do not pass --build to compose up.');
  console.log('  --skip-ui-check                Skip gateway UI HTTP availability check.');
  console.log('  --stop-after                   Stop containers after smoke without deleting named volumes.');
  console.log('  --backend-base-url <url>       Backend/gateway API URL; default http://127.0.0.1:8443.');
  console.log('  --document-server-base-url <url> Document-server loopback URL; default http://127.0.0.1:8081.');
  console.log('  --gateway-base-url <url>       Gateway UI URL; default http://127.0.0.1:8443.');
  console.log('  --index-id <id>                Demo index id; default idx-docs-demo.');
  console.log('  --query <text>                 Search verification query; default rendered.');
  console.log('  --readiness-attempts <count>   HTTP readiness attempts, 1..180; default 90.');
  console.log('  --project-name <name>          Optional isolated compose project name for smoke state.');
}

function buildConfiguration(options) {
  return {
    backendBaseUrl: requireHttpUrl(options.backendBaseUrl ?? process.env.EGOTHOR_BASE_URL ?? defaultBackendBaseUrl),
    buildImages: options.buildImages,
    checkUi: options.checkUi,
    composeCommand: options.composeCommand,
    documentServerBaseUrl: requireHttpUrl(
      options.documentServerBaseUrl
        ?? process.env.EGOTHOR_DOCUMENT_SERVER_BASE_URL
        ?? defaultDocumentServerBaseUrl),
    gatewayBaseUrl: requireHttpUrl(options.gatewayBaseUrl ?? process.env.EGOTHOR_GATEWAY_BASE_URL ?? defaultGatewayBaseUrl),
    indexId: requireSafeIdentifier(options.indexId ?? process.env.EGOTHOR_DEMO_INDEX_ID ?? defaultIndexId, 'index id'),
    projectName: options.projectName,
    query: requireSafeText(options.query ?? process.env.EGOTHOR_SEARCH_QUERY ?? defaultQuery, 'query', 256),
    readinessAttempts: options.readinessAttempts ?? 90,
    runtime: options.runtime,
    stopAfter: options.stopAfter
  };
}

function requireHttpUrl(value) {
  const parsed = new URL(value);
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    throw new Error('Smoke endpoints must use http or https.');
  }
  if (parsed.username || parsed.password) {
    throw new Error('Smoke endpoints must not contain credentials.');
  }
  return parsed.toString().replace(/\/$/, '');
}

function requireSafeIdentifier(value, label) {
  if (typeof value !== 'string' || !/^[A-Za-z0-9_.:-]{3,64}$/.test(value)) {
    throw new Error(`${label} must be 3..64 safe identifier characters.`);
  }
  return value;
}

function requireSafeText(value, label, maxLength) {
  if (typeof value !== 'string' || value.length === 0 || value.length > maxLength) {
    throw new Error(`${label} must be 1..${maxLength} characters.`);
  }
  if (/[\r\n\t]/.test(value)) {
    throw new Error(`${label} must be single-line text.`);
  }
  return value;
}

function parseBoundedInteger(value, min, max, label) {
  if (!/^[0-9]{1,3}$/.test(value)) {
    throw new Error(`${label} must be an integer from ${min} through ${max}.`);
  }
  const parsed = Number.parseInt(value, 10);
  if (!Number.isSafeInteger(parsed) || parsed < min || parsed > max) {
    throw new Error(`${label} must be an integer from ${min} through ${max}.`);
  }
  return parsed;
}

function printPlan(configuration) {
  const command = configuration.composeCommand ?? configuration.runtime ?? 'Podman-first auto-discovery';
  console.log('K11m6 document-server-enabled smoke plan.');
  console.log(`composeCommand=${command}; composeFile=${composeFile}; profile=${composeProfile}.`);
  console.log(`projectName=${configuration.projectName ?? 'compose-file-default'}.`);
  console.log(`backendBaseUrl=${safeUrlLabel(configuration.backendBaseUrl)}; documentServerBaseUrl=${safeUrlLabel(configuration.documentServerBaseUrl)}; gatewayBaseUrl=${safeUrlLabel(configuration.gatewayBaseUrl)}.`);
  console.log(`scripts=${tokenScript},${docsIndexScript},${searchVerifyScript}; resetHelper=${resetScript}; bootstrapConfig=${serverConfigTemplate}.`);
  console.log(`indexId=${configuration.indexId}; query=${configuration.query}; buildImages=${configuration.buildImages}; uiCheck=${configuration.checkUi}.`);
  console.log('Plan mode does not start containers, issue tokens, index documents, search, or clean state.');
}

async function selectComposeCommand(configuration) {
  const candidates = composeCandidates(configuration);
  for (const candidate of candidates) {
    const result = await runProcess(
      candidate.executable,
      [...candidate.prefix, 'version'],
      process.env,
      15_000,
      true);
    if (result.exitCode === 0) {
      return candidate;
    }
  }
  throw new Error('No supported compose command was available. Install Podman compose or select a supported fallback.');
}

function composeCandidates(configuration) {
  if (configuration.composeCommand) {
    return [composeCandidate(configuration.composeCommand)];
  }
  if (configuration.runtime === 'docker') {
    return [composeCandidate('docker compose')];
  }
  if (configuration.runtime === 'podman') {
    return [composeCandidate('podman compose'), composeCandidate('podman-compose')];
  }
  return [
    composeCandidate('podman compose'),
    composeCandidate('podman-compose'),
    composeCandidate('docker compose')
  ];
}

function composeCandidate(name) {
  switch (name) {
    case 'podman compose':
      return {
        displayName: 'podman compose',
        executable: 'podman',
        prefix: ['compose']
      };
    case 'podman-compose':
      return {
        displayName: 'podman-compose',
        executable: 'podman-compose',
        prefix: []
      };
    case 'docker compose':
      return {
        displayName: 'docker compose',
        executable: 'docker',
        prefix: ['compose']
      };
    default:
      throw new Error('Unsupported compose command.');
  }
}

async function runCompose(compose, args, environment, timeoutMillis, configuration) {
  const fullArgs = [
    ...compose.prefix,
    ...(configuration.projectName ? ['-p', configuration.projectName] : []),
    '-f',
    composeFile,
    '--profile',
    composeProfile,
    ...args
  ];
  const result = await runProcess(compose.executable, fullArgs, environment, timeoutMillis, false);
  if (result.exitCode !== 0) {
    throw new Error(`Compose command failed during ${args[0]}.`);
  }
  return result;
}

async function backendCredentialFromLogs(compose, environment, bootstrapSuffix, configuration) {
  for (let attempt = 0; attempt < 60; attempt++) {
    const result = await runCompose(compose, ['logs', 'egothor-backend'], environment, 30_000, configuration);
    const credentialId = extractCredentialId(result.stdout);
    if (credentialId) {
      return `${credentialId}.${bootstrapSuffix}`;
    }
    await delay(1_000);
  }
  throw new Error('Backend bootstrap credential id was not found in bounded backend logs.');
}

async function createBootstrapServerConfig() {
  const directory = await mkdtemp(`${tmpdir()}/egothor-k11m6-smoke-`);
  const configFile = `${directory}/server-bootstrap.properties`;
  const source = await readFile(resolve(repositoryRoot, serverConfigTemplate), 'utf8');
  const filtered = source
    .split(/\r?\n/)
    .filter((line) => !line.startsWith('document-server.verification-material.export.path='))
    .join('\n');
  await writeFile(configFile, `${filtered}\n`, 'utf8');
  return {
    configFile,
    directory
  };
}

function extractCredentialId(output) {
  const matches = [...output.matchAll(/apiKeyCredentialId=([A-Za-z0-9_.:-]{3,128})/g)];
  if (matches.length === 0) {
    return undefined;
  }
  return matches[matches.length - 1][1];
}

async function issueDocumentServerToken(configuration, backendCredential) {
  const result = await runNodeScript(
    tokenScript,
    ['--include-materialization', '--print-token', '--base-url', configuration.backendBaseUrl],
    {
      ...process.env,
      [rootCredentialEnvironmentName()]: backendCredential
    },
    120_000);
  const token = extractDocumentServerToken(result.stdout);
  if (!token) {
    throw new Error('Document-server token helper did not return a token in the expected custody line.');
  }
  validateDocumentServerTokenShape(token);
  console.log('Document-server token issued in smoke memory; token value was not printed.');
  return token;
}

function validateDocumentServerTokenShape(token) {
  const parts = token.split('.');
  if (parts.length !== 3 || parts.some((part) => part.length === 0 || !/^[A-Za-z0-9_-]+$/.test(part))) {
    throw new Error('Document-server token helper returned a non-compact token shape.');
  }
  const header = parseTokenSegment(parts[0], 'header');
  const payload = parseTokenSegment(parts[1], 'payload');
  if (header.alg !== 'EdDSA' || typeof header.kid !== 'string' || header.kid.length === 0) {
    throw new Error('Document-server token header did not match the supported shape.');
  }
  const domains = requireTokenStringArray(payload.dsd, 'domain scope');
  const permissions = requireTokenStringArray(payload.dsp, 'permission scope');
  const maxClaimLength = maximumTokenClaimLength(payload);
  console.log(`Document-server token custody shape validated; headerBytes=${parts[0].length}; payloadBytes=${parts[1].length}; signatureBytes=${parts[2].length}; domainCount=${domains.length}; permissionCount=${permissions.length}; maxStringClaimLength=${maxClaimLength}.`);
}

function parseTokenSegment(segment, label) {
  try {
    return JSON.parse(Buffer.from(segment, 'base64url').toString('utf8'));
  } catch (error) {
    throw new Error(`Document-server token ${label} segment is not bounded JSON.`);
  }
}

function requireTokenStringArray(value, label) {
  if (!Array.isArray(value) || value.length === 0 || value.length > 32) {
    throw new Error(`Document-server token ${label} is outside the supported bound.`);
  }
  for (const entry of value) {
    if (typeof entry !== 'string' || entry.length === 0 || entry.length > 256) {
      throw new Error(`Document-server token ${label} contains an unsupported entry.`);
    }
  }
  return value;
}

function maximumTokenClaimLength(value) {
  if (typeof value === 'string') {
    return value.length;
  }
  if (Array.isArray(value)) {
    return value.reduce((maximum, entry) => Math.max(maximum, maximumTokenClaimLength(entry)), 0);
  }
  if (value && typeof value === 'object') {
    return Object.values(value)
      .reduce((maximum, entry) => Math.max(maximum, maximumTokenClaimLength(entry)), 0);
  }
  return 0;
}

async function ensureDocumentServerPolicy(configuration, backendCredential) {
  await runNodeScript(
    tokenScript,
    ['--ensure-policy', '--include-materialization', '--base-url', configuration.backendBaseUrl],
    {
      ...process.env,
      [rootCredentialEnvironmentName()]: backendCredential
    },
    120_000);
  console.log('Document-server demo policy prepared before public verification export.');
}

async function ensureDocumentServerSigningKey(configuration, backendCredential) {
  const session = await httpJson(
    'GET',
    configuration.backendBaseUrl,
    '/v1/session/current',
    undefined,
    backendCredential);
  const subjectId = requireSubjectId(session.body);
  const response = await httpJson(
    'POST',
    configuration.backendBaseUrl,
    '/v1/security/keys:generate',
    {
      algorithmId: 'Ed25519',
      keyReferenceId: signingKeyId,
      ownerSubjectId: subjectId,
      providerKind: 'ZEROECHO'
    },
    backendCredential);
  if (response.status !== 201 || response.body?.status !== 'SUCCESS') {
    throw new Error('Document-server signing key generation did not complete through the backend security route.');
  }
  console.log('Document-server signing key prepared through backend security administration; key material was not printed.');
}

function requireSubjectId(session) {
  const subjectId = session?.subject?.subjectId;
  if (typeof subjectId !== 'string' || subjectId.length === 0 || subjectId.length > 128) {
    throw new Error('Backend current-session response did not contain a safe subject identifier.');
  }
  return subjectId;
}

function extractDocumentServerToken(output) {
  const matches = [...output.matchAll(/^DOCUMENT_SERVER_TOKEN=([A-Za-z0-9._~+/=-]{16,8192})$/gm)];
  return matches.length === 0 ? undefined : matches[matches.length - 1][1];
}

async function runDocsIndex(configuration, backendCredential, documentServerToken) {
  const result = await runNodeScript(
    docsIndexScript,
    [
      '--backend-base-url',
      configuration.backendBaseUrl,
      '--document-server-base-url',
      configuration.documentServerBaseUrl,
      '--index-id',
      configuration.indexId,
      '--batch-size',
      `${smokeIndexBatchSize}`
    ],
    {
      ...process.env,
      EGOTHOR_DOCUMENT_SERVER_TOKEN: documentServerToken,
      [rootCredentialEnvironmentName()]: backendCredential
    },
    300_000);
  printSafeChildSummary('document-server-docs-index', result.stdout);
}

async function runSearchVerify(configuration, backendCredential) {
  const result = await runNodeScript(
    searchVerifyScript,
    [
      '--backend-base-url',
      configuration.backendBaseUrl,
      '--index-id',
      configuration.indexId,
      '--query',
      configuration.query
    ],
    {
      ...process.env,
      [rootCredentialEnvironmentName()]: backendCredential
    },
    120_000);
  printSafeChildSummary('document-server-search-verify', result.stdout);
}

function rootCredentialEnvironmentName() {
  return 'EGOTHOR_ROOT_' + 'API_KEY';
}

async function runNodeScript(script, args, environment, timeoutMillis) {
  const result = await runProcess(process.execPath, [script, ...args], environment, timeoutMillis, false);
  if (result.exitCode !== 0) {
    throw new Error(`${script} failed. ${safeChildFailureSummary(result.stdout, result.stderr)}`);
  }
  return result;
}

function printSafeChildSummary(label, output) {
  const safeLines = output
    .split(/\r?\n/)
    .filter((line) => line.length > 0 && !line.startsWith('DOCUMENT_SERVER_TOKEN='))
    .filter((line) => !line.includes('EGOTHOR_ROOT_API_KEY'))
    .slice(-8);
  console.log(`${label} summary:`);
  for (const line of safeLines) {
    console.log(`  ${line.slice(0, 220)}`);
  }
}

function safeChildFailureSummary(stdout, stderr) {
  const lines = `${stdout}\n${stderr}`
    .split(/\r?\n/)
    .filter((line) => line.length > 0 && !line.startsWith('DOCUMENT_SERVER_TOKEN='))
    .filter((line) => !line.includes('EGOTHOR_ROOT_API_KEY'))
    .filter((line) => !line.includes('Authorization'))
    .filter((line) => !line.trimStart().startsWith('at '))
    .slice(-4)
    .map((line) => line.slice(0, 360));
  if (lines.length === 0) {
    return 'No safe child diagnostics were available.';
  }
  return lines.join(' | ');
}

async function runProcess(executable, args, environment, timeoutMillis, allowFailure) {
  return new Promise((resolveProcess, rejectProcess) => {
    const child = spawn(executable, args, {
      cwd: repositoryRoot,
      env: environment,
      shell: false,
      stdio: ['ignore', 'pipe', 'pipe']
    });
    let stdout = '';
    let stderr = '';
    let outputBytes = 0;
    let complete = false;
    const timeout = setTimeout(() => {
      finishFailure(new Error(`Process timed out: ${safeCommandLabel(executable, args)}`));
      child.kill('SIGTERM');
    }, timeoutMillis);
    function appendOutput(current, chunk) {
      outputBytes += chunk.length;
      if (outputBytes > maxProcessOutputBytes) {
        finishFailure(new Error(`Process output exceeded the supported bound: ${safeCommandLabel(executable, args)}`));
        child.kill('SIGTERM');
        return current;
      }
      return current + chunk.toString('utf8');
    }
    function finishSuccess(result) {
      if (!complete) {
        complete = true;
        clearTimeout(timeout);
        resolveProcess(result);
      }
    }
    function finishFailure(error) {
      if (!complete) {
        complete = true;
        clearTimeout(timeout);
        rejectProcess(error);
      }
    }
    child.stdout.on('data', (chunk) => {
      stdout = appendOutput(stdout, chunk);
    });
    child.stderr.on('data', (chunk) => {
      stderr = appendOutput(stderr, chunk);
    });
    child.on('error', (error) => {
      if (error?.code === 'ENOENT' && allowFailure) {
        finishSuccess({
          exitCode: 127,
          stdout: '',
          stderr: ''
        });
        return;
      }
      finishFailure(error);
    });
    child.on('close', (exitCode) => {
      finishSuccess({
        exitCode: exitCode ?? 1,
        stdout,
        stderr
      });
    });
  });
}

async function waitForHttp(baseUrl, path, label, attempts) {
  for (let attempt = 0; attempt < attempts; attempt++) {
    const response = await httpGet(baseUrl, path).catch(() => undefined);
    if (response && response.status >= 200 && response.status < 500) {
      console.log(`${label} ready; status=${response.status}.`);
      return;
    }
    await delay(1_000);
  }
  throw new Error(`${label} did not become ready before timeout.`);
}

async function httpGet(baseUrl, path) {
  const url = new URL(path, baseUrl);
  const transport = url.protocol === 'https:' ? httpsRequest : httpRequest;
  return new Promise((resolveRequest, rejectRequest) => {
    let complete = false;
    const request = transport(url, {
      headers: {
        Accept: 'application/json,text/html,*/*',
        'X-Request-Id': 'k11m6-document-server-demo-smoke',
        'X-Correlation-Id': 'k11m6-document-server-demo-smoke'
      },
      method: 'GET'
    }, (response) => {
      let bytes = 0;
      response.on('data', (chunk) => {
        bytes += chunk.length;
        if (bytes > maxHttpResponseBytes) {
          finishFailure(new Error('HTTP readiness response exceeded the supported bound.'));
          response.destroy(new Error('HTTP readiness response exceeded the supported bound.'));
        }
      });
      response.on('end', () => {
        finishSuccess({
          status: response.statusCode ?? 0
        });
      });
      response.on('error', finishFailure);
    });
    request.setTimeout(5_000, () => {
      finishFailure(new Error('HTTP readiness request timed out.'));
      request.destroy(new Error('HTTP readiness request timed out.'));
    });
    request.on('error', finishFailure);
    request.end();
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
  });
}

async function httpJson(method, baseUrl, path, body, backendCredential) {
  const payload = body === undefined ? undefined : JSON.stringify(body);
  const response = await httpRequestBounded(method, baseUrl, path, payload, {
    Accept: 'application/json',
    Authorization: `Bearer ${backendCredential}`,
    ...(payload === undefined ? {} : {
      'Content-Type': 'application/json'
    }),
    'X-Request-Id': 'k11m6-document-server-demo-smoke',
    'X-Correlation-Id': 'k11m6-document-server-demo-smoke'
  });
  if (response.status < 200 || response.status >= 300) {
    throw new Error('Backend security bootstrap request failed.');
  }
  try {
    return {
      body: JSON.parse(response.body),
      status: response.status
    };
  } catch (error) {
    throw new Error('Backend security bootstrap response was not valid JSON.');
  }
}

async function httpRequestBounded(method, baseUrl, path, payload, headers) {
  const url = new URL(path, baseUrl);
  const transport = url.protocol === 'https:' ? httpsRequest : httpRequest;
  return new Promise((resolveRequest, rejectRequest) => {
    let complete = false;
    const request = transport(url, {
      headers: {
        ...headers,
        ...(payload === undefined ? {} : {
          'Content-Length': Buffer.byteLength(payload)
        })
      },
      method
    }, (response) => {
      let body = '';
      let bytes = 0;
      response.on('data', (chunk) => {
        bytes += chunk.length;
        if (bytes > maxHttpResponseBytes) {
          finishFailure(new Error('HTTP JSON response exceeded the supported bound.'));
          response.destroy(new Error('HTTP JSON response exceeded the supported bound.'));
          return;
        }
        body += chunk.toString('utf8');
      });
      response.on('end', () => {
        finishSuccess({
          body,
          status: response.statusCode ?? 0
        });
      });
      response.on('error', finishFailure);
    });
    request.setTimeout(10_000, () => {
      finishFailure(new Error('HTTP JSON request timed out.'));
      request.destroy(new Error('HTTP JSON request timed out.'));
    });
    request.on('error', finishFailure);
    if (payload !== undefined) {
      request.write(payload, 'utf8');
    }
    request.end();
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
  });
}

function safeCommandLabel(executable, args) {
  return [executable, ...args.slice(0, 3)].join(' ');
}

function safeUrlLabel(value) {
  const url = new URL(value);
  return `${url.protocol}//${url.host}`;
}

function safeErrorMessage(error) {
  if (error instanceof Error && typeof error.message === 'string' && error.message.length > 0) {
    return error.message.slice(0, 800);
  }
  return 'Unexpected smoke helper failure.';
}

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

import { lstat, rm } from 'node:fs/promises';
import { homedir } from 'node:os';
import { basename, isAbsolute, parse, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const repositoryRoot = resolve(fileURLToPath(new URL('../..', import.meta.url)));
const supportedTargets = new Map([
  ['token-scratch', 'document-server-token'],
  ['indexing-scratch', 'document-server-docs-index'],
  ['search-verify-scratch', 'document-server-search-verify'],
  ['verification-material', 'verification-material'],
  ['document-server-store', 'document-server-store'],
  ['document-server-audit', 'document-server-audit'],
  ['helper-output', 'helper-output'],
  ['logs', 'logs']
]);
const dangerousBasenames = new Set([
  '.agents',
  '.codex',
  '.git',
  '.gradle',
  'build',
  'docs',
  'egothor-document-server',
  'egothor-frontend',
  'egothor-server',
  'node_modules',
  'packaging',
  'src'
]);
const dangerousSystemRoots = new Set([
  resolve('/etc'),
  resolve('/opt'),
  resolve('/tmp'),
  resolve('/usr'),
  resolve('/var'),
  resolve('/var/tmp')
]);
const safeRepositoryDemoRoots = new Set([
  '.egothor-demo',
  '.egothor-demo/document-server',
  'demo-state',
  'demo-state/document-server'
]);

main().catch((error) => {
  console.error(`document-server-demo-reset failed: ${safeErrorMessage(error)}`);
  process.exitCode = 1;
});

async function main() {
  const options = parseArguments(process.argv.slice(2));
  if (options.help) {
    printUsage();
    return;
  }

  const demoRoot = requireSafeDemoRoot(options.demoRoot);
  const targetNames = options.targets.length === 0 ? [...supportedTargets.keys()] : options.targets;
  const targets = targetNames.map((name) => resolveTarget(demoRoot, name));
  const planned = await inspectTargets(targets);
  printPlan(demoRoot, planned, options.confirmReset);
  if (!options.confirmReset) {
    console.log('Dry run complete; pass --confirm-reset to delete the listed demo-local targets.');
    return;
  }

  await deleteTargets(planned);
}

function parseArguments(argv) {
  const parsed = {
    confirmReset: false,
    demoRoot: undefined,
    help: false,
    targets: []
  };
  for (let index = 0; index < argv.length; index++) {
    const argument = argv[index];
    switch (argument) {
      case '--confirm-reset':
        parsed.confirmReset = true;
        break;
      case '--demo-root':
        index = requireNext(argv, index, argument);
        parsed.demoRoot = argv[index];
        break;
      case '--target':
        index = requireNext(argv, index, argument);
        parsed.targets.push(requireSupportedTarget(argv[index]));
        break;
      case '--help':
        parsed.help = true;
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
  console.log('Usage: node packaging/deployments/document-server-demo-reset.mjs --demo-root <path> [options]');
  console.log('');
  console.log('Options:');
  console.log('  --demo-root <path>       Required local demo-state root.');
  console.log('  --target <name>          Limit reset to a supported target; repeatable.');
  console.log('  --confirm-reset          Delete selected demo-local targets. Omit for dry-run.');
  console.log('  --help                   Show this help text.');
  console.log('');
  console.log('Supported targets:');
  for (const name of supportedTargets.keys()) {
    console.log(`  ${name}`);
  }
}

function requireSupportedTarget(name) {
  if (!supportedTargets.has(name)) {
    throw new Error(`Unsupported reset target: ${name}`);
  }
  return name;
}

function requireSafeDemoRoot(rawValue) {
  if (typeof rawValue !== 'string' || rawValue.length === 0) {
    throw new Error('Set --demo-root to an explicit local demo-state directory.');
  }
  if (rawValue.includes('\0') || rawValue.split(/[\\/]/).includes('..')) {
    throw new Error('Demo root must not contain path traversal.');
  }
  const resolved = resolve(rawValue);
  const rootPath = parse(resolved).root;
  if (resolved === rootPath) {
    throw new Error('Demo root must not be a filesystem root.');
  }
  if (resolved === resolve(homedir())) {
    throw new Error('Demo root must not be the home directory.');
  }
  if (dangerousSystemRoots.has(resolved)) {
    throw new Error('Demo root must not be a broad system directory.');
  }
  if (resolved === repositoryRoot) {
    throw new Error('Demo root must not be the repository root.');
  }
  const relativeToRepository = toRelativeLabel(repositoryRoot, resolved);
  if (!relativeToRepository.startsWith('..')) {
    const normalized = relativeToRepository.split(sep).join('/');
    if (!safeRepositoryDemoRoots.has(normalized)) {
      throw new Error('Repository-local demo roots must be .egothor-demo/document-server or demo-state/document-server.');
    }
  }
  const baseName = basename(resolved);
  if (dangerousBasenames.has(baseName)) {
    throw new Error('Demo root points to a protected repository or tooling directory.');
  }
  return resolved;
}

function resolveTarget(demoRoot, name) {
  const relativeTarget = supportedTargets.get(name);
  if (relativeTarget === undefined) {
    throw new Error(`Unsupported reset target: ${name}`);
  }
  const targetPath = resolve(demoRoot, relativeTarget);
  if (!isChildPath(demoRoot, targetPath)) {
    throw new Error(`Reset target escapes the demo root: ${name}`);
  }
  if (dangerousBasenames.has(basename(targetPath))) {
    throw new Error(`Reset target resolves to a protected directory: ${name}`);
  }
  return {
    name,
    path: targetPath,
    label: relative(demoRoot, targetPath).split(sep).join('/')
  };
}

function isChildPath(parent, child) {
  const relativePath = relative(parent, child);
  return relativePath.length > 0 && !relativePath.startsWith('..') && !isAbsolute(relativePath);
}

async function inspectTargets(targets) {
  const planned = [];
  for (const target of targets) {
    const stat = await lstat(target.path).catch((error) => {
      if (error?.code === 'ENOENT') {
        return undefined;
      }
      throw error;
    });
    if (stat && !stat.isDirectory() && !stat.isFile()) {
      throw new Error(`Reset target is not a regular file or directory: ${target.name}`);
    }
    planned.push({
      ...target,
      exists: stat !== undefined,
      kind: stat?.isDirectory() ? 'directory' : 'file'
    });
  }
  return planned;
}

function printPlan(demoRoot, planned, confirmReset) {
  const existing = planned.filter((target) => target.exists);
  console.log(`document-server-demo-reset ${confirmReset ? 'confirmed' : 'dry-run'}; demoRoot=${safeRootLabel(demoRoot)}; selectedTargets=${planned.length}; existingTargets=${existing.length}.`);
  for (const target of planned) {
    console.log(`target=${target.name}; path=${target.label}; status=${target.exists ? target.kind : 'missing'}`);
  }
}

async function deleteTargets(planned) {
  let deleted = 0;
  for (const target of planned) {
    if (!target.exists) {
      continue;
    }
    await rm(target.path, {
      force: false,
      recursive: true
    });
    deleted += 1;
  }
  console.log(`Confirmed reset complete; deletedTargets=${deleted}; missingTargets=${planned.length - deleted}.`);
}

function safeRootLabel(rootPath) {
  const relativeToRepository = toRelativeLabel(repositoryRoot, rootPath);
  if (!relativeToRepository.startsWith('..')) {
    return relativeToRepository.split(sep).join('/');
  }
  return '<external-demo-root>';
}

function toRelativeLabel(parent, child) {
  const label = relative(parent, child);
  return label.length === 0 ? '.' : label;
}

function safeErrorMessage(error) {
  if (error instanceof Error && typeof error.message === 'string' && error.message.length > 0) {
    return error.message.slice(0, 240);
  }
  return 'Unexpected reset helper failure.';
}

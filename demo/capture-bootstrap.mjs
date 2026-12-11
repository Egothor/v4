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

/** Saves only the non-secret bootstrap credential ID for later local demo steps. */
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { compose, demoRoot, loadConfig, run } from './lib.mjs';

await run(async () => {
  const config = loadConfig();
  const stateDirectory = resolve(demoRoot, '.state');
  const idFile = resolve(stateDirectory, 'bootstrap-id');
  mkdirSync(stateDirectory, { recursive: true, mode: 0o700 });
  try {
    const existing = readFileSync(idFile, 'utf8').trim();
    if (/^api-key-[a-zA-Z0-9-]+$/.test(existing)) {
      console.log(`Bootstrap credential ID retained: ${existing}`);
      return;
    }
    throw new Error('Stored bootstrap credential ID is invalid.');
  } catch (error) {
    if (error.code !== 'ENOENT') throw error;
  }
  for (let attempt = 0; attempt < 30; attempt++) {
    const output = compose(config, ['logs', 'egothor-backend']);
    const id = /apiKeyCredentialId=(api-key-[a-zA-Z0-9-]+)/.exec(output)?.[1];
    if (id) {
      writeFileSync(idFile, `${id}\n`, { mode: 0o600, flag: 'wx' });
      console.log(`Bootstrap credential ID: ${id}`);
      return;
    }
    await delay(1000);
  }
  throw new Error('Bootstrap credential ID was not observed; inspect backend readiness.');
});

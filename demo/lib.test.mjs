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
import { createServer } from 'node:http';
import { test } from 'node:test';
import { api, compose, loadConfig, rank, rootApiKey, run } from './lib.mjs';

test('configuration and rank boundaries are explicit', () => {
  const config = loadConfig();
  assert.equal(config.indexes.length, 3);
  assert.equal(rank('clearance', 'PUBLIC'), 1);
  assert.equal(rank('integrity', 'HIGH'), 100);
  assert.throws(() => rank('integrity', 'UNLISTED'));
});

test('root API key stays in operator custody and compose failures are bounded', async () => {
  const config = loadConfig();
  const previous = process.env.EGOTHOR_ROOT_API_KEY;
  process.env.EGOTHOR_ROOT_API_KEY = 'test-secret';
  try {
    assert.equal(rootApiKey(config), 'test-secret');
    assert.throws(() => compose(config, ['unsupported-demo-command']), /podman-compose/);
    await run(async () => {});
  } finally {
    if (previous === undefined) delete process.env.EGOTHOR_ROOT_API_KEY;
    else process.env.EGOTHOR_ROOT_API_KEY = previous;
  }
});

test('API helper sends bearer auth and bounds errors over a real local HTTP connection', async () => {
  const server = createServer((request, response) => {
    assert.equal(request.headers.authorization, 'Bearer test-secret');
    response.setHeader('content-type', 'application/json');
    if (request.url === '/v1/ok') {
      response.end('{"status":"SUCCESS"}');
    } else {
      response.statusCode = 403;
      response.end('{"error":{"code":"DENIED","private":"must not appear"}}');
    }
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  try {
    const config = { deployment: { port: server.address().port } };
    assert.equal((await api(config, 'test-secret', 'GET', '/v1/ok')).status, 'SUCCESS');
    await assert.rejects(api(config, 'test-secret', 'GET', '/v1/deny'), (error) => {
      assert.match(error.message, /403 \(DENIED\)/);
      assert.doesNotMatch(error.message, /must not appear|test-secret/);
      return true;
    });
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
});

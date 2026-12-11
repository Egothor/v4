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

/**
 * Loopback fault fixture for the Local Indexer resume walkthrough.
 * Run with Node.js 22+ after starting the disposable backend on port 18868.
 * Accepts only the fixture upload route. By default it rejects the second request before
 * forwarding. With --lose-second-response it lets that request commit, then drops the response.
 */
import { createServer, request } from 'node:http';

const route = '/v1/indexes/idx-resume-demo/document-sources:stream';
const loseSecondResponse = process.argv[2] === '--lose-second-response';
if (process.argv.length > 2 && (!loseSecondResponse || process.argv.length !== 3)) {
  process.stderr.write('Usage: node indexer-resume-gateway.mjs [--lose-second-response]\n');
  process.exit(2);
}
let attempts = 0;

const gateway = createServer((incoming, outgoing) => {
  if (incoming.method !== 'POST' || incoming.url !== route) {
    incoming.resume();
    outgoing.writeHead(404).end();
    return;
  }

  const attempt = ++attempts;
  if (attempt === 2 && !loseSecondResponse) {
    incoming.resume();
    process.stdout.write('request 2: injected HTTP 503 before forwarding\n');
    outgoing.writeHead(503, { 'Content-Type': 'application/json' }).end('{}');
    return;
  }

  const headers = {};
  for (const name of ['authorization', 'content-type', 'content-length', 'content-encoding']) {
    if (incoming.headers[name] !== undefined) {
      headers[name] = incoming.headers[name];
    }
  }
  const upstream = request({
    hostname: '127.0.0.1',
    port: 18868,
    path: route,
    method: 'POST',
    headers
  }, (response) => {
    if (attempt === 2 && loseSecondResponse && response.statusCode === 202) {
      response.once('end', () => {
        process.stdout.write('request 2: backend HTTP 202, response dropped\n');
        outgoing.destroy();
      });
      response.on('error', () => outgoing.destroy());
      response.resume();
      return;
    }
    process.stdout.write('request ' + attempt + ': backend HTTP ' + response.statusCode + '\n');
    outgoing.writeHead(response.statusCode, response.headers);
    response.pipe(outgoing);
  });
  upstream.on('error', () => {
    if (outgoing.headersSent) {
      outgoing.destroy();
    } else {
      outgoing.writeHead(502).end();
    }
  });
  incoming.pipe(upstream);
});

gateway.listen(18869, '127.0.0.1', () => {
  process.stdout.write('Resume fixture listening on http://127.0.0.1:18869\n');
});

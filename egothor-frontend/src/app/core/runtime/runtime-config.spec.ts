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
import { describe, it } from 'node:test';

import {
  defaultRuntimeConfig,
  parseRuntimeConfig
} from './runtime-config';

describe('runtime frontend config', () => {
  it('accepts bounded non-secret deployment metadata', () => {
    assert.deepEqual(parseRuntimeConfig({
      schema: 'egothor.runtime-config.v1',
      deploymentName: 'EGOTHOR v4 regulated gateway',
      documentationLinks: [
        {
          label: 'Operator guide',
          href: '/docs/operator-guide.html'
        },
        {
          label: 'Example documentation',
          href: 'https://docs.example.com/egothor'
        }
      ]
    }), {
      schema: 'egothor.runtime-config.v1',
      deploymentName: 'EGOTHOR v4 regulated gateway',
      documentationLinks: [
        {
          label: 'Operator guide',
          href: '/docs/operator-guide.html'
        },
        {
          label: 'Example documentation',
          href: 'https://docs.example.com/egothor'
        }
      ]
    });
  });

  it('falls back safely when the config is missing or malformed', () => {
    assert.deepEqual(parseRuntimeConfig(undefined), defaultRuntimeConfig);
    assert.deepEqual(parseRuntimeConfig({
      schema: 'unexpected',
      deploymentName: 'Ignored'
    }), defaultRuntimeConfig);
  });

  it('rejects secret-like runtime config values', () => {
    assert.deepEqual(parseRuntimeConfig({
      schema: 'egothor.runtime-config.v1',
      deploymentName: 'secret placeholder',
      documentationLinks: [
        {
          label: 'API key',
          href: '/docs/operator-guide.html'
        },
        {
          label: 'Operator guide',
          href: 'https://malicious.example.invalid/egothor'
        }
      ]
    }), defaultRuntimeConfig);
  });
});

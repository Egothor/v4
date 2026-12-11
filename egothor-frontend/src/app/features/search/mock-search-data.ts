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

import {
  DisplaySearchResult,
  MockSearchHit,
  displaySearchResult,
  searchResultMetadataProfile
} from './search-result-display';

const mockHits: readonly MockSearchHit[] = [
  {
    hitKey: 'hit-001',
    documentKey: 'public-overview',
    metadata: {
      schema: searchResultMetadataProfile,
      url: '/docs/overview',
      title: 'EGOTHOR public overview',
      description: 'Mock result using the Iota display metadata profile and a same-origin relative URL.',
      source: 'Development scaffold',
      modifiedAt: '2026-06-14',
      contentType: 'text/html'
    }
  },
  {
    hitKey: 'hit-002',
    documentKey: 'operator-notes',
    metadata: {
      schema: searchResultMetadataProfile,
      url: 'https://example.invalid/egothor/operator-notes',
      title: 'Operator indexing notes',
      description: 'Mock result showing safe external HTTPS URL handling for future indexed metadata.',
      source: 'Development scaffold',
      modifiedAt: '2026-06-14',
      contentType: 'text/markdown'
    }
  },
  {
    hitKey: 'hit-003',
    documentKey: 'fallback-document',
    metadata: {
      schema: 'unknown-profile',
      url: 'javascript:alert(1)',
      description: '<strong>unsafe mock description</strong>'
    }
  }
];

export function mockDisplayResults(): readonly DisplaySearchResult[] {
  return mockHits.map(displaySearchResult);
}

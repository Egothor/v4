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
  documentServerResultCardProfile,
  allowedDisplayUrl,
  displaySearchResult,
  searchResultMetadataProfile,
  searchResultMetadataProfileV2
} from './search-result-display';

describe('search result display metadata', () => {
  it('allows HTTPS and same-origin relative URLs only', () => {
    assert.equal(allowedDisplayUrl('https://example.invalid/result'), 'https://example.invalid/result');
    assert.equal(allowedDisplayUrl('/local/result'), '/local/result');
    assert.equal(allowedDisplayUrl('http://example.invalid/result'), undefined);
    assert.equal(allowedDisplayUrl('javascript:alert(1)'), undefined);
    assert.equal(allowedDisplayUrl('//example.invalid/result'), undefined);
  });

  it('renders compatible metadata with a clickable title', () => {
    const result = displaySearchResult({
      rank: 1,
      fallbackText: 'Result 1',
      displayMetadata: {
        state: 'AVAILABLE',
        profile: searchResultMetadataProfile,
        url: '/doc/1',
        title: 'Safe title',
        description: 'Safe description',
        source: 'Safe source'
      }
    });

    assert.equal(result.rank, 1);
    assert.equal(result.titleText, 'Safe title');
    assert.equal(result.descriptionText, 'Safe description');
    assert.equal(result.sourceText, 'Safe source');
    assert.equal(result.clickableUrl, '/doc/1');
    assert.equal(result.fallbackUsed, false);
  });

  it('renders v2 metadata produced by demo documentation indexing', () => {
    const result = displaySearchResult({
      rank: 1,
      fallbackText: 'Result 1',
      documentKeyMarker: 'DOCUMENT_KEY_PRESENT',
      displayMetadata: {
        state: 'AVAILABLE',
        profile: searchResultMetadataProfileV2,
        title: 'Architecture overview',
        description: 'Bounded documentation summary',
        source: 'docs/architecture/overview.md',
        contentType: 'text/markdown'
      }
    });

    assert.equal(result.titleText, 'Architecture overview');
    assert.equal(result.descriptionText, 'Bounded documentation summary');
    assert.equal(result.sourceText, 'docs/architecture/overview.md');
    assert.equal(result.contentTypeText, 'text/markdown');
    assert.equal(result.documentKeyMarkerText, undefined);
    assert.equal(result.fallbackUsed, false);
  });

  it('renders fallback text when metadata is not returned', () => {
    const result = displaySearchResult({
      rank: 2,
      fallbackText: 'Result 2',
      documentKeyMarker: 'DOCUMENT_KEY_PRESENT',
      displayMetadata: {
        state: 'NOT_RETURNED'
      }
    });

    assert.equal(result.titleText, 'Ranked document 2');
    assert.equal(result.descriptionText, undefined);
    assert.equal(result.clickableUrl, undefined);
    assert.equal(result.fallbackUsed, true);
    assert.equal(result.metadataNotice, 'Additional display metadata is not available.');
    assert.equal(result.documentKeyMarkerText, undefined);
  });

  it('keeps unsafe or missing URLs non-clickable', () => {
    const unsafe = displaySearchResult({
      rank: 3,
      fallbackText: 'Result 3',
      displayMetadata: {
        state: 'AVAILABLE',
        profile: searchResultMetadataProfile,
        url: 'javascript:alert(1)',
        title: 'Safe title',
        description: '<em>rendered as text only</em>'
      }
    });
    const missing = displaySearchResult({
      rank: 4,
      fallbackText: 'Result 4',
      displayMetadata: {
        state: 'AVAILABLE',
        profile: searchResultMetadataProfile,
        title: 'Title without URL'
      }
    });

    assert.equal(unsafe.titleText, 'Safe title');
    assert.equal(unsafe.descriptionText, '<em>rendered as text only</em>');
    assert.equal(unsafe.clickableUrl, undefined);
    assert.equal(missing.titleText, 'Title without URL');
    assert.equal(missing.clickableUrl, undefined);
  });

  it('renders document-server result-card fallback and explicit unavailable statuses', () => {
    const result = displaySearchResult({
      rank: 5,
      fallbackText: 'Result 5',
      documentKeyMarker: 'DOCUMENT_KEY_PRESENT',
      displayMetadata: {
        state: 'AVAILABLE',
        profile: documentServerResultCardProfile,
        source: 'sha256:0123456789abcdef'
      },
      documentServerResultCard: {
        state: 'MATERIALIZED',
        status: 'MATERIALIZED',
        reason: 'NONE',
        sourceKeyFingerprint: 'sha256:0123456789abcdef',
        resultCard: {
          title: {
            status: 'UNAVAILABLE'
          },
          url: {
            status: 'UNAVAILABLE'
          },
          description: {
            status: 'UNAVAILABLE'
          },
          snippetStatus: 'NO_PROJECTION',
          snippetReason: 'NO_SAFE_PROJECTION',
          snippetText: {
            status: 'UNAVAILABLE'
          }
        }
      }
    });

    assert.equal(result.titleText, 'Ranked document 5');
    assert.equal(result.sourceText, 'sha256:0123456789abcdef');
    assert.equal(result.clickableUrl, undefined);
    assert.equal(result.fallbackUsed, true);
    assert.equal(
      result.resultCardNotice,
      'Document-server result card materialized; rich fields are unavailable and no safe snippet projection exists.'
    );
    assert.equal(result.documentKeyMarkerText, undefined);
  });
});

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

import { SearchDisplayMetadata, SearchHit } from '../../core/api/public-backend-api.service';

export const searchResultMetadataProfile = 'egothor.search-result.v1';
export const searchResultMetadataProfileV2 = 'egothor.search-result.v2';
export const documentServerResultCardProfile = 'egothor.document-server-result-card.v1';

/** Safe result-card fields derived only from a disclosed server hit. */
export interface DisplaySearchResult {
  readonly rank: number;
  readonly score?: string | number;
  readonly titleText: string;
  readonly descriptionText?: string;
  readonly sourceText?: string;
  readonly modifiedAtText?: string;
  readonly contentTypeText?: string;
  readonly clickableUrl?: string;
  readonly fallbackUsed: boolean;
  readonly metadataNotice?: string;
  readonly resultCardNotice?: string;
  readonly documentKeyMarkerText?: string;
}

export function displaySearchResult(hit: SearchHit): DisplaySearchResult {
  const metadata = hit.displayMetadata;
  const metadataAvailable = isAvailableSearchMetadata(metadata);
  const title = metadataAvailable ? metadata.title : undefined;
  const description = metadataAvailable ? metadata.description : undefined;
  const url = metadataAvailable ? allowedDisplayUrl(metadata.url) : undefined;
  const source = metadataAvailable ? metadata.source : undefined;
  const modifiedAt = metadataAvailable ? metadata.modifiedAt : undefined;
  const contentType = metadataAvailable ? metadata.contentType : undefined;
  const fallbackTitle = fallbackTitleText(hit);
  const fallbackUsed = !title;

  return {
    rank: hit.rank,
    score: hit.score,
    titleText: title ?? fallbackTitle,
    descriptionText: description,
    sourceText: source,
    modifiedAtText: modifiedAt,
    contentTypeText: contentType,
    clickableUrl: url,
    fallbackUsed,
    metadataNotice: metadataNotice(metadata),
    resultCardNotice: resultCardNotice(hit),
    documentKeyMarkerText: documentKeyText(hit)
  };
}

export function allowedDisplayUrl(value: unknown): string | undefined {
  const candidate = safeText(value, 2048);
  if (!candidate) {
    return undefined;
  }

  if (candidate.startsWith('/') && !candidate.startsWith('//') && !candidate.includes('\\')) {
    return candidate;
  }

  try {
    const parsed = new URL(candidate);
    if (parsed.protocol === 'https:') {
      return parsed.toString();
    }
  } catch {
    return undefined;
  }

  return undefined;
}

function isAvailableSearchMetadata(metadata: SearchDisplayMetadata): boolean {
  return metadata.state === 'AVAILABLE'
      && (metadata.profile === searchResultMetadataProfile
      || metadata.profile === searchResultMetadataProfileV2
      || metadata.profile === documentServerResultCardProfile);
}

function metadataNotice(metadata: SearchDisplayMetadata): string | undefined {
  if (metadata.state === 'AVAILABLE') {
    return undefined;
  }
  if (metadata.state === 'NOT_RETURNED'
      || metadata.state === 'ABSENT'
      || metadata.state === 'UNSUPPORTED_FORMAT'
      || metadata.state === 'MALFORMED'
      || metadata.state === 'UNSUPPORTED_SCHEMA') {
    return 'Additional display metadata is not available.';
  }
  return undefined;
}

function resultCardNotice(hit: SearchHit): string | undefined {
  const resultCard = hit.documentServerResultCard;
  if (resultCard?.state !== 'MATERIALIZED') {
    return undefined;
  }
  const card = resultCard.resultCard;
  const unavailable = [
    card?.title,
    card?.url,
    card?.description,
    card?.storedAt,
    card?.contentType
  ].some((field) => field?.status === 'UNAVAILABLE');
  if (card?.snippetStatus === 'NO_PROJECTION') {
    return unavailable
      ? 'Document-server result card materialized; rich fields are unavailable and no safe snippet projection exists.'
      : 'Document-server result card materialized; no safe snippet projection exists.';
  }
  if (unavailable) {
    return 'Document-server result card materialized with unavailable rich fields.';
  }
  return undefined;
}

function safeText(value: unknown, maxLength: number): string | undefined {
  if (typeof value !== 'string') {
    return undefined;
  }

  const trimmed = value.trim();
  if (trimmed.length === 0) {
    return undefined;
  }

  if (trimmed.length > maxLength) {
    return trimmed.slice(0, maxLength);
  }

  return trimmed;
}

function fallbackTitleText(hit: SearchHit): string {
  const fallback = safeText(hit.fallbackText, 160);
  if (fallback && !genericFallbackText(fallback)) {
    return fallback;
  }
  if (hit.documentKeyMarker === 'DOCUMENT_KEY_PRESENT') {
    return `Ranked document ${hit.rank}`;
  }
  return fallback ?? `Result ${hit.rank}`;
}

function documentKeyText(hit: SearchHit): string | undefined {
  const fallback = safeText(hit.fallbackText, 160);
  if (fallback && !genericFallbackText(fallback)) {
    return fallback;
  }
  return undefined;
}

function genericFallbackText(value: string): boolean {
  return /^result\s+\d+$/iu.test(value) || value === 'Fallback representation';
}

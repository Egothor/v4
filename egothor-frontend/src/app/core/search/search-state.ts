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

import { ApiResult, RedactedError } from '../errors/redacted-error';
import { FrontendIndexOption } from '../indexes/index-list-state';
import { SearchResponse } from '../api/public-backend-api.service';

/** Default result-window size for the search form. */
export const defaultSearchLimit = 10;
/** Maximum result rank exposed by the browser pagination controls. */
export const maximumSearchVisibleResults = 100;

/** Canonical target, query and global page window for one search request. */
export interface SearchExecutionRequest {
  readonly indexId: string;
  readonly targetKind?: 'PHYSICAL_INDEX' | 'META_INDEX';
  readonly query: string;
  readonly offset: number;
  readonly limit: number;
}

/** State that drives the visible search form, response window, and failure views. */
export type FrontendSearchState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
      readonly request: SearchExecutionRequest;
    }
  | {
      readonly kind: 'success';
      readonly request: SearchExecutionRequest;
      readonly response: SearchResponse;
      readonly canPrevious: boolean;
      readonly canNext: boolean;
      readonly totalCountText?: string;
    }
  | {
      readonly kind: 'empty';
      readonly request: SearchExecutionRequest;
      readonly response: SearchResponse;
      readonly canPrevious: boolean;
      readonly totalCountText?: string;
    }
  | {
      readonly kind: 'validationError';
      readonly message: string;
    }
  | {
      readonly kind: 'backendError';
      readonly error: RedactedError;
    }
  | {
      readonly kind: 'staleWindow';
      readonly request: SearchExecutionRequest;
      readonly error: RedactedError;
    }
  | {
      readonly kind: 'unavailable';
      readonly error: RedactedError;
    };

/** State before submission or after the currently visible response is cleared. */
export const idleSearchState: FrontendSearchState = {
  kind: 'idle'
};

/** User-selected search target and optional requested page. */
export interface SearchExecutionInput {
  readonly selectedIndex?: FrontendIndexOption;
  readonly query: string;
  readonly offset?: number;
  readonly limit?: number;
  readonly pageToken?: string;
}

/**
 * Validates and normalizes a search form submission.
 * @param input - Selected target, query text, and optional result window.
 * @returns A normalized execution request or a validation message.
 */
export function requestFromInput(input: SearchExecutionInput): SearchExecutionRequest | string {
  if (!input.selectedIndex) {
    return 'Select an available index before searching.';
  }
  if (!input.selectedIndex.maySearch) {
    return 'The selected index is not searchable at the current authentication or assurance level.';
  }

  const query = input.query.trim();
  if (query.length === 0) {
    return 'Enter a search query.';
  }

  const offset = input.offset ?? 0;
  const limit = input.limit ?? defaultSearchLimit;
  if (!Number.isInteger(offset) || offset < 0 || !Number.isInteger(limit) || limit < 1) {
    return 'The requested result window is not valid.';
  }

  return {
    indexId: input.selectedIndex.id,
    ...(input.selectedIndex.kind ? { targetKind: input.selectedIndex.kind } : {}),
    query,
    offset,
    limit
  };
}

/**
 * Maps an API result to the corresponding browser state.
 * @param request - The request that produced the result.
 * @param result - The backend response or redacted transport error.
 * @returns The state for displaying the result, empty window, or failure.
 */
export function searchStateFromResult(
  request: SearchExecutionRequest,
  result: ApiResult<SearchResponse>
): FrontendSearchState {
  if (!result.ok) {
    if (result.statusCode === 409 && result.error.errorCode === 'STALE_SEARCH_WINDOW') {
      return { kind: 'staleWindow', request, error: result.error };
    }
    if (result.error.category === 'backendUnavailable' || result.statusCode === 0) {
      return {
        kind: 'unavailable',
        error: result.error
      };
    }
    return {
      kind: 'backendError',
      error: result.error
    };
  }

  const response = result.body;
  const common = {
    request,
    response,
    canPrevious: request.offset > 0,
    totalCountText: totalCountText(response)
  };

  if (response.hits.length === 0) {
    return {
      kind: 'empty',
      ...common
    };
  }

  return {
    kind: 'success',
    ...common,
    canNext: canMoveNext(request, response)
  };
}

/**
 * Determines whether the current response allows another page.
 * @param request - The selected target and current window.
 * @param response - The result page and its available count evidence.
 * @returns Whether the client can offer the next window.
 */
export function canMoveNext(request: SearchExecutionRequest, response: SearchResponse): boolean {
  if (request.offset + request.limit >= maximumSearchVisibleResults) {
    return false;
  }
  if (response.totalCountDisclosure !== 'NOT_DISCLOSED' && response.totalCount !== undefined) {
    return request.offset + response.returnedCount < response.totalCount;
  }
  return response.returnedCount === request.limit
      && request.offset + request.limit < response.resultWindowLimit;
}

/**
 * Reads the offset for the next eligible page.
 * @param state - The current search state.
 * @returns The next offset or undefined if the client cannot advance.
 */
export function nextOffset(state: FrontendSearchState): number | undefined {
  if (state.kind !== 'success' || !state.canNext) {
    return undefined;
  }
  return state.request.offset + state.request.limit;
}

/**
 * Reads the offset for the previous eligible page.
 * @param state - The current search state.
 * @returns The previous offset or undefined if the client cannot move back.
 */
export function previousOffset(state: FrontendSearchState): number | undefined {
  if ((state.kind !== 'success' && state.kind !== 'empty') || !state.canPrevious) {
    return undefined;
  }
  return Math.max(0, state.request.offset - state.request.limit);
}

function totalCountText(response: SearchResponse): string | undefined {
  if (response.totalCountDisclosure === 'NOT_DISCLOSED' || response.totalCount === undefined) {
    return undefined;
  }
  if (response.totalCountDisclosure === 'REPORTED') {
    return response.totalCount === 1 ? '1 result' : `${response.totalCount} results`;
  }
  return `${response.totalCountDisclosure.toLowerCase()} result count: ${response.totalCount}`;
}

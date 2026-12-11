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
import {
  IndexListResponse, SearchTargetListResponse, SearchUnavailableReason, VisibleIndexSummary
} from '../api/public-backend-api.service';

export type FrontendIndexListState =
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly indexes: readonly FrontendIndexOption[];
    }
  | {
      readonly kind: 'unavailable';
      readonly error: RedactedError;
    };

/** A selectable server-authorized target with its explicit physical or group kind. */
export interface FrontendIndexOption {
  readonly kind?: 'PHYSICAL_INDEX' | 'META_INDEX';
  readonly id: string;
  readonly label: string;
  readonly state: string;
  readonly maySearch: boolean;
  readonly unavailableReason?: SearchUnavailableReason;
  readonly unavailableText?: string;
}

/**
 * Projects a server-authorized target list without exposing physical membership.
 *
 * @param result validated API result from the target endpoint
 * @returns ready or unavailable UI state
 */
export function searchTargetStateFromResult(result: ApiResult<SearchTargetListResponse>): FrontendIndexListState {
  if (!result.ok) {
    return { kind: 'unavailable', error: result.error };
  }
  return {
    kind: 'ready',
    indexes: result.body.targets.map((target) => ({
      kind: target.kind,
      id: target.id,
      label: target.label,
      state: 'AVAILABLE',
      maySearch: true
    }))
  };
}

export const loadingIndexListState: FrontendIndexListState = {
  kind: 'loading'
};

export function indexListStateFromResult(result: ApiResult<IndexListResponse>): FrontendIndexListState {
  if (!result.ok) {
    return {
      kind: 'unavailable',
      error: result.error
    };
  }

  return {
    kind: 'ready',
    indexes: result.body.indexes.map(indexOptionFromSummary)
  };
}

export function selectableIndexes(state: FrontendIndexListState): readonly FrontendIndexOption[] {
  if (state.kind !== 'ready') {
    return [];
  }
  return state.indexes.filter((index: FrontendIndexOption) => index.maySearch);
}

export function hasVisibleIndexes(state: FrontendIndexListState): boolean {
  return state.kind === 'ready' && state.indexes.length > 0;
}

export function hasSearchableIndexes(state: FrontendIndexListState): boolean {
  return selectableIndexes(state).length > 0;
}

function indexOptionFromSummary(summary: VisibleIndexSummary): FrontendIndexOption {
  return {
    id: summary.indexId,
    label: summary.indexId,
    state: summary.state,
    maySearch: summary.maySearch,
    unavailableReason: summary.searchUnavailableReason,
    unavailableText: unavailableText(summary.searchUnavailableReason)
  };
}

function unavailableText(reason: SearchUnavailableReason | undefined): string | undefined {
  if (reason === 'INDEX_NOT_OPEN') {
    return 'Index is not open';
  }
  if (reason === 'SEARCH_NOT_AVAILABLE') {
    return 'Search is not available at the current authorization level';
  }
  return undefined;
}

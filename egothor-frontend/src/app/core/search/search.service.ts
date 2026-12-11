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

import { Injectable } from '@angular/core';
import { BehaviorSubject, Observable, Subscription } from 'rxjs';

import { BackendApiService } from '../api/public-backend-api.service';
import {
  FrontendSearchState,
  SearchExecutionInput,
  SearchExecutionRequest,
  defaultSearchLimit,
  idleSearchState,
  nextOffset,
  previousOffset,
  requestFromInput,
  searchStateFromResult
} from './search-state';

@Injectable({
  providedIn: 'root'
})
/**
 * Owns one visible search request and its optional browser-session pagination token.
 * Clearing the service cancels the active subscription and prevents late responses from
 * replacing results belonging to a later target or authentication context.
 */
export class SearchService {
  private readonly stateSubject = new BehaviorSubject<FrontendSearchState>(idleSearchState);
  private lastSearchInput?: SearchExecutionInput;
  private activeRequest?: Subscription;
  private generation = 0;
  private pageToken?: string;

  public readonly state$: Observable<FrontendSearchState> = this.stateSubject.asObservable();

  public constructor(private readonly backendApi: BackendApiService) {
  }

  /** Reports whether a request is pending, including before the next template render. */
  public isSearching(): boolean {
    return this.stateSubject.value.kind === 'loading';
  }

  public search(input: SearchExecutionInput): void {
    const request = requestFromInput({
      ...input,
      offset: input.offset ?? 0,
      limit: input.limit ?? defaultSearchLimit
    });
    if (typeof request === 'string') {
      this.clear();
      this.stateSubject.next({
        kind: 'validationError',
        message: request
      });
      return;
    }

    this.execute(request, input);
  }

  public next(): void {
    const current = this.stateSubject.value;
    const offset = nextOffset(current);
    if (offset === undefined || this.lastSearchInput === undefined) {
      return;
    }
    this.search({
      ...this.lastSearchInput,
      offset
    });
  }

  public previous(): void {
    const current = this.stateSubject.value;
    const offset = previousOffset(current);
    if (offset === undefined || this.lastSearchInput === undefined) {
      return;
    }
    this.search({
      ...this.lastSearchInput,
      offset
    });
  }

  /** Starts a fresh first page only after the user elects to discard a stale cached window. */
  public restartFromFirstPage(): void {
    if (this.stateSubject.value.kind !== 'staleWindow' || this.lastSearchInput === undefined) {
      return;
    }
    this.pageToken = undefined;
    this.search({ ...this.lastSearchInput, offset: 0 });
  }

  public clear(): void {
    this.generation += 1;
    this.activeRequest?.unsubscribe();
    this.activeRequest = undefined;
    this.pageToken = undefined;
    this.lastSearchInput = undefined;
    this.stateSubject.next(idleSearchState);
  }

  private execute(request: SearchExecutionRequest, input: SearchExecutionInput): void {
    this.generation += 1;
    this.activeRequest?.unsubscribe();
    const generation = this.generation;
    const sameTarget = this.lastSearchInput?.selectedIndex?.id === input.selectedIndex?.id
      && this.lastSearchInput?.selectedIndex?.kind === input.selectedIndex?.kind
      && this.lastSearchInput?.query === request.query;
    if (!sameTarget) {
      this.pageToken = undefined;
    }
    this.lastSearchInput = {
      ...input,
      query: request.query,
      offset: request.offset,
      limit: request.limit
    };
    this.stateSubject.next({
      kind: 'loading',
      request
    });

    const response$ = request.targetKind === 'META_INDEX'
      ? this.backendApi.searchMetaIndex({
        metaIndexId: request.indexId,
        query: request.query,
        offset: request.offset,
        limit: request.limit,
        ...(this.pageToken ? { pageToken: this.pageToken } : {})
      })
      : this.backendApi.search(request.indexId, {
      query: request.query,
      offset: request.offset,
      limit: request.limit
    });
    this.activeRequest = response$.subscribe((result) => {
      if (generation !== this.generation) {
        return;
      }
      this.pageToken = result.ok && request.targetKind === 'META_INDEX' ? result.body.pageToken : undefined;
      this.stateSubject.next(searchStateFromResult(request, result));
    });
  }
}

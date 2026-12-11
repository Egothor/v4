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
import { readFileSync } from 'node:fs';
import { describe, it } from 'node:test';
import '@angular/compiler';
import { parseTemplate } from '@angular/compiler';
import { BehaviorSubject, Observable, Subject, firstValueFrom, of } from 'rxjs';

import {
  FrontendAuthCapabilitiesState,
  externalProviderCapabilityAvailable,
  recoveryCapabilityAvailable,
  selfServiceRecoveryRequestAvailable
} from '../../core/auth/auth-capabilities.service';
import {
  AccountRecoveryActionState,
  idleAccountRecoveryActionState
} from '../../core/auth/account-recovery.service';
import { LocalAuthActionState, idleLocalAuthActionState } from '../../core/auth/local-auth.service';
import { successResult } from '../../core/errors/redacted-error';
import { FrontendIndexListState } from '../../core/indexes/index-list-state';
import { FrontendSearchState, defaultSearchLimit, idleSearchState } from '../../core/search/search-state';
import { SearchService } from '../../core/search/search.service';
import { FrontendSessionState, anonymousSessionState } from '../../core/session/session-state';
import {
  SearchHomeComponent,
  adminConsoleEntryAvailable,
  authPanelAction,
  authPanelSessionDisplay,
  expectedUnauthenticatedIndexListError
} from './search-home.component';

interface TestSearchHome {
  ngOnDestroy: () => void;
  readonly indexListState$: Observable<FrontendIndexListState>;
  readonly searchState$: Observable<FrontendSearchState>;
  readonly authState$: Observable<LocalAuthActionState>;
  readonly recoveryState$: Observable<AccountRecoveryActionState>;
  readonly authCapabilitiesState$: Observable<FrontendAuthCapabilitiesState>;
  readonly searchResultPages: readonly number[];
  readonly selectedIndex: string;
  readonly loginPanelOpen: boolean;
  readonly recoveryPanelOpen: boolean;
  query: string;
  loginUsername: string;
  loginPassword: string;
  loginTotpCode: string;
  recoveryUsername: string;
  recoveryConfirmUsername: string;
  recoverySecret: string;
  recoveryNewPassword: string;
  recoveryNewPasswordConfirm: string;
  recoveryCompletionStep: 'confirm' | 'password' | 'totp' | 'enrollment';
  searchDisabled: (state: FrontendIndexListState) => boolean;
  runSearch: (state: FrontendIndexListState) => void;
  updateQuery: (event: Event) => void;
  updateSelectedIndex: (event: Event) => void;
  updateLoginUsername: (event: Event) => void;
  updateLoginPassword: (event: Event) => void;
  updateLoginTotpCode: (event: Event) => void;
  currentSearchPage: (state: FrontendSearchState) => number;
  showPagination: (state: FrontendSearchState) => boolean;
  searchPageDisabled: (state: FrontendSearchState, page: number) => boolean;
  runSearchPage: (state: FrontendIndexListState, searchState: FrontendSearchState, page: number) => void;
  expectedUnauthenticatedIndexListUnavailable: (state: FrontendIndexListState) => boolean;
  nextPage: () => void;
  previousPage: () => void;
  displayResults: (state: FrontendSearchState) => readonly { readonly score?: string | number;
    readonly titleText: string; readonly sourceText?: string }[];
  showLoginPanel: (state: FrontendAuthCapabilitiesState) => void;
  oidcProviderDisabledText: (
    state: FrontendAuthCapabilitiesState,
    family: 'MICROSOFT_ENTRA' | 'GOOGLE' | 'GENERIC_OIDC'
  ) => string;
  samlProviderDisabledText: (state: FrontendAuthCapabilitiesState) => string;
  startOidcLogin: (
    state: FrontendAuthCapabilitiesState,
    family: 'MICROSOFT_ENTRA' | 'GOOGLE' | 'GENERIC_OIDC'
  ) => void;
  startSamlLogin: (state: FrontendAuthCapabilitiesState) => void;
  submitLogin: (state: FrontendAuthCapabilitiesState) => void;
  showRecoveryPanel: (state: FrontendAuthCapabilitiesState) => void;
  submitRecoveryRequest: (state: FrontendAuthCapabilitiesState) => void;
  submitRecoveryConfirm: (state: FrontendAuthCapabilitiesState) => void;
  submitRecoveryPassword: (state: FrontendAuthCapabilitiesState) => void;
  submitRecoveryTotp: (state: FrontendAuthCapabilitiesState) => void;
  continueAfterTotpEnrollment: () => void;
  logout: () => void;
}

describe('SearchHomeComponent', () => {
  it('metaindex hides members and stale results', async () => {
    const ordinary: FrontendIndexListState = {
      kind: 'ready', indexes: [
        { kind: 'META_INDEX', id: 'group', label: 'Allowed group', state: 'AVAILABLE', maySearch: true }
      ]
    };
    const delegated: FrontendIndexListState = {
      kind: 'ready', indexes: [
        ...ordinary.indexes,
        { kind: 'PHYSICAL_INDEX', id: 'idx-a', label: 'Direct A', state: 'AVAILABLE', maySearch: true }
      ]
    };
    assert.deepEqual(ordinary.indexes.map((target) => target.id), ['group']);
    assert.deepEqual(delegated.indexes.map((target) => target.id), ['group', 'idx-a']);
    const sessions = new BehaviorSubject<FrontendSessionState>({
      kind: 'authenticated', subject: 'alice', adminCapabilities: {
        adminConsole: false, metaIndexAdministration: false, indexLifecycle: false,
        securityAdministration: false, accessPolicyAdministration: false,
        operationsAdministration: false, keyProviderAdministration: false,
        pipelineAdministration: false, auditRead: false
      }
    });
    const targets = new BehaviorSubject<FrontendIndexListState>(delegated);
    const delayed = new Subject<never>();
    let groupRequests = 0;
    const search = new SearchService({
      searchMetaIndex: () => {
        groupRequests += 1;
        return delayed;
      },
      search: () => delayed
    } as never);
    const component = new SearchHomeComponent(
      { state$: sessions.asObservable(), refresh: () => undefined } as never,
      { state$: targets.asObservable(), refresh: () => undefined } as never,
      search
    ) as unknown as TestSearchHome;
    const subscription = component.indexListState$.subscribe();
    assert.equal(component.selectedIndex, 'group');
    component.query = 'alpha';
    assert.equal(search.isSearching(), false);
    component.runSearch(delegated);
    assert.equal(search.isSearching(), true);
    component.runSearch(delegated);
    component.runSearchPage(delegated, successfulSearchState(0, true), 2);
    assert.equal(groupRequests, 1);
    const displayed = component.displayResults({
      kind: 'success', request: { indexId: 'group', targetKind: 'META_INDEX',
        query: 'alpha', offset: 0, limit: 10 },
      response: { requestId: 'r', correlationId: 'c', indexId: 'group', offset: 0,
        limit: 10, returnedCount: 1, resultWindowLimit: 100,
        totalCountDisclosure: 'NOT_DISCLOSED', hits: [{ rank: 1, score: 9,
          fallbackText: 'Result 1', displayMetadata: { state: 'AVAILABLE',
            profile: 'egothor.search-result.v1', title: 'Visible title', source: 'Public source' } }] },
      canPrevious: false, canNext: false
    });
    assert.equal(displayed[0].score, 9);
    assert.equal(displayed[0].titleText, 'Visible title');
    assert.equal(displayed[0].sourceText, 'Public source');
    sessions.next({ kind: 'authenticated', subject: 'bob', adminCapabilities: {
      adminConsole: false, metaIndexAdministration: false, indexLifecycle: false,
      securityAdministration: false, accessPolicyAdministration: false,
      operationsAdministration: false, keyProviderAdministration: false,
      pipelineAdministration: false, auditRead: false
    } });
    targets.next(ordinary);
    assert.equal(component.selectedIndex, 'group');
    assert.equal(component.query, '');
    targets.next({ kind: 'ready', indexes: [] });
    assert.equal(component.selectedIndex, '');
    assert.equal(component.query, '');
    assert.equal(component.searchDisabled({ kind: 'ready', indexes: [] }), true);
    delayed.next({
      ok: true, statusCode: 200,
      body: { requestId: 'r', correlationId: 'c', indexId: 'group', offset: 0, limit: 10,
        returnedCount: 1, resultWindowLimit: 100, totalCountDisclosure: 'NOT_DISCLOSED',
        hits: [{ rank: 1, score: 9, fallbackText: 'Result 1',
          displayMetadata: { state: 'NOT_RETURNED' } }] }
    } as never);
    assert.equal((await firstValueFrom(search.state$)).kind, 'idle');
    subscription.unsubscribe();
    component.ngOnDestroy();
  });

  it('clears root-scoped search results across component remount and principal switch', async () => {
    const targetState: FrontendIndexListState = { kind: 'ready', indexes: [
      { kind: 'META_INDEX', id: 'group', label: 'Group', state: 'AVAILABLE', maySearch: true }
    ] };
    const search = new SearchService({
      searchMetaIndex: () => of(successResult(200, {
        requestId: 'old', correlationId: 'old', indexId: 'group', offset: 0, limit: 10,
        returnedCount: 1, resultWindowLimit: 100, totalCountDisclosure: 'NOT_DISCLOSED',
        paginationMode: 'INDEPENDENT', hits: [{ rank: 1, score: 9,
          fallbackText: 'Result 1', displayMetadata: { state: 'NOT_RETURNED' } }]
      }))
    } as never);
    const alice = new SearchHomeComponent(
      sessionService({ kind: 'authenticated', subject: 'alice', adminCapabilities: {
        adminConsole: false, metaIndexAdministration: false, indexLifecycle: false,
        securityAdministration: false, accessPolicyAdministration: false,
        operationsAdministration: false, keyProviderAdministration: false,
        pipelineAdministration: false, auditRead: false
      } }), indexListService(targetState), search) as unknown as TestSearchHome;
    await firstValueFrom(alice.indexListState$);
    alice.query = 'alpha';
    alice.runSearch(targetState);
    assert.equal((await firstValueFrom(search.state$)).kind, 'success');
    alice.ngOnDestroy();
    const bob = new SearchHomeComponent(
      sessionService({ kind: 'authenticated', subject: 'bob', adminCapabilities: {
        adminConsole: false, metaIndexAdministration: false, indexLifecycle: false,
        securityAdministration: false, accessPolicyAdministration: false,
        operationsAdministration: false, keyProviderAdministration: false,
        pipelineAdministration: false, auditRead: false
      } }), indexListService(targetState), search) as unknown as TestSearchHome;
    assert.equal((await firstValueFrom(bob.searchState$)).kind, 'idle');
    bob.ngOnDestroy();
  });
  it('selects the first backend-searchable visible index', async () => {
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: [
          {
            id: 'closed',
            label: 'closed',
            state: 'CLOSED',
            maySearch: false,
            unavailableText: 'Index is not open'
          },
          {
            id: 'public',
            label: 'public',
            state: 'OPEN',
            maySearch: true
          }
        ]
      }),
      searchService()
    ) as unknown as TestSearchHome;

    await firstValueFrom(component.indexListState$);

    assert.equal(component.selectedIndex, 'public');
  });

  it('keeps search disabled when no backend-searchable index is available', async () => {
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: [
          {
            id: 'closed',
            label: 'closed',
            state: 'CLOSED',
            maySearch: false,
            unavailableText: 'Index is not open'
          }
        ]
      }),
      searchService()
    ) as unknown as TestSearchHome;

    const state = await firstValueFrom(component.indexListState$);

    assert.equal(component.selectedIndex, '');
    assert.equal(component.searchDisabled(state), true);
  });

  it('executes real search when index and query are valid', async () => {
    const calls: unknown[] = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: [
          {
            id: 'public',
            label: 'public',
            state: 'OPEN',
            maySearch: true
          }
        ]
      }),
      searchService(calls),
      authService()
    ) as unknown as TestSearchHome;

    const state = await firstValueFrom(component.indexListState$);
    component.query = 'alpha';
    component.runSearch(state);
    assert.deepEqual(calls, [
      {
        selectedIndex: {
          id: 'public',
          label: 'public',
          state: 'OPEN',
          maySearch: true
        },
        query: 'alpha',
        offset: 0,
        limit: 10
      }
    ]);
  });

  it('uses backend result windows for pages one through ten', async () => {
    const calls: unknown[] = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: [
          {
            id: 'public',
            label: 'public',
            state: 'OPEN',
            maySearch: true
          }
        ]
      }),
      searchService(calls),
      authService()
    ) as unknown as TestSearchHome;

    const state = await firstValueFrom(component.indexListState$);
    component.query = 'alpha';
    component.runSearch(state);
    component.runSearchPage(state, successfulSearchState(0, true), 2);
    component.runSearchPage(state, successfulSearchState(80, true), 10);

    assert.deepEqual(calls, [
      {
        selectedIndex: {
          id: 'public',
          label: 'public',
          state: 'OPEN',
          maySearch: true
        },
        query: 'alpha',
        offset: 0,
        limit: defaultSearchLimit
      },
      {
        selectedIndex: {
          id: 'public',
          label: 'public',
          state: 'OPEN',
          maySearch: true
        },
        query: 'alpha',
        offset: 10,
        limit: defaultSearchLimit
      },
      {
        selectedIndex: {
          id: 'public',
          label: 'public',
          state: 'OPEN',
          maySearch: true
        },
        query: 'alpha',
        offset: 90,
        limit: defaultSearchLimit
      }
    ]);
    assert.equal(component.currentSearchPage(successfulSearchState(90, false)), 10);
    assert.equal(component.searchPageDisabled(successfulSearchState(90, false), 10), true);
    assert.equal(component.searchPageDisabled(successfulSearchState(90, false), 11), true);
  });

  it('clears stale search results when query or index changes before the next page-one search', async () => {
    const calls: unknown[] = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: [
          {
            id: 'public',
            label: 'public',
            state: 'OPEN',
            maySearch: true
          },
          {
            id: 'secure',
            label: 'secure',
            state: 'OPEN',
            maySearch: true
          }
        ]
      }),
      searchService(calls),
      authService()
    ) as unknown as TestSearchHome;

    const state = await firstValueFrom(component.indexListState$);
    component.updateQuery(valueEvent('beta'));
    component.updateSelectedIndex(valueEvent('secure'));
    component.runSearch(state);

    assert.deepEqual(calls, [
      'clear',
      'clear',
      {
        selectedIndex: {
          id: 'secure',
          label: 'secure',
          state: 'OPEN',
          maySearch: true
        },
        query: 'beta',
        offset: 0,
        limit: defaultSearchLimit
      }
    ]);
  });

  it('updates search and login state from native controls without Angular forms', async () => {
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: [
          {
            id: 'public',
            label: 'public',
            state: 'OPEN',
            maySearch: true
          }
        ]
      }),
      searchService(),
      authService()
    ) as unknown as TestSearchHome;

    await firstValueFrom(component.indexListState$);
    component.updateQuery(valueEvent('alpha'));
    component.updateSelectedIndex(valueEvent('public'));
    component.updateLoginUsername(valueEvent('alice'));
    component.updateLoginPassword(valueEvent('secret'));
    component.updateLoginTotpCode(valueEvent('123456'));

    assert.equal(component.query, 'alpha');
    assert.equal(component.selectedIndex, 'public');
    assert.equal(component.loginUsername, 'alice');
    assert.equal(component.loginPassword, 'secret');
    assert.equal(component.loginTotpCode, '123456');
  });

  it('delegates result-window navigation to the search service', () => {
    const calls: string[] = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      {
        state$: of(idleSearchState),
        next: () => calls.push('next'),
        previous: () => calls.push('previous'),
        search: () => calls.push('search')
      } as never,
      authService()
    ) as unknown as TestSearchHome;

    component.nextPage();
    component.previousPage();

    assert.deepEqual(calls, ['next', 'previous']);
  });

  it('shows sign-in action for anonymous sessions and refreshes state after login', async () => {
    const refreshCalls: string[] = [];
    const authCalls: unknown[] = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState, refreshCalls),
      indexListService({
        kind: 'ready',
        indexes: []
      }, refreshCalls),
      searchService(refreshCalls),
      authService(authCalls),
      authCapabilitiesService(readyAuthCapabilitiesState())
    ) as unknown as TestSearchHome;
    const capabilities = await firstValueFrom(component.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);

    component.showLoginPanel(capabilities);
    component.loginUsername = 'alice';
    component.loginPassword = 'secret';
    component.loginTotpCode = '123456';
    component.submitLogin(capabilities);

    assert.equal(component.loginPanelOpen, false);
    assert.equal(component.loginUsername, '');
    assert.equal(component.loginPassword, '');
    assert.equal(component.loginTotpCode, '');
    assert.deepEqual(authCalls, [
      {
        username: 'alice',
        password: 'secret',
        totpCode: '123456'
      }
    ]);
    assert.deepEqual(refreshCalls, ['session', 'indexes', 'clear']);
  });

  it('keeps sign-in closed only when capabilities are unavailable', async () => {
    const unavailableComponent = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService({
        kind: 'unavailable'
      })
    ) as unknown as TestSearchHome;
    const disabledComponent = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(readyAuthCapabilitiesState(false))
    ) as unknown as TestSearchHome;
    const unavailable = await firstValueFrom(unavailableComponent.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);
    const disabled = await firstValueFrom(disabledComponent.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);

    unavailableComponent.showLoginPanel(unavailable);
    disabledComponent.showLoginPanel(disabled);

    assert.equal(unavailableComponent.loginPanelOpen, false);
    assert.equal(disabledComponent.loginPanelOpen, true);
    assert.equal(authPanelAction(anonymousSessionState, unavailable), 'unavailable');
    assert.equal(authPanelAction(anonymousSessionState, disabled), 'signIn');
  });

  it('renders account recovery completion controls without misleading or disclosing wording', () => {
    const capabilities = readyAuthCapabilitiesState(true, false, true);
    const recoveryButton = recoverAccountAccessButtonTemplate();

    assertSearchHomeTemplateParses();
    assert.equal(recoveryCapabilityAvailable(capabilities), true);
    assert.equal(selfServiceRecoveryRequestAvailable(capabilities), true);
    assert.equal(templateOccurrences('recovery.title') >= 1, true);
    assert.equal(templateOccurrences('recovery.requestTitle') >= 1, true);
    assert.equal(templateOccurrences('recovery.completeTitle') >= 1, true);
    assert.equal(searchHomeTemplate.includes('recovery.confirmText'), true);
    assert.equal(searchHomeTemplate.includes('After recovery is complete, sign in with your updated credentials'), false);
    assert.equal(searchHomeTemplate.includes('Forgot password?'), false);
    assert.equal(searchHomeTemplate.includes('account found'), false);
    assert.equal(searchHomeTemplate.includes('email sent'), false);
    assert.equal(searchHomeTemplate.includes('subjectId'), false);
    assert.equal(searchHomeTemplate.includes(
      '@if (selfServiceRecoveryRequestAvailable(authCapabilitiesState)) {'
    ), true);
    assert.equal(recoveryButton.includes('(click)="showRecoveryPanel(authCapabilitiesState)"'), true);
    assert.equal(recoveryButton.includes('routerLink'), false);
    assert.equal(recoveryButton.includes('href='), false);
    assertNoUnsafeRecoveryCompletionControls();
  });

  it('opens self-service recovery only when capabilities explicitly enable it', async () => {
    const recoveryCalls: Array<{
      readonly method: string;
      readonly payload?: unknown;
    }> = [];
    const enabledComponent = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(readyAuthCapabilitiesState(true, false, true)),
      accountRecoveryService(recoveryCalls)
    ) as unknown as TestSearchHome;
    const disabledComponent = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(readyAuthCapabilitiesState(true, false, false)),
      accountRecoveryService()
    ) as unknown as TestSearchHome;
    const enabled = await firstValueFrom(enabledComponent.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);
    const disabled = await firstValueFrom(disabledComponent.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);

    enabledComponent.showRecoveryPanel(enabled);
    enabledComponent.recoveryUsername = ' alice ';
    enabledComponent.submitRecoveryRequest(enabled);
    disabledComponent.showRecoveryPanel(disabled);
    disabledComponent.recoveryUsername = 'bob';
    disabledComponent.submitRecoveryRequest(disabled);

    assert.equal(enabledComponent.recoveryPanelOpen, true);
    assert.equal(enabledComponent.recoveryUsername, '');
    assert.deepEqual(recoveryCalls, [
      {
        method: 'reset'
      },
      {
        method: 'request',
        payload: ' alice '
      }
    ]);
    assert.equal(disabledComponent.recoveryPanelOpen, true);
  });

  it('submits recovery confirmation and clears the recovery code without subject id fields', async () => {
    const recoveryCalls: Array<{
      readonly method: string;
      readonly payload?: unknown;
    }> = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(readyAuthCapabilitiesState(true, false, false)),
      accountRecoveryService(recoveryCalls)
    ) as unknown as TestSearchHome;
    const capabilities = await firstValueFrom(component.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);

    component.showRecoveryPanel(capabilities);
    component.recoveryConfirmUsername = 'alice';
    component.recoverySecret = 'recovery-code';
    component.submitRecoveryConfirm(capabilities);

    assert.equal(component.recoverySecret, '');
    assert.equal(component.recoveryCompletionStep, 'password');
    assert.deepEqual(recoveryCalls, [
      {
        method: 'reset'
      },
      {
        method: 'confirm',
        payload: {
          username: 'alice',
          recoverySecret: 'recovery-code'
        }
      }
    ]);
    assert.equal('subjectId' in (recoveryCalls[1]?.payload as Record<string, unknown>), false);
  });

  it('keeps TOTP-only completion capabilities from starting the password-first flow', async () => {
    const recoveryCalls: Array<{
      readonly method: string;
      readonly payload?: unknown;
    }> = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(recoveryCompletionCapabilities(false, true)),
      accountRecoveryService(recoveryCalls)
    ) as unknown as TestSearchHome;
    const capabilities = await firstValueFrom(component.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);

    component.showRecoveryPanel(capabilities);
    component.recoveryConfirmUsername = 'alice';
    component.recoverySecret = 'recovery-code';
    component.submitRecoveryConfirm(capabilities);
    component.recoveryNewPassword = 'new-password';
    component.recoveryNewPasswordConfirm = 'new-password';
    component.submitRecoveryPassword(capabilities);

    assert.equal(recoveryCapabilityAvailable(capabilities), false);
    assert.equal(component.recoveryPanelOpen, false);
    assert.equal(component.recoverySecret, '');
    assert.equal(component.recoveryNewPassword, '');
    assert.equal(component.recoveryNewPasswordConfirm, '');
    assert.deepEqual(recoveryCalls, [
      {
        method: 'reset'
      }
    ]);
  });

  it('completes password recovery without auto-login or subject id fields', async () => {
    const recoveryCalls: Array<{
      readonly method: string;
      readonly payload?: unknown;
    }> = [];
    const authCalls: unknown[] = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(authCalls),
      authCapabilitiesService(readyAuthCapabilitiesState(true, false, false)),
      accountRecoveryService(recoveryCalls)
    ) as unknown as TestSearchHome;
    const capabilities = await firstValueFrom(component.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);

    component.showRecoveryPanel(capabilities);
    component.recoveryConfirmUsername = 'alice';
    component.recoverySecret = 'recovery-code';
    component.submitRecoveryConfirm(capabilities);
    component.recoveryNewPassword = 'new-password';
    component.recoveryNewPasswordConfirm = 'new-password';
    component.submitRecoveryPassword(capabilities);

    assert.equal(component.recoveryNewPassword, '');
    assert.equal(component.recoveryNewPasswordConfirm, '');
    assert.equal(component.recoveryPanelOpen, false);
    assert.equal(component.loginPanelOpen, true);
    assert.deepEqual(authCalls, []);
    assert.equal(recoveryCalls.some((call) => call.method === 'finish'), true);
    assert.equal('subjectId' in (recoveryCalls[2]?.payload as Record<string, unknown>), false);
  });

  it('shows TOTP completion only after password response requires rebind and clears material on continue', async () => {
    const recoveryCalls: Array<{
      readonly method: string;
      readonly payload?: unknown;
    }> = [];
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(readyAuthCapabilitiesState(true, false, false)),
      accountRecoveryService(recoveryCalls, true)
    ) as unknown as TestSearchHome;
    const capabilities = await firstValueFrom(component.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>);

    component.showRecoveryPanel(capabilities);
    component.recoveryConfirmUsername = 'alice';
    component.recoverySecret = 'recovery-code';
    component.submitRecoveryConfirm(capabilities);
    component.recoveryNewPassword = 'new-password';
    component.recoveryNewPasswordConfirm = 'new-password';
    component.submitRecoveryPassword(capabilities);
    assert.equal(component.recoveryCompletionStep, 'totp');

    component.submitRecoveryTotp(capabilities);
    assert.equal(component.recoveryCompletionStep, 'enrollment');
    component.continueAfterTotpEnrollment();

    assert.equal(component.recoveryPanelOpen, false);
    assert.equal(component.loginPanelOpen, true);
    assert.equal(component.recoveryCompletionStep, 'confirm');
    assert.deepEqual(recoveryCalls.map((call) => call.method), [
      'reset',
      'confirm',
      'password',
      'totp',
      'finish'
    ]);
    assert.deepEqual(recoveryCalls[3], {
      method: 'totp'
    });
  });

  it('allows password-only completion but blocks unexpected TOTP continuation when TOTP capability is absent', async () => {
    const passwordOnlyCalls: Array<{
      readonly method: string;
      readonly payload?: unknown;
    }> = [];
    const passwordOnlyComponent = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(recoveryCompletionCapabilities(true, false)),
      accountRecoveryService(passwordOnlyCalls)
    ) as unknown as TestSearchHome;
    const passwordOnlyCapabilities = await firstValueFrom(
      passwordOnlyComponent.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>
    );

    passwordOnlyComponent.showRecoveryPanel(passwordOnlyCapabilities);
    passwordOnlyComponent.recoveryConfirmUsername = 'alice';
    passwordOnlyComponent.recoverySecret = 'recovery-code';
    passwordOnlyComponent.submitRecoveryConfirm(passwordOnlyCapabilities);
    passwordOnlyComponent.recoveryNewPassword = 'new-password';
    passwordOnlyComponent.recoveryNewPasswordConfirm = 'new-password';
    passwordOnlyComponent.submitRecoveryPassword(passwordOnlyCapabilities);

    assert.equal(recoveryCapabilityAvailable(passwordOnlyCapabilities), true);
    assert.equal(passwordOnlyComponent.recoveryPanelOpen, false);
    assert.equal(passwordOnlyComponent.loginPanelOpen, true);
    assert.deepEqual(passwordOnlyCalls.map((call) => call.method), [
      'reset',
      'confirm',
      'password',
      'finish'
    ]);

    const mismatchCalls: Array<{
      readonly method: string;
      readonly payload?: unknown;
    }> = [];
    const mismatchComponent = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(recoveryCompletionCapabilities(true, false)),
      accountRecoveryService(mismatchCalls, true)
    ) as unknown as TestSearchHome;
    const mismatchCapabilities = await firstValueFrom(
      mismatchComponent.authCapabilitiesState$ as Observable<FrontendAuthCapabilitiesState>
    );

    mismatchComponent.showRecoveryPanel(mismatchCapabilities);
    mismatchComponent.recoveryConfirmUsername = 'alice';
    mismatchComponent.recoverySecret = 'recovery-code';
    mismatchComponent.submitRecoveryConfirm(mismatchCapabilities);
    mismatchComponent.recoveryNewPassword = 'new-password';
    mismatchComponent.recoveryNewPasswordConfirm = 'new-password';
    mismatchComponent.submitRecoveryPassword(mismatchCapabilities);
    mismatchComponent.submitRecoveryTotp(mismatchCapabilities);

    assert.equal(mismatchComponent.recoveryCompletionStep, 'confirm');
    assert.equal(mismatchComponent.recoverySecret, '');
    assert.equal(mismatchComponent.recoveryNewPassword, '');
    assert.equal(mismatchComponent.recoveryNewPasswordConfirm, '');
    assert.equal(mismatchCalls.some((call) => call.method === 'totp'), false);
    assert.equal(mismatchCalls.some((call) => call.method === 'failTotpContinuation'), true);
  });

  it('renders OIDC and SAML provider buttons as disabled until capability discovery enables a provider', () => {
    const emptyProviders = readyAuthCapabilitiesState(false, true);
    const enabledProvider = readyAuthCapabilitiesState(false, true, false, true);
    const unavailable: FrontendAuthCapabilitiesState = {
      kind: 'unavailable'
    };
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(enabledProvider)
    ) as unknown as TestSearchHome;

    assertSearchHomeTemplateParses();
    assert.equal(searchHomeTemplate.includes('login.microsoft'), true);
    assert.equal(searchHomeTemplate.includes('login.google'), true);
    assert.equal(searchHomeTemplate.includes('login.genericOidc'), true);
    assert.equal(searchHomeTemplate.includes('login.saml'), true);
    assert.equal(searchHomeTemplate.includes("startOidcLogin(authCapabilitiesState, 'MICROSOFT_ENTRA')"), true);
    assert.equal(searchHomeTemplate.includes("startOidcLogin(authCapabilitiesState, 'GOOGLE')"), true);
    assert.equal(searchHomeTemplate.includes("startOidcLogin(authCapabilitiesState, 'GENERIC_OIDC')"), true);
    assert.equal(searchHomeTemplate.includes('startSamlLogin(authCapabilitiesState)'), true);
    assert.equal(externalProviderCapabilityAvailable(emptyProviders), false);
    assert.equal(externalProviderCapabilityAvailable(enabledProvider), true);
    assert.equal(externalProviderCapabilityAvailable(unavailable), false);
    assert.equal(authPanelAction(anonymousSessionState, unavailable), 'unavailable');
    assert.equal(component.oidcProviderDisabledText(enabledProvider, 'MICROSOFT_ENTRA'), 'Available');
    assert.equal(component.oidcProviderDisabledText(emptyProviders, 'MICROSOFT_ENTRA'), 'Not configured');
    assert.equal(component.samlProviderDisabledText(samlProviderState('/saml/login?rd=/saml/session')), 'Available');
    assert.equal(component.samlProviderDisabledText(emptyProviders), 'Not configured');
  });

  it('uses native public-shell controls without Material selectors or Angular forms', () => {
    assertSearchHomeTemplateParses();
    for (const prohibitedText of [
      '<mat-',
      ' mat-',
      '[(ngModel)]',
      '[ngModel]',
      'ngSubmit',
      'matInput',
      'mat-select',
      'mat-option'
    ]) {
      assert.equal(searchHomeTemplate.includes(prohibitedText), false, prohibitedText);
    }
    assert.equal(searchHomeTemplate.includes('<input'), true);
    assert.equal(searchHomeTemplate.includes('<select'), true);
    assert.equal(searchHomeTemplate.includes('<button'), true);
  });

  it('uses a light adapted banner asset without the legacy dark banner subtitle', () => {
    assertSearchHomeTemplateParses();
    assert.equal(searchHomeTemplate.includes('/assets/brand/Ev4-banner-light.png'), true);
    assert.equal(searchHomeTemplate.includes('/assets/brand/Ev4-banner-light.svg'), false);
    assert.equal(searchHomeTemplate.includes('/assets/brand/Ev4-banner.png'), false);
    assert.deepEqual(Array.from(lightBannerPng.subarray(0, 8)), [137, 80, 78, 71, 13, 10, 26, 10]);
    assert.equal(lightBannerPng.toString('latin1').toLowerCase().includes('search engine library'), false);
    assert.equal(searchHomeTemplate.includes('<h1'), false);
    assert.equal(searchHomeTemplate.includes('search.title'), false);
    assert.equal(searchHomeTemplate.includes('aria-labelledby="search-title"'), false);
    assert.equal(searchHomeTemplate.includes("[attr.aria-label]=\"'search.introductionLabel' | egothorTranslate\""), true);
    assert.equal(/\.visually-hidden\s*\{[^}]*clip-path:\s*inset\(50%\);/u.test(globalStyles), true);
    assert.equal(searchHomeTemplate.includes('search.eyebrow'), false);
    assert.equal(searchHomeTemplate.includes('search.summary'), false);
    assert.equal(searchHomeTemplate.includes('<section class="auth-panel"'), false);
    assert.equal(searchHomeTemplate.includes('id="auth-title"'), false);
    assert.equal(searchHomeTemplate.includes('session.signInPrompt'), false);
    assert.equal(searchHomeStyles.includes('.search-banner'), true);
    assert.equal(/\.search-banner\s*\{[^}]*background:\s*transparent;/u.test(searchHomeStyles), true);
    assert.equal(/\.search-banner\s*\{[^}]*background:\s*(?:#fff|white|var\(--egothor-color-surface\))/iu.test(searchHomeStyles), false);
  });

  it('uses a compact left-aligned search header in results mode', () => {
    assert.equal(/\.search-shell:has\(\.results-panel\)\s*\{[^}]*grid-template-columns:\s*clamp\(128px,\s*16vw,\s*160px\)\s*minmax\(0,\s*780px\);/u.test(searchHomeStyles), true);
    assert.equal(/\.search-shell:has\(\.results-panel\)\s*\{[^}]*margin-left:\s*0;/u.test(searchHomeStyles), true);
    assert.equal(/\.search-shell:has\(\.results-panel\) \.search-header\s*\{[^}]*grid-column:\s*1;/u.test(searchHomeStyles), true);
    assert.equal(/\.search-shell:has\(\.results-panel\) \.search-form\s*\{[^}]*grid-column:\s*2;/u.test(searchHomeStyles), true);
    assert.equal(/\.search-shell:has\(\.results-panel\) \.search-banner img\s*\{[^}]*max-height:\s*40px;/u.test(searchHomeStyles), true);
    assert.equal(/@media \(max-width:\s*840px\)\s*\{[\s\S]*\.search-shell:has\(\.results-panel\)\s*\{[^}]*grid-template-columns:\s*1fr;/u.test(searchHomeStyles), true);
  });

  it('opens existing auth panels from header account query links without rendering a body launcher strip', () => {
    const signInComponent = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(readyAuthCapabilitiesState()),
      undefined,
      undefined,
      routeWithAuth('sign-in')
    ) as unknown as TestSearchHome;
    const recoveryComponent = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(readyAuthCapabilitiesState()),
      undefined,
      undefined,
      routeWithAuth('recovery')
    ) as unknown as TestSearchHome;

    assert.equal(signInComponent.loginPanelOpen, true);
    assert.equal(signInComponent.recoveryPanelOpen, false);
    assert.equal(recoveryComponent.loginPanelOpen, false);
    assert.equal(recoveryComponent.recoveryPanelOpen, true);
    assert.equal(searchHomeTemplate.includes('[queryParams]'), false);
  });

  it('suppresses the public index-list diagnostic only for expected unauthenticated states', () => {
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService()
    ) as unknown as TestSearchHome;
    const unauthenticatedState: FrontendIndexListState = {
      kind: 'unavailable',
      error: {
        title: 'Authentication required',
        message: 'The current browser state is anonymous.',
        statusCode: 401,
        errorCode: 'UNAUTHENTICATED',
        category: 'authenticationRequired',
        requestId: 'req-public',
        correlationId: 'corr-public'
      }
    };
    const backendFailure: FrontendIndexListState = {
      kind: 'unavailable',
      error: {
        title: 'Backend unavailable',
        message: 'The backend endpoint could not be reached through the current origin.',
        statusCode: 0,
        category: 'backendUnavailable',
        requestId: 'req-backend'
      }
    };
    const authorizationFailure: FrontendIndexListState = {
      kind: 'unavailable',
      error: {
        title: 'Not available',
        message: 'The requested resource is not available at the current authorization level.',
        statusCode: 403,
        errorCode: 'AUTHORIZATION_DENIED',
        category: 'authorizationDenied'
      }
    };

    assert.equal(component.expectedUnauthenticatedIndexListUnavailable(unauthenticatedState), true);
    assert.equal(component.expectedUnauthenticatedIndexListUnavailable(backendFailure), false);
    assert.equal(component.expectedUnauthenticatedIndexListUnavailable(authorizationFailure), false);
    assert.equal(expectedUnauthenticatedIndexListError(unauthenticatedState.error), true);
    assert.equal(expectedUnauthenticatedIndexListError(backendFailure.error), false);
    assert.equal(searchHomeTemplate.includes('class="availability-panel"'), false);
    assert.equal(searchHomeTemplate.includes('search.indexStatuses'), true);
    assert.equal(searchHomeTemplate.includes('!expectedUnauthenticatedIndexListUnavailable(indexListState)'), true);
    assert.equal(searchHomeTemplate.includes('<egothor-redacted-error [error]="indexListState.error"></egothor-redacted-error>'), true);
    assert.equal(searchHomeTemplate.includes('search.indexListUnavailable'), true);
  });

  it('uses localized recovery form labels and shared form-action alignment hooks', () => {
    assertSearchHomeTemplateParses();
    assert.equal(searchHomeTemplate.includes('aria-label="Recover account access form"'), false);
    assert.equal(searchHomeTemplate.includes('aria-label="Complete account recovery form"'), false);
    assert.equal(searchHomeTemplate.includes('aria-label="Recovery password completion form"'), false);
    assert.equal(searchHomeTemplate.includes('aria-label="Recovery TOTP completion form"'), false);
    assert.equal(searchHomeTemplate.includes("'recovery.requestForm' | egothorTranslate"), true);
    assert.equal(searchHomeTemplate.includes("'recovery.confirmForm' | egothorTranslate"), true);
    assert.equal(searchHomeTemplate.includes("'recovery.passwordForm' | egothorTranslate"), true);
    assert.equal(searchHomeTemplate.includes("'recovery.totpForm' | egothorTranslate"), true);
    assert.equal(templateOccurrences('form-action') >= 6, true);
  });

  it('navigates enabled OIDC and SAML provider buttons only to discovered safe paths', () => {
    const component = new SearchHomeComponent(
      sessionService(anonymousSessionState),
      indexListService({
        kind: 'ready',
        indexes: []
      }),
      searchService(),
      authService(),
      authCapabilitiesService(readyAuthCapabilitiesState(false, true))
    ) as unknown as TestSearchHome;
    const assigned: string[] = [];
    const previousLocation = globalThis.location;
    Object.defineProperty(globalThis, 'location', {
      configurable: true,
      value: {
        assign: (path: string) => assigned.push(path)
      }
    });
    try {
      component.startOidcLogin(providerState('MICROSOFT_ENTRA', '/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session'), 'MICROSOFT_ENTRA');
      component.startOidcLogin(providerState('GOOGLE', '/oauth2/google/start?rd=/oidc/google/session'), 'GOOGLE');
      component.startOidcLogin(providerState('GENERIC_OIDC', '/oauth2/generic-oidc/start?rd=/oidc/generic-oidc/session'), 'GENERIC_OIDC');
      component.startOidcLogin(providerState('GOOGLE', '/custom/google/session'), 'GOOGLE');
      component.startOidcLogin(providerState('GOOGLE', undefined), 'GOOGLE');
      component.startOidcLogin(providerState('GOOGLE', '/oauth2/google/start?rd=/oidc/google/session', false), 'GOOGLE');
      component.startSamlLogin(samlProviderState('/saml/login?rd=/saml/session'));
      component.startSamlLogin(samlProviderState('https://idp.example.test/login'));
      component.startSamlLogin(samlProviderState(undefined));
      component.startSamlLogin(samlProviderState('/saml/login?rd=/saml/session', false));
    } finally {
      Object.defineProperty(globalThis, 'location', {
        configurable: true,
        value: previousLocation
      });
    }

    assert.deepEqual(assigned, [
      '/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session',
      '/oauth2/google/start?rd=/oidc/google/session',
      '/oauth2/generic-oidc/start?rd=/oidc/generic-oidc/session',
      '/custom/google/session',
      '/saml/login?rd=/saml/session'
    ]);
  });

  it('posts logout and clears search state without exposing revocation liveness', () => {
    const refreshCalls: string[] = [];
    const authCalls: string[] = [];
    const component = new SearchHomeComponent(
      sessionService({
        kind: 'authenticated',
        subject: 'alice',
        authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
        mfaSatisfied: true,
        adminCapabilities: emptyAdminCapabilities()
      }, refreshCalls),
      indexListService({
        kind: 'ready',
        indexes: []
      }, refreshCalls),
      searchService(refreshCalls),
      authService([], authCalls)
    ) as unknown as TestSearchHome;

    component.query = 'sensitive query';
    component.logout();

    assert.equal(component.query, '');
    assert.equal(component.selectedIndex, '');
    assert.deepEqual(authCalls, ['logout']);
    assert.deepEqual(refreshCalls, ['session', 'indexes', 'clear']);
  });

  it('keeps session expiry out of the conservative auth-panel display', () => {
    const display = authPanelSessionDisplay({
      kind: 'authenticated',
      subject: 'alice',
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      mfaSatisfied: true,
      expiresAt: '2026-06-18T12:00:00Z',
      adminCapabilities: emptyAdminCapabilities()
    }, 'conservative');

    assert.equal(display.primaryText, 'alice');
    assert.equal(display.secondaryText, 'Signed in with local password and MFA');
    assert.equal(display.detailText, undefined);
    assert.equal(JSON.stringify(display).includes('2026-06-18T12:00:00Z'), false);
  });

  it('renders trusted proxy mTLS session status without certificate or proxy evidence', () => {
    const display = authPanelSessionDisplay({
      kind: 'authenticated',
      subject: 'proxy-user',
      authenticationMethodFamily: 'TRUSTED_PROXY_MTLS',
      mfaSatisfied: true,
      adminCapabilities: emptyAdminCapabilities()
    }, 'expandedSafe');
    const rendered = JSON.stringify(display);

    assert.equal(display.primaryText, 'proxy-user');
    assert.equal(display.secondaryText, 'Authenticated transport: trusted proxy mTLS');
    assert.equal(display.detailText, 'Trusted reverse proxy and backend own certificate validation; frontend shows only safe status.');
    assert.equal(rendered.includes('-----BEGIN CERTIFICATE-----'), false);
    assert.equal(rendered.includes('X-Forwarded-Client-Cert'), false);
    assert.equal(rendered.includes('rawExternalEvidence'), false);
    assert.equal(searchHomeTemplate.includes('certificate cleared'), false);
  });

  it('allows expanded auth-panel display to show expiry through the policy helper', () => {
    const display = authPanelSessionDisplay({
      kind: 'authenticated',
      subject: 'alice',
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      mfaSatisfied: true,
      expiresAt: '2026-06-18T12:00:00Z',
      adminCapabilities: emptyAdminCapabilities()
    }, 'expandedSafe');

    assert.equal(display.detailText, 'Session expires at 2026-06-18T12:00:00Z');
  });

  it('selects sign-in and sign-out auth-panel actions from session state', () => {
    assert.equal(authPanelAction(anonymousSessionState, readyAuthCapabilitiesState()), 'signIn');
    assert.equal(authPanelAction(anonymousSessionState, {
      kind: 'unavailable'
    }), 'unavailable');
    assert.equal(authPanelAction({
      kind: 'authenticated',
      subject: 'alice',
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      adminCapabilities: emptyAdminCapabilities()
    }), 'signOut');
    assert.equal(authPanelAction({
      kind: 'loading'
    }), 'none');
  });

  it('keeps console navigation in the shell while preserving capability helper semantics', () => {
    assertSearchHomeTemplateParses();
    assert.equal(adminConsoleEntryAvailable({
      kind: 'authenticated',
      subject: 'operator',
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      mfaSatisfied: true,
      adminCapabilities: {
        ...emptyAdminCapabilities(),
        adminConsole: true
      }
    }), true);
    assert.equal(adminConsoleEntryAvailable({
      kind: 'authenticated',
      subject: 'operator',
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      mfaSatisfied: true,
      adminCapabilities: emptyAdminCapabilities()
    }), false);
    assert.equal(adminConsoleEntryAvailable(anonymousSessionState), false);
    assert.equal(searchHomeTemplate.includes('routerLink="/console"'), false);
    assert.equal(searchHomeTemplate.includes('session.adminConsole'), false);
    assert.equal(searchHomeTemplate.includes('session.signedInAs'), false);
    assert.equal(searchHomeTemplate.includes('session.signOut'), false);
    assert.equal(searchHomeTemplate.includes('search.introductionLabel'), true);
  });
});

const searchHomeTemplate = readFileSync(new URL('./search-home.component.html', import.meta.url), 'utf8');
const searchHomeStyles = readFileSync(new URL('./search-home.component.scss', import.meta.url), 'utf8');
const globalStyles = readFileSync(new URL('../../../styles.scss', import.meta.url), 'utf8');
const lightBannerPng = readFileSync(new URL('../../../../public/assets/brand/Ev4-banner-light.png', import.meta.url));

function assertSearchHomeTemplateParses(): void {
  const parsedTemplate = parseTemplate(searchHomeTemplate, 'search-home.component.html');
  assert.deepEqual(parsedTemplate.errors ?? [], []);
}

function sessionService(state: FrontendSessionState, calls: string[] = []): never {
  return {
    state$: of(state),
    refresh: () => calls.push('session')
  } as never;
}

function indexListService(state: FrontendIndexListState, calls: string[] = []): never {
  return {
    state$: of(state),
    refresh: () => calls.push('indexes')
  } as never;
}

function searchService(calls: unknown[] = []): never {
  return {
    state$: of(idleSearchState),
    isSearching: () => false,
    search: (input: unknown) => calls.push(input),
    next: () => undefined,
    previous: () => undefined,
    clear: () => calls.push('clear')
  } as never;
}

function authService(loginCalls: unknown[] = [], logoutCalls: string[] = []): never {
  return {
    state$: of(idleLocalAuthActionState),
    login: (request: unknown) => {
      loginCalls.push(request);
      return of(successResult(200, {
        state: 'AUTHENTICATED',
        requestId: 'req-login',
        correlationId: 'corr-login',
        subject: {
          subjectId: 'alice'
        },
        authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
        mfaSatisfied: true
      }));
    },
    logout: () => {
      logoutCalls.push('logout');
      return of(successResult(200, {
        status: 'LOGGED_OUT',
        requestId: 'req-logout',
        correlationId: 'corr-logout'
      }));
    },
    reset: () => undefined
  } as never;
}

function authCapabilitiesService(state: FrontendAuthCapabilitiesState): never {
  return {
    state$: of(state),
    refresh: () => undefined
  } as never;
}

function routeWithAuth(auth: string): never {
  return {
    queryParamMap: of({
      get: (name: string) => name === 'auth' ? auth : null
    })
  } as never;
}

function accountRecoveryService(
  calls: Array<{
    readonly method: string;
    readonly payload?: unknown;
  }> = [],
  totpPendingRebind = false
): never {
  return {
    state$: of(idleAccountRecoveryActionState),
    requestRecovery: (username: string) => {
      calls.push({
        method: 'request',
        payload: username
      });
      return of(successResult(202, {
        status: 'ACCEPTED',
        requestId: 'req-recovery',
        correlationId: 'corr-recovery'
      }));
    },
    confirmRecovery: (username: string, recoverySecret: string) => {
      calls.push({
        method: 'confirm',
        payload: {
          username,
          recoverySecret
        }
      });
      return of(successResult(200, {
        status: 'CONFIRMED',
        passwordRecoveryToken: 'password-transaction',
        totpRecoveryToken: totpPendingRebind ? 'totp-transaction' : undefined,
        expiresAt: '2026-06-16T12:00:00Z',
        totpRequired: totpPendingRebind
      }));
    },
    completePassword: (newPassword: string, newPasswordConfirmation: string) => {
      calls.push({
        method: 'password',
        payload: {
          newPassword,
          newPasswordConfirmation
        }
      });
      return of(successResult(200, {
        status: 'PASSWORD_RESET',
        totpPendingRebind
      }));
    },
    completeTotp: () => {
      calls.push({
        method: 'totp'
      });
      return of(successResult(200, {
        status: 'TOTP_REBOUND',
        totpPendingRebind: false,
        totpProvisioningSecret: 'JBSWY3DPEHPK3PXP',
        totpSecretRef: 'mfa-totp-1'
      }));
    },
    finishCompletion: () => calls.push({
      method: 'finish'
    }),
    failTotpContinuationUnavailable: () => calls.push({
      method: 'failTotpContinuation'
    }),
    reset: () => calls.push({
      method: 'reset'
    })
  } as never;
}

function readyAuthCapabilitiesState(
  localLoginEnabled = true,
  externalIdentityEnabled = false,
  selfServiceRecoveryEnabled = false,
  microsoftEntraEnabled = false
): FrontendAuthCapabilitiesState {
  return {
    kind: 'ready',
    capabilities: {
      requestId: 'req-capabilities',
      correlationId: 'corr-capabilities',
      localLogin: {
        enabled: localLoginEnabled,
        usernamePassword: localLoginEnabled,
        totp: localLoginEnabled ? 'REQUIRED' : 'DISABLED'
      },
      browserSession: {
        enabled: localLoginEnabled,
        defaultLifetimeSeconds: localLoginEnabled ? 259200 : 0
      },
      recovery: {
        adminIssuedCompletion: true,
        selfServiceRequest: selfServiceRecoveryEnabled,
        selfServiceRequestState: selfServiceRecoveryEnabled ? 'ENABLED' : 'UNAVAILABLE_MISSING_DELIVERY',
        passwordCompletion: true,
        totpCompletion: true,
        elevatedAccountRequiresAdminRecovery: true,
        userMessageCode: selfServiceRecoveryEnabled
          ? 'SELF_SERVICE_RECOVERY_AVAILABLE'
          : 'ADMIN_ISSUED_RECOVERY_ONLY'
      },
      externalIdentity: {
        enabled: externalIdentityEnabled,
        providers: [
          {
            providerKind: 'OIDC',
            providerId: 'microsoft-entra',
            providerFamily: 'MICROSOFT_ENTRA',
            displayName: 'Microsoft Entra ID',
            configured: microsoftEntraEnabled,
            enabled: microsoftEntraEnabled,
            loginPath: microsoftEntraEnabled
              ? '/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session'
              : undefined,
            disabledReasonCode: microsoftEntraEnabled ? 'NONE' : 'NOT_CONFIGURED'
          },
          {
            providerKind: 'OIDC',
            providerId: 'google',
            providerFamily: 'GOOGLE',
            displayName: 'Google',
            configured: false,
            enabled: false,
            disabledReasonCode: 'NOT_CONFIGURED'
          },
          {
            providerKind: 'OIDC',
            providerId: 'generic-oidc',
            providerFamily: 'GENERIC_OIDC',
            displayName: 'Generic OIDC',
            configured: false,
            enabled: false,
            disabledReasonCode: 'NOT_CONFIGURED'
          },
          {
            providerKind: 'SAML',
            providerId: 'saml',
            providerFamily: 'SAML',
            displayName: 'SAML 2.0',
            configured: false,
            enabled: false,
            disabledReasonCode: 'NOT_CONFIGURED'
          }
        ]
      },
      apiKey: {
        browserLoginSupported: false
      },
      trustedProxyMtls: {
        supported: false
      }
    }
  };
}

function recoveryCompletionCapabilities(
  passwordCompletion: boolean,
  totpCompletion: boolean
): FrontendAuthCapabilitiesState {
  const state = readyAuthCapabilitiesState();
  if (state.kind !== 'ready') {
    return state;
  }
  return {
    ...state,
    capabilities: {
      ...state.capabilities,
      recovery: {
        ...state.capabilities.recovery,
        passwordCompletion,
        totpCompletion
      }
    }
  };
}

function providerState(
  family: 'MICROSOFT_ENTRA' | 'GOOGLE' | 'GENERIC_OIDC',
  loginPath: string | undefined,
  enabled = true
): FrontendAuthCapabilitiesState {
  const state = readyAuthCapabilitiesState(false, true);
  if (state.kind !== 'ready') {
    return state;
  }
  return {
    kind: 'ready',
    capabilities: {
      ...state.capabilities,
      externalIdentity: {
        enabled,
        providers: state.capabilities.externalIdentity.providers.map((provider) => {
          if (provider.providerFamily !== family) {
            return provider;
          }
          return {
            ...provider,
            configured: enabled,
            enabled,
            loginPath,
            disabledReasonCode: enabled ? 'NONE' : 'NOT_CONFIGURED'
          };
        })
      }
    }
  };
}

function samlProviderState(
  loginPath: string | undefined,
  enabled = true
): FrontendAuthCapabilitiesState {
  const state = readyAuthCapabilitiesState(false, true);
  if (state.kind !== 'ready') {
    return state;
  }
  return {
    kind: 'ready',
    capabilities: {
      ...state.capabilities,
      externalIdentity: {
        enabled,
        providers: state.capabilities.externalIdentity.providers.map((provider) => {
          if (provider.providerFamily !== 'SAML') {
            return provider;
          }
          return {
            ...provider,
            configured: enabled,
            enabled,
            loginPath,
            disabledReasonCode: enabled ? 'NONE' : 'NOT_CONFIGURED'
          };
        })
      }
    }
  };
}

function recoverAccountAccessButtonTemplate(): string {
  const labelStart = searchHomeTemplate.indexOf('session.recoverAccess');
  assert.notEqual(labelStart, -1);
  const buttonStart = searchHomeTemplate.lastIndexOf('<button', labelStart);
  const buttonEnd = searchHomeTemplate.indexOf('</button>', labelStart);
  assert.notEqual(buttonStart, -1);
  assert.notEqual(buttonEnd, -1);
  return searchHomeTemplate.slice(buttonStart, buttonEnd + '</button>'.length);
}

function templateOccurrences(text: string): number {
  let occurrences = 0;
  let offset = 0;
  while (true) {
    const match = searchHomeTemplate.indexOf(text, offset);
    if (match < 0) {
      return occurrences;
    }
    occurrences += 1;
    offset = match + text.length;
  }
}

function valueEvent(value: string): Event {
  return {
    target: {
      value
    }
  } as unknown as Event;
}

function successfulSearchState(offset: number, canNext: boolean): FrontendSearchState {
  return {
    kind: 'success',
    request: {
      indexId: 'public',
      query: 'alpha',
      offset,
      limit: defaultSearchLimit
    },
    response: {
      requestId: 'req-search',
      correlationId: 'corr-search',
      indexId: 'public',
      offset,
      limit: defaultSearchLimit,
      returnedCount: defaultSearchLimit,
      resultWindowLimit: 100,
      totalCountDisclosure: 'NOT_DISCLOSED',
      hits: Array.from({ length: defaultSearchLimit }, (_value, index) => ({
        rank: offset + index + 1,
        fallbackText: `Result ${offset + index + 1}`,
        displayMetadata: {
          state: 'NOT_RETURNED' as const
        }
      }))
    },
    canPrevious: offset > 0,
    canNext
  };
}

function emptyAdminCapabilities() {
  return {
    adminConsole: false,
    indexLifecycle: false,
    securityAdministration: false,
    accessPolicyAdministration: false,
    operationsAdministration: false,
    keyProviderAdministration: false,
    pipelineAdministration: false,
    auditRead: false
  };
}

function assertNoUnsafeRecoveryCompletionControls(): void {
  const lowerTemplate = searchHomeTemplate.toLowerCase();
  for (const prohibitedText of [
    'recovery-token',
    'recoverytoken',
    'name="token"',
    'reset totp',
    'totp reset',
    'totp-reset',
    'confirmationcode',
    'subjectid',
    'transactiontoken',
    'account found',
    'account not found',
    'smtp',
    'stack trace',
    'internal error'
  ]) {
    assert.equal(lowerTemplate.includes(prohibitedText), false);
  }
}

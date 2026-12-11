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

import { AsyncPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnDestroy } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { Observable, Subscription, of, tap } from 'rxjs';

import {
  AuthCapabilitiesService,
  FrontendAuthCapabilitiesState,
  externalProviderCapabilityAvailable,
  localLoginCapabilityAvailable,
  oidcProvider,
  oidcProviderAvailable,
  recoveryCapabilityAvailable,
  recoveryTotpCompletionAvailable,
  samlProvider,
  samlProviderAvailable,
  selfServiceRecoveryRequestAvailable,
  unavailableAuthCapabilitiesState
} from '../../core/auth/auth-capabilities.service';
import {
  AuthExternalIdentityProviderFamily,
  AuthExternalIdentityProviderSummary
} from '../../core/api/public-backend-api.service';
import { I18nService } from '../../core/i18n/i18n.service';
import { UiLanguage, initialLanguage } from '../../core/i18n/language-preferences';
import { TranslatePipe } from '../../core/i18n/translate.pipe';
import { translate } from '../../core/i18n/translations';
import {
  AccountRecoveryActionState,
  AccountRecoveryService,
  idleAccountRecoveryActionState
} from '../../core/auth/account-recovery.service';
import { LocalAuthActionState, LocalAuthService, idleLocalAuthActionState } from '../../core/auth/local-auth.service';
import { RedactedError } from '../../core/errors/redacted-error';
import {
  FrontendIndexListState,
  FrontendIndexOption,
  hasSearchableIndexes,
  hasVisibleIndexes,
  selectableIndexes
} from '../../core/indexes/index-list-state';
import { IndexListService } from '../../core/indexes/index-list.service';
import { FrontendSearchState, defaultSearchLimit, maximumSearchVisibleResults } from '../../core/search/search-state';
import { SearchService } from '../../core/search/search.service';
import {
  SafeSessionDisplay,
  SessionDisplayPolicy
} from '../../core/session/session-display-policy';
import {
  FrontendSessionState,
  anonymousSessionState,
  safeSessionDisplay
} from '../../core/session/session-state';
import { SessionService } from '../../core/session/session.service';
import { RedactedErrorComponent } from '../../shared/error/redacted-error.component';
import { DisplaySearchResult, displaySearchResult } from './search-result-display';

@Component({
  selector: 'egothor-search-home',
  standalone: true,
  imports: [
    AsyncPipe,
    RedactedErrorComponent,
    TranslatePipe
  ],
  templateUrl: './search-home.component.html',
  styleUrl: './search-home.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush
})
/** Presents authorized search targets, federated pages and safe session actions. */
export class SearchHomeComponent implements OnDestroy {
  protected readonly sessionState$: Observable<FrontendSessionState>;
  protected readonly indexListState$: Observable<FrontendIndexListState>;
  protected readonly searchState$: Observable<FrontendSearchState>;
  protected readonly authState$: Observable<LocalAuthActionState>;
  protected readonly recoveryState$: Observable<AccountRecoveryActionState>;
  protected readonly authCapabilitiesState$: Observable<FrontendAuthCapabilitiesState>;
  protected readonly language$: Observable<UiLanguage>;
  protected readonly localLoginCapabilityAvailable = localLoginCapabilityAvailable;
  protected readonly recoveryCapabilityAvailable = recoveryCapabilityAvailable;
  protected readonly selfServiceRecoveryRequestAvailable = selfServiceRecoveryRequestAvailable;
  protected readonly externalProviderCapabilityAvailable = externalProviderCapabilityAvailable;
  protected readonly oidcProviderAvailable = oidcProviderAvailable;
  protected readonly samlProviderAvailable = samlProviderAvailable;
  protected readonly searchResultPages = Array.from(
    { length: maximumSearchVisibleResults / defaultSearchLimit },
    (_value: unknown, index: number) => index + 1
  );
  protected query = '';
  protected selectedIndex = '';
  protected loginPanelOpen = false;
  protected loginUsername = '';
  protected loginPassword = '';
  protected loginTotpCode = '';
  protected recoveryPanelOpen = false;
  protected recoveryUsername = '';
  protected recoveryConfirmUsername = '';
  protected recoverySecret = '';
  protected recoveryNewPassword = '';
  protected recoveryNewPasswordConfirm = '';
  protected recoveryCompletionStep: 'confirm' | 'password' | 'totp' | 'enrollment' = 'confirm';
  private readonly sessionService?: SessionService;
  private readonly indexListService?: IndexListService;
  private readonly searchService: SearchService;
  private readonly localAuthService: LocalAuthService;
  private readonly accountRecoveryService: AccountRecoveryService;
  private readonly routeSubscription?: Subscription;
  private readonly sessionSubscription: Subscription;
  private seenSessionState = false;

  public constructor(
    sessionService?: SessionService,
    indexListService?: IndexListService,
    searchService?: SearchService,
    localAuthService?: LocalAuthService,
    authCapabilitiesService?: AuthCapabilitiesService,
    accountRecoveryService?: AccountRecoveryService,
    i18nService?: I18nService,
    route?: ActivatedRoute
  ) {
    this.sessionService = sessionService;
    this.indexListService = indexListService;
    this.searchService = searchService ?? noopSearchService();
    this.localAuthService = localAuthService ?? noopLocalAuthService();
    this.accountRecoveryService = accountRecoveryService ?? noopAccountRecoveryService();
    this.sessionState$ = sessionService?.state$ ?? of(anonymousSessionState);
    this.sessionSubscription = this.sessionState$.subscribe(() => {
      if (this.seenSessionState) {
        this.query = '';
        this.selectedIndex = '';
        this.searchService.clear();
        this.indexListService?.refresh();
      }
      this.seenSessionState = true;
    });
    this.indexListState$ = (indexListService?.state$ ?? of<FrontendIndexListState>({
      kind: 'ready',
      indexes: []
    })).pipe(
      tap((state: FrontendIndexListState) => {
        this.selectFirstSearchableIndex(state);
      })
    );
    this.searchState$ = this.searchService.state$;
    this.authState$ = this.localAuthService.state$;
    this.recoveryState$ = this.accountRecoveryService.state$;
    this.authCapabilitiesState$ = authCapabilitiesService?.state$ ?? of(unavailableAuthCapabilitiesState);
    this.language$ = i18nService?.language$ ?? of(initialLanguage);
    this.routeSubscription = route?.queryParamMap.subscribe((parameters) => {
      this.applyRequestedAuthPanel(parameters.get('auth'));
    });
  }

  public ngOnDestroy(): void {
    this.routeSubscription?.unsubscribe();
    this.sessionSubscription.unsubscribe();
    this.searchService.clear();
    this.clearLoginSecrets();
    this.clearRecoverySecrets();
  }

  protected hasVisibleIndexes(state: FrontendIndexListState): boolean {
    return hasVisibleIndexes(state);
  }

  protected hasSearchableIndexes(state: FrontendIndexListState): boolean {
    return hasSearchableIndexes(state);
  }

  protected selectableIndexes(state: FrontendIndexListState): readonly FrontendIndexOption[] {
    return selectableIndexes(state);
  }

  protected expectedUnauthenticatedIndexListUnavailable(state: FrontendIndexListState): boolean {
    return state.kind === 'unavailable' && expectedUnauthenticatedIndexListError(state.error);
  }

  protected searchDisabled(state: FrontendIndexListState): boolean {
    return !this.selectableIndexes(state).some((index: FrontendIndexOption) => index.id === this.selectedIndex);
  }

  protected runSearch(state: FrontendIndexListState): void {
    if (this.searchService.isSearching()) {
      return;
    }
    this.searchService.search({
      selectedIndex: this.selectedIndexOption(state),
      query: this.query,
      offset: 0,
      limit: defaultSearchLimit
    });
  }

  protected updateQuery(event: Event): void {
    this.query = controlValue(event);
    this.searchService.clear();
  }

  protected updateSelectedIndex(event: Event): void {
    this.selectedIndex = controlValue(event);
    this.searchService.clear();
  }

  protected updateLoginUsername(event: Event): void {
    this.loginUsername = controlValue(event);
  }

  protected updateLoginPassword(event: Event): void {
    this.loginPassword = controlValue(event);
  }

  protected updateLoginTotpCode(event: Event): void {
    this.loginTotpCode = controlValue(event);
  }

  protected updateRecoveryUsername(event: Event): void {
    this.recoveryUsername = controlValue(event);
  }

  protected updateRecoveryConfirmUsername(event: Event): void {
    this.recoveryConfirmUsername = controlValue(event);
  }

  protected updateRecoverySecret(event: Event): void {
    this.recoverySecret = controlValue(event);
  }

  protected updateRecoveryNewPassword(event: Event): void {
    this.recoveryNewPassword = controlValue(event);
  }

  protected updateRecoveryNewPasswordConfirm(event: Event): void {
    this.recoveryNewPasswordConfirm = controlValue(event);
  }

  protected showLoginPanel(capabilitiesState: FrontendAuthCapabilitiesState): void {
    if (!localLoginCapabilityAvailable(capabilitiesState)
        && !oidcProvider(capabilitiesState, 'MICROSOFT_ENTRA')
        && !oidcProvider(capabilitiesState, 'GOOGLE')
        && !oidcProvider(capabilitiesState, 'GENERIC_OIDC')
        && !samlProvider(capabilitiesState)) {
      return;
    }
    this.loginPanelOpen = true;
    this.localAuthService.reset();
  }

  protected oidcProviderLabel(
    capabilitiesState: FrontendAuthCapabilitiesState,
    family: AuthExternalIdentityProviderFamily
  ): string {
    const provider = oidcProvider(capabilitiesState, family);
    return provider?.displayName ?? oidcFallbackLabel(family);
  }

  protected oidcProviderDisabledText(
    capabilitiesState: FrontendAuthCapabilitiesState,
    family: AuthExternalIdentityProviderFamily,
    language: UiLanguage = initialLanguage
  ): string {
    return oidcProviderAvailable(capabilitiesState, family)
      ? translate('login.available', language)
      : translate('login.notConfigured', language);
  }

  protected startOidcLogin(
    capabilitiesState: FrontendAuthCapabilitiesState,
    family: AuthExternalIdentityProviderFamily
  ): void {
    const provider: AuthExternalIdentityProviderSummary | undefined = oidcProvider(capabilitiesState, family);
    if (!oidcProviderAvailable(capabilitiesState, family)
        || !provider?.loginPath
        || !safeSameOriginLoginPath(provider.loginPath)) {
      return;
    }
    globalThis.location.assign(provider.loginPath);
  }

  protected samlProviderDisabledText(
    capabilitiesState: FrontendAuthCapabilitiesState,
    language: UiLanguage = initialLanguage
  ): string {
    return samlProviderAvailable(capabilitiesState)
      ? translate('login.available', language)
      : translate('login.notConfigured', language);
  }

  protected startSamlLogin(capabilitiesState: FrontendAuthCapabilitiesState): void {
    const provider: AuthExternalIdentityProviderSummary | undefined = samlProvider(capabilitiesState);
    if (!samlProviderAvailable(capabilitiesState) || !provider?.loginPath || !safeSameOriginLoginPath(provider.loginPath)) {
      return;
    }
    globalThis.location.assign(provider.loginPath);
  }

  protected hideLoginPanel(): void {
    this.loginPanelOpen = false;
    this.clearLoginSecrets();
    this.localAuthService.reset();
  }

  protected showRecoveryPanel(capabilitiesState: FrontendAuthCapabilitiesState): void {
    if (!selfServiceRecoveryRequestAvailable(capabilitiesState) && !recoveryCapabilityAvailable(capabilitiesState)) {
      return;
    }
    this.loginPanelOpen = false;
    this.clearLoginSecrets();
    this.recoveryPanelOpen = true;
    this.recoveryCompletionStep = 'confirm';
    this.accountRecoveryService.reset();
  }

  protected hideRecoveryPanel(): void {
    this.recoveryPanelOpen = false;
    this.clearRecoverySecrets();
    this.accountRecoveryService.reset();
  }

  protected recoveryRequestDisabled(state: AccountRecoveryActionState): boolean {
    return state.kind === 'loading';
  }

  protected recoveryActionDisabled(state: AccountRecoveryActionState): boolean {
    return state.kind === 'loading';
  }

  protected submitRecoveryRequest(capabilitiesState: FrontendAuthCapabilitiesState): void {
    if (!selfServiceRecoveryRequestAvailable(capabilitiesState)) {
      return;
    }
    this.accountRecoveryService.requestRecovery(this.recoveryUsername).subscribe((result) => {
      if (result.ok || result.statusCode === 400) {
        this.clearRecoverySecrets();
      }
    });
  }

  protected submitRecoveryConfirm(capabilitiesState: FrontendAuthCapabilitiesState): void {
    if (!recoveryCapabilityAvailable(capabilitiesState)) {
      return;
    }
    this.accountRecoveryService.confirmRecovery(
      this.recoveryConfirmUsername,
      this.recoverySecret
    ).subscribe((result) => {
      this.recoverySecret = '';
      if (result.ok) {
        this.recoveryCompletionStep = 'password';
      }
    });
  }

  protected submitRecoveryPassword(capabilitiesState: FrontendAuthCapabilitiesState): void {
    if (!recoveryCapabilityAvailable(capabilitiesState)) {
      this.clearRecoverySecrets();
      this.accountRecoveryService.reset();
      return;
    }
    this.accountRecoveryService.completePassword(
      this.recoveryNewPassword,
      this.recoveryNewPasswordConfirm
    ).subscribe((result) => {
      this.clearRecoveryPasswordFields();
      if (result.ok && !result.body.totpPendingRebind) {
        this.finishRecoveryToLogin();
      } else if (result.ok && recoveryTotpCompletionAvailable(capabilitiesState)) {
        this.recoveryCompletionStep = 'totp';
      } else if (result.ok) {
        this.clearRecoverySecrets();
        this.accountRecoveryService.failTotpContinuationUnavailable();
      }
    });
  }

  protected submitRecoveryTotp(capabilitiesState: FrontendAuthCapabilitiesState): void {
    if (this.recoveryCompletionStep !== 'totp' || !recoveryTotpCompletionAvailable(capabilitiesState)) {
      this.clearRecoverySecrets();
      this.accountRecoveryService.failTotpContinuationUnavailable();
      return;
    }
    this.accountRecoveryService.completeTotp().subscribe((result) => {
      if (!result.ok) {
        return;
      }
      if (!result.body.totpProvisioningSecret && !result.body.totpSecretRef) {
        this.finishRecoveryToLogin();
      } else {
        this.recoveryCompletionStep = 'enrollment';
      }
    });
  }

  protected continueAfterTotpEnrollment(): void {
    this.finishRecoveryToLogin();
  }

  protected loginDisabled(state: LocalAuthActionState): boolean {
    return state.kind === 'loading';
  }

  protected submitLogin(capabilitiesState: FrontendAuthCapabilitiesState): void {
    if (!localLoginCapabilityAvailable(capabilitiesState)) {
      this.hideLoginPanel();
      return;
    }
    this.localAuthService.login({
      username: this.loginUsername,
      password: this.loginPassword,
      totpCode: this.loginTotpCode
    }).subscribe((result) => {
      this.clearLoginSecrets();
      if (!result.ok) {
        return;
      }
      this.loginPanelOpen = false;
      this.refreshSessionContext();
    });
  }

  protected logoutDisabled(state: LocalAuthActionState): boolean {
    return state.kind === 'loading';
  }

  protected logout(): void {
    this.localAuthService.logout().subscribe((result) => {
      if (!result.ok) {
        return;
      }
      this.query = '';
      this.selectedIndex = '';
      this.refreshSessionContext();
    });
  }

  protected previousPage(): void {
    this.searchService.previous();
  }

  protected nextPage(): void {
    this.searchService.next();
  }

  protected restartSearch(): void {
    this.searchService.restartFromFirstPage();
  }

  protected currentSearchPage(state: FrontendSearchState): number {
    if (state.kind !== 'success' && state.kind !== 'empty' && state.kind !== 'loading') {
      return 1;
    }
    return Math.floor(state.request.offset / state.request.limit) + 1;
  }

  protected showPagination(state: FrontendSearchState): boolean {
    if (state.kind === 'success') {
      return state.canPrevious || state.canNext;
    }
    return state.kind === 'empty' && state.canPrevious;
  }

  protected searchPageDisabled(state: FrontendSearchState, page: number): boolean {
    if (state.kind !== 'success' && state.kind !== 'empty') {
      return true;
    }
    if (!Number.isInteger(page) || page < 1 || page > this.searchResultPages.length) {
      return true;
    }
    const currentPage = this.currentSearchPage(state);
    if (page === currentPage) {
      return true;
    }
    const requestedOffset = (page - 1) * state.request.limit;
    if (requestedOffset >= maximumSearchVisibleResults) {
      return true;
    }
    if (state.response.totalCountDisclosure !== 'NOT_DISCLOSED' && state.response.totalCount !== undefined) {
      return requestedOffset >= state.response.totalCount;
    }
    return page > currentPage + 1 || (page === currentPage + 1 && (state.kind !== 'success' || !state.canNext));
  }

  protected runSearchPage(state: FrontendIndexListState, searchState: FrontendSearchState, page: number): void {
    if (this.searchService.isSearching() || this.searchPageDisabled(searchState, page)
        || (searchState.kind !== 'success' && searchState.kind !== 'empty')) {
      return;
    }
    this.searchService.search({
      selectedIndex: this.selectedIndexOption(state),
      query: searchState.request.query,
      offset: (page - 1) * searchState.request.limit,
      limit: searchState.request.limit
    });
  }

  protected displayResults(state: FrontendSearchState): readonly DisplaySearchResult[] {
    if (state.kind !== 'success') {
      return [];
    }
    return state.response.hits.map(displaySearchResult);
  }

  protected currentWindowText(state: FrontendSearchState, language: UiLanguage = initialLanguage): string {
    if (state.kind !== 'success' && state.kind !== 'empty') {
      return '';
    }
    const first = state.request.offset + 1;
    const last = state.request.offset + state.response.returnedCount;
    if (state.response.returnedCount === 0) {
      return language === 'cs'
        ? `Žádné výsledky od offsetu ${state.request.offset}`
        : `No results at offset ${state.request.offset}`;
    }
    return language === 'cs' ? `Zobrazeno ${first}-${last}` : `Showing ${first}-${last}`;
  }

  private selectFirstSearchableIndex(state: FrontendIndexListState): void {
    const indexes = selectableIndexes(state);
    if (indexes.some((index: FrontendIndexOption) => index.id === this.selectedIndex)) {
      return;
    }
    if (this.selectedIndex) {
      this.query = '';
      this.searchService.clear();
    }
    this.selectedIndex = indexes[0]?.id ?? '';
  }

  private selectedIndexOption(state: FrontendIndexListState): FrontendIndexOption | undefined {
    if (state.kind !== 'ready') {
      return undefined;
    }
    return state.indexes.find((index: FrontendIndexOption) => index.id === this.selectedIndex);
  }

  private refreshSessionContext(): void {
    this.sessionService?.refresh();
    this.indexListService?.refresh();
    this.searchService.clear();
  }

  private clearLoginSecrets(): void {
    this.loginUsername = '';
    this.loginPassword = '';
    this.loginTotpCode = '';
  }

  private clearRecoverySecrets(): void {
    this.recoveryUsername = '';
    this.recoveryConfirmUsername = '';
    this.recoverySecret = '';
    this.recoveryCompletionStep = 'confirm';
    this.clearRecoveryPasswordFields();
  }

  private clearRecoveryPasswordFields(): void {
    this.recoveryNewPassword = '';
    this.recoveryNewPasswordConfirm = '';
  }

  private finishRecoveryToLogin(): void {
    this.clearRecoverySecrets();
    this.recoveryPanelOpen = false;
    this.loginPanelOpen = true;
    this.localAuthService.reset();
    this.accountRecoveryService.finishCompletion();
  }

  private applyRequestedAuthPanel(authPanel: string | null): void {
    if (authPanel === 'sign-in') {
      this.recoveryPanelOpen = false;
      this.loginPanelOpen = true;
      this.accountRecoveryService.reset();
      return;
    }
    if (authPanel === 'recovery') {
      this.loginPanelOpen = false;
      this.clearLoginSecrets();
      this.recoveryPanelOpen = true;
      this.recoveryCompletionStep = 'confirm';
      this.accountRecoveryService.reset();
    }
  }
}

/** Session action offered by the authentication panel. */
export type AuthPanelAction = 'none' | 'signIn' | 'signOut' | 'unavailable';

/**
 * Returns the session label and status allowed by the display policy.
 *
 * @param state - The current frontend session state.
 * @param policy - The policy that controls disclosure of session identifiers.
 * @returns The session data permitted for display.
 */
export function authPanelSessionDisplay(
  state: FrontendSessionState,
  policy: SessionDisplayPolicy
): SafeSessionDisplay {
  return safeSessionDisplay(state, policy);
}

/**
 * Selects the action available in the authentication panel.
 *
 * @param state - The current frontend session state.
 * @param capabilitiesState - The advertised authentication capability state.
 * @returns The action to render, including absence or unavailability of an action.
 */
export function authPanelAction(
  state: FrontendSessionState,
  capabilitiesState: FrontendAuthCapabilitiesState = unavailableAuthCapabilitiesState
): AuthPanelAction {
  if (state.kind === 'anonymous') {
    if (localLoginCapabilityAvailable(capabilitiesState)
        || oidcProvider(capabilitiesState, 'MICROSOFT_ENTRA')
        || oidcProvider(capabilitiesState, 'GOOGLE')
        || oidcProvider(capabilitiesState, 'GENERIC_OIDC')
        || samlProvider(capabilitiesState)) {
      return 'signIn';
    }
    if (capabilitiesState.kind === 'loading') {
      return 'none';
    }
    return 'unavailable';
  }
  if (state.kind === 'authenticated') {
    return 'signOut';
  }
  return 'none';
}

/**
 * Identifies an index-list error that asks the caller to authenticate.
 *
 * @param error - The redacted failure from index-list discovery.
 * @returns Whether the status, code, or category indicates that authentication is required.
 */
export function expectedUnauthenticatedIndexListError(error: RedactedError): boolean {
  return error.statusCode === 401
      || error.errorCode === 'UNAUTHENTICATED'
      || error.category === 'authenticationRequired';
}

/**
 * Reports whether the current session advertises an administration console entry point.
 *
 * @param state - The current frontend session state.
 * @returns Whether an authenticated session advertises console access.
 */
export function adminConsoleEntryAvailable(state: FrontendSessionState): boolean {
  return state.kind === 'authenticated' && state.adminCapabilities.adminConsole;
}

function noopSearchService(): SearchService {
  return {
    state$: of({
      kind: 'idle'
    }),
    isSearching: () => false,
    search: () => undefined,
    next: () => undefined,
    previous: () => undefined,
    clear: () => undefined
  } as unknown as SearchService;
}

function noopLocalAuthService(): LocalAuthService {
  return {
    state$: of(idleLocalAuthActionState),
    login: () => of({
      ok: false,
      statusCode: 0,
      error: {
        title: 'Sign in unavailable',
        message: 'The login endpoint is not configured for this frontend instance.',
        category: 'system'
      }
    }),
    logout: () => of({
      ok: true,
      statusCode: 200,
      body: {
        status: 'LOGGED_OUT',
        requestId: 'not-configured',
        correlationId: 'not-configured'
      }
    }),
    reset: () => undefined
  } as unknown as LocalAuthService;
}

function noopAccountRecoveryService(): AccountRecoveryService {
  return {
    state$: of(idleAccountRecoveryActionState),
    requestRecovery: () => of({
      ok: false,
      statusCode: 0,
      error: {
        title: 'Account recovery unavailable',
        message: 'The recovery endpoint is not configured for this frontend instance.',
        category: 'system'
      }
    }),
    confirmRecovery: () => of({
      ok: false,
      statusCode: 0,
      error: {
        title: 'Account recovery unavailable',
        message: 'The recovery endpoint is not configured for this frontend instance.',
        category: 'system'
      }
    }),
    completePassword: () => of({
      ok: false,
      statusCode: 0,
      error: {
        title: 'Account recovery unavailable',
        message: 'The recovery endpoint is not configured for this frontend instance.',
        category: 'system'
      }
    }),
    completeTotp: () => of({
      ok: false,
      statusCode: 0,
      error: {
        title: 'Account recovery unavailable',
        message: 'The recovery endpoint is not configured for this frontend instance.',
        category: 'system'
      }
    }),
    finishCompletion: () => undefined,
    failTotpContinuationUnavailable: () => undefined,
    reset: () => undefined
  } as unknown as AccountRecoveryService;
}

function oidcFallbackLabel(family: AuthExternalIdentityProviderFamily): string {
  if (family === 'MICROSOFT_ENTRA') {
    return 'Microsoft Entra ID';
  }
  if (family === 'GOOGLE') {
    return 'Google';
  }
  if (family === 'GENERIC_OIDC') {
    return 'Generic OIDC';
  }
  return 'External identity';
}

function safeSameOriginLoginPath(path: string): boolean {
  return path.startsWith('/')
    && !path.startsWith('//')
    && !path.includes('\\')
    && !path.includes('\n')
    && !path.includes('\r');
}

function controlValue(event: Event): string {
  const target = event.target as { readonly value?: unknown } | null;
  return typeof target?.value === 'string' ? target.value : '';
}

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
import { ChangeDetectionStrategy, Component, ElementRef, HostListener, OnDestroy } from '@angular/core';
import {
  NavigationEnd,
  NavigationError,
  NavigationStart,
  Route,
  RouteConfigLoadEnd,
  RouteConfigLoadStart,
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet
} from '@angular/router';
import { BehaviorSubject, Observable, Subscription, of } from 'rxjs';

import {
  AuthCapabilitiesService,
  FrontendAuthCapabilitiesState,
  localLoginCapabilityAvailable,
  oidcProviderAvailable,
  recoveryCapabilityAvailable,
  samlProviderAvailable,
  selfServiceRecoveryRequestAvailable,
  unavailableAuthCapabilitiesState
} from './core/auth/auth-capabilities.service';
import { LocalAuthActionState, LocalAuthService, idleLocalAuthActionState } from './core/auth/local-auth.service';
import { IndexListService } from './core/indexes/index-list.service';
import { FrontendSearchState, idleSearchState } from './core/search/search-state';
import { SearchService } from './core/search/search.service';
import { defaultSessionDisplayPolicy } from './core/session/session-display-policy';
import { FrontendSessionState, anonymousSessionState, safeSessionDisplay } from './core/session/session-state';
import { I18nService } from './core/i18n/i18n.service';
import { EgothorRuntimeConfig, RuntimeConfigService, defaultRuntimeConfig } from './core/runtime/runtime-config';
import { SessionService } from './core/session/session.service';
import { TranslatePipe } from './core/i18n/translate.pipe';
import { LanguageSelectorComponent } from './shared/i18n/language-selector.component';

@Component({
  selector: 'egothor-root',
  standalone: true,
  imports: [
    AsyncPipe,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    LanguageSelectorComponent,
    TranslatePipe
  ],
  templateUrl: './app.component.html',
  styleUrl: './app.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class AppComponent implements OnDestroy {
  protected readonly applicationTitle = 'EGOTHOR';
  protected readonly sessionState$: Observable<FrontendSessionState>;
  protected readonly authState$: Observable<LocalAuthActionState>;
  protected readonly authCapabilitiesState$: Observable<FrontendAuthCapabilitiesState>;
  protected readonly searchState$: Observable<FrontendSearchState>;
  protected readonly language$;
  protected readonly runtimeConfig$: Observable<EgothorRuntimeConfig>;
  protected readonly adminRouteLoadState$ = new BehaviorSubject<AdminRouteLoadState>(idleAdminRouteLoadState);
  protected readonly displayPolicy = defaultSessionDisplayPolicy;
  protected readonly safeSessionDisplay = safeSessionDisplay;
  protected accountMenuOpen = false;
  protected adminShellActive = false;
  private readonly routerEventsSubscription?: Subscription;

  public constructor(
    private readonly sessionService?: SessionService,
    router?: Router,
    i18nService?: I18nService,
    runtimeConfigService?: RuntimeConfigService,
    private readonly localAuthService?: LocalAuthService,
    private readonly indexListService?: IndexListService,
    private readonly searchService?: SearchService,
    private readonly hostElement?: ElementRef<HTMLElement>,
    authCapabilitiesService?: AuthCapabilitiesService
  ) {
    this.sessionState$ = sessionService?.state$ ?? of(anonymousSessionState);
    this.authState$ = localAuthService?.state$ ?? of(idleLocalAuthActionState);
    this.authCapabilitiesState$ = authCapabilitiesService?.state$ ?? of(unavailableAuthCapabilitiesState);
    this.searchState$ = searchService?.state$ ?? of(idleSearchState);
    this.language$ = i18nService?.language$ ?? of('en');
    this.runtimeConfig$ = runtimeConfigService?.config$ ?? of(defaultRuntimeConfig);
    this.adminShellActive = navigationTargetsAdminConsole(router?.url ?? '');
    this.routerEventsSubscription = router?.events.subscribe((event) => {
      this.handleRouterEvent(event);
    });
  }

  public ngOnDestroy(): void {
    this.routerEventsSubscription?.unsubscribe();
  }

  protected adminConsoleEntryAvailable(state: FrontendSessionState): boolean {
    return adminConsoleEntryAvailable(state);
  }

  protected toggleAccountMenu(): void {
    this.accountMenuOpen = !this.accountMenuOpen;
  }

  protected closeAccountMenu(): void {
    this.accountMenuOpen = false;
  }

  @HostListener('document:click', ['$event'])
  protected closeAccountMenuFromDocumentClick(event: MouseEvent): void {
    if (!this.accountMenuOpen || this.eventTargetsAccountMenu(event)) {
      return;
    }
    this.closeAccountMenu();
  }

  @HostListener('document:keydown.escape')
  protected closeAccountMenuFromEscape(): void {
    this.closeAccountMenu();
  }

  protected localPasswordSession(state: FrontendSessionState): boolean {
    return state.kind === 'authenticated' && state.authenticationMethodFamily === 'LOCAL_PASSWORD_MFA';
  }

  protected publicSignInAvailable(state: FrontendAuthCapabilitiesState): boolean {
    return publicSignInAvailable(state);
  }

  protected publicRecoveryAvailable(state: FrontendAuthCapabilitiesState): boolean {
    return publicRecoveryAvailable(state);
  }

  protected searchResultsActive(state: FrontendSearchState): boolean {
    return state.kind === 'success' || state.kind === 'empty' || state.kind === 'backendError' || state.kind === 'unavailable';
  }

  protected logoutDisabled(state: LocalAuthActionState): boolean {
    return state.kind === 'loading';
  }

  protected logout(): void {
    if (!this.localAuthService) {
      return;
    }
    this.accountMenuOpen = false;
    this.localAuthService.logout().subscribe((result) => {
      if (!result.ok) {
        return;
      }
      this.sessionService?.refresh();
      this.indexListService?.refresh();
      this.searchService?.clear();
    });
  }

  protected reloadApplication(): void {
    globalThis.location.reload();
  }

  private handleRouterEvent(event: unknown): void {
    if (event instanceof NavigationStart) {
      this.closeAccountMenu();
      return;
    }
    if (event instanceof NavigationEnd) {
      this.adminShellActive = navigationTargetsAdminConsole(event.urlAfterRedirects);
      return;
    }
    if (event instanceof RouteConfigLoadStart && routeTargetsAdminConsole(event.route)) {
      this.adminRouteLoadState$.next({
        loading: true,
        failed: false
      });
      return;
    }
    if (event instanceof RouteConfigLoadEnd && routeTargetsAdminConsole(event.route)) {
      this.adminRouteLoadState$.next(idleAdminRouteLoadState);
      return;
    }
    if (event instanceof NavigationError && navigationTargetsAdminConsole(event.url)) {
      this.adminRouteLoadState$.next({
        loading: false,
        failed: true
      });
    }
  }

  private eventTargetsAccountMenu(event: Event): boolean {
    const target = event.target;
    if (!target || typeof (target as { nodeType?: unknown }).nodeType !== 'number') {
      return false;
    }
    const accountMenu = this.hostElement?.nativeElement.querySelector('.account-menu');
    return accountMenu?.contains(target as Node) ?? false;
  }
}

export function adminConsoleEntryAvailable(state: FrontendSessionState): boolean {
  return state.kind === 'authenticated' && state.adminCapabilities.adminConsole;
}

export function publicSignInAvailable(state: FrontendAuthCapabilitiesState): boolean {
  return localLoginCapabilityAvailable(state)
      || oidcProviderAvailable(state, 'MICROSOFT_ENTRA')
      || oidcProviderAvailable(state, 'GOOGLE')
      || oidcProviderAvailable(state, 'GENERIC_OIDC')
      || samlProviderAvailable(state);
}

export function publicRecoveryAvailable(state: FrontendAuthCapabilitiesState): boolean {
  return selfServiceRecoveryRequestAvailable(state) || recoveryCapabilityAvailable(state);
}

export interface AdminRouteLoadState {
  readonly loading: boolean;
  readonly failed: boolean;
}

export const idleAdminRouteLoadState: AdminRouteLoadState = {
  loading: false,
  failed: false
};

export function routeTargetsAdminConsole(route: Route): boolean {
  return route.path === 'console';
}

export function navigationTargetsAdminConsole(url: string): boolean {
  return url === '/console' || url.startsWith('/console?') || url.startsWith('/console#');
}

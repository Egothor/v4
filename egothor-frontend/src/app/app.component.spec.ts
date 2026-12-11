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
import { NavigationEnd, NavigationError, NavigationStart, RouteConfigLoadEnd, RouteConfigLoadStart, Router } from '@angular/router';
import { BehaviorSubject, Subject } from 'rxjs';

import {
  AdminRouteLoadState,
  AppComponent,
  adminConsoleEntryAvailable,
  navigationTargetsAdminConsole,
  publicRecoveryAvailable,
  publicSignInAvailable,
  routeTargetsAdminConsole
} from './app.component';
import { routes } from './app.routes';
import { translate } from './core/i18n/translations';

describe('AppComponent', () => {
  it('exposes the EGOTHOR shell title', () => {
    const component = new AppComponent() as unknown as { applicationTitle: string };

    assert.equal(component.applicationTitle, 'EGOTHOR');
  });

  it('gates the global console entry on authenticated session state', () => {
    assert.equal(adminConsoleEntryAvailable({
      kind: 'authenticated',
      subject: 'operator',
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      mfaSatisfied: true,
      adminCapabilities: {
        adminConsole: true,
        indexLifecycle: false,
        securityAdministration: false,
        accessPolicyAdministration: false,
        operationsAdministration: false,
        keyProviderAdministration: false,
        pipelineAdministration: false,
        auditRead: false
      }
    }), true);
    assert.equal(adminConsoleEntryAvailable({
      kind: 'authenticated',
      subject: 'operator',
      authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
      mfaSatisfied: true,
      adminCapabilities: {
        adminConsole: false,
        indexLifecycle: false,
        securityAdministration: false,
        accessPolicyAdministration: false,
        operationsAdministration: false,
        keyProviderAdministration: false,
        pipelineAdministration: false,
        auditRead: false
      }
    }), false);
    assert.equal(adminConsoleEntryAvailable({
      kind: 'anonymous'
    }), false);
    assert.equal(adminConsoleEntryAvailable({
      kind: 'loading'
    }), false);
  });

  it('renders capability-gated console navigation and account menu without external provider controls', () => {
    const parsedTemplate = parseTemplate(appTemplate, 'app.component.html');

    assert.deepEqual(parsedTemplate.errors ?? [], []);
    assert.equal(appTemplate.includes('routerLink="/console"'), true);
    assert.equal(appTemplate.includes('app.console'), true);
    assert.equal(appTemplate.includes('app.search'), false);
    assert.equal(appTemplate.includes('app.consoleUnavailable'), false);
    assert.equal(appTemplate.includes('egothor-language-selector'), true);
    assert.equal(appTemplate.includes('egothor-session-status'), false);
    assert.equal(appTemplate.includes('account.menuLabel'), true);
    assert.equal(appTemplate.includes('account.security'), true);
    assert.equal(appTemplate.includes("section: 'account-security'"), true);
    assert.equal(appTemplate.includes('account.securityUnavailable'), true);
    assert.equal(appTemplate.includes("[queryParams]=\"{ auth: 'sign-in' }\""), true);
    assert.equal(appTemplate.includes("[queryParams]=\"{ auth: 'recovery' }\""), true);
    assert.equal(appTemplate.includes('account.signInOnSearch'), false);
    assert.equal(appTemplate.includes('session.signOut'), true);
    assert.equal(appTemplate.includes('[class.app-main--admin]="adminShellActive"'), true);
    assert.equal(appTemplate.includes('skip-link'), true);
    assert.equal(appTemplate.includes('Microsoft'), false);
    assert.equal(appTemplate.includes('Google'), false);
    assert.equal(appTemplate.includes('OIDC'), false);
    assert.equal(appTemplate.includes('SAML'), false);
    assert.equal(appTemplate.includes('app.loadingAdmin'), true);
    assert.equal(appTemplate.includes('app.adminLoadFailed'), true);
    assert.equal(appTemplate.includes('privacy.noticeTitle'), true);
    assert.equal(appTemplate.includes('role="progressbar"'), true);
    assert.equal(appTemplate.includes('admin-route-loading__bar'), true);
    assert.equal(appTemplate.includes('runtimeConfig$'), true);
    assert.equal(appTemplate.includes('deployment.current'), true);
    assert.equal(appTemplate.includes('<mat-'), false);
    assert.equal(appTemplate.includes(' mat-'), false);
  });

  it('gates anonymous account menu actions on public authentication capabilities', () => {
    assert.equal(publicSignInAvailable({
      kind: 'unavailable'
    }), false);
    assert.equal(publicRecoveryAvailable({
      kind: 'unavailable'
    }), false);
    assert.equal(publicSignInAvailable(readyAuthCapabilitiesState()), true);
    assert.equal(publicRecoveryAvailable(readyAuthCapabilitiesState()), true);
  });

  it('opens an account menu with safe session actions', () => {
    const component = new AppComponent() as unknown as TestAppComponent;

    assert.equal(component.accountMenuOpen, false);
    component.toggleAccountMenu();
    assert.equal(component.accountMenuOpen, true);
    component.closeAccountMenu();
    assert.equal(component.accountMenuOpen, false);
    assert.equal(appTemplate.includes('Authorization'), false);
    assert.equal(appTemplate.includes('Bearer'), false);
    assert.equal(appTemplate.includes('Cookie'), false);
    assert.equal(appTemplate.includes('raw claims'), false);
    assert.equal(appTemplate.includes('provider secrets'), false);
  });

  it('dismisses the account menu on outside click, Escape, and navigation', () => {
    const accountTarget = {
      nodeType: 1
    };
    const outsideTarget = {
      nodeType: 1
    };
    const accountMenu = {
      contains: (target: unknown) => target === accountTarget
    };
    const hostElement = {
      nativeElement: {
        querySelector: (selector: string) => selector === '.account-menu' ? accountMenu : null
      }
    };
    const events = new Subject<unknown>();
    const component = new AppComponent(undefined, {
      events: events.asObservable(),
      url: '/'
    } as unknown as Router, undefined, undefined, undefined, undefined, undefined, hostElement as never) as unknown as TestAppComponent;

    component.toggleAccountMenu();
    component.closeAccountMenuFromDocumentClick({ target: accountTarget } as unknown as MouseEvent);
    assert.equal(component.accountMenuOpen, true);

    component.closeAccountMenuFromDocumentClick({ target: outsideTarget } as unknown as MouseEvent);
    assert.equal(component.accountMenuOpen, false);

    component.toggleAccountMenu();
    component.closeAccountMenuFromEscape();
    assert.equal(component.accountMenuOpen, false);

    component.toggleAccountMenu();
    events.next(new NavigationStart(1, '/console'));
    assert.equal(component.accountMenuOpen, false);
  });

  it('localizes session-status assistive labels in English and Czech', () => {
    const sessionTemplate = publicShellTemplates.find((source) => source.path.endsWith('session-status.component.html'));

    assert.notEqual(sessionTemplate, undefined);
    assert.equal(sessionTemplate?.contents.includes('sessionStatus.regionLabel'), true);
    assert.equal(sessionTemplate?.contents.includes('sessionStatus.badgeLabel'), true);
    assert.equal(sessionTemplate?.contents.includes('sessionStatus.displayPolicy'), true);
    assert.equal(translate('sessionStatus.regionLabel', 'en'), 'Session status');
    assert.equal(translate('sessionStatus.regionLabel', 'cs'), 'Stav relace');
    assert.equal(translate('sessionStatus.badgeLabel', 'cs'), 'Aktuální stav autentizace');
    assert.equal(translate('deployment.current', 'en'), 'Deployment:');
    assert.equal(translate('deployment.current', 'cs'), 'Nasazení:');
  });

  it('keeps the console route behind a lazy admin route bundle', () => {
    const consoleRoute = routes.find((route) => route.path === 'console');

    assert.equal(consoleRoute?.component, undefined);
    assert.equal(consoleRoute?.loadComponent, undefined);
    assert.equal(typeof consoleRoute?.loadChildren, 'function');
    assert.equal(appRoutesSource.includes('AdminConsoleComponent'), false);
    assert.equal(appRoutesSource.includes('admin-console.component'), false);
    assert.equal(appRoutesSource.includes("import('./features/admin/admin.routes')"), true);
    assert.equal(searchHomeSource.includes('admin-console'), false);
    assert.equal(searchHomeSource.includes('AdminConsole'), false);
  });

  it('keeps administrator API code outside the public shell import graph', () => {
    for (const source of publicShellSources) {
      assert.equal(source.contents.includes('features/admin'), false, source.path);
      assert.equal(source.contents.includes('admin-api-contracts'), false, source.path);
      assert.equal(source.contents.includes('AdminBackendApiService'), false, source.path);
      assert.equal(source.contents.includes('@angular/material'), false, source.path);
      assert.equal(source.contents.includes('FormsModule'), false, source.path);
      assert.equal(source.contents.includes('ReactiveFormsModule'), false, source.path);
    }

    for (const template of publicShellTemplates) {
      assert.equal(template.contents.includes('<mat-'), false, template.path);
      assert.equal(template.contents.includes(' mat-'), false, template.path);
      assert.equal(template.contents.includes('ngModel'), false, template.path);
    }

    for (const literal of representativeAdminEndpointLiterals) {
      for (const source of publicApiSources) {
        assert.equal(source.contents.includes(literal), false, `${source.path} contains ${literal}`);
      }
      assert.equal(adminApiSource.includes(literal), true, `admin API source contains ${literal}`);
    }
  });

  it('tracks administrator console lazy-route loading and failure state safely', () => {
    const events = new Subject<unknown>();
    const component = new AppComponent(undefined, {
      events: events.asObservable()
    } as unknown as Router) as unknown as TestAppComponent;

    assert.deepEqual(component.adminRouteLoadState$.getValue(), {
      loading: false,
      failed: false
    });

    events.next(new RouteConfigLoadStart({ path: 'console' }));
    assert.deepEqual(component.adminRouteLoadState$.getValue(), {
      loading: true,
      failed: false
    });

    events.next(new RouteConfigLoadEnd({ path: 'console' }));
    assert.deepEqual(component.adminRouteLoadState$.getValue(), {
      loading: false,
      failed: false
    });

    events.next(new RouteConfigLoadStart({ path: 'console' }));
    events.next(new NavigationError(7, '/console', new Error('chunk load failed')));
    assert.deepEqual(component.adminRouteLoadState$.getValue(), {
      loading: false,
      failed: true
    });

    component.ngOnDestroy();
    events.next(new RouteConfigLoadStart({ path: 'console' }));
    assert.deepEqual(component.adminRouteLoadState$.getValue(), {
      loading: false,
      failed: true
    });
  });

  it('uses a full-width app main layout while the admin console route is active', () => {
    const events = new Subject<unknown>();
    const component = new AppComponent(undefined, {
      events: events.asObservable(),
      url: '/'
    } as unknown as Router) as unknown as TestAppComponent;

    assert.equal(component.adminShellActive, false);
    events.next(new NavigationEnd(1, '/console?section=indexes', '/console?section=indexes'));
    assert.equal(component.adminShellActive, true);
    events.next(new NavigationEnd(2, '/', '/'));
    assert.equal(component.adminShellActive, false);
  });

  it('does not treat non-console route loading or errors as admin load state', () => {
    const events = new Subject<unknown>();
    const component = new AppComponent(undefined, {
      events: events.asObservable()
    } as unknown as Router) as unknown as TestAppComponent;

    events.next(new RouteConfigLoadStart({ path: 'reports' }));
    events.next(new NavigationError(8, '/search', new Error('search failure')));

    assert.deepEqual(component.adminRouteLoadState$.getValue(), {
      loading: false,
      failed: false
    });
  });

  it('recognizes only console lazy-route boundaries', () => {
    assert.equal(routeTargetsAdminConsole({ path: 'console' }), true);
    assert.equal(routeTargetsAdminConsole({ path: 'search' }), false);
    assert.equal(navigationTargetsAdminConsole('/console'), true);
    assert.equal(navigationTargetsAdminConsole('/console?tab=audit'), true);
    assert.equal(navigationTargetsAdminConsole('/console#security'), true);
    assert.equal(navigationTargetsAdminConsole('/search?return=/console'), false);
  });
});

interface TestAppComponent {
  readonly adminRouteLoadState$: BehaviorSubject<AdminRouteLoadState>;
  readonly accountMenuOpen: boolean;
  readonly adminShellActive: boolean;
  toggleAccountMenu: () => void;
  closeAccountMenu: () => void;
  closeAccountMenuFromDocumentClick: (event: MouseEvent) => void;
  closeAccountMenuFromEscape: () => void;
  ngOnDestroy: () => void;
}

const appTemplate = readFileSync(new URL('./app.component.html', import.meta.url), 'utf8');
const appRoutesSource = readFileSync(new URL('./app.routes.ts', import.meta.url), 'utf8');
const searchHomeSource = readFileSync(new URL('./features/search/search-home.component.ts', import.meta.url), 'utf8');
const publicShellSources = [
  sourceFile('./app.component.ts'),
  sourceFile('./features/search/search-home.component.ts'),
  sourceFile('./features/search/search-result-display.ts'),
  sourceFile('./core/auth/account-recovery.service.ts'),
  sourceFile('./core/auth/auth-capabilities.service.ts'),
  sourceFile('./core/auth/local-auth.service.ts'),
  sourceFile('./core/indexes/index-list.service.ts'),
  sourceFile('./core/session/session.service.ts'),
  sourceFile('./core/runtime/runtime-config.ts'),
  sourceFile('./core/search/search.service.ts'),
  sourceFile('./shared/error/redacted-error.component.ts'),
  sourceFile('./shared/session/session-status.component.ts')
];
const publicShellTemplates = [
  sourceFile('./app.component.html'),
  sourceFile('./features/search/search-home.component.html'),
  sourceFile('./shared/error/redacted-error.component.html'),
  sourceFile('./shared/session/session-status.component.html')
];
const publicApiSources = [
  sourceFile('./core/api/backend-api.service.ts'),
  sourceFile('./core/api/public-backend-api.service.ts')
];
const adminApiSource = readFileSync(new URL('./features/admin/admin-backend-api.service.ts', import.meta.url), 'utf8');
const representativeAdminEndpointLiterals = [
  '/v1/security/api-keys',
  '/v1/security/key-providers',
  '/v1/security/audit-events',
  '/v1/security/subjects',
  '/v1/security/groups',
  '/v1/security/roles',
  '/v1/security/external-bindings',
  '/v1/security/external-enrollment-policies',
  '/v1/security/external-enrollments',
  '/v1/pipelines/templates',
  '/v1/operations/requests/active',
  '/v1/operations/diagnostics/server',
  '/fsck'
];

function sourceFile(path: string): { readonly path: string; readonly contents: string } {
  return {
    path,
    contents: readFileSync(new URL(path, import.meta.url), 'utf8')
  };
}

function readyAuthCapabilitiesState(): never {
  return {
    kind: 'ready',
    capabilities: {
      localLogin: {
        enabled: true,
        usernamePassword: true,
        totp: 'REQUIRED'
      },
      recovery: {
        selfServiceRequest: true,
        selfServiceRequestState: 'ENABLED',
        adminIssuedCompletion: true,
        passwordCompletion: true,
        totpCompletion: true
      },
      externalIdentity: {
        enabled: false,
        providers: []
      },
      apiKey: {
        enabled: false
      },
      trustedProxyMtls: {
        enabled: false
      },
      browserSession: {
        enabled: true
      }
    }
  } as never;
}

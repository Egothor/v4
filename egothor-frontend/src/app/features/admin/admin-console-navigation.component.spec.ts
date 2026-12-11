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

import { anonymousSessionState, FrontendSessionState } from '../../core/session/session-state';
import { AdminConsoleNavigationComponent } from './admin-console-navigation.component';
import { adminConsoleNavigationGroups, AdminConsoleNavigationGroup, AdminConsoleNavigationItem } from './admin-console.component';

interface NavigationHarness {
  groupExpanded: (group: AdminConsoleNavigationGroup) => boolean;
  visibleItems: (group: AdminConsoleNavigationGroup) => readonly AdminConsoleNavigationItem[];
  itemAvailable: (item: AdminConsoleNavigationItem) => boolean;
}

describe('administrator navigation component', () => {
  it('expands the active group and exposes its stable URL destination', () => {
    const component = new AdminConsoleNavigationComponent();
    component.groups = adminConsoleNavigationGroups;
    component.selectedItem = adminConsoleNavigationGroups[1].items[0];
    component.expandedGroups = {};
    component.sessionState = authenticatedState();
    const view = component as unknown as NavigationHarness;

    assert.equal(view.groupExpanded(adminConsoleNavigationGroups[1]), true);
    assert.equal(view.visibleItems(adminConsoleNavigationGroups[1]).length, 4);
    assert.equal(view.visibleItems(adminConsoleNavigationGroups[0]).length, 0);
    assert.equal(view.itemAvailable(component.selectedItem), true);
    const template = readFileSync(new URL('./admin-console-navigation.component.html', import.meta.url), 'utf8');
    assert.equal(parseTemplate(template, 'admin-console-navigation.component.html').errors, null);
    assert.match(template, /\[queryParams\]="\{ section: item\.id \}"/);
    assert.match(template, /aria-current/);
    assert.match(template, /aria-expanded/);
  });

  it('keeps explicitly expanded groups visible when another section is active', () => {
    const component = new AdminConsoleNavigationComponent();
    component.selectedItem = adminConsoleNavigationGroups[1].items[0];
    component.expandedGroups = { [adminConsoleNavigationGroups[0].label]: true };
    const view = component as unknown as NavigationHarness;

    assert.equal(view.groupExpanded(adminConsoleNavigationGroups[0]), true);
    assert.equal(view.visibleItems(adminConsoleNavigationGroups[0]).length, 4);
  });

  it('does not offer a protected destination to an anonymous or limited session', () => {
    const component = new AdminConsoleNavigationComponent();
    const view = component as unknown as NavigationHarness;
    const indexItem = adminConsoleNavigationGroups[1].items[0];
    component.sessionState = anonymousSessionState;
    assert.equal(view.itemAvailable(indexItem), false);
    component.sessionState = authenticatedState(false);
    assert.equal(view.itemAvailable(indexItem), false);
    const metaItem = adminConsoleNavigationGroups[1].items[1];
    component.sessionState = authenticatedState(true);
    assert.equal(view.itemAvailable(indexItem), true);
    assert.equal(view.itemAvailable(metaItem), false);
    component.sessionState = {
      ...authenticatedState(true),
      adminCapabilities: {
        ...authenticatedState(true).adminCapabilities,
        metaIndexAdministration: true
      }
    };
    assert.equal(view.itemAvailable(metaItem), true);
  });

  it('returns focus to the mobile toggle when the navigation closes', () => {
    const component = new AdminConsoleNavigationComponent();
    let focused = 0;
    (component as unknown as { mobileToggle: { nativeElement: { focus: () => void } } }).mobileToggle = {
      nativeElement: { focus: () => { focused += 1; } }
    };

    component.focusMobileToggle();

    assert.equal(focused, 1);
  });
});

function authenticatedState(indexLifecycle = true): FrontendSessionState {
  return {
    kind: 'authenticated',
    subject: 'operator',
    authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
    mfaSatisfied: true,
    adminCapabilities: {
      adminConsole: true,
      indexLifecycle,
      securityAdministration: false,
      accessPolicyAdministration: false,
      operationsAdministration: false,
      keyProviderAdministration: false,
      pipelineAdministration: false,
      auditRead: false
    }
  };
}

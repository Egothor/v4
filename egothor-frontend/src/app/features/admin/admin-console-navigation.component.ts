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

import { Component, ElementRef, EventEmitter, Input, Output, ViewChild } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';

import type { UiLanguage } from '../../core/i18n/language-preferences';
import { TranslatePipe } from '../../core/i18n/translate.pipe';
import type { FrontendSessionState } from '../../core/session/session-state';
import type { AdminConsoleNavigationGroup, AdminConsoleNavigationItem } from './admin-console.component';

/** Text adapters for the localized administrator navigation. */
export interface AdminNavigationLabels {
  /** Returns the localized group label. */
  readonly group: (group: AdminConsoleNavigationGroup, language: UiLanguage) => string;
  /** Returns the localized item label. */
  readonly item: (item: AdminConsoleNavigationItem, language: UiLanguage) => string;
  /** Returns the localized item description. */
  readonly summary: (item: AdminConsoleNavigationItem, language: UiLanguage) => string;
}

@Component({
  selector: 'egothor-admin-console-navigation',
  standalone: true,
  imports: [MatButtonModule, RouterLink, TranslatePipe],
  templateUrl: './admin-console-navigation.component.html',
  styleUrl: './admin-console-navigation.component.scss'
})
/** Renders capability-aware administrator destinations and the compact mobile section switcher. */
export class AdminConsoleNavigationComponent {
  @ViewChild('mobileToggle') private mobileToggle?: ElementRef<HTMLButtonElement>;
  @Input({ required: true }) groups: readonly AdminConsoleNavigationGroup[] = [];
  @Input({ required: true }) selectedItem!: AdminConsoleNavigationItem;
  @Input({ required: true }) sessionState!: FrontendSessionState;
  @Input({ required: true }) language!: UiLanguage;
  @Input({ required: true }) labels!: AdminNavigationLabels;
  @Input({ required: true }) expandedGroups: Readonly<Record<string, boolean>> = {};
  @Input() mobileOpen = false;
  @Output() readonly mobileToggled = new EventEmitter<void>();
  @Output() readonly groupToggled = new EventEmitter<AdminConsoleNavigationGroup>();

  /** Returns keyboard focus to the mobile section switcher after its menu closes. */
  public focusMobileToggle(): void {
    this.mobileToggle?.nativeElement.focus();
  }

  protected groupExpanded(group: AdminConsoleNavigationGroup): boolean {
    return group.items.some((item: AdminConsoleNavigationItem) => item.id === this.selectedItem.id)
      || this.expandedGroups[group.label] === true;
  }

  protected visibleItems(group: AdminConsoleNavigationGroup): readonly AdminConsoleNavigationItem[] {
    return this.groupExpanded(group) ? group.items : [];
  }

  protected itemAvailable(item: AdminConsoleNavigationItem): boolean {
    return this.sessionState.kind === 'authenticated'
      && this.sessionState.adminCapabilities[item.capability] === true;
  }
}

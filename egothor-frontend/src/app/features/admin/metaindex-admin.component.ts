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

import { ChangeDetectorRef, Component, Input, OnDestroy, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';

import { TranslatePipe } from '../../core/i18n/translate.pipe';
import { FrontendSessionState } from '../../core/session/session-state';
import { AdminBackendApiService } from './admin-backend-api.service';
import {
  MetaIndexAdminView,
  MetaIndexPhysicalCandidate,
  validMetaIndexWeight
} from './metaindex-admin.contract';

@Component({
  selector: 'egothor-metaindex-admin',
  standalone: true,
  imports: [FormsModule, TranslatePipe],
  templateUrl: './metaindex-admin.component.html'
})
/** Manages owned read-only search groups without exposing unmanageable physical memberships. */
export class MetaindexAdminComponent implements OnInit, OnDestroy {
  public groups: readonly MetaIndexAdminView[] = [];
  public candidates: readonly MetaIndexPhysicalCandidate[] = [];
  public selected: MetaIndexAdminView | null = null;
  public createId = '';
  public createName = '';
  public createDescription = '';
  public createPrefetchPages = 1;
  public editName = '';
  public editDescription = '';
  public editPrefetchPages = 1;
  public memberId = '';
  public memberWeight = '1';
  public memberWeights: Record<string, string> = {};
  public confirmDefinitionOnly = false;
  public loading = false;
  public saving = false;
  public notice: 'none' | 'success' | 'unavailable' | 'reload' | 'invalid' = 'none';
  private readonly subscriptions = new Subscription();
  private epoch = 0;
  private reloadVersion = 0;
  private selectionVersion = 0;
  private initialized = false;
  private boundSession: FrontendSessionState | null = null;

  @Input()
  public set sessionState(value: FrontendSessionState) {
    if (this.boundSession === value) {
      return;
    }
    this.boundSession = value;
    this.epoch += 1;
    this.reloadVersion += 1;
    this.selectionVersion += 1;
    this.groups = [];
    this.candidates = [];
    this.applySelected(null);
    this.loading = false;
    this.saving = false;
    this.notice = 'none';
    if (this.initialized && value.kind === 'authenticated'
      && value.adminCapabilities.metaIndexAdministration === true) {
      this.reload();
    }
  }

  public constructor(
    private readonly api: AdminBackendApiService,
    private readonly changeDetectorRef?: ChangeDetectorRef
  ) {
  }

  public ngOnInit(): void {
    this.initialized = true;
    if (this.boundSession === null || (this.boundSession.kind === 'authenticated'
      && this.boundSession.adminCapabilities.metaIndexAdministration === true)) {
      this.reload();
    }
  }

  public ngOnDestroy(): void {
    this.epoch += 1;
    this.subscriptions.unsubscribe();
  }

  /** Reloads the current safe inventory and candidate list from the server. */
  public reload(): void {
    const epoch = this.epoch;
    const version = ++this.reloadVersion;
    const selection = ++this.selectionVersion;
    this.loading = true;
    this.subscriptions.add(this.api.listMetaIndexes().subscribe((result) => {
      if (epoch !== this.epoch || version !== this.reloadVersion) {
        return;
      }
      this.loading = false;
      if (!result.ok) {
        this.reloadVersion += 1;
        this.groups = [];
        this.candidates = [];
        if (selection === this.selectionVersion) {
          this.applySelected(null);
          this.notice = 'unavailable';
        }
        this.requestViewRender();
        return;
      }
      this.groups = result.body.metaIndexes;
      if (this.selected && selection === this.selectionVersion) {
        const fresh = this.groups.find((group) => group.id === this.selected?.id);
        this.applySelected(fresh ?? null);
      }
      if (selection === this.selectionVersion) {
        this.notice = 'none';
      }
      this.requestViewRender();
    }));
    this.subscriptions.add(this.api.metaIndexCandidates().subscribe((result) => {
      if (epoch !== this.epoch || version !== this.reloadVersion) {
        return;
      }
      this.candidates = result.ok ? result.body.indexes : [];
      this.requestViewRender();
    }));
  }

  /** Opens a server-authorized partial view for editing. */
  public open(id: string): void {
    const epoch = this.epoch;
    const version = ++this.selectionVersion;
    this.subscriptions.add(this.api.getMetaIndex(id).subscribe((result) => {
      if (epoch !== this.epoch || version !== this.selectionVersion) {
        return;
      }
      if (result.ok) {
        this.applySelected(result.body);
        this.notice = 'none';
      } else {
        this.applySelected(null);
        this.notice = 'unavailable';
      }
      this.requestViewRender();
    }));
  }

  /** Creates an empty definition; physical access remains independently governed. */
  public create(): void {
    const id = this.createId.trim();
    const name = this.createName.trim();
    if (!/^[a-z][a-z0-9-]{0,63}$/.test(id) || !name || !validPrefetch(this.createPrefetchPages)) {
      this.notice = 'invalid';
      return;
    }
    this.submit(this.api.createMetaIndex({
      id, name, description: this.createDescription.trim(), prefetchPages: this.createPrefetchPages
    }));
  }

  /** Saves display fields at the exact revision the administrator opened. */
  public saveDetails(): void {
    const selected = this.selected;
    if (!selected || !this.editName.trim() || !validPrefetch(this.editPrefetchPages)) {
      this.notice = 'invalid';
      return;
    }
    this.submit(this.api.updateMetaIndex(selected.id, {
      revision: selected.revision, incarnationId: selected.incarnationId,
      name: this.editName.trim(), description: this.editDescription.trim(),
      prefetchPages: this.editPrefetchPages
    }));
  }

  /** Adds one currently offered physical index at the entered bounded weight. */
  public addMember(): void {
    const selected = this.selected;
    if (!selected || !this.canAddMember() || !validMetaIndexWeight(this.memberWeight)) {
      this.notice = 'invalid';
      return;
    }
    this.submit(this.api.addMetaIndexMember(selected.id, {
      revision: selected.revision, incarnationId: selected.incarnationId,
      physicalIndexId: this.memberId, weight: this.memberWeight
    }));
  }

  /** Changes only one visible member weight. */
  public updateWeight(physicalIndexId: string): void {
    const selected = this.selected;
    const weight = this.memberWeights[physicalIndexId];
    if (!selected || !selected.members.some((member) => member.physicalIndexId === physicalIndexId)
      || weight === undefined || !validMetaIndexWeight(weight)) {
      this.notice = 'invalid';
      return;
    }
    this.submit(this.api.updateMetaIndexWeight(selected.id, {
      revision: selected.revision, incarnationId: selected.incarnationId,
      physicalIndexId, weight
    }));
  }

  /** Removes one membership without deleting the physical index. */
  public removeMember(physicalIndexId: string): void {
    const selected = this.selected;
    if (!selected || !selected.members.some((member) => member.physicalIndexId === physicalIndexId)) {
      this.notice = 'invalid';
      return;
    }
    this.submit(this.api.removeMetaIndexMember(selected.id, {
      revision: selected.revision, incarnationId: selected.incarnationId, physicalIndexId
    }));
  }

  /** Deletes only the definition after a separate explicit confirmation. */
  public deleteDefinition(): void {
    const selected = this.selected;
    if (!selected || !this.confirmDefinitionOnly) {
      this.notice = 'invalid';
      return;
    }
    this.saving = true;
    const epoch = this.epoch;
    const selection = ++this.selectionVersion;
    this.subscriptions.add(this.api.deleteMetaIndex(selected.id, {
      revision: selected.revision, incarnationId: selected.incarnationId, confirmDefinitionOnly: true
    }).subscribe((result) => {
      if (epoch !== this.epoch) {
        return;
      }
      this.saving = false;
      if (selection !== this.selectionVersion) {
        return;
      }
      if (!result.ok) {
        this.notice = result.statusCode === 404 || result.statusCode === 409 ? 'reload' : 'unavailable';
        this.requestViewRender();
        return;
      }
      this.applySelected(null);
      this.confirmDefinitionOnly = false;
      this.reload();
      this.notice = 'success';
      this.requestViewRender();
    }));
  }

  /** Returns candidates offered by the server that are not already visible in this group. */
  public availableCandidates(): readonly MetaIndexPhysicalCandidate[] {
    return this.candidates.filter((candidate) => !this.selected?.members.some((member) =>
      member.physicalIndexId === candidate.indexId));
  }

  /** Validates the selected physical candidate before enabling Add. */
  public canAddMember(): boolean {
    return this.availableCandidates().some((candidate) => candidate.indexId === this.memberId);
  }

  private submit(operation: ReturnType<AdminBackendApiService['createMetaIndex']>): void {
    this.saving = true;
    const epoch = this.epoch;
    const selection = ++this.selectionVersion;
    this.subscriptions.add(operation.subscribe((result) => {
      if (epoch !== this.epoch) {
        return;
      }
      this.saving = false;
      if (selection !== this.selectionVersion) {
        return;
      }
      if (!result.ok) {
        this.notice = result.statusCode === 404 || result.statusCode === 409 ? 'reload' : 'unavailable';
        this.requestViewRender();
        return;
      }
      this.applySelected(result.body);
      this.reload();
      this.notice = 'success';
      this.requestViewRender();
    }));
  }

  private requestViewRender(): void {
    this.changeDetectorRef?.markForCheck();
    if (this.initialized) {
      this.changeDetectorRef?.detectChanges();
    }
  }

  private applySelected(value: MetaIndexAdminView | null): void {
    this.selected = value;
    this.editName = value?.name ?? '';
    this.editDescription = value?.description ?? '';
    this.editPrefetchPages = value?.prefetchPages ?? 1;
    this.memberWeights = Object.fromEntries((value?.members ?? []).map((member) => [
      member.physicalIndexId, member.weight
    ]));
    this.memberId = '';
    this.memberWeight = '1';
    this.confirmDefinitionOnly = false;
  }
}

function validPrefetch(value: number): boolean {
  return Number.isInteger(value) && value >= 1 && value <= 10;
}

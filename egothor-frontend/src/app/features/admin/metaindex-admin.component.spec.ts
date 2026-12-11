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
import test from 'node:test';
import '@angular/compiler';
import { ChangeDetectorRef } from '@angular/core';
import { of, Subject } from 'rxjs';

import { errorResult, parseRedactedHttpError, successResult } from '../../core/errors/redacted-error';
import { FrontendSessionState } from '../../core/session/session-state';
import { AdminBackendApiService } from './admin-backend-api.service';
import { MetaindexAdminComponent } from './metaindex-admin.component';
import { MetaIndexAdminView } from './metaindex-admin.contract';

const emptyGroup: MetaIndexAdminView = {
  id: 'group-a', incarnationId: 'inc-a', name: 'Group A', description: '',
  revision: 1, prefetchPages: 2, members: []
};

function fixture() {
  let group = emptyGroup;
  let reloads = 0;
  const deletedIds: string[] = [];
  const calls: Array<{ operation: string; body: unknown }> = [];
  const api = {
    listMetaIndexes: () => {
      reloads += 1;
      return of(successResult(200, { metaIndexes: [group] }));
    },
    metaIndexCandidates: () => of(successResult(200, {
      indexes: [{ indexId: 'idx-a', displayName: 'Index A' }]
    })),
    getMetaIndex: () => of(successResult(200, group)),
    createMetaIndex: (body: unknown) => {
      calls.push({ operation: 'create', body });
      return of(successResult(201, group));
    },
    updateMetaIndex: (_id: string, body: unknown) => {
      calls.push({ operation: 'update', body });
      return of(successResult(200, group));
    },
    addMetaIndexMember: (_id: string, body: unknown) => {
      calls.push({ operation: 'add', body });
      return of(successResult(200, group));
    },
    updateMetaIndexWeight: (_id: string, body: unknown) => {
      calls.push({ operation: 'weight', body });
      return of(successResult(200, group));
    },
    removeMetaIndexMember: (_id: string, body: unknown) => {
      calls.push({ operation: 'remove', body });
      return of(successResult(200, group));
    },
    deleteMetaIndex: (id: string, body: unknown) => {
      deletedIds.push(id);
      calls.push({ operation: 'delete', body });
      return of(successResult(204, null));
    }
  };
  const component = new MetaindexAdminComponent(api as unknown as AdminBackendApiService);
  return { component, calls, deletedIds, reloadCount: () => reloads,
    setGroup: (value: MetaIndexAdminView) => { group = value; } };
}

test('metaindex admin manages group lifecycle', () => {
  const { component, calls, deletedIds, reloadCount } = fixture();
  component.ngOnInit();
  assert.equal(component.groups.length, 1);
  component.createId = 'group-b';
  component.createName = 'Group B';
  component.createPrefetchPages = 10;
  component.create();
  assert.equal(reloadCount(), 2);
  assert.deepEqual(calls[0], {
    operation: 'create', body: { id: 'group-b', name: 'Group B', description: '', prefetchPages: 10 }
  });
  component.open('group-a');
  component.editName = 'Updated';
  component.saveDetails();
  assert.equal(reloadCount(), 3);
  assert.deepEqual(calls[1], {
    operation: 'update', body: {
      revision: 1, incarnationId: 'inc-a', name: 'Updated', description: '', prefetchPages: 2
    }
  });
  component.confirmDefinitionOnly = true;
  component.deleteDefinition();
  assert.deepEqual(deletedIds, ['group-a']);
  assert.deepEqual(calls[2], { operation: 'delete', body: {
    revision: 1, incarnationId: 'inc-a', confirmDefinitionOnly: true
  } });
  assert.equal(reloadCount(), 4);
  assert.equal(component.selected, null);
  component.ngOnDestroy();
});

test('metaindex admin renders completed asynchronous inventory', () => {
  const pending = new Subject<ReturnType<typeof successResult<{ metaIndexes: MetaIndexAdminView[] }>>>();
  let marks = 0;
  let renders = 0;
  const api = {
    listMetaIndexes: () => pending.asObservable(),
    metaIndexCandidates: () => of(successResult(200, { indexes: [] }))
  };
  const changeDetector = {
    markForCheck: () => { marks += 1; },
    detectChanges: () => { renders += 1; }
  } as unknown as ChangeDetectorRef;
  const component = new MetaindexAdminComponent(
    api as unknown as AdminBackendApiService, changeDetector);
  component.ngOnInit();
  assert.equal(component.loading, true);
  const before = renders;
  pending.next(successResult(200, { metaIndexes: [emptyGroup] }));
  assert.equal(component.loading, false);
  assert.deepEqual(component.groups.map((group) => group.id), ['group-a']);
  assert.equal(renders, before + 1);
  assert.ok(marks >= 2);
  component.ngOnDestroy();
});

test('metaindex admin edits membership weights independently', () => {
  const { component, calls, setGroup } = fixture();
  component.ngOnInit();
  component.open('group-a');
  component.memberId = 'idx-a';
  component.memberWeight = '1.25';
  component.addMember();
  assert.deepEqual(calls[0], { operation: 'add', body: {
    revision: 1, incarnationId: 'inc-a', physicalIndexId: 'idx-a', weight: '1.25'
  } });
  setGroup({ ...emptyGroup, members: [{
    physicalIndexId: 'idx-a', displayName: 'Index A', weight: '1'
  }] });
  component.open('group-a');
  component.memberWeights['idx-a'] = '2';
  component.updateWeight('idx-a');
  component.removeMember('idx-a');
  assert.equal(calls[1]?.operation, 'weight');
  assert.deepEqual(calls[1]?.body, {
    revision: 1, incarnationId: 'inc-a', physicalIndexId: 'idx-a', weight: '2'
  });
  assert.equal(calls[2]?.operation, 'remove');
  component.memberId = 'idx-a';
  assert.equal(component.canAddMember(), false);
  component.addMember();
  assert.equal(component.notice, 'invalid');
  assert.equal(calls.length, 3);
  component.ngOnDestroy();
});

test('metaindex admin handles permissions validation and stale revisions', () => {
  const { component, calls } = fixture();
  component.ngOnInit();
  component.createId = 'Invalid ID';
  component.createName = 'Name';
  component.create();
  assert.equal(component.notice, 'invalid');
  assert.equal(calls.length, 0);
  component.open('group-a');
  component.memberId = 'hidden-index';
  component.addMember();
  assert.equal(component.notice, 'invalid');
  assert.equal(calls.length, 0);
  component.memberId = 'idx-a';
  component.memberWeight = '0.0000001';
  component.addMember();
  assert.equal(component.notice, 'invalid');
  assert.equal(calls.length, 0);
  component.ngOnDestroy();

  const deniedApi = {
    listMetaIndexes: () => of(errorResult(403, parseRedactedHttpError({ status: 403 }))),
    metaIndexCandidates: () => of(errorResult(403, parseRedactedHttpError({ status: 403 })))
  };
  const denied = new MetaindexAdminComponent(deniedApi as unknown as AdminBackendApiService);
  denied.ngOnInit();
  assert.deepEqual(denied.groups, []);
  assert.deepEqual(denied.candidates, []);
  assert.equal(denied.notice, 'unavailable');
  denied.ngOnDestroy();

  const staleApi = {
    listMetaIndexes: () => of(successResult(200, { metaIndexes: [emptyGroup] })),
    metaIndexCandidates: () => of(successResult(200, { indexes: [] })),
    getMetaIndex: () => of(successResult(200, emptyGroup)),
    updateMetaIndex: () => of(errorResult(409, parseRedactedHttpError({ status: 409 })))
  };
  const stale = new MetaindexAdminComponent(staleApi as unknown as AdminBackendApiService);
  stale.ngOnInit();
  stale.open('group-a');
  stale.saveDetails();
  assert.equal(stale.notice, 'reload');
  stale.ngOnDestroy();

  const delayedList = new Subject<ReturnType<typeof successResult<{ metaIndexes: MetaIndexAdminView[] }>>>();
  const delayedOpen = new Subject<ReturnType<typeof successResult<MetaIndexAdminView>>>();
  let listCalls = 0;
  const switchingApi = {
    listMetaIndexes: () => ++listCalls === 1
      ? delayedList.asObservable()
      : of(successResult(200, { metaIndexes: [] })),
    metaIndexCandidates: () => of(successResult(200, { indexes: [] })),
    getMetaIndex: () => delayedOpen.asObservable()
  };
  const switching = new MetaindexAdminComponent(switchingApi as unknown as AdminBackendApiService);
  const session = (subject: string): FrontendSessionState => ({
    kind: 'authenticated', subject, authenticationMethodFamily: 'LOCAL_PASSWORD_MFA',
    mfaSatisfied: true, adminCapabilities: {
      adminConsole: true, metaIndexAdministration: true, indexLifecycle: false,
      securityAdministration: false, accessPolicyAdministration: false,
      operationsAdministration: false, keyProviderAdministration: false,
      pipelineAdministration: false, auditRead: false
    }
  });
  switching.sessionState = session('manager-a');
  switching.ngOnInit();
  switching.open('group-a');
  switching.sessionState = session('manager-b');
  switching.open('group-a');
  switching.reload();
  delayedList.next(successResult(200, { metaIndexes: [emptyGroup] }));
  delayedOpen.next(successResult(200, emptyGroup));
  assert.deepEqual(switching.groups, []);
  assert.equal(switching.selected, null);
  assert.equal(listCalls, 3);
  switching.ngOnDestroy();

  const lateInventory = new Subject<ReturnType<typeof successResult<{ metaIndexes: MetaIndexAdminView[] }>>>();
  const newerGroup = { ...emptyGroup, id: 'group-b', revision: 9, name: 'Group B' };
  const reloadAfterOpen = new MetaindexAdminComponent({
    listMetaIndexes: () => lateInventory.asObservable(),
    metaIndexCandidates: () => of(successResult(200, { indexes: [] })),
    getMetaIndex: () => of(successResult(200, newerGroup))
  } as unknown as AdminBackendApiService);
  reloadAfterOpen.ngOnInit();
  reloadAfterOpen.open('group-b');
  lateInventory.next(successResult(200, { metaIndexes: [emptyGroup] }));
  assert.equal(reloadAfterOpen.selected?.id, 'group-b');
  assert.equal(reloadAfterOpen.selected?.revision, 9);
  reloadAfterOpen.ngOnDestroy();

  const lateFailure = new Subject<ReturnType<typeof errorResult>>();
  const failedReload = new MetaindexAdminComponent({
    listMetaIndexes: () => lateFailure.asObservable(),
    metaIndexCandidates: () => of(successResult(200, { indexes: [] })),
    getMetaIndex: () => of(successResult(200, newerGroup))
  } as unknown as AdminBackendApiService);
  failedReload.ngOnInit();
  failedReload.open('group-b');
  lateFailure.next(errorResult(403, parseRedactedHttpError({ status: 403 })));
  assert.equal(failedReload.selected?.id, 'group-b');
  assert.equal(failedReload.selected?.revision, 9);
  failedReload.ngOnDestroy();
});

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

package org.egothor.server.internal.metaindex;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class SearchTargetAccessTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String OTHER_ID = "sub-22222222-2222-2222-2222-222222222222";

    @TempDir
    private Path directory;

    @Test
    void maySearchPhysicalDirectlyRequiresCurrentGrantAndLiveSession() {
        final SubjectSession granted = session(NOW.plusSeconds(60), true);
        assertTrue(SearchTargetAccess.maySearchPhysicalDirectly(granted, snapshot(true, true), NOW));
        assertFalse(SearchTargetAccess.maySearchPhysicalDirectly(granted, snapshot(false, true), NOW));
        assertFalse(SearchTargetAccess.maySearchPhysicalDirectly(granted, snapshot(true, false), NOW));
        assertFalse(SearchTargetAccess.maySearchPhysicalDirectly(session(NOW.plusSeconds(60), false),
                snapshot(true, true), NOW));
        assertFalse(SearchTargetAccess.maySearchPhysicalDirectly(granted, snapshot(true, true),
                NOW.plusSeconds(60)));
        final SubjectSession staleReadGrant = new SubjectSession(
                "session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW, NOW.plusSeconds(60), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(),
                Set.of(IdentityPermission.INDEX_SEARCH_DIRECT, IdentityPermission.INDEX_READ));
        assertFalse(SearchTargetAccess.maySearchPhysicalDirectly(
                staleReadGrant, snapshot(true, true), NOW));
        final SubjectSession staleCompartment = new SubjectSession(
                "session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW, NOW.plusSeconds(60), "PUBLIC", 0, List.of("FIN"), "ORDINARY", 0,
                List.of("role-a"), List.of(), Set.of(IdentityPermission.INDEX_SEARCH_DIRECT));
        assertFalse(SearchTargetAccess.maySearchPhysicalDirectly(
                staleCompartment, snapshot(true, true), NOW));
        final SubjectSession staleClearance = new SubjectSession(
                "session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW, NOW.plusSeconds(60), "CONFIDENTIAL", 1, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(), Set.of(IdentityPermission.INDEX_SEARCH_DIRECT));
        assertFalse(SearchTargetAccess.maySearchPhysicalDirectly(
                staleClearance, snapshot(true, true), NOW));
    }

    @Test
    void mayInspectPhysicalInventoryRequiresCurrentManagementGrant() {
        final SubjectSession manager = new SubjectSession(
                "session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW, NOW.plusSeconds(60), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(), Set.of(IdentityPermission.INDEX_MANAGE));
        assertTrue(SearchTargetAccess.mayInspectPhysicalInventory(manager, managementSnapshot(true), NOW));
        assertFalse(SearchTargetAccess.mayInspectPhysicalInventory(manager, managementSnapshot(false), NOW));
        assertFalse(SearchTargetAccess.mayInspectPhysicalInventory(
                session(NOW.plusSeconds(60), true), snapshot(true, true), NOW));
        assertFalse(SearchTargetAccess.mayInspectPhysicalInventory(
                manager, managementSnapshot(true), NOW.plusSeconds(60)));
    }

    @Test
    void currentSessionPermissionsMatchRejectsExpiryAndChangedAuthority() {
        final SubjectSession granted = session(NOW.plusSeconds(60), true);
        assertTrue(SearchTargetAccess.currentSessionPermissionsMatch(granted, snapshot(true, true), NOW));
        assertFalse(SearchTargetAccess.currentSessionPermissionsMatch(
                granted, snapshot(true, true), NOW.plusSeconds(60)));
        assertFalse(SearchTargetAccess.currentSessionPermissionsMatch(granted, snapshot(false, true), NOW));
        assertFalse(SearchTargetAccess.currentSessionPermissionsMatch(granted, snapshot(true, false), NOW));
    }

    @Test
    void discoveryRequiresOneEligibleMemberWithoutSideEffects() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord protectedIndex = registry.upsert(
                MetaIndexSelectionServiceTest.protectedPhysical("idx-protected", "alpha"));
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-eligible", "inc-proposed", SUBJECT_ID, "Eligible", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(
                        protectedIndex.indexId(), protectedIndex.incarnationId(), BigDecimal.ONE))));
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-empty", "inc-proposed", SUBJECT_ID, "Empty", "", 0L, 1, List.of()));
        final SearchConflictAuthority conflicts = new SearchConflictAuthority(2);
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                registry, new IndexAuthorizationService(), conflicts, (binding, at) -> true, indexId -> true);
        final SearchBrowserBinding browser = new SearchBrowserBinding(
                "browser-a", SUBJECT_ID, NOW.plusSeconds(60));
        final MetaIndexSelectionService.Context context = MetaIndexSelectionServiceTest.context(false, browser);
        assertEquals(List.of("meta-eligible"), selection.discover(context).stream()
                .map(MetaIndexSelectionService.SearchTarget::id).toList());
        assertEquals(0L, conflicts.snapshot(browser, NOW, (binding, at) -> true).revision());
        assertFalse(Files.exists(directory.resolve("indexes/idx-protected")));

        final IndexCatalogRegistry matrixCatalog = new IndexCatalogRegistry(directory.resolve("discovery-matrix"));
        final CatalogIndexRecord a = matrixCatalog.upsert(MetaIndexSelectionServiceTest.physical("idx-a", SUBJECT_ID));
        final CatalogIndexRecord b = matrixCatalog.upsert(MetaIndexSelectionServiceTest.physical("idx-b", SUBJECT_ID));
        final CatalogIndexRecord c = matrixCatalog.upsert(MetaIndexSelectionServiceTest.physical("idx-c", OTHER_ID));
        final CatalogIndexRecord d = matrixCatalog.upsert(MetaIndexSelectionServiceTest.physical("idx-d", OTHER_ID));
        matrixCatalog.upsert(MetaIndexSelectionServiceTest.physical("idx-z", SUBJECT_ID));
        matrixCatalog.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-g", "inc-proposed", SUBJECT_ID, "G", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(a.indexId(), a.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember(c.indexId(), c.incarnationId(), BigDecimal.ONE))));
        matrixCatalog.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-h", "inc-proposed", SUBJECT_ID, "H", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(c.indexId(), c.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember(d.indexId(), d.incarnationId(), BigDecimal.ONE))));
        matrixCatalog.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-no-members", "inc-proposed", SUBJECT_ID, "Empty", "", 0L, 1, List.of()));
        final SearchConflictAuthority matrixConflicts = new SearchConflictAuthority(2);
        final MetaIndexSelectionService matrixSelection = new MetaIndexSelectionService(
                matrixCatalog, new IndexAuthorizationService(), matrixConflicts, (candidate, at) -> true, indexId -> true);
        assertEquals(List.of("meta-g"), matrixSelection.discover(
                MetaIndexSelectionServiceTest.context(false)).stream()
                .map(MetaIndexSelectionService.SearchTarget::id).toList());
        assertEquals(List.of("meta-g", "idx-a", "idx-b", "idx-z"), matrixSelection.discover(
                MetaIndexSelectionServiceTest.context(true)).stream()
                .map(MetaIndexSelectionService.SearchTarget::id).toList());
        assertEquals(List.of("idx-a"), matrixSelection.select(
                "meta-g", MetaIndexSelectionServiceTest.context(false)).members().stream()
                .map(member -> member.physical().indexId()).toList());
        assertNull(matrixSelection.select("meta-h", MetaIndexSelectionServiceTest.context(false)));
        assertNull(matrixSelection.select("meta-no-members", MetaIndexSelectionServiceTest.context(false)));
        final CatalogMetaIndexRecord g = matrixCatalog.requireMetaIndex("meta-g");
        matrixCatalog.updateMetaIndex("meta-g", g.revision(), current -> current.withMembers(List.of(
                new CatalogMetaIndexMember(a.indexId(), a.incarnationId(), BigDecimal.ONE),
                new CatalogMetaIndexMember(b.indexId(), b.incarnationId(), BigDecimal.ONE),
                new CatalogMetaIndexMember(c.indexId(), c.incarnationId(), BigDecimal.ONE))));
        assertEquals(List.of("idx-a", "idx-b"), matrixSelection.select(
                "meta-g", MetaIndexSelectionServiceTest.context(false)).members().stream()
                .map(member -> member.physical().indexId()).toList());
        assertEquals(0L, matrixConflicts.snapshot(browser, NOW, (candidate, at) -> true).revision());
        assertFalse(Files.exists(directory.resolve("discovery-matrix/indexes/idx-a")));
        assertFalse(Files.exists(directory.resolve("discovery-matrix/indexes/idx-c")));
    }

    @Test
    void directSearchNeedsBothDelegationAndIndexAccess() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(MetaIndexSelectionServiceTest.physical("idx-owned", SUBJECT_ID));
        registry.upsert(MetaIndexSelectionServiceTest.physical(
                "idx-foreign", "sub-22222222-2222-2222-2222-222222222222"));
        final MetaIndexSelectionService selection = MetaIndexSelectionServiceTest.service(registry);
        assertEquals(List.of(), selection.discover(MetaIndexSelectionServiceTest.context(false)));
        assertEquals(List.of("idx-owned"), selection.discover(MetaIndexSelectionServiceTest.context(true)).stream()
                .map(MetaIndexSelectionService.SearchTarget::id).toList());
    }

    @Test
    void revokedDelegationDoesNotDisableFederatedSearch() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord physical = registry.upsert(
                MetaIndexSelectionServiceTest.physical("idx-owned", SUBJECT_ID));
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-owned", "inc-proposed", SUBJECT_ID, "Owned", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(
                        physical.indexId(), physical.incarnationId(), BigDecimal.ONE))));
        final MetaIndexSelectionService selection = MetaIndexSelectionServiceTest.service(registry);
        assertEquals(List.of("meta-owned", "idx-owned"),
                selection.discover(MetaIndexSelectionServiceTest.context(true)).stream()
                        .map(MetaIndexSelectionService.SearchTarget::id).toList());
        assertEquals(List.of("meta-owned"),
                selection.discover(MetaIndexSelectionServiceTest.context(false)).stream()
                        .map(MetaIndexSelectionService.SearchTarget::id).toList());
    }

    private static IdentityRepositorySnapshot managementSnapshot(final boolean current) {
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                SUBJECT_ID, true, "Subject", null, "default", "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-a"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-a", true, "Role", null,
                current ? List.of(IdentityPermission.INDEX_MANAGE) : List.of(IdentityPermission.INDEX_WRITE));
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", 0L, List.of(subject), List.of(), List.of(role),
                List.of(), List.of(), List.of(), List.of());
    }

    private static SubjectSession session(final Instant expiresAt, final boolean granted) {
        return new SubjectSession("session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY,
                "api-key-provider", NOW, expiresAt, "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(),
                granted ? Set.of(IdentityPermission.INDEX_SEARCH_DIRECT) : Set.of());
    }

    private static IdentityRepositorySnapshot snapshot(final boolean granted, final boolean enabled) {
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                SUBJECT_ID, enabled, "Subject", null, "default", "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-a"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-a", true, "Role", null,
                granted ? List.of(IdentityPermission.INDEX_SEARCH_DIRECT) : List.of(IdentityPermission.INDEX_READ));
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", 0L, List.of(subject), List.of(), List.of(role),
                List.of(), List.of(), List.of(), List.of());
    }
}

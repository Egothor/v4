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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class MetaIndexAdministrationServiceTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final String MANAGER = "sub-11111111-1111-1111-1111-111111111111";
    private static final String ADMIN = "sub-22222222-2222-2222-2222-222222222222";

    @TempDir
    private Path temporaryDirectory;

    @Test
    void managesTargetedMembersAndKeepsPhysicalCatalog() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        registry.upsert(physical("idx-a"));
        registry.upsert(physical("idx-b"));
        final ArrayList<SecurityAdministrationAuditEvent> events = new ArrayList<>();
        final MetaIndexAdministrationService service = service(registry, events::add);
        final MetaIndexAdministrationContext manager = context(
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE));
        final MetaIndexAdministrationService.GroupView created = service.create(
                "meta-a", "Group A", "description", 3, manager);
        assertTrue(created.members().isEmpty());
        assertEquals(2, service.inventory(manager).size());
        assertTrue(service.list(manager).stream().anyMatch(group -> "meta-a".equals(group.id())));
        final MetaIndexAdministrationService.GroupView withA = service.addMember(
                "meta-a", created.revision(), created.incarnationId(), "idx-a", BigDecimal.ONE, manager);
        final MetaIndexAdministrationService.GroupView withB = service.addMember(
                "meta-a", withA.revision(), withA.incarnationId(), "idx-b", new BigDecimal("3"), manager);
        assertEquals(2, service.get("meta-a", manager).members().size());
        final MetaIndexAdministrationService.GroupView reweighted = service.updateWeight(
                "meta-a", withB.revision(), withB.incarnationId(), "idx-a", BigDecimal.valueOf(2L), manager);
        assertEquals(BigDecimal.valueOf(2L), registry.requireMetaIndex("meta-a").members().getFirst().weight());
        final MetaIndexAdministrationService.GroupView renamed = service.updateDetails(
                "meta-a", reweighted.revision(), reweighted.incarnationId(), "Renamed", "safe", 5, manager);
        assertEquals("Renamed", renamed.name());
        assertEquals(2, renamed.members().size());
        final MetaIndexAdministrationService.GroupView removed = service.removeMember(
                "meta-a", renamed.revision(), renamed.incarnationId(), "idx-b", manager);
        assertEquals(List.of("idx-a"), removed.members().stream().map(member -> member.id()).toList());
        service.delete("meta-a", removed.revision(), removed.incarnationId(), manager);
        assertEquals(2, registry.initializeAndListIndexes().size());
        assertTrue(registry.listMetaIndexes().isEmpty());
        assertTrue(events.stream().anyMatch(event ->
                event.operation() == SecurityAdministrationOperation.UPDATE_META_INDEX_MEMBER_WEIGHT));
        assertFalse(manager.session().identityPermissions().contains(IdentityPermission.INDEX_READ));
    }

    @Test
    void rejectsMissingManagerAndPhysicalGrantAndStaleIncarnation() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        registry.upsert(physical("idx-a"));
        final MetaIndexAdministrationService service = service(registry, event -> { });
        final MetaIndexAdministrationContext noGroupGrant = context(Set.of(IdentityPermission.INDEX_MANAGE));
        assertThrows(SecurityException.class,
                () -> service.create("meta-a", "Group A", "", 1, noGroupGrant));
        final MetaIndexAdministrationContext groupOnly = context(Set.of(IdentityPermission.META_INDEX_MANAGE));
        final MetaIndexAdministrationService.GroupView created = service.create(
                "meta-a", "Group A", "", 1, groupOnly);
        assertTrue(service.inventory(groupOnly).isEmpty());
        assertThrows(SecurityException.class, () -> service.addMember(
                "meta-a", created.revision(), created.incarnationId(), "idx-a", BigDecimal.ONE, groupOnly));
        final MetaIndexAdministrationContext both = context(
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE));
        assertThrows(ServerCatalogFormatException.class, () -> service.updateDetails(
                "meta-a", created.revision(), "inc-stale", "Name", "", 1, both));
        assertThrows(ServerCatalogFormatException.class, () -> service.addMember(
                "meta-a", 1L, created.incarnationId(), "idx-a", BigDecimal.ONE, both));
        assertThrows(ServerCatalogFormatException.class, () -> service.delete(
                "meta-a", created.revision(), "inc-stale", both));
        assertTrue(registry.requireMetaIndex("meta-a").members().isEmpty());
    }

    @Test
    void failedPrecommitAuditCannotPublishMembershipChange() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        registry.upsert(physical("idx-a"));
        final MetaIndexAdministrationContext manager = context(
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE));
        final MetaIndexAdministrationService.GroupView created = service(registry, event -> { }).create(
                "meta-a", "Group A", "", 1, manager);
        final MetaIndexAdministrationService failing = service(registry, event -> {
            if (event.operation() == SecurityAdministrationOperation.ADD_META_INDEX_MEMBER) {
                throw new IllegalStateException("audit unavailable");
            }
        });
        assertThrows(IllegalStateException.class, () -> failing.addMember(
                "meta-a", created.revision(), created.incarnationId(), "idx-a", BigDecimal.ONE, manager));
        assertTrue(registry.requireMetaIndex("meta-a").members().isEmpty());
    }

    @Test
    void protectedAuditFailureKeepsAuthorizedBrowserAssignmentWithoutPublishingMembership() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        registry.upsert(protectedPhysical("idx-x", "Alfa"));
        registry.upsert(protectedPhysical("idx-y", "Beta"));
        final SearchConflictAuthority authority = new SearchConflictAuthority(2);
        final Set<IdentityPermission> permissions = Set.of(
                IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE);
        final MetaIndexAdministrationContext base = context(permissions);
        final SearchBrowserBinding browser = new SearchBrowserBinding(
                "browser-protected-admin", MANAGER, NOW.plusSeconds(60));
        final MetaIndexAdministrationContext manager = new MetaIndexAdministrationContext(
                base.session(), base.identitySnapshot(), base.authenticationContext(), browser, NOW);
        final MetaIndexAdministrationService creating = new MetaIndexAdministrationService(
                registry, new IndexAuthorizationService(), authority, (binding, at) -> true,
                event -> { }, Clock.fixed(NOW, ZoneOffset.UTC));
        final MetaIndexAdministrationService.GroupView group = creating.create(
                "meta-a", "Group A", "", 1, manager);
        final MetaIndexAdministrationService failing = new MetaIndexAdministrationService(
                registry, new IndexAuthorizationService(), authority, (binding, at) -> true,
                event -> {
                    if (event.operation() == SecurityAdministrationOperation.ADD_META_INDEX_MEMBER) {
                        throw new IllegalStateException("audit unavailable");
                    }
                }, Clock.fixed(NOW, ZoneOffset.UTC));
        assertThrows(IllegalStateException.class, () -> failing.addMember(
                "meta-a", group.revision(), group.incarnationId(), "idx-x", BigDecimal.ONE, manager));
        assertTrue(registry.requireMetaIndex("meta-a").members().isEmpty());
        assertEquals(Map.of("customer", "Alfa"),
                authority.snapshot(browser, NOW, (binding, at) -> true).groups());
        assertThrows(SecurityException.class, () -> creating.addMember(
                "meta-a", group.revision(), group.incarnationId(), "idx-y", BigDecimal.ONE, manager));
        assertTrue(registry.requireMetaIndex("meta-a").members().isEmpty());
    }

    @Test
    void serverAdministratorWithPairedGrantCanManageAnotherOwnersGroup() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final MetaIndexAdministrationService service = service(registry, event -> { });
        final MetaIndexAdministrationContext owner = context(Set.of(IdentityPermission.META_INDEX_MANAGE));
        final MetaIndexAdministrationService.GroupView created = service.create(
                "meta-a", "Group A", "", 1, owner);
        final MetaIndexAdministrationContext admin = context(ADMIN,
                Set.of(IdentityPermission.SERVER_ADMIN, IdentityPermission.META_INDEX_MANAGE));
        assertEquals(1, service.list(admin).size());
        assertEquals("meta-a", service.get("meta-a", admin).id());
        final MetaIndexAdministrationService.GroupView changed = service.updateDetails(
                "meta-a", created.revision(), created.incarnationId(), "Changed", "", 1, admin);
        assertEquals("Changed", changed.name());
        service.delete("meta-a", changed.revision(), changed.incarnationId(), admin);
        assertTrue(registry.listMetaIndexes().isEmpty());
    }

    @Test
    void rejectsRevokedSameRoleGrantAndForeignBrowserBinding() {
        final MetaIndexAdministrationContext manager = context(
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE));
        final IdentityRepositorySnapshot snapshot = manager.identitySnapshot();
        final IdentityRoleRecord revoked = new IdentityRoleRecord(
                "role-manager", true, "Manager", null, List.of(IdentityPermission.INDEX_MANAGE));
        final IdentityRepositorySnapshot changed = new IdentityRepositorySnapshot(
                snapshot.repositoryId(), 1L, snapshot.subjects(), snapshot.groups(), List.of(revoked),
                List.of(), List.of(), List.of(), List.of());
        final MetaIndexAdministrationContext stale = new MetaIndexAdministrationContext(
                manager.session(), changed, manager.authenticationContext(), null, NOW);
        final MetaIndexAdministrationService service = service(
                new IndexCatalogRegistry(temporaryDirectory), event -> { });
        assertThrows(SecurityException.class, () -> service.create("meta-a", "Group A", "", 1, stale));
        assertThrows(SecurityException.class, () -> new MetaIndexAdministrationContext(
                manager.session(), snapshot, manager.authenticationContext(),
                new SearchBrowserBinding("foreign", ADMIN, NOW.plusSeconds(60)), NOW));
    }

    @Test
    void rejectedCreateAndStaleDeleteDoNotEmitSuccessAudit() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final ArrayList<SecurityAdministrationAuditEvent> events = new ArrayList<>();
        final MetaIndexAdministrationService service = service(registry, events::add);
        final MetaIndexAdministrationContext manager = context(Set.of(IdentityPermission.META_INDEX_MANAGE));
        final MetaIndexAdministrationService.GroupView created = service.create(
                "meta-a", "Group A", "", 1, manager);
        assertEquals(1, events.size());
        assertThrows(ServerCatalogFormatException.class,
                () -> service.create("meta-a", "Duplicate", "", 1, manager));
        assertThrows(ServerCatalogFormatException.class,
                () -> service.delete("meta-a", created.revision(), "inc-stale", manager));
        assertEquals(1, events.size());
    }

    @Test
    void partialViewEditPreservesHiddenMembership() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        registry.upsert(physical("idx-visible", MANAGER));
        registry.upsert(physical("idx-hidden"));
        final MetaIndexAdministrationService service = service(registry, event -> { });
        final MetaIndexAdministrationContext full = context(
                Set.of(IdentityPermission.META_INDEX_MANAGE, IdentityPermission.INDEX_MANAGE));
        final MetaIndexAdministrationContext partial = context(Set.of(IdentityPermission.META_INDEX_MANAGE));
        final MetaIndexAdministrationService.GroupView created = service.create(
                "meta-a", "Group A", "", 1, full);
        final MetaIndexAdministrationService.GroupView withVisible = service.addMember(
                "meta-a", created.revision(), created.incarnationId(), "idx-visible", BigDecimal.ONE, full);
        final MetaIndexAdministrationService.GroupView withHidden = service.addMember(
                "meta-a", withVisible.revision(), withVisible.incarnationId(), "idx-hidden", BigDecimal.ONE, full);
        final MetaIndexAdministrationService.GroupView partialView = service.get("meta-a", partial);
        assertEquals(1, partialView.members().size());
        assertEquals("idx-visible", partialView.members().getFirst().id());
        assertFalse(partialView.toString().contains("idx-hidden"));
        final MetaIndexAdministrationService.GroupView changed = service.updateWeight(
                "meta-a", withHidden.revision(), withHidden.incarnationId(), "idx-visible",
                BigDecimal.valueOf(2L), partial);
        assertEquals(1, changed.members().size());
        assertFalse(changed.toString().contains("idx-hidden"));
        assertEquals(2, registry.requireMetaIndex("meta-a").members().size());
        final MetaIndexAdministrationService.GroupView details = service.updateDetails(
                "meta-a", changed.revision(), changed.incarnationId(), "Renamed", "", 1, partial);
        assertEquals(1, details.members().size());
        assertFalse(details.toString().contains("idx-hidden"));
        assertEquals(2, registry.requireMetaIndex("meta-a").members().size());
        assertEquals(1, service.get("meta-a", partial).members().size());
    }

    private static MetaIndexAdministrationService service(
            final IndexCatalogRegistry registry,
            final org.egothor.server.internal.security.SecurityAdministrationAuditSink sink) {
        return new MetaIndexAdministrationService(
                registry, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> true, sink, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static MetaIndexAdministrationContext context(final Set<IdentityPermission> permissions) {
        return context(MANAGER, permissions);
    }

    private static MetaIndexAdministrationContext context(
            final String subjectId,
            final Set<IdentityPermission> permissions) {
        final SubjectSession session = new SubjectSession(
                "session-manager", subjectId, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW, NOW.plusSeconds(3600), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-manager"), List.of(), permissions);
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                subjectId, true, "Manager", null, "default", "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-manager"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-manager", true, "Manager", null, List.copyOf(permissions));
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", 0L, List.of(subject), List.of(), List.of(role),
                List.of(), List.of(), List.of(), List.of());
        return new MetaIndexAdministrationContext(session, snapshot,
                AuthorizationAuthenticationContext.unknown(), null, NOW);
    }

    private static CatalogIndexRecord physical(final String id) {
        return physical(id, "sub-other");
    }

    private static CatalogIndexRecord physical(final String id, final String ownerSubjectId) {
        return new CatalogIndexRecord(
                id, "Physical " + id, "indexes/" + id, ownerSubjectId,
                CatalogIndexState.CLOSED, null, "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }

    private static CatalogIndexRecord protectedPhysical(final String id, final String group) {
        final CatalogIndexRecord ordinary = physical(id);
        final IndexAuthorizationDescriptor base = IndexAuthorizationDescriptor.denyByDefault();
        final IndexAuthorizationDescriptor protectedAuthorization = new IndexAuthorizationDescriptor(
                base.aclEntries(), base.existenceHidingMode(), base.acceptedAuthenticationPolicy(),
                base.confidentialityPolicy(), base.integrityPolicy(),
                new ConflictPolicy(true, "customer", group));
        return new CatalogIndexRecord(ordinary.indexId(), ordinary.displayName(),
                ordinary.relativeStoragePath(), ordinary.ownerSubjectId(), ordinary.state(),
                ordinary.offlineReason(), ordinary.configFingerprint(),
                new CatalogSecurityDescriptor(ordinary.security().confidentiality(),
                        ordinary.security().integrity(), new CatalogConflictDescriptor("customer", group),
                        protectedAuthorization),
                ordinary.termHashDerivation(), ordinary.profileRefs(), ordinary.pipelineRefs(),
                ordinary.incarnationId());
    }
}

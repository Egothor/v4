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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class MetaIndexSelectionServiceTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String OTHER_ID = "sub-22222222-2222-2222-2222-222222222222";

    @TempDir
    private Path directory;

    @Test
    void discoverShowsGroupForOneEligibleMemberWithoutExposingHiddenMember() {
        final IndexCatalogRegistry registry = registry();
        final MetaIndexSelectionService selection = service(registry);
        final List<MetaIndexSelectionService.SearchTarget> targets = selection.discover(context(false));
        assertEquals(List.of(new MetaIndexSelectionService.SearchTarget("META_INDEX", "meta-a", "Group A")),
                targets);
        assertFalse(targets.toString().contains("idx-hidden"));
        assertEquals(2, selection.discover(context(true)).size());
        assertEquals("idx-visible", selection.discover(context(true)).get(1).id());
    }

    @Test
    void discoverOmitsTargetsWhenOnlyTheUnauthorizedMemberHasARuntimeHandle() {
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(registry(),
                new IndexAuthorizationService(), new SearchConflictAuthority(8), (binding, at) -> true,
                "idx-hidden"::equals);

        assertEquals(List.of(), selection.discover(context(true)));
    }

    @Test
    void discoverKeepsAvailablePhysicalTargetButOmitsGroupWithAnUnavailableSelectedMember() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord serving = registry.upsert(physical("idx-serving", SUBJECT_ID));
        final CatalogIndexRecord stopped = registry.upsert(physical("idx-stopped", SUBJECT_ID));
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-mixed", "inc-proposed", SUBJECT_ID, "Mixed", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(serving.indexId(), serving.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember(stopped.indexId(), stopped.incarnationId(), BigDecimal.ONE))));
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(registry,
                new IndexAuthorizationService(), new SearchConflictAuthority(8), (binding, at) -> true,
                serving.indexId()::equals);

        assertEquals(List.of(serving.indexId()), selection.discover(context(true)).stream()
                .map(MetaIndexSelectionService.SearchTarget::id).toList());
        assertEquals(2, selection.select("meta-mixed", context(true)).members().size());
    }

    @Test
    void selectKeepsOnlyAuthorizedMembersAndReturnsNullForUnusableGroups() {
        final IndexCatalogRegistry registry = registry();
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-empty", "inc-proposed", SUBJECT_ID, "Empty", "", 0L, 1, List.of()));
        final MetaIndexSelectionService selection = service(registry);
        final MetaIndexSelectionService.Plan selected = selection.select("meta-a", context(false));
        assertEquals(1, selected.members().size());
        assertEquals("idx-visible", selected.members().getFirst().physical().indexId());
        assertEquals(new BigDecimal("3"), selected.members().getFirst().weight());
        assertEquals("meta-a", selected.groupId());
        assertFalse(selected.toString().contains("idx-hidden"));
        assertFalse(selected.members().stream().anyMatch(member ->
                "idx-hidden".equals(member.physical().indexId())));
        assertNull(selection.select("meta-empty", context(false)));
        assertNull(selection.select("meta-unknown", context(false)));
    }

    @Test
    void selectionOmitsCompetingFirstChineseWallClassAndKeepsUnprotectedMember() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord visible = registry.upsert(physical("idx-a", SUBJECT_ID));
        final CatalogIndexRecord x = registry.upsert(protectedPhysical("idx-x", "alpha"));
        final CatalogIndexRecord y = registry.upsert(protectedPhysical("idx-y", "beta"));
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-wall", "inc-proposed", SUBJECT_ID, "Wall", "", 0L, 1,
                List.of(new CatalogMetaIndexMember("idx-a", visible.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember("idx-x", x.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember("idx-y", y.incarnationId(), BigDecimal.ONE))));
        final MetaIndexSelectionService selection = service(registry);
        final SearchBrowserBinding binding = new SearchBrowserBinding(
                "browser-a", SUBJECT_ID, NOW.plusSeconds(60));
        final MetaIndexSelectionService.Context browser = context(false, binding);
        assertEquals(1, selection.discover(browser).size());
        assertEquals("idx-a", selection.select("meta-wall", browser).members().getFirst().physical().indexId());
        assertEquals(1, selection.select("meta-wall", browser).members().size());
        assertEquals(1, selection.select("meta-wall", context(false)).members().size());
    }

    @Test
    void revokedSameRoleReadGrantHidesTargetsBeforeCatalogSelection() {
        final IndexCatalogRegistry registry = registry();
        final MetaIndexSelectionService selection = service(registry);
        final MetaIndexSelectionService.Context current = context(true);
        final SubjectSession cached = new SubjectSession(
                "session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW, NOW.plusSeconds(60), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(),
                Set.of(IdentityPermission.INDEX_SEARCH_DIRECT, IdentityPermission.INDEX_WRITE,
                        IdentityPermission.INDEX_READ));
        final MetaIndexSelectionService.Context stale = new MetaIndexSelectionService.Context(
                cached, current.identitySnapshot(), current.authenticationContext(), null, NOW);
        assertEquals(List.of(), selection.discover(stale));
        assertNull(selection.select("meta-a", stale));
    }

    @Test
    void protectedCapacityKeepsAuthorizedUnprotectedMember() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord visible = registry.upsert(physical("idx-a", SUBJECT_ID));
        final CatalogIndexRecord protectedIndex = registry.upsert(protectedPhysical("idx-y", "beta"));
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-mixed", "inc-proposed", SUBJECT_ID, "Mixed", "", 0L, 1,
                List.of(new CatalogMetaIndexMember("idx-a", visible.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember("idx-y", protectedIndex.incarnationId(), BigDecimal.ONE))));
        final SearchConflictAuthority conflicts = new SearchConflictAuthority(1);
        final SearchBrowserBinding first = new SearchBrowserBinding(
                "browser-first", SUBJECT_ID, NOW.plusSeconds(60));
        conflicts.selectAndReserve(first, List.of(new SearchConflictAuthority.Candidate(
                "idx-first", "customer", "alpha")), NOW, (binding, at) -> true);
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                registry, new IndexAuthorizationService(), conflicts, (binding, at) -> true, indexId -> true);
        final SearchBrowserBinding second = new SearchBrowserBinding(
                "browser-second", SUBJECT_ID, NOW.plusSeconds(60));
        final MetaIndexSelectionService.Plan plan = selection.select("meta-mixed", context(false, second));
        assertEquals(1, plan.members().size());
        assertEquals("idx-a", plan.members().getFirst().physical().indexId());
    }

    @Test
    void revalidationDoesNotReserveNewlyEligibleConflictClass() {
        final IndexCatalogRegistry registry = registry();
        final SearchConflictAuthority conflicts = new SearchConflictAuthority(128);
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                registry, new IndexAuthorizationService(), conflicts, (binding, at) -> true, indexId -> true);
        final SearchBrowserBinding binding = new SearchBrowserBinding(
                "browser-revalidate", SUBJECT_ID, NOW.plusSeconds(60));
        final MetaIndexSelectionService.Context browser = context(false, binding);
        final MetaIndexSelectionService.Plan selected = selection.select("meta-a", browser);
        assertEquals(1, selected.members().size());
        assertEquals(Map.of(), conflicts.snapshot(binding, NOW, (candidate, at) -> true).groups());
        assertTrue(selection.revalidate(selected, browser));

        final CatalogIndexRecord newlyEligible = registry.upsert(protectedPhysical("idx-new", "alpha"));
        final CatalogMetaIndexRecord group = registry.requireMetaIndex("meta-a");
        final java.util.ArrayList<CatalogMetaIndexMember> expanded = new java.util.ArrayList<>(group.members());
        expanded.add(new CatalogMetaIndexMember(
                newlyEligible.indexId(), newlyEligible.incarnationId(), BigDecimal.ONE));
        registry.updateMetaIndex("meta-a", group.revision(), current -> current.withMembers(expanded));
        assertFalse(selection.revalidate(selected, browser));
        assertEquals(Map.of(), conflicts.snapshot(binding, NOW, (candidate, at) -> true).groups());
        assertTrue(selection.revalidate(selected, context(false)));
        final MetaIndexSelectionService revoked = new MetaIndexSelectionService(
                registry, new IndexAuthorizationService(), conflicts, (candidate, at) -> false, indexId -> true);
        assertFalse(revoked.revalidate(selected, browser));
    }

    @Test
    void compactPlanRestoresOnlySameEffectiveAuthorizedSources() {
        final IndexCatalogRegistry registry = registry();
        final MetaIndexSelectionService selection = service(registry);
        final MetaIndexSelectionService.Context browser = context(false);
        final MetaIndexSelectionService.Plan selected = selection.select("meta-a", browser);
        final MetaIndexSelectionService.CompactPlan compact = selection.compact(selected);
        assertEquals(1, compact.members().size());
        assertFalse(compact.toString().contains("idx-hidden"));
        assertNotNull(selection.restore(compact, browser));

        registry.upsert(physical("idx-hidden", OTHER_ID));
        assertNotNull(selection.restore(compact, browser));
        final CatalogIndexRecord changed = physical("idx-visible", SUBJECT_ID);
        registry.upsert(new CatalogIndexRecord(
                changed.indexId(), "Changed visible name", changed.relativeStoragePath(),
                changed.ownerSubjectId(), changed.state(), changed.offlineReason(),
                changed.configFingerprint(), changed.security(), changed.termHashDerivation(),
                changed.profileRefs(), changed.pipelineRefs(), changed.incarnationId()));
        assertNull(selection.restore(compact, browser));
        assertThrows(NullPointerException.class, () -> selection.compact(null));
        assertThrows(NullPointerException.class, () -> selection.restore(null, browser));
    }

    private IndexCatalogRegistry registry() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord visible = registry.upsert(physical("idx-visible", SUBJECT_ID));
        final CatalogIndexRecord hidden = registry.upsert(physical("idx-hidden", OTHER_ID));
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-a", "inc-proposed", SUBJECT_ID, "Group A", "", 0L, 1,
                List.of(new CatalogMetaIndexMember("idx-visible", visible.incarnationId(), new BigDecimal("3")),
                        new CatalogMetaIndexMember("idx-hidden", hidden.incarnationId(), BigDecimal.ONE))));
        return registry;
    }

    static MetaIndexSelectionService service(final IndexCatalogRegistry registry) {
        return new MetaIndexSelectionService(registry, new IndexAuthorizationService(),
                new SearchConflictAuthority(8), (binding, at) -> true, indexId -> true);
    }

    static MetaIndexSelectionService.Context context(final boolean direct) {
        return context(direct, null);
    }

    static MetaIndexSelectionService.Context context(
            final boolean direct,
            final SearchBrowserBinding binding) {
        final Set<IdentityPermission> permissions = direct
                ? Set.of(IdentityPermission.INDEX_SEARCH_DIRECT, IdentityPermission.INDEX_WRITE)
                : Set.of(IdentityPermission.INDEX_WRITE);
        final SubjectSession session = new SubjectSession(
                "session-a", SUBJECT_ID, "default",
                binding == null ? AuthenticationMethod.API_KEY : AuthenticationMethod.LOCAL_PASSWORD_MFA,
                binding == null ? "api-key-provider" : "local",
                NOW, NOW.plusSeconds(60), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(), permissions);
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                SUBJECT_ID, true, "Subject", null, "default", "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-a"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-a", true, "Role", null,
                direct ? List.of(IdentityPermission.INDEX_SEARCH_DIRECT, IdentityPermission.INDEX_WRITE)
                        : List.of(IdentityPermission.INDEX_WRITE));
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", 0L, List.of(subject), List.of(), List.of(role),
                List.of(), List.of(), List.of(), List.of());
        return new MetaIndexSelectionService.Context(
                session, snapshot, AuthorizationAuthenticationContext.unknown(), binding, NOW);
    }

    static CatalogIndexRecord physical(final String id, final String owner) {
        return new CatalogIndexRecord(id, "Physical " + id, "indexes/" + id, owner,
                CatalogIndexState.OPEN, null, "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }

    static CatalogIndexRecord protectedPhysical(final String id, final String group) {
        return new CatalogIndexRecord(id, "Physical " + id, "indexes/" + id, SUBJECT_ID,
                CatalogIndexState.OPEN, null, "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("customer", group),
                        new IndexAuthorizationDescriptor(List.of(), ExistenceHidingMode.REVEAL_DENIAL,
                                AcceptedAuthenticationPolicy.unrestricted(), ConfidentialityPolicy.disabled(),
                                IntegrityPolicy.disabled(), new ConflictPolicy(true, "customer", group))),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }
}

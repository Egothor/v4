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

package org.egothor.server.internal.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AclPrincipalKind;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAclEntry;
import org.egothor.server.internal.authorization.IndexAclPermission;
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
import org.egothor.server.internal.search.SearchAuthorizationRefresh;
import org.egothor.server.internal.search.ServerSearchContext;
import org.egothor.server.internal.search.ServerSearchHit;
import org.egothor.server.internal.search.ServerSearchHitCount;
import org.egothor.server.internal.search.ServerSearchHitCountKind;
import org.egothor.server.internal.search.ServerSearchResponse;
import org.egothor.server.internal.search.ServerSearchStatus;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.term.TermHash;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class DirectSearchDisclosureGuardTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";

    @TempDir
    private Path directory;

    @Test
    void captureAndVerifyUsesCurrentAuthorityAndSamePhysicalIncarnation() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        catalog.upsert(index());
        final AtomicReference<IdentityRepositorySnapshot> repository = new AtomicReference<>(snapshot(true));
        final DirectSearchDisclosureGuard guard = guard(catalog, repository);
        final DirectSearchDisclosureGuard.Proof proof = guard.capture("idx-direct");

        assertNotNull(proof);
        assertEquals(repository.get(), guard.verify(proof, context(), emptySuccess()));
        assertNull(guard.capture("idx-unknown"));
    }

    @Test
    void verifyRejectsRecreatedIndexWithSamePublicId() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        catalog.upsert(index());
        final AtomicReference<IdentityRepositorySnapshot> repository = new AtomicReference<>(snapshot(true));
        final DirectSearchDisclosureGuard guard = guard(catalog, repository);
        final DirectSearchDisclosureGuard.Proof proof = guard.capture("idx-direct");
        catalog.removeIndex("idx-direct");
        catalog.upsert(index());

        assertNull(guard.verify(proof, context(), emptySuccess()));
    }

    @Test
    void verifyRejectsGrantRevocationAfterCapture() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        catalog.upsert(index());
        final AtomicReference<IdentityRepositorySnapshot> repository = new AtomicReference<>(snapshot(true));
        final DirectSearchDisclosureGuard guard = guard(catalog, repository);
        final DirectSearchDisclosureGuard.Proof proof = guard.capture("idx-direct");
        repository.set(snapshot(false));

        assertNull(guard.verify(proof, context(), emptySuccess()));
    }

    @Test
    void verifyRejectsKeyDisclosureWhenOnlySearchIsAllowed() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        catalog.upsert(searchOnlyIndex());
        final AtomicReference<IdentityRepositorySnapshot> repository = new AtomicReference<>(snapshot(true));
        final DirectSearchDisclosureGuard guard = guard(catalog, repository);
        final DocumentKey key = new DocumentKey(
                "default-document-key", "key-a".getBytes(StandardCharsets.UTF_8), new TermHash(3L, 5L));
        final ServerSearchResponse payload = new ServerSearchResponse(
                ServerSearchStatus.SUCCESS, null,
                List.of(new ServerSearchHit("<document-key-present>", key, null, "1.0")),
                new ServerSearchHitCount(ServerSearchHitCountKind.OMITTED, 0L), List.of());

        assertNotNull(guard.capture("idx-direct"));
        assertEquals(repository.get(), guard.verify(guard.capture("idx-direct"), context(), emptySuccess()));
        assertNull(guard.verify(guard.capture("idx-direct"), context(), payload));
    }

    @Test
    void verifyRejectsProtectedIndexWithoutMatchingBrowserAssignment() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        catalog.upsert(protectedIndex());
        final AtomicReference<IdentityRepositorySnapshot> repository = new AtomicReference<>(snapshot(true));
        final SearchConflictAuthority conflicts = new SearchConflictAuthority(2);
        final DirectSearchDisclosureGuard guard = new DirectSearchDisclosureGuard(
                catalog, new IndexAuthorizationService(),
                new SearchAuthorizationRefresh(repository::get, CLOCK, (binding, at) -> true),
                conflicts, (binding, at) -> true, true);
        final DirectSearchDisclosureGuard.Proof proof = guard.capture("idx-direct");
        assertNull(guard.verify(proof, context(), emptySuccess()));
        final SearchBrowserBinding browser = new SearchBrowserBinding(
                "browser-a", SUBJECT_ID, NOW.plusSeconds(60));
        conflicts.selectAndReserve(browser,
                List.of(new SearchConflictAuthority.Candidate("idx-other", "customer", "Beta")),
                NOW, (binding, at) -> true);
        final ServerSearchContext browserContext = new ServerSearchContext(
                context().session(), snapshot(true), AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(), NOW, browser);
        assertNull(guard.verify(proof, browserContext, emptySuccess()));
    }

    private static DirectSearchDisclosureGuard guard(
            final IndexCatalogRegistry catalog,
            final AtomicReference<IdentityRepositorySnapshot> repository) {
        return new DirectSearchDisclosureGuard(
                catalog, new IndexAuthorizationService(),
                new SearchAuthorizationRefresh(repository::get, CLOCK, (binding, at) -> true),
                new SearchConflictAuthority(2), (binding, at) -> true, true);
    }

    private static ServerSearchResponse emptySuccess() {
        return new ServerSearchResponse(ServerSearchStatus.SUCCESS, null, List.of(),
                new ServerSearchHitCount(ServerSearchHitCountKind.OMITTED, 0L), List.of());
    }

    private static ServerSearchContext context() {
        final SubjectSession session = new SubjectSession(
                "session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW.minusSeconds(1L), NOW.plusSeconds(60L), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(), Set.of(IdentityPermission.INDEX_SEARCH_DIRECT));
        return new ServerSearchContext(session, snapshot(true), AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(), NOW);
    }

    private static IdentityRepositorySnapshot snapshot(final boolean directGrant) {
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                SUBJECT_ID, true, "Subject", null, "default", "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-a", true, "Role", null,
                directGrant ? List.of(IdentityPermission.INDEX_SEARCH_DIRECT)
                        : List.of(IdentityPermission.INDEX_READ));
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", directGrant ? 0L : 1L,
                List.of(subject), List.of(), List.of(role), List.of(), List.of(), List.of(), List.of());
    }

    private static CatalogIndexRecord index() {
        return new CatalogIndexRecord(
                "idx-direct", "Direct index", "indexes/idx-direct", SUBJECT_ID,
                CatalogIndexState.OPEN, null, "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }

    private static CatalogIndexRecord searchOnlyIndex() {
        final CatalogIndexRecord original = index();
        final IndexAuthorizationDescriptor authorization = new IndexAuthorizationDescriptor(
                List.of(new IndexAclEntry(AclPrincipalKind.SUBJECT, SUBJECT_ID,
                        List.of(IndexAclPermission.INDEX_SEARCH), true)),
                ExistenceHidingMode.REVEAL_DENIAL, AcceptedAuthenticationPolicy.unrestricted(),
                ConfidentialityPolicy.disabled(), IntegrityPolicy.disabled(), ConflictPolicy.disabled());
        return withSecurity(original, new CatalogSecurityDescriptor(
                original.security().confidentiality(), original.security().integrity(),
                original.security().conflict(), authorization),
                "sub-22222222-2222-2222-2222-222222222222");
    }

    private static CatalogIndexRecord protectedIndex() {
        final CatalogIndexRecord original = index();
        final IndexAuthorizationDescriptor authorization = new IndexAuthorizationDescriptor(
                List.of(), ExistenceHidingMode.REVEAL_DENIAL, AcceptedAuthenticationPolicy.unrestricted(),
                ConfidentialityPolicy.disabled(), IntegrityPolicy.disabled(),
                new ConflictPolicy(true, "customer", "Alfa"));
        return withSecurity(original, new CatalogSecurityDescriptor(
                original.security().confidentiality(), original.security().integrity(),
                new CatalogConflictDescriptor("customer", "Alfa"), authorization), SUBJECT_ID);
    }

    private static CatalogIndexRecord withSecurity(
            final CatalogIndexRecord original,
            final CatalogSecurityDescriptor security,
            final String owner) {
        return new CatalogIndexRecord(
                original.indexId(), original.displayName(), original.relativeStoragePath(), owner,
                original.state(), original.offlineReason(), original.configFingerprint(), security,
                original.termHashDerivation(), original.profileRefs(), original.pipelineRefs(),
                original.incarnationId());
    }
}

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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.authorization.IntegrityReadRule;
import org.egothor.server.internal.authorization.IntegrityWriteRule;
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
import org.egothor.server.internal.document.DocumentMutationTrustContext;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.index.IndexSecurityMutationAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class PhysicalIndexConflictGateTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";

    @TempDir
    private Path directory;

    @Test
    void protectedMutationReservesSharedBrowserAssignmentAndRejectsCompetitor() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-x", "alpha"));
        registry.upsert(physical("idx-y", "beta"));
        registry.upsert(physical("idx-z", null));
        final SearchConflictAuthority authority = new SearchConflictAuthority(8);
        final PhysicalIndexConflictGate gate = new PhysicalIndexConflictGate(
                registry, this::identity, new IndexAuthorizationService(), authority,
                (binding, at) -> true, new IndexSecurityMutationAccess(directory, registry),
                Clock.fixed(NOW, ZoneOffset.UTC));
        final SubjectSession session = session();
        final SearchBrowserBinding binding = new SearchBrowserBinding("browser-x", SUBJECT_ID, NOW.plusSeconds(60));
        final HttpRequestIdentity browser = new HttpRequestIdentity("req-x", "corr-x")
                .withAuthentication(binding, AuthorizationAuthenticationContext.unknown());
        final HttpRequestIdentity unbound = new HttpRequestIdentity("req-api", "corr-api");
        final DocumentMutationTrustContext ordinary = DocumentMutationTrustContext.ordinary();
        assertFalse(gate.probeMutation(session, unbound, "idx-x", ordinary, IndexOperation.INDEX_ADD_DOCUMENT));
        assertNull(gate.reserveMutation(session, unbound, "idx-x", ordinary, IndexOperation.INDEX_ADD_DOCUMENT));
        assertTrue(gate.probeMutation(session, unbound, "idx-z", ordinary, IndexOperation.INDEX_ADD_DOCUMENT));
        assertNotNull(gate.reserveMutation(session, unbound, "idx-z", ordinary, IndexOperation.INDEX_ADD_DOCUMENT));
        assertTrue(gate.probeMutation(session, browser, "idx-x", ordinary, IndexOperation.INDEX_ADD_DOCUMENT,
                IndexOperation.INDEX_UPDATE_DOCUMENT));
        assertNotNull(gate.reserveMutation(session, browser, "idx-x", ordinary, IndexOperation.INDEX_ADD_DOCUMENT,
                IndexOperation.INDEX_UPDATE_DOCUMENT));
        assertFalse(gate.probeMutation(session, browser, "idx-y", ordinary, IndexOperation.INDEX_ADD_DOCUMENT));
        assertNull(gate.reserveMutation(session, browser, "idx-y", ordinary, IndexOperation.INDEX_ADD_DOCUMENT));
        assertFalse(gate.probeMutation(session, browser, "idx-unknown", ordinary, IndexOperation.INDEX_ADD_DOCUMENT));
        assertFalse(authority.selectAndReserve(binding, List.of(new SearchConflictAuthority.Candidate(
                "idx-y", "customer", "beta")), NOW, (candidate, at) -> true).targetIds().contains("idx-y"));
    }

    @Test
    void trustedSourceMutationUsesItsActualT7TrustEvidence() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-trusted", "alpha", true));
        final PhysicalIndexConflictGate gate = new PhysicalIndexConflictGate(
                registry, this::identity, new IndexAuthorizationService(), new SearchConflictAuthority(8),
                (binding, at) -> true, new IndexSecurityMutationAccess(directory, registry),
                Clock.fixed(NOW, ZoneOffset.UTC));
        final HttpRequestIdentity browser = new HttpRequestIdentity("req-trusted", "corr-trusted")
                .withAuthentication(new SearchBrowserBinding("browser-trusted", SUBJECT_ID, NOW.plusSeconds(60)),
                        AuthorizationAuthenticationContext.unknown());
        assertFalse(gate.probeMutation(session(), browser, "idx-trusted",
                DocumentMutationTrustContext.ordinary(), IndexOperation.INDEX_ADD_DOCUMENT));
        assertTrue(gate.probeMutation(session(), browser, "idx-trusted",
                DocumentMutationTrustContext.documentServerBackedIndexing(), IndexOperation.INDEX_ADD_DOCUMENT));
        assertNotNull(gate.reserveMutation(session(), browser, "idx-trusted",
                DocumentMutationTrustContext.documentServerBackedIndexing(), IndexOperation.INDEX_ADD_DOCUMENT));
    }

    @Test
    void physicalPermitRejectsPolicyFlipAndSessionEnd() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-permit", "alpha"));
        final SearchConflictAuthority authority = new SearchConflictAuthority(8);
        final PhysicalIndexConflictGate gate = new PhysicalIndexConflictGate(
                registry, this::identity, new IndexAuthorizationService(), authority,
                (binding, at) -> true, new IndexSecurityMutationAccess(directory, registry),
                Clock.fixed(NOW, ZoneOffset.UTC));
        final SearchBrowserBinding binding = new SearchBrowserBinding("browser-permit", SUBJECT_ID,
                NOW.plusSeconds(60));
        final HttpRequestIdentity browser = new HttpRequestIdentity("req-permit", "corr-permit")
                .withAuthentication(binding, AuthorizationAuthenticationContext.unknown());
        final PhysicalIndexConflictGate.Grant grant = gate.reserveMutation(session(), browser, "idx-permit",
                DocumentMutationTrustContext.ordinary(), IndexOperation.INDEX_ADD_DOCUMENT);
        assertNotNull(grant);
        assertNotNull(grant.permit());
        assertTrue(grant.permit().validFor(registry.requireIndex("idx-permit"), session(), NOW));
        registry.updateIndex("idx-permit", current -> {
            final CatalogIndexRecord changed = physical("idx-permit", "beta");
            return new CatalogIndexRecord(current.indexId(), current.displayName(),
                    current.relativeStoragePath(), current.ownerSubjectId(), current.state(),
                    current.offlineReason(), current.configFingerprint(), changed.security(),
                    current.termHashDerivation(), current.profileRefs(), current.pipelineRefs(),
                    current.incarnationId());
        });
        assertFalse(grant.permit().validFor(registry.requireIndex("idx-permit"), session(), NOW));
        authority.invalidate(binding);
        assertFalse(grant.permit().validFor(physical("idx-permit", "alpha"), session(), NOW));
    }

    @Test
    void unprotectedPhysicalGrantRejectsSameIdReplacement() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-aba", null));
        final PhysicalIndexConflictGate gate = new PhysicalIndexConflictGate(
                registry, this::identity, new IndexAuthorizationService(), new SearchConflictAuthority(8),
                (binding, at) -> true, new IndexSecurityMutationAccess(directory, registry),
                Clock.fixed(NOW, ZoneOffset.UTC));
        final PhysicalIndexConflictGate.Grant grant = gate.reserveMutation(session(),
                new HttpRequestIdentity("req-aba", "corr-aba"), "idx-aba",
                DocumentMutationTrustContext.ordinary(), IndexOperation.INDEX_ADD_DOCUMENT);
        assertNotNull(grant);
        assertNotNull(grant.permit());
        final CatalogIndexRecord before = registry.requireIndex("idx-aba");
        assertTrue(grant.permit().validFor(before, session(), NOW));
        registry.removeIndex("idx-aba");
        registry.upsert(physical("idx-aba", null));
        assertFalse(grant.permit().validFor(registry.requireIndex("idx-aba"), session(), NOW));
    }

    @Test
    void browserLogoutRevokesProtectedAndUnprotectedPhysicalGrants() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-browser-protected", "alpha"));
        registry.upsert(physical("idx-browser-open", null));
        final AtomicBoolean live = new AtomicBoolean(true);
        final PhysicalIndexConflictGate gate = new PhysicalIndexConflictGate(
                registry, this::identity, new IndexAuthorizationService(), new SearchConflictAuthority(8),
                (binding, at) -> live.get(), new IndexSecurityMutationAccess(directory, registry),
                Clock.fixed(NOW, ZoneOffset.UTC));
        final SearchBrowserBinding binding = new SearchBrowserBinding("browser-logout", SUBJECT_ID,
                NOW.plusSeconds(60));
        final HttpRequestIdentity browser = new HttpRequestIdentity("req-logout", "corr-logout")
                .withAuthentication(binding, AuthorizationAuthenticationContext.unknown());
        final PhysicalIndexConflictGate.Grant protectedGrant = gate.reserveMutation(session(), browser,
                "idx-browser-protected", DocumentMutationTrustContext.ordinary(),
                IndexOperation.INDEX_ADD_DOCUMENT);
        final PhysicalIndexConflictGate.Grant openGrant = gate.reserveMutation(session(), browser,
                "idx-browser-open", DocumentMutationTrustContext.ordinary(),
                IndexOperation.INDEX_ADD_DOCUMENT);
        assertNotNull(protectedGrant);
        assertNotNull(openGrant);
        assertTrue(protectedGrant.permit().validFor(registry.requireIndex("idx-browser-protected"), session(), NOW));
        assertTrue(openGrant.permit().validFor(registry.requireIndex("idx-browser-open"), session(), NOW));
        live.set(false);
        assertFalse(protectedGrant.permit().validFor(registry.requireIndex("idx-browser-protected"), session(), NOW));
        assertFalse(openGrant.permit().validFor(registry.requireIndex("idx-browser-open"), session(), NOW));
    }

    @Test
    void logoutDuringUnprotectedGrantAdmissionCannotReturnAnUnboundGrant() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-browser-admission", null));
        final AtomicInteger liveChecks = new AtomicInteger();
        final PhysicalIndexConflictGate gate = new PhysicalIndexConflictGate(
                registry, this::identity, new IndexAuthorizationService(), new SearchConflictAuthority(8),
                (binding, at) -> liveChecks.incrementAndGet() == 1,
                new IndexSecurityMutationAccess(directory, registry), Clock.fixed(NOW, ZoneOffset.UTC));
        final HttpRequestIdentity browser = new HttpRequestIdentity("req-admission", "corr-admission")
                .withAuthentication(new SearchBrowserBinding("browser-admission", SUBJECT_ID, NOW.plusSeconds(60)),
                        AuthorizationAuthenticationContext.unknown());
        assertNull(gate.reserveMutation(session(), browser, "idx-browser-admission",
                DocumentMutationTrustContext.ordinary(), IndexOperation.INDEX_ADD_DOCUMENT));
        assertEquals(2, liveChecks.get());
    }

    @Test
    void physicalPermitRejectsRevokedCurrentIdentity() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-revoked", null));
        final AtomicBoolean current = new AtomicBoolean(true);
        final PhysicalIndexConflictGate gate = new PhysicalIndexConflictGate(
                registry, () -> current.get() ? identity() : identityWithoutWrite(),
                new IndexAuthorizationService(), new SearchConflictAuthority(8),
                (binding, at) -> true, new IndexSecurityMutationAccess(directory, registry),
                Clock.fixed(NOW, ZoneOffset.UTC));
        final PhysicalIndexConflictGate.Grant grant = gate.reserveMutation(session(),
                new HttpRequestIdentity("req-revoked", "corr-revoked"), "idx-revoked",
                DocumentMutationTrustContext.ordinary(), IndexOperation.INDEX_ADD_DOCUMENT);
        assertNotNull(grant);
        assertTrue(grant.permit().validFor(registry.requireIndex("idx-revoked"), session(), NOW));
        current.set(false);
        assertFalse(grant.permit().validFor(registry.requireIndex("idx-revoked"), session(), NOW));
    }

    @Test
    void policyChangeAfterProbeCannotReserveTheOldConflictGroup() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(physical("idx-policy-race", "alpha"));
        final SearchConflictAuthority authority = new SearchConflictAuthority(8);
        final PhysicalIndexConflictGate gate = new PhysicalIndexConflictGate(
                registry, this::identity, new IndexAuthorizationService(), authority,
                (binding, at) -> true, new IndexSecurityMutationAccess(directory, registry),
                Clock.fixed(NOW, ZoneOffset.UTC));
        final SearchBrowserBinding binding = new SearchBrowserBinding(
                "browser-policy-race", SUBJECT_ID, NOW.plusSeconds(60));
        final HttpRequestIdentity browser = new HttpRequestIdentity("req-policy-race", "corr-policy-race")
                .withAuthentication(binding, AuthorizationAuthenticationContext.unknown());
        assertTrue(gate.probeMutation(session(), browser, "idx-policy-race",
                DocumentMutationTrustContext.ordinary(), IndexOperation.INDEX_ADD_DOCUMENT));
        registry.updateIndex("idx-policy-race", current -> new CatalogIndexRecord(
                current.indexId(), current.displayName(), current.relativeStoragePath(),
                current.ownerSubjectId(), current.state(), current.offlineReason(),
                current.configFingerprint(), physical("idx-policy-race", null).security(),
                current.termHashDerivation(), current.profileRefs(), current.pipelineRefs(),
                current.incarnationId()));
        assertNotNull(gate.reserveMutation(session(), browser, "idx-policy-race",
                DocumentMutationTrustContext.ordinary(), IndexOperation.INDEX_ADD_DOCUMENT));
        assertTrue(authority.snapshot(binding, NOW, (candidate, at) -> true).groups().isEmpty());
    }

    private IdentityRepositorySnapshot identity() {
        return identityWithPermissions(List.of(IdentityPermission.INDEX_WRITE));
    }

    private IdentityRepositorySnapshot identityWithoutWrite() {
        return identityWithPermissions(List.of(IdentityPermission.INDEX_READ));
    }

    private IdentityRepositorySnapshot identityWithPermissions(final List<IdentityPermission> permissions) {
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                SUBJECT_ID, true, "Subject", null, "default", "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-a"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-a", true, "Role", null, permissions);
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", 0L,
                List.of(subject), List.of(), List.of(role), List.of(), List.of(), List.of(), List.of());
    }

    private SubjectSession session() {
        return new SubjectSession("session-a", SUBJECT_ID, "default", AuthenticationMethod.LOCAL_PASSWORD_MFA,
                "local", NOW, NOW.plusSeconds(60), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(), Set.of(IdentityPermission.INDEX_WRITE));
    }

    private CatalogIndexRecord physical(final String id, final String group) {
        return physical(id, group, false);
    }

    private CatalogIndexRecord physical(final String id, final String group, final boolean trustedIngest) {
        final IndexAuthorizationDescriptor authorization = group == null
                ? IndexAuthorizationDescriptor.denyByDefault()
                : new IndexAuthorizationDescriptor(List.of(), ExistenceHidingMode.REVEAL_DENIAL,
                        AcceptedAuthenticationPolicy.unrestricted(), ConfidentialityPolicy.disabled(),
                        trustedIngest
                                ? new IntegrityPolicy(true, IntegrityReadRule.READ_UNRESTRICTED,
                                        IntegrityWriteRule.TRUSTED_WRITE_ONLY, "ORDINARY", 0, true,
                                        List.of("document-server-index-from-source"))
                                : IntegrityPolicy.disabled(),
                        new ConflictPolicy(true, "customer", group));
        return new CatalogIndexRecord(id, "Physical " + id, "indexes/" + id, SUBJECT_ID,
                CatalogIndexState.OPEN, null, "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        group == null ? new CatalogConflictDescriptor("none", "none")
                                : new CatalogConflictDescriptor("customer", group), authorization),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }
}

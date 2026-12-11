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

package org.egothor.server.internal.index;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AclPrincipalKind;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.IndexAclEntry;
import org.egothor.server.internal.authorization.IndexAclPermission;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.search.FederatedSearchCoordinator;
import org.egothor.server.internal.search.FederatedExecutionProbe;
import org.egothor.server.internal.search.SearchAuthorizationRefresh;
import org.egothor.server.internal.search.SearchAuthorizationSource;
import org.egothor.server.internal.search.ServerSearchAuditEvent;
import org.egothor.server.internal.search.ServerSearchAuditSink;
import org.egothor.server.internal.search.ServerSearchContext;
import org.egothor.server.internal.search.ServerSearchLimits;
import org.egothor.server.internal.search.ServerSearchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises actual selected physical branches and their whole-response security boundaries. */
final class FederatedMemberExecutionTest {

    private static final Instant NOW = Instant.parse("2026-06-05T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";

    @TempDir
    private Path directory;

    @Test
    void reauthorizesLeaseBeforeKernelAndDisclosure() {
        try (ServerSearchServiceTest.FederatedFixture fixture = fixture("reauthorize", false,
                ServerSearchAuditSink.durable(event -> { }))) {
            final IdentityRepositorySnapshot valid = fixture.context().identitySnapshot();
            final IdentityRepositorySnapshot revoked = withoutCurrentRead(valid);
            final AtomicReference<IdentityRepositorySnapshot> current = new AtomicReference<>(valid);
            final SearchAuthorizationSource source = context ->
                    new SearchAuthorizationRefresh.Current(current.get(), NOW);
            final ServerSearchService local = new ServerSearchService(
                    fixture.service().searchAccess(), new IndexAuthorizationService(),
                    ServerSearchAuditSink.durable(event -> { }), ServerSearchLimits.defaults(), CLOCK, source);
            try (FederatedSearchCoordinator coordinator = coordinator(fixture, local, source)) {
                final FederatedSearchCoordinator.Result completed = coordinator.search(
                        query(0, 2), fixture.context(), NOW.plusSeconds(60));
                assertEquals(FederatedSearchCoordinator.Status.SUCCESS, completed.status());
                assertTrue(coordinator.verifyForDisclosure(
                        completed, fixture.context(), NOW.plusSeconds(60)));
                current.set(revoked);
                assertFalse(coordinator.verifyForDisclosure(
                        completed, fixture.context(), NOW.plusSeconds(60)));
                current.set(valid);
                final CatalogMetaIndexRecord group = fixture.catalog().requireMetaIndex("meta-members");
                fixture.catalog().updateMetaIndex("meta-members", group.revision(), selected ->
                        selected.withMembers(List.of(group.members().getFirst())));
                assertFalse(coordinator.verifyForDisclosure(
                        completed, fixture.context(), NOW.plusSeconds(60)));
                final String previousIncarnation = fixture.catalog().requireIndex(
                        "idx-member-b").incarnationId();
                final CatalogIndexRecord recreated = ServerSearchServiceTest.recreateSecondMember(fixture);
                assertNotEquals(previousIncarnation, recreated.incarnationId());
                final CatalogMetaIndexRecord reduced = fixture.catalog().requireMetaIndex("meta-members");
                fixture.catalog().updateMetaIndex("meta-members", reduced.revision(), selected ->
                        selected.withMembers(List.of(reduced.members().getFirst(),
                                new CatalogMetaIndexMember("idx-member-b", recreated.incarnationId(),
                                        BigDecimal.ONE))));
                assertFalse(coordinator.verifyForDisclosure(
                        completed, fixture.context(), NOW.plusSeconds(60)));
            }
            final AtomicInteger refreshes = new AtomicInteger();
            final SearchAuthorizationSource revokeAfterSelection = context ->
                    new SearchAuthorizationRefresh.Current(
                            refreshes.incrementAndGet() == 1 ? valid : revoked, NOW);
            final ServerSearchService guarded = new ServerSearchService(
                    fixture.service().searchAccess(), new IndexAuthorizationService(),
                    ServerSearchAuditSink.durable(event -> { }), ServerSearchLimits.defaults(), CLOCK,
                    revokeAfterSelection);
            try (FederatedSearchCoordinator coordinator =
                    coordinator(fixture, guarded, revokeAfterSelection)) {
                final FederatedSearchCoordinator.Result rejected = coordinator.search(
                        query(0, 2), fixture.context(), NOW.plusSeconds(60));
                assertEquals(FederatedSearchCoordinator.Status.FAILED, rejected.status());
                assertTrue(rejected.hits().isEmpty());
                assertTrue(refreshes.get() >= 2);
            }
        }
        final AtomicReference<IdentityRepositorySnapshot> current = new AtomicReference<>();
        final AtomicInteger precommits = new AtomicInteger();
        final ServerSearchAuditSink sink = ServerSearchAuditSink.durable(event -> {
            if ("PRECOMMIT".equals(event.reasonCode())) {
                precommits.incrementAndGet();
                current.set(withoutCurrentRead(current.get()));
            }
        });
        try (ServerSearchServiceTest.FederatedFixture fixture = fixture("midlease", true, sink)) {
            current.set(fixture.context().identitySnapshot());
            final SearchAuthorizationSource source = new SearchAuthorizationRefresh(
                    current::get, CLOCK, (binding, at) -> true);
            final FederatedExecutionProbe probe = new FederatedExecutionProbe();
            final ServerSearchService observed = probe.searchService(
                    fixture.service().searchAccess(), sink, source, CLOCK);
            try (FederatedSearchCoordinator coordinator = coordinator(fixture, observed, source, 1)) {
                final FederatedSearchCoordinator.Result denied = coordinator.search(
                        query(0, 2), fixture.context(), NOW.plusSeconds(60));
                assertEquals(FederatedSearchCoordinator.Status.FAILED, denied.status());
                assertEquals(1, probe.opened("idx-member-a"));
                assertEquals(1, probe.closed("idx-member-a"));
                assertEquals(0, probe.queries("idx-member-a"));
                assertEquals(0, probe.opened("idx-member-b"));
                assertEquals(1, precommits.get());
            }
        }
        try (ServerSearchServiceTest.FederatedFixture fixture = fixture("session-revoked", false,
                ServerSearchAuditSink.durable(event -> { }))) {
            final AtomicBoolean live = new AtomicBoolean(true);
            final SearchBrowserBinding browser = new SearchBrowserBinding(
                    "browser-member-revocation", SUBJECT_ID, NOW.plusSeconds(60));
            final ServerSearchContext browserContext = new ServerSearchContext(
                    fixture.session(), fixture.context().identitySnapshot(),
                    AuthorizationAuthenticationContext.unknown(), ConflictContext.empty(), NOW, browser);
            final SearchAuthorizationSource source = new SearchAuthorizationRefresh(
                    () -> fixture.context().identitySnapshot(), CLOCK, (binding, at) -> live.get());
            final ServerSearchService observed = new FederatedExecutionProbe().searchService(
                    fixture.service().searchAccess(), ServerSearchAuditSink.durable(event -> { }),
                    source, CLOCK);
            try (FederatedSearchCoordinator coordinator = coordinator(fixture, observed, source)) {
                final FederatedSearchCoordinator.Result completed = coordinator.search(
                        query(0, 2), browserContext, NOW.plusSeconds(60));
                assertEquals(FederatedSearchCoordinator.Status.SUCCESS, completed.status());
                live.set(false);
                assertFalse(coordinator.verifyForDisclosure(
                        completed, browserContext, NOW.plusSeconds(60)));
            }
        }
    }

    @Test
    void doesNotReadStatisticsOrMaterializeDeniedMetadata() {
        try (ServerSearchServiceTest.FederatedFixture fixture = fixture("denied-source", false,
                ServerSearchAuditSink.durable(event -> { }))) {
            fixture.service().closeIndex("idx-member-b", fixture.indexContext());
            changeAuthorization(fixture, "idx-member-b", original ->
                    new IndexAuthorizationDescriptor(original.aclEntries(),
                            original.existenceHidingMode(), original.acceptedAuthenticationPolicy(),
                            new ConfidentialityPolicy(true, ConfidentialityReadRule.READ_DISABLED,
                                    ConfidentialityWriteRule.NO_WRITE_DOWN, CompartmentRule.REQUIRE_ALL,
                                    "PUBLIC", 0, List.of()),
                            original.integrityPolicy(), original.conflictPolicy()));
            changeAuthorization(fixture, "idx-member-a", original ->
                    new IndexAuthorizationDescriptor(
                            List.of(new IndexAclEntry(AclPrincipalKind.SUBJECT, SUBJECT_ID,
                                    List.of(IndexAclPermission.INDEX_SEARCH), true)),
                            original.existenceHidingMode(), AcceptedAuthenticationPolicy.unrestricted(),
                            original.confidentialityPolicy(), original.integrityPolicy(),
                            original.conflictPolicy()));
            final ServerSearchContext searchOnly = searchOnlyContext(fixture.context());
            final SearchAuthorizationSource source = context ->
                    new SearchAuthorizationRefresh.Current(context.identitySnapshot(), NOW);
            final FederatedExecutionProbe probe = new FederatedExecutionProbe();
            final ServerSearchService observed = probe.searchService(
                    fixture.service().searchAccess(), ServerSearchAuditSink.durable(event -> { }),
                    source, CLOCK);
            try (FederatedSearchCoordinator coordinator = coordinator(fixture, observed, source)) {
                final FederatedSearchCoordinator.Result result = coordinator.search(
                        query(0, 2), searchOnly, NOW.plusSeconds(60));
                assertEquals(FederatedSearchCoordinator.Status.SUCCESS, result.status());
                assertEquals(1, result.hits().size());
                assertTrue(Double.isFinite(result.hits().getFirst().score()));
                assertTrue(result.hits().getFirst().documentKeyPresent());
                assertNull(result.hits().getFirst().documentKey());
                assertNull(result.hits().getFirst().metadata());
                assertEquals(0, probe.opened("idx-member-b"));
                assertEquals(0, probe.queries("idx-member-b"));
                assertTrue(probe.opened("idx-member-a") > 0);
                assertEquals(probe.opened("idx-member-a"), probe.closed("idx-member-a"));
            }
        }
    }

    @Test
    void selectedABExecuteWhileDeniedCAndNonmemberStayUnopened() {
        try (ServerSearchServiceTest.FederatedFixture fixture =
                ServerSearchServiceTest.selectionMatrixFixture(directory.resolve("selection-data-plane"))) {
            for (final String denied : List.of(
                    "idx-member-c", "idx-member-d", "idx-member-e", "idx-member-f")) {
                changeAuthorization(fixture, denied, original ->
                        new IndexAuthorizationDescriptor(original.aclEntries(),
                                original.existenceHidingMode(), original.acceptedAuthenticationPolicy(),
                                new ConfidentialityPolicy(true, ConfidentialityReadRule.READ_DISABLED,
                                        ConfidentialityWriteRule.NO_WRITE_DOWN, CompartmentRule.REQUIRE_ALL,
                                        "PUBLIC", 0, List.of()),
                                original.integrityPolicy(), original.conflictPolicy()));
            }
            final SearchAuthorizationSource source = context ->
                    new SearchAuthorizationRefresh.Current(context.identitySnapshot(), NOW);
            final FederatedExecutionProbe probe = new FederatedExecutionProbe();
            final ServerSearchService observed = probe.searchService(
                    fixture.service().searchAccess(), ServerSearchAuditSink.durable(event -> { }),
                    source, CLOCK);
            try (FederatedSearchCoordinator coordinator = coordinator(fixture, observed, source)) {
                final FederatedSearchCoordinator.Result result = coordinator.search(
                        query(0, 3), fixture.context(), NOW.plusSeconds(60));
                assertEquals(FederatedSearchCoordinator.Status.SUCCESS, result.status());
                assertEquals(2, result.hits().size());
                assertEquals(1, probe.queries("idx-member-a"));
                assertEquals(1, probe.queries("idx-member-b"));
                for (final String denied : List.of(
                        "idx-member-c", "idx-member-d", "idx-member-e", "idx-member-f")) {
                    assertEquals(0, probe.opened(denied));
                    assertEquals(0, probe.queries(denied));
                }
                assertEquals(0, probe.opened("idx-nonmember-z"));
                assertEquals(0, probe.queries("idx-nonmember-z"));
                assertEquals(0, probe.active());
            }
        }
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads") // A two-worker barrier proves concurrent real T10 search leases.
    void boundsConcurrentLeasesAndClosesOnFailure() throws Exception {
        final CountDownLatch bothAtPrecommit = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();
        final ServerSearchAuditSink sink = ServerSearchAuditSink.durable(event -> {
            if (!"PRECOMMIT".equals(event.reasonCode())) {
                return;
            }
            peak.accumulateAndGet(active.incrementAndGet(), Math::max);
            bothAtPrecommit.countDown();
            try {
                assertTrue(release.await(5L, TimeUnit.SECONDS));
            } catch (final InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Member audit barrier was interrupted.", exception);
            } finally {
                active.decrementAndGet();
            }
            if ("idx-member-b".equals(event.indexId())) {
                throw new IllegalStateException("Controlled member precommit failure.");
            }
        });
        try (ServerSearchServiceTest.FederatedFixture fixture =
                ServerSearchServiceTest.threeMemberFixture(directory.resolve("bounded"),
                        new IndexAuditPolicy(true, true, false, false, false, false), sink)) {
            final SearchAuthorizationSource source = context ->
                    new SearchAuthorizationRefresh.Current(context.identitySnapshot(), NOW);
            final FederatedExecutionProbe probe = new FederatedExecutionProbe();
            final ServerSearchService observed = probe.searchService(
                    fixture.service().searchAccess(), sink, source, CLOCK);
            try (FederatedSearchCoordinator coordinator = coordinator(fixture, observed, source);
                    ExecutorService caller = Executors.newSingleThreadExecutor()) {
            final Future<FederatedSearchCoordinator.Result> pending = caller.submit(() -> coordinator.search(
                    query(0, 2), fixture.context(), NOW.plusSeconds(60)));
            assertTrue(bothAtPrecommit.await(5L, TimeUnit.SECONDS));
            assertEquals(0, probe.opened("idx-member-c"));
            release.countDown();
            final FederatedSearchCoordinator.Result failed = pending.get(5L, TimeUnit.SECONDS);
            assertEquals(FederatedSearchCoordinator.Status.FAILED, failed.status());
            assertTrue(failed.hits().isEmpty());
            assertEquals(2, peak.get());
            assertEquals(0, active.get());
            assertEquals(2, probe.peak());
            assertEquals(0, probe.active());
            for (final String sourceId : List.of("idx-member-a", "idx-member-b", "idx-member-c")) {
                assertEquals(probe.opened(sourceId), probe.closed(sourceId));
            }
            assertTrue(probe.opened("idx-member-a") >= 1);
            assertTrue(probe.opened("idx-member-b") >= 1);
            final IndexLocalConfigStore store = new IndexLocalConfigStore(fixture.root());
            try (IndexConfigLock first = store.acquireLock("idx-member-a");
                    IndexConfigLock second = store.acquireLock("idx-member-b");
                    IndexConfigLock third = store.acquireLock("idx-member-c")) {
                assertNotNull(first);
                assertNotNull(second);
                assertNotNull(third);
            }
            }
        } finally {
            release.countDown();
        }
    }

    @Test
    void oneKernelQueryPerAuthorizedIndex() {
        final CopyOnWriteArrayList<ServerSearchAuditEvent> events = new CopyOnWriteArrayList<>();
        try (ServerSearchServiceTest.FederatedFixture fixture = fixture("one-query", true,
                ServerSearchAuditSink.durable(events::add))) {
            final SearchAuthorizationSource source = context ->
                    new SearchAuthorizationRefresh.Current(context.identitySnapshot(), NOW);
            final FederatedExecutionProbe probe = new FederatedExecutionProbe();
            final ServerSearchService observed = probe.searchService(fixture.service().searchAccess(),
                    ServerSearchAuditSink.durable(events::add), source, CLOCK);
            try (FederatedSearchCoordinator coordinator = coordinator(fixture, observed, source)) {
            final FederatedSearchCoordinator.Result result = coordinator.search(
                    query(0, 2), fixture.context(), NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.SUCCESS, result.status());
            assertEquals(2, result.hits().size());
            for (final String sourceId : List.of("idx-member-a", "idx-member-b")) {
                assertEquals(1L, events.stream().filter(event -> sourceId.equals(event.indexId())
                        && "PRECOMMIT".equals(event.reasonCode())).count());
                assertEquals(1L, events.stream().filter(event -> sourceId.equals(event.indexId())
                        && "CANDIDATES_COMPLETED".equals(event.reasonCode())).count());
                assertEquals(1, probe.queries(sourceId));
                assertEquals(probe.opened(sourceId), probe.closed(sourceId));
            }
            assertEquals(4, events.size());
            assertEquals(0, probe.active());
            }
        }
    }

    @Test
    void preservesAuditFailureSemantics() {
        try (ServerSearchServiceTest.FederatedFixture fixture = fixture("precommit-fails", true,
                ServerSearchAuditSink.durable(event -> {
                    if ("PRECOMMIT".equals(event.reasonCode())
                            && "idx-member-b".equals(event.indexId())) {
                        throw new IllegalStateException("Controlled precommit failure.");
                    }
                }));
                FederatedSearchCoordinator coordinator = coordinator(fixture, fixture.search(),
                        context -> new SearchAuthorizationRefresh.Current(context.identitySnapshot(), NOW))) {
            final FederatedSearchCoordinator.Result result = coordinator.search(
                    query(0, 2), fixture.context(), NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.FAILED, result.status());
            assertTrue(result.hits().isEmpty());
        }
        try (ServerSearchServiceTest.FederatedFixture fixture = fixture("postcommit-fails", true,
                ServerSearchAuditSink.durable(event -> {
                    if ("CANDIDATES_COMPLETED".equals(event.reasonCode())
                            && "idx-member-b".equals(event.indexId())) {
                        throw new IllegalStateException("Controlled postcommit failure.");
                    }
                }));
                FederatedSearchCoordinator coordinator = coordinator(fixture, fixture.search(),
                        context -> new SearchAuthorizationRefresh.Current(context.identitySnapshot(), NOW))) {
            final FederatedSearchCoordinator.Result result = coordinator.search(
                    query(0, 2), fixture.context(), NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.SUCCESS, result.status());
            assertEquals(2, result.hits().size());
            assertTrue(result.postcommitAuditFailed());
            assertFalse(result.toString().contains("idx-member"));
        }
    }

    private ServerSearchServiceTest.FederatedFixture fixture(
            final String name,
            final boolean queryAudit,
            final ServerSearchAuditSink sink) {
        return ServerSearchServiceTest.twoMemberFixture(directory.resolve(name),
                new IndexAuditPolicy(true, queryAudit, false, false, false, false), sink);
    }

    private static FederatedSearchCoordinator coordinator(
            final ServerSearchServiceTest.FederatedFixture fixture,
            final ServerSearchService local,
            final SearchAuthorizationSource authority) {
        return coordinator(fixture, local, authority, 2);
    }

    private static FederatedSearchCoordinator coordinator(
            final ServerSearchServiceTest.FederatedFixture fixture,
            final ServerSearchService local,
            final SearchAuthorizationSource authority,
            final int branchLimit) {
        return new FederatedSearchCoordinator(
                fixture.selection(), local, authority, CLOCK, 2, 4, branchLimit, 100);
    }

    private static FederatedSearchCoordinator.Query query(final int offset, final int limit) {
        return new FederatedSearchCoordinator.Query(
                "meta-members", "alpha", "body", offset, limit, "req-members", "corr-members");
    }

    private static IdentityRepositorySnapshot withoutCurrentRead(final IdentityRepositorySnapshot current) {
        final IdentityRoleRecord role = current.roles().getFirst();
        final IdentityRoleRecord revoked = new IdentityRoleRecord(
                role.roleId(), true, role.displayName(), null, List.of(IdentityPermission.INDEX_WRITE));
        return new IdentityRepositorySnapshot(
                current.repositoryId(), current.sequence(), current.subjects(), current.groups(),
                List.of(revoked), current.apiKeyCredentials(), current.localPasswordCredentials(),
                current.externalProviders(), current.externalMappings());
    }

    private static ServerSearchContext searchOnlyContext(final ServerSearchContext original) {
        final IdentityRepositorySnapshot snapshot = withoutCurrentRead(original.identitySnapshot());
        final SubjectSession session = new SubjectSession(
                original.session().sessionId(), SUBJECT_ID, "domain-default",
                AuthenticationMethod.LOCAL_PASSWORD_MFA, "local-provider", NOW, null,
                "PUBLIC", 1, List.of(), "REVIEWED", 1, List.of("role-admin"), List.of(),
                Set.of(IdentityPermission.INDEX_WRITE));
        return new ServerSearchContext(session, snapshot, AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(), NOW);
    }

    private static void changeAuthorization(
            final ServerSearchServiceTest.FederatedFixture fixture,
            final String indexId,
            final UnaryOperator<IndexAuthorizationDescriptor> mutation) {
        fixture.catalog().updateIndex(indexId, current -> {
            final CatalogSecurityDescriptor security = current.security();
            return new CatalogIndexRecord(current.indexId(), current.displayName(),
                    current.relativeStoragePath(), current.ownerSubjectId(), current.state(),
                    current.offlineReason(), current.configFingerprint(),
                    new CatalogSecurityDescriptor(security.confidentiality(), security.integrity(),
                            security.conflict(), mutation.apply(security.authorization())),
                    current.termHashDerivation(), current.profileRefs(), current.pipelineRefs(),
                    current.incarnationId());
        });
    }
}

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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpPrincipal;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorDocumentServerIndexFromSourceConfiguration;
import org.egothor.server.configuration.EgothorIndexQuotaConfiguration;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.configuration.EgothorTrustedProxyConfiguration;
import org.egothor.server.internal.audit.BoundedAuditReadService;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogKeyReferenceRecord;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationAuditSink;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationStatus;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueRequest;
import org.egothor.server.internal.identity.FileIdentityRepository;
import org.egothor.server.internal.identity.IdentityGroupRecord;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRepositoryFormatException;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.LocalAccountRecoveryService;
import org.egothor.server.internal.identity.LocalPasswordAuthenticationTestSupport;
import org.egothor.server.internal.identity.RecoveryDeliveryProvider;
import org.egothor.server.internal.identity.RecoveryDeliveryRequest;
import org.egothor.server.internal.identity.RecoveryDeliveryResult;
import org.egothor.server.internal.identity.RecoveryDeliveryState;
import org.egothor.server.internal.identity.RecoveryRequestThrottle;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.identity.TransportAuthenticationFacade;
import org.egothor.server.internal.identity.TrustedProxyAuthenticationTestSupport;
import org.egothor.server.internal.index.OperationalAction;
import org.egothor.server.internal.index.OperationalComponentSummary;
import org.egothor.server.internal.index.OperationalReadinessState;
import org.egothor.server.internal.index.OperationalReason;
import org.egothor.server.internal.index.OperationalResult;
import org.egothor.server.internal.index.OperationalService;
import org.egothor.server.internal.index.OperationalStatus;
import org.egothor.server.internal.index.OperationalAuditSink;
import org.egothor.server.internal.index.IndexLifecycleHttpFacade;
import org.egothor.server.internal.index.IndexOwnerAdministrationService;
import org.egothor.server.internal.lifecycle.InternalServiceState;
import org.egothor.server.internal.metaindex.MetaIndexAdministrationService;
import org.egothor.server.internal.metaindex.MetaIndexSelectionService;
import org.egothor.server.internal.lifecycle.ServerRuntimeContext;
import org.egothor.server.internal.secrets.KeyAccessModel;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.KeyReferenceScope;
import org.egothor.server.internal.secrets.KeyVerificationMethod;
import org.egothor.server.internal.secrets.MonitoredKeyImportService;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineAdministrationService;
import org.egothor.server.internal.search.ServerSearchAuditSink;
import org.egothor.server.internal.search.ServerSearchAuditEvent;
import org.egothor.server.internal.search.FederatedSearchCoordinator;
import org.egothor.server.internal.search.SearchAuthorizationRefresh;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationService;
import org.egothor.server.lifecycle.EgothorServerLifecycleState;
import org.egothor.server.lifecycle.EgothorServerReadinessSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class HttpTransportServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-07T12:00:00Z"), ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";

    @TempDir
    private java.nio.file.Path temporaryDirectory;

    private String selectedMemberFailureBody;
    private List<ServerSearchAuditEvent> metaAuditEvidence;

    static void runMetaIndexPhysicalOperationProbe(final Path directory) throws IOException {
        final HttpTransportServiceTest harness = new HttpTransportServiceTest();
        harness.temporaryDirectory = directory;
        harness.metaIndexAdministrationRoutesRejectPhysicalOperationsOnGroupIds();
    }

    static List<Double> runReopenedMetaIndexProbe(final Path directory) throws IOException {
        final HttpTransportServiceTest harness = new HttpTransportServiceTest();
        harness.temporaryDirectory = directory;
        harness.metaIndexAdministrationRoutesRejectPhysicalOperationsOnGroupIds();
        return harness.reopenedMetaIndexPreservesWeightedResults();
    }

    static HiddenDataEvidence runHiddenDataProbe(
            final Path directory,
            final String hiddenBody,
            final String hiddenField) throws IOException {
        final HttpTransportServiceTest harness = new HttpTransportServiceTest();
        harness.temporaryDirectory = directory;
        return harness.hiddenDataCannotAffectPublicGroup(hiddenBody, hiddenField);
    }

    static String runParallelDeadlineProbe(final Path directory) throws Exception {
        final HttpTransportServiceTest harness = new HttpTransportServiceTest();
        harness.temporaryDirectory = directory;
        return harness.parallelFederatedHttpDeadlineDrainsBothBranches();
    }

    @SuppressWarnings("PMD.DoNotUseThreads") // The HTTP request and its two branch workers meet at explicit latches.
    private String parallelFederatedHttpDeadlineDrainsBothBranches() throws Exception {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final IdentityRepositorySnapshot snapshot = metaAdministrationSnapshot(fixture.identity().load());
        fixture.identity().store(snapshot);
        final SubjectSession session = new SubjectSession(
                "session-meta-deadline", SUBJECT_ID, "default", AuthenticationMethod.API_KEY,
                "test-api", CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "PUBLIC", 0,
                List.of(), "ORDINARY", 0, List.of("role-http"), List.of(),
                Set.copyOf(snapshot.roles().getFirst().permissions()));
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(fixture.serverRoot());
        final MetaIndexAdministrationService administration = new MetaIndexAdministrationService(
                catalog, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> false, event -> { }, CLOCK);
        final MutableClock requestClock = new MutableClock(CLOCK.instant());
        final TestServer server = startMetaIndexServer(
                fixture, snapshot, session, administration, new AtomicInteger(), new AtomicInteger(),
                null, requestClock);
        final CountDownLatch bothAtAuthority = new CountDownLatch(2);
        final CountDownLatch releaseFirst = new CountDownLatch(1);
        final CountDownLatch releaseSecond = new CountDownLatch(1);
        final CountDownLatch firstAdvanced = new CountDownLatch(1);
        try {
            for (final String id : List.of("idx-deadline-a", "idx-deadline-b")) {
                final Response created = request(server, "POST", "/v1/indexes",
                        json("{\"indexId\":\"" + id + "\",\"displayName\":\"Deadline\","
                                + "\"ownerSubjectId\":\"" + SUBJECT_ID
                                + "\",\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"), Map.of());
                final Response opened = request(server, "POST", "/v1/indexes/" + id + ":open",
                        new byte[0], Map.of());
                final Response indexed = request(server, "POST", "/v1/indexes/" + id + "/documents:put",
                        json("{\"externalId\":\"doc-" + id + "\",\"documentKey\":\"doc-" + id + "\","
                                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\","
                                + "\"value\":\"alive\"}]}"), Map.of());
                assertEquals(201, created.status, created.body);
                assertEquals(200, opened.status, opened.body);
                assertTrue(indexed.status < 300, indexed.body);
            }
            final CatalogIndexRecord first = catalog.requireIndex("idx-deadline-a");
            final CatalogIndexRecord second = catalog.requireIndex("idx-deadline-b");
            catalog.createMetaIndex(new CatalogMetaIndexRecord(
                    "meta-deadline", "inc-proposed", SUBJECT_ID, "Deadline", "", 0L, 1,
                    List.of(new CatalogMetaIndexMember(first.indexId(), first.incarnationId(), BigDecimal.ONE),
                            new CatalogMetaIndexMember(second.indexId(), second.incarnationId(), BigDecimal.ONE))));
            final AtomicInteger arrivals = new AtomicInteger();
            fixture.searchRefreshHook().set(() -> {
                final int slot = arrivals.incrementAndGet();
                if (slot > 2) {
                    return;
                }
                bothAtAuthority.countDown();
                try {
                    assertTrue((slot == 1 ? releaseFirst : releaseSecond).await(5L, TimeUnit.SECONDS));
                } catch (final InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Deadline test branch was interrupted.", exception);
                }
                if (slot == 1) {
                    firstAdvanced.countDown();
                }
            });
            try (ExecutorService caller = Executors.newSingleThreadExecutor()) {
                final Future<Response> pending = caller.submit(() -> request(server, "POST", "/v1/search",
                        json("{\"metaIndexId\":\"meta-deadline\",\"query\":\"alive\","
                                + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of()));
                assertTrue(bothAtAuthority.await(5L, TimeUnit.SECONDS));
                requestClock.set(CLOCK.instant().plusMillis(
                        HttpTransportLimits.defaults().requestTimeoutMillis() + 1L));
                releaseFirst.countDown();
                assertTrue(firstAdvanced.await(5L, TimeUnit.SECONDS));
                assertFalse(pending.isDone(), "HTTP must drain the second started branch.");
                releaseSecond.countDown();
                final Response expired = pending.get(5L, TimeUnit.SECONDS);
                assertEquals(500, expired.status, expired.body);
                assertTrue(expired.body.contains("SEARCH_FAILED"), expired.body);
                assertFalse(expired.body.contains("hits"), expired.body);
                assertFalse(expired.body.contains("idx-deadline"), expired.body);
                assertFalse(expired.body.contains("pageToken"), expired.body);
                assertTrue(server.activeRequests().snapshot().isEmpty());
                return expired.body;
            }
        } finally {
            releaseFirst.countDown();
            releaseSecond.countDown();
            fixture.searchRefreshHook().set(() -> { });
            server.service().stop();
            fixture.close();
        }
    }

    static String runSelectedFailureProbe(final Path directory) throws IOException {
        final HttpTransportServiceTest harness = new HttpTransportServiceTest();
        harness.temporaryDirectory = directory;
        harness.metaIndexAdministrationRoutesRejectPhysicalOperationsOnGroupIds();
        return harness.selectedMemberFailureBody;
    }

    static List<ServerSearchAuditEvent> runMetaAuditProbe(final Path directory) throws IOException {
        final HttpTransportServiceTest harness = new HttpTransportServiceTest();
        harness.temporaryDirectory = directory;
        harness.metaIndexAdministrationRoutesRejectPhysicalOperationsOnGroupIds();
        return harness.metaAuditEvidence;
    }

    @SuppressWarnings({"PMD.UseTryWithResources", "PMD.AvoidInstantiatingObjectsInLoops"})
    // The test opens two separate HTTP targets; neither request loop is a production hot path.
    private HiddenDataEvidence hiddenDataCannotAffectPublicGroup(
            final String hiddenBody,
            final String hiddenField) throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(fixture.serverRoot());
        final IdentityRepositorySnapshot baseSnapshot = metaAdministrationSnapshot(fixture.identity().load());
        final String secondSubjectId = "sub-22222222-2222-2222-2222-222222222222";
        final IdentitySubjectRecord secondSubject = new IdentitySubjectRecord(
                secondSubjectId, true, "Privileged subject", null, "default", "SECRET", 1,
                List.of(), "ORDINARY", 0, List.of("role-http"), List.of(), List.of(), Map.of());
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                baseSnapshot.repositoryId(), baseSnapshot.sequence(),
                List.of(baseSnapshot.subjects().getFirst(), secondSubject), baseSnapshot.groups(),
                baseSnapshot.roles(), baseSnapshot.apiKeyCredentials(),
                baseSnapshot.localPasswordCredentials(), baseSnapshot.externalProviders(),
                baseSnapshot.externalMappings());
        fixture.identity().store(snapshot);
        final SubjectSession session = new SubjectSession(
                "session-hidden-differential", SUBJECT_ID, "default",
                org.egothor.server.internal.identity.AuthenticationMethod.API_KEY,
                "test-api", CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-http"), List.of(), Set.copyOf(snapshot.roles().getFirst().permissions()));
        final SubjectSession secondSession = new SubjectSession(
                "session-hidden-privileged", secondSubjectId, "default",
                org.egothor.server.internal.identity.AuthenticationMethod.API_KEY,
                "test-api", CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "SECRET", 1,
                List.of(), "ORDINARY", 0, List.of("role-http"), List.of(),
                Set.copyOf(snapshot.roles().getFirst().permissions()));
        final MetaIndexAdministrationService administration = new MetaIndexAdministrationService(
                catalog, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> false, event -> { }, CLOCK);
        org.egothor.server.internal.index.HiddenSchemaTestFixture.create(
                fixture.serverRoot(), session, CLOCK, hiddenField);
        final TestServer server = startMetaIndexServer(
                fixture, snapshot, session, administration, new AtomicInteger(), new AtomicInteger(),
                new SearchBrowserBinding("browser-hidden-differential", SUBJECT_ID,
                        CLOCK.instant().plusSeconds(3600)));
        final TestServer secondServer = startMetaIndexServer(
                fixture, snapshot, secondSession, administration, new AtomicInteger(), new AtomicInteger(),
                new SearchBrowserBinding("browser-hidden-privileged", secondSubjectId,
                        CLOCK.instant().plusSeconds(3600)));
        try {
            final Response visibleCreated = request(server, "POST", "/v1/indexes",
                    json("{\"indexId\":\"idx-visible\",\"displayName\":\"Test\","
                            + "\"ownerSubjectId\":\"" + SUBJECT_ID
                            + "\",\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"), Map.of());
            assertEquals(201, visibleCreated.status, visibleCreated.body);
            for (final String id : List.of("idx-visible", "idx-secret")) {
                final Response opened = request(server, "POST", "/v1/indexes/" + id + ":open",
                        new byte[0], Map.of());
                assertEquals(200, opened.status, opened.body);
            }
            final Response visiblePut = request(server, "POST", "/v1/indexes/idx-visible/documents:put",
                    json("{\"externalId\":\"doc-visible\",\"documentKey\":\"doc-visible\","
                            + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\","
                            + "\"value\":\"alive\"}]}"), Map.of());
            final Response secretPut = request(server, "POST", "/v1/indexes/idx-secret/documents:put",
                    json("{\"externalId\":\"doc-secret\",\"documentKey\":\"" + hiddenBody + "\","
                            + "\"metadata\":{\"format\":\"UTF8\",\"value\":\"forbidden"
                            + hiddenField + "\"},"
                            + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\","
                            + "\"value\":\"alive " + hiddenBody + "\"},"
                            + "{\"name\":\"" + hiddenField + "\",\"type\":\"TEXT\","
                            + "\"value\":\"" + hiddenBody + "\"}]}"), Map.of());
            assertTrue(visiblePut.status < 300, visiblePut.body);
            assertTrue(secretPut.status < 300, secretPut.body);
            final Response secretDirect = request(server, "POST", "/v1/indexes/idx-secret/search",
                    json("{\"query\":\"alive\",\"defaultField\":\"body\","
                            + "\"offset\":0,\"limit\":1}"),
                    Map.of());
            assertEquals(200, secretDirect.status, secretDirect.body);
            assertTrue(secretDirect.body.contains("\"returnedCount\":1"), secretDirect.body);
            catalog.updateIndex("idx-secret", current -> {
                final IndexAuthorizationDescriptor base = current.security().authorization();
                final ConfidentialityPolicy noRead = new ConfidentialityPolicy(
                        true, ConfidentialityReadRule.NO_READ_UP,
                        ConfidentialityWriteRule.NO_WRITE_DOWN, CompartmentRule.REQUIRE_ALL,
                        "SECRET", 1, List.of());
                final IndexAuthorizationDescriptor denied = new IndexAuthorizationDescriptor(
                        base.aclEntries(), base.existenceHidingMode(), base.acceptedAuthenticationPolicy(),
                        noRead, base.integrityPolicy(), base.conflictPolicy());
                return new CatalogIndexRecord(current.indexId(), hiddenField,
                        current.relativeStoragePath(), current.ownerSubjectId(), current.state(),
                        current.offlineReason(), current.configFingerprint(),
                        new CatalogSecurityDescriptor(new CatalogConfidentialityDescriptor(
                                "SECRET", 1, List.of()),
                                current.security().integrity(), current.security().conflict(), denied),
                        current.termHashDerivation(), current.profileRefs(), current.pipelineRefs(),
                        current.incarnationId());
            });
            final CatalogIndexRecord visible = catalog.requireIndex("idx-visible");
            final CatalogIndexRecord hidden = catalog.requireIndex("idx-secret");
            assertEquals(CatalogIndexState.OPEN, hidden.state());
            catalog.createMetaIndex(new CatalogMetaIndexRecord(
                    "meta-differential", "inc-proposed", SUBJECT_ID, "Visible group", "", 0L, 1,
                    List.of(new CatalogMetaIndexMember(
                            visible.indexId(), visible.incarnationId(), BigDecimal.ONE))));
            final Response group = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(200, group.status, group.body);
            assertTrue(group.body.contains("\"returnedCount\":1"), group.body);
            assertFalse(group.body.contains(hiddenBody), group.body);
            assertFalse(group.body.contains(hiddenField), group.body);
            assertFalse(group.body.contains("forbidden" + hiddenField), group.body);
            assertFalse(group.body.contains("idx-secret"), group.body);
            assertTrue(group.body.contains("\"pageToken\":"), group.body);
            final String pageToken = jsonStringField(group.body, "pageToken");
            final Response cachedNextPage = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":1,\"limit\":1,"
                            + "\"pageToken\":\"" + pageToken + "\"}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(200, cachedNextPage.status, cachedNextPage.body);
            assertTrue(cachedNextPage.body.contains("\"returnedCount\":0"), cachedNextPage.body);
            assertFalse(cachedNextPage.body.contains("idx-secret"), cachedNextPage.body);
            final Response secondSessionBeforeAdd = request(secondServer, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(200, secondSessionBeforeAdd.status, secondSessionBeforeAdd.body);
            assertTrue(secondSessionBeforeAdd.body.contains("\"returnedCount\":1"),
                    secondSessionBeforeAdd.body);
            final CatalogMetaIndexRecord beforeHiddenAdd = catalog.requireMetaIndex("meta-differential");
            catalog.updateMetaIndex("meta-differential", beforeHiddenAdd.revision(), current ->
                    current.withMembers(List.of(
                            new CatalogMetaIndexMember(visible.indexId(), visible.incarnationId(), BigDecimal.ONE),
                            new CatalogMetaIndexMember(hidden.indexId(), hidden.incarnationId(), BigDecimal.ONE))));
            final Response cachedAfterHiddenAdd = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":1,\"limit\":1,"
                            + "\"pageToken\":\"" + pageToken + "\"}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(200, cachedAfterHiddenAdd.status, cachedAfterHiddenAdd.body);
            assertTrue(cachedAfterHiddenAdd.body.contains("\"returnedCount\":0"),
                    cachedAfterHiddenAdd.body);
            final Response secondSessionWithHidden = request(secondServer, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(200, secondSessionWithHidden.status, secondSessionWithHidden.body);
            assertTrue(secondSessionWithHidden.body.contains("\"returnedCount\":2"),
                    secondSessionWithHidden.body);
            final Response firstSessionWithHidden = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(normalizedHttpBody(group), normalizedHttpBody(firstSessionWithHidden));
            final String afterHiddenAddToken = jsonStringField(firstSessionWithHidden.body, "pageToken");
            final CatalogMetaIndexRecord beforeHiddenRemoval = catalog.requireMetaIndex("meta-differential");
            catalog.updateMetaIndex("meta-differential", beforeHiddenRemoval.revision(), current ->
                    current.withMembers(List.of(new CatalogMetaIndexMember(
                            visible.indexId(), visible.incarnationId(), BigDecimal.ONE))));
            final Response secondSessionAfterRemoval = request(secondServer, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(200, secondSessionAfterRemoval.status, secondSessionAfterRemoval.body);
            assertTrue(secondSessionAfterRemoval.body.contains("\"returnedCount\":1"),
                    secondSessionAfterRemoval.body);
            final Response cachedAfterHiddenRemoval = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":1,\"limit\":1,"
                            + "\"pageToken\":\"" + afterHiddenAddToken + "\"}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(200, cachedAfterHiddenRemoval.status, cachedAfterHiddenRemoval.body);
            assertTrue(cachedAfterHiddenRemoval.body.contains("\"returnedCount\":0"),
                    cachedAfterHiddenRemoval.body);
            final Response firstSessionAfterRemoval = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(normalizedHttpBody(group), normalizedHttpBody(firstSessionAfterRemoval));
            final String currentToken = jsonStringField(firstSessionAfterRemoval.body, "pageToken");
            catalog.createMetaIndex(new CatalogMetaIndexRecord(
                    "meta-hidden-differential", "inc-proposed", SUBJECT_ID, "Hidden group", "", 0L, 1,
                    List.of(new CatalogMetaIndexMember(hidden.indexId(),
                            hidden.incarnationId(), BigDecimal.ONE))));
            final Response hiddenGroup = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-hidden-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            final Response unknownGroup = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-unknown-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(404, hiddenGroup.status, hiddenGroup.body);
            assertEquals(404, unknownGroup.status, unknownGroup.body);
            assertFalse(hiddenGroup.body.contains("pageToken"), hiddenGroup.body);
            catalog.updateIndex("idx-visible", current -> new CatalogIndexRecord(
                    current.indexId(), "Changed visible label", current.relativeStoragePath(),
                    current.ownerSubjectId(), current.state(), current.offlineReason(),
                    current.configFingerprint(), current.security(), current.termHashDerivation(),
                    current.profileRefs(), current.pipelineRefs(), current.incarnationId()));
            final Response staleNextPage = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-differential\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":1,\"limit\":1,"
                            + "\"pageToken\":\"" + currentToken + "\"}"),
                    Map.of("Sec-Fetch-Site", "same-origin"));
            assertEquals(409, staleNextPage.status, staleNextPage.body);
            assertTrue(staleNextPage.body.contains("STALE_SEARCH_WINDOW"), staleNextPage.body);
            assertFalse(staleNextPage.body.contains("hits"), staleNextPage.body);
            assertFalse(staleNextPage.body.contains("idx-secret"), staleNextPage.body);
            return new HiddenDataEvidence(catalog.requireIndex("idx-secret").configFingerprint(),
                    normalizedHttpBody(group),
                    normalizedHttpBody(hiddenGroup), normalizedHttpBody(unknownGroup));
        } finally {
            secondServer.service().stop();
            server.service().stop();
            fixture.close();
        }
    }

    @SuppressWarnings("PMD.UseTryWithResources") // Stop the HTTP listener before closing its service fixture.
    private List<Double> reopenedMetaIndexPreservesWeightedResults() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(fixture.serverRoot());
        assertFalse(catalog.containsMetaIndex("meta-live"));
        assertEquals(2, catalog.requireMetaIndex("meta-control").members().size());
        assertTrue(catalog.containsIndex("idx-live"));
        assertTrue(catalog.containsIndex("idx-second"));
        final IdentityRepositorySnapshot snapshot = metaAdministrationSnapshot(fixture.identity().load());
        fixture.identity().store(snapshot);
        final SubjectSession session = new SubjectSession(
                "session-meta-reopened", SUBJECT_ID, "default",
                org.egothor.server.internal.identity.AuthenticationMethod.API_KEY,
                "test-api", CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-http"), List.of(), Set.copyOf(snapshot.roles().getFirst().permissions()));
        final MetaIndexAdministrationService administration = new MetaIndexAdministrationService(
                catalog, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> false, event -> { }, CLOCK);
        final AtomicReference<IdentityRepositorySnapshot> currentSnapshot = new AtomicReference<>(snapshot);
        final TestServer reopened = startMetaIndexServer(
                fixture, snapshot, session, administration, new AtomicInteger(), new AtomicInteger(),
                null, CLOCK, () -> session, currentSnapshot::get, fixture.searchService());
        final SubjectSession otherSession = new SubjectSession(
                "session-meta-reopened-other", SUBJECT_ID, "default", AuthenticationMethod.API_KEY,
                "test-api", CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "PUBLIC", 0,
                List.of(), "ORDINARY", 0, List.of("role-http"), List.of(),
                Set.copyOf(snapshot.roles().getFirst().permissions()));
        final TestServer other = startMetaIndexServer(
                fixture, snapshot, otherSession, administration, new AtomicInteger(), new AtomicInteger(),
                null, CLOCK, () -> otherSession, currentSnapshot::get, fixture.searchService());
        try {
            final Response reopenFirst = request(reopened, "POST", "/v1/indexes/idx-live:open",
                    new byte[0], Map.of());
            final Response reopenSecond = request(reopened, "POST", "/v1/indexes/idx-second:open",
                    new byte[0], Map.of());
            assertEquals(200, reopenFirst.status, reopenFirst.body);
            assertEquals(200, reopenSecond.status, reopenSecond.body);
            final Response group = request(reopened, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
            final Response first = request(reopened, "POST", "/v1/indexes/idx-live/search",
                    json("{\"query\":\"alive\",\"defaultField\":\"body\",\"offset\":0,\"limit\":1}"),
                    Map.of());
            final Response second = request(reopened, "POST", "/v1/indexes/idx-second/search",
                    json("{\"query\":\"alive\",\"defaultField\":\"body\",\"offset\":0,\"limit\":1}"),
                    Map.of());
            assertEquals(200, group.status, group.body);
            assertEquals(200, first.status, first.body);
            assertEquals(200, second.status, second.body);
            assertEquals(List.of(federatedScores(second).getFirst(), federatedScores(first).getFirst()),
                    federatedScores(group));
            final Response secondSessionGroup = request(other, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
            assertEquals(200, secondSessionGroup.status, secondSessionGroup.body);
            assertEquals(federatedScores(group), federatedScores(secondSessionGroup));
            final IdentityRoleRecord originalRole = snapshot.roles().getFirst();
            final ArrayList<IdentityPermission> reducedPermissions = new ArrayList<>(originalRole.permissions());
            reducedPermissions.remove(IdentityPermission.INDEX_READ);
            final IdentityRepositorySnapshot reduced = new IdentityRepositorySnapshot(
                    snapshot.repositoryId(), snapshot.sequence() + 1L, snapshot.subjects(), snapshot.groups(),
                    List.of(new IdentityRoleRecord(originalRole.roleId(), true,
                            originalRole.displayName(), null, reducedPermissions)),
                    snapshot.apiKeyCredentials(), snapshot.localPasswordCredentials(),
                    snapshot.externalProviders(), snapshot.externalMappings());
            fixture.identity().store(reduced);
            currentSnapshot.set(reduced);
            final Response revokedFirst = request(reopened, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
            final Response revokedSecond = request(other, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
            assertEquals(404, revokedFirst.status, revokedFirst.body);
            assertEquals(404, revokedSecond.status, revokedSecond.body);
            final IdentityRepositorySnapshot restored = new IdentityRepositorySnapshot(
                    snapshot.repositoryId(), reduced.sequence() + 1L, snapshot.subjects(), snapshot.groups(),
                    snapshot.roles(), snapshot.apiKeyCredentials(), snapshot.localPasswordCredentials(),
                    snapshot.externalProviders(), snapshot.externalMappings());
            fixture.identity().store(restored);
            currentSnapshot.set(restored);
            final Response recovered = request(reopened, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
            assertEquals(federatedScores(group), federatedScores(recovered));
            final byte[] aliveBytes = "alive".getBytes(StandardCharsets.UTF_8);
            final TermHash alive = new Fnv1aTermHashFunction().hash(
                    standardAnalyzerId(), aliveBytes, 0, aliveBytes.length);
            final Response deleted = request(reopened, "POST", "/v1/indexes/idx-second/delete-by-query",
                    json("{\"fieldId\":0,\"termHashHigh\":" + alive.high()
                            + ",\"termHashLow\":" + alive.low() + "}"), Map.of());
            assertEquals(200, deleted.status, deleted.body);
            final Response afterDelete = request(other, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
            assertEquals(200, afterDelete.status, afterDelete.body);
            assertEquals(1, federatedScores(afterDelete).size());
            assertEquals(federatedScores(first), federatedScores(afterDelete));
            catalog.upsert(withConflict(catalog.requireIndex("idx-live"), "alpha"));
            catalog.upsert(withConflict(catalog.requireIndex("idx-second"), "beta"));
            final SearchBrowserBinding browser = new SearchBrowserBinding(
                    "browser-meta-reopened-conflict", SUBJECT_ID, CLOCK.instant().plusSeconds(3600));
            final TestServer conflictServer = startMetaIndexServer(
                    fixture, restored, session, administration, new AtomicInteger(), new AtomicInteger(),
                    browser, CLOCK, () -> session, currentSnapshot::get, fixture.searchService());
            try {
                final Response unassigned = request(conflictServer, "POST", "/v1/search",
                        json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                                + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
                final Response unknown = request(conflictServer, "POST", "/v1/search",
                        json("{\"metaIndexId\":\"meta-unknown\",\"query\":\"alive\","
                                + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
                assertEquals(404, unassigned.status, unassigned.body);
                assertEquals(normalizedHttpBody(unknown), normalizedHttpBody(unassigned));
            } finally {
                conflictServer.service().stop();
            }
            assertFalse(Files.exists(fixture.serverRoot().resolve("indexes/meta-control")));
            return federatedScores(group);
        } finally {
            other.service().stop();
            reopened.service().stop();
            fixture.close();
        }
    }

    private static CatalogIndexRecord withConflict(final CatalogIndexRecord physical, final String group) {
        final IndexAuthorizationDescriptor base = physical.security().authorization();
        final IndexAuthorizationDescriptor authorization = new IndexAuthorizationDescriptor(
                base.aclEntries(), base.existenceHidingMode(), base.acceptedAuthenticationPolicy(),
                base.confidentialityLevelRegistry(), base.integrityLevelRegistry(),
                base.confidentialityPolicy(), base.integrityPolicy(),
                new ConflictPolicy(true, "m09-client", group));
        final CatalogSecurityDescriptor security = new CatalogSecurityDescriptor(
                physical.security().confidentiality(), physical.security().integrity(),
                new CatalogConflictDescriptor("m09-client", group), authorization);
        return new CatalogIndexRecord(physical.indexId(), physical.displayName(),
                physical.relativeStoragePath(), physical.ownerSubjectId(), physical.state(),
                physical.offlineReason(), physical.configFingerprint(), security,
                physical.termHashDerivation(), physical.profileRefs(), physical.pipelineRefs(),
                physical.incarnationId());
    }

    @Test
    @SuppressWarnings("PMD.UseTryWithResources") // Stop the HTTP listener before closing its service fixture.
    void metaIndexAdministrationRoutesRejectPhysicalOperationsOnGroupIds() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(fixture.serverRoot());
        catalog.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-transport", "inc-proposed", SUBJECT_ID, "Transport group", "", 0L, 1, List.of()));
        final CatalogIndexRecord hiddenPhysical = catalog.upsert(new CatalogIndexRecord(
                "idx-hidden", "Hidden physical", "indexes/idx-hidden", "sub-other",
                CatalogIndexState.CLOSED, null, "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of()));
        catalog.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-hidden", "inc-proposed", SUBJECT_ID, "Hidden group", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(hiddenPhysical.indexId(),
                        hiddenPhysical.incarnationId(), BigDecimal.ONE))));
        final IdentityRepositorySnapshot snapshot = metaAdministrationSnapshot(fixture.identity().load());
        fixture.identity().store(snapshot);
        final SubjectSession session = new SubjectSession(
                "session-meta", SUBJECT_ID, "default", org.egothor.server.internal.identity.AuthenticationMethod.API_KEY,
                "test-api", CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-http"), List.of(), Set.copyOf(snapshot.roles().getFirst().permissions()));
        assertFalse(fixture.documentMutationService().mayPutAtTarget("meta-transport",
                new DocumentMutationContext(session, snapshot, null, null, CLOCK.instant(),
                        "req-preflight", "corr-preflight", null)));
        final MetaIndexAdministrationService administration = new MetaIndexAdministrationService(
                catalog, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> false, event -> { }, CLOCK);
        final AtomicInteger streamedWrites = new AtomicInteger();
        final AtomicInteger sourceWrites = new AtomicInteger();
        final TestServer server = startMetaIndexServer(
                fixture, snapshot, session, administration, streamedWrites, sourceWrites);
        final Map<String, String> headers = Map.of();
        try {
            final Response sessionStatus = request(server, "GET", "/v1/session/current", null, headers);
            assertEquals(200, sessionStatus.status, sessionStatus.body);
            assertTrue(sessionStatus.body.contains("\"metaIndexAdministration\":true"), sessionStatus.body);
            final Response detail = request(server, "GET", "/v1/admin/metaindexes/meta-transport", null, headers);
            assertEquals(200, detail.status, detail.body);
            final Response missingConfirmation = request(server, "DELETE", "/v1/admin/metaindexes/meta-transport",
                    json("{\"revision\":0,\"incarnationId\":\""
                            + jsonStringField(detail.body, "incarnationId") + "\"}"), headers);
            assertEquals(404, missingConfirmation.status, missingConfirmation.body);
            final Response physicalCreate = request(server, "POST", "/v1/indexes",
                    json("{\"indexId\":\"meta-transport\",\"displayName\":\"Physical\","
                            + "\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"), headers);
            final Response physicalOpen = request(server, "POST", "/v1/indexes/meta-transport:open",
                    json("{}"), headers);
            final Response documentPut = request(server, "POST", "/v1/indexes/meta-transport/documents:put",
                    json("{\"documentKey\":\"doc-a\",\"fields\":[]}"), headers);
            final Response sourceIndex = request(server, "POST",
                    "/v1/indexes/meta-transport/documents:index-from-source", json("{}"), headers);
            final Response deleteByQuery = request(server, "POST",
                    "/v1/indexes/meta-transport/delete-by-query", json("{}"), headers);
            final Response stream = request(server, "POST", "/v1/indexes/meta-transport/documents:stream",
                    new byte[0], headers);
            final Response unknownStream = request(server, "POST", "/v1/indexes/idx-unknown/documents:stream",
                    new byte[0], headers);
            final Response hiddenStream = request(server, "POST", "/v1/indexes/idx-hidden/documents:stream",
                    new byte[0], headers);
            final Response nonemptyGroupStream = request(server, "POST",
                    "/v1/indexes/meta-transport/documents:stream",
                    json("{\"externalId\":\"doc-a\",\"documentKey\":\"doc-a\",\"fields\":[]}\n"), headers);
            final Response sourceStream = request(server, "POST",
                    "/v1/indexes/meta-transport/document-sources:stream",
                    new byte[] {'E', 'G', 'D', 'S', 1, '\n'},
                    Map.of("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE));
            final Response unknownSourceStream = request(server, "POST",
                    "/v1/indexes/idx-unknown/document-sources:stream",
                    new byte[] {'E', 'G', 'D', 'S', 1, '\n'},
                    Map.of("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE));
            final Response hiddenSourceStream = request(server, "POST",
                    "/v1/indexes/idx-hidden/document-sources:stream",
                    new byte[] {'E', 'G', 'D', 'S', 1, '\n'},
                    Map.of("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE));
            assertTrue(physicalCreate.status >= 400, physicalCreate.body);
            assertTrue(physicalOpen.status >= 400, physicalOpen.body);
            assertTrue(documentPut.status >= 400, documentPut.body);
            assertTrue(sourceIndex.status >= 400, sourceIndex.body);
            assertTrue(deleteByQuery.status >= 400, deleteByQuery.body);
            assertEquals(404, stream.status, stream.body);
            assertEquals(404, unknownStream.status, unknownStream.body);
            assertEquals(404, hiddenStream.status, hiddenStream.body);
            assertEquals(404, nonemptyGroupStream.status, nonemptyGroupStream.body);
            assertTrue(stream.body.contains("INDEX_UNAVAILABLE"));
            assertTrue(unknownStream.body.contains("INDEX_UNAVAILABLE"));
            assertTrue(hiddenStream.body.contains("INDEX_UNAVAILABLE"));
            assertEquals(404, sourceStream.status, sourceStream.body);
            assertEquals(404, unknownSourceStream.status, unknownSourceStream.body);
            assertEquals(404, hiddenSourceStream.status, hiddenSourceStream.body);
            assertTrue(sourceStream.body.contains("INDEX_UNAVAILABLE"));
            assertTrue(unknownSourceStream.body.contains("INDEX_UNAVAILABLE"));
            assertTrue(hiddenSourceStream.body.contains("INDEX_UNAVAILABLE"));
            try (HttpIndexOperationGate.OperationLease busy = server.gate().beginWrite("idx-hidden")) {
                assertTrue(busy.accepted());
                final Response busyHidden = request(server, "POST",
                        "/v1/indexes/idx-hidden/documents:stream", new byte[0], headers);
                assertEquals(404, busyHidden.status, busyHidden.body);
            }
            assertEquals(0, streamedWrites.get());
            assertEquals(0, sourceWrites.get());
            assertFalse(Files.exists(fixture.serverRoot().resolve("indexes/meta-transport")));
            assertEquals(1, catalog.initializeAndListIndexes().size());
            assertEquals(2, catalog.listMetaIndexes().size());

            final Response liveCreate = request(server, "POST", "/v1/indexes",
                    json("{\"indexId\":\"idx-live\",\"displayName\":\"Live\","
                            + "\"ownerSubjectId\":\"" + SUBJECT_ID
                            + "\",\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"), headers);
            final Response liveOpen = request(server, "POST", "/v1/indexes/idx-live:open", new byte[0], headers);
            final Response livePut = request(server, "POST", "/v1/indexes/idx-live/documents:put",
                    json("{\"externalId\":\"doc-live\",\"documentKey\":\"doc-live\","
                            + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"alive alive\"}]}"), headers);
            assertEquals(201, liveCreate.status, liveCreate.body);
            assertEquals(200, liveOpen.status, liveOpen.body);
            assertTrue(livePut.status < 300, livePut.body);
            final Response newGroup = request(server, "POST", "/v1/admin/metaindexes",
                    json("{\"id\":\"meta-live\",\"name\":\"Live group\"}"), headers);
            assertEquals(201, newGroup.status, newGroup.body);
            final String incarnation = jsonStringField(newGroup.body, "incarnationId");
            final Response withMember = request(server, "POST", "/v1/admin/metaindexes/meta-live/members",
                    json("{\"revision\":0,\"incarnationId\":\"" + incarnation
                            + "\",\"physicalIndexId\":\"idx-live\",\"weight\":\"1\"}"), headers);
            assertEquals(200, withMember.status, withMember.body);
            final Response targets = request(server, "GET", "/v1/search-targets", null, headers);
            assertEquals(200, targets.status, targets.body);
            assertTrue(targets.body.contains("\"kind\":\"META_INDEX\",\"id\":\"meta-live\""),
                    targets.body);
            assertTrue(targets.body.contains("\"kind\":\"PHYSICAL_INDEX\",\"id\":\"idx-live\""),
                    targets.body);
            final Response federated = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-live\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"), headers);
            assertEquals(200, federated.status, federated.body);
            assertTrue(federated.body.contains("\"returnedCount\":1"), federated.body);
            assertTrue(federated.body.contains("\"score\":"), federated.body);
            assertFalse(federated.body.contains("idx-live"), federated.body);
            assertTrue(fixture.metaSearchAudit().stream().anyMatch(event ->
                    "PRECOMMIT".equals(event.reasonCode())
                            && "meta-live".equals(event.indexId())
                            && event.payload().isEmpty()));
            assertTrue(fixture.metaSearchAudit().stream().anyMatch(event ->
                    "COMMITTED".equals(event.reasonCode())
                            && event.payload().isEmpty()));
            fixture.metaPostcommitFailure().set(true);
            final Response warning = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-live\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"), headers);
            assertEquals(200, warning.status, warning.body);
            assertTrue(warning.body.contains("\"postcommitAuditWarning\":true"), warning.body);
            fixture.metaPostcommitFailure().set(false);
            final Response injectedMember = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-live\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10,"
                            + "\"physicalIndexId\":\"idx-live\"}"), headers);
            assertEquals(400, injectedMember.status, injectedMember.body);
            final Response unknownGroup = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-unknown\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"), headers);
            assertEquals(404, unknownGroup.status, unknownGroup.body);
            final Response hiddenGroup = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-hidden\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"), headers);
            assertEquals(404, hiddenGroup.status, hiddenGroup.body);
            assertEquals(unknownGroup.body.replace(jsonStringField(unknownGroup.body, "requestId"), "<request>")
                            .replace(jsonStringField(unknownGroup.body, "correlationId"), "<correlation>"),
                    hiddenGroup.body.replace(jsonStringField(hiddenGroup.body, "requestId"), "<request>")
                            .replace(jsonStringField(hiddenGroup.body, "correlationId"), "<correlation>"));
            assertFalse(hiddenGroup.body.contains("pageToken"));

            final Response secondCreate = request(server, "POST", "/v1/indexes",
                    json("{\"indexId\":\"idx-second\",\"displayName\":\"Second\","
                            + "\"ownerSubjectId\":\"" + SUBJECT_ID
                            + "\",\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"), headers);
            final Response secondOpen = request(server, "POST", "/v1/indexes/idx-second:open",
                    new byte[0], headers);
            final Response secondPut = request(server, "POST", "/v1/indexes/idx-second/documents:put",
                    json("{\"externalId\":\"doc-second\",\"documentKey\":\"doc-second\","
                            + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\","
                            + "\"value\":\"alive\"}]}"), headers);
            assertEquals(201, secondCreate.status, secondCreate.body);
            assertEquals(200, secondOpen.status, secondOpen.body);
            assertTrue(secondPut.status < 300, secondPut.body);
            final Response firstWithSecond = request(server, "POST",
                    "/v1/admin/metaindexes/meta-live/members",
                    json("{\"revision\":1,\"incarnationId\":\"" + incarnation
                            + "\",\"physicalIndexId\":\"idx-second\",\"weight\":\"1\"}"), headers);
            assertEquals(200, firstWithSecond.status, firstWithSecond.body);
            final Response controlGroup = request(server, "POST", "/v1/admin/metaindexes",
                    json("{\"id\":\"meta-control\",\"name\":\"Control group\"}"), headers);
            assertEquals(201, controlGroup.status, controlGroup.body);
            final String controlIncarnation = jsonStringField(controlGroup.body, "incarnationId");
            final Response controlWithFirst = request(server, "POST",
                    "/v1/admin/metaindexes/meta-control/members",
                    json("{\"revision\":0,\"incarnationId\":\"" + controlIncarnation
                            + "\",\"physicalIndexId\":\"idx-live\",\"weight\":\"1\"}"), headers);
            final Response controlWithSecond = request(server, "POST",
                    "/v1/admin/metaindexes/meta-control/members",
                    json("{\"revision\":1,\"incarnationId\":\"" + controlIncarnation
                            + "\",\"physicalIndexId\":\"idx-second\",\"weight\":\"1\"}"), headers);
            assertEquals(200, controlWithFirst.status, controlWithFirst.body);
            assertEquals(200, controlWithSecond.status, controlWithSecond.body);
            final Response firstEqualWeight = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-live\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), headers);
            final Response controlEqualWeight = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), headers);
            assertEquals(200, firstEqualWeight.status, firstEqualWeight.body);
            assertEquals(200, controlEqualWeight.status, controlEqualWeight.body);
            assertEquals(federatedScores(firstEqualWeight), federatedScores(controlEqualWeight));
            final Response directFirst = request(server, "POST", "/v1/indexes/idx-live/search",
                    json("{\"query\":\"alive\",\"defaultField\":\"body\",\"offset\":0,\"limit\":1}"),
                    headers);
            final Response directSecond = request(server, "POST", "/v1/indexes/idx-second/search",
                    json("{\"query\":\"alive\",\"defaultField\":\"body\",\"offset\":0,\"limit\":1}"),
                    headers);
            assertEquals(200, directFirst.status, directFirst.body);
            assertEquals(200, directSecond.status, directSecond.body);
            final double firstScore = federatedScores(directFirst).getFirst();
            final double secondScore = federatedScores(directSecond).getFirst();
            assertTrue(secondScore > firstScore,
                    "Fixture must make the second source win before it is reweighted.");
            assertEquals(List.of(secondScore, firstScore), federatedScores(firstEqualWeight));
            final Response controlPageOne = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":1}"), headers);
            final Response controlPageTwo = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":1,\"limit\":1}"), headers);
            assertEquals(200, controlPageOne.status, controlPageOne.body);
            assertEquals(200, controlPageTwo.status, controlPageTwo.body);
            assertEquals(List.of(secondScore), federatedScores(controlPageOne));
            assertEquals(List.of(firstScore), federatedScores(controlPageTwo));
            final Response weighted = request(server, "PUT", "/v1/admin/metaindexes/meta-live/members",
                    json("{\"revision\":2,\"incarnationId\":\"" + incarnation
                            + "\",\"physicalIndexId\":\"idx-second\",\"weight\":\"3\"}"), headers);
            assertEquals(200, weighted.status, weighted.body);
            final Response weightedResult = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-live\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), headers);
            assertEquals(200, weightedResult.status, weightedResult.body);
            assertTrue(firstScore > 3.0d * secondScore,
                    "Fixture must change the winner without reindexing.");
            assertEquals(List.of(firstScore, 3.0d * secondScore), federatedScores(weightedResult));
            final Response weightedPageTwo = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-live\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":1,\"limit\":1}"), headers);
            assertEquals(200, weightedPageTwo.status, weightedPageTwo.body);
            assertEquals(List.of(3.0d * secondScore), federatedScores(weightedPageTwo));
            assertNotEquals(federatedScores(controlEqualWeight), federatedScores(weightedResult));
            final Response controlUnchanged = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), headers);
            assertEquals(federatedScores(controlEqualWeight), federatedScores(controlUnchanged));
            final CatalogMetaIndexRecord visibleDefinition = catalog.requireMetaIndex("meta-control");
            final ArrayList<CatalogMetaIndexMember> withHidden = new ArrayList<>(visibleDefinition.members());
            withHidden.add(new CatalogMetaIndexMember(hiddenPhysical.indexId(),
                    hiddenPhysical.incarnationId(), BigDecimal.ONE));
            catalog.updateMetaIndex("meta-control", visibleDefinition.revision(),
                    current -> current.withMembers(withHidden));
            final Response hiddenEditResult = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), headers);
            assertEquals(200, hiddenEditResult.status, hiddenEditResult.body);
            assertEquals(normalizedHttpBody(controlUnchanged), normalizedHttpBody(hiddenEditResult));
            catalog.updateMetaIndex("meta-control", visibleDefinition.revision() + 1L,
                    current -> current.withMembers(visibleDefinition.members()));
            final Response removedSecond = request(server, "DELETE",
                    "/v1/admin/metaindexes/meta-live/members",
                    json("{\"revision\":3,\"incarnationId\":\"" + incarnation
                            + "\",\"physicalIndexId\":\"idx-second\"}"), headers);
            assertEquals(200, removedSecond.status, removedSecond.body);
            final Response definitionDeleted = request(server, "DELETE", "/v1/admin/metaindexes/meta-live",
                    json("{\"revision\":4,\"incarnationId\":\"" + incarnation
                            + "\",\"confirmDefinitionOnly\":true}"), headers);
            assertEquals(204, definitionDeleted.status, definitionDeleted.body);
            final Response removedGroup = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-live\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"), headers);
            assertEquals(404, removedGroup.status, removedGroup.body);
            final Response liveSearch = request(server, "POST", "/v1/indexes/idx-live/search",
                    json("{\"query\":\"alive\",\"defaultField\":\"body\",\"offset\":0,\"limit\":10}"), headers);
            assertEquals(200, liveSearch.status, liveSearch.body);
            assertTrue(liveSearch.body.contains("\"returnedCount\":1"), liveSearch.body);
            assertTrue(liveSearch.body.contains("\"documentKeyMarker\":\"DOCUMENT_KEY_PRESENT\""),
                    liveSearch.body);
            assertTrue(catalog.containsIndex("idx-live"));
            assertTrue(catalog.containsIndex("idx-second"));
            final Response survivingControl = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), headers);
            assertEquals(200, survivingControl.status, survivingControl.body);
            assertEquals(federatedScores(controlEqualWeight), federatedScores(survivingControl));
            final Path secondConfig = fixture.serverRoot().resolve("indexes/idx-second/index-config.json");
            final Path hiddenConfig = fixture.serverRoot().resolve("idx-second-config-held.json");
            Files.move(secondConfig, hiddenConfig);
            try {
                final Response failedMember = request(server, "POST", "/v1/search",
                        json("{\"metaIndexId\":\"meta-control\",\"query\":\"alive\","
                                + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), headers);
                assertEquals(500, failedMember.status, failedMember.body);
                assertFalse(failedMember.body.contains("\"hits\""), failedMember.body);
                assertFalse(failedMember.body.contains("idx-second"), failedMember.body);
                selectedMemberFailureBody = failedMember.body;
            } finally {
                Files.move(hiddenConfig, secondConfig);
            }
            final Response closeFirst = request(server, "POST", "/v1/indexes/idx-live:close",
                    new byte[0], headers);
            final Response closeSecond = request(server, "POST", "/v1/indexes/idx-second:close",
                    new byte[0], headers);
            assertEquals(200, closeFirst.status, closeFirst.body);
            assertEquals(200, closeSecond.status, closeSecond.body);
            final int auditedBeforeInvalid = fixture.metaSearchAudit().size();
            final Response invalidQuery = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-control\",\"query\":\""
                            + "x".repeat(16_385) + "\",\"defaultField\":\"body\","
                            + "\"offset\":0,\"limit\":1}"), headers);
            assertTrue(invalidQuery.status >= 400, invalidQuery.body);
            assertEquals(auditedBeforeInvalid, fixture.metaSearchAudit().size());
            metaAuditEvidence = List.copyOf(fixture.metaSearchAudit());
        } finally {
            server.service().stop();
            fixture.close();
        }
    }

    @Test
    @SuppressWarnings("PMD.UseTryWithResources") // Stop the HTTP listener before closing its service fixture.
    void searchTargetsKeepFederatedGroupButHidePhysicalWithoutDirectDelegation() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(fixture.serverRoot());
        final CatalogIndexRecord physical = catalog.upsert(new CatalogIndexRecord(
                "idx-search-target", "Physical", "indexes/idx-search-target", "sub-other",
                CatalogIndexState.OPEN, null, "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of()));
        catalog.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-search-target", "inc-proposed", SUBJECT_ID, "Search group", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(
                        physical.indexId(), physical.incarnationId(), BigDecimal.ONE))));
        final IdentityRepositorySnapshot base = fixture.identity().load();
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-http", true, "HTTP Role", null, List.of(IdentityPermission.INDEX_READ));
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                base.repositoryId(), base.sequence(), base.subjects(), base.groups(), List.of(role),
                base.apiKeyCredentials(), base.localPasswordCredentials(), base.externalProviders(),
                base.externalMappings());
        final SubjectSession session = new SubjectSession(
                "session-targets", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "test-api",
                CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-http"), List.of(), Set.of(IdentityPermission.INDEX_READ));
        final MetaIndexAdministrationService administration = new MetaIndexAdministrationService(
                catalog, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> false, event -> { }, CLOCK);
        final TestServer server = startMetaIndexServer(
                fixture, snapshot, session, administration, new AtomicInteger(), new AtomicInteger());
        try {
            final Response targets = request(server, "GET", "/v1/search-targets", null, Map.of());
            assertEquals(200, targets.status, targets.body);
            assertTrue(targets.body.contains("\"kind\":\"META_INDEX\",\"id\":\"meta-search-target\""),
                    targets.body);
            assertFalse(targets.body.contains("idx-search-target"), targets.body);
            final Response legacy = request(server, "GET", "/v1/indexes", null, Map.of());
            assertEquals(200, legacy.status, legacy.body);
            assertEquals("{\"indexes\":[]}", legacy.body);
            final Response direct = request(server, "POST", "/v1/indexes/idx-search-target/search",
                    json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":0,\"limit\":1}"),
                    Map.of());
            final Response unknown = request(server, "POST", "/v1/indexes/idx-unknown/search",
                    json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":0,\"limit\":1}"),
                    Map.of());
            assertEquals(404, direct.status, direct.body);
            assertEquals(direct.body.replace(jsonStringField(direct.body, "requestId"), "<request>"),
                    unknown.body.replace(jsonStringField(unknown.body, "requestId"), "<request>"));
            server.service().stop();
            final IdentityRoleRecord delegatedRole = new IdentityRoleRecord(
                    "role-http", true, "HTTP Role", null,
                    List.of(IdentityPermission.INDEX_READ, IdentityPermission.INDEX_SEARCH_DIRECT));
            final IdentityRepositorySnapshot delegatedSnapshot = new IdentityRepositorySnapshot(
                    base.repositoryId(), base.sequence(), base.subjects(), base.groups(), List.of(delegatedRole),
                    base.apiKeyCredentials(), base.localPasswordCredentials(), base.externalProviders(),
                    base.externalMappings());
            final SubjectSession delegatedSession = new SubjectSession(
                    "session-delegated", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "test-api",
                    CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "PUBLIC", 0, List.of(),
                    "ORDINARY", 0, List.of("role-http"), List.of(),
                    Set.of(IdentityPermission.INDEX_READ, IdentityPermission.INDEX_SEARCH_DIRECT));
            final TestServer delegatedServer = startMetaIndexServer(
                    fixture, delegatedSnapshot, delegatedSession, administration,
                    new AtomicInteger(), new AtomicInteger());
            try {
                final Response delegatedTargets = request(
                        delegatedServer, "GET", "/v1/search-targets", null, Map.of());
                assertEquals(200, delegatedTargets.status, delegatedTargets.body);
                assertTrue(delegatedTargets.body.contains("\"kind\":\"PHYSICAL_INDEX\","),
                        delegatedTargets.body);
                assertTrue(delegatedTargets.body.contains("idx-search-target"), delegatedTargets.body);
                final Response delegatedInventory = request(
                        delegatedServer, "GET", "/v1/indexes", null, Map.of());
                assertEquals("{\"indexes\":[]}", delegatedInventory.body);
            } finally {
                delegatedServer.service().stop();
            }
        } finally {
            server.service().stop();
            fixture.close();
        }
    }

    @Test
    @SuppressWarnings("PMD.UseTryWithResources") // The listener must stop before its shared fixture closes.
    void revokedDelegationWithinSessionKeepsTwoMemberFederatedSearch() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final IdentityRepositorySnapshot delegated = metaAdministrationSnapshot(fixture.identity().load());
        fixture.identity().store(delegated);
        final AtomicReference<IdentityRepositorySnapshot> currentSnapshot = new AtomicReference<>(delegated);
        final SubjectSession initial = new SubjectSession(
                "session-live-revocation", SUBJECT_ID, "default", AuthenticationMethod.API_KEY,
                "test-api", CLOCK.instant(), CLOCK.instant().plusSeconds(3600), "PUBLIC", 0,
                List.of(), "ORDINARY", 0, List.of("role-http"), List.of(),
                Set.copyOf(delegated.roles().getFirst().permissions()));
        final AtomicReference<SubjectSession> currentSession = new AtomicReference<>(initial);
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(fixture.serverRoot());
        final MetaIndexAdministrationService administration = new MetaIndexAdministrationService(
                catalog, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> false, event -> { }, CLOCK);
        final TestServer server = startMetaIndexServer(
                fixture, delegated, initial, administration, new AtomicInteger(), new AtomicInteger(),
                null, CLOCK, currentSession::get, currentSnapshot::get, fixture.searchService());
        try {
            for (final String id : List.of("idx-revoke-a", "idx-revoke-b")) {
                final Response created = request(server, "POST", "/v1/indexes",
                        json("{\"indexId\":\"" + id + "\",\"displayName\":\"Visible\","
                                + "\"ownerSubjectId\":\"" + SUBJECT_ID
                                + "\",\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"), Map.of());
                final Response opened = request(server, "POST", "/v1/indexes/" + id + ":open",
                        new byte[0], Map.of());
                final Response indexed = request(server, "POST", "/v1/indexes/" + id + "/documents:put",
                        json("{\"externalId\":\"doc-" + id + "\",\"documentKey\":\"doc-" + id + "\","
                                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\","
                                + "\"value\":\"shared\"}]}"), Map.of());
                assertEquals(201, created.status, created.body);
                assertEquals(200, opened.status, opened.body);
                assertTrue(indexed.status < 300, indexed.body);
            }
            final CatalogIndexRecord a = catalog.requireIndex("idx-revoke-a");
            final CatalogIndexRecord b = catalog.requireIndex("idx-revoke-b");
            final CatalogIndexRecord hidden = catalog.upsert(new CatalogIndexRecord(
                    "idx-revoke-c", "Hidden", "indexes/idx-revoke-c", "sub-hidden",
                    CatalogIndexState.OPEN, null, b.configFingerprint(),
                    new CatalogSecurityDescriptor(new CatalogConfidentialityDescriptor("SECRET", 1, List.of()),
                            b.security().integrity(), b.security().conflict(),
                            new IndexAuthorizationDescriptor(List.of(),
                                    b.security().authorization().existenceHidingMode(),
                                    b.security().authorization().acceptedAuthenticationPolicy(),
                                    new ConfidentialityPolicy(true, ConfidentialityReadRule.NO_READ_UP,
                                            ConfidentialityWriteRule.NO_WRITE_DOWN,
                                            CompartmentRule.REQUIRE_ALL, "SECRET", 1, List.of()),
                                    b.security().authorization().integrityPolicy(),
                                    b.security().authorization().conflictPolicy())),
                    b.termHashDerivation(), b.profileRefs(), b.pipelineRefs()));
            catalog.createMetaIndex(new CatalogMetaIndexRecord(
                    "meta-revoke", "inc-proposed", SUBJECT_ID, "Revocation", "", 0L, 1,
                    List.of(new CatalogMetaIndexMember(a.indexId(), a.incarnationId(), BigDecimal.ONE),
                            new CatalogMetaIndexMember(b.indexId(), b.incarnationId(), BigDecimal.ONE),
                            new CatalogMetaIndexMember(hidden.indexId(), hidden.incarnationId(), BigDecimal.ONE))));
            final String directPath = "/v1/indexes/idx-revoke-a/search";
            final byte[] directBody = json("{\"query\":\"shared\",\"defaultField\":\"body\","
                    + "\"offset\":0,\"limit\":2}");
            assertEquals(200, request(server, "POST", directPath, directBody, Map.of()).status);
            final Response initialTargets = request(server, "GET", "/v1/search-targets", null, Map.of());
            assertTrue(initialTargets.body.contains("idx-revoke-a"), initialTargets.body);
            assertTrue(initialTargets.body.contains("meta-revoke"), initialTargets.body);
            assertFalse(initialTargets.body.contains("idx-revoke-c"), initialTargets.body);

            final ArrayList<IdentityPermission> remaining = new ArrayList<>(
                    delegated.roles().getFirst().permissions());
            remaining.remove(IdentityPermission.INDEX_SEARCH_DIRECT);
            final IdentityRoleRecord role = new IdentityRoleRecord(
                    "role-http", true, "HTTP Role", null, remaining);
            final IdentityRepositorySnapshot revoked = new IdentityRepositorySnapshot(
                    delegated.repositoryId(), delegated.sequence() + 1L, delegated.subjects(), delegated.groups(),
                    List.of(role), delegated.apiKeyCredentials(), delegated.localPasswordCredentials(),
                    delegated.externalProviders(), delegated.externalMappings());
            fixture.identity().store(revoked);
            currentSnapshot.set(revoked);
            currentSession.set(new SubjectSession(
                    initial.sessionId(), SUBJECT_ID, "default", AuthenticationMethod.API_KEY,
                    "test-api", initial.startedAt(), initial.expiresAt(), "PUBLIC", 0,
                    List.of(), "ORDINARY", 0, List.of("role-http"), List.of(), Set.copyOf(remaining)));
            final Response targets = request(server, "GET", "/v1/search-targets", null, Map.of());
            assertEquals(200, targets.status, targets.body);
            assertTrue(targets.body.contains("meta-revoke"), targets.body);
            assertFalse(targets.body.contains("idx-revoke-a"), targets.body);
            assertFalse(targets.body.contains("idx-revoke-b"), targets.body);
            assertFalse(targets.body.contains("idx-revoke-c"), targets.body);
            final Response denied = request(server, "POST", directPath, directBody, Map.of());
            final Response unknown = request(server, "POST", "/v1/indexes/idx-unknown/search",
                    directBody, Map.of());
            assertEquals(404, denied.status, denied.body);
            assertEquals(denied.body.replace(jsonStringField(denied.body, "requestId"), "<request>"),
                    unknown.body.replace(jsonStringField(unknown.body, "requestId"), "<request>"));
            final Response federated = request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-revoke\",\"query\":\"shared\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of());
            assertEquals(200, federated.status, federated.body);
            assertTrue(federated.body.contains("\"returnedCount\":2"), federated.body);
            assertEquals(2, federatedScores(federated).size());
            assertFalse(federated.body.contains("idx-revoke-c"), federated.body);
            assertFalse(Files.exists(fixture.serverRoot().resolve("indexes/idx-revoke-c")));
            currentSession.set(null);
            assertEquals(401, request(server, "GET", "/v1/search-targets", null, Map.of()).status);
            assertEquals(401, request(server, "POST", "/v1/search",
                    json("{\"metaIndexId\":\"meta-revoke\",\"query\":\"shared\","
                            + "\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"), Map.of()).status);
        } finally {
            server.service().stop();
            fixture.close();
        }
    }

    private TestServer startMetaIndexServer(
            final ConcreteHttpFixture fixture,
            final IdentityRepositorySnapshot snapshot,
            final SubjectSession session,
            final MetaIndexAdministrationService administration,
            final AtomicInteger streamedWrites,
            final AtomicInteger sourceWrites) {
        return startMetaIndexServer(fixture, snapshot, session, administration,
                streamedWrites, sourceWrites, null);
    }

    private TestServer startMetaIndexServer(
            final ConcreteHttpFixture fixture,
            final IdentityRepositorySnapshot snapshot,
            final SubjectSession session,
            final MetaIndexAdministrationService administration,
            final AtomicInteger streamedWrites,
            final AtomicInteger sourceWrites,
            final SearchBrowserBinding browserBinding) {
        return startMetaIndexServer(fixture, snapshot, session, administration,
                streamedWrites, sourceWrites, browserBinding, CLOCK);
    }

    @SuppressWarnings("PMD.DoNotUseThreads") // The test listener needs its own bounded virtual-thread executor.
    private TestServer startMetaIndexServer(
            final ConcreteHttpFixture fixture,
            final IdentityRepositorySnapshot snapshot,
            final SubjectSession session,
            final MetaIndexAdministrationService administration,
            final AtomicInteger streamedWrites,
            final AtomicInteger sourceWrites,
            final SearchBrowserBinding browserBinding,
            final Clock testClock) {
        return startMetaIndexServer(fixture, snapshot, session, administration,
                streamedWrites, sourceWrites, browserBinding, testClock,
                () -> session, () -> snapshot, fixture.searchService());
    }

    @SuppressWarnings("PMD.DoNotUseThreads") // The test listener needs its own bounded virtual-thread executor.
    private TestServer startMetaIndexServer(
            final ConcreteHttpFixture fixture,
            final IdentityRepositorySnapshot snapshot,
            final SubjectSession session,
            final MetaIndexAdministrationService administration,
            final AtomicInteger streamedWrites,
            final AtomicInteger sourceWrites,
            final SearchBrowserBinding browserBinding,
            final Clock testClock,
            final Supplier<SubjectSession> sessionSource,
            final HttpIdentitySnapshotSource snapshotSource,
            final org.egothor.server.internal.search.ServerSearchService federatedSearch) {
        final HttpTransportLimits limits = HttpTransportLimits.defaults();
        final ActiveRequestRegistry activeRequests = new ActiveRequestRegistry(testClock);
        final HttpTransportRouter router = new HttpTransportRouter(limits, activeRequests);
        final HttpIndexOperationGate gate = new HttpIndexOperationGate(limits.maxActiveOperationsPerIndex());
        final HttpConcurrencyLimiter limiter = new HttpConcurrencyLimiter(limits);
        final SearchAuthorizationRefresh searchAuthority = new SearchAuthorizationRefresh(
                fixture.identity()::load, testClock, (binding, at) -> true);
        final SearchConflictAuthority conflicts = new SearchConflictAuthority(2);
        final IndexCatalogRegistry physicalCatalog = new IndexCatalogRegistry(fixture.serverRoot());
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                physicalCatalog, new IndexAuthorizationService(), conflicts, (binding, at) -> true, indexId -> true);
        final PhysicalIndexConflictGate physicalConflict = new PhysicalIndexConflictGate(
                physicalCatalog, fixture.identity()::load, new IndexAuthorizationService(), conflicts,
                (binding, at) -> false,
                new org.egothor.server.internal.index.IndexSecurityMutationAccess(
                        fixture.serverRoot(), physicalCatalog), testClock);
        final FederatedSearchCoordinator coordinator = new FederatedSearchCoordinator(
                selection, federatedSearch, searchAuthority, testClock, 2, 4, 2,
                limits.maxSearchHits());
        fixture.coordinators().add(coordinator);
        final DocumentMutationStreamingWriter documentWriter =
                new DocumentMutationStreamingWriter(fixture.documentMutationService());
        final DocumentSourceStreamingWriter sourceWriter =
                new DocumentSourceStreamingWriter(fixture.documentMutationService());
        final EgothorHttpApi api = new EgothorHttpApi(
                (exchange, identity) -> {
                    final SubjectSession activeSession = sessionSource.get();
                    if (activeSession == null) {
                        return HttpTransportAuthenticator.AuthenticationOutcome.unauthenticated();
                    }
                    return browserBinding != null
                            && "/v1/search".equals(exchange.getRequestURI().getPath())
                                    ? HttpTransportAuthenticator.AuthenticationOutcome.authenticated(
                                            activeSession, browserBinding)
                                    : HttpTransportAuthenticator.AuthenticationOutcome.authenticated(activeSession);
                },
                snapshotSource, fixture.operationalFacade(), fixture.applicationFacade(),
                (indexId, document, context) -> {
                    streamedWrites.incrementAndGet();
                    return documentWriter.write(indexId, document, context);
                },
                (indexId, document, context) -> {
                    sourceWrites.incrementAndGet();
                    return sourceWriter.write(indexId, document, context);
                },
                gate, limiter, activeRequests, limits, testClock,
                BrowserSessionStore.disabled(), configuration(), RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY,
                new MetaIndexAdministrationHttpFacade(administration, testClock),
                fixture.documentMutationService(),
                fixture.governanceService(),
                selection,
                new MetaIndexSearchHttpFacade(coordinator, limits, federatedSearch.limits(), testClock,
                        ServerSearchAuditSink.durable(event -> {
                            if (fixture.metaPostcommitFailure().get()
                                    && "COMMITTED".equals(event.reasonCode())) {
                                throw new IllegalStateException("Controlled postcommit audit failure.");
                            }
                            fixture.metaSearchAudit().add(event);
                        })), physicalConflict);
        api.register(router);
        final HttpTransportService service = new HttpTransportService(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), router,
                Thread.ofVirtual().name("test-meta-http-", 0).factory());
        service.start(new ServerRuntimeContext(configuration(), Logger.getLogger("test-meta-http")));
        return new TestServer(service, gate, limiter, activeRequests);
    }

    private static IdentityRepositorySnapshot metaAdministrationSnapshot(final IdentityRepositorySnapshot base) {
        final ArrayList<IdentityPermission> permissions = new ArrayList<>(base.roles().getFirst().permissions());
        permissions.add(IdentityPermission.META_INDEX_MANAGE);
        permissions.add(IdentityPermission.INDEX_SEARCH_DIRECT);
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-http", true, "HTTP Role", null, permissions);
        return new IdentityRepositorySnapshot(base.repositoryId(), base.sequence(), base.subjects(), base.groups(),
                List.of(role), base.apiKeyCredentials(), base.localPasswordCredentials(), base.externalProviders(),
                base.externalMappings());
    }

    @Test
    void listenerStartsStopsAndReturnsUniformErrorEnvelope() throws IOException {
        final TestServer server = startServer(new FakeOperationalFacade(), new RecordingWriter(), HttpTransportLimits.defaults());

        final Response response = request(server, "GET", "/missing", null, Map.of("X-Correlation-Id", "CUSTOMER-123"));

        assertEquals(404, response.status);
        assertTrue(response.body.contains("\"error\""));
        assertTrue(response.body.contains("\"requestId\""));
        assertTrue(response.body.contains("\"correlationId\":\"CUSTOMER-123\""));
        assertFalse(response.body.contains("Exception"));
        assertEquals(InternalServiceState.RUNNING, server.service.state());
        server.service.stop();
        assertEquals(InternalServiceState.STOPPED, server.service.state());
    }

    @Test
    void authenticationAndHiddenDiagnosticsUseSafeEnvelope() throws IOException {
        final FakeOperationalFacade facade = new FakeOperationalFacade();
        facade.indexDiagnosticsResult = denied(OperationalAction.INDEX_DIAGNOSTICS_READ);
        final TestServer server = startServer(facade, new RecordingWriter(), HttpTransportLimits.defaults());

        final Response unauthenticated = request(
                server,
                "GET",
                "/v1/operations/diagnostics/server",
                null,
                Map.of());
        final Response hidden = request(
                server,
                "GET",
                "/v1/indexes/idx-secret/diagnostics",
                null,
                authHeaders());

        assertEquals(401, unauthenticated.status);
        assertTrue(unauthenticated.body.contains("UNAUTHENTICATED"));
        assertEquals(404, hidden.status);
        assertTrue(hidden.body.contains("INDEX_UNAVAILABLE"));
        assertFalse(hidden.body.contains("idx-secret"));
        server.service.stop();
    }

    @Test
    void serverOperationalDenialsReturnForbidden() throws IOException {
        final FakeOperationalFacade facade = new FakeOperationalFacade();
        facade.serverDiagnosticsResult = denied(OperationalAction.SERVER_DIAGNOSTICS_READ, "server");
        facade.readinessResult = denied(OperationalAction.READINESS_READ, "server");
        final TestServer server = startServer(facade, new RecordingWriter(), HttpTransportLimits.defaults());
        try {
            for (final String path : List.of("/v1/operations/diagnostics/server", "/v1/health/ready?details=true")) {
                final Response response = request(server, "GET", path, null, authHeaders());

                assertEquals(403, response.status, response.body);
                assertTrue(response.body.contains("AUTHORIZATION_DENIED"), response.body);
                assertFalse(response.body.contains("components"), response.body);
            }
        } finally {
            server.service.stop();
        }
    }

    @Test
    void gzipNdjsonStreamingIndexesPerDocumentWithoutRawEcho() throws IOException {
        final RecordingWriter writer = new RecordingWriter();
        final TestServer server = startServer(new FakeOperationalFacade(), writer, HttpTransportLimits.defaults());
        final String body = "{\"externalId\":\"doc-1\",\"documentKey\":\"doc-stream-a\","
                + "\"fields\":[{\"name\":\"title\",\"type\":\"TEXT\",\"value\":\"secret text\"}]}\n"
                + "{\"externalId\":\"doc-2\",\"documentKey\":\"doc-stream-b\","
                + "\"fields\":[{\"name\":\"title\",\"type\":\"TEXT\",\"value\":\"second text\"}]}\n";

        final Response response = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/documents:stream",
                gzip(body),
                authHeaders("Content-Encoding", "gzip"));

        assertEquals(202, response.status);
        assertTrue(response.body.contains("\"commitUnit\":\"PER_DOCUMENT\""));
        assertTrue(response.body.contains("\"acceptedCount\":2"));
        assertFalse(response.body.contains("secret text"));
        assertEquals(2, writer.count.get());
        server.service.stop();
    }

    @Test
    void indexFromSourceRouteRequiresAuthenticationAndUsesApplicationBoundary() throws IOException {
        final FakeApplicationFacade application = new FakeApplicationFacade();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                application,
                new RecordingWriter(),
                new RecordingSourceWriter(),
                HttpTransportLimits.defaults());
        final byte[] body = json("{\"documentServerToken\":\"bounded-token\","
                + "\"sources\":[{\"sourceKey\":\"repo-doc:docs/example.md\",\"fileEntryId\":\"fle-main\"}]"
                + "}");

        final Response unauthenticated = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/documents:index-from-source",
                body,
                Map.of());
        final Response accepted = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/documents:index-from-source",
                body,
                authHeaders());

        assertEquals(401, unauthenticated.status, unauthenticated.body);
        assertEquals(207, accepted.status, accepted.body);
        assertTrue(accepted.body.contains("\"status\":\"COMPLETED\""));
        assertFalse(accepted.body.contains("bounded-token"));
        assertFalse(accepted.body.contains("repo-doc:docs/example.md"));
        assertEquals(1, application.calls.get());
        server.service.stop();
    }

    @Test
    void sourceStreamAcceptsValidFramesAndGzipWithoutRawEcho() throws IOException {
        final RecordingSourceWriter sourceWriter = new RecordingSourceWriter();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                new RecordingWriter(),
                sourceWriter,
                HttpTransportLimits.defaults());
        final byte[] first = "secret source one".getBytes(StandardCharsets.UTF_8);
        final byte[] second = "secret source two".getBytes(StandardCharsets.UTF_8);
        final byte[] body = sourceStream(
                sourceDescriptor("rec-1", "https://docs.example.test/a%20one.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", first.length),
                first,
                sourceDescriptor("rec-2", "https://docs.example.test/two.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", second.length),
                second);

        final Response response = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/document-sources:stream",
                gzip(body),
                authHeaders("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE, "Content-Encoding", "gzip"));

        assertEquals(202, response.status, response.body);
        assertTrue(response.body.contains("\"commitUnit\":\"PER_DOCUMENT\""));
        assertTrue(response.body.contains("\"acceptedCount\":2"));
        assertTrue(response.body.contains("\"acceptedBytes\":34"));
        assertFalse(response.body.contains("secret source"));
        assertEquals(2, sourceWriter.count.get());
        assertEquals(List.of("rec-1", "rec-2"), List.copyOf(sourceWriter.clientRecordIds));
        server.service.stop();
    }

    @Test
    void sourceStreamRejectsUnsupportedMediaTypeBeforeParsing() throws IOException {
        final RecordingSourceWriter sourceWriter = new RecordingSourceWriter();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                new RecordingWriter(),
                sourceWriter,
                HttpTransportLimits.defaults());

        final Response response = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/document-sources:stream",
                new byte[] {'x'},
                authHeaders("Content-Type", "application/octet-stream"));

        assertEquals(415, response.status, response.body);
        assertTrue(response.body.contains("UNSUPPORTED_MEDIA_TYPE"));
        assertEquals(0, sourceWriter.count.get());
        server.service.stop();
    }

    @Test
    void sourceStreamRejectsMalformedTruncatedDuplicateAndOversizedFramesSafely() throws IOException {
        final HttpTransportLimits limits = new HttpTransportLimits(
                4096, 4096, 2048, 24, 4, 1024, 4, 2, 4, 1, 10, 100, 8, 1000, 1);
        final RecordingSourceWriter sourceWriter = new RecordingSourceWriter();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                new RecordingWriter(),
                sourceWriter,
                limits);
        final byte[] payload = "accepted-before-failure".getBytes(StandardCharsets.UTF_8);
        final String descriptor = sourceDescriptor(
                "rec-ok",
                "https://docs.example.test/ok.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                payload.length);
        final byte[] duplicate = sourceStream(
                descriptor,
                payload,
                descriptor,
                payload);
        final byte[] truncatedPayload = sourceStream(
                descriptor,
                payload);
        final byte[] truncatedCopy = java.util.Arrays.copyOf(truncatedPayload, truncatedPayload.length - 3);
        final byte[] malformedMagic = new byte[] {'B', 'A', 'D', '!', 1, '\n'};
        final byte[] oversized = sourceStream(
                sourceDescriptor("rec-big", "https://docs.example.test/big.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", 25),
                "0123456789012345678901234".getBytes(StandardCharsets.UTF_8));

        final Response duplicateResponse = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/document-sources:stream",
                duplicate,
                authHeaders("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE));
        final Response truncatedResponse = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/document-sources:stream",
                truncatedCopy,
                authHeaders("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE));
        final Response magicResponse = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/document-sources:stream",
                malformedMagic,
                authHeaders("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE));
        final Response oversizedResponse = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/document-sources:stream",
                oversized,
                authHeaders("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE));

        assertEquals(207, duplicateResponse.status, duplicateResponse.body);
        assertTrue(duplicateResponse.body.contains("DUPLICATE_RECORD"));
        assertTrue(duplicateResponse.body.contains("\"acceptedCount\":1"));
        assertEquals(400, truncatedResponse.status, truncatedResponse.body);
        assertTrue(truncatedResponse.body.contains("TRUNCATED_STREAM"));
        assertTrue(truncatedResponse.body.contains("\"acceptedCount\":0"));
        assertEquals(400, magicResponse.status, magicResponse.body);
        assertTrue(magicResponse.body.contains("MALFORMED_FRAME"));
        assertEquals(413, oversizedResponse.status, oversizedResponse.body);
        assertTrue(oversizedResponse.body.contains("DOCUMENT_TOO_LARGE"));
        assertFalse(duplicateResponse.body.contains("accepted-before-failure"));
        assertFalse(truncatedResponse.body.contains("accepted-before-failure"));
        server.service.stop();
    }

    @Test
    void streamingUncompressedLimitFailsClosed() throws IOException {
        final HttpTransportLimits limits = new HttpTransportLimits(
                4096, 4096, 32, 1024, 4, 1024, 4, 2, 4, 1, 10, 100, 8, 1000, 1);
        final TestServer server = startServer(new FakeOperationalFacade(), new RecordingWriter(), limits);
        final String body = "{\"externalId\":\"doc-1\",\"documentKey\":\"doc-stream-limit\","
                + "\"fields\":[{\"name\":\"title\",\"type\":\"TEXT\",\"value\":\"long-long-long-long\"}]}\n";

        final Response response = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/documents:stream",
                body.getBytes(StandardCharsets.UTF_8),
                authHeaders());

        assertEquals(413, response.status);
        assertTrue(response.body.contains("BODY_TOO_LARGE"));
        assertFalse(response.body.contains("long-long"));
        server.service.stop();
    }

    @Test
    void fsckDrainRejectsWhileReadIsActive() throws IOException {
        final FakeOperationalFacade facade = new FakeOperationalFacade();
        final HttpTransportLimits limits = new HttpTransportLimits(
                4096, 4096, 4096, 1024, 4, 1024, 4, 2, 4, 1, 10, 100, 8, 1000, 1);
        final TestServer server = startServer(facade, new RecordingWriter(), limits);
        try (HttpIndexOperationGate.OperationLease read = server.gate.beginRead("idx-busy")) {
            assertTrue(read.accepted());
            final Response response = request(server, "POST", "/v1/indexes/idx-busy/fsck", new byte[0], authHeaders());

            assertEquals(409, response.status);
            assertTrue(response.body.contains("OPERATION_BUSY"));
            assertEquals(0, facade.fsckCalls.get());
        } finally {
            server.service.stop();
        }
    }

    @Test
    void routeFamiliesUseUniformEnvelopeAndApplicationFacade() throws IOException {
        final FakeApplicationFacade application = new FakeApplicationFacade();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                application,
                new RecordingWriter(),
                HttpTransportLimits.defaults());

        assertEquals(200, request(server, "GET", "/v1/session/current", null, authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/document-server/tokens", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET",
                "/v1/document-server/domains/domain-a/permission-policy", null, authHeaders()).status);
        assertEquals(200, request(server, "POST",
                "/v1/document-server/domains/domain-a/permission-policy", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/indexes", null, authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/indexes", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/indexes/idx-a:open", new byte[0], authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/indexes/idx-a:close", new byte[0], authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/indexes/idx-a/auto-start",
                json("{\"autoStart\":true}"), authHeaders()).status);
        assertEquals(202, request(server, "POST", "/v1/indexes/idx-a/documents:put", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/indexes/idx-a/search", json("{\"query\":\"redacted\"}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/indexes/idx-a/delete-by-query", json("{}"), authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/security/subjects", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/subjects", null, authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/subjects:disable", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/subjects:update-security", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/session-assurance-policies", json("{}"), authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/security/groups", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/groups", null, authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/groups:disable", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/groups:add-subject", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/groups:remove-subject", json("{}"), authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/security/roles", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/roles", null, authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/roles:disable", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/roles:update-permissions", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/roles:assign", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/roles:revoke", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/permissions", null, authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/external-bindings", null, authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/security/external-bindings", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/external-bindings:update", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/external-bindings:disable", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/external-enrollment-policies",
                null, authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/security/external-enrollment-policies",
                json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/external-enrollment-policies:update",
                json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/external-enrollment-policies:disable",
                json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/external-enrollments",
                null, authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/external-enrollments:approve",
                json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/external-enrollments:reject",
                json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/external-enrollments:expire",
                json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/external-enrollments:simulate",
                json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/audit-events?limit=2", null, authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/indexes", null, authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/indexes:transfer-owner", json("{\"indexId\":\"idx-test\"}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/indexes:grant-acl", json("{\"indexId\":\"idx-test\"}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/indexes:revoke-acl", json("{\"indexId\":\"idx-test\"}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/indexes:update-confidentiality", json("{\"indexId\":\"idx-test\"}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/indexes:update-integrity", json("{\"indexId\":\"idx-test\"}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/indexes:update-level-registries", json("{\"indexId\":\"idx-test\"}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/indexes:update-conflict", json("{\"indexId\":\"idx-test\"}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/indexes:update-accepted-authentication", json("{\"indexId\":\"idx-test\"}"), authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/key-providers", null, authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/keys", null, authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/keys/own", null, authHeaders()).status);
        assertEquals(200, request(server, "GET", "/v1/security/api-keys", null, authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/security/api-keys:issue", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/api-keys:disable", json("{}"), authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/security/keys:generate", json("{}"), authHeaders()).status);
        assertEquals(201, request(server, "POST", "/v1/security/keys:import", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/keys:assign", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/keys:disable-own", json("{}"), authHeaders()).status);
        assertEquals(200, request(server, "POST", "/v1/security/keys:delete-own", json("{}"), authHeaders()).status);
        assertTrue(application.calls.get() >= 49);
        server.service.stop();
    }

    @Test
    void documentServerTokenRequestRejectsCallerAuthoredClaims() {
        final String[] forbiddenFields = {
                "sub",
                "clr",
                "cmp",
                "itg",
                "aal",
                "amr",
                "pfp",
                "agen",
                "krf",
                "sid",
                "ctx",
                "kid"
        };

        for (final String field : forbiddenFields) {
            final Map<String, Object> object = HttpTransportJson.parseObject(
                    "{\"domainIds\":[\"default\"],\"permissions\":[\"DOCUMENT_READ_CURRENT\"],\""
                            + field
                            + "\":\"caller-value\"}");
            assertThrows(
                    IllegalArgumentException.class,
                    () -> ServiceBackedHttpApplicationFacade.documentServerTokenRequest(object),
                    field);
        }
    }

    @Test
    void documentServerTokenRequestAcceptsOnlyDocumentPermissionsAndConfiguredAudience() {
        final Map<String, Object> valid = HttpTransportJson.parseObject(
                "{\"permissions\":[\"DOCUMENT_READ_CURRENT\","
                        + "\"DOCUMENT_INDEX_FROM_SOURCE\","
                        + "\"DOCUMENT_MATERIALIZE_RESULT\"],"
                        + "\"ttlSeconds\":600,"
                        + "\"audience\":\"egothor-document-server\"}");
        final Map<String, Object> invalidPermission = HttpTransportJson.parseObject(
                "{\"domainIds\":[\"default\"],\"permissions\":[\"INDEX_READ\"]}");
        final Map<String, Object> invalidDomain = HttpTransportJson.parseObject(
                "{\"domainIds\":[\"domain-a\"],\"permissions\":[\"DOCUMENT_READ_CURRENT\"]}");

        final DocumentServerTokenIssueRequest request =
                ServiceBackedHttpApplicationFacade.documentServerTokenRequest(valid);
        assertEquals(DocumentServerTokenIssuerService.DEFAULT_AUDIENCE, request.audience());
        assertEquals(List.of(DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN), request.domainIds());
        assertTrue(request.permissions().contains(IdentityPermission.DOCUMENT_READ_CURRENT));
        assertTrue(request.permissions().contains(IdentityPermission.DOCUMENT_INDEX_FROM_SOURCE));
        assertTrue(request.permissions().contains(IdentityPermission.DOCUMENT_MATERIALIZE_RESULT));
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceBackedHttpApplicationFacade.documentServerTokenRequest(invalidPermission));
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceBackedHttpApplicationFacade.documentServerTokenRequest(invalidDomain));
    }

    @Test
    void documentServerPermissionPolicyRequestIsClosedAndBounded() {
        final Map<String, Object> valid = HttpTransportJson.parseObject(
                "{\"domainId\":\"domain-a\",\"enabled\":true,\"grants\":[{"
                        + "\"principalType\":\"SUBJECT\","
                        + "\"principalId\":\"sub-11111111-1111-1111-1111-111111111111\","
                        + "\"enabled\":true,"
                        + "\"permissions\":[\"DOCUMENT_READ_CURRENT\"]}]}");
        final Map<String, Object> mismatch = HttpTransportJson.parseObject(
                "{\"domainId\":\"domain-b\",\"grants\":[{"
                        + "\"principalType\":\"SUBJECT\","
                        + "\"principalId\":\"sub-11111111-1111-1111-1111-111111111111\","
                        + "\"permissions\":[\"DOCUMENT_READ_CURRENT\"]}]}");
        final Map<String, Object> invalidPermission = HttpTransportJson.parseObject(
                "{\"grants\":[{\"principalType\":\"SUBJECT\","
                        + "\"principalId\":\"sub-11111111-1111-1111-1111-111111111111\","
                        + "\"permissions\":[\"INDEX_READ\"]}]}");
        final Map<String, Object> injectedClaim = HttpTransportJson.parseObject(
                "{\"policyFingerprint\":\"caller\",\"grants\":[{\"principalType\":\"SUBJECT\","
                        + "\"principalId\":\"sub-11111111-1111-1111-1111-111111111111\","
                        + "\"permissions\":[\"DOCUMENT_READ_CURRENT\"]}]}");
        final Map<String, Object> duplicatePermission = HttpTransportJson.parseObject(
                "{\"grants\":[{\"principalType\":\"SUBJECT\","
                        + "\"principalId\":\"sub-11111111-1111-1111-1111-111111111111\","
                        + "\"permissions\":[\"DOCUMENT_READ_CURRENT\",\"DOCUMENT_READ_CURRENT\"]}]}");

        final ServiceBackedHttpApplicationFacade.DocumentServerPermissionPolicyRequest request =
                ServiceBackedHttpApplicationFacade.documentServerPermissionPolicyRequest("domain-a", valid);

        assertEquals(1, request.grants().size());
        assertThrows(IllegalArgumentException.class,
                () -> ServiceBackedHttpApplicationFacade.documentServerPermissionPolicyRequest("domain-a", mismatch));
        assertThrows(IllegalArgumentException.class,
                () -> ServiceBackedHttpApplicationFacade.documentServerPermissionPolicyRequest(
                        "domain-a",
                        invalidPermission));
        assertThrows(IllegalArgumentException.class,
                () -> ServiceBackedHttpApplicationFacade.documentServerPermissionPolicyRequest(
                        "domain-a",
                        injectedClaim));
        assertThrows(IllegalArgumentException.class,
                () -> ServiceBackedHttpApplicationFacade.documentServerPermissionPolicyRequest(
                        "domain-a",
                        duplicatePermission));
    }

    @Test
    void auditReadRouteEnforcesLimitContractAtHttpBoundary() throws IOException {
        final FakeApplicationFacade application = new FakeApplicationFacade();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                application,
                new RecordingWriter(),
                HttpTransportLimits.defaults());

        final Response defaultLimit = request(server, "GET", "/v1/security/audit-events", null, authHeaders());
        final Response lowerBound = request(server, "GET", "/v1/security/audit-events?limit=1", null, authHeaders());
        final Response upperBound = request(server, "GET", "/v1/security/audit-events?limit=100", null, authHeaders());
        final Response offset = request(server, "GET", "/v1/security/audit-events?limit=10&offset=30", null, authHeaders());
        final Response zero = request(server, "GET", "/v1/security/audit-events?limit=0", null, authHeaders());
        final Response nonNumeric = request(
                server,
                "GET",
                "/v1/security/audit-events?limit=not-a-number",
                null,
                authHeaders());
        final Response overlong = request(
                server,
                "GET",
                "/v1/security/audit-events?limit=1000",
                null,
                authHeaders());
        final Response malformed = request(
                server,
                "GET",
                "/v1/security/audit-events?limit=1x",
                null,
                authHeaders());
        final Response malformedOffset = request(
                server,
                "GET",
                "/v1/security/audit-events?limit=10&offset=3x",
                null,
                authHeaders());

        assertEquals(200, defaultLimit.status, defaultLimit.body);
        assertEquals(200, lowerBound.status, lowerBound.body);
        assertEquals(200, upperBound.status, upperBound.body);
        assertEquals(200, offset.status, offset.body);
        assertEquals(List.of(20, 1, 100, 10), List.copyOf(application.auditEventLimits));
        assertEquals(List.of(0, 0, 0, 30), List.copyOf(application.auditEventOffsets));
        assertSafeAuditLimitRejection(zero);
        assertSafeAuditLimitRejection(nonNumeric);
        assertSafeAuditLimitRejection(overlong);
        assertSafeAuditLimitRejection(malformed);
        assertSafeAuditLimitRejection(malformedOffset);
        server.service.stop();
    }

    @Test
    void externalEnrollmentInventoryRoutesEnforceLimitContractAtHttpBoundary() throws IOException {
        final FakeApplicationFacade application = new FakeApplicationFacade();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                application,
                new RecordingWriter(),
                HttpTransportLimits.defaults());

        final Response defaultPolicies = request(
                server,
                "GET",
                "/v1/security/external-enrollment-policies",
                null,
                authHeaders());
        final Response maxPolicies = request(
                server,
                "GET",
                "/v1/security/external-enrollment-policies?limit=100",
                null,
                authHeaders());
        final Response aboveMaxPolicies = request(
                server,
                "GET",
                "/v1/security/external-enrollment-policies?limit=101",
                null,
                authHeaders());
        final Response zeroPolicies = request(
                server,
                "GET",
                "/v1/security/external-enrollment-policies?limit=0",
                null,
                authHeaders());
        final Response nonNumericPolicies = request(
                server,
                "GET",
                "/v1/security/external-enrollment-policies?limit=hidden",
                null,
                authHeaders());
        final Response defaultEnrollments = request(
                server,
                "GET",
                "/v1/security/external-enrollments",
                null,
                authHeaders());
        final Response maxEnrollments = request(
                server,
                "GET",
                "/v1/security/external-enrollments?limit=100",
                null,
                authHeaders());
        final Response aboveMaxEnrollments = request(
                server,
                "GET",
                "/v1/security/external-enrollments?limit=101",
                null,
                authHeaders());
        final Response zeroEnrollments = request(
                server,
                "GET",
                "/v1/security/external-enrollments?limit=0",
                null,
                authHeaders());
        final Response nonNumericEnrollments = request(
                server,
                "GET",
                "/v1/security/external-enrollments?limit=hidden",
                null,
                authHeaders());

        assertEquals(200, defaultPolicies.status, defaultPolicies.body);
        assertEquals(200, maxPolicies.status, maxPolicies.body);
        assertEquals(200, defaultEnrollments.status, defaultEnrollments.body);
        assertEquals(200, maxEnrollments.status, maxEnrollments.body);
        assertEquals(List.of(20, 100), List.copyOf(application.externalEnrollmentPolicyLimits));
        assertEquals(List.of(20, 100), List.copyOf(application.externalEnrollmentLimits));
        assertSafeExternalEnrollmentLimitRejection(aboveMaxPolicies);
        assertSafeExternalEnrollmentLimitRejection(zeroPolicies);
        assertSafeExternalEnrollmentLimitRejection(nonNumericPolicies);
        assertSafeExternalEnrollmentLimitRejection(aboveMaxEnrollments);
        assertSafeExternalEnrollmentLimitRejection(zeroEnrollments);
        assertSafeExternalEnrollmentLimitRejection(nonNumericEnrollments);
        server.service.stop();
    }

    @Test
    void auditReadRouteSerializesOnlySafeNonEmptyEventSummaryFields() throws IOException {
        final FakeApplicationFacade application = new FakeApplicationFacade();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                application,
                new RecordingWriter(),
                HttpTransportLimits.defaults());

        final Response response = request(server, "GET", "/v1/security/audit-events?limit=1", null, authHeaders());

        assertEquals(200, response.status, response.body);
        assertTrue(response.body.contains("\"chainValid\":true"));
        assertTrue(response.body.contains("\"chainDiagnostic\":\"CHAIN_OK\""));
        assertTrue(response.body.contains("\"eventCount\":1"));
        assertTrue(response.body.contains("\"totalEventCount\":1"));
        assertTrue(response.body.contains("\"limit\":1"));
        assertTrue(response.body.contains("\"offset\":0"));
        assertTrue(response.body.contains("\"hasNewer\":false"));
        assertTrue(response.body.contains("\"hasOlder\":false"));
        assertTrue(response.body.contains("\"eventType\":\"SECURITY_ADMIN_CHANGE\""));
        assertTrue(response.body.contains("\"requestId\":\"req-safe\""));
        assertTrue(response.body.contains("\"correlationId\":\"corr-safe\""));
        assertTrue(response.body.contains("\"actor\":\"subject-redacted\""));
        assertTrue(response.body.contains("\"outcome\":\"SUCCESS\""));
        assertTrue(response.body.contains("\"reasonCode\":\"AUDIT_READ_COMPLETED\""));
        assertTrue(response.body.contains("\"redactionProfile\":\"SUMMARY\""));
        assertResponseOmitsRawAuditDetails(response);
        server.service.stop();
    }

    @Test
    void auditReadRouteHidesDeniedCallerBeforeAuditDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> nonAuditHeaders = Map.of(
                "X-Egothor-Subject", SUBJECT_ID,
                "X-Egothor-Permissions", "INDEX_READ");

        final Response response = request(server, "GET", "/v1/security/audit-events?limit=1", null, nonAuditHeaders);

        assertEquals(404, response.status, response.body);
        assertTrue(response.body.contains("AUDITOR_REQUIRED"));
        assertFalse(response.body.contains("AUDIT_READ_COMPLETED"));
        assertResponseOmitsRawAuditDetails(response);
        server.service.stop();
        fixture.close();
    }

    @Test
    void externalEnrollmentRoutesRejectMalformedDuplicateAndOutOfBoundsRequestsSafely() throws Exception {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        TrustedProxyAuthenticationTestSupport.installTrustedProxyProvider(fixture.identity);
        final ProductionAuthFixture authentication = productionAuthFixture(fixture.identity);
        final EgothorServerConfiguration productionConfiguration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("external-enrollment-http-contract"),
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        final Map<String, String> bearerHeaders = Map.of("Authorization", "Bearer " + authentication.token);
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                productionConfiguration,
                HttpTransportAuthenticator.combined(productionConfiguration, CLOCK, authentication.authentication),
                fixture.identity::load);

        final Response validBoundaryPolicy = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-boundary", 10_080)), bearerHeaders);
        final Response duplicateCreate = request(server, "POST", "/v1/security/external-enrollment-policies",
                json("{\"policyId\":\"policy-http-dup\",\"policyId\":\"policy-hidden\","
                        + "\"enabled\":true,\"mode\":\"PENDING_APPROVAL\","
                        + "\"providerId\":\"trusted-proxy-mtls\",\"providerKindId\":\"trusted-proxy-mtls\"}"),
                bearerHeaders);
        final Response duplicateUpdate = request(server, "POST", "/v1/security/external-enrollment-policies:update",
                json("{\"policyId\":\"policy-http-dup-update\",\"enabled\":true,"
                        + "\"mode\":\"PENDING_APPROVAL\",\"mode\":\"DISABLED\","
                        + "\"providerId\":\"trusted-proxy-mtls\",\"providerKindId\":\"trusted-proxy-mtls\"}"),
                bearerHeaders);
        final Response duplicateDisable = request(server, "POST", "/v1/security/external-enrollment-policies:disable",
                json("{\"policyId\":\"policy-http-boundary\",\"policyId\":\"policy-hidden\"}"), bearerHeaders);
        final Response duplicateApprove = request(server, "POST", "/v1/security/external-enrollments:approve",
                json("{\"enrollmentId\":\"enr-hidden\",\"enrollmentId\":\"enr-other\"}"), bearerHeaders);
        final Response duplicateReject = request(server, "POST", "/v1/security/external-enrollments:reject",
                json("{\"enrollmentId\":\"enr-hidden\",\"enrollmentId\":\"enr-other\"}"), bearerHeaders);
        final Response duplicateExpire = request(server, "POST", "/v1/security/external-enrollments:expire",
                json("{\"enrollmentId\":\"enr-hidden\",\"enrollmentId\":\"enr-other\"}"), bearerHeaders);
        final Response duplicateSimulate = request(server, "POST", "/v1/security/external-enrollments:simulate",
                json("{\"providerId\":\"trusted-proxy-mtls\",\"providerId\":\"provider-hidden\","
                        + "\"certificateFingerprintSha256\":\"sha256:" + "8".repeat(64) + "\"}"),
                bearerHeaders);
        final Response malformedCreateStructure = request(server, "POST", "/v1/security/external-enrollment-policies",
                json("[]"), bearerHeaders);
        final Response malformedUpdateList = request(server, "POST", "/v1/security/external-enrollment-policies:update",
                json(externalEnrollmentPolicyJson("policy-http-malformed-list", 1_440)
                        .replace("\"claimNames\":[]", "\"claimNames\":[7]")),
                bearerHeaders);
        final Response missingDisableId = request(server, "POST", "/v1/security/external-enrollment-policies:disable",
                json("{}"), bearerHeaders);
        final Response wrongTypeDisableId = request(server, "POST", "/v1/security/external-enrollment-policies:disable",
                json("{\"policyId\":7}"), bearerHeaders);
        final Response emptyDisableId = request(server, "POST", "/v1/security/external-enrollment-policies:disable",
                json("{\"policyId\":\"\"}"), bearerHeaders);
        final Response missingRejectId = request(server, "POST", "/v1/security/external-enrollments:reject",
                json("{}"), bearerHeaders);
        final Response wrongTypeRejectId = request(server, "POST", "/v1/security/external-enrollments:reject",
                json("{\"enrollmentId\":7}"), bearerHeaders);
        final Response missingExpireId = request(server, "POST", "/v1/security/external-enrollments:expire",
                json("{}"), bearerHeaders);
        final Response wrongTypeExpireId = request(server, "POST", "/v1/security/external-enrollments:expire",
                json("{\"enrollmentId\":7}"), bearerHeaders);
        final Response wrongTypeApprove = request(server, "POST", "/v1/security/external-enrollments:approve",
                json("{\"enrollmentId\":7}"), bearerHeaders);
        final Response wrongTypeSimulate = request(server, "POST", "/v1/security/external-enrollments:simulate",
                json("{\"providerId\":7,\"certificateFingerprintSha256\":\"sha256:" + "8".repeat(64) + "\"}"),
                bearerHeaders);
        final Response overlongPolicyId = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("p".repeat(65), 1_440)), bearerHeaders);
        final Response malformedPolicyId = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy bad", 1_440)), bearerHeaders);
        final Response malformedProviderId = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-bad-provider", 1_440)
                        .replace("\"providerId\":\"trusted-proxy-mtls\"", "\"providerId\":\"bad provider\"")),
                bearerHeaders);
        final Response overlongEvidenceKind = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-overlong-evidence", 1_440)
                        .replace("\"evidenceKindId\":\"MTLS_CLIENT_CERTIFICATE\"",
                                "\"evidenceKindId\":\"" + "e".repeat(129) + "\"")),
                bearerHeaders);
        final Response malformedMatchMode = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-bad-match", 1_440)
                        .replace("\"matchMode\":\"ANY\"", "\"matchMode\":\"PREFIX\"")),
                bearerHeaders);
        final Response malformedSubjectHash = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-bad-hash", 1_440)
                        .replace("\"matchMode\":\"ANY\"", "\"matchMode\":\"EXACT_SUBJECT_HASH\"")
                        .replace("\"claimNames\":[]", "\"externalSubjectHash\":\"sha256:abc\",\"claimNames\":[]")),
                bearerHeaders);
        final Response malformedClaimName = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-bad-claim", 1_440)
                        .replace("\"claimNames\":[]", "\"claimNames\":[\"" + "c".repeat(129) + "\"]")),
                bearerHeaders);
        final Response overlongCompartments = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-many-compartments", 1_440)
                        .replace("\"defaultCompartments\":[]",
                                "\"defaultCompartments\":" + jsonStringArray("C", 257))),
                bearerHeaders);
        final Response overlongGroups = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-many-groups", 1_440)
                        .replace("\"defaultGroupIds\":[]", "\"defaultGroupIds\":" + jsonStringArray("group", 257))),
                bearerHeaders);
        final Response overlongRoles = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-many-roles", 1_440)
                        .replace("\"defaultRoleIds\":[]", "\"defaultRoleIds\":" + jsonStringArray("role", 257))),
                bearerHeaders);
        final Response ttlBelowMinimum = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-ttl-low", 0)), bearerHeaders);
        final Response ttlAboveMaximum = request(server, "POST", "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyJson("policy-http-ttl-high", 10_081)), bearerHeaders);

        assertEquals(201, validBoundaryPolicy.status, validBoundaryPolicy.body);
        assertSafeExternalEnrollmentRouteError(duplicateCreate);
        assertSafeExternalEnrollmentRouteError(duplicateUpdate);
        assertSafeExternalEnrollmentRouteError(duplicateDisable);
        assertSafeExternalEnrollmentRouteError(duplicateApprove);
        assertSafeExternalEnrollmentRouteError(duplicateReject);
        assertSafeExternalEnrollmentRouteError(duplicateExpire);
        assertSafeExternalEnrollmentRouteError(duplicateSimulate);
        assertSafeExternalEnrollmentRouteError(malformedCreateStructure);
        assertSafeExternalEnrollmentRouteError(malformedUpdateList);
        assertSafeExternalEnrollmentRouteError(missingDisableId);
        assertSafeExternalEnrollmentRouteError(wrongTypeDisableId);
        assertSafeExternalEnrollmentRouteError(emptyDisableId);
        assertSafeExternalEnrollmentRouteError(missingRejectId);
        assertSafeExternalEnrollmentRouteError(wrongTypeRejectId);
        assertSafeExternalEnrollmentRouteError(missingExpireId);
        assertSafeExternalEnrollmentRouteError(wrongTypeExpireId);
        assertSafeExternalEnrollmentRouteError(wrongTypeApprove);
        assertSafeExternalEnrollmentRouteError(wrongTypeSimulate);
        assertSafeExternalEnrollmentRouteError(overlongPolicyId);
        assertSafeExternalEnrollmentRouteError(malformedPolicyId);
        assertSafeExternalEnrollmentRouteError(malformedProviderId);
        assertSafeExternalEnrollmentRouteError(overlongEvidenceKind);
        assertSafeExternalEnrollmentRouteError(malformedMatchMode);
        assertSafeExternalEnrollmentRouteError(malformedSubjectHash);
        assertSafeExternalEnrollmentRouteError(malformedClaimName);
        assertSafeExternalEnrollmentRouteError(overlongCompartments);
        assertSafeExternalEnrollmentRouteError(overlongGroups);
        assertSafeExternalEnrollmentRouteError(overlongRoles);
        assertSafeExternalEnrollmentRouteError(ttlBelowMinimum);
        assertSafeExternalEnrollmentRouteError(ttlAboveMaximum);
        assertFalse(duplicateCreate.body.contains("policy-hidden"));
        assertFalse(duplicateSimulate.body.contains("provider-hidden"));
        assertFalse(malformedSubjectHash.body.contains("sha256:abc"));
        assertFalse(ttlAboveMaximum.body.contains("10081"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void indexSecurityRouteHidesDeniedCallerBeforeIndexDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> nonAdminHeaders = Map.of(
                "X-Egothor-Subject", SUBJECT_ID,
                "X-Egothor-Permissions", "INDEX_READ");

        final Response response = request(server, "GET", "/v1/security/indexes", null, nonAdminHeaders);

        assertEquals(404, response.status, response.body);
        assertTrue(response.body.contains("SECURITY_ADMIN_REQUIRED"));
        assertFalse(response.body.contains("idx-http-concrete"));
        assertFalse(response.body.contains("ownerSubjectId"));
        assertFalse(response.body.contains("aclEntries"));
        assertFalse(response.body.contains("confidentiality"));
        assertFalse(response.body.contains(temporaryDirectory.toString()));
        server.service.stop();
        fixture.close();
    }

    @Test
    void localIdentityRecordValidationReturnsClosedClientErrorsWithoutMutation() throws IOException {
        try (ConcreteHttpFixture fixture = concreteHttpFixture()) {
            final EgothorServerConfiguration configuration = configuration();
            final TestServer server = startServer(
                    fixture.operationalFacade,
                    fixture.applicationFacade,
                    new DocumentMutationStreamingWriter(fixture.documentMutationService),
                    HttpTransportLimits.defaults(),
                    configuration,
                    HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                    fixture.identity::load);
            final Map<String, String> administratorHeaders = Map.of(
                    "X-Egothor-Subject", SUBJECT_ID,
                    "X-Egothor-Permissions", "SECURITY_ADMIN");
            final IdentityRepositorySnapshot before = fixture.identity.load();
            try {
                final Response invalidSubjectId = request(server, "POST", "/v1/security/subjects",
                        json("{\"subjectId\":\"invalid-subject\"}"), administratorHeaders);
                final Response duplicateSubjectCompartments = request(server, "POST", "/v1/security/subjects",
                        json("{\"subjectId\":\"sub-22222222-2222-2222-2222-222222222222\","
                                + "\"compartments\":[\"ALPHA\",\"ALPHA\"]}"), administratorHeaders);
                final Response negativeSubjectRank = request(server, "POST", "/v1/security/subjects",
                        json("{\"subjectId\":\"sub-33333333-3333-3333-3333-333333333333\","
                                + "\"maxClearanceRank\":-1}"), administratorHeaders);
                final Response invalidGroupId = request(server, "POST", "/v1/security/groups",
                        json("{\"groupId\":\"invalid group\"}"), administratorHeaders);
                final Response invalidRoleId = request(server, "POST", "/v1/security/roles",
                        json("{\"roleId\":\"invalid role\",\"permissions\":[\"INDEX_READ\"]}"), administratorHeaders);
                final Response invalidAssurancePolicyId = request(server, "POST",
                        "/v1/security/session-assurance-policies",
                        json("{\"policyId\":\"invalid policy\",\"authenticationMethods\":[\"API_KEY\"],"
                                + "\"maxClearanceLabel\":\"PUBLIC\",\"maxClearanceRank\":0,"
                                + "\"allowedCompartments\":[]}"), administratorHeaders);
                final Response duplicateAssuranceProviders = request(server, "POST",
                        "/v1/security/session-assurance-policies",
                        json("{\"policyId\":\"api-low\",\"authenticationMethods\":[\"API_KEY\"],"
                                + "\"providerIds\":[\"api-key\",\"api-key\"],"
                                + "\"maxClearanceLabel\":\"PUBLIC\",\"maxClearanceRank\":0,"
                                + "\"allowedCompartments\":[]}"), administratorHeaders);
                for (final Response response : List.of(
                        invalidSubjectId,
                        duplicateSubjectCompartments,
                        negativeSubjectRank,
                        invalidGroupId,
                        invalidRoleId,
                        invalidAssurancePolicyId,
                        duplicateAssuranceProviders)) {
                    assertEquals(400, response.status, response.body);
                    assertTrue(response.body.contains("MALFORMED_REQUEST"), response.body);
                    assertFalse(response.body.contains("IdentityRepositoryFormatException"), response.body);
                    assertFalse(response.body.contains("invalid-subject"), response.body);
                    assertFalse(response.body.contains("invalid group"), response.body);
                }

                final Response duplicateUpdateCompartments = request(server, "POST",
                        "/v1/security/subjects:update-security",
                        json("{\"subjectId\":\"" + SUBJECT_ID + "\",\"maxClearanceLabel\":\"PUBLIC\","
                                + "\"maxClearanceRank\":0,\"compartments\":[\"ALPHA\",\"ALPHA\"],"
                                + "\"integrityLabel\":\"ORDINARY\",\"integrityRank\":0}"), administratorHeaders);
                final Response negativeUpdateRank = request(server, "POST",
                        "/v1/security/subjects:update-security",
                        json("{\"subjectId\":\"" + SUBJECT_ID + "\",\"maxClearanceLabel\":\"PUBLIC\","
                                + "\"maxClearanceRank\":-1,\"compartments\":[],"
                                + "\"integrityLabel\":\"ORDINARY\",\"integrityRank\":0}"), administratorHeaders);
                assertEquals(422, duplicateUpdateCompartments.status, duplicateUpdateCompartments.body);
                assertTrue(duplicateUpdateCompartments.body.contains("STORE_REJECTED"), duplicateUpdateCompartments.body);
                assertFalse(duplicateUpdateCompartments.body.contains("IdentityRepositoryFormatException"),
                        duplicateUpdateCompartments.body);
                assertEquals(400, negativeUpdateRank.status, negativeUpdateRank.body);
                assertTrue(negativeUpdateRank.body.contains("MALFORMED_REQUEST"), negativeUpdateRank.body);
                assertEquals(before, fixture.identity.load());
            } finally {
                server.service.stop();
            }
        }
    }

    @Test
    void identityRepositoryFailureRemainsAClosedServerError() throws IOException {
        try (ConcreteHttpFixture fixture = concreteHttpFixture()) {
            final EgothorServerConfiguration configuration = configuration();
            final TestServer server = startServer(
                    fixture.operationalFacade,
                    fixture.applicationFacade,
                    new DocumentMutationStreamingWriter(fixture.documentMutationService),
                    HttpTransportLimits.defaults(),
                    configuration,
                    HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                    () -> {
                        throw new IdentityRepositoryFormatException("private repository detail");
                    });
            try {
                final Response response = request(server, "GET", "/v1/security/subjects", null, Map.of(
                        "X-Egothor-Subject", SUBJECT_ID,
                        "X-Egothor-Permissions", "SECURITY_ADMIN"));
                assertEquals(500, response.status, response.body);
                assertTrue(response.body.contains("INTERNAL_FAILURE"), response.body);
                assertFalse(response.body.contains("private repository detail"), response.body);
                assertFalse(response.body.contains("IdentityRepositoryFormatException"), response.body);
            } finally {
                server.service.stop();
            }
        }
    }

    @Test
    void developmentTrustedHeaderIsRejectedOutsideDevelopmentInsecure() throws IOException {
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                new RecordingWriter(),
                HttpTransportLimits.defaults(),
                new EgothorServerConfiguration(
                        temporaryDirectory,
                        EgothorServerRuntimeMode.PRODUCTION,
                        8080,
                        "",
                        EgothorAccessControlMode.REQUIRED));

        final Response response = request(server, "GET", "/v1/session/current", null, authHeaders());

        assertEquals(401, response.status);
        assertTrue(response.body.contains("UNAUTHENTICATED"));
        assertFalse(response.body.contains(SUBJECT_ID));
        server.service.stop();
    }

    @Test
    void productionBearerApiKeyAuthenticatesThroughT6AndRejectsUnsafeFallbacks() throws IOException {
        final ProductionAuthFixture fixture = productionAuthFixture();
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("production-http"),
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                new RecordingWriter(),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.combined(configuration, CLOCK, fixture.authentication));

        final Response valid = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Authorization", "Bearer " + fixture.token));
        final Response authenticatedTransportSession = request(
                server,
                "POST",
                "/v1/auth/session",
                new byte[0],
                Map.of("Authorization", "Bearer " + fixture.token));
        final Response missing = request(server, "GET", "/v1/session/current", null, Map.of());
        final Response missingTransportSession = request(server, "POST", "/v1/auth/session", new byte[0], Map.of());
        final Response invalid = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Authorization", "Bearer invalid-token-value"));
        final Response invalidTransportSession = request(
                server,
                "POST",
                "/v1/auth/session",
                new byte[0],
                Map.of("Authorization", "Bearer invalid-token-value"));
        final Response developmentHeader = request(server, "GET", "/v1/session/current", null, authHeaders());

        assertEquals(200, valid.status);
        assertEquals(200, authenticatedTransportSession.status);
        assertEquals(200, missing.status);
        assertEquals(401, missingTransportSession.status);
        assertEquals(401, invalid.status);
        assertEquals(401, invalidTransportSession.status);
        assertEquals(401, developmentHeader.status);
        assertTrue(valid.body.contains("\"state\":\"AUTHENTICATED\""));
        assertTrue(valid.body.contains("\"authenticationMethodFamily\":\"API_KEY\""));
        assertTrue(valid.body.contains("\"subjectId\":\"" + SUBJECT_ID + "\""));
        assertTrue(missing.body.contains("\"state\":\"ANONYMOUS\""));
        assertFalse(missing.body.contains("\"adminCapabilities\""));
        assertTrue(authenticatedTransportSession.body.contains("\"subjectId\":\"" + SUBJECT_ID + "\""));
        assertTrue(authenticatedTransportSession.body.contains("\"requestId\""));
        assertFalse(authenticatedTransportSession.body.contains("\"state\""));
        assertFalse(authenticatedTransportSession.body.contains("\"authenticationMethodFamily\""));
        assertFalse(valid.body.contains(fixture.token));
        assertFalse(authenticatedTransportSession.body.contains(fixture.token));
        assertFalse(invalid.body.contains("invalid-token-value"));
        assertFalse(invalidTransportSession.body.contains("invalid-token-value"));
        assertFalse(missing.body.contains(SUBJECT_ID));
        assertFalse(missingTransportSession.body.contains(SUBJECT_ID));
        assertFalse(developmentHeader.body.contains(SUBJECT_ID));
        server.service.stop();
    }

    @Test
    void localPasswordTotpLoginCreatesBrowserSessionCookieAndLogoutRevokesIt() throws IOException {
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());
        final Response login = request(
                server,
                "POST",
                "/v1/auth/local:login",
                json("{\"username\":\"alice\",\"password\":\"correct horse\",\"totpCode\":\"" + code + "\"}"),
                Map.of());
        final String cookie = setCookie(login);
        final Response current = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookieHeader(cookie)));
        final Response invalidCredentialLogout = request(
                server,
                "POST",
                "/v1/auth/session:logout",
                new byte[0],
                Map.of("Cookie", cookieHeader(cookie), "Authorization", "Bearer invalid-token"));
        final Response logout = request(
                server,
                "POST",
                "/v1/auth/session:logout",
                new byte[0],
                Map.of("Cookie", cookieHeader(cookie), "Sec-Fetch-Site", "same-origin"),
                true);
        final Response afterLogout = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookieHeader(cookie)));

        assertEquals(200, login.status, login.body);
        assertTrue(login.body.contains("\"state\":\"AUTHENTICATED\""));
        assertTrue(login.body.contains("LOCAL_PASSWORD_MFA"));
        assertFalse(login.body.contains("correct horse"));
        assertFalse(login.body.contains(code));
        assertTrue(cookie.startsWith(BrowserSessionStore.COOKIE_NAME + "="));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("Path=/"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(cookie.contains("Max-Age=259200"));
        assertFalse(cookie.contains("Secure"));
        assertFalse(login.body.contains(cookieToken(cookie)));
        assertFalse(current.body.contains(cookieToken(cookie)));
        assertFalse(fixture.auditEvents.toString().contains(cookieToken(cookie)));
        assertEquals(200, current.status, current.body);
        assertTrue(current.body.contains("\"expiresAt\":\"2026-06-10T12:00:00Z\""));
        assertTrue(current.body.contains("\"state\":\"AUTHENTICATED\""));
        assertEquals(200, logout.status, logout.body);
        assertTrue(setCookie(logout).contains("Max-Age=0"));
        assertNonDisclosingLogoutBody(logout, cookieToken(cookie));
        assertEquals(401, afterLogout.status, afterLogout.body);
        assertEquals(401, invalidCredentialLogout.status, invalidCredentialLogout.body);
        assertFalse(afterLogout.body.contains(SUBJECT_ID));
        assertFalse(invalidCredentialLogout.body.contains(SUBJECT_ID));
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.LOCAL_BROWSER_LOGIN));
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.LOCAL_BROWSER_LOGOUT));
        assertFalse(fixture.auditEvents.toString().contains("correct horse"));
        assertFalse(fixture.auditEvents.toString().contains(code));
        server.service.stop();
    }

    @Test
    void serverAdminCanInventoryAndInvalidateBrowserSessionsWithoutTokenDisclosure() throws IOException {
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());
        final Response login = request(
                server,
                "POST",
                "/v1/auth/local:login",
                json("{\"username\":\"alice\",\"password\":\"correct horse\",\"totpCode\":\"" + code + "\"}"),
                Map.of());
        final String cookie = setCookie(login);
        final String cookieHeader = cookieHeader(cookie);
        final String cookieToken = cookieToken(cookie);
        final Response inventory = request(
                server,
                "GET",
                "/v1/security/browser-sessions?limit=10",
                null,
                Map.of("Cookie", cookieHeader));
        final String sessionId = jsonStringValue(inventory.body, "sessionId");
        final Response invalidated = request(
                server,
                "POST",
                "/v1/security/browser-sessions:invalidate",
                json("{\"sessionId\":\"" + sessionId + "\"}"),
                Map.of("Cookie", cookieHeader, "Sec-Fetch-Site", "same-origin"),
                true);
        final Response currentAfterInvalidation = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookieHeader));

        assertEquals(200, inventory.status, inventory.body);
        assertTrue(inventory.body.contains("\"sessionCount\":1"), inventory.body);
        assertTrue(inventory.body.contains("\"subjectId\":\"" + SUBJECT_ID + "\""), inventory.body);
        assertTrue(inventory.body.contains("\"authenticationMethod\":\"LOCAL_PASSWORD_MFA\""), inventory.body);
        assertTrue(sessionId.startsWith("bss-"), inventory.body);
        assertFalse(inventory.body.contains(cookieToken), inventory.body);
        assertFalse(inventory.body.contains(BrowserSessionStore.COOKIE_NAME), inventory.body);
        assertFalse(inventory.body.contains("correct horse"), inventory.body);
        assertFalse(inventory.body.contains(code), inventory.body);
        assertEquals(200, invalidated.status, invalidated.body);
        assertTrue(invalidated.body.contains("\"status\":\"SUCCESS\""), invalidated.body);
        assertTrue(invalidated.body.contains("\"affectedCount\":1"), invalidated.body);
        assertEquals(401, currentAfterInvalidation.status, currentAfterInvalidation.body);
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.LIST_BROWSER_SESSIONS));
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.INVALIDATE_BROWSER_SESSION));
        assertFalse(fixture.auditEvents.toString().contains(cookieToken));
        server.service.stop();
    }

    @Test
    void browserSessionAdministrationAuthorizesBeforeRequestShapeValidation() throws IOException {
        final TestServer unauthorizedServer = startServer(
                new FakeOperationalFacade(),
                new RecordingWriter(),
                HttpTransportLimits.defaults());
        final Response unauthorizedLimit = request(
                unauthorizedServer,
                "GET",
                "/v1/security/browser-sessions?limit=abc",
                null,
                authHeaders());
        final Response unauthorizedBody = request(
                unauthorizedServer,
                "POST",
                "/v1/security/browser-sessions:invalidate",
                json("{"),
                authHeaders("Sec-Fetch-Site", "same-origin"),
                true);
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer authorizedServer = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());
        final Response login = request(
                authorizedServer,
                "POST",
                "/v1/auth/local:login",
                json("{\"username\":\"alice\",\"password\":\"correct horse\",\"totpCode\":\"" + code + "\"}"),
                Map.of());
        final String cookie = cookieHeader(setCookie(login));
        final Response authorizedLimit = request(
                authorizedServer,
                "GET",
                "/v1/security/browser-sessions?limit=abc",
                null,
                Map.of("Cookie", cookie));
        final Response authorizedBody = request(
                authorizedServer,
                "POST",
                "/v1/security/browser-sessions:invalidate",
                json("{"),
                Map.of("Cookie", cookie, "Sec-Fetch-Site", "same-origin"),
                true);

        assertEquals(403, unauthorizedLimit.status, unauthorizedLimit.body);
        assertTrue(unauthorizedLimit.body.contains("SERVER_ADMIN_REQUIRED"), unauthorizedLimit.body);
        assertFalse(unauthorizedLimit.body.contains("BROWSER_SESSION_LIMIT_INVALID"), unauthorizedLimit.body);
        assertEquals(403, unauthorizedBody.status, unauthorizedBody.body);
        assertTrue(unauthorizedBody.body.contains("SERVER_ADMIN_REQUIRED"), unauthorizedBody.body);
        assertFalse(unauthorizedBody.body.contains("MALFORMED_REQUEST"), unauthorizedBody.body);
        assertEquals(422, authorizedLimit.status, authorizedLimit.body);
        assertTrue(authorizedLimit.body.contains("BROWSER_SESSION_LIMIT_INVALID"), authorizedLimit.body);
        assertEquals(400, authorizedBody.status, authorizedBody.body);
        assertTrue(authorizedBody.body.contains("MALFORMED_REQUEST"), authorizedBody.body);
        assertEquals(
                SecurityAdministrationReason.SERVER_ADMIN_REQUIRED,
                fixture.browserSessions.listSessions(nonServerAdminSession(), 10).reason());
        authorizedServer.service.stop();
        unauthorizedServer.service.stop();
    }

    @Test
    void activeRequestCancellationIsServerAdminOnlyAndReportsCurrentTransportLimit() throws IOException {
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());
        final Response login = request(
                server,
                "POST",
                "/v1/auth/local:login",
                json("{\"username\":\"alice\",\"password\":\"correct horse\",\"totpCode\":\"" + code + "\"}"),
                Map.of());
        final String cookie = cookieHeader(setCookie(login));
        final Response missing = request(
                server,
                "POST",
                "/v1/operations/requests:cancel",
                json("{\"requestId\":\"req-missing\"}"),
                Map.of("Cookie", cookie, "Sec-Fetch-Site", "same-origin"),
                true);
        final TestServer securityAdminServer = startServer(new FakeOperationalFacade(), new RecordingWriter(), HttpTransportLimits.defaults());
        final Response denied = request(
                securityAdminServer,
                "POST",
                "/v1/operations/requests:cancel",
                json("{\"requestId\":\"req-missing\"}"),
                authHeaders());

        assertEquals(200, missing.status, missing.body);
        assertTrue(missing.body.contains("\"status\":\"NOT_FOUND_OR_ALREADY_COMPLETED\""), missing.body);
        assertFalse(missing.body.contains("correct horse"), missing.body);
        assertFalse(missing.body.contains(code), missing.body);
        assertEquals(403, denied.status, denied.body);
        assertTrue(denied.body.contains("AUTHORIZATION_DENIED"), denied.body);
        server.service.stop();
        securityAdminServer.service.stop();
    }

    @Test
    void activeRequestCancellationAuditKeepsRegistryOutcomeReason() throws IOException {
        final FakeOperationalFacade facade = new FakeOperationalFacade();
        final TestServer server = startServer(facade, new RecordingWriter(), HttpTransportLimits.defaults());
        final Map<String, String> serverAdminHeaders = authHeaders("X-Egothor-Permissions", "SERVER_ADMIN");
        final Response missing = request(
                server,
                "POST",
                "/v1/operations/requests:cancel",
                json("{\"requestId\":\"req-missing\"}"),
                serverAdminHeaders);
        final OperationalReason missingReason = facade.activeRequestCancellationReason.get();
        try (ActiveRequestRegistry.ActiveRequestHandle activeRequest =
                server.activeRequests.register("req-active", "GET")) {
            assertEquals("req-active", activeRequest.requestId());
            final Response active = request(
                    server,
                    "POST",
                    "/v1/operations/requests:cancel",
                    json("{\"requestId\":\"req-active\"}"),
                    serverAdminHeaders);

            assertEquals(200, active.status, active.body);
            assertTrue(active.body.contains("\"status\":\"NOT_CANCELLABLE\""), active.body);
            assertEquals(OperationalReason.ACTIVE_REQUEST_NOT_CANCELLABLE,
                    facade.activeRequestCancellationReason.get());
        }

        assertEquals(200, missing.status, missing.body);
        assertTrue(missing.body.contains("\"status\":\"NOT_FOUND_OR_ALREADY_COMPLETED\""), missing.body);
        assertEquals(OperationalReason.ACTIVE_REQUEST_NOT_FOUND, missingReason);
        server.service.stop();
    }

    @Test
    void authCapabilitiesAreAnonymousBoundedAndDoNotCreateSession() throws IOException {
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer server = fixture.start(this);
        final Response response = request(
                server,
                "GET",
                "/v1/auth/capabilities",
                null,
                Map.of("Authorization", "Bearer invalid-token-value"));
        final Response current = request(server, "GET", "/v1/session/current", null, Map.of());

        assertEquals(200, response.status, response.body);
        assertTrue(response.body.contains("\"requestId\""));
        assertTrue(response.body.contains("\"correlationId\""));
        assertTrue(response.body.contains("\"localLogin\":{\"enabled\":true"));
        assertTrue(response.body.contains("\"usernamePassword\":true"));
        assertTrue(response.body.contains("\"totp\":\"REQUIRED\""));
        assertTrue(response.body.contains("\"browserSession\":{\"enabled\":true"));
        assertTrue(response.body.contains("\"defaultLifetimeSeconds\":259200"));
        assertTrue(response.body.contains("\"recovery\":{\"adminIssuedCompletion\":true"));
        assertTrue(response.body.contains("\"selfServiceRequest\":false"));
        assertTrue(response.body.contains("\"selfServiceRequestState\":\"UNAVAILABLE_MISSING_DELIVERY\""));
        assertTrue(response.body.contains("\"passwordCompletion\":true"));
        assertTrue(response.body.contains("\"totpCompletion\":true"));
        assertTrue(response.body.contains("\"elevatedAccountRequiresAdminRecovery\":true"));
        assertTrue(response.body.contains("\"userMessageCode\":\"ADMIN_ISSUED_RECOVERY_ONLY\""));
        assertFalse(response.body.contains("passwordReset"));
        assertFalse(response.body.contains("totpReset"));
        assertFalse(response.body.contains("forgot"));
        assertFalse(response.body.contains("email"));
        assertFalse(response.body.contains("delivery"));
        assertFalse(response.body.contains("contact"));
        assertFalse(response.body.contains("recoverySecret"));
        assertFalse(response.body.contains("RecoveryConfirm"));
        assertFalse(response.body.contains("passwordRecoveryToken"));
        assertFalse(response.body.contains("totpProvisioningSecret"));
        assertTrue(response.body.contains("\"externalIdentity\":{\"enabled\":false,\"providers\":["));
        assertTrue(response.body.contains("\"providerId\":\"microsoft-entra\""));
        assertTrue(response.body.contains("\"providerFamily\":\"MICROSOFT_ENTRA\""));
        assertTrue(response.body.contains("\"providerId\":\"google\""));
        assertTrue(response.body.contains("\"providerFamily\":\"GOOGLE\""));
        assertTrue(response.body.contains("\"providerId\":\"generic-oidc\""));
        assertTrue(response.body.contains("\"providerFamily\":\"GENERIC_OIDC\""));
        assertTrue(response.body.contains("\"disabledReasonCode\":\"NOT_CONFIGURED\""));
        assertFalse(response.body.contains("\"loginPath\""));
        assertTrue(response.body.contains("\"apiKey\":{\"browserLoginSupported\":false}"));
        assertTrue(response.body.contains("\"trustedProxyMtls\":{\"supported\":false}"));
        assertFalse(response.body.contains(BrowserSessionStore.COOKIE_NAME));
        assertFalse(response.body.contains("invalid-token-value"));
        assertFalse(response.body.contains("alice"));
        assertFalse(response.body.contains(SUBJECT_ID));
        assertFalse(response.body.contains("correct horse"));
        assertFalse(response.body.contains("X-Egothor"));
        assertFalse(response.body.contains(EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256));
        assertFalse(response.body.contains("trusted-proxy-mtls"));
        assertFalse(response.body.contains("BEGIN CERTIFICATE"));
        assertFalse(response.body.contains("Exception"));
        assertFalse(response.body.contains(temporaryDirectory.toString()));
        assertNoSetCookie(response);
        assertEquals(200, current.status, current.body);
        assertTrue(current.body.contains("\"state\":\"ANONYMOUS\""));
        assertNoSetCookie(current);
        server.service.stop();
    }

    @Test
    void authCapabilitiesReportOnlyGenericTrustedProxySupport() throws IOException {
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                temporaryDirectory,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(temporaryDirectory));
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                new RecordingWriter(),
                HttpTransportLimits.defaults(),
                configuration);

        final Response response = request(server, "GET", "/v1/auth/capabilities", null, Map.of());

        assertEquals(200, response.status, response.body);
        assertTrue(response.body.contains("\"trustedProxyMtls\":{\"supported\":true}"));
        assertFalse(response.body.contains("trusted-proxy-mtls"));
        assertFalse(response.body.contains(EgothorTrustedProxyConfiguration.HEADER_CERT_VERIFIED));
        assertFalse(response.body.contains(EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256));
        assertNoSetCookie(response);
        server.service.stop();
    }

    @Test
    void selfServiceRecoveryRequestIsUnavailableByDefaultWithoutDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                BrowserSessionStore.disabled(),
                fixture.identity::load,
                fixture.recoveryDeliveryState);

        final Response response = request(
                server,
                "POST",
                "/v1/auth/recovery:request",
                json("{\"username\":\"alice\"}"),
                Map.of());

        assertEquals(503, response.status, response.body);
        assertTrue(response.body.contains("RECOVERY_REQUEST_UNAVAILABLE"));
        assertNoRecoveryRequestLeakage(response.body);
        assertNoSetCookie(response);
        server.service.stop();
        fixture.close();
    }

    @Test
    void selfServiceRecoveryRequestRejectsMalformedIdentifierSafely() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                BrowserSessionStore.disabled(),
                fixture.identity::load,
                fixture.recoveryDeliveryState);

        final Response response = request(
                server,
                "POST",
                "/v1/auth/recovery:request",
                json("{\"username\":\"bad subject\"}"),
                Map.of());

        assertEquals(400, response.status, response.body);
        assertTrue(response.body.length() < 512, response.body);
        assertTrue(response.body.contains("RECOVERY_REQUEST_INVALID"), response.body);
        assertFalse(response.body.contains("bad subject"), response.body);
        assertFalse(response.body.contains("IdentityRepositoryFormatException"), response.body);
        assertFalse(response.body.contains("IllegalArgumentException"), response.body);
        assertFalse(response.body.contains("at org."), response.body);
        assertFalse(response.body.contains(temporaryDirectory.toString()), response.body);
        assertNoRecoveryRequestLeakage(response.body);
        assertNoSetCookie(response);
        server.service.stop();
        fixture.close();
    }

    @Test
    void selfServiceRecoveryRequestIsGenericAndDeliversOnlyForEligibleOrdinaryUser() throws IOException {
        final RecordingRecoveryDeliveryProvider provider = new RecordingRecoveryDeliveryProvider(true);
        final ConcreteHttpFixture fixture = concreteHttpFixture(
                RecoveryDeliveryState.ENABLED,
                provider,
                new RecoveryRequestThrottle(CLOCK, 16, 3, Duration.ofMinutes(15)));
        final EgothorServerConfiguration configuration = configuration();
        final String ordinarySubjectId = "sub-bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
        final String adminSubjectId = "sub-cccccccc-cccc-cccc-cccc-cccccccccccc";
        final String noContactSubjectId = "sub-dddddddd-dddd-dddd-dddd-dddddddddddd";
        fixture.identity.createSubject(localSubject(ordinarySubjectId, "ordinary@example.test", List.of()));
        fixture.identity.createSubject(localSubject(adminSubjectId, "admin@example.test", List.of("role-http")));
        fixture.identity.createSubject(localSubject(noContactSubjectId, null, List.of()));
        LocalPasswordAuthenticationTestSupport.installLocalPasswordCredential(
                fixture.identity,
                ordinarySubjectId,
                "ordinary",
                "old password");
        LocalPasswordAuthenticationTestSupport.installLocalPasswordCredential(
                fixture.identity,
                adminSubjectId,
                "admin",
                "admin password");
        LocalPasswordAuthenticationTestSupport.installLocalPasswordCredential(
                fixture.identity,
                noContactSubjectId,
                "nocontact",
                "old password");
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                BrowserSessionStore.disabled(),
                fixture.identity::load,
                fixture.recoveryDeliveryState);

        final Response capabilities = request(server, "GET", "/v1/auth/capabilities", null, Map.of());
        final Response ordinary = recoveryRequest(server, "ordinary");
        final Response unknown = recoveryRequest(server, "missing");
        final Response admin = recoveryRequest(server, "admin");
        final Response noContact = recoveryRequest(server, "nocontact");
        fixture.identity.disableSubject(ordinarySubjectId);
        final Response disabled = recoveryRequest(server, "ordinary");

        assertEquals(200, capabilities.status, capabilities.body);
        assertTrue(capabilities.body.contains("\"selfServiceRequest\":true"));
        assertTrue(capabilities.body.contains("\"selfServiceRequestState\":\"ENABLED\""));
        assertTrue(capabilities.body.contains("\"userMessageCode\":\"SELF_SERVICE_RECOVERY_AVAILABLE\""));
        assertGenericRecoveryAccepted(ordinary);
        assertGenericRecoveryAccepted(unknown);
        assertGenericRecoveryAccepted(admin);
        assertGenericRecoveryAccepted(noContact);
        assertGenericRecoveryAccepted(disabled);
        assertEquals(1, provider.requests.size());
        assertEquals("ordinary@example.test", provider.requests.get(0).contactValue());
        assertFalse(ordinary.body.contains("ordinary@example.test"), ordinary.body);
        assertFalse(ordinary.body.contains(provider.requests.get(0).recoverySecret()), ordinary.body);
        assertTrue(fixture.recoveryAuditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.REQUEST_ACCOUNT_RECOVERY));
        assertTrue(fixture.recoveryAuditEvents.stream().noneMatch(event -> {
            final String text = event.toString();
            return text.contains("ordinary@example.test")
                    || text.contains("admin@example.test")
                    || text.contains(provider.requests.get(0).recoverySecret());
        }));
        server.service.stop();
        fixture.close();
    }

    @Test
    void selfServiceRecoveryRequestThrottleKeepsGenericPublicResponse() throws IOException {
        final RecordingRecoveryDeliveryProvider provider = new RecordingRecoveryDeliveryProvider(true);
        final ConcreteHttpFixture fixture = concreteHttpFixture(
                RecoveryDeliveryState.ENABLED,
                provider,
                new RecoveryRequestThrottle(CLOCK, 16, 1, Duration.ofMinutes(15)));
        final EgothorServerConfiguration configuration = configuration();
        final String ordinarySubjectId = "sub-eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee";
        fixture.identity.createSubject(localSubject(ordinarySubjectId, "ordinary@example.test", List.of()));
        LocalPasswordAuthenticationTestSupport.installLocalPasswordCredential(
                fixture.identity,
                ordinarySubjectId,
                "ordinary",
                "old password");
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                BrowserSessionStore.disabled(),
                fixture.identity::load,
                fixture.recoveryDeliveryState);

        final Response first = recoveryRequest(server, "ordinary");
        final Response second = recoveryRequest(server, "ordinary");

        assertGenericRecoveryAccepted(first);
        assertGenericRecoveryAccepted(second);
        assertEquals(1, provider.requests.size());
        assertNoRecoveryRequestLeakage(second.body);
        server.service.stop();
        fixture.close();
    }

    @Test
    void localLoginFailuresAreGenericAndDoNotEnumerateAccounts() throws IOException {
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());

        final Response wrongUsername = login(server, "missing-user", "correct horse", code);
        final Response wrongPassword = login(server, "alice", "wrong horse", code);
        final Response wrongTotp = login(server, "alice", "correct horse", "000000");
        final Response missingPassword = request(
                server,
                "POST",
                "/v1/auth/local:login",
                json("{\"username\":\"alice\",\"totpCode\":\"" + code + "\"}"),
                Map.of());
        final Response blankUsername = request(
                server,
                "POST",
                "/v1/auth/local:login",
                json("{\"username\":\" \",\"password\":\"correct horse\",\"totpCode\":\"" + code + "\"}"),
                Map.of());
        fixture.repository.disableLocalPasswordCredential(fixture.credentialId);
        final Response disabledCredential = login(server, "alice", "correct horse", code);

        assertGenericAuthenticationFailure(wrongUsername);
        assertGenericAuthenticationFailure(wrongPassword);
        assertGenericAuthenticationFailure(wrongTotp);
        assertGenericAuthenticationFailure(disabledCredential);
        assertEquals(400, missingPassword.status, missingPassword.body);
        assertEquals(400, blankUsername.status, blankUsername.body);
        assertFalse(wrongUsername.body.contains("missing-user"));
        assertFalse(wrongPassword.body.contains("alice"));
        assertFalse(wrongTotp.body.contains("alice"));
        assertFalse(disabledCredential.body.contains("alice"));
        assertFalse(missingPassword.body.contains("alice"));
        assertFalse(blankUsername.body.contains("correct horse"));
        assertFalse(blankUsername.body.contains(code));
        server.service.stop();
    }

    @Test
    void expiredBrowserSessionNoLongerAuthenticates() throws IOException {
        final MutableClock clock = new MutableClock(CLOCK.instant());
        final LocalLoginFixture fixture = localLoginFixture(clock);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, clock.instant());
        final String cookie = cookieHeader(setCookie(login(server, "alice", "correct horse", code)));

        clock.set(CLOCK.instant().plus(Duration.ofDays(4)));
        final Response expired = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookie));

        assertEquals(401, expired.status, expired.body);
        assertFalse(expired.body.contains(SUBJECT_ID));
        assertTrue(fixture.auditEvents.stream()
                .anyMatch(event -> event.operation()
                        == SecurityAdministrationOperation.LOCAL_BROWSER_SESSION_INVALIDATED));
        server.service.stop();
    }

    @Test
    void browserSessionDoesNotOverrideInvalidBearerAndInvalidatesDisabledSubject() throws IOException {
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());
        final Response login = login(server, "alice", "correct horse", code);
        final String cookie = cookieHeader(setCookie(login));
        final Response invalidBearer = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookie, "Authorization", "Bearer invalid-token"));
        final Response invalidTrustedProxyEvidence = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of(
                        "Cookie",
                        cookie,
                        EgothorTrustedProxyConfiguration.HEADER_CERT_VERIFIED,
                        "FAILED",
                        EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256,
                        "not-a-fingerprint"));
        fixture.repository.disableSubject(SUBJECT_ID);
        final Response disabledSubject = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookie));

        assertEquals(401, invalidBearer.status, invalidBearer.body);
        assertFalse(invalidBearer.body.contains(SUBJECT_ID));
        assertEquals(401, invalidTrustedProxyEvidence.status, invalidTrustedProxyEvidence.body);
        assertFalse(invalidTrustedProxyEvidence.body.contains(SUBJECT_ID));
        assertEquals(401, disabledSubject.status, disabledSubject.body);
        assertFalse(disabledSubject.body.contains(SUBJECT_ID));
        server.service.stop();
    }

    @Test
    void browserSessionUnsafeRequestRequiresSameOrigin() throws IOException {
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());
        final String cookie = cookieHeader(setCookie(login(server, "alice", "correct horse", code)));

        final Response missingOrigin = request(
                server,
                "POST",
                "/v1/indexes",
                json("{}"),
                Map.of("Cookie", cookie));
        final Headers sameOriginHeaders = new Headers();
        sameOriginHeaders.set("Cookie", cookie);
        sameOriginHeaders.set("Sec-Fetch-Site", "same-origin");
        final HttpTransportAuthenticator.AuthenticationOutcome sameOrigin =
                fixture.authenticator.authenticate(
                        new FakeExchange(sameOriginHeaders, InetAddress.getLoopbackAddress(), "POST"),
                        new HttpRequestIdentity("request-browser-csrf", "none"));

        assertEquals(401, missingOrigin.status, missingOrigin.body);
        assertTrue(sameOrigin.authenticated());
        server.service.stop();
    }

    @Test
    void browserConflictBindingIsReleasedOnLogoutAndAdministrativeRevocation() throws IOException {
        final SearchConflictAuthority authority = new SearchConflictAuthority(1);
        final LocalLoginFixture fixture = localLoginFixture(CLOCK, authority);
        final CopyOnWriteArrayList<SearchBrowserBinding> invalidated = new CopyOnWriteArrayList<>();
        fixture.browserSessions.setSearchCacheInvalidator(invalidated::add);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());
        final String firstCookie = cookieHeader(setCookie(login(server, "alice", "correct horse", code)));
        final Headers firstHeaders = new Headers();
        firstHeaders.set("Cookie", firstCookie);
        final FakeExchange firstExchange = new FakeExchange(firstHeaders, InetAddress.getLoopbackAddress(), "GET");
        final HttpTransportAuthenticator.AuthenticationOutcome first = fixture.authenticator.authenticate(
                firstExchange, new HttpRequestIdentity("request-conflict-first", "none"));
        final SearchBrowserBinding firstBinding = first.browserBinding();
        assertTrue(first.authenticationContext().mfaSatisfied());
        assertEquals("local-credential-mfa", first.authenticationContext().providerKindId());
        assertTrue(fixture.browserSessions.isLiveSearchBinding(firstBinding, CLOCK.instant()));
        assertEquals(List.of("X"), authority.selectAndReserve(firstBinding,
                List.of(new SearchConflictAuthority.Candidate("X", "industry", "Alfa")), CLOCK.instant(),
                fixture.browserSessions::isLiveSearchBinding).targetIds());

        fixture.browserSessions.logout(firstExchange);
        assertEquals(List.of(firstBinding), invalidated);
        assertFalse(fixture.browserSessions.isLiveSearchBinding(firstBinding, CLOCK.instant()));
        final String secondCookie = cookieHeader(setCookie(login(server, "alice", "correct horse", code)));
        final Headers secondHeaders = new Headers();
        secondHeaders.set("Cookie", secondCookie);
        final HttpTransportAuthenticator.AuthenticationOutcome second = fixture.authenticator.authenticate(
                new FakeExchange(secondHeaders, InetAddress.getLoopbackAddress(), "GET"),
                new HttpRequestIdentity("request-conflict-second", "none"));
        assertEquals(List.of("Y"), authority.selectAndReserve(second.browserBinding(),
                List.of(new SearchConflictAuthority.Candidate("Y", "industry", "Beta")), CLOCK.instant(),
                fixture.browserSessions::isLiveSearchBinding).targetIds());

        assertEquals(1, fixture.browserSessions.invalidateSession(
                second.session(), second.browserBinding().handle()).affectedCount());
        assertEquals(List.of(firstBinding, second.browserBinding()), invalidated);
        assertFalse(fixture.browserSessions.isLiveSearchBinding(second.browserBinding(), CLOCK.instant()));
        server.service.stop();
    }

    @Test
    void expiredBrowserSessionInvalidatesCachedSearchBinding() throws IOException {
        final MutableClock clock = new MutableClock(CLOCK.instant());
        final LocalLoginFixture fixture = localLoginFixture(clock, new SearchConflictAuthority(2));
        final CopyOnWriteArrayList<SearchBrowserBinding> invalidated = new CopyOnWriteArrayList<>();
        fixture.browserSessions.setSearchCacheInvalidator(invalidated::add);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, clock.instant());
        final String cookie = cookieHeader(setCookie(login(server, "alice", "correct horse", code)));
        final Headers headers = new Headers();
        headers.set("Cookie", cookie);
        final FakeExchange exchange = new FakeExchange(headers, InetAddress.getLoopbackAddress(), "GET");
        final SearchBrowserBinding binding = fixture.authenticator.authenticate(
                exchange, new HttpRequestIdentity("request-expiry-initial", "none")).browserBinding();
        assertTrue(fixture.browserSessions.isLiveSearchBinding(binding, clock.instant()));
        clock.set(CLOCK.instant().plus(Duration.ofDays(4)));
        assertFalse(fixture.authenticator.authenticate(
                exchange, new HttpRequestIdentity("request-expiry-final", "none")).authenticated());
        assertEquals(List.of(binding), invalidated);
        server.service.stop();
    }

    @Test
    void apiKeyAndTrustedProxyDoNotClaimBrowserConflictBinding() throws IOException {
        final ProductionAuthFixture api = productionAuthFixture();
        final Headers apiHeaders = new Headers();
        apiHeaders.set("Authorization", "Bearer " + api.token());
        final HttpTransportAuthenticator.AuthenticationOutcome apiOutcome = HttpTransportAuthenticator.combined(
                configuration(), CLOCK, api.authentication()).authenticate(
                        new FakeExchange(apiHeaders, InetAddress.getLoopbackAddress(), "GET"),
                        new HttpRequestIdentity("request-conflict-api", "none"));
        assertTrue(apiOutcome.authenticated());
        assertNull(apiOutcome.browserBinding());

        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final TransportAuthenticationFacade proxy = TrustedProxyAuthenticationTestSupport.boundOidcProxyFacade(
                fixture.identity, "google", "google-subject-001", CLOCK);
        final EgothorServerConfiguration proxyConfig = new EgothorServerConfiguration(
                fixture.serverRoot,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(
                        fixture.serverRoot));
        final HttpTransportAuthenticator.AuthenticationOutcome proxyOutcome = HttpTransportAuthenticator.combined(
                proxyConfig, CLOCK, proxy).authenticate(
                        new FakeExchange(oidcProxyHeaders("google", "google-subject-001"),
                                InetAddress.getLoopbackAddress(), "GET"),
                        new HttpRequestIdentity("request-conflict-proxy", "none"));
        assertTrue(proxyOutcome.authenticated());
        assertNull(proxyOutcome.browserBinding());
        fixture.close();
    }

    @Test
    void logoutRequiresSameOriginAndUsesNonDisclosingBody() throws IOException {
        final LocalLoginFixture fixture = localLoginFixture(CLOCK);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, CLOCK.instant());
        final String setCookie = setCookie(login(server, "alice", "correct horse", code));
        final String cookie = cookieHeader(setCookie);
        final String token = cookieToken(setCookie);
        final Response missingOrigin = request(
                server,
                "POST",
                "/v1/auth/session:logout",
                new byte[0],
                Map.of("Cookie", cookie));
        final Response stillAuthenticated = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookie));
        final Response missingCookie = request(
                server,
                "POST",
                "/v1/auth/session:logout",
                new byte[0],
                Map.of("Sec-Fetch-Site", "same-origin"),
                true);
        final Response nonexistentCookie = request(
                server,
                "POST",
                "/v1/auth/session:logout",
                new byte[0],
                Map.of(
                        "Cookie",
                        BrowserSessionStore.COOKIE_NAME + "=not-a-real-session",
                        "Sec-Fetch-Site",
                        "same-origin"),
                true);
        final Response acceptedLogout = request(
                server,
                "POST",
                "/v1/auth/session:logout",
                new byte[0],
                Map.of("Cookie", cookie, "Sec-Fetch-Site", "same-origin"),
                true);
        final Response afterLogout = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookie));

        assertEquals(401, missingOrigin.status, missingOrigin.body);
        assertFalse(missingOrigin.body.contains(SUBJECT_ID));
        assertEquals(200, stillAuthenticated.status, stillAuthenticated.body);
        assertTrue(stillAuthenticated.body.contains("\"state\":\"AUTHENTICATED\""));
        assertNonDisclosingLogoutBody(missingCookie, token);
        assertNonDisclosingLogoutBody(nonexistentCookie, token);
        assertNonDisclosingLogoutBody(acceptedLogout, token);
        assertEquals(logoutBodyShape(missingCookie.body), logoutBodyShape(nonexistentCookie.body));
        assertEquals(logoutBodyShape(missingCookie.body), logoutBodyShape(acceptedLogout.body));
        assertTrue(setCookie(missingCookie).contains("Max-Age=0"));
        assertTrue(setCookie(nonexistentCookie).contains("Max-Age=0"));
        assertTrue(setCookie(acceptedLogout).contains("Max-Age=0"));
        assertEquals(401, afterLogout.status, afterLogout.body);
        assertFalse(afterLogout.body.contains(SUBJECT_ID));
        server.service.stop();
    }

    @Test
    void logoutWithExpiredStoredCookieUsesNonDisclosingBody() throws IOException {
        final MutableClock clock = new MutableClock(CLOCK.instant());
        final LocalLoginFixture fixture = localLoginFixture(clock);
        final TestServer server = fixture.start(this);
        final String code = totpCode(fixture.totpSeed, clock.instant());
        final String setCookie = setCookie(login(server, "alice", "correct horse", code));
        final String cookie = cookieHeader(setCookie);
        final String token = cookieToken(setCookie);
        final Response missingCookie = request(
                server,
                "POST",
                "/v1/auth/session:logout",
                new byte[0],
                Map.of("Sec-Fetch-Site", "same-origin"),
                true);

        clock.set(CLOCK.instant().plus(Duration.ofDays(4)));
        final Response expiredCookie = request(
                server,
                "POST",
                "/v1/auth/session:logout",
                new byte[0],
                Map.of("Cookie", cookie, "Sec-Fetch-Site", "same-origin"),
                true);
        final Response afterLogout = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Cookie", cookie));

        assertNonDisclosingLogoutBody(missingCookie, token);
        assertNonDisclosingLogoutBody(expiredCookie, token);
        assertEquals(logoutBodyShape(missingCookie.body), logoutBodyShape(expiredCookie.body));
        assertTrue(setCookie(expiredCookie).contains("Max-Age=0"));
        assertEquals(401, afterLogout.status, afterLogout.body);
        assertFalse(afterLogout.body.contains(SUBJECT_ID));
        server.service.stop();
    }

    @Test
    void anonymousIndexListIsTypedEmptyAndDoesNotDiscloseIndexes() throws IOException {
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                new RecordingWriter(),
                HttpTransportLimits.defaults());

        final Response response = request(server, "GET", "/v1/indexes", null, Map.of());

        assertEquals(200, response.status, response.body);
        assertTrue(response.body.contains("\"indexes\":[]"));
        assertFalse(response.body.contains("idx-"));
        assertFalse(response.body.contains(temporaryDirectory.toString()));
        server.service.stop();
    }

    @Test
    void trustedProxyHeadersAreRejectedWhenModeDisabledAndDoNotFallBackToDevelopmentName() {
        final EgothorServerConfiguration configuration = configuration();
        final HttpTransportAuthenticator authenticator = HttpTransportAuthenticator.combined(
                configuration,
                CLOCK,
                null);
        final Headers headers = trustedProxyHeaders("SUCCESS", "a".repeat(64));
        headers.set("X-Egothor-Subject", SUBJECT_ID);
        headers.set("X-Egothor-Permissions", "DIAGNOSTICS_READ");
        final HttpTransportAuthenticator.AuthenticationOutcome outcome = authenticator.authenticate(
                new FakeExchange(headers, InetAddress.getLoopbackAddress()),
                new HttpRequestIdentity("request-1", "none"));

        assertFalse(outcome.authenticated());
    }

    @Test
    void trustedProxySourceBoundaryIsRequiredBeforeCertificateEvidenceIsAccepted() throws IOException {
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                temporaryDirectory,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(temporaryDirectory));
        final ProductionAuthFixture fixture = productionAuthFixture();
        final HttpTransportAuthenticator authenticator = HttpTransportAuthenticator.combined(
                configuration,
                CLOCK,
                fixture.authentication);
        final InetAddress untrustedSource = InetAddress.getByAddress(new byte[] {(byte) 192, 0, 2, 10});

        final HttpTransportAuthenticator.AuthenticationOutcome outcome = authenticator.authenticate(
                new FakeExchange(trustedProxyHeaders("SUCCESS", "a".repeat(64)), untrustedSource),
                new HttpRequestIdentity("request-2", "none"));

        assertFalse(outcome.authenticated());
    }

    @Test
    void malformedMissingAndDuplicateTrustedProxyHeadersAreDenied() {
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                temporaryDirectory,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(temporaryDirectory));
        final HttpTransportAuthenticator authenticator = HttpTransportAuthenticator.combined(
                configuration,
                CLOCK,
                productionAuthFixture().authentication);
        final Headers missingVerified = trustedProxyHeaders(null, "a".repeat(64));
        final Headers wrongVerified = trustedProxyHeaders("FAILED", "a".repeat(64));
        final Headers missingFingerprint = trustedProxyHeaders("SUCCESS", null);
        final Headers malformedFingerprint = trustedProxyHeaders("SUCCESS", "not-a-fingerprint");
        final Headers duplicateFingerprint = trustedProxyHeaders("SUCCESS", "a".repeat(64));
        duplicateFingerprint.add(EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256, "b".repeat(64));
        final Headers overlongSubject = trustedProxyHeaders("SUCCESS", "a".repeat(64));
        overlongSubject.set(EgothorTrustedProxyConfiguration.HEADER_CERT_SUBJECT, "s".repeat(257));

        assertFalse(authenticateTrusted(authenticator, missingVerified).authenticated());
        assertFalse(authenticateTrusted(authenticator, wrongVerified).authenticated());
        assertFalse(authenticateTrusted(authenticator, missingFingerprint).authenticated());
        assertFalse(authenticateTrusted(authenticator, malformedFingerprint).authenticated());
        assertFalse(authenticateTrusted(authenticator, duplicateFingerprint).authenticated());
        assertFalse(authenticateTrusted(authenticator, overlongSubject).authenticated());
    }

    @Test
    void trustedProxyCertificateEvidenceReachesProtectedRoutesThroughT6Binding() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final String fingerprintHex = "3".repeat(64);
        final TransportAuthenticationFacade authentication =
                TrustedProxyAuthenticationTestSupport.boundTrustedProxyFacade(
                        fixture.identity,
                        "sha256:" + fingerprintHex,
                        CLOCK);
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                fixture.serverRoot,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(fixture.serverRoot));
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.combined(configuration, CLOCK, authentication),
                fixture.identity::load);
        final Map<String, String> headers = Map.of(
                EgothorTrustedProxyConfiguration.HEADER_CERT_VERIFIED,
                EgothorTrustedProxyConfiguration.VERIFIED_SUCCESS,
                EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256,
                fingerprintHex,
                EgothorTrustedProxyConfiguration.HEADER_CERT_SUBJECT,
                "CN=Alice",
                EgothorTrustedProxyConfiguration.HEADER_CERT_ISSUER,
                "CN=Issuer",
                EgothorTrustedProxyConfiguration.HEADER_CERT_SERIAL,
                "01ABCDEF");

        final Response active = request(server, "GET", "/v1/operations/requests/active", null, headers);
        final Response indexes = request(server, "GET", "/v1/indexes", null, headers);

        assertEquals(200, active.status, active.body);
        assertEquals(200, indexes.status, indexes.body);
        assertTrue(active.body.contains("\"authMechanism\":\"EXTERNAL_EVIDENCE\""));
        assertTrue(active.body.contains("\"principalId\":\"" + SUBJECT_ID + "\""));
        assertFalse(active.body.contains(fingerprintHex));
        assertFalse(active.body.contains(EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256));
        assertFalse(active.body.contains("CN=Alice"));
        assertFalse(active.body.contains("BEGIN CERTIFICATE"));
        assertFalse(indexes.body.contains(fingerprintHex));
        assertFalse(indexes.body.contains("CN=Alice"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void oidcProxyEvidenceCreatesApplicationBrowserSessionWithoutRawEvidenceDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final String externalSubject = "entra-subject-001";
        final TransportAuthenticationFacade authentication =
                TrustedProxyAuthenticationTestSupport.boundOidcProxyFacade(
                        fixture.identity,
                        "microsoft-entra",
                        externalSubject,
                        CLOCK);
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                fixture.serverRoot,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(fixture.serverRoot));
        final BrowserSessionStore sessions = new BrowserSessionStore(
                configuration.browserSessions(),
                CLOCK,
                new SecureRandom(),
                authentication,
                org.egothor.server.internal.security.SecurityAdministrationAuditSink.noOp());
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.combined(configuration, CLOCK, authentication, sessions),
                sessions,
                fixture.identity::load);
        final Map<String, String> headers = Map.of(
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_EVIDENCE_VERIFIED,
                EgothorTrustedProxyConfiguration.VERIFIED_SUCCESS,
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_PROVIDER_ID,
                "microsoft-entra",
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_SUBJECT_ID,
                externalSubject,
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_ISSUER,
                "https://issuer.example.test",
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_AUDIENCE,
                "egothor-server",
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_CLAIMS_DIGEST,
                "d".repeat(64));

        final Response capabilities = request(server, "GET", "/v1/auth/capabilities", null, Map.of());
        final Response session = request(server, "POST", "/v1/auth/session", null, headers);
        final String cookie = setCookie(session);
        final Response current = request(server, "GET", "/v1/session/current", null, Map.of("Cookie", cookie));
        final String mappingId = TrustedProxyAuthenticationTestSupport.mappingId(
                fixture.identity,
                "microsoft-entra",
                externalSubject);
        TrustedProxyAuthenticationTestSupport.disableMapping(fixture.identity, mappingId);
        final Response disabledBinding = request(server, "GET", "/v1/session/current", null, Map.of("Cookie", cookie));

        assertEquals(200, capabilities.status, capabilities.body);
        assertTrue(capabilities.body.contains("\"providerId\":\"microsoft-entra\""));
        assertTrue(capabilities.body.contains("\"providerFamily\":\"MICROSOFT_ENTRA\""));
        assertTrue(capabilities.body.contains(
                "\"loginPath\":\"/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session\""));
        assertEquals(200, session.status, session.body);
        assertTrue(cookie.contains(BrowserSessionStore.COOKIE_NAME));
        assertEquals(200, current.status, current.body);
        assertTrue(current.body.contains("\"state\":\"AUTHENTICATED\""));
        assertTrue(current.body.contains("\"authenticationMethodFamily\":\"EXTERNAL_OIDC\""));
        assertEquals(401, disabledBinding.status, disabledBinding.body);
        assertFalse(session.body.contains(externalSubject));
        assertFalse(current.body.contains(externalSubject));
        assertFalse(disabledBinding.body.contains(externalSubject));
        assertFalse(disabledBinding.body.contains(mappingId));
        assertFalse(disabledBinding.body.contains("microsoft-entra"));
        assertFalse(disabledBinding.body.contains("issuer.example.test"));
        assertFalse(current.body.contains(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_SUBJECT_ID));
        assertFalse(current.body.contains("issuer.example.test"));
        assertFalse(current.body.contains("BEGIN CERTIFICATE"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void oidcTrustedEvidenceRequiresTrustedSourceBoundary() throws Exception {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final TransportAuthenticationFacade authentication =
                TrustedProxyAuthenticationTestSupport.boundOidcProxyFacade(
                        fixture.identity,
                        "google",
                        "google-subject-001",
                        CLOCK);
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                fixture.serverRoot,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(fixture.serverRoot));
        final HttpTransportAuthenticator authenticator =
                HttpTransportAuthenticator.combined(configuration, CLOCK, authentication);
        final InetAddress untrustedSource = InetAddress.getByAddress(new byte[] {(byte) 192, 0, 2, 20});

        final HttpTransportAuthenticator.AuthenticationOutcome outcome = authenticator.authenticate(
                new FakeExchange(oidcProxyHeaders("google", "google-subject-001"), untrustedSource),
                new HttpRequestIdentity("request-oidc-untrusted", "correlation-oidc-untrusted"));

        assertFalse(outcome.authenticated());
        fixture.close();
    }

    @Test
    void samlSidecarEvidenceCreatesApplicationBrowserSessionWithoutRawEvidenceDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final String externalSubject = "saml-subject-001";
        final TransportAuthenticationFacade authentication =
                TrustedProxyAuthenticationTestSupport.boundSamlSidecarFacade(
                        fixture.identity,
                        "saml",
                        externalSubject,
                        CLOCK);
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                fixture.serverRoot,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(fixture.serverRoot));
        final BrowserSessionStore sessions = new BrowserSessionStore(
                configuration.browserSessions(),
                CLOCK,
                new SecureRandom(),
                authentication,
                org.egothor.server.internal.security.SecurityAdministrationAuditSink.noOp());
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.combined(configuration, CLOCK, authentication, sessions),
                sessions,
                fixture.identity::load);

        final Response capabilities = request(server, "GET", "/v1/auth/capabilities", null, Map.of());
        final Response session = request(server, "POST", "/v1/auth/session", null, samlSidecarHeaderMap(externalSubject));
        final String cookie = setCookie(session);
        final Response current = request(server, "GET", "/v1/session/current", null, Map.of("Cookie", cookie));
        final String mappingId = TrustedProxyAuthenticationTestSupport.mappingId(
                fixture.identity,
                "saml",
                externalSubject);
        TrustedProxyAuthenticationTestSupport.disableMapping(fixture.identity, mappingId);
        final Response disabledBinding = request(server, "GET", "/v1/session/current", null, Map.of("Cookie", cookie));

        assertEquals(200, capabilities.status, capabilities.body);
        assertTrue(capabilities.body.contains("\"providerKind\":\"SAML\""));
        assertTrue(capabilities.body.contains("\"providerId\":\"saml\""));
        assertTrue(capabilities.body.contains("\"providerFamily\":\"SAML\""));
        assertTrue(capabilities.body.contains("\"configured\":true"));
        assertTrue(capabilities.body.contains("\"enabled\":true"));
        assertTrue(capabilities.body.contains("\"loginPath\":\"/saml/login?rd=/saml/session\""));
        assertEquals(200, session.status, session.body);
        assertTrue(cookie.contains(BrowserSessionStore.COOKIE_NAME));
        assertEquals(200, current.status, current.body);
        assertTrue(current.body.contains("\"state\":\"AUTHENTICATED\""));
        assertTrue(current.body.contains("\"authenticationMethodFamily\":\"EXTERNAL_SAML\""));
        assertEquals(401, disabledBinding.status, disabledBinding.body);
        assertFalse(session.body.contains(externalSubject));
        assertFalse(current.body.contains(externalSubject));
        assertFalse(disabledBinding.body.contains(externalSubject));
        assertFalse(disabledBinding.body.contains(mappingId));
        assertFalse(disabledBinding.body.contains("saml"));
        assertFalse(session.body.contains("saml-subject"));
        assertFalse(current.body.contains("saml-subject"));
        assertFalse(session.body.contains("Assertion"));
        assertFalse(current.body.contains("Assertion"));
        assertFalse(disabledBinding.body.contains("Assertion"));
        assertFalse(session.body.contains("idp.example"));
        assertFalse(current.body.contains("idp.example"));
        assertFalse(disabledBinding.body.contains("idp.example"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void samlTrustedEvidenceRequiresTrustedSourceBoundary() throws Exception {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final TransportAuthenticationFacade authentication =
                TrustedProxyAuthenticationTestSupport.boundSamlSidecarFacade(
                        fixture.identity,
                        "saml",
                        "saml-subject-002",
                        CLOCK);
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                fixture.serverRoot,
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED,
                new EgothorTrustedProxyConfiguration(true, List.of("loopback"), "trusted-proxy-mtls"),
                org.egothor.server.configuration.EgothorOperationalLogConfiguration.productionDefault(fixture.serverRoot));
        final HttpTransportAuthenticator authenticator =
                HttpTransportAuthenticator.combined(configuration, CLOCK, authentication);
        final InetAddress untrustedSource = InetAddress.getByAddress(new byte[] {(byte) 192, 0, 2, 30});

        final HttpTransportAuthenticator.AuthenticationOutcome outcome = authenticator.authenticate(
                new FakeExchange(samlSidecarHeaders("saml-subject-002"), untrustedSource),
                new HttpRequestIdentity("request-saml-untrusted", "correlation-saml-untrusted"));

        assertFalse(outcome.authenticated());
        fixture.close();
    }

    @Test
    void oidcProviderCapabilityRequiresCompatibleDescriptor() {
        final String enabled = oidcCapabilitiesForProvider(
                "cap-enabled",
                true,
                "oidc",
                "egothor-oauth2-proxy-oidc-v1",
                List.of("OIDC_AUTHENTICATED_SUBJECT"));
        final String disabled = oidcCapabilitiesForProvider(
                "cap-disabled",
                false,
                "oidc",
                "egothor-oauth2-proxy-oidc-v1",
                List.of("OIDC_AUTHENTICATED_SUBJECT"));
        final String wrongKind = oidcCapabilitiesForProvider(
                "cap-wrong-kind",
                true,
                "trusted-proxy-mtls",
                "egothor-oauth2-proxy-oidc-v1",
                List.of("OIDC_AUTHENTICATED_SUBJECT"));
        final String wrongSchema = oidcCapabilitiesForProvider(
                "cap-wrong-schema",
                true,
                "oidc",
                "egothor-trusted-proxy-mtls-v1",
                List.of("OIDC_AUTHENTICATED_SUBJECT"));
        final String missingEvidence = oidcCapabilitiesForProvider(
                "cap-missing-evidence",
                true,
                "oidc",
                "egothor-oauth2-proxy-oidc-v1",
                List.of("MTLS_CLIENT_CERTIFICATE"));

        assertTrue(enabled.contains("\"providerId\":\"microsoft-entra\""));
        assertTrue(enabled.contains(
                "\"loginPath\":\"/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session\""));
        assertFalse(disabled.contains("\"loginPath\""));
        assertFalse(wrongKind.contains("\"loginPath\""));
        assertFalse(wrongSchema.contains("\"loginPath\""));
        assertFalse(missingEvidence.contains("\"loginPath\""));
        assertFalse(enabled.contains("clientSecret"));
        assertFalse(enabled.contains("rawClaims"));
        assertFalse(enabled.contains("rawEvidence"));
        assertFalse(enabled.contains("issuer.example"));
    }

    @Test
    void samlProviderCapabilityRequiresCompatibleDescriptor() {
        final String compatibleDescriptor = samlCapabilitiesForProvider(
                "saml-cap-enabled",
                true,
                "saml",
                "egothor-saml-sidecar-v1",
                List.of("SAML_AUTHENTICATED_SUBJECT"));
        final String disabled = samlCapabilitiesForProvider(
                "saml-cap-disabled",
                false,
                "saml",
                "egothor-saml-sidecar-v1",
                List.of("SAML_AUTHENTICATED_SUBJECT"));
        final String wrongKind = samlCapabilitiesForProvider(
                "saml-cap-wrong-kind",
                true,
                "oidc",
                "egothor-saml-sidecar-v1",
                List.of("SAML_AUTHENTICATED_SUBJECT"));
        final String wrongSchema = samlCapabilitiesForProvider(
                "saml-cap-wrong-schema",
                true,
                "saml",
                "egothor-oauth2-proxy-oidc-v1",
                List.of("SAML_AUTHENTICATED_SUBJECT"));
        final String missingEvidence = samlCapabilitiesForProvider(
                "saml-cap-missing-evidence",
                true,
                "saml",
                "egothor-saml-sidecar-v1",
                List.of("OIDC_AUTHENTICATED_SUBJECT"));

        assertTrue(compatibleDescriptor.contains("\"providerKind\":\"SAML\""));
        assertTrue(compatibleDescriptor.contains("\"providerId\":\"saml\""));
        assertTrue(compatibleDescriptor.contains("\"providerFamily\":\"SAML\""));
        assertTrue(compatibleDescriptor.contains("\"loginPath\":\"/saml/login?rd=/saml/session\""));
        assertTrue(compatibleDescriptor.contains("\"configured\":true"));
        assertTrue(compatibleDescriptor.contains("\"enabled\":true"));
        assertFalse(disabled.contains("\"loginPath\""));
        assertFalse(wrongKind.contains("\"loginPath\""));
        assertFalse(wrongSchema.contains("\"loginPath\""));
        assertFalse(missingEvidence.contains("\"loginPath\""));
        assertFalse(compatibleDescriptor.contains("idpMetadata"));
        assertFalse(compatibleDescriptor.contains("rawAssertion"));
        assertFalse(compatibleDescriptor.contains("rawClaims"));
        assertFalse(compatibleDescriptor.contains("certificate"));
        assertFalse(compatibleDescriptor.contains("clientSecret"));
    }

    @Test
    void nginxOauth2ProxyExampleUsesThreeProviderEvidencePaths() throws IOException {
        final String config = Files.readString(
                repositoryRelativePath("packaging/reverse-proxy/nginx/oauth2-proxy/nginx.conf"),
                StandardCharsets.UTF_8);
        final String entraProxyBlock = nginxPrefixLocationBlock(config, "/oauth2/microsoft-entra/");
        final String googleProxyBlock = nginxPrefixLocationBlock(config, "/oauth2/google/");
        final String genericProxyBlock = nginxPrefixLocationBlock(config, "/oauth2/generic-oidc/");
        final String entraBlock = nginxLocationBlock(config, "/oidc/microsoft-entra/session");
        final String googleBlock = nginxLocationBlock(config, "/oidc/google/session");
        final String genericBlock = nginxLocationBlock(config, "/oidc/generic-oidc/session");

        assertFalse(config.toLowerCase(java.util.Locale.ROOT).contains("nginx" + " plus"));
        assertFalse(config.contains("client_secret"));
        assertFalse(config.contains("Bearer "));
        assertOauth2ProxyPrefixPreserved(
                entraProxyBlock,
                "oauth2-proxy-entra.example.cfg",
                "/oauth2/microsoft-entra",
                "oauth2-proxy-entra");
        assertOauth2ProxyPrefixPreserved(
                googleProxyBlock,
                "oauth2-proxy-google.example.cfg",
                "/oauth2/google",
                "oauth2-proxy-google");
        assertOauth2ProxyPrefixPreserved(
                genericProxyBlock,
                "oauth2-proxy-generic-oidc.example.cfg",
                "/oauth2/generic-oidc",
                "oauth2-proxy-generic");
        assertTrue(entraBlock.contains("auth_request /oauth2/microsoft-entra/auth;"));
        assertTrue(entraBlock.contains("proxy_set_header X-Egothor-External-Provider-Id microsoft-entra;"));
        assertTrue(googleBlock.contains("auth_request /oauth2/google/auth;"));
        assertTrue(googleBlock.contains("proxy_set_header X-Egothor-External-Provider-Id google;"));
        assertFalse(googleBlock.contains("proxy_set_header X-Egothor-External-Provider-Id microsoft-entra;"));
        assertTrue(genericBlock.contains("auth_request /oauth2/generic-oidc/auth;"));
        assertTrue(genericBlock.contains("proxy_set_header X-Egothor-External-Provider-Id generic-oidc;"));
        assertFalse(genericBlock.contains("proxy_set_header X-Egothor-External-Provider-Id microsoft-entra;"));
        assertEvidenceHeadersStrippedBeforeSet(entraBlock);
        assertEvidenceHeadersStrippedBeforeSet(googleBlock);
        assertEvidenceHeadersStrippedBeforeSet(genericBlock);
    }

    @Test
    void nginxSamlSidecarReferenceUsesRunnableTypeScriptSidecarContract() throws IOException {
        final String config = Files.readString(
                repositoryRelativePath("packaging/reverse-proxy/nginx/saml/nginx.conf"),
                StandardCharsets.UTF_8);
        final String sidecar = Files.readString(
                repositoryRelativePath("packaging/reverse-proxy/nginx/saml/saml-sidecar.example.json"),
                StandardCharsets.UTF_8);
        final String readme = Files.readString(
                repositoryRelativePath("packaging/reverse-proxy/nginx/saml/README.md"),
                StandardCharsets.UTF_8);
        final String sidecarPackage = Files.readString(
                repositoryRelativePath("egothor-saml-sidecar/package.json"),
                StandardCharsets.UTF_8);
        final String sidecarBlock = nginxPrefixLocationBlock(config, "/saml/");
        final String sessionBlock = nginxLocationBlock(config, "/saml/session");

        assertFalse(config.toLowerCase(java.util.Locale.ROOT).contains("nginx" + " plus"));
        assertFalse(config.toLowerCase(java.util.Locale.ROOT).contains("apache"));
        assertFalse(config.toLowerCase(java.util.Locale.ROOT).contains("httpd"));
        assertFalse(config.contains("BEGIN PRIVATE KEY"));
        assertFalse(config.contains("Bearer "));
        assertTrue(sidecarBlock.contains("proxy_pass http://saml-sidecar:8081;"));
        assertFalse(sidecarBlock.contains("proxy_pass http://saml-sidecar:8081/;"));
        assertTrue(sessionBlock.contains("auth_request /saml/auth;"));
        assertTrue(sessionBlock.contains("proxy_method POST;"));
        assertTrue(sessionBlock.contains("proxy_pass http://egothor-backend:8080/v1/auth/session;"));
        assertTrue(sessionBlock.contains("proxy_set_header X-Egothor-External-Provider-Id saml;"));
        assertTrue(sessionBlock.contains("proxy_set_header X-Egothor-External-Subject-Id $egothor_saml_subject;"));
        assertTrue(sessionBlock.contains("proxy_set_header X-Egothor-External-Audience $egothor_saml_audience;"));
        assertFalse(sessionBlock.contains("SAMLResponse"));
        assertFalse(sessionBlock.contains("Assertion"));
        assertEvidenceHeadersStripped(sidecarBlock);
        assertEvidenceHeadersStrippedBeforeSet(sessionBlock);
        assertTrue(sidecar.contains("\"providerId\": \"saml\""));
        assertTrue(sidecar.contains("\"acsUrl\": \"https://egothor.example.com/saml/acs\""));
        assertTrue(sidecar.contains("\"idpCertificatePath\": \"/run/secrets/egothor-saml-idp.crt\""));
        assertTrue(sidecar.contains("\"allowedRedirectPrefixes\""));
        assertFalse(sidecar.contains("BEGIN CERTIFICATE"));
        assertFalse(sidecar.contains("BEGIN PRIVATE KEY"));
        assertTrue(sidecarPackage.contains("\"@node-saml/node-saml\": \"5.1.0\""));
        assertTrue(readme.contains("/saml/login?rd=/saml/session"));
        assertTrue(readme.contains("SAML Single Logout remains deferred"));
        assertTrue(readme.contains("egothor-saml-sidecar"));
        assertTrue(readme.contains("@node-saml/node-saml"));
        assertFalse(readme.contains("partial/blocked"));
        assertFalse(readme.contains("No concrete SAML SP sidecar image"));
        assertFalse(config.contains("contract sketch"));
        assertFalse(config.contains("Do not deploy this file"));
    }

    @Test
    void concurrencyLimitRejectsExcessRequestsSafely() throws IOException {
        final HttpTransportLimits limits = new HttpTransportLimits(
                4096, 4096, 4096, 1024, 4, 1024, 1, 1, 4, 1, 10, 100, 8, 1000, 1);
        final FakeApplicationFacade application = new FakeApplicationFacade();
        application.holdCurrentSession = true;
        final TestServer server = startServer(new FakeOperationalFacade(), application, new RecordingWriter(), limits);
        try (HttpConcurrencyLimiter.RequestLease lease = server.limiter.begin(
                HttpConcurrencyLimiter.HttpEndpointFamily.AUTHENTICATION)) {
            assertTrue(lease.accepted());
            final Response response = request(server, "GET", "/v1/session/current", null, authHeaders());

            assertEquals(429, response.status);
            assertTrue(response.body.contains("CONCURRENCY_LIMIT"));
        } finally {
            server.service.stop();
        }
    }

    @Test
    void streamingMalformedLaterRecordReportsPerDocumentPartialCommit() throws IOException {
        final RecordingWriter writer = new RecordingWriter();
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                writer,
                HttpTransportLimits.defaults());
        final String body = "{\"externalId\":\"doc-1\",\"documentKey\":\"doc-stream-first\","
                + "\"fields\":[{\"name\":\"title\",\"type\":\"TEXT\",\"value\":\"first text\"}]}\n"
                + "{\"externalId\":\"doc-2\",\"fields\":[";

        final Response response = request(
                server,
                "POST",
                "/v1/indexes/idx-documents/documents:stream",
                body.getBytes(StandardCharsets.UTF_8),
                authHeaders());

        assertEquals(207, response.status);
        assertTrue(response.body.contains("\"acceptedCount\":1"));
        assertTrue(response.body.contains("\"failedCount\":1"));
        assertTrue(response.body.contains("\"reason\":\"MALFORMED_RECORD\""));
        assertFalse(response.body.contains("first text"));
        assertEquals(1, writer.count.get());
        server.service.stop();
    }

    @Test
    void concreteServiceBackedRoutesMutatePersistentStateThroughHttp() throws Exception {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final Path importDirectory = fixture.serverRoot.resolve("imports");
        final Path importFile = importDirectory.resolve("http-import-key.bin");
        Files.createDirectories(importDirectory);
        Files.write(importFile, new byte[] {11, 12, 13, 14});
        setOwnerOnlyDirectoryPermissions(importDirectory);
        setOwnerOnlyFilePermissions(importFile);
        TrustedProxyAuthenticationTestSupport.installTrustedProxyProvider(fixture.identity);
        final ProductionAuthFixture authentication = productionAuthFixture(fixture.identity);
        final String ordinarySubjectId = "sub-77777777-7777-7777-7777-777777777777";
        fixture.identity.createSubject(localSubject(ordinarySubjectId, "ordinary@example.test", List.of()));
        final ProductionAuthFixture ordinaryAuthentication = productionAuthFixture(fixture.identity, ordinarySubjectId);
        final EgothorServerConfiguration productionConfiguration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("concrete-http-production"),
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        final Map<String, String> bearerHeaders = Map.of("Authorization", "Bearer " + authentication.token);
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                new DocumentSourceStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                productionConfiguration,
                HttpTransportAuthenticator.combined(productionConfiguration, CLOCK, authentication.authentication),
                fixture.identity::load);
        final String indexId = "idx-http-concrete";
        final String securityIndexId = "idx-http-security";
        final String subjectId = "sub-99999999-9999-9999-9999-999999999999";
        final String roleId = "role-http-created";
        final String groupId = "group-http-created";
        final String certificateFingerprint = "sha256:" + "8".repeat(64);
        final String rotatedCertificateFingerprint = "sha256:" + "9".repeat(64);
        final String documentStream = "{\"externalId\":\"doc-1\",\"documentKey\":\"doc-stream-1\","
                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"Alpha BETA\"}]}\n";
        final Map<String, String> sourceHeaders = bearerHeadersWithContentType(authentication.token);
        final byte[] pdfSource = HttpDocumentSourceTestFixtures.pdf("PDF route metadata text");
        final byte[] docSource = HttpDocumentSourceTestFixtures.doc();
        final byte[] docxSource = HttpDocumentSourceTestFixtures.docx("DOCX route metadata text");
        final byte[] odtSource = odtSource("theta source upload text");
        final byte[] plainSource = ("Plain Source Title\n"
                + "Plain source unique text finds lightweight extraction.").getBytes(StandardCharsets.UTF_8);
        final byte[] plainCharsetSource = ("Plain Charset Source Title\n"
                + "Plain charset accepted text.").getBytes(StandardCharsets.UTF_8);
        final byte[] markdownSource = ("# Markdown Source Title\n\n"
                + "Markdown prose unique text finds raw source ingestion.").getBytes(StandardCharsets.UTF_8);
        final byte[] htmlSource = ("<html><head><title>HTML Source Title</title>"
                + "<style>.hidden{color:red}</style><script>hiddenwolf()</script></head>"
                + "<body><main>HTML visible unique text finds raw source ingestion.</main></body></html>")
                .getBytes(StandardCharsets.UTF_8);
        final byte[] malformedTextSource = new byte[] {(byte) 0xc3, 0x28};
        final byte[] invalidContentTypeSource = "invalid content type secret".getBytes(StandardCharsets.UTF_8);
        final byte[] sourceUpload = sourceStream(
                sourceDescriptor(
                        "source-pdf",
                        "https://docs.example.test/source.pdf",
                        "application/pdf",
                        pdfSource.length),
                pdfSource,
                sourceDescriptor(
                        "source-doc",
                        "https://docs.example.test/source.doc",
                        "application/msword",
                        docSource.length),
                docSource,
                sourceDescriptor(
                        "source-docx",
                        "https://docs.example.test/source.docx",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        docxSource.length),
                docxSource,
                sourceDescriptor(
                        "source-1",
                        "https://docs.example.test/source.odt",
                        "application/vnd.oasis.opendocument.text",
                        odtSource.length),
                odtSource,
                sourceDescriptor(
                        "source-text",
                        "https://docs.example.test/source.txt",
                        "text/plain",
                        plainSource.length),
                plainSource,
                sourceDescriptor(
                        "source-text-charset",
                        "https://docs.example.test/source-charset.txt",
                        "text/plain; charset=utf-8",
                        plainCharsetSource.length),
                plainCharsetSource,
                sourceDescriptor(
                        "source-markdown",
                        "https://docs.example.test/source.md",
                        "text/markdown; charset=UTF-8",
                        markdownSource.length),
                markdownSource,
                sourceDescriptor(
                        "source-html",
                        "https://docs.example.test/source.html",
                        "text/html; charset=\\\"utf-8\\\"",
                        htmlSource.length),
                htmlSource);
        final byte[] malformedSourceUpload = sourceStream(
                sourceDescriptor(
                        "source-malformed-text",
                        "https://docs.example.test/malformed.txt",
                        "text/plain; charset=utf-8",
                        malformedTextSource.length),
                malformedTextSource);
        final byte[] invalidContentTypeSourceUpload = sourceStream(
                sourceDescriptor(
                        "source-invalid-charset",
                        "https://docs.example.test/invalid-charset.txt",
                        "text/plain; charset=iso-8859-1",
                        invalidContentTypeSource.length),
                invalidContentTypeSource,
                sourceDescriptor(
                        "source-invalid-ascii",
                        "https://docs.example.test/invalid-ascii.md",
                        "text/markdown; charset=us-ascii",
                        invalidContentTypeSource.length),
                invalidContentTypeSource,
                sourceDescriptor(
                        "source-invalid-boundary",
                        "https://docs.example.test/invalid-boundary.html",
                        "text/html; boundary=something",
                        invalidContentTypeSource.length),
                invalidContentTypeSource,
                sourceDescriptor(
                        "source-invalid-missing-value",
                        "https://docs.example.test/invalid-missing-value.txt",
                        "text/plain; charset",
                        invalidContentTypeSource.length),
                invalidContentTypeSource,
                sourceDescriptor(
                        "source-invalid-missing-name",
                        "https://docs.example.test/invalid-missing-name.txt",
                        "text/plain; =utf-8",
                        invalidContentTypeSource.length),
                invalidContentTypeSource,
                sourceDescriptor(
                        "source-invalid-duplicate-charset",
                        "https://docs.example.test/invalid-duplicate-charset.txt",
                        "text/plain; charset=utf-8; charset=utf-8",
                        invalidContentTypeSource.length),
                invalidContentTypeSource);
        final TermHash alphaHash = alphaTermHash();

        final Response session = request(server, "GET", "/v1/session/current", null, bearerHeaders);
        final Response ordinarySession = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Authorization", "Bearer " + ordinaryAuthentication.token));
        final Response authenticatedTransportSession = request(server, "POST", "/v1/auth/session", new byte[0], bearerHeaders);
        final Response create = request(
                server,
                "POST",
                "/v1/indexes",
                json("{\"indexId\":\"" + indexId + "\",\"displayName\":\"HTTP Concrete\","
                        + "\"ownerSubjectId\":\"" + SUBJECT_ID + "\","
                        + "\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"),
                bearerHeaders);
        final Response list = request(server, "GET", "/v1/indexes", null, bearerHeaders);
        final Response open = request(server, "POST", "/v1/indexes/" + indexId + ":open", new byte[0], bearerHeaders);
        final Response listAfterOpen = request(server, "GET", "/v1/indexes", null, bearerHeaders);
        final Response sourceIngest = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/document-sources:stream",
                sourceUpload,
                sourceHeaders);
        final Response malformedSourceIngest = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/document-sources:stream",
                malformedSourceUpload,
                sourceHeaders);
        final Response invalidContentTypeSourceIngest = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/document-sources:stream",
                invalidContentTypeSourceUpload,
                sourceHeaders);
        final Response stream = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:stream",
                documentStream.getBytes(StandardCharsets.UTF_8),
                bearerHeaders);
        final Response putDocument = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-put-1\",\"metadata\":{\"format\":\"UTF8\",\"value\":\"metadata-only\"},"
                        + "\"fields\":[{\"name\":\"body\","
                        + "\"type\":\"TEXT\",\"value\":\"gamma\"}]}"),
                bearerHeaders);
        final Response keyedPutDocument = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-put-keyed\",\"documentKey\":\"doc-key-001\","
                        + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\","
                        + "\"value\":\"keyed unsupported text\"}]}"),
                bearerHeaders);
        final Response search = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response uppercaseSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"ALPHA\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response mixedCaseSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"bEtA\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response sourceSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"theta\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response docSourceSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"Legacy\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response docxSourceSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"DOCX\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response plainSourceSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"lightweight\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response markdownSourceSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"Markdown\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response htmlSourceSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"visible\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response htmlScriptSearch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"hiddenwolf\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response duplicateSearchField = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"query\":\"beta\",\"defaultField\":\"body\",\"maxHits\":10}"),
                bearerHeaders);
        final Response deleteByQuery = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/delete-by-query",
                json("{\"fieldId\":0,\"termHashHigh\":" + alphaHash.high()
                        + ",\"termHashLow\":" + alphaHash.low() + "}"),
                bearerHeaders);
        final Response createSubject = request(
                server,
                "POST",
                "/v1/security/subjects",
                json("{\"subjectId\":\"" + subjectId + "\"}"),
                bearerHeaders);
        final Response createSecurityIndex = request(
                server,
                "POST",
                "/v1/indexes",
                json("{\"indexId\":\"" + securityIndexId + "\",\"displayName\":\"HTTP Security\","
                        + "\"ownerSubjectId\":\"" + SUBJECT_ID + "\","
                        + "\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"),
                bearerHeaders);
        final IndexCatalogRegistry concreteCatalog = new IndexCatalogRegistry(fixture.serverRoot);
        concreteCatalog.upsertKeyReference(new CatalogKeyReferenceRecord(
                "key-http-unassigned",
                "memory:key-http-unassigned",
                KeyReferenceKind.TEST_IN_MEMORY,
                KeyReferenceScope.SECURITY_DOMAIN,
                KeyVerificationMethod.NONE,
                null,
                KeyAccessModel.EXTERNAL_PROVIDER_MANAGED));
        concreteCatalog.upsertKeyReference(new CatalogKeyReferenceRecord(
                "api-key-primary",
                "memory:api-secret",
                KeyReferenceKind.TEST_IN_MEMORY,
                KeyReferenceScope.SECURITY_DOMAIN,
                KeyVerificationMethod.NONE,
                null,
                KeyAccessModel.EXTERNAL_PROVIDER_MANAGED));
        final Response createRole = request(
                server,
                "POST",
                "/v1/security/roles",
                json("{\"roleId\":\"" + roleId + "\",\"permissions\":[\"INDEX_READ\"]}"),
                bearerHeaders);
        final Response updateRole = request(
                server,
                "POST",
                "/v1/security/roles:update-permissions",
                json("{\"roleId\":\"" + roleId + "\",\"permissions\":[\"INDEX_READ\",\"INDEX_WRITE\"]}"),
                bearerHeaders);
        final Response assignRole = request(
                server,
                "POST",
                "/v1/security/roles:assign",
                json("{\"subjectId\":\"" + subjectId + "\",\"roleId\":\"" + roleId + "\"}"),
                bearerHeaders);
        final Response createGroup = request(
                server,
                "POST",
                "/v1/security/groups",
                json("{\"groupId\":\"" + groupId + "\",\"displayName\":\"Operations\"}"),
                bearerHeaders);
        final Response addGroup = request(
                server,
                "POST",
                "/v1/security/groups:add-subject",
                json("{\"subjectId\":\"" + subjectId + "\",\"groupId\":\"" + groupId + "\"}"),
                bearerHeaders);
        final Response updateSubjectSecurity = request(
                server,
                "POST",
                "/v1/security/subjects:update-security",
                json("{\"subjectId\":\"" + subjectId + "\",\"maxClearanceLabel\":\"SECRET\","
                        + "\"maxClearanceRank\":4,\"compartments\":[\"ALPHA\"],"
                        + "\"integrityLabel\":\"APPROVED\",\"integrityRank\":3}"),
                bearerHeaders);
        final Response updateSessionAssurance = request(
                server,
                "POST",
                "/v1/security/session-assurance-policies",
                json("{\"policyId\":\"api-low\",\"enabled\":true,\"authenticationMethods\":[\"API_KEY\"],"
                        + "\"providerIds\":[\"api-key\"],\"maxClearanceLabel\":\"PUBLIC\","
                        + "\"maxClearanceRank\":1,\"allowedCompartments\":[\"ALPHA\"]}"),
                bearerHeaders);
        final Response transferIndexOwner = request(
                server,
                "POST",
                "/v1/security/indexes:transfer-owner",
                json("{\"indexId\":\"" + securityIndexId + "\",\"ownerSubjectId\":\"" + subjectId + "\"}"),
                bearerHeaders);
        final Response grantIndexAcl = request(
                server,
                "POST",
                "/v1/security/indexes:grant-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"principalKind\":\"SUBJECT\","
                        + "\"principalId\":\"" + subjectId + "\",\"permission\":\"INDEX_SEARCH\"}"),
                bearerHeaders);
        final Response indexSecurityWithAcl = request(server, "GET", "/v1/security/indexes", null, bearerHeaders);
        final Response revokeIndexAcl = request(
                server,
                "POST",
                "/v1/security/indexes:revoke-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"principalKind\":\"SUBJECT\","
                        + "\"principalId\":\"" + subjectId + "\",\"permission\":\"INDEX_SEARCH\"}"),
                bearerHeaders);
        final Response grantGroupIndexAcl = request(
                server,
                "POST",
                "/v1/security/indexes:grant-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"principalKind\":\"GROUP\","
                        + "\"principalId\":\"" + groupId + "\",\"permission\":\"INDEX_READ_METADATA\"}"),
                bearerHeaders);
        final Response grantRoleIndexAcl = request(
                server,
                "POST",
                "/v1/security/indexes:grant-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"principalKind\":\"ROLE\","
                        + "\"principalId\":\"" + roleId + "\",\"permission\":\"INDEX_READ_DOCUMENT\"}"),
                bearerHeaders);
        final Response indexSecurityWithGroupRoleAcl =
                request(server, "GET", "/v1/security/indexes", null, bearerHeaders);
        final Response revokeGroupIndexAcl = request(
                server,
                "POST",
                "/v1/security/indexes:revoke-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"principalKind\":\"GROUP\","
                        + "\"principalId\":\"" + groupId + "\",\"permission\":\"INDEX_READ_METADATA\"}"),
                bearerHeaders);
        final Response revokeRoleIndexAcl = request(
                server,
                "POST",
                "/v1/security/indexes:revoke-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"principalKind\":\"ROLE\","
                        + "\"principalId\":\"" + roleId + "\",\"permission\":\"INDEX_READ_DOCUMENT\"}"),
                bearerHeaders);
        final Response indexSecurityAfterGroupRoleRevoke =
                request(server, "GET", "/v1/security/indexes", null, bearerHeaders);
        final Response updateIndexConfidentiality = request(
                server,
                "POST",
                "/v1/security/indexes:update-confidentiality",
                json("{\"indexId\":\"" + securityIndexId + "\",\"classificationLevel\":\"SECRET\","
                        + "\"classificationRank\":4,\"compartments\":[\"ALPHA\"],"
                        + "\"policy\":{\"enabled\":false,\"readRule\":\"NO_READ_UP\","
                        + "\"writeRule\":\"NO_WRITE_DOWN\",\"compartmentRule\":\"REQUIRE_ALL\","
                        + "\"classificationLabel\":\"SECRET\",\"classificationRank\":4,"
                        + "\"compartments\":[\"ALPHA\"]}}"),
                bearerHeaders);
        final Response updateIndexIntegrity = request(
                server,
                "POST",
                "/v1/security/indexes:update-integrity",
                json("{\"indexId\":\"" + securityIndexId + "\",\"integrityLevel\":\"APPROVED\","
                        + "\"integrityRank\":3,\"trustedIngestRequired\":true,"
                        + "\"allowedIngestProfiles\":[\"trusted-ingest\"],"
                        + "\"policy\":{\"enabled\":false,\"readRule\":\"READ_UNRESTRICTED\","
                        + "\"writeRule\":\"NO_WRITE_UP\",\"integrityLabel\":\"APPROVED\","
                        + "\"integrityRank\":3,\"trustedIngestRequired\":true,"
                        + "\"allowedIngestProfiles\":[\"trusted-ingest\"]}}"),
                bearerHeaders);
        final Response updateIndexLevelRegistries = request(
                server,
                "POST",
                "/v1/security/indexes:update-level-registries",
                json("{\"indexId\":\"" + securityIndexId + "\","
                        + "\"confidentialityLevels\":["
                        + "{\"levelId\":\"ANONYMOUS\",\"rank\":0,\"enabled\":true},"
                        + "{\"levelId\":\"PUBLIC\",\"rank\":1,\"enabled\":true},"
                        + "{\"levelId\":\"SECRET\",\"rank\":4,\"enabled\":true},"
                        + "{\"levelId\":\"TOPSECRET\",\"rank\":5,\"enabled\":true}],"
                        + "\"integrityLevels\":["
                        + "{\"levelId\":\"ANONYMOUS\",\"rank\":0,\"enabled\":true},"
                        + "{\"levelId\":\"UNVERIFIED\",\"rank\":1,\"enabled\":true},"
                        + "{\"levelId\":\"APPROVED\",\"rank\":3,\"enabled\":true},"
                        + "{\"levelId\":\"REGULATORY_RECORD\",\"rank\":4,\"enabled\":true}]}"),
                bearerHeaders);
        final Response updateIndexAcceptedAuthentication = request(
                server,
                "POST",
                "/v1/security/indexes:update-accepted-authentication",
                json("{\"indexId\":\"" + securityIndexId + "\",\"allowedProviderIds\":[],"
                        + "\"allowedProviderKindIds\":[],\"allowedAuthenticationMethods\":[\"API_KEY\"],"
                        + "\"allowedEvidenceSchemaIds\":[],\"minimumAssuranceRank\":0,"
                        + "\"requireMfa\":false,\"allowDevelopmentProviders\":false,"
                        + "\"requireProductionEligibleProvider\":false,\"rejectPublicProviders\":false,"
                        + "\"serviceOnly\":false}"),
                bearerHeaders);
        final Response updateIndexConflict = request(
                server,
                "POST",
                "/v1/security/indexes:update-conflict",
                json("{\"indexId\":\"" + securityIndexId + "\",\"conflictClass\":\"client\","
                        + "\"conflictGroup\":\"alpha\",\"policy\":{\"enabled\":true,"
                        + "\"conflictClass\":\"client\",\"conflictGroup\":\"alpha\"}}"),
                bearerHeaders);
        final Response pipelineComponents = request(server, "GET", "/v1/pipelines/components", null, bearerHeaders);
        final Response pipelineTemplates = request(server, "GET", "/v1/pipelines/templates", null, bearerHeaders);
        final Response pipelineTemplateDetail = request(
                server,
                "GET",
                "/v1/pipelines/templates/plain-text-default",
                null,
                bearerHeaders);
        final String plainDescriptorFingerprint =
                jsonStringValue(pipelineTemplateDetail.body, "descriptorFingerprint");
        final Response createPipelineTemplate = request(
                server,
                "POST",
                "/v1/pipelines/templates",
                json("{\"templateId\":\"http-pipeline\",\"displayName\":\"HTTP Pipeline\","
                        + "\"descriptor\":" + pipelineDescriptorJson("http-pipeline", false) + "}"),
                bearerHeaders);
        final Response updatePipelineTemplate = request(
                server,
                "POST",
                "/v1/pipelines/templates:update",
                json("{\"templateId\":\"http-pipeline\",\"version\":1,"
                        + "\"descriptor\":" + pipelineDescriptorJson("http-pipeline", true) + "}"),
                bearerHeaders);
        final Response activatePipelineTemplate = request(
                server,
                "POST",
                "/v1/pipelines/templates:activate",
                json("{\"templateId\":\"http-pipeline\",\"version\":1}"),
                bearerHeaders);
        final Response simulatePipelineTemplate = request(
                server,
                "POST",
                "/v1/pipelines/templates/http-pipeline:simulate",
                json("{\"input\":\"Alpha BETA\"}"),
                bearerHeaders);
        final Response updateSimulationPolicy = request(
                server,
                "POST",
                "/v1/pipelines/components:update-simulation-policy",
                json("{\"componentId\":\"lowercase\",\"simulationPolicy\":\"PROHIBITED\"}"),
                bearerHeaders);
        final Response simulateProhibitedPipeline = request(
                server,
                "POST",
                "/v1/pipelines/templates/http-pipeline:simulate",
                json("{\"input\":\"Alpha BETA\"}"),
                bearerHeaders);
        final Response bindPipelineTemplate = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                json("{\"templateId\":\"plain-text-default\",\"version\":1,"
                        + "\"descriptorFingerprint\":\"" + plainDescriptorFingerprint + "\"}"),
                bearerHeaders);
        final Response forbiddenPipelineDescriptor = request(
                server,
                "POST",
                "/v1/pipelines/templates",
                json("{\"templateId\":\"bad-pipeline\",\"displayName\":\"Bad\","
                        + "\"descriptor\":{\"analyzerName\":\"bad\",\"tokenizerComponentId\":\"plain-text\","
                        + "\"className\":\"org.example.Bad\"}}"),
                bearerHeaders);
        final Response duplicatePipelineDescriptorField = request(
                server,
                "POST",
                "/v1/pipelines/descriptors:simulate",
                json("{\"input\":\"Alpha\",\"descriptor\":{\"analyzerName\":\"a\",\"analyzerName\":\"b\","
                        + "\"tokenizerComponentId\":\"plain-text\"}}"),
                bearerHeaders);
        final Response listIndexSecurity = request(server, "GET", "/v1/security/indexes", null, bearerHeaders);
        final Response malformedIndexAcl = request(
                server,
                "POST",
                "/v1/security/indexes:grant-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"principalKind\":\"SUBJECT\","
                        + "\"principalId\":\"" + subjectId + "\",\"permission\":\"NOT_A_PERMISSION\"}"),
                bearerHeaders);
        final Response unsupportedIndexAclPrincipal = request(
                server,
                "POST",
                "/v1/security/indexes:grant-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"principalKind\":\"DEVICE\","
                        + "\"principalId\":\"" + subjectId + "\",\"permission\":\"INDEX_SEARCH\"}"),
                bearerHeaders);
        final Response duplicateIndexAclField = request(
                server,
                "POST",
                "/v1/security/indexes:grant-acl",
                json("{\"indexId\":\"" + securityIndexId + "\",\"indexId\":\"idx-hidden-duplicate\","
                        + "\"principalKind\":\"SUBJECT\",\"principalId\":\"" + subjectId
                        + "\",\"permission\":\"INDEX_SEARCH\"}"),
                bearerHeaders);
        final Response duplicateNestedIndexSecurityField = request(
                server,
                "POST",
                "/v1/security/indexes:update-confidentiality",
                json("{\"indexId\":\"" + securityIndexId + "\",\"classificationLevel\":\"SECRET\","
                        + "\"classificationRank\":4,\"compartments\":[\"ALPHA\"],"
                        + "\"policy\":{\"enabled\":true,\"enabled\":false,\"readRule\":\"NO_READ_UP\","
                        + "\"writeRule\":\"NO_WRITE_DOWN\",\"compartmentRule\":\"REQUIRE_ALL\"}}"),
                bearerHeaders);
        final Response createExternalBinding = request(
                server,
                "POST",
                "/v1/security/external-bindings",
                json("{\"subjectId\":\"" + subjectId + "\",\"providerId\":\"trusted-proxy-mtls\","
                        + "\"certificateFingerprintSha256\":\"" + certificateFingerprint + "\"}"),
                bearerHeaders);
        final String mappingId = jsonStringValue(createExternalBinding.body, "mappingId");
        final Response duplicateExternalBinding = request(
                server,
                "POST",
                "/v1/security/external-bindings",
                json("{\"subjectId\":\"" + subjectId + "\",\"providerId\":\"trusted-proxy-mtls\","
                        + "\"certificateFingerprintSha256\":\"" + certificateFingerprint + "\"}"),
                bearerHeaders);
        final Response updateExternalBinding = request(
                server,
                "POST",
                "/v1/security/external-bindings:update",
                json("{\"mappingId\":\"" + mappingId + "\",\"subjectId\":\"" + subjectId
                        + "\",\"providerId\":\"trusted-proxy-mtls\","
                        + "\"certificateFingerprintSha256\":\"" + rotatedCertificateFingerprint + "\"}"),
                bearerHeaders);
        final Response listExternalBindings = request(
                server,
                "GET",
                "/v1/security/external-bindings",
                null,
                bearerHeaders);
        final Response disableExternalBinding = request(
                server,
                "POST",
                "/v1/security/external-bindings:disable",
                json("{\"mappingId\":\"" + mappingId + "\"}"),
                bearerHeaders);
        final Response missingExternalBindingUpdate = request(
                server,
                "POST",
                "/v1/security/external-bindings:update",
                json("{\"mappingId\":\"mapping-99999999-9999-9999-9999-999999999999\","
                        + "\"subjectId\":\"" + subjectId + "\",\"providerId\":\"trusted-proxy-mtls\","
                        + "\"certificateFingerprintSha256\":\"" + rotatedCertificateFingerprint + "\"}"),
                bearerHeaders);
        final Response missingExternalBindingDisable = request(
                server,
                "POST",
                "/v1/security/external-bindings:disable",
                json("{\"mappingId\":\"mapping-99999999-9999-9999-9999-999999999999\"}"),
                bearerHeaders);
        final Response malformedExternalBinding = request(
                server,
                "POST",
                "/v1/security/external-bindings",
                json("{\"subjectId\":\"" + subjectId + "\",\"providerId\":\"trusted-proxy-mtls\","
                        + "\"certificateFingerprintSha256\":\"not-a-fingerprint\"}"),
                bearerHeaders);
        final String externalEnrollmentPolicyBody = "{\"policyId\":\"policy-http-enrollment\","
                + "\"enabled\":true,\"mode\":\"PENDING_APPROVAL\",\"providerId\":\"trusted-proxy-mtls\","
                + "\"providerKindId\":\"trusted-proxy-mtls\",\"evidenceKindId\":\"MTLS_CLIENT_CERTIFICATE\","
                + "\"evidenceSchemaId\":\"egothor-trusted-proxy-mtls-v1\","
                + "\"audience\":\"egothor-server\",\"verificationComponentId\":\"trusted-reverse-proxy\","
                + "\"matchMode\":\"ANY\",\"defaultSecurityDomainId\":\"default\","
                + "\"defaultClearanceLabel\":\"PUBLIC\",\"defaultClearanceRank\":0,"
                + "\"defaultIntegrityLabel\":\"LOW\",\"defaultIntegrityRank\":0,"
                + "\"defaultCompartments\":[],\"defaultGroupIds\":[],\"defaultRoleIds\":[],"
                + "\"pendingTtlMinutes\":1440}";
        final Response createExternalEnrollmentPolicy = request(
                server,
                "POST",
                "/v1/security/external-enrollment-policies",
                json(externalEnrollmentPolicyBody),
                bearerHeaders);
        final Response updateExternalEnrollmentPolicy = request(
                server,
                "POST",
                "/v1/security/external-enrollment-policies:update",
                json(externalEnrollmentPolicyBody),
                bearerHeaders);
        final Response listExternalEnrollmentPolicies = request(
                server,
                "GET",
                "/v1/security/external-enrollment-policies",
                null,
                bearerHeaders);
        final Response duplicateExternalEnrollmentPolicy = request(
                server,
                "POST",
                "/v1/security/external-enrollment-policies",
                json("{\"policyId\":\"policy-http-enrollment\",\"policyId\":\"policy-hidden\","
                        + "\"enabled\":true,\"mode\":\"PENDING_APPROVAL\","
                        + "\"providerId\":\"trusted-proxy-mtls\","
                        + "\"providerKindId\":\"trusted-proxy-mtls\",\"pendingTtlMinutes\":1440}"),
                bearerHeaders);
        final Response malformedExternalEnrollmentPolicy = request(
                server,
                "POST",
                "/v1/security/external-enrollment-policies:update",
                json("{\"policyId\":\"policy-http-enrollment\",\"enabled\":true,\"mode\":\"NOT_A_MODE\","
                        + "\"providerId\":\"trusted-proxy-mtls\","
                        + "\"providerKindId\":\"trusted-proxy-mtls\",\"pendingTtlMinutes\":1440}"),
                bearerHeaders);
        final Response elevatedExternalEnrollmentPolicy = request(
                server,
                "POST",
                "/v1/security/external-enrollment-policies:update",
                json(externalEnrollmentPolicyBody.replace("\"defaultClearanceRank\":0", "\"defaultClearanceRank\":1")),
                bearerHeaders);
        final Response invalidTtlExternalEnrollmentPolicy = request(
                server,
                "POST",
                "/v1/security/external-enrollment-policies:update",
                json(externalEnrollmentPolicyBody.replace("\"pendingTtlMinutes\":1440", "\"pendingTtlMinutes\":10081")),
                bearerHeaders);
        final Response malformedApproveExternalEnrollment = request(
                server,
                "POST",
                "/v1/security/external-enrollments:approve",
                json("{\"enrollmentId\":7}"),
                bearerHeaders);
        final Response malformedSimulateExternalEnrollment = request(
                server,
                "POST",
                "/v1/security/external-enrollments:simulate",
                json("{\"providerId\":\"trusted-proxy-mtls\","
                        + "\"certificateFingerprintSha256\":\"not-a-fingerprint\"}"),
                bearerHeaders);
        final Response disableExternalEnrollmentPolicy = request(
                server,
                "POST",
                "/v1/security/external-enrollment-policies:disable",
                json("{\"policyId\":\"policy-http-enrollment\"}"),
                bearerHeaders);
        final Response listSubjects = request(server, "GET", "/v1/security/subjects", null, bearerHeaders);
        final Response listGroups = request(server, "GET", "/v1/security/groups", null, bearerHeaders);
        final Response listRoles = request(server, "GET", "/v1/security/roles", null, bearerHeaders);
        final Response permissions = request(server, "GET", "/v1/security/permissions", null, bearerHeaders);
        final Response malformedRoleUpdate = request(
                server,
                "POST",
                "/v1/security/roles:update-permissions",
                json("{\"roleId\":\"" + roleId + "\",\"permissions\":[]}"),
                bearerHeaders);
        final Response revokeRole = request(
                server,
                "POST",
                "/v1/security/roles:revoke",
                json("{\"subjectId\":\"" + subjectId + "\",\"roleId\":\"" + roleId + "\"}"),
                bearerHeaders);
        final Response removeGroup = request(
                server,
                "POST",
                "/v1/security/groups:remove-subject",
                json("{\"subjectId\":\"" + subjectId + "\",\"groupId\":\"" + groupId + "\"}"),
                bearerHeaders);
        final Response keyProviders = request(server, "GET", "/v1/security/key-providers", null, bearerHeaders);
        final Response adminKeysBefore = request(server, "GET", "/v1/security/keys", null, bearerHeaders);
        final Response apiKeysBefore = request(server, "GET", "/v1/security/api-keys", null, bearerHeaders);
        final byte[] issueApiKeyRequest = json("{\"subjectId\":\"" + subjectId
                + "\",\"verificationSecretRef\":\"api-key-primary\","
                + "\"notAfter\":\"2026-06-09T00:00:00Z\"}");
        final Response issueWithUnassignedVerifier = request(
                server, "POST", "/v1/security/api-keys:issue", issueApiKeyRequest, bearerHeaders);
        final Response assignVerifier = request(
                server, "POST", "/v1/security/keys:assign",
                json("{\"keyReferenceId\":\"api-key-primary\",\"ownerSubjectId\":\"" + SUBJECT_ID + "\"}"),
                bearerHeaders);
        final Response issueApiKey = request(
                server,
                "POST",
                "/v1/security/api-keys:issue",
                issueApiKeyRequest,
                bearerHeaders);
        assertEquals(422, issueWithUnassignedVerifier.status, issueWithUnassignedVerifier.body);
        assertEquals("KEY_UNAVAILABLE", jsonStringField(issueWithUnassignedVerifier.body, "code"));
        assertFalse(issueWithUnassignedVerifier.body.contains("oneTimeSecret"));
        assertEquals(200, assignVerifier.status, assignVerifier.body);
        final String issuedApiKeyCredentialId = jsonStringField(issueApiKey.body, "credentialId");
        final String issuedApiKeySecret = jsonStringField(issueApiKey.body, "oneTimeSecret");
        final Response apiKeysAfterIssue = request(server, "GET", "/v1/security/api-keys", null, bearerHeaders);
        final Response disableApiKey = request(
                server,
                "POST",
                "/v1/security/api-keys:disable",
                json("{\"credentialId\":\"" + issuedApiKeyCredentialId + "\"}"),
                bearerHeaders);
        final Response disabledApiKeyAuthentication = request(
                server,
                "GET",
                "/v1/session/current",
                null,
                Map.of("Authorization", "Bearer " + issuedApiKeySecret));
        final Response apiKeysAfterDisable = request(server, "GET", "/v1/security/api-keys", null, bearerHeaders);
        final Response hiddenDisableApiKey = request(
                server,
                "POST",
                "/v1/security/api-keys:disable",
                json("{\"credentialId\":\"api-key-hidden\"}"),
                bearerHeaders);
        final Response generateOwnKey = request(
                server,
                "POST",
                "/v1/security/keys:generate",
                json("{\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"keyReferenceId\":\"key-http-own\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-256\"}"),
                bearerHeaders);
        final Response generateVerifierKey = request(
                server,
                "POST",
                "/v1/security/keys:generate",
                json("{\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"keyReferenceId\":\"api-key-http-verifier\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-256\"}"),
                bearerHeaders);
        final Response issueUsingGeneratedVerifier = request(
                server,
                "POST",
                "/v1/security/api-keys:issue",
                json("{\"subjectId\":\"" + subjectId
                        + "\",\"verificationSecretRef\":\"api-key-http-verifier\"}"),
                bearerHeaders);
        final Response deleteVerifierKey = request(
                server,
                "POST",
                "/v1/security/keys:delete-own",
                json("{\"keyReferenceId\":\"api-key-http-verifier\"}"),
                bearerHeaders);
        final Response generateTotpKey = request(
                server,
                "POST",
                "/v1/security/keys:generate",
                json("{\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"keyReferenceId\":\"mfa-totp-http-key\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-128\"}"),
                bearerHeaders);
        final Response deleteTotpKey = request(
                server,
                "POST",
                "/v1/security/keys:delete-own",
                json("{\"keyReferenceId\":\"mfa-totp-http-key\"}"),
                bearerHeaders);
        final Response generateDeleteKey = request(
                server,
                "POST",
                "/v1/security/keys:generate",
                json("{\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"keyReferenceId\":\"key-http-delete\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-256\"}"),
                bearerHeaders);
        final Response generateInUseKey = request(
                server,
                "POST",
                "/v1/security/keys:generate",
                json("{\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"keyReferenceId\":\"key-http-in-use\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-256\"}"),
                bearerHeaders);
        final Response importKey = request(
                server,
                "POST",
                "/v1/security/keys:import",
                json("{\"filename\":\"http-import-key.bin\",\"ownerSubjectId\":\"" + subjectId
                        + "\",\"keyReferenceId\":\"key-http-imported\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-256\"}"),
                bearerHeaders);
        final Response assignKey = request(
                server,
                "POST",
                "/v1/security/keys:assign",
                json("{\"keyReferenceId\":\"key-http-unassigned\",\"ownerSubjectId\":\"" + subjectId + "\"}"),
                bearerHeaders);
        concreteCatalog.updateIndex(securityIndexId, record -> new CatalogIndexRecord(
                record.indexId(),
                record.displayName(),
                record.relativeStoragePath(),
                record.ownerSubjectId(),
                record.state(),
                record.offlineReason(),
                record.configFingerprint(),
                record.security(),
                new CatalogTermHashDerivationRef(
                        "termhash-keyed",
                        "HMAC_SHA256_TRUNC128",
                        1,
                        "INDEX",
                        "key-http-in-use",
                        true),
                record.profileRefs(),
                record.pipelineRefs()));
        final Response ownKeys = request(server, "GET", "/v1/security/keys/own", null, bearerHeaders);
        final Response adminKeysAfter = request(server, "GET", "/v1/security/keys", null, bearerHeaders);
        final Response disableOwnKey = request(
                server,
                "POST",
                "/v1/security/keys:disable-own",
                json("{\"keyReferenceId\":\"key-http-own\"}"),
                bearerHeaders);
        final Response deleteOwnKey = request(
                server,
                "POST",
                "/v1/security/keys:delete-own",
                json("{\"keyReferenceId\":\"key-http-delete\"}"),
                bearerHeaders);
        final Response deleteInUseKey = request(
                server,
                "POST",
                "/v1/security/keys:delete-own",
                json("{\"keyReferenceId\":\"key-http-in-use\"}"),
                bearerHeaders);
        final Response generateUnsupportedKey = request(
                server,
                "POST",
                "/v1/security/keys:generate",
                json("{\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"keyReferenceId\":\"key-http-kms\","
                        + "\"providerKind\":\"KMS\",\"algorithmId\":\"AES-256\"}"),
                bearerHeaders);
        final Response malformedKeyKind = request(
                server,
                "POST",
                "/v1/security/keys:generate",
                json("{\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"keyReferenceId\":\"key-http-hidden\","
                        + "\"providerKind\":\"DEVICE\",\"algorithmId\":\"AES-256\"}"),
                bearerHeaders);
        final Response auditEvents = request(
                server,
                "GET",
                "/v1/security/audit-events?limit=3",
                null,
                bearerHeaders);
        final Response invalidAuditLimit = request(
                server,
                "GET",
                "/v1/security/audit-events?limit=101",
                null,
                bearerHeaders);
        final Response readiness = request(server, "GET", "/v1/health/ready?details=true", null, bearerHeaders);

        assertEquals(200, session.status, session.body);
        assertEquals(200, authenticatedTransportSession.status, authenticatedTransportSession.body);
        assertEquals(201, create.status, create.body);
        assertEquals(200, list.status, list.body);
        assertEquals(200, open.status, open.body);
        assertEquals(200, listAfterOpen.status, listAfterOpen.body);
        assertEquals(202, sourceIngest.status, sourceIngest.body);
        assertEquals(207, malformedSourceIngest.status, malformedSourceIngest.body);
        assertEquals(207, invalidContentTypeSourceIngest.status, invalidContentTypeSourceIngest.body);
        assertEquals(202, stream.status, stream.body);
        assertEquals(202, putDocument.status, putDocument.body);
        assertEquals(202, keyedPutDocument.status, keyedPutDocument.body);
        assertEquals(200, search.status, search.body);
        assertEquals(200, uppercaseSearch.status, uppercaseSearch.body);
        assertEquals(200, mixedCaseSearch.status, mixedCaseSearch.body);
        assertEquals(200, sourceSearch.status, sourceSearch.body);
        assertEquals(200, docSourceSearch.status, docSourceSearch.body);
        assertEquals(200, docxSourceSearch.status, docxSourceSearch.body);
        assertEquals(200, plainSourceSearch.status, plainSourceSearch.body);
        assertEquals(200, markdownSourceSearch.status, markdownSourceSearch.body);
        assertEquals(200, htmlSourceSearch.status, htmlSourceSearch.body);
        assertEquals(200, htmlScriptSearch.status, htmlScriptSearch.body);
        assertEquals(400, duplicateSearchField.status, duplicateSearchField.body);
        assertEquals(200, deleteByQuery.status, deleteByQuery.body);
        assertEquals(201, createSubject.status, createSubject.body);
        assertEquals(201, createSecurityIndex.status, createSecurityIndex.body);
        assertEquals(201, createRole.status, createRole.body);
        assertEquals(200, updateRole.status, updateRole.body);
        assertEquals(200, assignRole.status, assignRole.body);
        assertEquals(201, createGroup.status, createGroup.body);
        assertEquals(200, addGroup.status, addGroup.body);
        assertEquals(200, updateSubjectSecurity.status, updateSubjectSecurity.body);
        assertEquals(200, updateSessionAssurance.status, updateSessionAssurance.body);
        assertEquals(200, transferIndexOwner.status, transferIndexOwner.body);
        assertEquals(200, grantIndexAcl.status, grantIndexAcl.body);
        assertEquals(200, indexSecurityWithAcl.status, indexSecurityWithAcl.body);
        assertEquals(200, revokeIndexAcl.status, revokeIndexAcl.body);
        assertEquals(200, grantGroupIndexAcl.status, grantGroupIndexAcl.body);
        assertEquals(200, grantRoleIndexAcl.status, grantRoleIndexAcl.body);
        assertEquals(200, indexSecurityWithGroupRoleAcl.status, indexSecurityWithGroupRoleAcl.body);
        assertEquals(200, revokeGroupIndexAcl.status, revokeGroupIndexAcl.body);
        assertEquals(200, revokeRoleIndexAcl.status, revokeRoleIndexAcl.body);
        assertEquals(200, indexSecurityAfterGroupRoleRevoke.status, indexSecurityAfterGroupRoleRevoke.body);
        assertEquals(200, updateIndexConfidentiality.status, updateIndexConfidentiality.body);
        assertEquals(200, updateIndexIntegrity.status, updateIndexIntegrity.body);
        assertEquals(200, updateIndexLevelRegistries.status, updateIndexLevelRegistries.body);
        assertEquals(200, updateIndexConflict.status, updateIndexConflict.body);
        assertEquals(200, updateIndexAcceptedAuthentication.status, updateIndexAcceptedAuthentication.body);
        assertEquals(200, pipelineComponents.status, pipelineComponents.body);
        assertEquals(200, pipelineTemplates.status, pipelineTemplates.body);
        assertEquals(200, pipelineTemplateDetail.status, pipelineTemplateDetail.body);
        assertEquals(201, createPipelineTemplate.status, createPipelineTemplate.body);
        assertEquals(200, updatePipelineTemplate.status, updatePipelineTemplate.body);
        assertEquals(200, activatePipelineTemplate.status, activatePipelineTemplate.body);
        assertEquals(200, simulatePipelineTemplate.status, simulatePipelineTemplate.body);
        assertEquals(200, updateSimulationPolicy.status, updateSimulationPolicy.body);
        assertEquals(422, simulateProhibitedPipeline.status, simulateProhibitedPipeline.body);
        assertEquals(200, bindPipelineTemplate.status, bindPipelineTemplate.body);
        assertEquals(400, forbiddenPipelineDescriptor.status, forbiddenPipelineDescriptor.body);
        assertEquals(400, duplicatePipelineDescriptorField.status, duplicatePipelineDescriptorField.body);
        assertEquals(200, listIndexSecurity.status, listIndexSecurity.body);
        assertEquals(400, malformedIndexAcl.status, malformedIndexAcl.body);
        assertEquals(400, unsupportedIndexAclPrincipal.status, unsupportedIndexAclPrincipal.body);
        assertEquals(400, duplicateIndexAclField.status, duplicateIndexAclField.body);
        assertEquals(400, duplicateNestedIndexSecurityField.status, duplicateNestedIndexSecurityField.body);
        assertEquals(201, createExternalBinding.status, createExternalBinding.body);
        assertEquals(422, duplicateExternalBinding.status, duplicateExternalBinding.body);
        assertEquals(200, updateExternalBinding.status, updateExternalBinding.body);
        assertEquals(200, listExternalBindings.status, listExternalBindings.body);
        assertEquals(200, disableExternalBinding.status, disableExternalBinding.body);
        assertEquals(422, missingExternalBindingUpdate.status, missingExternalBindingUpdate.body);
        assertEquals(422, missingExternalBindingDisable.status, missingExternalBindingDisable.body);
        assertEquals(400, malformedExternalBinding.status, malformedExternalBinding.body);
        assertEquals(201, createExternalEnrollmentPolicy.status, createExternalEnrollmentPolicy.body);
        assertEquals(200, updateExternalEnrollmentPolicy.status, updateExternalEnrollmentPolicy.body);
        assertEquals(200, listExternalEnrollmentPolicies.status, listExternalEnrollmentPolicies.body);
        assertEquals(400, duplicateExternalEnrollmentPolicy.status, duplicateExternalEnrollmentPolicy.body);
        assertEquals(400, malformedExternalEnrollmentPolicy.status, malformedExternalEnrollmentPolicy.body);
        assertEquals(422, elevatedExternalEnrollmentPolicy.status, elevatedExternalEnrollmentPolicy.body);
        assertEquals(422, invalidTtlExternalEnrollmentPolicy.status, invalidTtlExternalEnrollmentPolicy.body);
        assertEquals(400, malformedApproveExternalEnrollment.status, malformedApproveExternalEnrollment.body);
        assertEquals(400, malformedSimulateExternalEnrollment.status, malformedSimulateExternalEnrollment.body);
        assertEquals(200, disableExternalEnrollmentPolicy.status, disableExternalEnrollmentPolicy.body);
        assertEquals(200, listSubjects.status, listSubjects.body);
        assertEquals(200, listGroups.status, listGroups.body);
        assertEquals(200, listRoles.status, listRoles.body);
        assertEquals(200, permissions.status, permissions.body);
        assertEquals(400, malformedRoleUpdate.status, malformedRoleUpdate.body);
        assertEquals(200, revokeRole.status, revokeRole.body);
        assertEquals(200, removeGroup.status, removeGroup.body);
        assertEquals(200, keyProviders.status, keyProviders.body);
        assertEquals(200, adminKeysBefore.status, adminKeysBefore.body);
        assertEquals(200, apiKeysBefore.status, apiKeysBefore.body);
        assertEquals(201, issueApiKey.status, issueApiKey.body);
        assertEquals(200, apiKeysAfterIssue.status, apiKeysAfterIssue.body);
        assertEquals(200, disableApiKey.status, disableApiKey.body);
        assertEquals(401, disabledApiKeyAuthentication.status, disabledApiKeyAuthentication.body);
        assertEquals(200, apiKeysAfterDisable.status, apiKeysAfterDisable.body);
        assertEquals(422, hiddenDisableApiKey.status, hiddenDisableApiKey.body);
        assertEquals(201, generateOwnKey.status, generateOwnKey.body);
        assertEquals(201, generateDeleteKey.status, generateDeleteKey.body);
        assertEquals(201, generateInUseKey.status, generateInUseKey.body);
        assertEquals(201, importKey.status, importKey.body);
        assertFalse(Files.exists(importFile));
        assertEquals(200, assignKey.status, assignKey.body);
        assertEquals(200, ownKeys.status, ownKeys.body);
        assertEquals(200, adminKeysAfter.status, adminKeysAfter.body);
        assertEquals(200, disableOwnKey.status, disableOwnKey.body);
        assertEquals(200, deleteOwnKey.status, deleteOwnKey.body);
        assertEquals(422, deleteInUseKey.status, deleteInUseKey.body);
        assertEquals(422, generateUnsupportedKey.status, generateUnsupportedKey.body);
        assertEquals(400, malformedKeyKind.status, malformedKeyKind.body);
        assertEquals(200, auditEvents.status, auditEvents.body);
        assertEquals(422, invalidAuditLimit.status, invalidAuditLimit.body);
        assertEquals(200, readiness.status, readiness.body);
        assertTrue(session.body.contains("\"state\":\"AUTHENTICATED\""));
        assertTrue(session.body.contains("\"authenticationMethodFamily\":\"API_KEY\""));
        assertTrue(session.body.contains("\"subjectId\":\"" + SUBJECT_ID + "\""));
        assertTrue(session.body.contains("\"adminCapabilities\""));
        assertTrue(session.body.contains("\"adminConsole\":true"));
        assertTrue(session.body.contains("\"indexLifecycle\":true"));
        assertTrue(session.body.contains("\"securityAdministration\":true"));
        assertTrue(session.body.contains("\"accessPolicyAdministration\":true"));
        assertTrue(session.body.contains("\"operationsAdministration\":true"));
        assertTrue(session.body.contains("\"keyProviderAdministration\":true"));
        assertTrue(session.body.contains("\"pipelineAdministration\":true"));
        assertTrue(session.body.contains("\"auditRead\":true"));
        assertFalse(session.body.contains(authentication.token));
        assertFalse(session.body.contains("\"roles\""));
        assertFalse(session.body.contains("\"groups\""));
        assertFalse(session.body.contains("\"permissions\""));
        assertFalse(session.body.contains("\"claims\""));
        assertFalse(session.body.contains("\"providerId\""));
        assertEquals(200, ordinarySession.status, ordinarySession.body);
        assertTrue(ordinarySession.body.contains("\"state\":\"AUTHENTICATED\""));
        assertTrue(ordinarySession.body.contains("\"subjectId\":\"" + ordinarySubjectId + "\""));
        assertTrue(ordinarySession.body.contains("\"adminCapabilities\""));
        assertTrue(ordinarySession.body.contains("\"adminConsole\":false"));
        assertTrue(ordinarySession.body.contains("\"indexLifecycle\":false"));
        assertTrue(ordinarySession.body.contains("\"securityAdministration\":false"));
        assertFalse(ordinarySession.body.contains("\"roles\""));
        assertFalse(ordinarySession.body.contains("\"groups\""));
        assertFalse(ordinarySession.body.contains("\"permissions\""));
        assertFalse(ordinarySession.body.contains("\"claims\""));
        assertFalse(ordinarySession.body.contains("\"providerId\""));
        assertTrue(authenticatedTransportSession.body.contains("\"subjectId\":\"" + SUBJECT_ID + "\""));
        assertTrue(authenticatedTransportSession.body.contains("\"requestId\""));
        assertFalse(authenticatedTransportSession.body.contains("\"state\""));
        assertFalse(authenticatedTransportSession.body.contains("\"authenticationMethodFamily\""));
        assertFalse(authenticatedTransportSession.body.contains("\"adminCapabilities\""));
        assertFalse(authenticatedTransportSession.body.contains(authentication.token));
        assertTrue(list.body.contains(indexId));
        assertTrue(list.body.contains("\"maySearch\":false"));
        assertTrue(list.body.contains("\"searchUnavailableReason\":\"INDEX_NOT_OPEN\""));
        assertTrue(listAfterOpen.body.contains("\"maySearch\":true"));
        assertFalse(listAfterOpen.body.contains("\"searchUnavailableReason\""));
        assertTrue(sourceIngest.body.contains("\"acceptedCount\":8"));
        assertTrue(malformedSourceIngest.body.contains("\"rejectedCount\":1"));
        assertTrue(malformedSourceIngest.body.contains("EXTRACTION_REJECTED_MALFORMED_INPUT"));
        assertFalse(malformedSourceIngest.body.contains("malformed.txt"));
        assertTrue(invalidContentTypeSourceIngest.body.contains("\"rejectedCount\":6"));
        assertTrue(invalidContentTypeSourceIngest.body.contains("UNSUPPORTED_SOURCE_FORMAT"));
        assertFalse(invalidContentTypeSourceIngest.body.contains("invalid content type secret"));
        assertTrue(stream.body.contains("\"acceptedCount\":1"));
        assertTrue(putDocument.body.contains("\"status\":\"ADDED\""));
        assertTrue(putDocument.body.contains("\"acceptedCount\":1"));
        assertTrue(putDocument.body.contains("\"failedCount\":0"));
        assertTrue(keyedPutDocument.body.contains("\"status\":\"ADDED\""));
        assertTrue(keyedPutDocument.body.contains("\"acceptedCount\":1"));
        assertTrue(keyedPutDocument.body.contains("\"failedCount\":0"));
        assertTrue(search.body.contains("\"offset\":0"));
        assertTrue(search.body.contains("\"limit\":10"));
        assertTrue(search.body.contains("\"returnedCount\":1"));
        assertTrue(search.body.contains("\"totalCountDisclosure\":\"REPORTED\""));
        assertTrue(search.body.contains("\"totalCount\":1"));
        assertTrue(search.body.contains("\"rank\":1"));
        assertTrue(search.body.contains("\"fallbackText\":\"Result 1\""));
        assertTrue(search.body.contains("\"displayMetadata\":{\"state\":\"NOT_RETURNED\""));
        assertTrue(uppercaseSearch.body.contains("\"returnedCount\":1"));
        assertTrue(uppercaseSearch.body.contains("\"rank\":1"));
        assertTrue(uppercaseSearch.body.contains("\"displayMetadata\":{\"state\":\"NOT_RETURNED\""));
        assertTrue(mixedCaseSearch.body.contains("\"returnedCount\":1"));
        assertTrue(mixedCaseSearch.body.contains("\"rank\":1"));
        assertTrue(mixedCaseSearch.body.contains("\"displayMetadata\":{\"state\":\"NOT_RETURNED\""));
        assertEquals(200, sourceSearch.status, sourceSearch.body);
        assertTrue(sourceSearch.body.contains("\"returnedCount\":1"));
        assertTrue(sourceSearch.body.contains("\"displayMetadata\":{\"state\":\"AVAILABLE\""));
        assertTrue(sourceSearch.body.contains("\"profile\":\"egothor.search-result.v2\""));
        assertTrue(sourceSearch.body.contains("\"url\":\"https://docs.example.test/source.odt\""));
        assertTrue(sourceSearch.body.contains("\"title\":\"theta source upload text\""));
        assertTrue(sourceSearch.body.contains("\"description\":\"theta source upload text\""));
        assertTrue(sourceSearch.body.contains("\"source\":\"ODT\""));
        assertTrue(sourceSearch.body.contains("\"contentType\":\"application/vnd.oasis.opendocument.text\""));
        assertFalse(sourceSearch.body.contains("sourceDescriptor"));
        assertFalse(sourceSearch.body.contains("seedMetadata"));
        assertSourceMetadata(
                docSourceSearch,
                "https://docs.example.test/source.doc",
                "Legacy DOC baseline fixture text.",
                "DOC",
                "application/msword");
        assertSourceMetadata(
                docxSourceSearch,
                "https://docs.example.test/source.docx",
                "DOCX route metadata text",
                "DOCX",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        assertSourceMetadataWithDescription(
                plainSourceSearch,
                "https://docs.example.test/source.txt",
                "Plain Source Title",
                "Plain Source Title Plain source unique text finds lightweight extraction.",
                "source",
                "text/plain");
        assertSourceMetadataWithDescription(
                markdownSourceSearch,
                "https://docs.example.test/source.md",
                "Markdown Source Title",
                "Markdown prose unique text finds raw source ingestion.",
                "source",
                "text/markdown; charset=UTF-8");
        assertSourceMetadataWithDescription(
                htmlSourceSearch,
                "https://docs.example.test/source.html",
                "HTML Source Title",
                "HTML Source Title HTML visible unique text finds raw source ingestion.",
                "source",
                "text/html; charset=\\\"utf-8\\\"");
        assertEquals(200, htmlScriptSearch.status, htmlScriptSearch.body);
        assertTrue(htmlScriptSearch.body.contains("\"returnedCount\":0"), htmlScriptSearch.body);
        assertTrue(deleteByQuery.body.contains("\"deletedDocuments\":1"));
        assertTrue(listSubjects.body.contains(subjectId));
        assertTrue(listSubjects.body.contains("\"maxClearanceLabel\":\"SECRET\""));
        assertTrue(listGroups.body.contains(groupId));
        assertTrue(listGroups.body.contains(subjectId));
        assertTrue(listRoles.body.contains(roleId));
        assertTrue(listRoles.body.contains("INDEX_WRITE"));
        assertTrue(permissions.body.contains("SECURITY_ADMIN"));
        assertTrue(indexSecurityWithAcl.body.contains(securityIndexId));
        assertTrue(indexSecurityWithAcl.body.contains(subjectId));
        assertTrue(indexSecurityWithAcl.body.contains("INDEX_SEARCH"));
        assertTrue(indexSecurityWithGroupRoleAcl.body.contains(groupId));
        assertTrue(indexSecurityWithGroupRoleAcl.body.contains(roleId));
        assertTrue(indexSecurityWithGroupRoleAcl.body.contains("INDEX_READ_METADATA"));
        assertTrue(indexSecurityWithGroupRoleAcl.body.contains("INDEX_READ_DOCUMENT"));
        assertFalse(indexSecurityAfterGroupRoleRevoke.body.contains(groupId));
        assertFalse(indexSecurityAfterGroupRoleRevoke.body.contains(roleId));
        assertTrue(listIndexSecurity.body.contains("\"ownerSubjectId\":\"" + subjectId + "\""));
        assertTrue(listIndexSecurity.body.contains("\"classificationLevel\":\"SECRET\""));
        assertTrue(listIndexSecurity.body.contains("\"integrityLevel\":\"APPROVED\""));
        assertTrue(listIndexSecurity.body.contains("\"levelId\":\"TOPSECRET\""));
        assertTrue(listIndexSecurity.body.contains("\"conflictClass\":\"client\""));
        assertTrue(listIndexSecurity.body.contains("\"allowedAuthenticationMethods\":[\"API_KEY\"]"));
        assertTrue(pipelineComponents.body.contains("\"componentId\":\"plain-text\""));
        assertTrue(pipelineComponents.body.contains("\"simulationPolicy\":\"ALLOWED\""));
        assertTrue(pipelineTemplates.body.contains("\"templateId\":\"plain-text-default\""));
        assertTrue(pipelineTemplateDetail.body.contains("\"descriptorFingerprint\":\"" + plainDescriptorFingerprint + "\""));
        assertTrue(createPipelineTemplate.body.contains("\"state\":\"DRAFT\""));
        assertTrue(updatePipelineTemplate.body.contains("\"tokenFilterComponentIds\":[\"lowercase\"]"));
        assertTrue(activatePipelineTemplate.body.contains("\"state\":\"ACTIVE\""));
        assertTrue(simulatePipelineTemplate.body.contains("\"token\":\"alpha\""));
        assertTrue(updateSimulationPolicy.body.contains("\"simulationPolicy\":\"PROHIBITED\""));
        assertTrue(simulateProhibitedPipeline.body.contains("SIMULATION_PROHIBITED"));
        assertTrue(bindPipelineTemplate.body.contains("\"status\":\"BOUND_PIPELINE\""));
        assertTrue(createExternalBinding.body.contains("\"binding\""));
        assertTrue(listExternalBindings.body.contains(mappingId));
        assertTrue(listExternalBindings.body.contains(rotatedCertificateFingerprint));
        assertTrue(disableExternalBinding.body.contains("\"enabled\":false"));
        assertTrue(keyProviders.body.contains("\"providerKind\":\"TEST_IN_MEMORY\""));
        assertTrue(keyProviders.body.contains("\"generateSupported\":true"));
        assertTrue(keyProviders.body.contains("\"importSupported\":true"));
        assertTrue(keyProviders.body.contains("\"deleteSupported\":true"));
        assertTrue(keyProviders.body.contains("\"discoveryStatus\":\"CONFIGURED_UNSUPPORTED\""));
        assertTrue(adminKeysBefore.body.contains("\"keyCount\":2"));
        assertTrue(apiKeysBefore.body.contains("\"apiKeyCount\":2"), apiKeysBefore.body);
        assertTrue(issueApiKey.body.contains("\"custody\":\"DISPLAY_ONCE\""));
        assertTrue(issueApiKey.body.contains("\"oneTimeSecret\":\"api-key-"));
        assertTrue(issuedApiKeyCredentialId.startsWith("api-key-"));
        assertTrue(issuedApiKeySecret.startsWith(issuedApiKeyCredentialId + "."));
        assertTrue(apiKeysAfterIssue.body.contains(issuedApiKeyCredentialId));
        assertTrue(apiKeysAfterIssue.body.contains("\"status\":\"ACTIVE\""));
        assertTrue(disableApiKey.body.contains("\"status\":\"SUCCESS\""));
        assertTrue(disabledApiKeyAuthentication.body.contains("UNAUTHENTICATED"));
        assertTrue(apiKeysAfterDisable.body.contains(issuedApiKeyCredentialId));
        assertTrue(apiKeysAfterDisable.body.contains("\"status\":\"DISABLED\""));
        assertTrue(hiddenDisableApiKey.body.contains("API_KEY_UNAVAILABLE"));
        assertFalse(disabledApiKeyAuthentication.body.contains(issuedApiKeySecret));
        assertFalse(disabledApiKeyAuthentication.body.contains(issuedApiKeyCredentialId));
        assertFalse(disabledApiKeyAuthentication.body.contains(subjectId));
        assertFalse(apiKeysAfterIssue.body.contains(issuedApiKeySecret));
        assertFalse(apiKeysAfterDisable.body.contains(issuedApiKeySecret));
        assertFalse(apiKeysAfterIssue.body.contains("api-key-primary"));
        assertFalse(apiKeysAfterDisable.body.contains("api-key-primary"));
        assertTrue(ownKeys.body.contains("\"keyReferenceId\":\"key-http-own\""));
        assertTrue(ownKeys.body.contains("\"keyReferenceId\":\"key-http-in-use\""));
        assertTrue(ownKeys.body.contains("\"usageReferences\":[\"idx-http-security_TERM_HASH_DERIVATION\"]"));
        assertTrue(adminKeysAfter.body.contains("\"keyReferenceId\":\"key-http-imported\""));
        assertTrue(adminKeysAfter.body.contains("\"keyReferenceId\":\"key-http-unassigned\""));
        assertTrue(adminKeysAfter.body.contains("\"ownerSubjectId\":\"" + subjectId + "\""));
        assertTrue(disableOwnKey.body.contains("\"status\":\"SUCCESS\""));
        assertTrue(deleteOwnKey.body.contains("\"status\":\"SUCCESS\""));
        assertTrue(deleteInUseKey.body.contains("KEY_IN_USE"));
        assertEquals(201, generateVerifierKey.status, generateVerifierKey.body);
        assertEquals(201, issueUsingGeneratedVerifier.status, issueUsingGeneratedVerifier.body);
        assertEquals(422, deleteVerifierKey.status, deleteVerifierKey.body);
        assertTrue(deleteVerifierKey.body.contains("KEY_IN_USE"));
        assertTrue(adminKeysAfter.body.contains("\"keyReferenceId\":\"api-key-http-verifier\""));
        assertEquals(201, generateTotpKey.status, generateTotpKey.body);
        assertEquals(422, deleteTotpKey.status, deleteTotpKey.body);
        assertTrue(deleteTotpKey.body.contains("KEY_IN_USE"));
        assertTrue(adminKeysAfter.body.contains("\"keyReferenceId\":\"mfa-totp-http-key\""));
        assertTrue(generateUnsupportedKey.body.contains("PROVIDER_GENERATION_UNSUPPORTED"));
        assertTrue(auditEvents.body.contains("\"status\":\"SUCCESS\""));
        assertTrue(auditEvents.body.contains("\"eventCount\":"));
        assertTrue(auditEvents.body.contains("\"chainDiagnostic\":"));
        assertTrue(auditEvents.body.contains("\"events\":["));
        assertFalse(stream.body.contains("alpha"));
        assertFalse(sourceIngest.body.contains("theta source upload text"));
        assertFalse(sourceIngest.body.contains("BEGIN PRIVATE KEY"));
        assertFalse(putDocument.body.contains("gamma"));
        assertFalse(putDocument.body.contains("metadata-only"));
        assertFalse(keyedPutDocument.body.contains("doc-key-001"));
        assertFalse(keyedPutDocument.body.contains("keyed unsupported text"));
        assertFalse(search.body.contains("alpha"));
        assertFalse(duplicateSearchField.body.contains("alpha"));
        assertFalse(duplicateSearchField.body.contains("beta"));
        assertFalse(deleteByQuery.body.contains("alpha"));
        assertFalse(listSubjects.body.contains(authentication.token));
        assertFalse(listGroups.body.contains(authentication.token));
        assertFalse(listRoles.body.contains(authentication.token));
        assertFalse(listExternalBindings.body.contains(authentication.token));
        assertFalse(apiKeysAfterIssue.body.contains(authentication.token));
        assertFalse(apiKeysAfterDisable.body.contains(authentication.token));
        assertFalse(apiKeysAfterIssue.body.contains("api-verification-secret-material"));
        assertFalse(issueApiKey.body.contains("api-verification-secret-material"));
        assertFalse(issueApiKey.body.contains("verifierValue"));
        assertFalse(issueApiKey.body.contains("salt"));
        assertFalse(auditEvents.body.contains(authentication.token));
        assertFalse(auditEvents.body.contains(certificateFingerprint));
        assertFalse(auditEvents.body.contains(rotatedCertificateFingerprint));
        assertFalse(listExternalBindings.body.contains("alice@example.com"));
        assertFalse(listExternalEnrollmentPolicies.body.contains("alice@example.com"));
        assertFalse(duplicateExternalEnrollmentPolicy.body.contains("policy-hidden"));
        assertFalse(malformedExternalEnrollmentPolicy.body.contains("NOT_A_MODE"));
        assertFalse(elevatedExternalEnrollmentPolicy.body.contains("defaultClearanceRank"));
        assertFalse(invalidTtlExternalEnrollmentPolicy.body.contains("10081"));
        assertFalse(malformedSimulateExternalEnrollment.body.contains("not-a-fingerprint"));
        assertFalse(listExternalBindings.body.contains("BEGIN CERTIFICATE"));
        assertFalse(auditEvents.body.contains("BEGIN CERTIFICATE"));
        assertFalse(auditEvents.body.contains(temporaryDirectory.toString()));
        assertFalse(listIndexSecurity.body.contains(authentication.token));
        assertFalse(listIndexSecurity.body.contains(temporaryDirectory.toString()));
        assertFalse(listIndexSecurity.body.contains("secret-document-key"));
        assertFalse(pipelineComponents.body.contains("org.egothor"));
        assertFalse(pipelineComponents.body.contains(temporaryDirectory.toString()));
        assertFalse(pipelineTemplateDetail.body.contains("className"));
        assertFalse(pipelineTemplateDetail.body.contains("\"script\""));
        assertFalse(simulateProhibitedPipeline.body.contains("Alpha BETA"));
        assertFalse(forbiddenPipelineDescriptor.body.contains("org.example.Bad"));
        assertFalse(duplicatePipelineDescriptorField.body.contains("Alpha"));
        assertResponseOmitsRawKeyDetails(keyProviders);
        assertResponseOmitsRawKeyDetails(adminKeysAfter);
        assertResponseOmitsRawKeyDetails(importKey);
        assertResponseOmitsRawKeyDetails(deleteInUseKey);
        assertFalse(importKey.body.contains("http-import-key.bin"));
        assertFalse(malformedKeyKind.body.contains("key-http-hidden"));
        assertFalse(malformedKeyKind.body.contains("DEVICE"));
        assertFalse(malformedIndexAcl.body.contains(securityIndexId));
        assertFalse(malformedIndexAcl.body.contains(subjectId));
        assertFalse(unsupportedIndexAclPrincipal.body.contains(securityIndexId));
        assertFalse(unsupportedIndexAclPrincipal.body.contains(subjectId));
        assertFalse(unsupportedIndexAclPrincipal.body.contains("DEVICE"));
        assertFalse(duplicateIndexAclField.body.contains(securityIndexId));
        assertFalse(duplicateIndexAclField.body.contains("idx-hidden-duplicate"));
        assertFalse(duplicateNestedIndexSecurityField.body.contains(securityIndexId));
        assertFalse(duplicateNestedIndexSecurityField.body.contains("SECRET"));
        assertFalse(invalidAuditLimit.body.contains("101"));
        assertFalse(malformedRoleUpdate.body.contains(roleId));
        assertFalse(duplicateExternalBinding.body.contains(certificateFingerprint));
        assertFalse(missingExternalBindingUpdate.body.contains(rotatedCertificateFingerprint));
        assertFalse(missingExternalBindingDisable.body.contains("99999999"));
        assertFalse(malformedExternalBinding.body.contains(certificateFingerprint));
        assertEquals(CatalogIndexState.OPEN, new IndexCatalogRegistry(fixture.serverRoot)
                .requireIndex(indexId)
                .state());
        final org.egothor.server.internal.catalog.CatalogIndexRecord securityIndexRecord =
                new IndexCatalogRegistry(fixture.serverRoot).requireIndex(securityIndexId);
        assertEquals(subjectId, securityIndexRecord.ownerSubjectId());
        assertEquals("SECRET", securityIndexRecord.security().confidentiality().classificationLevel());
        assertEquals("APPROVED", securityIndexRecord.security().integrity().integrityLevel());
        assertEquals("client", securityIndexRecord.security().conflict().conflictClass());
        assertEquals(
                0,
                securityIndexRecord.security().authorization().acceptedAuthenticationPolicy().minimumAssuranceRank());
        assertTrue(securityIndexRecord.security().authorization().aclEntries().isEmpty());
        assertTrue(securityIndexRecord.security().authorization().confidentialityLevelRegistry().levels().stream()
                .anyMatch(level -> "TOPSECRET".equals(level.levelId()) && level.rank() == 5));
        assertNotNull(fixture.identity.load().subject(subjectId));
        assertTrue(fixture.identity.load().roles().stream().anyMatch(role -> roleId.equals(role.roleId())));
        assertTrue(fixture.identity.load().groups().stream().anyMatch(group -> groupId.equals(group.groupId())));
        assertFalse(fixture.identity.load().subject(subjectId).roleIds().contains(roleId));
        assertFalse(fixture.identity.load().subject(subjectId).groupIds().contains(groupId));
        server.service.stop();
        fixture.close();
    }

    @Test
    void documentIngestAcceptsKeyOrMetadataAndRejectsNeitherThroughHttp() throws Exception {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final ProductionAuthFixture authentication = productionAuthFixture(fixture.identity);
        final EgothorServerConfiguration productionConfiguration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("document-key-metadata-http-production"),
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        final Map<String, String> bearerHeaders = Map.of("Authorization", "Bearer " + authentication.token);
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                productionConfiguration,
                HttpTransportAuthenticator.combined(productionConfiguration, CLOCK, authentication.authentication),
                fixture.identity::load);
        final String indexId = "idx-http-key-metadata";
        final Response create = request(
                server,
                "POST",
                "/v1/indexes",
                json("{\"indexId\":\"" + indexId + "\",\"displayName\":\"HTTP Key Metadata\","
                        + "\"ownerSubjectId\":\"" + SUBJECT_ID + "\","
                        + "\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"),
                bearerHeaders);
        final Response open = request(server, "POST", "/v1/indexes/" + indexId + ":open", new byte[0], bearerHeaders);
        final Response keyOnly = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-key-only\",\"documentKey\":\"doc-key-001\","
                        + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"key only text\"}]}"),
                bearerHeaders);
        final Response metadataOnly = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-metadata-only\","
                        + "\"metadata\":{\"format\":\"UTF8\",\"value\":\"metadata only payload\"},"
                        + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"metadata only text\"}]}"),
                bearerHeaders);
        final Response keyAndMetadata = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-key-metadata\",\"documentKey\":\"doc-key-002\","
                        + "\"metadata\":{\"format\":\"UTF8\",\"value\":\"metadata with key\"},"
                        + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"key metadata text\"}]}"),
                bearerHeaders);
        final Response neither = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-neither\","
                        + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"neither text\"}]}"),
                bearerHeaders);
        final Response blankKey = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-blank-key\",\"documentKey\":\"\","
                        + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"blank key text\"}]}"),
                bearerHeaders);
        final Response blankKeyWithMetadata = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-blank-key-metadata\",\"documentKey\":\"\","
                        + "\"metadata\":{\"format\":\"UTF8\",\"value\":\"valid metadata\"},"
                        + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"blank key metadata text\"}]}"),
                bearerHeaders);
        final Response unsupportedMetadata = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:put",
                json("{\"externalId\":\"doc-bad-metadata\",\"documentKey\":\"doc-key-003\","
                        + "\"metadata\":{\"format\":\"BINARY\",\"value\":\"metadata-secret\"},"
                        + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"bad metadata text\"}]}"),
                bearerHeaders);
        final String validStream = "{\"externalId\":\"stream-key\",\"documentKey\":\"stream-key-001\","
                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"stream key text\"}]}\n"
                + "{\"externalId\":\"stream-metadata\",\"metadata\":{\"format\":\"UTF8\",\"value\":\"stream metadata\"},"
                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"stream metadata text\"}]}\n"
                + "{\"externalId\":\"stream-both\",\"documentKey\":\"stream-key-002\","
                + "\"metadata\":{\"format\":\"UTF8\",\"value\":\"stream both metadata\"},"
                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"stream both text\"}]}\n";
        final Response streamAccepted = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:stream",
                validStream.getBytes(StandardCharsets.UTF_8),
                bearerHeaders);
        final Response streamNeither = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:stream",
                "{\"externalId\":\"stream-neither\","
                        .concat("\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"stream neither text\"}]}\n")
                        .getBytes(StandardCharsets.UTF_8),
                bearerHeaders);
        final Response streamForgedDocumentServerKey = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:stream",
                "{\"externalId\":\"stream-forged-ds\","
                        .concat("\"documentKey\":\"ds:forged-document-server-key\",")
                        .concat("\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"forged ds text\"}]}\n")
                        .getBytes(StandardCharsets.UTF_8),
                bearerHeaders);

        assertEquals(201, create.status, create.body);
        assertEquals(200, open.status, open.body);
        assertEquals(202, keyOnly.status, keyOnly.body);
        assertEquals(202, metadataOnly.status, metadataOnly.body);
        assertEquals(202, keyAndMetadata.status, keyAndMetadata.body);
        assertEquals(400, neither.status, neither.body);
        assertEquals(400, blankKey.status, blankKey.body);
        assertEquals(400, blankKeyWithMetadata.status, blankKeyWithMetadata.body);
        assertEquals(400, unsupportedMetadata.status, unsupportedMetadata.body);
        assertEquals(202, streamAccepted.status, streamAccepted.body);
        assertEquals(207, streamNeither.status, streamNeither.body);
        assertEquals(207, streamForgedDocumentServerKey.status, streamForgedDocumentServerKey.body);
        assertTrue(keyOnly.body.contains("\"status\":\"ADDED\""));
        assertTrue(metadataOnly.body.contains("\"status\":\"ADDED\""));
        assertTrue(keyAndMetadata.body.contains("\"status\":\"ADDED\""));
        assertTrue(streamAccepted.body.contains("\"acceptedCount\":3"));
        assertTrue(streamAccepted.body.contains("\"failedCount\":0"));
        assertTrue(streamNeither.body.contains("\"acceptedCount\":0"));
        assertTrue(streamNeither.body.contains("\"failedCount\":1"));
        assertTrue(streamNeither.body.contains("\"reason\":\"MALFORMED_RECORD\""));
        assertTrue(streamForgedDocumentServerKey.body.contains("\"acceptedCount\":0"));
        assertTrue(streamForgedDocumentServerKey.body.contains("\"failedCount\":1"));
        assertFalse(streamForgedDocumentServerKey.body.contains("ds:forged-document-server-key"));
        assertFalse(streamForgedDocumentServerKey.body.contains("forged ds text"));
        assertNoRawDocumentIngestValues(
                keyOnly,
                metadataOnly,
                keyAndMetadata,
                neither,
                blankKey,
                blankKeyWithMetadata,
                unsupportedMetadata,
                streamAccepted,
                streamNeither,
                streamForgedDocumentServerKey);
        server.service.stop();
        fixture.close();
    }

    @Test
    void searchRouteReturnsTypedBoundedResultWindows() throws Exception {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final ProductionAuthFixture authentication = productionAuthFixture(fixture.identity);
        final EgothorServerConfiguration productionConfiguration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("search-http-window"),
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        final Map<String, String> bearerHeaders = Map.of("Authorization", "Bearer " + authentication.token);
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                productionConfiguration,
                HttpTransportAuthenticator.combined(productionConfiguration, CLOCK, authentication.authentication),
                fixture.identity::load);
        final String indexId = "idx-http-search-window";
        final String stream = "{\"externalId\":\"doc-1\","
                + "\"documentKey\":\"doc-search-1\","
                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"alpha\"}]}\n"
                + "{\"externalId\":\"doc-2\",\"documentKey\":\"doc-search-2\","
                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"alpha\"}]}\n"
                + "{\"externalId\":\"doc-3\",\"documentKey\":\"doc-search-3\","
                + "\"fields\":[{\"name\":\"body\",\"type\":\"TEXT\",\"value\":\"alpha\"}]}\n";

        final Response create = request(
                server,
                "POST",
                "/v1/indexes",
                json("{\"indexId\":\"" + indexId + "\",\"displayName\":\"HTTP Search\","
                        + "\"ownerSubjectId\":\"" + SUBJECT_ID + "\","
                        + "\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"),
                bearerHeaders);
        final Response open = request(server, "POST", "/v1/indexes/" + indexId + ":open", new byte[0], bearerHeaders);
        final Response ingest = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/documents:stream",
                stream.getBytes(StandardCharsets.UTF_8),
                bearerHeaders);
        final Response firstPage = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":0,\"limit\":2}"),
                bearerHeaders);
        final Response secondPage = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":2,\"limit\":2}"),
                bearerHeaders);
        final Response beyondHits = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":10,\"limit\":2}"),
                bearerHeaders);
        final Response negativeOffset = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":-1,\"limit\":2}"),
                bearerHeaders);
        final Response zeroLimit = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":0,\"limit\":0}"),
                bearerHeaders);
        final Response excessiveLimit = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":0,\"limit\":101}"),
                bearerHeaders);
        final Response deepWindow = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\",\"offset\":4995,\"limit\":10}"),
                bearerHeaders);
        final Response overflowWindow = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/search",
                json("{\"query\":\"alpha\",\"defaultField\":\"body\","
                        + "\"offset\":9223372036854775807,\"limit\":10}"),
                bearerHeaders);

        assertEquals(201, create.status, create.body);
        assertEquals(200, open.status, open.body);
        assertEquals(202, ingest.status, ingest.body);
        assertEquals(200, firstPage.status, firstPage.body);
        assertEquals(200, secondPage.status, secondPage.body);
        assertEquals(200, beyondHits.status, beyondHits.body);
        assertEquals(422, negativeOffset.status, negativeOffset.body);
        assertEquals(422, zeroLimit.status, zeroLimit.body);
        assertEquals(422, excessiveLimit.status, excessiveLimit.body);
        assertEquals(422, deepWindow.status, deepWindow.body);
        assertEquals(422, overflowWindow.status, overflowWindow.body);
        assertTrue(firstPage.body.contains("\"offset\":0"));
        assertTrue(firstPage.body.contains("\"limit\":2"));
        assertTrue(firstPage.body.contains("\"returnedCount\":2"));
        assertTrue(firstPage.body.contains("\"resultWindowLimit\":5000"));
        assertTrue(firstPage.body.contains("\"rank\":1"));
        assertTrue(firstPage.body.contains("\"rank\":2"));
        assertTrue(firstPage.body.contains("\"displayMetadata\":{\"state\":\"NOT_RETURNED\""));
        assertTrue(secondPage.body.contains("\"offset\":2"));
        assertTrue(secondPage.body.contains("\"returnedCount\":1"));
        assertTrue(secondPage.body.contains("\"rank\":3"));
        assertTrue(beyondHits.body.contains("\"offset\":10"));
        assertTrue(beyondHits.body.contains("\"returnedCount\":0"));
        assertTrue(beyondHits.body.contains("\"hits\":[]"));
        assertTrue(negativeOffset.body.contains("SEARCH_WINDOW_INVALID"));
        assertTrue(zeroLimit.body.contains("SEARCH_WINDOW_INVALID"));
        assertTrue(excessiveLimit.body.contains("SEARCH_WINDOW_INVALID"));
        assertTrue(deepWindow.body.contains("SEARCH_WINDOW_INVALID"));
        assertTrue(overflowWindow.body.contains("SEARCH_WINDOW_INVALID"));
        assertFalse(firstPage.body.contains("alpha"));
        assertFalse(firstPage.body.contains("doc-1"));
        assertResponseOmitsRawAuditDetails(firstPage);
        server.service.stop();
        fixture.close();
    }

    @Test
    void concreteSecurityOwnerTransferRespectsConfiguredOwnedIndexQuota() throws Exception {
        final ConcreteHttpFixture fixture = concreteHttpFixture(new EgothorIndexQuotaConfiguration(10, 1, 10));
        final ProductionAuthFixture authentication = productionAuthFixture(fixture.identity);
        final EgothorServerConfiguration productionConfiguration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("concrete-http-quota-production"),
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        final Map<String, String> bearerHeaders = Map.of("Authorization", "Bearer " + authentication.token);
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                productionConfiguration,
                HttpTransportAuthenticator.combined(productionConfiguration, CLOCK, authentication.authentication),
                fixture.identity::load);
        final String ownerSubjectId = "sub-88888888-8888-8888-8888-888888888888";
        final Response createSubject = request(
                server,
                "POST",
                "/v1/security/subjects",
                json("{\"subjectId\":\"" + ownerSubjectId + "\"}"),
                bearerHeaders);
        final Response firstOwned = request(
                server,
                "POST",
                "/v1/indexes",
                json("{\"indexId\":\"idx-http-quota-owned\",\"displayName\":\"Quota owned\","
                        + "\"ownerSubjectId\":\"" + ownerSubjectId + "\","
                        + "\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"),
                bearerHeaders);
        final Response transferSource = request(
                server,
                "POST",
                "/v1/indexes",
                json("{\"indexId\":\"idx-http-quota-transfer\",\"displayName\":\"Quota transfer\","
                        + "\"ownerSubjectId\":\"" + SUBJECT_ID + "\","
                        + "\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"),
                bearerHeaders);
        final Response rejectedTransfer = request(
                server,
                "POST",
                "/v1/security/indexes:transfer-owner",
                json("{\"indexId\":\"idx-http-quota-transfer\",\"ownerSubjectId\":\"" + ownerSubjectId + "\"}"),
                bearerHeaders);

        assertEquals(201, createSubject.status);
        assertEquals(201, firstOwned.status);
        assertEquals(201, transferSource.status);
        assertEquals(422, rejectedTransfer.status);
        assertTrue(rejectedTransfer.body.contains("OWNER_INVALID"));
        assertFalse(rejectedTransfer.body.contains(ownerSubjectId));
        assertFalse(rejectedTransfer.body.contains("idx-http-quota-transfer"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void localAccountRecoveryRoutesUseSafeTransportContracts() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final ProductionAuthFixture authentication = productionAuthFixture(fixture.identity);
        final String targetSubjectId = "sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
        fixture.identity.createSubject(new IdentitySubjectRecord(
                targetSubjectId,
                true,
                "Recovery Target",
                null,
                "default",
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of(),
                List.of(),
                List.of(),
                "target@example.test",
                Map.of()));
        LocalPasswordAuthenticationTestSupport.installLocalPasswordCredential(
                fixture.identity,
                targetSubjectId,
                "target",
                "old password");
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.combined(configuration, CLOCK, authentication.authentication),
                fixture.identity::load);
        final Map<String, String> bearerHeaders = Map.of("Authorization", "Bearer " + authentication.token);
        final String malformedContactValue = "not-a-contact";
        final String overlongContactValue = "a".repeat(255);

        final Response updateContact = request(
                server,
                "POST",
                "/v1/security/subjects:update-contact",
                json("{\"subjectId\":\"" + SUBJECT_ID + "\",\"contactValue\":\"alice@example.test\"}"),
                bearerHeaders);
        final Response malformedContact = request(
                server,
                "POST",
                "/v1/security/subjects:update-contact",
                json("{\"subjectId\":\"" + SUBJECT_ID + "\",\"contactValue\":\"" + malformedContactValue + "\"}"),
                bearerHeaders);
        final Response overlongContact = request(
                server,
                "POST",
                "/v1/security/subjects:update-contact",
                json("{\"subjectId\":\"" + SUBJECT_ID + "\",\"contactValue\":\"" + overlongContactValue + "\"}"),
                bearerHeaders);
        final Response zeroValidity = request(
                server,
                "POST",
                "/v1/security/subjects:issue-recovery",
                json("{\"subjectId\":\"" + targetSubjectId + "\",\"validityMinutes\":0}"),
                bearerHeaders);
        final Response excessiveValidity = request(
                server,
                "POST",
                "/v1/security/subjects:issue-recovery",
                json("{\"subjectId\":\"" + targetSubjectId + "\",\"validityMinutes\":61}"),
                bearerHeaders);
        final Response nonNumericValidity = request(
                server,
                "POST",
                "/v1/security/subjects:issue-recovery",
                json("{\"subjectId\":\"" + targetSubjectId + "\",\"validityMinutes\":\"fifteen\"}"),
                bearerHeaders);
        final Response issue = request(
                server,
                "POST",
                "/v1/security/subjects:issue-recovery",
                json("{\"subjectId\":\"" + targetSubjectId + "\",\"validityMinutes\":15,\"requireTotpRebind\":true}"),
                bearerHeaders);
        final String recoverySecret = jsonStringValue(issue.body, "recoverySecret");
        final Response recoveryState = request(
                server,
                "GET",
                "/v1/security/subjects/" + targetSubjectId + "/recovery-state",
                null,
                bearerHeaders);
        final Response confirm = request(
                server,
                "POST",
                "/v1/auth/recovery:confirm",
                json("{\"username\":\"target\",\"recoverySecret\":\"" + recoverySecret + "\"}"),
                Map.of());
        final String passwordToken = jsonStringValue(confirm.body, "passwordRecoveryToken");
        final String totpToken = jsonStringValue(confirm.body, "totpRecoveryToken");
        final Response totpBeforePassword = request(
                server,
                "POST",
                "/v1/auth/recovery:complete-totp",
                json("{\"totpRecoveryToken\":\"" + totpToken + "\"}"),
                Map.of());
        final Response completePassword = request(
                server,
                "POST",
                "/v1/auth/recovery:complete-password",
                json("{\"passwordRecoveryToken\":\"" + passwordToken
                        + "\",\"newPassword\":\"new recovery password\"}"),
                Map.of());
        final Response completeTotp = request(
                server,
                "POST",
                "/v1/auth/recovery:complete-totp",
                json("{\"totpRecoveryToken\":\"" + totpToken + "\"}"),
                Map.of());
        final Response reusePasswordToken = request(
                server,
                "POST",
                "/v1/auth/recovery:complete-password",
                json("{\"passwordRecoveryToken\":\"" + passwordToken + "\",\"newPassword\":\"another password\"}"),
                Map.of());
        final Response publicSubjectIdRejected = request(
                server,
                "POST",
                "/v1/auth/recovery:complete-password",
                json("{\"subjectId\":\"" + targetSubjectId + "\",\"passwordRecoveryToken\":\""
                        + passwordToken + "\",\"newPassword\":\"another password\"}"),
                Map.of());
        final Response publicTotpSubjectIdRejected = request(
                server,
                "POST",
                "/v1/auth/recovery:complete-totp",
                json("{\"subjectId\":\"" + targetSubjectId + "\",\"totpRecoveryToken\":\"" + totpToken + "\"}"),
                Map.of());
        final Response issueRejected = request(
                server,
                "POST",
                "/v1/security/subjects:issue-recovery",
                json("{\"subjectId\":\"" + SUBJECT_ID + "\",\"validityMinutes\":15}"),
                bearerHeaders);
        final Response clearContact = request(
                server,
                "POST",
                "/v1/security/subjects:update-contact",
                json("{\"subjectId\":\"" + SUBJECT_ID + "\",\"clearContact\":true}"),
                bearerHeaders);
        final Response unauthenticated = request(
                server,
                "POST",
                "/v1/security/subjects:issue-recovery",
                json("{\"subjectId\":\"" + SUBJECT_ID + "\"}"),
                Map.of());
        final Response duplicateJson = request(
                server,
                "POST",
                "/v1/auth/recovery:confirm",
                json("{\"username\":\"target\",\"username\":\"target"
                        + "\",\"recoverySecret\":\"secret\"}"),
                Map.of());
        final Response publicConfirmSubjectIdRejected = request(
                server,
                "POST",
                "/v1/auth/recovery:confirm",
                json("{\"username\":\"target\",\"subjectId\":\"" + targetSubjectId
                        + "\",\"recoverySecret\":\"secret\"}"),
                Map.of());
        final Response recoveryTokenAsBearer = request(
                server,
                "GET",
                "/v1/security/subjects/" + targetSubjectId + "/recovery-state",
                null,
                Map.of("Authorization", "Bearer " + passwordToken));
        final Response invalidateTargetRecovery = request(
                server,
                "POST",
                "/v1/security/subjects:invalidate-recovery",
                json("{\"subjectId\":\"" + targetSubjectId + "\"}"),
                bearerHeaders);

        assertEquals(200, updateContact.status, updateContact.body);
        assertTrue(updateContact.body.contains("\"contactPresent\":true"), updateContact.body);
        assertFalse(updateContact.body.contains("alice@example.test"), updateContact.body);
        assertEquals(422, malformedContact.status, malformedContact.body);
        assertTrue(malformedContact.body.contains("STORE_REJECTED"), malformedContact.body);
        assertFalse(malformedContact.body.contains(malformedContactValue), malformedContact.body);
        assertFalse(malformedContact.body.contains("IdentityRepositoryFormatException"), malformedContact.body);
        assertEquals(422, overlongContact.status, overlongContact.body);
        assertTrue(overlongContact.body.contains("STORE_REJECTED"), overlongContact.body);
        assertFalse(overlongContact.body.contains(overlongContactValue), overlongContact.body);
        assertEquals(200, clearContact.status, clearContact.body);
        assertTrue(clearContact.body.contains("\"contactPresent\":false"), clearContact.body);
        assertFalse(clearContact.body.contains("alice@example.test"), clearContact.body);
        assertEquals(422, zeroValidity.status, zeroValidity.body);
        assertTrue(zeroValidity.body.contains("STORE_REJECTED"), zeroValidity.body);
        assertEquals(422, excessiveValidity.status, excessiveValidity.body);
        assertTrue(excessiveValidity.body.contains("STORE_REJECTED"), excessiveValidity.body);
        assertEquals(400, nonNumericValidity.status, nonNumericValidity.body);
        assertTrue(nonNumericValidity.body.contains("MALFORMED_REQUEST"), nonNumericValidity.body);
        assertFalse(nonNumericValidity.body.contains("fifteen"), nonNumericValidity.body);
        assertFalse(nonNumericValidity.body.contains("IdentityRepositoryFormatException"), nonNumericValidity.body);
        assertFalse(zeroValidity.body.contains("recoverySecret"), zeroValidity.body);
        assertFalse(excessiveValidity.body.contains("recoverySecret"), excessiveValidity.body);
        assertFalse(malformedContact.body.contains("LocalAccountRecoveryRecord"), malformedContact.body);
        assertFalse(overlongContact.body.contains("LocalAccountRecoveryRecord"), overlongContact.body);
        assertEquals(201, issue.status, issue.body);
        assertTrue(issue.body.contains("\"activeRecovery\":true"), issue.body);
        assertTrue(issue.body.contains("\"contactPresent\":true"), issue.body);
        assertTrue(issue.body.contains("target@example.test"), issue.body);
        assertTrue(issue.body.contains("\"recoverySecret\""), issue.body);
        assertFalse(issue.body.contains("old password"), issue.body);
        assertFalse(issue.body.contains("mfa-totp-primary"), issue.body);
        assertEquals(200, recoveryState.status, recoveryState.body);
        assertTrue(recoveryState.body.contains("\"activeRecovery\":true"), recoveryState.body);
        assertFalse(recoveryState.body.contains("target@example.test"), recoveryState.body);
        assertEquals(200, invalidateTargetRecovery.status, invalidateTargetRecovery.body);
        assertTrue(invalidateTargetRecovery.body.contains("\"contactPresent\":true"),
                invalidateTargetRecovery.body);
        assertTrue(invalidateTargetRecovery.body.contains("\"activeRecovery\":false"),
                invalidateTargetRecovery.body);
        assertEquals(200, confirm.status, confirm.body);
        assertTrue(confirm.body.contains("\"passwordRecoveryToken\""), confirm.body);
        assertTrue(confirm.body.contains("\"totpRecoveryToken\""), confirm.body);
        assertFalse(confirm.body.contains(recoverySecret), confirm.body);
        assertFalse(confirm.body.contains(targetSubjectId), confirm.body);
        assertFalse(confirm.body.contains("subjectId"), confirm.body);
        assertNoSetCookie(confirm);
        assertEquals(422, totpBeforePassword.status, totpBeforePassword.body);
        assertTrue(totpBeforePassword.body.contains("RECOVERY_SEQUENCE_INVALID"), totpBeforePassword.body);
        assertFalse(totpBeforePassword.body.contains(totpToken), totpBeforePassword.body);
        assertFalse(totpBeforePassword.body.contains(targetSubjectId), totpBeforePassword.body);
        assertNoSetCookie(totpBeforePassword);
        assertEquals(200, completePassword.status, completePassword.body);
        assertTrue(completePassword.body.contains("\"totpPendingRebind\":true"), completePassword.body);
        assertFalse(completePassword.body.contains("new recovery password"), completePassword.body);
        assertFalse(completePassword.body.contains(targetSubjectId), completePassword.body);
        assertFalse(completePassword.body.contains("subjectId"), completePassword.body);
        assertNoSetCookie(completePassword);
        assertEquals(200, completeTotp.status, completeTotp.body);
        assertTrue(completeTotp.body.contains("\"totpProvisioningSecret\""), completeTotp.body);
        assertFalse(completeTotp.body.contains("otpauth://"), completeTotp.body);
        assertFalse(completeTotp.body.contains(targetSubjectId), completeTotp.body);
        assertFalse(completeTotp.body.contains("subjectId"), completeTotp.body);
        assertNoSetCookie(completeTotp);
        assertEquals(422, reusePasswordToken.status, reusePasswordToken.body);
        assertFalse(reusePasswordToken.body.contains(passwordToken), reusePasswordToken.body);
        assertFalse(reusePasswordToken.body.contains(targetSubjectId), reusePasswordToken.body);
        assertEquals(400, publicSubjectIdRejected.status, publicSubjectIdRejected.body);
        assertFalse(publicSubjectIdRejected.body.contains(targetSubjectId), publicSubjectIdRejected.body);
        assertFalse(publicSubjectIdRejected.body.contains(passwordToken), publicSubjectIdRejected.body);
        assertEquals(400, publicTotpSubjectIdRejected.status, publicTotpSubjectIdRejected.body);
        assertFalse(publicTotpSubjectIdRejected.body.contains(targetSubjectId), publicTotpSubjectIdRejected.body);
        assertFalse(publicTotpSubjectIdRejected.body.contains(totpToken), publicTotpSubjectIdRejected.body);
        assertEquals(404, issueRejected.status, issueRejected.body);
        assertTrue(issueRejected.body.contains("UNAUTHORIZED"), issueRejected.body);
        assertFalse(issueRejected.body.contains("alice@example.test"), issueRejected.body);
        assertEquals(401, unauthenticated.status, unauthenticated.body);
        assertEquals(400, duplicateJson.status, duplicateJson.body);
        assertFalse(duplicateJson.body.contains("secret"), duplicateJson.body);
        assertEquals(400, publicConfirmSubjectIdRejected.status, publicConfirmSubjectIdRejected.body);
        assertFalse(publicConfirmSubjectIdRejected.body.contains(targetSubjectId), publicConfirmSubjectIdRejected.body);
        assertFalse(publicConfirmSubjectIdRejected.body.contains("secret"), publicConfirmSubjectIdRejected.body);
        assertEquals(401, recoveryTokenAsBearer.status, recoveryTokenAsBearer.body);
        assertFalse(recoveryTokenAsBearer.body.contains(targetSubjectId), recoveryTokenAsBearer.body);
        assertTrue(fixture.recoveryAuditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.ISSUE_ACCOUNT_RECOVERY));
        assertTrue(fixture.recoveryAuditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.CONFIRM_ACCOUNT_RECOVERY));
        assertTrue(fixture.recoveryAuditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.COMPLETE_RECOVERY_PASSWORD));
        assertTrue(fixture.recoveryAuditEvents.stream()
                .anyMatch(event -> event.operation() == SecurityAdministrationOperation.COMPLETE_RECOVERY_TOTP));
        assertTrue(fixture.recoveryAuditEvents.stream().noneMatch(event -> {
            final String text = event.toString();
            return text.contains(recoverySecret)
                    || text.contains(passwordToken)
                    || text.contains(totpToken)
                    || text.contains("new recovery password")
                    || text.contains("target@example.test")
                    || text.contains("otpauth://")
                    || text.contains("LocalAccountRecoveryRecord");
        }));
        server.service.stop();
        fixture.close();
    }

    @Test
    void keyProviderRouteHidesDeniedCallerBeforeCapabilityDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> nonAdminHeaders = Map.of(
                "X-Egothor-Subject", SUBJECT_ID,
                "X-Egothor-Permissions", "INDEX_READ");

        final Response response = request(server, "GET", "/v1/security/key-providers", null, nonAdminHeaders);

        assertEquals(404, response.status, response.body);
        assertTrue(response.body.contains("SECURITY_ADMIN_REQUIRED"));
        assertFalse(response.body.contains("providerKind"));
        assertFalse(response.body.contains("TEST_IN_MEMORY"));
        assertFalse(response.body.contains("ZEROECHO"));
        assertResponseOmitsRawKeyDetails(response);
        server.service.stop();
        fixture.close();
    }

    @Test
    void adminKeyRoutesHideDeniedCallerBeforeKeyDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> nonAdminHeaders = Map.of(
                "X-Egothor-Subject", SUBJECT_ID,
                "X-Egothor-Permissions", "INDEX_READ");

        final Response adminKeys = request(server, "GET", "/v1/security/keys", null, nonAdminHeaders);
        final Response apiKeys = request(server, "GET", "/v1/security/api-keys", null, nonAdminHeaders);
        final Response issueApiKey = request(
                server,
                "POST",
                "/v1/security/api-keys:issue",
                json("{\"subjectId\":\"" + SUBJECT_ID + "\",\"verificationSecretRef\":\"api-key-primary\"}"),
                nonAdminHeaders);
        final Response disableApiKey = request(
                server,
                "POST",
                "/v1/security/api-keys:disable",
                json("{\"credentialId\":\"api-key-hidden\"}"),
                nonAdminHeaders);
        final Response generate = request(
                server,
                "POST",
                "/v1/security/keys:generate",
                json("{\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"keyReferenceId\":\"key-hidden\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-256\"}"),
                nonAdminHeaders);
        final Response importKey = request(
                server,
                "POST",
                "/v1/security/keys:import",
                json("{\"filename\":\"hidden-import.bin\",\"ownerSubjectId\":\"" + SUBJECT_ID
                        + "\",\"keyReferenceId\":\"key-hidden-import\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-256\"}"),
                nonAdminHeaders);
        final Response assign = request(
                server,
                "POST",
                "/v1/security/keys:assign",
                json("{\"keyReferenceId\":\"key-hidden-assign\",\"ownerSubjectId\":\"" + SUBJECT_ID + "\"}"),
                nonAdminHeaders);

        assertHiddenKeyAdministrationDenial(adminKeys);
        assertHiddenKeyAdministrationDenial(apiKeys);
        assertHiddenKeyAdministrationDenial(issueApiKey);
        assertHiddenKeyAdministrationDenial(disableApiKey);
        assertHiddenKeyAdministrationDenial(generate);
        assertHiddenKeyAdministrationDenial(importKey);
        assertHiddenKeyAdministrationDenial(assign);
        server.service.stop();
        fixture.close();
    }

    @Test
    void pipelineRoutesHideDeniedCallerBeforeTemplateDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> nonPipelineHeaders = Map.of(
                "X-Egothor-Subject", SUBJECT_ID,
                "X-Egothor-Permissions", "INDEX_READ");

        final Response components = request(server, "GET", "/v1/pipelines/components", null, nonPipelineHeaders);
        final Response templates = request(server, "GET", "/v1/pipelines/templates", null, nonPipelineHeaders);
        final Response create = request(
                server,
                "POST",
                "/v1/pipelines/templates",
                json("{\"templateId\":\"hidden-pipeline\",\"displayName\":\"Hidden\","
                        + "\"descriptor\":" + pipelineDescriptorJson("hidden-pipeline", false) + "}"),
                nonPipelineHeaders);

        assertEquals(404, components.status, components.body);
        assertEquals(404, templates.status, templates.body);
        assertEquals(404, create.status, create.body);
        assertFalse(components.body.contains("plain-text"));
        assertFalse(templates.body.contains("plain-text-default"));
        assertFalse(create.body.contains("hidden-pipeline"));
        assertFalse(create.body.contains("org.egothor"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void pipelineBindAuthorizesIndexBeforeTemplateDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("pipeline-bind-production"),
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        fixture.identity.createRole(new IdentityRoleRecord(
                "index-only-role",
                true,
                "Index only",
                null,
                List.of(IdentityPermission.INDEX_MANAGE)));
        fixture.identity.createRole(new IdentityRoleRecord(
                "pipeline-only-role",
                true,
                "Pipeline only",
                null,
                List.of(IdentityPermission.INDEX_CREATE)));
        fixture.identity.createRole(new IdentityRoleRecord(
                "server-admin-no-read-role",
                true,
                "Server admin without index read",
                null,
                List.of(IdentityPermission.SERVER_ADMIN)));
        fixture.identity.createSubject(new IdentitySubjectRecord(
                "sub-22222222-2222-2222-2222-222222222222",
                true,
                "Index only subject",
                null,
                "default",
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of("index-only-role"),
                List.of(),
                List.of(),
                Map.of()));
        fixture.identity.createSubject(new IdentitySubjectRecord(
                "sub-33333333-3333-3333-3333-333333333333",
                true,
                "Pipeline only subject",
                null,
                "default",
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of("pipeline-only-role"),
                List.of(),
                List.of(),
                Map.of()));
        fixture.identity.createSubject(new IdentitySubjectRecord(
                "sub-44444444-4444-4444-4444-444444444444",
                true,
                "Server admin without index read subject",
                null,
                "default",
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of("server-admin-no-read-role"),
                List.of(),
                List.of(),
                Map.of()));
        final ProductionAuthFixture adminAuthentication = productionAuthFixture(fixture.identity);
        final ProductionAuthFixture indexOnlyAuthentication = productionAuthFixture(
                fixture.identity,
                "sub-22222222-2222-2222-2222-222222222222");
        final ProductionAuthFixture pipelineOnlyAuthentication = productionAuthFixture(
                fixture.identity,
                "sub-33333333-3333-3333-3333-333333333333");
        final ProductionAuthFixture serverAdminNoReadAuthentication = productionAuthFixture(
                fixture.identity,
                "sub-44444444-4444-4444-4444-444444444444");
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.combined(configuration, CLOCK, adminAuthentication.authentication),
                fixture.identity::load);
        final Map<String, String> adminHeaders = Map.of("Authorization", "Bearer " + adminAuthentication.token);
        final Map<String, String> pipelineOnlyHeaders = Map.of(
                "Authorization",
                "Bearer " + pipelineOnlyAuthentication.token);
        final Map<String, String> indexOnlyHeaders = Map.of("Authorization", "Bearer " + indexOnlyAuthentication.token);
        final Map<String, String> serverAdminNoReadHeaders = Map.of(
                "Authorization",
                "Bearer " + serverAdminNoReadAuthentication.token);
        final String indexId = "idx-pipeline-bind-denial";
        final Response createIndex = request(
                server,
                "POST",
                "/v1/indexes",
                json("{\"indexId\":\"" + indexId + "\",\"displayName\":\"Pipeline Bind\","
                        + "\"ownerSubjectId\":\"" + SUBJECT_ID + "\",\"preset\":\"STANDARD_PLAIN_TEXT_V1\"}"),
                adminHeaders);
        final Response detail = request(
                server,
                "GET",
                "/v1/pipelines/templates/plain-text-default",
                null,
                adminHeaders);
        final String activeFingerprint = jsonStringValue(detail.body, "descriptorFingerprint");
        final Response createDisabled = request(
                server,
                "POST",
                "/v1/pipelines/templates",
                json("{\"templateId\":\"disabled-bind\",\"displayName\":\"Disabled Bind\","
                        + "\"descriptor\":" + pipelineDescriptorJson("disabled-bind", false) + "}"),
                adminHeaders);
        final Response activateDisabled = request(
                server,
                "POST",
                "/v1/pipelines/templates:activate",
                json("{\"templateId\":\"disabled-bind\",\"version\":1}"),
                adminHeaders);
        final Response disabledDetail = request(
                server,
                "GET",
                "/v1/pipelines/templates/disabled-bind",
                null,
                adminHeaders);
        final String disabledFingerprint = jsonStringValue(disabledDetail.body, "descriptorFingerprint");
        final Response disableTemplate = request(
                server,
                "POST",
                "/v1/pipelines/templates:disable",
                json("{\"templateId\":\"disabled-bind\",\"version\":1}"),
                adminHeaders);

        final Response unauthorizedIndexValid = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                templateBindBody("plain-text-default", activeFingerprint),
                pipelineOnlyHeaders);
        final Response unauthorizedIndexMissing = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                templateBindBody("missing-bind-template", activeFingerprint),
                pipelineOnlyHeaders);
        final Response unauthorizedIndexDisabled = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                templateBindBody("disabled-bind", disabledFingerprint),
                pipelineOnlyHeaders);
        final Response unauthorizedTemplate = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                templateBindBody("plain-text-default", activeFingerprint),
                indexOnlyHeaders);
        final Response authorizedDisabled = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                templateBindBody("disabled-bind", disabledFingerprint),
                adminHeaders);
        final Response fingerprintMismatch = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                templateBindBody("plain-text-default", "sha256:" + "1".repeat(64)),
                adminHeaders);
        final Response authorizedValid = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                templateBindBody("plain-text-default", activeFingerprint),
                adminHeaders);
        final Response nonOwnerAdminWithoutIndexRead = request(
                server,
                "POST",
                "/v1/indexes/" + indexId + "/pipeline:bind-template",
                templateBindBody("plain-text-default", activeFingerprint),
                serverAdminNoReadHeaders);
        final String auditSegment = Files.readString(
                fixture.serverRoot.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);

        assertEquals(201, createIndex.status, createIndex.body);
        assertEquals(201, createDisabled.status, createDisabled.body);
        assertEquals(200, activateDisabled.status, activateDisabled.body);
        assertEquals(200, disableTemplate.status, disableTemplate.body);
        assertPipelineHidden(unauthorizedIndexValid, "plain-text-default", activeFingerprint, "DISABLED");
        assertPipelineHidden(unauthorizedIndexMissing, "missing-bind-template", activeFingerprint, "DISABLED");
        assertPipelineHidden(unauthorizedIndexDisabled, "disabled-bind", disabledFingerprint, "DISABLED");
        assertPipelineHidden(unauthorizedTemplate, "plain-text-default", activeFingerprint, "DISABLED");
        assertEquals(422, authorizedDisabled.status, authorizedDisabled.body);
        assertTrue(authorizedDisabled.body.contains("DESCRIPTOR_REJECTED"));
        assertFalse(authorizedDisabled.body.contains(disabledFingerprint));
        assertEquals(422, fingerprintMismatch.status, fingerprintMismatch.body);
        assertTrue(fingerprintMismatch.body.contains("DESCRIPTOR_REJECTED"));
        assertFalse(fingerprintMismatch.body.contains("sha256:" + "1".repeat(64)));
        assertEquals(200, authorizedValid.status, authorizedValid.body);
        assertTrue(authorizedValid.body.contains("\"status\":\"BOUND_PIPELINE\""));
        assertEquals(200, nonOwnerAdminWithoutIndexRead.status, nonOwnerAdminWithoutIndexRead.body);
        assertTrue(nonOwnerAdminWithoutIndexRead.body.contains("\"status\":\"BOUND_PIPELINE\""));
        assertFalse(auditSegment.contains("SNAPSHOT_MATERIALIZED"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void pipelineRouteBackedAuditContainsSafeMetadataOnly() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> adminHeaders = pipelineHeaders("SERVER_ADMIN,SECURITY_ADMIN,PIPELINE_MANAGE,AUDIT_READ");
        final String rawInput = "SensitivePipelineInput MIXED";
        final Response create = request(
                server,
                "POST",
                "/v1/pipelines/templates",
                json("{\"templateId\":\"audit-pipeline\",\"displayName\":\"Audit Pipeline\","
                        + "\"descriptor\":" + pipelineDescriptorJson("audit-pipeline", false) + "}"),
                adminHeaders);
        final Response policy = request(
                server,
                "POST",
                "/v1/pipelines/components:update-simulation-policy",
                json("{\"componentId\":\"plain-text\",\"simulationPolicy\":\"ALLOWED\"}"),
                adminHeaders);
        final Response simulate = request(
                server,
                "POST",
                "/v1/pipelines/descriptors:simulate",
                json("{\"input\":\"" + rawInput + "\",\"descriptor\":"
                        + pipelineDescriptorJson("audit-descriptor", false) + "}"),
                adminHeaders);
        final Response audit = request(server, "GET", "/v1/security/audit-events?limit=100", null, adminHeaders);
        final String segment = Files.readString(
                fixture.serverRoot.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);

        assertEquals(201, create.status, create.body);
        assertEquals(200, policy.status, policy.body);
        assertEquals(200, simulate.status, simulate.body);
        assertEquals(200, audit.status, audit.body);
        assertTrue(audit.body.contains("PIPELINE_CHANGE"));
        assertTrue(segment.contains("PIPELINE_TEMPLATE_SIMULATE"));
        assertTrue(segment.contains("tokenCount"));
        assertFalse(segment.contains(rawInput));
        assertFalse(segment.contains("SensitivePipelineInput"));
        assertFalse(segment.contains("sensitivepipelineinput"));
        assertFalse(segment.contains("className"));
        assertFalse(segment.contains("jarUrl"));
        assertFalse(segment.contains("pluginUrl"));
        assertFalse(segment.contains("filePath"));
        assertFalse(segment.contains("org.egothor"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void pipelineRoutesHideDeniedLifecycleBindingAndSimulation() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> deniedHeaders = pipelineHeaders("INDEX_READ");
        final String hiddenDescriptor = pipelineDescriptorJson("hidden-pipeline", false);
        assertPipelineHidden(
                request(server, "GET", "/v1/pipelines/templates/plain-text-default", null, deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        assertPipelineHidden(
                request(server, "POST", "/v1/pipelines/templates:update",
                        json("{\"templateId\":\"plain-text-default\",\"version\":1,\"descriptor\":"
                                + hiddenDescriptor + "}"), deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        assertPipelineHidden(
                request(server, "POST", "/v1/pipelines/templates:activate",
                        json("{\"templateId\":\"plain-text-default\",\"version\":1}"), deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        assertPipelineHidden(
                request(server, "POST", "/v1/pipelines/templates:deprecate",
                        json("{\"templateId\":\"plain-text-default\",\"version\":1}"), deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        assertPipelineHidden(
                request(server, "POST", "/v1/pipelines/templates:disable",
                        json("{\"templateId\":\"plain-text-default\",\"version\":1}"), deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        assertPipelineHidden(
                request(server, "POST", "/v1/pipelines/components:update-simulation-policy",
                        json("{\"componentId\":\"plain-text\",\"simulationPolicy\":\"PROHIBITED\"}"), deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        assertPipelineHidden(
                request(server, "POST", "/v1/indexes/idx-hidden/pipeline:bind-template",
                        templateBindBody("plain-text-default", "sha256:" + "2".repeat(64)), deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        assertPipelineHidden(
                request(server, "POST", "/v1/pipelines/templates/plain-text-default:simulate",
                        json("{\"input\":\"Secret Simulation Input\"}"), deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        assertPipelineHidden(
                request(server, "POST", "/v1/pipelines/descriptors:simulate",
                        json("{\"input\":\"Secret Simulation Input\",\"descriptor\":"
                                + hiddenDescriptor + "}"), deniedHeaders),
                "plain-text-default", "hidden-pipeline", "Secret Simulation Input", "sha256:" + "2".repeat(64),
                "DISABLED", "ACTIVE");
        server.service.stop();
        fixture.close();
    }

    @Test
    void pipelineLifecycleForbiddenDescriptorsAndSimulationInputsAreRejected() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> adminHeaders = pipelineHeaders("SERVER_ADMIN,PIPELINE_MANAGE");
        final Response create = request(
                server,
                "POST",
                "/v1/pipelines/templates",
                json("{\"templateId\":\"route-lifecycle\",\"displayName\":\"Route Lifecycle\","
                        + "\"descriptor\":" + pipelineDescriptorJson("route-lifecycle", false) + "}"),
                adminHeaders);
        final Response update = request(
                server,
                "POST",
                "/v1/pipelines/templates:update",
                json("{\"templateId\":\"route-lifecycle\",\"version\":1,\"descriptor\":"
                        + pipelineDescriptorJson("route-lifecycle", true) + "}"),
                adminHeaders);
        final Response activate = request(server, "POST", "/v1/pipelines/templates:activate",
                json("{\"templateId\":\"route-lifecycle\",\"version\":1}"), adminHeaders);
        final Response activeUpdate = request(
                server,
                "POST",
                "/v1/pipelines/templates:update",
                json("{\"templateId\":\"route-lifecycle\",\"version\":1,\"descriptor\":"
                        + pipelineDescriptorJson("route-lifecycle", false) + "}"),
                adminHeaders);
        final Response deprecate = request(server, "POST", "/v1/pipelines/templates:deprecate",
                json("{\"templateId\":\"route-lifecycle\",\"version\":1}"), adminHeaders);
        final Response disable = request(server, "POST", "/v1/pipelines/templates:disable",
                json("{\"templateId\":\"route-lifecycle\",\"version\":1}"), adminHeaders);
        final Response disabledSimulation = request(
                server,
                "POST",
                "/v1/pipelines/templates/route-lifecycle:simulate",
                json("{\"input\":\"Alpha\"}"),
                adminHeaders);
        final String[] forbiddenFields = {
                "className",
                "implementationClass",
                "script",
                "jar",
                "jarUrl",
                "pluginUrl",
                "serviceLoader",
                "resourceUrl",
                "networkUrl",
                "filePath",
                "absolutePath"
        };
        for (final String field : forbiddenFields) {
            final Response forbidden = request(
                    server,
                    "POST",
                    "/v1/pipelines/templates",
                    json("{\"templateId\":\"bad-" + field.toLowerCase(java.util.Locale.ROOT)
                            + "\",\"displayName\":\"Bad\",\"descriptor\":"
                            + descriptorWithForbiddenField(field, "unsafe") + "}"),
                    adminHeaders);
            assertEquals(400, forbidden.status, forbidden.body);
            assertFalse(forbidden.body.contains("unsafe"));
            assertFalse(forbidden.body.contains("org.egothor"));
        }
        final Response nestedForbidden = request(
                server,
                "POST",
                "/v1/pipelines/descriptors:simulate",
                json("{\"input\":\"Alpha\",\"descriptor\":{\"analyzerName\":\"nested\","
                        + "\"tokenizerComponentId\":\"plain-text\",\"componentOptions\":"
                        + "{\"plain-text.option\":{\"script\":\"unsafe\"}}}}"),
                adminHeaders);
        final Response unknownComponent = request(
                server,
                "POST",
                "/v1/pipelines/descriptors:simulate",
                json("{\"input\":\"Alpha\",\"descriptor\":{\"analyzerName\":\"unknown\","
                        + "\"tokenizerComponentId\":\"unknown-tokenizer\"}}"),
                adminHeaders);
        final Response unknownOption = request(
                server,
                "POST",
                "/v1/pipelines/descriptors:simulate",
                json("{\"input\":\"Alpha\",\"descriptor\":{\"analyzerName\":\"unknown-option\","
                        + "\"tokenizerComponentId\":\"plain-text\","
                        + "\"componentOptions\":{\"plain-text.unknown\":\"true\"}}}"),
                adminHeaders);
        final String overlongInput = "a".repeat(4_097);
        final Response overlongSimulation = request(
                server,
                "POST",
                "/v1/pipelines/descriptors:simulate",
                json("{\"input\":\"" + overlongInput + "\",\"descriptor\":"
                        + pipelineDescriptorJson("overlong", false) + "}"),
                adminHeaders);
        final Response malformedSimulation = request(
                server,
                "POST",
                "/v1/pipelines/descriptors:simulate",
                json("{\"input\":\"Alpha\"}"),
                adminHeaders);

        assertEquals(201, create.status, create.body);
        assertEquals(200, update.status, update.body);
        assertEquals(200, activate.status, activate.body);
        assertEquals(422, activeUpdate.status, activeUpdate.body);
        assertEquals(200, deprecate.status, deprecate.body);
        assertEquals(200, disable.status, disable.body);
        assertEquals(422, disabledSimulation.status, disabledSimulation.body);
        assertEquals(400, nestedForbidden.status, nestedForbidden.body);
        assertEquals(400, unknownComponent.status, unknownComponent.body);
        assertEquals(422, unknownOption.status, unknownOption.body);
        assertEquals(400, overlongSimulation.status, overlongSimulation.body);
        assertFalse(overlongSimulation.body.contains(overlongInput));
        assertEquals(400, malformedSimulation.status, malformedSimulation.body);
        assertFalse(malformedSimulation.body.contains("Alpha"));
        server.service.stop();
        fixture.close();
    }

    @Test
    void pipelineRouteVariablesFailClosedForUnsafeSegments() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> adminHeaders = pipelineHeaders("SERVER_ADMIN,PIPELINE_MANAGE,INDEX_MANAGE");
        final Response encodedSlashTemplate = request(
                server,
                "GET",
                "/v1/pipelines/templates/plain-text-default%2Fextra",
                null,
                adminHeaders);
        final Response rawSlashTemplate = request(
                server,
                "GET",
                "/v1/pipelines/templates/plain-text-default/extra",
                null,
                adminHeaders);
        final Response traversalTemplate = request(
                server,
                "GET",
                "/v1/pipelines/templates/..",
                null,
                adminHeaders);
        final Response emptyTemplate = request(
                server,
                "GET",
                "/v1/pipelines/templates/",
                null,
                adminHeaders);
        final Response overlongTemplate = request(
                server,
                "GET",
                "/v1/pipelines/templates/" + "a".repeat(80),
                null,
                adminHeaders);
        final Response ambiguousTemplate = request(
                server,
                "POST",
                "/v1/pipelines/templates:update/extra",
                json("{}"),
                adminHeaders);
        final Response rawSlashIndex = request(
                server,
                "POST",
                "/v1/indexes/idx-a/extra/pipeline:bind-template",
                templateBindBody("plain-text-default", "sha256:" + "3".repeat(64)),
                adminHeaders);
        final List<Response> responses = List.of(
                encodedSlashTemplate,
                rawSlashTemplate,
                traversalTemplate,
                emptyTemplate,
                overlongTemplate,
                ambiguousTemplate,
                rawSlashIndex);
        for (final Response response : responses) {
            assertTrue(response.status == 404 || response.status == 400, response.body);
            assertFalse(response.body.contains("plain-text-default/extra"));
            assertFalse(response.body.contains("idx-a/extra"));
            assertFalse(response.body.contains("Exception"));
            assertFalse(response.body.contains("StackTrace"));
            assertFalse(response.body.contains("org.egothor"));
        }
        server.service.stop();
        fixture.close();
    }

    @Test
    void monitoredImportRouteRejectsUnsafeFilenamesWithoutDisclosure() throws IOException {
        final ConcreteHttpFixture fixture = concreteHttpFixture();
        final EgothorServerConfiguration configuration = configuration();
        final TestServer server = startServer(
                fixture.operationalFacade,
                fixture.applicationFacade,
                new DocumentMutationStreamingWriter(fixture.documentMutationService),
                HttpTransportLimits.defaults(),
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK),
                fixture.identity::load);
        final Map<String, String> adminHeaders = Map.of(
                "X-Egothor-Subject", SUBJECT_ID,
                "X-Egothor-Permissions", "SECURITY_ADMIN,SERVER_ADMIN");
        final Response traversal = importKeyWithFilename(server, adminHeaders, "..hidden.bin");
        final Response absolute = importKeyWithFilename(server, adminHeaders, "/tmp/hidden-import.bin");
        final Response separator = importKeyWithFilename(server, adminHeaders, "nested/hidden-import.bin");
        final Response malformed = importKeyWithFilename(server, adminHeaders, "hidden$key.bin");
        final Response blank = importKeyWithFilename(server, adminHeaders, "");
        final Response overlong = importKeyWithFilename(server, adminHeaders, "a".repeat(129));

        assertUnsafeImportFilenameRejected(traversal, "..hidden.bin", 422);
        assertUnsafeImportFilenameRejected(absolute, "/tmp/hidden-import.bin", 422);
        assertUnsafeImportFilenameRejected(separator, "nested/hidden-import.bin", 422);
        assertUnsafeImportFilenameRejected(malformed, "hidden$key.bin", 422);
        assertUnsafeImportFilenameRejected(blank, "\"filename\":\"\"", 400);
        assertUnsafeImportFilenameRejected(overlong, "a".repeat(129), 400);
        server.service.stop();
        fixture.close();
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void activeRequestListingShowsOnlySanitizedInFlightRequestsAndUnregistersCompletedOnes()
            throws Exception {
        final ProductionAuthFixture authentication = productionAuthFixture();
        final EgothorServerConfiguration productionConfiguration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("active-request-http"),
                EgothorServerRuntimeMode.PRODUCTION,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        final FakeApplicationFacade application = new FakeApplicationFacade();
        application.holdCurrentSession = true;
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                application,
                new RecordingWriter(),
                HttpTransportLimits.defaults(),
                productionConfiguration,
                HttpTransportAuthenticator.combined(productionConfiguration, CLOCK, authentication.authentication));
        final Map<String, String> bearerHeaders = Map.of("Authorization", "Bearer " + authentication.token);
        final AtomicReference<Response> heldResponse = new AtomicReference<>();
        final AtomicReference<Throwable> heldFailure = new AtomicReference<>();
        final Thread requestThread = Thread.ofVirtual().start(() -> {
            try {
                heldResponse.set(request(server, "GET", "/v1/session/current", null, bearerHeaders));
            } catch (final IOException exception) {
                heldFailure.set(exception);
            }
        });
        assertTrue(application.enteredCurrentSession.await(5, TimeUnit.SECONDS));

        final Response active = request(server, "GET", "/v1/operations/requests/active", null, bearerHeaders);

        assertEquals(200, active.status, active.body);
        assertTrue(active.body.contains("\"activeRequests\""));
        assertTrue(active.body.contains("\"routeIdentifier\":\"/v1/session/current\""));
        assertTrue(active.body.contains("\"routeFamily\":\"AUTHENTICATION\""));
        assertTrue(active.body.contains("\"authMechanism\":\"API_KEY\""));
        assertTrue(active.body.contains("\"principalId\":\"" + SUBJECT_ID + "\""));
        assertTrue(active.body.contains("\"state\":\"RUNNING\""));
        assertTrue(active.body.contains("\"deadlineClass\":\"TRANSPORT_BOUNDARY\""));
        assertFalse(active.body.contains(authentication.token));
        assertFalse(active.body.contains("Authorization"));
        assertFalse(active.body.contains("api-verification-secret-material"));

        application.releaseCurrentSession.countDown();
        requestThread.join(Duration.ofSeconds(5));
        assertNull(heldFailure.get());
        assertEquals(200, heldResponse.get().status, heldResponse.get().body);
        assertTrue(server.activeRequests.snapshot().stream()
                .noneMatch(snapshot -> "/v1/session/current".equals(snapshot.routeIdentifier())));
        server.service.stop();
    }

    @Test
    void activeRequestListingRequiresOperationsPermission() throws IOException {
        final TestServer server = startServer(
                new FakeOperationalFacade(),
                new FakeApplicationFacade(),
                new RecordingWriter(),
                HttpTransportLimits.defaults());

        final Response unauthenticated = request(server, "GET", "/v1/operations/requests/active", null, Map.of());
        final Response nonAdmin = request(
                server,
                "GET",
                "/v1/operations/requests/active",
                null,
                Map.of(
                        "X-Egothor-Subject", SUBJECT_ID,
                        "X-Egothor-Permissions", "INDEX_WRITE"));

        assertEquals(401, unauthenticated.status, unauthenticated.body);
        assertEquals(403, nonAdmin.status, nonAdmin.body);
        assertTrue(nonAdmin.body.contains("AUTHORIZATION_DENIED"));
        assertFalse(nonAdmin.body.contains("/v1/session/current"));
        server.service.stop();
    }

    @Test
    void openApiDocumentsT18cIdentityAdministrationRoutes() throws IOException {
        final String openApi;
        try (InputStream input = getClass().getResourceAsStream("/openapi/egothor-t16-openapi.yaml")) {
            assertNotNull(input);
            openApi = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertTrue(openApi.contains("/v1/security/subjects:disable"));
        assertTrue(openApi.contains("/v1/auth/capabilities"));
        assertTrue(openApi.contains("AuthCapabilitiesResponse"));
        assertTrue(openApi.contains("AuthTotpCapability"));
        assertTrue(openApi.contains("AuthRecoveryCapability"));
        assertTrue(openApi.contains("AuthRecoverySelfServiceRequestState"));
        assertTrue(openApi.contains("UNAVAILABLE_MISSING_DELIVERY"));
        assertTrue(openApi.contains("AuthRecoveryUserMessageCode"));
        assertTrue(openApi.contains("ADMIN_ISSUED_RECOVERY_ONLY"));
        assertTrue(openApi.contains("/v1/indexes/{indexId}/auto-start"));
        assertTrue(openApi.contains("/v1/security/subjects:update-security"));
        assertTrue(openApi.contains("/v1/security/subjects:update-contact"));
        assertTrue(openApi.contains("/v1/security/subjects:issue-recovery"));
        assertTrue(openApi.contains("/v1/security/subjects:invalidate-recovery"));
        assertTrue(openApi.contains("/v1/security/subjects/{subjectId}/recovery-state"));
        assertTrue(openApi.contains("/v1/auth/recovery:confirm"));
        assertTrue(openApi.contains("/v1/auth/recovery:request"));
        assertTrue(openApi.contains("RecoveryRequestInitiationRequest"));
        assertTrue(openApi.contains("RecoveryRequestInitiationResponse"));
        assertTrue(openApi.contains("Generic non-enumerating recovery request response"));
        assertTrue(openApi.contains("/v1/auth/recovery:complete-password"));
        assertTrue(openApi.contains("/v1/auth/recovery:complete-totp"));
        assertTrue(openApi.contains("/v1/security/session-assurance-policies"));
        assertTrue(openApi.contains("/v1/security/groups:add-subject"));
        assertTrue(openApi.contains("/v1/security/groups:remove-subject"));
        assertTrue(openApi.contains("/v1/security/roles:update-permissions"));
        assertTrue(openApi.contains("/v1/security/roles:assign"));
        assertTrue(openApi.contains("/v1/security/roles:revoke"));
        assertTrue(openApi.contains("/v1/security/permissions"));
        assertTrue(openApi.contains("/v1/security/external-bindings"));
        assertTrue(openApi.contains("/v1/security/external-bindings:update"));
        assertTrue(openApi.contains("/v1/security/external-bindings:disable"));
        assertTrue(openApi.contains("/v1/security/external-enrollment-policies"));
        assertTrue(openApi.contains("/v1/security/external-enrollment-policies:update"));
        assertTrue(openApi.contains("/v1/security/external-enrollment-policies:disable"));
        assertTrue(openApi.contains("/v1/security/external-enrollments"));
        assertTrue(openApi.contains("/v1/security/external-enrollments:approve"));
        assertTrue(openApi.contains("/v1/security/external-enrollments:reject"));
        assertTrue(openApi.contains("/v1/security/external-enrollments:expire"));
        assertTrue(openApi.contains("/v1/security/external-enrollments:simulate"));
        assertTrue(openApi.contains("/v1/security/audit-events"));
        assertTrue(openApi.contains("/v1/security/indexes:transfer-owner"));
        assertTrue(openApi.contains("/v1/security/indexes:grant-acl"));
        assertTrue(openApi.contains("/v1/security/indexes:revoke-acl"));
        assertTrue(openApi.contains("/v1/security/indexes:update-confidentiality"));
        assertTrue(openApi.contains("/v1/security/indexes:update-integrity"));
        assertTrue(openApi.contains("/v1/security/indexes:update-level-registries"));
        assertTrue(openApi.contains("/v1/security/indexes:update-conflict"));
        assertTrue(openApi.contains("/v1/security/indexes:update-accepted-authentication"));
        assertTrue(openApi.contains("SubjectInventoryResponse"));
        assertTrue(openApi.contains("GroupInventoryResponse"));
        assertTrue(openApi.contains("RoleInventoryResponse"));
        assertTrue(openApi.contains("PermissionCatalogResponse"));
        assertTrue(openApi.contains("ExternalBindingInventoryResponse"));
        assertTrue(openApi.contains("ExternalBindingMutationResponse"));
        assertTrue(openApi.contains("ExternalEnrollmentPolicyRequest"));
        assertTrue(openApi.contains("ExternalEnrollmentAdministrationResponse"));
        assertTrue(openApi.contains("ExternalEnrollmentPolicySummary"));
        assertTrue(openApi.contains("PendingExternalEnrollmentSummary"));
        assertTrue(openApi.contains("ExternalEnrollmentSimulationSummary"));
        assertTrue(openApi.contains("AuditEventInventoryResponse"));
        assertTrue(openApi.contains("AuditEventSummary"));
        assertTrue(openApi.contains("IndexSecurityInventoryResponse"));
        assertTrue(openApi.contains("IndexSecuritySummary"));
        assertTrue(openApi.contains("KeyProviderInventoryResponse"));
        assertTrue(openApi.contains("KeyProviderSummary"));
        assertTrue(openApi.contains("KeyInventoryResponse"));
        assertTrue(openApi.contains("KeySummary"));
        assertTrue(openApi.contains("/v1/security/api-keys"));
        assertTrue(openApi.contains("/v1/security/api-keys:issue"));
        assertTrue(openApi.contains("/v1/security/api-keys:disable"));
        assertTrue(openApi.contains("ApiKeyInventoryResponse"));
        assertTrue(openApi.contains("ApiKeyIssueResponse"));
        assertTrue(openApi.contains("ApiKeyDisableRequest"));
        assertTrue(openApi.contains("one-time bearer secret"));
        assertTrue(openApi.contains("/v1/document-server/tokens"));
        assertTrue(openApi.contains("/v1/document-server/domains/{documentStoreDomainId}/permission-policy"));
        assertTrue(openApi.contains("DocumentServerTokenIssueRequest"));
        assertTrue(openApi.contains("DocumentServerTokenIssueResponse"));
        assertTrue(openApi.contains("DocumentServerPermissionPolicyRequest"));
        assertTrue(openApi.contains("DocumentServerPermissionPolicyResponse"));
        assertTrue(openApi.contains("accessToken"));
        assertTrue(openApi.contains("browser-login contract"));
        assertTrue(openApi.contains("/v1/pipelines/components"));
        assertTrue(openApi.contains("/v1/pipelines/components:update-simulation-policy"));
        assertTrue(openApi.contains("/v1/pipelines/templates"));
        assertTrue(openApi.contains("/v1/pipelines/templates/{templateId}"));
        assertTrue(openApi.contains("/v1/pipelines/templates:update"));
        assertTrue(openApi.contains("/v1/pipelines/templates:activate"));
        assertTrue(openApi.contains("/v1/pipelines/templates:deprecate"));
        assertTrue(openApi.contains("/v1/pipelines/templates:disable"));
        assertTrue(openApi.contains("/v1/indexes/{indexId}/pipeline:bind-template"));
        assertTrue(openApi.contains("/v1/pipelines/templates/{templateId}:simulate"));
        assertTrue(openApi.contains("/v1/pipelines/descriptors:simulate"));
        assertTrue(openApi.contains("PipelineTemplateBindResponse"));
        assertTrue(openApi.contains("$ref: \"#/components/responses/PipelineTemplateBind\""));
        assertTrue(openApi.contains("PipelineComponentInventoryResponse"));
        assertTrue(openApi.contains("PipelineTemplateInventoryResponse"));
        assertTrue(openApi.contains("PipelineTemplateMutationResponse"));
        assertTrue(openApi.contains("PipelineSimulationResponse"));
        assertTrue(openApi.contains("IssueRecoveryResponse"));
        assertTrue(openApi.contains("RecoveryConfirmResponse"));
        assertTrue(openApi.contains("RecoveryCompletionResponse"));
        assertTrue(openApi.contains("/v1/security/browser-sessions"));
        assertTrue(openApi.contains("/v1/security/browser-sessions:invalidate"));
        assertTrue(openApi.contains("/v1/security/browser-sessions:invalidate-subject"));
        assertTrue(openApi.contains("BrowserSessionInventoryResponse"));
        assertTrue(openApi.contains("BrowserSessionMutationResponse"));
        assertTrue(openApi.contains("/v1/operations/requests:cancel"));
        assertTrue(openApi.contains("ActiveRequestCancellationResponse"));
        assertTrue(openApi.contains("CURRENT_TRANSPORT_HAS_NO_SAFE_PRECOMMIT_CANCELLATION"));
        assertSessionRoutesDocumented(openApi);
        assertSearchRouteDocumented(openApi);
        assertIndexLifecycleMutationRouteDocumented(openApi, "/v1/indexes", "201");
        assertIndexLifecycleMutationRouteDocumented(openApi, "/v1/indexes/{indexId}:open", "200");
        assertIndexLifecycleMutationRouteDocumented(openApi, "/v1/indexes/{indexId}:close", "200");
        assertIndexLifecycleMutationRouteDocumented(openApi, "/v1/indexes/{indexId}/auto-start", "200");
        assertDocumentMutationRouteDocumented(openApi);
        assertSourceDocumentRouteDocumented(openApi);
        assertDeleteByQueryRouteDocumented(openApi);
        assertKeyInventoryRouteDocumented(openApi, "/v1/security/key-providers", "KeyProviderInventoryResponse", true);
        assertKeyInventoryRouteDocumented(openApi, "/v1/security/keys", "KeyInventoryResponse", true);
        assertKeyInventoryRouteDocumented(openApi, "/v1/security/keys/own", "KeyInventoryResponse", false);
        assertKeyMutationRouteDocumented(openApi, "/v1/security/keys:generate", "201", true);
        assertKeyMutationRouteDocumented(openApi, "/v1/security/keys:import", "201", true);
        assertKeyMutationRouteDocumented(openApi, "/v1/security/keys:assign", "200", true);
        assertKeyMutationRouteDocumented(openApi, "/v1/security/keys:disable-own", "200", false);
        assertKeyMutationRouteDocumented(openApi, "/v1/security/keys:delete-own", "200", false);
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/subjects", "201");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/subjects:disable", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/subjects:update-security", "200");
        for (final String path : List.of(
                "/v1/security/subjects",
                "/v1/security/subjects:disable",
                "/v1/security/subjects:update-security",
                "/v1/security/session-assurance-policies",
                "/v1/security/groups",
                "/v1/security/groups:disable",
                "/v1/security/groups:add-subject",
                "/v1/security/groups:remove-subject",
                "/v1/security/roles",
                "/v1/security/roles:disable",
                "/v1/security/roles:update-permissions",
                "/v1/security/roles:assign",
                "/v1/security/roles:revoke")) {
            final String post = openApiOperationBlock(openApiPathBlock(openApi, path), "post");
            assertTrue(post.contains("        \"400\":"), path + " must document malformed requests");
        }
        assertRecoveryRouteDocumented(openApi, "/v1/security/subjects:update-contact", "200",
                "RecoveryAdministrationResponse");
        assertRecoveryRouteDocumented(openApi, "/v1/security/subjects:issue-recovery", "201",
                "IssueRecoveryResponse");
        assertRecoveryRouteDocumented(openApi, "/v1/security/subjects:invalidate-recovery", "200",
                "RecoveryAdministrationResponse");
        assertRecoveryRouteDocumented(openApi, "/v1/auth/recovery:confirm", "200", "RecoveryConfirmResponse");
        assertRecoveryRouteDocumented(openApi, "/v1/auth/recovery:complete-password", "200",
                "RecoveryCompletionResponse");
        assertRecoveryRouteDocumented(openApi, "/v1/auth/recovery:complete-totp", "200",
                "RecoveryCompletionResponse");
        assertPublicRecoveryCompletionSchemasDoNotRequireSubjectId(openApi);
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/session-assurance-policies", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/groups", "201");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/groups:disable", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/groups:add-subject", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/groups:remove-subject", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/roles", "201");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/roles:disable", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/roles:update-permissions", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/roles:assign", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/roles:revoke", "200");
        assertExternalBindingMutationRouteDocumented(openApi, "/v1/security/external-bindings", "201");
        assertExternalBindingMutationRouteDocumented(openApi, "/v1/security/external-bindings:update", "200");
        assertExternalBindingMutationRouteDocumented(openApi, "/v1/security/external-bindings:disable", "200");
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollment-policies", "get", "200",
                false);
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollment-policies", "post", "201",
                true);
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollment-policies:update", "post",
                "200", true);
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollment-policies:disable", "post",
                "200", true);
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollments", "get", "200", false);
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollments:approve", "post", "200",
                true);
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollments:reject", "post", "200",
                true);
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollments:expire", "post", "200",
                true);
        assertExternalEnrollmentRouteDocumented(openApi, "/v1/security/external-enrollments:simulate", "post", "200",
                true);
        assertAuditEventRouteDocumented(openApi);
        assertIndexSecurityRouteDocumented(openApi);
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/indexes:transfer-owner", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/indexes:grant-acl", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/indexes:revoke-acl", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/indexes:update-confidentiality", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/indexes:update-integrity", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/indexes:update-level-registries", "200");
        assertSecurityMutationRouteDocumented(openApi, "/v1/security/indexes:update-conflict", "200");
        assertSecurityMutationRouteDocumented(
                openApi,
                "/v1/security/indexes:update-accepted-authentication",
                "200");
        assertFalse(openApi.contains("BEGIN CERTIFICATE"));
        assertFalse(openApi.contains("api-verification-secret-material"));
        assertFalse(openApi.contains("memory:"));
        assertFalse(openApi.contains("zeroecho.keyring"));
        assertFalse(openApi.contains("jarUrl:"));
        assertFalse(openApi.contains("pluginUrl:"));
        assertFalse(openApi.contains("filePath:"));
    }

    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpStreamingDocumentWriter writer,
            final HttpTransportLimits limits) {
        return startServer(facade, new FakeApplicationFacade(), writer, limits);
    }

    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpTransportLimits limits) {
        return startServer(facade, application, writer, limits, configuration());
    }

    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpSourceDocumentWriter sourceWriter,
            final HttpTransportLimits limits) {
        return startServer(
                facade,
                application,
                writer,
                sourceWriter,
                limits,
                configuration(),
                HttpTransportAuthenticator.developmentTrusted(configuration(), CLOCK),
                BrowserSessionStore.disabled(),
                this::identitySnapshot,
                RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY);
    }

    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpTransportLimits limits,
            final EgothorServerConfiguration configuration) {
        return startServer(
                facade,
                application,
                writer,
                limits,
                configuration,
                HttpTransportAuthenticator.developmentTrusted(configuration, CLOCK));
    }

    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpTransportLimits limits,
            final EgothorServerConfiguration configuration,
            final HttpTransportAuthenticator authenticator) {
        return startServer(
                facade,
                application,
                writer,
                limits,
                configuration,
                authenticator,
                this::identitySnapshot);
    }

    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpSourceDocumentWriter sourceWriter,
            final HttpTransportLimits limits,
            final EgothorServerConfiguration configuration,
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource snapshotSource) {
        return startServer(
                facade,
                application,
                writer,
                sourceWriter,
                limits,
                configuration,
                authenticator,
                BrowserSessionStore.disabled(),
                snapshotSource,
                RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY);
    }

    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpTransportLimits limits,
            final EgothorServerConfiguration configuration,
            final HttpTransportAuthenticator authenticator,
            final BrowserSessionStore browserSessions,
            final HttpIdentitySnapshotSource snapshotSource) {
        return startServer(
                facade,
                application,
                writer,
                new RecordingSourceWriter(),
                limits,
                configuration,
                authenticator,
                browserSessions,
                snapshotSource,
                RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY);
    }

    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpTransportLimits limits,
            final EgothorServerConfiguration configuration,
            final HttpTransportAuthenticator authenticator,
            final BrowserSessionStore browserSessions,
            final HttpIdentitySnapshotSource snapshotSource,
            final RecoveryDeliveryState recoveryDeliveryState) {
        return startServer(
                facade,
                application,
                writer,
                new RecordingSourceWriter(),
                limits,
                configuration,
                authenticator,
                browserSessions,
                snapshotSource,
                recoveryDeliveryState);
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpSourceDocumentWriter sourceWriter,
            final HttpTransportLimits limits,
            final EgothorServerConfiguration configuration,
            final HttpTransportAuthenticator authenticator,
            final BrowserSessionStore browserSessions,
            final HttpIdentitySnapshotSource snapshotSource,
            final RecoveryDeliveryState recoveryDeliveryState) {
        final ActiveRequestRegistry activeRequests = new ActiveRequestRegistry(CLOCK);
        final HttpTransportRouter router = new HttpTransportRouter(limits, activeRequests);
        final HttpIndexOperationGate gate = new HttpIndexOperationGate(limits.maxActiveOperationsPerIndex());
        final HttpConcurrencyLimiter limiter = new HttpConcurrencyLimiter(limits);
        final EgothorHttpApi api = new EgothorHttpApi(
                authenticator,
                snapshotSource,
                facade,
                application,
                writer,
                sourceWriter,
                gate,
                limiter,
                activeRequests,
                limits,
                CLOCK,
                browserSessions,
                configuration,
                recoveryDeliveryState);
        api.register(router);
        final HttpTransportService service = new HttpTransportService(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
                router,
                Thread.ofVirtual().name("test-http-", 0).factory());
        service.start(new ServerRuntimeContext(configuration, Logger.getLogger("test-http")));
        return new TestServer(service, gate, limiter, activeRequests);
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    private TestServer startServer(
            final HttpOperationalFacade facade,
            final HttpApplicationFacade application,
            final HttpStreamingDocumentWriter writer,
            final HttpTransportLimits limits,
            final EgothorServerConfiguration configuration,
            final HttpTransportAuthenticator authenticator,
            final HttpIdentitySnapshotSource snapshotSource) {
        final ActiveRequestRegistry activeRequests = new ActiveRequestRegistry(CLOCK);
        final HttpTransportRouter router = new HttpTransportRouter(limits, activeRequests);
        final HttpIndexOperationGate gate = new HttpIndexOperationGate(limits.maxActiveOperationsPerIndex());
        final HttpConcurrencyLimiter limiter = new HttpConcurrencyLimiter(limits);
        final EgothorHttpApi api = new EgothorHttpApi(
                authenticator,
                snapshotSource,
                facade,
                application,
                writer,
                new RecordingSourceWriter(),
                gate,
                limiter,
                activeRequests,
                limits,
                CLOCK,
                configuration);
        api.register(router);
        final HttpTransportService service = new HttpTransportService(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
                router,
                Thread.ofVirtual().name("test-http-", 0).factory());
        service.start(new ServerRuntimeContext(configuration, Logger.getLogger("test-http")));
        return new TestServer(service, gate, limiter, activeRequests);
    }

    private ConcreteHttpFixture concreteHttpFixture() {
        return concreteHttpFixture(EgothorIndexQuotaConfiguration.defaults());
    }

    private ConcreteHttpFixture concreteHttpFixture(final EgothorIndexQuotaConfiguration quotaConfiguration) {
        return concreteHttpFixture(
                quotaConfiguration,
                RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY,
                new RecordingRecoveryDeliveryProvider(false),
                RecoveryRequestThrottle.defaults(CLOCK));
    }

    private ConcreteHttpFixture concreteHttpFixture(
            final RecoveryDeliveryState recoveryDeliveryState,
            final RecordingRecoveryDeliveryProvider recoveryDeliveryProvider,
            final RecoveryRequestThrottle recoveryRequestThrottle) {
        return concreteHttpFixture(
                EgothorIndexQuotaConfiguration.defaults(),
                recoveryDeliveryState,
                recoveryDeliveryProvider,
                recoveryRequestThrottle);
    }

    private ConcreteHttpFixture concreteHttpFixture(
            final EgothorIndexQuotaConfiguration quotaConfiguration,
            final RecoveryDeliveryState recoveryDeliveryState,
            final RecoveryDeliveryProvider recoveryDeliveryProvider,
            final RecoveryRequestThrottle recoveryRequestThrottle) {
        final java.nio.file.Path serverRoot = temporaryDirectory.resolve("concrete-http");
        final FileIdentityRepository identity = new FileIdentityRepository(serverRoot);
        final IdentityRepositorySnapshot initialized = identity.initializeIfAbsent();
        identity.store(identitySnapshotForRepository(initialized.repositoryId(), initialized.sequence()));
        final IndexAuthorizationService authorizationService = new IndexAuthorizationService();
        final PipelineAdministrationService pipelineAdministration =
                new PipelineAdministrationService(serverRoot, CLOCK);
        final IndexLifecycleHttpFacade lifecycle = IndexLifecycleHttpFacade.create(
                serverRoot,
                authorizationService,
                event -> { },
                pipelineAdministration::materializeAuthorizedReference,
                quotaConfiguration,
                CLOCK);
        final DocumentMutationAuditSink mutationAudit = DocumentMutationAuditSink.disabledExplicit();
        final org.egothor.server.internal.document.DocumentMutationService mutationService =
                lifecycle.documentMutationService(authorizationService, mutationAudit);
        final AtomicReference<Runnable> searchRefreshHook = new AtomicReference<>(() -> { });
        final org.egothor.server.internal.search.ServerSearchService searchService =
                lifecycle.searchService(
                        authorizationService,
                        ServerSearchAuditSink.disabledExplicit(),
                        new SearchAuthorizationRefresh(
                                () -> {
                                    searchRefreshHook.get().run();
                                    return identity.load();
                                }, CLOCK, (binding, at) -> true));
        final org.egothor.server.internal.governance.DeleteByQueryGovernanceService governanceService =
                lifecycle.deleteByQueryGovernanceService(authorizationService, mutationService, mutationAudit);
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(serverRoot);
        final byte[] apiSecret = "api-verification-secret-material".getBytes(StandardCharsets.UTF_8);
        final SecretProviderRegistry secretProviderRegistry =
                SecretProviderRegistry.testDefaults(name -> null, Map.of("api-secret", apiSecret));
        final TransportAuthenticationFacade administrationAuthentication = TransportAuthenticationFacade.apiKey(
                identity,
                new SecretResolutionService(secretProviderRegistry),
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                CLOCK,
                Map.of(),
                new DeterministicSecureRandom());
        final CopyOnWriteArrayList<SecurityAdministrationAuditEvent> recoveryAuditEvents = new CopyOnWriteArrayList<>();
        final IndexOwnerAdministrationService ownerAdministration = new IndexOwnerAdministrationService(
                serverRoot,
                authorizationService,
                event -> { },
                quotaConfiguration,
                CLOCK);
        final SecurityAdministrationService securityAdministration = new SecurityAdministrationService(
                identity,
                catalogRegistry,
                null,
                CLOCK,
                ownerAdministration,
                secretProviderRegistry,
                new MonitoredKeyImportService(serverRoot.resolve("imports"), 1024L),
                new BoundedAuditReadService(serverRoot),
                administrationAuthentication,
                new org.egothor.server.internal.index.IndexSecurityMutationAccess(serverRoot, catalogRegistry));
        final OperationalService operationalService = lifecycle.operationalService(
                () -> new EgothorServerReadinessSnapshot(true, EgothorServerLifecycleState.RUNNING, "ready"),
                catalogRegistry,
                identity,
                secretProviderRegistry,
                OperationalAuditSink.noOp());
        return new ConcreteHttpFixture(
                serverRoot,
                identity,
                mutationService,
                governanceService,
                searchService,
                searchRefreshHook,
                new ArrayList<>(),
                new CopyOnWriteArrayList<>(),
                new AtomicBoolean(),
                new ServiceBackedHttpApplicationFacade(
                        lifecycle,
                        mutationService,
                        searchService,
                        new DirectSearchDisclosureGuard(
                                catalogRegistry, authorizationService,
                                new SearchAuthorizationRefresh(identity::load, CLOCK, (binding, at) -> true),
                                new SearchConflictAuthority(2), (binding, at) -> true, false),
                        governanceService,
                        securityAdministration,
                        new LocalAccountRecoveryService(
                                identity,
                                secretProviderRegistry,
                                recoveryAuditEvents::add,
                                CLOCK,
                                new SecureRandom(new byte[] {1, 2, 3, 4}),
                                KeyReferenceKind.TEST_IN_MEMORY,
                                recoveryDeliveryProvider,
                                recoveryRequestThrottle),
                        DocumentServerTokenIssuerService.zeroEchoBacked(
                                secretProviderRegistry.provider(KeyReferenceKind.ZEROECHO),
                                recoveryAuditEvents::add,
                                CLOCK),
                        pipelineAdministration,
                        DocumentServerBackendIndexFromSourceService.configured(
                                EgothorDocumentServerIndexFromSourceConfiguration.disabled(),
                                mutationService,
                                CLOCK),
                        CLOCK),
                new ServiceBackedHttpOperationalFacade(operationalService),
                ownerAdministration,
                recoveryAuditEvents,
                recoveryDeliveryState);
    }

    private ProductionAuthFixture productionAuthFixture() {
        final byte[] secretBytes = "api-verification-secret-material".getBytes(StandardCharsets.UTF_8);
        final KeyReference keyReference = KeyReference.parse("memory:api-secret");
        final SecretResolutionService resolutionService = new SecretResolutionService(
                SecretProviderRegistry.testDefaults(name -> null, Map.of("api-secret", secretBytes)));
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory.resolve("identity-api-key"));
        repository.initializeIfAbsent();
        repository.createRole(new IdentityRoleRecord(
                "security-admin",
                true,
                "Security administrator",
                null,
                List.of(IdentityPermission.SECURITY_ADMIN)));
        repository.createSubject(new IdentitySubjectRecord(
                SUBJECT_ID,
                true,
                "HTTP Subject",
                null,
                "default",
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of("security-admin"),
                List.of(),
                List.of(),
                Map.of()));
        final TransportAuthenticationFacade authentication = TransportAuthenticationFacade.apiKey(
                repository,
                resolutionService,
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                CLOCK,
                Map.of("api-key-primary", keyReference),
                new DeterministicSecureRandom());
        final SubjectSession issuingSession = new SubjectSession(
                "session-33333333-3333-3333-3333-333333333333",
                SUBJECT_ID,
                "default",
                org.egothor.server.internal.identity.AuthenticationMethod.API_KEY,
                "api-key",
                CLOCK.instant(),
                null,
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of("security-admin"),
                List.of(),
                Set.of(IdentityPermission.SECURITY_ADMIN));
        try (TransportAuthenticationFacade.IssuedTransportApiKey issued = authentication.issueApiKey(
                SUBJECT_ID,
                "api-key-primary",
                keyReference,
                Instant.parse("2026-06-07T00:00:00Z"),
                Instant.parse("2026-06-08T00:00:00Z"),
                issuingSession)) {
            final byte[] tokenBytes = issued.plaintextToken().copyBytes();
            try {
                return new ProductionAuthFixture(authentication, new String(tokenBytes, StandardCharsets.UTF_8));
            } finally {
                Arrays.fill(tokenBytes, (byte) 0);
            }
        }
    }

    private LocalLoginFixture localLoginFixture(final Clock clock) {
        return localLoginFixture(clock, null);
    }

    private LocalLoginFixture localLoginFixture(
            final Clock clock,
            final SearchConflictAuthority conflictAuthority) {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory.resolve("identity-local-login"));
        repository.initializeIfAbsent();
        repository.createRole(new IdentityRoleRecord(
                "server-admin",
                true,
                "Server administrator",
                null,
                List.of(IdentityPermission.SERVER_ADMIN)));
        repository.createSubject(new IdentitySubjectRecord(
                SUBJECT_ID,
                true,
                "HTTP Local Subject",
                null,
                "default",
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of("server-admin"),
                List.of(),
                List.of(),
                Map.of()));
        final String credentialId = LocalPasswordAuthenticationTestSupport.installLocalPasswordCredential(
                repository,
                SUBJECT_ID,
                "alice",
                "correct horse");
        final byte[] totpSeed = "12345678901234567890".getBytes(StandardCharsets.UTF_8);
        final KeyReference mfaReference = KeyReference.parse("memory:totp-seed");
        final SecretResolutionService resolutionService = new SecretResolutionService(
                SecretProviderRegistry.testDefaults(name -> null, Map.of("totp-seed", totpSeed)));
        final TransportAuthenticationFacade authentication = TransportAuthenticationFacade.apiKey(
                repository,
                resolutionService,
                EgothorServerRuntimeMode.DEVELOPMENT,
                EgothorAccessControlMode.REQUIRED,
                clock,
                Map.of("mfa-totp-primary", mfaReference),
                new DeterministicSecureRandom());
        final java.util.concurrent.CopyOnWriteArrayList<SecurityAdministrationAuditEvent> auditEvents =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        final EgothorServerConfiguration configuration = new EgothorServerConfiguration(
                temporaryDirectory.resolve("local-login-http"),
                EgothorServerRuntimeMode.DEVELOPMENT,
                8080,
                "",
                EgothorAccessControlMode.REQUIRED);
        final BrowserSessionStore browserSessions = new BrowserSessionStore(
                configuration.browserSessions(),
                clock,
                new DeterministicSecureRandom(),
                authentication,
                auditEvents::add,
                conflictAuthority);
        final HttpTransportAuthenticator authenticator = HttpTransportAuthenticator.combined(
                configuration,
                clock,
                authentication,
                browserSessions);
        return new LocalLoginFixture(
                repository,
                credentialId,
                totpSeed,
                auditEvents,
                configuration,
                browserSessions,
                authenticator);
    }

    private ProductionAuthFixture productionAuthFixture(final FileIdentityRepository repository) {
        return productionAuthFixture(repository, SUBJECT_ID);
    }

    private ProductionAuthFixture productionAuthFixture(
            final FileIdentityRepository repository,
            final String subjectId) {
        final byte[] secretBytes = "api-verification-secret-material".getBytes(StandardCharsets.UTF_8);
        final KeyReference keyReference = KeyReference.parse("memory:api-secret");
        final SecretResolutionService resolutionService = new SecretResolutionService(
                SecretProviderRegistry.testDefaults(name -> null, Map.of("api-secret", secretBytes)));
        final TransportAuthenticationFacade authentication = TransportAuthenticationFacade.apiKey(
                repository,
                resolutionService,
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                CLOCK,
                Map.of("api-key-primary", keyReference),
                new DeterministicSecureRandom());
        final SubjectSession issuingSession = new SubjectSession(
                "session-33333333-3333-3333-3333-333333333333",
                SUBJECT_ID,
                "default",
                org.egothor.server.internal.identity.AuthenticationMethod.API_KEY,
                "api-key",
                CLOCK.instant(),
                null,
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of("role-http"),
                List.of(),
                Set.of(IdentityPermission.SECURITY_ADMIN));
        try (TransportAuthenticationFacade.IssuedTransportApiKey issued = authentication.issueApiKey(
                subjectId,
                "api-key-primary",
                keyReference,
                Instant.parse("2026-06-07T00:00:00Z"),
                Instant.parse("2026-06-08T00:00:00Z"),
                issuingSession)) {
            final byte[] tokenBytes = issued.plaintextToken().copyBytes();
            try {
                return new ProductionAuthFixture(authentication, new String(tokenBytes, StandardCharsets.UTF_8));
            } finally {
                Arrays.fill(tokenBytes, (byte) 0);
            }
        }
    }

    private EgothorServerConfiguration configuration() {
        return new EgothorServerConfiguration(
                temporaryDirectory,
                EgothorServerRuntimeMode.DEVELOPMENT,
                8080,
                "",
                EgothorAccessControlMode.DEVELOPMENT_INSECURE);
    }

    private IdentityRepositorySnapshot identitySnapshot() {
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                0L,
                List.of(new IdentitySubjectRecord(
                        SUBJECT_ID,
                        true,
                        "HTTP Subject",
                        null,
                        "default",
                        "PUBLIC",
                        0,
                        List.of(),
                        "ORDINARY",
                        0,
                        List.of("role-http"),
                        List.of(),
                        List.of(),
                        Map.of())),
                List.<IdentityGroupRecord>of(),
                List.of(new IdentityRoleRecord(
                        "role-http",
                        true,
                        "HTTP Role",
                        null,
                        List.of(IdentityPermission.DIAGNOSTICS_READ, IdentityPermission.INDEX_WRITE))),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private IdentityRepositorySnapshot identitySnapshotForRepository(final String repositoryId, final long sequence) {
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                List.of(new IdentitySubjectRecord(
                        SUBJECT_ID,
                        true,
                        "HTTP Subject",
                        null,
                        "default",
                        "PUBLIC",
                        0,
                        List.of(),
                        "ORDINARY",
                        0,
                        List.of("role-http"),
                        List.of(),
                        List.of(),
                        Map.of())),
                List.<IdentityGroupRecord>of(),
                List.of(new IdentityRoleRecord(
                        "role-http",
                        true,
                        "HTTP Role",
                        null,
                        List.of(
                                IdentityPermission.SERVER_ADMIN,
                                IdentityPermission.SECURITY_ADMIN,
                                IdentityPermission.DIAGNOSTICS_READ,
                                IdentityPermission.INDEX_CREATE,
                                IdentityPermission.INDEX_MANAGE,
                                IdentityPermission.INDEX_READ,
                                IdentityPermission.INDEX_WRITE,
                                IdentityPermission.INDEX_DELETE,
                                IdentityPermission.INDEX_DELETE_BY_QUERY))),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static IdentitySubjectRecord localSubject(
            final String subjectId,
            final String contactValue,
            final List<String> roleIds) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                "Recovery Subject",
                null,
                "default",
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                roleIds,
                List.of(),
                List.of(),
                contactValue,
                Map.of());
    }

    private Response recoveryRequest(final TestServer server, final String username) throws IOException {
        return request(
                server,
                "POST",
                "/v1/auth/recovery:request",
                json("{\"username\":\"" + username + "\"}"),
                Map.of());
    }

    private static void assertGenericRecoveryAccepted(final Response response) {
        assertEquals(202, response.status, response.body);
        assertTrue(response.body.contains("\"status\":\"ACCEPTED\""), response.body);
        assertTrue(response.body.contains("\"requestId\""), response.body);
        assertTrue(response.body.contains("\"correlationId\""), response.body);
        assertNoRecoveryRequestLeakage(response.body);
        assertNoSetCookie(response);
    }

    private static void assertNoRecoveryRequestLeakage(final String body) {
        assertFalse(body.contains("subjectId"), body);
        assertFalse(body.contains("ordinary"), body);
        assertFalse(body.contains("admin"), body);
        assertFalse(body.contains("contact"), body);
        assertFalse(body.contains("example.test"), body);
        assertFalse(body.contains("recoverySecret"), body);
        assertFalse(body.contains("passwordRecoveryToken"), body);
        assertFalse(body.contains("totpRecoveryToken"), body);
        assertFalse(body.contains("totpProvisioningSecret"), body);
        assertFalse(body.contains("delivery"), body);
        assertFalse(body.contains("provider"), body);
        assertFalse(body.contains("LocalAccountRecovery"), body);
    }

    private static OperationalResult success(final OperationalAction action) {
        return new OperationalResult(
                action,
                OperationalStatus.SUCCESS,
                OperationalReason.OK,
                OperationalReadinessState.READY,
                "server",
                List.<OperationalComponentSummary>of(),
                List.of());
    }

    private static OperationalResult denied(final OperationalAction action) {
        return denied(action, "hidden");
    }

    private static OperationalResult denied(final OperationalAction action, final String targetId) {
        return new OperationalResult(
                action,
                OperationalStatus.DENIED,
                OperationalReason.AUTHORIZATION_DENIED,
                OperationalReadinessState.NOT_READY,
                targetId,
                List.<OperationalComponentSummary>of(),
                List.of());
    }

    private static SubjectSession nonServerAdminSession() {
        return new SubjectSession(
                "session-non-server-admin",
                SUBJECT_ID,
                "default",
                org.egothor.server.internal.identity.AuthenticationMethod.API_KEY,
                "api-key",
                CLOCK.instant(),
                null,
                "PUBLIC",
                0,
                List.of(),
                "ORDINARY",
                0,
                List.of(),
                List.of(),
                Set.of(IdentityPermission.SECURITY_ADMIN));
    }

    private static void assertSecurityMutationRouteDocumented(
            final String openApi,
            final String path,
            final String successStatus) {
        final String pathBlock = openApiPathBlock(openApi, path);
        final String operationBlock = openApiOperationBlock(pathBlock, "post");
        final String successBlock = openApiResponseBlock(operationBlock, successStatus);
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/SecurityMutationResponse\""),
                path + " must document SecurityMutationResponse for " + successStatus);
        assertTrue(operationBlock.contains("        \"404\":"), path + " must document hidden denial as 404");
        assertTrue(operationBlock.contains("        \"422\":"), path + " must document rejected or failed mutations as 422");
        assertFalse(operationBlock.contains("        \"403\":"), path + " must not document 403 when runtime hides denial as 404");
    }

    private static void assertSessionRoutesDocumented(final String openApi) {
        final String authSessionBlock = openApiOperationBlock(
                openApiPathBlock(openApi, "/v1/auth/session"),
                "post");
        final String authSessionSuccess = openApiResponseBlock(authSessionBlock, "200");
        assertTrue(
                authSessionSuccess.contains("$ref: \"#/components/schemas/SafeSession\""),
                "Authenticate-session route must document the legacy SafeSession response");
        assertFalse(
                authSessionSuccess.contains("$ref: \"#/components/schemas/SessionStatusResponse\""),
                "Authenticate-session route must not document SessionStatusResponse in this slice");

        final String currentSessionBlock = openApiOperationBlock(
                openApiPathBlock(openApi, "/v1/session/current"),
                "get");
        final String currentSessionSuccess = openApiResponseBlock(currentSessionBlock, "200");
        assertTrue(
                currentSessionSuccess.contains("$ref: \"#/components/schemas/SessionStatusResponse\""),
                "Current-session route must document SessionStatusResponse");
        assertFalse(
                currentSessionSuccess.contains("$ref: \"#/components/schemas/SafeSession\""),
                "Current-session route must not document the legacy SafeSession response");
        assertTrue(
                openApi.contains("SessionAdminCapabilities:"),
                "OpenAPI must document current-session administrator UX hints");
        assertTrue(
                openApi.contains("adminCapabilities:"),
                "SessionStatusResponse must expose the optional administrator capability object");
        assertTrue(openApi.contains("adminConsole:"), "Administrator capability schema must document adminConsole");
        assertTrue(
                openApi.contains("backend route authorization remains authoritative"),
                "Administrator capability schema must document hint-only authorization semantics");
        final String localLoginBlock = openApiOperationBlock(
                openApiPathBlock(openApi, "/v1/auth/local:login"),
                "post");
        final String localLoginSuccess = openApiResponseBlock(localLoginBlock, "200");
        assertTrue(
                localLoginBlock.contains("$ref: \"#/components/schemas/LocalLoginRequest\""),
                "Local login route must document LocalLoginRequest");
        assertTrue(
                localLoginSuccess.contains("$ref: \"#/components/schemas/AuthenticatedSessionStatusResponse\""),
                "Local login success must document the authenticated session response");
        assertTrue(
                localLoginSuccess.contains("Set-Cookie"),
                "Local login route must document Set-Cookie");
        assertTrue(localLoginBlock.contains("        \"400\":"), "Local login must document malformed requests");
        assertTrue(localLoginBlock.contains("        \"401\":"), "Local login must document generic authentication failure");
        final String logoutBlock = openApiOperationBlock(
                openApiPathBlock(openApi, "/v1/auth/session:logout"),
                "post");
        final String logoutSuccess = openApiResponseBlock(logoutBlock, "200");
        assertTrue(
                logoutSuccess.contains("$ref: \"#/components/schemas/LogoutResponse\""),
                "Logout route must document LogoutResponse");
        assertTrue(logoutSuccess.contains("Set-Cookie"), "Logout route must document clearing Set-Cookie");
        assertFalse(openApi.contains("revoked:"), "Logout response must not disclose live session revocation");
        assertTrue(openApi.contains("CookieSession"));
        assertTrue(openApi.contains("__Host-egothor_session"));
        assertTrue(openApi.contains("LocalLoginRequest"));
        assertTrue(openApi.contains("LogoutResponse"));
        assertTrue(openApi.contains("expiresAt"));
    }

    private static void assertSearchRouteDocumented(final String openApi) {
        final String searchBlock = openApiOperationBlock(
                openApiPathBlock(openApi, "/v1/indexes/{indexId}/search"),
                "post");
        final String successBlock = openApiResponseBlock(searchBlock, "200");
        assertTrue(
                searchBlock.contains("$ref: \"#/components/schemas/SearchRequest\""),
                "Search route must document SearchRequest");
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/SearchResponse\""),
                "Search route must document SearchResponse");
        assertTrue(searchBlock.contains("        \"400\":"), "Search route must document malformed request bodies as 400");
        assertTrue(searchBlock.contains("        \"422\":"), "Search route must document validation failures as 422");
        assertTrue(searchBlock.contains("        \"500\":"), "Search route must document retryable failures as 500");
        assertTrue(openApi.contains("SearchHit"));
        assertTrue(openApi.contains("SearchDisplayMetadata"));
        assertTrue(openApi.contains("SearchDisplayMetadataState"));
        assertTrue(openApi.contains("NOT_RETURNED"));
        assertTrue(openApi.contains("UNSAFE_URL_REJECTED"));
        assertTrue(openApi.contains("NOT_DISCLOSED"));
        assertTrue(openApi.contains("offset plus limit beyond the"));
        assertFalse(searchBlock.contains("searchAfter"));
    }

    private static void assertIndexLifecycleMutationRouteDocumented(
            final String openApi,
            final String path,
            final String successStatus) {
        final String operationBlock = openApiOperationBlock(openApiPathBlock(openApi, path), "post");
        final String successBlock = openApiResponseBlock(operationBlock, successStatus);
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/IndexLifecycleMutationResponse\""),
                path + " must document IndexLifecycleMutationResponse for " + successStatus);
        assertTrue(openApi.contains("IndexLifecycleMutationResponse"));
        assertTrue(openApi.contains("AUTOSTART_ENABLED"));
        assertTrue(openApi.contains("AUTOSTART_DISABLED"));
    }

    private static void assertDocumentMutationRouteDocumented(final String openApi) {
        final String operationBlock = openApiOperationBlock(
                openApiPathBlock(openApi, "/v1/indexes/{indexId}/documents:put"),
                "post");
        final String successBlock = openApiResponseBlock(operationBlock, "202");
        assertTrue(
                operationBlock.contains("$ref: \"#/components/schemas/DocumentPutRequest\""),
                "documents:put must document DocumentPutRequest");
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/DocumentMutationResponse\""),
                "documents:put must document DocumentMutationResponse");
        final String notFoundBlock = openApiResponseBlock(operationBlock, "404");
        assertTrue(
                notFoundBlock.contains("$ref: \"#/components/schemas/ErrorEnvelope\""),
                "documents:put must document hidden-denial error envelopes");
        assertTrue(
                notFoundBlock.contains("$ref: \"#/components/schemas/DocumentMutationResponse\""),
                "documents:put must document safe mutation rejection aggregates");
        assertTrue(operationBlock.contains("        \"400\":"), "documents:put must document malformed input");
        assertTrue(operationBlock.contains("        \"413\":"), "documents:put must document transport size limits");
        assertTrue(operationBlock.contains("        \"429\":"), "documents:put must document active writer limits");
        assertTrue(openApi.contains("anyOf:"));
        assertTrue(openApi.contains("$ref: \"#/components/schemas/DocumentMetadataInput\""));
        assertTrue(openApi.contains("a document with neither is rejected"));
        assertTrue(openApi.contains("DocumentPutField"));
    }

    private static void assertSourceDocumentRouteDocumented(final String openApi) {
        final String operationBlock = openApiOperationBlock(
                openApiPathBlock(openApi, "/v1/indexes/{indexId}/document-sources:stream"),
                "post");
        final String successBlock = openApiResponseBlock(operationBlock, "202");
        final String partialBlock = openApiResponseBlock(operationBlock, "207");
        assertTrue(
                operationBlock.contains("application/vnd.egothor.document-source-stream.v1"),
                "document-sources:stream must document the raw-source media type");
        assertTrue(
                operationBlock.contains("Content-Encoding gzip"),
                "document-sources:stream must document gzip support");
        assertTrue(
                operationBlock.contains("45 47 44 53 01 0A"),
                "document-sources:stream must document the stream magic and version");
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/DocumentSourceStreamResponse\""),
                "document-sources:stream must document DocumentSourceStreamResponse for 202");
        assertTrue(
                partialBlock.contains("$ref: \"#/components/schemas/DocumentSourceStreamResponse\""),
                "document-sources:stream must document DocumentSourceStreamResponse for 207");
        assertTrue(openApi.contains("DocumentSourceStreamResultRecord"));
        assertTrue(openApi.contains("PER_DOCUMENT"));
        assertTrue(openApi.contains("resultRecordsTruncated"));
        assertTrue(operationBlock.contains("        \"415\":"), "document-sources:stream must document media type failures");
    }

    private static void assertDeleteByQueryRouteDocumented(final String openApi) {
        final String operationBlock = openApiOperationBlock(
                openApiPathBlock(openApi, "/v1/indexes/{indexId}/delete-by-query"),
                "post");
        final String successBlock = openApiResponseBlock(operationBlock, "200");
        assertTrue(
                operationBlock.contains("$ref: \"#/components/schemas/DeleteByQueryRequest\""),
                "delete-by-query must document DeleteByQueryRequest");
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/DeleteByQueryResponse\""),
                "delete-by-query must document DeleteByQueryResponse");
        assertTrue(openApi.contains("termHashHigh"));
        assertFalse(operationBlock.contains("query:"));
    }

    private static void assertRecoveryRouteDocumented(
            final String openApi,
            final String path,
            final String successStatus,
            final String schema) {
        final String pathBlock = openApiPathBlock(openApi, path);
        final String operationBlock = openApiOperationBlock(pathBlock, "post");
        final String successBlock = openApiResponseBlock(operationBlock, successStatus);
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/" + schema + "\""),
                path + " must document " + schema + " for " + successStatus);
        assertTrue(operationBlock.contains("        \"422\":"), path + " must document rejected recovery requests as 422");
        assertFalse(operationBlock.contains("        \"403\":"), path + " must not document 403 hidden denial");
    }

    private static void assertExternalBindingMutationRouteDocumented(
            final String openApi,
            final String path,
            final String successStatus) {
        final String pathBlock = openApiPathBlock(openApi, path);
        final String operationBlock = openApiOperationBlock(pathBlock, "post");
        final String successBlock = openApiResponseBlock(operationBlock, successStatus);
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/ExternalBindingMutationResponse\""),
                path + " must document ExternalBindingMutationResponse for " + successStatus);
        assertTrue(operationBlock.contains("        \"404\":"), path + " must document hidden denial as 404");
        assertTrue(operationBlock.contains("        \"422\":"), path + " must document rejected external binding mutations as 422");
        assertFalse(operationBlock.contains("        \"403\":"), path + " must not document 403 when runtime hides denial as 404");
    }

    private static void assertExternalEnrollmentRouteDocumented(
            final String openApi,
            final String path,
            final String method,
            final String successStatus,
            final boolean mutation) {
        final String pathBlock = openApiPathBlock(openApi, path);
        final String operationBlock = openApiOperationBlock(pathBlock, method);
        final String successBlock = openApiResponseBlock(operationBlock, successStatus);
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/ExternalEnrollmentAdministrationResponse\""),
                path + " must document ExternalEnrollmentAdministrationResponse for " + successStatus);
        assertTrue(operationBlock.contains("        \"404\":"), path + " must document hidden denial as 404");
        if (mutation) {
            assertTrue(operationBlock.contains("        \"422\":"),
                    path + " must document rejected external enrollment operations as 422");
        }
        assertFalse(operationBlock.contains("        \"403\":"), path + " must not document 403 hidden denial");
    }

    private static void assertAuditEventRouteDocumented(final String openApi) {
        final String pathBlock = openApiPathBlock(openApi, "/v1/security/audit-events");
        final String operationBlock = openApiOperationBlock(pathBlock, "get");
        final String successBlock = openApiResponseBlock(operationBlock, "200");
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/AuditEventInventoryResponse\""),
                "Audit event route must document AuditEventInventoryResponse for 200");
        assertTrue(operationBlock.contains("name: offset"), "Audit event route must document offset paging");
        assertTrue(operationBlock.contains("        \"404\":"), "Audit event route must document hidden denial as 404");
        assertTrue(operationBlock.contains("        \"422\":"), "Audit event route must document rejected bounds as 422");
        assertFalse(operationBlock.contains("        \"403\":"), "Audit event route must not document 403 hidden denial");
    }

    private static void assertIndexSecurityRouteDocumented(final String openApi) {
        final String pathBlock = openApiPathBlock(openApi, "/v1/security/indexes");
        final String operationBlock = openApiOperationBlock(pathBlock, "get");
        final String successBlock = openApiResponseBlock(operationBlock, "200");
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/IndexSecurityInventoryResponse\""),
                "Index security route must document IndexSecurityInventoryResponse for 200");
        assertTrue(operationBlock.contains("        \"404\":"), "Index security route must document hidden denial as 404");
        assertFalse(operationBlock.contains("        \"403\":"), "Index security route must not document 403 hidden denial");
    }

    private static void assertKeyInventoryRouteDocumented(
            final String openApi,
            final String path,
            final String schema,
            final boolean hiddenDenial) {
        final String pathBlock = openApiPathBlock(openApi, path);
        final String operationBlock = openApiOperationBlock(pathBlock, "get");
        final String successBlock = openApiResponseBlock(operationBlock, "200");
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/" + schema + "\""),
                path + " must document " + schema + " for 200");
        if (hiddenDenial) {
            assertTrue(operationBlock.contains("        \"404\":"), path + " must document hidden denial as 404");
        }
        assertFalse(operationBlock.contains("        \"403\":"), path + " must not document 403 hidden denial");
    }

    private static void assertKeyMutationRouteDocumented(
            final String openApi,
            final String path,
            final String successStatus,
            final boolean hiddenDenial) {
        final String pathBlock = openApiPathBlock(openApi, path);
        final String operationBlock = openApiOperationBlock(pathBlock, "post");
        final String successBlock = openApiResponseBlock(operationBlock, successStatus);
        assertTrue(
                successBlock.contains("$ref: \"#/components/schemas/SecurityMutationResponse\""),
                path + " must document SecurityMutationResponse for " + successStatus);
        if (hiddenDenial) {
            assertTrue(operationBlock.contains("        \"404\":"), path + " must document hidden denial as 404");
        }
        assertTrue(operationBlock.contains("        \"422\":"), path + " must document rejected or unsupported mutations as 422");
        assertFalse(operationBlock.contains("        \"403\":"), path + " must not document 403 hidden denial");
    }

    private void assertSafeAuditLimitRejection(final Response response) {
        assertEquals(422, response.status, response.body);
        assertTrue(response.body.contains("AUDIT_READ_LIMIT_INVALID"));
        assertResponseOmitsRawAuditDetails(response);
    }

    private void assertSafeExternalEnrollmentLimitRejection(final Response response) {
        assertEquals(422, response.status, response.body);
        assertTrue(response.body.contains("EXTERNAL_ENROLLMENT_LIMIT_INVALID"));
        assertResponseOmitsRawAuditDetails(response);
    }

    private void assertSafeExternalEnrollmentRouteError(final Response response) {
        assertTrue(response.status >= 400 && response.status < 500, response.body);
        assertFalse(response.body.contains("alice@example.com"));
        assertFalse(response.body.contains("raw-claim"));
        assertFalse(response.body.contains("BEGIN CERTIFICATE"));
        assertFalse(response.body.contains("password"));
        assertFalse(response.body.contains("totp"));
        assertFalse(response.body.contains("api-verification-secret-material"));
        assertResponseOmitsRawAuditDetails(response);
    }

    private void assertResponseOmitsRawAuditDetails(final Response response) {
        assertFalse(response.body.contains("raw-jsonl"));
        assertFalse(response.body.contains("payload"));
        assertFalse(response.body.contains("rawPayload"));
        assertFalse(response.body.contains("document text"));
        assertFalse(response.body.contains("secret-document-key"));
        assertFalse(response.body.contains("metadata-secret"));
        assertFalse(response.body.contains("query secret"));
        assertFalse(response.body.contains("credential"));
        assertFalse(response.body.contains("api-verification-secret-material"));
        assertFalse(response.body.contains("Bearer "));
        assertFalse(response.body.contains("external-token"));
        assertFalse(response.body.contains("BEGIN CERTIFICATE"));
        assertFalse(response.body.contains("PRIVATE KEY"));
        assertFalse(response.body.contains(temporaryDirectory.toString()));
        assertFalse(response.body.contains(".jsonl"));
        assertFalse(response.body.contains("Exception"));
        assertFalse(response.body.contains("StackTrace"));
        assertFalse(response.body.contains("org.egothor"));
    }

    private void assertResponseOmitsRawKeyDetails(final Response response) {
        assertFalse(response.body.contains("memory:"));
        assertFalse(response.body.contains("zeroecho:"));
        assertFalse(response.body.contains("env:"));
        assertFalse(response.body.contains("file:"));
        assertFalse(response.body.contains("test-provider:"));
        assertFalse(response.body.contains("api-verification-secret-material"));
        assertFalse(response.body.contains("Bearer "));
        assertFalse(response.body.contains("BEGIN CERTIFICATE"));
        assertFalse(response.body.contains("PRIVATE KEY"));
        assertFalse(response.body.contains(temporaryDirectory.toString()));
        assertFalse(response.body.contains(".jsonl"));
        assertFalse(response.body.contains("Exception"));
        assertFalse(response.body.contains("StackTrace"));
        assertFalse(response.body.contains("org.egothor"));
    }

    private void assertNoRawDocumentIngestValues(final Response... responses) {
        for (final Response response : responses) {
            assertFalse(response.body.contains("doc-key-001"));
            assertFalse(response.body.contains("doc-key-002"));
            assertFalse(response.body.contains("doc-key-003"));
            assertFalse(response.body.contains("stream-key-001"));
            assertFalse(response.body.contains("stream-key-002"));
            assertFalse(response.body.contains("key only text"));
            assertFalse(response.body.contains("metadata only text"));
            assertFalse(response.body.contains("key metadata text"));
            assertFalse(response.body.contains("neither text"));
            assertFalse(response.body.contains("blank key text"));
            assertFalse(response.body.contains("blank key metadata text"));
            assertFalse(response.body.contains("bad metadata text"));
            assertFalse(response.body.contains("stream key text"));
            assertFalse(response.body.contains("stream metadata text"));
            assertFalse(response.body.contains("stream both text"));
            assertFalse(response.body.contains("stream neither text"));
            assertFalse(response.body.contains("metadata only payload"));
            assertFalse(response.body.contains("metadata with key"));
            assertFalse(response.body.contains("metadata-secret"));
            assertFalse(response.body.contains("stream metadata"));
            assertFalse(response.body.contains("stream both metadata"));
            assertFalse(response.body.contains("api-verification-secret-material"));
            assertFalse(response.body.contains("Bearer "));
            assertFalse(response.body.contains(temporaryDirectory.toString()));
            assertFalse(response.body.contains("Exception"));
            assertFalse(response.body.contains("StackTrace"));
            assertFalse(response.body.contains("org.egothor"));
        }
    }

    private void assertHiddenKeyAdministrationDenial(final Response response) {
        assertEquals(404, response.status, response.body);
        assertTrue(response.body.contains("SECURITY_ADMIN_REQUIRED"));
        assertFalse(response.body.contains("providerKind"));
        assertFalse(response.body.contains("generateSupported"));
        assertFalse(response.body.contains("TEST_IN_MEMORY"));
        assertFalse(response.body.contains("key-hidden"));
        assertFalse(response.body.contains(SUBJECT_ID));
        assertFalse(response.body.contains("KEY_IN_USE"));
        assertResponseOmitsRawKeyDetails(response);
    }

    private static Map<String, String> pipelineHeaders(final String permissions) {
        return Map.of(
                "X-Egothor-Subject",
                SUBJECT_ID,
                "X-Egothor-Permissions",
                permissions);
    }

    private static byte[] templateBindBody(final String templateId, final String descriptorFingerprint) {
        return json("{\"templateId\":\"" + templateId + "\",\"version\":1,"
                + "\"descriptorFingerprint\":\"" + descriptorFingerprint + "\"}");
    }

    private static void assertPipelineHidden(final Response response, final String... forbiddenValues) {
        assertEquals(404, response.status, response.body);
        for (final String value : forbiddenValues) {
            assertFalse(response.body.contains(value), response.body);
        }
        assertFalse(response.body.contains("descriptorFingerprint"));
        assertFalse(response.body.contains("componentIds"));
        assertFalse(response.body.contains("tokenizerComponentId"));
        assertFalse(response.body.contains("Secret"));
        assertFalse(response.body.contains("Exception"));
        assertFalse(response.body.contains("StackTrace"));
        assertFalse(response.body.contains("org.egothor"));
    }

    private static String descriptorWithForbiddenField(final String fieldName, final String value) {
        return "{\"analyzerName\":\"bad\",\"tokenizerComponentId\":\"plain-text\","
                + "\"" + fieldName + "\":\"" + value + "\"}";
    }

    private void assertUnsafeImportFilenameRejected(
            final Response response,
            final String unsafeValue,
            final int status) {
        assertEquals(status, response.status, response.body);
        if (status == 422) {
            assertTrue(response.body.contains("IMPORT_FILE_NAME_REJECTED"));
        } else {
            assertTrue(response.body.contains("MALFORMED_REQUEST"));
        }
        assertFalse(response.body.contains(unsafeValue));
        assertFalse(response.body.contains("key-http-unsafe"));
        assertFalse(response.body.contains("TEST_IN_MEMORY"));
        assertResponseOmitsRawKeyDetails(response);
    }

    private Response importKeyWithFilename(
            final TestServer server,
            final Map<String, String> headers,
            final String filename) throws IOException {
        return request(
                server,
                "POST",
                "/v1/security/keys:import",
                json("{\"filename\":\"" + filename + "\",\"ownerSubjectId\":\"" + SUBJECT_ID
                        + "\",\"keyReferenceId\":\"key-http-unsafe\","
                        + "\"providerKind\":\"TEST_IN_MEMORY\",\"algorithmId\":\"AES-256\"}"),
                headers);
    }

    private static void setOwnerOnlyDirectoryPermissions(final Path directory) throws IOException {
        if (Files.getFileAttributeView(directory, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            Files.setPosixFilePermissions(directory, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE));
        }
    }

    private static void setOwnerOnlyFilePermissions(final Path file) throws IOException {
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            Files.setPosixFilePermissions(file, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE));
        }
    }

    private static String openApiPathBlock(final String openApi, final String path) {
        final String pathMarker = "  " + path + ":";
        final int start = openApi.indexOf(pathMarker);
        assertTrue(start >= 0, "OpenAPI path missing: " + path);
        int end = openApi.indexOf("\n  /", start + pathMarker.length());
        if (end < 0) {
            end = openApi.indexOf("\ncomponents:", start + pathMarker.length());
        }
        assertTrue(end > start, "OpenAPI path block missing terminator: " + path);
        return openApi.substring(start, end);
    }

    private static void assertPublicRecoveryCompletionSchemasDoNotRequireSubjectId(final String openApi) {
        final String confirm = openApiSchemaBlock(openApi, "RecoveryConfirmRequest");
        assertTrue(confirm.contains("required: [username, recoverySecret]"), confirm);
        assertTrue(confirm.contains("username:"), confirm);
        assertFalse(confirm.contains("subjectId"), confirm);

        final String password = openApiSchemaBlock(openApi, "RecoveryPasswordCompleteRequest");
        assertTrue(password.contains("required: [passwordRecoveryToken, newPassword]"), password);
        assertTrue(password.contains("passwordRecoveryToken:"), password);
        assertFalse(password.contains("subjectId"), password);

        final String totp = openApiSchemaBlock(openApi, "RecoveryTotpCompleteRequest");
        assertTrue(totp.contains("required: [totpRecoveryToken]"), totp);
        assertTrue(totp.contains("totpRecoveryToken:"), totp);
        assertFalse(totp.contains("subjectId"), totp);
    }

    private static String openApiSchemaBlock(final String openApi, final String schemaName) {
        final String schemaMarker = "    " + schemaName + ":";
        final int start = openApi.indexOf(schemaMarker);
        assertTrue(start >= 0, "OpenAPI schema missing: " + schemaName);
        int end = openApi.indexOf("\n    ", start + schemaMarker.length());
        while (end > start && end + 5 < openApi.length() && openApi.charAt(end + 5) == ' ') {
            end = openApi.indexOf("\n    ", end + 5);
        }
        assertTrue(end > start, "OpenAPI schema block missing terminator: " + schemaName);
        return openApi.substring(start, end);
    }

    private static String openApiOperationBlock(final String pathBlock, final String method) {
        final String operationMarker = "\n    " + method + ":";
        final int start = pathBlock.indexOf(operationMarker);
        assertTrue(start >= 0, "OpenAPI operation missing: " + method);
        final int nextGet = pathBlock.indexOf("\n    get:", start + operationMarker.length());
        final int nextPost = pathBlock.indexOf("\n    post:", start + operationMarker.length());
        final int end = earliestPositive(nextGet, nextPost);
        if (end < 0) {
            return pathBlock.substring(start);
        }
        return pathBlock.substring(start, end);
    }

    private static int earliestPositive(final int first, final int second) {
        if (first < 0) {
            return second;
        }
        if (second < 0) {
            return first;
        }
        return Math.min(first, second);
    }

    private static String openApiResponseBlock(final String pathBlock, final String status) {
        final String responseMarker = "        \"" + status + "\":";
        final int start = pathBlock.indexOf(responseMarker);
        assertTrue(start >= 0, "OpenAPI response status missing: " + status);
        final int end = pathBlock.indexOf("\n        \"", start + responseMarker.length());
        if (end < 0) {
            return pathBlock.substring(start);
        }
        return pathBlock.substring(start, end);
    }

    private static String jsonStringValue(final String body, final String name) {
        final String marker = "\"" + name + "\":\"";
        final int start = body.indexOf(marker);
        assertTrue(start >= 0, "JSON field missing: " + name);
        final int valueStart = start + marker.length();
        final int end = body.indexOf('"', valueStart);
        assertTrue(end > valueStart, "JSON string field is empty: " + name);
        return body.substring(valueStart, end);
    }

    private Response request(
            final TestServer server,
            final String method,
            final String path,
            final byte[] body,
            final Map<String, String> headers) throws IOException {
        final HttpURLConnection connection = (HttpURLConnection) URI.create(
                "http://" + InetAddress.getLoopbackAddress().getHostAddress() + ':' + server.service.port() + path)
                .toURL()
                .openConnection();
        connection.setRequestMethod(method);
        for (final Map.Entry<String, String> header : headers.entrySet()) {
            connection.setRequestProperty(header.getKey(), header.getValue());
        }
        if (body != null) {
            connection.setDoOutput(true);
            if (!headers.containsKey("Content-Type")) {
                connection.setRequestProperty("Content-Type", "application/x-ndjson");
            }
            connection.setRequestProperty("Content-Length", Integer.toString(body.length));
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
        }
        final int status = connection.getResponseCode();
        final InputStream input = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        final String responseBody = input == null
                ? ""
                : new String(input.readAllBytes(), StandardCharsets.UTF_8);
        return new Response(status, responseBody, connection.getHeaderFields());
    }

    private Response request(
            final TestServer server,
            final String method,
            final String path,
            final byte[] body,
            final Map<String, String> headers,
            final boolean rawTransport) throws IOException {
        if (!rawTransport) {
            return request(server, method, path, body, headers);
        }
        return rawRequest(server, method, path, body, headers);
    }

    private Response rawRequest(
            final TestServer server,
            final String method,
            final String path,
            final byte[] body,
            final Map<String, String> headers) throws IOException {
        final byte[] payload = body == null ? new byte[0] : body;
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.service.port())) {
            final StringBuilder request = new StringBuilder(256);
            request.append(method).append(' ').append(path).append(" HTTP/1.1\r\nHost: ")
                    .append(InetAddress.getLoopbackAddress().getHostAddress())
                    .append(':')
                    .append(server.service.port())
                    .append("\r\n");
            for (final Map.Entry<String, String> header : headers.entrySet()) {
                request.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
            }
            if (body != null) {
                request.append("Content-Type: application/x-ndjson\r\n");
            }
            request.append("Content-Length: ").append(payload.length).append("\r\nConnection: close\r\n\r\n");
            final OutputStream output = socket.getOutputStream();
            output.write(request.toString().getBytes(StandardCharsets.US_ASCII));
            if (payload.length > 0) {
                output.write(payload);
            }
            output.flush();
            final byte[] responseBytes = socket.getInputStream().readAllBytes();
            return parseRawResponse(responseBytes);
        }
    }

    private static Response parseRawResponse(final byte[] responseBytes) {
        final String text = new String(responseBytes, StandardCharsets.ISO_8859_1);
        final int headerEnd = text.indexOf("\r\n\r\n");
        assertTrue(headerEnd > 0, "Raw HTTP response is missing header terminator.");
        final String headerText = text.substring(0, headerEnd);
        final String[] lines = headerText.split("\r\n");
        assertTrue(lines.length > 0, "Raw HTTP response is missing status line.");
        final String[] statusParts = lines[0].split(" ");
        assertTrue(statusParts.length >= 2, "Raw HTTP response has malformed status line.");
        final int status = Integer.parseInt(statusParts[1]);
        final Map<String, List<String>> headers = new ConcurrentHashMap<>();
        for (int index = 1; index < lines.length; index++) {
            final String line = lines[index];
            final int separator = line.indexOf(':');
            if (separator > 0) {
                final String name = line.substring(0, separator);
                final String value = line.substring(separator + 1).trim();
                addHeader(headers, name, value);
            }
        }
        final String responseBody = new String(
                Arrays.copyOfRange(responseBytes, headerEnd + 4, responseBytes.length),
                StandardCharsets.UTF_8);
        return new Response(status, responseBody, headers);
    }

    private static void addHeader(
            final Map<String, List<String>> headers,
            final String name,
            final String value) {
        final List<String> values = headers.get(name);
        if (values == null) {
            final ArrayList<String> newValues = new ArrayList<>(1);
            newValues.add(value);
            headers.put(name, newValues);
        } else {
            values.add(value);
        }
    }

    private Response login(
            final TestServer server,
            final String username,
            final String password,
            final String totpCode) throws IOException {
        return request(
                server,
                "POST",
                "/v1/auth/local:login",
                json("{\"username\":\"" + username + "\",\"password\":\"" + password
                        + "\",\"totpCode\":\"" + totpCode + "\"}"),
                Map.of());
    }

    private static String setCookie(final Response response) {
        List<String> cookies = response.headers().get("Set-Cookie");
        if (cookies == null) {
            for (final Map.Entry<String, List<String>> entry : response.headers().entrySet()) {
                if (entry.getKey() != null && "set-cookie".equalsIgnoreCase(entry.getKey())) {
                    cookies = entry.getValue();
                    break;
                }
            }
        }
        assertNotNull(cookies, "Set-Cookie header is missing.");
        assertFalse(cookies.isEmpty(), "Set-Cookie header is empty.");
        return cookies.getFirst();
    }

    private static void assertNoSetCookie(final Response response) {
        for (final String name : response.headers().keySet()) {
            assertFalse(name != null && "set-cookie".equalsIgnoreCase(name), "Set-Cookie header must be absent.");
        }
    }

    private static String cookieHeader(final String setCookie) {
        final int separator = setCookie.indexOf(';');
        return separator < 0 ? setCookie : setCookie.substring(0, separator);
    }

    private static String cookieToken(final String setCookie) {
        final String header = cookieHeader(setCookie);
        final int separator = header.indexOf('=');
        assertTrue(separator > 0, "Cookie header is missing a value.");
        return header.substring(separator + 1);
    }

    private static String jsonStringField(final String body, final String fieldName) {
        final String marker = "\"" + fieldName + "\":\"";
        final int start = body.indexOf(marker);
        assertTrue(start >= 0, "JSON body is missing field " + fieldName + ": " + body);
        final int valueStart = start + marker.length();
        final int valueEnd = body.indexOf('"', valueStart);
        assertTrue(valueEnd > valueStart, "JSON field is empty or unterminated: " + fieldName);
        return body.substring(valueStart, valueEnd);
    }

    private static List<Double> federatedScores(final Response response) {
        final ArrayList<Double> scores = new ArrayList<>();
        int searchFrom = 0;
        while (true) {
            final int start = response.body.indexOf("\"score\":", searchFrom);
            if (start < 0) {
                break;
            }
            final int valueStart = start + "\"score\":".length();
            final int valueEnd = response.body.indexOf(',', valueStart);
            assertTrue(valueEnd > valueStart, response.body);
            final String encoded = response.body.substring(valueStart, valueEnd);
            scores.add(Double.parseDouble(encoded.startsWith("\"")
                    ? encoded.substring(1, encoded.length() - 1) : encoded));
            searchFrom = valueEnd;
        }
        return List.copyOf(scores);
    }

    private static String normalizedHttpBody(final Response response) {
        String normalized = response.body.replace(jsonStringField(response.body, "requestId"), "<request>")
                .replace(jsonStringField(response.body, "correlationId"), "<correlation>");
        if (normalized.contains("\"pageToken\":")) {
            normalized = normalized.replace(jsonStringField(normalized, "pageToken"), "<token>");
        }
        return normalized;
    }

    record HiddenDataEvidence(
            String hiddenConfigFingerprint,
            String visibleBody,
            String deniedBody,
            String unknownBody) {
    }

    private static void assertNonDisclosingLogoutBody(final Response response, final String sessionToken) {
        assertEquals(200, response.status, response.body);
        assertTrue(response.body.contains("\"status\":\"LOGGED_OUT\""));
        assertTrue(response.body.contains("\"requestId\""));
        assertTrue(response.body.contains("\"correlationId\""));
        assertFalse(response.body.contains("revoked"));
        assertFalse(response.body.contains(BrowserSessionStore.COOKIE_NAME));
        assertFalse(response.body.contains(SUBJECT_ID));
        if (sessionToken != null && !sessionToken.isBlank()) {
            assertFalse(response.body.contains(sessionToken));
        }
    }

    private static String logoutBodyShape(final String body) {
        final String requestId = jsonStringValue(body, "requestId");
        final String correlationId = jsonStringValue(body, "correlationId");
        return body.replace(requestId, "<requestId>").replace(correlationId, "<correlationId>");
    }

    private static void assertGenericAuthenticationFailure(final Response response) {
        assertEquals(401, response.status, response.body);
        assertTrue(response.body.contains("AUTHENTICATION_FAILED"));
        assertFalse(response.body.contains("LOCAL_CREDENTIAL"));
        assertFalse(response.body.contains("SUBJECT"));
        assertFalse(response.headers.containsKey("Set-Cookie"));
    }

    private static String totpCode(final byte[] seed, final Instant instant) {
        try {
            final long counter = instant.getEpochSecond() / 30L;
            final byte[] counterBytes = new byte[8];
            for (int index = 7; index >= 0; index--) {
                counterBytes[index] = (byte) ((counter >>> ((7 - index) * 8)) & 0xff);
            }
            final Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(seed, "HmacSHA1"));
            final byte[] hash = mac.doFinal(counterBytes);
            final int offset = hash[hash.length - 1] & 0x0f;
            final int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            final int code = binary % 1_000_000;
            final String digits = Integer.toString(code);
            return "0".repeat(6 - digits.length()) + digits;
        } catch (final java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("Test TOTP generation failed.", exception);
        }
    }

    private static Map<String, String> authHeaders() {
        return authHeaders("unused", "unused");
    }

    private static Map<String, String> authHeaders(final String extraName, final String extraValue) {
        final java.util.LinkedHashMap<String, String> headers = new java.util.LinkedHashMap<>();
        headers.put("X-Egothor-Subject", SUBJECT_ID);
        headers.put("X-Egothor-Permissions", "DIAGNOSTICS_READ,INDEX_WRITE");
        if (!"unused".equals(extraName)) {
            headers.put(extraName, extraValue);
        }
        return headers;
    }

    private static Map<String, String> authHeaders(
            final String firstName,
            final String firstValue,
            final String secondName,
            final String secondValue) {
        final java.util.LinkedHashMap<String, String> headers = new java.util.LinkedHashMap<>(authHeaders(firstName, firstValue));
        headers.put(secondName, secondValue);
        return headers;
    }

    private static Map<String, String> bearerHeadersWithContentType(final String token) {
        final LinkedHashMap<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + token);
        headers.put("Content-Type", HttpSourceStreamFormat.MEDIA_TYPE);
        return headers;
    }

    private static Headers trustedProxyHeaders(final String verified, final String fingerprint) {
        final Headers headers = new Headers();
        if (verified != null) {
            headers.set(EgothorTrustedProxyConfiguration.HEADER_CERT_VERIFIED, verified);
        }
        if (fingerprint != null) {
            headers.set(EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256, fingerprint);
        }
        return headers;
    }

    private static Headers oidcProxyHeaders(final String providerId, final String externalSubject) {
        final Headers headers = new Headers();
        headers.set(
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_EVIDENCE_VERIFIED,
                EgothorTrustedProxyConfiguration.VERIFIED_SUCCESS);
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_PROVIDER_ID, providerId);
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_SUBJECT_ID, externalSubject);
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_ISSUER, "https://issuer.example.test");
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_AUDIENCE, "egothor-server");
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_CLAIMS_DIGEST, "d".repeat(64));
        return headers;
    }

    private static Map<String, String> samlSidecarHeaderMap(final String externalSubject) {
        return Map.of(
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_EVIDENCE_VERIFIED,
                EgothorTrustedProxyConfiguration.VERIFIED_SUCCESS,
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_PROVIDER_ID,
                "saml",
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_SUBJECT_ID,
                externalSubject,
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_ISSUER,
                "https://idp.example.test/saml",
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_AUDIENCE,
                "egothor-saml-sp",
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_CLAIMS_DIGEST,
                "d".repeat(64));
    }

    private static Headers samlSidecarHeaders(final String externalSubject) {
        final Headers headers = new Headers();
        headers.set(
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_EVIDENCE_VERIFIED,
                EgothorTrustedProxyConfiguration.VERIFIED_SUCCESS);
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_PROVIDER_ID, "saml");
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_SUBJECT_ID, externalSubject);
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_ISSUER, "https://idp.example.test/saml");
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_AUDIENCE, "egothor-saml-sp");
        headers.set(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_CLAIMS_DIGEST, "d".repeat(64));
        return headers;
    }

    private String oidcCapabilitiesForProvider(
            final String directoryName,
            final boolean enabled,
            final String providerKindId,
            final String evidenceSchemaId,
            final List<String> supportedEvidenceTypes) {
        final Path root = temporaryDirectory.resolve(directoryName);
        final FileIdentityRepository repository = new FileIdentityRepository(root);
        final IdentityRepositorySnapshot initialized = repository.initializeIfAbsent();
        repository.store(identitySnapshotForRepository(initialized.repositoryId(), initialized.sequence()));
        TrustedProxyAuthenticationTestSupport.installExternalProvider(
                repository,
                "microsoft-entra",
                enabled,
                providerKindId,
                evidenceSchemaId,
                supportedEvidenceTypes);
        return HttpAuthCapabilities.fromConfiguration(configuration()).json(
                new HttpRequestIdentity("request-capability", "correlation-capability"),
                repository.load());
    }

    private String samlCapabilitiesForProvider(
            final String directoryName,
            final boolean enabled,
            final String providerKindId,
            final String evidenceSchemaId,
            final List<String> supportedEvidenceTypes) {
        final Path root = temporaryDirectory.resolve(directoryName);
        final FileIdentityRepository repository = new FileIdentityRepository(root);
        final IdentityRepositorySnapshot initialized = repository.initializeIfAbsent();
        repository.store(identitySnapshotForRepository(initialized.repositoryId(), initialized.sequence()));
        TrustedProxyAuthenticationTestSupport.installExternalProvider(
                repository,
                "saml",
                enabled,
                providerKindId,
                evidenceSchemaId,
                supportedEvidenceTypes);
        return HttpAuthCapabilities.fromConfiguration(configuration()).json(
                new HttpRequestIdentity("request-saml-capability", "correlation-saml-capability"),
                repository.load());
    }

    private static String nginxLocationBlock(final String config, final String location) {
        final String marker = "location = " + location + " {";
        final int start = config.indexOf(marker);
        assertTrue(start >= 0, "Missing NGINX location " + location);
        final int end = config.indexOf("\n    }\n", start);
        assertTrue(end > start, "Malformed NGINX location " + location);
        return config.substring(start, end);
    }

    private static String nginxPrefixLocationBlock(final String config, final String location) {
        final String marker = "location " + location + " {";
        final int start = config.indexOf(marker);
        assertTrue(start >= 0, "Missing NGINX location " + location);
        final int end = config.indexOf("\n    }\n", start);
        assertTrue(end > start, "Malformed NGINX location " + location);
        return config.substring(start, end);
    }

    private static void assertOauth2ProxyPrefixPreserved(
            final String nginxLocationBlock,
            final String oauth2ProxyConfigurationFileName,
            final String expectedPrefix,
            final String upstreamName) throws IOException {
        final String oauth2ProxyConfig = Files.readString(
                repositoryRelativePath(
                        "packaging/reverse-proxy/nginx/oauth2-proxy/" + oauth2ProxyConfigurationFileName),
                StandardCharsets.UTF_8);
        assertTrue(oauth2ProxyConfig.contains("proxy_prefix = \"" + expectedPrefix + "\""),
                "oauth2-proxy prefix must match the NGINX provider location.");
        assertTrue(nginxLocationBlock.contains("proxy_pass http://" + upstreamName + ":4180;"),
                "NGINX must preserve the provider prefix expected by oauth2-proxy.");
        assertFalse(nginxLocationBlock.contains("proxy_pass http://" + upstreamName + ":4180/;"),
                "NGINX must not strip the provider prefix when oauth2-proxy declares proxy_prefix.");
    }

    private static void assertEvidenceHeadersStrippedBeforeSet(final String locationBlock) {
        final String header = "proxy_set_header X-Egothor-External-Evidence-Verified";
        final int strip = locationBlock.indexOf(header + " \"\";");
        final int set = locationBlock.indexOf(header + " SUCCESS;");
        assertTrue(strip >= 0, "Missing evidence header strip in location block.");
        assertTrue(set > strip, "Trusted evidence header must be set only after stripping client input.");
    }

    private static void assertEvidenceHeadersStripped(final String locationBlock) {
        final String header = "proxy_set_header X-Egothor-External-Evidence-Verified";
        assertTrue(locationBlock.contains(header + " \"\";"), "Missing evidence header strip in location block.");
    }

    private static void assertSourceMetadata(
            final Response response,
            final String url,
            final String title,
            final String source,
            final String contentType) {
        assertSourceMetadataWithDescription(response, url, title, title, source, contentType);
    }

    private static void assertSourceMetadataWithDescription(
            final Response response,
            final String url,
            final String title,
            final String description,
            final String source,
            final String contentType) {
        assertEquals(200, response.status, response.body);
        assertTrue(response.body.contains("\"returnedCount\":1"), response.body);
        assertTrue(response.body.contains("\"displayMetadata\":{\"state\":\"AVAILABLE\""), response.body);
        assertTrue(response.body.contains("\"profile\":\"egothor.search-result.v2\""), response.body);
        assertTrue(response.body.contains("\"url\":\"" + url + "\""), response.body);
        assertTrue(response.body.contains("\"title\":\"" + title + "\""), response.body);
        assertTrue(response.body.contains("\"description\":\"" + description + "\""), response.body);
        assertTrue(response.body.contains("\"source\":\"" + source + "\""), response.body);
        assertTrue(response.body.contains("\"contentType\":\"" + contentType + "\""), response.body);
        assertFalse(response.body.contains("sourceDescriptor"));
        assertFalse(response.body.contains("seedMetadata"));
    }

    private static Path repositoryRelativePath(final String relativePath) {
        final Path rootCandidate = Path.of(relativePath);
        if (Files.exists(rootCandidate)) {
            return rootCandidate;
        }
        return Path.of("..").resolve(relativePath);
    }

    private static HttpTransportAuthenticator.AuthenticationOutcome authenticateTrusted(
            final HttpTransportAuthenticator authenticator,
            final Headers headers) {
        return authenticator.authenticate(
                new FakeExchange(headers, InetAddress.getLoopbackAddress()),
                new HttpRequestIdentity("request-3", "none"));
    }

    private static TermHash alphaTermHash() {
        final byte[] bytes = "alpha".getBytes(StandardCharsets.UTF_8);
        return new Fnv1aTermHashFunction().hash(standardAnalyzerId(), bytes, 0, bytes.length);
    }

    private static AnalyzerId standardAnalyzerId() {
        return PipelineDescriptor.create(
                "Plain text",
                "plain-text",
                List.of(),
                List.of("lowercase"),
                List.of(),
                "und",
                "LOWERCASE",
                "NONE",
                "",
                "",
                "",
                Map.of())
                .analyzerProfileDescriptor()
                .analyzerId();
    }

    private static String pipelineDescriptorJson(final String analyzerName, final boolean lowercase) {
        final String filters = lowercase ? "\"lowercase\"" : "";
        final String caseFolding = lowercase ? "LOWERCASE" : "NONE";
        return "{\"analyzerName\":\"" + analyzerName + "\","
                + "\"tokenizerComponentId\":\"plain-text\","
                + "\"charFilterComponentIds\":[],"
                + "\"tokenFilterComponentIds\":[" + filters + "],"
                + "\"normalizerComponentIds\":[],"
                + "\"languageTag\":\"und\","
                + "\"caseFolding\":\"" + caseFolding + "\","
                + "\"stemming\":\"NONE\","
                + "\"stopwordsRef\":\"\","
                + "\"synonymsRef\":\"\","
                + "\"charMapRef\":\"\","
                + "\"componentOptions\":{}}";
    }

    private static byte[] json(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String externalEnrollmentPolicyJson(final String policyId, final int pendingTtlMinutes) {
        return "{\"policyId\":\"" + policyId + "\","
                + "\"enabled\":true,\"mode\":\"PENDING_APPROVAL\",\"providerId\":\"trusted-proxy-mtls\","
                + "\"providerKindId\":\"trusted-proxy-mtls\",\"evidenceKindId\":\"MTLS_CLIENT_CERTIFICATE\","
                + "\"evidenceSchemaId\":\"egothor-trusted-proxy-mtls-v1\","
                + "\"audience\":\"egothor-server\",\"verificationComponentId\":\"trusted-reverse-proxy\","
                + "\"matchMode\":\"ANY\",\"claimNames\":[],\"defaultSecurityDomainId\":\"default\","
                + "\"defaultClearanceLabel\":\"PUBLIC\",\"defaultClearanceRank\":0,"
                + "\"defaultIntegrityLabel\":\"LOW\",\"defaultIntegrityRank\":0,"
                + "\"defaultCompartments\":[],\"defaultGroupIds\":[],\"defaultRoleIds\":[],"
                + "\"pendingTtlMinutes\":" + pendingTtlMinutes + "}";
    }

    private static String jsonStringArray(final String prefix, final int count) {
        final StringBuilder builder = new StringBuilder(count * 16 + 2);
        builder.append('[');
        for (int index = 0; index < count; index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append('"').append(prefix).append('-').append(index).append('"');
        }
        builder.append(']');
        return builder.toString();
    }

    private static byte[] gzip(final String text) throws IOException {
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(buffer)) {
            gzip.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return buffer.toByteArray();
    }

    private static byte[] gzip(final byte[] bytes) throws IOException {
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(buffer)) {
            gzip.write(bytes);
        }
        return buffer.toByteArray();
    }

    private static String sourceDescriptor(
            final String clientRecordId,
            final String sourceUrl,
            final String contentType,
            final int contentLength) {
        return "{\"clientRecordId\":\"" + clientRecordId + "\""
                + ",\"documentKey\":\"" + sourceUrl + "\""
                + ",\"documentKeyStrategy\":\"CANONICAL_PUBLIC_URL_UTF8_V1\""
                + ",\"sourceUrl\":\"" + sourceUrl + "\""
                + ",\"contentType\":\"" + contentType + "\""
                + ",\"contentLength\":" + contentLength
                + ",\"lastModified\":\"2026-06-07T12:00:00Z\""
                + ",\"seedMetadata\":{\"source\":\"test\"}}";
    }

    private static byte[] odtSource(final String text) throws IOException {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("mimetype"));
            zip.write("application/vnd.oasis.opendocument.text".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("content.xml"));
            zip.write(("<office:document-content"
                    + " xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
                    + " xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\">"
                    + "<office:body><office:text><text:p>"
                    + text
                    + "</text:p></office:text></office:body></office:document-content>")
                    .getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return output.toByteArray();
    }

    private static byte[] sourceStream(final Object... descriptorPayloadPairs) throws IOException {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(new byte[] {'E', 'G', 'D', 'S', 1, '\n'});
        for (int index = 0; index < descriptorPayloadPairs.length; index += 2) {
            final byte[] descriptor = ((String) descriptorPayloadPairs[index]).getBytes(StandardCharsets.UTF_8);
            final byte[] payload = (byte[]) descriptorPayloadPairs[index + 1];
            final ByteBuffer header = ByteBuffer.allocate(Integer.BYTES + Long.BYTES).order(ByteOrder.BIG_ENDIAN);
            header.putInt(descriptor.length);
            header.putLong(payload.length);
            output.write(header.array());
            output.write(descriptor);
            output.write(payload);
        }
        return output.toByteArray();
    }

    private record TestServer(
            HttpTransportService service,
            HttpIndexOperationGate gate,
            HttpConcurrencyLimiter limiter,
            ActiveRequestRegistry activeRequests) {
    }

    private record Response(int status, String body, Map<String, List<String>> headers) {
    }

    private static final class MutableClock extends Clock {

        private volatile Instant instant;

        MutableClock(final Instant instant) {
            this.instant = instant;
        }

        void set(final Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(final ZoneId zone) {
            if (!ZoneOffset.UTC.equals(zone)) {
                return Clock.fixed(instant, zone);
            }
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private record ConcreteHttpFixture(
            java.nio.file.Path serverRoot,
            FileIdentityRepository identity,
            org.egothor.server.internal.document.DocumentMutationService documentMutationService,
            org.egothor.server.internal.governance.DeleteByQueryGovernanceService governanceService,
            org.egothor.server.internal.search.ServerSearchService searchService,
            AtomicReference<Runnable> searchRefreshHook,
            List<FederatedSearchCoordinator> coordinators,
            CopyOnWriteArrayList<ServerSearchAuditEvent> metaSearchAudit,
            AtomicBoolean metaPostcommitFailure,
            HttpApplicationFacade applicationFacade,
            HttpOperationalFacade operationalFacade,
            IndexOwnerAdministrationService ownerAdministrationService,
            CopyOnWriteArrayList<SecurityAdministrationAuditEvent> recoveryAuditEvents,
            RecoveryDeliveryState recoveryDeliveryState) implements AutoCloseable {

        @Override
        public void close() {
            for (final FederatedSearchCoordinator coordinator : coordinators) {
                coordinator.close();
            }
            ownerAdministrationService.close();
        }
    }

    private record ProductionAuthFixture(
            TransportAuthenticationFacade authentication,
            String token) {
    }

    private record LocalLoginFixture(
            FileIdentityRepository repository,
            String credentialId,
            byte[] totpSeed,
            CopyOnWriteArrayList<SecurityAdministrationAuditEvent> auditEvents,
            EgothorServerConfiguration configuration,
            BrowserSessionStore browserSessions,
            HttpTransportAuthenticator authenticator) {

        TestServer start(final HttpTransportServiceTest owner) {
            return owner.startServer(
                    new FakeOperationalFacade(),
                    new FakeApplicationFacade(),
                    new RecordingWriter(),
                    HttpTransportLimits.defaults(),
                    configuration,
                    authenticator,
                    browserSessions,
                    repository::load);
        }
    }

    private static final class DeterministicSecureRandom extends SecureRandom {

        private static final long serialVersionUID = 1L;

        private int next;

        @Override
        public void nextBytes(final byte[] bytes) {
            for (int index = 0; index < bytes.length; index++) {
                bytes[index] = (byte) (next & 0xff);
                next++;
            }
        }
    }

    private static final class RecordingRecoveryDeliveryProvider implements RecoveryDeliveryProvider {

        private final CopyOnWriteArrayList<RecoveryDeliveryRequest> requests = new CopyOnWriteArrayList<>();
        private final boolean enabled;

        RecordingRecoveryDeliveryProvider(final boolean enabled) {
            this.enabled = enabled;
        }

        @Override
        public RecoveryDeliveryState state() {
            return enabled ? RecoveryDeliveryState.ENABLED : RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY;
        }

        @Override
        public RecoveryDeliveryResult deliver(final RecoveryDeliveryRequest request) {
            requests.add(request);
            return RecoveryDeliveryResult.deliveredResult();
        }
    }

    private static final class FakeExchange extends HttpExchange {

        private final Headers requestHeaders;
        private final InetSocketAddress remoteAddress;
        private final String method;

        FakeExchange(final Headers requestHeaders, final InetAddress remoteAddress) {
            this(requestHeaders, remoteAddress, "GET");
        }

        FakeExchange(final Headers requestHeaders, final InetAddress remoteAddress, final String method) {
            this.requestHeaders = requestHeaders;
            this.remoteAddress = new InetSocketAddress(remoteAddress, 44_443);
            this.method = method;
        }

        @Override
        public Headers getRequestHeaders() {
            return requestHeaders;
        }

        @Override
        public Headers getResponseHeaders() {
            return new Headers();
        }

        @Override
        public URI getRequestURI() {
            return URI.create("/v1/session/current");
        }

        @Override
        public String getRequestMethod() {
            return method;
        }

        @Override
        public com.sun.net.httpserver.HttpContext getHttpContext() {
            return null;
        }

        @Override
        public void close() {
            // No external resource ownership.
        }

        @Override
        public InputStream getRequestBody() {
            return InputStream.nullInputStream();
        }

        @Override
        public OutputStream getResponseBody() {
            return OutputStream.nullOutputStream();
        }

        @Override
        public void sendResponseHeaders(final int statusCode, final long responseLength) {
            // Not used by authenticator tests.
        }

        @Override
        public InetSocketAddress getRemoteAddress() {
            return remoteAddress;
        }

        @Override
        public int getResponseCode() {
            return 0;
        }

        @Override
        public InetSocketAddress getLocalAddress() {
            return new InetSocketAddress(InetAddress.getLoopbackAddress(), 8080);
        }

        @Override
        public String getProtocol() {
            return "HTTP/1.1";
        }

        @Override
        public Object getAttribute(final String name) {
            return null;
        }

        @Override
        public void setAttribute(final String name, final Object value) {
            // Not used by authenticator tests.
        }

        @Override
        public void setStreams(final InputStream input, final OutputStream output) {
            // Not used by authenticator tests.
        }

        @Override
        public HttpPrincipal getPrincipal() {
            return null;
        }
    }

    private static final class FakeOperationalFacade implements HttpOperationalFacade {

        private final AtomicInteger fsckCalls = new AtomicInteger();
        private final AtomicReference<OperationalReason> activeRequestCancellationReason = new AtomicReference<>();
        private OperationalResult readinessResult = success(OperationalAction.READINESS_READ);
        private OperationalResult serverDiagnosticsResult = success(OperationalAction.SERVER_DIAGNOSTICS_READ);
        private OperationalResult indexDiagnosticsResult = success(OperationalAction.INDEX_DIAGNOSTICS_READ);

        @Override
        public OperationalResult liveness(final org.egothor.server.internal.identity.SubjectSession session) {
            return success(OperationalAction.LIVENESS_READ);
        }

        @Override
        public OperationalResult readiness(
                final org.egothor.server.internal.identity.SubjectSession session,
                final boolean detailed) {
            return readinessResult;
        }

        @Override
        public OperationalResult serverDiagnostics(final org.egothor.server.internal.identity.SubjectSession session) {
            return serverDiagnosticsResult;
        }

        @Override
        public OperationalResult indexDiagnostics(
                final org.egothor.server.internal.identity.SubjectSession session,
                final String indexId) {
            return indexDiagnosticsResult;
        }

        @Override
        public OperationalResult fsck(
                final org.egothor.server.internal.identity.SubjectSession session,
                final String indexId) {
            fsckCalls.incrementAndGet();
            return success(OperationalAction.FSCK_REQUEST);
        }

        @Override
        public OperationalResult deleteIndex(
                final org.egothor.server.internal.identity.SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final String indexId) {
            return success(OperationalAction.INDEX_DELETE);
        }

        @Override
        public OperationalResult activeRequestCancellation(
                final org.egothor.server.internal.identity.SubjectSession session,
                final String requestId,
                final OperationalReason reason) {
            activeRequestCancellationReason.set(reason);
            return new OperationalResult(
                    OperationalAction.ACTIVE_REQUEST_CANCEL,
                    reason == OperationalReason.OK ? OperationalStatus.SUCCESS : OperationalStatus.UNSUPPORTED,
                    reason,
                    reason == OperationalReason.OK ? OperationalReadinessState.READY : OperationalReadinessState.DEGRADED,
                    requestId,
                    List.<OperationalComponentSummary>of(),
                    List.of());
        }
    }

    private static final class RecordingWriter implements HttpStreamingDocumentWriter {

        private final AtomicInteger count = new AtomicInteger();

        @Override
        public DocumentMutationResult write(
                final String indexId,
                final HttpStreamingDocument document,
                final DocumentMutationContext context) {
            count.incrementAndGet();
            return new DocumentMutationResult(
                    DocumentMutationStatus.ACCEPTED,
                    null,
                    1L,
                    0L,
                    1L,
                    0L,
                    0L,
                    List.of());
        }
    }

    private static final class RecordingSourceWriter implements HttpSourceDocumentWriter {

        private final AtomicInteger count = new AtomicInteger();
        private final CopyOnWriteArrayList<String> clientRecordIds = new CopyOnWriteArrayList<>();

        @Override
        public HttpSourceWriteResult write(
                final String indexId,
                final HttpSourceStreamDocument document,
                final DocumentMutationContext context) {
            count.incrementAndGet();
            clientRecordIds.add(document.descriptor().clientRecordId());
            return HttpSourceWriteResult.accepted("EXTRACTED", document.descriptor().contentLength());
        }
    }

    private static final class FakeApplicationFacade implements HttpApplicationFacade {

        private final AtomicInteger calls = new AtomicInteger();
        private final CopyOnWriteArrayList<Integer> auditEventLimits = new CopyOnWriteArrayList<>();
        private final CopyOnWriteArrayList<Integer> auditEventOffsets = new CopyOnWriteArrayList<>();
        private final CopyOnWriteArrayList<Integer> externalEnrollmentPolicyLimits = new CopyOnWriteArrayList<>();
        private final CopyOnWriteArrayList<Integer> externalEnrollmentLimits = new CopyOnWriteArrayList<>();
        private final CountDownLatch enteredCurrentSession = new CountDownLatch(1);
        private final CountDownLatch releaseCurrentSession = new CountDownLatch(1);
        private boolean holdCurrentSession;

        @Override
        public HttpTransportResponse currentSession(
                final SubjectSession session,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            if (holdCurrentSession) {
                enteredCurrentSession.countDown();
                awaitRelease();
                return HttpTransportResponse.json(200, authenticatedSessionJson(session));
            }
            return HttpTransportResponse.json(200, authenticatedSessionJson(session));
        }

        @Override
        public HttpTransportResponse authenticatedTransportSession(
                final SubjectSession session,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, legacyTransportSessionJson(identity, session));
        }

        @Override
        public HttpTransportResponse anonymousCurrentSession(final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"state\":\"ANONYMOUS\"}");
        }

        private static String authenticatedSessionJson(final SubjectSession session) {
            final String expiresAt = session.expiresAt() == null
                    ? ""
                    : ",\"expiresAt\":" + HttpTransportJson.quote(session.expiresAt().toString());
            return "{\"state\":\"AUTHENTICATED\",\"subject\":{\"subjectId\":\"" + session.subjectId()
                    + "\"},\"authenticationMethodFamily\":\"" + session.authenticationMethod().name()
                    + "\"" + expiresAt + "}";
        }

        private static String legacyTransportSessionJson(
                final HttpRequestIdentity identity,
                final SubjectSession session) {
            return "{\"subjectId\":\"" + session.subjectId()
                    + "\",\"requestId\":\"" + identity.requestId()
                    + "\"}";
        }

        @SuppressWarnings("PMD.DoNotUseThreads")
        private void awaitRelease() {
            try {
                releaseCurrentSession.await();
            } catch (final InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public HttpTransportResponse listIndexes(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"indexes\":[]}");
        }

        @Override
        public HttpTransportResponse anonymousIndexList(final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"indexes\":[]}");
        }

        @Override
        public HttpTransportResponse createIndex(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"CREATED\"}");
        }

        @Override
        public HttpTransportResponse openIndex(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String indexId) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"OPEN\"}");
        }

        @Override
        public HttpTransportResponse closeIndex(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String indexId) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"CLOSED\"}");
        }

        @Override
        public HttpTransportResponse configureAutoStart(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String indexId,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"AUTOSTART_CONFIGURED\"}");
        }

        @Override
        public HttpTransportResponse putDocument(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String indexId,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(202, "{\"status\":\"ACCEPTED\"}");
        }

        @Override
        public HttpTransportResponse indexDocumentsFromSource(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String indexId,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(207, "{\"status\":\"COMPLETED\"}");
        }

        @Override
        public HttpTransportResponse search(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String indexId,
                final String body,
                final HttpTransportLimits limits) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"hits\":[]}");
        }

        @Override
        public HttpTransportResponse deleteByQuery(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String indexId,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"MUTATED\"}");
        }

        @Override
        public HttpTransportResponse createSubject(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse listSubjects(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"subjects\":[]}");
        }

        @Override
        public HttpTransportResponse disableSubject(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateSubjectSecurity(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateSubjectContact(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse issueSubjectRecovery(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse invalidateSubjectRecovery(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse subjectRecoveryState(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String subjectId) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse requestRecovery(final HttpRequestIdentity identity, final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(202, "{\"status\":\"ACCEPTED\"}");
        }

        @Override
        public HttpTransportResponse confirmRecovery(final HttpRequestIdentity identity, final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"CONFIRMED\"}");
        }

        @Override
        public HttpTransportResponse completeRecoveryPassword(final HttpRequestIdentity identity, final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"PASSWORD_RESET\"}");
        }

        @Override
        public HttpTransportResponse completeRecoveryTotp(final HttpRequestIdentity identity, final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"TOTP_REBOUND\"}");
        }

        @Override
        public HttpTransportResponse updateSessionAssurancePolicy(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse createGroup(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse listGroups(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"groups\":[]}");
        }

        @Override
        public HttpTransportResponse disableGroup(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse addSubjectToGroup(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse removeSubjectFromGroup(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse createRole(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse listRoles(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"roles\":[]}");
        }

        @Override
        public HttpTransportResponse disableRole(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateRolePermissions(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse assignRole(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse revokeRole(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse permissionCatalog(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"permissions\":[]}");
        }

        @Override
        public HttpTransportResponse listExternalBindings(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"bindings\":[]}");
        }

        @Override
        public HttpTransportResponse createExternalBinding(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateExternalBinding(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse disableExternalBinding(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse listExternalEnrollmentPolicies(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final int limit) {
            calls.incrementAndGet();
            externalEnrollmentPolicyLimits.add(Integer.valueOf(limit));
            return HttpTransportResponse.json(200, "{\"policies\":[]}");
        }

        @Override
        public HttpTransportResponse createExternalEnrollmentPolicy(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateExternalEnrollmentPolicy(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse disableExternalEnrollmentPolicy(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse listExternalEnrollments(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final int limit) {
            calls.incrementAndGet();
            externalEnrollmentLimits.add(Integer.valueOf(limit));
            return HttpTransportResponse.json(200, "{\"enrollments\":[]}");
        }

        @Override
        public HttpTransportResponse approveExternalEnrollment(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse rejectExternalEnrollment(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse expireExternalEnrollment(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse simulateExternalEnrollment(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"simulation\":{\"decision\":\"DENY\"}}");
        }

        @Override
        public HttpTransportResponse auditEvents(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final int limit,
                final int offset) {
            calls.incrementAndGet();
            auditEventLimits.add(Integer.valueOf(limit));
            auditEventOffsets.add(Integer.valueOf(offset));
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\",\"chainValid\":true,"
                    + "\"chainDiagnostic\":\"CHAIN_OK\",\"eventCount\":1,\"totalEventCount\":1,"
                    + "\"limit\":" + limit + ",\"offset\":" + offset + ",\"hasNewer\":false,\"hasOlder\":false,"
                    + "\"events\":[{"
                    + "\"eventTime\":\"2026-06-07T12:00:00Z\","
                    + "\"eventType\":\"SECURITY_ADMIN_CHANGE\","
                    + "\"requestId\":\"req-safe\","
                    + "\"correlationId\":\"corr-safe\","
                    + "\"actor\":\"subject-redacted\","
                    + "\"outcome\":\"SUCCESS\","
                    + "\"reasonCode\":\"AUDIT_READ_COMPLETED\","
                    + "\"redactionProfile\":\"SUMMARY\"}]}");
        }

        @Override
        public HttpTransportResponse listIndexSecurity(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\",\"indexes\":[]}");
        }

        @Override
        public HttpTransportResponse transferIndexOwner(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse grantIndexAcl(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse revokeIndexAcl(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateIndexConfidentiality(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateIndexIntegrity(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateIndexLevelRegistries(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateIndexConflict(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse updateIndexAcceptedAuthentication(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse ownKeys(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"keys\":[]}");
        }

        @Override
        public HttpTransportResponse keyProviders(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"providers\":[]}");
        }

        @Override
        public HttpTransportResponse adminKeys(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"keys\":[]}");
        }

        @Override
        public HttpTransportResponse apiKeys(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"apiKeys\":[]}");
        }

        @Override
        public HttpTransportResponse issueApiKey(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse issueDocumentServerToken(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\",\"accessToken\":\"display-once\"}");
        }

        @Override
        public HttpTransportResponse documentServerPermissionPolicy(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String documentStoreDomainId) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\",\"domainId\":\""
                    + documentStoreDomainId + "\"}");
        }

        @Override
        public HttpTransportResponse updateDocumentServerPermissionPolicy(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String documentStoreDomainId,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\",\"domainId\":\""
                    + documentStoreDomainId + "\"}");
        }

        @Override
        public HttpTransportResponse disableApiKey(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse generateKey(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse importKey(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse assignKey(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse disableOwnKey(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse deleteOwnKey(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\"}");
        }

        @Override
        public HttpTransportResponse pipelineComponents(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\",\"components\":[]}");
        }

        @Override
        public HttpTransportResponse pipelineTemplates(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SUCCESS\",\"templates\":[]}");
        }

        @Override
        public HttpTransportResponse pipelineTemplate(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String templateId) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"template\":{\"templateId\":\"safe-template\"}}");
        }

        @Override
        public HttpTransportResponse createPipelineTemplate(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(201, "{\"status\":\"CREATED\"}");
        }

        @Override
        public HttpTransportResponse updatePipelineTemplate(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"UPDATED\"}");
        }

        @Override
        public HttpTransportResponse activatePipelineTemplate(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"UPDATED\"}");
        }

        @Override
        public HttpTransportResponse deprecatePipelineTemplate(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"UPDATED\"}");
        }

        @Override
        public HttpTransportResponse disablePipelineTemplate(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"UPDATED\"}");
        }

        @Override
        public HttpTransportResponse bindPipelineTemplate(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String indexId,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"BOUND_PIPELINE\"}");
        }

        @Override
        public HttpTransportResponse simulatePipelineTemplate(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String templateId,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SIMULATED\",\"tokens\":[]}");
        }

        @Override
        public HttpTransportResponse simulatePipelineDescriptor(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"SIMULATED\",\"tokens\":[]}");
        }

        @Override
        public HttpTransportResponse updatePipelineComponentSimulationPolicy(
                final SubjectSession session,
                final IdentityRepositorySnapshot snapshot,
                final HttpRequestIdentity identity,
                final String body) {
            calls.incrementAndGet();
            return HttpTransportResponse.json(200, "{\"status\":\"UPDATED\"}");
        }
    }
}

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.resident.ResidentCandidateWindow;
import org.egothor.kernel.resident.ResidentCandidateReference;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AclPrincipalKind;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.IndexAclEntry;
import org.egothor.server.internal.authorization.IndexAclPermission;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogOfflineReason;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.document.DocumentMutationAuditSink;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationDocument;
import org.egothor.server.internal.document.DocumentMutationDocumentKey;
import org.egothor.server.internal.document.DocumentMutationField;
import org.egothor.server.internal.document.DocumentMutationFieldType;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.document.PutDocumentRequest;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.metaindex.MetaIndexSelectionService;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotOrigin;
import org.egothor.server.internal.search.ServerSearchAuditEvent;
import org.egothor.server.internal.search.FederatedSearchCoordinator;
import org.egothor.server.internal.search.ServerSearchAuditSink;
import org.egothor.server.internal.search.ServerSearchContext;
import org.egothor.server.internal.search.ServerSearchFailureReason;
import org.egothor.server.internal.search.ServerSearchHitCountKind;
import org.egothor.server.internal.search.ServerSearchLimits;
import org.egothor.server.internal.search.ServerSearchRequest;
import org.egothor.server.internal.search.ServerSearchResponse;
import org.egothor.server.internal.search.ServerSearchResultPolicy;
import org.egothor.server.internal.search.ServerSearchScorePolicy;
import org.egothor.server.internal.search.ServerSearchService;
import org.egothor.server.internal.search.SearchAuthorizationRefresh;
import org.egothor.server.internal.search.ServerSearchStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ServerSearchServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-05T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String OWNER_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String FIELD_NAME = "body";
    private static final AnalyzerId ANALYZER_ID = analyzerId();

    @TempDir
    private Path temporaryDirectory;

    @Test
    void queryStringSearchUsesKernelSearchWindowAndPreservesRankOrder() {
        final TestRuntime runtime = openedRuntime("idx-search-window", searchCapabilities(), auditDisabledPolicy());
        assertEquals(ServerSearchLimits.defaults(), runtime.searchService.limits());
        addAlphaDocuments(runtime, 30);

        final ServerSearchResponse first = runtime.searchService.search(
                queryString("idx-search-window", 1, 10),
                runtime.searchContext);
        final ServerSearchResponse second = runtime.searchService.search(
                queryString("idx-search-window", 11, 10),
                runtime.searchContext);
        final ServerSearchResponse prefetch = runtime.searchService.search(
                queryString("idx-search-window", 1, 30),
                runtime.searchContext);

        assertEquals(ServerSearchStatus.SUCCESS, first.status());
        assertEquals("doc-0", first.hits().get(0).metadata().utf8Text());
        assertEquals("doc-9", first.hits().get(9).metadata().utf8Text());
        assertEquals("doc-10", second.hits().get(0).metadata().utf8Text());
        assertEquals("doc-19", second.hits().get(9).metadata().utf8Text());
        assertEquals(30, prefetch.hits().size());
        assertEquals(ServerSearchHitCountKind.REPORTED, prefetch.hitCount().kind());
    }

    @Test
    void protectedDirectSearchReservesBeforeEmptyKernelResultAndRejectsUnboundCaller() {
        final TestRuntime runtime = openedRuntime(
                "idx-conflict-x", searchCapabilities(), auditDisabledPolicy(), protectedSecurity("Alfa"));
        runtime.service.createIndex(descriptor(
                "idx-conflict-y", searchCapabilities(), auditDisabledPolicy(), protectedSecurity("Beta")),
                runtime.session);
        openConfiguredRuntime(runtime, "idx-conflict-y", protectedSecurity("Beta"));
        final SearchConflictAuthority authority = new SearchConflictAuthority(1);
        final ServerSearchService search = new ServerSearchService(
                runtime.service.searchAccess(), new IndexAuthorizationService(),
                ServerSearchAuditSink.disabledExplicit(), ServerSearchLimits.defaults(), CLOCK,
                authority, (binding, at) -> true,
                new SearchAuthorizationRefresh(
                        runtime.searchContext::identitySnapshot, CLOCK, (binding, at) -> true));
        final SearchBrowserBinding browser = new SearchBrowserBinding(
                "bss-protected-test", SUBJECT_ID, NOW.plusSeconds(3600));
        final ServerSearchContext browserContext = new ServerSearchContext(
                runtime.session, runtime.searchContext.identitySnapshot(),
                AuthorizationAuthenticationContext.unknown(), ConflictContext.empty(), NOW, browser);
        assertEquals(ServerSearchStatus.SUCCESS,
                search.search(queryString("idx-conflict-x", 1, 1), browserContext).status());
        assertEquals(ServerSearchFailureReason.UNAUTHORIZED,
                search.search(queryString("idx-conflict-y", 1, 1), browserContext).failureReason());
        assertEquals(ServerSearchFailureReason.UNAUTHORIZED,
                search.search(queryString("idx-conflict-x", 1, 1), runtime.searchContext).failureReason());
    }

    @Test
    void publicQueryExactSearchSucceedsAndPrefixRequiresCapability() {
        final TestRuntime exactRuntime = openedRuntime("idx-public-query", searchCapabilities(), auditDisabledPolicy());
        addAlphaDocuments(exactRuntime, 3);
        final TestRuntime prefixDisabled = openedRuntime(
                "idx-prefix-disabled",
                searchCapabilities(),
                auditDisabledPolicy());
        addAlphaDocuments(prefixDisabled, 3);

        final ServerSearchResponse exact = exactRuntime.searchService.search(
                ServerSearchRequest.publicQuery(
                        "idx-public-query",
                        "req-public-query",
                        "corr-public-query",
                        exact("alpha"),
                        1,
                        2,
                        null),
                exactRuntime.searchContext);
        final ServerSearchResponse prefix = prefixDisabled.searchService.search(
                ServerSearchRequest.publicQuery(
                        "idx-prefix-disabled",
                        "req-prefix-query",
                        "corr-prefix-query",
                        new PrefixQuery(0, "a".getBytes(StandardCharsets.UTF_8)),
                        1,
                        2,
                        null),
                prefixDisabled.searchContext);

        assertEquals(ServerSearchStatus.SUCCESS, exact.status());
        assertEquals(2, exact.hits().size());
        assertEquals(ServerSearchFailureReason.PREFIX_NOT_ALLOWED, prefix.failureReason());
    }

    @Test
    void authorizationBeforeDisclosureHidesStateAndQueryDetails() {
        final TestRuntime closed = createdRuntime("idx-search-closed", searchCapabilities(), auditDisabledPolicy());
        final TestRuntime opened = openedRuntime("idx-search-hidden-field", searchCapabilities(), auditDisabledPolicy());
        addAlphaDocuments(opened, 1);
        final ServerSearchContext unauthorizedClosed = searchContext(Set.of(IdentityPermission.INDEX_WRITE));
        final ServerSearchContext unauthorizedOpened = searchContext(Set.of(IdentityPermission.INDEX_WRITE));

        final ServerSearchResponse closedResult = closed.searchService.search(
                queryString("idx-search-closed", 1, 10),
                unauthorizedClosed);
        final ServerSearchResponse unknownField = opened.searchService.search(
                ServerSearchRequest.queryString(
                        "idx-search-hidden-field",
                        "req-hidden-field",
                        "corr-hidden-field",
                        "unknown:alpha",
                        FIELD_NAME,
                        1,
                        10,
                        null),
                unauthorizedOpened);
        final ServerSearchResponse precise = opened.searchService.search(
                ServerSearchRequest.queryString(
                        "idx-search-hidden-field",
                        "req-visible-field",
                        "corr-visible-field",
                        "unknown:alpha",
                        FIELD_NAME,
                        1,
                        10,
                        null),
                opened.searchContext);

        assertEquals(ServerSearchFailureReason.UNAUTHORIZED, closedResult.failureReason());
        assertEquals(ServerSearchFailureReason.UNAUTHORIZED, unknownField.failureReason());
        assertEquals(ServerSearchFailureReason.QUERY_INVALID, precise.failureReason());
    }

    @Test
    void authorizationBeforeDisclosureHidesConfigAndRuntimeFailures() throws IOException {
        final TestRuntime missingConfig = createdRuntime(
                "idx-search-missing-config",
                searchCapabilities(),
                auditDisabledPolicy());
        final TestRuntime malformedConfig = createdRuntime(
                "idx-search-malformed-config",
                searchCapabilities(),
                auditDisabledPolicy());
        final TestRuntime driftedConfig = createdRuntime(
                "idx-search-drifted-config",
                searchCapabilities(),
                auditDisabledPolicy());
        final TestRuntime missingHandle = createdRuntime(
                "idx-search-missing-handle",
                searchCapabilities(),
                auditDisabledPolicy());
        final TestRuntime ownerless = createdRuntime(
                ServerSearchAuditSink.durable(event -> {
                }),
                ServerSearchLimits.defaults(),
                ownerlessDescriptor("idx-search-ownerless", searchCapabilities(), auditDisabledPolicy()));
        final ServerSearchContext unauthorized = searchContext(Set.of(IdentityPermission.INDEX_WRITE));
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        forceCatalogOpen("idx-search-missing-config");
        Files.delete(store.configFile("idx-search-missing-config"));
        forceCatalogOpen("idx-search-malformed-config");
        Files.writeString(
                store.configFile("idx-search-malformed-config"),
                "{",
                StandardCharsets.UTF_8);
        driftCatalogFingerprint("idx-search-drifted-config");
        forceOpenWithoutRuntimeHandle("idx-search-missing-handle");

        assertEquals(
                ServerSearchFailureReason.AUDIT_FAILURE,
                missingConfig.searchService.search(queryString("idx-search-missing-config", 1, 1), unauthorized)
                        .failureReason());
        assertEquals(
                ServerSearchFailureReason.AUDIT_FAILURE,
                malformedConfig.searchService.search(queryString("idx-search-malformed-config", 1, 1), unauthorized)
                        .failureReason());
        assertEquals(
                ServerSearchFailureReason.UNAUTHORIZED,
                driftedConfig.searchService.search(queryString("idx-search-drifted-config", 1, 1), unauthorized)
                        .failureReason());
        assertEquals(
                ServerSearchFailureReason.UNAUTHORIZED,
                missingHandle.searchService.search(queryString("idx-search-missing-handle", 1, 1), unauthorized)
                        .failureReason());
        assertEquals(
                ServerSearchFailureReason.UNAUTHORIZED,
                ownerless.searchService.search(queryString("idx-search-ownerless", 1, 1), unauthorized)
                        .failureReason());

        assertEquals(
                ServerSearchFailureReason.AUDIT_FAILURE,
                missingConfig.searchService.search(queryString("idx-search-missing-config", 1, 1),
                        missingConfig.searchContext).failureReason());
        assertEquals(
                ServerSearchFailureReason.KERNEL_SEARCH_FAILED,
                driftedConfig.searchService.search(queryString("idx-search-drifted-config", 1, 1),
                        driftedConfig.searchContext).failureReason());
        assertEquals(
                ServerSearchFailureReason.INDEX_NOT_OPEN,
                missingHandle.searchService.search(queryString("idx-search-missing-handle", 1, 1),
                        missingHandle.searchContext).failureReason());
    }

    @Test
    void defaultSearchWindowLimitRejectsUnsafeDeepRetainedPrefix() {
        final TestRuntime runtime = openedRuntime("idx-default-safe-window", searchCapabilities(), auditDisabledPolicy());

        final ServerSearchResponse accepted = runtime.searchService.search(
                queryString("idx-default-safe-window", 5_000, 1),
                runtime.searchContext);
        final ServerSearchResponse rejected = runtime.searchService.search(
                queryString("idx-default-safe-window", 5_001, 1),
                runtime.searchContext);

        assertEquals(ServerSearchStatus.SUCCESS, accepted.status());
        assertTrue(accepted.hits().isEmpty());
        assertEquals(ServerSearchFailureReason.QUERY_TOO_LARGE, rejected.failureReason());
    }

    @Test
    void metadataReturnRequiresReadMetadataAuthorization() {
        final TestRuntime searchOnly = openedRuntime(
                "idx-search-metadata-search-only",
                searchKeyCapabilities(),
                auditDisabledPolicy(),
                security(List.of(subjectAcl(IndexAclPermission.INDEX_SEARCH))));
        final TestRuntime searchAndMetadata = openedRuntime(
                "idx-search-metadata-allowed",
                searchKeyCapabilities(),
                auditDisabledPolicy(),
                security(List.of(subjectAcl(
                        IndexAclPermission.INDEX_SEARCH,
                        IndexAclPermission.INDEX_READ_METADATA))));
        addKeyedAlphaDocuments(searchOnly, 1);
        addKeyedAlphaDocuments(searchAndMetadata, 1);
        final ServerSearchContext aclOnlyContext = aclOnlySearchContext();
        final ServerSearchResultPolicy keyOnlyPolicy = new ServerSearchResultPolicy(
                true,
                false,
                ServerSearchScorePolicy.OMIT,
                ServerSearchHitCountKind.REPORTED,
                0L);
        final ServerSearchResultPolicy bothPolicy = new ServerSearchResultPolicy(
                true,
                true,
                ServerSearchScorePolicy.OMIT,
                ServerSearchHitCountKind.REPORTED,
                0L);

        final ServerSearchResponse defaultDenied = searchOnly.searchService.search(
                queryString("idx-search-metadata-search-only", 1, 1),
                aclOnlyContext);
        final ServerSearchResponse keyOnlyAllowed = searchOnly.searchService.search(
                queryString("idx-search-metadata-search-only", 1, 1, keyOnlyPolicy),
                aclOnlyContext);
        final ServerSearchResponse bothRequestedForSearchOnly = searchOnly.searchService.search(
                queryString("idx-search-metadata-search-only", 1, 1, bothPolicy),
                aclOnlyContext);
        final ServerSearchResponse metadataAllowed = searchAndMetadata.searchService.search(
                queryString("idx-search-metadata-allowed", 1, 1),
                aclOnlyContext);
        final ServerSearchResponse bothAllowed = searchAndMetadata.searchService.search(
                queryString("idx-search-metadata-allowed", 1, 1, bothPolicy),
                aclOnlyContext);

        assertEquals(ServerSearchFailureReason.UNAUTHORIZED, defaultDenied.failureReason());
        assertEquals(ServerSearchStatus.SUCCESS, keyOnlyAllowed.status());
        assertEquals("<document-key-present>", keyOnlyAllowed.hits().get(0).documentKeyMarker());
        assertNull(keyOnlyAllowed.hits().get(0).documentKey());
        assertNull(keyOnlyAllowed.hits().get(0).metadata());
        assertEquals(ServerSearchStatus.SUCCESS, bothRequestedForSearchOnly.status());
        assertEquals("<document-key-present>", bothRequestedForSearchOnly.hits().get(0).documentKeyMarker());
        assertNull(bothRequestedForSearchOnly.hits().get(0).documentKey());
        assertNull(bothRequestedForSearchOnly.hits().get(0).metadata());
        assertEquals(ServerSearchStatus.SUCCESS, metadataAllowed.status());
        assertEquals("", metadataAllowed.hits().get(0).documentKeyMarker());
        assertEquals("doc-0", metadataAllowed.hits().get(0).metadata().utf8Text());
        assertEquals(ServerSearchStatus.SUCCESS, bothAllowed.status());
        assertEquals("<document-key-present>", bothAllowed.hits().get(0).documentKeyMarker());
        assertEquals("doc-0", bothAllowed.hits().get(0).metadata().utf8Text());
    }

    @Test
    void resultPolicyRejectsEmptyHitSurfaceBeforeSearch() {
        final IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                new ServerSearchResultPolicy(
                        false,
                        false,
                        ServerSearchScorePolicy.OMIT,
                        ServerSearchHitCountKind.REPORTED,
                        0L));

        assertTrue(exception.getMessage().contains("key marker or metadata"));
    }

    @Test
    void metadataAuthorizationDenialIsAuditedWhenQueryAuditEnabled() {
        final ArrayList<ServerSearchAuditEvent> events = new ArrayList<>();
        final TestRuntime searchOnly = openedRuntime(
                "idx-search-metadata-deny-audit",
                searchKeyCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(events::add),
                security(List.of(subjectAcl(IndexAclPermission.INDEX_SEARCH))));
        addKeyedAlphaDocuments(searchOnly, 1);

        final ServerSearchResponse denied = searchOnly.searchService.search(
                queryString("idx-search-metadata-deny-audit", 1, 1),
                aclOnlySearchContext());

        assertEquals(ServerSearchFailureReason.UNAUTHORIZED, denied.failureReason());
        assertTrue(events.stream().anyMatch(event ->
                "DENY".equals(event.outcome()) && "UNAUTHORIZED".equals(event.reasonCode())));
        assertFalse(events.toString().contains("alpha"));
        assertTrue(events.toString().contains("<redacted-query>"));
    }

    @Test
    void invalidAndDeepWindowsAreRejectedBeforeKernelSearch() {
        final TestRuntime runtime = openedRuntime(
                "idx-window-limits",
                searchCapabilities(),
                auditDisabledPolicy(),
                new ServerSearchLimits(1024, 16, 8, 1024, 100, 10, 100, 10, 1024, 128, 64));
        addAlphaDocuments(runtime, 1);

        final ServerSearchResponse result = runtime.searchService.search(
                queryString("idx-window-limits", 91, 10),
                runtime.searchContext);
        final ServerSearchResponse tooDeep = runtime.searchService.search(
                queryString("idx-window-limits", 92, 10),
                runtime.searchContext);

        assertEquals(ServerSearchStatus.ACCEPTED, runtime.searchService.validateSearchRequest(
                queryString("idx-window-limits", 91, 10)).status());
        assertEquals(ServerSearchStatus.SUCCESS, result.status());
        assertTrue(result.hits().isEmpty());
        assertEquals(ServerSearchFailureReason.QUERY_TOO_LARGE, tooDeep.failureReason());
    }

    @Test
    void searchAuditFailsClosedAndPostcommitFailureBecomesWarning() {
        final ArrayList<ServerSearchAuditEvent> events = new ArrayList<>();
        final ArrayList<ServerSearchAuditEvent> denyEvents = new ArrayList<>();
        final ArrayList<ServerSearchAuditEvent> failureEvents = new ArrayList<>();
        final TestRuntime precommit = openedRuntime(
                "idx-search-audit-pre",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    if ("PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                }));
        addAlphaDocuments(precommit, 1);
        final TestRuntime denied = openedRuntime(
                "idx-search-audit-deny",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(denyEvents::add));
        addAlphaDocuments(denied, 1);
        final TestRuntime kernelFailure = openedRuntime(
                "idx-search-audit-kernel-failure",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(failureEvents::add));
        addAlphaDocuments(kernelFailure, 1);
        final TestRuntime postcommit = openedRuntime(
                "idx-search-audit-post",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    events.add(event);
                    if (!"PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                }));
        addAlphaDocuments(postcommit, 1);

        final ServerSearchResponse rejected = precommit.searchService.search(
                queryString("idx-search-audit-pre", 1, 1),
                precommit.searchContext);
        final ServerSearchResponse accepted = postcommit.searchService.search(
                queryString("idx-search-audit-post", 1, 1),
                postcommit.searchContext);
        final ServerSearchResponse unauthorized = denied.searchService.search(
                queryString("idx-search-audit-deny", 1, 1),
                searchContext(Set.of(IdentityPermission.INDEX_WRITE)));
        final ServerSearchResponse kernelRejected = kernelFailure.searchService.search(
                ServerSearchRequest.queryString(
                        "idx-search-audit-kernel-failure",
                        "req-audit-kernel-failure",
                        "corr-audit-kernel-failure",
                        "unknown:alpha",
                        FIELD_NAME,
                        1,
                        1,
                        null),
                kernelFailure.searchContext);

        assertEquals(ServerSearchFailureReason.AUDIT_PRECOMMIT_FAILED, rejected.failureReason());
        assertEquals(ServerSearchStatus.SUCCESS, accepted.status());
        assertEquals(ServerSearchFailureReason.UNAUTHORIZED, unauthorized.failureReason());
        assertEquals(ServerSearchFailureReason.QUERY_INVALID, kernelRejected.failureReason());
        assertEquals(List.of("POSTCOMMIT_AUDIT_FAILED"), accepted.auditWarnings());
        assertTrue(events.stream().anyMatch(event -> "PRECOMMIT".equals(event.reasonCode())));
        assertTrue(denyEvents.stream().anyMatch(event ->
                "DENY".equals(event.outcome()) && "UNAUTHORIZED".equals(event.reasonCode())));
        assertTrue(failureEvents.stream().anyMatch(event ->
                "FAILURE".equals(event.outcome()) && "QUERY_INVALID".equals(event.reasonCode())));
        assertFalse(events.toString().contains("alpha"));
        assertFalse(denyEvents.toString().contains("alpha"));
        assertFalse(failureEvents.toString().contains("alpha"));
        assertTrue(events.toString().contains("<redacted-query>"));
        assertTrue(denyEvents.toString().contains("<redacted-query>"));
        assertTrue(failureEvents.toString().contains("<redacted-query>"));
    }

    @Test
    void currentRoleRevocationAfterPrecommitDiscardsWholeResultBeforeDisclosure() {
        final TestRuntime runtime = openedRuntime(
                "idx-search-refresh", searchCapabilities(), queryAuditPolicy());
        addAlphaDocuments(runtime, 1);
        final AtomicReference<IdentityRepositorySnapshot> repository = new AtomicReference<>(
                runtime.searchContext.identitySnapshot());
        final ArrayList<ServerSearchAuditEvent> events = new ArrayList<>();
        final ServerSearchService refreshed = new ServerSearchService(
                runtime.service.searchAccess(),
                new IndexAuthorizationService(),
                ServerSearchAuditSink.durable(event -> {
                    events.add(event);
                    if ("PRECOMMIT".equals(event.reasonCode())) {
                        repository.set(identitySnapshot(Set.of(IdentityPermission.INDEX_READ)));
                    }
                }),
                ServerSearchLimits.defaults(), CLOCK,
                new SearchAuthorizationRefresh(repository::get, CLOCK, (binding, at) -> true));

        final ServerSearchResponse response = refreshed.search(
                queryString("idx-search-refresh", 1, 1), runtime.searchContext);

        assertEquals(ServerSearchFailureReason.UNAUTHORIZED, response.failureReason());
        assertTrue(response.hits().isEmpty());
        assertTrue(events.stream().anyMatch(event -> "DENY".equals(event.outcome())));
        assertFalse(events.stream().anyMatch(event -> "SUCCESS".equals(event.outcome())
                && !"PRECOMMIT".equals(event.reasonCode())));
    }

    @Test
    void postcommitRoleRevocationRecordsDisclosureDenialAndReturnsNoHits() {
        final TestRuntime runtime = openedRuntime(
                "idx-search-postcommit-refresh", searchCapabilities(), queryAuditPolicy());
        addAlphaDocuments(runtime, 1);
        final AtomicReference<IdentityRepositorySnapshot> repository = new AtomicReference<>(
                runtime.searchContext.identitySnapshot());
        final ArrayList<ServerSearchAuditEvent> events = new ArrayList<>();
        final ServerSearchService refreshed = new ServerSearchService(
                runtime.service.searchAccess(),
                new IndexAuthorizationService(),
                ServerSearchAuditSink.durable(event -> {
                    events.add(event);
                    if ("SUCCESS".equals(event.outcome()) && !"PRECOMMIT".equals(event.reasonCode())) {
                        repository.set(identitySnapshot(Set.of(IdentityPermission.INDEX_READ)));
                    }
                }),
                ServerSearchLimits.defaults(), CLOCK,
                new SearchAuthorizationRefresh(repository::get, CLOCK, (binding, at) -> true));

        final ServerSearchResponse response = refreshed.search(
                queryString("idx-search-postcommit-refresh", 1, 1), runtime.searchContext);

        assertEquals(ServerSearchFailureReason.UNAUTHORIZED, response.failureReason());
        assertTrue(response.hits().isEmpty());
        assertTrue(events.size() >= 3);
        assertEquals("DENY", events.getLast().outcome());
        assertEquals("UNAUTHORIZED", events.getLast().reasonCode());
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads") // Two real searches must simultaneously hold the same-index reader lease.
    void concurrentSearchesOverOneIndexDoNotSerializeTheirQueryLifetime() throws Exception {
        final CountDownLatch bothAtPrecommit = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        final TestRuntime runtime = openedRuntime(
                "idx-search-concurrent", searchCapabilities(), queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    if ("PRECOMMIT".equals(event.reasonCode())) {
                        bothAtPrecommit.countDown();
                        try {
                            assertTrue(release.await(5L, TimeUnit.SECONDS));
                        } catch (final InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException("Concurrent search audit was interrupted.", exception);
                        }
                    }
                }));
        addAlphaDocuments(runtime, 1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            final Future<ServerSearchResponse> first = executor.submit(() -> runtime.searchService.search(
                    queryString("idx-search-concurrent", 1, 1), runtime.searchContext));
            final Future<ServerSearchResponse> second = executor.submit(() -> runtime.searchService.search(
                    queryString("idx-search-concurrent", 1, 1), runtime.searchContext));
            assertTrue(bothAtPrecommit.await(5L, TimeUnit.SECONDS));
            release.countDown();
            assertEquals(ServerSearchStatus.SUCCESS, first.get(5L, TimeUnit.SECONDS).status());
            assertEquals(ServerSearchStatus.SUCCESS, second.get(5L, TimeUnit.SECONDS).status());
        }
    }

    @Test
    void directDelegationIsCheckedBeforeLeaseAndAfterKernelWork() {
        final TestRuntime runtime = openedRuntime(
                "idx-search-direct-recheck", searchCapabilities(), queryAuditPolicy());
        addAlphaDocuments(runtime, 1);
        final EnumSet<IdentityPermission> directPermissions = EnumSet.copyOf(runtime.session.identityPermissions());
        directPermissions.add(IdentityPermission.INDEX_SEARCH_DIRECT);
        final SubjectSession directSession = session(directPermissions);
        final ServerSearchContext directContext = new ServerSearchContext(
                directSession, identitySnapshot(directPermissions),
                AuthorizationAuthenticationContext.unknown(), ConflictContext.empty(), NOW);
        final AtomicReference<IdentityRepositorySnapshot> repository = new AtomicReference<>(
                identitySnapshot(directPermissions));
        final ArrayList<ServerSearchAuditEvent> events = new ArrayList<>();
        final ServerSearchService guarded = new ServerSearchService(
                runtime.service.searchAccess(), new IndexAuthorizationService(),
                ServerSearchAuditSink.durable(event -> {
                    events.add(event);
                    if ("PRECOMMIT".equals(event.reasonCode())) {
                        repository.set(identitySnapshot(runtime.session.identityPermissions()));
                    }
                }),
                ServerSearchLimits.defaults(), CLOCK, null, null,
                new SearchAuthorizationRefresh(repository::get, CLOCK, (binding, at) -> true), true);

        assertEquals(ServerSearchFailureReason.UNAUTHORIZED,
                guarded.search(queryString("idx-search-direct-recheck", 1, 1), runtime.searchContext).failureReason());
        assertTrue(events.isEmpty());
        final ServerSearchResponse revoked = guarded.search(
                queryString("idx-search-direct-recheck", 1, 1), directContext);
        assertEquals(ServerSearchFailureReason.UNAUTHORIZED, revoked.failureReason());
        assertTrue(revoked.hits().isEmpty());
        assertTrue(events.stream().anyMatch(event -> "PRECOMMIT".equals(event.reasonCode())));
        assertTrue(events.stream().anyMatch(event -> "DENY".equals(event.outcome())));
    }

    @Test
    void searchCandidatesReturnsDetachedFirstWindowAndRejectsDeepOrStaleSelection() {
        final TestRuntime runtime = openedRuntime(
                "idx-federated-candidates", searchKeyCapabilities(), auditDisabledPolicy());
        addKeyedAlphaDocuments(runtime, 3);
        final CatalogIndexRecord selected = new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-federated-candidates");
        final ServerSearchService.CandidateExecution execution = runtime.searchService.searchCandidates(
                queryString("idx-federated-candidates", 1, 3), runtime.searchContext, selected);

        assertNotNull(execution);
        assertFalse(execution.postcommitAuditFailed());
        final ResidentCandidateWindow candidates = execution.window();
        assertEquals(3, candidates.size());
        assertTrue(candidates.manifestGeneration() >= 0L);
        assertTrue(Double.isFinite(candidates.score(0)));
        assertNull(runtime.searchService.searchCandidates(
                queryString("idx-federated-candidates", 2, 2), runtime.searchContext, selected));
        final CatalogIndexRecord stale = new CatalogIndexRecord(
                selected.indexId(), selected.displayName(), selected.relativeStoragePath(),
                selected.ownerSubjectId(), selected.state(), selected.offlineReason(),
                "sha256:" + "f".repeat(64), selected.security(), selected.termHashDerivation(),
                selected.profileRefs(), selected.pipelineRefs(), selected.incarnationId());
        assertNull(runtime.searchService.searchCandidates(
                queryString("idx-federated-candidates", 1, 3), runtime.searchContext, stale));
    }

    @Test
    void searchCandidatesEnforcesGenericLimitsAndPropagatesPostcommitAuditWarning() {
        final TestRuntime limited = openedRuntime(
                "idx-federated-low-limit", searchKeyCapabilities(), auditDisabledPolicy(),
                new ServerSearchLimits(1024, 16, 8, 1024, 100, 2, 100, 2, 1024, 128, 64));
        addKeyedAlphaDocuments(limited, 3);
        final CatalogIndexRecord limitedRecord = new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-federated-low-limit");
        assertNull(limited.searchService.searchCandidates(
                queryString("idx-federated-low-limit", 1, 3), limited.searchContext, limitedRecord));

        final TestRuntime audited = openedRuntime(
                "idx-federated-audit-warning", searchKeyCapabilities(), queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    if ("CANDIDATES_COMPLETED".equals(event.reasonCode())) {
                        throw new IllegalStateException("Injected postcommit failure.");
                    }
                }));
        addKeyedAlphaDocuments(audited, 1);
        final CatalogIndexRecord auditedRecord = new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-federated-audit-warning");
        final ServerSearchService.CandidateExecution warned = audited.searchService.searchCandidates(
                queryString("idx-federated-audit-warning", 1, 1), audited.searchContext, auditedRecord);
        assertNotNull(warned);
        assertTrue(warned.postcommitAuditFailed());
        assertEquals(1, warned.window().size());
    }

    @Test
    void materializeCandidatePageRechecksEvenEmptyContributorsAndRejectsStaleGeneration() {
        final TestRuntime runtime = openedRuntime(
                "idx-federated-page", searchKeyCapabilities(), auditDisabledPolicy());
        addKeyedAlphaDocuments(runtime, 1);
        final CatalogIndexRecord selected = new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-federated-page");
        final ServerSearchRequest request = queryString("idx-federated-page", 1, 1);
        final ServerSearchService.CandidateExecution execution = runtime.searchService.searchCandidates(
                request, runtime.searchContext, selected);
        assertNotNull(execution);
        final ResidentCandidateWindow window = execution.window();
        final ResidentCandidateReference reference = new ResidentCandidateReference(
                window.source(), window.manifestGeneration(), window.barrelOrder(0),
                window.barrelId(0), window.barrelGeneration(0), window.localDocId(0));
        assertEquals(1, runtime.searchService.materializeCandidatePage(
                request, runtime.searchContext, selected, window.source(),
                window.manifestGeneration(), List.of(reference), false).orElseThrow().size());
        assertEquals(List.of(), runtime.searchService.materializeCandidatePage(
                request, runtime.searchContext, selected, window.source(),
                window.manifestGeneration(), List.of(), false).orElseThrow());
        putKeyedAlphaDocument(runtime, 1);
        assertTrue(runtime.searchService.materializeCandidatePage(
                request, runtime.searchContext, selected, window.source(),
                window.manifestGeneration(), List.of(), false).isEmpty());
        assertTrue(runtime.searchService.materializeCandidatePage(
                request, runtime.searchContext, selected, window.source(),
                window.manifestGeneration(), List.of(reference), false).isEmpty());
    }

    @Test
    void materializeCandidatePageEnforcesMetadataRightsAndByteLimit() {
        final TestRuntime searchOnly = openedRuntime(
                "idx-federated-marker-only", searchKeyCapabilities(), auditDisabledPolicy(),
                security(List.of(subjectAcl(IndexAclPermission.INDEX_SEARCH))));
        addKeyedAlphaDocuments(searchOnly, 1);
        final CatalogIndexRecord searchOnlyRecord = new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-federated-marker-only");
        final ServerSearchContext aclContext = aclOnlySearchContext();
        final ServerSearchRequest markerRequest = queryString("idx-federated-marker-only", 1, 1);
        final ResidentCandidateWindow markerWindow = searchOnly.searchService.searchCandidates(
                markerRequest, aclContext, searchOnlyRecord).window();
        final ResidentCandidateReference markerReference = candidateReference(markerWindow, 0);
        assertTrue(searchOnly.searchService.materializeCandidatePage(
                markerRequest, aclContext, searchOnlyRecord, markerWindow.source(),
                markerWindow.manifestGeneration(), List.of(markerReference), true).isEmpty());
        assertTrue(searchOnly.searchService.materializeCandidatePage(
                markerRequest, aclContext, searchOnlyRecord, markerWindow.source(),
                markerWindow.manifestGeneration(), List.of(markerReference), false).isPresent());

        final TestRuntime atLimit = openedRuntime(
                "idx-federated-metadata-boundary", searchKeyCapabilities(), auditDisabledPolicy(),
                new ServerSearchLimits(1024, 16, 8, 1024, 100, 10, 100, 10, 5, 128, 64));
        addKeyedAlphaDocuments(atLimit, 1);
        final CatalogIndexRecord atLimitRecord = new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-federated-metadata-boundary");
        final ServerSearchRequest atLimitRequest = queryString("idx-federated-metadata-boundary", 1, 1);
        final ResidentCandidateWindow atLimitWindow = atLimit.searchService.searchCandidates(
                atLimitRequest, atLimit.searchContext, atLimitRecord).window();
        assertEquals(5, atLimit.searchService.materializeCandidatePage(
                atLimitRequest, atLimit.searchContext, atLimitRecord, atLimitWindow.source(),
                atLimitWindow.manifestGeneration(), List.of(candidateReference(atLimitWindow, 0)), true)
                .orElseThrow().getFirst().metadata().payloadLength());

        final TestRuntime overLimit = openedRuntime(
                "idx-federated-metadata-over", searchKeyCapabilities(), auditDisabledPolicy(),
                new ServerSearchLimits(1024, 16, 8, 1024, 100, 10, 100, 10, 4, 128, 64));
        addKeyedAlphaDocuments(overLimit, 1);
        final CatalogIndexRecord overLimitRecord = new IndexCatalogRegistry(temporaryDirectory)
                .requireIndex("idx-federated-metadata-over");
        final ServerSearchRequest overLimitRequest = queryString("idx-federated-metadata-over", 1, 1);
        final ResidentCandidateWindow overLimitWindow = overLimit.searchService.searchCandidates(
                overLimitRequest, overLimit.searchContext, overLimitRecord).window();
        assertTrue(overLimit.searchService.materializeCandidatePage(
                overLimitRequest, overLimit.searchContext, overLimitRecord, overLimitWindow.source(),
                overLimitWindow.manifestGeneration(), List.of(candidateReference(overLimitWindow, 0)), true)
                .isEmpty());
    }

    @Test
    void federatedCoordinatorMergesActualPhysicalCandidatesAndHidesSourceIds() {
        final TestRuntime runtime = openedRuntime(
                "idx-federated-a", searchKeyCapabilities(), auditDisabledPolicy());
        runtime.service.createIndex(
                descriptor("idx-federated-b", searchKeyCapabilities(), auditDisabledPolicy()),
                runtime.session);
        runtime.service.openIndex("idx-federated-b", runtime.indexContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-federated-a", keyedDocument("doc-a", "alpha")), runtime.mutationContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-federated-b", keyedDocument("doc-b", "alpha")), runtime.mutationContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-federated-a", keyedDocument("doc-c", "alpha")), runtime.mutationContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-federated-b", keyedDocument("doc-d", "alpha")), runtime.mutationContext);
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord a = registry.requireIndex("idx-federated-a");
        final CatalogIndexRecord b = registry.requireIndex("idx-federated-b");
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-federated", "inc-proposed", SUBJECT_ID, "Federated", "", 0L, 3,
                List.of(new CatalogMetaIndexMember(a.indexId(), a.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember(b.indexId(), b.incarnationId(), BigDecimal.valueOf(3L)))));
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                registry, new IndexAuthorizationService(), new SearchConflictAuthority(128),
                (binding, at) -> true, indexId -> true);
        final MetaIndexSelectionService.Context selectedContext = new MetaIndexSelectionService.Context(
                runtime.session, runtime.searchContext.identitySnapshot(),
                AuthorizationAuthenticationContext.unknown(), null, NOW);
        assertTrue(selection.revalidate(selection.select("meta-federated", selectedContext), selectedContext));
        assertNotNull(runtime.searchService.searchCandidates(
                queryString("idx-federated-a", 1, 2), runtime.searchContext, a));
        assertNotNull(runtime.searchService.searchCandidates(
                queryString("idx-federated-b", 1, 2), runtime.searchContext, b));
        assertEquals(ServerSearchStatus.ACCEPTED, runtime.searchService.validateSearchRequest(
                ServerSearchRequest.queryString("idx-validation-only", "req-federated", "corr-federated",
                        "alpha", FIELD_NAME, 1, 2, null)).status());
        try (FederatedSearchCoordinator coordinator = new FederatedSearchCoordinator(
                selection, runtime.searchService,
                context -> new SearchAuthorizationRefresh.Current(context.identitySnapshot(), CLOCK.instant()),
                CLOCK, 4, 64, 4, 100)) {
            final FederatedSearchCoordinator.Result result = coordinator.search(
                    new FederatedSearchCoordinator.Query("meta-federated", "alpha", FIELD_NAME,
                            0, 2, "req-federated", "corr-federated"),
                    runtime.searchContext, NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.SUCCESS, result.status());
            assertEquals(2, result.hits().size());
            assertEquals("Federated", result.label());
            assertTrue(result.hits().getFirst().score() >= result.hits().get(1).score());
            assertEquals(1L, result.hits().getFirst().globalRank());
            assertFalse(result.toString().contains("idx-federated-a"));
            assertFalse(result.toString().contains("idx-federated-b"));
            assertTrue(coordinator.verifyForDisclosure(
                    result, runtime.searchContext, NOW.plusSeconds(60)));
            assertTrue(coordinator.admitCache(result, runtime.searchContext).isEmpty());
            final SearchBrowserBinding browser = new SearchBrowserBinding(
                    "browser-federated-cache", SUBJECT_ID, NOW.plusSeconds(60));
            final ServerSearchContext browserContext = new ServerSearchContext(
                    runtime.session, runtime.searchContext.identitySnapshot(),
                    AuthorizationAuthenticationContext.unknown(), ConflictContext.empty(), NOW, browser);
            final FederatedSearchCoordinator.Query firstPage = new FederatedSearchCoordinator.Query(
                    "meta-federated", "alpha", FIELD_NAME, 0, 1,
                    "req-cache-first", "corr-cache-first");
            final FederatedSearchCoordinator.Result cachedFirst = coordinator.search(
                    firstPage, browserContext, NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.SUCCESS, cachedFirst.status());
            final String token = coordinator.admitCache(cachedFirst, browserContext).orElseThrow();
            final FederatedSearchCoordinator.Query secondPage = new FederatedSearchCoordinator.Query(
                    "meta-federated", "alpha", FIELD_NAME, 1, 1,
                    "req-cache-second", "corr-cache-second");
            final FederatedSearchCoordinator.Result cachedSecond = coordinator.searchCached(
                    token, secondPage, browserContext, NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.SUCCESS, cachedSecond.status());
            assertEquals(2L, cachedSecond.hits().getFirst().globalRank());
            assertEquals(token, cachedSecond.pageToken());
            assertNull(result.pageToken());
            assertTrue(coordinator.verifyForDisclosure(
                    cachedSecond, browserContext, NOW.plusSeconds(60)));
            final FederatedSearchCoordinator.Query fourthPage = new FederatedSearchCoordinator.Query(
                    "meta-federated", "alpha", FIELD_NAME, 3, 1,
                    "req-cache-fourth", "corr-cache-fourth");
            final FederatedSearchCoordinator.Result expanded = coordinator.searchCached(
                    token, fourthPage, browserContext, NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.SUCCESS, expanded.status());
            assertEquals(4L, expanded.hits().getFirst().globalRank());
            assertNotEquals(token, expanded.pageToken());
            assertTrue(coordinator.verifyForDisclosure(
                    expanded, browserContext, NOW.plusSeconds(60)));
            assertFalse(coordinator.verifyForDisclosure(
                    cachedSecond, browserContext, NOW.plusSeconds(60)));
            assertEquals(FederatedSearchCoordinator.Status.STALE,
                    coordinator.searchCached("wrong-token", secondPage, browserContext,
                            NOW.plusSeconds(60)).status());
            coordinator.invalidateBrowserCache(browser);
            assertEquals(FederatedSearchCoordinator.Status.STALE,
                    coordinator.searchCached(expanded.pageToken(), secondPage, browserContext,
                            NOW.plusSeconds(60)).status());
            coordinator.invalidateCache(expanded.pageToken(), browser);
            assertNull(coordinator.searchCached(token, secondPage, browserContext,
                    NOW.plusSeconds(60)).pageToken());
            assertEquals(FederatedSearchCoordinator.Status.STALE,
                    coordinator.searchCached(expanded.pageToken(), secondPage, browserContext,
                            NOW.plusSeconds(60)).status());
            registry.createMetaIndex(new CatalogMetaIndexRecord(
                    "meta-default", "inc-proposed", SUBJECT_ID, "Default", "", 0L, 1,
                    List.of(new CatalogMetaIndexMember(a.indexId(), a.incarnationId(), BigDecimal.ONE),
                            new CatalogMetaIndexMember(b.indexId(), b.incarnationId(), BigDecimal.ONE))));
            final FederatedSearchCoordinator.Query defaultFirst = new FederatedSearchCoordinator.Query(
                    "meta-default", "alpha", FIELD_NAME, 0, 1,
                    "req-default-first", "corr-default-first");
            final FederatedSearchCoordinator.Result defaultResult = coordinator.search(
                    defaultFirst, browserContext, NOW.plusSeconds(60));
            final String defaultToken = coordinator.admitCache(defaultResult, browserContext).orElseThrow();
            final FederatedSearchCoordinator.Result defaultSecond = coordinator.searchCached(
                    defaultToken, new FederatedSearchCoordinator.Query(
                            "meta-default", "alpha", FIELD_NAME, 1, 1,
                            "req-default-second", "corr-default-second"), browserContext,
                    NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.SUCCESS, defaultSecond.status());
            assertFalse(coordinator.verifyForDisclosure(result, runtime.searchContext, NOW));
            assertEquals(FederatedSearchCoordinator.Status.UNAVAILABLE,
                    coordinator.search(new FederatedSearchCoordinator.Query(
                            "meta-unknown", "alpha", FIELD_NAME, 0, 2,
                            "req-unknown", "corr-unknown"),
                            runtime.searchContext, NOW.plusSeconds(60)).status());
            assertEquals(FederatedSearchCoordinator.Status.FAILED,
                    coordinator.search(new FederatedSearchCoordinator.Query(
                            "meta-federated", "alpha", FIELD_NAME, 1_000, 2,
                            "req-too-deep", "corr-too-deep"),
                            runtime.searchContext, NOW.plusSeconds(60)).status());
            assertEquals(FederatedSearchCoordinator.Status.FAILED,
                    coordinator.search(new FederatedSearchCoordinator.Query(
                            "meta-federated", "alpha", FIELD_NAME, 100, 1,
                            "req-public-bound", "corr-public-bound"),
                            runtime.searchContext, NOW.plusSeconds(60)).status());
            runtime.documentService.putDocument(new PutDocumentRequest(
                    "idx-federated-b", keyedDocument("doc-b-new", "alpha")), runtime.mutationContext);
            assertEquals(FederatedSearchCoordinator.Status.STALE,
                    coordinator.searchCached(defaultSecond.pageToken(), new FederatedSearchCoordinator.Query(
                            "meta-default", "alpha", FIELD_NAME, 1, 1,
                            "req-default-stale", "corr-default-stale"), browserContext,
                            NOW.plusSeconds(60)).status());
            assertFalse(coordinator.verifyForDisclosure(
                    result, runtime.searchContext, NOW.plusSeconds(60)));
        }
    }

    @Test
    void federatedDisclosureRejectsRevokedContributorOutsideDisplayedPage() {
        final TestRuntime runtime = openedRuntime(
                "idx-nonpage-a", searchKeyCapabilities(), auditDisabledPolicy());
        runtime.service.createIndex(
                descriptor("idx-nonpage-b", searchKeyCapabilities(), auditDisabledPolicy()),
                runtime.session);
        runtime.service.openIndex("idx-nonpage-b", runtime.indexContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-nonpage-a", keyedDocument("doc-a", "alpha")), runtime.mutationContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-nonpage-b", keyedDocument("doc-b", "alpha")), runtime.mutationContext);
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord first = registry.requireIndex("idx-nonpage-a");
        final CatalogIndexRecord second = registry.requireIndex("idx-nonpage-b");
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-nonpage", "inc-proposed", SUBJECT_ID, "Nonpage", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(first.indexId(), first.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember(second.indexId(), second.incarnationId(), BigDecimal.ONE))));
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                registry, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> true, indexId -> true);
        try (FederatedSearchCoordinator coordinator = new FederatedSearchCoordinator(
                selection, runtime.searchService,
                context -> new SearchAuthorizationRefresh.Current(context.identitySnapshot(), CLOCK.instant()),
                CLOCK, 2, 4, 2, 100)) {
            final FederatedSearchCoordinator.Result secondPage = coordinator.search(
                    new FederatedSearchCoordinator.Query("meta-nonpage", "alpha", FIELD_NAME,
                            1, 1, "req-nonpage", "corr-nonpage"),
                    runtime.searchContext, NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.SUCCESS, secondPage.status());
            assertEquals(1, secondPage.hits().size());
            assertEquals(2L, secondPage.hits().getFirst().globalRank());
            assertEquals("doc-b", new String(
                    secondPage.hits().getFirst().metadata().payload(), StandardCharsets.UTF_8));
            assertTrue(coordinator.verifyForDisclosure(
                    secondPage, runtime.searchContext, NOW.plusSeconds(60)));
            registry.updateIndex("idx-nonpage-a", current -> {
                final IndexAuthorizationDescriptor base = current.security().authorization();
                final ConfidentialityPolicy denied = new ConfidentialityPolicy(
                        true, ConfidentialityReadRule.READ_DISABLED,
                        ConfidentialityWriteRule.NO_WRITE_DOWN, CompartmentRule.REQUIRE_ALL,
                        "PUBLIC", 0, List.of());
                final IndexAuthorizationDescriptor authorization = new IndexAuthorizationDescriptor(
                        base.aclEntries(), base.existenceHidingMode(),
                        base.acceptedAuthenticationPolicy(), denied,
                        base.integrityPolicy(), base.conflictPolicy());
                return new CatalogIndexRecord(current.indexId(), current.displayName(),
                        current.relativeStoragePath(), current.ownerSubjectId(), current.state(),
                        current.offlineReason(), current.configFingerprint(),
                        new CatalogSecurityDescriptor(current.security().confidentiality(),
                                current.security().integrity(), current.security().conflict(),
                                authorization), current.termHashDerivation(), current.profileRefs(),
                        current.pipelineRefs(), current.incarnationId());
            });
            assertFalse(coordinator.verifyForDisclosure(
                    secondPage, runtime.searchContext, NOW.plusSeconds(60)));
        }
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads") // Real branch workers must meet at a deterministic audit barrier.
    void federatedBranchesRunConcurrentlyAndReleaseLeasesAfterSiblingFailure() throws Exception {
        final CountDownLatch bothAtPrecommit = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();
        final TestRuntime runtime = openedRuntime(
                "idx-fanout-a", searchKeyCapabilities(), queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    if (!"PRECOMMIT".equals(event.reasonCode())) {
                        return;
                    }
                    final int running = active.incrementAndGet();
                    peak.accumulateAndGet(running, Math::max);
                    bothAtPrecommit.countDown();
                    try {
                        assertTrue(release.await(5L, TimeUnit.SECONDS));
                    } catch (final InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Federated audit barrier was interrupted.", exception);
                    } finally {
                        active.decrementAndGet();
                    }
                    if ("idx-fanout-b".equals(event.indexId())) {
                        throw new IllegalStateException("Controlled branch audit failure.");
                    }
                }));
        runtime.service.createIndex(
                descriptor("idx-fanout-b", searchKeyCapabilities(), queryAuditPolicy()),
                runtime.session);
        runtime.service.openIndex("idx-fanout-b", runtime.indexContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-fanout-a", keyedDocument("doc-a", "alpha")), runtime.mutationContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-fanout-b", keyedDocument("doc-b", "alpha")), runtime.mutationContext);
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord first = registry.requireIndex("idx-fanout-a");
        final CatalogIndexRecord second = registry.requireIndex("idx-fanout-b");
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-fanout-failure", "inc-proposed", SUBJECT_ID, "Fanout", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(first.indexId(), first.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember(second.indexId(), second.incarnationId(), BigDecimal.ONE))));
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                registry, new IndexAuthorizationService(), new SearchConflictAuthority(2),
                (binding, at) -> true, indexId -> true);
        try (FederatedSearchCoordinator coordinator = new FederatedSearchCoordinator(
                selection, runtime.searchService,
                context -> new SearchAuthorizationRefresh.Current(context.identitySnapshot(), CLOCK.instant()),
                CLOCK, 2, 4, 2, 100);
                ExecutorService caller = Executors.newSingleThreadExecutor()) {
            final Future<FederatedSearchCoordinator.Result> pending = caller.submit(() -> coordinator.search(
                    new FederatedSearchCoordinator.Query("meta-fanout-failure", "alpha", FIELD_NAME,
                            0, 2, "req-fanout", "corr-fanout"),
                    runtime.searchContext, NOW.plusSeconds(60)));
            assertTrue(bothAtPrecommit.await(5L, TimeUnit.SECONDS));
            release.countDown();
            assertEquals(FederatedSearchCoordinator.Status.FAILED,
                    pending.get(5L, TimeUnit.SECONDS).status());
            assertEquals(2, peak.get());
            assertEquals(0, active.get());
            final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
            try (IndexConfigLock firstLease = store.acquireLock("idx-fanout-a");
                    IndexConfigLock secondLease = store.acquireLock("idx-fanout-b")) {
                assertNotNull(firstLease);
                assertNotNull(secondLease);
            }
        } finally {
            release.countDown();
        }
    }

    @Test
    void federatedCoordinatorRejectsOversizeQueryBeforeConflictReservation() {
        final TestRuntime runtime = openedRuntime(
                "idx-federated-protected", searchKeyCapabilities(), auditDisabledPolicy(),
                protectedSecurity("Alfa"));
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord physical = registry.requireIndex("idx-federated-protected");
        registry.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-protected", "inc-proposed", SUBJECT_ID, "Protected", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(
                        physical.indexId(), physical.incarnationId(), BigDecimal.ONE))));
        final SearchConflictAuthority conflicts = new SearchConflictAuthority(128);
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                registry, new IndexAuthorizationService(), conflicts, (binding, at) -> true, indexId -> true);
        final SearchBrowserBinding browser = new SearchBrowserBinding(
                "browser-federated-invalid", SUBJECT_ID, NOW.plusSeconds(60));
        final ServerSearchContext browserContext = new ServerSearchContext(
                runtime.session, runtime.searchContext.identitySnapshot(),
                AuthorizationAuthenticationContext.unknown(), ConflictContext.empty(), NOW, browser);
        try (FederatedSearchCoordinator coordinator = new FederatedSearchCoordinator(
                selection, runtime.searchService,
                context -> new SearchAuthorizationRefresh.Current(context.identitySnapshot(), CLOCK.instant()),
                CLOCK, 4, 64, 4, 100)) {
            final FederatedSearchCoordinator.Result invalid = coordinator.search(
                    new FederatedSearchCoordinator.Query("meta-protected", "a".repeat(16_385),
                            FIELD_NAME, 0, 1, "req-oversize", "corr-oversize"),
                    browserContext, NOW.plusSeconds(60));
            assertEquals(FederatedSearchCoordinator.Status.FAILED, invalid.status());
            assertEquals(Map.of(), conflicts.snapshot(browser, NOW, (binding, at) -> true).groups());
        }
    }

    private static ResidentCandidateReference candidateReference(
            final ResidentCandidateWindow window,
            final int rank) {
        return new ResidentCandidateReference(window.source(), window.manifestGeneration(),
                window.barrelOrder(rank), window.barrelId(rank),
                window.barrelGeneration(rank), window.localDocId(rank));
    }

    @Test
    void auditDiscardedDisclosureSurvivesPolicyChangeAndFailsClosedOnSinkError() {
        final ArrayList<ServerSearchAuditEvent> events = new ArrayList<>();
        final TestRuntime audited = openedRuntime(
                "idx-discard-audited", searchCapabilities(), queryAuditPolicy(),
                ServerSearchAuditSink.durable(events::add));
        assertTrue(audited.searchService.auditDiscardedDisclosure(
                audited.searchContext, queryString("idx-discard-audited", 1, 1)));
        assertEquals("DENY", events.getLast().outcome());
        assertEquals("UNAUTHORIZED", events.getLast().reasonCode());

        final ArrayList<ServerSearchAuditEvent> disabledPolicyEvents = new ArrayList<>();
        final TestRuntime disabled = openedRuntime(
                "idx-discard-disabled", searchCapabilities(), auditDisabledPolicy(),
                ServerSearchAuditSink.durable(disabledPolicyEvents::add));
        assertTrue(disabled.searchService.auditDiscardedDisclosure(
                disabled.searchContext, queryString("idx-discard-disabled", 1, 1)));
        assertEquals("DENY", disabledPolicyEvents.getLast().outcome());

        final TestRuntime failing = openedRuntime(
                "idx-discard-failing", searchCapabilities(), queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    throw new IndexLifecycleException("Synthetic audit failure.");
                }));
        assertFalse(failing.searchService.auditDiscardedDisclosure(
                failing.searchContext, queryString("idx-discard-failing", 1, 1)));
    }

    @Test
    void terminalAuditFailuresAreSurfacedForDeniedAndFailedSearches() {
        final TestRuntime noOpDeny = openedRuntime(
                "idx-search-deny-noop-audit",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.noOp());
        final TestRuntime throwingDeny = openedRuntime(
                "idx-search-deny-throwing-audit",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    throw new IndexLifecycleException("audit unavailable");
                }));
        final TestRuntime throwingFailure = openedRuntime(
                "idx-search-failure-throwing-audit",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    if (!"PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                }));
        addAlphaDocuments(noOpDeny, 1);
        addAlphaDocuments(throwingDeny, 1);
        addAlphaDocuments(throwingFailure, 1);

        final ServerSearchResponse noOpDenied = noOpDeny.searchService.search(
                queryString("idx-search-deny-noop-audit", 1, 1),
                searchContext(Set.of(IdentityPermission.INDEX_WRITE)));
        final ServerSearchResponse throwingDenied = throwingDeny.searchService.search(
                queryString("idx-search-deny-throwing-audit", 1, 1),
                searchContext(Set.of(IdentityPermission.INDEX_WRITE)));
        final ServerSearchResponse failureAuditFailed = throwingFailure.searchService.search(
                ServerSearchRequest.queryString(
                        "idx-search-failure-throwing-audit",
                        "req-audit-terminal-failure",
                        "corr-audit-terminal-failure",
                        "unknown:alpha",
                        FIELD_NAME,
                        1,
                        1,
                        null),
                throwingFailure.searchContext);

        assertEquals(ServerSearchFailureReason.AUDIT_FAILURE, noOpDenied.failureReason());
        assertEquals(ServerSearchFailureReason.AUDIT_FAILURE, throwingDenied.failureReason());
        assertEquals(ServerSearchFailureReason.AUDIT_FAILURE, failureAuditFailed.failureReason());
    }

    @Test
    void openSearchFailuresEmitTerminalAuditWhenPolicyIsKnown() {
        final ArrayList<ServerSearchAuditEvent> events = new ArrayList<>();
        final TestRuntime drifted = openedRuntime(
                "idx-search-open-failure-audit",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(events::add));
        final TestRuntime throwing = openedRuntime(
                "idx-search-open-failure-audit-throwing",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.durable(event -> {
                    throw new IndexLifecycleException("audit unavailable");
                }));
        driftCatalogFingerprint("idx-search-open-failure-audit");
        driftCatalogFingerprint("idx-search-open-failure-audit-throwing");

        final ServerSearchResponse failed = drifted.searchService.search(
                queryString("idx-search-open-failure-audit", 1, 1),
                drifted.searchContext);
        final ServerSearchResponse auditFailed = throwing.searchService.search(
                queryString("idx-search-open-failure-audit-throwing", 1, 1),
                throwing.searchContext);

        assertEquals(ServerSearchFailureReason.KERNEL_SEARCH_FAILED, failed.failureReason());
        assertTrue(events.stream().anyMatch(event ->
                "FAILURE".equals(event.outcome()) && "KERNEL_SEARCH_FAILED".equals(event.reasonCode())));
        assertEquals(ServerSearchFailureReason.AUDIT_FAILURE, auditFailed.failureReason());
        assertFalse(events.toString().contains("alpha"));
    }

    @Test
    void auditEnabledSearchRejectsNonDurableSinkBeforeKernelSearch() {
        final TestRuntime runtime = openedRuntime(
                "idx-search-noop-audit",
                searchCapabilities(),
                queryAuditPolicy(),
                ServerSearchAuditSink.noOp());
        addAlphaDocuments(runtime, 1);

        final ServerSearchResponse result = runtime.searchService.search(
                queryString("idx-search-noop-audit", 1, 1),
                runtime.searchContext);

        assertEquals(ServerSearchFailureReason.AUDIT_PRECOMMIT_FAILED, result.failureReason());
    }

    @Test
    void queryStringValidationRejectsInvalidUnicodeAndControls() {
        assertThrows(IllegalArgumentException.class, () -> ServerSearchRequest.queryString(
                "idx-query-validation",
                "req-query-validation-high",
                "corr-query-validation-high",
                "\uD800",
                FIELD_NAME,
                1,
                1,
                null));
        assertThrows(IllegalArgumentException.class, () -> ServerSearchRequest.queryString(
                "idx-query-validation",
                "req-query-validation-low",
                "corr-query-validation-low",
                "\uDC00",
                FIELD_NAME,
                1,
                1,
                null));
        assertThrows(IllegalArgumentException.class, () -> ServerSearchRequest.queryString(
                "idx-query-validation",
                "req-query-validation-nul",
                "corr-query-validation-nul",
                "alpha\u0000beta",
                FIELD_NAME,
                1,
                1,
                null));

        final ServerSearchRequest phrase = ServerSearchRequest.queryString(
                "idx-query-validation",
                "req-query-validation-valid",
                "corr-query-validation-valid",
                "\"alpha beta\"",
                FIELD_NAME,
                1,
                1,
                null);
        assertEquals("\"alpha beta\"", phrase.queryString());
        final ServerSearchRequest whitespace = ServerSearchRequest.queryString(
                "idx-query-validation",
                "req-query-validation-whitespace",
                "corr-query-validation-whitespace",
                "alpha\tbeta",
                FIELD_NAME,
                1,
                1,
                null);
        assertEquals("alpha\tbeta", whitespace.queryString());
    }

    @Test
    void queryStringByteLimitUsesUtf8ByteCounting() {
        final TestRuntime runtime = openedRuntime(
                "idx-query-byte-validation",
                searchCapabilities(),
                auditDisabledPolicy(),
                new ServerSearchLimits(5, 16, 8, 1024, 100, 10, 100, 10, 1024, 128, 64));

        assertEquals(ServerSearchStatus.ACCEPTED, runtime.searchService.validateSearchRequest(
                queryString("idx-query-byte-validation", "abcde", 1, 1, null)).status());
        assertEquals(ServerSearchFailureReason.QUERY_TOO_LARGE, runtime.searchService.validateSearchRequest(
                queryString("idx-query-byte-validation", "abcdef", 1, 1, null)).failureReason());
        assertEquals(ServerSearchStatus.ACCEPTED, runtime.searchService.validateSearchRequest(
                queryString("idx-query-byte-validation", "éé", 1, 1, null)).status());
        assertEquals(ServerSearchFailureReason.QUERY_TOO_LARGE, runtime.searchService.validateSearchRequest(
                queryString("idx-query-byte-validation", "ééé", 1, 1, null)).failureReason());
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy) {
        final TestRuntime runtime = createdRuntime(indexId, capabilities, auditPolicy);
        runtime.service.openIndex(indexId, runtime.indexContext);
        return runtime;
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy,
            final ServerSearchLimits limits) {
        final TestRuntime runtime = createdRuntime(
                indexId,
                capabilities,
                auditPolicy,
                ServerSearchAuditSink.durable(event -> {
                }),
                limits);
        runtime.service.openIndex(indexId, runtime.indexContext);
        return runtime;
    }

    private void openConfiguredRuntime(
            final TestRuntime runtime,
            final String indexId,
            final CatalogSecurityDescriptor securityDescriptor) {
        final ConflictPolicy policy = securityDescriptor.authorization().conflictPolicy();
        if (!policy.enabled()) {
            runtime.service.openIndex(indexId, runtime.indexContext);
            return;
        }
        final SearchConflictAuthority setupAuthority = new SearchConflictAuthority(1);
        final SearchBrowserBinding setupBinding = new SearchBrowserBinding(
                "browser-setup-" + indexId, runtime.session.subjectId(), NOW.plusSeconds(60));
        assertEquals(List.of(indexId), setupAuthority.selectAndReserve(setupBinding,
                List.of(new SearchConflictAuthority.Candidate(
                        indexId, policy.conflictClass(), policy.conflictGroup())),
                NOW, (binding, at) -> true).targetIds());
        final CatalogIndexRecord physical = new IndexCatalogRegistry(temporaryDirectory).requireIndex(indexId);
        final SearchConflictAuthority.PhysicalExecutionPermit permit = setupAuthority.physicalExecutionPermit(
                setupBinding, physical, runtime.session, NOW, (binding, at) -> true,
                (subject, at) -> true);
        final IndexOperationContext setupContext = new IndexOperationContext(runtime.session,
                runtime.indexContext.identitySnapshot(), runtime.indexContext.authenticationContext(),
                new ConflictContext(Map.of(policy.conflictClass(), policy.conflictGroup())), NOW, permit);
        runtime.service.openIndex(indexId, setupContext);
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy,
            final ServerSearchAuditSink searchAuditSink) {
        final TestRuntime runtime = createdRuntime(indexId, capabilities, auditPolicy, searchAuditSink, ServerSearchLimits.defaults());
        runtime.service.openIndex(indexId, runtime.indexContext);
        return runtime;
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy,
            final ServerSearchAuditSink searchAuditSink,
            final CatalogSecurityDescriptor securityDescriptor) {
        final TestRuntime runtime = createdRuntime(
                searchAuditSink,
                ServerSearchLimits.defaults(),
                descriptor(indexId, capabilities, auditPolicy, securityDescriptor));
        openConfiguredRuntime(runtime, indexId, securityDescriptor);
        return runtime;
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy,
            final CatalogSecurityDescriptor securityDescriptor) {
        final TestRuntime runtime = createdRuntime(
                ServerSearchAuditSink.durable(event -> {
                }),
                ServerSearchLimits.defaults(),
                descriptor(indexId, capabilities, auditPolicy, securityDescriptor));
        openConfiguredRuntime(runtime, indexId, securityDescriptor);
        return runtime;
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy) {
        return createdRuntime(
                indexId,
                capabilities,
                auditPolicy,
                ServerSearchAuditSink.durable(event -> {
                }),
                ServerSearchLimits.defaults());
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy,
            final ServerSearchAuditSink searchAuditSink,
            final ServerSearchLimits limits) {
        return createdRuntime(
                searchAuditSink,
                limits,
                descriptor(indexId, capabilities, auditPolicy));
    }

    private TestRuntime createdRuntime(
            final ServerSearchAuditSink searchAuditSink,
            final ServerSearchLimits limits,
            final IndexCreateDescriptor descriptor) {
        final SubjectSession session = session(Set.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE,
                IdentityPermission.INDEX_WRITE,
                IdentityPermission.INDEX_READ));
        final IdentityRepositorySnapshot snapshot = identitySnapshot(session.identityPermissions());
        final IndexLifecycleService service = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                },
                ServerSearchServiceTest::materialize,
                CLOCK);
        final IndexOperationContext indexContext = new IndexOperationContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW);
        service.createIndex(descriptor, session);
        final DocumentMutationService documentService = new DocumentMutationService(
                service.documentMutationAccess(),
                new IndexAuthorizationService(),
                DocumentMutationAuditSink.disabledExplicit(),
                CLOCK);
        final ServerSearchService searchService = new ServerSearchService(
                service.searchAccess(),
                new IndexAuthorizationService(),
                searchAuditSink,
                limits,
                CLOCK,
                context -> new SearchAuthorizationRefresh.Current(context.identitySnapshot(), CLOCK.instant()));
        return new TestRuntime(
                service,
                documentService,
                searchService,
                session,
                indexContext,
                mutationContext(session, snapshot),
                new ServerSearchContext(
                        session,
                        snapshot,
                        AuthorizationAuthenticationContext.unknown(),
                        ConflictContext.empty(),
                        NOW));
    }

    private static ServerSearchRequest queryString(
            final String indexId,
            final int firstRankInclusive,
            final int maxHits) {
        return queryString(indexId, firstRankInclusive, maxHits, null);
    }

    private static ServerSearchRequest queryString(
            final String indexId,
            final int firstRankInclusive,
            final int maxHits,
            final ServerSearchResultPolicy resultPolicy) {
        return queryString(indexId, "alpha", firstRankInclusive, maxHits, resultPolicy);
    }

    private static ServerSearchRequest queryString(
            final String indexId,
            final String queryString,
            final int firstRankInclusive,
            final int maxHits,
            final ServerSearchResultPolicy resultPolicy) {
        return ServerSearchRequest.queryString(
                indexId,
                "req-search-test",
                "corr-search-test",
                queryString,
                FIELD_NAME,
                firstRankInclusive,
                maxHits,
                resultPolicy);
    }

    private void addAlphaDocuments(final TestRuntime runtime, final int count) {
        for (int index = 0; index < count; index++) {
            putAlphaDocument(runtime, index);
        }
    }

    private void addKeyedAlphaDocuments(final TestRuntime runtime, final int count) {
        for (int index = 0; index < count; index++) {
            putKeyedAlphaDocument(runtime, index);
        }
    }

    private void putAlphaDocument(final TestRuntime runtime, final int index) {
        runtime.documentService.putDocument(
                new PutDocumentRequest(runtime.service.listOpen().get(0), document("doc-" + index, "alpha")),
                runtime.mutationContext);
    }

    private void putKeyedAlphaDocument(final TestRuntime runtime, final int index) {
        runtime.documentService.putDocument(
                new PutDocumentRequest(runtime.service.listOpen().get(0), keyedDocument("doc-" + index, "alpha")),
                runtime.mutationContext);
    }

    private static DocumentMutationContext mutationContext(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return new DocumentMutationContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW,
                "req-test-document-mutation",
                "corr-test-document-mutation",
                null);
    }

    private ServerSearchContext searchContext(final Set<IdentityPermission> permissions) {
        final SubjectSession session = session(permissions);
        return new ServerSearchContext(
                session,
                identitySnapshot(permissions),
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW);
    }

    private static ServerSearchContext aclOnlySearchContext() {
        final SubjectSession session = new SubjectSession(
                "ses-11111111-1111-1111-1111-111111111111",
                SUBJECT_ID,
                "domain-default",
                AuthenticationMethod.LOCAL_PASSWORD_MFA,
                "local-provider",
                NOW,
                null,
                "PUBLIC",
                1,
                List.of(),
                "REVIEWED",
                1,
                List.of(),
                List.of(),
                Set.of());
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                0L,
                List.of(subjectWithoutRoles(SUBJECT_ID), subjectWithoutRoles(OWNER_ID)),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());
        return new ServerSearchContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW);
    }

    private static DocumentMutationDocument document(final String externalId, final String body) {
        return new DocumentMutationDocument(
                externalId,
                null,
                List.of(new DocumentMutationField(
                        FIELD_NAME,
                        DocumentMutationFieldType.TEXT,
                        body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static DocumentMutationDocument keyedDocument(final String externalId, final String body) {
        return new DocumentMutationDocument(
                externalId,
                new DocumentMutationDocumentKey(
                        IndexLocalConfigPayload.DEFAULT_DOCUMENT_KEY_POLICY_ID,
                        externalId.getBytes(StandardCharsets.UTF_8)),
                List.of(new DocumentMutationField(
                        FIELD_NAME,
                        DocumentMutationFieldType.TEXT,
                        body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static ExactTermQuery exact(final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = new Fnv1aTermHashFunction().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return new ExactTermQuery(FieldTermKey.of(0, hash));
    }

    private static IndexCreateDescriptor descriptor(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy) {
        return descriptor(indexId, capabilities, auditPolicy, security());
    }

    private static IndexCreateDescriptor descriptor(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy,
            final CatalogSecurityDescriptor securityDescriptor) {
        return new IndexCreateDescriptor(
                indexId,
                "Test index",
                OWNER_ID,
                securityDescriptor,
                IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD,
                IndexDynamizationProfile.STANDARD,
                capabilities,
                List.of(snapshot("plain-text-default")),
                List.of(field()),
                auditPolicy,
                false,
                false);
    }

    private static IndexCreateDescriptor ownerlessDescriptor(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final IndexAuditPolicy auditPolicy) {
        return new IndexCreateDescriptor(
                indexId,
                "Test index",
                null,
                security(),
                IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD,
                IndexDynamizationProfile.STANDARD,
                capabilities,
                List.of(snapshot("plain-text-default")),
                List.of(field()),
                auditPolicy,
                false,
                false);
    }

    private static IndexFieldDescriptor field() {
        return new IndexFieldDescriptor(
                FIELD_NAME,
                0,
                IndexFieldType.TEXT,
                true,
                false,
                false,
                false,
                "pipe-1",
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH));
    }

    private static Set<IndexCapability> searchCapabilities() {
        return EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH);
    }

    private static Set<IndexCapability> searchKeyCapabilities() {
        return EnumSet.of(
                IndexCapability.EXACT_SEARCH,
                IndexCapability.FULL_TEXT_SEARCH,
                IndexCapability.DELETE_BY_KEY);
    }

    private void driftCatalogFingerprint(final String indexId) {
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord original = catalogRegistry.requireIndex(indexId);
        catalogRegistry.upsert(catalogWithState(
                original,
                CatalogIndexState.OPEN,
                null,
                "sha256:" + "9".repeat(64)));
    }

    private void forceCatalogOpen(final String indexId) {
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(temporaryDirectory);
        final CatalogIndexRecord original = catalogRegistry.requireIndex(indexId);
        catalogRegistry.upsert(catalogWithState(
                original,
                CatalogIndexState.OPEN,
                null,
                original.configFingerprint()));
    }

    private void forceOpenWithoutRuntimeHandle(final String indexId) {
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfig active = store.load(indexId);
        final IndexLocalConfig opened = store.store(new IndexLocalConfig(
                active.indexId(),
                active.sequence(),
                active.payload().withState(CatalogIndexState.OPEN, null)));
        final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(temporaryDirectory);
        catalogRegistry.upsert(catalogWithState(
                catalogRegistry.requireIndex(indexId),
                CatalogIndexState.OPEN,
                null,
                opened.payload().configFingerprint()));
    }

    private static IndexAuditPolicy auditDisabledPolicy() {
        return new IndexAuditPolicy(true, false, false, false, false, false);
    }

    private static IndexAuditPolicy queryAuditPolicy() {
        return new IndexAuditPolicy(true, true, false, false, false, false);
    }

    private static PipelineSnapshotDescriptor snapshot(final String sourceTemplateId) {
        final PipelineDescriptor descriptor = PipelineDescriptor.create(
                "Plain text",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                Map.of());
        return new PipelineSnapshotDescriptor(
                descriptor,
                descriptor.fingerprint(),
                new PipelineSnapshotOrigin(
                        sourceTemplateId,
                        1,
                        descriptor.fingerprint(),
                        descriptor.fingerprint(),
                        NOW,
                        false));
    }

    private static PipelineSnapshotDescriptor materialize(
            final org.egothor.server.internal.pipeline.PipelineTemplateRef reference) {
        return snapshot(reference.pipelineId());
    }

    private static CatalogSecurityDescriptor security() {
        return security(List.of());
    }

    private static CatalogSecurityDescriptor protectedSecurity(final String group) {
        final CatalogSecurityDescriptor base = security();
        final IndexAuthorizationDescriptor authorization = base.authorization();
        return new CatalogSecurityDescriptor(
                base.confidentiality(),
                base.integrity(),
                new CatalogConflictDescriptor("industry", group),
                new IndexAuthorizationDescriptor(
                        authorization.aclEntries(), authorization.existenceHidingMode(),
                        authorization.acceptedAuthenticationPolicy(),
                        authorization.confidentialityLevelRegistry(), authorization.integrityLevelRegistry(),
                        authorization.confidentialityPolicy(), authorization.integrityPolicy(),
                        new ConflictPolicy(true, "industry", group)));
    }

    private static CatalogSecurityDescriptor security(final List<IndexAclEntry> aclEntries) {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("PUBLIC", 1, List.of()),
                new CatalogIntegrityDescriptor("REVIEWED", 1, false, List.of()),
                new CatalogConflictDescriptor("none", "none"),
                new IndexAuthorizationDescriptor(
                        aclEntries,
                        org.egothor.server.internal.authorization.ExistenceHidingMode.REVEAL_DENIAL,
                        AcceptedAuthenticationPolicy.unrestricted(),
                        new ConfidentialityPolicy(
                                false,
                                ConfidentialityReadRule.NO_READ_UP,
                                ConfidentialityWriteRule.NO_WRITE_DOWN,
                                CompartmentRule.REQUIRE_ALL,
                                "PUBLIC",
                                1,
                                List.of()),
                        IntegrityPolicy.disabled(),
                        ConflictPolicy.disabled()));
    }

    private static IndexAclEntry subjectAcl(final IndexAclPermission... permissions) {
        return new IndexAclEntry(
                AclPrincipalKind.SUBJECT,
                SUBJECT_ID,
                List.of(permissions),
                true);
    }

    private static CatalogIndexRecord catalogWithState(
            final CatalogIndexRecord original,
            final CatalogIndexState state,
            final CatalogOfflineReason offlineReason,
            final String configFingerprint) {
        return new CatalogIndexRecord(
                original.indexId(),
                original.displayName(),
                original.relativeStoragePath(),
                original.ownerSubjectId(),
                state,
                offlineReason,
                configFingerprint,
                original.security(),
                original.termHashDerivation(),
                original.profileRefs(),
                original.pipelineRefs());
    }

    private static SubjectSession session(final Set<IdentityPermission> permissions) {
        return new SubjectSession(
                "ses-11111111-1111-1111-1111-111111111111",
                SUBJECT_ID,
                "domain-default",
                AuthenticationMethod.LOCAL_PASSWORD_MFA,
                "local-provider",
                NOW,
                null,
                "PUBLIC",
                1,
                List.of(),
                "REVIEWED",
                1,
                List.of("role-admin"),
                List.of(),
                permissions);
    }

    private static IdentityRepositorySnapshot identitySnapshot(final Set<IdentityPermission> permissions) {
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-admin",
                true,
                "Admin",
                null,
                permissions.stream().sorted().toList());
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                0L,
                List.of(subject(SUBJECT_ID), subject(OWNER_ID)),
                List.of(),
                List.of(role),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static IdentitySubjectRecord subject(final String subjectId) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                "Subject",
                null,
                "domain-default",
                "PUBLIC",
                1,
                List.of(),
                "REVIEWED",
                1,
                List.of("role-admin"),
                List.of(),
                List.of(),
                Map.of());
    }

    private static IdentitySubjectRecord subjectWithoutRoles(final String subjectId) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                "Subject",
                null,
                "domain-default",
                "PUBLIC",
                1,
                List.of(),
                "REVIEWED",
                1,
                List.of(),
                List.of(),
                List.of(),
                Map.of());
    }

    private static AnalyzerId analyzerId() {
        final PipelineDescriptor descriptor = PipelineDescriptor.create(
                "Plain text",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                Map.of());
        return descriptor.analyzerProfileDescriptor().analyzerId();
    }

    private record TestRuntime(
            IndexLifecycleService service,
            DocumentMutationService documentService,
            ServerSearchService searchService,
            SubjectSession session,
            IndexOperationContext indexContext,
            DocumentMutationContext mutationContext,
            ServerSearchContext searchContext) {
    }

    static FederatedFixture twoMemberFixture(
            final Path directory,
            final IndexAuditPolicy auditPolicy,
            final ServerSearchAuditSink auditSink) {
        final ServerSearchServiceTest harness = new ServerSearchServiceTest();
        harness.temporaryDirectory = directory;
        final TestRuntime runtime = harness.openedRuntime(
                "idx-member-a", searchKeyCapabilities(), auditPolicy, auditSink);
        runtime.service.createIndex(
                descriptor("idx-member-b", searchKeyCapabilities(), auditPolicy), runtime.session);
        runtime.service.openIndex("idx-member-b", runtime.indexContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-member-a", keyedDocument("doc-member-a", "alpha")), runtime.mutationContext);
        runtime.documentService.putDocument(new PutDocumentRequest(
                "idx-member-b", keyedDocument("doc-member-b", "alpha")), runtime.mutationContext);
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord first = catalog.requireIndex("idx-member-a");
        final CatalogIndexRecord second = catalog.requireIndex("idx-member-b");
        catalog.createMetaIndex(new CatalogMetaIndexRecord(
                "meta-members", "inc-proposed", SUBJECT_ID, "Members", "", 0L, 1,
                List.of(new CatalogMetaIndexMember(first.indexId(), first.incarnationId(), BigDecimal.ONE),
                        new CatalogMetaIndexMember(second.indexId(), second.incarnationId(), BigDecimal.ONE))));
        final SearchConflictAuthority conflicts = new SearchConflictAuthority(2);
        final MetaIndexSelectionService selection = new MetaIndexSelectionService(
                catalog, new IndexAuthorizationService(), conflicts, (binding, at) -> true, indexId -> true);
        return new FederatedFixture(runtime.service, runtime.documentService, runtime.searchService,
                runtime.session, runtime.indexContext, runtime.mutationContext, runtime.searchContext,
                catalog, selection, directory);
    }

    static FederatedFixture threeMemberFixture(
            final Path directory,
            final IndexAuditPolicy auditPolicy,
            final ServerSearchAuditSink auditSink) {
        final FederatedFixture fixture = twoMemberFixture(directory, auditPolicy, auditSink);
        fixture.service.createIndex(
                descriptor("idx-member-c", searchKeyCapabilities(), auditPolicy), fixture.session);
        fixture.service.openIndex("idx-member-c", fixture.indexContext);
        fixture.documents.putDocument(new PutDocumentRequest(
                "idx-member-c", keyedDocument("doc-member-c", "alpha")), fixture.mutationContext);
        final CatalogIndexRecord third = fixture.catalog.requireIndex("idx-member-c");
        final CatalogMetaIndexRecord group = fixture.catalog.requireMetaIndex("meta-members");
        final ArrayList<CatalogMetaIndexMember> members = new ArrayList<>(group.members());
        members.add(new CatalogMetaIndexMember(third.indexId(), third.incarnationId(), BigDecimal.ONE));
        fixture.catalog.updateMetaIndex("meta-members", group.revision(),
                current -> current.withMembers(members));
        return fixture;
    }

    static FederatedFixture selectionMatrixFixture(final Path directory) {
        final FederatedFixture fixture = threeMemberFixture(directory,
                new IndexAuditPolicy(true, false, false, false, false, false),
                ServerSearchAuditSink.durable(event -> { }));
        final CatalogMetaIndexRecord group = fixture.catalog.requireMetaIndex("meta-members");
        final ArrayList<CatalogMetaIndexMember> members = new ArrayList<>(group.members());
        for (final String id : List.of("idx-member-d", "idx-member-e", "idx-member-f", "idx-nonmember-z")) {
            fixture.service.createIndex(descriptor(id, searchKeyCapabilities(), auditDisabledPolicy()),
                    fixture.session);
            fixture.service.openIndex(id, fixture.indexContext);
            fixture.documents.putDocument(new PutDocumentRequest(
                    id, keyedDocument("doc-" + id, "alpha")), fixture.mutationContext);
            if (!"idx-nonmember-z".equals(id)) {
                final CatalogIndexRecord physical = fixture.catalog.requireIndex(id);
                members.add(new CatalogMetaIndexMember(
                        physical.indexId(), physical.incarnationId(), BigDecimal.ONE));
            }
        }
        fixture.catalog.updateMetaIndex("meta-members", group.revision(),
                current -> current.withMembers(members));
        return fixture;
    }

    static CatalogIndexRecord recreateSecondMember(final FederatedFixture fixture) {
        fixture.service.closeIndex("idx-member-b", fixture.indexContext);
        fixture.service.deleteIndex("idx-member-b", fixture.indexContext);
        fixture.service.createIndex(
                descriptor("idx-member-b", searchKeyCapabilities(), auditDisabledPolicy()),
                fixture.session);
        fixture.service.openIndex("idx-member-b", fixture.indexContext);
        return fixture.catalog.requireIndex("idx-member-b");
    }

    record FederatedFixture(
            IndexLifecycleService service,
            DocumentMutationService documents,
            ServerSearchService search,
            SubjectSession session,
            IndexOperationContext indexContext,
            DocumentMutationContext mutationContext,
            ServerSearchContext context,
            IndexCatalogRegistry catalog,
            MetaIndexSelectionService selection,
            Path root) implements AutoCloseable {

        @Override
        public void close() {
            service.close();
        }
    }
}

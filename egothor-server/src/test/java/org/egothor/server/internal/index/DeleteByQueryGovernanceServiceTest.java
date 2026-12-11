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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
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
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogOfflineReason;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.document.DeleteDocumentsByQueryRequest;
import org.egothor.server.internal.document.DocumentMutationAuditEvent;
import org.egothor.server.internal.document.DocumentMutationAuditSink;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationDocument;
import org.egothor.server.internal.document.DocumentMutationDocumentKey;
import org.egothor.server.internal.document.DocumentMutationField;
import org.egothor.server.internal.document.DocumentMutationFieldType;
import org.egothor.server.internal.document.DocumentMutationLimits;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.document.DocumentMutationStatus;
import org.egothor.server.internal.document.PutDocumentRequest;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceFailureReason;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceRequest;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceResult;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceService;
import org.egothor.server.internal.governance.DeleteByQueryGovernanceStatus;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotOrigin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for the T13 internal delete-by-query governance wrapper.
 */
final class DeleteByQueryGovernanceServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-05T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String OWNER_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String POLICY_ID = IndexLocalConfigPayload.DEFAULT_DOCUMENT_KEY_POLICY_ID;
    private static final String FIELD_NAME = "body";
    private static final AnalyzerId ANALYZER_ID = analyzerId();

    @TempDir
    private Path temporaryDirectory;

    @Test
    void targetPreflightUsesFullT7BeforeTransportWriteGate() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime writer = openedRuntime("idx-delete-preflight", events, ordinaryCapabilities());
        final DeleteByQueryGovernanceRequest request = new DeleteByQueryGovernanceRequest(
                "idx-delete-preflight", exact("alpha"));
        assertEquals(DeleteByQueryGovernanceResult.accepted(),
                writer.governanceService.validateDeleteByQueryRequest(request));
        assertTrue(writer.governanceService.mayDeleteByQueryAtTarget(
                "idx-delete-preflight", writer.mutationContext));
        assertFalse(writer.governanceService.mayDeleteByQueryAtTarget(
                "idx-unknown", writer.mutationContext));
        final TestRuntime documentDeleteOnly = runtimeForExisting(
                writer.service, events, IdentityPermission.INDEX_DELETE, IdentityPermission.INDEX_READ);
        assertFalse(documentDeleteOnly.governanceService.mayDeleteByQueryAtTarget(
                "idx-delete-preflight", documentDeleteOnly.mutationContext));
    }

    @Test
    void governedDeleteByQueryDelegatesToT11AndReturnsAggregateOnlyResult() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime runtime = openedRuntime("idx-t13-delete-success", events, ordinaryCapabilities());
        runtime.documentService.putDocument(
                new PutDocumentRequest("idx-t13-delete-success", document(key("doc-alpha"), "alpha")),
                runtime.mutationContext);
        runtime.documentService.putDocument(
                new PutDocumentRequest("idx-t13-delete-success", document(key("doc-beta"), "beta")),
                runtime.mutationContext);

        final DeleteByQueryGovernanceResult result = runtime.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-delete-success", exact("alpha")),
                runtime.mutationContext);
        final DocumentMutationResult secondDelete = runtime.documentService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest("idx-t13-delete-success", exact("alpha")),
                runtime.mutationContext);

        assertEquals(DeleteByQueryGovernanceStatus.DELETED, result.status());
        assertEquals(1L, result.deletedDocuments());
        assertEquals(DocumentMutationStatus.NOT_FOUND, secondDelete.status());
        assertFalse(result.toString().contains("doc-alpha"));
        assertFalse(result.toString().contains("alpha"));
        assertFalse(result.toString().contains("metadata"));
        assertTrue(events.stream().anyMatch(event -> "DELETE_DOCUMENTS_BY_QUERY".equals(event.operation())
                && "PRECOMMIT".equals(event.reasonCode())));
    }

    @Test
    void governedDeleteByQueryRequiresDedicatedPermissionBeforeT11Mutation() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime writer = openedRuntime("idx-t13-delete-authz", events, ordinaryCapabilities());
        writer.documentService.putDocument(
                new PutDocumentRequest("idx-t13-delete-authz", document(key("doc-alpha"), "alpha")),
                writer.mutationContext);
        final TestRuntime documentDeleteOnly = runtimeForExisting(
                writer.service,
                events,
                IdentityPermission.INDEX_DELETE,
                IdentityPermission.INDEX_READ);

        final DeleteByQueryGovernanceResult denied = documentDeleteOnly.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-delete-authz", exact("alpha")),
                documentDeleteOnly.mutationContext);
        final DeleteByQueryGovernanceResult allowed = writer.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-delete-authz", exact("alpha")),
                writer.mutationContext);

        assertEquals(DeleteByQueryGovernanceStatus.REJECTED, denied.status());
        assertEquals(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED, denied.failureReason());
        assertEquals(DeleteByQueryGovernanceStatus.DELETED, allowed.status());
        assertTrue(events.stream().anyMatch(event -> "DENY".equals(event.outcome())
                && "UNAUTHORIZED".equals(event.reasonCode())));
        assertFalse(events.toString().contains("doc-alpha"));
        assertFalse(events.toString().contains("alpha"));
    }

    @Test
    void unauthorizedGovernanceDoesNotDiscloseClosedOfflineOrOwnerlessDetails() {
        final TestRuntime closed = createdRuntime("idx-t13-closed-hidden", new ArrayList<>(), ordinaryCapabilities());
        final TestRuntime closedReader = runtimeForExisting(closed.service, new ArrayList<>(), IdentityPermission.INDEX_READ);
        final DeleteByQueryGovernanceResult closedResult = closedReader.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-closed-hidden", exact("alpha")),
                closedReader.mutationContext);

        final TestRuntime offline = createdRuntime(
                "idx-t13-offline-hidden",
                new ArrayList<>(),
                ordinaryCapabilities(),
                OWNER_ID,
                true);
        final TestRuntime offlineReader = runtimeForExisting(offline.service, new ArrayList<>(), IdentityPermission.INDEX_READ);
        final DeleteByQueryGovernanceResult offlineResult = offlineReader.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-offline-hidden", exact("alpha")),
                offlineReader.mutationContext);

        final TestRuntime ownerless = createdRuntime(
                "idx-t13-ownerless-hidden",
                new ArrayList<>(),
                ordinaryCapabilities(),
                null,
                false);
        final TestRuntime ownerlessReader =
                runtimeForExisting(ownerless.service, new ArrayList<>(), IdentityPermission.INDEX_READ);
        final DeleteByQueryGovernanceResult ownerlessResult = ownerlessReader.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-ownerless-hidden", exact("alpha")),
                ownerlessReader.mutationContext);

        final TestRuntime missingHandle = createdRuntime(
                "idx-t13-missing-handle-hidden",
                new ArrayList<>(),
                ordinaryCapabilities());
        forceOpenWithoutRuntimeHandle("idx-t13-missing-handle-hidden");
        final TestRuntime missingHandleReader =
                runtimeForExisting(missingHandle.service, new ArrayList<>(), IdentityPermission.INDEX_READ);
        final DeleteByQueryGovernanceResult missingHandleResult = missingHandleReader.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-missing-handle-hidden", exact("alpha")),
                missingHandleReader.mutationContext);

        assertEquals(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED, closedResult.failureReason());
        assertEquals(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED, offlineResult.failureReason());
        assertEquals(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED, ownerlessResult.failureReason());
        assertEquals(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED, missingHandleResult.failureReason());
    }

    @Test
    void unauthorizedGovernanceDoesNotDiscloseUnknownOrInvalidConfigDetails() throws IOException {
        final TestRuntime base = createdRuntime("idx-t13-known-base", new ArrayList<>(), ordinaryCapabilities());
        final TestRuntime missingConfig = createdRuntime(
                "idx-t13-missing-config-hidden",
                new ArrayList<>(),
                ordinaryCapabilities());
        final TestRuntime malformedConfig = createdRuntime(
                "idx-t13-malformed-config-hidden",
                new ArrayList<>(),
                ordinaryCapabilities());
        final TestRuntime reader = runtimeForExisting(base.service, new ArrayList<>(), IdentityPermission.INDEX_READ);
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        Files.delete(store.configFile("idx-t13-missing-config-hidden"));
        Files.writeString(
                store.configFile("idx-t13-malformed-config-hidden"),
                "{",
                StandardCharsets.UTF_8);

        final DeleteByQueryGovernanceResult unknown = reader.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-unknown-hidden", exact("alpha")),
                reader.mutationContext);
        final DeleteByQueryGovernanceResult missing = missingConfig.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-missing-config-hidden", exact("alpha")),
                runtimeForExisting(missingConfig.service, new ArrayList<>(), IdentityPermission.INDEX_READ)
                        .mutationContext);
        final DeleteByQueryGovernanceResult malformed = malformedConfig.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-malformed-config-hidden", exact("alpha")),
                runtimeForExisting(malformedConfig.service, new ArrayList<>(), IdentityPermission.INDEX_READ)
                        .mutationContext);

        assertEquals(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED, unknown.failureReason());
        assertEquals(DeleteByQueryGovernanceFailureReason.AUDIT_PRECOMMIT_FAILED, missing.failureReason());
        assertEquals(DeleteByQueryGovernanceFailureReason.AUDIT_PRECOMMIT_FAILED, malformed.failureReason());
        assertFalse(missing.toString().contains("configuration"));
        assertFalse(malformed.toString().contains("configuration"));
    }

    @Test
    void authorizedGovernanceReceivesPrecisePostAuthorizationFailures() {
        final TestRuntime closed = createdRuntime("idx-t13-closed-precise", new ArrayList<>(), ordinaryCapabilities());
        final DeleteByQueryGovernanceResult closedResult = closed.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-closed-precise", exact("alpha")),
                closed.mutationContext);
        final TestRuntime opened = openedRuntime("idx-t13-query-precise", new ArrayList<>(), ordinaryCapabilities());
        final DeleteByQueryGovernanceResult unsupportedQuery = opened.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest(
                        "idx-t13-query-precise",
                        new PrefixQuery(0, "a".getBytes(StandardCharsets.UTF_8))),
                opened.mutationContext);

        assertEquals(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED, closedResult.failureReason());
        assertEquals(DeleteByQueryGovernanceFailureReason.VALIDATION_FAILED, unsupportedQuery.failureReason());
    }

    @Test
    void governancePreauthorizationDenyAuditFailsClosedWhenAuditSinkIsNotDurable() {
        final TestRuntime runtime = openedRuntime(
                "idx-t13-deny-audit-fail",
                DocumentMutationAuditSink.noOp(),
                ordinaryCapabilities());
        final TestRuntime reader = runtimeForExisting(
                runtime.service,
                DocumentMutationAuditSink.noOp(),
                IdentityPermission.INDEX_READ);

        final DeleteByQueryGovernanceResult result = reader.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-deny-audit-fail", exact("alpha")),
                reader.mutationContext);

        assertEquals(DeleteByQueryGovernanceStatus.REJECTED, result.status());
        assertEquals(DeleteByQueryGovernanceFailureReason.AUDIT_PRECOMMIT_FAILED, result.failureReason());
    }

    @Test
    void t11PrecommitAndPostcommitAuditBehaviorIsPreservedThroughGovernance() {
        final TestRuntime precommitFailure = openedRuntime(
                "idx-t13-precommit-failure",
                DocumentMutationAuditSink.durable(event -> {
                    if ("PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                }),
                ordinaryCapabilities());
        final DeleteByQueryGovernanceResult rejected = precommitFailure.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-precommit-failure", exact("alpha")),
                precommitFailure.mutationContext);

        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime postcommitFailure = openedRuntime(
                "idx-t13-postcommit-failure",
                DocumentMutationAuditSink.durable(event -> {
                    events.add(event);
                    if (!"PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                }),
                ordinaryCapabilities());
        postcommitFailure.documentService.putDocument(
                new PutDocumentRequest("idx-t13-postcommit-failure", document(key("doc-alpha"), "alpha")),
                postcommitFailure.mutationContext);
        final DeleteByQueryGovernanceResult accepted = postcommitFailure.governanceService.deleteByQuery(
                new DeleteByQueryGovernanceRequest("idx-t13-postcommit-failure", exact("alpha")),
                postcommitFailure.mutationContext);

        assertEquals(DeleteByQueryGovernanceFailureReason.AUDIT_PRECOMMIT_FAILED, rejected.failureReason());
        assertEquals(DeleteByQueryGovernanceStatus.DELETED, accepted.status());
        assertTrue(accepted.auditWarnings().contains("POSTCOMMIT_AUDIT_FAILED"));
        assertFalse(events.toString().contains("doc-alpha"));
        assertFalse(events.toString().contains("alpha"));
    }

    @Test
    void requestRejectsRawQueryToStringLeakage() {
        final DeleteByQueryGovernanceRequest request =
                new DeleteByQueryGovernanceRequest("idx-t13-shape", exact("secret-query-text"));

        assertFalse(request.toString().contains("secret-query-text"));
        assertTrue(request.toString().contains("<redacted-query>"));
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final List<DocumentMutationAuditEvent> events,
            final Set<IndexCapability> capabilities) {
        return openedRuntime(indexId, DocumentMutationAuditSink.durable(events::add), capabilities);
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final DocumentMutationAuditSink auditSink,
            final Set<IndexCapability> capabilities) {
        final TestRuntime runtime = createdRuntime(indexId, auditSink, capabilities);
        runtime.service.openIndex(indexId, runtime.indexContext);
        return runtime;
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final List<DocumentMutationAuditEvent> events,
            final Set<IndexCapability> capabilities) {
        return createdRuntime(indexId, DocumentMutationAuditSink.durable(events::add), capabilities);
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final DocumentMutationAuditSink auditSink,
            final Set<IndexCapability> capabilities) {
        return createdRuntime(indexId, auditSink, capabilities, OWNER_ID, false);
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final List<DocumentMutationAuditEvent> events,
            final Set<IndexCapability> capabilities,
            final String ownerSubjectId,
            final boolean createOffline) {
        return createdRuntime(indexId, DocumentMutationAuditSink.durable(events::add), capabilities, ownerSubjectId, createOffline);
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final DocumentMutationAuditSink auditSink,
            final Set<IndexCapability> capabilities,
            final String ownerSubjectId,
            final boolean createOffline) {
        final SubjectSession session = session(Set.of(
                IdentityPermission.INDEX_CREATE,
                IdentityPermission.SECURITY_ADMIN,
                IdentityPermission.INDEX_MANAGE,
                IdentityPermission.INDEX_WRITE,
                IdentityPermission.INDEX_DELETE,
                IdentityPermission.INDEX_DELETE_BY_QUERY,
                IdentityPermission.INDEX_READ));
        final IdentityRepositorySnapshot snapshot = identitySnapshot(session.identityPermissions());
        final IndexLifecycleService service = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                event -> {
                },
                DeleteByQueryGovernanceServiceTest::snapshot,
                CLOCK);
        final IndexOperationContext indexContext = new IndexOperationContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW);
        service.createIndex(descriptor(indexId, capabilities, ownerSubjectId, createOffline), session);
        final DocumentMutationService documentService = new DocumentMutationService(
                service.documentMutationAccess(),
                new IndexAuthorizationService(),
                auditSink,
                DocumentMutationLimits.defaults(),
                CLOCK);
        final DeleteByQueryGovernanceService governanceService = new DeleteByQueryGovernanceService(
                service.documentMutationAccess(),
                new IndexAuthorizationService(),
                documentService,
                auditSink,
                CLOCK);
        final DocumentMutationContext mutationContext = mutationContext(session, snapshot);
        return new TestRuntime(service, documentService, governanceService, session, indexContext, mutationContext);
    }

    private TestRuntime runtimeForExisting(
            final IndexLifecycleService service,
            final List<DocumentMutationAuditEvent> events,
            final IdentityPermission... permissions) {
        return runtimeForExisting(service, DocumentMutationAuditSink.durable(events::add), permissions);
    }

    private TestRuntime runtimeForExisting(
            final IndexLifecycleService service,
            final DocumentMutationAuditSink auditSink,
            final IdentityPermission... permissions) {
        final SubjectSession session = session(Set.of(permissions));
        final IdentityRepositorySnapshot snapshot = identitySnapshot(Set.of(permissions));
        final DocumentMutationContext mutationContext = mutationContext(session, snapshot);
        final IndexOperationContext indexContext = new IndexOperationContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW);
        final DocumentMutationService documentService = new DocumentMutationService(
                service.documentMutationAccess(),
                new IndexAuthorizationService(),
                auditSink,
                DocumentMutationLimits.defaults(),
                CLOCK);
        final DeleteByQueryGovernanceService governanceService = new DeleteByQueryGovernanceService(
                service.documentMutationAccess(),
                new IndexAuthorizationService(),
                documentService,
                auditSink,
                CLOCK);
        return new TestRuntime(service, documentService, governanceService, session, indexContext, mutationContext);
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
                "req-test-t13-governance",
                "corr-test-t13-governance",
                null);
    }

    private static DocumentMutationDocument document(
            final DocumentMutationDocumentKey key,
            final String body) {
        return new DocumentMutationDocument(
                "external-t13",
                key,
                List.of(new DocumentMutationField(
                        FIELD_NAME,
                        DocumentMutationFieldType.TEXT,
                        body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8("metadata"));
    }

    private static DocumentMutationDocumentKey key(final String value) {
        return new DocumentMutationDocumentKey(POLICY_ID, value.getBytes(StandardCharsets.UTF_8));
    }

    private static Query exact(final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = new Fnv1aTermHashFunction().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return new ExactTermQuery(FieldTermKey.of(0, hash));
    }

    private static IndexCreateDescriptor descriptor(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final String ownerSubjectId,
            final boolean createOffline) {
        return new IndexCreateDescriptor(
                indexId,
                "Test index",
                ownerSubjectId,
                security(),
                IndexProductProfile.STANDARD,
                IndexRetentionProfile.STANDARD,
                IndexDynamizationProfile.STANDARD,
                capabilities,
                List.of(snapshot("plain-text-default")),
                List.of(field()),
                new IndexAuditPolicy(true, false, true, true, true, false),
                createOffline,
                false);
    }

    private static IndexFieldDescriptor field() {
        return new IndexFieldDescriptor(
                FIELD_NAME,
                0,
                IndexFieldType.TEXT,
                true,
                false,
                true,
                false,
                "pipe-1",
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH));
    }

    private static Set<IndexCapability> ordinaryCapabilities() {
        return EnumSet.of(
                IndexCapability.EXACT_SEARCH,
                IndexCapability.FULL_TEXT_SEARCH,
                IndexCapability.DELETE_BY_KEY,
                IndexCapability.DELETE_BY_QUERY);
    }

    private static CatalogSecurityDescriptor security() {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("ANONYMOUS", 0, List.of()),
                new CatalogIntegrityDescriptor("ANONYMOUS", 0, false, List.of()),
                new CatalogConflictDescriptor("none", "none"),
                authorizationDescriptor());
    }

    private static IndexAuthorizationDescriptor authorizationDescriptor() {
        return new IndexAuthorizationDescriptor(
                List.of(),
                ExistenceHidingMode.REVEAL_DENIAL,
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
                ConflictPolicy.disabled());
    }

    private static IdentityRepositorySnapshot identitySnapshot(final Set<IdentityPermission> permissions) {
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                0L,
                List.of(subjectRecord(SUBJECT_ID), subjectRecord(OWNER_ID)),
                List.of(),
                List.of(new IdentityRoleRecord("role-test", true, "Role", "test role", permissions.stream().sorted().toList())),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static IdentitySubjectRecord subjectRecord(final String subjectId) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                "subject",
                "test subject",
                "default",
                "ANONYMOUS",
                0,
                List.of(),
                "ANONYMOUS",
                0,
                List.of("role-test"),
                List.of(),
                List.of(),
                Map.of());
    }

    private static SubjectSession session(final Set<IdentityPermission> permissions) {
        return new SubjectSession(
                "ses-11111111-1111-1111-1111-111111111111",
                SUBJECT_ID,
                "default",
                AuthenticationMethod.API_KEY,
                "api-key-provider",
                NOW,
                NOW.plusSeconds(3600),
                "ANONYMOUS",
                0,
                List.of(),
                "ANONYMOUS",
                0,
                List.of("role-test"),
                List.of(),
                Set.copyOf(permissions));
    }

    private static PipelineSnapshotDescriptor snapshot(final String pipelineId) {
        final PipelineDescriptor descriptor = materialize();
        return new PipelineSnapshotDescriptor(
                descriptor,
                descriptor.fingerprint(),
                new PipelineSnapshotOrigin(
                        pipelineId,
                        1,
                        descriptor.fingerprint(),
                        descriptor.fingerprint(),
                        NOW,
                        false));
    }

    private static PipelineDescriptor materialize() {
        return PipelineDescriptor.create(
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
    }

    private static PipelineSnapshotDescriptor snapshot(
            final org.egothor.server.internal.pipeline.PipelineTemplateRef reference) {
        java.util.Objects.requireNonNull(reference, "reference");
        return snapshot(reference.pipelineId());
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

    private static AnalyzerId analyzerId() {
        return materialize().analyzerProfileDescriptor().analyzerId();
    }

    private record TestRuntime(
            IndexLifecycleService service,
            DocumentMutationService documentService,
            DeleteByQueryGovernanceService governanceService,
            SubjectSession session,
            IndexOperationContext indexContext,
            DocumentMutationContext mutationContext) {
    }
}

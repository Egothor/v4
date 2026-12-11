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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.query.ConjunctionQuery;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.internal.identity.DocumentServerBackedIndexingAccess;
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
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.audit.DocumentMutationAuditBridge;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.document.BulkDocumentMutationResult;
import org.egothor.server.internal.document.BulkPutDocumentsRequest;
import org.egothor.server.internal.document.DeleteDocumentByKeyRequest;
import org.egothor.server.internal.document.DeleteDocumentsByQueryRequest;
import org.egothor.server.internal.document.DocumentMutationAuditEvent;
import org.egothor.server.internal.document.DocumentMutationAuditSink;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationDocument;
import org.egothor.server.internal.document.DocumentMutationDocumentKey;
import org.egothor.server.internal.document.DocumentMutationFailureReason;
import org.egothor.server.internal.document.DocumentMutationField;
import org.egothor.server.internal.document.DocumentMutationFieldType;
import org.egothor.server.internal.document.DocumentMutationLimits;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.document.DocumentMutationStatus;
import org.egothor.server.internal.document.PutDocumentRequest;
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

final class DocumentMutationServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-05T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String OWNER_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String POLICY_ID = IndexLocalConfigPayload.DEFAULT_DOCUMENT_KEY_POLICY_ID;
    private static final String FIELD_NAME = "body";
    private static final AnalyzerId DOCUMENT_KEY_HASH_ANCHOR = new AnalyzerId(0L, 0L, 0L, 0L);
    private static final AnalyzerId ANALYZER_ID = analyzerId();

    @TempDir
    private Path temporaryDirectory;

    @Test
    void putTargetPreflightUsesFullT7WithoutOpeningKernel() {
        final TestRuntime runtime = createdRuntime("idx-preflight", ordinaryCapabilities());
        assertFalse(runtime.documentService.mayPutAtTarget("idx-preflight", runtime.mutationContext));
        assertFalse(runtime.documentService.mayPutAtTarget("idx-unknown", runtime.mutationContext));
        runtime.service.openIndex("idx-preflight", runtime.indexContext);
        assertTrue(runtime.documentService.mayPutAtTarget("idx-preflight", runtime.mutationContext));
        final Set<IdentityPermission> deniedPermissions = Set.of(IdentityPermission.DIAGNOSTICS_READ);
        final SubjectSession deniedSession = session(deniedPermissions);
        final DocumentMutationContext denied = mutationContext(
                deniedSession, identitySnapshot(deniedPermissions));
        assertFalse(runtime.documentService.mayPutAtTarget("idx-preflight", denied));
    }

    @Test
    void keylessPutIsAcceptedWhenDocumentKeyPolicyIsOptional() {
        final TestRuntime runtime = openedRuntime("idx-keyless-optional", ordinaryCapabilities());
        final DocumentMutationResult result = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-keyless-optional", document(null, "alpha")),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.ADDED, result.status(), result.toString());
        assertEquals(1L, result.addedDocuments());
    }

    @Test
    void revokedPhysicalPermitIsUnauthorizedBeforeEveryKernelMutationShape() {
        final String indexId = "idx-revoked-execution-proof";
        final TestRuntime runtime = openedRuntime(indexId, ordinaryCapabilities());
        final CatalogIndexRecord record = new IndexCatalogRegistry(temporaryDirectory).requireIndex(indexId);
        final AtomicBoolean current = new AtomicBoolean(true);
        final SearchConflictAuthority.PhysicalExecutionPermit permit = new SearchConflictAuthority(2)
                .physicalExecutionPermit(null, record, runtime.session, NOW,
                        (binding, at) -> true, (subject, at) -> current.get());
        assertNotNull(permit);
        final DocumentMutationContext context = new DocumentMutationContext(runtime.session,
                runtime.mutationContext.identitySnapshot(), AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(), NOW, "req-revoked-proof", "corr-revoked-proof", null, permit);
        current.set(false);
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, runtime.documentService.putDocument(
                new PutDocumentRequest(indexId, document(key("doc-proof"), "alpha")), context).failureReason());
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, runtime.documentService.deleteDocumentByKey(
                new DeleteDocumentByKeyRequest(indexId, key("doc-proof")), context).failureReason());
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, runtime.documentService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest(indexId, exact("alpha")), context).failureReason());
    }

    @Test
    void keylessPutIsRejectedWhenDocumentKeyPolicyIsRequired() {
        final TestRuntime runtime = openedRuntime("idx-key-required", requiredKeyCapabilities());
        final DocumentMutationResult result = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-key-required", document(null, "alpha")),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, result.status());
        assertEquals(DocumentMutationFailureReason.DOCUMENT_KEY_REQUIRED, result.failureReason());
    }

    @Test
    void keyedDuplicatePutReportsUpdatedFromPublicKernelAggregate() {
        final TestRuntime runtime = openedRuntime("idx-keyed-update", ordinaryCapabilities());
        final DocumentMutationDocumentKey key = key("doc-1");

        final DocumentMutationResult first = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-keyed-update", document(key, "alpha")),
                runtime.mutationContext);
        final DocumentMutationResult second = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-keyed-update", document(key, "beta")),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.ADDED, first.status());
        assertEquals(DocumentMutationStatus.UPDATED, second.status());
        assertEquals(1L, second.updatedDocuments());
        assertEquals(1L, second.deletedDocuments());
    }

    @Test
    void defaultDocumentServerBackedKeysCanBeIndexedAsMaterializationMarkers() {
        final TestRuntime runtime = openedRuntime("idx-default-ds-key", ordinaryCapabilities());
        final String implicitToken = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final String explicitToken = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";
        final DocumentMutationDocumentKey implicitDefaultKey = key("ds:" + implicitToken);
        final DocumentMutationDocumentKey explicitDefaultKey = key("ds:default:" + explicitToken);

        final DocumentMutationResult put = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-default-ds-key", document(implicitDefaultKey, "alpha")),
                runtime.mutationContext);
        final BulkDocumentMutationResult bulk = runtime.documentService.putDocumentsBulk(
                new BulkPutDocumentsRequest("idx-default-ds-key", List.of(document(explicitDefaultKey, "beta"))),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.ADDED, put.status());
        assertEquals(1L, put.addedDocuments());
        assertEquals(DocumentMutationStatus.ADDED, bulk.status());
        assertEquals(1L, bulk.addedDocuments());
        assertFalse(put.toString().contains(implicitToken));
        assertFalse(bulk.toString().contains(explicitToken));
    }

    @Test
    void malformedAndNonDefaultDocumentServerBackedKeysAreRejectedBeforeKernelMutation() {
        final TestRuntime runtime = openedRuntime("idx-rejected-ds-key", ordinaryCapabilities());
        final String token = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final DocumentMutationDocumentKey malformedKey = key("ds:forged-document-server-key");
        final DocumentMutationDocumentKey nonDefaultKey = key("ds:domain-a:" + token);

        final DocumentMutationResult malformedPut = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-rejected-ds-key", document(malformedKey, "alpha")),
                runtime.mutationContext);
        final BulkDocumentMutationResult nonDefaultBulk = runtime.documentService.putDocumentsBulk(
                new BulkPutDocumentsRequest("idx-rejected-ds-key", List.of(document(nonDefaultKey, "beta"))),
                runtime.mutationContext);
        final DocumentMutationResult delete = runtime.documentService.deleteDocumentByKey(
                new DeleteDocumentByKeyRequest("idx-rejected-ds-key", malformedKey),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, malformedPut.status());
        assertEquals(DocumentMutationFailureReason.VALIDATION_FAILED, malformedPut.failureReason());
        assertEquals(0L, malformedPut.addedDocuments());
        assertEquals(DocumentMutationStatus.REJECTED, nonDefaultBulk.status());
        assertEquals(DocumentMutationFailureReason.VALIDATION_FAILED, nonDefaultBulk.failureReason());
        assertEquals(0L, nonDefaultBulk.addedDocuments());
        assertEquals(DocumentMutationStatus.REJECTED, delete.status());
        assertEquals(DocumentMutationFailureReason.VALIDATION_FAILED, delete.failureReason());
        assertFalse(malformedPut.toString().contains("ds:forged-document-server-key"));
        assertFalse(nonDefaultBulk.toString().contains(token));
        assertFalse(delete.toString().contains("ds:forged-document-server-key"));
    }

    @Test
    void trustedDocumentServerBackedMutationPreservesReservedKeyHashContract() {
        final TestRuntime runtime = openedRuntime("idx-trusted-ds-key", ordinaryCapabilities());
        final String materializationToken = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final DocumentInput input = DocumentServerBackedIndexingAccess.documentInput(
                "external-ds-trusted",
                List.of(new DocumentField(FIELD_NAME, "alpha trusted ds text".getBytes(StandardCharsets.UTF_8))),
                DocumentServerBackedIndexingAccess.documentKey(
                        POLICY_ID,
                        materializationToken,
                        documentServerBackedKeyHash(POLICY_ID, materializationToken)),
                materializationToken);

        final DocumentMutationResult result = runtime.documentService.putTrustedDocumentServerDocument(
                "idx-trusted-ds-key",
                input,
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.ADDED, result.status(), result.toString());
        assertEquals(1L, result.addedDocuments());
        assertFalse(result.toString().contains(materializationToken));
        assertFalse(result.toString().contains("alpha trusted"));
    }

    @Test
    void optionalPolicyRequiresResolverSupportOnlyForKeyedPut() {
        final TestRuntime runtime = openedRuntime("idx-optional-no-key-resolver", optionalWithoutKeyResolverCapabilities());

        final DocumentMutationResult keyed = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-optional-no-key-resolver", document(key("doc-1"), "alpha")),
                runtime.mutationContext);
        final DocumentMutationResult keyless = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-optional-no-key-resolver", document(null, "beta")),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, keyed.status());
        assertEquals(DocumentMutationFailureReason.CAPABILITY_DISABLED, keyed.failureReason());
        assertEquals(DocumentMutationStatus.ADDED, keyless.status());
    }

    @Test
    void documentWithoutKeyOrMetadataIsRejectedBeforeKernelMutation() {
        final TestRuntime runtime = openedRuntime("idx-neither-key-nor-metadata", ordinaryCapabilities());
        final DocumentMutationDocument document = documentWithFields(
                null,
                List.of(new DocumentMutationField(
                        FIELD_NAME,
                        DocumentMutationFieldType.TEXT,
                        "alpha".getBytes(StandardCharsets.UTF_8))),
                null);

        final DocumentMutationResult result = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-neither-key-nor-metadata", document),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, result.status());
        assertEquals(DocumentMutationFailureReason.VALIDATION_FAILED, result.failureReason());
        assertEquals(0L, result.acceptedCount());
        assertEquals(1L, result.failedCount());
    }

    @Test
    void requiredPolicyEnablesKeyedResolverSupportWithoutDeleteCapability() {
        final TestRuntime runtime = openedRuntime("idx-required-resolver", requiredKeyWithoutDeleteCapabilities());

        final DocumentMutationResult result = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-required-resolver", document(key("doc-1"), "alpha")),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.ADDED, result.status());
    }

    @Test
    void oversizedBulkIsRejectedBeforeKernelMutation() {
        final TestRuntime runtime = openedRuntime(
                "idx-bulk-limit",
                ordinaryCapabilities(),
                new DocumentMutationLimits(1, 128, 4096, 96, 1_048_576, 65_536, 16 * 1_048_576, 4096, 64, 8, 1));
        final BulkDocumentMutationResult result = runtime.documentService.putDocumentsBulk(
                new BulkPutDocumentsRequest("idx-bulk-limit", List.of(
                        document(key("doc-1"), "alpha"),
                        document(key("doc-2"), "beta"))),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, result.status());
        assertEquals(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE, result.failureReason());
        assertEquals(2L, result.failedCount());
    }

    @Test
    void bulkResultItemsAreCappedWhenResultLimitIsLowerThanBulkLimit() {
        final TestRuntime runtime = openedRuntime(
                "idx-bulk-result-cap",
                ordinaryCapabilities(),
                new DocumentMutationLimits(4, 128, 4096, 96, 1_048_576, 65_536, 16 * 1_048_576, 4096, 64, 8, 2));

        final BulkDocumentMutationResult result = runtime.documentService.putDocumentsBulk(
                new BulkPutDocumentsRequest("idx-bulk-result-cap", List.of(
                        document(null, "alpha"),
                        document(null, "beta"),
                        document(null, "gamma"))),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.ADDED, result.status());
        assertEquals(3L, result.acceptedCount());
        assertEquals(0L, result.failedCount());
        assertEquals(3L, result.addedDocuments());
        assertEquals(2, result.itemResults().size());
        assertTrue(result.auditWarnings().contains("ITEM_RESULTS_TRUNCATED"));
        assertFalse(result.toString().contains("alpha"));
    }

    @Test
    void schemaAndPayloadValidationRejectsUnsafeDocumentsBeforeKernelMutation() {
        final TestRuntime runtime = openedRuntime(
                "idx-validation",
                ordinaryCapabilities(),
                new DocumentMutationLimits(128, 128, 3, 96, 1_048_576, 2, 16 * 1_048_576, 4096, 64, 8, 128),
                List.of(field(false, false)));
        final TestRuntime requiredFieldRuntime = openedRuntime(
                "idx-validation-required",
                ordinaryCapabilities(),
                new DocumentMutationLimits(128, 128, 3, 96, 1_048_576, 2, 16 * 1_048_576, 4096, 64, 8, 128),
                List.of(
                        field(false, false),
                        field("title", 1, false, true)));

        final DocumentMutationResult valid = runtime.documentService.validateDocumentMutationRequest(
                new PutDocumentRequest("idx-validation", documentWithFields(
                        key("d"),
                        List.of(new DocumentMutationField(
                                FIELD_NAME,
                                DocumentMutationFieldType.TEXT,
                                "ok".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("m"))));
        final DocumentMutationResult unknownField = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-validation", documentWithFields(
                        key("d"),
                        List.of(new DocumentMutationField(
                                "unknown",
                                DocumentMutationFieldType.TEXT,
                                "ok".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("m"))),
                runtime.mutationContext);
        final DocumentMutationResult typeMismatch = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-validation", documentWithFields(
                        key("d"),
                        List.of(new DocumentMutationField(
                                FIELD_NAME,
                                DocumentMutationFieldType.KEYWORD,
                                "ok".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("m"))),
                runtime.mutationContext);
        final DocumentMutationResult missingRequired = requiredFieldRuntime.documentService.putDocument(
                new PutDocumentRequest("idx-validation-required", documentWithFields(
                        key("d"),
                        List.of(new DocumentMutationField(
                                FIELD_NAME,
                                DocumentMutationFieldType.TEXT,
                                "ok".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("m"))),
                requiredFieldRuntime.mutationContext);
        final DocumentMutationResult duplicateSingleValue = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-validation", documentWithFields(
                        key("d"),
                        List.of(
                                new DocumentMutationField(
                                        FIELD_NAME,
                                        DocumentMutationFieldType.TEXT,
                                        "one".getBytes(StandardCharsets.UTF_8)),
                                new DocumentMutationField(
                                        FIELD_NAME,
                                        DocumentMutationFieldType.TEXT,
                                        "two".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("m"))),
                runtime.mutationContext);
        final DocumentMutationResult metadataTooLarge = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-validation", documentWithFields(
                        key("d"),
                        List.of(new DocumentMutationField(
                                FIELD_NAME,
                                DocumentMutationFieldType.TEXT,
                                "ok".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("too-large"))),
                runtime.mutationContext);
        final DocumentMutationResult invalidKey = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-validation", document(key("long"), "ok")),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.ACCEPTED, valid.status());
        assertEquals(DocumentMutationFailureReason.FIELD_NOT_ALLOWED, unknownField.failureReason());
        assertEquals(DocumentMutationFailureReason.FIELD_TYPE_MISMATCH, typeMismatch.failureReason());
        assertEquals(DocumentMutationFailureReason.VALIDATION_FAILED, missingRequired.failureReason());
        assertEquals(DocumentMutationFailureReason.VALIDATION_FAILED, duplicateSingleValue.failureReason());
        assertEquals(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE, metadataTooLarge.failureReason());
        assertEquals(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE, invalidKey.failureReason());
    }

    @Test
    void deleteByKeyReturnsDeletedAndMissingReturnsNotFoundWithoutRawKeyAudit() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime runtime = openedRuntime("idx-delete-key", auditCapabilities(), events);
        final DocumentMutationDocumentKey key = key("secret-document-key");
        runtime.documentService.putDocument(new PutDocumentRequest("idx-delete-key", document(key, "alpha")),
                runtime.mutationContext);

        final DocumentMutationResult deleted = runtime.documentService.deleteDocumentByKey(
                new DeleteDocumentByKeyRequest("idx-delete-key", key),
                runtime.mutationContext);
        final DocumentMutationResult missing = runtime.documentService.deleteDocumentByKey(
                new DeleteDocumentByKeyRequest("idx-delete-key", key),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.DELETED, deleted.status());
        assertEquals(DocumentMutationStatus.NOT_FOUND, missing.status());
        assertFalse(events.toString().contains("secret-document-key"));
    }

    @Test
    void deleteByQueryRequiresDedicatedPermissionAndDoesNotAuditRawQueryText() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime writer = openedRuntime("idx-delete-query", auditCapabilities(), events);
        writer.documentService.putDocument(
                new PutDocumentRequest("idx-delete-query", document(key("doc-1"), "alpha")),
                writer.mutationContext);
        final TestRuntime deleteDocumentOnly = runtimeForExisting(
                writer.service,
                IdentityPermission.INDEX_DELETE,
                IdentityPermission.INDEX_READ);

        final DocumentMutationResult denied = writer.documentService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest("idx-delete-query", exact("alpha")),
                deleteDocumentOnly.mutationContext);
        final DocumentMutationResult deleted = writer.documentService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest("idx-delete-query", exact("alpha")),
                writer.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, denied.status());
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, denied.failureReason());
        assertEquals(DocumentMutationStatus.DELETED, deleted.status());
        assertFalse(events.toString().contains("alpha"));
        assertFalse(events.toString().contains("secret-query-text"));
        assertTrue(events.toString().contains("<redacted-query>"));
    }

    @Test
    void unauthorizedPutDoesNotRevealClosedStateOrSchemaValidation() {
        final TestRuntime closed = createdRuntime("idx-closed-hidden", ordinaryCapabilities());
        final TestRuntime closedReader = runtimeForExisting(closed.service, IdentityPermission.INDEX_READ);
        final DocumentMutationResult closedResult = closed.documentService.putDocument(
                new PutDocumentRequest("idx-closed-hidden", document(key("doc-1"), "alpha")),
                closedReader.mutationContext);

        final TestRuntime opened = openedRuntime("idx-schema-hidden", ordinaryCapabilities());
        final TestRuntime openedReader = runtimeForExisting(opened.service, IdentityPermission.INDEX_READ);
        final DocumentMutationResult unknownField = opened.documentService.putDocument(
                new PutDocumentRequest("idx-schema-hidden", documentWithFields(
                        key("doc-2"),
                        List.of(new DocumentMutationField(
                                "unknown",
                                DocumentMutationFieldType.TEXT,
                                "alpha".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("metadata"))),
                openedReader.mutationContext);

        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, closedResult.failureReason());
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, unknownField.failureReason());
    }

    @Test
    void unauthorizedPutDoesNotRevealOwnerlessOfflineState() {
        final TestRuntime runtime = createdRuntime(
                "idx-ownerless-hidden",
                ordinaryCapabilities(),
                events -> {
                },
                DocumentMutationLimits.defaults(),
                List.of(field(true, false)),
                new IndexAuditPolicy(true, false, true, true, true, false),
                null,
                false);
        final TestRuntime reader = runtimeForExisting(runtime.service, IdentityPermission.INDEX_READ);

        final DocumentMutationResult result = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-ownerless-hidden", document(key("doc-1"), "alpha")),
                reader.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, result.status());
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, result.failureReason());
    }

    @Test
    void unauthorizedDeleteByQueryDoesNotRevealMissingCapability() {
        final TestRuntime runtime = openedRuntime("idx-delete-query-cap-hidden", optionalWithoutDeleteByQueryCapabilities());
        final TestRuntime reader = runtimeForExisting(runtime.service, IdentityPermission.INDEX_READ);

        final DocumentMutationResult result = runtime.documentService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest("idx-delete-query-cap-hidden", exact("alpha")),
                reader.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, result.status());
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, result.failureReason());
    }

    @Test
    void authorizedCallersStillReceivePreciseSchemaAndCapabilityErrors() {
        final TestRuntime opened = openedRuntime("idx-schema-precise", ordinaryCapabilities());
        final DocumentMutationResult unknownField = opened.documentService.putDocument(
                new PutDocumentRequest("idx-schema-precise", documentWithFields(
                        key("doc-2"),
                        List.of(new DocumentMutationField(
                                "unknown",
                                DocumentMutationFieldType.TEXT,
                                "alpha".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("metadata"))),
                opened.mutationContext);
        final TestRuntime missingResolver = openedRuntime(
                "idx-keyed-resolver-precise",
                optionalWithoutKeyResolverCapabilities());
        final DocumentMutationResult missingCapability = missingResolver.documentService.putDocument(
                new PutDocumentRequest("idx-keyed-resolver-precise", document(key("doc-3"), "alpha")),
                missingResolver.mutationContext);

        assertEquals(DocumentMutationFailureReason.FIELD_NOT_ALLOWED, unknownField.failureReason());
        assertEquals(DocumentMutationFailureReason.CAPABILITY_DISABLED, missingCapability.failureReason());
    }

    @Test
    void unauthorizedPutIsDeniedBeforeKernelMutation() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime writer = openedRuntime("idx-unauthorized-put", auditCapabilities(), events);
        final TestRuntime readerOnly = runtimeForExisting(writer.service, IdentityPermission.INDEX_READ);

        final DocumentMutationResult denied = writer.documentService.putDocument(
                new PutDocumentRequest("idx-unauthorized-put", document(key("doc-1"), "alpha")),
                readerOnly.mutationContext);
        final DocumentMutationResult authorized = writer.documentService.putDocument(
                new PutDocumentRequest("idx-unauthorized-put", document(key("doc-1"), "alpha")),
                writer.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, denied.status());
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, denied.failureReason());
        assertEquals(DocumentMutationStatus.ADDED, authorized.status());
        assertTrue(events.stream().anyMatch(event ->
                "DENY".equals(event.outcome()) && "UNAUTHORIZED".equals(event.reasonCode())));
        assertFalse(events.toString().contains("doc-1"));
        assertFalse(events.toString().contains("alpha"));
    }

    @Test
    void auditEnabledMutationFailsClosedWithMissingPlainLambdaOrNoOpSink() {
        final TestRuntime nullSink = openedRuntime("idx-null-audit-sink", ordinaryCapabilities(), (DocumentMutationAuditSink) null);
        final DocumentMutationDocumentKey key = key("doc-1");

        final DocumentMutationResult missingAudit = nullSink.documentService.putDocument(
                new PutDocumentRequest("idx-null-audit-sink", document(key, "alpha")),
                nullSink.mutationContext);
        final DocumentMutationService plainLambdaService = new DocumentMutationService(
                nullSink.service.documentMutationAccess(),
                new IndexAuthorizationService(),
                event -> {
                },
                CLOCK);
        final DocumentMutationResult plainLambdaAudit = plainLambdaService.putDocument(
                new PutDocumentRequest("idx-null-audit-sink", document(key, "alpha")),
                nullSink.mutationContext);
        final DocumentMutationService durableService = new DocumentMutationService(
                nullSink.service.documentMutationAccess(),
                new IndexAuthorizationService(),
                DocumentMutationAuditSink.durable(event -> {
                }),
                CLOCK);
        final DocumentMutationResult durableAudit = durableService.putDocument(
                new PutDocumentRequest("idx-null-audit-sink", document(key, "alpha")),
                nullSink.mutationContext);
        final TestRuntime noOpSink = openedRuntime(
                "idx-noop-audit-sink",
                ordinaryCapabilities(),
                DocumentMutationAuditSink.noOp());
        final DocumentMutationResult noOpAudit = noOpSink.documentService.putDocument(
                new PutDocumentRequest("idx-noop-audit-sink", document(key("doc-2"), "beta")),
                noOpSink.mutationContext);

        assertEquals(DocumentMutationFailureReason.AUDIT_PRECOMMIT_FAILED, missingAudit.failureReason());
        assertEquals(DocumentMutationFailureReason.AUDIT_PRECOMMIT_FAILED, plainLambdaAudit.failureReason());
        assertEquals(DocumentMutationStatus.ADDED, durableAudit.status());
        assertEquals(DocumentMutationFailureReason.AUDIT_PRECOMMIT_FAILED, noOpAudit.failureReason());
        assertFalse(missingAudit.toString().contains("doc-1"));
        assertFalse(plainLambdaAudit.toString().contains("alpha"));
        assertFalse(noOpAudit.toString().contains("beta"));
    }

    @Test
    void auditDisabledMutationCanUseExplicitDisabledSink() {
        final TestRuntime runtime = openedRuntime(
                "idx-disabled-doc-audit",
                ordinaryCapabilities(),
                DocumentMutationAuditSink.disabledExplicit(),
                IndexAuditPolicy.lifecycleOnly());

        final DocumentMutationResult result = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-disabled-doc-audit", document(key("doc-1"), "alpha")),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.ADDED, result.status());
    }

    @Test
    void precommitAuditFailurePreventsMutationAndPostcommitFailureReturnsWarning() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime precommitFailure = openedRuntime(
                "idx-precommit-fail",
                auditCapabilities(),
                DocumentMutationAuditSink.durable(event -> {
                    if ("PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                }));

        final DocumentMutationResult rejected = precommitFailure.documentService.putDocument(
                new PutDocumentRequest("idx-precommit-fail", document(key("doc-1"), "alpha")),
                precommitFailure.mutationContext);

        assertEquals(DocumentMutationFailureReason.AUDIT_PRECOMMIT_FAILED, rejected.failureReason());

        final TestRuntime postcommitFailure = openedRuntime(
                "idx-postcommit-fail",
                auditCapabilities(),
                DocumentMutationAuditSink.durable(event -> {
                    events.add(event);
                    if (!"PRECOMMIT".equals(event.reasonCode())) {
                        throw new IndexLifecycleException("audit unavailable");
                    }
                }));
        final DocumentMutationResult accepted = postcommitFailure.documentService.putDocument(
                new PutDocumentRequest("idx-postcommit-fail", document(key("doc-1"), "alpha")),
                postcommitFailure.mutationContext);

        assertEquals(DocumentMutationStatus.ADDED, accepted.status());
        assertEquals(List.of("POSTCOMMIT_AUDIT_FAILED"), accepted.auditWarnings());
        assertEquals(2, events.size());
    }

    @Test
    void closedIndexDenialEmitsRedactedMutationAuditWhenEnabled() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime runtime = createdRuntime(
                "idx-closed-deny-audit",
                auditCapabilities(),
                DocumentMutationAuditSink.durable(events::add),
                DocumentMutationLimits.defaults());

        final DocumentMutationResult result = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-closed-deny-audit", document(key("doc-1"), "alpha")),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, result.status());
        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, result.failureReason());
        assertTrue(events.stream().anyMatch(event ->
                "DENY".equals(event.outcome()) && "UNAUTHORIZED".equals(event.reasonCode())));
        assertFalse(events.toString().contains("doc-1"));
        assertFalse(events.toString().contains("alpha"));
    }

    @Test
    void kernelMutationFailureAfterPrecommitEmitsFailureAudit() {
        final ArrayList<DocumentMutationAuditEvent> events = new ArrayList<>();
        final TestRuntime runtime = openedRuntime("idx-kernel-failure-audit", auditCapabilities(), events);

        final BulkDocumentMutationResult result = runtime.documentService.putDocumentsBulk(
                new BulkPutDocumentsRequest("idx-kernel-failure-audit", List.of(
                        document(key("duplicate"), "alpha"),
                        document(key("duplicate"), "beta"))),
                runtime.mutationContext);

        assertEquals(DocumentMutationStatus.REJECTED, result.status());
        assertEquals(DocumentMutationFailureReason.KERNEL_MUTATION_FAILED, result.failureReason());
        assertTrue(events.stream().anyMatch(event ->
                "SUCCESS".equals(event.outcome()) && "PRECOMMIT".equals(event.reasonCode())));
        assertTrue(events.stream().anyMatch(event ->
                "FAILURE".equals(event.outcome()) && "KERNEL_MUTATION_FAILED".equals(event.reasonCode())));
        assertFalse(events.toString().contains("duplicate"));
        assertFalse(events.toString().contains("alpha"));
        assertFalse(events.toString().contains("beta"));
    }

    @Test
    void deleteByQueryBoundsRejectDeepAndUnsupportedQueriesBeforeKernelMutation() {
        final TestRuntime runtime = openedRuntime(
                "idx-query-bounds",
                ordinaryCapabilities(),
                new DocumentMutationLimits(128, 128, 4096, 96, 1_048_576, 65_536, 16 * 1_048_576, 4096, 64, 1, 128));
        final DocumentMutationResult deep = runtime.documentService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest(
                        "idx-query-bounds",
                        new ConjunctionQuery(List.of(exact("alpha")))),
                runtime.mutationContext);
        final DocumentMutationResult unsupported = runtime.documentService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest(
                        "idx-query-bounds",
                        new PrefixQuery(0, "a".getBytes(StandardCharsets.UTF_8))),
                runtime.mutationContext);

        assertEquals(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE, deep.failureReason());
        assertEquals(DocumentMutationFailureReason.VALIDATION_FAILED, unsupported.failureReason());
    }

    @Test
    void documentMutationContextRequiresRequestAndCorrelationIds() {
        final TestRuntime runtime = createdRuntime("idx-context-ids", ordinaryCapabilities());

        assertThrows(NullPointerException.class, () -> new DocumentMutationContext(
                runtime.session,
                runtime.mutationContext.identitySnapshot(),
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW,
                null,
                "corr-test",
                null));
        assertThrows(IllegalArgumentException.class, () -> new DocumentMutationContext(
                runtime.session,
                runtime.mutationContext.identitySnapshot(),
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW,
                "req-test",
                " ",
                null));
    }

    @Test
    void closedIndexAndLifecycleLockContentionRejectMutationWithoutOpeningOnDemand() {
        final TestRuntime runtime = createdRuntime("idx-lock-contention", ordinaryCapabilities());
        final DocumentMutationResult closed = runtime.documentService.putDocument(
                new PutDocumentRequest("idx-lock-contention", document(key("doc-1"), "alpha")),
                runtime.mutationContext);

        assertEquals(DocumentMutationFailureReason.UNAUTHORIZED, closed.failureReason());
        assertFalse(runtime.service.isOpen("idx-lock-contention"));

        runtime.service.openIndex("idx-lock-contention", runtime.indexContext);
        final IndexLocalConfigStore store = new IndexLocalConfigStore(temporaryDirectory);
        try (IndexConfigLock heldLock = store.acquireLock("idx-lock-contention")) {
            assertNotNull(heldLock);
            final DocumentMutationResult blocked = runtime.documentService.putDocument(
                    new PutDocumentRequest("idx-lock-contention", document(key("doc-2"), "beta")),
                    runtime.mutationContext);
            assertEquals(DocumentMutationStatus.REJECTED, blocked.status());
            assertEquals(DocumentMutationFailureReason.KERNEL_MUTATION_FAILED, blocked.failureReason());
        }
    }

    @Test
    void documentMutationAuditBridgeWritesDocumentMutationEventThroughT8() throws Exception {
        final TestRuntime runtime = openedRuntime(
                "idx-audit-bridge-doc",
                auditCapabilities(),
                DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK));

        runtime.documentService.putDocument(
                new PutDocumentRequest("idx-audit-bridge-doc", document(key("hidden-key"), "alpha")),
                mutationContext(runtime.session, runtime.mutationContext.identitySnapshot(), "req-bridge-1", "corr-bridge-1"));

        final String content = Files.readString(
                temporaryDirectory.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);

        assertTrue(content.contains("\"eventType\":\"DOCUMENT_MUTATION\""));
        assertTrue(content.contains("\"requestId\":\"req-bridge-1\""));
        assertTrue(content.contains("\"correlationId\":\"corr-bridge-1\""));
        assertFalse(content.contains("hidden-key"));
        assertFalse(content.contains("alpha"));
    }

    @Test
    void deleteByQueryBridgeAuditUsesOnlyRedactedQueryMarker() throws Exception {
        final TestRuntime runtime = openedRuntime(
                "idx-audit-query-redaction",
                auditCapabilities(),
                DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK));
        runtime.documentService.putDocument(
                new PutDocumentRequest("idx-audit-query-redaction", document(key("hidden-key"), "alpha")),
                runtime.mutationContext);

        runtime.documentService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest(
                        "idx-audit-query-redaction",
                        exact("alpha")),
                runtime.mutationContext);

        final String content = Files.readString(
                temporaryDirectory.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);

        assertTrue(content.contains("<redacted-query>"));
        assertFalse(content.contains("secret-query-text"));
        assertFalse(content.contains("hidden-key"));
        assertFalse(content.contains("alpha OR"));
    }

    @Test
    void distinctRequestAndCorrelationIdsReachDurableMutationAudit() throws Exception {
        final TestRuntime runtime = openedRuntime(
                "idx-audit-ids",
                auditCapabilities(),
                DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK));

        runtime.documentService.putDocument(
                new PutDocumentRequest("idx-audit-ids", document(key("doc-1"), "alpha")),
                mutationContext(runtime.session, runtime.mutationContext.identitySnapshot(), "req-bridge-a", "corr-bridge-a"));
        runtime.documentService.putDocument(
                new PutDocumentRequest("idx-audit-ids", document(key("doc-2"), "beta")),
                mutationContext(runtime.session, runtime.mutationContext.identitySnapshot(), "req-bridge-b", "corr-bridge-b"));

        final String content = Files.readString(
                temporaryDirectory.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);

        assertTrue(content.contains("\"requestId\":\"req-bridge-a\""));
        assertTrue(content.contains("\"requestId\":\"req-bridge-b\""));
        assertTrue(content.contains("\"correlationId\":\"corr-bridge-a\""));
        assertTrue(content.contains("\"correlationId\":\"corr-bridge-b\""));
    }

    private TestRuntime openedRuntime(final String indexId, final Set<IndexCapability> capabilities) {
        return openedRuntime(indexId, capabilities, new ArrayList<>());
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final List<DocumentMutationAuditEvent> events) {
        return openedRuntime(indexId, capabilities, DocumentMutationAuditSink.durable(events::add));
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final org.egothor.server.internal.document.DocumentMutationAuditSink auditSink) {
        final TestRuntime runtime = createdRuntime(indexId, capabilities, auditSink, DocumentMutationLimits.defaults());
        runtime.service.openIndex(indexId, runtime.indexContext);
        return runtime;
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final org.egothor.server.internal.document.DocumentMutationAuditSink auditSink,
            final IndexAuditPolicy auditPolicy) {
        final TestRuntime runtime = createdRuntime(
                indexId,
                capabilities,
                auditSink,
                DocumentMutationLimits.defaults(),
                List.of(field(true, false)),
                auditPolicy,
                OWNER_ID,
                false);
        runtime.service.openIndex(indexId, runtime.indexContext);
        return runtime;
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final DocumentMutationLimits limits) {
        final TestRuntime runtime = createdRuntime(indexId, capabilities, new ArrayList<>(), limits);
        runtime.service.openIndex(indexId, runtime.indexContext);
        return runtime;
    }

    private TestRuntime openedRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final DocumentMutationLimits limits,
            final List<IndexFieldDescriptor> fields) {
        final TestRuntime runtime =
                createdRuntime(indexId, capabilities, DocumentMutationAuditSinkHolder.DURABLE_DROPPING, limits, fields);
        runtime.service.openIndex(indexId, runtime.indexContext);
        return runtime;
    }

    private TestRuntime createdRuntime(final String indexId, final Set<IndexCapability> capabilities) {
        return createdRuntime(indexId, capabilities, new ArrayList<>(), DocumentMutationLimits.defaults());
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final List<DocumentMutationAuditEvent> events,
            final DocumentMutationLimits limits) {
        return createdRuntime(
                indexId,
                capabilities,
                DocumentMutationAuditSink.durable(events::add),
                limits,
                List.of(field(true, false)));
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final org.egothor.server.internal.document.DocumentMutationAuditSink auditSink,
            final DocumentMutationLimits limits) {
        return createdRuntime(indexId, capabilities, auditSink, limits, List.of(field(true, false)));
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final org.egothor.server.internal.document.DocumentMutationAuditSink auditSink,
            final DocumentMutationLimits limits,
            final List<IndexFieldDescriptor> fields) {
        return createdRuntime(
                indexId,
                capabilities,
                auditSink,
                limits,
                fields,
                new IndexAuditPolicy(true, false, true, true, true, false),
                OWNER_ID,
                false);
    }

    private TestRuntime createdRuntime(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final org.egothor.server.internal.document.DocumentMutationAuditSink auditSink,
            final DocumentMutationLimits limits,
            final List<IndexFieldDescriptor> fields,
            final IndexAuditPolicy auditPolicy,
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
        final ArrayList<IndexAuditEvent> indexEvents = new ArrayList<>();
        final IndexLifecycleService service = new IndexLifecycleService(
                temporaryDirectory,
                new IndexAuthorizationService(),
                indexEvents::add,
                DocumentMutationServiceTest::materialize,
                CLOCK);
        final IndexOperationContext indexContext = new IndexOperationContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW);
        service.createIndex(descriptor(indexId, capabilities, fields, auditPolicy, ownerSubjectId, createOffline), session);
        final DocumentMutationContext mutationContext = mutationContext(session, snapshot);
        final DocumentMutationService documentService = new DocumentMutationService(
                service.documentMutationAccess(),
                new IndexAuthorizationService(),
                auditSink,
                limits,
                CLOCK);
        return new TestRuntime(service, documentService, session, indexContext, mutationContext);
    }

    private TestRuntime runtimeForExisting(
            final IndexLifecycleService service,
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
                DocumentMutationAuditSinkHolder.NO_OP,
                CLOCK);
        return new TestRuntime(service, documentService, session, indexContext, mutationContext);
    }

    private static DocumentMutationContext mutationContext(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot) {
        return mutationContext(session, snapshot, "req-test-document-mutation", "corr-test-document-mutation");
    }

    private static DocumentMutationContext mutationContext(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final String requestId,
            final String correlationId) {
        return new DocumentMutationContext(
                session,
                snapshot,
                AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(),
                NOW,
                requestId,
                correlationId,
                null);
    }

    private static DocumentMutationDocument document(
            final DocumentMutationDocumentKey key,
            final String body) {
        return documentWithFields(
                key,
                List.of(new DocumentMutationField(
                        FIELD_NAME,
                        DocumentMutationFieldType.TEXT,
                        body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8("metadata"));
    }

    private static DocumentMutationDocument documentWithFields(
            final DocumentMutationDocumentKey key,
            final List<DocumentMutationField> fields,
            final DocumentMetadata metadata) {
        return new DocumentMutationDocument(
                "external-validation",
                key,
                fields,
                metadata);
    }

    private static DocumentMutationDocumentKey key(final String value) {
        return new DocumentMutationDocumentKey(POLICY_ID, value.getBytes(StandardCharsets.UTF_8));
    }

    private static TermHash documentServerBackedKeyHash(
            final String keyPolicyId,
            final String materializationToken) {
        final byte[] preimage = DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(
                keyPolicyId,
                materializationToken);
        return new Fnv1aTermHashFunction().hash(
                DOCUMENT_KEY_HASH_ANCHOR,
                preimage,
                0,
                preimage.length);
    }

    private static Query exact(final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = new Fnv1aTermHashFunction().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return new ExactTermQuery(FieldTermKey.of(0, hash));
    }

    private static IndexCreateDescriptor descriptor(
            final String indexId,
            final Set<IndexCapability> capabilities,
            final List<IndexFieldDescriptor> fields,
            final IndexAuditPolicy auditPolicy,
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
                fields,
                auditPolicy,
                createOffline,
                false);
    }

    private static IndexFieldDescriptor field(final boolean multiValue, final boolean required) {
        return field(FIELD_NAME, 0, multiValue, required);
    }

    private static IndexFieldDescriptor field(
            final String fieldName,
            final int fieldId,
            final boolean multiValue,
            final boolean required) {
        return new IndexFieldDescriptor(
                fieldName,
                fieldId,
                IndexFieldType.TEXT,
                true,
                false,
                multiValue,
                required,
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

    private static Set<IndexCapability> requiredKeyCapabilities() {
        return EnumSet.of(
                IndexCapability.EXACT_SEARCH,
                IndexCapability.FULL_TEXT_SEARCH,
                IndexCapability.DELETE_BY_KEY,
                IndexCapability.DELETE_BY_QUERY,
                IndexCapability.DOCUMENT_KEY_REQUIRED);
    }

    private static Set<IndexCapability> optionalWithoutKeyResolverCapabilities() {
        return EnumSet.of(
                IndexCapability.EXACT_SEARCH,
                IndexCapability.FULL_TEXT_SEARCH,
                IndexCapability.DELETE_BY_QUERY);
    }

    private static Set<IndexCapability> optionalWithoutDeleteByQueryCapabilities() {
        return EnumSet.of(
                IndexCapability.EXACT_SEARCH,
                IndexCapability.FULL_TEXT_SEARCH,
                IndexCapability.DELETE_BY_KEY);
    }

    private static Set<IndexCapability> requiredKeyWithoutDeleteCapabilities() {
        return EnumSet.of(
                IndexCapability.EXACT_SEARCH,
                IndexCapability.FULL_TEXT_SEARCH,
                IndexCapability.DOCUMENT_KEY_REQUIRED);
    }

    private static Set<IndexCapability> auditCapabilities() {
        return ordinaryCapabilities();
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
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("PUBLIC", 1, List.of()),
                new CatalogIntegrityDescriptor("REVIEWED", 1, false, List.of()),
                new CatalogConflictDescriptor("none", "none"),
                new IndexAuthorizationDescriptor(
                        List.of(),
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
            SubjectSession session,
            IndexOperationContext indexContext,
            DocumentMutationContext mutationContext) {
    }

    private static final class DocumentMutationAuditSinkHolder {
        private static final org.egothor.server.internal.document.DocumentMutationAuditSink NO_OP =
                org.egothor.server.internal.document.DocumentMutationAuditSink.noOp();
        private static final org.egothor.server.internal.document.DocumentMutationAuditSink DURABLE_DROPPING =
                org.egothor.server.internal.document.DocumentMutationAuditSink.durable(event -> {
                });

        private DocumentMutationAuditSinkHolder() {
        }
    }
}

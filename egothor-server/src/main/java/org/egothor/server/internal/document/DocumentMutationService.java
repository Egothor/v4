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

package org.egothor.server.internal.document;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.KernelException;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.internal.identity.DocumentServerBackedIndexingAccess;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.resident.ResidentTankerKernel;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.AuthorizationOutcome;
import org.egothor.server.internal.authorization.AuthorizationRequest;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService;
import org.egothor.server.internal.index.IndexDocumentKeyPolicy;
import org.egothor.server.internal.index.IndexMutationAccess;
import org.egothor.server.internal.index.PhysicalIndexAccessDeniedException;
import org.egothor.server.internal.index.IndexMutationConfigView;
import org.egothor.server.internal.index.IndexMutationFieldView;
import org.egothor.server.internal.index.IndexMutationLease;

/**
 * Internal T11 document mutation service.
 *
 * <p>The service validates bounded document mutation requests against T10 index-local schema and
 * lifecycle state, authorizes every operation through T7, emits redacted T8-backed audit summaries
 * where index policy enables them, and invokes only public kernel mutation APIs. It does not open
 * indexes on demand, does not use resident internals, and does not store raw source documents.</p>
 */
public final class DocumentMutationService {

    private static final AnalyzerId DOCUMENT_KEY_HASH_ANCHOR = new AnalyzerId(0L, 0L, 0L, 0L);
    private static final String DOCUMENT_SERVER_DEFAULT_DOMAIN_PREFIX =
            DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_PREFIX
                    + DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN
                    + ':';

    private final IndexMutationAccess mutationAccess;
    private final IndexAuthorizationService authorizationService;
    private final DocumentMutationAuditSink auditSink;

    /**
     * Checks the exact T7 add and update decisions required by a public put/upsert stream before
     * its per-index transport gate is entered. This control-plane check loads only the catalog
     * authorization summary, never a kernel or index-local configuration. A false result must be
     * exposed only as a generic unavailable target; each record is authorized again against its
     * mutation lease to cover policy and lifecycle changes after this preflight.
     *
     * @param indexId physical target ID
     * @param context the same trusted context used by the downstream public mutation
     * @return {@code true} only if both current T7 operations allow this target
     */
    public boolean mayPutAtTarget(final String indexId, final DocumentMutationContext context) {
        Objects.requireNonNull(context, "context");
        final CatalogIndexRecord record;
        try {
            record = mutationAccess.authorizationSummary(indexId);
        } catch (final ServerCatalogFormatException | IllegalArgumentException | IllegalStateException exception) {
            return false;
        }
        return authorize(record, context, IndexOperation.INDEX_ADD_DOCUMENT, false).allowed()
                && authorize(record, context, IndexOperation.INDEX_UPDATE_DOCUMENT, false).allowed();
    }
    private final DocumentMutationLimits limits;
    private final Clock clock;
    private final Fnv1aTermHashFunction documentKeyHashFunction;

    /**
     * Creates a document mutation service with default limits.
     *
     * @param mutationAccess T10 mutation access bridge
     * @param authorizationService T7 authorization service
     * @param auditSink redacted mutation audit sink
     * @param clock deterministic service clock
     */
    public DocumentMutationService(
            final IndexMutationAccess mutationAccess,
            final IndexAuthorizationService authorizationService,
            final DocumentMutationAuditSink auditSink,
            final Clock clock) {
        this(
                mutationAccess,
                authorizationService,
                auditSink,
                DocumentMutationLimits.defaults(),
                clock);
    }

    /**
     * Creates a document mutation service with explicit limits.
     *
     * @param mutationAccess T10 mutation access bridge
     * @param authorizationService T7 authorization service
     * @param auditSink redacted mutation audit sink
     * @param limits named request limits
     * @param clock deterministic service clock
     */
    public DocumentMutationService(
            final IndexMutationAccess mutationAccess,
            final IndexAuthorizationService authorizationService,
            final DocumentMutationAuditSink auditSink,
            final DocumentMutationLimits limits,
            final Clock clock) {
        this.mutationAccess = Objects.requireNonNull(mutationAccess, "mutationAccess");
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.auditSink = auditSink;
        this.limits = Objects.requireNonNull(limits, "limits");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.documentKeyHashFunction = new Fnv1aTermHashFunction();
    }

    /**
     * Validates one put request using only generic, non-index-disclosing request bounds.
     *
     * <p>This method has no authorization context, so it intentionally avoids opening the target
     * index and does not inspect index-local schema, lifecycle state, ownership, or capabilities.
     * Precise index-specific validation is performed by the authorized mutation paths.</p>
     *
     * @param request put request
     * @return accepted validation result, or rejected result with a bounded generic reason
     */
    public DocumentMutationResult validateDocumentMutationRequest(final PutDocumentRequest request) {
        Objects.requireNonNull(request, "request");
        final ValidationResult validation = validateGenericDocuments(List.of(request.document()), true);
        if (!validation.accepted()) {
            return DocumentMutationResult.rejected(validation.reason());
        }
        return new DocumentMutationResult(
                DocumentMutationStatus.ACCEPTED,
                null,
                1L,
                0L,
                0L,
                0L,
                0L,
                List.of());
    }

    /**
     * Applies one public-kernel put/upsert mutation.
     *
     * @param request put request
     * @param context mutation context
     * @return bounded mutation result
     */
    public DocumentMutationResult putDocument(
            final PutDocumentRequest request,
            final DocumentMutationContext context) {
        Objects.requireNonNull(request, "request");
        final BulkDocumentMutationResult bulk = putDocumentsBulk(
                new BulkPutDocumentsRequest(request.indexId(), List.of(request.document())),
                context,
                true);
        return new DocumentMutationResult(
                bulk.status(),
                bulk.failureReason(),
                bulk.acceptedCount(),
                bulk.failedCount(),
                bulk.addedDocuments(),
                bulk.updatedDocuments(),
                bulk.deletedDocuments(),
                bulk.auditWarnings());
    }

    /**
     * Applies one trusted document-server-backed put/upsert mutation.
     *
     * <p>This method is reserved for backend-owned index-from-source orchestration after K11k has
     * constructed a trusted {@code ds:} document input. It preserves ordinary target-index
     * authorization, precommit audit, postcommit audit, schema validation, and lifecycle
     * preconditions, while allowing only the already-trusted document-server-backed key namespace.
     * Public mutation routes must continue to call {@link #putDocument(PutDocumentRequest,
     * DocumentMutationContext)} or {@link #putDocumentsBulk(BulkPutDocumentsRequest,
     * DocumentMutationContext)}.</p>
     *
     * @param indexId target index id
     * @param input trusted document input produced by K11k
     * @param context authenticated backend mutation context
     * @return bounded mutation result
     */
    public DocumentMutationResult putTrustedDocumentServerDocument(
            final String indexId,
            final DocumentInput input,
            final DocumentMutationContext context) {
        Objects.requireNonNull(input, "input");
        final DocumentMutationDocument document = toMutationDocument(input);
        final BulkDocumentMutationResult bulk = putDocumentsBulk(
                new BulkPutDocumentsRequest(indexId, List.of(document)),
                context,
                true);
        return new DocumentMutationResult(
                bulk.status(),
                bulk.failureReason(),
                bulk.acceptedCount(),
                bulk.failedCount(),
                bulk.addedDocuments(),
                bulk.updatedDocuments(),
                bulk.deletedDocuments(),
                bulk.auditWarnings());
    }

    /**
     * Applies a bounded public-kernel bulk put/upsert mutation.
     *
     * @param request bulk put request
     * @param context mutation context
     * @return bounded bulk mutation result
     */
    public BulkDocumentMutationResult putDocumentsBulk(
            final BulkPutDocumentsRequest request,
            final DocumentMutationContext context) {
        return putDocumentsBulk(request, context, true);
    }

    private BulkDocumentMutationResult putDocumentsBulk(
            final BulkPutDocumentsRequest request,
            final DocumentMutationContext context,
            final boolean allowDocumentServerBackedKey) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        final ValidationResult genericValidation = validateGenericDocuments(
                request.documents(),
                allowDocumentServerBackedKey);
        if (!genericValidation.accepted()) {
            return BulkDocumentMutationResult.rejected(genericValidation.reason(), request.documents().size());
        }
        IndexMutationConfigView activeConfig = null;
        boolean precommitComplete = false;
        try (IndexMutationLease lease = mutationAccess.openMutation(
                request.indexId(), context.session(), context.physicalExecutionPermit())) {
            final IndexMutationConfigView config = lease.config();
            activeConfig = config;
            final AuthorizationDecision addDecision = authorize(lease, context, IndexOperation.INDEX_ADD_DOCUMENT);
            if (addDecision.outcome() != AuthorizationOutcome.ALLOW) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "PUT_DOCUMENTS_BULK",
                        "DENY",
                        DocumentMutationFailureReason.UNAUTHORIZED.name(),
                        putSummaryPayload(request.documents()));
                return BulkDocumentMutationResult.rejected(
                        DocumentMutationFailureReason.UNAUTHORIZED,
                        request.documents().size());
            }
            final AuthorizationDecision updateDecision = authorize(lease, context, IndexOperation.INDEX_UPDATE_DOCUMENT);
            if (updateDecision.outcome() != AuthorizationOutcome.ALLOW) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "PUT_DOCUMENTS_BULK",
                        "DENY",
                        DocumentMutationFailureReason.UNAUTHORIZED.name(),
                        putSummaryPayload(request.documents()));
                return BulkDocumentMutationResult.rejected(
                        DocumentMutationFailureReason.UNAUTHORIZED,
                        request.documents().size());
            }
            final PreconditionResult precondition = preconditions(config, lease.kernel());
            if (!precondition.accepted()) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "PUT_DOCUMENTS_BULK",
                        "DENY",
                        precondition.reason().name(),
                        putSummaryPayload(request.documents()));
                return BulkDocumentMutationResult.rejected(precondition.reason(), request.documents().size());
            }
            final ValidationResult validation = validateDocuments(
                    config,
                    request.documents(),
                    null,
                    allowDocumentServerBackedKey);
            if (!validation.accepted()) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "PUT_DOCUMENTS_BULK",
                        "FAILURE",
                        validation.reason().name(),
                        putSummaryPayload(request.documents()));
                return BulkDocumentMutationResult.rejected(validation.reason(), request.documents().size());
            }
            final ArrayList<String> warnings = new ArrayList<>(1);
            if (request.documents().size() > limits.maxItemResultCount()) {
                warnings.add("ITEM_RESULTS_TRUNCATED");
            }
            if (!emitPrecommitIfEnabled(config, context, request.indexId(), "PUT_DOCUMENTS_BULK", payload(
                    "itemCount", Integer.toString(request.documents().size()),
                    "fieldCount", Integer.toString(totalFieldCount(request.documents())),
                    "payloadBytes", Long.toString(totalPayloadBytes(request.documents(), null))))) {
                return BulkDocumentMutationResult.rejected(
                        DocumentMutationFailureReason.AUDIT_PRECOMMIT_FAILED,
                        request.documents().size());
            }
            precommitComplete = true;
            final ArrayList<DocumentInput> inputs = new ArrayList<>(request.documents().size());
            for (final DocumentMutationDocument document : request.documents()) {
                inputs.add(toKernelDocument(document));
            }
            final DocumentKeyAddOrUpdateResult kernelResult =
                    lease.kernel().addOrUpdateDocumentsByDocumentKey(inputs);
            final DocumentMutationStatus status = kernelResult.replacedKeyCount() > 0L
                    ? DocumentMutationStatus.UPDATED
                    : DocumentMutationStatus.ADDED;
            emitPostcommitIfEnabled(
                    config,
                    context,
                    request.indexId(),
                    "PUT_DOCUMENTS_BULK",
                    "SUCCESS",
                    status.name(),
                    payload(
                            "itemCount", Long.toString(kernelResult.inputDocumentCount()),
                            "acceptedCount", Long.toString(kernelResult.inputDocumentCount()),
                            "updatedCount", Long.toString(kernelResult.replacedKeyCount()),
                            "deletedCount", Long.toString(kernelResult.deletedDocuments())),
                    warnings);
            return new BulkDocumentMutationResult(
                    status,
                    null,
                    acceptedItems(request.documents().size(), limits.maxItemResultCount()),
                    kernelResult.inputDocumentCount(),
                    0L,
                    kernelResult.addedDocuments(),
                    kernelResult.replacedKeyCount(),
                    kernelResult.deletedDocuments(),
                    List.copyOf(warnings));
        } catch (final PhysicalIndexAccessDeniedException exception) {
            return BulkDocumentMutationResult.rejected(
                    DocumentMutationFailureReason.UNAUTHORIZED, request.documents().size());
        } catch (final KernelException
                | UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            if (precommitComplete && activeConfig != null) {
                emitTerminalIfEnabled(
                        activeConfig,
                        context,
                        request.indexId(),
                        "PUT_DOCUMENTS_BULK",
                        "FAILURE",
                        DocumentMutationFailureReason.KERNEL_MUTATION_FAILED.name(),
                        putSummaryPayload(request.documents()));
            }
            return BulkDocumentMutationResult.rejected(
                    DocumentMutationFailureReason.KERNEL_MUTATION_FAILED,
                    request.documents().size());
        }
    }

    /**
     * Deletes live documents addressed by one user-supplied document key.
     *
     * @param request delete-by-key request
     * @param context mutation context
     * @return bounded mutation result
     */
    public DocumentMutationResult deleteDocumentByKey(
            final DeleteDocumentByKeyRequest request,
            final DocumentMutationContext context) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        final ValidationResult genericValidation = validateKey(request.documentKey());
        if (!genericValidation.accepted()) {
            return DocumentMutationResult.rejected(genericValidation.reason());
        }
        IndexMutationConfigView activeConfig = null;
        boolean precommitComplete = false;
        try (IndexMutationLease lease = mutationAccess.openMutation(
                request.indexId(), context.session(), context.physicalExecutionPermit())) {
            final IndexMutationConfigView config = lease.config();
            activeConfig = config;
            final AuthorizationDecision decision = authorize(lease, context, IndexOperation.INDEX_DELETE_DOCUMENT);
            if (decision.outcome() != AuthorizationOutcome.ALLOW) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENT_BY_KEY",
                        "DENY",
                        DocumentMutationFailureReason.UNAUTHORIZED.name(),
                        payload("itemCount", "1", "documentKey", "<redacted>"));
                return DocumentMutationResult.rejected(DocumentMutationFailureReason.UNAUTHORIZED);
            }
            final PreconditionResult precondition = preconditions(config, lease.kernel());
            if (!precondition.accepted()) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENT_BY_KEY",
                        "DENY",
                        precondition.reason().name(),
                        payload("itemCount", "1", "documentKey", "<redacted>"));
                return DocumentMutationResult.rejected(precondition.reason());
            }
            if (!config.kernelFeatures().deleteByDocumentKeySupported()) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENT_BY_KEY",
                        "DENY",
                        DocumentMutationFailureReason.KERNEL_API_GAP.name(),
                        payload("itemCount", "1", "documentKey", "<redacted>"));
                return DocumentMutationResult.rejected(DocumentMutationFailureReason.KERNEL_API_GAP);
            }
            final ValidationResult validation = validateKey(config, request.documentKey());
            if (!validation.accepted()) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENT_BY_KEY",
                        "FAILURE",
                        validation.reason().name(),
                        payload("itemCount", "1", "documentKey", "<redacted>"));
                return DocumentMutationResult.rejected(validation.reason());
            }
            final ArrayList<String> warnings = new ArrayList<>(1);
            if (!emitPrecommitIfEnabled(config, context, request.indexId(), "DELETE_DOCUMENT_BY_KEY", payload(
                    "itemCount", "1",
                    "documentKey", "<redacted>"))) {
                return DocumentMutationResult.rejected(DocumentMutationFailureReason.AUDIT_PRECOMMIT_FAILED);
            }
            precommitComplete = true;
            final long deleted = lease.kernel().deleteByDocumentKey(toKernelKey(request.documentKey()));
            final DocumentMutationStatus status = deleted == 0L
                    ? DocumentMutationStatus.NOT_FOUND
                    : DocumentMutationStatus.DELETED;
            emitPostcommitIfEnabled(
                    config,
                    context,
                    request.indexId(),
                    "DELETE_DOCUMENT_BY_KEY",
                    "SUCCESS",
                    status.name(),
                    payload("deletedCount", Long.toString(deleted), "documentKey", "<redacted>"),
                    warnings);
            return new DocumentMutationResult(status, null, 1L, 0L, 0L, 0L, deleted, List.copyOf(warnings));
        } catch (final PhysicalIndexAccessDeniedException exception) {
            return DocumentMutationResult.rejected(DocumentMutationFailureReason.UNAUTHORIZED);
        } catch (final KernelException
                | UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            if (precommitComplete && activeConfig != null) {
                emitTerminalIfEnabled(
                        activeConfig,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENT_BY_KEY",
                        "FAILURE",
                        DocumentMutationFailureReason.KERNEL_MUTATION_FAILED.name(),
                        payload("itemCount", "1", "documentKey", "<redacted>"));
            }
            return DocumentMutationResult.failed(DocumentMutationFailureReason.KERNEL_MUTATION_FAILED);
        }
    }

    /**
     * Deletes documents selected by a public kernel query object.
     *
     * @param request delete-by-query request
     * @param context mutation context
     * @return bounded mutation result
     */
    public DocumentMutationResult deleteDocumentsByQuery(
            final DeleteDocumentsByQueryRequest request,
            final DocumentMutationContext context) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        final DocumentMutationFailureReason queryBoundsFailure =
                DocumentMutationQueryBounds.validate(request.query(), limits);
        if (queryBoundsFailure != null) {
            return DocumentMutationResult.rejected(queryBoundsFailure);
        }
        IndexMutationConfigView activeConfig = null;
        boolean precommitComplete = false;
        try (IndexMutationLease lease = mutationAccess.openMutation(
                request.indexId(), context.session(), context.physicalExecutionPermit())) {
            final IndexMutationConfigView config = lease.config();
            activeConfig = config;
            final AuthorizationDecision decision = authorize(lease, context, IndexOperation.INDEX_DELETE_BY_QUERY);
            if (decision.outcome() != AuthorizationOutcome.ALLOW) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENTS_BY_QUERY",
                        "DENY",
                        DocumentMutationFailureReason.UNAUTHORIZED.name(),
                        queryPayload());
                return DocumentMutationResult.rejected(DocumentMutationFailureReason.UNAUTHORIZED);
            }
            final PreconditionResult precondition = preconditions(config, lease.kernel());
            if (!precondition.accepted()) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENTS_BY_QUERY",
                        "DENY",
                        precondition.reason().name(),
                        queryPayload());
                return DocumentMutationResult.rejected(precondition.reason());
            }
            if (!config.kernelFeatures().deleteByQuerySupported()) {
                emitTerminalIfEnabled(
                        config,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENTS_BY_QUERY",
                        "DENY",
                        DocumentMutationFailureReason.KERNEL_API_GAP.name(),
                        queryPayload());
                return DocumentMutationResult.rejected(DocumentMutationFailureReason.KERNEL_API_GAP);
            }
            final ArrayList<String> warnings = new ArrayList<>(1);
            if (!emitPrecommitIfEnabled(config, context, request.indexId(), "DELETE_DOCUMENTS_BY_QUERY", queryPayload())) {
                return DocumentMutationResult.rejected(DocumentMutationFailureReason.AUDIT_PRECOMMIT_FAILED);
            }
            precommitComplete = true;
            final long deleted = lease.kernel().deleteByQuery(request.query());
            final DocumentMutationStatus status = deleted == 0L
                    ? DocumentMutationStatus.NOT_FOUND
                    : DocumentMutationStatus.DELETED;
            emitPostcommitIfEnabled(
                    config,
                    context,
                    request.indexId(),
                    "DELETE_DOCUMENTS_BY_QUERY",
                    "SUCCESS",
                    status.name(),
                    payload("deletedCount", Long.toString(deleted), "query", "<redacted-query>"),
                    warnings);
            return new DocumentMutationResult(status, null, 1L, 0L, 0L, 0L, deleted, List.copyOf(warnings));
        } catch (final PhysicalIndexAccessDeniedException exception) {
            return DocumentMutationResult.rejected(DocumentMutationFailureReason.UNAUTHORIZED);
        } catch (final KernelException
                | UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            if (precommitComplete && activeConfig != null) {
                emitTerminalIfEnabled(
                        activeConfig,
                        context,
                        request.indexId(),
                        "DELETE_DOCUMENTS_BY_QUERY",
                        "FAILURE",
                        DocumentMutationFailureReason.KERNEL_MUTATION_FAILED.name(),
                        queryPayload());
            }
            return DocumentMutationResult.failed(DocumentMutationFailureReason.KERNEL_MUTATION_FAILED);
        }
    }

    private ValidationResult validateDocuments(
            final IndexMutationConfigView config,
            final List<DocumentMutationDocument> documents,
            final Query query,
            final boolean allowDocumentServerBackedKey) {
        final ValidationResult genericResult = validateGenericDocuments(documents, allowDocumentServerBackedKey);
        if (!genericResult.accepted()) {
            return genericResult;
        }
        final long totalBytes = totalPayloadBytes(documents, query);
        if (totalBytes > limits.maxTotalMutationRequestBytes()) {
            return ValidationResult.rejected(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE);
        }
        final HashMap<String, IndexMutationFieldView> schema = new HashMap<>(config.fields().size());
        for (final IndexMutationFieldView field : config.fields()) {
            schema.put(field.fieldName(), field);
        }
        final HashMap<String, Integer> fieldCounts = new HashMap<>();
        for (final DocumentMutationDocument document : documents) {
            fieldCounts.clear();
            final ValidationResult keyResult = validateDocumentKeyPolicy(config, document, allowDocumentServerBackedKey);
            if (!keyResult.accepted()) {
                return keyResult;
            }
            for (final DocumentMutationField field : document.fields()) {
                final IndexMutationFieldView schemaField = schema.get(field.fieldName());
                if (schemaField == null) {
                    return ValidationResult.rejected(DocumentMutationFailureReason.FIELD_NOT_ALLOWED);
                }
                if (!schemaField.fieldType().equals(field.fieldType().name())) {
                    return ValidationResult.rejected(DocumentMutationFailureReason.FIELD_TYPE_MISMATCH);
                }
                final int count = fieldCounts.getOrDefault(field.fieldName(), Integer.valueOf(0)).intValue() + 1;
                fieldCounts.put(field.fieldName(), Integer.valueOf(count));
                if (count > 1 && !schemaField.multiValue()) {
                    return ValidationResult.rejected(DocumentMutationFailureReason.VALIDATION_FAILED);
                }
            }
            for (final IndexMutationFieldView schemaField : config.fields()) {
                if (schemaField.required() && !fieldCounts.containsKey(schemaField.fieldName())) {
                    return ValidationResult.rejected(DocumentMutationFailureReason.VALIDATION_FAILED);
                }
            }
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateGenericDocuments(
            final List<DocumentMutationDocument> documents,
            final boolean allowDocumentServerBackedKey) {
        if (documents.size() > limits.maxDocumentsPerBulkRequest()) {
            return ValidationResult.rejected(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE);
        }
        final long totalBytes = totalPayloadBytes(documents, null);
        if (totalBytes > limits.maxTotalMutationRequestBytes()) {
            return ValidationResult.rejected(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE);
        }
        for (final DocumentMutationDocument document : documents) {
            if (document.documentKey() == null && document.metadata() == null) {
                return ValidationResult.rejected(DocumentMutationFailureReason.VALIDATION_FAILED);
            }
            if (document.documentKey() != null) {
                final ValidationResult keyResult = validateKey(document.documentKey(), allowDocumentServerBackedKey);
                if (!keyResult.accepted()) {
                    return keyResult;
                }
            }
            if (document.fields().size() > limits.maxFieldsPerDocument()) {
                return ValidationResult.rejected(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE);
            }
            for (final DocumentMutationField field : document.fields()) {
                if (utf8Bytes(field.fieldName()) > limits.maxFieldNameBytes()
                        || field.value().length > limits.maxFieldValueBytes()) {
                    return ValidationResult.rejected(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE);
                }
            }
            if (document.metadata() != null && document.metadata().payloadLength() > limits.maxMetadataBytes()) {
                return ValidationResult.rejected(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE);
            }
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateDocumentKeyPolicy(
            final IndexMutationConfigView config,
            final DocumentMutationDocument document,
            final boolean allowDocumentServerBackedKey) {
        if (config.documentKeyPolicy() == IndexDocumentKeyPolicy.REQUIRED && !document.hasDocumentKey()) {
            return ValidationResult.rejected(DocumentMutationFailureReason.DOCUMENT_KEY_REQUIRED);
        }
        if (document.documentKey() != null) {
            if (!config.keyedMutationResolverSupported()) {
                return ValidationResult.rejected(DocumentMutationFailureReason.CAPABILITY_DISABLED);
            }
            return validateKey(config, document.documentKey(), allowDocumentServerBackedKey);
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateKey(final DocumentMutationDocumentKey key) {
        return validateKey(key, false);
    }

    private ValidationResult validateKey(
            final DocumentMutationDocumentKey key,
            final boolean allowDocumentServerBackedKey) {
        final byte[] normalizedKeyBytes = key.normalizedKeyBytes();
        if (normalizedKeyBytes.length > limits.maxDocumentKeyBytes()) {
            return ValidationResult.rejected(DocumentMutationFailureReason.PAYLOAD_TOO_LARGE);
        }
        if (DocumentKey.hasDocumentServerBackedIndexingPrefix(normalizedKeyBytes)) {
            if (!allowDocumentServerBackedKey) {
                return ValidationResult.rejected(DocumentMutationFailureReason.VALIDATION_FAILED);
            }
            try {
                documentServerBackedMaterializationToken(normalizedKeyBytes);
            } catch (final IllegalArgumentException exception) {
                return ValidationResult.rejected(DocumentMutationFailureReason.VALIDATION_FAILED);
            }
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateKey(
            final IndexMutationConfigView config,
            final DocumentMutationDocumentKey key) {
        return validateKey(config, key, false);
    }

    private ValidationResult validateKey(
            final IndexMutationConfigView config,
            final DocumentMutationDocumentKey key,
            final boolean allowDocumentServerBackedKey) {
        if (!config.documentKeyPolicyId().equals(key.keyPolicyId())) {
            return ValidationResult.rejected(DocumentMutationFailureReason.VALIDATION_FAILED);
        }
        return validateKey(key, allowDocumentServerBackedKey);
    }

    private PreconditionResult preconditions(
            final IndexMutationConfigView config,
            final ResidentTankerKernel kernel) {
        if (config.state() == CatalogIndexState.ARCHIVED) {
            return PreconditionResult.rejected(DocumentMutationFailureReason.INDEX_ARCHIVED);
        }
        if (config.state() == CatalogIndexState.OFFLINE) {
            if (config.offlineReason() != null
                    && ("KERNEL_API_GAP".equals(config.offlineReason().name())
                    || "UNSUPPORTED_DERIVATION".equals(config.offlineReason().name()))) {
                return PreconditionResult.rejected(DocumentMutationFailureReason.KERNEL_API_GAP);
            }
            if ("owner-unassigned".equals(config.ownerSubjectId())) {
                return PreconditionResult.rejected(DocumentMutationFailureReason.OWNER_UNASSIGNED);
            }
            return PreconditionResult.rejected(DocumentMutationFailureReason.INDEX_OFFLINE);
        }
        if ("owner-unassigned".equals(config.ownerSubjectId())) {
            return PreconditionResult.rejected(DocumentMutationFailureReason.OWNER_UNASSIGNED);
        }
        if (config.state() != CatalogIndexState.OPEN || kernel == null) {
            return PreconditionResult.rejected(DocumentMutationFailureReason.INDEX_NOT_OPEN);
        }
        return PreconditionResult.ok();
    }

    private AuthorizationDecision authorize(
            final IndexMutationLease lease,
            final DocumentMutationContext context,
            final IndexOperation operation) {
        return authorize(lease.catalogRecord(), context, operation, true);
    }

    private AuthorizationDecision authorize(
            final CatalogIndexRecord record,
            final DocumentMutationContext context,
            final IndexOperation operation,
            final boolean physicalExecution) {
        if (physicalExecution && (context.physicalExecutionPermit() != null
                && !context.physicalExecutionPermit().validFor(record, context.session(), clock.instant())
                || context.physicalExecutionPermit() == null
                    && record.security().authorization().conflictPolicy().enabled())) {
            return new AuthorizationDecision(AuthorizationOutcome.HIDE,
                    org.egothor.server.internal.authorization.AuthorizationReasonCode.CHINESE_WALL_DENIED,
                    List.of(), null, "physical-conflict-denied");
        }
        final DocumentMutationTrustContext trust = context.trustContext();
        return authorizationService.authorize(new AuthorizationRequest(
                context.session(),
                context.identitySnapshot(),
                record,
                operation,
                context.requestedAt(),
                context.authenticationContext(),
                trust.sourceClassificationRank(),
                trust.sourceIntegrityRank(),
                trust.trustedWriteContext(),
                trust.trustedIngestContext(),
                trust.ingestTrustProfile(),
                context.conflictContext(),
                context.requestId()));
    }

    private DocumentInput toKernelDocument(final DocumentMutationDocument document) {
        final List<DocumentField> kernelFields = toKernelFields(document.fields());
        if (document.documentKey() != null && isDocumentServerBackedKey(document.documentKey())) {
            final String materializationToken = documentServerBackedMaterializationToken(
                    document.documentKey().normalizedKeyBytes());
            return DocumentServerBackedIndexingAccess.documentInput(
                    document.externalId(),
                    kernelFields,
                    toDocumentServerBackedKernelKey(document.documentKey().keyPolicyId(), materializationToken),
                    materializationToken);
        }
        if (document.documentKey() != null && document.metadata() != null) {
            return DocumentInput.withDocumentKeyAndMetadata(
                    document.externalId(),
                    kernelFields,
                    toKernelKey(document.documentKey()),
                    document.metadata());
        }
        if (document.documentKey() != null) {
            return DocumentInput.withDocumentKey(
                    document.externalId(),
                    kernelFields,
                    toKernelKey(document.documentKey()));
        }
        return DocumentInput.withDocumentMetadata(
                document.externalId(),
                kernelFields,
                document.metadata());
    }

    private DocumentMutationDocument toMutationDocument(final DocumentInput input) {
        final ArrayList<DocumentMutationField> fields = new ArrayList<>(input.fields().size());
        for (final DocumentField field : input.fields()) {
            fields.add(new DocumentMutationField(
                    field.fieldName(),
                    DocumentMutationFieldType.TEXT,
                    field.value()));
        }
        final DocumentMutationDocumentKey key = input.hasDocumentKey()
                ? new DocumentMutationDocumentKey(
                        input.documentKey().keyPolicyId(),
                        input.documentKey().copyNormalizedKeyBytes())
                : null;
        final DocumentMetadata metadata = input.hasMetadata() ? input.metadata() : null;
        return new DocumentMutationDocument(input.externalId(), key, fields, metadata);
    }

    private List<DocumentField> toKernelFields(final List<DocumentMutationField> fields) {
        final ArrayList<DocumentField> result = new ArrayList<>(fields.size());
        for (final DocumentMutationField field : fields) {
            result.add(new DocumentField(field.fieldName(), field.value()));
        }
        return List.copyOf(result);
    }

    private DocumentKey toKernelKey(final DocumentMutationDocumentKey key) {
        final byte[] normalized = key.normalizedKeyBytes();
        if (DocumentKey.hasDocumentServerBackedIndexingPrefix(normalized)) {
            return toDocumentServerBackedKernelKey(
                    key.keyPolicyId(),
                    documentServerBackedMaterializationToken(normalized));
        }
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(key.keyPolicyId(), normalized);
        final TermHash hash = documentKeyHashFunction.hash(
                DOCUMENT_KEY_HASH_ANCHOR,
                preimage,
                0,
                preimage.length);
        return DocumentKey.of(key.keyPolicyId(), normalized, hash);
    }

    private DocumentKey toDocumentServerBackedKernelKey(
            final String keyPolicyId,
            final String materializationToken) {
        final byte[] preimage = DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(
                keyPolicyId,
                materializationToken);
        final TermHash hash = documentKeyHashFunction.hash(
                DOCUMENT_KEY_HASH_ANCHOR,
                preimage,
                0,
                preimage.length);
        return DocumentServerBackedIndexingAccess.documentKey(keyPolicyId, materializationToken, hash);
    }

    private static boolean isDocumentServerBackedKey(final DocumentMutationDocumentKey key) {
        return DocumentKey.hasDocumentServerBackedIndexingPrefix(key.normalizedKeyBytes());
    }

    private static String documentServerBackedMaterializationToken(final byte[] normalized) {
        final byte[] prefix = DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_PREFIX.getBytes(StandardCharsets.US_ASCII);
        final String normalizedText = new String(normalized, StandardCharsets.US_ASCII);
        final int tokenOffset;
        if (normalizedText.startsWith(DOCUMENT_SERVER_DEFAULT_DOMAIN_PREFIX)) {
            tokenOffset = DOCUMENT_SERVER_DEFAULT_DOMAIN_PREFIX.length();
        } else if (normalized.length == prefix.length + DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH) {
            tokenOffset = prefix.length;
        } else {
            throw new IllegalArgumentException("Document-server-backed document key has invalid length.");
        }
        if (normalizedText.length() != tokenOffset + DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH) {
            throw new IllegalArgumentException("Document-server-backed document key has invalid length.");
        }
        final String token = normalizedText.substring(
                tokenOffset,
                tokenOffset + DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH);
        for (int index = 0; index < token.length(); index++) {
            final char character = token.charAt(index);
            if (!((character >= '0' && character <= '9') || (character >= 'a' && character <= 'f'))) {
                throw new IllegalArgumentException("Document-server-backed document key token is malformed.");
            }
        }
        return token;
    }

    private boolean shouldAuditMutation(final IndexMutationConfigView config, final String operation) {
        return switch (operation) {
            case "PUT_DOCUMENTS_BULK" -> config.auditPolicy().auditDocumentAdds()
                    || config.auditPolicy().auditDocumentUpdates()
                    || config.auditPolicy().auditIndexingDetails();
            case "DELETE_DOCUMENT_BY_KEY", "DELETE_DOCUMENTS_BY_QUERY" ->
                    config.auditPolicy().auditDocumentDeletes();
            default -> false;
        };
    }

    private boolean emitPrecommitIfEnabled(
            final IndexMutationConfigView config,
            final DocumentMutationContext context,
            final String indexId,
            final String operation,
            final Map<String, String> payload) {
        if (!shouldAuditMutation(config, operation)) {
            return true;
        }
        if (!durableAuditSinkAvailable()) {
            return false;
        }
        try {
            auditSink.record(new DocumentMutationAuditEvent(
                    clock.instant(),
                    context.requestId(),
                    context.correlationId(),
                    context.session().subjectId(),
                    indexId,
                    operation,
                    "SUCCESS",
                    "PRECOMMIT",
                    safePayload(payload)));
            return true;
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            return false;
        }
    }

    private void emitTerminalIfEnabled(
            final IndexMutationConfigView config,
            final DocumentMutationContext context,
            final String indexId,
            final String operation,
            final String outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        if (!shouldAuditMutation(config, operation)) {
            return;
        }
        if (!durableAuditSinkAvailable()) {
            return;
        }
        try {
            auditSink.record(new DocumentMutationAuditEvent(
                    clock.instant(),
                    context.requestId(),
                    context.correlationId(),
                    context.session().subjectId(),
                    indexId,
                    operation,
                    outcome,
                    reasonCode,
                    safePayload(payload)));
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreTerminalAuditFailure(exception);
        }
    }

    private void emitPostcommitIfEnabled(
            final IndexMutationConfigView config,
            final DocumentMutationContext context,
            final String indexId,
            final String operation,
            final String outcome,
            final String reasonCode,
            final Map<String, String> payload,
            final List<String> warnings) {
        if (!shouldAuditMutation(config, operation)) {
            return;
        }
        if (!durableAuditSinkAvailable()) {
            warnings.add("POSTCOMMIT_AUDIT_FAILED");
            return;
        }
        try {
            auditSink.record(new DocumentMutationAuditEvent(
                    clock.instant(),
                    context.requestId(),
                    context.correlationId(),
                    context.session().subjectId(),
                    indexId,
                    operation,
                    outcome,
                    reasonCode,
                    safePayload(payload)));
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            warnings.add("POSTCOMMIT_AUDIT_FAILED");
        }
    }

    private static Map<String, String> safePayload(final Map<String, String> payload) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        for (final Map.Entry<String, String> entry : payload.entrySet()) {
            final String key = DocumentMutationDocumentKey.requireText(entry.getKey(), "payloadKey", 64);
            final String value = DocumentMutationDocumentKey.requireText(entry.getValue(), "payloadValue", 128);
            result.put(key, value);
        }
        return Map.copyOf(result);
    }

    private boolean durableAuditSinkAvailable() {
        return auditSink != null && auditSink.mode() == DocumentMutationAuditSinkMode.DURABLE;
    }

    private static void ignoreTerminalAuditFailure(final RuntimeException exception) {
        Objects.requireNonNull(exception, "exception");
    }

    private static Map<String, String> queryPayload() {
        return payload("query", "<redacted-query>");
    }

    private static Map<String, String> putSummaryPayload(final List<DocumentMutationDocument> documents) {
        return payload(
                "itemCount", Integer.toString(documents.size()),
                "fieldCount", Integer.toString(totalFieldCount(documents)),
                "payloadBytes", Long.toString(totalPayloadBytes(documents, null)));
    }

    private static Map<String, String> payload(
            final String key1,
            final String value1) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        result.put(key1, value1);
        return Map.copyOf(result);
    }

    private static Map<String, String> payload(
            final String key1,
            final String value1,
            final String key2,
            final String value2) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        result.put(key1, value1);
        result.put(key2, value2);
        return Map.copyOf(result);
    }

    private static Map<String, String> payload(
            final String key1,
            final String value1,
            final String key2,
            final String value2,
            final String key3,
            final String value3) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        result.put(key1, value1);
        result.put(key2, value2);
        result.put(key3, value3);
        return Map.copyOf(result);
    }

    private static Map<String, String> payload(
            final String key1,
            final String value1,
            final String key2,
            final String value2,
            final String key3,
            final String value3,
            final String key4,
            final String value4) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        result.put(key1, value1);
        result.put(key2, value2);
        result.put(key3, value3);
        result.put(key4, value4);
        return Map.copyOf(result);
    }

    private static List<DocumentMutationItemResult> acceptedItems(final int count, final int maxItemResultCount) {
        final int resultCount = Math.min(count, maxItemResultCount);
        final ArrayList<DocumentMutationItemResult> result = new ArrayList<>(resultCount);
        for (int index = 0; index < resultCount; index++) {
            result.add(new DocumentMutationItemResult(index, DocumentMutationStatus.ACCEPTED, null));
        }
        return List.copyOf(result);
    }

    private static int totalFieldCount(final List<DocumentMutationDocument> documents) {
        int count = 0;
        for (final DocumentMutationDocument document : documents) {
            count += document.fields().size();
        }
        return count;
    }

    private static long totalPayloadBytes(final List<DocumentMutationDocument> documents, final Query query) {
        long total = query == null ? 0L : 64L;
        for (final DocumentMutationDocument document : documents) {
            total += utf8Bytes(document.externalId());
            if (document.documentKey() != null) {
                total += utf8Bytes(document.documentKey().keyPolicyId());
                total += document.documentKey().normalizedKeyBytes().length;
            }
            if (document.metadata() != null) {
                total += document.metadata().payloadLength();
            }
            for (final DocumentMutationField field : document.fields()) {
                total += utf8Bytes(field.fieldName());
                total += field.value().length;
            }
        }
        return total;
    }

    private static int utf8Bytes(final String value) {
        return value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    private record ValidationResult(boolean accepted, DocumentMutationFailureReason reason) {
        static ValidationResult ok() {
            return new ValidationResult(true, null);
        }

        static ValidationResult rejected(final DocumentMutationFailureReason reason) {
            return new ValidationResult(false, reason);
        }
    }

    private record PreconditionResult(boolean accepted, DocumentMutationFailureReason reason) {
        static PreconditionResult ok() {
            return new PreconditionResult(true, null);
        }

        static PreconditionResult rejected(final DocumentMutationFailureReason reason) {
            return new PreconditionResult(false, reason);
        }
    }
}

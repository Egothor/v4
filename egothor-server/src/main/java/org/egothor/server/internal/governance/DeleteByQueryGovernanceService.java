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

package org.egothor.server.internal.governance;

import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.AuthorizationOutcome;
import org.egothor.server.internal.authorization.AuthorizationRequest;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.document.DeleteDocumentsByQueryRequest;
import org.egothor.server.internal.document.DocumentMutationAuditEvent;
import org.egothor.server.internal.document.DocumentMutationAuditSink;
import org.egothor.server.internal.document.DocumentMutationAuditSinkMode;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationFailureReason;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.document.DocumentMutationStatus;
import org.egothor.server.internal.document.DocumentMutationTrustContext;
import org.egothor.server.internal.index.IndexMutationAccess;

/**
 * Internal T13 delete-by-query governance service.
 *
 * <p>The service performs the governance authorization step for the dedicated
 * {@link IndexOperation#INDEX_DELETE_BY_QUERY} operation using a non-disclosing catalog summary,
 * emits a redacted denial audit when configured delete audit requires it, and delegates the actual
 * all-or-fail destructive mutation to the existing T11 {@link DocumentMutationService}. It does not
 * implement dry-run execution, confirmation-token workflows, maximum-deleted-count emulation,
 * partial stop-after-N deletion, HTTP/OpenAPI transport, source-document storage, query parsing, or
 * kernel-internal deletion logic.</p>
 */
public final class DeleteByQueryGovernanceService {

    private static final String OPERATION = "DELETE_DOCUMENTS_BY_QUERY";

    private final IndexMutationAccess mutationAccess;
    private final IndexAuthorizationService authorizationService;
    private final DocumentMutationService mutationService;
    private final DocumentMutationAuditSink auditSink;
    private final Clock clock;

    /**
     * Creates a governance service over the existing T10/T11 mutation path.
     *
     * @param mutationAccess T10 mutation access bridge
     * @param authorizationService T7 authorization service
     * @param mutationService T11 mutation service used for the public-kernel delete
     * @param auditSink redacted mutation/governance audit sink
     * @param clock deterministic service clock
     */
    public DeleteByQueryGovernanceService(
            final IndexMutationAccess mutationAccess,
            final IndexAuthorizationService authorizationService,
            final DocumentMutationService mutationService,
            final DocumentMutationAuditSink auditSink,
            final Clock clock) {
        this.mutationAccess = Objects.requireNonNull(mutationAccess, "mutationAccess");
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.mutationService = Objects.requireNonNull(mutationService, "mutationService");
        this.auditSink = auditSink;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Validates a governance request without inspecting index-local state.
     *
     * @param request governance request
     * @return accepted validation result
     */
    public DeleteByQueryGovernanceResult validateDeleteByQueryRequest(
            final DeleteByQueryGovernanceRequest request) {
        Objects.requireNonNull(request, "request");
        return DeleteByQueryGovernanceResult.accepted();
    }

    /**
     * Checks the exact current T7 delete-by-query decision before a transport write gate is
     * entered. It reads only the catalog authorization summary. A denial emits the same bounded
     * preauthorization audit as execution when configured, and callers must return a generic
     * unavailable target without exposing per-index gate state. Execution repeats T7 after the
     * gate to cover concurrent policy changes.
     *
     * @param indexId physical target ID
     * @param context authenticated mutation context used for subsequent execution
     * @return {@code true} only when the current T7 decision allows this target
     */
    public boolean mayDeleteByQueryAtTarget(final String indexId, final DocumentMutationContext context) {
        Objects.requireNonNull(context, "context");
        final CatalogIndexRecord summary;
        try {
            summary = mutationAccess.authorizationSummary(indexId);
        } catch (final UncheckedIOException
                | ServerCatalogFormatException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreGovernanceException(exception);
            return false;
        }
        if (authorize(summary, context).outcome() == AuthorizationOutcome.ALLOW) {
            return true;
        }
        emitPreAuthorizationDenyIfEnabled(indexId, context);
        return false;
    }

    /**
     * Executes one governed all-or-fail delete-by-query operation.
     *
     * @param request governance request
     * @param context mutation context carrying T7 and audit correlation data
     * @return aggregate-only governance result
     */
    public DeleteByQueryGovernanceResult deleteByQuery(
            final DeleteByQueryGovernanceRequest request,
            final DocumentMutationContext context) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        final CatalogIndexRecord authorizationSummary;
        try {
            authorizationSummary = mutationAccess.authorizationSummary(request.indexId());
        } catch (final UncheckedIOException
                | ServerCatalogFormatException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreGovernanceException(exception);
            return DeleteByQueryGovernanceResult.rejected(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED);
        }
        final AuthorizationDecision decision = authorize(authorizationSummary, context);
        if (decision.outcome() != AuthorizationOutcome.ALLOW) {
            if (!emitPreAuthorizationDenyIfEnabled(request.indexId(), context)) {
                return DeleteByQueryGovernanceResult.rejected(
                        DeleteByQueryGovernanceFailureReason.AUDIT_PRECOMMIT_FAILED);
            }
            return DeleteByQueryGovernanceResult.rejected(DeleteByQueryGovernanceFailureReason.UNAUTHORIZED);
        }
        final DocumentMutationResult delegated = mutationService.deleteDocumentsByQuery(
                new DeleteDocumentsByQueryRequest(request.indexId(), request.query()),
                context);
        return fromMutationResult(delegated);
    }

    private AuthorizationDecision authorize(
            final CatalogIndexRecord index,
            final DocumentMutationContext context) {
        final DocumentMutationTrustContext trust = context.trustContext();
        return authorizationService.authorize(new AuthorizationRequest(
                context.session(),
                context.identitySnapshot(),
                index,
                IndexOperation.INDEX_DELETE_BY_QUERY,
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

    private boolean emitPreAuthorizationDenyIfEnabled(
            final String indexId,
            final DocumentMutationContext context) {
        final boolean auditEnabled;
        try {
            auditEnabled = mutationAccess.documentDeleteAuditEnabled(indexId);
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreGovernanceException(exception);
            return false;
        }
        if (!auditEnabled) {
            return true;
        }
        if (auditSink == null || auditSink.mode() != DocumentMutationAuditSinkMode.DURABLE) {
            return false;
        }
        try {
            auditSink.record(new DocumentMutationAuditEvent(
                    clock.instant(),
                    context.requestId(),
                    context.correlationId(),
                    context.session().subjectId(),
                    indexId,
                    OPERATION,
                    "DENY",
                    DeleteByQueryGovernanceFailureReason.UNAUTHORIZED.name(),
                    Map.of("query", "<redacted-query>")));
            return true;
        } catch (final UncheckedIOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException exception) {
            ignoreGovernanceException(exception);
            return false;
        }
    }

    private static DeleteByQueryGovernanceResult fromMutationResult(final DocumentMutationResult result) {
        final DeleteByQueryGovernanceStatus status = switch (result.status()) {
            case DELETED -> DeleteByQueryGovernanceStatus.DELETED;
            case NOT_FOUND -> DeleteByQueryGovernanceStatus.NOT_FOUND;
            case REJECTED -> DeleteByQueryGovernanceStatus.REJECTED;
            case FAILED -> DeleteByQueryGovernanceStatus.FAILED;
            default -> DeleteByQueryGovernanceStatus.MUTATED;
        };
        if (result.failureReason() != null) {
            return new DeleteByQueryGovernanceResult(
                    status,
                    mapFailure(result.failureReason()),
                    0L,
                    result.auditWarnings());
        }
        return new DeleteByQueryGovernanceResult(
                status,
                null,
                result.deletedDocuments(),
                List.copyOf(result.auditWarnings()));
    }

    private static DeleteByQueryGovernanceFailureReason mapFailure(final DocumentMutationFailureReason reason) {
        return switch (reason) {
            case INDEX_NOT_OPEN -> DeleteByQueryGovernanceFailureReason.INDEX_NOT_OPEN;
            case INDEX_OFFLINE -> DeleteByQueryGovernanceFailureReason.INDEX_OFFLINE;
            case INDEX_ARCHIVED -> DeleteByQueryGovernanceFailureReason.INDEX_ARCHIVED;
            case OWNER_UNASSIGNED -> DeleteByQueryGovernanceFailureReason.OWNER_UNASSIGNED;
            case UNAUTHORIZED -> DeleteByQueryGovernanceFailureReason.UNAUTHORIZED;
            case VALIDATION_FAILED, DOCUMENT_KEY_REQUIRED, FIELD_NOT_ALLOWED, FIELD_TYPE_MISMATCH ->
                    DeleteByQueryGovernanceFailureReason.VALIDATION_FAILED;
            case PAYLOAD_TOO_LARGE -> DeleteByQueryGovernanceFailureReason.PAYLOAD_TOO_LARGE;
            case CAPABILITY_DISABLED -> DeleteByQueryGovernanceFailureReason.CAPABILITY_DISABLED;
            case KERNEL_API_GAP -> DeleteByQueryGovernanceFailureReason.KERNEL_API_GAP;
            case KERNEL_MUTATION_FAILED -> DeleteByQueryGovernanceFailureReason.KERNEL_MUTATION_FAILED;
            case AUDIT_PRECOMMIT_FAILED -> DeleteByQueryGovernanceFailureReason.AUDIT_PRECOMMIT_FAILED;
        };
    }

    private static void ignoreGovernanceException(final RuntimeException exception) {
        Objects.requireNonNull(exception, "exception");
    }
}

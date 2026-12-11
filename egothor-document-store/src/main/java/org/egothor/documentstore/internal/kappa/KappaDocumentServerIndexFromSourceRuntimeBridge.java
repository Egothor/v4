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

package org.egothor.documentstore.internal.kappa;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.security.BellLaPadulaPolicy;
import org.egothor.documentstore.security.BellLaPadulaReadRule;
import org.egothor.documentstore.security.BellLaPadulaWriteRule;
import org.egothor.documentstore.security.BibaPolicy;
import org.egothor.documentstore.security.BibaReadRule;
import org.egothor.documentstore.security.BibaWriteRule;
import org.egothor.documentstore.security.DocumentSecurityCompartmentRule;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.internal.identity.DocumentServerBackedIndexingAccess;
import org.egothor.kernel.api.query.SearchHit;

/**
 * Unexported bridge from the public K11k index-from-source facade to package-internal K11g/K11e
 * operations.
 *
 * <p>The class is public only so the exported facade package in this module can call it. The JPMS
 * module does not export this package. The bridge validates document-server authority evidence,
 * invokes only existing K11g/K11e operation paths, and returns public bounded facade DTOs.</p>
 */
public final class KappaDocumentServerIndexFromSourceRuntimeBridge {

    private static final String NONE = "NONE";
    private static final String ALLOWED = "ALLOWED";
    private static final String NOT_ATTEMPTED = "NOT_ATTEMPTED";

    private KappaDocumentServerIndexFromSourceRuntimeBridge() {
        throw new AssertionError("No instances of KappaDocumentServerIndexFromSourceRuntimeBridge are allowed.");
    }

    /**
     * Creates the durable bounded source registry owned by the public facade.
     *
     * @param maximumEntries maximum trusted {@code ds:} token mappings
     * @param storageRoot document-store root containing the mapping records
     * @param domainId document-store domain id
     * @return opaque source registry
     */
    public static Object createSourceRegistry(
            final int maximumEntries, final Path storageRoot, final String domainId) {
        return new KappaDocumentServerBackedSourceRegistry(
                maximumEntries, root(storageRoot), domain(domainId));
    }

    /**
     * Computes the bounded trusted materialization token for a caller source and file entry.
     *
     * @param domainId document-store domain id
     * @param sourceKey caller source key
     * @param fileEntryId opaque file-entry id
     * @return trusted materialization token
     */
    public static String materializationToken(
            final String domainId,
            final String sourceKey,
            final String fileEntryId) {
        return KappaDocumentServerBackedIndexingAdapter.materializationToken(
                new DocumentStoreDomainId(domainId),
                DocumentSourceKey.callerKey(sourceKey),
                new StoredFileEntryId(fileEntryId));
    }

    /**
     * Indexes one current/latest source through K11g and a caller-owned target writer.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param sourceRegistry opaque durable source registry
     * @param request public index request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink strict audit sink
     * @param targetWriter caller-owned target writer
     * @return bounded public index result
     */
    public static DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexCurrent(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final Object sourceRegistry,
            final DocumentServerIndexFromSourceRuntime.IndexCurrentRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink,
            final DocumentServerIndexFromSourceRuntime.TargetIndexWriter targetWriter) {
        final SafeContext context = safeContext(requestId, correlationId);
        try {
            final Checked checked = checked(readiness, configuration, bearerToken, Operation.INDEX_FROM_SOURCE, context);
            if (!checked.accepted()) {
                return checked.indexResult();
            }
            if (targetWriter == null) {
                return indexResult(
                        "FAILED",
                        "VALIDATION_FAILED",
                        NONE,
                        ALLOWED,
                        NOT_ATTEMPTED,
                        context,
                        null,
                        false);
            }
            final KappaDocumentServerBackedIndexingResult prepared =
                    KappaDocumentServerBackedIndexingAdapter.prepareCurrentSourceForIndexing(
                            root(configuration.storageRoot()),
                            domain(configuration.domainId()),
                            DocumentSourceKey.callerKey(request.sourceKey()),
                            new StoredFileEntryId(request.fileEntryId()),
                            request.keyPolicyId(),
                            request.documentKeyHash(),
                            request.indexFieldName(),
                            authority(checked.claims(), context),
                            readPolicy(),
                            KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                            audit(auditSink));
            if (prepared.status() != KappaDocumentOperationStatus.SUCCEEDED) {
                return indexResult(
                        prepared.status().name(),
                        prepared.reason().name(),
                        NONE,
                        prepared.authorizationReason().name(),
                        NOT_ATTEMPTED,
                        context,
                        null,
                        false);
            }
            final KappaDocumentServerBackedIndexEntry entry = prepared.entry();
            if (payloadByteCount(entry) > configuration.maxPayloadBytes()) {
                return indexResult(
                        "FAILED",
                        "PAYLOAD_TOO_LARGE",
                        NONE,
                        ALLOWED,
                        NOT_ATTEMPTED,
                        context,
                        null,
                        false);
            }
            final KappaDocumentServerBackedSourceRegistry registry = sourceRegistry(sourceRegistry);
            registry.register(entry);
            try {
                final DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult targetResult =
                        targetWriter.index(entry.documentInput());
                if (targetResult == null || !"SUCCEEDED".equals(targetResult.status())) {
                    return indexResult(
                            "FAILED",
                            "TARGET_INDEX_FAILED",
                            NONE,
                            ALLOWED,
                            targetResult == null ? "WRITER_REJECTED" : targetResult.reason(),
                            context,
                            null,
                            false);
                }
                return indexResult(
                        "SUCCEEDED",
                        "NONE",
                        NONE,
                        ALLOWED,
                        targetResult.reason(),
                        context,
                        entry.materializationToken(),
                        true);
            } catch (final IOException exception) {
                return indexResult(
                        "FAILED",
                        "TARGET_INDEX_FAILED",
                        NONE,
                        ALLOWED,
                        "WRITER_REJECTED",
                        context,
                        null,
                        false);
            }
        } catch (final KappaMaterializationMappingConflictException exception) {
            return indexResult(
                    "FAILED", "SOURCE_MAPPING_CONFLICT", NONE, ALLOWED, NOT_ATTEMPTED, context, null, false);
        } catch (final KappaMaterializationMappingUnavailableException exception) {
            return indexResult(
                    "FAILED", "MAPPING_UNAVAILABLE", NONE, ALLOWED, NOT_ATTEMPTED, context, null, false);
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            return indexResult(
                    "FAILED",
                    "VALIDATION_FAILED",
                    NONE,
                    ALLOWED,
                    NOT_ATTEMPTED,
                    context,
                    null,
                    false);
        }
    }

    /**
     * Materializes one public document key through K11g/K11e/K11j.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param sourceRegistry opaque durable source registry
     * @param request public materialization request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink strict audit sink
     * @return bounded public materialization result
     */
    public static DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final Object sourceRegistry,
            final DocumentServerIndexFromSourceRuntime.MaterializationRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        final SafeContext context = safeContext(requestId, correlationId);
        try {
            final Checked checked = checked(readiness, configuration, bearerToken, Operation.MATERIALIZE_RESULT, context);
            if (!checked.accepted()) {
                return checked.materializationResult();
            }
            final KappaDocumentServerBackedResultCard card = KappaDocumentServerBackedIndexingAdapter.materialize(
                    new SearchHit(0L, 0, -1L, 0.0d, request.documentKey(), null),
                    sourceRegistry(sourceRegistry),
                    root(configuration.storageRoot()),
                    domain(configuration.domainId()),
                    request.fileEntryId() == null ? null : new StoredFileEntryId(request.fileEntryId()),
                    authority(checked.claims(), context),
                    readPolicy(),
                    KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                    audit(auditSink));
            return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                    card.status().name(),
                    card.status() == KappaDocumentServerBackedResultCardStatus.MATERIALIZED ? NONE : card.status().name(),
                    NONE,
                    ALLOWED,
                    context.requestId(),
                    context.correlationId(),
                    card.status() == KappaDocumentServerBackedResultCardStatus.MATERIALIZED
                            ? metadata(card.metadata())
                            : null);
        } catch (final KappaMaterializationMappingUnavailableException exception) {
            return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                    "UNAVAILABLE", "MAPPING_UNAVAILABLE", NONE, ALLOWED,
                    context.requestId(), context.correlationId(), null);
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                    "DENIED",
                    "VALIDATION_FAILED",
                    NONE,
                    ALLOWED,
                    context.requestId(),
                    context.correlationId(),
                    null);
        }
    }

    /**
     * Materializes one trusted document-server-backed materialization token through K11g/K11e/K11j.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param sourceRegistry opaque durable source registry
     * @param request public materialization-token request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink strict audit sink
     * @return bounded public materialization result
     */
    public static DocumentServerIndexFromSourceRuntime.MaterializationResult materializeToken(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final Object sourceRegistry,
            final DocumentServerIndexFromSourceRuntime.MaterializationTokenRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        try {
            return materialize(
                    readiness,
                    configuration,
                    sourceRegistry,
                    new DocumentServerIndexFromSourceRuntime.MaterializationRequest(
                            DocumentServerBackedIndexingAccess.documentKey(
                                    request.keyPolicyId(),
                                    request.materializationToken(),
                                    request.documentKeyHash()),
                            request.fileEntryId()),
                    bearerToken,
                    requestId,
                    correlationId,
                    auditSink);
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            final SafeContext context = safeContext(requestId, correlationId);
            return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                    "DENIED",
                    "VALIDATION_FAILED",
                    NONE,
                    ALLOWED,
                    context.requestId(),
                    context.correlationId(),
                    null);
        }
    }

    private static int payloadByteCount(final KappaDocumentServerBackedIndexEntry entry) {
        int byteCount = 0;
        for (final DocumentField field : entry.documentInput().fields()) {
            byteCount = Math.addExact(byteCount, field.value().length);
        }
        return byteCount;
    }

    private static Checked checked(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final String bearerToken,
            final Operation operation,
            final SafeContext context) {
        final KappaDocumentServerVerificationReadiness owner = owner(readiness);
        final KappaDocumentServerVerificationReadiness.TokenVerificationReport report = owner.verifyToken(
                bearerToken,
                operation.verificationOperation(),
                domain(configuration.domainId()),
                configuration.requiredClearanceRank(),
                configuration.requiredCompartments(),
                configuration.requiredIntegrityRank());
        if (report.accepted()) {
            return Checked.accepted(report.claims());
        }
        final String reason = report.status().name() + '_' + report.readinessReason().name()
                + '_' + report.tokenRejectionReason().name();
        return Checked.rejected(reason, mapTokenReason(report).name(), context);
    }

    private static KappaDocumentServerAuthorizationReason mapTokenReason(
            final KappaDocumentServerVerificationReadiness.TokenVerificationReport report) {
        if (report.status() == KappaDocumentServerVerificationReadiness.TokenVerificationStatus.NOT_READY) {
            return KappaDocumentServerAuthorizationReason.INCOMPATIBLE_AUTHORITY_EVIDENCE;
        }
        return switch (report.tokenRejectionReason()) {
            case NONE -> KappaDocumentServerAuthorizationReason.INCOMPATIBLE_AUTHORITY_EVIDENCE;
            case EXPIRED, NOT_YET_VALID -> KappaDocumentServerAuthorizationReason.EXPIRED_AUTHORITY_EVIDENCE;
            case INSUFFICIENT_PERMISSION -> KappaDocumentServerAuthorizationReason.INSUFFICIENT_OPERATION_PERMISSION;
            case INSUFFICIENT_CLEARANCE -> KappaDocumentServerAuthorizationReason.BELL_LAPADULA_READ_DENIED;
            case MISSING_COMPARTMENT -> KappaDocumentServerAuthorizationReason.BELL_LAPADULA_COMPARTMENT_DENIED;
            case INSUFFICIENT_INTEGRITY -> KappaDocumentServerAuthorizationReason.BIBA_READ_DENIED;
            case WRONG_ISSUER, WRONG_AUDIENCE, POLICY_FINGERPRINT_MISMATCH, AUTHORITY_GENERATION_MISMATCH,
                    KEY_REALM_MISMATCH, WRONG_DOMAIN_SCOPE ->
                    KappaDocumentServerAuthorizationReason.INCOMPATIBLE_AUTHORITY_EVIDENCE;
            case MALFORMED_TOKEN, MALFORMED_CLAIM, UNSUPPORTED_ALGORITHM, UNKNOWN_KEY_ID, INVALID_SIGNATURE ->
                    KappaDocumentServerAuthorizationReason.MALFORMED_AUTHORITY_EVIDENCE;
        };
    }

    private static DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexResult(
            final String status,
            final String reason,
            final String authorityReason,
            final String authorizationReason,
            final String targetIndexReason,
            final SafeContext context,
            final String materializationToken,
            final boolean indexed) {
        return new DocumentServerIndexFromSourceRuntime.IndexFromSourceResult(
                status,
                reason,
                authorityReason,
                authorizationReason,
                targetIndexReason,
                context.requestId(),
                context.correlationId(),
                materializationToken,
                indexed);
    }

    private static DocumentServerSourceKeyRuntime.Metadata metadata(final KappaResultCardMetadata metadata) {
        return new DocumentServerSourceKeyRuntime.Metadata(
                metadata.sourceKeyFingerprint(),
                false,
                new DocumentServerSourceKeyRuntime.ResultCardMetadata(
                        field(metadata.title()),
                        field(metadata.url()),
                        field(metadata.displayUrl()),
                        field(metadata.storedAt()),
                        field(metadata.contentType()),
                        field(metadata.sourceType()),
                        field(metadata.description()),
                        metadata.snippetStatus(),
                        metadata.snippetReason(),
                        field(metadata.snippetText())));
    }

    private static DocumentServerSourceKeyRuntime.ResultCardField field(final KappaResultCardField field) {
        return new DocumentServerSourceKeyRuntime.ResultCardField(
                field.status().name(),
                field.value());
    }

    private static KappaDocumentServerAuthorizationPolicy readPolicy() {
        return KappaDocumentServerAuthorizationPolicy.regulated(
                new BellLaPadulaPolicy(
                        true,
                        BellLaPadulaReadRule.NO_READ_UP,
                        BellLaPadulaWriteRule.SAME_LEVEL_WRITE,
                        DocumentSecurityCompartmentRule.REQUIRE_ALL),
                new BibaPolicy(
                        true,
                        BibaReadRule.SAME_LEVEL_READ,
                        BibaWriteRule.SAME_LEVEL_WRITE,
                        false,
                        List.of()),
                null,
                false,
                false);
    }

    private static KappaDocumentServerAuthorityEvidence authority(
            final KappaDocumentServerToken.Claims claims,
            final SafeContext context) {
        return KappaDocumentServerAuthorityEvidence.accepted(new KappaDocumentServerSecurityContext(
                claims.subjectId(),
                claims.securityDomainId(),
                claims.permissions(),
                List.of(),
                List.of(),
                claims.activeClearanceLabel(),
                boundedClassificationRank(claims.activeClearanceRank()),
                claims.activeCompartments(),
                claims.integrityLabel(),
                boundedIntegrityRank(claims.integrityRank()),
                claims.authenticationMethod(),
                claims.assuranceLevel(),
                claims.policyFingerprint(),
                context.requestId(),
                context.correlationId()));
    }

    private static ClassificationLevel classificationLevel(final int rank) {
        if (rank >= ClassificationLevel.TOP_SECRET.code()) {
            return ClassificationLevel.TOP_SECRET;
        }
        return ClassificationLevel.fromCode(rank);
    }

    private static IntegrityLevel integrityLevel(final int rank) {
        if (rank >= IntegrityLevel.VERIFIED.code()) {
            return IntegrityLevel.VERIFIED;
        }
        return IntegrityLevel.fromCode(rank);
    }

    private static int boundedClassificationRank(final int rank) {
        return classificationLevel(rank).code();
    }

    private static int boundedIntegrityRank(final int rank) {
        return integrityLevel(rank).code();
    }

    private static KappaDocumentAuditSink audit(final DocumentServerSourceKeyRuntime.AuditSink sink) {
        final DocumentServerSourceKeyRuntime.AuditSink checked = Objects.requireNonNull(sink, "sink");
        return KappaDocumentAuditSink.durable(event -> checked.record(new DocumentServerSourceKeyRuntime.AuditEvent(
                event.operation().name(),
                event.outcome().name(),
                event.reason().name(),
                event.actorSubjectId(),
                event.securityDomainId(),
                event.domainId().value(),
                event.itemId() == null ? null : event.itemId().value(),
                event.itemVersionId() == null ? null : event.itemVersionId().value(),
                event.fileEntryId() == null ? null : event.fileEntryId().value(),
                event.byteCount(),
                event.versionCount(),
                event.policyFingerprint(),
                event.requestId(),
                event.correlationId())));
    }

    private static KappaStorageRoot root(final Path storageRoot) {
        return new KappaStorageRoot(storageRoot);
    }

    private static DocumentStoreDomainId domain(final String domainId) {
        return new DocumentStoreDomainId(domainId);
    }

    private static KappaDocumentServerBackedSourceRegistry sourceRegistry(final Object sourceRegistry) {
        if (sourceRegistry instanceof KappaDocumentServerBackedSourceRegistry registry) {
            return registry;
        }
        throw new IllegalArgumentException("Document-server-backed source registry is unsupported.");
    }

    private static KappaDocumentServerVerificationReadiness owner(final Object readiness) {
        if (readiness instanceof KappaDocumentServerVerificationReadiness owner) {
            return owner;
        }
        throw new IllegalArgumentException("Document-server readiness owner is unsupported.");
    }

    private static SafeContext safeContext(final String requestId, final String correlationId) {
        return new SafeContext(
                KappaDocumentServerSecurityContext.requireToken(
                        requestId == null || requestId.isBlank() ? "request-unassigned" : requestId,
                        "requestId",
                        128),
                KappaDocumentServerSecurityContext.requireToken(
                        correlationId == null || correlationId.isBlank() ? "correlation-unassigned" : correlationId,
                        "correlationId",
                        128));
    }

    private enum Operation {
        INDEX_FROM_SOURCE(KappaDocumentServerVerificationReadiness.VerificationOperation.INDEX_FROM_SOURCE),
        MATERIALIZE_RESULT(KappaDocumentServerVerificationReadiness.VerificationOperation.MATERIALIZE_RESULT);

        private final KappaDocumentServerVerificationReadiness.VerificationOperation verificationOperation;

        Operation(final KappaDocumentServerVerificationReadiness.VerificationOperation verificationOperation) {
            this.verificationOperation = verificationOperation;
        }

        KappaDocumentServerVerificationReadiness.VerificationOperation verificationOperation() {
            return verificationOperation;
        }
    }

    private record SafeContext(String requestId, String correlationId) {
    }

    private record Checked(
            boolean accepted,
            KappaDocumentServerToken.Claims claims,
            DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexResult,
            DocumentServerIndexFromSourceRuntime.MaterializationResult materializationResult) {

        static Checked accepted(final KappaDocumentServerToken.Claims claims) {
            return new Checked(true, Objects.requireNonNull(claims, "claims"), null, null);
        }

        static Checked rejected(
                final String authorityReason,
                final String authorizationReason,
                final SafeContext context) {
            return new Checked(
                    false,
                    null,
                    KappaDocumentServerIndexFromSourceRuntimeBridge.indexResult(
                            "DENIED",
                            "AUTHORITY_DENIED",
                            authorityReason,
                            authorizationReason,
                            NOT_ATTEMPTED,
                            context,
                            null,
                            false),
                    new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                            "DENIED",
                            "AUTHORITY_DENIED",
                            authorityReason,
                            authorizationReason,
                            context.requestId(),
                            context.correlationId(),
                            null));
        }
    }
}

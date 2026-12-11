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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.security.BellLaPadulaPolicy;
import org.egothor.documentstore.security.BellLaPadulaReadRule;
import org.egothor.documentstore.security.BellLaPadulaWriteRule;
import org.egothor.documentstore.security.BibaPolicy;
import org.egothor.documentstore.security.BibaReadRule;
import org.egothor.documentstore.security.BibaWriteRule;
import org.egothor.documentstore.security.DocumentSecurityCompartmentRule;

/**
 * Unexported bridge from the public document-server runtime facade to package-internal K11e
 * operations.
 *
 * <p>The class is public only so the exported facade package in this module can call it. The JPMS
 * module does not export this package. The bridge converts validated transport fields into internal
 * Kappa model objects and deliberately returns only public facade DTOs.</p>
 */
public final class KappaSourceKeyDocumentServerRuntimeBridge {

    private static final String NONE = "NONE";
    private static final String ALLOWED = "ALLOWED";
    private static final String TRUSTED_INGEST_PROFILE = "source-key-route";

    private KappaSourceKeyDocumentServerRuntimeBridge() {
        throw new AssertionError("No instances of KappaSourceKeyDocumentServerRuntimeBridge are allowed.");
    }

    /**
     * Stores a bounded payload through K11e.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param request public store request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink public audit sink
     * @return bounded public operation result
     */
    public static DocumentServerSourceKeyRuntime.OperationResult store(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final DocumentServerSourceKeyRuntime.StoreRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        final SafeContext context = safeContext(requestId, correlationId);
        try {
            final Checked checked = checked(readiness, configuration, bearerToken, Operation.STORE, context);
            if (!checked.accepted()) {
                return checked.result();
            }
            if (request.payload().length > configuration.maxPayloadBytes()) {
                return failed("FAILED", "PAYLOAD_TOO_LARGE", context);
            }
            final KappaDocumentServerToken.Claims claims = checked.claims();
            final KappaSourceKeyDocumentOperationResult result =
                    KappaSourceKeyDocumentServerOperations.storeBySourceKey(
                            root(configuration.storageRoot()),
                            domain(configuration.domainId()),
                            KappaSha256Fingerprint.parse(configuration.policyFingerprint()),
                            DocumentSourceKey.callerKey(request.sourceKey()),
                            new StoredItemVersionId(request.itemVersionId()),
                            List.of(new KappaStoreFileInput(
                                    new StoredFileEntryId(request.fileEntryId()),
                                    new StoredFileVersionId(request.fileVersionId()),
                                    request.payload())),
                            labelContext(configuration, claims),
                            authority(claims, context),
                            storePolicy(claims),
                            false,
                            false,
                            List.of(TRUSTED_INGEST_PROFILE),
                            KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                            audit(auditSink));
            return fromResult(result, configuration, context);
        } catch (final IllegalArgumentException exception) {
            return failed("FAILED", "VALIDATION_FAILED", context);
        }
    }

    /**
     * Reads a current payload through K11e.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param request public current-read request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink public audit sink
     * @return bounded public operation result
     */
    public static DocumentServerSourceKeyRuntime.OperationResult readCurrent(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final DocumentServerSourceKeyRuntime.CurrentReadRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        final SafeContext context = safeContext(requestId, correlationId);
        try {
            final Checked checked = checked(readiness, configuration, bearerToken, Operation.READ_CURRENT, context);
            if (!checked.accepted()) {
                return checked.result();
            }
            final KappaSourceKeyDocumentOperationResult result =
                    KappaSourceKeyDocumentServerOperations.readCurrentBySourceKey(
                            root(configuration.storageRoot()),
                            domain(configuration.domainId()),
                            DocumentSourceKey.callerKey(request.sourceKey()),
                            new StoredFileEntryId(request.fileEntryId()),
                            authority(checked.claims(), context),
                            readPolicy(),
                            KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                            audit(auditSink));
            return fromResult(result, configuration, context);
        } catch (final IllegalArgumentException exception) {
            return failed("FAILED", "VALIDATION_FAILED", context);
        }
    }

    /**
     * Lists versions through K11e.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param request public version-list request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink public audit sink
     * @return bounded public operation result
     */
    public static DocumentServerSourceKeyRuntime.OperationResult listVersions(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final DocumentServerSourceKeyRuntime.VersionListRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        final SafeContext context = safeContext(requestId, correlationId);
        try {
            final Checked checked = checked(readiness, configuration, bearerToken, Operation.LIST_VERSIONS, context);
            if (!checked.accepted()) {
                return checked.result();
            }
            final KappaSourceKeyDocumentOperationResult result =
                    KappaSourceKeyDocumentServerOperations.listVersionsBySourceKey(
                            root(configuration.storageRoot()),
                            domain(configuration.domainId()),
                            DocumentSourceKey.callerKey(request.sourceKey()),
                            authority(checked.claims(), context),
                            readPolicy(),
                            KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                            audit(auditSink));
            return fromResult(result, configuration, context);
        } catch (final IllegalArgumentException exception) {
            return failed("FAILED", "VALIDATION_FAILED", context);
        }
    }

    /**
     * Reads a historical payload through K11e.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param request public historical-read request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink public audit sink
     * @return bounded public operation result
     */
    public static DocumentServerSourceKeyRuntime.OperationResult readHistorical(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final DocumentServerSourceKeyRuntime.HistoricalReadRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        final SafeContext context = safeContext(requestId, correlationId);
        try {
            final Checked checked = checked(readiness, configuration, bearerToken, Operation.READ_HISTORICAL, context);
            if (!checked.accepted()) {
                return checked.result();
            }
            final KappaSourceKeyDocumentOperationResult result =
                    KappaSourceKeyDocumentServerOperations.readHistoricalBySourceKey(
                            root(configuration.storageRoot()),
                            domain(configuration.domainId()),
                            DocumentSourceKey.callerKey(request.sourceKey()),
                            new StoredItemVersionId(request.versionId()),
                            new StoredFileEntryId(request.fileEntryId()),
                            authority(checked.claims(), context),
                            readPolicy(),
                            KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                            audit(auditSink));
            return fromResult(result, configuration, context);
        } catch (final IllegalArgumentException exception) {
            return failed("FAILED", "VALIDATION_FAILED", context);
        }
    }

    /**
     * Reads safe metadata through K11e.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param request public metadata request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink public audit sink
     * @return bounded public operation result
     */
    public static DocumentServerSourceKeyRuntime.OperationResult readMetadata(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final DocumentServerSourceKeyRuntime.MetadataRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        final SafeContext context = safeContext(requestId, correlationId);
        try {
            final Checked checked = checked(readiness, configuration, bearerToken, Operation.READ_METADATA, context);
            if (!checked.accepted()) {
                return checked.result();
            }
            final KappaSourceKeyDocumentOperationResult result =
                    KappaSourceKeyDocumentServerOperations.readSafeMetadataBySourceKey(
                            root(configuration.storageRoot()),
                            domain(configuration.domainId()),
                            DocumentSourceKey.callerKey(request.sourceKey()),
                            authority(checked.claims(), context),
                            readPolicy(),
                            KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                            audit(auditSink));
            return fromResult(result, configuration, context);
        } catch (final IllegalArgumentException exception) {
            return failed("FAILED", "VALIDATION_FAILED", context);
        }
    }

    /**
     * Reads a snippet/projection summary through K11e.
     *
     * @param readiness internal K10c readiness owner
     * @param configuration source-key runtime configuration
     * @param request public snippet request
     * @param bearerToken compact bearer token
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param auditSink public audit sink
     * @return bounded public operation result
     */
    public static DocumentServerSourceKeyRuntime.OperationResult snippet(
            final Object readiness,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final DocumentServerSourceKeyRuntime.SnippetRouteRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        final SafeContext context = safeContext(requestId, correlationId);
        try {
            if (request.selectedTokens().size() > configuration.maxSnippetTokenCount()) {
                return failed("FAILED", "SNIPPET_TOKEN_LIMIT_EXCEEDED", context);
            }
            final Checked checked = checked(readiness, configuration, bearerToken, Operation.READ_SNIPPET, context);
            if (!checked.accepted()) {
                return checked.result();
            }
            final KappaSourceKeyDocumentOperationResult result =
                    KappaSourceKeyDocumentServerOperations.snippetBySourceKey(
                            root(configuration.storageRoot()),
                            domain(configuration.domainId()),
                            DocumentSourceKey.callerKey(request.sourceKey()),
                            new StoredFileEntryId(request.fileEntryId()),
                            authority(checked.claims(), context),
                            readPolicy(),
                            KappaDocumentAuditPolicy.STRICT_FAIL_CLOSED,
                            audit(auditSink));
            return fromResult(result, configuration, context);
        } catch (final IllegalArgumentException exception) {
            return failed("FAILED", "VALIDATION_FAILED", context);
        }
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
        return Checked.rejected(new DocumentServerSourceKeyRuntime.OperationResult(
                "DENIED",
                "AUTHORITY_DENIED",
                reason,
                mapTokenReason(report).name(),
                context.requestId(),
                context.correlationId(),
                null,
                List.of(),
                null,
                null,
                false));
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

    private static DocumentServerSourceKeyRuntime.OperationResult fromResult(
            final KappaSourceKeyDocumentOperationResult result,
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final SafeContext context) {
        byte[] payload = null;
        if (result.payload() != null) {
            payload = result.payload().payload();
            if (payload.length > configuration.maxPayloadBytes()) {
                return failed("FAILED", "PAYLOAD_TOO_LARGE", context);
            }
        }
        final ArrayList<String> versionIds = new ArrayList<>(
                Math.min(result.itemVersionIds().size(), configuration.maxVersionCount()));
        boolean truncated = false;
        for (int index = 0; index < result.itemVersionIds().size(); index++) {
            if (index >= configuration.maxVersionCount()) {
                truncated = true;
                break;
            }
            versionIds.add(result.itemVersionIds().get(index).value());
        }
        final DocumentServerSourceKeyRuntime.Metadata metadata = result.metadata() == null
                ? null
                : metadata(result.metadata());
        final DocumentServerSourceKeyRuntime.SnippetSummary snippet = result.snippetResult() == null
                ? null
                : new DocumentServerSourceKeyRuntime.SnippetSummary(
                        result.snippetResult().status().name(),
                        result.snippetResult().reason().name());
        return new DocumentServerSourceKeyRuntime.OperationResult(
                result.status().name(),
                result.reason().name(),
                NONE,
                result.authorizationReason().name(),
                context.requestId(),
                context.correlationId(),
                payload,
                versionIds,
                metadata,
                snippet,
                truncated);
    }

    private static DocumentServerSourceKeyRuntime.Metadata metadata(
            final KappaSourceKeyDocumentMetadata metadata) {
        return new DocumentServerSourceKeyRuntime.Metadata(
                metadata.sourceKeyFingerprint(),
                metadata.rawPayloadRead(),
                resultCard(metadata.resultCardMetadata()));
    }

    private static DocumentServerSourceKeyRuntime.ResultCardMetadata resultCard(
            final KappaResultCardMetadata metadata) {
        return new DocumentServerSourceKeyRuntime.ResultCardMetadata(
                field(metadata.title()),
                field(metadata.url()),
                field(metadata.displayUrl()),
                field(metadata.storedAt()),
                field(metadata.contentType()),
                field(metadata.sourceType()),
                field(metadata.description()),
                metadata.snippetStatus(),
                metadata.snippetReason(),
                field(metadata.snippetText()));
    }

    private static DocumentServerSourceKeyRuntime.ResultCardField field(final KappaResultCardField field) {
        return new DocumentServerSourceKeyRuntime.ResultCardField(
                field.status().name(),
                field.value());
    }

    private static DocumentServerSourceKeyRuntime.OperationResult failed(
            final String status,
            final String reason,
            final SafeContext context) {
        return new DocumentServerSourceKeyRuntime.OperationResult(
                status,
                reason,
                NONE,
                ALLOWED,
                context.requestId(),
                context.correlationId(),
                null,
                List.of(),
                null,
                null,
                false);
    }

    private static KappaStoreSecurityLabelContext labelContext(
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final KappaDocumentServerToken.Claims claims) {
        final SecurityDomainLabel label = label(configuration, claims);
        return KappaStoreSecurityLabelContext.regulated(label, label, List.of(label));
    }

    private static SecurityDomainLabel label(
            final DocumentServerSourceKeyRuntime.Configuration configuration,
            final KappaDocumentServerToken.Claims claims) {
        return new SecurityDomainLabel(
                domain(configuration.domainId()),
                claims.securityDomainId(),
                classificationLevel(claims.activeClearanceRank()),
                new CompartmentSet(claims.activeCompartments()),
                integrityLevel(claims.integrityRank()),
                new ConflictDomain(ConflictDomain.NONE),
                new KeyRealmReference("route-key-realm", "route-erasure-boundary"),
                new CompartmentSet(List.of()),
                "route-security-profile",
                "route-retention-profile",
                kappaAuthorityProfileId(claims.authorityProfileId()),
                claims.authorityGeneration(),
                KappaSha256Fingerprint.parse(configuration.policyFingerprint()));
    }

    private static KappaDocumentServerAuthorizationPolicy storePolicy(
            final KappaDocumentServerToken.Claims claims) {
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
                Integer.valueOf(boundedClassificationRank(claims.activeClearanceRank())),
                false,
                false);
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

    private static String kappaAuthorityProfileId(final String authorityProfileId) {
        if ("STANDARD_DOCUMENT_STORE".equals(authorityProfileId)) {
            return "standard-document-store";
        }
        return authorityProfileId;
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
        STORE(KappaDocumentServerVerificationReadiness.VerificationOperation.STORE),
        READ_CURRENT(KappaDocumentServerVerificationReadiness.VerificationOperation.READ_CURRENT),
        READ_HISTORICAL(KappaDocumentServerVerificationReadiness.VerificationOperation.READ_HISTORICAL),
        LIST_VERSIONS(KappaDocumentServerVerificationReadiness.VerificationOperation.LIST_VERSIONS),
        READ_METADATA(KappaDocumentServerVerificationReadiness.VerificationOperation.READ_METADATA),
        READ_SNIPPET(KappaDocumentServerVerificationReadiness.VerificationOperation.READ_SNIPPET);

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
            DocumentServerSourceKeyRuntime.OperationResult result) {

        static Checked accepted(final KappaDocumentServerToken.Claims claims) {
            return new Checked(true, Objects.requireNonNull(claims, "claims"), null);
        }

        static Checked rejected(final DocumentServerSourceKeyRuntime.OperationResult result) {
            return new Checked(false, null, Objects.requireNonNull(result, "result"));
        }
    }
}

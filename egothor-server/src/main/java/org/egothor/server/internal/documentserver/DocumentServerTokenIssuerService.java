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

package org.egothor.server.internal.documentserver;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenResolvedSigningKey;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenResolvedSigningKeyResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyStatus;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenVerificationMaterial;
import org.egothor.server.internal.identity.DocumentServerDomainPermissionPolicyRecord;
import org.egothor.server.internal.identity.DocumentServerPermissionGrantRecord;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.secrets.SecretProviderException;
import org.egothor.server.internal.secrets.SecretProvider;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationAuditSink;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationStatus;

/**
 * Server-internal issuer for short-lived document-server authorization tokens.
 *
 * <p>The service derives every authority claim from the current local identity snapshot, the
 * authenticated session, and the configured issuer policy. Request input can only narrow document
 * domains, document permissions, and TTL. It cannot supply raw subject, security-level, policy,
 * key, or signing claims.</p>
 */
public final class DocumentServerTokenIssuerService {

    /**
     * Default JWT issuer used by the K10b route.
     */
    public static final String DEFAULT_ISSUER = "egothor-server";
    /**
     * Default JWT audience accepted by the independent document-server validator profile.
     */
    public static final String DEFAULT_AUDIENCE = "egothor-document-server";
    /**
     * Default ZeroEcho-backed Ed25519 signing-key alias used as the JWS {@code kid}.
     */
    public static final String DEFAULT_KEY_ID = "document-token-signing-primary";
    /**
     * Baseline document-store domain used by Lambda L4c document-server materialization.
     *
     * <p>The value names a virtual document-store partition. It is not a Bell-LaPadula or Biba
     * classification level. Non-default domains remain future work in this baseline.</p>
     */
    public static final String DEFAULT_DOCUMENT_STORE_DOMAIN =
            DocumentServerSourceKeyRuntime.DEFAULT_DOCUMENT_STORE_DOMAIN;
    /**
     * Default short-lived document-server token lifetime.
     */
    public static final Duration DEFAULT_TOKEN_TTL = Duration.ofMinutes(5L);
    /**
     * Maximum lifetime allowed by the default K10b issuance policy.
     */
    public static final Duration MAXIMUM_TOKEN_TTL = Duration.ofMinutes(15L);

    private static final String TOKEN_TYPE = "Bearer";
    private static final String PROFILE_ID = "STANDARD_DOCUMENT_STORE";
    private static final String POLICY_VERSION = "k10b-v1";
    private static final String REDACTION_PROFILE = "standard";
    private static final String NOT_ISSUED = "not-issued";
    private static final int MAX_DOMAINS = 32;
    private static final int MAX_PERMISSIONS = 16;
    private static final int MAX_TOKEN_LENGTH = 32_768;
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final Set<IdentityPermission> BACKEND_SEARCH_RESULT_CARD_PERMISSIONS = Set.of(
            IdentityPermission.DOCUMENT_MATERIALIZE_RESULT,
            IdentityPermission.DOCUMENT_READ_METADATA,
            IdentityPermission.DOCUMENT_READ_SNIPPET);

    private final DocumentServerTokenSigningKeyService signingKeyService;
    private final SecurityAdministrationAuditSink auditSink;
    private final Clock clock;
    private final DocumentServerTokenIssuerPolicy policy;
    private final Supplier<String> tokenIdSupplier;

    /**
     * Creates an issuer backed by the configured ZeroEcho secret provider.
     *
     * @param provider ZeroEcho-capable secret provider
     * @param auditSink safe security-administration audit sink
     * @param clock issuance clock
     * @return document-server token issuer
     */
    public static DocumentServerTokenIssuerService zeroEchoBacked(
            final SecretProvider provider,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock) {
        return new DocumentServerTokenIssuerService(
                new DocumentServerTokenSigningKeyService(Objects.requireNonNull(provider, "provider")),
                auditSink,
                clock);
    }

    DocumentServerTokenIssuerService(
            final DocumentServerTokenSigningKeyService signingKeyService,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock) {
        this(
                signingKeyService,
                auditSink,
                clock,
                DocumentServerTokenIssuerPolicy.defaults(),
                () -> "jti-" + UUID.randomUUID());
    }

    DocumentServerTokenIssuerService(
            final DocumentServerTokenSigningKeyService signingKeyService,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock,
            final DocumentServerTokenIssuerPolicy policy,
            final Supplier<String> tokenIdSupplier) {
        this.signingKeyService = Objects.requireNonNull(signingKeyService, "signingKeyService");
        this.auditSink = auditSink == null ? SecurityAdministrationAuditSink.noOp() : auditSink;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.policy = Objects.requireNonNull(policy, "policy");
        this.tokenIdSupplier = Objects.requireNonNull(tokenIdSupplier, "tokenIdSupplier");
    }

    /**
     * Issues a short-lived signed document-server token from current server authority state.
     *
     * @param session authenticated transport session
     * @param snapshot current identity repository snapshot used for authorization
     * @param request bounded request-scoping fields
     * @param requestId safe transport request id
     * @param correlationId safe transport correlation id
     * @return success result with a display-once token, or a fail-closed result without raw token
     */
    public DocumentServerTokenIssueResult issue(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final DocumentServerTokenIssueRequest request,
            final String requestId,
            final String correlationId) {
        return issueInternal(
                session,
                snapshot,
                request,
                requestId,
                correlationId,
                true,
                DocumentServerTokenCustody.CALLER_SUPPLIED,
                DocumentServerTokenPurpose.DOCUMENT_SERVER_TOKEN_ISSUE);
    }

    /**
     * Issues a backend-held token for search result materialization without exposing the compact
     * token to the caller.
     *
     * <p>This path intentionally bypasses {@link IdentityPermission#DOCUMENT_TOKEN_ISSUE} because it
     * is not a caller-visible token issuance route. It still requires the current subject authority
     * and default document-server domain policy to allow the closed result-card materialization
     * permission set. The baseline token domain scope is exactly {@link #DEFAULT_DOCUMENT_STORE_DOMAIN};
     * broader domain scopes remain future work.</p>
     *
     * @param session authenticated transport session
     * @param snapshot current identity repository snapshot used for authorization
     * @param requestId safe transport request id
     * @param correlationId safe transport correlation id
     * @return success result containing a server-memory-only compact token, or a fail-closed result
     *         without token material
     */
    public DocumentServerTokenIssueResult issueBackendSearchResultMaterializationToken(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final String requestId,
            final String correlationId) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(snapshot, "snapshot");
        final String safeRequestId = requireToken(requestId, "requestId", 128);
        final String safeCorrelationId = requireToken(correlationId, "correlationId", 128);
        final Map<String, String> requestSummary = Map.of(
                "domainCount", "0",
                "permissionCount", Integer.toString(BACKEND_SEARCH_RESULT_CARD_PERMISSIONS.size()),
                "ttlSeconds", Long.toString(Duration.ofMinutes(1L).toSeconds()),
                "reasonProvided", "true");
        final IdentitySubjectRecord subject = snapshot.subject(session.subjectId());
        if (subject == null || !subject.enabled() || !sessionCompatibleWithCurrentSubject(session, subject)) {
            return failure(
                    session,
                    safeRequestId,
                    safeCorrelationId,
                    DocumentServerTokenIssueStatus.DENIED,
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE,
                    requestSummary,
                    "subject",
                    null,
                    null,
                    DocumentServerTokenCustody.BACKEND_SUBSTITUTE_NOT_EXPOSED,
                    DocumentServerTokenPurpose.SEARCH_RESULT_MATERIALIZATION);
        }
        final Set<IdentityPermission> currentPermissions = currentPermissions(snapshot, subject);
        if (!currentPermissions.containsAll(BACKEND_SEARCH_RESULT_CARD_PERMISSIONS)) {
            return failure(
                    session,
                    safeRequestId,
                    safeCorrelationId,
                    DocumentServerTokenIssueStatus.DENIED,
                    SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED,
                    requestSummary,
                    "scope",
                    null,
                    null,
                    DocumentServerTokenCustody.BACKEND_SUBSTITUTE_NOT_EXPOSED,
                    DocumentServerTokenPurpose.SEARCH_RESULT_MATERIALIZATION);
        }
        final DocumentServerTokenIssueRequest request = new DocumentServerTokenIssueRequest(
                List.of(DEFAULT_DOCUMENT_STORE_DOMAIN),
                BACKEND_SEARCH_RESULT_CARD_PERMISSIONS,
                Duration.ofMinutes(1L),
                policy.audience(),
                DocumentServerTokenPurpose.SEARCH_RESULT_MATERIALIZATION.name());
        return issueInternal(
                session,
                snapshot,
                request,
                safeRequestId,
                safeCorrelationId,
                false,
                DocumentServerTokenCustody.BACKEND_SUBSTITUTE_NOT_EXPOSED,
                DocumentServerTokenPurpose.SEARCH_RESULT_MATERIALIZATION);
    }

    private DocumentServerTokenIssueResult issueInternal(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final DocumentServerTokenIssueRequest request,
            final String requestId,
            final String correlationId,
            final boolean requireTokenIssuePermission,
            final DocumentServerTokenCustody custody,
            final DocumentServerTokenPurpose purpose) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(custody, "custody");
        Objects.requireNonNull(purpose, "purpose");
        final String safeRequestId = requireToken(requestId, "requestId", 128);
        final String safeCorrelationId = requireToken(correlationId, "correlationId", 128);
        if (!policy.audience().equals(request.audience())) {
            return failure(
                    session,
                    safeRequestId,
                    safeCorrelationId,
                    DocumentServerTokenIssueStatus.REJECTED,
                    SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_REQUEST_INVALID,
                    request.safeSummary(),
                    "audience",
                    null,
                    null,
                    custody,
                    purpose);
        }
        final IdentitySubjectRecord subject = snapshot.subject(session.subjectId());
        if (subject == null || !subject.enabled() || !sessionCompatibleWithCurrentSubject(session, subject)) {
            return failure(
                    session,
                    safeRequestId,
                    safeCorrelationId,
                    DocumentServerTokenIssueStatus.DENIED,
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE,
                    request.safeSummary(),
                    "subject",
                    null,
                    null,
                    custody,
                    purpose);
        }

        final Set<IdentityPermission> currentPermissions = currentPermissions(snapshot, subject);
        if (requireTokenIssuePermission && !currentPermissions.contains(IdentityPermission.DOCUMENT_TOKEN_ISSUE)) {
            return failure(
                    session,
                    safeRequestId,
                    safeCorrelationId,
                    DocumentServerTokenIssueStatus.DENIED,
                    SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_DENIED,
                    request.safeSummary(),
                    "authority",
                    null,
                    null,
                    custody,
                    purpose);
        }
        for (final IdentityPermission permission : request.permissions()) {
            if (!documentPermission(permission) || !currentPermissions.contains(permission)) {
                return failure(
                        session,
                        safeRequestId,
                        safeCorrelationId,
                        DocumentServerTokenIssueStatus.DENIED,
                        SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED,
                        request.safeSummary(),
                        "scope",
                        null,
                        null,
                        custody,
                        purpose);
            }
        }
        if (!domainPoliciesAllow(snapshot, subject, request)) {
            return failure(
                    session,
                    safeRequestId,
                    safeCorrelationId,
                    DocumentServerTokenIssueStatus.DENIED,
                    SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SCOPE_DENIED,
                    request.safeSummary(),
                    "domainPolicy",
                    null,
                    null,
                    custody,
                    purpose);
        }

        final DocumentServerTokenResolvedSigningKeyResult resolved = signingKeyService.resolveSigningKey(
                DocumentServerTokenSigningKeyService.KEY_PURPOSE,
                policy.keyId());
        if (resolved.status() != DocumentServerTokenSigningKeyStatus.SUCCESS || resolved.signingKey() == null) {
            return failure(
                    session,
                    safeRequestId,
                    safeCorrelationId,
                    DocumentServerTokenIssueStatus.UNAVAILABLE,
                    SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SIGNING_KEY_UNAVAILABLE,
                    request.safeSummary(),
                    "signingKey",
                    policy.keyId(),
                    null,
                    custody,
                    purpose);
        }

        try (DocumentServerTokenResolvedSigningKey signingKey = resolved.signingKey()) {
            final DocumentServerTokenVerificationMaterial material = signingKey.verificationMaterial();
            final Instant issuedAt = Instant.now(clock);
            final Duration effectiveTtl = request.requestedTtl().compareTo(policy.maximumTtl()) > 0
                    ? policy.maximumTtl()
                    : request.requestedTtl();
            final Instant expiresAt = issuedAt.plus(effectiveTtl);
            final String tokenId = requireToken(tokenIdSupplier.get(), "tokenId", 128);
            final String policyFingerprint = policyFingerprint(policy, snapshot.sequence());
            final String payloadJson = payloadJson(
                    policy,
                    session,
                    request,
                    tokenId,
                    issuedAt,
                    expiresAt,
                    policyFingerprint,
                    snapshot.sequence(),
                    material.publicKeyFingerprint());
            final String headerJson = "{\"alg\":\""
                    + DocumentServerTokenSigningKeyService.JWS_ALGORITHM
                    + "\",\"kid\":\""
                    + quote(material.keyId())
                    + "\",\"typ\":\"JWT\"}";
            final String signingInput = base64Url(headerJson.getBytes(StandardCharsets.UTF_8))
                    + '.'
                    + base64Url(payloadJson.getBytes(StandardCharsets.UTF_8));
            final byte[] signature = signingKey.sign(signingInput.getBytes(StandardCharsets.US_ASCII));
            final String tokenValue = signingInput + '.' + base64Url(signature);
            if (tokenValue.length() > MAX_TOKEN_LENGTH) {
                return failure(
                        session,
                        safeRequestId,
                        safeCorrelationId,
                        DocumentServerTokenIssueStatus.FAILED,
                        SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SIGNING_FAILED,
                        request.safeSummary(),
                        "tokenSize",
                        material.keyId(),
                        material,
                        custody,
                        purpose);
            }
            final String tokenFingerprint = fingerprint(tokenValue.getBytes(StandardCharsets.UTF_8));
            final DocumentServerTokenIssueResult result = DocumentServerTokenIssueResult.success(
                    tokenValue,
                    TOKEN_TYPE,
                    material.keyId(),
                    material.jwsAlgorithm(),
                    policy.issuer(),
                    policy.audience(),
                    session.subjectId(),
                    issuedAt,
                    issuedAt,
                    expiresAt,
                    tokenId,
                    tokenFingerprint,
                    request.domainIds(),
                    request.permissionNames(),
                    policyFingerprint,
                    snapshot.sequence(),
                    material.providerId(),
                    material.providerFingerprint(),
                    safeRequestId,
                    safeCorrelationId);
            if (!recordSuccessAudit(session, result, request, material, custody, purpose)) {
                return DocumentServerTokenIssueResult.failure(
                        DocumentServerTokenIssueStatus.FAILED,
                        SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_AUDIT_FAILED);
            }
            return result;
        } catch (final SecretProviderException | IllegalArgumentException exception) {
            ignoreFailure(exception);
            return failure(
                    session,
                    safeRequestId,
                    safeCorrelationId,
                    DocumentServerTokenIssueStatus.FAILED,
                    SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_SIGNING_FAILED,
                    request.safeSummary(),
                    "signing",
                    policy.keyId(),
                    null,
                    custody,
                    purpose);
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private boolean recordSuccessAudit(
            final SubjectSession session,
            final DocumentServerTokenIssueResult result,
            final DocumentServerTokenIssueRequest request,
            final DocumentServerTokenVerificationMaterial material,
            final DocumentServerTokenCustody custody,
            final DocumentServerTokenPurpose purpose) {
        final LinkedHashMap<String, String> payload = auditPayload(
                result.requestId(),
                result.correlationId(),
                request.safeSummary(),
                "success",
                result.keyId(),
                material,
                custody,
                purpose);
        payload.put("issuer", result.issuer());
        payload.put("audience", result.audience());
        payload.put("algorithm", result.algorithm());
        payload.put("tokenId", result.tokenId());
        payload.put("tokenFingerprint", result.tokenFingerprint());
        payload.put("expiresAt", result.expiresAt().toString());
        payload.put("effectiveTtlSeconds", Long.toString(Duration.between(result.notBefore(), result.expiresAt()).toSeconds()));
        payload.put("policyFingerprint", result.policyFingerprint());
        payload.put("authorityGeneration", Long.toString(result.authorityGeneration()));
        try {
            auditSink.record(new SecurityAdministrationAuditEvent(
                    Instant.now(clock),
                    SecurityAdministrationOperation.DOCUMENT_SERVER_TOKEN_ISSUE,
                    session.subjectId(),
                    "documentServerToken",
                    result.tokenId(),
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_ISSUED,
                    payload));
            return true;
        } catch (final RuntimeException exception) {
            ignoreFailure(exception);
            return false;
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private DocumentServerTokenIssueResult failure(
            final SubjectSession session,
            final String requestId,
            final String correlationId,
            final DocumentServerTokenIssueStatus status,
            final SecurityAdministrationReason reason,
            final Map<String, String> requestSummary,
            final String failureField,
            final String keyId,
            final DocumentServerTokenVerificationMaterial material,
            final DocumentServerTokenCustody custody,
            final DocumentServerTokenPurpose purpose) {
        final LinkedHashMap<String, String> payload = auditPayload(
                requestId,
                correlationId,
                requestSummary,
                failureField,
                keyId,
                material,
                custody,
                purpose);
        try {
            auditSink.record(new SecurityAdministrationAuditEvent(
                    Instant.now(clock),
                    SecurityAdministrationOperation.DOCUMENT_SERVER_TOKEN_ISSUE,
                    session.subjectId(),
                    "documentServerToken",
                    NOT_ISSUED,
                    auditStatus(status),
                    reason,
                    payload));
        } catch (final RuntimeException exception) {
            ignoreFailure(exception);
        }
        return DocumentServerTokenIssueResult.failure(status, reason);
    }

    private LinkedHashMap<String, String> auditPayload(
            final String requestId,
            final String correlationId,
            final Map<String, String> requestSummary,
            final String outcome,
            final String keyId,
            final DocumentServerTokenVerificationMaterial material,
            final DocumentServerTokenCustody custody,
            final DocumentServerTokenPurpose purpose) {
        final LinkedHashMap<String, String> payload = new LinkedHashMap<>();
        payload.put("requestId", requestId);
        payload.put("correlationId", correlationId);
        payload.put("issuer", policy.issuer());
        payload.put("audience", policy.audience());
        payload.put("outcome", requireToken(outcome, "outcome", 64));
        payload.put("requestedDomainCount", requestSummary.getOrDefault("domainCount", "0"));
        payload.put("requestedPermissionCount", requestSummary.getOrDefault("permissionCount", "0"));
        payload.put("requestedTtlSeconds", requestSummary.getOrDefault("ttlSeconds", "0"));
        payload.put("tokenCustody", custody.name());
        payload.put("tokenPurpose", purpose.name());
        if (keyId != null) {
            payload.put("kid", requireToken(keyId, "keyId", 128));
        }
        if (material != null) {
            payload.put("algorithm", material.jwsAlgorithm());
            payload.put("signingProviderId", material.providerId());
            payload.put("signingProviderFingerprint", material.providerFingerprint());
            payload.put("publicKeyFingerprint", material.publicKeyFingerprint());
        }
        return payload;
    }

    private static String payloadJson(
            final DocumentServerTokenIssuerPolicy policy,
            final SubjectSession session,
            final DocumentServerTokenIssueRequest request,
            final String tokenId,
            final Instant issuedAt,
            final Instant expiresAt,
            final String policyFingerprint,
            final long authorityGeneration,
            final String keyRealmFingerprint) {
        final StringBuilder builder = new StringBuilder(768);
        builder.append('{');
        appendString(builder, "iss", policy.issuer());
        appendString(builder, "aud", request.audience());
        appendString(builder, "sub", session.subjectId());
        appendNumber(builder, "iat", issuedAt.getEpochSecond());
        appendNumber(builder, "nbf", issuedAt.getEpochSecond());
        appendNumber(builder, "exp", expiresAt.getEpochSecond());
        appendString(builder, "jti", tokenId);
        appendArray(builder, "dsd", request.domainIds());
        appendArray(builder, "dsp", request.permissionNames());
        appendString(builder, "clr", session.activeClearanceLabel());
        appendNumber(builder, "clrr", session.activeClearanceRank());
        appendArray(builder, "cmp", session.activeCompartments());
        appendString(builder, "itg", session.integrityLabel());
        appendNumber(builder, "itgr", session.integrityRank());
        appendString(builder, "aal", assuranceLevel(session));
        appendString(builder, "amr", session.authenticationMethod().name());
        appendString(builder, "apid", PROFILE_ID);
        appendString(builder, "pver", POLICY_VERSION);
        appendString(builder, "pfp", policyFingerprint);
        appendNumber(builder, "agen", authorityGeneration);
        appendString(builder, "krf", keyRealmFingerprint);
        appendString(builder, "sdom", session.securityDomainId());
        appendString(builder, "rdp", REDACTION_PROFILE);
        appendString(builder, "sid", session.sessionId());
        appendString(builder, "ctx", session.providerId());
        builder.append('}');
        return builder.toString();
    }

    private static Set<IdentityPermission> currentPermissions(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord subject) {
        final EnumSet<IdentityPermission> permissions = EnumSet.noneOf(IdentityPermission.class);
        for (final String roleId : subject.roleIds()) {
            for (final IdentityRoleRecord role : snapshot.roles()) {
                if (role.enabled() && role.roleId().equals(roleId)) {
                    permissions.addAll(role.permissions());
                }
            }
        }
        return Set.copyOf(permissions);
    }

    private static boolean domainPoliciesAllow(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord subject,
            final DocumentServerTokenIssueRequest request) {
        for (final String domainId : request.domainIds()) {
            final DocumentServerDomainPermissionPolicyRecord policy =
                    snapshot.documentServerDomainPermissionPolicy(domainId);
            if (policy == null || !policy.enabled()) {
                return false;
            }
            for (final IdentityPermission permission : request.permissions()) {
                if (!domainPolicyAllows(policy, subject, permission)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean domainPolicyAllows(
            final DocumentServerDomainPermissionPolicyRecord policy,
            final IdentitySubjectRecord subject,
            final IdentityPermission permission) {
        for (final DocumentServerPermissionGrantRecord grant : policy.grants()) {
            if (grant.enabled()
                    && grant.permissions().contains(permission)
                    && grantAppliesToSubject(grant, subject)) {
                return true;
            }
        }
        return false;
    }

    private static boolean grantAppliesToSubject(
            final DocumentServerPermissionGrantRecord grant,
            final IdentitySubjectRecord subject) {
        return switch (grant.principalKind()) {
            case SUBJECT -> grant.principalId().equals(subject.subjectId());
            case GROUP -> subject.groupIds().contains(grant.principalId());
            case ROLE -> subject.roleIds().contains(grant.principalId());
        };
    }

    private static boolean sessionCompatibleWithCurrentSubject(
            final SubjectSession session,
            final IdentitySubjectRecord subject) {
        return session.securityDomainId().equals(subject.securityDomainId())
                && session.activeClearanceRank() <= subject.maxClearanceRank()
                && subject.compartments().containsAll(session.activeCompartments())
                && session.integrityRank() <= subject.integrityRank();
    }

    /**
     * Reports whether an identity permission belongs to the closed document-server token
     * vocabulary.
     *
     * @param permission identity permission to inspect
     * @return {@code true} when the permission is a document-server permission
     */
    public static boolean documentPermission(final IdentityPermission permission) {
        Objects.requireNonNull(permission, "permission");
        return switch (permission) {
            case DOCUMENT_STORE,
                    DOCUMENT_READ_CURRENT,
                    DOCUMENT_READ_HISTORICAL,
                    DOCUMENT_LIST_VERSIONS,
                    DOCUMENT_READ_METADATA,
                    DOCUMENT_READ_PROJECTION,
                    DOCUMENT_READ_SNIPPET,
                    DOCUMENT_MATERIALIZE_RESULT,
                    DOCUMENT_REPORT_SOURCE_INDEXING_MARKER,
                    DOCUMENT_INDEX_FROM_SOURCE,
                    DOCUMENT_RECLASSIFY,
                    DOCUMENT_RETENTION_MUTATE,
                    DOCUMENT_PURGE,
                    DOCUMENT_TOKEN_ISSUE -> true;
            default -> false;
        };
    }

    private static SecurityAdministrationStatus auditStatus(final DocumentServerTokenIssueStatus status) {
        return switch (status) {
            case SUCCESS -> SecurityAdministrationStatus.SUCCESS;
            case DENIED -> SecurityAdministrationStatus.DENIED;
            case REJECTED -> SecurityAdministrationStatus.REJECTED;
            case UNAVAILABLE -> SecurityAdministrationStatus.UNSUPPORTED;
            case FAILED -> SecurityAdministrationStatus.FAILED;
        };
    }

    private static String assuranceLevel(final SubjectSession session) {
        return switch (session.authenticationMethod()) {
            case API_KEY -> "API_KEY";
            case LOCAL_PASSWORD_MFA -> "LOCAL_PASSWORD_MFA";
            case EXTERNAL_EVIDENCE -> "EXTERNAL_EVIDENCE";
            case DEVELOPMENT_TRUSTED_NAME -> "DEVELOPMENT_TRUSTED_NAME";
        };
    }

    static String policyFingerprint(
            final DocumentServerTokenIssuerPolicy policy,
            final long authorityGeneration) {
        final String text = "egothor-k10b-policy|"
                + policy.issuer()
                + '|'
                + policy.audience()
                + '|'
                + policy.maximumTtl().toSeconds()
                + '|'
                + authorityGeneration;
        return fingerprint(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void appendString(final StringBuilder builder, final String name, final String value) {
        appendComma(builder);
        builder.append('"').append(name).append("\":\"").append(quote(value)).append('"');
    }

    private static void appendNumber(final StringBuilder builder, final String name, final long value) {
        appendComma(builder);
        builder.append('"').append(name).append("\":").append(value);
    }

    private static void appendArray(final StringBuilder builder, final String name, final List<String> values) {
        appendComma(builder);
        builder.append('"').append(name).append("\":[");
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append('"').append(quote(values.get(index))).append('"');
        }
        builder.append(']');
    }

    private static void appendComma(final StringBuilder builder) {
        if (builder.length() > 1) {
            builder.append(',');
        }
    }

    private static String quote(final String value) {
        final String text = requireToken(value, "jsonValue", 512);
        final StringBuilder builder = new StringBuilder(text.length() + 8);
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            switch (character) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\b' -> builder.append("\\b");
                case '\f' -> builder.append("\\f");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (character < 0x20) {
                        throw new IllegalArgumentException("JSON value contains a control character.");
                    }
                    builder.append(character);
                }
            }
        }
        return builder.toString();
    }

    private static String base64Url(final byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(Objects.requireNonNull(value, "value"));
    }

    static String fingerprint(final byte[] value) {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
        final byte[] hash = digest.digest(Objects.requireNonNull(value, "value"));
        final char[] text = new char[hash.length * 2];
        for (int index = 0; index < hash.length; index++) {
            final int current = hash[index] & 0xff;
            text[index * 2] = HEX[current >>> 4];
            text[index * 2 + 1] = HEX[current & 0x0f];
        }
        return "sha256:" + new String(text);
    }

    static String requireToken(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        final String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > maxLength) {
            throw new IllegalArgumentException(name + " is outside the accepted bounds.");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            if (Character.isISOControl(trimmed.charAt(index))) {
                throw new IllegalArgumentException(name + " contains a control character.");
            }
        }
        return trimmed;
    }

    private static void ignoreFailure(final Exception exception) {
        Objects.requireNonNull(exception, "exception");
    }

    /**
     * Terminal status for a document-server token issuance attempt.
     */
    public enum DocumentServerTokenIssueStatus {
        /**
         * Token was issued and safe audit completed.
         */
        SUCCESS,
        /**
         * Current server authority denied the request.
         */
        DENIED,
        /**
         * Request shape or requested scope was invalid.
         */
        REJECTED,
        /**
         * A required signing dependency is unavailable.
         */
        UNAVAILABLE,
        /**
         * Issuance failed after authorization without disclosing token material.
         */
        FAILED
    }

    private enum DocumentServerTokenCustody {
        CALLER_SUPPLIED,
        BACKEND_SUBSTITUTE_NOT_EXPOSED
    }

    private enum DocumentServerTokenPurpose {
        DOCUMENT_SERVER_TOKEN_ISSUE,
        SEARCH_RESULT_MATERIALIZATION
    }

    record DocumentServerTokenIssuerPolicy(
            String issuer,
            String audience,
            String keyId,
            Duration defaultTtl,
            Duration maximumTtl) {

        DocumentServerTokenIssuerPolicy {
            issuer = requireToken(issuer, "issuer", 256);
            audience = requireToken(audience, "audience", 256);
            keyId = requireToken(keyId, "keyId", 128);
            defaultTtl = Objects.requireNonNull(defaultTtl, "defaultTtl");
            maximumTtl = Objects.requireNonNull(maximumTtl, "maximumTtl");
            if (defaultTtl.isZero() || defaultTtl.isNegative()
                    || maximumTtl.isZero()
                    || maximumTtl.isNegative()
                    || defaultTtl.compareTo(maximumTtl) > 0) {
                throw new IllegalArgumentException("Document-server token TTL policy is invalid.");
            }
        }

        static DocumentServerTokenIssuerPolicy defaults() {
            return new DocumentServerTokenIssuerPolicy(
                    DEFAULT_ISSUER,
                    DEFAULT_AUDIENCE,
                    DEFAULT_KEY_ID,
                    DEFAULT_TOKEN_TTL,
                    MAXIMUM_TOKEN_TTL);
        }
    }

    /**
     * Bounded request-scoping input for token issuance.
     *
     * <p>The request can narrow domains, document permissions, TTL, audience, and an optional safe
     * reason. It does not accept raw JWT authority claims.</p>
     *
     * @param domainIds requested document-store domain identifiers; {@code null} or empty means
     *        the baseline {@value DocumentServerTokenIssuerService#DEFAULT_DOCUMENT_STORE_DOMAIN}
     *        domain
     * @param permissions requested document-store permissions
     * @param requestedTtl requested token lifetime before server-side capping
     * @param audience requested audience; K10b accepts the configured document-server audience
     * @param reason optional safe operator reason or correlation text
     */
    public record DocumentServerTokenIssueRequest(
            List<String> domainIds,
            Set<IdentityPermission> permissions,
            Duration requestedTtl,
            String audience,
            String reason) {

        /**
         * Creates a validated request.
         */
        public DocumentServerTokenIssueRequest {
            domainIds = defaultDomainScope(domainIds);
            permissions = Set.copyOf(Objects.requireNonNull(permissions, "permissions"));
            if (permissions.isEmpty() || permissions.size() > MAX_PERMISSIONS) {
                throw new IllegalArgumentException("Document-server token permission scope is outside the accepted bounds.");
            }
            for (final IdentityPermission permission : permissions) {
                if (!documentPermission(permission)) {
                    throw new IllegalArgumentException("Document-server token permission scope is invalid.");
                }
            }
            requestedTtl = Objects.requireNonNull(requestedTtl, "requestedTtl");
            if (requestedTtl.isZero() || requestedTtl.isNegative()) {
                throw new IllegalArgumentException("Document-server token TTL must be positive.");
            }
            audience = requireToken(audience, "audience", 256);
            reason = reason == null ? "none" : requireToken(reason, "reason", 256);
        }

        List<String> permissionNames() {
            final TreeSet<String> names = new TreeSet<>();
            for (final IdentityPermission permission : permissions) {
                names.add(permission.name());
            }
            return List.copyOf(names);
        }

        Map<String, String> safeSummary() {
            return Map.of(
                    "domainCount", Integer.toString(domainIds.size()),
                    "permissionCount", Integer.toString(permissions.size()),
                    "ttlSeconds", Long.toString(requestedTtl.toSeconds()),
                    "reasonProvided", Boolean.toString(!"none".equals(reason)));
        }

        private static List<String> defaultDomainScope(final List<String> values) {
            if (values == null || values.isEmpty()) {
                return List.of(DEFAULT_DOCUMENT_STORE_DOMAIN);
            }
            if (values.size() > MAX_DOMAINS) {
                throw new IllegalArgumentException("domainIds is outside the accepted bounds.");
            }
            for (final String value : values) {
                final String domainId = requireToken(value, "domainIds", 128);
                if (!DEFAULT_DOCUMENT_STORE_DOMAIN.equals(domainId)) {
                    throw new IllegalArgumentException("Only the default document-store domain is supported.");
                }
            }
            return List.of(DEFAULT_DOCUMENT_STORE_DOMAIN);
        }

        @Override
        public String toString() {
            return "DocumentServerTokenIssueRequest[domainCount=" + domainIds.size()
                    + ",permissionCount=" + permissions.size()
                    + ",requestedTtlSeconds=" + requestedTtl.toSeconds()
                    + ",audience=" + audience
                    + ",reasonProvided=" + !"none".equals(reason) + ']';
        }
    }

    /**
     * Result of a document-server token issuance attempt.
     *
     * <p>Successful results contain the display-once compact JWS token. Failed results contain
     * only safe non-token markers and reason codes.</p>
     *
     * @param status terminal issuance status
     * @param reason safe reason code
     * @param tokenValue compact JWS token on success; safe marker otherwise
     * @param tokenType token type on success
     * @param keyId JWS {@code kid} on success
     * @param algorithm JWS algorithm on success
     * @param issuer JWT issuer on success
     * @param audience JWT audience on success
     * @param subjectId safe subject id on success
     * @param issuedAt issued-at time on success
     * @param notBefore not-before time on success
     * @param expiresAt expiry time on success
     * @param tokenId JWT id on success
     * @param tokenFingerprint safe token fingerprint on success
     * @param domainIds issued domain scope on success
     * @param permissionNames issued document permissions on success
     * @param policyFingerprint policy fingerprint on success
     * @param authorityGeneration authority generation on success
     * @param signingProviderId safe signing provider id on success
     * @param signingProviderFingerprint safe signing provider fingerprint on success
     * @param requestId request id on success
     * @param correlationId correlation id on success
     */
    public record DocumentServerTokenIssueResult(
            DocumentServerTokenIssueStatus status,
            SecurityAdministrationReason reason,
            String tokenValue,
            String tokenType,
            String keyId,
            String algorithm,
            String issuer,
            String audience,
            String subjectId,
            Instant issuedAt,
            Instant notBefore,
            Instant expiresAt,
            String tokenId,
            String tokenFingerprint,
            List<String> domainIds,
            List<String> permissionNames,
            String policyFingerprint,
            long authorityGeneration,
            String signingProviderId,
            String signingProviderFingerprint,
            String requestId,
            String correlationId) {

        /**
         * Creates a validated result.
         */
        public DocumentServerTokenIssueResult {
            status = Objects.requireNonNull(status, "status");
            reason = Objects.requireNonNull(reason, "reason");
            if (status == DocumentServerTokenIssueStatus.SUCCESS) {
                tokenValue = requireToken(tokenValue, "tokenValue", MAX_TOKEN_LENGTH);
                tokenType = requireToken(tokenType, "tokenType", 32);
                keyId = requireToken(keyId, "keyId", 128);
                algorithm = requireToken(algorithm, "algorithm", 32);
                issuer = requireToken(issuer, "issuer", 256);
                audience = requireToken(audience, "audience", 256);
                subjectId = requireToken(subjectId, "subjectId", 128);
                issuedAt = Objects.requireNonNull(issuedAt, "issuedAt");
                notBefore = Objects.requireNonNull(notBefore, "notBefore");
                expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
                tokenId = requireToken(tokenId, "tokenId", 128);
                tokenFingerprint = requireToken(tokenFingerprint, "tokenFingerprint", 96);
                domainIds = List.copyOf(Objects.requireNonNull(domainIds, "domainIds"));
                permissionNames = List.copyOf(Objects.requireNonNull(permissionNames, "permissionNames"));
                policyFingerprint = requireToken(policyFingerprint, "policyFingerprint", 96);
                signingProviderId = requireToken(signingProviderId, "signingProviderId", 64);
                signingProviderFingerprint = requireToken(
                        signingProviderFingerprint,
                        "signingProviderFingerprint",
                        96);
                requestId = requireToken(requestId, "requestId", 128);
                correlationId = requireToken(correlationId, "correlationId", 128);
            } else {
                tokenValue = requireToken(tokenValue, "tokenValue", MAX_TOKEN_LENGTH);
                tokenType = requireToken(tokenType, "tokenType", 32);
                keyId = requireToken(keyId, "keyId", 128);
                algorithm = requireToken(algorithm, "algorithm", 32);
                issuer = requireToken(issuer, "issuer", 256);
                audience = requireToken(audience, "audience", 256);
                subjectId = requireToken(subjectId, "subjectId", 128);
                issuedAt = Objects.requireNonNull(issuedAt, "issuedAt");
                notBefore = Objects.requireNonNull(notBefore, "notBefore");
                expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
                tokenId = requireToken(tokenId, "tokenId", 128);
                tokenFingerprint = requireToken(tokenFingerprint, "tokenFingerprint", 96);
                domainIds = List.of();
                permissionNames = List.of();
                policyFingerprint = requireToken(policyFingerprint, "policyFingerprint", 96);
                authorityGeneration = 0L;
                signingProviderId = requireToken(signingProviderId, "signingProviderId", 64);
                signingProviderFingerprint = requireToken(signingProviderFingerprint, "signingProviderFingerprint", 96);
                requestId = requireToken(requestId, "requestId", 128);
                correlationId = requireToken(correlationId, "correlationId", 128);
            }
        }

        static DocumentServerTokenIssueResult success(
                final String tokenValue,
                final String tokenType,
                final String keyId,
                final String algorithm,
                final String issuer,
                final String audience,
                final String subjectId,
                final Instant issuedAt,
                final Instant notBefore,
                final Instant expiresAt,
                final String tokenId,
                final String tokenFingerprint,
                final List<String> domainIds,
                final List<String> permissionNames,
                final String policyFingerprint,
                final long authorityGeneration,
                final String signingProviderId,
                final String signingProviderFingerprint,
                final String requestId,
                final String correlationId) {
            return new DocumentServerTokenIssueResult(
                    DocumentServerTokenIssueStatus.SUCCESS,
                    SecurityAdministrationReason.DOCUMENT_SERVER_TOKEN_ISSUED,
                    tokenValue,
                    tokenType,
                    keyId,
                    algorithm,
                    issuer,
                    audience,
                    subjectId,
                    issuedAt,
                    notBefore,
                    expiresAt,
                    tokenId,
                    tokenFingerprint,
                    domainIds,
                    permissionNames,
                    policyFingerprint,
                    authorityGeneration,
                    signingProviderId,
                    signingProviderFingerprint,
                    requestId,
                    correlationId);
        }

        static DocumentServerTokenIssueResult failure(
                final DocumentServerTokenIssueStatus status,
                final SecurityAdministrationReason reason) {
            return new DocumentServerTokenIssueResult(
                    status,
                    reason,
                    NOT_ISSUED,
                    "absent",
                    NOT_ISSUED,
                    "absent",
                    "absent",
                    "absent",
                    "absent",
                    Instant.EPOCH.atOffset(ZoneOffset.UTC).toInstant(),
                    Instant.EPOCH.atOffset(ZoneOffset.UTC).toInstant(),
                    Instant.EPOCH.atOffset(ZoneOffset.UTC).toInstant(),
                    NOT_ISSUED,
                    "sha256:0000000000000000000000000000000000000000000000000000000000000000",
                    List.of(),
                    List.of(),
                    "sha256:0000000000000000000000000000000000000000000000000000000000000000",
                    0L,
                    "absent",
                    "sha256:0000000000000000000000000000000000000000000000000000000000000000",
                    "not-applicable",
                    "not-applicable");
        }

        @Override
        public String toString() {
            return "DocumentServerTokenIssueResult[status=" + status
                    + ",reason=" + reason
                    + ",token=redacted"
                    + ",keyId=" + keyId
                    + ",tokenId=" + tokenId
                    + ",domainCount=" + domainIds.size()
                    + ",permissionCount=" + permissionNames.size() + ']';
        }
    }
}

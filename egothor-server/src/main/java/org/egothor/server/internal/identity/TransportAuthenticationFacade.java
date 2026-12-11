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

package org.egothor.server.internal.identity;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.configuration.EgothorTrustedProxyConfiguration;
import org.egothor.server.internal.security.SecurityAdministrationAuditSink;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Narrow T16 transport-facing authentication facade over the T6 authentication substrate.
 *
 * <p>The facade keeps package-private provider orchestration inside the identity layer while
 * allowing the HTTP transport to present API-key evidence as wipeable bytes and T17 trusted-proxy
 * certificate fingerprint evidence as normalized T6 external evidence. It does not implement OAuth,
 * OIDC, SAML, direct mTLS termination, proxy source validation, certificate-chain validation,
 * certificate lifecycle management, or session registries.</p>
 */
public final class TransportAuthenticationFacade {

    /**
     * Built-in local username/password/TOTP provider id used by browser login.
     */
    public static final String LOCAL_PASSWORD_MFA_PROVIDER_ID = "local-provider";

    private final AuthenticationService authenticationService;
    private final ApiKeyIssuer apiKeyIssuer;
    private final IdentityRepository repository;
    private final Clock clock;
    private final SubjectSessionFactory sessionFactory;

    private TransportAuthenticationFacade(
            final AuthenticationService authenticationService,
            final ApiKeyIssuer apiKeyIssuer,
            final IdentityRepository repository,
            final Clock clock) {
        this.authenticationService = Objects.requireNonNull(authenticationService, "authenticationService");
        this.apiKeyIssuer = Objects.requireNonNull(apiKeyIssuer, "apiKeyIssuer");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.sessionFactory = new SubjectSessionFactory();
    }

    /**
     * Creates a production-capable API-key transport facade.
     *
     * @param repository identity repository
     * @param secretResolutionService secret resolver for API-key verifier secrets
     * @param runtimeMode configured runtime mode
     * @param accessControlMode configured access-control mode
     * @param clock deterministic authentication clock
     * @param secretReferences safe key-reference lookup map
     * @return transport authentication facade
     */
    public static TransportAuthenticationFacade apiKey(
            final IdentityRepository repository,
            final SecretResolutionService secretResolutionService,
            final EgothorServerRuntimeMode runtimeMode,
            final EgothorAccessControlMode accessControlMode,
            final Clock clock,
            final Map<String, KeyReference> secretReferences) {
        return apiKey(
                repository,
                secretResolutionService,
                runtimeMode,
                accessControlMode,
                clock,
                secretReferences,
                new SecureRandom());
    }

    /**
     * Creates a production-capable facade for API keys and trusted-proxy certificate evidence.
     *
     * <p>The caller remains responsible for verifying the reverse-proxy source boundary and
     * validating all HTTP headers before invoking {@link #authenticateTrustedProxyCertificate}. This
     * method only registers the existing T6 external-evidence provider so certificate fingerprint
     * evidence can resolve through explicit existing external identity mappings.</p>
     *
     * @param repository identity repository
     * @param secretResolutionService secret resolver for API-key verifier secrets
     * @param runtimeMode configured runtime mode
     * @param accessControlMode configured access-control mode
     * @param clock deterministic authentication clock
     * @param secretReferences safe key-reference lookup map
     * @param trustedProxyProviderId external provider id for trusted-proxy evidence
     * @return transport authentication facade
     */
    public static TransportAuthenticationFacade apiKeyAndTrustedProxy(
            final IdentityRepository repository,
            final SecretResolutionService secretResolutionService,
            final EgothorServerRuntimeMode runtimeMode,
            final EgothorAccessControlMode accessControlMode,
            final Clock clock,
            final Map<String, KeyReference> secretReferences,
            final String trustedProxyProviderId) {
        return apiKeyAndTrustedProxy(
                repository,
                secretResolutionService,
                runtimeMode,
                accessControlMode,
                clock,
                secretReferences,
                trustedProxyProviderId,
                SecurityAdministrationAuditSink.noOp(),
                new SecureRandom());
    }

    /**
     * Creates a production-capable facade for API keys and trusted-proxy certificate evidence with
     * an authentication-time enrollment audit sink.
     *
     * @param repository identity repository
     * @param secretResolutionService secret resolver for API-key verifier secrets
     * @param runtimeMode configured runtime mode
     * @param accessControlMode configured access-control mode
     * @param clock deterministic authentication clock
     * @param secretReferences safe key-reference lookup map
     * @param trustedProxyProviderId external provider id for trusted-proxy evidence
     * @param auditSink redacted security audit sink, or {@code null} for an explicit no-op sink
     * @return transport authentication facade
     */
    public static TransportAuthenticationFacade apiKeyAndTrustedProxy(
            final IdentityRepository repository,
            final SecretResolutionService secretResolutionService,
            final EgothorServerRuntimeMode runtimeMode,
            final EgothorAccessControlMode accessControlMode,
            final Clock clock,
            final Map<String, KeyReference> secretReferences,
            final String trustedProxyProviderId,
            final SecurityAdministrationAuditSink auditSink) {
        return apiKeyAndTrustedProxy(
                repository,
                secretResolutionService,
                runtimeMode,
                accessControlMode,
                clock,
                secretReferences,
                trustedProxyProviderId,
                auditSink,
                new SecureRandom());
    }

    /**
     * Creates a production-capable facade for API keys and trusted-proxy certificate evidence with
     * a caller-owned random source.
     *
     * @param repository identity repository
     * @param secretResolutionService secret resolver for API-key verifier secrets
     * @param runtimeMode configured runtime mode
     * @param accessControlMode configured access-control mode
     * @param clock deterministic authentication clock
     * @param secretReferences safe key-reference lookup map
     * @param trustedProxyProviderId external provider id for trusted-proxy evidence
     * @param secureRandom random source for API-key issuance
     * @return transport authentication facade
     */
    public static TransportAuthenticationFacade apiKeyAndTrustedProxy(
            final IdentityRepository repository,
            final SecretResolutionService secretResolutionService,
            final EgothorServerRuntimeMode runtimeMode,
            final EgothorAccessControlMode accessControlMode,
            final Clock clock,
            final Map<String, KeyReference> secretReferences,
            final String trustedProxyProviderId,
            final SecureRandom secureRandom) {
        return apiKeyAndTrustedProxy(
                repository,
                secretResolutionService,
                runtimeMode,
                accessControlMode,
                clock,
                secretReferences,
                trustedProxyProviderId,
                SecurityAdministrationAuditSink.noOp(),
                secureRandom);
    }

    /**
     * Creates a production-capable facade for API keys and trusted-proxy certificate evidence with
     * caller-owned audit and random sources.
     *
     * @param repository identity repository
     * @param secretResolutionService secret resolver for API-key verifier secrets
     * @param runtimeMode configured runtime mode
     * @param accessControlMode configured access-control mode
     * @param clock deterministic authentication clock
     * @param secretReferences safe key-reference lookup map
     * @param trustedProxyProviderId external provider id for trusted-proxy evidence
     * @param auditSink redacted security audit sink, or {@code null} for an explicit no-op sink
     * @param secureRandom random source for API-key issuance
     * @return transport authentication facade
     */
    public static TransportAuthenticationFacade apiKeyAndTrustedProxy(
            final IdentityRepository repository,
            final SecretResolutionService secretResolutionService,
            final EgothorServerRuntimeMode runtimeMode,
            final EgothorAccessControlMode accessControlMode,
            final Clock clock,
            final Map<String, KeyReference> secretReferences,
            final String trustedProxyProviderId,
            final SecurityAdministrationAuditSink auditSink,
            final SecureRandom secureRandom) {
        final SecurityAdministrationAuditSink sink = auditSink == null
                ? SecurityAdministrationAuditSink.noOp()
                : auditSink;
        final AuthenticationProviderRegistry registry = AuthenticationProviderRegistry.of(
                List.of(
                        new ApiKeyAuthenticationProvider("api-key", secretResolutionService),
                        new LocalPasswordMfaAuthenticationProvider(
                                LOCAL_PASSWORD_MFA_PROVIDER_ID,
                                secretResolutionService),
                        new ExternalEvidenceAuthenticationProvider(
                                trustedProxyProviderId,
                                new ExternalEnrollmentService(repository, clock, sink))),
                runtimeMode);
        final AuthenticationRuntimeContext context = AuthenticationRuntimeContext.of(
                runtimeMode,
                accessControlMode,
                clock,
                secretReferences);
        return new TransportAuthenticationFacade(
                new AuthenticationService(repository, registry, context),
                new ApiKeyIssuer(
                        repository,
                        secretResolutionService,
                        context.secretReferenceResolver(),
                        Objects.requireNonNull(secureRandom, "secureRandom")),
                repository,
                clock);
    }

    /**
     * Creates a production-capable API-key transport facade with a caller-owned random source.
     *
     * <p>This overload is intended for deterministic in-repository tests and controlled runtime
     * assembly where the random source is explicitly owned by the embedding server.</p>
     *
     * @param repository identity repository
     * @param secretResolutionService secret resolver for API-key verifier secrets
     * @param runtimeMode configured runtime mode
     * @param accessControlMode configured access-control mode
     * @param clock deterministic authentication clock
     * @param secretReferences safe key-reference lookup map
     * @param secureRandom random source for API-key issuance
     * @return transport authentication facade
     */
    public static TransportAuthenticationFacade apiKey(
            final IdentityRepository repository,
            final SecretResolutionService secretResolutionService,
            final EgothorServerRuntimeMode runtimeMode,
            final EgothorAccessControlMode accessControlMode,
            final Clock clock,
            final Map<String, KeyReference> secretReferences,
            final SecureRandom secureRandom) {
        final AuthenticationProviderRegistry registry = AuthenticationProviderRegistry.of(
                List.of(
                        new ApiKeyAuthenticationProvider("api-key", secretResolutionService),
                        new LocalPasswordMfaAuthenticationProvider(
                                LOCAL_PASSWORD_MFA_PROVIDER_ID,
                                secretResolutionService)),
                runtimeMode);
        final AuthenticationRuntimeContext context = AuthenticationRuntimeContext.of(
                runtimeMode,
                accessControlMode,
                clock,
                secretReferences);
        return new TransportAuthenticationFacade(
                new AuthenticationService(repository, registry, context),
                new ApiKeyIssuer(
                        repository,
                        secretResolutionService,
                        context.secretReferenceResolver(),
                        Objects.requireNonNull(secureRandom, "secureRandom")),
                repository,
                clock);
    }

    /**
     * Authenticates one presented API-key token.
     *
     * @param presentedApiKey caller-owned token bytes; copied and wiped by T6 request ownership
     * @return redacted authentication outcome
     */
    public TransportAuthenticationOutcome authenticateApiKey(final byte[] presentedApiKey) {
        Objects.requireNonNull(presentedApiKey, "presentedApiKey");
        final AuthenticationResult result = authenticationService.authenticate(AuthenticationRequest.apiKey(
                "api-key",
                WipeableSecret.copyOf(presentedApiKey),
                null,
                0,
                List.of()));
        if (result.authenticated()) {
            return TransportAuthenticationOutcome.authenticated(result.session());
        }
        return TransportAuthenticationOutcome.failed(result.failureReason().name());
    }

    /**
     * Authenticates a local username/password/TOTP credential set for browser login.
     *
     * @param username presented local username
     * @param password caller-owned password bytes; copied and wiped by T6 request ownership
     * @param totpCode caller-owned TOTP code bytes; copied and wiped by T6 request ownership
     * @return redacted authentication outcome
     */
    public TransportAuthenticationOutcome authenticateLocalPasswordMfa(
            final String username,
            final byte[] password,
            final byte[] totpCode) {
        Objects.requireNonNull(password, "password");
        Objects.requireNonNull(totpCode, "totpCode");
        final AuthenticationResult result = authenticationService.authenticate(AuthenticationRequest.localPasswordMfa(
                LOCAL_PASSWORD_MFA_PROVIDER_ID,
                username,
                WipeableSecret.copyOf(password),
                WipeableSecret.copyOf(totpCode),
                null,
                0,
                List.of()));
        if (result.authenticated()) {
            return TransportAuthenticationOutcome.authenticated(result.session());
        }
        return TransportAuthenticationOutcome.failed(result.failureReason().name());
    }

    /**
     * Re-materializes a browser-session authenticated subject from the current repository state.
     *
     * <p>The method does not re-verify a password or TOTP code. It accepts only an already validated
     * server-side browser-session record and then checks that the subject and matching local
     * credential remain enabled and within their validity windows before issuing a fresh
     * non-persistent {@link SubjectSession} value.</p>
     *
     * @param subjectId authenticated subject id recorded in the browser-session store
     * @param username local username recorded in the browser-session store
     * @param browserSessionExpiresAt browser-session expiry
     * @return redacted authentication outcome
     */
    public TransportAuthenticationOutcome restoreLocalBrowserSession(
            final String subjectId,
            final String username,
            final Instant browserSessionExpiresAt) {
        Objects.requireNonNull(browserSessionExpiresAt, "browserSessionExpiresAt");
        final IdentityRepositorySnapshot snapshot = repository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null || !subject.enabled()) {
            return TransportAuthenticationOutcome.failed("SUBJECT_UNAVAILABLE");
        }
        final LocalPasswordCredentialRecord credential = localCredential(snapshot, subjectId, username);
        if (credential == null || !credential.enabled()) {
            return TransportAuthenticationOutcome.failed("LOCAL_CREDENTIAL_UNAVAILABLE");
        }
        if (LocalPasswordCredentialRecord.MFA_STATE_PENDING_REBIND.equals(credential.mfaRecoveryState())) {
            return TransportAuthenticationOutcome.failed("LOCAL_CREDENTIAL_UNAVAILABLE");
        }
        final Instant now = Instant.now(clock);
        if (credential.notBefore() != null && now.isBefore(Instant.parse(credential.notBefore()))) {
            return TransportAuthenticationOutcome.failed("LOCAL_CREDENTIAL_UNAVAILABLE");
        }
        if (credential.notAfter() != null && !now.isBefore(Instant.parse(credential.notAfter()))) {
            return TransportAuthenticationOutcome.failed("LOCAL_CREDENTIAL_UNAVAILABLE");
        }
        try {
            return TransportAuthenticationOutcome.authenticated(sessionFactory.createDefault(
                    snapshot,
                    subject,
                    AuthenticationMethod.LOCAL_PASSWORD_MFA,
                    LOCAL_PASSWORD_MFA_PROVIDER_ID,
                    browserSessionExpiresAt,
                    clock));
        } catch (final SessionCreationException exception) {
            return TransportAuthenticationOutcome.failed(exception.reason().name());
        }
    }

    /**
     * Re-materializes a browser-session authenticated subject created from trusted external
     * evidence.
     *
     * <p>The method does not reprocess raw external evidence. It accepts only an already validated
     * server-side browser-session record and then checks that the subject, external provider, and
     * original external binding remain enabled before issuing a fresh non-persistent
     * {@link SubjectSession} value.</p>
     *
     * @param subjectId authenticated subject id recorded in the browser-session store
     * @param providerId external provider id recorded in the browser-session store
     * @param externalBindingId external binding id recorded in the browser-session store
     * @param browserSessionExpiresAt browser-session expiry
     * @return redacted authentication outcome
     */
    public TransportAuthenticationOutcome restoreExternalBrowserSession(
            final String subjectId,
            final String providerId,
            final String externalBindingId,
            final Instant browserSessionExpiresAt) {
        Objects.requireNonNull(browserSessionExpiresAt, "browserSessionExpiresAt");
        final IdentityRepositorySnapshot snapshot = repository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null
                || !subject.enabled()
                || !snapshot.hasEnabledExternalProvider(providerId)
                || !snapshot.hasEnabledExternalSessionMapping(externalBindingId, subjectId, providerId)) {
            return TransportAuthenticationOutcome.failed("EXTERNAL_SESSION_UNAVAILABLE");
        }
        try {
            return TransportAuthenticationOutcome.authenticated(sessionFactory.createDefault(
                    snapshot,
                    subject,
                    AuthenticationMethod.EXTERNAL_EVIDENCE,
                    providerId,
                    browserSessionExpiresAt,
                    clock));
        } catch (final SessionCreationException exception) {
            return TransportAuthenticationOutcome.failed(exception.reason().name());
        }
    }

    /**
     * Authenticates trusted reverse-proxy client-certificate evidence through T6 external mappings.
     *
     * <p>The supplied certificate fingerprint may be raw 64-character hex or a normalized
     * {@code sha256:} value. Unknown fingerprints, missing provider descriptors, disabled providers,
     * and ambiguous bindings fail closed through the existing T6 external-evidence provider. The
     * method does not inspect raw certificate material and never creates subjects or bindings.</p>
     *
     * @param trustedProxyProviderId T6 external provider id
     * @param normalizedCertificateFingerprint raw hex or normalized {@code sha256:} certificate fingerprint
     * @param issuer optional bounded issuer evidence
     * @param subject optional bounded subject evidence
     * @param serial optional bounded serial evidence
     * @param observedAt normalized observation instant
     * @return redacted authentication outcome
     */
    public TransportAuthenticationOutcome authenticateTrustedProxyCertificate(
            final String trustedProxyProviderId,
            final String normalizedCertificateFingerprint,
            final String issuer,
            final String subject,
            final String serial,
            final Instant observedAt) {
        Objects.requireNonNull(observedAt, "observedAt");
        final String fingerprint = normalizeTrustedProxyFingerprint(normalizedCertificateFingerprint);
        final ExternalIdentityEvidence evidence = new ExternalIdentityEvidence(
                trustedProxyProviderId,
                "MTLS_CLIENT_CERTIFICATE",
                "egothor-trusted-proxy-mtls-v1",
                issuer,
                "egothor-server",
                fingerprint,
                "trusted-reverse-proxy",
                fingerprint,
                observedAt.toString(),
                null,
                serial == null ? "CERTIFICATE_VERIFIED" : "CERTIFICATE_VERIFIED_SERIAL_BOUND",
                null,
                fingerprint,
                trustedProxyMetadataDigest(subject, serial));
        final AuthenticationResult result = authenticationService.authenticate(AuthenticationRequest.externalEvidence(
                trustedProxyProviderId,
                evidence,
                null,
                0,
                List.of()));
        if (result.authenticated()) {
            return TransportAuthenticationOutcome.authenticated(result.session());
        }
        return TransportAuthenticationOutcome.failed(result.failureReason().name());
    }

    /**
     * Authenticates normalized OIDC evidence supplied by a configured trusted reverse proxy.
     *
     * <p>The method is intentionally not an OIDC protocol implementation. It accepts only already
     * normalized evidence from the HTTP trusted-proxy boundary and delegates binding, enrollment,
     * and subject-session decisions to the existing external-evidence authentication provider.</p>
     *
     * @param providerId T6 external provider id
     * @param stableExternalSubjectId stable normalized subject identifier
     * @param issuer optional bounded issuer evidence
     * @param audience optional bounded audience evidence
     * @param claimsDigest optional SHA-256 digest of supporting normalized claims
     * @param observedAt normalized observation instant
     * @return redacted authentication outcome
     */
    public TransportAuthenticationOutcome authenticateTrustedProxyOidcEvidence(
            final String providerId,
            final String stableExternalSubjectId,
            final String issuer,
            final String audience,
            final String claimsDigest,
            final Instant observedAt) {
        Objects.requireNonNull(observedAt, "observedAt");
        final String proofFingerprint = trustedProxyOidcProofFingerprint(
                providerId,
                stableExternalSubjectId,
                issuer,
                audience,
                claimsDigest,
                observedAt);
        final ExternalIdentityEvidence evidence = new ExternalIdentityEvidence(
                providerId,
                "OIDC_AUTHENTICATED_SUBJECT",
                "egothor-oauth2-proxy-oidc-v1",
                issuer,
                audience,
                stableExternalSubjectId,
                "trusted-reverse-proxy-oauth2-proxy",
                proofFingerprint,
                observedAt.toString(),
                null,
                "PROXY_SESSION_VERIFIED",
                null,
                null,
                claimsDigest);
        final AuthenticationResult result = authenticationService.authenticate(AuthenticationRequest.externalEvidence(
                providerId,
                evidence,
                null,
                0,
                List.of()));
        if (result.authenticated()) {
            final IdentityRepositorySnapshot snapshot = repository.load();
            ExternalIdentityMappingRecord mapping = snapshot.enabledExternalMappingForSession(
                    providerId,
                    stableExternalSubjectId,
                    result.session().subjectId());
            if (mapping == null) {
                mapping = snapshot.enabledExternalMappingForSession(
                        providerId,
                        ExternalEnrollmentService.externalSubjectHash(evidence),
                        result.session().subjectId());
            }
            if (mapping == null) {
                return TransportAuthenticationOutcome.failed("EXTERNAL_BINDING_UNAVAILABLE");
            }
            return TransportAuthenticationOutcome.authenticated(result.session(), mapping.mappingId());
        }
        return TransportAuthenticationOutcome.failed(result.failureReason().name());
    }

    /**
     * Authenticates normalized SAML evidence supplied by a configured trusted reverse proxy and
     * SAML SP sidecar.
     *
     * <p>The method is intentionally not a SAML protocol implementation. It accepts only already
     * normalized evidence from the HTTP trusted-proxy boundary after the sidecar has completed SAML
     * response validation, ACS processing, and sidecar session checks. EGOTHOR stores no SAML
     * assertion, raw attribute, token, or provider secret material.</p>
     *
     * @param providerId T6 external provider id
     * @param stableExternalSubjectId stable normalized subject identifier
     * @param issuer optional bounded IdP issuer evidence
     * @param audience optional bounded SP audience evidence
     * @param attributesDigest optional SHA-256 digest of supporting normalized attributes
     * @param observedAt normalized observation instant
     * @return redacted authentication outcome
     */
    public TransportAuthenticationOutcome authenticateTrustedProxySamlEvidence(
            final String providerId,
            final String stableExternalSubjectId,
            final String issuer,
            final String audience,
            final String attributesDigest,
            final Instant observedAt) {
        Objects.requireNonNull(observedAt, "observedAt");
        final IdentityRepositorySnapshot initialSnapshot = repository.load();
        if (!initialSnapshot.hasEnabledSamlSidecarProvider(providerId)) {
            return TransportAuthenticationOutcome.failed("EXTERNAL_PROVIDER_UNAVAILABLE");
        }
        final String proofFingerprint = trustedProxySamlProofFingerprint(
                providerId,
                stableExternalSubjectId,
                issuer,
                audience,
                attributesDigest,
                observedAt);
        final ExternalIdentityEvidence evidence = new ExternalIdentityEvidence(
                providerId,
                "SAML_AUTHENTICATED_SUBJECT",
                "egothor-saml-sidecar-v1",
                issuer,
                audience,
                stableExternalSubjectId,
                "trusted-reverse-proxy-saml-sidecar",
                proofFingerprint,
                observedAt.toString(),
                null,
                "SIDECAR_SESSION_VERIFIED",
                null,
                null,
                attributesDigest);
        final AuthenticationResult result = authenticationService.authenticate(AuthenticationRequest.externalEvidence(
                providerId,
                evidence,
                null,
                0,
                List.of()));
        if (result.authenticated()) {
            ExternalIdentityMappingRecord mapping = initialSnapshot.enabledExternalMappingForSession(
                    providerId,
                    stableExternalSubjectId,
                    result.session().subjectId());
            if (mapping == null) {
                mapping = initialSnapshot.enabledExternalMappingForSession(
                        providerId,
                        ExternalEnrollmentService.externalSubjectHash(evidence),
                        result.session().subjectId());
            }
            if (mapping == null) {
                return TransportAuthenticationOutcome.failed("EXTERNAL_BINDING_UNAVAILABLE");
            }
            return TransportAuthenticationOutcome.authenticated(result.session(), mapping.mappingId());
        }
        return TransportAuthenticationOutcome.failed(result.failureReason().name());
    }

    private static String trustedProxyMetadataDigest(final String subject, final String serial) {
        if (subject == null && serial == null) {
            return null;
        }
        final String canonical = "egothor-trusted-proxy-mtls-supporting-evidence-v1\n"
                + "subject=" + (subject == null ? "-1" : subject.length() + ":" + subject) + '\n'
                + "serial=" + (serial == null ? "-1" : serial.length() + ":" + serial) + '\n';
        return AuthenticationCrypto.sha256Fingerprint(canonical.getBytes(StandardCharsets.UTF_8));
    }

    private static String trustedProxyOidcProofFingerprint(
            final String providerId,
            final String stableExternalSubjectId,
            final String issuer,
            final String audience,
            final String claimsDigest,
            final Instant observedAt) {
        final String canonical = "egothor-trusted-proxy-oidc-evidence-v1\n"
                + "providerId=" + providerId.length() + ":" + providerId + '\n'
                + "stableExternalSubjectId=" + stableExternalSubjectId.length() + ":" + stableExternalSubjectId + '\n'
                + "issuer=" + optionalCanonical(issuer) + '\n'
                + "audience=" + optionalCanonical(audience) + '\n'
                + "claimsDigest=" + optionalCanonical(claimsDigest) + '\n'
                + "observedAt=" + observedAt + '\n';
        return AuthenticationCrypto.sha256Fingerprint(canonical.getBytes(StandardCharsets.UTF_8));
    }

    private static String trustedProxySamlProofFingerprint(
            final String providerId,
            final String stableExternalSubjectId,
            final String issuer,
            final String audience,
            final String attributesDigest,
            final Instant observedAt) {
        final String canonical = "egothor-trusted-proxy-saml-evidence-v1\n"
                + "providerId=" + providerId.length() + ":" + providerId + '\n'
                + "stableExternalSubjectId=" + stableExternalSubjectId.length() + ":" + stableExternalSubjectId + '\n'
                + "issuer=" + optionalCanonical(issuer) + '\n'
                + "audience=" + optionalCanonical(audience) + '\n'
                + "attributesDigest=" + optionalCanonical(attributesDigest) + '\n'
                + "observedAt=" + observedAt + '\n';
        return AuthenticationCrypto.sha256Fingerprint(canonical.getBytes(StandardCharsets.UTF_8));
    }

    private static String optionalCanonical(final String value) {
        return value == null ? "-1" : value.length() + ":" + value;
    }

    private static LocalPasswordCredentialRecord localCredential(
            final IdentityRepositorySnapshot snapshot,
            final String subjectId,
            final String username) {
        final String normalizedUsername = IdentityValidation.validateLocalUsername(username);
        final String normalizedSubjectId = IdentityValidation.validateSubjectId(subjectId);
        for (final LocalPasswordCredentialRecord credential : snapshot.localPasswordCredentials()) {
            if (normalizedSubjectId.equals(credential.subjectId())
                    && LOCAL_PASSWORD_MFA_PROVIDER_ID.equals(credential.providerId())
                    && normalizedUsername.equals(credential.username())) {
                return credential;
            }
        }
        return null;
    }

    private static String normalizeTrustedProxyFingerprint(final String value) {
        Objects.requireNonNull(value, "normalizedCertificateFingerprint");
        if (value.startsWith("sha256:")) {
            return IdentityValidation.validateSha256Fingerprint(value, "normalizedCertificateFingerprint");
        }
        final String lower = value.toLowerCase(java.util.Locale.ROOT);
        IdentityValidation.validateLowerHex(lower, "normalizedCertificateFingerprint", 64, 64);
        return "sha256:" + lower;
    }

    /**
     * Issues a one-time API-key token through the existing T6 issuer and authorization rules.
     *
     * <p>The returned plaintext token is intended only for immediate delivery to the caller over a
     * secure transport boundary. The persisted repository state contains only the credential
     * verifier and safe metadata.</p>
     *
     * @param subjectId subject that will own the API-key credential
     * @param verificationSecretRef safe verifier-secret reference id
     * @param verificationSecretReference verifier-secret provider reference
     * @param notBefore optional activation instant
     * @param notAfter optional expiration instant
     * @param authorizingSession session authorizing the T6 API-key issuance operation
     * @return one-time issued API key
     */
    public IssuedTransportApiKey issueApiKey(
            final String subjectId,
            final String verificationSecretRef,
            final KeyReference verificationSecretReference,
            final Instant notBefore,
            final Instant notAfter,
            final SubjectSession authorizingSession) {
        final IdentityOperationAuthorization authorization = new IdentityOperationAuthorizer().authorizeSession(
                Objects.requireNonNull(authorizingSession, "authorizingSession"),
                IdentityOperation.ISSUE_API_KEY);
        final IssuedApiKey issued = apiKeyIssuer.issueApiKey(
                subjectId,
                verificationSecretRef,
                verificationSecretReference,
                notBefore,
                notAfter,
                authorization);
        return new IssuedTransportApiKey(issued.credentialId(), issued.plaintextToken());
    }

    /**
     * Disables an existing API-key credential through the existing T6 issuer and authorization
     * rules.
     *
     * @param credentialId API-key credential identifier
     * @param authorizingSession session authorizing the T6 API-key disable operation
     */
    public void disableApiKey(
            final String credentialId,
            final SubjectSession authorizingSession) {
        final IdentityOperationAuthorization authorization = new IdentityOperationAuthorizer().authorizeSession(
                Objects.requireNonNull(authorizingSession, "authorizingSession"),
                IdentityOperation.DISABLE_API_KEY);
        apiKeyIssuer.disableApiKey(credentialId, authorization);
    }

    /**
     * Redacted transport authentication outcome.
     *
     * @param authenticated whether authentication succeeded
     * @param session authenticated session, or {@code null}
     * @param diagnostic safe diagnostic code, or {@code NONE}
     * @param externalBindingId safe external binding reference for trusted external sessions
     */
    public record TransportAuthenticationOutcome(
            boolean authenticated,
            SubjectSession session,
            String diagnostic,
            String externalBindingId) {

        /**
         * Creates a validated outcome.
         */
        public TransportAuthenticationOutcome {
            if (authenticated) {
                session = Objects.requireNonNull(session, "session");
                diagnostic = "AUTHENTICATED";
            } else {
                if (session != null) {
                    throw new IdentityRepositoryFormatException("Failed transport authentication must not carry a session.");
                }
                if (externalBindingId != null) {
                    throw new IdentityRepositoryFormatException(
                            "Failed transport authentication must not carry an external binding reference.");
                }
                diagnostic = IdentityValidation.validateReference(diagnostic, "diagnostic");
            }
            if (externalBindingId != null) {
                externalBindingId = IdentityValidation.validateMachineId(externalBindingId, "externalBindingId");
            }
        }

        static TransportAuthenticationOutcome authenticated(final SubjectSession session) {
            return new TransportAuthenticationOutcome(true, session, "AUTHENTICATED", null);
        }

        static TransportAuthenticationOutcome authenticated(
                final SubjectSession session,
                final String externalBindingId) {
            return new TransportAuthenticationOutcome(true, session, "AUTHENTICATED", externalBindingId);
        }

        static TransportAuthenticationOutcome failed(final String diagnostic) {
            return new TransportAuthenticationOutcome(false, null, diagnostic, null);
        }
    }

    /**
     * One-time API-key issuance result for transport provisioning.
     *
     * @param credentialId persisted credential id
     * @param plaintextToken one-time plaintext token; caller owns and must close it
     */
    public record IssuedTransportApiKey(String credentialId, WipeableSecret plaintextToken) implements AutoCloseable {

        /**
         * Creates a validated issuance result.
         */
        public IssuedTransportApiKey {
            credentialId = IdentityValidation.validateMachineId(credentialId, "credentialId");
            plaintextToken = Objects.requireNonNull(plaintextToken, "plaintextToken");
        }

        @Override
        public void close() {
            plaintextToken.close();
        }

        @Override
        public String toString() {
            return "IssuedTransportApiKey[credentialId=" + credentialId + ",plaintextToken=<redacted>]";
        }
    }
}

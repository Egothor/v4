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

import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.SecretResolutionService;

/**
 * Test-only support for creating explicit T6 trusted-proxy certificate bindings.
 */
public final class TrustedProxyAuthenticationTestSupport {

    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String PROVIDER_ID = "trusted-proxy-mtls";
    private static final String SHA_C = "sha256:" + "c".repeat(64);
    private static final String SHA_D = "sha256:" + "d".repeat(64);

    private TrustedProxyAuthenticationTestSupport() {
        throw new AssertionError("No instances of TrustedProxyAuthenticationTestSupport are allowed.");
    }

    /**
     * Creates an explicit trusted-proxy certificate binding and returns a matching transport facade.
     *
     * @param repository identity repository containing the bound subject
     * @param normalizedFingerprint normalized {@code sha256:} certificate fingerprint
     * @param clock deterministic authentication clock
     * @return transport facade with API-key and trusted-proxy providers registered
     */
    public static TransportAuthenticationFacade boundTrustedProxyFacade(
            final FileIdentityRepository repository,
            final String normalizedFingerprint,
            final Clock clock) {
        installTrustedProxyProvider(repository);
        final AuthenticationRuntimeContext runtimeContext = AuthenticationRuntimeContext.of(
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                clock,
                Map.of());
        new ExternalIdentityBindingService(repository, runtimeContext)
                .createBinding(
                        SUBJECT_ID,
                        trustedProxyEvidence(normalizedFingerprint, clock),
                        new IdentityOperationAuthorization(
                                true,
                                IdentityOperation.CREATE_EXTERNAL_BINDING,
                                SUBJECT_ID,
                                BindingAuthorizationKind.ADMIN_APPROVED,
                                SHA_C));
        return TransportAuthenticationFacade.apiKeyAndTrustedProxy(
                repository,
                new SecretResolutionService(SecretProviderRegistry.testDefaults(name -> null, Map.of())),
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                clock,
                Map.of(),
                PROVIDER_ID,
                new DeterministicSecureRandom());
    }

    /**
     * Creates an explicit trusted-proxy OIDC binding and returns a matching transport facade.
     *
     * @param repository identity repository containing the bound subject
     * @param providerId external provider id
     * @param stableExternalSubjectId stable subject id supplied by the proxy
     * @param clock deterministic authentication clock
     * @return transport facade with API-key and external-evidence providers registered
     */
    public static TransportAuthenticationFacade boundOidcProxyFacade(
            final FileIdentityRepository repository,
            final String providerId,
            final String stableExternalSubjectId,
            final Clock clock) {
        installOidcProxyProvider(repository, providerId);
        final AuthenticationRuntimeContext runtimeContext = AuthenticationRuntimeContext.of(
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                clock,
                Map.of());
        new ExternalIdentityBindingService(repository, runtimeContext)
                .createBinding(
                        SUBJECT_ID,
                        oidcEvidence(providerId, stableExternalSubjectId, clock),
                        new IdentityOperationAuthorization(
                                true,
                                IdentityOperation.CREATE_EXTERNAL_BINDING,
                                SUBJECT_ID,
                                BindingAuthorizationKind.ADMIN_APPROVED,
                                SHA_C));
        return TransportAuthenticationFacade.apiKeyAndTrustedProxy(
                repository,
                new SecretResolutionService(SecretProviderRegistry.testDefaults(name -> null, Map.of())),
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                clock,
                Map.of(),
                providerId,
                new DeterministicSecureRandom());
    }

    /**
     * Creates an explicit trusted-proxy SAML sidecar binding and returns a matching transport facade.
     *
     * @param repository identity repository containing the bound subject
     * @param providerId external provider id
     * @param stableExternalSubjectId stable subject id supplied by the sidecar
     * @param clock deterministic authentication clock
     * @return transport facade with API-key and external-evidence providers registered
     */
    public static TransportAuthenticationFacade boundSamlSidecarFacade(
            final FileIdentityRepository repository,
            final String providerId,
            final String stableExternalSubjectId,
            final Clock clock) {
        installSamlSidecarProvider(repository, providerId);
        final AuthenticationRuntimeContext runtimeContext = AuthenticationRuntimeContext.of(
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                clock,
                Map.of());
        new ExternalIdentityBindingService(repository, runtimeContext)
                .createBinding(
                        SUBJECT_ID,
                        samlEvidence(providerId, stableExternalSubjectId, clock),
                        new IdentityOperationAuthorization(
                                true,
                                IdentityOperation.CREATE_EXTERNAL_BINDING,
                                SUBJECT_ID,
                                BindingAuthorizationKind.ADMIN_APPROVED,
                                SHA_C));
        return TransportAuthenticationFacade.apiKeyAndTrustedProxy(
                repository,
                new SecretResolutionService(SecretProviderRegistry.testDefaults(name -> null, Map.of())),
                EgothorServerRuntimeMode.PRODUCTION,
                EgothorAccessControlMode.REQUIRED,
                clock,
                Map.of(),
                providerId,
                new DeterministicSecureRandom());
    }

    /**
     * Installs an enabled deterministic OIDC proxy provider descriptor.
     *
     * @param repository identity repository to update
     * @param providerId provider id to install
     */
    public static void installOidcProxyProvider(
            final FileIdentityRepository repository,
            final String providerId) {
        repository.createExternalProvider(externalProvider(
                providerId,
                true,
                "oidc",
                "egothor-oauth2-proxy-oidc-v1",
                Map.of("required-audience", "egothor-server"),
                List.of("OIDC_AUTHENTICATED_SUBJECT")));
    }

    /**
     * Installs an enabled deterministic SAML sidecar provider descriptor.
     *
     * @param repository identity repository to update
     * @param providerId provider id to install
     */
    public static void installSamlSidecarProvider(
            final FileIdentityRepository repository,
            final String providerId) {
        repository.createExternalProvider(externalProvider(
                providerId,
                true,
                "saml",
                "egothor-saml-sidecar-v1",
                Map.of(
                        "required-audience",
                        "egothor-saml-sp",
                        "required-issuer",
                        "https://idp.example.test/saml",
                        "required-verification-component-id",
                        "trusted-reverse-proxy-saml-sidecar"),
                List.of("SAML_AUTHENTICATED_SUBJECT")));
    }

    /**
     * Installs a deterministic external provider descriptor for capability-contract tests.
     *
     * @param repository identity repository to update
     * @param providerId provider id to install
     * @param enabled whether the provider is enabled
     * @param providerKindId provider kind identifier
     * @param evidenceSchemaId evidence schema identifier
     * @param supportedEvidenceTypes sorted supported evidence kinds
     */
    public static void installExternalProvider(
            final FileIdentityRepository repository,
            final String providerId,
            final boolean enabled,
            final String providerKindId,
            final String evidenceSchemaId,
            final List<String> supportedEvidenceTypes) {
        repository.createExternalProvider(externalProvider(
                providerId,
                enabled,
                providerKindId,
                evidenceSchemaId,
                Map.of("required-audience", "egothor-server"),
                supportedEvidenceTypes));
    }

    /**
     * Returns the deterministic mapping id for a provider and external subject in test fixtures.
     *
     * @param repository identity repository to inspect
     * @param providerId provider id
     * @param stableExternalSubjectId stable external subject id
     * @return mapping id
     */
    public static String mappingId(
            final FileIdentityRepository repository,
            final String providerId,
            final String stableExternalSubjectId) {
        final ExternalIdentityMappingRecord mapping = repository.load().resolveExternalMapping(
                providerId,
                stableExternalSubjectId);
        if (mapping == null) {
            throw new IllegalStateException("Expected test external mapping is missing.");
        }
        return mapping.mappingId();
    }

    /**
     * Disables one external mapping in the repository.
     *
     * @param repository identity repository to update
     * @param mappingId mapping id to disable
     */
    public static void disableMapping(
            final FileIdentityRepository repository,
            final String mappingId) {
        repository.disableExternalMapping(mappingId);
    }

    /**
     * Installs the deterministic trusted-proxy provider descriptor used by tests.
     *
     * @param repository identity repository to update
     */
    public static void installTrustedProxyProvider(final FileIdentityRepository repository) {
        repository.createExternalProvider(trustedProxyProvider());
    }

    private static ExternalProviderDescriptorRecord trustedProxyProvider() {
        return new ExternalProviderDescriptorRecord(
                PROVIDER_ID,
                true,
                "trusted-reverse-proxy-mtls",
                "1",
                "trusted-proxy-mtls",
                "egothor-trusted-proxy-mtls-v1",
                true,
                false,
                Map.of("required-audience", "egothor-server"),
                SHA_C,
                SHA_D,
                List.of("MTLS_CLIENT_CERTIFICATE"));
    }

    private static ExternalProviderDescriptorRecord externalProvider(
            final String providerId,
            final boolean enabled,
            final String providerKindId,
            final String evidenceSchemaId,
            final Map<String, String> policyAttributes,
            final List<String> supportedEvidenceTypes) {
        return new ExternalProviderDescriptorRecord(
                providerId,
                enabled,
                "trusted-reverse-proxy-oauth2-proxy",
                "1",
                providerKindId,
                evidenceSchemaId,
                true,
                false,
                policyAttributes,
                SHA_C,
                SHA_D,
                supportedEvidenceTypes);
    }

    private static ExternalIdentityEvidence trustedProxyEvidence(
            final String normalizedFingerprint,
            final Clock clock) {
        return new ExternalIdentityEvidence(
                PROVIDER_ID,
                "MTLS_CLIENT_CERTIFICATE",
                "egothor-trusted-proxy-mtls-v1",
                null,
                "egothor-server",
                normalizedFingerprint,
                "trusted-reverse-proxy",
                normalizedFingerprint,
                clock.instant().toString(),
                null,
                "CERTIFICATE_VERIFIED",
                null,
                normalizedFingerprint,
                null);
    }

    private static ExternalIdentityEvidence oidcEvidence(
            final String providerId,
            final String stableExternalSubjectId,
            final Clock clock) {
        return new ExternalIdentityEvidence(
                providerId,
                "OIDC_AUTHENTICATED_SUBJECT",
                "egothor-oauth2-proxy-oidc-v1",
                "https://issuer.example.test",
                "egothor-server",
                stableExternalSubjectId,
                "trusted-reverse-proxy-oauth2-proxy",
                SHA_C,
                clock.instant().toString(),
                null,
                "PROXY_SESSION_VERIFIED",
                null,
                null,
                SHA_D);
    }

    private static ExternalIdentityEvidence samlEvidence(
            final String providerId,
            final String stableExternalSubjectId,
            final Clock clock) {
        return new ExternalIdentityEvidence(
                providerId,
                "SAML_AUTHENTICATED_SUBJECT",
                "egothor-saml-sidecar-v1",
                "https://idp.example.test/saml",
                "egothor-saml-sp",
                stableExternalSubjectId,
                "trusted-reverse-proxy-saml-sidecar",
                SHA_C,
                clock.instant().toString(),
                null,
                "SIDECAR_SESSION_VERIFIED",
                null,
                null,
                SHA_D);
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
}

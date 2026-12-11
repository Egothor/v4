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

package org.egothor.server.internal.http;

import com.sun.net.httpserver.HttpExchange;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.configuration.EgothorTrustedProxyConfiguration;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.identity.TransportAuthenticationFacade;

/**
 * Transport-owned authenticator that returns only server-verified session evidence.
 * Implementations are selected once at runtime assembly and are safe for concurrent calls.
 */
interface HttpTransportAuthenticator {

    String EXTERNAL_BINDING_ID_ATTRIBUTE = "egothor.externalBindingId";

    /**
     * Authenticates one HTTP request.
     *
     * @param exchange request exchange
     * @param identity safe request identifiers
     * @return authenticated session and optional trusted browser binding
     */
    AuthenticationOutcome authenticate(HttpExchange exchange, HttpRequestIdentity identity);

    /**
     * Creates a development-mode authenticator.
     *
     * @param configuration server configuration
     * @param clock runtime clock
     * @return development authenticator
     */
    static HttpTransportAuthenticator developmentTrusted(
            final EgothorServerConfiguration configuration,
            final Clock clock) {
        return combined(configuration, clock, null, BrowserSessionStore.disabled());
    }

    /**
     * Creates a combined authenticator without browser sessions.
     *
     * @param configuration server configuration
     * @param clock runtime clock
     * @param productionAuthentication production authentication facade
     * @return combined authenticator
     */
    static HttpTransportAuthenticator combined(
            final EgothorServerConfiguration configuration,
            final Clock clock,
            final TransportAuthenticationFacade productionAuthentication) {
        return combined(configuration, clock, productionAuthentication, BrowserSessionStore.disabled());
    }

    /**
     * Creates a combined authenticator with a browser-session store.
     *
     * @param configuration server configuration
     * @param clock runtime clock
     * @param productionAuthentication production authentication facade
     * @param browserSessions browser-session owner
     * @return combined authenticator
     */
    static HttpTransportAuthenticator combined(
            final EgothorServerConfiguration configuration,
            final Clock clock,
            final TransportAuthenticationFacade productionAuthentication,
            final BrowserSessionStore browserSessions) {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(browserSessions, "browserSessions");
        return (exchange, identity) -> {
            if (hasTrustedProxyHeaders(exchange)) {
                return trustedProxy(exchange, configuration, clock, productionAuthentication);
            }
            final AuthenticationOutcome apiKeyOutcome = apiKey(exchange, productionAuthentication);
            if (apiKeyOutcome.authenticated()) {
                return apiKeyOutcome;
            }
            if (exchange.getRequestHeaders().containsKey("Authorization")) {
                return AuthenticationOutcome.unauthenticated();
            }
            final java.util.Optional<BrowserSessionStore.AuthenticatedBrowserSession> browserSession =
                    browserSessions.authenticateCookie(exchange);
            if (browserSession.isPresent()) {
                final BrowserSessionStore.AuthenticatedBrowserSession verified = browserSession.orElseThrow();
                return AuthenticationOutcome.authenticated(verified.session(), verified.binding());
            }
            if (configuration.runtimeMode() != EgothorServerRuntimeMode.DEVELOPMENT
                    || configuration.accessControlMode() != EgothorAccessControlMode.DEVELOPMENT_INSECURE) {
                return AuthenticationOutcome.unauthenticated();
            }
            final String subject = exchange.getRequestHeaders().getFirst("X-Egothor-Subject");
            if (subject == null || subject.isBlank()) {
                return AuthenticationOutcome.unauthenticated();
            }
            final Set<IdentityPermission> permissions = permissions(
                    exchange.getRequestHeaders().getFirst("X-Egothor-Permissions"));
            return AuthenticationOutcome.authenticated(new SubjectSession(
                    identity.requestId(),
                    subject.trim(),
                    "default",
                    AuthenticationMethod.DEVELOPMENT_TRUSTED_NAME,
                    "development-http",
                    clock.instant(),
                    null,
                    "PUBLIC",
                    0,
                    List.of(),
                    "ORDINARY",
                    0,
                    List.of("role-http-development"),
                    List.of(),
                    permissions));
        };
    }

    private static AuthenticationOutcome trustedProxy(
            final HttpExchange exchange,
            final EgothorServerConfiguration configuration,
            final Clock clock,
            final TransportAuthenticationFacade productionAuthentication) {
        final EgothorTrustedProxyConfiguration trustedProxy = configuration.trustedProxy();
        if (!trustedProxy.enabled() || productionAuthentication == null) {
            return AuthenticationOutcome.unauthenticated();
        }
        final InetSocketAddress remoteAddress = exchange.getRemoteAddress();
        if (remoteAddress == null
                || remoteAddress.getAddress() == null
                || !trustedProxy.trusts(remoteAddress.getAddress())) {
            return AuthenticationOutcome.unauthenticated();
        }
        if (hasTrustedProxyOidcHeaders(exchange)) {
            return trustedProxyOidc(exchange, clock, productionAuthentication);
        }
        final String verified = singleHeader(exchange, EgothorTrustedProxyConfiguration.HEADER_CERT_VERIFIED, 16);
        if (!EgothorTrustedProxyConfiguration.VERIFIED_SUCCESS.equals(verified)) {
            return AuthenticationOutcome.unauthenticated();
        }
        final String fingerprintHeader = singleHeader(
                exchange,
                EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256,
                64);
        final String fingerprint = normalizeSha256Fingerprint(fingerprintHeader);
        if (fingerprint == null) {
            return AuthenticationOutcome.unauthenticated();
        }
        final String subject = optionalHeader(exchange, EgothorTrustedProxyConfiguration.HEADER_CERT_SUBJECT, 256);
        final String issuer = optionalHeader(exchange, EgothorTrustedProxyConfiguration.HEADER_CERT_ISSUER, 256);
        final String serial = optionalHeader(exchange, EgothorTrustedProxyConfiguration.HEADER_CERT_SERIAL, 128);
        if (INVALID_HEADER_VALUE.equals(subject)
                || INVALID_HEADER_VALUE.equals(issuer)
                || INVALID_HEADER_VALUE.equals(serial)) {
            return AuthenticationOutcome.unauthenticated();
        }
        final TransportAuthenticationFacade.TransportAuthenticationOutcome outcome =
                productionAuthentication.authenticateTrustedProxyCertificate(
                        trustedProxy.externalProviderId(),
                        fingerprint,
                        issuer,
                        subject,
                        serial,
                        clock.instant());
        return outcome.authenticated()
                ? AuthenticationOutcome.authenticated(outcome.session())
                : AuthenticationOutcome.unauthenticated();
    }

    private static AuthenticationOutcome trustedProxyOidc(
            final HttpExchange exchange,
            final Clock clock,
            final TransportAuthenticationFacade productionAuthentication) {
        final String verified = singleHeader(
                exchange,
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_EVIDENCE_VERIFIED,
                16);
        if (!EgothorTrustedProxyConfiguration.VERIFIED_SUCCESS.equals(verified)) {
            return AuthenticationOutcome.unauthenticated();
        }
        final String providerId = machineHeader(
                exchange,
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_PROVIDER_ID,
                64);
        final String subjectId = optionalHeader(
                exchange,
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_SUBJECT_ID,
                512);
        final String issuer = optionalHeader(exchange, EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_ISSUER, 256);
        final String audience = optionalHeader(exchange, EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_AUDIENCE, 256);
        final String claimsDigestHeader = singleHeader(
                exchange,
                EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_CLAIMS_DIGEST,
                64);
        final String claimsDigest = claimsDigestHeader == null ? null : normalizeSha256Fingerprint(claimsDigestHeader);
        if (providerId == null
                || subjectId == null
                || INVALID_HEADER_VALUE.equals(subjectId)
                || INVALID_HEADER_VALUE.equals(issuer)
                || INVALID_HEADER_VALUE.equals(audience)
                || (claimsDigestHeader != null && claimsDigest == null)) {
            return AuthenticationOutcome.unauthenticated();
        }
        final TransportAuthenticationFacade.TransportAuthenticationOutcome outcome = "saml".equals(providerId)
                ? productionAuthentication.authenticateTrustedProxySamlEvidence(
                        providerId,
                        subjectId,
                        issuer,
                        audience,
                        claimsDigest,
                        clock.instant())
                : productionAuthentication.authenticateTrustedProxyOidcEvidence(
                        providerId,
                        subjectId,
                        issuer,
                        audience,
                        claimsDigest,
                        clock.instant());
        if (outcome.authenticated() && outcome.externalBindingId() != null) {
            exchange.setAttribute(EXTERNAL_BINDING_ID_ATTRIBUTE, outcome.externalBindingId());
        }
        return outcome.authenticated()
                ? AuthenticationOutcome.authenticated(outcome.session())
                : AuthenticationOutcome.unauthenticated();
    }

    private static AuthenticationOutcome apiKey(
            final HttpExchange exchange,
            final TransportAuthenticationFacade productionAuthentication) {
        if (productionAuthentication == null) {
            return AuthenticationOutcome.unauthenticated();
        }
        final String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() > 1024) {
            return AuthenticationOutcome.unauthenticated();
        }
        final byte[] token = authorization.substring("Bearer ".length()).getBytes(StandardCharsets.UTF_8);
        try {
            final TransportAuthenticationFacade.TransportAuthenticationOutcome outcome =
                    productionAuthentication.authenticateApiKey(token);
            return outcome.authenticated()
                    ? AuthenticationOutcome.authenticated(outcome.session())
                    : AuthenticationOutcome.unauthenticated();
        } finally {
            Arrays.fill(token, (byte) 0);
        }
    }

    private static Set<IdentityPermission> permissions(final String header) {
        if (header == null || header.isBlank()) {
            return Set.of();
        }
        final TreeSet<IdentityPermission> permissions = new TreeSet<>();
        final String[] parts = header.split(",");
        for (final String part : parts) {
            permissions.add(IdentityPermission.valueOf(part.trim()));
        }
        return permissions;
    }

    private static boolean hasTrustedProxyHeaders(final HttpExchange exchange) {
        return exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_VERIFIED)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_FINGERPRINT_SHA256)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_SUBJECT)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_ISSUER)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_CERT_SERIAL)
                || hasTrustedProxyOidcHeaders(exchange);
    }

    private static boolean hasTrustedProxyOidcHeaders(final HttpExchange exchange) {
        return exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_EVIDENCE_VERIFIED)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_PROVIDER_ID)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_SUBJECT_ID)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_ISSUER)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_AUDIENCE)
                || exchange.getRequestHeaders().containsKey(EgothorTrustedProxyConfiguration.HEADER_EXTERNAL_CLAIMS_DIGEST);
    }

    private static String singleHeader(final HttpExchange exchange, final String name, final int maxLength) {
        final List<String> values = exchange.getRequestHeaders().get(name);
        if (values == null || values.size() != 1) {
            return null;
        }
        final String value = values.getFirst();
        if (value == null || value.isBlank() || value.length() > maxLength || !safeVisibleAscii(value)) {
            return null;
        }
        return value.trim();
    }

    private static String optionalHeader(final HttpExchange exchange, final String name, final int maxLength) {
        final List<String> values = exchange.getRequestHeaders().get(name);
        if (values == null) {
            return null;
        }
        if (values.size() != 1) {
            return INVALID_HEADER_VALUE;
        }
        final String value = values.getFirst();
        if (value == null || value.isBlank() || value.length() > maxLength || !safeVisibleAscii(value)) {
            return INVALID_HEADER_VALUE;
        }
        return value.trim();
    }

    private static String machineHeader(final HttpExchange exchange, final String name, final int maxLength) {
        final String value = singleHeader(exchange, name, maxLength);
        if (value == null || value.length() < 3) {
            return null;
        }
        final char first = value.charAt(0);
        if (first < 'a' || first > 'z') {
            return null;
        }
        for (int index = 1; index < value.length(); index++) {
            final char character = value.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                return null;
            }
        }
        return value;
    }

    private static String normalizeSha256Fingerprint(final String value) {
        if (value == null || value.length() != 64) {
            return null;
        }
        final String lower = value.toLowerCase(java.util.Locale.ROOT);
        for (int index = 0; index < lower.length(); index++) {
            final char character = lower.charAt(index);
            final boolean digit = character >= '0' && character <= '9';
            final boolean hex = character >= 'a' && character <= 'f';
            if (!digit && !hex) {
                return null;
            }
        }
        return "sha256:" + lower;
    }

    private static boolean safeVisibleAscii(final String value) {
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character < 0x20 || character > 0x7e) {
                return false;
            }
        }
        return true;
    }

    String INVALID_HEADER_VALUE = "\u0000";

    /**
     * Trusted outcome of one transport authentication attempt.
     *
     * @param session authenticated session, or null on failure
     * @param authenticated whether authentication succeeded
     * @param browserBinding stable browser binding, or null for other transports
     * @param authenticationContext transport-verified optional authentication attributes
     */
    record AuthenticationOutcome(
            SubjectSession session,
            boolean authenticated,
            SearchBrowserBinding browserBinding,
            AuthorizationAuthenticationContext authenticationContext) {

        static AuthenticationOutcome authenticated(final SubjectSession session) {
            return new AuthenticationOutcome(Objects.requireNonNull(session, "session"), true, null,
                    AuthorizationAuthenticationContext.unknown());
        }

        static AuthenticationOutcome authenticated(final SubjectSession session, final SearchBrowserBinding binding) {
            return new AuthenticationOutcome(Objects.requireNonNull(session, "session"), true,
                    Objects.requireNonNull(binding, "binding"), browserAuthenticationContext(session));
        }

        static AuthenticationOutcome unauthenticated() {
            return new AuthenticationOutcome(null, false, null, AuthorizationAuthenticationContext.unknown());
        }

        private static AuthorizationAuthenticationContext browserAuthenticationContext(final SubjectSession session) {
            if (session.authenticationMethod() == AuthenticationMethod.LOCAL_PASSWORD_MFA) {
                return new AuthorizationAuthenticationContext(
                        "local-credential-mfa", "local-credential-mfa-v1", 0,
                        true, false, true, false, false);
            }
            return AuthorizationAuthenticationContext.unknown();
        }
    }
}

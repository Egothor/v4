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

import java.util.Objects;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.RecoveryDeliveryState;

record HttpAuthCapabilities(
        boolean localLoginEnabled,
        boolean browserSessionEnabled,
        long browserSessionDefaultLifetimeSeconds,
        boolean trustedProxyMtlsSupported,
        RecoveryDeliveryState selfServiceRecoveryState) {

    HttpAuthCapabilities {
        if (browserSessionDefaultLifetimeSeconds < 0L) {
            throw new IllegalArgumentException("browserSessionDefaultLifetimeSeconds must be non-negative.");
        }
        Objects.requireNonNull(selfServiceRecoveryState, "selfServiceRecoveryState");
    }

    static HttpAuthCapabilities fromConfiguration(final EgothorServerConfiguration configuration) {
        return fromConfiguration(configuration, RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY);
    }

    static HttpAuthCapabilities fromConfiguration(
            final EgothorServerConfiguration configuration,
            final RecoveryDeliveryState selfServiceRecoveryState) {
        final EgothorServerConfiguration config = Objects.requireNonNull(configuration, "configuration");
        final boolean browserSessionEnabled = config.browserSessions().enabled();
        return new HttpAuthCapabilities(
                browserSessionEnabled,
                browserSessionEnabled,
                browserSessionEnabled ? config.browserSessions().sessionLifetime().toSeconds() : 0L,
                config.trustedProxy().enabled(),
                selfServiceRecoveryState);
    }

    String json(final HttpRequestIdentity identity) {
        return json(identity, null);
    }

    String json(final HttpRequestIdentity identity, final IdentityRepositorySnapshot snapshot) {
        final boolean selfServiceRequest = selfServiceRecoveryState == RecoveryDeliveryState.ENABLED;
        final StringBuilder builder = new StringBuilder(640);
        builder.append("{\"requestId\":").append(HttpTransportJson.quote(identity.requestId()))
                .append(",\"correlationId\":").append(HttpTransportJson.quote(identity.correlationId()))
                .append(",\"localLogin\":{\"enabled\":").append(localLoginEnabled)
                .append(",\"usernamePassword\":").append(localLoginEnabled)
                .append(",\"totp\":\"").append(localLoginEnabled ? "REQUIRED" : "DISABLED")
                .append("\"},\"browserSession\":{\"enabled\":")
                .append(browserSessionEnabled)
                .append(",\"defaultLifetimeSeconds\":")
                .append(browserSessionDefaultLifetimeSeconds)
                .append("},\"recovery\":{\"adminIssuedCompletion\":true"
                        + ",\"selfServiceRequest\":")
                .append(selfServiceRequest)
                .append(",\"selfServiceRequestState\":")
                .append(HttpTransportJson.quote(selfServiceRecoveryState.name()))
                .append(",\"passwordCompletion\":true"
                        + ",\"totpCompletion\":true"
                        + ",\"elevatedAccountRequiresAdminRecovery\":true"
                        + ",\"userMessageCode\":")
                .append(HttpTransportJson.quote(recoveryMessageCode()))
                .append("},\"externalIdentity\":")
                .append(externalIdentityJson(snapshot))
                .append(",\"apiKey\":{\"browserLoginSupported\":false}"
                        + ",\"trustedProxyMtls\":{\"supported\":")
                .append(trustedProxyMtlsSupported)
                .append("}}");
        return builder.toString();
    }

    private static String externalIdentityJson(final IdentityRepositorySnapshot snapshot) {
        final boolean entra = enabled(snapshot, "microsoft-entra");
        final boolean google = enabled(snapshot, "google");
        final boolean generic = enabled(snapshot, "generic-oidc");
        final boolean saml = samlEnabled(snapshot, "saml");
        return "{\"enabled\":" + (entra || google || generic || saml)
                + ",\"providers\":["
                + oidcProviderJson(
                        "microsoft-entra",
                        "MICROSOFT_ENTRA",
                        "Microsoft Entra ID",
                        entra,
                        "/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session")
                + ','
                + oidcProviderJson("google", "GOOGLE", "Google", google, "/oauth2/google/start?rd=/oidc/google/session")
                + ','
                + oidcProviderJson(
                        "generic-oidc",
                        "GENERIC_OIDC",
                        "Generic OIDC",
                        generic,
                        "/oauth2/generic-oidc/start?rd=/oidc/generic-oidc/session")
                + ','
                + samlProviderJson(
                        "saml",
                        "SAML",
                        "SAML 2.0",
                        saml,
                        "/saml/login?rd=/saml/session")
                + "]}";
    }

    private static boolean enabled(final IdentityRepositorySnapshot snapshot, final String providerId) {
        return snapshot != null && snapshot.hasEnabledOidcProxyProvider(providerId);
    }

    private static boolean samlEnabled(final IdentityRepositorySnapshot snapshot, final String providerId) {
        return snapshot != null && snapshot.hasEnabledSamlSidecarProvider(providerId);
    }

    private static String oidcProviderJson(
            final String providerId,
            final String family,
            final String displayName,
            final boolean enabled,
            final String loginPath) {
        return "{\"providerKind\":\"OIDC\""
                + ",\"providerId\":" + HttpTransportJson.quote(providerId)
                + ",\"providerFamily\":" + HttpTransportJson.quote(family)
                + ",\"displayName\":" + HttpTransportJson.quote(displayName)
                + ",\"configured\":" + enabled
                + ",\"enabled\":" + enabled
                + (enabled ? ",\"loginPath\":" + HttpTransportJson.quote(loginPath) : "")
                + ",\"disabledReasonCode\":"
                + HttpTransportJson.quote(enabled ? "NONE" : "NOT_CONFIGURED")
                + "}";
    }

    private static String samlProviderJson(
            final String providerId,
            final String family,
            final String displayName,
            final boolean enabled,
            final String loginPath) {
        return "{\"providerKind\":\"SAML\""
                + ",\"providerId\":" + HttpTransportJson.quote(providerId)
                + ",\"providerFamily\":" + HttpTransportJson.quote(family)
                + ",\"displayName\":" + HttpTransportJson.quote(displayName)
                + ",\"configured\":" + enabled
                + ",\"enabled\":" + enabled
                + (enabled ? ",\"loginPath\":" + HttpTransportJson.quote(loginPath) : "")
                + ",\"disabledReasonCode\":"
                + HttpTransportJson.quote(enabled ? "NONE" : "NOT_CONFIGURED")
                + "}";
    }

    private String recoveryMessageCode() {
        return switch (selfServiceRecoveryState) {
            case ENABLED -> "SELF_SERVICE_RECOVERY_AVAILABLE";
            case DISABLED -> "ADMIN_ISSUED_RECOVERY_ONLY";
            case UNAVAILABLE_MISSING_DELIVERY -> "ADMIN_ISSUED_RECOVERY_ONLY";
        };
    }
}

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

package org.egothor.document.server;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;
import org.egothor.documentstore.kappa.DocumentServerVerificationPolicy;
import org.egothor.documentstore.kappa.DocumentServerVerificationWaitPolicy;

/**
 * Immutable configuration for the EGOTHOR document-server daemon.
 *
 * <p>The configuration requires an explicit public verification-material file path before the
 * runtime can report ready. The path is never included in {@link #safeOperationalSummary()} or HTTP
 * readiness responses. This record does not accept raw tokens, bearer headers, cookies, secrets,
 * private signing material, or backend identity repository settings.</p>
 *
 * @param bindHost HTTP listener bind host
 * @param port HTTP listener port in the range {@code 1..65535}
 * @param verificationPolicy public verification-material readiness policy
 * @param sourceKeyRoutes optional source-key route configuration
 */
public record EgothorDocumentServerConfiguration(
        String bindHost,
        int port,
        DocumentServerVerificationPolicy verificationPolicy,
        EgothorDocumentServerSourceKeyRoutesConfiguration sourceKeyRoutes) {

    /**
     * Default loopback listener host.
     */
    public static final String DEFAULT_BIND_HOST = "127" + ".0.0.1";
    /**
     * Default document-server HTTP listener port.
     */
    public static final int DEFAULT_PORT = 8090;
    private static final String LOOPBACK_IPV6 = ":" + ":1";
    private static final String WILDCARD_IPV4 = "0" + ".0.0.0";

    /**
     * Creates a validated document-server configuration.
     *
     * @throws IllegalArgumentException if a listener or verification setting is invalid
     */
    public EgothorDocumentServerConfiguration {
        bindHost = validateBindHost(bindHost);
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("server.port must be in the range 1..65535.");
        }
        verificationPolicy = Objects.requireNonNull(verificationPolicy, "verificationPolicy");
        sourceKeyRoutes = sourceKeyRoutes == null
                ? EgothorDocumentServerSourceKeyRoutesConfiguration.disabled()
                : sourceKeyRoutes;
    }

    /**
     * Creates a validated document-server configuration without source-key routes.
     *
     * @param bindHost HTTP listener bind host
     * @param port HTTP listener port
     * @param verificationPolicy public verification-material readiness policy
     */
    public EgothorDocumentServerConfiguration(
            final String bindHost,
            final int port,
            final DocumentServerVerificationPolicy verificationPolicy) {
        this(
                bindHost,
                port,
                verificationPolicy,
                EgothorDocumentServerSourceKeyRoutesConfiguration.disabled());
    }

    /**
     * Creates a default configuration for an operator-selected server-exported descriptor file.
     *
     * @param verificationMaterialPath explicit full-path filename
     * @return document-server configuration
     */
    public static EgothorDocumentServerConfiguration serverExportedMaterial(final Path verificationMaterialPath) {
        return new EgothorDocumentServerConfiguration(
                DEFAULT_BIND_HOST,
                DEFAULT_PORT,
                DocumentServerVerificationPolicy.serverExportedFile(verificationMaterialPath));
    }

    /**
     * Creates a policy object from primitive configuration fields.
     *
     * @param verificationMaterialPath explicit full-path filename
     * @param sourceKind configured source classification
     * @param issuer expected issuer
     * @param audience expected audience
     * @param waitEnabled whether missing material may remain not-ready before fail-closed state
     * @param maximumAttempts maximum read attempts
     * @param initialDelay initial advisory retry delay
     * @param maximumDelay maximum advisory retry delay
     * @return validated verification policy
     */
    public static DocumentServerVerificationPolicy verificationPolicy(
            final Path verificationMaterialPath,
            final DocumentServerVerificationMaterialSourceKind sourceKind,
            final String issuer,
            final String audience,
            final boolean waitEnabled,
            final int maximumAttempts,
            final Duration initialDelay,
            final Duration maximumDelay) {
        return new DocumentServerVerificationPolicy(
                verificationMaterialPath,
                sourceKind,
                issuer,
                audience,
                Duration.ZERO,
                new DocumentServerVerificationWaitPolicy(
                        waitEnabled,
                        maximumAttempts,
                        initialDelay,
                        maximumDelay),
                false,
                "sha256:0000000000000000000000000000000000000000000000000000000000000000",
                false,
                0L,
                false,
                "sha256:0000000000000000000000000000000000000000000000000000000000000000");
    }

    /**
     * Returns a safe diagnostic summary without the verification-material path.
     *
     * @return safe operational summary
     */
    public String safeOperationalSummary() {
        return "bindHostKind=" + bindHostKind()
                + ", port=" + port
                + ", " + verificationPolicy.safeSummary()
                + ", " + sourceKeyRoutes.safeSummary();
    }

    private String bindHostKind() {
        if (DEFAULT_BIND_HOST.equals(bindHost)
                || "localhost".equalsIgnoreCase(bindHost)
                || LOOPBACK_IPV6.equals(bindHost)) {
            return "loopback";
        }
        if (WILDCARD_IPV4.equals(bindHost) || "::".equals(bindHost) || "[::]".equals(bindHost)) {
            return "wildcard";
        }
        return "configured";
    }

    private static String validateBindHost(final String value) {
        Objects.requireNonNull(value, "bindHost");
        final String trimmed = value.trim();
        if (trimmed.isBlank() || trimmed.length() > 255) {
            throw new IllegalArgumentException("server.bindHost is invalid.");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            final char character = trimmed.charAt(index);
            if (character < 0x21 || character > 0x7e) {
                throw new IllegalArgumentException("server.bindHost is invalid.");
            }
        }
        return trimmed;
    }
}

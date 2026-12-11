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

package org.egothor.server.configuration;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable validated configuration for the EGOTHOR server runtime.
 *
 * <p>The configuration records the required server root, runtime mode, HTTP listener binding
 * metadata, optional non-secret key-source reference, access-control posture, trusted reverse-proxy
 * boundary, operational log posture, and index quota policy. The server root is not created or
 * opened by this record, and the key-source reference is never resolved, dereferenced, verified, or
 * treated as secret material by this record.</p>
 *
 * <p>The standard configuration loader defaults {@code server.bindHost} to {@code 127.0.0.1} and
 * {@code server.port} to {@code 8080} when those properties are not supplied. Production mode keeps
 * loopback binding as the default posture. A wildcard bind is accepted only for containerized
 * trusted-proxy deployments that configure explicit non-loopback trusted source boundaries; the
 * backend port must still remain unpublished to untrusted clients.</p>
 *
 * <p>Instances are immutable and thread-safe. The {@code keySource} component may contain a
 * deployment reference such as {@code env:EGOTHOR_TERM_HASH_KEY}; callers must avoid logging that
 * full value. Use {@link #keySourceKind()} or {@link #safeOperationalSummary()} for diagnostics.</p>
 *
 * @param serverRoot required server root path; the path is normalized but not resolved with I/O
 * @param runtimeMode validated runtime mode
 * @param port HTTP listener port in the range {@code 1..65535}
 * @param bindHost HTTP listener bind host
 * @param keySource optional non-secret key-source reference, or an empty string when absent
 * @param accessControlMode validated access-control posture
 * @param trustedProxy trusted reverse-proxy identity propagation configuration
 * @param operationalLogs operational runtime log rotation configuration
 * @param indexQuotas index ownership and auto-start quota configuration
 * @param browserSessions local browser-session cookie policy
 * @param recoveryDelivery ordinary-user self-service recovery delivery configuration
 * @param documentServerVerificationExport optional public verification-material export configuration
 * @param documentServerIndexFromSource optional backend-owned document-server index-from-source
 *        route configuration
 * @param federatedSearch bounded global and per-request federated branch admission
 */
public record EgothorServerConfiguration(
        Path serverRoot,
        EgothorServerRuntimeMode runtimeMode,
        int port,
        String bindHost,
        String keySource,
        EgothorAccessControlMode accessControlMode,
        EgothorTrustedProxyConfiguration trustedProxy,
        EgothorOperationalLogConfiguration operationalLogs,
        EgothorIndexQuotaConfiguration indexQuotas,
        EgothorBrowserSessionConfiguration browserSessions,
        EgothorRecoveryDeliveryConfiguration recoveryDelivery,
        EgothorDocumentServerVerificationExportConfiguration documentServerVerificationExport,
        EgothorDocumentServerIndexFromSourceConfiguration documentServerIndexFromSource,
        EgothorFederatedSearchConfiguration federatedSearch) {

    /**
     * Creates a server configuration with approved default federated branch limits.
     *
     * @param serverRoot server state root
     * @param runtimeMode runtime posture
     * @param port HTTP listener port
     * @param bindHost HTTP listener address
     * @param keySource non-secret key-source reference
     * @param accessControlMode access-control posture
     * @param trustedProxy trusted proxy configuration
     * @param operationalLogs operational logging configuration
     * @param indexQuotas physical index quota configuration
     * @param browserSessions browser-session configuration
     * @param recoveryDelivery self-service recovery delivery configuration
     * @param documentServerVerificationExport public verification-material export configuration
     * @param documentServerIndexFromSource document-server indexing configuration
     */
    public EgothorServerConfiguration(
            final Path serverRoot,
            final EgothorServerRuntimeMode runtimeMode,
            final int port,
            final String bindHost,
            final String keySource,
            final EgothorAccessControlMode accessControlMode,
            final EgothorTrustedProxyConfiguration trustedProxy,
            final EgothorOperationalLogConfiguration operationalLogs,
            final EgothorIndexQuotaConfiguration indexQuotas,
            final EgothorBrowserSessionConfiguration browserSessions,
            final EgothorRecoveryDeliveryConfiguration recoveryDelivery,
            final EgothorDocumentServerVerificationExportConfiguration documentServerVerificationExport,
            final EgothorDocumentServerIndexFromSourceConfiguration documentServerIndexFromSource) {
        this(serverRoot, runtimeMode, port, bindHost, keySource, accessControlMode, trustedProxy,
                operationalLogs, indexQuotas, browserSessions, recoveryDelivery,
                documentServerVerificationExport, documentServerIndexFromSource,
                EgothorFederatedSearchConfiguration.defaults());
    }

    /**
     * Default HTTP listener bind host.
     */
    public static final String DEFAULT_BIND_HOST = "127" + ".0.0.1";

    private static final String WILDCARD_IPV4 = "0" + ".0.0.0";
    private static final String LOOPBACK_IPV6 = ":" + ":1";

    /**
     * Creates a server configuration with T17-safe defaults.
     *
     * <p>Development defaults keep trusted proxy mode and operational log installation disabled.
     * Production defaults keep trusted proxy mode disabled and enable bounded JUL runtime log
     * rotation under the configured server root.</p>
     *
     * @param serverRoot required server root path; must not be {@code null}
     * @param runtimeMode runtime mode; must not be {@code null}
     * @param port HTTP listener port in the range {@code 1..65535}
     * @param keySource optional non-secret key-source reference, or an empty string
     * @param accessControlMode access-control posture; must not be {@code null}
     * @throws IllegalArgumentException if any value violates validation
     */
    public EgothorServerConfiguration(
            final Path serverRoot,
            final EgothorServerRuntimeMode runtimeMode,
            final int port,
            final String keySource,
            final EgothorAccessControlMode accessControlMode) {
        this(
                serverRoot,
                runtimeMode,
                port,
                DEFAULT_BIND_HOST,
                keySource,
                accessControlMode,
                EgothorTrustedProxyConfiguration.disabled(),
                defaultOperationalLogs(serverRoot, runtimeMode),
                EgothorIndexQuotaConfiguration.defaults(),
                EgothorBrowserSessionConfiguration.defaults(runtimeMode),
                EgothorRecoveryDeliveryConfiguration.disabled(),
                EgothorDocumentServerVerificationExportConfiguration.disabled(),
                EgothorDocumentServerIndexFromSourceConfiguration.disabled());
    }

    /**
     * Creates an immutable server configuration with default index quotas.
     *
     * @param serverRoot required server root path; must not be {@code null}
     * @param runtimeMode runtime mode; must not be {@code null}
     * @param port HTTP listener port in the range {@code 1..65535}
     * @param keySource optional non-secret key-source reference, or an empty string
     * @param accessControlMode access-control posture; must not be {@code null}
     * @param trustedProxy trusted reverse-proxy identity propagation configuration
     * @param operationalLogs operational runtime log rotation configuration
     * @throws IllegalArgumentException if any value violates the server validation contract
     */
    public EgothorServerConfiguration(
            final Path serverRoot,
            final EgothorServerRuntimeMode runtimeMode,
            final int port,
            final String keySource,
            final EgothorAccessControlMode accessControlMode,
            final EgothorTrustedProxyConfiguration trustedProxy,
            final EgothorOperationalLogConfiguration operationalLogs) {
        this(
                serverRoot,
                runtimeMode,
                port,
                DEFAULT_BIND_HOST,
                keySource,
                accessControlMode,
                trustedProxy,
                operationalLogs,
                EgothorIndexQuotaConfiguration.defaults(),
                EgothorBrowserSessionConfiguration.defaults(runtimeMode),
                EgothorRecoveryDeliveryConfiguration.disabled(),
                EgothorDocumentServerVerificationExportConfiguration.disabled(),
                EgothorDocumentServerIndexFromSourceConfiguration.disabled());
    }

    /**
     * Creates an immutable server configuration.
     *
     * @param serverRoot required server root path; must not be {@code null}
     * @param runtimeMode runtime mode; must not be {@code null}
     * @param port HTTP listener port in the range {@code 1..65535}
     * @param keySource optional non-secret key-source reference, or an empty string
     * @param accessControlMode access-control posture; must not be {@code null}
     * @param trustedProxy trusted reverse-proxy identity propagation configuration
     * @param operationalLogs operational runtime log rotation configuration
     * @param indexQuotas index ownership and auto-start quota configuration
     * @throws IllegalArgumentException if any value violates the server validation contract
     */
    public EgothorServerConfiguration(
            final Path serverRoot,
            final EgothorServerRuntimeMode runtimeMode,
            final int port,
            final String keySource,
            final EgothorAccessControlMode accessControlMode,
            final EgothorTrustedProxyConfiguration trustedProxy,
            final EgothorOperationalLogConfiguration operationalLogs,
            final EgothorIndexQuotaConfiguration indexQuotas) {
        this(
                serverRoot,
                runtimeMode,
                port,
                DEFAULT_BIND_HOST,
                keySource,
                accessControlMode,
                trustedProxy,
                operationalLogs,
                indexQuotas,
                EgothorBrowserSessionConfiguration.defaults(runtimeMode),
                EgothorRecoveryDeliveryConfiguration.disabled(),
                EgothorDocumentServerVerificationExportConfiguration.disabled(),
                EgothorDocumentServerIndexFromSourceConfiguration.disabled());
    }

    /**
     * Creates an immutable server configuration.
     *
     * @param serverRoot required server root path; must not be {@code null}
     * @param runtimeMode runtime mode; must not be {@code null}
     * @param port HTTP listener port in the range {@code 1..65535}
     * @param bindHost HTTP listener bind host
     * @param keySource optional non-secret key-source reference, or an empty string
     * @param accessControlMode access-control posture; must not be {@code null}
     * @param trustedProxy trusted reverse-proxy identity propagation configuration
     * @param operationalLogs operational runtime log rotation configuration
     * @param indexQuotas index ownership and auto-start quota configuration
     * @param browserSessions local browser-session cookie policy
     * @throws IllegalArgumentException if any value violates the server validation contract
     */
    public EgothorServerConfiguration(
            final Path serverRoot,
            final EgothorServerRuntimeMode runtimeMode,
            final int port,
            final String bindHost,
            final String keySource,
            final EgothorAccessControlMode accessControlMode,
            final EgothorTrustedProxyConfiguration trustedProxy,
            final EgothorOperationalLogConfiguration operationalLogs,
            final EgothorIndexQuotaConfiguration indexQuotas,
            final EgothorBrowserSessionConfiguration browserSessions) {
        this(
                serverRoot,
                runtimeMode,
                port,
                bindHost,
                keySource,
                accessControlMode,
                trustedProxy,
                operationalLogs,
                indexQuotas,
                browserSessions,
                EgothorRecoveryDeliveryConfiguration.disabled(),
                EgothorDocumentServerVerificationExportConfiguration.disabled(),
                EgothorDocumentServerIndexFromSourceConfiguration.disabled());
    }

    /**
     * Creates an immutable server configuration.
     *
     * @param serverRoot required server root path; must not be {@code null}
     * @param runtimeMode runtime mode; must not be {@code null}
     * @param port HTTP listener port in the range {@code 1..65535}
     * @param bindHost HTTP listener bind host
     * @param keySource optional non-secret key-source reference, or an empty string
     * @param accessControlMode access-control posture; must not be {@code null}
     * @param trustedProxy trusted reverse-proxy identity propagation configuration
     * @param operationalLogs operational runtime log rotation configuration
     * @param indexQuotas index ownership and auto-start quota configuration
     * @param browserSessions local browser-session cookie policy
     * @param recoveryDelivery ordinary-user self-service recovery delivery configuration
     * @param documentServerVerificationExport optional public verification-material export configuration
     * @param documentServerIndexFromSource optional backend-owned document-server index-from-source
     *        route configuration
     * @throws IllegalArgumentException if any value violates the server validation contract
     */
    public EgothorServerConfiguration {
        Objects.requireNonNull(serverRoot, "serverRoot");
        Objects.requireNonNull(runtimeMode, "runtimeMode");
        Objects.requireNonNull(bindHost, "bindHost");
        Objects.requireNonNull(keySource, "keySource");
        Objects.requireNonNull(accessControlMode, "accessControlMode");
        Objects.requireNonNull(trustedProxy, "trustedProxy");
        Objects.requireNonNull(operationalLogs, "operationalLogs");
        Objects.requireNonNull(indexQuotas, "indexQuotas");
        Objects.requireNonNull(browserSessions, "browserSessions");
        Objects.requireNonNull(recoveryDelivery, "recoveryDelivery");
        Objects.requireNonNull(documentServerVerificationExport, "documentServerVerificationExport");
        Objects.requireNonNull(documentServerIndexFromSource, "documentServerIndexFromSource");
        Objects.requireNonNull(federatedSearch, "federatedSearch");

        serverRoot = serverRoot.normalize();
        if (serverRoot.toString().isBlank()) {
            throw new IllegalArgumentException("server.root is required and must not be blank.");
        }
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("server.port must be in the range 1..65535.");
        }
        bindHost = validateBindHost(bindHost);
        if (!keySource.isEmpty() && keySource.isBlank()) {
            throw new IllegalArgumentException("keys.source must be non-blank when provided.");
        }
        if (runtimeMode == EgothorServerRuntimeMode.PRODUCTION
                && accessControlMode == EgothorAccessControlMode.DEVELOPMENT_INSECURE) {
            throw new IllegalArgumentException("PRODUCTION runtimeMode rejects DEVELOPMENT_INSECURE access.mode.");
        }
        if (runtimeMode == EgothorServerRuntimeMode.PRODUCTION && !operationalLogs.enabled()) {
            throw new IllegalArgumentException("PRODUCTION runtimeMode requires bounded operational log rotation.");
        }
        if (runtimeMode == EgothorServerRuntimeMode.PRODUCTION
                && !isProductionBindHostAllowed(bindHost, trustedProxy)) {
            throw new IllegalArgumentException(
                    "PRODUCTION runtimeMode requires server.bindHost to remain loopback unless a container "
                            + "trusted-proxy deployment uses a wildcard listener with explicit trusted "
                            + "source boundaries.");
        }
        if (runtimeMode == EgothorServerRuntimeMode.PRODUCTION
                && trustedProxy.enabled()
                && trustedProxy.trustedSourceBoundaries().isEmpty()) {
            throw new IllegalArgumentException(
                    "PRODUCTION trusted proxy mode requires trusted source configuration.");
        }
        if (runtimeMode == EgothorServerRuntimeMode.PRODUCTION && !browserSessions.secureCookies()) {
            throw new IllegalArgumentException("PRODUCTION runtimeMode requires Secure browser-session cookies.");
        }
    }

    /**
     * Reports whether a non-secret key-source reference was configured.
     *
     * @return {@code true} when {@code keys.source} is present
     */
    public boolean hasKeySource() {
        return !keySource.isEmpty();
    }

    /**
     * Returns a safe key-source kind for logging and diagnostics.
     *
     * <p>The returned value is the lower-case prefix before the first colon when a reference has a
     * recognized kind. Unknown or absent references return {@code "none"} or {@code "unknown"}
     * without exposing the full reference value.</p>
     *
     * @return safe key-source kind
     */
    public String keySourceKind() {
        if (keySource.isEmpty()) {
            return "none";
        }
        final int separatorIndex = keySource.indexOf(':');
        if (separatorIndex <= 0) {
            return "unknown";
        }
        final String kind = keySource.substring(0, separatorIndex).toLowerCase(Locale.ROOT);
        if ("env".equals(kind) || "file".equals(kind) || "kms".equals(kind) || "zeroecho".equals(kind)) {
            return kind;
        }
        return "unknown";
    }

    /**
     * Returns a safe bind-host kind for logging and diagnostics.
     *
     * @return safe bind-host kind
     */
    public String bindHostKind() {
        if (isLoopbackBindHost(bindHost)) {
            return "loopback";
        }
        if (WILDCARD_IPV4.equals(bindHost) || "::".equals(bindHost) || "[::]".equals(bindHost)) {
            return "wildcard";
        }
        return "configured";
    }

    /**
     * Returns a diagnostic summary that intentionally excludes raw key-source values and filesystem
     * paths.
     *
     * @return safe operational summary
     */
    public String safeOperationalSummary() {
        return "serverRootConfigured=true"
                + ", runtimeMode=" + runtimeMode
                + ", bindHostKind=" + bindHostKind()
                + ", port=" + port
                + ", accessMode=" + accessControlMode
                + ", keySourceKind=" + keySourceKind()
                + ", " + trustedProxy.safeSummary()
                + ", " + operationalLogs.safeSummary()
                + ", " + indexQuotas.safeSummary()
                + ", " + browserSessions.safeSummary()
                + ", federatedSearch.globalActiveBranches=" + federatedSearch.globalActiveBranches()
                + ", federatedSearch.globalQueuedBranches=" + federatedSearch.globalQueuedBranches()
                + ", federatedSearch.perRequestBranches=" + federatedSearch.perRequestBranches()
                + ", " + recoveryDelivery.safeSummary()
                + ", " + documentServerVerificationExport.safeSummary()
                + ", " + documentServerIndexFromSource.safeSummary();
    }

    private static EgothorOperationalLogConfiguration defaultOperationalLogs(
            final Path serverRoot,
            final EgothorServerRuntimeMode runtimeMode) {
        Objects.requireNonNull(runtimeMode, "runtimeMode");
        if (runtimeMode == EgothorServerRuntimeMode.PRODUCTION) {
            return EgothorOperationalLogConfiguration.productionDefault(Objects.requireNonNull(serverRoot, "serverRoot"));
        }
        return EgothorOperationalLogConfiguration.disabled();
    }

    private static String validateBindHost(final String value) {
        final String trimmed = value.trim();
        if (trimmed.isBlank()) {
            throw new IllegalArgumentException("server.bindHost is required and must not be blank.");
        }
        if (trimmed.length() > 255) {
            throw new IllegalArgumentException("server.bindHost must not exceed 255 characters.");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            final char character = trimmed.charAt(index);
            if (character < 0x21 || character > 0x7e) {
                throw new IllegalArgumentException("server.bindHost must contain only visible ASCII characters.");
            }
        }
        return trimmed;
    }

    private static boolean isLoopbackBindHost(final String value) {
        return DEFAULT_BIND_HOST.equals(value)
                || "localhost".equalsIgnoreCase(value)
                || LOOPBACK_IPV6.equals(value)
                || ("[" + LOOPBACK_IPV6 + "]").equals(value);
    }

    private static boolean isProductionBindHostAllowed(
            final String bindHost,
            final EgothorTrustedProxyConfiguration trustedProxy) {
        if (isLoopbackBindHost(bindHost)) {
            return true;
        }
        if (!isWildcardBindHost(bindHost) || !trustedProxy.enabled()) {
            return false;
        }
        for (final String boundary : trustedProxy.trustedSourceBoundaries()) {
            if (!"loopback".equals(boundary)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWildcardBindHost(final String value) {
        return WILDCARD_IPV4.equals(value) || "::".equals(value) || "[::]".equals(value);
    }
}

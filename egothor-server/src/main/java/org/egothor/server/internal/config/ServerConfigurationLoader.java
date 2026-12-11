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

package org.egothor.server.internal.config;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorBrowserSessionConfiguration;
import org.egothor.server.configuration.EgothorDocumentServerIndexFromSourceConfiguration;
import org.egothor.server.configuration.EgothorDocumentServerVerificationExportConfiguration;
import org.egothor.server.configuration.EgothorIndexQuotaConfiguration;
import org.egothor.server.configuration.EgothorOperationalLogConfiguration;
import org.egothor.server.configuration.EgothorRecoveryDeliveryConfiguration;
import org.egothor.server.configuration.EgothorRecoveryDeliveryProviderKind;
import org.egothor.server.configuration.EgothorRecoverySmtpAuthMode;
import org.egothor.server.configuration.EgothorRecoverySmtpTlsMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorFederatedSearchConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.configuration.EgothorTrustedProxyConfiguration;
import org.egothor.server.internal.cli.ServerCommandLineOptions;

/**
 * Loads and validates server configuration from command-line options and Java properties.
 *
 * <p>Configuration precedence is command line, then properties file, then explicit built-in
 * defaults. The loader provides deterministic defaults for {@code server.bindHost} and
 * {@code server.port}, and rejects unknown properties to catch configuration mistakes early.</p>
 */
public final class ServerConfigurationLoader {

    private static final String SERVER_ROOT = "server.root";
    private static final String SERVER_RUNTIME_MODE = "server.runtimeMode";
    private static final String SERVER_PORT = "server.port";
    private static final String SERVER_BIND_HOST = "server.bindHost";
    private static final String KEYS_SOURCE = "keys.source";
    private static final String ACCESS_MODE = "access.mode";
    private static final String TRUSTED_PROXY_ENABLED = "trustedProxy.enabled";
    private static final String TRUSTED_PROXY_SOURCES = "trustedProxy.trustedSources";
    private static final String TRUSTED_PROXY_PROVIDER_ID = "trustedProxy.externalProviderId";
    private static final String OPERATIONAL_LOGS_ENABLED = "operationalLogs.enabled";
    private static final String OPERATIONAL_LOGS_FILE_PATTERN = "operationalLogs.filePattern";
    private static final String OPERATIONAL_LOGS_MAX_FILE_BYTES = "operationalLogs.maxFileBytes";
    private static final String OPERATIONAL_LOGS_ROTATED_FILE_COUNT = "operationalLogs.rotatedFileCount";
    private static final String OPERATIONAL_LOGS_APPEND = "operationalLogs.append";
    private static final String INDEX_MAX_AUTOSTARTED = "index.maxAutoStartedIndexes";
    private static final String INDEX_MAX_OWNED_PER_SUBJECT = "index.maxOwnedIndexesPerSubject";
    private static final String INDEX_MAX_AUTOSTARTED_PER_SUBJECT = "index.maxAutoStartedOwnedIndexesPerSubject";
    private static final String BROWSER_SESSION_ENABLED = "browserSession.enabled";
    private static final String BROWSER_SESSION_LIFETIME_SECONDS = "browserSession.lifetimeSeconds";
    private static final String BROWSER_SESSION_MAX_SESSIONS = "browserSession.maxSessions";
    private static final String BROWSER_SESSION_SAME_SITE = "browserSession.sameSite";
    private static final String BROWSER_SESSION_SECURE_COOKIES = "browserSession.secureCookies";
    private static final String FEDERATED_GLOBAL_ACTIVE = "federatedSearch.globalActiveBranches";
    private static final String FEDERATED_GLOBAL_QUEUED = "federatedSearch.globalQueuedBranches";
    private static final String FEDERATED_PER_REQUEST = "federatedSearch.perRequestBranches";
    private static final String RECOVERY_DELIVERY_PROVIDER = "recovery.delivery.provider";
    private static final String RECOVERY_DELIVERY_SMTP_HOST = "recovery.delivery.smtp.host";
    private static final String RECOVERY_DELIVERY_SMTP_PORT = "recovery.delivery.smtp.port";
    private static final String RECOVERY_DELIVERY_SMTP_TLS_MODE = "recovery.delivery.smtp.tlsMode";
    private static final String RECOVERY_DELIVERY_SMTP_AUTH_MODE = "recovery.delivery.smtp.authMode";
    private static final String RECOVERY_DELIVERY_SMTP_USERNAME = "recovery.delivery.smtp.username";
    private static final String RECOVERY_DELIVERY_SMTP_PASSWORD = "recovery.delivery.smtp.password";
    private static final String RECOVERY_DELIVERY_SMTP_FROM_ADDRESS = "recovery.delivery.smtp.fromAddress";
    private static final String RECOVERY_DELIVERY_SMTP_REPLY_TO_ADDRESS = "recovery.delivery.smtp.replyToAddress";
    private static final String RECOVERY_DELIVERY_SMTP_CONNECT_TIMEOUT = "recovery.delivery.smtp.connectTimeoutMillis";
    private static final String RECOVERY_DELIVERY_SMTP_READ_TIMEOUT = "recovery.delivery.smtp.readTimeoutMillis";
    private static final String RECOVERY_DELIVERY_SMTP_WRITE_TIMEOUT = "recovery.delivery.smtp.writeTimeoutMillis";
    private static final String RECOVERY_DELIVERY_SMTP_SUBJECT = "recovery.delivery.smtp.subject";
    private static final String DOCUMENT_SERVER_VERIFICATION_MATERIAL_EXPORT_PATH =
            "document-server.verification-material.export.path";
    private static final String DOCUMENT_SERVER_INDEX_FROM_SOURCE_ENABLED =
            "document-server.index-from-source.enabled";
    private static final String DOCUMENT_SERVER_INDEX_FROM_SOURCE_BASE_URI =
            "document-server.index-from-source.baseUri";
    private static final String DOCUMENT_SERVER_INDEX_FROM_SOURCE_CONNECT_TIMEOUT =
            "document-server.index-from-source.connectTimeoutMillis";
    private static final String DOCUMENT_SERVER_INDEX_FROM_SOURCE_REQUEST_TIMEOUT =
            "document-server.index-from-source.requestTimeoutMillis";
    private static final String DOCUMENT_SERVER_INDEX_FROM_SOURCE_MAX_REQUEST_BYTES =
            "document-server.index-from-source.limits.maxRequestBytes";
    private static final String DOCUMENT_SERVER_INDEX_FROM_SOURCE_MAX_RESPONSE_BYTES =
            "document-server.index-from-source.limits.maxResponseBytes";
    private static final int DEFAULT_PORT = 8080;
    private static final Set<String> SUPPORTED_KEYS = Set.of(
            SERVER_ROOT,
            SERVER_RUNTIME_MODE,
            SERVER_PORT,
            SERVER_BIND_HOST,
            KEYS_SOURCE,
            ACCESS_MODE,
            TRUSTED_PROXY_ENABLED,
            TRUSTED_PROXY_SOURCES,
            TRUSTED_PROXY_PROVIDER_ID,
            OPERATIONAL_LOGS_ENABLED,
            OPERATIONAL_LOGS_FILE_PATTERN,
            OPERATIONAL_LOGS_MAX_FILE_BYTES,
            OPERATIONAL_LOGS_ROTATED_FILE_COUNT,
            OPERATIONAL_LOGS_APPEND,
            INDEX_MAX_AUTOSTARTED,
            INDEX_MAX_OWNED_PER_SUBJECT,
            INDEX_MAX_AUTOSTARTED_PER_SUBJECT,
            BROWSER_SESSION_ENABLED,
            BROWSER_SESSION_LIFETIME_SECONDS,
            BROWSER_SESSION_MAX_SESSIONS,
            BROWSER_SESSION_SAME_SITE,
            BROWSER_SESSION_SECURE_COOKIES,
            FEDERATED_GLOBAL_ACTIVE,
            FEDERATED_GLOBAL_QUEUED,
            FEDERATED_PER_REQUEST,
            RECOVERY_DELIVERY_PROVIDER,
            RECOVERY_DELIVERY_SMTP_HOST,
            RECOVERY_DELIVERY_SMTP_PORT,
            RECOVERY_DELIVERY_SMTP_TLS_MODE,
            RECOVERY_DELIVERY_SMTP_AUTH_MODE,
            RECOVERY_DELIVERY_SMTP_USERNAME,
            RECOVERY_DELIVERY_SMTP_PASSWORD,
            RECOVERY_DELIVERY_SMTP_FROM_ADDRESS,
            RECOVERY_DELIVERY_SMTP_REPLY_TO_ADDRESS,
            RECOVERY_DELIVERY_SMTP_CONNECT_TIMEOUT,
            RECOVERY_DELIVERY_SMTP_READ_TIMEOUT,
            RECOVERY_DELIVERY_SMTP_WRITE_TIMEOUT,
            RECOVERY_DELIVERY_SMTP_SUBJECT,
            DOCUMENT_SERVER_VERIFICATION_MATERIAL_EXPORT_PATH,
            DOCUMENT_SERVER_INDEX_FROM_SOURCE_ENABLED,
            DOCUMENT_SERVER_INDEX_FROM_SOURCE_BASE_URI,
            DOCUMENT_SERVER_INDEX_FROM_SOURCE_CONNECT_TIMEOUT,
            DOCUMENT_SERVER_INDEX_FROM_SOURCE_REQUEST_TIMEOUT,
            DOCUMENT_SERVER_INDEX_FROM_SOURCE_MAX_REQUEST_BYTES,
            DOCUMENT_SERVER_INDEX_FROM_SOURCE_MAX_RESPONSE_BYTES);

    /**
     * Creates a configuration loader.
     */
    public ServerConfigurationLoader() {
        // Stateless loader.
    }

    /**
     * Loads configuration using the server precedence and validation rules.
     *
     * @param options parsed command-line options; must not be {@code null}
     * @return validated immutable configuration
     * @throws IllegalArgumentException if configuration is missing or invalid
     * @throws UncheckedIOException if the properties file cannot be read
     */
    public EgothorServerConfiguration load(final ServerCommandLineOptions options) {
        final Properties properties = loadProperties(options);
        rejectUnknownProperties(properties);

        final String serverRootValue = chooseString(options.serverRoot().map(Path::toString), properties, SERVER_ROOT)
                .orElseThrow(() -> new IllegalArgumentException("server.root is required."));
        final String runtimeModeValue = chooseString(options.runtimeMode().map(Enum::name), properties, SERVER_RUNTIME_MODE)
                .orElseThrow(() -> new IllegalArgumentException("server.runtimeMode is required."));
        final String accessModeValue = chooseString(options.accessControlMode().map(Enum::name), properties, ACCESS_MODE)
                .orElseThrow(() -> new IllegalArgumentException("access.mode is required."));
        final int port = choosePort(options.port(), properties);
        final String bindHost = chooseString(options.bindHost(), properties, SERVER_BIND_HOST)
                .orElse(EgothorServerConfiguration.DEFAULT_BIND_HOST);
        final String keySource = chooseString(options.keySource(), properties, KEYS_SOURCE).orElse("");
        final EgothorServerRuntimeMode runtimeMode = EgothorServerRuntimeMode.parse(runtimeModeValue);
        final EgothorTrustedProxyConfiguration trustedProxy = trustedProxy(properties);
        final EgothorOperationalLogConfiguration operationalLogs = operationalLogs(
                properties,
                Path.of(serverRootValue),
                runtimeMode);
        final EgothorIndexQuotaConfiguration indexQuotas = indexQuotas(properties);
        final EgothorBrowserSessionConfiguration browserSessions = browserSessions(properties, runtimeMode);
        final EgothorFederatedSearchConfiguration federatedSearch = federatedSearch(properties);
        final EgothorRecoveryDeliveryConfiguration recoveryDelivery = recoveryDelivery(properties);
        final EgothorDocumentServerVerificationExportConfiguration documentServerVerificationExport =
                documentServerVerificationExport(properties);
        final EgothorDocumentServerIndexFromSourceConfiguration documentServerIndexFromSource =
                documentServerIndexFromSource(properties);

        return new EgothorServerConfiguration(
                Path.of(serverRootValue),
                runtimeMode,
                port,
                bindHost,
                keySource,
                EgothorAccessControlMode.parse(accessModeValue),
                trustedProxy,
                operationalLogs,
                indexQuotas,
                browserSessions,
                recoveryDelivery,
                documentServerVerificationExport,
                documentServerIndexFromSource,
                federatedSearch);
    }

    private static EgothorFederatedSearchConfiguration federatedSearch(final Properties properties) {
        final EgothorFederatedSearchConfiguration defaults = EgothorFederatedSearchConfiguration.defaults();
        return new EgothorFederatedSearchConfiguration(
                intProperty(properties, FEDERATED_GLOBAL_ACTIVE, defaults.globalActiveBranches()),
                intProperty(properties, FEDERATED_GLOBAL_QUEUED, defaults.globalQueuedBranches()),
                intProperty(properties, FEDERATED_PER_REQUEST, defaults.perRequestBranches()));
    }

    private static EgothorDocumentServerIndexFromSourceConfiguration documentServerIndexFromSource(
            final Properties properties) {
        if (!booleanProperty(properties, DOCUMENT_SERVER_INDEX_FROM_SOURCE_ENABLED, false)) {
            return EgothorDocumentServerIndexFromSourceConfiguration.disabled();
        }
        return new EgothorDocumentServerIndexFromSourceConfiguration(
                true,
                URI.create(requiredText(properties, DOCUMENT_SERVER_INDEX_FROM_SOURCE_BASE_URI)),
                Duration.ofMillis(intProperty(properties, DOCUMENT_SERVER_INDEX_FROM_SOURCE_CONNECT_TIMEOUT, 2_000)),
                Duration.ofMillis(intProperty(properties, DOCUMENT_SERVER_INDEX_FROM_SOURCE_REQUEST_TIMEOUT, 10_000)),
                intProperty(properties, DOCUMENT_SERVER_INDEX_FROM_SOURCE_MAX_REQUEST_BYTES, 131_072),
                intProperty(properties, DOCUMENT_SERVER_INDEX_FROM_SOURCE_MAX_RESPONSE_BYTES, 1_048_576));
    }

    private static String requiredText(final Properties properties, final String key) {
        final String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(key + " is required when document-server index-from-source is enabled.");
        }
        return value.trim();
    }

    private static EgothorDocumentServerVerificationExportConfiguration documentServerVerificationExport(
            final Properties properties) {
        final String value = properties.getProperty(DOCUMENT_SERVER_VERIFICATION_MATERIAL_EXPORT_PATH);
        if (value == null) {
            return EgothorDocumentServerVerificationExportConfiguration.disabled();
        }
        if (value.isBlank()) {
            throw new IllegalArgumentException(
                    DOCUMENT_SERVER_VERIFICATION_MATERIAL_EXPORT_PATH + " must not be blank when provided.");
        }
        return EgothorDocumentServerVerificationExportConfiguration.configured(Path.of(value.trim()));
    }

    private static Properties loadProperties(final ServerCommandLineOptions options) {
        final Properties properties = new Properties();
        if (options.configPath().isEmpty()) {
            return properties;
        }
        final Path configPath = options.configPath().orElseThrow();
        if (!Files.isRegularFile(configPath)) {
            throw new IllegalArgumentException("Configuration file does not exist or is not a regular file.");
        }
        try (Reader reader = Files.newBufferedReader(configPath, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to load Java properties configuration.", exception);
        } catch (final IllegalArgumentException exception) {
            throw new IllegalArgumentException("Malformed Java properties configuration.", exception);
        }
        return properties;
    }

    private static void rejectUnknownProperties(final Properties properties) {
        final Set<String> names = new HashSet<>(properties.stringPropertyNames());
        names.removeAll(SUPPORTED_KEYS);
        if (!names.isEmpty()) {
            throw new IllegalArgumentException("Unknown configuration property: " + names.iterator().next());
        }
    }

    private static Optional<String> chooseString(
            final Optional<String> commandLineValue,
            final Properties properties,
            final String key) {
        if (commandLineValue.isPresent()) {
            return commandLineValue;
        }
        final String propertyValue = properties.getProperty(key);
        if (propertyValue == null) {
            return Optional.empty();
        }
        if (propertyValue.isBlank()) {
            throw new IllegalArgumentException(key + " must not be blank when provided.");
        }
        return Optional.of(propertyValue.trim());
    }

    private static int choosePort(final Optional<Integer> commandLineValue, final Properties properties) {
        if (commandLineValue.isPresent()) {
            return commandLineValue.orElseThrow().intValue();
        }
        final String propertyValue = properties.getProperty(SERVER_PORT);
        if (propertyValue == null) {
            return DEFAULT_PORT;
        }
        if (propertyValue.isBlank()) {
            throw new IllegalArgumentException("server.port must not be blank when provided.");
        }
        try {
            return Integer.parseInt(propertyValue.trim());
        } catch (final NumberFormatException exception) {
            throw new IllegalArgumentException("server.port must be a decimal integer.", exception);
        }
    }

    private static EgothorTrustedProxyConfiguration trustedProxy(final Properties properties) {
        final boolean enabled = booleanProperty(properties, TRUSTED_PROXY_ENABLED, false);
        final List<String> sources = listProperty(properties, TRUSTED_PROXY_SOURCES);
        final String providerId = properties.getProperty(
                TRUSTED_PROXY_PROVIDER_ID,
                EgothorTrustedProxyConfiguration.DEFAULT_EXTERNAL_PROVIDER_ID).trim();
        return new EgothorTrustedProxyConfiguration(enabled, sources, providerId);
    }

    private static EgothorOperationalLogConfiguration operationalLogs(
            final Properties properties,
            final Path serverRoot,
            final EgothorServerRuntimeMode runtimeMode) {
        final boolean defaultEnabled = runtimeMode == EgothorServerRuntimeMode.PRODUCTION;
        final boolean enabled = booleanProperty(properties, OPERATIONAL_LOGS_ENABLED, defaultEnabled);
        if (!enabled) {
            return EgothorOperationalLogConfiguration.disabled();
        }
        final Path defaultPattern = serverRoot.resolve("logs").resolve("egothor-runtime-%g.log");
        final String patternValue = properties.getProperty(OPERATIONAL_LOGS_FILE_PATTERN);
        final Path pattern = patternValue == null || patternValue.isBlank()
                ? defaultPattern
                : Path.of(patternValue.trim());
        final int maxFileBytes = intProperty(properties, OPERATIONAL_LOGS_MAX_FILE_BYTES, 16_777_216);
        final int rotatedFileCount = intProperty(properties, OPERATIONAL_LOGS_ROTATED_FILE_COUNT, 8);
        final boolean append = booleanProperty(properties, OPERATIONAL_LOGS_APPEND, true);
        return new EgothorOperationalLogConfiguration(enabled, pattern, maxFileBytes, rotatedFileCount, append);
    }

    private static EgothorIndexQuotaConfiguration indexQuotas(final Properties properties) {
        final EgothorIndexQuotaConfiguration defaults = EgothorIndexQuotaConfiguration.defaults();
        return new EgothorIndexQuotaConfiguration(
                intProperty(properties, INDEX_MAX_AUTOSTARTED, defaults.maxAutoStartedIndexes()),
                intProperty(properties, INDEX_MAX_OWNED_PER_SUBJECT, defaults.maxOwnedIndexesPerSubject()),
                intProperty(
                        properties,
                        INDEX_MAX_AUTOSTARTED_PER_SUBJECT,
                        defaults.maxAutoStartedOwnedIndexesPerSubject()));
    }

    private static EgothorBrowserSessionConfiguration browserSessions(
            final Properties properties,
            final EgothorServerRuntimeMode runtimeMode) {
        final EgothorBrowserSessionConfiguration defaults = EgothorBrowserSessionConfiguration.defaults(runtimeMode);
        final boolean enabled = booleanProperty(properties, BROWSER_SESSION_ENABLED, defaults.enabled());
        final long lifetimeSeconds = longProperty(
                properties,
                BROWSER_SESSION_LIFETIME_SECONDS,
                defaults.sessionLifetime().toSeconds());
        final int maxSessions = intProperty(properties, BROWSER_SESSION_MAX_SESSIONS, defaults.maxSessions());
        final String sameSite = properties.getProperty(BROWSER_SESSION_SAME_SITE, defaults.sameSite()).trim();
        final boolean secureCookies = booleanProperty(
                properties,
                BROWSER_SESSION_SECURE_COOKIES,
                defaults.secureCookies());
        return new EgothorBrowserSessionConfiguration(
                enabled,
                Duration.ofSeconds(lifetimeSeconds),
                maxSessions,
                sameSite,
                secureCookies);
    }

    private static EgothorRecoveryDeliveryConfiguration recoveryDelivery(final Properties properties) {
        final EgothorRecoveryDeliveryConfiguration defaults = EgothorRecoveryDeliveryConfiguration.disabled();
        final String providerValue = properties.getProperty(
                RECOVERY_DELIVERY_PROVIDER,
                defaults.providerKind().name());
        final EgothorRecoveryDeliveryProviderKind providerKind =
                EgothorRecoveryDeliveryProviderKind.parse(providerValue);
        final String tlsModeValue = properties.getProperty(
                RECOVERY_DELIVERY_SMTP_TLS_MODE,
                defaults.smtpTlsMode().name());
        final String authModeValue = properties.getProperty(
                RECOVERY_DELIVERY_SMTP_AUTH_MODE,
                defaults.smtpAuthMode().name());
        return new EgothorRecoveryDeliveryConfiguration(
                providerKind,
                chooseString(Optional.empty(), properties, RECOVERY_DELIVERY_SMTP_HOST).orElse(""),
                intProperty(properties, RECOVERY_DELIVERY_SMTP_PORT, defaults.smtpPort()),
                EgothorRecoverySmtpTlsMode.parse(tlsModeValue),
                EgothorRecoverySmtpAuthMode.parse(authModeValue),
                chooseString(Optional.empty(), properties, RECOVERY_DELIVERY_SMTP_USERNAME).orElse(""),
                chooseString(Optional.empty(), properties, RECOVERY_DELIVERY_SMTP_PASSWORD).orElse(""),
                chooseString(Optional.empty(), properties, RECOVERY_DELIVERY_SMTP_FROM_ADDRESS).orElse(""),
                chooseString(Optional.empty(), properties, RECOVERY_DELIVERY_SMTP_REPLY_TO_ADDRESS).orElse(""),
                Duration.ofMillis(longProperty(
                        properties,
                        RECOVERY_DELIVERY_SMTP_CONNECT_TIMEOUT,
                        defaults.smtpConnectTimeout().toMillis())),
                Duration.ofMillis(longProperty(
                        properties,
                        RECOVERY_DELIVERY_SMTP_READ_TIMEOUT,
                        defaults.smtpReadTimeout().toMillis())),
                Duration.ofMillis(longProperty(
                        properties,
                        RECOVERY_DELIVERY_SMTP_WRITE_TIMEOUT,
                        defaults.smtpWriteTimeout().toMillis())),
                chooseString(Optional.empty(), properties, RECOVERY_DELIVERY_SMTP_SUBJECT)
                        .orElse(defaults.smtpSubject()));
    }

    private static boolean booleanProperty(final Properties properties, final String key, final boolean defaultValue) {
        final String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        final String trimmed = value.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return true;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return false;
        }
        throw new IllegalArgumentException(key + " must be true or false.");
    }

    private static int intProperty(final Properties properties, final String key, final int defaultValue) {
        final String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        if (value.isBlank()) {
            throw new IllegalArgumentException(key + " must not be blank when provided.");
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (final NumberFormatException exception) {
            throw new IllegalArgumentException(key + " must be a decimal integer.", exception);
        }
    }

    private static long longProperty(final Properties properties, final String key, final long defaultValue) {
        final String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        if (value.isBlank()) {
            throw new IllegalArgumentException(key + " must not be blank when provided.");
        }
        try {
            return Long.parseLong(value.trim());
        } catch (final NumberFormatException exception) {
            throw new IllegalArgumentException(key + " must be a decimal integer.", exception);
        }
    }

    private static List<String> listProperty(final Properties properties, final String key) {
        final String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            return List.of();
        }
        final String[] parts = value.split(",");
        final ArrayList<String> values = new ArrayList<>(parts.length);
        for (final String part : parts) {
            if (part.isBlank()) {
                throw new IllegalArgumentException(key + " contains a blank list item.");
            }
            values.add(part.trim());
        }
        return List.copyOf(values);
    }
}

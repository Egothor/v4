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

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.HashSet;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;
import org.egothor.documentstore.kappa.DocumentServerVerificationPolicy;

/**
 * Java-properties configuration loader for the document-server daemon.
 */
public final class DocumentServerConfigurationLoader {

    private static final String SERVER_PORT = "server.port";
    private static final String SERVER_BIND_HOST = "server.bindHost";
    private static final String VERIFICATION_MATERIAL_PATH = "document-server.verification-material.path";
    private static final String VERIFICATION_MATERIAL_SOURCE_KIND = "document-server.verification-material.sourceKind";
    private static final String VERIFICATION_MATERIAL_WAIT_ENABLED =
            "document-server.verification-material.wait.enabled";
    private static final String VERIFICATION_MATERIAL_WAIT_MAXIMUM_ATTEMPTS =
            "document-server.verification-material.wait.maximumAttempts";
    private static final String VERIFICATION_MATERIAL_WAIT_INITIAL_DELAY =
            "document-server.verification-material.wait.initialDelayMillis";
    private static final String VERIFICATION_MATERIAL_WAIT_MAXIMUM_DELAY =
            "document-server.verification-material.wait.maximumDelayMillis";
    private static final String DOCUMENT_SERVER_ISSUER = "document-server.issuer";
    private static final String DOCUMENT_SERVER_AUDIENCE = "document-server.audience";
    private static final String SOURCE_KEY_ROUTES_ENABLED = "document-server.source-key.routes.enabled";
    private static final String SOURCE_KEY_STORAGE_ROOT = "document-server.source-key.storage.root";
    private static final String SOURCE_KEY_DOMAIN_ID = "document-server.source-key.domainId";
    private static final String SOURCE_KEY_POLICY_FINGERPRINT = "document-server.source-key.policyFingerprint";
    private static final String SOURCE_KEY_AUDIT_PATH = "document-server.source-key.audit.path";
    private static final String SOURCE_KEY_MAX_PAYLOAD_BYTES = "document-server.source-key.limits.maxPayloadBytes";
    private static final String SOURCE_KEY_MAX_VERSION_COUNT = "document-server.source-key.limits.maxVersionCount";
    private static final String SOURCE_KEY_MAX_SNIPPET_TOKENS =
            "document-server.source-key.limits.maxSnippetTokens";
    private static final String SOURCE_KEY_REQUIRED_CLEARANCE_RANK =
            "document-server.source-key.token.requiredClearanceRank";
    private static final String SOURCE_KEY_REQUIRED_INTEGRITY_RANK =
            "document-server.source-key.token.requiredIntegrityRank";
    private static final Set<String> SUPPORTED_KEYS = Set.of(
            SERVER_PORT,
            SERVER_BIND_HOST,
            VERIFICATION_MATERIAL_PATH,
            VERIFICATION_MATERIAL_SOURCE_KIND,
            VERIFICATION_MATERIAL_WAIT_ENABLED,
            VERIFICATION_MATERIAL_WAIT_MAXIMUM_ATTEMPTS,
            VERIFICATION_MATERIAL_WAIT_INITIAL_DELAY,
            VERIFICATION_MATERIAL_WAIT_MAXIMUM_DELAY,
            DOCUMENT_SERVER_ISSUER,
            DOCUMENT_SERVER_AUDIENCE,
            SOURCE_KEY_ROUTES_ENABLED,
            SOURCE_KEY_STORAGE_ROOT,
            SOURCE_KEY_DOMAIN_ID,
            SOURCE_KEY_POLICY_FINGERPRINT,
            SOURCE_KEY_AUDIT_PATH,
            SOURCE_KEY_MAX_PAYLOAD_BYTES,
            SOURCE_KEY_MAX_VERSION_COUNT,
            SOURCE_KEY_MAX_SNIPPET_TOKENS,
            SOURCE_KEY_REQUIRED_CLEARANCE_RANK,
            SOURCE_KEY_REQUIRED_INTEGRITY_RANK);

    /**
     * Creates a configuration loader.
     */
    public DocumentServerConfigurationLoader() {
        // Stateless loader.
    }

    /**
     * Loads configuration from the supplied properties file.
     *
     * @param path Java properties file
     * @return validated configuration
     */
    public EgothorDocumentServerConfiguration load(final Path path) {
        final Path configPath = Objects.requireNonNull(path, "path");
        if (!Files.isRegularFile(configPath)) {
            throw new IllegalArgumentException("Configuration file does not exist or is not a regular file.");
        }
        final Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(configPath, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to load Java properties configuration.", exception);
        } catch (final IllegalArgumentException exception) {
            throw new IllegalArgumentException("Malformed Java properties configuration.", exception);
        }
        return load(properties);
    }

    /**
     * Loads configuration from a properties object.
     *
     * @param properties properties to read
     * @return validated configuration
     */
    public EgothorDocumentServerConfiguration load(final Properties properties) {
        final Properties checked = Objects.requireNonNull(properties, "properties");
        rejectUnknownProperties(checked);
        final Path materialPath = Path.of(requiredString(checked, VERIFICATION_MATERIAL_PATH));
        final DocumentServerVerificationMaterialSourceKind sourceKind = sourceKind(stringProperty(
                checked,
                VERIFICATION_MATERIAL_SOURCE_KIND,
                DocumentServerVerificationMaterialSourceKind.SERVER_EXPORTED.name()));
        final String issuer = stringProperty(
                checked,
                DOCUMENT_SERVER_ISSUER,
                DocumentServerVerificationPolicy.DEFAULT_ISSUER);
        final String audience = stringProperty(
                checked,
                DOCUMENT_SERVER_AUDIENCE,
                DocumentServerVerificationPolicy.DEFAULT_AUDIENCE);
        final boolean waitEnabled = booleanProperty(checked, VERIFICATION_MATERIAL_WAIT_ENABLED, true);
        final int maximumAttempts = intProperty(checked, VERIFICATION_MATERIAL_WAIT_MAXIMUM_ATTEMPTS, 8);
        final Duration initialDelay = Duration.ofMillis(longProperty(
                checked,
                VERIFICATION_MATERIAL_WAIT_INITIAL_DELAY,
                100L));
        final Duration maximumDelay = Duration.ofMillis(longProperty(
                checked,
                VERIFICATION_MATERIAL_WAIT_MAXIMUM_DELAY,
                2_000L));
        final int port = intProperty(checked, SERVER_PORT, EgothorDocumentServerConfiguration.DEFAULT_PORT);
        final String bindHost = stringProperty(
                checked,
                SERVER_BIND_HOST,
                EgothorDocumentServerConfiguration.DEFAULT_BIND_HOST);
        final EgothorDocumentServerSourceKeyRoutesConfiguration sourceKeyRoutes = sourceKeyRoutes(checked);
        return new EgothorDocumentServerConfiguration(
                bindHost,
                port,
                EgothorDocumentServerConfiguration.verificationPolicy(
                        materialPath,
                        sourceKind,
                        issuer,
                        audience,
                        waitEnabled,
                        maximumAttempts,
                        initialDelay,
                        maximumDelay),
                sourceKeyRoutes);
    }

    private static EgothorDocumentServerSourceKeyRoutesConfiguration sourceKeyRoutes(final Properties properties) {
        final boolean enabled = booleanProperty(properties, SOURCE_KEY_ROUTES_ENABLED, false);
        if (!enabled) {
            return EgothorDocumentServerSourceKeyRoutesConfiguration.disabled();
        }
        final DocumentServerSourceKeyRuntime.Configuration runtimeConfiguration =
                new DocumentServerSourceKeyRuntime.Configuration(
                        Path.of(requiredString(properties, SOURCE_KEY_STORAGE_ROOT)),
                        requiredString(properties, SOURCE_KEY_DOMAIN_ID),
                        requiredString(properties, SOURCE_KEY_POLICY_FINGERPRINT),
                        intProperty(properties, SOURCE_KEY_MAX_PAYLOAD_BYTES, 65_536),
                        intProperty(properties, SOURCE_KEY_MAX_VERSION_COUNT, 64),
                        intProperty(properties, SOURCE_KEY_MAX_SNIPPET_TOKENS, 16),
                        intProperty(properties, SOURCE_KEY_REQUIRED_CLEARANCE_RANK, 0),
                        List.of(),
                        intProperty(properties, SOURCE_KEY_REQUIRED_INTEGRITY_RANK, 0));
        return EgothorDocumentServerSourceKeyRoutesConfiguration.enabled(
                runtimeConfiguration,
                Path.of(requiredString(properties, SOURCE_KEY_AUDIT_PATH)));
    }

    private static void rejectUnknownProperties(final Properties properties) {
        final Set<String> names = new HashSet<>(properties.stringPropertyNames());
        names.removeAll(SUPPORTED_KEYS);
        if (!names.isEmpty()) {
            throw new IllegalArgumentException("Unknown configuration property: " + names.iterator().next());
        }
    }

    private static DocumentServerVerificationMaterialSourceKind sourceKind(final String value) {
        try {
            return DocumentServerVerificationMaterialSourceKind.valueOf(value);
        } catch (final IllegalArgumentException exception) {
            throw new IllegalArgumentException("Verification material source kind is unsupported.", exception);
        }
    }

    private static String requiredString(final Properties properties, final String key) {
        final String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(key + " is required.");
        }
        return value.trim();
    }

    private static String stringProperty(final Properties properties, final String key, final String defaultValue) {
        final String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        if (value.isBlank()) {
            throw new IllegalArgumentException(key + " must not be blank when provided.");
        }
        return value.trim();
    }

    private static boolean booleanProperty(
            final Properties properties,
            final String key,
            final boolean defaultValue) {
        final String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        if ("true".equalsIgnoreCase(value.trim())) {
            return true;
        }
        if ("false".equalsIgnoreCase(value.trim())) {
            return false;
        }
        throw new IllegalArgumentException(key + " must be true or false.");
    }

    private static int intProperty(final Properties properties, final String key, final int defaultValue) {
        final long value = longProperty(properties, key, defaultValue);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key + " is outside the integer range.");
        }
        return (int) value;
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
}

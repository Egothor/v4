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

package org.egothor.server.internal.bootstrap;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.internal.catalog.CatalogKeyReferenceRecord;
import org.egothor.server.internal.catalog.CatalogKeyReferenceState;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.identity.FileIdentityRepository;
import org.egothor.server.internal.identity.IdentityBootstrapResult;
import org.egothor.server.internal.identity.IdentityBootstrapService;
import org.egothor.server.internal.secrets.KeyAccessModel;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.KeyReferenceScope;
import org.egothor.server.internal.secrets.KeyVerificationMethod;
import org.egothor.server.internal.secrets.SecretLifecycleResult;
import org.egothor.server.internal.secrets.SecretLifecycleStatus;
import org.egothor.server.internal.secrets.EnvironmentSecretProvider;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Supported CLI clean-install bootstrap service for server-local state.
 */
public final class ServerStateBootstrapService {

    private static final String VERIFIER_KEY_ID = "api-key-bootstrap-verifier";
    private static final String ZEROECHO_KEYRING = "security/bootstrap-zeroecho.keyring";

    private final Clock clock;
    private final SecureRandom secureRandom;
    private final EnvironmentSecretProvider.EnvironmentReader environment;

    /**
     * Creates a bootstrap service.
     *
     * @param clock deterministic clock
     * @param secureRandom random source
     */
    public ServerStateBootstrapService(final Clock clock, final SecureRandom secureRandom) {
        this(clock, secureRandom, System::getenv);
    }

    /**
     * Creates a bootstrap service with an explicit environment source for controlled execution.
     *
     * @param clock deterministic clock
     * @param secureRandom random source
     * @param environment environment source for the ZeroEcho keyring password
     */
    public ServerStateBootstrapService(
            final Clock clock,
            final SecureRandom secureRandom,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
        this.environment = Objects.requireNonNull(environment, "environment");
    }

    /**
     * Initializes a clean server root and creates initial administrative API-key verifier state.
     *
     * @param configuration validated server configuration
     * @param input source for one caller-owned token suffix line
     * @return safe bootstrap result
     */
    public ServerStateBootstrapResult initialize(
            final EgothorServerConfiguration configuration,
            final InputStream input) {
        Objects.requireNonNull(configuration, "configuration");
        final Path serverRoot = configuration.serverRoot().toAbsolutePath().normalize();
        rejectUnsafeExistingRoot(serverRoot);
        final byte[] suffix = readTokenSuffix(input);
        final Path keyring = serverRoot.resolve(ZEROECHO_KEYRING).normalize();
        try (WipeableSecret tokenSuffix = WipeableSecret.copyOf(suffix);
                SecretProviderRegistry providerRegistry = SecretProviderRegistry.defaults(environment, keyring)) {
            createLayout(serverRoot);
            final IndexCatalogRegistry catalogRegistry = new IndexCatalogRegistry(serverRoot);
            catalogRegistry.initializeAndListIndexes();
            final SecretLifecycleResult generated = providerRegistry.provider(KeyReferenceKind.ZEROECHO)
                    .generate(VERIFIER_KEY_ID, "AES-256");
            if (generated.status() != SecretLifecycleStatus.SUCCESS) {
                throw new IllegalStateException("Bootstrap verifier key generation failed.");
            }
            final FileIdentityRepository identityRepository = new FileIdentityRepository(serverRoot);
            final IdentityBootstrapResult identity = new IdentityBootstrapService(
                    identityRepository,
                    new SecretResolutionService(providerRegistry),
                    secureRandom)
                    .bootstrapRootApiKey(VERIFIER_KEY_ID, generated.reference(), tokenSuffix, Instant.now(clock));
            catalogRegistry.upsertKeyReference(new CatalogKeyReferenceRecord(
                    VERIFIER_KEY_ID,
                    generated.reference().source(),
                    KeyReferenceKind.ZEROECHO,
                    KeyReferenceScope.SERVER,
                    KeyVerificationMethod.NONE,
                    null,
                    KeyAccessModel.STABLE_PRIMARY_SECRET,
                    identity.subjectId(),
                    CatalogKeyReferenceState.ACTIVE,
                    "AES-256",
                    identity.subjectId()));
            writeBootstrapEvidence(serverRoot, identity, Instant.now(clock));
            return new ServerStateBootstrapResult(
                    identity.subjectId(),
                    identity.roleId(),
                    identity.credentialId(),
                    identity.verificationSecretRef());
        } finally {
            Arrays.fill(suffix, (byte) 0);
        }
    }

    private static void rejectUnsafeExistingRoot(final Path serverRoot) {
        try {
            if (Files.notExists(serverRoot)) {
                return;
            }
            if (!Files.isDirectory(serverRoot)) {
                throw new IllegalStateException("server.root exists but is not a directory.");
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(serverRoot)) {
                if (stream.iterator().hasNext()) {
                    throw new IllegalStateException("server.root already contains state; bootstrap refused.");
                }
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to inspect server.root for bootstrap.", exception);
        }
    }

    private static void createLayout(final Path serverRoot) {
        try {
            Files.createDirectories(serverRoot.resolve("catalog"));
            Files.createDirectories(serverRoot.resolve("indexes"));
            Files.createDirectories(serverRoot.resolve("audit"));
            Files.createDirectories(serverRoot.resolve("pipelines"));
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to create bootstrap state directories.", exception);
        }
    }

    private static byte[] readTokenSuffix(final InputStream input) {
        Objects.requireNonNull(input, "input");
        try {
            final BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            final String line = reader.readLine();
            if (line == null || line.isBlank() || line.length() > 512 || line.contains(".")) {
                throw new IllegalArgumentException("Bootstrap token suffix is missing or invalid.");
            }
            return line.getBytes(StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read bootstrap token suffix.", exception);
        }
    }

    private static void writeBootstrapEvidence(
            final Path serverRoot,
            final IdentityBootstrapResult identity,
            final Instant createdAt) {
        final String content = "{\"evidenceClass\":\"T19_BOOTSTRAP\","
                + "\"createdAt\":\"" + createdAt + "\","
                + "\"subjectId\":\"" + identity.subjectId() + "\","
                + "\"roleId\":\"" + identity.roleId() + "\","
                + "\"credentialId\":\"" + identity.credentialId() + "\","
                + "\"secretMaterial\":\"redacted\","
                + "\"claimBoundary\":\"local bootstrap provenance only\"}\n";
        try {
            final Path file = serverRoot.resolve("audit/bootstrap-provenance.json").normalize();
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to write bootstrap provenance.", exception);
        }
    }
}

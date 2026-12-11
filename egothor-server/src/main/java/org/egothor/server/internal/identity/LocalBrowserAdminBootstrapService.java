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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.internal.catalog.CatalogKeyReferenceRecord;
import org.egothor.server.internal.catalog.CatalogKeyReferenceState;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.secrets.KeyAccessModel;
import org.egothor.server.internal.secrets.EnvironmentSecretProvider;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.KeyReferenceScope;
import org.egothor.server.internal.secrets.KeyVerificationMethod;
import org.egothor.server.internal.secrets.SecretLifecycleResult;
import org.egothor.server.internal.secrets.SecretLifecycleStatus;
import org.egothor.server.internal.secrets.SecretProviderRegistry;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Provisions the first local browser administrator credential over supported server state stores.
 *
 * <p>This service is intended for local operator bootstrap flows after the root API-key bootstrap
 * has created the identity repository and catalog. It creates one enabled local password/TOTP
 * credential for an administrator subject and returns only one-time TOTP provisioning material to
 * the caller. It does not persist plaintext passwords or TOTP seeds in the identity repository.</p>
 */
public final class LocalBrowserAdminBootstrapService {

    private static final int TOTP_SECRET_BYTES = 16;
    private static final String ROOT_ADMIN_ROLE_ID = "root-admin";
    private static final String ZEROECHO_KEYRING = "security/bootstrap-zeroecho.keyring";
    private static final String LOCAL_DESCRIPTOR_SHA_A = "sha256:" + "a".repeat(64);
    private static final String LOCAL_DESCRIPTOR_SHA_B = "sha256:" + "b".repeat(64);

    private final Clock clock;
    private final SecureRandom secureRandom;
    private final EnvironmentSecretProvider.EnvironmentReader environment;

    /**
     * Creates a local browser administrator bootstrap service.
     *
     * @param clock clock used for credential activation metadata
     * @param secureRandom random source for subject ids, password salts, and TOTP material
     */
    public LocalBrowserAdminBootstrapService(final Clock clock, final SecureRandom secureRandom) {
        this(clock, secureRandom, System::getenv);
    }

    /**
     * Creates the service with a supplied environment source for controlled execution.
     *
     * @param clock clock used for credential activation metadata
     * @param secureRandom random source for subject ids, password salts, and TOTP material
     * @param environment source of the ZeroEcho keyring password
     */
    public LocalBrowserAdminBootstrapService(
            final Clock clock,
            final SecureRandom secureRandom,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
        this.environment = Objects.requireNonNull(environment, "environment");
    }

    /**
     * Creates one local browser administrator credential.
     *
     * @param configuration validated server configuration
     * @param username local username for the browser login form
     * @param input source for one caller-owned password line
     * @return one-time safe provisioning result
     */
    public LocalBrowserAdminBootstrapResult create(
            final EgothorServerConfiguration configuration,
            final String username,
            final InputStream input) {
        final String subjectId = "sub-" + UUID.randomUUID();
        return provision(configuration, subjectId, username, input,
                localAdminSubject(subjectId, IdentityValidation.validateLocalUsername(username)));
    }

    /**
     * Attaches a password and TOTP credential to an existing ordinary subject.
     *
     * <p>The subject must already exist, be enabled, and have no administrative role or existing
     * local credential. This operation does not change the subject's authorization attributes.
     * The returned TOTP seed must be enrolled by the caller and is not retained as plaintext.</p>
     *
     * @param configuration validated server configuration
     * @param subjectId existing non-administrative subject identifier
     * @param username unique local browser username
     * @param input source for one caller-owned password line
     * @return one-time credential provisioning result
     */
    public LocalBrowserAdminBootstrapResult createUser(
            final EgothorServerConfiguration configuration,
            final String subjectId,
            final String username,
            final InputStream input) {
        return provision(configuration, IdentityValidation.validateSubjectId(subjectId), username, input, null);
    }

    private LocalBrowserAdminBootstrapResult provision(
            final EgothorServerConfiguration configuration,
            final String subjectId,
            final String username,
            final InputStream input,
            final IdentitySubjectRecord newSubject) {
        Objects.requireNonNull(configuration, "configuration");
        final String validatedUsername = IdentityValidation.validateLocalUsername(username);
        final Path serverRoot = configuration.serverRoot().toAbsolutePath().normalize();
        if (!Files.isRegularFile(serverRoot.resolve("security").resolve("identity.json"))) {
            throw new IllegalStateException("Root admin role is missing; run clean bootstrap first.");
        }
        final FileIdentityRepository identityRepository = new FileIdentityRepository(serverRoot);
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        requireRootRole(snapshot);
        rejectExistingUsername(snapshot, validatedUsername);
        if (newSubject == null) {
            requireOrdinarySubject(snapshot, subjectId);
        }
        final String mfaSecretRef = "mfa-totp-" + UUID.randomUUID();
        final byte[] password = readPassword(input);
        final byte[] totpSeed = AuthenticationCrypto.randomBytes(secureRandom, TOTP_SECRET_BYTES);
        try (WipeableSecret passwordSecret = WipeableSecret.copyOf(password);
                WipeableSecret totpSecret = WipeableSecret.copyOf(totpSeed);
                SecretProviderRegistry registry = SecretProviderRegistry.defaults(
                        environment, serverRoot.resolve(ZEROECHO_KEYRING))) {
            final SecretLifecycleResult imported = registry.provider(KeyReferenceKind.ZEROECHO)
                    .importSecret(mfaSecretRef, "AES-128", totpSecret);
            if (imported.status() != SecretLifecycleStatus.SUCCESS) {
                throw new IllegalStateException("Local administrator TOTP secret import failed.");
            }
            final LocalPasswordCredentialRecord credential = new LocalPasswordMfaCredentialFactory(secureRandom)
                    .create(
                            TransportAuthenticationFacade.LOCAL_PASSWORD_MFA_PROVIDER_ID,
                            validatedUsername,
                            subjectId,
                            passwordSecret,
                            mfaSecretRef,
                            "HmacSHA1",
                            6,
                            30,
                            1,
                            Instant.now(clock),
                            null);
            new IndexCatalogRegistry(serverRoot).upsertKeyReference(new CatalogKeyReferenceRecord(
                    mfaSecretRef,
                    imported.reference().source(),
                    KeyReferenceKind.ZEROECHO,
                    KeyReferenceScope.SERVER,
                    KeyVerificationMethod.NONE,
                    null,
                    KeyAccessModel.STABLE_PRIMARY_SECRET,
                    subjectId,
                    CatalogKeyReferenceState.ACTIVE,
                    "AES-128",
                    subjectId));
            IdentityRepositorySnapshot next = snapshot;
            if (provider(snapshot) == null) {
                next = next.withExternalProvider(localProvider());
            }
            if (newSubject != null) {
                next = next.withSubject(newSubject);
            }
            identityRepository.store(next.withLocalPasswordCredential(credential));
            return new LocalBrowserAdminBootstrapResult(
                    subjectId,
                    validatedUsername,
                    credential.credentialId(),
                    base32(totpSeed));
        } finally {
            Arrays.fill(password, (byte) 0);
            Arrays.fill(totpSeed, (byte) 0);
        }
    }

    private static void requireOrdinarySubject(final IdentityRepositorySnapshot snapshot, final String subjectId) {
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null || !subject.enabled()) {
            throw new IllegalStateException("Local user subject is unavailable.");
        }
        for (final String roleId : subject.roleIds()) {
            for (final IdentityRoleRecord role : snapshot.roles()) {
                if (role.roleId().equals(roleId) && role.enabled()
                        && (role.permissions().contains(IdentityPermission.SERVER_ADMIN)
                        || role.permissions().contains(IdentityPermission.SECURITY_ADMIN)
                        || role.permissions().contains(IdentityPermission.IDENTITY_MANAGE))) {
                    throw new IllegalStateException("Local user subject has administrative permissions.");
                }
            }
        }
        for (final LocalPasswordCredentialRecord credential : snapshot.localPasswordCredentials()) {
            if (credential.subjectId().equals(subjectId)) {
                throw new IllegalStateException("Local user subject already has a browser credential.");
            }
        }
    }

    private static void requireRootRole(final IdentityRepositorySnapshot snapshot) {
        IdentityRoleRecord role = null;
        for (final IdentityRoleRecord candidate : snapshot.roles()) {
            if (ROOT_ADMIN_ROLE_ID.equals(candidate.roleId())) {
                role = candidate;
                break;
            }
        }
        if (role == null || !role.enabled()) {
            throw new IllegalStateException("Root admin role is missing; run clean bootstrap first.");
        }
    }

    private static void rejectExistingUsername(
            final IdentityRepositorySnapshot snapshot,
            final String username) {
        for (final LocalPasswordCredentialRecord credential : snapshot.localPasswordCredentials()) {
            if (credential.enabled()
                    && TransportAuthenticationFacade.LOCAL_PASSWORD_MFA_PROVIDER_ID.equals(credential.providerId())
                    && credential.username().equals(username)) {
                throw new IllegalStateException("Local administrator username is already initialized.");
            }
        }
    }

    private static ExternalProviderDescriptorRecord provider(final IdentityRepositorySnapshot snapshot) {
        for (final ExternalProviderDescriptorRecord candidate : snapshot.externalProviders()) {
            if (TransportAuthenticationFacade.LOCAL_PASSWORD_MFA_PROVIDER_ID.equals(candidate.providerId())) {
                return candidate;
            }
        }
        return null;
    }

    private static IdentitySubjectRecord localAdminSubject(final String subjectId, final String username) {
        return new IdentitySubjectRecord(
                subjectId,
                true,
                "Local browser administrator",
                "Local browser administrator provisioned through the server CLI.",
                "default",
                "TOP_SECRET",
                100,
                List.of(),
                "HIGH",
                100,
                List.of(ROOT_ADMIN_ROLE_ID),
                List.of(),
                List.of(username),
                null,
                Map.of("local-bootstrap", "true"));
    }

    private static ExternalProviderDescriptorRecord localProvider() {
        return new ExternalProviderDescriptorRecord(
                TransportAuthenticationFacade.LOCAL_PASSWORD_MFA_PROVIDER_ID,
                true,
                "local-credential-mfa",
                "1",
                "local-credential-mfa",
                "local-credential-mfa-v1",
                true,
                false,
                Map.of(),
                LOCAL_DESCRIPTOR_SHA_A,
                LOCAL_DESCRIPTOR_SHA_B,
                List.of("LOCAL_CREDENTIAL_MFA"));
    }

    private static byte[] readPassword(final InputStream input) {
        Objects.requireNonNull(input, "input");
        try {
            final BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            final String line = reader.readLine();
            if (line == null || line.isBlank() || line.length() > 256) {
                throw new IllegalArgumentException("Local administrator password is missing or invalid.");
            }
            return line.getBytes(StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read local administrator password.", exception);
        }
    }

    private static String base32(final byte[] value) {
        final char[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
        final StringBuilder builder = new StringBuilder(((value.length + 4) / 5) * 8);
        int buffer = 0;
        int bitsLeft = 0;
        for (final byte current : value) {
            buffer = (buffer << 8) | (current & 0xff);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                builder.append(alphabet[(buffer >> (bitsLeft - 5)) & 0x1f]);
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            builder.append(alphabet[(buffer << (5 - bitsLeft)) & 0x1f]);
        }
        return builder.toString();
    }

    /**
     * One-time result for local browser administrator provisioning.
     *
     * @param subjectId created subject identifier
     * @param username local browser login username
     * @param credentialId local password credential identifier
     * @param totpProvisioningSecret one-time TOTP provisioning secret for authenticator setup
     */
    public record LocalBrowserAdminBootstrapResult(
            String subjectId,
            String username,
            String credentialId,
            String totpProvisioningSecret) {
    }
}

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
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.egothor.server.internal.secrets.KeyAvailability;
import org.egothor.server.internal.secrets.KeyAvailabilityStatus;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyVerificationRecord;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Creates the initial local root subject and API-key verifier during supported clean-install
 * bootstrap.
 *
 * <p>The service stores only verifier metadata. The caller supplies the token suffix through a
 * caller-owned {@link WipeableSecret}; the service combines it with the generated credential id for
 * verifier computation and wipes temporary byte arrays before returning. The plaintext token is not
 * returned, logged, or persisted.</p>
 */
public final class IdentityBootstrapService {

    private final IdentityRepository repository;
    private final SecretResolutionService secretResolutionService;
    private final SecureRandom secureRandom;

    /**
     * Creates a bootstrap service.
     *
     * @param repository identity repository
     * @param secretResolutionService resolver for the API-key verifier secret
     * @param secureRandom random source for salt generation
     */
    public IdentityBootstrapService(
            final IdentityRepository repository,
            final SecretResolutionService secretResolutionService,
            final SecureRandom secureRandom) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.secretResolutionService = Objects.requireNonNull(secretResolutionService, "secretResolutionService");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
    }

    /**
     * Initializes the root administrative subject and one API-key verifier.
     *
     * @param verificationSecretRef safe verifier-secret reference id
     * @param verificationSecretReference provider reference for verifier HMAC computation
     * @param tokenSuffix caller-owned token suffix bytes; must not include the credential id prefix
     * @param createdAt normalized bootstrap instant
     * @return safe bootstrap summary
     */
    public IdentityBootstrapResult bootstrapRootApiKey(
            final String verificationSecretRef,
            final KeyReference verificationSecretReference,
            final WipeableSecret tokenSuffix,
            final Instant createdAt) {
        Objects.requireNonNull(createdAt, "createdAt");
        final IdentityRepositorySnapshot initial = repository.initializeIfAbsent();
        if (!initial.subjects().isEmpty()
                || !initial.roles().isEmpty()
                || !initial.apiKeyCredentials().isEmpty()) {
            throw new IdentityRepositoryFormatException("Identity bootstrap requires an empty identity repository.");
        }
        final String subjectId = "sub-" + UUID.randomUUID();
        final String roleId = "root-admin";
        final String credentialId = "api-key-" + UUID.randomUUID();
        final String keyReferenceId = IdentityValidation.validateApiKeyVerificationSecretRef(verificationSecretRef);
        final byte[] salt = AuthenticationCrypto.randomBytes(secureRandom, 32);
        byte[] tokenBytes = null;
        byte[] verifier = null;
        try (WipeableSecret ownedTokenSuffix = tokenSuffix;
                KeyAvailability availability = secretResolutionService.resolve(
                        keyReferenceId,
                        Objects.requireNonNull(verificationSecretReference, "verificationSecretReference"),
                        KeyVerificationRecord.none())) {
            if (availability.status() != KeyAvailabilityStatus.AVAILABLE) {
                throw new IdentityRepositoryFormatException("Bootstrap API-key verifier secret is unavailable.");
            }
            tokenBytes = fullTokenBytes(credentialId, ownedTokenSuffix);
            verifier = AuthenticationCrypto.computeApiKeyVerifier(
                    availability.secret(),
                    credentialId,
                    salt,
                    tokenBytes);
            repository.createRole(new IdentityRoleRecord(
                    roleId,
                    true,
                    "Root administrator",
                    "Initial bootstrap administrative role.",
                    List.of(IdentityPermission.values())));
            repository.createSubject(new IdentitySubjectRecord(
                    subjectId,
                    true,
                    "Root administrator",
                    "Initial bootstrap administrative subject.",
                    "default",
                    "TOP_SECRET",
                    100,
                    List.of(),
                    "HIGH",
                    100,
                    List.of(roleId),
                    List.of(),
                    List.of("root"),
                    null,
                    java.util.Map.of("bootstrap", "true")));
            repository.createApiKeyCredential(new ApiKeyCredentialRecord(
                    credentialId,
                    subjectId,
                    true,
                    createdAt.toString(),
                    null,
                    AuthenticationCrypto.API_KEY_VERIFIER_ALGORITHM,
                    AuthenticationCrypto.API_KEY_VERIFIER_VERSION,
                    keyReferenceId,
                    AuthenticationCrypto.lowerHex(salt),
                    "sha256:" + AuthenticationCrypto.lowerHex(verifier)));
            return new IdentityBootstrapResult(subjectId, roleId, credentialId, keyReferenceId);
        } finally {
            Arrays.fill(salt, (byte) 0);
            if (tokenBytes != null) {
                Arrays.fill(tokenBytes, (byte) 0);
            }
            if (verifier != null) {
                Arrays.fill(verifier, (byte) 0);
            }
        }
    }

    private static byte[] fullTokenBytes(final String credentialId, final WipeableSecret suffix) {
        final byte[] id = credentialId.getBytes(StandardCharsets.UTF_8);
        final byte[] secret = suffix.copyBytes();
        try {
            final byte[] token = new byte[id.length + 1 + secret.length];
            System.arraycopy(id, 0, token, 0, id.length);
            token[id.length] = (byte) '.';
            System.arraycopy(secret, 0, token, id.length + 1, secret.length);
            return token;
        } finally {
            Arrays.fill(id, (byte) 0);
            Arrays.fill(secret, (byte) 0);
        }
    }
}

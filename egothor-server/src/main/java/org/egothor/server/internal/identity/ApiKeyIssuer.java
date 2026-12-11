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
import java.util.Objects;
import java.util.UUID;
import org.egothor.server.internal.secrets.KeyAvailability;
import org.egothor.server.internal.secrets.KeyAvailabilityStatus;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyVerificationRecord;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Issues and disables API-key credentials.
 */
final class ApiKeyIssuer {

    private final IdentityRepository repository;
    private final SecretResolutionService secretResolutionService;
    private final SecretReferenceResolver secretReferenceResolver;
    private final SecureRandom secureRandom;

    ApiKeyIssuer(
            final IdentityRepository repository,
            final SecretResolutionService secretResolutionService,
            final SecretReferenceResolver secretReferenceResolver,
            final SecureRandom secureRandom) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.secretResolutionService = Objects.requireNonNull(secretResolutionService, "secretResolutionService");
        this.secretReferenceResolver = Objects.requireNonNull(secretReferenceResolver, "secretReferenceResolver");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
    }

    IssuedApiKey issueApiKey(
            final String subjectId,
            final String verificationSecretRef,
            final KeyReference verificationSecretReference,
            final Instant notBefore,
            final Instant notAfter,
            final IdentityOperationAuthorization authorization) {
        requireAuthorized(authorization, IdentityOperation.ISSUE_API_KEY);
        final String validatedSubjectId = IdentityValidation.validateSubjectId(subjectId);
        final String keyReferenceId = IdentityValidation.validateApiKeyVerificationSecretRef(verificationSecretRef);
        final String credentialId = "api-key-" + UUID.randomUUID();
        final byte[] randomToken = AuthenticationCrypto.newApiKeyRandom(secureRandom);
        final byte[] salt = AuthenticationCrypto.randomBytes(secureRandom, 32);
        byte[] plaintextToken = null;
        byte[] verifier = null;
        try (KeyAvailability availability = secretResolutionService.resolve(
                keyReferenceId,
                verificationSecretReference,
                KeyVerificationRecord.none())) {
            if (availability.status() != KeyAvailabilityStatus.AVAILABLE) {
                throw new IdentityRepositoryFormatException("API-key verification secret is unavailable.");
            }
            final byte[] credentialIdBytes = credentialId.getBytes(StandardCharsets.UTF_8);
            final byte[] encodedToken = AuthenticationCrypto.base64UrlBytes(randomToken);
            try {
                plaintextToken = new byte[credentialIdBytes.length + 1 + encodedToken.length];
                System.arraycopy(credentialIdBytes, 0, plaintextToken, 0, credentialIdBytes.length);
                plaintextToken[credentialIdBytes.length] = (byte) '.';
                System.arraycopy(encodedToken, 0, plaintextToken, credentialIdBytes.length + 1, encodedToken.length);
                verifier = AuthenticationCrypto.computeApiKeyVerifier(
                        availability.secret(),
                        credentialId,
                        salt,
                        plaintextToken);
            } finally {
                Arrays.fill(credentialIdBytes, (byte) 0);
                Arrays.fill(encodedToken, (byte) 0);
            }
            final ApiKeyCredentialRecord credential = new ApiKeyCredentialRecord(
                    credentialId,
                    validatedSubjectId,
                    true,
                    notBefore == null ? null : notBefore.toString(),
                    notAfter == null ? null : notAfter.toString(),
                    AuthenticationCrypto.API_KEY_VERIFIER_ALGORITHM,
                    AuthenticationCrypto.API_KEY_VERIFIER_VERSION,
                    keyReferenceId,
                    AuthenticationCrypto.lowerHex(salt),
                    "sha256:" + AuthenticationCrypto.lowerHex(verifier));
            // Publish the validated reference first so an observer of the persisted credential
            // cannot encounter a missing runtime reference. A failed store creates no credential.
            secretReferenceResolver.publishApiKeyVerifier(keyReferenceId, verificationSecretReference);
            repository.createApiKeyCredential(credential);
            return new IssuedApiKey(credentialId, WipeableSecret.copyOf(plaintextToken));
        } finally {
            Arrays.fill(randomToken, (byte) 0);
            Arrays.fill(salt, (byte) 0);
            if (plaintextToken != null) {
                Arrays.fill(plaintextToken, (byte) 0);
            }
            if (verifier != null) {
                Arrays.fill(verifier, (byte) 0);
            }
        }
    }

    void disableApiKey(final String credentialId, final IdentityOperationAuthorization authorization) {
        requireAuthorized(authorization, IdentityOperation.DISABLE_API_KEY);
        repository.disableApiKeyCredential(credentialId);
    }

    private static void requireAuthorized(
            final IdentityOperationAuthorization authorization,
            final IdentityOperation expectedOperation) {
        if (authorization == null
                || !authorization.authorized()
                || authorization.operation() != expectedOperation) {
            throw new IdentityRepositoryFormatException("Identity operation is not authorized.");
        }
    }
}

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

import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import org.egothor.server.internal.secrets.KeyAvailability;
import org.egothor.server.internal.secrets.KeyAvailabilityStatus;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyVerificationRecord;
import org.egothor.server.internal.secrets.SecretResolutionService;

/**
 * Authenticates presented API keys against T6a verifier records.
 */
final class ApiKeyAuthenticationProvider implements AuthenticationProvider {

    private final AuthenticationProviderDescriptor descriptor;
    private final SecretResolutionService secretResolutionService;

    ApiKeyAuthenticationProvider(
            final String providerId,
            final SecretResolutionService secretResolutionService) {
        final String descriptorFingerprint = AuthenticationProviderDescriptor.fingerprint(
                "api-key",
                "org.egothor.server.auth.api-key",
                "1",
                "api-key-token-v1",
                true,
                false);
        this.descriptor = new AuthenticationProviderDescriptor(
                providerId,
                "api-key",
                "org.egothor.server.auth.api-key",
                "1",
                "api-key-token-v1",
                true,
                false,
                descriptorFingerprint,
                descriptorFingerprint);
        this.secretResolutionService = secretResolutionService;
    }

    @Override
    public AuthenticationProviderDescriptor descriptor() {
        return descriptor;
    }

    @Override
    public AuthenticationMethod method() {
        return AuthenticationMethod.API_KEY;
    }

    @Override
    public ProviderAuthenticationResult authenticate(
            final AuthenticationRequest request,
            final IdentityRepositorySnapshot snapshot,
            final AuthenticationRuntimeContext context) {
        if (request.primarySecret() == null) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.MISSING_CREDENTIAL,
                    "API_KEY_MISSING");
        }
        final byte[] presented = request.primarySecret().copyBytes();
        try {
            if (presented.length > AuthenticationInputLimits.MAX_PRESENTED_API_KEY_BYTES) {
                return ProviderAuthenticationResult.failure(
                        AuthenticationFailureReason.INVALID_CREDENTIAL,
                        "API_KEY_INVALID");
            }
            final String credentialId = parseCredentialId(presented);
            if (credentialId == null) {
                return ProviderAuthenticationResult.failure(
                        AuthenticationFailureReason.INVALID_CREDENTIAL,
                        "API_KEY_INVALID");
            }
            final ApiKeyCredentialRecord credential = credential(snapshot, credentialId);
            if (credential == null) {
                return ProviderAuthenticationResult.failure(
                        AuthenticationFailureReason.INVALID_CREDENTIAL,
                        "API_KEY_INVALID");
            }
            final ProviderAuthenticationResult stateFailure = validateCredentialState(credential, context);
            if (stateFailure != null) {
                return stateFailure;
            }
            final KeyReference reference = context.secretReferenceResolver().reference(credential.verificationSecretRef());
            if (reference == null) {
                return ProviderAuthenticationResult.failure(
                        AuthenticationFailureReason.SECRET_UNAVAILABLE,
                        "API_KEY_SECRET_UNAVAILABLE");
            }
            try (KeyAvailability availability = secretResolutionService.resolve(
                    credential.verificationSecretRef(),
                    reference,
                    KeyVerificationRecord.none())) {
                if (availability.status() != KeyAvailabilityStatus.AVAILABLE) {
                    return ProviderAuthenticationResult.failure(
                            availability.status() == KeyAvailabilityStatus.INCORRECT
                                    ? AuthenticationFailureReason.SECRET_INCORRECT
                                    : AuthenticationFailureReason.SECRET_UNAVAILABLE,
                            "API_KEY_SECRET_UNAVAILABLE");
                }
                final byte[] salt = AuthenticationCrypto.decodeLowerHex(credential.salt());
                final byte[] actual = AuthenticationCrypto.computeApiKeyVerifier(
                        availability.secret(),
                        credential.credentialId(),
                        salt,
                        presented);
                final byte[] expected = AuthenticationCrypto.decodeLowerHex(
                        credential.verifierValue().substring("sha256:".length()));
                try {
                    if (!MessageDigest.isEqual(expected, actual)) {
                        return ProviderAuthenticationResult.failure(
                                AuthenticationFailureReason.INVALID_CREDENTIAL,
                                "API_KEY_INVALID");
                    }
                    return ProviderAuthenticationResult.success(credential.subjectId(), parseInstant(credential.notAfter()));
                } finally {
                    Arrays.fill(salt, (byte) 0);
                    Arrays.fill(actual, (byte) 0);
                    Arrays.fill(expected, (byte) 0);
                }
            }
        } finally {
            Arrays.fill(presented, (byte) 0);
        }
    }

    private static ProviderAuthenticationResult validateCredentialState(
            final ApiKeyCredentialRecord credential,
            final AuthenticationRuntimeContext context) {
        if (!credential.enabled()) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.CREDENTIAL_DISABLED,
                    "API_KEY_DISABLED");
        }
        final Instant now = Instant.now(context.clock());
        if (credential.notBefore() != null && now.isBefore(Instant.parse(credential.notBefore()))) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.CREDENTIAL_NOT_ACTIVE,
                    "API_KEY_NOT_ACTIVE");
        }
        if (credential.notAfter() != null && !now.isBefore(Instant.parse(credential.notAfter()))) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.CREDENTIAL_EXPIRED,
                    "API_KEY_EXPIRED");
        }
        return null;
    }

    private static Instant parseInstant(final String value) {
        return value == null ? null : Instant.parse(value);
    }

    private static ApiKeyCredentialRecord credential(
            final IdentityRepositorySnapshot snapshot,
            final String credentialId) {
        for (final ApiKeyCredentialRecord credential : snapshot.apiKeyCredentials()) {
            if (credential.credentialId().equals(credentialId)) {
                return credential;
            }
        }
        return null;
    }

    private static String parseCredentialId(final byte[] presented) {
        int separator = -1;
        for (int index = 0; index < presented.length; index++) {
            if (presented[index] == '.') {
                separator = index;
                break;
            }
        }
        if (separator <= 0 || separator == presented.length - 1 || separator > 64) {
            return null;
        }
        final byte[] idBytes = Arrays.copyOf(presented, separator);
        try {
            return IdentityValidation.validateMachineId(new String(idBytes, java.nio.charset.StandardCharsets.UTF_8),
                    "credentialId");
        } finally {
            Arrays.fill(idBytes, (byte) 0);
        }
    }
}

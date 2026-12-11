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

import java.time.Instant;
import java.util.Arrays;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.secrets.KeyAvailability;
import org.egothor.server.internal.secrets.KeyAvailabilityStatus;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyVerificationRecord;
import org.egothor.server.internal.secrets.SecretResolutionService;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Authenticates local username, password, and TOTP MFA credentials.
 */
final class LocalPasswordMfaAuthenticationProvider implements AuthenticationProvider {

    private final AuthenticationProviderDescriptor descriptor;
    private final SecretResolutionService secretResolutionService;

    LocalPasswordMfaAuthenticationProvider(
            final String providerId,
            final SecretResolutionService secretResolutionService) {
        final String descriptorFingerprint = AuthenticationProviderDescriptor.fingerprint(
                "local-credential-mfa",
                "org.egothor.server.auth.local-credential-mfa",
                "1",
                "local-credential-mfa-v1",
                true,
                false);
        this.descriptor = new AuthenticationProviderDescriptor(
                providerId,
                "local-credential-mfa",
                "org.egothor.server.auth.local-credential-mfa",
                "1",
                "local-credential-mfa-v1",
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
        return AuthenticationMethod.LOCAL_PASSWORD_MFA;
    }

    @Override
    public ProviderAuthenticationResult authenticate(
            final AuthenticationRequest request,
            final IdentityRepositorySnapshot snapshot,
            final AuthenticationRuntimeContext context) {
        if (request.username() == null || request.primarySecret() == null) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.MISSING_CREDENTIAL,
                    "LOCAL_CREDENTIAL_MISSING");
        }
        if (context.runtimeMode() == EgothorServerRuntimeMode.PRODUCTION && request.mfaSecret() == null) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.MISSING_CREDENTIAL,
                    "LOCAL_MFA_REQUIRED");
        }
        if (secretExceeds(request.primarySecret(), AuthenticationInputLimits.MAX_PRESENTED_PASSWORD_BYTES)) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.INVALID_CREDENTIAL,
                    "LOCAL_CREDENTIAL_INVALID");
        }
        if (request.mfaSecret() != null
                && secretExceeds(request.mfaSecret(), AuthenticationInputLimits.MAX_PRESENTED_MFA_CODE_BYTES)) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.INVALID_CREDENTIAL,
                    "LOCAL_CREDENTIAL_INVALID");
        }
        final LocalPasswordCredentialRecord credential = credential(snapshot, request.providerId(), request.username());
        if (credential == null) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.INVALID_CREDENTIAL,
                    "LOCAL_CREDENTIAL_INVALID");
        }
        final ProviderAuthenticationResult stateFailure = validateCredentialState(credential, context);
        if (stateFailure != null) {
            return stateFailure;
        }
        final byte[] passwordSalt = AuthenticationCrypto.decodeLowerHex(credential.passwordSalt());
        try {
            if (!AuthenticationCrypto.verifyPassword(
                    request.primarySecret(),
                    credential.passwordVerifier(),
                    passwordSalt,
                    credential.passwordIterations())) {
                return ProviderAuthenticationResult.failure(
                        AuthenticationFailureReason.INVALID_CREDENTIAL,
                        "LOCAL_CREDENTIAL_INVALID");
            }
        } finally {
            Arrays.fill(passwordSalt, (byte) 0);
        }
        if (request.mfaSecret() == null) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.MISSING_CREDENTIAL,
                    "LOCAL_MFA_REQUIRED");
        }
        final KeyReference reference = context.secretReferenceResolver().reference(
                credential.mfaSecretRef(),
                credential.mfaSecretSource());
        if (reference == null) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.SECRET_UNAVAILABLE,
                    "LOCAL_MFA_SECRET_UNAVAILABLE");
        }
        try (KeyAvailability availability = secretResolutionService.resolve(
                credential.mfaSecretRef(),
                reference,
                KeyVerificationRecord.none())) {
            if (availability.status() != KeyAvailabilityStatus.AVAILABLE) {
                return ProviderAuthenticationResult.failure(
                        AuthenticationFailureReason.SECRET_UNAVAILABLE,
                        "LOCAL_MFA_SECRET_UNAVAILABLE");
            }
            final byte[] mfaSeed = availability.secret().copyBytes();
            try {
                if (!AuthenticationCrypto.verifyTotp(
                        request.mfaSecret(),
                        mfaSeed,
                        credential.mfaAlgorithm(),
                        credential.mfaDigits(),
                        credential.mfaTimeStepSeconds(),
                        credential.mfaAllowedSkewSteps(),
                        context.clock())) {
                    return ProviderAuthenticationResult.failure(
                            AuthenticationFailureReason.INVALID_CREDENTIAL,
                            "LOCAL_CREDENTIAL_INVALID");
                }
                return ProviderAuthenticationResult.success(credential.subjectId(), parseInstant(credential.notAfter()));
            } finally {
                Arrays.fill(mfaSeed, (byte) 0);
            }
        }
    }

    private static ProviderAuthenticationResult validateCredentialState(
            final LocalPasswordCredentialRecord credential,
            final AuthenticationRuntimeContext context) {
        if (!credential.enabled()) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.CREDENTIAL_DISABLED,
                    "LOCAL_CREDENTIAL_DISABLED");
        }
        if (LocalPasswordCredentialRecord.MFA_STATE_PENDING_REBIND.equals(credential.mfaRecoveryState())) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.CREDENTIAL_DISABLED,
                    "LOCAL_MFA_REBIND_REQUIRED");
        }
        final Instant now = Instant.now(context.clock());
        if (credential.notBefore() != null && now.isBefore(Instant.parse(credential.notBefore()))) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.CREDENTIAL_NOT_ACTIVE,
                    "LOCAL_CREDENTIAL_NOT_ACTIVE");
        }
        if (credential.notAfter() != null && !now.isBefore(Instant.parse(credential.notAfter()))) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.CREDENTIAL_EXPIRED,
                    "LOCAL_CREDENTIAL_EXPIRED");
        }
        return null;
    }

    private static Instant parseInstant(final String value) {
        return value == null ? null : Instant.parse(value);
    }

    private static boolean secretExceeds(
            final WipeableSecret secret,
            final int maximumBytes) {
        final byte[] copy = secret.copyBytes();
        try {
            return copy.length > maximumBytes;
        } finally {
            Arrays.fill(copy, (byte) 0);
        }
    }

    private static LocalPasswordCredentialRecord credential(
            final IdentityRepositorySnapshot snapshot,
            final String providerId,
            final String username) {
        for (final LocalPasswordCredentialRecord credential : snapshot.localPasswordCredentials()) {
            if (credential.providerId().equals(providerId)
                    && credential.username().equals(username)) {
                return credential;
            }
        }
        return null;
    }
}

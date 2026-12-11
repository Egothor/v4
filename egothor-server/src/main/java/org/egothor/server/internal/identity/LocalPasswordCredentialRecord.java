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

/**
 * Stored local username, password verifier, and MFA metadata.
 *
 * <p>The record stores only verifier metadata and secret-reference identifiers. It never stores a
 * plaintext password, plaintext MFA seed, or one-time MFA code.</p>
 */
record LocalPasswordCredentialRecord(
        String credentialId,
        String providerId,
        String username,
        String subjectId,
        boolean enabled,
        String notBefore,
        String notAfter,
        String passwordAlgorithm,
        int passwordVersion,
        int passwordIterations,
        String passwordSalt,
        String passwordVerifier,
        String mfaKind,
        String mfaSecretRef,
        String mfaSecretSource,
        String mfaRecoveryState,
        String mfaAlgorithm,
        int mfaDigits,
        int mfaTimeStepSeconds,
        int mfaAllowedSkewSteps) {

    private static final int MIN_PBKDF2_ITERATIONS = 210_000;
    static final String MFA_STATE_ACTIVE = "ACTIVE";
    static final String MFA_STATE_PENDING_REBIND = "PENDING_REBIND";

    LocalPasswordCredentialRecord(
            final String credentialId,
            final String providerId,
            final String username,
            final String subjectId,
            final boolean enabled,
            final String notBefore,
            final String notAfter,
            final String passwordAlgorithm,
            final int passwordVersion,
            final int passwordIterations,
            final String passwordSalt,
            final String passwordVerifier,
            final String mfaKind,
            final String mfaSecretRef,
            final String mfaAlgorithm,
            final int mfaDigits,
            final int mfaTimeStepSeconds,
            final int mfaAllowedSkewSteps) {
        this(
                credentialId,
                providerId,
                username,
                subjectId,
                enabled,
                notBefore,
                notAfter,
                passwordAlgorithm,
                passwordVersion,
                passwordIterations,
                passwordSalt,
                passwordVerifier,
                mfaKind,
                mfaSecretRef,
                null,
                MFA_STATE_ACTIVE,
                mfaAlgorithm,
                mfaDigits,
                mfaTimeStepSeconds,
                mfaAllowedSkewSteps);
    }

    LocalPasswordCredentialRecord {
        credentialId = IdentityValidation.validateMachineId(credentialId, "credentialId");
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        username = IdentityValidation.validateLocalUsername(username);
        subjectId = IdentityValidation.validateSubjectId(subjectId);
        notBefore = IdentityValidation.validateOptionalInstant(notBefore, "notBefore");
        notAfter = IdentityValidation.validateOptionalInstant(notAfter, "notAfter");
        if (notBefore != null && notAfter != null && Instant.parse(notBefore).isAfter(Instant.parse(notAfter))) {
            throw new IdentityRepositoryFormatException("Local credential validity window is inverted.");
        }
        passwordAlgorithm = IdentityValidation.validatePasswordAlgorithm(passwordAlgorithm);
        if (passwordVersion != AuthenticationCrypto.PASSWORD_VERSION) {
            throw new IdentityRepositoryFormatException("passwordVersion contains an unsupported value.");
        }
        passwordIterations = validatePasswordIterations(passwordIterations);
        passwordSalt = IdentityValidation.validateLowerHex(passwordSalt, "passwordSalt", 32, 256);
        passwordVerifier = IdentityValidation.validateSha256Fingerprint(passwordVerifier, "passwordVerifier");
        mfaKind = IdentityValidation.validateMfaKind(mfaKind);
        mfaSecretRef = IdentityValidation.validateMfaSecretRef(mfaSecretRef);
        mfaSecretSource = IdentityValidation.validateOptionalMfaSecretSource(mfaSecretSource);
        mfaRecoveryState = IdentityValidation.validateMfaRecoveryState(mfaRecoveryState);
        mfaAlgorithm = IdentityValidation.validateTotpAlgorithm(mfaAlgorithm);
        mfaDigits = validateMfaDigits(mfaDigits);
        mfaTimeStepSeconds = validateTimeStep(mfaTimeStepSeconds);
        mfaAllowedSkewSteps = validateSkew(mfaAllowedSkewSteps);
    }

    static int minimumPbkdf2Iterations() {
        return MIN_PBKDF2_ITERATIONS;
    }

    LocalPasswordCredentialRecord withEnabled(final boolean nextEnabled) {
        return new LocalPasswordCredentialRecord(
                credentialId,
                providerId,
                username,
                subjectId,
                nextEnabled,
                notBefore,
                notAfter,
                passwordAlgorithm,
                passwordVersion,
                passwordIterations,
                passwordSalt,
                passwordVerifier,
                mfaKind,
                mfaSecretRef,
                mfaSecretSource,
                mfaRecoveryState,
                mfaAlgorithm,
                mfaDigits,
                mfaTimeStepSeconds,
                mfaAllowedSkewSteps);
    }

    LocalPasswordCredentialRecord withPasswordVerifier(
            final String nextSalt,
            final String nextVerifier,
            final int nextIterations) {
        return new LocalPasswordCredentialRecord(
                credentialId,
                providerId,
                username,
                subjectId,
                enabled,
                notBefore,
                notAfter,
                passwordAlgorithm,
                passwordVersion,
                nextIterations,
                nextSalt,
                nextVerifier,
                mfaKind,
                mfaSecretRef,
                mfaSecretSource,
                mfaRecoveryState,
                mfaAlgorithm,
                mfaDigits,
                mfaTimeStepSeconds,
                mfaAllowedSkewSteps);
    }

    LocalPasswordCredentialRecord withPendingMfaRebind() {
        return withMfa(mfaSecretRef, mfaSecretSource, MFA_STATE_PENDING_REBIND);
    }

    LocalPasswordCredentialRecord withActiveMfa(
            final String nextMfaSecretRef,
            final String nextMfaSecretSource) {
        return withMfa(nextMfaSecretRef, nextMfaSecretSource, MFA_STATE_ACTIVE);
    }

    private LocalPasswordCredentialRecord withMfa(
            final String nextMfaSecretRef,
            final String nextMfaSecretSource,
            final String nextMfaRecoveryState) {
        return new LocalPasswordCredentialRecord(
                credentialId,
                providerId,
                username,
                subjectId,
                enabled,
                notBefore,
                notAfter,
                passwordAlgorithm,
                passwordVersion,
                passwordIterations,
                passwordSalt,
                passwordVerifier,
                mfaKind,
                nextMfaSecretRef,
                nextMfaSecretSource,
                nextMfaRecoveryState,
                mfaAlgorithm,
                mfaDigits,
                mfaTimeStepSeconds,
                mfaAllowedSkewSteps);
    }

    private static int validatePasswordIterations(final int value) {
        if (value < MIN_PBKDF2_ITERATIONS || value > 2_000_000) {
            throw new IdentityRepositoryFormatException("passwordIterations is outside the supported range.");
        }
        return value;
    }

    private static int validateMfaDigits(final int value) {
        if (value < 6 || value > 8) {
            throw new IdentityRepositoryFormatException("mfaDigits must be in the range 6..8.");
        }
        return value;
    }

    private static int validateTimeStep(final int value) {
        if (value < 15 || value > 120) {
            throw new IdentityRepositoryFormatException("mfaTimeStepSeconds must be in the range 15..120.");
        }
        return value;
    }

    private static int validateSkew(final int value) {
        if (value < 0 || value > 2) {
            throw new IdentityRepositoryFormatException("mfaAllowedSkewSteps must be in the range 0..2.");
        }
        return value;
    }

    @Override
    public String toString() {
        return "LocalPasswordCredentialRecord[credentialId=" + credentialId
                + ",providerId=" + providerId
                + ",subjectId=" + subjectId
                + ",enabled=" + enabled
                + ",username=<redacted>"
                + ",passwordAlgorithm=" + passwordAlgorithm
                + ",passwordVersion=" + passwordVersion
                + ",mfaKind=" + mfaKind
                + ",mfaRecoveryState=" + mfaRecoveryState
                + ",mfaSecretRef=<redacted>"
                + ",passwordSalt=<redacted>"
                + ",passwordVerifier=<redacted>]";
    }
}

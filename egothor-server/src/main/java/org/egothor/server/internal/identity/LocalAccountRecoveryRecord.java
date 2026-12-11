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
 * Durable verifier-only local-account recovery state.
 *
 * <p>The record stores no plaintext recovery secret, password, TOTP secret, or provisioning URI.
 * Password and TOTP recovery transactions are independent so password reset and TOTP rebind can be
 * completed without converting recovery into an ordinary authenticated session.</p>
 */
record LocalAccountRecoveryRecord(
        String recoveryId,
        String subjectId,
        String credentialId,
        boolean enabled,
        String issuedAt,
        String expiresAt,
        String recoverySalt,
        String recoveryVerifier,
        boolean recoverySecretConsumed,
        String passwordTransactionSalt,
        String passwordTransactionVerifier,
        boolean passwordTransactionConsumed,
        String totpTransactionSalt,
        String totpTransactionVerifier,
        boolean totpTransactionConsumed,
        boolean totpRebindRequired,
        String invalidatedAt,
        String completedAt) {

    LocalAccountRecoveryRecord {
        recoveryId = IdentityValidation.validateMachineId(recoveryId, "recoveryId");
        if (!recoveryId.startsWith("recovery-")) {
            throw new IdentityRepositoryFormatException("recoveryId must use the recovery purpose prefix.");
        }
        subjectId = IdentityValidation.validateSubjectId(subjectId);
        credentialId = IdentityValidation.validateMachineId(credentialId, "credentialId");
        issuedAt = IdentityValidation.validateRequiredInstant(issuedAt, "issuedAt");
        expiresAt = IdentityValidation.validateRequiredInstant(expiresAt, "expiresAt");
        IdentityValidation.validateInstantNotBefore(issuedAt, expiresAt, "issuedAt", "expiresAt");
        recoverySalt = IdentityValidation.validateLowerHex(recoverySalt, "recoverySalt", 32, 128);
        recoveryVerifier = IdentityValidation.validateSha256Fingerprint(recoveryVerifier, "recoveryVerifier");
        passwordTransactionSalt = validateOptionalHex(passwordTransactionSalt, "passwordTransactionSalt");
        passwordTransactionVerifier = IdentityValidation.validateOptionalSha256Fingerprint(
                passwordTransactionVerifier,
                "passwordTransactionVerifier");
        totpTransactionSalt = validateOptionalHex(totpTransactionSalt, "totpTransactionSalt");
        totpTransactionVerifier = IdentityValidation.validateOptionalSha256Fingerprint(
                totpTransactionVerifier,
                "totpTransactionVerifier");
        invalidatedAt = IdentityValidation.validateOptionalInstant(invalidatedAt, "invalidatedAt");
        completedAt = IdentityValidation.validateOptionalInstant(completedAt, "completedAt");
        if (enabled && invalidatedAt != null) {
            throw new IdentityRepositoryFormatException("Enabled recovery must not carry invalidatedAt.");
        }
        if (passwordTransactionSalt == null != (passwordTransactionVerifier == null)) {
            throw new IdentityRepositoryFormatException("Password recovery transaction verifier is incomplete.");
        }
        if (totpTransactionSalt == null != (totpTransactionVerifier == null)) {
            throw new IdentityRepositoryFormatException("TOTP recovery transaction verifier is incomplete.");
        }
    }

    LocalAccountRecoveryRecord withConfirmation(
            final String nextPasswordSalt,
            final String nextPasswordVerifier,
            final String nextTotpSalt,
            final String nextTotpVerifier) {
        return new LocalAccountRecoveryRecord(
                recoveryId,
                subjectId,
                credentialId,
                enabled,
                issuedAt,
                expiresAt,
                recoverySalt,
                recoveryVerifier,
                true,
                nextPasswordSalt,
                nextPasswordVerifier,
                false,
                nextTotpSalt,
                nextTotpVerifier,
                false,
                totpRebindRequired,
                invalidatedAt,
                completedAt);
    }

    LocalAccountRecoveryRecord withPasswordConsumed(final String now) {
        return new LocalAccountRecoveryRecord(
                recoveryId,
                subjectId,
                credentialId,
                enabled && (totpRebindRequired && !totpTransactionConsumed),
                issuedAt,
                expiresAt,
                recoverySalt,
                recoveryVerifier,
                true,
                passwordTransactionSalt,
                passwordTransactionVerifier,
                true,
                totpTransactionSalt,
                totpTransactionVerifier,
                totpTransactionConsumed,
                totpRebindRequired,
                invalidatedAt,
                totpRebindRequired && !totpTransactionConsumed ? null : now);
    }

    LocalAccountRecoveryRecord withTotpConsumed(final String now) {
        return new LocalAccountRecoveryRecord(
                recoveryId,
                subjectId,
                credentialId,
                false,
                issuedAt,
                expiresAt,
                recoverySalt,
                recoveryVerifier,
                true,
                passwordTransactionSalt,
                passwordTransactionVerifier,
                passwordTransactionConsumed,
                totpTransactionSalt,
                totpTransactionVerifier,
                true,
                false,
                invalidatedAt,
                now);
    }

    LocalAccountRecoveryRecord withInvalidated(final String now) {
        return new LocalAccountRecoveryRecord(
                recoveryId,
                subjectId,
                credentialId,
                false,
                issuedAt,
                expiresAt,
                recoverySalt,
                recoveryVerifier,
                recoverySecretConsumed,
                passwordTransactionSalt,
                passwordTransactionVerifier,
                passwordTransactionConsumed,
                totpTransactionSalt,
                totpTransactionVerifier,
                totpTransactionConsumed,
                totpRebindRequired,
                now,
                completedAt);
    }

    boolean expired(final Instant now) {
        return !now.isBefore(Instant.parse(expiresAt));
    }

    private static String validateOptionalHex(final String value, final String fieldName) {
        if (value == null) {
            return null;
        }
        return IdentityValidation.validateLowerHex(value, fieldName, 32, 128);
    }
}

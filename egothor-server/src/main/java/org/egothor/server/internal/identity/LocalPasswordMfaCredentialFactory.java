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

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Creates local password/MFA verifier records from caller-owned sensitive inputs.
 */
final class LocalPasswordMfaCredentialFactory {

    private final SecureRandom secureRandom;

    LocalPasswordMfaCredentialFactory(final SecureRandom secureRandom) {
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
    }

    LocalPasswordCredentialRecord create(
            final String providerId,
            final String username,
            final String subjectId,
            final WipeableSecret password,
            final String mfaSecretRef,
            final String mfaAlgorithm,
            final int mfaDigits,
            final int mfaTimeStepSeconds,
            final int mfaAllowedSkewSteps,
            final Instant notBefore,
            final Instant notAfter) {
        final String credentialId = "local-credential-" + UUID.randomUUID();
        final byte[] salt = AuthenticationCrypto.randomBytes(secureRandom, 32);
        try (WipeableSecret ownedPassword = password) {
            if (passwordExceedsLimit(ownedPassword)) {
                throw new IdentityRepositoryFormatException("Local password exceeds the maximum supported length.");
            }
            final String verifier = AuthenticationCrypto.computePasswordVerifier(
                    ownedPassword,
                    salt,
                    LocalPasswordCredentialRecord.minimumPbkdf2Iterations());
            return new LocalPasswordCredentialRecord(
                    credentialId,
                    providerId,
                    username,
                    subjectId,
                    true,
                    notBefore == null ? null : notBefore.toString(),
                    notAfter == null ? null : notAfter.toString(),
                    AuthenticationCrypto.PASSWORD_ALGORITHM,
                    AuthenticationCrypto.PASSWORD_VERSION,
                    LocalPasswordCredentialRecord.minimumPbkdf2Iterations(),
                    AuthenticationCrypto.lowerHex(salt),
                    verifier,
                    AuthenticationCrypto.MFA_KIND_TOTP,
                    mfaSecretRef,
                    mfaAlgorithm,
                    mfaDigits,
                    mfaTimeStepSeconds,
                    mfaAllowedSkewSteps);
        } finally {
            Arrays.fill(salt, (byte) 0);
        }
    }

    static boolean passwordExceedsLimit(final WipeableSecret password) {
        final byte[] copy = password.copyBytes();
        try {
            return copy.length > AuthenticationInputLimits.MAX_PRESENTED_PASSWORD_BYTES;
        } finally {
            Arrays.fill(copy, (byte) 0);
        }
    }
}

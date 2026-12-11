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
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Cryptographic helper for local-account recovery verifiers and one-time recovery secrets.
 */
final class LocalAccountRecoveryCrypto {

    static final String RECOVERY_VERIFIER_ALGORITHM = "PBKDF2WithHmacSHA256_RECOVERY_V1";
    static final int RECOVERY_VERIFIER_VERSION = 1;

    private static final String RECOVERY_DOMAIN = "egothor-server-local-account-recovery-v1";
    private static final int RECOVERY_RANDOM_BYTES = 32;
    private static final int RECOVERY_SALT_BYTES = 32;
    private static final int RECOVERY_ITERATIONS = 210_000;
    private static final String DUMMY_SALT_HEX = "0".repeat(64);
    private static final String DUMMY_SECRET = "egothor-dummy-recovery-secret";
    private static final String DUMMY_RECOVERY_SECRET_VERIFIER = dummyVerifier("recovery-secret");
    private static final String DUMMY_PASSWORD_TRANSACTION_VERIFIER = dummyVerifier("password-transaction");
    private static final String DUMMY_TOTP_TRANSACTION_VERIFIER = dummyVerifier("totp-transaction");

    private LocalAccountRecoveryCrypto() {
        throw new AssertionError("No instances of LocalAccountRecoveryCrypto are allowed.");
    }

    static IssuedSecret issueSecret(final SecureRandom secureRandom, final String purpose) {
        final byte[] secretBytes = AuthenticationCrypto.randomBytes(secureRandom, RECOVERY_RANDOM_BYTES);
        final byte[] salt = AuthenticationCrypto.randomBytes(secureRandom, RECOVERY_SALT_BYTES);
        final String plaintext = new String(
                Base64.getUrlEncoder().withoutPadding().encode(secretBytes),
                StandardCharsets.US_ASCII);
        final byte[] plaintextBytes = plaintext.getBytes(StandardCharsets.UTF_8);
        try (WipeableSecret secret = WipeableSecret.copyOf(plaintextBytes)) {
            return new IssuedSecret(
                    plaintext,
                    AuthenticationCrypto.lowerHex(salt),
                    verifier(secret, salt, purpose));
        } finally {
            Arrays.fill(secretBytes, (byte) 0);
            Arrays.fill(plaintextBytes, (byte) 0);
            Arrays.fill(salt, (byte) 0);
        }
    }

    static boolean verify(
            final String presentedSecret,
            final String saltHex,
            final String expectedVerifier,
            final String purpose) {
        final byte[] presented = presentedSecret.getBytes(StandardCharsets.UTF_8);
        final byte[] salt = AuthenticationCrypto.decodeLowerHex(saltHex);
        try (WipeableSecret secret = WipeableSecret.copyOf(presented)) {
            final String actual = verifier(secret, salt, purpose);
            final byte[] expectedBytes = expectedVerifier.getBytes(StandardCharsets.UTF_8);
            final byte[] actualBytes = actual.getBytes(StandardCharsets.UTF_8);
            try {
                return MessageDigest.isEqual(expectedBytes, actualBytes);
            } finally {
                Arrays.fill(expectedBytes, (byte) 0);
                Arrays.fill(actualBytes, (byte) 0);
            }
        } finally {
            Arrays.fill(presented, (byte) 0);
            Arrays.fill(salt, (byte) 0);
        }
    }

    static void verifyDummy(final String purpose) {
        final String expectedVerifier = switch (purpose) {
            case "recovery-secret" -> DUMMY_RECOVERY_SECRET_VERIFIER;
            case "password-transaction" -> DUMMY_PASSWORD_TRANSACTION_VERIFIER;
            case "totp-transaction" -> DUMMY_TOTP_TRANSACTION_VERIFIER;
            default -> throw new IllegalArgumentException("Unsupported recovery verifier purpose.");
        };
        verify(DUMMY_SECRET, DUMMY_SALT_HEX, expectedVerifier, purpose);
    }

    private static String dummyVerifier(final String purpose) {
        final byte[] secretBytes = DUMMY_SECRET.getBytes(StandardCharsets.UTF_8);
        final byte[] salt = AuthenticationCrypto.decodeLowerHex(DUMMY_SALT_HEX);
        try (WipeableSecret secret = WipeableSecret.copyOf(secretBytes)) {
            return verifier(secret, salt, purpose);
        } finally {
            Arrays.fill(secretBytes, (byte) 0);
            Arrays.fill(salt, (byte) 0);
        }
    }

    private static String verifier(
            final WipeableSecret secret,
            final byte[] salt,
            final String purpose) {
        final byte[] domain = (RECOVERY_DOMAIN + '\n' + purpose).getBytes(StandardCharsets.UTF_8);
        final byte[] combinedSalt = new byte[domain.length + 1 + salt.length];
        try {
            System.arraycopy(domain, 0, combinedSalt, 0, domain.length);
            combinedSalt[domain.length] = 0;
            System.arraycopy(salt, 0, combinedSalt, domain.length + 1, salt.length);
            return AuthenticationCrypto.computePasswordVerifier(secret, combinedSalt, RECOVERY_ITERATIONS);
        } finally {
            Arrays.fill(domain, (byte) 0);
            Arrays.fill(combinedSalt, (byte) 0);
        }
    }

    record IssuedSecret(String plaintext, String saltHex, String verifier) {
    }
}

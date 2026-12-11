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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import org.egothor.server.internal.secrets.SecretProviderException;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * JDK-only cryptographic helpers for T6b credentials.
 */
final class AuthenticationCrypto {

    static final String API_KEY_VERIFIER_ALGORITHM = "HMAC_SHA256_FULL";
    static final int API_KEY_VERIFIER_VERSION = 1;
    static final String PASSWORD_ALGORITHM = "PBKDF2WithHmacSHA256";
    static final int PASSWORD_VERSION = 1;
    static final String MFA_KIND_TOTP = "TOTP";
    static final String API_KEY_DOMAIN = "egothor-server-api-key-verifier-v1";
    static final String PASSWORD_DOMAIN = "egothor-server-local-password-v1";

    private static final String HMAC_SHA_256 = "HmacSHA256";
    private static final int API_KEY_RANDOM_BYTES = 32;
    private static final int PASSWORD_BITS = 256;

    private AuthenticationCrypto() {
        throw new AssertionError("No instances of AuthenticationCrypto are allowed.");
    }

    static byte[] randomBytes(final SecureRandom random, final int length) {
        final byte[] value = new byte[length];
        random.nextBytes(value);
        return value;
    }

    static byte[] newApiKeyRandom(final SecureRandom random) {
        return randomBytes(random, API_KEY_RANDOM_BYTES);
    }

    static byte[] base64UrlBytes(final byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encode(value);
    }

    static String lowerHex(final byte[] value) {
        return HexFormat.of().formatHex(value);
    }

    static byte[] decodeLowerHex(final String value) {
        return HexFormat.of().parseHex(IdentityValidation.validateLowerHex(value, "hex", 2, 512));
    }

    static String sha256Fingerprint(final byte[] value) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return "sha256:" + HexFormat.of().formatHex(digest.digest(value));
        } catch (final GeneralSecurityException exception) {
            throw new SecretProviderException("SHA-256 message digest is unavailable.", exception);
        }
    }

    static byte[] computeApiKeyVerifier(
            final WipeableSecret verificationSecret,
            final String credentialId,
            final byte[] salt,
            final byte[] presentedApiKey) {
        final byte[] secretBytes = verificationSecret.copyBytes();
        try {
            final Mac mac = Mac.getInstance(HMAC_SHA_256);
            mac.init(new SecretKeySpec(secretBytes, HMAC_SHA_256));
            mac.update(API_KEY_DOMAIN.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0);
            mac.update(credentialId.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0);
            mac.update(salt);
            mac.update((byte) 0);
            mac.update(presentedApiKey);
            return mac.doFinal();
        } catch (final GeneralSecurityException exception) {
            throw new SecretProviderException("API-key verifier HMAC is unavailable.", exception);
        } finally {
            Arrays.fill(secretBytes, (byte) 0);
        }
    }

    static String computePasswordVerifier(
            final WipeableSecret password,
            final byte[] salt,
            final int iterations) {
        final byte[] passwordBytes = password.copyBytes();
        final char[] passwordChars = new char[passwordBytes.length];
        try {
            for (int index = 0; index < passwordBytes.length; index++) {
                passwordChars[index] = (char) (passwordBytes[index] & 0xff);
            }
            final byte[] derived = pbkdf2(passwordChars, salt, iterations);
            try {
                final byte[] material = new byte[PASSWORD_DOMAIN.length() + 1 + derived.length];
                try {
                    final byte[] domain = PASSWORD_DOMAIN.getBytes(StandardCharsets.UTF_8);
                    System.arraycopy(domain, 0, material, 0, domain.length);
                    material[domain.length] = 0;
                    System.arraycopy(derived, 0, material, domain.length + 1, derived.length);
                    return sha256Fingerprint(material);
                } finally {
                    Arrays.fill(material, (byte) 0);
                }
            } finally {
                Arrays.fill(derived, (byte) 0);
            }
        } finally {
            Arrays.fill(passwordBytes, (byte) 0);
            Arrays.fill(passwordChars, '\0');
        }
    }

    static boolean verifyPassword(
            final WipeableSecret password,
            final String expectedVerifier,
            final byte[] salt,
            final int iterations) {
        final String actual = computePasswordVerifier(password, salt, iterations);
        final byte[] expectedBytes = expectedVerifier.getBytes(StandardCharsets.UTF_8);
        final byte[] actualBytes = actual.getBytes(StandardCharsets.UTF_8);
        try {
            return MessageDigest.isEqual(expectedBytes, actualBytes);
        } finally {
            Arrays.fill(expectedBytes, (byte) 0);
            Arrays.fill(actualBytes, (byte) 0);
        }
    }

    static byte[] totpBytes(
            final byte[] secret,
            final String algorithm,
            final int digits,
            final int timeStepSeconds,
            final Instant instant) {
        final long counter = Math.floorDiv(instant.getEpochSecond(), timeStepSeconds);
        return hotpBytes(secret, algorithm, digits, counter);
    }

    static boolean verifyTotp(
            final WipeableSecret presentedCode,
            final byte[] secret,
            final String algorithm,
            final int digits,
            final int timeStepSeconds,
            final int allowedSkewSteps,
            final Clock clock) {
        final byte[] presentedBytes = presentedCode.copyBytes();
        try {
            final Instant now = Instant.now(clock);
            for (int skew = -allowedSkewSteps; skew <= allowedSkewSteps; skew++) {
                final Instant candidateTime = now.plusSeconds((long) skew * timeStepSeconds);
                final byte[] candidate = totpBytes(secret, algorithm, digits, timeStepSeconds, candidateTime);
                try {
                    if (MessageDigest.isEqual(candidate, presentedBytes)) {
                        return true;
                    }
                } finally {
                    Arrays.fill(candidate, (byte) 0);
                }
            }
            return false;
        } finally {
            Arrays.fill(presentedBytes, (byte) 0);
        }
    }

    private static byte[] pbkdf2(final char[] passwordChars, final byte[] salt, final int iterations) {
        try {
            final SecretKeyFactory factory = SecretKeyFactory.getInstance(PASSWORD_ALGORITHM);
            final KeySpec spec = new PBEKeySpec(passwordChars, salt, iterations, PASSWORD_BITS);
            return factory.generateSecret(spec).getEncoded();
        } catch (final GeneralSecurityException exception) {
            throw new SecretProviderException("PBKDF2 password verifier is unavailable.", exception);
        }
    }

    private static byte[] hotpBytes(final byte[] secret, final String algorithm, final int digits, final long counter) {
        try {
            final Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(secret, algorithm));
            final ByteBuffer counterBuffer = ByteBuffer.allocate(Long.BYTES).order(ByteOrder.BIG_ENDIAN);
            counterBuffer.putLong(counter);
            final byte[] hmac = mac.doFinal(counterBuffer.array());
            try {
                final int offset = hmac[hmac.length - 1] & 0x0f;
                final int binary = ((hmac[offset] & 0x7f) << 24)
                        | ((hmac[offset + 1] & 0xff) << 16)
                        | ((hmac[offset + 2] & 0xff) << 8)
                        | (hmac[offset + 3] & 0xff);
                int modulo = 1;
                for (int index = 0; index < digits; index++) {
                    modulo *= 10;
                }
                final int otp = binary % modulo;
                final byte[] code = new byte[digits];
                int remaining = otp;
                for (int index = digits - 1; index >= 0; index--) {
                    code[index] = (byte) ('0' + remaining % 10);
                    remaining /= 10;
                }
                return code;
            } finally {
                Arrays.fill(hmac, (byte) 0);
            }
        } catch (final GeneralSecurityException exception) {
            throw new SecretProviderException("TOTP HMAC is unavailable.", exception);
        }
    }
}

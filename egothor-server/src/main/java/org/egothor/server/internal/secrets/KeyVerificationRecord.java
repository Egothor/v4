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

package org.egothor.server.internal.secrets;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Internal key verification metadata.
 *
 * @param method verification method
 * @param value method-specific expected value, or {@code null} when absent
 */
public record KeyVerificationRecord(KeyVerificationMethod method, String value) {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String HMAC_PREFIX = "sha256:";
    private static final String DOMAIN = "egothor-server-key-verification-v1";

    /**
     * Creates verification metadata.
     *
     * @param method verification method
     * @param value method-specific expected value, or {@code null} when absent
     */
    public KeyVerificationRecord {
        method = Objects.requireNonNull(method, "method");
        if (value != null) {
            value = SecretValidation.requireBoundedText(value, "verification value", 256);
        }
        if (method == KeyVerificationMethod.HMAC_CONFIRMATION_TAG && value == null) {
            throw new SecretProviderException("HMAC confirmation tag verification requires an expected value.");
        }
        if (method == KeyVerificationMethod.NONE && value != null) {
            throw new SecretProviderException("NONE verification must not carry a verification value.");
        }
        if (method == KeyVerificationMethod.HMAC_CONFIRMATION_TAG) {
            value = validateHmacConfirmationTag(value);
        }
    }

    /**
     * Creates a record that performs no correctness verification.
     *
     * @return no-verification record
     */
    public static KeyVerificationRecord none() {
        return new KeyVerificationRecord(KeyVerificationMethod.NONE, null);
    }

    /**
     * Computes the full HMAC-SHA-256 confirmation tag expected by T5.
     *
     * @param keyReferenceId stable key-reference identifier
     * @param secret resolved secret
     * @return {@code sha256:} prefixed full HMAC tag
     */
    public static String hmacConfirmationTag(final String keyReferenceId, final WipeableSecret secret) {
        final byte[] tag = computeHmac(keyReferenceId, secret);
        try {
            return HMAC_PREFIX + HexFormat.of().formatHex(tag);
        } finally {
            Arrays.fill(tag, (byte) 0);
        }
    }

    /**
     * Validates the T5 HMAC confirmation-tag encoding.
     *
     * @param value expected confirmation tag value
     * @return validated value
     * @throws SecretProviderException if the value is not {@code sha256:} followed by 64 lower-case
     *         hexadecimal characters
     */
    public static String validateHmacConfirmationTag(final String value) {
        final String text = SecretValidation.requireBoundedText(value, "HMAC confirmation tag", 256);
        if (!text.startsWith(HMAC_PREFIX)) {
            throw new SecretProviderException("HMAC confirmation tag uses an unsupported encoding.");
        }
        final String hex = text.substring(HMAC_PREFIX.length());
        if (hex.length() != 64) {
            throw new SecretProviderException("HMAC confirmation tag must contain a full SHA-256 output.");
        }
        for (int index = 0; index < hex.length(); index++) {
            final char character = hex.charAt(index);
            if (!isLowerHex(character)) {
                throw new SecretProviderException("HMAC confirmation tag is malformed.");
            }
        }
        return text;
    }

    KeyAvailabilityStatus verify(final String keyReferenceId, final WipeableSecret secret) {
        return switch (method) {
            case NONE -> KeyAvailabilityStatus.AVAILABLE;
            case HMAC_CONFIRMATION_TAG -> verifyHmac(keyReferenceId, secret);
            case TEST_ONLY_STATIC, PROVIDER_ASSERTED_KEY_ID, ASYMMETRIC_PUBLIC_KEY_FINGERPRINT ->
                    KeyAvailabilityStatus.VERIFICATION_UNSUPPORTED;
        };
    }

    private KeyAvailabilityStatus verifyHmac(final String keyReferenceId, final WipeableSecret secret) {
        final byte[] expected = decodeExpectedHmac();
        final byte[] actual = computeHmac(keyReferenceId, secret);
        try {
            return MessageDigest.isEqual(expected, actual)
                    ? KeyAvailabilityStatus.AVAILABLE
                    : KeyAvailabilityStatus.INCORRECT;
        } finally {
            Arrays.fill(expected, (byte) 0);
            Arrays.fill(actual, (byte) 0);
        }
    }

    private byte[] decodeExpectedHmac() {
        return HexFormat.of().parseHex(validateHmacConfirmationTag(value).substring(HMAC_PREFIX.length()));
    }

    private static byte[] computeHmac(final String keyReferenceId, final WipeableSecret secret) {
        final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        final byte[] secretBytes = secret.copyBytes();
        try {
            final Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALGORITHM));
            mac.update(DOMAIN.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0);
            mac.update(id.getBytes(StandardCharsets.UTF_8));
            return mac.doFinal();
        } catch (final NoSuchAlgorithmException exception) {
            throw new SecretProviderException("HMAC-SHA-256 is unavailable.", exception);
        } catch (final InvalidKeyException exception) {
            throw new SecretProviderException("Resolved secret is not usable for HMAC verification.", exception);
        } finally {
            Arrays.fill(secretBytes, (byte) 0);
        }
    }

    private static boolean isLowerHex(final char character) {
        return character >= '0' && character <= '9' || character >= 'a' && character <= 'f';
    }

    @Override
    public String toString() {
        return "KeyVerificationRecord[method=" + method
                + ",value=" + (value == null ? "absent" : "<redacted>") + "]";
    }
}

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

package org.egothor.documentstore.internal.kappa;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable SHA-256 fingerprint used by Kappa content, version, catalog, and dedupe records.
 */
final class KappaSha256Fingerprint {

    static final int BYTE_LENGTH = 32;
    static final int HEX_LENGTH = BYTE_LENGTH * 2;
    private static final char[] LOWER_HEX = "0123456789abcdef".toCharArray();
    private static final String PREFIX = "sha256:";

    private final byte[] bytes;
    private final int hashCode;

    private KappaSha256Fingerprint(final byte[] bytes) {
        this.bytes = bytes.clone();
        this.hashCode = Arrays.hashCode(this.bytes);
    }

    static KappaSha256Fingerprint fromBytes(final byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length != BYTE_LENGTH) {
            throw new IllegalArgumentException("SHA-256 fingerprint must be exactly 32 bytes.");
        }
        return new KappaSha256Fingerprint(bytes);
    }

    static KappaSha256Fingerprint digest(final byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return new KappaSha256Fingerprint(digest.digest(bytes));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java platform.", exception);
        }
    }

    static KappaSha256Fingerprint digestUtf8(final String value) {
        Objects.requireNonNull(value, "value");
        return digest(value.getBytes(StandardCharsets.UTF_8));
    }

    static KappaSha256Fingerprint parse(final String value) {
        Objects.requireNonNull(value, "value");
        final String text = value.startsWith(PREFIX) ? value.substring(PREFIX.length()) : value;
        if (text.length() != HEX_LENGTH) {
            throw new IllegalArgumentException("SHA-256 fingerprint text must contain 64 hexadecimal characters.");
        }
        final byte[] parsed = new byte[BYTE_LENGTH];
        for (int index = 0; index < BYTE_LENGTH; index++) {
            final int high = parseLowerHex(text.charAt(index * 2));
            final int low = parseLowerHex(text.charAt(index * 2 + 1));
            parsed[index] = (byte) ((high << 4) | low);
        }
        return new KappaSha256Fingerprint(parsed);
    }

    byte[] bytes() {
        return bytes.clone();
    }

    String toHex() {
        final char[] chars = new char[HEX_LENGTH];
        for (int index = 0; index < bytes.length; index++) {
            final int value = bytes[index] & 0xff;
            chars[index * 2] = LOWER_HEX[value >>> 4];
            chars[index * 2 + 1] = LOWER_HEX[value & 0x0f];
        }
        return new String(chars);
    }

    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof KappaSha256Fingerprint fingerprint)) {
            return false;
        }
        return Arrays.equals(bytes, fingerprint.bytes);
    }

    @Override
    public int hashCode() {
        return hashCode;
    }

    @Override
    public String toString() {
        return PREFIX + toHex();
    }

    private static int parseLowerHex(final char character) {
        if (character >= '0' && character <= '9') {
            return character - '0';
        }
        if (character >= 'a' && character <= 'f') {
            return 10 + character - 'a';
        }
        throw new IllegalArgumentException(
                "SHA-256 fingerprint text must contain only lowercase hexadecimal characters.");
    }
}

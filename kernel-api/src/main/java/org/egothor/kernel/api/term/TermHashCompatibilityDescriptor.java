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

package org.egothor.kernel.api.term;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;

/**
 * Secret-free compatibility identity for a {@link TermHashFunction}.
 *
 * <p>This descriptor lets a persistent kernel record and later compare the compatibility identity
 * of the term hash function supplied by a trusted control plane. It is intentionally small and
 * product-agnostic: it does not describe regulated product profiles, field-level policy,
 * authorization, key providers, key references, or secret material. It also does not implement or
 * imply built-in HMAC or field-separated hashing.</p>
 *
 * <p>For {@link TermHashFunctionKind#EXTERNAL} functions, the caller must provide an
 * {@code externalContextFingerprint}. That value is a caller-owned, non-secret fingerprint of the
 * resolved function/context. The kernel can compare this fingerprint across create/open/query/ingest
 * compatibility checks, but it cannot prove that a dishonest caller did not reuse the same
 * fingerprint for different behavior. That responsibility remains with the trusted caller.</p>
 *
 * <p>The {@link #compatibilityFingerprint()} value is a lowercase SHA-256 hexadecimal digest over a
 * canonical UTF-8 encoding of this descriptor. It is suitable for existing persistent
 * compatibility metadata fields that store a single term-hash configuration fingerprint. The
 * digest does not include raw keys, full key references, KMS paths, provider callbacks, product
 * profile names, or authorization data.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param functionKind ownership boundary of the term hash function contract
 * @param functionId stable technical identifier for the function contract
 * @param functionVersion non-negative compatibility version of the function contract
 * @param configFingerprint non-secret fingerprint of function configuration visible to the kernel
 * @param externalContextFingerprint non-secret fingerprint of a caller-supplied external context,
 *        required for {@link TermHashFunctionKind#EXTERNAL} and absent for
 *        {@link TermHashFunctionKind#BUILT_IN}
 * @param outputBits number of bits produced by the term hash function; currently must be
 *        {@value #TERM_HASH_OUTPUT_BITS}
 */
public record TermHashCompatibilityDescriptor(
        TermHashFunctionKind functionKind,
        String functionId,
        int functionVersion,
        String configFingerprint,
        String externalContextFingerprint,
        int outputBits) {

    /**
     * Current fixed output size of {@link TermHash}.
     */
    public static final int TERM_HASH_OUTPUT_BITS = 128;

    private static final int MAX_TOKEN_UTF8_BYTES = 128;
    private static final String EMPTY_EXTERNAL_CONTEXT = "";
    private static final String FINGERPRINT_DOMAIN = "gdbs-term-hash-compatibility-v1";
    private static final char[] LOWER_HEX_DIGITS = "0123456789abcdef".toCharArray();

    /**
     * Creates a validated descriptor.
     *
     * @throws NullPointerException if {@code functionKind} or a required token is {@code null}
     * @throws IllegalArgumentException if a token is blank, contains unsupported characters, is too
     *         long, if an external descriptor lacks an external context fingerprint, if a built-in
     *         descriptor supplies one, if {@code functionVersion} is negative, or if
     *         {@code outputBits} is not {@value #TERM_HASH_OUTPUT_BITS}
     */
    public TermHashCompatibilityDescriptor {
        functionKind = Objects.requireNonNull(functionKind, "functionKind");
        functionId = validateToken("functionId", functionId);
        if (functionVersion < 0) {
            throw new IllegalArgumentException("functionVersion must be non-negative: " + functionVersion);
        }
        configFingerprint = validateToken("configFingerprint", configFingerprint);
        if (functionKind == TermHashFunctionKind.EXTERNAL) {
            externalContextFingerprint = validateToken(
                    "externalContextFingerprint",
                    externalContextFingerprint);
        } else {
            externalContextFingerprint = validateBuiltInExternalContext(externalContextFingerprint);
        }
        if (outputBits != TERM_HASH_OUTPUT_BITS) {
            throw new IllegalArgumentException("outputBits must be " + TERM_HASH_OUTPUT_BITS + ": " + outputBits);
        }
    }

    /**
     * Creates a built-in term hash compatibility descriptor.
     *
     * @param functionId stable technical identifier
     * @param functionVersion non-negative compatibility version
     * @param configFingerprint non-secret configuration fingerprint
     * @return validated built-in descriptor
     * @throws NullPointerException if a required token is {@code null}
     * @throws IllegalArgumentException if a token or version is invalid
     */
    public static TermHashCompatibilityDescriptor builtIn(
            final String functionId,
            final int functionVersion,
            final String configFingerprint) {
        return new TermHashCompatibilityDescriptor(
                TermHashFunctionKind.BUILT_IN,
                functionId,
                functionVersion,
                configFingerprint,
                EMPTY_EXTERNAL_CONTEXT,
                TERM_HASH_OUTPUT_BITS);
    }

    /**
     * Creates an external or injected term hash compatibility descriptor.
     *
     * @param functionId stable technical identifier
     * @param functionVersion non-negative compatibility version
     * @param configFingerprint non-secret configuration fingerprint
     * @param externalContextFingerprint non-secret resolved function/context fingerprint
     * @return validated external descriptor
     * @throws NullPointerException if a required token is {@code null}
     * @throws IllegalArgumentException if a token or version is invalid
     */
    public static TermHashCompatibilityDescriptor external(
            final String functionId,
            final int functionVersion,
            final String configFingerprint,
            final String externalContextFingerprint) {
        return new TermHashCompatibilityDescriptor(
                TermHashFunctionKind.EXTERNAL,
                functionId,
                functionVersion,
                configFingerprint,
                externalContextFingerprint,
                TERM_HASH_OUTPUT_BITS);
    }

    /**
     * Returns the canonical compatibility fingerprint for this descriptor.
     *
     * <p>The fingerprint is a lowercase SHA-256 hexadecimal digest over domain-separated,
     * length-prefixed UTF-8 fields. It is deterministic across JVM runs and suitable for
     * persistent compatibility metadata. The value identifies the declared compatibility contract;
     * it is not a cryptographic proof of implementation behavior.</p>
     *
     * @return stable lowercase hexadecimal compatibility fingerprint
     */
    public String compatibilityFingerprint() {
        final MessageDigest digest = newDigest();
        updateString(digest, this.functionKind.name());
        updateString(digest, this.functionId);
        updateString(digest, Integer.toString(this.functionVersion));
        updateString(digest, this.configFingerprint);
        updateString(digest, this.externalContextFingerprint);
        updateString(digest, Integer.toString(this.outputBits));
        return lowerHex(digest.digest());
    }

    private static String validateBuiltInExternalContext(final String value) {
        if (value == null) {
            return EMPTY_EXTERNAL_CONTEXT;
        }
        final String token = validateOptionalToken("externalContextFingerprint", value);
        if (!token.isEmpty()) {
            throw new IllegalArgumentException(
                    "externalContextFingerprint must be absent for built-in term hash functions.");
        }
        return EMPTY_EXTERNAL_CONTEXT;
    }

    private static String validateToken(final String name, final String value) {
        final String token = Objects.requireNonNull(value, name);
        if (token.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        return validateOptionalToken(name, token);
    }

    private static String validateOptionalToken(final String name, final String value) {
        final String token = Objects.requireNonNull(value, name);
        validateScalarToken(name, token);
        final int byteLength = token.getBytes(StandardCharsets.UTF_8).length;
        if (byteLength > MAX_TOKEN_UTF8_BYTES) {
            throw new IllegalArgumentException(name + " exceeds the supported UTF-8 byte length: " + byteLength);
        }
        return token;
    }

    private static void validateScalarToken(final String name, final String value) {
        int index = 0;
        while (index < value.length()) {
            final char current = value.charAt(index);
            if (Character.isHighSurrogate(current)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                    throw new IllegalArgumentException(name + " contains an invalid Unicode scalar value.");
                }
                throw new IllegalArgumentException(name + " contains an unsupported compatibility token character.");
            } else if (Character.isLowSurrogate(current)) {
                throw new IllegalArgumentException(name + " contains an invalid Unicode scalar value.");
            } else if (!isTokenCharacter(current)) {
                throw new IllegalArgumentException(name + " contains an unsupported compatibility token character.");
            } else {
                index++;
            }
        }
    }

    private static boolean isTokenCharacter(final char value) {
        return value == '.'
                || value == '_'
                || value == '-'
                || value == ':'
                || value >= '0' && value <= '9'
                || value >= 'A' && value <= 'Z'
                || value >= 'a' && value <= 'z';
    }

    private static MessageDigest newDigest() {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, FINGERPRINT_DOMAIN);
            return digest;
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is required by the Java platform.", exception);
        }
    }

    private static void updateString(final MessageDigest digest, final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update((byte) ((bytes.length >>> 24) & 0xff));
        digest.update((byte) ((bytes.length >>> 16) & 0xff));
        digest.update((byte) ((bytes.length >>> 8) & 0xff));
        digest.update((byte) (bytes.length & 0xff));
        digest.update(bytes);
    }

    private static String lowerHex(final byte[] bytes) {
        final char[] result = new char[bytes.length * 2];
        for (int index = 0; index < bytes.length; index++) {
            final int value = bytes[index] & 0xff;
            result[index * 2] = LOWER_HEX_DIGITS[value >>> 4];
            result[index * 2 + 1] = LOWER_HEX_DIGITS[value & 0x0f];
        }
        return new String(result);
    }
}

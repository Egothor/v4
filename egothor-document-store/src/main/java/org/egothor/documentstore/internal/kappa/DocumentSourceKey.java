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

import java.util.Arrays;
import java.util.Objects;

/**
 * Canonical internal representation of a user-facing document source key.
 *
 * <p>The first Kappa source-key policy is {@link DocumentSourceKeyCanonicalizationVersion#EXACT_UTF8_V1}.
 * It validates the caller-supplied text and then uses the exact UTF-8 bytes as canonical evidence.
 * The canonical evidence is bounded to 8,192 canonical UTF-8 bytes. The limit is measured after
 * UTF-8 encoding, not by Java {@code char} count.
 * It does not perform URL normalization, case folding, percent decoding, redirect resolution,
 * filesystem normalization, path absolutization, aliasing, network access, or environment-dependent
 * conversion.</p>
 */
final class DocumentSourceKey {

    static final int MAX_CANONICAL_UTF8_BYTES = 8_192;

    private static final String CANONICAL_UTF8_LIMIT_DESCRIPTION = "8,192 canonical UTF-8 bytes";

    private final DocumentSourceKeyKind kind;
    private final DocumentSourceKeyCanonicalizationVersion canonicalizationVersion;
    private final byte[] canonicalBytes;
    private final int hashCode;

    private DocumentSourceKey(
            final DocumentSourceKeyKind kind,
            final DocumentSourceKeyCanonicalizationVersion canonicalizationVersion,
            final byte[] canonicalBytes) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.canonicalizationVersion = Objects.requireNonNull(
                canonicalizationVersion,
                "canonicalizationVersion");
        this.canonicalBytes = validateCanonicalBytes(canonicalBytes);
        this.hashCode = Objects.hash(this.kind, this.canonicalizationVersion, Arrays.hashCode(this.canonicalBytes));
    }

    static DocumentSourceKey callerKey(final String sourceKey) {
        return new DocumentSourceKey(
                DocumentSourceKeyKind.CALLER_KEY,
                DocumentSourceKeyCanonicalizationVersion.EXACT_UTF8_V1,
                exactUtf8CanonicalBytes(sourceKey));
    }

    static DocumentSourceKey fromCanonicalBytes(
            final DocumentSourceKeyKind kind,
            final DocumentSourceKeyCanonicalizationVersion canonicalizationVersion,
            final byte[] canonicalBytes) {
        return new DocumentSourceKey(kind, canonicalizationVersion, canonicalBytes);
    }

    DocumentSourceKeyKind kind() {
        return kind;
    }

    DocumentSourceKeyCanonicalizationVersion canonicalizationVersion() {
        return canonicalizationVersion;
    }

    byte[] canonicalBytes() {
        return canonicalBytes.clone();
    }

    int canonicalByteLength() {
        return canonicalBytes.length;
    }

    boolean canonicalBytesEqual(final DocumentSourceKey other) {
        return kind == other.kind
                && canonicalizationVersion == other.canonicalizationVersion
                && Arrays.equals(canonicalBytes, other.canonicalBytes);
    }

    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DocumentSourceKey sourceKey)) {
            return false;
        }
        return kind == sourceKey.kind
                && canonicalizationVersion == sourceKey.canonicalizationVersion
                && Arrays.equals(canonicalBytes, sourceKey.canonicalBytes);
    }

    @Override
    public int hashCode() {
        return hashCode;
    }

    @Override
    public String toString() {
        return "DocumentSourceKey[kind=" + kind
                + ", canonicalizationVersion=" + canonicalizationVersion
                + ", canonicalByteLength=" + canonicalBytes.length
                + "]";
    }

    private static byte[] exactUtf8CanonicalBytes(final String sourceKey) {
        Objects.requireNonNull(sourceKey, "sourceKey");
        if (sourceKey.isBlank()) {
            throw new IllegalArgumentException("sourceKey must not be blank and must fit within "
                    + CANONICAL_UTF8_LIMIT_DESCRIPTION + ".");
        }
        final int length = validateAndMeasureCanonicalUtf8Length(sourceKey);
        final byte[] bytes = new byte[length];
        int byteIndex = 0;
        int charIndex = 0;
        while (charIndex < sourceKey.length()) {
            final char first = sourceKey.charAt(charIndex);
            final int codePoint;
            if (Character.isHighSurrogate(first)) {
                codePoint = Character.toCodePoint(first, sourceKey.charAt(charIndex + 1));
                charIndex += 2;
            } else {
                codePoint = first;
                charIndex++;
            }
            byteIndex = encodeUtf8CodePoint(bytes, byteIndex, codePoint);
        }
        return bytes;
    }

    private static byte[] validateCanonicalBytes(final byte[] canonicalBytes) {
        Objects.requireNonNull(canonicalBytes, "canonicalBytes");
        if (canonicalBytes.length <= 0 || canonicalBytes.length > MAX_CANONICAL_UTF8_BYTES) {
            throw new IllegalArgumentException("sourceKey canonical evidence length must be between 1 and "
                    + CANONICAL_UTF8_LIMIT_DESCRIPTION + ".");
        }
        validateCanonicalUtf8Evidence(canonicalBytes);
        return canonicalBytes.clone();
    }

    private static void validateCanonicalUtf8Evidence(final byte[] bytes) {
        int index = 0;
        while (index < bytes.length) {
            final int first = Byte.toUnsignedInt(bytes[index]);
            final int codePoint;
            final int sequenceLength;
            if (first <= 0x7f) {
                codePoint = first;
                sequenceLength = 1;
            } else if (first >= 0xc2 && first <= 0xdf) {
                ensureRemainingUtf8Bytes(bytes, index, 2);
                codePoint = ((first & 0x1f) << 6) | continuationByte(bytes, index + 1);
                sequenceLength = 2;
            } else if (first == 0xe0) {
                ensureRemainingUtf8Bytes(bytes, index, 3);
                final int second = boundedContinuationByte(bytes, index + 1, 0xa0, 0xbf);
                codePoint = ((first & 0x0f) << 12) | (second << 6) | continuationByte(bytes, index + 2);
                sequenceLength = 3;
            } else if (first >= 0xe1 && first <= 0xec) {
                ensureRemainingUtf8Bytes(bytes, index, 3);
                codePoint = ((first & 0x0f) << 12)
                        | (continuationByte(bytes, index + 1) << 6)
                        | continuationByte(bytes, index + 2);
                sequenceLength = 3;
            } else if (first == 0xed) {
                ensureRemainingUtf8Bytes(bytes, index, 3);
                final int second = boundedContinuationByte(bytes, index + 1, 0x80, 0x9f);
                codePoint = ((first & 0x0f) << 12) | (second << 6) | continuationByte(bytes, index + 2);
                sequenceLength = 3;
            } else if (first >= 0xee && first <= 0xef) {
                ensureRemainingUtf8Bytes(bytes, index, 3);
                codePoint = ((first & 0x0f) << 12)
                        | (continuationByte(bytes, index + 1) << 6)
                        | continuationByte(bytes, index + 2);
                sequenceLength = 3;
            } else if (first == 0xf0) {
                ensureRemainingUtf8Bytes(bytes, index, 4);
                final int second = boundedContinuationByte(bytes, index + 1, 0x90, 0xbf);
                codePoint = ((first & 0x07) << 18)
                        | (second << 12)
                        | (continuationByte(bytes, index + 2) << 6)
                        | continuationByte(bytes, index + 3);
                sequenceLength = 4;
            } else if (first >= 0xf1 && first <= 0xf3) {
                ensureRemainingUtf8Bytes(bytes, index, 4);
                codePoint = ((first & 0x07) << 18)
                        | (continuationByte(bytes, index + 1) << 12)
                        | (continuationByte(bytes, index + 2) << 6)
                        | continuationByte(bytes, index + 3);
                sequenceLength = 4;
            } else if (first == 0xf4) {
                ensureRemainingUtf8Bytes(bytes, index, 4);
                final int second = boundedContinuationByte(bytes, index + 1, 0x80, 0x8f);
                codePoint = ((first & 0x07) << 18)
                        | (second << 12)
                        | (continuationByte(bytes, index + 2) << 6)
                        | continuationByte(bytes, index + 3);
                sequenceLength = 4;
            } else {
                throw new IllegalArgumentException("sourceKey canonical evidence must be well-formed UTF-8.");
            }
            if (Character.isISOControl(codePoint)) {
                throw new IllegalArgumentException("sourceKey canonical evidence must not contain control characters.");
            }
            index += sequenceLength;
        }
    }

    private static void ensureRemainingUtf8Bytes(final byte[] bytes, final int index, final int sequenceLength) {
        if (index > bytes.length - sequenceLength) {
            throw new IllegalArgumentException("sourceKey canonical evidence must be well-formed UTF-8.");
        }
    }

    private static int continuationByte(final byte[] bytes, final int index) {
        return boundedContinuationByte(bytes, index, 0x80, 0xbf);
    }

    private static int boundedContinuationByte(
            final byte[] bytes,
            final int index,
            final int minimum,
            final int maximum) {
        final int current = Byte.toUnsignedInt(bytes[index]);
        if (current < minimum || current > maximum) {
            throw new IllegalArgumentException("sourceKey canonical evidence must be well-formed UTF-8.");
        }
        return current & 0x3f;
    }

    private static int validateAndMeasureCanonicalUtf8Length(final String sourceKey) {
        int length = 0;
        int charIndex = 0;
        while (charIndex < sourceKey.length()) {
            final char first = sourceKey.charAt(charIndex);
            final int codePoint;
            if (Character.isHighSurrogate(first)) {
                if (charIndex + 1 >= sourceKey.length()
                        || !Character.isLowSurrogate(sourceKey.charAt(charIndex + 1))) {
                    throw new IllegalArgumentException("sourceKey must be well-formed Unicode text.");
                }
                codePoint = Character.toCodePoint(first, sourceKey.charAt(charIndex + 1));
                charIndex += 2;
            } else if (Character.isLowSurrogate(first)) {
                throw new IllegalArgumentException("sourceKey must be well-formed Unicode text.");
            } else {
                codePoint = first;
                charIndex++;
            }
            if (Character.isISOControl(codePoint)) {
                throw new IllegalArgumentException("sourceKey must not contain control characters.");
            }
            length = Math.addExact(length, utf8LengthOfCodePoint(codePoint));
            if (length > MAX_CANONICAL_UTF8_BYTES) {
                throw new IllegalArgumentException("sourceKey exceeds the "
                        + CANONICAL_UTF8_LIMIT_DESCRIPTION + " limit.");
            }
        }
        if (length <= 0) {
            throw new IllegalArgumentException("sourceKey canonical UTF-8 length must be between 1 and "
                    + CANONICAL_UTF8_LIMIT_DESCRIPTION + ".");
        }
        return length;
    }

    private static int utf8LengthOfCodePoint(final int codePoint) {
        if (codePoint <= 0x7f) {
            return 1;
        }
        if (codePoint <= 0x7ff) {
            return 2;
        }
        if (codePoint <= 0xffff) {
            return 3;
        }
        return 4;
    }

    private static int encodeUtf8CodePoint(final byte[] bytes, final int index, final int codePoint) {
        if (codePoint <= 0x7f) {
            bytes[index] = (byte) codePoint;
            return index + 1;
        }
        if (codePoint <= 0x7ff) {
            bytes[index] = (byte) (0xc0 | (codePoint >>> 6));
            bytes[index + 1] = (byte) (0x80 | (codePoint & 0x3f));
            return index + 2;
        }
        if (codePoint <= 0xffff) {
            bytes[index] = (byte) (0xe0 | (codePoint >>> 12));
            bytes[index + 1] = (byte) (0x80 | ((codePoint >>> 6) & 0x3f));
            bytes[index + 2] = (byte) (0x80 | (codePoint & 0x3f));
            return index + 3;
        }
        bytes[index] = (byte) (0xf0 | (codePoint >>> 18));
        bytes[index + 1] = (byte) (0x80 | ((codePoint >>> 12) & 0x3f));
        bytes[index + 2] = (byte) (0x80 | ((codePoint >>> 6) & 0x3f));
        bytes[index + 3] = (byte) (0x80 | (codePoint & 0x3f));
        return index + 4;
    }
}

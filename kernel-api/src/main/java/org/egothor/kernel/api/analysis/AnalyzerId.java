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

package org.egothor.kernel.api.analysis;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;

/**
 * Full deterministic identity of an analyzer profile.
 *
 * <p>An analyzer id is the SHA-256 digest of the canonical analyzer descriptor encoding. The four
 * words are interpreted in big-endian digest order and are immutable value state. This identity is
 * suitable for use in the term-hash preimage:</p>
 *
 * <pre>{@code
 * termHash = hash128(fullAnalyzerId || canonicalNormalizedTermBytes)
 * }</pre>
 *
 * <p>The id is not a registry handle, local ordinal, display value, or process-local object
 * identity. Equal analyzer names are not sufficient for compatibility; callers must compare this
 * full value or a compatibility wrapper backed by this value. The byte encoding is exactly
 * 32 bytes, written as {@code highHigh}, {@code highLow}, {@code lowHigh}, and {@code lowLow} in
 * big-endian order.</p>
 *
 * <p>Instances are immutable and thread-safe. Methods that expose bytes either copy into
 * caller-owned storage or return a defensive copy. Hot paths that already hold an
 * {@code AnalyzerId} should use the primitive word accessors to avoid array allocation.</p>
 *
 * @param highHigh first 64 bits of the SHA-256 analyzer identity
 * @param highLow second 64 bits of the SHA-256 analyzer identity
 * @param lowHigh third 64 bits of the SHA-256 analyzer identity
 * @param lowLow fourth 64 bits of the SHA-256 analyzer identity
 */
public record AnalyzerId(long highHigh, long highLow, long lowHigh, long lowLow)
        implements Comparable<AnalyzerId> {

    /** Number of bytes in the canonical analyzer id encoding. */
    public static final int BYTE_LENGTH = 32;

    /**
     * Creates an analyzer id from four fixed-width identity words.
     *
     * @param highHigh first 64 bits of the SHA-256 analyzer identity
     * @param highLow second 64 bits of the SHA-256 analyzer identity
     * @param lowHigh third 64 bits of the SHA-256 analyzer identity
     * @param lowLow fourth 64 bits of the SHA-256 analyzer identity
     */
    public AnalyzerId {
        // Compact constructor intentionally present for public Javadoc.
    }

    /**
     * Creates an analyzer id from a canonical 32-byte digest.
     *
     * @param digest byte array containing exactly 32 SHA-256 digest bytes
     * @return analyzer id derived from the supplied digest value; the array is not retained
     * @throws NullPointerException if {@code digest} is {@code null}
     * @throws IllegalArgumentException if {@code digest} does not contain exactly 32 bytes
     */
    public static AnalyzerId fromDigest(final byte[] digest) {
        Objects.requireNonNull(digest, "digest");
        if (digest.length != BYTE_LENGTH) {
            throw new IllegalArgumentException("AnalyzerId digest must contain exactly "
                    + BYTE_LENGTH + " bytes: " + digest.length);
        }
        return new AnalyzerId(
                readLong(digest, 0),
                readLong(digest, Long.BYTES),
                readLong(digest, 2 * Long.BYTES),
                readLong(digest, 3 * Long.BYTES));
    }

    /**
     * Returns a defensive copy of the canonical analyzer id bytes.
     *
     * @return 32-byte analyzer id encoding in big-endian word order
     */
    public byte[] copyBytes() {
        final byte[] bytes = new byte[BYTE_LENGTH];
        copyTo(bytes, 0);
        return bytes;
    }

    /**
     * Copies the canonical analyzer id bytes into a caller-owned destination array.
     *
     * @param destination destination array that receives 32 bytes
     * @param offset first destination offset
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if the destination slice cannot hold 32 bytes
     */
    public void copyTo(final byte[] destination, final int offset) {
        Objects.requireNonNull(destination, "destination");
        Objects.checkFromIndexSize(offset, BYTE_LENGTH, destination.length);
        final ByteBuffer buffer = ByteBuffer.wrap(destination, offset, BYTE_LENGTH).order(ByteOrder.BIG_ENDIAN);
        buffer.putLong(highHigh);
        buffer.putLong(highLow);
        buffer.putLong(lowHigh);
        buffer.putLong(lowLow);
    }

    /**
     * Compares analyzer identities in deterministic unsigned byte order.
     *
     * @param other analyzer identity to compare with this value
     * @return a negative value, zero, or a positive value as this id is less than, equal to, or
     *         greater than {@code other}
     * @throws NullPointerException if {@code other} is {@code null}
     */
    @Override
    public int compareTo(final AnalyzerId other) {
        Objects.requireNonNull(other, "other");
        int comparison = Long.compareUnsigned(highHigh, other.highHigh);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Long.compareUnsigned(highLow, other.highLow);
        if (comparison != 0) {
            return comparison;
        }
        comparison = Long.compareUnsigned(lowHigh, other.lowHigh);
        if (comparison != 0) {
            return comparison;
        }
        return Long.compareUnsigned(lowLow, other.lowLow);
    }

    private static long readLong(final byte[] bytes, final int offset) {
        long value = 0L;
        for (int index = 0; index < Long.BYTES; index++) {
            value <<= Byte.SIZE;
            value |= bytes[offset + index] & 0xffL;
        }
        return value;
    }
}

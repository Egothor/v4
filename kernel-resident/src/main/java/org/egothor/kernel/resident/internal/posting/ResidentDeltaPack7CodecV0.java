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

package org.egothor.kernel.resident.internal.posting;

/**
 * Internal unsigned Pack7 integer codec used by resident posting encoding.
 *
 * <p>Values are encoded as variable-width 7-bit groups with a continuation bit.
 * The codec enforces a canonical shortest form, bounded int-size decode and strict bounds checks to keep
 * posting decode and persistence validation deterministic.</p>
 */
public final class ResidentDeltaPack7CodecV0 {

    static final int CODEC_KIND = 1;
    private static final int PAYLOAD_BITS = 7;
    private static final int PAYLOAD_MASK = 0x7f;
    private static final int CONTINUATION_BIT = 0x80;
    private static final int MAX_PACK7_BYTES = 5;
    private static final int FIFTH_BYTE_MAX_PAYLOAD = 0x07;
    private static final long NEXT_OFFSET_MASK = 0xffff_ffffL;

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentDeltaPack7CodecV0() {
    }

    /**
     * Computes the encoded byte length for a non-negative integer value.
     *
     * @param value non-negative value to encode
     * @return number of payload bytes required
     * @throws IllegalArgumentException if {@code value} is negative
     */
    public static int encodedLength(final int value) {
        if (value < 0) {
            throw new IllegalArgumentException("Pack7 value must be non-negative: " + value);
        }
        int remaining = value >>> PAYLOAD_BITS;
        int length = 1;
        while (remaining != 0) {
            remaining >>>= PAYLOAD_BITS;
            length++;
        }
        return length;
    }

    /**
     * Writes a Pack7-encoded unsigned integer to {@code destination}.
     *
     * @param value non-negative value to encode
     * @param destination destination buffer
     * @param offset start offset within destination
     * @param limit exclusive limit for bytes that may be written
     * @return first free offset after the encoded value
     */
    public static int writeUnsignedInt(
            final int value,
            final byte[] destination,
            final int offset,
            final int limit) {
        if (value < 0) {
            throw new IllegalArgumentException("Pack7 value must be non-negative: " + value);
        }
        if (offset < 0 || offset > limit || limit > destination.length) {
            throw new IndexOutOfBoundsException("Pack7 write range is outside the destination array.");
        }
        final int required = encodedLength(value);
        if (required > limit - offset) {
            throw new IndexOutOfBoundsException("Pack7 destination range does not have enough bytes.");
        }
        int position = offset;
        int remaining = value;
        while ((remaining & ~PAYLOAD_MASK) != 0) {
            destination[position] = (byte) ((remaining & PAYLOAD_MASK) | CONTINUATION_BIT);
            position++;
            remaining >>>= PAYLOAD_BITS;
        }
        destination[position] = (byte) remaining;
        return position + 1;
    }

    /**
     * Reads a Pack7-encoded unsigned integer and returns value plus next-offset payload.
     *
     * @param source source byte array
     * @param offset read start offset
     * @param limit exclusive read limit
     * @return packed result where upper 32 bits hold value and lower bits hold next offset
     * @throws IllegalArgumentException if encoding is malformed or exceeds int range
     * @throws IndexOutOfBoundsException if bounds are invalid
     */
    public static long readUnsignedInt(final byte[] source, final int offset, final int limit) {
        if (offset < 0 || offset > limit || limit > source.length) {
            throw new IndexOutOfBoundsException("Pack7 read range is outside the source array.");
        }
        int position = offset;
        int shift = 0;
        int value = 0;
        int bytesRead = 0;
        while (position < limit) {
            final int current = source[position] & 0xff;
            final int payload = current & PAYLOAD_MASK;
            if (bytesRead == MAX_PACK7_BYTES - 1) {
                if ((current & CONTINUATION_BIT) != 0) {
                    throw new IllegalArgumentException("Pack7 value exceeds the Java int range.");
                }
                if (payload > FIFTH_BYTE_MAX_PAYLOAD) {
                    throw new IllegalArgumentException("Pack7 value exceeds Integer.MAX_VALUE.");
                }
            }
            value |= payload << shift;
            position++;
            bytesRead++;
            if ((current & CONTINUATION_BIT) == 0) {
                if (bytesRead != encodedLength(value)) {
                    throw new IllegalArgumentException("Pack7 value is not encoded in canonical shortest form.");
                }
                return ((long) value << Integer.SIZE) | ((long) position & NEXT_OFFSET_MASK);
            }
            if (bytesRead == MAX_PACK7_BYTES) {
                throw new IllegalArgumentException("Pack7 value exceeds the Java int range.");
            }
            shift += PAYLOAD_BITS;
        }
        throw new IllegalArgumentException("Pack7 value is truncated or unterminated.");
    }

    /**
     * Extracts the decoded integer value from {@link #readUnsignedInt(byte[], int, int)} output.
     *
     * @param decoded packed return value
     * @return decoded integer
     */
    public static int decodedValue(final long decoded) {
        return (int) (decoded >>> Integer.SIZE);
    }

    /**
     * Extracts the next absolute cursor offset from {@link #readUnsignedInt(byte[], int, int)} output.
     *
     * @param decoded packed return value
     * @return next read offset
     */
    public static int nextOffset(final long decoded) {
        return (int) decoded;
    }

    /**
     * Validates that one encoded slice decodes to a strictly increasing sequence within bounds.
     *
     * <p>Both payload regions and decoded local-doc metadata are checked, and canonical form errors or
     * truncation are treated as fatal for rebuild safety.</p>
     *
     * @param payload packed posting payload
     * @param offset start offset of slice
     * @param payloadLength total bytes used by the slice
     * @param docPayloadLength doc-id byte segment length
     * @param postingCount expected posting cardinality
     * @param maxDoc maximum local document id (exclusive)
     * @param expectedFirstLocalDocId expected first decoded localDocId
     * @param expectedLastLocalDocId expected last decoded localDocId
     * @throws IllegalArgumentException for malformed payloads or metadata mismatch
     * @throws NullPointerException if {@code payload} is null
     */
    static void validateSlice(
            final byte[] payload,
            final int offset,
            final int payloadLength,
            final int docPayloadLength,
            final int postingCount,
            final int maxDoc,
            final int expectedFirstLocalDocId,
            final int expectedLastLocalDocId) {
        if (postingCount <= 0) {
            throw new IllegalArgumentException("postingCount must be positive: " + postingCount);
        }
        if (maxDoc <= 0) {
            throw new IllegalArgumentException("maxDoc must be positive when validating a non-empty slice.");
        }
        if (expectedFirstLocalDocId < 0) {
            throw new IllegalArgumentException("expectedFirstLocalDocId must be non-negative: "
                    + expectedFirstLocalDocId);
        }
        if (expectedLastLocalDocId < expectedFirstLocalDocId || expectedLastLocalDocId >= maxDoc) {
            throw new IllegalArgumentException("Expected localDocId metadata is outside the resident barrel range.");
        }
        validatePayloadRange(payload, offset, payloadLength, docPayloadLength);
        final int docLimit = offset + docPayloadLength;
        final int payloadLimit = offset + payloadLength;
        int docPosition = offset;
        int frequencyPosition = docLimit;
        int previousLocalDocId = -1;
        int firstLocalDocId = -1;
        int lastLocalDocId = -1;
        for (int postingIndex = 0; postingIndex < postingCount; postingIndex++) {
            final long decodedDoc = readUnsignedInt(payload, docPosition, docLimit);
            final int encodedDocValue = decodedValue(decodedDoc);
            docPosition = nextOffset(decodedDoc);
            final int localDocId;
            if (postingIndex == 0) {
                localDocId = encodedDocValue;
                firstLocalDocId = localDocId;
            } else {
                if (encodedDocValue <= 0) {
                    throw new IllegalArgumentException("Pack7 doc delta must be positive after the first posting.");
                }
                localDocId = Math.addExact(previousLocalDocId, encodedDocValue);
            }
            if (localDocId < 0 || localDocId >= maxDoc) {
                throw new IllegalArgumentException("Decoded localDocId is outside the resident barrel range.");
            }
            if (localDocId <= previousLocalDocId) {
                throw new IllegalArgumentException("Decoded localDocIds must be strictly increasing.");
            }
            final long decodedFrequency = readUnsignedInt(payload, frequencyPosition, payloadLimit);
            final int frequency = decodedValue(decodedFrequency);
            frequencyPosition = nextOffset(decodedFrequency);
            if (frequency <= 0) {
                throw new IllegalArgumentException("Decoded frequency must be positive.");
            }
            previousLocalDocId = localDocId;
            lastLocalDocId = localDocId;
        }
        if (docPosition != docLimit || frequencyPosition != payloadLimit) {
            throw new IllegalArgumentException("Pack7 slice contains trailing undecoded bytes.");
        }
        if (firstLocalDocId != expectedFirstLocalDocId || lastLocalDocId != expectedLastLocalDocId) {
            throw new IllegalArgumentException("Pack7 slice docId metadata does not match decoded payload.");
        }
    }

    private static void validatePayloadRange(
            final byte[] payload,
            final int offset,
            final int payloadLength,
            final int docPayloadLength) {
        if (payload == null) {
            throw new NullPointerException("payload");
        }
        if (offset < 0) {
            throw new IllegalArgumentException("offset must be non-negative: " + offset);
        }
        if (payloadLength < 0) {
            throw new IllegalArgumentException("payloadLength must be non-negative: " + payloadLength);
        }
        if (docPayloadLength < 0 || docPayloadLength > payloadLength) {
            throw new IllegalArgumentException("docPayloadLength is outside the slice payload range.");
        }
        final long end = (long) offset + (long) payloadLength;
        if (end > payload.length) {
            throw new IllegalArgumentException("Pack7 slice payload range exceeds the backing payload length.");
        }
    }
}

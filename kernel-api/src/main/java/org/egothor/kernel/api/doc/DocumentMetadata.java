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

package org.egothor.kernel.api.doc;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable opaque result metadata attached to an indexed document.
 *
 * <p>Document metadata is caller-provided materialization data returned with search hits. It is
 * not document identity, not a lookup key, not a routing key, and not mutation-resolution evidence.
 * Search implementations must not use metadata for barrel selection, candidate pruning, sorting,
 * scoring, or any correctness accelerator. Metadata may be read when final public search hits are
 * materialized after global top-N selection.</p>
 *
 * <p>The {@code formatId} is an unsigned one-byte value in the range {@code 0..255}. Format
 * {@code 0} identifies binary uninterpreted bytes. Format {@code 1} identifies UTF-8 text bytes and
 * is validated as well-formed UTF-8 at construction time. Values {@code 2..255} are reserved,
 * user-defined, or future serialization formats; this API stores them as opaque bytes and does not
 * interpret their payload.</p>
 *
 * <p><strong>Immutability and ownership:</strong> instances are immutable and thread-safe. The
 * constructor and factory methods defensively copy caller-owned byte arrays, and
 * {@link #payload()} returns a new copy. No accessor exposes mutable internal state.</p>
 *
 * <p><strong>Performance:</strong> construction is {@code O(n)} in payload length because payloads
 * are copied and UTF-8 metadata is validated. Accessing {@link #formatId()} is constant time.
 * Accessing {@link #payload()} is {@code O(n)} and allocates a defensive copy. Internal kernel
 * materialization paths may use package-local or module-internal copy methods to copy directly into
 * owned storage without exposing mutability to API consumers.</p>
 *
 * @param formatId unsigned one-byte metadata format identifier in the range {@code 0..255}
 * @param payload metadata payload bytes defensively owned by this record
 */
public record DocumentMetadata(int formatId, byte[] payload) {

    /** Binary uninterpreted metadata format identifier. */
    public static final int FORMAT_BINARY = 0;

    /** UTF-8 text metadata format identifier. */
    public static final int FORMAT_UTF8 = 1;

    /** Maximum unsigned one-byte format identifier. */
    public static final int MAX_FORMAT_ID = 255;

    /**
     * Creates immutable document metadata from a format id and payload bytes.
     *
     * @param formatId unsigned one-byte metadata format identifier in the range {@code 0..255}
     * @param payload metadata payload bytes; copied before this constructor returns
     * @throws NullPointerException if {@code payload} is {@code null}
     * @throws IllegalArgumentException if {@code formatId} is outside {@code 0..255}, or if
     *         {@code formatId == 1} and the payload is not well-formed UTF-8
     */
    public DocumentMetadata {
        validateFormatId(formatId);
        Objects.requireNonNull(payload, "payload");
        payload = Arrays.copyOf(payload, payload.length);
        if (formatId == FORMAT_UTF8) {
            validateUtf8(payload);
        }
    }

    /**
     * Creates binary uninterpreted metadata.
     *
     * @param payload binary payload bytes; copied before this method returns
     * @return immutable binary metadata
     * @throws NullPointerException if {@code payload} is {@code null}
     */
    public static DocumentMetadata binary(final byte[] payload) {
        return new DocumentMetadata(FORMAT_BINARY, payload);
    }

    /**
     * Creates UTF-8 text metadata from a Java {@link String}.
     *
     * <p>The text is encoded with {@link StandardCharsets#UTF_8}. Empty text is valid. The returned
     * metadata owns the encoded byte array and does not retain the supplied {@code String} for any
     * special lookup or identity behavior.</p>
     *
     * @param text metadata text
     * @return immutable UTF-8 metadata
     * @throws NullPointerException if {@code text} is {@code null}
     */
    public static DocumentMetadata utf8(final String text) {
        Objects.requireNonNull(text, "text");
        return new DocumentMetadata(FORMAT_UTF8, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Creates UTF-8 text metadata from encoded bytes.
     *
     * @param payload UTF-8 payload bytes; copied before this method returns
     * @return immutable UTF-8 metadata
     * @throws NullPointerException if {@code payload} is {@code null}
     * @throws IllegalArgumentException if {@code payload} is not well-formed UTF-8
     */
    public static DocumentMetadata utf8(final byte[] payload) {
        return new DocumentMetadata(FORMAT_UTF8, payload);
    }

    /**
     * Creates opaque metadata using a caller-defined or future format id.
     *
     * <p>For format ids other than {@code 1}, payload bytes are stored without interpretation.
     * Supplying {@code 1} through this method is allowed and performs the same UTF-8 validation as
     * {@link #utf8(byte[])}.</p>
     *
     * @param formatId unsigned one-byte format identifier in the range {@code 0..255}
     * @param payload metadata payload bytes; copied before this method returns
     * @return immutable metadata
     * @throws NullPointerException if {@code payload} is {@code null}
     * @throws IllegalArgumentException if {@code formatId} is outside {@code 0..255}, or if
     *         {@code formatId == 1} and the payload is not well-formed UTF-8
     */
    public static DocumentMetadata of(final int formatId, final byte[] payload) {
        return new DocumentMetadata(formatId, payload);
    }

    /**
     * Returns a defensive copy of the metadata payload.
     *
     * @return caller-owned payload copy
     */
    @Override
    public byte[] payload() {
        return Arrays.copyOf(this.payload, this.payload.length);
    }

    /**
     * Returns the number of payload bytes.
     *
     * @return non-negative payload byte length
     */
    public int payloadLength() {
        return this.payload.length;
    }

    /**
     * Copies this metadata payload into a caller-owned destination array.
     *
     * @param destination destination byte array
     * @param offset first destination byte offset
     * @return number of bytes copied
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if the destination range cannot contain the payload
     */
    public int copyPayloadTo(final byte[] destination, final int offset) {
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || offset > destination.length - this.payload.length) {
            throw new IndexOutOfBoundsException("Destination range cannot contain the metadata payload.");
        }
        System.arraycopy(this.payload, 0, destination, offset, this.payload.length);
        return this.payload.length;
    }

    /**
     * Decodes this metadata as UTF-8 text.
     *
     * @return decoded text
     * @throws IllegalStateException if {@link #formatId()} is not {@link #FORMAT_UTF8}
     */
    public String utf8Text() {
        if (this.formatId != FORMAT_UTF8) {
            throw new IllegalStateException("Document metadata format is not UTF-8.");
        }
        return new String(this.payload, StandardCharsets.UTF_8);
    }

    /**
     * Compares this metadata with another object.
     *
     * @param object object to compare
     * @return {@code true} when both format id and payload bytes are equal
     */
    @Override
    public boolean equals(final Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof DocumentMetadata other)) {
            return false;
        }
        return this.formatId == other.formatId && Arrays.equals(this.payload, other.payload);
    }

    /**
     * Returns a hash code derived from the format id and payload bytes.
     *
     * @return value hash code
     */
    @Override
    public int hashCode() {
        return 31 * Integer.hashCode(this.formatId) + Arrays.hashCode(this.payload);
    }

    /**
     * Returns a diagnostic string that does not expose raw payload bytes.
     *
     * @return safe diagnostic string
     */
    @Override
    public String toString() {
        return "DocumentMetadata[formatId=" + this.formatId + ", payloadLength=" + this.payload.length + ']';
    }

    private static void validateFormatId(final int formatId) {
        if (formatId < 0 || formatId > MAX_FORMAT_ID) {
            throw new IllegalArgumentException("formatId must be in the unsigned byte range 0..255: " + formatId);
        }
    }

    private static void validateUtf8(final byte[] payload) {
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(payload));
        } catch (final CharacterCodingException exception) {
            throw new IllegalArgumentException("UTF-8 document metadata payload is malformed.", exception);
        }
    }
}

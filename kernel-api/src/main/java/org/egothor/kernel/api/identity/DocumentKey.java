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

package org.egothor.kernel.api.identity;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.term.TermHash;

/**
 * Immutable logical document key used by document mutation resolution.
 *
 * <p>A document key is a first-class identity capability. It is separate from ordinary full-text
 * posting evidence and must not be treated as a stable physical location. The key is bound to a
 * key policy identifier and to canonical, already-normalized key bytes supplied by the caller. The
 * configured 128-bit key hash must be computed from the domain-separated preimage produced by
 * {@link #copyHashPreimageBytes(String, byte[])}:</p>
 *
 * <pre>{@code
 * domain = "gdbs-document-key-v1"
 * preimage = length(domain) || domain || length(keyPolicyIdUtf8) || keyPolicyIdUtf8
 *         || length(normalizedKeyBytes) || normalizedKeyBytes
 * }</pre>
 *
 * <p>Lengths are four-byte unsigned big-endian values. This length separation is part of the
 * public B1 contract and avoids ambiguity between policy identifiers and key bytes.</p>
 *
 * <p>The class does not normalize text, choose a hash function, consult storage, or verify whether
 * a key exists in an index. Callers must provide canonical bytes and a hash computed with the same
 * policy semantics used during indexing. The canonical bytes may be sensitive external identity
 * material; this class retains them for strict collision verification but omits them from
 * {@link #toString()}.</p>
 *
 * <p>The exact byte prefix {@value #DOCUMENT_SERVER_BACKED_INDEXING_PREFIX} is reserved for
 * document-server-backed index entries. Ordinary caller-controlled construction rejects keys that
 * begin with that prefix. The prefix is a trusted materialization namespace only; it is not
 * authorization evidence, a security label, a source key, or a physical locator.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. Constructors and
 * factories defensively copy mutable byte-array input. Accessors never expose the internal key-byte
 * array. Instances own only heap memory and perform no I/O after construction.</p>
 */
public final class DocumentKey {

    /**
     * Maximum supported UTF-8 byte length for a key policy identifier.
     */
    public static final int MAX_KEY_POLICY_ID_UTF8_BYTES = 128;

    /**
     * Maximum supported canonical key byte length.
     */
    public static final int MAX_NORMALIZED_KEY_BYTES = 4096;

    /**
     * Reserved canonical document-key prefix for document-server-backed index entries.
     *
     * <p>Public construction rejects caller-supplied canonical key bytes beginning with this exact
     * ASCII prefix. The comparison is byte-exact and performs no URL normalization, percent
     * decoding, Unicode normalization, case folding, filesystem interpretation, or source-key
     * parsing.</p>
     */
    public static final String DOCUMENT_SERVER_BACKED_INDEXING_PREFIX = "ds:";

    /**
     * Required lowercase hexadecimal token length for trusted document-server-backed keys.
     */
    public static final int DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH = 64;

    private static final byte[] HASH_DOMAIN = "gdbs-document-key-v1".getBytes(StandardCharsets.UTF_8);
    private static final byte[] DOCUMENT_SERVER_BACKED_INDEXING_PREFIX_BYTES =
            DOCUMENT_SERVER_BACKED_INDEXING_PREFIX.getBytes(StandardCharsets.UTF_8);

    private final String keyPolicyId;
    private final byte[] normalizedKeyBytes;
    private final TermHash keyHash;

    /**
     * Creates a document key from canonical key bytes and a caller-supplied deterministic hash.
     *
     * <p>The constructor copies {@code normalizedKeyBytes}. The caller remains responsible for
     * computing {@code keyHash} from the domain-separated preimage defined by this class and for
     * ensuring that the bytes are canonical for {@code keyPolicyId}. Construction is
     * {@code O(n)} in the key byte length and allocates one retained copy of the key bytes.</p>
     *
     * @param keyPolicyId stable key policy identifier
     * @param normalizedKeyBytes canonical non-empty key bytes
     * @param keyHash deterministic 128-bit key hash
     * @throws NullPointerException if any argument is {@code null}
     * @throws IllegalArgumentException if the policy id is blank, a size limit is exceeded, or the
     *         key byte array is empty or begins with a reserved document-server-backed indexing
     *         prefix
     */
    public DocumentKey(
            final String keyPolicyId,
            final byte[] normalizedKeyBytes,
            final TermHash keyHash) {
        this(keyPolicyId, normalizedKeyBytes, keyHash, false);
    }

    private DocumentKey(
            final String keyPolicyId,
            final byte[] normalizedKeyBytes,
            final TermHash keyHash,
            final boolean allowDocumentServerBackedPrefix) {
        this.keyPolicyId = validateKeyPolicyId(keyPolicyId);
        this.normalizedKeyBytes = copyAndValidateKeyBytes(normalizedKeyBytes, allowDocumentServerBackedPrefix);
        this.keyHash = Objects.requireNonNull(keyHash, "keyHash");
    }

    /**
     * Creates a document key from canonical key bytes and a caller-supplied deterministic hash.
     *
     * <p>This factory is equivalent to invoking
     * {@link #DocumentKey(String, byte[], TermHash)}.</p>
     *
     * @param keyPolicyId stable key policy identifier
     * @param normalizedKeyBytes canonical non-empty key bytes
     * @param keyHash deterministic 128-bit key hash
     * @return immutable document key
     * @throws NullPointerException if any argument is {@code null}
     * @throws IllegalArgumentException if validation fails
     */
    public static DocumentKey of(
            final String keyPolicyId,
            final byte[] normalizedKeyBytes,
            final TermHash keyHash) {
        return new DocumentKey(keyPolicyId, normalizedKeyBytes, keyHash);
    }

    /**
     * Creates a document key from a canonical string encoded as UTF-8.
     *
     * <p>The method does not normalize text. The supplied string must already be canonical under
     * the named key policy. The string is encoded with {@link StandardCharsets#UTF_8}; the platform
     * default charset is never used.</p>
     *
     * @param keyPolicyId stable key policy identifier
     * @param normalizedKey canonical non-blank key text
     * @param keyHash deterministic 128-bit key hash
     * @return immutable document key
     * @throws NullPointerException if any argument is {@code null}
     * @throws IllegalArgumentException if validation fails
     */
    public static DocumentKey fromUtf8(
            final String keyPolicyId,
            final String normalizedKey,
            final TermHash keyHash) {
        Objects.requireNonNull(normalizedKey, "normalizedKey");
        if (normalizedKey.isBlank()) {
            throw new IllegalArgumentException("normalizedKey must not be blank.");
        }
        return new DocumentKey(keyPolicyId, normalizedKey.getBytes(StandardCharsets.UTF_8), keyHash);
    }

    /**
     * Creates a trusted document-server-backed index key from a bounded materialization token.
     *
     * <p>This factory is the explicit K11g construction path for document-server-backed index
     * entries. It does not accept arbitrary normalized key bytes and requires a non-forgeable
     * internal capability. The resulting canonical key bytes are exactly
     * {@code "ds:" || materializationToken}. Raw source keys, URLs, credentials, paths, payload
     * text, and metadata text are intentionally not valid tokens.</p>
     *
     * <p>The returned key remains only a backend result-materialization marker. It is not
     * authorization evidence, a Kappa source key, a stored item id, a security label, or a physical
     * locator. Callers must still compute {@code keyHash} from
     * {@link #copyDocumentServerBackedIndexingHashPreimageBytes(String, String)} using the same
     * deterministic key-hash policy used by the target index.</p>
     *
     * @param keyPolicyId stable key policy identifier
     * @param materializationToken trusted lowercase hexadecimal materialization token
     * @param keyHash deterministic 128-bit key hash for the constructed canonical key
     * @param capability trusted internal construction capability
     * @return immutable trusted document-server-backed document key
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the policy id or token is invalid
     */
    public static DocumentKey forDocumentServerBackedIndexing(
            final String keyPolicyId,
            final String materializationToken,
            final TermHash keyHash,
            final DocumentServerBackedIndexingCapability capability) {
        Objects.requireNonNull(capability, "capability");
        return new DocumentKey(
                keyPolicyId,
                documentServerBackedIndexingKeyBytes(materializationToken),
                keyHash,
                true);
    }

    /**
     * Returns the stable key policy identifier.
     *
     * @return key policy identifier; never {@code null} or blank
     */
    public String keyPolicyId() {
        return this.keyPolicyId;
    }

    /**
     * Returns the deterministic 128-bit key hash.
     *
     * @return document-key hash supplied at construction time
     */
    public TermHash keyHash() {
        return this.keyHash;
    }

    /**
     * Returns the number of canonical key bytes retained by this key.
     *
     * @return non-zero key byte length
     */
    public int normalizedKeyByteLength() {
        return this.normalizedKeyBytes.length;
    }

    /**
     * Returns a defensive copy of the canonical key bytes.
     *
     * <p>The copy may be used by strict collision verification code. Callers must avoid logging or
     * exposing key bytes when they contain sensitive external identifiers. The method is
     * {@code O(n)} in the key byte length and allocates a new byte array for each call.</p>
     *
     * @return caller-owned copy of canonical key bytes
     */
    public byte[] copyNormalizedKeyBytes() {
        return Arrays.copyOf(this.normalizedKeyBytes, this.normalizedKeyBytes.length);
    }

    /**
     * Returns the domain-separated bytes that must be hashed for this key.
     *
     * <p>The returned array is newly allocated and caller-owned. The method performs no hashing by
     * itself.</p>
     *
     * @return caller-owned hash preimage bytes
     */
    public byte[] copyHashPreimageBytes() {
        return copyHashPreimageBytes(
                this.keyPolicyId,
                this.normalizedKeyBytes,
                hasDocumentServerBackedIndexingPrefix(this.normalizedKeyBytes));
    }

    /**
     * Builds the domain-separated document-key hash preimage.
     *
     * <p>The method validates and copies {@code normalizedKeyBytes}, encodes
     * {@code keyPolicyId} as UTF-8, and returns a newly allocated preimage. It performs no I/O and
     * uses explicit big-endian length fields independent of host byte order.</p>
     *
     * @param keyPolicyId stable key policy identifier
     * @param normalizedKeyBytes canonical non-empty key bytes
     * @return caller-owned hash preimage bytes
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if validation fails
     */
    public static byte[] copyHashPreimageBytes(
            final String keyPolicyId,
            final byte[] normalizedKeyBytes) {
        return copyHashPreimageBytes(keyPolicyId, normalizedKeyBytes, false);
    }

    /**
     * Builds the domain-separated hash preimage for a trusted document-server-backed index key.
     *
     * <p>The constructed key bytes are exactly {@code "ds:" || materializationToken}. The method
     * performs the same length-separated hashing preimage construction as ordinary document keys,
     * but accepts the reserved prefix only for hash computation. This method does not construct a
     * document key or document input.</p>
     *
     * @param keyPolicyId stable key policy identifier
     * @param materializationToken trusted lowercase hexadecimal materialization token
     * @return caller-owned hash preimage bytes
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the policy id or token is invalid
     */
    public static byte[] copyDocumentServerBackedIndexingHashPreimageBytes(
            final String keyPolicyId,
            final String materializationToken) {
        return copyHashPreimageBytes(
                keyPolicyId,
                documentServerBackedIndexingKeyBytes(materializationToken),
                true);
    }

    private static byte[] copyHashPreimageBytes(
            final String keyPolicyId,
            final byte[] normalizedKeyBytes,
            final boolean allowDocumentServerBackedPrefix) {
        final String validatedPolicyId = validateKeyPolicyId(keyPolicyId);
        final byte[] keyBytes = copyAndValidateKeyBytes(normalizedKeyBytes, allowDocumentServerBackedPrefix);
        final byte[] policyBytes = validatedPolicyId.getBytes(StandardCharsets.UTF_8);
        final int length = Math.addExact(
                Math.addExact(Integer.BYTES, HASH_DOMAIN.length),
                Math.addExact(
                        Math.addExact(Integer.BYTES, policyBytes.length),
                        Math.addExact(Integer.BYTES, keyBytes.length)));
        final ByteBuffer buffer = ByteBuffer.allocate(length).order(ByteOrder.BIG_ENDIAN);
        putLengthPrefixed(buffer, HASH_DOMAIN);
        putLengthPrefixed(buffer, policyBytes);
        putLengthPrefixed(buffer, keyBytes);
        return buffer.array();
    }

    /**
     * Returns whether canonical key bytes begin with the reserved document-server-backed prefix.
     *
     * <p>The check is byte-exact against the ASCII bytes of
     * {@link #DOCUMENT_SERVER_BACKED_INDEXING_PREFIX}. It does not allocate, normalize text,
     * perform locale-sensitive comparisons, percent-decode, parse URLs, interpret filesystem
     * paths, or inspect source-key semantics. A return value of {@code true} means the supplied
     * bytes are reserved for the trusted document-server-backed indexing path and must be
     * rejected by ordinary caller-controlled indexing inputs.</p>
     *
     * @param normalizedKeyBytes canonical key bytes to inspect
     * @return {@code true} if {@code normalizedKeyBytes} starts with the reserved prefix
     * @throws NullPointerException if {@code normalizedKeyBytes} is {@code null}
     */
    public static boolean hasDocumentServerBackedIndexingPrefix(final byte[] normalizedKeyBytes) {
        Objects.requireNonNull(normalizedKeyBytes, "normalizedKeyBytes");
        if (normalizedKeyBytes.length < DOCUMENT_SERVER_BACKED_INDEXING_PREFIX_BYTES.length) {
            return false;
        }
        for (int index = 0; index < DOCUMENT_SERVER_BACKED_INDEXING_PREFIX_BYTES.length; index++) {
            if (normalizedKeyBytes[index] != DOCUMENT_SERVER_BACKED_INDEXING_PREFIX_BYTES[index]) {
                return false;
            }
        }
        return true;
    }

    private static void putLengthPrefixed(final ByteBuffer buffer, final byte[] bytes) {
        buffer.putInt(bytes.length);
        buffer.put(bytes);
    }

    static String validateKeyPolicyId(final String keyPolicyId) {
        Objects.requireNonNull(keyPolicyId, "keyPolicyId");
        if (keyPolicyId.isBlank()) {
            throw new IllegalArgumentException("keyPolicyId must not be blank.");
        }
        final int byteLength = keyPolicyId.getBytes(StandardCharsets.UTF_8).length;
        if (byteLength > MAX_KEY_POLICY_ID_UTF8_BYTES) {
            throw new IllegalArgumentException("keyPolicyId exceeds the supported UTF-8 byte length: " + byteLength);
        }
        return keyPolicyId;
    }

    private static byte[] copyAndValidateKeyBytes(
            final byte[] normalizedKeyBytes,
            final boolean allowDocumentServerBackedPrefix) {
        Objects.requireNonNull(normalizedKeyBytes, "normalizedKeyBytes");
        if (normalizedKeyBytes.length == 0) {
            throw new IllegalArgumentException("normalizedKeyBytes must not be empty.");
        }
        if (normalizedKeyBytes.length > MAX_NORMALIZED_KEY_BYTES) {
            throw new IllegalArgumentException(
                    "normalizedKeyBytes exceeds the supported byte length: " + normalizedKeyBytes.length);
        }
        if (!allowDocumentServerBackedPrefix && hasDocumentServerBackedIndexingPrefix(normalizedKeyBytes)) {
            throw new IllegalArgumentException(
                    "Document key prefix is reserved for document-server-backed indexing.");
        }
        return Arrays.copyOf(normalizedKeyBytes, normalizedKeyBytes.length);
    }

    private static byte[] documentServerBackedIndexingKeyBytes(final String materializationToken) {
        validateDocumentServerBackedIndexingToken(materializationToken);
        final byte[] tokenBytes = materializationToken.getBytes(StandardCharsets.US_ASCII);
        final byte[] keyBytes = new byte[DOCUMENT_SERVER_BACKED_INDEXING_PREFIX_BYTES.length + tokenBytes.length];
        System.arraycopy(
                DOCUMENT_SERVER_BACKED_INDEXING_PREFIX_BYTES,
                0,
                keyBytes,
                0,
                DOCUMENT_SERVER_BACKED_INDEXING_PREFIX_BYTES.length);
        System.arraycopy(
                tokenBytes,
                0,
                keyBytes,
                DOCUMENT_SERVER_BACKED_INDEXING_PREFIX_BYTES.length,
                tokenBytes.length);
        return keyBytes;
    }

    private static void validateDocumentServerBackedIndexingToken(final String materializationToken) {
        Objects.requireNonNull(materializationToken, "materializationToken");
        if (materializationToken.length() != DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH) {
            throw new IllegalArgumentException(
                    "Document-server-backed indexing token must contain exactly 64 lowercase hexadecimal characters.");
        }
        for (int index = 0; index < materializationToken.length(); index++) {
            final char character = materializationToken.charAt(index);
            if (!((character >= '0' && character <= '9') || (character >= 'a' && character <= 'f'))) {
                throw new IllegalArgumentException(
                        "Document-server-backed indexing token must contain only lowercase hexadecimal characters.");
            }
        }
    }

    /**
     * Compares this key with another object for value equality.
     *
     * <p>Equality includes the key policy identifier, deterministic key hash, and canonical key
     * bytes. Two keys with the same hash but different canonical bytes are not equal.</p>
     *
     * @param other object to compare with this key
     * @return {@code true} if {@code other} is a {@code DocumentKey} with the same policy id, hash,
     *         and canonical key bytes
     */
    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DocumentKey documentKey)) {
            return false;
        }
        return this.keyPolicyId.equals(documentKey.keyPolicyId)
                && this.keyHash.equals(documentKey.keyHash)
                && Arrays.equals(this.normalizedKeyBytes, documentKey.normalizedKeyBytes);
    }

    /**
     * Returns the hash code for this key.
     *
     * <p>The hash code includes the canonical key bytes. It is independent of any physical
     * document location.</p>
     *
     * @return hash code for this key
     */
    @Override
    public int hashCode() {
        int result = this.keyPolicyId.hashCode();
        result = 31 * result + this.keyHash.hashCode();
        result = 31 * result + Arrays.hashCode(this.normalizedKeyBytes);
        return result;
    }

    /**
     * Returns a diagnostic string for this key without exposing canonical key bytes.
     *
     * @return diagnostic string containing the policy id, byte length, and key hash
     */
    @Override
    public String toString() {
        return "DocumentKey[keyPolicyId="
                + this.keyPolicyId
                + ", normalizedKeyByteLength="
                + this.normalizedKeyBytes.length
                + ", keyHash="
                + this.keyHash
                + ']';
    }
}

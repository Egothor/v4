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

package org.egothor.kernel.api.indexing;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.identity.DocumentServerBackedIndexingCapability;

/**
 * External document submitted to the tanker for analysis and indexing.
 *
 * <p>A document has a required external identifier, one or more input fields, and must carry a
 * {@link DocumentKey}, {@link DocumentMetadata}, or both. The external identifier is ordinary
 * caller metadata used by external-id workflows. The document key is separate logical identity
 * metadata used by document-key-aware mutation resolution. Metadata is opaque result
 * materialization data. Neither value is ordinary full-text posting evidence, stored field text, a
 * {@code globalId}, or a stable physical document location.</p>
 *
 * <p>Documents without a key are valid only when metadata is supplied. They remain searchable by
 * ordinary query paths and may be indexed by implementations that support document-key identity,
 * but they do not contribute an entry to a barrel-local document-key lookup accelerator and cannot
 * be resolved by key-based mutation planning. Metadata must not be used for lookup, routing,
 * mutation resolution, candidate pruning, sorting, or scoring.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. The field list is
 * defensively copied and exposed as an immutable list. {@link DocumentField} and
 * {@link DocumentKey} and {@link DocumentMetadata} are immutable value objects. Instances own only
 * heap memory and perform no I/O after construction.</p>
 *
 * <p><strong>Performance:</strong> construction is {@code O(n)} in the number of fields and
 * allocates one immutable list copy. Accessor methods are constant-time and perform no allocation,
 * except for any defensive copying performed by returned field objects.</p>
 *
 * <pre>{@code
 * DocumentInput input = DocumentInput.withDocumentKey(
 *         "external-42",
 *         List.of(new DocumentField("title", "Reference".getBytes(StandardCharsets.UTF_8))),
 *         documentKey);
 * if (input.hasDocumentKey()) {
 *     DocumentKey key = input.documentKey();
 * }
 * }</pre>
 */
public final class DocumentInput {

    private final String externalId;
    private final List<DocumentField> fields;
    private final DocumentKey documentKey;
    private final DocumentMetadata metadata;

    /**
     * Creates a document without a document key or metadata.
     *
     * <p>This constructor is retained only to provide an immediate validation failure for callers
     * that still attempt to create documents with neither public materialization payload.</p>
     *
     * @param externalId stable external identity used by external-id workflows
     * @param fields ordered input fields; the list is defensively copied and must contain at least
     *        one non-{@code null} field
     * @throws NullPointerException if {@code externalId}, {@code fields}, or a field is
     *         {@code null}
     * @throws IllegalArgumentException always after validating required arguments, because current
     *         document input must carry either a key or metadata
     */
    public DocumentInput(final String externalId, final List<DocumentField> fields) {
        this(externalId, fields, null, null);
    }

    private DocumentInput(
            final String externalId,
            final List<DocumentField> fields,
            final DocumentKey documentKey,
            final DocumentMetadata metadata) {
        this(externalId, fields, documentKey, metadata, false, null);
    }

    private DocumentInput(
            final String externalId,
            final List<DocumentField> fields,
            final DocumentKey documentKey,
            final DocumentMetadata metadata,
            final boolean allowDocumentServerBackedKey,
            final String documentServerBackedToken) {
        this.externalId = Objects.requireNonNull(externalId, "externalId");
        if (this.externalId.isBlank()) {
            throw new IllegalArgumentException("externalId must not be blank.");
        }
        Objects.requireNonNull(fields, "fields");
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("fields must not be empty.");
        }
        for (int index = 0; index < fields.size(); index++) {
            Objects.requireNonNull(fields.get(index), "fields[" + index + "]");
        }
        if (documentKey == null && metadata == null) {
            throw new IllegalArgumentException("Document input must carry a document key, document metadata, or both.");
        }
        validateDocumentKey(documentKey, allowDocumentServerBackedKey, documentServerBackedToken);
        this.fields = List.copyOf(fields);
        this.documentKey = documentKey;
        this.metadata = metadata;
    }

    /**
     * Creates a document with an attached document key.
     *
     * <p>The key is accepted as already-normalized identity metadata. This method does not
     * normalize the key, compute its hash, verify uniqueness, consult storage, or enable a resolver
     * strategy. Passing {@code null} is not accepted; use
     * {@link #withDocumentMetadata(String, List, DocumentMetadata)} to create an unkeyed document.</p>
     *
     * @param externalId stable external identity used by external-id workflows
     * @param fields ordered input fields; the list is defensively copied and must contain at least
     *        one non-{@code null} field
     * @param documentKey logical document key to attach to the document
     * @return validated document input carrying {@code documentKey}
     * @throws NullPointerException if {@code documentKey} or another required argument is
     *         {@code null}
     * @throws IllegalArgumentException if {@code externalId} is blank, {@code fields} is empty, or
     *         {@code documentKey} carries the reserved document-server-backed indexing prefix
     */
    public static DocumentInput withDocumentKey(
            final String externalId,
            final List<DocumentField> fields,
            final DocumentKey documentKey) {
        return new DocumentInput(externalId, fields, Objects.requireNonNull(documentKey, "documentKey"), null);
    }

    /**
     * Creates a document with attached result metadata and no document key.
     *
     * @param externalId stable external identity used by external-id workflows
     * @param fields ordered input fields; the list is defensively copied and must contain at least
     *        one non-{@code null} field
     * @param metadata opaque result metadata to attach to the document
     * @return validated metadata-only document input
     * @throws NullPointerException if {@code metadata} or another required argument is {@code null}
     * @throws IllegalArgumentException if {@code externalId} is blank or {@code fields} is empty
     */
    public static DocumentInput withDocumentMetadata(
            final String externalId,
            final List<DocumentField> fields,
            final DocumentMetadata metadata) {
        return new DocumentInput(externalId, fields, null, Objects.requireNonNull(metadata, "metadata"));
    }

    /**
     * Creates a document with both a document key and result metadata.
     *
     * @param externalId stable external identity used by external-id workflows
     * @param fields ordered input fields; the list is defensively copied and must contain at least
     *        one non-{@code null} field
     * @param documentKey logical document key to attach to the document
     * @param metadata opaque result metadata to attach to the document
     * @return validated document input carrying both key and metadata
     * @throws NullPointerException if {@code documentKey}, {@code metadata}, or another required
     *         argument is {@code null}
     * @throws IllegalArgumentException if {@code externalId} is blank, {@code fields} is empty, or
     *         {@code documentKey} carries the reserved document-server-backed indexing prefix
     */
    public static DocumentInput withDocumentKeyAndMetadata(
            final String externalId,
            final List<DocumentField> fields,
            final DocumentKey documentKey,
            final DocumentMetadata metadata) {
        return new DocumentInput(
                externalId,
                fields,
                Objects.requireNonNull(documentKey, "documentKey"),
                Objects.requireNonNull(metadata, "metadata"));
    }

    /**
     * Creates a trusted document-server-backed document input for K11g indexing.
     *
     * <p>This factory requires a non-forgeable internal construction capability. Ordinary
     * caller-controlled indexing input must use {@link #withDocumentKey(String, List, DocumentKey)},
     * which rejects keys beginning with the reserved {@code ds:} prefix.</p>
     *
     * @param externalId stable external identity used by external-id workflows
     * @param fields ordered input fields; the list is defensively copied and must contain at least
     *        one non-{@code null} field
     * @param documentKey trusted document-server-backed key
     * @param materializationToken token that must match {@code documentKey}
     * @param capability trusted internal construction capability
     * @return validated document input carrying {@code documentKey}
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if validation fails or the token does not match the key
     */
    public static DocumentInput withDocumentServerBackedDocumentKey(
            final String externalId,
            final List<DocumentField> fields,
            final DocumentKey documentKey,
            final String materializationToken,
            final DocumentServerBackedIndexingCapability capability) {
        Objects.requireNonNull(capability, "capability");
        return new DocumentInput(
                externalId,
                fields,
                Objects.requireNonNull(documentKey, "documentKey"),
                null,
                true,
                Objects.requireNonNull(materializationToken, "materializationToken"));
    }

    /**
     * Returns a copy of this document with the supplied document key attached.
     *
     * <p>The current instance is not modified. If this document already carries a key, the returned
     * document carries {@code key} instead. The external identifier and field values are preserved.
     * The returned document owns a new immutable field-list copy and performs no I/O.</p>
     *
     * @param key logical document key to attach to the returned document
     * @return document input with the same external id and fields, and the supplied key
     * @throws NullPointerException if {@code key} is {@code null}
     * @throws IllegalArgumentException if {@code key} carries the reserved document-server-backed
     *         indexing prefix
     */
    public DocumentInput withDocumentKey(final DocumentKey key) {
        return new DocumentInput(this.externalId, this.fields, Objects.requireNonNull(key, "key"), this.metadata);
    }

    /**
     * Returns a copy of this document with the supplied metadata attached.
     *
     * @param metadata opaque result metadata to attach to the returned document
     * @return document input with the same external id, fields, and key, and the supplied metadata
     * @throws NullPointerException if {@code metadata} is {@code null}
     */
    public DocumentInput withDocumentMetadata(final DocumentMetadata metadata) {
        return new DocumentInput(
                this.externalId,
                this.fields,
                this.documentKey,
                Objects.requireNonNull(metadata, "metadata"));
    }

    /**
     * Returns the stable external document identifier.
     *
     * <p>The identifier is caller-defined metadata. It is distinct from
     * {@link DocumentKey#keyHash()} and must not be interpreted as a physical document location.</p>
     *
     * @return external identifier; never {@code null} or blank
     */
    public String externalId() {
        return this.externalId;
    }

    /**
     * Returns the immutable ordered input fields.
     *
     * <p>The returned list is owned by this instance and is immutable. Callers do not acquire
     * ownership of internal mutable state through this accessor.</p>
     *
     * @return immutable ordered input fields
     */
    public List<DocumentField> fields() {
        return this.fields;
    }

    /**
     * Returns whether this document carries a document key.
     *
     * <p>Call this method before {@link #documentKey()} when processing mixed keyed and unkeyed
     * input batches.</p>
     *
     * @return {@code true} when {@link #documentKey()} returns a key without throwing
     */
    public boolean hasDocumentKey() {
        return this.documentKey != null;
    }

    /**
     * Returns the attached document key.
     *
     * <p>The returned key is immutable and owned as part of this document input. The method does
     * not perform storage lookup, uniqueness validation, or collision verification.</p>
     *
     * @return attached document key
     * @throws IllegalStateException if this document does not carry a document key
     */
    public DocumentKey documentKey() {
        if (this.documentKey == null) {
            throw new IllegalStateException("Document input does not carry a document key.");
        }
        return this.documentKey;
    }

    /**
     * Returns whether this document carries result metadata.
     *
     * @return {@code true} when {@link #metadata()} returns metadata without throwing
     */
    public boolean hasMetadata() {
        return this.metadata != null;
    }

    /**
     * Returns the attached result metadata.
     *
     * @return attached result metadata
     * @throws IllegalStateException if this document does not carry metadata
     */
    public DocumentMetadata metadata() {
        if (this.metadata == null) {
            throw new IllegalStateException("Document input does not carry document metadata.");
        }
        return this.metadata;
    }

    private static void validateDocumentKey(
            final DocumentKey documentKey,
            final boolean allowDocumentServerBackedKey,
            final String documentServerBackedToken) {
        if (documentKey == null) {
            return;
        }
        if (!DocumentKey.hasDocumentServerBackedIndexingPrefix(documentKey.copyNormalizedKeyBytes())) {
            return;
        }
        if (!allowDocumentServerBackedKey) {
            throw new IllegalArgumentException(
                    "Document-server-backed document keys are reserved for trusted indexing input.");
        }
        if (documentServerBackedToken == null || !documentKeyMatchesToken(documentKey, documentServerBackedToken)) {
            throw new IllegalArgumentException("Document-server-backed document key token does not match.");
        }
    }

    private static boolean documentKeyMatchesToken(final DocumentKey documentKey, final String token) {
        final byte[] keyBytes = documentKey.copyNormalizedKeyBytes();
        final String expected = DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_PREFIX + token;
        final byte[] expectedBytes = expected.getBytes(StandardCharsets.US_ASCII);
        if (keyBytes.length != expectedBytes.length) {
            return false;
        }
        for (int index = 0; index < keyBytes.length; index++) {
            if (keyBytes[index] != expectedBytes[index]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Compares this document input with another object.
     *
     * <p>The comparison includes the external id, ordered field list, and optional document key.
     * This preserves value-object behavior for callers that used the pre-B2 record-shaped API.</p>
     *
     * @param object object to compare
     * @return {@code true} if the supplied object is an equal document input
     */
    @Override
    public boolean equals(final Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof DocumentInput other)) {
            return false;
        }
        return this.externalId.equals(other.externalId)
                && this.fields.equals(other.fields)
                && Objects.equals(this.documentKey, other.documentKey)
                && Objects.equals(this.metadata, other.metadata);
    }

    /**
     * Returns a hash code derived from all value components.
     *
     * @return value-object hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.externalId, this.fields, this.documentKey, this.metadata);
    }

    /**
     * Returns a diagnostic string that does not expose canonical document-key bytes.
     *
     * @return diagnostic string for this document input
     */
    @Override
    public String toString() {
        return "DocumentInput[externalId="
                + this.externalId
                + ", fields="
                + this.fields
                + ", hasDocumentKey="
                + (this.documentKey != null)
                + ", hasMetadata="
                + (this.metadata != null)
                + ']';
    }
}

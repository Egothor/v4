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

package org.egothor.kernel.resident.internal.identity;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.internal.identity.DocumentServerBackedIndexingAccess;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.ResidentBarrel;

/**
 * Immutable barrel-local source-of-truth document identity metadata.
 *
 * <p>This type is resident-internal and package-unexported. It is not a public routing table and
 * does not define stable physical document identity. Local document identifiers are meaningful
 * only for the owning barrel snapshot.</p>
 */
public final class ResidentDocumentIdentityIndex {

    private static final Entry[] EMPTY_ENTRIES = new Entry[0];

    private final int maxDoc;
    private final Entry[] entriesByLocalDocId;
    private final int keyCount;

    private ResidentDocumentIdentityIndex(final int maxDoc, final Entry[] entriesByLocalDocId) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (entriesByLocalDocId.length != maxDoc) {
            throw new IllegalArgumentException("entriesByLocalDocId length must equal maxDoc.");
        }
        this.maxDoc = maxDoc;
        this.entriesByLocalDocId = Arrays.copyOf(entriesByLocalDocId, entriesByLocalDocId.length);
        int observedKeyCount = 0;
        for (int localDocId = 0; localDocId < this.entriesByLocalDocId.length; localDocId++) {
            final Entry entry = this.entriesByLocalDocId[localDocId];
            if (entry != null) {
                if (entry.localDocId() != localDocId) {
                    throw new IllegalArgumentException("Identity entry localDocId does not match its table slot.");
                }
                observedKeyCount++;
            }
        }
        this.keyCount = observedKeyCount;
    }

    /**
     * Creates an empty identity index for an unkeyed or legacy barrel.
     *
     * @param maxDoc owner barrel maxDoc
     * @return empty identity index
     */
    public static ResidentDocumentIdentityIndex empty(final int maxDoc) {
        if (maxDoc == 0) {
            return new ResidentDocumentIdentityIndex(0, EMPTY_ENTRIES);
        }
        return new ResidentDocumentIdentityIndex(maxDoc, new Entry[maxDoc]);
    }

    /**
     * Builds identity metadata from an in-memory resident barrel.
     *
     * @param barrel source resident barrel
     * @return identity index
     */
    public static ResidentDocumentIdentityIndex fromBarrel(final ResidentBarrel barrel) {
        Objects.requireNonNull(barrel, "barrel");
        final int maxDoc = barrel.localDocumentCount();
        final Entry[] entries = new Entry[maxDoc];
        for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
            if (barrel.hasDocumentKey(localDocId)) {
                entries[localDocId] = Entry.fromDocumentKey(localDocId, barrel.documentKeyAt(localDocId));
            }
        }
        return new ResidentDocumentIdentityIndex(maxDoc, entries);
    }

    /**
     * Builds identity metadata from validated persistent entries.
     *
     * @param maxDoc owner barrel maxDoc
     * @param entries sorted or unsorted keyed entries
     * @return identity index
     */
    public static ResidentDocumentIdentityIndex fromEntries(final int maxDoc, final Entry[] entries) {
        Objects.requireNonNull(entries, "entries");
        final Entry[] byLocalDoc = new Entry[maxDoc];
        for (int index = 0; index < entries.length; index++) {
            final Entry entry = Objects.requireNonNull(entries[index], "entries[" + index + "]");
            if (entry.localDocId() < 0 || entry.localDocId() >= maxDoc) {
                throw new IllegalArgumentException("Identity entry localDocId is outside maxDoc.");
            }
            if (byLocalDoc[entry.localDocId()] != null) {
                throw new IllegalArgumentException("Duplicate identity entry for localDocId.");
            }
            byLocalDoc[entry.localDocId()] = entry;
        }
        return new ResidentDocumentIdentityIndex(maxDoc, byLocalDoc);
    }

    /**
     * Rebuilds identity metadata for a compacted source barrel.
     *
     * @param source source identity metadata
     * @param liveDocs source liveDocs
     * @return compacted identity metadata with dense target local document ids
     */
    public static ResidentDocumentIdentityIndex compact(
            final ResidentDocumentIdentityIndex source,
            final LiveDocsView liveDocs) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(liveDocs, "liveDocs");
        return merge(new ResidentDocumentIdentityIndex[] {source}, new LiveDocsView[] {liveDocs});
    }

    /**
     * Rebuilds identity metadata for a deterministic multi-barrel merge.
     *
     * @param sources source identity metadata in merge order
     * @param liveDocs source liveDocs in merge order
     * @return merged identity metadata with dense target local document ids
     */
    public static ResidentDocumentIdentityIndex merge(
            final ResidentDocumentIdentityIndex[] sources,
            final LiveDocsView[] liveDocs) {
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(liveDocs, "liveDocs");
        if (sources.length != liveDocs.length) {
            throw new IllegalArgumentException("sources and liveDocs must have matching lengths.");
        }
        int targetMaxDoc = 0;
        for (int sourceIndex = 0; sourceIndex < sources.length; sourceIndex++) {
            final ResidentDocumentIdentityIndex source =
                    Objects.requireNonNull(sources[sourceIndex], "sources[" + sourceIndex + "]");
            final LiveDocsView sourceLiveDocs = Objects.requireNonNull(liveDocs[sourceIndex], "liveDocs["
                    + sourceIndex + "]");
            if (source.maxDoc() != sourceLiveDocs.maxDoc()) {
                throw new IllegalArgumentException("source identity maxDoc must match liveDocs maxDoc.");
            }
            targetMaxDoc = Math.addExact(targetMaxDoc, sourceLiveDocs.liveCount());
        }
        final Entry[] targetEntries = new Entry[targetMaxDoc];
        int targetLocalDocId = 0;
        for (int sourceIndex = 0; sourceIndex < sources.length; sourceIndex++) {
            final ResidentDocumentIdentityIndex source = sources[sourceIndex];
            final LiveDocsView sourceLiveDocs = liveDocs[sourceIndex];
            for (int sourceLocalDocId = 0; sourceLocalDocId < source.maxDoc(); sourceLocalDocId++) {
                if (sourceLiveDocs.isLive(sourceLocalDocId)) {
                    final Entry entry = source.entry(sourceLocalDocId);
                    if (entry != null) {
                        targetEntries[targetLocalDocId] = entry.withLocalDocId(targetLocalDocId);
                    }
                    targetLocalDocId++;
                }
            }
        }
        return new ResidentDocumentIdentityIndex(targetMaxDoc, targetEntries);
    }

    /**
     * Returns the owner barrel local document count.
     *
     * @return maxDoc
     */
    public int maxDoc() {
        return this.maxDoc;
    }

    /**
     * Returns the number of keyed local documents.
     *
     * @return keyed document count
     */
    public int keyCount() {
        return this.keyCount;
    }

    /**
     * Returns whether any keyed documents are present.
     *
     * @return {@code true} if at least one document has a key
     */
    public boolean hasKeys() {
        return this.keyCount > 0;
    }

    /**
     * Returns whether the local document has a key.
     *
     * @param localDocId local document id
     * @return {@code true} when a key is present
     */
    public boolean hasKey(final int localDocId) {
        return entry(localDocId) != null;
    }

    /**
     * Returns the identity entry for a local document.
     *
     * @param localDocId local document id
     * @return identity entry, or {@code null} when the document has no key
     */
    public Entry entry(final int localDocId) {
        checkLocalDocId(localDocId);
        return this.entriesByLocalDocId[localDocId];
    }

    /**
     * Returns keyed entries ordered by local document id.
     *
     * @return keyed entries
     */
    public Entry[] entriesByLocalDocId() {
        final Entry[] entries = new Entry[this.keyCount];
        int output = 0;
        for (final Entry entry : this.entriesByLocalDocId) {
            if (entry != null) {
                entries[output] = entry;
                output++;
            }
        }
        return entries;
    }

    private void checkLocalDocId(final int localDocId) {
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IndexOutOfBoundsException("localDocId is outside the identity index range: " + localDocId);
        }
    }

    /**
     * One keyed local-document identity entry.
     */
    public static final class Entry {

        private final int localDocId;
        private final String keyPolicyId;
        private final long keyHashHigh;
        private final long keyHashLow;
        private final byte[] normalizedKeyBytes;

        /**
         * Creates a validated identity entry.
         *
         * @param localDocId local document identifier
         * @param keyPolicyId key policy identifier
         * @param keyHashHigh high 64 bits of key hash
         * @param keyHashLow low 64 bits of key hash
         * @param normalizedKeyBytes canonical key bytes
         */
        public Entry(
                final int localDocId,
                final String keyPolicyId,
                final long keyHashHigh,
                final long keyHashLow,
                final byte[] normalizedKeyBytes) {
            if (localDocId < 0) {
                throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
            }
            this.keyHashHigh = keyHashHigh;
            this.keyHashLow = keyHashLow;
            final DocumentKey key = documentKeyFromStoredEvidence(
                    keyPolicyId,
                    normalizedKeyBytes,
                    new TermHash(keyHashHigh, keyHashLow));
            this.localDocId = localDocId;
            this.keyPolicyId = key.keyPolicyId();
            this.normalizedKeyBytes = key.copyNormalizedKeyBytes();
        }

        static Entry fromDocumentKey(final int localDocId, final DocumentKey key) {
            Objects.requireNonNull(key, "key");
            return new Entry(
                    localDocId,
                    key.keyPolicyId(),
                    key.keyHash().high(),
                    key.keyHash().low(),
                    key.copyNormalizedKeyBytes());
        }

        private static DocumentKey documentKeyFromStoredEvidence(
                final String keyPolicyId,
                final byte[] normalizedKeyBytes,
                final TermHash keyHash) {
            if (!DocumentKey.hasDocumentServerBackedIndexingPrefix(normalizedKeyBytes)) {
                return DocumentKey.of(keyPolicyId, normalizedKeyBytes, keyHash);
            }
            final byte[] prefixBytes = DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_PREFIX.getBytes(
                    StandardCharsets.US_ASCII);
            if (normalizedKeyBytes.length != prefixBytes.length
                    + DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH) {
                return DocumentKey.of(keyPolicyId, normalizedKeyBytes, keyHash);
            }
            final String token = new String(
                    normalizedKeyBytes,
                    prefixBytes.length,
                    DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH,
                    StandardCharsets.US_ASCII);
            return DocumentServerBackedIndexingAccess.documentKey(keyPolicyId, token, keyHash);
        }

        Entry withLocalDocId(final int targetLocalDocId) {
            return new Entry(
                    targetLocalDocId,
                    this.keyPolicyId,
                    this.keyHashHigh,
                    this.keyHashLow,
                    this.normalizedKeyBytes);
        }

        /**
         * Returns the local document id.
         *
         * @return local document id
         */
        public int localDocId() {
            return this.localDocId;
        }

        /**
         * Returns the key policy id.
         *
         * @return key policy id
         */
        public String keyPolicyId() {
            return this.keyPolicyId;
        }

        /**
         * Returns the high 64 bits of the key hash.
         *
         * @return high hash word
         */
        public long keyHashHigh() {
            return this.keyHashHigh;
        }

        /**
         * Returns the low 64 bits of the key hash.
         *
         * @return low hash word
         */
        public long keyHashLow() {
            return this.keyHashLow;
        }

        /**
         * Returns a defensive copy of canonical key bytes.
         *
         * @return normalized key bytes
         */
        public byte[] normalizedKeyBytesCopy() {
            return Arrays.copyOf(this.normalizedKeyBytes, this.normalizedKeyBytes.length);
        }

        /**
         * Returns whether this entry's canonical key bytes equal the supplied bytes.
         *
         * <p>The supplied array is not retained. This method avoids allocating a defensive copy
         * when resolver publication validation already owns the requested canonical key bytes.</p>
         *
         * @param requestedNormalizedKeyBytes requested canonical key bytes
         * @return {@code true} if the canonical bytes match
         * @throws NullPointerException if {@code requestedNormalizedKeyBytes} is {@code null}
         */
        public boolean matchesNormalizedKeyBytes(final byte[] requestedNormalizedKeyBytes) {
            Objects.requireNonNull(requestedNormalizedKeyBytes, "requestedNormalizedKeyBytes");
            return Arrays.equals(this.normalizedKeyBytes, requestedNormalizedKeyBytes);
        }

        /**
         * Returns key policy id UTF-8 length for persistence sizing.
         *
         * @return UTF-8 byte length
         */
        public int keyPolicyUtf8Length() {
            return this.keyPolicyId.getBytes(StandardCharsets.UTF_8).length;
        }

        /**
         * Reconstructs a public immutable document key.
         *
         * @return document key
         */
        public DocumentKey toDocumentKey() {
            return documentKeyFromStoredEvidence(
                    this.keyPolicyId,
                    this.normalizedKeyBytes,
                    new TermHash(this.keyHashHigh, this.keyHashLow));
        }
    }
}

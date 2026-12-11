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

package org.egothor.kernel.api.barrel;

import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.lexicon.LocalLexicon;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.posting.PostingDirectory;
import org.egothor.kernel.api.term.FieldTermKey;

/**
 * Provides a read-only view of one published barrel snapshot.
 *
 * <p>A reader is bound to a stable manifest generation. Implementations must not observe in-place
 * posting mutation because published barrel files are immutable. Resource ownership is explicit:
 * callers that acquire a reader are responsible for closing it exactly once after all cursors
 * derived from the reader are no longer used.
 *
 * <p><strong>Thread safety:</strong> implementation-specific. A concrete reader must document
 * whether lookup and cursor creation are safe from multiple concurrent threads. API consumers must
 * not assume thread safety unless the implementation states it.
 */
public interface BarrelReader extends AutoCloseable {

    /**
     * Returns the immutable non-negative barrel identifier associated with this snapshot.
     *
     * @return unique non-negative barrel identifier
     */
    long barrelId();

    /**
     * Returns the read-only numeric posting directory for this barrel snapshot.
     *
     * @return posting directory usable before payload decoding
     */
    PostingDirectory postingDirectory();

    /**
     * Returns the live-document view that every query path must enforce.
     *
     * @return live-document view for this barrel snapshot
     */
    LiveDocsView liveDocs();

    /**
     * Returns the optional local lexicon used for term-enumeration query types.
     *
     * <p>Exact term lookup must not require this lexicon. A reader that does not expose a local
     * lexicon returns {@code null}; query planners must then apply the configured unsupported-query
     * policy for prefix, wildcard, range, or strict collision-verification operations.
     *
     * @return local lexicon, or {@code null} when this barrel does not expose one
     */
    LocalLexicon localLexicon();

    /**
     * Performs an exact numeric posting dictionary lookup for a structural field-term key.
     *
     * <p>The lookup must not enumerate a local lexicon. If the key is absent, the method returns a
     * non-null empty cursor whose first {@link PostingCursor#decodeNext(int[], int[])} call returns
     * {@code 0}. Returning an empty cursor avoids {@link java.util.Optional} allocation in query
     * planning paths while preserving a non-null API contract.
     *
     * @param fieldTermKey structural key composed from a numeric field id and deterministic term
     *        hash
     * @return non-null posting cursor; empty when the key is not present in this barrel
     * @throws NullPointerException if {@code fieldTermKey} is {@code null}
     */
    PostingCursor lookup(FieldTermKey fieldTermKey);

    /**
     * Returns whether the local document has document-key materialization data.
     *
     * <p>This method is a result-materialization operation. Query execution, scoring, liveDocs
     * filtering, prefix expansion, and top-N candidate collection must not call it as a lookup,
     * routing, pruning, or mutation-resolution accelerator.</p>
     *
     * @param localDocId local document identifier in this reader's pinned barrel snapshot
     * @return {@code true} when {@link #documentKey(int)} can return a key
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the reader's document
     *         range
     * @throws UnsupportedOperationException if this reader implementation does not expose public
     *         document-key materialization
     */
    default boolean hasDocumentKey(final int localDocId) {
        throw new UnsupportedOperationException("This barrel reader does not expose document-key materialization.");
    }

    /**
     * Returns the document key for a local document.
     *
     * @param localDocId local document identifier in this reader's pinned barrel snapshot
     * @return immutable document key
     * @throws IllegalStateException if the document has no key
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the reader's document
     *         range
     * @throws UnsupportedOperationException if this reader implementation does not expose public
     *         document-key materialization
     */
    default DocumentKey documentKey(final int localDocId) {
        throw new UnsupportedOperationException("This barrel reader does not expose document-key materialization.");
    }

    /**
     * Returns whether the local document has opaque result metadata.
     *
     * <p>This method is a result-materialization operation and must not be used during posting
     * traversal, scoring, candidate pruning, sorting, routing, or mutation resolution.</p>
     *
     * @param localDocId local document identifier in this reader's pinned barrel snapshot
     * @return {@code true} when {@link #documentMetadata(int)} can return metadata
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the reader's document
     *         range
     * @throws UnsupportedOperationException if this reader implementation does not expose public
     *         document metadata materialization
     */
    default boolean hasDocumentMetadata(final int localDocId) {
        throw new UnsupportedOperationException("This barrel reader does not expose document metadata.");
    }

    /**
     * Returns opaque result metadata for a local document.
     *
     * @param localDocId local document identifier in this reader's pinned barrel snapshot
     * @return immutable document metadata
     * @throws IllegalStateException if the document has no metadata
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the reader's document
     *         range
     * @throws UnsupportedOperationException if this reader implementation does not expose public
     *         document metadata materialization
     */
    default DocumentMetadata documentMetadata(final int localDocId) {
        throw new UnsupportedOperationException("This barrel reader does not expose document metadata.");
    }

    /**
     * Releases resources associated with this snapshot reader.
     *
     * <p>Implementations that own file channels, mapped buffers, native handles, or other closeable
     * resources must release them deterministically. Closing a reader must not mutate published
     * barrel files or invalidate other reader snapshots.
     */
    @Override
    void close();
}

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

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.ingest.ResidentBarrel;

/**
 * Immutable barrel-local source-of-truth document result metadata.
 *
 * <p>This type is resident-internal and package-unexported. It is not a lookup index, routing
 * table, mutation resolver, scoring input, or candidate-pruning structure. Local document
 * identifiers are meaningful only for the owning barrel snapshot.</p>
 */
public final class ResidentDocumentMetadataIndex {

    private static final DocumentMetadata[] EMPTY_METADATA = new DocumentMetadata[0];

    private final int maxDoc;
    private final DocumentMetadata[] metadataByLocalDocId;
    private final int metadataCount;

    private ResidentDocumentMetadataIndex(final int maxDoc, final DocumentMetadata[] metadataByLocalDocId) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (metadataByLocalDocId.length != maxDoc) {
            throw new IllegalArgumentException("metadataByLocalDocId length must equal maxDoc.");
        }
        this.maxDoc = maxDoc;
        this.metadataByLocalDocId = Arrays.copyOf(metadataByLocalDocId, metadataByLocalDocId.length);
        int observedMetadataCount = 0;
        for (final DocumentMetadata metadata : this.metadataByLocalDocId) {
            if (metadata != null) {
                observedMetadataCount++;
            }
        }
        this.metadataCount = observedMetadataCount;
    }

    /**
     * Creates an empty metadata index for a zero-document barrel or a legacy keyed-only barrel.
     *
     * @param maxDoc owner barrel maxDoc
     * @return empty metadata index
     */
    public static ResidentDocumentMetadataIndex empty(final int maxDoc) {
        if (maxDoc == 0) {
            return new ResidentDocumentMetadataIndex(0, EMPTY_METADATA);
        }
        return new ResidentDocumentMetadataIndex(maxDoc, new DocumentMetadata[maxDoc]);
    }

    /**
     * Builds metadata from an in-memory resident barrel.
     *
     * @param barrel source resident barrel
     * @return metadata index
     */
    public static ResidentDocumentMetadataIndex fromBarrel(final ResidentBarrel barrel) {
        Objects.requireNonNull(barrel, "barrel");
        final int maxDoc = barrel.localDocumentCount();
        final DocumentMetadata[] metadata = new DocumentMetadata[maxDoc];
        for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
            if (barrel.hasMetadata(localDocId)) {
                metadata[localDocId] = barrel.metadataAt(localDocId);
            }
        }
        return new ResidentDocumentMetadataIndex(maxDoc, metadata);
    }

    /**
     * Builds metadata from validated persistent entries.
     *
     * @param maxDoc owner barrel maxDoc
     * @param metadata metadata array indexed by local document id
     * @return metadata index
     */
    public static ResidentDocumentMetadataIndex fromLocalDocTable(
            final int maxDoc,
            final DocumentMetadata[] metadata) {
        Objects.requireNonNull(metadata, "metadata");
        return new ResidentDocumentMetadataIndex(maxDoc, metadata);
    }

    /**
     * Rebuilds metadata for a deterministic multi-barrel merge.
     *
     * @param sources source metadata in merge order
     * @param liveDocs source liveDocs in merge order
     * @return merged metadata with dense target local document ids
     */
    public static ResidentDocumentMetadataIndex merge(
            final ResidentDocumentMetadataIndex[] sources,
            final LiveDocsView[] liveDocs) {
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(liveDocs, "liveDocs");
        if (sources.length != liveDocs.length) {
            throw new IllegalArgumentException("sources and liveDocs must have matching lengths.");
        }
        int targetMaxDoc = 0;
        for (int sourceIndex = 0; sourceIndex < sources.length; sourceIndex++) {
            final ResidentDocumentMetadataIndex source =
                    Objects.requireNonNull(sources[sourceIndex], "sources[" + sourceIndex + "]");
            final LiveDocsView sourceLiveDocs = Objects.requireNonNull(liveDocs[sourceIndex], "liveDocs["
                    + sourceIndex + "]");
            if (source.maxDoc() != sourceLiveDocs.maxDoc()) {
                throw new IllegalArgumentException("source metadata maxDoc must match liveDocs maxDoc.");
            }
            targetMaxDoc = Math.addExact(targetMaxDoc, sourceLiveDocs.liveCount());
        }
        final DocumentMetadata[] targetMetadata = new DocumentMetadata[targetMaxDoc];
        int targetLocalDocId = 0;
        for (int sourceIndex = 0; sourceIndex < sources.length; sourceIndex++) {
            final ResidentDocumentMetadataIndex source = sources[sourceIndex];
            final LiveDocsView sourceLiveDocs = liveDocs[sourceIndex];
            for (int sourceLocalDocId = 0; sourceLocalDocId < source.maxDoc(); sourceLocalDocId++) {
                if (sourceLiveDocs.isLive(sourceLocalDocId)) {
                    targetMetadata[targetLocalDocId] = source.metadataOrNull(sourceLocalDocId);
                    targetLocalDocId++;
                }
            }
        }
        return new ResidentDocumentMetadataIndex(targetMaxDoc, targetMetadata);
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
     * Returns the number of local documents carrying metadata.
     *
     * @return metadata document count
     */
    public int metadataCount() {
        return this.metadataCount;
    }

    /**
     * Returns whether the local document carries metadata.
     *
     * @param localDocId local document id
     * @return {@code true} when metadata is present
     */
    public boolean hasMetadata(final int localDocId) {
        return metadataOrNull(localDocId) != null;
    }

    /**
     * Returns metadata for a local document.
     *
     * @param localDocId local document id
     * @return document metadata
     * @throws IllegalStateException if no metadata is present
     */
    public DocumentMetadata metadata(final int localDocId) {
        final DocumentMetadata metadata = metadataOrNull(localDocId);
        if (metadata == null) {
            throw new IllegalStateException("Local document does not carry document metadata.");
        }
        return metadata;
    }

    /**
     * Returns metadata for a local document or {@code null} when absent.
     *
     * @param localDocId local document id
     * @return document metadata or {@code null}
     */
    public DocumentMetadata metadataOrNull(final int localDocId) {
        checkLocalDocId(localDocId);
        return this.metadataByLocalDocId[localDocId];
    }

    /**
     * Returns a defensive copy of the metadata table indexed by local document id.
     *
     * @return metadata table copy
     */
    public DocumentMetadata[] metadataByLocalDocId() {
        return Arrays.copyOf(this.metadataByLocalDocId, this.metadataByLocalDocId.length);
    }

    private void checkLocalDocId(final int localDocId) {
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IndexOutOfBoundsException("localDocId is outside the metadata index range: " + localDocId);
        }
    }
}

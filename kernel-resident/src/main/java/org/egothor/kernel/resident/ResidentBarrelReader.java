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

package org.egothor.kernel.resident;

import java.util.Objects;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.lexicon.LocalLexicon;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.posting.PostingDirectory;
import org.egothor.kernel.api.query.SkipUsagePolicy;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.query.execution.ExecutionFieldLengthView;
import org.egothor.kernel.query.execution.ExecutionPositionAccess;
import org.egothor.kernel.query.execution.ExecutionDocumentFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringBarrelStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionTermEntry;
import org.egothor.kernel.resident.internal.posting.ResidentExecutionPositionAccess;

/**
 * Read-only {@link BarrelReader} adapter for an immutable in-memory resident barrel.
 *
 * <p>The reader builds an immutable primitive encoded posting index when it is constructed. Exact
 * lookup uses the numeric {@link FieldTermKey} components to resolve fixed-width resident slice
 * directory metadata before touching Pack7 payload bytes. No term lexicon is required or exposed by
 * this implementation.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. Each call to
 * {@link #lookup(FieldTermKey)} returns a new stateful cursor that is intended for single-threaded
 * consumption by its caller.</p>
 *
 * <p><strong>Resource ownership:</strong> volatile readers own only heap arrays. Reopened
 * persistent readers may reference file-backed optional accelerators through the pinned manifest
 * state that created them; those resources are released by manifest-state retirement after reader
 * snapshot pins drain, not by closing an individual reader view.</p>
 */
public final class ResidentBarrelReader implements BarrelReader {

    private final ResidentIndexedBarrel indexedBarrel;
    private final LiveDocsView liveDocs;

    /**
     * Creates a reader over an immutable resident barrel with all local documents marked live.
     *
     * @param barrelId non-negative barrel identifier used in search hits
     * @param barrel immutable resident barrel to expose through the reader contract
     * @throws NullPointerException if {@code barrel} is {@code null}
     * @throws IllegalArgumentException if {@code barrelId} is negative
     */
    public ResidentBarrelReader(final long barrelId, final ResidentBarrel barrel) {
        this(new ResidentIndexedBarrel(barrelId, 0L, Objects.requireNonNull(barrel, "barrel")),
                new ResidentAllLiveDocs(barrel.localDocumentCount()));
    }

    ResidentBarrelReader(final long barrelId, final ResidentBarrel barrel, final SchemaSnapshot schemaSnapshot) {
        this(new ResidentIndexedBarrel(
                barrelId,
                0L,
                Objects.requireNonNull(barrel, "barrel"),
                Objects.requireNonNull(schemaSnapshot, "schemaSnapshot")),
                new ResidentAllLiveDocs(barrel.localDocumentCount()));
    }

    /**
     * Creates a reader over a resident barrel with explicit live-doc projection.
     *
     * @param barrelId barrel identifier to expose in reader contract
     * @param barrel source immutable barrel
     * @param liveDocs live-doc projection for visibility filtering
     */
    ResidentBarrelReader(final long barrelId, final ResidentBarrel barrel, final LiveDocsView liveDocs) {
        this(new ResidentIndexedBarrel(barrelId, 0L, Objects.requireNonNull(barrel, "barrel")), liveDocs);
    }

    /**
     * Creates a reader over an indexed barrel with an explicit live-doc view.
     *
     * @param indexedBarrel indexed barrel to read
     * @param liveDocs live-doc filter used by exact lookup and iteration
     */
    ResidentBarrelReader(final ResidentIndexedBarrel indexedBarrel, final LiveDocsView liveDocs) {
        this.indexedBarrel = Objects.requireNonNull(indexedBarrel, "indexedBarrel");
        this.liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
        if (this.liveDocs.maxDoc() != this.indexedBarrel.maxDoc()) {
            throw new IllegalArgumentException("liveDocs maxDoc must match resident barrel document count.");
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long barrelId() {
        return this.indexedBarrel.barrelId();
    }

    /**
     * Returns the resident barrel generation for internal execution adapters.
     *
     * @return non-negative barrel generation
     */
    long barrelGeneration() {
        return this.indexedBarrel.barrelGeneration();
    }

    /**
     * Returns the resident barrel local document count for internal execution adapters.
     *
     * @return non-negative maxDoc
     */
    int maxDoc() {
        return this.indexedBarrel.maxDoc();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PostingDirectory postingDirectory() {
        return this.indexedBarrel.postingDirectory();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LiveDocsView liveDocs() {
        return this.liveDocs;
    }

    /**
     * Returns {@code null} because resident exact lookup does not require a lexicon.
     *
     * @return always {@code null}
     */
    @Override
    public LocalLexicon localLexicon() {
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PostingCursor lookup(final FieldTermKey fieldTermKey) {
        Objects.requireNonNull(fieldTermKey, "fieldTermKey");
        return this.indexedBarrel.postingIndex().cursor(fieldTermKey);
    }

    ExecutionTermEntry bindExecutionTerm(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        return bindExecutionTerm(fieldId, termHashHigh, termHashLow, SkipUsagePolicy.ENABLED_AUTO);
    }

    ExecutionTermEntry bindExecutionTerm(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final SkipUsagePolicy skipUsagePolicy) {
        return this.indexedBarrel.postingIndex().bindTermEntry(
                fieldId,
                termHashHigh,
                termHashLow,
                skipUsagePolicy);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean hasDocumentKey(final int localDocId) {
        checkLocalDocId(localDocId);
        return this.indexedBarrel.identityIndex().hasKey(localDocId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DocumentKey documentKey(final int localDocId) {
        checkLocalDocId(localDocId);
        final org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex.Entry entry =
                this.indexedBarrel.identityIndex().entry(localDocId);
        if (entry == null) {
            throw new IllegalStateException("Local document does not carry a document key.");
        }
        return entry.toDocumentKey();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean hasDocumentMetadata(final int localDocId) {
        checkLocalDocId(localDocId);
        return this.indexedBarrel.postingIndex().metadataIndex().hasMetadata(localDocId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DocumentMetadata documentMetadata(final int localDocId) {
        checkLocalDocId(localDocId);
        return this.indexedBarrel.postingIndex().metadataIndex().metadata(localDocId);
    }

    ExecutionScoringFieldStatistics scoringFieldStatistics(final int fieldId) {
        return this.indexedBarrel.scoringStatistics().fieldStatistics(fieldId);
    }

    ExecutionScoringBarrelStatistics scoringBarrelStatistics() {
        return this.indexedBarrel.scoringStatistics().barrelStatistics();
    }

    ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
        return this.indexedBarrel.scoringStatistics().documentFieldStatistics(fieldId);
    }

    boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
        return this.indexedBarrel.scoringStatistics().bindFieldLengthView(fieldId, target);
    }

    long termDocumentFrequency(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        return this.indexedBarrel.scoringStatistics().termDocumentFrequency(fieldId, termHashHigh, termHashLow);
    }

    ExecutionPositionAccess openPositionAccess(final int barrelOrdinal) {
        return new ResidentExecutionPositionAccess(
                barrelOrdinal,
                this.indexedBarrel.postingIndex(),
                this.indexedBarrel.externalPositionRecordReaderFactory());
    }

    /**
     * Closes this reader view.
     *
     * <p>The method is intentionally idempotent and does not invalidate existing cursors. File-backed
     * optional accelerator resources, when present, are owned by the manifest state rather than by
     * individual reader adapters.</p>
     */
    @Override
    public void close() {
        // Resource ownership belongs to the immutable manifest state.
    }

    private void checkLocalDocId(final int localDocId) {
        if (localDocId < 0 || localDocId >= this.indexedBarrel.maxDoc()) {
            throw new IndexOutOfBoundsException("localDocId is outside the reader document range: " + localDocId);
        }
    }
}

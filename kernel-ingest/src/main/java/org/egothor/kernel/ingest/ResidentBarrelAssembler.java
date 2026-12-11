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

package org.egothor.kernel.ingest;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;

/**
 * Mutable assembler for one unpublished resident in-memory barrel.
 *
 * <p>The assembler accepts immutable {@link PreparedIngestDocument} instances, assigns dense local
 * document identifiers, builds a primitive local term catalogue, and appends occurrence evidence to
 * primitive arrays. It is a resident build artifact only; it does not write barrel files and does
 * not plan posting-page or codec-frame layouts.</p>
 *
 * <p>Document addition is capacity-atomic: if {@link #tryAdd(PreparedIngestDocument)} reports
 * {@link BarrelAddStatus#WOULD_EXCEED_CAPACITY}, the assembler state is unchanged.</p>
 *
 * <p><strong>Lifecycle and ownership:</strong> an assembler is mutable until {@link #seal()} is
 * called. Added documents remain caller-owned immutable snapshots; their primitive evidence is
 * copied into assembler-owned arrays and canonical evidence is materialized into the assembler's
 * owned evidence arena. Sealing creates exact arrays for the resident barrel and transfers those
 * package-internal snapshots to the immutable barrel. After sealing, further additions return
 * {@link BarrelAddStatus#SEALED}.</p>
 *
 * <p><strong>Thread safety:</strong> instances are not thread-safe. A single build thread must own
 * an assembler until seal. The sealed {@link ResidentBarrel} returned by this type is immutable and
 * safe for concurrent readers.</p>
 *
 * <p><strong>Performance:</strong> the assembler uses primitive append-only arrays and primitive
 * term tables. It performs no analyzer runtime dispatch and does not make exact lookup depend on
 * canonical evidence or local lexicons.</p>
 */
public final class ResidentBarrelAssembler {

    private final ResidentBarrelConfig config;
    private final PrimitiveTermTable terms;
    private final PrimitiveTermTable documentTermScratch;
    private final CanonicalTermEvidenceBuilder canonicalTermEvidence;
    private int docs;
    private DocumentKey[] documentKeys;
    private DocumentMetadata[] metadata;
    private int occurrenceCount;
    private int[] occurrenceTerms;
    private int[] occurrenceDocs;
    private int[] positions;
    private int[] positionLengths;
    private int[] kinds;
    private int[] groups;
    private int[] alternativeIndexes;
    private int[] alternativeCounts;
    private int[] weights;
    private int[] semantics;
    private int lengthCount;
    private int[] lengthDocs;
    private int[] lengthFields;
    private int[] lengths;
    private boolean sealed;
    private ResidentBarrel sealedBarrel;

    /**
     * Creates an assembler with configured capacities.
     *
     * @param config resident barrel capacity configuration
     * @throws NullPointerException if {@code config} is {@code null}
     */
    public ResidentBarrelAssembler(final ResidentBarrelConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        this.terms = new PrimitiveTermTable(Math.min(config.maxUniqueTerms(), 1024));
        this.documentTermScratch = new PrimitiveTermTable(Math.min(config.maxUniqueTerms(), 1024));
        this.canonicalTermEvidence = new CanonicalTermEvidenceBuilder(Math.min(config.maxUniqueTerms(), 1024), 4096);
        final int occurrenceCapacity = (int) Math.min(Math.max(16L, config.maxOccurrences()), 4096L);
        this.occurrenceTerms = new int[occurrenceCapacity];
        this.occurrenceDocs = new int[occurrenceCapacity];
        this.positions = new int[occurrenceCapacity];
        this.positionLengths = new int[occurrenceCapacity];
        this.kinds = new int[occurrenceCapacity];
        this.groups = new int[occurrenceCapacity];
        this.alternativeIndexes = new int[occurrenceCapacity];
        this.alternativeCounts = new int[occurrenceCapacity];
        this.weights = new int[occurrenceCapacity];
        this.semantics = new int[occurrenceCapacity];
        this.documentKeys = new DocumentKey[Math.min(config.maxDocuments(), 16)];
        this.metadata = new DocumentMetadata[Math.min(config.maxDocuments(), 16)];
        this.lengthDocs = new int[16];
        this.lengthFields = new int[16];
        this.lengths = new int[16];
    }

    /**
     * Attempts to add a prepared document to this assembler.
     *
     * @param document prepared document to add
     * @return add result containing status and local document identifier when accepted
     * @throws NullPointerException if {@code document} is {@code null}
     */
    public BarrelAddResult tryAdd(final PreparedIngestDocument document) {
        Objects.requireNonNull(document, "document");
        if (this.sealed) {
            return new BarrelAddResult(BarrelAddStatus.SEALED, -1);
        }
        if (this.docs >= this.config.maxDocuments()
                || (long) this.occurrenceCount + document.occurrenceCount() > this.config.maxOccurrences()) {
            return new BarrelAddResult(BarrelAddStatus.WOULD_EXCEED_CAPACITY, -1);
        }
        final int newTerms = countNewTerms(document);
        if (this.terms.size() + newTerms > this.config.maxUniqueTerms()) {
            return new BarrelAddResult(BarrelAddStatus.WOULD_EXCEED_CAPACITY, -1);
        }
        final int newEvidence = this.canonicalTermEvidence.countNewEvidence(document);
        if (this.canonicalTermEvidence.count() + newEvidence > this.config.maxUniqueTerms()) {
            return new BarrelAddResult(BarrelAddStatus.WOULD_EXCEED_CAPACITY, -1);
        }
        final int localDocId = this.docs;
        append(document, localDocId);
        this.docs++;
        return new BarrelAddResult(BarrelAddStatus.ADDED, localDocId);
    }

    /**
     * Returns the number of accepted local documents.
     *
     * @return non-negative local document count
     */
    public int localDocumentCount() {
        return this.docs;
    }

    /**
     * Returns the number of retained lexical occurrences.
     *
     * @return non-negative occurrence count
     */
    public int occurrenceCount() {
        return this.occurrenceCount;
    }

    /**
     * Returns the number of distinct structural field-term keys retained by this assembler.
     *
     * @return non-negative unique term count
     */
    public int uniqueTermCount() {
        return this.terms.size();
    }

    /**
     * Seals the assembler and returns an immutable resident barrel.
     *
     * @return immutable resident barrel
     */
    public ResidentBarrel seal() {
        if (this.sealedBarrel != null) {
            return this.sealedBarrel;
        }
        this.sealed = true;
        this.sealedBarrel = ResidentBarrel.fromOwnedArrays(
                this.docs,
                Arrays.copyOf(this.documentKeys, this.docs),
                Arrays.copyOf(this.metadata, this.docs),
                this.terms.size(),
                this.occurrenceCount,
                this.terms.copyFields(),
                this.terms.copyHighs(),
                this.terms.copyLows(),
                Arrays.copyOf(this.occurrenceTerms, this.occurrenceCount),
                Arrays.copyOf(this.occurrenceDocs, this.occurrenceCount),
                Arrays.copyOf(this.positions, this.occurrenceCount),
                Arrays.copyOf(this.positionLengths, this.occurrenceCount),
                Arrays.copyOf(this.kinds, this.occurrenceCount),
                Arrays.copyOf(this.groups, this.occurrenceCount),
                Arrays.copyOf(this.alternativeIndexes, this.occurrenceCount),
                Arrays.copyOf(this.alternativeCounts, this.occurrenceCount),
                Arrays.copyOf(this.weights, this.occurrenceCount),
                Arrays.copyOf(this.semantics, this.occurrenceCount),
                Arrays.copyOf(this.lengthDocs, this.lengthCount),
                Arrays.copyOf(this.lengthFields, this.lengthCount),
                Arrays.copyOf(this.lengths, this.lengthCount),
                this.canonicalTermEvidence.snapshot());
        return this.sealedBarrel;
    }

    private int countNewTerms(final PreparedIngestDocument document) {
        this.documentTermScratch.clear();
        int added = 0;
        final int occurrenceTotal = document.occurrenceCount();
        for (int index = 0; index < occurrenceTotal; index++) {
            final int fieldId = document.fieldIdAt(index);
            final long high = document.termHashHighAt(index);
            final long low = document.termHashLowAt(index);
            if (this.terms.find(fieldId, high, low) >= 0) {
                continue;
            }
            if (this.documentTermScratch.find(fieldId, high, low) >= 0) {
                continue;
            }
            if (this.documentTermScratch.findOrAdd(fieldId, high, low, occurrenceTotal) < 0) {
                throw new IllegalStateException("Document term scratch capacity was exceeded.");
            }
            added++;
        }
        return added;
    }

    private void append(final PreparedIngestDocument document, final int localDocId) {
        ensureDocuments(localDocId + 1);
        if (document.hasDocumentKey()) {
            this.documentKeys[localDocId] = document.documentKey();
        }
        if (document.hasMetadata()) {
            this.metadata[localDocId] = document.metadata();
        }
        ensureOccurrences(this.occurrenceCount + document.occurrenceCount());
        for (int index = 0; index < document.occurrenceCount(); index++) {
            final int termOrdinal = this.terms.findOrAdd(
                    document.fieldIdAt(index),
                    document.termHashHighAt(index),
                    document.termHashLowAt(index),
                    this.config.maxUniqueTerms());
            if (termOrdinal < 0) {
                throw new IllegalStateException("Term capacity was exceeded after preflight validation.");
            }
            this.occurrenceTerms[this.occurrenceCount] = termOrdinal;
            this.occurrenceDocs[this.occurrenceCount] = localDocId;
            this.positions[this.occurrenceCount] = document.positionAt(index);
            this.positionLengths[this.occurrenceCount] = document.positionLengthAt(index);
            this.kinds[this.occurrenceCount] = document.variantKindAt(index);
            this.groups[this.occurrenceCount] = document.variantGroupIdAt(index);
            this.alternativeIndexes[this.occurrenceCount] = document.alternativeIndexAt(index);
            this.alternativeCounts[this.occurrenceCount] = document.alternativeCountAt(index);
            this.weights[this.occurrenceCount] = document.evidenceWeightAt(index);
            this.semantics[this.occurrenceCount] = document.weightSemanticsAt(index);
            this.occurrenceCount++;
        }
        ensureLengths(this.lengthCount + document.fieldLengthCount());
        for (int index = 0; index < document.fieldLengthCount(); index++) {
            this.lengthDocs[this.lengthCount] = localDocId;
            this.lengthFields[this.lengthCount] = document.lengthFieldIdAt(index);
            this.lengths[this.lengthCount] = document.fieldLengthAt(index);
            this.lengthCount++;
        }
        this.canonicalTermEvidence.addFrom(document);
    }

    private void ensureDocuments(final int required) {
        if (required <= this.documentKeys.length) {
            return;
        }
        int capacity = this.documentKeys.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.documentKeys = Arrays.copyOf(this.documentKeys, capacity);
        this.metadata = Arrays.copyOf(this.metadata, capacity);
    }

    private void ensureOccurrences(final int required) {
        if (required <= this.occurrenceTerms.length) {
            return;
        }
        int capacity = this.occurrenceTerms.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.occurrenceTerms = Arrays.copyOf(this.occurrenceTerms, capacity);
        this.occurrenceDocs = Arrays.copyOf(this.occurrenceDocs, capacity);
        this.positions = Arrays.copyOf(this.positions, capacity);
        this.positionLengths = Arrays.copyOf(this.positionLengths, capacity);
        this.kinds = Arrays.copyOf(this.kinds, capacity);
        this.groups = Arrays.copyOf(this.groups, capacity);
        this.alternativeIndexes = Arrays.copyOf(this.alternativeIndexes, capacity);
        this.alternativeCounts = Arrays.copyOf(this.alternativeCounts, capacity);
        this.weights = Arrays.copyOf(this.weights, capacity);
        this.semantics = Arrays.copyOf(this.semantics, capacity);
    }

    private void ensureLengths(final int required) {
        if (required <= this.lengthDocs.length) {
            return;
        }
        int capacity = this.lengthDocs.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.lengthDocs = Arrays.copyOf(this.lengthDocs, capacity);
        this.lengthFields = Arrays.copyOf(this.lengthFields, capacity);
        this.lengths = Arrays.copyOf(this.lengths, capacity);
    }
}

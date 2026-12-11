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
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;

/**
 * Immutable resident in-memory barrel assembled from prepared ingestion documents.
 *
 * <p>The resident barrel is an unpublished build artifact. It stores primitive arrays containing
 * local document identifiers, structural field-term keys, target positions, compact integer evidence
 * weights, and target-field lengths. It intentionally does not define query execution, posting-page
 * physical layout, codec-frame boundaries, or on-disk serialization.</p>
 *
 * <p><strong>Lifecycle and ownership:</strong> instances are produced by
 * {@link ResidentBarrelAssembler#seal()} after document addition is complete. The barrel owns its
 * primitive arrays, document-key array, term lookup table, and canonical evidence snapshot; callers
 * cannot mutate those arrays through this API. Package-internal owned-array construction is used
 * only at seal boundaries where the assembler has already created exact immutable snapshots.</p>
 *
 * <p><strong>Thread safety:</strong> a resident barrel is immutable after construction and is safe
 * for concurrent readers. It performs no lazy mutation during lookup or accessor calls. Accessors
 * return primitive values or explicit caller-requested copies for canonical bytes.</p>
 *
 * <p><strong>Performance:</strong> this type is an in-memory build and validation surface. Exact
 * term lookup uses numeric {@code (fieldId, termHashHigh, termHashLow)} keys and does not require
 * local lexicon or canonical term evidence materialization.</p>
 */
public final class ResidentBarrel {

    private final int docs;
    private final DocumentKey[] documentKeys;
    private final DocumentMetadata[] metadata;
    private final int terms;
    private final int occurrences;
    private final int[] termFields;
    private final long[] highs;
    private final long[] lows;
    private final int[] occurrenceTerms;
    private final int[] occurrenceDocs;
    private final int[] positions;
    private final int[] positionLengths;
    private final int[] kinds;
    private final int[] groups;
    private final int[] alternativeIndexes;
    private final int[] alternativeCounts;
    private final int[] weights;
    private final int[] semantics;
    private final int[] lengthDocs;
    private final int[] lengthFields;
    private final int[] lengths;
    private final CanonicalTermEvidenceSnapshot canonicalTermEvidence;
    private final PrimitiveTermTable lookup;

    ResidentBarrel(
            final int docs,
            final DocumentKey[] documentKeys,
            final DocumentMetadata[] metadata,
            final int terms,
            final int occurrences,
            final int[] termFields,
            final long[] highs,
            final long[] lows,
            final int[] occurrenceTerms,
            final int[] occurrenceDocs,
            final int[] positions,
            final int[] positionLengths,
            final int[] kinds,
            final int[] groups,
            final int[] alternativeIndexes,
            final int[] alternativeCounts,
            final int[] weights,
            final int[] semantics,
            final int[] lengthDocs,
            final int[] lengthFields,
            final int[] lengths,
            final CanonicalTermEvidenceSnapshot canonicalTermEvidence) {
        this(
                docs,
                documentKeys,
                metadata,
                terms,
                occurrences,
                termFields,
                highs,
                lows,
                occurrenceTerms,
                occurrenceDocs,
                positions,
                positionLengths,
                kinds,
                groups,
                alternativeIndexes,
                alternativeCounts,
                weights,
                semantics,
                lengthDocs,
                lengthFields,
                lengths,
                canonicalTermEvidence,
                true);
    }

    static ResidentBarrel fromOwnedArrays(
            final int docs,
            final DocumentKey[] documentKeys,
            final DocumentMetadata[] metadata,
            final int terms,
            final int occurrences,
            final int[] termFields,
            final long[] highs,
            final long[] lows,
            final int[] occurrenceTerms,
            final int[] occurrenceDocs,
            final int[] positions,
            final int[] positionLengths,
            final int[] kinds,
            final int[] groups,
            final int[] alternativeIndexes,
            final int[] alternativeCounts,
            final int[] weights,
            final int[] semantics,
            final int[] lengthDocs,
            final int[] lengthFields,
            final int[] lengths,
            final CanonicalTermEvidenceSnapshot canonicalTermEvidence) {
        return new ResidentBarrel(
                docs,
                documentKeys,
                metadata,
                terms,
                occurrences,
                termFields,
                highs,
                lows,
                occurrenceTerms,
                occurrenceDocs,
                positions,
                positionLengths,
                kinds,
                groups,
                alternativeIndexes,
                alternativeCounts,
                weights,
                semantics,
                lengthDocs,
                lengthFields,
                lengths,
                canonicalTermEvidence,
                false);
    }

    private ResidentBarrel(
            final int docs,
            final DocumentKey[] documentKeys,
            final DocumentMetadata[] metadata,
            final int terms,
            final int occurrences,
            final int[] termFields,
            final long[] highs,
            final long[] lows,
            final int[] occurrenceTerms,
            final int[] occurrenceDocs,
            final int[] positions,
            final int[] positionLengths,
            final int[] kinds,
            final int[] groups,
            final int[] alternativeIndexes,
            final int[] alternativeCounts,
            final int[] weights,
            final int[] semantics,
            final int[] lengthDocs,
            final int[] lengthFields,
            final int[] lengths,
            final CanonicalTermEvidenceSnapshot canonicalTermEvidence,
            final boolean copyArrays) {
        if (docs < 0) {
            throw new IllegalArgumentException("docs must be non-negative: " + docs);
        }
        if (terms < 0) {
            throw new IllegalArgumentException("terms must be non-negative: " + terms);
        }
        if (occurrences < 0) {
            throw new IllegalArgumentException("occurrences must be non-negative: " + occurrences);
        }
        this.docs = docs;
        this.documentKeys = ownedOrCopyDocumentKeys(documentKeys, docs, copyArrays);
        this.metadata = ownedOrCopyMetadata(metadata, docs, copyArrays);
        validateMaterialization();
        this.terms = terms;
        this.occurrences = occurrences;
        this.termFields = ownedOrCopy(termFields, terms, "termFields", copyArrays);
        this.highs = ownedOrCopy(highs, terms, "highs", copyArrays);
        this.lows = ownedOrCopy(lows, terms, "lows", copyArrays);
        this.occurrenceTerms = ownedOrCopy(occurrenceTerms, occurrences, "occurrenceTerms", copyArrays);
        this.occurrenceDocs = ownedOrCopy(occurrenceDocs, occurrences, "occurrenceDocs", copyArrays);
        this.positions = ownedOrCopy(positions, occurrences, "positions", copyArrays);
        this.positionLengths = ownedOrCopy(positionLengths, occurrences, "positionLengths", copyArrays);
        this.kinds = ownedOrCopy(kinds, occurrences, "kinds", copyArrays);
        this.groups = ownedOrCopy(groups, occurrences, "groups", copyArrays);
        this.alternativeIndexes = ownedOrCopy(alternativeIndexes, occurrences, "alternativeIndexes", copyArrays);
        this.alternativeCounts = ownedOrCopy(alternativeCounts, occurrences, "alternativeCounts", copyArrays);
        this.weights = ownedOrCopy(weights, occurrences, "weights", copyArrays);
        this.semantics = ownedOrCopy(semantics, occurrences, "semantics", copyArrays);
        this.lengthDocs = ownedOrCopy(lengthDocs, "lengthDocs", copyArrays);
        this.lengthFields = ownedOrCopy(lengthFields, "lengthFields", copyArrays);
        this.lengths = ownedOrCopy(lengths, "lengths", copyArrays);
        this.canonicalTermEvidence = Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
        if (this.lengthDocs.length != this.lengthFields.length || this.lengthDocs.length != this.lengths.length) {
            throw new IllegalArgumentException("Field-length arrays must have identical length.");
        }
        validateFieldLengths();
        sortFieldLengths(this.lengthDocs, this.lengthFields, this.lengths);
        this.lookup = new PrimitiveTermTable(Math.max(4, terms));
        for (int index = 0; index < terms; index++) {
            this.lookup.findOrAdd(this.termFields[index], this.highs[index], this.lows[index], terms);
        }
    }

    /**
     * Returns the number of local documents in this resident barrel.
     *
     * @return non-negative local document count
     */
    public int localDocumentCount() {
        return this.docs;
    }

    /**
     * Returns whether the local document has attached document-key metadata.
     *
     * @param localDocId local document identifier
     * @return {@code true} when a document key is present
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the barrel document range
     */
    public boolean hasDocumentKey(final int localDocId) {
        checkLocalDocId(localDocId);
        return this.documentKeys[localDocId] != null;
    }

    /**
     * Returns the document key attached to the local document.
     *
     * @param localDocId local document identifier
     * @return document key
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the barrel document range
     * @throws IllegalStateException if the local document has no key
     */
    public DocumentKey documentKeyAt(final int localDocId) {
        checkLocalDocId(localDocId);
        final DocumentKey key = this.documentKeys[localDocId];
        if (key == null) {
            throw new IllegalStateException("Local document does not carry a document key.");
        }
        return key;
    }

    /**
     * Returns whether the local document has attached result metadata.
     *
     * @param localDocId local document identifier
     * @return {@code true} when metadata is present
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the barrel document range
     */
    public boolean hasMetadata(final int localDocId) {
        checkLocalDocId(localDocId);
        return this.metadata[localDocId] != null;
    }

    /**
     * Returns the result metadata attached to the local document.
     *
     * @param localDocId local document identifier
     * @return document metadata
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the barrel document range
     * @throws IllegalStateException if the local document has no metadata
     */
    public DocumentMetadata metadataAt(final int localDocId) {
        checkLocalDocId(localDocId);
        final DocumentMetadata value = this.metadata[localDocId];
        if (value == null) {
            throw new IllegalStateException("Local document does not carry document metadata.");
        }
        return value;
    }

    /**
     * Returns the number of distinct structural field-term keys in the local term catalogue.
     *
     * @return non-negative unique term count
     */
    public int uniqueTermCount() {
        return this.terms;
    }

    /**
     * Returns the number of retained lexical occurrences.
     *
     * @return non-negative occurrence count
     */
    public int occurrenceCount() {
        return this.occurrences;
    }

    /**
     * Looks up a local term ordinal by structural field-term key.
     *
     * @param fieldId non-negative target field identifier
     * @param high high 64 bits of the deterministic term hash
     * @param low low 64 bits of the deterministic term hash
     * @return non-negative local term ordinal, or {@code -1} when absent
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public int termOrdinal(final int fieldId, final long high, final long low) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        return this.lookup.find(fieldId, high, low);
    }

    /**
     * Returns the schema field identifier component for a resident-local term ordinal.
     *
     * <p>The supplied ordinal is local to this immutable resident barrel instance. It is not a
     * persistent term identity, is not stable across different barrels or rebuilds, and must not be
     * used as physical routing metadata. Callers that need deterministic structural ordering should
     * compare the returned field identifier together with {@link #termHashHighAt(int)} and
     * {@link #termHashLowAt(int)}.</p>
     *
     * <p>This method returns a primitive value and does not expose the internal term catalogue arrays.
     * The operation performs a bounds check and then reads one array element.</p>
     *
     * @param termOrdinal resident-local ordinal in the range {@code [0, uniqueTermCount())}
     * @return non-negative schema field identifier stored for the term ordinal
     * @throws IndexOutOfBoundsException if {@code termOrdinal} is outside the resident term range
     */
    public int termFieldIdAt(final int termOrdinal) {
        checkTermOrdinal(termOrdinal);
        return this.termFields[termOrdinal];
    }

    /**
     * Returns the high 64 bits of the deterministic term hash for a resident-local term ordinal.
     *
     * <p>The supplied ordinal is local to this immutable resident barrel instance. It is a transient
     * catalogue position, not a persistent term identity and not a stable value across barrels,
     * rebuilds, or future layout planning. The persistent structural identity remains the tuple
     * {@code (fieldId, termHashHigh, termHashLow)}.</p>
     *
     * <p>This method returns a primitive value and does not expose the internal term catalogue arrays.
     * The operation performs a bounds check and then reads one array element.</p>
     *
     * @param termOrdinal resident-local ordinal in the range {@code [0, uniqueTermCount())}
     * @return high 64 bits of the deterministic term hash stored for the term ordinal
     * @throws IndexOutOfBoundsException if {@code termOrdinal} is outside the resident term range
     */
    public long termHashHighAt(final int termOrdinal) {
        checkTermOrdinal(termOrdinal);
        return this.highs[termOrdinal];
    }

    /**
     * Returns the low 64 bits of the deterministic term hash for a resident-local term ordinal.
     *
     * <p>The supplied ordinal is local to this immutable resident barrel instance. It is a transient
     * catalogue position, not a persistent term identity and not a stable value across barrels,
     * rebuilds, or future layout planning. The persistent structural identity remains the tuple
     * {@code (fieldId, termHashHigh, termHashLow)}.</p>
     *
     * <p>This method returns a primitive value and does not expose the internal term catalogue arrays.
     * The operation performs a bounds check and then reads one array element.</p>
     *
     * @param termOrdinal resident-local ordinal in the range {@code [0, uniqueTermCount())}
     * @return low 64 bits of the deterministic term hash stored for the term ordinal
     * @throws IndexOutOfBoundsException if {@code termOrdinal} is outside the resident term range
     */
    public long termHashLowAt(final int termOrdinal) {
        checkTermOrdinal(termOrdinal);
        return this.lows[termOrdinal];
    }

    /**
     * Returns the local term ordinal referenced by an occurrence.
     *
     * @param index occurrence index
     * @return local term ordinal
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int occurrenceTermOrdinalAt(final int index) {
        checkOccurrence(index);
        return this.occurrenceTerms[index];
    }

    /**
     * Returns the local document identifier referenced by an occurrence.
     *
     * @param index occurrence index
     * @return local document identifier
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int occurrenceLocalDocIdAt(final int index) {
        checkOccurrence(index);
        return this.occurrenceDocs[index];
    }

    /**
     * Returns the target position recorded for an occurrence.
     *
     * @param index occurrence index
     * @return non-negative target position
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int positionAt(final int index) {
        checkOccurrence(index);
        return this.positions[index];
    }

    int positionLengthAt(final int index) {
        checkOccurrence(index);
        return this.positionLengths[index];
    }

    /**
     * Returns the compact lexical variant kind ordinal recorded for an occurrence.
     *
     * @param index occurrence index
     * @return ordinal of {@link LexicalVariantKind}
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int variantKindAt(final int index) {
        checkOccurrence(index);
        return this.kinds[index];
    }

    /**
     * Returns the lexical variant group identifier recorded for an occurrence.
     *
     * @param index occurrence index
     * @return non-negative variant group identifier
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int variantGroupIdAt(final int index) {
        checkOccurrence(index);
        return this.groups[index];
    }

    int sourceOrdinalAt(final int index) {
        checkOccurrence(index);
        return this.groups[index];
    }

    int alternativeIndexAt(final int index) {
        checkOccurrence(index);
        return this.alternativeIndexes[index];
    }

    int alternativeCountAt(final int index) {
        checkOccurrence(index);
        return this.alternativeCounts[index];
    }

    /**
     * Returns the compact integer evidence weight recorded for an occurrence.
     *
     * @param index occurrence index
     * @return positive compact evidence weight
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int evidenceWeightAt(final int index) {
        checkOccurrence(index);
        return this.weights[index];
    }

    /**
     * Returns the compact weight semantics ordinal recorded for an occurrence.
     *
     * @param index occurrence index
     * @return ordinal of {@link WeightSemantics}
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int weightSemanticsAt(final int index) {
        checkOccurrence(index);
        return this.semantics[index];
    }

    /**
     * Returns the measured field length for a local document and target field.
     *
     * @param localDocId local document identifier in this resident barrel
     * @param fieldId non-negative target field identifier
     * @return non-negative measured field length, or {@code 0} when no value was recorded
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the document range
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public int fieldLength(final int localDocId, final int fieldId) {
        checkLocalDocId(localDocId);
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        int low = 0;
        int high = this.lengths.length - 1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int comparison = compareEntry(
                    this.lengthDocs[middle],
                    this.lengthFields[middle],
                    localDocId,
                    fieldId);
            if (comparison < 0) {
                low = middle + 1;
            } else if (comparison > 0) {
                high = middle - 1;
            } else {
                return this.lengths[middle];
            }
        }
        return 0;
    }

    /**
     * Returns the number of canonical normalized term evidence entries retained by this barrel.
     *
     * <p>B8b2 retains entries only for field/analyzer scopes whose build-time
     * {@link CanonicalTermEvidenceMode} requires lazy prefix lexicon rebuild evidence. Exact-only
     * fields and ordinary exact lookup do not require this evidence. Entries are deterministically
     * ordered by field id, analyzer id, unsigned lexicographic canonical term bytes, and term hash.
     * The method reads immutable heap metadata and does not allocate.</p>
     *
     * @return non-negative canonical term evidence entry count
     */
    public int canonicalTermEvidenceCount() {
        return this.canonicalTermEvidence.count();
    }

    /**
     * Returns the target field id for a canonical term evidence entry.
     *
     * @param evidenceIndex evidence entry index in the range
     *        {@code [0, canonicalTermEvidenceCount())}
     * @return non-negative target field identifier
     * @throws IndexOutOfBoundsException if {@code evidenceIndex} is outside the evidence range
     */
    public int canonicalTermEvidenceFieldIdAt(final int evidenceIndex) {
        return this.canonicalTermEvidence.fieldIdAt(evidenceIndex);
    }

    /**
     * Returns the full analyzer id for a canonical term evidence entry.
     *
     * @param evidenceIndex evidence entry index in the range
     *        {@code [0, canonicalTermEvidenceCount())}
     * @return full deterministic analyzer identifier
     * @throws IndexOutOfBoundsException if {@code evidenceIndex} is outside the evidence range
     */
    public AnalyzerId canonicalTermEvidenceAnalyzerIdAt(final int evidenceIndex) {
        return this.canonicalTermEvidence.analyzerIdAt(evidenceIndex);
    }

    /**
     * Returns the high 64 bits of the term hash recorded for a canonical evidence entry.
     *
     * @param evidenceIndex evidence entry index in the range
     *        {@code [0, canonicalTermEvidenceCount())}
     * @return high 64 bits of the deterministic term hash
     * @throws IndexOutOfBoundsException if {@code evidenceIndex} is outside the evidence range
     */
    public long canonicalTermEvidenceHashHighAt(final int evidenceIndex) {
        return this.canonicalTermEvidence.hashHighAt(evidenceIndex);
    }

    /**
     * Returns the low 64 bits of the term hash recorded for a canonical evidence entry.
     *
     * @param evidenceIndex evidence entry index in the range
     *        {@code [0, canonicalTermEvidenceCount())}
     * @return low 64 bits of the deterministic term hash
     * @throws IndexOutOfBoundsException if {@code evidenceIndex} is outside the evidence range
     */
    public long canonicalTermEvidenceHashLowAt(final int evidenceIndex) {
        return this.canonicalTermEvidence.hashLowAt(evidenceIndex);
    }

    /**
     * Returns the canonical normalized byte length for an evidence entry.
     *
     * @param evidenceIndex evidence entry index in the range
     *        {@code [0, canonicalTermEvidenceCount())}
     * @return positive canonical normalized term byte length
     * @throws IndexOutOfBoundsException if {@code evidenceIndex} is outside the evidence range
     */
    public int canonicalTermEvidenceByteLengthAt(final int evidenceIndex) {
        return this.canonicalTermEvidence.byteLengthAt(evidenceIndex);
    }

    /**
     * Copies canonical normalized term bytes for an evidence entry into a caller-owned buffer.
     *
     * <p>The resident barrel never exposes its internal byte arena. Callers that need to compare or
     * materialize term bytes supply their own destination buffer. This method is intended for
     * deterministic tests and future internal lexicon-cursor construction; exact query execution
     * must continue to use numeric {@code FieldTermKey} lookup.</p>
     *
     * @param evidenceIndex evidence entry index in the range
     *        {@code [0, canonicalTermEvidenceCount())}
     * @param destination caller-owned destination byte array
     * @param offset first byte offset in {@code destination}
     * @return number of bytes copied
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if {@code evidenceIndex} or {@code offset} is invalid, or
     *         if the destination does not have enough remaining capacity
     */
    public int copyCanonicalTermEvidenceBytes(
            final int evidenceIndex,
            final byte[] destination,
            final int offset) {
        return this.canonicalTermEvidence.copyBytes(evidenceIndex, destination, offset);
    }

    private void checkOccurrence(final int index) {
        if (index < 0 || index >= this.occurrences) {
            throw new IndexOutOfBoundsException("Occurrence index is outside the barrel range: " + index);
        }
    }

    private void checkLocalDocId(final int localDocId) {
        if (localDocId < 0 || localDocId >= this.docs) {
            throw new IndexOutOfBoundsException("localDocId is outside the barrel document range: " + localDocId);
        }
    }

    private void checkTermOrdinal(final int termOrdinal) {
        if (termOrdinal < 0 || termOrdinal >= this.terms) {
            throw new IndexOutOfBoundsException("Term ordinal is outside the resident term range: " + termOrdinal);
        }
    }

    private void validateFieldLengths() {
        for (int index = 0; index < this.lengths.length; index++) {
            if (this.lengthDocs[index] < 0 || this.lengthDocs[index] >= this.docs
                    || this.lengthFields[index] < 0 || this.lengths[index] < 0) {
                throw new IllegalArgumentException(
                        "Field-length entry contains invalid primitive evidence at index " + index + '.');
            }
        }
    }

    private void validateMaterialization() {
        for (int localDocId = 0; localDocId < this.docs; localDocId++) {
            if (this.documentKeys[localDocId] == null && this.metadata[localDocId] == null) {
                throw new IllegalArgumentException(
                        "Local document must carry a document key, document metadata, or both.");
            }
        }
    }

    private static int[] ownedOrCopy(
            final int[] values,
            final int length,
            final String name,
            final boolean copyArrays) {
        Objects.requireNonNull(values, name);
        if (values.length != length) {
            throw new IllegalArgumentException(name + " length mismatch.");
        }
        return copyArrays ? Arrays.copyOf(values, length) : values;
    }

    private static int[] ownedOrCopy(final int[] values, final String name, final boolean copyArrays) {
        Objects.requireNonNull(values, name);
        return copyArrays ? values.clone() : values;
    }

    private static long[] ownedOrCopy(
            final long[] values,
            final int length,
            final String name,
            final boolean copyArrays) {
        Objects.requireNonNull(values, name);
        if (values.length != length) {
            throw new IllegalArgumentException(name + " length mismatch.");
        }
        return copyArrays ? Arrays.copyOf(values, length) : values;
    }

    private static DocumentKey[] ownedOrCopyDocumentKeys(
            final DocumentKey[] values,
            final int length,
            final boolean copyArrays) {
        Objects.requireNonNull(values, "documentKeys");
        if (values.length != length) {
            throw new IllegalArgumentException("documentKeys length mismatch.");
        }
        return copyArrays ? Arrays.copyOf(values, length) : values;
    }

    private static DocumentMetadata[] ownedOrCopyMetadata(
            final DocumentMetadata[] values,
            final int length,
            final boolean copyArrays) {
        Objects.requireNonNull(values, "metadata");
        if (values.length != length) {
            throw new IllegalArgumentException("metadata length mismatch.");
        }
        return copyArrays ? Arrays.copyOf(values, length) : values;
    }

    private static void sortFieldLengths(final int[] docs, final int[] fields, final int[] lengths) {
        final int count = lengths.length;
        for (int start = (count >>> 1) - 1; start >= 0; start--) {
            siftDown(docs, fields, lengths, start, count);
        }
        for (int end = count - 1; end > 0; end--) {
            swap(docs, fields, lengths, 0, end);
            siftDown(docs, fields, lengths, 0, end);
        }
    }

    private static void siftDown(
            final int[] docs,
            final int[] fields,
            final int[] lengths,
            final int start,
            final int end) {
        int root = start;
        while (true) {
            final int leftChild = (root << 1) + 1;
            if (leftChild >= end) {
                return;
            }
            int larger = root;
            if (lessEntry(docs[larger], fields[larger], docs[leftChild], fields[leftChild])) {
                larger = leftChild;
            }
            final int rightChild = leftChild + 1;
            if (rightChild < end && lessEntry(docs[larger], fields[larger], docs[rightChild], fields[rightChild])) {
                larger = rightChild;
            }
            if (larger == root) {
                return;
            }
            swap(docs, fields, lengths, root, larger);
            root = larger;
        }
    }

    private static boolean lessEntry(
            final int leftDoc,
            final int leftField,
            final int rightDoc,
            final int rightField) {
        return compareEntry(leftDoc, leftField, rightDoc, rightField) < 0;
    }

    private static int compareEntry(
            final int leftDoc,
            final int leftField,
            final int rightDoc,
            final int rightField) {
        if (leftDoc != rightDoc) {
            return leftDoc < rightDoc ? -1 : 1;
        }
        if (leftField != rightField) {
            return leftField < rightField ? -1 : 1;
        }
        return 0;
    }

    private static void swap(
            final int[] docs,
            final int[] fields,
            final int[] lengths,
            final int left,
            final int right) {
        final int doc = docs[left];
        final int field = fields[left];
        final int length = lengths[left];
        docs[left] = docs[right];
        fields[left] = fields[right];
        lengths[left] = lengths[right];
        docs[right] = doc;
        fields[right] = field;
        lengths[right] = length;
    }
}

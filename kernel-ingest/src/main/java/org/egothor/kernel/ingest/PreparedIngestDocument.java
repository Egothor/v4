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
 * Immutable numeric lexical evidence compiled from one input document.
 *
 * <p>The document stores primitive parallel arrays for lexical occurrences and field-length
 * measurements. Occurrence arrays are ordered by compiler emission order. The class exposes no
 * mutable internal arrays and is safe to pass from the ingestion compiler to a resident barrel
 * assembler.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 */
public final class PreparedIngestDocument {

    private static final int KIND_COUNT = LexicalVariantKind.values().length;
    private static final int SEMANTIC_COUNT = WeightSemantics.values().length;

    private final String externalId;
    private final DocumentKey documentKey;
    private final DocumentMetadata metadata;
    private final int count;
    private final int[] fieldIds;
    private final int[] positions;
    private final int[] positionLengths;
    private final long[] highs;
    private final long[] lows;
    private final int[] kinds;
    private final int[] groups;
    private final int[] alternativeIndexes;
    private final int[] alternativeCounts;
    private final int[] weights;
    private final int[] semantics;
    private final int lengthCount;
    private final int[] lengthFieldIds;
    private final int[] lengths;
    private final CanonicalTermEvidenceSnapshot canonicalTermEvidence;

    PreparedIngestDocument(
            final String externalId,
            final DocumentKey documentKey,
            final DocumentMetadata metadata,
            final int count,
            final int[] fieldIds,
            final int[] positions,
            final int[] positionLengths,
            final long[] highs,
            final long[] lows,
            final int[] kinds,
            final int[] groups,
            final int[] alternativeIndexes,
            final int[] alternativeCounts,
            final int[] weights,
            final int[] semantics,
            final int lengthCount,
            final int[] lengthFieldIds,
            final int[] lengths,
            final CanonicalTermEvidenceSnapshot canonicalTermEvidence) {
        this(
                externalId,
                documentKey,
                metadata,
                count,
                fieldIds,
                positions,
                positionLengths,
                highs,
                lows,
                kinds,
                groups,
                alternativeIndexes,
                alternativeCounts,
                weights,
                semantics,
                lengthCount,
                lengthFieldIds,
                lengths,
                canonicalTermEvidence,
                true);
    }

    static PreparedIngestDocument fromOwnedArrays(
            final String externalId,
            final DocumentKey documentKey,
            final DocumentMetadata metadata,
            final int count,
            final int[] fieldIds,
            final int[] positions,
            final int[] positionLengths,
            final long[] highs,
            final long[] lows,
            final int[] kinds,
            final int[] groups,
            final int[] alternativeIndexes,
            final int[] alternativeCounts,
            final int[] weights,
            final int[] semantics,
            final int lengthCount,
            final int[] lengthFieldIds,
            final int[] lengths,
            final CanonicalTermEvidenceSnapshot canonicalTermEvidence) {
        return new PreparedIngestDocument(
                externalId,
                documentKey,
                metadata,
                count,
                fieldIds,
                positions,
                positionLengths,
                highs,
                lows,
                kinds,
                groups,
                alternativeIndexes,
                alternativeCounts,
                weights,
                semantics,
                lengthCount,
                lengthFieldIds,
                lengths,
                canonicalTermEvidence,
                false);
    }

    private PreparedIngestDocument(
            final String externalId,
            final DocumentKey documentKey,
            final DocumentMetadata metadata,
            final int count,
            final int[] fieldIds,
            final int[] positions,
            final int[] positionLengths,
            final long[] highs,
            final long[] lows,
            final int[] kinds,
            final int[] groups,
            final int[] alternativeIndexes,
            final int[] alternativeCounts,
            final int[] weights,
            final int[] semantics,
            final int lengthCount,
            final int[] lengthFieldIds,
            final int[] lengths,
            final CanonicalTermEvidenceSnapshot canonicalTermEvidence,
            final boolean copyArrays) {
        this.externalId = Objects.requireNonNull(externalId, "externalId");
        if (this.externalId.isBlank()) {
            throw new IllegalArgumentException("externalId must not be blank.");
        }
        this.documentKey = documentKey;
        this.metadata = metadata;
        if (this.documentKey == null && this.metadata == null) {
            throw new IllegalArgumentException("Prepared document must carry a document key, document metadata, or both.");
        }
        this.count = validCount(count, "count");
        this.fieldIds = ownedOrCopy(fieldIds, count, "fieldIds", copyArrays);
        this.positions = ownedOrCopy(positions, count, "positions", copyArrays);
        this.positionLengths = ownedOrCopy(positionLengths, count, "positionLengths", copyArrays);
        this.highs = ownedOrCopy(highs, count, "highs", copyArrays);
        this.lows = ownedOrCopy(lows, count, "lows", copyArrays);
        this.kinds = ownedOrCopy(kinds, count, "kinds", copyArrays);
        this.groups = ownedOrCopy(groups, count, "groups", copyArrays);
        this.alternativeIndexes = ownedOrCopy(alternativeIndexes, count, "alternativeIndexes", copyArrays);
        this.alternativeCounts = ownedOrCopy(alternativeCounts, count, "alternativeCounts", copyArrays);
        this.weights = ownedOrCopy(weights, count, "weights", copyArrays);
        this.semantics = ownedOrCopy(semantics, count, "semantics", copyArrays);
        this.lengthCount = validCount(lengthCount, "lengthCount");
        this.lengthFieldIds = ownedOrCopy(lengthFieldIds, lengthCount, "lengthFieldIds", copyArrays);
        this.lengths = ownedOrCopy(lengths, lengthCount, "lengths", copyArrays);
        this.canonicalTermEvidence = Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
        validate();
    }

    /**
     * Returns the external document identifier copied from the input document.
     *
     * @return stable external identifier
     */
    public String externalId() {
        return this.externalId;
    }

    /**
     * Returns whether this prepared document carries logical document-key metadata.
     *
     * @return {@code true} when a document key is attached
     */
    public boolean hasDocumentKey() {
        return this.documentKey != null;
    }

    /**
     * Returns the document key attached to this prepared document.
     *
     * @return document key
     * @throws IllegalStateException if this prepared document has no key
     */
    public DocumentKey documentKey() {
        if (this.documentKey == null) {
            throw new IllegalStateException("Prepared document does not carry a document key.");
        }
        return this.documentKey;
    }

    /**
     * Returns whether this prepared document carries result metadata.
     *
     * @return {@code true} when metadata is attached
     */
    public boolean hasMetadata() {
        return this.metadata != null;
    }

    /**
     * Returns the result metadata attached to this prepared document.
     *
     * @return document metadata
     * @throws IllegalStateException if this prepared document has no metadata
     */
    public DocumentMetadata metadata() {
        if (this.metadata == null) {
            throw new IllegalStateException("Prepared document does not carry document metadata.");
        }
        return this.metadata;
    }

    /**
     * Returns the number of lexical occurrences stored in this prepared document.
     *
     * @return non-negative occurrence count
     */
    public int occurrenceCount() {
        return this.count;
    }

    /**
     * Returns the number of recorded target-field length entries.
     *
     * @return non-negative field-length entry count
     */
    public int fieldLengthCount() {
        return this.lengthCount;
    }

    /**
     * Returns the target field identifier for an occurrence.
     *
     * @param index occurrence index
     * @return non-negative target field identifier
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int fieldIdAt(final int index) {
        check(index);
        return this.fieldIds[index];
    }

    /**
     * Returns the target position for an occurrence within its target field.
     *
     * @param index occurrence index
     * @return non-negative target position
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int positionAt(final int index) {
        check(index);
        return this.positions[index];
    }

    int positionLengthAt(final int index) {
        check(index);
        return this.positionLengths[index];
    }

    /**
     * Returns the high 64 bits of an occurrence term hash.
     *
     * @param index occurrence index
     * @return high 64 bits of the deterministic term hash
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public long termHashHighAt(final int index) {
        check(index);
        return this.highs[index];
    }

    /**
     * Returns the low 64 bits of an occurrence term hash.
     *
     * @param index occurrence index
     * @return low 64 bits of the deterministic term hash
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public long termHashLowAt(final int index) {
        check(index);
        return this.lows[index];
    }

    /**
     * Returns the compact lexical variant kind ordinal for an occurrence.
     *
     * @param index occurrence index
     * @return ordinal of {@link LexicalVariantKind}
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int variantKindAt(final int index) {
        check(index);
        return this.kinds[index];
    }

    /**
     * Returns the lexical variant group identifier for an occurrence.
     *
     * @param index occurrence index
     * @return non-negative variant group identifier
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int variantGroupIdAt(final int index) {
        check(index);
        return this.groups[index];
    }

    int sourceOrdinalAt(final int index) {
        check(index);
        return this.groups[index];
    }

    int alternativeIndexAt(final int index) {
        check(index);
        return this.alternativeIndexes[index];
    }

    int alternativeCountAt(final int index) {
        check(index);
        return this.alternativeCounts[index];
    }

    /**
     * Returns the compact integer evidence weight for an occurrence.
     *
     * @param index occurrence index
     * @return positive evidence weight
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int evidenceWeightAt(final int index) {
        check(index);
        return this.weights[index];
    }

    /**
     * Returns the compact weight semantics ordinal for an occurrence.
     *
     * @param index occurrence index
     * @return ordinal of {@link WeightSemantics}
     * @throws IndexOutOfBoundsException if {@code index} is outside the occurrence range
     */
    public int weightSemanticsAt(final int index) {
        check(index);
        return this.semantics[index];
    }

    /**
     * Returns the target field identifier for a field-length entry.
     *
     * @param index field-length entry index
     * @return non-negative target field identifier
     * @throws IndexOutOfBoundsException if {@code index} is outside the field-length range
     */
    public int lengthFieldIdAt(final int index) {
        checkLength(index);
        return this.lengthFieldIds[index];
    }

    /**
     * Returns the measured field length for a field-length entry.
     *
     * @param index field-length entry index
     * @return non-negative field length
     * @throws IndexOutOfBoundsException if {@code index} is outside the field-length range
     */
    public int fieldLengthAt(final int index) {
        checkLength(index);
        return this.lengths[index];
    }

    int canonicalTermEvidenceCount() {
        return this.canonicalTermEvidence.count();
    }

    int canonicalTermEvidenceFieldIdAt(final int index) {
        return this.canonicalTermEvidence.fieldIdAt(index);
    }

    AnalyzerId canonicalTermEvidenceAnalyzerIdAt(final int index) {
        return this.canonicalTermEvidence.analyzerIdAt(index);
    }

    long canonicalTermEvidenceHashHighAt(final int index) {
        return this.canonicalTermEvidence.hashHighAt(index);
    }

    long canonicalTermEvidenceHashLowAt(final int index) {
        return this.canonicalTermEvidence.hashLowAt(index);
    }

    int canonicalTermEvidenceByteLengthAt(final int index) {
        return this.canonicalTermEvidence.byteLengthAt(index);
    }

    int copyCanonicalTermEvidenceBytes(final int index, final byte[] destination, final int offset) {
        return this.canonicalTermEvidence.copyBytes(index, destination, offset);
    }

    boolean canonicalTermEvidenceBytesEqual(
            final int index,
            final byte[] bytes,
            final int offset,
            final int length) {
        checkEvidence(index);
        Objects.requireNonNull(bytes, "bytes");
        if (offset < 0 || length <= 0 || offset > bytes.length - length) {
            throw new IndexOutOfBoundsException("Canonical term byte slice is outside the supplied byte array or empty.");
        }
        return this.canonicalTermEvidence.bytesEqual(index, bytes, offset, length);
    }

    private void validate() {
        for (int index = 0; index < this.count; index++) {
            if (this.fieldIds[index] < 0 || this.positions[index] < 0 || this.positionLengths[index] <= 0
                    || this.kinds[index] < 0 || this.kinds[index] >= KIND_COUNT || this.groups[index] < 0
                    || this.alternativeIndexes[index] < 0 || this.alternativeCounts[index] <= 0
                    || this.alternativeIndexes[index] >= this.alternativeCounts[index]
                    || this.weights[index] <= 0 || this.semantics[index] < 0
                    || this.semantics[index] >= SEMANTIC_COUNT) {
                throw new IllegalArgumentException(
                        "Compiled occurrence contains invalid primitive evidence at index " + index + '.');
            }
        }
        for (int index = 0; index < this.lengthCount; index++) {
            if (this.lengthFieldIds[index] < 0 || this.lengths[index] < 0) {
                throw new IllegalArgumentException(
                        "Field-length entry contains invalid primitive evidence at index " + index + '.');
            }
        }
    }

    private void check(final int index) {
        if (index < 0 || index >= this.count) {
            throw new IndexOutOfBoundsException("Occurrence index is outside the compiled range: " + index);
        }
    }

    private void checkLength(final int index) {
        if (index < 0 || index >= this.lengthCount) {
            throw new IndexOutOfBoundsException("Field-length index is outside the recorded range: " + index);
        }
    }

    private void checkEvidence(final int index) {
        if (index < 0 || index >= this.canonicalTermEvidence.count()) {
            throw new IndexOutOfBoundsException("Canonical term evidence index is outside the recorded range: " + index);
        }
    }

    private static int validCount(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
        return value;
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
}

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
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;

/** Mutable primitive builder reused by one {@link IngestWorkspace}. */
final class PreparedDocumentBuilder {

    private int[] fieldIds;
    private int[] positions;
    private int[] positionLengths;
    private long[] highs;
    private long[] lows;
    private int[] kinds;
    private int[] groups;
    private int[] alternativeIndexes;
    private int[] alternativeCounts;
    private int[] weights;
    private int[] semantics;
    private int count;

    private int[] lengthFieldIds;
    private int[] lengths;
    private int lengthCount;
    private final CanonicalTermEvidenceBuilder canonicalTermEvidence;

    PreparedDocumentBuilder(final int occurrenceCapacity, final int fieldCapacity) {
        this.fieldIds = new int[occurrenceCapacity];
        this.positions = new int[occurrenceCapacity];
        this.positionLengths = new int[occurrenceCapacity];
        this.highs = new long[occurrenceCapacity];
        this.lows = new long[occurrenceCapacity];
        this.kinds = new int[occurrenceCapacity];
        this.groups = new int[occurrenceCapacity];
        this.alternativeIndexes = new int[occurrenceCapacity];
        this.alternativeCounts = new int[occurrenceCapacity];
        this.weights = new int[occurrenceCapacity];
        this.semantics = new int[occurrenceCapacity];
        this.lengthFieldIds = new int[fieldCapacity];
        this.lengths = new int[fieldCapacity];
        this.canonicalTermEvidence = new CanonicalTermEvidenceBuilder(fieldCapacity, occurrenceCapacity * 8);
    }

    void clear() {
        this.count = 0;
        this.lengthCount = 0;
        this.canonicalTermEvidence.clear();
    }

    boolean add(
            final int fieldId,
            final int position,
            final int positionLength,
            final long high,
            final long low,
            final int kind,
            final int group,
            final int alternativeIndex,
            final int alternativeCount,
            final int weight,
            final int semantic) {
        if (hasSamePositionTerm(fieldId, position, high, low)) {
            return false;
        }
        ensure(this.count + 1);
        final int index = this.count;
        this.count++;
        this.fieldIds[index] = fieldId;
        this.positions[index] = position;
        this.positionLengths[index] = positionLength;
        this.highs[index] = high;
        this.lows[index] = low;
        this.kinds[index] = kind;
        this.groups[index] = group;
        this.alternativeIndexes[index] = alternativeIndex;
        this.alternativeCounts[index] = alternativeCount;
        this.weights[index] = weight;
        this.semantics[index] = semantic;
        return true;
    }

    void addLength(final int fieldId, final int length) {
        ensureLengths(this.lengthCount + 1);
        this.lengthFieldIds[this.lengthCount] = fieldId;
        this.lengths[this.lengthCount] = length;
        this.lengthCount++;
    }

    void addCanonicalTermEvidence(
            final int fieldId,
            final AnalyzerId analyzerId,
            final long hashHigh,
            final long hashLow,
            final byte[] bytes,
            final int offset,
            final int length) {
        this.canonicalTermEvidence.add(fieldId, analyzerId, hashHigh, hashLow, bytes, offset, length);
    }

    PreparedIngestDocument build(
            final String externalId,
            final DocumentKey documentKey,
            final DocumentMetadata metadata) {
        final CanonicalTermEvidenceSnapshot evidenceSnapshot = this.canonicalTermEvidence.snapshot();
        return PreparedIngestDocument.fromOwnedArrays(
                externalId,
                documentKey,
                metadata,
                this.count,
                Arrays.copyOf(this.fieldIds, this.count),
                Arrays.copyOf(this.positions, this.count),
                Arrays.copyOf(this.positionLengths, this.count),
                Arrays.copyOf(this.highs, this.count),
                Arrays.copyOf(this.lows, this.count),
                Arrays.copyOf(this.kinds, this.count),
                Arrays.copyOf(this.groups, this.count),
                Arrays.copyOf(this.alternativeIndexes, this.count),
                Arrays.copyOf(this.alternativeCounts, this.count),
                Arrays.copyOf(this.weights, this.count),
                Arrays.copyOf(this.semantics, this.count),
                this.lengthCount,
                Arrays.copyOf(this.lengthFieldIds, this.lengthCount),
                Arrays.copyOf(this.lengths, this.lengthCount),
                evidenceSnapshot);
    }

    private void ensure(final int required) {
        if (required <= this.fieldIds.length) {
            return;
        }
        int capacity = this.fieldIds.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.fieldIds = Arrays.copyOf(this.fieldIds, capacity);
        this.positions = Arrays.copyOf(this.positions, capacity);
        this.positionLengths = Arrays.copyOf(this.positionLengths, capacity);
        this.highs = Arrays.copyOf(this.highs, capacity);
        this.lows = Arrays.copyOf(this.lows, capacity);
        this.kinds = Arrays.copyOf(this.kinds, capacity);
        this.groups = Arrays.copyOf(this.groups, capacity);
        this.alternativeIndexes = Arrays.copyOf(this.alternativeIndexes, capacity);
        this.alternativeCounts = Arrays.copyOf(this.alternativeCounts, capacity);
        this.weights = Arrays.copyOf(this.weights, capacity);
        this.semantics = Arrays.copyOf(this.semantics, capacity);
    }

    private boolean hasSamePositionTerm(
            final int fieldId,
            final int position,
            final long high,
            final long low) {
        for (int index = this.count - 1; index >= 0; index--) {
            if (this.fieldIds[index] != fieldId || this.positions[index] != position) {
                return false;
            }
            if (this.highs[index] == high && this.lows[index] == low) {
                return true;
            }
        }
        return false;
    }

    private void ensureLengths(final int required) {
        if (required <= this.lengthFieldIds.length) {
            return;
        }
        int capacity = this.lengthFieldIds.length;
        while (capacity < required) {
            capacity = IngestWorkspace.grow(capacity);
        }
        this.lengthFieldIds = Arrays.copyOf(this.lengthFieldIds, capacity);
        this.lengths = Arrays.copyOf(this.lengths, capacity);
    }
}

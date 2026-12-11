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

package org.egothor.kernel.resident.internal.posting;

import java.io.IOException;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;

/**
 * Heap-backed local lexicon cursor over resident canonical term evidence.
 *
 * <p>This type is public only so that sibling non-exported resident packages and tests can use the
 * same B8b4 cursor contract. It is not exported from the module and is not a supported public API.
 * The cursor performs a lower-bound binary search over immutable primitive evidence metadata and
 * compares canonical bytes directly from the evidence byte arena. It does not allocate one object
 * per term during seek or scan.</p>
 *
 * <p><strong>Thread safety:</strong> instances are mutable and not thread-safe.</p>
 */
public final class ResidentCanonicalTermEvidenceCursor implements ResidentLocalLexiconCursor {

    private final ResidentEncodedPostingIndex postingIndex;
    private final ResidentCanonicalTermEvidence evidence;
    private int currentIndex;
    private int activeFieldId;
    private AnalyzerId activeAnalyzerId;

    /**
     * Creates a cursor over the canonical evidence carried by an encoded posting index.
     *
     * @param postingIndex encoded posting index that owns the evidence terms
     * @return mutable cursor positioned before the first term
     * @throws NullPointerException if {@code postingIndex} is {@code null}
     */
    public static ResidentCanonicalTermEvidenceCursor open(final ResidentEncodedPostingIndex postingIndex) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        return new ResidentCanonicalTermEvidenceCursor(postingIndex, postingIndex.canonicalTermEvidence());
    }

    /**
     * Creates a cursor over explicit canonical evidence and its owning posting index.
     *
     * @param postingIndex encoded posting index used for physical posting statistics
     * @param evidence immutable canonical term evidence
     * @throws NullPointerException if any argument is {@code null}
     */
    public ResidentCanonicalTermEvidenceCursor(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentCanonicalTermEvidence evidence) {
        this.postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        this.evidence = Objects.requireNonNull(evidence, "evidence");
        this.currentIndex = -1;
        this.activeFieldId = -1;
    }

    @Override
    public boolean seekCeiling(
            final int fieldId,
            final AnalyzerId analyzerId,
            final byte[] prefix,
            final int offset,
            final int length) {
        validateScope(fieldId, analyzerId);
        checkByteSlice(prefix, offset, length, "prefix");
        this.activeFieldId = fieldId;
        this.activeAnalyzerId = analyzerId;
        this.currentIndex = -1;
        int low = 0;
        int high = this.evidence.count() - 1;
        int candidate = -1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int comparison = compareEntryToSeek(middle, fieldId, analyzerId, prefix, offset, length);
            if (comparison < 0) {
                low = middle + 1;
            } else {
                candidate = middle;
                high = middle - 1;
            }
        }
        if (candidate >= 0
                && this.evidence.fieldIdAt(candidate) == fieldId
                && this.evidence.analyzerIdAt(candidate).equals(analyzerId)) {
            this.currentIndex = candidate;
            return true;
        }
        return false;
    }

    @Override
    public boolean next() {
        ensureValid();
        final int nextIndex = this.currentIndex + 1;
        if (nextIndex >= this.evidence.count()
                || this.evidence.fieldIdAt(nextIndex) != this.activeFieldId
                || !this.evidence.analyzerIdAt(nextIndex).equals(this.activeAnalyzerId)) {
            this.currentIndex = -1;
            return false;
        }
        this.currentIndex = nextIndex;
        return true;
    }

    @Override
    public boolean isValid() {
        return this.currentIndex >= 0;
    }

    @Override
    public int currentFieldId() {
        ensureValid();
        return this.evidence.fieldIdAt(this.currentIndex);
    }

    @Override
    public AnalyzerId currentAnalyzerId() {
        ensureValid();
        return this.evidence.analyzerIdAt(this.currentIndex);
    }

    @Override
    public long currentTermHashHigh() {
        ensureValid();
        return this.evidence.hashHighAt(this.currentIndex);
    }

    @Override
    public long currentTermHashLow() {
        ensureValid();
        return this.evidence.hashLowAt(this.currentIndex);
    }

    @Override
    public int currentPostingCount() {
        ensureValid();
        final int postingCount = this.postingIndex.postingCountForFieldTermKey(
                this.evidence.fieldIdAt(this.currentIndex),
                this.evidence.hashHighAt(this.currentIndex),
                this.evidence.hashLowAt(this.currentIndex));
        if (postingCount < 0) {
            throw new IllegalStateException("Canonical term evidence is not present in the posting dictionary.");
        }
        return postingCount;
    }

    @Override
    public int currentTermByteLength() {
        ensureValid();
        return this.evidence.byteLengthAt(this.currentIndex);
    }

    @Override
    public int copyCurrentTermBytes(final byte[] destination, final int offset) {
        ensureValid();
        return this.evidence.copyBytes(this.currentIndex, destination, offset);
    }

    @Override
    public int compareCurrentTermBytes(final byte[] bytes, final int offset, final int length) {
        ensureValid();
        return this.evidence.compareBytesAt(this.currentIndex, bytes, offset, length);
    }

    @Override
    public boolean currentTermHasPrefix(final byte[] prefix, final int offset, final int length) {
        ensureValid();
        return this.evidence.bytesHavePrefixAt(this.currentIndex, prefix, offset, length);
    }

    @Override
    public void close() throws IOException {
        this.currentIndex = -1;
    }

    private int compareEntryToSeek(
            final int index,
            final int fieldId,
            final AnalyzerId analyzerId,
            final byte[] prefix,
            final int offset,
            final int length) {
        final int entryFieldId = this.evidence.fieldIdAt(index);
        if (entryFieldId != fieldId) {
            return Integer.compare(entryFieldId, fieldId);
        }
        final AnalyzerId entryAnalyzerId = this.evidence.analyzerIdAt(index);
        final int analyzerComparison = entryAnalyzerId.compareTo(analyzerId);
        if (analyzerComparison != 0) {
            return analyzerComparison;
        }
        return this.evidence.compareBytesAt(index, prefix, offset, length);
    }

    private void ensureValid() {
        if (this.currentIndex < 0) {
            throw new IllegalStateException("Local lexicon cursor is not positioned at a term.");
        }
    }

    private static void validateScope(final int fieldId, final AnalyzerId analyzerId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        Objects.requireNonNull(analyzerId, "analyzerId");
    }

    private static void checkByteSlice(
            final byte[] bytes,
            final int offset,
            final int length,
            final String name) {
        Objects.requireNonNull(bytes, name);
        if (offset < 0 || length < 0 || offset > bytes.length - length) {
            throw new IndexOutOfBoundsException(name + " byte slice is outside the supplied array.");
        }
    }
}

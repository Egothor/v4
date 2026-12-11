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

import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;

/**
 * Internal source pair for posting-evidence compaction and merge operations.
 *
 * @param postingIndex encoded posting evidence source
 * @param liveDocs live/deleted view for the source local document id space
 * @param canonicalTermEvidence canonical term evidence owned by the source barrel
 * @param canonicalTermEvidenceRequirement source fields that require canonical term evidence
 * @param positionalEvidence sealed RAM positional evidence owned by the source barrel
 * @param externalPositionRecordReaderFactory optional reader factory for reopened persistent
 *        {@code POSITION_EXTERNAL} records
 */
record ResidentPostingEvidenceSource(
        ResidentEncodedPostingIndex postingIndex,
        LiveDocsView liveDocs,
        ResidentCanonicalTermEvidence canonicalTermEvidence,
        ResidentCanonicalTermEvidenceRequirement canonicalTermEvidenceRequirement,
        ResidentSealedPositionalEvidence positionalEvidence,
        ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory) {

    ResidentPostingEvidenceSource(final ResidentEncodedPostingIndex postingIndex, final LiveDocsView liveDocs) {
        this(
                postingIndex,
                liveDocs,
                Objects.requireNonNull(postingIndex, "postingIndex").canonicalTermEvidence());
    }

    ResidentPostingEvidenceSource(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs,
            final ResidentCanonicalTermEvidence canonicalTermEvidence) {
        this(
                postingIndex,
                liveDocs,
                canonicalTermEvidence,
                ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(canonicalTermEvidence),
                Objects.requireNonNull(postingIndex, "postingIndex").positionalEvidence(),
                null);
    }

    ResidentPostingEvidenceSource(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentCanonicalTermEvidenceRequirement canonicalTermEvidenceRequirement) {
        this(
                postingIndex,
                liveDocs,
                canonicalTermEvidence,
                canonicalTermEvidenceRequirement,
                Objects.requireNonNull(postingIndex, "postingIndex").positionalEvidence(),
                null);
    }

    ResidentPostingEvidenceSource(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentCanonicalTermEvidenceRequirement canonicalTermEvidenceRequirement,
            final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory) {
        this(
                postingIndex,
                liveDocs,
                canonicalTermEvidence,
                canonicalTermEvidenceRequirement,
                Objects.requireNonNull(postingIndex, "postingIndex").positionalEvidence(),
                externalPositionRecordReaderFactory);
    }

    ResidentPostingEvidenceSource {
        postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
        canonicalTermEvidence = Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
        canonicalTermEvidenceRequirement =
                Objects.requireNonNull(canonicalTermEvidenceRequirement, "canonicalTermEvidenceRequirement");
        positionalEvidence = Objects.requireNonNull(positionalEvidence, "positionalEvidence");
        if (postingIndex.maxDoc() != liveDocs.maxDoc()) {
            throw new IllegalArgumentException("postingIndex maxDoc must match liveDocs maxDoc.");
        }
        if (positionalEvidence.maxDoc() != postingIndex.maxDoc()) {
            throw new IllegalArgumentException("positionalEvidence maxDoc must match postingIndex maxDoc.");
        }
        if (externalPositionRecordReaderFactory != null && !postingIndex.hasExternalPositionReferences()) {
            throw new IllegalArgumentException(
                    "External position reader requires primary G5 position-reference evidence.");
        }
    }

    boolean hasPositionalEvidence() {
        return this.positionalEvidence.hasPositions()
                || this.postingIndex.hasPersistentPositionReferences()
                || this.externalPositionRecordReaderFactory != null;
    }

    boolean hasLivePositionalEvidence(final ResidentLocalDocIdRemapping remapping) {
        Objects.requireNonNull(remapping, "remapping");
        if (this.positionalEvidence.hasPositions()) {
            for (int groupIndex = 0; groupIndex < this.positionalEvidence.postingGroupCount(); groupIndex++) {
                if (remapping.mappedLocalDocId(this.positionalEvidence.postingLocalDocId(groupIndex))
                        != ResidentLocalDocIdRemapping.DELETED) {
                    return true;
                }
            }
        }
        for (int termIndex = 0; termIndex < this.postingIndex.termCount(); termIndex++) {
            if (this.postingIndex.hasLivePersistentPositionsForTerm(termIndex, remapping)) {
                return true;
            }
        }
        return false;
    }

    boolean hasLivePositionalEvidenceForTerm(
            final int termIndex,
            final ResidentLocalDocIdRemapping remapping) {
        Objects.requireNonNull(remapping, "remapping");
        if (this.positionalEvidence.hasPositions()) {
            final int positionalTermIndex = this.positionalEvidence.lookupTermIndex(
                    this.postingIndex.termFieldId(termIndex),
                    this.postingIndex.termHashHigh(termIndex),
                    this.postingIndex.termHashLow(termIndex));
            if (positionalTermIndex >= 0) {
                final int start = this.positionalEvidence.postingGroupStart(positionalTermIndex);
                final int end = this.positionalEvidence.postingGroupEnd(positionalTermIndex);
                for (int groupIndex = start; groupIndex < end; groupIndex++) {
                    if (remapping.mappedLocalDocId(this.positionalEvidence.postingLocalDocId(groupIndex))
                            != ResidentLocalDocIdRemapping.DELETED) {
                        return true;
                    }
                }
            }
        }
        return this.postingIndex.hasLivePersistentPositionsForTerm(termIndex, remapping);
    }

    boolean hasPositionalEvidenceForTerm(final int termIndex) {
        if (this.positionalEvidence.hasPositions()
                && this.positionalEvidence.lookupTermIndex(
                        this.postingIndex.termFieldId(termIndex),
                        this.postingIndex.termHashHigh(termIndex),
                        this.postingIndex.termHashLow(termIndex)) >= 0) {
            return true;
        }
        return this.postingIndex.hasPersistentPositionsForTerm(termIndex);
    }

    boolean hasRamPositionalEvidenceForTerm(final int termIndex) {
        return this.positionalEvidence.hasPositions()
                && this.positionalEvidence.lookupTermIndex(
                        this.postingIndex.termFieldId(termIndex),
                        this.postingIndex.termHashHigh(termIndex),
                        this.postingIndex.termHashLow(termIndex)) >= 0;
    }

    ResidentPositionalPostingCursor positionalCursor(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        return this.positionalEvidence.cursor(fieldId, termHashHigh, termHashLow);
    }

    ResidentExternalPositionRecordReader openExternalPositionReader() {
        if (this.externalPositionRecordReaderFactory == null) {
            throw new IllegalStateException("Source does not own external position records.");
        }
        return this.externalPositionRecordReaderFactory.openReader();
    }

    void validateExternalPositionDecodeBufferValues(final int positionCount) {
        if (this.externalPositionRecordReaderFactory == null) {
            throw new IllegalStateException("Source does not own external position records.");
        }
        this.externalPositionRecordReaderFactory.validateDecodeBufferValues(positionCount);
    }
}

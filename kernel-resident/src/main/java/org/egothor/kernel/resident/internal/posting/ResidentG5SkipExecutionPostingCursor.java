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
import org.egothor.kernel.query.execution.ExecutionPostingCursor;

/**
 * Execution cursor over G5 logical pages with optional skip-directory assisted {@code advanceTo}.
 *
 * <p>The cursor never treats skip metadata as posting evidence. Skips choose a later validated G5
 * logical page and ordinary page payload decoding resumes from that page. Level zero therefore
 * jumps by direct page reference instead of decoding skipped pages.</p>
 */
final class ResidentG5SkipExecutionPostingCursor implements ExecutionPostingCursor, ResidentReusablePostingCursor {

    private static final int POSITION_NONE = 0;
    private static final int POSITION_EXTERNAL = 2;
    private static final int POSITION_MIXED = 3;

    private final byte[] payload;
    private final int[] pagePayloadOffsets;
    private final int[] pagePostingCounts;
    private final int[] pageFirstLocalDocIds;
    private final int[] pageLastLocalDocIds;
    private final int[] pageDocIdCodecIds;
    private final int[] pageDocLaneOffsets;
    private final int[] pageDocLaneLengths;
    private final int[] pageValueLaneOffsets;
    private final int[] pageValueLaneLengths;
    private final int[] pagePositionModes;
    private final int[] pagePositionLaneOffsets;
    private final int[] pagePositionLaneLengths;
    private final int[] pageEvidenceStarts;
    private final ResidentPostingSkipDirectory skipDirectory;
    private final boolean decodePositions;
    private int termIndex;
    private int lastEvidenceTarget = -1;
    private int endPageIndex;
    private int nextPageToOpen;
    private int openedPageIndex = -1;
    private int docPosition;
    private int docLimit;
    private int valuePosition;
    private int valueLimit;
    private int positionPosition;
    private int positionLimit;
    private int positionSelectorStart;
    private int previousPositionRecordOffset;
    private int remainingInPage;
    private int previousLocalDocId = -1;
    private int bitmapWordIndex;
    private long bitmapWord;
    private boolean firstPostingInPage;
    private int currentLocalDocId = NO_MORE_DOCS;
    private int currentFrequency;
    private int valuesConsumed;
    private int currentPositionMarker = -1;
    private int currentEvidenceIndex = -1;
    private boolean exhausted;

    ResidentG5SkipExecutionPostingCursor(
            final byte[] payload,
            final int[] pagePayloadOffsets,
            final int[] pagePostingCounts,
            final int[] pageFirstLocalDocIds,
            final int[] pageLastLocalDocIds,
            final int[] pageDocIdCodecIds,
            final int[] pageDocLaneOffsets,
            final int[] pageDocLaneLengths,
            final int[] pageValueLaneOffsets,
            final int[] pageValueLaneLengths,
            final int[] pagePositionModes,
            final int[] pagePositionLaneOffsets,
            final int[] pagePositionLaneLengths,
            final int[] pageEvidenceStarts,
            final ResidentPostingSkipDirectory skipDirectory,
            final int termIndex,
            final int firstPageIndex,
            final int pageCount,
            final boolean decodePositions) {
        this.payload = Objects.requireNonNull(payload, "payload");
        this.pagePayloadOffsets = Objects.requireNonNull(pagePayloadOffsets, "pagePayloadOffsets");
        this.pagePostingCounts = Objects.requireNonNull(pagePostingCounts, "pagePostingCounts");
        this.pageFirstLocalDocIds = Objects.requireNonNull(pageFirstLocalDocIds, "pageFirstLocalDocIds");
        this.pageLastLocalDocIds = Objects.requireNonNull(pageLastLocalDocIds, "pageLastLocalDocIds");
        this.pageDocIdCodecIds = Objects.requireNonNull(pageDocIdCodecIds, "pageDocIdCodecIds");
        this.pageDocLaneOffsets = Objects.requireNonNull(pageDocLaneOffsets, "pageDocLaneOffsets");
        this.pageDocLaneLengths = Objects.requireNonNull(pageDocLaneLengths, "pageDocLaneLengths");
        this.pageValueLaneOffsets = Objects.requireNonNull(pageValueLaneOffsets, "pageValueLaneOffsets");
        this.pageValueLaneLengths = Objects.requireNonNull(pageValueLaneLengths, "pageValueLaneLengths");
        this.pagePositionModes = Objects.requireNonNull(pagePositionModes, "pagePositionModes");
        this.pagePositionLaneOffsets = Objects.requireNonNull(pagePositionLaneOffsets, "pagePositionLaneOffsets");
        this.pagePositionLaneLengths = Objects.requireNonNull(pagePositionLaneLengths, "pagePositionLaneLengths");
        this.pageEvidenceStarts = Objects.requireNonNull(pageEvidenceStarts, "pageEvidenceStarts");
        this.skipDirectory = Objects.requireNonNull(skipDirectory, "skipDirectory");
        this.decodePositions = decodePositions;
        if (termIndex < 0) {
            throw new IllegalArgumentException("termIndex must be non-negative: " + termIndex);
        }
        if (firstPageIndex < 0 || pageCount < 0 || firstPageIndex > this.pagePostingCounts.length - pageCount) {
            throw new IllegalArgumentException("G5 page range is outside the validated descriptor.");
        }
        this.termIndex = termIndex;
        this.endPageIndex = Math.addExact(firstPageIndex, pageCount);
        this.nextPageToOpen = firstPageIndex;
        this.exhausted = pageCount == 0;
    }

    void reset(final int requestedTermIndex, final int firstPageIndex, final int pageCount) {
        if (requestedTermIndex < 0 || firstPageIndex < 0 || pageCount < 0
                || firstPageIndex > this.pagePostingCounts.length - pageCount) {
            throw new IllegalArgumentException("G5 posting cursor range is outside the validated descriptor.");
        }
        this.termIndex = requestedTermIndex;
        this.endPageIndex = Math.addExact(firstPageIndex, pageCount);
        this.nextPageToOpen = firstPageIndex;
        this.openedPageIndex = -1;
        this.remainingInPage = 0;
        this.currentLocalDocId = NO_MORE_DOCS;
        this.currentFrequency = 0;
        this.currentPositionMarker = -1;
        this.currentEvidenceIndex = -1;
        this.exhausted = pageCount == 0;
    }

    boolean positionForEvidence(final int term, final int firstPage, final int pages, final int target) {
        if (this.termIndex != term || this.endPageIndex != firstPage + pages
                || target < this.lastEvidenceTarget) {
            reset(term, firstPage, pages);
        }
        this.lastEvidenceTarget = target;
        return advanceTo(target) == target;
    }

    void resetExhausted() {
        reset(0, 0, 0);
    }

    @Override
    public int decodeNext(final int[] localDocIdsOut, final int[] frequenciesOut) {
        Objects.requireNonNull(localDocIdsOut, "localDocIdsOut");
        Objects.requireNonNull(frequenciesOut, "frequenciesOut");
        if (localDocIdsOut.length != frequenciesOut.length) {
            throw new IllegalArgumentException("Posting output buffers must have equal lengths.");
        }
        if (localDocIdsOut.length == 0 && !this.exhausted) {
            throw new IllegalArgumentException("Posting output buffers must be nonempty before exhaustion.");
        }
        int decoded = 0;
        while (decoded < localDocIdsOut.length) {
            final int localDocId = next();
            if (localDocId == NO_MORE_DOCS) {
                break;
            }
            localDocIdsOut[decoded] = localDocId;
            frequenciesOut[decoded] = frequency();
            decoded++;
        }
        return decoded;
    }

    @Override
    public int next() {
        if (this.exhausted) {
            return NO_MORE_DOCS;
        }
        if (this.remainingInPage == 0) {
            if (this.nextPageToOpen >= this.endPageIndex) {
                markExhausted();
                return NO_MORE_DOCS;
            }
            openPage(this.nextPageToOpen);
            this.nextPageToOpen++;
        }
        final int localDocId = nextLocalDocId();
        this.currentLocalDocId = localDocId;
        this.currentEvidenceIndex = this.pageEvidenceStarts[this.openedPageIndex]
                + this.pagePostingCounts[this.openedPageIndex] - this.remainingInPage;
        this.previousLocalDocId = localDocId;
        this.remainingInPage--;
        return localDocId;
    }

    /** Synchronizes variable-width evidence only when a consumer requests it for the current posting. */
    private void readCurrentEvidence() {
        if (this.currentLocalDocId == NO_MORE_DOCS) {
            return;
        }
        final int consumedDocs = this.pagePostingCounts[this.openedPageIndex] - this.remainingInPage;
        while (this.valuesConsumed < consumedDocs) {
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.payload, this.valuePosition, this.valueLimit);
            this.currentFrequency = ResidentDeltaPack7CodecV0.decodedValue(decoded);
            this.valuePosition = ResidentDeltaPack7CodecV0.nextOffset(decoded);
            if (this.currentFrequency <= 0) {
                throw new IllegalStateException("Decoded G5 frequency must be positive.");
            }
            this.currentPositionMarker = this.decodePositions
                    ? nextPositionMarker(this.currentFrequency, this.valuesConsumed) : -1;
            this.valuesConsumed++;
        }
        if (this.remainingInPage == 0) {
            validatePageExhausted();
        }
    }

    private int nextPositionMarker(final int frequency, final int postingIndex) {
        final int mode = this.pagePositionModes[this.openedPageIndex];
        if (mode == POSITION_NONE) {
            return -1;
        }
        if (mode == POSITION_EXTERNAL) {
            final long encoded = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.payload, this.positionPosition, this.positionLimit);
            final int value = ResidentDeltaPack7CodecV0.decodedValue(encoded);
            this.positionPosition = ResidentDeltaPack7CodecV0.nextOffset(encoded);
            final int marker = this.previousPositionRecordOffset < 0
                    ? value : Math.addExact(this.previousPositionRecordOffset, value);
            this.previousPositionRecordOffset = marker;
            return marker;
        }
        if (mode != POSITION_MIXED) {
            throw new IllegalStateException("Unsupported G5 position mode in posting cursor.");
        }
        final int selectorByte = this.payload[this.positionSelectorStart + (postingIndex >>> 3)] & 0xff;
        if ((selectorByte & (1 << (postingIndex & 7))) != 0) {
            final int marker = ResidentEncodedPostingIndex.inlinePositionOffsetMarker(this.positionPosition);
            final long encodedCount = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.payload, this.positionPosition, this.positionLimit);
            if (ResidentDeltaPack7CodecV0.decodedValue(encodedCount) != frequency) {
                throw new IllegalStateException("Validated G5 inline position count changed.");
            }
            this.positionPosition = ResidentDeltaPack7CodecV0.nextOffset(encodedCount);
            // The immutable lane was validated on reopen. Only locate the end of each integer.
            for (int positionIndex = 0; positionIndex < frequency; positionIndex++) {
                byte next;
                do {
                    if (this.positionPosition == this.positionLimit) {
                        throw new IllegalStateException("Validated G5 inline position lane was truncated.");
                    }
                    next = this.payload[this.positionPosition];
                    this.positionPosition++;
                } while (next < 0);
            }
            return marker;
        }
        if (this.positionPosition > this.positionLimit - Integer.BYTES) {
            throw new IllegalStateException("Validated G5 mixed position reference was truncated.");
        }
        final int marker = (this.payload[this.positionPosition] & 0xff)
                | ((this.payload[this.positionPosition + 1] & 0xff) << 8)
                | ((this.payload[this.positionPosition + 2] & 0xff) << 16)
                | ((this.payload[this.positionPosition + 3] & 0xff) << 24);
        this.positionPosition += Integer.BYTES;
        return marker;
    }

    private int nextLocalDocId() {
        final int postingIndex = this.pagePostingCounts[this.openedPageIndex] - this.remainingInPage;
        final int codecId = this.pageDocIdCodecIds[this.openedPageIndex];
        if (codecId == ResidentG5DocIdCodecId.DOCID_CONTIGUOUS_ALL.persistentId()) {
            return Math.addExact(this.pageFirstLocalDocIds[this.openedPageIndex], postingIndex);
        }
        if (codecId == ResidentG5DocIdCodecId.DOCID_BITMAP.persistentId()) {
            return nextBitmapLocalDocId();
        }
        if (this.firstPostingInPage) {
            this.firstPostingInPage = false;
            return this.pageFirstLocalDocIds[this.openedPageIndex];
        }
        if (codecId == ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId()) {
            final long decodedDoc = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.payload,
                    this.docPosition,
                    this.docLimit);
            final int delta = ResidentDeltaPack7CodecV0.decodedValue(decodedDoc);
            this.docPosition = ResidentDeltaPack7CodecV0.nextOffset(decodedDoc);
            if (delta <= 0) {
                throw new IllegalStateException("G5 doc delta must be positive after the first posting.");
            }
            return Math.addExact(this.previousLocalDocId, delta);
        }
        throw new IllegalStateException("Unsupported G5 doc-id codec in posting cursor.");
    }

    private int nextBitmapLocalDocId() {
        this.firstPostingInPage = false;
        while (this.bitmapWord == 0L) {
            if (this.docPosition >= this.docLimit) {
                throw new IllegalStateException("G5 bitmap doc-id lane ended before all postings were decoded.");
            }
            this.bitmapWord = littleEndianLong(this.payload, this.docPosition);
            this.docPosition = Math.addExact(this.docPosition, Long.BYTES);
            this.bitmapWordIndex++;
        }
        final int bit = Long.numberOfTrailingZeros(this.bitmapWord);
        this.bitmapWord &= this.bitmapWord - 1L;
        return Math.addExact(
                this.pageFirstLocalDocIds[this.openedPageIndex],
                Math.addExact((this.bitmapWordIndex - 1) << 6, bit));
    }

    private static long littleEndianLong(final byte[] bytes, final int offset) {
        return ((long) bytes[offset] & 0xffL)
                | (((long) bytes[offset + 1] & 0xffL) << 8)
                | (((long) bytes[offset + 2] & 0xffL) << 16)
                | (((long) bytes[offset + 3] & 0xffL) << 24)
                | (((long) bytes[offset + 4] & 0xffL) << 32)
                | (((long) bytes[offset + 5] & 0xffL) << 40)
                | (((long) bytes[offset + 6] & 0xffL) << 48)
                | (((long) bytes[offset + 7] & 0xffL) << 56);
    }

    @Override
    public int advanceTo(final int targetLocalDocId) {
        if (targetLocalDocId < 0) {
            throw new IllegalArgumentException("targetLocalDocId must be non-negative: " + targetLocalDocId);
        }
        if (this.exhausted) {
            return NO_MORE_DOCS;
        }
        if (this.currentLocalDocId >= targetLocalDocId) {
            return this.currentLocalDocId;
        }
        if (this.remainingInPage > 0 && this.pageLastLocalDocIds[this.openedPageIndex] < targetLocalDocId) {
            discardOpenPage();
        }
        if (this.remainingInPage == 0) {
            if (this.nextPageToOpen < this.endPageIndex
                    && this.pageLastLocalDocIds[this.nextPageToOpen] < targetLocalDocId) {
                this.nextPageToOpen++;
                if (this.nextPageToOpen < this.endPageIndex
                        && this.pageLastLocalDocIds[this.nextPageToOpen] < targetLocalDocId) {
                    this.nextPageToOpen = findDistantPage(targetLocalDocId);
                }
            }
            if (this.nextPageToOpen == this.endPageIndex) {
                markExhausted();
                return NO_MORE_DOCS;
            }
            openPage(this.nextPageToOpen);
            this.nextPageToOpen++;
        }
        skipDensePrefix(targetLocalDocId);
        int doc = next();
        while (doc != NO_MORE_DOCS && doc < targetLocalDocId) {
            doc = next();
        }
        return doc;
    }

    private void skipDensePrefix(final int target) {
        final int page = this.openedPageIndex;
        final int offset = target - this.pageFirstLocalDocIds[page];
        if (offset <= 0) {
            return;
        }
        final int codec = this.pageDocIdCodecIds[page];
        if (codec == ResidentG5DocIdCodecId.DOCID_CONTIGUOUS_ALL.persistentId()) {
            this.remainingInPage = this.pagePostingCounts[page] - offset;
        } else if (codec == ResidentG5DocIdCodecId.DOCID_BITMAP.persistentId()) {
            final int targetWord = offset >>> 6;
            while (this.bitmapWordIndex <= targetWord) {
                this.remainingInPage -= Long.bitCount(this.bitmapWord);
                this.bitmapWord = littleEndianLong(this.payload, this.docPosition);
                this.docPosition += Long.BYTES;
                this.bitmapWordIndex++;
            }
            final long retained = this.bitmapWord & (-1L << (offset & 63));
            this.remainingInPage -= Long.bitCount(this.bitmapWord ^ retained);
            this.bitmapWord = retained;
        }
    }

    @Override
    public int localDocId() {
        return this.currentLocalDocId;
    }

    @Override
    public int frequency() {
        readCurrentEvidence();
        return this.currentFrequency;
    }

    int positionMarker() {
        readCurrentEvidence();
        return this.currentPositionMarker;
    }

    int evidenceIndex() {
        return this.currentEvidenceIndex;
    }

    @Override
    public boolean exhausted() {
        return this.exhausted;
    }

    private int findDistantPage(final int targetLocalDocId) {
        int pageLow = this.nextPageToOpen + 1;
        int pageHigh = this.endPageIndex;
        int lowerEntry = -1;
        int upperEntry = Integer.MAX_VALUE;
        for (int levelIndex = this.skipDirectory.levelCount() - 1; levelIndex >= 0; levelIndex--) {
            final ResidentPostingSkipDirectory.Level level = this.skipDirectory.level(levelIndex);
            final int start = level.entryStart(this.termIndex);
            final int count = level.entryCount(this.termIndex);
            int low = lowerEntry + 1;
            int high = Math.min(upperEntry, count);
            while (low < high) {
                final int middle = low + ((high - low) >>> 1);
                if (level.firstLocalDocId(start + middle) <= targetLocalDocId) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            if (levelIndex == 0) {
                if (low > 0) {
                    pageLow = Math.max(pageLow, level.target(start + low - 1));
                }
                if (low < count) {
                    pageHigh = level.target(start + low);
                }
            } else {
                lowerEntry = low == 0 ? -1 : lowerLevelEntry(level, start, low - 1);
                upperEntry = low == count ? Integer.MAX_VALUE : lowerLevelEntry(level, start, low);
            }
        }
        while (pageLow < pageHigh) {
            final int middle = pageLow + ((pageHigh - pageLow) >>> 1);
            if (this.pageLastLocalDocIds[middle] < targetLocalDocId) {
                pageLow = middle + 1;
            } else {
                pageHigh = middle;
            }
        }
        return pageLow;
    }

    private static int lowerLevelEntry(final ResidentPostingSkipDirectory.Level level,
            final int start, final int ordinal) {
        return Math.addExact(Math.multiplyExact(ordinal, level.relativeStride()), level.target(start + ordinal) - 1);
    }

    private void openPage(final int pageIndex) {
        this.openedPageIndex = pageIndex;
        final int payloadOffset = this.pagePayloadOffsets[pageIndex];
        this.docPosition = payloadOffset + this.pageDocLaneOffsets[pageIndex];
        this.docLimit = this.docPosition + this.pageDocLaneLengths[pageIndex];
        this.valuePosition = payloadOffset + this.pageValueLaneOffsets[pageIndex];
        this.valueLimit = this.valuePosition + this.pageValueLaneLengths[pageIndex];
        this.positionSelectorStart = payloadOffset + this.pagePositionLaneOffsets[pageIndex];
        this.positionPosition = this.positionSelectorStart;
        this.positionLimit = this.positionPosition + this.pagePositionLaneLengths[pageIndex];
        if (this.pagePositionModes[pageIndex] == POSITION_MIXED) {
            this.positionPosition += (this.pagePostingCounts[pageIndex] + 7) >>> 3;
        }
        this.valuesConsumed = 0;
        this.previousPositionRecordOffset = -1;
        this.remainingInPage = this.pagePostingCounts[pageIndex];
        this.previousLocalDocId = -1;
        this.bitmapWordIndex = 0;
        this.bitmapWord = 0L;
        this.firstPostingInPage = true;
    }

    private void discardOpenPage() {
        this.remainingInPage = 0;
        this.docPosition = this.docLimit;
        this.valuePosition = this.valueLimit;
        this.positionPosition = this.positionLimit;
    }

    private void validatePageExhausted() {
        if (this.docPosition != this.docLimit || this.valuePosition != this.valueLimit
                || (this.decodePositions && this.positionPosition != this.positionLimit)) {
            throw new IllegalStateException("G5 posting page was not consumed exactly.");
        }
    }

    private void markExhausted() {
        this.currentLocalDocId = NO_MORE_DOCS;
        this.currentFrequency = 0;
        this.exhausted = true;
    }
}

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

package org.egothor.kernel.resident.internal.persistence;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5DocIdPageCodec;
import org.egothor.kernel.resident.ResidentG5PositionMode;
import org.egothor.kernel.resident.ResidentG5PositionMixedStorageMode;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * G5 primary `.gdbb` page/lane layout encoder for posting lists.
 *
 * <p>Positional logical pages store only file-absolute {@code .gdbpos} record offsets in an
 * aligned reference lane. The standalone positions artifact remains positions-only and does not
 * store term or document identity.</p>
 */
final class ResidentPersistentG5PrimaryLayout {

    static final int LOGICAL_PAGE_RECORD_BYTES = 112;
    static final int MINIMUM_PAGE_TARGET_BYTES = LOGICAL_PAGE_RECORD_BYTES + 1;
    static final int NO_NEXT_PAGE_FIRST_LOCAL_DOC_ID = -1;
    private static final int STRUCTURAL_METADATA_BYTES = LOGICAL_PAGE_RECORD_BYTES;
    private static final int FLAGS = 0;
    private static final int MIXED_SELECTOR_INLINE_BIT = 1;
    private static final int MIXED_EXTERNAL_REFERENCE_BYTES = Integer.BYTES;

    final int[] firstPageIndexes;
    final int[] pageCounts;
    final int[] pageTermIndexes;
    final int[] pagePhysicalPageIndexes;
    final int[] pagePayloadOffsets;
    final int[] pageOffsets;
    final int[] pageLogicalLengths;
    final int[] pagePayloadLengths;
    final int[] pagePostingCounts;
    final int[] pageBaseLocalDocIds;
    final int[] pageFirstLocalDocIds;
    final int[] pageLastLocalDocIds;
    final int[] pageNextFirstLocalDocIds;
    final int[] pageDocIdCodecIds;
    final int[] pageDocLaneOffsets;
    final int[] pageDocLaneLengths;
    final int[] pageValueLaneOffsets;
    final int[] pageValueLaneLengths;
    final int[] pagePositionModes;
    final int[] pagePositionReferenceLaneOffsets;
    final int[] pagePositionReferenceLaneLengths;
    final int[] physicalPageStarts;
    final int[] physicalPageUsedBytes;
    final byte[] payload;
    final boolean[] externalPositionRecords;

    private ResidentPersistentG5PrimaryLayout(
            final int[] firstPageIndexes,
            final int[] pageCounts,
            final PageArrays pages,
            final int[] physicalPageStarts,
            final int[] physicalPageUsedBytes,
            final byte[] payload,
            final boolean[] externalPositionRecords) {
        this.firstPageIndexes = firstPageIndexes;
        this.pageCounts = pageCounts;
        this.pageTermIndexes = pages.termIndexes;
        this.pagePhysicalPageIndexes = pages.physicalPageIndexes;
        this.pagePayloadOffsets = pages.payloadOffsets;
        this.pageOffsets = pages.pageOffsets;
        this.pageLogicalLengths = pages.logicalLengths;
        this.pagePayloadLengths = pages.payloadLengths;
        this.pagePostingCounts = pages.postingCounts;
        this.pageBaseLocalDocIds = pages.baseLocalDocIds;
        this.pageFirstLocalDocIds = pages.firstLocalDocIds;
        this.pageLastLocalDocIds = pages.lastLocalDocIds;
        this.pageNextFirstLocalDocIds = pages.nextFirstLocalDocIds;
        this.pageDocIdCodecIds = pages.docIdCodecIds;
        this.pageDocLaneOffsets = pages.docLaneOffsets;
        this.pageDocLaneLengths = pages.docLaneLengths;
        this.pageValueLaneOffsets = pages.valueLaneOffsets;
        this.pageValueLaneLengths = pages.valueLaneLengths;
        this.pagePositionModes = pages.positionModes;
        this.pagePositionReferenceLaneOffsets = pages.positionReferenceLaneOffsets;
        this.pagePositionReferenceLaneLengths = pages.positionReferenceLaneLengths;
        this.physicalPageStarts = physicalPageStarts;
        this.physicalPageUsedBytes = physicalPageUsedBytes;
        this.payload = payload;
        this.externalPositionRecords = externalPositionRecords;
    }

    static ResidentPersistentG5PrimaryLayout fromPostingIndex(final ResidentEncodedPostingIndex postingIndex) {
        return fromPostingIndex(postingIndex, ResidentG5DocIdCodecProfile.deltaOnly());
    }

    static ResidentPersistentG5PrimaryLayout fromPostingIndex(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        return fromPostingIndex(
                postingIndex,
                new boolean[postingIndex.termCount()],
                ResidentPersistentG5PositionReferenceSource.EMPTY,
                g5DocIdCodecProfile);
    }

    static ResidentPersistentG5PrimaryLayout fromPostingIndex(
            final ResidentEncodedPostingIndex postingIndex,
            final boolean[] positionalTerms,
            final ResidentPersistentG5PositionReferenceSource positionReferences) {
        return fromPostingIndex(
                postingIndex,
                positionalTerms,
                positionReferences,
                ResidentG5DocIdCodecProfile.deltaOnly());
    }

    static ResidentPersistentG5PrimaryLayout fromPostingIndex(
            final ResidentEncodedPostingIndex postingIndex,
            final boolean[] positionalTerms,
            final ResidentPersistentG5PositionReferenceSource positionReferences,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile) {
        return fromPostingIndex(
                postingIndex,
                positionalTerms,
                positionReferences,
                g5DocIdCodecProfile,
                ResidentG5PositionProfile.externalOnly());
    }

    static ResidentPersistentG5PrimaryLayout fromPostingIndex(
            final ResidentEncodedPostingIndex postingIndex,
            final boolean[] positionalTerms,
            final ResidentPersistentG5PositionReferenceSource positionReferences,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentG5PositionProfile g5PositionProfile) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(positionalTerms, "positionalTerms");
        Objects.requireNonNull(positionReferences, "positionReferences");
        Objects.requireNonNull(g5DocIdCodecProfile, "g5DocIdCodecProfile");
        Objects.requireNonNull(g5PositionProfile, "g5PositionProfile");
        final int pageTargetBytes = postingIndex.pageTargetBytes();
        if (pageTargetBytes < MINIMUM_PAGE_TARGET_BYTES) {
            throw new IllegalArgumentException("G5 page target cannot fit structural metadata and one value lane byte.");
        }
        final int termCount = postingIndex.termCount();
        if (positionalTerms.length != termCount) {
            throw new IllegalArgumentException("Positional term selector length must match the posting term count.");
        }
        final int[] starts = postingIndex.evidenceStartsCopy();
        final int[] localDocIds = new int[starts[termCount]];
        final int[] frequencies = new int[localDocIds.length];
        postingIndex.copyEvidence(localDocIds, frequencies);
        if (postingIndex.hasPositionalEvidence()) {
            applyRetainedPositionCounts(
                    frequencies,
                    positionalTerms,
                    starts,
                    positionReferences);
        }
        final int[] firstPages = new int[termCount];
        final int[] pageCounts = new int[termCount];
        Arrays.fill(firstPages, -1);
        final PageBuilder builder = new PageBuilder(Math.max(termCount, 1), Math.max(localDocIds.length, 1));
        int physicalPageIndex = builder.startPhysicalPage();
        int usedInPhysicalPage = 0;
        int positionRecordIndex = 0;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int start = starts[termIndex];
            final int end = starts[termIndex + 1];
            if (start == end) {
                continue;
            }
            final boolean positional = positionalTerms[termIndex];
            firstPages[termIndex] = builder.pageCount();
            int index = start;
            while (index < end) {
                final int remainingBudget = pageTargetBytes - usedInPhysicalPage;
                final PagePreview preview = previewPage(
                        index,
                        end,
                        remainingBudget,
                        localDocIds,
                        frequencies,
                        positional,
                        positionReferences,
                        positionRecordIndex,
                        g5DocIdCodecProfile,
                        g5PositionProfile,
                        pageTargetBytes);
                if (preview == null) {
                    if (usedInPhysicalPage == 0) {
                        throw new IllegalArgumentException("G5 posting record exceeds the configured page target.");
                    }
                    physicalPageIndex = builder.startPhysicalPage();
                    usedInPhysicalPage = 0;
                    continue;
                }
                final int payloadOffset = builder.payloadLength();
                builder.writePagePayload(index, preview.endExclusive, preview.docIdCodecId,
                        preview.positionMode,
                        preview.docLaneLength,
                        preview.valueLaneLength, preview.positionReferenceLaneLength, localDocIds, frequencies,
                        positional, positionReferences, positionRecordIndex, g5PositionProfile, pageTargetBytes);
                builder.addPage(
                        termIndex,
                        physicalPageIndex,
                        preview.positionMode,
                        payloadOffset,
                        usedInPhysicalPage,
                        STRUCTURAL_METADATA_BYTES + preview.payloadLength(),
                        preview.payloadLength(),
                        preview.endExclusive - index,
                        localDocIds[index],
                        localDocIds[index],
                        localDocIds[preview.endExclusive - 1],
                        preview.endExclusive < end ? localDocIds[preview.endExclusive] : NO_NEXT_PAGE_FIRST_LOCAL_DOC_ID,
                        preview.docIdCodecId,
                        0,
                        preview.docLaneLength,
                        preview.docLaneLength,
                        preview.valueLaneLength,
                        preview.docLaneLength + preview.valueLaneLength,
                        preview.positionReferenceLaneLength);
                usedInPhysicalPage = Math.addExact(usedInPhysicalPage, STRUCTURAL_METADATA_BYTES + preview.payloadLength());
                builder.setPhysicalPageUsedBytes(physicalPageIndex, usedInPhysicalPage);
                if (positional) {
                    positionRecordIndex = Math.addExact(positionRecordIndex, preview.endExclusive - index);
                }
                index = preview.endExclusive;
            }
            pageCounts[termIndex] = builder.pageCount() - firstPages[termIndex];
        }
        if (positionRecordIndex != positionReferences.recordCount()) {
            throw new IllegalArgumentException("G5 positional reference source was not fully consumed.");
        }
        return new ResidentPersistentG5PrimaryLayout(
                firstPages,
                pageCounts,
                builder.pageArrays(),
                builder.physicalPageStarts(),
                builder.physicalPageUsedBytes(),
                builder.payloadBytes(),
                builder.externalPositionRecords(positionReferences.recordCount()));
    }

    private static void applyRetainedPositionCounts(
            final int[] frequencies,
            final boolean[] positionalTerms,
            final int[] starts,
            final ResidentPersistentG5PositionReferenceSource positionReferences) {
        int recordIndex = 0;
        for (int termIndex = 0; termIndex < positionalTerms.length; termIndex++) {
            if (!positionalTerms[termIndex]) {
                continue;
            }
            for (int evidenceIndex = starts[termIndex]; evidenceIndex < starts[termIndex + 1]; evidenceIndex++) {
                frequencies[evidenceIndex] = positionReferences.positionCountAt(recordIndex);
                recordIndex++;
            }
        }
    }

    private static PagePreview previewPage(
            final int start,
            final int end,
            final int budget,
            final int[] localDocIds,
            final int[] frequencies,
            final boolean positional,
            final ResidentPersistentG5PositionReferenceSource positionReferences,
            final int firstPositionRecordIndex,
            final ResidentG5DocIdCodecProfile g5DocIdCodecProfile,
            final ResidentG5PositionProfile g5PositionProfile,
            final int pageTargetBytes) {
        int index = start;
        int valueLaneLength = 0;
        int deltaDocLaneLength = 0;
        boolean deltaFeasible = g5DocIdCodecProfile.enables(ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7);
        boolean bitmapFeasible = g5DocIdCodecProfile.enables(ResidentG5DocIdPageCodec.DOCID_BITMAP);
        boolean contiguousFeasible = g5DocIdCodecProfile.enables(ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL);
        int acceptedDeltaDocLaneLength = -1;
        int acceptedBitmapDocLaneLength = -1;
        int acceptedContiguousDocLaneLength = -1;
        int acceptedValueLaneLength = 0;
        int acceptedPositionReferenceLaneLength = 0;
        int acceptedPositionMode = ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID;
        ResidentG5DocIdPageCodec acceptedCodec = null;
        final int firstLocalDocId = localDocIds[start];
        final PositionLaneSizer positionSizer = positional
                ? new PositionLaneSizer(positionReferences, firstPositionRecordIndex, g5PositionProfile, pageTargetBytes)
                : null;
        while (index < end) {
            if (localDocIds[index] < firstLocalDocId) {
                throw new IllegalArgumentException("G5 localDocIds must be strictly increasing.");
            }
            final int nextDeltaDocLaneLength;
            if (index == start) {
                nextDeltaDocLaneLength = deltaDocLaneLength;
            } else {
                final int delta = Math.subtractExact(localDocIds[index], localDocIds[index - 1]);
                if (delta <= 0) {
                    throw new IllegalArgumentException("G5 localDocIds must be strictly increasing.");
                }
                nextDeltaDocLaneLength = Math.addExact(
                        deltaDocLaneLength,
                        ResidentDeltaPack7CodecV0.encodedLength(delta));
            }
            final int nextValueLaneLength = Math.addExact(
                    valueLaneLength,
                    ResidentDeltaPack7CodecV0.encodedLength(frequencies[index]));
            if (positionSizer != null) {
                positionSizer.append(index - start, frequencies[index]);
            }
            final int positionBytes = positionSizer == null ? 0 : positionSizer.length;
            final int commonPayloadLength = Math.addExact(nextValueLaneLength, positionBytes);
            int feasibleCount = 0;
            if (deltaFeasible) {
                deltaFeasible = fitsBudget(nextDeltaDocLaneLength, commonPayloadLength, budget);
                if (deltaFeasible) {
                    feasibleCount++;
                    acceptedDeltaDocLaneLength = nextDeltaDocLaneLength;
                }
            }
            final int nextBitmapDocLaneLength = bitmapDocLaneLength(firstLocalDocId, localDocIds[index]);
            if (bitmapFeasible) {
                bitmapFeasible = fitsBudget(nextBitmapDocLaneLength, commonPayloadLength, budget);
                if (bitmapFeasible) {
                    feasibleCount++;
                    acceptedBitmapDocLaneLength = nextBitmapDocLaneLength;
                }
            }
            if (contiguousFeasible) {
                contiguousFeasible = localDocIds[index] == firstLocalDocId + (index - start)
                        && fitsBudget(0, commonPayloadLength, budget);
                if (contiguousFeasible) {
                    feasibleCount++;
                    acceptedContiguousDocLaneLength = 0;
                }
            }
            if (feasibleCount == 0) {
                if (index == start) {
                    return null;
                }
                break;
            }
            deltaDocLaneLength = nextDeltaDocLaneLength;
            valueLaneLength = nextValueLaneLength;
            acceptedValueLaneLength = valueLaneLength;
            acceptedPositionReferenceLaneLength = positionBytes;
            acceptedPositionMode = positionSizer == null
                    ? ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID : positionSizer.mode;
            acceptedCodec = chooseCodec(
                    deltaFeasible,
                    acceptedDeltaDocLaneLength,
                    bitmapFeasible,
                    acceptedBitmapDocLaneLength,
                    contiguousFeasible,
                    acceptedContiguousDocLaneLength,
                    commonPayloadLength);
            index++;
        }
        if (acceptedCodec == null) {
            throw new IllegalArgumentException("G5 doc-id codec profile cannot represent the logical page.");
        }
        return new PagePreview(
                index,
                persistentDocIdCodecId(acceptedCodec),
                acceptedPositionMode,
                selectedDocLaneLength(
                        acceptedCodec,
                        acceptedDeltaDocLaneLength,
                        acceptedBitmapDocLaneLength,
                        acceptedContiguousDocLaneLength),
                acceptedValueLaneLength,
                acceptedPositionReferenceLaneLength);
    }

    /** Accumulates one candidate page. Its first rejected posting is retried in a fresh page. */
    private static final class PositionLaneSizer {
        private final ResidentPersistentG5PositionReferenceSource references;
        private final int firstRecord;
        private final ResidentG5PositionProfile profile;
        private final int inlineBudget;
        private int inlineBytes;
        private int mixedPayloadBytes;
        private int externalBytes;
        private int mode;
        private int length;

        private PositionLaneSizer(
                final ResidentPersistentG5PositionReferenceSource references,
                final int firstRecord,
                final ResidentG5PositionProfile profile,
                final int pageTargetBytes) {
            this.references = references;
            this.firstRecord = firstRecord;
            this.profile = profile;
            this.inlineBudget = inlineBudgetBytes(pageTargetBytes, profile);
        }

        private void append(final int ordinal, final int frequency) {
            final int record = Math.addExact(this.firstRecord, ordinal);
            validatePositionCountAgreement(this.references, record, frequency);
            final int reference = positionReferenceEncodedValue(this.references, record, ordinal == 0);
            this.externalBytes = Math.addExact(this.externalBytes, ResidentDeltaPack7CodecV0.encodedLength(reference));
            this.length = this.externalBytes;
            this.mode = ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID;
            if (this.profile.enables(ResidentG5PositionMode.POSITION_MIXED)) {
                final int bytes = this.references.positionEncodedBytesAt(record);
                final boolean inline = frequency <= this.profile.maxInlinePositionCount()
                        && bytes <= this.inlineBudget - this.inlineBytes;
                if (inline) {
                    this.inlineBytes += bytes;
                }
                this.mixedPayloadBytes = Math.addExact(this.mixedPayloadBytes,
                        inline ? bytes : MIXED_EXTERNAL_REFERENCE_BYTES);
                final int mixedBytes = Math.addExact(this.mixedPayloadBytes, selectorBytes(ordinal + 1));
                if (this.profile.mixedStorageMode() == ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED
                        || !this.profile.enables(ResidentG5PositionMode.POSITION_EXTERNAL)
                        || mixedBytes <= this.externalBytes) {
                    this.mode = ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID;
                    this.length = mixedBytes;
                }
            }
        }
    }

    private static int selectorBytes(final int postingCount) {
        return (postingCount + Byte.SIZE - 1) >>> 3;
    }

    private static int inlineBudgetBytes(final int pageTargetBytes, final ResidentG5PositionProfile profile) {
        return (int) (((long) pageTargetBytes * (long) profile.inlinePositionBudgetRatioBasisPoints()) / 10_000L);
    }

    private static boolean fitsBudget(
            final int docLaneLength,
            final int commonPayloadLength,
            final int budget) {
        final int encodedBytes = Math.addExact(
                STRUCTURAL_METADATA_BYTES,
                Math.addExact(docLaneLength, commonPayloadLength));
        return encodedBytes <= budget;
    }

    private static int bitmapDocLaneLength(final int firstLocalDocId, final int lastLocalDocId) {
        final long range = (long) lastLocalDocId - (long) firstLocalDocId + 1L;
        if (range <= 0L) {
            throw new IllegalArgumentException("G5 bitmap doc-id range must be positive.");
        }
        final long wordCount = (range + Long.SIZE - 1L) >>> 6;
        final long bytes = Math.multiplyExact(wordCount, Long.BYTES);
        if (bytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("G5 bitmap doc-id lane exceeds supported page size.");
        }
        return (int) bytes;
    }

    private static ResidentG5DocIdPageCodec chooseCodec(
            final boolean deltaFeasible,
            final int deltaDocLaneLength,
            final boolean bitmapFeasible,
            final int bitmapDocLaneLength,
            final boolean contiguousFeasible,
            final int contiguousDocLaneLength,
            final int commonPayloadLength) {
        ResidentG5DocIdPageCodec bestCodec = null;
        int bestBytes = Integer.MAX_VALUE;
        int bestCost = Integer.MAX_VALUE;
        int bestAdvanceCost = Integer.MAX_VALUE;
        if (deltaFeasible) {
            bestCodec = ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7;
            bestBytes = Math.addExact(deltaDocLaneLength, commonPayloadLength);
            bestCost = codecTraversalCost(bestCodec);
            bestAdvanceCost = codecAdvanceCost(bestCodec);
        }
        if (bitmapFeasible) {
            bestCodec = betterCodec(
                    bestCodec,
                    bestBytes,
                    bestCost,
                    bestAdvanceCost,
                    ResidentG5DocIdPageCodec.DOCID_BITMAP,
                    Math.addExact(bitmapDocLaneLength, commonPayloadLength));
            bestBytes = Math.addExact(docLaneLengthForCodec(bestCodec, deltaDocLaneLength, bitmapDocLaneLength,
                    contiguousDocLaneLength), commonPayloadLength);
            bestCost = codecTraversalCost(bestCodec);
            bestAdvanceCost = codecAdvanceCost(bestCodec);
        }
        if (contiguousFeasible) {
            bestCodec = betterCodec(
                    bestCodec,
                    bestBytes,
                    bestCost,
                    bestAdvanceCost,
                    ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL,
                    Math.addExact(contiguousDocLaneLength, commonPayloadLength));
        }
        return bestCodec;
    }

    private static ResidentG5DocIdPageCodec betterCodec(
            final ResidentG5DocIdPageCodec current,
            final int currentBytes,
            final int currentCost,
            final int currentAdvanceCost,
            final ResidentG5DocIdPageCodec candidate,
            final int candidateBytes) {
        if (current == null) {
            return candidate;
        }
        if (candidateBytes < currentBytes) {
            return candidate;
        }
        if (candidateBytes > currentBytes) {
            return current;
        }
        final int candidateCost = codecTraversalCost(candidate);
        if (candidateCost < currentCost) {
            return candidate;
        }
        if (candidateCost > currentCost) {
            return current;
        }
        final int candidateAdvanceCost = codecAdvanceCost(candidate);
        if (candidateAdvanceCost < currentAdvanceCost) {
            return candidate;
        }
        if (candidateAdvanceCost > currentAdvanceCost) {
            return current;
        }
        return persistentDocIdCodecId(candidate) < persistentDocIdCodecId(current) ? candidate : current;
    }

    private static int codecTraversalCost(final ResidentG5DocIdPageCodec codec) {
        return switch (codec) {
            case DOCID_CONTIGUOUS_ALL -> 1;
            case DOCID_BITMAP -> 2;
            case DOCID_DELTA_PACK7 -> 3;
        };
    }

    private static int codecAdvanceCost(final ResidentG5DocIdPageCodec codec) {
        return codecTraversalCost(codec);
    }

    private static int selectedDocLaneLength(
            final ResidentG5DocIdPageCodec codec,
            final int deltaDocLaneLength,
            final int bitmapDocLaneLength,
            final int contiguousDocLaneLength) {
        return docLaneLengthForCodec(codec, deltaDocLaneLength, bitmapDocLaneLength, contiguousDocLaneLength);
    }

    private static int docLaneLengthForCodec(
            final ResidentG5DocIdPageCodec codec,
            final int deltaDocLaneLength,
            final int bitmapDocLaneLength,
            final int contiguousDocLaneLength) {
        return switch (codec) {
            case DOCID_DELTA_PACK7 -> deltaDocLaneLength;
            case DOCID_BITMAP -> bitmapDocLaneLength;
            case DOCID_CONTIGUOUS_ALL -> contiguousDocLaneLength;
        };
    }

    private static int persistentDocIdCodecId(final ResidentG5DocIdPageCodec codec) {
        return switch (codec) {
            case DOCID_DELTA_PACK7 -> ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID;
            case DOCID_BITMAP -> ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID;
            case DOCID_CONTIGUOUS_ALL -> ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID;
        };
    }

    ByteBuffer logicalPageDirectoryBytes() {
        final ByteBuffer buffer = ByteBuffer.allocate(LOGICAL_PAGE_RECORD_BYTES * this.pageTermIndexes.length)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (int index = 0; index < this.pageTermIndexes.length; index++) {
            buffer.putInt(this.pageTermIndexes[index]);
            buffer.putInt(this.pagePhysicalPageIndexes[index]);
            buffer.putInt(this.pagePayloadOffsets[index]);
            buffer.putInt(this.pageOffsets[index]);
            buffer.putInt(this.pageLogicalLengths[index]);
            buffer.putInt(this.pagePayloadLengths[index]);
            buffer.putInt(STRUCTURAL_METADATA_BYTES);
            buffer.putInt(this.pageDocIdCodecIds[index]);
            buffer.putInt(ResidentPersistentFormat.G5_OCCURRENCE_COUNT_PACK7_VALUE_CODEC_ID);
            buffer.putInt(this.pagePositionModes[index]);
            buffer.putInt(FLAGS);
            buffer.putInt(this.pagePostingCounts[index]);
            buffer.putInt(this.pageBaseLocalDocIds[index]);
            buffer.putInt(this.pageFirstLocalDocIds[index]);
            buffer.putInt(this.pageLastLocalDocIds[index]);
            buffer.putInt(this.pageNextFirstLocalDocIds[index]);
            buffer.putInt(this.pageDocLaneOffsets[index]);
            buffer.putInt(this.pageDocLaneLengths[index]);
            buffer.putInt(this.pageValueLaneOffsets[index]);
            buffer.putInt(this.pageValueLaneLengths[index]);
            buffer.putInt(this.pagePositionReferenceLaneOffsets[index]);
            buffer.putInt(this.pagePositionReferenceLaneLengths[index]);
            buffer.putInt(0);
            buffer.putInt(0);
            buffer.putLong(0L);
            buffer.putLong(0L);
        }
        return buffer.flip();
    }

    int logicalPageCount() {
        return this.pageTermIndexes.length;
    }

    boolean[] externalPositionRecordsCopy() {
        return Arrays.copyOf(this.externalPositionRecords, this.externalPositionRecords.length);
    }

    boolean hasMixedPositionPages() {
        for (final int positionMode : this.pagePositionModes) {
            if (positionMode == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID) {
                return true;
            }
        }
        return false;
    }

    void patchMixedExternalReferences(
            final ResidentPersistentG5PositionReferenceSource positionReferences,
            final ResidentG5PositionMixedStorageMode storageMode) {
        Objects.requireNonNull(positionReferences, "positionReferences");
        Objects.requireNonNull(storageMode, "storageMode");
        int sourceRecordIndex = 0;
        for (int pageIndex = 0; pageIndex < this.pageTermIndexes.length; pageIndex++) {
            if (this.pagePositionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID) {
                continue;
            }
            if (this.pagePositionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID) {
                sourceRecordIndex = Math.addExact(sourceRecordIndex, this.pagePostingCounts[pageIndex]);
                continue;
            }
            if (this.pagePositionModes[pageIndex] != ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID) {
                throw corrupt("G5 patch found unsupported positional mode.");
            }
            final int payloadOffset = this.pagePayloadOffsets[pageIndex];
            final int laneStart = payloadOffset + this.pagePositionReferenceLaneOffsets[pageIndex];
            final int laneLimit = laneStart + this.pagePositionReferenceLaneLengths[pageIndex];
            final int selectorLength = selectorBytes(this.pagePostingCounts[pageIndex]);
            int streamPosition = laneStart + selectorLength;
            for (int postingIndex = 0; postingIndex < this.pagePostingCounts[pageIndex]; postingIndex++) {
                final boolean inline = (this.payload[laneStart + (postingIndex >>> 3)]
                        & (MIXED_SELECTOR_INLINE_BIT << (postingIndex & 7))) != 0;
                if (inline) {
                    streamPosition = skipInlinePayload(streamPosition, laneLimit);
                    if (storageMode == ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED) {
                        sourceRecordIndex++;
                    }
                } else {
                    if (sourceRecordIndex >= positionReferences.recordCount()) {
                        throw corrupt("G5 mixed patch has too few position references.");
                    }
                    putLittleEndianInt(this.payload, streamPosition, positionReferences.recordOffsetAt(sourceRecordIndex));
                    streamPosition = Math.addExact(streamPosition, MIXED_EXTERNAL_REFERENCE_BYTES);
                    sourceRecordIndex++;
                }
            }
        }
        if (sourceRecordIndex != positionReferences.recordCount()) {
            throw corrupt("G5 mixed patch left unreferenced position records.");
        }
    }

    void patchMixedExternalReferences(final ResidentPersistentG5PositionReferenceSource positionReferences) {
        patchMixedExternalReferences(
                positionReferences,
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED);
    }

    private int skipInlinePayload(final int offset, final int limit) {
        final long decodedCount = ResidentDeltaPack7CodecV0.readUnsignedInt(this.payload, offset, limit);
        final int positionCount = ResidentDeltaPack7CodecV0.decodedValue(decodedCount);
        int cursor = ResidentDeltaPack7CodecV0.nextOffset(decodedCount);
        for (int index = 0; index < positionCount; index++) {
            final long decodedPosition = ResidentDeltaPack7CodecV0.readUnsignedInt(this.payload, cursor, limit);
            cursor = ResidentDeltaPack7CodecV0.nextOffset(decodedPosition);
        }
        return cursor;
    }

    private int validateInlinePayload(final int offset, final int limit, final int expectedPositionCount) {
        final long decodedCount = ResidentDeltaPack7CodecV0.readUnsignedInt(this.payload, offset, limit);
        final int positionCount = ResidentDeltaPack7CodecV0.decodedValue(decodedCount);
        if (positionCount != expectedPositionCount) {
            throw corrupt("G5 mixed inline position count does not match the occurrence lane.");
        }
        int cursor = ResidentDeltaPack7CodecV0.nextOffset(decodedCount);
        int previousPosition = -1;
        for (int index = 0; index < positionCount; index++) {
            final long decodedPosition = ResidentDeltaPack7CodecV0.readUnsignedInt(this.payload, cursor, limit);
            final int value = ResidentDeltaPack7CodecV0.decodedValue(decodedPosition);
            if (index > 0 && value <= 0) {
                throw corrupt("G5 mixed inline position deltas must be positive.");
            }
            final int position = index == 0 ? value : Math.addExact(previousPosition, value);
            if (position < 0 || position <= previousPosition) {
                throw corrupt("G5 mixed inline positions must be strictly increasing.");
            }
            previousPosition = position;
            cursor = ResidentDeltaPack7CodecV0.nextOffset(decodedPosition);
        }
        return cursor;
    }

    PositionReferenceCursor openPositionReferenceCursor(final int pageIndex) {
        if (pageIndex < 0 || pageIndex >= this.pageTermIndexes.length) {
            throw new IndexOutOfBoundsException("G5 page index is outside the layout page directory.");
        }
        if (this.pagePositionModes[pageIndex] != ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID) {
            throw new IllegalArgumentException("G5 page does not carry external positional references.");
        }
        return new PositionReferenceCursor(this, pageIndex);
    }

    void validatePositionReferences(
            final ResidentPersistentPositionsArtifact.Descriptor positionsDescriptor,
            final ResidentPersistentResourceBounds bounds) throws java.io.IOException {
        validatePositionReferences(
                positionsDescriptor,
                bounds,
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED);
    }

    void validatePositionReferences(
            final ResidentPersistentPositionsArtifact.Descriptor positionsDescriptor,
            final ResidentPersistentResourceBounds bounds,
            final ResidentG5PositionMixedStorageMode storageMode) throws java.io.IOException {
        Objects.requireNonNull(positionsDescriptor, "positionsDescriptor");
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(storageMode, "storageMode");
        if (positionsDescriptor.fileLength() > Integer.MAX_VALUE) {
            throw corrupt("G5 position reference validation requires int-addressable .gdbpos offsets.");
        }
        long decodedReferences = 0L;
        try (ResidentPersistentPositionsArtifact.ResidentPersistentPositionRecordCursor recordCursor =
                positionsDescriptor.openRecordCursor(bounds)) {
            for (int pageIndex = 0; pageIndex < this.pageTermIndexes.length; pageIndex++) {
                if (this.pagePositionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID) {
                    validateNoPositionReferenceLane(pageIndex);
                    continue;
                }
                if (this.pagePositionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID) {
                    decodedReferences = validateMixedPositionReferences(
                            pageIndex,
                            positionsDescriptor,
                            recordCursor,
                            decodedReferences,
                            storageMode);
                    continue;
                }
                final PositionReferenceCursor pageCursor = openPositionReferenceCursor(pageIndex);
                while (pageCursor.next()) {
                    final int referencedOffset = pageCursor.positionRecordOffset();
                    if ((long) referencedOffset < positionsDescriptor.payloadOffset()
                            || (long) referencedOffset >= Math.addExact(
                                    positionsDescriptor.payloadOffset(),
                                    positionsDescriptor.payloadLength())) {
                        throw corrupt("G5 positional reference points outside the positions payload.");
                    }
                    if (!recordCursor.next()) {
                        throw corrupt("G5 positional page references more records than the positions artifact owns.");
                    }
                    if (referencedOffset != recordCursor.currentRecordStartOffset()) {
                        throw corrupt("G5 positional reference does not point to a positions record start.");
                    }
                    if (pageCursor.occurrenceCount() != recordCursor.currentPositionCount()) {
                        throw corrupt("G5 occurrence count does not match the referenced positions record count.");
                    }
                    decodedReferences++;
                }
            }
            if (decodedReferences != positionsDescriptor.recordCount() || recordCursor.next()) {
                throw corrupt("G5 positions artifact contains records not referenced by the primary layout.");
            }
        } catch (final IllegalArgumentException | IndexOutOfBoundsException | ArithmeticException exception) {
            throw corrupt("G5 positional reference validation failed.", exception);
        }
    }

    void validatePositionReferences(final ResidentPersistentG5PositionReferenceSource positionReferences) {
        validatePositionReferences(
                positionReferences,
                ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED);
    }

    void validatePositionReferences(
            final ResidentPersistentG5PositionReferenceSource positionReferences,
            final ResidentG5PositionMixedStorageMode storageMode) {
        Objects.requireNonNull(positionReferences, "positionReferences");
        Objects.requireNonNull(storageMode, "storageMode");
        int decodedReferences = 0;
        try {
            for (int pageIndex = 0; pageIndex < this.pageTermIndexes.length; pageIndex++) {
                if (this.pagePositionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID) {
                    validateNoPositionReferenceLane(pageIndex);
                    continue;
                }
                if (this.pagePositionModes[pageIndex] == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID) {
                    decodedReferences = validateMixedPositionReferences(
                            pageIndex,
                            positionReferences,
                            decodedReferences,
                            storageMode);
                    continue;
                }
                final PositionReferenceCursor pageCursor = openPositionReferenceCursor(pageIndex);
                while (pageCursor.next()) {
                    if (decodedReferences >= positionReferences.recordCount()) {
                        throw corrupt("G5 positional page references more writer-produced records than available.");
                    }
                    if (pageCursor.positionRecordOffset() != positionReferences.recordOffsetAt(decodedReferences)) {
                        throw corrupt("G5 positional reference does not match the writer-produced record start.");
                    }
                    if (pageCursor.occurrenceCount() != positionReferences.positionCountAt(decodedReferences)) {
                        throw corrupt("G5 occurrence count does not match the writer-produced position count.");
                    }
                    decodedReferences++;
                }
            }
            if (decodedReferences != positionReferences.recordCount()) {
                throw corrupt("G5 writer-produced positions contain records not referenced by the primary layout.");
            }
        } catch (final IllegalArgumentException | IndexOutOfBoundsException | ArithmeticException exception) {
            throw corrupt("G5 writer-derived positional reference validation failed.", exception);
        }
    }

    private long validateMixedPositionReferences(
            final int pageIndex,
            final ResidentPersistentPositionsArtifact.Descriptor positionsDescriptor,
            final ResidentPersistentPositionsArtifact.ResidentPersistentPositionRecordCursor recordCursor,
            final long decodedReferences,
            final ResidentG5PositionMixedStorageMode storageMode) throws java.io.IOException {
        long decoded = decodedReferences;
        int streamPosition = mixedStreamStart(pageIndex);
        final int laneLimit = mixedLaneLimit(pageIndex);
        int valuePosition = this.pagePayloadOffsets[pageIndex] + this.pageValueLaneOffsets[pageIndex];
        final int valueLimit = valuePosition + this.pageValueLaneLengths[pageIndex];
        for (int postingIndex = 0; postingIndex < this.pagePostingCounts[pageIndex]; postingIndex++) {
            final long decodedValue = ResidentDeltaPack7CodecV0.readUnsignedInt(this.payload, valuePosition, valueLimit);
            final int count = ResidentDeltaPack7CodecV0.decodedValue(decodedValue);
            valuePosition = ResidentDeltaPack7CodecV0.nextOffset(decodedValue);
            final boolean inline = mixedInlineSelector(pageIndex, postingIndex);
            if (inline) {
                streamPosition = validateInlinePayload(
                        streamPosition,
                        laneLimit,
                        count);
                if (storageMode == ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED) {
                    continue;
                }
            } else {
                if (!recordCursor.next()) {
                    throw corrupt("G5 mixed positional page references more records than the positions artifact owns.");
                }
                final int referencedOffset = littleEndianInt(this.payload, streamPosition);
                if ((long) referencedOffset < positionsDescriptor.payloadOffset()
                        || (long) referencedOffset >= Math.addExact(
                                positionsDescriptor.payloadOffset(),
                                positionsDescriptor.payloadLength())) {
                    throw corrupt("G5 mixed positional reference points outside the positions payload.");
                }
                if (referencedOffset != recordCursor.currentRecordStartOffset()) {
                    throw corrupt("G5 mixed positional reference does not point to a positions record start.");
                }
                streamPosition = Math.addExact(streamPosition, MIXED_EXTERNAL_REFERENCE_BYTES);
            }
            if (inline && !recordCursor.next()) {
                throw corrupt("G5 mixed positional page references more records than the positions artifact owns.");
            }
            if (count != recordCursor.currentPositionCount()) {
                throw corrupt("G5 mixed occurrence count does not match the positions record count.");
            }
            decoded++;
        }
        if (valuePosition != valueLimit || streamPosition != laneLimit) {
            throw corrupt("G5 mixed positional page contains trailing lane bytes.");
        }
        return decoded;
    }

    private int validateMixedPositionReferences(
            final int pageIndex,
            final ResidentPersistentG5PositionReferenceSource positionReferences,
            final int decodedReferences,
            final ResidentG5PositionMixedStorageMode storageMode) {
        int decoded = decodedReferences;
        int streamPosition = mixedStreamStart(pageIndex);
        final int laneLimit = mixedLaneLimit(pageIndex);
        int valuePosition = this.pagePayloadOffsets[pageIndex] + this.pageValueLaneOffsets[pageIndex];
        final int valueLimit = valuePosition + this.pageValueLaneLengths[pageIndex];
        for (int postingIndex = 0; postingIndex < this.pagePostingCounts[pageIndex]; postingIndex++) {
            final long decodedValue = ResidentDeltaPack7CodecV0.readUnsignedInt(this.payload, valuePosition, valueLimit);
            final int count = ResidentDeltaPack7CodecV0.decodedValue(decodedValue);
            valuePosition = ResidentDeltaPack7CodecV0.nextOffset(decodedValue);
            final boolean inline = mixedInlineSelector(pageIndex, postingIndex);
            if (inline) {
                streamPosition = validateInlinePayload(
                        streamPosition,
                        laneLimit,
                        count);
                if (storageMode == ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED) {
                    continue;
                }
            } else {
                if (decoded >= positionReferences.recordCount()) {
                    throw corrupt("G5 mixed positional page references more writer-produced records than available.");
                }
                final int referencedOffset = littleEndianInt(this.payload, streamPosition);
                if (referencedOffset != positionReferences.recordOffsetAt(decoded)) {
                    throw corrupt("G5 mixed positional reference does not match the writer-produced record start.");
                }
                streamPosition = Math.addExact(streamPosition, MIXED_EXTERNAL_REFERENCE_BYTES);
            }
            if (inline && decoded >= positionReferences.recordCount()) {
                throw corrupt("G5 mixed positional page references more writer-produced records than available.");
            }
            if (count != positionReferences.positionCountAt(decoded)) {
                throw corrupt("G5 mixed occurrence count does not match the writer-produced position count.");
            }
            decoded++;
        }
        if (valuePosition != valueLimit || streamPosition != laneLimit) {
            throw corrupt("G5 mixed positional page contains trailing lane bytes.");
        }
        return decoded;
    }

    private void validateNoPositionReferenceLane(final int pageIndex) {
        if (this.pagePositionReferenceLaneLengths[pageIndex] != 0
                || this.pagePositionReferenceLaneOffsets[pageIndex]
                        != Math.addExact(
                                this.pageValueLaneOffsets[pageIndex],
                                this.pageValueLaneLengths[pageIndex])) {
            throw corrupt("G5 POSITION_NONE page must not carry a positional reference lane.");
        }
    }

    private int mixedStreamStart(final int pageIndex) {
        return this.pagePayloadOffsets[pageIndex]
                + this.pagePositionReferenceLaneOffsets[pageIndex]
                + selectorBytes(this.pagePostingCounts[pageIndex]);
    }

    private int mixedLaneLimit(final int pageIndex) {
        return this.pagePayloadOffsets[pageIndex]
                + this.pagePositionReferenceLaneOffsets[pageIndex]
                + this.pagePositionReferenceLaneLengths[pageIndex];
    }

    private boolean mixedInlineSelector(final int pageIndex, final int postingIndex) {
        final int selectorStart = this.pagePayloadOffsets[pageIndex] + this.pagePositionReferenceLaneOffsets[pageIndex];
        return (this.payload[selectorStart + (postingIndex >>> 3)]
                & (MIXED_SELECTOR_INLINE_BIT << (postingIndex & 7))) != 0;
    }

    private static int positionReferenceEncodedValue(
            final ResidentPersistentG5PositionReferenceSource positionReferences,
            final int recordIndex,
            final boolean firstInPage) {
        final int offset = positionReferences.recordOffsetAt(recordIndex);
        if (firstInPage) {
            return offset;
        }
        final int previousOffset = positionReferences.recordOffsetAt(recordIndex - 1);
        final int delta = Math.subtractExact(offset, previousOffset);
        if (delta <= 0) {
            throw new IllegalArgumentException("G5 position record offsets must be strictly increasing.");
        }
        return delta;
    }

    private static void validatePositionCountAgreement(
            final ResidentPersistentG5PositionReferenceSource positionReferences,
            final int recordIndex,
            final int occurrenceCount) {
        if (recordIndex < 0 || recordIndex >= positionReferences.recordCount()) {
            throw new IllegalArgumentException("G5 positional reference source does not cover every positional posting.");
        }
        if (positionReferences.positionCountAt(recordIndex) != occurrenceCount) {
            throw new IllegalArgumentException(
                    "G5 positional reference source count must match the posting occurrence count.");
        }
    }

    private static CorruptBarrelException corrupt(final String message) {
        return new CorruptBarrelException(message);
    }

    private static CorruptBarrelException corrupt(final String message, final Throwable cause) {
        return new CorruptBarrelException(message, cause);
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

    private static void putLittleEndianInt(final byte[] target, final int offset, final int value) {
        target[offset] = (byte) value;
        target[offset + 1] = (byte) (value >>> 8);
        target[offset + 2] = (byte) (value >>> 16);
        target[offset + 3] = (byte) (value >>> 24);
    }

    private static int littleEndianInt(final byte[] bytes, final int offset) {
        return (bytes[offset] & 0xff)
                | ((bytes[offset + 1] & 0xff) << 8)
                | ((bytes[offset + 2] & 0xff) << 16)
                | ((bytes[offset + 3] & 0xff) << 24);
    }

    private record PagePreview(
            int endExclusive,
            int docIdCodecId,
            int positionMode,
            int docLaneLength,
            int valueLaneLength,
            int positionReferenceLaneLength) {
        int payloadLength() {
            return Math.addExact(
                    Math.addExact(this.docLaneLength, this.valueLaneLength),
                    this.positionReferenceLaneLength);
        }
    }

    static final class PositionReferenceCursor {

        private final ResidentPersistentG5PrimaryLayout layout;
        private final int pageIndex;
        private final int docLimit;
        private final int valueLimit;
        private final int referenceLimit;
        private int remaining;
        private int docPosition;
        private int valuePosition;
        private int referencePosition;
        private int bitmapWordIndex;
        private long bitmapWord;
        private int previousLocalDocId = -1;
        private int previousReferenceOffset = -1;
        private int currentLocalDocId = -1;
        private int currentOccurrenceCount = -1;
        private int currentPositionRecordOffset = -1;

        private PositionReferenceCursor(final ResidentPersistentG5PrimaryLayout layout, final int pageIndex) {
            this.layout = layout;
            this.pageIndex = pageIndex;
            final int payloadOffset = layout.pagePayloadOffsets[pageIndex];
            this.docPosition = payloadOffset + layout.pageDocLaneOffsets[pageIndex];
            this.docLimit = this.docPosition + layout.pageDocLaneLengths[pageIndex];
            this.valuePosition = payloadOffset + layout.pageValueLaneOffsets[pageIndex];
            this.valueLimit = this.valuePosition + layout.pageValueLaneLengths[pageIndex];
            this.referencePosition = payloadOffset + layout.pagePositionReferenceLaneOffsets[pageIndex];
            this.referenceLimit = this.referencePosition + layout.pagePositionReferenceLaneLengths[pageIndex];
            this.remaining = layout.pagePostingCounts[pageIndex];
        }

        boolean next() {
            try {
                if (this.remaining == 0) {
                    validateConsumed();
                    return false;
                }
                final int postingIndex = this.layout.pagePostingCounts[this.pageIndex] - this.remaining;
                this.currentLocalDocId = nextLocalDocId(postingIndex);
                final long decodedValue = ResidentDeltaPack7CodecV0.readUnsignedInt(
                        this.layout.payload,
                        this.valuePosition,
                        this.valueLimit);
                this.currentOccurrenceCount = ResidentDeltaPack7CodecV0.decodedValue(decodedValue);
                this.valuePosition = ResidentDeltaPack7CodecV0.nextOffset(decodedValue);
                if (this.currentOccurrenceCount <= 0) {
                    throw corrupt("G5 decoded occurrence count must be positive.");
                }
                final long decodedReference = ResidentDeltaPack7CodecV0.readUnsignedInt(
                        this.layout.payload,
                        this.referencePosition,
                        this.referenceLimit);
                final int referenceValue = ResidentDeltaPack7CodecV0.decodedValue(decodedReference);
                this.referencePosition = ResidentDeltaPack7CodecV0.nextOffset(decodedReference);
                if (postingIndex == 0) {
                    this.currentPositionRecordOffset = referenceValue;
                } else {
                    if (referenceValue <= 0) {
                        throw corrupt("G5 position-reference delta must be positive.");
                    }
                    this.currentPositionRecordOffset = Math.addExact(this.previousReferenceOffset, referenceValue);
                }
                if (this.currentPositionRecordOffset < 0) {
                    throw corrupt("G5 position-reference offset must be non-negative.");
                }
                if (postingIndex > 0 && this.currentPositionRecordOffset <= this.previousReferenceOffset) {
                    throw corrupt("G5 position-reference offsets must be strictly increasing within a page.");
                }
                this.previousLocalDocId = this.currentLocalDocId;
                this.previousReferenceOffset = this.currentPositionRecordOffset;
                this.remaining--;
                return true;
            } catch (final IllegalArgumentException | IndexOutOfBoundsException | ArithmeticException exception) {
                throw corrupt("G5 positional reference cursor failed to decode a page lane.", exception);
            }
        }

        private int nextLocalDocId(final int postingIndex) {
            final int codecId = this.layout.pageDocIdCodecIds[this.pageIndex];
            if (codecId == ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID) {
                return Math.addExact(this.layout.pageFirstLocalDocIds[this.pageIndex], postingIndex);
            }
            if (codecId == ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID) {
                return nextBitmapLocalDocId();
            }
            if (postingIndex == 0) {
                return this.layout.pageFirstLocalDocIds[this.pageIndex];
            }
            if (codecId == ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID) {
                final long decodedDoc = ResidentDeltaPack7CodecV0.readUnsignedInt(
                        this.layout.payload,
                        this.docPosition,
                        this.docLimit);
                final int delta = ResidentDeltaPack7CodecV0.decodedValue(decodedDoc);
                if (delta <= 0) {
                    throw corrupt("G5 doc-id delta must be positive after the first posting.");
                }
                this.docPosition = ResidentDeltaPack7CodecV0.nextOffset(decodedDoc);
                return Math.addExact(this.previousLocalDocId, delta);
            }
            throw corrupt("G5 positional reference cursor found an unsupported doc-id codec.");
        }

        private int nextBitmapLocalDocId() {
            while (this.bitmapWord == 0L) {
                if (this.docPosition >= this.docLimit) {
                    throw corrupt("G5 bitmap doc-id lane ended before all postings were decoded.");
                }
                this.bitmapWord = littleEndianLong(this.layout.payload, this.docPosition);
                this.docPosition = Math.addExact(this.docPosition, Long.BYTES);
                this.bitmapWordIndex++;
            }
            final int bit = Long.numberOfTrailingZeros(this.bitmapWord);
            this.bitmapWord &= this.bitmapWord - 1L;
            return Math.addExact(
                    this.layout.pageFirstLocalDocIds[this.pageIndex],
                    Math.addExact((this.bitmapWordIndex - 1) << 6, bit));
        }

        int localDocId() {
            return this.currentLocalDocId;
        }

        int occurrenceCount() {
            return this.currentOccurrenceCount;
        }

        int positionRecordOffset() {
            return this.currentPositionRecordOffset;
        }

        private void validateConsumed() {
            if (this.docPosition != this.docLimit
                    || this.valuePosition != this.valueLimit
                    || this.referencePosition != this.referenceLimit) {
                throw corrupt("G5 positional page lane payload was not consumed exactly.");
            }
        }
    }

    private static final class PageBuilder {

        private int[] termIndexes;
        private int[] physicalPageIndexes;
        private int[] payloadOffsets;
        private int[] pageOffsets;
        private int[] logicalLengths;
        private int[] payloadLengths;
        private int[] postingCounts;
        private int[] baseLocalDocIds;
        private int[] firstLocalDocIds;
        private int[] lastLocalDocIds;
        private int[] nextFirstLocalDocIds;
        private int[] docIdCodecIds;
        private int[] docLaneOffsets;
        private int[] docLaneLengths;
        private int[] valueLaneOffsets;
        private int[] valueLaneLengths;
        private int[] positionModes;
        private int[] positionReferenceLaneOffsets;
        private int[] positionReferenceLaneLengths;
        private boolean[] externalPositionRecords;
        private int pageCount;
        private int[] physicalPageStarts;
        private int[] physicalPageUsedBytes;
        private int physicalPageCount;
        private byte[] payload;
        private int payloadLength;

        PageBuilder(final int pageCapacity, final int payloadCapacity) {
            this.termIndexes = new int[pageCapacity];
            this.physicalPageIndexes = new int[pageCapacity];
            this.payloadOffsets = new int[pageCapacity];
            this.pageOffsets = new int[pageCapacity];
            this.logicalLengths = new int[pageCapacity];
            this.payloadLengths = new int[pageCapacity];
            this.postingCounts = new int[pageCapacity];
            this.baseLocalDocIds = new int[pageCapacity];
            this.firstLocalDocIds = new int[pageCapacity];
            this.lastLocalDocIds = new int[pageCapacity];
            this.nextFirstLocalDocIds = new int[pageCapacity];
            this.docIdCodecIds = new int[pageCapacity];
            this.docLaneOffsets = new int[pageCapacity];
            this.docLaneLengths = new int[pageCapacity];
            this.valueLaneOffsets = new int[pageCapacity];
            this.valueLaneLengths = new int[pageCapacity];
            this.positionModes = new int[pageCapacity];
            this.positionReferenceLaneOffsets = new int[pageCapacity];
            this.positionReferenceLaneLengths = new int[pageCapacity];
            this.externalPositionRecords = new boolean[payloadCapacity];
            this.physicalPageStarts = new int[Math.max(pageCapacity, 1)];
            this.physicalPageUsedBytes = new int[Math.max(pageCapacity, 1)];
            this.payload = new byte[Math.max(payloadCapacity, 1)];
        }

        int startPhysicalPage() {
            ensurePhysicalPageCapacity();
            if (this.physicalPageCount == 0) {
                this.physicalPageStarts[this.physicalPageCount] = 0;
            } else {
                this.physicalPageStarts[this.physicalPageCount] = Math.addExact(
                        this.physicalPageStarts[this.physicalPageCount - 1],
                        this.physicalPageUsedBytes[this.physicalPageCount - 1]);
            }
            this.physicalPageUsedBytes[this.physicalPageCount] = 0;
            this.physicalPageCount++;
            return this.physicalPageCount - 1;
        }

        int pageCount() {
            return this.pageCount;
        }

        int payloadLength() {
            return this.payloadLength;
        }

        void setPhysicalPageUsedBytes(final int physicalPageIndex, final int usedBytes) {
            this.physicalPageUsedBytes[physicalPageIndex] = usedBytes;
        }

        void writePagePayload(
                final int start,
                final int end,
                final int docIdCodecId,
                final int positionMode,
                final int docLaneLength,
                final int valueLaneLength,
                final int positionReferenceLaneLength,
                final int[] localDocIds,
                final int[] frequencies,
                final boolean positional,
                final ResidentPersistentG5PositionReferenceSource positionReferences,
                final int firstPositionRecordIndex,
                final ResidentG5PositionProfile profile,
                final int pageTargetBytes) {
            ensurePayloadCapacity(Math.addExact(
                    Math.addExact(docLaneLength, valueLaneLength),
                    positionReferenceLaneLength));
            final int docLimit = this.payloadLength + docLaneLength;
            final int valueLimit = docLimit + valueLaneLength;
            final int referenceLimit = valueLimit + positionReferenceLaneLength;
            int docPosition = this.payloadLength;
            int valuePosition = docLimit;
            int referencePosition = valueLimit;
            int mixedInlineBytes = 0;
            if (positionMode == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID) {
                referencePosition = Math.addExact(referencePosition, selectorBytes(end - start));
            }
            if (docIdCodecId == ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID) {
                writeBitmapDocIdLane(start, end, localDocIds, docPosition, docLimit);
                docPosition = docLimit;
            } else if (docIdCodecId != ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID
                    && docIdCodecId != ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID) {
                throw new IllegalStateException("Unsupported G5 doc-id codec selected by page planner.");
            }
            for (int index = start; index < end; index++) {
                if (docIdCodecId == ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID && index > start) {
                    final int delta = Math.subtractExact(localDocIds[index], localDocIds[index - 1]);
                    docPosition = ResidentDeltaPack7CodecV0.writeUnsignedInt(delta, this.payload, docPosition, docLimit);
                }
                valuePosition = ResidentDeltaPack7CodecV0.writeUnsignedInt(
                        frequencies[index],
                        this.payload,
                        valuePosition,
                        valueLimit);
                if (positional) {
                    final int recordIndex = Math.addExact(firstPositionRecordIndex, index - start);
                    validatePositionCountAgreement(positionReferences, recordIndex, frequencies[index]);
                    if (positionMode == ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID) {
                        final int referenceValue = positionReferenceEncodedValue(
                                positionReferences,
                                recordIndex,
                                recordIndex == firstPositionRecordIndex);
                        referencePosition = ResidentDeltaPack7CodecV0.writeUnsignedInt(
                                referenceValue,
                                this.payload,
                                referencePosition,
                                referenceLimit);
                        markExternal(recordIndex);
                    } else if (positionMode == ResidentPersistentFormat.G5_POSITION_MIXED_MODE_ID) {
                        if (mixedInline(positionReferences, recordIndex, mixedInlineBytes, profile, pageTargetBytes)) {
                            final int postingOffset = index - start;
                            final int selectorOffset = valueLimit + (postingOffset >>> 3);
                            this.payload[selectorOffset] = (byte) (this.payload[selectorOffset]
                                    | (MIXED_SELECTOR_INLINE_BIT << (postingOffset & 7)));
                            referencePosition = writeInlineRecord(
                                referencePosition,
                                referenceLimit,
                                positionReferences,
                                recordIndex);
                            mixedInlineBytes = Math.addExact(
                                    mixedInlineBytes,
                                    positionReferences.positionEncodedBytesAt(recordIndex));
                        } else {
                            markExternal(recordIndex);
                            putLittleEndianInt(this.payload, referencePosition, 0);
                            referencePosition = Math.addExact(referencePosition, MIXED_EXTERNAL_REFERENCE_BYTES);
                        }
                    } else {
                        throw new IllegalStateException("Unsupported G5 positional mode selected by page planner.");
                    }
                }
            }
            if (docPosition != docLimit || valuePosition != valueLimit || referencePosition != referenceLimit) {
                throw new IllegalStateException("G5 lane byte accounting failed.");
            }
            this.payloadLength = referenceLimit;
        }

        private static boolean mixedInline(
                final ResidentPersistentG5PositionReferenceSource positionReferences,
                final int recordIndex,
                final int alreadyInlineBytes,
                final ResidentG5PositionProfile profile,
                final int pageTargetBytes) {
            return positionReferences.positionCountAt(recordIndex) <= profile.maxInlinePositionCount()
                    && Math.addExact(alreadyInlineBytes, positionReferences.positionEncodedBytesAt(recordIndex))
                    <= inlineBudgetBytes(pageTargetBytes, profile);
        }

        private int writeInlineRecord(
                final int position,
                final int limit,
                final ResidentPersistentG5PositionReferenceSource positionReferences,
                final int recordIndex) {
            int cursor = ResidentDeltaPack7CodecV0.writeUnsignedInt(
                    positionReferences.positionCountAt(recordIndex),
                    this.payload,
                    position,
                    limit);
            int previousPosition = -1;
            for (int positionIndex = 0; positionIndex < positionReferences.positionCountAt(recordIndex); positionIndex++) {
                final int current = positionReferences.positionAt(recordIndex, positionIndex);
                final int value = positionIndex == 0 ? current : Math.subtractExact(current, previousPosition);
                if (positionIndex > 0 && value <= 0) {
                    throw new IllegalArgumentException("Inline positions must be strictly increasing.");
                }
                cursor = ResidentDeltaPack7CodecV0.writeUnsignedInt(value, this.payload, cursor, limit);
                previousPosition = current;
            }
            return cursor;
        }

        private void markExternal(final int recordIndex) {
            ensureExternalPositionRecordCapacity(recordIndex + 1);
            this.externalPositionRecords[recordIndex] = true;
        }

        private static void putLittleEndianInt(final byte[] target, final int offset, final int value) {
            target[offset] = (byte) value;
            target[offset + 1] = (byte) (value >>> 8);
            target[offset + 2] = (byte) (value >>> 16);
            target[offset + 3] = (byte) (value >>> 24);
        }

        private void writeBitmapDocIdLane(
                final int start,
                final int end,
                final int[] localDocIds,
                final int docPosition,
                final int docLimit) {
            final int firstLocalDocId = localDocIds[start];
            for (int index = start; index < end; index++) {
                final int relative = Math.subtractExact(localDocIds[index], firstLocalDocId);
                final int byteOffset = docPosition + (relative >>> 3);
                if (byteOffset < docPosition || byteOffset >= docLimit) {
                    throw new IllegalStateException("G5 bitmap doc-id lane byte accounting failed.");
                }
                this.payload[byteOffset] = (byte) (this.payload[byteOffset] | (1 << (relative & 7)));
            }
        }

        void addPage(
                final int termIndex,
                final int physicalPageIndex,
                final int positionMode,
                final int payloadOffset,
                final int pageOffset,
                final int logicalLength,
                final int payloadLength,
                final int postingCount,
                final int baseLocalDocId,
                final int firstLocalDocId,
                final int lastLocalDocId,
                final int nextFirstLocalDocId,
                final int docIdCodecId,
                final int docLaneOffset,
                final int docLaneLength,
                final int valueLaneOffset,
                final int valueLaneLength,
                final int positionReferenceLaneOffset,
                final int positionReferenceLaneLength) {
            ensurePageCapacity();
            final int index = this.pageCount;
            this.termIndexes[index] = termIndex;
            this.physicalPageIndexes[index] = physicalPageIndex;
            this.positionModes[index] = positionMode;
            this.payloadOffsets[index] = payloadOffset;
            this.pageOffsets[index] = pageOffset;
            this.logicalLengths[index] = logicalLength;
            this.payloadLengths[index] = payloadLength;
            this.postingCounts[index] = postingCount;
            this.baseLocalDocIds[index] = baseLocalDocId;
            this.firstLocalDocIds[index] = firstLocalDocId;
            this.lastLocalDocIds[index] = lastLocalDocId;
            this.nextFirstLocalDocIds[index] = nextFirstLocalDocId;
            this.docIdCodecIds[index] = docIdCodecId;
            this.docLaneOffsets[index] = docLaneOffset;
            this.docLaneLengths[index] = docLaneLength;
            this.valueLaneOffsets[index] = valueLaneOffset;
            this.valueLaneLengths[index] = valueLaneLength;
            this.positionReferenceLaneOffsets[index] = positionReferenceLaneOffset;
            this.positionReferenceLaneLengths[index] = positionReferenceLaneLength;
            this.pageCount++;
        }

        PageArrays pageArrays() {
            return new PageArrays(
                    Arrays.copyOf(this.termIndexes, this.pageCount),
                    Arrays.copyOf(this.physicalPageIndexes, this.pageCount),
                    Arrays.copyOf(this.payloadOffsets, this.pageCount),
                    Arrays.copyOf(this.pageOffsets, this.pageCount),
                    Arrays.copyOf(this.logicalLengths, this.pageCount),
                    Arrays.copyOf(this.payloadLengths, this.pageCount),
                    Arrays.copyOf(this.postingCounts, this.pageCount),
                    Arrays.copyOf(this.baseLocalDocIds, this.pageCount),
                    Arrays.copyOf(this.firstLocalDocIds, this.pageCount),
                    Arrays.copyOf(this.lastLocalDocIds, this.pageCount),
                    Arrays.copyOf(this.nextFirstLocalDocIds, this.pageCount),
                    Arrays.copyOf(this.docIdCodecIds, this.pageCount),
                    Arrays.copyOf(this.docLaneOffsets, this.pageCount),
                    Arrays.copyOf(this.docLaneLengths, this.pageCount),
                    Arrays.copyOf(this.valueLaneOffsets, this.pageCount),
                    Arrays.copyOf(this.valueLaneLengths, this.pageCount),
                    Arrays.copyOf(this.positionModes, this.pageCount),
                    Arrays.copyOf(this.positionReferenceLaneOffsets, this.pageCount),
                    Arrays.copyOf(this.positionReferenceLaneLengths, this.pageCount));
        }

        int[] physicalPageStarts() {
            return Arrays.copyOf(this.physicalPageStarts, this.physicalPageCount);
        }

        int[] physicalPageUsedBytes() {
            return Arrays.copyOf(this.physicalPageUsedBytes, this.physicalPageCount);
        }

        byte[] payloadBytes() {
            return Arrays.copyOf(this.payload, this.payloadLength);
        }

        boolean[] externalPositionRecords(final int recordCount) {
            if (recordCount == 0) {
                return new boolean[0];
            }
            ensureExternalPositionRecordCapacity(recordCount);
            return Arrays.copyOf(this.externalPositionRecords, recordCount);
        }

        private void ensurePageCapacity() {
            if (this.pageCount < this.termIndexes.length) {
                return;
            }
            final int next = Math.addExact(this.termIndexes.length, Math.max(this.termIndexes.length, 1));
            this.termIndexes = Arrays.copyOf(this.termIndexes, next);
            this.physicalPageIndexes = Arrays.copyOf(this.physicalPageIndexes, next);
            this.payloadOffsets = Arrays.copyOf(this.payloadOffsets, next);
            this.pageOffsets = Arrays.copyOf(this.pageOffsets, next);
            this.logicalLengths = Arrays.copyOf(this.logicalLengths, next);
            this.payloadLengths = Arrays.copyOf(this.payloadLengths, next);
            this.postingCounts = Arrays.copyOf(this.postingCounts, next);
            this.baseLocalDocIds = Arrays.copyOf(this.baseLocalDocIds, next);
            this.firstLocalDocIds = Arrays.copyOf(this.firstLocalDocIds, next);
            this.lastLocalDocIds = Arrays.copyOf(this.lastLocalDocIds, next);
            this.nextFirstLocalDocIds = Arrays.copyOf(this.nextFirstLocalDocIds, next);
            this.docIdCodecIds = Arrays.copyOf(this.docIdCodecIds, next);
            this.docLaneOffsets = Arrays.copyOf(this.docLaneOffsets, next);
            this.docLaneLengths = Arrays.copyOf(this.docLaneLengths, next);
            this.valueLaneOffsets = Arrays.copyOf(this.valueLaneOffsets, next);
            this.valueLaneLengths = Arrays.copyOf(this.valueLaneLengths, next);
            this.positionModes = Arrays.copyOf(this.positionModes, next);
            this.positionReferenceLaneOffsets = Arrays.copyOf(this.positionReferenceLaneOffsets, next);
            this.positionReferenceLaneLengths = Arrays.copyOf(this.positionReferenceLaneLengths, next);
        }

        private void ensurePhysicalPageCapacity() {
            if (this.physicalPageCount < this.physicalPageStarts.length) {
                return;
            }
            final int next = Math.addExact(
                    this.physicalPageStarts.length,
                    Math.max(this.physicalPageStarts.length, 1));
            this.physicalPageStarts = Arrays.copyOf(this.physicalPageStarts, next);
            this.physicalPageUsedBytes = Arrays.copyOf(this.physicalPageUsedBytes, next);
        }

        private void ensurePayloadCapacity(final int additionalBytes) {
            final int required = Math.addExact(this.payloadLength, additionalBytes);
            if (required <= this.payload.length) {
                return;
            }
            int next = this.payload.length;
            while (next < required) {
                next = Math.addExact(next, Math.max(next, 1));
            }
            this.payload = Arrays.copyOf(this.payload, next);
        }

        private void ensureExternalPositionRecordCapacity(final int required) {
            if (required <= this.externalPositionRecords.length) {
                return;
            }
            int next = this.externalPositionRecords.length;
            while (next < required) {
                next = Math.addExact(next, Math.max(next, 1));
            }
            this.externalPositionRecords = Arrays.copyOf(this.externalPositionRecords, next);
        }
    }

    private record PageArrays(
            int[] termIndexes,
            int[] physicalPageIndexes,
            int[] payloadOffsets,
            int[] pageOffsets,
            int[] logicalLengths,
            int[] payloadLengths,
            int[] postingCounts,
            int[] baseLocalDocIds,
            int[] firstLocalDocIds,
            int[] lastLocalDocIds,
            int[] nextFirstLocalDocIds,
            int[] docIdCodecIds,
            int[] docLaneOffsets,
            int[] docLaneLengths,
            int[] valueLaneOffsets,
            int[] valueLaneLengths,
            int[] positionModes,
            int[] positionReferenceLaneOffsets,
            int[] positionReferenceLaneLengths) {
    }
}

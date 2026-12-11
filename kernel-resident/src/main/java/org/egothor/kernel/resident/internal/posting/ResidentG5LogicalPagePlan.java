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

import java.util.Arrays;

/**
 * Immutable non-persistent G5 logical-page planning result.
 */
final class ResidentG5LogicalPagePlan {

    static final int UNKNOWN_NEXT_LOCAL_DOC_ID = -1;
    static final int STRUCTURAL_METADATA_BYTES = 112;

    private final ResidentG5PageOwner owner;
    private final int logicalPageBudgetBytes;
    private final ResidentG5DocIdCodecId docIdCodecId;
    private final ResidentG5ValueCodecId valueCodecId;
    private final ResidentG5PositionMode positionMode;
    private final int flags;
    private final int postingCount;
    private final int baseLocalDocId;
    private final int firstLocalDocId;
    private final int lastLocalDocId;
    private final int nextPageFirstLocalDocId;
    private final ResidentG5LanePlan docIdLane;
    private final ResidentG5LanePlan valueLane;
    private final ResidentG5LanePlan positionReferenceLane;
    private final byte[] docIdLaneBytes;
    private final byte[] valueLaneBytes;

    ResidentG5LogicalPagePlan(
            final ResidentG5PageOwner owner,
            final int logicalPageBudgetBytes,
            final ResidentG5DocIdCodecId docIdCodecId,
            final ResidentG5ValueCodecId valueCodecId,
            final ResidentG5PositionMode positionMode,
            final int flags,
            final int postingCount,
            final int baseLocalDocId,
            final int firstLocalDocId,
            final int lastLocalDocId,
            final int nextPageFirstLocalDocId,
            final ResidentG5LanePlan docIdLane,
            final ResidentG5LanePlan valueLane,
            final ResidentG5LanePlan positionReferenceLane,
            final byte[] docIdLaneBytes,
            final byte[] valueLaneBytes) {
        this.owner = requireOwner(owner);
        this.logicalPageBudgetBytes = requirePositive(logicalPageBudgetBytes, "logicalPageBudgetBytes");
        this.docIdCodecId = requireDocIdCodec(docIdCodecId);
        this.valueCodecId = requireValueCodec(valueCodecId);
        this.positionMode = requirePositionMode(positionMode);
        this.flags = flags;
        this.postingCount = requirePositive(postingCount, "postingCount");
        this.baseLocalDocId = requireNonNegative(baseLocalDocId, "baseLocalDocId");
        this.firstLocalDocId = requireNonNegative(firstLocalDocId, "firstLocalDocId");
        this.lastLocalDocId = requireNonNegative(lastLocalDocId, "lastLocalDocId");
        this.nextPageFirstLocalDocId = nextPageFirstLocalDocId;
        this.docIdLane = requireLane(docIdLane, "docIdLane", ResidentG5LaneKind.DOC_ID);
        this.valueLane = requireLane(valueLane, "valueLane", ResidentG5LaneKind.VALUE);
        this.positionReferenceLane =
                requireLane(positionReferenceLane, "positionReferenceLane", ResidentG5LaneKind.POSITION_REFERENCE);
        this.docIdLaneBytes = requireLaneBytes(docIdLaneBytes, "docIdLaneBytes", this.docIdLane.length());
        this.valueLaneBytes = requireLaneBytes(valueLaneBytes, "valueLaneBytes", this.valueLane.length());
        validatePageMetadata();
        validateDocIdLane();
        validateValueLane();
    }

    ResidentG5PageOwner owner() {
        return this.owner;
    }

    int logicalPageBudgetBytes() {
        return this.logicalPageBudgetBytes;
    }

    ResidentG5DocIdCodecId docIdCodecId() {
        return this.docIdCodecId;
    }

    ResidentG5ValueCodecId valueCodecId() {
        return this.valueCodecId;
    }

    ResidentG5PositionMode positionMode() {
        return this.positionMode;
    }

    int flags() {
        return this.flags;
    }

    int postingCount() {
        return this.postingCount;
    }

    int baseLocalDocId() {
        return this.baseLocalDocId;
    }

    int firstLocalDocId() {
        return this.firstLocalDocId;
    }

    int lastLocalDocId() {
        return this.lastLocalDocId;
    }

    int nextPageFirstLocalDocId() {
        return this.nextPageFirstLocalDocId;
    }

    ResidentG5LanePlan docIdLane() {
        return this.docIdLane;
    }

    ResidentG5LanePlan valueLane() {
        return this.valueLane;
    }

    ResidentG5LanePlan positionReferenceLane() {
        return this.positionReferenceLane;
    }

    int structuralMetadataBytes() {
        return STRUCTURAL_METADATA_BYTES;
    }

    int payloadLaneBytes() {
        return Math.addExact(this.docIdLane.length(), this.valueLane.length());
    }

    int plannedEncodedBytes() {
        return Math.addExact(STRUCTURAL_METADATA_BYTES, payloadLaneBytes());
    }

    byte[] docIdLaneBytesCopy() {
        return Arrays.copyOf(this.docIdLaneBytes, this.docIdLaneBytes.length);
    }

    byte[] valueLaneBytesCopy() {
        return Arrays.copyOf(this.valueLaneBytes, this.valueLaneBytes.length);
    }

    private void validatePageMetadata() {
        if (this.docIdCodecId != ResidentG5DocIdCodecId.DOCID_DELTA_PACK7) {
            throw new ResidentG5PlanningException("G5 logical page planning supports only DOCID_DELTA_PACK7 doc-id pages.");
        }
        if (this.valueCodecId != ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7) {
            throw new ResidentG5PlanningException("G5 logical page planning supports only occurrence-count value lanes.");
        }
        if (this.positionMode != ResidentG5PositionMode.POSITION_NONE) {
            throw new ResidentG5PlanningException("G5 logical page planning supports only POSITION_NONE planned pages.");
        }
        if (this.flags != 0) {
            throw new ResidentG5PlanningException("G5 logical page planning flags must be zero.");
        }
        if (this.docIdLane.codecId() != this.docIdCodecId.persistentId()) {
            throw new ResidentG5PlanningException("G5 doc-id lane codec id does not match page metadata.");
        }
        if (this.valueLane.codecId() != this.valueCodecId.persistentId()) {
            throw new ResidentG5PlanningException("G5 value lane codec id does not match page metadata.");
        }
        if (this.positionReferenceLane.codecId() != 0) {
            throw new ResidentG5PlanningException("G5 logical page planning position-reference lane codec id must be zero.");
        }
        if (this.baseLocalDocId != this.firstLocalDocId) {
            throw new ResidentG5PlanningException("baseLocalDocId must equal firstLocalDocId.");
        }
        if (this.lastLocalDocId < this.firstLocalDocId) {
            throw new ResidentG5PlanningException("lastLocalDocId must be greater than or equal to firstLocalDocId.");
        }
        if (this.nextPageFirstLocalDocId != UNKNOWN_NEXT_LOCAL_DOC_ID
                && this.nextPageFirstLocalDocId <= this.lastLocalDocId) {
            throw new ResidentG5PlanningException("nextPageFirstLocalDocId must be greater than lastLocalDocId.");
        }
        if (this.docIdLane.offset() != 0) {
            throw new ResidentG5PlanningException("G5 logical page planning doc-id lane must start at page payload offset zero.");
        }
        if (this.valueLane.offset() != this.docIdLane.endOffset()) {
            throw new ResidentG5PlanningException("G5 logical page planning value lane must start after the doc-id lane.");
        }
        if (this.positionReferenceLane.offset() != this.valueLane.endOffset()
                || this.positionReferenceLane.length() != 0) {
            throw new ResidentG5PlanningException(
                    "G5 logical page planning position-reference lane must be absent and zero-length.");
        }
        if (plannedEncodedBytes() > this.logicalPageBudgetBytes) {
            throw new ResidentG5PlanningException("Planned logical page exceeds the supplied budget.");
        }
    }

    private void validateDocIdLane() {
        if (this.postingCount == 1) {
            if (this.docIdLaneBytes.length != 0) {
                throw new ResidentG5PlanningException("Single-posting G5 doc-id lane must be empty.");
            }
            if (this.lastLocalDocId != this.firstLocalDocId) {
                throw new ResidentG5PlanningException("Single-posting page lastLocalDocId must equal firstLocalDocId.");
            }
            return;
        }
        int position = 0;
        int previousLocalDocId = this.baseLocalDocId;
        for (int index = 1; index < this.postingCount; index++) {
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.docIdLaneBytes,
                    position,
                    this.docIdLaneBytes.length);
            final int delta = ResidentDeltaPack7CodecV0.decodedValue(decoded);
            if (delta <= 0) {
                throw new ResidentG5PlanningException("G5 doc-id delta must be positive after the first posting.");
            }
            final int localDocId;
            try {
                localDocId = Math.addExact(previousLocalDocId, delta);
            } catch (ArithmeticException exception) {
                throw new ResidentG5PlanningException("G5 doc-id delta addition overflowed.", exception);
            }
            if (localDocId <= previousLocalDocId) {
                throw new ResidentG5PlanningException("G5 doc-id lane must decode to strict increasing localDocIds.");
            }
            previousLocalDocId = localDocId;
            position = ResidentDeltaPack7CodecV0.nextOffset(decoded);
        }
        if (position != this.docIdLaneBytes.length) {
            throw new ResidentG5PlanningException("G5 doc-id lane contains trailing bytes.");
        }
        if (previousLocalDocId != this.lastLocalDocId) {
            throw new ResidentG5PlanningException("G5 doc-id lane does not agree with lastLocalDocId.");
        }
    }

    private void validateValueLane() {
        int position = 0;
        for (int index = 0; index < this.postingCount; index++) {
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    this.valueLaneBytes,
                    position,
                    this.valueLaneBytes.length);
            final int occurrenceCount = ResidentDeltaPack7CodecV0.decodedValue(decoded);
            if (occurrenceCount <= 0) {
                throw new ResidentG5PlanningException("G5 occurrence-count value must be positive.");
            }
            position = ResidentDeltaPack7CodecV0.nextOffset(decoded);
        }
        if (position != this.valueLaneBytes.length) {
            throw new ResidentG5PlanningException("G5 value lane contains trailing bytes.");
        }
    }

    private static ResidentG5PageOwner requireOwner(final ResidentG5PageOwner owner) {
        if (owner == null) {
            throw new NullPointerException("owner");
        }
        return owner;
    }

    private static ResidentG5DocIdCodecId requireDocIdCodec(final ResidentG5DocIdCodecId codecId) {
        if (codecId == null) {
            throw new NullPointerException("docIdCodecId");
        }
        return codecId;
    }

    private static ResidentG5ValueCodecId requireValueCodec(final ResidentG5ValueCodecId codecId) {
        if (codecId == null) {
            throw new NullPointerException("valueCodecId");
        }
        return codecId;
    }

    private static ResidentG5PositionMode requirePositionMode(final ResidentG5PositionMode positionMode) {
        if (positionMode == null) {
            throw new NullPointerException("positionMode");
        }
        return positionMode;
    }

    private static ResidentG5LanePlan requireLane(
            final ResidentG5LanePlan lane,
            final String name,
            final ResidentG5LaneKind expectedKind) {
        if (lane == null) {
            throw new NullPointerException(name);
        }
        if (lane.kind() != expectedKind) {
            throw new ResidentG5PlanningException(name + " has the wrong G5 lane kind.");
        }
        return lane;
    }

    private static byte[] requireLaneBytes(final byte[] bytes, final String name, final int expectedLength) {
        if (bytes == null) {
            throw new NullPointerException(name);
        }
        if (bytes.length != expectedLength) {
            throw new ResidentG5PlanningException(name + " length does not match lane metadata.");
        }
        return Arrays.copyOf(bytes, bytes.length);
    }

    private static int requirePositive(final int value, final String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        return value;
    }

    private static int requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
        return value;
    }
}

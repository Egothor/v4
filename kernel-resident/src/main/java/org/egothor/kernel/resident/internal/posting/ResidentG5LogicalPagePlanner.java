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
import org.egothor.kernel.api.term.FieldTermKey;

/**
 * Non-persistent internal G5 logical page planner for synthetic evidence and resident build probes.
 */
final class ResidentG5LogicalPagePlanner {

    private static final int INITIAL_PAGE_CAPACITY = 4;

    private ResidentG5LogicalPagePlanner() {
    }

    static ResidentG5LogicalPagePlanSet planDeltaPack7OccurrencePages(
            final FieldTermKey owner,
            final int logicalPageBudgetBytes,
            final int[] localDocIds,
            final int[] occurrenceCounts) {
        return planDeltaPack7OccurrencePages(
                ResidentG5PageOwner.fieldTerm(owner),
                logicalPageBudgetBytes,
                localDocIds,
                occurrenceCounts);
    }

    static ResidentG5LogicalPagePlanSet planDeltaPack7OccurrencePages(
            final ResidentG5PageOwner owner,
            final int logicalPageBudgetBytes,
            final int[] localDocIds,
            final int[] occurrenceCounts) {
        if (localDocIds == null) {
            throw new NullPointerException("localDocIds");
        }
        return planDeltaPack7OccurrencePages(
                owner,
                logicalPageBudgetBytes,
                localDocIds,
                occurrenceCounts,
                0,
                localDocIds.length);
    }

    static ResidentG5LogicalPagePlanSet planDeltaPack7OccurrencePages(
            final ResidentG5PageOwner owner,
            final int logicalPageBudgetBytes,
            final int[] localDocIds,
            final int[] occurrenceCounts,
            final int startInclusive,
            final int endExclusive) {
        if (owner == null) {
            throw new NullPointerException("owner");
        }
        if (localDocIds == null) {
            throw new NullPointerException("localDocIds");
        }
        if (occurrenceCounts == null) {
            throw new NullPointerException("occurrenceCounts");
        }
        if (localDocIds.length != occurrenceCounts.length) {
            throw new IllegalArgumentException("localDocIds and occurrenceCounts must have identical lengths.");
        }
        if (startInclusive < 0 || endExclusive < startInclusive || endExclusive > localDocIds.length) {
            throw new IndexOutOfBoundsException("G5 planner input range is outside the posting arrays.");
        }
        if (logicalPageBudgetBytes <= 0) {
            throw new IllegalArgumentException("logicalPageBudgetBytes must be positive: " + logicalPageBudgetBytes);
        }
        if (startInclusive == endExclusive) {
            return new ResidentG5LogicalPagePlanSet(owner, new ResidentG5LogicalPagePlan[0]);
        }
        final Builder builder = new Builder(owner, logicalPageBudgetBytes);
        return builder.plan(localDocIds, occurrenceCounts, startInclusive, endExclusive);
    }

    private static final class Builder {

        private final ResidentG5PageOwner owner;
        private final int logicalPageBudgetBytes;
        private ResidentG5LogicalPagePlan[] pages = new ResidentG5LogicalPagePlan[INITIAL_PAGE_CAPACITY];
        private int pageCount;

        Builder(final ResidentG5PageOwner owner, final int logicalPageBudgetBytes) {
            this.owner = owner;
            this.logicalPageBudgetBytes = logicalPageBudgetBytes;
        }

        ResidentG5LogicalPagePlanSet plan(
                final int[] localDocIds,
                final int[] occurrenceCounts,
                final int startInclusive,
                final int endExclusive) {
            validateGlobalInputOrder(localDocIds, occurrenceCounts, startInclusive, endExclusive);
            int pageStartIndex = startInclusive;
            int postingCount = 0;
            int docLaneBytes = 0;
            int valueLaneBytes = 0;
            int previousLocalDocId = -1;
            int recordIndex = startInclusive;
            while (recordIndex < endExclusive) {
                final int localDocId = localDocIds[recordIndex];
                final int occurrenceCount = occurrenceCounts[recordIndex];
                final int additionalDocBytes = postingCount == 0
                        ? 0
                        : ResidentDeltaPack7CodecV0.encodedLength(delta(previousLocalDocId, localDocId));
                final int additionalValueBytes = ResidentDeltaPack7CodecV0.encodedLength(occurrenceCount);
                final int projectedDocLaneBytes = addExact(docLaneBytes, additionalDocBytes, "doc lane byte count");
                final int projectedValueLaneBytes = addExact(
                        valueLaneBytes,
                        additionalValueBytes,
                        "value lane byte count");
                final int projectedEncodedBytes = plannedEncodedBytes(projectedDocLaneBytes, projectedValueLaneBytes);
                if (projectedEncodedBytes > this.logicalPageBudgetBytes) {
                    if (postingCount == 0) {
                        throw new ResidentG5PlanningException(
                                "One G5 posting record cannot fit into an empty logical page budget.");
                    }
                    addPage(
                            localDocIds,
                            occurrenceCounts,
                            pageStartIndex,
                            postingCount,
                            docLaneBytes,
                            valueLaneBytes,
                            localDocId);
                    pageStartIndex = recordIndex;
                    postingCount = 0;
                    docLaneBytes = 0;
                    valueLaneBytes = 0;
                    previousLocalDocId = -1;
                } else {
                    postingCount++;
                    docLaneBytes = projectedDocLaneBytes;
                    valueLaneBytes = projectedValueLaneBytes;
                    previousLocalDocId = localDocId;
                    recordIndex++;
                }
            }
            if (postingCount > 0) {
                addPage(
                        localDocIds,
                        occurrenceCounts,
                        pageStartIndex,
                        postingCount,
                        docLaneBytes,
                        valueLaneBytes,
                        ResidentG5LogicalPagePlan.UNKNOWN_NEXT_LOCAL_DOC_ID);
            }
            return new ResidentG5LogicalPagePlanSet(this.owner, Arrays.copyOf(this.pages, this.pageCount));
        }

        private void validateGlobalInputOrder(
                final int[] localDocIds,
                final int[] occurrenceCounts,
                final int startInclusive,
                final int endExclusive) {
            int previousLocalDocId = -1;
            for (int index = startInclusive; index < endExclusive; index++) {
                final int localDocId = localDocIds[index];
                final int occurrenceCount = occurrenceCounts[index];
                if (localDocId < 0) {
                    throw new ResidentG5PlanningException("G5 localDocId must be non-negative: " + localDocId);
                }
                if (occurrenceCount <= 0) {
                    throw new ResidentG5PlanningException(
                            "G5 occurrence-count value must be positive: " + occurrenceCount);
                }
                if (index > startInclusive && localDocId <= previousLocalDocId) {
                    throw new ResidentG5PlanningException("G5 localDocIds must be strictly increasing.");
                }
                previousLocalDocId = localDocId;
            }
        }

        private void addPage(
                final int[] localDocIds,
                final int[] occurrenceCounts,
                final int pageStartIndex,
                final int postingCount,
                final int docLaneBytes,
                final int valueLaneBytes,
                final int nextPageFirstLocalDocId) {
            ensurePageCapacity(this.pageCount + 1);
            final byte[] docLane = encodeDocIdLane(localDocIds, pageStartIndex, postingCount, docLaneBytes);
            final byte[] valueLane = encodeValueLane(occurrenceCounts, pageStartIndex, postingCount, valueLaneBytes);
            final ResidentG5LanePlan docIdLane = new ResidentG5LanePlan(
                    ResidentG5LaneKind.DOC_ID,
                    ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                    0,
                    docLane.length);
            final ResidentG5LanePlan valueLanePlan = new ResidentG5LanePlan(
                    ResidentG5LaneKind.VALUE,
                    ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(),
                    docIdLane.endOffset(),
                    valueLane.length);
            final ResidentG5LanePlan positionReferenceLane = new ResidentG5LanePlan(
                    ResidentG5LaneKind.POSITION_REFERENCE,
                    0,
                    valueLanePlan.endOffset(),
                    0);
            final int firstLocalDocId = localDocIds[pageStartIndex];
            final int lastLocalDocId = localDocIds[pageStartIndex + postingCount - 1];
            this.pages[this.pageCount] = new ResidentG5LogicalPagePlan(
                    this.owner,
                    this.logicalPageBudgetBytes,
                    ResidentG5DocIdCodecId.DOCID_DELTA_PACK7,
                    ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7,
                    ResidentG5PositionMode.POSITION_NONE,
                    0,
                    postingCount,
                    firstLocalDocId,
                    firstLocalDocId,
                    lastLocalDocId,
                    nextPageFirstLocalDocId,
                    docIdLane,
                    valueLanePlan,
                    positionReferenceLane,
                    docLane,
                    valueLane);
            this.pageCount++;
        }

        private byte[] encodeDocIdLane(
                final int[] localDocIds,
                final int pageStartIndex,
                final int postingCount,
                final int expectedBytes) {
            final byte[] bytes = new byte[expectedBytes];
            int offset = 0;
            int previousLocalDocId = localDocIds[pageStartIndex];
            for (int pageRecordIndex = 1; pageRecordIndex < postingCount; pageRecordIndex++) {
                final int sourceIndex = pageStartIndex + pageRecordIndex;
                final int currentLocalDocId = localDocIds[sourceIndex];
                final int docDelta = delta(previousLocalDocId, currentLocalDocId);
                offset = ResidentDeltaPack7CodecV0.writeUnsignedInt(docDelta, bytes, offset, bytes.length);
                previousLocalDocId = currentLocalDocId;
            }
            if (offset != bytes.length) {
                throw new ResidentG5PlanningException("G5 doc-id lane byte accounting does not match encoding.");
            }
            return bytes;
        }

        private byte[] encodeValueLane(
                final int[] occurrenceCounts,
                final int pageStartIndex,
                final int postingCount,
                final int expectedBytes) {
            final byte[] bytes = new byte[expectedBytes];
            int offset = 0;
            for (int pageRecordIndex = 0; pageRecordIndex < postingCount; pageRecordIndex++) {
                final int occurrenceCount = occurrenceCounts[pageStartIndex + pageRecordIndex];
                offset = ResidentDeltaPack7CodecV0.writeUnsignedInt(occurrenceCount, bytes, offset, bytes.length);
            }
            if (offset != bytes.length) {
                throw new ResidentG5PlanningException("G5 value lane byte accounting does not match encoding.");
            }
            return bytes;
        }

        private void ensurePageCapacity(final int requiredCapacity) {
            if (requiredCapacity <= this.pages.length) {
                return;
            }
            int capacity = this.pages.length;
            while (capacity < requiredCapacity) {
                capacity = Math.multiplyExact(capacity, 2);
            }
            this.pages = Arrays.copyOf(this.pages, capacity);
        }
    }

    private static int delta(final int previousLocalDocId, final int localDocId) {
        final long delta = (long) localDocId - (long) previousLocalDocId;
        if (delta <= 0L || delta > Integer.MAX_VALUE) {
            throw new ResidentG5PlanningException("G5 localDocId delta is outside the positive int range.");
        }
        return (int) delta;
    }

    private static int plannedEncodedBytes(final int docLaneBytes, final int valueLaneBytes) {
        return addExact(
                ResidentG5LogicalPagePlan.STRUCTURAL_METADATA_BYTES,
                addExact(docLaneBytes, valueLaneBytes, "payload lane byte count"),
                "planned logical page byte count");
    }

    private static int addExact(final int left, final int right, final String description) {
        try {
            return Math.addExact(left, right);
        } catch (ArithmeticException exception) {
            throw new ResidentG5PlanningException("G5 " + description + " overflowed.", exception);
        }
    }
}

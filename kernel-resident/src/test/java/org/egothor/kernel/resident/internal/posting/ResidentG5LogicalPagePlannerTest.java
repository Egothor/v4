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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.kernel.api.term.FieldTermKey;
import org.junit.jupiter.api.Test;

final class ResidentG5LogicalPagePlannerTest {

    private static final FieldTermKey OWNER = new FieldTermKey(7, 11L, 13L);
    private static final int STRUCTURAL_BYTES = ResidentG5LogicalPagePlan.STRUCTURAL_METADATA_BYTES;

    @Test
    void plansSinglePostingWithFixedBaseAndEmptyDocIdLane() {
        final ResidentG5LogicalPagePlanSet planSet = plan(
                budgetForPayload(1),
                new int[] {42},
                new int[] {3});
        final ResidentG5LogicalPagePlan page = planSet.page(0);

        assertEquals(1, planSet.pageCount());
        assertEquals(1, page.postingCount());
        assertEquals(42, page.baseLocalDocId());
        assertEquals(42, page.firstLocalDocId());
        assertEquals(42, page.lastLocalDocId());
        assertEquals(ResidentG5LogicalPagePlan.UNKNOWN_NEXT_LOCAL_DOC_ID, page.nextPageFirstLocalDocId());
        assertEquals(0, page.docIdLane().length());
        assertArrayEquals(new byte[0], page.docIdLaneBytesCopy());
        assertArrayEquals(encode(3), page.valueLaneBytesCopy());
        assertEquals(ResidentG5DocIdCodecId.DOCID_DELTA_PACK7, page.docIdCodecId());
        assertEquals(ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7, page.valueCodecId());
        assertEquals(ResidentG5PositionMode.POSITION_NONE, page.positionMode());
    }

    @Test
    void plansMultiplePostingsInOnePageWithPositiveDocDeltas() {
        final ResidentG5LogicalPagePlan page = plan(
                budgetForPayload(7),
                new int[] {1, 2, 130},
                new int[] {1, 127, 128}).page(0);

        assertEquals(3, page.postingCount());
        assertEquals(1, page.baseLocalDocId());
        assertEquals(130, page.lastLocalDocId());
        assertArrayEquals(concat(encode(1), encode(128)), page.docIdLaneBytesCopy());
        assertArrayEquals(concat(encode(1), encode(127), encode(128)), page.valueLaneBytesCopy());
        assertEquals(3, page.docIdLane().length());
        assertEquals(4, page.valueLane().length());
        assertEquals(page.docIdLane().endOffset(), page.valueLane().offset());
        assertEquals(page.valueLane().endOffset(), page.positionReferenceLane().offset());
        assertEquals(0, page.positionReferenceLane().length());
    }

    @Test
    void splitsPageWhenNextRecordWouldExceedBudget() {
        final ResidentG5LogicalPagePlanSet planSet = plan(
                budgetForPayload(4),
                new int[] {1, 2, 3},
                new int[] {1, 1, 128});

        assertEquals(2, planSet.pageCount());
        assertEquals(2, planSet.page(0).postingCount());
        assertEquals(1, planSet.page(0).firstLocalDocId());
        assertEquals(2, planSet.page(0).lastLocalDocId());
        assertEquals(3, planSet.page(0).nextPageFirstLocalDocId());
        assertEquals(1, planSet.page(1).postingCount());
        assertEquals(3, planSet.page(1).baseLocalDocId());
        assertArrayEquals(new byte[0], planSet.page(1).docIdLaneBytesCopy());
        assertArrayEquals(encode(128), planSet.page(1).valueLaneBytesCopy());
    }

    @Test
    void acceptsRecordThatExactlyFitsBudget() {
        final ResidentG5LogicalPagePlan page = plan(
                budgetForPayload(4),
                new int[] {10, 138},
                new int[] {1, 1}).page(0);

        assertEquals(STRUCTURAL_BYTES + 4, page.plannedEncodedBytes());
        assertEquals(page.logicalPageBudgetBytes(), page.plannedEncodedBytes());
        assertEquals(2, page.postingCount());
        assertArrayEquals(encode(128), page.docIdLaneBytesCopy());
    }

    @Test
    void rejectsSingleRecordThatCannotFitEmptyPage() {
        assertThrows(
                ResidentG5PlanningException.class,
                () -> plan(STRUCTURAL_BYTES, new int[] {1}, new int[] {1}));
    }

    @Test
    void rejectsNonIncreasingLocalDocIds() {
        assertThrows(
                ResidentG5PlanningException.class,
                () -> plan(budgetForPayload(8), new int[] {1, 1}, new int[] {1, 1}));
        assertThrows(
                ResidentG5PlanningException.class,
                () -> plan(budgetForPayload(8), new int[] {2, 1}, new int[] {1, 1}));
    }

    @Test
    void rejectsNegativeLocalDocIdValues() {
        assertThrows(
                ResidentG5PlanningException.class,
                () -> plan(budgetForPayload(1), new int[] {-1}, new int[] {1}));
    }

    @Test
    void rejectsZeroOrNegativeOccurrenceCounts() {
        assertThrows(
                ResidentG5PlanningException.class,
                () -> plan(budgetForPayload(1), new int[] {1}, new int[] {0}));
        assertThrows(
                ResidentG5PlanningException.class,
                () -> plan(budgetForPayload(1), new int[] {1}, new int[] {-1}));
    }

    @Test
    void validatesOverflowSafeDocDeltaAccounting() {
        final ResidentG5LogicalPagePlan page = plan(
                budgetForPayload(7),
                new int[] {0, Integer.MAX_VALUE},
                new int[] {1, 1}).page(0);

        assertEquals(0, page.baseLocalDocId());
        assertEquals(Integer.MAX_VALUE, page.lastLocalDocId());
        assertArrayEquals(encode(Integer.MAX_VALUE), page.docIdLaneBytesCopy());
        assertThrows(
                ResidentG5PlanningException.class,
                () -> new ResidentG5LogicalPagePlan(
                        ResidentG5PageOwner.fieldTerm(OWNER),
                        budgetForPayload(6),
                        ResidentG5DocIdCodecId.DOCID_DELTA_PACK7,
                        ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7,
                        ResidentG5PositionMode.POSITION_NONE,
                        0,
                        2,
                        Integer.MAX_VALUE,
                        Integer.MAX_VALUE,
                        Integer.MAX_VALUE,
                        ResidentG5LogicalPagePlan.UNKNOWN_NEXT_LOCAL_DOC_ID,
                        new ResidentG5LanePlan(
                                ResidentG5LaneKind.DOC_ID,
                                ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                                0,
                                1),
                        new ResidentG5LanePlan(
                                ResidentG5LaneKind.VALUE,
                                ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(),
                                1,
                                2),
                        new ResidentG5LanePlan(ResidentG5LaneKind.POSITION_REFERENCE, 0, 3, 0),
                        encode(1),
                        concat(encode(1), encode(1))));
    }

    @Test
    void rejectsPlanWhenBaseDoesNotMatchFirstLocalDocId() {
        assertThrows(
                ResidentG5PlanningException.class,
                () -> new ResidentG5LogicalPagePlan(
                        ResidentG5PageOwner.fieldTerm(OWNER),
                        budgetForPayload(1),
                        ResidentG5DocIdCodecId.DOCID_DELTA_PACK7,
                        ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7,
                        ResidentG5PositionMode.POSITION_NONE,
                        0,
                        1,
                        1,
                        2,
                        2,
                        ResidentG5LogicalPagePlan.UNKNOWN_NEXT_LOCAL_DOC_ID,
                        new ResidentG5LanePlan(
                                ResidentG5LaneKind.DOC_ID,
                                ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                                0,
                                0),
                        new ResidentG5LanePlan(
                                ResidentG5LaneKind.VALUE,
                                ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(),
                                0,
                                1),
                        new ResidentG5LanePlan(ResidentG5LaneKind.POSITION_REFERENCE, 0, 1, 0),
                        new byte[0],
                        encode(1)));
    }

    @Test
    void rejectsPlanWhenLastLocalDocIdDoesNotAgreeWithDocLane() {
        assertThrows(
                ResidentG5PlanningException.class,
                () -> new ResidentG5LogicalPagePlan(
                        ResidentG5PageOwner.fieldTerm(OWNER),
                        budgetForPayload(3),
                        ResidentG5DocIdCodecId.DOCID_DELTA_PACK7,
                        ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7,
                        ResidentG5PositionMode.POSITION_NONE,
                        0,
                        2,
                        10,
                        10,
                        12,
                        ResidentG5LogicalPagePlan.UNKNOWN_NEXT_LOCAL_DOC_ID,
                        new ResidentG5LanePlan(
                                ResidentG5LaneKind.DOC_ID,
                                ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                                0,
                                1),
                        new ResidentG5LanePlan(
                                ResidentG5LaneKind.VALUE,
                                ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(),
                                1,
                                2),
                        new ResidentG5LanePlan(ResidentG5LaneKind.POSITION_REFERENCE, 0, 3, 0),
                        encode(1),
                        concat(encode(1), encode(1))));
    }

    @Test
    void rejectsInvalidNextPageHint() {
        assertThrows(
                ResidentG5PlanningException.class,
                () -> new ResidentG5LogicalPagePlan(
                        ResidentG5PageOwner.fieldTerm(OWNER),
                        budgetForPayload(1),
                        ResidentG5DocIdCodecId.DOCID_DELTA_PACK7,
                        ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7,
                        ResidentG5PositionMode.POSITION_NONE,
                        0,
                        1,
                        10,
                        10,
                        10,
                        10,
                        new ResidentG5LanePlan(
                                ResidentG5LaneKind.DOC_ID,
                                ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                                0,
                                0),
                        new ResidentG5LanePlan(
                                ResidentG5LaneKind.VALUE,
                                ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(),
                                0,
                                1),
                        new ResidentG5LanePlan(ResidentG5LaneKind.POSITION_REFERENCE, 0, 1, 0),
                        new byte[0],
                        encode(1)));
    }

    @Test
    void producesDeterministicOutputForSameInput() {
        final int[] localDocIds = {1, 2, 130, 16_514};
        final int[] occurrenceCounts = {1, 2, 128, 16_384};

        final ResidentG5LogicalPagePlanSet first = plan(budgetForPayload(8), localDocIds, occurrenceCounts);
        final ResidentG5LogicalPagePlanSet second = plan(budgetForPayload(8), localDocIds, occurrenceCounts);

        assertEquals(first.pageCount(), second.pageCount());
        for (int index = 0; index < first.pageCount(); index++) {
            assertEquals(first.page(index).firstLocalDocId(), second.page(index).firstLocalDocId());
            assertEquals(first.page(index).lastLocalDocId(), second.page(index).lastLocalDocId());
            assertEquals(first.page(index).plannedEncodedBytes(), second.page(index).plannedEncodedBytes());
            assertArrayEquals(first.page(index).docIdLaneBytesCopy(), second.page(index).docIdLaneBytesCopy());
            assertArrayEquals(first.page(index).valueLaneBytesCopy(), second.page(index).valueLaneBytesCopy());
        }
    }

    @Test
    void structuralCompatibilityFieldsUseFixedIdsAndLengthsOutsidePack7Payloads() {
        final ResidentG5LogicalPagePlan page = plan(
                budgetForPayload(4),
                new int[] {1, 2},
                new int[] {1, 128}).page(0);

        assertEquals(STRUCTURAL_BYTES, page.structuralMetadataBytes());
        assertTrue(page.structuralMetadataBytes() > ResidentDeltaPack7CodecV0.encodedLength(page.postingCount()));
        assertEquals(ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(), page.docIdLane().codecId());
        assertEquals(ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(), page.valueLane().codecId());
        assertEquals(ResidentG5PositionMode.POSITION_NONE.persistentId(), page.positionMode().persistentId());
        assertEquals(0, page.flags());
        assertEquals(0, page.positionReferenceLane().codecId());
        assertEquals(0, page.positionReferenceLane().length());
        assertEquals(ResidentG5DocIdCodecId.DOCID_DELTA_PACK7,
                ResidentG5DocIdCodecId.fromPersistentId(page.docIdLane().codecId()));
        assertEquals(ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7,
                ResidentG5ValueCodecId.fromPersistentId(page.valueLane().codecId()));
        assertEquals(ResidentG5PositionMode.POSITION_NONE,
                ResidentG5PositionMode.fromPersistentId(page.positionMode().persistentId()));
        assertThrows(ResidentG5PlanningException.class, () -> ResidentG5DocIdCodecId.fromPersistentId(99));
        assertThrows(ResidentG5PlanningException.class, () -> ResidentG5ValueCodecId.fromPersistentId(99));
        assertThrows(ResidentG5PlanningException.class, () -> ResidentG5PositionMode.fromPersistentId(99));
    }

    @Test
    void laneEndOffsetOverflowFailsWithPlanningException() {
        final ResidentG5LanePlan lane = new ResidentG5LanePlan(
                ResidentG5LaneKind.DOC_ID,
                ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                Integer.MAX_VALUE,
                1);

        assertThrows(ResidentG5PlanningException.class, lane::endOffset);
    }

    @Test
    void rejectsMismatchedLaneCodecIdsAndNonZeroFlags() {
        assertThrows(
                ResidentG5PlanningException.class,
                () -> singlePostingPage(
                        1,
                        ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId() + 1,
                        ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(),
                        0,
                        0));
        assertThrows(
                ResidentG5PlanningException.class,
                () -> singlePostingPage(
                        1,
                        ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                        ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId() + 1,
                        0,
                        0));
        assertThrows(
                ResidentG5PlanningException.class,
                () -> singlePostingPage(
                        1,
                        ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                        ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(),
                        1,
                        0));
        assertThrows(
                ResidentG5PlanningException.class,
                () -> singlePostingPage(
                        1,
                        ResidentG5DocIdCodecId.DOCID_DELTA_PACK7.persistentId(),
                        ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7.persistentId(),
                        0,
                        1));
    }

    @Test
    void supportsInternalSystemOwnerModelWithoutUserQueryVisibility() {
        final ResidentG5PageOwner owner = ResidentG5PageOwner.systemValue(4);

        assertFalse(owner.ordinaryFieldTerm());
        assertFalse(owner.userQueryVisible());
        assertThrows(
                IllegalArgumentException.class,
                () -> new ResidentG5PageOwner(ResidentG5PageOwner.Kind.SYSTEM_VALUE, 1, 0L, 0L, 4));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ResidentG5PageOwner(ResidentG5PageOwner.Kind.SYSTEM_VALUE, 0, 1L, 0L, 4));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ResidentG5PageOwner(ResidentG5PageOwner.Kind.SYSTEM_VALUE, 0, 0L, 1L, 4));
    }

    @Test
    void doesNotIntegrateWithPersistentWriterReopenOrQueryBehavior() {
        final ResidentG5LogicalPagePlan page = plan(
                budgetForPayload(1),
                new int[] {1},
                new int[] {1}).page(0);

        assertEquals(ResidentG5PositionMode.POSITION_NONE, page.positionMode());
        assertEquals(STRUCTURAL_BYTES + 1, page.plannedEncodedBytes());
        assertEquals(1, page.payloadLaneBytes());
    }

    private static ResidentG5LogicalPagePlanSet plan(
            final int logicalPageBudgetBytes,
            final int[] localDocIds,
            final int[] occurrenceCounts) {
        return ResidentG5LogicalPagePlanner.planDeltaPack7OccurrencePages(
                OWNER,
                logicalPageBudgetBytes,
                localDocIds,
                occurrenceCounts);
    }

    private static int budgetForPayload(final int payloadBytes) {
        return STRUCTURAL_BYTES + payloadBytes;
    }

    private static byte[] encode(final int value) {
        final byte[] bytes = new byte[ResidentDeltaPack7CodecV0.encodedLength(value)];
        ResidentDeltaPack7CodecV0.writeUnsignedInt(value, bytes, 0, bytes.length);
        return bytes;
    }

    private static byte[] concat(final byte[] first, final byte[] second) {
        final byte[] combined = new byte[first.length + second.length];
        System.arraycopy(first, 0, combined, 0, first.length);
        System.arraycopy(second, 0, combined, first.length, second.length);
        return combined;
    }

    private static byte[] concat(final byte[] first, final byte[] second, final byte[] third) {
        return concat(concat(first, second), third);
    }

    private static ResidentG5LogicalPagePlan singlePostingPage(
            final int occurrenceCount,
            final int docIdLaneCodecId,
            final int valueLaneCodecId,
            final int positionReferenceLaneCodecId,
            final int flags) {
        final byte[] valueLane = encode(occurrenceCount);
        return new ResidentG5LogicalPagePlan(
                ResidentG5PageOwner.fieldTerm(OWNER),
                budgetForPayload(valueLane.length),
                ResidentG5DocIdCodecId.DOCID_DELTA_PACK7,
                ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7,
                ResidentG5PositionMode.POSITION_NONE,
                flags,
                1,
                1,
                1,
                1,
                ResidentG5LogicalPagePlan.UNKNOWN_NEXT_LOCAL_DOC_ID,
                new ResidentG5LanePlan(ResidentG5LaneKind.DOC_ID, docIdLaneCodecId, 0, 0),
                new ResidentG5LanePlan(ResidentG5LaneKind.VALUE, valueLaneCodecId, 0, valueLane.length),
                new ResidentG5LanePlan(
                        ResidentG5LaneKind.POSITION_REFERENCE,
                        positionReferenceLaneCodecId,
                        valueLane.length,
                        0),
                new byte[0],
                valueLane);
    }
}

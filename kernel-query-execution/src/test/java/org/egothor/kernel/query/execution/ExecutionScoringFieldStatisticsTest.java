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

package org.egothor.kernel.query.execution;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class ExecutionScoringFieldStatisticsTest {

    @Test
    void measuredStatisticsRejectImpossibleAccumulatorCombinations() {
        assertThrows(IllegalArgumentException.class, () -> ExecutionScoringFieldStatistics.measured(0L, 1L));
        assertThrows(IllegalArgumentException.class, () -> ExecutionScoringFieldStatistics.measured(2L, 1L));
    }

    @Test
    void measuredStatisticsAcceptZeroAndPositiveAccumulatorCombinations() {
        assertDoesNotThrow(() -> ExecutionScoringFieldStatistics.measured(0L, 0L));
        assertDoesNotThrow(() -> ExecutionScoringFieldStatistics.measured(2L, 2L));
        assertDoesNotThrow(() -> ExecutionScoringFieldStatistics.measured(2L, 5L));
    }

    @Test
    void documentFieldStatisticsExposeFixedCellProfiles() {
        final ExecutionDocumentFieldStatistics measured = ExecutionDocumentFieldStatistics.measuredInt32FieldLength();
        final ExecutionDocumentFieldStatistics constant = ExecutionDocumentFieldStatistics.constantLength(5);

        assertEquals(ExecutionDocumentFieldStatisticsProfile.MEASURED_INT32_FIELD_LENGTH, measured.profile());
        assertEquals(Integer.BYTES, measured.recordSizeBytes());
        assertEquals(ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH, constant.profile());
        assertEquals(0, constant.recordSizeBytes());
        assertEquals(5, constant.constantLength());
    }

    @Test
    void fieldLengthViewBindsConstantAndMeasuredProfilesWithoutPerHitObjects() {
        final ExecutionFieldLengthView view = new ExecutionFieldLengthView();

        view.bindConstantLength(3, 7);
        assertTrue(view.bound());
        assertEquals(ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH, view.profile());
        assertEquals(0, view.recordSizeBytes());
        assertEquals(7, view.lengthOrUnavailable(2));

        view.bindMeasuredInt32(3, localDocId -> localDocId == 1 ? 0 : localDocId + 2);
        assertEquals(ExecutionDocumentFieldStatisticsProfile.MEASURED_INT32_FIELD_LENGTH, view.profile());
        assertEquals(Integer.BYTES, view.recordSizeBytes());
        assertEquals(0, view.lengthOrUnavailable(1));
        assertEquals(4, view.lengthOrUnavailable(2));

        view.clear();
        assertFalse(view.bound());
    }

    @Test
    void unavailableStatisticsFailClosedForDocumentFieldViews() {
        final ExecutionFieldLengthView view = new ExecutionFieldLengthView();
        final ExecutionScoringStatistics unavailable = ExecutionScoringStatistics.unavailable();

        assertEquals(ExecutionScoringFieldStatisticsStatus.UNAVAILABLE,
                unavailable.barrelStatistics().status());
        assertEquals(ExecutionScoringFieldStatisticsStatus.UNAVAILABLE,
                unavailable.documentFieldStatistics(2).status());
        assertFalse(unavailable.bindFieldLengthView(2, view));
        assertFalse(view.bound());
        assertFalse(unavailable.bindView(2, ExecutionScoringViewId.FIELD_LENGTH, view));
        assertFalse(view.bound());
    }

    @Test
    void unsupportedFutureViewFailsBeforeTraversal() {
        final ExecutionFieldLengthView view = new ExecutionFieldLengthView();

        assertThrows(
                IllegalArgumentException.class,
                () -> ExecutionScoringStatistics.unavailable()
                        .bindView(1, ExecutionScoringViewId.DOCUMENT_VECTOR_NORM, view));
    }
}

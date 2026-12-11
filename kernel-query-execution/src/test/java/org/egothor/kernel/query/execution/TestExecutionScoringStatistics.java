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

import java.util.Objects;

class TestExecutionScoringStatistics implements ExecutionScoringStatistics {

    private final int maxDoc;
    private final ExecutionFieldLengths fieldLengths;

    TestExecutionScoringStatistics(final int maxDoc, final ExecutionFieldLengths fieldLengths) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.maxDoc = maxDoc;
        this.fieldLengths = Objects.requireNonNull(fieldLengths, "fieldLengths");
    }

    static TestExecutionScoringStatistics measured(final int maxDoc, final ExecutionFieldLengths fieldLengths) {
        return new TestExecutionScoringStatistics(maxDoc, fieldLengths);
    }

    static TestExecutionScoringStatistics constant(final int maxDoc, final int constantLength) {
        return new TestExecutionScoringStatistics(maxDoc, localDocId -> constantLength);
    }

    @Override
    public ExecutionScoringBarrelStatistics barrelStatistics() {
        return ExecutionScoringBarrelStatistics.unavailable();
    }

    @Override
    public ExecutionScoringFieldStatistics fieldStatistics(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        long lengthSum = 0L;
        for (int localDocId = 0; localDocId < this.maxDoc; localDocId++) {
            final int length = this.fieldLengths.lengthOrUnavailable(localDocId);
            lengthSum += Math.max(1, length);
        }
        return ExecutionScoringFieldStatistics.measured(this.maxDoc, lengthSum);
    }

    @Override
    public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        return ExecutionDocumentFieldStatistics.measuredInt32FieldLength();
    }

    @Override
    public long termDocumentFrequency(final int fieldId, final long termHashHigh, final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        return ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN;
    }

    @Override
    public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        Objects.requireNonNull(target, "target");
        target.bindMeasuredInt32(this.maxDoc, this.fieldLengths);
        return true;
    }
}

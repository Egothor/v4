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
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.scoring.ScoringOptions;

final class ScoringSnapshotContext {

    private final ScalarScorerPreparationStatus status;
    private final ScoringOptions options;
    private final int fieldId;
    private final ExecutionBarrel[] barrels;
    private final ScoringFieldContext fieldContext;
    private final int failureBarrelIndex;

    private ScoringSnapshotContext(
            final ScalarScorerPreparationStatus status,
            final ScoringOptions options,
            final int fieldId,
            final ExecutionBarrel[] barrels,
            final ScoringFieldContext fieldContext,
            final int failureBarrelIndex) {
        this.status = Objects.requireNonNull(status, "status");
        this.options = Objects.requireNonNull(options, "options");
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        this.fieldId = fieldId;
        this.barrels = Objects.requireNonNull(barrels, "barrels");
        this.fieldContext = fieldContext;
        this.failureBarrelIndex = failureBarrelIndex;
    }

    static ScoringSnapshotContext prepare(
            final ExecutionSnapshot snapshot,
            final int fieldId,
            final ScoringOptions options) {
        return prepare(snapshot, fieldId, options, null);
    }

    static ScoringSnapshotContext prepare(
            final ExecutionSnapshot snapshot,
            final int fieldId,
            final ScoringOptions options,
            final ExecutionBarrel[] sharedOrder) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(options, "options");
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (options.model() == ScoringModel.BOOLEAN_FILTER) {
            return failure(options, fieldId, ScalarScorerPreparationStatus.UNSUPPORTED_MODEL, -1);
        }

        final int barrelCount = snapshot.barrelCount();
        final ExecutionBarrel[] barrels = sharedOrder == null ? new ExecutionBarrel[barrelCount] : sharedOrder;
        final boolean fieldLengthRequired = options.model() == ScoringModel.BM25;
        final ExecutionFieldLengthView fieldLengthProbe = new ExecutionFieldLengthView();
        long fieldDocumentCount = 0L;
        long fieldLengthSum = 0L;
        boolean present = false;

        for (int barrelIndex = 0; barrelIndex < barrelCount; barrelIndex++) {
            if (barrels[barrelIndex] == null) {
                barrels[barrelIndex] = snapshot.barrel(barrelIndex);
            }
            final ExecutionBarrel barrel = barrels[barrelIndex];
            final ExecutionScoringFieldStatistics fieldStatistics =
                    barrel.scoringStatistics().fieldStatistics(fieldId);
            if (fieldStatistics.status() == ExecutionScoringFieldStatisticsStatus.ABSENT) {
                continue;
            }
            if (fieldStatistics.status() == ExecutionScoringFieldStatisticsStatus.UNAVAILABLE) {
                return failure(
                        options,
                        fieldId,
                        barrels,
                        ScalarScorerPreparationStatus.FIELD_STATISTICS_UNAVAILABLE,
                        barrelIndex);
            }
            present = true;
            try {
                fieldDocumentCount = Math.addExact(fieldDocumentCount, fieldStatistics.fieldDocumentCount());
                fieldLengthSum = Math.addExact(fieldLengthSum, fieldStatistics.fieldLengthSum());
            } catch (final ArithmeticException exception) {
                return failure(
                        options,
                        fieldId,
                        barrels,
                        ScalarScorerPreparationStatus.INVALID_STATISTICS,
                        barrelIndex);
            }
            if (fieldLengthRequired) {
                fieldLengthProbe.clear();
                if (!barrel.scoringStatistics().bindFieldLengthView(fieldId, fieldLengthProbe)) {
                    return failure(
                            options,
                            fieldId,
                            barrels,
                            ScalarScorerPreparationStatus.FIELD_LENGTH_VIEW_UNSUPPORTED,
                            barrelIndex);
                }
                if (!fieldLengthProbeMatches(fieldStatistics, fieldLengthProbe)) {
                    return failure(
                            options,
                            fieldId,
                            barrels,
                            ScalarScorerPreparationStatus.INVALID_STATISTICS,
                            barrelIndex);
                }
            }
        }

        if (!present) {
            return failure(
                    options,
                    fieldId,
                    barrels,
                    ScalarScorerPreparationStatus.FIELD_STATISTICS_ABSENT,
                    -1);
        }
        if (fieldDocumentCount <= 0L) {
            return failure(
                    options,
                    fieldId,
                    barrels,
                    ScalarScorerPreparationStatus.INVALID_STATISTICS,
                    -1);
        }
        final double averageFieldLength = fieldLengthRequired
                ? (double) fieldLengthSum / (double) fieldDocumentCount
                : 0.0D;
        if (fieldLengthRequired && (!Double.isFinite(averageFieldLength) || averageFieldLength <= 0.0D)) {
            return failure(
                    options,
                    fieldId,
                    barrels,
                    ScalarScorerPreparationStatus.INVALID_STATISTICS,
                    -1);
        }

        final ScoringFieldContext fieldContext = new ScoringFieldContext(
                fieldId,
                fieldDocumentCount,
                fieldLengthSum,
                averageFieldLength,
                fieldLengthRequired);
        return new ScoringSnapshotContext(
                ScalarScorerPreparationStatus.SUCCESS,
                options,
                fieldId,
                barrels,
                fieldContext,
                -1);
    }

    private static ScoringSnapshotContext failure(
            final ScoringOptions options,
            final int fieldId,
            final ScalarScorerPreparationStatus status,
            final int failureBarrelIndex) {
        return new ScoringSnapshotContext(status, options, fieldId, new ExecutionBarrel[0],
                null, failureBarrelIndex);
    }

    private static ScoringSnapshotContext failure(
            final ScoringOptions options,
            final int fieldId,
            final ExecutionBarrel[] barrels,
            final ScalarScorerPreparationStatus status,
            final int failureBarrelIndex) {
        return new ScoringSnapshotContext(status, options, fieldId, barrels, null,
                failureBarrelIndex);
    }

    private static boolean fieldLengthProbeMatches(
            final ExecutionScoringFieldStatistics fieldStatistics,
            final ExecutionFieldLengthView fieldLengthProbe) {
        if (!fieldLengthProbe.bound()) {
            return false;
        }
        if (fieldLengthProbe.profile() != fieldStatistics.documentFieldProfile()) {
            return false;
        }
        if (fieldLengthProbe.recordSizeBytes() != fieldStatistics.documentFieldRecordSizeBytes()) {
            return false;
        }
        return fieldLengthProbe.constantLength() == fieldStatistics.constantLength();
    }

    ScalarScorerPreparationStatus status() {
        return this.status;
    }

    boolean prepared() {
        return this.status == ScalarScorerPreparationStatus.SUCCESS;
    }

    ScoringOptions options() {
        return this.options;
    }

    int fieldId() {
        return this.fieldId;
    }

    int barrelCount() {
        return this.barrels.length;
    }

    ExecutionBarrel barrel(final int barrelIndex) {
        Objects.checkIndex(barrelIndex, this.barrels.length);
        return this.barrels[barrelIndex];
    }

    ScoringFieldContext fieldContext() {
        if (this.fieldContext == null) {
            throw new IllegalStateException("Scoring snapshot context was not prepared successfully.");
        }
        return this.fieldContext;
    }

    int failureBarrelIndex() {
        return this.failureBarrelIndex;
    }
}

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

package org.egothor.kernel.ingest;

import java.util.Objects;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.TokenZoneKind;

/**
 * Immutable control-plane route for analyzer-driven document ingestion.
 */
final class AnalyzerIngestRoute {

    private final String sourceFieldName;
    private final int targetFieldId;
    private final AnalyzerId analyzerId;
    private final int fieldBoundaryGap;
    private final TokenZoneKind zoneKind;
    private final float effectiveWeight;
    private final CompiledAnalyzerPlan analyzerPlan;
    private final AnalyzerIngestRetentionMode retentionMode;
    private final boolean positionalEvidenceRequired;

    AnalyzerIngestRoute(
            final String sourceFieldName,
            final int targetFieldId,
            final AnalyzerId analyzerId,
            final int fieldBoundaryGap,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final CompiledAnalyzerPlan analyzerPlan,
            final AnalyzerIngestRetentionMode retentionMode) {
        this(
                sourceFieldName,
                targetFieldId,
                analyzerId,
                fieldBoundaryGap,
                zoneKind,
                effectiveWeight,
                analyzerPlan,
                retentionMode,
                false);
    }

    AnalyzerIngestRoute(
            final String sourceFieldName,
            final int targetFieldId,
            final AnalyzerId analyzerId,
            final int fieldBoundaryGap,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final CompiledAnalyzerPlan analyzerPlan,
            final AnalyzerIngestRetentionMode retentionMode,
            final boolean positionalEvidenceRequired) {
        this.sourceFieldName = Objects.requireNonNull(sourceFieldName, "sourceFieldName");
        if (this.sourceFieldName.isBlank()) {
            throw new IllegalArgumentException("sourceFieldName must not be blank.");
        }
        if (targetFieldId < 0) {
            throw new IllegalArgumentException("targetFieldId must be non-negative: " + targetFieldId);
        }
        this.targetFieldId = targetFieldId;
        this.analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        if (fieldBoundaryGap < 0) {
            throw new IllegalArgumentException("fieldBoundaryGap must be non-negative: " + fieldBoundaryGap);
        }
        this.fieldBoundaryGap = fieldBoundaryGap;
        this.zoneKind = Objects.requireNonNull(zoneKind, "zoneKind");
        if (!Float.isFinite(effectiveWeight) || effectiveWeight <= 0.0f) {
            throw new IllegalArgumentException("effectiveWeight must be finite and positive.");
        }
        this.effectiveWeight = effectiveWeight;
        this.analyzerPlan = Objects.requireNonNull(analyzerPlan, "analyzerPlan");
        this.retentionMode = Objects.requireNonNull(retentionMode, "retentionMode");
        this.positionalEvidenceRequired = positionalEvidenceRequired;
        if (!this.analyzerId.equals(this.analyzerPlan.analyzerId())) {
            throw new IllegalArgumentException(
                    "Compiled analyzer plan identity must match the route analyzer id before document processing.");
        }
    }

    String sourceFieldName() {
        return this.sourceFieldName;
    }

    int targetFieldId() {
        return this.targetFieldId;
    }

    AnalyzerId analyzerId() {
        return this.analyzerId;
    }

    int fieldBoundaryGap() {
        return this.fieldBoundaryGap;
    }

    TokenZoneKind zoneKind() {
        return this.zoneKind;
    }

    float effectiveWeight() {
        return this.effectiveWeight;
    }

    CompiledAnalyzerPlan analyzerPlan() {
        return this.analyzerPlan;
    }

    AnalyzerIngestRetentionMode retentionMode() {
        return this.retentionMode;
    }

    boolean positionalEvidenceRequired() {
        return this.positionalEvidenceRequired;
    }

    void requireSupportedPositionLength(final int positionLength) {
        if (this.positionalEvidenceRequired && positionLength != 1) {
            throw new IllegalArgumentException(
                    "Initial G5 positional fields require positionLength == 1: fieldId="
                            + this.targetFieldId
                            + ", positionLength="
                            + positionLength);
        }
    }
}

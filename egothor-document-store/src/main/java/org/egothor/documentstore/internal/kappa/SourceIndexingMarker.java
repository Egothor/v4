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

package org.egothor.documentstore.internal.kappa;

import java.util.List;
import java.util.Objects;

/**
 * Source-local advisory indexing marker for one stored source version or projection.
 *
 * @param source source-side evidence reference
 * @param status marker status
 * @param reason marker reason
 * @param actorReference optional safe external actor reference
 * @param requestId optional request id evidence
 * @param correlationId optional correlation id evidence
 * @param auditEvidenceReference optional audit evidence reference
 * @param reportSequence non-negative external report sequence evidence
 * @param diagnostics bounded closed diagnostics
 */
record SourceIndexingMarker(
        SourceIndexingReference source,
        SourceIndexingStatus status,
        SourceIndexingReason reason,
        String actorReference,
        String requestId,
        String correlationId,
        String auditEvidenceReference,
        long reportSequence,
        List<SourceIndexingDiagnostic> diagnostics) {

    SourceIndexingMarker {
        source = Objects.requireNonNull(source, "source");
        status = Objects.requireNonNull(status, "status");
        reason = Objects.requireNonNull(reason, "reason");
        actorReference = validateOptionalReference(actorReference, "actorReference");
        requestId = validateOptionalReference(requestId, "requestId");
        correlationId = validateOptionalReference(correlationId, "correlationId");
        auditEvidenceReference = validateOptionalReference(auditEvidenceReference, "auditEvidenceReference");
        reportSequence = KappaValidation.validateNonNegativeLong(reportSequence, "reportSequence");
        diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
        for (final SourceIndexingDiagnostic diagnostic : diagnostics) {
            Objects.requireNonNull(diagnostic, "diagnostics entry");
        }
    }

    boolean advisoryOnly() {
        return true;
    }

    boolean provesIndexContents() {
        return false;
    }

    boolean containsTargetIndexIdentity() {
        return false;
    }

    boolean requiresRawPayloadRead() {
        return false;
    }

    boolean isAuthorizationTruth() {
        return false;
    }

    boolean isRoutingTruth() {
        return false;
    }

    boolean isPhysicalLocator() {
        return false;
    }

    private static String validateOptionalReference(final String value, final String fieldName) {
        if (value == null) {
            return null;
        }
        return KappaValidation.validateReference(value, fieldName);
    }
}

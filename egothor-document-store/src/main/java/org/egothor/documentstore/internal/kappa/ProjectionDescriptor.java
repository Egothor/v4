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

import java.util.Objects;

/**
 * Bounded descriptor for one optional derived projection.
 *
 * @param projectionId projection id
 * @param kind projection kind
 * @param status projection status
 * @param domainId Kappa domain id
 * @param itemId stored item id
 * @param itemVersionId stored item-version id
 * @param fileEntryId stored file-entry id
 * @param fileVersionId stored file-version id
 * @param extractorKind extractor kind identifier
 * @param extractorVersion extractor version identifier
 * @param compatibility compatibility evidence
 * @param projectionByteCount projected byte count
 * @param extractedFieldCount extracted field count
 * @param diagnosticCount diagnostic count
 * @param truncated whether projection output was truncated
 * @param degraded whether projection output is degraded
 */
record ProjectionDescriptor(
        KappaProjectionId projectionId,
        ProjectionKind kind,
        ProjectionStatus status,
        DocumentStoreDomainId domainId,
        StoredItemId itemId,
        StoredItemVersionId itemVersionId,
        StoredFileEntryId fileEntryId,
        StoredFileVersionId fileVersionId,
        String extractorKind,
        String extractorVersion,
        ProjectionCompatibilityEvidence compatibility,
        long projectionByteCount,
        int extractedFieldCount,
        int diagnosticCount,
        boolean truncated,
        boolean degraded) {

    static final int MAX_PROJECTIONS_PER_FILE = 16;
    static final int MAX_EXTRACTED_FIELD_COUNT = 16_384;
    static final int MAX_DIAGNOSTIC_COUNT = 128;
    static final long MAX_PROJECTION_BYTES = 16_777_216L;

    ProjectionDescriptor {
        projectionId = Objects.requireNonNull(projectionId, "projectionId");
        kind = Objects.requireNonNull(kind, "kind");
        status = Objects.requireNonNull(status, "status");
        domainId = Objects.requireNonNull(domainId, "domainId");
        itemId = Objects.requireNonNull(itemId, "itemId");
        itemVersionId = Objects.requireNonNull(itemVersionId, "itemVersionId");
        fileEntryId = Objects.requireNonNull(fileEntryId, "fileEntryId");
        fileVersionId = Objects.requireNonNull(fileVersionId, "fileVersionId");
        extractorKind = KappaValidation.validateReference(extractorKind, "extractorKind");
        extractorVersion = KappaValidation.validateReference(extractorVersion, "extractorVersion");
        compatibility = Objects.requireNonNull(compatibility, "compatibility");
        projectionByteCount = boundedLong(projectionByteCount, MAX_PROJECTION_BYTES, "projectionByteCount");
        extractedFieldCount = boundedInt(extractedFieldCount, MAX_EXTRACTED_FIELD_COUNT, "extractedFieldCount");
        diagnosticCount = boundedInt(diagnosticCount, MAX_DIAGNOSTIC_COUNT, "diagnosticCount");
        if (!status.exposesProjectionContent() && (projectionByteCount != 0L || extractedFieldCount != 0)) {
            throw new IllegalArgumentException("Unsuccessful projection statuses must not expose projection content.");
        }
    }

    boolean isCompatibleWith(final ProjectionCompatibilityEvidence expected) {
        return compatibility.equals(Objects.requireNonNull(expected, "expected"));
    }

    boolean preservesOriginalPayloadValidity() {
        return status.preservesOriginalPayloadValidity();
    }

    private static int boundedInt(final int value, final int maxValue, final String fieldName) {
        KappaValidation.validateNonNegativeInt(value, fieldName);
        if (value > maxValue) {
            throw new IllegalArgumentException(fieldName + " exceeds the configured Kappa K5 bound.");
        }
        return value;
    }

    private static long boundedLong(final long value, final long maxValue, final String fieldName) {
        KappaValidation.validateNonNegativeLong(value, fieldName);
        if (value > maxValue) {
            throw new IllegalArgumentException(fieldName + " exceeds the configured Kappa K5 bound.");
        }
        return value;
    }
}

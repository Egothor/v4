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
 * Bounded source and acquisition provenance for one item or file version.
 *
 * @param scope provenance scope
 * @param domainId Kappa domain id
 * @param itemId stored item id
 * @param itemVersionId stored item-version id
 * @param fileEntryId optional file-entry id for file-scoped provenance
 * @param fileVersionId optional file-version id for file-scoped provenance
 * @param sourceContentFingerprint optional source content fingerprint
 * @param versionPayloadFingerprint optional stored version payload fingerprint
 * @param acquisitionMethod bounded acquisition method code
 * @param acquisitionActorReference safe acquisition actor reference
 * @param declaredMediaType declared media type evidence
 * @param detectedMediaType detected media type evidence
 * @param sourceUriFingerprint optional source URI fingerprint
 * @param redactedSourceUriSummary optional redacted source URI summary
 * @param requestId safe request id
 * @param correlationId safe correlation id
 */
record SourceProvenance(
        ProvenanceScope scope,
        DocumentStoreDomainId domainId,
        StoredItemId itemId,
        StoredItemVersionId itemVersionId,
        StoredFileEntryId fileEntryId,
        StoredFileVersionId fileVersionId,
        KappaSha256Fingerprint sourceContentFingerprint,
        KappaSha256Fingerprint versionPayloadFingerprint,
        AcquisitionMethod acquisitionMethod,
        String acquisitionActorReference,
        String declaredMediaType,
        String detectedMediaType,
        KappaSha256Fingerprint sourceUriFingerprint,
        String redactedSourceUriSummary,
        String requestId,
        String correlationId) {

    SourceProvenance {
        scope = Objects.requireNonNull(scope, "scope");
        domainId = Objects.requireNonNull(domainId, "domainId");
        itemId = Objects.requireNonNull(itemId, "itemId");
        itemVersionId = Objects.requireNonNull(itemVersionId, "itemVersionId");
        if (scope == ProvenanceScope.FILE_VERSION) {
            fileEntryId = Objects.requireNonNull(fileEntryId, "fileEntryId");
            fileVersionId = Objects.requireNonNull(fileVersionId, "fileVersionId");
        } else if (fileEntryId != null || fileVersionId != null) {
            throw new IllegalArgumentException("Item-scoped provenance must not carry file identifiers.");
        }
        acquisitionMethod = Objects.requireNonNull(acquisitionMethod, "acquisitionMethod");
        acquisitionActorReference =
                SafeText.requireSafeProvenanceValue(acquisitionActorReference, "acquisitionActorReference");
        declaredMediaType = SafeText.requireSafeProvenanceValue(declaredMediaType, "declaredMediaType");
        detectedMediaType = SafeText.requireSafeProvenanceValue(detectedMediaType, "detectedMediaType");
        if (redactedSourceUriSummary != null) {
            redactedSourceUriSummary =
                    SafeText.requireSafeProvenanceValue(redactedSourceUriSummary, "redactedSourceUriSummary");
        }
        requestId = SafeText.requireSafeProvenanceValue(requestId, "requestId");
        correlationId = SafeText.requireSafeProvenanceValue(correlationId, "correlationId");
    }

    boolean requiresRawPayloadRead() {
        return false;
    }
}

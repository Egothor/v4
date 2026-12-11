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
 * Evidence reference for one stored source version or safe projection marker.
 *
 * @param domainId document-store domain id
 * @param itemId stored item id
 * @param itemVersionId stored item-version id
 * @param fileEntryId optional stored file-entry id
 * @param fileVersionId optional stored file-version id
 * @param sourceContentFingerprint optional source content fingerprint
 * @param storedPayloadFingerprint optional stored payload fingerprint
 * @param projectionId optional projection id when a projection is selected
 * @param projectionFingerprint optional projection content fingerprint
 * @param projectionDescriptorFingerprint optional projection descriptor fingerprint
 * @param projectionPolicyFingerprint optional projection policy fingerprint
 * @param kappaDomainPolicyFingerprint Kappa domain policy fingerprint
 * @param requestId optional safe request id evidence
 * @param correlationId optional safe correlation id evidence
 */
record SourceIndexingReference(
        DocumentStoreDomainId domainId,
        StoredItemId itemId,
        StoredItemVersionId itemVersionId,
        StoredFileEntryId fileEntryId,
        StoredFileVersionId fileVersionId,
        KappaSha256Fingerprint sourceContentFingerprint,
        KappaSha256Fingerprint storedPayloadFingerprint,
        KappaProjectionId projectionId,
        KappaSha256Fingerprint projectionFingerprint,
        KappaSha256Fingerprint projectionDescriptorFingerprint,
        KappaSha256Fingerprint projectionPolicyFingerprint,
        KappaSha256Fingerprint kappaDomainPolicyFingerprint,
        String requestId,
        String correlationId) {

    SourceIndexingReference {
        domainId = Objects.requireNonNull(domainId, "domainId");
        itemId = Objects.requireNonNull(itemId, "itemId");
        itemVersionId = Objects.requireNonNull(itemVersionId, "itemVersionId");
        kappaDomainPolicyFingerprint =
                Objects.requireNonNull(kappaDomainPolicyFingerprint, "kappaDomainPolicyFingerprint");
        if ((fileEntryId == null) != (fileVersionId == null)) {
            throw new IllegalArgumentException("File-level indexing references require both file entry and file version ids.");
        }
        if (requestId != null) {
            requestId = KappaValidation.validateReference(requestId, "requestId");
        }
        if (correlationId != null) {
            correlationId = KappaValidation.validateReference(correlationId, "correlationId");
        }
        if (projectionId == null) {
            if (projectionFingerprint != null || projectionDescriptorFingerprint != null
                    || projectionPolicyFingerprint != null) {
                throw new IllegalArgumentException("Projection fingerprints require a projection id.");
            }
        } else {
            if (fileEntryId == null) {
                throw new IllegalArgumentException("Projection indexing references require file-level evidence.");
            }
        }
    }

    boolean hasFileEvidence() {
        return fileEntryId != null;
    }

    boolean hasProjectionEvidence() {
        return projectionId != null;
    }

    boolean requiresRawPayloadRead() {
        return false;
    }
}

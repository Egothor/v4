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
 * Kappa-owned source, projection, snippet/cache, and source-indexing marker evidence for K8.
 *
 * @param label optional document-store security-domain label evidence
 * @param policyFingerprintEvidence optional policy fingerprint evidence observed on the source record
 * @param sourceContentFingerprintApplicability source content fingerprint applicability state
 * @param sourceContentFingerprint source content fingerprint when present
 * @param storedPayloadFingerprintApplicability stored payload fingerprint applicability state
 * @param storedPayloadFingerprint stored payload fingerprint when present
 * @param projectionEvidenceApplicability projection record applicability state
 * @param projectionRecord K5 projection record evidence when present
 * @param snippetCacheEvidenceApplicability snippet/cache material applicability state
 * @param snippetCacheFingerprint snippet/cache material fingerprint when present
 * @param sourceIndexingMarkerEvidenceApplicability K7 source-indexing marker applicability state
 * @param sourceIndexingReference K7 source-indexing marker evidence when present
 */
record SecurityDomainEvidence(
        SecurityDomainLabel label,
        KappaSha256Fingerprint policyFingerprintEvidence,
        SecurityDomainEvidenceApplicability sourceContentFingerprintApplicability,
        KappaSha256Fingerprint sourceContentFingerprint,
        SecurityDomainEvidenceApplicability storedPayloadFingerprintApplicability,
        KappaSha256Fingerprint storedPayloadFingerprint,
        SecurityDomainEvidenceApplicability projectionEvidenceApplicability,
        ProjectionRecord projectionRecord,
        SecurityDomainEvidenceApplicability snippetCacheEvidenceApplicability,
        KappaSha256Fingerprint snippetCacheFingerprint,
        SecurityDomainEvidenceApplicability sourceIndexingMarkerEvidenceApplicability,
        SourceIndexingReference sourceIndexingReference) {

    SecurityDomainEvidence {
        sourceContentFingerprintApplicability =
                Objects.requireNonNull(sourceContentFingerprintApplicability, "sourceContentFingerprintApplicability");
        storedPayloadFingerprintApplicability =
                Objects.requireNonNull(storedPayloadFingerprintApplicability, "storedPayloadFingerprintApplicability");
        projectionEvidenceApplicability =
                Objects.requireNonNull(projectionEvidenceApplicability, "projectionEvidenceApplicability");
        snippetCacheEvidenceApplicability =
                Objects.requireNonNull(snippetCacheEvidenceApplicability, "snippetCacheEvidenceApplicability");
        sourceIndexingMarkerEvidenceApplicability = Objects.requireNonNull(
                sourceIndexingMarkerEvidenceApplicability, "sourceIndexingMarkerEvidenceApplicability");
        validateApplicability(sourceContentFingerprintApplicability, sourceContentFingerprint,
                "sourceContentFingerprint");
        validateApplicability(storedPayloadFingerprintApplicability, storedPayloadFingerprint,
                "storedPayloadFingerprint");
        validateApplicability(projectionEvidenceApplicability, projectionRecord, "projectionRecord");
        validateApplicability(snippetCacheEvidenceApplicability, snippetCacheFingerprint,
                "snippetCacheFingerprint");
        validateApplicability(sourceIndexingMarkerEvidenceApplicability, sourceIndexingReference,
                "sourceIndexingReference");
    }

    boolean requiresRawPayloadRead() {
        return false;
    }

    boolean containsTargetIndexIdentity() {
        return false;
    }

    private static void validateApplicability(
            final SecurityDomainEvidenceApplicability applicability,
            final Object evidence,
            final String evidenceName) {
        if (applicability == SecurityDomainEvidenceApplicability.PRESENT && evidence == null) {
            throw new IllegalArgumentException(evidenceName + " must be supplied when evidence is present.");
        }
        if (applicability != SecurityDomainEvidenceApplicability.PRESENT && evidence != null) {
            throw new IllegalArgumentException(evidenceName + " must be absent unless evidence is present.");
        }
    }
}

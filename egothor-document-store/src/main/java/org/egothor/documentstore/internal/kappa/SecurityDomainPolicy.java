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
 * Resolved K8 security-domain policy for package-internal compatibility checks.
 *
 * @param profile resolved profile mode
 * @param securityProfileId security profile reference
 * @param authorityProfileId authority profile reference
 * @param policyVersion non-negative policy version
 * @param effectivePolicyFingerprint optional effective policy fingerprint for regulated profiles
 * @param maxDiagnostics maximum retained diagnostics
 * @param sourceContentFingerprintNotApplicableAllowed true when the selected context proves source fingerprints are not applicable
 * @param storedPayloadFingerprintNotApplicableAllowed true when the selected context proves payload fingerprints are not applicable
 * @param projectionEvidenceNotApplicableAllowed true when the selected context proves projection evidence is not applicable
 * @param snippetCacheEvidenceNotApplicableAllowed true when the selected context proves snippet/cache evidence is not applicable
 * @param sourceIndexingMarkerEvidenceNotApplicableAllowed true when the selected context proves source-marker evidence is not applicable
 */
record SecurityDomainPolicy(
        SecurityDomainProfile profile,
        String securityProfileId,
        String authorityProfileId,
        long policyVersion,
        KappaSha256Fingerprint effectivePolicyFingerprint,
        int maxDiagnostics,
        boolean sourceContentFingerprintNotApplicableAllowed,
        boolean storedPayloadFingerprintNotApplicableAllowed,
        boolean projectionEvidenceNotApplicableAllowed,
        boolean snippetCacheEvidenceNotApplicableAllowed,
        boolean sourceIndexingMarkerEvidenceNotApplicableAllowed) {

    private static final int MAX_DIAGNOSTICS = 16;

    SecurityDomainPolicy {
        profile = Objects.requireNonNull(profile, "profile");
        securityProfileId = KappaValidation.validateReference(securityProfileId, "securityProfileId");
        authorityProfileId = KappaValidation.validateReference(authorityProfileId, "authorityProfileId");
        policyVersion = KappaValidation.validateNonNegativeLong(policyVersion, "policyVersion");
        if (profile.requiresRegulatedEvidence()) {
            effectivePolicyFingerprint =
                    Objects.requireNonNull(effectivePolicyFingerprint, "effectivePolicyFingerprint");
        }
        if (maxDiagnostics < 0 || maxDiagnostics > MAX_DIAGNOSTICS) {
            throw new IllegalArgumentException("maxDiagnostics exceeds the K8 diagnostic bound.");
        }
    }

    static SecurityDomainPolicy ordinary() {
        return new SecurityDomainPolicy(
                SecurityDomainProfile.ORDINARY,
                "security-standard",
                "authority-local",
                0L,
                null,
                MAX_DIAGNOSTICS,
                true,
                true,
                true,
                true,
                true);
    }

    static SecurityDomainPolicy regulated(final KappaSha256Fingerprint effectivePolicyFingerprint) {
        return new SecurityDomainPolicy(
                SecurityDomainProfile.REGULATED,
                "security-regulated",
                "authority-regulated",
                1L,
                effectivePolicyFingerprint,
                MAX_DIAGNOSTICS,
                false,
                false,
                false,
                false,
                false);
    }

    static SecurityDomainPolicy regulatedSourceOnly(final KappaSha256Fingerprint effectivePolicyFingerprint) {
        return new SecurityDomainPolicy(
                SecurityDomainProfile.REGULATED,
                "security-regulated",
                "authority-regulated",
                1L,
                effectivePolicyFingerprint,
                MAX_DIAGNOSTICS,
                false,
                false,
                true,
                true,
                true);
    }
}

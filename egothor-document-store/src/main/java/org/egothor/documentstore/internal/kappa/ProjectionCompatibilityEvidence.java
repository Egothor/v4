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
 * Compatibility evidence required to validate a derived Kappa projection.
 *
 * @param sourceContentFingerprint source content fingerprint
 * @param versionPayloadFingerprint stored version payload fingerprint
 * @param extractorDescriptorFingerprint extractor descriptor fingerprint
 * @param extractionPolicyId extraction policy id
 * @param projectionPolicyFingerprint projection policy fingerprint
 * @param resourceLimitProfileId resource-limit profile id
 * @param kappaProfileFingerprint Kappa profile fingerprint
 */
record ProjectionCompatibilityEvidence(
        KappaSha256Fingerprint sourceContentFingerprint,
        KappaSha256Fingerprint versionPayloadFingerprint,
        KappaSha256Fingerprint extractorDescriptorFingerprint,
        String extractionPolicyId,
        KappaSha256Fingerprint projectionPolicyFingerprint,
        String resourceLimitProfileId,
        KappaSha256Fingerprint kappaProfileFingerprint) {

    ProjectionCompatibilityEvidence {
        sourceContentFingerprint = Objects.requireNonNull(sourceContentFingerprint, "sourceContentFingerprint");
        versionPayloadFingerprint = Objects.requireNonNull(versionPayloadFingerprint, "versionPayloadFingerprint");
        extractorDescriptorFingerprint =
                Objects.requireNonNull(extractorDescriptorFingerprint, "extractorDescriptorFingerprint");
        extractionPolicyId = KappaValidation.validateReference(extractionPolicyId, "extractionPolicyId");
        projectionPolicyFingerprint =
                Objects.requireNonNull(projectionPolicyFingerprint, "projectionPolicyFingerprint");
        resourceLimitProfileId = KappaValidation.validateReference(resourceLimitProfileId, "resourceLimitProfileId");
        kappaProfileFingerprint = Objects.requireNonNull(kappaProfileFingerprint, "kappaProfileFingerprint");
    }
}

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

package org.egothor.server.internal.identity;

/**
 * Normalized external identity evidence supplied by a higher protocol layer.
 */
record ExternalIdentityEvidence(
        String providerId,
        String evidenceKindId,
        String evidenceSchemaId,
        String issuer,
        String audience,
        String stableExternalSubjectId,
        String verificationComponentId,
        String proofFingerprint,
        String observedAt,
        String expiresAt,
        String challengeOrNonceStatus,
        String trustAnchorFingerprintSummary,
        String certificateFingerprintSummary,
        String claimsDigest) {

    ExternalIdentityEvidence {
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        evidenceKindId = IdentityValidation.validateReference(evidenceKindId, "evidenceKindId");
        evidenceSchemaId = IdentityValidation.validateReference(evidenceSchemaId, "evidenceSchemaId");
        issuer = IdentityValidation.validateOptionalText(issuer, "issuer", 256);
        audience = IdentityValidation.validateOptionalText(audience, "audience", 256);
        stableExternalSubjectId = IdentityValidation.validateExternalSubjectId(stableExternalSubjectId);
        verificationComponentId = IdentityValidation.validateReference(
                verificationComponentId,
                "verificationComponentId");
        proofFingerprint = IdentityValidation.validateSha256Fingerprint(proofFingerprint, "proofFingerprint");
        observedAt = IdentityValidation.validateRequiredInstant(observedAt, "observedAt");
        expiresAt = IdentityValidation.validateOptionalInstant(expiresAt, "expiresAt");
        IdentityValidation.validateInstantNotBefore(observedAt, expiresAt, "observedAt", "expiresAt");
        challengeOrNonceStatus = IdentityValidation.validateOptionalText(
                challengeOrNonceStatus,
                "challengeOrNonceStatus",
                64);
        trustAnchorFingerprintSummary = IdentityValidation.validateOptionalSha256Fingerprint(
                trustAnchorFingerprintSummary,
                "trustAnchorFingerprintSummary");
        certificateFingerprintSummary = IdentityValidation.validateOptionalSha256Fingerprint(
                certificateFingerprintSummary,
                "certificateFingerprintSummary");
        claimsDigest = IdentityValidation.validateOptionalSha256Fingerprint(claimsDigest, "claimsDigest");
    }

    BindingEvidenceSummary toSummary() {
        return new BindingEvidenceSummary(
                evidenceKindId,
                evidenceSchemaId,
                providerId,
                issuer,
                audience,
                stableExternalSubjectId,
                proofFingerprint,
                verificationComponentId,
                observedAt,
                expiresAt,
                challengeOrNonceStatus,
                trustAnchorFingerprintSummary,
                certificateFingerprintSummary,
                claimsDigest);
    }

    @Override
    public String toString() {
        return "ExternalIdentityEvidence[providerId=" + providerId
                + ",evidenceKindId=" + evidenceKindId
                + ",evidenceSchemaId=" + evidenceSchemaId
                + ",stableExternalSubjectId=<redacted>"
                + ",proofFingerprint=<redacted>"
                + ",verificationComponentId=" + verificationComponentId + "]";
    }
}

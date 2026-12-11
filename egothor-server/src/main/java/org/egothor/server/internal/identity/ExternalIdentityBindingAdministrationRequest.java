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
 * Transport-neutral request for creating or replacing an external identity binding.
 *
 * <p>The request carries normalized evidence produced by a trusted protocol layer or
 * administrator-approved provisioning workflow. It does not carry raw certificate material, raw
 * SSO tokens, provider secrets, or unbounded claim documents.</p>
 *
 * @param providerId configured external provider identifier
 * @param evidenceKindId stable evidence kind identifier
 * @param evidenceSchemaId stable evidence schema identifier
 * @param issuer optional bounded issuer evidence
 * @param audience optional bounded audience evidence
 * @param stableExternalSubjectId stable provider subject identifier
 * @param verificationComponentId component that validated the evidence
 * @param proofFingerprint SHA-256 fingerprint of the verification proof
 * @param observedAt evidence observation instant
 * @param expiresAt optional evidence expiration instant
 * @param challengeOrNonceStatus optional bounded challenge or nonce status
 * @param trustAnchorFingerprintSummary optional SHA-256 trust-anchor fingerprint summary
 * @param certificateFingerprintSummary optional SHA-256 certificate fingerprint summary
 * @param claimsDigest optional SHA-256 digest of bounded claim evidence
 */
public record ExternalIdentityBindingAdministrationRequest(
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

    /**
     * Creates a validated administration request.
     */
    public ExternalIdentityBindingAdministrationRequest {
        final ExternalIdentityEvidence evidence = new ExternalIdentityEvidence(
                providerId,
                evidenceKindId,
                evidenceSchemaId,
                issuer,
                audience,
                stableExternalSubjectId,
                verificationComponentId,
                proofFingerprint,
                observedAt,
                expiresAt,
                challengeOrNonceStatus,
                trustAnchorFingerprintSummary,
                certificateFingerprintSummary,
                claimsDigest);
        providerId = evidence.providerId();
        evidenceKindId = evidence.evidenceKindId();
        evidenceSchemaId = evidence.evidenceSchemaId();
        issuer = evidence.issuer();
        audience = evidence.audience();
        stableExternalSubjectId = evidence.stableExternalSubjectId();
        verificationComponentId = evidence.verificationComponentId();
        proofFingerprint = evidence.proofFingerprint();
        observedAt = evidence.observedAt();
        expiresAt = evidence.expiresAt();
        challengeOrNonceStatus = evidence.challengeOrNonceStatus();
        trustAnchorFingerprintSummary = evidence.trustAnchorFingerprintSummary();
        certificateFingerprintSummary = evidence.certificateFingerprintSummary();
        claimsDigest = evidence.claimsDigest();
    }

    ExternalIdentityEvidence evidence() {
        return new ExternalIdentityEvidence(
                providerId,
                evidenceKindId,
                evidenceSchemaId,
                issuer,
                audience,
                stableExternalSubjectId,
                verificationComponentId,
                proofFingerprint,
                observedAt,
                expiresAt,
                challengeOrNonceStatus,
                trustAnchorFingerprintSummary,
                certificateFingerprintSummary,
                claimsDigest);
    }
}

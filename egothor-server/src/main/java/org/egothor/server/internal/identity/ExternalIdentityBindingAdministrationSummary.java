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
 * Safe external identity binding metadata for security-administration responses.
 *
 * <p>The summary intentionally omits raw external subject identifiers, raw claims, raw tokens, raw
 * certificates, provider secrets, and local filesystem paths. Fingerprint fields are bounded
 * SHA-256 evidence identifiers suitable for administrative reconciliation.</p>
 *
 * @param mappingId external binding identifier
 * @param providerId configured external provider identifier
 * @param subjectId local subject identifier
 * @param enabled whether the binding is active
 * @param bindingMode binding mode recorded by the T6 binding service
 * @param evidenceKindId stable evidence kind identifier
 * @param evidenceSchemaId stable evidence schema identifier
 * @param evidenceFingerprint one-way fingerprint of the normalized evidence summary
 * @param certificateFingerprintSummary optional certificate fingerprint summary
 * @param trustAnchorFingerprintSummary optional trust-anchor fingerprint summary
 * @param verifiedAt verification instant
 * @param verifiedBy administrator or provisioning actor that approved the binding
 * @param expiresAt optional evidence expiration instant
 */
public record ExternalIdentityBindingAdministrationSummary(
        String mappingId,
        String providerId,
        String subjectId,
        boolean enabled,
        String bindingMode,
        String evidenceKindId,
        String evidenceSchemaId,
        String evidenceFingerprint,
        String certificateFingerprintSummary,
        String trustAnchorFingerprintSummary,
        String verifiedAt,
        String verifiedBy,
        String expiresAt) {

    /**
     * Creates a validated safe binding summary.
     */
    public ExternalIdentityBindingAdministrationSummary {
        mappingId = IdentityValidation.validateMachineId(mappingId, "mappingId");
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        subjectId = IdentityValidation.validateSubjectId(subjectId);
        bindingMode = IdentityValidation.validateReference(bindingMode, "bindingMode");
        evidenceKindId = IdentityValidation.validateReference(evidenceKindId, "evidenceKindId");
        evidenceSchemaId = IdentityValidation.validateReference(evidenceSchemaId, "evidenceSchemaId");
        evidenceFingerprint = IdentityValidation.validateSha256Fingerprint(evidenceFingerprint, "evidenceFingerprint");
        certificateFingerprintSummary = IdentityValidation.validateOptionalSha256Fingerprint(
                certificateFingerprintSummary,
                "certificateFingerprintSummary");
        trustAnchorFingerprintSummary = IdentityValidation.validateOptionalSha256Fingerprint(
                trustAnchorFingerprintSummary,
                "trustAnchorFingerprintSummary");
        verifiedAt = IdentityValidation.validateRequiredInstant(verifiedAt, "verifiedAt");
        verifiedBy = IdentityValidation.validateReference(verifiedBy, "verifiedBy");
        expiresAt = IdentityValidation.validateOptionalInstant(expiresAt, "expiresAt");
    }

    static ExternalIdentityBindingAdministrationSummary fromRecord(final ExternalIdentityMappingRecord mapping) {
        final BindingEvidenceSummary evidence = mapping.evidenceSummary();
        return new ExternalIdentityBindingAdministrationSummary(
                mapping.mappingId(),
                mapping.providerId(),
                mapping.subjectId(),
                mapping.enabled(),
                mapping.bindingMode(),
                evidence.evidenceKindId(),
                evidence.evidenceSchemaId(),
                mapping.evidenceFingerprint(),
                evidence.certificateFingerprintSummary(),
                evidence.trustAnchorFingerprintSummary(),
                mapping.verifiedAt(),
                mapping.verifiedBy(),
                mapping.expiresAt());
    }
}

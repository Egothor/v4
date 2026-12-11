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

import java.util.Objects;

/**
 * External identity mapping from a configured provider identity to a local subject.
 */
record ExternalIdentityMappingRecord(
        String mappingId,
        String providerId,
        String stableExternalSubjectId,
        String subjectId,
        boolean enabled,
        String bindingMode,
        BindingEvidenceSummary evidenceSummary,
        String evidenceFingerprint,
        String verifiedAt,
        String verifiedBy,
        String expiresAt,
        BindingAuthorizationSummary authorizationSummary) {

    ExternalIdentityMappingRecord {
        mappingId = IdentityValidation.validateMachineId(mappingId, "mappingId");
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        stableExternalSubjectId = IdentityValidation.validateExternalSubjectId(stableExternalSubjectId);
        subjectId = IdentityValidation.validateSubjectId(subjectId);
        bindingMode = IdentityValidation.validateReference(bindingMode, "bindingMode");
        Objects.requireNonNull(evidenceSummary, "evidenceSummary");
        if (!providerId.equals(evidenceSummary.providerId())
                || !stableExternalSubjectId.equals(evidenceSummary.stableExternalSubjectId())) {
            throw new IdentityRepositoryFormatException(
                    "External mapping evidence summary must match provider and external subject.");
        }
        evidenceFingerprint = IdentityValidation.validateSha256Fingerprint(evidenceFingerprint, "evidenceFingerprint");
        verifiedAt = IdentityValidation.validateRequiredInstant(verifiedAt, "verifiedAt");
        verifiedBy = IdentityValidation.validateReference(verifiedBy, "verifiedBy");
        expiresAt = IdentityValidation.validateOptionalInstant(expiresAt, "expiresAt");
        IdentityValidation.validateInstantNotBefore(verifiedAt, expiresAt, "verifiedAt", "expiresAt");
        Objects.requireNonNull(authorizationSummary, "authorizationSummary");
    }

    ExternalIdentityMappingRecord withEnabled(final boolean nextEnabled) {
        return new ExternalIdentityMappingRecord(
                mappingId,
                providerId,
                stableExternalSubjectId,
                subjectId,
                nextEnabled,
                bindingMode,
                evidenceSummary,
                evidenceFingerprint,
                verifiedAt,
                verifiedBy,
                expiresAt,
                authorizationSummary);
    }

    @Override
    public String toString() {
        return "ExternalIdentityMappingRecord[mappingId=" + mappingId
                + ",providerId=" + providerId
                + ",subjectId=" + subjectId
                + ",enabled=" + enabled
                + ",bindingMode=" + bindingMode
                + ",evidenceFingerprint=<redacted>"
                + ",verifiedBy=" + verifiedBy + "]";
    }
}

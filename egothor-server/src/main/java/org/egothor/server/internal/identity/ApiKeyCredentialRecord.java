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

import java.time.Instant;

/**
 * Stored API-key verifier metadata. T6a persists this record but never verifies presented keys.
 */
record ApiKeyCredentialRecord(
        String credentialId,
        String subjectId,
        boolean enabled,
        String notBefore,
        String notAfter,
        String verificationAlgorithm,
        int verificationVersion,
        String verificationSecretRef,
        String salt,
        String verifierValue) {

    ApiKeyCredentialRecord {
        credentialId = IdentityValidation.validateMachineId(credentialId, "credentialId");
        subjectId = IdentityValidation.validateSubjectId(subjectId);
        notBefore = IdentityValidation.validateOptionalInstant(notBefore, "notBefore");
        notAfter = IdentityValidation.validateOptionalInstant(notAfter, "notAfter");
        if (notBefore != null && notAfter != null && Instant.parse(notBefore).isAfter(Instant.parse(notAfter))) {
            throw new IdentityRepositoryFormatException("API-key validity window is inverted.");
        }
        verificationAlgorithm = IdentityValidation.validateApiKeyVerificationAlgorithm(verificationAlgorithm);
        if (verificationVersion != AuthenticationCrypto.API_KEY_VERIFIER_VERSION) {
            throw new IdentityRepositoryFormatException("verificationVersion contains an unsupported value.");
        }
        verificationSecretRef = IdentityValidation.validateApiKeyVerificationSecretRef(verificationSecretRef);
        salt = IdentityValidation.validateLowerHex(salt, "salt", 32, 256);
        verifierValue = IdentityValidation.validateSha256Fingerprint(verifierValue, "verifierValue");
    }

    ApiKeyCredentialRecord withEnabled(final boolean nextEnabled) {
        return new ApiKeyCredentialRecord(
                credentialId,
                subjectId,
                nextEnabled,
                notBefore,
                notAfter,
                verificationAlgorithm,
                verificationVersion,
                verificationSecretRef,
                salt,
                verifierValue);
    }

    @Override
    public String toString() {
        return "ApiKeyCredentialRecord[credentialId=" + credentialId
                + ",subjectId=" + subjectId
                + ",enabled=" + enabled
                + ",verificationAlgorithm=" + verificationAlgorithm
                + ",verificationVersion=" + verificationVersion
                + ",verificationSecretRef=<redacted>"
                + ",salt=<redacted>"
                + ",verifierValue=<redacted>]";
    }
}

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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Secret-free runtime authentication provider descriptor.
 */
record AuthenticationProviderDescriptor(
        String providerId,
        String providerKindId,
        String implementationId,
        String implementationVersion,
        String evidenceSchemaId,
        boolean productionEligible,
        boolean developmentOnly,
        String descriptorFingerprint,
        String implementationFingerprint) {

    AuthenticationProviderDescriptor {
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        providerKindId = IdentityValidation.validateProviderKindId(providerKindId);
        implementationId = IdentityValidation.validateReference(implementationId, "implementationId");
        implementationVersion = IdentityValidation.validateOptionalText(
                implementationVersion,
                "implementationVersion",
                64);
        evidenceSchemaId = IdentityValidation.validateReference(evidenceSchemaId, "evidenceSchemaId");
        if (productionEligible && developmentOnly) {
            throw new IdentityRepositoryFormatException(
                    "Authentication provider cannot be both production eligible and development only.");
        }
        descriptorFingerprint = IdentityValidation.validateSha256Fingerprint(
                descriptorFingerprint,
                "descriptorFingerprint");
        implementationFingerprint = IdentityValidation.validateSha256Fingerprint(
                implementationFingerprint,
                "implementationFingerprint");
    }

    static String fingerprint(
            final String providerKindId,
            final String implementationId,
            final String implementationVersion,
            final String evidenceSchemaId,
            final boolean productionEligible,
            final boolean developmentOnly) {
        final String canonical = "providerKindId=" + IdentityValidation.validateProviderKindId(providerKindId)
                + "\nimplementationId=" + IdentityValidation.validateReference(implementationId, "implementationId")
                + "\nimplementationVersion=" + Objects.toString(implementationVersion, "")
                + "\nevidenceSchemaId=" + IdentityValidation.validateReference(evidenceSchemaId, "evidenceSchemaId")
                + "\nproductionEligible=" + productionEligible
                + "\ndevelopmentOnly=" + developmentOnly;
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return "sha256:" + HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 message digest is unavailable.", exception);
        }
    }

    ProviderInventoryEntry inventoryEntry(final ProviderInventoryStatus status) {
        return new ProviderInventoryEntry(
                providerId,
                providerKindId,
                implementationId,
                implementationVersion,
                evidenceSchemaId,
                productionEligible,
                developmentOnly,
                descriptorFingerprint,
                implementationFingerprint,
                status);
    }

    @Override
    public String toString() {
        return "AuthenticationProviderDescriptor[providerId=" + providerId
                + ",providerKindId=" + providerKindId
                + ",implementationId=" + implementationId
                + ",implementationVersion=" + implementationVersion
                + ",evidenceSchemaId=" + evidenceSchemaId
                + ",productionEligible=" + productionEligible
                + ",developmentOnly=" + developmentOnly
                + ",descriptorFingerprint=<redacted>"
                + ",implementationFingerprint=<redacted>]";
    }
}

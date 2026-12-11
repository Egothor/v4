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

import java.util.List;
import java.util.Map;

/**
 * External identity provider descriptor persisted without secrets or raw provider artifacts.
 */
record ExternalProviderDescriptorRecord(
        String providerId,
        boolean enabled,
        String implementationId,
        String implementationVersion,
        String providerKindId,
        String evidenceSchemaId,
        boolean productionEligible,
        boolean developmentOnly,
        Map<String, String> policyAttributes,
        String descriptorFingerprint,
        String implementationFingerprint,
        List<String> supportedEvidenceTypes) {

    ExternalProviderDescriptorRecord {
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        implementationId = IdentityValidation.validateReference(implementationId, "implementationId");
        implementationVersion = IdentityValidation.validateOptionalText(
                implementationVersion,
                "implementationVersion",
                64);
        providerKindId = IdentityValidation.validateProviderKindId(providerKindId);
        evidenceSchemaId = IdentityValidation.validateReference(evidenceSchemaId, "evidenceSchemaId");
        if (productionEligible && developmentOnly) {
            throw new IdentityRepositoryFormatException(
                    "External provider cannot be both production eligible and development only.");
        }
        policyAttributes = IdentityValidation.validateExtensionAttributes(policyAttributes);
        descriptorFingerprint = IdentityValidation.validateSha256Fingerprint(
                descriptorFingerprint,
                "descriptorFingerprint");
        implementationFingerprint = IdentityValidation.validateSha256Fingerprint(
                implementationFingerprint,
                "implementationFingerprint");
        supportedEvidenceTypes = IdentityValidation.validateSortedReferenceSet(
                supportedEvidenceTypes,
                "supportedEvidenceTypes",
                false);
    }

    ExternalProviderDescriptorRecord withEnabled(final boolean nextEnabled) {
        return new ExternalProviderDescriptorRecord(
                providerId,
                nextEnabled,
                implementationId,
                implementationVersion,
                providerKindId,
                evidenceSchemaId,
                productionEligible,
                developmentOnly,
                policyAttributes,
                descriptorFingerprint,
                implementationFingerprint,
                supportedEvidenceTypes);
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
        return "ExternalProviderDescriptorRecord[providerId=" + providerId
                + ",enabled=" + enabled
                + ",implementationId=" + implementationId
                + ",providerKindId=" + providerKindId
                + ",evidenceSchemaId=" + evidenceSchemaId
                + ",productionEligible=" + productionEligible
                + ",developmentOnly=" + developmentOnly
                + ",policyAttributeCount=" + policyAttributes.size()
                + ",descriptorFingerprint=<redacted>"
                + ",implementationFingerprint=<redacted>"
                + ",supportedEvidenceTypeCount=" + supportedEvidenceTypes.size() + "]";
    }
}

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

/**
 * DTO for creating or replacing an external enrollment policy through the supported
 * administration surface.
 *
 * @param policyId stable policy identifier
 * @param enabled whether the policy can match evidence
 * @param mode enrollment mode
 * @param providerId trusted provider identifier
 * @param providerKindId trusted provider kind
 * @param evidenceKindId trusted evidence kind
 * @param evidenceSchemaId trusted evidence schema
 * @param issuer optional required issuer
 * @param audience optional required audience
 * @param verificationComponentId optional required verification component
 * @param trustAnchorFingerprintSummary optional trust-anchor fingerprint summary
 * @param certificateFingerprintSummary optional certificate fingerprint summary
 * @param matchMode bounded subject match mode
 * @param externalSubjectHash optional external subject hash
 * @param claimNames safe claim-name allowlist
 * @param defaultSecurityDomainId default low security domain
 * @param defaultClearanceLabel default low clearance label
 * @param defaultClearanceRank default low clearance rank
 * @param defaultIntegrityLabel default low integrity label
 * @param defaultIntegrityRank default low integrity rank
 * @param defaultCompartments default low compartments
 * @param defaultGroupIds explicit safe low groups
 * @param defaultRoleIds explicit safe low roles
 * @param targetSubjectId target subject for auto-bind
 * @param fallbackToPending fallback pending behavior for failed auto-bind
 * @param pendingTtlMinutes pending enrollment TTL
 */
public record ExternalEnrollmentPolicyAdministrationRequest(
        String policyId,
        boolean enabled,
        ExternalEnrollmentPolicyMode mode,
        String providerId,
        String providerKindId,
        String evidenceKindId,
        String evidenceSchemaId,
        String issuer,
        String audience,
        String verificationComponentId,
        String trustAnchorFingerprintSummary,
        String certificateFingerprintSummary,
        ExternalEnrollmentMatchMode matchMode,
        String externalSubjectHash,
        List<String> claimNames,
        String defaultSecurityDomainId,
        String defaultClearanceLabel,
        int defaultClearanceRank,
        String defaultIntegrityLabel,
        int defaultIntegrityRank,
        List<String> defaultCompartments,
        List<String> defaultGroupIds,
        List<String> defaultRoleIds,
        String targetSubjectId,
        boolean fallbackToPending,
        int pendingTtlMinutes) {

    /**
     * Creates a validated administration request.
     */
    public ExternalEnrollmentPolicyAdministrationRequest {
        if (pendingTtlMinutes <= 0) {
            throw new IdentityRepositoryFormatException("pendingTtlMinutes must be positive.");
        }
    }
}

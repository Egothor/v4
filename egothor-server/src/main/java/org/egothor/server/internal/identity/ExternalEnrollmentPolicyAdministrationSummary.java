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
 * Safe external enrollment policy inventory summary.
 *
 * @param policyId policy identifier
 * @param enabled whether the policy can match evidence
 * @param mode enrollment mode
 * @param providerId trusted provider identifier
 * @param providerKindId trusted provider kind
 * @param evidenceKindId trusted evidence kind
 * @param evidenceSchemaId trusted evidence schema
 * @param matchMode bounded match mode
 * @param externalSubjectHash optional external subject hash
 * @param claimNames safe claim-name summary
 * @param defaultClearanceLabel low/default clearance label
 * @param defaultClearanceRank low/default clearance rank
 * @param defaultIntegrityLabel low/default integrity label
 * @param defaultIntegrityRank low/default integrity rank
 * @param defaultCompartments low/default compartments
 * @param defaultGroupIds low/default group allowlist
 * @param defaultRoleIds low/default role allowlist
 * @param targetSubjectId target subject id, if applicable
 * @param fallbackToPending fallback pending behavior
 * @param pendingTtlMinutes pending TTL
 * @param createdAt creation instant
 * @param updatedAt last update instant
 * @param createdBy creator subject id
 * @param updatedBy updater subject id
 * @param policyFingerprint safe deterministic policy fingerprint
 */
public record ExternalEnrollmentPolicyAdministrationSummary(
        String policyId,
        boolean enabled,
        ExternalEnrollmentPolicyMode mode,
        String providerId,
        String providerKindId,
        String evidenceKindId,
        String evidenceSchemaId,
        ExternalEnrollmentMatchMode matchMode,
        String externalSubjectHash,
        List<String> claimNames,
        String defaultClearanceLabel,
        int defaultClearanceRank,
        String defaultIntegrityLabel,
        int defaultIntegrityRank,
        List<String> defaultCompartments,
        List<String> defaultGroupIds,
        List<String> defaultRoleIds,
        String targetSubjectId,
        boolean fallbackToPending,
        int pendingTtlMinutes,
        String createdAt,
        String updatedAt,
        String createdBy,
        String updatedBy,
        String policyFingerprint) {

    static ExternalEnrollmentPolicyAdministrationSummary fromRecord(final ExternalEnrollmentPolicyRecord record) {
        return new ExternalEnrollmentPolicyAdministrationSummary(
                record.policyId(),
                record.enabled(),
                record.mode(),
                record.providerId(),
                record.providerKindId(),
                record.evidenceKindId(),
                record.evidenceSchemaId(),
                record.matchMode(),
                record.externalSubjectHash(),
                record.claimNames(),
                record.defaultClearanceLabel(),
                record.defaultClearanceRank(),
                record.defaultIntegrityLabel(),
                record.defaultIntegrityRank(),
                record.defaultCompartments(),
                record.defaultGroupIds(),
                record.defaultRoleIds(),
                record.targetSubjectId(),
                record.fallbackToPending(),
                record.pendingTtlMinutes(),
                record.createdAt(),
                record.updatedAt(),
                record.createdBy(),
                record.updatedBy(),
                record.policyFingerprint());
    }
}

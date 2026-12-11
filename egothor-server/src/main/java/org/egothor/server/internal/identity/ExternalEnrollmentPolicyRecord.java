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

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Durable bounded policy for external identity enrollment and low provisioning.
 *
 * @param policyId stable policy identifier
 * @param enabled whether this policy can match authentication evidence
 * @param mode enrollment and provisioning mode
 * @param providerId trusted normalized evidence provider
 * @param providerKindId trusted provider kind
 * @param evidenceKindId trusted evidence kind
 * @param evidenceSchemaId trusted evidence schema
 * @param issuer optional required issuer
 * @param audience optional required audience
 * @param verificationComponentId optional required verification component
 * @param trustAnchorFingerprintSummary optional required trust-anchor SHA-256 summary
 * @param certificateFingerprintSummary optional required certificate SHA-256 summary
 * @param matchMode bounded external subject matching mode
 * @param externalSubjectHash optional SHA-256 hash of the stable external subject
 * @param claimNames safe claim-name allowlist
 * @param defaultSecurityDomainId default low security domain
 * @param defaultClearanceLabel default low clearance label
 * @param defaultClearanceRank default low clearance rank
 * @param defaultIntegrityLabel default low integrity label
 * @param defaultIntegrityRank default low integrity rank
 * @param defaultCompartments default low compartment allowlist
 * @param defaultGroupIds explicit safe low group allowlist
 * @param defaultRoleIds explicit safe low role allowlist
 * @param targetSubjectId exact low target subject for {@link ExternalEnrollmentPolicyMode#AUTO_BIND_EXISTING_LOW}
 * @param fallbackToPending whether failed auto-bind may create a pending enrollment instead
 * @param pendingTtlMinutes pending enrollment time-to-live in minutes
 * @param createdAt creation instant
 * @param updatedAt last update instant
 * @param createdBy safe creator subject id
 * @param updatedBy safe updater subject id
 * @param policyFingerprint deterministic safe policy fingerprint
 */
public record ExternalEnrollmentPolicyRecord(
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
        int pendingTtlMinutes,
        String createdAt,
        String updatedAt,
        String createdBy,
        String updatedBy,
        String policyFingerprint) {

    /**
     * Maximum supported pending enrollment TTL.
     */
    public static final int MAX_PENDING_TTL_MINUTES = (int) Duration.ofDays(7L).toMinutes();

    /**
     * Default pending enrollment TTL.
     */
    public static final int DEFAULT_PENDING_TTL_MINUTES = (int) Duration.ofDays(1L).toMinutes();

    /**
     * Lowest supported confidentiality rank for low provisioning modes.
     */
    public static final int LOW_CLEARANCE_RANK = 0;

    /**
     * Lowest supported integrity/trust rank for low provisioning modes.
     */
    public static final int LOW_INTEGRITY_RANK = 0;

    /**
     * Conventional lowest confidentiality label used by low provisioning modes.
     */
    public static final String LOW_CLEARANCE_LABEL = "PUBLIC";

    /**
     * Conventional lowest integrity/trust label used by low provisioning modes.
     */
    public static final String LOW_INTEGRITY_LABEL = "LOW";

    /**
     * Creates a validated external enrollment policy record.
     */
    public ExternalEnrollmentPolicyRecord {
        policyId = IdentityValidation.validateMachineId(policyId, "policyId");
        mode = Objects.requireNonNull(mode, "mode");
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        providerKindId = IdentityValidation.validateProviderKindId(providerKindId);
        evidenceKindId = IdentityValidation.validateReference(evidenceKindId, "evidenceKindId");
        evidenceSchemaId = IdentityValidation.validateReference(evidenceSchemaId, "evidenceSchemaId");
        issuer = IdentityValidation.validateOptionalText(issuer, "issuer", 256);
        audience = IdentityValidation.validateOptionalText(audience, "audience", 256);
        verificationComponentId = IdentityValidation.validateOptionalText(
                verificationComponentId,
                "verificationComponentId",
                128);
        trustAnchorFingerprintSummary = IdentityValidation.validateOptionalSha256Fingerprint(
                trustAnchorFingerprintSummary,
                "trustAnchorFingerprintSummary");
        certificateFingerprintSummary = IdentityValidation.validateOptionalSha256Fingerprint(
                certificateFingerprintSummary,
                "certificateFingerprintSummary");
        matchMode = Objects.requireNonNull(matchMode, "matchMode");
        externalSubjectHash = IdentityValidation.validateOptionalSha256Fingerprint(
                externalSubjectHash,
                "externalSubjectHash");
        if (matchMode == ExternalEnrollmentMatchMode.EXACT_SUBJECT_HASH && externalSubjectHash == null) {
            throw new IdentityRepositoryFormatException("Exact external subject match requires a subject hash.");
        }
        claimNames = IdentityValidation.validateSortedReferenceSet(claimNames, "claimNames", true);
        defaultSecurityDomainId = IdentityValidation.validateMachineId(
                defaultSecurityDomainId,
                "defaultSecurityDomainId");
        defaultClearanceLabel = IdentityValidation.validateReference(defaultClearanceLabel, "defaultClearanceLabel");
        defaultClearanceRank = IdentityValidation.validateNonNegativeInt(
                defaultClearanceRank,
                "defaultClearanceRank");
        defaultIntegrityLabel = IdentityValidation.validateReference(defaultIntegrityLabel, "defaultIntegrityLabel");
        defaultIntegrityRank = IdentityValidation.validateNonNegativeInt(
                defaultIntegrityRank,
                "defaultIntegrityRank");
        defaultCompartments = IdentityValidation.validateSortedReferenceSet(
                defaultCompartments,
                "defaultCompartments",
                true);
        defaultGroupIds = IdentityValidation.validateSortedMachineIdSet(defaultGroupIds, "defaultGroupIds", true);
        defaultRoleIds = IdentityValidation.validateSortedMachineIdSet(defaultRoleIds, "defaultRoleIds", true);
        targetSubjectId = validateOptionalSubjectId(targetSubjectId);
        validateLowOnlyDefaults(
                mode,
                matchMode,
                defaultClearanceLabel,
                defaultClearanceRank,
                defaultIntegrityLabel,
                defaultIntegrityRank,
                defaultCompartments,
                defaultGroupIds,
                defaultRoleIds);
        if (mode == ExternalEnrollmentPolicyMode.AUTO_BIND_EXISTING_LOW && targetSubjectId == null) {
            throw new IdentityRepositoryFormatException("Auto-bind policy requires a target subject.");
        }
        pendingTtlMinutes = IdentityValidation.validatePositiveInt(pendingTtlMinutes, "pendingTtlMinutes");
        if (pendingTtlMinutes > MAX_PENDING_TTL_MINUTES) {
            throw new IdentityRepositoryFormatException("pendingTtlMinutes exceeds the maximum supported value.");
        }
        createdAt = IdentityValidation.validateRequiredInstant(createdAt, "createdAt");
        updatedAt = IdentityValidation.validateRequiredInstant(updatedAt, "updatedAt");
        IdentityValidation.validateInstantNotBefore(createdAt, updatedAt, "createdAt", "updatedAt");
        createdBy = IdentityValidation.validateSubjectId(createdBy);
        updatedBy = IdentityValidation.validateSubjectId(updatedBy);
        policyFingerprint = IdentityValidation.validateSha256Fingerprint(policyFingerprint, "policyFingerprint");
    }

    ExternalEnrollmentPolicyRecord withEnabled(
            final boolean nextEnabled,
            final String actorSubjectId,
            final String updatedAtValue,
            final String nextFingerprint) {
        return new ExternalEnrollmentPolicyRecord(
                policyId,
                nextEnabled,
                nextEnabled ? mode : ExternalEnrollmentPolicyMode.DISABLED,
                providerId,
                providerKindId,
                evidenceKindId,
                evidenceSchemaId,
                issuer,
                audience,
                verificationComponentId,
                trustAnchorFingerprintSummary,
                certificateFingerprintSummary,
                matchMode,
                externalSubjectHash,
                claimNames,
                defaultSecurityDomainId,
                defaultClearanceLabel,
                defaultClearanceRank,
                defaultIntegrityLabel,
                defaultIntegrityRank,
                defaultCompartments,
                defaultGroupIds,
                defaultRoleIds,
                targetSubjectId,
                fallbackToPending,
                pendingTtlMinutes,
                createdAt,
                updatedAtValue,
                createdBy,
                actorSubjectId,
                nextFingerprint);
    }

    @Override
    public String toString() {
        return "ExternalEnrollmentPolicyRecord[policyId=" + policyId
                + ",enabled=" + enabled
                + ",mode=" + mode
                + ",providerId=" + providerId
                + ",evidenceKindId=" + evidenceKindId
                + ",matchMode=" + matchMode
                + ",externalSubjectHash=<redacted>"
                + ",roleCount=" + defaultRoleIds.size()
                + ",groupCount=" + defaultGroupIds.size() + "]";
    }

    private static String validateOptionalSubjectId(final String value) {
        if (value == null) {
            return null;
        }
        return IdentityValidation.validateSubjectId(value);
    }

    private static void validateLowOnlyDefaults(
            final ExternalEnrollmentPolicyMode modeValue,
            final ExternalEnrollmentMatchMode matchModeValue,
            final String clearanceLabel,
            final int clearanceRank,
            final String integrityLabelValue,
            final int integrityRankValue,
            final List<String> compartments,
            final List<String> groups,
            final List<String> roles) {
        if (modeValue == ExternalEnrollmentPolicyMode.DISABLED) {
            return;
        }
        if (!LOW_CLEARANCE_LABEL.equals(clearanceLabel) || clearanceRank != LOW_CLEARANCE_RANK) {
            throw new IdentityRepositoryFormatException(
                    "Low external enrollment policy requires the lowest confidentiality posture.");
        }
        if (!LOW_INTEGRITY_LABEL.equals(integrityLabelValue) || integrityRankValue != LOW_INTEGRITY_RANK) {
            throw new IdentityRepositoryFormatException(
                    "Low external enrollment policy requires the lowest integrity posture.");
        }
        if (!compartments.isEmpty()) {
            throw new IdentityRepositoryFormatException(
                    "Low external enrollment policy must not configure default compartments.");
        }
        if (!groups.isEmpty()) {
            throw new IdentityRepositoryFormatException(
                    "Low external enrollment policy must not configure default groups.");
        }
        if (!roles.isEmpty()) {
            throw new IdentityRepositoryFormatException(
                    "Low external enrollment policy must not configure default roles.");
        }
        if (modeValue == ExternalEnrollmentPolicyMode.AUTO_BIND_EXISTING_LOW
                && matchModeValue != ExternalEnrollmentMatchMode.EXACT_SUBJECT_HASH) {
            throw new IdentityRepositoryFormatException(
                    "Auto-bind low policy requires exact external subject hash matching.");
        }
    }
}

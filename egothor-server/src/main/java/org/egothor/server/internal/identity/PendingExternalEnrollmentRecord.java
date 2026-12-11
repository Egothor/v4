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
import java.util.Objects;

/**
 * Durable pending external enrollment record containing only safe evidence summaries.
 *
 * @param enrollmentId stable enrollment identifier
 * @param policyId matched policy identifier
 * @param state pending enrollment state
 * @param providerId normalized evidence provider
 * @param evidenceKindId normalized evidence kind
 * @param evidenceSchemaId normalized evidence schema
 * @param externalSubjectHash SHA-256 hash of the stable external subject
 * @param evidenceFingerprint SHA-256 fingerprint of the safe evidence summary
 * @param claimsDigest optional normalized claims digest
 * @param claimNames safe claim-name summary
 * @param createdAt creation instant
 * @param lastSeenAt last matching evidence instant
 * @param expiresAt expiration instant
 * @param attemptCount bounded duplicate observation count
 * @param decidedAt optional decision instant
 * @param decidedBy optional deciding subject id
 * @param decisionReason optional safe decision reason
 */
public record PendingExternalEnrollmentRecord(
        String enrollmentId,
        String policyId,
        PendingExternalEnrollmentState state,
        String providerId,
        String evidenceKindId,
        String evidenceSchemaId,
        String externalSubjectHash,
        String evidenceFingerprint,
        String claimsDigest,
        List<String> claimNames,
        String createdAt,
        String lastSeenAt,
        String expiresAt,
        int attemptCount,
        String decidedAt,
        String decidedBy,
        String decisionReason) {

    /**
     * Maximum duplicate first-contact observations retained in a pending record.
     */
    public static final int MAX_ATTEMPT_COUNT = 1_000_000;

    /**
     * Creates a validated pending external enrollment record.
     */
    public PendingExternalEnrollmentRecord {
        enrollmentId = IdentityValidation.validateMachineId(enrollmentId, "enrollmentId");
        policyId = IdentityValidation.validateMachineId(policyId, "policyId");
        state = Objects.requireNonNull(state, "state");
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        evidenceKindId = IdentityValidation.validateReference(evidenceKindId, "evidenceKindId");
        evidenceSchemaId = IdentityValidation.validateReference(evidenceSchemaId, "evidenceSchemaId");
        externalSubjectHash = IdentityValidation.validateSha256Fingerprint(
                externalSubjectHash,
                "externalSubjectHash");
        evidenceFingerprint = IdentityValidation.validateSha256Fingerprint(
                evidenceFingerprint,
                "evidenceFingerprint");
        claimsDigest = IdentityValidation.validateOptionalSha256Fingerprint(claimsDigest, "claimsDigest");
        claimNames = IdentityValidation.validateSortedReferenceSet(claimNames, "claimNames", true);
        createdAt = IdentityValidation.validateRequiredInstant(createdAt, "createdAt");
        lastSeenAt = IdentityValidation.validateRequiredInstant(lastSeenAt, "lastSeenAt");
        expiresAt = IdentityValidation.validateRequiredInstant(expiresAt, "expiresAt");
        IdentityValidation.validateInstantNotBefore(createdAt, lastSeenAt, "createdAt", "lastSeenAt");
        IdentityValidation.validateInstantNotBefore(createdAt, expiresAt, "createdAt", "expiresAt");
        attemptCount = IdentityValidation.validatePositiveInt(attemptCount, "attemptCount");
        if (attemptCount > MAX_ATTEMPT_COUNT) {
            throw new IdentityRepositoryFormatException("attemptCount exceeds the maximum supported value.");
        }
        decidedAt = IdentityValidation.validateOptionalInstant(decidedAt, "decidedAt");
        decidedBy = validateOptionalSubjectId(decidedBy);
        decisionReason = IdentityValidation.validateOptionalText(decisionReason, "decisionReason", 128);
        if (state != PendingExternalEnrollmentState.PENDING && (decidedAt == null || decidedBy == null)) {
            throw new IdentityRepositoryFormatException("Terminal enrollment state requires decision metadata.");
        }
    }

    PendingExternalEnrollmentRecord withSeen(final String lastSeenAtValue) {
        final int nextAttemptCount = attemptCount == MAX_ATTEMPT_COUNT ? MAX_ATTEMPT_COUNT : attemptCount + 1;
        return new PendingExternalEnrollmentRecord(
                enrollmentId,
                policyId,
                state,
                providerId,
                evidenceKindId,
                evidenceSchemaId,
                externalSubjectHash,
                evidenceFingerprint,
                claimsDigest,
                claimNames,
                createdAt,
                lastSeenAtValue,
                expiresAt,
                nextAttemptCount,
                decidedAt,
                decidedBy,
                decisionReason);
    }

    PendingExternalEnrollmentRecord withDecision(
            final PendingExternalEnrollmentState nextState,
            final String actorSubjectId,
            final String decidedAtValue,
            final String reason) {
        return new PendingExternalEnrollmentRecord(
                enrollmentId,
                policyId,
                nextState,
                providerId,
                evidenceKindId,
                evidenceSchemaId,
                externalSubjectHash,
                evidenceFingerprint,
                claimsDigest,
                claimNames,
                createdAt,
                lastSeenAt,
                expiresAt,
                attemptCount,
                decidedAtValue,
                actorSubjectId,
                reason);
    }

    @Override
    public String toString() {
        return "PendingExternalEnrollmentRecord[enrollmentId=" + enrollmentId
                + ",policyId=" + policyId
                + ",state=" + state
                + ",providerId=" + providerId
                + ",externalSubjectHash=<redacted>"
                + ",attemptCount=" + attemptCount + "]";
    }

    private static String validateOptionalSubjectId(final String value) {
        if (value == null) {
            return null;
        }
        return IdentityValidation.validateSubjectId(value);
    }
}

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
 * Safe pending external enrollment inventory summary.
 *
 * @param enrollmentId enrollment identifier
 * @param policyId matched policy identifier
 * @param state enrollment state
 * @param providerId provider identifier
 * @param evidenceKindId evidence kind
 * @param evidenceSchemaId evidence schema
 * @param externalSubjectHash SHA-256 external subject hash
 * @param evidenceFingerprint safe evidence summary fingerprint
 * @param claimsDigest optional claims digest
 * @param claimNames safe claim names
 * @param createdAt creation instant
 * @param lastSeenAt last seen instant
 * @param expiresAt expiration instant
 * @param attemptCount duplicate observation count
 * @param decidedAt decision instant
 * @param decidedBy decision actor
 * @param decisionReason safe decision reason
 */
public record PendingExternalEnrollmentAdministrationSummary(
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

    static PendingExternalEnrollmentAdministrationSummary fromRecord(final PendingExternalEnrollmentRecord record) {
        return new PendingExternalEnrollmentAdministrationSummary(
                record.enrollmentId(),
                record.policyId(),
                record.state(),
                record.providerId(),
                record.evidenceKindId(),
                record.evidenceSchemaId(),
                record.externalSubjectHash(),
                record.evidenceFingerprint(),
                record.claimsDigest(),
                record.claimNames(),
                record.createdAt(),
                record.lastSeenAt(),
                record.expiresAt(),
                record.attemptCount(),
                record.decidedAt(),
                record.decidedBy(),
                record.decisionReason());
    }
}

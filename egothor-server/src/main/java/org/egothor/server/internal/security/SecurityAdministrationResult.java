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

package org.egothor.server.internal.security;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Aggregate-only result for an internal T14 security-administration operation.
 *
 * @param status terminal operation status
 * @param reason safe reason code
 * @param affectedCount number of records durably affected, or zero for denied and unsupported operations
 * @param warnings bounded safe warning codes
 */
public record SecurityAdministrationResult(
        SecurityAdministrationStatus status,
        SecurityAdministrationReason reason,
        int affectedCount,
        Map<String, String> warnings) {

    /**
     * Creates a validated aggregate result.
     */
    public SecurityAdministrationResult {
        status = Objects.requireNonNull(status, "status");
        reason = Objects.requireNonNull(reason, "reason");
        if (affectedCount < 0) {
            throw new IllegalArgumentException("affectedCount must be non-negative.");
        }
        warnings = validateWarnings(warnings);
    }

    /**
     * Returns a successful mutation result.
     *
     * @param affectedCount affected record count
     * @return successful result
     */
    public static SecurityAdministrationResult success(final int affectedCount) {
        return new SecurityAdministrationResult(
                SecurityAdministrationStatus.SUCCESS,
                SecurityAdministrationReason.SUCCESS,
                affectedCount,
                Map.of());
    }

    /**
     * Returns a denied result.
     *
     * @param reason safe denial reason
     * @return denied result
     */
    public static SecurityAdministrationResult denied(final SecurityAdministrationReason reason) {
        return new SecurityAdministrationResult(SecurityAdministrationStatus.DENIED, reason, 0, Map.of());
    }

    /**
     * Returns a rejected result.
     *
     * @param reason safe rejection reason
     * @return rejected result
     */
    public static SecurityAdministrationResult rejected(final SecurityAdministrationReason reason) {
        return new SecurityAdministrationResult(SecurityAdministrationStatus.REJECTED, reason, 0, Map.of());
    }

    /**
     * Returns an unsupported result.
     *
     * @param reason safe unsupported reason
     * @return unsupported result
     */
    public static SecurityAdministrationResult unsupported(final SecurityAdministrationReason reason) {
        return new SecurityAdministrationResult(SecurityAdministrationStatus.UNSUPPORTED, reason, 0, Map.of());
    }

    /**
     * Returns a failed result.
     *
     * @param reason safe failure reason
     * @return failed result
     */
    public static SecurityAdministrationResult failed(final SecurityAdministrationReason reason) {
        return new SecurityAdministrationResult(SecurityAdministrationStatus.FAILED, reason, 0, Map.of());
    }

    private static Map<String, String> validateWarnings(final Map<String, String> warnings) {
        Objects.requireNonNull(warnings, "warnings");
        final LinkedHashMap<String, String> validated = new LinkedHashMap<>(warnings.size());
        for (final Map.Entry<String, String> entry : warnings.entrySet()) {
            if (!isClosedWarning(entry.getKey(), entry.getValue())) {
                throw new IllegalArgumentException("Security-administration warnings must use closed safe codes.");
            }
            validated.put(entry.getKey(), entry.getValue());
        }
        return Map.copyOf(validated);
    }

    private static boolean isClosedWarning(final String key, final String value) {
        return switch (key) {
            case "postcommitAudit" -> "POSTCOMMIT_AUDIT_FAILED".equals(value);
            case "sessionRegistry" -> "UNSUPPORTED".equals(value);
            case "chainDiagnostic" -> isAuditChainDiagnostic(value);
            default -> false;
        };
    }

    private static boolean isAuditChainDiagnostic(final String value) {
        return switch (value) {
            case "VALID",
                    "STATE_WITHOUT_SEGMENTS",
                    "SEGMENT_SEQUENCE_GAP",
                    "CHAIN_STATE_MISSING",
                    "CHAIN_STATE_MISMATCH",
                    "MALFORMED_UTF8",
                    "INVALID_AUDIT_LOG",
                    "INVALID_LINE",
                    "CHAIN_MISMATCH",
                    "EVENT_HASH_MISMATCH" -> true;
            default -> false;
        };
    }
}

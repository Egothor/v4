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

package org.egothor.server.internal.governance;

import java.util.List;
import java.util.Objects;

/**
 * Aggregate-only T13 delete-by-query governance result.
 *
 * <p>The result never contains per-document hits, document keys, metadata, snippets, source text,
 * local document ids, barrel ids, filesystem paths, raw query text, raw terms, or kernel internal
 * diagnostics. The deleted count is present only when the delegated public T11 operation reports an
 * aggregate count.</p>
 *
 * @param status aggregate operation status
 * @param failureReason redacted failure reason, or {@code null}
 * @param deletedDocuments authoritative aggregate deleted count reported by T11
 * @param auditWarnings bounded audit warning identifiers
 */
public record DeleteByQueryGovernanceResult(
        DeleteByQueryGovernanceStatus status,
        DeleteByQueryGovernanceFailureReason failureReason,
        long deletedDocuments,
        List<String> auditWarnings) {

    /**
     * Creates a validated aggregate result.
     *
     * @throws IllegalArgumentException if {@code deletedDocuments} is negative
     */
    public DeleteByQueryGovernanceResult {
        status = Objects.requireNonNull(status, "status");
        if (deletedDocuments < 0L) {
            throw new IllegalArgumentException("deletedDocuments must be non-negative.");
        }
        auditWarnings = List.copyOf(Objects.requireNonNull(auditWarnings, "auditWarnings"));
    }

    /**
     * Returns an accepted validation result.
     *
     * @return accepted result
     */
    public static DeleteByQueryGovernanceResult accepted() {
        return new DeleteByQueryGovernanceResult(
                DeleteByQueryGovernanceStatus.ACCEPTED,
                null,
                0L,
                List.of());
    }

    /**
     * Returns a rejected result.
     *
     * @param reason redacted failure reason
     * @return rejected result
     */
    public static DeleteByQueryGovernanceResult rejected(final DeleteByQueryGovernanceFailureReason reason) {
        return new DeleteByQueryGovernanceResult(
                DeleteByQueryGovernanceStatus.REJECTED,
                Objects.requireNonNull(reason, "reason"),
                0L,
                List.of());
    }

    /**
     * Returns a failed result.
     *
     * @param reason redacted failure reason
     * @return failed result
     */
    public static DeleteByQueryGovernanceResult failed(final DeleteByQueryGovernanceFailureReason reason) {
        return new DeleteByQueryGovernanceResult(
                DeleteByQueryGovernanceStatus.FAILED,
                Objects.requireNonNull(reason, "reason"),
                0L,
                List.of());
    }
}

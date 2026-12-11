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

package org.egothor.documentstore.internal.kappa;

import java.util.List;
import java.util.Objects;

/**
 * Bounded redacted K3 document-server operation result.
 *
 * @param status operation status
 * @param reason bounded reason
 * @param snapshot optional active snapshot for successful mutation results
 * @param payload optional verified payload for successful read results
 * @param itemVersionIds bounded version list for successful version-list results
 * @param auditWarnings bounded audit warnings
 */
record KappaDocumentOperationResult(
        KappaDocumentOperationStatus status,
        KappaDocumentOperationReason reason,
        KappaScalableDomainSnapshot snapshot,
        KappaCurrentFilePayload payload,
        List<StoredItemVersionId> itemVersionIds,
        List<String> auditWarnings) {

    private static final String TERMINAL_SUCCESS_AUDIT_WARNING = "TERMINAL_SUCCESS_AUDIT_UNAVAILABLE";

    KappaDocumentOperationResult {
        status = Objects.requireNonNull(status, "status");
        reason = Objects.requireNonNull(reason, "reason");
        itemVersionIds = List.copyOf(Objects.requireNonNull(itemVersionIds, "itemVersionIds"));
        auditWarnings = List.copyOf(Objects.requireNonNull(auditWarnings, "auditWarnings"));
    }

    static KappaDocumentOperationResult succeededWithSnapshot(final KappaScalableDomainSnapshot snapshot) {
        return new KappaDocumentOperationResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                Objects.requireNonNull(snapshot, "snapshot"),
                null,
                List.of(),
                List.of());
    }

    static KappaDocumentOperationResult succeededWithPayload(final KappaCurrentFilePayload payload) {
        return new KappaDocumentOperationResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                null,
                Objects.requireNonNull(payload, "payload"),
                List.of(),
                List.of());
    }

    static KappaDocumentOperationResult succeededWithVersions(final List<StoredItemVersionId> itemVersionIds) {
        return new KappaDocumentOperationResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                null,
                null,
                itemVersionIds,
                List.of());
    }

    static KappaDocumentOperationResult committedWithTerminalAuditWarning(final KappaScalableDomainSnapshot snapshot) {
        return new KappaDocumentOperationResult(
                KappaDocumentOperationStatus.COMMITTED_WITH_AUDIT_WARNING,
                KappaDocumentOperationReason.TERMINAL_AUDIT_UNAVAILABLE,
                Objects.requireNonNull(snapshot, "snapshot"),
                null,
                List.of(),
                List.of(TERMINAL_SUCCESS_AUDIT_WARNING));
    }

    static KappaDocumentOperationResult denied() {
        return failure(KappaDocumentOperationStatus.DENIED, KappaDocumentOperationReason.UNAUTHORIZED);
    }

    static KappaDocumentOperationResult auditUnavailable() {
        return failure(KappaDocumentOperationStatus.AUDIT_UNAVAILABLE, KappaDocumentOperationReason.AUDIT_UNAVAILABLE);
    }

    static KappaDocumentOperationResult failed(final KappaDocumentOperationReason reason) {
        return failure(KappaDocumentOperationStatus.FAILED, reason);
    }

    private static KappaDocumentOperationResult failure(
            final KappaDocumentOperationStatus status,
            final KappaDocumentOperationReason reason) {
        return new KappaDocumentOperationResult(status, reason, null, null, List.of(), List.of());
    }

    @Override
    public String toString() {
        return "KappaDocumentOperationResult[status=" + status
                + ",reason=" + reason
                + ",hasSnapshot=" + (snapshot != null)
                + ",hasPayload=" + (payload != null)
                + ",itemVersionCount=" + itemVersionIds.size()
                + ",auditWarningCount=" + auditWarnings.size() + "]";
    }
}

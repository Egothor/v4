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
 * Bounded redacted K11e source-key document-server operation result.
 *
 * @param status operation status
 * @param reason bounded operation reason
 * @param authorizationReason bounded authorization reason when denial came from K11d
 * @param snapshot optional active snapshot for successful mutations
 * @param payload optional verified payload for successful reads
 * @param itemVersionIds bounded authorized version ids
 * @param metadata optional safe metadata envelope
 * @param snippetResult optional bounded snippet result
 * @param auditWarnings bounded audit warnings
 */
record KappaSourceKeyDocumentOperationResult(
        KappaDocumentOperationStatus status,
        KappaDocumentOperationReason reason,
        KappaDocumentServerAuthorizationReason authorizationReason,
        KappaScalableDomainSnapshot snapshot,
        KappaCurrentFilePayload payload,
        List<StoredItemVersionId> itemVersionIds,
        KappaSourceKeyDocumentMetadata metadata,
        SnippetResult snippetResult,
        List<String> auditWarnings) {

    private static final String TERMINAL_SUCCESS_AUDIT_WARNING = "TERMINAL_SUCCESS_AUDIT_UNAVAILABLE";

    KappaSourceKeyDocumentOperationResult {
        status = Objects.requireNonNull(status, "status");
        reason = Objects.requireNonNull(reason, "reason");
        authorizationReason = Objects.requireNonNull(authorizationReason, "authorizationReason");
        itemVersionIds = List.copyOf(Objects.requireNonNull(itemVersionIds, "itemVersionIds"));
        auditWarnings = List.copyOf(Objects.requireNonNull(auditWarnings, "auditWarnings"));
    }

    static KappaSourceKeyDocumentOperationResult succeededWithSnapshot(final KappaScalableDomainSnapshot snapshot) {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                KappaDocumentServerAuthorizationReason.ALLOWED,
                Objects.requireNonNull(snapshot, "snapshot"),
                null,
                List.of(),
                null,
                null,
                List.of());
    }

    static KappaSourceKeyDocumentOperationResult succeededWithPayload(final KappaCurrentFilePayload payload) {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                KappaDocumentServerAuthorizationReason.ALLOWED,
                null,
                Objects.requireNonNull(payload, "payload"),
                List.of(),
                null,
                null,
                List.of());
    }

    static KappaSourceKeyDocumentOperationResult succeededWithVersions(
            final List<StoredItemVersionId> itemVersionIds) {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                KappaDocumentServerAuthorizationReason.ALLOWED,
                null,
                null,
                itemVersionIds,
                null,
                null,
                List.of());
    }

    static KappaSourceKeyDocumentOperationResult succeededWithMetadata(
            final KappaSourceKeyDocumentMetadata metadata) {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                KappaDocumentServerAuthorizationReason.ALLOWED,
                null,
                null,
                List.of(),
                Objects.requireNonNull(metadata, "metadata"),
                null,
                List.of());
    }

    static KappaSourceKeyDocumentOperationResult succeededWithSnippet(final SnippetResult snippetResult) {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                KappaDocumentServerAuthorizationReason.ALLOWED,
                null,
                null,
                List.of(),
                null,
                Objects.requireNonNull(snippetResult, "snippetResult"),
                List.of());
    }

    static KappaSourceKeyDocumentOperationResult committedWithTerminalAuditWarning(
            final KappaScalableDomainSnapshot snapshot) {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.COMMITTED_WITH_AUDIT_WARNING,
                KappaDocumentOperationReason.TERMINAL_AUDIT_UNAVAILABLE,
                KappaDocumentServerAuthorizationReason.ALLOWED,
                Objects.requireNonNull(snapshot, "snapshot"),
                null,
                List.of(),
                null,
                null,
                List.of(TERMINAL_SUCCESS_AUDIT_WARNING));
    }

    static KappaSourceKeyDocumentOperationResult denied(final KappaDocumentServerAuthorizationReason reason) {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.DENIED,
                KappaDocumentOperationReason.UNAUTHORIZED,
                Objects.requireNonNull(reason, "reason"),
                null,
                null,
                List.of(),
                null,
                null,
                List.of());
    }

    static KappaSourceKeyDocumentOperationResult auditUnavailable() {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.AUDIT_UNAVAILABLE,
                KappaDocumentOperationReason.AUDIT_UNAVAILABLE,
                KappaDocumentServerAuthorizationReason.ALLOWED,
                null,
                null,
                List.of(),
                null,
                null,
                List.of());
    }

    static KappaSourceKeyDocumentOperationResult failed(final KappaDocumentOperationReason reason) {
        return new KappaSourceKeyDocumentOperationResult(
                KappaDocumentOperationStatus.FAILED,
                Objects.requireNonNull(reason, "reason"),
                KappaDocumentServerAuthorizationReason.ALLOWED,
                null,
                null,
                List.of(),
                null,
                null,
                List.of());
    }

    @Override
    public String toString() {
        return "KappaSourceKeyDocumentOperationResult[status=" + status
                + ",reason=" + reason
                + ",authorizationReason=" + authorizationReason
                + ",hasSnapshot=" + (snapshot != null)
                + ",hasPayload=" + (payload != null)
                + ",versionCount=" + itemVersionIds.size()
                + ",hasMetadata=" + (metadata != null)
                + ",hasSnippet=" + (snippetResult != null)
                + ",auditWarningCount=" + auditWarnings.size() + "]";
    }
}

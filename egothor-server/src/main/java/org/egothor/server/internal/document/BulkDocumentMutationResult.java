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

package org.egothor.server.internal.document;

import java.util.List;

/**
 * Bounded result for a bulk document mutation operation.
 *
 * @param status aggregate status
 * @param failureReason optional aggregate failure reason
 * @param itemResults bounded per-item result list
 * @param acceptedCount accepted item count
 * @param failedCount failed item count
 * @param addedDocuments kernel-reported added document count
 * @param updatedDocuments inferred updated document count when public kernel result exposes it
 * @param deletedDocuments kernel-reported deleted document count
 * @param auditWarnings bounded audit warning identifiers
 */
public record BulkDocumentMutationResult(
        DocumentMutationStatus status,
        DocumentMutationFailureReason failureReason,
        List<DocumentMutationItemResult> itemResults,
        long acceptedCount,
        long failedCount,
        long addedDocuments,
        long updatedDocuments,
        long deletedDocuments,
        List<String> auditWarnings) {

    /**
     * Creates a validated bulk mutation result.
     */
    public BulkDocumentMutationResult {
        status = java.util.Objects.requireNonNull(status, "status");
        itemResults = List.copyOf(java.util.Objects.requireNonNull(itemResults, "itemResults"));
        auditWarnings = List.copyOf(java.util.Objects.requireNonNull(auditWarnings, "auditWarnings"));
    }

    static BulkDocumentMutationResult rejected(final DocumentMutationFailureReason reason, final int failedCount) {
        return new BulkDocumentMutationResult(
                DocumentMutationStatus.REJECTED,
                reason,
                List.of(),
                0L,
                failedCount,
                0L,
                0L,
                0L,
                List.of());
    }
}

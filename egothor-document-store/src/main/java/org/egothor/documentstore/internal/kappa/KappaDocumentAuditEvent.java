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

import java.util.Objects;

/**
 * Redacted K3 document-server audit event.
 *
 * @param operation audited operation
 * @param outcome audited outcome
 * @param reason bounded reason
 * @param actorSubjectId safe subject identifier
 * @param securityDomainId safe security-domain identifier
 * @param domainId safe Kappa domain identifier
 * @param itemId optional opaque item identifier
 * @param itemVersionId optional opaque item-version identifier
 * @param fileEntryId optional opaque file-entry identifier
 * @param byteCount safe byte count, or zero when not applicable
 * @param versionCount safe version count, or zero when not applicable
 * @param policyFingerprint safe policy/configuration fingerprint
 * @param requestId safe request id
 * @param correlationId safe correlation id
 */
record KappaDocumentAuditEvent(
        KappaDocumentServerOperation operation,
        KappaDocumentAuditOutcome outcome,
        KappaDocumentOperationReason reason,
        String actorSubjectId,
        String securityDomainId,
        DocumentStoreDomainId domainId,
        StoredItemId itemId,
        StoredItemVersionId itemVersionId,
        StoredFileEntryId fileEntryId,
        long byteCount,
        int versionCount,
        String policyFingerprint,
        String requestId,
        String correlationId) {

    KappaDocumentAuditEvent {
        operation = Objects.requireNonNull(operation, "operation");
        outcome = Objects.requireNonNull(outcome, "outcome");
        reason = Objects.requireNonNull(reason, "reason");
        actorSubjectId = KappaDocumentServerSecurityContext.requireToken(actorSubjectId, "actorSubjectId", 128);
        securityDomainId = KappaDocumentServerSecurityContext.requireToken(securityDomainId, "securityDomainId", 128);
        domainId = Objects.requireNonNull(domainId, "domainId");
        if (byteCount < 0L) {
            throw new IllegalArgumentException("byteCount must be non-negative.");
        }
        if (versionCount < 0) {
            throw new IllegalArgumentException("versionCount must be non-negative.");
        }
        policyFingerprint = KappaDocumentServerSecurityContext.requireToken(
                policyFingerprint,
                "policyFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
        requestId = KappaDocumentServerSecurityContext.requireToken(requestId, "requestId", 128);
        correlationId = KappaDocumentServerSecurityContext.requireToken(correlationId, "correlationId", 128);
    }
}

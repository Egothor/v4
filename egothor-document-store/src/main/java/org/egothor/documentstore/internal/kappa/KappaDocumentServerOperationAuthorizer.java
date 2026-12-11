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
import org.egothor.documentstore.security.DocumentSecurityCompartmentSet;
import org.egothor.documentstore.security.DocumentSecurityLevel;
import org.egothor.documentstore.security.DocumentSecurityObjectLabel;
import org.egothor.documentstore.security.DocumentSecurityPolicyDecision;
import org.egothor.documentstore.security.DocumentSecurityPolicyEvaluator;
import org.egothor.documentstore.security.DocumentSecurityPolicyReason;
import org.egothor.documentstore.security.DocumentSecuritySubjectContext;

/**
 * Stateless K11d document-server operation authorization foundation.
 *
 * <p>The authorizer maps closed document-server operation kinds to operation permissions and to the
 * shared Bell-LaPadula/Biba policy boundary. It consumes K11b durable stored-label evidence as
 * object truth and K10 token/session material only as access and subject evidence.</p>
 */
final class KappaDocumentServerOperationAuthorizer {

    private KappaDocumentServerOperationAuthorizer() {
        throw new AssertionError("No instances of KappaDocumentServerOperationAuthorizer are allowed.");
    }

    static KappaDocumentServerAuthorizationDecision authorize(
            final KappaDocumentServerAuthorizationRequest request) {
        if (request == null) {
            return KappaDocumentServerAuthorizationDecision.deny(
                    KappaDocumentServerAuthorizationReason.MISSING_AUTHORITY_EVIDENCE);
        }
        final KappaDocumentServerAuthorityEvidence authority = request.authorityEvidence();
        if (!authority.accepted()) {
            return KappaDocumentServerAuthorizationDecision.deny(authority.rejectionReason());
        }
        final KappaDocumentServerSecurityContext context = authority.securityContext();
        if (!context.hasPermission(request.operationKind().requiredPermission())) {
            return KappaDocumentServerAuthorizationDecision.deny(
                    KappaDocumentServerAuthorizationReason.INSUFFICIENT_OPERATION_PERMISSION);
        }
        if (request.operationKind().semantic() == KappaDocumentServerOperationSemantic.GOVERNANCE
                && !request.policy().governanceOperationsAllowed()) {
            return KappaDocumentServerAuthorizationDecision.deny(
                    KappaDocumentServerAuthorizationReason.GOVERNANCE_OPERATION_DENIED);
        }
        if (!request.policy().requireStoredLabels()) {
            return KappaDocumentServerAuthorizationDecision.allow();
        }
        if (request.target().malformedLabelEvidence()) {
            return KappaDocumentServerAuthorizationDecision.deny(
                    KappaDocumentServerAuthorizationReason.MALFORMED_STORED_LABEL);
        }
        final KappaDocumentServerAuthorizationDecision labelPresence = requireLabels(request);
        if (!labelPresence.allowed()) {
            return labelPresence;
        }
        final DocumentSecuritySubjectContext subject = subjectContext(request);
        final KappaDocumentServerAuthorizationDecision itemDecision =
                evaluateLabel(request, subject, request.target().itemLabel());
        if (!itemDecision.allowed()) {
            return itemDecision;
        }
        if (requiresItemVersionLabel(request.operationKind())) {
            final KappaDocumentServerAuthorizationDecision versionDecision =
                    evaluateLabel(request, subject, request.target().itemVersionLabel());
            if (!versionDecision.allowed()) {
                return versionDecision;
            }
        }
        if (requiresFileVersionLabel(request.operationKind())) {
            return evaluateLabel(request, subject, request.target().fileVersionLabel());
        }
        return KappaDocumentServerAuthorizationDecision.allow();
    }

    private static KappaDocumentServerAuthorizationDecision requireLabels(
            final KappaDocumentServerAuthorizationRequest request) {
        if (request.target().itemLabel() == null) {
            return KappaDocumentServerAuthorizationDecision.deny(
                    KappaDocumentServerAuthorizationReason.MISSING_STORED_LABEL);
        }
        if (requiresItemVersionLabel(request.operationKind()) && request.target().itemVersionLabel() == null) {
            return KappaDocumentServerAuthorizationDecision.deny(
                    KappaDocumentServerAuthorizationReason.MISSING_STORED_LABEL);
        }
        if (requiresFileVersionLabel(request.operationKind()) && request.target().fileVersionLabel() == null) {
            return KappaDocumentServerAuthorizationDecision.deny(
                    KappaDocumentServerAuthorizationReason.MISSING_STORED_LABEL);
        }
        return KappaDocumentServerAuthorizationDecision.allow();
    }

    private static boolean requiresItemVersionLabel(final KappaDocumentServerOperationKind operationKind) {
        return switch (operationKind) {
            case LIST_VERSIONS, STORE_NEW_OBJECT, CREATE_VERSION, REPLACE, READ_CURRENT, READ_HISTORICAL,
                    READ_PROJECTION, SNIPPET, RESULT_MATERIALIZATION, INDEX_FROM_SOURCE -> true;
            case READ_SAFE_METADATA, RELABEL, PURGE_DELETE -> false;
        };
    }

    private static boolean requiresFileVersionLabel(final KappaDocumentServerOperationKind operationKind) {
        return switch (operationKind) {
            case STORE_NEW_OBJECT, CREATE_VERSION, REPLACE, READ_CURRENT, READ_HISTORICAL, READ_PROJECTION,
                    SNIPPET, RESULT_MATERIALIZATION, INDEX_FROM_SOURCE -> true;
            case LIST_VERSIONS, READ_SAFE_METADATA, RELABEL, PURGE_DELETE -> false;
        };
    }

    private static KappaDocumentServerAuthorizationDecision evaluateLabel(
            final KappaDocumentServerAuthorizationRequest request,
            final DocumentSecuritySubjectContext subject,
            final KappaStoredSecurityLabelEntry entry) {
        final DocumentSecurityObjectLabel object = objectLabel(entry.label());
        final DocumentSecurityPolicyDecision decision = switch (request.operationKind().semantic()) {
            case DISCLOSURE -> DocumentSecurityPolicyEvaluator.evaluateRead(
                    subject,
                    object,
                    request.policy().bellLaPadulaPolicy(),
                    request.policy().bibaPolicy());
            case MUTATION -> DocumentSecurityPolicyEvaluator.evaluateWrite(
                    subject,
                    object,
                    request.policy().sourceClassificationRank(),
                    request.policy().bellLaPadulaPolicy(),
                    request.policy().bibaPolicy());
            case GOVERNANCE -> evaluateGovernance(request, subject, object);
            case INDEX_FROM_SOURCE -> evaluateIndexFromSource(request, subject, object);
        };
        if (decision.allowed()) {
            return KappaDocumentServerAuthorizationDecision.allow();
        }
        return KappaDocumentServerAuthorizationDecision.deny(mapReason(decision.reason()));
    }

    private static DocumentSecurityPolicyDecision evaluateGovernance(
            final KappaDocumentServerAuthorizationRequest request,
            final DocumentSecuritySubjectContext subject,
            final DocumentSecurityObjectLabel object) {
        final DocumentSecurityPolicyDecision readDecision = DocumentSecurityPolicyEvaluator.evaluateRead(
                subject,
                object,
                request.policy().bellLaPadulaPolicy(),
                request.policy().bibaPolicy());
        if (!readDecision.allowed()) {
            return readDecision;
        }
        return DocumentSecurityPolicyEvaluator.evaluateWrite(
                subject,
                object,
                request.policy().sourceClassificationRank(),
                request.policy().bellLaPadulaPolicy(),
                request.policy().bibaPolicy());
    }

    private static DocumentSecurityPolicyDecision evaluateIndexFromSource(
            final KappaDocumentServerAuthorizationRequest request,
            final DocumentSecuritySubjectContext subject,
            final DocumentSecurityObjectLabel object) {
        final DocumentSecurityPolicyDecision readDecision = DocumentSecurityPolicyEvaluator.evaluateRead(
                subject,
                object,
                request.policy().bellLaPadulaPolicy(),
                request.policy().bibaPolicy());
        if (!readDecision.allowed() || !request.policy().indexFromSourceMutationCheckRequired()) {
            return readDecision;
        }
        return DocumentSecurityPolicyEvaluator.evaluateWrite(
                subject,
                object,
                request.policy().sourceClassificationRank(),
                request.policy().bellLaPadulaPolicy(),
                request.policy().bibaPolicy());
    }

    private static DocumentSecuritySubjectContext subjectContext(
            final KappaDocumentServerAuthorizationRequest request) {
        final KappaDocumentServerSecurityContext context = request.authorityEvidence().securityContext();
        return new DocumentSecuritySubjectContext(
                DocumentSecurityLevel.resolved(context.activeClearanceLabel(), context.activeClearanceRank()),
                new DocumentSecurityCompartmentSet(context.activeCompartments()),
                DocumentSecurityLevel.resolved(context.integrityLabel(), context.integrityRank()),
                request.trustedWriteContext(),
                request.trustedIngestContext(),
                request.ingestTrustProfiles());
    }

    private static DocumentSecurityObjectLabel objectLabel(final SecurityDomainLabel label) {
        Objects.requireNonNull(label, "label");
        return new DocumentSecurityObjectLabel(
                DocumentSecurityLevel.resolved(label.classificationLevel().name(), label.classificationLevel().code()),
                new DocumentSecurityCompartmentSet(label.compartments().values()),
                DocumentSecurityLevel.resolved(label.integrityLevel().name(), label.integrityLevel().code()));
    }

    private static KappaDocumentServerAuthorizationReason mapReason(
            final DocumentSecurityPolicyReason reason) {
        return switch (reason) {
            case ALLOWED -> KappaDocumentServerAuthorizationReason.ALLOWED;
            case MALFORMED_CONTEXT -> KappaDocumentServerAuthorizationReason.UNSUPPORTED_POLICY;
            case BELL_LAPADULA_READ_DENIED -> KappaDocumentServerAuthorizationReason.BELL_LAPADULA_READ_DENIED;
            case BELL_LAPADULA_COMPARTMENT_DENIED ->
                    KappaDocumentServerAuthorizationReason.BELL_LAPADULA_COMPARTMENT_DENIED;
            case BELL_LAPADULA_WRITE_DENIED -> KappaDocumentServerAuthorizationReason.BELL_LAPADULA_WRITE_DENIED;
            case BIBA_READ_DENIED -> KappaDocumentServerAuthorizationReason.BIBA_READ_DENIED;
            case BIBA_WRITE_DENIED -> KappaDocumentServerAuthorizationReason.BIBA_WRITE_DENIED;
        };
    }
}

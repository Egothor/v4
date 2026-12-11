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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable K11d authorization request for one document-server operation.
 *
 * @param operationKind closed document-server operation kind
 * @param authorityEvidence accepted or rejected access evidence
 * @param target durable stored-label target evidence
 * @param policy selected internal policy semantics
 * @param trustedWriteContext whether the accepted operation context is trusted for selected writes
 * @param trustedIngestContext whether the accepted operation context is trusted for selected ingest writes
 * @param ingestTrustProfiles accepted ingest trust profile references for the operation context
 */
record KappaDocumentServerAuthorizationRequest(
        KappaDocumentServerOperationKind operationKind,
        KappaDocumentServerAuthorityEvidence authorityEvidence,
        KappaDocumentServerAuthorizationTarget target,
        KappaDocumentServerAuthorizationPolicy policy,
        boolean trustedWriteContext,
        boolean trustedIngestContext,
        List<String> ingestTrustProfiles) {

    KappaDocumentServerAuthorizationRequest {
        operationKind = Objects.requireNonNull(operationKind, "operationKind");
        authorityEvidence = Objects.requireNonNull(authorityEvidence, "authorityEvidence");
        target = Objects.requireNonNull(target, "target");
        policy = Objects.requireNonNull(policy, "policy");
        ingestTrustProfiles = sortedTokens(ingestTrustProfiles, "ingestTrustProfiles");
    }

    static KappaDocumentServerAuthorizationRequest of(
            final KappaDocumentServerOperationKind operationKind,
            final KappaDocumentServerSecurityContext securityContext,
            final KappaDocumentServerAuthorizationTarget target,
            final KappaDocumentServerAuthorizationPolicy policy,
            final boolean trustedWriteContext,
            final boolean trustedIngestContext,
            final List<String> ingestTrustProfiles) {
        return new KappaDocumentServerAuthorizationRequest(
                operationKind,
                KappaDocumentServerAuthorityEvidence.accepted(securityContext),
                target,
                policy,
                trustedWriteContext,
                trustedIngestContext,
                ingestTrustProfiles);
    }

    private static List<String> sortedTokens(final List<String> values, final String name) {
        final ArrayList<String> copy = new ArrayList<>(Objects.requireNonNull(values, name));
        for (int index = 0; index < copy.size(); index++) {
            copy.set(index, KappaDocumentServerSecurityContext.requireToken(copy.get(index), name, 128));
        }
        copy.sort(String::compareTo);
        return List.copyOf(copy);
    }
}

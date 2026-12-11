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

import java.time.Instant;
import java.util.Objects;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Non-persistent execution context for one internal T11 document mutation request.
 *
 * @param session authenticated subject session
 * @param identitySnapshot identity repository snapshot for T7
 * @param authenticationContext accepted-authentication context for T7
 * @param conflictContext non-persistent Chinese Wall context for T7
 * @param requestedAt deterministic request timestamp
 * @param requestId safe bounded audit/request correlation id
 * @param correlationId safe bounded audit correlation id
 * @param trustContext optional mutation trust context
 * @param physicalExecutionPermit optional live browser proof for protected physical execution
 */
public record DocumentMutationContext(
        SubjectSession session,
        IdentityRepositorySnapshot identitySnapshot,
        AuthorizationAuthenticationContext authenticationContext,
        ConflictContext conflictContext,
        Instant requestedAt,
        String requestId,
        String correlationId,
        DocumentMutationTrustContext trustContext,
        SearchConflictAuthority.PhysicalExecutionPermit physicalExecutionPermit) {

    /**
     * Creates an internal mutation context without a browser physical-execution proof.
     *
     * @param session authenticated subject
     * @param identitySnapshot identity repository snapshot
     * @param authenticationContext accepted-authentication evidence
     * @param conflictContext non-persistent conflict state
     * @param requestedAt deterministic request time
     * @param requestId safe request correlation identifier
     * @param correlationId safe audit correlation identifier
     * @param trustContext optional trusted ingestion evidence
     */
    public DocumentMutationContext(
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext,
            final Instant requestedAt,
            final String requestId,
            final String correlationId,
            final DocumentMutationTrustContext trustContext) {
        this(session, identitySnapshot, authenticationContext, conflictContext, requestedAt, requestId,
                correlationId, trustContext, null);
    }

    /**
     * Creates a validated mutation context.
     *
     * <p>Request and correlation identifiers are caller supplied, bounded, and required. T11 does
     * not substitute fixed defaults because durable audit evidence must distinguish independent
     * mutations. Optional authentication, conflict, and trust context values are normalized to
     * conservative defaults.</p>
     *
     * @throws NullPointerException if {@code session}, {@code identitySnapshot},
     *         {@code requestedAt}, {@code requestId}, or {@code correlationId} is {@code null}
     * @throws IllegalArgumentException if {@code requestId} or {@code correlationId} is blank or too
     *         long for mutation audit payloads
     */
    public DocumentMutationContext {
        session = Objects.requireNonNull(session, "session");
        identitySnapshot = Objects.requireNonNull(identitySnapshot, "identitySnapshot");
        authenticationContext = authenticationContext == null
                ? AuthorizationAuthenticationContext.unknown()
                : authenticationContext;
        conflictContext = conflictContext == null ? ConflictContext.empty() : conflictContext;
        requestedAt = Objects.requireNonNull(requestedAt, "requestedAt");
        requestId = DocumentMutationDocumentKey.requireText(requestId, "requestId", 128);
        correlationId = DocumentMutationDocumentKey.requireText(correlationId, "correlationId", 128);
        trustContext = trustContext == null ? DocumentMutationTrustContext.ordinary() : trustContext;
    }
}

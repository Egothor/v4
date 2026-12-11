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

package org.egothor.server.internal.authorization;

import java.time.Instant;
import java.util.Objects;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Immutable T7 authorization request for one authenticated session and one cataloged index.
 *
 * @param session authenticated T6 subject session
 * @param identitySnapshot identity repository snapshot used for principal validation
 * @param index catalog index record
 * @param operation requested index operation
 * @param requestedAt deterministic request time
 * @param authenticationContext optional normalized authentication metadata
 * @param sourceClassificationRank source classification rank for BLP write rules, or {@code null}
 * @param sourceIntegrityRank source integrity rank for Biba source-aware decisions, or {@code null}
 * @param trustedWriteContext whether the operation has trusted write context
 * @param trustedIngestContext whether the operation has trusted ingest context
 * @param ingestTrustProfile ingest trust profile identifier, or {@code null}
 * @param conflictContext non-persistent active conflict context
 * @param requestId optional redacted request correlation identifier
 */
public record AuthorizationRequest(
        SubjectSession session,
        IdentityRepositorySnapshot identitySnapshot,
        CatalogIndexRecord index,
        IndexOperation operation,
        Instant requestedAt,
        AuthorizationAuthenticationContext authenticationContext,
        Integer sourceClassificationRank,
        Integer sourceIntegrityRank,
        boolean trustedWriteContext,
        boolean trustedIngestContext,
        String ingestTrustProfile,
        ConflictContext conflictContext,
        String requestId) {

    /**
     * Creates a validated authorization request.
     */
    public AuthorizationRequest {
        session = Objects.requireNonNull(session, "session");
        identitySnapshot = Objects.requireNonNull(identitySnapshot, "identitySnapshot");
        index = Objects.requireNonNull(index, "index");
        operation = Objects.requireNonNull(operation, "operation");
        requestedAt = AuthorizationValidation.validateInstant(requestedAt, "requestedAt");
        authenticationContext = authenticationContext == null
                ? AuthorizationAuthenticationContext.unknown()
                : authenticationContext;
        if (sourceClassificationRank != null) {
            AuthorizationValidation.validateNonNegativeInt(sourceClassificationRank, "sourceClassificationRank");
        }
        if (sourceIntegrityRank != null) {
            AuthorizationValidation.validateNonNegativeInt(sourceIntegrityRank, "sourceIntegrityRank");
        }
        ingestTrustProfile = AuthorizationValidation.validateOptionalReference(
                ingestTrustProfile,
                "ingestTrustProfile");
        conflictContext = conflictContext == null ? ConflictContext.empty() : conflictContext;
        requestId = AuthorizationValidation.validateRequestId(requestId);
    }
}

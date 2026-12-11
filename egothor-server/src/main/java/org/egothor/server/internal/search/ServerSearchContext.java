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

package org.egothor.server.internal.search;

import java.time.Instant;
import java.util.Objects;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Non-persistent execution context for one internal T12 search request.
 *
 * @param session authenticated subject session
 * @param identitySnapshot identity repository snapshot for T7
 * @param authenticationContext accepted-authentication context for T7
 * @param conflictContext non-persistent Chinese Wall context for T7
 * @param requestedAt deterministic request timestamp
 * @param browserBinding trusted live browser binding, or null for a non-browser caller
 */
public record ServerSearchContext(
        SubjectSession session,
        IdentityRepositorySnapshot identitySnapshot,
        AuthorizationAuthenticationContext authenticationContext,
        ConflictContext conflictContext,
        Instant requestedAt,
        SearchBrowserBinding browserBinding) {

    /**
     * Creates a context without a trusted browser binding for existing internal callers.
     *
     * @param session authenticated subject session
     * @param identitySnapshot identity repository snapshot
     * @param authenticationContext normalized trusted authentication evidence
     * @param conflictContext active conflict assignments
     * @param requestedAt deterministic request time
     */
    public ServerSearchContext(
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot,
            final AuthorizationAuthenticationContext authenticationContext,
            final ConflictContext conflictContext,
            final Instant requestedAt) {
        this(session, identitySnapshot, authenticationContext, conflictContext, requestedAt, null);
    }

    /**
     * Creates a validated search context.
     */
    public ServerSearchContext {
        session = Objects.requireNonNull(session, "session");
        identitySnapshot = Objects.requireNonNull(identitySnapshot, "identitySnapshot");
        authenticationContext = authenticationContext == null
                ? AuthorizationAuthenticationContext.unknown()
                : authenticationContext;
        conflictContext = conflictContext == null ? ConflictContext.empty() : conflictContext;
        requestedAt = ServerSearchValidation.requireInstant(requestedAt);
        if (browserBinding != null && !session.subjectId().equals(browserBinding.subjectId())) {
            throw new IllegalArgumentException("Browser binding subject does not match the search session.");
        }
    }
}

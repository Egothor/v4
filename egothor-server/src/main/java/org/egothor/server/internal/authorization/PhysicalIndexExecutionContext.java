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

import java.util.Objects;

/**
 * Transport-verified evidence for one physical index security-administration operation.
 *
 * <p>The conflict permit is issued only by the server's shared reservation authority. The other
 * fields are rechecked with T7 against the latest catalog record inside the index and catalog
 * locks. The record owns no index resource and must not be persisted or logged.</p>
 *
 * @param authenticationContext trusted authentication-method evidence
 * @param conflictContext current browser assignment snapshot
 * @param permit unforgeable proof for a transport-admitted physical target, or null only for an
 *               explicitly unbound internal context
 * @param requestId safe audit correlation identifier
 */
public record PhysicalIndexExecutionContext(
        AuthorizationAuthenticationContext authenticationContext,
        ConflictContext conflictContext,
        SearchConflictAuthority.PhysicalExecutionPermit permit,
        String requestId) {

    /** Creates validated detached execution evidence. */
    public PhysicalIndexExecutionContext {
        authenticationContext = Objects.requireNonNull(authenticationContext, "authenticationContext");
        conflictContext = Objects.requireNonNull(conflictContext, "conflictContext");
        requestId = Objects.requireNonNull(requestId, "requestId");
    }

    /**
     * Creates conservative evidence for an internal, non-browser caller.
     *
     * @return evidence that cannot authorize a protected physical target
     */
    public static PhysicalIndexExecutionContext unbound() {
        return new PhysicalIndexExecutionContext(AuthorizationAuthenticationContext.unknown(),
                ConflictContext.empty(), null, "internal-security-admin");
    }
}

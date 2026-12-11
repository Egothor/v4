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

package org.egothor.server.internal.http;

import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.AuthorizationAuthenticationContext;
import org.egothor.server.internal.authorization.ConflictContext;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.authorization.PhysicalIndexExecutionContext;

record HttpRequestIdentity(
        String requestId,
        String correlationId,
        SearchBrowserBinding browserBinding,
        AuthorizationAuthenticationContext authenticationContext,
        ConflictContext conflictContext,
        SearchConflictAuthority.PhysicalExecutionPermit physicalExecutionPermit) {

    HttpRequestIdentity(final String requestId, final String correlationId) {
        this(requestId, correlationId, null, AuthorizationAuthenticationContext.unknown(), ConflictContext.empty(), null);
    }

    HttpRequestIdentity {
        requestId = HttpTransportValidation.safeIdentifier(requestId, "requestId", 64);
        correlationId = HttpTransportValidation.safeIdentifier(correlationId, "correlationId", 128);
        authenticationContext = authenticationContext == null
                ? AuthorizationAuthenticationContext.unknown() : authenticationContext;
        conflictContext = conflictContext == null ? ConflictContext.empty() : conflictContext;
    }

    HttpRequestIdentity withAuthentication(
            final SearchBrowserBinding binding,
            final AuthorizationAuthenticationContext context) {
        return new HttpRequestIdentity(requestId, correlationId, binding, context, conflictContext,
                physicalExecutionPermit);
    }

    HttpRequestIdentity withPhysicalGrant(final PhysicalIndexConflictGate.Grant grant) {
        return new HttpRequestIdentity(requestId, correlationId, browserBinding, authenticationContext,
                grant.conflictContext(), grant.permit());
    }

    PhysicalIndexExecutionContext physicalSecurityExecution() {
        return new PhysicalIndexExecutionContext(authenticationContext, conflictContext,
                physicalExecutionPermit, requestId);
    }
}

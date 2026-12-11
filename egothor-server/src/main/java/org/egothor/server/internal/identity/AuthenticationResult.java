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

package org.egothor.server.internal.identity;

import java.util.Objects;

/**
 * Structured result of an authentication attempt.
 */
record AuthenticationResult(
        boolean authenticated,
        SubjectSession session,
        AuthenticationMethod method,
        String providerId,
        AuthenticationFailureReason failureReason,
        String diagnosticCode) {

    AuthenticationResult {
        if (authenticated) {
            Objects.requireNonNull(session, "session");
            method = Objects.requireNonNull(method, "method");
            providerId = IdentityValidation.validateMachineId(providerId, "providerId");
            if (failureReason != null) {
                throw new IdentityRepositoryFormatException("Authenticated result must not carry a failure reason.");
            }
        } else {
            failureReason = Objects.requireNonNull(failureReason, "failureReason");
            if (session != null) {
                throw new IdentityRepositoryFormatException("Failed result must not carry a subject session.");
            }
        }
        diagnosticCode = IdentityValidation.validateReference(diagnosticCode, "diagnosticCode");
    }

    static AuthenticationResult success(
            final SubjectSession session,
            final AuthenticationMethod method,
            final String providerId,
            final String diagnosticCode) {
        return new AuthenticationResult(true, session, method, providerId, null, diagnosticCode);
    }

    static AuthenticationResult failure(
            final AuthenticationMethod method,
            final String providerId,
            final AuthenticationFailureReason reason,
            final String diagnosticCode) {
        return new AuthenticationResult(false, null, method, providerId, reason, diagnosticCode);
    }

    @Override
    public String toString() {
        return "AuthenticationResult[authenticated=" + authenticated
                + ",method=" + method
                + ",providerId=" + providerId
                + ",failureReason=" + failureReason
                + ",diagnosticCode=" + diagnosticCode + "]";
    }
}

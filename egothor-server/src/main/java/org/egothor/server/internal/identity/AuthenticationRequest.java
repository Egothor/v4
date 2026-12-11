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

import java.util.List;
import java.util.Objects;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Internal authentication request with explicit ownership of sensitive input values.
 */
final class AuthenticationRequest implements AutoCloseable {

    private final AuthenticationMethod method;
    private final String providerId;
    private final String username;
    private final String trustedName;
    private final WipeableSecret primarySecret;
    private final WipeableSecret mfaSecret;
    private final ExternalIdentityEvidence externalEvidence;
    private final String requestedClearanceLabel;
    private final int requestedClearanceRank;
    private final List<String> requestedCompartments;

    private AuthenticationRequest(
            final AuthenticationMethod method,
            final String providerId,
            final String username,
            final String trustedName,
            final WipeableSecret primarySecret,
            final WipeableSecret mfaSecret,
            final ExternalIdentityEvidence externalEvidence,
            final String requestedClearanceLabel,
            final int requestedClearanceRank,
            final List<String> requestedCompartments) {
        this.method = Objects.requireNonNull(method, "method");
        this.providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        this.username = username == null ? null : IdentityValidation.validateLocalUsername(username);
        this.trustedName = trustedName == null ? null : IdentityValidation.validateReference(trustedName, "trustedName");
        this.primarySecret = primarySecret;
        this.mfaSecret = mfaSecret;
        this.externalEvidence = externalEvidence;
        this.requestedClearanceLabel = requestedClearanceLabel == null
                ? null
                : IdentityValidation.validateReference(requestedClearanceLabel, "requestedClearanceLabel");
        this.requestedClearanceRank = IdentityValidation.validateNonNegativeInt(
                requestedClearanceRank,
                "requestedClearanceRank");
        this.requestedCompartments = requestedCompartments == null
                ? List.of()
                : IdentityValidation.validateSortedReferenceSet(
                        requestedCompartments,
                        "requestedCompartments",
                        true);
    }

    static AuthenticationRequest apiKey(
            final String providerId,
            final WipeableSecret presentedApiKey,
            final String requestedClearanceLabel,
            final int requestedClearanceRank,
            final List<String> requestedCompartments) {
        return new AuthenticationRequest(
                AuthenticationMethod.API_KEY,
                providerId,
                null,
                null,
                Objects.requireNonNull(presentedApiKey, "presentedApiKey"),
                null,
                null,
                requestedClearanceLabel,
                requestedClearanceRank,
                requestedCompartments);
    }

    static AuthenticationRequest localPasswordMfa(
            final String providerId,
            final String username,
            final WipeableSecret password,
            final WipeableSecret mfaCode,
            final String requestedClearanceLabel,
            final int requestedClearanceRank,
            final List<String> requestedCompartments) {
        return new AuthenticationRequest(
                AuthenticationMethod.LOCAL_PASSWORD_MFA,
                providerId,
                username,
                null,
                Objects.requireNonNull(password, "password"),
                mfaCode,
                null,
                requestedClearanceLabel,
                requestedClearanceRank,
                requestedCompartments);
    }

    static AuthenticationRequest developmentTrustedName(final String providerId, final String trustedName) {
        return new AuthenticationRequest(
                AuthenticationMethod.DEVELOPMENT_TRUSTED_NAME,
                providerId,
                null,
                trustedName,
                null,
                null,
                null,
                null,
                0,
                List.of());
    }

    static AuthenticationRequest externalEvidence(
            final String providerId,
            final ExternalIdentityEvidence evidence,
            final String requestedClearanceLabel,
            final int requestedClearanceRank,
            final List<String> requestedCompartments) {
        return new AuthenticationRequest(
                AuthenticationMethod.EXTERNAL_EVIDENCE,
                providerId,
                null,
                null,
                null,
                null,
                Objects.requireNonNull(evidence, "evidence"),
                requestedClearanceLabel,
                requestedClearanceRank,
                requestedCompartments);
    }

    AuthenticationMethod method() {
        return method;
    }

    String providerId() {
        return providerId;
    }

    String username() {
        return username;
    }

    String trustedName() {
        return trustedName;
    }

    WipeableSecret primarySecret() {
        return primarySecret;
    }

    WipeableSecret mfaSecret() {
        return mfaSecret;
    }

    ExternalIdentityEvidence externalEvidence() {
        return externalEvidence;
    }

    String requestedClearanceLabel() {
        return requestedClearanceLabel;
    }

    int requestedClearanceRank() {
        return requestedClearanceRank;
    }

    List<String> requestedCompartments() {
        return requestedCompartments;
    }

    @Override
    public void close() {
        if (primarySecret != null) {
            primarySecret.close();
        }
        if (mfaSecret != null) {
            mfaSecret.close();
        }
    }

    @Override
    public String toString() {
        return "AuthenticationRequest[method=" + method
                + ",providerId=" + providerId
                + ",username=<redacted>"
                + ",trustedName=<redacted>"
                + ",hasPrimarySecret=" + (primarySecret != null)
                + ",hasMfaSecret=" + (mfaSecret != null)
                + ",hasExternalEvidence=" + (externalEvidence != null) + "]";
    }
}

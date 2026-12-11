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

/**
 * Optional normalized authentication metadata supplied to T7 by the caller.
 *
 * <p>T6 sessions always provide authentication method and provider id. Provider-kind, evidence
 * schema, MFA, assurance, and provider eligibility metadata are optional in this T7 request context;
 * when an index policy requires a missing value, authorization fails closed.</p>
 *
 * @param providerKindId provider kind identifier, or {@code null} when unavailable
 * @param evidenceSchemaId evidence schema identifier, or {@code null} when unavailable
 * @param assuranceRank normalized assurance rank
 * @param mfaSatisfied whether MFA was satisfied
 * @param developmentProvider whether the provider is development-only
 * @param productionEligibleProvider whether the provider is production eligible
 * @param publicProvider whether the provider is a public/social provider
 * @param servicePrincipal whether the session represents a service principal
 */
public record AuthorizationAuthenticationContext(
        String providerKindId,
        String evidenceSchemaId,
        int assuranceRank,
        boolean mfaSatisfied,
        boolean developmentProvider,
        boolean productionEligibleProvider,
        boolean publicProvider,
        boolean servicePrincipal) {

    /**
     * Creates validated optional authentication metadata for authorization.
     */
    public AuthorizationAuthenticationContext {
        providerKindId = AuthorizationValidation.validateOptionalReference(providerKindId, "providerKindId");
        evidenceSchemaId = AuthorizationValidation.validateOptionalReference(evidenceSchemaId, "evidenceSchemaId");
        assuranceRank = AuthorizationValidation.validateNonNegativeInt(assuranceRank, "assuranceRank");
    }

    /**
     * Returns a context with only unknown or false optional metadata.
     *
     * @return unknown authentication context
     */
    public static AuthorizationAuthenticationContext unknown() {
        return new AuthorizationAuthenticationContext(null, null, 0, false, false, false, false, false);
    }
}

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

import java.util.List;
import org.egothor.server.internal.identity.AuthenticationMethod;

/**
 * Per-index policy describing which authenticated sessions may be considered for authorization.
 *
 * @param allowedProviderIds allowed provider identifiers, or empty for unrestricted
 * @param allowedProviderKindIds allowed provider kind identifiers, or empty for unrestricted
 * @param allowedAuthenticationMethods allowed authentication methods, or empty for unrestricted
 * @param allowedEvidenceSchemaIds allowed normalized evidence schema identifiers, or empty for unrestricted
 * @param minimumAssuranceRank minimum acceptable assurance rank
 * @param requireMfa whether the session must indicate MFA satisfaction
 * @param allowDevelopmentProviders whether development-only providers are accepted
 * @param requireProductionEligibleProvider whether production-ineligible providers are rejected
 * @param rejectPublicProviders whether public/social providers are rejected
 * @param serviceOnly whether the session must represent a service principal
 */
public record AcceptedAuthenticationPolicy(
        List<String> allowedProviderIds,
        List<String> allowedProviderKindIds,
        List<AuthenticationMethod> allowedAuthenticationMethods,
        List<String> allowedEvidenceSchemaIds,
        int minimumAssuranceRank,
        boolean requireMfa,
        boolean allowDevelopmentProviders,
        boolean requireProductionEligibleProvider,
        boolean rejectPublicProviders,
        boolean serviceOnly) {

    /**
     * Creates a validated accepted-authentication policy.
     */
    public AcceptedAuthenticationPolicy {
        allowedProviderIds = AuthorizationValidation.validateSortedReferences(
                allowedProviderIds,
                "allowedProviderIds",
                true);
        allowedProviderKindIds = AuthorizationValidation.validateSortedReferences(
                allowedProviderKindIds,
                "allowedProviderKindIds",
                true);
        allowedAuthenticationMethods = AuthorizationValidation.validateSortedEnums(
                allowedAuthenticationMethods,
                "allowedAuthenticationMethods",
                true);
        allowedEvidenceSchemaIds = AuthorizationValidation.validateSortedReferences(
                allowedEvidenceSchemaIds,
                "allowedEvidenceSchemaIds",
                true);
        minimumAssuranceRank = AuthorizationValidation.validateNonNegativeInt(
                minimumAssuranceRank,
                "minimumAssuranceRank");
    }

    /**
     * Returns a policy that imposes no additional authentication constraints.
     *
     * @return unrestricted accepted-authentication policy
     */
    public static AcceptedAuthenticationPolicy unrestricted() {
        return new AcceptedAuthenticationPolicy(
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                0,
                false,
                false,
                false,
                false,
                false);
    }
}

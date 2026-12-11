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

/**
 * Durable T6 session assurance rule that can only reduce active session clearance.
 *
 * @param policyId stable policy id
 * @param enabled whether the rule is active
 * @param authenticationMethods authentication methods matched by the rule
 * @param providerIds provider ids matched by the rule, or empty for any provider
 * @param maxClearanceLabel maximum active clearance label allowed by this rule
 * @param maxClearanceRank maximum active clearance rank allowed by this rule
 * @param allowedCompartments maximum active compartments allowed by this rule, or empty for no extra cap
 */
public record SessionAssurancePolicyRecord(
        String policyId,
        boolean enabled,
        List<AuthenticationMethod> authenticationMethods,
        List<String> providerIds,
        String maxClearanceLabel,
        int maxClearanceRank,
        List<String> allowedCompartments) {

    /**
     * Creates a validated assurance policy record.
     */
    public SessionAssurancePolicyRecord {
        policyId = IdentityValidation.validateMachineId(policyId, "policyId");
        authenticationMethods = List.copyOf(Objects.requireNonNull(authenticationMethods, "authenticationMethods"));
        if (authenticationMethods.isEmpty()) {
            throw new IdentityRepositoryFormatException("Session assurance policy must match at least one method.");
        }
        providerIds = IdentityValidation.validateSortedReferenceSet(providerIds, "providerIds", true);
        maxClearanceLabel = IdentityValidation.validateReference(maxClearanceLabel, "maxClearanceLabel");
        maxClearanceRank = IdentityValidation.validateNonNegativeInt(maxClearanceRank, "maxClearanceRank");
        allowedCompartments = IdentityValidation.validateSortedReferenceSet(
                allowedCompartments,
                "allowedCompartments",
                true);
    }

    boolean matches(final AuthenticationMethod method, final String providerId) {
        return enabled
                && authenticationMethods.contains(method)
                && (providerIds.isEmpty() || providerIds.contains(providerId));
    }
}

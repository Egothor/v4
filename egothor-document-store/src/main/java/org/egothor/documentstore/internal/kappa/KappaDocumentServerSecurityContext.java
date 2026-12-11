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

package org.egothor.documentstore.internal.kappa;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Non-persistent verified security context consumed by internal K3 document-server operations.
 *
 * <p>The context is intentionally adapter-shaped. Existing backend authentication, session,
 * authorization, and policy code remains the authority for subjects, roles, groups, permissions,
 * clearances, compartments, integrity, assurance, and policy generation. K3 consumes this immutable
 * verified snapshot and does not create a second identity or permission administration repository.</p>
 *
 * @param subjectId verified subject identifier
 * @param securityDomainId verified security-domain or tenant identifier
 * @param permissions operation permissions supplied by the existing backend authority layer
 * @param roleIds verified role identifiers
 * @param groupIds verified group identifiers
 * @param activeClearanceLabel active clearance label
 * @param activeClearanceRank active clearance rank
 * @param activeCompartments sorted active compartments
 * @param integrityLabel active integrity label
 * @param integrityRank active integrity rank
 * @param authenticationMethod verified authentication method family
 * @param assuranceLevel verified authentication/session assurance label
 * @param policyFingerprint safe policy or configuration fingerprint
 * @param requestId safe bounded request id
 * @param correlationId safe bounded correlation id
 */
record KappaDocumentServerSecurityContext(
        String subjectId,
        String securityDomainId,
        Set<KappaDocumentPermission> permissions,
        List<String> roleIds,
        List<String> groupIds,
        String activeClearanceLabel,
        int activeClearanceRank,
        List<String> activeCompartments,
        String integrityLabel,
        int integrityRank,
        String authenticationMethod,
        String assuranceLevel,
        String policyFingerprint,
        String requestId,
        String correlationId) {

    KappaDocumentServerSecurityContext {
        subjectId = requireToken(subjectId, "subjectId", 128);
        securityDomainId = requireToken(securityDomainId, "securityDomainId", 128);
        permissions = Set.copyOf(Objects.requireNonNull(permissions, "permissions"));
        for (final KappaDocumentPermission permission : permissions) {
            Objects.requireNonNull(permission, "permissions entry");
        }
        roleIds = copyTokens(roleIds, "roleIds", 128);
        groupIds = copyTokens(groupIds, "groupIds", 128);
        activeClearanceLabel = requireToken(activeClearanceLabel, "activeClearanceLabel", 128);
        if (activeClearanceRank < 0) {
            throw new IllegalArgumentException("activeClearanceRank must be non-negative.");
        }
        activeCompartments = copyTokens(activeCompartments, "activeCompartments", 128);
        integrityLabel = requireToken(integrityLabel, "integrityLabel", 128);
        if (integrityRank < 0) {
            throw new IllegalArgumentException("integrityRank must be non-negative.");
        }
        authenticationMethod = requireToken(authenticationMethod, "authenticationMethod", 128);
        assuranceLevel = requireToken(assuranceLevel, "assuranceLevel", 128);
        policyFingerprint = requireToken(policyFingerprint, "policyFingerprint", KappaSha256Fingerprint.HEX_LENGTH + 16);
        requestId = requireToken(requestId, "requestId", 128);
        correlationId = requireToken(correlationId, "correlationId", 128);
    }

    boolean hasPermission(final KappaDocumentPermission permission) {
        return permissions.contains(Objects.requireNonNull(permission, "permission"));
    }

    @Override
    public String toString() {
        return "KappaDocumentServerSecurityContext[subjectId=" + subjectId
                + ",securityDomainId=" + securityDomainId
                + ",permissionCount=" + permissions.size()
                + ",roleCount=" + roleIds.size()
                + ",groupCount=" + groupIds.size()
                + ",activeClearanceLabel=" + activeClearanceLabel
                + ",activeCompartmentCount=" + activeCompartments.size()
                + ",integrityLabel=" + integrityLabel
                + ",authenticationMethod=" + authenticationMethod
                + ",assuranceLevel=" + assuranceLevel
                + ",requestId=" + requestId
                + ",correlationId=" + correlationId + "]";
    }

    private static List<String> copyTokens(final List<String> values, final String name, final int maxLength) {
        final List<String> copy = List.copyOf(Objects.requireNonNull(values, name));
        for (final String value : copy) {
            requireToken(value, name + " entry", maxLength);
        }
        return copy;
    }

    static String requireToken(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        final String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(name + " exceeds the supported length.");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            final char character = trimmed.charAt(index);
            if (Character.isISOControl(character)) {
                throw new IllegalArgumentException(name + " contains a control character.");
            }
        }
        return trimmed;
    }
}

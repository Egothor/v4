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

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable non-persistent authenticated subject session.
 *
 * @param sessionId non-persistent session identifier
 * @param subjectId authenticated local subject identifier
 * @param securityDomainId session security-domain identifier
 * @param authenticationMethod authentication method used to create the session
 * @param providerId authentication provider identifier
 * @param startedAt session start time
 * @param expiresAt optional session expiration time
 * @param activeClearanceLabel active clearance label
 * @param activeClearanceRank active clearance rank
 * @param activeCompartments sorted active compartments
 * @param integrityLabel integrity label
 * @param integrityRank integrity rank
 * @param roleIds sorted role identifiers resolved at session creation
 * @param groupIds sorted group identifiers resolved at session creation
 * @param identityPermissions identity and index permissions resolved from roles
 */
public record SubjectSession(
        String sessionId,
        String subjectId,
        String securityDomainId,
        AuthenticationMethod authenticationMethod,
        String providerId,
        Instant startedAt,
        Instant expiresAt,
        String activeClearanceLabel,
        int activeClearanceRank,
        List<String> activeCompartments,
        String integrityLabel,
        int integrityRank,
        List<String> roleIds,
        List<String> groupIds,
        Set<IdentityPermission> identityPermissions) {

    /**
     * Creates a validated non-persistent subject session.
     */
    public SubjectSession {
        sessionId = IdentityValidation.validateMachineId(sessionId, "sessionId");
        subjectId = IdentityValidation.validateSubjectId(subjectId);
        securityDomainId = IdentityValidation.validateMachineId(securityDomainId, "securityDomainId");
        authenticationMethod = Objects.requireNonNull(authenticationMethod, "authenticationMethod");
        providerId = IdentityValidation.validateMachineId(providerId, "providerId");
        startedAt = Objects.requireNonNull(startedAt, "startedAt");
        if (expiresAt != null && expiresAt.isBefore(startedAt)) {
            throw new IdentityRepositoryFormatException("Session expiration must not be before session start.");
        }
        activeClearanceLabel = IdentityValidation.validateReference(activeClearanceLabel, "activeClearanceLabel");
        activeClearanceRank = IdentityValidation.validateNonNegativeInt(activeClearanceRank, "activeClearanceRank");
        activeCompartments = IdentityValidation.validateSortedReferenceSet(
                activeCompartments,
                "activeCompartments",
                true);
        integrityLabel = IdentityValidation.validateReference(integrityLabel, "integrityLabel");
        integrityRank = IdentityValidation.validateNonNegativeInt(integrityRank, "integrityRank");
        roleIds = IdentityValidation.validateSortedMachineIdSet(roleIds, "roleIds", true);
        groupIds = IdentityValidation.validateSortedMachineIdSet(groupIds, "groupIds", true);
        identityPermissions = Set.copyOf(Objects.requireNonNull(identityPermissions, "identityPermissions"));
    }

    @Override
    public String toString() {
        return "SubjectSession[sessionId=" + sessionId
                + ",subjectId=" + subjectId
                + ",authenticationMethod=" + authenticationMethod
                + ",providerId=" + providerId
                + ",activeClearanceLabel=" + activeClearanceLabel
                + ",activeCompartmentCount=" + activeCompartments.size()
                + ",roleCount=" + roleIds.size()
                + ",groupCount=" + groupIds.size()
                + ",identityPermissionCount=" + identityPermissions.size() + "]";
    }
}

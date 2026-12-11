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

package org.egothor.server.internal.security;

import java.util.List;
import java.util.Objects;

/**
 * Safe local-subject summary for supported security-administration APIs.
 *
 * <p>The summary intentionally omits aliases, extension attributes, credential records, recovery
 * state, and external-evidence values. It is an internal transport/service DTO for administrator
 * inventory surfaces, not a stable identity-store record.</p>
 *
 * @param subjectId stable local subject identifier
 * @param enabled whether the subject is currently enabled
 * @param displayName bounded administrator-facing display name
 * @param securityDomainId local security-domain identifier
 * @param maxClearanceLabel maximum clearance label
 * @param maxClearanceRank maximum clearance rank
 * @param compartments sorted maximum compartments
 * @param integrityLabel integrity label
 * @param integrityRank integrity rank
 * @param roleIds assigned role identifiers
 * @param groupIds assigned group identifiers
 */
public record SecurityAdministrationSubjectSummary(
        String subjectId,
        boolean enabled,
        String displayName,
        String securityDomainId,
        String maxClearanceLabel,
        int maxClearanceRank,
        List<String> compartments,
        String integrityLabel,
        int integrityRank,
        List<String> roleIds,
        List<String> groupIds) {

    /**
     * Creates a safe subject summary.
     */
    public SecurityAdministrationSubjectSummary {
        subjectId = Objects.requireNonNull(subjectId, "subjectId");
        displayName = Objects.requireNonNull(displayName, "displayName");
        securityDomainId = Objects.requireNonNull(securityDomainId, "securityDomainId");
        maxClearanceLabel = Objects.requireNonNull(maxClearanceLabel, "maxClearanceLabel");
        compartments = List.copyOf(Objects.requireNonNull(compartments, "compartments"));
        integrityLabel = Objects.requireNonNull(integrityLabel, "integrityLabel");
        roleIds = List.copyOf(Objects.requireNonNull(roleIds, "roleIds"));
        groupIds = List.copyOf(Objects.requireNonNull(groupIds, "groupIds"));
    }
}

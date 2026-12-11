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
import java.util.Map;

/**
 * Local subject record. The canonical subject identifier is internal and immutable.
 *
 * @param subjectId stable local subject identifier
 * @param enabled whether the subject may authenticate or be authorized
 * @param displayName redacted human display name
 * @param description optional redacted description
 * @param securityDomainId local security-domain identifier
 * @param maxClearanceLabel maximum clearance label
 * @param maxClearanceRank maximum clearance rank
 * @param compartments sorted subject compartments
 * @param integrityLabel integrity label
 * @param integrityRank integrity rank
 * @param roleIds sorted assigned role identifiers
 * @param groupIds sorted assigned group identifiers
 * @param principalAliases sorted development or local aliases
 * @param contactValue optional bounded recovery contact value
 * @param extensionAttributes safe non-critical extension attributes
 */
public record IdentitySubjectRecord(
        String subjectId,
        boolean enabled,
        String displayName,
        String description,
        String securityDomainId,
        String maxClearanceLabel,
        int maxClearanceRank,
        List<String> compartments,
        String integrityLabel,
        int integrityRank,
        List<String> roleIds,
        List<String> groupIds,
        List<String> principalAliases,
        String contactValue,
        Map<String, String> extensionAttributes) {

    /**
     * Creates a subject record without a recovery contact value.
     *
     * @param subjectId stable local subject identifier
     * @param enabled whether the subject may authenticate or be authorized
     * @param displayName redacted human display name
     * @param description optional redacted description
     * @param securityDomainId local security-domain identifier
     * @param maxClearanceLabel maximum clearance label
     * @param maxClearanceRank maximum clearance rank
     * @param compartments sorted subject compartments
     * @param integrityLabel integrity label
     * @param integrityRank integrity rank
     * @param roleIds sorted assigned role identifiers
     * @param groupIds sorted assigned group identifiers
     * @param principalAliases sorted development or local aliases
     * @param extensionAttributes safe non-critical extension attributes
     */
    public IdentitySubjectRecord(
            final String subjectId,
            final boolean enabled,
            final String displayName,
            final String description,
            final String securityDomainId,
            final String maxClearanceLabel,
            final int maxClearanceRank,
            final List<String> compartments,
            final String integrityLabel,
            final int integrityRank,
            final List<String> roleIds,
            final List<String> groupIds,
            final List<String> principalAliases,
            final Map<String, String> extensionAttributes) {
        this(
                subjectId,
                enabled,
                displayName,
                description,
                securityDomainId,
                maxClearanceLabel,
                maxClearanceRank,
                compartments,
                integrityLabel,
                integrityRank,
                roleIds,
                groupIds,
                principalAliases,
                null,
                extensionAttributes);
    }

    /**
     * Creates a validated local subject record.
     */
    public IdentitySubjectRecord {
        subjectId = IdentityValidation.validateSubjectId(subjectId);
        displayName = IdentityValidation.validateDisplayName(displayName, "displayName");
        description = IdentityValidation.validateOptionalText(description, "description", 512);
        securityDomainId = IdentityValidation.validateMachineId(securityDomainId, "securityDomainId");
        maxClearanceLabel = IdentityValidation.validateReference(maxClearanceLabel, "maxClearanceLabel");
        maxClearanceRank = IdentityValidation.validateNonNegativeInt(maxClearanceRank, "maxClearanceRank");
        compartments = IdentityValidation.validateSortedReferenceSet(compartments, "compartments", true);
        integrityLabel = IdentityValidation.validateReference(integrityLabel, "integrityLabel");
        integrityRank = IdentityValidation.validateNonNegativeInt(integrityRank, "integrityRank");
        roleIds = IdentityValidation.validateSortedMachineIdSet(roleIds, "roleIds", true);
        groupIds = IdentityValidation.validateSortedMachineIdSet(groupIds, "groupIds", true);
        principalAliases = IdentityValidation.validateSortedAliasSet(principalAliases, "principalAliases");
        contactValue = IdentityValidation.validateOptionalContact(contactValue, "contactValue");
        extensionAttributes = IdentityValidation.validateExtensionAttributes(extensionAttributes);
    }

    IdentitySubjectRecord withEnabled(final boolean nextEnabled) {
        return new IdentitySubjectRecord(
                subjectId,
                nextEnabled,
                displayName,
                description,
                securityDomainId,
                maxClearanceLabel,
                maxClearanceRank,
                compartments,
                integrityLabel,
                integrityRank,
                roleIds,
                groupIds,
                principalAliases,
                contactValue,
                extensionAttributes);
    }

    IdentitySubjectRecord withRoleId(final String roleId) {
        return new IdentitySubjectRecord(
                subjectId,
                enabled,
                displayName,
                description,
                securityDomainId,
                maxClearanceLabel,
                maxClearanceRank,
                compartments,
                integrityLabel,
                integrityRank,
                IdentityValidation.addSortedMachineId(roleIds, roleId, "roleIds"),
                groupIds,
                principalAliases,
                contactValue,
                extensionAttributes);
    }

    IdentitySubjectRecord withGroupId(final String groupId) {
        return new IdentitySubjectRecord(
                subjectId,
                enabled,
                displayName,
                description,
                securityDomainId,
                maxClearanceLabel,
                maxClearanceRank,
                compartments,
                integrityLabel,
                integrityRank,
                roleIds,
                IdentityValidation.addSortedMachineId(groupIds, groupId, "groupIds"),
                principalAliases,
                contactValue,
                extensionAttributes);
    }

    IdentitySubjectRecord withContactValue(final String nextContactValue) {
        return new IdentitySubjectRecord(
                subjectId,
                enabled,
                displayName,
                description,
                securityDomainId,
                maxClearanceLabel,
                maxClearanceRank,
                compartments,
                integrityLabel,
                integrityRank,
                roleIds,
                groupIds,
                principalAliases,
                nextContactValue,
                extensionAttributes);
    }

    @Override
    public String toString() {
        return "IdentitySubjectRecord[subjectId=" + subjectId
                + ",enabled=" + enabled
                + ",displayName=<redacted>"
                + ",securityDomainId=" + securityDomainId
                + ",roleCount=" + roleIds.size()
                + ",groupCount=" + groupIds.size()
                + ",aliasCount=" + principalAliases.size()
                + ",extensionAttributeCount=" + extensionAttributes.size() + "]";
    }
}

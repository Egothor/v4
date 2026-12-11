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
 * Safe index ownership and security policy summary for administrator inventory routes.
 *
 * <p>The summary omits storage paths, kernel identifiers, index-local configuration payloads, raw
 * document metadata, key material, provider paths, and internal catalog records. Lists are copied at
 * construction time and are safe for transport serialization.</p>
 *
 * @param indexId stable index identifier
 * @param ownerSubjectId current owner subject identifier
 * @param state safe catalog lifecycle state
 * @param aclEntries safe ACL summaries
 * @param confidentiality confidentiality descriptor and policy summary
 * @param integrity integrity descriptor and policy summary
 * @param conflict conflict descriptor and policy summary
 * @param acceptedAuthentication accepted-authentication policy summary
 * @param confidentialityLevels confidentiality level registry summary
 * @param integrityLevels integrity level registry summary
 */
public record SecurityAdministrationIndexSecuritySummary(
        String indexId,
        String ownerSubjectId,
        String state,
        List<AclSummary> aclEntries,
        ConfidentialitySummary confidentiality,
        IntegritySummary integrity,
        ConflictSummary conflict,
        AcceptedAuthenticationSummary acceptedAuthentication,
        List<LevelSummary> confidentialityLevels,
        List<LevelSummary> integrityLevels) {

    /**
     * Creates a safe immutable index-security summary.
     */
    public SecurityAdministrationIndexSecuritySummary {
        indexId = Objects.requireNonNull(indexId, "indexId");
        ownerSubjectId = Objects.requireNonNull(ownerSubjectId, "ownerSubjectId");
        state = Objects.requireNonNull(state, "state");
        aclEntries = List.copyOf(Objects.requireNonNull(aclEntries, "aclEntries"));
        confidentiality = Objects.requireNonNull(confidentiality, "confidentiality");
        integrity = Objects.requireNonNull(integrity, "integrity");
        conflict = Objects.requireNonNull(conflict, "conflict");
        acceptedAuthentication = Objects.requireNonNull(acceptedAuthentication, "acceptedAuthentication");
        confidentialityLevels = List.copyOf(Objects.requireNonNull(confidentialityLevels, "confidentialityLevels"));
        integrityLevels = List.copyOf(Objects.requireNonNull(integrityLevels, "integrityLevels"));
    }

    /**
     * Safe ACL entry summary.
     *
     * @param principalKind principal kind
     * @param principalId safe principal identifier
     * @param permissions closed index ACL permission names
     * @param enabled whether the ACL entry is active
     */
    public record AclSummary(
            String principalKind,
            String principalId,
            List<String> permissions,
            boolean enabled) {

        /**
         * Creates a safe ACL summary.
         */
        public AclSummary {
            principalKind = Objects.requireNonNull(principalKind, "principalKind");
            principalId = Objects.requireNonNull(principalId, "principalId");
            permissions = List.copyOf(Objects.requireNonNull(permissions, "permissions"));
        }
    }

    /**
     * Safe authorization level summary.
     *
     * @param levelId level identifier
     * @param rank dominance rank
     * @param enabled whether the level is active
     */
    public record LevelSummary(String levelId, int rank, boolean enabled) {

        /**
         * Creates a safe level summary.
         */
        public LevelSummary {
            levelId = Objects.requireNonNull(levelId, "levelId");
        }
    }

    /**
     * Safe confidentiality descriptor and policy summary.
     *
     * @param classificationLevel catalog classification level
     * @param classificationRank catalog classification rank
     * @param compartments required compartments
     * @param policyEnabled whether Bell-LaPadula policy is active
     * @param readRule read rule name
     * @param writeRule write rule name
     * @param compartmentRule compartment rule name
     */
    public record ConfidentialitySummary(
            String classificationLevel,
            int classificationRank,
            List<String> compartments,
            boolean policyEnabled,
            String readRule,
            String writeRule,
            String compartmentRule) {

        /**
         * Creates a safe confidentiality summary.
         */
        public ConfidentialitySummary {
            classificationLevel = Objects.requireNonNull(classificationLevel, "classificationLevel");
            compartments = List.copyOf(Objects.requireNonNull(compartments, "compartments"));
            readRule = Objects.requireNonNull(readRule, "readRule");
            writeRule = Objects.requireNonNull(writeRule, "writeRule");
            compartmentRule = Objects.requireNonNull(compartmentRule, "compartmentRule");
        }
    }

    /**
     * Safe integrity descriptor and policy summary.
     *
     * @param integrityLevel catalog integrity level
     * @param integrityRank catalog integrity rank
     * @param trustedIngestRequired whether trusted ingest is required
     * @param allowedIngestProfiles safe ingest profile identifiers
     * @param policyEnabled whether Biba policy is active
     * @param readRule read rule name
     * @param writeRule write rule name
     */
    public record IntegritySummary(
            String integrityLevel,
            int integrityRank,
            boolean trustedIngestRequired,
            List<String> allowedIngestProfiles,
            boolean policyEnabled,
            String readRule,
            String writeRule) {

        /**
         * Creates a safe integrity summary.
         */
        public IntegritySummary {
            integrityLevel = Objects.requireNonNull(integrityLevel, "integrityLevel");
            allowedIngestProfiles = List.copyOf(Objects.requireNonNull(
                    allowedIngestProfiles,
                    "allowedIngestProfiles"));
            readRule = Objects.requireNonNull(readRule, "readRule");
            writeRule = Objects.requireNonNull(writeRule, "writeRule");
        }
    }

    /**
     * Safe Chinese Wall descriptor and policy summary.
     *
     * @param conflictClass conflict class
     * @param conflictGroup conflict group
     * @param policyEnabled whether conflict policy is active
     */
    public record ConflictSummary(String conflictClass, String conflictGroup, boolean policyEnabled) {

        /**
         * Creates a safe conflict summary.
         */
        public ConflictSummary {
            conflictClass = Objects.requireNonNull(conflictClass, "conflictClass");
            conflictGroup = Objects.requireNonNull(conflictGroup, "conflictGroup");
        }
    }

    /**
     * Safe accepted-authentication policy summary.
     *
     * @param allowedProviderIds safe provider identifiers
     * @param allowedProviderKindIds safe provider kind identifiers
     * @param allowedAuthenticationMethods closed authentication method names
     * @param allowedEvidenceSchemaIds safe evidence schema identifiers
     * @param minimumAssuranceRank minimum accepted assurance rank
     * @param requireMfa whether MFA is required
     * @param allowDevelopmentProviders whether development providers are accepted
     * @param requireProductionEligibleProvider whether production eligibility is required
     * @param rejectPublicProviders whether public providers are rejected
     * @param serviceOnly whether only service-principal sessions are accepted
     */
    public record AcceptedAuthenticationSummary(
            List<String> allowedProviderIds,
            List<String> allowedProviderKindIds,
            List<String> allowedAuthenticationMethods,
            List<String> allowedEvidenceSchemaIds,
            int minimumAssuranceRank,
            boolean requireMfa,
            boolean allowDevelopmentProviders,
            boolean requireProductionEligibleProvider,
            boolean rejectPublicProviders,
            boolean serviceOnly) {

        /**
         * Creates a safe accepted-authentication policy summary.
         */
        public AcceptedAuthenticationSummary {
            allowedProviderIds = List.copyOf(Objects.requireNonNull(allowedProviderIds, "allowedProviderIds"));
            allowedProviderKindIds = List.copyOf(Objects.requireNonNull(
                    allowedProviderKindIds,
                    "allowedProviderKindIds"));
            allowedAuthenticationMethods = List.copyOf(Objects.requireNonNull(
                    allowedAuthenticationMethods,
                    "allowedAuthenticationMethods"));
            allowedEvidenceSchemaIds = List.copyOf(Objects.requireNonNull(
                    allowedEvidenceSchemaIds,
                    "allowedEvidenceSchemaIds"));
        }
    }
}

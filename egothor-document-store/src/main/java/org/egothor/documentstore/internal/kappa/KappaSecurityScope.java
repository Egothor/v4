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

/**
 * Document-store security and policy equivalence scope for version-aware Kappa dedupe.
 *
 * @param domainId owning document-store domain
 * @param classificationLevel Bell-LaPadula confidentiality/classification level
 * @param classificationRank non-negative confidentiality rank
 * @param integrityLevel Biba integrity/trust level
 * @param integrityRank non-negative integrity rank
 * @param compartments deterministic compartment labels
 * @param conflictDomain conflict-of-interest domain
 * @param keyRealm key realm reference
 * @param retentionProfile retention profile reference
 * @param provenanceProfile provenance disclosure profile reference
 * @param cryptographicErasureBoundary cryptographic-erasure boundary reference
 * @param effectivePolicyFingerprint SHA-256 fingerprint of the effective policy context
 */
record KappaSecurityScope(
        DocumentStoreDomainId domainId,
        String classificationLevel,
        int classificationRank,
        String integrityLevel,
        int integrityRank,
        List<String> compartments,
        String conflictDomain,
        String keyRealm,
        String retentionProfile,
        String provenanceProfile,
        String cryptographicErasureBoundary,
        KappaSha256Fingerprint effectivePolicyFingerprint) {

    KappaSecurityScope {
        Objects.requireNonNull(domainId, "domainId");
        classificationLevel = KappaValidation.validateReference(classificationLevel, "classificationLevel");
        classificationRank = KappaValidation.validateNonNegativeInt(classificationRank, "classificationRank");
        integrityLevel = KappaValidation.validateReference(integrityLevel, "integrityLevel");
        integrityRank = KappaValidation.validateNonNegativeInt(integrityRank, "integrityRank");
        compartments = KappaValidation.validateSortedReferenceSet(compartments, "compartments", true);
        conflictDomain = KappaValidation.validateReference(conflictDomain, "conflictDomain");
        keyRealm = KappaValidation.validateReference(keyRealm, "keyRealm");
        retentionProfile = KappaValidation.validateReference(retentionProfile, "retentionProfile");
        provenanceProfile = KappaValidation.validateReference(provenanceProfile, "provenanceProfile");
        cryptographicErasureBoundary = KappaValidation.validateReference(
                cryptographicErasureBoundary,
                "cryptographicErasureBoundary");
        Objects.requireNonNull(effectivePolicyFingerprint, "effectivePolicyFingerprint");
    }
}

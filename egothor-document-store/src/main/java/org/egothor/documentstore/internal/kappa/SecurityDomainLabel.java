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

import java.util.Objects;

/**
 * Kappa-owned document-store security-domain label evidence.
 *
 * @param documentStoreDomainId owning document-store domain
 * @param securityDomainId document-store security-domain reference
 * @param classificationLevel confidentiality/classification level
 * @param compartments compartment set
 * @param integrityLevel integrity/trust level
 * @param conflictDomain conflict-of-interest domain
 * @param keyRealm key realm and erasure boundary
 * @param handlingCaveats handling caveats or releasability constraints
 * @param securityProfileId security profile reference
 * @param retentionHistoryProfileId retention/history profile reference
 * @param authorityProfileId authority profile reference
 * @param policyVersion non-negative policy version
 * @param effectivePolicyFingerprint effective policy fingerprint
 */
record SecurityDomainLabel(
        DocumentStoreDomainId documentStoreDomainId,
        String securityDomainId,
        ClassificationLevel classificationLevel,
        CompartmentSet compartments,
        IntegrityLevel integrityLevel,
        ConflictDomain conflictDomain,
        KeyRealmReference keyRealm,
        CompartmentSet handlingCaveats,
        String securityProfileId,
        String retentionHistoryProfileId,
        String authorityProfileId,
        long policyVersion,
        KappaSha256Fingerprint effectivePolicyFingerprint) {

    SecurityDomainLabel {
        documentStoreDomainId = Objects.requireNonNull(documentStoreDomainId, "documentStoreDomainId");
        securityDomainId = KappaValidation.validateReference(securityDomainId, "securityDomainId");
        classificationLevel = Objects.requireNonNull(classificationLevel, "classificationLevel");
        compartments = Objects.requireNonNull(compartments, "compartments");
        integrityLevel = Objects.requireNonNull(integrityLevel, "integrityLevel");
        conflictDomain = Objects.requireNonNull(conflictDomain, "conflictDomain");
        keyRealm = Objects.requireNonNull(keyRealm, "keyRealm");
        handlingCaveats = Objects.requireNonNull(handlingCaveats, "handlingCaveats");
        securityProfileId = KappaValidation.validateReference(securityProfileId, "securityProfileId");
        retentionHistoryProfileId =
                KappaValidation.validateReference(retentionHistoryProfileId, "retentionHistoryProfileId");
        authorityProfileId = KappaValidation.validateReference(authorityProfileId, "authorityProfileId");
        policyVersion = KappaValidation.validateNonNegativeLong(policyVersion, "policyVersion");
        effectivePolicyFingerprint = Objects.requireNonNull(effectivePolicyFingerprint, "effectivePolicyFingerprint");
    }
}

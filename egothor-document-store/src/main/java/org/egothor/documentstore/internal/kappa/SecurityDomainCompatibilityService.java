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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Package-internal K8 compatibility, revalidation, and reclassification planner.
 *
 * <p>The service uses only Kappa-owned document-store label, source, projection, snippet/cache, and
 * source-indexing marker evidence. It does not inspect server backend state, target-index state,
 * kernel state, raw payload bytes, filesystem paths, or physical locators.</p>
 */
final class SecurityDomainCompatibilityService {

    SecurityDomainCompatibility validate(
            final SecurityDomainPolicy policy,
            final SecurityDomainEvidence evidence) {
        Objects.requireNonNull(policy, "policy");
        if (!policy.profile().requiresRegulatedEvidence()) {
            return compatibility(
                    SecurityDomainCompatibilityStatus.ORDINARY_PROFILE_PASSTHROUGH,
                    List.of(SecurityDomainCompatibilityReason.ORDINARY_PROFILE_DISABLED),
                    List.of());
        }
        if (evidence == null) {
            return compatibility(
                    SecurityDomainCompatibilityStatus.FAIL_CLOSED,
                    List.of(SecurityDomainCompatibilityReason.MISSING_LABEL_EVIDENCE),
                    List.of(new SecurityDomainCompatibilityDiagnostic(
                            SecurityDomainCompatibilityDiagnosticCode.MISSING_EVIDENCE,
                            "missing-security-domain-evidence")));
        }
        final ArrayList<SecurityDomainCompatibilityReason> reasons = new ArrayList<>();
        final ArrayList<SecurityDomainCompatibilityDiagnostic> diagnostics = new ArrayList<>();
        validateRegulatedEvidence(policy, evidence, reasons, diagnostics);
        if (!reasons.isEmpty()) {
            return compatibility(SecurityDomainCompatibilityStatus.FAIL_CLOSED, reasons, diagnostics);
        }
        return compatibility(
                SecurityDomainCompatibilityStatus.COMPATIBLE,
                List.of(SecurityDomainCompatibilityReason.COMPATIBLE),
                List.of(new SecurityDomainCompatibilityDiagnostic(
                        SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                        "k8-compatible")));
    }

    ReclassificationPlan planReclassification(final ReclassificationRequest request) {
        Objects.requireNonNull(request, "request");
        final ArrayList<ReclassificationReason> reasons = new ArrayList<>();
        compareLabels(request.currentLabel(), request.targetLabel(), reasons);
        if (reasons.isEmpty()) {
            return reclassification(
                    ReclassificationStatus.ORDINARY_RECLASSIFICATION_ALLOWED,
                    List.of(ReclassificationReason.EQUAL_OR_STRICTER_LABEL),
                    null,
                    List.of());
        }
        addRetainedEvidenceReasons(request.retainedEvidence(), reasons);
        if (request.disposition() == ReclassificationDisposition.NONE) {
            return reclassification(
                    ReclassificationStatus.REJECTED_REQUIRES_GOVERNED_DECLASSIFICATION,
                    reasons,
                    null,
                    List.of(new SecurityDomainCompatibilityDiagnostic(
                            SecurityDomainCompatibilityDiagnosticCode.GOVERNED_DECLASSIFICATION_REQUIRED,
                            "governed-declassification-required")));
        }
        final CompartmentedRetentionHoldPlan holdPlan = holdPlanIfSelected(request);
        final ArrayList<ReclassificationReason> k9Reasons = new ArrayList<>(reasons);
        k9Reasons.add(ReclassificationReason.K9_STORAGE_PUBLICATION_REQUIRED);
        return reclassification(
                ReclassificationStatus.REQUIRES_K9_STORAGE_PUBLICATION,
                k9Reasons,
                holdPlan,
                List.of(new SecurityDomainCompatibilityDiagnostic(
                        SecurityDomainCompatibilityDiagnosticCode.REVALIDATION_REQUIRED,
                        "k9-storage-publication-required")));
    }

    SecurityDomainRevalidationPlan planRevalidation(
            final SecurityDomainPolicy policy,
            final SecurityDomainEvidence previous,
            final SecurityDomainEvidence latest) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(previous, "previous");
        Objects.requireNonNull(latest, "latest");
        if (!policy.profile().requiresRegulatedEvidence()) {
            return revalidation(SecurityDomainRevalidationStatus.CURRENT, List.of(), List.of());
        }
        final SecurityDomainCompatibility compatibility = validate(policy, latest);
        if (!compatibility.compatible()) {
            return revalidation(
                    SecurityDomainRevalidationStatus.FAIL_CLOSED,
                    compatibility.reasons(),
                    compatibility.diagnostics());
        }
        final ArrayList<SecurityDomainCompatibilityReason> reasons = new ArrayList<>();
        if (!Objects.equals(previous.label(), latest.label())) {
            reasons.add(SecurityDomainCompatibilityReason.REVALIDATION_REQUIRED);
        }
        addFingerprintChangeReasons(previous, latest, reasons);
        if (reasons.isEmpty()) {
            return revalidation(SecurityDomainRevalidationStatus.CURRENT, List.of(), List.of());
        }
        return revalidation(
                SecurityDomainRevalidationStatus.REVALIDATION_REQUIRED,
                reasons,
                List.of(new SecurityDomainCompatibilityDiagnostic(
                        SecurityDomainCompatibilityDiagnosticCode.REVALIDATION_REQUIRED,
                        "k8-revalidation-required")));
    }

    private static void validateRegulatedEvidence(
            final SecurityDomainPolicy policy,
            final SecurityDomainEvidence evidence,
            final ArrayList<SecurityDomainCompatibilityReason> reasons,
            final ArrayList<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        if (evidence.label() == null) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.MISSING_LABEL_EVIDENCE,
                    SecurityDomainCompatibilityDiagnosticCode.MISSING_EVIDENCE, "missing-label-evidence", policy);
            return;
        }
        if (evidence.policyFingerprintEvidence() == null) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.MISSING_POLICY_FINGERPRINT,
                    SecurityDomainCompatibilityDiagnosticCode.MISSING_EVIDENCE, "missing-policy-fingerprint", policy);
        } else if (!evidence.policyFingerprintEvidence().equals(policy.effectivePolicyFingerprint())
                || !evidence.label().effectivePolicyFingerprint().equals(policy.effectivePolicyFingerprint())) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.POLICY_FINGERPRINT_MISMATCH,
                    SecurityDomainCompatibilityDiagnosticCode.POLICY_MISMATCH, "policy-fingerprint-mismatch", policy);
        }
        validateFingerprintEvidence(
                policy,
                evidence.sourceContentFingerprintApplicability(),
                evidence.sourceContentFingerprint(),
                policy.sourceContentFingerprintNotApplicableAllowed(),
                SecurityDomainCompatibilityReason.SOURCE_CONTENT_FINGERPRINT_MISSING,
                "source-content-fingerprint-missing",
                reasons,
                diagnostics);
        validateFingerprintEvidence(
                policy,
                evidence.storedPayloadFingerprintApplicability(),
                evidence.storedPayloadFingerprint(),
                policy.storedPayloadFingerprintNotApplicableAllowed(),
                SecurityDomainCompatibilityReason.STORED_PAYLOAD_FINGERPRINT_MISSING,
                "stored-payload-fingerprint-missing",
                reasons,
                diagnostics);
        validateDerivedEvidence(
                policy,
                evidence.projectionEvidenceApplicability(),
                policy.projectionEvidenceNotApplicableAllowed(),
                SecurityDomainCompatibilityReason.PROJECTION_EVIDENCE_MISSING,
                "projection-evidence-missing",
                reasons,
                diagnostics);
        validateDerivedEvidence(
                policy,
                evidence.snippetCacheEvidenceApplicability(),
                policy.snippetCacheEvidenceNotApplicableAllowed(),
                SecurityDomainCompatibilityReason.SNIPPET_CACHE_EVIDENCE_MISSING,
                "snippet-cache-evidence-missing",
                reasons,
                diagnostics);
        validateDerivedEvidence(
                policy,
                evidence.sourceIndexingMarkerEvidenceApplicability(),
                policy.sourceIndexingMarkerEvidenceNotApplicableAllowed(),
                SecurityDomainCompatibilityReason.SOURCE_INDEXING_MARKER_EVIDENCE_MISSING,
                "source-indexing-marker-evidence-missing",
                reasons,
                diagnostics);
        if (evidence.projectionEvidenceApplicability() == SecurityDomainEvidenceApplicability.PRESENT) {
            validateProjectionEvidence(policy, evidence, reasons, diagnostics);
        }
        if (evidence.sourceIndexingMarkerEvidenceApplicability() == SecurityDomainEvidenceApplicability.PRESENT) {
            validateSourceIndexingReference(policy, evidence, reasons, diagnostics);
        }
    }

    private static void validateFingerprintEvidence(
            final SecurityDomainPolicy policy,
            final SecurityDomainEvidenceApplicability applicability,
            final KappaSha256Fingerprint fingerprint,
            final boolean notApplicableAllowed,
            final SecurityDomainCompatibilityReason missingReason,
            final String missingDetail,
            final ArrayList<SecurityDomainCompatibilityReason> reasons,
            final ArrayList<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        if (applicability == SecurityDomainEvidenceApplicability.PRESENT && fingerprint != null) {
            return;
        }
        if (applicability == SecurityDomainEvidenceApplicability.NOT_APPLICABLE && notApplicableAllowed) {
            return;
        }
        if (applicability == SecurityDomainEvidenceApplicability.NOT_APPLICABLE) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.DERIVED_EVIDENCE_APPLICABILITY_UNKNOWN,
                    SecurityDomainCompatibilityDiagnosticCode.APPLICABILITY_UNKNOWN,
                    "evidence-applicability-not-authorized", policy);
            return;
        }
        add(reasons, diagnostics, missingReason, SecurityDomainCompatibilityDiagnosticCode.MISSING_EVIDENCE,
                missingDetail, policy);
    }

    private static void validateDerivedEvidence(
            final SecurityDomainPolicy policy,
            final SecurityDomainEvidenceApplicability applicability,
            final boolean notApplicableAllowed,
            final SecurityDomainCompatibilityReason missingReason,
            final String missingDetail,
            final ArrayList<SecurityDomainCompatibilityReason> reasons,
            final ArrayList<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        if (applicability == SecurityDomainEvidenceApplicability.PRESENT) {
            return;
        }
        if (applicability == SecurityDomainEvidenceApplicability.NOT_APPLICABLE && notApplicableAllowed) {
            return;
        }
        if (applicability == SecurityDomainEvidenceApplicability.NOT_APPLICABLE) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.DERIVED_EVIDENCE_APPLICABILITY_UNKNOWN,
                    SecurityDomainCompatibilityDiagnosticCode.APPLICABILITY_UNKNOWN,
                    "derived-evidence-applicability-not-authorized", policy);
            return;
        }
        add(reasons, diagnostics, missingReason, SecurityDomainCompatibilityDiagnosticCode.MISSING_EVIDENCE,
                missingDetail, policy);
    }

    private static void validateProjectionEvidence(
            final SecurityDomainPolicy policy,
            final SecurityDomainEvidence evidence,
            final ArrayList<SecurityDomainCompatibilityReason> reasons,
            final ArrayList<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        if (evidence.projectionRecord() == null) {
            return;
        }
        final ProjectionCompatibilityEvidence projection = evidence.projectionRecord().descriptor().compatibility();
        if (!Objects.equals(projection.sourceContentFingerprint(), evidence.sourceContentFingerprint())) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.SOURCE_FINGERPRINT_MISMATCH,
                    SecurityDomainCompatibilityDiagnosticCode.FINGERPRINT_MISMATCH, "source-fingerprint-mismatch",
                    policy);
        }
        if (!Objects.equals(projection.versionPayloadFingerprint(), evidence.storedPayloadFingerprint())) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.STORED_PAYLOAD_FINGERPRINT_MISMATCH,
                    SecurityDomainCompatibilityDiagnosticCode.FINGERPRINT_MISMATCH, "payload-fingerprint-mismatch",
                    policy);
        }
        if (!projection.kappaProfileFingerprint().equals(policy.effectivePolicyFingerprint())) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.POLICY_FINGERPRINT_MISMATCH,
                    SecurityDomainCompatibilityDiagnosticCode.POLICY_MISMATCH,
                    "projection-policy-fingerprint-mismatch", policy);
        }
    }

    private static void validateSourceIndexingReference(
            final SecurityDomainPolicy policy,
            final SecurityDomainEvidence evidence,
            final ArrayList<SecurityDomainCompatibilityReason> reasons,
            final ArrayList<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        if (evidence.sourceIndexingReference() == null) {
            return;
        }
        final SourceIndexingReference reference = evidence.sourceIndexingReference();
        if (!reference.domainId().equals(evidence.label().documentStoreDomainId())) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.DOMAIN_MISMATCH,
                    SecurityDomainCompatibilityDiagnosticCode.DOMAIN_MISMATCH, "source-marker-domain-mismatch",
                    policy);
        }
        if (!Objects.equals(reference.kappaDomainPolicyFingerprint(), policy.effectivePolicyFingerprint())) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.SOURCE_MARKER_POLICY_MISMATCH,
                    SecurityDomainCompatibilityDiagnosticCode.POLICY_MISMATCH, "source-marker-policy-mismatch",
                    policy);
        }
        if (!Objects.equals(reference.sourceContentFingerprint(), evidence.sourceContentFingerprint())) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.SOURCE_FINGERPRINT_MISMATCH,
                    SecurityDomainCompatibilityDiagnosticCode.FINGERPRINT_MISMATCH,
                    "source-marker-source-fingerprint-mismatch", policy);
        }
        if (!Objects.equals(reference.storedPayloadFingerprint(), evidence.storedPayloadFingerprint())) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.STORED_PAYLOAD_FINGERPRINT_MISMATCH,
                    SecurityDomainCompatibilityDiagnosticCode.FINGERPRINT_MISMATCH,
                    "source-marker-payload-fingerprint-mismatch", policy);
        }
        if (reference.hasProjectionEvidence()) {
            validateSourceMarkerProjectionEvidence(policy, reference, reasons, diagnostics);
        }
    }

    private static void validateSourceMarkerProjectionEvidence(
            final SecurityDomainPolicy policy,
            final SourceIndexingReference reference,
            final ArrayList<SecurityDomainCompatibilityReason> reasons,
            final ArrayList<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        if (reference.projectionFingerprint() == null) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.PROJECTION_EVIDENCE_MISSING,
                    SecurityDomainCompatibilityDiagnosticCode.MISSING_EVIDENCE,
                    "source-marker-projection-fingerprint-missing", policy);
        }
        if (reference.projectionDescriptorFingerprint() == null) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.PROJECTION_EVIDENCE_MISSING,
                    SecurityDomainCompatibilityDiagnosticCode.MISSING_EVIDENCE,
                    "source-marker-projection-descriptor-fingerprint-missing", policy);
        }
        if (reference.projectionPolicyFingerprint() == null) {
            add(reasons, diagnostics, SecurityDomainCompatibilityReason.PROJECTION_EVIDENCE_MISSING,
                    SecurityDomainCompatibilityDiagnosticCode.MISSING_EVIDENCE,
                    "source-marker-projection-policy-fingerprint-missing", policy);
        }
    }

    private static void compareLabels(
            final SecurityDomainLabel current,
            final SecurityDomainLabel target,
            final ArrayList<ReclassificationReason> reasons) {
        if (!current.documentStoreDomainId().equals(target.documentStoreDomainId())
                || !current.securityDomainId().equals(target.securityDomainId())) {
            reasons.add(ReclassificationReason.INCOMPARABLE_SECURITY_DOMAIN);
        }
        if (!target.classificationLevel().isAtLeastAsStrictAs(current.classificationLevel())) {
            reasons.add(ReclassificationReason.WEAKER_CLASSIFICATION);
        }
        if (!target.integrityLevel().isAtLeastAsStrictAs(current.integrityLevel())) {
            reasons.add(ReclassificationReason.WEAKER_INTEGRITY);
        }
        compareSet(current.compartments(), target.compartments(), ReclassificationReason.BROADER_COMPARTMENTS,
                reasons);
        compareSet(current.handlingCaveats(), target.handlingCaveats(),
                ReclassificationReason.BROADER_HANDLING_CAVEATS, reasons);
        compareConflictDomain(current.conflictDomain(), target.conflictDomain(), reasons);
        if (!current.keyRealm().equals(target.keyRealm())) {
            reasons.add(ReclassificationReason.KEY_REALM_CHANGE);
        }
        if (!current.securityProfileId().equals(target.securityProfileId())
                || !current.retentionHistoryProfileId().equals(target.retentionHistoryProfileId())
                || !current.authorityProfileId().equals(target.authorityProfileId())
                || !current.effectivePolicyFingerprint().equals(target.effectivePolicyFingerprint())) {
            reasons.add(ReclassificationReason.POLICY_OR_PROFILE_CHANGE);
        }
    }

    private static void compareSet(
            final CompartmentSet current,
            final CompartmentSet target,
            final ReclassificationReason weakerReason,
            final ArrayList<ReclassificationReason> reasons) {
        if (target.equals(current) || target.isStrictSupersetOf(current)) {
            return;
        }
        if (target.isStrictSubsetOf(current)) {
            reasons.add(weakerReason);
        } else {
            reasons.add(ReclassificationReason.INCOMPARABLE_SECURITY_DOMAIN);
        }
    }

    private static void compareConflictDomain(
            final ConflictDomain current,
            final ConflictDomain target,
            final ArrayList<ReclassificationReason> reasons) {
        if (target.equals(current)) {
            return;
        }
        if (current.isNone() && !target.isNone()) {
            return;
        }
        if (!current.isNone() && target.isNone()) {
            reasons.add(ReclassificationReason.BROADER_CONFLICT_DOMAIN);
        } else {
            reasons.add(ReclassificationReason.INCOMPARABLE_SECURITY_DOMAIN);
        }
    }

    private static void addRetainedEvidenceReasons(
            final RetainedEvidence retainedEvidence,
            final ArrayList<ReclassificationReason> reasons) {
        if (retainedEvidence.historicalVersions()) {
            reasons.add(ReclassificationReason.RETAINED_HISTORY_REACHABLE);
        }
        if (retainedEvidence.projections()) {
            reasons.add(ReclassificationReason.RETAINED_PROJECTION_REACHABLE);
        }
        if (retainedEvidence.snippetOrCacheMaterial()) {
            reasons.add(ReclassificationReason.RETAINED_SNIPPET_OR_CACHE_REACHABLE);
        }
        if (retainedEvidence.sourceIndexingMarkers()) {
            reasons.add(ReclassificationReason.RETAINED_SOURCE_MARKER_REACHABLE);
        }
        if (retainedEvidence.dedupeRecords()) {
            reasons.add(ReclassificationReason.RETAINED_DEDUPE_REACHABLE);
        }
        if (retainedEvidence.provenanceRecords()) {
            reasons.add(ReclassificationReason.RETAINED_PROVENANCE_REACHABLE);
        }
    }

    private static CompartmentedRetentionHoldPlan holdPlanIfSelected(final ReclassificationRequest request) {
        if (request.disposition() != ReclassificationDisposition.COMPARTMENTED_RETENTION_HOLD) {
            return null;
        }
        return new CompartmentedRetentionHoldPlan(request.currentLabel(), request.retainedEvidence(), false);
    }

    private static void addFingerprintChangeReasons(
            final SecurityDomainEvidence previous,
            final SecurityDomainEvidence latest,
            final ArrayList<SecurityDomainCompatibilityReason> reasons) {
        if (!Objects.equals(previous.policyFingerprintEvidence(), latest.policyFingerprintEvidence())) {
            reasons.add(SecurityDomainCompatibilityReason.POLICY_FINGERPRINT_MISMATCH);
        }
        if (!Objects.equals(previous.sourceContentFingerprint(), latest.sourceContentFingerprint())) {
            reasons.add(SecurityDomainCompatibilityReason.SOURCE_FINGERPRINT_MISMATCH);
        }
        if (!Objects.equals(previous.storedPayloadFingerprint(), latest.storedPayloadFingerprint())) {
            reasons.add(SecurityDomainCompatibilityReason.STORED_PAYLOAD_FINGERPRINT_MISMATCH);
        }
        if (!Objects.equals(projectionFingerprint(previous), projectionFingerprint(latest))) {
            reasons.add(SecurityDomainCompatibilityReason.PROJECTION_FINGERPRINT_MISMATCH);
        }
        if (!Objects.equals(projectionDescriptorFingerprint(previous), projectionDescriptorFingerprint(latest))) {
            reasons.add(SecurityDomainCompatibilityReason.PROJECTION_DESCRIPTOR_FINGERPRINT_MISMATCH);
        }
        if (!Objects.equals(previous.snippetCacheFingerprint(), latest.snippetCacheFingerprint())) {
            reasons.add(SecurityDomainCompatibilityReason.REVALIDATION_REQUIRED);
        }
        if (!Objects.equals(previous.sourceIndexingReference(), latest.sourceIndexingReference())) {
            reasons.add(SecurityDomainCompatibilityReason.REVALIDATION_REQUIRED);
        }
    }

    private static KappaSha256Fingerprint projectionFingerprint(final SecurityDomainEvidence evidence) {
        if (evidence.sourceIndexingReference() == null) {
            return null;
        }
        return evidence.sourceIndexingReference().projectionFingerprint();
    }

    private static KappaSha256Fingerprint projectionDescriptorFingerprint(final SecurityDomainEvidence evidence) {
        if (evidence.sourceIndexingReference() == null) {
            return null;
        }
        return evidence.sourceIndexingReference().projectionDescriptorFingerprint();
    }

    private static void add(
            final ArrayList<SecurityDomainCompatibilityReason> reasons,
            final ArrayList<SecurityDomainCompatibilityDiagnostic> diagnostics,
            final SecurityDomainCompatibilityReason reason,
            final SecurityDomainCompatibilityDiagnosticCode diagnosticCode,
            final String detail,
            final SecurityDomainPolicy policy) {
        reasons.add(reason);
        if (diagnostics.size() < policy.maxDiagnostics()) {
            diagnostics.add(new SecurityDomainCompatibilityDiagnostic(diagnosticCode, detail));
        }
    }

    private static SecurityDomainCompatibility compatibility(
            final SecurityDomainCompatibilityStatus status,
            final List<SecurityDomainCompatibilityReason> reasons,
            final List<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        return new SecurityDomainCompatibility(status, reasons, diagnostics);
    }

    private static ReclassificationPlan reclassification(
            final ReclassificationStatus status,
            final List<ReclassificationReason> reasons,
            final CompartmentedRetentionHoldPlan holdPlan,
            final List<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        return new ReclassificationPlan(status, reasons, holdPlan, diagnostics);
    }

    private static SecurityDomainRevalidationPlan revalidation(
            final SecurityDomainRevalidationStatus status,
            final List<SecurityDomainCompatibilityReason> reasons,
            final List<SecurityDomainCompatibilityDiagnostic> diagnostics) {
        return new SecurityDomainRevalidationPlan(status, reasons, diagnostics);
    }
}

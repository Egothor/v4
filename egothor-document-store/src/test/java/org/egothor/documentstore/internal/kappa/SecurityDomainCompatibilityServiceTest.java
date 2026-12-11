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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the package-internal K8 security-domain compatibility slice.
 */
final class SecurityDomainCompatibilityServiceTest {

    private static final SecurityDomainCompatibilityService SERVICE = new SecurityDomainCompatibilityService();
    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-finance");
    private static final StoredItemId ITEM_ID = new StoredItemId("itm-contract");
    private static final StoredItemVersionId ITEM_VERSION_ID = new StoredItemVersionId("ivn-0001");
    private static final StoredFileEntryId FILE_ID = new StoredFileEntryId("fle-main");
    private static final StoredFileVersionId FILE_VERSION_ID = new StoredFileVersionId("fvn-main-0001");
    private static final KappaProjectionId PROJECTION_ID = new KappaProjectionId("prj-main-text");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT = fingerprint("k8-policy");
    private static final KappaSha256Fingerprint SOURCE_FINGERPRINT = fingerprint("source");
    private static final KappaSha256Fingerprint PAYLOAD_FINGERPRINT = fingerprint("payload");

    @Test
    void ordinaryProfileDoesNotRequireRegulatedEvidence() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(SecurityDomainPolicy.ordinary(), null);

        assertEquals(SecurityDomainCompatibilityStatus.ORDINARY_PROFILE_PASSTHROUGH, compatibility.status());
        assertTrue(compatibility.compatible());
        assertTrue(compatibility.diagnostics().isEmpty());
        assertFalse(compatibility.requiresRawPayloadRead());
    }

    @Test
    void regulatedProfileFailsClosedWhenSecurityDomainLabelEvidenceIsMissing() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulated(POLICY_FINGERPRINT),
                new SecurityDomainEvidence(
                        null,
                        POLICY_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        SOURCE_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        PAYLOAD_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.NOT_APPLICABLE,
                        null,
                        SecurityDomainEvidenceApplicability.NOT_APPLICABLE,
                        null,
                        SecurityDomainEvidenceApplicability.NOT_APPLICABLE,
                        null));

        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, compatibility.status());
        assertTrue(compatibility.reasons().contains(SecurityDomainCompatibilityReason.MISSING_LABEL_EVIDENCE));
    }

    @Test
    void regulatedProfileFailsClosedWhenPolicyFingerprintIsMissingOrMismatched() {
        final SecurityDomainPolicy policy = SecurityDomainPolicy.regulated(POLICY_FINGERPRINT);
        final SecurityDomainCompatibility missing = SERVICE.validate(policy, evidence(label(), null));
        final SecurityDomainCompatibility mismatched =
                SERVICE.validate(policy, evidence(label(), fingerprint("other-policy")));

        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, missing.status());
        assertTrue(missing.reasons().contains(SecurityDomainCompatibilityReason.MISSING_POLICY_FINGERPRINT));
        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, mismatched.status());
        assertTrue(mismatched.reasons().contains(SecurityDomainCompatibilityReason.POLICY_FINGERPRINT_MISMATCH));
    }

    @Test
    void regulatedProfileRejectsMissingSourceContentFingerprint() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulatedSourceOnly(POLICY_FINGERPRINT),
                sourceOnlyEvidence(
                        SecurityDomainEvidenceApplicability.MISSING,
                        null,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        PAYLOAD_FINGERPRINT));

        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, compatibility.status());
        assertTrue(compatibility.reasons()
                .contains(SecurityDomainCompatibilityReason.SOURCE_CONTENT_FINGERPRINT_MISSING));
    }

    @Test
    void regulatedProfileRejectsMissingStoredPayloadFingerprint() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulatedSourceOnly(POLICY_FINGERPRINT),
                sourceOnlyEvidence(
                        SecurityDomainEvidenceApplicability.PRESENT,
                        SOURCE_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.MISSING,
                        null));

        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, compatibility.status());
        assertTrue(compatibility.reasons()
                .contains(SecurityDomainCompatibilityReason.STORED_PAYLOAD_FINGERPRINT_MISSING));
    }

    @Test
    void regulatedProfileRejectsMissingProjectionEvidenceWhenRequired() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulated(POLICY_FINGERPRINT),
                new SecurityDomainEvidence(
                        label(),
                        POLICY_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        SOURCE_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        PAYLOAD_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.MISSING,
                        null,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        fingerprint("snippet-cache"),
                        SecurityDomainEvidenceApplicability.PRESENT,
                        sourceIndexingReference(SOURCE_FINGERPRINT, PAYLOAD_FINGERPRINT, POLICY_FINGERPRINT)));

        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, compatibility.status());
        assertTrue(compatibility.reasons().contains(SecurityDomainCompatibilityReason.PROJECTION_EVIDENCE_MISSING));
    }

    @Test
    void regulatedProfileRejectsMissingSnippetCacheEvidenceWhenRequired() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulated(POLICY_FINGERPRINT),
                new SecurityDomainEvidence(
                        label(),
                        POLICY_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        SOURCE_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        PAYLOAD_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        projectionRecord(SOURCE_FINGERPRINT, PAYLOAD_FINGERPRINT, POLICY_FINGERPRINT),
                        SecurityDomainEvidenceApplicability.MISSING,
                        null,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        sourceIndexingReference(SOURCE_FINGERPRINT, PAYLOAD_FINGERPRINT, POLICY_FINGERPRINT)));

        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, compatibility.status());
        assertTrue(compatibility.reasons()
                .contains(SecurityDomainCompatibilityReason.SNIPPET_CACHE_EVIDENCE_MISSING));
    }

    @Test
    void regulatedProfileRejectsMissingSourceIndexingMarkerEvidenceWhenRequired() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulated(POLICY_FINGERPRINT),
                new SecurityDomainEvidence(
                        label(),
                        POLICY_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        SOURCE_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        PAYLOAD_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        projectionRecord(SOURCE_FINGERPRINT, PAYLOAD_FINGERPRINT, POLICY_FINGERPRINT),
                        SecurityDomainEvidenceApplicability.PRESENT,
                        fingerprint("snippet-cache"),
                        SecurityDomainEvidenceApplicability.MISSING,
                        null));

        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, compatibility.status());
        assertTrue(compatibility.reasons()
                .contains(SecurityDomainCompatibilityReason.SOURCE_INDEXING_MARKER_EVIDENCE_MISSING));
    }

    @Test
    void regulatedProfileAcceptsExplicitNotApplicableDerivedEvidenceWhenPolicyPermitsIt() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulatedSourceOnly(POLICY_FINGERPRINT),
                sourceOnlyEvidence(
                        SecurityDomainEvidenceApplicability.PRESENT,
                        SOURCE_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        PAYLOAD_FINGERPRINT));

        assertEquals(SecurityDomainCompatibilityStatus.COMPATIBLE, compatibility.status());
        assertTrue(compatibility.compatible());
    }

    @Test
    void regulatedProfileRejectsNotApplicableDerivedEvidenceWhenPolicyDoesNotPermitIt() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulated(POLICY_FINGERPRINT),
                sourceOnlyEvidence(
                        SecurityDomainEvidenceApplicability.PRESENT,
                        SOURCE_FINGERPRINT,
                        SecurityDomainEvidenceApplicability.PRESENT,
                        PAYLOAD_FINGERPRINT));

        assertEquals(SecurityDomainCompatibilityStatus.FAIL_CLOSED, compatibility.status());
        assertTrue(compatibility.reasons()
                .contains(SecurityDomainCompatibilityReason.DERIVED_EVIDENCE_APPLICABILITY_UNKNOWN));
    }

    @Test
    void regulatedProfileAcceptsCompatibleEvidenceWithRequiredSourcePayloadAndDerivedMarkers() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulated(POLICY_FINGERPRINT),
                evidence(label(), POLICY_FINGERPRINT));

        assertEquals(SecurityDomainCompatibilityStatus.COMPATIBLE, compatibility.status());
        assertTrue(compatibility.compatible());
    }

    @Test
    void stricterClassificationUsesOrdinaryReclassificationPath() {
        final ReclassificationPlan plan = SERVICE.planReclassification(new ReclassificationRequest(
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                label(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                retainedHistoryAndProjectionEvidence(),
                ReclassificationDisposition.NONE));

        assertEquals(ReclassificationStatus.ORDINARY_RECLASSIFICATION_ALLOWED, plan.status());
        assertTrue(plan.allowsVisibleLineagePublication());
    }

    @Test
    void classificationDowngradeRequiresGovernedDispositionOrK9StoragePlan() {
        final ReclassificationRequest rejectedRequest = new ReclassificationRequest(
                label(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                retainedHistoryAndProjectionEvidence(),
                ReclassificationDisposition.NONE);
        final ReclassificationRequest holdRequest = new ReclassificationRequest(
                rejectedRequest.currentLabel(),
                rejectedRequest.targetLabel(),
                rejectedRequest.retainedEvidence(),
                ReclassificationDisposition.COMPARTMENTED_RETENTION_HOLD);

        final ReclassificationPlan rejected = SERVICE.planReclassification(rejectedRequest);
        final ReclassificationPlan hold = SERVICE.planReclassification(holdRequest);

        assertEquals(ReclassificationStatus.REJECTED_REQUIRES_GOVERNED_DECLASSIFICATION, rejected.status());
        assertTrue(rejected.reasons().contains(ReclassificationReason.WEAKER_CLASSIFICATION));
        assertEquals(ReclassificationStatus.REQUIRES_K9_STORAGE_PUBLICATION, hold.status());
        assertNotNull(hold.holdPlan());
    }

    @Test
    void stricterIntegrityUsesOrdinaryReclassificationPath() {
        final ReclassificationPlan plan = SERVICE.planReclassification(new ReclassificationRequest(
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.LOW, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                retainedHistoryAndProjectionEvidence(),
                ReclassificationDisposition.NONE));

        assertEquals(ReclassificationStatus.ORDINARY_RECLASSIFICATION_ALLOWED, plan.status());
    }

    @Test
    void integrityDowngradeRequiresGovernedDisposition() {
        final ReclassificationPlan rejected = SERVICE.planReclassification(new ReclassificationRequest(
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                retainedHistoryAndProjectionEvidence(),
                ReclassificationDisposition.NONE));

        assertEquals(ReclassificationStatus.REJECTED_REQUIRES_GOVERNED_DECLASSIFICATION, rejected.status());
        assertTrue(rejected.reasons().contains(ReclassificationReason.WEAKER_INTEGRITY));
    }

    @Test
    void broaderCompartmentReachabilityRequiresGovernedDisposition() {
        final ReclassificationPlan rejected = SERVICE.planReclassification(new ReclassificationRequest(
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance", "legal"),
                        "client-a", "realm-a", List.of()),
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                retainedHistoryAndProjectionEvidence(),
                ReclassificationDisposition.NONE));

        assertEquals(ReclassificationStatus.REJECTED_REQUIRES_GOVERNED_DECLASSIFICATION, rejected.status());
        assertTrue(rejected.reasons().contains(ReclassificationReason.BROADER_COMPARTMENTS));
    }

    @Test
    void broaderConflictDomainRequiresGovernedDisposition() {
        final ReclassificationPlan rejected = SERVICE.planReclassification(new ReclassificationRequest(
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), ConflictDomain.NONE,
                        "realm-a", List.of()),
                retainedHistoryAndProjectionEvidence(),
                ReclassificationDisposition.NONE));

        assertEquals(ReclassificationStatus.REJECTED_REQUIRES_GOVERNED_DECLASSIFICATION, rejected.status());
        assertTrue(rejected.reasons().contains(ReclassificationReason.BROADER_CONFLICT_DOMAIN));
    }

    @Test
    void keyRealmChangeRequiresGovernedStoragePlan() {
        final ReclassificationRequest request = new ReclassificationRequest(
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-b", List.of()),
                retainedHistoryAndProjectionEvidence(),
                ReclassificationDisposition.PURGE_OR_CRYPTOGRAPHIC_ERASURE);

        final ReclassificationPlan plan = SERVICE.planReclassification(request);

        assertEquals(ReclassificationStatus.REQUIRES_K9_STORAGE_PUBLICATION, plan.status());
        assertTrue(plan.reasons().contains(ReclassificationReason.KEY_REALM_CHANGE));
    }

    @Test
    void visibleWeakerLineageCannotRetainStrongerHistoricalVersions() {
        assertDowngradeWithEvidenceIsNotPublishable(new RetainedEvidence(true, false, false, false, false, false),
                ReclassificationReason.RETAINED_HISTORY_REACHABLE);
    }

    @Test
    void visibleWeakerLineageCannotRetainStrongerProjectionEvidence() {
        assertDowngradeWithEvidenceIsNotPublishable(new RetainedEvidence(false, true, false, false, false, false),
                ReclassificationReason.RETAINED_PROJECTION_REACHABLE);
    }

    @Test
    void visibleWeakerLineageCannotRetainStrongerSnippetCacheMaterial() {
        assertDowngradeWithEvidenceIsNotPublishable(new RetainedEvidence(false, false, true, false, false, false),
                ReclassificationReason.RETAINED_SNIPPET_OR_CACHE_REACHABLE);
    }

    @Test
    void visibleWeakerLineageCannotRetainStrongerSourceIndexingMarkers() {
        assertDowngradeWithEvidenceIsNotPublishable(new RetainedEvidence(false, false, false, true, false, false),
                ReclassificationReason.RETAINED_SOURCE_MARKER_REACHABLE);
    }

    @Test
    void compartmentedRetentionHoldPreservesOriginalBoundary() {
        final SecurityDomainLabel original = label(ClassificationLevel.SECRET, IntegrityLevel.HIGH,
                List.of("finance", "legal"), "client-a", "realm-a", List.of("no-public-release"));
        final ReclassificationPlan plan = SERVICE.planReclassification(new ReclassificationRequest(
                original,
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                retainedHistoryAndProjectionEvidence(),
                ReclassificationDisposition.COMPARTMENTED_RETENTION_HOLD));

        assertEquals(ReclassificationStatus.REQUIRES_K9_STORAGE_PUBLICATION, plan.status());
        assertNotNull(plan.holdPlan());
        assertEquals(original, plan.holdPlan().originalStrongerLabel());
        assertTrue(plan.holdPlan().preservesOriginalBoundary());
        assertFalse(plan.holdPlan().visibleLineageCanReachHeldEvidence());
        assertFalse(plan.allowsVisibleLineagePublication());
    }

    @Test
    void sourceIndexingMarkerCompatibilityIsTargetAgnosticAndKappaOwned() {
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                SecurityDomainPolicy.regulated(POLICY_FINGERPRINT),
                evidence(label(), POLICY_FINGERPRINT));

        assertEquals(SecurityDomainCompatibilityStatus.COMPATIBLE, compatibility.status());
        assertTrue(compatibility.compatible());
        assertFalse(compatibleEvidence().containsTargetIndexIdentity());
        assertFalse(compatibleEvidence().sourceIndexingReference().requiresRawPayloadRead());
    }

    @Test
    void revalidationPlansWhenPolicyProjectionPayloadOrSourceMarkerEvidenceChanges() {
        final SecurityDomainPolicy policy = SecurityDomainPolicy.regulated(POLICY_FINGERPRINT);
        final SecurityDomainEvidence previous = evidence(label(), POLICY_FINGERPRINT);
        final SecurityDomainEvidence changedPayload = new SecurityDomainEvidence(
                label(),
                POLICY_FINGERPRINT,
                SecurityDomainEvidenceApplicability.PRESENT,
                SOURCE_FINGERPRINT,
                SecurityDomainEvidenceApplicability.PRESENT,
                fingerprint("other-payload"),
                SecurityDomainEvidenceApplicability.PRESENT,
                projectionRecord(SOURCE_FINGERPRINT, fingerprint("other-payload"), POLICY_FINGERPRINT),
                SecurityDomainEvidenceApplicability.PRESENT,
                fingerprint("snippet-cache"),
                SecurityDomainEvidenceApplicability.PRESENT,
                sourceIndexingReference(SOURCE_FINGERPRINT, fingerprint("other-payload"), POLICY_FINGERPRINT));

        final SecurityDomainRevalidationPlan plan = SERVICE.planRevalidation(policy, previous, changedPayload);

        assertEquals(SecurityDomainRevalidationStatus.REVALIDATION_REQUIRED, plan.status());
        assertTrue(plan.reasons().contains(SecurityDomainCompatibilityReason.STORED_PAYLOAD_FINGERPRINT_MISMATCH));
    }

    @Test
    void diagnosticsAreClosedCodeBoundedAndRejectUnsafeDetails() {
        final SecurityDomainPolicy narrowPolicy = new SecurityDomainPolicy(
                SecurityDomainProfile.REGULATED,
                "security-regulated",
                "authority-regulated",
                1L,
                POLICY_FINGERPRINT,
                1,
                false,
                false,
                false,
                false,
                false);
        final SecurityDomainCompatibility compatibility = SERVICE.validate(
                narrowPolicy,
                evidence(label(), fingerprint("other-policy")));

        assertEquals(1, compatibility.diagnostics().size());
        assertSame(SecurityDomainCompatibilityDiagnosticCode.POLICY_MISMATCH,
                compatibility.diagnostics().getFirst().code());
        assertThrows(IllegalArgumentException.class, () -> new SecurityDomainCompatibilityDiagnostic(
                SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                "payload bytes " + "target-" + "index schema-id"));
        assertThrows(IllegalArgumentException.class, () -> new SecurityDomainCompatibilityDiagnostic(
                SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                "egothor-" + "server-backend endpoint"));
        assertThrows(IllegalArgumentException.class, () -> new SecurityDomainCompatibilityDiagnostic(
                SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                "barrelId/localDocId token=secret"));
        assertThrows(IllegalArgumentException.class, () -> new SecurityDomainCompatibilityDiagnostic(
                SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                "Exception: stack trace secret=value"));
    }

    private static void assertDowngradeWithEvidenceIsNotPublishable(
            final RetainedEvidence retainedEvidence,
            final ReclassificationReason expectedReason) {
        final ReclassificationPlan plan = SERVICE.planReclassification(new ReclassificationRequest(
                label(ClassificationLevel.SECRET, IntegrityLevel.HIGH, List.of("finance", "legal"), "client-a",
                        "realm-a", List.of("no-public-release")),
                label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                        "realm-a", List.of()),
                retainedEvidence,
                ReclassificationDisposition.COMPARTMENTED_RETENTION_HOLD));

        assertEquals(ReclassificationStatus.REQUIRES_K9_STORAGE_PUBLICATION, plan.status());
        assertTrue(plan.reasons().contains(expectedReason));
        assertFalse(plan.allowsVisibleLineagePublication());
    }

    private static SecurityDomainEvidence compatibleEvidence() {
        return evidence(label(), POLICY_FINGERPRINT);
    }

    private static SecurityDomainEvidence evidence(
            final SecurityDomainLabel label,
            final KappaSha256Fingerprint policyFingerprint) {
        return new SecurityDomainEvidence(
                label,
                policyFingerprint,
                SecurityDomainEvidenceApplicability.PRESENT,
                SOURCE_FINGERPRINT,
                SecurityDomainEvidenceApplicability.PRESENT,
                PAYLOAD_FINGERPRINT,
                SecurityDomainEvidenceApplicability.PRESENT,
                projectionRecord(SOURCE_FINGERPRINT, PAYLOAD_FINGERPRINT, POLICY_FINGERPRINT),
                SecurityDomainEvidenceApplicability.PRESENT,
                fingerprint("snippet-cache"),
                SecurityDomainEvidenceApplicability.PRESENT,
                sourceIndexingReference(SOURCE_FINGERPRINT, PAYLOAD_FINGERPRINT, POLICY_FINGERPRINT));
    }

    private static SecurityDomainEvidence sourceOnlyEvidence(
            final SecurityDomainEvidenceApplicability sourceApplicability,
            final KappaSha256Fingerprint sourceFingerprint,
            final SecurityDomainEvidenceApplicability payloadApplicability,
            final KappaSha256Fingerprint payloadFingerprint) {
        return new SecurityDomainEvidence(
                label(),
                POLICY_FINGERPRINT,
                sourceApplicability,
                sourceFingerprint,
                payloadApplicability,
                payloadFingerprint,
                SecurityDomainEvidenceApplicability.NOT_APPLICABLE,
                null,
                SecurityDomainEvidenceApplicability.NOT_APPLICABLE,
                null,
                SecurityDomainEvidenceApplicability.NOT_APPLICABLE,
                null);
    }

    private static SecurityDomainLabel label() {
        return label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance"), "client-a",
                "realm-a", List.of());
    }

    private static SecurityDomainLabel label(
            final ClassificationLevel classificationLevel,
            final IntegrityLevel integrityLevel,
            final List<String> compartments,
            final String conflictDomain,
            final String keyRealm,
            final List<String> handlingCaveats) {
        return new SecurityDomainLabel(
                DOMAIN_ID,
                "sdom-finance",
                classificationLevel,
                new CompartmentSet(compartments),
                integrityLevel,
                new ConflictDomain(conflictDomain),
                new KeyRealmReference(keyRealm, "erase-" + keyRealm),
                new CompartmentSet(handlingCaveats),
                "security-regulated",
                "retention-full-history",
                "authority-regulated",
                1L,
                POLICY_FINGERPRINT);
    }

    private static ProjectionRecord projectionRecord(
            final KappaSha256Fingerprint sourceFingerprint,
            final KappaSha256Fingerprint payloadFingerprint,
            final KappaSha256Fingerprint policyFingerprint) {
        final ProjectionCompatibilityEvidence compatibility = new ProjectionCompatibilityEvidence(
                sourceFingerprint,
                payloadFingerprint,
                fingerprint("extractor"),
                "extract-policy",
                fingerprint("projection-policy"),
                "limit-standard",
                policyFingerprint);
        final ProjectionDescriptor descriptor = new ProjectionDescriptor(
                PROJECTION_ID,
                ProjectionKind.EXTRACTED_TEXT,
                ProjectionStatus.SUCCEEDED,
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                FILE_ID,
                FILE_VERSION_ID,
                "baseline-extractor",
                "v1",
                compatibility,
                16L,
                1,
                0,
                false,
                false);
        return new ProjectionRecord(
                descriptor,
                List.of(new ProjectionField(
                        "body",
                        ProjectionFieldKind.TEXT,
                        DisclosureClassification.SAFE_DISPLAY,
                        "safe text")),
                List.of());
    }

    private static SourceIndexingReference sourceIndexingReference(
            final KappaSha256Fingerprint sourceFingerprint,
            final KappaSha256Fingerprint payloadFingerprint,
            final KappaSha256Fingerprint policyFingerprint) {
        return new SourceIndexingReference(
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                FILE_ID,
                FILE_VERSION_ID,
                sourceFingerprint,
                payloadFingerprint,
                PROJECTION_ID,
                fingerprint("projection"),
                fingerprint("projection-descriptor"),
                fingerprint("projection-policy"),
                policyFingerprint,
                "req-1",
                "corr-1");
    }

    private static RetainedEvidence retainedHistoryAndProjectionEvidence() {
        return new RetainedEvidence(true, true, true, true, true, true);
    }

    private static KappaSha256Fingerprint fingerprint(final String value) {
        return KappaSha256Fingerprint.digestUtf8(value);
    }

}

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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Unit tests for the internal K7 source indexing marker model.
 */
final class SourceIndexingMarkerModelTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-finance");
    private static final StoredItemId ITEM_ID = new StoredItemId("itm-contract");
    private static final StoredItemVersionId ITEM_VERSION_ID = new StoredItemVersionId("ivn-0001");
    private static final StoredFileEntryId FILE_ID = new StoredFileEntryId("fle-main");
    private static final StoredFileVersionId FILE_VERSION_ID = new StoredFileVersionId("fvn-main-0001");
    private static final KappaProjectionId PROJECTION_ID = new KappaProjectionId("prj-main-text");
    private static final SourceIndexingMarkerService SERVICE = new SourceIndexingMarkerService();
    private static final SourceIndexingPolicy POLICY = SourceIndexingPolicy.defaults();

    @Test
    void markerCanBeCreatedForStoredItemVersionWithoutTargetIndexIdentity() {
        final SourceIndexingMarker marker = SERVICE.unknown(itemSource(), POLICY, List.of());

        assertEquals(SourceIndexingStatus.UNKNOWN, marker.status());
        assertFalse(marker.source().hasFileEvidence());
        assertFalse(marker.source().hasProjectionEvidence());
        assertFalse(marker.containsTargetIndexIdentity());
        assertFalse(marker.requiresRawPayloadRead());
        assertFalse(marker.isAuthorizationTruth());
        assertFalse(marker.isRoutingTruth());
        assertFalse(marker.isPhysicalLocator());
    }

    @Test
    void markerCanBeCreatedForStoredFileVersionWithoutTargetIndexIdentity() {
        final SourceIndexingMarker marker = SERVICE.unknown(fileSource(), POLICY, List.of());

        assertEquals(SourceIndexingStatus.UNKNOWN, marker.status());
        assertTrue(marker.source().hasFileEvidence());
        assertFalse(marker.source().hasProjectionEvidence());
        assertFalse(marker.containsTargetIndexIdentity());
    }

    @Test
    void markerCanBeCreatedForProjectionWithoutTargetIndexIdentity() {
        final SourceIndexingMarker marker = SERVICE.unknown(projectionSource(), POLICY, List.of());

        assertEquals(SourceIndexingStatus.UNKNOWN, marker.status());
        assertTrue(marker.source().hasProjectionEvidence());
        assertFalse(marker.containsTargetIndexIdentity());
    }

    @Test
    void markerCreationRejectsMissingRequiredSourceFingerprints() {
        assertClosedReason(SourceIndexingReason.MISSING_SOURCE_CONTENT_FINGERPRINT,
                () -> SERVICE.unknown(itemSource(null, fingerprint("payload")), POLICY, List.of()));
        assertClosedReason(SourceIndexingReason.MISSING_STORED_PAYLOAD_FINGERPRINT,
                () -> SERVICE.unknown(itemSource(fingerprint("source"), null), POLICY, List.of()));
    }

    @Test
    void projectionMarkerRejectsMissingProjectionFingerprints() {
        assertClosedReason(SourceIndexingReason.MISSING_PROJECTION_FINGERPRINT,
                () -> SERVICE.unknown(projectionSource(null, fingerprint("projection-descriptor")), POLICY, List.of()));
        assertClosedReason(SourceIndexingReason.MISSING_PROJECTION_DESCRIPTOR_FINGERPRINT,
                () -> SERVICE.unknown(projectionSource(fingerprint("projection"), null), POLICY, List.of()));
    }

    @Test
    void externalIndexedReportCreatesAdvisoryMarkerWithoutTargetIdentity() {
        final SourceIndexingReport report = report(
                SourceIndexingStatus.INDEXED_REPORTED,
                List.of(new SourceIndexingDiagnostic(SourceIndexingDiagnosticCode.SAFE_INFORMATION, "reported")));
        final SourceIndexingMarker marker = SERVICE.applyReport(fileSource(), report, POLICY);

        assertEquals(SourceIndexingStatus.INDEXED_REPORTED, marker.status());
        assertEquals(SourceIndexingReason.EXTERNAL_INDEXED_REPORTED, marker.reason());
        assertTrue(marker.advisoryOnly());
        assertFalse(marker.provesIndexContents());
        assertFalse(report.provesIndexContents());
        assertFalse(marker.containsTargetIndexIdentity());
    }

    @Test
    void markerBecomesStaleWhenSourceOrPayloadFingerprintChanges() {
        final SourceIndexingMarker marker = SERVICE.applyReport(fileSource(), report(SourceIndexingStatus.INDEXED_REPORTED,
                List.of()), POLICY);
        final SourceIndexingMarker sourceStale =
                SERVICE.markStaleIfChanged(marker, fileSource("other-source", "payload"), POLICY);
        final SourceIndexingMarker payloadStale =
                SERVICE.markStaleIfChanged(marker, fileSource("source", "other-payload"), POLICY);

        assertEquals(SourceIndexingStatus.STALE_AFTER_SOURCE_CHANGE, sourceStale.status());
        assertEquals(SourceIndexingReason.SOURCE_CONTENT_FINGERPRINT_CHANGED, sourceStale.reason());
        assertEquals(SourceIndexingStatus.STALE_AFTER_SOURCE_CHANGE, payloadStale.status());
        assertEquals(SourceIndexingReason.STORED_PAYLOAD_FINGERPRINT_CHANGED, payloadStale.reason());
    }

    @Test
    void markerBecomesStaleWhenProjectionEvidenceChanges() {
        final SourceIndexingMarker marker = SERVICE.applyReport(projectionSource(),
                report(SourceIndexingStatus.INDEXED_REPORTED, List.of()), POLICY);
        final SourceIndexingMarker projectionStale = SERVICE.markStaleIfChanged(
                marker,
                projectionSource(fingerprint("other-projection"), fingerprint("projection-descriptor")),
                POLICY);
        final SourceIndexingMarker descriptorStale = SERVICE.markStaleIfChanged(
                marker,
                projectionSource(fingerprint("projection"), fingerprint("other-descriptor")),
                POLICY);

        assertEquals(SourceIndexingReason.PROJECTION_FINGERPRINT_CHANGED, projectionStale.reason());
        assertEquals(SourceIndexingReason.PROJECTION_DESCRIPTOR_FINGERPRINT_CHANGED, descriptorStale.reason());
    }

    @Test
    void unchangedSourceEvidenceKeepsExistingMarker() {
        final SourceIndexingMarker marker = SERVICE.applyReport(fileSource(), report(SourceIndexingStatus.INDEXED_REPORTED,
                List.of()), POLICY);

        assertSame(marker, SERVICE.markStaleIfChanged(marker, fileSource(), POLICY));
    }

    @Test
    void failedReportStoresClosedReasonAndBoundedSafeDiagnostics() {
        final SourceIndexingMarker marker = SERVICE.applyReport(fileSource(), report(
                SourceIndexingStatus.INDEXING_FAILED_REPORTED,
                List.of(new SourceIndexingDiagnostic(SourceIndexingDiagnosticCode.EXTERNAL_FAILURE, "failed-report"))),
                POLICY);

        assertEquals(SourceIndexingStatus.INDEXING_FAILED_REPORTED, marker.status());
        assertEquals(SourceIndexingReason.EXTERNAL_FAILURE_REPORTED, marker.reason());
        assertEquals(1, marker.diagnostics().size());
        assertThrows(UnsupportedOperationException.class, () -> marker.diagnostics().add(
                new SourceIndexingDiagnostic(SourceIndexingDiagnosticCode.SAFE_INFORMATION, "mutate")));
    }

    @Test
    void diagnosticsRejectUnsafePhysicalTargetAndSecretText() {
        assertThrows(IllegalArgumentException.class, () -> new SourceIndexingDiagnostic(
                SourceIndexingDiagnosticCode.EXTERNAL_FAILURE,
                "/home/user/source-segment-g00000000000000000001-s00000000000000000001.kpsg"));
        assertThrows(IllegalArgumentException.class, () -> new SourceIndexingDiagnostic(
                SourceIndexingDiagnosticCode.EXTERNAL_FAILURE,
                "catalog-page-g00000000000000000001-k01-b00-sdir.kpcp"));
        assertThrows(IllegalArgumentException.class, () -> new SourceIndexingDiagnostic(
                SourceIndexingDiagnosticCode.EXTERNAL_FAILURE,
                "egothor-server-backend endpoint http://127.0.0.1/index"));
        assertThrows(IllegalArgumentException.class, () -> new SourceIndexingDiagnostic(
                SourceIndexingDiagnosticCode.EXTERNAL_FAILURE,
                "target-index target-main schema-id finance-v1"));
        assertThrows(IllegalArgumentException.class, () -> new SourceIndexingDiagnostic(
                SourceIndexingDiagnosticCode.EXTERNAL_FAILURE,
                "barrelId/localDocId token=secret"));
        assertThrows(IllegalArgumentException.class, () -> new SourceIndexingDiagnostic(
                SourceIndexingDiagnosticCode.EXTERNAL_FAILURE,
                "Exception: stack trace secret=value"));
    }

    private static SourceIndexingReference itemSource() {
        return itemSource(fingerprint("source"), fingerprint("payload"));
    }

    private static SourceIndexingReference itemSource(
            final KappaSha256Fingerprint sourceFingerprint,
            final KappaSha256Fingerprint payloadFingerprint) {
        return new SourceIndexingReference(
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                null,
                null,
                sourceFingerprint,
                payloadFingerprint,
                null,
                null,
                null,
                null,
                fingerprint("kappa-policy"),
                "req-1",
                "corr-1");
    }

    private static SourceIndexingReference fileSource() {
        return fileSource("source", "payload");
    }

    private static SourceIndexingReference fileSource(final String source, final String payload) {
        return new SourceIndexingReference(
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                FILE_ID,
                FILE_VERSION_ID,
                fingerprint(source),
                fingerprint(payload),
                null,
                null,
                null,
                null,
                fingerprint("kappa-policy"),
                "req-1",
                "corr-1");
    }

    private static SourceIndexingReference projectionSource() {
        return projectionSource(fingerprint("projection"), fingerprint("projection-descriptor"));
    }

    private static SourceIndexingReference projectionSource(
            final KappaSha256Fingerprint projectionFingerprint,
            final KappaSha256Fingerprint projectionDescriptorFingerprint) {
        return new SourceIndexingReference(
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                FILE_ID,
                FILE_VERSION_ID,
                fingerprint("source"),
                fingerprint("payload"),
                PROJECTION_ID,
                projectionFingerprint,
                projectionDescriptorFingerprint,
                fingerprint("projection-policy"),
                fingerprint("kappa-policy"),
                "req-1",
                "corr-1");
    }

    private static SourceIndexingReport report(
            final SourceIndexingStatus status,
            final List<SourceIndexingDiagnostic> diagnostics) {
        return new SourceIndexingReport(status, "actor-alpha", "req-2", "corr-2", "audit-1", 1L, diagnostics);
    }

    private static KappaSha256Fingerprint fingerprint(final String value) {
        return KappaSha256Fingerprint.digestUtf8(value);
    }

    private static void assertClosedReason(final SourceIndexingReason reason, final Executable executable) {
        final IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, executable);
        final String message = exception.getMessage();

        assertEquals(reason.name(), message);
        assertFalse(message.contains("barrelId"));
        assertFalse(message.contains("localDocId"));
        assertFalse(message.contains("source-segment"));
        assertFalse(message.contains("catalog-page"));
        assertFalse(message.contains("/home/"));
        assertFalse(message.contains("payload-bytes"));
    }

}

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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CandidateSummary;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupCounts;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupMode;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupRequest;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupResult;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupStatus;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.MaintenanceAuthorization;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for the K11z2 manual document-store maintenance cleanup facade.
 */
final class DocumentServerMaintenanceRuntimeTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-k11z2");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT = KappaSha256Fingerprint.digestUtf8("k11z2-policy");
    private static final StoredItemId ITEM = new StoredItemId("itm-k11z2");
    private static final StoredItemVersionId ITEM_VERSION_1 = new StoredItemVersionId("ivn-k11z2-v1");
    private static final StoredItemVersionId ITEM_VERSION_2 = new StoredItemVersionId("ivn-k11z2-v2");
    private static final StoredFileEntryId FILE_ENTRY = new StoredFileEntryId("fle-main");
    private static final StoredFileVersionId FILE_VERSION_1 = new StoredFileVersionId("fvn-main-v1");
    private static final StoredFileVersionId FILE_VERSION_2 = new StoredFileVersionId("fvn-main-v2");

    @TempDir
    private Path temporaryDirectory;

    @Test
    void dryRunReportsDeletableCandidatesWithoutDeleting() throws IOException {
        final Fixture fixture = populatedFixture();
        final Path orphanSegment = orphanSegment(fixture.root(), 99L, 99L);
        final CleanupResult result = fixture.runtime().cleanup(
                CleanupRequest.dryRun("request-dry-run", "correlation-dry-run"),
                superAdmin());

        assertEquals(CleanupStatus.SUCCEEDED, result.status(), result.toString());
        assertEquals(CleanupMode.DRY_RUN, result.modeExecuted());
        assertEquals(1L, result.counts().staleDeletable());
        assertEquals(0L, result.counts().deleted());
        assertTrue(Files.exists(orphanSegment));
        assertFalse(result.toString().contains(orphanSegment.toString()));
        assertFalse(result.toString().contains("payload"));
        assertFalse(result.toString().contains("Authorization"));
        assertFalse(result.toString().contains("Bearer"));
    }

    @Test
    void deleteModeRequiresExplicitConfirmation() throws IOException {
        final Fixture fixture = populatedFixture();
        final Path orphanSegment = orphanSegment(fixture.root(), 99L, 99L);
        final CleanupResult result = fixture.runtime().cleanup(
                new CleanupRequest(CleanupMode.DELETE, false, 16, 16, 16, "request-delete", "correlation-delete"),
                superAdmin());

        assertEquals(CleanupStatus.FAILED, result.status());
        assertEquals("DELETE_CONFIRMATION_REQUIRED", result.reason());
        assertTrue(Files.exists(orphanSegment));
        assertEquals(0L, result.counts().attemptedDelete());
    }

    @Test
    void deleteModeRemovesOnlyMetadataDerivedOrphans() throws IOException {
        final Fixture fixture = populatedFixture();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(fixture.root(), DOMAIN_ID);
        final Path orphanSegment = orphanSegment(fixture.root(), 99L, 99L);
        final Path orphanPage = orphanCatalogPage(fixture.root(), 88L);
        final Path unknown = layout.segmentsDirectory().resolve("operator-note.txt");
        Files.writeString(unknown, "preserve", StandardCharsets.UTF_8);
        final Path activeSegment = layout.sourceSegmentFile(new KappaCatalogGenerationId(2L), new KappaSourceSegmentId(1L));
        final Path retainedGeneration = layout.generationFile(new KappaCatalogGenerationId(1L));
        final Path staging = layout.stagingDirectory().resolve("catalog-page-g00000000000000000003-k01-b00-sdir.kpcp.staging");
        Files.writeString(staging, "staging", StandardCharsets.UTF_8);

        final CleanupResult result = fixture.runtime().cleanup(
                CleanupRequest.confirmedDelete("request-delete-confirmed", "correlation-delete-confirmed"),
                superAdmin());

        assertEquals(CleanupStatus.SUCCEEDED, result.status(), result.toString());
        assertEquals(2L, result.counts().staleDeletable());
        assertEquals(2L, result.counts().attemptedDelete());
        assertEquals(2L, result.counts().deleted());
        assertFalse(Files.exists(orphanSegment));
        assertFalse(Files.exists(orphanPage));
        assertTrue(Files.exists(activeSegment));
        assertTrue(Files.exists(retainedGeneration));
        assertTrue(Files.exists(unknown));
        assertTrue(Files.exists(staging));
        assertEquals(1L, result.counts().unknownPreserved());
        assertTrue(result.counts().active() > 0L);
        assertTrue(result.counts().retained() > 0L);
        assertTrue(fixture.audit().events().size() >= 2);
    }

    @Test
    void dryRunClassifiesByMetadataReachabilityInsteadOfGenerationName() throws IOException {
        final Fixture fixture = populatedFixture();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(fixture.root(), DOMAIN_ID);
        final Path orphanSegment = orphanSegment(fixture.root(), 99L, 99L);
        final Path orphanPage = orphanCatalogPage(fixture.root(), 98L);
        final Path suspiciousGenerationRoot = layout.generationFile(new KappaCatalogGenerationId(999L));
        Files.writeString(suspiciousGenerationRoot, "not a valid generation root", StandardCharsets.UTF_8);

        final CleanupResult result = fixture.runtime().cleanup(
                CleanupRequest.dryRun("request-metadata-reachability", "correlation-metadata-reachability"),
                superAdmin());

        assertEquals(CleanupStatus.SUCCEEDED, result.status(), result.toString());
        assertEquals(2L, result.counts().staleDeletable());
        assertEquals(1L, result.counts().suspiciousPreserved());
        assertEquals(0L, result.counts().deleted());
        assertTrue(Files.exists(orphanSegment));
        assertTrue(Files.exists(orphanPage));
        assertTrue(Files.exists(suspiciousGenerationRoot));
        assertTrue(hasCandidate(result, "SOURCE_SEGMENT", "ORPHAN", "DELETABLE"));
        assertTrue(hasCandidate(result, "CATALOG_PAGE", "ORPHAN", "DELETABLE"));
        assertTrue(hasCandidate(result, "GENERATION_ROOT", "SUSPICIOUS_PRESERVED", "PRESERVED"));
        assertFalse(result.toString().contains(orphanSegment.toString()));
        assertFalse(result.toString().contains(orphanPage.toString()));
        assertFalse(result.toString().contains(suspiciousGenerationRoot.toString()));
    }

    @Test
    void symlinkCandidateIsPreservedAsSuspicious() throws IOException {
        final Fixture fixture = populatedFixture();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(fixture.root(), DOMAIN_ID);
        final Path target = layout.segmentsDirectory().resolve("operator-note.txt");
        Files.writeString(target, "target", StandardCharsets.UTF_8);
        final Path link = layout.segmentsDirectory().resolve(
                new KappaSourceSegmentId(99L).fileName(new KappaCatalogGenerationId(99L)));
        try {
            Files.createSymbolicLink(link, target.getFileName());
        } catch (final UnsupportedOperationException | IOException exception) {
            Assumptions.abort("Symbolic links are unavailable in this filesystem.");
        }

        final CleanupResult result = fixture.runtime().cleanup(
                CleanupRequest.confirmedDelete("request-symlink", "correlation-symlink"),
                superAdmin());

        assertEquals(CleanupStatus.SUCCEEDED, result.status(), result.toString());
        assertTrue(Files.exists(link));
        assertEquals(1L, result.counts().suspiciousPreserved());
        assertEquals(0L, result.counts().deleted());
    }

    @Test
    void auditFailureBlocksDeleteBeforePhysicalDeletion() throws IOException {
        final Fixture fixture = populatedFixture((DocumentServerSourceKeyRuntime.AuditEvent event) -> {
            throw new IOException("audit unavailable");
        });
        final Path orphanSegment = orphanSegment(fixture.root(), 99L, 99L);

        final CleanupResult result = fixture.runtime().cleanup(
                CleanupRequest.confirmedDelete("request-audit", "correlation-audit"),
                superAdmin());

        assertEquals(CleanupStatus.FAILED, result.status());
        assertEquals("AUDIT_UNAVAILABLE", result.reason());
        assertTrue(Files.exists(orphanSegment));
        assertEquals(0L, result.counts().attemptedDelete());
    }

    @Test
    void nonSuperAdminIsDeniedBeforeClassification() throws IOException {
        final Fixture fixture = populatedFixture();
        final Path orphanSegment = orphanSegment(fixture.root(), 99L, 99L);

        final CleanupResult result = fixture.runtime().cleanup(
                CleanupRequest.confirmedDelete("request-denied", "correlation-denied"),
                MaintenanceAuthorization.ordinary(
                        "subject-operator",
                        "security-domain",
                        "authority-profile",
                        POLICY_FINGERPRINT.toString()));

        assertEquals(CleanupStatus.DENIED, result.status());
        assertEquals("SUPER_ADMIN_REQUIRED", result.reason());
        assertTrue(Files.exists(orphanSegment));
        assertEquals(0L, result.counts().staleDeletable());
    }

    @Test
    void malformedCurrentMetadataFailsClosedBeforeDelete() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        Files.createDirectories(layout.segmentsDirectory());
        final Path orphanSegment = orphanSegment(root, 99L, 99L);
        Files.createDirectories(layout.domainRoot());
        Files.writeString(layout.currentPointerFile(), "not-current", StandardCharsets.UTF_8);
        final CapturingAudit audit = new CapturingAudit();
        final DocumentServerMaintenanceRuntime runtime = runtime(root, audit);

        final CleanupResult result = runtime.cleanup(
                CleanupRequest.confirmedDelete("request-malformed", "correlation-malformed"),
                superAdmin());

        assertEquals(CleanupStatus.FAILED, result.status());
        assertEquals("METADATA_VALIDATION_FAILED", result.reason());
        assertTrue(Files.exists(orphanSegment));
        assertEquals(0L, result.counts().attemptedDelete());
    }

    @Test
    void unsafeRepositoryRootIsRejected() {
        final Path repositoryRoot = Path.of("").toAbsolutePath().normalize();
        final DocumentServerMaintenanceRuntime runtime = new DocumentServerMaintenanceRuntime(
                new DocumentServerMaintenanceRuntime.Configuration(
                        repositoryRoot,
                        DOMAIN_ID.value(),
                        POLICY_FINGERPRINT.toString()),
                new CapturingAudit());

        final CleanupResult result = runtime.cleanup(
                CleanupRequest.confirmedDelete("request-root", "correlation-root"),
                superAdmin());

        assertEquals(CleanupStatus.FAILED, result.status());
        assertEquals("METADATA_VALIDATION_FAILED", result.reason());
    }

    @Test
    void boundedCandidateSummariesOmitPathsAndRawNames() throws IOException {
        final Fixture fixture = populatedFixture();
        final Path orphanSegment = orphanSegment(fixture.root(), 99L, 99L);

        final CleanupResult result = fixture.runtime().cleanup(
                new CleanupRequest(CleanupMode.DRY_RUN, false, 1, 16, 16, "request-bound", "correlation-bound"),
                superAdmin());

        assertEquals(1, result.candidates().size());
        final CandidateSummary summary = result.candidates().get(0);
        assertEquals("SOURCE_SEGMENT", summary.artifactFamily());
        assertEquals("ORPHAN", summary.classification());
        assertTrue(summary.artifactFingerprint().startsWith("sha256:"));
        assertFalse(summary.toString().contains(orphanSegment.toString()));
        assertFalse(summary.toString().contains(orphanSegment.getFileName().toString()));
    }

    @Test
    void cleanupCapabilityDiagnosticsReportClosedPostureWithoutRouteClaims() {
        final KappaCleanupMaintenanceDiagnostics.CapabilitySummary summary =
                KappaCleanupMaintenanceDiagnostics.capabilitySummary();
        final String text = summary.safeSummary();

        assertEquals(KappaCleanupMaintenanceDiagnostics.CapabilityState.PRESENT, summary.cleanupFacade());
        assertEquals(KappaCleanupMaintenanceDiagnostics.CapabilityState.SUPPORTED, summary.dryRun());
        assertEquals(
                KappaCleanupMaintenanceDiagnostics.CapabilityState.EXPLICIT_MAINTENANCE_ONLY,
                summary.deleteMode());
        assertEquals(KappaCleanupMaintenanceDiagnostics.CapabilityState.ROUTE_NOT_EXPOSED, summary.httpRoute());
        assertEquals(
                KappaCleanupMaintenanceDiagnostics.CapabilityState.AUTHORITY_BOUNDARY_NOT_SELECTED,
                summary.routeAuthorityBoundary());
        assertEquals(KappaCleanupMaintenanceDiagnostics.CapabilityState.NOT_IMPLEMENTED, summary.scheduler());
        assertEquals(KappaCleanupMaintenanceDiagnostics.CapabilityState.NOT_IMPLEMENTED, summary.startupCleanup());
        assertEquals(KappaCleanupMaintenanceDiagnostics.CapabilityState.NOT_IMPLEMENTED, summary.repair());
        assertEquals(KappaCleanupMaintenanceDiagnostics.CapabilityState.NOT_IMPLEMENTED, summary.purge());
        assertEquals(KappaCleanupMaintenanceDiagnostics.CapabilityState.NOT_USED, summary.activeStateDiscovery());
        assertEquals(
                KappaCleanupMaintenanceDiagnostics.CapabilityState.NOT_IMPLEMENTED,
                summary.supportBundleArchive());
        assertTrue(text.contains("httpRoute=ROUTE_NOT_EXPOSED"));
        assertFalse(text.contains("READY"));
        assertFalse(text.contains("OpenAPI"));
    }

    @Test
    void cleanupResultDiagnosticsProjectAggregateCountsWithoutPathsOrRawNames() throws IOException {
        final Fixture fixture = populatedFixture();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(fixture.root(), DOMAIN_ID);
        final Path orphanSegment = orphanSegment(fixture.root(), 99L, 99L);
        final Path suspiciousGenerationRoot = layout.generationFile(new KappaCatalogGenerationId(999L));
        Files.writeString(suspiciousGenerationRoot, "not a valid generation root", StandardCharsets.UTF_8);

        final CleanupResult result = fixture.runtime().cleanup(
                new CleanupRequest(CleanupMode.DRY_RUN, false, 1, 16, 16, "request-diagnostic",
                        "correlation-diagnostic"),
                superAdmin());
        final KappaCleanupMaintenanceDiagnostics.ResultSummary summary =
                KappaCleanupMaintenanceDiagnostics.summarize(result);
        final String text = summary.safeSummary();

        assertEquals(CleanupStatus.SUCCEEDED, summary.status());
        assertEquals(CleanupMode.DRY_RUN, summary.mode());
        assertEquals(1L, summary.staleCandidateCount());
        assertEquals(1L, summary.suspiciousPreserved());
        assertEquals(0L, summary.deletedCount());
        assertEquals(1, summary.emittedCandidateRows());
        assertEquals(KappaCleanupMaintenanceDiagnostics.RowEmissionState.TRUNCATED, summary.candidateRows());
        assertEquals(KappaCleanupMaintenanceDiagnostics.RowEmissionState.NOT_APPLICABLE, summary.failureRows());
        assertFalse(text.contains(orphanSegment.toString()));
        assertFalse(text.contains(orphanSegment.getFileName().toString()));
        assertFalse(text.contains(suspiciousGenerationRoot.toString()));
        assertFalse(text.contains(suspiciousGenerationRoot.getFileName().toString()));
        assertFalse(text.contains("not a valid generation root"));
    }

    @Test
    void cleanupResultDiagnosticsReportRetryRowsWithoutFailureDetails() {
        final String hiddenRequestId = "/tmp/operator-request-id";
        final String hiddenCorrelationId = "/tmp/operator-correlation-id";
        final CleanupResult result = new CleanupResult(
                CleanupStatus.PARTIAL,
                "DELETE_PARTIAL_RETRY_REQUIRED",
                CleanupMode.DELETE,
                new CleanupCounts(2L, 3L, 1L, 4L, 5L, 6L, 6L, 4L, 2L, 2L, 512L, 384L),
                List.of(),
                List.of(new CandidateSummary(
                        "SOURCE_SEGMENT",
                        "ORPHAN",
                        "g00000000000000000099",
                        POLICY_FINGERPRINT.toString(),
                        128L,
                        "RETRY_DELETE_FAILED")),
                hiddenRequestId,
                hiddenCorrelationId);

        final KappaCleanupMaintenanceDiagnostics.ResultSummary summary =
                KappaCleanupMaintenanceDiagnostics.summarize(result);
        final String text = summary.safeSummary();

        assertEquals(CleanupStatus.PARTIAL, summary.status());
        assertEquals(6L, summary.staleCandidateCount());
        assertEquals(2L, summary.deleteFailureCount());
        assertEquals(2L, summary.retryCandidateCount());
        assertEquals(KappaCleanupMaintenanceDiagnostics.RowEmissionState.TRUNCATED, summary.candidateRows());
        assertEquals(KappaCleanupMaintenanceDiagnostics.RowEmissionState.TRUNCATED, summary.failureRows());
        assertFalse(text.contains(hiddenRequestId));
        assertFalse(text.contains(hiddenCorrelationId));
        assertFalse(text.contains("g00000000000000000099"));
        assertFalse(text.contains(POLICY_FINGERPRINT.toString()));
    }

    private Fixture populatedFixture() throws IOException {
        return populatedFixture(new CapturingAudit());
    }

    private Fixture populatedFixture(final DocumentServerSourceKeyRuntime.AuditSink auditSink) throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, ITEM_VERSION_1, FILE_VERSION_1, "payload-one"));
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, ITEM_VERSION_2, FILE_VERSION_2, "payload-two"));
        final DocumentServerMaintenanceRuntime runtime = runtime(root, auditSink);
        return new Fixture(root, runtime, auditSink instanceof CapturingAudit audit ? audit : null);
    }

    private DocumentServerMaintenanceRuntime runtime(
            final KappaStorageRoot root,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        return new DocumentServerMaintenanceRuntime(
                new DocumentServerMaintenanceRuntime.Configuration(
                        root.root(),
                        DOMAIN_ID.value(),
                        POLICY_FINGERPRINT.toString()),
                auditSink);
    }

    private Path orphanSegment(
            final KappaStorageRoot root,
            final long generation,
            final long segment) throws IOException {
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                new KappaCatalogGenerationId(generation),
                new KappaSourceSegmentId(segment),
                List.of(bytes("orphan")))
                .descriptor();
        return KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID)
                .sourceSegmentFile(descriptor.generationId(), descriptor.segmentId());
    }

    private Path orphanCatalogPage(final KappaStorageRoot root, final long generation) throws IOException {
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final String fileName = KappaCatalogPageDescriptor.fileName(
                new KappaCatalogGenerationId(generation),
                KappaCatalogPageKind.CURRENT_ITEMS,
                0,
                0);
        final Path path = layout.catalogPageFile(fileName);
        Files.write(path, bytes("orphan-page"));
        return path;
    }

    private KappaStoreItemRequest request(
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileVersionId fileVersionId,
            final String payload) {
        return new KappaStoreItemRequest(
                itemId,
                itemVersionId,
                List.of(new KappaStoreFileInput(FILE_ENTRY, fileVersionId, bytes(payload))));
    }

    private KappaStorageRoot root() {
        return new KappaStorageRoot(temporaryDirectory.resolve("store").toAbsolutePath());
    }

    private MaintenanceAuthorization superAdmin() {
        return MaintenanceAuthorization.superAdmin(
                "subject-admin",
                "security-domain",
                "authority-profile",
                POLICY_FINGERPRINT.toString());
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static boolean hasCandidate(
            final CleanupResult result,
            final String artifactFamily,
            final String classification,
            final String reason) {
        for (final CandidateSummary candidate : result.candidates()) {
            if (artifactFamily.equals(candidate.artifactFamily())
                    && classification.equals(candidate.classification())
                    && reason.equals(candidate.reason())) {
                return true;
            }
        }
        return false;
    }

    private record Fixture(
            KappaStorageRoot root,
            DocumentServerMaintenanceRuntime runtime,
            CapturingAudit audit) {
    }

    private static final class CapturingAudit implements DocumentServerSourceKeyRuntime.AuditSink {

        private final ArrayList<DocumentServerSourceKeyRuntime.AuditEvent> events = new ArrayList<>();

        @Override
        public void record(final DocumentServerSourceKeyRuntime.AuditEvent event) {
            events.add(event);
        }

        List<DocumentServerSourceKeyRuntime.AuditEvent> events() {
            return List.copyOf(events);
        }
    }
}

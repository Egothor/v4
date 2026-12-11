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

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CandidateSummary;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupCounts;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupMode;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupRequest;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupResult;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupStatus;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.Configuration;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.MaintenanceAuthorization;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;

/**
 * Unexported bridge from the public K11z2 maintenance facade to package-internal Kappa cleanup.
 *
 * <p>The bridge is public only so the exported facade package in this module can call it. The JPMS
 * module does not export this package. Cleanup active-state decisions are delegated to Kappa-owned
 * current/generation/catalog metadata; filesystem enumeration is used only to compare physical
 * known artifacts against those metadata-derived classifications.</p>
 */
public final class KappaDocumentServerMaintenanceRuntimeBridge {

    private static final String OPERATION = "MAINTENANCE_CLEANUP";
    private static final String NONE = "NONE";

    private KappaDocumentServerMaintenanceRuntimeBridge() {
        throw new AssertionError("No instances of KappaDocumentServerMaintenanceRuntimeBridge are allowed.");
    }

    /**
     * Executes one bounded cleanup operation.
     *
     * @param configuration public cleanup configuration
     * @param request public cleanup request
     * @param authorization explicit maintenance authorization
     * @param auditSink strict audit sink
     * @return bounded public cleanup result
     */
    public static CleanupResult cleanup(
            final Configuration configuration,
            final CleanupRequest request,
            final MaintenanceAuthorization authorization,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(authorization, "authorization");
        Objects.requireNonNull(auditSink, "auditSink");
        if (!authorization.superAdministrator()) {
            auditBestEffort(configuration, request, authorization, "DENIED", "SUPER_ADMIN_REQUIRED", 0L, 0,
                    auditSink);
            return result(CleanupStatus.DENIED, "SUPER_ADMIN_REQUIRED", request, emptyCounts(), List.of(), List.of());
        }
        if (request.mode() == CleanupMode.DELETE && !request.confirmDelete()) {
            return result(CleanupStatus.FAILED, "DELETE_CONFIRMATION_REQUIRED", request, emptyCounts(), List.of(),
                    List.of());
        }
        final KappaStorageRoot storageRoot;
        final DocumentStoreDomainId domainId;
        final KappaDomainCatalogLayout layout;
        final KappaScalableDomainSnapshot snapshot;
        try {
            storageRoot = new KappaStorageRoot(configuration.storageRoot());
            validateStorageRoot(storageRoot.root());
            domainId = new DocumentStoreDomainId(configuration.domainId());
            layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
            validateLayout(storageRoot, layout);
            snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        } catch (final IOException | IllegalArgumentException exception) {
            return result(CleanupStatus.FAILED, "METADATA_VALIDATION_FAILED", request, emptyCounts(), List.of(),
                    List.of());
        }
        final ScanResult scan;
        try {
            scan = scan(storageRoot, layout, snapshot, request);
        } catch (final IOException | IllegalArgumentException exception) {
            return result(CleanupStatus.FAILED, "CLASSIFICATION_FAILED", request, emptyCounts(), List.of(),
                    List.of());
        }
        if (!audit(configuration, request, authorization, "AUTHORIZED", NONE, scan.counts().staleBytes(),
                safeInt(scan.counts().staleDeletable()), auditSink)) {
            return result(CleanupStatus.FAILED, "AUDIT_UNAVAILABLE", request, scan.counts(), scan.candidates(),
                    List.of());
        }
        if (request.mode() == CleanupMode.DRY_RUN) {
            final boolean postAuditRecorded = auditBestEffort(configuration, request, authorization, "SUCCEEDED",
                    "DRY_RUN_REPORTED",
                    scan.counts().staleBytes(), safeInt(scan.counts().staleDeletable()), auditSink);
            final String reason = postAuditRecorded ? "DRY_RUN_REPORTED" : "DRY_RUN_REPORTED_POST_AUDIT_UNAVAILABLE";
            return result(CleanupStatus.SUCCEEDED, reason, request, scan.counts(), scan.candidates(),
                    List.of());
        }
        final DeleteResult deleted = deleteCandidates(scan.deleteCandidates(), request);
        final CleanupCounts merged = withDeletes(
                scan.counts(),
                deleted.attempted(),
                deleted.deleted(),
                deleted.failed(),
                deleted.deletedBytes());
        final CleanupStatus status = deleted.failed() == 0L ? CleanupStatus.SUCCEEDED : CleanupStatus.PARTIAL;
        final String completionReason = deleted.failed() == 0L ? "DELETE_COMPLETED" : "DELETE_PARTIAL_RETRY_REQUIRED";
        final boolean postAuditRecorded = auditBestEffort(configuration, request, authorization, status.name(),
                completionReason,
                merged.deletedBytes(),
                safeInt(merged.deleted()), auditSink);
        final String reason = postAuditRecorded ? completionReason : completionReason + "_POST_AUDIT_UNAVAILABLE";
        return result(status, reason, request, merged, scan.candidates(), deleted.failures());
    }

    private static ScanResult scan(
            final KappaStorageRoot storageRoot,
            final KappaDomainCatalogLayout layout,
            final KappaScalableDomainSnapshot snapshot,
            final CleanupRequest request) throws IOException {
        final Counts counts = Counts.empty();
        final ArrayList<Candidate> deleteCandidates = new ArrayList<>();
        final ArrayList<CandidateSummary> summaries = new ArrayList<>();
        scanDirectory(storageRoot, snapshot, layout.catalogPagesDirectory(), ArtifactFamily.CATALOG_PAGE, request,
                counts, deleteCandidates, summaries);
        scanDirectory(storageRoot, snapshot, layout.segmentsDirectory(), ArtifactFamily.SOURCE_SEGMENT, request,
                counts, deleteCandidates, summaries);
        scanDirectory(storageRoot, snapshot, layout.generationsDirectory(), ArtifactFamily.GENERATION_ROOT, request,
                counts, deleteCandidates, summaries);
        scanDirectory(storageRoot, snapshot, layout.stagingDirectory(), ArtifactFamily.STAGING, request,
                counts, deleteCandidates, summaries);
        return new ScanResult(counts.toPublic(), List.copyOf(deleteCandidates), List.copyOf(summaries));
    }

    private static void scanDirectory(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final Path directory,
            final ArtifactFamily family,
            final CleanupRequest request,
            final Counts counts,
            final ArrayList<Candidate> deleteCandidates,
            final ArrayList<CandidateSummary> summaries) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        final ArrayList<Path> paths = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (final Path path : stream) {
                paths.add(path);
            }
        }
        paths.sort(Comparator.comparing(path -> path.getFileName().toString()));
        for (final Path path : paths) {
            classifyCandidate(storageRoot, snapshot, family, path, request, counts, deleteCandidates, summaries);
        }
    }

    private static void classifyCandidate(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final ArtifactFamily family,
            final Path path,
            final CleanupRequest request,
            final Counts counts,
            final ArrayList<Candidate> deleteCandidates,
            final ArrayList<CandidateSummary> summaries) throws IOException {
        final Path fileNamePath = path.getFileName();
        if (fileNamePath == null) {
            counts.suspiciousPreserved++;
            return;
        }
        final String fileName = fileNamePath.toString();
        final BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        KappaCleanupClassification classification = KappaScalableCatalogStore.classifyCandidate(
                storageRoot,
                snapshot,
                fileName);
        if (classification == KappaCleanupClassification.ORPHAN && !isDeletableFamily(family)) {
            classification = KappaCleanupClassification.SUSPICIOUS_PRESERVED;
        }
        if (classification == KappaCleanupClassification.ORPHAN && !attributes.isRegularFile()) {
            classification = KappaCleanupClassification.SUSPICIOUS_PRESERVED;
        }
        final long byteCount = attributes.isRegularFile() ? attributes.size() : 0L;
        counts.record(classification, byteCount);
        if (classification == KappaCleanupClassification.ORPHAN) {
            final Candidate candidate = new Candidate(path, family, fileName, byteCount);
            if (deleteCandidates.size() < request.maxDeleteAttempts()) {
                deleteCandidates.add(candidate);
            }
            addSummary(summaries, request.maxCandidateRecords(), candidate.summary(classification.name(), "DELETABLE"));
        } else if (classification == KappaCleanupClassification.SUSPICIOUS_PRESERVED) {
            final Candidate candidate = new Candidate(path, family, fileName, byteCount);
            addSummary(summaries, request.maxCandidateRecords(), candidate.summary(classification.name(), "PRESERVED"));
        }
    }

    private static DeleteResult deleteCandidates(final List<Candidate> candidates, final CleanupRequest request) {
        long attempted = 0L;
        long deleted = 0L;
        long failed = 0L;
        long deletedBytes = 0L;
        final ArrayList<CandidateSummary> failures = new ArrayList<>();
        for (final Candidate candidate : candidates) {
            attempted++;
            try {
                final BasicFileAttributes attributes = Files.readAttributes(candidate.path(), BasicFileAttributes.class,
                        LinkOption.NOFOLLOW_LINKS);
                if (!attributes.isRegularFile()) {
                    failed++;
                    addSummary(failures, request.maxFailureRecords(),
                            candidate.summary("SUSPICIOUS_PRESERVED", "RETRY_NOT_REGULAR_FILE"));
                    continue;
                }
                Files.delete(candidate.path());
                deleted++;
                deletedBytes = Math.addExact(deletedBytes, candidate.byteCount());
            } catch (final IOException | IllegalArgumentException exception) {
                failed++;
                addSummary(failures, request.maxFailureRecords(), candidate.summary("ORPHAN", "RETRY_DELETE_FAILED"));
            }
        }
        return new DeleteResult(attempted, deleted, failed, deletedBytes, List.copyOf(failures));
    }

    private static void addSummary(
            final ArrayList<CandidateSummary> summaries,
            final int maximum,
            final CandidateSummary summary) {
        if (summaries.size() < maximum) {
            summaries.add(summary);
        }
    }

    private static CleanupResult result(
            final CleanupStatus status,
            final String reason,
            final CleanupRequest request,
            final CleanupCounts counts,
            final List<CandidateSummary> candidates,
            final List<CandidateSummary> failures) {
        return new CleanupResult(
                status,
                reason,
                request.mode(),
                counts,
                candidates,
                failures,
                request.requestId(),
                request.correlationId());
    }

    private static boolean audit(
            final Configuration configuration,
            final CleanupRequest request,
            final MaintenanceAuthorization authorization,
            final String outcome,
            final String reason,
            final long byteCount,
            final int versionCount,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        try {
            auditSinkRecord(configuration, request, authorization, outcome, reason, byteCount, versionCount,
                    auditSink);
            return true;
        } catch (final IOException exception) {
            return false;
        }
    }

    private static boolean auditBestEffort(
            final Configuration configuration,
            final CleanupRequest request,
            final MaintenanceAuthorization authorization,
            final String outcome,
            final String reason,
            final long byteCount,
            final int versionCount,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        try {
            auditSinkRecord(configuration, request, authorization, outcome, reason, byteCount, versionCount,
                    auditSink);
            return true;
        } catch (final IOException exception) {
            ignoreBestEffortAuditFailure(exception);
            return false;
        }
    }

    private static void ignoreBestEffortAuditFailure(final IOException exception) {
        Objects.requireNonNull(exception, "exception");
        // Completion audit is best-effort after non-mutating denial or after completed delete attempts.
    }

    private static void auditSinkRecord(
            final Configuration configuration,
            final CleanupRequest request,
            final MaintenanceAuthorization authorization,
            final String outcome,
            final String reason,
            final long byteCount,
            final int versionCount,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) throws IOException {
        auditSink.record(new DocumentServerSourceKeyRuntime.AuditEvent(
                OPERATION + '_' + request.mode().name(),
                outcome,
                reason,
                authorization.actorSubjectId(),
                authorization.securityDomainId(),
                configuration.domainId(),
                null,
                null,
                null,
                byteCount,
                versionCount,
                configuration.policyFingerprint(),
                request.requestId(),
                request.correlationId()));
    }

    private static int safeInt(final long value) {
        if (value > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) value;
    }

    private static boolean isDeletableFamily(final ArtifactFamily family) {
        return family == ArtifactFamily.CATALOG_PAGE || family == ArtifactFamily.SOURCE_SEGMENT;
    }

    private static void validateStorageRoot(final Path root) {
        final Path normalized = root.normalize();
        if (normalized.getNameCount() == 0) {
            throw new IllegalArgumentException("Cleanup storage root must not be the filesystem root.");
        }
        final String home = System.getProperty("user.home");
        if (home != null && !home.isBlank() && normalized.equals(Path.of(home).toAbsolutePath().normalize())) {
            throw new IllegalArgumentException("Cleanup storage root must not be the user home directory.");
        }
        final Path workingDirectory = Path.of("").toAbsolutePath().normalize();
        if (workingDirectory.startsWith(normalized) || normalized.startsWith(workingDirectory)) {
            throw new IllegalArgumentException("Cleanup storage root must not be the repository working directory.");
        }
    }

    private static void validateLayout(final KappaStorageRoot storageRoot, final KappaDomainCatalogLayout layout) {
        validateChild(storageRoot.root(), layout.domainRoot());
        validateChild(layout.domainRoot(), layout.generationsDirectory());
        validateChild(layout.domainRoot(), layout.catalogPagesDirectory());
        validateChild(layout.domainRoot(), layout.segmentsDirectory());
        validateChild(layout.domainRoot(), layout.stagingDirectory());
    }

    private static void validateChild(final Path parent, final Path child) {
        if (!child.normalize().startsWith(parent.normalize()) || child.normalize().equals(parent.normalize())) {
            throw new IllegalArgumentException("Cleanup layout path is outside the validated root.");
        }
    }

    private enum ArtifactFamily {
        CATALOG_PAGE,
        SOURCE_SEGMENT,
        GENERATION_ROOT,
        STAGING
    }

    private record Candidate(Path path, ArtifactFamily family, String fileName, long byteCount) {

        Candidate {
            path = Objects.requireNonNull(path, "path");
            family = Objects.requireNonNull(family, "family");
            fileName = Objects.requireNonNull(fileName, "fileName");
            if (byteCount < 0L) {
                throw new IllegalArgumentException("byteCount must be non-negative.");
            }
        }

        CandidateSummary summary(final String classification, final String reason) {
            return new CandidateSummary(
                    family.name(),
                    classification,
                    generationId(fileName),
                    "sha256:" + KappaSha256Fingerprint.digestUtf8(fileName).toHex(),
                    byteCount,
                    reason);
        }

        private static String generationId(final String fileName) {
            if (fileName.startsWith("catalog-page-g") && fileName.length() >= 34) {
                return "g" + fileName.substring("catalog-page-g".length(), "catalog-page-g".length() + 20);
            }
            if (fileName.startsWith("source-segment-g") && fileName.length() >= 36) {
                return "g" + fileName.substring("source-segment-g".length(), "source-segment-g".length() + 20);
            }
            if (fileName.startsWith("domain-generation-") && fileName.length() >= 38) {
                return "g" + fileName.substring("domain-generation-".length(), "domain-generation-".length() + 20);
            }
            return null;
        }
    }

    private record ScanResult(CleanupCounts counts, List<Candidate> deleteCandidates, List<CandidateSummary> candidates) {
    }

    private record DeleteResult(
            long attempted,
            long deleted,
            long failed,
            long deletedBytes,
            List<CandidateSummary> failures) {
    }

    private static CleanupCounts emptyCounts() {
        return Counts.empty().toPublic();
    }

    private static CleanupCounts withDeletes(
            final CleanupCounts counts,
            final long attempted,
            final long deleted,
            final long failed,
            final long deletedBytes) {
        return new CleanupCounts(
                counts.active(),
                counts.retained(),
                counts.staged(),
                counts.unknownPreserved(),
                counts.suspiciousPreserved(),
                counts.staleDeletable(),
                attempted,
                deleted,
                failed,
                failed,
                counts.staleBytes(),
                deletedBytes);
    }

    private static final class Counts {

        private long active;
        private long retained;
        private long staged;
        private long unknownPreserved;
        private long suspiciousPreserved;
        private long staleDeletable;
        private long staleBytes;

        private Counts() {
        }

        static Counts empty() {
            return new Counts();
        }

        void record(final KappaCleanupClassification classification, final long byteCount) {
            switch (classification) {
                case ACTIVE -> active++;
                case RETAINED -> retained++;
                case STAGED -> staged++;
                case UNKNOWN_PRESERVED -> unknownPreserved++;
                case SUSPICIOUS_PRESERVED -> suspiciousPreserved++;
                case ORPHAN -> {
                    staleDeletable++;
                    staleBytes = Math.addExact(staleBytes, byteCount);
                }
            }
        }

        CleanupCounts toPublic() {
            return new CleanupCounts(active, retained, staged, unknownPreserved, suspiciousPreserved, staleDeletable,
                    0L, 0L, 0L, 0L, staleBytes, 0L);
        }
    }
}

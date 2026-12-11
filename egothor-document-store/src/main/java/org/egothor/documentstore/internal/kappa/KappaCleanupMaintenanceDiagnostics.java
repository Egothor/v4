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
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupCounts;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupMode;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupResult;
import org.egothor.documentstore.kappa.DocumentServerMaintenanceRuntime.CleanupStatus;

/**
 * Package-internal safe diagnostics for the Kappa document-server maintenance cleanup facade.
 *
 * <p>The summaries contain only closed states and aggregate counts. They do not retain or expose
 * storage roots, filenames, source keys, payload bytes, metadata values, audit contents, exception
 * text, route claims, or cleanup throughput evidence.</p>
 */
final class KappaCleanupMaintenanceDiagnostics {

    private KappaCleanupMaintenanceDiagnostics() {
        throw new AssertionError("No instances of KappaCleanupMaintenanceDiagnostics are allowed.");
    }

    static CapabilitySummary capabilitySummary() {
        return new CapabilitySummary(
                CapabilityState.PRESENT,
                CapabilityState.SUPPORTED,
                CapabilityState.EXPLICIT_MAINTENANCE_ONLY,
                CapabilityState.ROUTE_NOT_EXPOSED,
                CapabilityState.AUTHORITY_BOUNDARY_NOT_SELECTED,
                CapabilityState.NOT_IMPLEMENTED,
                CapabilityState.NOT_IMPLEMENTED,
                CapabilityState.NOT_IMPLEMENTED,
                CapabilityState.NOT_IMPLEMENTED,
                CapabilityState.NOT_USED,
                CapabilityState.NOT_IMPLEMENTED);
    }

    static ResultSummary summarize(final CleanupResult result) {
        final CleanupResult checked = Objects.requireNonNull(result, "result");
        final CleanupCounts counts = checked.counts();
        final long expectedCandidateRows = cappedAdd(counts.staleDeletable(), counts.suspiciousPreserved());
        final long expectedFailureRows = counts.retryCandidates();
        return new ResultSummary(
                checked.status(),
                checked.reason(),
                checked.modeExecuted(),
                counts.active(),
                counts.retained(),
                counts.staged(),
                counts.unknownPreserved(),
                counts.suspiciousPreserved(),
                counts.staleDeletable(),
                counts.attemptedDelete(),
                counts.deleted(),
                counts.failed(),
                counts.retryCandidates(),
                checked.candidates().size(),
                checked.failures().size(),
                rowState(expectedCandidateRows, checked.candidates().size()),
                rowState(expectedFailureRows, checked.failures().size()));
    }

    private static RowEmissionState rowState(final long expectedRows, final int emittedRows) {
        if (expectedRows == 0L) {
            return RowEmissionState.NOT_APPLICABLE;
        }
        if (emittedRows >= expectedRows) {
            return RowEmissionState.COMPLETE;
        }
        return RowEmissionState.TRUNCATED;
    }

    private static long cappedAdd(final long left, final long right) {
        if (Long.MAX_VALUE - left < right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    enum CapabilityState {
        PRESENT,
        SUPPORTED,
        EXPLICIT_MAINTENANCE_ONLY,
        ROUTE_NOT_EXPOSED,
        AUTHORITY_BOUNDARY_NOT_SELECTED,
        NOT_IMPLEMENTED,
        NOT_USED
    }

    enum RowEmissionState {
        COMPLETE,
        TRUNCATED,
        NOT_APPLICABLE
    }

    record CapabilitySummary(
            CapabilityState cleanupFacade,
            CapabilityState dryRun,
            CapabilityState deleteMode,
            CapabilityState httpRoute,
            CapabilityState routeAuthorityBoundary,
            CapabilityState scheduler,
            CapabilityState startupCleanup,
            CapabilityState repair,
            CapabilityState purge,
            CapabilityState activeStateDiscovery,
            CapabilityState supportBundleArchive) {

        CapabilitySummary {
            cleanupFacade = Objects.requireNonNull(cleanupFacade, "cleanupFacade");
            dryRun = Objects.requireNonNull(dryRun, "dryRun");
            deleteMode = Objects.requireNonNull(deleteMode, "deleteMode");
            httpRoute = Objects.requireNonNull(httpRoute, "httpRoute");
            routeAuthorityBoundary = Objects.requireNonNull(routeAuthorityBoundary, "routeAuthorityBoundary");
            scheduler = Objects.requireNonNull(scheduler, "scheduler");
            startupCleanup = Objects.requireNonNull(startupCleanup, "startupCleanup");
            repair = Objects.requireNonNull(repair, "repair");
            purge = Objects.requireNonNull(purge, "purge");
            activeStateDiscovery = Objects.requireNonNull(activeStateDiscovery, "activeStateDiscovery");
            supportBundleArchive = Objects.requireNonNull(supportBundleArchive, "supportBundleArchive");
        }

        String safeSummary() {
            return "cleanupCapability{"
                    + "cleanupFacade=" + cleanupFacade
                    + ", dryRun=" + dryRun
                    + ", deleteMode=" + deleteMode
                    + ", httpRoute=" + httpRoute
                    + ", routeAuthorityBoundary=" + routeAuthorityBoundary
                    + ", scheduler=" + scheduler
                    + ", startupCleanup=" + startupCleanup
                    + ", repair=" + repair
                    + ", purge=" + purge
                    + ", activeStateDiscovery=" + activeStateDiscovery
                    + ", supportBundleArchive=" + supportBundleArchive
                    + '}';
        }
    }

    record ResultSummary(
            CleanupStatus status,
            String reason,
            CleanupMode mode,
            long activePreserved,
            long retainedPreserved,
            long stagedPreserved,
            long unknownPreserved,
            long suspiciousPreserved,
            long staleCandidateCount,
            long attemptedDeleteCount,
            long deletedCount,
            long deleteFailureCount,
            long retryCandidateCount,
            int emittedCandidateRows,
            int emittedFailureRows,
            RowEmissionState candidateRows,
            RowEmissionState failureRows) {

        ResultSummary {
            status = Objects.requireNonNull(status, "status");
            reason = Objects.requireNonNull(reason, "reason");
            mode = Objects.requireNonNull(mode, "mode");
            activePreserved = requireNonNegative(activePreserved, "activePreserved");
            retainedPreserved = requireNonNegative(retainedPreserved, "retainedPreserved");
            stagedPreserved = requireNonNegative(stagedPreserved, "stagedPreserved");
            unknownPreserved = requireNonNegative(unknownPreserved, "unknownPreserved");
            suspiciousPreserved = requireNonNegative(suspiciousPreserved, "suspiciousPreserved");
            staleCandidateCount = requireNonNegative(staleCandidateCount, "staleCandidateCount");
            attemptedDeleteCount = requireNonNegative(attemptedDeleteCount, "attemptedDeleteCount");
            deletedCount = requireNonNegative(deletedCount, "deletedCount");
            deleteFailureCount = requireNonNegative(deleteFailureCount, "deleteFailureCount");
            retryCandidateCount = requireNonNegative(retryCandidateCount, "retryCandidateCount");
            emittedCandidateRows = requireNonNegative(emittedCandidateRows, "emittedCandidateRows");
            emittedFailureRows = requireNonNegative(emittedFailureRows, "emittedFailureRows");
            candidateRows = Objects.requireNonNull(candidateRows, "candidateRows");
            failureRows = Objects.requireNonNull(failureRows, "failureRows");
        }

        String safeSummary() {
            return "cleanupResult{"
                    + "status=" + status
                    + ", reason=" + reason
                    + ", mode=" + mode
                    + ", activePreserved=" + activePreserved
                    + ", retainedPreserved=" + retainedPreserved
                    + ", stagedPreserved=" + stagedPreserved
                    + ", unknownPreserved=" + unknownPreserved
                    + ", suspiciousPreserved=" + suspiciousPreserved
                    + ", staleCandidateCount=" + staleCandidateCount
                    + ", attemptedDeleteCount=" + attemptedDeleteCount
                    + ", deletedCount=" + deletedCount
                    + ", deleteFailureCount=" + deleteFailureCount
                    + ", retryCandidateCount=" + retryCandidateCount
                    + ", emittedCandidateRows=" + emittedCandidateRows
                    + ", emittedFailureRows=" + emittedFailureRows
                    + ", candidateRows=" + candidateRows
                    + ", failureRows=" + failureRows
                    + '}';
        }

        private static long requireNonNegative(final long value, final String name) {
            if (value < 0L) {
                throw new IllegalArgumentException(name + " must be non-negative.");
            }
            return value;
        }

        private static int requireNonNegative(final int value, final String name) {
            if (value < 0) {
                throw new IllegalArgumentException(name + " must be non-negative.");
            }
            return value;
        }
    }
}

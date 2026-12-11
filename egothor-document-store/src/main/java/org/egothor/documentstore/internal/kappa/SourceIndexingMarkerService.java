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
 * Package-internal transition service for source-local indexing marker state.
 */
final class SourceIndexingMarkerService {

    SourceIndexingMarker unknown(
            final SourceIndexingReference source,
            final SourceIndexingPolicy policy,
            final List<SourceIndexingDiagnostic> diagnostics) {
        Objects.requireNonNull(policy, "policy");
        validateSource(source, policy);
        policy.validateDiagnosticCount(diagnostics.size());
        return marker(
                source,
                SourceIndexingStatus.UNKNOWN,
                SourceIndexingReason.INITIAL_UNKNOWN,
                null,
                0L,
                diagnostics);
    }

    SourceIndexingMarker applyReport(
            final SourceIndexingReference source,
            final SourceIndexingReport report,
            final SourceIndexingPolicy policy) {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(policy, "policy");
        validateSource(source, policy);
        policy.validateDiagnosticCount(report.diagnostics().size());
        return marker(source, report.status(), reasonForReport(report.status()), report, report.reportSequence(),
                report.diagnostics());
    }

    SourceIndexingMarker supersede(
            final SourceIndexingMarker marker,
            final SourceIndexingPolicy policy,
            final List<SourceIndexingDiagnostic> diagnostics) {
        Objects.requireNonNull(marker, "marker");
        Objects.requireNonNull(policy, "policy");
        policy.validateDiagnosticCount(diagnostics.size());
        return marker(
                marker.source(),
                SourceIndexingStatus.SUPERSEDED,
                SourceIndexingReason.SUPERSEDED_BY_NEWER_SOURCE_EVIDENCE,
                null,
                marker.reportSequence(),
                diagnostics);
    }

    SourceIndexingMarker cancel(
            final SourceIndexingMarker marker,
            final SourceIndexingPolicy policy,
            final List<SourceIndexingDiagnostic> diagnostics) {
        Objects.requireNonNull(marker, "marker");
        Objects.requireNonNull(policy, "policy");
        policy.validateDiagnosticCount(diagnostics.size());
        return marker(
                marker.source(),
                SourceIndexingStatus.CANCELLED,
                SourceIndexingReason.EXTERNALLY_CANCELLED,
                null,
                marker.reportSequence(),
                diagnostics);
    }

    SourceIndexingMarker markStaleIfChanged(
            final SourceIndexingMarker marker,
            final SourceIndexingReference latestSource,
            final SourceIndexingPolicy policy) {
        Objects.requireNonNull(marker, "marker");
        Objects.requireNonNull(policy, "policy");
        validateSource(latestSource, policy);
        final SourceIndexingReason staleReason = staleReason(marker.source(), latestSource);
        if (staleReason == null) {
            return marker;
        }
        return marker(
                latestSource,
                SourceIndexingStatus.STALE_AFTER_SOURCE_CHANGE,
                staleReason,
                null,
                marker.reportSequence(),
                marker.diagnostics());
    }

    private static SourceIndexingReason staleReason(
            final SourceIndexingReference previous,
            final SourceIndexingReference latest) {
        validateSameLogicalSource(previous, latest);
        if (!Objects.equals(previous.sourceContentFingerprint(), latest.sourceContentFingerprint())) {
            return SourceIndexingReason.SOURCE_CONTENT_FINGERPRINT_CHANGED;
        }
        if (!Objects.equals(previous.storedPayloadFingerprint(), latest.storedPayloadFingerprint())) {
            return SourceIndexingReason.STORED_PAYLOAD_FINGERPRINT_CHANGED;
        }
        if (!Objects.equals(previous.projectionFingerprint(), latest.projectionFingerprint())) {
            return SourceIndexingReason.PROJECTION_FINGERPRINT_CHANGED;
        }
        if (!Objects.equals(previous.projectionDescriptorFingerprint(), latest.projectionDescriptorFingerprint())) {
            return SourceIndexingReason.PROJECTION_DESCRIPTOR_FINGERPRINT_CHANGED;
        }
        return null;
    }

    private static void validateSameLogicalSource(
            final SourceIndexingReference previous,
            final SourceIndexingReference latest) {
        if (!previous.domainId().equals(latest.domainId())
                || !previous.itemId().equals(latest.itemId())
                || !previous.itemVersionId().equals(latest.itemVersionId())
                || !Objects.equals(previous.fileEntryId(), latest.fileEntryId())
                || !Objects.equals(previous.fileVersionId(), latest.fileVersionId())
                || !Objects.equals(previous.projectionId(), latest.projectionId())) {
            throw new IllegalArgumentException("Latest source indexing evidence must reference the same stored source.");
        }
    }

    private static void validateSource(
            final SourceIndexingReference source,
            final SourceIndexingPolicy policy) {
        Objects.requireNonNull(source, "source");
        if (policy.requireSourceContentFingerprint() && source.sourceContentFingerprint() == null) {
            throwClosedReason(SourceIndexingReason.MISSING_SOURCE_CONTENT_FINGERPRINT);
        }
        if (policy.requireStoredPayloadFingerprint() && source.storedPayloadFingerprint() == null) {
            throwClosedReason(SourceIndexingReason.MISSING_STORED_PAYLOAD_FINGERPRINT);
        }
        if (source.hasProjectionEvidence() && policy.requireProjectionFingerprints()) {
            if (source.projectionFingerprint() == null) {
                throwClosedReason(SourceIndexingReason.MISSING_PROJECTION_FINGERPRINT);
            }
            if (source.projectionDescriptorFingerprint() == null) {
                throwClosedReason(SourceIndexingReason.MISSING_PROJECTION_DESCRIPTOR_FINGERPRINT);
            }
        }
    }

    private static SourceIndexingMarker marker(
            final SourceIndexingReference source,
            final SourceIndexingStatus status,
            final SourceIndexingReason reason,
            final SourceIndexingReport report,
            final long reportSequence,
            final List<SourceIndexingDiagnostic> diagnostics) {
        if (report == null) {
            return new SourceIndexingMarker(source, status, reason, null, source.requestId(), source.correlationId(),
                    null, reportSequence, diagnostics);
        }
        return new SourceIndexingMarker(
                source,
                status,
                reason,
                report.actorReference(),
                report.requestId(),
                report.correlationId(),
                report.auditEvidenceReference(),
                reportSequence,
                diagnostics);
    }

    private static SourceIndexingReason reasonForReport(final SourceIndexingStatus status) {
        return switch (status) {
            case UNKNOWN -> SourceIndexingReason.INITIAL_UNKNOWN;
            case NOT_INDEXED -> SourceIndexingReason.EXTERNAL_NOT_INDEXED_REPORTED;
            case INDEXING_REQUESTED -> SourceIndexingReason.EXTERNAL_INDEXING_REQUESTED;
            case HANDOFF_REPORTED -> SourceIndexingReason.EXTERNAL_HANDOFF_REPORTED;
            case INDEXED_REPORTED -> SourceIndexingReason.EXTERNAL_INDEXED_REPORTED;
            case INDEXING_FAILED_REPORTED -> SourceIndexingReason.EXTERNAL_FAILURE_REPORTED;
            case STALE_AFTER_SOURCE_CHANGE -> SourceIndexingReason.SOURCE_CONTENT_FINGERPRINT_CHANGED;
            case SUPERSEDED -> SourceIndexingReason.SUPERSEDED_BY_NEWER_SOURCE_EVIDENCE;
            case CANCELLED -> SourceIndexingReason.EXTERNALLY_CANCELLED;
        };
    }

    private static void throwClosedReason(final SourceIndexingReason reason) {
        throw new IllegalArgumentException(reason.name());
    }
}

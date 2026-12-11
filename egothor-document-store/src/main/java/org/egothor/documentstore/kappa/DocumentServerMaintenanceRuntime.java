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

package org.egothor.documentstore.kappa;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerMaintenanceRuntimeBridge;

/**
 * Supported manual maintenance facade for Kappa document-server source-store cleanup.
 *
 * <p>This facade exposes K11z2 cleanup deletion as a bounded, explicitly authorized maintenance
 * operation for the independent document-server runtime. The operation is dry-run/report-first,
 * requires an explicit delete mode and confirmation before physical deletion, and delegates
 * classification and deletion to Kappa-owned catalog/current/generation metadata. Filesystem
 * enumeration is used only to compare physical artifact names against metadata-derived active,
 * retained, and deletable classifications; it is not used as active-state truth.</p>
 *
 * <p>The facade does not define a new permission repository, quota model, scheduler, HTTP route,
 * frontend workflow, production evidence program, backup/restore workflow, retention purge,
 * declassification, relabeling, cryptographic erasure, compaction, or Kappa closure. Instances are
 * immutable and thread-safe when the supplied {@link DocumentServerSourceKeyRuntime.AuditSink} is
 * thread-safe.</p>
 */
public final class DocumentServerMaintenanceRuntime {

    private final Configuration configuration;
    private final DocumentServerSourceKeyRuntime.AuditSink auditSink;

    /**
     * Creates a maintenance runtime facade.
     *
     * @param configuration cleanup operation configuration
     * @param auditSink strict safe audit sink
     */
    public DocumentServerMaintenanceRuntime(
            final Configuration configuration,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
    }

    /**
     * Runs one manual cleanup operation.
     *
     * <p>Delete mode is attempted only when {@link CleanupRequest#mode()} is {@link CleanupMode#DELETE}
     * and {@link CleanupRequest#confirmDelete()} is {@code true}. All results contain only bounded
     * safe counts, classifications, artifact-family labels, fingerprints, and request correlation
     * fields. Results do not contain raw source keys, payload bytes, metadata values, storage paths,
     * catalog paths, source segment paths, target-index state, kernel physical identifiers, tokens,
     * credentials, authorization headers, cookies, or stack traces.</p>
     *
     * @param request cleanup request
     * @param authorization explicit highest-administrative-authority evidence
     * @return bounded cleanup result
     */
    public CleanupResult cleanup(final CleanupRequest request, final MaintenanceAuthorization authorization) {
        return KappaDocumentServerMaintenanceRuntimeBridge.cleanup(configuration, request, authorization, auditSink);
    }

    /**
     * Immutable cleanup configuration.
     *
     * @param storageRoot absolute Kappa document-store root
     * @param domainId Kappa document-store domain id
     * @param policyFingerprint safe policy fingerprint for audit binding
     */
    public record Configuration(Path storageRoot, String domainId, String policyFingerprint) {

        /**
         * Creates a validated cleanup configuration.
         */
        public Configuration {
            storageRoot = Objects.requireNonNull(storageRoot, "storageRoot");
            domainId = requireToken(domainId, "domainId", 96);
            policyFingerprint = requireToken(policyFingerprint, "policyFingerprint", 80);
        }

        /**
         * Returns a path-redacted diagnostic representation.
         *
         * @return bounded configuration summary
         */
        @Override
        public String toString() {
            return "Configuration[domainId=" + domainId + ",policyFingerprint=" + policyFingerprint + ']';
        }
    }

    /**
     * Explicit operator intent for one cleanup operation.
     *
     * @param mode cleanup mode, defaulting to dry-run when callers select {@link CleanupMode#DRY_RUN}
     * @param confirmDelete explicit delete confirmation required for {@link CleanupMode#DELETE}
     * @param maxCandidateRecords maximum bounded candidate summaries to return
     * @param maxDeleteAttempts maximum physical delete attempts in one operation
     * @param maxFailureRecords maximum bounded failure summaries to return
     * @param requestId safe request identifier
     * @param correlationId safe correlation identifier
     */
    public record CleanupRequest(
            CleanupMode mode,
            boolean confirmDelete,
            int maxCandidateRecords,
            int maxDeleteAttempts,
            int maxFailureRecords,
            String requestId,
            String correlationId) {

        /**
         * Creates a validated cleanup request.
         */
        public CleanupRequest {
            mode = Objects.requireNonNull(mode, "mode");
            maxCandidateRecords = requirePositive(maxCandidateRecords, "maxCandidateRecords", 1_000);
            maxDeleteAttempts = requirePositive(maxDeleteAttempts, "maxDeleteAttempts", 1_000);
            maxFailureRecords = requirePositive(maxFailureRecords, "maxFailureRecords", 1_000);
            requestId = requireToken(requestId, "requestId", 128);
            correlationId = requireToken(correlationId, "correlationId", 128);
        }

        /**
         * Creates a dry-run cleanup request with bounded report defaults.
         *
         * @param requestId safe request identifier
         * @param correlationId safe correlation identifier
         * @return dry-run request
         */
        public static CleanupRequest dryRun(final String requestId, final String correlationId) {
            return new CleanupRequest(CleanupMode.DRY_RUN, false, 64, 64, 32, requestId, correlationId);
        }

        /**
         * Creates an explicitly confirmed delete request with bounded defaults.
         *
         * @param requestId safe request identifier
         * @param correlationId safe correlation identifier
         * @return confirmed delete request
         */
        public static CleanupRequest confirmedDelete(final String requestId, final String correlationId) {
            return new CleanupRequest(CleanupMode.DELETE, true, 64, 64, 32, requestId, correlationId);
        }
    }

    /**
     * Cleanup operation mode.
     */
    public enum CleanupMode {
        /**
         * Classify and report candidates without deleting files.
         */
        DRY_RUN,
        /**
         * Delete only confirmed metadata-derived stale Kappa-owned artifacts.
         */
        DELETE
    }

    /**
     * Explicit highest-administrative-authority evidence supplied by a future safe route binder.
     *
     * <p>The record is not a permission repository and does not add a new cleanup/delete permission.
     * It is an adapter value for already-verified authority evidence. K11z2 accepts only
     * {@code superAdministrator == true}; ordinary document-store permissions and source-key
     * metadata are never sufficient.</p>
     *
     * @param superAdministrator whether the caller is the highest administrative authority
     * @param actorSubjectId safe actor subject id
     * @param securityDomainId safe security-domain id
     * @param authorityProfileId safe authority profile id
     * @param policyFingerprint safe authority policy fingerprint
     */
    public record MaintenanceAuthorization(
            boolean superAdministrator,
            String actorSubjectId,
            String securityDomainId,
            String authorityProfileId,
            String policyFingerprint) {

        /**
         * Creates validated maintenance authorization evidence.
         */
        public MaintenanceAuthorization {
            actorSubjectId = requireToken(actorSubjectId, "actorSubjectId", 128);
            securityDomainId = requireToken(securityDomainId, "securityDomainId", 128);
            authorityProfileId = requireToken(authorityProfileId, "authorityProfileId", 128);
            policyFingerprint = requireToken(policyFingerprint, "policyFingerprint", 80);
        }

        /**
         * Creates explicit super-admin evidence.
         *
         * @param actorSubjectId safe actor subject id
         * @param securityDomainId safe security-domain id
         * @param authorityProfileId safe authority profile id
         * @param policyFingerprint safe authority policy fingerprint
         * @return accepted super-admin evidence value
         */
        public static MaintenanceAuthorization superAdmin(
                final String actorSubjectId,
                final String securityDomainId,
                final String authorityProfileId,
                final String policyFingerprint) {
            return new MaintenanceAuthorization(
                    true,
                    actorSubjectId,
                    securityDomainId,
                    authorityProfileId,
                    policyFingerprint);
        }

        /**
         * Creates non-super-admin evidence for denial tests and future route adapters.
         *
         * @param actorSubjectId safe actor subject id
         * @param securityDomainId safe security-domain id
         * @param authorityProfileId safe authority profile id
         * @param policyFingerprint safe authority policy fingerprint
         * @return denied non-super-admin evidence value
         */
        public static MaintenanceAuthorization ordinary(
                final String actorSubjectId,
                final String securityDomainId,
                final String authorityProfileId,
                final String policyFingerprint) {
            return new MaintenanceAuthorization(
                    false,
                    actorSubjectId,
                    securityDomainId,
                    authorityProfileId,
                    policyFingerprint);
        }
    }

    /**
     * Cleanup result status.
     */
    public enum CleanupStatus {
        /**
         * Operation completed without failed delete attempts.
         */
        SUCCEEDED,
        /**
         * Operation was denied before classification or deletion.
         */
        DENIED,
        /**
         * Operation failed before any successful delete attempts.
         */
        FAILED,
        /**
         * Delete mode completed with bounded retry candidates.
         */
        PARTIAL
    }

    /**
     * Bounded cleanup result.
     *
     * @param status operation status
     * @param reason closed reason code
     * @param modeExecuted mode actually executed
     * @param counts aggregate cleanup counts
     * @param candidates bounded candidate summaries
     * @param failures bounded failure summaries
     * @param requestId safe request id
     * @param correlationId safe correlation id
     */
    public record CleanupResult(
            CleanupStatus status,
            String reason,
            CleanupMode modeExecuted,
            CleanupCounts counts,
            List<CandidateSummary> candidates,
            List<CandidateSummary> failures,
            String requestId,
            String correlationId) {

        /**
         * Creates a validated cleanup result.
         */
        public CleanupResult {
            status = Objects.requireNonNull(status, "status");
            reason = requireToken(reason, "reason", 96);
            modeExecuted = Objects.requireNonNull(modeExecuted, "modeExecuted");
            counts = Objects.requireNonNull(counts, "counts");
            candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
            failures = List.copyOf(Objects.requireNonNull(failures, "failures"));
            requestId = requireToken(requestId, "requestId", 128);
            correlationId = requireToken(correlationId, "correlationId", 128);
        }
    }

    /**
     * Aggregate cleanup counts.
     *
     * @param active active preserved artifact count
     * @param retained retained preserved artifact count
     * @param staged staged preserved artifact count
     * @param unknownPreserved unknown preserved artifact count
     * @param suspiciousPreserved suspicious preserved artifact count
     * @param staleDeletable metadata-unreachable stale artifact count
     * @param attemptedDelete attempted physical delete count
     * @param deleted deleted artifact count
     * @param failed failed delete count
     * @param retryCandidates retry candidate count after failed deletes
     * @param staleBytes aggregate stale candidate bytes
     * @param deletedBytes aggregate deleted bytes
     */
    public record CleanupCounts(
            long active,
            long retained,
            long staged,
            long unknownPreserved,
            long suspiciousPreserved,
            long staleDeletable,
            long attemptedDelete,
            long deleted,
            long failed,
            long retryCandidates,
            long staleBytes,
            long deletedBytes) {

        /**
         * Creates validated cleanup counts.
         */
        public CleanupCounts {
            active = requireNonNegative(active, "active");
            retained = requireNonNegative(retained, "retained");
            staged = requireNonNegative(staged, "staged");
            unknownPreserved = requireNonNegative(unknownPreserved, "unknownPreserved");
            suspiciousPreserved = requireNonNegative(suspiciousPreserved, "suspiciousPreserved");
            staleDeletable = requireNonNegative(staleDeletable, "staleDeletable");
            attemptedDelete = requireNonNegative(attemptedDelete, "attemptedDelete");
            deleted = requireNonNegative(deleted, "deleted");
            failed = requireNonNegative(failed, "failed");
            retryCandidates = requireNonNegative(retryCandidates, "retryCandidates");
            staleBytes = requireNonNegative(staleBytes, "staleBytes");
            deletedBytes = requireNonNegative(deletedBytes, "deletedBytes");
        }
    }

    /**
     * Bounded safe artifact summary.
     *
     * @param artifactFamily safe artifact family label
     * @param classification cleanup classification
     * @param generationId optional safe generation id
     * @param artifactFingerprint safe fingerprint over the artifact file name
     * @param byteCount safe byte count
     * @param reason closed reason code
     */
    public record CandidateSummary(
            String artifactFamily,
            String classification,
            String generationId,
            String artifactFingerprint,
            long byteCount,
            String reason) {

        /**
         * Creates a validated safe candidate summary.
         */
        public CandidateSummary {
            artifactFamily = requireToken(artifactFamily, "artifactFamily", 96);
            classification = requireToken(classification, "classification", 96);
            generationId = optionalToken(generationId, "generationId", 96);
            artifactFingerprint = requireToken(artifactFingerprint, "artifactFingerprint", 80);
            byteCount = requireNonNegative(byteCount, "byteCount");
            reason = requireToken(reason, "reason", 96);
        }
    }

    private static int requirePositive(final int value, final String name, final int maximum) {
        if (value <= 0 || value > maximum) {
            throw new IllegalArgumentException(name + " is outside the supported bound.");
        }
        return value;
    }

    private static long requireNonNegative(final long value, final String name) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative.");
        }
        return value;
    }

    private static String optionalToken(final String value, final String name, final int maxLength) {
        if (value == null) {
            return null;
        }
        return requireToken(value, name, maxLength);
    }

    private static String requireToken(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        final String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(name + " exceeds the supported length.");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            final char character = trimmed.charAt(index);
            if (Character.isISOControl(character)) {
                throw new IllegalArgumentException(name + " contains a control character.");
            }
        }
        return trimmed;
    }
}

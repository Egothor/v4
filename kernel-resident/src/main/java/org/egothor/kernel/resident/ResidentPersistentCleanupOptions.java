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

package org.egothor.kernel.resident;

import java.time.Duration;
import java.util.Objects;

/**
 * Policy object for an explicit resident persistent storage cleanup pass.
 *
 * <p>Cleanup is a maintenance operation, not a commit operation. When these options
 * are supplied to {@link ResidentTankerKernel#cleanupPersistentStorage(ResidentPersistentCleanupOptions)},
 * the pass classifies files already present in a resident persistent storage root and,
 * unless {@link #dryRun()} is {@code true}, attempts to remove only resident-owned
 * files that are obsolete or stale under this policy. Cleanup does not publish a
 * manifest, rewrite existing manifest files, rewrite {@code CURRENT}, repair
 * persistent files, create replacement barrels, update {@code liveDocs}, or change the
 * logical index state observed by queries and reader snapshots.</p>
 *
 * <p>Cleanup execution acquires the resident persistent writer lock before reading
 * the active generation and before any delete attempt. If the writer lock is already
 * held or cannot be acquired, cleanup fails before deletion. The lock requirement
 * applies to dry-run and delete-mode cleanup so that dry-run classification observes
 * the same single-maintainer access discipline as a deleting pass.</p>
 *
 * <p>Manifest retention is conservative by design. The current manifest generation is
 * always retained, and {@link #retainPreviousManifestGenerations()} controls how many
 * immediately preceding manifest generation numbers are eligible for retention in
 * addition to the current generation. The retention window defines what cleanup must
 * preserve; it is not a directory-scan horizon. Cleanup may still classify all known
 * resident artifacts in the storage root and remove known obsolete artifacts much older
 * than the retained generation set. Missing older manifests are not recreated or
 * required, but each retained manifest that exists must be readable so that its
 * resident-owned files can be preserved. Retaining previous generations protects reader
 * snapshots and recently reopened processes that may still hold open handles to older
 * immutable barrel, live-document, document-key, or auxiliary candidate-filter files.
 * Callers that share a storage root across processes, use long-lived snapshots, or run
 * on platforms with restrictive delete-open-file behavior should choose a retention
 * window large enough for their operational lifecycle.</p>
 *
 * <p>Unknown files are never deleted by cleanup. Ordinary unknown files may be reported
 * through the resident kernel {@link java.util.logging.Logger} at {@link
 * java.util.logging.Level#INFO}; suspicious kernel-like unknown files may be reported at
 * {@link java.util.logging.Level#WARNING}. Reporting and returned name samples are
 * bounded by {@link #maxReportedFileNames()} and are diagnostic only; a value of
 * {@code 0} suppresses name samples and guarded unknown-file log records. The storage
 * owner remains responsible for deciding whether an unknown file belongs to another
 * tool, a future kernel version, a partially copied index, or an operator-created
 * artifact.</p>
 *
 * <p>Instances of this record are immutable and thread-safe. They own no filesystem
 * resources, start no background work, and may be reused by concurrent cleanup callers.
 * Cleanup execution itself is controlled by {@link ResidentTankerKernel}; this object
 * only describes policy and reporting limits.</p>
 *
 * <p>A cleanup pass uses directory scanning, manifest reads for retained generations,
 * metadata probes, last-modified-time checks for known temporary and staging artifacts,
 * and one delete attempt for each eligible obsolete candidate in delete mode. Its
 * expected memory use is proportional to the number of entries in the storage root plus
 * retained manifest entries and bounded diagnostic samples. Cleanup is intended for
 * operator-controlled maintenance paths and is not part of query, ingestion, scoring, or
 * posting-decoding hot paths.</p>
 *
 * @param dryRun whether cleanup should acquire the maintenance lock, classify files,
 *        and produce candidate diagnostics without attempting filesystem deletion
 * @param retainPreviousManifestGenerations number of previous manifest
 *        generations to retain in addition to the current generation; {@code 0}
 *        retains only the current generation and the maximum accepted value is
 *        {@code 65536}
 * @param staleTemporaryFileAge minimum age, measured from filesystem last-modified
 *        time at cleanup execution, before a known resident temporary artifact or
 *        publication staging directory can be treated as stale; recent temporary
 *        artifacts are skipped
 * @param maxReportedFileNames maximum number of file names retained in each
 *        diagnostic sample list and maximum number of guarded log records emitted
 *        for ordinary and suspicious unknown files; {@code 0} disables those samples
 *        and guarded unknown-file log records
 * @param retainAuxiliaryCandidateFilters whether canonical {@code .gdbkf}
 *        files should be retained while their owner barrel generation is retained;
 *        disabling this permits cleanup to remove owner-bound auxiliary filters even
 *        though the owning barrel is retained
 */
public record ResidentPersistentCleanupOptions(
        boolean dryRun,
        int retainPreviousManifestGenerations,
        Duration staleTemporaryFileAge,
        int maxReportedFileNames,
        boolean retainAuxiliaryCandidateFilters) {

    private static final int DEFAULT_RETAIN_PREVIOUS_MANIFEST_GENERATIONS = 2;
    private static final int MAX_RETAIN_PREVIOUS_MANIFEST_GENERATIONS = 65_536;
    private static final Duration DEFAULT_STALE_TEMPORARY_FILE_AGE = Duration.ofHours(1L);
    private static final int DEFAULT_MAX_REPORTED_FILE_NAMES = 64;

    /**
     * Creates validated cleanup options.
     *
     * <p>The constructor stores {@code staleTemporaryFileAge} by reference because
     * {@link Duration} is immutable. It performs validation only; it does not acquire
     * locks, read manifests, scan directories, log messages, or access the filesystem.</p>
     *
     * @param dryRun whether cleanup should classify without deleting files after
     *        acquiring the maintenance lock
     * @param retainPreviousManifestGenerations number of previous manifest generations
     *        retained in addition to the current generation
     * @param staleTemporaryFileAge minimum age used to classify known temporary
     *        artifacts and staging directories as stale
     * @param maxReportedFileNames maximum bounded sample and guarded logging count;
     *        {@code 0} disables bounded file-name samples and guarded unknown-file
     *        logging
     * @param retainAuxiliaryCandidateFilters whether owner-bound canonical candidate
     *        filter sidecars are retained with retained barrels
     * @throws NullPointerException if {@code staleTemporaryFileAge} is
     *         {@code null}
     * @throws IllegalArgumentException if retention, age, or reporting limits are
     *         negative, or if the retention window is larger than the supported
     *         bounded range
     */
    public ResidentPersistentCleanupOptions {
        if (retainPreviousManifestGenerations < 0) {
            throw new IllegalArgumentException(
                    "retainPreviousManifestGenerations must be non-negative: "
                            + retainPreviousManifestGenerations);
        }
        if (retainPreviousManifestGenerations > MAX_RETAIN_PREVIOUS_MANIFEST_GENERATIONS) {
            throw new IllegalArgumentException(
                    "retainPreviousManifestGenerations must not exceed "
                            + MAX_RETAIN_PREVIOUS_MANIFEST_GENERATIONS
                            + ": "
                            + retainPreviousManifestGenerations);
        }
        staleTemporaryFileAge = Objects.requireNonNull(staleTemporaryFileAge, "staleTemporaryFileAge");
        if (staleTemporaryFileAge.isNegative()) {
            throw new IllegalArgumentException("staleTemporaryFileAge must not be negative.");
        }
        if (maxReportedFileNames < 0) {
            throw new IllegalArgumentException("maxReportedFileNames must be non-negative: " + maxReportedFileNames);
        }
    }

    /**
     * Returns the default explicit delete-mode cleanup policy.
     *
     * <p>The returned policy retains the current manifest generation and two previous
     * generation numbers when their manifests exist, treats known resident temporary
     * artifacts as stale after one hour, retains canonical candidate-filter sidecars
     * while their owner barrel is retained, and bounds each diagnostic file-name sample
     * and guarded unknown-file log stream to sixty-four entries. It is suitable for
     * ordinary maintenance after publication has completed and no unusually old reader
     * snapshots or cooperating processes require a wider retention window.</p>
     *
     * @return immutable default cleanup options for delete mode
     */
    public static ResidentPersistentCleanupOptions defaults() {
        return new ResidentPersistentCleanupOptions(
                false,
                DEFAULT_RETAIN_PREVIOUS_MANIFEST_GENERATIONS,
                DEFAULT_STALE_TEMPORARY_FILE_AGE,
                DEFAULT_MAX_REPORTED_FILE_NAMES,
                true);
    }

    /**
     * Returns the default cleanup policy in dry-run mode.
     *
     * <p>Dry-run cleanup acquires the same maintenance lock and performs the same
     * classification as delete mode but does not remove files and therefore does not
     * create retry candidates caused by failed delete attempts. Obsolete candidates are
     * still counted and categorized as dry-run skips in cleanup results returned by the
     * resident kernel. This mode is suitable for diagnostics, deterministic tests, and
     * operational previews.</p>
     *
     * @return immutable default cleanup options for dry-run mode
     */
    public static ResidentPersistentCleanupOptions dryRunDefaults() {
        final ResidentPersistentCleanupOptions defaults = defaults();
        return new ResidentPersistentCleanupOptions(
                true,
                defaults.retainPreviousManifestGenerations(),
                defaults.staleTemporaryFileAge(),
                defaults.maxReportedFileNames(),
                defaults.retainAuxiliaryCandidateFilters());
    }

    /**
     * Returns a copy of these options with dry-run mode changed.
     *
     * <p>All retention, age, reporting, and auxiliary-filter settings are preserved.
     * The returned instance is independent of this instance and owns no resources.</p>
     *
     * @param newDryRun whether cleanup should classify without attempting filesystem
     *        deletion
     * @return immutable options equal to this policy except for {@link #dryRun()}
     */
    public ResidentPersistentCleanupOptions withDryRun(final boolean newDryRun) {
        return new ResidentPersistentCleanupOptions(
                newDryRun,
                this.retainPreviousManifestGenerations,
                this.staleTemporaryFileAge,
                this.maxReportedFileNames,
                this.retainAuxiliaryCandidateFilters);
    }
}

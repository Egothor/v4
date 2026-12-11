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

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable result of an explicit resident persistent cleanup pass.
 *
 * <p>The result reports maintenance work only. Counts in this record do not describe
 * a logical commit, rollback, repair, manifest publication, manifest rewrite,
 * {@code CURRENT} rewrite, or any change in query visibility. Cleanup never changes
 * logical index state; it only reports how files in a persistent storage root were
 * classified and, in delete mode, which eligible filesystem entries were removed or
 * could not be removed.</p>
 *
 * <p>Retention is generation based. {@link #currentGeneration()} is the manifest
 * generation selected by {@code CURRENT} after the resident persistent writer lock was
 * acquired and before classification began. {@link #retainedManifestGenerations()} lists
 * the manifest generations that were actually found, read, and retained under the
 * configured policy; missing older generations are not synthesized. {@link
 * #retainedFileCount()} counts resident control files and resident-owned files retained
 * because they are referenced by those retained manifests or because they are
 * owner-bound auxiliary files retained with their owner barrel. {@link #bytesRetained()}
 * includes sizes that were cheaply known for retained regular files only.</p>
 *
 * <p>Unknown files are always preserved. Ordinary unknown files are counted by {@link
 * #unknownFileCount()} and may have been logged by the resident kernel logger at
 * {@link java.util.logging.Level#INFO}. Suspicious kernel-like unknown files are counted
 * by {@link #suspiciousUnknownFileCount()}, contribute to {@link #warningCount()}, and
 * may have been logged at {@link java.util.logging.Level#WARNING}. Returned file-name
 * lists are bounded diagnostic samples controlled by the cleanup option's reporting
 * limit, not complete inventories unless the sample length is at least the corresponding
 * count. They contain storage-root entry names only and do not expose document-key
 * bytes, stored document contents, or stable physical document identities.</p>
 *
 * <p>In dry-run mode, {@link #obsoleteCandidateCount()} and skipped dry-run categories
 * describe what would be eligible for deletion, while {@link #deletedFileCount()},
 * {@link #staleTempDeletedCount()}, {@link #abandonedArtifactDeletedCount()}, {@link
 * #bytesDeleted()}, {@link #failedDeleteCount()}, and {@link #retryCandidateCount()} are
 * not evidence that any filesystem deletion was attempted. Results returned by the
 * resident cleanup implementation do not report retry candidates from dry-run passes.
 * In delete mode, retry-candidate counts and names identify targets for which a delete
 * attempt failed, for example because of permissions, a transient race, or platform
 * delete-open-file restrictions. A retry candidate is advisory; it is not a guarantee
 * that a later pass will succeed. {@link #metadataFailureCount()} reports known
 * temporary files or publication staging directories that were preserved because cleanup
 * could not read last-modified-time metadata needed to prove staleness. Such entries
 * may appear in the preservation-name sample for diagnostics, but they are not counted
 * as ordinary or suspicious unknown files.</p>
 *
 * <p>A cleanup result is a summary of filesystem maintenance, not a durable audit log.
 * Counts and bounded samples describe one pass over one storage-root scan. They do not
 * imply that other processes observed the same directory contents, that a later cleanup
 * pass will make the same classifications, or that any reader snapshot changed its
 * visible generation.</p>
 *
 * <p>Instances are immutable and thread-safe. Collection arguments are defensively
 * copied into unmodifiable collections by the canonical constructor. This result owns no
 * filesystem resources and has no lifecycle beyond ordinary object reachability.</p>
 *
 * @param currentGeneration manifest generation selected by {@code CURRENT} after
 *        acquiring the cleanup writer lock and before classification began
 * @param retainedManifestGenerations manifest generations retained by policy, found on
 *        disk, and read successfully during cleanup
 * @param retainedManifestCount number of retained manifest generations represented in
 *        {@code retainedManifestGenerations}
 * @param retainedFileCount number of active or policy-retained resident files,
 *        owner-bound auxiliary files, and control files observed during classification
 * @param obsoleteCandidateCount number of resident-owned files or known staging
 *        directories classified as obsolete, stale, or otherwise eligible deletion
 *        candidates
 * @param deletedFileCount number of eligible files or known staging directories removed
 *        in delete mode
 * @param skippedFileCount number of entries intentionally preserved, skipped because
 *        they were recent or missing, or classified as dry-run candidates
 * @param failedDeleteCount number of delete attempts that failed in delete mode
 * @param retryCandidateCount number of failed delete targets reported as candidates for
 *        a later cleanup pass; cleanup-created retry candidates occur only after a
 *        delete-mode attempt fails
 * @param unknownFileCount number of ordinary unknown files preserved
 * @param suspiciousUnknownFileCount number of suspicious kernel-like unknown files
 *        preserved
 * @param staleTempDeletedCount number of stale known temporary files removed in delete
 *        mode
 * @param abandonedArtifactDeletedCount number of abandoned publication staging artifacts
 *        removed in delete mode
 * @param metadataFailureCount number of known temporary files or publication staging
 *        directories preserved because last-modified-time metadata required for
 *        staleness classification could not be read
 * @param bytesDeleted bytes removed where the size was cheaply known before deletion;
 *        directory removal and unavailable size information do not contribute bytes
 * @param bytesRetained bytes retained where file size was cheaply known for retained
 *        regular resident files
 * @param warningCount number of warning-level preservation events recorded for
 *        suspicious kernel-like unknown files
 * @param dryRun whether the cleanup pass was a dry run
 * @param deletedFileCategories deleted file counts by implementation-defined diagnostic
 *        category
 * @param skippedFileCategories skipped file counts by implementation-defined diagnostic
 *        category
 * @param deletedFileNames bounded sample of deleted storage-root entry names
 * @param failedDeleteFileNames bounded sample of failed delete storage-root entry names
 * @param retryCandidateFileNames bounded sample of storage-root entry names that may be
 *        retried by a later cleanup pass
 * @param unknownPreservedFileNames bounded sample of preserved ordinary unknown,
 *        suspicious unknown, and metadata-failure storage-root entry names
 */
public record ResidentPersistentCleanupResult(
        long currentGeneration,
        List<Long> retainedManifestGenerations,
        int retainedManifestCount,
        int retainedFileCount,
        int obsoleteCandidateCount,
        int deletedFileCount,
        int skippedFileCount,
        int failedDeleteCount,
        int retryCandidateCount,
        int unknownFileCount,
        int suspiciousUnknownFileCount,
        int staleTempDeletedCount,
        int abandonedArtifactDeletedCount,
        int metadataFailureCount,
        long bytesDeleted,
        long bytesRetained,
        int warningCount,
        boolean dryRun,
        Map<String, Integer> deletedFileCategories,
        Map<String, Integer> skippedFileCategories,
        List<String> deletedFileNames,
        List<String> failedDeleteFileNames,
        List<String> retryCandidateFileNames,
        List<String> unknownPreservedFileNames) {

    /**
     * Creates a validated cleanup result.
     *
     * <p>All collection arguments are copied using {@link List#copyOf(java.util.Collection)}
     * or {@link Map#copyOf(Map)}. Subsequent mutations of caller-owned collections are not
     * reflected in this result. The constructor performs no filesystem I/O, acquires no
     * locks, emits no log records, and does not validate relationships between counts
     * because the values may come from different cleanup execution modes and bounded
     * samples.</p>
     *
     * @param currentGeneration manifest generation selected by {@code CURRENT}
     * @param retainedManifestGenerations retained manifest generations
     * @param retainedManifestCount retained manifest count
     * @param retainedFileCount retained resident file count
     * @param obsoleteCandidateCount obsolete or stale deletion candidate count
     * @param deletedFileCount deleted file or known staging directory count
     * @param skippedFileCount skipped entry count
     * @param failedDeleteCount failed delete attempt count
     * @param retryCandidateCount retry candidate count
     * @param unknownFileCount ordinary unknown preserved file count
     * @param suspiciousUnknownFileCount suspicious unknown preserved file count
     * @param staleTempDeletedCount deleted stale temporary file count
     * @param abandonedArtifactDeletedCount deleted abandoned staging artifact count
     * @param metadataFailureCount skipped known temporary or staging artifact
     *        last-modified-time metadata failure count
     * @param bytesDeleted cheaply known deleted byte count
     * @param bytesRetained cheaply known retained byte count
     * @param warningCount warning-level preservation event count
     * @param dryRun whether the pass was a dry run
     * @param deletedFileCategories deleted counts by diagnostic category
     * @param skippedFileCategories skipped counts by diagnostic category
     * @param deletedFileNames bounded sample of deleted file names
     * @param failedDeleteFileNames bounded sample of failed delete file names
     * @param retryCandidateFileNames bounded sample of retry candidate file names
     * @param unknownPreservedFileNames bounded sample of preserved unknown file names
     * @throws NullPointerException if a collection argument is {@code null}
     * @throws IllegalArgumentException if a count or byte total is negative
     */
    public ResidentPersistentCleanupResult {
        validateNonNegative("currentGeneration", currentGeneration);
        validateNonNegative("retainedManifestCount", retainedManifestCount);
        validateNonNegative("retainedFileCount", retainedFileCount);
        validateNonNegative("obsoleteCandidateCount", obsoleteCandidateCount);
        validateNonNegative("deletedFileCount", deletedFileCount);
        validateNonNegative("skippedFileCount", skippedFileCount);
        validateNonNegative("failedDeleteCount", failedDeleteCount);
        validateNonNegative("retryCandidateCount", retryCandidateCount);
        validateNonNegative("unknownFileCount", unknownFileCount);
        validateNonNegative("suspiciousUnknownFileCount", suspiciousUnknownFileCount);
        validateNonNegative("staleTempDeletedCount", staleTempDeletedCount);
        validateNonNegative("abandonedArtifactDeletedCount", abandonedArtifactDeletedCount);
        validateNonNegative("metadataFailureCount", metadataFailureCount);
        validateNonNegative("bytesDeleted", bytesDeleted);
        validateNonNegative("bytesRetained", bytesRetained);
        validateNonNegative("warningCount", warningCount);
        retainedManifestGenerations = List.copyOf(
                Objects.requireNonNull(retainedManifestGenerations, "retainedManifestGenerations"));
        deletedFileCategories = Map.copyOf(Objects.requireNonNull(deletedFileCategories, "deletedFileCategories"));
        skippedFileCategories = Map.copyOf(Objects.requireNonNull(skippedFileCategories, "skippedFileCategories"));
        deletedFileNames = List.copyOf(Objects.requireNonNull(deletedFileNames, "deletedFileNames"));
        failedDeleteFileNames = List.copyOf(Objects.requireNonNull(failedDeleteFileNames, "failedDeleteFileNames"));
        retryCandidateFileNames = List.copyOf(
                Objects.requireNonNull(retryCandidateFileNames, "retryCandidateFileNames"));
        unknownPreservedFileNames = List.copyOf(
                Objects.requireNonNull(unknownPreservedFileNames, "unknownPreservedFileNames"));
    }

    private static void validateNonNegative(final String name, final long value) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}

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

package org.egothor.examples;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import org.egothor.kernel.resident.ResidentPersistentCleanupOptions;
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;

/**
 * Demonstrates storage visibility through the public cleanup result contract.
 *
 * <p>This command implements {@code GE-STORAGE-REPORT-001}. It intentionally reports only public
 * cleanup classification and byte counters from a dry-run cleanup pass. It does not inspect
 * persistent files, parse manifests, choose an active generation from filenames, or make production
 * storage-overhead claims.</p>
 */
final class StorageReportCommand implements GuidanceCommand {

    /** Example identifier surfaced in deterministic status and assertions. */
    private static final String EXAMPLE_ID_STORAGE_REPORT = "GE-STORAGE-REPORT-001";

    @Override
    public String name() {
        return GuidanceText.COMMAND_STORAGE_REPORT;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_STORAGE_REPORT;
    }

    /**
     * Executes the public cleanup dry-run path and renders bounded storage visibility fields.
     *
     * @param args command tokens.
     * @param out normal output.
     * @param err diagnostics.
     * @return command result for launcher boundary.
     */
    @Override
    public GuidanceCommandResult execute(final String[] args, final PrintWriter out, final PrintWriter err) {
        final Path indexPath = PersistentExampleSupport.parseIndexPath(
                args,
                GuidanceText.USAGE_STORAGE_REPORT,
                err);
        if (indexPath == null) {
            return GuidanceCommandResult.failure("storage-report: missing index path");
        }
        try {
            CleanupExampleSupport.ensureExampleOwnedScratchDirectory(indexPath);
            CleanupExampleSupport.performLifecycleMutations(indexPath);
            final ResidentPersistentCleanupResult cleanupResult = CleanupExampleSupport.performCleanup(
                    indexPath,
                    ResidentPersistentCleanupOptions.dryRunDefaults());
            renderStorageVisibility(out, cleanupResult);
            return GuidanceCommandResult.success("storage-report");
        } catch (final IOException exception) {
            err.println("storage-report failed: " + exception.getClass().getSimpleName());
            return GuidanceCommandResult.failure("storage-report: io-failure");
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println("storage-report failed: invalid arguments.");
            return GuidanceCommandResult.failure("storage-report: invalid-arguments");
        }
    }

    private static void renderStorageVisibility(
            final PrintWriter out,
            final ResidentPersistentCleanupResult cleanupResult) {
        out.println("storage-report: example-id=" + EXAMPLE_ID_STORAGE_REPORT);
        out.println("storage-report: fixture-set=" + CleanupDryRunExampleDocuments.fixtureSetId());
        out.println("storage-report: source=public cleanup dry-run result");
        out.println("storage-report: visibility-note=operator visibility from public cleanup result only");
        out.println("storage-report: visibility-note=not active-state discovery, repair, rollback, or commit");
        out.println("storage-report: evidence-note=demonstration-only programmer documentation; not production evidence");
        out.println("storage-report: evidence-note=not storage-overhead evidence or capacity-planning proof");
        out.println("storage-report: dry-run=" + cleanupResult.dryRun());
        out.println("storage-report: current-generation=" + cleanupResult.currentGeneration());
        out.println("storage-report: retained-generation-count=" + cleanupResult.retainedManifestCount());
        out.println("storage-report: retained-file-count=" + cleanupResult.retainedFileCount());
        out.println("storage-report: obsolete-candidates=" + cleanupResult.obsoleteCandidateCount());
        out.println("storage-report: skipped-candidates=" + cleanupResult.skippedFileCount());
        out.println("storage-report: unknown-file-count=" + cleanupResult.unknownFileCount());
        out.println("storage-report: suspicious-unknown-file-count=" + cleanupResult.suspiciousUnknownFileCount());
        out.println("storage-report: retry-candidate-count=" + cleanupResult.retryCandidateCount());
        out.println("storage-report: failed-delete-count=" + cleanupResult.failedDeleteCount());
        out.println("storage-report: warning-count=" + cleanupResult.warningCount());
        out.println("storage-report: bytes-retained=" + cleanupResult.bytesRetained());
        out.println("storage-report: bytes-deleted=" + cleanupResult.bytesDeleted());
    }
}

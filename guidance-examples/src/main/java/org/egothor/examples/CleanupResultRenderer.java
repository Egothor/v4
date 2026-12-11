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

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;

/**
 * Deterministic renderer for cleanup-specific summary information.
 *
 * <p>Output is guidance-oriented and intentionally explicit about maintenance framing so users can
 * distinguish dry-run reporting from mutation, commit, or repair semantics.</p>
 */
final class CleanupResultRenderer {

    private CleanupResultRenderer() {
    }

    /**
     * Render cleanup summary lines in a deterministic, diff-friendly format.
     *
     * <p>All fields are printed as normalized plain text labels. This does not serialize internal
     * candidate internals; it renders the public result contract only.</p>
     *
     * @param out output stream.
     * @param commandName command token for stable output prefix.
     * @param result public cleanup result surface.
     */
    static void renderCleanupSummary(final PrintWriter out, final String commandName, final ResidentPersistentCleanupResult result) {
        out.println(commandName + ": phase=" + (result.dryRun() ? "cleanup-dry-run" : "cleanup-execution"));
        out.println(commandName + ": maintenance-note=explicit maintenance");
        out.println(commandName + ": maintenance-note=explicit storage maintenance; not commit, repair, rollback");
        out.println(commandName + ": maintenance-note=cleanup is not active-state discovery");
        if (result.dryRun()) {
            out.println(commandName + ": maintenance-note=dry-run does not delete files");
        } else {
            out.println(commandName + ": maintenance-note=delete mode attempts eligible resident-owned cleanup only");
        }
        out.println(commandName + ": evidence-note=demonstration-only programmer documentation; not production evidence");
        out.println(commandName + ": cleanup-mode=" + (result.dryRun() ? "dry-run" : "delete"));
        out.println(commandName + ": dry-run=" + result.dryRun());
        out.println(commandName + ": obsolete-candidates=" + result.obsoleteCandidateCount());
        out.println(commandName + ": deleted-candidates=" + result.deletedFileCount());
        out.println(commandName + ": skipped-candidates=" + result.skippedFileCount());
        out.println(commandName + ": failed-delete-count=" + result.failedDeleteCount());
        out.println(commandName + ": retry-candidate-count=" + result.retryCandidateCount());
        out.println(commandName + ": unknown-file-count=" + result.unknownFileCount());
        out.println(commandName + ": suspicious-unknown-file-count=" + result.suspiciousUnknownFileCount());
        out.println(commandName + ": warning-count=" + result.warningCount());
        out.println(commandName + ": current-generation=" + result.currentGeneration());
        out.println(commandName + ": retained-generation-count=" + result.retainedManifestCount());
        out.println(commandName + ": retained-manifest-generations=" + result.retainedManifestGenerations());
        out.println(commandName + ": bytes-retained=" + result.bytesRetained());
        out.println(commandName + ": bytes-deleted=" + result.bytesDeleted());

        renderCategories(out, commandName, "deleted-category", result.deletedFileCategories());
        renderCategories(out, commandName, "skipped-category", result.skippedFileCategories());
        renderFileNames(out, commandName, result.unknownPreservedFileNames(), "unknown-preserved-file-name");
        if (result.retryCandidateFileNames().isEmpty()) {
            out.println(commandName + ": retry-candidate-file-names=[]");
        } else {
            renderFileNames(out, commandName, result.retryCandidateFileNames(), "retry-candidate-file-name");
        }
        if (result.failedDeleteFileNames().isEmpty()) {
            out.println(commandName + ": failed-delete-file-names=[]");
        } else {
            renderFileNames(out, commandName, result.failedDeleteFileNames(), "failed-delete-file-name");
        }
    }

    /**
     * Render category counters in deterministic key order.
     *
     * <p>Sorting map keys is required for reproducible transcripts across test runs and filesystem
     * enumeration order differences.</p>
     *
     * @param out output stream.
     * @param commandName command token.
     * @param categoryPrefix logical output prefix for category group.
     * @param categories cleanup candidate categories.
     */
    private static void renderCategories(
            final PrintWriter out,
            final String commandName,
            final String categoryPrefix,
            final Map<String, Integer> categories) {
        final int categoryCount = categories.size();
        if (categoryCount == 0) {
            out.println(commandName + ": " + categoryPrefix + "=[]");
            return;
        }

        final String[] keys = categories.keySet().toArray(new String[0]);
        Arrays.sort(keys, Comparator.naturalOrder());
        for (final String key : keys) {
            out.println(commandName + ": " + categoryPrefix + "[\"" + key + "\"]="
                    + categories.get(key));
        }
    }

    /**
     * Render file-name list counters and optional concrete values.
     *
     * <p>Only names are printed; no full path objects are emitted because this guidance suite
     * prefers deterministic logical output over filesystem-specific detail.</p>
     *
     * @param out output stream.
     * @param commandName command token.
     * @param fileNames file names from public cleanup result.
     * @param namePrefix category marker.
     */
    private static void renderFileNames(
            final PrintWriter out,
            final String commandName,
            final List<String> fileNames,
            final String namePrefix) {
        out.println(commandName + ": " + namePrefix + "-count=" + fileNames.size());
        if (!fileNames.isEmpty()) {
            out.println(commandName + ": " + namePrefix + "s=" + fileNames);
        }
    }
}

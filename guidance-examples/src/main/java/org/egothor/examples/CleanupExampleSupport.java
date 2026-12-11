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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.resident.ResidentPersistentCleanupOptions;
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Shared setup and verification helpers for cleanup and operator-visibility examples.
 *
 * <p>The helper stays package-private so it is example-owned implementation structure rather than a
 * reusable public API. It uses only public resident kernel methods and renders stable output without
 * inspecting persistent files directly.</p>
 */
final class CleanupExampleSupport {

    private CleanupExampleSupport() {
    }

    /**
     * Applies deterministic lifecycle mutations that create cleanup candidates through public APIs.
     *
     * @param indexPath persistent example root.
     * @return deterministic lifecycle accounting for command output.
     * @throws IOException when persistent open, mutation, or commit fails.
     */
    static LifecycleExecution performLifecycleMutations(final Path indexPath) throws IOException {
        // Build and execute seeded lifecycle mutations in one open session so generation accounting is
        // deterministic before cleanup.
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                indexPath,
                PersistentExampleSupport.openOptionsForDocumentKeyLifecycle())) {
            final List<DocumentMutation> initialMutations = CleanupDryRunExampleDocuments.seededMutations();
            final IndexingResult initialIndexing = kernel.applyMutations(initialMutations);
            final long initialGeneration = kernel.commit();
            final PersistentExampleSupport.IndexingPhase initialIndexingPhase =
                    new PersistentExampleSupport.IndexingPhase(
                            initialGeneration,
                            initialIndexing.addedDocuments(),
                            initialIndexing.deletedDocuments());

            final long deleteLiveDocuments = kernel.deleteByDocumentKey(CleanupDryRunExampleDocuments.deleteTargetKey());
            final long deleteGeneration = kernel.commit();

            final IndexingResult updateResult = kernel.updateByDocumentKey(
                    CleanupDryRunExampleDocuments.updateTargetKey(),
                    CleanupDryRunExampleDocuments.replacementDocument());
            final long updateGeneration = kernel.commit();
            final PersistentExampleSupport.IndexingPhase updatePhase = new PersistentExampleSupport.IndexingPhase(
                    updateGeneration,
                    updateResult.addedDocuments(),
                    updateResult.deletedDocuments());

            return new LifecycleExecution(
                    initialIndexingPhase,
                    deleteLiveDocuments,
                    deleteGeneration,
                    updatePhase,
                    updateGeneration);
        }
    }

    /**
     * Ensures a GE7 command writes only into an example-owned scratch root.
     *
     * <p>The check only verifies that an existing directory has no entries. It does not inspect,
     * parse, classify, or infer logical state from any persistent file.</p>
     *
     * @param indexPath caller-supplied scratch root.
     * @throws IOException when the directory cannot be inspected or created.
     * @throws IllegalArgumentException if the root already contains entries.
     */
    static void ensureExampleOwnedScratchDirectory(final Path indexPath) throws IOException {
        if (Files.exists(indexPath)) {
            try (Stream<Path> entries = Files.list(indexPath)) {
                if (entries.findAny().isPresent()) {
                    throw new IllegalArgumentException(
                            "GE7 cleanup examples require an empty or missing scratch index path.");
                }
            }
        }
        PersistentExampleSupport.ensureIndexDirectory(indexPath);
    }

    /**
     * Runs persistent cleanup through the public resident kernel cleanup API.
     *
     * @param indexPath persistent example root.
     * @param options public cleanup options.
     * @return public cleanup result.
     * @throws IOException when cleanup cannot read or maintain the persistent root.
     */
    static ResidentPersistentCleanupResult performCleanup(
            final Path indexPath,
            final ResidentPersistentCleanupOptions options) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                indexPath,
                PersistentExampleSupport.openOptionsForDocumentKeyLifecycle())) {
            return kernel.cleanupPersistentStorage(options);
        }
    }

    /**
     * Runs delete-mode cleanup through the default public cleanup policy.
     *
     * @param indexPath persistent example root.
     * @return public cleanup result.
     * @throws IOException when cleanup cannot read or maintain the persistent root.
     */
    static ResidentPersistentCleanupResult performCleanup(final Path indexPath) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                indexPath,
                PersistentExampleSupport.openOptionsForDocumentKeyLifecycle())) {
            return kernel.cleanupPersistentStorage();
        }
    }

    /**
     * Render stable lifecycle summary lines shared across cleanup examples.
     *
     * @param out output stream.
     * @param commandName command output prefix.
     * @param exampleId example identifier.
     * @param execution lifecycle accounting data.
     */
    static void renderLifecycleSummary(
            final PrintWriter out,
            final String commandName,
            final String exampleId,
            final LifecycleExecution execution) {
        out.println(commandName + ": example-id=" + exampleId);
        out.println(commandName + ": fixture-set=" + CleanupDryRunExampleDocuments.fixtureSetId());
        out.println(commandName + ": lifecycle-note=delete-by-key and update-by-key are logical lifecycle operations");
        out.println(commandName + ": lifecycle-note=update is delete plus add, then reopen verification");
        out.println(commandName + ": lifecycle-note=cleanup is explicit maintenance and does not change logical state");

        out.println(commandName + ": phase=first-open");
        out.println(commandName + ": first-open-generation=" + execution.initialIndexingPhase.generation());
        out.println(commandName + ": first-open-added-documents=" + execution.initialIndexingPhase.addedDocuments());
        out.println(commandName + ": first-open-deleted-documents=" + execution.initialIndexingPhase.deletedDocuments());

        out.println(commandName + ": phase=delete-by-key");
        out.println(commandName + ": delete-live-documents=" + execution.deleteLiveDocuments);
        out.println(commandName + ": delete-generation=" + execution.deleteGeneration);

        out.println(commandName + ": phase=update-by-key");
        out.println(commandName + ": update-added-documents=" + execution.updatePhase.addedDocuments());
        out.println(commandName + ": update-deleted-documents=" + execution.updatePhase.deletedDocuments());
        out.println(commandName + ": update-generation=" + execution.updateGeneration());
    }

    /**
     * Run exact verification probes before or after cleanup to show logical search state is unchanged.
     *
     * @param out output stream.
     * @param commandName command output prefix.
     * @param indexPath index path to reopen.
     * @param prefix probe-label prefix.
     * @throws IOException when reopen/search fails.
     */
    static void renderSearchSummary(
            final PrintWriter out,
            final String commandName,
            final Path indexPath,
            final String prefix) throws IOException {
        final PersistentExampleSupport.SearchPhase deletedSearch =
                PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                        indexPath,
                        CleanupDryRunExampleDocuments.deletedTerm());
        final PersistentExampleSupport.SearchPhase replacementSearch =
                PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                        indexPath,
                        CleanupDryRunExampleDocuments.replacedTerm());
        final PersistentExampleSupport.SearchPhase staleUpdatedSearch =
                PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                        indexPath,
                        CleanupDryRunExampleDocuments.updatedTerm());
        final PersistentExampleSupport.SearchPhase retainedSearch =
                PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                        indexPath,
                        CleanupDryRunExampleDocuments.retainedTerm());

        SearchHitRenderer.renderSearchPhaseOutput(
                out,
                commandName,
                prefix + "-delete-term",
                deletedSearch,
                true);
        SearchHitRenderer.renderSearchPhaseOutput(
                out,
                commandName,
                prefix + "-updated-replaced-term",
                replacementSearch,
                true);
        SearchHitRenderer.renderSearchPhaseOutput(
                out,
                commandName,
                prefix + "-updated-old-term",
                staleUpdatedSearch,
                true);
        SearchHitRenderer.renderSearchPhaseOutput(
                out,
                commandName,
                prefix + "-retained-term",
                retainedSearch,
                true);
    }

    /**
     * Deterministic lifecycle accounting for cleanup examples.
     *
     * @param initialIndexingPhase initial add phase.
     * @param deleteLiveDocuments number of live documents affected by delete-by-key.
     * @param deleteGeneration generation after delete publication.
     * @param updatePhase update-by-key publication counters.
     * @param updateGeneration generation after update publication.
     */
    record LifecycleExecution(
            PersistentExampleSupport.IndexingPhase initialIndexingPhase,
            long deleteLiveDocuments,
            long deleteGeneration,
            PersistentExampleSupport.IndexingPhase updatePhase,
            long updateGeneration) {
    }
}

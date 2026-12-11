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
import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Demonstrates deterministic document-key lifecycle operations.
 *
 * <p>This command implements {@code GE-DOCUMENT-KEY-LIFECYCLE-001}. It intentionally shows delete,
 * update, and add-or-update through public APIs and verifies the observable state after reopening
 * the persisted index path.</p>
 */
final class DocumentKeyLifecycleCommand implements GuidanceCommand {

    /** Example identifier surfaced in output and test assertions. */
    private static final String EXAMPLE_ID_DOCUMENT_KEY_LIFECYCLE = "GE-DOCUMENT-KEY-LIFECYCLE-001";

    @Override
    public String name() {
        return GuidanceText.COMMAND_DOCUMENT_KEY_LIFECYCLE;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_DOCUMENT_KEY_LIFECYCLE;
    }

    /**
     * Run deterministic keyed lifecycle operations:
     * <ol>
     *   <li>validate {@code --index};</li>
     *   <li>index deterministic seeded fixtures and commit; retain generation metadata;</li>
     *   <li>delete one document by {@link DocumentKey};</li>
     *   <li>update one document by {@link DocumentKey};</li>
     *   <li>replace one document and add one missing key by add-or-update;</li>
     *   <li>reopen index for verification queries.</li>
     * </ol>
     *
     * <p>Delete-by-key, update-by-key, and add-or-update-by-key are represented by explicit
     * lifecycle probes because they are logical state transitions over {@code liveDocs}, not
     * in-place posting edits.</p>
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
                GuidanceText.USAGE_DOCUMENT_KEY_LIFECYCLE,
                err);
        if (indexPath == null) {
            return GuidanceCommandResult.failure("document-key-lifecycle: missing index path");
        }
        try {
            PersistentExampleSupport.ensureIndexDirectory(indexPath);
            final LifecycleExecution execution = runLifecycle(indexPath);
            out.println(name() + ": example-id=" + EXAMPLE_ID_DOCUMENT_KEY_LIFECYCLE);
            out.println(name() + ": fixture-set=" + DocumentKeyLifecycleExampleDocuments.fixtureSetId());
            out.println(name() + ": phase=first-open");
            out.println(name() + ": first-open-generation=" + execution.initialIndex().generation());
            out.println(name() + ": first-open-added-documents=" + execution.initialIndex().addedDocuments());
            out.println(name() + ": first-open-deleted-documents=" + execution.initialIndex().deletedDocuments());
            out.println(name() + ": phase=delete-by-key");
            out.println(name() + ": delete-generation=" + execution.deleteGeneration());
            out.println(name() + ": delete-live-documents=" + execution.deleteLiveDocuments());
            out.println(name() + ": phase=update-by-key");
            out.println(name() + ": update-generation=" + execution.updateGeneration());
            out.println(name() + ": update-added-documents=" + execution.updatePhase().addedDocuments());
            out.println(name() + ": update-deleted-documents=" + execution.updatePhase().deletedDocuments());
            out.println(name() + ": phase=add-or-update-by-key");
            out.println(name() + ": add-or-update-generation=" + execution.addOrUpdateGeneration());
            out.println(name() + ": add-or-update-input-documents="
                    + execution.addOrUpdateResult().inputDocumentCount());
            out.println(name() + ": add-or-update-keyed-input-documents="
                    + execution.addOrUpdateResult().keyedInputDocumentCount());
            out.println(name() + ": add-or-update-unkeyed-input-documents="
                    + execution.addOrUpdateResult().unkeyedInputDocumentCount());
            out.println(name() + ": add-or-update-replaced-keys="
                    + execution.addOrUpdateResult().replacedKeyCount());
            out.println(name() + ": add-or-update-deleted-documents="
                    + execution.addOrUpdateResult().deletedDocuments());
            out.println(name() + ": add-or-update-added-documents="
                    + execution.addOrUpdateResult().addedDocuments());
            out.println(name() + ": lifecycle-note=delete marks live/deleted state; no in-place posting mutation");
            out.println(name() + ": lifecycle-note=update is delete + add, then logical reopen verification");
            out.println(name() + ": lifecycle-note=add-or-update replaces matched keys and adds missing keys");
            out.println(name() + ": output-status=demonstration-only-not-production-evidence");

            final PersistentExampleSupport.SearchPhase deletedSearch =
                    PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                            indexPath,
                            DocumentKeyLifecycleExampleDocuments.deletedTerm());
            SearchHitRenderer.renderSearchPhaseOutput(out, name(), "post-delete-verify", deletedSearch, true);

            final PersistentExampleSupport.SearchPhase updatedSearch =
                    PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                            indexPath,
                            DocumentKeyLifecycleExampleDocuments.updatedTerm());
            SearchHitRenderer.renderSearchPhaseOutput(out, name(), "post-update-verify", updatedSearch, true);

            final PersistentExampleSupport.SearchPhase retainedSearch =
                    PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                            indexPath,
                            DocumentKeyLifecycleExampleDocuments.retainedTerm());
            SearchHitRenderer.renderSearchPhaseOutput(out, name(), "post-retained-verify", retainedSearch, true);

            final PersistentExampleSupport.SearchPhase addOrUpdateOriginalSearch =
                    PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                            indexPath,
                            DocumentKeyLifecycleExampleDocuments.addOrUpdateOriginalTerm());
            SearchHitRenderer.renderSearchPhaseOutput(
                    out,
                    name(),
                    "post-add-or-update-original-verify",
                    addOrUpdateOriginalSearch,
                    true);

            final PersistentExampleSupport.SearchPhase addOrUpdateReplacedSearch =
                    PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                            indexPath,
                            DocumentKeyLifecycleExampleDocuments.addOrUpdateReplacedTerm());
            SearchHitRenderer.renderSearchPhaseOutput(
                    out,
                    name(),
                    "post-add-or-update-replaced-verify",
                    addOrUpdateReplacedSearch,
                    true);

            final PersistentExampleSupport.SearchPhase addOrUpdateAddedSearch =
                    PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(
                            indexPath,
                            DocumentKeyLifecycleExampleDocuments.addOrUpdateAddedTerm());
            SearchHitRenderer.renderSearchPhaseOutput(
                    out,
                    name(),
                    "post-add-or-update-added-verify",
                    addOrUpdateAddedSearch,
                    true);

            return GuidanceCommandResult.success("document-key-lifecycle");
        } catch (final IOException exception) {
            err.println("document-key-lifecycle failed: " + exception.getClass().getSimpleName());
            return GuidanceCommandResult.failure("document-key-lifecycle: io-failure");
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println("document-key-lifecycle failed: invalid arguments.");
            return GuidanceCommandResult.failure("document-key-lifecycle: invalid-arguments");
        }
    }

    private static LifecycleExecution runLifecycle(final Path indexPath) throws IOException {
        // Apply deterministic lifecycle transitions in one committed open session.
        // Mutation, delete, and update remain in a single closeable kernel lifecycle so generation
        // checkpoints are stable and reopen checks happen on a separate search phase.
        final DocumentKey deleteTargetKey = DocumentKeyLifecycleExampleDocuments.deleteTargetKey();
        final DocumentKey updateTargetKey = DocumentKeyLifecycleExampleDocuments.updateTargetKey();
        // Keep lifecycle transitions in one closeable kernel session, then verify via reopen in
        // subsequent search helpers for persistent behavior checks.
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                indexPath,
                PersistentExampleSupport.openOptionsForDocumentKeyLifecycle())) {
            final List<DocumentMutation> initialMutations =
                    new ArrayList<>(DocumentKeyLifecycleExampleDocuments.seededMutations());
            final IndexingResult initialIndexing = kernel.applyMutations(initialMutations);
            final long initialGeneration = kernel.commit();
            final PersistentExampleSupport.IndexingPhase initialIndexingPhase = new PersistentExampleSupport.IndexingPhase(
                    initialGeneration,
                    initialIndexing.addedDocuments(),
                    initialIndexing.deletedDocuments());

            final long deleteLiveDocuments = kernel.deleteByDocumentKey(deleteTargetKey);
            final long deleteGeneration = kernel.activeManifest().generation().value();

            final long deleteRepeat = kernel.deleteByDocumentKey(deleteTargetKey);
            if (deleteRepeat != 0L) {
                throw new IllegalStateException("Delete-by-key should be idempotent after first deletion.");
            }
            final IndexingResult updateIndexing = kernel.updateByDocumentKey(updateTargetKey,
                    DocumentKeyLifecycleExampleDocuments.replacementDocument());
            final long updateGeneration = kernel.activeManifest().generation().value();

            final List<DocumentInput> addOrUpdateDocuments =
                    DocumentKeyLifecycleExampleDocuments.addOrUpdateDocuments();
            final DocumentKeyAddOrUpdateResult addOrUpdateResult =
                    kernel.addOrUpdateDocumentsByDocumentKey(addOrUpdateDocuments);
            final long addOrUpdateGeneration = kernel.activeManifest().generation().value();

            return new LifecycleExecution(
                    initialIndexingPhase,
                    deleteLiveDocuments,
                    deleteGeneration,
                    new PersistentExampleSupport.IndexingPhase(
                            updateGeneration,
                            updateIndexing.addedDocuments(),
                            updateIndexing.deletedDocuments()),
                    updateGeneration,
                    addOrUpdateResult,
                    addOrUpdateGeneration);
        }
    }

    /**
     * Captures lifecycle counts and generation checkpoints for deterministic assertions.
     */
    private static record LifecycleExecution(
            PersistentExampleSupport.IndexingPhase initialIndex,
            long deleteLiveDocuments,
            long deleteGeneration,
            PersistentExampleSupport.IndexingPhase updatePhase,
            long updateGeneration,
            DocumentKeyAddOrUpdateResult addOrUpdateResult,
            long addOrUpdateGeneration) {
    }
}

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
import org.egothor.kernel.resident.ResidentDiagnosticsSnapshot;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Demonstrates bounded operator diagnostics through the public resident diagnostics snapshot.
 *
 * <p>This command implements {@code GE-OPERATOR-DIAGNOSTICS-001}. It renders aggregate public
 * diagnostics only; it does not expose physical document identity, parse persistent files, or
 * present diagnostics as production qualification or filesystem validation proof.</p>
 */
final class DiagnosticsCommand implements GuidanceCommand {

    /** Example identifier surfaced in deterministic status and assertions. */
    private static final String EXAMPLE_ID_OPERATOR_DIAGNOSTICS = "GE-OPERATOR-DIAGNOSTICS-001";

    @Override
    public String name() {
        return GuidanceText.COMMAND_DIAGNOSTICS;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_DIAGNOSTICS;
    }

    /**
     * Creates a deterministic persistent index and renders public aggregate diagnostics.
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
                GuidanceText.USAGE_DIAGNOSTICS,
                err);
        if (indexPath == null) {
            return GuidanceCommandResult.failure("diagnostics: missing index path");
        }
        try {
            CleanupExampleSupport.ensureExampleOwnedScratchDirectory(indexPath);
            CleanupExampleSupport.performLifecycleMutations(indexPath);
            final ResidentDiagnosticsSnapshot diagnostics = readDiagnostics(indexPath);
            renderDiagnostics(out, diagnostics);
            return GuidanceCommandResult.success("diagnostics");
        } catch (final IOException exception) {
            err.println("diagnostics failed: " + exception.getClass().getSimpleName());
            return GuidanceCommandResult.failure("diagnostics: io-failure");
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println("diagnostics failed: invalid arguments.");
            return GuidanceCommandResult.failure("diagnostics: invalid-arguments");
        }
    }

    private static ResidentDiagnosticsSnapshot readDiagnostics(final Path indexPath) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                indexPath,
                PersistentExampleSupport.openOptionsForDocumentKeyLifecycle())) {
            return kernel.diagnostics();
        }
    }

    private static void renderDiagnostics(
            final PrintWriter out,
            final ResidentDiagnosticsSnapshot diagnostics) {
        final ResidentDiagnosticsSnapshot.ManifestDiagnostics manifest = diagnostics.manifest();
        final ResidentDiagnosticsSnapshot.QueryDiagnostics query = diagnostics.query();
        final ResidentDiagnosticsSnapshot.StorageDiagnostics storage = diagnostics.storage();
        final ResidentDiagnosticsSnapshot.DynamizationDiagnostics dynamization = diagnostics.dynamization();

        out.println("diagnostics: example-id=" + EXAMPLE_ID_OPERATOR_DIAGNOSTICS);
        out.println("diagnostics: fixture-set=" + CleanupDryRunExampleDocuments.fixtureSetId());
        out.println("diagnostics: source=public ResidentTankerKernel diagnostics snapshot");
        out.println("diagnostics: diagnostics-note=operator-facing aggregate diagnostics");
        out.println("diagnostics: diagnostics-note=not production qualification evidence or filesystem validation proof");
        out.println("diagnostics: evidence-note=demonstration-only programmer documentation; not production evidence");
        out.println("diagnostics: persistent=" + manifest.persistent());
        out.println("diagnostics: lifecycle-mode=" + manifest.lifecycleMode());
        out.println("diagnostics: manifest-generation=" + manifest.generation());
        out.println("diagnostics: active-barrel-count=" + manifest.activeBarrelCount());
        out.println("diagnostics: live-document-count=" + manifest.liveDocumentCount());
        out.println("diagnostics: deleted-document-count=" + manifest.deletedDocumentCount());
        out.println("diagnostics: pinned-reader-snapshot-count=" + manifest.pinnedReaderSnapshotCount());
        out.println("diagnostics: query-fan-out-over-active-barrels=" + query.fanOutOverActiveBarrels());
        out.println("diagnostics: query-numeric-field-term-key-lookup=" + query.numericFieldTermKeyLookup());
        out.println("diagnostics: query-requires-lexicon-lookup=" + query.requiresLexiconLookup());
        out.println("diagnostics: query-live-docs-filtering=" + query.liveDocsFiltering());
        out.println("diagnostics: query-batch-size=" + query.batchSize());
        out.println("diagnostics: unsupported-query-root-count=" + query.unsupportedQueryRoots().size());
        out.println("diagnostics: storage-layout-mode=" + storage.layoutMode());
        out.println("diagnostics: compact-storage-implemented=" + storage.compactStorageImplemented());
        out.println("diagnostics: aligned-storage-implemented=" + storage.alignedStorageImplemented());
        out.println("diagnostics: total-page-count=" + storage.totalPageCount());
        out.println("diagnostics: total-slice-count=" + storage.totalSliceCount());
        out.println("diagnostics: total-payload-bytes=" + storage.totalPayloadBytes());
        out.println("diagnostics: total-used-bytes=" + storage.totalUsedBytes());
        out.println("diagnostics: total-free-bytes=" + storage.totalFreeBytes());
        out.println("diagnostics: replacement-publication-implemented="
                + dynamization.replacementPublicationImplemented());
        out.println("diagnostics: zero-live-retirement-implemented="
                + dynamization.zeroLiveRetirementImplemented());
        out.println("diagnostics: diagnostic-message-count=" + diagnostics.messages().size());
    }
}

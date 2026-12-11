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
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.query.SearchQueryDiagnostic;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.resident.ResidentPersistentCleanupOptions;
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Demonstrates bounded failure diagnostics through public example and facade APIs.
 *
 * <p>This command implements {@code GE-FAILURE-DIAGNOSTICS-001}. It intentionally exercises fixed
 * failure scenarios and renders only stable, sanitized status fields. It does not inspect
 * persistent files, expose physical document identity, repair state, or produce production
 * diagnostic evidence.</p>
 */
final class FailureDiagnosticsCommand implements GuidanceCommand {

    /** Example identifier surfaced in deterministic status and assertions. */
    private static final String EXAMPLE_ID_FAILURE_DIAGNOSTICS = "GE-FAILURE-DIAGNOSTICS-001";
    /** Fixture identifier for this command's fixed failure scenario bundle. */
    private static final String FIXTURE_SET_ID = "ge8-failure-diagnostics-v1";
    /** Fixed unsupported query expression already covered by public query diagnostics. */
    private static final String UNSUPPORTED_QUERY = "alpha*beta";
    /** Deterministic missing key used only for fail-closed mutation diagnostics. */
    private static final String MISSING_KEY_VALUE = "ge8-missing-document-key";

    @Override
    public String name() {
        return GuidanceText.COMMAND_FAILURE_DIAGNOSTICS;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_FAILURE_DIAGNOSTICS;
    }

    /**
     * Execute the controlled GE8 failure diagnostic scenarios.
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
                GuidanceText.USAGE_FAILURE_DIAGNOSTICS,
                err);
        if (indexPath == null) {
            return GuidanceCommandResult.failure("failure-diagnostics: missing index path");
        }
        try {
            ensureExampleOwnedScratchDirectory(indexPath);
            renderHeader(out);
            renderUnsupportedQueryScenario(out, indexPath.resolve("unsupported-query"));
            renderInvalidStructuredInputScenario(out, indexPath.resolve("invalid-structured-input.tsv"));
            renderMissingKeyMutationScenario(out, indexPath.resolve("missing-key-mutation"));
            renderInvalidOpenPathScenario(out, indexPath.resolve("invalid-open-path"));
            renderCleanupDiagnosticsScenario(out, indexPath.resolve("cleanup-dry-run"));
            return GuidanceCommandResult.success("failure-diagnostics");
        } catch (final IOException exception) {
            err.println("failure-diagnostics failed: " + exception.getClass().getSimpleName());
            return GuidanceCommandResult.failure("failure-diagnostics: io-failure");
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println("failure-diagnostics failed: invalid arguments or non-empty scratch path.");
            return GuidanceCommandResult.failure("failure-diagnostics: invalid-arguments");
        }
    }

    private static void renderHeader(final PrintWriter out) {
        out.println("failure-diagnostics: example-id=" + EXAMPLE_ID_FAILURE_DIAGNOSTICS);
        out.println("failure-diagnostics: fixture-set=" + FIXTURE_SET_ID);
        out.println("failure-diagnostics: output-status=demonstration-only-not-production-evidence");
        out.println("failure-diagnostics: safety-note=fail-closed diagnostics; no repair, rollback, or active-state discovery");
        out.println("failure-diagnostics: safety-note=bounded output omits absolute paths and physical document identity");
    }

    private static void renderUnsupportedQueryScenario(
            final PrintWriter out,
            final Path scenarioPath) throws IOException {
        PersistentExampleSupport.ensureIndexDirectory(scenarioPath);
        final PersistentExampleSupport.IndexingPhase indexingPhase =
                PersistentExampleSupport.indexSearchExamplesAndClose(
                        scenarioPath,
                        SearchExampleDocuments.mutations());
        final PersistentExampleSupport.FailedQueryPhase failedQueryPhase =
                PersistentExampleSupport.reopenAndCaptureFailedQuery(
                        scenarioPath,
                        UNSUPPORTED_QUERY,
                        PersistentExampleSupport.recoveringSearchExampleOptions());

        out.println("failure-diagnostics: scenario=unsupported-query");
        out.println("failure-diagnostics: scenario-status=failed-closed");
        out.println("failure-diagnostics: public-api=UnsupportedQueryException.diagnostics");
        out.println("failure-diagnostics: indexed-documents=" + indexingPhase.addedDocuments());
        out.println("failure-diagnostics: query-expression=" + failedQueryPhase.queryExpression());
        out.println("failure-diagnostics: exception-class=" + failedQueryPhase.exceptionClassName());
        out.println("failure-diagnostics: query-diagnostic-count="
                + failedQueryPhase.diagnostics().queryDiagnostics().size());
        out.println("failure-diagnostics: prefix-diagnostic-count="
                + failedQueryPhase.diagnostics().prefixExpansions().size());
        for (int index = 0; index < failedQueryPhase.diagnostics().queryDiagnostics().size(); index++) {
            final SearchQueryDiagnostic diagnostic = failedQueryPhase.diagnostics().queryDiagnostics().get(index);
            out.println("failure-diagnostics-query-diagnostic[" + index + "]: code=" + diagnostic.code()
                    + ", severity=" + diagnostic.severity());
        }
    }

    private static void renderInvalidStructuredInputScenario(
            final PrintWriter out,
            final Path invalidInputPath) throws IOException {
        Files.writeString(invalidInputPath, "external-001\t\t\tstructured body\n", StandardCharsets.UTF_8);

        out.println("failure-diagnostics: scenario=invalid-structured-input");
        out.println("failure-diagnostics: input-format=" + GuidanceUserDataInputLoader.INPUT_FORMAT_ID);
        try {
            GuidanceUserDataInputLoader.load(invalidInputPath);
            out.println("failure-diagnostics: invalid-input-status=unexpectedly-accepted");
        } catch (final IllegalArgumentException illegalArgumentException) {
            out.println("failure-diagnostics: invalid-input-status=rejected");
            out.println("failure-diagnostics: exception-class="
                    + illegalArgumentException.getClass().getSimpleName());
            out.println("failure-diagnostics: diagnostic=structured input requires a document key or metadata");
            out.println("failure-diagnostics: raw-input-rendered=false");
        }
    }

    private static void renderMissingKeyMutationScenario(
            final PrintWriter out,
            final Path scenarioPath) throws IOException {
        PersistentExampleSupport.ensureIndexDirectory(scenarioPath);
        CleanupExampleSupport.performLifecycleMutations(scenarioPath);
        final long deletedDocuments;
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                scenarioPath,
                PersistentExampleSupport.openOptionsForDocumentKeyLifecycle())) {
            deletedDocuments = kernel.deleteByDocumentKey(missingDocumentKey());
        }

        out.println("failure-diagnostics: scenario=missing-key-mutation");
        out.println("failure-diagnostics: public-api=deleteByDocumentKey");
        out.println("failure-diagnostics: missing-key-status=not-found-no-mutation");
        out.println("failure-diagnostics: deleted-live-documents=" + deletedDocuments);
        out.println("failure-diagnostics: diagnostic=missing key is handled without physical identity exposure");
    }

    private static void renderInvalidOpenPathScenario(
            final PrintWriter out,
            final Path invalidOpenPath) throws IOException {
        Files.writeString(invalidOpenPath, "not a directory\n", StandardCharsets.UTF_8);

        out.println("failure-diagnostics: scenario=invalid-open-path");
        try {
            try (ResidentTankerKernel ignored = ResidentTankerKernel.openPersistent(
                    invalidOpenPath,
                    PersistentExampleSupport.openOptionsForDocumentKeyLifecycle())) {
                ignored.diagnostics();
                out.println("failure-diagnostics: invalid-open-status=unexpectedly-opened");
            }
        } catch (final IOException | IllegalArgumentException exception) {
            out.println("failure-diagnostics: invalid-open-status=rejected");
            out.println("failure-diagnostics: exception-class=" + exception.getClass().getSimpleName());
            out.println("failure-diagnostics: diagnostic=open failure is reported without printing the host path");
        }
    }

    private static void renderCleanupDiagnosticsScenario(
            final PrintWriter out,
            final Path scenarioPath) throws IOException {
        PersistentExampleSupport.ensureIndexDirectory(scenarioPath);
        CleanupExampleSupport.performLifecycleMutations(scenarioPath);
        final ResidentPersistentCleanupResult cleanupResult = CleanupExampleSupport.performCleanup(
                scenarioPath,
                ResidentPersistentCleanupOptions.dryRunDefaults());

        out.println("failure-diagnostics: scenario=cleanup-dry-run-diagnostics");
        out.println("failure-diagnostics: public-api=cleanupPersistentStorage(dryRunDefaults)");
        out.println("failure-diagnostics: cleanup-dry-run=" + cleanupResult.dryRun());
        out.println("failure-diagnostics: cleanup-obsolete-candidates=" + cleanupResult.obsoleteCandidateCount());
        out.println("failure-diagnostics: cleanup-failed-delete-count=" + cleanupResult.failedDeleteCount());
        out.println("failure-diagnostics: cleanup-retry-candidate-count=" + cleanupResult.retryCandidateCount());
        out.println("failure-diagnostics: diagnostic=cleanup diagnostics are maintenance visibility, not repair proof");
    }

    private static void ensureExampleOwnedScratchDirectory(final Path indexPath) throws IOException {
        if (Files.exists(indexPath)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(indexPath)) {
                if (entries.iterator().hasNext()) {
                    throw new IllegalArgumentException(
                            "GE8 failure diagnostics require an empty or missing scratch index path.");
                }
            }
        }
        PersistentExampleSupport.ensureIndexDirectory(indexPath);
    }

    private static DocumentKey missingDocumentKey() {
        final byte[] normalized = MISSING_KEY_VALUE.getBytes(StandardCharsets.UTF_8);
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(PersistentExampleSupport.KEY_POLICY_ID, normalized);
        final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        final TermHash keyHash = hashFunction.hash(
                PersistentExampleSupport.KEY_HASH_ANCHOR,
                preimage,
                0,
                preimage.length);
        return DocumentKey.of(PersistentExampleSupport.KEY_POLICY_ID, normalized, keyHash);
    }
}

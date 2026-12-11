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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integration-style regression coverage for the cleanup dry-run guidance example.
 *
 * <p>TempDir-backed paths keep maintenance checks deterministic and ensure no absolute host paths
 * leak into normal assertion text.</p>
 */
final class GuidanceExamplesCleanupDryRunCommandTest {

    /**
     * Validate lifecycle mutation, dry-run maintenance, and post-cleanup search invariance.
     *
     * <p>The test intentionally checks both status messaging and query probes so it can be copied as a
     * compact repro transcript.</p>
     */
    @Test
    void cleanupDryRunCommandClassifiesCandidatesAndPreservesLogicalSearchState(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("guidance-examples-cleanup-dry-run");
        final CommandExecutionResult result = execute(
                "cleanup-dry-run",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.out().contains("GE-CLEANUP-DRY-RUN-001"));
        assertTrue(result.out().contains("cleanup-dry-run: example-id=GE-CLEANUP-DRY-RUN-001"));
        assertTrue(result.out().contains("cleanup-dry-run: phase=first-open"));
        assertTrue(result.out().contains("cleanup-dry-run: phase=delete-by-key"));
        assertTrue(result.out().contains("cleanup-dry-run: phase=update-by-key"));
        assertTrue(result.out().contains("cleanup-dry-run: phase=pre-cleanup-delete-term"));
        assertTrue(result.out().contains("cleanup-dry-run: phase=pre-cleanup-updated-old-term"));
        assertTrue(result.out().contains("cleanup-dry-run: phase=post-cleanup-delete-term"));
        assertTrue(result.out().contains("cleanup-dry-run: phase=post-cleanup-updated-old-term"));

        assertTrue(result.out().contains("cleanup-dry-run: phase=cleanup-dry-run"));
        assertTrue(result.out().contains("cleanup-dry-run: maintenance-note=explicit maintenance"));
        assertTrue(result.out().contains("cleanup-dry-run: maintenance-note=explicit storage maintenance"));
        assertTrue(result.out().contains("cleanup-dry-run: maintenance-note=cleanup is not active-state discovery"));
        assertTrue(result.out().contains("cleanup-dry-run: maintenance-note=dry-run does not delete files"));
        assertTrue(result.out().contains("cleanup-dry-run: evidence-note=demonstration-only programmer documentation"));
        assertTrue(result.out().contains("cleanup-dry-run: dry-run=true"));
        assertTrue(result.out().contains("cleanup-dry-run: cleanup-mode=dry-run"));

        assertTrue(result.out().contains("query-term=cleanup-delete-token"));
        assertTrue(result.out().contains("query-term=cleanup-replaced-token"));
        assertTrue(result.out().contains("query-term=cleanup-update-token"));
        assertTrue(result.out().contains("query-term=cleanup-retained-token"));

        assertTrue(result.out().contains("phase=pre-cleanup-retained-term"));
        assertTrue(result.out().contains("phase=post-cleanup-retained-term"));

        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(prohibitedInternalTerm()));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(result.out().contains("org.egothor"));
        assertFalse(result.out().contains(indexPath.toAbsolutePath().toString()));
        assertTrue(result.err().isEmpty());
    }

    /**
     * Validate delete-mode cleanup uses public maintenance APIs and preserves logical search state.
     */
    @Test
    void cleanupExecuteCommandDeletesEligibleCandidatesAndPreservesLogicalSearchState(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("guidance-examples-cleanup-execute");
        final CommandExecutionResult result = execute(
                "cleanup-execute",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.out().contains("cleanup-execute: example-id=GE-CLEANUP-EXECUTE-001"));
        assertTrue(result.out().contains("cleanup-execute: fixture-set=cleanup-dry-run-v1"));
        assertTrue(result.out().contains("cleanup-execute: phase=cleanup-execution"));
        assertTrue(result.out().contains("cleanup-execute: cleanup-mode=delete"));
        assertTrue(result.out().contains("cleanup-execute: dry-run=false"));
        assertTrue(result.out().contains("cleanup-execute: deleted-candidates=1"));
        assertTrue(result.out().contains("cleanup-execute: failed-delete-count=0"));
        assertTrue(result.out().contains("cleanup-execute: retry-candidate-count=0"));
        assertTrue(result.out().contains("cleanup-execute: maintenance-note=cleanup is not active-state discovery"));
        assertTrue(result.out().contains("cleanup-execute: evidence-note=demonstration-only programmer documentation"));
        assertTrue(result.out().contains("cleanup-execute: phase=pre-cleanup-retained-term"));
        assertTrue(result.out().contains("cleanup-execute: phase=post-cleanup-retained-term"));
        assertTrue(result.out().contains("cleanup-execute: phase=post-cleanup-updated-old-term"));
        assertTrue(result.out().contains("cleanup-execute: exact-hits=0"));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(prohibitedInternalTerm()));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(result.out().contains("org.egothor"));
        assertFalse(result.out().contains(indexPath.toAbsolutePath().toString()));
        assertTrue(result.err().isEmpty());
    }

    /**
     * Validate storage visibility is rendered from public cleanup result fields only.
     */
    @Test
    void storageReportCommandRendersPublicCleanupVisibilityWithoutProductionClaims(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("guidance-examples-storage-report");
        final CommandExecutionResult result = execute(
                "storage-report",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.out().contains("storage-report: example-id=GE-STORAGE-REPORT-001"));
        assertTrue(result.out().contains("storage-report: source=public cleanup dry-run result"));
        assertTrue(result.out().contains("storage-report: visibility-note=operator visibility from public cleanup result only"));
        assertTrue(result.out().contains("storage-report: visibility-note=not active-state discovery, repair, rollback, or commit"));
        assertTrue(result.out().contains("storage-report: evidence-note=demonstration-only programmer documentation"));
        assertTrue(result.out().contains("storage-report: evidence-note=not storage-overhead evidence or capacity-planning proof"));
        assertTrue(result.out().contains("storage-report: dry-run=true"));
        assertTrue(result.out().contains("storage-report: retained-file-count="));
        assertTrue(result.out().contains("storage-report: obsolete-candidates=1"));
        assertTrue(result.out().contains("storage-report: bytes-retained="));
        assertTrue(result.out().contains("storage-report: bytes-deleted=0"));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(prohibitedInternalTerm()));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(result.out().contains("org.egothor"));
        assertFalse(result.out().contains(indexPath.toAbsolutePath().toString()));
        assertTrue(result.err().isEmpty());
    }

    /**
     * Validate public resident diagnostics are rendered as aggregate operator-facing output.
     */
    @Test
    void diagnosticsCommandRendersPublicAggregateSnapshotWithoutPhysicalIdentity(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("guidance-examples-diagnostics");
        final CommandExecutionResult result = execute(
                "diagnostics",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.out().contains("diagnostics: example-id=GE-OPERATOR-DIAGNOSTICS-001"));
        assertTrue(result.out().contains("diagnostics: source=public ResidentTankerKernel diagnostics snapshot"));
        assertTrue(result.out().contains("diagnostics: diagnostics-note=operator-facing aggregate diagnostics"));
        assertTrue(result.out().contains("diagnostics: diagnostics-note=not production qualification evidence"));
        assertTrue(result.out().contains("diagnostics: evidence-note=demonstration-only programmer documentation"));
        assertTrue(result.out().contains("diagnostics: persistent=true"));
        assertTrue(result.out().contains("diagnostics: lifecycle-mode=persistent"));
        assertTrue(result.out().contains("diagnostics: manifest-generation=3"));
        assertTrue(result.out().contains("diagnostics: active-barrel-count=2"));
        assertTrue(result.out().contains("diagnostics: live-document-count=2"));
        assertTrue(result.out().contains("diagnostics: deleted-document-count=0"));
        assertTrue(result.out().contains("diagnostics: query-live-docs-filtering=true"));
        assertTrue(result.out().contains("diagnostics: storage-layout-mode=resident-pack7-v0"));
        assertTrue(result.out().contains("diagnostics: compact-storage-implemented=true"));
        assertTrue(result.out().contains("diagnostics: diagnostic-message-count="));
        assertFalse(result.out().contains("barrel-id"));
        assertFalse(result.out().contains("localDocId"));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(prohibitedInternalTerm()));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(result.out().contains("org.egothor"));
        assertFalse(result.out().contains(indexPath.toAbsolutePath().toString()));
        assertTrue(result.err().isEmpty());
    }

    private static CommandExecutionResult execute(final String... args) {
        final ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        final PrintWriter out = new PrintWriter(new OutputStreamWriter(outBytes, StandardCharsets.UTF_8), true);
        final PrintWriter err = new PrintWriter(new OutputStreamWriter(errBytes, StandardCharsets.UTF_8), true);

        final int status = GuidanceExamplesMain.run(args, out, err);
        out.flush();
        err.flush();

        return new CommandExecutionResult(
                status,
                outBytes.toString(StandardCharsets.UTF_8),
                errBytes.toString(StandardCharsets.UTF_8));
    }

    private static String prohibitedInternalTerm() {
        return "d" + "e" + "l" + "t" + "a";
    }

    private record CommandExecutionResult(int status, String out, String err) {
    }
}

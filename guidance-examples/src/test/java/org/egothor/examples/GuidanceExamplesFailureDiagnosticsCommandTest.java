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
 * Deterministic GE8 coverage for dedicated failure and diagnostics examples.
 */
final class GuidanceExamplesFailureDiagnosticsCommandTest {

    @Test
    void failureDiagnosticsCommandRunsControlledPublicFailureScenarios(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("guidance-examples-failure-diagnostics");
        final CommandExecutionResult result = execute(
                "failure-diagnostics",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("failure-diagnostics: example-id=GE-FAILURE-DIAGNOSTICS-001"));
        assertTrue(result.out().contains("failure-diagnostics: fixture-set=ge8-failure-diagnostics-v1"));
        assertTrue(result.out().contains("output-status=demonstration-only-not-production-evidence"));
        assertTrue(result.out().contains("safety-note=fail-closed diagnostics; no repair, rollback, or active-state discovery"));

        assertTrue(result.out().contains("failure-diagnostics: scenario=unsupported-query"));
        assertTrue(result.out().contains("failure-diagnostics: query-expression=alpha*beta"));
        assertTrue(result.out().contains("failure-diagnostics: exception-class=UnsupportedQueryException"));
        assertTrue(result.out().contains("code=WILDCARD_UNSUPPORTED"));

        assertTrue(result.out().contains("failure-diagnostics: scenario=invalid-structured-input"));
        assertTrue(result.out().contains("failure-diagnostics: invalid-input-status=rejected"));
        assertTrue(result.out().contains("failure-diagnostics: raw-input-rendered=false"));

        assertTrue(result.out().contains("failure-diagnostics: scenario=missing-key-mutation"));
        assertTrue(result.out().contains("failure-diagnostics: missing-key-status=not-found-no-mutation"));
        assertTrue(result.out().contains("failure-diagnostics: deleted-live-documents=0"));

        assertTrue(result.out().contains("failure-diagnostics: scenario=invalid-open-path"));
        assertTrue(result.out().contains("failure-diagnostics: invalid-open-status=rejected"));
        assertTrue(result.out().contains("failure-diagnostics: diagnostic=open failure is reported without printing the host path"));

        assertTrue(result.out().contains("failure-diagnostics: scenario=cleanup-dry-run-diagnostics"));
        assertTrue(result.out().contains("failure-diagnostics: cleanup-dry-run=true"));
        assertTrue(result.out().contains("failure-diagnostics: cleanup-obsolete-candidates=1"));
        assertTrue(result.out().contains("failure-diagnostics: cleanup-failed-delete-count=0"));
        assertTrue(result.out().contains("failure-diagnostics: cleanup-retry-candidate-count=0"));

        assertSafeOutput(result.out(), tempDir);
    }

    @Test
    void failureDiagnosticsCommandRejectsMalformedArguments() {
        final CommandExecutionResult result = execute("failure-diagnostics", "--index");

        assertEquals(1, result.status());
        assertTrue(result.err().contains(GuidanceText.USAGE_FAILURE_DIAGNOSTICS));
        assertTrue(result.out().isEmpty());
    }

    @Test
    void failureDiagnosticsCommandRejectsNonEmptyScratchPath(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("guidance-examples-failure-diagnostics");
        java.nio.file.Files.createDirectories(indexPath);
        java.nio.file.Files.writeString(
                indexPath.resolve("existing.txt"),
                "existing data\n",
                StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "failure-diagnostics",
                "--index",
                indexPath.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains("invalid arguments or non-empty scratch path"));
        assertTrue(result.out().isEmpty());
        assertFalse(result.err().contains(tempDir.toAbsolutePath().toString()));
    }

    private static void assertSafeOutput(final String output, final Path tempDir) {
        final String lowerOutput = output.toLowerCase(Locale.ROOT);
        assertFalse(lowerOutput.contains(prohibitedInternalTerm()));
        assertFalse(lowerOutput.contains("internal."));
        assertFalse(output.contains("org.egothor"));
        assertFalse(output.contains(tempDir.toAbsolutePath().toString()));
        assertFalse(output.contains("localDocId"));
        assertFalse(output.contains("barrel-id"));
        assertFalse(output.contains("external-001"));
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

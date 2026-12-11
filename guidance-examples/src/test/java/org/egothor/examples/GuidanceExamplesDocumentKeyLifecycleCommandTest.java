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
 * Integration-style regression coverage for the document-key lifecycle guidance example.
 *
 * <p>Using {@link TempDir} keeps this test independent of host paths while still proving
 * persistent reopen semantics across a command-level workflow.</p>
 */
final class GuidanceExamplesDocumentKeyLifecycleCommandTest {

    /**
     * Validate deterministic delete, update, and add-or-update behavior by output markers and
     * search probes.
     *
     * <p>Assertions intentionally check both lifecycle counters and exact-term probes to make this
     * test a practical bug-report reproduction template.</p>
     */
    @Test
    void documentKeyLifecycleCommandDeletesAndUpdatesByDocumentKeyAndReopens(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("guidance-examples-key-lifecycle");
        final CommandExecutionResult result = execute(
                "document-key-lifecycle",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.out().contains("GE-DOCUMENT-KEY-LIFECYCLE-001"));
        assertTrue(result.out().contains("phase=first-open"));
        assertTrue(result.out().contains("phase=delete-by-key"));
        assertTrue(result.out().contains("phase=update-by-key"));
        assertTrue(result.out().contains("phase=add-or-update-by-key"));
        assertTrue(result.out().contains("phase=post-delete-verify"));
        assertTrue(result.out().contains("phase=post-update-verify"));
        assertTrue(result.out().contains("phase=post-retained-verify"));
        assertTrue(result.out().contains("phase=post-add-or-update-original-verify"));
        assertTrue(result.out().contains("phase=post-add-or-update-replaced-verify"));
        assertTrue(result.out().contains("phase=post-add-or-update-added-verify"));
        assertPhaseHasExactHits(result.out(), "post-delete-verify", 0);
        assertPhaseHasExactHits(result.out(), "post-update-verify", 1);
        assertPhaseHasExactHits(result.out(), "post-retained-verify", 1);
        assertPhaseHasExactHits(result.out(), "post-add-or-update-original-verify", 0);
        assertPhaseHasExactHits(result.out(), "post-add-or-update-replaced-verify", 1);
        assertPhaseHasExactHits(result.out(), "post-add-or-update-added-verify", 1);
        assertTrue(result.out().contains("delete-live-documents=1"));
        assertTrue(result.out().contains("update-added-documents=1"));
        assertTrue(result.out().contains("update-deleted-documents=1"));
        assertTrue(result.out().contains("add-or-update-input-documents=2"));
        assertTrue(result.out().contains("add-or-update-keyed-input-documents=2"));
        assertTrue(result.out().contains("add-or-update-unkeyed-input-documents=0"));
        assertTrue(result.out().contains("add-or-update-replaced-keys=1"));
        assertTrue(result.out().contains("add-or-update-deleted-documents=1"));
        assertTrue(result.out().contains("add-or-update-added-documents=2"));
        assertTrue(result.out().contains("query-term=" + "updatedtoken"));
        assertTrue(result.out().contains("query-term=" + "retainedtoken"));
        assertTrue(result.out().contains("query-term=" + "deletetoken"));
        assertTrue(result.out().contains("query-term=" + "addupdateoriginal"));
        assertTrue(result.out().contains("query-term=" + "addupdatereplaced"));
        assertTrue(result.out().contains("query-term=" + "addupdateadded"));
        assertTrue(result.out().contains("scenario=document-key-lifecycle"));
        assertTrue(result.out().contains("document-key-lifecycle-hit[0]"));
        assertTrue(result.out().contains("source=example-doc-lifecycle-retained"));
        assertTrue(result.out().contains("operation=add-or-update-replace"));
        assertTrue(result.out().contains("operation=add-or-update-add"));
        assertTrue(result.out().contains("document-key-lifecycle: no-hits"));
        assertFalse(result.out().contains("source=example-doc-lifecycle-delete"));
        assertFalse(result.out().contains("source=example-doc-lifecycle-add-or-update-existing"));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(prohibitedInternalTerm()));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(result.out().contains(indexPath.toAbsolutePath().toString()));
        assertTrue(result.out().contains("lifecycle-note=delete marks live/deleted state"));
        assertTrue(result.out().contains("lifecycle-note=update is delete + add"));
        assertTrue(result.out().contains(
                "lifecycle-note=add-or-update replaces matched keys and adds missing keys"));
        assertTrue(result.out().contains("output-status=demonstration-only-not-production-evidence"));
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

    private record CommandExecutionResult(int status, String out, String err) {
    }

    private static void assertPhaseHasExactHits(
            final String output,
            final String phase,
            final int expectedExactHits) {
        final String phaseMarker = "phase=" + phase;
        final int phaseStart = output.indexOf(phaseMarker);
        assertTrue(phaseStart >= 0, "Missing phase marker: " + phaseMarker);
        int nextPhaseStart = output.indexOf("phase=", phaseStart + phaseMarker.length());
        if (nextPhaseStart < 0) {
            nextPhaseStart = output.length();
        }
        final String phaseBlock = output.substring(phaseStart, nextPhaseStart);
        assertTrue(
                phaseBlock.contains("exact-hits=" + expectedExactHits),
                "Unexpected exact-hit count for phase: " + phase);
    }

    private static String prohibitedInternalTerm() {
        return new String(new char[] {'d', 'e', 'l', 't', 'a'});
    }
}

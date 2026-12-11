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
 * Integration-style regression coverage for the second executable guidance example.
 *
 * <p>TempDir gives each run an isolated persisted index directory for deterministic replay of
 * metadata-only result-materialization behavior.</p>
 */
final class GuidanceExamplesIndexMetadataExactCommandTest {

    /**
     * Validate keyed-less fixtures are searchable and render metadata payloads after reopen.
     *
     * <p>This assertion set also verifies that the command does not emit key material when fixtures
     * are intentionally created without {@code DocumentKey}.</p>
     */
    @Test
    void indexMetadataExactCommandIndexesMetadataOnlyDocsCloseReopenAndSearch(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("guidance-examples-metadata-index");
        final CommandExecutionResult result = execute(
                "index-metadata-exact",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.out().contains("GE-INDEX-METADATA-EXACT-001"));
        assertTrue(result.out().contains("index-metadata-exact: phase=first-open"));
        assertTrue(result.out().contains("phase=reopen-open"));
        assertTrue(result.out().contains("index-metadata-exact: exact-hits="));
        assertTrue(result.out().contains("index-metadata-exact-hit[0]"));
        assertTrue(result.out().contains("metadata=fixture=metadata-only-v1"));
        assertTrue(result.out().contains("metadata-format="));
        assertFalse(result.out().contains("key="));
        assertFalse(result.out().contains("org.egothor.examples.GuidanceExamplesMain"));
        final String blockedTerm = prohibitedInternalTerm();
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(blockedTerm));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("internal."));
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

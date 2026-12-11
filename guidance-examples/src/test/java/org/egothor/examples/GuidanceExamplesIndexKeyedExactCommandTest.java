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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integration-style regression coverage for the first executable guidance example.
 *
 * <p>These assertions use {@link TempDir} to exercise the full persisted index lifecycle:
 * first open/index, close, reopen, then exact query verification. TempDir keeps the filesystem
 * state isolated and automatically cleaned up.</p>
 */
final class GuidanceExamplesIndexKeyedExactCommandTest {

    /**
     * Validate a complete keyed exact flow using a fresh temp directory.
     *
     * <p>The command is invoked through {@link GuidanceExamplesMain#run} to keep the test
     * deterministic and avoid process-launch overhead.</p>
     */
    @Test
    void indexKeyedExactCommandIndexesCloseReopenAndSearch(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("guidance-examples-index");
        final CommandExecutionResult result = execute(
                "index-keyed-exact",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.out().contains("GE-INDEX-KEYED-EXACT-001"));
        assertTrue(result.out().contains("index-keyed-exact: phase=first-open"));
        assertTrue(result.out().contains("phase=reopen-open"));
        assertTrue(result.out().contains("exact-hits="));
        assertTrue(result.out().contains("index-keyed-exact-hit[0]"));
        assertTrue(result.out().contains("example-doc-001"));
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
        return new String(new char[] {'d', 'e', 'l', 't', 'a'});
    }

    private record CommandExecutionResult(int status, String out, String err) {
    }
}

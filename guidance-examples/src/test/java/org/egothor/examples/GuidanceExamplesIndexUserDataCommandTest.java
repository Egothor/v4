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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Executable structured user-data indexing example.
 */
final class GuidanceExamplesIndexUserDataCommandTest {

    @Test
    void indexUserDataCommandIndexesDefaultFixtureClosesReopensAndSearches(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("user-data-index");

        final CommandExecutionResult result = execute(
                "index-user-data",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("GE-USER-DATA-INPUT-001"));
        assertTrue(result.out().contains("input-format=guidance-user-data-v1-tab-separated"));
        assertTrue(result.out().contains("input-source=default-resource"));
        assertTrue(result.out().contains("fixture-set=ge4-user-data-records-v1"));
        assertTrue(result.out().contains("hit-detail-mode=default-fixture-materialization"));
        assertTrue(result.out().contains("input-records=3"));
        assertTrue(result.out().contains("output-status=demonstration-only-not-production-ingestion-or-evidence"));
        assertTrue(result.out().contains("query-term=structured"));
        assertTrue(result.out().contains("exact-hits="));
        assertTrue(result.out().contains("key=user:customer-note-001"));
        assertTrue(result.out().contains("metadata=source=user-data-v1"));
        assertFalse(result.out().contains(indexPath.toAbsolutePath().toString()));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(prohibitedInternalTerm()));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("internal."));
    }

    @Test
    void indexUserDataCommandAcceptsSuppliedInput(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("user-data-index");
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(
                input,
                "supplied-001\tsupplied-key-001\tsource=supplied;kind=keyed\tstructured supplied record\n",
                StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-user-data",
                "--index",
                indexPath.toString(),
                "--input",
                input.toString());

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("input-source=supplied-file"));
        assertTrue(result.out().contains("hit-detail-mode=supplied-input-redacted"));
        assertTrue(result.out().contains("input-records=1"));
        assertTrue(result.out().contains("exact-hits="));
        assertFalse(result.out().contains("supplied-key-001"));
        assertFalse(result.out().contains("metadata=source=supplied"));
        assertFalse(result.out().contains(", metadata="));
        assertFalse(result.out().contains(", key="));
        assertFalse(result.out().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void indexUserDataCommandRejectsMalformedArguments() {
        final CommandExecutionResult result = execute("index-user-data", "--input", "records.tsv");

        assertEquals(1, result.status());
        assertTrue(result.err().contains(GuidanceText.USAGE_INDEX_USER_DATA));
        assertTrue(result.out().isEmpty());
    }

    @Test
    void indexUserDataCommandRejectsInvalidInputSafely(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("user-data-index");
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(input, "external-001\t\t\tstructured body\n", StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-user-data",
                "--index",
                indexPath.toString(),
                "--input",
                input.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains("invalid structured input or index state"));
        assertTrue(result.out().isEmpty());
        assertFalse(result.err().contains(tempDir.toAbsolutePath().toString()));
    }

    private static String prohibitedInternalTerm() {
        return "d" + "e" + "l" + "t" + "a";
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
}

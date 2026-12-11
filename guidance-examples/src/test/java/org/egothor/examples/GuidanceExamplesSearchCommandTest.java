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
 * Deterministic GE5 command coverage for public search examples.
 */
final class GuidanceExamplesSearchCommandTest {

    @Test
    void searchQueryCommandRunsFixedQueryStringExample(@TempDir final Path tempDir) {
        final CommandExecutionResult result = executeSearchCommand("search-query", tempDir);

        assertSuccessfulSearchResult(result, "search-query", "GE-SEARCH-QUERY-001", "query-string", "alpha beta", 2);
        assertTrue(result.out().contains("search:alpha-beta"));
        assertTrue(result.out().contains("search:alpha-gap-beta"));
        assertFalse(result.out().contains("search:prefix-only"));
    }

    @Test
    void searchPrefixCommandRunsFixedPrefixExample(@TempDir final Path tempDir) {
        final CommandExecutionResult result = executeSearchCommand("search-prefix", tempDir);

        assertSuccessfulSearchResult(result, "search-prefix", "GE-SEARCH-PREFIX-001", "prefix", "guid", 3);
        assertTrue(result.out().contains("PrefixQuery with SearchRequest and SearchOptions"));
        assertTrue(result.out().contains("prefix-diagnostic-count=1"));
        assertTrue(result.out().contains("search:prefix-only"));
    }

    @Test
    void searchPhraseCommandRunsFixedPhraseExample(@TempDir final Path tempDir) {
        final CommandExecutionResult result = executeSearchCommand("search-phrase", tempDir);

        assertSuccessfulSearchResult(
                result,
                "search-phrase",
                "GE-SEARCH-PHRASE-001",
                "query-string-phrase",
                "\"alpha beta\"",
                1);
        assertTrue(result.out().contains("search:alpha-beta"));
        assertFalse(result.out().contains("search:alpha-gap-beta"));
    }

    @Test
    void searchProximityCommandRunsFixedBoundedProximityExample(@TempDir final Path tempDir) {
        final CommandExecutionResult result = executeSearchCommand("search-proximity", tempDir);

        assertSuccessfulSearchResult(
                result,
                "search-proximity",
                "GE-SEARCH-PROXIMITY-001",
                "query-string-proximity",
                "[alpha 1 beta]",
                2);
        assertTrue(result.out().contains("search:alpha-beta"));
        assertTrue(result.out().contains("search:alpha-gap-beta"));
    }

    @Test
    void searchScoringCommandRunsFixedScoringOptionsExample(@TempDir final Path tempDir) {
        final CommandExecutionResult result = executeSearchCommand("search-scoring", tempDir);

        assertSuccessfulSearchResult(
                result,
                "search-scoring",
                "GE-SEARCH-SCORING-001",
                "scoring-options",
                "alpha",
                2);
        assertTrue(result.out().contains("SearchOptions.withScoringOptions(ScoringOptions.bm25)"));
        assertTrue(result.out().contains("scoring-model=BM25"));
    }

    @Test
    void searchFailureDiagnosticsCommandReportsControlledUnsupportedQuery(@TempDir final Path tempDir) {
        final CommandExecutionResult result = executeSearchCommand("search-failure-diagnostics", tempDir);

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("GE-SEARCH-FAILURE-DIAGNOSTICS-001"));
        assertTrue(result.out().contains("fixture-set=ge5-search-documents-v1"));
        assertTrue(result.out().contains("query-kind=failed-query-diagnostics"));
        assertTrue(result.out().contains("query-expression=alpha*beta"));
        assertTrue(result.out().contains("failure-status=failed-closed"));
        assertTrue(result.out().contains("exception-class=UnsupportedQueryException"));
        assertTrue(result.out().contains("code=WILDCARD_UNSUPPORTED"));
        assertTrue(result.out().contains("output-status=demonstration-only-not-production-evidence"));
        assertSafeOutput(result.out(), tempDir);
    }

    @Test
    void searchCommandsRejectMalformedArguments() {
        final CommandExecutionResult result = execute("search-query", "--index");

        assertEquals(1, result.status());
        assertTrue(result.err().contains(GuidanceText.USAGE_SEARCH_QUERY));
        assertTrue(result.out().isEmpty());
    }

    private static void assertSuccessfulSearchResult(
            final CommandExecutionResult result,
            final String commandName,
            final String exampleId,
            final String queryKind,
            final String queryExpression,
            final int expectedHits) {
        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains(exampleId));
        assertTrue(result.out().contains(commandName + ": fixture-set=ge5-search-documents-v1"));
        assertTrue(result.out().contains(commandName + ": query-kind=" + queryKind));
        assertTrue(result.out().contains(commandName + ": query-expression=" + queryExpression));
        assertTrue(result.out().contains(commandName + ": total-hits=" + expectedHits));
        assertTrue(result.out().contains(commandName + ": result-count=" + expectedHits));
        assertTrue(result.out().contains(commandName + "-hit[0]"));
        assertTrue(result.out().contains("output-status=demonstration-only-not-production-evidence"));
    }

    private static CommandExecutionResult executeSearchCommand(final String commandName, final Path tempDir) {
        final Path indexPath = tempDir.resolve(commandName + "-index");
        final CommandExecutionResult result = execute(commandName, "--index", indexPath.toString());
        assertSafeOutput(result.out(), tempDir);
        return result;
    }

    private static void assertSafeOutput(final String output, final Path tempDir) {
        assertFalse(output.toLowerCase(Locale.ROOT).contains(prohibitedInternalTerm()));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(output.contains(tempDir.toAbsolutePath().toString()));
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

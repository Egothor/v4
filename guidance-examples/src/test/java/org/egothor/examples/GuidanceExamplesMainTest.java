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
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Deterministic CLI regression coverage for the guidance examples scaffold.
 *
 * <p>The tests validate executable command behavior directly through the public test seam,
 * avoiding process launch from the unit test suite.</p>
 * <p>Each assertion set is designed to be useful as a minimal bug-report reproduction script.</p>
 */
final class GuidanceExamplesMainTest {

    /**
     * Validates top-level help text and stable success path.
     */
    @Test
    void helpCommandExitsSuccessfully() {
        final CommandExecutionResult result = execute("help");

        assertEquals(0, result.status());
        assertTrue(result.out().contains("Guidance Examples CLI"));
        assertTrue(result.out().contains("help"));
        assertTrue(result.out().contains("version"));
        assertTrue(result.out().contains("catalog"));
        assertTrue(result.out().contains("Show the implemented and consolidated example catalog."));
        assertFalse(result.out().contains(deprecatedCatalogDescription()));
        assertTrue(result.out().contains("search-query"));
        assertTrue(result.out().contains("cleanup-execute"));
        assertTrue(result.out().contains("storage-report"));
        assertTrue(result.out().contains("diagnostics"));
        assertTrue(result.out().contains("document-server-docs-demo"));
        assertTrue(result.out().contains("search-prefix"));
        assertTrue(result.out().contains("search-phrase"));
        assertTrue(result.out().contains("search-proximity"));
        assertTrue(result.out().contains("search-scoring"));
        assertTrue(result.out().contains("search-failure-diagnostics"));
        assertTrue(result.out().contains("failure-diagnostics"));
        assertTrue(result.out().contains("bug-report-template"));
        assertTrue(result.err().isEmpty());
    }

    /**
     * Validates version reporting as a deterministic integration check.
     */
    @Test
    void versionCommandExitsSuccessfully() {
        final CommandExecutionResult result = execute("version");

        assertEquals(0, result.status());
        assertTrue(result.out().contains("Guidance Examples version"));
        assertTrue(result.err().isEmpty());
    }

    /**
     * Validates catalog exposure through the CLI without executing consolidated examples.
     */
    @Test
    void catalogCommandExitsSuccessfullyAndPrintsStableCatalog() throws IOException {
        final CommandExecutionResult result = execute("catalog");
        final String canonicalCatalog = readCanonicalCatalogResource();

        assertEquals(0, result.status());
        assertEquals(normalizeLineEndings(canonicalCatalog), normalizeLineEndings(result.out()));
        assertTrue(result.out().contains("# Guidance Examples catalog"));
        assertTrue(result.out().contains("GE1-CLI-SCAFFOLD"));
        assertTrue(result.out().contains("GE-INDEX-KEYED-EXACT-001"));
        assertTrue(result.out().contains("GE-INDEX-METADATA-EXACT-001"));
        assertTrue(result.out().contains("GE-DOCUMENT-KEY-LIFECYCLE-001"));
        assertTrue(result.out().contains("GE-DOCS-CORPUS-EXACT-001"));
        assertTrue(result.out().contains("GE-DOCSERVER-DOCS-DEMO-001"));
        assertTrue(result.out().contains("GE-USER-DATA-INPUT-001"));
        assertTrue(result.out().contains("GE-SEARCH-QUERY-001"));
        assertTrue(result.out().contains("GE-SEARCH-PREFIX-001"));
        assertTrue(result.out().contains("GE-SEARCH-PHRASE-001"));
        assertTrue(result.out().contains("GE-SEARCH-PROXIMITY-001"));
        assertTrue(result.out().contains("GE-SEARCH-SCORING-001"));
        assertTrue(result.out().contains("GE-SEARCH-FAILURE-DIAGNOSTICS-001"));
        assertTrue(result.out().contains("GE-CLEANUP-DRY-RUN-001"));
        assertTrue(result.out().contains("GE-CLEANUP-EXECUTE-001"));
        assertTrue(result.out().contains("GE-STORAGE-REPORT-001"));
        assertTrue(result.out().contains("GE-OPERATOR-DIAGNOSTICS-001"));
        assertTrue(result.out().contains("GE-FAILURE-DIAGNOSTICS-001"));
        assertTrue(result.out().contains("GE2-BUG-REPORT-TEMPLATE"));
        assertTrue(result.out().contains("Implemented"));
        assertTrue(result.out().contains("Production evidence status:"));
        assertTrue(result.out().contains("demonstration-only"));
        assertTrue(result.out().contains("release-readiness evidence"));
        assertFalse(result.out().contains(deprecatedStabilizationTerm()));
        assertFalse(result.out().contains(deprecatedCatalogStatusHeading()));
        assertTrue(result.err().isEmpty());
    }

    /**
     * Verifies catalog resource loading is independent from caller-controlled context class loaders.
     */
    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void catalogCommandDoesNotDependOnThreadContextClassLoader() {
        final Thread currentThread = Thread.currentThread();
        final ClassLoader originalClassLoader = currentThread.getContextClassLoader();
        try {
            currentThread.setContextClassLoader(null);

            final CommandExecutionResult result = execute("catalog");

            assertEquals(0, result.status());
            assertTrue(result.out().contains("# Guidance Examples catalog"));
            assertTrue(result.err().isEmpty());
        } finally {
            currentThread.setContextClassLoader(originalClassLoader);
        }
    }

    /**
     * Confirms the catalog command leaves consolidated examples as non-runnable guidance.
     */
    @Test
    void catalogCommandConsolidatesEarlierSearchPlanningRows() {
        final CommandExecutionResult result = execute("catalog");
        final String queryStringRow = findLine(result.out(), "GE2-QUERY-STRING-SEARCH");

        assertFalse(queryStringRow.isEmpty());
        assertTrue(queryStringRow.contains("Consolidated"));
        assertTrue(queryStringRow.contains("search-query"));
        assertFalse(queryStringRow.contains(deprecatedRunnableStatus()));
    }

    /**
     * Confirms the GE4 structured input catalog row is implemented and bounded.
     */
    @Test
    void catalogCommandListsUserDataInputAsImplemented() {
        final CommandExecutionResult result = execute("catalog");
        final String userDataRow = findLine(result.out(), "GE-USER-DATA-INPUT-001");

        assertFalse(userDataRow.isEmpty());
        assertTrue(userDataRow.contains("index-user-data --index <path> [--input <path>]"));
        assertTrue(userDataRow.contains("Implemented:"));
        assertTrue(userDataRow.contains("Guidance Examples structured input format"));
        assertFalse(userDataRow.contains("query-string"));
        assertFalse(userDataRow.contains("production evidence"));
    }

    /**
     * Verifies unknown commands return usage guidance and non-zero exit status.
     */
    @Test
    void unknownCommandFailsWithDiagnosticAndNonZeroStatus() {
        final CommandExecutionResult result = execute("unknown");

        assertEquals(1, result.status());
        assertTrue(result.err().contains("Unknown command: unknown"));
        assertTrue(result.err().contains("Run 'help'"));
        assertTrue(result.out().isEmpty());
    }

    /**
     * Confirms the no-argument path remains mapped to help output.
     */
    @Test
    void noArgumentCommandPrintsHelp() {
        final CommandExecutionResult result = execute();

        assertEquals(0, result.status());
        assertTrue(result.out().contains("Guidance Examples CLI"));
        assertTrue(result.out().contains("Available commands:"));
        assertTrue(result.out().contains("catalog"));
        assertTrue(result.err().isEmpty());
    }

    /**
     * Ensures user-facing outputs do not mention internal roadmap naming or API internals.
     */
    @Test
    void helpAndVersionOutputAvoidsInternalRoadmapNaming() {
        final CommandExecutionResult result = execute("help");
        final String blockedTerm = prohibitedInternalTerm();

        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(blockedTerm));

        final CommandExecutionResult versionResult = execute("version");
        assertFalse(versionResult.out().toLowerCase(Locale.ROOT).contains(blockedTerm));
    }

    /**
     * Confirms both help/version output and unknown-command diagnostics stay user-facing.
     */
    @Test
    void commandOutputContainsNoInternalPackageNames() {
        final CommandExecutionResult helpResult = execute("help");
        final CommandExecutionResult versionResult = execute("version");
        final CommandExecutionResult catalogResult = execute("catalog");
        final CommandExecutionResult unknownResult = execute("unknown");

        assertFalse(helpResult.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(helpResult.out().toLowerCase(Locale.ROOT).contains("org.egothor"));
        assertFalse(versionResult.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(versionResult.out().toLowerCase(Locale.ROOT).contains("org.egothor"));
        assertFalse(catalogResult.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(catalogResult.out().toLowerCase(Locale.ROOT).contains("org.egothor"));
        assertFalse(unknownResult.err().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(unknownResult.err().toLowerCase(Locale.ROOT).contains("org.egothor"));
    }

    /**
     * Demonstrates the launcher contract: `run` delegates to the command layer and does not embed
     * example logic.
     */
    @Test
    void mainRunIsThinLauncherOnly() throws Exception {
        final Path source = resolveSourcePath("src/main/java/org/egothor/examples/GuidanceExamplesMain.java");
        final String fileContents = new String(
                java.nio.file.Files.readAllBytes(source),
                StandardCharsets.UTF_8);

        assertTrue(fileContents.contains("return new GuidanceExamplesCli().run(args, out, err);"));
    }

    /**
     * Confirms help dispatch remains in the CLI layer, not in the main test text.
     */
    @Test
    void commandDispatchRemainsConcentratedInCli() {
        final CommandExecutionResult result = execute("help");
        assertEquals(0, result.status());
        assertTrue(result.out().contains("Available commands:"));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("guidanceexamplesmain"));
    }

    private static String prohibitedInternalTerm() {
        return new String(new char[] {'d', 'e', 'l', 't', 'a'});
    }

    private static String deprecatedCatalogDescription() {
        return "Show the implemented and " + deprecatedStatusWord().toLowerCase(Locale.ROOT)
                + " example catalog.";
    }

    private static String deprecatedStabilizationTerm() {
        return "GE-" + new String(new char[] {'S', 'T', 'A', 'B'});
    }

    private static String deprecatedCatalogStatusHeading() {
        return deprecatedStatusWord() + " (" + deprecatedUnavailablePhrase() + ")";
    }

    private static String deprecatedRunnableStatus() {
        return deprecatedStatusWord() + " and " + deprecatedUnavailablePhrase();
    }

    private static String deprecatedStatusWord() {
        return new String(new char[] {'P', 'l', 'a', 'n', 'n', 'e', 'd'});
    }

    private static String deprecatedUnavailablePhrase() {
        return new String(new char[] {
                'n', 'o', 't', ' ', 'i', 'm', 'p', 'l', 'e', 'm', 'e', 'n', 't', 'e', 'd'});
    }

    private static Path resolveSourcePath(final String relative) {
        final Path modulePath = Path.of(relative);
        if (Files.exists(modulePath)) {
            return modulePath;
        }
        return Path.of("guidance-examples", relative);
    }

    private static String readCanonicalCatalogResource() throws IOException {
        final Path catalogResource = resolveSourcePath("src/main/resources/org/egothor/examples/example-catalog.md");
        return Files.readString(catalogResource, StandardCharsets.UTF_8);
    }

    private static String normalizeLineEndings(final String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String findLine(final String text, final String marker) {
        final int markerOffset = text.indexOf(marker);
        if (markerOffset < 0) {
            return "";
        }
        final int lineStart = text.lastIndexOf('\n', markerOffset) + 1;
        int lineEnd = text.indexOf('\n', markerOffset);
        if (lineEnd < 0) {
            lineEnd = text.length();
        }
        return text.substring(lineStart, lineEnd);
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

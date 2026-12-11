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
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Executable documentation-corpus indexing example.
 *
 * <p>The test uses a temporary persistent index path and the real guidance documentation source
 * root resolved by the command. It is intentionally written as a copyable bug-report starting
 * point: create an index, load docs, close, reopen, search, and assert only public output.</p>
 */
final class GuidanceExamplesIndexDocumentationCorpusCommandTest {

    @Test
    void indexDocsCorpusCommandIndexesClosesReopensAndSearches(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString());

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("GE-DOCS-CORPUS-EXACT-001"));
        assertTrue(result.out().contains("docs-root-mode=default"));
        assertTrue(result.out().contains("document-count="));
        assertTrue(result.out().contains("dynamization=strategy=k-merge-capacity,strategy-arity=5"));
        assertTrue(result.out().contains("first-open-active-barrels="));
        assertTrue(result.out().contains("first-open-manifest-live-documents="));
        assertTrue(result.out().contains("first-open-manifest-deleted-documents="));
        assertTrue(result.out().contains("dynamization-last-trigger="));
        assertTrue(result.out().contains("dynamization-last-publication="));
        assertTrue(documentCount(result.out()) > 0);
        assertTrue(result.out().contains("phase=first-open"));
        assertTrue(result.out().contains("phase=reopen-open"));
        assertTrue(result.out().contains("query-term=metadata"));
        assertTrue(result.out().contains("query-term=exact"));
        assertTrue(result.out().contains("query-term=cleanup"));
        assertTrue(anyProbeHasHits(result.out()));
        assertTrue(result.out().contains("path="));
        assertTrue(result.out().contains(".md"));
        assertTrue(result.out().contains("markdown-input=source-utf8-text-not-markdown-parser-feature"));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains(prohibitedInternalTerm()));
        assertFalse(result.out().toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(result.out().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void indexDocsCorpusCommandAcceptsSuppliedDocsRoot(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(
                docsRoot.resolve("guide.md"),
                "# Guide\nmetadata exact cleanup\n",
                StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("docs-root-mode=supplied"));
        assertTrue(result.out().contains("document-count=1"));
        assertTrue(result.out().contains("dynamization=strategy=k-merge-capacity,strategy-arity=5"));
        assertTrue(result.out().contains("first-open-active-barrels="));
        assertTrue(result.out().contains("dynamization-last-trigger="));
        assertTrue(result.out().contains("path=guide.md"));
        assertTrue(result.out().contains("markdown-input=source-utf8-text-not-markdown-parser-feature"));
        assertFalse(result.out().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void indexDocsCorpusCommandAcceptsDynamizationArgument(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(
                docsRoot.resolve("guide.md"),
                "# Guide\nmetadata exact cleanup\n",
                StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--dynamization=strategy=galambos-1998",
                "--docs",
                docsRoot.toString());

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("dynamization=strategy=galambos-1998"));
        assertFalse(result.out().contains("dynamization=strategy=k-merge-capacity,strategy-arity=5"));
    }

    @Test
    void indexDocsCorpusCommandAcceptsExplicitKMergeArity(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(
                docsRoot.resolve("guide.md"),
                "# Guide\nmetadata exact cleanup\n",
                StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--docs",
                docsRoot.toString(),
                "--dynamization",
                "strategy=k-merge-capacity,strategy-arity=7");

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("dynamization=strategy=k-merge-capacity,strategy-arity=7"));
    }

    @Test
    void indexDocsCorpusCommandRejectsMalformedDynamization(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("guide.md"), "# Guide", StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--dynamization",
                "strategy=not-a-strategy",
                "--docs",
                docsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains(GuidanceText.USAGE_INDEX_DOCS_CORPUS));
        assertTrue(result.out().isEmpty());
    }

    @Test
    void indexDocsCorpusCommandRejectsMalformedArguments() {
        final CommandExecutionResult result = execute("index-docs-corpus", "--docs", "docs");

        assertEquals(1, result.status());
        assertTrue(result.err().contains(GuidanceText.USAGE_INDEX_DOCS_CORPUS));
        assertTrue(result.out().isEmpty());
    }

    @Test
    void indexDocsCorpusCommandRejectsMissingDocsRoot(@TempDir final Path tempDir) {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path missingDocsRoot = tempDir.resolve("missing-docs");

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--docs",
                missingDocsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains("Supplied guidance documentation root does not exist."));
        assertTrue(result.out().isEmpty());
        assertFalse(result.err().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void indexDocsCorpusCommandRejectsNonDirectoryDocsRoot(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve("not-a-directory.md");
        Files.writeString(docsRoot, "# Not a directory", StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains("Supplied guidance documentation root must be a directory."));
        assertTrue(result.out().isEmpty());
        assertFalse(result.err().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void indexDocsCorpusCommandRejectsOversizedMarkdownCorpusSafely(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(
                docsRoot.resolve("oversized.md"),
                "a".repeat(GuidanceDocumentationCorpusLoader.MAX_MARKDOWN_FILE_BYTES + 1),
                StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains("invalid documentation corpus or index state"));
        assertTrue(result.out().isEmpty());
        assertFalse(result.err().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void indexDocsCorpusCommandRejectsSymbolicDocsRootSafely(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("guide.md"), "# Guide", StandardCharsets.UTF_8);
        final Path linkedRoot = tempDir.resolve("linked-docs");
        createSymbolicLinkOrSkip(linkedRoot, docsRoot);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--docs",
                linkedRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains("invalid documentation corpus or index state"));
        assertTrue(result.out().isEmpty());
        assertFalse(result.err().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void indexDocsCorpusCommandRejectsGeneratedSiteRootSafely(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve("site");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("generated.md"), "# Generated", StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains("invalid documentation corpus or index state"));
        assertTrue(result.out().isEmpty());
        assertFalse(result.err().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void indexDocsCorpusCommandRejectsHiddenRootSafely(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("docs-corpus-index");
        final Path docsRoot = tempDir.resolve(".docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("hidden.md"), "# Hidden", StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "index-docs-corpus",
                "--index",
                indexPath.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.err().contains("invalid documentation corpus or index state"));
        assertTrue(result.out().isEmpty());
        assertFalse(result.err().contains(tempDir.toAbsolutePath().toString()));
    }

    private static int documentCount(final String output) {
        final String marker = "document-count=";
        final int start = output.indexOf(marker);
        if (start < 0) {
            return 0;
        }
        final int valueStart = start + marker.length();
        int valueEnd = output.indexOf('\n', valueStart);
        if (valueEnd < 0) {
            valueEnd = output.length();
        }
        return Integer.parseInt(output.substring(valueStart, valueEnd).strip());
    }

    private static boolean anyProbeHasHits(final String output) {
        final String marker = "exact-hits=";
        int searchFrom = 0;
        while (true) {
            final int start = output.indexOf(marker, searchFrom);
            if (start < 0) {
                return false;
            }
            final int valueStart = start + marker.length();
            int valueEnd = output.indexOf('\n', valueStart);
            if (valueEnd < 0) {
                valueEnd = output.length();
            }
            final long hitCount = Long.parseLong(output.substring(valueStart, valueEnd).strip());
            if (hitCount > 0L) {
                return true;
            }
            searchFrom = valueEnd + 1;
        }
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

    private static void createSymbolicLinkOrSkip(final Path link, final Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (final UnsupportedOperationException | java.io.IOException | SecurityException exception) {
            Assumptions.assumeTrue(false, "Symbolic links are not available for this test environment.");
        }
    }

    private record CommandExecutionResult(int status, String out, String err) {
    }
}

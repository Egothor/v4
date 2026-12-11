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
 * Runnable K11l document-server-backed documentation demo coverage.
 */
final class GuidanceExamplesDocumentServerDocumentationDemoCommandTest {

    @Test
    void documentServerDocsDemoStoresIndexesSearchesAndMaterializes(@TempDir final Path tempDir) throws Exception {
        final Path demoRoot = tempDir.resolve("document-server-demo");
        final Path docsRoot = selectedDocsRoot(tempDir, 4);
        Files.writeString(docsRoot.resolve("AGENTS.md"), "# Author instructions\n", StandardCharsets.UTF_8);
        Files.writeString(docsRoot.resolve("concepts").resolve("outline.md"), "# Outline\n", StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "document-server-docs-demo",
                "--demo-root",
                demoRoot.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("GE-DOCSERVER-DOCS-DEMO-001"));
        assertTrue(result.out().contains("boundary=guidance-examples-supported-facade"));
        assertTrue(result.out().contains("seed-boundary=in-process-document-store-facade-not-http"));
        assertTrue(result.out().contains("route-backed-index-from-source=deferred"));
        assertTrue(result.out().contains("direct-raw-variant=index-docs-corpus"));
        assertTrue(result.out().contains("docs-root-mode=supplied"));
        assertTrue(result.out().contains("document-store-dir=document-store"));
        assertTrue(result.out().contains("target-index-dir=target-index"));
        assertTrue(result.out().contains("audit-dir=audit"));
        assertTrue(result.out().contains("corpus-count=4"));
        assertTrue(result.out().contains("stored-count=4"));
        assertTrue(result.out().contains("indexed-count=4"));
        assertTrue(result.out().contains("corpus-file-allow-list=markdown"));
        assertTrue(result.out().contains("corpus[0]: id=concepts/architecture.md"));
        assertTrue(result.out().contains("corpus[1]: id=concepts/search-and-result-materialization.md"));
        assertTrue(result.out().contains("corpus[2]: id=examples/index-docs-corpus.md"));
        assertTrue(result.out().contains("corpus[3]: id=reference/metadata.md"));
        assertTrue(result.out().contains("source-key-fingerprint=sha256:"));
        assertTrue(result.out().contains("trusted-ds-document=true"));
        assertTrue(result.out().contains("query-term=metadata"));
        assertTrue(result.out().contains("result-count="));
        assertTrue(result.out().contains("status=MATERIALIZED"));
        assertTrue(result.out().contains("title=UNAVAILABLE"));
        assertTrue(result.out().contains("display-url=UNAVAILABLE"));
        assertTrue(result.out().contains("snippet-status=NO_PROJECTION"));
        assertTrue(result.out().contains("snippet-text=UNAVAILABLE"));
        assertTrue(result.out().contains("output-status=demonstration-only-not-production-evidence"));
        assertTrue(result.out().contains("cleanup=delete-demo-root-when-finished"));
        assertTrue(Files.isDirectory(demoRoot.resolve("document-store")));
        assertTrue(Files.isDirectory(demoRoot.resolve("target-index")));
        assertTrue(Files.isRegularFile(demoRoot.resolve(".egothor-guidance-document-server-demo")));
        assertNoUnsafeOutput(result.out(), tempDir, docsRoot);
    }

    @Test
    void documentServerDocsDemoDefaultCorpusDiscoversCommittedDocumentation(@TempDir final Path tempDir)
            throws Exception {
        final Path demoRoot = tempDir.resolve("default-document-server-demo");

        final CommandExecutionResult result = execute(
                "document-server-docs-demo",
                "--demo-root",
                demoRoot.toString());

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertTrue(result.out().contains("docs-root-mode=default"));
        final int corpusCount = valueAfterPrefix(result.out(), "document-server-docs-demo: corpus-count=");
        final int storedCount = valueAfterPrefix(result.out(), "document-server-docs-demo: stored-count=");
        final int indexedCount = valueAfterPrefix(result.out(), "document-server-docs-demo: indexed-count=");
        assertTrue(corpusCount > 2);
        assertEquals(corpusCount, storedCount);
        assertEquals(corpusCount, indexedCount);
        assertTrue(result.out().contains("corpus-file-allow-list=markdown"));
        assertTrue(result.out().contains("query-term=metadata"));
        assertTrue(valueAfterPrefix(result.out(), "document-server-docs-demo: result-count=") > 0);
        assertTrue(result.out().contains("displayed-result-card-count="));
        assertNoUnsafeOutput(result.out(), tempDir, tempDir.resolve("unused-docs-root"));
    }

    @Test
    void documentServerDocsDemoRejectsUnsafeExistingRoot(@TempDir final Path tempDir) throws Exception {
        final Path demoRoot = tempDir.resolve("occupied");
        Files.createDirectories(demoRoot);
        Files.writeString(demoRoot.resolve("unrelated.txt"), "unrelated", StandardCharsets.UTF_8);
        final Path docsRoot = selectedDocsRoot(tempDir, 4);

        final CommandExecutionResult result = execute(
                "document-server-docs-demo",
                "--demo-root",
                demoRoot.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.out().isEmpty());
        assertTrue(result.err().contains("invalid demo root, corpus, or state"));
        assertFalse(result.err().contains(demoRoot.toAbsolutePath().toString()));
    }

    @Test
    void documentServerDocsDemoRejectsOversizedSelectedCorpusFile(@TempDir final Path tempDir) throws Exception {
        final Path demoRoot = tempDir.resolve("document-server-demo");
        final Path docsRoot = selectedDocsRoot(tempDir, 4);
        Files.writeString(
                docsRoot.resolve("examples").resolve("index-docs-corpus.md"),
                "a".repeat(1_000_001),
                StandardCharsets.UTF_8);

        final CommandExecutionResult result = execute(
                "document-server-docs-demo",
                "--demo-root",
                demoRoot.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.out().isEmpty());
        assertTrue(result.err().contains("invalid demo root, corpus, or state"));
        assertFalse(result.err().contains(docsRoot.toAbsolutePath().toString()));
    }

    @Test
    void documentServerDocsDemoRejectsCorpusAboveFileCountLimitBeforeStorage(@TempDir final Path tempDir)
            throws Exception {
        final Path demoRoot = tempDir.resolve("document-server-demo");
        final Path docsRoot = selectedDocsRoot(tempDir, 4);

        final CommandExecutionResult result = executeWithCommand(
                new DocumentServerDocumentationDemoCommand(2),
                "document-server-docs-demo",
                "--demo-root",
                demoRoot.toString(),
                "--docs",
                docsRoot.toString());

        assertEquals(1, result.status());
        assertTrue(result.out().isEmpty());
        assertTrue(result.err().contains("invalid demo root, corpus, or state"));
        assertFalse(result.err().contains(docsRoot.toAbsolutePath().toString()));
        assertFalse(result.err().contains("reference/metadata.md"));
        assertFalse(result.err().contains("metadata search document"));
        assertFalse(Files.exists(demoRoot.resolve("audit").resolve("document-server-audit.jsonl")));
    }

    @Test
    void directRawDocumentationIndexingVariantStillWorks(@TempDir final Path tempDir) throws Exception {
        final Path indexPath = tempDir.resolve("direct-docs-index");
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
        assertTrue(result.out().contains("GE-DOCS-CORPUS-EXACT-001"));
        assertTrue(result.out().contains("markdown-input=source-utf8-text-not-markdown-parser-feature"));
        assertTrue(result.out().contains("query-term=metadata"));
    }

    private static Path selectedDocsRoot(final Path tempDir, final int count) throws Exception {
        final Path docsRoot = tempDir.resolve("docs");
        final Path examples = docsRoot.resolve("examples");
        final Path concepts = docsRoot.resolve("concepts");
        final Path reference = docsRoot.resolve("reference");
        Files.createDirectories(examples);
        Files.createDirectories(concepts);
        Files.createDirectories(reference);
        Files.writeString(
                examples.resolve("index-docs-corpus.md"),
                "# Index docs corpus\nmetadata exact cleanup document server source\n",
                StandardCharsets.UTF_8);
        Files.writeString(
                concepts.resolve("search-and-result-materialization.md"),
                "# Search and result materialization\nmetadata result card projection\n",
                StandardCharsets.UTF_8);
        if (count > 2) {
            Files.writeString(
                    concepts.resolve("architecture.md"),
                    "# Architecture\nsearch document source\n",
                    StandardCharsets.UTF_8);
            Files.writeString(
                    reference.resolve("metadata.md"),
                    "# Metadata reference\nmetadata display result card\n",
                    StandardCharsets.UTF_8);
        }
        return docsRoot;
    }

    private static int valueAfterPrefix(final String output, final String prefix) {
        final int start = output.indexOf(prefix);
        assertTrue(start >= 0);
        int end = output.indexOf('\n', start);
        if (end < 0) {
            end = output.length();
        }
        return Integer.parseInt(output.substring(start + prefix.length(), end).strip());
    }

    private static void assertNoUnsafeOutput(final String output, final Path tempDir, final Path docsRoot) {
        assertFalse(output.contains("Bearer "));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("authorization"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("privatekey"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("publickeyx509"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("repo-doc:"));
        assertFalse(output.contains("document server source"));
        assertFalse(output.contains("result card projection"));
        assertFalse(output.contains(docsRoot.toAbsolutePath().toString()));
        assertFalse(output.contains(tempDir.resolve("docs").toAbsolutePath().toString()));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("storeditemid"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("barrelid"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("localdocid"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("kernel physical"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("catalog"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("p95"));
        assertFalse(output.toLowerCase(Locale.ROOT).contains("release-readiness"));
    }

    private static CommandExecutionResult execute(final String... args) {
        return executeWithCommand(null, args);
    }

    private static CommandExecutionResult executeWithCommand(
            final GuidanceCommand command,
            final String... args) {
        final ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        final PrintWriter out = new PrintWriter(new OutputStreamWriter(outBytes, StandardCharsets.UTF_8), true);
        final PrintWriter err = new PrintWriter(new OutputStreamWriter(errBytes, StandardCharsets.UTF_8), true);
        final int status;
        if (command == null) {
            status = GuidanceExamplesMain.run(args, out, err);
        } else {
            status = command.execute(args, out, err).exitCode();
        }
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

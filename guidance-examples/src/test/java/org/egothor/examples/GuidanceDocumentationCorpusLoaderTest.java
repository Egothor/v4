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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.io.TempDir;

/**
 * Deterministic corpus-loading coverage for documentation ingestion preparation.
 */
final class GuidanceDocumentationCorpusLoaderTest {

    @Test
    void loadsGuidanceExamplesDocsCorpusFromModule() throws IOException {
        final Path docsRoot = resolveGuidanceExamplesDocsRoot();
        final List<GuidanceDocumentationDocument> documents = GuidanceDocumentationCorpusLoader.load(docsRoot);

        assertFalse(documents.isEmpty());
        assertTrue(documents.stream().anyMatch(document -> "index.md".equals(document.relativePath())));
        assertTrue(documents.stream().anyMatch(document -> "index.md".equals(document.relativePath())
                && "root".equals(document.section())));
        assertTrue(documents.stream().anyMatch(document -> "concepts".equals(document.section())));
        assertTrue(documents.stream().anyMatch(document -> document.content().contains("Guidance Examples")));
    }

    @Test
    void loadsRegularMarkdownInDeterministicOrder(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        final Path nested = docsRoot.resolve("nested");
        final Path hidden = docsRoot.resolve(".hidden");
        final Path site = docsRoot.resolve("site");
        Files.createDirectories(nested);
        Files.createDirectories(hidden);
        Files.createDirectories(site);

        Files.writeString(docsRoot.resolve("zeta.md"), "# Zeta", StandardCharsets.UTF_8);
        Files.writeString(docsRoot.resolve("alpha.md"), "# Alpha", StandardCharsets.UTF_8);
        Files.writeString(nested.resolve("beta.md"), "# Nested beta", StandardCharsets.UTF_8);
        Files.writeString(nested.resolve("gamma.md"), "# Nested gamma", StandardCharsets.UTF_8);
        Files.writeString(hidden.resolve("ignore.md"), "# Hidden", StandardCharsets.UTF_8);
        Files.writeString(site.resolve("ignore.md"), "# Site", StandardCharsets.UTF_8);
        Files.writeString(docsRoot.resolve("root-only.md"), "no heading content", StandardCharsets.UTF_8);

        final List<GuidanceDocumentationDocument> documents = GuidanceDocumentationCorpusLoader.load(docsRoot);

        final List<String> paths = mapRelativePath(documents);
        assertEquals(List.of("alpha.md", "nested/beta.md", "nested/gamma.md", "root-only.md", "zeta.md"), paths);
        assertEquals("alpha.md", paths.get(0));
        assertEquals("zeta.md", paths.get(4));

        assertTrue(documents.stream().anyMatch(document ->
                "nested".equals(document.section()) && "nested/beta.md".equals(document.relativePath())));
        assertTrue(documents.stream().anyMatch(document ->
                "nested".equals(document.section()) && "nested/gamma.md".equals(document.relativePath())));
        assertFalse(paths.contains(".hidden/ignore.md"));
        assertFalse(paths.contains("site/ignore.md"));
        assertFalse(paths.stream().anyMatch(path -> path.contains("\\\\")));
    }

    @Test
    void extractsFirstAtxHeadingFromMarkdownContent(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("heading.md"),
                "Some preface\n## First heading\n# Not first heading\n", StandardCharsets.UTF_8);

        final GuidanceDocumentationDocument document = GuidanceDocumentationCorpusLoader.load(docsRoot).get(0);
        assertEquals("First heading", document.title());
    }

    @Test
    void fallsBackToFileNameWhenNoHeadingExists(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("no-title.md"), "Body only", StandardCharsets.UTF_8);

        final GuidanceDocumentationDocument document = GuidanceDocumentationCorpusLoader.load(docsRoot).get(0);
        assertEquals("No title", document.title());
        assertEquals("root", document.section());
    }

    @Test
    void loadsMetadataTextAndRelativePathWithSlashSeparators(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        final Path nested = docsRoot.resolve("concepts");
        Files.createDirectories(nested);
        Files.writeString(nested.resolve("sample.md"), "# Sample", StandardCharsets.UTF_8);
        Files.writeString(nested.resolve("unicode.md"), "# Café", StandardCharsets.UTF_8);

        final List<GuidanceDocumentationDocument> documents = GuidanceDocumentationCorpusLoader.load(docsRoot);
        final GuidanceDocumentationDocument sample = documents.stream()
                .filter(document -> "concepts/sample.md".equals(document.relativePath()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Expected concepts/sample.md"));

        assertEquals("concepts/sample.md", sample.relativePath());
        assertEquals("concepts", sample.section());
        assertTrue(sample.metadataText().contains("section=concepts"));
        assertFalse(sample.relativePath().contains("\\"));
        assertFalse(sample.metadataText().contains(docsRoot.toAbsolutePath().toString()));
        assertTrue(documents.stream()
                .filter(document -> "concepts/unicode.md".equals(document.relativePath()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Expected concepts/unicode.md"))
                .content()
                .contains("Café"));
    }

    @Test
    void missingOrEmptyRootFailsClearly() throws IOException {
        final Path missingRoot = Files.createTempDirectory("missing-guidance-docs-root");
        Files.delete(missingRoot);
        assertThrows(IllegalArgumentException.class, () -> GuidanceDocumentationCorpusLoader.load(missingRoot));

        final Path emptyRoot = Files.createTempDirectory("empty-guidance-docs-root");
        assertThrows(IllegalStateException.class, () -> GuidanceDocumentationCorpusLoader.load(emptyRoot));
    }

    @Test
    void rejectsSymbolicLinksInsideDocumentationRoot(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("real.md"), "# Real", StandardCharsets.UTF_8);
        final Path outside = tempDir.resolve("outside.md");
        Files.writeString(outside, "# Outside", StandardCharsets.UTF_8);
        createSymbolicLinkOrSkip(docsRoot.resolve("linked.md"), outside);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceDocumentationCorpusLoader.load(docsRoot));

        assertTrue(exception.getMessage().contains("symbolic links"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsSymbolicDocumentationRoot(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("real.md"), "# Real", StandardCharsets.UTF_8);
        final Path linkedRoot = tempDir.resolve("linked-docs");
        createSymbolicLinkOrSkip(linkedRoot, docsRoot);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceDocumentationCorpusLoader.load(linkedRoot));

        assertTrue(exception.getMessage().contains("symbolic link"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsGeneratedSiteDocumentationRoot(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("site");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("generated.md"), "# Generated", StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceDocumentationCorpusLoader.load(docsRoot));

        assertTrue(exception.getMessage().contains("generated site"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsHiddenDocumentationRoot(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve(".docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("hidden.md"), "# Hidden", StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceDocumentationCorpusLoader.load(docsRoot));

        assertTrue(exception.getMessage().contains("hidden"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsTooManyMarkdownDocuments(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        for (int index = 0; index <= GuidanceDocumentationCorpusLoader.MAX_MARKDOWN_DOCUMENTS; index++) {
            Files.writeString(docsRoot.resolve("doc-" + index + ".md"), "# Document " + index, StandardCharsets.UTF_8);
        }

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceDocumentationCorpusLoader.load(docsRoot));

        assertTrue(exception.getMessage().contains("document count limit"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsTotalSourceBytesLimit(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        long remaining = GuidanceDocumentationCorpusLoader.MAX_TOTAL_MARKDOWN_SOURCE_BYTES + 1L;
        int index = 0;
        while (remaining > 0L) {
            final int chunkSize = (int) Math.min(GuidanceDocumentationCorpusLoader.MAX_MARKDOWN_FILE_BYTES, remaining);
            Files.writeString(docsRoot.resolve("bytes-" + index + ".md"), "a".repeat(chunkSize), StandardCharsets.UTF_8);
            remaining -= chunkSize;
            index++;
        }

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceDocumentationCorpusLoader.load(docsRoot));

        assertTrue(exception.getMessage().contains("total source byte limit"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void recordsDoNotContainAbsolutePaths(@TempDir final Path tempDir) throws IOException {
        final Path docsRoot = tempDir.resolve("docs");
        Files.createDirectories(docsRoot);
        Files.writeString(docsRoot.resolve("absolute.md"), "# Abs", StandardCharsets.UTF_8);
        final List<GuidanceDocumentationDocument> documents = GuidanceDocumentationCorpusLoader.load(docsRoot);
        final String docsRootAbsolute = docsRoot.toAbsolutePath().toString();

        for (final GuidanceDocumentationDocument document : documents) {
            assertFalse(document.relativePath().contains(docsRootAbsolute));
            assertFalse(document.content().contains(docsRootAbsolute));
            assertFalse(document.metadataText().contains(docsRootAbsolute));
        }
    }

    private static List<String> mapRelativePath(final List<GuidanceDocumentationDocument> documents) {
        final List<String> paths = new ArrayList<>(documents.size());
        for (final GuidanceDocumentationDocument document : documents) {
            paths.add(document.relativePath());
        }
        return paths;
    }

    private static Path resolveGuidanceExamplesDocsRoot() {
        final Path cwd = Path.of(System.getProperty("user.dir"));
        final Path moduleRoot = cwd.resolve("guidance-examples/docs");
        if (Files.isDirectory(moduleRoot)) {
            return moduleRoot;
        }
        final Path docsRoot = cwd.resolve("docs");
        if (Files.isDirectory(docsRoot)) {
            return docsRoot;
        }
        throw new IllegalStateException("Unable to resolve guidance docs root for tests");
    }

    private static void createSymbolicLinkOrSkip(final Path link, final Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (final UnsupportedOperationException | IOException | SecurityException exception) {
            Assumptions.assumeTrue(false, "Symbolic links are not available for this test environment.");
        }
    }
}

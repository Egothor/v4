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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Deterministic loader for Markdown guidance documentation sources.
 *
 * <p>The loader is an example-side ingestion preparation utility. It discovers source Markdown files
 * and converts each file into a small immutable record that can later be mapped to public/facade
 * {@code DocumentInput} objects in a future guidance example.</p>
 */
final class GuidanceDocumentationCorpusLoader {

    private static final String MARKDOWN_EXTENSION = ".md";
    private static final String GENERATED_SITE_DIR = "site";
    private static final String ROOT_SECTION = "root";
    /**
     * Example-side per-file guardrail for source Markdown input.
     *
     * <p>This is not a kernel limit. It keeps the guidance command bounded for local
     * demonstrations and copyable bug reports.</p>
     */
    static final int MAX_MARKDOWN_FILE_BYTES = 1_000_000;
    /**
     * Example-side document-count guardrail for source Markdown input.
     *
     * <p>This is not a kernel limit. It prevents a supplied documentation root from turning an
     * example command into an unbounded filesystem ingestion job.</p>
     */
    static final int MAX_MARKDOWN_DOCUMENTS = 256;
    /**
     * Example-side aggregate byte guardrail for source Markdown input.
     *
     * <p>This is not a kernel limit. It bounds the total source text retained by the example loader
     * before public {@code DocumentInput} conversion.</p>
     */
    static final long MAX_TOTAL_MARKDOWN_SOURCE_BYTES = 4_000_000L;

    private GuidanceDocumentationCorpusLoader() {
    }

    /**
     * Loads all eligible Markdown files from a documentation root path.
     *
     * @param docsRoot root folder that contains documentation markdown files.
     * @return immutable list of loaded documents sorted by normalized relative path.
     * @throws IOException when files cannot be enumerated or read.
     * @throws IllegalArgumentException when a path is invalid.
     * @throws IllegalStateException when the root has no readable Markdown documents.
     */
    static List<GuidanceDocumentationDocument> load(final Path docsRoot) throws IOException {
        final Path normalizedRoot = validateAndNormalizeRoot(docsRoot);
        final List<Path> markdownPaths = collectMarkdownPaths(normalizedRoot);
        if (markdownPaths.isEmpty()) {
            throw new IllegalStateException("No Markdown documents found under documentation root.");
        }

        final List<GuidanceDocumentationDocument> documents = new ArrayList<>(markdownPaths.size());
        for (final Path path : markdownPaths) {
            final Path relativePath = normalizedRoot.relativize(path);
            final String normalizedRelativePath = normalizeRelativePath(relativePath);
            final String content = readUtf8Text(path);
            final String detectedTitle = MarkdownTitleExtractor.extractFirstAtxHeading(content);
            final String title = sanitizeTitle(detectedTitle, path);
            final String section = deriveSection(relativePath);
            final String metadataText = "section=" + section + ";title=" + title + ";path=" + normalizedRelativePath;
            documents.add(new GuidanceDocumentationDocument(
                    normalizedRelativePath,
                    title,
                    section,
                    content,
                    metadataText));
        }
        return List.copyOf(documents);
    }

    private static Path validateAndNormalizeRoot(final Path docsRoot) {
        if (docsRoot == null) {
            throw new IllegalArgumentException("Documentation root path is required.");
        }
        final Path normalizedRoot = docsRoot.normalize();
        if (Files.isSymbolicLink(normalizedRoot)) {
            throw new IllegalArgumentException("Documentation root must not be a symbolic link.");
        }
        validateRootSegment(normalizedRoot);
        if (!Files.exists(normalizedRoot)) {
            throw new IllegalArgumentException("Documentation root does not exist.");
        }
        if (!Files.isDirectory(normalizedRoot)) {
            throw new IllegalArgumentException("Documentation root must be a directory.");
        }
        return normalizedRoot;
    }

    private static List<Path> collectMarkdownPaths(final Path docsRoot) throws IOException {
        final List<Path> markdownPaths = new ArrayList<>();
        long totalSourceBytes = 0L;
        try (Stream<Path> stream = Files.walk(docsRoot)) {
            final Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext()) {
                final Path path = iterator.next();
                if (Files.isSymbolicLink(path)) {
                    throw new IllegalArgumentException(
                            "Documentation source must not contain symbolic links: "
                                    + normalizeRelativePath(docsRoot.relativize(path)));
                }
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                if (!path.getFileName().toString().endsWith(MARKDOWN_EXTENSION)) {
                    continue;
                }
                if (isSkippedPath(docsRoot, path)) {
                    continue;
                }
                final long sizeBytes = Files.size(path);
                final Path relativePath = docsRoot.relativize(path);
                final String normalizedRelativePath = normalizeRelativePath(relativePath);
                if (sizeBytes > MAX_MARKDOWN_FILE_BYTES) {
                    throw new IllegalArgumentException(
                            "Markdown file exceeds loader size limit: " + normalizedRelativePath);
                }
                totalSourceBytes = Math.addExact(totalSourceBytes, sizeBytes);
                if (totalSourceBytes > MAX_TOTAL_MARKDOWN_SOURCE_BYTES) {
                    throw new IllegalArgumentException("Markdown corpus exceeds total source byte limit.");
                }
                markdownPaths.add(path);
                if (markdownPaths.size() > MAX_MARKDOWN_DOCUMENTS) {
                    throw new IllegalArgumentException("Markdown corpus exceeds document count limit.");
                }
            }
        }
        markdownPaths.sort(Comparator.comparing(path -> normalizeRelativePath(docsRoot.relativize(path))));
        return markdownPaths;
    }

    private static void validateRootSegment(final Path docsRoot) {
        final Path fileName = docsRoot.getFileName();
        if (fileName == null) {
            throw new IllegalArgumentException("Documentation root must have a safe final path segment.");
        }
        final String segment = fileName.toString();
        if (GENERATED_SITE_DIR.equals(segment)) {
            throw new IllegalArgumentException("Documentation root must not be generated site output.");
        }
        if (segment.startsWith(".")) {
            throw new IllegalArgumentException("Documentation root must not be hidden.");
        }
    }

    private static boolean isSkippedPath(final Path docsRoot, final Path path) {
        final Path relativePath = docsRoot.relativize(path);
        final int segmentCount = relativePath.getNameCount();
        for (int index = 0; index < segmentCount; index++) {
            final String segment = relativePath.getName(index).toString();
            if (GENERATED_SITE_DIR.equals(segment)) {
                return true;
            }
            if (segment.startsWith(".")) {
                return true;
            }
        }
        return false;
    }

    private static String readUtf8Text(final Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String normalizeRelativePath(final Path relativePath) {
        return relativePath.toString().replace('\\', '/');
    }

    private static String deriveSection(final Path relativePath) {
        if (relativePath.getNameCount() <= 1) {
            return ROOT_SECTION;
        }
        return relativePath.getName(0).toString();
    }

    private static String sanitizeTitle(final String detectedTitle, final Path sourcePath) {
        if (detectedTitle != null && !detectedTitle.isBlank()) {
            return detectedTitle;
        }
        final String fileName = sourcePath.getFileName().toString();
        final String trimmedName = fileName.substring(
                0,
                fileName.length() - MARKDOWN_EXTENSION.length());
        final String withoutPunct = trimmedName.replace('-', ' ').replace('_', ' ').strip();
        if (withoutPunct.isBlank()) {
            return "Untitled";
        }
        final String normalized = withoutPunct.toLowerCase(Locale.ROOT);
        return normalized.substring(0, 1).toUpperCase(Locale.ROOT) + normalized.substring(1);
    }
}

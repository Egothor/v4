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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Loads the bounded structured user-data input used by {@code index-user-data}.
 *
 * <p>The accepted format is deliberately small and example-owned: one UTF-8 tab-separated record
 * per line with four columns: external id, optional document key, optional metadata, and body text.
 * Blank lines and {@code #} comments are ignored. The loader rejects records that cannot be mapped
 * into public {@code DocumentInput} values before the kernel receives them.</p>
 */
final class GuidanceUserDataInputLoader {

    static final String DEFAULT_FIXTURE_ID = "ge4-user-data-records-v1";
    static final String INPUT_FORMAT_ID = "guidance-user-data-v1-tab-separated";
    static final int MAX_RECORDS = 32;
    static final int MAX_LINE_CHARS = 4_096;
    static final int MAX_TOTAL_CHARS = 65_536;
    static final int MAX_TOTAL_INPUT_BYTES = 65_536;

    private static final String DEFAULT_RESOURCE = "/org/egothor/examples/fixtures/ge4-user-data-records.tsv";
    private static final int COLUMN_COUNT = 4;

    private GuidanceUserDataInputLoader() {
    }

    static List<GuidanceUserDataRecord> loadDefaultFixture() throws IOException {
        final InputStream resourceStream = GuidanceUserDataInputLoader.class.getResourceAsStream(DEFAULT_RESOURCE);
        if (resourceStream == null) {
            throw new IllegalStateException("Default user-data fixture resource is not available.");
        }
        try (
                InputStream ownedStream = resourceStream;
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                        ownedStream,
                        StandardCharsets.UTF_8))) {
            return parse(reader);
        }
    }

    static List<GuidanceUserDataRecord> load(final Path inputPath) throws IOException {
        final Path normalizedPath = validateInputPath(inputPath);
        try (BufferedReader reader = Files.newBufferedReader(normalizedPath, StandardCharsets.UTF_8)) {
            return parse(reader);
        }
    }

    private static Path validateInputPath(final Path inputPath) throws IOException {
        if (inputPath == null) {
            throw new IllegalArgumentException("Structured input path is required.");
        }
        final Path normalizedPath = inputPath.normalize();
        if (Files.isSymbolicLink(normalizedPath)) {
            throw new IllegalArgumentException("Structured input path must not be a symbolic link.");
        }
        if (!Files.exists(normalizedPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Structured input path does not exist.");
        }
        if (!Files.isRegularFile(normalizedPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Structured input path must be a regular file.");
        }
        if (Files.size(normalizedPath) > MAX_TOTAL_INPUT_BYTES) {
            throw new IllegalArgumentException("Structured input exceeds example byte limit.");
        }
        return normalizedPath;
    }

    private static List<GuidanceUserDataRecord> parse(final BufferedReader reader) throws IOException {
        final List<GuidanceUserDataRecord> records = new ArrayList<>();
        final Set<String> documentKeys = new HashSet<>();
        int lineNumber = 0;
        int totalChars = 0;
        String line = reader.readLine();
        while (line != null) {
            lineNumber++;
            if (line.length() > MAX_LINE_CHARS) {
                throw new IllegalArgumentException("Structured input line exceeds example limit at line " + lineNumber + ".");
            }
            totalChars = Math.addExact(totalChars, line.length() + 1);
            if (totalChars > MAX_TOTAL_CHARS) {
                throw new IllegalArgumentException("Structured input exceeds example total character limit.");
            }
            final String strippedLine = line.strip();
            if (!strippedLine.isEmpty() && !strippedLine.startsWith("#")) {
                records.add(parseRecord(line, lineNumber, documentKeys));
                if (records.size() > MAX_RECORDS) {
                    throw new IllegalArgumentException("Structured input exceeds example record count limit.");
                }
            }
            line = reader.readLine();
        }
        if (records.isEmpty()) {
            throw new IllegalArgumentException("Structured input must contain at least one data record.");
        }
        return List.copyOf(records);
    }

    private static GuidanceUserDataRecord parseRecord(
            final String line,
            final int lineNumber,
            final Set<String> documentKeys) {
        final List<String> columns = splitTabColumns(line);
        if (columns.size() != COLUMN_COUNT) {
            throw new IllegalArgumentException("Structured input line " + lineNumber + " must have four tab-separated columns.");
        }

        final String externalId = columns.get(0).strip();
        final String documentKey = columns.get(1).strip();
        final String metadata = sanitizeMetadata(columns.get(2).strip());
        final String body = columns.get(3).strip();
        if (externalId.isBlank()) {
            throw new IllegalArgumentException("Structured input line " + lineNumber + " must include external id.");
        }
        if (documentKey.isBlank() && metadata.isBlank()) {
            throw new IllegalArgumentException("Structured input line " + lineNumber + " must include document key or metadata.");
        }
        if (body.isBlank()) {
            throw new IllegalArgumentException("Structured input line " + lineNumber + " must include body text.");
        }
        if (!documentKey.isBlank() && !documentKeys.add(documentKey)) {
            throw new IllegalArgumentException("Structured input contains a duplicate document key at line " + lineNumber + ".");
        }
        return new GuidanceUserDataRecord(externalId, documentKey, metadata, body);
    }

    private static List<String> splitTabColumns(final String line) {
        final List<String> columns = new ArrayList<>(COLUMN_COUNT);
        int start = 0;
        int tabIndex = line.indexOf('\t');
        while (tabIndex >= 0) {
            columns.add(line.substring(start, tabIndex));
            start = tabIndex + 1;
            tabIndex = line.indexOf('\t', start);
        }
        columns.add(line.substring(start));
        return columns;
    }

    private static String sanitizeMetadata(final String metadata) {
        return metadata.replace('\r', ' ').replace('\n', ' ');
    }
}

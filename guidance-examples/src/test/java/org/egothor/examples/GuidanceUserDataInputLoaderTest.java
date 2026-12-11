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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Deterministic tests for the example-owned structured user-data input format.
 */
final class GuidanceUserDataInputLoaderTest {

    @Test
    void loadsDefaultFixture() throws IOException {
        final List<GuidanceUserDataRecord> records = GuidanceUserDataInputLoader.loadDefaultFixture();

        assertEquals(3, records.size());
        assertEquals("customer-note-001", records.get(0).externalId());
        assertTrue(records.get(0).hasDocumentKey());
        assertTrue(records.get(0).hasMetadata());
        assertFalse(records.get(1).hasDocumentKey());
        assertTrue(records.get(1).hasMetadata());
        assertTrue(records.get(2).body().contains("structured"));
    }

    @Test
    void loadsSuppliedRecordsInFileOrder(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(
                input,
                "# header\n"
                        + "external-002\tkey-002\tmetadata=two\tstructured second body\n"
                        + "\n"
                        + "external-001\tkey-001\tmetadata=one\tstructured first body\n",
                StandardCharsets.UTF_8);

        final List<GuidanceUserDataRecord> records = GuidanceUserDataInputLoader.load(input);

        assertEquals(List.of("external-002", "external-001"), records.stream()
                .map(GuidanceUserDataRecord::externalId)
                .toList());
    }

    @Test
    void rejectsRecordWithoutKeyOrMetadata(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(input, "external-001\t\t\tstructured body\n", StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceUserDataInputLoader.load(input));

        assertTrue(exception.getMessage().contains("document key or metadata"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsRecordWithoutBody(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(input, "external-001\tkey-001\tmetadata=one\t\n", StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceUserDataInputLoader.load(input));

        assertTrue(exception.getMessage().contains("body text"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsMalformedColumnCount(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(input, "external-001\tkey-001\tmetadata=one\n", StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceUserDataInputLoader.load(input));

        assertTrue(exception.getMessage().contains("four tab-separated columns"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsTooManyRecords(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        final StringBuilder builder = new StringBuilder(2048);
        for (int index = 0; index <= GuidanceUserDataInputLoader.MAX_RECORDS; index++) {
            builder.append("external-")
                    .append(index)
                    .append("\tkey-")
                    .append(index)
                    .append("\tmetadata=")
                    .append(index)
                    .append("\tstructured body ")
                    .append(index)
                    .append('\n');
        }
        Files.writeString(input, builder.toString(), StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceUserDataInputLoader.load(input));

        assertTrue(exception.getMessage().contains("record count limit"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsLineLengthLimit(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(
                input,
                "external-001\tkey-001\tmetadata=one\t" + "a".repeat(GuidanceUserDataInputLoader.MAX_LINE_CHARS),
                StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceUserDataInputLoader.load(input));

        assertTrue(exception.getMessage().contains("line exceeds example limit"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsTotalInputByteLimit(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(input, "\n".repeat(GuidanceUserDataInputLoader.MAX_TOTAL_INPUT_BYTES + 1), StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceUserDataInputLoader.load(input));

        assertTrue(exception.getMessage().contains("byte limit"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void rejectsMalformedUtf8(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        Files.write(input, new byte[] {'e', 'x', 't', '\t', 'k', '\t', 'm', '\t', (byte) 0xC3, '('});

        assertThrows(IOException.class, () -> GuidanceUserDataInputLoader.load(input));
    }

    @Test
    void rejectsDuplicateDocumentKeys(@TempDir final Path tempDir) throws IOException {
        final Path input = tempDir.resolve("records.tsv");
        Files.writeString(
                input,
                "external-001\tkey-001\tmetadata=one\tstructured one\n"
                        + "external-002\tkey-001\tmetadata=two\tstructured two\n",
                StandardCharsets.UTF_8);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> GuidanceUserDataInputLoader.load(input));

        assertTrue(exception.getMessage().contains("duplicate document key"));
        assertFalse(exception.getMessage().contains(tempDir.toAbsolutePath().toString()));
    }
}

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

package org.egothor.kernel.resident.internal.persistence;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentAnalyzerOrdinalDescriptorTest {

    private static final AnalyzerId ANALYZER_1 = new AnalyzerId(0L, 0L, 0L, 1L);
    private static final AnalyzerId ANALYZER_2 = new AnalyzerId(0L, 0L, 0L, 2L);
    private static final AnalyzerId ANALYZER_3 = new AnalyzerId(0L, 0L, 0L, 3L);

    @TempDir
    private Path tempDir;

    @Test
    void canonicalEvidenceDescriptorResolvesAnalyzerIdsFromOrdinalTable() {
        final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor descriptor =
                canonicalDescriptor(new AnalyzerId[] { ANALYZER_1, ANALYZER_2 }, new int[] { 0, 1, 0 });

        assertEquals(ANALYZER_1, descriptor.analyzerIdAt(0));
        assertEquals(ANALYZER_2, descriptor.analyzerIdAt(1));
        assertEquals(ANALYZER_1, descriptor.analyzerIdAt(2));
        assertEquals(0, descriptor.analyzerOrdinalAt(0));
        assertEquals(1, descriptor.analyzerOrdinalAt(1));
        assertEquals(0, descriptor.analyzerOrdinalAt(2));
        assertEquals(1, descriptor.analyzerOrdinalOf(ANALYZER_2));
        assertEquals(-1, descriptor.analyzerOrdinalOf(ANALYZER_3));
        assertArrayEquals(
                new AnalyzerId[] { ANALYZER_1, ANALYZER_2, ANALYZER_1 },
                descriptor.analyzerIds());
    }

    @Test
    void canonicalEvidenceDescriptorDefensivelyCopiesAnalyzerOrdinalState() {
        final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor descriptor =
                canonicalDescriptor(new AnalyzerId[] { ANALYZER_1, ANALYZER_2 }, new int[] { 0, 1, 0 });
        final AnalyzerId[] analyzerTable = descriptor.analyzerTable();
        final int[] analyzerOrdinals = descriptor.analyzerOrdinals();

        analyzerTable[0] = ANALYZER_3;
        analyzerOrdinals[0] = 1;

        assertEquals(ANALYZER_1, descriptor.analyzerIdAt(0));
        assertEquals(0, descriptor.analyzerOrdinalAt(0));
    }

    @Test
    void canonicalEvidenceDescriptorRejectsDuplicateAnalyzerTableEntries() {
        assertThrows(
                IllegalArgumentException.class,
                () -> canonicalDescriptor(new AnalyzerId[] { ANALYZER_1, ANALYZER_1 }, new int[] { 0, 1, 0 }));
    }

    @Test
    void canonicalEvidenceDescriptorRejectsInvalidAnalyzerOrdinals() {
        assertThrows(
                IllegalArgumentException.class,
                () -> canonicalDescriptor(new AnalyzerId[] { ANALYZER_1 }, new int[] { 0, 1, 0 }));
    }

    @Test
    void localLexiconDescriptorResolvesAnalyzerIdsFromOrdinalTable() {
        final ResidentPersistentLocalLexicon.Descriptor descriptor =
                localLexiconDescriptor(new AnalyzerId[] { ANALYZER_1, ANALYZER_2 }, new int[] { 0, 1, 0 });

        assertEquals(ANALYZER_1, descriptor.analyzerIdAt(0));
        assertEquals(ANALYZER_2, descriptor.analyzerIdAt(1));
        assertEquals(ANALYZER_1, descriptor.analyzerIdAt(2));
        assertEquals(0, descriptor.analyzerOrdinalAt(0));
        assertEquals(1, descriptor.analyzerOrdinalAt(1));
        assertEquals(0, descriptor.analyzerOrdinalAt(2));
        assertEquals(1, descriptor.analyzerOrdinalOf(ANALYZER_2));
        assertEquals(-1, descriptor.analyzerOrdinalOf(ANALYZER_3));
    }

    @Test
    void localLexiconDescriptorDefensivelyCopiesAnalyzerOrdinalState() {
        final ResidentPersistentLocalLexicon.Descriptor descriptor =
                localLexiconDescriptor(new AnalyzerId[] { ANALYZER_1, ANALYZER_2 }, new int[] { 0, 1, 0 });
        final AnalyzerId[] analyzerTable = descriptor.analyzerTable();
        final int[] analyzerOrdinals = descriptor.analyzerOrdinals();

        analyzerTable[0] = ANALYZER_3;
        analyzerOrdinals[0] = 1;

        assertEquals(ANALYZER_1, descriptor.analyzerIdAt(0));
        assertEquals(0, descriptor.analyzerOrdinalAt(0));
    }

    @Test
    void localLexiconDescriptorRejectsDuplicateAnalyzerTableEntries() {
        assertThrows(
                IllegalArgumentException.class,
                () -> localLexiconDescriptor(new AnalyzerId[] { ANALYZER_2, ANALYZER_2 }, new int[] { 0, 1, 0 }));
    }

    @Test
    void localLexiconDescriptorRejectsInvalidAnalyzerOrdinals() {
        assertThrows(
                IllegalArgumentException.class,
                () -> localLexiconDescriptor(new AnalyzerId[] { ANALYZER_2 }, new int[] { 0, 1, 0 }));
    }

    @Test
    void collisionValidatorRejectsSamePhysicalKeyAcrossAnalyzerOrdinals() throws IOException {
        final Path arena = this.tempDir.resolve("collision-arena.bin");
        Files.write(arena, "alphabeta".getBytes(StandardCharsets.UTF_8));

        try (FileChannel channel = FileChannel.open(arena, StandardOpenOption.READ)) {
            assertThrows(CorruptBarrelException.class,
                    () -> ResidentPersistentTermHashCollisionValidator.rejectSameScopeHashWithDifferentBytes(
                            channel,
                            0L,
                            new int[] { 1, 1 },
                            new int[] { 0, 1 },
                            new long[] { 7L, 7L },
                            new long[] { 11L, 11L },
                            new int[] { 0, 5 },
                            new int[] { 5, 4 },
                            "collision"));
        }
    }

    @Test
    void collisionValidatorRejectsSameAnalyzerOrdinalHashWithDifferentBytes() throws IOException {
        final Path arena = this.tempDir.resolve("same-scope-collision-arena.bin");
        Files.write(arena, "alphabeta".getBytes(StandardCharsets.UTF_8));

        try (FileChannel channel = FileChannel.open(arena, StandardOpenOption.READ)) {
            assertThrows(CorruptBarrelException.class,
                    () -> ResidentPersistentTermHashCollisionValidator.rejectSameScopeHashWithDifferentBytes(
                            channel,
                            0L,
                            new int[] { 1, 1 },
                            new int[] { 0, 0 },
                            new long[] { 7L, 7L },
                            new long[] { 11L, 11L },
                            new int[] { 0, 5 },
                            new int[] { 5, 4 },
                            "collision"));
        }
    }

    private ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor canonicalDescriptor(
            final AnalyzerId[] analyzerTable,
            final int[] analyzerOrdinals) {
        return new ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor(
                this.tempDir.resolve("test.gdbb"),
                7L,
                2L,
                128L,
                0L,
                64L,
                128L,
                3,
                96L,
                216L,
                14,
                new int[] { 1, 1, 2 },
                analyzerTable,
                analyzerOrdinals,
                new long[] { 0L, 0L, 0L },
                new long[] { 10L, 20L, 30L },
                new int[] { 0, 5, 9 },
                new int[] { 5, 4, 5 });
    }

    private ResidentPersistentLocalLexicon.Descriptor localLexiconDescriptor(
            final AnalyzerId[] analyzerTable,
            final int[] analyzerOrdinals) {
        return new ResidentPersistentLocalLexicon.Descriptor(
                this.tempDir.resolve("test.gdblx"),
                7L,
                2L,
                4096L,
                0L,
                512L,
                0L,
                3,
                192L,
                360L,
                14,
                new int[] { 1, 1, 2 },
                analyzerTable,
                analyzerOrdinals,
                new long[] { 0L, 0L, 0L },
                new long[] { 10L, 20L, 30L },
                new int[] { 0, 5, 9 },
                new int[] { 5, 4, 5 },
                new int[] { 1, 2, 1 });
    }
}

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

package org.egothor.kernel.resident.internal.posting;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.kernel.api.analysis.AnalyzerId;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;
import org.junit.jupiter.api.Test;

final class ResidentCanonicalTermEvidenceCursorTest {

    private static final AnalyzerId ANALYZER_1 = new AnalyzerId(0L, 0L, 0L, 1L);
    private static final AnalyzerId ANALYZER_2 = new AnalyzerId(0L, 0L, 0L, 2L);

    @Test
    void seekCeilingFindsExactHitWithinScope() throws IOException {
        final Fixture fixture = fixture();
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertTrue(cursor.seekCeiling(1, ANALYZER_1, bytes("alpha"), 0, bytes("alpha").length));

            assertEquals(1, cursor.currentFieldId());
            assertEquals(ANALYZER_1, cursor.currentAnalyzerId());
            assertEquals(10L, cursor.currentTermHashLow());
            assertEquals(1, cursor.currentPostingCount());
            assertTerm(cursor, "alpha");
        }
    }

    @Test
    void seekCeilingFindsNearestGreaterTermWithinScope() throws IOException {
        final Fixture fixture = fixture();
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertTrue(cursor.seekCeiling(1, ANALYZER_1, bytes("alpz"), 0, bytes("alpz").length));

            assertTerm(cursor, "beta");
            assertEquals(20L, cursor.currentTermHashLow());
        }
    }

    @Test
    void seekCeilingMissBeforeFirstTermReturnsFirstGreaterTerm() throws IOException {
        final Fixture fixture = fixture();
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertTrue(cursor.seekCeiling(1, ANALYZER_1, bytes("aardvark"), 0, bytes("aardvark").length));

            assertTerm(cursor, "alpha");
        }
    }

    @Test
    void seekCeilingMissAfterLastTermInScopeIsInvalid() throws IOException {
        final Fixture fixture = fixture();
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertFalse(cursor.seekCeiling(1, ANALYZER_1, bytes("zulu"), 0, bytes("zulu").length));

            assertFalse(cursor.isValid());
        }
    }

    @Test
    void seekCeilingDoesNotCrossFieldOrAnalyzerScope() throws IOException {
        final Fixture fixture = fixture();
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertFalse(cursor.seekCeiling(1, ANALYZER_1, bytes("zulu"), 0, bytes("zulu").length));
            assertTrue(cursor.seekCeiling(1, ANALYZER_2, bytes("alpha"), 0, bytes("alpha").length));

            assertEquals(1, cursor.currentFieldId());
            assertEquals(ANALYZER_2, cursor.currentAnalyzerId());
            assertEquals(40L, cursor.currentTermHashLow());

            assertTrue(cursor.seekCeiling(2, ANALYZER_1, bytes("alpha"), 0, bytes("alpha").length));
            assertEquals(2, cursor.currentFieldId());
            assertEquals(ANALYZER_1, cursor.currentAnalyzerId());
        }
    }

    @Test
    void nextScansInDeterministicCanonicalByteOrderWithinScope() throws IOException {
        final Fixture fixture = fixture();
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertTrue(cursor.seekCeiling(1, ANALYZER_1, bytes(""), 0, 0));
            assertTerm(cursor, "alpha");

            assertTrue(cursor.next());
            assertTerm(cursor, "beta");

            assertTrue(cursor.next());
            assertTerm(cursor, "delta");

            assertFalse(cursor.next());
            assertFalse(cursor.isValid());
        }
    }

    @Test
    void prefixScanStopsWhenCurrentTermLeavesPrefixRange() throws IOException {
        final Fixture fixture = fixture();
        final byte[] prefix = bytes("al");
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertTrue(cursor.seekCeiling(1, ANALYZER_1, prefix, 0, prefix.length));
            assertTrue(cursor.currentTermHasPrefix(prefix, 0, prefix.length));
            assertTerm(cursor, "alpha");

            assertTrue(cursor.next());
            assertFalse(cursor.currentTermHasPrefix(prefix, 0, prefix.length));
            assertTerm(cursor, "beta");
        }
    }

    @Test
    void cursorUsesUnsignedByteOrdering() throws IOException {
        final Fixture fixture = fixture();
        final byte[] afterAsciiByte = new byte[] {0x7f, 0x00};
        final byte[] highBitByte = new byte[] {(byte) 0x80};
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertTrue(cursor.seekCeiling(3, ANALYZER_1, afterAsciiByte, 0, afterAsciiByte.length));
            assertEquals(70L, cursor.currentTermHashLow());
            assertArrayEquals(highBitByte, currentBytes(cursor));

            assertTrue(cursor.seekCeiling(3, ANALYZER_1, highBitByte, 0, highBitByte.length));
            assertEquals(70L, cursor.currentTermHashLow());
        }
    }

    @Test
    void sameCanonicalBytesInDifferentScopesRemainDistinct() throws IOException {
        final Fixture fixture = fixture();
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            final byte[] alpha = bytes("alpha");
            assertTrue(cursor.seekCeiling(1, ANALYZER_1, alpha, 0, alpha.length));
            assertEquals(10L, cursor.currentTermHashLow());

            assertTrue(cursor.seekCeiling(1, ANALYZER_2, alpha, 0, alpha.length));
            assertEquals(40L, cursor.currentTermHashLow());

            assertTrue(cursor.seekCeiling(2, ANALYZER_1, alpha, 0, alpha.length));
            assertEquals(50L, cursor.currentTermHashLow());
        }
    }

    @Test
    void copiedCurrentTermBytesCannotMutateCursorStorage() throws IOException {
        final Fixture fixture = fixture();
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(fixture.index, fixture.evidence)) {
            assertTrue(cursor.seekCeiling(1, ANALYZER_1, bytes("alpha"), 0, bytes("alpha").length));
            final byte[] first = currentBytes(cursor);
            first[0] = 'z';

            assertTerm(cursor, "alpha");
        }
    }

    @Test
    void emptyEvidenceCursorHandlesSeekSafely() throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                0,
                new int[0],
                new long[0],
                new long[0],
                new int[] {0},
                new int[0],
                new int[0]);
        try (ResidentLocalLexiconCursor cursor =
                new ResidentCanonicalTermEvidenceCursor(index, ResidentCanonicalTermEvidence.EMPTY)) {
            assertFalse(cursor.seekCeiling(1, ANALYZER_1, bytes("alpha"), 0, bytes("alpha").length));
            assertFalse(cursor.isValid());
        }
    }

    private static Fixture fixture() {
        final byte[][] terms = new byte[][] {
                bytes("alpha"),
                bytes("beta"),
                bytes("delta"),
                bytes("alpha"),
                bytes("alpha"),
                new byte[] {0x7f},
                new byte[] {(byte) 0x80}
        };
        final int[] fieldIds = new int[] {1, 1, 1, 1, 2, 3, 3};
        final AnalyzerId[] analyzerIds = new AnalyzerId[] {ANALYZER_1, ANALYZER_1, ANALYZER_1, ANALYZER_2, ANALYZER_1, ANALYZER_1, ANALYZER_1};
        final long[] highs = new long[] {0L, 0L, 0L, 0L, 0L, 0L, 0L};
        final long[] lows = new long[] {10L, 20L, 30L, 40L, 50L, 60L, 70L};
        final int[] offsets = new int[terms.length];
        final int[] lengths = new int[terms.length];
        int arenaLength = 0;
        for (int index = 0; index < terms.length; index++) {
            offsets[index] = arenaLength;
            lengths[index] = terms[index].length;
            arenaLength += terms[index].length;
        }
        final byte[] arena = new byte[arenaLength];
        for (int index = 0; index < terms.length; index++) {
            System.arraycopy(terms[index], 0, arena, offsets[index], terms[index].length);
        }
        final ResidentCanonicalTermEvidence evidence = new ResidentCanonicalTermEvidence(
                fieldIds,
                analyzerIds,
                highs,
                lows,
                offsets,
                lengths,
                arena);
        final int[] starts = new int[] {0, 1, 2, 3, 4, 5, 6, 7};
        final int[] localDocIds = new int[] {0, 0, 0, 0, 0, 0, 0};
        final int[] frequencies = new int[] {1, 1, 1, 1, 1, 1, 1};
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                64,
                1,
                fieldIds,
                highs,
                lows,
                starts,
                localDocIds,
                frequencies);
        return new Fixture(index, evidence);
    }

    private static void assertTerm(final ResidentLocalLexiconCursor cursor, final String expected) throws IOException {
        assertArrayEquals(bytes(expected), currentBytes(cursor));
    }

    private static byte[] currentBytes(final ResidentLocalLexiconCursor cursor) throws IOException {
        final byte[] bytes = new byte[cursor.currentTermByteLength()];
        cursor.copyCurrentTermBytes(bytes, 0);
        return bytes;
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private record Fixture(ResidentEncodedPostingIndex index, ResidentCanonicalTermEvidence evidence) {
    }
}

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

package org.egothor.kernel.analysis.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

final class TextCharsetCandidateTrackerTest {

    private static final String CZECH_TEXT = "Prilis zlutoucky kun upel dabelske ody. "
            + "Příliš žluťoučký kůň úpěl ďábelské ódy.";

    @Test
    void defaultProfileContainsRequiredCandidatesInDeterministicOrder() {
        final TextCharsetDetectionProfile profile = TextCharsetDetectionProfile.defaults();

        assertEquals(List.of(
                TextCharsetCandidate.UTF_8,
                TextCharsetCandidate.WINDOWS_1250,
                TextCharsetCandidate.IBM852,
                TextCharsetCandidate.ISO_8859_2,
                TextCharsetCandidate.WINDOWS_1252,
                TextCharsetCandidate.ISO_8859_1), profile.candidates());
        assertEquals(6, profile.initialMask().count());
    }

    @Test
    void profileValidationRejectsEmptyDuplicateAndInvalidDiagnosticLimit() {
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionProfile(List.of(), 4));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8,
                TextCharsetCandidate.UTF_8), 4));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8), 0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8), -1));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8), TextCharsetDetectionProfile.MAX_RETAINED_DIAGNOSTICS + 1));
        final TextCharsetDetectionProfile maximumDiagnostics = new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8), TextCharsetDetectionProfile.MAX_RETAINED_DIAGNOSTICS);
        assertEquals(TextCharsetDetectionProfile.MAX_RETAINED_DIAGNOSTICS, maximumDiagnostics.maxDiagnostics());
    }

    @Test
    void requiredJdkCharsetsAreAvailableByConstruction() {
        for (TextCharsetCandidate candidate : TextCharsetCandidate.values()) {
            assertTrue(Charset.isSupported(candidate.stableName()));
            assertEquals(candidate.charset(), Charset.forName(candidate.stableName()));
        }
    }

    @Test
    void candidateMaskSupportsContainsCountEmptyAndExternalCombination() {
        final TextCharsetCandidateMask utf8 = TextCharsetCandidateMask.of(TextCharsetCandidate.UTF_8);
        final TextCharsetCandidateMask cp1250 = TextCharsetCandidateMask.of(TextCharsetCandidate.WINDOWS_1250);
        final TextCharsetCandidateMask combined = utf8.or(cp1250);

        assertTrue(TextCharsetCandidateMask.empty().isEmpty());
        assertTrue(combined.contains(TextCharsetCandidate.UTF_8));
        assertTrue(combined.contains(TextCharsetCandidate.WINDOWS_1250));
        assertEquals(2, combined.count());
        assertEquals(1, combined.without(TextCharsetCandidate.UTF_8).count());
        assertEquals(1, combined.and(utf8).count());
        assertNotEquals(0L, combined.bits());
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetCandidateMask(1L << 20));
    }

    @Test
    void asciiKeepsMultipleCandidatesPlausibleAndAmbiguous() {
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();
        tracker.accept("plain ascii text\n".getBytes(StandardCharsets.US_ASCII), 0, "plain ascii text\n".length());

        final TextCharsetDetectionSnapshot snapshot = tracker.snapshot();

        assertTrue(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertTrue(snapshot.isActive(TextCharsetCandidate.WINDOWS_1250));
        assertTrue(snapshot.isActive(TextCharsetCandidate.IBM852));
        assertTrue(snapshot.ambiguous());
        assertTrue(snapshot.bestCandidate().isEmpty());
    }

    @Test
    void validUtf8CentralEuropeanTextPrefersUtf8() {
        final TextCharsetDetectionSnapshot snapshot = finished(CZECH_TEXT.getBytes(StandardCharsets.UTF_8));

        assertTrue(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertFalse(snapshot.ambiguous());
        assertEquals(TextCharsetCandidate.UTF_8, snapshot.bestCandidate().orElseThrow());
    }

    @Test
    void invalidUtf8DeactivatesUtf8() {
        final byte[] bytes = {(byte) 0xC3, 0x28};
        final TextCharsetDetectionSnapshot snapshot = finished(bytes);

        assertFalse(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertTrue(hasDiagnostic(snapshot, TextCharsetDiagnosticCode.INVALID_UTF8_SEQUENCE));
    }

    @Test
    void splitUtf8MultibyteSequenceRemainsValidAcrossChunks() {
        final byte[] bytes = "kůň".getBytes(StandardCharsets.UTF_8);
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();

        tracker.accept(bytes, 0, 2);
        assertTrue(tracker.isActive(TextCharsetCandidate.UTF_8));
        tracker.accept(bytes, 2, bytes.length - 2);
        final TextCharsetDetectionSnapshot snapshot = tracker.finish();

        assertTrue(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertFalse(hasDiagnostic(snapshot, TextCharsetDiagnosticCode.INVALID_UTF8_SEQUENCE));
        assertFalse(hasDiagnostic(snapshot, TextCharsetDiagnosticCode.INCOMPLETE_UTF8_SEQUENCE));
    }

    @Test
    void truncatedFinalUtf8SequenceIsDiagnosedAtEndOfInput() {
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();
        tracker.accept(new byte[] {(byte) 0xE2, (byte) 0x82}, 0, 2);

        assertTrue(tracker.snapshot().isActive(TextCharsetCandidate.UTF_8));
        final TextCharsetDetectionSnapshot snapshot = tracker.finish();

        assertFalse(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertTrue(hasDiagnostic(snapshot, TextCharsetDiagnosticCode.INCOMPLETE_UTF8_SEQUENCE));
    }

    @Test
    void windows1250CentralEuropeanTextPrefersWindows1250WhenUtf8IsInvalid() {
        final TextCharsetDetectionSnapshot snapshot = finished(CZECH_TEXT.getBytes(Charset.forName("windows-1250")));

        assertFalse(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertTrue(snapshot.isActive(TextCharsetCandidate.WINDOWS_1250));
        assertEquals(TextCharsetCandidate.WINDOWS_1250, snapshot.bestCandidate().orElseThrow());
    }

    @Test
    void cp852CentralEuropeanTextPrefersIbm852WhenUtf8IsInvalid() {
        final TextCharsetDetectionSnapshot snapshot = finished(CZECH_TEXT.getBytes(Charset.forName("IBM852")));

        assertFalse(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertTrue(snapshot.isActive(TextCharsetCandidate.IBM852));
        assertEquals(TextCharsetCandidate.IBM852, snapshot.bestCandidate().orElseThrow());
    }

    @Test
    void iso88592CentralEuropeanTextPrefersIso88592WhenUtf8IsInvalid() {
        final TextCharsetDetectionSnapshot snapshot = finished(CZECH_TEXT.getBytes(Charset.forName("ISO-8859-2")));

        assertFalse(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertTrue(snapshot.isActive(TextCharsetCandidate.ISO_8859_2));
        assertEquals(TextCharsetCandidate.ISO_8859_2, snapshot.bestCandidate().orElseThrow());
    }

    @Test
    void byteBufferAcceptDoesNotMoveCallerPositionAndExposesPartialState() {
        final byte[] bytes = CZECH_TEXT.getBytes(Charset.forName("windows-1250"));
        final ByteBuffer buffer = ByteBuffer.wrap(bytes);
        buffer.position(2);

        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();
        tracker.accept(buffer);
        final TextCharsetDetectionSnapshot snapshot = tracker.snapshot();

        assertEquals(2, buffer.position());
        assertEquals(bytes.length - 2L, snapshot.consumedByteCount());
        assertFalse(snapshot.isActive(TextCharsetCandidate.UTF_8));
        assertTrue(snapshot.isActive(TextCharsetCandidate.WINDOWS_1250));
    }

    @Test
    void stableSingleByteAmbiguityDoesNotChooseRestartOrFallback() {
        final TextCharsetDetectionProfile profile = new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.WINDOWS_1250,
                TextCharsetCandidate.ISO_8859_2), 8);
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker(profile);
        tracker.accept("ascii only".getBytes(StandardCharsets.US_ASCII), 0, "ascii only".length());

        final TextCharsetDetectionSnapshot snapshot = tracker.finish();

        assertTrue(snapshot.ambiguous());
        assertTrue(snapshot.bestCandidate().isEmpty());
        assertEquals(0, snapshot.score(TextCharsetCandidate.WINDOWS_1250));
        assertEquals(0, snapshot.score(TextCharsetCandidate.ISO_8859_2));
    }

    @Test
    void resultExposesCurrentCandidateViabilityScoresAndRanksWithoutTriedState() {
        final byte[] bytes = CZECH_TEXT.getBytes(Charset.forName("windows-1250"));
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();
        tracker.accept(bytes, 0, bytes.length);

        final TextCharsetDetectionSnapshot snapshot = tracker.finish();

        assertTrue(snapshot.activeMask().contains(TextCharsetCandidate.WINDOWS_1250));
        assertFalse(snapshot.activeMask().contains(TextCharsetCandidate.UTF_8));
        assertTrue(snapshot.score(TextCharsetCandidate.WINDOWS_1250) > snapshot.score(TextCharsetCandidate.ISO_8859_1));
        assertTrue(snapshot.scores().stream().anyMatch(score -> score.candidate() == TextCharsetCandidate.WINDOWS_1250
                && score.active()
                && score.rank() == 1));
        assertThrows(IllegalStateException.class, () -> tracker.accept((byte) 0));
    }

    @Test
    void snapshotIsSideEffectFreeAndPostFinishSnapshotRemainsFinalized() {
        final TextCharsetDetectionProfile profile = new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8,
                TextCharsetCandidate.WINDOWS_1250), 2);
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker(profile);
        tracker.accept("abc".getBytes(StandardCharsets.US_ASCII), 0, 3);

        final TextCharsetDetectionSnapshot firstSnapshot = tracker.snapshot();
        final TextCharsetDetectionSnapshot secondSnapshot = tracker.snapshot();

        assertTrue(hasDiagnostic(firstSnapshot, TextCharsetDiagnosticCode.AMBIGUOUS_INPUT));
        assertEquals(firstSnapshot.diagnostics(), secondSnapshot.diagnostics());

        tracker.accept(new byte[] {(byte) 0xFF}, 0, 1);
        final TextCharsetDetectionSnapshot finished = tracker.finish();
        final TextCharsetDetectionSnapshot afterFinish = tracker.snapshot();

        assertFalse(hasDiagnostic(finished, TextCharsetDiagnosticCode.AMBIGUOUS_INPUT));
        assertTrue(hasDiagnostic(finished, TextCharsetDiagnosticCode.INVALID_UTF8_SEQUENCE));
        assertTrue(afterFinish.endOfInput());
        assertEquals(finished.diagnostics(), afterFinish.diagnostics());
    }

    @Test
    void maxDiagnosticsIsEnforcedAndNoRawLargeInputIsStored() {
        final TextCharsetDetectionProfile profile = new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8), 1);
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker(profile);
        tracker.accept(new byte[] {(byte) 0xFF}, 0, 1);

        final TextCharsetDetectionSnapshot snapshot = tracker.finish();

        assertTrue(snapshot.diagnostics().size() <= 1);
        assertTrue(snapshot.discardedDiagnosticCount() > 0);
        assertTrue(hasDiagnostic(snapshot, TextCharsetDiagnosticCode.DIAGNOSTIC_LIMIT_REACHED));
        for (TextCharsetDiagnostic diagnostic : snapshot.diagnostics()) {
            assertFalse(diagnostic.message().contains("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));
            assertTrue(diagnostic.message().length() <= 256);
        }
    }

    @Test
    void noActiveCandidatesPathIsControlled() {
        final TextCharsetDetectionProfile profile = new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8), 8);
        final TextCharsetDetectionSnapshot snapshot = finished(profile, new byte[] {(byte) 0xFF});

        assertTrue(snapshot.activeMask().isEmpty());
        assertTrue(snapshot.bestCandidate().isEmpty());
        assertTrue(hasDiagnostic(snapshot, TextCharsetDiagnosticCode.NO_ACTIVE_CANDIDATES));
    }

    @Test
    void diagnosticOffsetsAreZeroBasedOrUnknownWhenNotByteSpecific() {
        final TextCharsetDetectionSnapshot invalid = finished(new byte[] {(byte) 0xC3, 0x28});
        assertEquals(1L, diagnostic(invalid, TextCharsetDiagnosticCode.INVALID_UTF8_SEQUENCE).byteOffset());

        final TextCharsetDetectionProfile utf8Only = new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8), 8);
        final TextCharsetDetectionSnapshot noActive = finished(utf8Only, new byte[] {(byte) 0xFF});
        assertEquals(0L, diagnostic(noActive, TextCharsetDiagnosticCode.NO_ACTIVE_CANDIDATES).byteOffset());

        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker(utf8Only);
        tracker.accept(new byte[] {(byte) 0xE2, (byte) 0x82}, 0, 2);
        final TextCharsetDetectionSnapshot incomplete = tracker.finish();
        assertEquals(0L, diagnostic(incomplete, TextCharsetDiagnosticCode.INCOMPLETE_UTF8_SEQUENCE).byteOffset());

        final TextCharsetDetectionSnapshot ambiguous = finished("abc".getBytes(StandardCharsets.US_ASCII));
        assertEquals(
                TextCharsetDiagnostic.UNKNOWN_BYTE_OFFSET,
                diagnostic(ambiguous, TextCharsetDiagnosticCode.AMBIGUOUS_INPUT).byteOffset());
    }

    @Test
    void immutablePublicCollectionsRejectMutation() {
        final ArrayList<TextCharsetCandidate> candidates = new ArrayList<>();
        candidates.add(TextCharsetCandidate.UTF_8);
        final TextCharsetDetectionProfile profile = new TextCharsetDetectionProfile(candidates, 4);
        candidates.add(TextCharsetCandidate.WINDOWS_1250);

        assertEquals(List.of(TextCharsetCandidate.UTF_8), profile.candidates());
        assertThrows(UnsupportedOperationException.class, () -> profile.candidates().add(TextCharsetCandidate.IBM852));

        final TextCharsetDetectionSnapshot snapshot = finished(profile, "abc".getBytes(StandardCharsets.US_ASCII));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.scores().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.diagnostics().clear());
    }

    @Test
    void snapshotConstructorRejectsImpossiblePublicStates() {
        final TextCharsetDetectionProfile profile = new TextCharsetDetectionProfile(List.of(
                TextCharsetCandidate.UTF_8,
                TextCharsetCandidate.WINDOWS_1250), 4);
        final TextCharsetCandidateMask both = profile.initialMask();
        final List<TextCharsetCandidateScore> validScores = List.of(
                new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, true, 1, 1),
                new TextCharsetCandidateScore(TextCharsetCandidate.WINDOWS_1250, true, 0, 2));

        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                TextCharsetCandidateMask.of(TextCharsetCandidate.IBM852),
                validScores,
                false,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                both,
                List.of(new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, true, 1, 1)),
                false,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                both,
                List.of(
                        new TextCharsetCandidateScore(TextCharsetCandidate.WINDOWS_1250, true, 0, 1),
                        new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, true, 1, 2)),
                false,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                both,
                List.of(
                        new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, true, 1, 1),
                        new TextCharsetCandidateScore(TextCharsetCandidate.WINDOWS_1250, true, 0, 1)),
                false,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                both,
                List.of(
                        new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, false, 1, 1),
                        new TextCharsetCandidateScore(TextCharsetCandidate.WINDOWS_1250, true, 0, 2)),
                false,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                new TextCharsetDetectionProfile(List.of(TextCharsetCandidate.UTF_8), 1),
                TextCharsetCandidateMask.of(TextCharsetCandidate.UTF_8),
                List.of(new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, true, 1, 1)),
                false,
                1L,
                false,
                List.of(
                        new TextCharsetDiagnostic(
                                TextCharsetDiagnosticCode.INVALID_UTF8_SEQUENCE,
                                TextCharsetCandidate.UTF_8.stableName(),
                                0L,
                                "First retained diagnostic."),
                        new TextCharsetDiagnostic(
                                TextCharsetDiagnosticCode.NO_ACTIVE_CANDIDATES,
                                "",
                                0L,
                                "Second retained diagnostic.")),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                both,
                List.of(
                        new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, true, 1, 2),
                        new TextCharsetCandidateScore(TextCharsetCandidate.WINDOWS_1250, true, 0, 1)),
                false,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                both,
                List.of(
                        new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, true, 0, 1),
                        new TextCharsetCandidateScore(TextCharsetCandidate.WINDOWS_1250, true, 0, 2)),
                false,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                TextCharsetCandidateMask.empty(),
                List.of(
                        new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, false, 0, 1),
                        new TextCharsetCandidateScore(TextCharsetCandidate.WINDOWS_1250, false, 0, 2)),
                true,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetDetectionSnapshot(
                profile,
                TextCharsetCandidateMask.of(TextCharsetCandidate.WINDOWS_1250),
                List.of(
                        new TextCharsetCandidateScore(TextCharsetCandidate.UTF_8, false, 100, 1),
                        new TextCharsetCandidateScore(TextCharsetCandidate.WINDOWS_1250, true, 0, 2)),
                false,
                1L,
                false,
                List.of(),
                0));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetCandidateScore(
                TextCharsetCandidate.UTF_8,
                true,
                TextCharsetCandidateScore.MAX_SCORE + 1,
                1));
        assertThrows(IllegalArgumentException.class, () -> new TextCharsetCandidateScore(
                TextCharsetCandidate.UTF_8,
                true,
                TextCharsetCandidateScore.MIN_SCORE - 1,
                1));
    }

    @Test
    void saturatedScoresPreserveBoundsNearOverflow() {
        assertEquals(
                TextCharsetCandidateScore.MAX_SCORE,
                TextCharsetCandidateTracker.saturatedScore(TextCharsetCandidateScore.MAX_SCORE - 1, 75));
        assertEquals(
                TextCharsetCandidateScore.MIN_SCORE,
                TextCharsetCandidateTracker.saturatedScore(TextCharsetCandidateScore.MIN_SCORE + 1, -75));
        assertEquals(42, TextCharsetCandidateTracker.saturatedScore(40, 2));
    }

    private static TextCharsetDetectionSnapshot finished(final byte[] bytes) {
        return finished(TextCharsetDetectionProfile.defaults(), bytes);
    }

    private static TextCharsetDetectionSnapshot finished(
            final TextCharsetDetectionProfile profile,
            final byte[] bytes) {
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker(profile);
        tracker.accept(bytes, 0, bytes.length);
        return tracker.finish();
    }

    private static boolean hasDiagnostic(
            final TextCharsetDetectionSnapshot snapshot,
            final TextCharsetDiagnosticCode code) {
        for (TextCharsetDiagnostic diagnostic : snapshot.diagnostics()) {
            if (diagnostic.code() == code) {
                return true;
            }
        }
        return false;
    }

    private static TextCharsetDiagnostic diagnostic(
            final TextCharsetDetectionSnapshot snapshot,
            final TextCharsetDiagnosticCode code) {
        for (TextCharsetDiagnostic diagnostic : snapshot.diagnostics()) {
            if (diagnostic.code() == code) {
                return diagnostic;
            }
        }
        throw new AssertionError("missing diagnostic: " + code);
    }
}

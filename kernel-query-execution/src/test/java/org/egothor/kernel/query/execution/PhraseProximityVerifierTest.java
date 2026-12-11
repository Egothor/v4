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

package org.egothor.kernel.query.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.query.parser.ast.SourceSpan;
import org.junit.jupiter.api.Test;

final class PhraseProximityVerifierTest {

    private static final int FIELD_ID = 2;
    private static final long ALPHA = 11L;
    private static final long BETA = 13L;
    private static final long GAMMA = 17L;

    @Test
    void perfP30TracksStandaloneCandidateIds() throws ReflectiveOperationException {
        final TestPositionAccess access = new TestPositionAccess();
        final PhraseProximityOptions options = options(128, 65536, 1);
        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options, 1);
        final long[] high = highs(ALPHA, BETA);
        final long[] low = lows(ALPHA, BETA);
        final java.util.Set<Integer> reference = new java.util.HashSet<>();
        for (final int doc : new int[] {0, 2, 0, 1, Integer.MAX_VALUE}) {
            reference.add(doc);
            verifier.verifyPhrase(0, FIELD_ID, high, low, 2, doc);
            assertEquals(reference.size(), verifier.verifiedCandidates());
        }
        for (int id = 4; id < 65536; id++) {
            final int doc = id * 311;
            reference.add(doc);
            verifier.verifyPhrase(0, FIELD_ID, high, low, 2, doc);
        }
        assertEquals(65536, reference.size());
        assertEquals(reference.size(), verifier.verifiedCandidates());
        assertEquals(PhraseProximityVerificationStatus.CANDIDATE_DOES_NOT_HAVE_TERM,
                verifier.verifyPhrase(0, FIELD_ID, high, low, 2, 0));
        assertEquals(PhraseProximityVerificationStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                verifier.verifyPhrase(0, FIELD_ID, high, low, 2, 3));
        final java.lang.reflect.Field visited = PhraseProximityVerifier.class.getDeclaredField("visitedDocuments");
        visited.setAccessible(true);
        final Object ids = visited.get(verifier);
        long bytes = 0;
        for (final java.lang.reflect.Field field : ids.getClass().getDeclaredFields()) {
            field.setAccessible(true);
            if (field.get(ids) instanceof int[] ints) {
                bytes += (long) ints.length * Integer.BYTES;
            } else if (field.get(ids) instanceof long[] longs) {
                bytes += (long) longs.length * Long.BYTES;
            }
        }
        assertEquals(524_288L, bytes);
        final PhraseProximityVerifier monotone = new PhraseProximityVerifier(access, options, 1,
                new PhraseProximityVerificationBudget(options));
        assertEquals(null, visited.get(monotone));
    }

    @Test
    void perfP01CountsWithinBudget() {
        final int[] frequent = new int[1_000];
        Arrays.setAll(frequent, index -> index);
        for (final int window : new int[] {1, 128}) {
            final TestPositionAccess access = new TestPositionAccess(evidence(ALPHA, 0, frequent),
                    evidence(BETA, 0, 1));
            final PhraseProximityVerifier verifier = verifier(access, window, 128);
            assertEquals(PhraseProximityVerificationStatus.MATCH, verifier.countPhraseMatches(
                    0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
            assertEquals(1, verifier.matchCount(0));
            assertEquals(2, verifier.decodedPositions());
            final PhraseProximityVerifier limited = verifier(access, window, 1);
            assertEquals(PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED,
                    limited.countPhraseMatches(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
            assertEquals(1, limited.decodedPositions());

            final BoundPhraseProximityClause.BoundPhrase spaced = new BoundPhraseProximityClause.BoundPhrase(
                    FIELD_ID, 0, 0, SourceSpan.emptyAt(0), highs(BETA, ALPHA, ALPHA), lows(BETA, ALPHA, ALPHA),
                    3, new int[] {0, 2, 3});
            final PhraseProximityVerifier bound = verifier(access, window, 512);
            assertEquals(PhraseProximityVerificationStatus.MATCH, bound.countMatches(spaced, 0));
            assertEquals(1, bound.matchCount(0));
            final int[] starts = {0, 5};
            final int[] positions = {2, 3, 7, 8};
            final TestPositionAccess sparse = new TestPositionAccess(evidence(BETA, 0, starts),
                    evidence(ALPHA, 0, positions));
            for (final int gap : new int[] {1, 2}) {
                int expected = 0;
                for (final int start : starts) {
                    if (Arrays.binarySearch(positions, start + gap) >= 0
                            && Arrays.binarySearch(positions, start + gap + 1) >= 0) {
                        expected++;
                    }
                }
                final BoundPhraseProximityClause.BoundPhrase clause = new BoundPhraseProximityClause.BoundPhrase(
                        FIELD_ID, 0, 0, SourceSpan.emptyAt(0), highs(BETA, ALPHA, ALPHA), lows(BETA, ALPHA, ALPHA),
                        3, new int[] {0, gap, gap + 1});
                final PhraseProximityVerifier checked = verifier(sparse, window, 128);
                assertEquals(expected == 0 ? PhraseProximityVerificationStatus.NO_MATCH
                        : PhraseProximityVerificationStatus.MATCH, checked.countMatches(clause, 0));
                assertEquals(expected, checked.matchCount(0));
            }
            final BoundPhraseProximityClause.BoundPhrase adjacent = new BoundPhraseProximityClause.BoundPhrase(
                    FIELD_ID, 0, 0, SourceSpan.emptyAt(0), highs(ALPHA, BETA), lows(ALPHA, BETA), 2);
            final PhraseProximityVerifier counted = verifier(access, window, 128);
            assertEquals(PhraseProximityVerificationStatus.MATCH, counted.countMatches(adjacent, 0));
            assertEquals(1, counted.matchCount(0));
            assertEquals(2, counted.decodedPositions());
        }
    }

    @Test
    void reviewF0030UsesRareOccurrenceSlotInEitherPhraseOrder() {
        for (final boolean rareFirst : new boolean[] {false, true}) {
            final TestPositionAccess access = new TestPositionAccess(evidence(ALPHA, 0, 1, 2, 3, 4, 5, 6, 7),
                    evidence(BETA, 0, 4));
            final long[] terms = rareFirst ? lows(BETA, ALPHA) : lows(ALPHA, BETA);
            final BoundPhraseProximityClause.BoundPhrase phrase = new BoundPhraseProximityClause.BoundPhrase(
                    FIELD_ID, 0, 0, org.egothor.kernel.query.parser.ast.SourceSpan.emptyAt(0),
                    new long[2], terms, 2, new int[] {0, 2});
            final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options(64, 8, 1), 1);
            assertEquals(PhraseProximityVerificationStatus.MATCH, verifier.verify(phrase, 0));
            assertEquals(PhraseProximityVerificationStatus.MATCH, verifier.countMatches(phrase, 0));
            assertEquals(1, verifier.matchCount(0));
        }
    }

    @Test
    void reviewF0016ChargesOnlyPositionsActuallyDecodedAcrossSlots() {
        for (final boolean count : new boolean[] {false, true}) {
            final TestPositionAccess access = new TestPositionAccess(
                    evidence(ALPHA, 0, 10, 20, 30, 40, 50), evidence(BETA, 0, 11, 21, 31, 41, 51));
            final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options(4, 8, 1), 1);
            final PhraseProximityVerificationStatus status = count
                    ? verifier.countPhraseMatches(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0)
                    : verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0);
            assertEquals(count ? PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED
                    : PhraseProximityVerificationStatus.MATCH, status);
            assertEquals(count ? 4 : 2, verifier.decodedPositions());
        }
    }

    @Test
    void phraseVerifierMatchesAdjacentAndRejectsNonAdjacentCandidate() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0, 4),
                evidence(BETA, 0, 1, 7),
                evidence(ALPHA, 1, 0),
                evidence(BETA, 1, 2));
        final PhraseProximityVerifier verifier = verifier(access, 4, 8);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
        assertEquals(
                PhraseProximityVerificationStatus.NO_MATCH,
                verifier.verifyPhrase(1, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 1));
    }

    @Test
    void phraseVerifierMatchesLongShiftedPhrase() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0, 8),
                evidence(BETA, 0, 1, 9),
                evidence(GAMMA, 0, 2, 10));
        final PhraseProximityVerifier verifier = verifier(access, 3, 8);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyPhrase(
                        0,
                        FIELD_ID,
                        highs(ALPHA, BETA, GAMMA),
                        lows(ALPHA, BETA, GAMMA),
                        3,
                        0));
    }

    @Test
    void phraseVerifierUsesIndependentStateForRepeatedTerms() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0, 2),
                evidence(BETA, 0, 1));
        final PhraseProximityVerifier verifier = verifier(access, 3, 8);
        final BoundPhraseProximityClause clause = new BoundPhraseProximityClause.BoundPhrase(
                FIELD_ID,
                0,
                0,
                SourceSpan.emptyAt(0),
                highs(ALPHA, BETA, ALPHA),
                lows(ALPHA, BETA, ALPHA),
                3);

        assertEquals(PhraseProximityVerificationStatus.MATCH, verifier.verify(clause, 0));
    }

    @Test
    void phraseVerifierSupportsOverlappingOccurrences() {
        final TestPositionAccess access = new TestPositionAccess(evidence(ALPHA, 0, 0, 1, 2));
        final PhraseProximityVerifier verifier = verifier(access, 3, 16);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, ALPHA, ALPHA), lows(ALPHA, ALPHA, ALPHA), 3, 0));
    }

    @Test
    void phraseCountModeReportsEveryVerifiedOccurrence() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0, 3, 5),
                evidence(BETA, 0, 1, 4, 6),
                evidence(ALPHA, 1, 0),
                evidence(BETA, 1, 3));
        final PhraseProximityVerifier verifier = verifier(access, 4, 16);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.countPhraseMatches(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
        assertEquals(3, verifier.matchCount(0));
        assertEquals(
                PhraseProximityVerificationStatus.NO_MATCH,
                verifier.countPhraseMatches(1, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 1));
        assertEquals(0, verifier.matchCount(1));
    }

    @Test
    void phraseCountModeDoesNotStopAtFirstOverlappingMatch() {
        final TestPositionAccess access = new TestPositionAccess(evidence(ALPHA, 0, 0, 1, 2, 3));
        final PhraseProximityVerifier verifier = verifier(access, 4, 16);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.countPhraseMatches(
                        0,
                        FIELD_ID,
                        highs(ALPHA, ALPHA, ALPHA),
                        lows(ALPHA, ALPHA, ALPHA),
                        3,
                        0));
        assertEquals(2, verifier.matchCount(0));
        assertTrue(verifier.matchCount(0) > 1);
    }

    @Test
    void phraseVerifierReportsCandidateMissingTerm() {
        final TestPositionAccess access = new TestPositionAccess(evidence(ALPHA, 0, 0));
        final PhraseProximityVerifier verifier = verifier(access, 2, 8);

        assertEquals(
                PhraseProximityVerificationStatus.CANDIDATE_DOES_NOT_HAVE_TERM,
                verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
    }

    @Test
    void proximityVerifierMatchesZeroDistanceAndRejectsReverseOrder() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 1),
                evidence(ALPHA, 1, 2),
                evidence(BETA, 1, 0));
        final PhraseProximityVerifier verifier = verifier(access, 4, 8);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyOrderedProximity(0, FIELD_ID, 0L, ALPHA, 0L, BETA, 0, 0));
        assertEquals(
                PhraseProximityVerificationStatus.NO_MATCH,
                verifier.verifyOrderedProximity(1, FIELD_ID, 0L, ALPHA, 0L, BETA, 0, 1));
    }

    @Test
    void proximityVerifierHonorsDistanceBoundary() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 4),
                evidence(ALPHA, 1, 0),
                evidence(BETA, 1, 5));
        final PhraseProximityVerifier verifier = verifier(access, 4, 8);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyOrderedProximity(0, FIELD_ID, 0L, ALPHA, 0L, BETA, 3, 0));
        assertEquals(
                PhraseProximityVerificationStatus.NO_MATCH,
                verifier.verifyOrderedProximity(1, FIELD_ID, 0L, ALPHA, 0L, BETA, 3, 1));
    }

    @Test
    void proximityCountModeReportsEveryLeftAnchorOccurrence() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0, 2, 7),
                evidence(BETA, 0, 1, 3, 5),
                evidence(ALPHA, 1, 0),
                evidence(BETA, 1, 5));
        final PhraseProximityVerifier verifier = verifier(access, 4, 16);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.countOrderedProximityMatches(0, FIELD_ID, 0L, ALPHA, 0L, BETA, 2, 0));
        assertEquals(2, verifier.matchCount(0));
        assertEquals(
                PhraseProximityVerificationStatus.NO_MATCH,
                verifier.countOrderedProximityMatches(1, FIELD_ID, 0L, ALPHA, 0L, BETA, 2, 1));
        assertEquals(0, verifier.matchCount(1));
    }

    @Test
    void proximityVerifierRejectsDistanceAboveConfiguredLimit() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 1));
        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options(8, 8, 2), 1);

        assertThrows(
                IllegalArgumentException.class,
                () -> verifier.verifyOrderedProximity(0, FIELD_ID, 0L, ALPHA, 0L, BETA, 257, 0));
    }

    @Test
    void proximityVerifierWorksWhenPhraseRetainedTermLimitIsOne() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 1));
        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options(8, 8, 2, 1), 2);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyOrderedProximity(0, FIELD_ID, 0L, ALPHA, 0L, BETA, 0, 0));

        final BoundPhraseProximityClause.BoundOrderedProximity clause =
                new BoundPhraseProximityClause.BoundOrderedProximity(
                        FIELD_ID,
                        1,
                        0,
                        SourceSpan.emptyAt(0),
                        0L,
                        ALPHA,
                        0L,
                        BETA,
                        0);
        assertEquals(PhraseProximityVerificationStatus.MATCH, verifier.verify(clause, 0));

        assertThrows(
                IllegalArgumentException.class,
                () -> verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
    }

    @Test
    void verifierFailsClosedWhenDecodedPositionLimitIsExceeded() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0, 2, 4),
                evidence(BETA, 0, 3));
        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options(2, 8, 2), 1);

        assertEquals(
                PhraseProximityVerificationStatus.DECODED_POSITION_LIMIT_EXCEEDED,
                verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
    }

    @Test
    void verifierAcceptsMatchBeforeDecodedPositionLimitIsExceeded() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0, 2, 4),
                evidence(BETA, 0, 1));
        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options(2, 8, 2), 1);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
    }

    @Test
    void verifierFailsClosedWhenVerifiedCandidateLimitIsExceeded() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 1),
                evidence(ALPHA, 1, 0),
                evidence(BETA, 1, 1));
        final PhraseProximityVerifier verifier = new PhraseProximityVerifier(access, options(8, 1, 2), 2);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
        assertEquals(
                PhraseProximityVerificationStatus.VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                verifier.verifyPhrase(1, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 1));
    }

    @Test
    void matchStateAvoidsDoubleVerificationForSameCandidateAndClause() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0),
                evidence(BETA, 0, 1));
        final PhraseProximityVerifier verifier = verifier(access, 2, 8);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.verifyPhrase(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
        assertEquals(1, verifier.verifiedCandidates());
    }

    @Test
    void countStateAvoidsDoubleVerificationForSameCandidateAndClause() {
        final TestPositionAccess access = new TestPositionAccess(
                evidence(ALPHA, 0, 0, 3),
                evidence(BETA, 0, 1, 4));
        final PhraseProximityVerifier verifier = verifier(access, 4, 16);

        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.countPhraseMatches(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
        assertEquals(
                PhraseProximityVerificationStatus.MATCH,
                verifier.countPhraseMatches(0, FIELD_ID, highs(ALPHA, BETA), lows(ALPHA, BETA), 2, 0));
        assertEquals(2, verifier.matchCount(0));
        assertEquals(1, verifier.verifiedCandidates());
    }

    @Test
    void verifierMapsMalformedAndMissingPositionStatuses() {
        final TestPositionAccess malformed = new TestPositionAccess(
                statusEvidence(ALPHA, 0, ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD));
        assertEquals(
                PhraseProximityVerificationStatus.MALFORMED_ACCESSED_RECORD,
                verifier(malformed, 2, 8).verifyPhrase(
                        0,
                        FIELD_ID,
                        highs(ALPHA, BETA),
                        lows(ALPHA, BETA),
                        2,
                        0));

        final TestPositionAccess missing = new TestPositionAccess(
                statusEvidence(ALPHA, 0, ExecutionPositionStatus.MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE));
        assertEquals(
                PhraseProximityVerificationStatus.MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE,
                verifier(missing, 2, 8).verifyPhrase(
                        0,
                        FIELD_ID,
                        highs(ALPHA, BETA),
                        lows(ALPHA, BETA),
                        2,
                        0));
    }

    private static PhraseProximityVerifier verifier(
            final TestPositionAccess access,
            final int windowSize,
            final int maxDecodedPositions) {
        return new PhraseProximityVerifier(access, options(maxDecodedPositions, 64, windowSize), 8);
    }

    private static PhraseProximityOptions options(
            final int maxDecodedPositions,
            final int maxVerifiedCandidates,
            final int positionWindowSize) {
        return options(maxDecodedPositions, maxVerifiedCandidates, positionWindowSize, 16);
    }

    private static PhraseProximityOptions options(
            final int maxDecodedPositions,
            final int maxVerifiedCandidates,
            final int positionWindowSize,
            final int maxRetainedTermsPerPhrase) {
        return new PhraseProximityOptions(
                16,
                64,
                maxRetainedTermsPerPhrase,
                maxDecodedPositions,
                maxVerifiedCandidates,
                256,
                64,
                positionWindowSize);
    }

    private static long[] highs(final long... lows) {
        final long[] highs = new long[lows.length];
        Arrays.fill(highs, 0L);
        return highs;
    }

    private static long[] lows(final long... values) {
        return Arrays.copyOf(values, values.length);
    }

    private static Evidence evidence(final long termHashLow, final int localDocId, final int... positions) {
        return new Evidence(termHashLow, localDocId, positions, ExecutionPositionStatus.SUCCESS);
    }

    private static Evidence statusEvidence(
            final long termHashLow,
            final int localDocId,
            final ExecutionPositionStatus status) {
        return new Evidence(termHashLow, localDocId, new int[0], status);
    }

    private record Evidence(
            long termHashLow,
            int localDocId,
            int[] positions,
            ExecutionPositionStatus resetStatus) {

        private Evidence {
            positions = Arrays.copyOf(Objects.requireNonNull(positions, "positions"), positions.length);
            resetStatus = Objects.requireNonNull(resetStatus, "resetStatus");
        }
    }

    private static final class TestPositionAccess implements ExecutionPositionAccess {

        private final Evidence[] evidences;

        private TestPositionAccess(final Evidence... evidences) {
            this.evidences = Arrays.copyOf(evidences, evidences.length);
        }

        @Override
        public int barrelOrdinal() {
            return 0;
        }

        @Override
        public ExecutionPositionCursor openCursor() {
            return new TestPositionCursor(this.evidences);
        }

        @Override
        public void close() {
        }
    }

    private static final class TestPositionCursor implements ExecutionPositionCursor {

        private final Evidence[] evidences;
        private ExecutionPositionStatus status = ExecutionPositionStatus.EXHAUSTED;
        private int[] positions;
        private int nextPositionIndex;
        private int decodedPositionCount;
        private int shift;

        private TestPositionCursor(final Evidence[] evidences) {
            this.evidences = evidences;
        }

        @Override
        public ExecutionPositionStatus reset(
                final int barrelOrdinal,
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int localDocId,
                final int positionShift,
                final int maxDecodedPositions) {
            this.nextPositionIndex = 0;
            this.decodedPositionCount = 0;
            this.shift = positionShift;
            for (final Evidence evidence : this.evidences) {
                if (evidence.localDocId == localDocId && evidence.termHashLow == termHashLow) {
                    if (evidence.resetStatus != ExecutionPositionStatus.SUCCESS) {
                        this.status = evidence.resetStatus;
                        return this.status;
                    }
                    if (evidence.positions.length > maxDecodedPositions) {
                        this.status = ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED;
                        return this.status;
                    }
                    this.positions = evidence.positions;
                    this.status = ExecutionPositionStatus.SUCCESS;
                    return this.status;
                }
            }
            this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
            return this.status;
        }

        @Override
        public int fillNext(final ExecutionPositionWindow window) {
            return fill(window, false, 0);
        }

        @Override
        public int advanceTo(final int transformedTarget, final ExecutionPositionWindow window) {
            return fill(window, true, transformedTarget);
        }

        @Override
        public ExecutionPositionStatus status() {
            return this.status;
        }

        private int fill(
                final ExecutionPositionWindow window,
                final boolean advance,
                final int transformedTarget) {
            if (this.status != ExecutionPositionStatus.SUCCESS) {
                return 0;
            }
            if (advance) {
                while (this.nextPositionIndex < this.positions.length
                        && this.positions[this.nextPositionIndex] + this.shift < transformedTarget) {
                    this.nextPositionIndex++;
                    this.decodedPositionCount++;
                }
            }
            final int remaining = this.positions.length - this.nextPositionIndex;
            if (remaining <= 0) {
                window.replaceState(0, this.shift, this.positions.length, this.decodedPositionCount, true);
                this.status = ExecutionPositionStatus.EXHAUSTED;
                return 0;
            }
            final int filled = Math.min(window.positions().length, remaining);
            System.arraycopy(this.positions, this.nextPositionIndex, window.positions(), 0, filled);
            this.nextPositionIndex += filled;
            this.decodedPositionCount += filled;
            final boolean exhausted = this.nextPositionIndex == this.positions.length;
            window.replaceState(filled, this.shift, this.positions.length, this.decodedPositionCount, exhausted);
            if (exhausted) {
                this.status = ExecutionPositionStatus.EXHAUSTED;
            }
            return filled;
        }
    }
}

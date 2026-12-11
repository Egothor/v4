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

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable snapshot of byte-oriented charset candidate tracking state.
 *
 * <p>A snapshot reports the bytes observed so far, the active candidate mask, deterministic
 * heuristic scores and ranks, ambiguity state, and bounded safe diagnostics. It is not a final
 * charset selection and it is not restart policy. A producer that owns a byte source, declared
 * charset, parser lifecycle, or replay buffer must decide whether to continue, restart, or fall
 * back by combining this snapshot with caller-owned policy.</p>
 *
 * <p>Snapshots are immutable and thread-safe. Lists returned by accessors are immutable defensive
 * copies. The score list must contain exactly one score for each profile candidate in profile
 * order, with complete unique ranks from {@code 1} to the candidate count. Scores are
 * deterministic heuristic evidence values, not probabilities; ASCII-only input intentionally
 * remains ambiguous when multiple configured candidates are still valid.</p>
 *
 * @param profile immutable profile used by the tracker
 * @param activeMask candidates that remain byte-valid
 * @param scores deterministic candidate scores and ranks
 * @param ambiguous whether evidence is insufficient for a unique active best candidate
 * @param consumedByteCount number of bytes accepted by the tracker
 * @param endOfInput whether the snapshot was produced after end-of-input finalization
 * @param diagnostics retained bounded diagnostics
 * @param discardedDiagnosticCount diagnostics discarded because of the profile bound
 */
public record TextCharsetDetectionSnapshot(
        TextCharsetDetectionProfile profile,
        TextCharsetCandidateMask activeMask,
        List<TextCharsetCandidateScore> scores,
        boolean ambiguous,
        long consumedByteCount,
        boolean endOfInput,
        List<TextCharsetDiagnostic> diagnostics,
        int discardedDiagnosticCount) {

    /**
     * Creates an immutable snapshot.
     *
     * @param profile immutable profile used by the tracker
     * @param activeMask active candidate mask
     * @param scores deterministic candidate scores and ranks
     * @param ambiguous ambiguity flag
     * @param consumedByteCount observed byte count
     * @param endOfInput whether end of input was finalized
     * @param diagnostics retained diagnostics
     * @param discardedDiagnosticCount discarded diagnostic count
     * @throws NullPointerException if a reference argument or retained list element is {@code null}
     * @throws IllegalArgumentException if a count is negative, diagnostics exceed the profile
     *         bound, active-mask bits are outside the profile, scores do not exactly match profile
     *         candidates, ranks are incomplete or inconsistent with deterministic score order, or
     *         {@code ambiguous} does not match active score ties
     */
    public TextCharsetDetectionSnapshot {
        profile = Objects.requireNonNull(profile, "profile");
        activeMask = Objects.requireNonNull(activeMask, "activeMask");
        scores = List.copyOf(Objects.requireNonNull(scores, "scores"));
        diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
        for (TextCharsetCandidateScore score : scores) {
            Objects.requireNonNull(score, "score");
        }
        for (TextCharsetDiagnostic diagnostic : diagnostics) {
            Objects.requireNonNull(diagnostic, "diagnostic");
        }
        if (consumedByteCount < 0L) {
            throw new IllegalArgumentException("consumedByteCount must not be negative: " + consumedByteCount);
        }
        if (discardedDiagnosticCount < 0) {
            throw new IllegalArgumentException(
                    "discardedDiagnosticCount must not be negative: " + discardedDiagnosticCount);
        }
        if (diagnostics.size() > profile.maxDiagnostics()) {
            throw new IllegalArgumentException("diagnostics exceed the profile maximum diagnostic count.");
        }
        validateActiveMask(profile, activeMask);
        validateScores(profile, activeMask, scores, ambiguous);
    }

    /**
     * Returns whether the supplied candidate remains active in this snapshot.
     *
     * @param candidate candidate to test
     * @return {@code true} if the candidate remains active
     * @throws NullPointerException if {@code candidate} is {@code null}
     */
    public boolean isActive(final TextCharsetCandidate candidate) {
        return this.activeMask.contains(candidate);
    }

    /**
     * Returns the score for a configured candidate.
     *
     * @param candidate candidate to inspect
     * @return deterministic heuristic score
     * @throws NullPointerException if {@code candidate} is {@code null}
     * @throws IllegalArgumentException if the candidate is not part of the profile
     */
    public int score(final TextCharsetCandidate candidate) {
        final TextCharsetCandidate checkedCandidate = Objects.requireNonNull(candidate, "candidate");
        for (TextCharsetCandidateScore candidateScore : this.scores) {
            if (candidateScore.candidate() == checkedCandidate) {
                return candidateScore.score();
            }
        }
        throw new IllegalArgumentException("candidate is not part of the profile: " + checkedCandidate.stableName());
    }

    /**
     * Returns the unique best candidate when the snapshot is not ambiguous.
     *
     * <p>The method returns an empty value for ASCII-only ambiguity, score ties, and no-active
     * candidate states. It does not select a restart or fallback charset.</p>
     *
     * @return unique best candidate, or empty when ambiguous or unavailable
     */
    public Optional<TextCharsetCandidate> bestCandidate() {
        if (this.ambiguous || this.activeMask.isEmpty()) {
            return Optional.empty();
        }
        for (TextCharsetCandidateScore candidateScore : this.scores) {
            if (candidateScore.active() && candidateScore.rank() == 1) {
                return Optional.of(candidateScore.candidate());
            }
        }
        return Optional.empty();
    }

    private static void validateActiveMask(
            final TextCharsetDetectionProfile profile,
            final TextCharsetCandidateMask activeMask) {
        if ((activeMask.bits() & ~profile.initialMask().bits()) != 0L) {
            throw new IllegalArgumentException("activeMask contains a candidate outside the profile.");
        }
    }

    private static void validateScores(
            final TextCharsetDetectionProfile profile,
            final TextCharsetCandidateMask activeMask,
            final List<TextCharsetCandidateScore> scores,
            final boolean ambiguous) {
        final int candidateCount = profile.candidates().size();
        if (scores.size() != candidateCount) {
            throw new IllegalArgumentException("scores must contain exactly one entry per profile candidate.");
        }
        final boolean[] seenRanks = new boolean[candidateCount + 1];
        for (int index = 0; index < candidateCount; index++) {
            final TextCharsetCandidateScore score = scores.get(index);
            final TextCharsetCandidate expectedCandidate = profile.candidates().get(index);
            if (score.candidate() != expectedCandidate) {
                throw new IllegalArgumentException("scores must be in profile candidate order.");
            }
            if (score.active() != activeMask.contains(expectedCandidate)) {
                throw new IllegalArgumentException("score active flag must match activeMask.");
            }
            final int rank = score.rank();
            if (rank > candidateCount || seenRanks[rank]) {
                throw new IllegalArgumentException("score ranks must be unique and within the candidate count.");
            }
            seenRanks[rank] = true;
        }
        validateDeterministicRanks(scores);
        final boolean expectedAmbiguous = expectedAmbiguous(scores);
        if (ambiguous != expectedAmbiguous) {
            throw new IllegalArgumentException("ambiguous must match active candidate scores.");
        }
    }

    private static void validateDeterministicRanks(final List<TextCharsetCandidateScore> scores) {
        final int candidateCount = scores.size();
        final boolean[] assigned = new boolean[candidateCount];
        for (int rank = 1; rank <= candidateCount; rank++) {
            int bestIndex = -1;
            for (int index = 0; index < candidateCount; index++) {
                if (assigned[index]) {
                    continue;
                }
                if (bestIndex < 0 || compareForRank(scores.get(index), index, scores.get(bestIndex), bestIndex) < 0) {
                    bestIndex = index;
                }
            }
            assigned[bestIndex] = true;
            if (scores.get(bestIndex).rank() != rank) {
                throw new IllegalArgumentException("score ranks must match deterministic ranking.");
            }
        }
    }

    private static int compareForRank(
            final TextCharsetCandidateScore leftScore,
            final int leftIndex,
            final TextCharsetCandidateScore rightScore,
            final int rightIndex) {
        if (leftScore.active() != rightScore.active()) {
            return leftScore.active() ? -1 : 1;
        }
        if (leftScore.score() != rightScore.score()) {
            return Integer.compare(rightScore.score(), leftScore.score());
        }
        return Integer.compare(leftIndex, rightIndex);
    }

    private static boolean expectedAmbiguous(final List<TextCharsetCandidateScore> scores) {
        int activeCount = 0;
        int bestScore = Integer.MIN_VALUE;
        int bestScoreCount = 0;
        for (TextCharsetCandidateScore score : scores) {
            if (!score.active()) {
                continue;
            }
            activeCount++;
            if (score.score() > bestScore) {
                bestScore = score.score();
                bestScoreCount = 1;
            } else if (score.score() == bestScore) {
                bestScoreCount++;
            }
        }
        return activeCount > 1 && bestScoreCount != 1;
    }
}

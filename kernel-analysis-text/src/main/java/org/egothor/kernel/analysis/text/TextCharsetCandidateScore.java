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

import java.util.Objects;

/**
 * Immutable score and rank for one charset candidate in a detection snapshot.
 *
 * <p>Scores are deterministic heuristic evidence values, not probabilities and not production
 * language-model confidence. Scores are bounded to a fixed signed integer range so long inputs
 * cannot wrap and invert deterministic ranks. Ranks are assigned from the configured candidate
 * order after sorting active candidates by descending score and using configuration order as the
 * stable tie-break. Inactive candidates are ranked after active candidates. The record is immutable
 * and thread-safe.</p>
 *
 * @param candidate candidate described by this score
 * @param active whether the candidate remains byte-valid in the snapshot
 * @param score deterministic bounded heuristic score
 * @param rank one-based deterministic rank within the snapshot
 */
public record TextCharsetCandidateScore(
        TextCharsetCandidate candidate,
        boolean active,
        int score,
        int rank) {

    /**
     * Maximum score value retained by tracker snapshots.
     */
    public static final int MAX_SCORE = 1_000_000_000;

    /**
     * Minimum score value retained by tracker snapshots.
     */
    public static final int MIN_SCORE = -1_000_000_000;

    /**
     * Creates a candidate score.
     *
     * @param candidate candidate described by this score
     * @param active whether the candidate remains active
     * @param score deterministic heuristic score
     * @param rank one-based deterministic rank
     * @throws NullPointerException if {@code candidate} is {@code null}
     * @throws IllegalArgumentException if {@code score} is outside the supported bounded score
     *         range or {@code rank} is not positive
     */
    public TextCharsetCandidateScore {
        candidate = Objects.requireNonNull(candidate, "candidate");
        if (score < MIN_SCORE || score > MAX_SCORE) {
            throw new IllegalArgumentException("score is outside the bounded range.");
        }
        if (rank <= 0) {
            throw new IllegalArgumentException("rank must be positive: " + rank);
        }
    }
}

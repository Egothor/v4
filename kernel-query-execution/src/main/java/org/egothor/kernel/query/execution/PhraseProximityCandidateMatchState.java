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

import java.util.Objects;

final class PhraseProximityCandidateMatchState {

    private final PhraseProximityVerificationStatus[] statuses;
    private final int[] matchCounts;
    private final boolean[] countComplete;
    private final long[] slotGeneration;
    private long generation = 1L;
    private int barrelOrdinal = -1;
    private int localDocId = ExecutionPostingCursor.NO_MORE_DOCS;

    PhraseProximityCandidateMatchState(final int clauseCount) {
        if (clauseCount < 0) {
            throw new IllegalArgumentException("clauseCount must be non-negative: " + clauseCount);
        }
        this.statuses = new PhraseProximityVerificationStatus[clauseCount];
        this.matchCounts = new int[clauseCount];
        this.countComplete = new boolean[clauseCount];
        this.slotGeneration = new long[clauseCount];
    }

    void prepareCandidate(final int candidateBarrelOrdinal, final int candidateLocalDocId) {
        if (candidateBarrelOrdinal < 0) {
            throw new IllegalArgumentException("candidateBarrelOrdinal must be non-negative: " + candidateBarrelOrdinal);
        }
        if (candidateLocalDocId < 0) {
            throw new IllegalArgumentException("candidateLocalDocId must be non-negative: " + candidateLocalDocId);
        }
        if (this.barrelOrdinal != candidateBarrelOrdinal || this.localDocId != candidateLocalDocId) {
            this.barrelOrdinal = candidateBarrelOrdinal;
            this.localDocId = candidateLocalDocId;
            this.generation++;
        }
    }

    void recordStatus(
            final int clauseIndex,
            final PhraseProximityVerificationStatus status) {
        Objects.checkIndex(clauseIndex, this.statuses.length);
        this.slotGeneration[clauseIndex] = this.generation;
        this.statuses[clauseIndex] = Objects.requireNonNull(status, "status");
        this.matchCounts[clauseIndex] = status == PhraseProximityVerificationStatus.MATCH ? 1 : 0;
        this.countComplete[clauseIndex] = status != PhraseProximityVerificationStatus.MATCH;
    }

    void recordCount(
            final int clauseIndex,
            final PhraseProximityVerificationStatus status,
            final int matchCount) {
        Objects.checkIndex(clauseIndex, this.statuses.length);
        if (matchCount < 0) {
            throw new IllegalArgumentException("matchCount must be non-negative: " + matchCount);
        }
        this.slotGeneration[clauseIndex] = this.generation;
        this.statuses[clauseIndex] = Objects.requireNonNull(status, "status");
        this.matchCounts[clauseIndex] = matchCount;
        this.countComplete[clauseIndex] = true;
    }

    boolean hasStatus(final int clauseIndex) {
        Objects.checkIndex(clauseIndex, this.statuses.length);
        return this.slotGeneration[clauseIndex] == this.generation
                && this.statuses[clauseIndex] != PhraseProximityVerificationStatus.UNVERIFIED;
    }

    PhraseProximityVerificationStatus status(final int clauseIndex) {
        Objects.checkIndex(clauseIndex, this.statuses.length);
        return hasStatus(clauseIndex) ? this.statuses[clauseIndex] : PhraseProximityVerificationStatus.UNVERIFIED;
    }

    boolean hasCompleteCount(final int clauseIndex) {
        Objects.checkIndex(clauseIndex, this.countComplete.length);
        return this.slotGeneration[clauseIndex] == this.generation && this.countComplete[clauseIndex];
    }

    int matchCount(final int clauseIndex) {
        Objects.checkIndex(clauseIndex, this.matchCounts.length);
        return this.slotGeneration[clauseIndex] == this.generation ? this.matchCounts[clauseIndex] : 0;
    }

    int localDocId() {
        return this.localDocId;
    }

    int barrelOrdinal() {
        return this.barrelOrdinal;
    }

    int clauseCount() {
        return this.statuses.length;
    }
}

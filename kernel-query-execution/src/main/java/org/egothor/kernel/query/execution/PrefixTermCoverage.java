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

import java.util.Arrays;
import java.util.Objects;

/** Immutable incidence lists in both orders, derived from a complete enumeration in one snapshot. */
final class PrefixTermCoverage {
    private final Object owner;
    private final int terms;
    private final int[] fallbackBarrels;
    private final int[] fallbackRanks;
    private final int[][] barrelsByTerm;
    private final int[][] termsByBarrel;
    private final int[][] ranksByBarrel;

    PrefixTermCoverage(final Object owner, final int terms, final int[][] observations, final boolean[] participates) {
        this.owner = Objects.requireNonNull(owner, "owner");
        if (observations.length != participates.length) {
            throw new IllegalArgumentException("Expected one membership row per barrel.");
        }
        this.terms = terms;
        this.fallbackRanks = new int[observations.length];
        int unknown = 0;
        for (int b = 0; b < observations.length; b++) {
            if (observations[b] == null) {
                this.fallbackRanks[b] = unknown;
                unknown++;
            }
        }
        this.fallbackBarrels = new int[unknown];
        final int[] counts = new int[terms];
        final int[] last = new int[terms];
        Arrays.fill(last, -1);
        for (int b = 0; b < observations.length; b++) {
            if (observations[b] == null) {
                this.fallbackBarrels[this.fallbackRanks[b]] = b;
                continue;
            }
            for (final int term : observations[b]) {
                Objects.checkIndex(term, terms);
                if (!participates[b] || last[term] == b) {
                    throw new IllegalArgumentException("Invalid or repeated local prefix association.");
                }
                last[term] = b;
                counts[term]++;
            }
        }
        this.barrelsByTerm = new int[terms][];
        for (int t = 0; t < terms; t++) {
            this.barrelsByTerm[t] = new int[counts[t]];
        }
        Arrays.fill(counts, 0);
        this.termsByBarrel = new int[observations.length][];
        this.ranksByBarrel = new int[observations.length][];
        for (int b = 0; b < observations.length; b++) {
            if (observations[b] == null) {
                continue;
            }
            this.termsByBarrel[b] = new int[observations[b].length];
            this.ranksByBarrel[b] = new int[observations[b].length];
            for (final int term : observations[b]) {
                this.barrelsByTerm[term][counts[term]] = b;
                counts[term]++;
            }
        }
        final int[] offsets = new int[observations.length];
        for (int t = 0; t < terms; t++) {
            final int[] barrels = this.barrelsByTerm[t];
            for (int rank = 0; rank < barrels.length; rank++) {
                final int b = barrels[rank];
                final int offset = offsets[b];
                this.termsByBarrel[b][offset] = t;
                this.ranksByBarrel[b][offset] = rank;
                offsets[b]++;
            }
        }
    }

    int localCount(final int barrel) {
        return this.termsByBarrel[barrel] == null ? this.terms : this.termsByBarrel[barrel].length;
    }

    int localTerm(final int barrel, final int slot) {
        return this.termsByBarrel[barrel] == null ? slot : this.termsByBarrel[barrel][slot];
    }

    int termRank(final int barrel, final int slot) {
        return this.termsByBarrel[barrel] == null ? barrelCount(slot) + this.fallbackRanks[barrel] : this.ranksByBarrel[barrel][slot];
    }

    int fallbackCount() {
        return this.fallbackBarrels.length;
    }

    int fallbackAt(final int index) {
        return this.fallbackBarrels[index];
    }

    int barrelCount(final int term) {
        return this.barrelsByTerm[term].length;
    }

    int barrelAt(final int term, final int index) {
        return this.barrelsByTerm[term][index];
    }

    int rankOf(final int term, final int barrel) {
        return this.termsByBarrel[barrel] == null ? barrelCount(term) + this.fallbackRanks[barrel]
                : Arrays.binarySearch(this.barrelsByTerm[term], barrel);
    }

    int scoringHash() {
        return 31 * System.identityHashCode(this.owner) + Arrays.deepHashCode(this.termsByBarrel);
    }

    // Capabilities are authenticated by object identity even when a provider overrides equals.
    @SuppressWarnings("PMD.CompareObjectsWithEquals")
    boolean issuedBy(final Object capability) {
        return this.owner == capability;
    }

    boolean sameAssociations(final PrefixTermCoverage other) {
        return other != null && issuedBy(other.owner) && Arrays.deepEquals(this.termsByBarrel, other.termsByBarrel);
    }
}

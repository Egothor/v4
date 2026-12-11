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

import java.util.Objects;
import org.egothor.kernel.ingest.ResidentBarrel;

/**
 * Optional non-authoritative G5 planning probe over resident build-side posting evidence.
 */
final class ResidentG5BuildPlanningProbe {

    private ResidentG5BuildPlanningProbe() {
    }

    static ResidentG5BuildPlanningResult plan(
            final ResidentBarrel barrel,
            final int logicalPageBudgetBytes) {
        Objects.requireNonNull(barrel, "barrel");
        validateLogicalPageBudget(logicalPageBudgetBytes);
        final int termCount = barrel.uniqueTermCount();
        if (termCount == 0) {
            return new ResidentG5BuildPlanningResult(new ResidentG5LogicalPagePlanSet[0]);
        }
        final int[] sortedOldOrdinals = ResidentEncodedPostingIndex.sortedTermOrdinals(barrel);
        final int[] oldToSortedOrdinals = ResidentEncodedPostingIndex.oldToSortedOrdinals(sortedOldOrdinals);
        final ResidentEncodedPostingIndex.AggregatedPostings evidence =
                ResidentEncodedPostingIndex.aggregatePostings(barrel, oldToSortedOrdinals, termCount);
        return planAggregated(barrel, sortedOldOrdinals, evidence, logicalPageBudgetBytes);
    }

    static ResidentG5BuildPlanningResult planAggregated(
            final ResidentBarrel barrel,
            final int[] sortedOldOrdinals,
            final ResidentEncodedPostingIndex.AggregatedPostings evidence,
            final int logicalPageBudgetBytes) {
        Objects.requireNonNull(barrel, "barrel");
        Objects.requireNonNull(sortedOldOrdinals, "sortedOldOrdinals");
        Objects.requireNonNull(evidence, "evidence");
        validateLogicalPageBudget(logicalPageBudgetBytes);
        final int termCount = barrel.uniqueTermCount();
        validateAggregatedEvidence(barrel, sortedOldOrdinals, evidence, termCount);
        final ResidentG5LogicalPagePlanSet[] planSets = new ResidentG5LogicalPagePlanSet[termCount];
        for (int sortedIndex = 0; sortedIndex < termCount; sortedIndex++) {
            final int oldOrdinal = sortedOldOrdinals[sortedIndex];
            final ResidentG5PageOwner owner = ResidentG5PageOwner.fieldTerm(
                    barrel.termFieldIdAt(oldOrdinal),
                    barrel.termHashHighAt(oldOrdinal),
                    barrel.termHashLowAt(oldOrdinal));
            planSets[sortedIndex] = planOwner(
                    owner,
                    logicalPageBudgetBytes,
                    evidence.localDocIds(),
                    evidence.frequencies(),
                    evidence.starts()[sortedIndex],
                    evidence.starts()[sortedIndex + 1]);
        }
        return new ResidentG5BuildPlanningResult(planSets);
    }

    static ResidentG5LogicalPagePlanSet planOwner(
            final ResidentG5PageOwner owner,
            final int logicalPageBudgetBytes,
            final int[] localDocIds,
            final int[] occurrenceCounts,
            final int startInclusive,
            final int endExclusive) {
        return ResidentG5LogicalPagePlanner.planDeltaPack7OccurrencePages(
                owner,
                logicalPageBudgetBytes,
                localDocIds,
                occurrenceCounts,
                startInclusive,
                endExclusive);
    }

    private static void validateLogicalPageBudget(final int logicalPageBudgetBytes) {
        if (logicalPageBudgetBytes <= 0) {
            throw new IllegalArgumentException("logicalPageBudgetBytes must be positive: " + logicalPageBudgetBytes);
        }
    }

    private static void validateAggregatedEvidence(
            final ResidentBarrel barrel,
            final int[] sortedOldOrdinals,
            final ResidentEncodedPostingIndex.AggregatedPostings evidence,
            final int termCount) {
        if (sortedOldOrdinals.length != termCount
                || evidence.starts().length != termCount + 1
                || evidence.postingCounts().length != termCount) {
            throw new IllegalArgumentException("G5 build planning evidence does not match the resident term count.");
        }
        if (evidence.localDocIds().length != evidence.frequencies().length) {
            throw new IllegalArgumentException("G5 build planning posting arrays must have matching lengths.");
        }
        if (evidence.starts()[0] != 0 || evidence.starts()[termCount] != evidence.localDocIds().length) {
            throw new IllegalArgumentException("G5 build planning starts must cover the posting arrays exactly.");
        }
        validateSortedOrdinalPermutation(sortedOldOrdinals, termCount);
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int start = evidence.starts()[termIndex];
            final int end = evidence.starts()[termIndex + 1];
            if (start < 0 || end < start || end > evidence.localDocIds().length) {
                throw new IllegalArgumentException("G5 build planning term ranges must be ordered and bounded.");
            }
            if (evidence.postingCounts()[termIndex] != end - start) {
                throw new IllegalArgumentException("G5 build planning posting counts must match term ranges.");
            }
            int previousLocalDocId = -1;
            for (int postingIndex = start; postingIndex < end; postingIndex++) {
                final int localDocId = evidence.localDocIds()[postingIndex];
                if (localDocId < 0 || localDocId >= barrel.localDocumentCount()) {
                    throw new IllegalArgumentException("G5 build planning localDocId is outside the resident range.");
                }
                if (postingIndex > start && localDocId <= previousLocalDocId) {
                    throw new IllegalArgumentException("G5 build planning localDocIds must be strictly increasing.");
                }
                if (evidence.frequencies()[postingIndex] <= 0) {
                    throw new IllegalArgumentException("G5 build planning occurrence counts must be positive.");
                }
                previousLocalDocId = localDocId;
            }
        }
    }

    private static void validateSortedOrdinalPermutation(final int[] sortedOldOrdinals, final int termCount) {
        final boolean[] seen = new boolean[termCount];
        for (final int ordinal : sortedOldOrdinals) {
            if (ordinal < 0 || ordinal >= termCount || seen[ordinal]) {
                throw new IllegalArgumentException("G5 build planning sorted ordinals must be a term permutation.");
            }
            seen[ordinal] = true;
        }
    }
}

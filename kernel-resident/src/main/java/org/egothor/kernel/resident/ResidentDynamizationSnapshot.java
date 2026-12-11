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

package org.egothor.kernel.resident;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.query.execution.ExecutionScoringBarrelStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatisticsStatus;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentScoringStatistics;

/**
 * Deterministic read-only snapshot consumed by G10b planners.
 */
record ResidentDynamizationSnapshot(
        long baseManifestGeneration,
        ResidentDynamizationTrigger trigger,
        ResidentDynamizationPolicyConfig policyConfig,
        List<ResidentBarrelDynamizationStatistics> barrels) {

    ResidentDynamizationSnapshot {
        if (baseManifestGeneration < 0L) {
            throw new IllegalArgumentException("baseManifestGeneration must be non-negative: "
                    + baseManifestGeneration);
        }
        trigger = Objects.requireNonNull(trigger, "trigger");
        policyConfig = Objects.requireNonNull(policyConfig, "policyConfig");
        barrels = sortedBarrels(barrels);
        validateCompatibilityGroups(barrels);
    }

    static ResidentDynamizationSnapshot from(
            final ResidentManifestState state,
            final ResidentDynamizationTrigger trigger,
            final ResidentDynamizationPolicyConfig policyConfig) {
        Objects.requireNonNull(state, "state");
        final ResidentDynamizationPolicyConfig requiredPolicy =
                Objects.requireNonNull(policyConfig, "policyConfig");
        final List<ResidentPublishedBarrel> publishedBarrels = state.barrels();
        final ArrayList<IntermediateBarrelStatistics> intermediate = new ArrayList<>(publishedBarrels.size());
        for (int index = 0; index < publishedBarrels.size(); index++) {
            intermediate.add(intermediateStatistics(
                    state,
                    publishedBarrels.get(index),
                    index,
                    requiredPolicy));
        }
        final ArrayList<ResidentCompatibilityGroupKey> keys = new ArrayList<>(intermediate.size());
        for (final IntermediateBarrelStatistics row : intermediate) {
            final ResidentCompatibilityGroupKey key = row.compatibilityGroupKey();
            if (!keys.contains(key)) {
                keys.add(key);
            }
        }
        keys.sort(Comparator.naturalOrder());
        final ArrayList<ResidentBarrelDynamizationStatistics> statistics =
                new ArrayList<>(intermediate.size());
        for (final IntermediateBarrelStatistics row : intermediate) {
            statistics.add(new ResidentBarrelDynamizationStatistics(
                    row.staticStatistics(),
                    row.generationStatistics(),
                    row.plannerEstimate(),
                    row.compatibilityGroupKey(),
                    keys.indexOf(row.compatibilityGroupKey())));
        }
        return new ResidentDynamizationSnapshot(
                state.generation().value(),
                trigger,
                requiredPolicy,
                statistics);
    }

    int activeBarrelCount() {
        return this.barrels.size();
    }

    int compatibilityGroupCount() {
        return countDistinctCompatibilityGroups();
    }

    int unavailableStatisticsCount() {
        int count = 0;
        for (final ResidentBarrelDynamizationStatistics barrel : this.barrels) {
            final ResidentStaticBarrelStatistics statistics = barrel.staticStatistics();
            if (statistics.primaryBytes() == ResidentStaticBarrelStatistics.UNAVAILABLE_LONG
                    || statistics.positionBytes() == ResidentStaticBarrelStatistics.UNAVAILABLE_LONG
                    || statistics.metadataBytes() == ResidentStaticBarrelStatistics.UNAVAILABLE_LONG
                    || statistics.lexiconBytes() == ResidentStaticBarrelStatistics.UNAVAILABLE_LONG
                    || statistics.documentKeyBytes() == ResidentStaticBarrelStatistics.UNAVAILABLE_LONG
                    || statistics.fieldCount() == ResidentStaticBarrelStatistics.UNAVAILABLE_INT) {
                count++;
            }
        }
        return count;
    }

    private int countDistinctCompatibilityGroups() {
        int maximum = -1;
        for (final ResidentBarrelDynamizationStatistics barrel : this.barrels) {
            maximum = Math.max(maximum, barrel.compatibilityGroupId());
        }
        return maximum + 1;
    }

    private static List<ResidentBarrelDynamizationStatistics> sortedBarrels(
            final List<ResidentBarrelDynamizationStatistics> input) {
        Objects.requireNonNull(input, "barrels");
        final ArrayList<ResidentBarrelDynamizationStatistics> copy = new ArrayList<>(input.size());
        for (final ResidentBarrelDynamizationStatistics row : input) {
            copy.add(Objects.requireNonNull(row, "barrel"));
        }
        copy.sort(Comparator.comparingInt(
                row -> row.staticStatistics().manifestOrder()));
        int expectedOrder = 0;
        for (final ResidentBarrelDynamizationStatistics row : copy) {
            final int manifestOrder = row.staticStatistics().manifestOrder();
            if (manifestOrder != expectedOrder) {
                throw new IllegalArgumentException("Manifest order must be dense and start at zero.");
            }
            expectedOrder++;
        }
        return List.copyOf(copy);
    }

    private static void validateCompatibilityGroups(final List<ResidentBarrelDynamizationStatistics> sortedBarrels) {
        for (int left = 0; left < sortedBarrels.size(); left++) {
            final ResidentBarrelDynamizationStatistics leftRow = sortedBarrels.get(left);
            for (int right = left + 1; right < sortedBarrels.size(); right++) {
                final ResidentBarrelDynamizationStatistics rightRow = sortedBarrels.get(right);
                final boolean sameId = leftRow.compatibilityGroupId() == rightRow.compatibilityGroupId();
                final boolean sameKey = leftRow.compatibilityGroupKey().equals(rightRow.compatibilityGroupKey());
                if (sameId != sameKey) {
                    throw new IllegalArgumentException(
                            "Compatibility group ids and keys must have a one-to-one mapping.");
                }
            }
        }
        final int distinctGroupCount = distinctCompatibilityGroupCount(sortedBarrels);
        int maximumGroupId = -1;
        for (final ResidentBarrelDynamizationStatistics row : sortedBarrels) {
            maximumGroupId = Math.max(maximumGroupId, row.compatibilityGroupId());
        }
        if (maximumGroupId + 1 != distinctGroupCount) {
            throw new IllegalArgumentException("Compatibility group ids must be dense from zero.");
        }
    }

    private static int distinctCompatibilityGroupCount(
            final List<ResidentBarrelDynamizationStatistics> sortedBarrels) {
        int count = 0;
        for (int left = 0; left < sortedBarrels.size(); left++) {
            boolean seen = false;
            for (int right = 0; right < left; right++) {
                if (sortedBarrels.get(left).compatibilityGroupId()
                        == sortedBarrels.get(right).compatibilityGroupId()) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                count++;
            }
        }
        return count;
    }

    private static IntermediateBarrelStatistics intermediateStatistics(
            final ResidentManifestState state,
            final ResidentPublishedBarrel publishedBarrel,
            final int manifestOrder,
            final ResidentDynamizationPolicyConfig policyConfig) {
        final ResidentIndexedBarrel indexed = publishedBarrel.indexedBarrel();
        final ResidentEncodedPostingIndex postingIndex = indexed.postingIndex();
        final LiveDocsView liveDocs = publishedBarrel.liveDocs();
        final ResidentScoringStatistics scoringStatistics = indexed.scoringStatistics();
        final ExecutionScoringBarrelStatistics scoringRoot = scoringStatistics.barrelStatistics();
        final boolean scoringAvailable = scoringRoot.status() == ExecutionScoringFieldStatisticsStatus.PRESENT;
        final long scoringBytes = scoringAvailable
                ? scoringRoot.documentFieldStatisticsBytes()
                : ResidentStaticBarrelStatistics.UNAVAILABLE_LONG;
        final long primaryBytes = postingIndex.payloadBytes();
        final long totalOwnedBytes = scoringAvailable
                ? Math.addExact(primaryBytes, scoringBytes)
                : primaryBytes;
        final ResidentStaticBarrelStatistics staticStatistics = new ResidentStaticBarrelStatistics(
                indexed.barrelId(),
                indexed.barrelGeneration(),
                manifestOrder,
                indexed.maxDoc(),
                primaryBytes,
                ResidentStaticBarrelStatistics.UNAVAILABLE_LONG,
                ResidentStaticBarrelStatistics.UNAVAILABLE_LONG,
                scoringBytes,
                ResidentStaticBarrelStatistics.UNAVAILABLE_LONG,
                ResidentStaticBarrelStatistics.UNAVAILABLE_LONG,
                totalOwnedBytes,
                postingIndex.termCount(),
                scoringAvailable ? scoringRoot.fieldStatisticsCount() : ResidentStaticBarrelStatistics.UNAVAILABLE_INT,
                postingIndex.metadataIndex().metadataCount() > 0,
                indexed.hasPositionalEvidence() || indexed.externalPositionRecordReaderFactory() != null,
                indexed.persistentLocalLexiconBinding() != null
                        && indexed.persistentLocalLexiconBinding().mandatorySource() != null,
                scoringAvailable,
                postingIndex.identityIndex().hasKeys() || indexed.documentKeyLookupIndex() != null,
                postingIndex.canonicalTermEvidence().count() > 0,
                postingIndex.pageTargetBytes(),
                postingIndex.g5PrimaryLayout(),
                postingIndex.g5PrimaryLayout()
                        ? "g5-primary-page-lane"
                        : postingIndex.compactStorageInterpretation(),
                scoringAvailable ? scoringRoot.compatibilityIdentity() : "",
                state.schemaSnapshot().schemaVersion());
        final int deletedCount = Math.subtractExact(liveDocs.maxDoc(), liveDocs.liveCount());
        final int deletedRatio = liveDocs.maxDoc() == 0
                ? 0
                : Math.toIntExact(((long) deletedCount
                        * ResidentDynamizationPolicyConfig.FULL_RATIO_BASIS_POINTS) / liveDocs.maxDoc());
        final ResidentGenerationBarrelStatistics generationStatistics =
                new ResidentGenerationBarrelStatistics(
                        liveDocs.liveCount(),
                        deletedCount,
                        deletedRatio,
                        liveDocsKind(liveDocs));
        final ResidentPlannerEstimate estimate = estimate(staticStatistics, generationStatistics, policyConfig);
        final ResidentCompatibilityGroupKey key = ResidentCompatibilityGroupKey.from(
                staticStatistics,
                state.schemaSnapshot().fields().size(),
                state.schemaSnapshot().analyzers().size());
        return new IntermediateBarrelStatistics(staticStatistics, generationStatistics, estimate, key);
    }

    private static ResidentLiveDocsKind liveDocsKind(final LiveDocsView liveDocs) {
        if (liveDocs instanceof ResidentAllLiveDocs) {
            return ResidentLiveDocsKind.ALL_LIVE;
        }
        if (liveDocs instanceof ResidentBitSetLiveDocs) {
            return ResidentLiveDocsKind.HEAP_BITSET;
        }
        if (liveDocs.liveCount() == liveDocs.maxDoc()) {
            return ResidentLiveDocsKind.ALL_LIVE;
        }
        return ResidentLiveDocsKind.FILTERED_OR_PERSISTENT_UNKNOWN;
    }

    private static ResidentPlannerEstimate estimate(
            final ResidentStaticBarrelStatistics staticStatistics,
            final ResidentGenerationBarrelStatistics generationStatistics,
            final ResidentDynamizationPolicyConfig policyConfig) {
        final long sizeMetric = sizeMetric(staticStatistics, generationStatistics);
        final long stratum = sizeMetric / policyConfig.stratumWidth();
        final long rewriteCost = generationStatistics.liveDocCount();
        final long benefit = Math.addExact(
                generationStatistics.deletedDocCount(),
                generationStatistics.deletedRatioBasisPoints() >= policyConfig.budgetedDeleteRatioThresholdBasisPoints()
                        ? generationStatistics.deletedDocCount()
                        : 0);
        return new ResidentPlannerEstimate(
                stratum,
                generationStatistics.deletedRatioBasisPoints(),
                1L,
                rewriteCost,
                benefit);
    }

    private static long sizeMetric(
            final ResidentStaticBarrelStatistics staticStatistics,
            final ResidentGenerationBarrelStatistics generationStatistics) {
        if (staticStatistics.totalOwnedBytes() > 0L) {
            return staticStatistics.totalOwnedBytes();
        }
        if (generationStatistics.liveDocCount() > 0) {
            return generationStatistics.liveDocCount();
        }
        return staticStatistics.maxDoc();
    }

    private record IntermediateBarrelStatistics(
            ResidentStaticBarrelStatistics staticStatistics,
            ResidentGenerationBarrelStatistics generationStatistics,
            ResidentPlannerEstimate plannerEstimate,
            ResidentCompatibilityGroupKey compatibilityGroupKey) {
    }
}

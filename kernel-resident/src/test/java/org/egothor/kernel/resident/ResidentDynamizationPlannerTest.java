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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.junit.jupiter.api.Test;

final class ResidentDynamizationPlannerTest {

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);

    @Test
    void snapshotSeparatesStaticAndGenerationStatistics() {
        final SchemaSnapshot schema = schema();
        final ResidentManifestState state = new ResidentManifestState(
                new ManifestGeneration(7L),
                schema,
                List.of(new ResidentPublishedBarrel(
                        new ResidentIndexedBarrel(1L, 3L, barrel("alpha beta", "beta", "gamma"), schema),
                        new DeletedLocalDocLiveDocs(3, 1))),
                2L);

        final ResidentDynamizationSnapshot snapshot = ResidentDynamizationSnapshot.from(
                state,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                ResidentDynamizationPolicyConfig.defaults());

        assertEquals(7L, snapshot.baseManifestGeneration());
        assertEquals(1, snapshot.activeBarrelCount());
        assertEquals(1, snapshot.compatibilityGroupCount());

        final ResidentBarrelDynamizationStatistics row = snapshot.barrels().get(0);
        assertEquals(1L, row.staticStatistics().barrelId());
        assertEquals(3L, row.staticStatistics().barrelGeneration());
        assertEquals(0, row.staticStatistics().manifestOrder());
        assertEquals(3, row.staticStatistics().maxDoc());
        assertTrue(row.staticStatistics().primaryBytes() > 0L);
        assertTrue(row.staticStatistics().termCount() > 0);
        assertTrue(row.staticStatistics().hasScoringStatistics());
        assertEquals(ResidentStaticBarrelStatistics.UNAVAILABLE_LONG, row.staticStatistics().positionBytes());
        assertEquals(ResidentStaticBarrelStatistics.UNAVAILABLE_LONG, row.staticStatistics().lexiconBytes());
        assertEquals(2, row.generationStatistics().liveDocCount());
        assertEquals(1, row.generationStatistics().deletedDocCount());
        assertEquals(3_333, row.generationStatistics().deletedRatioBasisPoints());
        assertEquals(ResidentLiveDocsKind.FILTERED_OR_PERSISTENT_UNKNOWN, row.generationStatistics().liveDocsKind());
        assertEquals(row.generationStatistics().deletedRatioBasisPoints(),
                row.plannerEstimate().deletePressureBasisPoints());
        assertTrue(snapshot.unavailableStatisticsCount() > 0);
    }

    @Test
    void compatibilityGroupingPreventsCrossGroupMerge() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(2, 4, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 8, 8, 0, 0, 5L, 0),
                statistic(2L, 1, 8, 8, 0, 0, 5L, 0),
                statistic(3L, 2, 8, 8, 1, 0, 5L, 0),
                statistic(4L, 3, 8, 8, 1, 0, 5L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY);

        assertEquals(2, plan.targetGroups().size());
        assertArrayEquals(new long[] {1L, 2L}, plan.targetGroups().get(0).sourceBarrelIds());
        assertArrayEquals(new long[] {3L, 4L}, plan.targetGroups().get(1).sourceBarrelIds());
        assertEquals(2, plan.diagnostics().compatibilityGroupCount());
    }

    @Test
    void unknownCompatibilityDimensionsAreConservative() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(2, 4, 10L, 2_500, 10, 100L),
                statisticWithKey(1L, 0, ResidentCompatibilityGroupKey.conservativeUnknownForBarrel(1L), 0),
                statisticWithKey(2L, 1, ResidentCompatibilityGroupKey.conservativeUnknownForBarrel(2L), 1));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY);

        assertFalse(plan.hasTargetGroups());
        assertArrayEquals(new long[] {1L, 2L}, plan.retainedBarrelIds());
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.INSUFFICIENT_COMPATIBLE_BARRELS));
    }

    @Test
    void snapshotRejectsInconsistentCompatibilityGroupIds() {
        final ResidentCompatibilityGroupKey firstKey = compatibilityGroupKey(0);
        final ResidentCompatibilityGroupKey secondKey = ResidentCompatibilityGroupKey.conservativeUnknownForBarrel(2L);

        assertThrows(IllegalArgumentException.class, () -> syntheticSnapshot(
                policy(2, 4, 10L, 2_500, 10, 100L),
                statisticWithKey(1L, 0, firstKey, 0),
                statisticWithKey(2L, 1, secondKey, 0)));
    }

    @Test
    void snapshotRejectsSparseCompatibilityGroupIds() {
        assertThrows(IllegalArgumentException.class, () -> syntheticSnapshot(
                policy(2, 4, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 8, 8, 0, 0, 5L, 0),
                statistic(2L, 1, 8, 8, 2, 0, 5L, 0)));
    }

    @Test
    void tieredKWayPlansKBarrelsAndRetainsFewerThanK() {
        final ResidentDynamizationSnapshot mergeSnapshot = syntheticSnapshot(
                policy(3, 4, 10L, 2_500, 10, 100L),
                statistic(3L, 2, 10, 10, 0, 1, 4L, 0),
                statistic(1L, 0, 10, 10, 0, 1, 4L, 0),
                statistic(2L, 1, 10, 10, 0, 1, 4L, 0));

        final ResidentReorganizationPlan mergePlan = new ResidentReadOnlyDynamizationPlanner().plan(
                mergeSnapshot,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY);

        assertEquals(ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN, mergePlan.status());
        assertEquals(1, mergePlan.targetGroups().size());
        assertArrayEquals(new long[] {1L, 2L, 3L}, mergePlan.targetGroups().get(0).sourceBarrelIds());

        final ResidentDynamizationSnapshot retainSnapshot = syntheticSnapshot(
                policy(3, 4, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 10, 10, 0, 1, 4L, 0),
                statistic(2L, 1, 10, 10, 0, 1, 4L, 0));

        final ResidentReorganizationPlan retainPlan = new ResidentReadOnlyDynamizationPlanner().plan(
                retainSnapshot,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY);

        assertEquals(ResidentReorganizationPlanStatus.NO_ACTION, retainPlan.status());
        assertArrayEquals(new long[] {1L, 2L}, retainPlan.retainedBarrelIds());
    }

    @Test
    void tieredKWayDoesNotForceMergeAcrossStrata() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(2, 4, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 10, 10, 0, 0, 4L, 0),
                statistic(2L, 1, 10, 10, 0, 0, 4L, 0),
                statistic(3L, 2, 10, 10, 0, 1, 4L, 0),
                statistic(4L, 3, 10, 10, 0, 1, 4L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY);

        assertEquals(2, plan.targetGroups().size());
        assertArrayEquals(new long[] {1L, 2L}, plan.targetGroups().get(0).sourceBarrelIds());
        assertArrayEquals(new long[] {3L, 4L}, plan.targetGroups().get(1).sourceBarrelIds());
    }

    @Test
    void invalidTieredKIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> policy(1, 4, 10L, 2_500, 10, 100L));
    }

    @Test
    void budgetedStratifiedCompactsDeleteHeavyBarrelWithinBudget() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(3, 4, 10L, 2_500, 10, 10L),
                statistic(1L, 0, 10, 5, 0, 0, 5L, 5_000),
                statistic(2L, 1, 10, 10, 0, 0, 5L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED);

        assertEquals(1, plan.targetGroups().size());
        assertEquals(ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL, plan.targetGroups().get(0).action());
        assertArrayEquals(new long[] {1L}, plan.targetGroups().get(0).sourceBarrelIds());
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.DELETE_RATIO_OVER_THRESHOLD));
    }

    @Test
    void budgetedStratifiedRewriteBudgetPreventsOversizedCompaction() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(3, 4, 10L, 2_500, 10, 4L),
                statistic(1L, 0, 10, 5, 0, 0, 5L, 5_000),
                statistic(2L, 1, 10, 10, 0, 0, 5L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED);

        assertFalse(plan.hasTargetGroups());
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.REWRITE_BUDGET_EXCEEDED));
    }

    @Test
    void budgetedStratifiedFanOutPlansCompatibleGroup() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(3, 4, 10L, 2_500, 3, 12L),
                statistic(1L, 0, 10, 10, 0, 0, 4L, 0),
                statistic(2L, 1, 10, 10, 0, 1, 4L, 0),
                statistic(3L, 2, 10, 10, 0, 2, 4L, 0),
                statistic(4L, 3, 10, 10, 0, 3, 4L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED);

        assertEquals(1, plan.targetGroups().size());
        assertEquals(ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS, plan.targetGroups().get(0).action());
        assertArrayEquals(new long[] {1L, 2L, 3L}, plan.targetGroups().get(0).sourceBarrelIds());
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.ACTIVE_BARREL_FAN_OUT_OVER_THRESHOLD));
    }

    @Test
    void galambos1998OrdinaryPlannerMapsZeroLiveAndLowFillToCompactionGroups() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(3, 4, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 8, 0, 0, 0, 0L, 10_000),
                statistic(2L, 1, 8, 1, 0, 0, 1L, 8_750),
                statistic(3L, 2, 8, 8, 0, 0, 8L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.GALAMBOS1998);

        assertEquals(ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN, plan.status());
        assertEquals(2, plan.targetGroups().size());
        assertEquals(ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL, plan.targetGroups().get(0).action());
        assertEquals(ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL, plan.targetGroups().get(1).action());
        assertArrayEquals(new long[] {1L}, plan.targetGroups().get(0).sourceBarrelIds());
        assertArrayEquals(new long[] {2L}, plan.targetGroups().get(1).sourceBarrelIds());
        assertArrayEquals(new long[] {3L}, plan.retainedBarrelIds());
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.GALAMBOS1998_ZERO_LIVE_RETIREMENT));
        assertTrue(plan.reasonCodes().contains(
                ResidentReorganizationReason.GALAMBOS1998_LOW_FILL_SELF_COMPACTION));
    }

    @Test
    void galambos1998OrdinaryPlannerPartitionsCompatibilityAndEmitsIndependentGroups() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(3, 8, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 1, 1, 0, 0, 1L, 0),
                statistic(2L, 1, 1, 1, 0, 0, 1L, 0),
                statistic(3L, 2, 1, 1, 0, 0, 1L, 0),
                statistic(4L, 3, 1, 1, 0, 0, 1L, 0),
                statistic(5L, 4, 1, 1, 1, 0, 1L, 0),
                statistic(6L, 5, 1, 1, 1, 0, 1L, 0),
                statistic(7L, 6, 1, 1, 1, 0, 1L, 0),
                statistic(8L, 7, 1, 1, 1, 0, 1L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.GALAMBOS1998);

        assertEquals(ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN, plan.status());
        assertEquals(2, plan.targetGroups().size());
        for (final ResidentReorganizationTargetGroup targetGroup : plan.targetGroups()) {
            assertEquals(ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS, targetGroup.action());
            assertEquals(2, targetGroup.sourceBarrelIds().length);
        }
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.GALAMBOS1998_PLACEMENT_CONFLICT));
    }

    @Test
    void galambos1998OrdinaryPlannerReturnsNoActionWhenSourceLimitIsExceeded() {
        final ResidentBarrelDynamizationStatistics[] statistics =
                new ResidentBarrelDynamizationStatistics[513];
        for (int index = 0; index < statistics.length; index++) {
            statistics[index] = statistic(index + 1L, index, 8, 8, 0, 0, 1L, 0);
        }
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(3, 8, 10L, 2_500, 10, 100L),
                statistics);

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.GALAMBOS1998);

        assertEquals(ResidentReorganizationPlanStatus.NO_ACTION, plan.status());
        assertFalse(plan.hasTargetGroups());
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.SOURCE_COUNT_OVER_POLICY_LIMIT));
    }

    @Test
    void kMergeCapacityOrdinaryPlannerEmitsIndependentGroupsAndRetainsRemainder() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(2, 4, 10L, 2_500, 10, 100L),
                statistic(5L, 4, 1, 1, 0, 0, 1L, 0),
                statistic(1L, 0, 1, 1, 0, 0, 1L, 0),
                statistic(4L, 3, 1, 1, 0, 0, 1L, 0),
                statistic(2L, 1, 1, 1, 0, 0, 1L, 0),
                statistic(3L, 2, 1, 1, 0, 0, 1L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.K_MERGE_CAPACITY_STRATIFIED);

        assertEquals(ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN, plan.status());
        assertEquals(2, plan.targetGroups().size());
        assertEquals(1L, plan.targetGroups().get(0).targetStratum());
        assertEquals(1L, plan.targetGroups().get(1).targetStratum());
        assertArrayEquals(new long[] {1L, 2L}, plan.targetGroups().get(0).sourceBarrelIds());
        assertArrayEquals(new long[] {3L, 4L}, plan.targetGroups().get(1).sourceBarrelIds());
        assertArrayEquals(new long[] {5L}, plan.retainedBarrelIds());
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.K_MERGE_CAPACITY_STRATUM_OVER_LIMIT));
    }

    @Test
    void kMergeCapacityOrdinaryPlannerMapsZeroLiveToSafeCompactionOnly() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(2, 4, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 8, 0, 0, 0, 0L, 10_000),
                statistic(2L, 1, 8, 1, 0, 0, 1L, 8_750),
                statistic(3L, 2, 8, 8, 0, 0, 8L, 0));

        final ResidentReorganizationPlan plan = new ResidentReadOnlyDynamizationPlanner().plan(
                snapshot,
                ResidentDynamizationStrategyFamily.K_MERGE_CAPACITY_STRATIFIED);

        assertEquals(ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN, plan.status());
        assertEquals(1, plan.targetGroups().size());
        assertEquals(ResidentReorganizationAction.COMPACT_DELETE_HEAVY_BARREL, plan.targetGroups().get(0).action());
        assertEquals(0L, plan.targetGroups().get(0).targetStratum());
        assertArrayEquals(new long[] {1L}, plan.targetGroups().get(0).sourceBarrelIds());
        assertArrayEquals(new long[] {2L, 3L}, plan.retainedBarrelIds());
        assertTrue(plan.reasonCodes().contains(ResidentReorganizationReason.K_MERGE_ZERO_LIVE_RETIREMENT));
        assertFalse(plan.reasonCodes().contains(ResidentReorganizationReason.GALAMBOS1998_LOW_FILL_SELF_COMPACTION));
    }

    @Test
    void kMergeCapacityOrdinaryPlannerPartitionsCompatibilityAndHonorsGroupLimit() {
        final ResidentDynamizationSnapshot compatibleSnapshot = syntheticSnapshot(
                policy(2, 4, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 1, 1, 0, 0, 1L, 0),
                statistic(2L, 1, 1, 1, 0, 0, 1L, 0),
                statistic(3L, 2, 1, 1, 0, 0, 1L, 0),
                statistic(4L, 3, 1, 1, 1, 0, 1L, 0),
                statistic(5L, 4, 1, 1, 1, 0, 1L, 0),
                statistic(6L, 5, 1, 1, 1, 0, 1L, 0));

        final ResidentReorganizationPlan compatiblePlan = new ResidentReadOnlyDynamizationPlanner().plan(
                compatibleSnapshot,
                ResidentDynamizationStrategyFamily.K_MERGE_CAPACITY_STRATIFIED);

        assertEquals(2, compatiblePlan.targetGroups().size());
        for (final ResidentReorganizationTargetGroup targetGroup : compatiblePlan.targetGroups()) {
            assertEquals(ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS, targetGroup.action());
            assertEquals(2, targetGroup.sourceBarrelIds().length);
        }

        final ResidentDynamizationSnapshot limitedSnapshot = syntheticSnapshot(
                policy(2, 1, 10L, 2_500, 10, 100L),
                statistic(1L, 0, 1, 1, 0, 0, 1L, 0),
                statistic(2L, 1, 1, 1, 0, 0, 1L, 0),
                statistic(3L, 2, 1, 1, 0, 0, 1L, 0),
                statistic(4L, 3, 1, 1, 0, 0, 1L, 0),
                statistic(5L, 4, 1, 1, 0, 0, 1L, 0));

        final ResidentReorganizationPlan limitedPlan = new ResidentReadOnlyDynamizationPlanner().plan(
                limitedSnapshot,
                ResidentDynamizationStrategyFamily.K_MERGE_CAPACITY_STRATIFIED);

        assertEquals(ResidentReorganizationPlanStatus.NO_ACTION, limitedPlan.status());
        assertTrue(limitedPlan.reasonCodes().contains(
                ResidentReorganizationReason.K_MERGE_GROUP_COUNT_OVER_POLICY_LIMIT));
    }

    @Test
    void planValidationRejectsDuplicateSources() {
        final ResidentReorganizationTargetGroup first = targetGroup(1L, 2L);
        final ResidentReorganizationTargetGroup second = targetGroup(2L, 3L);
        final ResidentDynamizationPlanningDiagnostics diagnostics = new ResidentDynamizationPlanningDiagnostics(
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                3,
                1,
                3,
                2,
                0,
                0,
                0,
                3L,
                0L,
                Set.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT));

        assertThrows(IllegalArgumentException.class, () -> new ResidentReorganizationPlan(
                11L,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN,
                3L,
                0L,
                new long[] {1L, 2L, 3L},
                new long[0],
                List.of(first, second),
                diagnostics,
                Set.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT)));
    }

    @Test
    void planValidationRejectsMismatchedTopLevelSourcesAndRetainedOverlap() {
        final ResidentReorganizationTargetGroup targetGroup = targetGroup(1L, 2L);
        final ResidentDynamizationPlanningDiagnostics diagnostics = diagnostics(2, 1);

        assertThrows(IllegalArgumentException.class, () -> new ResidentReorganizationPlan(
                11L,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN,
                2L,
                0L,
                new long[] {1L},
                new long[0],
                List.of(targetGroup),
                diagnostics,
                Set.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT)));

        assertThrows(IllegalArgumentException.class, () -> new ResidentReorganizationPlan(
                11L,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN,
                2L,
                0L,
                new long[] {1L, 2L},
                new long[] {2L},
                List.of(targetGroup),
                diagnostics,
                Set.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT)));
    }

    @Test
    void snapshotSupportsLargeStratumValues() {
        final ResidentDynamizationSnapshot snapshot = syntheticSnapshot(
                policy(2, 4, 1L, 2_500, 10, 100L),
                statisticWithKey(
                        1L,
                        0,
                        compatibilityGroupKey(0),
                        0,
                        8,
                        8,
                        ((long) Integer.MAX_VALUE) + 10L,
                        4L,
                        0));

        assertEquals(((long) Integer.MAX_VALUE) + 10L, snapshot.barrels().get(0).plannerEstimate().stratum());
    }

    private static ResidentDynamizationSnapshot syntheticSnapshot(
            final ResidentDynamizationPolicyConfig config,
            final ResidentBarrelDynamizationStatistics... statistics) {
        return new ResidentDynamizationSnapshot(
                41L,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                config,
                List.of(statistics));
    }

    private static ResidentBarrelDynamizationStatistics statistic(
            final long barrelId,
            final int manifestOrder,
            final int maxDoc,
            final int liveDocCount,
            final int compatibilityGroupId,
            final int stratum,
            final long rewriteCost,
            final int deletedRatioBasisPoints) {
        return statisticWithKey(
                barrelId,
                manifestOrder,
                compatibilityGroupKey(compatibilityGroupId),
                compatibilityGroupId,
                maxDoc,
                liveDocCount,
                stratum,
                rewriteCost,
                deletedRatioBasisPoints);
    }

    private static ResidentBarrelDynamizationStatistics statisticWithKey(
            final long barrelId,
            final int manifestOrder,
            final ResidentCompatibilityGroupKey key,
            final int compatibilityGroupId) {
        return statisticWithKey(
                barrelId,
                manifestOrder,
                key,
                compatibilityGroupId,
                8,
                8,
                0,
                4L,
                0);
    }

    private static ResidentBarrelDynamizationStatistics statisticWithKey(
            final long barrelId,
            final int manifestOrder,
            final ResidentCompatibilityGroupKey key,
            final int compatibilityGroupId,
            final int maxDoc,
            final int liveDocCount,
            final long stratum,
            final long rewriteCost,
            final int deletedRatioBasisPoints) {
        final int deletedDocCount = maxDoc - liveDocCount;
        return new ResidentBarrelDynamizationStatistics(
                staticStatistics(barrelId, manifestOrder, maxDoc),
                new ResidentGenerationBarrelStatistics(
                        liveDocCount,
                        deletedDocCount,
                        deletedRatioBasisPoints,
                        deletedDocCount == 0 ? ResidentLiveDocsKind.ALL_LIVE : ResidentLiveDocsKind.HEAP_BITSET),
                new ResidentPlannerEstimate(
                        stratum,
                        deletedRatioBasisPoints,
                        1L,
                        rewriteCost,
                        deletedDocCount),
                key,
                compatibilityGroupId);
    }

    private static ResidentStaticBarrelStatistics staticStatistics(
            final long barrelId,
            final int manifestOrder,
            final int maxDoc) {
        return new ResidentStaticBarrelStatistics(
                barrelId,
                barrelId + 10L,
                manifestOrder,
                maxDoc,
                16L,
                ResidentStaticBarrelStatistics.UNAVAILABLE_LONG,
                ResidentStaticBarrelStatistics.UNAVAILABLE_LONG,
                4L,
                ResidentStaticBarrelStatistics.UNAVAILABLE_LONG,
                ResidentStaticBarrelStatistics.UNAVAILABLE_LONG,
                20L,
                3,
                1,
                false,
                false,
                false,
                true,
                false,
                false,
                128,
                false,
                "test-layout",
                "scoring-v1",
                1L);
    }

    private static ResidentCompatibilityGroupKey compatibilityGroupKey(final int group) {
        return new ResidentCompatibilityGroupKey(
                1L,
                1,
                1,
                128,
                false,
                false,
                false,
                false,
                true,
                false,
                false,
                "test-layout",
                "scoring-v1",
                group);
    }

    private static ResidentDynamizationPlanningDiagnostics diagnostics(
            final int selectedSourceCount,
            final int targetGroupCount) {
        return new ResidentDynamizationPlanningDiagnostics(
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                3,
                1,
                selectedSourceCount,
                targetGroupCount,
                0,
                0,
                0,
                3L,
                0L,
                Set.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT));
    }

    private static ResidentReorganizationTargetGroup targetGroup(final long first, final long second) {
        return new ResidentReorganizationTargetGroup(
                ResidentReorganizationAction.MERGE_COMPATIBLE_BARRELS,
                0,
                0,
                2L,
                2L,
                2L,
                0L,
                new long[] {first, second},
                new long[] {1L, 1L},
                EnumSet.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT));
    }

    private static ResidentDynamizationPolicyConfig policy(
            final int tieredK,
            final int maxTargetGroups,
            final long stratumWidth,
            final int deleteRatioBasisPoints,
            final int activeBarrelCountThreshold,
            final long rewriteBudget) {
        return new ResidentDynamizationPolicyConfig(
                tieredK,
                maxTargetGroups,
                stratumWidth,
                deleteRatioBasisPoints,
                activeBarrelCountThreshold,
                rewriteBudget);
    }

    private static ResidentBarrel barrel(final String... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(barrelConfig());
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan(),
                hash(),
                IngestProfile.defaultProfile());
        for (int index = 0; index < documents.length; index++) {
            assertEquals(BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("doc-" + index, documents[index]))).status());
        }
        return assembler.seal();
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static Fnv1aTermHashFunction hash() {
        return new Fnv1aTermHashFunction();
    }

    private static ResidentBarrelConfig barrelConfig() {
        return new ResidentBarrelConfig(16, 128, 64);
    }

    private static SchemaSnapshot schema() {
        final FieldStatisticsProfile statisticsProfile = FieldStatisticsProfile.measuredInt32FieldLength();
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("g10b-dynamization-fixture", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        return new SchemaSnapshot(
                8L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        analyzer.analyzerId(),
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                        statisticsProfile)),
                List.of(new FieldGroup("_text", List.of(new FieldId(FIELD_ID)))),
                List.of(analyzer));
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static final class DeletedLocalDocLiveDocs implements LiveDocsView {

        private final int maxDoc;
        private final int deletedLocalDocId;

        private DeletedLocalDocLiveDocs(final int maxDoc, final int deletedLocalDocId) {
            this.maxDoc = maxDoc;
            this.deletedLocalDocId = deletedLocalDocId;
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the test range: " + localDocId);
            }
            return localDocId != this.deletedLocalDocId;
        }

        @Override
        public int maxDoc() {
            return this.maxDoc;
        }

        @Override
        public int liveCount() {
            return this.maxDoc - 1;
        }
    }
}

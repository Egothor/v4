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

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.exception.ManifestCommitException;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.query.Query;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * G10 dynamization benchmark-source coverage for planner, executor, and lifecycle-trigger paths.
 *
 * <p>These benchmarks are source-level coverage only. They use small deterministic heap-resident
 * fixtures and do not claim production throughput, cold-cache behavior, storage portability,
 * capacity planning evidence, or regression thresholds. Mutating executor and trigger benchmarks
 * use invocation-scoped state because G10c publication changes manifest generation and active
 * barrel identity.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentG10DynamizationBenchmark {

    /** Measures G10b snapshot construction from an active heap-resident manifest. */
    @Benchmark
    public ResidentDynamizationSnapshot buildSnapshotFromActiveBarrels(final SnapshotBuildState state) {
        return state.kernel.dynamizationSnapshot(
                ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                state.policyConfig);
    }

    /** Measures G10b tiered k-way planning over a prebuilt deterministic snapshot. */
    @Benchmark
    public ResidentReorganizationPlan planTieredKWay(final PlannerState state) {
        return state.planner.plan(state.tieredSnapshot, ResidentDynamizationStrategyFamily.TIERED_K_WAY);
    }

    /** Measures G10b budgeted stratified planning over a prebuilt deterministic snapshot. */
    @Benchmark
    public ResidentReorganizationPlan planBudgetedStratified(final PlannerState state) {
        return state.planner.plan(
                state.budgetedSnapshot,
                ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED);
    }

    /** Measures the G10b no-op planning and bounded-diagnostic path. */
    @Benchmark
    public ResidentDynamizationPlanningDiagnostics planNoOpDiagnostics(final PlannerState state) {
        final ResidentReorganizationPlan plan = state.planner.plan(
                state.noActionSnapshot,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY);
        return plan.diagnostics();
    }

    /** Measures G10c execution of one MERGE target group and one manifest publication. */
    @Benchmark
    public ResidentReorganizationExecutionResult executeSingleMergeTargetGroup(
            final SingleMergeExecutorState state) {
        return state.kernel.applyReorganizationPlan(state.plan);
    }

    /** Measures G10c execution of multiple target groups in one manifest publication. */
    @Benchmark
    public ResidentReorganizationExecutionResult executeMultiTargetMergePlan(
            final MultiMergeExecutorState state) {
        return state.kernel.applyReorganizationPlan(state.plan);
    }

    /** Measures G10c delete-heavy compaction through the same reorganization executor. */
    @Benchmark
    public ResidentReorganizationExecutionResult executeDeleteHeavyCompaction(
            final CompactionExecutorState state) {
        return state.kernel.applyReorganizationPlan(state.plan);
    }

    /** Measures G10c stale-base validation and rejection without publishing a new state. */
    @Benchmark
    public long executeStaleBaseRejection(final StalePlanExecutorState state) {
        try {
            state.kernel.applyReorganizationPlan(state.stalePlan);
            throw new IllegalStateException("Stale G10 reorganization plan was unexpectedly accepted.");
        } catch (final ManifestCommitException expected) {
            return state.kernel.activeManifest().generation().value();
        }
    }

    /** Measures the disabled G10d manual trigger fast path. */
    @Benchmark
    public ResidentDynamizationTriggerResult triggerDisabledManualPath(final DisabledTriggerState state) {
        return state.kernel.triggerManualDynamization();
    }

    /** Measures G10d ON_NEW_BARREL lifecycle publication plus an enabled tiered trigger. */
    @Benchmark
    public ResidentDynamizationTriggerResult triggerTieredAfterNewBarrelPublication(
            final NewBarrelTriggerState state) {
        state.kernel.applyMutations(state.mutations);
        return state.kernel.lastDynamizationTriggerResult();
    }

    /** Measures G10d ON_DELETED_DOCUMENT_SET publication plus budgeted delete-heavy compaction. */
    @Benchmark
    public ResidentDynamizationTriggerResult triggerBudgetedAfterDeletePublication(
            final DeleteTriggerState state) {
        state.kernel.deleteByQuery(state.deleteQuery);
        return state.kernel.lastDynamizationTriggerResult();
    }

    /** Measures the G10d internal manual trigger path when it executes through G10c. */
    @Benchmark
    public ResidentDynamizationTriggerResult triggerManualExecution(final ManualTriggerState state) {
        return state.kernel.triggerManualDynamization();
    }

    /** Trial-scoped snapshot construction fixture. */
    @State(Scope.Thread)
    public static class SnapshotBuildState {

        /** Number of one-document active barrels in the manifest. */
        @Param({"8", "32"})
        public int activeBarrelCount;

        private ResidentTankerKernel kernel;
        private ResidentDynamizationPolicyConfig policyConfig;

        /** Builds a deterministic active-barrel set. */
        @Setup(Level.Trial)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.sharedTermKernel(this.activeBarrelCount);
            this.policyConfig = tieredConfig(4, 4);
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Trial)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Trial-scoped planner fixture using synthetic snapshots to isolate planning cost. */
    @State(Scope.Thread)
    public static class PlannerState {

        /** Active barrel count represented by synthetic statistics rows. */
        @Param({"8", "32"})
        public int activeBarrelCount;

        private ResidentReadOnlyDynamizationPlanner planner;
        private ResidentDynamizationSnapshot tieredSnapshot;
        private ResidentDynamizationSnapshot budgetedSnapshot;
        private ResidentDynamizationSnapshot noActionSnapshot;

        /** Builds immutable synthetic snapshots for plan-only benchmarks. */
        @Setup(Level.Trial)
        public void setup() {
            this.planner = new ResidentReadOnlyDynamizationPlanner();
            this.tieredSnapshot = syntheticSnapshot(
                    ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                    tieredConfig(4, Math.max(1, this.activeBarrelCount / 4)),
                    this.activeBarrelCount,
                    false,
                    0);
            this.budgetedSnapshot = syntheticSnapshot(
                    ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET,
                    budgetedConfig(4, 1_024L),
                    this.activeBarrelCount,
                    true,
                    1);
            this.noActionSnapshot = syntheticSnapshot(
                    ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                    tieredConfig(4, 1),
                    Math.min(3, this.activeBarrelCount),
                    false,
                    0);
        }
    }

    /** Invocation-scoped single merge executor fixture. */
    @State(Scope.Thread)
    public static class SingleMergeExecutorState {

        private ResidentTankerKernel kernel;
        private ResidentReorganizationPlan plan;

        /** Builds a fresh executable two-source merge plan. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.sharedTermKernel(2);
            this.plan = this.kernel.planDynamization(
                    ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                    ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                    tieredConfig(2, 1));
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Invocation)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Invocation-scoped multi-target merge executor fixture. */
    @State(Scope.Thread)
    public static class MultiMergeExecutorState {

        private ResidentTankerKernel kernel;
        private ResidentReorganizationPlan plan;

        /** Builds a fresh plan with two merge target groups. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.sharedTermKernel(4);
            this.plan = this.kernel.planDynamization(
                    ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                    ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                    tieredConfig(2, 2));
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Invocation)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Invocation-scoped delete-heavy compaction executor fixture. */
    @State(Scope.Thread)
    public static class CompactionExecutorState {

        private ResidentTankerKernel kernel;
        private ResidentReorganizationPlan plan;

        /** Builds a fresh delete-heavy compaction plan. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.volatileKernel(8);
            ResidentDynamizationBenchmarkData.addDocuments(this.kernel, 0, 3, "compact", false);
            this.kernel.deleteByQuery(ResidentDynamizationBenchmarkData.exactRequest("compact-1", 1).query());
            this.plan = this.kernel.planDynamization(
                    ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED,
                    ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET,
                    budgetedConfig(2, 1_024L));
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Invocation)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Invocation-scoped stale-plan rejection fixture. */
    @State(Scope.Thread)
    public static class StalePlanExecutorState {

        private ResidentTankerKernel kernel;
        private ResidentReorganizationPlan stalePlan;

        /** Builds a valid plan, then advances the manifest generation to make it stale. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.sharedTermKernel(2);
            this.stalePlan = this.kernel.planDynamization(
                    ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                    ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE,
                    tieredConfig(2, 1));
            ResidentDynamizationBenchmarkData.addDocuments(this.kernel, 10_000, 1, "stale", false);
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Invocation)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Invocation-scoped disabled-trigger fixture. */
    @State(Scope.Thread)
    public static class DisabledTriggerState {

        private ResidentTankerKernel kernel;

        /** Builds a kernel with the default disabled lifecycle policy. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.sharedTermKernel(2);
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Invocation)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Invocation-scoped ON_NEW_BARREL trigger fixture. */
    @State(Scope.Thread)
    public static class NewBarrelTriggerState {

        /** Documents published by the measured lifecycle operation. */
        @Param({"4"})
        public int documents;

        private ResidentTankerKernel kernel;
        private List<DocumentMutation> mutations;

        /** Builds an empty kernel with an enabled tiered new-barrel trigger. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.volatileKernel(1);
            this.mutations = ResidentLifecycleBenchmarkData.addMutations(0, this.documents, 128, "DENSE");
            this.kernel.configureLifecycleDynamization(new ResidentLifecycleDynamizationPolicy(
                    true,
                    ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                    tieredConfig(2, 2),
                    16,
                    2,
                    true,
                    true,
                    false,
                    false,
                    false));
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Invocation)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Invocation-scoped ON_DELETED_DOCUMENT_SET trigger fixture. */
    @State(Scope.Thread)
    public static class DeleteTriggerState {

        private ResidentTankerKernel kernel;
        private Query deleteQuery;

        /** Builds a delete-heavy kernel with an enabled budgeted delete trigger. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.volatileKernel(8);
            ResidentDynamizationBenchmarkData.addDocuments(this.kernel, 0, 3, "delete-trigger", false);
            this.kernel.configureLifecycleDynamization(new ResidentLifecycleDynamizationPolicy(
                    true,
                    ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED,
                    budgetedConfig(2, 1_024L),
                    16,
                    2,
                    true,
                    false,
                    true,
                    false,
                    false));
            this.deleteQuery = ResidentDynamizationBenchmarkData.exactRequest("delete-trigger-1", 1).query();
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Invocation)
        public void tearDown() {
            this.kernel.close();
        }
    }

    /** Invocation-scoped manual trigger fixture. */
    @State(Scope.Thread)
    public static class ManualTriggerState {

        private ResidentTankerKernel kernel;

        /** Builds a kernel with an enabled manual tiered trigger. */
        @Setup(Level.Invocation)
        public void setup() {
            this.kernel = ResidentDynamizationBenchmarkData.sharedTermKernel(4);
            this.kernel.configureLifecycleDynamization(new ResidentLifecycleDynamizationPolicy(
                    true,
                    ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                    tieredConfig(2, 2),
                    16,
                    2,
                    true,
                    false,
                    false,
                    false,
                    true));
        }

        /** Closes the benchmark kernel. */
        @TearDown(Level.Invocation)
        public void tearDown() {
            this.kernel.close();
        }
    }

    private static ResidentDynamizationSnapshot syntheticSnapshot(
            final ResidentDynamizationTrigger trigger,
            final ResidentDynamizationPolicyConfig config,
            final int barrelCount,
            final boolean deleteHeavyFirst,
            final int stratumSpread) {
        final ResidentBarrelDynamizationStatistics[] statistics =
                new ResidentBarrelDynamizationStatistics[barrelCount];
        for (int index = 0; index < barrelCount; index++) {
            final int deletedRatio = deleteHeavyFirst && index == 0 ? 5_000 : 0;
            final int liveDocCount = deletedRatio > 0 ? 4 : 8;
            statistics[index] = statistic(
                    index + 1L,
                    index,
                    8,
                    liveDocCount,
                    index % 2,
                    stratumSpread == 0 ? 0L : index % stratumSpread,
                    liveDocCount,
                    deletedRatio);
        }
        return new ResidentDynamizationSnapshot(41L, trigger, config, List.of(statistics));
    }

    private static ResidentBarrelDynamizationStatistics statistic(
            final long barrelId,
            final int manifestOrder,
            final int maxDoc,
            final int liveDocCount,
            final int compatibilityGroupId,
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
                compatibilityGroupKey(compatibilityGroupId),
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
                true,
                true,
                false,
                true,
                true,
                true,
                128,
                false,
                "g10-jmh-layout",
                "g10-jmh-scoring-v1",
                1L);
    }

    private static ResidentCompatibilityGroupKey compatibilityGroupKey(final int group) {
        return new ResidentCompatibilityGroupKey(
                1L,
                1,
                1,
                128,
                true,
                true,
                false,
                true,
                true,
                true,
                true,
                "g10-jmh-layout",
                "g10-jmh-scoring-v1",
                group);
    }

    private static ResidentDynamizationPolicyConfig tieredConfig(
            final int tieredK,
            final int maxTargetGroups) {
        return new ResidentDynamizationPolicyConfig(tieredK, maxTargetGroups, 128L, 2_500, 8, 1_024L);
    }

    private static ResidentDynamizationPolicyConfig budgetedConfig(
            final int tieredK,
            final long rewriteBudget) {
        return new ResidentDynamizationPolicyConfig(tieredK, 2, 128L, 1_000, 4, rewriteBudget);
    }
}

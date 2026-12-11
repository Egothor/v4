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

import java.io.PrintStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Internal dry-run launcher for resident dynamization planner analysis.
 *
 * <p>This class is intentionally package-private. It is not a supported public
 * API and does not build, open, read, write, or mutate persistent resident index
 * files.</p>
 */
final class ResidentDynamizationDryRunCli {

    private ResidentDynamizationDryRunCli() {
    }

    /**
     * Runs the internal dry-run dynamization simulator.
     *
     * @param args command-line arguments
     */
    public static void main(final String[] args) {
        final int status = ResidentDynamizationDryRunSimulator.run(args, System.out, System.err);
        if (status != 0) {
            System.exit(status);
        }
    }
}

final class ResidentDynamizationDryRunSimulator {

    private static final int PERCENT_SCALE = 10_000;
    private static final int DEFAULT_K = 2;
    private static final int DEFAULT_MAX_SOURCE_FAN_IN = 64;
    private static final int DEFAULT_GALAMBOS_MAX_FAN_IN = 256;
    private static final int DEFAULT_GALAMBOS_MAX_SOURCES = 512;
    private static final int DEFAULT_GALAMBOS_MAX_GROUPS = 256;
    private static final int DEFAULT_GALAMBOS_MAX_ITERATIONS = 512;
    private static final int MAX_ITERATIONS = 1_000_000;
    private static final int DETAILED_TEXT_ITERATION_LIMIT = 100;
    private static final int MAX_INITIAL_POWER = 40;
    private static final int MAX_BARRELS = 512;
    static final long MAX_SEARCHES_AFTER_UPDATE = 1_000_000_000L;
    private static final int MAX_GALAMBOS_SLOT_INDEX = 62;
    private static final int GALAMBOS_ELIGIBLE_SLOT_SPAN = 3;
    private static final long WEIGHT_BOUND = 1_000_000L;
    private static final String DRY_RUN_NOTICE =
            "DRY-RUN PLANNER ANALYSIS ONLY - not production benchmark evidence";

    private ResidentDynamizationDryRunSimulator() {
    }

    static int run(
            final String[] args,
            final PrintStream out,
            final PrintStream err) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(err, "err");
        try {
            final SimulationOptions options = SimulationOptions.parse(args);
            final SimulationReport report = simulate(options);
            writeReport(report, options.format(), out);
            return 0;
        } catch (final IllegalArgumentException exception) {
            err.println(exception.getMessage());
            return 2;
        } catch (final ArithmeticException exception) {
            err.println("Dry-run numeric value exceeds the supported range.");
            return 2;
        }
    }

    static SimulationReport simulate(final SimulationOptions options) {
        final SimulationOptions selectedOptions = Objects.requireNonNull(options, "options");
        final ArrayList<PlannerSimulationReport> plannerReports = new ArrayList<>(selectedOptions.planners().size());
        for (final PlannerKind plannerKind : selectedOptions.planners()) {
            plannerReports.add(simulatePlanner(selectedOptions, plannerKind));
        }
        return new SimulationReport(selectedOptions, plannerReports);
    }

    static PlannerResult planForTesting(
            final String plannerName,
            final int k,
            final List<SimulatedSource> sources) {
        final List<PlannerKind> plannerKinds = PlannerKind.parse(plannerName);
        if (plannerKinds.size() != 1) {
            throw new IllegalArgumentException("A single planner name is required for planner test invocation.");
        }
        return plannerKinds.get(0).createAdapter(k).plan(sources);
    }

    private static PlannerSimulationReport simulatePlanner(
            final SimulationOptions options,
            final PlannerKind plannerKind) {
        final PlannerAdapter planner = plannerKind.createAdapter(options.k());
        ArrayList<SimulatedBarrel> activeBarrels = new ArrayList<>();
        activeBarrels.add(new SimulatedBarrel(1L, 1L, options.initialDocuments(), options.initialDocuments(), false));
        long nextBarrelId = 2L;
        long cumulativeReadCost = 0L;
        long cumulativeWriteCost = 0L;
        long cumulativeSearchReadCost = 0L;
        long cumulativeDeleted = 0L;
        final ArrayList<IterationReport> iterations = new ArrayList<>(options.iterations());
        for (int iteration = 1; iteration <= options.iterations(); iteration++) {
            final RoundInput roundInput = prepareRound(activeBarrels, nextBarrelId, options, iteration);
            nextBarrelId = roundInput.nextBarrelId();
            cumulativeDeleted = Math.addExact(cumulativeDeleted, roundInput.deletedCount());
            final PlannerResult plannerResult = planner.plan(roundInput.sources());
            final AppliedPlan appliedPlan = applyPlan(roundInput.sources(), plannerResult, nextBarrelId);
            nextBarrelId = appliedPlan.nextBarrelId();
            activeBarrels = appliedPlan.activeBarrels();
            cumulativeReadCost = Math.addExact(cumulativeReadCost, appliedPlan.readCost());
            cumulativeWriteCost = Math.addExact(cumulativeWriteCost, appliedPlan.writeCost());
            final BarrelTotals totals = barrelTotals(activeBarrels);
            final long searchReadCostPerSearch = totals.maxDocTotal();
            final long roundSearchReadCost = Math.multiplyExact(
                    options.searchesAfterUpdate(),
                    searchReadCostPerSearch);
            cumulativeSearchReadCost = Math.addExact(cumulativeSearchReadCost, roundSearchReadCost);
            final long roundUpdateTotalCost = Math.addExact(appliedPlan.readCost(), appliedPlan.writeCost());
            final long roundTotalCostIncludingSearch = Math.addExact(roundUpdateTotalCost, roundSearchReadCost);
            final long cumulativeUpdateTotalCost = Math.addExact(cumulativeReadCost, cumulativeWriteCost);
            final long cumulativeTotalCostIncludingSearch = Math.addExact(
                    cumulativeUpdateTotalCost,
                    cumulativeSearchReadCost);
            iterations.add(new IterationReport(
                    iteration,
                    roundInput.deleteDistribution(),
                    roundInput.deletedCount(),
                    roundInput.ghostAddedCount(),
                    plannerResult,
                    appliedPlan.mergeOperations(),
                    appliedPlan.readCost(),
                    appliedPlan.writeCost(),
                    roundUpdateTotalCost,
                    options.searchesAfterUpdate(),
                    searchReadCostPerSearch,
                    roundSearchReadCost,
                    cumulativeSearchReadCost,
                    roundTotalCostIncludingSearch,
                    cumulativeReadCost,
                    cumulativeWriteCost,
                    cumulativeUpdateTotalCost,
                    cumulativeTotalCostIncludingSearch,
                    scaledRatio(cumulativeTotalCostIncludingSearch, cumulativeDeleted, 1L),
                    cumulativeDeleted,
                    totals));
        }
        final long cumulativeUpdateTotalCost = Math.addExact(cumulativeReadCost, cumulativeWriteCost);
        final long cumulativeTotalCostIncludingSearch = Math.addExact(
                cumulativeUpdateTotalCost,
                cumulativeSearchReadCost);
        return new PlannerSimulationReport(
                plannerKind,
                planner.policyId(),
                iterations,
                barrelTotals(activeBarrels),
                cumulativeReadCost,
                cumulativeWriteCost,
                cumulativeUpdateTotalCost,
                cumulativeSearchReadCost,
                cumulativeTotalCostIncludingSearch,
                scaledRatio(cumulativeTotalCostIncludingSearch, cumulativeDeleted, 1L),
                cumulativeDeleted);
    }

    private static RoundInput prepareRound(
            final List<SimulatedBarrel> activeBarrels,
            final long nextBarrelId,
            final SimulationOptions options,
            final int iteration) {
        final DeleteDistribution distribution = distributeDeletes(
                activeBarrels,
                options.updateBasisPoints(),
                options.seed(),
                iteration);
        final ArrayList<SimulatedSource> sources = new ArrayList<>(
                distribution.updatedBarrels().size() + (distribution.deletedCount() == 0L ? 0 : 1));
        for (final SimulatedBarrel barrel : distribution.updatedBarrels()) {
            sources.add(SimulatedSource.active(barrel));
        }
        long afterGhostId = nextBarrelId;
        if (distribution.deletedCount() > 0L) {
            sources.add(SimulatedSource.ghost(nextBarrelId, distribution.deletedCount()));
            afterGhostId = Math.addExact(nextBarrelId, 1L);
        }
        return new RoundInput(
                sources,
                distribution,
                distribution.deletedCount(),
                distribution.deletedCount(),
                afterGhostId);
    }

    static DeleteDistribution distributeDeletes(
            final List<SimulatedBarrel> activeBarrels,
            final int updateBasisPoints,
            final long seed,
            final int iteration) {
        Objects.requireNonNull(activeBarrels, "activeBarrels");
        long totalLive = 0L;
        int liveBarrelCount = 0;
        for (final SimulatedBarrel barrel : activeBarrels) {
            totalLive = Math.addExact(totalLive, barrel.liveDocCount());
            if (barrel.liveDocCount() > 0L) {
                liveBarrelCount++;
            }
        }
        final long targetDeleted = percentageOf(totalLive, updateBasisPoints);
        final ArrayList<WeightedDeleteCandidate> candidates = new ArrayList<>(liveBarrelCount);
        long totalWeight = 0L;
        for (final SimulatedBarrel barrel : activeBarrels) {
            if (barrel.liveDocCount() > 0L) {
                final long key = mix64(seed ^ (((long) iteration) << 32) ^ barrel.id());
                final long weight = Math.floorMod(key, WEIGHT_BOUND) + 1L;
                totalWeight = Math.addExact(totalWeight, weight);
                candidates.add(new WeightedDeleteCandidate(barrel, weight, key));
            }
        }
        final long[] deletes = new long[candidates.size()];
        long allocated = 0L;
        for (int index = 0; index < candidates.size(); index++) {
            final WeightedDeleteCandidate candidate = candidates.get(index);
            final long quota = weightedQuota(targetDeleted, candidate.weight(), totalWeight);
            final long cappedQuota = Math.min(quota, candidate.barrel().liveDocCount());
            deletes[index] = cappedQuota;
            allocated = Math.addExact(allocated, cappedQuota);
        }
        long remainder = Math.subtractExact(targetDeleted, allocated);
        final ArrayList<Integer> repairOrder = deterministicCandidateOrder(candidates);
        for (final Integer boxedIndex : repairOrder) {
            if (remainder == 0L) {
                break;
            }
            final int index = boxedIndex.intValue();
            final WeightedDeleteCandidate candidate = candidates.get(index);
            final long capacity = Math.subtractExact(candidate.barrel().liveDocCount(), deletes[index]);
            final long add = Math.min(capacity, remainder);
            deletes[index] = Math.addExact(deletes[index], add);
            remainder = Math.subtractExact(remainder, add);
        }
        final ArrayList<SimulatedBarrel> updated = new ArrayList<>(activeBarrels.size());
        long actualDeleted = 0L;
        long minRatio = Long.MAX_VALUE;
        long maxRatio = 0L;
        int candidateIndex = 0;
        for (final SimulatedBarrel barrel : activeBarrels) {
            long deleted = 0L;
            if (barrel.liveDocCount() > 0L) {
                deleted = deletes[candidateIndex];
                candidateIndex++;
                final long ratio = ratioBasisPoints(deleted, barrel.liveDocCount());
                minRatio = Math.min(minRatio, ratio);
                maxRatio = Math.max(maxRatio, ratio);
            }
            actualDeleted = Math.addExact(actualDeleted, deleted);
            updated.add(new SimulatedBarrel(
                    barrel.id(),
                    barrel.generation(),
                    barrel.maxDoc(),
                    Math.subtractExact(barrel.liveDocCount(), deleted),
                    false));
        }
        if (liveBarrelCount == 0) {
            minRatio = 0L;
        }
        return new DeleteDistribution(
                updated,
                targetDeleted,
                actualDeleted,
                liveBarrelCount,
                minRatio,
                maxRatio,
                ratioBasisPoints(actualDeleted, totalLive));
    }

    private static ArrayList<Integer> deterministicCandidateOrder(final List<WeightedDeleteCandidate> candidates) {
        final ArrayList<Integer> order = new ArrayList<>(candidates.size());
        for (int index = 0; index < candidates.size(); index++) {
            order.add(Integer.valueOf(index));
        }
        order.sort((left, right) -> {
            final WeightedDeleteCandidate leftCandidate = candidates.get(left.intValue());
            final WeightedDeleteCandidate rightCandidate = candidates.get(right.intValue());
            int comparison = Long.compareUnsigned(leftCandidate.randomKey(), rightCandidate.randomKey());
            if (comparison != 0) {
                return comparison;
            }
            return Long.compare(leftCandidate.barrel().id(), rightCandidate.barrel().id());
        });
        return order;
    }

    private static AppliedPlan applyPlan(
            final List<SimulatedSource> sources,
            final PlannerResult plannerResult,
            final long firstTargetId) {
        final HashSet<Long> consumedSourceIds = new HashSet<>();
        long readCost = 0L;
        long writeCost = 0L;
        long nextTargetId = firstTargetId;
        final ArrayList<SimulatedMergeOperation> operations = new ArrayList<>(plannerResult.mergeGroups().size());
        final ArrayList<SimulatedBarrel> nextActive = new ArrayList<>(sources.size() + plannerResult.mergeGroups().size());
        for (final SimulatedMergeGroup mergeGroup : plannerResult.mergeGroups()) {
            long groupRead = 0L;
            long groupWrite = 0L;
            for (final SimulatedSource source : mergeGroup.sources()) {
                if (!consumedSourceIds.add(Long.valueOf(source.id()))) {
                    throw new IllegalArgumentException("Planner selected a source more than once.");
                }
                groupRead = Math.addExact(groupRead, source.maxDoc());
                groupWrite = Math.addExact(groupWrite, source.liveDocCount());
            }
            readCost = Math.addExact(readCost, groupRead);
            writeCost = Math.addExact(writeCost, groupWrite);
            final long targetId = nextTargetId;
            nextTargetId = Math.addExact(nextTargetId, 1L);
            operations.add(new SimulatedMergeOperation(targetId, mergeGroup.sources(), groupRead, groupWrite));
            if (groupWrite > 0L) {
                nextActive.add(new SimulatedBarrel(targetId, 0L, groupWrite, groupWrite, false));
            }
        }
        for (final SimulatedSource retained : plannerResult.retainedActiveSources()) {
            if (!consumedSourceIds.contains(Long.valueOf(retained.id()))) {
                nextActive.add(new SimulatedBarrel(
                        retained.id(),
                        retained.generation(),
                        retained.maxDoc(),
                        retained.liveDocCount(),
                        false));
            }
        }
        for (final SimulatedSource adoptedGhost : plannerResult.adoptedGhostSources()) {
            if (!consumedSourceIds.contains(Long.valueOf(adoptedGhost.id()))) {
                nextActive.add(new SimulatedBarrel(
                        adoptedGhost.id(),
                        0L,
                        adoptedGhost.maxDoc(),
                        adoptedGhost.liveDocCount(),
                        false));
            }
        }
        if (nextActive.size() > MAX_BARRELS) {
            throw new IllegalArgumentException("Simulated barrel count exceeds the dry-run bound.");
        }
        nextActive.sort(Comparator.comparingLong(SimulatedBarrel::id));
        return new AppliedPlan(nextActive, operations, readCost, writeCost, nextTargetId);
    }

    private static BarrelTotals barrelTotals(final List<SimulatedBarrel> barrels) {
        long maxDocTotal = 0L;
        long liveTotal = 0L;
        long deletedTotal = 0L;
        for (final SimulatedBarrel barrel : barrels) {
            maxDocTotal = Math.addExact(maxDocTotal, barrel.maxDoc());
            liveTotal = Math.addExact(liveTotal, barrel.liveDocCount());
            deletedTotal = Math.addExact(deletedTotal, barrel.deletedDocCount());
        }
        return new BarrelTotals(barrels.size(), liveTotal, maxDocTotal, deletedTotal);
    }

    private static void writeReport(
            final SimulationReport report,
            final OutputFormat outputFormat,
            final PrintStream out) {
        if (outputFormat == OutputFormat.CSV) {
            writeCsv(report, out);
        } else {
            writeText(report, out);
        }
    }

    private static void writeText(final SimulationReport report, final PrintStream out) {
        final SimulationOptions options = report.options();
        out.println(DRY_RUN_NOTICE);
        out.println("configuration:");
        out.println("  planners: " + plannerList(options.planners()));
        out.println("  iterations: " + options.iterations());
        out.println("  updatePercentBasisPoints: " + options.updateBasisPoints());
        out.println("  seed: " + options.seed());
        out.println("  initialDocuments: " + options.initialDocuments());
        out.println("  k: " + options.k());
        out.println("  searchesAfterUpdate: " + options.searchesAfterUpdate());
        for (final PlannerSimulationReport plannerReport : report.plannerReports()) {
            out.println();
            out.println("planner: " + plannerReport.plannerKind().cliName());
            out.println("policy: " + plannerReport.policyId());
            final int detailCount = detailedTextIterationCount(options, plannerReport.iterations().size());
            if (detailCount < plannerReport.iterations().size()) {
                out.println("detailedIterations: first " + detailCount + " of "
                        + plannerReport.iterations().size() + " shown; use --verbose for every iteration");
            }
            for (int iterationIndex = 0; iterationIndex < detailCount; iterationIndex++) {
                final IterationReport iteration = plannerReport.iterations().get(iterationIndex);
                out.println("iteration " + iteration.iteration() + ":");
                out.println("  deleted: " + iteration.deletedCount());
                out.println("  addedGhostDocs: " + iteration.addedGhostCount());
                out.println("  deleteRatioBpMinMaxAvg: " + iteration.deleteDistribution().minimumDeleteRatioBasisPoints()
                        + "/" + iteration.deleteDistribution().maximumDeleteRatioBasisPoints()
                        + "/" + iteration.deleteDistribution().averageDeleteRatioBasisPoints());
                out.println("  mergeGroups: " + iteration.plannerResult().mergeGroups().size());
                for (final SimulatedMergeOperation operation : iteration.mergeOperations()) {
                    out.println("    merge target=" + operation.targetId()
                            + " sources=" + sourceIds(operation.sources())
                            + " read=" + operation.readCost()
                            + " write=" + operation.writeCost());
                }
                out.println("  retained: " + iteration.plannerResult().retainedActiveSources().size());
                out.println("  adoptedGhosts: " + iteration.plannerResult().adoptedGhostSources().size());
                out.println("  discardedZeroLive: " + iteration.plannerResult().discardedSourceCount());
                out.println("  costReadWriteTotal: " + iteration.readCost()
                        + "/" + iteration.writeCost()
                        + "/" + iteration.totalCost());
                if (options.searchesAfterUpdate() > 0L) {
                    out.println("  searchCost: searchesAfterUpdate=" + iteration.searchesAfterUpdate()
                            + " perSearchRead=" + iteration.searchReadCostPerSearch()
                            + " roundRead=" + iteration.roundSearchReadCost()
                            + " cumulativeRead=" + iteration.cumulativeSearchReadCost());
                    out.println("  totalIncludingSearch: round=" + iteration.roundTotalCostIncludingSearch()
                            + " cumulative=" + iteration.cumulativeTotalCostIncludingSearch()
                            + " amortizedPerUpdatedDocument="
                            + iteration.amortizedTotalCostIncludingSearchPerUpdatedDocument());
                }
                out.println("  cumulativeReadWriteTotal: " + iteration.cumulativeReadCost()
                        + "/" + iteration.cumulativeWriteCost()
                        + "/" + iteration.cumulativeTotalCost());
                out.println("  amortizedCostPerDeletedMilli: "
                        + scaledRatio(iteration.cumulativeTotalCost(), iteration.cumulativeDeletedCount(), 1_000L));
                out.println("  totals: barrels=" + iteration.totals().barrelCount()
                        + " live=" + iteration.totals().liveDocTotal()
                        + " maxDoc=" + iteration.totals().maxDocTotal()
                        + " deleted=" + iteration.totals().deletedDocTotal());
            }
            out.println("final: barrels=" + plannerReport.finalTotals().barrelCount()
                    + " live=" + plannerReport.finalTotals().liveDocTotal()
                    + " maxDoc=" + plannerReport.finalTotals().maxDocTotal()
                    + " deleted=" + plannerReport.finalTotals().deletedDocTotal());
            out.println("cumulative: read=" + plannerReport.cumulativeReadCost()
                    + " write=" + plannerReport.cumulativeWriteCost()
                    + " total=" + plannerReport.cumulativeTotalCost()
                    + " amortizedMilli="
                    + scaledRatio(plannerReport.cumulativeTotalCost(), plannerReport.cumulativeDeletedCount(), 1_000L));
            if (options.searchesAfterUpdate() > 0L) {
                out.println("cumulativeIncludingSearch: searchRead=" + plannerReport.cumulativeSearchReadCost()
                        + " total=" + plannerReport.cumulativeTotalCostIncludingSearch()
                        + " amortizedPerUpdatedDocument="
                        + plannerReport.amortizedTotalCostIncludingSearchPerUpdatedDocument());
            }
        }
    }

    private static int detailedTextIterationCount(
            final SimulationOptions options,
            final int iterationCount) {
        if (options.verbose() || iterationCount <= DETAILED_TEXT_ITERATION_LIMIT) {
            return iterationCount;
        }
        return DETAILED_TEXT_ITERATION_LIMIT;
    }

    private static void writeCsv(final SimulationReport report, final PrintStream out) {
        out.println("notice,planner,seed,iteration,updatePercentBasisPoints,deletedCount,addedCount,"
                + "mergeGroupCount,retainedCount,adoptedGhostCount,discardedCount,readCost,writeCost,"
                + "totalCost,cumulativeReadCost,cumulativeWriteCost,cumulativeTotalCost,barrelCount,"
                + "liveDocTotal,maxDocTotal,deletedDocTotal,searchesAfterUpdate,searchReadCostPerSearch,"
                + "roundSearchReadCost,cumulativeSearchReadCost,roundTotalCostIncludingSearch,"
                + "cumulativeTotalCostIncludingSearch,amortizedTotalCostIncludingSearchPerUpdatedDocument");
        for (final PlannerSimulationReport plannerReport : report.plannerReports()) {
            for (final IterationReport iteration : plannerReport.iterations()) {
                out.println(DRY_RUN_NOTICE + ","
                        + plannerReport.plannerKind().cliName() + ","
                        + report.options().seed() + ","
                        + iteration.iteration() + ","
                        + report.options().updateBasisPoints() + ","
                        + iteration.deletedCount() + ","
                        + iteration.addedGhostCount() + ","
                        + iteration.plannerResult().mergeGroups().size() + ","
                        + iteration.plannerResult().retainedActiveSources().size() + ","
                        + iteration.plannerResult().adoptedGhostSources().size() + ","
                        + iteration.plannerResult().discardedSourceCount() + ","
                        + iteration.readCost() + ","
                        + iteration.writeCost() + ","
                        + iteration.totalCost() + ","
                        + iteration.cumulativeReadCost() + ","
                        + iteration.cumulativeWriteCost() + ","
                        + iteration.cumulativeTotalCost() + ","
                        + iteration.totals().barrelCount() + ","
                        + iteration.totals().liveDocTotal() + ","
                        + iteration.totals().maxDocTotal() + ","
                        + iteration.totals().deletedDocTotal() + ","
                        + iteration.searchesAfterUpdate() + ","
                        + iteration.searchReadCostPerSearch() + ","
                        + iteration.roundSearchReadCost() + ","
                        + iteration.cumulativeSearchReadCost() + ","
                        + iteration.roundTotalCostIncludingSearch() + ","
                        + iteration.cumulativeTotalCostIncludingSearch() + ","
                        + iteration.amortizedTotalCostIncludingSearchPerUpdatedDocument());
            }
        }
    }

    private static String sourceIds(final List<SimulatedSource> sources) {
        final StringBuilder builder = new StringBuilder();
        builder.append('[');
        for (int index = 0; index < sources.size(); index++) {
            if (index > 0) {
                builder.append(' ');
            }
            builder.append(sources.get(index).id());
        }
        builder.append(']');
        return builder.toString();
    }

    private static String plannerList(final List<PlannerKind> planners) {
        final StringBuilder builder = new StringBuilder();
        for (int index = 0; index < planners.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(planners.get(index).cliName());
        }
        return builder.toString();
    }

    private static long percentageOf(final long value, final int basisPoints) {
        final BigInteger numerator = BigInteger.valueOf(value)
                .multiply(BigInteger.valueOf((long) basisPoints))
                .add(BigInteger.valueOf(PERCENT_SCALE / 2L));
        return numerator.divide(BigInteger.valueOf(PERCENT_SCALE)).longValueExact();
    }

    private static long weightedQuota(
            final long target,
            final long weight,
            final long totalWeight) {
        if (target == 0L || totalWeight == 0L) {
            return 0L;
        }
        return BigInteger.valueOf(target)
                .multiply(BigInteger.valueOf(weight))
                .divide(BigInteger.valueOf(totalWeight))
                .longValueExact();
    }

    private static long ratioBasisPoints(final long numerator, final long denominator) {
        if (denominator == 0L) {
            return 0L;
        }
        return BigInteger.valueOf(numerator)
                .multiply(BigInteger.valueOf(PERCENT_SCALE))
                .divide(BigInteger.valueOf(denominator))
                .longValueExact();
    }

    private static long scaledRatio(
            final long numerator,
            final long denominator,
            final long scale) {
        if (denominator == 0L) {
            return 0L;
        }
        return BigInteger.valueOf(numerator)
                .multiply(BigInteger.valueOf(scale))
                .divide(BigInteger.valueOf(denominator))
                .longValueExact();
    }

    private static long mix64(final long input) {
        long value = input + 0x9E3779B97F4A7C15L;
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    private enum PlannerKind {
        KMERGE("kmerge") {
            @Override
            PlannerAdapter createAdapter(final int k) {
                return new KMergeAdapter(k);
            }
        },
        GALAMBOS1998("galambos1998") {
            @Override
            PlannerAdapter createAdapter(final int k) {
                return new Galambos1998Adapter();
            }
        };

        private final String cliName;

        PlannerKind(final String cliName) {
            this.cliName = cliName;
        }

        String cliName() {
            return this.cliName;
        }

        abstract PlannerAdapter createAdapter(int k);

        static List<PlannerKind> parse(final String value) {
            if ("all".equals(value)) {
                return List.of(KMERGE, GALAMBOS1998);
            }
            for (final PlannerKind plannerKind : values()) {
                if (plannerKind.cliName.equals(value)) {
                    return List.of(plannerKind);
                }
            }
            throw new IllegalArgumentException("Invalid planner. Expected kmerge, galambos1998, or all.");
        }
    }

    private enum OutputFormat {
        TEXT("text"),
        CSV("csv");

        private final String cliName;

        OutputFormat(final String cliName) {
            this.cliName = cliName;
        }

        static OutputFormat parse(final String value) {
            for (final OutputFormat outputFormat : values()) {
                if (outputFormat.cliName.equals(value)) {
                    return outputFormat;
                }
            }
            throw new IllegalArgumentException("Invalid output format. Expected text or csv.");
        }
    }

    record SimulationOptions(
            List<PlannerKind> planners,
            int iterations,
            int updateBasisPoints,
            long seed,
            long initialDocuments,
            int k,
            long searchesAfterUpdate,
            OutputFormat format,
            boolean verbose) {

        SimulationOptions {
            planners = List.copyOf(Objects.requireNonNull(planners, "planners"));
            format = Objects.requireNonNull(format, "format");
            if (planners.isEmpty()) {
                throw new IllegalArgumentException("At least one planner is required.");
            }
            if (iterations <= 0 || iterations > MAX_ITERATIONS) {
                throw new IllegalArgumentException("Iterations must be between 1 and " + MAX_ITERATIONS + ".");
            }
            if (updateBasisPoints <= 0 || updateBasisPoints > PERCENT_SCALE) {
                throw new IllegalArgumentException("Update percent must be greater than 0 and at most 100.");
            }
            if (initialDocuments <= 0L) {
                throw new IllegalArgumentException("Initial document count must be positive.");
            }
            if (k < ResidentKMergeTransactionPolicy.MINIMUM_K) {
                throw new IllegalArgumentException("K-merge k must be at least two.");
            }
            if (searchesAfterUpdate < 0L || searchesAfterUpdate > MAX_SEARCHES_AFTER_UPDATE) {
                throw new IllegalArgumentException(
                        "Searches after update must be between 0 and " + MAX_SEARCHES_AFTER_UPDATE + ".");
            }
        }

        static SimulationOptions parse(final String[] args) {
            List<PlannerKind> planners = null;
            Integer iterations = null;
            Integer updateBasisPoints = null;
            Long seed = null;
            Long initialDocuments = null;
            Integer k = Integer.valueOf(DEFAULT_K);
            Long searchesAfterUpdate = Long.valueOf(0L);
            OutputFormat format = OutputFormat.TEXT;
            boolean verbose = false;
            int index = 0;
            while (index < args.length) {
                final String argument = args[index];
                if ("--verbose".equals(argument)) {
                    verbose = true;
                    index++;
                } else if ("--planner".equals(argument)) {
                    planners = PlannerKind.parse(nextValue(args, index + 1, argument));
                    index += 2;
                } else if ("--iterations".equals(argument)) {
                    iterations = Integer.valueOf(parsePositiveInt(nextValue(args, index + 1, argument), "iterations"));
                    index += 2;
                } else if ("--update-percent".equals(argument)) {
                    updateBasisPoints = Integer.valueOf(parsePercentBasisPoints(nextValue(args, index + 1, argument)));
                    index += 2;
                } else if ("--seed".equals(argument)) {
                    seed = Long.valueOf(parseLong(nextValue(args, index + 1, argument), "seed"));
                    index += 2;
                } else if ("--initial-power".equals(argument)) {
                    if (initialDocuments != null) {
                        throw new IllegalArgumentException("Specify only one initial state option.");
                    }
                    initialDocuments = Long.valueOf(powerOfTwoDocuments(nextValue(args, index + 1, argument)));
                    index += 2;
                } else if ("--initial-documents".equals(argument)) {
                    if (initialDocuments != null) {
                        throw new IllegalArgumentException("Specify only one initial state option.");
                    }
                    initialDocuments = Long.valueOf(parsePositiveLong(
                            nextValue(args, index + 1, argument),
                            "initial-documents"));
                    index += 2;
                } else if ("--k".equals(argument)) {
                    k = Integer.valueOf(parsePositiveInt(nextValue(args, index + 1, argument), "k"));
                    index += 2;
                } else if ("--searches-after-update".equals(argument)) {
                    searchesAfterUpdate = Long.valueOf(parseBoundedNonNegativeLong(
                            nextValue(args, index + 1, argument),
                            "searches-after-update",
                            MAX_SEARCHES_AFTER_UPDATE));
                    index += 2;
                } else if ("--format".equals(argument)) {
                    format = OutputFormat.parse(nextValue(args, index + 1, argument));
                    index += 2;
                } else {
                    throw new IllegalArgumentException("Unknown argument: " + argument);
                }
            }
            if (planners == null || iterations == null || updateBasisPoints == null || seed == null
                    || initialDocuments == null) {
                throw new IllegalArgumentException("Missing required dry-run simulator arguments.");
            }
            return new SimulationOptions(
                    planners,
                    iterations.intValue(),
                    updateBasisPoints.intValue(),
                    seed.longValue(),
                    initialDocuments.longValue(),
                    k.intValue(),
                    searchesAfterUpdate.longValue(),
                    format,
                    verbose);
        }

        private static String nextValue(
                final String[] args,
                final int index,
                final String optionName) {
            if (index >= args.length) {
                throw new IllegalArgumentException("Missing value for " + optionName + ".");
            }
            return args[index];
        }

        private static int parsePositiveInt(
                final String value,
                final String name) {
            final long parsed = parseLong(value, name);
            if (parsed <= 0L || parsed > Integer.MAX_VALUE) {
                throw new IllegalArgumentException(name + " must be a positive integer.");
            }
            return (int) parsed;
        }

        private static long parsePositiveLong(
                final String value,
                final String name) {
            final long parsed = parseLong(value, name);
            if (parsed <= 0L) {
                throw new IllegalArgumentException(name + " must be positive.");
            }
            return parsed;
        }

        private static long parseBoundedNonNegativeLong(
                final String value,
                final String name,
                final long maximum) {
            final long parsed = parseLong(value, name);
            if (parsed < 0L || parsed > maximum) {
                throw new IllegalArgumentException(name + " must be between 0 and " + maximum + ".");
            }
            return parsed;
        }

        private static long parseLong(
                final String value,
                final String name) {
            try {
                return Long.parseLong(value);
            } catch (final NumberFormatException exception) {
                throw new IllegalArgumentException(name + " must be an integer.", exception);
            }
        }

        private static int parsePercentBasisPoints(final String value) {
            if (value.isBlank()) {
                throw new IllegalArgumentException("Update percent must not be blank.");
            }
            int whole = 0;
            int fractional = 0;
            int fractionalDigits = 0;
            boolean decimalSeen = false;
            for (int index = 0; index < value.length(); index++) {
                final char character = value.charAt(index);
                if (character == '.') {
                    if (decimalSeen) {
                        throw new IllegalArgumentException("Update percent must be a decimal number.");
                    }
                    decimalSeen = true;
                } else if (character >= '0' && character <= '9') {
                    if (decimalSeen) {
                        if (fractionalDigits >= 2) {
                            throw new IllegalArgumentException(
                                    "Update percent supports at most two fractional digits.");
                        }
                        fractional = Math.addExact(Math.multiplyExact(fractional, 10), character - '0');
                        fractionalDigits++;
                    } else {
                        whole = Math.addExact(Math.multiplyExact(whole, 10), character - '0');
                    }
                } else {
                    throw new IllegalArgumentException("Update percent must be a decimal number.");
                }
            }
            while (fractionalDigits < 2) {
                fractional = Math.multiplyExact(fractional, 10);
                fractionalDigits++;
            }
            final int basisPoints = Math.addExact(Math.multiplyExact(whole, 100), fractional);
            if (basisPoints <= 0 || basisPoints > PERCENT_SCALE) {
                throw new IllegalArgumentException("Update percent must be greater than 0 and at most 100.");
            }
            return basisPoints;
        }

        private static long powerOfTwoDocuments(final String value) {
            final int power = parsePositiveInt(value, "initial-power");
            if (power > MAX_INITIAL_POWER) {
                throw new IllegalArgumentException("Initial power exceeds the supported dry-run range.");
            }
            return Math.multiplyExact(1L, 1L << power);
        }
    }

    private interface PlannerAdapter {

        String policyId();

        PlannerResult plan(List<SimulatedSource> sources);
    }

    private static final class KMergeAdapter implements PlannerAdapter {

        private static final Comparator<PlacementObject> ORDER =
                Comparator.comparingLong(PlacementObject::stratumIndex)
                        .thenComparingInt(PlacementObject::sourceOrderRank)
                        .thenComparingLong(PlacementObject::placementSize)
                        .thenComparingLong(PlacementObject::minimumSourceId);

        private final int k;

        private KMergeAdapter(final int k) {
            if (k < ResidentKMergeTransactionPolicy.MINIMUM_K) {
                throw new IllegalArgumentException("K-merge k must be at least two.");
            }
            this.k = k;
        }

        @Override
        public String policyId() {
            return "resident-k-merge-v2";
        }

        @Override
        public PlannerResult plan(final List<SimulatedSource> sources) {
            final NormalizedObjects normalizedObjects = normalize(sources);
            final TreeMap<Integer, ArrayList<PlacementObject>> partitions = partition(normalizedObjects.objects());
            final ArrayList<SimulatedMergeGroup> mergeGroups = new ArrayList<>();
            final ArrayList<SimulatedSource> retainedActive = new ArrayList<>();
            final ArrayList<SimulatedSource> adoptedGhosts = new ArrayList<>();
            long groupId = 0L;
            for (final ArrayList<PlacementObject> partitionObjects : partitions.values()) {
                final List<PlacementObject> finalObjects = placePartition(partitionObjects);
                for (final PlacementObject placementObject : finalObjects) {
                    if (placementObject.mergeOperation()) {
                        mergeGroups.add(new SimulatedMergeGroup(groupId, placementObject.sources()));
                        groupId = Math.addExact(groupId, 1L);
                    } else {
                        retainSource(placementObject.sources().get(0), retainedActive, adoptedGhosts);
                    }
                }
            }
            return new PlannerResult(
                    policyId(),
                    mergeGroups,
                    retainedActive,
                    adoptedGhosts,
                    normalizedObjects.discardedActive(),
                    normalizedObjects.discardedGhosts(),
                    0);
        }

        private NormalizedObjects normalize(final List<SimulatedSource> sources) {
            final ArrayList<PlacementObject> objects = new ArrayList<>(sources.size());
            final ArrayList<SimulatedSource> discardedActive = new ArrayList<>();
            final ArrayList<SimulatedSource> discardedGhosts = new ArrayList<>();
            for (final SimulatedSource source : sources) {
                if (source.liveDocCount() == 0L) {
                    if (source.kind() == SimulatedSourceKind.GHOST) {
                        discardedGhosts.add(source);
                    } else {
                        discardedActive.add(source);
                    }
                } else {
                    objects.add(PlacementObject.source(source, kMergeStratumIndex(this.k, source.maxDoc())));
                }
            }
            return new NormalizedObjects(objects, discardedActive, discardedGhosts, 0);
        }

        private List<PlacementObject> placePartition(final List<PlacementObject> initialObjects) {
            ArrayList<PlacementObject> currentObjects = sortedObjects(initialObjects, ORDER);
            int iteration = 0;
            while (true) {
                iteration = Math.addExact(iteration, 1);
                if (iteration > initialObjects.size() + 1) {
                    throw new IllegalArgumentException("K-merge dry-run planning iteration limit exceeded.");
                }
                final int overflowStart = firstOverflowStart(currentObjects);
                if (overflowStart < 0) {
                    return currentObjects;
                }
                final ArrayList<PlacementObject> nextObjects = remainingObjects(
                        currentObjects,
                        overflowStart,
                        this.k);
                nextObjects.add(PlacementObject.mergeFromObjects(
                        currentObjects.subList(overflowStart, overflowStart + this.k),
                        this.k,
                        DEFAULT_MAX_SOURCE_FAN_IN,
                        true));
                currentObjects = sortedObjects(nextObjects, ORDER);
            }
        }

        private int firstOverflowStart(final List<PlacementObject> objects) {
            int index = 0;
            while (index < objects.size()) {
                final PlacementObject first = objects.get(index);
                final int compatibilityClass = first.compatibilityClass();
                final long stratumIndex = first.stratumIndex();
                final int start = index;
                while (index < objects.size()
                        && objects.get(index).compatibilityClass() == compatibilityClass
                        && objects.get(index).stratumIndex() == stratumIndex) {
                    index++;
                }
                if (index - start > this.k) {
                    return start;
                }
            }
            return -1;
        }
    }

    private static final class Galambos1998Adapter implements PlannerAdapter {

        private static final Comparator<PlacementObject> ORDER =
                Comparator.comparingInt(PlacementObject::sourceOrderRankForGalambos)
                        .thenComparing(Comparator.comparingLong(PlacementObject::placementSize).reversed())
                        .thenComparingLong(PlacementObject::minimumSourceId);

        @Override
        public String policyId() {
            return "resident-galambos1998-v1";
        }

        @Override
        public PlannerResult plan(final List<SimulatedSource> sources) {
            if (sources.size() > DEFAULT_GALAMBOS_MAX_SOURCES) {
                throw new IllegalArgumentException("Galambos1998 dry-run source count exceeds planner limit.");
            }
            final NormalizedObjects normalizedObjects = normalize(sources);
            final TreeMap<Integer, ArrayList<PlacementObject>> partitions = partition(normalizedObjects.objects());
            final ArrayList<SimulatedMergeGroup> mergeGroups = new ArrayList<>();
            final ArrayList<SimulatedSource> retainedActive = new ArrayList<>();
            final ArrayList<SimulatedSource> adoptedGhosts = new ArrayList<>();
            int totalIterations = 0;
            long groupId = 0L;
            for (final ArrayList<PlacementObject> partitionObjects : partitions.values()) {
                final PartitionResult partitionResult = placePartition(partitionObjects);
                totalIterations = Math.addExact(totalIterations, partitionResult.iterationCount());
                for (final PlacementObject placementObject : partitionResult.finalObjects()) {
                    if (placementObject.mergeOperation()) {
                        if (mergeGroups.size() >= DEFAULT_GALAMBOS_MAX_GROUPS) {
                            throw new IllegalArgumentException("Galambos1998 dry-run merge group limit exceeded.");
                        }
                        mergeGroups.add(new SimulatedMergeGroup(groupId, placementObject.sources()));
                        groupId = Math.addExact(groupId, 1L);
                    } else {
                        retainSource(placementObject.sources().get(0), retainedActive, adoptedGhosts);
                    }
                }
            }
            return new PlannerResult(
                    policyId(),
                    mergeGroups,
                    retainedActive,
                    adoptedGhosts,
                    normalizedObjects.discardedActive(),
                    normalizedObjects.discardedGhosts(),
                    totalIterations + normalizedObjects.lowFillSelfCompactionCount());
        }

        private NormalizedObjects normalize(final List<SimulatedSource> sources) {
            final ArrayList<PlacementObject> objects = new ArrayList<>(sources.size());
            final ArrayList<SimulatedSource> discardedActive = new ArrayList<>();
            final ArrayList<SimulatedSource> discardedGhosts = new ArrayList<>();
            int lowFillCount = 0;
            for (final SimulatedSource source : sources) {
                if (source.liveDocCount() == 0L) {
                    if (source.kind() == SimulatedSourceKind.GHOST) {
                        discardedGhosts.add(source);
                    } else {
                        discardedActive.add(source);
                    }
                } else if (source.kind() != SimulatedSourceKind.GHOST
                        && !moreThanOneEighthLive(source.liveDocCount(), source.maxDoc())) {
                    objects.add(PlacementObject.merge(
                            List.of(source),
                            source.compatibilityClass(),
                            DEFAULT_GALAMBOS_MAX_FAN_IN));
                    lowFillCount++;
                } else {
                    objects.add(PlacementObject.source(source, galambosPreferredEligibleIndex(source.maxDoc())));
                }
            }
            return new NormalizedObjects(objects, discardedActive, discardedGhosts, lowFillCount);
        }

        private PartitionResult placePartition(final List<PlacementObject> initialObjects) {
            ArrayList<PlacementObject> currentObjects = sortedObjects(initialObjects, ORDER);
            int iterationCount = 0;
            while (true) {
                iterationCount = Math.addExact(iterationCount, 1);
                if (iterationCount > DEFAULT_GALAMBOS_MAX_ITERATIONS) {
                    throw new IllegalArgumentException("Galambos1998 dry-run placement iteration limit exceeded.");
                }
                final PlacementPassResult passResult = placementPass(currentObjects);
                if (!passResult.auxiliaryBucketUsed()) {
                    return new PartitionResult(passResult.finalObjects(), iterationCount);
                }
                if (passResult.finalObjects().size() >= currentObjects.size()) {
                    throw new IllegalArgumentException("Galambos1998 dry-run placement did not reduce object count.");
                }
                currentObjects = sortedObjects(passResult.finalObjects(), ORDER);
            }
        }

        private PlacementPassResult placementPass(final List<PlacementObject> objects) {
            final PlacementObject[] mainArray = new PlacementObject[MAX_GALAMBOS_SLOT_INDEX + 1];
            final boolean[] consumedMainSlots = new boolean[mainArray.length];
            final TreeMap<Long, ArrayList<PlacementObject>> auxiliaryBuckets = new TreeMap<>();
            boolean auxiliaryBucketUsed = false;
            for (final PlacementObject object : objects) {
                final long[] eligibleIndexes = galambosEligibleIndexes(object.placementSize());
                boolean placed = false;
                for (final long eligibleIndex : eligibleIndexes) {
                    final int arrayIndex = Math.toIntExact(eligibleIndex);
                    if (mainArray[arrayIndex] == null) {
                        mainArray[arrayIndex] = object;
                        placed = true;
                        break;
                    }
                }
                if (!placed) {
                    bucketFor(auxiliaryBuckets, eligibleIndexes[0]).add(object);
                    auxiliaryBucketUsed = true;
                }
            }
            if (!auxiliaryBucketUsed) {
                return new PlacementPassResult(nonNullMainObjects(mainArray), false);
            }
            final ArrayList<PlacementObject> nextObjects = mergedAuxiliaryObjects(
                    auxiliaryBuckets,
                    mainArray,
                    consumedMainSlots);
            for (int index = 0; index < mainArray.length; index++) {
                if (mainArray[index] != null && !consumedMainSlots[index]) {
                    nextObjects.add(mainArray[index]);
                }
            }
            return new PlacementPassResult(nextObjects, true);
        }

        private static ArrayList<PlacementObject> mergedAuxiliaryObjects(
                final TreeMap<Long, ArrayList<PlacementObject>> auxiliaryBuckets,
                final PlacementObject[] mainArray,
                final boolean[] consumedMainSlots) {
            final ArrayList<PlacementObject> nextObjects = new ArrayList<>(auxiliaryBuckets.size());
            for (final Long bucketIndex : auxiliaryBuckets.keySet()) {
                final ArrayList<PlacementObject> mergeInputs = auxiliaryBuckets.get(bucketIndex);
                final int arrayIndex = Math.toIntExact(bucketIndex.longValue());
                final PlacementObject mainObject = mainArray[arrayIndex];
                if (mainObject != null) {
                    mergeInputs.add(mainObject);
                    consumedMainSlots[arrayIndex] = true;
                }
                nextObjects.add(PlacementObject.mergeFromObjects(
                        mergeInputs,
                        0,
                        DEFAULT_GALAMBOS_MAX_FAN_IN,
                        false));
            }
            return nextObjects;
        }

        private static ArrayList<PlacementObject> nonNullMainObjects(final PlacementObject[] mainArray) {
            final ArrayList<PlacementObject> objects = new ArrayList<>(mainArray.length);
            for (final PlacementObject object : mainArray) {
                if (object != null) {
                    objects.add(object);
                }
            }
            return objects;
        }
    }

    private static void retainSource(
            final SimulatedSource source,
            final ArrayList<SimulatedSource> retainedActive,
            final ArrayList<SimulatedSource> adoptedGhosts) {
        if (source.kind() == SimulatedSourceKind.GHOST) {
            adoptedGhosts.add(source);
        } else {
            retainedActive.add(source);
        }
    }

    private static TreeMap<Integer, ArrayList<PlacementObject>> partition(final List<PlacementObject> objects) {
        final TreeMap<Integer, ArrayList<PlacementObject>> partitions = new TreeMap<>();
        for (final PlacementObject object : objects) {
            bucketFor(partitions, object.compatibilityClass()).add(object);
        }
        return partitions;
    }

    private static <K> ArrayList<PlacementObject> bucketFor(
            final TreeMap<K, ArrayList<PlacementObject>> buckets,
            final K key) {
        ArrayList<PlacementObject> bucket = buckets.get(key);
        if (bucket == null) {
            bucket = new ArrayList<>();
            buckets.put(key, bucket);
        }
        return bucket;
    }

    private static ArrayList<PlacementObject> sortedObjects(
            final List<PlacementObject> objects,
            final Comparator<PlacementObject> comparator) {
        final ArrayList<PlacementObject> sorted = new ArrayList<>(objects.size());
        for (final PlacementObject object : objects) {
            sorted.add(Objects.requireNonNull(object, "object"));
        }
        sorted.sort(comparator);
        return sorted;
    }

    private static ArrayList<PlacementObject> remainingObjects(
            final List<PlacementObject> objects,
            final int groupStart,
            final int groupSize) {
        final ArrayList<PlacementObject> remainingObjects = new ArrayList<>(objects.size());
        final int groupEnd = Math.addExact(groupStart, groupSize);
        for (int index = 0; index < objects.size(); index++) {
            if (index < groupStart || index >= groupEnd) {
                remainingObjects.add(objects.get(index));
            }
        }
        return remainingObjects;
    }

    private static long kMergeStratumIndex(
            final int k,
            final long placementSize) {
        if (placementSize <= 0L) {
            return -1L;
        }
        if (placementSize == 1L) {
            return 0L;
        }
        long stratumIndex = 1L;
        long upperBound = k;
        while (placementSize > upperBound) {
            stratumIndex = Math.addExact(stratumIndex, 1L);
            if (upperBound > Long.MAX_VALUE / k) {
                throw new IllegalArgumentException("K-merge dry-run stratum exceeds supported range.");
            }
            upperBound *= k;
        }
        return stratumIndex;
    }

    private static boolean moreThanOneEighthLive(
            final long liveDocCount,
            final long maxDoc) {
        return BigInteger.valueOf(liveDocCount)
                .multiply(BigInteger.valueOf(8L))
                .compareTo(BigInteger.valueOf(maxDoc)) > 0;
    }

    private static long[] galambosEligibleIndexes(final long placementSize) {
        final long preferredIndex = galambosPreferredEligibleIndex(placementSize);
        return new long[] {
                preferredIndex,
                Math.addExact(preferredIndex, 1L),
                Math.addExact(preferredIndex, 2L)
        };
    }

    private static long galambosPreferredEligibleIndex(final long placementSize) {
        if (placementSize <= 0L) {
            throw new IllegalArgumentException("Galambos1998 dry-run placement size must be positive.");
        }
        long index = 0L;
        long upperBound = 1L;
        while (placementSize > upperBound) {
            index = Math.addExact(index, 1L);
            if (upperBound > (Long.MAX_VALUE >>> 1)) {
                throw new IllegalArgumentException("Galambos1998 dry-run placement size exceeds supported range.");
            }
            upperBound <<= 1;
        }
        if (index + GALAMBOS_ELIGIBLE_SLOT_SPAN - 1L > MAX_GALAMBOS_SLOT_INDEX) {
            throw new IllegalArgumentException("Galambos1998 dry-run placement size exceeds supported slot range.");
        }
        return index;
    }

    enum SimulatedSourceKind {
        ACTIVE,
        ACTIVE_WITH_PENDING_DELETES,
        GHOST,
        MERGE
    }

    record SimulatedBarrel(
            long id,
            long generation,
            long maxDoc,
            long liveDocCount,
            boolean ghost) {

        SimulatedBarrel {
            if (id <= 0L || generation < 0L || maxDoc < 0L || liveDocCount < 0L || liveDocCount > maxDoc) {
                throw new IllegalArgumentException("Invalid simulated barrel shape.");
            }
        }

        long deletedDocCount() {
            return Math.subtractExact(this.maxDoc, this.liveDocCount);
        }
    }

    record SimulatedSource(
            long id,
            long generation,
            long maxDoc,
            long liveDocCount,
            SimulatedSourceKind kind,
            int compatibilityClass) {

        SimulatedSource {
            kind = Objects.requireNonNull(kind, "kind");
            if (id <= 0L || generation < 0L || maxDoc < 0L || liveDocCount < 0L || liveDocCount > maxDoc
                    || compatibilityClass < 0) {
                throw new IllegalArgumentException("Invalid simulated source shape.");
            }
        }

        static SimulatedSource active(final SimulatedBarrel barrel) {
            final SimulatedSourceKind sourceKind = barrel.liveDocCount() < barrel.maxDoc()
                    ? SimulatedSourceKind.ACTIVE_WITH_PENDING_DELETES
                    : SimulatedSourceKind.ACTIVE;
            return new SimulatedSource(
                    barrel.id(),
                    barrel.generation(),
                    barrel.maxDoc(),
                    barrel.liveDocCount(),
                    sourceKind,
                    0);
        }

        static SimulatedSource ghost(
                final long id,
                final long documentCount) {
            return new SimulatedSource(id, 0L, documentCount, documentCount, SimulatedSourceKind.GHOST, 0);
        }
    }

    private record PlacementObject(
            List<SimulatedSource> sources,
            long placementSize,
            long stratumIndex,
            int compatibilityClass,
            boolean mergeOperation) {

        private PlacementObject {
            sources = List.copyOf(Objects.requireNonNull(sources, "sources"));
            if (sources.isEmpty() || placementSize <= 0L || compatibilityClass < 0) {
                throw new IllegalArgumentException("Invalid dry-run placement object shape.");
            }
        }

        static PlacementObject source(
                final SimulatedSource source,
                final long stratumIndex) {
            return new PlacementObject(
                    List.of(source),
                    source.maxDoc(),
                    stratumIndex,
                    source.compatibilityClass(),
                    false);
        }

        static PlacementObject merge(
                final List<SimulatedSource> sources,
                final int compatibilityClass,
                final int maxFanIn) {
            long plannedSize = 0L;
            final ArrayList<SimulatedSource> copy = new ArrayList<>(sources.size());
            for (final SimulatedSource source : sources) {
                if (source.compatibilityClass() != compatibilityClass) {
                    throw new IllegalArgumentException("Dry-run planner cannot merge across compatibility classes.");
                }
                plannedSize = Math.addExact(plannedSize, source.liveDocCount());
                copy.add(source);
            }
            if (copy.size() > maxFanIn) {
                throw new IllegalArgumentException("Dry-run flat merge fan-in exceeds policy limit.");
            }
            return new PlacementObject(copy, plannedSize, 0L, compatibilityClass, true);
        }

        static PlacementObject mergeFromObjects(
                final List<PlacementObject> objects,
                final int k,
                final int maxFanIn,
                final boolean kMerge) {
            final int compatibilityClass = objects.get(0).compatibilityClass();
            final ArrayList<SimulatedSource> sources = new ArrayList<>();
            for (final PlacementObject object : objects) {
                if (object.compatibilityClass() != compatibilityClass) {
                    throw new IllegalArgumentException("Dry-run planner cannot merge across compatibility classes.");
                }
                sources.addAll(object.sources());
            }
            final PlacementObject merge = merge(sources, compatibilityClass, maxFanIn);
            if (!kMerge) {
                return new PlacementObject(
                        merge.sources(),
                        merge.placementSize(),
                        galambosPreferredEligibleIndex(merge.placementSize()),
                        compatibilityClass,
                        true);
            }
            return new PlacementObject(
                    merge.sources(),
                    merge.placementSize(),
                    kMergeStratumIndex(k, merge.placementSize()),
                    compatibilityClass,
                    true);
        }

        int sourceOrderRank() {
            if (this.mergeOperation) {
                return 2;
            }
            if (this.sources.get(0).kind() == SimulatedSourceKind.GHOST) {
                return 3;
            }
            if (this.sources.get(0).kind() == SimulatedSourceKind.ACTIVE_WITH_PENDING_DELETES) {
                return 1;
            }
            return 0;
        }

        int sourceOrderRankForGalambos() {
            if (!this.mergeOperation && this.sources.get(0).kind() == SimulatedSourceKind.GHOST) {
                return 1;
            }
            return 0;
        }

        long minimumSourceId() {
            long minimum = this.sources.get(0).id();
            for (int index = 1; index < this.sources.size(); index++) {
                minimum = Math.min(minimum, this.sources.get(index).id());
            }
            return minimum;
        }
    }

    private record NormalizedObjects(
            List<PlacementObject> objects,
            List<SimulatedSource> discardedActive,
            List<SimulatedSource> discardedGhosts,
            int lowFillSelfCompactionCount) {

        private NormalizedObjects {
            objects = List.copyOf(objects);
            discardedActive = List.copyOf(discardedActive);
            discardedGhosts = List.copyOf(discardedGhosts);
        }
    }

    private record PartitionResult(
            List<PlacementObject> finalObjects,
            int iterationCount) {

        private PartitionResult {
            finalObjects = List.copyOf(finalObjects);
        }
    }

    private record PlacementPassResult(
            List<PlacementObject> finalObjects,
            boolean auxiliaryBucketUsed) {

        private PlacementPassResult {
            finalObjects = List.copyOf(finalObjects);
        }
    }

    record PlannerResult(
            String policyId,
            List<SimulatedMergeGroup> mergeGroups,
            List<SimulatedSource> retainedActiveSources,
            List<SimulatedSource> adoptedGhostSources,
            List<SimulatedSource> discardedActiveSources,
            List<SimulatedSource> discardedGhostSources,
            int plannerIterationCount) {

        PlannerResult {
            policyId = Objects.requireNonNull(policyId, "policyId");
            mergeGroups = List.copyOf(mergeGroups);
            retainedActiveSources = List.copyOf(retainedActiveSources);
            adoptedGhostSources = List.copyOf(adoptedGhostSources);
            discardedActiveSources = List.copyOf(discardedActiveSources);
            discardedGhostSources = List.copyOf(discardedGhostSources);
        }

        int discardedSourceCount() {
            return this.discardedActiveSources.size() + this.discardedGhostSources.size();
        }
    }

    record SimulatedMergeGroup(
            long groupId,
            List<SimulatedSource> sources) {

        SimulatedMergeGroup {
            final ArrayList<SimulatedSource> sortedSources = new ArrayList<>(sources);
            sortedSources.sort(Comparator.comparingLong(SimulatedSource::id));
            sources = List.copyOf(sortedSources);
        }
    }

    record SimulatedMergeOperation(
            long targetId,
            List<SimulatedSource> sources,
            long readCost,
            long writeCost) {

        SimulatedMergeOperation {
            sources = List.copyOf(sources);
        }
    }

    record DeleteDistribution(
            List<SimulatedBarrel> updatedBarrels,
            long targetDeletedCount,
            long deletedCount,
            int liveBarrelCount,
            long minimumDeleteRatioBasisPoints,
            long maximumDeleteRatioBasisPoints,
            long averageDeleteRatioBasisPoints) {

        DeleteDistribution {
            updatedBarrels = List.copyOf(updatedBarrels);
        }
    }

    private record WeightedDeleteCandidate(
            SimulatedBarrel barrel,
            long weight,
            long randomKey) {
    }

    private record RoundInput(
            List<SimulatedSource> sources,
            DeleteDistribution deleteDistribution,
            long deletedCount,
            long ghostAddedCount,
            long nextBarrelId) {

        private RoundInput {
            sources = List.copyOf(sources);
        }
    }

    private record AppliedPlan(
            ArrayList<SimulatedBarrel> activeBarrels,
            List<SimulatedMergeOperation> mergeOperations,
            long readCost,
            long writeCost,
            long nextBarrelId) {

        private AppliedPlan {
            mergeOperations = List.copyOf(mergeOperations);
        }
    }

    record BarrelTotals(
            int barrelCount,
            long liveDocTotal,
            long maxDocTotal,
            long deletedDocTotal) {
    }

    record IterationReport(
            int iteration,
            DeleteDistribution deleteDistribution,
            long deletedCount,
            long addedGhostCount,
            PlannerResult plannerResult,
            List<SimulatedMergeOperation> mergeOperations,
            long readCost,
            long writeCost,
            long totalCost,
            long searchesAfterUpdate,
            long searchReadCostPerSearch,
            long roundSearchReadCost,
            long cumulativeSearchReadCost,
            long roundTotalCostIncludingSearch,
            long cumulativeReadCost,
            long cumulativeWriteCost,
            long cumulativeTotalCost,
            long cumulativeTotalCostIncludingSearch,
            long amortizedTotalCostIncludingSearchPerUpdatedDocument,
            long cumulativeDeletedCount,
            BarrelTotals totals) {

        IterationReport {
            plannerResult = Objects.requireNonNull(plannerResult, "plannerResult");
            mergeOperations = List.copyOf(mergeOperations);
            totals = Objects.requireNonNull(totals, "totals");
            if (searchesAfterUpdate < 0L || searchReadCostPerSearch < 0L || roundSearchReadCost < 0L
                    || cumulativeSearchReadCost < 0L || roundTotalCostIncludingSearch < 0L
                    || cumulativeTotalCostIncludingSearch < 0L
                    || amortizedTotalCostIncludingSearchPerUpdatedDocument < 0L) {
                throw new IllegalArgumentException("Search cost fields must be non-negative.");
            }
        }
    }

    record PlannerSimulationReport(
            PlannerKind plannerKind,
            String policyId,
            List<IterationReport> iterations,
            BarrelTotals finalTotals,
            long cumulativeReadCost,
            long cumulativeWriteCost,
            long cumulativeTotalCost,
            long cumulativeSearchReadCost,
            long cumulativeTotalCostIncludingSearch,
            long amortizedTotalCostIncludingSearchPerUpdatedDocument,
            long cumulativeDeletedCount) {

        PlannerSimulationReport {
            plannerKind = Objects.requireNonNull(plannerKind, "plannerKind");
            policyId = Objects.requireNonNull(policyId, "policyId");
            iterations = List.copyOf(iterations);
            finalTotals = Objects.requireNonNull(finalTotals, "finalTotals");
            if (cumulativeSearchReadCost < 0L || cumulativeTotalCostIncludingSearch < 0L
                    || amortizedTotalCostIncludingSearchPerUpdatedDocument < 0L) {
                throw new IllegalArgumentException("Cumulative search cost fields must be non-negative.");
            }
        }
    }

    record SimulationReport(
            SimulationOptions options,
            List<PlannerSimulationReport> plannerReports) {

        SimulationReport {
            options = Objects.requireNonNull(options, "options");
            plannerReports = List.copyOf(plannerReports);
        }
    }
}

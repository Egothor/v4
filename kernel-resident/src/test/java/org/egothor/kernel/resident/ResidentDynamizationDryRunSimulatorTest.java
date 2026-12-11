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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

final class ResidentDynamizationDryRunSimulatorTest {

    @Test
    void cliRejectsInvalidArguments() {
        assertEquals(2, runStatus("--planner", "unknown", "--iterations", "1", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "0",
                "--seed", "1", "--initial-documents", "10"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "abc", "--initial-documents", "10"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "1", "--initial-power", "41"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10", "--k", "1"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1",
                "--update-percent", "99999999999999999999999999999999999999999999999999",
                "--seed", "1", "--initial-documents", "10"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10", "--searches-after-update", "-1"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10", "--searches-after-update", "1000000001"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10", "--searches-after-update"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10", "--searches-after-update", "abc"));
    }

    @Test
    void iterationBoundsAreIndependentFromPercentBounds() {
        assertEquals(0, runStatus("--planner", "kmerge", "--iterations", "101", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "0", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "-1", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1000001", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10"));
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "101", "--update-percent", "100.01",
                "--seed", "1", "--initial-documents", "10"));
    }

    @Test
    void searchesAfterUpdateDefaultsToZeroAndAcceptsExplicitBounds() {
        final ResidentDynamizationDryRunSimulator.SimulationOptions defaults =
                ResidentDynamizationDryRunSimulator.SimulationOptions.parse(new String[] {
                        "--planner", "kmerge",
                        "--iterations", "1",
                        "--update-percent", "10",
                        "--seed", "1",
                        "--initial-documents", "10"
                });
        final ResidentDynamizationDryRunSimulator.SimulationOptions explicitZero =
                ResidentDynamizationDryRunSimulator.SimulationOptions.parse(new String[] {
                        "--planner", "kmerge",
                        "--iterations", "1",
                        "--update-percent", "10",
                        "--seed", "1",
                        "--initial-documents", "10",
                        "--searches-after-update", "0"
                });

        assertEquals(0L, defaults.searchesAfterUpdate());
        assertEquals(0L, explicitZero.searchesAfterUpdate());
        assertEquals(0, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "100",
                "--seed", "1", "--initial-documents", "1", "--searches-after-update",
                Long.toString(ResidentDynamizationDryRunSimulator.MAX_SEARCHES_AFTER_UPDATE)));
        assertEquals(0, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10", "--searches-after-update", "5"));
    }

    @Test
    void nonVerboseTextSummarizesLongRunsAndVerbosePrintsAllIterations() {
        final String summarized = runText("--planner", "kmerge", "--iterations", "101", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10");
        final String verbose = runText("--planner", "kmerge", "--iterations", "101", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10", "--verbose");

        assertTrue(summarized.contains("detailedIterations: first 100 of 101 shown"));
        assertFalse(summarized.contains("iteration 101:"));
        assertTrue(verbose.contains("iteration 101:"));
    }

    @Test
    void nonVerboseTextWithSearchCostStillSummarizesLongRuns() {
        final String summarized = runText("--planner", "kmerge", "--iterations", "101", "--update-percent", "10",
                "--seed", "1", "--initial-documents", "10", "--searches-after-update", "2");

        assertTrue(summarized.contains("detailedIterations: first 100 of 101 shown"));
        assertTrue(summarized.contains("searchCost: searchesAfterUpdate=2"));
        assertFalse(summarized.contains("iteration 101:"));
    }

    @Test
    void sameSeedProducesIdenticalOutputAndDifferentSeedChangesDistribution() {
        final String first = runText("--planner", "galambos1998", "--iterations", "3", "--update-percent", "25",
                "--seed", "77", "--initial-documents", "100");
        final String second = runText("--planner", "galambos1998", "--iterations", "3", "--update-percent", "25",
                "--seed", "77", "--initial-documents", "100");
        final String third = runText("--planner", "galambos1998", "--iterations", "3", "--update-percent", "25",
                "--seed", "78", "--initial-documents", "100");

        assertEquals(first, second);
        assertNotEquals(first, third);
    }

    @Test
    void deleteDistributionIsUnevenBoundedAndExact() {
        final List<ResidentDynamizationDryRunSimulator.SimulatedBarrel> barrels = List.of(
                new ResidentDynamizationDryRunSimulator.SimulatedBarrel(1L, 0L, 100L, 100L, false),
                new ResidentDynamizationDryRunSimulator.SimulatedBarrel(2L, 0L, 100L, 100L, false),
                new ResidentDynamizationDryRunSimulator.SimulatedBarrel(3L, 0L, 100L, 100L, false));

        final ResidentDynamizationDryRunSimulator.DeleteDistribution distribution =
                ResidentDynamizationDryRunSimulator.distributeDeletes(barrels, 1_000, 99L, 1);

        assertEquals(30L, distribution.targetDeletedCount());
        assertEquals(30L, distribution.deletedCount());
        assertTrue(distribution.maximumDeleteRatioBasisPoints() > distribution.minimumDeleteRatioBasisPoints());
        for (final ResidentDynamizationDryRunSimulator.SimulatedBarrel barrel : distribution.updatedBarrels()) {
            assertTrue(barrel.liveDocCount() >= 0L);
            assertTrue(barrel.liveDocCount() <= barrel.maxDoc());
        }
    }

    @Test
    void sameSeedUsesSameInitialDeleteDistributionForPlannerComparison() {
        final List<ResidentDynamizationDryRunSimulator.SimulatedBarrel> barrels = List.of(
                new ResidentDynamizationDryRunSimulator.SimulatedBarrel(1L, 0L, 100L, 100L, false),
                new ResidentDynamizationDryRunSimulator.SimulatedBarrel(2L, 0L, 100L, 100L, false),
                new ResidentDynamizationDryRunSimulator.SimulatedBarrel(3L, 0L, 100L, 100L, false));

        final ResidentDynamizationDryRunSimulator.DeleteDistribution first =
                ResidentDynamizationDryRunSimulator.distributeDeletes(barrels, 1_000, 99L, 1);
        final ResidentDynamizationDryRunSimulator.DeleteDistribution second =
                ResidentDynamizationDryRunSimulator.distributeDeletes(barrels, 1_000, 99L, 1);

        assertEquals(first.updatedBarrels(), second.updatedBarrels());
        assertEquals(first.deletedCount(), second.deletedCount());
    }

    @Test
    void galambosCostAccountingUsesInputMaxDocAndLiveDocCount() {
        final String text = runText("--planner", "galambos1998", "--iterations", "1", "--update-percent", "90",
                "--seed", "7", "--initial-documents", "100");

        assertTrue(text.contains("mergeGroups: 1"));
        assertTrue(text.contains("costReadWriteTotal: 100/10/110"));
        assertTrue(text.contains("cumulativeReadWriteTotal: 100/10/110"));
    }

    @Test
    void searchCostUsesPostUpdatePhysicalMaxDocAndAccumulates() {
        final String text = runText("--planner", "kmerge", "--iterations", "2", "--update-percent", "10",
                "--seed", "11", "--initial-documents", "64", "--searches-after-update", "3");

        assertTrue(text.contains("searchCost: searchesAfterUpdate=3 perSearchRead=70 "
                + "roundRead=210 cumulativeRead=210"));
        assertTrue(text.contains("totalIncludingSearch: round=210 cumulative=210 "
                + "amortizedPerUpdatedDocument=35"));
        assertTrue(text.contains("searchCost: searchesAfterUpdate=3 perSearchRead=76 "
                + "roundRead=228 cumulativeRead=438"));
        assertTrue(text.contains("totalIncludingSearch: round=228 cumulative=438 "
                + "amortizedPerUpdatedDocument=36"));
        assertTrue(text.contains("cumulativeIncludingSearch: searchRead=438 total=438 "
                + "amortizedPerUpdatedDocument=36"));
    }

    @Test
    void plannerAllModeRunsKMergeAndGalambos1998() {
        final String text = runText("--planner", "all", "--iterations", "1", "--update-percent", "10",
                "--seed", "5", "--initial-documents", "64", "--k", "2");

        assertTrue(text.contains("planner: kmerge"));
        assertTrue(text.contains("planner: galambos1998"));
        assertTrue(text.contains("policy: resident-k-merge-v2"));
        assertTrue(text.contains("policy: resident-galambos1998-v1"));
    }

    @Test
    void plannerAllComputesSearchCostFromEachPlannerPostUpdateState() {
        final String csv = runText("--planner", "all", "--iterations", "2", "--update-percent", "50",
                "--seed", "5", "--initial-documents", "64", "--k", "2",
                "--searches-after-update", "2", "--format", "csv");

        assertTrue(csv.contains("DRY-RUN PLANNER ANALYSIS ONLY - not production benchmark evidence,"
                + "kmerge,5,2,5000,32,32,0,2,1,0,0,0,0,0,0,0,3,64,128,64,"
                + "2,128,256,448,256,448,7"));
        assertTrue(csv.contains("DRY-RUN PLANNER ANALYSIS ONLY - not production benchmark evidence,"
                + "galambos1998,5,2,5000,32,32,1,1,1,0,64,2,66,64,2,66,3,64,66,2,"
                + "2,66,132,324,198,390,6"));
    }

    @Test
    void csvOutputIsDeterministicAndCompact() {
        final String csv = runText("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "11", "--initial-documents", "64", "--format", "csv");

        assertTrue(csv.startsWith("notice,planner,seed,iteration"));
        assertTrue(csv.contains("searchesAfterUpdate,searchReadCostPerSearch,roundSearchReadCost,"
                + "cumulativeSearchReadCost,roundTotalCostIncludingSearch,"
                + "cumulativeTotalCostIncludingSearch,amortizedTotalCostIncludingSearchPerUpdatedDocument"));
        assertTrue(csv.contains("DRY-RUN PLANNER ANALYSIS ONLY - not production benchmark evidence,kmerge,11,1"));
    }

    @Test
    void defaultTextOutputDoesNotEmitSearchCostLines() {
        final String text = runText("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "11", "--initial-documents", "64");

        assertTrue(text.contains("searchesAfterUpdate: 0"));
        assertFalse(text.contains("searchCost:"));
        assertFalse(text.contains("cumulativeIncludingSearch:"));
    }

    @Test
    void initialPowerThirtyTwoRunsWithoutDocumentMaterialization() {
        final String text = runText("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "123", "--initial-power", "32");

        assertTrue(text.contains("initialDocuments: 4294967296"));
        assertTrue(text.contains("deleted: 429496730"));
        assertTrue(text.contains("not production benchmark evidence"));
        assertFalse(text.contains("B9 qualification"));
    }

    @Test
    void searchCostOverflowIsRejectedWithoutWrapping() {
        assertEquals(2, runStatus("--planner", "kmerge", "--iterations", "1", "--update-percent", "10",
                "--seed", "123", "--initial-power", "40", "--searches-after-update",
                Long.toString(ResidentDynamizationDryRunSimulator.MAX_SEARCHES_AFTER_UPDATE)));
    }

    @Test
    void smallKMergeAdapterMatchesImplementedPlannerGroupShape() {
        final ResidentTransactionPlannerResult implemented = new ResidentKMergeTransactionPlanner(
                ResidentKMergeTransactionPolicy.of(2)).plan(
                        1L,
                        List.<ResidentTransactionSourceView>of(
                                ResidentActiveBarrelView.create(1L, 0L, 2, 2),
                                ResidentActiveBarrelWithPendingDeletesView.create(
                                2L,
                                0L,
                                2,
                                new ResidentPendingDeleteOverlay(2, 1)),
                                ResidentActiveBarrelView.create(3L, 0L, 2, 2)),
                        List.of(),
                        ResidentTransactionMergePolicy.defaults());
        final ResidentDynamizationDryRunSimulator.PlannerResult simulated =
                ResidentDynamizationDryRunSimulator.planForTesting(
                        "kmerge",
                        2,
                        List.of(
                                activeSource(1L, 2L, 2L),
                                activeSource(2L, 2L, 1L),
                                activeSource(3L, 2L, 2L)));

        assertEquals(implemented.plan().mergeGroups().size(), simulated.mergeGroups().size());
        assertTransactionSourceIds(implemented.plan().mergeGroups().get(0).sourceViews(), 1L, 3L);
        assertSimulatedSourceIds(simulated.mergeGroups().get(0).sources(), 1L, 3L);
        assertEquals(
                implemented.plan().retainedLiveDocsOnlyActiveViews().size(),
                simulated.retainedActiveSources().size());
        assertPendingSourceIds(implemented.plan().retainedLiveDocsOnlyActiveViews(), 2L);
        assertSimulatedSourceIds(simulated.retainedActiveSources(), 2L);
        assertEquals("resident-k-merge-v2", simulated.policyId());
    }

    @Test
    void smallGalambosAdapterMatchesImplementedPlannerGroupShape() {
        final ResidentTransactionPlannerResult implemented = new ResidentGalambos1998TransactionPlanner(
                ResidentGalambos1998TransactionPolicy.defaults()).plan(
                        1L,
                        List.of(
                                ResidentActiveBarrelView.create(1L, 0L, 1, 1),
                                ResidentActiveBarrelView.create(2L, 0L, 1, 1),
                                ResidentActiveBarrelView.create(3L, 0L, 1, 1),
                                ResidentActiveBarrelView.create(4L, 0L, 1, 1)),
                        List.of(),
                        ResidentTransactionMergePolicy.defaults());
        final ResidentDynamizationDryRunSimulator.PlannerResult simulated =
                ResidentDynamizationDryRunSimulator.planForTesting(
                        "galambos1998",
                        2,
                        List.of(
                                activeSource(1L, 1L, 1L),
                                activeSource(2L, 1L, 1L),
                                activeSource(3L, 1L, 1L),
                                activeSource(4L, 1L, 1L)));

        assertEquals(implemented.plan().mergeGroups().size(), simulated.mergeGroups().size());
        assertTransactionSourceIds(implemented.plan().mergeGroups().get(0).sourceViews(), 1L, 4L);
        assertSimulatedSourceIds(simulated.mergeGroups().get(0).sources(), 1L, 4L);
        assertEquals(implemented.plan().retainedUnchangedActiveViews().size(), simulated.retainedActiveSources().size());
        assertActiveSourceIds(implemented.plan().retainedUnchangedActiveViews(), 2L, 3L);
        assertSimulatedSourceIds(simulated.retainedActiveSources(), 2L, 3L);
        assertEquals("resident-galambos1998-v1", simulated.policyId());
    }

    private static ResidentDynamizationDryRunSimulator.SimulatedSource activeSource(
            final long id,
            final long maxDoc,
            final long liveDocCount) {
        final ResidentDynamizationDryRunSimulator.SimulatedSourceKind kind = liveDocCount < maxDoc
                ? ResidentDynamizationDryRunSimulator.SimulatedSourceKind.ACTIVE_WITH_PENDING_DELETES
                : ResidentDynamizationDryRunSimulator.SimulatedSourceKind.ACTIVE;
        return new ResidentDynamizationDryRunSimulator.SimulatedSource(
                id,
                0L,
                maxDoc,
                liveDocCount,
                kind,
                0);
    }

    private static void assertTransactionSourceIds(
            final List<ResidentTransactionSourceView> sources,
            final long... expectedIds) {
        assertEquals(expectedIds.length, sources.size());
        for (int index = 0; index < expectedIds.length; index++) {
            assertEquals(expectedIds[index], sources.get(index).sourceId().id());
        }
    }

    private static void assertSimulatedSourceIds(
            final List<ResidentDynamizationDryRunSimulator.SimulatedSource> sources,
            final long... expectedIds) {
        assertEquals(expectedIds.length, sources.size());
        for (int index = 0; index < expectedIds.length; index++) {
            assertEquals(expectedIds[index], sources.get(index).id());
        }
    }

    private static void assertActiveSourceIds(
            final List<ResidentActiveBarrelView> sources,
            final long... expectedIds) {
        assertEquals(expectedIds.length, sources.size());
        for (int index = 0; index < expectedIds.length; index++) {
            assertEquals(expectedIds[index], sources.get(index).sourceId().id());
        }
    }

    private static void assertPendingSourceIds(
            final List<ResidentActiveBarrelWithPendingDeletesView> sources,
            final long... expectedIds) {
        assertEquals(expectedIds.length, sources.size());
        for (int index = 0; index < expectedIds.length; index++) {
            assertEquals(expectedIds[index], sources.get(index).sourceId().id());
        }
    }

    private static int runStatus(final String... args) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final ByteArrayOutputStream err = new ByteArrayOutputStream();
        return ResidentDynamizationDryRunSimulator.run(
                args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    private static String runText(final String... args) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final ByteArrayOutputStream err = new ByteArrayOutputStream();
        final int status = ResidentDynamizationDryRunSimulator.run(
                args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(0, status, err.toString(StandardCharsets.UTF_8));
        return out.toString(StandardCharsets.UTF_8);
    }
}

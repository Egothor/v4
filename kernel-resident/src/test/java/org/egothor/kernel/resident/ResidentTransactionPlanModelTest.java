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
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DeleteByQuery;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.junit.jupiter.api.Test;

final class ResidentTransactionPlanModelTest {

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerProfileDescriptor ANALYZER = analyzerDescriptor();

    @Test
    void plannerEventContractClassifiesMutationAndMaintenanceEvents() {
        assertEquals(
                ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT,
                ResidentPlannerEventContract.classify(ResidentPlannerEventOperation.APPLY_MUTATIONS_ADD_ONLY));
        assertEquals(
                ResidentPlannerEventType.PRE_PUBLICATION_MUTATION_EVENT,
                ResidentPlannerEventContract.classify(ResidentPlannerEventOperation.DELETE_BY_DOCUMENT_KEY));
        assertEquals(
                ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT,
                ResidentPlannerEventContract.classify(ResidentPlannerEventOperation.APPLY_MUTATIONS_MIXED_ORDERED));
        assertEquals(
                ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT,
                ResidentPlannerEventContract.classify(ResidentPlannerEventOperation.VOLATILE_DELETE_MUTATION));
        assertEquals(
                ResidentPlannerEventType.SNAPSHOT_SAFE_ORDINARY_REORGANIZATION_EVENT,
                ResidentPlannerEventContract.classify(ResidentPlannerEventOperation.ORDINARY_REORGANIZATION));
        assertEquals(
                ResidentPlannerEventType.TEST_ONLY_OR_INTERNAL_SEAM,
                ResidentPlannerEventContract.classify(ResidentPlannerEventOperation.TRANSACTION_PLANNER_CONFIGURATION));
        assertEquals(
                ResidentPlannerEventType.NOT_A_DYNAMIZATION_EVENT,
                ResidentPlannerEventContract.classify(ResidentPlannerEventOperation.CLEANUP));
        assertEquals(
                ResidentPlannerEventType.NOT_A_DYNAMIZATION_EVENT,
                ResidentPlannerEventContract.classify(ResidentPlannerEventOperation.LAZY_SIDECAR_MATERIALIZATION));
        ResidentPlannerEventContract.validateNotDynamizationEvent(ResidentPlannerEventOperation.CLEANUP);
        ResidentPlannerEventContract.validateNotDynamizationEvent(
                ResidentPlannerEventOperation.LAZY_SIDECAR_MATERIALIZATION);
        assertThrows(IllegalArgumentException.class, () -> ResidentPlannerEventContract.validateNotDynamizationEvent(
                ResidentPlannerEventOperation.ORDINARY_REORGANIZATION));
    }

    @Test
    void plannerEventContractClassifiesApplyMutationsShapes() {
        assertEquals(
                ResidentPlannerEventOperation.NO_EFFECT_MUTATION_BATCH,
                ResidentPlannerEventContract.classifyPersistentApplyMutations(List.of()));
        assertEquals(
                ResidentPlannerEventOperation.APPLY_MUTATIONS_ADD_ONLY,
                ResidentPlannerEventContract.classifyPersistentApplyMutations(List.of(
                        new AddDocument(document("doc-0", "alpha")))));
        assertEquals(
                ResidentPlannerEventOperation.APPLY_MUTATIONS_DELETE_ONLY,
                ResidentPlannerEventContract.classifyPersistentApplyMutations(List.of(
                        new DeleteByQuery(exact("alpha")))));
        assertEquals(
                ResidentPlannerEventOperation.APPLY_MUTATIONS_MIXED_ORDERED,
                ResidentPlannerEventContract.classifyPersistentApplyMutations(List.of(
                        new DeleteByQuery(exact("alpha")),
                        new AddDocument(document("doc-1", "beta")))));
    }

    @Test
    void activeSourceStatisticsWithoutPendingDeletesAreEffectiveBaseStatistics() {
        final ResidentActiveBarrelView view = active(3L, 0L, 10, 7);

        assertEquals(ResidentTransactionSourceKind.ACTIVE_BARREL, view.sourceKind());
        assertEquals(ResidentTransactionSourcePhase.BASE_SNAPSHOT, view.phase());
        assertEquals(10, view.statistics().physicalDocumentCount());
        assertEquals(7, view.statistics().baseLiveDocumentCount());
        assertEquals(0, view.statistics().pendingDeletedLiveDocumentCount());
        assertEquals(7, view.statistics().effectiveLiveDocumentCount());
        assertEquals(3, view.statistics().effectiveDeletedDocumentCount());
        assertEquals(3_000, view.statistics().effectiveDeletedRatioBasisPoints());
        assertEquals(0, view.statistics().ghostCandidateDocumentCount());
    }

    @Test
    void activeSourceStatisticsWithPendingDeletesApplyOverlayToBaseLiveDocs() {
        final ResidentPendingDeleteOverlay overlay = new ResidentPendingDeleteOverlay(7, 2);
        final ResidentActiveBarrelWithPendingDeletesView view = activeWithPending(3L, 0L, 10, overlay);

        assertEquals(ResidentTransactionSourceKind.ACTIVE_BARREL_WITH_PENDING_DELETES, view.sourceKind());
        assertEquals(ResidentTransactionSourcePhase.BASE_SNAPSHOT_DELETE_OVERLAY, view.phase());
        assertEquals(10, view.statistics().physicalDocumentCount());
        assertEquals(7, view.statistics().baseLiveDocumentCount());
        assertEquals(2, view.statistics().pendingDeletedLiveDocumentCount());
        assertEquals(5, view.statistics().effectiveLiveDocumentCount());
        assertEquals(5, view.statistics().effectiveDeletedDocumentCount());
        assertEquals(5_000, view.statistics().effectiveDeletedRatioBasisPoints());
    }

    @Test
    void zeroDeletesUseActiveSourceViewAndFullPendingDeleteOverlayCanReachZeroLiveDocs() {
        final ResidentActiveBarrelView unchanged = active(4L, 0L, 8, 8);
        final ResidentPendingDeleteOverlay fullOverlay = new ResidentPendingDeleteOverlay(8, 8);
        final ResidentActiveBarrelWithPendingDeletesView fullyDeleted =
                activeWithPending(5L, 0L, 8, fullOverlay);

        assertEquals(8, unchanged.statistics().effectiveLiveDocumentCount());
        assertEquals(0, unchanged.statistics().effectiveDeletedDocumentCount());
        assertEquals(0, fullyDeleted.statistics().effectiveLiveDocumentCount());
        assertEquals(8, fullyDeleted.statistics().effectiveDeletedDocumentCount());
        assertEquals(10_000, fullyDeleted.statistics().effectiveDeletedRatioBasisPoints());
    }

    @Test
    void invalidPendingDeletedCountGreaterThanBaseLiveCountIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentPendingDeleteOverlay(3, 4));
        assertThrows(IllegalArgumentException.class, () -> activeWithPending(
                6L,
                0L,
                3,
                new ResidentPendingDeleteOverlay(4, 1)));
    }

    @Test
    void ghostSourceIsPostDeleteAlwaysLiveAddEvidence() {
        final ResidentGhostBarrelView ghost = compatibleGhost(10L, 6);

        assertEquals(ResidentTransactionSourceKind.GHOST_BARREL, ghost.sourceKind());
        assertEquals(ResidentTransactionSourcePhase.POST_DELETE_GHOST_ADD, ghost.phase());
        assertEquals(6, ghost.statistics().physicalDocumentCount());
        assertEquals(0, ghost.statistics().baseLiveDocumentCount());
        assertEquals(0, ghost.statistics().pendingDeletedLiveDocumentCount());
        assertEquals(6, ghost.statistics().effectiveLiveDocumentCount());
        assertEquals(0, ghost.statistics().effectiveDeletedDocumentCount());
        assertEquals(6, ghost.statistics().ghostCandidateDocumentCount());
        assertTrue(ghost.mergeableOrAdoptable());
    }

    @Test
    void pendingDeleteOverlayCannotTargetGhostView() {
        final ResidentTransactionSourceId ghostId = ResidentTransactionSourceId.ghostCandidate(11L);
        final ResidentPendingDeleteOverlay overlay = new ResidentPendingDeleteOverlay(3, 1);
        final ResidentTransactionSourceStatistics statistics =
                ResidentTransactionSourceStatistics.activeBarrelWithPendingDeletes(3, overlay);

        assertThrows(IllegalArgumentException.class, () -> new ResidentActiveBarrelWithPendingDeletesView(
                ghostId,
                statistics,
                overlay,
                0));
    }

    @Test
    void phaseOrderingDoesNotExposeDeleteAfterGhostInterleaving() {
        final ResidentActiveBarrelWithPendingDeletesView deleted = activeWithPending(
                1L,
                0L,
                4,
                new ResidentPendingDeleteOverlay(4, 1));
        final ResidentGhostBarrelView ghost = compatibleGhost(2L, 1);

        assertEquals(ResidentTransactionSourcePhase.BASE_SNAPSHOT_DELETE_OVERLAY, deleted.phase());
        assertEquals(ResidentTransactionSourcePhase.POST_DELETE_GHOST_ADD, ghost.phase());
        assertFalse(ghost.statistics().pendingDeletedLiveDocumentCount() > 0);
    }

    @Test
    void mergeGroupAcceptsActiveAndGhostSourcesAndSortsDeterministically() {
        final ResidentGhostBarrelView ghost = compatibleGhost(2L, 1);
        final ResidentActiveBarrelView active = active(1L, 0L, 4, 4);
        final ResidentTransactionMergeGroup group = new ResidentTransactionMergeGroup(0L, List.of(ghost, active));

        assertEquals(2, group.sourceViews().size());
        assertEquals(active.sourceId(), group.sourceViews().get(0).sourceId());
        assertEquals(ghost.sourceId(), group.sourceViews().get(1).sourceId());
        assertTrue(group.targetTerminal());
        assertEquals(1, group.terminalTargetCount());
    }

    @Test
    void mergeGroupAcceptsPendingDeleteActiveSourceAndGhostSource() {
        final ResidentActiveBarrelWithPendingDeletesView active = activeWithPending(
                1L,
                0L,
                5,
                new ResidentPendingDeleteOverlay(5, 2));
        final ResidentGhostBarrelView ghost = compatibleGhost(2L, 3);
        final ResidentTransactionMergeGroup group = new ResidentTransactionMergeGroup(0L, List.of(active, ghost));

        assertEquals(2, group.sourceViews().size());
        assertEquals(ResidentTransactionSourceKind.ACTIVE_BARREL_WITH_PENDING_DELETES,
                group.sourceViews().get(0).sourceKind());
        assertEquals(ResidentTransactionSourceKind.GHOST_BARREL, group.sourceViews().get(1).sourceKind());
    }

    @Test
    void multipleIndependentMergeGroupsAreValidAndDeterministicallyOrdered() {
        final ResidentTransactionMergeGroup second = new ResidentTransactionMergeGroup(
                2L,
                List.of(active(2L, 0L, 2, 2), compatibleGhost(20L, 1)));
        final ResidentTransactionMergeGroup first = new ResidentTransactionMergeGroup(
                1L,
                List.of(active(1L, 0L, 2, 2), compatibleGhost(10L, 1)));
        final ResidentTransactionPlan plan = ResidentTransactionPlan.create(
                7L,
                List.of(second, first),
                List.of(),
                List.of(),
                List.of(),
                List.of());

        assertEquals(1L, plan.mergeGroups().get(0).groupId());
        assertEquals(2L, plan.mergeGroups().get(1).groupId());
        assertEquals(2, plan.diagnostics().mergeGroupCount());
    }

    @Test
    void mergeGroupRejectsDuplicateEmptyAndUnvalidatedGhostSources() {
        final ResidentActiveBarrelView active = active(1L, 0L, 3, 3);
        final ResidentGhostBarrelView unvalidated = ResidentGhostBarrelView.create(
                9L,
                1,
                ResidentTransactionGhostValidationStatus.REQUIRES_TANKER_BARREL_VALIDATION);

        assertThrows(IllegalArgumentException.class, () -> new ResidentTransactionMergeGroup(0L, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ResidentTransactionMergeGroup(
                0L,
                List.of(active, active)));
        assertThrows(IllegalArgumentException.class, () -> new ResidentTransactionMergeGroup(
                0L,
                List.of(active, unvalidated)));
    }

    @Test
    void planSupportsRetainedAdoptedDiscardedAndConsumedDispositions() {
        final ResidentTransactionMergeGroup group = new ResidentTransactionMergeGroup(
                0L,
                List.of(activeWithPending(1L, 0L, 5, new ResidentPendingDeleteOverlay(5, 2))));
        final ResidentActiveBarrelView retained = active(2L, 0L, 4, 4);
        final ResidentActiveBarrelWithPendingDeletesView liveDocsOnly =
                activeWithPending(3L, 0L, 6, new ResidentPendingDeleteOverlay(6, 1));
        final ResidentGhostBarrelView adopted = compatibleGhost(10L, 3);
        final ResidentGhostBarrelView discarded = ResidentGhostBarrelView.create(
                11L,
                2,
                ResidentTransactionGhostValidationStatus.INCOMPATIBLE);

        final ResidentTransactionPlan plan = ResidentTransactionPlan.create(
                9L,
                List.of(group),
                List.of(retained),
                List.of(liveDocsOnly),
                List.of(adopted),
                List.of(discarded));

        assertEquals(1, plan.mergeGroups().size());
        assertEquals(1, plan.retainedUnchangedActiveViews().size());
        assertEquals(1, plan.retainedLiveDocsOnlyActiveViews().size());
        assertEquals(1, plan.adoptedGhostViews().size());
        assertEquals(1, plan.discardedGhostViews().size());
        assertEquals(5, plan.diagnostics().sourceViewCount());
        assertEquals(2, plan.diagnostics().ghostCandidateCount());
        assertEquals(1, plan.diagnostics().consumedActiveSourceCount());
        assertEquals(3L, plan.diagnostics().effectiveDeletedDocumentCount());
        assertEquals(3L, plan.diagnostics().effectiveAddedDocumentCount());
    }

    @Test
    void planRejectsActiveWithPendingDeletesRetainedUnchangedByIdentity() {
        final ResidentActiveBarrelView unchanged = active(1L, 0L, 5, 5);
        final ResidentActiveBarrelWithPendingDeletesView pending = activeWithPending(
                1L,
                0L,
                5,
                new ResidentPendingDeleteOverlay(5, 1));

        assertThrows(IllegalArgumentException.class, () -> ResidentTransactionPlan.create(
                1L,
                List.of(),
                List.of(unchanged),
                List.of(pending),
                List.of(),
                List.of()));
    }

    @Test
    void planRejectsSameSourceAcrossFinalDispositions() {
        final ResidentActiveBarrelView retained = active(1L, 0L, 5, 5);
        final ResidentTransactionMergeGroup group = new ResidentTransactionMergeGroup(0L, List.of(retained));
        final ResidentGhostBarrelView ghost = compatibleGhost(2L, 1);

        assertThrows(IllegalArgumentException.class, () -> ResidentTransactionPlan.create(
                1L,
                List.of(group),
                List.of(retained),
                List.of(),
                List.of(),
                List.of()));
        assertThrows(IllegalArgumentException.class, () -> ResidentTransactionPlan.create(
                1L,
                List.of(),
                List.of(),
                List.of(),
                List.of(ghost),
                List.of(ghost)));
    }

    @Test
    void planRejectsAdoptedGhostWithoutCompatibilityValidation() {
        final ResidentGhostBarrelView ghost = ResidentGhostBarrelView.create(
                1L,
                1,
                ResidentTransactionGhostValidationStatus.REQUIRES_TANKER_BARREL_VALIDATION);

        assertThrows(IllegalArgumentException.class, () -> ResidentTransactionPlan.create(
                1L,
                List.of(),
                List.of(),
                List.of(),
                List.of(ghost),
                List.of()));
    }

    @Test
    void planOrderingIsDeterministicForRetainedAndGhostDispositions() {
        final ResidentTransactionPlan plan = ResidentTransactionPlan.create(
                1L,
                List.of(),
                List.of(active(4L, 0L, 1, 1), active(2L, 0L, 1, 1)),
                List.of(),
                List.of(compatibleGhost(9L, 1), compatibleGhost(7L, 1)),
                List.of(ResidentGhostBarrelView.create(
                        8L,
                        1,
                        ResidentTransactionGhostValidationStatus.INCOMPATIBLE)));

        assertEquals(2L, plan.retainedUnchangedActiveViews().get(0).sourceId().id());
        assertEquals(4L, plan.retainedUnchangedActiveViews().get(1).sourceId().id());
        assertEquals(7L, plan.adoptedGhostViews().get(0).sourceId().id());
        assertEquals(9L, plan.adoptedGhostViews().get(1).sourceId().id());
    }

    @Test
    void mergePolicyValidatesThresholdAndUsesStrictEffectiveLiveRatioBoundary() {
        final ResidentTransactionMergePolicy policy = new ResidentTransactionMergePolicy(4_000);

        assertFalse(policy.selects(active(1L, 0L, 10, 4).statistics()));
        assertTrue(policy.selects(active(2L, 0L, 10, 3).statistics()));
        assertThrows(IllegalArgumentException.class, () -> new ResidentTransactionMergePolicy(-1));
        assertThrows(IllegalArgumentException.class, () -> new ResidentTransactionMergePolicy(10_001));
    }

    @Test
    void singleMergeGroupPlannerSelectsPostDeleteEffectiveStatistics() {
        final ResidentActiveBarrelView aboveThreshold = active(1L, 0L, 10, 8);
        final ResidentActiveBarrelWithPendingDeletesView belowAfterDeletes = activeWithPending(
                2L,
                0L,
                10,
                new ResidentPendingDeleteOverlay(8, 5));
        final ResidentGhostBarrelView ghost = compatibleGhost(0L, 2);

        final ResidentTransactionPlannerResult result = ResidentSingleMergeGroupTransactionPlanner.plan(
                7L,
                List.of(aboveThreshold, belowAfterDeletes),
                List.of(ghost),
                new ResidentTransactionMergePolicy(4_000));

        assertTrue(result.hasMergeGroup());
        assertEquals(4_000, result.selectedMergeThresholdBasisPoints());
        assertEquals(2, result.selectedMergeSourceCount());
        assertEquals(0, result.selectedActiveSourceCount());
        assertEquals(1, result.selectedActiveWithPendingDeleteSourceCount());
        assertEquals(1, result.selectedGhostSourceCount());
        assertEquals(ResidentTransactionMergeSkippedReason.NONE, result.skippedReason());
        assertEquals(1, result.plan().mergeGroups().size());
        assertEquals(1, result.plan().retainedUnchangedActiveViews().size());
        assertEquals(0, result.plan().retainedLiveDocsOnlyActiveViews().size());
        assertEquals(0, result.plan().adoptedGhostViews().size());
    }

    @Test
    void singleMergeGroupPlannerAdoptsGhostsWhenNoActiveSourceFallsBelowThreshold() {
        final ResidentActiveBarrelView active = active(1L, 0L, 10, 10);
        final ResidentActiveBarrelWithPendingDeletesView retainedWithDeletes = activeWithPending(
                2L,
                0L,
                10,
                new ResidentPendingDeleteOverlay(10, 5));
        final ResidentGhostBarrelView ghost = compatibleGhost(0L, 3);

        final ResidentTransactionPlannerResult result = ResidentSingleMergeGroupTransactionPlanner.plan(
                7L,
                List.of(active, retainedWithDeletes),
                List.of(ghost),
                new ResidentTransactionMergePolicy(4_000));

        assertFalse(result.hasMergeGroup());
        assertEquals(ResidentTransactionMergeSkippedReason.NO_ACTIVE_SOURCE_BELOW_THRESHOLD, result.skippedReason());
        assertEquals(0, result.selectedMergeSourceCount());
        assertEquals(1, result.plan().retainedUnchangedActiveViews().size());
        assertEquals(1, result.plan().retainedLiveDocsOnlyActiveViews().size());
        assertEquals(1, result.plan().adoptedGhostViews().size());
    }

    @Test
    void kMergeStratumCalculationUsesCapacityPowersAndSmallestEligibleIndex() {
        assertEquals(-1, ResidentKMergeTransactionPlanner.stratumIndex(2, 0));
        assertEquals(0, ResidentKMergeTransactionPlanner.stratumIndex(2, 1));
        assertEquals(1, ResidentKMergeTransactionPlanner.stratumIndex(2, 2));
        assertEquals(2, ResidentKMergeTransactionPlanner.stratumIndex(2, 3));
        assertEquals(2, ResidentKMergeTransactionPlanner.stratumIndex(2, 4));
        assertEquals(3, ResidentKMergeTransactionPlanner.stratumIndex(2, 5));
        assertEquals(0, ResidentKMergeTransactionPlanner.stratumIndex(5, 1));
        assertEquals(1, ResidentKMergeTransactionPlanner.stratumIndex(5, 4));
        assertEquals(1, ResidentKMergeTransactionPlanner.stratumIndex(5, 5));
        assertEquals(2, ResidentKMergeTransactionPlanner.stratumIndex(5, 6));
        assertEquals(2, ResidentKMergeTransactionPlanner.stratumIndex(5, 25));
        assertEquals(3, ResidentKMergeTransactionPlanner.stratumIndex(5, 26));
        assertEquals(0, ResidentKMergeTransactionPlanner.stratumIndex(10, 1));
        assertEquals(1, ResidentKMergeTransactionPlanner.stratumIndex(10, 9));
        assertEquals(1, ResidentKMergeTransactionPlanner.stratumIndex(10, 10));
        assertEquals(2, ResidentKMergeTransactionPlanner.stratumIndex(10, 11));
        assertEquals(2, ResidentKMergeTransactionPlanner.stratumIndex(10, 100));
        assertEquals(3, ResidentKMergeTransactionPlanner.stratumIndex(10, 101));
        assertEquals(31, ResidentKMergeTransactionPlanner.stratumIndex(2, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> ResidentKMergeTransactionPlanner.stratumIndex(1, 1));
        assertThrows(IllegalArgumentException.class, () -> ResidentKMergeTransactionPolicy.of(1));
        assertThrows(IllegalArgumentException.class, () -> new ResidentKMergeTransactionPolicy(2, 1));
    }

    @Test
    void kMergePlannerFormsCapacityGroupsOnlyAboveKAndRetainsRemainders() {
        final ResidentKMergeTransactionPlanner planner =
                new ResidentKMergeTransactionPlanner(ResidentKMergeTransactionPolicy.of(2));
        final ResidentActiveBarrelView first = active(1L, 0L, 1, 1);
        final ResidentActiveBarrelView second = active(2L, 0L, 1, 1);
        final ResidentActiveBarrelView retained = active(3L, 0L, 1, 1);

        final ResidentTransactionPlannerResult result = planner.plan(
                7L,
                List.of(retained, second, first),
                List.of(),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(ResidentKMergeTransactionPlanner.POLICY_ID, result.plannerPolicyId());
        assertEquals(2, result.kMergeK());
        assertEquals(1, result.kMergeStratumCount());
        assertEquals(1, result.kMergeSelectedStratumCount());
        assertEquals(1, result.plan().mergeGroups().size());
        assertEquals(first.sourceId(), result.plan().mergeGroups().get(0).sourceViews().get(0).sourceId());
        assertEquals(second.sourceId(), result.plan().mergeGroups().get(0).sourceViews().get(1).sourceId());
        assertEquals(1, result.plan().retainedUnchangedActiveViews().size());
        assertEquals(retained.sourceId(), result.plan().retainedUnchangedActiveViews().get(0).sourceId());

        final ResidentTransactionPlannerResult exactK = planner.plan(
                7L,
                List.of(second, first),
                List.of(),
                ResidentTransactionMergePolicy.defaults());
        assertEquals(0, exactK.plan().mergeGroups().size());
        assertEquals(2, exactK.plan().retainedUnchangedActiveViews().size());
    }

    @Test
    void kMergePlannerSupportsKFiveAndKTenValidationProfiles() {
        final ResidentKMergeTransactionPlanner kFive =
                new ResidentKMergeTransactionPlanner(ResidentKMergeTransactionPolicy.of(5));
        final ResidentKMergeTransactionPlanner kTen =
                new ResidentKMergeTransactionPlanner(ResidentKMergeTransactionPolicy.of(10));

        assertEquals(1, kFive.plan(1L, activeRange(0L, 6, 3), List.of(), ResidentTransactionMergePolicy.defaults())
                .plan().mergeGroups().size());
        assertEquals(0, kFive.plan(1L, activeRange(0L, 5, 3), List.of(), ResidentTransactionMergePolicy.defaults())
                .plan().mergeGroups().size());
        assertEquals(1, kTen.plan(1L, activeRange(0L, 11, 9), List.of(), ResidentTransactionMergePolicy.defaults())
                .plan().mergeGroups().size());
        assertEquals(0, kTen.plan(1L, activeRange(0L, 10, 9), List.of(), ResidentTransactionMergePolicy.defaults())
                .plan().mergeGroups().size());
    }

    @Test
    void kMergePlannerFormsMultipleIndependentGroupsInOneStratum() {
        final ResidentKMergeTransactionPlanner planner =
                new ResidentKMergeTransactionPlanner(ResidentKMergeTransactionPolicy.of(2));

        final ResidentTransactionPlannerResult result = planner.plan(
                1L,
                activeRange(0L, 5, 1),
                List.of(),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(2, result.plan().mergeGroups().size());
        assertEquals(4, result.selectedMergeSourceCount());
        assertEquals(2, result.plan().diagnostics().mergeGroupCount());
        assertEquals(1, result.plan().retainedUnchangedActiveViews().size());
    }

    @Test
    void kMergePlannerUsesMaxDocCapacityAndKeepsPendingDeletesAsEffectiveEvidenceOnly() {
        final ResidentKMergeTransactionPlanner planner =
                new ResidentKMergeTransactionPlanner(ResidentKMergeTransactionPolicy.of(2));
        final ResidentActiveBarrelView baseCapacity = active(1L, 0L, 10, 10);
        final ResidentActiveBarrelWithPendingDeletesView pendingCapacity = activeWithPending(
                2L,
                0L,
                10,
                new ResidentPendingDeleteOverlay(10, 7));
        final ResidentActiveBarrelWithPendingDeletesView retainedPendingCapacity = activeWithPending(
                3L,
                0L,
                10,
                new ResidentPendingDeleteOverlay(10, 7));
        final ResidentGhostBarrelView ghost = compatibleGhost(0L, 3);

        final ResidentTransactionPlannerResult result = planner.plan(
                2L,
                List.of(retainedPendingCapacity, pendingCapacity, baseCapacity),
                List.of(ghost),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(1, result.plan().mergeGroups().size());
        assertEquals(baseCapacity.sourceId(), result.plan().mergeGroups().get(0).sourceViews().get(0).sourceId());
        assertEquals(pendingCapacity.sourceId(), result.plan().mergeGroups().get(0).sourceViews().get(1).sourceId());
        assertEquals(1, result.plan().retainedLiveDocsOnlyActiveViews().size());
        assertEquals(1, result.plan().adoptedGhostViews().size());
        assertEquals(1, result.selectedActiveSourceCount());
        assertEquals(1, result.selectedActiveWithPendingDeleteSourceCount());
        assertEquals(0, result.selectedGhostSourceCount());
    }

    @Test
    void kMergePlannerDiscardsZeroLiveSourcesOutsideCapacityStrata() {
        final ResidentKMergeTransactionPlanner planner =
                new ResidentKMergeTransactionPlanner(ResidentKMergeTransactionPolicy.of(2));
        final ResidentActiveBarrelWithPendingDeletesView zeroLive = activeWithPending(
                1L,
                0L,
                4,
                new ResidentPendingDeleteOverlay(4, 4));
        final ResidentGhostBarrelView zeroGhost = compatibleGhost(0L, 0);

        final ResidentTransactionPlannerResult result = planner.plan(
                3L,
                List.of(zeroLive),
                List.of(zeroGhost),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(0, result.kMergeStratumCount());
        assertEquals(0, result.plan().mergeGroups().size());
        assertEquals(1, result.plan().discardedZeroLiveActiveViews().size());
        assertEquals(1, result.plan().discardedGhostViews().size());
        assertEquals(ResidentTransactionMergeSkippedReason.NO_K_MERGE_GROUP, result.skippedReason());
    }

    @Test
    void kMergePlannerFlattensCarryAndNeverEmitsRecursiveOutputAsInputShape() {
        final ResidentKMergeTransactionPlanner planner =
                new ResidentKMergeTransactionPlanner(ResidentKMergeTransactionPolicy.of(2));
        final List<ResidentTransactionSourceView> activeViews = activeRange(1L, 7, 1);

        final ResidentTransactionPlannerResult result = planner.plan(
                4L,
                activeViews,
                List.of(),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(2, result.plan().mergeGroups().size());
        for (final ResidentTransactionMergeGroup mergeGroup : result.plan().mergeGroups()) {
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                assertTrue(activeViews.contains(sourceView));
            }
        }
        assertEquals(1, result.plan().retainedUnchangedActiveViews().size());
    }

    @Test
    void kMergePlannerRejectsFlatCarryAboveConfiguredSourceFanIn() {
        final ResidentKMergeTransactionPlanner planner =
                new ResidentKMergeTransactionPlanner(new ResidentKMergeTransactionPolicy(2, 3));
        final List<ResidentTransactionSourceView> activeViews = activeRange(1L, 7, 1);

        assertThrows(IllegalArgumentException.class, () -> planner.plan(
                4L,
                activeViews,
                List.of(),
                ResidentTransactionMergePolicy.defaults()));
    }

    @Test
    void galambos1998NormalizesZeroLiveLowFillAndRetainedSources() {
        final ResidentGalambos1998TransactionPlanner planner =
                new ResidentGalambos1998TransactionPlanner(ResidentGalambos1998TransactionPolicy.defaults());
        final ResidentActiveBarrelWithPendingDeletesView zeroLive = activeWithPending(
                1L,
                0L,
                8,
                new ResidentPendingDeleteOverlay(8, 8));
        final ResidentActiveBarrelView lowFill = active(2L, 0L, 8, 1);
        final ResidentActiveBarrelView retained = active(3L, 0L, 8, 2);
        final ResidentGhostBarrelView discardedGhost = compatibleGhost(4L, 0);
        final ResidentGhostBarrelView adoptedGhost = compatibleGhost(5L, 1);

        final ResidentTransactionPlannerResult result = planner.plan(
                9L,
                List.of(retained, lowFill, zeroLive),
                List.of(discardedGhost, adoptedGhost),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(ResidentGalambos1998TransactionPlanner.POLICY_ID, result.plannerPolicyId());
        assertEquals(1, result.galambos1998CompatibilityPartitionCount());
        assertEquals(1, result.galambos1998LowFillSelfCompactionCount());
        assertEquals(2, result.galambos1998DiscardedZeroLiveSourceCount());
        assertEquals(1, result.plan().mergeGroups().size());
        assertEquals(lowFill.sourceId(), result.plan().mergeGroups().get(0).sourceViews().get(0).sourceId());
        assertEquals(1, result.plan().retainedUnchangedActiveViews().size());
        assertEquals(retained.sourceId(), result.plan().retainedUnchangedActiveViews().get(0).sourceId());
        assertEquals(1, result.plan().discardedZeroLiveActiveViews().size());
        assertEquals(zeroLive.sourceId(), result.plan().discardedZeroLiveActiveViews().get(0).sourceId());
        assertEquals(1, result.plan().discardedGhostViews().size());
        assertEquals(discardedGhost.sourceId(), result.plan().discardedGhostViews().get(0).sourceId());
        assertEquals(1, result.plan().adoptedGhostViews().size());
        assertEquals(adoptedGhost.sourceId(), result.plan().adoptedGhostViews().get(0).sourceId());
    }

    @Test
    void galambos1998CellEligibilityUsesIntegerBoundaries() {
        assertArrayEquals(new int[] {1, 2, 3}, ResidentGalambos1998TransactionPlanner.eligibleIndexes(2));
        assertArrayEquals(new int[] {0, 1, 2}, ResidentGalambos1998TransactionPlanner.eligibleIndexes(1));
        assertArrayEquals(new int[] {2, 3, 4}, ResidentGalambos1998TransactionPlanner.eligibleIndexes(3));
        assertArrayEquals(new int[] {3, 4, 5}, ResidentGalambos1998TransactionPlanner.eligibleIndexes(8));
        assertFalse(ResidentGalambos1998TransactionPlanner.moreThanOneEighthLive(1, 8));
        assertTrue(ResidentGalambos1998TransactionPlanner.moreThanOneEighthLive(2, 8));
        assertTrue(ResidentGalambos1998TransactionPlanner.moreThanOneEighthLive(1, 7));
        assertThrows(IllegalArgumentException.class, () -> ResidentGalambos1998TransactionPlanner.eligibleIndexes(0));
    }

    @Test
    void galambos1998UsesDeterministicOrderingAndAuxiliaryBuckets() {
        final ResidentGalambos1998TransactionPlanner planner =
                new ResidentGalambos1998TransactionPlanner(ResidentGalambos1998TransactionPolicy.defaults());
        final ResidentActiveBarrelView first = active(1L, 0L, 1, 1);
        final ResidentActiveBarrelView second = active(2L, 0L, 1, 1);
        final ResidentActiveBarrelView third = active(3L, 0L, 1, 1);
        final ResidentGhostBarrelView ghost = compatibleGhost(0L, 1);

        final ResidentTransactionPlannerResult result = planner.plan(
                10L,
                List.of(third, first, second),
                List.of(ghost),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(1, result.plan().mergeGroups().size());
        assertEquals(2, result.galambos1998PlacementIterationCount());
        assertEquals(first.sourceId(), result.plan().mergeGroups().get(0).sourceViews().get(0).sourceId());
        assertEquals(ghost.sourceId(), result.plan().mergeGroups().get(0).sourceViews().get(1).sourceId());
        assertEquals(2, result.plan().retainedUnchangedActiveViews().size());
        assertEquals(0, result.plan().adoptedGhostViews().size());
    }

    @Test
    void galambos1998FlattensAuxiliaryMergesAndTerminates() {
        final ResidentGalambos1998TransactionPlanner planner =
                new ResidentGalambos1998TransactionPlanner(ResidentGalambos1998TransactionPolicy.defaults());

        final ResidentTransactionPlannerResult result = planner.plan(
                11L,
                activeRange(1L, 6, 1),
                List.of(),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(1, result.plan().mergeGroups().size());
        assertEquals(4, result.plan().mergeGroups().get(0).sourceViews().size());
        assertEquals(2, result.plan().retainedUnchangedActiveViews().size());
        assertEquals(2, result.galambos1998PlacementIterationCount());
        for (final ResidentTransactionSourceView sourceView : result.plan().mergeGroups().get(0).sourceViews()) {
            assertTrue(sourceView.sourceId().activeBarrel());
        }
    }

    @Test
    void galambos1998PartitionsByCompatibilityClass() {
        final ResidentGalambos1998TransactionPlanner planner =
                new ResidentGalambos1998TransactionPlanner(ResidentGalambos1998TransactionPolicy.defaults());
        final List<ResidentTransactionSourceView> activeViews = List.of(
                active(1L, 0L, 1, 1, 0),
                active(2L, 0L, 1, 1, 0),
                active(3L, 0L, 1, 1, 0),
                active(4L, 0L, 1, 1, 0),
                active(5L, 0L, 1, 1, 1),
                active(6L, 0L, 1, 1, 1),
                active(7L, 0L, 1, 1, 1),
                active(8L, 0L, 1, 1, 1));

        final ResidentTransactionPlannerResult result = planner.plan(
                12L,
                activeViews,
                List.of(),
                ResidentTransactionMergePolicy.defaults());

        assertEquals(2, result.galambos1998CompatibilityPartitionCount());
        assertEquals(2, result.plan().mergeGroups().size());
        for (final ResidentTransactionMergeGroup mergeGroup : result.plan().mergeGroups()) {
            final int compatibilityClass = mergeGroup.sourceViews().get(0).compatibilityClass();
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                assertEquals(compatibilityClass, sourceView.compatibilityClass());
            }
        }
    }

    @Test
    void kMergePlannerPartitionsByCompatibilityClassInsideStratum() {
        final ResidentTransactionPlannerResult result = new ResidentKMergeTransactionPlanner(
                ResidentKMergeTransactionPolicy.of(2)).plan(
                        12L,
                        List.of(
                                active(1L, 0L, 1, 1, 0),
                                active(2L, 0L, 1, 1, 1),
                                active(3L, 0L, 1, 1, 0),
                                active(4L, 0L, 1, 1, 1),
                                active(5L, 0L, 1, 1, 0),
                                active(6L, 0L, 1, 1, 1)),
                        List.of(),
                        ResidentTransactionMergePolicy.defaults());

        assertEquals(2, result.plan().mergeGroups().size());
        for (final ResidentTransactionMergeGroup mergeGroup : result.plan().mergeGroups()) {
            final int compatibilityClass = mergeGroup.sourceViews().get(0).compatibilityClass();
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                assertEquals(compatibilityClass, sourceView.compatibilityClass());
            }
        }
    }

    @Test
    void galambos1998RejectsInvalidPolicyBounds() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentGalambos1998TransactionPolicy(0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new ResidentGalambos1998TransactionPolicy(4, 5, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new ResidentGalambos1998TransactionPolicy(4, 1, 5, 1));
    }

    @Test
    void diagnosticsCountIndependentMergeGroupsLiveDocsOnlyRetainsAndAdoptedGhosts() {
        final ResidentTransactionMergeGroup first = new ResidentTransactionMergeGroup(
                0L,
                List.of(active(1L, 0L, 4, 4), compatibleGhost(10L, 2)));
        final ResidentTransactionMergeGroup second = new ResidentTransactionMergeGroup(
                1L,
                List.of(activeWithPending(2L, 0L, 5, new ResidentPendingDeleteOverlay(5, 3))));
        final ResidentTransactionPlan plan = ResidentTransactionPlan.create(
                1L,
                List.of(first, second),
                List.of(active(3L, 0L, 1, 1)),
                List.of(activeWithPending(4L, 0L, 6, new ResidentPendingDeleteOverlay(6, 2))),
                List.of(compatibleGhost(11L, 4)),
                List.of());

        final ResidentTransactionPlanDiagnostics diagnostics = plan.diagnostics();
        assertEquals(6, diagnostics.sourceViewCount());
        assertEquals(2, diagnostics.mergeGroupCount());
        assertEquals(2, diagnostics.ghostCandidateCount());
        assertEquals(1, diagnostics.adoptedGhostCount());
        assertEquals(2, diagnostics.consumedActiveSourceCount());
        assertEquals(1, diagnostics.retainedUnchangedCount());
        assertEquals(1, diagnostics.retainedLiveDocsOnlyCount());
        assertEquals(0, diagnostics.discardedZeroLiveActiveCount());
        assertEquals(5L, diagnostics.effectiveDeletedDocumentCount());
        assertEquals(6L, diagnostics.effectiveAddedDocumentCount());
    }

    @Test
    void planRejectsSameSourceAcrossIndependentMergeGroups() {
        final ResidentActiveBarrelView duplicated = active(1L, 0L, 4, 4);
        final ResidentTransactionMergeGroup first = new ResidentTransactionMergeGroup(
                0L,
                List.of(duplicated, compatibleGhost(10L, 1)));
        final ResidentTransactionMergeGroup second = new ResidentTransactionMergeGroup(
                1L,
                List.of(duplicated, compatibleGhost(11L, 1)));

        assertThrows(IllegalArgumentException.class, () -> ResidentTransactionPlan.create(
                1L,
                List.of(first, second),
                List.of(),
                List.of(),
                List.of(),
                List.of()));
    }

    private static ResidentActiveBarrelView active(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final int baseLiveDocumentCount) {
        return ResidentActiveBarrelView.create(barrelId, barrelGeneration, maxDoc, baseLiveDocumentCount);
    }

    private static ResidentActiveBarrelView active(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final int baseLiveDocumentCount,
            final int compatibilityClass) {
        return ResidentActiveBarrelView.create(
                barrelId,
                barrelGeneration,
                maxDoc,
                baseLiveDocumentCount,
                compatibilityClass);
    }

    private static ResidentActiveBarrelWithPendingDeletesView activeWithPending(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final ResidentPendingDeleteOverlay overlay) {
        return ResidentActiveBarrelWithPendingDeletesView.create(barrelId, barrelGeneration, maxDoc, overlay);
    }

    private static ResidentGhostBarrelView compatibleGhost(final long ghostId, final int documentCount) {
        return ResidentGhostBarrelView.create(
                ghostId,
                documentCount,
                ResidentTransactionGhostValidationStatus.COMPATIBLE);
    }

    private static List<ResidentTransactionSourceView> activeRange(
            final long firstBarrelId,
            final int count,
            final int liveDocumentCount) {
        final java.util.ArrayList<ResidentTransactionSourceView> activeViews = new java.util.ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            activeViews.add(active(firstBarrelId + index, 0L, liveDocumentCount, liveDocumentCount));
        }
        return List.copyOf(activeViews);
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static ExactTermQuery exact(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = new Fnv1aTermHashFunction().hash(ANALYZER.analyzerId(), bytes, 0, bytes.length);
        return new ExactTermQuery(FieldTermKey.of(FIELD_ID, termHash));
    }

    private static AnalyzerProfileDescriptor analyzerDescriptor() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("e3g3-plan-model", java.util.Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }
}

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.UpdateDocument;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentDynamizationLifecycleTriggerTest {

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);

    @TempDir
    private Path tempDir;

    @Test
    void disabledLifecyclePolicyRecordsNoExecutionAfterPrimaryPublication() {
        final ResidentTankerKernel kernel = kernel(1);

        addDocuments(kernel, "alpha", "beta", "gamma", "delta");

        assertEquals(1L, kernel.activeManifest().generation().value());
        assertEquals(4, kernel.activeManifest().activeBarrels().size());
        assertEquals(ResidentDynamizationTriggerResultStatus.DISABLED,
                kernel.lastDynamizationTriggerResult().status());
        assertEquals(ResidentDynamizationTrigger.ON_NEW_BARREL,
                kernel.lastDynamizationTriggerResult().trigger());
    }

    @Test
    void lifecyclePolicyRejectsUnboundedConfiguration() {
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(1, 1, 1L, 2_500, 2, 1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(2, 0, 1L, 2_500, 2, 1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(2, 1, 0L, 2_500, 2, 1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(2, 1, 1L, 10_001, 2, 1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(2, 1, 1L, 2_500, 0, 1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(2, 1, 1L, 2_500, 2, -1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(
                        ResidentDynamizationPolicyConfig.MAX_TIERED_K + 1,
                        1,
                        1L,
                        2_500,
                        2,
                        1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(
                        2,
                        ResidentDynamizationPolicyConfig.MAX_TARGET_GROUPS + 1,
                        1L,
                        2_500,
                        2,
                        1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(
                        2,
                        1,
                        ResidentDynamizationPolicyConfig.MAX_STRATUM_WIDTH + 1L,
                        2_500,
                        2,
                        1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(
                        2,
                        1,
                        1L,
                        2_500,
                        ResidentDynamizationPolicyConfig.MAX_ACTIVE_BARREL_COUNT_THRESHOLD + 1,
                        1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentDynamizationPolicyConfig(
                        2,
                        1,
                        1L,
                        2_500,
                        2,
                        ResidentDynamizationPolicyConfig.MAX_REWRITE_BUDGET + 1L));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentLifecycleDynamizationPolicy(
                        true,
                        ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                        tieredPolicyConfig(2, 1),
                        0,
                        1,
                        true,
                        true,
                        false,
                        false,
                        true));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentLifecycleDynamizationPolicy(
                        true,
                        ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                        tieredPolicyConfig(2, 1),
                        1,
                        2,
                        true,
                        true,
                        false,
                        false,
                        true));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentLifecycleDynamizationPolicy(
                        true,
                        ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                        tieredPolicyConfig(2, 1),
                        ResidentLifecycleDynamizationPolicy.MAX_SOURCE_BARRELS_PER_PLAN_LIMIT + 1,
                        1,
                        true,
                        true,
                        false,
                        false,
                        true));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentLifecycleDynamizationPolicy(
                        true,
                        ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                        tieredPolicyConfig(2, 1),
                        ResidentLifecycleDynamizationPolicy.MAX_SOURCE_BARRELS_PER_PLAN_LIMIT,
                        ResidentLifecycleDynamizationPolicy.MAX_SOURCE_BARRELS_PER_TARGET_GROUP_LIMIT + 1,
                        true,
                        true,
                        false,
                        false,
                        true));
    }

    @Test
    void tieredNewBarrelTriggerPublishesAtMostOneMaintenanceGeneration() {
        final ResidentTankerKernel kernel = kernel(1);
        kernel.configureLifecycleDynamization(tieredLifecyclePolicy(true, false, false, false, 2, 2));

        addDocuments(kernel, "alpha", "beta", "gamma", "delta");

        final ResidentDynamizationTriggerResult triggerResult = kernel.lastDynamizationTriggerResult();
        assertEquals(2L, kernel.activeManifest().generation().value());
        assertEquals(2, kernel.activeManifest().activeBarrels().size());
        assertEquals(ResidentDynamizationTriggerResultStatus.EXECUTED, triggerResult.status());
        assertEquals(ResidentDynamizationTrigger.ON_NEW_BARREL, triggerResult.trigger());
        assertEquals(ResidentDynamizationStrategyFamily.TIERED_K_WAY, triggerResult.strategyFamily());
        assertEquals(ResidentDynamizationTriggerExecutionStatus.PUBLISHED, triggerResult.executionStatus());
        assertEquals(2, triggerResult.targetGroupCount());
        assertEquals(4, triggerResult.sourceCount());
        assertEquals(2L, triggerResult.publishedManifestGeneration());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(1L, kernel.search(request("delta", 10)).totalHits());
    }

    @Test
    void tieredNewBarrelTriggerReturnsNoActionBelowThreshold() {
        final ResidentTankerKernel kernel = kernel(1);
        kernel.configureLifecycleDynamization(tieredLifecyclePolicy(true, false, false, false, 3, 1));

        addDocuments(kernel, "alpha", "beta");

        assertEquals(1L, kernel.activeManifest().generation().value());
        assertEquals(ResidentDynamizationTriggerResultStatus.NO_ACTION,
                kernel.lastDynamizationTriggerResult().status());
    }

    @Test
    void manualTriggerExecutesWhenManualTriggerIsEnabled() {
        final ResidentTankerKernel kernel = kernel(1);
        kernel.configureLifecycleDynamization(tieredLifecyclePolicy(false, false, false, true, 2, 1));
        addDocuments(kernel, "alpha", "beta");

        final ResidentDynamizationTriggerResult result = kernel.triggerManualDynamization();

        assertEquals(ResidentDynamizationTriggerResultStatus.EXECUTED, result.status());
        assertEquals(ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE, result.trigger());
        assertEquals(2L, result.publishedManifestGeneration());
        assertEquals(1, kernel.activeManifest().activeBarrels().size());
    }

    @Test
    void budgetedDeleteTriggerCompactsDeleteHeavyBarrelThroughG10c() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta", "gamma");
        kernel.configureLifecycleDynamization(budgetedLifecyclePolicy(false, true, false, false, true));

        assertEquals(1L, kernel.deleteByQuery(exact("beta")));

        final ResidentDynamizationTriggerResult triggerResult = kernel.lastDynamizationTriggerResult();
        assertEquals(ResidentDynamizationTriggerResultStatus.EXECUTED, triggerResult.status());
        assertEquals(ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET, triggerResult.trigger());
        assertEquals(ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED, triggerResult.strategyFamily());
        assertEquals(3L, kernel.activeManifest().generation().value());
        assertEquals(0L, kernel.search(request("beta", 10)).totalHits());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void rejectedBudgetedDeleteTriggerDoesNotRollBackPrimaryDelete() {
        final ResidentTankerKernel kernel = kernel(8);
        addDocuments(kernel, "alpha", "beta", "gamma");
        kernel.configureLifecycleDynamization(budgetedLifecyclePolicy(false, true, false, false, false));

        assertEquals(1L, kernel.deleteByQuery(exact("beta")));

        final ResidentDynamizationTriggerResult triggerResult = kernel.lastDynamizationTriggerResult();
        assertEquals(ResidentDynamizationTriggerResultStatus.REJECTED, triggerResult.status());
        assertEquals("compaction-disabled-by-policy", triggerResult.reason());
        assertEquals(2L, kernel.activeManifest().generation().value());
        assertEquals(0L, kernel.search(request("beta", 10)).totalHits());
        assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
    }

    @Test
    void updateTriggerRunsOnceAfterMixedMutationPublication() {
        final ResidentTankerKernel kernel = kernel(1);
        addDocuments(kernel, "alpha", "beta");
        kernel.configureLifecycleDynamization(tieredLifecyclePolicy(false, false, true, false, 2, 1));

        kernel.applyMutations(List.of(
                new UpdateDocument(exact("alpha"), document("replacement", "gamma")),
                new AddDocument(document("extra", "delta"))));

        final ResidentDynamizationTriggerResult triggerResult = kernel.lastDynamizationTriggerResult();
        assertEquals(ResidentDynamizationTrigger.ON_UPDATED_DOCUMENT_SET, triggerResult.trigger());
        assertEquals(ResidentDynamizationTriggerResultStatus.EXECUTED, triggerResult.status());
        assertEquals(3L, kernel.activeManifest().generation().value());
        assertEquals(0L, kernel.search(request("alpha", 10)).totalHits());
        assertEquals(1L, kernel.search(request("gamma", 10)).totalHits());
    }

    @Test
    void persistentLifecycleTriggerUsesG10cPersistentLockMode() throws IOException {
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, persistentOptions())) {
            kernel.configureLifecycleDynamization(tieredLifecyclePolicy(true, false, false, false, 2, 1));

            addDocuments(kernel, "alpha", "beta");

            final ResidentDynamizationTriggerResult triggerResult = kernel.lastDynamizationTriggerResult();
            assertEquals(ResidentDynamizationTriggerResultStatus.EXECUTED, triggerResult.status());
            assertEquals(ResidentReorganizationExecutionLockingMode.IN_PROCESS_AND_PERSISTENT_WRITE_LOCK,
                    triggerResult.lockingMode());
            assertEquals(2L, kernel.activeManifest().generation().value());
            assertEquals(1L, kernel.search(request("alpha", 10)).totalHits());
        }
    }

    private static ResidentLifecycleDynamizationPolicy tieredLifecyclePolicy(
            final boolean afterNewBarrel,
            final boolean afterDeletedDocumentSet,
            final boolean afterUpdatedDocumentSet,
            final boolean manual,
            final int tieredK,
            final int maxTargetGroups) {
        return new ResidentLifecycleDynamizationPolicy(
                true,
                ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                tieredPolicyConfig(tieredK, maxTargetGroups),
                16,
                tieredK,
                true,
                afterNewBarrel,
                afterDeletedDocumentSet,
                afterUpdatedDocumentSet,
                manual);
    }

    private static ResidentLifecycleDynamizationPolicy budgetedLifecyclePolicy(
            final boolean afterNewBarrel,
            final boolean afterDeletedDocumentSet,
            final boolean afterUpdatedDocumentSet,
            final boolean manual,
            final boolean compactionAllowed) {
        return new ResidentLifecycleDynamizationPolicy(
                true,
                ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED,
                new ResidentDynamizationPolicyConfig(2, 1, 128L, 1_000, 32, 1_024L),
                16,
                2,
                compactionAllowed,
                afterNewBarrel,
                afterDeletedDocumentSet,
                afterUpdatedDocumentSet,
                manual);
    }

    private static ResidentDynamizationPolicyConfig tieredPolicyConfig(
            final int tieredK,
            final int maxTargetGroups) {
        return new ResidentDynamizationPolicyConfig(tieredK, maxTargetGroups, 128L, 2_500, 8, 1_024L);
    }

    private static ResidentTankerKernel kernel(final int maxDocumentsPerBarrel) {
        return new ResidentTankerKernel(
                projectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(maxDocumentsPerBarrel, 128, 64),
                schema(),
                ResidentExactSearcher.DEFAULT_BATCH_SIZE);
    }

    private static ResidentPersistentOpenOptions persistentOptions() {
        final ResidentBarrelConfig config = new ResidentBarrelConfig(1, 128, 64);
        return ResidentPersistentOpenOptions.defaults(
                projectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                config,
                schema(),
                ResidentPersistentCompatibilityMetadata.derive(
                        schema(),
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "projection-body-field-2-analyzer-3-v1",
                        IngestProfile.defaultProfile(),
                        config));
    }

    private static FieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(0L, List.of(), List.of(), List.of());
    }

    private static void addDocuments(final ResidentTankerKernel kernel, final String... bodies) {
        final ArrayList<DocumentMutation> mutations = new ArrayList<>(bodies.length);
        for (int index = 0; index < bodies.length; index++) {
            mutations.add(new AddDocument(document("doc-" + index, bodies[index])));
        }
        kernel.applyMutations(mutations);
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(externalId));
    }

    private static SearchRequest request(final String term, final int topK) {
        return new SearchRequest(exact(term), topK);
    }

    private static ExactTermQuery exact(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = hash().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return new ExactTermQuery(FieldTermKey.of(FIELD_ID, termHash));
    }

    private static Fnv1aTermHashFunction hash() {
        return new Fnv1aTermHashFunction();
    }
}

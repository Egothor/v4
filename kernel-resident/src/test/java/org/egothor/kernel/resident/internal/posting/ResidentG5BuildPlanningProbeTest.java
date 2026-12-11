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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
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
import org.egothor.kernel.resident.ResidentBarrelReader;
import org.egothor.kernel.resident.ResidentExactSearcher;
import org.junit.jupiter.api.Test;

final class ResidentG5BuildPlanningProbeTest {

    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);
    private static final int STRUCTURAL_BYTES = ResidentG5LogicalPagePlan.STRUCTURAL_METADATA_BYTES;

    @Test
    void plansResidentBuiltPostingSetIntoG5LogicalPages() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha beta", "beta");

        final ResidentG5BuildPlanningResult result = ResidentG5BuildPlanningProbe.plan(barrel, budgetForPayload(8));
        final ResidentG5LogicalPagePlanSet alpha = planSet(result, key(hash, "alpha"));
        final ResidentG5LogicalPagePlanSet beta = planSet(result, key(hash, "beta"));

        assertEquals(2, result.ownerCount());
        assertEquals(2, result.totalLogicalPageCount());
        assertEquals(1, alpha.pageCount());
        assertEquals(1, alpha.page(0).postingCount());
        assertEquals(0, alpha.page(0).baseLocalDocId());
        assertArrayEquals(new int[] {1}, decodeValues(alpha.page(0).valueLaneBytesCopy()));
        assertEquals(1, beta.pageCount());
        assertEquals(2, beta.page(0).postingCount());
        assertEquals(0, beta.page(0).baseLocalDocId());
        assertEquals(1, beta.page(0).lastLocalDocId());
        assertArrayEquals(encode(1), beta.page(0).docIdLaneBytesCopy());
    }

    @Test
    void consumesExplicitSharedAggregatedEvidenceCarrier() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha alpha", "alpha beta");
        final int[] sortedOldOrdinals = ResidentEncodedPostingIndex.sortedTermOrdinals(barrel);
        final int[] oldToSortedOrdinals = ResidentEncodedPostingIndex.oldToSortedOrdinals(sortedOldOrdinals);
        final ResidentEncodedPostingIndex.AggregatedPostings evidence =
                ResidentEncodedPostingIndex.aggregatePostings(barrel, oldToSortedOrdinals, barrel.uniqueTermCount());

        final ResidentG5BuildPlanningResult result = ResidentG5BuildPlanningProbe.planAggregated(
                barrel,
                sortedOldOrdinals,
                evidence,
                budgetForPayload(8));
        final ResidentG5LogicalPagePlanSet alpha = planSet(result, key(hash, "alpha"));

        assertEquals(barrel.uniqueTermCount(), result.ownerCount());
        assertArrayEquals(new int[] {2, 1}, decodeValues(alpha.page(0).valueLaneBytesCopy()));
    }

    @Test
    void duplicateOccurrencesAreAggregatedOnceAtSharedSeam() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha alpha alpha");
        final FieldTermKey alphaKey = key(hash, "alpha");
        final int[] sortedOldOrdinals = ResidentEncodedPostingIndex.sortedTermOrdinals(barrel);
        final int[] oldToSortedOrdinals = ResidentEncodedPostingIndex.oldToSortedOrdinals(sortedOldOrdinals);
        final ResidentEncodedPostingIndex.AggregatedPostings evidence =
                ResidentEncodedPostingIndex.aggregatePostings(barrel, oldToSortedOrdinals, barrel.uniqueTermCount());
        final int alphaIndex = sortedIndexOf(barrel, sortedOldOrdinals, alphaKey);

        assertEquals(3, barrel.occurrenceCount());
        assertEquals(1, evidence.localDocIds().length);
        assertEquals(1, evidence.postingCounts()[alphaIndex]);
        assertEquals(3, evidence.frequencies()[evidence.starts()[alphaIndex]]);

        final ResidentG5BuildPlanningResult result = ResidentG5BuildPlanningProbe.planAggregated(
                barrel,
                sortedOldOrdinals,
                evidence,
                budgetForPayload(8));

        assertArrayEquals(new int[] {3}, decodeValues(planSet(result, alphaKey).page(0).valueLaneBytesCopy()));
    }

    @Test
    void explicitSharedEvidenceSeamRejectsMalformedCarrierBeforePlanning() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha", "alpha");
        final int[] sortedOldOrdinals = ResidentEncodedPostingIndex.sortedTermOrdinals(barrel);
        final ResidentEncodedPostingIndex.AggregatedPostings malformed =
                new ResidentEncodedPostingIndex.AggregatedPostings(
                        new int[] {0, 1},
                        new int[] {0, 1},
                        new int[] {1, 1},
                        new int[] {1});

        assertThrows(
                IllegalArgumentException.class,
                () -> ResidentG5BuildPlanningProbe.planAggregated(
                        barrel,
                        sortedOldOrdinals,
                        malformed,
                        budgetForPayload(8)));
    }

    @Test
    void rejectsInvalidBudgetEvenWhenResidentBarrelHasNoTerms() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "");

        assertThrows(IllegalArgumentException.class, () -> ResidentG5BuildPlanningProbe.plan(barrel, 0));
        assertThrows(IllegalArgumentException.class, () -> ResidentG5BuildPlanningProbe.plan(barrel, -1));
    }

    @Test
    void multipleTermsProduceSeparateOwnersAndPagesNeverShareOwner() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentG5BuildPlanningResult result = ResidentG5BuildPlanningProbe.plan(
                barrel(hash, "alpha beta gamma"),
                budgetForPayload(8));

        assertEquals(3, result.ownerCount());
        assertNotEquals(result.owner(0), result.owner(1));
        assertNotEquals(result.owner(1), result.owner(2));
        for (int ownerIndex = 0; ownerIndex < result.ownerCount(); ownerIndex++) {
            final ResidentG5LogicalPagePlanSet planSet = result.planSet(ownerIndex);
            assertTrue(planSet.owner().ordinaryFieldTerm());
            assertTrue(planSet.owner().userQueryVisible());
            for (int pageIndex = 0; pageIndex < planSet.pageCount(); pageIndex++) {
                assertEquals(planSet.owner(), planSet.page(pageIndex).owner());
            }
        }
    }

    @Test
    void duplicateOccurrencesAreConsumedAsAggregatedOccurrenceCounts() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentG5LogicalPagePlanSet alpha = planSet(
                ResidentG5BuildPlanningProbe.plan(barrel(hash, "alpha alpha alpha", "alpha"), budgetForPayload(8)),
                key(hash, "alpha"));

        assertEquals(1, alpha.pageCount());
        assertEquals(2, alpha.page(0).postingCount());
        assertArrayEquals(new int[] {3, 1}, decodeValues(alpha.page(0).valueLaneBytesCopy()));
        assertArrayEquals(encode(1), alpha.page(0).docIdLaneBytesCopy());
    }

    @Test
    void multipleLocalDocIdsProducePositiveDocIdDeltas() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentG5LogicalPagePlan page = planSet(
                ResidentG5BuildPlanningProbe.plan(barrel(hash, "alpha", "missing", "alpha"), budgetForPayload(8)),
                key(hash, "alpha")).page(0);

        assertEquals(0, page.baseLocalDocId());
        assertEquals(2, page.lastLocalDocId());
        assertArrayEquals(encode(2), page.docIdLaneBytesCopy());
    }

    @Test
    void smallBudgetSplitsPagesAndSetsNextLocalDocIdHints() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentG5LogicalPagePlanSet alpha = planSet(
                ResidentG5BuildPlanningProbe.plan(barrel(hash, "alpha", "alpha", "alpha"), budgetForPayload(2)),
                key(hash, "alpha"));

        assertEquals(3, alpha.pageCount());
        assertEquals(0, alpha.page(0).firstLocalDocId());
        assertEquals(0, alpha.page(0).lastLocalDocId());
        assertEquals(1, alpha.page(0).nextPageFirstLocalDocId());
        assertEquals(1, alpha.page(1).firstLocalDocId());
        assertEquals(2, alpha.page(1).nextPageFirstLocalDocId());
        assertEquals(ResidentG5LogicalPagePlan.UNKNOWN_NEXT_LOCAL_DOC_ID, alpha.page(2).nextPageFirstLocalDocId());
    }

    @Test
    void exactFitBudgetRemainsDeterministicThroughProbe() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha", "alpha");
        final ResidentG5LogicalPagePlanSet first = planSet(
                ResidentG5BuildPlanningProbe.plan(barrel, budgetForPayload(3)),
                key(hash, "alpha"));
        final ResidentG5LogicalPagePlanSet second = planSet(
                ResidentG5BuildPlanningProbe.plan(barrel, budgetForPayload(3)),
                key(hash, "alpha"));

        assertEquals(1, first.pageCount());
        assertEquals(STRUCTURAL_BYTES + 3, first.page(0).plannedEncodedBytes());
        assertEquals(first.page(0).logicalPageBudgetBytes(), first.page(0).plannedEncodedBytes());
        assertEquals(first.page(0).plannedEncodedBytes(), second.page(0).plannedEncodedBytes());
        assertArrayEquals(first.page(0).docIdLaneBytesCopy(), second.page(0).docIdLaneBytesCopy());
        assertArrayEquals(first.page(0).valueLaneBytesCopy(), second.page(0).valueLaneBytesCopy());
    }

    @Test
    void producesDeterministicPlansForSameSharedResidentEvidence() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha beta", "alpha", "beta beta");
        final int[] sortedOldOrdinals = ResidentEncodedPostingIndex.sortedTermOrdinals(barrel);
        final int[] oldToSortedOrdinals = ResidentEncodedPostingIndex.oldToSortedOrdinals(sortedOldOrdinals);
        final ResidentEncodedPostingIndex.AggregatedPostings evidence =
                ResidentEncodedPostingIndex.aggregatePostings(barrel, oldToSortedOrdinals, barrel.uniqueTermCount());

        final ResidentG5BuildPlanningResult first = ResidentG5BuildPlanningProbe.planAggregated(
                barrel,
                sortedOldOrdinals,
                evidence,
                budgetForPayload(5));
        final ResidentG5BuildPlanningResult second = ResidentG5BuildPlanningProbe.planAggregated(
                barrel,
                sortedOldOrdinals,
                evidence,
                budgetForPayload(5));

        assertSamePlans(first, second);
    }

    @Test
    void invalidAdaptedLocalDocIdsFailAtProbeBoundary() {
        final ResidentG5PageOwner owner = ResidentG5PageOwner.fieldTerm(new FieldTermKey(FIELD_ID, 1L, 2L));

        assertThrows(
                ResidentG5PlanningException.class,
                () -> ResidentG5BuildPlanningProbe.planOwner(
                        owner,
                        budgetForPayload(8),
                        new int[] {1, 1},
                        new int[] {1, 1},
                        0,
                        2));
        assertThrows(
                ResidentG5PlanningException.class,
                () -> ResidentG5BuildPlanningProbe.planOwner(
                        owner,
                        budgetForPayload(8),
                        new int[] {-1},
                        new int[] {1},
                        0,
                        1));
    }

    @Test
    void invalidAdaptedOccurrenceCountsFailAtProbeBoundary() {
        final ResidentG5PageOwner owner = ResidentG5PageOwner.fieldTerm(new FieldTermKey(FIELD_ID, 1L, 2L));

        assertThrows(
                ResidentG5PlanningException.class,
                () -> ResidentG5BuildPlanningProbe.planOwner(
                        owner,
                        budgetForPayload(1),
                        new int[] {1},
                        new int[] {0},
                        0,
                        1));
        assertThrows(
                ResidentG5PlanningException.class,
                () -> ResidentG5BuildPlanningProbe.planOwner(
                        owner,
                        budgetForPayload(1),
                        new int[] {1},
                        new int[] {-1},
                        0,
                        1));
    }

    @Test
    void residentSearchResultsRemainUnchangedByOptionalProbe() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha alpha", "alpha beta");
        final ResidentExactSearcher searcher = new ResidentExactSearcher(2);

        final SearchResult before = searcher.search(request(hash, "alpha"), List.of(new ResidentBarrelReader(7L, barrel)));
        ResidentG5BuildPlanningProbe.plan(barrel, budgetForPayload(8));
        final SearchResult after = searcher.search(request(hash, "alpha"), List.of(new ResidentBarrelReader(7L, barrel)));

        assertEquals(before.totalHits(), after.totalHits());
        assertEquals(before.hits().size(), after.hits().size());
        assertEquals(2.0D, after.hits().get(0).score());
        assertEquals(1.0D, after.hits().get(1).score());
    }

    @Test
    void persistentSnapshotInputsRemainCurrentResidentLayoutAfterProbe() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = barrel(hash, "alpha beta", "alpha");

        ResidentG5BuildPlanningProbe.plan(barrel, budgetForPayload(8));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 64);

        assertEquals(2, index.termCount());
        assertTrue(index.sliceCount() > 0);
        assertTrue(index.payloadBytes() > 0);
        assertFalse(index.compactStorageInterpretation().contains("gdbpos"));
        assertDecoded(index.cursor(key(hash, "alpha")), new int[] {0, 1}, new int[] {1, 1});
    }

    @Test
    void probeDoesNotCreatePositionModesPersistentArtifactsOrScoringState() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentG5BuildPlanningResult result = ResidentG5BuildPlanningProbe.plan(
                barrel(hash, "alpha alpha", "beta"),
                budgetForPayload(8));

        for (int ownerIndex = 0; ownerIndex < result.ownerCount(); ownerIndex++) {
            final ResidentG5LogicalPagePlanSet planSet = result.planSet(ownerIndex);
            for (int pageIndex = 0; pageIndex < planSet.pageCount(); pageIndex++) {
                final ResidentG5LogicalPagePlan page = planSet.page(pageIndex);
                assertEquals(ResidentG5PositionMode.POSITION_NONE, page.positionMode());
                assertEquals(0, page.positionReferenceLane().length());
                assertEquals(ResidentG5ValueCodecId.OCCURRENCE_COUNT_PACK7, page.valueCodecId());
                assertEquals(ResidentG5DocIdCodecId.DOCID_DELTA_PACK7, page.docIdCodecId());
            }
        }
    }

    private static SearchRequest request(final Fnv1aTermHashFunction hash, final String term) {
        return new SearchRequest(new ExactTermQuery(key(hash, term)), 10);
    }

    private static ResidentG5LogicalPagePlanSet planSet(
            final ResidentG5BuildPlanningResult result,
            final FieldTermKey key) {
        for (int ownerIndex = 0; ownerIndex < result.ownerCount(); ownerIndex++) {
            final ResidentG5PageOwner owner = result.owner(ownerIndex);
            if (owner.fieldId() == key.fieldId()
                    && owner.termHashHigh() == key.termHashHigh()
                    && owner.termHashLow() == key.termHashLow()) {
                return result.planSet(ownerIndex);
            }
        }
        throw new AssertionError("No G5 plan set exists for the requested key.");
    }

    private static ResidentBarrel barrel(final Fnv1aTermHashFunction hash, final String... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(16, 128, 32));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        "body",
                        FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                hash,
                IngestProfile.defaultProfile());
        for (int index = 0; index < documents.length; index++) {
            assertEquals(BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("doc-" + index, documents[index]))).status());
        }
        return assembler.seal();
    }

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField("body", body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static FieldTermKey key(final Fnv1aTermHashFunction hash, final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = hash.hash(ANALYZER_ID, bytes, 0, bytes.length);
        return FieldTermKey.of(FIELD_ID, termHash);
    }

    private static int sortedIndexOf(
            final ResidentBarrel barrel,
            final int[] sortedOldOrdinals,
            final FieldTermKey key) {
        for (int sortedIndex = 0; sortedIndex < sortedOldOrdinals.length; sortedIndex++) {
            final int oldOrdinal = sortedOldOrdinals[sortedIndex];
            if (barrel.termFieldIdAt(oldOrdinal) == key.fieldId()
                    && barrel.termHashHighAt(oldOrdinal) == key.termHashHigh()
                    && barrel.termHashLowAt(oldOrdinal) == key.termHashLow()) {
                return sortedIndex;
            }
        }
        throw new AssertionError("No sorted resident term exists for the requested key.");
    }

    private static int[] decodeValues(final byte[] bytes) {
        int offset = 0;
        int count = 0;
        while (offset < bytes.length) {
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(bytes, offset, bytes.length);
            offset = ResidentDeltaPack7CodecV0.nextOffset(decoded);
            count++;
        }
        final int[] values = new int[count];
        offset = 0;
        for (int index = 0; index < values.length; index++) {
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(bytes, offset, bytes.length);
            values[index] = ResidentDeltaPack7CodecV0.decodedValue(decoded);
            offset = ResidentDeltaPack7CodecV0.nextOffset(decoded);
        }
        return values;
    }

    private static void assertDecoded(
            final PostingCursor cursor,
            final int[] expectedLocalDocIds,
            final int[] expectedFrequencies) {
        final int[] localDocIds = new int[Math.max(1, expectedLocalDocIds.length)];
        final int[] frequencies = new int[Math.max(1, expectedFrequencies.length)];
        final int decoded = cursor.decodeNext(localDocIds, frequencies);
        assertEquals(expectedLocalDocIds.length, decoded);
        assertArrayEquals(expectedLocalDocIds, copyOf(localDocIds, decoded));
        assertArrayEquals(expectedFrequencies, copyOf(frequencies, decoded));
        assertEquals(0, cursor.decodeNext(localDocIds, frequencies));
    }

    private static void assertSamePlans(
            final ResidentG5BuildPlanningResult first,
            final ResidentG5BuildPlanningResult second) {
        assertEquals(first.ownerCount(), second.ownerCount());
        assertEquals(first.totalLogicalPageCount(), second.totalLogicalPageCount());
        for (int ownerIndex = 0; ownerIndex < first.ownerCount(); ownerIndex++) {
            assertEquals(first.owner(ownerIndex), second.owner(ownerIndex));
            final ResidentG5LogicalPagePlanSet firstSet = first.planSet(ownerIndex);
            final ResidentG5LogicalPagePlanSet secondSet = second.planSet(ownerIndex);
            assertEquals(firstSet.pageCount(), secondSet.pageCount());
            for (int pageIndex = 0; pageIndex < firstSet.pageCount(); pageIndex++) {
                final ResidentG5LogicalPagePlan firstPage = firstSet.page(pageIndex);
                final ResidentG5LogicalPagePlan secondPage = secondSet.page(pageIndex);
                assertEquals(firstPage.firstLocalDocId(), secondPage.firstLocalDocId());
                assertEquals(firstPage.lastLocalDocId(), secondPage.lastLocalDocId());
                assertEquals(firstPage.nextPageFirstLocalDocId(), secondPage.nextPageFirstLocalDocId());
                assertArrayEquals(firstPage.docIdLaneBytesCopy(), secondPage.docIdLaneBytesCopy());
                assertArrayEquals(firstPage.valueLaneBytesCopy(), secondPage.valueLaneBytesCopy());
            }
        }
    }

    private static int[] copyOf(final int[] values, final int length) {
        final int[] copy = new int[length];
        System.arraycopy(values, 0, copy, 0, length);
        return copy;
    }

    private static byte[] encode(final int value) {
        final byte[] bytes = new byte[ResidentDeltaPack7CodecV0.encodedLength(value)];
        ResidentDeltaPack7CodecV0.writeUnsignedInt(value, bytes, 0, bytes.length);
        return bytes;
    }

    private static int budgetForPayload(final int payloadBytes) {
        return STRUCTURAL_BYTES + payloadBytes;
    }
}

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;
import org.junit.jupiter.api.Test;

final class ResidentFieldTermKeyLookupAcceleratorTest {

    private static final int PAGE_TARGET_BYTES = 128;
    private static final int MAX_DOC = 1;
    private static final int FIELD_COUNT = 4;
    private static final int BODY_FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);

    @Test
    void defaultPolicyDisablesPartialHashAtFormerThresholdAndPreservesExactLookup() {
        final IndexFixture fixture = indexFixture(4096, ResidentFieldTermKeyLookupPolicy.DEFAULT);
        final ResidentEncodedPostingIndex index = fixture.index;
        final ResidentFieldTermKeyLookupRuntimeAccounting accounting =
                index.fieldTermKeyLookupRuntimeAccounting();

        assertFalse(index.fieldTermKeyLookupAcceleratedForTesting());
        assertEquals(0, index.fieldTermKeyLookupBucketPayloadBytesForTesting());
        assertFalse(accounting.fullHashLookupActive());
        assertFalse(accounting.partialHashLookupActive());
        assertEquals(0L, accounting.fullHashPersistentBytes());
        assertEquals(0, accounting.retainedRuntimeBytes());
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[0],
                fixture.termHashHighs[0],
                fixture.termHashLows[0]));
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[2047],
                fixture.termHashHighs[2047],
                fixture.termHashLows[2047]));
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[4095],
                fixture.termHashHighs[4095],
                fixture.termHashLows[4095]));
        assertEquals(-1, index.postingCountForFieldTermKey(
                fixture.fieldIds[4095],
                fixture.termHashHighs[4095],
                fixture.termHashLows[4095] + 1L));
    }

    @Test
    void explicitPartialPolicyEnablesAcceleratorAndPreservesExactLookup() {
        final IndexFixture fixture = indexFixture(4096, explicitPartialPolicy());
        final ResidentEncodedPostingIndex index = fixture.index;
        final ResidentFieldTermKeyLookupRuntimeAccounting accounting =
                index.fieldTermKeyLookupRuntimeAccounting();

        assertTrue(index.fieldTermKeyLookupAcceleratedForTesting());
        assertEquals(32 * 1024, index.fieldTermKeyLookupBucketPayloadBytesForTesting());
        assertFalse(accounting.fullHashLookupActive());
        assertEquals(0L, accounting.fullHashPersistentBytes());
        assertEquals(0, accounting.fullHashRuntimeBytes());
        assertTrue(accounting.partialHashLookupActive());
        assertEquals(32 * 1024, accounting.partialHashRuntimeBytes());
        assertEquals(32 * 1024, accounting.retainedRuntimeBytes());
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[0],
                fixture.termHashHighs[0],
                fixture.termHashLows[0]));
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[fixture.fieldIds.length - 1],
                fixture.termHashHighs[fixture.fieldIds.length - 1],
                fixture.termHashLows[fixture.fieldIds.length - 1]));
        assertEquals(-1, index.postingCountForFieldTermKey(
                fixture.fieldIds[4095],
                fixture.termHashHighs[4095],
                fixture.termHashLows[4095] + 1L));
    }

    @Test
    void smallTermTableFallsBackToSortedLookup() {
        final IndexFixture fixture = indexFixture(16, ResidentFieldTermKeyLookupPolicy.DEFAULT);
        final ResidentEncodedPostingIndex index = fixture.index;

        assertFalse(index.fieldTermKeyLookupAcceleratedForTesting());
        assertEquals(0, index.fieldTermKeyLookupBucketPayloadBytesForTesting());
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[7],
                fixture.termHashHighs[7],
                fixture.termHashLows[7]));
        assertEquals(-1, index.postingCountForFieldTermKey(
                fixture.fieldIds[7],
                fixture.termHashHighs[7],
                fixture.termHashLows[7] + 17L));
    }

    @Test
    void budgetExceededFallsBackToSortedLookup() {
        final ResidentFieldTermKeyLookupPolicy policy = new ResidentFieldTermKeyLookupPolicy(
                0,
                70,
                Integer.BYTES,
                1024,
                256);
        final IndexFixture fixture = indexFixture(32, policy);
        final ResidentEncodedPostingIndex index = fixture.index;

        assertFalse(index.fieldTermKeyLookupAcceleratedForTesting());
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[31],
                fixture.termHashHighs[31],
                fixture.termHashLows[31]));
    }

    @Test
    void rejectedPolicyDoesNotFallBackToDefaultAcceleratorAboveDefaultThreshold() {
        final ResidentFieldTermKeyLookupPolicy policy = new ResidentFieldTermKeyLookupPolicy(
                0,
                70,
                Integer.BYTES,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_BUCKET_COUNT,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_PROBE_COUNT);
        final IndexFixture fixture = indexFixture(4096, policy);
        final ResidentEncodedPostingIndex index = fixture.index;

        assertFalse(index.fieldTermKeyLookupAcceleratedForTesting());
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[4095],
                fixture.termHashHighs[4095],
                fixture.termHashLows[4095]));
    }

    @Test
    void impossibleCapacityFallsBackToSortedLookup() {
        final ResidentFieldTermKeyLookupPolicy policy = new ResidentFieldTermKeyLookupPolicy(
                0,
                70,
                1024,
                2,
                256);
        final IndexFixture fixture = indexFixture(8, policy);
        final ResidentEncodedPostingIndex index = fixture.index;

        assertFalse(index.fieldTermKeyLookupAcceleratedForTesting());
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[5],
                fixture.termHashHighs[5],
                fixture.termHashLows[5]));
    }

    @Test
    void acceleratorResolvesCollidingBucketsByProbingAndAuthoritativeValidation() {
        final ResidentFieldTermKeyLookupPolicy policy = new ResidentFieldTermKeyLookupPolicy(
                0,
                90,
                1024,
                16,
                16);
        final int bucketCount = policy.bucketCountForTermCount(4);
        final int[] fieldIds = new int[] {3, 3, 3, 3};
        final long[] highs = new long[] {17L, 17L, 17L, 17L};
        final long[] lows = fourLowsForSameBucket(3, 17L, bucketCount);

        final ResidentFieldTermKeyLookupAccelerator accelerator =
                ResidentFieldTermKeyLookupAccelerator.buildOrNull(policy, fieldIds, highs, lows);

        assertNotNull(accelerator);
        for (int index = 0; index < fieldIds.length; index++) {
            assertEquals(index, accelerator.lookup(
                    fieldIds[index],
                    highs[index],
                    lows[index],
                    fieldIds,
                    highs,
                    lows));
        }
        assertEquals(-1, accelerator.lookup(3, 17L, lows[3] + 1L, fieldIds, highs, lows));
    }

    @Test
    void directPartialHashConstructionPreservesLookupWithoutTemporaryFiles() {
        final ResidentFieldTermKeyLookupPolicy policy = new ResidentFieldTermKeyLookupPolicy(
                0,
                70,
                4096,
                1024,
                256);
        final IndexFixture fixture = indexFixture(128, policy);

        final ResidentFieldTermKeyLookupAccelerator accelerator = ResidentFieldTermKeyLookupAccelerator.buildOrNull(
                policy,
                fixture.fieldIds,
                fixture.termHashHighs,
                fixture.termHashLows);

        assertNotNull(accelerator);
        for (int termIndex = 0; termIndex < fixture.fieldIds.length; termIndex++) {
            assertEquals(termIndex, accelerator.lookup(
                    fixture.fieldIds[termIndex],
                    fixture.termHashHighs[termIndex],
                    fixture.termHashLows[termIndex],
                    fixture.fieldIds,
                    fixture.termHashHighs,
                    fixture.termHashLows));
        }
    }

    @Test
    void directPartialHashConstructionResolvesLinearCollisions() {
        final ResidentFieldTermKeyLookupPolicy policy = fixedSixteenBucketPolicy();
        final int[] fieldIds = repeatedFieldIds(8);
        final long[] highs = repeatedHighs(8, 17L);
        final long[] lows = lowsForBuckets(3, 17L, 16, new int[] {5, 5, 6, 10, 11, 12, 13, 14});

        final ResidentFieldTermKeyLookupAccelerator accelerator =
                ResidentFieldTermKeyLookupAccelerator.buildOrNull(policy, fieldIds, highs, lows);

        assertNotNull(accelerator);
        assertEquals(0, accelerator.termIndexAtBucketForTesting(5));
        assertEquals(1, accelerator.termIndexAtBucketForTesting(6));
        assertEquals(2, accelerator.termIndexAtBucketForTesting(7));
    }

    @Test
    void directPartialHashConstructionKeepsWrappedOverflowReachable() {
        final ResidentFieldTermKeyLookupPolicy policy = fixedSixteenBucketPolicy();
        final int[] fieldIds = repeatedFieldIds(8);
        final long[] highs = repeatedHighs(8, 19L);
        final long[] lows = lowsForBuckets(3, 19L, 16, new int[] {14, 14, 14, 4, 5, 6, 7, 8});

        final ResidentFieldTermKeyLookupAccelerator accelerator =
                ResidentFieldTermKeyLookupAccelerator.buildOrNull(policy, fieldIds, highs, lows);

        assertNotNull(accelerator);
        assertEquals(2, accelerator.termIndexAtBucketForTesting(0));
        assertEquals(0, accelerator.termIndexAtBucketForTesting(14));
        assertEquals(1, accelerator.termIndexAtBucketForTesting(15));
        assertEquals(2, accelerator.lookup(3, 19L, lows[2], fieldIds, highs, lows));
    }

    @Test
    void lookupMissStopsAtBoundedProbeLimit() {
        final ResidentFieldTermKeyLookupPolicy policy = new ResidentFieldTermKeyLookupPolicy(
                0,
                90,
                1024,
                16,
                4);
        final int bucketCount = policy.bucketCountForTermCount(4);
        final int[] fieldIds = new int[] {3, 3, 3, 3};
        final long[] highs = new long[] {17L, 17L, 17L, 17L};
        final long[] lows = fourLowsForSameBucket(3, 17L, bucketCount);
        final ResidentFieldTermKeyLookupAccelerator accelerator =
                ResidentFieldTermKeyLookupAccelerator.buildOrNull(policy, fieldIds, highs, lows);

        assertNotNull(accelerator);
        assertEquals(-1, accelerator.lookup(3, 17L, nextLowForBucket(3, 17L, bucketCount, lows), fieldIds, highs, lows));
    }

    @Test
    void duplicateAuthoritativeKeysFailClosedDuringAcceleratorValidation() {
        final ResidentFieldTermKeyLookupPolicy policy = new ResidentFieldTermKeyLookupPolicy(
                0,
                90,
                1024,
                16,
                16);
        final int[] fieldIds = new int[] {1, 1};
        final long[] highs = new long[] {2L, 2L};
        final long[] lows = new long[] {3L, 3L};

        assertThrows(IllegalStateException.class, () ->
                ResidentFieldTermKeyLookupAccelerator.buildOrNull(policy, fieldIds, highs, lows));
    }

    @Test
    void acceptedTermCursorResetUsesIdenticalLookupSemanticsWhenAccelerated() {
        final IndexFixture fixture = indexFixture(4096, explicitPartialPolicy());
        final ResidentEncodedPostingIndex index = fixture.index;
        final PostingCursor cursor = index.reusableCursor();

        assertTrue(index.resetCursor(
                cursor,
                fixture.fieldIds[1234],
                fixture.termHashHighs[1234],
                fixture.termHashLows[1234]));
        assertDecoded(cursor, new int[] {0}, new int[] {1});

        assertFalse(index.resetCursor(
                cursor,
                fixture.fieldIds[1234],
                fixture.termHashHighs[1234],
                fixture.termHashLows[1234] + 5L));
        assertDecoded(cursor, new int[0], new int[0]);
    }

    @Test
    void defaultProductionBuildPathUsesSortedFallbackAndExactSearchRemainsCorrect() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final ResidentBarrel barrel = thresholdResidentBarrel(hash);
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel);
        final ResidentExactSearcher searcher = new ResidentExactSearcher(32);

        assertFalse(index.fieldTermKeyLookupAcceleratedForTesting());
        final SearchResult hitResult = searcher.search(
                searchRequest(termKey(hash, "z2term2048")),
                List.of(new ResidentBarrelReader(17L, barrel)));
        assertEquals(1L, hitResult.totalHits());
        assertEquals(1, hitResult.hits().size());
        assertEquals(17L, hitResult.hits().get(0).barrelId());
        assertEquals(0, hitResult.hits().get(0).localDocId());

        final SearchResult missResult = searcher.search(
                searchRequest(termKey(hash, "z2term-missing")),
                List.of(new ResidentBarrelReader(17L, barrel)));
        assertEquals(0L, missResult.totalHits());
        assertTrue(missResult.hits().isEmpty());
    }

    @Test
    void g5PersistentEvidenceFactoryUsesDefaultSortedFallbackAndPreservesLookup() {
        final IndexFixture fixture = g5PersistentFactoryIndexFixture(
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MINIMUM_TERM_COUNT);
        final ResidentEncodedPostingIndex index = fixture.index;

        assertFalse(index.fieldTermKeyLookupAcceleratedForTesting());
        assertEquals(1, index.postingCountForFieldTermKey(
                fixture.fieldIds[2048],
                fixture.termHashHighs[2048],
                fixture.termHashLows[2048]));
        assertEquals(-1, index.postingCountForFieldTermKey(
                fixture.fieldIds[2048],
                fixture.termHashHighs[2048],
                fixture.termHashLows[2048] ^ 0x51ed_2f52_4d5a_9e3bL));
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void immutableAcceleratorSupportsConcurrentReaders() throws Exception {
        final IndexFixture fixture = indexFixture(4096, explicitPartialPolicy());
        final ResidentEncodedPostingIndex index = fixture.index;
        final ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            final List<Callable<Long>> tasks = new ArrayList<>();
            for (int taskIndex = 0; taskIndex < 4; taskIndex++) {
                final int offset = taskIndex;
                tasks.add(() -> checksumLookups(index, fixture, offset));
            }
            final List<Future<Long>> futures = executor.invokeAll(tasks);
            for (int taskIndex = 0; taskIndex < futures.size(); taskIndex++) {
                assertEquals(checksumLookups(index, fixture, taskIndex), value(futures.get(taskIndex)));
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void policyValidatesBoundsAndAccountsBucketPayloadBytes() {
        final ResidentFieldTermKeyLookupPolicy policy = ResidentFieldTermKeyLookupPolicy.DEFAULT;

        assertEquals(0, policy.bucketCountForTermCount(4096));
        assertEquals(8192, explicitPartialPolicy().bucketCountForTermCount(4096));
        assertEquals(32 * 1024, policy.bucketPayloadBytes(8192));
        assertThrows(IllegalArgumentException.class, () ->
                new ResidentFieldTermKeyLookupPolicy(-1, 70, 1024, 16, 16));
        assertThrows(IllegalArgumentException.class, () ->
                new ResidentFieldTermKeyLookupPolicy(0, 100, 1024, 16, 16));
        assertThrows(IllegalArgumentException.class, () ->
                new ResidentFieldTermKeyLookupPolicy(0, 70, -1, 16, 16));
        assertThrows(IllegalArgumentException.class, () ->
                new ResidentFieldTermKeyLookupPolicy(0, 70, 1024, 1, 16));
        assertThrows(IllegalArgumentException.class, () ->
                new ResidentFieldTermKeyLookupPolicy(0, 70, 1024, 16, 0));
    }

    private static ResidentFieldTermKeyLookupPolicy fixedSixteenBucketPolicy() {
        return new ResidentFieldTermKeyLookupPolicy(
                0,
                70,
                64,
                16,
                16);
    }

    private static ResidentFieldTermKeyLookupPolicy explicitPartialPolicy() {
        return new ResidentFieldTermKeyLookupPolicy(
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MINIMUM_TERM_COUNT,
                65_536,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_LOAD_FACTOR_PERCENT,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_BUCKET_PAYLOAD_BYTES,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_BUCKET_COUNT,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_PROBE_COUNT);
    }

    private static int[] repeatedFieldIds(final int count) {
        final int[] fieldIds = new int[count];
        Arrays.fill(fieldIds, 3);
        return fieldIds;
    }

    private static long[] repeatedHighs(final int count, final long high) {
        final long[] highs = new long[count];
        Arrays.fill(highs, high);
        return highs;
    }

    private static long[] lowsForBuckets(
            final int fieldId,
            final long high,
            final int bucketCount,
            final int[] buckets) {
        final long[] lows = new long[buckets.length];
        long candidate = 0L;
        for (int index = 0; index < buckets.length; index++) {
            candidate = lowForBucket(fieldId, high, bucketCount, buckets[index], candidate);
            lows[index] = candidate;
            candidate++;
        }
        return lows;
    }

    private static long lowForBucket(
            final int fieldId,
            final long high,
            final int bucketCount,
            final int bucket,
            final long after) {
        long candidate = after;
        while (true) {
            if (bucket(fieldId, high, candidate, bucketCount) == bucket) {
                return candidate;
            }
            candidate++;
        }
    }

    private static long checksumLookups(
            final ResidentEncodedPostingIndex index,
            final IndexFixture fixture,
            final int offset) {
        long checksum = 0L;
        for (int probe = offset; probe < fixture.fieldIds.length; probe += 17) {
            checksum += index.postingCountForFieldTermKey(
                    fixture.fieldIds[probe],
                    fixture.termHashHighs[probe],
                    fixture.termHashLows[probe]);
        }
        return checksum;
    }

    private static long value(final Future<Long> future) throws InterruptedException, ExecutionException {
        return future.get();
    }

    private static IndexFixture indexFixture(
            final int termCount,
            final ResidentFieldTermKeyLookupPolicy policy) {
        final int[] fieldIds = new int[termCount];
        final long[] highs = new long[termCount];
        final long[] lows = new long[termCount];
        final int[] starts = new int[termCount + 1];
        final int[] localDocIds = new int[termCount];
        final int[] frequencies = new int[termCount];
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            fieldIds[termIndex] = (termIndex * FIELD_COUNT) / termCount;
            highs[termIndex] = termIndex % (termCount / FIELD_COUNT);
            lows[termIndex] = ((long) fieldIds[termIndex] << 32) ^ termIndex;
            starts[termIndex] = termIndex;
            localDocIds[termIndex] = 0;
            frequencies[termIndex] = 1;
        }
        starts[termCount] = termCount;
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromSortedEvidence(
                PAGE_TARGET_BYTES,
                MAX_DOC,
                fieldIds,
                highs,
                lows,
                starts,
                localDocIds,
                frequencies,
                policy);
        return new IndexFixture(index, fieldIds, highs, lows);
    }

    private static IndexFixture g5PersistentFactoryIndexFixture(final int termCount) {
        final int[] fieldIds = new int[termCount];
        final long[] highs = new long[termCount];
        final long[] lows = new long[termCount];
        final int[] firstPageIndexes = new int[termCount];
        final int[] pageCounts = new int[termCount];
        final int[] postingCounts = new int[termCount];
        final int[] pagePayloadOffsets = new int[termCount];
        final int[] pagePayloadLengths = new int[termCount];
        final int[] pagePostingCounts = new int[termCount];
        final int[] pageFirstLocalDocIds = new int[termCount];
        final int[] pageLastLocalDocIds = new int[termCount];
        final int[] starts = new int[termCount + 1];
        final int[] localDocIds = new int[termCount];
        final int[] frequencies = new int[termCount];
        final int[] positionRecordOffsets = new int[termCount];
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            fieldIds[termIndex] = (termIndex * FIELD_COUNT) / termCount;
            highs[termIndex] = termIndex % (termCount / FIELD_COUNT);
            lows[termIndex] = ((long) fieldIds[termIndex] << 32) ^ termIndex;
            firstPageIndexes[termIndex] = termIndex;
            pageCounts[termIndex] = 1;
            postingCounts[termIndex] = 1;
            pagePostingCounts[termIndex] = 1;
            starts[termIndex] = termIndex;
            localDocIds[termIndex] = 0;
            frequencies[termIndex] = 1;
            positionRecordOffsets[termIndex] = -1;
        }
        starts[termCount] = termCount;
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.fromG5PersistentEvidence(
                PAGE_TARGET_BYTES,
                MAX_DOC,
                fieldIds,
                highs,
                lows,
                firstPageIndexes,
                pageCounts,
                postingCounts,
                pagePayloadOffsets,
                pagePayloadLengths,
                pagePostingCounts,
                pageFirstLocalDocIds,
                pageLastLocalDocIds,
                new int[] {0},
                new int[] {0},
                new byte[0],
                starts,
                localDocIds,
                frequencies,
                positionRecordOffsets,
                ResidentDocumentIdentityIndex.empty(MAX_DOC),
                ResidentDocumentMetadataIndex.empty(MAX_DOC),
                ResidentCanonicalTermEvidence.EMPTY,
                ResidentFieldLengthEvidence.unavailable(MAX_DOC));
        return new IndexFixture(index, fieldIds, highs, lows);
    }

    private static ResidentBarrel thresholdResidentBarrel(final Fnv1aTermHashFunction hash) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(
                1,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MINIMUM_TERM_COUNT,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MINIMUM_TERM_COUNT));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan(),
                hash,
                IngestProfile.defaultProfile());
        assertEquals(BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-0", termsDocument(
                        ResidentFieldTermKeyLookupPolicy.DEFAULT_MINIMUM_TERM_COUNT)))).status());
        return assembler.seal();
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                "body",
                BODY_FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static SearchRequest searchRequest(final FieldTermKey key) {
        return new SearchRequest(new ExactTermQuery(key), 10);
    }

    private static FieldTermKey termKey(final Fnv1aTermHashFunction hash, final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = hash.hash(ANALYZER_ID, bytes, 0, bytes.length);
        return FieldTermKey.of(BODY_FIELD_ID, termHash);
    }

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField("body", body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static String termsDocument(final int termCount) {
        final StringBuilder builder = new StringBuilder(termCount * 11);
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            if (termIndex != 0) {
                builder.append(' ');
            }
            builder.append("z2term").append(termIndex);
        }
        return builder.toString();
    }

    private static long[] fourLowsForSameBucket(
            final int fieldId,
            final long high,
            final int bucketCount) {
        final long[] lows = new long[4];
        final boolean[] assigned = new boolean[4];
        int selectedBucket = -1;
        int selectedCount = 0;
        long candidate = 0L;
        while (selectedCount < lows.length) {
            final int bucket = bucket(fieldId, high, candidate, bucketCount);
            if (selectedBucket < 0 || bucket == selectedBucket) {
                selectedBucket = bucket;
                lows[selectedCount] = candidate;
                assigned[selectedCount] = true;
                selectedCount++;
            }
            candidate++;
        }
        for (final boolean assignedValue : assigned) {
            assertTrue(assignedValue);
        }
        return lows;
    }

    private static long nextLowForBucket(
            final int fieldId,
            final long high,
            final int bucketCount,
            final long[] excludedLows) {
        final int targetBucket = bucket(fieldId, high, excludedLows[0], bucketCount);
        long candidate = excludedLows[excludedLows.length - 1] + 1L;
        while (true) {
            if (bucket(fieldId, high, candidate, bucketCount) == targetBucket
                    && !contains(excludedLows, candidate)) {
                return candidate;
            }
            candidate++;
        }
    }

    private static boolean contains(final long[] values, final long candidate) {
        for (final long value : values) {
            if (value == candidate) {
                return true;
            }
        }
        return false;
    }

    private static int bucket(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int bucketCount) {
        return ResidentFieldTermKeyLookupAccelerator.bucketForTesting(
                fieldId,
                termHashHigh,
                termHashLow,
                bucketCount);
    }

    private static void assertDecoded(
            final PostingCursor cursor,
            final int[] expectedLocalDocIds,
            final int[] expectedFrequencies) {
        final int[] localDocIds = new int[1];
        final int[] frequencies = new int[1];
        int count = 0;
        int decoded = cursor.decodeNext(localDocIds, frequencies);
        while (decoded > 0) {
            assertTrue(count < expectedLocalDocIds.length);
            assertEquals(expectedLocalDocIds[count], localDocIds[0]);
            assertEquals(expectedFrequencies[count], frequencies[0]);
            count++;
            decoded = cursor.decodeNext(localDocIds, frequencies);
        }
        assertEquals(expectedLocalDocIds.length, count);
    }

    private record IndexFixture(
            ResidentEncodedPostingIndex index,
            int[] fieldIds,
            long[] termHashHighs,
            long[] termHashLows) {
    }
}

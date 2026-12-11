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

package org.egothor.kernel.resident.internal.persistence;

import java.util.concurrent.TimeUnit;
import org.egothor.kernel.resident.ResidentLiveDocsRepresentationPolicy;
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
import org.openjdk.jmh.annotations.Warmup;

/**
 * Attribution benchmarks for B6 representation-specific liveDocs query filtering.
 *
 * <p>The benchmark feeds the same ordered posting batch through all-live, Pack7 deleted-list, and
 * live-bitset runtime views. The benchmark isolates batch liveDocs enforcement mechanics and does
 * not include posting decode, scoring, or result materialization.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentLiveDocsRepresentationBenchmark {

    /** Measures all-live batch filtering overhead. */
    @Benchmark
    public long filterAllLiveBatch(final LiveDocsRepresentationState state) {
        state.sink.reset();
        return state.allLive.offerLiveBatch(0L, state.localDocIds, state.frequencies, state.batchCount, state.sink)
                + state.sink.checksum();
    }

    /** Measures Pack7 deleted-list batch filtering with a decoded primitive deleted-id list. */
    @Benchmark
    public long filterPack7DeletedListBatch(final LiveDocsRepresentationState state) {
        state.sink.reset();
        return state.pack7DeletedList.offerLiveBatch(
                        0L,
                        state.localDocIds,
                        state.frequencies,
                        state.batchCount,
                        state.sink)
                + state.sink.checksum();
    }

    /** Measures live-bitset batch filtering. */
    @Benchmark
    public long filterLiveBitsetBatch(final LiveDocsRepresentationState state) {
        state.sink.reset();
        return state.liveBitset.offerLiveBatch(
                        0L,
                        state.localDocIds,
                        state.frequencies,
                        state.batchCount,
                        state.sink)
                + state.sink.checksum();
    }

    /** Measures the policy predicate that chooses Pack7 versus bitset without writing files. */
    @Benchmark
    public boolean selectPack7PolicyDecision(final PolicySelectionState state) {
        return state.policy.allowsDecodedDeletedList(state.deletedCount)
                && state.policy.prefersPack7(state.encodedPack7Bytes, state.bitsetBytes);
    }

    /** Trial-scoped liveDocs representation fixture. */
    @State(Scope.Thread)
    public static class LiveDocsRepresentationState {

        /** Batch size and maxDoc used by the benchmark fixture. */
        @Param({"64", "1024"})
        public int batchCount;

        /** First local document id in the measured batch. */
        @Param({"0", "524288"})
        public int firstLocalDocId;

        /** Deleted-doc stride used to compare Pack7 and bitset query filtering by deleted ratio. */
        @Param({"2", "8", "32"})
        public int deletedStride;

        private int[] localDocIds;
        private int[] frequencies;
        private ResidentPersistentLiveDocs allLive;
        private ResidentPersistentLiveDocs pack7DeletedList;
        private ResidentPersistentLiveDocs liveBitset;
        private CountingSink sink;

        /** Builds deterministic posting and liveDocs fixtures. */
        @Setup(Level.Trial)
        public void setup() {
            this.localDocIds = new int[this.batchCount];
            this.frequencies = new int[this.batchCount];
            for (int index = 0; index < this.batchCount; index++) {
                this.localDocIds[index] = this.firstLocalDocId + index;
                this.frequencies[index] = 1;
            }
            final int maxDoc = this.firstLocalDocId + this.batchCount;
            this.allLive = ResidentPersistentLiveDocs.allLive(maxDoc);
            final int[] deletedDocIds =
                    ResidentPersistentInternalBenchmarkData.deletedDocIds(maxDoc, this.deletedStride);
            this.pack7DeletedList = ResidentPersistentLiveDocs.deletedDocIdList(maxDoc, deletedDocIds);
            this.liveBitset = bitsetLiveDocs(maxDoc, deletedDocIds);
            this.sink = new CountingSink();
        }
    }

    /** Trial-scoped state for representation policy decision cost. */
    @State(Scope.Thread)
    public static class PolicySelectionState {

        /** Maximum local document count represented by the policy decision. */
        @Param({"256", "4096", "65536"})
        public int maxDoc;

        /** Deleted-doc stride controlling deleted ratio. */
        @Param({"2", "8", "32"})
        public int deletedStride;

        /** Maximum Pack7-to-bitset payload percentage accepted by the policy. */
        @Param({"25", "50", "100"})
        public int maxPack7ToBitsetSizePercent;

        private ResidentLiveDocsRepresentationPolicy policy;
        private int deletedCount;
        private int encodedPack7Bytes;
        private long bitsetBytes;

        /** Computes deterministic policy inputs outside the measured method. */
        @Setup(Level.Trial)
        public void setup() {
            final int[] deletedDocIds =
                    ResidentPersistentInternalBenchmarkData.deletedDocIds(this.maxDoc, this.deletedStride);
            this.deletedCount = deletedDocIds.length;
            this.encodedPack7Bytes = ResidentPersistentLiveDocs.encodedDeletedDocIdListLength(deletedDocIds);
            this.bitsetBytes = ResidentPersistentLiveDocs.wordCount(this.maxDoc) * (long) Long.BYTES;
            this.policy = new ResidentLiveDocsRepresentationPolicy(
                    true,
                    Math.max(1, this.deletedCount),
                    Math.max(1L, this.deletedCount * (long) Integer.BYTES),
                    Math.max(1L, this.encodedPack7Bytes),
                    this.maxPack7ToBitsetSizePercent);
        }
    }

    private static ResidentPersistentLiveDocs bitsetLiveDocs(final int maxDoc, final int[] deletedDocIds) {
        final long[] words = new long[ResidentPersistentLiveDocs.wordCount(maxDoc)];
        for (int index = 0; index < words.length; index++) {
            words[index] = -1L;
        }
        words[words.length - 1] &= ResidentPersistentLiveDocs.tailMask(maxDoc);
        for (final int deletedDocId : deletedDocIds) {
            words[deletedDocId >>> 6] &= ~(1L << (deletedDocId & 63));
        }
        return ResidentPersistentLiveDocs.bitSet(maxDoc, words);
    }

    private static final class CountingSink implements ResidentLiveDocsHitSink {

        private long checksum;

        @Override
        public void acceptLiveHit(final long barrelId, final int localDocId, final int frequency) {
            this.checksum += barrelId + localDocId + frequency;
        }

        private void reset() {
            this.checksum = 0L;
        }

        private long checksum() {
            return this.checksum;
        }
    }
}

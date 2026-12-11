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

import java.util.concurrent.TimeUnit;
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
 * JMH benchmarks for resident M2 liveDocs checks, copy-on-write mutation, and freeze cost.
 *
 * <p>Scan methods are steady-state internal evidence over prebuilt fixtures. Copy-on-write,
 * repeated delete, and freeze methods intentionally measure liveDocs construction and mutation
 * mechanics. Synthetic sparse and clustered patterns are included because array scans can
 * otherwise overstate branch predictability.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentLiveDocsBenchmark {

    /** Measures steady-state all-live checks over deterministic local document ids. */
    @Benchmark
    public long allLiveIsLiveScan(final LiveDocsState state) {
        long checksum = 0L;
        for (int localDocId : state.localDocIds) {
            if (state.allLiveDocs.isLive(localDocId)) {
                checksum++;
            }
        }
        return checksum;
    }

    /** Measures steady-state bitset-backed live checks over deterministic local document ids. */
    @Benchmark
    public long bitSetIsLiveScan(final LiveDocsState state) {
        long checksum = 0L;
        for (int localDocId : state.localDocIds) {
            if (state.bitSetLiveDocs.isLive(localDocId)) {
                checksum++;
            }
        }
        return checksum;
    }

    /** Measures copy-on-write from all-live state plus deterministic delete application. */
    @Benchmark
    public int copyOnWriteFromAllLiveAndDelete(final LiveDocsState state) {
        final ResidentBitSetLiveDocs.MutableCopy mutable = ResidentBitSetLiveDocs.mutableCopyOf(state.allLiveDocs);
        ResidentLifecycleBenchmarkData.applyDeletes(mutable, state.deleteIds);
        return mutable.liveCount();
    }

    /** Measures copy-on-write from bitset state plus effective deterministic delete application. */
    @Benchmark
    public int copyOnWriteFromBitSetAndDelete(final LiveDocsState state) {
        final ResidentBitSetLiveDocs.MutableCopy mutable = ResidentBitSetLiveDocs.mutableCopyOf(state.bitSetLiveDocs);
        ResidentLifecycleBenchmarkData.applyDeletes(mutable, state.deleteIds);
        final int expectedLiveCount = state.bitSetLiveDocs.liveCount() - state.deleteIds.length;
        if (mutable.liveCount() != expectedLiveCount) {
            throw new IllegalStateException("Unexpected live count after effective bitset deletes.");
        }
        return mutable.liveCount();
    }

    /** Measures repeated idempotent deletes against the same local document id. */
    @Benchmark
    public int repeatedIdempotentDeletes(final LiveDocsState state) {
        final ResidentBitSetLiveDocs.MutableCopy mutable = ResidentBitSetLiveDocs.mutableCopyOf(state.allLiveDocs);
        final int localDocId = state.deleteIds[0];
        for (int repeat = 0; repeat < state.repeatDeleteCount; repeat++) {
            mutable.delete(localDocId);
        }
        return mutable.liveCount();
    }

    /** Measures freezing a mutable liveDocs copy into an immutable generation-owned view. */
    @Benchmark
    public ResidentBitSetLiveDocs freezeMutableLiveDocs(final LiveDocsState state) {
        final ResidentBitSetLiveDocs.MutableCopy mutable = ResidentBitSetLiveDocs.mutableCopyOf(state.bitSetLiveDocs);
        return mutable.freeze();
    }

    /** Trial-scoped deterministic liveDocs fixture. */
    @State(Scope.Thread)
    public static class LiveDocsState {

        /** Number of local document ids represented by the liveDocs view. */
        @Param({"1024", "16384"})
        public int maxDoc;

        /** Fraction of ids selected by mutation-oriented methods. */
        @Param({"0.01", "0.25"})
        public double deleteDensity;

        /** Delete id distribution used by mutation methods and bitset fixture construction. */
        @Param({"SPARSE", "CLUSTERED"})
        public String deletePattern;

        /** Number of idempotent delete attempts against one already-deleted id. */
        @Param({"1", "16", "128"})
        public int repeatDeleteCount;

        private int[] localDocIds;
        private int[] deleteIds;
        private int[] preDeletedIds;
        private ResidentAllLiveDocs allLiveDocs;
        private ResidentBitSetLiveDocs bitSetLiveDocs;

        /** Builds deterministic arrays and liveDocs fixtures once per parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            this.localDocIds = new int[this.maxDoc];
            for (int localDocId = 0; localDocId < this.maxDoc; localDocId++) {
                this.localDocIds[localDocId] = localDocId;
            }
            final int splitDocId = this.maxDoc >>> 1;
            this.preDeletedIds = ResidentLifecycleBenchmarkData.deleteIdsInRange(
                    this.maxDoc,
                    this.deleteDensity,
                    this.deletePattern,
                    0,
                    splitDocId);
            this.deleteIds = ResidentLifecycleBenchmarkData.deleteIdsInRange(
                    this.maxDoc,
                    this.deleteDensity,
                    this.deletePattern,
                    splitDocId,
                    this.maxDoc);
            this.allLiveDocs = new ResidentAllLiveDocs(this.maxDoc);
            final ResidentBitSetLiveDocs.MutableCopy mutable = ResidentBitSetLiveDocs.mutableCopyOf(this.allLiveDocs);
            ResidentLifecycleBenchmarkData.applyDeletes(mutable, this.preDeletedIds);
            this.bitSetLiveDocs = mutable.freeze();
        }
    }
}

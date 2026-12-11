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

import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.ingest.ResidentBarrel;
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
 * Steady-state internal benchmarks for exact lookup over encoded resident posting directories.
 *
 * <p>The hit-without-payload-scan method deliberately performs only fixed-width directory lookup.
 * It does not decode posting payload bytes and therefore represents directory-first exact lookup
 * evidence, not posting decode evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentEncodedPostingLookupBenchmark {

    /**
     * Measures exact directory lookup for present keys.
     *
     * @param state deterministic lookup fixture
     * @return non-negative term index
     */
    @Benchmark
    public int lookupHit(final LookupState state) {
        return state.index.lookupTermIndex(state.nextHitKey());
    }

    /**
     * Measures exact directory lookup for absent keys.
     *
     * @param state deterministic lookup fixture
     * @return {@code -1} for a miss
     */
    @Benchmark
    public int lookupMiss(final LookupState state) {
        return state.index.lookupTermIndex(state.nextMissKey());
    }

    /**
     * Measures lookup for packed small terms under the current compact resident layout.
     *
     * @param state deterministic lookup fixture
     * @return non-negative term index
     */
    @Benchmark
    public int lookupPackedSmallTerm(final LookupState state) {
        return state.index.lookupTermIndex(state.smallTermKey);
    }

    /**
     * Measures lookup and cursor construction for a large term that may span multiple slices.
     *
     * @param state deterministic lookup fixture
     * @return cursor over the large term posting list
     */
    @Benchmark
    public PostingCursor lookupLargeTermAcrossSlices(final LookupState state) {
        return state.index.cursor(state.largeTermKey);
    }

    /**
     * Measures proof-oriented directory lookup without payload decode or descriptor materialization.
     *
     * @param state deterministic lookup fixture
     * @return compact checksum proving the key resolved without decoding payloads
     */
    @Benchmark
    public long lookupHitWithoutPayloadScan(final LookupState state) {
        final int termIndex = state.index.lookupTermIndex(state.hitKeys[0]);
        return ((long) termIndex << Integer.SIZE)
                ^ state.index.termHashHigh(termIndex)
                ^ state.index.termHashLow(termIndex);
    }

    /**
     * Measures a deterministic mixed hit/miss exact lookup schedule controlled by
     * {@code lookupHitMissRatio}.
     *
     * @param state deterministic lookup fixture
     * @return lookup checksum over hit and miss term indexes
     */
    @Benchmark
    public long lookupByHitMissRatio(final LookupState state) {
        long checksum = 0L;
        for (FieldTermKey key : state.lookupSchedule) {
            checksum += state.index.lookupTermIndex(key);
        }
        return checksum;
    }

    /**
     * Benchmark state for exact encoded lookup methods.
     */
    @State(Scope.Thread)
    public static class LookupState {

        /** Number of deterministic generated structural field-term keys. */
        @Param({"64", "512"})
        public int termCount;

        /** Baseline postings per normal term. */
        @Param({"16", "128"})
        public int postingsPerTerm;

        /** Compact resident physical page target in bytes. */
        @Param({"64", "256"})
        public int physicalPageSize;

        /** Percentage of terms using the small-term posting count profile. */
        @Param({"25"})
        public int smallTermRatio;

        /** Percentage of terms using the large-term posting count profile. */
        @Param({"10"})
        public int largeTermRatio;

        /** Percentage of rotating lookup keys that are hits. */
        @Param({"90"})
        public int lookupHitMissRatio;

        private ResidentEncodedPostingIndex index;
        private FieldTermKey[] hitKeys;
        private FieldTermKey[] missKeys;
        private FieldTermKey smallTermKey;
        private FieldTermKey largeTermKey;
        private FieldTermKey[] lookupSchedule;
        private int hitCursor;
        private int missCursor;

        /** Builds the encoded resident index and precomputes hit and miss keys. */
        @Setup(Level.Trial)
        public void setup() {
            final ResidentBarrel barrel = ResidentEncodedBenchmarkData.buildBarrel(
                    this.termCount,
                    this.postingsPerTerm,
                    this.smallTermRatio,
                    this.largeTermRatio,
                    ResidentEncodedBenchmarkData.GAP_MIXED,
                    ResidentEncodedBenchmarkData.FREQ_SMALL_REPEATED);
            this.index = ResidentEncodedPostingIndex.build(barrel, this.physicalPageSize);
            final int keyCount = 16;
            this.hitKeys = new FieldTermKey[keyCount];
            this.missKeys = new FieldTermKey[keyCount];
            for (int index = 0; index < keyCount; index++) {
                this.hitKeys[index] = ResidentEncodedBenchmarkData.key(index % this.termCount);
                this.missKeys[index] = ResidentEncodedBenchmarkData.key(this.termCount + 1000 + index);
            }
            this.smallTermKey = ResidentEncodedBenchmarkData.key(
                    ResidentEncodedBenchmarkData.smallTermIndex(this.termCount, this.smallTermRatio));
            this.largeTermKey = ResidentEncodedBenchmarkData.key(
                    ResidentEncodedBenchmarkData.largeTermIndex(this.termCount, this.largeTermRatio));
            if (this.index.lookupTermIndex(this.smallTermKey) < 0 || this.index.lookupTermIndex(this.largeTermKey) < 0) {
                throw new IllegalStateException("Benchmark fixture failed to create required lookup terms.");
            }
            this.lookupSchedule = mixedLookupSchedule(this.hitKeys, this.missKeys, this.lookupHitMissRatio);
        }

        FieldTermKey nextHitKey() {
            final FieldTermKey key = this.hitKeys[this.hitCursor];
            this.hitCursor = (this.hitCursor + 1) & (this.hitKeys.length - 1);
            return key;
        }

        FieldTermKey nextMissKey() {
            final FieldTermKey key = this.missKeys[this.missCursor];
            this.missCursor = (this.missCursor + 1) & (this.missKeys.length - 1);
            return key;
        }

        private static FieldTermKey[] mixedLookupSchedule(
                final FieldTermKey[] hitKeys,
                final FieldTermKey[] missKeys,
                final int hitRatio) {
            if (hitRatio < 0 || hitRatio > 100) {
                throw new IllegalArgumentException("lookupHitMissRatio must be in the range [0, 100]: " + hitRatio);
            }
            final FieldTermKey[] schedule = new FieldTermKey[100];
            int hitIndex = 0;
            int missIndex = 0;
            for (int index = 0; index < schedule.length; index++) {
                if (index < hitRatio) {
                    schedule[index] = hitKeys[hitIndex];
                    hitIndex = (hitIndex + 1) & (hitKeys.length - 1);
                } else {
                    schedule[index] = missKeys[missIndex];
                    missIndex = (missIndex + 1) & (missKeys.length - 1);
                }
            }
            return schedule;
        }
    }
}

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
 * Steady-state internal comparison benchmarks for encoded resident postings and the preserved
 * resident array-slice baseline.
 *
 * <p>Both paths are built from the same deterministic resident barrel and are validated to decode
 * equivalent logical postings before measurement. The array path is only an in-memory resident
 * baseline; it is not the target persistent posting layout.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentEncodedVsArrayPostingBenchmark {

    /**
     * Measures encoded lookup and decode for a present key.
     *
     * @param state deterministic comparison fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long encodedLookupDecodeHit(final ComparisonState state) {
        return state.decodeEncoded(state.hitKey);
    }

    /**
     * Measures array-slice lookup and decode for a present key.
     *
     * @param state deterministic comparison fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long arrayLookupDecodeHit(final ComparisonState state) {
        return state.decodeArray(state.hitTermOrdinal);
    }

    /**
     * Measures encoded exact miss lookup.
     *
     * @param state deterministic comparison fixture
     * @return miss term index
     */
    @Benchmark
    public int encodedLookupMiss(final ComparisonState state) {
        return state.encodedIndex.lookupTermIndex(state.missKey);
    }

    /**
     * Measures resident array baseline miss lookup through the resident barrel term table.
     *
     * @param state deterministic comparison fixture
     * @return miss term ordinal
     */
    @Benchmark
    public int arrayLookupMiss(final ComparisonState state) {
        return state.barrel.termOrdinal(
                ResidentEncodedBenchmarkData.FIELD_ID,
                state.missKey.termHashHigh(),
                state.missKey.termHashLow());
    }

    /**
     * Measures encoded decode for every generated benchmark term.
     *
     * @param state deterministic comparison fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long encodedDecodeAll(final ComparisonState state) {
        long checksum = 0L;
        for (int termIndex = 0; termIndex < state.termCount; termIndex++) {
            checksum += state.decodeEncoded(state.termKeys[termIndex]);
        }
        return checksum;
    }

    /**
     * Measures array-slice decode for every generated benchmark term.
     *
     * @param state deterministic comparison fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long arrayDecodeAll(final ComparisonState state) {
        long checksum = 0L;
        for (int termIndex = 0; termIndex < state.termCount; termIndex++) {
            checksum += state.decodeArray(state.termOrdinals[termIndex]);
        }
        return checksum;
    }

    /**
     * Measures encoded lookup under a deterministic hit/miss schedule controlled by
     * {@code lookupHitMissRatio}.
     *
     * @param state deterministic comparison fixture
     * @return lookup checksum over hit and miss term indexes
     */
    @Benchmark
    public long encodedLookupByHitMissRatio(final ComparisonState state) {
        long checksum = 0L;
        for (FieldTermKey key : state.lookupSchedule) {
            checksum += state.encodedIndex.lookupTermIndex(key);
        }
        return checksum;
    }

    /**
     * Measures array-baseline lookup under the same deterministic hit/miss schedule as the encoded
     * lookup benchmark.
     *
     * @param state deterministic comparison fixture
     * @return lookup checksum over hit and miss term ordinals
     */
    @Benchmark
    public long arrayLookupByHitMissRatio(final ComparisonState state) {
        long checksum = 0L;
        for (FieldTermKey key : state.lookupSchedule) {
            checksum += state.barrel.termOrdinal(
                    ResidentEncodedBenchmarkData.FIELD_ID,
                    key.termHashHigh(),
                    key.termHashLow());
        }
        return checksum;
    }

    /**
     * Benchmark state for encoded-versus-array posting comparison.
     */
    @State(Scope.Thread)
    public static class ComparisonState {

        /** Number of deterministic generated structural field-term keys. */
        @Param({"64", "256"})
        public int termCount;

        /** Baseline postings per normal term. */
        @Param({"32", "256"})
        public int postingsPerTerm;

        /** Deterministic local-doc gap profile. */
        @Param({"DENSE", "MIXED"})
        public String gapPattern;

        /** Deterministic frequency profile. */
        @Param({"ALL_ONE", "SMALL_REPEATED"})
        public String frequencyPattern;

        /** Reusable decode batch size. */
        @Param({"64", "256"})
        public int decodeBatchSize;

        /** Percentage of rotating lookup keys that are hits. */
        @Param({"90"})
        public int lookupHitMissRatio;

        /** Compact resident physical page target in bytes for the encoded layout. */
        @Param({"64", "256"})
        public int physicalPageSize;

        private ResidentBarrel barrel;
        private ResidentEncodedPostingIndex encodedIndex;
        private ResidentPostingIndex arrayIndex;
        private FieldTermKey hitKey;
        private FieldTermKey missKey;
        private FieldTermKey[] termKeys;
        private FieldTermKey[] lookupSchedule;
        private int[] termOrdinals;
        private int hitTermOrdinal;
        private int[] localDocIds;
        private int[] frequencies;

        /** Builds equivalent encoded and array indexes from one deterministic resident barrel. */
        @Setup(Level.Trial)
        public void setup() {
            this.barrel = ResidentEncodedBenchmarkData.buildBarrel(
                    this.termCount,
                    this.postingsPerTerm,
                    0,
                    0,
                    this.gapPattern,
                    this.frequencyPattern);
            this.encodedIndex = ResidentEncodedPostingIndex.build(this.barrel, this.physicalPageSize);
            this.arrayIndex = ResidentPostingIndex.build(this.barrel);
            this.hitKey = ResidentEncodedBenchmarkData.key(0);
            this.missKey = ResidentEncodedBenchmarkData.missKey();
            this.termKeys = new FieldTermKey[this.termCount];
            this.termOrdinals = new int[this.termCount];
            for (int termIndex = 0; termIndex < this.termCount; termIndex++) {
                final FieldTermKey key = ResidentEncodedBenchmarkData.key(termIndex);
                this.termKeys[termIndex] = key;
                this.termOrdinals[termIndex] = this.barrel.termOrdinal(
                        ResidentEncodedBenchmarkData.FIELD_ID,
                        key.termHashHigh(),
                        key.termHashLow());
            }
            this.hitTermOrdinal = this.termOrdinals[0];
            this.lookupSchedule = mixedLookupSchedule(this.termKeys, this.missKey, this.lookupHitMissRatio);
            this.localDocIds = new int[this.decodeBatchSize];
            this.frequencies = new int[this.decodeBatchSize];
            validateEquivalentPostings();
        }

        long decodeEncoded(final FieldTermKey key) {
            final PostingCursor cursor = this.encodedIndex.cursor(key);
            return ResidentEncodedBenchmarkData.decodeAll(cursor, this.localDocIds, this.frequencies);
        }

        long decodeArray(final int termOrdinal) {
            final PostingCursor cursor = this.arrayIndex.cursor(termOrdinal);
            return ResidentEncodedBenchmarkData.decodeAll(cursor, this.localDocIds, this.frequencies);
        }

        private void validateEquivalentPostings() {
            if (this.hitTermOrdinal < 0) {
                throw new IllegalStateException("Benchmark hit key is absent from the resident barrel.");
            }
            for (int termIndex = 0; termIndex < this.termCount; termIndex++) {
                if (this.termOrdinals[termIndex] < 0) {
                    throw new IllegalStateException("Benchmark term key is absent from the resident barrel.");
                }
                final long encodedChecksum = decodeEncoded(this.termKeys[termIndex]);
                final long arrayChecksum = decodeArray(this.termOrdinals[termIndex]);
                if (encodedChecksum != arrayChecksum) {
                    throw new IllegalStateException("Encoded and array resident postings are not equivalent.");
                }
            }
        }

        private static FieldTermKey[] mixedLookupSchedule(
                final FieldTermKey[] hitKeys,
                final FieldTermKey missKey,
                final int hitRatio) {
            if (hitRatio < 0 || hitRatio > 100) {
                throw new IllegalArgumentException("lookupHitMissRatio must be in the range [0, 100]: " + hitRatio);
            }
            final FieldTermKey[] schedule = new FieldTermKey[100];
            int hitIndex = 0;
            for (int index = 0; index < schedule.length; index++) {
                if (index < hitRatio) {
                    schedule[index] = hitKeys[hitIndex];
                    hitIndex++;
                    if (hitIndex == hitKeys.length) {
                        hitIndex = 0;
                    }
                } else {
                    schedule[index] = missKey;
                }
            }
            return schedule;
        }
    }
}

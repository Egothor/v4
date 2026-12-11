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

import java.util.Arrays;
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
 * Zeta Z2b benchmark-source coverage for barrel-local {@code FieldTermKey} lookup materiality.
 *
 * <p>The benchmark compares the current authoritative sorted primitive metadata lookup shape with a
 * benchmark-local derived primitive open-addressed lookup candidate. The candidate is not wired into
 * resident query execution, is not persistent metadata, is not a public API, and is not a correctness
 * source. Each candidate hit is verified against the authoritative sorted key columns retained by
 * the fixture.</p>
 *
 * <p>The benchmark methods intentionally avoid posting payload decode, analyzer hashing, string
 * construction, boxed key maps, and per-lookup allocation. Allocation-sensitive evaluation should
 * run this source with the JMH GC profiler, for example {@code -prof gc}. The default parameter
 * matrix is intentionally small enough for routine source validation; broader Z2 materiality sweeps
 * should override {@code @Param} values from the JMH command line.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentFieldTermKeyLookupMaterialityBenchmark {

    /**
     * Measures the current binary-search lookup shape over sorted primitive term metadata.
     *
     * @param state deterministic primitive lookup fixture
     * @return checksum over resolved term indexes
     */
    @Benchmark
    public long sortedBinarySearchLookup(final LookupState state) {
        long checksum = 0L;
        final int[] fields = state.lookupFieldIds;
        final long[] highs = state.lookupHighs;
        final long[] lows = state.lookupLows;
        for (int index = 0; index < fields.length; index++) {
            checksum += state.table.lookupSorted(fields[index], highs[index], lows[index]);
        }
        return checksum;
    }

    /**
     * Measures a benchmark-local primitive derived lookup candidate over the same authoritative
     * sorted metadata.
     *
     * @param state deterministic primitive lookup fixture
     * @return checksum over resolved term indexes
     */
    @Benchmark
    public long derivedOpenAddressedLookup(final LookupState state) {
        long checksum = 0L;
        final int[] fields = state.lookupFieldIds;
        final long[] highs = state.lookupHighs;
        final long[] lows = state.lookupLows;
        final DerivedLookup derivedLookup = state.derivedLookup;
        for (int index = 0; index < fields.length; index++) {
            checksum += derivedLookup.lookup(fields[index], highs[index], lows[index]);
        }
        return checksum;
    }

    /**
     * Measures the resident posting-count lookup route with the production accelerator disabled.
     *
     * @param state deterministic primitive lookup fixture
     * @return checksum over posting-count lookup results
     */
    @Benchmark
    public long sortedBinarySearchProductionPostingCountLookup(final LookupState state) {
        long checksum = 0L;
        final int[] fields = state.lookupFieldIds;
        final long[] highs = state.lookupHighs;
        final long[] lows = state.lookupLows;
        final ResidentEncodedPostingIndex index = state.binarySearchIndex;
        for (int keyIndex = 0; keyIndex < fields.length; keyIndex++) {
            checksum += index.postingCountForFieldTermKey(fields[keyIndex], highs[keyIndex], lows[keyIndex]);
        }
        return checksum;
    }

    /**
     * Measures the default resident posting-count lookup route.
     *
     * @param state deterministic primitive lookup fixture
     * @return checksum over posting-count lookup results
     */
    @Benchmark
    public long productionPolicyPostingCountLookup(final LookupState state) {
        long checksum = 0L;
        final int[] fields = state.lookupFieldIds;
        final long[] highs = state.lookupHighs;
        final long[] lows = state.lookupLows;
        final ResidentEncodedPostingIndex index = state.productionIndex;
        for (int keyIndex = 0; keyIndex < fields.length; keyIndex++) {
            checksum += index.postingCountForFieldTermKey(fields[keyIndex], highs[keyIndex], lows[keyIndex]);
        }
        return checksum;
    }

    /**
     * Measures direct runtime partial-hash construction into its compact primitive bucket table.
     *
     * @param state deterministic partial-hash construction fixture
     * @return constructed bucket count
     */
    @Benchmark
    public int partialHashDirectConstruction(final PartialConstructionState state) {
        final ResidentFieldTermKeyLookupAccelerator accelerator = ResidentFieldTermKeyLookupAccelerator.buildOrNull(
                state.policy,
                state.table.fieldIds,
                state.table.hashHighs,
                state.table.hashLows);
        if (accelerator == null) {
            throw new IllegalStateException("Partial-hash construction benchmark did not build the accelerator.");
        }
        return accelerator.bucketCount();
    }

    /**
     * Measures binary-search lookup when prefix-like accepted terms are bound across active barrels.
     *
     * @param state deterministic active-barrel fan-out fixture
     * @return checksum over resolved term indexes and barrel positions
     */
    @Benchmark
    public long sortedBinarySearchAcceptedTermFanOut(final FanOutState state) {
        long checksum = 0L;
        for (int barrelIndex = 0; barrelIndex < state.tables.length; barrelIndex++) {
            final BenchmarkTermTable table = state.tables[barrelIndex];
            final int[] fields = state.acceptedFieldIds[barrelIndex];
            final long[] highs = state.acceptedHighs[barrelIndex];
            final long[] lows = state.acceptedLows[barrelIndex];
            for (int termIndex = 0; termIndex < fields.length; termIndex++) {
                checksum += table.lookupSorted(fields[termIndex], highs[termIndex], lows[termIndex]) + barrelIndex;
            }
        }
        return checksum;
    }

    /**
     * Measures the benchmark-local derived lookup candidate for prefix-like accepted-term fan-out.
     *
     * @param state deterministic active-barrel fan-out fixture
     * @return checksum over resolved term indexes and barrel positions
     */
    @Benchmark
    public long derivedOpenAddressedAcceptedTermFanOut(final FanOutState state) {
        long checksum = 0L;
        for (int barrelIndex = 0; barrelIndex < state.derivedLookups.length; barrelIndex++) {
            final DerivedLookup derivedLookup = state.derivedLookups[barrelIndex];
            final int[] fields = state.acceptedFieldIds[barrelIndex];
            final long[] highs = state.acceptedHighs[barrelIndex];
            final long[] lows = state.acceptedLows[barrelIndex];
            for (int termIndex = 0; termIndex < fields.length; termIndex++) {
                checksum += derivedLookup.lookup(fields[termIndex], highs[termIndex], lows[termIndex]) + barrelIndex;
            }
        }
        return checksum;
    }

    /**
     * Measures construction and validation cost for one benchmark-local derived lookup candidate.
     *
     * @param state deterministic primitive lookup fixture
     * @return constructed candidate consumed by JMH
     */
    @Benchmark
    public DerivedLookup constructDerivedOpenAddressedLookup(final LookupState state) {
        return new DerivedLookup(state.table, state.loadFactorPercent);
    }

    /**
     * Measures reopen-style construction and validation cost across active barrels.
     *
     * @param state deterministic active-barrel fan-out fixture
     * @return constructed candidates consumed by JMH
     */
    @Benchmark
    public DerivedLookup[] constructDerivedOpenAddressedLookupForActiveBarrels(final FanOutState state) {
        final DerivedLookup[] constructed = new DerivedLookup[state.tables.length];
        for (int tableIndex = 0; tableIndex < state.tables.length; tableIndex++) {
            // This method intentionally attributes one derived lookup construction per active barrel.
            constructed[tableIndex] = new DerivedLookup(state.tables[tableIndex], state.loadFactorPercent);
        }
        return constructed;
    }

    /**
     * Measures the current resident cursor-reset route, including binary-search term binding but no
     * posting decode.
     *
     * @param state deterministic cursor fixture
     * @return number of cursor resets that found a posting list
     */
    @Benchmark
    public int sortedBinarySearchCursorReset(final CursorState state) {
        int presentCount = 0;
        for (int barrelIndex = 0; barrelIndex < state.binarySearchIndexes.length; barrelIndex++) {
            final ResidentEncodedPostingIndex index = state.binarySearchIndexes[barrelIndex];
            final int[] fields = state.acceptedFieldIds[barrelIndex];
            final long[] highs = state.acceptedHighs[barrelIndex];
            final long[] lows = state.acceptedLows[barrelIndex];
            for (int termIndex = 0; termIndex < fields.length; termIndex++) {
                if (index.resetCursor(
                        state.cursors[barrelIndex],
                        fields[termIndex],
                        highs[termIndex],
                        lows[termIndex])) {
                    presentCount++;
                }
            }
        }
        return presentCount;
    }

    /**
     * Measures the default resident cursor-reset route.
     *
     * @param state deterministic cursor fixture
     * @return number of cursor resets that found a posting list
     */
    @Benchmark
    public int productionPolicyCursorReset(final CursorState state) {
        int presentCount = 0;
        for (int barrelIndex = 0; barrelIndex < state.productionIndexes.length; barrelIndex++) {
            final ResidentEncodedPostingIndex index = state.productionIndexes[barrelIndex];
            final int[] fields = state.acceptedFieldIds[barrelIndex];
            final long[] highs = state.acceptedHighs[barrelIndex];
            final long[] lows = state.acceptedLows[barrelIndex];
            for (int termIndex = 0; termIndex < fields.length; termIndex++) {
                if (index.resetCursor(
                        state.productionCursors[barrelIndex],
                        fields[termIndex],
                        highs[termIndex],
                        lows[termIndex])) {
                    presentCount++;
                }
            }
        }
        return presentCount;
    }

    /**
     * Measures cursor reset after resolving term indexes through the benchmark-local derived
     * candidate. The cursor reset itself uses existing resident package-private term-index access
     * and does not decode postings.
     *
     * @param state deterministic cursor fixture
     * @return number of cursor resets that found a posting list
     */
    @Benchmark
    public int derivedOpenAddressedCursorReset(final CursorState state) {
        int presentCount = 0;
        for (int barrelIndex = 0; barrelIndex < state.binarySearchIndexes.length; barrelIndex++) {
            final ResidentEncodedPostingIndex index = state.binarySearchIndexes[barrelIndex];
            final DerivedLookup derivedLookup = state.derivedLookups[barrelIndex];
            final int[] fields = state.acceptedFieldIds[barrelIndex];
            final long[] highs = state.acceptedHighs[barrelIndex];
            final long[] lows = state.acceptedLows[barrelIndex];
            for (int termIndex = 0; termIndex < fields.length; termIndex++) {
                final int resolvedTermIndex = derivedLookup.lookup(fields[termIndex], highs[termIndex], lows[termIndex]);
                if (resolvedTermIndex >= 0) {
                    index.resetCursorToTermIndex(state.cursors[barrelIndex], resolvedTermIndex);
                    presentCount++;
                } else {
                    index.resetReusableCursorToExhausted(state.cursors[barrelIndex]);
                }
            }
        }
        return presentCount;
    }

    /**
     * State for lookup-only benchmark methods.
     */
    @State(Scope.Thread)
    public static class LookupState {

        /** Number of authoritative sorted term rows. */
        @Param({"1024", "2048", "4096", "8192", "16384", "65536"})
        public int termCount;

        /** Number of primitive lookup keys probed by each invocation. */
        @Param({"4096"})
        public int lookupCount;

        /** Percentage of lookup keys that resolve to present terms. */
        @Param({"90", "0"})
        public int hitRatio;

        /** Number of distinct field identifiers represented in the term table. */
        @Param({"8"})
        public int fieldCount;

        /** Synthetic hash distribution used for sorted metadata generation. */
        @Param({"UNIFORM_HASH"})
        public String keyDistribution;

        /** Candidate open-addressing load factor percentage. */
        @Param({"70"})
        public int loadFactorPercent;

        /** Deterministic fixture seed. */
        @Param({"1393753992385309935"})
        public long seed;

        private BenchmarkTermTable table;
        private DerivedLookup derivedLookup;
        private ResidentEncodedPostingIndex binarySearchIndex;
        private ResidentEncodedPostingIndex productionIndex;
        private int[] lookupFieldIds;
        private long[] lookupHighs;
        private long[] lookupLows;

        /**
         * Builds sorted primitive metadata, a benchmark-local candidate, and primitive lookup keys.
         */
        @Setup(Level.Trial)
        public void setup() {
            validateCommonParameters(this.termCount, this.fieldCount);
            validatePercent("hitRatio", this.hitRatio);
            this.table = BenchmarkTermTable.create(this.termCount, this.fieldCount, this.keyDistribution, this.seed);
            this.derivedLookup = new DerivedLookup(this.table, this.loadFactorPercent);
            this.binarySearchIndex = this.table.toPostingIndex(disabledProductionLookupPolicy());
            this.productionIndex = this.table.toPostingIndex();
            final LookupSchedule schedule = LookupSchedule.create(
                    this.table,
                    this.lookupCount,
                    this.hitRatio,
                    this.seed ^ 0x51ed_2f52_4d5a_9e3bL);
            this.lookupFieldIds = schedule.fieldIds;
            this.lookupHighs = schedule.highs;
            this.lookupLows = schedule.lows;
        }
    }

    /**
     * State for partial-hash construction source coverage.
     */
    @State(Scope.Thread)
    public static class PartialConstructionState {

        /** Number of authoritative sorted term rows. */
        @Param({"16384"})
        public int termCount;

        /** Number of distinct field identifiers represented in the term table. */
        @Param({"8"})
        public int fieldCount;

        /** Synthetic hash distribution used for sorted metadata generation. */
        @Param({"UNIFORM_HASH"})
        public String keyDistribution;

        /** Deterministic fixture seed. */
        @Param({"1393753992385309935"})
        public long seed;

        private BenchmarkTermTable table;
        private ResidentFieldTermKeyLookupPolicy policy;

        /**
         * Builds deterministic sorted metadata for direct partial-hash construction coverage.
         */
        @Setup(Level.Trial)
        public void setup() {
            validateCommonParameters(this.termCount, this.fieldCount);
            this.table = BenchmarkTermTable.create(this.termCount, this.fieldCount, this.keyDistribution, this.seed);
            this.policy = explicitPartialLookupPolicy();
        }
    }

    /**
     * State for prefix-like accepted-term fan-out methods.
     */
    @State(Scope.Thread)
    public static class FanOutState {

        /** Number of authoritative sorted term rows per active barrel. */
        @Param({"1024", "2048", "4096", "8192", "16384"})
        public int termCount;

        /** Number of accepted prefix-expanded terms bound in each active barrel. */
        @Param({"8", "64"})
        public int acceptedTermCount;

        /** Number of active barrel-shaped tables. */
        @Param({"1", "8"})
        public int activeBarrelCount;

        /** Number of distinct field identifiers represented in each term table. */
        @Param({"8"})
        public int fieldCount;

        /** Synthetic hash distribution used for sorted metadata generation. */
        @Param({"UNIFORM_HASH"})
        public String keyDistribution;

        /** Candidate open-addressing load factor percentage. */
        @Param({"70"})
        public int loadFactorPercent;

        /** Deterministic fixture seed. */
        @Param({"1393753992385309935"})
        public long seed;

        private BenchmarkTermTable[] tables;
        private DerivedLookup[] derivedLookups;
        private int[][] acceptedFieldIds;
        private long[][] acceptedHighs;
        private long[][] acceptedLows;

        /**
         * Builds active-barrel-shaped primitive metadata and accepted-term schedules.
         */
        @Setup(Level.Trial)
        public void setup() {
            validateCommonParameters(this.termCount, this.fieldCount);
            if (this.activeBarrelCount <= 0) {
                throw new IllegalArgumentException("activeBarrelCount must be positive: " + this.activeBarrelCount);
            }
            if (this.acceptedTermCount <= 0 || this.acceptedTermCount > this.termCount) {
                throw new IllegalArgumentException(
                        "acceptedTermCount must be positive and no greater than termCount: "
                                + this.acceptedTermCount);
            }
            this.tables = new BenchmarkTermTable[this.activeBarrelCount];
            this.derivedLookups = new DerivedLookup[this.activeBarrelCount];
            this.acceptedFieldIds = new int[this.activeBarrelCount][];
            this.acceptedHighs = new long[this.activeBarrelCount][];
            this.acceptedLows = new long[this.activeBarrelCount][];
            for (int barrelIndex = 0; barrelIndex < this.activeBarrelCount; barrelIndex++) {
                final BenchmarkTermTable table = BenchmarkTermTable.create(
                        this.termCount,
                        this.fieldCount,
                        this.keyDistribution,
                        this.seed + barrelIndex * 0x9e37_79b9L);
                this.tables[barrelIndex] = table;
                this.derivedLookups[barrelIndex] = new DerivedLookup(table, this.loadFactorPercent);
                fillAcceptedTerms(
                        table,
                        this.acceptedTermCount,
                        this.seed ^ (barrelIndex * 0xbf58_476d_1ce4_e5b9L),
                        this.acceptedFieldIds,
                        this.acceptedHighs,
                        this.acceptedLows,
                        barrelIndex);
            }
        }
    }

    /**
     * State for cursor-reset methods that include resident reusable cursor mechanics without
     * posting decode.
     */
    @State(Scope.Thread)
    public static class CursorState {

        /** Number of sorted term rows per active barrel. */
        @Param({"1024", "2048", "4096", "8192", "16384"})
        public int termCount;

        /** Number of accepted terms reset against each active barrel. */
        @Param({"8"})
        public int acceptedTermCount;

        /** Number of active resident posting indexes. */
        @Param({"1", "8"})
        public int activeBarrelCount;

        /** Number of distinct field identifiers represented in each index. */
        @Param({"8"})
        public int fieldCount;

        /** Synthetic hash distribution used for sorted metadata generation. */
        @Param({"UNIFORM_HASH"})
        public String keyDistribution;

        /** Candidate open-addressing load factor percentage. */
        @Param({"70"})
        public int loadFactorPercent;

        /** Deterministic fixture seed. */
        @Param({"1393753992385309935"})
        public long seed;

        private ResidentEncodedPostingIndex[] binarySearchIndexes;
        private ResidentEncodedPostingIndex[] productionIndexes;
        private org.egothor.kernel.api.posting.PostingCursor[] cursors;
        private org.egothor.kernel.api.posting.PostingCursor[] productionCursors;
        private DerivedLookup[] derivedLookups;
        private int[][] acceptedFieldIds;
        private long[][] acceptedHighs;
        private long[][] acceptedLows;

        /**
         * Builds resident posting indexes with one posting per term and reusable cursor state.
         */
        @Setup(Level.Trial)
        public void setup() {
            validateCommonParameters(this.termCount, this.fieldCount);
            if (this.activeBarrelCount <= 0) {
                throw new IllegalArgumentException("activeBarrelCount must be positive: " + this.activeBarrelCount);
            }
            if (this.acceptedTermCount <= 0 || this.acceptedTermCount > this.termCount) {
                throw new IllegalArgumentException(
                        "acceptedTermCount must be positive and no greater than termCount: "
                                + this.acceptedTermCount);
            }
            this.binarySearchIndexes = new ResidentEncodedPostingIndex[this.activeBarrelCount];
            this.productionIndexes = new ResidentEncodedPostingIndex[this.activeBarrelCount];
            this.cursors = new org.egothor.kernel.api.posting.PostingCursor[this.activeBarrelCount];
            this.productionCursors = new org.egothor.kernel.api.posting.PostingCursor[this.activeBarrelCount];
            this.derivedLookups = new DerivedLookup[this.activeBarrelCount];
            this.acceptedFieldIds = new int[this.activeBarrelCount][];
            this.acceptedHighs = new long[this.activeBarrelCount][];
            this.acceptedLows = new long[this.activeBarrelCount][];
            for (int barrelIndex = 0; barrelIndex < this.activeBarrelCount; barrelIndex++) {
                final BenchmarkTermTable table = BenchmarkTermTable.create(
                        this.termCount,
                        this.fieldCount,
                        this.keyDistribution,
                        this.seed + barrelIndex * 0x94d0_49bbL);
                this.binarySearchIndexes[barrelIndex] = table.toPostingIndex(disabledProductionLookupPolicy());
                this.productionIndexes[barrelIndex] = table.toPostingIndex();
                this.cursors[barrelIndex] = this.binarySearchIndexes[barrelIndex].reusableCursor();
                this.productionCursors[barrelIndex] = this.productionIndexes[barrelIndex].reusableCursor();
                this.derivedLookups[barrelIndex] = new DerivedLookup(table, this.loadFactorPercent);
                fillAcceptedTerms(
                        table,
                        this.acceptedTermCount,
                        this.seed ^ (barrelIndex * 0xd6e8_feb8_6659_fd93L),
                        this.acceptedFieldIds,
                        this.acceptedHighs,
                        this.acceptedLows,
                        barrelIndex);
            }
        }
    }

    private static void validateCommonParameters(final int termCount, final int fieldCount) {
        if (termCount <= 0) {
            throw new IllegalArgumentException("termCount must be positive: " + termCount);
        }
        if (fieldCount <= 0 || fieldCount > termCount) {
            throw new IllegalArgumentException("fieldCount must be positive and no greater than termCount: " + fieldCount);
        }
    }

    private static void validatePercent(final String name, final int value) {
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException(name + " must be in the range [0, 100]: " + value);
        }
    }

    private static ResidentFieldTermKeyLookupPolicy disabledProductionLookupPolicy() {
        return new ResidentFieldTermKeyLookupPolicy(
                Integer.MAX_VALUE,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_LOAD_FACTOR_PERCENT,
                0,
                2,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_PROBE_COUNT);
    }

    private static ResidentFieldTermKeyLookupPolicy explicitPartialLookupPolicy() {
        return new ResidentFieldTermKeyLookupPolicy(
                0,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_LOAD_FACTOR_PERCENT,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_BUCKET_PAYLOAD_BYTES,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_BUCKET_COUNT,
                ResidentFieldTermKeyLookupPolicy.DEFAULT_MAXIMUM_PROBE_COUNT);
    }

    private static void fillAcceptedTerms(
            final BenchmarkTermTable table,
            final int acceptedTermCount,
            final long seed,
            final int[][] acceptedFieldIds,
            final long[][] acceptedHighs,
            final long[][] acceptedLows,
            final int barrelIndex) {
        final int[] fields = new int[acceptedTermCount];
        final long[] highs = new long[acceptedTermCount];
        final long[] lows = new long[acceptedTermCount];
        final int start = deterministicIndex(seed, 0, table.termCount());
        final int stride = coprimeStride(seed, table.termCount());
        for (int outputIndex = 0; outputIndex < acceptedTermCount; outputIndex++) {
            final int termIndex = Math.floorMod(start + outputIndex * stride, table.termCount());
            fields[outputIndex] = table.fieldIdAt(termIndex);
            highs[outputIndex] = table.hashHighAt(termIndex);
            lows[outputIndex] = table.hashLowAt(termIndex);
        }
        acceptedFieldIds[barrelIndex] = fields;
        acceptedHighs[barrelIndex] = highs;
        acceptedLows[barrelIndex] = lows;
    }

    private static int coprimeStride(final long seed, final int termCount) {
        int stride = Math.floorMod(mix32(seed ^ 0x6a09_e667_f3bc_c909L), termCount);
        if (stride == 0) {
            stride = 1;
        }
        while (greatestCommonDivisor(stride, termCount) != 1) {
            stride++;
            if (stride == termCount) {
                stride = 1;
            }
        }
        return stride;
    }

    private static int greatestCommonDivisor(final int left, final int right) {
        int a = Math.abs(left);
        int b = Math.abs(right);
        while (b != 0) {
            final int remainder = a % b;
            a = b;
            b = remainder;
        }
        return a;
    }

    private static int deterministicIndex(final long seed, final int index, final int bound) {
        return Math.floorMod(mix32(seed + index * 0x9e37_79b9_7f4a_7c15L), bound);
    }

    private static int mix32(final long value) {
        long mixed = value;
        mixed = (mixed ^ (mixed >>> 30)) * 0xbf58_476d_1ce4_e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d0_49bb_1331_11ebL;
        mixed = mixed ^ (mixed >>> 31);
        return (int) mixed;
    }

    private static long mix64(final long value) {
        long mixed = value;
        mixed = (mixed ^ (mixed >>> 30)) * 0xbf58_476d_1ce4_e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d0_49bb_1331_11ebL;
        return mixed ^ (mixed >>> 31);
    }

    private static int compareKey(
            final int leftFieldId,
            final long leftHigh,
            final long leftLow,
            final int rightFieldId,
            final long rightHigh,
            final long rightLow) {
        if (leftFieldId != rightFieldId) {
            return Integer.compare(leftFieldId, rightFieldId);
        }
        if (leftHigh != rightHigh) {
            return Long.compare(leftHigh, rightHigh);
        }
        return Long.compare(leftLow, rightLow);
    }

    /**
     * Immutable benchmark-local sorted term metadata.
     */
    private static final class BenchmarkTermTable {

        private static final int DEFAULT_PAGE_TARGET_BYTES = 256;

        private final int[] fieldIds;
        private final long[] hashHighs;
        private final long[] hashLows;
        private final int fieldCount;

        private BenchmarkTermTable(
                final int[] fieldIds,
                final long[] hashHighs,
                final long[] hashLows,
                final int fieldCount) {
            this.fieldIds = fieldIds;
            this.hashHighs = hashHighs;
            this.hashLows = hashLows;
            this.fieldCount = fieldCount;
        }

        static BenchmarkTermTable create(
                final int termCount,
                final int fieldCount,
                final String keyDistribution,
                final long seed) {
            final int[] fieldIds = new int[termCount];
            final long[] hashHighs = new long[termCount];
            final long[] hashLows = new long[termCount];
            int outputIndex = 0;
            for (int fieldOrdinal = 0; fieldOrdinal < fieldCount; fieldOrdinal++) {
                final int start = outputIndex;
                final int end = ((fieldOrdinal + 1) * termCount) / fieldCount;
                final int termsInField = end - start;
                for (int localIndex = 0; localIndex < termsInField; localIndex++) {
                    fieldIds[outputIndex] = fieldOrdinal;
                    if ("SEQUENTIAL_HASH".equals(keyDistribution)) {
                        hashHighs[outputIndex] = 0L;
                        hashLows[outputIndex] = localIndex;
                    } else if ("UNIFORM_HASH".equals(keyDistribution)) {
                        final long spacing = Long.MAX_VALUE / Math.max(1, termsInField);
                        hashHighs[outputIndex] = Long.MIN_VALUE + localIndex * spacing;
                        hashLows[outputIndex] = mix64(seed + fieldOrdinal * 0x9e37_79b9L + localIndex);
                    } else {
                        throw new IllegalArgumentException("Unsupported keyDistribution: " + keyDistribution);
                    }
                    outputIndex++;
                }
            }
            return new BenchmarkTermTable(fieldIds, hashHighs, hashLows, fieldCount);
        }

        int termCount() {
            return this.fieldIds.length;
        }

        int fieldCount() {
            return this.fieldCount;
        }

        int fieldIdAt(final int termIndex) {
            return this.fieldIds[termIndex];
        }

        long hashHighAt(final int termIndex) {
            return this.hashHighs[termIndex];
        }

        long hashLowAt(final int termIndex) {
            return this.hashLows[termIndex];
        }

        int lookupSorted(final int fieldId, final long hashHigh, final long hashLow) {
            int low = 0;
            int high = this.fieldIds.length - 1;
            while (low <= high) {
                final int middle = (low + high) >>> 1;
                final int comparison = compareKey(
                        this.fieldIds[middle],
                        this.hashHighs[middle],
                        this.hashLows[middle],
                        fieldId,
                        hashHigh,
                        hashLow);
                if (comparison < 0) {
                    low = middle + 1;
                } else if (comparison > 0) {
                    high = middle - 1;
                } else {
                    return middle;
                }
            }
            return -1;
        }

        ResidentEncodedPostingIndex toPostingIndex() {
            return toPostingIndex(ResidentFieldTermKeyLookupPolicy.DEFAULT);
        }

        ResidentEncodedPostingIndex toPostingIndex(final ResidentFieldTermKeyLookupPolicy policy) {
            final int termCount = this.fieldIds.length;
            final int[] starts = new int[termCount + 1];
            final int[] localDocIds = new int[termCount];
            final int[] frequencies = new int[termCount];
            for (int termIndex = 0; termIndex < termCount; termIndex++) {
                starts[termIndex] = termIndex;
                localDocIds[termIndex] = 0;
                frequencies[termIndex] = 1;
            }
            starts[termCount] = termCount;
            return ResidentEncodedPostingIndex.fromSortedEvidence(
                    DEFAULT_PAGE_TARGET_BYTES,
                    1,
                    this.fieldIds,
                    this.hashHighs,
                    this.hashLows,
                    starts,
                    localDocIds,
                    frequencies,
                    policy);
        }
    }

    /**
     * Primitive lookup schedule with no boxed keys in measured methods.
     */
    private static final class LookupSchedule {

        private final int[] fieldIds;
        private final long[] highs;
        private final long[] lows;

        private LookupSchedule(final int[] fieldIds, final long[] highs, final long[] lows) {
            this.fieldIds = fieldIds;
            this.highs = highs;
            this.lows = lows;
        }

        static LookupSchedule create(
                final BenchmarkTermTable table,
                final int lookupCount,
                final int hitRatio,
                final long seed) {
            if (lookupCount <= 0) {
                throw new IllegalArgumentException("lookupCount must be positive: " + lookupCount);
            }
            final int[] fields = new int[lookupCount];
            final long[] highs = new long[lookupCount];
            final long[] lows = new long[lookupCount];
            for (int index = 0; index < lookupCount; index++) {
                if ((index % 100) < hitRatio) {
                    final int termIndex = deterministicIndex(seed, index, table.termCount());
                    fields[index] = table.fieldIdAt(termIndex);
                    highs[index] = table.hashHighAt(termIndex);
                    lows[index] = table.hashLowAt(termIndex);
                } else {
                    fillDistributedMiss(table, seed, index, fields, highs, lows);
                }
            }
            return new LookupSchedule(fields, highs, lows);
        }

        private static void fillDistributedMiss(
                final BenchmarkTermTable table,
                final long seed,
                final int index,
                final int[] fields,
                final long[] highs,
                final long[] lows) {
            final int sampledTermIndex = deterministicIndex(seed ^ 0x2a1f_8c3d_5b79_4e6dL, index, table.termCount());
            final int fieldId = table.fieldIdAt(sampledTermIndex);
            long candidateHigh;
            long candidateLow;
            switch (index & 3) {
                case 0 -> {
                    candidateHigh = table.hashHighAt(sampledTermIndex);
                    candidateLow = table.hashLowAt(sampledTermIndex) ^ 0x51ed_2f52_4d5a_9e3bL;
                }
                case 1 -> {
                    candidateHigh = table.hashHighAt(sampledTermIndex) == Long.MAX_VALUE
                            ? Long.MAX_VALUE - 1L
                            : table.hashHighAt(sampledTermIndex) + 1L;
                    candidateLow = mix64(seed + index);
                }
                case 2 -> {
                    candidateHigh = table.hashHighAt(sampledTermIndex) == Long.MIN_VALUE
                            ? Long.MIN_VALUE + 1L
                            : table.hashHighAt(sampledTermIndex) - 1L;
                    candidateLow = mix64(seed ^ index);
                }
                default -> {
                    candidateHigh = mix64(seed + index * 0xbf58_476d_1ce4_e5b9L);
                    candidateLow = mix64(seed ^ (index * 0x94d0_49bb_1331_11ebL));
                }
            }
            while (table.lookupSorted(fieldId, candidateHigh, candidateLow) >= 0) {
                candidateLow = mix64(candidateLow + 0x9e37_79b9_7f4a_7c15L);
            }
            fields[index] = fieldId;
            highs[index] = candidateHigh;
            lows[index] = candidateLow;
        }
    }

    /**
     * Benchmark-local open-addressed primitive lookup candidate.
     */
    public static final class DerivedLookup {

        private static final int EMPTY_BUCKET = -1;

        private final BenchmarkTermTable table;
        private final int[] bucketTermIndexes;
        private final int mask;

        DerivedLookup(final BenchmarkTermTable table, final int loadFactorPercent) {
            validatePercent("loadFactorPercent", loadFactorPercent);
            if (loadFactorPercent <= 0 || loadFactorPercent >= 100) {
                throw new IllegalArgumentException("loadFactorPercent must be in the range [1, 99]: "
                        + loadFactorPercent);
            }
            this.table = table;
            final int capacity = capacityFor(table.termCount(), loadFactorPercent);
            this.bucketTermIndexes = new int[capacity];
            Arrays.fill(this.bucketTermIndexes, EMPTY_BUCKET);
            this.mask = capacity - 1;
            for (int termIndex = 0; termIndex < table.termCount(); termIndex++) {
                insert(termIndex);
            }
            validateAgainstSortedMetadata();
        }

        int lookup(final int fieldId, final long hashHigh, final long hashLow) {
            int bucket = bucket(fieldId, hashHigh, hashLow);
            while (true) {
                final int termIndex = this.bucketTermIndexes[bucket];
                if (termIndex == EMPTY_BUCKET) {
                    return -1;
                }
                if (this.table.fieldIdAt(termIndex) == fieldId
                        && this.table.hashHighAt(termIndex) == hashHigh
                        && this.table.hashLowAt(termIndex) == hashLow) {
                    return termIndex;
                }
                bucket = (bucket + 1) & this.mask;
            }
        }

        int bucketCount() {
            return this.bucketTermIndexes.length;
        }

        private void insert(final int termIndex) {
            int bucket = bucket(
                    this.table.fieldIdAt(termIndex),
                    this.table.hashHighAt(termIndex),
                    this.table.hashLowAt(termIndex));
            while (this.bucketTermIndexes[bucket] != EMPTY_BUCKET) {
                bucket = (bucket + 1) & this.mask;
            }
            this.bucketTermIndexes[bucket] = termIndex;
        }

        private int bucket(final int fieldId, final long hashHigh, final long hashLow) {
            long mixed = hashHigh ^ Long.rotateLeft(hashLow, 23) ^ ((long) fieldId * 0x9e37_79b9_7f4a_7c15L);
            mixed = mix64(mixed);
            return (int) mixed & this.mask;
        }

        private void validateAgainstSortedMetadata() {
            for (int termIndex = 0; termIndex < this.table.termCount(); termIndex++) {
                final int resolved = lookup(
                        this.table.fieldIdAt(termIndex),
                        this.table.hashHighAt(termIndex),
                        this.table.hashLowAt(termIndex));
                if (resolved != termIndex) {
                    throw new IllegalStateException("Derived lookup candidate failed authoritative metadata validation.");
                }
            }
        }

        private static int capacityFor(final int termCount, final int loadFactorPercent) {
            final long minimum = Math.max(2L, ((long) termCount * 100L + loadFactorPercent - 1L) / loadFactorPercent);
            if (minimum > (1L << 30)) {
                throw new IllegalArgumentException("Derived lookup candidate capacity is outside benchmark bounds.");
            }
            int capacity = 1;
            while (capacity < minimum) {
                capacity <<= 1;
            }
            return capacity;
        }
    }
}

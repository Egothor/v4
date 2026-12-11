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

package org.egothor.kernel.query.execution;

import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.query.execution.internal.ScoreAwareTopNCollector;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH source coverage for Gamma G9 scalar scoring and score-aware top-N substrates.
 *
 * <p>The benchmark uses deterministic in-memory execution ports so the source exercises G9 scorer
 * preparation, snapshot aggregation, scalar BM25/TF-IDF score batches, virtual-term scoring, and
 * {@link ScoreAwareTopNCollector} offer/finalization without depending on resident storage. These
 * sources are milestone coverage only; they are not production benchmark evidence and must not be
 * reported as throughput, latency, allocation, or regression-threshold claims.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
public class G9ScoringSourceBenchmark {

    private static final int FIELD_ID = 2;
    private static final int MAX_DOC = 512;
    private static final int CONSTANT_LENGTH = 8;
    private static final long TERM_HASH_HIGH = 0x1D3759995EF5A8DCL;
    private static final long TERM_HASH_LOW = 0x4931C76252C4BA04L;

    /**
     * Creates a benchmark fixture instance for JMH.
     */
    public G9ScoringSourceBenchmark() {
        // Required public constructor for JMH.
    }

    /**
     * Measures snapshot-global scorer preparation for an exact term.
     *
     * @param state deterministic scorer-preparation fixture
     * @return prepared scorer consumed by JMH
     */
    @Benchmark
    public PreparedTermScorer prepareExactTermScorer(final ScorerPreparationState state) {
        final ScoringSnapshotContext context = ScoringSnapshotContext.prepare(
                state.snapshot,
                FIELD_ID,
                state.options);
        final PreparedTermScorer scorer = PreparedTermScorer.prepareExactTerm(
                context,
                TERM_HASH_HIGH,
                TERM_HASH_LOW);
        if (!scorer.prepared()) {
            throw new IllegalStateException("Benchmark scorer preparation failed: " + scorer.status());
        }
        return scorer;
    }

    /**
     * Measures scalar prepared exact-term score batches.
     *
     * @param state deterministic prepared-scorer fixture
     * @param blackhole JMH blackhole receiving score buffers
     */
    @Benchmark
    public void scorePreparedExactBatch(final PreparedScoringState state, final Blackhole blackhole) {
        state.scorer.scoreBatch(
                state.termFrequencies,
                state.documentFieldLengths,
                state.scores,
                state.batchSize);
        blackhole.consume(state.scores);
    }

    /**
     * Measures virtual-term scalar scoring for prefix merged-frequency and phrase/proximity
     * estimated-df paths.
     *
     * @param state deterministic virtual-term fixture
     * @param blackhole JMH blackhole receiving score buffers
     */
    @Benchmark
    public void scoreVirtualTermBatch(final PreparedScoringState state, final Blackhole blackhole) {
        for (int index = 0; index < state.batchSize; index++) {
            state.scores[index] = state.virtualScorer.score(
                    state.termFrequencies[index],
                    state.documentFieldLengths[index]);
        }
        blackhole.consume(state.scores);
    }

    /**
     * Measures score-aware top-N offer and allocation-free copy-out finalization.
     *
     * @param state deterministic collector fixture
     * @param blackhole JMH blackhole receiving collector status and retained buffers
     */
    @Benchmark
    public void scoreAwareTopNOfferAndCopy(final CollectorState state, final Blackhole blackhole) {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(state.topN);
        for (int index = 0; index < state.candidateCount; index++) {
            collector.offer(
                    state.scores[index],
                    state.barrelOrders[index],
                    state.barrelIds[index],
                    state.barrelGenerations[index],
                    state.localDocIds[index]);
        }
        collector.copyRetainedHits(
                state.retainedScores,
                state.retainedBarrelOrders,
                state.retainedBarrelIds,
                state.retainedBarrelGenerations,
                state.retainedLocalDocIds);
        blackhole.consume(collector.status());
        blackhole.consume(state.retainedScores);
    }

    /**
     * Measures the collector's bounded invalid-score counter path separately from the normal offer
     * benchmark.
     *
     * @param state deterministic collector fixture
     * @param blackhole JMH blackhole receiving collector status
     */
    @Benchmark
    public void scoreAwareTopNInvalidScoreCounters(final CollectorState state, final Blackhole blackhole) {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(state.topN);
        for (int index = 0; index < state.candidateCount; index++) {
            final double score = switch (index & 31) {
                case 0 -> Double.NaN;
                case 1 -> Double.POSITIVE_INFINITY;
                case 2 -> Double.NEGATIVE_INFINITY;
                default -> state.scores[index];
            };
            collector.offer(
                    score,
                    state.barrelOrders[index],
                    state.barrelIds[index],
                    state.barrelGenerations[index],
                    state.localDocIds[index]);
        }
        blackhole.consume(collector.status());
    }

    /**
     * Scorer preparation benchmark parameters.
     */
    @State(Scope.Thread)
    public static class ScorerPreparationState {

        /** Selected scalar scorer model. */
        @Param({"BM25", "TF_IDF"})
        public String scoringModel;

        /** Active barrel count in the deterministic snapshot. */
        @Param({"1", "8", "32"})
        public int activeBarrelCount;

        /** Local term selectivity used to build TERM-scope df evidence. */
        @Param({"RARE", "COMMON"})
        public String selectivity;

        /** Document-field length profile exposed through scoped statistics. */
        @Param({"MEASURED", "CONSTANT"})
        public String lengthProfile;

        private ScoringOptions options;
        private BenchmarkSnapshot snapshot;

        /**
         * Creates scorer preparation state for JMH.
         */
        public ScorerPreparationState() {
            // Required public constructor for JMH.
        }

        /**
         * Builds deterministic scorer preparation inputs outside measured operations.
         */
        @Setup(Level.Trial)
        public void setUp() {
            this.options = options(this.scoringModel);
            this.snapshot = new BenchmarkSnapshot(
                    this.activeBarrelCount,
                    stride(this.selectivity),
                    "CONSTANT".equals(this.lengthProfile));
        }
    }

    /**
     * Prepared scoring benchmark parameters.
     */
    @State(Scope.Thread)
    public static class PreparedScoringState {

        /** Selected scalar scorer model. */
        @Param({"BM25", "TF_IDF"})
        public String scoringModel;

        /** Number of scores computed per measured operation. */
        @Param({"128", "4096"})
        public int batchSize;

        /** Virtual df formula source under measurement. */
        @Param({"PREFIX_UNION", "PHRASE_INTERSECTION"})
        public String virtualDfModel;

        private int[] termFrequencies;
        private int[] documentFieldLengths;
        private double[] scores;
        private PreparedTermScorer scorer;
        private PreparedVirtualScorer virtualScorer;

        /**
         * Creates prepared scoring state for JMH.
         */
        public PreparedScoringState() {
            // Required public constructor for JMH.
        }

        /**
         * Builds deterministic prepared scorer and score buffers outside measured operations.
         */
        @Setup(Level.Trial)
        public void setUp() {
            final ScoringOptions options = options(this.scoringModel);
            final BenchmarkSnapshot snapshot = new BenchmarkSnapshot(8, stride("COMMON"), false);
            final ScoringSnapshotContext context = ScoringSnapshotContext.prepare(snapshot, FIELD_ID, options);
            this.scorer = PreparedTermScorer.prepareExactTerm(context, TERM_HASH_HIGH, TERM_HASH_LOW);
            if (!this.scorer.prepared()) {
                throw new IllegalStateException("Benchmark scorer preparation failed: " + this.scorer.status());
            }
            this.virtualScorer = PreparedVirtualScorer.prepare(
                    context,
                    estimatedVirtualDocumentFrequency(context.fieldContext().fieldDocumentCount(), this.virtualDfModel));
            if (this.virtualScorer == null) {
                throw new IllegalStateException("Benchmark virtual scorer preparation failed.");
            }
            this.termFrequencies = new int[this.batchSize];
            this.documentFieldLengths = new int[this.batchSize];
            this.scores = new double[this.batchSize];
            for (int index = 0; index < this.batchSize; index++) {
                this.termFrequencies[index] = 1 + (index & 7);
                this.documentFieldLengths[index] = 4 + (index & 31);
            }
        }
    }

    /**
     * Score-aware collector benchmark parameters.
     */
    @State(Scope.Thread)
    public static class CollectorState {

        /** Number of candidates offered per measured operation. */
        @Param({"128", "4096"})
        public int candidateCount;

        /** Retained top-N size. */
        @Param({"0", "10", "100"})
        public int topN;

        /** Score distribution shape. */
        @Param({"VARIED", "TIE_HEAVY"})
        public String scoreDistribution;

        private double[] scores;
        private int[] barrelOrders;
        private long[] barrelIds;
        private long[] barrelGenerations;
        private int[] localDocIds;
        private double[] retainedScores;
        private int[] retainedBarrelOrders;
        private long[] retainedBarrelIds;
        private long[] retainedBarrelGenerations;
        private int[] retainedLocalDocIds;

        /**
         * Creates collector benchmark state for JMH.
         */
        public CollectorState() {
            // Required public constructor for JMH.
        }

        /**
         * Builds deterministic candidate arrays and copy-out buffers outside measured operations.
         */
        // Candidate coordinates use different formulas; no bulk array copy/fill represents them.
        @SuppressWarnings("PMD.AvoidArrayLoops")
        @Setup(Level.Trial)
        public void setUp() {
            this.scores = new double[this.candidateCount];
            this.barrelOrders = new int[this.candidateCount];
            this.barrelIds = new long[this.candidateCount];
            this.barrelGenerations = new long[this.candidateCount];
            this.localDocIds = new int[this.candidateCount];
            Arrays.fill(this.barrelGenerations, 0L);
            for (int index = 0; index < this.candidateCount; index++) {
                this.scores[index] = "TIE_HEAVY".equals(this.scoreDistribution)
                        ? 3.0D
                        : (double) (index % 97) - 48.0D;
                this.barrelOrders[index] = index & 7;
                this.barrelIds[index] = this.barrelOrders[index];
                this.localDocIds[index] = index % MAX_DOC;
            }
            this.retainedScores = new double[this.topN];
            this.retainedBarrelOrders = new int[this.topN];
            this.retainedBarrelIds = new long[this.topN];
            this.retainedBarrelGenerations = new long[this.topN];
            this.retainedLocalDocIds = new int[this.topN];
        }
    }

    private static ScoringOptions options(final String scoringModel) {
        return switch (scoringModel) {
            case "BM25" -> ScoringOptions.defaults();
            case "TF_IDF" -> ScoringOptions.tfIdf();
            default -> throw new IllegalArgumentException("Unsupported scoringModel: " + scoringModel);
        };
    }

    private static int stride(final String selectivity) {
        return switch (selectivity) {
            case "RARE" -> 11;
            case "COMMON" -> 3;
            default -> throw new IllegalArgumentException("Unsupported selectivity: " + selectivity);
        };
    }

    private static double estimatedVirtualDocumentFrequency(
            final long fieldDocumentCount,
            final String virtualDfModel) {
        final double firstProbability = 0.10D;
        final double secondProbability = 0.20D;
        return switch (virtualDfModel) {
            case "PREFIX_UNION" -> (double) fieldDocumentCount
                    * (1.0D - (1.0D - firstProbability) * (1.0D - secondProbability));
            case "PHRASE_INTERSECTION" -> (double) fieldDocumentCount
                    * firstProbability
                    * secondProbability;
            default -> throw new IllegalArgumentException("Unsupported virtualDfModel: " + virtualDfModel);
        };
    }

    private static final class BenchmarkSnapshot implements ExecutionSnapshot {

        private final BenchmarkBarrel[] barrels;

        private BenchmarkSnapshot(
                final int activeBarrelCount,
                final int termStride,
                final boolean constantLength) {
            this.barrels = new BenchmarkBarrel[activeBarrelCount];
            for (int index = 0; index < this.barrels.length; index++) {
                this.barrels[index] = new BenchmarkBarrel(index, termStride, constantLength);
            }
        }

        @Override
        public int barrelCount() {
            return this.barrels.length;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            return this.barrels[index];
        }
    }

    private static final class BenchmarkBarrel implements ExecutionBarrel {

        private final long barrelId;
        private final BenchmarkPostings postings;
        private final BenchmarkScoringStatistics scoringStatistics;

        private BenchmarkBarrel(
                final long barrelId,
                final int termStride,
                final boolean constantLength) {
            this.barrelId = barrelId;
            this.postings = BenchmarkPostings.create(termStride);
            this.scoringStatistics = new BenchmarkScoringStatistics(this, constantLength);
        }

        @Override
        public long barrelId() {
            return this.barrelId;
        }

        @Override
        public long barrelGeneration() {
            return 0L;
        }

        @Override
        public int maxDoc() {
            return MAX_DOC;
        }

        @Override
        public ExecutionTermEntry bindExactTerm(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            if (fieldId == FIELD_ID && termHashHigh == TERM_HASH_HIGH && termHashLow == TERM_HASH_LOW) {
                return new BenchmarkTermEntry(fieldId, termHashHigh, termHashLow, this.postings);
            }
            return ExecutionTermEntry.absent(fieldId, termHashHigh, termHashLow);
        }

        @Override
        public boolean isLive(final int localDocId) {
            return localDocId >= 0 && localDocId < MAX_DOC;
        }

        @Override
        public ExecutionScoringStatistics scoringStatistics() {
            return this.scoringStatistics;
        }

        @Override
        public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
            Objects.requireNonNull(sink, "sink");
            sink.accept(this.barrelId, 0L, localDocId);
        }
    }

    private static final class BenchmarkScoringStatistics implements ExecutionScoringStatistics {

        private final BenchmarkBarrel barrel;
        private final boolean constantLength;
        private final long fieldLengthSum;

        private BenchmarkScoringStatistics(
                final BenchmarkBarrel barrel,
                final boolean constantLength) {
            this.barrel = barrel;
            this.constantLength = constantLength;
            this.fieldLengthSum = fieldLengthSum();
        }

        @Override
        public ExecutionScoringBarrelStatistics barrelStatistics() {
            return ExecutionScoringBarrelStatistics.unavailable();
        }

        @Override
        public ExecutionScoringFieldStatistics fieldStatistics(final int fieldId) {
            if (fieldId != FIELD_ID) {
                return ExecutionScoringFieldStatistics.absent();
            }
            if (this.constantLength) {
                return ExecutionScoringFieldStatistics.constant(MAX_DOC, CONSTANT_LENGTH);
            }
            return ExecutionScoringFieldStatistics.measured(MAX_DOC, this.fieldLengthSum);
        }

        @Override
        public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
            if (fieldId != FIELD_ID) {
                return ExecutionDocumentFieldStatistics.absent();
            }
            return this.constantLength
                    ? ExecutionDocumentFieldStatistics.constantLength(CONSTANT_LENGTH)
                    : ExecutionDocumentFieldStatistics.measuredInt32FieldLength();
        }

        @Override
        public long termDocumentFrequency(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            return fieldId == FIELD_ID && termHashHigh == TERM_HASH_HIGH && termHashLow == TERM_HASH_LOW
                    ? this.barrel.postings.localDocIds.length
                    : 0L;
        }

        @Override
        public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
            Objects.requireNonNull(target, "target");
            if (fieldId != FIELD_ID) {
                target.clear();
                return false;
            }
            if (this.constantLength) {
                target.bindConstantLength(MAX_DOC, CONSTANT_LENGTH);
            } else {
                target.bindMeasuredInt32(MAX_DOC, this::lengthOrUnavailable);
            }
            return true;
        }

        private static long fieldLengthSum() {
            long sum = 0L;
            for (int localDocId = 0; localDocId < MAX_DOC; localDocId++) {
                sum += measuredLength(localDocId);
            }
            return sum;
        }

        private static int measuredLength(final int localDocId) {
            return 4 + (localDocId & 31);
        }

        private int lengthOrUnavailable(final int localDocId) {
            if (localDocId < 0 || localDocId >= MAX_DOC) {
                throw new IndexOutOfBoundsException("localDocId is outside the benchmark barrel.");
            }
            return measuredLength(localDocId);
        }
    }

    private static final class BenchmarkTermEntry implements ExecutionTermEntry {

        private final int fieldId;
        private final long termHashHigh;
        private final long termHashLow;
        private final BenchmarkPostings postings;

        private BenchmarkTermEntry(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final BenchmarkPostings postings) {
            this.fieldId = fieldId;
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.postings = postings;
        }

        @Override
        public int fieldId() {
            return this.fieldId;
        }

        @Override
        public long termHashHigh() {
            return this.termHashHigh;
        }

        @Override
        public long termHashLow() {
            return this.termHashLow;
        }

        @Override
        public boolean present() {
            return true;
        }

        @Override
        public long termDocumentFrequency() {
            return this.postings.localDocIds.length;
        }

        @Override
        public ExecutionPostingCursor openCursor() {
            return new BenchmarkPostingCursor(this.postings.localDocIds, this.postings.frequencies);
        }
    }

    private static final class BenchmarkPostings {

        private final int[] localDocIds;
        private final int[] frequencies;

        private BenchmarkPostings(final int[] localDocIds, final int[] frequencies) {
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
        }

        private static BenchmarkPostings create(final int stride) {
            int count = 0;
            for (int localDocId = 0; localDocId < MAX_DOC; localDocId += stride) {
                count++;
            }
            final int[] localDocIds = new int[count];
            final int[] frequencies = new int[count];
            int index = 0;
            for (int localDocId = 0; localDocId < MAX_DOC; localDocId += stride) {
                localDocIds[index] = localDocId;
                frequencies[index] = 1 + (localDocId & 7);
                index++;
            }
            return new BenchmarkPostings(localDocIds, frequencies);
        }
    }

    private static final class BenchmarkPostingCursor implements ExecutionPostingCursor {

        private final int[] localDocIds;
        private final int[] frequencies;
        private int index = -1;

        private BenchmarkPostingCursor(final int[] localDocIds, final int[] frequencies) {
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
        }

        @Override
        public int next() {
            if (this.index + 1 >= this.localDocIds.length) {
                this.index = this.localDocIds.length;
                return NO_MORE_DOCS;
            }
            this.index++;
            return this.localDocIds[this.index];
        }

        @Override
        public int advanceTo(final int targetLocalDocId) {
            int nextIndex = this.index < 0 ? 0 : this.index;
            while (nextIndex < this.localDocIds.length && this.localDocIds[nextIndex] < targetLocalDocId) {
                nextIndex++;
            }
            this.index = nextIndex;
            return localDocId();
        }

        @Override
        public int localDocId() {
            if (this.index < 0 || this.index >= this.localDocIds.length) {
                return NO_MORE_DOCS;
            }
            return this.localDocIds[this.index];
        }

        @Override
        public int frequency() {
            if (this.index < 0 || this.index >= this.frequencies.length) {
                return 0;
            }
            return this.frequencies[this.index];
        }

        @Override
        public boolean exhausted() {
            return this.index >= this.localDocIds.length;
        }
    }
}

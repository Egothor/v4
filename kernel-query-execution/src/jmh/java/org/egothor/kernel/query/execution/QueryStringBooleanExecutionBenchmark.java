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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosurePolicy;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosureStatus;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionDegradedExecutionPolicy;
import org.egothor.kernel.api.query.PrefixExpansionDiagnostics;
import org.egothor.kernel.api.query.PrefixExpansionFailureReason;
import org.egothor.kernel.api.query.PrefixExpansionOptions;
import org.egothor.kernel.api.query.PrefixExpansionStrategy;
import org.egothor.kernel.api.query.PrefixExpandedTerm;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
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
 * JMH source coverage for Gamma G9 exact, prefix, and Boolean query execution.
 *
 * <p>The fixture uses deterministic in-memory execution ports so the benchmark source compiles
 * inside {@code kernel-query-execution} without depending on resident storage. It covers parser
 * binding, exact AND/OR, negative filters, prefix-in-Boolean execution, liveDocs density, active
 * barrel count, G9 BM25/TF-IDF scoring statistics, score-aware top-N source coverage, and
 * diagnostics/disclosure setup. These sources are milestone coverage only; they are not production
 * benchmark evidence and must be run under an explicit benchmark protocol before any performance
 * claim is made.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
public class QueryStringBooleanExecutionBenchmark {

    private static final int FIELD_ID = 2;
    private static final String FIELD_NAME = "body";
    private static final AnalyzerProfileDescriptor ANALYZER = analyzer();
    private static final AnalyzerId ANALYZER_ID = ANALYZER.analyzerId();
    private static final BenchmarkTermHashFunction HASH = new BenchmarkTermHashFunction();

    /**
     * Creates a benchmark fixture instance for JMH.
     *
     * <p>The constructor performs no allocation-sensitive setup. JMH initializes all mutable
     * benchmark state through the state objects and their {@code @Setup} methods.</p>
     */
    public QueryStringBooleanExecutionBenchmark() {
        // Required public constructor for JMH.
    }

    /**
     * Measures public query-string parse, bind, prefix expansion-port use, Boolean execution, G9
     * scoring, and top-N retention for the configured shape.
     *
     * @param state deterministic query execution fixture
     * @return query execution result consumed by JMH
     */
    @Benchmark
    public QueryStringExactExecutionResult parseBindAndExecute(final QueryExecutionState state) {
        return state.executor.execute(state.context, state.request);
    }

    /**
     * Executes a bound disjunction over one barrel with a controlled posting overlap.
     *
     * @param state deterministic input and reusable immutable query
     * @return the ordered first ten hits and the full hit count
     */
    @Benchmark
    public ExactBooleanExecutionResult wideOrOverlap(final WideOrState state) {
        return state.execute(10);
    }

    /** Single-barrel disjunction fixture with fixed posting length and controlled shared IDs. */
    @State(Scope.Thread)
    public static class WideOrState {
        /** Number of distinct sibling terms. */
        @Param({"32", "128"})
        public int width;

        /** Percentage of each list shared by every sibling. */
        @Param({"0", "50", "100"})
        public int overlapPercent;

        private final ExactBooleanExecutor executor = new ExactBooleanExecutor();
        private ExecutionSnapshot snapshot;
        private BoundExactBooleanQuery query;

        /** Creates an uninitialized per-worker trial state. */
        public WideOrState() {
            // JMH supplies parameters before the trial setup.
        }

        /** Builds postings and verifies the exact hit count and score of each document before timing. */
        @Setup(Level.Trial)
        public void setUp() {
            final int postings = 128;
            final int shared = postings * this.overlapPercent / 100;
            final int visible = shared + (postings - shared) * this.width;
            final int maxDoc = visible + 1;
            final double[] reference = new double[visible];
            final BenchmarkPostings[] lists = new BenchmarkPostings[this.width];
            final ArrayList<BoundExactBooleanQuery> terms = new ArrayList<>(this.width);
            for (int term = 0; term < this.width; term++) {
                final int[] ids = new int[postings];
                final int[] tf = new int[postings];
                for (int i = 0; i < postings; i++) {
                    ids[i] = i < shared ? i : shared + (i - shared) * this.width + term;
                    tf[i] = 1 + (term + i) % 4;
                    reference[ids[i]] += (1 + Math.log(tf[i])) * Math.log((double) maxDoc / postings);
                }
                lists[term] = new BenchmarkPostings(0, term, ids, tf);
                terms.add(new BoundExactBooleanQuery.BoundExactTerm(FIELD_ID, 0, term, term));
            }
            final BenchmarkBarrel barrel = new BenchmarkBarrel(maxDoc, lists);
            this.snapshot = new ExecutionSnapshot() {
                @Override
                public int barrelCount() {
                    return 1;
                }

                @Override
                public ExecutionBarrel barrel(final int index) {
                    Objects.checkIndex(index, 1);
                    return barrel;
                }
            };
            this.query = new BoundExactBooleanQuery.BoundExactOr(terms);
            final ExactBooleanExecutionResult actual = execute(visible);
            if (actual.totalHits() != visible || actual.hits().size() != visible) {
                throw new IllegalStateException("Wide disjunction hit count differs from reference.");
            }
            long checksum = 0L;
            for (final ExactBooleanExecutionHit hit : actual.hits()) {
                final long bits = Double.doubleToRawLongBits(hit.score());
                if (bits != Double.doubleToRawLongBits(reference[hit.localDocId()])) {
                    throw new IllegalStateException("Wide disjunction score differs from reference.");
                }
                checksum = 31 * checksum + bits + hit.localDocId();
            }
            System.out.println("wideOrOverlap width=" + this.width + " overlap=" + this.overlapPercent
                    + " hits=" + visible + " checksum=" + checksum);
        }

        private ExactBooleanExecutionResult execute(final int limit) {
            return this.executor.execute(this.snapshot, this.query, limit, ScoringOptions.tfIdf(), null);
        }
    }

    /**
     * Measures primitive deterministic score-aware top-N collector insertion and allocation-free
     * retained-hit copy-out.
     *
     * @param state deterministic collector fixture
     * @param blackhole JMH blackhole receiving retained hits
     */
    @Benchmark
    public void topNCollectorOfferAndMaterialize(
            final CollectorState state,
            final Blackhole blackhole) {
        final ScoreAwareTopNCollector collector = new ScoreAwareTopNCollector(state.topN);
        for (int index = 0; index < state.candidateCount; index++) {
            collector.offer(
                    state.scores[index],
                    index % state.activeBarrelCount,
                    index % state.activeBarrelCount,
                    index / state.activeBarrelCount,
                    index % state.maxDoc);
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
     * Measures the primitive {@link ExecutionPostingCursor#advanceTo(int)} contract used by
     * Boolean membership and scoring loops.
     *
     * @param state deterministic posting cursor fixture
     * @param blackhole JMH blackhole receiving cursor positions and frequencies
     */
    @Benchmark
    public void postingCursorAdvanceTo(final CursorState state, final Blackhole blackhole) {
        final BenchmarkPostingCursor cursor = new BenchmarkPostingCursor(state.localDocIds, state.frequencies);
        for (final int target : state.targets) {
            final int localDocId = cursor.advanceTo(target);
            blackhole.consume(localDocId);
            blackhole.consume(cursor.frequency());
        }
    }

    /**
     * Query execution benchmark parameters.
     */
    @State(Scope.Thread)
    public static class QueryExecutionState {

        /** Query shape under measurement. */
        @Param({
                "EXACT_AND",
                "EXACT_OR",
                "NEGATIVE_FILTER",
                "PREFIX_AND",
                "PREFIX_OR",
                "NEGATIVE_PREFIX_FILTER",
                "TOP_N_TIES",
                "FIELD_LENGTH_SKEW",
                "RECOVERED_EXACT",
                "DIAGNOSTICS_DISCLOSURE"
        })
        public String queryShape;

        /** Number of active barrels in the deterministic snapshot. */
        @Param({"1", "8", "32"})
        public int activeBarrelCount;

        /** Number of accepted prefix terms returned by the prefix expansion port. */
        @Param({"2", "16"})
        public int acceptedPrefixTerms;

        /** Live-document density used by the execution barrel. */
        @Param({"ALL_LIVE", "HALF_LIVE"})
        public String liveDocsDensity;

        /** Top-N retention bound. */
        @Param({"10", "100"})
        public int topN;

        /** Selected G9 scalar scorer model. */
        @Param({"BM25", "TF_IDF"})
        public String scoringModel;

        private QueryStringExactExecutor executor;
        private QueryStringExecutionContext context;
        private QueryStringExactExecutionRequest request;

        /**
         * Creates query execution benchmark state for JMH.
         *
         * <p>All mutable arrays, query requests, and execution ports are initialized in
         * {@link #setUp()} so each trial receives deterministic state owned by the benchmark
         * thread.</p>
         */
        public QueryExecutionState() {
            // Required public constructor for JMH.
        }

        /**
         * Builds deterministic benchmark state outside measured operations.
         */
        @Setup(Level.Trial)
        public void setUp() {
            final boolean skewedLengths = "FIELD_LENGTH_SKEW".equals(this.queryShape);
            final boolean halfLive = "HALF_LIVE".equals(this.liveDocsDensity);
            final PrefixExpansionOptions prefixOptions = prefixOptions(this.queryShape);
            final BenchmarkSnapshot snapshot = new BenchmarkSnapshot(
                    this.activeBarrelCount,
                    this.acceptedPrefixTerms,
                    halfLive,
                    skewedLengths,
                    prefixOptions);
            final boolean recovering = "RECOVERED_EXACT".equals(this.queryShape);
            final SearchOptions options = SearchOptions.defaults()
                    .withPrefixExpansionOptions(prefixOptions)
                    .withQueryStringOptions(new QueryStringSearchOptions(FIELD_NAME, recovering))
                    .withScoringOptions(scoringOptions(this.scoringModel));
            this.executor = new QueryStringExactExecutor();
            this.context = new QueryStringExecutionContext(snapshot, BenchmarkPrefixNormalizer.INSTANCE);
            this.request = new QueryStringExactExecutionRequest(
                    queryForShape(this.queryShape),
                    this.topN,
                    options,
                    schema(),
                    HASH,
                    BenchmarkExactNormalizer.INSTANCE);
        }
    }

    /**
     * Top-N collector benchmark parameters.
     */
    @State(Scope.Thread)
    public static class CollectorState {

        /** Number of candidate scores offered to the collector. */
        @Param({"128", "4096"})
        public int candidateCount;

        /** Retained hit limit. */
        @Param({"10", "100"})
        public int topN;

        /** Active barrel count used for deterministic tie-breaking. */
        @Param({"1", "16"})
        public int activeBarrelCount;

        private int maxDoc;
        private double[] scores;
        private double[] retainedScores;
        private int[] retainedBarrelOrders;
        private long[] retainedBarrelIds;
        private long[] retainedBarrelGenerations;
        private int[] retainedLocalDocIds;

        /**
         * Creates top-N collector benchmark state for JMH.
         *
         * <p>The constructor does not allocate candidate storage; setup allocates deterministic
         * state according to the active parameters.</p>
         */
        public CollectorState() {
            // Required public constructor for JMH.
        }

        /**
         * Builds deterministic candidate scores outside measured operations.
         */
        @Setup(Level.Trial)
        public void setUp() {
            this.maxDoc = Math.max(128, this.candidateCount / Math.max(1, this.activeBarrelCount));
            this.scores = new double[this.candidateCount];
            for (int index = 0; index < this.scores.length; index++) {
                this.scores[index] = 1.0D + (double) (index % 17);
            }
            this.retainedScores = new double[this.topN];
            this.retainedBarrelOrders = new int[this.topN];
            this.retainedBarrelIds = new long[this.topN];
            this.retainedBarrelGenerations = new long[this.topN];
            this.retainedLocalDocIds = new int[this.topN];
        }
    }

    /**
     * Cursor benchmark parameters.
     */
    @State(Scope.Thread)
    public static class CursorState {

        /** Posting count in the deterministic cursor. */
        @Param({"128", "4096"})
        public int postingCount;

        /** Target spacing for {@code advanceTo}. */
        @Param({"1", "7", "31"})
        public int targetStride;

        private int[] localDocIds;
        private int[] frequencies;
        private int[] targets;

        /**
         * Creates posting cursor benchmark state for JMH.
         *
         * <p>Posting and target arrays are owned by this state object and are rebuilt by
         * {@link #setUp()} according to the active parameters.</p>
         */
        public CursorState() {
            // Required public constructor for JMH.
        }

        /**
         * Builds deterministic posting and target arrays outside measured operations.
         */
        @Setup(Level.Invocation)
        public void setUp() {
            this.localDocIds = new int[this.postingCount];
            this.frequencies = new int[this.postingCount];
            this.targets = new int[this.postingCount];
            for (int index = 0; index < this.postingCount; index++) {
                this.localDocIds[index] = index * 2;
                this.frequencies[index] = 1 + (index & 3);
                this.targets[index] = index * this.targetStride;
            }
        }
    }

    private static String queryForShape(final String shape) {
        return switch (shape) {
            case "EXACT_AND" -> "alpha beta";
            case "EXACT_OR" -> "alpha || beta";
            case "NEGATIVE_FILTER" -> "alpha -gamma";
            case "PREFIX_AND" -> "alp* beta";
            case "PREFIX_OR" -> "alp* || beta";
            case "NEGATIVE_PREFIX_FILTER" -> "alpha -alp*";
            case "TOP_N_TIES" -> "alpha || beta || gamma";
            case "FIELD_LENGTH_SKEW" -> "alpha || alp*";
            case "RECOVERED_EXACT" -> "alpha ||";
            case "DIAGNOSTICS_DISCLOSURE" -> "alp*";
            default -> throw new IllegalArgumentException("Unsupported queryShape: " + shape);
        };
    }

    private static PrefixExpansionOptions prefixOptions(final String shape) {
        if ("DIAGNOSTICS_DISCLOSURE".equals(shape)) {
            return PrefixExpansionOptions.defaults()
                    .withAcceptedTermDisclosurePolicy(
                            PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES);
        }
        return PrefixExpansionOptions.defaults()
                .withDegradedExecutionPolicy(PrefixExpansionDegradedExecutionPolicy.FAIL_CLOSED);
    }

    private static ScoringOptions scoringOptions(final String scoringModel) {
        return switch (scoringModel) {
            case "BM25" -> ScoringOptions.defaults();
            case "TF_IDF" -> ScoringOptions.tfIdf();
            default -> throw new IllegalArgumentException("Unsupported scoringModel: " + scoringModel);
        };
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        ANALYZER_ID,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.PREFIX_SEARCH))),
                List.of(),
                List.of(ANALYZER));
    }

    private static AnalyzerProfileDescriptor analyzer() {
        return new AnalyzerProfileDescriptor(
                "g7g-jmh",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static long[] hash(final String term) {
        final byte[] bytes = bytes(term);
        final long[] destination = new long[2];
        HASH.hashInto(ANALYZER_ID, bytes, 0, bytes.length, destination);
        return destination;
    }

    private static final class BenchmarkSnapshot implements PrefixExpansionContext {

        private static final int MAX_DOC = 512;

        private final BenchmarkBarrel[] barrels;
        private final PrefixExpansionResult prefixExpansionResult;

        private BenchmarkSnapshot(
                final int activeBarrelCount,
                final int acceptedPrefixTerms,
                final boolean halfLive,
                final boolean skewedLengths,
                final PrefixExpansionOptions options) {
            this.barrels = new BenchmarkBarrel[activeBarrelCount];
            final String[] prefixTerms = prefixTerms(acceptedPrefixTerms);
            final String[] allTerms = allTerms(prefixTerms);
            for (int barrelIndex = 0; barrelIndex < this.barrels.length; barrelIndex++) {
                this.barrels[barrelIndex] = new BenchmarkBarrel(
                        barrelIndex,
                        halfLive,
                        skewedLengths,
                        allTerms);
            }
            this.prefixExpansionResult = prefixExpansion(prefixTerms, this.barrels.length, options);
        }

        @Override
        public int barrelCount() {
            return this.barrels.length;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            return this.barrels[index];
        }

        @Override
        public PrefixExpansionResult expandPrefix(final PrefixExpansionRequest request) {
            Objects.requireNonNull(request, "request");
            return this.prefixExpansionResult;
        }

        private static String[] prefixTerms(final int acceptedPrefixTerms) {
            final String[] terms = new String[acceptedPrefixTerms];
            terms[0] = "alpha";
            for (int index = 1; index < terms.length; index++) {
                terms[index] = "alpine" + index;
            }
            return terms;
        }

        private static String[] allTerms(final String[] prefixTerms) {
            final String[] terms = new String[prefixTerms.length + 2];
            System.arraycopy(prefixTerms, 0, terms, 0, prefixTerms.length);
            terms[prefixTerms.length] = "beta";
            terms[prefixTerms.length + 1] = "gamma";
            return terms;
        }

        private static PrefixExpansionResult prefixExpansion(
                final String[] prefixTerms,
                final int barrelCount,
                final PrefixExpansionOptions options) {
            final long[] highs = new long[prefixTerms.length];
            final long[] lows = new long[prefixTerms.length];
            final ArrayList<PrefixExpandedTerm> acceptedTerms = new ArrayList<>(prefixTerms.length);
            for (int index = 0; index < prefixTerms.length; index++) {
                final long[] hash = hash(prefixTerms[index]);
                highs[index] = hash[0];
                lows[index] = hash[1];
                if (options.acceptedTermDisclosurePolicy()
                        == PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES) {
                    acceptedTerms.add(new PrefixExpandedTerm(new TermHash(hash[0], hash[1]), bytes(prefixTerms[index])));
                }
            }
            final boolean[] participatingBarrels = new boolean[barrelCount];
            for (int index = 0; index < participatingBarrels.length; index++) {
                participatingBarrels[index] = true;
            }
            final PrefixAcceptedTermDisclosureStatus disclosureStatus = acceptedTerms.isEmpty()
                    ? PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_POLICY
                    : PrefixAcceptedTermDisclosureStatus.EXPOSED;
            final PrefixExpansionDiagnostics diagnostics = new PrefixExpansionDiagnostics(
                    PrefixExpansionClauseKind.PREFIX_QUERY,
                    FIELD_ID,
                    bytes("alp"),
                    options.strategy(),
                    options.requestedExpansionLimit(),
                    prefixTerms.length,
                    0L,
                    prefixTerms.length,
                    true,
                    false,
                    false,
                    barrelCount,
                    barrelCount,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    false,
                    disclosureStatus,
                    acceptedTerms,
                    PrefixExpansionFailureReason.NONE);
            return PrefixExpansionResult.success(
                    FIELD_ID,
                    options.scoringMode(),
                    prefixTerms.length,
                    highs,
                    lows,
                    participatingBarrels,
                    new SearchDiagnostics(List.of(diagnostics)));
        }
    }

    private static final class BenchmarkBarrel implements ExecutionBarrel {

        private final long barrelId;
        private final int maxDoc;
        private final boolean halfLive;
        private final boolean skewedLengths;
        private final BenchmarkPostings[] postings;
        private final ExecutionScoringStatistics scoringStatistics;

        private BenchmarkBarrel(
                final long barrelId,
                final boolean halfLive,
                final boolean skewedLengths,
                final String[] terms) {
            this.maxDoc = BenchmarkSnapshot.MAX_DOC;
            this.barrelId = barrelId;
            this.halfLive = halfLive;
            this.skewedLengths = skewedLengths;
            this.postings = new BenchmarkPostings[terms.length];
            for (int index = 0; index < terms.length; index++) {
                this.postings[index] = postingsFor(terms[index], index);
            }
            this.scoringStatistics = new BenchmarkScoringStatistics(this);
        }

        private BenchmarkBarrel(final int maxDoc, final BenchmarkPostings[] postings) {
            this.maxDoc = maxDoc;
            this.barrelId = 0L;
            this.halfLive = false;
            this.skewedLengths = false;
            this.postings = postings;
            this.scoringStatistics = new BenchmarkScoringStatistics(this);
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
            return this.maxDoc;
        }

        @Override
        public ExecutionTermEntry bindExactTerm(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            final BenchmarkPostings postings = find(termHashHigh, termHashLow);
            if (postings == null) {
                return ExecutionTermEntry.absent(fieldId, termHashHigh, termHashLow);
            }
            return new BenchmarkTermEntry(fieldId, termHashHigh, termHashLow, postings);
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IndexOutOfBoundsException("localDocId is outside the benchmark barrel.");
            }
            return !this.halfLive || (localDocId & 1) == 0;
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

        private BenchmarkPostings find(final long high, final long low) {
            for (final BenchmarkPostings candidate : this.postings) {
                if (candidate.termHashHigh == high && candidate.termHashLow == low) {
                    return candidate;
                }
            }
            return null;
        }

        private static BenchmarkPostings postingsFor(final String term, final int ordinal) {
            final int stride = 3 + (ordinal % 7);
            final int offset = ordinal % stride;
            int count = 0;
            for (int localDocId = offset; localDocId < BenchmarkSnapshot.MAX_DOC; localDocId += stride) {
                count++;
            }
            final int[] localDocIds = new int[count];
            final int[] frequencies = new int[count];
            int index = 0;
            for (int localDocId = offset; localDocId < BenchmarkSnapshot.MAX_DOC; localDocId += stride) {
                localDocIds[index] = localDocId;
                frequencies[index] = 1 + ((localDocId + ordinal) & 3);
                index++;
            }
            final long[] hash = hash(term);
            return new BenchmarkPostings(hash[0], hash[1], localDocIds, frequencies);
        }
    }

    private static final class BenchmarkScoringStatistics implements ExecutionScoringStatistics {

        private final BenchmarkBarrel barrel;
        private final long fieldLengthSum;

        private BenchmarkScoringStatistics(final BenchmarkBarrel barrel) {
            this.barrel = barrel;
            this.fieldLengthSum = fieldLengthSum(barrel);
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
            return ExecutionScoringFieldStatistics.measured(this.barrel.maxDoc(), this.fieldLengthSum);
        }

        @Override
        public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
            return ExecutionDocumentFieldStatistics.measuredInt32FieldLength();
        }

        @Override
        public long termDocumentFrequency(final int fieldId, final long termHashHigh, final long termHashLow) {
            final BenchmarkPostings postings = this.barrel.find(termHashHigh, termHashLow);
            return postings == null ? 0L : postings.localDocIds.length;
        }

        @Override
        public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
            Objects.requireNonNull(target, "target");
            target.bindMeasuredInt32(this.barrel.maxDoc(), this::lengthOrUnavailable);
            return true;
        }

        private int lengthOrUnavailable(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.barrel.maxDoc()) {
                throw new IndexOutOfBoundsException("localDocId is outside the benchmark barrel.");
            }
            return this.barrel.skewedLengths ? 1 + (localDocId & 63) : 8;
        }

        private static long fieldLengthSum(final BenchmarkBarrel barrel) {
            long sum = 0L;
            for (int localDocId = 0; localDocId < barrel.maxDoc(); localDocId++) {
                sum += barrel.skewedLengths ? 1 + (localDocId & 63) : 8;
            }
            return sum;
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

        private final long termHashHigh;
        private final long termHashLow;
        private final int[] localDocIds;
        private final int[] frequencies;

        private BenchmarkPostings(
                final long termHashHigh,
                final long termHashLow,
                final int[] localDocIds,
                final int[] frequencies) {
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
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
            if (this.index >= this.localDocIds.length) {
                return NO_MORE_DOCS;
            }
            this.index++;
            if (this.index >= this.localDocIds.length) {
                return NO_MORE_DOCS;
            }
            return this.localDocIds[this.index];
        }

        @Override
        public int advanceTo(final int targetLocalDocId) {
            if (targetLocalDocId < 0) {
                throw new IllegalArgumentException("targetLocalDocId must be non-negative: " + targetLocalDocId);
            }
            if (this.index >= 0
                    && this.index < this.localDocIds.length
                    && this.localDocIds[this.index] >= targetLocalDocId) {
                return this.localDocIds[this.index];
            }
            int nextIndex = this.index < 0 ? 0 : this.index + 1;
            while (nextIndex < this.localDocIds.length && this.localDocIds[nextIndex] < targetLocalDocId) {
                nextIndex++;
            }
            this.index = nextIndex;
            if (this.index >= this.localDocIds.length) {
                return NO_MORE_DOCS;
            }
            return this.localDocIds[this.index];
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

    private enum BenchmarkExactNormalizer implements ExactTermNormalizer {
        INSTANCE;

        @Override
        public ExactTermNormalizationResult normalizeExactTerm(final ExactTermNormalizationRequest request) {
            return ExactTermNormalizationResult.success(bytes(request.term()));
        }
    }

    private enum BenchmarkPrefixNormalizer implements PrefixNormalizer {
        INSTANCE;

        @Override
        public PrefixNormalizationResult normalizePrefix(final PrefixNormalizationRequest request) {
            return PrefixNormalizationResult.success(request.indexAnalyzer().analyzerId(), bytes(request.prefix()));
        }
    }

    private static final class BenchmarkTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            final long[] destination = new long[2];
            hashInto(analyzerId, normalizedTermBytes, offset, length, destination);
            return new TermHash(destination[0], destination[1]);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            Objects.requireNonNull(analyzerId, "analyzerId");
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            TermHashFunction.requireHashDestination(destination);
            long high = 0x9E3779B97F4A7C15L ^ analyzerId.highHigh() ^ analyzerId.lowHigh();
            long low = 0xC2B2AE3D27D4EB4FL ^ analyzerId.highLow() ^ analyzerId.lowLow();
            for (int index = offset; index < offset + length; index++) {
                final long value = normalizedTermBytes[index] & 0xFFL;
                high = (high ^ value) * 0x100000001B3L;
                low = Long.rotateLeft(low + value + high, 17);
            }
            destination[0] = high;
            destination[1] = low;
        }
    }
}

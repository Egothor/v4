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
import org.egothor.kernel.api.query.PhraseProximityOptions;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosureStatus;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionDiagnostics;
import org.egothor.kernel.api.query.PrefixExpansionFailureReason;
import org.egothor.kernel.api.query.PrefixExpansionStrategy;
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
 * JMH source coverage for Gamma G9 public phrase/proximity query execution.
 *
 * <p>The fixture uses deterministic in-memory execution ports so this benchmark source compiles in
 * {@code kernel-query-execution} without depending on resident storage. It covers public
 * query-string parse, whole-clause phrase/proximity binding, component posting conjunction,
 * candidate-only positional verification, count-mode match-count input for phrase/proximity
 * scoring, negative phrase/proximity filters, exact and prefix Boolean filters, phrase length,
 * repeated and overlapping terms, proximity distance, liveDocs density, active barrel count, G9
 * score-aware top-N retention, and verifier allocation profile readiness through the module's
 * configured JMH GC profiler. These sources are compile-only milestone coverage and do not claim
 * production benchmark results.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
public class QueryStringPhraseProximityExecutionBenchmark {

    private static final int FIELD_ID = 2;
    private static final String FIELD_NAME = "body";
    private static final int MAX_DOC = 512;
    private static final AnalyzerProfileDescriptor ANALYZER = analyzer();
    private static final AnalyzerId ANALYZER_ID = ANALYZER.analyzerId();
    private static final BenchmarkHash HASH = new BenchmarkHash();
    private static final String[] PHRASE_TERMS = {"alpha", "beta", "gamma", "delta", "epsilon", "zeta"};
    private static final String[] INDEX_TERMS = {"alpha", "beta", "gamma", "delta", "epsilon", "zeta", "alpine"};
    private static final int ALPHA_TERM_INDEX = 0;
    private static final int BETA_TERM_INDEX = 1;
    private static final int GAMMA_TERM_INDEX = 2;
    private static final int DELTA_TERM_INDEX = 3;
    private static final int ALPINE_TERM_INDEX = 6;
    private static final long[] TERM_HASH_HIGHS = termHashWords(0);
    private static final long[] TERM_HASH_LOWS = termHashWords(1);

    /**
     * Creates a benchmark fixture instance for JMH.
     */
    public QueryStringPhraseProximityExecutionBenchmark() {
        // Required public constructor for JMH.
    }

    /**
     * Measures public query-string parse, bind, candidate conjunction, positional verification,
     * G9 phrase/proximity scoring, and top-N retention for phrase/proximity query shapes.
     *
     * @param state deterministic public query execution fixture
     * @return query execution result consumed by JMH
     */
    @Benchmark
    public QueryStringExactExecutionResult parseBindVerifyAndExecute(final QueryExecutionState state) {
        return state.executor.execute(state.context, state.request);
    }

    /**
     * Measures scalar phrase verification directly over reusable primitive position windows.
     *
     * @param state deterministic verifier fixture
     * @param blackhole JMH blackhole receiving verification statuses
     */
    @Benchmark
    public void verifyPhraseCandidates(final VerifierState state, final Blackhole blackhole) {
        state.phraseBudget.reset();
        for (int localDocId = 0; localDocId < state.candidateCount; localDocId++) {
            blackhole.consume(state.verifier.verifyPhrase(
                    0,
                    FIELD_ID,
                    state.termHashHighs,
                    state.termHashLows,
                    state.phraseLength,
                    localDocId));
        }
    }

    /**
     * Measures count-mode phrase verification used as actual tf input by G9 phrase scoring.
     *
     * @param state deterministic verifier fixture
     * @param blackhole JMH blackhole receiving statuses and counts
     */
    @Benchmark
    public void countPhraseCandidates(final VerifierState state, final Blackhole blackhole) {
        state.phraseBudget.reset();
        for (int localDocId = 0; localDocId < state.candidateCount; localDocId++) {
            blackhole.consume(state.verifier.countPhraseMatches(
                    0,
                    FIELD_ID,
                    state.termHashHighs,
                    state.termHashLows,
                    state.phraseLength,
                    localDocId));
            blackhole.consume(state.verifier.matchCount(0));
        }
    }

    /**
     * Measures scalar ordered proximity verification directly over reusable primitive position
     * windows.
     *
     * @param state deterministic verifier fixture
     * @param blackhole JMH blackhole receiving verification statuses
     */
    @Benchmark
    public void verifyProximityCandidates(final VerifierState state, final Blackhole blackhole) {
        state.proximityBudget.reset();
        for (int localDocId = 0; localDocId < state.candidateCount; localDocId++) {
            blackhole.consume(state.proximityVerifier.verifyOrderedProximity(
                    0,
                    FIELD_ID,
                    state.termHashHighs[0],
                    state.termHashLows[0],
                    state.termHashHighs[1],
                    state.termHashLows[1],
                    state.proximityDistance,
                    localDocId));
        }
    }

    /**
     * Measures count-mode ordered proximity verification used as actual tf input by G9 proximity
     * scoring.
     *
     * @param state deterministic verifier fixture
     * @param blackhole JMH blackhole receiving statuses and counts
     */
    @Benchmark
    public void countProximityCandidates(final VerifierState state, final Blackhole blackhole) {
        state.proximityBudget.reset();
        for (int localDocId = 0; localDocId < state.candidateCount; localDocId++) {
            blackhole.consume(state.proximityVerifier.countOrderedProximityMatches(
                    0,
                    FIELD_ID,
                    state.termHashHighs[0],
                    state.termHashLows[0],
                    state.termHashHighs[1],
                    state.termHashLows[1],
                    state.proximityDistance,
                    localDocId));
            blackhole.consume(state.proximityVerifier.matchCount(0));
        }
    }

    /**
     * Public query execution benchmark parameters.
     */
    @State(Scope.Thread)
    public static class QueryExecutionState {

        /** Query shape under measurement. */
        @Param({
                "PHRASE",
                "STOPWORD_COMPACTED_PHRASE",
                "REPEATED_PHRASE",
                "OVERLAPPING_PHRASE",
                "PROXIMITY",
                "NEGATIVE_PHRASE_FILTER",
                "EXACT_AND_PHRASE",
                "PREFIX_AND_PHRASE",
                "TOP_N_TIES"
        })
        public String queryShape;

        /** Number of active barrels in the deterministic snapshot. */
        @Param({"1", "8", "32"})
        public int activeBarrelCount;

        /** Live-document density used by the benchmark barrels. */
        @Param({"ALL_LIVE", "HALF_LIVE"})
        public String liveDocsDensity;

        /** Posting selectivity used for component candidate lists. */
        @Param({"RARE", "COMMON"})
        public String candidateSelectivity;

        /** Number of decoded positions available per candidate term. */
        @Param({"2", "16", "128"})
        public int positionsPerCandidate;

        /** Phrase length used by the PHRASE shape. */
        @Param({"2", "4", "6"})
        public int phraseLength;

        /** Ordered proximity distance used by the PROXIMITY shape. */
        @Param({"0", "3", "16"})
        public int proximityDistance;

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
         * Creates public query execution benchmark state for JMH.
         */
        public QueryExecutionState() {
            // Required public constructor for JMH.
        }

        /**
         * Builds deterministic query, posting, and positional state outside measured operations.
         */
        @Setup(Level.Trial)
        public void setUp() {
            final boolean halfLive = "HALF_LIVE".equals(this.liveDocsDensity);
            final int stride = "RARE".equals(this.candidateSelectivity) ? 8 : 2;
            final BenchmarkSnapshot snapshot = new BenchmarkSnapshot(
                    this.activeBarrelCount,
                    halfLive,
                    stride,
                    this.positionsPerCandidate,
                    this.queryShape,
                    this.proximityDistance);
            final SearchOptions options = SearchOptions.defaults()
                    .withQueryStringOptions(QueryStringSearchOptions.strictDefaultField(FIELD_NAME))
                    .withScoringOptions(scoringOptions(this.scoringModel));
            this.executor = new QueryStringExactExecutor();
            this.context = new QueryStringExecutionContext(
                    snapshot,
                    BenchmarkPrefixNormalizer.INSTANCE,
                    BenchmarkPhraseProximityNormalizer.INSTANCE,
                    snapshot);
            this.request = new QueryStringExactExecutionRequest(
                    queryForShape(this.queryShape, this.phraseLength, this.proximityDistance),
                    this.topN,
                    options,
                    schema(),
                    HASH,
                    BenchmarkExactNormalizer.INSTANCE);
        }
    }

    /**
     * Direct verifier benchmark parameters.
     */
    @State(Scope.Thread)
    public static class VerifierState {

        /** Candidate document count to verify. */
        @Param({"128", "4096"})
        public int candidateCount;

        /** Phrase length used by direct verifier calls. */
        @Param({"2", "4", "6"})
        public int phraseLength;

        /** Positions available for each term and candidate. */
        @Param({"2", "16", "128"})
        public int positionsPerCandidate;

        /** Ordered proximity distance used by direct verifier calls. */
        @Param({"0", "3", "16"})
        public int proximityDistance;

        /** Reusable primitive position-window size. */
        @Param({"8", "128"})
        public int windowSize;

        private PhraseProximityVerifier verifier;
        private PhraseProximityVerifier proximityVerifier;
        private PhraseProximityVerificationBudget phraseBudget;
        private PhraseProximityVerificationBudget proximityBudget;
        private long[] termHashHighs;
        private long[] termHashLows;

        /**
         * Creates direct verifier benchmark state for JMH.
         */
        public VerifierState() {
            // Required public constructor for JMH.
        }

        /**
         * Builds one verifier and its reusable cursor/window state outside measured operations.
         */
        @Setup(Level.Trial)
        public void setUp() {
            this.termHashHighs = new long[this.phraseLength];
            this.termHashLows = new long[this.phraseLength];
            for (int index = 0; index < this.phraseLength; index++) {
                this.termHashHighs[index] = TERM_HASH_HIGHS[index];
                this.termHashLows[index] = TERM_HASH_LOWS[index];
            }
            final PhraseProximityOptions options = PhraseProximityOptions.defaults()
                    .withPositionWindowSize(this.windowSize);
            this.phraseBudget = new PhraseProximityVerificationBudget(options);
            this.proximityBudget = new PhraseProximityVerificationBudget(options);
            this.verifier = new PhraseProximityVerifier(
                    new BenchmarkPositionAccess(0, this.positionsPerCandidate, "PHRASE", this.proximityDistance),
                    options,
                    1,
                    this.phraseBudget,
                    this.phraseLength);
            this.proximityVerifier = new PhraseProximityVerifier(
                    new BenchmarkPositionAccess(0, this.positionsPerCandidate, "PROXIMITY", this.proximityDistance),
                    options,
                    1,
                    this.proximityBudget,
                    this.phraseLength);
        }
    }

    private static String queryForShape(
            final String shape,
            final int phraseLength,
            final int proximityDistance) {
        return switch (shape) {
            case "PHRASE" -> quote(phraseTerms(phraseLength));
            case "STOPWORD_COMPACTED_PHRASE" -> "\"alpha the beta\"";
            case "REPEATED_PHRASE" -> "\"alpha beta alpha\"";
            case "OVERLAPPING_PHRASE" -> "\"alpha alpha alpha\"";
            case "PROXIMITY" -> "[alpha " + proximityDistance + " beta]";
            case "NEGATIVE_PHRASE_FILTER" -> "gamma -\"alpha beta\"";
            case "EXACT_AND_PHRASE" -> "gamma \"alpha beta\"";
            case "PREFIX_AND_PHRASE" -> "al* \"beta gamma\"";
            case "TOP_N_TIES" -> "\"alpha beta\" || \"gamma delta\"";
            default -> throw new IllegalArgumentException("Unsupported queryShape: " + shape);
        };
    }

    private static String[] phraseTerms(final int phraseLength) {
        final String[] terms = new String[phraseLength];
        System.arraycopy(PHRASE_TERMS, 0, terms, 0, terms.length);
        return terms;
    }

    private static String quote(final String[] terms) {
        final StringBuilder builder = new StringBuilder(terms.length * 8);
        builder.append('"');
        for (int index = 0; index < terms.length; index++) {
            if (index > 0) {
                builder.append(' ');
            }
            builder.append(terms[index]);
        }
        builder.append('"');
        return builder.toString();
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(FIELD_ID),
                        FIELD_NAME,
                        ANALYZER_ID,
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.PREFIX_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(),
                List.of(ANALYZER));
    }

    private static AnalyzerProfileDescriptor analyzer() {
        return new AnalyzerProfileDescriptor(
                "g9f-jmh",
                FormatTokenizerDescriptor.plainText("g9f", Map.of()),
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

    private static long[] termHashWords(final int wordIndex) {
        final long[] words = new long[INDEX_TERMS.length];
        for (int index = 0; index < INDEX_TERMS.length; index++) {
            words[index] = hash(INDEX_TERMS[index])[wordIndex];
        }
        return words;
    }

    private static ScoringOptions scoringOptions(final String scoringModel) {
        return switch (scoringModel) {
            case "BM25" -> ScoringOptions.defaults();
            case "TF_IDF" -> ScoringOptions.tfIdf();
            default -> throw new IllegalArgumentException("Unsupported scoringModel: " + scoringModel);
        };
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

    private enum BenchmarkPhraseProximityNormalizer implements PhraseProximityNormalizer {
        INSTANCE;

        @Override
        public PhraseProximityNormalizationResult normalizePhraseProximity(
                final PhraseProximityNormalizationRequest request) {
            final String[] sourceTerms = splitTerms(request.text());
            final ArrayList<String> retainedTerms = new ArrayList<>(sourceTerms.length);
            for (final String term : sourceTerms) {
                if (!"the".equals(term)) {
                    retainedTerms.add(term);
                }
            }
            if (retainedTerms.isEmpty()) {
                return PhraseProximityNormalizationResult.failure(
                        PhraseProximityNormalizationStatus.NO_RETAINED_TERMS,
                        request.indexAnalyzer().analyzerId());
            }
            final boolean exactLiteral = request.mode() == PhraseProximityNormalizationMode.PHRASE
                    && retainedTerms.size() == 1
                    && sourceTerms.length == 1;
            return success(request.indexAnalyzer().analyzerId(), retainedTerms, exactLiteral);
        }

        private static PhraseProximityNormalizationResult success(
                final AnalyzerId analyzerId,
                final List<String> terms,
                final boolean exactLiteral) {
            int byteCount = 0;
            final byte[][] encoded = new byte[terms.size()][];
            for (int index = 0; index < encoded.length; index++) {
                encoded[index] = bytes(terms.get(index));
                byteCount += encoded[index].length;
            }
            final byte[] packed = new byte[byteCount];
            final int[] offsets = new int[encoded.length];
            final int[] lengths = new int[encoded.length];
            int offset = 0;
            for (int index = 0; index < encoded.length; index++) {
                offsets[index] = offset;
                lengths[index] = encoded[index].length;
                System.arraycopy(encoded[index], 0, packed, offset, encoded[index].length);
                offset += encoded[index].length;
            }
            return PhraseProximityNormalizationResult.success(analyzerId, packed, offsets, lengths, exactLiteral);
        }

        private static String[] splitTerms(final String text) {
            final ArrayList<String> terms = new ArrayList<>(4);
            int cursor = 0;
            while (cursor < text.length()) {
                while (cursor < text.length() && text.charAt(cursor) == ' ') {
                    cursor++;
                }
                final int start = cursor;
                while (cursor < text.length() && text.charAt(cursor) != ' ') {
                    cursor++;
                }
                if (start < cursor) {
                    terms.add(text.substring(start, cursor));
                }
            }
            return terms.toArray(String[]::new);
        }
    }

    private static final class BenchmarkSnapshot implements PrefixExpansionContext, ExecutionPositionalSnapshot {

        private final BenchmarkBarrel[] barrels;
        private final int positionsPerCandidate;
        private final String queryShape;
        private final int proximityDistance;
        private final PrefixExpansionResult prefixExpansionResult;

        private BenchmarkSnapshot(
                final int activeBarrelCount,
                final boolean halfLive,
                final int postingStride,
                final int positionsPerCandidate,
                final String queryShape,
                final int proximityDistance) {
            this.barrels = new BenchmarkBarrel[activeBarrelCount];
            for (int index = 0; index < this.barrels.length; index++) {
                this.barrels[index] = new BenchmarkBarrel(index, halfLive, postingStride);
            }
            this.positionsPerCandidate = positionsPerCandidate;
            this.queryShape = queryShape;
            this.proximityDistance = proximityDistance;
            this.prefixExpansionResult = prefixExpansionResult(activeBarrelCount);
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
            return this.prefixExpansionResult;
        }

        private static PrefixExpansionResult prefixExpansionResult(final int barrelCount) {
            final long[] highs = {
                    TERM_HASH_HIGHS[ALPHA_TERM_INDEX],
                    TERM_HASH_HIGHS[ALPINE_TERM_INDEX]
            };
            final long[] lows = {
                    TERM_HASH_LOWS[ALPHA_TERM_INDEX],
                    TERM_HASH_LOWS[ALPINE_TERM_INDEX]
            };
            final boolean[] participatingBarrels = new boolean[barrelCount];
            for (int index = 0; index < participatingBarrels.length; index++) {
                participatingBarrels[index] = true;
            }
            final PrefixExpansionDiagnostics diagnostics = new PrefixExpansionDiagnostics(
                    PrefixExpansionClauseKind.PREFIX_QUERY,
                    FIELD_ID,
                    bytes("al"),
                    PrefixExpansionStrategy.COMPLETE,
                    32,
                    highs.length,
                    0L,
                    highs.length,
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
                    PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_POLICY,
                    List.of(),
                    PrefixExpansionFailureReason.NONE);
            return PrefixExpansionResult.success(
                    FIELD_ID,
                    PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES,
                    highs.length,
                    highs,
                    lows,
                    participatingBarrels,
                    new SearchDiagnostics(List.of(diagnostics)));
        }

        @Override
        public ExecutionPositionAccess openPositionAccess(final int barrelOrdinal) {
            Objects.checkIndex(barrelOrdinal, this.barrels.length);
            return new BenchmarkPositionAccess(
                    barrelOrdinal,
                    this.positionsPerCandidate,
                    this.queryShape,
                    this.proximityDistance);
        }
    }

    private static final class BenchmarkBarrel implements ExecutionBarrel {

        private final long barrelId;
        private final boolean halfLive;
        private final BenchmarkPostings[] postings;
        private final ExecutionScoringStatistics scoringStatistics;

        private BenchmarkBarrel(
                final long barrelId,
                final boolean halfLive,
                final int postingStride) {
            this.barrelId = barrelId;
            this.halfLive = halfLive;
            this.postings = new BenchmarkPostings[INDEX_TERMS.length];
            for (int index = 0; index < this.postings.length; index++) {
                this.postings[index] = BenchmarkPostings.create(TERM_HASH_LOWS[index], postingStride);
            }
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
            return MAX_DOC;
        }

        @Override
        public ExecutionTermEntry bindExactTerm(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            final BenchmarkPostings selectedPostings = postingsFor(termHashLow);
            if (selectedPostings.localDocIds.length == 0) {
                return ExecutionTermEntry.absent(fieldId, termHashHigh, termHashLow);
            }
            return new BenchmarkTermEntry(fieldId, termHashHigh, termHashLow, selectedPostings);
        }

        @Override
        public boolean isLive(final int localDocId) {
            return !this.halfLive || (localDocId & 1) == 0;
        }

        @Override
        public ExecutionScoringStatistics scoringStatistics() {
            return this.scoringStatistics;
        }

        @Override
        public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
            sink.accept(this.barrelId, 0L, localDocId);
        }

        private BenchmarkPostings postingsFor(final long termHashLow) {
            for (int index = 0; index < TERM_HASH_LOWS.length; index++) {
                if (TERM_HASH_LOWS[index] == termHashLow) {
                    return this.postings[index];
                }
            }
            return BenchmarkPostings.EMPTY;
        }
    }

    private static final class BenchmarkScoringStatistics implements ExecutionScoringStatistics {

        private final BenchmarkBarrel barrel;
        private final long fieldLengthSum;

        private BenchmarkScoringStatistics(final BenchmarkBarrel barrel) {
            this.barrel = barrel;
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
            return ExecutionScoringFieldStatistics.measured(this.barrel.maxDoc(), this.fieldLengthSum);
        }

        @Override
        public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
            return ExecutionDocumentFieldStatistics.measuredInt32FieldLength();
        }

        @Override
        public long termDocumentFrequency(final int fieldId, final long termHashHigh, final long termHashLow) {
            return this.barrel.postingsFor(termHashLow).localDocIds.length;
        }

        @Override
        public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
            Objects.requireNonNull(target, "target");
            target.bindMeasuredInt32(this.barrel.maxDoc(), this::lengthOrUnavailable);
            return true;
        }

        private int lengthOrUnavailable(final int localDocId) {
            return 8 + (localDocId & 7);
        }

        private static long fieldLengthSum() {
            long sum = 0L;
            for (int localDocId = 0; localDocId < MAX_DOC; localDocId++) {
                sum += 8 + (localDocId & 7);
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

        private static final BenchmarkPostings EMPTY = new BenchmarkPostings(new int[0], new int[0]);

        private final int[] localDocIds;
        private final int[] frequencies;

        private BenchmarkPostings(final int[] localDocIds, final int[] frequencies) {
            this.localDocIds = localDocIds;
            this.frequencies = frequencies;
        }

        private static BenchmarkPostings create(final long termHashLow, final int postingStride) {
            final int offset = Math.floorMod(termHashLow, postingStride);
            int count = 0;
            for (int localDocId = offset; localDocId < MAX_DOC; localDocId += postingStride) {
                count++;
            }
            final int[] localDocIds = new int[count];
            int output = 0;
            for (int localDocId = offset; localDocId < MAX_DOC; localDocId += postingStride) {
                localDocIds[output] = localDocId;
                output++;
            }
            final int[] frequencies = new int[localDocIds.length];
            for (int index = 0; index < frequencies.length; index++) {
                frequencies[index] = 1 + ((localDocIds[index] + (int) termHashLow) & 3);
            }
            return new BenchmarkPostings(localDocIds, frequencies);
        }
    }

    private static final class BenchmarkPositionAccess implements ExecutionPositionAccess {

        private final int barrelOrdinal;
        private final int positionsPerCandidate;
        private final String queryShape;
        private final int proximityDistance;

        private BenchmarkPositionAccess(
                final int barrelOrdinal,
                final int positionsPerCandidate,
                final String queryShape,
                final int proximityDistance) {
            this.barrelOrdinal = barrelOrdinal;
            this.positionsPerCandidate = positionsPerCandidate;
            this.queryShape = queryShape;
            this.proximityDistance = proximityDistance;
        }

        @Override
        public int barrelOrdinal() {
            return this.barrelOrdinal;
        }

        @Override
        public ExecutionPositionCursor openCursor() {
            return new BenchmarkPositionCursor(this);
        }

        @Override
        public void close() {
            // Benchmark access has no owned resources.
        }

        private int positionCount(final int localDocId) {
            if ("NEGATIVE_PHRASE_FILTER".equals(this.queryShape) && (localDocId & 3) == 1) {
                return 0;
            }
            return this.positionsPerCandidate;
        }

        private int positionAt(final long termHashLow, final int positionIndex) {
            final long alpha = TERM_HASH_LOWS[ALPHA_TERM_INDEX];
            final long beta = TERM_HASH_LOWS[BETA_TERM_INDEX];
            final long gamma = TERM_HASH_LOWS[GAMMA_TERM_INDEX];
            final long delta = TERM_HASH_LOWS[DELTA_TERM_INDEX];
            if ("OVERLAPPING_PHRASE".equals(this.queryShape) || termHashLow == alpha && positionIndex > 0) {
                return positionIndex;
            }
            if (termHashLow == alpha) {
                return 0;
            }
            if (termHashLow == beta) {
                return "PROXIMITY".equals(this.queryShape) ? this.proximityDistance + 1 : 1;
            }
            if (termHashLow == gamma) {
                return "PREFIX_AND_PHRASE".equals(this.queryShape) ? 1 : 2;
            }
            if (termHashLow == delta) {
                return 3;
            }
            return positionIndex;
        }
    }

    private static final class BenchmarkPositionCursor implements ExecutionPositionCursor {

        private final BenchmarkPositionAccess access;
        private long termHashLow;
        private int nextPositionIndex;
        private int positionShift;
        private int positionCount;
        private ExecutionPositionStatus status = ExecutionPositionStatus.EXHAUSTED;

        private BenchmarkPositionCursor(final BenchmarkPositionAccess access) {
            this.access = access;
        }

        @Override
        public ExecutionPositionStatus reset(
                final int barrelOrdinal,
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int localDocId,
                final int positionShift,
                final int maxDecodedPositions) {
            this.termHashLow = termHashLow;
            this.nextPositionIndex = 0;
            this.positionShift = positionShift;
            this.positionCount = this.access.positionCount(localDocId);
            if (this.positionCount == 0) {
                this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
            } else if (this.positionCount > maxDecodedPositions) {
                this.status = ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED;
            } else {
                this.status = ExecutionPositionStatus.SUCCESS;
            }
            return this.status;
        }

        @Override
        public int fillNext(final ExecutionPositionWindow window) {
            return fill(window, false, 0);
        }

        @Override
        public int advanceTo(final int transformedTarget, final ExecutionPositionWindow window) {
            return fill(window, true, transformedTarget);
        }

        @Override
        public ExecutionPositionStatus status() {
            return this.status;
        }

        private int fill(
                final ExecutionPositionWindow window,
                final boolean advance,
                final int transformedTarget) {
            Objects.requireNonNull(window, "window");
            if (this.status != ExecutionPositionStatus.SUCCESS) {
                return 0;
            }
            if (advance) {
                while (this.nextPositionIndex < this.positionCount
                        && transformedAt(this.nextPositionIndex) < transformedTarget) {
                    this.nextPositionIndex++;
                }
            }
            final int filled = Math.min(window.positions().length, this.positionCount - this.nextPositionIndex);
            for (int index = 0; index < filled; index++) {
                window.positions()[index] = this.access.positionAt(
                        this.termHashLow,
                        this.nextPositionIndex + index);
            }
            this.nextPositionIndex += filled;
            final boolean exhausted = this.nextPositionIndex == this.positionCount;
            window.replaceState(filled, this.positionShift, this.positionCount, this.nextPositionIndex, exhausted);
            if (exhausted) {
                this.status = ExecutionPositionStatus.EXHAUSTED;
            }
            return filled;
        }

        private int transformedAt(final int positionIndex) {
            return this.access.positionAt(this.termHashLow, positionIndex) + this.positionShift;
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

    private static final class BenchmarkHash implements TermHashFunction {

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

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

package org.egothor.kernel.ingest;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.analysis.internal.RadixorModelLoader;
import org.egothor.kernel.analysis.internal.StoplistResourceLoader;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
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
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH source coverage for the Gamma G3 analyzer-to-ingest boundary.
 *
 * <p>These benchmarks cover full {@link AnalyzerId} plus borrowed canonical byte-slice hashing,
 * numeric field-term-key component construction, {@link AnalyzerIngestRetentionMode#HASH_ONLY}
 * compilation, {@link AnalyzerIngestRetentionMode#HASH_AND_CANONICAL_EVIDENCE} consumer-side
 * retained canonical evidence materialization, duplicate evidence detection, Radixor
 * same-position alternatives, transient positional metadata transfer, compact analyzer-weight
 * transfer, and same-position duplicate alternative deduplication. The source is benchmark
 * coverage only. It does not claim production throughput, allocation, cold-cache behavior,
 * regression thresholds, broad-soak behavior, or capacity-planning evidence.</p>
 *
 * <p>Expected allocation categories: direct borrowed-slice hashing and transient duplicate
 * alternative deduplication are intended to be steady-state zero-allocation paths aside from JMH
 * harness effects; document compilation benchmarks intentionally measure prepared-document array
 * allocation; resident assembly benchmarks intentionally measure assembler and sealed-barrel
 * allocation; the collision guard benchmark measures an exceptional failure path separately from
 * normal retained canonical-evidence materialization.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class AnalyzerIngestBridgeBenchmark {

    private static final int BODY_FIELD_ID = 2;
    private static final int MAX_TOKEN_UTF8_BYTES = 128;
    private static final String BODY_FIELD = "body";
    private static final String STOPLIST_RESOURCE = "org/egothor/kernel/analysis/stoplist/g3e-small.txt";
    private static final String DANISH_RADIXOR_RESOURCE = "da_dk/stemmer.gz";

    /** State for direct hashing benchmarks. */
    @State(Scope.Thread)
    public static class HashingState {

        /** Number of deterministic borrowed canonical terms. */
        @Param({"16", "128"})
        public int tokenUnits;

        private final long[] hashScratch = new long[2];
        private final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        private CompiledAnalyzerPlan lowercasePlan;
        private byte[][] canonicalTerms;

        /** Builds deterministic hashing fixtures outside the measured operation. */
        @Setup(Level.Trial)
        public void setUp() {
            this.lowercasePlan = compilePlan(
                    "g3e-lowercase-hash",
                    List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));
            this.canonicalTerms = canonicalTerms(this.tokenUnits);
        }
    }

    /** State for retention-mode analyzer-to-ingest benchmarks. */
    @State(Scope.Thread)
    public static class RetentionState {

        /** Number of deterministic token units included in generated benchmark documents. */
        @Param({"16", "128"})
        public int tokenUnits;

        /** Stopword profile used by full pipeline document generation. */
        @Param({"low", "high"})
        public String stopwordRatio;

        /** Route-local canonical evidence retention mode compiled before document processing. */
        @Param({"HASH_ONLY", "HASH_AND_CANONICAL_EVIDENCE"})
        public String retentionMode;

        /** Canonical evidence distinctness profile for retained-evidence materialization coverage. */
        @Param({"distinct", "duplicates"})
        public String canonicalEvidenceProfile;

        private final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        private AnalyzerDocumentIngestCompiler retentionCompiler;
        private AnalyzerDocumentIngestCompiler hashOnlyCompiler;
        private AnalyzerDocumentIngestCompiler evidenceCompiler;
        private DocumentInput retentionDocument;
        private DocumentInput duplicateEvidenceDocument;

        /** Builds route and document fixtures outside the measured operations. */
        @Setup(Level.Trial)
        public void setUp() {
            final AnalyzerIngestRetentionMode parsedRetentionMode =
                    AnalyzerIngestRetentionMode.valueOf(this.retentionMode);
            final CompiledAnalyzerPlan lowercaseStoplistPlan = compilePlan(
                    "g3e-stoplist-retention",
                    List.of(
                            TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                            stoplist()));
            this.retentionCompiler = compiler(
                    lowercaseStoplistPlan,
                    parsedRetentionMode,
                    1.0f,
                    this.hashFunction);
            this.hashOnlyCompiler = compiler(
                    lowercaseStoplistPlan,
                    AnalyzerIngestRetentionMode.HASH_ONLY,
                    1.0f,
                    this.hashFunction);
            this.evidenceCompiler = compiler(
                    lowercaseStoplistPlan,
                    AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE,
                    1.0f,
                    this.hashFunction);
            this.retentionDocument = document("retention", retentionText(
                    this.tokenUnits,
                    this.stopwordRatio,
                    this.canonicalEvidenceProfile));
            this.duplicateEvidenceDocument = document("duplicate-evidence", duplicateEvidenceText(this.tokenUnits));
        }
    }

    /** State for original-only, Radixor, and transient metadata benchmarks. */
    @State(Scope.Thread)
    public static class RadixorState {

        /** Number of deterministic token units included in generated benchmark documents. */
        @Param({"16", "128"})
        public int tokenUnits;

        /** Stopword profile used by full pipeline document generation. */
        @Param({"low", "high"})
        public String stopwordRatio;

        /** Radixor maximum-alternative bound for same-position alternative coverage. */
        @Param({"1", "4"})
        public int radixorAlternatives;

        /** Route-local canonical evidence retention mode compiled before document processing. */
        @Param({"HASH_ONLY", "HASH_AND_CANONICAL_EVIDENCE"})
        public String retentionMode;

        private final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        private AnalyzerDocumentIngestCompiler originalOnlyCompiler;
        private AnalyzerDocumentIngestCompiler radixorCompiler;
        private AnalyzerDocumentIngestCompiler weightedCompiler;
        private DocumentInput originalOnlyDocument;
        private DocumentInput radixorDocument;
        private DocumentInput weightedDocument;

        /** Builds analyzer and document fixtures outside the measured operations. */
        @Setup(Level.Trial)
        public void setUp() {
            final AnalyzerIngestRetentionMode parsedRetentionMode =
                    AnalyzerIngestRetentionMode.valueOf(this.retentionMode);
            final CompiledAnalyzerPlan lowercasePlan = compilePlan(
                "g3e-lowercase",
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));
            final CompiledAnalyzerPlan lowercaseStoplistPlan = compilePlan(
                    "g3e-stoplist-radixor",
                    List.of(
                            TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                            stoplist()));
            final CompiledAnalyzerPlan lowercaseStoplistRadixorPlan = compilePlan(
                    "g3e-radixor-" + this.radixorAlternatives,
                    List.of(
                            TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                            stoplist(),
                            danishRadixor(this.radixorAlternatives)));
            this.originalOnlyCompiler = compiler(
                    lowercasePlan,
                    AnalyzerIngestRetentionMode.HASH_ONLY,
                    1.0f,
                    this.hashFunction);
            this.radixorCompiler = compiler(
                    lowercaseStoplistRadixorPlan,
                    parsedRetentionMode,
                    1.0f,
                    this.hashFunction);
            this.weightedCompiler = compiler(
                    lowercaseStoplistPlan,
                    parsedRetentionMode,
                    0.25f,
                    this.hashFunction);
            this.originalOnlyDocument = document("original-only", repeat("Barrel Search Boundary ", this.tokenUnits));
            this.radixorDocument = document("radixor", radixorText(this.tokenUnits, this.stopwordRatio));
            this.weightedDocument = document("weighted", repeat("Weighted boundary alpha ", this.tokenUnits));
        }
    }

    /** State for same-position duplicate alternative deduplication. */
    @State(Scope.Thread)
    public static class DuplicateAlternativeState {

        /** Number of deterministic token units included in generated benchmark documents. */
        @Param({"16", "128"})
        public int tokenUnits;

        private PreparedDocumentBuilder duplicateAlternativeBuilder;

        /** Builds the reusable primitive builder outside the measured operation. */
        @Setup(Level.Trial)
        public void setUp() {
            this.duplicateAlternativeBuilder = new PreparedDocumentBuilder(this.tokenUnits * 2 + 8, 1);
        }
    }

    /** State for the exceptional canonical evidence collision guard benchmark. */
    @State(Scope.Thread)
    public static class CollisionState {

        private AnalyzerDocumentIngestCompiler collisionCompiler;
        private PreparedIngestDocument collisionSeedDocument;

        /** Builds collision fixtures outside the measured operation. */
        @Setup(Level.Trial)
        public void setUp() {
            final CompiledAnalyzerPlan lowercasePlan = compilePlan(
                    "g3e-lowercase-collision",
                    List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));
            this.collisionCompiler = new AnalyzerDocumentIngestCompiler(
                    List.of(route(
                            lowercasePlan,
                            AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE,
                            1.0f)),
                    new PrefixCollisionTermHashFunction(),
                    IngestProfile.defaultProfile());
            this.collisionSeedDocument = this.collisionCompiler.compile(document("collision-seed", "AL PHA"));
        }
    }

    /**
     * Measures full analyzer identity plus borrowed canonical byte-slice hashing into numeric
     * field-term-key components. This is the exact-only baseline and does not use a lexicon.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void hashBorrowedCanonicalSlicesToNumericFieldTermKeys(
            final HashingState state,
            final Blackhole blackhole) {
        long high = 0L;
        long low = 0L;
        int fieldChecksum = 0;
        final AnalyzerId analyzerId = state.lowercasePlan.analyzerId();
        for (byte[] term : state.canonicalTerms) {
            state.hashFunction.hashInto(analyzerId, term, 0, term.length, state.hashScratch);
            high ^= state.hashScratch[0];
            low ^= state.hashScratch[1];
            fieldChecksum ^= BODY_FIELD_ID;
        }
        blackhole.consume(fieldChecksum);
        blackhole.consume(high);
        blackhole.consume(low);
    }

    /**
     * Measures the route-selected analyzer-to-ingest bridge for {@code HASH_ONLY} versus
     * {@code HASH_AND_CANONICAL_EVIDENCE}. Setup compiles the route mode before document
     * processing.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void compileConfiguredRetentionRoute(final RetentionState state, final Blackhole blackhole) {
        final PreparedIngestDocument document = state.retentionCompiler.compile(state.retentionDocument);
        consumePreparedDocument(document, blackhole);
    }

    /**
     * Measures the exact-only {@code HASH_ONLY} path. Borrowed canonical byte slices are used only
     * for hashing and no retained canonical evidence is expected.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void compileHashOnlyExactRoute(final RetentionState state, final Blackhole blackhole) {
        final PreparedIngestDocument document = state.hashOnlyCompiler.compile(state.retentionDocument);
        consumePreparedDocument(document, blackhole);
    }

    /**
     * Measures normal consumer-side retained canonical evidence materialization for an
     * evidence-capable route.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void compileEvidenceCapableRetentionRoute(final RetentionState state, final Blackhole blackhole) {
        final PreparedIngestDocument document = state.evidenceCompiler.compile(state.retentionDocument);
        consumePreparedDocument(document, blackhole);
    }

    /**
     * Measures duplicate canonical evidence detection where retained barrel-owned evidence is not
     * materialized again for repeated canonical terms.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void compileDuplicateCanonicalEvidenceRoute(final RetentionState state, final Blackhole blackhole) {
        final PreparedIngestDocument document = state.evidenceCompiler.compile(state.duplicateEvidenceDocument);
        consumePreparedDocument(document, blackhole);
    }

    /**
     * Measures compile plus resident assembly for the configured retention mode, including
     * barrel-owned retained canonical evidence when the route requires it.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void compileAndAssembleConfiguredRetentionRoute(final RetentionState state, final Blackhole blackhole) {
        final PreparedIngestDocument document = state.retentionCompiler.compile(state.retentionDocument);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 8192, 4096));
        assembler.tryAdd(document);
        final ResidentBarrel barrel = assembler.seal();
        consumeResidentBarrel(barrel, blackhole);
    }

    /**
     * Measures the original-only path without Radixor expansion.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void compileOriginalOnlyAnalyzerRoute(final RadixorState state, final Blackhole blackhole) {
        final PreparedIngestDocument document = state.originalOnlyCompiler.compile(state.originalOnlyDocument);
        consumePreparedDocument(document, blackhole);
    }

    /**
     * Measures the full lowercase, stoplist, and Radixor analyzer route into ingest. Depending on
     * the configured Radixor alternative bound, this covers original plus stem same-position
     * alternatives and configured multi-alternative transfer.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void compileRadixorAlternativesRoute(final RadixorState state, final Blackhole blackhole) {
        final PreparedIngestDocument document = state.radixorCompiler.compile(state.radixorDocument);
        consumePreparedDocument(document, blackhole);
    }

    /**
     * Measures G3d transient positional metadata transfer: position, position length, term kind,
     * source ordinal, alternative index/count, and compact analyzer weight evidence.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void compileTransientPositionalMetadataRoute(final RadixorState state, final Blackhole blackhole) {
        final PreparedIngestDocument document = state.weightedCompiler.compile(state.weightedDocument);
        long checksum = 0L;
        for (int index = 0; index < document.occurrenceCount(); index++) {
            checksum = Long.rotateLeft(checksum ^ document.positionAt(index), 5);
            checksum = Long.rotateLeft(checksum ^ document.positionLengthAt(index), 7);
            checksum = Long.rotateLeft(checksum ^ document.variantKindAt(index), 11);
            checksum = Long.rotateLeft(checksum ^ document.sourceOrdinalAt(index), 13);
            checksum = Long.rotateLeft(checksum ^ document.alternativeIndexAt(index), 17);
            checksum = Long.rotateLeft(checksum ^ document.alternativeCountAt(index), 19);
            checksum = Long.rotateLeft(checksum ^ document.evidenceWeightAt(index), 23);
        }
        blackhole.consume(document.occurrenceCount());
        blackhole.consume(checksum);
    }

    /**
     * Measures repeated same-position identical alternative deduplication in the transient builder
     * boundary without resident aggregation or persistent positional storage.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void deduplicateRepeatedSamePositionIdenticalAlternatives(
            final DuplicateAlternativeState state,
            final Blackhole blackhole) {
        state.duplicateAlternativeBuilder.clear();
        int accepted = 0;
        int rejected = 0;
        for (int index = 0; index < state.tokenUnits; index++) {
            if (state.duplicateAlternativeBuilder.add(
                    BODY_FIELD_ID,
                    index,
                    1,
                    17L,
                    index,
                    LexicalVariantKind.PRIMARY.ordinal(),
                    index,
                    0,
                    2,
                    256,
                    WeightSemantics.RELATIVE_PREFERENCE.ordinal())) {
                accepted++;
            }
            if (state.duplicateAlternativeBuilder.add(
                    BODY_FIELD_ID,
                    index,
                    1,
                    17L,
                    index,
                    LexicalVariantKind.PRIMARY.ordinal(),
                    index,
                    1,
                    2,
                    256,
                    WeightSemantics.RELATIVE_PREFERENCE.ordinal())) {
                accepted++;
            } else {
                rejected++;
            }
        }
        blackhole.consume(accepted);
        blackhole.consume(rejected);
    }

    /**
     * Measures the exceptional same-field same-hash collision guard path separately from normal
     * retained canonical-evidence materialization. Exception cost is part of this benchmark by
     * design and must not be interpreted as steady-state ingestion cost.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void canonicalEvidenceCollisionGuardFailurePath(final CollisionState state, final Blackhole blackhole) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(4, 128, 64));
        assembler.tryAdd(state.collisionSeedDocument);
        try {
            assembler.tryAdd(state.collisionCompiler.compile(document("collision-fail", "ALPHA")));
            blackhole.consume(0);
        } catch (IllegalArgumentException exception) {
            blackhole.consume(exception.getClass());
        }
    }

    private static AnalyzerDocumentIngestCompiler compiler(
            final CompiledAnalyzerPlan analyzerPlan,
            final AnalyzerIngestRetentionMode mode,
            final float effectiveWeight,
            final TermHashFunction hashFunction) {
        return new AnalyzerDocumentIngestCompiler(
                List.of(route(analyzerPlan, mode, effectiveWeight)),
                hashFunction,
                IngestProfile.defaultProfile());
    }

    private static AnalyzerIngestRoute route(
            final CompiledAnalyzerPlan analyzerPlan,
            final AnalyzerIngestRetentionMode mode,
            final float effectiveWeight) {
        return new AnalyzerIngestRoute(
                BODY_FIELD,
                BODY_FIELD_ID,
                analyzerPlan.analyzerId(),
                0,
                TokenZoneKind.FIELD_VALUE,
                effectiveWeight,
                analyzerPlan,
                mode);
    }

    private static CompiledAnalyzerPlan compilePlan(
            final String name,
            final List<TokenFilterDescriptor> filters) {
        return CompiledAnalyzerPlan.compile(new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("1", tokenizerOptions()),
                filters,
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS));
    }

    private static Map<String, String> tokenizerOptions() {
        return Map.of(
                CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                Integer.toString(MAX_TOKEN_UTF8_BYTES),
                CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                "internal_between_letters",
                CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                "internal_between_alnum",
                CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                "token");
    }

    private static TokenFilterDescriptor stoplist() {
        return TokenFilterDescriptor.stoplist(
                "1",
                AnalyzerLanguage.ENGLISH,
                StoplistResourceLoader.fingerprintResource(STOPLIST_RESOURCE),
                STOPLIST_RESOURCE);
    }

    private static TokenFilterDescriptor danishRadixor(final int maxAlternatives) {
        return TokenFilterDescriptor.radixorStemBundledLanguage(
                "1",
                new AnalyzerLanguage("da"),
                RadixorModelLoader.fingerprintBundledResource(DANISH_RADIXOR_RESOURCE),
                "DA_DK",
                DANISH_RADIXOR_RESOURCE,
                maxAlternatives,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
    }

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static String retentionText(
            final int tokenUnits,
            final String stopwordRatio,
            final String canonicalEvidenceProfile) {
        if ("duplicates".equals(canonicalEvidenceProfile)) {
            return duplicateEvidenceText(tokenUnits);
        }
        final String content = "Alpha beta gamma delta search boundary ";
        final String stopwords = "the and alpha of beta in gamma ";
        if ("high".equals(stopwordRatio)) {
            return repeat(stopwords, tokenUnits);
        }
        return repeat(content, tokenUnits);
    }

    private static String duplicateEvidenceText(final int tokenUnits) {
        return repeat("Alpha ALPHA alpha beta BETA ", tokenUnits);
    }

    private static String radixorText(final int tokenUnits, final String stopwordRatio) {
        if ("high".equals(stopwordRatio)) {
            return repeat("the and ABBEDEN of abbed in qwertyword ", tokenUnits);
        }
        return repeat("ABBEDEN abbed qwertyword dynamic ", tokenUnits);
    }

    private static byte[][] canonicalTerms(final int tokenUnits) {
        final byte[][] terms = new byte[tokenUnits][];
        for (int index = 0; index < terms.length; index++) {
            final String term;
            if ((index & 3) == 0) {
                term = "alpha";
            } else if ((index & 3) == 1) {
                term = "beta";
            } else if ((index & 3) == 2) {
                term = "boundary";
            } else {
                term = "radixor";
            }
            terms[index] = term.getBytes(StandardCharsets.UTF_8);
        }
        return terms;
    }

    private static void consumePreparedDocument(
            final PreparedIngestDocument document,
            final Blackhole blackhole) {
        long checksum = 0L;
        for (int index = 0; index < document.occurrenceCount(); index++) {
            checksum = Long.rotateLeft(checksum ^ document.fieldIdAt(index), 5);
            checksum = Long.rotateLeft(checksum ^ document.termHashHighAt(index), 7);
            checksum = Long.rotateLeft(checksum ^ document.termHashLowAt(index), 11);
            checksum = Long.rotateLeft(checksum ^ document.positionAt(index), 13);
            checksum = Long.rotateLeft(checksum ^ document.positionLengthAt(index), 17);
            checksum = Long.rotateLeft(checksum ^ document.variantKindAt(index), 19);
            checksum = Long.rotateLeft(checksum ^ document.sourceOrdinalAt(index), 23);
            checksum = Long.rotateLeft(checksum ^ document.alternativeIndexAt(index), 29);
            checksum = Long.rotateLeft(checksum ^ document.alternativeCountAt(index), 31);
            checksum = Long.rotateLeft(checksum ^ document.evidenceWeightAt(index), 37);
        }
        blackhole.consume(document.occurrenceCount());
        blackhole.consume(document.canonicalTermEvidenceCount());
        blackhole.consume(checksum);
    }

    private static void consumeResidentBarrel(
            final ResidentBarrel barrel,
            final Blackhole blackhole) {
        long checksum = 0L;
        for (int index = 0; index < barrel.occurrenceCount(); index++) {
            checksum = Long.rotateLeft(checksum ^ barrel.occurrenceTermOrdinalAt(index), 5);
            checksum = Long.rotateLeft(checksum ^ barrel.occurrenceLocalDocIdAt(index), 7);
            checksum = Long.rotateLeft(checksum ^ barrel.positionAt(index), 11);
            checksum = Long.rotateLeft(checksum ^ barrel.positionLengthAt(index), 13);
            checksum = Long.rotateLeft(checksum ^ barrel.variantKindAt(index), 17);
            checksum = Long.rotateLeft(checksum ^ barrel.sourceOrdinalAt(index), 19);
            checksum = Long.rotateLeft(checksum ^ barrel.alternativeIndexAt(index), 23);
            checksum = Long.rotateLeft(checksum ^ barrel.alternativeCountAt(index), 29);
            checksum = Long.rotateLeft(checksum ^ barrel.evidenceWeightAt(index), 31);
        }
        blackhole.consume(barrel.uniqueTermCount());
        blackhole.consume(barrel.occurrenceCount());
        blackhole.consume(barrel.canonicalTermEvidenceCount());
        blackhole.consume(checksum);
    }

    private static String repeat(final String text, final int count) {
        final StringBuilder builder = new StringBuilder(text.length() * count);
        for (int index = 0; index < count; index++) {
            builder.append(text);
        }
        return builder.toString();
    }

    private static final class PrefixCollisionTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            return new TermHash(17L, matches(normalizedTermBytes, offset, length) ? 29L : 43L);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            TermHashFunction.requireHashDestination(destination);
            destination[0] = 17L;
            destination[1] = matches(normalizedTermBytes, offset, length) ? 29L : 43L;
        }

        private static boolean matches(
                final byte[] bytes,
                final int offset,
                final int length) {
            if (length == 2 && bytes[offset] == 'a' && bytes[offset + 1] == 'l') {
                return true;
            }
            return length == 5
                    && bytes[offset] == 'a'
                    && bytes[offset + 1] == 'l'
                    && bytes[offset + 2] == 'p'
                    && bytes[offset + 3] == 'h'
                    && bytes[offset + 4] == 'a';
        }
    }
}

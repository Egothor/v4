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

package org.egothor.kernel.analysis;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.analysis.internal.RadixorModelLoader;
import org.egothor.kernel.analysis.internal.StoplistResource;
import org.egothor.kernel.analysis.internal.StoplistResourceLoader;
import org.egothor.kernel.analysis.internal.StoplistTable;
import org.egothor.kernel.api.analysis.AnalyzedTermKind;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedToken;
import org.egothor.kernel.api.analysis.WeightedTokenSink;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH source coverage for the Gamma G2 analyzer runtime.
 *
 * <p>These benchmarks provide source coverage for tokenizer-to-sink emission, lowercase byte
 * normalization, stoplist byte-slice lookup, Radixor lookup through the analyzer adapter, full
 * lowercase plus stoplist plus Radixor pipeline execution, and full {@link AnalyzerId} transfer
 * into {@link TermHashFunction#hashInto}. They also include copy-transfer hashing and retained
 * {@link WeightedToken} snapshot materialization as diagnostic baselines. They are milestone
 * benchmark sources only and are not production performance evidence.</p>
 */
@State(Scope.Thread)
public class AnalyzerRuntimeBenchmark {

    private static final int MAX_BENCHMARK_TOKEN_UTF8_BYTES = 128;

    /**
     * Number of repeated text units in the benchmark input.
     */
    @Param({"16", "128"})
    public int textUnits;

    /**
     * Stoplist profile used to vary lookup table size.
     */
    @Param({"small", "medium"})
    public String stoplistProfile;

    /**
     * Token-shape profile used to vary lookup token length.
     */
    @Param({"short", "long"})
    public String tokenShape;

    /**
     * Stopword-ratio profile for full pipeline measurements.
     */
    @Param({"low", "high"})
    public String stopwordRatio;

    /**
     * Radixor bundled model profile used by benchmark source coverage.
     */
    @Param({"da", "nl", "nn"})
    public String radixorLanguageProfile;

    /**
     * Configured Radixor maximum alternatives for parameterized future benchmark runs.
     */
    @Param({"1", "4"})
    public int configuredMaxAlternatives;

    private CompiledAnalyzerPlan tokenizerOnlyPlan;
    private CompiledAnalyzerPlan lowercasePlan;
    private CompiledAnalyzerPlan stoplistPlan;
    private CompiledAnalyzerPlan radixorSinglePlan;
    private CompiledAnalyzerPlan radixorPlan;
    private CompiledAnalyzerPlan radixorConfiguredPlan;
    private CompiledAnalyzerPlan fullRadixorSinglePlan;
    private CompiledAnalyzerPlan fullRadixorPlan;
    private CompiledAnalyzerPlan fullRadixorConfiguredPlan;
    private CompiledAnalyzerPlan postRadixorStoplistPlan;
    private CompiledAnalyzerPlan preloadedRadixorPlan;
    private CompiledAnalyzerPlan bundledPresetPlan;
    private AnalyzerWorkspace tokenizerWorkspace;
    private AnalyzerWorkspace lowercaseWorkspace;
    private AnalyzerWorkspace stoplistWorkspace;
    private AnalyzerWorkspace radixorSingleWorkspace;
    private AnalyzerWorkspace radixorWorkspace;
    private AnalyzerWorkspace radixorConfiguredWorkspace;
    private AnalyzerWorkspace fullRadixorSingleWorkspace;
    private AnalyzerWorkspace fullRadixorWorkspace;
    private AnalyzerWorkspace fullRadixorConfiguredWorkspace;
    private AnalyzerWorkspace postRadixorStoplistWorkspace;
    private AnalyzerWorkspace preloadedRadixorWorkspace;
    private AnalyzerWorkspace bundledPresetWorkspace;
    private RadixorBundledModel bundledModel;
    private RadixorBundledModelRepository bundledRepository;
    private AnalyzerProfileDescriptor bundledPresetDescriptor;
    private StoplistTable directStoplistTable;
    private byte[][] directStoplistCandidates;
    private byte[] plainTextBytes;
    private byte[] mixedCaseBytes;
    private byte[] stoplistBytes;
    private byte[] radixorBytes;
    private byte[] fullRadixorBytes;
    private byte[] radixorNoStemBytes;
    private CountingSink countingSink;
    private HashingSink hashingSink;
    private CopyingHashingSink copyingHashingSink;
    private RetainedTokenSink retainedTokenSink;

    /**
     * Initializes deterministic benchmark fixtures.
     */
    @Setup(Level.Trial)
    public void setUp() {
        this.tokenizerOnlyPlan = CompiledAnalyzerPlan.compile(descriptor("benchmark-tokenizer", List.of()));
        this.lowercasePlan = CompiledAnalyzerPlan.compile(descriptor(
                "benchmark-lowercase",
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED))));
        this.stoplistPlan = CompiledAnalyzerPlan.compile(stoplistDescriptor(stoplistResourceName()));
        this.radixorSinglePlan = CompiledAnalyzerPlan.compile(radixorDescriptor(1));
        this.radixorPlan = CompiledAnalyzerPlan.compile(radixorDescriptor(4));
        this.radixorConfiguredPlan = CompiledAnalyzerPlan.compile(radixorDescriptor(
                this.configuredMaxAlternatives));
        this.fullRadixorSinglePlan = CompiledAnalyzerPlan.compile(fullRadixorDescriptor(
                stoplistResourceName(),
                1));
        this.fullRadixorPlan = CompiledAnalyzerPlan.compile(fullRadixorDescriptor(
                stoplistResourceName(),
                4));
        this.fullRadixorConfiguredPlan = CompiledAnalyzerPlan.compile(fullRadixorDescriptor(
                stoplistResourceName(),
                this.configuredMaxAlternatives));
        this.postRadixorStoplistPlan = CompiledAnalyzerPlan.compile(postRadixorStoplistDescriptor());
        final RadixorModelRegistry registry = RadixorModelRegistry.create(1);
        final RadixorModelHandle preloadedModel = preloadedBenchmarkModel();
        registry.registerPreloadedModel(preloadedModel);
        this.preloadedRadixorPlan = CompiledAnalyzerPlan.compile(preloadedRadixorDescriptor(preloadedModel), registry);
        this.bundledModel = bundledModelProfile(this.radixorLanguageProfile);
        this.bundledRepository = RadixorBundledModelRepository.create(1);
        this.bundledRepository.getOrLoadCached(this.bundledModel);
        this.bundledPresetDescriptor = bundledPresetDescriptor(
                this.bundledModel,
                this.configuredMaxAlternatives);
        this.bundledPresetPlan = CompiledAnalyzerPlan.compile(
                this.bundledPresetDescriptor,
                this.bundledRepository.asRegistry());
        this.tokenizerWorkspace = this.tokenizerOnlyPlan.newWorkspace();
        this.lowercaseWorkspace = this.lowercasePlan.newWorkspace();
        this.stoplistWorkspace = this.stoplistPlan.newWorkspace();
        this.radixorSingleWorkspace = this.radixorSinglePlan.newWorkspace();
        this.radixorWorkspace = this.radixorPlan.newWorkspace();
        this.radixorConfiguredWorkspace = this.radixorConfiguredPlan.newWorkspace();
        this.fullRadixorSingleWorkspace = this.fullRadixorSinglePlan.newWorkspace();
        this.fullRadixorWorkspace = this.fullRadixorPlan.newWorkspace();
        this.fullRadixorConfiguredWorkspace = this.fullRadixorConfiguredPlan.newWorkspace();
        this.postRadixorStoplistWorkspace = this.postRadixorStoplistPlan.newWorkspace();
        this.preloadedRadixorWorkspace = this.preloadedRadixorPlan.newWorkspace();
        this.bundledPresetWorkspace = this.bundledPresetPlan.newWorkspace();
        final StoplistResource stoplistResource = StoplistResourceLoader.load(
                stoplistResourceName(),
                AnalyzerRuntimeBenchmark.class);
        this.directStoplistTable = stoplistResource.table();
        this.directStoplistCandidates = directStoplistCandidates();
        this.plainTextBytes = repeat("plain text cafe\u0301 rock-n-roll ", this.textUnits)
                .getBytes(StandardCharsets.UTF_8);
        this.mixedCaseBytes = repeat("Plain TEXT Světe BANK ", this.textUnits)
                .getBytes(StandardCharsets.UTF_8);
        this.stoplistBytes = stoplistText().getBytes(StandardCharsets.UTF_8);
        final RadixorBenchmarkProfile radixorProfile = radixorProfile(this.radixorLanguageProfile);
        this.radixorBytes = repeat(
                radixorProfile.stemInput() + " " + radixorProfile.originalInput() + " qwertyword ",
                this.textUnits).getBytes(StandardCharsets.UTF_8);
        this.fullRadixorBytes = fullRadixorText().getBytes(StandardCharsets.UTF_8);
        this.radixorNoStemBytes = repeat("qwertyword zzzabsent ", this.textUnits)
                .getBytes(StandardCharsets.UTF_8);
        this.countingSink = new CountingSink();
        this.hashingSink = new HashingSink(new BenchmarkTermHashFunction());
        this.copyingHashingSink = new CopyingHashingSink(new BenchmarkTermHashFunction());
        this.retainedTokenSink = new RetainedTokenSink();
    }

    /**
     * Releases retained diagnostic snapshots between iterations so the benchmark state does not
     * keep the last emitted token longer than needed for measurement.
     */
    @TearDown(Level.Iteration)
    public void tearDownIteration() {
        this.retainedTokenSink.clearRetainedToken();
    }

    /**
     * Measures plain-text tokenizer emission into a sink.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void tokenizerToSink(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.tokenizerOnlyPlan.analyzeToSink(
                1,
                this.plainTextBytes,
                0,
                this.plainTextBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.tokenizerWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures lowercase normalization while emitting tokens.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void lowercaseBytes(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.lowercasePlan.analyzeToSink(
                1,
                this.mixedCaseBytes,
                0,
                this.mixedCaseBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.lowercaseWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures transfer of emitted token bytes and full analyzer identity into term hashing.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void fullAnalyzerIdTermHashTransfer(final Blackhole blackhole) {
        this.hashingSink.reset();
        final int consumedPositions = this.lowercasePlan.analyzeToSink(
                1,
                this.plainTextBytes,
                0,
                this.plainTextBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.lowercaseWorkspace,
                this.hashingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.hashingSink.count);
        blackhole.consume(this.hashingSink.metadataChecksum);
        blackhole.consume(this.hashingSink.hashHigh);
        blackhole.consume(this.hashingSink.hashLow);
    }

    /**
     * Measures direct stoplist byte-slice lookup without tokenizer or lowercase work.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void stoplistByteSliceLookup(final Blackhole blackhole) {
        int found = 0;
        int totalBytes = 0;
        for (byte[] candidate : this.directStoplistCandidates) {
            if (this.directStoplistTable.contains(candidate, 0, candidate.length)) {
                found++;
            }
            totalBytes += candidate.length;
        }
        blackhole.consume(found);
        blackhole.consume(totalBytes);
    }

    /**
     * Measures full plain-text tokenizer, lowercase, and stoplist pipeline emission.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void fullPlainTextLowercaseStoplistPipeline(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.stoplistPlan.analyzeToSink(
                1,
                this.stoplistBytes,
                0,
                this.stoplistBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.stoplistWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures Radixor adapter lookup and same-position alternative transfer through the analyzer
     * pipeline.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void radixorAdapterStage(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.radixorPlan.analyzeToSink(
                1,
                this.radixorBytes,
                0,
                this.radixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.radixorWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures the parameterized Radixor adapter path for future runs that vary maximum
     * alternatives.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void radixorConfiguredAlternativesStage(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.radixorConfiguredPlan.analyzeToSink(
                1,
                this.radixorBytes,
                0,
                this.radixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.radixorConfiguredWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures the Radixor adapter when {@code maxAlternatives == 1}, which uses the
     * {@code getFirstNormalized} fast path.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void radixorSingleCandidateFastPath(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.radixorSinglePlan.analyzeToSink(
                1,
                this.radixorBytes,
                0,
                this.radixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.radixorSingleWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures no-stem behavior on the single-candidate Radixor fast path.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void radixorSingleCandidateNoStemFastPath(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.radixorSinglePlan.analyzeToSink(
                1,
                this.radixorNoStemBytes,
                0,
                this.radixorNoStemBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.radixorSingleWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures no-stem behavior on the bounded multi-candidate Radixor path.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void radixorMultiCandidateNoStemPath(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.radixorPlan.analyzeToSink(
                1,
                this.radixorNoStemBytes,
                0,
                this.radixorNoStemBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.radixorWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures the full plain-text, lowercase, stoplist, and Radixor pipeline.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void fullPlainTextLowercaseStoplistRadixorPipeline(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.fullRadixorPlan.analyzeToSink(
                1,
                this.fullRadixorBytes,
                0,
                this.fullRadixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.fullRadixorWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures the full pipeline with the single-candidate Radixor fast path.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void fullPlainTextLowercaseStoplistRadixorFastPath(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.fullRadixorSinglePlan.analyzeToSink(
                1,
                this.fullRadixorBytes,
                0,
                this.fullRadixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.fullRadixorSingleWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures the full pipeline with parameterized Radixor maximum alternatives.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void fullPlainTextLowercaseStoplistConfiguredRadixorPipeline(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.fullRadixorConfiguredPlan.analyzeToSink(
                1,
                this.fullRadixorBytes,
                0,
                this.fullRadixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.fullRadixorConfiguredWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures the E2b expanded-token pipeline shape where a filter after Radixor processes all
     * same-position alternatives before final sink emission.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void postRadixorStoplistExpandedPipeline(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.postRadixorStoplistPlan.analyzeToSink(
                1,
                this.radixorBytes,
                0,
                this.radixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.postRadixorStoplistWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures token processing through a plan compiled from a caller-owned preloaded Radixor model
     * handle.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void preloadedRadixorModelPipeline(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.preloadedRadixorPlan.analyzeToSink(
                1,
                this.radixorBytes,
                0,
                this.radixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.preloadedRadixorWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures uncached standard bundled model loading for applications that own a separate cache.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void bundledRepositoryLoadUncachedPath(final Blackhole blackhole) {
        final RadixorBundledModelRepository repository = RadixorBundledModelRepository.create(0);
        final RadixorModelHandle handle = repository.loadUncached(this.bundledModel);
        blackhole.consume(handle.modelFingerprint());
        blackhole.consume(handle.modelIdentifier());
    }

    /**
     * Measures a cached bundled model repository hit outside token processing.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void bundledRepositoryCachedHitPath(final Blackhole blackhole) {
        final RadixorModelHandle handle = this.bundledRepository.getOrLoadCached(this.bundledModel);
        blackhole.consume(handle.modelFingerprint());
        blackhole.consume(this.bundledRepository.cachedModelCount());
    }

    /**
     * Measures analyzer compilation using a bundled preset and a caller-owned repository cache.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void bundledPresetCachedCompilePath(final Blackhole blackhole) {
        final CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(
                this.bundledPresetDescriptor,
                this.bundledRepository.asRegistry());
        blackhole.consume(plan.analyzerId());
    }

    /**
     * Measures token processing through a plan compiled from a bundled model preset.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void bundledPresetCachedTokenPipeline(final Blackhole blackhole) {
        this.countingSink.reset();
        final int consumedPositions = this.bundledPresetPlan.analyzeToSink(
                1,
                this.radixorBytes,
                0,
                this.radixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.bundledPresetWorkspace,
                this.countingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.countingSink.count);
        blackhole.consume(this.countingSink.totalBytes);
        blackhole.consume(this.countingSink.byteChecksum);
        blackhole.consume(this.countingSink.metadataChecksum);
    }

    /**
     * Measures Radixor pipeline transfer into analyzer-id term hashing.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void radixorAnalyzerIdTermHashTransfer(final Blackhole blackhole) {
        this.hashingSink.reset();
        final int consumedPositions = this.radixorPlan.analyzeToSink(
                1,
                this.radixorBytes,
                0,
                this.radixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.radixorWorkspace,
                this.hashingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.hashingSink.count);
        blackhole.consume(this.hashingSink.metadataChecksum);
        blackhole.consume(this.hashingSink.hashHigh);
        blackhole.consume(this.hashingSink.hashLow);
    }

    /**
     * Measures full analyzer-id term hashing after copying emitted term bytes into a reusable
     * transfer buffer.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void radixorAnalyzerIdTermHashCopyTransfer(final Blackhole blackhole) {
        this.copyingHashingSink.reset();
        final int consumedPositions = this.radixorPlan.analyzeToSink(
                1,
                this.radixorBytes,
                0,
                this.radixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.radixorWorkspace,
                this.copyingHashingSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.copyingHashingSink.count);
        blackhole.consume(this.copyingHashingSink.metadataChecksum);
        blackhole.consume(this.copyingHashingSink.hashHigh);
        blackhole.consume(this.copyingHashingSink.hashLow);
    }

    /**
     * Measures retained {@link WeightedToken} snapshot materialization as a diagnostic baseline.
     *
     * @param blackhole JMH blackhole
     */
    @Benchmark
    public void retainedWeightedTokenSnapshotMaterialization(final Blackhole blackhole) {
        this.retainedTokenSink.reset();
        final int consumedPositions = this.fullRadixorPlan.analyzeToSink(
                1,
                this.fullRadixorBytes,
                0,
                this.fullRadixorBytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                this.fullRadixorWorkspace,
                this.retainedTokenSink);
        blackhole.consume(consumedPositions);
        blackhole.consume(this.retainedTokenSink.count);
        blackhole.consume(this.retainedTokenSink.totalBytes);
        blackhole.consume(this.retainedTokenSink.byteChecksum);
        blackhole.consume(this.retainedTokenSink.metadataChecksum);
        blackhole.consume(this.retainedTokenSink.lastToken);
    }

    private static AnalyzerProfileDescriptor descriptor(
            final String name,
            final List<TokenFilterDescriptor> filters) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        Integer.toString(MAX_BENCHMARK_TOKEN_UTF8_BYTES),
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "internal_between_letters",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "internal_between_alnum",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "token")),
                filters,
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static AnalyzerProfileDescriptor stoplistDescriptor(final String resourceName) {
        return new AnalyzerProfileDescriptor(
                "benchmark-stoplist",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        Integer.toString(MAX_BENCHMARK_TOKEN_UTF8_BYTES),
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "internal_between_letters",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "internal_between_alnum",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "token")),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.stoplist(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                StoplistResourceLoader.fingerprintResource(resourceName),
                                resourceName)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private AnalyzerProfileDescriptor radixorDescriptor(final int maxAlternatives) {
        return new AnalyzerProfileDescriptor(
                "benchmark-radixor",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        Integer.toString(MAX_BENCHMARK_TOKEN_UTF8_BYTES),
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "internal_between_letters",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "internal_between_alnum",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "token")),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixorFilter(maxAlternatives, this.radixorLanguageProfile)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private AnalyzerProfileDescriptor fullRadixorDescriptor(
            final String stoplistResourceName,
            final int maxAlternatives) {
        return new AnalyzerProfileDescriptor(
                "benchmark-full-radixor",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        Integer.toString(MAX_BENCHMARK_TOKEN_UTF8_BYTES),
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "internal_between_letters",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "internal_between_alnum",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "token")),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.stoplist(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                StoplistResourceLoader.fingerprintResource(stoplistResourceName),
                                stoplistResourceName),
                        radixorFilter(maxAlternatives, this.radixorLanguageProfile)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private AnalyzerProfileDescriptor postRadixorStoplistDescriptor() {
        final String resourceName = "org/egothor/kernel/analysis/stoplist/radixor-stems.txt";
        return new AnalyzerProfileDescriptor(
                "benchmark-post-radixor-stoplist",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        Integer.toString(MAX_BENCHMARK_TOKEN_UTF8_BYTES),
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "internal_between_letters",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "internal_between_alnum",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "token")),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixorFilter(this.configuredMaxAlternatives, "da"),
                        TokenFilterDescriptor.stoplist(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                StoplistResourceLoader.fingerprintResource(resourceName),
                                resourceName)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static AnalyzerProfileDescriptor preloadedRadixorDescriptor(final RadixorModelHandle model) {
        return new AnalyzerProfileDescriptor(
                "benchmark-preloaded-radixor",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        Integer.toString(MAX_BENCHMARK_TOKEN_UTF8_BYTES),
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "internal_between_letters",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "internal_between_alnum",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "token")),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        model.toTokenFilterDescriptor("1", 4)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static AnalyzerProfileDescriptor bundledPresetDescriptor(
            final RadixorBundledModel model,
            final int maxAlternatives) {
        return new AnalyzerProfileDescriptor(
                "benchmark-bundled-preset-radixor",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        Integer.toString(MAX_BENCHMARK_TOKEN_UTF8_BYTES),
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "internal_between_letters",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "internal_between_alnum",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "token")),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        model.toTokenFilterDescriptor("1", maxAlternatives)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private RadixorModelHandle preloadedBenchmarkModel() {
        final RadixorBenchmarkProfile profile = radixorProfile(this.radixorLanguageProfile);
        return RadixorModelHandle.preloadBundledLanguage(
                new AnalyzerLanguage(profile.languageTag()),
                profile.modelIdentifier(),
                profile.resourceName(),
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
    }

    private static TokenFilterDescriptor radixorFilter(
            final int maxAlternatives,
            final String radixorLanguageProfile) {
        final RadixorBenchmarkProfile profile = radixorProfile(radixorLanguageProfile);
        return TokenFilterDescriptor.radixorStemBundledLanguage(
                "1",
                new AnalyzerLanguage(profile.languageTag()),
                RadixorModelLoader.fingerprintBundledResource(profile.resourceName()),
                profile.modelIdentifier(),
                profile.resourceName(),
                maxAlternatives,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
    }

    private byte[][] directStoplistCandidates() {
        final String stopword = "the";
        final String content = "long".equals(this.tokenShape) ? "internationalization" : "cat";
        final byte[] stopwordBytes = stopword.getBytes(StandardCharsets.UTF_8);
        final byte[] contentBytes = content.getBytes(StandardCharsets.UTF_8);
        final byte[][] candidates = new byte[this.textUnits * 8][];
        for (int index = 0; index < candidates.length; index++) {
            final boolean useStopword = "high".equals(this.stopwordRatio)
                    ? index % 4 != 0
                    : index % 4 == 0;
            candidates[index] = useStopword ? stopwordBytes : contentBytes;
        }
        return candidates;
    }

    private String stoplistResourceName() {
        return "org/egothor/kernel/analysis/stoplist/" + this.stoplistProfile + ".txt";
    }

    private String stoplistText() {
        final String nonStopword = "long".equals(this.tokenShape) ? "internationalization" : "cat";
        final String mostlyStopwords = "the and or of to in " + nonStopword + " ";
        final String mostlyContent = nonStopword + " searchable barrel dynamic token ";
        if ("high".equals(this.stopwordRatio)) {
            return repeat(mostlyStopwords, this.textUnits);
        }
        return repeat(mostlyContent, this.textUnits);
    }

    private String fullRadixorText() {
        final RadixorBenchmarkProfile profile = radixorProfile(this.radixorLanguageProfile);
        if ("high".equals(this.stopwordRatio)) {
            return repeat("the and " + profile.stemInput() + " qwertyword ", this.textUnits);
        }
        return repeat(profile.stemInput() + " " + profile.originalInput() + " qwertyword ", this.textUnits);
    }

    private static RadixorBundledModel bundledModelProfile(final String radixorLanguageProfile) {
        if ("da".equals(radixorLanguageProfile)) {
            return RadixorBundledModel.DA_DK;
        }
        if ("nl".equals(radixorLanguageProfile)) {
            return RadixorBundledModel.NL_NL;
        }
        if ("nn".equals(radixorLanguageProfile)) {
            return RadixorBundledModel.NN_NO;
        }
        throw new IllegalArgumentException(
                "Unsupported Radixor benchmark language profile: " + radixorLanguageProfile);
    }

    private static RadixorBenchmarkProfile radixorProfile(final String radixorLanguageProfile) {
        if ("da".equals(radixorLanguageProfile)) {
            return new RadixorBenchmarkProfile(
                    "da",
                    "DA_DK",
                    "da_dk/stemmer.gz",
                    "abbeden",
                    "abbed");
        }
        if ("nl".equals(radixorLanguageProfile)) {
            return new RadixorBenchmarkProfile(
                    "nl",
                    "NL_NL",
                    "nl_nl/stemmer.gz",
                    "amerikaanse",
                    "amerikaans");
        }
        if ("nn".equals(radixorLanguageProfile)) {
            return new RadixorBenchmarkProfile(
                    "nn",
                    "NN_NO",
                    "nn_no/stemmer.gz",
                    "abbeden",
                    "abbed");
        }
        throw new IllegalArgumentException(
                "Unsupported Radixor benchmark language profile: " + radixorLanguageProfile);
    }

    private static String repeat(final String text, final int count) {
        final StringBuilder builder = new StringBuilder(text.length() * count);
        for (int index = 0; index < count; index++) {
            builder.append(text);
        }
        return builder.toString();
    }

    private static class CountingSink implements WeightedTokenSink {

        protected int count;
        protected int totalBytes;
        protected int byteChecksum;
        protected long metadataChecksum;

        void reset() {
            this.count = 0;
            this.totalBytes = 0;
            this.byteChecksum = 0;
            this.metadataChecksum = 0L;
        }

        @Override
        public void emit(
                final int fieldId,
                final AnalyzerId analyzerId,
                final int position,
                final int positionLength,
                final byte[] canonicalNormalizedTermBytes,
                final int offset,
                final int length,
                final AnalyzedTermKind termKind,
                final TokenZoneKind zoneKind,
                final float effectiveWeight,
                final int sourceTokenOrdinal,
                final int alternativeIndex,
                final int alternativeCount) {
            this.count++;
            this.totalBytes += length;
            long checksum = this.metadataChecksum;
            checksum = Long.rotateLeft(checksum ^ fieldId, 5);
            checksum = Long.rotateLeft(checksum ^ position, 7);
            checksum = Long.rotateLeft(checksum ^ positionLength, 11);
            checksum = Long.rotateLeft(checksum ^ termKind.ordinal(), 13);
            checksum = Long.rotateLeft(checksum ^ zoneKind.ordinal(), 17);
            checksum = Long.rotateLeft(checksum ^ sourceTokenOrdinal, 19);
            checksum = Long.rotateLeft(checksum ^ alternativeIndex, 23);
            checksum = Long.rotateLeft(checksum ^ alternativeCount, 29);
            checksum = Long.rotateLeft(checksum ^ Float.floatToRawIntBits(effectiveWeight), 31);
            checksum = Long.rotateLeft(checksum ^ length, 37);
            if (length > 0) {
                final int firstByte = canonicalNormalizedTermBytes[offset] & 0xff;
                final int lastByte = canonicalNormalizedTermBytes[offset + length - 1] & 0xff;
                this.byteChecksum ^= firstByte;
                this.byteChecksum ^= lastByte;
                checksum = Long.rotateLeft(checksum ^ firstByte, 41);
                checksum = Long.rotateLeft(checksum ^ lastByte, 43);
            }
            this.metadataChecksum = checksum;
        }
    }

    private record RadixorBenchmarkProfile(
            String languageTag,
            String modelIdentifier,
            String resourceName,
            String stemInput,
            String originalInput) {
    }

    private static final class HashingSink extends CountingSink {

        private final TermHashFunction termHashFunction;
        private final long[] destination = new long[2];
        private long hashHigh;
        private long hashLow;

        private HashingSink(final TermHashFunction termHashFunction) {
            this.termHashFunction = termHashFunction;
        }

        @Override
        void reset() {
            super.reset();
            this.hashHigh = 0L;
            this.hashLow = 0L;
        }

        @Override
        public void emit(
                final int fieldId,
                final AnalyzerId analyzerId,
                final int position,
                final int positionLength,
                final byte[] canonicalNormalizedTermBytes,
                final int offset,
                final int length,
                final AnalyzedTermKind termKind,
                final TokenZoneKind zoneKind,
                final float effectiveWeight,
                final int sourceTokenOrdinal,
                final int alternativeIndex,
                final int alternativeCount) {
            super.emit(
                    fieldId,
                    analyzerId,
                    position,
                    positionLength,
                    canonicalNormalizedTermBytes,
                    offset,
                    length,
                    termKind,
                    zoneKind,
                    effectiveWeight,
                    sourceTokenOrdinal,
                    alternativeIndex,
                    alternativeCount);
            this.termHashFunction.hashInto(analyzerId, canonicalNormalizedTermBytes, offset, length, this.destination);
            this.hashHigh ^= this.destination[0];
            this.hashLow ^= this.destination[1];
        }
    }

    private static final class CopyingHashingSink extends CountingSink {

        private final TermHashFunction termHashFunction;
        private final byte[] copyBuffer = new byte[MAX_BENCHMARK_TOKEN_UTF8_BYTES];
        private final long[] destination = new long[2];
        private long hashHigh;
        private long hashLow;

        private CopyingHashingSink(final TermHashFunction termHashFunction) {
            this.termHashFunction = termHashFunction;
        }

        @Override
        void reset() {
            super.reset();
            this.hashHigh = 0L;
            this.hashLow = 0L;
        }

        @Override
        public void emit(
                final int fieldId,
                final AnalyzerId analyzerId,
                final int position,
                final int positionLength,
                final byte[] canonicalNormalizedTermBytes,
                final int offset,
                final int length,
                final AnalyzedTermKind termKind,
                final TokenZoneKind zoneKind,
                final float effectiveWeight,
                final int sourceTokenOrdinal,
                final int alternativeIndex,
                final int alternativeCount) {
            super.emit(
                    fieldId,
                    analyzerId,
                    position,
                    positionLength,
                    canonicalNormalizedTermBytes,
                    offset,
                    length,
                    termKind,
                    zoneKind,
                    effectiveWeight,
                    sourceTokenOrdinal,
                    alternativeIndex,
                    alternativeCount);
            if (length > this.copyBuffer.length) {
                throw new IllegalArgumentException(
                        "Benchmark token length exceeds configured copy-transfer buffer.");
            }
            System.arraycopy(canonicalNormalizedTermBytes, offset, this.copyBuffer, 0, length);
            this.termHashFunction.hashInto(analyzerId, this.copyBuffer, 0, length, this.destination);
            this.hashHigh ^= this.destination[0];
            this.hashLow ^= this.destination[1];
        }
    }

    private static final class RetainedTokenSink extends CountingSink {

        private static final Object NO_RETAINED_TOKEN = new Object();

        private Object lastToken = NO_RETAINED_TOKEN;

        void clearRetainedToken() {
            this.lastToken = NO_RETAINED_TOKEN;
        }

        @Override
        public void emit(
                final int fieldId,
                final AnalyzerId analyzerId,
                final int position,
                final int positionLength,
                final byte[] canonicalNormalizedTermBytes,
                final int offset,
                final int length,
                final AnalyzedTermKind termKind,
                final TokenZoneKind zoneKind,
                final float effectiveWeight,
                final int sourceTokenOrdinal,
                final int alternativeIndex,
                final int alternativeCount) {
            super.emit(
                    fieldId,
                    analyzerId,
                    position,
                    positionLength,
                    canonicalNormalizedTermBytes,
                    offset,
                    length,
                    termKind,
                    zoneKind,
                    effectiveWeight,
                    sourceTokenOrdinal,
                    alternativeIndex,
                    alternativeCount);
            final byte[] retainedBytes = new byte[length];
            System.arraycopy(canonicalNormalizedTermBytes, offset, retainedBytes, 0, length);
            this.lastToken = new WeightedToken(
                    fieldId,
                    analyzerId,
                    position,
                    positionLength,
                    retainedBytes,
                    termKind,
                    zoneKind,
                    effectiveWeight,
                    sourceTokenOrdinal,
                    alternativeIndex,
                    alternativeCount);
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
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            TermHashFunction.requireHashDestination(destination);
            long high = analyzerId.highHigh() ^ analyzerId.highLow();
            long low = analyzerId.lowHigh() ^ analyzerId.lowLow();
            final int end = offset + length;
            for (int index = offset; index < end; index++) {
                high = Long.rotateLeft(high, 11) ^ (normalizedTermBytes[index] & 0xffL);
                low = Long.rotateLeft(low, 13) + (normalizedTermBytes[index] & 0xffL);
            }
            destination[0] = high;
            destination[1] = low;
        }
    }
}

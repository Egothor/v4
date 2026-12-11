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

import java.util.Map;
import java.util.Objects;
import org.egothor.kernel.analysis.internal.AnalyzerPipeline;
import org.egothor.kernel.analysis.internal.CompiledTokenFilter;
import org.egothor.kernel.analysis.internal.CompiledTokenizer;
import org.egothor.kernel.analysis.internal.LowercaseFilter;
import org.egothor.kernel.analysis.internal.PlainTextTokenizer;
import org.egothor.kernel.analysis.internal.PlainTextTokenizerOptions;
import org.egothor.kernel.analysis.internal.RadixorModelLoader;
import org.egothor.kernel.analysis.internal.RadixorStemFilter;
import org.egothor.kernel.analysis.internal.StoplistFilter;
import org.egothor.kernel.analysis.internal.StoplistResource;
import org.egothor.kernel.analysis.internal.StoplistResourceLoader;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.FormatTokenizerKind;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterKind;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;

/**
 * Compiled executable analyzer plan for the Gamma G2 plain-text analyzer runtime.
 *
 * <p>The plan is created once from an immutable {@link AnalyzerProfileDescriptor}. Descriptor
 * validation, option parsing, and selection of concrete tokenizer and filter code happen during
 * compilation. Token processing then runs against resolved primitive configuration and reusable
 * {@link AnalyzerWorkspace} instances. The token loop does not traverse descriptors, maps, option
 * lists, SPI registries, reflection metadata, or regular expressions.</p>
 *
 * <p>The G2 analyzer runtime supports the {@link FormatTokenizerKind#PLAIN_TEXT} tokenizer and a
 * descriptor-ordered chain of built-in {@link TokenFilterKind#LOWERCASE},
 * {@link TokenFilterKind#STOPLIST}, and {@link TokenFilterKind#RADIXOR_STEM} filters. Stoplist
 * resources and Radixor models are loaded, fingerprinted, validated, and resolved into executable
 * state during plan compilation. Extension tokenizers, extension filters, analyzer-to-ingest
 * integration, positional persistence, query binding, scoring, and dynamization are intentionally
 * outside this implementation slice.</p>
 *
 * <p>The plan is immutable and thread-safe. Workspaces returned by {@link #newWorkspace()} are
 * mutable and not thread-safe. The plan owns no I/O resources.</p>
 */
public final class CompiledAnalyzerPlan {

    /**
     * Required plain-text tokenizer option defining the maximum emitted normalized token length in
     * UTF-8 bytes.
     */
    public static final String OPTION_MAX_TOKEN_UTF8_BYTES = "maxTokenUtf8Bytes";

    /**
     * Required plain-text tokenizer option defining apostrophe handling. Supported values are
     * {@code delimiter} and {@code internal_between_letters}.
     */
    public static final String OPTION_APOSTROPHE_POLICY = "apostrophePolicy";

    /**
     * Required plain-text tokenizer option defining hyphen and dash handling. Supported values are
     * {@code delimiter} and {@code internal_between_alnum}.
     */
    public static final String OPTION_HYPHEN_POLICY = "hyphenPolicy";

    /**
     * Required plain-text tokenizer option defining underscore handling. Supported values are
     * {@code delimiter} and {@code token}.
     */
    public static final String OPTION_UNDERSCORE_POLICY = "underscorePolicy";

    /**
     * Required stoplist filter option naming the classpath resource to load.
     */
    public static final String OPTION_STOPLIST_RESOURCE = StoplistResourceLoader.OPTION_RESOURCE;

    private static final String SUPPORTED_BEHAVIOR_VERSION = "1";

    private final AnalyzerId analyzerId;
    private final CompiledTokenizer tokenizer;
    private final AnalyzerPipeline pipeline;
    private final boolean lowercase;
    private final int maxTokenUtf8Bytes;
    private final int maxStemAlternatives;

    private CompiledAnalyzerPlan(
            final AnalyzerId analyzerId,
            final CompiledTokenizer tokenizer,
            final AnalyzerPipeline pipeline,
            final boolean lowercase,
            final int maxTokenUtf8Bytes,
            final int maxStemAlternatives) {
        this.analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        this.tokenizer = Objects.requireNonNull(tokenizer, "tokenizer");
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.lowercase = lowercase;
        this.maxTokenUtf8Bytes = maxTokenUtf8Bytes;
        this.maxStemAlternatives = maxStemAlternatives;
    }

    /**
     * Compiles an analyzer descriptor into a G2 runtime plan.
     *
     * <p>The supplied descriptor remains caller-owned. Unsupported tokenizer kinds, unsupported
     * filter kinds, unsupported Unicode policies, missing required tokenizer options, and unknown
     * tokenizer options fail during this method. This ensures those decisions are not deferred to
     * token emission.</p>
     *
     * @param descriptor analyzer descriptor to compile
     * @return immutable compiled analyzer plan
     * @throws NullPointerException if {@code descriptor} is {@code null}
     * @throws IllegalArgumentException if the descriptor is outside the G2 analyzer runtime
     *         subset
     */
    public static CompiledAnalyzerPlan compile(final AnalyzerProfileDescriptor descriptor) {
        return compile(descriptor, RadixorModelRegistry.create(0));
    }

    /**
     * Compiles an analyzer descriptor using a caller-owned Radixor model registry.
     *
     * <p>The registry is used only during this compilation call to resolve descriptor-managed
     * bundled Radixor models or caller-supplied preloaded model handles. The compiled plan stores
     * immutable resolved model state and does not consult the registry while processing tokens.
     * Analyzer identity remains derived from the supplied descriptor; registry identity, Java
     * object identity, cache order, and local runtime state do not contribute to
     * {@link AnalyzerId}.</p>
     *
     * @param descriptor analyzer descriptor to compile
     * @param radixorModels caller-owned Radixor model registry
     * @return immutable compiled analyzer plan
     * @throws NullPointerException if a parameter is {@code null}
     * @throws IllegalArgumentException if the descriptor is unsupported or a required preloaded
     *         model handle is absent
     */
    public static CompiledAnalyzerPlan compile(
            final AnalyzerProfileDescriptor descriptor,
            final RadixorModelRegistry radixorModels) {
        Objects.requireNonNull(descriptor, "descriptor");
        Objects.requireNonNull(radixorModels, "radixorModels");
        requireSupportedWeightPolicy(descriptor);
        requireRootUnicodePolicy(descriptor);
        final FormatTokenizerDescriptor tokenizerDescriptor = descriptor.tokenizer();
        if (tokenizerDescriptor.kind() != FormatTokenizerKind.PLAIN_TEXT) {
            throw new IllegalArgumentException("The G2 analyzer runtime supports only the PLAIN_TEXT tokenizer.");
        }
        requireSupportedVersion(tokenizerDescriptor.version(), "PLAIN_TEXT tokenizer");
        final PlainTextTokenizerOptions tokenizerOptions = parseTokenizerOptions(tokenizerDescriptor.options());
        final FilterPlan filterPlan = compileFilters(descriptor, tokenizerOptions.maxTokenUtf8Bytes(), radixorModels);
        final AnalyzerPipeline pipeline = new AnalyzerPipeline(descriptor.analyzerId(), filterPlan.filters());
        return new CompiledAnalyzerPlan(
                descriptor.analyzerId(),
                new PlainTextTokenizer(tokenizerOptions),
                pipeline,
                filterPlan.lowercase(),
                tokenizerOptions.maxTokenUtf8Bytes(),
                filterPlan.maxStemAlternatives());
    }

    /**
     * Creates a reusable workspace suitable for this plan.
     *
     * @return mutable workspace owned by the caller
     */
    public AnalyzerWorkspace newWorkspace() {
        return new AnalyzerWorkspace(
                this.maxTokenUtf8Bytes,
                this.maxStemAlternatives,
                this.maxTokenUtf8Bytes);
    }

    /**
     * Returns the full deterministic analyzer identity associated with this plan.
     *
     * @return analyzer identity from the compiled descriptor
     */
    public AnalyzerId analyzerId() {
        return this.analyzerId;
    }

    /**
     * Analyzes one UTF-8 field value and emits normalized tokens to a sink.
     *
     * <p>The input byte slice remains caller-owned and is not retained. The sink receives
     * workspace-owned normalized term slices that remain valid only until the next token is
     * emitted or this method returns. A sink that retains bytes must copy them during the callback,
     * as required by the {@link WeightedTokenSink} contract.</p>
     *
     * <p>The returned count is the value-local exclusive end position of the source token stream.
     * It includes lexical token positions consumed by analyzer stages even when those tokens are
     * later dropped by filters such as stoplists, excludes separators and tokenless input, and
     * counts all analyzer alternatives emitted for one source token as one consumed source
     * position. Callers that concatenate repeated values for the same target field may use the
     * count to advance their own base position without inspecting emitted terms. Empty or tokenless
     * values return {@code 0}.</p>
     *
     * <p>This method clears and reuses the supplied workspace. The workspace and sink are
     * caller-owned and must not be used concurrently with another execution of this plan. The
     * method performs no result-object allocation to report consumed positions; errors from UTF-8
     * validation, token length enforcement, or sink callbacks fail the analysis and no consumed
     * count is returned.</p>
     *
     * @param fieldId non-negative numeric field identifier
     * @param utf8Bytes byte array containing the UTF-8 field value
     * @param offset first input byte offset
     * @param length number of input bytes
     * @param zoneKind emitted token zone kind
     * @param effectiveWeight emitted token weight
     * @param workspace mutable workspace created for this plan
     * @param sink token sink
     * @return value-local source token positions consumed by analysis
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IndexOutOfBoundsException if the input slice is outside {@code utf8Bytes}
     * @throws IllegalArgumentException if the field id, weight, input UTF-8, or token length is
     *         invalid
     */
    public int analyzeToSink(
            final int fieldId,
            final byte[] utf8Bytes,
            final int offset,
            final int length,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final AnalyzerWorkspace workspace,
            final WeightedTokenSink sink) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        Objects.requireNonNull(utf8Bytes, "utf8Bytes");
        Objects.checkFromIndexSize(offset, length, utf8Bytes.length);
        Objects.requireNonNull(zoneKind, "zoneKind");
        if (!Float.isFinite(effectiveWeight) || effectiveWeight <= 0.0f) {
            throw new IllegalArgumentException("effectiveWeight must be finite and positive.");
        }
        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(sink, "sink");
        workspace.clearRuntimeState();
        return this.tokenizer.tokenize(
                this.pipeline,
                fieldId,
                utf8Bytes,
                offset,
                length,
                zoneKind,
                effectiveWeight,
                workspace.tokenWorkspace(),
                sink);
    }

    /**
     * Returns whether this plan applies a lowercase filter.
     *
     * @return {@code true} when a lowercase filter was compiled; otherwise {@code false}
     */
    public boolean lowercasesTokens() {
        return this.lowercase;
    }

    /**
     * Returns the configured maximum normalized token length.
     *
     * @return maximum normalized token length in UTF-8 bytes
     */
    public int maxTokenUtf8Bytes() {
        return this.maxTokenUtf8Bytes;
    }

    private static void requireRootUnicodePolicy(final AnalyzerProfileDescriptor descriptor) {
        if (descriptor.unicodePolicy() != AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE) {
            throw new IllegalArgumentException(
                    "The G2 analyzer runtime requires STABLE_ROOT_UNICODE because language-aware "
                            + "lowercase behavior is not implemented in this slice.");
        }
    }

    private static void requireSupportedWeightPolicy(final AnalyzerProfileDescriptor descriptor) {
        if (descriptor.weightPolicy() != AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS) {
            throw new IllegalArgumentException(
                    "The G2 analyzer runtime supports only PRESERVE_DECLARED_WEIGHTS; Radixor stem "
                            + "alternative weights are internal analyzer emissions in this slice.");
        }
    }

    private static void requireSupportedVersion(final String version, final String componentName) {
        if (!SUPPORTED_BEHAVIOR_VERSION.equals(version)) {
            throw new IllegalArgumentException(
                    "The G2 analyzer runtime supports only behavior version " + SUPPORTED_BEHAVIOR_VERSION
                            + " for " + componentName + ": " + version);
        }
    }

    private static PlainTextTokenizerOptions parseTokenizerOptions(final Map<String, String> options) {
        requireKnownOptionCount(options);
        final int maxTokenUtf8Bytes = parseRequiredPositiveInt(options, OPTION_MAX_TOKEN_UTF8_BYTES);
        final boolean retainApostrophe = parseRequiredPolicy(
                options,
                OPTION_APOSTROPHE_POLICY,
                "delimiter",
                "internal_between_letters");
        final boolean retainHyphen = parseRequiredPolicy(
                options,
                OPTION_HYPHEN_POLICY,
                "delimiter",
                "internal_between_alnum");
        final boolean retainUnderscore = parseRequiredPolicy(
                options,
                OPTION_UNDERSCORE_POLICY,
                "delimiter",
                "token");
        return new PlainTextTokenizerOptions(
                maxTokenUtf8Bytes,
                retainApostrophe,
                retainHyphen,
                retainUnderscore);
    }

    private static void requireKnownOptionCount(final Map<String, String> options) {
        Objects.requireNonNull(options, "options");
        if (options.size() != 4
                || !options.containsKey(OPTION_MAX_TOKEN_UTF8_BYTES)
                || !options.containsKey(OPTION_APOSTROPHE_POLICY)
                || !options.containsKey(OPTION_HYPHEN_POLICY)
                || !options.containsKey(OPTION_UNDERSCORE_POLICY)) {
            throw new IllegalArgumentException(
                    "The G2 analyzer runtime PLAIN_TEXT tokenizer requires exactly these options: "
                            + OPTION_MAX_TOKEN_UTF8_BYTES + ", "
                            + OPTION_APOSTROPHE_POLICY + ", "
                            + OPTION_HYPHEN_POLICY + ", "
                            + OPTION_UNDERSCORE_POLICY + ".");
        }
    }

    private static int parseRequiredPositiveInt(final Map<String, String> options, final String key) {
        final String value = Objects.requireNonNull(options.get(key), key);
        final int parsed;
        try {
            parsed = Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(key + " must be a positive decimal integer.", exception);
        }
        if (parsed <= 0) {
            throw new IllegalArgumentException(key + " must be positive: " + parsed);
        }
        return parsed;
    }

    private static boolean parseRequiredPolicy(
            final Map<String, String> options,
            final String key,
            final String disabledValue,
            final String enabledValue) {
        final String value = Objects.requireNonNull(options.get(key), key);
        if (disabledValue.equals(value)) {
            return false;
        }
        if (enabledValue.equals(value)) {
            return true;
        }
        throw new IllegalArgumentException(
                key + " must be either " + disabledValue + " or " + enabledValue + ": " + value);
    }

    private static FilterPlan compileFilters(
            final AnalyzerProfileDescriptor descriptor,
            final int maxTokenUtf8Bytes,
            final RadixorModelRegistry radixorModels) {
        final CompiledTokenFilter[] filters = new CompiledTokenFilter[descriptor.filters().size()];
        boolean lowercase = false;
        int radixorFilterCount = 0;
        for (int index = 0; index < descriptor.filters().size(); index++) {
            if (descriptor.filters().get(index).kind() == TokenFilterKind.RADIXOR_STEM) {
                radixorFilterCount++;
            }
        }
        if (radixorFilterCount > 1) {
            throw new IllegalArgumentException("G2d supports at most one RADIXOR_STEM filter.");
        }
        int maxStemAlternatives = 0;
        for (int index = 0; index < descriptor.filters().size(); index++) {
            final TokenFilterDescriptor filter = descriptor.filters().get(index);
            if (filter.kind() == TokenFilterKind.LOWERCASE) {
                requireSupportedVersion(filter.version(), "LOWERCASE filter");
                if (!filter.options().isEmpty()) {
                    throw new IllegalArgumentException(
                            "The G2 analyzer runtime LOWERCASE filter does not accept options.");
                }
                filters[index] = new LowercaseFilter(maxTokenUtf8Bytes);
                lowercase = true;
            } else if (filter.kind() == TokenFilterKind.STOPLIST) {
                requireSupportedVersion(filter.version(), "STOPLIST filter");
                final StoplistResource resource = loadStoplist(filter);
                filters[index] = new StoplistFilter(resource.table());
            } else if (filter.kind() == TokenFilterKind.RADIXOR_STEM) {
                requireSupportedVersion(filter.version(), "RADIXOR_STEM filter");
                if (!lowercase) {
                    throw new IllegalArgumentException(
                            "G2d RADIXOR_STEM requires a preceding LOWERCASE filter so GDBS "
                                    + "canonicalization owns case normalization.");
                }
                RadixorModelLoader.validateDescriptorOptions(filter);
                final int configuredMaxStemAlternatives = RadixorModelLoader.parseMaxStemAlternatives(
                        filter.options().get(TokenFilterDescriptor.RADIXOR_MAX_ALTERNATIVES_OPTION));
                final RadixorStemFilter radixorStemFilter = radixorModels.resolveFilter(
                        filter,
                        maxTokenUtf8Bytes,
                        configuredMaxStemAlternatives);
                filters[index] = radixorStemFilter;
                maxStemAlternatives = radixorStemFilter.maxStemAlternatives();
            } else {
                throw new IllegalArgumentException(
                        "The G2 analyzer runtime supports only LOWERCASE, STOPLIST, and RADIXOR_STEM "
                                + "filters; unsupported filter at index " + index + ": " + filter.kind());
            }
        }
        return new FilterPlan(filters, lowercase, maxStemAlternatives);
    }

    private static StoplistResource loadStoplist(final TokenFilterDescriptor filter) {
        if (filter.options().size() != 1 || !filter.options().containsKey(OPTION_STOPLIST_RESOURCE)) {
            throw new IllegalArgumentException(
                    "The G2 analyzer runtime STOPLIST filter requires exactly one option: "
                            + OPTION_STOPLIST_RESOURCE + ".");
        }
        final StoplistResource resource = StoplistResourceLoader.load(
                filter.options().get(OPTION_STOPLIST_RESOURCE),
                CompiledAnalyzerPlan.class);
        if (!resource.fingerprint().equals(filter.fingerprint())) {
            throw new IllegalArgumentException("STOPLIST descriptor fingerprint does not match loaded resource content.");
        }
        return resource;
    }

    private record FilterPlan(CompiledTokenFilter[] filters, boolean lowercase, int maxStemAlternatives) {
    }
}

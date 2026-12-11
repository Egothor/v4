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

package org.egothor.kernel.api.analysis;

import java.util.Map;
import java.util.Objects;

/**
 * Immutable descriptor for one filter stage in an analyzer pipeline.
 *
 * <p>Filter descriptors are ordered by {@link AnalyzerProfileDescriptor}; that order is part of
 * analyzer identity. The descriptor records the stable filter kind, behavior version, language
 * policy, optional content or model fingerprint, and stable options that influence output terms,
 * positions, or weights. It does not implement filtering behavior.</p>
 *
 * <p>Instances are immutable and thread-safe. Option maps are defensively copied and are encoded in
 * sorted key order during analyzer identity derivation. The descriptor owns no filter
 * implementation, stoplist, Radixor model, file handle, memory mapping, or extension resource.
 * Memory use is proportional to the number and length of option keys and values plus retained
 * descriptor strings.</p>
 *
 * @param kind built-in filter kind or {@link TokenFilterKind#EXTERNAL}
 * @param extensionKind stable extension kind identifier when {@code kind} is {@code EXTERNAL};
 *        otherwise an empty string
 * @param version stable filter behavior version
 * @param language language policy that affects this filter, or {@link AnalyzerLanguage#UNDEFINED}
 *        for language-neutral filters
 * @param fingerprint stable content, model, or resource fingerprint; required for stoplist and
 *        Radixor descriptors
 * @param options immutable filter options that affect token output
 */
public record TokenFilterDescriptor(
        TokenFilterKind kind,
        String extensionKind,
        String version,
        AnalyzerLanguage language,
        String fingerprint,
        Map<String, String> options) {

    static final int MAX_FINGERPRINT_UTF8_BYTES = 128;
    /**
     * Stable option key naming the classpath resource used by G2 STOPLIST runtime loading.
     */
    public static final String STOPLIST_RESOURCE_OPTION = "resource";
    /**
     * Stable option key naming the descriptor-visible diacritic removal algorithm.
     */
    public static final String DIACRITIC_REMOVAL_ALGORITHM_OPTION = "algorithm";
    /**
     * Stable diacritic removal algorithm value for Unicode canonical decomposition followed by
     * removal of non-spacing, spacing-combining, and enclosing combining marks.
     */
    public static final String DIACRITIC_REMOVAL_CANONICAL_MARKS = "unicode_canonical_combining_marks";
    /**
     * Stable Radixor option key naming the resolved Radixor dependency version used by the
     * adapter.
     */
    public static final String RADIXOR_DEPENDENCY_VERSION_OPTION = "radixorDependencyVersion";
    /**
     * Stable Radixor option key naming the GDBS adapter behavior version.
     */
    public static final String RADIXOR_ADAPTER_VERSION_OPTION = "adapterVersion";
    /**
     * Stable Radixor option key naming the model source kind.
     */
    public static final String RADIXOR_MODEL_KIND_OPTION = "modelKind";
    /**
     * Stable Radixor option key naming the Radixor model identifier.
     */
    public static final String RADIXOR_MODEL_IDENTIFIER_OPTION = "modelIdentifier";
    /**
     * Stable Radixor option key naming the model resource path when a classpath resource is used.
     */
    public static final String RADIXOR_MODEL_RESOURCE_OPTION = "modelResource";
    /**
     * Stable Radixor option key naming the stemming fallback behavior.
     */
    public static final String RADIXOR_FALLBACK_POLICY_OPTION = "fallbackPolicy";
    /**
     * Stable Radixor option key naming the maximum emitted stem alternatives.
     */
    public static final String RADIXOR_MAX_ALTERNATIVES_OPTION = "maxAlternatives";
    /**
     * Stable Radixor option key naming the candidate selection policy used before emission.
     */
    public static final String RADIXOR_SELECTION_POLICY_OPTION = "selectionPolicy";
    /**
     * Stable Radixor option key naming the count normalization policy.
     */
    public static final String RADIXOR_COUNT_POLICY_OPTION = "countPolicy";
    /**
     * Stable Radixor option key naming the original-token weight share.
     */
    public static final String RADIXOR_ORIGINAL_SHARE_OPTION = "originalShare";
    /**
     * Stable Radixor option key naming the stem-candidate weight share.
     */
    public static final String RADIXOR_STEM_SHARE_OPTION = "stemShare";
    /**
     * Stable Radixor option key naming duplicate stem merge behavior.
     */
    public static final String RADIXOR_DUPLICATE_MERGE_POLICY_OPTION = "duplicateMergePolicy";
    /**
     * Stable Radixor option key naming behavior when a stem equals the original normalized token.
     */
    public static final String RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION = "originalEqualsStemPolicy";
    /**
     * Stable Radixor option key naming unavailable-language behavior.
     */
    public static final String RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION = "unavailableLanguagePolicy";
    /**
     * Stable Radixor option key naming invalid count behavior.
     */
    public static final String RADIXOR_INVALID_COUNT_POLICY_OPTION = "invalidCountPolicy";
    /**
     * Stable Radixor option key naming model loading lifecycle behavior.
     */
    public static final String RADIXOR_MODEL_LOADING_POLICY_OPTION = "modelLoadingPolicy";
    /**
     * Stable Radixor option key naming case-processing compatibility behavior.
     */
    public static final String RADIXOR_CASE_POLICY_OPTION = "caseProcessingPolicy";
    /**
     * Stable Radixor option key naming diacritic-processing compatibility behavior.
     */
    public static final String RADIXOR_DIACRITIC_POLICY_OPTION = "diacriticProcessingPolicy";
    /**
     * Stable Radixor option key naming the Radixor reduction mode used for bundled source models.
     */
    public static final String RADIXOR_REDUCTION_MODE_OPTION = "reductionMode";
    /**
     * Stable G2d Radixor model-kind value for bundled language resources supplied by Radixor.
     */
    public static final String RADIXOR_MODEL_KIND_BUNDLED_LANGUAGE = "bundled-language";
    /**
     * Stable E2b Radixor model-kind value for caller-supplied preloaded model handles resolved by
     * {@code kernel-analysis} at analyzer plan compilation time.
     */
    public static final String RADIXOR_MODEL_KIND_PRELOADED_HANDLE = "preloaded-handle";
    /**
     * Stable G2d Radixor candidate-selection value for selecting the first {@code maxAlternatives}
     * candidates in Radixor's deterministic order.
     */
    public static final String RADIXOR_SELECTION_TOP_N_BY_RADIXOR_ORDER = "TOP_N_BY_RADIXOR_ORDER";
    /**
     * Stable G2d Radixor fallback value that keeps the original token when Radixor returns no
     * candidate.
     */
    public static final String RADIXOR_FALLBACK_ORIGINAL_ON_NO_STEM = "original_on_no_stem";
    /**
     * Stable G2d Radixor count policy requiring positive counts and proportional candidate
     * weighting for enumerated candidate sets.
     */
    public static final String RADIXOR_COUNT_PROPORTIONAL_POSITIVE = "proportional_positive_count";
    /**
     * Stable G2d Radixor duplicate merge policy using canonical UTF-8 byte equality.
     */
    public static final String RADIXOR_DUPLICATE_MERGE_CANONICAL_BYTES = "merge_by_canonical_bytes";
    /**
     * Stable G2d Radixor policy merging stems that equal the original normalized token.
     */
    public static final String RADIXOR_ORIGINAL_EQUALS_STEM_MERGE = "merge_with_original";
    /**
     * Stable G2d fail-closed policy value.
     */
    public static final String RADIXOR_FAIL_CLOSED = "fail_closed";
    /**
     * Stable G2d model-loading policy value for compile-time model resolution.
     */
    public static final String RADIXOR_MODEL_LOADING_COMPILE_TIME = "compile_at_plan_creation";
    /**
     * Stable G2d case policy value. G2d feeds Radixor already-lowercased ASCII tokens only; full
     * {@code Locale.ROOT} lowercase equivalence for non-ASCII tokens is intentionally not claimed
     * by this value.
     */
    public static final String RADIXOR_CASE_GDBS_ASCII_AFTER_LOWERCASE = "gdbs_ascii_after_lowercase";
    /**
     * Stable G2d diacritic policy value requiring Radixor {@code AS_IS} metadata and no GDBS
     * diacritic normalization in this slice.
     */
    public static final String RADIXOR_DIACRITIC_AS_IS_ONLY = "as_is_only";
    /**
     * Stable G2d original token share value.
     */
    public static final String RADIXOR_ORIGINAL_SHARE_DEFAULT = "0.5";
    /**
     * Stable G2d stem candidate share value.
     */
    public static final String RADIXOR_STEM_SHARE_DEFAULT = "0.5";
    private static final String SHA_256_PREFIX = "sha256:";
    private static final int SHA_256_HEX_LENGTH = 64;

    /**
     * Creates a validated token filter descriptor.
     *
     * @throws NullPointerException if any required parameter is {@code null}, or if an option key or
     *         value is {@code null}
     * @throws IllegalArgumentException if required text fields are blank, if a built-in descriptor
     *         supplies an extension kind, if a stoplist or Radixor descriptor lacks a fingerprint,
     *         or if a language-sensitive descriptor uses {@code und}
     */
    public TokenFilterDescriptor {
        kind = Objects.requireNonNull(kind, "kind");
        extensionKind = Objects.requireNonNull(extensionKind, "extensionKind");
        version = FormatTokenizerDescriptor.requireStableText(
                version,
                "version",
                FormatTokenizerDescriptor.MAX_TEXT_UTF8_BYTES);
        language = Objects.requireNonNull(language, "language");
        fingerprint = Objects.requireNonNull(fingerprint, "fingerprint");
        Objects.requireNonNull(options, "options");
        if (kind == TokenFilterKind.EXTERNAL) {
            extensionKind = FormatTokenizerDescriptor.requireStableText(
                    extensionKind,
                    "extensionKind",
                    FormatTokenizerDescriptor.MAX_TEXT_UTF8_BYTES);
        } else if (!extensionKind.isEmpty()) {
            throw new IllegalArgumentException("extensionKind must be empty for built-in filter kinds.");
        }
        if ((kind == TokenFilterKind.STOPLIST || kind == TokenFilterKind.RADIXOR_STEM)
                && fingerprint.isBlank()) {
            throw new IllegalArgumentException("fingerprint must not be blank for " + kind + ".");
        }
        if (kind == TokenFilterKind.STOPLIST || kind == TokenFilterKind.RADIXOR_STEM) {
            fingerprint = requireSha256Fingerprint(fingerprint, "fingerprint");
        } else if (!fingerprint.isEmpty()) {
            fingerprint = FormatTokenizerDescriptor.requireStableText(
                    fingerprint,
                    "fingerprint",
                    MAX_FINGERPRINT_UTF8_BYTES);
        }
        if ((kind == TokenFilterKind.STOPLIST || kind == TokenFilterKind.RADIXOR_STEM)
                && language.isUndefined()) {
            throw new IllegalArgumentException(kind + " requires an explicit language.");
        }
        validateOptions(options);
        if (kind == TokenFilterKind.RADIXOR_STEM) {
            validateRadixorOptions(options);
        }
        options = Map.copyOf(options);
    }

    /**
     * Creates a lowercase filter descriptor.
     *
     * <p>This factory creates descriptor metadata only. It does not instantiate lowercase
     * execution state, inspect locale resources, or perform I/O.</p>
     *
     * @param version stable lowercase behavior version
     * @param language language policy used by the lowercase implementation
     * @return lowercase filter descriptor
     * @throws NullPointerException if a parameter is {@code null}
     * @throws IllegalArgumentException if {@code version} is blank
     */
    public static TokenFilterDescriptor lowercase(
            final String version,
            final AnalyzerLanguage language) {
        return new TokenFilterDescriptor(
                TokenFilterKind.LOWERCASE,
                "",
                version,
                language,
                "",
                Map.of());
    }

    /**
     * Creates a descriptor-visible diacritic removal filter.
     *
     * <p>The descriptor records the selected diacritic-removal semantics for analyzer identity and
     * compatibility catalog decisions. The current Gamma G2 analyzer runtime does not execute this
     * filter, and {@link AnalyzerProfileDescriptor#validateForGammaG1()} rejects descriptors that
     * contain it until a runtime implementation is explicitly added.</p>
     *
     * @param version stable diacritic removal behavior version
     * @param language language policy used by the diacritic removal implementation
     * @return diacritic removal filter descriptor
     * @throws NullPointerException if a parameter is {@code null}
     * @throws IllegalArgumentException if {@code version} is blank
     */
    public static TokenFilterDescriptor removeDiacritics(
            final String version,
            final AnalyzerLanguage language) {
        return new TokenFilterDescriptor(
                TokenFilterKind.REMOVE_DIACRITICS,
                "",
                version,
                language,
                "",
                Map.of(DIACRITIC_REMOVAL_ALGORITHM_OPTION, DIACRITIC_REMOVAL_CANONICAL_MARKS));
    }

    /**
     * Creates a stoplist filter descriptor without a resource option.
     *
     * <p>G2b runtime compilation requires a stable {@code resource} option so stoplist content can
     * be loaded and fingerprint-verified before document processing. This legacy descriptor-only
     * factory cannot infer that resource and is deprecated for G2 runtime use. Use
     * {@link #stoplist(String, AnalyzerLanguage, String, String)} for G2b runtime descriptors.</p>
     *
     * @param version stable stoplist filter behavior version
     * @param language language associated with the stoplist
     * @param stoplistFingerprint stable fingerprint of the stoplist content selected for this
     *        descriptor
     * @return stoplist filter descriptor
     * @throws NullPointerException if a parameter is {@code null}
     * @throws IllegalArgumentException if a text field is blank or {@code language} is undefined
     */
    @Deprecated(since = "0.1", forRemoval = false)
    public static TokenFilterDescriptor stoplist(
            final String version,
            final AnalyzerLanguage language,
            final String stoplistFingerprint) {
        return new TokenFilterDescriptor(
                TokenFilterKind.STOPLIST,
                "",
                version,
                language,
                stoplistFingerprint,
                Map.of());
    }

    /**
     * Creates a stoplist filter descriptor with a stable classpath resource option.
     *
     * <p>The descriptor records the canonical stoplist content fingerprint and the classpath
     * resource name used by the analyzer runtime. The factory does not open, read, validate, or
     * retain ownership of the resource; runtime compilation performs loading and fingerprint
     * verification before document processing.</p>
     *
     * @param version stable stoplist filter behavior version
     * @param language language associated with the stoplist
     * @param stoplistFingerprint stable fingerprint of the canonical parsed stoplist content
     * @param resource stable relative classpath resource name
     * @return stoplist filter descriptor
     * @throws NullPointerException if a parameter is {@code null}
     * @throws IllegalArgumentException if a text field is blank or {@code language} is undefined
     */
    public static TokenFilterDescriptor stoplist(
            final String version,
            final AnalyzerLanguage language,
            final String stoplistFingerprint,
            final String resource) {
        return new TokenFilterDescriptor(
                TokenFilterKind.STOPLIST,
                "",
                version,
                language,
                stoplistFingerprint,
                Map.of(STOPLIST_RESOURCE_OPTION, resource));
    }

    /**
     * Creates an incomplete Radixor stemming filter descriptor.
     *
     * <p>The descriptor records the stable model fingerprint only. It does not load a Radixor model,
     * perform stemming, add a Radixor dependency, or provide the complete G2d runtime option set.
     * Runtime compilation rejects this descriptor in G2d. Use
     * {@link #radixorStemBundledLanguage(String, AnalyzerLanguage, String, String, String, int,
     * String)} for G2d runtime descriptors.</p>
     *
     * @param version stable Radixor adapter or model behavior version
     * @param language language associated with the Radixor model
     * @param modelFingerprint stable fingerprint of the selected Radixor model
     * @return Radixor stem filter descriptor
     * @throws NullPointerException if a parameter is {@code null}
     * @throws IllegalArgumentException if a text field is blank or {@code language} is undefined
     */
    @Deprecated(since = "0.1", forRemoval = false)
    public static TokenFilterDescriptor radixorStem(
            final String version,
            final AnalyzerLanguage language,
            final String modelFingerprint) {
        return new TokenFilterDescriptor(
                TokenFilterKind.RADIXOR_STEM,
                "",
                version,
                language,
                modelFingerprint,
                Map.of());
    }

    /**
     * Creates a complete G2d Radixor stemming descriptor for a bundled Radixor language model.
     *
     * <p>The returned descriptor contains the behavior-affecting G2d option set used by
     * {@code kernel-analysis} while keeping Radixor Java types out of the public API. The
     * {@code modelResource} parameter is a stable bundled classpath resource identifier, not a
     * filesystem path. The model fingerprint remains the canonical model identity; the resource
     * value is included only as a portable load identity and must not contain absolute or
     * traversal-like path syntax.</p>
     *
     * <p>The G2d policy selects {@link #RADIXOR_SELECTION_TOP_N_BY_RADIXOR_ORDER}, validates and
     * loads the model during plan compilation, uses the default {@code 0.5/0.5} original/stem
     * weight split, merges duplicate stems by canonical bytes, merges original-equals-stem into the
     * original emission, fails closed for unavailable languages and invalid counts, requires
     * Radixor {@code AS_IS} diacritic metadata, and allows only already-lowercased ASCII input for
     * Radixor lookup.</p>
     *
     * @param version stable Radixor filter descriptor version
     * @param language language associated with the Radixor model
     * @param modelFingerprint stable SHA-256 fingerprint of the selected Radixor trie
     * @param modelIdentifier stable Radixor bundled language identifier, for example {@code US_UK}
     * @param modelResource stable bundled Radixor classpath resource identifier
     * @param maxAlternatives maximum number of Radixor stem candidates selected per token
     * @param reductionMode stable Radixor reduction mode name
     * @return complete G2d Radixor stem filter descriptor
     * @throws NullPointerException if a reference parameter is {@code null}
     * @throws IllegalArgumentException if text fields are invalid, {@code maxAlternatives} is not
     *         positive, or the fingerprint is not a SHA-256 fingerprint
     */
    public static TokenFilterDescriptor radixorStemBundledLanguage(
            final String version,
            final AnalyzerLanguage language,
            final String modelFingerprint,
            final String modelIdentifier,
            final String modelResource,
            final int maxAlternatives,
            final String reductionMode) {
        if (maxAlternatives <= 0) {
            throw new IllegalArgumentException("maxAlternatives must be positive: " + maxAlternatives);
        }
        final String stableModelIdentifier = FormatTokenizerDescriptor.requireStableText(
                modelIdentifier,
                "modelIdentifier",
                FormatTokenizerDescriptor.MAX_OPTION_VALUE_UTF8_BYTES);
        final String stableModelResource = requirePortableModelResource(
                modelResource,
                "modelResource");
        final String stableReductionMode = FormatTokenizerDescriptor.requireStableText(
                reductionMode,
                "reductionMode",
                FormatTokenizerDescriptor.MAX_OPTION_VALUE_UTF8_BYTES);
        return radixorStem(
                version,
                language,
                modelFingerprint,
                Map.ofEntries(
                        Map.entry(RADIXOR_DEPENDENCY_VERSION_OPTION, "2.2.2"),
                        Map.entry(RADIXOR_ADAPTER_VERSION_OPTION, "1"),
                        Map.entry(RADIXOR_MODEL_KIND_OPTION, RADIXOR_MODEL_KIND_BUNDLED_LANGUAGE),
                        Map.entry(RADIXOR_MODEL_IDENTIFIER_OPTION, stableModelIdentifier),
                        Map.entry(RADIXOR_MODEL_RESOURCE_OPTION, stableModelResource),
                        Map.entry(RADIXOR_FALLBACK_POLICY_OPTION, RADIXOR_FALLBACK_ORIGINAL_ON_NO_STEM),
                        Map.entry(RADIXOR_MAX_ALTERNATIVES_OPTION, Integer.toString(maxAlternatives)),
                        Map.entry(RADIXOR_SELECTION_POLICY_OPTION, RADIXOR_SELECTION_TOP_N_BY_RADIXOR_ORDER),
                        Map.entry(RADIXOR_COUNT_POLICY_OPTION, RADIXOR_COUNT_PROPORTIONAL_POSITIVE),
                        Map.entry(RADIXOR_ORIGINAL_SHARE_OPTION, RADIXOR_ORIGINAL_SHARE_DEFAULT),
                        Map.entry(RADIXOR_STEM_SHARE_OPTION, RADIXOR_STEM_SHARE_DEFAULT),
                        Map.entry(RADIXOR_DUPLICATE_MERGE_POLICY_OPTION, RADIXOR_DUPLICATE_MERGE_CANONICAL_BYTES),
                        Map.entry(RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION, RADIXOR_ORIGINAL_EQUALS_STEM_MERGE),
                        Map.entry(RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION, RADIXOR_FAIL_CLOSED),
                        Map.entry(RADIXOR_INVALID_COUNT_POLICY_OPTION, RADIXOR_FAIL_CLOSED),
                        Map.entry(RADIXOR_MODEL_LOADING_POLICY_OPTION, RADIXOR_MODEL_LOADING_COMPILE_TIME),
                        Map.entry(RADIXOR_CASE_POLICY_OPTION, RADIXOR_CASE_GDBS_ASCII_AFTER_LOWERCASE),
                        Map.entry(RADIXOR_DIACRITIC_POLICY_OPTION, RADIXOR_DIACRITIC_AS_IS_ONLY),
                        Map.entry(RADIXOR_REDUCTION_MODE_OPTION, stableReductionMode)));
    }

    /**
     * Creates a complete E2b Radixor stemming descriptor for a caller-supplied preloaded model
     * handle.
     *
     * <p>The descriptor records deterministic model identity only. It does not retain or expose the
     * runtime model object, and it keeps Radixor Java types out of {@code kernel-api}. Analyzer
     * plan compilation must be supplied with a matching preloaded model handle by the analyzer
     * runtime module. The handle object is runtime payload; object identity never contributes to
     * {@link AnalyzerId} derivation. Callers that construct preloaded handles through
     * {@code kernel-analysis} can use the handle's Radixor-provided trie fingerprint when creating
     * this descriptor, so applications do not need to compute the fingerprint separately.</p>
     *
     * <p>The {@code modelResource} parameter is a stable logical model resource identifier chosen
     * by the caller. It must be portable descriptor text, not a local filesystem path. The
     * {@code modelFingerprint} remains the compatibility identity for custom or preloaded model
     * content.</p>
     *
     * @param version stable Radixor filter descriptor version
     * @param language language associated with the Radixor model
     * @param modelFingerprint stable SHA-256 fingerprint of the preloaded model content or another
     *        documented deterministic model identity
     * @param modelIdentifier stable caller-assigned model identifier
     * @param modelResource stable portable logical model resource identifier
     * @param maxAlternatives maximum number of Radixor stem candidates selected per token
     * @param reductionMode stable Radixor reduction mode name
     * @return complete E2b Radixor stem filter descriptor for a preloaded runtime model handle
     * @throws NullPointerException if a reference parameter is {@code null}
     * @throws IllegalArgumentException if text fields are invalid, {@code maxAlternatives} is not
     *         positive, or the fingerprint is not a SHA-256 fingerprint
     */
    public static TokenFilterDescriptor radixorStemPreloadedModel(
            final String version,
            final AnalyzerLanguage language,
            final String modelFingerprint,
            final String modelIdentifier,
            final String modelResource,
            final int maxAlternatives,
            final String reductionMode) {
        if (maxAlternatives <= 0) {
            throw new IllegalArgumentException("maxAlternatives must be positive: " + maxAlternatives);
        }
        final String stableModelIdentifier = FormatTokenizerDescriptor.requireStableText(
                modelIdentifier,
                "modelIdentifier",
                FormatTokenizerDescriptor.MAX_OPTION_VALUE_UTF8_BYTES);
        final String stableModelResource = requirePortableModelResource(
                modelResource,
                "modelResource");
        final String stableReductionMode = FormatTokenizerDescriptor.requireStableText(
                reductionMode,
                "reductionMode",
                FormatTokenizerDescriptor.MAX_OPTION_VALUE_UTF8_BYTES);
        return radixorStem(
                version,
                language,
                modelFingerprint,
                Map.ofEntries(
                        Map.entry(RADIXOR_DEPENDENCY_VERSION_OPTION, "2.2.2"),
                        Map.entry(RADIXOR_ADAPTER_VERSION_OPTION, "1"),
                        Map.entry(RADIXOR_MODEL_KIND_OPTION, RADIXOR_MODEL_KIND_PRELOADED_HANDLE),
                        Map.entry(RADIXOR_MODEL_IDENTIFIER_OPTION, stableModelIdentifier),
                        Map.entry(RADIXOR_MODEL_RESOURCE_OPTION, stableModelResource),
                        Map.entry(RADIXOR_FALLBACK_POLICY_OPTION, RADIXOR_FALLBACK_ORIGINAL_ON_NO_STEM),
                        Map.entry(RADIXOR_MAX_ALTERNATIVES_OPTION, Integer.toString(maxAlternatives)),
                        Map.entry(RADIXOR_SELECTION_POLICY_OPTION, RADIXOR_SELECTION_TOP_N_BY_RADIXOR_ORDER),
                        Map.entry(RADIXOR_COUNT_POLICY_OPTION, RADIXOR_COUNT_PROPORTIONAL_POSITIVE),
                        Map.entry(RADIXOR_ORIGINAL_SHARE_OPTION, RADIXOR_ORIGINAL_SHARE_DEFAULT),
                        Map.entry(RADIXOR_STEM_SHARE_OPTION, RADIXOR_STEM_SHARE_DEFAULT),
                        Map.entry(RADIXOR_DUPLICATE_MERGE_POLICY_OPTION, RADIXOR_DUPLICATE_MERGE_CANONICAL_BYTES),
                        Map.entry(RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION, RADIXOR_ORIGINAL_EQUALS_STEM_MERGE),
                        Map.entry(RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION, RADIXOR_FAIL_CLOSED),
                        Map.entry(RADIXOR_INVALID_COUNT_POLICY_OPTION, RADIXOR_FAIL_CLOSED),
                        Map.entry(RADIXOR_MODEL_LOADING_POLICY_OPTION, RADIXOR_MODEL_LOADING_COMPILE_TIME),
                        Map.entry(RADIXOR_CASE_POLICY_OPTION, RADIXOR_CASE_GDBS_ASCII_AFTER_LOWERCASE),
                        Map.entry(RADIXOR_DIACRITIC_POLICY_OPTION, RADIXOR_DIACRITIC_AS_IS_ONLY),
                        Map.entry(RADIXOR_REDUCTION_MODE_OPTION, stableReductionMode)));
    }

    /**
     * Creates a Radixor stemming filter descriptor with explicit behavior-affecting options.
     *
     * <p>The option map is part of analyzer identity and is intended to record the Radixor
     * dependency version, adapter behavior version, model identifier, resource identity, fallback
     * behavior, candidate selection policy, alternative bound, count normalization, weight split,
     * merge behavior, unavailable language behavior, invalid-count behavior, model-loading policy,
     * and normalization compatibility policy selected by the runtime. The descriptor does not load
     * Radixor classes, open resources, validate model bytes, or expose Radixor Java types.</p>
     *
     * @param version stable Radixor filter descriptor version
     * @param language language associated with the Radixor model
     * @param modelFingerprint stable fingerprint of the selected Radixor model or documented model
     *        identity
     * @param options stable behavior-affecting Radixor adapter options
     * @return Radixor stem filter descriptor
     * @throws NullPointerException if a parameter is {@code null}, or if an option key or value is
     *         {@code null}
     * @throws IllegalArgumentException if a text field is blank, {@code language} is undefined, the
     *         fingerprint is not a SHA-256 fingerprint, an option is not stable descriptor text, or
     *         {@link #RADIXOR_MODEL_RESOURCE_OPTION} contains local path syntax
     */
    public static TokenFilterDescriptor radixorStem(
            final String version,
            final AnalyzerLanguage language,
            final String modelFingerprint,
            final Map<String, String> options) {
        return new TokenFilterDescriptor(
                TokenFilterKind.RADIXOR_STEM,
                "",
                version,
                language,
                modelFingerprint,
                options);
    }

    /**
     * Creates an extension filter descriptor.
     *
     * <p>Gamma G1 exposes the descriptor boundary but does not support external filters in the
     * built-in validation profile. The supplied option map remains caller-owned and is copied by
     * the returned descriptor. This factory does not load extension code, perform registry lookup,
     * or validate external resources.</p>
     *
     * @param extensionKind stable extension kind identifier
     * @param version stable filter behavior version
     * @param language language policy used by the extension
     * @param fingerprint stable content, model, or resource fingerprint, or an empty string if the
     *        extension is fingerprint-free
     * @param options filter options that affect token output
     * @return extension filter descriptor
     * @throws NullPointerException if a parameter is {@code null}
     * @throws IllegalArgumentException if a text field or option is invalid
     */
    public static TokenFilterDescriptor external(
            final String extensionKind,
            final String version,
            final AnalyzerLanguage language,
            final String fingerprint,
            final Map<String, String> options) {
        return new TokenFilterDescriptor(
                TokenFilterKind.EXTERNAL,
                extensionKind,
                version,
                language,
                fingerprint,
                options);
    }

    private static void validateOptions(final Map<String, String> options) {
        if (options.size() > FormatTokenizerDescriptor.MAX_OPTION_COUNT) {
            throw new IllegalArgumentException("options must contain at most "
                    + FormatTokenizerDescriptor.MAX_OPTION_COUNT + " entries: " + options.size());
        }
        for (Map.Entry<String, String> entry : options.entrySet()) {
            FormatTokenizerDescriptor.requireStableText(
                    entry.getKey(),
                    "option key",
                    FormatTokenizerDescriptor.MAX_OPTION_KEY_UTF8_BYTES);
            FormatTokenizerDescriptor.requireStableText(
                    entry.getValue(),
                    "option value",
                    FormatTokenizerDescriptor.MAX_OPTION_VALUE_UTF8_BYTES);
        }
    }

    private static void validateRadixorOptions(final Map<String, String> options) {
        final String modelResource = options.get(RADIXOR_MODEL_RESOURCE_OPTION);
        if (modelResource != null) {
            requirePortableModelResource(modelResource, RADIXOR_MODEL_RESOURCE_OPTION);
        }
    }

    private static String requirePortableModelResource(final String value, final String name) {
        final String resource = FormatTokenizerDescriptor.requireStableText(
                value,
                name,
                FormatTokenizerDescriptor.MAX_OPTION_VALUE_UTF8_BYTES);
        if (resource.startsWith("/")
                || resource.startsWith("\\")
                || resource.indexOf('\\') >= 0
                || resource.contains("../")
                || resource.contains("/..")
                || "..".equals(resource)
                || resource.contains(":")) {
            throw new IllegalArgumentException(name + " must be a portable logical resource identifier.");
        }
        return resource;
    }

    private static String requireSha256Fingerprint(final String value, final String name) {
        final String fingerprint = FormatTokenizerDescriptor.requireStableText(
                value,
                name,
                MAX_FINGERPRINT_UTF8_BYTES);
        if (!fingerprint.startsWith(SHA_256_PREFIX)
                || fingerprint.length() != SHA_256_PREFIX.length() + SHA_256_HEX_LENGTH) {
            throw new IllegalArgumentException(name + " must use sha256:<64 hex characters>.");
        }
        final StringBuilder canonical = new StringBuilder(fingerprint.length());
        canonical.append(SHA_256_PREFIX);
        for (int index = SHA_256_PREFIX.length(); index < fingerprint.length(); index++) {
            final char character = fingerprint.charAt(index);
            final boolean lower = character >= 'a' && character <= 'f';
            final boolean upper = character >= 'A' && character <= 'F';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !upper && !digit) {
                throw new IllegalArgumentException(name + " must use sha256:<64 hex characters>.");
            }
            canonical.append(Character.toLowerCase(character));
        }
        return canonical.toString();
    }
}

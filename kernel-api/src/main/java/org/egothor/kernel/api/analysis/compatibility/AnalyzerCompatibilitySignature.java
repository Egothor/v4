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

package org.egothor.kernel.api.analysis.compatibility;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerKind;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterKind;

/**
 * Structured compatibility signature derived from a GDBS-known analyzer descriptor.
 *
 * <p>The signature records only descriptor-visible semantics that the known compatibility catalog
 * can reason about without loading tokenizer implementations, analyzer runtime state, stoplist
 * content, or Radixor model classes. Unknown, unsupported, extension, or incomplete descriptors are
 * represented as opaque signatures and are compatible only through exact descriptor identity.
 * Instances are immutable, thread-safe, and resource-free.</p>
 *
 * @param analyzerId deterministic descriptor identity represented by the signature
 * @param known whether the descriptor is fully represented by this signature
 * @param tokenizerKind tokenizer kind
 * @param tokenizerVersion tokenizer behavior version
 * @param tokenizerOptionSignature complete sorted tokenizer option signature
 * @param unicodePolicy descriptor Unicode policy
 * @param weightPolicy descriptor weight policy
 * @param lowercase whether a lowercase stage is present
 * @param lowercaseVersion lowercase behavior version, or an empty string
 * @param lowercaseLanguage language associated with the lowercase stage, or {@code UNDEFINED}
 * @param lowercaseFingerprint lowercase descriptor fingerprint, or an empty string
 * @param diacriticPolicy descriptor-visible diacritic policy
 * @param diacriticVersion diacritic removal behavior version, or an empty string
 * @param diacriticLanguage language associated with diacritic removal, or {@code UNDEFINED}
 * @param diacriticFingerprint diacritic removal descriptor fingerprint, or an empty string
 * @param stoplist whether a stoplist stage is present
 * @param stoplistVersion stoplist behavior version, or an empty string
 * @param stoplistLanguage stoplist language, or {@code UNDEFINED}
 * @param stoplistFingerprint stoplist content fingerprint, or an empty string
 * @param stoplistResource stoplist resource identifier, or an empty string
 * @param stemmerEmissionMode descriptor-visible stemmer emission mode
 * @param stemmerVersion stemmer behavior version, or an empty string
 * @param stemmerLanguage stemmer language, or {@code UNDEFINED}
 * @param stemmerFingerprint stemmer model fingerprint, or an empty string
 * @param stemmerDependencyVersion dependency version, or an empty string
 * @param stemmerAdapterVersion adapter version, or an empty string
 * @param stemmerModelKind model kind, or an empty string
 * @param stemmerModelIdentifier model identifier, or an empty string
 * @param stemmerModelResource model resource identifier, or an empty string
 * @param stemmerReductionMode reduction mode, or an empty string
 * @param stemmerOptionSignature complete descriptor-visible Radixor policy option signature, or an
 *        empty string
 * @param maxStemAlternatives maximum selected stem alternatives
 * @param originalTermRetained whether the original canonical term is retained by a stemmer
 * @param samePositionAlternatives whether stem alternatives share the original token position
 * @param stopwordGapsPreserved whether stopword removals consume positions
 * @param positionLengthOne whether emitted terms have position length one in this catalog slice
 * @param opaqueReason descriptor-safe reason when {@code known} is {@code false}
 */
public record AnalyzerCompatibilitySignature(
        AnalyzerId analyzerId,
        boolean known,
        FormatTokenizerKind tokenizerKind,
        String tokenizerVersion,
        String tokenizerOptionSignature,
        AnalyzerUnicodePolicy unicodePolicy,
        AnalyzerWeightPolicy weightPolicy,
        boolean lowercase,
        String lowercaseVersion,
        AnalyzerLanguage lowercaseLanguage,
        String lowercaseFingerprint,
        AnalyzerDiacriticPolicy diacriticPolicy,
        String diacriticVersion,
        AnalyzerLanguage diacriticLanguage,
        String diacriticFingerprint,
        boolean stoplist,
        String stoplistVersion,
        AnalyzerLanguage stoplistLanguage,
        String stoplistFingerprint,
        String stoplistResource,
        AnalyzerStemmerEmissionMode stemmerEmissionMode,
        String stemmerVersion,
        AnalyzerLanguage stemmerLanguage,
        String stemmerFingerprint,
        String stemmerDependencyVersion,
        String stemmerAdapterVersion,
        String stemmerModelKind,
        String stemmerModelIdentifier,
        String stemmerModelResource,
        String stemmerReductionMode,
        String stemmerOptionSignature,
        int maxStemAlternatives,
        boolean originalTermRetained,
        boolean samePositionAlternatives,
        boolean stopwordGapsPreserved,
        boolean positionLengthOne,
        String opaqueReason) {

    /**
     * Creates a validated compatibility signature.
     *
     * @throws NullPointerException if any reference parameter is {@code null}
     * @throws IllegalArgumentException if text fields are blank where the field contract requires
     *         an empty string for absence, or if numeric values are invalid
     */
    public AnalyzerCompatibilitySignature {
        analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        tokenizerKind = Objects.requireNonNull(tokenizerKind, "tokenizerKind");
        tokenizerVersion = Objects.requireNonNull(tokenizerVersion, "tokenizerVersion");
        tokenizerOptionSignature = Objects.requireNonNull(tokenizerOptionSignature, "tokenizerOptionSignature");
        unicodePolicy = Objects.requireNonNull(unicodePolicy, "unicodePolicy");
        weightPolicy = Objects.requireNonNull(weightPolicy, "weightPolicy");
        lowercaseVersion = Objects.requireNonNull(lowercaseVersion, "lowercaseVersion");
        lowercaseLanguage = Objects.requireNonNull(lowercaseLanguage, "lowercaseLanguage");
        lowercaseFingerprint = Objects.requireNonNull(lowercaseFingerprint, "lowercaseFingerprint");
        diacriticPolicy = Objects.requireNonNull(diacriticPolicy, "diacriticPolicy");
        diacriticVersion = Objects.requireNonNull(diacriticVersion, "diacriticVersion");
        diacriticLanguage = Objects.requireNonNull(diacriticLanguage, "diacriticLanguage");
        diacriticFingerprint = Objects.requireNonNull(diacriticFingerprint, "diacriticFingerprint");
        stoplistVersion = Objects.requireNonNull(stoplistVersion, "stoplistVersion");
        stoplistLanguage = Objects.requireNonNull(stoplistLanguage, "stoplistLanguage");
        stoplistFingerprint = Objects.requireNonNull(stoplistFingerprint, "stoplistFingerprint");
        stoplistResource = Objects.requireNonNull(stoplistResource, "stoplistResource");
        stemmerEmissionMode = Objects.requireNonNull(stemmerEmissionMode, "stemmerEmissionMode");
        stemmerVersion = Objects.requireNonNull(stemmerVersion, "stemmerVersion");
        stemmerLanguage = Objects.requireNonNull(stemmerLanguage, "stemmerLanguage");
        stemmerFingerprint = Objects.requireNonNull(stemmerFingerprint, "stemmerFingerprint");
        stemmerDependencyVersion = Objects.requireNonNull(stemmerDependencyVersion, "stemmerDependencyVersion");
        stemmerAdapterVersion = Objects.requireNonNull(stemmerAdapterVersion, "stemmerAdapterVersion");
        stemmerModelKind = Objects.requireNonNull(stemmerModelKind, "stemmerModelKind");
        stemmerModelIdentifier = Objects.requireNonNull(stemmerModelIdentifier, "stemmerModelIdentifier");
        stemmerModelResource = Objects.requireNonNull(stemmerModelResource, "stemmerModelResource");
        stemmerReductionMode = Objects.requireNonNull(stemmerReductionMode, "stemmerReductionMode");
        stemmerOptionSignature = Objects.requireNonNull(stemmerOptionSignature, "stemmerOptionSignature");
        if (maxStemAlternatives < 0) {
            throw new IllegalArgumentException("maxStemAlternatives must be non-negative: " + maxStemAlternatives);
        }
        opaqueReason = known
                ? ""
                : AnalyzerCompatibilityDiagnostic.requireNonBlank(opaqueReason, "opaqueReason");
    }

    /**
     * Derives a compatibility signature from an analyzer profile descriptor.
     *
     * <p>The method performs deterministic descriptor inspection only. It does not load analyzer
     * runtime implementations, stoplist resources, Radixor classes, or model files.</p>
     *
     * @param descriptor analyzer descriptor to inspect
     * @return known or opaque compatibility signature
     * @throws NullPointerException if {@code descriptor} is {@code null}
     */
    public static AnalyzerCompatibilitySignature fromDescriptor(final AnalyzerProfileDescriptor descriptor) {
        final AnalyzerProfileDescriptor profile = Objects.requireNonNull(descriptor, "descriptor");
        final SignatureBuilder builder = new SignatureBuilder(profile);
        return builder.build();
    }

    /**
     * Returns whether this signature has a descriptor-visible stemmer.
     *
     * @return {@code true} when a stemmer stage is present
     */
    public boolean hasStemmer() {
        return stemmerEmissionMode != AnalyzerStemmerEmissionMode.NONE;
    }

    /**
     * Returns whether this signature has the same base canonicalization as another signature before
     * optional stemming.
     *
     * @param other signature to compare
     * @return {@code true} when tokenizer, Unicode, lowercase, diacritic, and stoplist semantics
     *         match; otherwise {@code false}
     * @throws NullPointerException if {@code other} is {@code null}
     */
    public boolean sameBaseCanonicalization(final AnalyzerCompatibilitySignature other) {
        final AnalyzerCompatibilitySignature right = Objects.requireNonNull(other, "other");
        return tokenizerKind == right.tokenizerKind
                && tokenizerVersion.equals(right.tokenizerVersion)
                && tokenizerOptionSignature.equals(right.tokenizerOptionSignature)
                && unicodePolicy == right.unicodePolicy
                && weightPolicy == right.weightPolicy
                && lowercase == right.lowercase
                && lowercaseVersion.equals(right.lowercaseVersion)
                && lowercaseLanguage.equals(right.lowercaseLanguage)
                && lowercaseFingerprint.equals(right.lowercaseFingerprint)
                && diacriticPolicy == right.diacriticPolicy
                && diacriticVersion.equals(right.diacriticVersion)
                && diacriticLanguage.equals(right.diacriticLanguage)
                && diacriticFingerprint.equals(right.diacriticFingerprint)
                && stoplist == right.stoplist
                && stoplistVersion.equals(right.stoplistVersion)
                && stoplistLanguage.equals(right.stoplistLanguage)
                && stoplistFingerprint.equals(right.stoplistFingerprint)
                && stoplistResource.equals(right.stoplistResource);
    }

    /**
     * Returns whether this signature has the same stemmer model and policy as another signature.
     *
     * @param other signature to compare
     * @return {@code true} when stemmer identity and behavior-affecting options match; otherwise
     *         {@code false}
     * @throws NullPointerException if {@code other} is {@code null}
     */
    public boolean sameStemmerModelAndPolicy(final AnalyzerCompatibilitySignature other) {
        final AnalyzerCompatibilitySignature right = Objects.requireNonNull(other, "other");
        return stemmerEmissionMode == right.stemmerEmissionMode
                && stemmerVersion.equals(right.stemmerVersion)
                && stemmerLanguage.equals(right.stemmerLanguage)
                && stemmerFingerprint.equals(right.stemmerFingerprint)
                && stemmerDependencyVersion.equals(right.stemmerDependencyVersion)
                && stemmerAdapterVersion.equals(right.stemmerAdapterVersion)
                && stemmerModelKind.equals(right.stemmerModelKind)
                && stemmerModelIdentifier.equals(right.stemmerModelIdentifier)
                && stemmerModelResource.equals(right.stemmerModelResource)
                && stemmerReductionMode.equals(right.stemmerReductionMode)
                && stemmerOptionSignature.equals(right.stemmerOptionSignature)
                && maxStemAlternatives == right.maxStemAlternatives
                && originalTermRetained == right.originalTermRetained
                && samePositionAlternatives == right.samePositionAlternatives;
    }

    private static final class SignatureBuilder {

        private static final String KNOWN_RADIXOR_DEPENDENCY_VERSION = "2.2.2";
        private static final String KNOWN_RADIXOR_ADAPTER_VERSION = "1";
        private static final String KNOWN_RADIXOR_REDUCTION_MODE =
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS";

        private final AnalyzerProfileDescriptor descriptor;
        private boolean lowercase;
        private String lowercaseVersion = "";
        private AnalyzerLanguage lowercaseLanguage = AnalyzerLanguage.UNDEFINED;
        private String lowercaseFingerprint = "";
        private AnalyzerDiacriticPolicy diacriticPolicy = AnalyzerDiacriticPolicy.AS_IS;
        private String diacriticVersion = "";
        private AnalyzerLanguage diacriticLanguage = AnalyzerLanguage.UNDEFINED;
        private String diacriticFingerprint = "";
        private boolean stoplist;
        private String stoplistVersion = "";
        private AnalyzerLanguage stoplistLanguage = AnalyzerLanguage.UNDEFINED;
        private String stoplistFingerprint = "";
        private String stoplistResource = "";
        private AnalyzerStemmerEmissionMode stemmerMode = AnalyzerStemmerEmissionMode.NONE;
        private String stemmerVersion = "";
        private AnalyzerLanguage stemmerLanguage = AnalyzerLanguage.UNDEFINED;
        private String stemmerFingerprint = "";
        private String stemmerDependencyVersion = "";
        private String stemmerAdapterVersion = "";
        private String stemmerModelKind = "";
        private String stemmerModelIdentifier = "";
        private String stemmerModelResource = "";
        private String stemmerReductionMode = "";
        private String stemmerOptionSignature = "";
        private int maxStemAlternatives;
        private boolean originalTermRetained;
        private boolean samePositionAlternatives;

        private SignatureBuilder(final AnalyzerProfileDescriptor descriptor) {
            this.descriptor = descriptor;
        }

        private AnalyzerCompatibilitySignature build() {
            if (descriptor.tokenizer().kind() != FormatTokenizerKind.PLAIN_TEXT) {
                return opaque("Unsupported tokenizer kind.");
            }
            final List<TokenFilterDescriptor> filters = descriptor.filters();
            for (int index = 0; index < filters.size(); index++) {
                final TokenFilterDescriptor filter = filters.get(index);
                if (!acceptFilter(filter, index == filters.size() - 1)) {
                    return opaque("Unsupported, repeated, incomplete, or out-of-order filter descriptor.");
                }
            }
            return new AnalyzerCompatibilitySignature(
                    descriptor.analyzerId(),
                    true,
                    descriptor.tokenizer().kind(),
                    descriptor.tokenizer().version(),
                    optionSignature(descriptor.tokenizer().options()),
                    descriptor.unicodePolicy(),
                    descriptor.weightPolicy(),
                    lowercase,
                    lowercaseVersion,
                    lowercaseLanguage,
                    lowercaseFingerprint,
                    diacriticPolicy,
                    diacriticVersion,
                    diacriticLanguage,
                    diacriticFingerprint,
                    stoplist,
                    stoplistVersion,
                    stoplistLanguage,
                    stoplistFingerprint,
                    stoplistResource,
                    stemmerMode,
                    stemmerVersion,
                    stemmerLanguage,
                    stemmerFingerprint,
                    stemmerDependencyVersion,
                    stemmerAdapterVersion,
                    stemmerModelKind,
                    stemmerModelIdentifier,
                    stemmerModelResource,
                    stemmerReductionMode,
                    stemmerOptionSignature,
                    maxStemAlternatives,
                    originalTermRetained,
                    samePositionAlternatives,
                    stoplist,
                    true,
                    "");
        }

        private boolean acceptFilter(final TokenFilterDescriptor filter, final boolean lastFilter) {
            if (filter.kind() == TokenFilterKind.LOWERCASE) {
                if (lowercase || diacriticPolicy != AnalyzerDiacriticPolicy.AS_IS || hasLaterStage()) {
                    return false;
                }
                lowercase = true;
                lowercaseVersion = filter.version();
                lowercaseLanguage = filter.language();
                lowercaseFingerprint = filter.fingerprint();
                return filter.options().isEmpty();
            }
            if (filter.kind() == TokenFilterKind.REMOVE_DIACRITICS) {
                if (diacriticPolicy != AnalyzerDiacriticPolicy.AS_IS || hasLaterStage()) {
                    return false;
                }
                if (filter.options().size() != 1) {
                    return false;
                }
                if (!TokenFilterDescriptor.DIACRITIC_REMOVAL_CANONICAL_MARKS.equals(
                        filter.options().get(TokenFilterDescriptor.DIACRITIC_REMOVAL_ALGORITHM_OPTION))) {
                    return false;
                }
                diacriticPolicy = AnalyzerDiacriticPolicy.REMOVE_CANONICAL_MARKS;
                diacriticVersion = filter.version();
                diacriticLanguage = filter.language();
                diacriticFingerprint = filter.fingerprint();
                return true;
            }
            if (filter.kind() == TokenFilterKind.STOPLIST) {
                if (stoplist || hasStemmer()) {
                    return false;
                }
                if (filter.options().size() != 1) {
                    return false;
                }
                stoplist = true;
                stoplistVersion = filter.version();
                stoplistLanguage = filter.language();
                stoplistFingerprint = filter.fingerprint();
                stoplistResource = filter.options().getOrDefault(TokenFilterDescriptor.STOPLIST_RESOURCE_OPTION, "");
                return !stoplistResource.isEmpty();
            }
            if (filter.kind() == TokenFilterKind.RADIXOR_STEM) {
                if (hasStemmer() || !lastFilter) {
                    return false;
                }
                return acceptRadixor(filter);
            }
            return false;
        }

        private boolean hasLaterStage() {
            return stoplist || hasStemmer();
        }

        private boolean hasStemmer() {
            return stemmerMode != AnalyzerStemmerEmissionMode.NONE;
        }

        private boolean acceptRadixor(final TokenFilterDescriptor filter) {
            final Map<String, String> options = filter.options();
            if (options.size() != 19 || !hasKnownRadixorPolicy(options)) {
                return false;
            }
            stemmerDependencyVersion = value(options, TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION);
            stemmerAdapterVersion = value(options, TokenFilterDescriptor.RADIXOR_ADAPTER_VERSION_OPTION);
            stemmerModelKind = value(options, TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION);
            stemmerModelIdentifier = value(options, TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION);
            stemmerModelResource = value(options, TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION);
            stemmerReductionMode = value(options, TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION);
            final String selectionPolicy = value(options, TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION);
            final String originalShare = value(options, TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION);
            final String maxAlternativesValue = value(options, TokenFilterDescriptor.RADIXOR_MAX_ALTERNATIVES_OPTION);
            if (stemmerDependencyVersion.isEmpty()
                    || stemmerAdapterVersion.isEmpty()
                    || stemmerModelKind.isEmpty()
                    || stemmerModelIdentifier.isEmpty()
                    || stemmerModelResource.isEmpty()
                    || stemmerReductionMode.isEmpty()
                    || selectionPolicy.isEmpty()
                    || originalShare.isEmpty()
                    || maxAlternativesValue.isEmpty()) {
                return false;
            }
            if (!TokenFilterDescriptor.RADIXOR_SELECTION_TOP_N_BY_RADIXOR_ORDER.equals(selectionPolicy)) {
                return false;
            }
            maxStemAlternatives = parsePositiveInt(maxAlternativesValue);
            if (maxStemAlternatives <= 0) {
                return false;
            }
            originalTermRetained = !"0".equals(originalShare) && !"0.0".equals(originalShare);
            samePositionAlternatives = true;
            if (originalTermRetained) {
                stemmerMode = maxStemAlternatives == 1
                        ? AnalyzerStemmerEmissionMode.SELECTED_STEM_WITH_ORIGINAL
                        : AnalyzerStemmerEmissionMode.ALL_ALTERNATIVES_WITH_ORIGINAL;
            } else {
                stemmerMode = AnalyzerStemmerEmissionMode.SELECTED_STEM_ONLY;
            }
            stemmerVersion = filter.version();
            stemmerLanguage = filter.language();
            stemmerFingerprint = filter.fingerprint();
            stemmerOptionSignature = radixorOptionSignature(options);
            return true;
        }

        private static boolean hasKnownRadixorPolicy(final Map<String, String> options) {
            return KNOWN_RADIXOR_DEPENDENCY_VERSION.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION))
                    && KNOWN_RADIXOR_ADAPTER_VERSION.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_ADAPTER_VERSION_OPTION))
                    && TokenFilterDescriptor.RADIXOR_MODEL_KIND_BUNDLED_LANGUAGE.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION))
                    && hasValue(options, TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION)
                    && hasValue(options, TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION)
                    && hasValue(options, TokenFilterDescriptor.RADIXOR_MAX_ALTERNATIVES_OPTION)
                    && isSupportedOriginalShare(value(
                    options,
                    TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION))
                    && TokenFilterDescriptor.RADIXOR_STEM_SHARE_DEFAULT.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_STEM_SHARE_OPTION))
                    && KNOWN_RADIXOR_REDUCTION_MODE.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION))
                    && TokenFilterDescriptor.RADIXOR_FALLBACK_ORIGINAL_ON_NO_STEM.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_FALLBACK_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_SELECTION_TOP_N_BY_RADIXOR_ORDER.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_COUNT_PROPORTIONAL_POSITIVE.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_COUNT_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_DUPLICATE_MERGE_CANONICAL_BYTES.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_DUPLICATE_MERGE_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_ORIGINAL_EQUALS_STEM_MERGE.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_FAIL_CLOSED.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_FAIL_CLOSED.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_INVALID_COUNT_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_MODEL_LOADING_COMPILE_TIME.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_MODEL_LOADING_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_CASE_GDBS_ASCII_AFTER_LOWERCASE.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_CASE_POLICY_OPTION))
                    && TokenFilterDescriptor.RADIXOR_DIACRITIC_AS_IS_ONLY.equals(
                    value(options, TokenFilterDescriptor.RADIXOR_DIACRITIC_POLICY_OPTION));
        }

        private static boolean isSupportedOriginalShare(final String value) {
            return "0".equals(value)
                    || "0.0".equals(value)
                    || TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_DEFAULT.equals(value);
        }

        private static boolean hasValue(final Map<String, String> options, final String key) {
            return !value(options, key).isEmpty();
        }

        private static String radixorOptionSignature(final Map<String, String> options) {
            return value(options, TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_ADAPTER_VERSION_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_FALLBACK_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_MAX_ALTERNATIVES_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_COUNT_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_STEM_SHARE_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_DUPLICATE_MERGE_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_INVALID_COUNT_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_MODEL_LOADING_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_CASE_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_DIACRITIC_POLICY_OPTION)
                    + "\u001f" + value(options, TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION);
        }

        private static String optionSignature(final Map<String, String> options) {
            if (options.isEmpty()) {
                return "";
            }
            final TreeMap<String, String> ordered = new TreeMap<>(options);
            final StringBuilder builder = new StringBuilder();
            for (Map.Entry<String, String> entry : ordered.entrySet()) {
                if (builder.length() > 0) {
                    builder.append('\u001f');
                }
                builder.append(entry.getKey()).append('\u001e').append(entry.getValue());
            }
            return builder.toString();
        }

        private static String value(final Map<String, String> options, final String key) {
            return options.getOrDefault(key, "");
        }

        private static int parsePositiveInt(final String value) {
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException exception) {
                return -1;
            }
        }

        private AnalyzerCompatibilitySignature opaque(final String reason) {
            return new AnalyzerCompatibilitySignature(
                    descriptor.analyzerId(),
                    false,
                    descriptor.tokenizer().kind(),
                    descriptor.tokenizer().version(),
                    optionSignature(descriptor.tokenizer().options()),
                    descriptor.unicodePolicy(),
                    descriptor.weightPolicy(),
                    false,
                    "",
                    AnalyzerLanguage.UNDEFINED,
                    "",
                    AnalyzerDiacriticPolicy.AS_IS,
                    "",
                    AnalyzerLanguage.UNDEFINED,
                    "",
                    false,
                    "",
                    AnalyzerLanguage.UNDEFINED,
                    "",
                    "",
                    AnalyzerStemmerEmissionMode.NONE,
                    "",
                    AnalyzerLanguage.UNDEFINED,
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    0,
                    false,
                    false,
                    false,
                    true,
                    reason);
        }
    }
}

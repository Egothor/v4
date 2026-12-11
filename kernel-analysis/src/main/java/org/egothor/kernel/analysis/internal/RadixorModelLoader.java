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

package org.egothor.kernel.analysis.internal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.stemmer.CaseProcessingMode;
import org.egothor.stemmer.DiacriticProcessingMode;
import org.egothor.stemmer.FrequencyTrie;
import org.egothor.stemmer.ReductionMode;
import org.egothor.stemmer.StemmerPatchTrieLoader;
import org.egothor.stemmer.StemmerPatchTrieLoader.Language;
import org.egothor.stemmer.TrieMetadata;

/**
 * Loader and descriptor validator for the G2d Radixor adapter.
 */
public final class RadixorModelLoader {

    /**
     * Exact Radixor dependency version supported by this implementation slice.
     */
    public static final String RADIXOR_DEPENDENCY_VERSION = "2.2.2";
    /**
     * GDBS Radixor adapter behavior version supported by this implementation slice.
     */
    public static final String ADAPTER_VERSION = "1";
    /**
     * Descriptor value for Radixor bundled source models.
     */
    public static final String MODEL_KIND_BUNDLED_LANGUAGE = "bundled-language";
    /**
     * Descriptor value for precompiled Radixor binary model files.
     */
    public static final String MODEL_KIND_BINARY_FILE = "binary-file";
    /**
     * Descriptor value for missing-stem behavior.
     */
    public static final String FALLBACK_ORIGINAL_ON_NO_STEM = "original_on_no_stem";
    /**
     * Descriptor value for selecting the first N candidates in deterministic Radixor order.
     */
    public static final String SELECTION_TOP_N_BY_RADIXOR_ORDER = "TOP_N_BY_RADIXOR_ORDER";
    /**
     * Descriptor value for positive-count proportional stem weighting.
     */
    public static final String COUNT_PROPORTIONAL_POSITIVE = "proportional_positive_count";
    /**
     * Descriptor value for canonical-byte duplicate merging.
     */
    public static final String DUPLICATE_MERGE_CANONICAL_BYTES = "merge_by_canonical_bytes";
    /**
     * Descriptor value for original-equals-stem merge behavior.
     */
    public static final String ORIGINAL_EQUALS_STEM_MERGE = "merge_with_original";
    /**
     * Descriptor value for fail-closed unavailable-language behavior.
     */
    public static final String UNAVAILABLE_LANGUAGE_FAIL_CLOSED = "fail_closed";
    /**
     * Descriptor value for fail-closed invalid-count behavior.
     */
    public static final String INVALID_COUNT_FAIL_CLOSED = "fail_closed";
    /**
     * Descriptor value for model loading during analyzer plan compilation.
     */
    public static final String MODEL_LOADING_COMPILE_TIME = "compile_at_plan_creation";
    /**
     * Descriptor value for GDBS-owned locale-root lowercase canonicalization.
     */
    public static final String CASE_GDBS_ASCII_AFTER_LOWERCASE = "gdbs_ascii_after_lowercase";
    /**
     * Descriptor value requiring Radixor AS_IS diacritic metadata.
     */
    public static final String DIACRITIC_AS_IS_ONLY = "as_is_only";
    /**
     * Descriptor value for the G2d original token weight share.
     */
    public static final String ORIGINAL_SHARE = "0.5";
    /**
     * Descriptor value for the G2d stem candidate weight share.
     */
    public static final String STEM_SHARE = "0.5";

    private static final int MAX_STEM_ALTERNATIVES = 64;
    private static final String SHA_256_PREFIX = "sha256:";
    private static final int SHA_256_HEX_LENGTH = 64;
    private static final int DIGEST_BUFFER_BYTES = 8_192;
    private static final int MAX_MODEL_BYTES = 16 * 1024 * 1024;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private RadixorModelLoader() {
    }

    /**
     * Loads and validates the Radixor model selected by a descriptor.
     *
     * @param filter Radixor filter descriptor
     * @param maxTokenUtf8Bytes maximum canonical token length in UTF-8 bytes
     * @return compiled Radixor filter
     * @throws NullPointerException if {@code filter} is {@code null}
     * @throws IllegalArgumentException if the descriptor is incomplete, unsupported, or does not
     *         match the loaded model
     */
    public static RadixorStemFilter load(final TokenFilterDescriptor filter, final int maxTokenUtf8Bytes) {
        Objects.requireNonNull(filter, "filter");
        validateDescriptorOptions(filter);
        final Map<String, String> options = filter.options();
        final int maxStemAlternatives = parseMaxStemAlternatives(
                options.get(TokenFilterDescriptor.RADIXOR_MAX_ALTERNATIVES_OPTION));
        final ReductionMode reductionMode = parseReductionMode(
                options.get(TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION));
        final FrequencyTrie<String> trie = loadModel(
                options.get(TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION),
                options.get(TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION),
                options.get(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION),
                filter.language(),
                reductionMode);
        validateMetadata(trie.metadata(), reductionMode);
        final String fingerprint = fingerprintTrie(trie);
        if (!fingerprint.equals(filter.fingerprint())) {
            throw new IllegalArgumentException("RADIXOR_STEM descriptor fingerprint does not match model trie.");
        }
        return new RadixorStemFilter(trie, trie.traversalDirection(), maxTokenUtf8Bytes, maxStemAlternatives);
    }

    /**
     * Validates descriptor options shared by bundled and preloaded Radixor model resolution.
     *
     * @param filter Radixor filter descriptor
     */
    public static void validateDescriptorOptions(final TokenFilterDescriptor filter) {
        Objects.requireNonNull(filter, "filter");
        final Map<String, String> options = filter.options();
        requireRequiredOptions(options);
        requireValue(options, TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION, RADIXOR_DEPENDENCY_VERSION);
        requireValue(options, TokenFilterDescriptor.RADIXOR_ADAPTER_VERSION_OPTION, ADAPTER_VERSION);
        requireValue(options, TokenFilterDescriptor.RADIXOR_FALLBACK_POLICY_OPTION, FALLBACK_ORIGINAL_ON_NO_STEM);
        requireValue(options, TokenFilterDescriptor.RADIXOR_COUNT_POLICY_OPTION, COUNT_PROPORTIONAL_POSITIVE);
        requireValue(options, TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION, ORIGINAL_SHARE);
        requireValue(options, TokenFilterDescriptor.RADIXOR_STEM_SHARE_OPTION, STEM_SHARE);
        requireValue(options, TokenFilterDescriptor.RADIXOR_DUPLICATE_MERGE_POLICY_OPTION, DUPLICATE_MERGE_CANONICAL_BYTES);
        requireValue(options, TokenFilterDescriptor.RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION, ORIGINAL_EQUALS_STEM_MERGE);
        requireValue(
                options,
                TokenFilterDescriptor.RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION,
                UNAVAILABLE_LANGUAGE_FAIL_CLOSED);
        requireValue(options, TokenFilterDescriptor.RADIXOR_INVALID_COUNT_POLICY_OPTION, INVALID_COUNT_FAIL_CLOSED);
        requireValue(options, TokenFilterDescriptor.RADIXOR_MODEL_LOADING_POLICY_OPTION, MODEL_LOADING_COMPILE_TIME);
        requireValue(options, TokenFilterDescriptor.RADIXOR_CASE_POLICY_OPTION, CASE_GDBS_ASCII_AFTER_LOWERCASE);
        requireValue(options, TokenFilterDescriptor.RADIXOR_DIACRITIC_POLICY_OPTION, DIACRITIC_AS_IS_ONLY);
        requireValue(
                options,
                TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION,
                SELECTION_TOP_N_BY_RADIXOR_ORDER);
        requirePortableResourceIdentifier(options.get(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION));
    }

    /**
     * Computes the canonical SHA-256 fingerprint for a bundled Radixor trie using the default
     * reduction mode.
     *
     * @param resourcePath Radixor classpath resource path
     * @return lowercase {@code sha256:<hex>} fingerprint
     * @throws NullPointerException if {@code resourcePath} is {@code null}
     * @throws IllegalArgumentException if the resource cannot be loaded
     */
    public static String fingerprintBundledResource(final String resourcePath) {
        return fingerprintBundledResource(
                resourcePath,
                ReductionMode.MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS.name());
    }

    /**
     * Computes the canonical SHA-256 fingerprint for a bundled Radixor trie.
     *
     * @param resourcePath Radixor classpath resource path
     * @param reductionModeValue reduction mode name used to build the trie
     * @return lowercase {@code sha256:<hex>} fingerprint
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if the resource cannot be loaded
     */
    public static String fingerprintBundledResource(final String resourcePath, final String reductionModeValue) {
        Objects.requireNonNull(resourcePath, "resourcePath");
        final Language language = languageForResource(resourcePath);
        final FrequencyTrie<String> trie = loadModel(
                MODEL_KIND_BUNDLED_LANGUAGE,
                language.name(),
                resourcePath,
                new AnalyzerLanguage(tagForLanguage(language)),
                parseReductionMode(reductionModeValue));
        return fingerprintTrie(trie);
    }

    /**
     * Validates and canonicalizes a Radixor trie fingerprint.
     *
     * @param trie immutable Radixor trie
     * @return lowercase {@code sha256:<hex>} fingerprint supplied by Radixor
     * @throws NullPointerException if {@code trie} is {@code null}
     * @throws IllegalArgumentException if Radixor returns a malformed fingerprint
     */
    public static String fingerprintTrie(final FrequencyTrie<String> trie) {
        Objects.requireNonNull(trie, "trie");
        return requireSha256Fingerprint(trie.getFingerprint(), "Radixor trie fingerprint");
    }

    /**
     * Computes a canonical SHA-256 fingerprint for a binary model fixture.
     *
     * <p>This helper streams raw file bytes and does not parse, load, or validate a Radixor trie.
     * It exists for descriptor validation tests that prove local binary-file model resources remain
     * unsupported by the runtime model loader.</p>
     *
     * @param path Radixor binary model path
     * @return lowercase {@code sha256:<hex>} fingerprint of the file bytes
     * @throws NullPointerException if {@code path} is {@code null}
     * @throws IllegalArgumentException if the file cannot be read or exceeds the supported Radixor
     *         model-resource size
     */
    public static String fingerprintBinaryFile(final Path path) {
        Objects.requireNonNull(path, "path");
        final MessageDigest digest = newSha256();
        try (InputStream input = Files.newInputStream(path)) {
            updateDigest(digest, input, "binary Radixor model");
        } catch (IOException exception) {
            throw new IllegalArgumentException("Radixor binary model file could not be read.", exception);
        }
        return "sha256:" + toHex(digest.digest());
    }

    private static void requireRequiredOptions(final Map<String, String> options) {
        if (options.size() != 19
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_ADAPTER_VERSION_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_FALLBACK_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_MAX_ALTERNATIVES_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_COUNT_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_STEM_SHARE_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_DUPLICATE_MERGE_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_INVALID_COUNT_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_MODEL_LOADING_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_CASE_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_DIACRITIC_POLICY_OPTION)
                || !options.containsKey(TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION)) {
            throw new IllegalArgumentException("RADIXOR_STEM requires the complete G2d option set.");
        }
    }

    private static void requireValue(
            final Map<String, String> options,
            final String key,
            final String expectedValue) {
        final String actualValue = Objects.requireNonNull(options.get(key), key);
        if (!expectedValue.equals(actualValue)) {
            throw new IllegalArgumentException(
                    key + " must be " + expectedValue + " for G2d RADIXOR_STEM: " + actualValue);
        }
    }

    /**
     * Parses and validates the bounded Radixor alternative count option.
     *
     * @param value decimal option value
     * @return parsed maximum alternative count
     */
    public static int parseMaxStemAlternatives(final String value) {
        final int parsed;
        try {
            parsed = Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("maxAlternatives must be a positive decimal integer.", exception);
        }
        if (parsed <= 0 || parsed > MAX_STEM_ALTERNATIVES) {
            throw new IllegalArgumentException(
                    "maxAlternatives must be between 1 and " + MAX_STEM_ALTERNATIVES + ": " + parsed);
        }
        return parsed;
    }

    private static Language parseLanguage(final String value) {
        try {
            return Language.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported Radixor language model: " + value, exception);
        }
    }

    /**
     * Loads and validates a bundled Radixor model trie.
     *
     * @param language descriptor language
     * @param modelIdentifier bundled language identifier
     * @param resourceIdentifier bundled resource identifier
     * @param reductionModeValue reduction mode name
     * @return immutable compiled Radixor trie
     */
    public static FrequencyTrie<String> loadBundledTrie(
            final AnalyzerLanguage language,
            final String modelIdentifier,
            final String resourceIdentifier,
            final String reductionModeValue) {
        final ReductionMode reductionMode = parseReductionMode(reductionModeValue);
        final FrequencyTrie<String> trie = loadModel(
                MODEL_KIND_BUNDLED_LANGUAGE,
                modelIdentifier,
                resourceIdentifier,
                language,
                reductionMode);
        validateModelMetadata(trie.metadata(), reductionMode);
        return trie;
    }

    /**
     * Loads a bundled Radixor model trie and verifies its fingerprint against an explicit
     * assertion.
     *
     * @param language descriptor language
     * @param modelIdentifier bundled language identifier
     * @param resourceIdentifier bundled resource identifier
     * @param expectedFingerprint expected model fingerprint
     * @param reductionModeValue reduction mode name
     * @return immutable compiled Radixor trie
     */
    public static FrequencyTrie<String> loadBundledTrie(
            final AnalyzerLanguage language,
            final String modelIdentifier,
            final String resourceIdentifier,
            final String expectedFingerprint,
            final String reductionModeValue) {
        final FrequencyTrie<String> trie = loadBundledTrie(
                language,
                modelIdentifier,
                resourceIdentifier,
                reductionModeValue);
        final String fingerprint = fingerprintTrie(trie);
        if (!fingerprint.equals(expectedFingerprint)) {
            throw new IllegalArgumentException("RADIXOR_STEM descriptor fingerprint does not match model trie.");
        }
        return trie;
    }

    /**
     * Validates a preloaded model's metadata against the descriptor-selected reduction mode.
     *
     * @param metadata trie metadata
     * @param reductionMode selected reduction mode
     */
    public static void validateModelMetadata(final TrieMetadata metadata, final ReductionMode reductionMode) {
        validateMetadata(metadata, reductionMode);
    }

    /**
     * Validates model descriptor text.
     *
     * @param value descriptor value
     * @param name value name
     * @return canonical descriptor text
     */
    public static String requireStableModelText(final String value, final String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        final int byteLength = value.getBytes(StandardCharsets.UTF_8).length;
        if (byteLength > 512) {
            throw new IllegalArgumentException(name + " must be at most 512 UTF-8 bytes: " + byteLength);
        }
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (Character.isISOControl(character)) {
                throw new IllegalArgumentException(name + " must not contain control characters.");
            }
        }
        return value;
    }

    /**
     * Fails for unsupported model kinds with a generic return type for expression use.
     *
     * @param modelKind unsupported model kind
     * @param <T> expected return type
     * @return never returns
     */
    public static <T> T loadUnsupportedModelKind(final String modelKind) {
        throw new IllegalArgumentException("Unsupported Radixor model kind: " + modelKind);
    }

    private static FrequencyTrie<String> loadModel(
            final String modelKind,
            final String modelIdentifier,
            final String resourceIdentifier,
            final AnalyzerLanguage descriptorLanguage,
            final ReductionMode reductionMode) {
        try {
            if (MODEL_KIND_BUNDLED_LANGUAGE.equals(modelKind)) {
                final Language language = parseLanguage(modelIdentifier);
                requireLanguageMatches(descriptorLanguage, language);
                requireResource(resourceIdentifier, language.resourcePath());
                requirePortableResourceIdentifier(resourceIdentifier);
                return StemmerPatchTrieLoader.load(language, true, reductionMode);
            }
            if (MODEL_KIND_BINARY_FILE.equals(modelKind)) {
                requireNonBlankModelIdentifier(modelIdentifier);
                requirePortableResourceIdentifier(resourceIdentifier);
                throw new IllegalArgumentException(
                        "G2d RADIXOR_STEM does not accept local binary-file model resources.");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("RADIXOR_STEM model could not be loaded.", exception);
        }
        return loadUnsupportedModelKind(modelKind);
    }

    private static void requireResource(final String actualResource, final String expectedResource) {
        if (!expectedResource.equals(actualResource)) {
            throw new IllegalArgumentException(
                    TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION
                            + " must be "
                            + expectedResource
                            + " for the selected bundled Radixor language.");
        }
    }

    /**
     * Validates a portable logical Radixor model resource identifier.
     *
     * <p>The identifier may be included in analyzer identity and registry keys, so it must not be a
     * local filesystem path, platform-specific drive path, or traversal-style path.</p>
     *
     * @param resourceIdentifier descriptor-visible logical resource identifier
     * @throws NullPointerException if {@code resourceIdentifier} is {@code null}
     * @throws IllegalArgumentException if the identifier is blank or contains local path syntax
     */
    public static void requirePortableResourceIdentifier(final String resourceIdentifier) {
        Objects.requireNonNull(resourceIdentifier, "resourceIdentifier");
        if (resourceIdentifier.isBlank()) {
            throw new IllegalArgumentException("Radixor model resource identifier must not be blank.");
        }
        if (resourceIdentifier.startsWith("/")
                || resourceIdentifier.startsWith("\\")
                || resourceIdentifier.indexOf('\\') >= 0
                || resourceIdentifier.contains("../")
                || resourceIdentifier.contains("/..")
                || "..".equals(resourceIdentifier)
                || resourceIdentifier.contains(":")) {
            throw new IllegalArgumentException(
                    "Radixor model resource identifier must be a portable classpath resource name.");
        }
    }

    private static void requireNonBlankModelIdentifier(final String modelIdentifier) {
        if (modelIdentifier.isBlank()) {
            throw new IllegalArgumentException("Radixor model identifier must not be blank.");
        }
    }

    private static ReductionMode parseReductionMode(final String value) {
        try {
            return ReductionMode.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported Radixor reduction mode: " + value, exception);
        }
    }

    private static void requireLanguageMatches(final AnalyzerLanguage descriptorLanguage, final Language modelLanguage) {
        final String expectedTag = tagForLanguage(modelLanguage);
        if (!expectedTag.equals(descriptorLanguage.tag())) {
            throw new IllegalArgumentException(
                    "RADIXOR_STEM descriptor language "
                            + descriptorLanguage.tag()
                            + " does not match model "
                            + modelLanguage.name()
                            + " expected tag "
                            + expectedTag
                            + ".");
        }
    }

    private static String tagForLanguage(final Language modelLanguage) {
        return switch (modelLanguage) {
            case CS_CZ -> "cs";
            case DA_DK -> "da";
            case DE_DE -> "de";
            case ES_ES -> "es";
            case FA_IR -> "fa";
            case FI_FI -> "fi";
            case FR_FR -> "fr";
            case HE_IL -> "he";
            case HU_HU -> "hu";
            case IT_IT -> "it";
            case NB_NO -> "nb";
            case NL_NL -> "nl";
            case NN_NO -> "nn";
            case PL_PL -> "pl";
            case PT_PT -> "pt";
            case RU_RU -> "ru";
            case SV_SE -> "sv";
            case UK_UA -> "uk";
            case US_UK -> "en";
            case YI -> "yi";
        };
    }

    private static Language languageForResource(final String resourcePath) {
        for (Language language : Language.values()) {
            if (language.resourcePath().equals(resourcePath)) {
                return language;
            }
        }
        throw new IllegalArgumentException("Unsupported Radixor bundled resource: " + resourcePath);
    }

    private static void validateMetadata(final TrieMetadata metadata, final ReductionMode reductionMode) {
        if (metadata.caseProcessingMode() != CaseProcessingMode.LOWERCASE_WITH_LOCALE_ROOT) {
            throw new IllegalArgumentException(
                    "RADIXOR_STEM requires LOWERCASE_WITH_LOCALE_ROOT model case metadata.");
        }
        if (metadata.diacriticProcessingMode() != DiacriticProcessingMode.AS_IS) {
            throw new IllegalArgumentException("RADIXOR_STEM requires AS_IS model diacritic metadata.");
        }
        if (metadata.reductionSettings().reductionMode() != reductionMode) {
            throw new IllegalArgumentException("RADIXOR_STEM loaded model reduction mode mismatch.");
        }
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is not available.", exception);
        }
    }

    private static void updateDigest(
            final MessageDigest digest,
            final InputStream input,
            final String resourceDescription) throws IOException {
        final byte[] buffer = new byte[DIGEST_BUFFER_BYTES];
        int totalBytes = 0;
        int bytesRead = input.read(buffer);
        while (bytesRead >= 0) {
            totalBytes = Math.addExact(totalBytes, bytesRead);
            if (totalBytes > MAX_MODEL_BYTES) {
                throw new IllegalArgumentException(
                        "Radixor model resource exceeds maximum supported size: "
                                + resourceDescription);
            }
            digest.update(buffer, 0, bytesRead);
            bytesRead = input.read(buffer);
        }
    }

    private static String toHex(final byte[] bytes) {
        final char[] chars = new char[bytes.length * 2];
        int charIndex = 0;
        for (byte value : bytes) {
            final int unsigned = value & 0xff;
            chars[charIndex] = HEX[unsigned >>> 4];
            chars[charIndex + 1] = HEX[unsigned & 0x0f];
            charIndex += 2;
        }
        return new String(chars);
    }

    private static String requireSha256Fingerprint(final String value, final String name) {
        Objects.requireNonNull(value, name);
        final int hexOffset;
        if (value.startsWith(SHA_256_PREFIX)) {
            if (value.length() != SHA_256_PREFIX.length() + SHA_256_HEX_LENGTH) {
                throw new IllegalArgumentException(name + " must use sha256:<64 hex characters>.");
            }
            hexOffset = SHA_256_PREFIX.length();
        } else if (value.length() == SHA_256_HEX_LENGTH) {
            hexOffset = 0;
        } else {
            throw new IllegalArgumentException(name + " must use sha256:<64 hex characters>.");
        }
        final StringBuilder canonical = new StringBuilder(SHA_256_PREFIX.length() + SHA_256_HEX_LENGTH);
        canonical.append(SHA_256_PREFIX);
        for (int index = hexOffset; index < value.length(); index++) {
            final char character = value.charAt(index);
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

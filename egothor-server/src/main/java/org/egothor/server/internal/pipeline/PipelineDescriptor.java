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

package org.egothor.server.internal.pipeline;

import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;

/**
 * Bounded, code-free analyzer pipeline descriptor persisted by the T9 registry.
 *
 * <p>The descriptor is data only. It does not name Java classes, scripts, executable providers, or
 * runtime extension points. Analyzer identity is derived using the public kernel analyzer
 * descriptor API and validated through the Gamma G1 built-in surface.</p>
 *
 * @param analyzerName diagnostic analyzer name
 * @param tokenizerComponentId tokenizer component identifier
 * @param charFilterComponentIds ordered character-filter component identifiers
 * @param tokenFilterComponentIds ordered token-filter component identifiers
 * @param normalizerComponentIds ordered normalizer component identifiers
 * @param languageTag stable analyzer language tag
 * @param caseFolding case-folding policy name
 * @param stemming stemming policy name
 * @param stopwordsRef optional logical stopwords reference
 * @param synonymsRef optional logical synonyms reference
 * @param charMapRef optional logical character-map reference
 * @param componentOptions bounded component option map
 * @param analyzerId full analyzer id derived from public analyzer descriptor bytes
 */
public record PipelineDescriptor(
        String analyzerName,
        String tokenizerComponentId,
        List<String> charFilterComponentIds,
        List<String> tokenFilterComponentIds,
        List<String> normalizerComponentIds,
        String languageTag,
        String caseFolding,
        String stemming,
        String stopwordsRef,
        String synonymsRef,
        String charMapRef,
        Map<String, String> componentOptions,
        String analyzerId) {

    private static final String PLAIN_TEXT_TOKENIZER = "plain-text";
    private static final String LOWERCASE_FILTER = "lowercase";
    private static final String OPTION_MAX_TOKEN_UTF8_BYTES = "maxTokenUtf8Bytes";
    private static final String OPTION_APOSTROPHE_POLICY = "apostrophePolicy";
    private static final String OPTION_HYPHEN_POLICY = "hyphenPolicy";
    private static final String OPTION_UNDERSCORE_POLICY = "underscorePolicy";

    /**
     * Creates a validated pipeline descriptor.
     *
     * <p>The descriptor is bounded, code-free, and validated against the public analyzer profile
     * identity derived from the persisted descriptor fields. The constructor does not perform
     * analyzer execution, class loading, service discovery, or script evaluation.</p>
     *
     * @throws PipelineRegistryFormatException if any descriptor field is invalid or if
     *         {@code analyzerId} does not match the public analyzer descriptor identity
     */
    public PipelineDescriptor {
        analyzerName = PipelineValidation.validateDisplayName(analyzerName, "analyzerName");
        tokenizerComponentId = PipelineValidation.validateComponentId(tokenizerComponentId, "tokenizerComponentId");
        charFilterComponentIds = PipelineValidation.validateOrderedComponentList(
                charFilterComponentIds,
                "charFilterComponentIds");
        tokenFilterComponentIds = PipelineValidation.validateOrderedComponentList(
                tokenFilterComponentIds,
                "tokenFilterComponentIds");
        normalizerComponentIds = PipelineValidation.validateOrderedComponentList(
                normalizerComponentIds,
                "normalizerComponentIds");
        languageTag = PipelineValidation.validateReference(languageTag, "languageTag");
        caseFolding = PipelineValidation.validateReference(caseFolding, "caseFolding");
        stemming = PipelineValidation.validateReference(stemming, "stemming");
        stopwordsRef = PipelineValidation.validateReference(stopwordsRef, "stopwordsRef");
        synonymsRef = PipelineValidation.validateReference(synonymsRef, "synonymsRef");
        charMapRef = PipelineValidation.validateReference(charMapRef, "charMapRef");
        componentOptions = PipelineValidation.validateOptions(componentOptions);
        analyzerId = PipelineValidation.validateSha256(analyzerId, "analyzerId");
        final String derivedAnalyzerId = deriveAnalyzerIdHex(
                analyzerName,
                tokenizerComponentId,
                tokenFilterComponentIds,
                languageTag);
        if (!derivedAnalyzerId.equals(analyzerId)) {
            throw new PipelineRegistryFormatException("analyzerId does not match public analyzer descriptor identity.");
        }
    }

    /**
     * Creates a descriptor and derives its public analyzer identity.
     *
     * @param analyzerName bounded diagnostic analyzer name
     * @param tokenizerComponentId registered tokenizer component id
     * @param charFilterComponentIds ordered character-filter component ids
     * @param tokenFilterComponentIds ordered token-filter component ids
     * @param normalizerComponentIds ordered normalizer component ids
     * @param languageTag stable language tag
     * @param caseFolding case-folding policy name
     * @param stemming stemming policy name
     * @param stopwordsRef optional logical stopwords reference
     * @param synonymsRef optional logical synonyms reference
     * @param charMapRef optional logical character-map reference
     * @param componentOptions bounded component option map
     * @return a validated pipeline descriptor
     * @throws PipelineRegistryFormatException if the descriptor is invalid or unsupported
     */
    public static PipelineDescriptor create(
            final String analyzerName,
            final String tokenizerComponentId,
            final List<String> charFilterComponentIds,
            final List<String> tokenFilterComponentIds,
            final List<String> normalizerComponentIds,
            final String languageTag,
            final String caseFolding,
            final String stemming,
            final String stopwordsRef,
            final String synonymsRef,
            final String charMapRef,
            final Map<String, String> componentOptions) {
        final String analyzerId = deriveAnalyzerIdHex(
                analyzerName,
                tokenizerComponentId,
                tokenFilterComponentIds,
                languageTag);
        return new PipelineDescriptor(
                analyzerName,
                tokenizerComponentId,
                charFilterComponentIds,
                tokenFilterComponentIds,
                normalizerComponentIds,
                languageTag,
                caseFolding,
                stemming,
                stopwordsRef,
                synonymsRef,
                charMapRef,
                componentOptions,
                analyzerId);
    }

    /**
     * Returns the deterministic SHA-256 fingerprint over the canonical descriptor.
     *
     * @return descriptor fingerprint suitable for registry and snapshot compatibility checks
     */
    public PipelineDescriptorFingerprint fingerprint() {
        return PipelineDescriptorFingerprint.ofCanonical(PipelineRegistryCodec.canonicalDescriptor(this));
    }

    /**
     * Returns the public analyzer profile descriptor represented by this pipeline descriptor.
     *
     * <p>The returned value is built through public kernel analyzer API types only. It is intended
     * for server-side configuration binding and does not execute analysis.</p>
     *
     * @return public analyzer profile descriptor
     * @throws PipelineRegistryFormatException if the descriptor uses a component unsupported by the
     *         current public analyzer surface
     */
    public AnalyzerProfileDescriptor analyzerProfileDescriptor() {
        return publicAnalyzerProfile(analyzerName, tokenizerComponentId, tokenFilterComponentIds, languageTag);
    }

    private static String deriveAnalyzerIdHex(
            final String analyzerName,
            final String tokenizerComponentId,
            final List<String> tokenFilterComponentIds,
            final String languageTag) {
        final AnalyzerProfileDescriptor profile =
                publicAnalyzerProfile(analyzerName, tokenizerComponentId, tokenFilterComponentIds, languageTag);
        profile.validateForGammaG1();
        final AnalyzerId id = profile.analyzerId();
        return "sha256:" + HexSupport.hex(id.copyBytes());
    }

    private static AnalyzerProfileDescriptor publicAnalyzerProfile(
            final String analyzerName,
            final String tokenizerComponentId,
            final List<String> tokenFilterComponentIds,
            final String languageTag) {
        if (!PLAIN_TEXT_TOKENIZER.equals(tokenizerComponentId)) {
            throw new PipelineRegistryFormatException("Only the public plain-text tokenizer is supported by T9.");
        }
        final java.util.ArrayList<TokenFilterDescriptor> filters =
                new java.util.ArrayList<>(tokenFilterComponentIds.size());
        final AnalyzerLanguage language = new AnalyzerLanguage(languageTag);
        for (final String componentId : tokenFilterComponentIds) {
            if (LOWERCASE_FILTER.equals(componentId)) {
                filters.add(TokenFilterDescriptor.lowercase("1", language));
            } else {
                throw new PipelineRegistryFormatException("Unsupported public analyzer filter component.");
            }
        }
        return new AnalyzerProfileDescriptor(
                analyzerName,
                FormatTokenizerDescriptor.plainText("1", plainTextTokenizerOptions()),
                filters,
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static Map<String, String> plainTextTokenizerOptions() {
        return Map.of(
                OPTION_MAX_TOKEN_UTF8_BYTES,
                "64",
                OPTION_APOSTROPHE_POLICY,
                "delimiter",
                OPTION_HYPHEN_POLICY,
                "delimiter",
                OPTION_UNDERSCORE_POLICY,
                "delimiter");
    }

    @Override
    public String toString() {
        return "PipelineDescriptor[tokenizerComponentId=" + tokenizerComponentId
                + ",tokenFilterCount=" + tokenFilterComponentIds.size()
                + ",analyzerId=" + analyzerId + "]";
    }
}

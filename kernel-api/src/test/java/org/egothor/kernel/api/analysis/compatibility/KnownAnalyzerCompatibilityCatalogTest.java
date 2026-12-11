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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterKind;
import org.junit.jupiter.api.Test;

final class KnownAnalyzerCompatibilityCatalogTest {

    private static final String SHA_A = "sha256:" + "a".repeat(64);
    private static final String SHA_B = "sha256:" + "b".repeat(64);
    private static final String STOPLIST = "org/example/stoplists/en.txt";
    private static final String REDUCTION = "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS";
    private static final KnownAnalyzerCompatibilityCatalog CATALOG = KnownAnalyzerCompatibilityCatalog.EGOTHOR_V4;
    private static final EgothorV4AnalyzerCompatibilityChecker CHECKER =
            EgothorV4AnalyzerCompatibilityChecker.INSTANCE;

    @Test
    void analyzerIdRemainsDerivedFromDescriptorIdentity() {
        final AnalyzerProfileDescriptor first = lowercaseDiacritics();
        final AnalyzerProfileDescriptor second = new AnalyzerProfileDescriptor(
                "different-name",
                first.tokenizer(),
                first.filters(),
                first.unicodePolicy(),
                first.weightPolicy());
        final AnalyzerProfileDescriptor changed = lowercaseOnly();

        assertEquals(first.analyzerId(), second.analyzerId());
        assertNotEquals(first.analyzerId(), changed.analyzerId());
        assertEquals(AnalyzerId.BYTE_LENGTH, first.analyzerId().copyBytes().length);
    }

    @Test
    void analyzerIdIsSensitiveToCompleteOrderedPipelineDescriptor() {
        final AnalyzerProfileDescriptor baseline = lowercaseDiacriticsStemmer(4, SHA_A, "0.5");
        final AnalyzerProfileDescriptor samePipeline = new AnalyzerProfileDescriptor(
                "renamed",
                baseline.tokenizer(),
                baseline.filters(),
                baseline.unicodePolicy(),
                baseline.weightPolicy());
        final AnalyzerProfileDescriptor reordered = descriptor(List.of(
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                radixor(4, SHA_A, "0.5")));
        final AnalyzerProfileDescriptor removedFilter = lowercaseDiacritics();
        final AnalyzerProfileDescriptor addedFilter = lowercaseStoplistStemmer(4, SHA_A, "0.5");
        final AnalyzerProfileDescriptor changedOption = descriptorWithTokenizerOptions(
                Map.of("maxTokenBytes", "128"),
                baseline.filters());
        final AnalyzerProfileDescriptor changedVersion = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g2", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH),
                radixor(4, SHA_A, "0.5")));
        final AnalyzerProfileDescriptor changedFingerprint = lowercaseDiacriticsStemmer(4, SHA_B, "0.5");

        assertEquals(baseline.analyzerId(), samePipeline.analyzerId());
        assertNotEquals(baseline.analyzerId(), reordered.analyzerId());
        assertNotEquals(baseline.analyzerId(), removedFilter.analyzerId());
        assertNotEquals(baseline.analyzerId(), addedFilter.analyzerId());
        assertNotEquals(baseline.analyzerId(), changedOption.analyzerId());
        assertNotEquals(baseline.analyzerId(), changedVersion.analyzerId());
        assertNotEquals(baseline.analyzerId(), changedFingerprint.analyzerId());
    }

    @Test
    void descriptorVisibleDiacriticFilterIsCompatibilityVocabularyOnly() {
        final AnalyzerProfileDescriptor descriptor = lowercaseDiacritics();

        assertThrows(IllegalArgumentException.class, descriptor::validateForGammaG1);
    }

    @Test
    void knownLowercaseDiacriticDescriptorRecommendsMatchingQueryPipeline() {
        final AnalyzerProfileDescriptor index = lowercaseDiacritics();
        final List<AnalyzerQueryPipelineRecommendation> recommendations =
                CATALOG.recommendations(index, AnalyzerQueryCapability.EXACT_TERM);

        assertEquals(1, recommendations.size());
        assertEquals(index.analyzerId(), recommendations.get(0).queryAnalyzer().analyzerId());
        assertAccepted(index, recommendations.get(0).queryAnalyzer(), AnalyzerQueryCapability.EXACT_TERM);
    }

    @Test
    void getAllStemmerWithOriginalRetainedRecommendsOriginalOnlyQueryPipeline() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(4, SHA_A, "0.5");
        final AnalyzerProfileDescriptor originalOnly = lowercaseDiacritics();

        final AnalyzerQueryCompatibilityDecision decision =
                CHECKER.check(index, originalOnly, AnalyzerQueryCapability.EXACT_TERM);
        final List<AnalyzerQueryPipelineRecommendation> recommendations =
                CATALOG.recommendations(index, AnalyzerQueryCapability.EXACT_TERM);

        assertTrue(decision.accepted());
        assertEquals(index.analyzerId(), decision.termHashAnalyzerId());
        assertRecommendation(recommendations, originalOnly);
        assertRecommendation(recommendations, index);
        assertEveryRecommendationAccepted(index, recommendations, AnalyzerQueryCapability.EXACT_TERM);
    }

    @Test
    void getOnlyStemmerWithoutOriginalRejectsOriginalOnlyAndRecommendsStemmerPipeline() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(1, SHA_A, "0");
        final AnalyzerProfileDescriptor originalOnly = lowercaseDiacritics();

        final AnalyzerQueryCompatibilityDecision rejected =
                CHECKER.check(index, originalOnly, AnalyzerQueryCapability.EXACT_TERM);
        final List<AnalyzerQueryPipelineRecommendation> recommendations =
                CATALOG.recommendations(index, AnalyzerQueryCapability.EXACT_TERM);

        assertFalse(rejected.accepted());
        assertEquals(AnalyzerCompatibilityReason.STEMMER_REQUIRED, rejected.reason());
        assertEquals(1, recommendations.size());
        assertRecommendation(recommendations, index);
        assertEveryRecommendationAccepted(index, recommendations, AnalyzerQueryCapability.EXACT_TERM);
    }

    @Test
    void differentStemmerFingerprintRejectsStemDependentCompatibility() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(1, SHA_A, "0");
        final AnalyzerProfileDescriptor query = lowercaseDiacriticsStemmer(1, SHA_B, "0");

        final AnalyzerQueryCompatibilityDecision rejected =
                CHECKER.check(index, query, AnalyzerQueryCapability.EXACT_TERM);

        assertFalse(rejected.accepted());
        assertEquals(AnalyzerCompatibilityReason.STEMMER_MODEL_OR_POLICY_MISMATCH, rejected.reason());
    }

    @Test
    void prefixRecommendationsRequireRetainedOriginalCanonicalTerms() {
        final AnalyzerProfileDescriptor retained = lowercaseDiacriticsStemmer(2, SHA_A, "0.5");
        final AnalyzerProfileDescriptor getOnly = lowercaseDiacriticsStemmer(1, SHA_A, "0");
        final AnalyzerProfileDescriptor originalOnly = lowercaseDiacritics();

        assertTrue(CHECKER.check(retained, originalOnly, AnalyzerQueryCapability.PREFIX_TERM).accepted());
        assertFalse(CHECKER.check(getOnly, originalOnly, AnalyzerQueryCapability.PREFIX_TERM).accepted());
        assertRecommendation(CATALOG.recommendations(retained, AnalyzerQueryCapability.PREFIX_TERM), originalOnly);
        assertEquals(1, CATALOG.recommendations(getOnly, AnalyzerQueryCapability.PREFIX_TERM).size());
    }

    @Test
    void phraseProximityCompatibilityAccountsForPositionSemanticsWhereRepresentable() {
        final AnalyzerProfileDescriptor index = lowercaseStoplistStemmer(2, SHA_A, "0.5");
        final AnalyzerProfileDescriptor query = lowercaseStoplist();
        final AnalyzerProfileDescriptor withoutStoplist = lowercaseDiacritics();

        assertTrue(CHECKER.check(index, query, AnalyzerQueryCapability.PHRASE_PROXIMITY).accepted());
        assertFalse(CHECKER.check(index, withoutStoplist, AnalyzerQueryCapability.PHRASE_PROXIMITY).accepted());
    }

    @Test
    void opaqueCustomAnalyzerFallsBackToExactIdentityOnly() {
        final AnalyzerProfileDescriptor external = externalDescriptor("custom-a");
        final AnalyzerProfileDescriptor externalSameNameDifferentSemantics = externalDescriptor("custom-b");

        assertTrue(CHECKER.check(external, external, AnalyzerQueryCapability.EXACT_TERM).accepted());
        assertFalse(CHECKER.check(
                external,
                externalSameNameDifferentSemantics,
                AnalyzerQueryCapability.EXACT_TERM).accepted());
        assertEquals(1, CATALOG.recommendations(external, AnalyzerQueryCapability.EXACT_TERM).size());
    }

    @Test
    void equalDiagnosticNamesDoNotEstablishCompatibility() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(1, SHA_A, "0");
        final AnalyzerProfileDescriptor query = new AnalyzerProfileDescriptor(
                index.name(),
                lowercaseDiacritics().tokenizer(),
                lowercaseDiacritics().filters(),
                lowercaseDiacritics().unicodePolicy(),
                lowercaseDiacritics().weightPolicy());

        final AnalyzerQueryCompatibilityDecision rejected =
                CHECKER.check(index, query, AnalyzerQueryCapability.EXACT_TERM);

        assertEquals(index.name(), query.name());
        assertFalse(rejected.accepted());
        assertEquals(AnalyzerCompatibilityReason.STEMMER_REQUIRED, rejected.reason());
    }

    @Test
    void reorderedCanonicalizationStagesRejectNonExactCatalogCompatibility() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(4, SHA_A, "0.5");
        final AnalyzerProfileDescriptor reorderedQuery = descriptor(List.of(
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH)));

        final AnalyzerQueryCompatibilityDecision rejected =
                CHECKER.check(index, reorderedQuery, AnalyzerQueryCapability.EXACT_TERM);

        assertFalse(rejected.accepted());
        assertEquals(AnalyzerCompatibilityReason.OPAQUE_OR_UNKNOWN_DESCRIPTOR, rejected.reason());
    }

    @Test
    void extraCanonicalizationOptionsRejectNonExactCatalogCompatibility() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(4, SHA_A, "0.5");
        final AnalyzerProfileDescriptor extraDiacriticOption = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                removeDiacriticsWithExtraOption()));
        final AnalyzerProfileDescriptor extraStoplistOption = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                stoplistWithExtraOption()));

        assertEquals(
                AnalyzerCompatibilityReason.OPAQUE_OR_UNKNOWN_DESCRIPTOR,
                CHECKER.check(index, extraDiacriticOption, AnalyzerQueryCapability.EXACT_TERM).reason());
        assertEquals(
                AnalyzerCompatibilityReason.OPAQUE_OR_UNKNOWN_DESCRIPTOR,
                CHECKER.check(lowercaseStoplistStemmer(4, SHA_A, "0.5"),
                        extraStoplistOption,
                        AnalyzerQueryCapability.PHRASE_PROXIMITY).reason());
    }

    @Test
    void completeBasePipelineMismatchesRejectCatalogCompatibility() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(4, SHA_A, "0.5");
        final AnalyzerProfileDescriptor tokenizerOptionMismatch = descriptorWithTokenizerOptions(
                Map.of("maxTokenBytes", "128"),
                lowercaseDiacritics().filters());
        final AnalyzerProfileDescriptor lowercaseVersionMismatch = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g2", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH)));
        final AnalyzerProfileDescriptor lowercaseFingerprintMismatch = descriptor(List.of(
                lowercaseWithFingerprint("lowercase-variant"),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH)));
        final AnalyzerProfileDescriptor diacriticVersionMismatch = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g2", AnalyzerLanguage.ENGLISH)));
        final AnalyzerProfileDescriptor diacriticFingerprintMismatch = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                removeDiacriticsWithFingerprint("diacritic-variant")));

        assertCanonicalizationMismatch(index, tokenizerOptionMismatch);
        assertCanonicalizationMismatch(index, lowercaseVersionMismatch);
        assertCanonicalizationMismatch(index, lowercaseFingerprintMismatch);
        assertCanonicalizationMismatch(index, diacriticVersionMismatch);
        assertCanonicalizationMismatch(index, diacriticFingerprintMismatch);
    }

    @Test
    void incompleteOrChangedRadixorPolicyRejectsStemDependentCatalogCompatibility() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(1, SHA_A, "0");
        final Map<String, String> missingOriginalShare = radixorOptions(1, "0");
        missingOriginalShare.remove(TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION);
        final Map<String, String> changedFallbackPolicy = radixorOptions(1, "0");
        changedFallbackPolicy.put(TokenFilterDescriptor.RADIXOR_FALLBACK_POLICY_OPTION, "emit_nothing_on_no_stem");
        final Map<String, String> changedStemShare = radixorOptions(1, "0");
        changedStemShare.put(TokenFilterDescriptor.RADIXOR_STEM_SHARE_OPTION, "0.25");
        final AnalyzerProfileDescriptor incompleteQuery = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH),
                radixorWithOptions(SHA_A, missingOriginalShare)));
        final AnalyzerProfileDescriptor changedPolicyQuery = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH),
                radixorWithOptions(SHA_A, changedFallbackPolicy)));
        final AnalyzerProfileDescriptor changedShareQuery = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH),
                radixorWithOptions(SHA_A, changedStemShare)));

        assertEquals(
                AnalyzerCompatibilityReason.OPAQUE_OR_UNKNOWN_DESCRIPTOR,
                CHECKER.check(index, incompleteQuery, AnalyzerQueryCapability.EXACT_TERM).reason());
        assertEquals(
                AnalyzerCompatibilityReason.OPAQUE_OR_UNKNOWN_DESCRIPTOR,
                CHECKER.check(index, changedPolicyQuery, AnalyzerQueryCapability.EXACT_TERM).reason());
        assertEquals(
                AnalyzerCompatibilityReason.OPAQUE_OR_UNKNOWN_DESCRIPTOR,
                CHECKER.check(index, changedShareQuery, AnalyzerQueryCapability.EXACT_TERM).reason());
    }

    @Test
    void unsupportedRadixorVersionsAndShareValuesRejectRichRecommendations() {
        assertUnsupportedTargetRecommendation(TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION, "9.9.9");
        assertUnsupportedTargetRecommendation(TokenFilterDescriptor.RADIXOR_ADAPTER_VERSION_OPTION, "2");
        assertUnsupportedTargetRecommendation(TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION, "unknown-model-kind");
        assertUnsupportedTargetRecommendation(TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION, "abc");
        assertUnsupportedTargetRecommendation(TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION, "0.25");
        assertUnsupportedTargetRecommendation(TokenFilterDescriptor.RADIXOR_STEM_SHARE_OPTION, "0.25");
        assertUnsupportedTargetRecommendation(TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION, "UNKNOWN_REDUCTION");
    }

    @Test
    void mappingNotPresentInCatalogRejectsEvenWhenAnalyzerNamesMatch() {
        final AnalyzerProfileDescriptor index = lowercaseDiacritics();
        final AnalyzerProfileDescriptor query = new AnalyzerProfileDescriptor(
                index.name(),
                lowercaseOnly().tokenizer(),
                lowercaseOnly().filters(),
                lowercaseOnly().unicodePolicy(),
                lowercaseOnly().weightPolicy());

        final AnalyzerQueryCompatibilityDecision rejected =
                CHECKER.check(index, query, AnalyzerQueryCapability.EXACT_TERM);

        assertFalse(rejected.accepted());
        assertEquals(AnalyzerCompatibilityReason.CANONICALIZATION_MISMATCH, rejected.reason());
    }

    @Test
    void checkerAcceptsEveryApprovedMappingExposedByCatalog() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(4, SHA_A, "0.5");
        final List<AnalyzerCompatibilityMapping> mappings =
                CATALOG.approvedMappings(index, AnalyzerQueryCapability.BOOLEAN_TERM);

        assertTrue(mappings.size() > 1);
        for (final AnalyzerCompatibilityMapping mapping : mappings) {
            assertAccepted(mapping.targetIndexAnalyzer(), mapping.queryAnalyzer(), mapping.capability());
        }
    }

    @Test
    void checkerDoesNotCollapseCatalogApprovedMappingToExactIdentityOnly() {
        final AnalyzerProfileDescriptor index = lowercaseDiacriticsStemmer(4, SHA_A, "0.5");
        final AnalyzerProfileDescriptor query = lowercaseDiacritics();

        final AnalyzerQueryCompatibilityDecision decision =
                CHECKER.check(index, query, AnalyzerQueryCapability.EXACT_TERM);

        assertTrue(decision.accepted());
        assertNotEquals(index.analyzerId(), query.analyzerId());
        assertEquals(AnalyzerCompatibilityReason.CATALOG_APPROVED_MAPPING, decision.reason());
    }

    private static void assertEveryRecommendationAccepted(
            final AnalyzerProfileDescriptor index,
            final List<AnalyzerQueryPipelineRecommendation> recommendations,
            final AnalyzerQueryCapability capability) {
        for (final AnalyzerQueryPipelineRecommendation recommendation : recommendations) {
            assertAccepted(index, recommendation.queryAnalyzer(), capability);
        }
    }

    private static void assertAccepted(
            final AnalyzerProfileDescriptor index,
            final AnalyzerProfileDescriptor query,
            final AnalyzerQueryCapability capability) {
        final AnalyzerQueryCompatibilityDecision decision = CHECKER.check(index, query, capability);
        assertTrue(decision.accepted());
        assertEquals(index.analyzerId(), decision.termHashAnalyzerId());
    }

    private static void assertRecommendation(
            final List<AnalyzerQueryPipelineRecommendation> recommendations,
            final AnalyzerProfileDescriptor expected) {
        boolean found = false;
        for (final AnalyzerQueryPipelineRecommendation recommendation : recommendations) {
            if (recommendation.queryAnalyzer().analyzerId().equals(expected.analyzerId())) {
                found = true;
            }
        }
        assertTrue(found);
    }

    private static void assertCanonicalizationMismatch(
            final AnalyzerProfileDescriptor index,
            final AnalyzerProfileDescriptor query) {
        final AnalyzerQueryCompatibilityDecision rejected =
                CHECKER.check(index, query, AnalyzerQueryCapability.EXACT_TERM);
        assertFalse(rejected.accepted());
        assertEquals(AnalyzerCompatibilityReason.CANONICALIZATION_MISMATCH, rejected.reason());
    }

    private static void assertUnsupportedTargetRecommendation(final String option, final String value) {
        final Map<String, String> options = radixorOptions(4, "0.5");
        options.put(option, value);
        final AnalyzerProfileDescriptor target = descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH),
                radixorWithOptions(SHA_A, options)));

        final List<AnalyzerQueryPipelineRecommendation> recommendations =
                CATALOG.recommendations(target, AnalyzerQueryCapability.EXACT_TERM);

        assertEquals(1, recommendations.size());
        assertRecommendation(recommendations, target);
    }

    private static AnalyzerProfileDescriptor lowercaseOnly() {
        return descriptor(List.of(TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH)));
    }

    private static AnalyzerProfileDescriptor lowercaseDiacritics() {
        return descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH)));
    }

    private static AnalyzerProfileDescriptor lowercaseStoplist() {
        return descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.stoplist("g1", AnalyzerLanguage.ENGLISH, SHA_A, STOPLIST)));
    }

    private static AnalyzerProfileDescriptor lowercaseStoplistStemmer(
            final int maxAlternatives,
            final String fingerprint,
            final String originalShare) {
        return descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.stoplist("g1", AnalyzerLanguage.ENGLISH, SHA_A, STOPLIST),
                radixor(maxAlternatives, fingerprint, originalShare)));
    }

    private static AnalyzerProfileDescriptor lowercaseDiacriticsStemmer(
            final int maxAlternatives,
            final String fingerprint,
            final String originalShare) {
        return descriptor(List.of(
                TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                TokenFilterDescriptor.removeDiacritics("g1", AnalyzerLanguage.ENGLISH),
                radixor(maxAlternatives, fingerprint, originalShare)));
    }

    private static AnalyzerProfileDescriptor descriptor(final List<TokenFilterDescriptor> filters) {
        return descriptorWithTokenizerOptions(Map.of(), filters);
    }

    private static AnalyzerProfileDescriptor descriptorWithTokenizerOptions(
            final Map<String, String> tokenizerOptions,
            final List<TokenFilterDescriptor> filters) {
        return new AnalyzerProfileDescriptor(
                "known",
                FormatTokenizerDescriptor.plainText("g1", tokenizerOptions),
                filters,
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static TokenFilterDescriptor radixor(
            final int maxAlternatives,
            final String fingerprint,
            final String originalShare) {
        return radixorWithOptions(fingerprint, radixorOptions(maxAlternatives, originalShare));
    }

    private static TokenFilterDescriptor radixorWithOptions(
            final String fingerprint,
            final Map<String, String> options) {
        return TokenFilterDescriptor.radixorStem(
                "g1",
                AnalyzerLanguage.ENGLISH,
                fingerprint,
                options);
    }

    private static Map<String, String> radixorOptions(
            final int maxAlternatives,
            final String originalShare) {
        final LinkedHashMap<String, String> options = new LinkedHashMap<>();
        options.put(TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION, "2.2.2");
        options.put(TokenFilterDescriptor.RADIXOR_ADAPTER_VERSION_OPTION, "1");
        options.put(
                TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION,
                TokenFilterDescriptor.RADIXOR_MODEL_KIND_BUNDLED_LANGUAGE);
        options.put(TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION, "US_UK");
        options.put(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION, "radixor/us_uk.gz");
        options.put(
                TokenFilterDescriptor.RADIXOR_FALLBACK_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_FALLBACK_ORIGINAL_ON_NO_STEM);
        options.put(TokenFilterDescriptor.RADIXOR_MAX_ALTERNATIVES_OPTION, Integer.toString(maxAlternatives));
        options.put(
                TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_SELECTION_TOP_N_BY_RADIXOR_ORDER);
        options.put(
                TokenFilterDescriptor.RADIXOR_COUNT_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_COUNT_PROPORTIONAL_POSITIVE);
        options.put(TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION, originalShare);
        options.put(TokenFilterDescriptor.RADIXOR_STEM_SHARE_OPTION, "0.5");
        options.put(
                TokenFilterDescriptor.RADIXOR_DUPLICATE_MERGE_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_DUPLICATE_MERGE_CANONICAL_BYTES);
        options.put(
                TokenFilterDescriptor.RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_ORIGINAL_EQUALS_STEM_MERGE);
        options.put(
                TokenFilterDescriptor.RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_FAIL_CLOSED);
        options.put(
                TokenFilterDescriptor.RADIXOR_INVALID_COUNT_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_FAIL_CLOSED);
        options.put(
                TokenFilterDescriptor.RADIXOR_MODEL_LOADING_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_MODEL_LOADING_COMPILE_TIME);
        options.put(
                TokenFilterDescriptor.RADIXOR_CASE_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_CASE_GDBS_ASCII_AFTER_LOWERCASE);
        options.put(
                TokenFilterDescriptor.RADIXOR_DIACRITIC_POLICY_OPTION,
                TokenFilterDescriptor.RADIXOR_DIACRITIC_AS_IS_ONLY);
        options.put(TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION, REDUCTION);
        return options;
    }

    private static TokenFilterDescriptor removeDiacriticsWithExtraOption() {
        return new TokenFilterDescriptor(
                TokenFilterKind.REMOVE_DIACRITICS,
                "",
                "g1",
                AnalyzerLanguage.ENGLISH,
                "",
                Map.of(
                        TokenFilterDescriptor.DIACRITIC_REMOVAL_ALGORITHM_OPTION,
                        TokenFilterDescriptor.DIACRITIC_REMOVAL_CANONICAL_MARKS,
                        "unexpected",
                        "true"));
    }

    private static TokenFilterDescriptor stoplistWithExtraOption() {
        return new TokenFilterDescriptor(
                TokenFilterKind.STOPLIST,
                "",
                "g1",
                AnalyzerLanguage.ENGLISH,
                SHA_A,
                Map.of(
                        TokenFilterDescriptor.STOPLIST_RESOURCE_OPTION,
                        STOPLIST,
                        "unexpected",
                        "true"));
    }

    private static TokenFilterDescriptor lowercaseWithFingerprint(final String fingerprint) {
        return new TokenFilterDescriptor(
                TokenFilterKind.LOWERCASE,
                "",
                "g1",
                AnalyzerLanguage.ENGLISH,
                fingerprint,
                Map.of());
    }

    private static TokenFilterDescriptor removeDiacriticsWithFingerprint(final String fingerprint) {
        return new TokenFilterDescriptor(
                TokenFilterKind.REMOVE_DIACRITICS,
                "",
                "g1",
                AnalyzerLanguage.ENGLISH,
                fingerprint,
                Map.of(
                        TokenFilterDescriptor.DIACRITIC_REMOVAL_ALGORITHM_OPTION,
                        TokenFilterDescriptor.DIACRITIC_REMOVAL_CANONICAL_MARKS));
    }

    private static AnalyzerProfileDescriptor externalDescriptor(final String fingerprint) {
        return new AnalyzerProfileDescriptor(
                "opaque",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.external(
                        "custom",
                        "g1",
                        AnalyzerLanguage.ENGLISH,
                        fingerprint,
                        Map.of("mode", fingerprint))),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }
}

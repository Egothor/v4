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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.analysis.internal.RadixorModelLoader;
import org.egothor.kernel.analysis.internal.StoplistResource;
import org.egothor.kernel.analysis.internal.StoplistResourceLoader;
import org.egothor.kernel.api.analysis.AnalyzedTermKind;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterKind;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.stemmer.CaseProcessingMode;
import org.egothor.stemmer.DiacriticProcessingMode;
import org.egothor.stemmer.FrequencyTrie;
import org.egothor.stemmer.PatchCommandEncoder;
import org.egothor.stemmer.ReductionMode;
import org.egothor.stemmer.ReductionSettings;
import org.egothor.stemmer.StemmerPatchTrieLoader;
import org.egothor.stemmer.WordTraversalDirection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class CompiledAnalyzerPlanTest {

    private static final String BASIC_STOPLIST = "org/egothor/kernel/analysis/stoplist/basic.txt";
    private static final String BASIC_DEDUPLICATED_STOPLIST =
            "org/egothor/kernel/analysis/stoplist/basic-deduplicated.txt";
    private static final String ALTERNATE_STOPLIST = "org/egothor/kernel/analysis/stoplist/alternate.txt";
    private static final String RADIXOR_STEM_STOPLIST =
            "org/egothor/kernel/analysis/stoplist/radixor-stems.txt";

    @Test
    void tokenizesUnicodeBoundariesAndLowercasesDeterministically() {
        final AnalyzerProfileDescriptor descriptor = descriptor(options("64", true, true, true));
        final List<TokenRecord> tokens = analyze(descriptor, "Hello, Světe ١٢ cafe\u0301");

        assertEquals(4, tokens.size());
        assertEquals("hello", tokens.get(0).term());
        assertEquals("světe", tokens.get(1).term());
        assertEquals("١٢", tokens.get(2).term());
        assertEquals("cafe\u0301", tokens.get(3).term());
    }

    @Test
    void appliesApostropheHyphenAndUnderscorePolicies() {
        final AnalyzerProfileDescriptor retainedDescriptor = descriptor(options("64", true, true, true));
        final List<TokenRecord> retained = analyze(retainedDescriptor, "can't don\u2019t rock-n-roll pre\u2013release a_b end-");

        assertEquals(List.of("can't", "don\u2019t", "rock-n-roll", "pre\u2013release", "a_b", "end"), terms(retained));

        final AnalyzerProfileDescriptor delimiterDescriptor = descriptor(options("64", false, false, false));
        final List<TokenRecord> delimited = analyze(delimiterDescriptor, "can't don\u2019t rock-n-roll pre\u2013release a_b end-");

        assertEquals(
                List.of("can", "t", "don", "t", "rock", "n", "roll", "pre", "release", "a", "b", "end"),
                terms(delimited));
    }

    @Test
    void enforcesTokenLengthLimit() {
        final AnalyzerProfileDescriptor descriptor = descriptor(options("3", true, true, true));
        final CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(descriptor);
        final AnalyzerWorkspace workspace = plan.newWorkspace();
        final CapturingSink sink = new CapturingSink();
        final byte[] bytes = "abcd".getBytes(StandardCharsets.UTF_8);

        assertThrows(IllegalArgumentException.class, () -> plan.analyzeToSink(
                7,
                bytes,
                0,
                bytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                workspace,
                sink));
    }

    @Test
    void emitsMonotonicPositionsAndDeterministicMetadata() {
        final AnalyzerProfileDescriptor descriptor = descriptor(options("64", true, true, true));
        final List<TokenRecord> tokens = analyze(descriptor, "A B");

        assertEquals(2, tokens.size());
        assertEquals(0, tokens.get(0).position());
        assertEquals(1, tokens.get(1).position());
        assertEquals(0, tokens.get(0).sourceTokenOrdinal());
        assertEquals(1, tokens.get(1).sourceTokenOrdinal());
        assertEquals(1, tokens.get(0).positionLength());
        assertEquals(AnalyzedTermKind.ORIGINAL, tokens.get(0).termKind());
        assertEquals(TokenZoneKind.FIELD_VALUE, tokens.get(0).zoneKind());
        assertEquals(0, tokens.get(0).alternativeIndex());
        assertEquals(1, tokens.get(0).alternativeCount());
        assertEquals(7, tokens.get(0).fieldId());
        assertEquals(descriptor.analyzerId(), tokens.get(0).analyzerId());
    }

    @Test
    @SuppressWarnings("deprecation")
    void failsAtCompilationForIncompleteRadixorDescriptorAndMissingOptions() {
        final AnalyzerProfileDescriptor radixorDescriptor = new AnalyzerProfileDescriptor(
                "stop",
                FormatTokenizerDescriptor.plainText("1", options("64", true, true, true)),
                List.of(TokenFilterDescriptor.radixorStem(
                        "1",
                        AnalyzerLanguage.ENGLISH,
                        "sha256:0000000000000000000000000000000000000000000000000000000000000000")),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(radixorDescriptor));

        final AnalyzerProfileDescriptor missingOptionsDescriptor = new AnalyzerProfileDescriptor(
                "missing-options",
                FormatTokenizerDescriptor.plainText("1", Map.of()),
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(missingOptionsDescriptor));
    }

    @Test
    void compilesRadixorModelWithExplicitJpmsDependencyAndDescriptorIdentity() {
        final TokenFilterDescriptor radixor = radixorBundled(4);
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixor));

        assertEquals(
                RadixorModelLoader.RADIXOR_DEPENDENCY_VERSION,
                radixor.options().get(TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION));
        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(descriptor));
    }

    @Test
    void compilesPreloadedRadixorModelWithDescriptorIdentityNotObjectIdentity() {
        final RadixorModelHandle firstHandle = testPreloadedHandle();
        final RadixorModelHandle secondHandle = testPreloadedHandle();
        final RadixorModelRegistry firstRegistry = RadixorModelRegistry.create(0);
        final RadixorModelRegistry secondRegistry = RadixorModelRegistry.create(0);
        final TokenFilterDescriptor radixor = firstHandle.toTokenFilterDescriptor("1", 4);
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixor));

        firstRegistry.registerPreloadedModel(firstHandle);
        secondRegistry.registerPreloadedModel(secondHandle);

        final List<TokenRecord> first = analyze(descriptor, firstRegistry, "running");
        final List<TokenRecord> second = analyze(descriptor, secondRegistry, "running");

        assertEquals(1, firstRegistry.preloadedModelCount());
        assertEquals(RadixorModelLoader.fingerprintTrie(firstHandle.trie()), firstHandle.modelFingerprint());
        assertEquals(firstHandle.modelFingerprint(), secondHandle.modelFingerprint());
        assertEquals(descriptor.analyzerId(), CompiledAnalyzerPlan.compile(descriptor, firstRegistry).analyzerId());
        assertEquals(descriptor.analyzerId(), CompiledAnalyzerPlan.compile(descriptor, secondRegistry).analyzerId());
        assertEquals(List.of("running", "run"), terms(first));
        assertEquals(terms(first), terms(second));
    }

    @Test
    void preloadedRadixorDescriptorRequiresMatchingRegisteredHandle() {
        final RadixorModelHandle handle = testPreloadedHandle();
        final TokenFilterDescriptor radixor = handle.toTokenFilterDescriptor("1", 4);
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixor));
        final RadixorModelRegistry wrongRegistry = RadixorModelRegistry.create(0);
        wrongRegistry.registerPreloadedModel(testPreloadedHandle("walking", "walk"));

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(descriptor));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(descriptor, wrongRegistry));
    }

    @Test
    void preloadedRadixorDeclaredFingerprintControlsIdentityNotRegisteredObject() {
        final RadixorModelHandle handle = testPreloadedHandle();
        final RadixorModelRegistry registry = RadixorModelRegistry.create(0);
        final TokenFilterDescriptor matchingRadixor = handle.toTokenFilterDescriptor("1", 4);
        final TokenFilterDescriptor mismatchedRadixor = preloadedRadixorDescriptor(
                "sha256:2222222222222222222222222222222222222222222222222222222222222222");
        final AnalyzerProfileDescriptor matchingDescriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        matchingRadixor));
        final AnalyzerProfileDescriptor mismatchedDescriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        mismatchedRadixor));
        registry.registerPreloadedModel(handle);

        assertNotEquals(matchingDescriptor.analyzerId(), mismatchedDescriptor.analyzerId());
        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(matchingDescriptor, registry));
        assertThrows(
                IllegalArgumentException.class,
                () -> CompiledAnalyzerPlan.compile(mismatchedDescriptor, registry));
    }

    @Test
    void differentPreloadedTrieFingerprintsProduceDifferentAnalyzerIdentity() {
        final RadixorModelHandle runningHandle = testPreloadedHandle("running", "run");
        final RadixorModelHandle walkingHandle = testPreloadedHandle("walking", "walk");
        final AnalyzerProfileDescriptor runningDescriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        runningHandle.toTokenFilterDescriptor("1", 4)));
        final AnalyzerProfileDescriptor walkingDescriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        walkingHandle.toTokenFilterDescriptor("1", 4)));

        assertNotEquals(runningHandle.modelFingerprint(), walkingHandle.modelFingerprint());
        assertNotEquals(runningDescriptor.analyzerId(), walkingDescriptor.analyzerId());
    }

    @Test
    void preloadedRadixorFingerprintAssertionMustMatchTrie() {
        final FrequencyTrie<String> trie = testPreloadedTrie("running", "run");
        final String fingerprint = RadixorModelLoader.fingerprintTrie(trie);

        assertDoesNotThrow(() -> RadixorModelHandle.preloadTrieWithFingerprintAssertion(
                AnalyzerLanguage.ENGLISH,
                "test-preloaded-running",
                "test-fixtures/radixor/running",
                fingerprint,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS",
                trie));
        assertThrows(IllegalArgumentException.class, () -> RadixorModelHandle.preloadTrieWithFingerprintAssertion(
                AnalyzerLanguage.ENGLISH,
                "test-preloaded-running",
                "test-fixtures/radixor/running",
                "sha256:2222222222222222222222222222222222222222222222222222222222222222",
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS",
                trie));
    }

    @Test
    void preloadedRadixorHandleRejectsLocalResourcePathSyntax() {
        final FrequencyTrie<String> trie = testPreloadedTrie("running", "run");

        for (String invalidResource : invalidRadixorResourceNames()) {
            assertThrows(IllegalArgumentException.class, () -> RadixorModelHandle.preloadTrie(
                    AnalyzerLanguage.ENGLISH,
                    "test-preloaded-running",
                    invalidResource,
                    "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS",
                    trie));
        }
    }

    @Test
    void bundledRadixorRegistryReusesResolvedModelWithinBoundedOwnerScope() {
        final RadixorModelRegistry registry = RadixorModelRegistry.create(1);
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixorBundled(1)));

        assertEquals(0, registry.bundledModelCount());
        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(descriptor, registry));
        assertEquals(1, registry.bundledModelCount());
        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(descriptor, registry));
        assertEquals(1, registry.bundledModelCount());
    }

    @Test
    void publicRadixorBundledFactorySuppliesCompleteG2dOptionSet() {
        final TokenFilterDescriptor radixor = radixorBundled(1);

        assertEquals(19, radixor.options().size());
        assertEquals(
                TokenFilterDescriptor.RADIXOR_SELECTION_TOP_N_BY_RADIXOR_ORDER,
                radixor.options().get(TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION));
        assertEquals(
                TokenFilterDescriptor.RADIXOR_CASE_GDBS_ASCII_AFTER_LOWERCASE,
                radixor.options().get(TokenFilterDescriptor.RADIXOR_CASE_POLICY_OPTION));
    }

    @Test
    void publicRadixorPreloadedFactorySuppliesCompleteE2bOptionSet() {
        final RadixorModelHandle handle = testPreloadedHandle();
        final TokenFilterDescriptor radixor = handle.toTokenFilterDescriptor("1", 4);

        assertEquals(19, radixor.options().size());
        assertEquals(
                TokenFilterDescriptor.RADIXOR_MODEL_KIND_PRELOADED_HANDLE,
                radixor.options().get(TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION));
        assertEquals(handle.modelFingerprint(), radixor.fingerprint());
    }

    @Test
    void radixorCompilationFailsClosedForDescriptorAndResourceMismatches() {
        final TokenFilterDescriptor radixor = radixorBundled(4);
        final AnalyzerProfileDescriptor fingerprintMismatch = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.radixorStem(
                                "1",
                                radixor.language(),
                                "sha256:0000000000000000000000000000000000000000000000000000000000000000",
                                radixor.options())));
        final AnalyzerProfileDescriptor unsupportedLanguage = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.radixorStem(
                                "1",
                                AnalyzerLanguage.CZECH,
                                radixor.fingerprint(),
                                bundledRadixorOptions(4))));
        final AnalyzerProfileDescriptor unsupportedMetadataPolicy = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.radixorStem(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                radixor.fingerprint(),
                                radixorOptions(4, Map.of(
                                        TokenFilterDescriptor.RADIXOR_DIACRITIC_POLICY_OPTION,
                                        "remove")))));
        final AnalyzerProfileDescriptor unsupportedCasePolicy = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.radixorStem(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                radixor.fingerprint(),
                                radixorOptions(4, Map.of(
                                        TokenFilterDescriptor.RADIXOR_CASE_POLICY_OPTION,
                                        "gdbs_lowercase_locale_root")))));
        final AnalyzerProfileDescriptor invalidMaxAlternatives = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.radixorStem(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                radixor.fingerprint(),
                                radixorOptions(0, Map.of()))));
        final AnalyzerProfileDescriptor unsupportedSelectionPolicy = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.radixorStem(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                radixor.fingerprint(),
                                radixorOptions(4, Map.of(
                                        TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION,
                                        "SINGLE_PREFERRED")))));
        final AnalyzerProfileDescriptor missingLowercase = descriptor(
                options("64", true, true, true),
                List.of(radixor));

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(fingerprintMismatch));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedLanguage));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedMetadataPolicy));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedCasePolicy));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(invalidMaxAlternatives));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedSelectionPolicy));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(missingLowercase));
    }

    @Test
    void unsafeRadixorBinaryFileResourceDescriptorsFailClosed(@TempDir final Path tempDir) throws IOException {
        final Path modelPath = tempDir.resolve("tiny.radixor");
        saveTinyRadixorModel(modelPath);
        final AnalyzerProfileDescriptor relativePathDescriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.radixorStem(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                RadixorModelLoader.fingerprintBinaryFile(modelPath),
                                radixorOptions(
                                        4,
                                        RadixorModelLoader.MODEL_KIND_BINARY_FILE,
                                        "tiny-test-model",
                                        "tiny.radixor",
                                        Map.of()))));
        final IllegalArgumentException missing = assertThrows(
                IllegalArgumentException.class,
                () -> RadixorModelLoader.fingerprintBinaryFile(tempDir.resolve("missing.radixor")));

        assertThrows(IllegalArgumentException.class, () -> TokenFilterDescriptor.radixorStem(
                "1",
                AnalyzerLanguage.ENGLISH,
                RadixorModelLoader.fingerprintBinaryFile(modelPath),
                radixorOptions(
                        4,
                        RadixorModelLoader.MODEL_KIND_BINARY_FILE,
                        "tiny-test-model",
                        modelPath.toString(),
                        Map.of())));
        assertThrows(IllegalArgumentException.class, () -> TokenFilterDescriptor.radixorStem(
                "1",
                AnalyzerLanguage.ENGLISH,
                RadixorModelLoader.fingerprintBinaryFile(modelPath),
                radixorOptions(
                        4,
                        RadixorModelLoader.MODEL_KIND_BINARY_FILE,
                        "tiny-test-model",
                        "../tiny.radixor",
                        Map.of())));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(relativePathDescriptor));
        assertFalse(missing.getMessage().contains(tempDir.toString()));
    }

    @Test
    void lowercaseStoplistRadixorPipelinePreservesPositionGapsAndSourceOrdinals() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST),
                        radixorBundled(2)));
        final List<TokenRecord> tokens = analyze(descriptor, "The Running Bank");

        assertFalse(tokens.isEmpty());
        assertEquals(1, tokens.get(0).position());
        assertEquals(1, tokens.get(0).sourceTokenOrdinal());
        for (TokenRecord token : tokens) {
            assertTrue(token.alternativeCount() >= 1);
            assertEquals(1, token.positionLength());
        }
    }

    @Test
    void compiledFullPipelinePreservesRadixorAlternativeMetadataAndWeights() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST),
                        danishRadixorBundled(4)));
        final List<TokenRecord> tokens = analyze(descriptor, "The abbeden abbed");

        assertEquals(List.of("abbeden", "abbed", "abbed"), terms(tokens));
        assertEquals(List.of(1, 1, 2), positions(tokens));
        assertEquals(List.of(1, 1, 2), sourceOrdinals(tokens));

        assertToken(tokens.get(0), AnalyzedTermKind.ORIGINAL, 1, 1, 0, 2, 0.5f);
        assertToken(tokens.get(1), AnalyzedTermKind.STEM, 1, 1, 1, 2, 0.5f);
        assertToken(tokens.get(2), AnalyzedTermKind.ORIGINAL, 2, 2, 0, 1, 1.0f);
    }

    @Test
    void analyzerIdentityChangesWhenRadixorOptionsChange() {
        final AnalyzerProfileDescriptor first = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixorBundled(2)));
        final AnalyzerProfileDescriptor second = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixorBundled(4)));

        assertNotEquals(first.analyzerId(), second.analyzerId());
    }

    @Test
    void rejectsRepeatedRadixorFiltersDuringCompilation() {
        final TokenFilterDescriptor radixor = danishRadixorBundled(2);
        final AnalyzerProfileDescriptor repeated = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixor,
                        radixor));

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(repeated));
    }

    @Test
    void filtersAfterRadixorProcessOriginalAndStemAlternatives() {
        final TokenFilterDescriptor radixor = danishRadixorBundled(2);
        final AnalyzerProfileDescriptor radixorThenStemStoplist = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixor,
                        stoplist(RADIXOR_STEM_STOPLIST)));
        final AnalyzerProfileDescriptor radixorThenLowercase = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixor,
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));
        final List<TokenRecord> stemFiltered = analyze(radixorThenStemStoplist, "abbeden");
        final List<TokenRecord> lowercaseAfterRadixor = analyze(radixorThenLowercase, "abbeden");

        assertEquals(List.of("abbeden"), terms(stemFiltered));
        assertEquals(0, stemFiltered.get(0).alternativeIndex());
        assertEquals(1, stemFiltered.get(0).alternativeCount());
        assertEquals(List.of("abbeden", "abbed"), terms(lowercaseAfterRadixor));
        assertEquals(List.of(0, 1), alternativeIndexes(lowercaseAfterRadixor));
    }

    @Test
    void terminalRadixorAndPreRadixorStoplistRemainAccepted() {
        final TokenFilterDescriptor radixor = radixorBundled(2);
        final AnalyzerProfileDescriptor accepted = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST),
                        radixor));

        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(accepted));
    }

    @Test
    void radixorFailsClosedForNonAsciiTokensUntilLocaleRootEquivalenceIsImplemented() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixorBundled(2)));

        assertThrows(IllegalArgumentException.class, () -> analyze(descriptor, "Světe"));
    }

    @Test
    void kernelApiDescriptorBoundaryRemainsRadixorTypeFree() {
        assertPublicMethodsRemainRadixorTypeFree(TokenFilterDescriptor.class);
        assertPublicMethodsRemainRadixorTypeFree(RadixorBundledModel.class);
        assertPublicMethodsRemainRadixorTypeFree(RadixorBundledModelRepository.class);
        assertPublicMethodsRemainRadixorTypeFree(RadixorModelRegistry.class);
        assertPublicMethodsRemainRadixorTypeFree(CompiledAnalyzerPlan.class);
    }

    private static void assertPublicMethodsRemainRadixorTypeFree(final Class<?> type) {
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers())) {
                assertFalse(method.getReturnType().getName().startsWith("org.egothor.stemmer"));
                for (Class<?> parameterType : method.getParameterTypes()) {
                    assertFalse(parameterType.getName().startsWith("org.egothor.stemmer"));
                }
            }
        }
    }

    @Test
    void rejectsUnsupportedRuntimeVersionsAndWeightPolicyDuringCompilation() {
        final AnalyzerProfileDescriptor unsupportedTokenizerVersion = new AnalyzerProfileDescriptor(
                "tokenizer-version",
                FormatTokenizerDescriptor.plainText("2", options("64", true, true, true)),
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        final AnalyzerProfileDescriptor unsupportedLowercaseVersion = new AnalyzerProfileDescriptor(
                "lowercase-version",
                FormatTokenizerDescriptor.plainText("1", options("64", true, true, true)),
                List.of(TokenFilterDescriptor.lowercase("2", AnalyzerLanguage.UNDEFINED)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        final AnalyzerProfileDescriptor unsupportedStoplistVersion = new AnalyzerProfileDescriptor(
                "stoplist-version",
                FormatTokenizerDescriptor.plainText("1", options("64", true, true, true)),
                List.of(stoplist(BASIC_STOPLIST, "2")),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        final AnalyzerProfileDescriptor unsupportedWeightPolicy = new AnalyzerProfileDescriptor(
                "weight-policy",
                FormatTokenizerDescriptor.plainText("1", options("64", true, true, true)),
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.ORIGINAL_AND_STEM_EQUAL_SPLIT);

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedTokenizerVersion));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedLowercaseVersion));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedStoplistVersion));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedWeightPolicy));
    }

    @Test
    void loadsStoplistCommentsEmptyLinesAndUtf8Entries() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST)));
        final List<TokenRecord> tokens = analyze(descriptor, "The Světe hash#word bank");

        assertEquals(List.of("hash", "word", "bank"), terms(tokens));
        assertEquals(List.of(2, 3, 4), positions(tokens));
    }

    @Test
    void publicStoplistFactorySuppliesRequiredResourceOption() {
        final String fingerprint = StoplistResourceLoader.fingerprintResource(BASIC_STOPLIST);
        final TokenFilterDescriptor filter = TokenFilterDescriptor.stoplist(
                "1",
                AnalyzerLanguage.ENGLISH,
                fingerprint,
                BASIC_STOPLIST);
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        filter));

        assertEquals(BASIC_STOPLIST, filter.options().get(CompiledAnalyzerPlan.OPTION_STOPLIST_RESOURCE));
        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(descriptor));
    }

    @Test
    void stoplistInlineHashAndDuplicateEntriesUseCanonicalContent() {
        final StoplistResource resource = StoplistResourceLoader.load(
                BASIC_STOPLIST,
                CompiledAnalyzerPlan.class);
        final byte[] inlineHash = "hash#word".getBytes(StandardCharsets.UTF_8);

        assertTrue(resource.table().contains(inlineHash, 0, inlineHash.length));
        assertEquals(
                StoplistResourceLoader.fingerprintResource(BASIC_DEDUPLICATED_STOPLIST),
                resource.fingerprint());
    }

    @Test
    void stoplistResourceLoadingUsesExplicitOwnerClass() {
        final StoplistResource resource = StoplistResourceLoader.load(BASIC_STOPLIST, CompiledAnalyzerPlan.class);

        assertEquals(StoplistResourceLoader.fingerprintResource(BASIC_STOPLIST), resource.fingerprint());
    }

    @Test
    void missingStoplistResourceFailsDuringCompilation() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(stoplistWithFingerprint(
                        "org/egothor/kernel/analysis/stoplist/missing.txt",
                        "sha256:0000000000000000000000000000000000000000000000000000000000000000")));

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(descriptor));
    }

    @Test
    void stoplistFingerprintMismatchFailsDuringCompilation() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(stoplistWithFingerprint(
                        BASIC_STOPLIST,
                        "sha256:0000000000000000000000000000000000000000000000000000000000000000")));

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(descriptor));
    }

    @Test
    void analyzerIdentityChangesWhenStoplistContentFingerprintChanges() {
        final AnalyzerProfileDescriptor first = descriptor(
                options("64", true, true, true),
                List.of(stoplist(BASIC_STOPLIST)));
        final AnalyzerProfileDescriptor second = descriptor(
                options("64", true, true, true),
                List.of(stoplist(ALTERNATE_STOPLIST)));

        assertNotEquals(first.analyzerId(), second.analyzerId());
    }

    @Test
    void stopwordRemovalPreservesPositionGapsAndMonotonicity() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST)));
        final List<TokenRecord> tokens = analyze(descriptor, "alpha the beta and gamma");

        assertEquals(List.of("alpha", "beta", "gamma"), terms(tokens));
        assertEquals(List.of(0, 2, 4), positions(tokens));
        assertEquals(List.of(0, 2, 4), sourceOrdinals(tokens));
    }

    @Test
    void analyzeToSinkReturnsConsumedSourcePositionsIncludingDroppedStopwords() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST)));
        final CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(descriptor);
        final AnalyzerWorkspace workspace = plan.newWorkspace();
        final CapturingSink sink = new CapturingSink();

        assertEquals(2, analyzeConsumedPositions(plan, workspace, sink, "alpha the"));
        assertEquals(List.of("alpha"), terms(sink.tokens));

        sink.tokens.clear();
        assertEquals(2, analyzeConsumedPositions(plan, workspace, sink, "the and"));
        assertTrue(sink.tokens.isEmpty());

        sink.tokens.clear();
        assertEquals(0, analyzeConsumedPositions(plan, workspace, sink, " , ; "));
        assertTrue(sink.tokens.isEmpty());
    }

    @Test
    void analyzeToSinkCountsSamePositionAlternativesAsOneConsumedSourcePosition() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST),
                        danishRadixorBundled(4)));
        final CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(descriptor);
        final AnalyzerWorkspace workspace = plan.newWorkspace();
        final CapturingSink sink = new CapturingSink();

        assertEquals(1, analyzeConsumedPositions(plan, workspace, sink, "ABBEDEN"));
        assertEquals(List.of("abbeden", "abbed"), terms(sink.tokens));
        assertEquals(List.of(0, 0), positions(sink.tokens));
    }

    @Test
    void stoplistOnlyPipelineWorksWithoutLowercaseCanonicalization() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(stoplist(BASIC_STOPLIST)));
        final List<TokenRecord> tokens = analyze(descriptor, "the The bank");

        assertEquals(List.of("The", "bank"), terms(tokens));
        assertEquals(List.of(1, 2), positions(tokens));
        assertEquals(List.of(1, 2), sourceOrdinals(tokens));
    }

    @Test
    void filterOrderControlsLowercaseAndStoplistBehavior() {
        final AnalyzerProfileDescriptor lowercaseThenStoplist = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST)));
        final AnalyzerProfileDescriptor stoplistThenLowercase = descriptor(
                options("64", true, true, true),
                List.of(
                        stoplist(BASIC_STOPLIST),
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));

        assertEquals(List.of("bank"), terms(analyze(lowercaseThenStoplist, "The Bank")));
        assertEquals(List.of("the", "bank"), terms(analyze(stoplistThenLowercase, "The Bank")));
    }

    @Test
    void repeatedSupportedFiltersExecuteInDescriptorOrder() {
        final AnalyzerProfileDescriptor descriptor = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST),
                        stoplist(ALTERNATE_STOPLIST)));
        final List<TokenRecord> tokens = analyze(descriptor, "THE bank alpha");

        assertEquals(List.of("alpha"), terms(tokens));
        assertEquals(List.of(2), positions(tokens));
    }

    @Test
    void duplicateLowercaseFiltersAreDeterministicAndIdentityVisible() {
        final AnalyzerProfileDescriptor singleLowercase = descriptor(
                options("64", true, true, true),
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));
        final AnalyzerProfileDescriptor duplicateLowercase = descriptor(
                options("64", true, true, true),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));

        assertEquals(List.of("bank"), terms(analyze(duplicateLowercase, "BANK")));
        assertNotEquals(singleLowercase.analyzerId(), duplicateLowercase.analyzerId());
    }

    @Test
    void rejectsUnsupportedTokenizerAndFilterKindsDuringCompilation() {
        final AnalyzerProfileDescriptor unsupportedTokenizer = new AnalyzerProfileDescriptor(
                "external-tokenizer",
                FormatTokenizerDescriptor.external("custom-tokenizer", "1", Map.of()),
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        final AnalyzerProfileDescriptor unsupportedFilter = descriptor(
                options("64", true, true, true),
                List.of(new TokenFilterDescriptor(
                        TokenFilterKind.EXTERNAL,
                        "custom-filter",
                        "1",
                        AnalyzerLanguage.UNDEFINED,
                        "",
                        Map.of())));

        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedTokenizer));
        assertThrows(IllegalArgumentException.class, () -> CompiledAnalyzerPlan.compile(unsupportedFilter));
    }

    @Test
    void transfersAnalyzerIdentityAndTokenBytesIntoTermHashing() {
        final AnalyzerProfileDescriptor descriptor = descriptor(options("64", true, true, true));
        final CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(descriptor);
        final AnalyzerWorkspace workspace = plan.newWorkspace();
        final HashingSink sink = new HashingSink(new TestTermHashFunction());
        final byte[] bytes = "Bank".getBytes(StandardCharsets.UTF_8);

        plan.analyzeToSink(7, bytes, 0, bytes.length, TokenZoneKind.FIELD_VALUE, 1.0f, workspace, sink);

        final long[] expected = new long[2];
        new TestTermHashFunction().hashInto(
                descriptor.analyzerId(),
                "bank".getBytes(StandardCharsets.UTF_8),
                0,
                4,
                expected);
        assertArrayEquals(expected, sink.hashes.get(0));
        assertSame(descriptor.analyzerId(), sink.analyzerIds.get(0));
    }

    private static void assertToken(
            final TokenRecord token,
            final AnalyzedTermKind termKind,
            final int position,
            final int sourceOrdinal,
            final int alternativeIndex,
            final int alternativeCount,
            final float effectiveWeight) {
        assertEquals(termKind, token.termKind());
        assertEquals(position, token.position());
        assertEquals(1, token.positionLength());
        assertEquals(sourceOrdinal, token.sourceTokenOrdinal());
        assertEquals(alternativeIndex, token.alternativeIndex());
        assertEquals(alternativeCount, token.alternativeCount());
        assertEquals(effectiveWeight, token.effectiveWeight(), 0.000001f);
    }

    @Test
    void workspaceDoesNotExposePublicMutationOrEmissionHooks() {
        for (Method method : AnalyzerWorkspace.class.getDeclaredMethods()) {
            assertFalse(
                    Modifier.isPublic(method.getModifiers()),
                    "AnalyzerWorkspace must remain an opaque public handle: " + method.getName());
        }
    }

    private static AnalyzerProfileDescriptor descriptor(final Map<String, String> options) {
        return descriptor(
                options,
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));
    }

    private static AnalyzerProfileDescriptor descriptor(
            final Map<String, String> options,
            final List<TokenFilterDescriptor> filters) {
        return new AnalyzerProfileDescriptor(
                "plain",
                FormatTokenizerDescriptor.plainText("1", options),
                filters,
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static Map<String, String> options(
            final String maxTokenUtf8Bytes,
            final boolean apostrophe,
            final boolean hyphen,
            final boolean underscore) {
        return Map.of(
                CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                maxTokenUtf8Bytes,
                CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                apostrophe ? "internal_between_letters" : "delimiter",
                CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                hyphen ? "internal_between_alnum" : "delimiter",
                CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                underscore ? "token" : "delimiter");
    }

    private static List<TokenRecord> analyze(final AnalyzerProfileDescriptor descriptor, final String value) {
        final CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(descriptor);
        return analyze(plan, value);
    }

    private static List<TokenRecord> analyze(
            final AnalyzerProfileDescriptor descriptor,
            final RadixorModelRegistry registry,
            final String value) {
        final CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(descriptor, registry);
        return analyze(plan, value);
    }

    private static List<TokenRecord> analyze(final CompiledAnalyzerPlan plan, final String value) {
        final AnalyzerWorkspace workspace = plan.newWorkspace();
        final CapturingSink sink = new CapturingSink();
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        plan.analyzeToSink(7, bytes, 0, bytes.length, TokenZoneKind.FIELD_VALUE, 1.0f, workspace, sink);
        return sink.tokens;
    }

    private static int analyzeConsumedPositions(
            final CompiledAnalyzerPlan plan,
            final AnalyzerWorkspace workspace,
            final CapturingSink sink,
            final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        return plan.analyzeToSink(7, bytes, 0, bytes.length, TokenZoneKind.FIELD_VALUE, 1.0f, workspace, sink);
    }

    private static List<String> terms(final List<TokenRecord> tokens) {
        final ArrayList<String> terms = new ArrayList<>(tokens.size());
        for (TokenRecord token : tokens) {
            terms.add(token.term());
        }
        return terms;
    }

    private static List<Integer> positions(final List<TokenRecord> tokens) {
        final ArrayList<Integer> positions = new ArrayList<>(tokens.size());
        for (TokenRecord token : tokens) {
            positions.add(Integer.valueOf(token.position()));
        }
        return positions;
    }

    private static List<Integer> sourceOrdinals(final List<TokenRecord> tokens) {
        final ArrayList<Integer> ordinals = new ArrayList<>(tokens.size());
        for (TokenRecord token : tokens) {
            ordinals.add(Integer.valueOf(token.sourceTokenOrdinal()));
        }
        return ordinals;
    }

    private static List<Integer> alternativeIndexes(final List<TokenRecord> tokens) {
        final ArrayList<Integer> indexes = new ArrayList<>(tokens.size());
        for (TokenRecord token : tokens) {
            indexes.add(Integer.valueOf(token.alternativeIndex()));
        }
        return indexes;
    }

    private static TokenFilterDescriptor stoplist(final String resourceName) {
        return stoplist(resourceName, "1");
    }

    private static TokenFilterDescriptor stoplist(final String resourceName, final String version) {
        return stoplistWithFingerprint(
                resourceName,
                version,
                StoplistResourceLoader.fingerprintResource(resourceName));
    }

    private static TokenFilterDescriptor stoplistWithFingerprint(
            final String resourceName,
            final String fingerprint) {
        return stoplistWithFingerprint(resourceName, "1", fingerprint);
    }

    private static TokenFilterDescriptor stoplistWithFingerprint(
            final String resourceName,
            final String version,
            final String fingerprint) {
        return TokenFilterDescriptor.stoplist(
                version,
                AnalyzerLanguage.ENGLISH,
                fingerprint,
                resourceName);
    }

    private static TokenFilterDescriptor radixorBundled(final int maxAlternatives) {
        final String resource = "yi/stemmer.gz";
        return TokenFilterDescriptor.radixorStemBundledLanguage(
                "1",
                new AnalyzerLanguage("yi"),
                RadixorModelLoader.fingerprintBundledResource(resource),
                "YI",
                resource,
                maxAlternatives,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
    }

    private static TokenFilterDescriptor danishRadixorBundled(final int maxAlternatives) {
        final String resource = "da_dk/stemmer.gz";
        return TokenFilterDescriptor.radixorStemBundledLanguage(
                "1",
                new AnalyzerLanguage("da"),
                RadixorModelLoader.fingerprintBundledResource(resource),
                "DA_DK",
                resource,
                maxAlternatives,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
    }

    private static TokenFilterDescriptor preloadedRadixorDescriptor(final String fingerprint) {
        return TokenFilterDescriptor.radixorStemPreloadedModel(
                "1",
                AnalyzerLanguage.ENGLISH,
                fingerprint,
                "test-preloaded-running",
                "test-fixtures/radixor/running",
                4,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
    }

    private static RadixorModelHandle testPreloadedHandle() {
        return testPreloadedHandle("running", "run");
    }

    private static RadixorModelHandle testPreloadedHandle(final String source, final String stem) {
        return RadixorModelHandle.preloadTrie(
                AnalyzerLanguage.ENGLISH,
                "test-preloaded-running",
                "test-fixtures/radixor/running",
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS",
                testPreloadedTrie(source, stem));
    }

    private static FrequencyTrie<String> testPreloadedTrie(final String source, final String stem) {
        final WordTraversalDirection direction = WordTraversalDirection.FORWARD;
        final PatchCommandEncoder encoder = PatchCommandEncoder.builder()
                .traversalDirection(direction)
                .build();
        final FrequencyTrie.Builder<String> builder = new FrequencyTrie.Builder<>(
                String[]::new,
                ReductionSettings.withDefaults(ReductionMode.MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS),
                direction,
                CaseProcessingMode.LOWERCASE_WITH_LOCALE_ROOT,
                DiacriticProcessingMode.AS_IS);
        builder.put(source, encoder.encode(source, stem), 8);
        return builder.build();
    }

    private static List<String> invalidRadixorResourceNames() {
        return List.of(
                "/tmp/model.bin",
                "\\tmp\\model.bin",
                "custom\\radixor\\running",
                "C:\\models\\radixor.bin",
                "custom/../model",
                "../custom/model",
                "custom/model:local");
    }

    private static Map<String, String> bundledRadixorOptions(final int maxAlternatives) {
        return radixorOptions(
                maxAlternatives,
                RadixorModelLoader.MODEL_KIND_BUNDLED_LANGUAGE,
                "YI",
                "yi/stemmer.gz",
                Map.of());
    }

    private static Map<String, String> radixorOptions(
            final int maxAlternatives,
            final String modelKind,
            final String modelIdentifier,
            final String modelResource,
            final Map<String, String> replacements) {
        final HashMap<String, String> options = new HashMap<>();
        options.put(
                TokenFilterDescriptor.RADIXOR_DEPENDENCY_VERSION_OPTION,
                RadixorModelLoader.RADIXOR_DEPENDENCY_VERSION);
        options.put(TokenFilterDescriptor.RADIXOR_ADAPTER_VERSION_OPTION, RadixorModelLoader.ADAPTER_VERSION);
        options.put(TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION, modelKind);
        options.put(TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION, modelIdentifier);
        options.put(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION, modelResource);
        options.put(TokenFilterDescriptor.RADIXOR_FALLBACK_POLICY_OPTION, RadixorModelLoader.FALLBACK_ORIGINAL_ON_NO_STEM);
        options.put(TokenFilterDescriptor.RADIXOR_MAX_ALTERNATIVES_OPTION, Integer.toString(maxAlternatives));
        options.put(
                TokenFilterDescriptor.RADIXOR_SELECTION_POLICY_OPTION,
                RadixorModelLoader.SELECTION_TOP_N_BY_RADIXOR_ORDER);
        options.put(TokenFilterDescriptor.RADIXOR_COUNT_POLICY_OPTION, RadixorModelLoader.COUNT_PROPORTIONAL_POSITIVE);
        options.put(TokenFilterDescriptor.RADIXOR_ORIGINAL_SHARE_OPTION, RadixorModelLoader.ORIGINAL_SHARE);
        options.put(TokenFilterDescriptor.RADIXOR_STEM_SHARE_OPTION, RadixorModelLoader.STEM_SHARE);
        options.put(
                TokenFilterDescriptor.RADIXOR_DUPLICATE_MERGE_POLICY_OPTION,
                RadixorModelLoader.DUPLICATE_MERGE_CANONICAL_BYTES);
        options.put(
                TokenFilterDescriptor.RADIXOR_ORIGINAL_EQUALS_STEM_POLICY_OPTION,
                RadixorModelLoader.ORIGINAL_EQUALS_STEM_MERGE);
        options.put(
                TokenFilterDescriptor.RADIXOR_UNAVAILABLE_LANGUAGE_POLICY_OPTION,
                RadixorModelLoader.UNAVAILABLE_LANGUAGE_FAIL_CLOSED);
        options.put(TokenFilterDescriptor.RADIXOR_INVALID_COUNT_POLICY_OPTION, RadixorModelLoader.INVALID_COUNT_FAIL_CLOSED);
        options.put(TokenFilterDescriptor.RADIXOR_MODEL_LOADING_POLICY_OPTION, RadixorModelLoader.MODEL_LOADING_COMPILE_TIME);
        options.put(TokenFilterDescriptor.RADIXOR_CASE_POLICY_OPTION, RadixorModelLoader.CASE_GDBS_ASCII_AFTER_LOWERCASE);
        options.put(TokenFilterDescriptor.RADIXOR_DIACRITIC_POLICY_OPTION, RadixorModelLoader.DIACRITIC_AS_IS_ONLY);
        options.put(
                TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
        options.putAll(replacements);
        return Map.copyOf(options);
    }

    private static Map<String, String> radixorOptions(
            final int maxAlternatives,
            final Map<String, String> replacements) {
        return radixorOptions(
                maxAlternatives,
                RadixorModelLoader.MODEL_KIND_BINARY_FILE,
                "tiny-test-model",
                "missing.radixor",
                replacements);
    }

    private static void saveTinyRadixorModel(final Path modelPath) throws IOException {
        final WordTraversalDirection direction = WordTraversalDirection.FORWARD;
        final PatchCommandEncoder encoder = PatchCommandEncoder.builder()
                .traversalDirection(direction)
                .build();
        final FrequencyTrie.Builder<String> builder = new FrequencyTrie.Builder<>(
                String[]::new,
                ReductionMode.MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS,
                direction);
        builder.put("running", encoder.encode("running", "run"), 8);
        builder.put("bank", encoder.encode("bank", "bank"), 1);
        StemmerPatchTrieLoader.saveBinary(builder.build(), modelPath);
    }

    private record TokenRecord(
            int fieldId,
            AnalyzerId analyzerId,
            int position,
            int positionLength,
            String term,
            AnalyzedTermKind termKind,
            TokenZoneKind zoneKind,
            float effectiveWeight,
            int sourceTokenOrdinal,
            int alternativeIndex,
            int alternativeCount) {
    }

    private static final class CapturingSink implements WeightedTokenSink {

        private final ArrayList<TokenRecord> tokens = new ArrayList<>();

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
            final String term = new String(canonicalNormalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            this.tokens.add(new TokenRecord(
                    fieldId,
                    analyzerId,
                    position,
                    positionLength,
                    term,
                    termKind,
                    zoneKind,
                    effectiveWeight,
                    sourceTokenOrdinal,
                    alternativeIndex,
                    alternativeCount));
        }
    }

    private static final class HashingSink implements WeightedTokenSink {

        private final TermHashFunction termHashFunction;
        private final ArrayList<long[]> hashes = new ArrayList<>();
        private final ArrayList<AnalyzerId> analyzerIds = new ArrayList<>();

        private HashingSink(final TermHashFunction termHashFunction) {
            this.termHashFunction = termHashFunction;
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
            final long[] destination = new long[2];
            this.termHashFunction.hashInto(analyzerId, canonicalNormalizedTermBytes, offset, length, destination);
            this.hashes.add(destination);
            this.analyzerIds.add(analyzerId);
        }
    }

    private static final class TestTermHashFunction implements TermHashFunction {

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
                high = Long.rotateLeft(high, 5) ^ (normalizedTermBytes[index] & 0xffL);
                low = Long.rotateLeft(low, 7) + (normalizedTermBytes[index] & 0xffL);
            }
            destination[0] = high;
            destination[1] = low;
        }
    }
}

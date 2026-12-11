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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

final class AnalyzerProfileDescriptorTest {

    private static final String SHA_A = "sha256:" + "a".repeat(64);
    private static final String SHA_B = "sha256:" + "b".repeat(64);
    private static final String SHA_C = "sha256:" + "c".repeat(64);
    private static final String SHA_D = "sha256:" + "d".repeat(64);
    private static final String STOPLIST_RESOURCE = "org/example/stoplists/en.txt";

    @Test
    void analyzerIdentityIsDeterministicAcrossEquivalentConstructionOrderings() {
        final AnalyzerProfileDescriptor first = descriptorWithTokenizerOptions(orderedOptions("maxTokenBytes", "64",
                "retainApostrophe", "true"));
        final AnalyzerProfileDescriptor second = descriptorWithTokenizerOptions(orderedOptions("retainApostrophe", "true",
                "maxTokenBytes", "64"));

        assertArrayEquals(first.copyCanonicalDescriptorBytes(), second.copyCanonicalDescriptorBytes());
        assertEquals(first.compatibilityFingerprint(), second.compatibilityFingerprint());
        assertEquals(first.analyzerId(), second.analyzerId());
        assertTrue(first.isEquivalentTo(second));
    }

    @Test
    void analyzerCompatibilityFingerprintIsAliasForFullAnalyzerIdentity() {
        final AnalyzerProfileDescriptor descriptor = descriptorWithTokenizerOptions(Map.of("maxTokenBytes", "64"));
        final AnalyzerId analyzerId = descriptor.analyzerId();

        assertEquals(analyzerId, descriptor.compatibilityFingerprint().analyzerId());
        assertEquals(analyzerId, AnalyzerId.fromDigest(analyzerId.copyBytes()));
        assertEquals(AnalyzerId.BYTE_LENGTH, analyzerId.copyBytes().length);
    }

    @Test
    void analyzerIdentityChangesWhenTokenizerOptionChanges() {
        final AnalyzerProfileDescriptor first = descriptorWithTokenizerOptions(Map.of("maxTokenBytes", "64"));
        final AnalyzerProfileDescriptor second = descriptorWithTokenizerOptions(Map.of("maxTokenBytes", "128"));

        assertNotEquals(first.compatibilityFingerprint(), second.compatibilityFingerprint());
        assertFalse(first.isEquivalentTo(second));
    }

    @Test
    void analyzerIdentityChangesWhenFilterOrderChanges() {
        final FormatTokenizerDescriptor tokenizer = FormatTokenizerDescriptor.plainText("g1", Map.of());
        final TokenFilterDescriptor lowercase = TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH);
        final TokenFilterDescriptor stoplist = stoplist(SHA_A);
        final AnalyzerProfileDescriptor first = descriptor("english", tokenizer, List.of(lowercase, stoplist));
        final AnalyzerProfileDescriptor second = descriptor("english", tokenizer, List.of(stoplist, lowercase));

        assertNotEquals(first.compatibilityFingerprint(), second.compatibilityFingerprint());
        assertFalse(AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(first, second));
    }

    @Test
    void analyzerIdentityChangesWhenLanguageChanges() {
        final AnalyzerProfileDescriptor english = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH)));
        final AnalyzerProfileDescriptor czech = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.CZECH)));

        assertNotEquals(english.compatibilityFingerprint(), czech.compatibilityFingerprint());
    }

    @Test
    void analyzerIdentityChangesWhenStoplistFingerprintChanges() {
        final AnalyzerProfileDescriptor first = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(stoplist(SHA_A)));
        final AnalyzerProfileDescriptor second = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(stoplist(SHA_B)));

        assertNotEquals(first.compatibilityFingerprint(), second.compatibilityFingerprint());
    }

    @Test
    void analyzerIdentityChangesWhenRadixorModelFingerprintChanges() {
        final AnalyzerProfileDescriptor first = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(radixor(SHA_C)));
        final AnalyzerProfileDescriptor second = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(radixor(SHA_D)));

        assertNotEquals(first.compatibilityFingerprint(), second.compatibilityFingerprint());
    }

    @Test
    void analyzerIdentityChangesWhenRadixorModelSourceKindChanges() {
        final AnalyzerProfileDescriptor bundled = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(radixor(SHA_C)));
        final AnalyzerProfileDescriptor preloaded = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.radixorStemPreloadedModel(
                        "g1",
                        AnalyzerLanguage.ENGLISH,
                        SHA_C,
                        "US_UK",
                        "us_uk/stemmer.gz",
                        1,
                        "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS")));

        assertNotEquals(bundled.compatibilityFingerprint(), preloaded.compatibilityFingerprint());
    }

    @Test
    void analyzerIdentityChangesWhenPreloadedRadixorDeclaredFingerprintChanges() {
        final AnalyzerProfileDescriptor first = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.radixorStemPreloadedModel(
                        "g1",
                        AnalyzerLanguage.ENGLISH,
                        SHA_C,
                        "custom-running",
                        "custom/radixor/running",
                        1,
                        "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS")));
        final AnalyzerProfileDescriptor second = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.radixorStemPreloadedModel(
                        "g1",
                        AnalyzerLanguage.ENGLISH,
                        SHA_D,
                        "custom-running",
                        "custom/radixor/running",
                        1,
                        "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS")));

        assertNotEquals(first.analyzerId(), second.analyzerId());
        assertNotEquals(first.compatibilityFingerprint(), second.compatibilityFingerprint());
    }

    @Test
    void preloadedRadixorModelResourceRejectsLocalPathSyntax() {
        for (String invalidResource : invalidRadixorResourceNames()) {
            assertThrows(IllegalArgumentException.class, () -> TokenFilterDescriptor.radixorStemPreloadedModel(
                    "g1",
                    AnalyzerLanguage.ENGLISH,
                    SHA_C,
                    "custom-running",
                    invalidResource,
                    1,
                    "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS"));
        }
    }

    @Test
    void bundledRadixorModelResourceRejectsLocalPathSyntax() {
        for (String invalidResource : invalidRadixorResourceNames()) {
            assertThrows(IllegalArgumentException.class, () -> TokenFilterDescriptor.radixorStemBundledLanguage(
                    "g1",
                    AnalyzerLanguage.ENGLISH,
                    SHA_C,
                    "US_UK",
                    invalidResource,
                    1,
                    "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS"));
        }
    }

    @Test
    void explicitRadixorModelResourceRejectsLocalPathSyntaxBeforeAnalyzerId() {
        for (String invalidResource : invalidRadixorResourceNames()) {
            assertThrows(IllegalArgumentException.class, () -> TokenFilterDescriptor.radixorStem(
                    "g1",
                    AnalyzerLanguage.ENGLISH,
                    SHA_C,
                    Map.of(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION, invalidResource)));
        }
    }

    @Test
    void queryTimeAnalyzerEquivalenceAcceptsEqualCanonicalIdentityAndRejectsEqualNamesOnly() {
        final AnalyzerProfileDescriptor indexed = descriptorWithTokenizerOptions(Map.of("maxTokenBytes", "64"));
        final AnalyzerProfileDescriptor sameSemanticsDifferentName = new AnalyzerProfileDescriptor(
                "query-alias",
                indexed.tokenizer(),
                indexed.filters(),
                indexed.unicodePolicy(),
                indexed.weightPolicy());
        final AnalyzerProfileDescriptor sameNameDifferentSemantics =
                descriptorWithTokenizerOptions(Map.of("maxTokenBytes", "128"));

        assertTrue(AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(
                indexed,
                sameSemanticsDifferentName));
        assertDoesNotThrow(() -> AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.requireCompatible(
                indexed,
                sameSemanticsDifferentName));
        assertFalse(AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(
                indexed,
                sameNameDifferentSemantics));
        assertThrows(IllegalArgumentException.class,
                () -> AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.requireCompatible(
                        indexed,
                        sameNameDifferentSemantics));
    }

    @Test
    void descriptorCanonicalEncodingIsStableAndDefensivelyCopied() {
        final AnalyzerProfileDescriptor descriptor = descriptorWithTokenizerOptions(Map.of("maxTokenBytes", "64"));
        final byte[] first = descriptor.copyCanonicalDescriptorBytes();
        final byte[] second = descriptor.copyCanonicalDescriptorBytes();

        assertArrayEquals(first, second);
        assertEquals(1_208, descriptor.canonicalDescriptorByteLength());
        assertEquals(0, first[0]);
        assertEquals(21, first[3]);
        assertEquals('G', first[4]);
        first[4] = 'X';
        assertEquals('G', descriptor.copyCanonicalDescriptorBytes()[4]);
    }

    @Test
    void validationRejectsUnsupportedAndInconsistentDescriptorCombinationsBeforeHotPathUse() {
        final AnalyzerProfileDescriptor externalTokenizer = descriptor(
                "external",
                FormatTokenizerDescriptor.external("markdown", "g1", Map.of()),
                List.of());
        final AnalyzerProfileDescriptor externalFilter = descriptor(
                "external",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.external(
                        "synonym",
                        "g1",
                        AnalyzerLanguage.ENGLISH,
                        "synonyms-a",
                        Map.of())));

        assertThrows(IllegalArgumentException.class, externalTokenizer::validateForGammaG1);
        assertThrows(IllegalArgumentException.class, externalFilter::validateForGammaG1);
        assertThrows(IllegalArgumentException.class,
                () -> TokenFilterDescriptor.stoplist("g1", AnalyzerLanguage.UNDEFINED, SHA_A, STOPLIST_RESOURCE));
        assertThrows(IllegalArgumentException.class,
                () -> radixor(" "));
        assertThrows(IllegalArgumentException.class,
                () -> TokenFilterDescriptor.stoplist("g1", AnalyzerLanguage.ENGLISH, "stop-a", STOPLIST_RESOURCE));
        assertThrows(IllegalArgumentException.class,
                () -> TokenFilterDescriptor.stoplist(
                        "g1",
                        AnalyzerLanguage.ENGLISH,
                        "sha256:" + "g".repeat(64),
                        STOPLIST_RESOURCE));
        assertThrows(IllegalArgumentException.class,
                () -> radixor("sha256:" + "a".repeat(63)));
        assertThrows(IllegalArgumentException.class,
                () -> FormatTokenizerDescriptor.plainText("g1", oversizedOptions()));
        assertThrows(IllegalArgumentException.class,
                () -> FormatTokenizerDescriptor.plainText("x".repeat(1_025), Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> FormatTokenizerDescriptor.plainText("g1", Map.of("k".repeat(129), "v")));
        assertThrows(IllegalArgumentException.class,
                () -> FormatTokenizerDescriptor.plainText("g1", Map.of("k", "v".repeat(1_025))));
        assertThrows(IllegalArgumentException.class,
                () -> new AnalyzerLanguage("en-" + "x".repeat(40)));
        assertThrows(IllegalArgumentException.class, () -> new AnalyzerLanguage("en_US"));
        assertThrows(IllegalArgumentException.class, () -> new AnalyzerLanguage(" "));
        assertThrows(IllegalArgumentException.class,
                () -> new AnalyzerProfileDescriptor(
                        "profile",
                        FormatTokenizerDescriptor.plainText("g1", Map.of()),
                        List.of(),
                        AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                        AnalyzerWeightPolicy.ORIGINAL_AND_STEM_EQUAL_SPLIT).validateForGammaG1());
        assertThrows(IllegalArgumentException.class,
                () -> new AnalyzerProfileDescriptor(
                        "profile",
                        FormatTokenizerDescriptor.plainText("g1", Map.of()),
                        tooManyFilters(),
                        AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                        AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS));
    }

    @Test
    void sha256FingerprintsAreCanonicalizedForDescriptorIdentity() {
        final AnalyzerProfileDescriptor lowercase = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(stoplist(SHA_A)));
        final AnalyzerProfileDescriptor uppercase = descriptor(
                "profile",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.stoplist(
                        "g1",
                        AnalyzerLanguage.ENGLISH,
                        "sha256:" + "A".repeat(64),
                        STOPLIST_RESOURCE)));

        assertArrayEquals(lowercase.copyCanonicalDescriptorBytes(), uppercase.copyCanonicalDescriptorBytes());
        assertTrue(lowercase.isEquivalentTo(uppercase));
    }

    @Test
    void positionLengthAndSamePositionAlternativesAreRepresentableByTheContract() {
        final AnalyzerProfileDescriptor descriptor = descriptorWithTokenizerOptions(Map.of("maxTokenBytes", "64"));
        final byte[] originalBytes = "running".getBytes(StandardCharsets.UTF_8);
        final byte[] stemBytes = "run".getBytes(StandardCharsets.UTF_8);
        final WeightedToken original = new WeightedToken(
                7,
                descriptor.analyzerId(),
                3,
                2,
                originalBytes,
                AnalyzedTermKind.ORIGINAL,
                TokenZoneKind.FIELD_VALUE,
                0.5f,
                17,
                0,
                2);
        final WeightedToken stem = new WeightedToken(
                7,
                descriptor.analyzerId(),
                3,
                2,
                stemBytes,
                AnalyzedTermKind.STEM,
                TokenZoneKind.FIELD_VALUE,
                0.5f,
                17,
                1,
                2);

        originalBytes[0] = 'X';
        assertEquals(3, original.position());
        assertEquals(2, original.positionLength());
        assertTrue(original.hasSamePositionAlternatives());
        assertEquals(17, original.sourceTokenOrdinal());
        assertEquals(original.sourceTokenOrdinal(), stem.sourceTokenOrdinal());
        assertTrue(stem.hasSamePositionAlternatives());
        assertEquals(AnalyzedTermKind.STEM, stem.termKind());
        assertArrayEquals("running".getBytes(StandardCharsets.UTF_8), original.copyCanonicalNormalizedTermBytes());
    }

    @Test
    void weightedTokenRejectsInvalidPositionLengthAndAlternativeIndexes() {
        final AnalyzerId analyzerId = descriptorWithTokenizerOptions(Map.of()).analyzerId();
        final byte[] bytes = "term".getBytes(StandardCharsets.UTF_8);

        assertThrows(IllegalArgumentException.class,
                () -> new WeightedToken(
                        1,
                        analyzerId,
                        0,
                        0,
                        bytes,
                        AnalyzedTermKind.ORIGINAL,
                        TokenZoneKind.FIELD_VALUE,
                        1.0f,
                        0,
                        0,
                        1));
        assertThrows(IllegalArgumentException.class,
                () -> new WeightedToken(
                        1,
                        analyzerId,
                        0,
                        1,
                        bytes,
                        AnalyzedTermKind.ORIGINAL,
                        TokenZoneKind.FIELD_VALUE,
                        1.0f,
                        0,
                        2,
                        2));
    }

    @Test
    void cursorCanExposeZeroCopyByteSliceAndSnapshotCopyRemainsDefensive() {
        final AnalyzerId analyzerId = descriptorWithTokenizerOptions(Map.of()).analyzerId();
        final byte[] arena = "xxalphayy".getBytes(StandardCharsets.UTF_8);
        final TestCursor cursor = new TestCursor(analyzerId, arena, 2, 5);

        assertTrue(cursor.next());
        assertSame(arena, cursor.canonicalNormalizedTermByteArray());
        assertEquals(2, cursor.canonicalNormalizedTermByteOffset());
        assertEquals(5, cursor.canonicalNormalizedTermByteLength());

        final byte[] retained = new byte[cursor.canonicalNormalizedTermByteLength()];
        cursor.copyCanonicalNormalizedTermBytes(retained, 0);
        arena[2] = 'X';

        assertArrayEquals("alpha".getBytes(StandardCharsets.UTF_8), retained);
        final WeightedToken snapshot = new WeightedToken(
                cursor.fieldId(),
                cursor.analyzerId(),
                cursor.position(),
                cursor.positionLength(),
                retained,
                cursor.termKind(),
                cursor.zoneKind(),
                cursor.effectiveWeight(),
                cursor.sourceTokenOrdinal(),
                cursor.alternativeIndex(),
                cursor.alternativeCount());
        retained[0] = 'Y';

        assertArrayEquals("alpha".getBytes(StandardCharsets.UTF_8), snapshot.copyCanonicalNormalizedTermBytes());
    }

    private static AnalyzerProfileDescriptor descriptorWithTokenizerOptions(
            final Map<String, String> tokenizerOptions) {
        return descriptor(
                "english",
                FormatTokenizerDescriptor.plainText("g1", tokenizerOptions),
                List.of(
                        TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH),
                        stoplist(SHA_A),
                        radixor(SHA_C)));
    }

    private static TokenFilterDescriptor radixor(final String fingerprint) {
        return TokenFilterDescriptor.radixorStemBundledLanguage(
                "g1",
                AnalyzerLanguage.ENGLISH,
                fingerprint,
                "US_UK",
                "us_uk/stemmer.gz",
                1,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
    }

    private static TokenFilterDescriptor stoplist(final String fingerprint) {
        return TokenFilterDescriptor.stoplist(
                "g1",
                AnalyzerLanguage.ENGLISH,
                fingerprint,
                STOPLIST_RESOURCE);
    }

    private static AnalyzerProfileDescriptor descriptor(
            final String name,
            final FormatTokenizerDescriptor tokenizer,
            final List<TokenFilterDescriptor> filters) {
        return new AnalyzerProfileDescriptor(
                name,
                tokenizer,
                filters,
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static Map<String, String> orderedOptions(
            final String firstKey,
            final String firstValue,
            final String secondKey,
            final String secondValue) {
        final LinkedHashMap<String, String> options = new LinkedHashMap<>();
        options.put(firstKey, firstValue);
        options.put(secondKey, secondValue);
        return options;
    }

    private static Map<String, String> oversizedOptions() {
        final LinkedHashMap<String, String> options = new LinkedHashMap<>();
        for (int index = 0; index < 65; index++) {
            options.put("k" + index, "v" + index);
        }
        return options;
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

    private static List<TokenFilterDescriptor> tooManyFilters() {
        final ArrayList<TokenFilterDescriptor> filters = new ArrayList<>();
        for (int index = 0; index < 33; index++) {
            filters.add(TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH));
        }
        return filters;
    }

    private static final class TestCursor implements WeightedTokenCursor {

        private final AnalyzerId analyzerId;
        private final byte[] arena;
        private final int offset;
        private final int length;
        private boolean current;
        private boolean exhausted;

        private TestCursor(
                final AnalyzerId analyzerId,
                final byte[] arena,
                final int offset,
                final int length) {
            this.analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
            this.arena = Objects.requireNonNull(arena, "arena");
            this.offset = offset;
            this.length = length;
        }

        @Override
        public boolean next() {
            if (this.exhausted) {
                this.current = false;
                return false;
            }
            this.current = true;
            this.exhausted = true;
            return true;
        }

        @Override
        public int fieldId() {
            requireCurrent();
            return 1;
        }

        @Override
        public AnalyzerId analyzerId() {
            requireCurrent();
            return this.analyzerId;
        }

        @Override
        public int position() {
            requireCurrent();
            return 0;
        }

        @Override
        public int positionLength() {
            requireCurrent();
            return 1;
        }

        @Override
        public AnalyzedTermKind termKind() {
            requireCurrent();
            return AnalyzedTermKind.ORIGINAL;
        }

        @Override
        public TokenZoneKind zoneKind() {
            requireCurrent();
            return TokenZoneKind.FIELD_VALUE;
        }

        @Override
        public float effectiveWeight() {
            requireCurrent();
            return 1.0f;
        }

        @Override
        public int sourceTokenOrdinal() {
            requireCurrent();
            return 0;
        }

        @Override
        public int alternativeIndex() {
            requireCurrent();
            return 0;
        }

        @Override
        public int alternativeCount() {
            requireCurrent();
            return 1;
        }

        @Override
        public int canonicalNormalizedTermByteLength() {
            requireCurrent();
            return this.length;
        }

        @Override
        @SuppressWarnings("PMD.MethodReturnsInternalArray")
        public byte[] canonicalNormalizedTermByteArray() {
            requireCurrent();
            return this.arena;
        }

        @Override
        public int canonicalNormalizedTermByteOffset() {
            requireCurrent();
            return this.offset;
        }

        @Override
        public void copyCanonicalNormalizedTermBytes(final byte[] destination, final int destinationOffset) {
            requireCurrent();
            System.arraycopy(this.arena, this.offset, destination, destinationOffset, this.length);
        }

        private void requireCurrent() {
            if (!this.current) {
                throw new IllegalStateException("Cursor is not positioned on a token.");
            }
        }
    }
}

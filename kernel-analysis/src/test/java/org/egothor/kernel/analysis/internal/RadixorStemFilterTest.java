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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzedTermKind;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;
import org.egothor.stemmer.FrequencyTrie;
import org.egothor.stemmer.PatchCommandEncoder;
import org.egothor.stemmer.ReductionMode;
import org.egothor.stemmer.WordTraversalDirection;
import org.junit.jupiter.api.Test;

final class RadixorStemFilterTest {

    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(1L, 2L, 3L, 4L);
    private static final WordTraversalDirection DIRECTION = WordTraversalDirection.FORWARD;

    @Test
    void emitsOriginalOnlyWhenNoStemIsAvailable() {
        final FrequencyTrie<String> trie = trieBuilder().put("other", patch("other", "oth"), 3).build();
        final List<TokenRecord> tokens = analyze("running", new RadixorStemFilter(trie, DIRECTION, 32, 4));

        assertEquals(1, tokens.size());
        assertEquals("running", tokens.get(0).term());
        assertEquals(AnalyzedTermKind.ORIGINAL, tokens.get(0).termKind());
        assertEquals(1.0f, tokens.get(0).effectiveWeight());
        assertEquals(0, tokens.get(0).alternativeIndex());
        assertEquals(1, tokens.get(0).alternativeCount());
    }

    @Test
    void emitsSingleStemAtSamePositionWithDeclaredWeightSplit() {
        final FrequencyTrie<String> trie = trieBuilder().put("running", patch("running", "run"), 7).build();
        final List<TokenRecord> tokens = analyze("running", new RadixorStemFilter(trie, DIRECTION, 32, 4));

        assertEquals(2, tokens.size());
        assertToken(tokens.get(0), "running", AnalyzedTermKind.ORIGINAL, 0, 2, 0.5f);
        assertToken(tokens.get(1), "run", AnalyzedTermKind.STEM, 1, 2, 0.5f);
        assertEquals(11, tokens.get(1).sourceTokenOrdinal());
        assertEquals(5, tokens.get(1).position());
    }

    @Test
    void maxAlternativesOneUsesSingleResultFastPathAndEmitsAtMostOneStem() {
        final FrequencyTrie.Builder<String> builder = trieBuilder();
        builder.put("running", patch("running", "run"), 7);
        builder.put("running", patch("running", "runn"), 3);
        final RadixorStemFilter filter = new RadixorStemFilter(builder.build(), DIRECTION, 32, 1);
        final List<TokenRecord> tokens = analyze("running", filter);

        assertEquals(RadixorStemFilter.RadixorRetrievalMode.FIRST_NORMALIZED, filter.retrievalMode());
        assertEquals(2, tokens.size());
        assertEquals(2, tokens.get(0).alternativeCount());
        assertEquals(1, tokens.get(1).alternativeIndex());
        assertEquals(0.5f, tokens.get(0).effectiveWeight());
        assertEquals(0.5f, tokens.get(1).effectiveWeight());
    }

    @Test
    void maxAlternativesOnePreservesNoStemFallback() {
        final FrequencyTrie<String> trie = trieBuilder().put("other", patch("other", "oth"), 3).build();
        final RadixorStemFilter filter = new RadixorStemFilter(trie, DIRECTION, 32, 1);
        final List<TokenRecord> tokens = analyze("running", filter);

        assertEquals(RadixorStemFilter.RadixorRetrievalMode.FIRST_NORMALIZED, filter.retrievalMode());
        assertEquals(1, tokens.size());
        assertEquals("running", tokens.get(0).term());
        assertEquals(1.0f, tokens.get(0).effectiveWeight());
    }

    @Test
    void maxAlternativesOneMergesOriginalEqualsStem() {
        final FrequencyTrie<String> trie = trieBuilder().put("run", patch("run", "run"), 3).build();
        final RadixorStemFilter filter = new RadixorStemFilter(trie, DIRECTION, 32, 1);
        final List<TokenRecord> tokens = analyze("run", filter);

        assertEquals(RadixorStemFilter.RadixorRetrievalMode.FIRST_NORMALIZED, filter.retrievalMode());
        assertEquals(1, tokens.size());
        assertEquals("run", tokens.get(0).term());
        assertEquals(1.0f, tokens.get(0).effectiveWeight());
    }

    @Test
    void mergesDuplicateStemsAndSortsByCountRankAndCanonicalBytes() {
        final FrequencyTrie.Builder<String> builder = trieBuilder();
        builder.put("running", patch("running", "run"), 2);
        builder.put("running", patch("running", "runn"), 9);
        builder.put("running", patch("running", "run"), 5);
        builder.put("running", patch("running", "rua"), 9);
        final RadixorStemFilter filter = new RadixorStemFilter(builder.build(), DIRECTION, 32, 8);
        final List<TokenRecord> tokens = analyze("running", filter);

        assertEquals(RadixorStemFilter.RadixorRetrievalMode.ALL_NORMALIZED, filter.retrievalMode());
        assertEquals(List.of("running", "rua", "runn", "run"), terms(tokens));
        assertEquals(List.of(0, 1, 2, 3), alternativeIndexes(tokens));
        assertEquals(4, tokens.get(0).alternativeCount());
        assertEquals(0.5f, tokens.get(0).effectiveWeight());
        assertEquals(0.5f * 9.0f / 25.0f, tokens.get(1).effectiveWeight());
        assertEquals(0.5f * 9.0f / 25.0f, tokens.get(2).effectiveWeight());
        assertEquals(0.5f * 7.0f / 25.0f, tokens.get(3).effectiveWeight());
    }

    @Test
    void mergesOriginalEqualsStemIntoOriginalWeight() {
        final FrequencyTrie.Builder<String> builder = trieBuilder();
        builder.put("run", patch("run", "run"), 3);
        builder.put("run", patch("run", "ru"), 1);
        final List<TokenRecord> tokens = analyze("run", new RadixorStemFilter(builder.build(), DIRECTION, 32, 4));

        assertEquals(List.of("run", "ru"), terms(tokens));
        assertEquals(0.875f, tokens.get(0).effectiveWeight());
        assertEquals(0.125f, tokens.get(1).effectiveWeight());
    }

    @Test
    void capsRadixorLookupResultsBeforeEmission() {
        final FrequencyTrie.Builder<String> builder = trieBuilder();
        builder.put("running", patch("running", "run"), 5);
        builder.put("running", patch("running", "runn"), 4);
        builder.put("running", patch("running", "ru"), 3);
        final List<TokenRecord> tokens = analyze("running", new RadixorStemFilter(builder.build(), DIRECTION, 32, 2));

        assertEquals(3, tokens.size());
        assertEquals(3, tokens.get(0).alternativeCount());
    }

    @Test
    void fullPlainTextLowercaseStoplistRadixorPipelinePreservesAlternativeMetadata() {
        final FrequencyTrie.Builder<String> builder = trieBuilder();
        builder.put("running", patch("running", "run"), 7);
        builder.put("running", patch("running", "run"), 3);
        builder.put("running", patch("running", "running"), 2);
        builder.put("banks", patch("banks", "bank"), 5);
        final AnalyzerPipeline pipeline = new AnalyzerPipeline(
                ANALYZER_ID,
                new CompiledTokenFilter[] {
                        new LowercaseFilter(32),
                        new StoplistFilter(new StoplistTable(new byte[][] {
                                "the".getBytes(StandardCharsets.UTF_8)
                        })),
                        new RadixorStemFilter(builder.build(), DIRECTION, 32, 4)
                });
        final PlainTextTokenizer tokenizer = new PlainTextTokenizer(
                new PlainTextTokenizerOptions(32, true, true, true));
        final AnalyzerTokenWorkspace workspace = new AnalyzerTokenWorkspace(32, 4, 32);
        final CapturingSink sink = new CapturingSink();
        final byte[] bytes = "the Running banks".getBytes(StandardCharsets.UTF_8);

        final int consumedPositions = tokenizer.tokenize(
                pipeline,
                7,
                bytes,
                0,
                bytes.length,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                workspace,
                sink);

        assertEquals(3, consumedPositions);
        assertEquals(List.of("running", "run", "banks", "bank"), terms(sink.tokens));
        assertEquals(List.of(1, 1, 2, 2), positions(sink.tokens));
        assertEquals(List.of(1, 1, 2, 2), sourceTokenOrdinals(sink.tokens));
        assertEquals(List.of(0, 1, 0, 1), alternativeIndexes(sink.tokens));
        assertEquals(2, sink.tokens.get(0).alternativeCount());
        assertEquals(2, sink.tokens.get(1).alternativeCount());
        assertEquals(2, sink.tokens.get(2).alternativeCount());
        assertEquals(2, sink.tokens.get(3).alternativeCount());
        assertEquals(AnalyzedTermKind.ORIGINAL, sink.tokens.get(0).termKind());
        assertEquals(AnalyzedTermKind.STEM, sink.tokens.get(1).termKind());
        assertEquals(TokenZoneKind.FIELD_VALUE, sink.tokens.get(0).zoneKind());
        assertEquals(1, sink.tokens.get(0).positionLength());
        assertEquals(0.5f + 0.5f * 2.0f / 12.0f, sink.tokens.get(0).effectiveWeight(), 0.000001f);
        assertEquals(0.5f * 10.0f / 12.0f, sink.tokens.get(1).effectiveWeight(), 0.000001f);
    }

    @Test
    void invalidCountsFailClosed() {
        final AnalyzerTokenWorkspace workspace = workspaceWithTerm("running");
        final int inputLength = workspace.copyNormalizedTermToRadixorInput(32);

        workspace.beginRadixorPatchCollection(inputLength, DIRECTION, 32, 4);

        assertThrows(IllegalArgumentException.class, () -> workspace.accept(patch("running", "run"), 0, 0));
    }

    @Test
    void preparedWorkspaceStartsWithConfiguredCandidateCapacity() {
        final AnalyzerTokenWorkspace workspace = new AnalyzerTokenWorkspace(16, 4, 32);

        assertTrue(workspace.normalizedTermCapacity() >= 32);
        assertTrue(workspace.scratchCapacity() >= 32);
        assertTrue(workspace.radixorInputCapacity() >= 32);
        assertTrue(workspace.radixorStemCapacity() >= 32);
        assertEquals(4, workspace.alternativeCapacity());
        assertTrue(workspace.alternativeByteCapacity() >= 128);
    }

    @Test
    void oversizedStemFailsClosedWithoutAllocationFallback() {
        final FrequencyTrie<String> trie = trieBuilder()
                .put("abc", patch("abc", "abcdef"), 1)
                .build();

        assertThrows(IllegalArgumentException.class, () -> analyze("abc", new RadixorStemFilter(trie, DIRECTION, 3, 4)));
    }

    private static FrequencyTrie.Builder<String> trieBuilder() {
        return new FrequencyTrie.Builder<>(String[]::new, ReductionMode.MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS);
    }

    private static String patch(final String source, final String target) {
        return PatchCommandEncoder.builder()
                .traversalDirection(DIRECTION)
                .build()
                .encode(source, target);
    }

    private static List<TokenRecord> analyze(final String term, final RadixorStemFilter filter) {
        final AnalyzerTokenWorkspace workspace = workspaceWithTerm(term);
        final CapturingSink sink = new CapturingSink();

        filter.apply(workspace);
        workspace.emitRadixorOrOriginal(
                sink,
                7,
                ANALYZER_ID,
                5,
                TokenZoneKind.FIELD_VALUE,
                1.0f,
                11,
                0.5f,
                0.5f);
        return sink.tokens;
    }

    private static AnalyzerTokenWorkspace workspaceWithTerm(final String term) {
        final AnalyzerTokenWorkspace workspace = new AnalyzerTokenWorkspace(16);
        int index = 0;
        while (index < term.length()) {
            final int codePoint = term.codePointAt(index);
            workspace.appendUtf8(codePoint, 64);
            index += Character.charCount(codePoint);
        }
        return workspace;
    }

    private static void assertToken(
            final TokenRecord token,
            final String term,
            final AnalyzedTermKind termKind,
            final int alternativeIndex,
            final int alternativeCount,
            final float effectiveWeight) {
        assertEquals(term, token.term());
        assertEquals(termKind, token.termKind());
        assertEquals(alternativeIndex, token.alternativeIndex());
        assertEquals(alternativeCount, token.alternativeCount());
        assertEquals(effectiveWeight, token.effectiveWeight());
    }

    private static List<String> terms(final List<TokenRecord> tokens) {
        final ArrayList<String> terms = new ArrayList<>(tokens.size());
        for (TokenRecord token : tokens) {
            terms.add(token.term());
        }
        return terms;
    }

    private static List<Integer> alternativeIndexes(final List<TokenRecord> tokens) {
        final ArrayList<Integer> indexes = new ArrayList<>(tokens.size());
        for (TokenRecord token : tokens) {
            indexes.add(Integer.valueOf(token.alternativeIndex()));
        }
        return indexes;
    }

    private static List<Integer> positions(final List<TokenRecord> tokens) {
        final ArrayList<Integer> positions = new ArrayList<>(tokens.size());
        for (TokenRecord token : tokens) {
            positions.add(Integer.valueOf(token.position()));
        }
        return positions;
    }

    private static List<Integer> sourceTokenOrdinals(final List<TokenRecord> tokens) {
        final ArrayList<Integer> ordinals = new ArrayList<>(tokens.size());
        for (TokenRecord token : tokens) {
            ordinals.add(Integer.valueOf(token.sourceTokenOrdinal()));
        }
        return ordinals;
    }

    private record TokenRecord(
            String term,
            AnalyzedTermKind termKind,
            float effectiveWeight,
            int sourceTokenOrdinal,
            int position,
            int positionLength,
            TokenZoneKind zoneKind,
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
            this.tokens.add(new TokenRecord(
                    new String(canonicalNormalizedTermBytes, offset, length, StandardCharsets.UTF_8),
                    termKind,
                    effectiveWeight,
                    sourceTokenOrdinal,
                    position,
                    positionLength,
                    zoneKind,
                    alternativeIndex,
                    alternativeCount));
        }
    }
}

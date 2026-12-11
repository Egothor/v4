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

package org.egothor.kernel.api.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.junit.jupiter.api.Test;

final class QueryStringSearchApiTest {

    @Test
    void defaultQueryStringOptionsAreStrictAndDoNotInventDefaultField() {
        final SearchOptions options = SearchOptions.defaults();

        assertFalse(options.queryStringOptions().hasDefaultFieldName());
        assertFalse(options.queryStringOptions().recoveredParseExecutionEnabled());
        assertEquals(PhraseProximityOptions.defaults(), options.phraseProximityOptions());
        assertEquals(ScoringOptions.defaults(), options.scoringOptions());
        assertEquals(SearchWindow.first(SearchWindow.DEFAULT_MAX_HITS), options.window());
    }

    @Test
    void defaultScoringOptionsSelectBm25Contract() {
        final ScoringOptions defaults = ScoringOptions.defaults();

        assertEquals(ScoringModel.BM25, defaults.model());
        assertEquals(ScoringOptions.DEFAULT_BM25_K1, defaults.bm25K1());
        assertEquals(ScoringOptions.DEFAULT_BM25_B, defaults.bm25B());
        assertEquals(defaults, ScoringOptions.bm25(1.2D, 0.75D));
    }

    @Test
    void scoringOptionsRepresentOptionalModels() {
        final ScoringOptions tfIdf = ScoringOptions.tfIdf();
        final ScoringOptions booleanFilter = ScoringOptions.booleanFilter();

        assertEquals(ScoringModel.TF_IDF, tfIdf.model());
        assertEquals(ScoringModel.BOOLEAN_FILTER, booleanFilter.model());
        assertEquals(ScoringOptions.DEFAULT_BM25_K1, tfIdf.bm25K1());
        assertEquals(ScoringOptions.DEFAULT_BM25_B, booleanFilter.bm25B());
        assertEquals(ScoringModel.TF_IDF, ScoringOptions.defaults()
                .withModel(ScoringModel.TF_IDF)
                .model());
    }

    @Test
    void scoringOptionsRejectInvalidBm25Parameters() {
        assertThrows(NullPointerException.class, () -> new ScoringOptions(null, 1.2D, 0.75D));
        assertThrows(IllegalArgumentException.class, () -> ScoringOptions.bm25(0.0D, 0.75D));
        assertThrows(IllegalArgumentException.class, () -> ScoringOptions.bm25(-0.1D, 0.75D));
        assertThrows(IllegalArgumentException.class, () -> ScoringOptions.bm25(Double.NaN, 0.75D));
        assertThrows(IllegalArgumentException.class, () -> ScoringOptions.bm25(Double.POSITIVE_INFINITY, 0.75D));
        assertThrows(IllegalArgumentException.class, () -> ScoringOptions.bm25(1.2D, -0.1D));
        assertThrows(IllegalArgumentException.class, () -> ScoringOptions.bm25(1.2D, 1.1D));
        assertThrows(IllegalArgumentException.class, () -> ScoringOptions.bm25(1.2D, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> ScoringOptions.bm25(1.2D, Double.NEGATIVE_INFINITY));
    }

    @Test
    void queryStringOptionsConfigureDefaultFieldAndRecoveryExplicitly() {
        final QueryStringSearchOptions strict = QueryStringSearchOptions.strictDefaultField("_default");
        final QueryStringSearchOptions recovering = strict.withRecoveredParseExecutionEnabled(true);

        assertEquals("_default", strict.defaultFieldName());
        assertFalse(strict.recoveredParseExecutionEnabled());
        assertEquals("_default", recovering.defaultFieldName());
        assertTrue(recovering.recoveredParseExecutionEnabled());
        assertEquals(recovering, QueryStringSearchOptions.recoveringDefaultField("_default"));
    }

    @Test
    void phraseProximityOptionsExposeBoundedSoftLimits() {
        final PhraseProximityOptions defaults = PhraseProximityOptions.defaults();

        assertEquals(16, defaults.maxPhraseProximityClausesPerQuery());
        assertEquals(64, defaults.maxRetainedPhraseProximityTermsPerQuery());
        assertEquals(16, defaults.maxRetainedTermsPerPhrase());
        assertEquals(262_144, defaults.maxDecodedPositionsPerQuery());
        assertEquals(65_536, defaults.maxVerifiedCandidatesPerQuery());
        assertEquals(256, defaults.maxProximityDistance());
        assertEquals(64, defaults.maxPhraseProximityDiagnosticsPerQuery());
        assertEquals(128, defaults.positionWindowSize());
        assertEquals(0, defaults.withMaxProximityDistance(0).maxProximityDistance());
        assertEquals(32, defaults.withMaxPhraseProximityDiagnosticsPerQuery(32)
                .maxPhraseProximityDiagnosticsPerQuery());
        assertEquals(256, defaults.withPositionWindowSize(256).positionWindowSize());
    }

    @Test
    void phraseProximityOptionsRejectInvalidSoftLimits() {
        final PhraseProximityOptions defaults = PhraseProximityOptions.defaults();

        assertThrows(IllegalArgumentException.class, () -> new PhraseProximityOptions(
                0,
                defaults.maxRetainedPhraseProximityTermsPerQuery(),
                defaults.maxRetainedTermsPerPhrase(),
                defaults.maxDecodedPositionsPerQuery(),
                defaults.maxVerifiedCandidatesPerQuery(),
                defaults.maxProximityDistance(),
                defaults.maxPhraseProximityDiagnosticsPerQuery(),
                defaults.positionWindowSize()));
        assertThrows(IllegalArgumentException.class, () -> defaults.withMaxProximityDistance(-1));
        assertThrows(IllegalArgumentException.class, () -> defaults.withMaxProximityDistance(
                PhraseProximityOptions.HARD_MAX_PROXIMITY_DISTANCE + 1));
        assertThrows(IllegalArgumentException.class, () -> defaults.withPositionWindowSize(
                PhraseProximityOptions.HARD_MAX_POSITION_WINDOW_SIZE + 1));
    }

    @Test
    void searchOptionsCarryPhraseProximityOptionsWithoutBreakingG7Constructors() {
        final PrefixExpansionOptions prefixOptions = PrefixExpansionOptions.firstN(4);
        final QueryStringSearchOptions queryOptions = QueryStringSearchOptions.strictDefaultField("_default");
        final SearchOptions legacy = new SearchOptions(prefixOptions, queryOptions);
        final PhraseProximityOptions phraseOptions = PhraseProximityOptions.defaults()
                .withMaxProximityDistance(0);
        final SearchOptions g8Legacy = new SearchOptions(prefixOptions, queryOptions, phraseOptions);
        final SearchOptions updated = legacy.withPhraseProximityOptions(phraseOptions);
        final ScoringOptions scoringOptions = ScoringOptions.tfIdf();
        final SearchOptions scoringUpdated = updated.withScoringOptions(scoringOptions);
        final SearchOptions skipUpdated = new SearchOptions(
                prefixOptions,
                queryOptions,
                phraseOptions,
                scoringOptions,
                SkipUsagePolicy.DISABLED);
        final SearchWindow window = SearchWindow.of(11, 10);
        final SearchOptions windowUpdated = scoringUpdated.withWindow(window);

        assertEquals(prefixOptions, legacy.prefixExpansionOptions());
        assertEquals(queryOptions, legacy.queryStringOptions());
        assertEquals(PhraseProximityOptions.defaults(), legacy.phraseProximityOptions());
        assertEquals(ScoringOptions.defaults(), legacy.scoringOptions());
        assertEquals(prefixOptions, updated.prefixExpansionOptions());
        assertEquals(queryOptions, updated.queryStringOptions());
        assertEquals(phraseOptions, updated.phraseProximityOptions());
        assertEquals(ScoringOptions.defaults(), updated.scoringOptions());
        assertEquals(prefixOptions, g8Legacy.prefixExpansionOptions());
        assertEquals(queryOptions, g8Legacy.queryStringOptions());
        assertEquals(phraseOptions, g8Legacy.phraseProximityOptions());
        assertEquals(ScoringOptions.defaults(), g8Legacy.scoringOptions());
        assertEquals(prefixOptions, scoringUpdated.prefixExpansionOptions());
        assertEquals(queryOptions, scoringUpdated.queryStringOptions());
        assertEquals(phraseOptions, scoringUpdated.phraseProximityOptions());
        assertEquals(scoringOptions, scoringUpdated.scoringOptions());
        assertEquals(SkipUsagePolicy.DISABLED, skipUpdated.skipUsagePolicy());
        assertEquals(SearchWindow.first(SearchWindow.DEFAULT_MAX_HITS), skipUpdated.window());
        assertEquals(window, windowUpdated.window());
        assertEquals(scoringOptions, windowUpdated.scoringOptions());
        assertThrows(NullPointerException.class, () -> legacy.withPhraseProximityOptions(null));
        assertThrows(NullPointerException.class, () -> legacy.withScoringOptions(null));
        assertThrows(NullPointerException.class, () -> legacy.withWindow(null));
    }

    @Test
    void phraseProximityDiagnosticCodesAreStablePublicApi() {
        assertEquals(
                SearchQueryDiagnosticCode.PHRASE_PROXIMITY_NON_POSITIONAL_FIELD,
                SearchQueryDiagnosticCode.valueOf("PHRASE_PROXIMITY_NON_POSITIONAL_FIELD"));
        assertEquals(
                SearchQueryDiagnosticCode.PROXIMITY_DISTANCE_OUT_OF_RANGE,
                SearchQueryDiagnosticCode.valueOf("PROXIMITY_DISTANCE_OUT_OF_RANGE"));
        assertEquals(
                SearchQueryDiagnosticCode.POSITION_LIMIT_EXCEEDED,
                SearchQueryDiagnosticCode.valueOf("POSITION_LIMIT_EXCEEDED"));
        assertEquals(
                SearchQueryDiagnosticCode.PHRASE_PROXIMITY_POSITION_LENGTH_UNSUPPORTED,
                SearchQueryDiagnosticCode.valueOf("PHRASE_PROXIMITY_POSITION_LENGTH_UNSUPPORTED"));
    }

    @Test
    void scoringDiagnosticCodesAreStablePublicApi() {
        assertEquals(
                SearchQueryDiagnosticCode.SCORING_TERM_STATISTICS_UNAVAILABLE,
                SearchQueryDiagnosticCode.valueOf("SCORING_TERM_STATISTICS_UNAVAILABLE"));
        assertEquals(
                SearchQueryDiagnosticCode.SCORING_FIELD_STATISTICS_UNAVAILABLE,
                SearchQueryDiagnosticCode.valueOf("SCORING_FIELD_STATISTICS_UNAVAILABLE"));
        assertEquals(
                SearchQueryDiagnosticCode.SCORING_FIELD_LENGTH_UNAVAILABLE,
                SearchQueryDiagnosticCode.valueOf("SCORING_FIELD_LENGTH_UNAVAILABLE"));
        assertEquals(
                SearchQueryDiagnosticCode.SCORING_AVERAGE_FIELD_LENGTH_UNAVAILABLE,
                SearchQueryDiagnosticCode.valueOf("SCORING_AVERAGE_FIELD_LENGTH_UNAVAILABLE"));
        assertEquals(
                SearchQueryDiagnosticCode.SCORING_STATISTICS_INVALID,
                SearchQueryDiagnosticCode.valueOf("SCORING_STATISTICS_INVALID"));
        assertEquals(
                SearchQueryDiagnosticCode.SCORING_PARAMETERS_INVALID,
                SearchQueryDiagnosticCode.valueOf("SCORING_PARAMETERS_INVALID"));
        assertEquals(
                SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE,
                SearchQueryDiagnosticCode.valueOf("SCORING_RESULT_NON_FINITE"));
        assertEquals(
                SearchQueryDiagnosticCode.SCORING_MODEL_UNSUPPORTED,
                SearchQueryDiagnosticCode.valueOf("SCORING_MODEL_UNSUPPORTED"));
        assertEquals(
                SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE,
                SearchQueryDiagnosticCode.valueOf("PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE"));
        assertEquals(
                SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE,
                SearchQueryDiagnosticCode.valueOf("PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE"));
        assertEquals(
                SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED,
                SearchQueryDiagnosticCode.valueOf("PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED"));
    }

    @Test
    void searchHitScoreUsesDoubleAndRejectsOnlyNan() {
        final SearchHit infinite = new SearchHit(
                1L,
                2,
                -1L,
                Double.POSITIVE_INFINITY,
                null,
                DocumentMetadata.utf8("doc"));

        assertEquals(Double.POSITIVE_INFINITY, infinite.score());
        assertThrows(IllegalArgumentException.class, () -> new SearchHit(
                1L,
                2,
                -1L,
                Double.NaN,
                null,
                DocumentMetadata.utf8("doc")));
    }

    @Test
    void searchResultCarriesTotalHitRelationMetadata() {
        final SearchResult legacy = new SearchResult(List.of(), 0L);
        final SearchResult exact = new SearchResult(List.of(), 0L, TotalHitRelation.EXACT);
        final SearchQueryDiagnostic diagnostic = new SearchQueryDiagnostic(
                SearchQueryDiagnosticCode.EXECUTION_FAILURE,
                SearchQueryDiagnosticSeverity.ERROR,
                0,
                1,
                "execution failed");
        final SearchDiagnostics diagnostics = new SearchDiagnostics(List.of(), List.of(diagnostic));
        final SearchResult diagnosticLegacy = new SearchResult(List.of(), 0L, diagnostics);
        final SearchResult estimated = new SearchResult(
                List.of(),
                0L,
                TotalHitRelation.ESTIMATED,
                SearchDiagnostics.empty());

        assertEquals(TotalHitRelation.UNKNOWN, legacy.totalHitRelation());
        assertEquals(TotalHitRelation.EXACT, exact.totalHitRelation());
        assertEquals(TotalHitRelation.UNKNOWN, diagnosticLegacy.totalHitRelation());
        assertEquals(diagnostics, diagnosticLegacy.diagnostics());
        assertEquals(TotalHitRelation.ESTIMATED, estimated.totalHitRelation());
        assertThrows(NullPointerException.class, () -> new SearchResult(
                List.of(),
                0L,
                null,
                SearchDiagnostics.empty()));
    }

    @Test
    void queryDiagnosticsAreCopiedAndExposedBesidePrefixDiagnostics() {
        final SearchQueryDiagnostic diagnostic = new SearchQueryDiagnostic(
                SearchQueryDiagnosticCode.OR_BRANCH_WITHOUT_POSITIVE_ANCHOR,
                SearchQueryDiagnosticSeverity.ERROR,
                0,
                3,
                "OR branch requires a positive anchor.");
        final SearchDiagnostics diagnostics = new SearchDiagnostics(List.of(), List.of(diagnostic));

        assertFalse(diagnostics.isEmpty());
        assertEquals(List.of(diagnostic), diagnostics.queryDiagnostics());
        assertThrows(UnsupportedOperationException.class, () -> diagnostics.queryDiagnostics().add(diagnostic));
    }

    @Test
    void rejectsInvalidQueryStringOptionAndDiagnosticInputs() {
        assertThrows(IllegalArgumentException.class, () -> QueryStringSearchOptions.strictDefaultField(""));
        assertThrows(IllegalArgumentException.class, () -> new QueryStringSearchOptions(" ", false));
        assertThrows(IllegalArgumentException.class, () -> new SearchQueryDiagnostic(
                SearchQueryDiagnosticCode.PARSER_FAILURE,
                SearchQueryDiagnosticSeverity.ERROR,
                2,
                1,
                "bad span"));
        assertThrows(IllegalArgumentException.class, () -> new SearchQueryDiagnostic(
                SearchQueryDiagnosticCode.PARSER_FAILURE,
                SearchQueryDiagnosticSeverity.ERROR,
                0,
                0,
                ""));
    }
}

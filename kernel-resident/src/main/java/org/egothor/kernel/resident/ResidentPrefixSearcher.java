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

package org.egothor.kernel.resident;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosurePolicy;
import org.egothor.kernel.api.query.PrefixAcceptedTermDisclosureStatus;
import org.egothor.kernel.api.query.PrefixExpandedTerm;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionDegradedExecutionPolicy;
import org.egothor.kernel.api.query.PrefixExpansionDiagnostics;
import org.egothor.kernel.api.query.PrefixExpansionFailureReason;
import org.egothor.kernel.api.query.PrefixExpansionOptions;
import org.egothor.kernel.api.query.PrefixExpansionStrategy;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchQueryDiagnostic;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.query.SearchQueryDiagnosticSeverity;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchWindow;
import org.egothor.kernel.api.query.SkipUsagePolicy;
import org.egothor.kernel.api.query.TotalHitRelation;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.query.execution.ExactBooleanExecutionHit;
import org.egothor.kernel.query.execution.ExactBooleanExecutionResult;
import org.egothor.kernel.query.execution.ExactBooleanExecutionStatus;
import org.egothor.kernel.query.execution.ExecutionBarrel;
import org.egothor.kernel.query.execution.ExecutionSnapshot;
import org.egothor.kernel.query.execution.PrefixExpansionRequest;
import org.egothor.kernel.query.execution.PrefixExpansionResult;
import org.egothor.kernel.query.execution.PrefixScoringExecutor;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentLocalLexiconBinding;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentLocalLexiconPlanResult;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentLocalLexiconSource;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidenceCursor;

/**
 * Executes root {@link PrefixQuery} requests over one pinned resident manifest snapshot.
 *
 * <p>The implementation expands terms from barrel-local lexicon sources, enforces the global
 * unique expanded-term hard limit before opening posting cursors, and executes accepted terms
 * through numeric {@code FieldTermKey} lookup in each participating barrel posting dictionary.
 * Resident {@code WildcardQuery} trailing-prefix sugar is translated before this searcher is
 * entered. The class records query-scoped public diagnostics and supports explicit degraded
 * omission of eligible query-time unavailable local lexicon barrels. Accepted terms are scored
 * through the G9 scalar prefix execution path so independent expanded-term scoring and
 * merged-frequency prefix scoring remain distinct under non-linear scorers such as BM25. The
 * searcher does not implement general wildcard semantics or persistent format changes.</p>
 */
final class ResidentPrefixSearcher {

    /**
     * Resident B8d2 hard maximum for globally unique expanded prefix terms.
     */
    static final int HARD_MAX_EXPANDED_TERMS = 1024;

    private final PrefixScoringExecutor prefixScoringExecutor;

    private final java.util.function.Function<ResidentIndexedBarrel, ResidentLocalLexiconCursor> openResidentCursor;

    ResidentPrefixSearcher(final int batchSize) {
        this(batchSize, barrel -> ResidentCanonicalTermEvidenceCursor.open(barrel.postingIndex()));
    }

    ResidentPrefixSearcher(final int batchSize,
            final java.util.function.Function<ResidentIndexedBarrel, ResidentLocalLexiconCursor> openResidentCursor) {
        this.openResidentCursor = Objects.requireNonNull(openResidentCursor, "openResidentCursor");
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batchSize must be positive: " + batchSize);
        }
        this.prefixScoringExecutor = new PrefixScoringExecutor();
    }

    SearchResult search(
            final SearchRequest request,
            final ResidentReaderSnapshot snapshot,
            final PrefixExpansionClauseKind clauseKind) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(clauseKind, "clauseKind");
        if (!(request.query() instanceof PrefixQuery prefixQuery)) {
            throw new UnsupportedQueryException("Resident prefix search supports only PrefixQuery roots.");
        }
        return search(
                prefixQuery,
                request.rankingHitLimit(),
                snapshot.state(),
                request.options().prefixExpansionOptions(),
                request.options().scoringOptions(),
                request.options().skipUsagePolicy(),
                request.window(),
                clauseKind,
                HARD_MAX_EXPANDED_TERMS);
    }

    SearchResult searchFirstN(
            final PrefixQuery query,
            final int topK,
            final ResidentManifestState state,
            final int firstN,
            final int hardMaxExpandedTerms) {
        if (firstN <= 0) {
            throw new UnsupportedQueryException("PrefixQuery FIRST_N expansion limit must be positive.");
        }
        return search(
                query,
                topK,
                state,
                PrefixExpansionOptions.firstN(firstN),
                ScoringOptions.defaults(),
                SkipUsagePolicy.ENABLED_AUTO,
                SearchWindow.first(topK),
                PrefixExpansionClauseKind.PREFIX_QUERY,
                hardMaxExpandedTerms);
    }

    SearchResult searchGlobalIdfTopN(
            final PrefixQuery query,
            final int topK,
            final ResidentManifestState state,
            final int topN,
            final int hardMaxExpandedTerms) {
        if (topN <= 0) {
            throw new UnsupportedQueryException("PrefixQuery GLOBAL_IDF_TOP_N expansion limit must be positive.");
        }
        return search(
                query,
                topK,
                state,
                PrefixExpansionOptions.globalIdfTopN(topN),
                ScoringOptions.defaults(),
                SkipUsagePolicy.ENABLED_AUTO,
                SearchWindow.first(topK),
                PrefixExpansionClauseKind.PREFIX_QUERY,
                hardMaxExpandedTerms);
    }

    SearchResult searchComplete(
            final PrefixQuery query,
            final int topK,
            final ResidentManifestState state,
            final int hardMaxExpandedTerms) {
        return search(
                query,
                topK,
                state,
                PrefixExpansionOptions.defaults(),
                ScoringOptions.defaults(),
                SkipUsagePolicy.ENABLED_AUTO,
                SearchWindow.first(topK),
                PrefixExpansionClauseKind.PREFIX_QUERY,
                hardMaxExpandedTerms);
    }

    PrefixExpansionResult expandOnly(
            final PrefixExpansionRequest request,
            final ResidentManifestState state) {
        return expandOnly(request, state, HARD_MAX_EXPANDED_TERMS);
    }

    PrefixExpansionResult expandOnly(
            final PrefixExpansionRequest request,
            final ResidentManifestState state,
            final int hardMaxExpandedTerms) {
        return expandOnly(request, state, hardMaxExpandedTerms, null);
    }

    PrefixExpansionResult expandOnly(final PrefixExpansionRequest request, final ResidentManifestState state,
            final Object capability) {
        return expandOnly(request, state, HARD_MAX_EXPANDED_TERMS, capability);
    }

    private PrefixExpansionResult expandOnly(final PrefixExpansionRequest request, final ResidentManifestState state,
            final int hardMaxExpandedTerms, final Object capability) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(state, "state");
        if (hardMaxExpandedTerms <= 0) {
            throw new IllegalArgumentException("hardMaxExpandedTerms must be positive: " + hardMaxExpandedTerms);
        }
        final PrefixQuery query = new PrefixQuery(request.fieldId(), request.normalizedPrefix());
        final PrefixExpansionOptions options = request.options();
        final PrefixExpansionClauseKind clauseKind = request.clauseKind();
        try {
            validateOptionLimit(options, hardMaxExpandedTerms, query, state, clauseKind);
            final PrefixDiagnosticsBuilder diagnostics = new PrefixDiagnosticsBuilder(
                    clauseKind,
                    query.fieldId(),
                    query.normalizedPrefix(),
                    options,
                    state.barrels().size());
            final SchemaResolution schema = resolveSchema(state.schemaSnapshot(), query.fieldId());
            if (schema.status != ResidentPrefixExpansionStatus.SUCCESS) {
                diagnostics.failureReason = failureReason(schema.status);
                return portFailure(query, options, state, diagnostics);
            }
            if (!schema.analyzerId.equals(request.analyzerId())) {
                diagnostics.failureReason = PrefixExpansionFailureReason.UNSUPPORTED_FIELD;
                return portFailure(query, options, state, diagnostics);
            }
            final int acceptedLimit = acceptedLimit(options, hardMaxExpandedTerms);
            final ExpansionSet expansions = new ExpansionSet(
                    query.fieldId(),
                    query.normalizedPrefix(),
                    acceptedLimit,
                    hardMaxExpandedTerms,
                    options.strategy() == PrefixExpansionStrategy.COMPLETE,
                    capability != null,
                    state.barrels().size(),
                    diagnostics);
            collectExpandedTerms(state, schema.analyzerId, expansions, options);
            return portSuccess(options, expansions, diagnostics.result(expansions), capability, state);
        } catch (final UnsupportedQueryException | CorruptBarrelException exception) {
            return portExceptionFailure(query, options, state, exception);
        }
    }

    private SearchResult search(
            final PrefixQuery query,
            final int topK,
            final ResidentManifestState state,
            final PrefixExpansionOptions options,
            final ScoringOptions scoringOptions,
            final SkipUsagePolicy skipUsagePolicy,
            final SearchWindow window,
            final PrefixExpansionClauseKind clauseKind,
            final int hardMaxExpandedTerms) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(scoringOptions, "scoringOptions");
        Objects.requireNonNull(skipUsagePolicy, "skipUsagePolicy");
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(clauseKind, "clauseKind");
        if (topK <= 0) {
            throw new IllegalArgumentException("topK must be positive: " + topK);
        }
        if (hardMaxExpandedTerms <= 0) {
            throw new IllegalArgumentException("hardMaxExpandedTerms must be positive: " + hardMaxExpandedTerms);
        }
        validateOptionLimit(options, hardMaxExpandedTerms, query, state, clauseKind);
        final byte[] normalizedPrefix = query.normalizedPrefix();
        final PrefixDiagnosticsBuilder diagnostics = new PrefixDiagnosticsBuilder(
                clauseKind,
                query.fieldId(),
                normalizedPrefix,
                options,
                state.barrels().size());
        final SchemaResolution schema = resolveSchema(state.schemaSnapshot(), query.fieldId());
        if (schema.status != ResidentPrefixExpansionStatus.SUCCESS) {
            diagnostics.failureReason = failureReason(schema.status);
            throw unsupportedFailure(
                    "PrefixQuery cannot be planned for the requested field.",
                    diagnostics,
                    options);
        }
        final int acceptedLimit = acceptedLimit(options, hardMaxExpandedTerms);
        final ExpansionSet expansions = new ExpansionSet(
                query.fieldId(),
                normalizedPrefix,
                acceptedLimit,
                hardMaxExpandedTerms,
                options.strategy() == PrefixExpansionStrategy.COMPLETE,
                true,
                state.barrels().size(),
                diagnostics);
        collectExpandedTerms(state, schema.analyzerId, expansions, options);
        if (expansions.acceptedCount() == 0) {
            diagnostics.acceptedTermCount = 0;
            return new SearchResult(List.of(), 0L, diagnostics.result(expansions));
        }
        final SearchDiagnostics prefixDiagnostics = diagnostics.result(expansions);
        final Object capability = new Object();
        final PrefixExpansionResult expansionResult = portSuccess(options, expansions, prefixDiagnostics, capability, state);
        final ExactBooleanExecutionResult executionResult = this.prefixScoringExecutor.execute(
                residentSnapshot(state.readers(), skipUsagePolicy, capability),
                expansionResult,
                topK,
                window.zeroBasedStartIndex(),
                scoringOptions);
        if (executionResult.status() != ExactBooleanExecutionStatus.SUCCESS) {
            throw new UnsupportedQueryException(
                    "PrefixQuery failed closed during G9 scoring.",
                    diagnostics(prefixDiagnostics, executionFailureDiagnostic(executionResult.status())));
        }
        return materialize(
                executionResult,
                state.readers(),
                diagnostics(prefixDiagnostics, scoreDiagnostics(executionResult)));
    }

    private static PrefixExpansionResult portSuccess(
            final PrefixExpansionOptions options,
            final ExpansionSet expansions,
            final SearchDiagnostics diagnostics, final Object capability, final ResidentManifestState state) {
        final int acceptedCount = expansions.acceptedCount();
        final long[] hashHighs = new long[acceptedCount];
        final long[] hashLows = new long[acceptedCount];
        for (int index = 0; index < acceptedCount; index++) {
            hashHighs[index] = expansions.termHashHigh(index);
            hashLows[index] = expansions.termHashLow(index);
        }
        final PrefixExpansionResult result = PrefixExpansionResult.success(
                expansions.fieldId(),
                options.scoringMode(),
                acceptedCount,
                hashHighs,
                hashLows,
                expansions.executableBarrelsCopy(),
                diagnostics);
        return capability == null ? result : result.withBarrelCoverage(capability, expansions.rows(state));
    }

    private static ResidentPrefixExecutionSnapshot residentSnapshot(
            final List<BarrelReader> readers,
            final SkipUsagePolicy skipUsagePolicy, final Object capability) {
        final ResidentQueryExecutionBarrel[] barrels = new ResidentQueryExecutionBarrel[readers.size()];
        for (int index = 0; index < readers.size(); index++) {
            final BarrelReader reader = readers.get(index);
            if (!(reader instanceof ResidentBarrelReader residentReader)) {
                throw new UnsupportedQueryException(
                        "G9 prefix scoring requires resident readers with scoped scoring statistics.");
            }
            barrels[index] = new ResidentQueryExecutionBarrel(residentReader, skipUsagePolicy);
        }
        return new ResidentPrefixExecutionSnapshot(barrels, capability);
    }

    private static SearchResult materialize(
            final ExactBooleanExecutionResult result,
            final List<BarrelReader> readers,
            final SearchDiagnostics diagnostics) {
        final List<ExactBooleanExecutionHit> executionHits = result.hits();
        final ArrayList<SearchHit> hits = new ArrayList<>(executionHits.size());
        for (final ExactBooleanExecutionHit executionHit : executionHits) {
            final BarrelReader reader = readers.get(executionHit.barrelOrder());
            final int localDocId = executionHit.localDocId();
            DocumentKey key = null;
            if (reader.hasDocumentKey(localDocId)) {
                key = reader.documentKey(localDocId);
            }
            DocumentMetadata metadata = null;
            if (reader.hasDocumentMetadata(localDocId)) {
                metadata = reader.documentMetadata(localDocId);
            }
            hits.add(new SearchHit(executionHit.barrelId(), localDocId, -1L, executionHit.score(), key, metadata));
        }
        return new SearchResult(hits, result.totalHits(), TotalHitRelation.EXACT, diagnostics);
    }

    private static SearchDiagnostics diagnostics(
            final SearchDiagnostics prefixDiagnostics,
            final SearchQueryDiagnostic queryDiagnostic) {
        return diagnostics(prefixDiagnostics, queryDiagnostic == null ? List.of() : List.of(queryDiagnostic));
    }

    private static SearchDiagnostics diagnostics(
            final SearchDiagnostics prefixDiagnostics,
            final List<SearchQueryDiagnostic> queryDiagnostics) {
        if (prefixDiagnostics.prefixExpansions().isEmpty() && queryDiagnostics.isEmpty()) {
            return SearchDiagnostics.empty();
        }
        return new SearchDiagnostics(prefixDiagnostics.prefixExpansions(), queryDiagnostics);
    }

    private static List<SearchQueryDiagnostic> scoreDiagnostics(final ExactBooleanExecutionResult executionResult) {
        final ArrayList<SearchQueryDiagnostic> diagnostics = new ArrayList<>(4);
        if (executionResult.droppedNaNScoreCount() > 0L) {
            diagnostics.add(queryDiagnostic(
                    SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE,
                    SearchQueryDiagnosticSeverity.WARNING,
                    "G9 prefix scoring dropped one or more NaN scores before top-N collection."));
        }
        if (executionResult.positiveInfinityScoreCount() > 0L
                || executionResult.negativeInfinityScoreCount() > 0L) {
            diagnostics.add(queryDiagnostic(
                    SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE,
                    SearchQueryDiagnosticSeverity.WARNING,
                    "G9 prefix scoring accepted one or more infinite scores during top-N collection."));
        }
        if (executionResult.estimatedPrefixDocumentFrequencyCount() > 0L) {
            diagnostics.add(queryDiagnostic(
                    SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_ESTIMATED,
                    SearchQueryDiagnosticSeverity.WARNING,
                    "G9 prefix scoring used estimated merged-frequency document frequency."));
        }
        if (executionResult.estimatedPhraseProximityDocumentFrequencyCount() > 0L) {
            diagnostics.add(queryDiagnostic(
                    SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED,
                    SearchQueryDiagnosticSeverity.WARNING,
                    "G9 phrase/proximity scoring prepared a virtual term with estimated document frequency."));
        }
        return diagnostics;
    }

    private static SearchQueryDiagnostic executionFailureDiagnostic(final ExactBooleanExecutionStatus status) {
        final SearchQueryDiagnosticCode code = switch (status) {
            case SCORING_FIELD_STATISTICS_UNAVAILABLE -> SearchQueryDiagnosticCode.SCORING_FIELD_STATISTICS_UNAVAILABLE;
            case SCORING_TERM_STATISTICS_UNAVAILABLE -> SearchQueryDiagnosticCode.SCORING_TERM_STATISTICS_UNAVAILABLE;
            case SCORING_FIELD_LENGTH_UNAVAILABLE -> SearchQueryDiagnosticCode.SCORING_FIELD_LENGTH_UNAVAILABLE;
            case SCORING_STATISTICS_INVALID -> SearchQueryDiagnosticCode.SCORING_STATISTICS_INVALID;
            case SCORING_MODEL_UNSUPPORTED -> SearchQueryDiagnosticCode.SCORING_MODEL_UNSUPPORTED;
            case SCORING_RESULT_NON_FINITE -> SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE;
            case PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE ->
                    SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE;
            case PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE ->
                    SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE;
            case PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED ->
                    SearchQueryDiagnosticCode.PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED;
            case SUCCESS,
                    FIELD_LENGTH_UNAVAILABLE,
                    POSITIONAL_EVIDENCE_UNAVAILABLE,
                    POSITIONAL_EVIDENCE_MALFORMED,
                    POSITIONAL_ACCESS_FAILURE,
                    DECODED_POSITION_LIMIT_EXCEEDED,
                    VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                    UNSUPPORTED_POSITION_STATUS,
                    PHRASE_PROXIMITY_VERIFICATION_FAILED -> SearchQueryDiagnosticCode.EXECUTION_FAILURE;
        };
        final String message = switch (status) {
            case SCORING_FIELD_STATISTICS_UNAVAILABLE ->
                    "G9 prefix scoring failed because required field-level scoring statistics are unavailable.";
            case SCORING_TERM_STATISTICS_UNAVAILABLE ->
                    "G9 prefix scoring failed because required term-level scoring statistics are unavailable.";
            case SCORING_FIELD_LENGTH_UNAVAILABLE ->
                    "G9 prefix scoring failed because required field-length evidence is unavailable.";
            case SCORING_STATISTICS_INVALID ->
                    "G9 prefix scoring failed because scoring statistics are malformed or inconsistent.";
            case SCORING_MODEL_UNSUPPORTED ->
                    "G9 prefix scoring failed because the selected scoring model is unsupported.";
            case SCORING_RESULT_NON_FINITE -> "G9 prefix scoring produced an invalid NaN score.";
            case PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE ->
                    "G9 prefix scoring failed because merged-frequency document frequency could not be estimated safely.";
            case PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE ->
                    "G9 phrase/proximity scoring failed because virtual document frequency could not be estimated safely.";
            case PREFIX_SCORING_WITH_POSITIONAL_CLAUSES_UNSUPPORTED ->
                    "G9 mixed prefix and phrase/proximity scoring rejected an unsupported positional plan shape.";
            case SUCCESS,
                    FIELD_LENGTH_UNAVAILABLE,
                    POSITIONAL_EVIDENCE_UNAVAILABLE,
                    POSITIONAL_EVIDENCE_MALFORMED,
                    POSITIONAL_ACCESS_FAILURE,
                    DECODED_POSITION_LIMIT_EXCEEDED,
                    VERIFIED_CANDIDATE_LIMIT_EXCEEDED,
                    UNSUPPORTED_POSITION_STATUS,
                    PHRASE_PROXIMITY_VERIFICATION_FAILED -> "PrefixQuery execution failed closed.";
        };
        return queryDiagnostic(code, SearchQueryDiagnosticSeverity.ERROR, message);
    }

    private static SearchQueryDiagnostic queryDiagnostic(
            final SearchQueryDiagnosticCode code,
            final SearchQueryDiagnosticSeverity severity,
            final String message) {
        return new SearchQueryDiagnostic(code, severity, 0, 0, message);
    }

    private static PrefixExpansionResult portFailure(
            final PrefixQuery query,
            final PrefixExpansionOptions options,
            final ResidentManifestState state,
            final PrefixDiagnosticsBuilder diagnostics) {
        return PrefixExpansionResult.failure(
                query.fieldId(),
                options.scoringMode(),
                state.barrels().size(),
                diagnostics.resultWithoutTerms(),
                diagnostics.failureReason);
    }

    private static PrefixExpansionResult portExceptionFailure(
            final PrefixQuery query,
            final PrefixExpansionOptions options,
            final ResidentManifestState state,
            final RuntimeException exception) {
        PrefixExpansionFailureReason reason = diagnosticFailureReason(exception);
        if (reason == PrefixExpansionFailureReason.NONE) {
            reason = classifyFailure(exception);
        }
        return PrefixExpansionResult.failure(
                query.fieldId(),
                options.scoringMode(),
                state.barrels().size(),
                failureDiagnostics(exception),
                reason);
    }

    private static SearchDiagnostics failureDiagnostics(final RuntimeException exception) {
        if (exception instanceof UnsupportedQueryException unsupportedQueryException) {
            return unsupportedQueryException.diagnostics();
        }
        if (exception instanceof CorruptBarrelException corruptBarrelException) {
            return corruptBarrelException.diagnostics();
        }
        return SearchDiagnostics.empty();
    }

    private record ResidentPrefixExecutionSnapshot(ResidentQueryExecutionBarrel[] barrels, Object capability) implements ExecutionSnapshot {

        private ResidentPrefixExecutionSnapshot {
            barrels = Objects.requireNonNull(barrels, "barrels");
        }

        @Override
        public boolean acceptsPrefixCoverage(final PrefixExpansionResult result) {
            return result.hasCoverageFrom(this.capability);
        }

        @Override
        public int barrelCount() {
            return this.barrels.length;
        }

        @Override
        public ExecutionBarrel barrel(final int index) {
            return this.barrels[index];
        }
    }

    private static void validateOptionLimit(
            final PrefixExpansionOptions options,
            final int hardMaxExpandedTerms,
            final PrefixQuery query,
            final ResidentManifestState state,
            final PrefixExpansionClauseKind clauseKind) {
        if (options.strategy() != PrefixExpansionStrategy.COMPLETE
                && options.requestedExpansionLimit() > hardMaxExpandedTerms) {
            final PrefixDiagnosticsBuilder diagnostics = new PrefixDiagnosticsBuilder(
                    clauseKind,
                    query.fieldId(),
                    query.normalizedPrefix(),
                    options,
                    state.barrels().size());
            diagnostics.failureReason = PrefixExpansionFailureReason.INVALID_EXPANSION_LIMIT;
            throw new UnsupportedQueryException(
                    "PrefixQuery expansion limit exceeds the resident hard maximum.",
                    diagnostics.resultWithoutTerms());
        }
    }

    private static int acceptedLimit(final PrefixExpansionOptions options, final int hardMaxExpandedTerms) {
        if (options.strategy() == PrefixExpansionStrategy.COMPLETE) {
            return hardMaxExpandedTerms;
        }
        return options.requestedExpansionLimit();
    }

    private void collectExpandedTerms(
            final ResidentManifestState state,
            final AnalyzerId analyzerId,
            final ExpansionSet expansions,
            final PrefixExpansionOptions options) {
        if (options.strategy() == PrefixExpansionStrategy.FIRST_N) {
            collectOrderedExpandedTerms(state, analyzerId, expansions, null);
            return;
        }
        if (options.strategy() == PrefixExpansionStrategy.GLOBAL_IDF_TOP_N) {
            collectOrderedExpandedTerms(state, analyzerId, expansions,
                    new GlobalIdfTopNSelector(options.requestedExpansionLimit()));
            return;
        }
        collectCompleteExpandedTerms(state, analyzerId, expansions);
    }

    private void collectCompleteExpandedTerms(
            final ResidentManifestState state,
            final AnalyzerId analyzerId,
            final ExpansionSet expansions) {
        final List<ResidentPublishedBarrel> barrels = state.barrels();
        for (int barrelIndex = 0; barrelIndex < barrels.size(); barrelIndex++) {
            final ResidentIndexedBarrel indexedBarrel = barrels.get(barrelIndex).indexedBarrel();
            final ExpansionCheckpoint checkpoint = expansions.checkpoint();
            LexiconCursorHandle handle = null;
            boolean matchedInBarrel = false;
            try {
                handle = openLexiconCursor(indexedBarrel, expansions);
                try (ResidentLocalLexiconCursor cursor = handle.cursor()) {
                    if (!cursor.seekCeiling(
                            expansions.fieldId(),
                            analyzerId,
                            expansions.normalizedPrefix(),
                            0,
                            expansions.normalizedPrefixLength())) {
                        expansions.recordUsableLexiconBarrel();
                        continue;
                    }
                    while (cursor.isValid()
                            && cursor.currentTermHasPrefix(
                                    expansions.normalizedPrefix(),
                                    0,
                                    expansions.normalizedPrefixLength())) {
                        validateCurrentPostingCount(cursor);
                        expansions.observe(barrelIndex, cursor);
                        matchedInBarrel = true;
                        if (!cursor.next()) {
                            break;
                        }
                    }
                    expansions.recordUsableLexiconBarrel();
                }
                if (matchedInBarrel) {
                    expansions.markExecutableBarrel(barrelIndex);
                }
            } catch (final IOException exception) {
                expansions.rollback(checkpoint);
                handleLexiconFailure(localLexiconReadFailure(exception), expansions, handle);
            } catch (final LexiconSourceFailure exception) {
                expansions.rollback(checkpoint);
                handleLexiconFailure(exception.failure, expansions, exception.degradable);
            } catch (final IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
                expansions.rollback(checkpoint);
                handleLexiconFailure(localLexiconInconsistencyFailure(exception), expansions, handle);
            } catch (final CorruptBarrelException | UnsupportedQueryException exception) {
                expansions.rollback(checkpoint);
                handleLexiconFailure(exception, expansions, handle);
            }
        }
        expansions.diagnostics().totalMatchedTermCount = expansions.acceptedCount();
        expansions.diagnostics().totalMatchedTermCountAvailable =
                expansions.diagnostics().ignoredDegradedBarrelCount == 0;
    }

    // A provider can fail before ownership transfers to the heap; close its cursor even for unchecked failures.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private void collectOrderedExpandedTerms(
            final ResidentManifestState state,
            final AnalyzerId analyzerId,
            final ExpansionSet expansions,
            final GlobalIdfTopNSelector selector) {
        final List<ResidentPublishedBarrel> barrels = state.barrels();
        final CursorMergeHeap cursorHeap = new CursorMergeHeap(
                barrels.size(),
                expansions.fieldId(),
                analyzerId,
                expansions.normalizedPrefix());
        final CandidateTerm candidate = new CandidateTerm(Math.max(16, expansions.normalizedPrefixLength()));
        try (cursorHeap) {
            for (int barrelIndex = 0; barrelIndex < barrels.size(); barrelIndex++) {
                final ResidentIndexedBarrel indexedBarrel = barrels.get(barrelIndex).indexedBarrel();
                LexiconCursorHandle handle = null;
                boolean closeHandleOnFailure = false;
                try {
                    handle = openLexiconCursor(indexedBarrel, expansions);
                    closeHandleOnFailure = true;
                    final ResidentLocalLexiconCursor cursor = handle.cursor();
                    if (cursor.seekCeiling(
                            expansions.fieldId(),
                            analyzerId,
                            expansions.normalizedPrefix(),
                            0,
                            expansions.normalizedPrefixLength())
                            && cursor.isValid()
                            && cursor.currentTermHasPrefix(
                                    expansions.normalizedPrefix(),
                                    0,
                                    expansions.normalizedPrefixLength())) {
                        cursorHeap.addCursor(barrelIndex, cursor);
                        closeHandleOnFailure = false;
                        expansions.markExecutableBarrel(barrelIndex);
                    } else {
                        closeHandleOnFailure = false;
                        cursor.close();
                    }
                    expansions.recordUsableLexiconBarrel();
                } catch (final IOException exception) {
                    final CorruptBarrelException failure = localLexiconReadFailure(exception);
                    closeUntransferredCursor(failure, handle, closeHandleOnFailure);
                    handleLexiconFailure(failure, expansions, handle);
                } catch (final LexiconSourceFailure exception) {
                    handleLexiconFailure(exception.failure, expansions, exception.degradable);
                } catch (final IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
                    final CorruptBarrelException failure = localLexiconInconsistencyFailure(exception);
                    closeUntransferredCursor(failure, handle, closeHandleOnFailure);
                    handleLexiconFailure(failure, expansions, handle);
                } catch (final CorruptBarrelException | UnsupportedQueryException exception) {
                    closeUntransferredCursor(exception, handle, closeHandleOnFailure);
                    handleLexiconFailure(exception, expansions, handle);
                } catch (final RuntimeException | Error failure) {
                    closeUntransferredCursor(failure, handle, closeHandleOnFailure);
                    throw failure;
                }
            }
            while (!cursorHeap.isEmpty()) {
                final int cursorIndex = cursorHeap.removeMinimum();
                candidate.copyFrom(cursorHeap, cursorIndex);
                candidate.globalPostingCount = Math.addExact(
                        candidate.globalPostingCount,
                        cursorHeap.postingCount(cursorIndex));
                final int firstNSlot = selector == null && expansions.acceptedCount < expansions.acceptedLimit
                        ? expansions.acceptedCount : -1;
                if (firstNSlot >= 0) {
                    expansions.associate(cursorIndex, firstNSlot);
                }
                cursorHeap.advanceCursor(cursorIndex);
                while (!cursorHeap.isEmpty() && cursorHeap.minimumMatches(candidate)) {
                    final int matchingCursorIndex = cursorHeap.removeMinimum();
                    candidate.globalPostingCount = Math.addExact(
                            candidate.globalPostingCount,
                            cursorHeap.postingCount(matchingCursorIndex));
                    if (firstNSlot >= 0) {
                        expansions.associate(matchingCursorIndex, firstNSlot);
                    }
                    cursorHeap.advanceCursor(matchingCursorIndex);
                }
                if (selector == null) {
                    expansions.addSelectedTerm(candidate.termHashHigh, candidate.termHashLow, candidate.bytes,
                            0, candidate.length);
                } else {
                    selector.offer(candidate.bytes, 0, candidate.length, candidate.termHashHigh,
                            candidate.termHashLow, candidate.globalPostingCount);
                }
            }
            expansions.diagnostics().totalMatchedTermCountAvailable =
                    expansions.diagnostics().ignoredDegradedBarrelCount == 0;
            if (selector == null) {
                expansions.diagnostics().totalMatchedTermCount = expansions.acceptedCount()
                        + expansions.diagnostics().prunedTermCount;
                return;
            }
            selector.sortBestFirst();
            for (int index = 0; index < selector.count(); index++) {
                expansions.addSelectedTerm(
                        selector.termHashHigh(index),
                        selector.termHashLow(index),
                        selector.termBytes(index),
                        0,
                        selector.termLength(index));
            }
            validateSelectedTermCollisions(state, analyzerId, expansions);
            expansions.diagnostics().totalMatchedTermCount = selector.offeredCount();
            expansions.diagnostics().prunedTermCount = selector.offeredCount() - selector.count();
            expansions.diagnostics().pruningOccurred = expansions.diagnostics().prunedTermCount > 0L;
        } catch (final IOException exception) {
            throw corruptFailure(
                    "PrefixQuery local lexicon source could not be read.",
                    exception,
                    expansions.diagnostics());
        } catch (final IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
            throw corruptFailure(
                    "PrefixQuery local lexicon source is not consistent with postings.",
                    exception,
                    expansions.diagnostics());

        }
    }

    private void validateSelectedTermCollisions(
            final ResidentManifestState state,
            final AnalyzerId analyzerId,
            final ExpansionSet expansions) {
        if (expansions.acceptedCount() == 0) {
            return;
        }
        final List<ResidentPublishedBarrel> barrels = state.barrels();
        for (int barrelIndex = 0; barrelIndex < barrels.size(); barrelIndex++) {
            if (!expansions.isExecutableBarrel(barrelIndex)) {
                continue;
            }
            final ResidentIndexedBarrel indexedBarrel = barrels.get(barrelIndex).indexedBarrel();
            try (ResidentLocalLexiconCursor cursor = openLexiconCursorForValidation(indexedBarrel)) {
                if (!cursor.seekCeiling(
                        expansions.fieldId(),
                        analyzerId,
                        expansions.normalizedPrefix(),
                        0,
                        expansions.normalizedPrefixLength())) {
                    continue;
                }
                while (cursor.isValid()
                        && cursor.currentTermHasPrefix(
                                expansions.normalizedPrefix(),
                                0,
                                expansions.normalizedPrefixLength())) {
                    validateCurrentPostingCount(cursor);
                    expansions.validateCandidateAgainstAccepted(barrelIndex, cursor);
                    if (!cursor.next()) {
                        break;
                    }
                }
            } catch (final IOException exception) {
                throw corruptFailure(
                        "PrefixQuery local lexicon source could not be read.",
                        exception,
                        expansions.diagnostics());
            } catch (final LexiconSourceFailure exception) {
                throw corruptFailure(
                        "PrefixQuery local lexicon source became unavailable during validation.",
                        exception,
                        expansions.diagnostics());
            } catch (final IllegalArgumentException | IllegalStateException | ArithmeticException exception) {
                throw corruptFailure(
                        "PrefixQuery local lexicon source is not consistent with postings.",
                        exception,
                        expansions.diagnostics());
            }
        }
    }

    private static int validateCurrentPostingCount(final ResidentLocalLexiconCursor cursor) {
        final int count = cursor.currentPostingCount();
        if (count <= 0) {
            throw new CorruptBarrelException(
                    "PrefixQuery local lexicon term has no exact posting dictionary entry.");
        }
        return count;
    }

    private record CursorOwner(ResidentLocalLexiconCursor[] cursors) implements AutoCloseable {
        // Relinquish ownership before invoking provider code so a failed close cannot be retried.
        @SuppressWarnings("PMD.NullAssignment")
        private ResidentLocalLexiconCursor take(final int index) {
            final ResidentLocalLexiconCursor cursor = this.cursors[index];
            this.cursors[index] = null;
            return cursor;
        }

        @Override
        @SuppressWarnings("PMD.AvoidCatchingGenericException") // Drain every cursor while retaining the first failure.
        public void close() throws IOException {
            Throwable failure = null;
            for (int i = 0; i < this.cursors.length; i++) {
                final ResidentLocalLexiconCursor cursor = take(i);
                if (cursor != null) {
                    try {
                        cursor.close();
                    } catch (final IOException | RuntimeException | Error exception) {
                        if (failure == null) {
                            failure = exception;
                        } else {
                            suppressDistinct(failure, exception);
                        }
                    }
                }
            }
            if (failure instanceof IOException io) {
                throw io;
            }
            if (failure instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (failure instanceof Error error) {
                throw error;
            }
        }
    }

    private LexiconCursorHandle openLexiconCursor(
            final ResidentIndexedBarrel indexedBarrel,
            final ExpansionSet expansions)
            throws IOException {
        final ResidentPersistentLocalLexiconBinding binding = indexedBarrel.persistentLocalLexiconBinding();
        if (binding != null) {
            final ResidentPersistentLocalLexiconSource mandatorySource = binding.mandatorySource();
            if (mandatorySource != null) {
                try {
                    return new LexiconCursorHandle(mandatorySource.openCursor(), false);
                } catch (final IOException exception) {
                    throw new LexiconSourceFailure(localLexiconReadFailure(exception), false);
                }
            }
            ResidentPlannerEventContract.validateNotDynamizationEvent(
                    ResidentPlannerEventOperation.LAZY_SIDECAR_MATERIALIZATION);
            final ResidentPersistentLocalLexiconPlanResult result = binding.ensureLazySource();
            if (!result.available()) {
                throw new LexiconSourceFailure(unavailableLazyLexicon(result.status()), true);
            }
            expansions.diagnostics().recordLazyStatus(result.status());
            return new LexiconCursorHandle(result.source().openCursor(), true);
        }
        final ResidentCanonicalTermEvidence evidence = indexedBarrel.postingIndex().canonicalTermEvidence();
        if (evidence.count() <= 0) {
            throw new LexiconSourceFailure(
                    new UnsupportedQueryException("PrefixQuery requires a usable local lexicon for every active barrel."),
                    true);
        }
        return new LexiconCursorHandle(this.openResidentCursor.apply(indexedBarrel), true);
    }

    private ResidentLocalLexiconCursor openLexiconCursorForValidation(final ResidentIndexedBarrel indexedBarrel)
            throws IOException {
        final ResidentPersistentLocalLexiconBinding binding = indexedBarrel.persistentLocalLexiconBinding();
        if (binding != null) {
            final ResidentPersistentLocalLexiconSource mandatorySource = binding.mandatorySource();
            if (mandatorySource != null) {
                try {
                    return mandatorySource.openCursor();
                } catch (final IOException exception) {
                    throw new LexiconSourceFailure(localLexiconReadFailure(exception), false);
                }
            }
            ResidentPlannerEventContract.validateNotDynamizationEvent(
                    ResidentPlannerEventOperation.LAZY_SIDECAR_MATERIALIZATION);
            final ResidentPersistentLocalLexiconPlanResult result = binding.ensureLazySource();
            if (!result.available()) {
                throw new LexiconSourceFailure(unavailableLazyLexicon(result.status()), true);
            }
            return result.source().openCursor();
        }
        final ResidentCanonicalTermEvidence evidence = indexedBarrel.postingIndex().canonicalTermEvidence();
        if (evidence.count() <= 0) {
            throw new LexiconSourceFailure(
                    new UnsupportedQueryException("PrefixQuery requires a usable local lexicon for every active barrel."),
                    true);
        }
        return this.openResidentCursor.apply(indexedBarrel);
    }

    private RuntimeException unavailableLazyLexicon(final ResidentPersistentLocalLexiconPlanResult.Status status) {
        return switch (status) {
            case UNAVAILABLE_NO_AUTHORITATIVE_EVIDENCE ->
                    new UnsupportedQueryException("PrefixQuery lazy local lexicon cannot be rebuilt from this barrel.");
            case UNAVAILABLE_CORRUPT_REBUILD_NOT_POSSIBLE, FAILED_MALFORMED_SOURCE_EVIDENCE ->
                    new CorruptBarrelException("PrefixQuery lazy local lexicon source is corrupt.");
            case FAILED_IO_OR_PUBLICATION ->
                    new CorruptBarrelException("PrefixQuery lazy local lexicon could not be materialized.");
            default -> new UnsupportedQueryException("PrefixQuery local lexicon source is unavailable: " + status.name());
        };
    }

    private static SchemaResolution resolveSchema(final SchemaSnapshot schemaSnapshot, final int fieldId) {
        final List<FieldDefinition> fields = schemaSnapshot.fields();
        FieldDefinition matchedField = null;
        int matches = 0;
        for (final FieldDefinition field : fields) {
            if (field.fieldId().value() == fieldId) {
                matchedField = field;
                matches++;
            }
        }
        if (matches == 0) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.FIELD_NOT_FOUND, null);
        }
        if (matches > 1) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.DUPLICATE_FIELD_ID, null);
        }
        final AnalyzerId analyzerId = matchedField.analyzerId();
        int analyzerMatches = 0;
        for (final AnalyzerProfileDescriptor analyzer : schemaSnapshot.analyzers()) {
            if (analyzer.analyzerId().equals(analyzerId)) {
                analyzerMatches++;
            }
        }
        if (analyzerMatches == 0) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.ANALYZER_NOT_FOUND, analyzerId);
        }
        if (analyzerMatches > 1) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.DUPLICATE_ANALYZER_ID, analyzerId);
        }
        if (!hasPrefixCapability(matchedField.capabilities())) {
            return new SchemaResolution(ResidentPrefixExpansionStatus.PREFIX_CAPABILITY_DISABLED, analyzerId);
        }
        return new SchemaResolution(ResidentPrefixExpansionStatus.SUCCESS, analyzerId);
    }

    private static boolean hasPrefixCapability(final List<FieldCapability> capabilities) {
        for (final FieldCapability capability : capabilities) {
            if (capability == FieldCapability.PREFIX_SEARCH) {
                return true;
            }
        }
        return false;
    }

    private static PrefixExpansionFailureReason failureReason(final ResidentPrefixExpansionStatus status) {
        return switch (status) {
            case FIELD_NOT_FOUND, DUPLICATE_FIELD_ID, ANALYZER_NOT_FOUND, DUPLICATE_ANALYZER_ID ->
                    PrefixExpansionFailureReason.UNSUPPORTED_FIELD;
            case PREFIX_CAPABILITY_DISABLED -> PrefixExpansionFailureReason.PREFIX_CAPABILITY_DISABLED;
            case LEXICON_SOURCE_MISSING -> PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON;
            case LEXICON_SOURCE_CORRUPT -> PrefixExpansionFailureReason.CORRUPT_REQUIRED_LEXICON;
            case LEXICON_SOURCE_UNSUPPORTED, LEXICON_SOURCE_UNAVAILABLE ->
                    PrefixExpansionFailureReason.LAZY_LEXICON_UNAVAILABLE;
            case LEXICON_IO_FAILURE -> PrefixExpansionFailureReason.LEXICON_IO_FAILURE;
            case HARD_LIMIT_EXCEEDED -> PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED;
            case SUCCESS -> PrefixExpansionFailureReason.NONE;
        };
    }

    private static CorruptBarrelException localLexiconReadFailure(final IOException exception) {
        return new CorruptBarrelException("PrefixQuery local lexicon source could not be read.", exception);
    }

    private static CorruptBarrelException localLexiconInconsistencyFailure(final RuntimeException exception) {
        return new CorruptBarrelException(
                "PrefixQuery local lexicon source is not consistent with postings.",
                exception);
    }

    private static UnsupportedQueryException unsupportedFailure(
            final String message,
            final PrefixDiagnosticsBuilder diagnostics,
            final PrefixExpansionOptions options) {
        if (options.diagnosticsEnabled()) {
            return new UnsupportedQueryException(message, diagnostics.resultWithoutTerms());
        }
        return new UnsupportedQueryException(message);
    }

    private static CorruptBarrelException corruptFailure(
            final String message,
            final Throwable cause,
            final PrefixDiagnosticsBuilder diagnostics) {
        diagnostics.failureReason = PrefixExpansionFailureReason.LEXICON_POSTING_DICTIONARY_INCONSISTENCY;
        return new CorruptBarrelException(message, cause, diagnostics.resultWithoutTerms());
    }

    private static void handleLexiconFailure(
            final RuntimeException exception,
            final ExpansionSet expansions,
            final LexiconCursorHandle handle) {
        handleLexiconFailure(exception, expansions, handle != null && handle.degradable());
    }

    // Throwable rejects self-suppression. Distinct failures can still compare equal.
    @SuppressWarnings("PMD.CompareObjectsWithEquals")
    private static void suppressDistinct(final Throwable primary, final Throwable secondary) {
        if (primary != secondary) {
            primary.addSuppressed(secondary);
        }
    }

    // Preserve the original provider failure even when closing its cursor throws an unchecked exception.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private static void closeUntransferredCursor(
            final Throwable exception,
            final LexiconCursorHandle handle,
            final boolean closeHandle) {
        if (!closeHandle || handle == null) {
            return;
        }
        try {
            handle.cursor().close();
        } catch (final IOException | RuntimeException | Error closeFailure) {
            suppressDistinct(exception, closeFailure);
        }
    }

    private static void handleLexiconFailure(
            final RuntimeException exception,
            final ExpansionSet expansions,
            final boolean degradable) {
        final PrefixDiagnosticsBuilder diagnostics = expansions.diagnostics();
        final PrefixExpansionFailureReason reason = classifyFailure(exception);
        if (diagnostics.degradedAllowed()
                && degradable
                && reason != PrefixExpansionFailureReason.STRICT_COLLISION_AMBIGUITY
                && reason != PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED
                && reason != PrefixExpansionFailureReason.INVALID_EXPANSION_LIMIT) {
            diagnostics.recordDegradedOmission(reason);
            return;
        }
        diagnostics.failureReason = reason;
        if (exception instanceof CorruptBarrelException) {
            throw new CorruptBarrelException(exception.getMessage(), exception, diagnostics.resultWithoutTerms());
        }
        if (exception instanceof UnsupportedQueryException) {
            throw new UnsupportedQueryException(exception.getMessage(), exception, diagnostics.resultWithoutTerms());
        }
        throw exception;
    }

    private static PrefixExpansionFailureReason classifyFailure(final RuntimeException exception) {
        final PrefixExpansionFailureReason diagnosticReason = diagnosticFailureReason(exception);
        if (diagnosticReason != PrefixExpansionFailureReason.NONE) {
            return diagnosticReason;
        }
        final String message = exception.getMessage();
        if (message != null && message.contains("same term hash")) {
            return PrefixExpansionFailureReason.STRICT_COLLISION_AMBIGUITY;
        }
        if (message != null && message.contains("inconsistent term hashes")) {
            return PrefixExpansionFailureReason.STRICT_COLLISION_AMBIGUITY;
        }
        if (exception instanceof CorruptBarrelException) {
            return PrefixExpansionFailureReason.CORRUPT_REQUIRED_LEXICON;
        }
        return PrefixExpansionFailureReason.MISSING_REQUIRED_LEXICON;
    }

    private static PrefixExpansionFailureReason diagnosticFailureReason(final RuntimeException exception) {
        final SearchDiagnostics diagnostics;
        if (exception instanceof UnsupportedQueryException) {
            diagnostics = ((UnsupportedQueryException) exception).diagnostics();
        } else if (exception instanceof CorruptBarrelException) {
            diagnostics = ((CorruptBarrelException) exception).diagnostics();
        } else {
            return PrefixExpansionFailureReason.NONE;
        }
        final List<PrefixExpansionDiagnostics> prefixExpansions = diagnostics.prefixExpansions();
        if (prefixExpansions.isEmpty()) {
            return PrefixExpansionFailureReason.NONE;
        }
        return prefixExpansions.get(0).failureReason();
    }

    private record SchemaResolution(ResidentPrefixExpansionStatus status, AnalyzerId analyzerId) {
    }

    private record LexiconCursorHandle(ResidentLocalLexiconCursor cursor, boolean degradable) {
    }

    private static final class LexiconSourceFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final RuntimeException failure;
        private final boolean degradable;

        private LexiconSourceFailure(final RuntimeException failure, final boolean degradable) {
            super(failure.getMessage(), failure);
            this.failure = failure;
            this.degradable = degradable;
        }
    }

    private static final class PrefixDiagnosticsBuilder {

        private final PrefixExpansionClauseKind clauseKind;
        private final int fieldId;
        private final byte[] normalizedPrefix;
        private final PrefixExpansionOptions options;
        private final int involvedBarrelCount;
        private int usableLexiconBarrelCount;
        private int missingLexiconBarrelCount;
        private int corruptLexiconBarrelCount;
        private int ignoredDegradedBarrelCount;
        private int lazyExistingReusedCount;
        private int lazyBuiltAndPublishedCount;
        private int lazyConcurrentWinnerReusedCount;
        private int lazyCachedReusedCount;
        private int acceptedTermCount;
        private long prunedTermCount;
        private long totalMatchedTermCount;
        private boolean totalMatchedTermCountAvailable;
        private boolean pruningOccurred;
        private boolean hardLimitReached;
        private PrefixExpansionFailureReason failureReason = PrefixExpansionFailureReason.NONE;

        private PrefixDiagnosticsBuilder(
                final PrefixExpansionClauseKind clauseKind,
                final int fieldId,
                final byte[] normalizedPrefix,
                final PrefixExpansionOptions options,
                final int involvedBarrelCount) {
            this.clauseKind = clauseKind;
            this.fieldId = fieldId;
            this.normalizedPrefix = normalizedPrefix;
            this.options = options;
            this.involvedBarrelCount = involvedBarrelCount;
        }

        private boolean degradedAllowed() {
            return this.options.degradedExecutionPolicy()
                    == PrefixExpansionDegradedExecutionPolicy.ALLOW_OMIT_UNAVAILABLE_BARRELS;
        }

        private void recordDegradedOmission(final PrefixExpansionFailureReason reason) {
            this.ignoredDegradedBarrelCount++;
            if (reason == PrefixExpansionFailureReason.CORRUPT_REQUIRED_LEXICON
                    || reason == PrefixExpansionFailureReason.LEXICON_POSTING_DICTIONARY_INCONSISTENCY
                    || reason == PrefixExpansionFailureReason.LEXICON_IO_FAILURE) {
                this.corruptLexiconBarrelCount++;
            } else {
                this.missingLexiconBarrelCount++;
            }
        }

        private SearchDiagnostics result(final ExpansionSet expansions) {
            final boolean safetyDiagnosticOnly = !this.options.diagnosticsEnabled();
            if (safetyDiagnosticOnly && this.ignoredDegradedBarrelCount == 0) {
                return SearchDiagnostics.empty();
            }
            this.acceptedTermCount = expansions.acceptedCount();
            return new SearchDiagnostics(List.of(new PrefixExpansionDiagnostics(
                    this.clauseKind,
                    this.fieldId,
                    this.normalizedPrefix,
                    this.options.strategy(),
                    this.options.requestedExpansionLimit(),
                    this.acceptedTermCount,
                    this.prunedTermCount,
                    this.totalMatchedTermCount,
                    this.totalMatchedTermCountAvailable,
                    this.pruningOccurred,
                    this.hardLimitReached,
                    this.involvedBarrelCount,
                    this.usableLexiconBarrelCount,
                    this.missingLexiconBarrelCount,
                    this.corruptLexiconBarrelCount,
                    this.ignoredDegradedBarrelCount,
                    this.lazyExistingReusedCount,
                    this.lazyBuiltAndPublishedCount,
                    this.lazyConcurrentWinnerReusedCount,
                    this.lazyCachedReusedCount,
                    this.ignoredDegradedBarrelCount > 0,
                    safetyDiagnosticOnly ? PrefixAcceptedTermDisclosureStatus.NOT_REQUESTED : disclosureStatus(),
                    safetyDiagnosticOnly ? List.of() : acceptedTerms(expansions),
                    this.failureReason)));
        }

        private SearchDiagnostics resultWithoutTerms() {
            if (!this.options.diagnosticsEnabled()) {
                return SearchDiagnostics.empty();
            }
            return new SearchDiagnostics(List.of(new PrefixExpansionDiagnostics(
                    this.clauseKind,
                    this.fieldId,
                    this.normalizedPrefix,
                    this.options.strategy(),
                    this.options.requestedExpansionLimit(),
                    this.acceptedTermCount,
                    this.prunedTermCount,
                    this.totalMatchedTermCount,
                    this.totalMatchedTermCountAvailable,
                    this.pruningOccurred,
                    this.hardLimitReached,
                    this.involvedBarrelCount,
                    this.usableLexiconBarrelCount,
                    this.missingLexiconBarrelCount,
                    this.corruptLexiconBarrelCount,
                    this.ignoredDegradedBarrelCount,
                    this.lazyExistingReusedCount,
                    this.lazyBuiltAndPublishedCount,
                    this.lazyConcurrentWinnerReusedCount,
                    this.lazyCachedReusedCount,
                    this.ignoredDegradedBarrelCount > 0,
                    PrefixAcceptedTermDisclosureStatus.NOT_REQUESTED,
                    List.of(),
                    this.failureReason)));
        }

        private PrefixAcceptedTermDisclosureStatus disclosureStatus() {
            if (this.options.acceptedTermDisclosurePolicy()
                    == PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES) {
                return PrefixAcceptedTermDisclosureStatus.EXPOSED;
            }
            if (this.options.acceptedTermDisclosurePolicy() == PrefixAcceptedTermDisclosurePolicy.HASH_ONLY) {
                return PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_HASH_ONLY;
            }
            return PrefixAcceptedTermDisclosureStatus.HIDDEN_BY_POLICY;
        }

        private List<PrefixExpandedTerm> acceptedTerms(final ExpansionSet expansions) {
            if (this.options.acceptedTermDisclosurePolicy()
                    != PrefixAcceptedTermDisclosurePolicy.EXPOSE_NORMALIZED_TERM_BYTES) {
                return List.of();
            }
            final ArrayList<PrefixExpandedTerm> terms = new ArrayList<>(expansions.acceptedCount());
            for (int index = 0; index < expansions.acceptedCount(); index++) {
                terms.add(new PrefixExpandedTerm(
                        new TermHash(expansions.termHashHigh(index), expansions.termHashLow(index)),
                        expansions.termBytesCopy(index)));
            }
            return terms;
        }

        private void recordLazyStatus(final ResidentPersistentLocalLexiconPlanResult.Status status) {
            switch (status) {
                case LAZY_EXISTING_REUSED -> this.lazyExistingReusedCount++;
                case LAZY_BUILT_AND_PUBLISHED -> this.lazyBuiltAndPublishedCount++;
                case LAZY_CONCURRENT_WINNER_REUSED -> this.lazyConcurrentWinnerReusedCount++;
                case LAZY_CACHED_REUSED -> this.lazyCachedReusedCount++;
                default -> {
                    // Unavailable statuses are reflected through failure or degraded counters.
                }
            }
        }
    }

    private static final class CursorMergeHeap implements AutoCloseable {

        private final ResidentLocalLexiconCursor[] cursors;
        private final CursorOwner owner;
        private final byte[][] termBytes;
        private final int[] termLengths;
        private final long[] termHashHighs;
        private final long[] termHashLows;
        private final int[] postingCounts;
        private final int[] heap;
        private final int fieldId;
        private final AnalyzerId analyzerId;
        private final byte[] normalizedPrefix;
        private int heapSize;

        private CursorMergeHeap(
                final int cursorCapacity,
                final int fieldId,
                final AnalyzerId analyzerId,
                final byte[] normalizedPrefix) {
            this.cursors = new ResidentLocalLexiconCursor[cursorCapacity];
            this.owner = new CursorOwner(this.cursors);
            this.termBytes = new byte[cursorCapacity][];
            this.termLengths = new int[cursorCapacity];
            this.termHashHighs = new long[cursorCapacity];
            this.termHashLows = new long[cursorCapacity];
            this.postingCounts = new int[cursorCapacity];
            this.heap = new int[cursorCapacity];
            this.fieldId = fieldId;
            this.analyzerId = analyzerId;
            this.normalizedPrefix = normalizedPrefix;
        }

        private boolean isEmpty() {
            return this.heapSize == 0;
        }

        private int postingCount(final int cursorIndex) {
            return this.postingCounts[cursorIndex];
        }

        private void addCursor(final int cursorIndex, final ResidentLocalLexiconCursor cursor) throws IOException {
            loadCurrent(cursorIndex, cursor);
            addHeap(cursorIndex);
            this.cursors[cursorIndex] = cursor;
        }

        private int removeMinimum() {
            final int minimum = this.heap[0];
            this.heapSize--;
            if (this.heapSize > 0) {
                this.heap[0] = this.heap[this.heapSize];
                siftDown(0);
            }
            return minimum;
        }

        private boolean minimumMatches(final CandidateTerm candidate) {
            final int cursorIndex = this.heap[0];
            if (this.termHashHighs[cursorIndex] != candidate.termHashHigh
                    || this.termHashLows[cursorIndex] != candidate.termHashLow) {
                if (compareBytes(this.termBytes[cursorIndex], 0, this.termLengths[cursorIndex],
                        candidate.bytes, 0, candidate.length) == 0) {
                    throw new CorruptBarrelException(
                            "PrefixQuery encountered one canonical term with inconsistent term hashes.");
                }
                return false;
            }
            if (compareBytes(this.termBytes[cursorIndex], 0, this.termLengths[cursorIndex],
                    candidate.bytes, 0, candidate.length) != 0) {
                throw new CorruptBarrelException(
                        "PrefixQuery encountered distinct canonical terms with the same term hash.");
            }
            return true;
        }

        private void advanceCursor(final int cursorIndex) throws IOException {
            final ResidentLocalLexiconCursor cursor = this.cursors[cursorIndex];
            if (cursor == null) {
                return;
            }
            if (!cursor.next()
                    || !cursor.isValid()
                    || !cursor.currentTermHasPrefix(this.normalizedPrefix, 0, this.normalizedPrefix.length)) {
                closeCursor(cursorIndex);
                return;
            }
            loadCurrent(cursorIndex, cursor);
            addHeap(cursorIndex);
        }

        @Override
        public void close() throws IOException {
            this.owner.close();
        }

        private void closeCursor(final int cursorIndex) throws IOException {
            this.owner.take(cursorIndex).close();
        }

        private void loadCurrent(final int cursorIndex, final ResidentLocalLexiconCursor cursor) throws IOException {
            if (cursor.currentFieldId() != this.fieldId || !cursor.currentAnalyzerId().equals(this.analyzerId)) {
                throw new CorruptBarrelException(
                        "PrefixQuery local lexicon cursor left the requested field or analyzer scope.");
            }
            final int postingCount = validateCurrentPostingCount(cursor);
            final int termLength = cursor.currentTermByteLength();
            byte[] bytes = this.termBytes[cursorIndex];
            if (bytes == null || bytes.length < termLength) {
                bytes = new byte[termLength];
                this.termBytes[cursorIndex] = bytes;
            }
            cursor.copyCurrentTermBytes(bytes, 0);
            this.termLengths[cursorIndex] = termLength;
            this.termHashHighs[cursorIndex] = cursor.currentTermHashHigh();
            this.termHashLows[cursorIndex] = cursor.currentTermHashLow();
            this.postingCounts[cursorIndex] = postingCount;
        }

        private void addHeap(final int cursorIndex) {
            int position = this.heapSize;
            this.heap[this.heapSize] = cursorIndex;
            this.heapSize++;
            while (position > 0) {
                final int parent = (position - 1) >>> 1;
                if (compareCursorIndexes(this.heap[position], this.heap[parent]) >= 0) {
                    return;
                }
                swapHeap(position, parent);
                position = parent;
            }
        }

        private void siftDown(final int startPosition) {
            int position = startPosition;
            while (true) {
                final int left = (position << 1) + 1;
                if (left >= this.heapSize) {
                    return;
                }
                final int right = left + 1;
                int smallest = left;
                if (right < this.heapSize
                        && compareCursorIndexes(this.heap[right], this.heap[left]) < 0) {
                    smallest = right;
                }
                if (compareCursorIndexes(this.heap[position], this.heap[smallest]) <= 0) {
                    return;
                }
                swapHeap(position, smallest);
                position = smallest;
            }
        }

        private int compareCursorIndexes(final int leftCursorIndex, final int rightCursorIndex) {
            int comparison = compareBytes(
                    this.termBytes[leftCursorIndex],
                    0,
                    this.termLengths[leftCursorIndex],
                    this.termBytes[rightCursorIndex],
                    0,
                    this.termLengths[rightCursorIndex]);
            if (comparison != 0) {
                return comparison;
            }
            comparison = Long.compareUnsigned(
                    this.termHashHighs[leftCursorIndex],
                    this.termHashHighs[rightCursorIndex]);
            if (comparison != 0) {
                return comparison;
            }
            return Long.compareUnsigned(this.termHashLows[leftCursorIndex], this.termHashLows[rightCursorIndex]);
        }

        private void swapHeap(final int left, final int right) {
            final int value = this.heap[left];
            this.heap[left] = this.heap[right];
            this.heap[right] = value;
        }
    }

    private static final class CandidateTerm {

        private byte[] bytes;
        private int length;
        private long termHashHigh;
        private long termHashLow;
        private long globalPostingCount;

        private CandidateTerm(final int initialCapacity) {
            this.bytes = new byte[initialCapacity];
        }

        private void copyFrom(final CursorMergeHeap cursorHeap, final int cursorIndex) {
            final int termLength = cursorHeap.termLengths[cursorIndex];
            ensureCapacity(termLength);
            System.arraycopy(cursorHeap.termBytes[cursorIndex], 0, this.bytes, 0, termLength);
            this.length = termLength;
            this.termHashHigh = cursorHeap.termHashHighs[cursorIndex];
            this.termHashLow = cursorHeap.termHashLows[cursorIndex];
            this.globalPostingCount = 0L;
        }

        private void ensureCapacity(final int requiredLength) {
            if (requiredLength <= this.bytes.length) {
                return;
            }
            int newLength = this.bytes.length;
            while (newLength < requiredLength) {
                newLength = Math.multiplyExact(newLength, 2);
            }
            final byte[] expanded = new byte[newLength];
            System.arraycopy(this.bytes, 0, expanded, 0, this.length);
            this.bytes = expanded;
        }
    }

    /**
     * Bounded selector for B8d4 global IDF-like prefix pruning.
     *
     * <p>The implemented priority is intentionally integer-only: a candidate is better when its
     * summed snapshot-global physical posting count is lower. Equal counts are resolved by
     * unsigned lexicographic canonical term bytes, then by unsigned hash words. The counts include
     * postings for documents that may later be hidden by {@code liveDocs}; visibility is enforced
     * only during exact posting execution.</p>
     */
    private static final class GlobalIdfTopNSelector {

        private final long[] hashHighs;
        private final long[] hashLows;
        private final long[] globalPostingCounts;
        private final byte[][] termBytes;
        private final int[] termLengths;
        private final int[] heap;
        private final int[] bucketHeads;
        private final int[] nextInBucket;
        private int count;
        private long offeredCount;

        private GlobalIdfTopNSelector(final int capacity) {
            if (capacity <= 0) {
                throw new IllegalArgumentException("capacity must be positive: " + capacity);
            }
            this.heap = new int[capacity];
            this.bucketHeads = new int[ExpansionSet.hashTableCapacity(capacity)];
            this.nextInBucket = new int[capacity];
            this.hashHighs = new long[capacity];
            this.hashLows = new long[capacity];
            this.globalPostingCounts = new long[capacity];
            this.termBytes = new byte[capacity][];
            this.termLengths = new int[capacity];
        }

        private int count() {
            return this.count;
        }

        private long offeredCount() {
            return this.offeredCount;
        }

        private long termHashHigh(final int index) {
            return this.hashHighs[this.heap[index]];
        }

        private long termHashLow(final int index) {
            return this.hashLows[this.heap[index]];
        }

        private byte[] termBytes(final int index) {
            return this.termBytes[this.heap[index]];
        }

        private int termLength(final int index) {
            return this.termLengths[this.heap[index]];
        }

        private void offer(
                final byte[] bytes,
                final int offset,
                final int length,
                final long hashHigh,
                final long hashLow,
                final long globalPostingCount) {
            if (globalPostingCount <= 0L) {
                throw new CorruptBarrelException("PrefixQuery GLOBAL_IDF_TOP_N candidate has no physical postings.");
            }
            this.offeredCount = Math.addExact(this.offeredCount, 1L);
            ensureNoRetainedHashCollision(bytes, offset, length, hashHigh, hashLow);
            if (this.count < this.hashHighs.length) {
                final int slot = this.count;
                store(slot, bytes, offset, length, hashHigh, hashLow, globalPostingCount);
                this.count++;
                int child = slot;
                while (child > 0) {
                    final int parent = (child - 1) >>> 1;
                    if (compareSlots(slot, this.heap[parent]) <= 0) {
                        break;
                    }
                    this.heap[child] = this.heap[parent];
                    child = parent;
                }
                this.heap[child] = slot;
                return;
            }
            final int worst = this.heap[0];
            if (compareCandidateToSlot(bytes, offset, length, globalPostingCount, hashHigh, hashLow, worst) < 0) {
                unlink(worst);
                store(worst, bytes, offset, length, hashHigh, hashLow, globalPostingCount);
                siftDown(worst, this.count);
            }
        }

        // Each extraction restores heap order over a shorter prefix. Successive source slots depend on siftDown.
        @SuppressWarnings("PMD.AvoidArrayLoops")
        private void sortBestFirst() {
            for (int end = this.count - 1; end > 0; end--) {
                final int replacement = this.heap[end];
                this.heap[end] = this.heap[0];
                siftDown(replacement, end);
            }
        }

        private void siftDown(final int slot, final int size) {
            int parent = 0;
            while (parent < size / 2) {
                int child = parent * 2 + 1;
                if (child + 1 < size && compareSlots(this.heap[child + 1], this.heap[child]) > 0) {
                    child++;
                }
                if (compareSlots(slot, this.heap[child]) >= 0) {
                    break;
                }
                this.heap[parent] = this.heap[child];
                parent = child;
            }
            this.heap[parent] = slot;
        }

        private void ensureNoRetainedHashCollision(
                final byte[] bytes,
                final int offset,
                final int length,
                final long hashHigh,
                final long hashLow) {
            final int bucket = ExpansionSet.tableSlot(hashHigh, hashLow, this.bucketHeads.length);
            for (int link = this.bucketHeads[bucket]; link != 0; link = this.nextInBucket[link - 1]) {
                final int slot = link - 1;
                if (this.hashHighs[slot] == hashHigh && this.hashLows[slot] == hashLow) {
                    final int comparison = compareBytes(
                            bytes,
                            offset,
                            length,
                            this.termBytes[slot],
                            0,
                            this.termLengths[slot]);
                    if (comparison == 0) {
                        throw new CorruptBarrelException(
                                "PrefixQuery GLOBAL_IDF_TOP_N encountered a non-contiguous duplicate term.");
                    }
                    throw new CorruptBarrelException(
                            "PrefixQuery encountered distinct canonical terms with the same term hash.");
                }
            }
        }

        private void unlink(final int slot) {
            final int bucket = ExpansionSet.tableSlot(this.hashHighs[slot], this.hashLows[slot], this.bucketHeads.length);
            int previous = 0;
            int link = this.bucketHeads[bucket];
            while (link != slot + 1) {
                previous = link;
                link = this.nextInBucket[link - 1];
            }
            if (previous == 0) {
                this.bucketHeads[bucket] = this.nextInBucket[slot];
            } else {
                this.nextInBucket[previous - 1] = this.nextInBucket[slot];
            }
        }

        private int compareCandidateToSlot(
                final byte[] bytes,
                final int offset,
                final int length,
                final long globalPostingCount,
                final long hashHigh,
                final long hashLow,
                final int slotIndex) {
            int comparison = Long.compare(globalPostingCount, this.globalPostingCounts[slotIndex]);
            if (comparison != 0) {
                return comparison;
            }
            comparison = compareBytes(bytes, offset, length, this.termBytes[slotIndex], 0, this.termLengths[slotIndex]);
            if (comparison != 0) {
                return comparison;
            }
            comparison = Long.compareUnsigned(hashHigh, this.hashHighs[slotIndex]);
            if (comparison != 0) {
                return comparison;
            }
            return Long.compareUnsigned(hashLow, this.hashLows[slotIndex]);
        }

        private int compareSlots(final int left, final int right) {
            int comparison = Long.compare(this.globalPostingCounts[left], this.globalPostingCounts[right]);
            if (comparison != 0) {
                return comparison;
            }
            comparison = compareBytes(
                    this.termBytes[left],
                    0,
                    this.termLengths[left],
                    this.termBytes[right],
                    0,
                    this.termLengths[right]);
            if (comparison != 0) {
                return comparison;
            }
            comparison = Long.compareUnsigned(this.hashHighs[left], this.hashHighs[right]);
            if (comparison != 0) {
                return comparison;
            }
            return Long.compareUnsigned(this.hashLows[left], this.hashLows[right]);
        }

        private void store(
                final int slotIndex,
                final byte[] bytes,
                final int offset,
                final int length,
                final long hashHigh,
                final long hashLow,
                final long globalPostingCount) {
            byte[] retainedBytes = this.termBytes[slotIndex];
            if (retainedBytes == null || retainedBytes.length < length) {
                retainedBytes = new byte[length];
                this.termBytes[slotIndex] = retainedBytes;
            }
            System.arraycopy(bytes, offset, retainedBytes, 0, length);
            this.termLengths[slotIndex] = length;
            this.hashHighs[slotIndex] = hashHigh;
            this.hashLows[slotIndex] = hashLow;
            this.globalPostingCounts[slotIndex] = globalPostingCount;
            final int bucket = ExpansionSet.tableSlot(hashHigh, hashLow, this.bucketHeads.length);
            this.nextInBucket[slotIndex] = this.bucketHeads[bucket];
            this.bucketHeads[bucket] = slotIndex + 1;
        }
    }

    private static final class ExpansionSet {

        private static final int INITIAL_BYTE_ARENA_BYTES = 256;

        private final int fieldId;
        private final byte[] normalizedPrefix;
        private final int acceptedLimit;
        private final int hardMaxExpandedTerms;
        private final boolean failOnLimit;
        private int[] table;
        private int[] byteTable;
        private int[] byteHashes;
        private long[] hashHighs;
        private long[] hashLows;
        private int[] byteOffsets;
        private int[] byteLengths;
        private final int[][] associations;
        private final int[] associationCounts;
        private final boolean[] executableBarrels;
        private final PrefixDiagnosticsBuilder diagnostics;
        private byte[] byteArena;
        private int byteArenaUsed;
        private int acceptedCount;

        private ExpansionSet(
                final int fieldId,
                final byte[] normalizedPrefix,
                final int acceptedLimit,
                final int hardMaxExpandedTerms,
                final boolean failOnLimit,
                final boolean trackAssociations,
                final int activeBarrelCount,
                final PrefixDiagnosticsBuilder diagnostics) {
            this.fieldId = fieldId;
            this.normalizedPrefix = normalizedPrefix;
            this.acceptedLimit = acceptedLimit;
            this.hardMaxExpandedTerms = hardMaxExpandedTerms;
            this.failOnLimit = failOnLimit;
            final int capacity = Math.min(4, acceptedLimit);
            this.table = new int[hashTableCapacity(Math.max(1, capacity))];
            this.byteTable = new int[this.table.length];
            this.byteHashes = new int[capacity];
            this.hashHighs = new long[capacity];
            this.hashLows = new long[capacity];
            this.byteOffsets = new int[capacity];
            this.byteLengths = new int[capacity];
            this.executableBarrels = new boolean[activeBarrelCount];
            this.associations = new int[trackAssociations ? activeBarrelCount : 0][];
            this.associationCounts = new int[this.associations.length];
            this.diagnostics = diagnostics;
            this.byteArena = new byte[INITIAL_BYTE_ARENA_BYTES];
        }

        private int fieldId() {
            return this.fieldId;
        }

        private byte[] normalizedPrefix() {
            return this.normalizedPrefix;
        }

        private int normalizedPrefixLength() {
            return this.normalizedPrefix.length;
        }

        private int acceptedCount() {
            return this.acceptedCount;
        }

        private PrefixDiagnosticsBuilder diagnostics() {
            return this.diagnostics;
        }

        private boolean isExecutableBarrel(final int barrelIndex) {
            return this.executableBarrels[barrelIndex];
        }

        private boolean[] executableBarrelsCopy() {
            return Arrays.copyOf(this.executableBarrels, this.executableBarrels.length);
        }

        private void associate(final int barrel, final int term) {
            if (this.associations.length == 0) {
                return;
            }
            final int count = this.associationCounts[barrel];
            int[] terms = this.associations[barrel];
            if (terms == null) {
                terms = new int[1];
            } else if (count == terms.length) {
                terms = Arrays.copyOf(terms, Math.multiplyExact(count, 2));
            }
            this.associations[barrel] = terms;
            terms[count] = term;
            this.associationCounts[barrel]++;
        }

        /**
         * A prefix range cannot expose collisions with spellings outside that range. Check
         * small numeric dictionaries directly. When a large dictionary cannot be certified
         * within enumeration-sized work, normal numeric fan-out supplies the statistics.
         */
        private boolean confirmedRow(final ResidentEncodedPostingIndex index, final int seen) {
            if (seen == this.acceptedCount) {
                return true;
            }
            final int start = fieldBoundary(index, this.fieldId);
            final int end = fieldBoundary(index, (long) this.fieldId + 1);
            if (end - start == seen) {
                return true;
            }
            if (end - start > 8L + 2L * seen) {
                return false;
            }
            int matches = 0;
            for (int row = start; row < end; row++) {
                if (indexOfHash(index.termHashHigh(row), index.termHashLow(row)) >= 0) {
                    matches++;
                }
            }
            return matches == seen;
        }

        private static int fieldBoundary(final ResidentEncodedPostingIndex index, final long field) {
            int low = 0;
            int high = index.termCount();
            if (high == 0 || index.termFieldId(0) >= field) {
                return low;
            }
            if (index.termFieldId(high - 1) < field) {
                return high;
            }
            while (low < high) {
                final int mid = (low + high) >>> 1;
                if (index.termFieldId(mid) < field) {
                    low = mid + 1;
                } else {
                    high = mid;
                }
            }
            return low;
        }

        private int[][] rows(final ResidentManifestState state) {
            final int[][] rows = new int[this.associations.length][];
            for (int b = 0; b < rows.length; b++) {
                final int count = this.associationCounts[b];
                if (this.diagnostics.ignoredDegradedBarrelCount == 0
                        && confirmedRow(state.barrels().get(b).indexedBarrel().postingIndex(), count)) {
                    rows[b] = count == 0 ? new int[0] : Arrays.copyOf(this.associations[b], count);
                }
            }
            return rows;
        }

        private void markExecutableBarrel(final int barrelIndex) {
            this.executableBarrels[barrelIndex] = true;
        }

        private void recordUsableLexiconBarrel() {
            this.diagnostics.usableLexiconBarrelCount++;
        }

        private ExpansionCheckpoint checkpoint() {
            return new ExpansionCheckpoint(this.acceptedCount, this.byteArenaUsed);
        }

        private void rollback(final ExpansionCheckpoint checkpoint) {
            for (int termIndex = checkpoint.acceptedCount; termIndex < this.acceptedCount; termIndex++) {
                removeTerm(this.table, termIndex, false);
                removeTerm(this.byteTable, termIndex, true);
                this.hashHighs[termIndex] = 0L;
                this.hashLows[termIndex] = 0L;
                this.byteOffsets[termIndex] = 0;
                this.byteLengths[termIndex] = 0;
            }
            this.acceptedCount = checkpoint.acceptedCount;
            this.byteArenaUsed = checkpoint.byteArenaUsed;
        }

        private long termHashHigh(final int termIndex) {
            return this.hashHighs[termIndex];
        }

        private long termHashLow(final int termIndex) {
            return this.hashLows[termIndex];
        }

        private byte[] termBytesCopy(final int termIndex) {
            final int length = this.byteLengths[termIndex];
            final byte[] bytes = new byte[length];
            System.arraycopy(this.byteArena, this.byteOffsets[termIndex], bytes, 0, length);
            return bytes;
        }

        private void observe(final int barrel, final ResidentLocalLexiconCursor cursor) throws IOException {
            final long high = cursor.currentTermHashHigh();
            final long low = cursor.currentTermHashLow();
            final int existingIndex = findExisting(cursor, high, low);
            if (existingIndex >= 0) {
                associate(barrel, existingIndex);
                return;
            }
            final int termLength = cursor.currentTermByteLength();
            ensureByteArenaCapacity(termLength);
            cursor.copyCurrentTermBytes(this.byteArena, this.byteArenaUsed);
            final int byteHash = checkedByteHash(this.byteArena, this.byteArenaUsed, termLength);
            if (this.acceptedCount >= this.acceptedLimit) {
                if (this.failOnLimit) {
                    this.diagnostics.failureReason = PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED;
                    this.diagnostics.hardLimitReached = true;
                    throw new UnsupportedQueryException(
                            "PrefixQuery expanded term count exceeded the resident hard maximum: "
                                    + this.hardMaxExpandedTerms,
                            this.diagnostics.resultWithoutTerms());
                }
                this.diagnostics.prunedTermCount = Math.addExact(this.diagnostics.prunedTermCount, 1L);
                this.diagnostics.pruningOccurred = true;
                return;
            }
            ensureTermCapacity();
            final int termIndex = this.acceptedCount;
            final int byteOffset = this.byteArenaUsed;
            this.byteHashes[termIndex] = byteHash;
            this.byteArenaUsed += termLength;
            this.hashHighs[termIndex] = high;
            this.hashLows[termIndex] = low;
            this.byteOffsets[termIndex] = byteOffset;
            this.byteLengths[termIndex] = termLength;
            this.acceptedCount++;
            insertTerm(termIndex);
            associate(barrel, termIndex);
        }

        private void validateCandidateAgainstAccepted(final int barrel, final ResidentLocalLexiconCursor cursor) throws IOException {
            final long high = cursor.currentTermHashHigh();
            final long low = cursor.currentTermHashLow();
            final int slot = findExisting(cursor, high, low);
            if (slot < 0) {
                final int length = cursor.currentTermByteLength();
                ensureByteArenaCapacity(length);
                cursor.copyCurrentTermBytes(this.byteArena, this.byteArenaUsed);
                checkedByteHash(this.byteArena, this.byteArenaUsed, length);
            } else {
                associate(barrel, slot);
            }
        }

        private void addSelectedTerm(
                final long high,
                final long low,
                final byte[] bytes,
                final int offset,
                final int length) {
            final int existingIndex = findExisting(bytes, offset, length, high, low);
            if (existingIndex >= 0) {
                return;
            }
            final int byteHash = checkedByteHash(bytes, offset, length);
            if (this.acceptedCount >= this.acceptedLimit) {
                if (this.failOnLimit) {
                    this.diagnostics.failureReason = PrefixExpansionFailureReason.EXPANSION_HARD_LIMIT_EXCEEDED;
                    this.diagnostics.hardLimitReached = true;
                    throw new UnsupportedQueryException(
                            "PrefixQuery expanded term count exceeded the resident hard maximum: "
                                    + this.hardMaxExpandedTerms,
                            this.diagnostics.resultWithoutTerms());
                }
                this.diagnostics.prunedTermCount = Math.addExact(this.diagnostics.prunedTermCount, 1L);
                this.diagnostics.pruningOccurred = true;
                return;
            }
            ensureTermCapacity();
            ensureByteArenaCapacity(length);
            final int termIndex = this.acceptedCount;
            final int byteOffset = this.byteArenaUsed;
            this.byteHashes[termIndex] = byteHash;
            System.arraycopy(bytes, offset, this.byteArena, byteOffset, length);
            this.byteArenaUsed += length;
            this.hashHighs[termIndex] = high;
            this.hashLows[termIndex] = low;
            this.byteOffsets[termIndex] = byteOffset;
            this.byteLengths[termIndex] = length;
            this.acceptedCount++;
            insertTerm(termIndex);
        }

        private int indexOfHash(final long high, final long low) {
            int slot = tableSlot(high, low, this.table.length);
            while (this.table[slot] != 0) {
                final int term = this.table[slot] - 1;
                if (this.hashHighs[term] == high && this.hashLows[term] == low) {
                    return term;
                }
                slot = (slot + 1) & (this.table.length - 1);
            }
            return -1;
        }

        private int findExisting(final ResidentLocalLexiconCursor cursor, final long high, final long low)
                throws IOException {
            final int term = indexOfHash(high, low);
            if (term >= 0 && (cursor.currentTermByteLength() != this.byteLengths[term]
                    || cursor.compareCurrentTermBytes(this.byteArena, this.byteOffsets[term], this.byteLengths[term]) != 0)) {
                throw new CorruptBarrelException("PrefixQuery encountered distinct canonical terms with the same term hash.");
            }
            return term;
        }

        private int findExisting(final byte[] bytes, final int offset, final int length, final long high, final long low) {
            final int term = indexOfHash(high, low);
            if (term >= 0 && (length != this.byteLengths[term]
                    || compareBytes(bytes, offset, length, this.byteArena, this.byteOffsets[term], length) != 0)) {
                throw new CorruptBarrelException("PrefixQuery encountered distinct canonical terms with the same term hash.");
            }
            return term;
        }

        private int checkedByteHash(final byte[] bytes, final int offset, final int length) {
            int hash = 0x811c9dc5;
            for (int i = 0; i < length; i++) {
                hash = (hash ^ Byte.toUnsignedInt(bytes[offset + i])) * 0x01000193;
            }
            hash ^= hash >>> 16;
            int slot = hash & (this.byteTable.length - 1);
            while (this.byteTable[slot] != 0) {
                final int term = this.byteTable[slot] - 1;
                if (this.byteHashes[term] == hash && this.byteLengths[term] == length
                        && Arrays.equals(bytes, offset, offset + length, this.byteArena,
                                this.byteOffsets[term], this.byteOffsets[term] + length)) {
                    // The structural lookup has already established that this term hash is new.
                    throw new CorruptBarrelException(
                            "PrefixQuery encountered one canonical term with inconsistent term hashes.");
                }
                slot = (slot + 1) & (this.byteTable.length - 1);
            }
            return hash;
        }

        private void insertTerm(final int term) {
            insertTerm(this.table, term, false);
            insertTerm(this.byteTable, term, true);
        }

        private int initialSlot(final int[] index, final int term, final boolean canonical) {
            return canonical ? this.byteHashes[term] & (index.length - 1)
                    : tableSlot(this.hashHighs[term], this.hashLows[term], index.length);
        }

        private void insertTerm(final int[] index, final int term, final boolean canonical) {
            int slot = initialSlot(index, term, canonical);
            while (index[slot] != 0) {
                slot = (slot + 1) & (index.length - 1);
            }
            index[slot] = term + 1;
        }

        private void removeTerm(final int[] index, final int term, final boolean canonical) {
            int slot = initialSlot(index, term, canonical);
            while (index[slot] != term + 1) {
                slot = (slot + 1) & (index.length - 1);
            }
            index[slot] = 0;
            slot = (slot + 1) & (index.length - 1);
            while (index[slot] != 0) {
                final int displaced = index[slot] - 1;
                index[slot] = 0;
                insertTerm(index, displaced, canonical);
                slot = (slot + 1) & (index.length - 1);
            }
        }

        private void ensureTermCapacity() {
            if (this.acceptedCount < this.hashHighs.length) {
                return;
            }
            final int capacity = (int) Math.min(this.acceptedLimit, Math.max(1L, 2L * this.hashHighs.length));
            this.hashHighs = Arrays.copyOf(this.hashHighs, capacity);
            this.hashLows = Arrays.copyOf(this.hashLows, capacity);
            this.byteOffsets = Arrays.copyOf(this.byteOffsets, capacity);
            this.byteLengths = Arrays.copyOf(this.byteLengths, capacity);
            this.table = new int[hashTableCapacity(capacity)];
            this.byteTable = new int[this.table.length];
            this.byteHashes = Arrays.copyOf(this.byteHashes, capacity);
            for (int term = 0; term < this.acceptedCount; term++) {
                insertTerm(term);
            }
        }

        private void ensureByteArenaCapacity(final int additionalBytes) {
            if (additionalBytes < 0) {
                throw new IllegalArgumentException("additionalBytes must be non-negative: " + additionalBytes);
            }
            final int required = Math.addExact(this.byteArenaUsed, additionalBytes);
            if (required <= this.byteArena.length) {
                return;
            }
            int newLength = this.byteArena.length;
            while (newLength < required) {
                newLength = Math.multiplyExact(newLength, 2);
            }
            final byte[] expanded = new byte[newLength];
            System.arraycopy(this.byteArena, 0, expanded, 0, this.byteArenaUsed);
            this.byteArena = expanded;
        }

        private static int hashTableCapacity(final int maximumEntries) {
            int capacity = 1;
            final int target = Math.multiplyExact(maximumEntries, 2);
            while (capacity < target) {
                capacity <<= 1;
            }
            return capacity;
        }

        private static int tableSlot(final long high, final long low, final int tableLength) {
            long mixed = high ^ Long.rotateLeft(low, 32);
            mixed ^= mixed >>> 33;
            mixed *= 0xff51afd7ed558ccdL;
            mixed ^= mixed >>> 33;
            return (int) mixed & (tableLength - 1);
        }
    }

    private record ExpansionCheckpoint(int acceptedCount, int byteArenaUsed) {
    }

    private static int compareBytes(
            final byte[] left,
            final int leftOffset,
            final int leftLength,
            final byte[] right,
            final int rightOffset,
            final int rightLength) {
        final int sharedLength = Math.min(leftLength, rightLength);
        for (int index = 0; index < sharedLength; index++) {
            final int leftByte = left[leftOffset + index] & 0xff;
            final int rightByte = right[rightOffset + index] & 0xff;
            if (leftByte != rightByte) {
                return leftByte - rightByte;
            }
        }
        return leftLength - rightLength;
    }
}

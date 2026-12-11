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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchQueryDiagnostic;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.query.SearchQueryDiagnosticSeverity;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.TotalHitRelation;
import org.egothor.kernel.query.execution.ExactTermExecutionHit;
import org.egothor.kernel.query.execution.ExactTermExecutionRequest;
import org.egothor.kernel.query.execution.ExactTermExecutionResult;
import org.egothor.kernel.query.execution.ExactTermExecutionStatus;
import org.egothor.kernel.query.execution.ExactTermExecutor;
import org.egothor.kernel.query.execution.ExecutionBarrel;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatisticsStatus;
import org.egothor.kernel.query.execution.ExecutionSnapshot;

/**
 * Executes exact term queries over resident or resident-compatible barrel readers.
 *
 * <p>The searcher supports the M1 resident exact-query slice only. Requests whose root query is not
 * an {@link ExactTermQuery} fail with {@link UnsupportedQueryException}. Execution fans out over
 * the supplied readers, decodes postings into caller-owned primitive batches, enforces each
 * reader's {@link LiveDocsView}, and retains a bounded top-K result.</p>
 *
 * <p>Ranking uses G9 scalar scoring when scoped scoring statistics are present. Legacy resident
 * readers whose schema does not expose G9 scoring statistics are evaluated by the pre-G9
 * term-frequency baseline and return an explicit diagnostic when that fallback produces hits.
 * An explicit Boolean filter gives all live hits positive zero and orders ties by reader ordinal
 * and local document identifier. The optional global id is not available in M1
 * resident readers and is emitted as {@code -1}.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. The search method
 * allocates per-request primitive work buffers and collector state; callers may share a searcher
 * across threads when the supplied readers document concurrent lookup support.</p>
 */
public final class ResidentExactSearcher {

    /**
     * Default posting batch size used by the no-argument constructor.
     */
    public static final int DEFAULT_BATCH_SIZE = 128;

    private final int batchSize;
    private final ResidentResultMaterializationObserver materializationObserver;

    /**
     * Creates a searcher using {@link #DEFAULT_BATCH_SIZE}.
     */
    public ResidentExactSearcher() {
        this(DEFAULT_BATCH_SIZE);
    }

    /**
     * Creates a searcher with an explicit primitive posting batch size.
     *
     * @param batchSize positive number of postings decoded per cursor call
     * @throws IllegalArgumentException if {@code batchSize} is not positive
     */
    public ResidentExactSearcher(final int batchSize) {
        this(batchSize, ResidentResultMaterializationObserver.NONE);
    }

    ResidentExactSearcher(
            final int batchSize,
            final ResidentResultMaterializationObserver materializationObserver) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batchSize must be positive: " + batchSize);
        }
        this.batchSize = batchSize;
        this.materializationObserver = Objects.requireNonNull(materializationObserver, "materializationObserver");
    }

    /**
     * Searches the supplied readers with an exact term request.
     *
     * <p>The method does not consult a term lexicon. Each reader receives the exact numeric
     * {@link org.egothor.kernel.api.term.FieldTermKey} from the request and may return an empty
     * posting cursor for misses. The returned {@link SearchResult#totalHits()} is an exact live-hit
     * count for this resident implementation. An explicit Boolean filter assigns positive zero
     * to every live hit, including on readers exposing only the posting and live-document ports.</p>
     *
     * @param request exact term search request
     * @param readers non-null list of barrel readers to search
     * @return immutable top-K search result
     * @throws NullPointerException if {@code request}, {@code readers}, or a reader element is
     *         {@code null}
     * @throws UnsupportedQueryException if the request root query is not an exact term query
     */
    public SearchResult search(final SearchRequest request, final List<? extends BarrelReader> readers) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(readers, "readers");
        final Query query = request.query();
        if (!(query instanceof ExactTermQuery exactTermQuery)) {
            throw new UnsupportedQueryException("Resident exact search supports only ExactTermQuery roots.");
        }

        if (allReadersSupportG9Scoring(readers)) {
            final ResidentListExecutionSnapshot snapshot = residentSnapshot(readers, request.options().skipUsagePolicy());
            final ExactTermExecutionResult result = new ExactTermExecutor().execute(
                    snapshot,
                    new ExactTermExecutionRequest(
                            exactTermQuery.key(),
                            request.rankingHitLimit(),
                            request.options().scoringOptions(), request.window().zeroBasedStartIndex()));
            if (result.status() != ExactTermExecutionStatus.SUCCESS) {
                if (legacyFallbackAllowed(result.status()) && legacyStatisticsUnavailable(readers)) {
                    return baselineSearch(exactTermQuery, request, readers);
                }
                throw new UnsupportedQueryException(
                        "Resident exact search failed closed during G9 scoring.",
                        diagnostics(result.status()));
            }
            return materialize(result, readers, scoreDiagnostics(result));
        }
        return baselineSearch(exactTermQuery, request, readers);
    }

    private SearchResult baselineSearch(
            final ExactTermQuery exactTermQuery,
            final SearchRequest request,
            final List<? extends BarrelReader> readers) {
        final int[] localDocIds = new int[this.batchSize];
        final int[] frequencies = new int[this.batchSize];
        final boolean filter = request.options().scoringOptions().model() == ScoringModel.BOOLEAN_FILTER;
        final ResidentTopKCollector collector = new ResidentTopKCollector(
                request.rankingHitLimit(), this.materializationObserver, filter);
        long totalHits = 0L;

        for (int readerIndex = 0; readerIndex < readers.size(); readerIndex++) {
            final BarrelReader reader = readers.get(readerIndex);
            if (reader == null) {
                throw new NullPointerException("readers[" + readerIndex + "]");
            }
            final LiveDocsView liveDocs = reader.liveDocs();
            final PostingCursor cursor = reader.lookup(exactTermQuery.key());
            int decoded = cursor.decodeNext(localDocIds, frequencies);
            while (decoded > 0) {
                totalHits += collector.offerBatch(
                        reader.barrelId(),
                        readerIndex,
                        localDocIds,
                        frequencies,
                        liveDocs,
                        decoded);
                decoded = cursor.decodeNext(localDocIds, frequencies);
            }
        }

        final SearchResult result = collector.result(totalHits, readers, request.window());
        return new SearchResult(
                result.hits(),
                result.totalHits(),
                TotalHitRelation.EXACT,
                !filter && totalHits > 0L ? legacyScoringDiagnostics() : SearchDiagnostics.empty());
    }

    private SearchResult materialize(
            final ExactTermExecutionResult result,
            final List<? extends BarrelReader> readers,
            final SearchDiagnostics diagnostics) {
        final List<ExactTermExecutionHit> executionHits = result.hits();
        final ArrayList<SearchHit> hits = new ArrayList<>(executionHits.size());
        for (final ExactTermExecutionHit executionHit : executionHits) {
            final BarrelReader reader = readers.get(executionHit.barrelOrder());
            final int localDocId = executionHit.localDocId();
            DocumentKey key = null;
            if (reader.hasDocumentKey(localDocId)) {
                this.materializationObserver.beforeDocumentKeyRead(executionHit.barrelId(), localDocId);
                key = reader.documentKey(localDocId);
            }
            DocumentMetadata metadata = null;
            if (reader.hasDocumentMetadata(localDocId)) {
                this.materializationObserver.beforeMetadataRead(executionHit.barrelId(), localDocId);
                metadata = reader.documentMetadata(localDocId);
            }
            hits.add(new SearchHit(executionHit.barrelId(), localDocId, -1L, executionHit.score(), key, metadata));
        }
        return new SearchResult(hits, result.totalHits(), TotalHitRelation.EXACT, diagnostics);
    }

    private static ResidentListExecutionSnapshot residentSnapshot(
            final List<? extends BarrelReader> readers,
            final org.egothor.kernel.api.query.SkipUsagePolicy skipUsagePolicy) {
        final ResidentQueryExecutionBarrel[] barrels = new ResidentQueryExecutionBarrel[readers.size()];
        for (int index = 0; index < readers.size(); index++) {
            final BarrelReader reader = readers.get(index);
            if (reader == null) {
                throw new NullPointerException("readers[" + index + "]");
            }
            if (!(reader instanceof ResidentBarrelReader residentReader)) {
                throw new UnsupportedQueryException(
                        "G9 exact scoring requires resident readers with scoped scoring statistics.");
            }
            barrels[index] = new ResidentQueryExecutionBarrel(residentReader, skipUsagePolicy);
        }
        return new ResidentListExecutionSnapshot(barrels);
    }

    private static boolean allReadersSupportG9Scoring(final List<? extends BarrelReader> readers) {
        for (int index = 0; index < readers.size(); index++) {
            final BarrelReader reader = readers.get(index);
            if (reader == null) {
                throw new NullPointerException("readers[" + index + "]");
            }
            if (!(reader instanceof ResidentBarrelReader)) {
                return false;
            }
        }
        return true;
    }

    private static SearchDiagnostics diagnostics(final ExactTermExecutionStatus status) {
        return new SearchDiagnostics(List.of(), List.of(new SearchQueryDiagnostic(
                diagnosticCode(status),
                SearchQueryDiagnosticSeverity.ERROR,
                0,
                0,
                "Resident exact search failed closed during G9 scoring.")));
    }

    private static SearchDiagnostics scoreDiagnostics(final ExactTermExecutionResult result) {
        final ArrayList<SearchQueryDiagnostic> diagnostics = new ArrayList<>(2);
        if (result.droppedNaNScoreCount() > 0L) {
            diagnostics.add(new SearchQueryDiagnostic(
                    SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE,
                    SearchQueryDiagnosticSeverity.WARNING,
                    0,
                    0,
                    "G9 scoring dropped one or more NaN scores before top-N collection."));
        }
        if (result.positiveInfinityScoreCount() > 0L || result.negativeInfinityScoreCount() > 0L) {
            diagnostics.add(new SearchQueryDiagnostic(
                    SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE,
                    SearchQueryDiagnosticSeverity.WARNING,
                    0,
                    0,
                    "G9 scoring accepted one or more infinite scores during top-N collection."));
        }
        return diagnostics.isEmpty() ? SearchDiagnostics.empty() : new SearchDiagnostics(List.of(), diagnostics);
    }

    private static SearchDiagnostics legacyScoringDiagnostics() {
        return new SearchDiagnostics(List.of(), List.of(new SearchQueryDiagnostic(
                SearchQueryDiagnosticCode.SCORING_FIELD_STATISTICS_UNAVAILABLE,
                SearchQueryDiagnosticSeverity.WARNING,
                0,
                0,
                "Resident exact search used legacy baseline ranking because G9 scoring statistics were unavailable.")));
    }

    private static boolean legacyFallbackAllowed(final ExactTermExecutionStatus status) {
        return status == ExactTermExecutionStatus.SCORING_FIELD_STATISTICS_UNAVAILABLE;
    }

    private static boolean legacyStatisticsUnavailable(final List<? extends BarrelReader> readers) {
        for (final BarrelReader reader : readers) {
            if (!(reader instanceof ResidentBarrelReader residentReader)) {
                return false;
            }
            if (residentReader.scoringBarrelStatistics().status() != ExecutionScoringFieldStatisticsStatus.UNAVAILABLE) {
                return false;
            }
        }
        return true;
    }

    private static SearchQueryDiagnosticCode diagnosticCode(final ExactTermExecutionStatus status) {
        return switch (status) {
            case FIELD_LENGTH_UNAVAILABLE, SCORING_FIELD_LENGTH_UNAVAILABLE ->
                    SearchQueryDiagnosticCode.SCORING_FIELD_LENGTH_UNAVAILABLE;
            case SCORING_FIELD_STATISTICS_UNAVAILABLE ->
                    SearchQueryDiagnosticCode.SCORING_FIELD_STATISTICS_UNAVAILABLE;
            case SCORING_TERM_STATISTICS_UNAVAILABLE ->
                    SearchQueryDiagnosticCode.SCORING_TERM_STATISTICS_UNAVAILABLE;
            case SCORING_STATISTICS_INVALID -> SearchQueryDiagnosticCode.SCORING_STATISTICS_INVALID;
            case SCORING_MODEL_UNSUPPORTED -> SearchQueryDiagnosticCode.SCORING_MODEL_UNSUPPORTED;
            case SCORING_RESULT_NON_FINITE -> SearchQueryDiagnosticCode.SCORING_RESULT_NON_FINITE;
            case SUCCESS -> throw new IllegalArgumentException("Successful exact execution has no diagnostic.");
        };
    }

    private record ResidentListExecutionSnapshot(ResidentQueryExecutionBarrel[] barrels) implements ExecutionSnapshot {

        private ResidentListExecutionSnapshot {
            barrels = Objects.requireNonNull(barrels, "barrels");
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
}

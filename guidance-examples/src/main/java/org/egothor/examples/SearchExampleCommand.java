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

package org.egothor.examples;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.scoring.ScoringOptions;

/**
 * Runnable GE5 search example command backed by one deterministic fixture corpus.
 *
 * <p>The command variants are deliberately fixed rather than accepting arbitrary query text. This
 * keeps the examples reproducible and prevents the Guidance Examples CLI from becoming a production
 * search tool or a general query-shell surface.</p>
 */
final class SearchExampleCommand implements GuidanceCommand {

    private final SearchExampleSpec spec;

    SearchExampleCommand(final SearchExampleSpec spec) {
        this.spec = java.util.Objects.requireNonNull(spec, "spec");
    }

    @Override
    public String name() {
        return this.spec.commandName();
    }

    @Override
    public String description() {
        return this.spec.description();
    }

    @Override
    public GuidanceCommandResult execute(final String[] args, final PrintWriter out, final PrintWriter err) {
        final Path indexPath = PersistentExampleSupport.parseIndexPath(args, this.spec.usage(), err);
        if (indexPath == null) {
            return GuidanceCommandResult.failure(this.spec.commandName() + ": missing index path");
        }
        try {
            PersistentExampleSupport.ensureIndexDirectory(indexPath);
            final List<DocumentMutation> mutations = SearchExampleDocuments.mutations();
            final PersistentExampleSupport.IndexingPhase indexingPhase =
                    PersistentExampleSupport.indexSearchExamplesAndClose(indexPath, mutations);
            renderSecondPhase(indexPath, out, indexingPhase);
            return GuidanceCommandResult.success(this.spec.commandName());
        } catch (final IOException exception) {
            err.println(this.spec.commandName() + " failed: " + exception.getClass().getSimpleName());
            return GuidanceCommandResult.failure(this.spec.commandName() + ": io-failure");
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println(this.spec.commandName() + " failed: invalid arguments.");
            return GuidanceCommandResult.failure(this.spec.commandName() + ": invalid-arguments");
        }
    }

    private void renderSecondPhase(
            final Path indexPath,
            final PrintWriter out,
            final PersistentExampleSupport.IndexingPhase indexingPhase) throws IOException {
        if (this.spec == SearchExampleSpec.PREFIX) {
            final PersistentExampleSupport.SearchPhase searchPhase = PersistentExampleSupport.reopenAndSearchPrefix(
                    indexPath,
                    this.spec.queryExpression(),
                    PersistentExampleSupport.searchExampleOptions());
            renderSearch(out, indexingPhase, searchPhase, this.spec.scoringModel());
            return;
        }
        if (this.spec == SearchExampleSpec.SCORING) {
            final PersistentExampleSupport.SearchPhase searchPhase = PersistentExampleSupport.reopenAndSearchQueryString(
                    indexPath,
                    this.spec.queryExpression(),
                    PersistentExampleSupport.searchExampleOptionsWithScoring(ScoringOptions.bm25(
                            ScoringOptions.DEFAULT_BM25_K1,
                            ScoringOptions.DEFAULT_BM25_B)));
            renderSearch(out, indexingPhase, searchPhase, this.spec.scoringModel());
            return;
        }
        if (this.spec == SearchExampleSpec.FAILURE_DIAGNOSTICS) {
            final PersistentExampleSupport.FailedQueryPhase failedQueryPhase =
                    PersistentExampleSupport.reopenAndCaptureFailedQuery(
                            indexPath,
                            this.spec.queryExpression(),
                            PersistentExampleSupport.recoveringSearchExampleOptions());
            SearchHitRenderer.renderFailedQueryOutput(
                    out,
                    this.spec.commandName(),
                    this.spec.exampleId(),
                    SearchExampleDocuments.FIXTURE_SET_ID,
                    this.spec.apiSurface(),
                    indexingPhase,
                    failedQueryPhase);
            return;
        }
        final PersistentExampleSupport.SearchPhase searchPhase = PersistentExampleSupport.reopenAndSearchQueryString(
                indexPath,
                this.spec.queryExpression(),
                PersistentExampleSupport.searchExampleOptions());
        renderSearch(out, indexingPhase, searchPhase, this.spec.scoringModel());
    }

    private void renderSearch(
            final PrintWriter out,
            final PersistentExampleSupport.IndexingPhase indexingPhase,
            final PersistentExampleSupport.SearchPhase searchPhase,
            final String scoringModel) {
        SearchHitRenderer.renderSearchExampleOutput(
                out,
                this.spec.commandName(),
                this.spec.exampleId(),
                SearchExampleDocuments.FIXTURE_SET_ID,
                this.spec.queryKind(),
                this.spec.apiSurface(),
                scoringModel,
                indexingPhase,
                searchPhase);
    }

    enum SearchExampleSpec {
        QUERY(
                GuidanceText.COMMAND_SEARCH_QUERY,
                GuidanceText.DESCRIPTION_SEARCH_QUERY,
                GuidanceText.USAGE_SEARCH_QUERY,
                "GE-SEARCH-QUERY-001",
                "query-string",
                "alpha beta",
                "SearchOptions.withQueryStringOptions(QueryStringSearchOptions.strictDefaultField)",
                "BM25"),
        PREFIX(
                GuidanceText.COMMAND_SEARCH_PREFIX,
                GuidanceText.DESCRIPTION_SEARCH_PREFIX,
                GuidanceText.USAGE_SEARCH_PREFIX,
                "GE-SEARCH-PREFIX-001",
                "prefix",
                "guid",
                "PrefixQuery with SearchRequest and SearchOptions",
                "BM25"),
        PHRASE(
                GuidanceText.COMMAND_SEARCH_PHRASE,
                GuidanceText.DESCRIPTION_SEARCH_PHRASE,
                GuidanceText.USAGE_SEARCH_PHRASE,
                "GE-SEARCH-PHRASE-001",
                "query-string-phrase",
                "\"alpha beta\"",
                "SearchOptions.withQueryStringOptions(QueryStringSearchOptions.strictDefaultField)",
                "BM25"),
        PROXIMITY(
                GuidanceText.COMMAND_SEARCH_PROXIMITY,
                GuidanceText.DESCRIPTION_SEARCH_PROXIMITY,
                GuidanceText.USAGE_SEARCH_PROXIMITY,
                "GE-SEARCH-PROXIMITY-001",
                "query-string-proximity",
                "[alpha 1 beta]",
                "SearchOptions.withQueryStringOptions(QueryStringSearchOptions.strictDefaultField)",
                "BM25"),
        SCORING(
                GuidanceText.COMMAND_SEARCH_SCORING,
                GuidanceText.DESCRIPTION_SEARCH_SCORING,
                GuidanceText.USAGE_SEARCH_SCORING,
                "GE-SEARCH-SCORING-001",
                "scoring-options",
                "alpha",
                "SearchOptions.withScoringOptions(ScoringOptions.bm25)",
                "BM25"),
        FAILURE_DIAGNOSTICS(
                GuidanceText.COMMAND_SEARCH_FAILURE_DIAGNOSTICS,
                GuidanceText.DESCRIPTION_SEARCH_FAILURE_DIAGNOSTICS,
                GuidanceText.USAGE_SEARCH_FAILURE_DIAGNOSTICS,
                "GE-SEARCH-FAILURE-DIAGNOSTICS-001",
                "failed-query-diagnostics",
                "alpha*beta",
                "UnsupportedQueryException.diagnostics with recovering query-string options",
                "none");

        private final String commandName;
        private final String description;
        private final String usage;
        private final String exampleId;
        private final String queryKind;
        private final String queryExpression;
        private final String apiSurface;
        private final String scoringModel;

        SearchExampleSpec(
                final String commandName,
                final String description,
                final String usage,
                final String exampleId,
                final String queryKind,
                final String queryExpression,
                final String apiSurface,
                final String scoringModel) {
            this.commandName = commandName;
            this.description = description;
            this.usage = usage;
            this.exampleId = exampleId;
            this.queryKind = queryKind;
            this.queryExpression = queryExpression;
            this.apiSurface = apiSurface;
            this.scoringModel = scoringModel;
        }

        String commandName() {
            return this.commandName;
        }

        String description() {
            return this.description;
        }

        String usage() {
            return this.usage;
        }

        String exampleId() {
            return this.exampleId;
        }

        String queryKind() {
            return this.queryKind;
        }

        String queryExpression() {
            return this.queryExpression;
        }

        String apiSurface() {
            return this.apiSurface;
        }

        String scoringModel() {
            return this.scoringModel;
        }
    }
}

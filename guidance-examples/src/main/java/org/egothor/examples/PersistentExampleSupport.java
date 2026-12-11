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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.query.SearchDiagnostics;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.scoring.ScoringOptions;
import org.egothor.kernel.api.identity.DocumentIdentityPolicy;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationExactKeywordFallback;
import org.egothor.kernel.api.identity.DocumentMutationResolverProfile;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.CanonicalTermEvidenceMode;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;
import org.egothor.kernel.resident.ResidentDiagnosticsSnapshot;
import org.egothor.kernel.resident.ResidentPersistentOpenOptions;
import org.egothor.kernel.resident.ResidentTankerKernelBuilder;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Shared helpers for deterministic persistence and exact-search guidance examples.
 *
 * <p>This class is intentionally a small reusable “how-to” layer for the example commands. It
 * centralizes only public facade APIs needed to consistently:</p>
 * <ul>
 *   <li>open or create a persistent index root,</li>
 *   <li>apply deterministic mutations with explicit schemas and analyzers,</li>
 *   <li>commit and reopen indexes across process calls (expressed in tests through the same JVM),</li>
 *   <li>build exact term queries for repeatable assertions.</li>
 * </ul>
 * <p>None of the helpers add kernel behavior; they only expose readable integration steps and stable
 * output-oriented checkpoints.</p>
 */
final class PersistentExampleSupport {

    /** Body field name used by all guidance fixtures. */
    static final String INDEX_BODY_FIELD_NAME = "body";
    /** Body field id is deliberately stable and reused across example flows. */
    static final int INDEX_BODY_FIELD_ID = 2;
    /** Field group used to present a body-oriented index field bucket. */
    static final String INDEX_BODY_FIELD_GROUP = "_text";

    /** Field capability label required by exact and full text examples in this module. */
    static final String FIELD_CAPABILITY_TEXT = "text";
    /** Document key policy identifier used by keyed examples. */
    static final String KEY_POLICY_ID = "guidance-examples-key-v1";
    /**
     * Deterministic analyzer anchor passed to term hashing.
     * Stable across runs to keep fixture hashes reproducible.
     */
    static final AnalyzerId KEY_HASH_ANCHOR = new AnalyzerId(0L, 0L, 0L, 0L);

    /** Default search page size for example read-back steps. */
    private static final int TOP_K = 10;
    /** Body field projection slot in {@link StaticFieldProjectionPlan}. */
    private static final int BODY_FIELD_INDEX = 0;
    /** Keeps lifecycle examples deterministic during update/delete probing. */
    private static final int MAX_CANDIDATE_COUNT = 1024;

    /** Shared hashing implementation so examples are deterministic and inexpensive. */
    private static final Fnv1aTermHashFunction HASH_FUNCTION = new Fnv1aTermHashFunction();
    /** Reused analyzer descriptor for consistency across all index variants. */
    private static final AnalyzerProfileDescriptor ANALYZER_DESCRIPTOR = analyzerDescriptor();
    /** Analyzer identity derived from descriptor; reused for deterministic term hashes. */
    private static final AnalyzerId ANALYZER_ID = ANALYZER_DESCRIPTOR.analyzerId();
    /** Analyzer descriptor used by public query-string and positional search examples. */
    private static final AnalyzerProfileDescriptor SEARCH_ANALYZER_DESCRIPTOR = searchAnalyzerDescriptor();
    /** Analyzer identity for GE5 query-string and positional search examples. */
    private static final AnalyzerId SEARCH_ANALYZER_ID = SEARCH_ANALYZER_DESCRIPTOR.analyzerId();
    /** Stable projection plan that keeps only body text indexed for tutorial fixtures. */
    private static final StaticFieldProjectionPlan PROJECTION_PLAN = projectionPlan();
    /** Search projection plan retaining public canonical term evidence for prefix examples. */
    private static final FieldProjectionPlan SEARCH_PROJECTION_PLAN = searchProjectionPlan();
    /** Small barrel settings tuned for example-sized deterministic datasets. */
    private static final ResidentBarrelConfig BARREL_CONFIG = new ResidentBarrelConfig(16, 1024, 64);
    /**
     * Barrel settings for indexing the module documentation corpus as source text.
     *
     * <p>The corpus contains more documents and terms than the tiny fixture commands, so this
     * public configuration raises only the example-side capacity limits required for that input.</p>
     */
    private static final ResidentBarrelConfig DOCUMENTATION_CORPUS_BARREL_CONFIG =
            new ResidentBarrelConfig(256, 250_000L, 32_768);
    /** Default K-merge arity used by documentation-corpus indexing with dynamization. */
    private static final int DOCUMENTATION_CORPUS_K_MERGE = 5;
    /** Search example capacity profile for the small positional/prefix fixture corpus. */
    private static final ResidentBarrelConfig SEARCH_BARREL_CONFIG = new ResidentBarrelConfig(16, 1024, 64);
    /** Baseline ingest profile reused across all commands. */
    private static final IngestProfile INGEST_PROFILE = IngestProfile.defaultProfile();
    /** Stable schema snapshot for all examples in this module. */
    private static final SchemaSnapshot SCHEMA_SNAPSHOT = schemaSnapshot();
    /** Search schema that enables prefix and positional examples without changing exact examples. */
    private static final SchemaSnapshot SEARCH_SCHEMA_SNAPSHOT = searchSchemaSnapshot();
    /** Default open options that expose deterministic exact-search behavior. */
    private static final ResidentPersistentOpenOptions OPEN_OPTIONS = openOptions();
    /** Open options for the larger source-documentation corpus example. */
    private static final ResidentPersistentOpenOptions OPEN_OPTIONS_DOCUMENTATION_CORPUS =
            openOptions(DOCUMENTATION_CORPUS_BARREL_CONFIG);
    /** Open options for documentation corpus indexing with key-based add-or-update semantics. */
    private static final ResidentPersistentOpenOptions OPEN_OPTIONS_DOCUMENTATION_CORPUS_WITH_KEY_RESOLUTION =
            openOptionsWithKeyResolution(DOCUMENTATION_CORPUS_BARREL_CONFIG);
    /** Open options for GE5 search examples requiring prefix and positional evidence. */
    private static final ResidentPersistentOpenOptions OPEN_OPTIONS_SEARCH = openOptionsForSearchExamples();
    /** Open options that additionally enable keyed document mutation profile. */
    private static final ResidentPersistentOpenOptions OPEN_OPTIONS_WITH_KEY_RESOLUTION = openOptionsWithKeyResolution();

    private PersistentExampleSupport() {
    }

    /**
     * Parse and validate command arguments of the form {@code <command> --index <path>}.
     *
     * <p>Validation is intentionally strict and small: exactly three tokens, explicit option name,
     * and a non-blank index path. Commands call this helper immediately so argument handling is
     * consistent across examples.</p>
     *
     * @param args raw command tokens for the current command.
     * @param usage fallback usage line to print on argument mismatch.
     * @param err output stream for argument diagnostics.
     * @return validated index path, or {@code null} when usage was printed.
     */
    static Path parseIndexPath(final String[] args, final String usage, final PrintWriter err) {
        if (args.length != 3) {
            err.println(usage);
            return null;
        }
        if (!GuidanceText.OPTION_INDEX_PATH.equals(args[1])) {
            err.println(usage);
            return null;
        }
        if (args[2] == null || args[2].isBlank()) {
            err.println(usage);
            return null;
        }
        return Path.of(args[2]);
    }

    /**
     * Ensure the index root directory exists before opening an index.
     *
     * <p>Creating directories is part of example scaffolding, not indexing semantics; it keeps the
     * command input tolerant for first-time and reused paths while preserving deterministic replay.</p>
     *
     * @param indexPath index root path supplied by the caller.
     * @throws IOException when the directory cannot be created.
     */
    static void ensureIndexDirectory(final Path indexPath) throws IOException {
        Files.createDirectories(indexPath);
    }

    /**
     * Open options that include document-key-aware mutation resolver profile.
     *
     * <p>Used by commands that exercise delete/update/add-or-update-by-key and cleanup scenarios.</p>
     */
    static ResidentPersistentOpenOptions openOptionsForDocumentKeyLifecycle() {
        return OPEN_OPTIONS_WITH_KEY_RESOLUTION;
    }

    /**
     * Open a persistent index, apply mutations, and commit.
     *
     * <p>This helper represents the "first open" phase for exact search examples. The close is
     * deterministic via try-with-resources so the second phase must reopen from disk.</p>
     *
     * @param indexPath index root path.
     * @param mutations deterministic mutations to apply.
     * @return execution summary including commit counters and the diagnostics snapshot captured before close.
     * @throws IOException when index operations cannot be completed.
     */
    static IndexingPhase indexAndClose(final Path indexPath, final List<DocumentMutation> mutations) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(indexPath, OPEN_OPTIONS)) {
            final IndexingResult indexingResult = kernel.applyMutations(mutations);
            final long generation = kernel.commit();
            return new IndexingPhase(
                    generation,
                    indexingResult.addedDocuments(),
                    indexingResult.deletedDocuments());
        }
    }

    /**
     * Open a persistent index with GE5 search capabilities, apply mutations, commit, and close.
     *
     * <p>This path uses only public facade configuration, but enables prefix and positional field
     * capabilities so the search examples can demonstrate supported query families without
     * changing the earlier exact-search fixtures.</p>
     *
     * @param indexPath index root path.
     * @param mutations deterministic mutations to apply.
     * @return phase summary including commit generation and mutation counters.
     * @throws IOException when index operations cannot be completed.
     */
    static IndexingPhase indexSearchExamplesAndClose(
            final Path indexPath,
            final List<DocumentMutation> mutations) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(indexPath, OPEN_OPTIONS_SEARCH)) {
            final IndexingResult indexingResult = kernel.applyMutations(mutations);
            final long generation = kernel.commit();
            return new IndexingPhase(
                    generation,
                    indexingResult.addedDocuments(),
                    indexingResult.deletedDocuments());
        }
    }

    /**
     * Open a persistent index for the documentation corpus, apply mutations, commit, and close.
     *
     * <p>This variant uses the same public schema, projection, analyzer, and persistence APIs as
     * the small fixture examples, but with public capacity settings sized for the source Markdown
     * documentation corpus.</p>
     *
     * @param indexPath index root path.
     * @param mutations deterministic mutations to apply.
     * @return phase summary including commit generation and mutation counters.
     * @throws IOException when index operations cannot be completed.
     */
    static IndexingPhase indexDocumentationCorpusAndClose(
            final Path indexPath,
            final List<DocumentMutation> mutations) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                indexPath,
                OPEN_OPTIONS_DOCUMENTATION_CORPUS)) {
            final IndexingResult indexingResult = kernel.applyMutations(mutations);
            final long generation = kernel.commit();
            return new IndexingPhase(
                    generation,
                    indexingResult.addedDocuments(),
                    indexingResult.deletedDocuments());
        }
    }

    /**
     * Open a persistent index for the documentation corpus, enable K-merge capacity-stratified
     * dynamization, apply mutations, commit, and close.
     *
     * <p>The provided {@code kMergeArity} is forwarded to
     * {@link ResidentTankerKernelBuilder#withKMergeCapacityDynamization(int)} and is validated by the
     * same internal planner-family limits.</p>
     *
     * @param indexPath index root path.
     * @param mutations deterministic mutations to apply.
     * @param kMergeArity requested K-merge arity.
     * @return phase summary including commit generation and mutation counters.
     * @throws IOException when index operations cannot be completed.
     */
    static DocumentationCorpusIndexingExecution indexDocumentationCorpusAndCloseWithKMergeCapacityDynamization(
            final Path indexPath,
            final List<DocumentInput> documentInputs,
            final int kMergeArity) throws IOException {
        return indexDocumentationCorpusAndCloseWithKMergeCapacityDynamization(
                indexPath,
                documentInputs,
                kMergeArity,
                true);
    }

    static DocumentationCorpusIndexingExecution indexDocumentationCorpusAndCloseWithKMergeCapacityDynamization(
            final Path indexPath,
            final List<DocumentInput> documentInputs,
            final int kMergeArity,
            final boolean useAssemblerBuffering) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernelBuilder.persistent(
                indexPath,
                OPEN_OPTIONS_DOCUMENTATION_CORPUS_WITH_KEY_RESOLUTION)
                .withAddMutationBuffering(useAssemblerBuffering)
                .withKMergeCapacityDynamization(kMergeArity)
                .build()) {
            final DocumentKeyAddOrUpdateResult indexingResult =
                    kernel.addOrUpdateDocumentsByDocumentKey(documentInputs);
            final long generation = kernel.commit();
            final IndexingPhase indexingPhase =
                    new IndexingPhase(generation, indexingResult.addedDocuments(), indexingResult.deletedDocuments());
            final ResidentDiagnosticsSnapshot diagnostics = kernel.diagnostics();
            return new DocumentationCorpusIndexingExecution(indexingPhase, diagnostics);
        }
    }

    /**
     * Open a persistent index for the documentation corpus, enable Galambos-1998
     * dynamization using the default policy, apply mutations, commit, and close.
     *
     * @param indexPath index root path.
     * @param mutations deterministic mutations to apply.
     * @return phase summary including commit generation and mutation counters.
     * @throws IOException when index operations cannot be completed.
     */
    static DocumentationCorpusIndexingExecution indexDocumentationCorpusAndCloseWithGalambos1998Dynamization(
            final Path indexPath,
            final List<DocumentInput> documentInputs) throws IOException {
        return indexDocumentationCorpusAndCloseWithGalambos1998Dynamization(
                indexPath,
                documentInputs,
                true);
    }

    static DocumentationCorpusIndexingExecution indexDocumentationCorpusAndCloseWithGalambos1998Dynamization(
            final Path indexPath,
            final List<DocumentInput> documentInputs,
            final boolean useAssemblerBuffering) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernelBuilder.persistent(
                indexPath,
                OPEN_OPTIONS_DOCUMENTATION_CORPUS_WITH_KEY_RESOLUTION)
                .withAddMutationBuffering(useAssemblerBuffering)
                .withGalambos1998Dynamization()
                .build()) {
            final DocumentKeyAddOrUpdateResult indexingResult =
                    kernel.addOrUpdateDocumentsByDocumentKey(documentInputs);
            final long generation = kernel.commit();
            final IndexingPhase indexingPhase =
                    new IndexingPhase(generation, indexingResult.addedDocuments(), indexingResult.deletedDocuments());
            final ResidentDiagnosticsSnapshot diagnostics = kernel.diagnostics();
            return new DocumentationCorpusIndexingExecution(indexingPhase, diagnostics);
        }
    }

    /**
     * Opens a persistent target index for the document-server-backed documentation demo.
     *
     * <p>The returned kernel uses the same public documentation-corpus capacity profile as the
     * direct/raw documentation indexing example. The caller owns closing and committing the kernel.
     * This helper adds no target-index authorization behavior; it only exposes the existing
     * example-owned persistent writer boundary to the K11l command.</p>
     *
     * @param indexPath target index root path.
     * @return opened persistent target kernel.
     * @throws IOException when the target index cannot be opened.
     */
    static ResidentTankerKernel openDocumentationCorpusTargetIndex(final Path indexPath) throws IOException {
        return ResidentTankerKernel.openPersistent(indexPath, OPEN_OPTIONS_DOCUMENTATION_CORPUS);
    }

    /** Default K-merge arity used for documentation-corpus indexing with dynamization. */
    static int documentationCorpusKMergeArity() {
        return DOCUMENTATION_CORPUS_K_MERGE;
    }

    /**
     * Documentation-corpus indexing execution summary.
     *
     * <p>The execution record carries both first-open commit counters and that same open's diagnostics
     * so callers can report stable per-command status without reopening a new kernel instance and
     * losing runtime-only state such as the last dynamization trigger result.</p>
     */
    static record DocumentationCorpusIndexingExecution(
            IndexingPhase indexingPhase,
            ResidentDiagnosticsSnapshot diagnostics) {
    }

    /**
     * Reopen a persisted index and execute an exact query.
     *
     * @param indexPath index root path.
     * @param searchTerm exact term expected by fixtures.
     * @return search snapshot including reopen generation and result payload.
     * @throws IOException when reopen or search fails.
     */
    static SearchPhase reopenAndSearch(final Path indexPath, final String searchTerm) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(indexPath, OPEN_OPTIONS)) {
            final SearchResult result = kernel.search(queryForSearchTerm(searchTerm));
            final long generation = kernel.activeManifest().generation().value();
            return new SearchPhase(generation, searchTerm, result);
        }
    }

    /**
     * Reopen a persisted documentation-corpus index and execute deterministic exact probes.
     *
     * @param indexPath index root path.
     * @param searchTerms exact terms expected by the documentation corpus.
     * @return search snapshots in caller-supplied probe order.
     * @throws IOException when reopen or search fails.
     */
    static List<SearchPhase> reopenAndSearchDocumentationCorpus(
            final Path indexPath,
            final List<String> searchTerms) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                indexPath,
                OPEN_OPTIONS_DOCUMENTATION_CORPUS)) {
            final List<SearchPhase> phases = new java.util.ArrayList<>(searchTerms.size());
            final long generation = kernel.activeManifest().generation().value();
            for (final String searchTerm : searchTerms) {
                final SearchResult result = kernel.search(queryForSearchTerm(searchTerm));
                phases.add(new SearchPhase(generation, searchTerm, result));
            }
            return List.copyOf(phases);
        }
    }

    /**
     * Reopen a persisted index with keyed document mutation profile and execute an exact query.
     *
     * <p>Document-key lifecycle and cleanup examples use this path so the same run-time resolver
     * settings are used for lifecycle operations and subsequent verification queries.</p>
     *
     * @param indexPath index root path.
     * @param searchTerm exact term expected by fixtures.
     * @return search snapshot including reopen generation and result payload.
     * @throws IOException when reopen or search fails.
     */
    static SearchPhase reopenAndSearchWithDocumentKeyLifecycle(final Path indexPath, final String searchTerm) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                indexPath,
                OPEN_OPTIONS_WITH_KEY_RESOLUTION)) {
            final SearchResult result = kernel.search(queryForSearchTerm(searchTerm));
            final long generation = kernel.activeManifest().generation().value();
            return new SearchPhase(generation, searchTerm, result);
        }
    }

    /**
     * Reopen a GE5 search example index and execute a public query-string expression.
     *
     * @param indexPath index root path.
     * @param queryExpression query-string expression fixed by the example command.
     * @param options public search options for the example.
     * @return search snapshot including reopen generation and result payload.
     * @throws IOException when reopen or search fails.
     */
    static SearchPhase reopenAndSearchQueryString(
            final Path indexPath,
            final String queryExpression,
            final SearchOptions options) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(indexPath, OPEN_OPTIONS_SEARCH)) {
            final SearchResult result = kernel.search(queryExpression, TOP_K, options);
            final long generation = kernel.activeManifest().generation().value();
            return new SearchPhase(generation, queryExpression, result);
        }
    }

    /**
     * Reopen a GE5 search example index and execute a public direct prefix query.
     *
     * @param indexPath index root path.
     * @param prefix normalized prefix text fixed by the example command.
     * @param options public search options for the example.
     * @return search snapshot including reopen generation and result payload.
     * @throws IOException when reopen or search fails.
     */
    static SearchPhase reopenAndSearchPrefix(
            final Path indexPath,
            final String prefix,
            final SearchOptions options) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(indexPath, OPEN_OPTIONS_SEARCH)) {
            final byte[] normalizedPrefix = prefix.getBytes(StandardCharsets.UTF_8);
            final SearchResult result = kernel.search(new SearchRequest(
                    new PrefixQuery(INDEX_BODY_FIELD_ID, normalizedPrefix),
                    TOP_K,
                    options));
            final long generation = kernel.activeManifest().generation().value();
            return new SearchPhase(generation, prefix, result);
        }
    }

    /**
     * Reopen a GE5 search example index and capture a controlled query failure.
     *
     * @param indexPath index root path.
     * @param queryExpression unsupported query expression fixed by the example command.
     * @param options public search options for the example.
     * @return safe public diagnostic summary.
     * @throws IOException when reopen fails.
     */
    static FailedQueryPhase reopenAndCaptureFailedQuery(
            final Path indexPath,
            final String queryExpression,
            final SearchOptions options) throws IOException {
        try (final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(indexPath, OPEN_OPTIONS_SEARCH)) {
            final long generation = kernel.activeManifest().generation().value();
            try {
                kernel.search(queryExpression, TOP_K, options);
                return new FailedQueryPhase(generation, queryExpression, SearchDiagnostics.empty(), "none");
            } catch (final UnsupportedQueryException exception) {
                return new FailedQueryPhase(
                        generation,
                        queryExpression,
                        exception.diagnostics(),
                        exception.getClass().getSimpleName());
            }
        }
    }

    /**
     * Public search options used by GE5 query-string, prefix, phrase, and proximity examples.
     */
    static SearchOptions searchExampleOptions() {
        return SearchOptions.defaults().withQueryStringOptions(
                QueryStringSearchOptions.strictDefaultField(INDEX_BODY_FIELD_NAME));
    }

    /**
     * Public search options with an explicit scoring model used by the scoring example.
     */
    static SearchOptions searchExampleOptionsWithScoring(final ScoringOptions scoringOptions) {
        return searchExampleOptions().withScoringOptions(scoringOptions);
    }

    /**
     * Public recovering query-string options used only for the controlled failure diagnostics
     * example.
     */
    static SearchOptions recoveringSearchExampleOptions() {
        return SearchOptions.defaults().withQueryStringOptions(
                QueryStringSearchOptions.recoveringDefaultField(INDEX_BODY_FIELD_NAME));
    }

    /**
     * Build the exact-query request object used in all guidance flows.
     *
     * <p>Exact term search is used in this slice as the simplest deterministic retrieval mode before
     * query-string/prefix/phrase/proximity examples are introduced.</p>
     */
    private static SearchRequest queryForSearchTerm(final String searchTerm) {
        return new SearchRequest(new ExactTermQuery(exactTermKey(searchTerm)), TOP_K);
    }

    /**
     * Convert a literal term into an index key using the same analyzer id and hasher as indexing.
     *
     * <p>Exact-term lookups intentionally reuse the same projection and analyzer settings so query
     * keys stay aligned with indexed fixture material.</p>
     */
    private static FieldTermKey exactTermKey(final String term) {
        final byte[] termBytes = term.getBytes(StandardCharsets.UTF_8);
        return FieldTermKey.of(INDEX_BODY_FIELD_ID, termHash(ANALYZER_ID, termBytes));
    }

    /**
     * Compute deterministic term hash for exact-query keys.
     */
    private static TermHash termHash(final AnalyzerId analyzerId, final byte[] termBytes) {
        return HASH_FUNCTION.hash(analyzerId, termBytes, 0, termBytes.length);
    }

    /**
     * Build default open options shared by simple exact-index examples.
     */
    private static ResidentPersistentOpenOptions openOptions() {
        return openOptions(BARREL_CONFIG);
    }

    /**
     * Build open options for a caller-supplied public resident-barrel capacity profile.
     */
    private static ResidentPersistentOpenOptions openOptions(final ResidentBarrelConfig barrelConfig) {
        return ResidentPersistentOpenOptions.defaults(
                PROJECTION_PLAN,
                HASH_FUNCTION,
                INGEST_PROFILE,
                barrelConfig,
                SCHEMA_SNAPSHOT,
                ResidentPersistentCompatibilityMetadata.derive(
                        SCHEMA_SNAPSHOT,
                        FIELD_CAPABILITY_TEXT,
                        0,
                        "fnv1a-default",
                        "projection-body-v1",
                        INGEST_PROFILE,
                        barrelConfig));
    }

    /**
     * Build open options for GE5 examples that need prefix and positional search evidence.
     */
    private static ResidentPersistentOpenOptions openOptionsForSearchExamples() {
        return ResidentPersistentOpenOptions.defaults(
                SEARCH_PROJECTION_PLAN,
                HASH_FUNCTION,
                INGEST_PROFILE,
                SEARCH_BARREL_CONFIG,
                SEARCH_SCHEMA_SNAPSHOT,
                ResidentPersistentCompatibilityMetadata.derive(
                        SEARCH_SCHEMA_SNAPSHOT,
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "projection-body-ge5-search-v1",
                        INGEST_PROFILE,
                        SEARCH_BARREL_CONFIG));
    }

    /**
     * Build open options that include resolver policy required for keyed document lifecycle flows.
     */
    private static ResidentPersistentOpenOptions openOptionsWithKeyResolution() {
        return openOptionsWithKeyResolution(BARREL_CONFIG);
    }

    /**
     * Build open options that include resolver policy required for keyed document lifecycle flows and a
     * caller-provided barrel capacity profile.
     */
    private static ResidentPersistentOpenOptions openOptionsWithKeyResolution(final ResidentBarrelConfig barrelConfig) {
        return ResidentPersistentOpenOptions.defaults(
                PROJECTION_PLAN,
                HASH_FUNCTION,
                INGEST_PROFILE,
                barrelConfig,
                SCHEMA_SNAPSHOT,
                ResidentPersistentCompatibilityMetadata.derive(
                        SCHEMA_SNAPSHOT,
                        FIELD_CAPABILITY_TEXT,
                        0,
                        "fnv1a-default",
                        "projection-body-v1",
                        INGEST_PROFILE,
                        barrelConfig),
                resolverProfileForDocumentKeyLifecycle());
    }

    /**
     * Resolver profile for keyed delete/update/add-or-update example commands.
     *
     * <p>The identity policy is explicit (policy identifier + uniqueness semantics) so keys are
     * reproducible and lookup/update calls are unambiguous for the fixture corpus.</p>
     */
    private static DocumentMutationResolverProfile resolverProfileForDocumentKeyLifecycle() {
        return DocumentMutationResolverProfile.barrelLocalIndexWithExactKeywordFallback(
                new DocumentIdentityPolicy(
                        KEY_POLICY_ID,
                        DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                        DocumentKeyCollisionPolicy.FAST_HASH_ONLY),
                new DocumentMutationExactKeywordFallback(INDEX_BODY_FIELD_ID, false),
                MAX_CANDIDATE_COUNT);
    }

    /**
     * Project only the body field and keep tokenization settings explicit for stable example behavior.
     */
    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                INDEX_BODY_FIELD_NAME,
                INDEX_BODY_FIELD_ID,
                ANALYZER_ID,
                BODY_FIELD_INDEX,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    /**
     * Search projection plan that retains public canonical term evidence for prefix lexicon rebuild.
     */
    private static FieldProjectionPlan searchProjectionPlan() {
        return new SearchFieldProjectionPlan(new StaticFieldProjectionPlan(List.of(new FieldProjection(
                INDEX_BODY_FIELD_NAME,
                INDEX_BODY_FIELD_ID,
                SEARCH_ANALYZER_ID,
                BODY_FIELD_INDEX,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE))));
    }

    /**
     * Stable schema with one indexed body field and a simple analyzer profile.
     */
    private static SchemaSnapshot schemaSnapshot() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(INDEX_BODY_FIELD_ID),
                        INDEX_BODY_FIELD_NAME,
                        ANALYZER_ID,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                        FieldStatisticsProfile.measuredInt32FieldLength())),
                List.of(new FieldGroup(INDEX_BODY_FIELD_GROUP, List.of(new FieldId(INDEX_BODY_FIELD_ID)))),
                List.of(ANALYZER_DESCRIPTOR));
    }

    /**
     * Stable search schema with exact, full-text, prefix, and positional body capabilities.
     */
    private static SchemaSnapshot searchSchemaSnapshot() {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(INDEX_BODY_FIELD_ID),
                        INDEX_BODY_FIELD_NAME,
                        SEARCH_ANALYZER_ID,
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.PREFIX_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH),
                        FieldStatisticsProfile.measuredInt32FieldLength())),
                List.of(new FieldGroup(INDEX_BODY_FIELD_GROUP, List.of(new FieldId(INDEX_BODY_FIELD_ID)))),
                List.of(SEARCH_ANALYZER_DESCRIPTOR));
    }

    /**
     * Analyzer descriptor used by all examples so term hashing and query parsing remain stable.
     */
    private static AnalyzerProfileDescriptor analyzerDescriptor() {
        return new AnalyzerProfileDescriptor(
                "guidance-examples-analyzer-v1",
                FormatTokenizerDescriptor.plainText("identity-config-v1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    /**
     * Analyzer descriptor aligned with public query-string binding and positional normalization.
     */
    private static AnalyzerProfileDescriptor searchAnalyzerDescriptor() {
        return new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        "maxTokenUtf8Bytes",
                        "64",
                        "apostrophePolicy",
                        "delimiter",
                        "hyphenPolicy",
                        "delimiter",
                        "underscorePolicy",
                        "delimiter")),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    static record IndexingPhase(long generation, long addedDocuments, long deletedDocuments) {
    }

    static record SearchPhase(long generation, String queryTerm, SearchResult result) {
    }

    static record FailedQueryPhase(
            long generation,
            String queryExpression,
            SearchDiagnostics diagnostics,
            String exceptionClassName) {
    }

    private static final class SearchFieldProjectionPlan implements FieldProjectionPlan {

        private final StaticFieldProjectionPlan delegate;

        private SearchFieldProjectionPlan(final StaticFieldProjectionPlan delegate) {
            this.delegate = delegate;
        }

        @Override
        public int routeCount(final String sourceFieldName) {
            return this.delegate.routeCount(sourceFieldName);
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            return this.delegate.route(sourceFieldName, routeOrdinal);
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(
                final int targetFieldId,
                final AnalyzerId analyzerId) {
            if (targetFieldId == INDEX_BODY_FIELD_ID && SEARCH_ANALYZER_ID.equals(analyzerId)) {
                return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
            }
            return CanonicalTermEvidenceMode.NONE;
        }
    }
}

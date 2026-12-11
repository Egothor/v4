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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.egothor.kernel.api.diagnostics.DiagnosticMessage;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.resident.ResidentDiagnosticsSnapshot;

/**
 * Indexes the guidance source Markdown documentation corpus and runs exact search probes.
 *
 * <p>The command maps to {@code GE-DOCS-CORPUS-EXACT-001}. It demonstrates an external-integrator
 * flow: load source Markdown as ordinary UTF-8 text, convert records to public {@code DocumentInput}
 * values, commit the persistent index, close it, reopen it, and run deterministic exact searches.
 * It does not parse Markdown and does not inspect generated site output.</p>
 */
final class IndexDocumentationCorpusCommand implements GuidanceCommand {

    /** Example identifier surfaced in command output and catalog entries. */
    private static final String EXAMPLE_ID = "GE-DOCS-CORPUS-EXACT-001";
    /** Stable exact probes expected to appear in the guidance documentation corpus. */
    private static final List<String> SEARCH_PROBES = List.of("metadata", "exact", "cleanup");
    /** Strategy key constant in dynamization spec. */
    private static final String STRATEGY_KEY = "strategy=";
    /** Strategy arity key constant in dynamization spec. */
    private static final String STRATEGY_ARITY_KEY = "strategy-arity=";
    /** Strategy marker for k-merge capacity strategy specification. */
    private static final String STRATEGY_K_MERGE = "k-merge-capacity";
    /** Strategy marker for Galambos-1998 strategy specification. */
    private static final String STRATEGY_GALAMBOS_1998 = "galambos-1998";
    /** Minimum arity accepted by k-merge strategy config in this example parser. */
    private static final int MINIMUM_K_MERGE_ARITY = 2;
    /** Ingest mode selector constant for buffered assembler behavior. */
    private static final String INGEST_MODE_BUFFERED = "buffered";
    /** Ingest mode selector constant for single-doc barrel publication behavior. */
    private static final String INGEST_MODE_SINGLE = "single";
    /** Default ingest mode for this command. */
    private static final IngestMode DEFAULT_INGEST_MODE = IngestMode.BUFFERED;

    @Override
    public String name() {
        return GuidanceText.COMMAND_INDEX_DOCS_CORPUS;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_INDEX_DOCS_CORPUS;
    }

    /**
     * Run the source-documentation corpus indexing example.
     *
     * @param args command tokens.
     * @param out normal output.
     * @param err diagnostics.
     * @return command result for launcher boundary.
     */
    @Override
    public GuidanceCommandResult execute(final String[] args, final PrintWriter out, final PrintWriter err) {
        final ParsedArguments parsedArguments = parseArguments(args, err);
        if (parsedArguments == null) {
            return GuidanceCommandResult.failure("index-docs-corpus: invalid arguments");
        }

        try {
            PersistentExampleSupport.ensureIndexDirectory(parsedArguments.indexPath());
            final List<GuidanceDocumentationDocument> documents =
                    GuidanceDocumentationCorpusLoader.load(parsedArguments.docsRoot());
            final List<DocumentInput> documentInputs = DocumentationCorpusDocumentInputs.documents(documents);
            final PersistentExampleSupport.DocumentationCorpusIndexingExecution indexingExecution =
                    executeDocumentationCorpusIndexing(
                            parsedArguments.indexPath(),
                            documentInputs,
                            parsedArguments.dynamizationConfiguration(),
                            parsedArguments.ingestMode());
            final ResidentDiagnosticsSnapshot indexingDiagnostics =
                    indexingExecution.diagnostics();
            final List<PersistentExampleSupport.SearchPhase> searchPhases =
                    PersistentExampleSupport.reopenAndSearchDocumentationCorpus(
                            parsedArguments.indexPath(),
                            SEARCH_PROBES);
            renderOutput(
                    out,
                    parsedArguments,
                    documents.size(),
                    indexingExecution.indexingPhase(),
                    indexingDiagnostics,
                    searchPhases);
            return GuidanceCommandResult.success("index-docs-corpus");
        } catch (final IOException ioException) {
            err.println("index-docs-corpus failed: " + ioException.getClass().getSimpleName());
            return GuidanceCommandResult.failure("index-docs-corpus: io-failure");
        } catch (final IllegalArgumentException | IllegalStateException runtimeException) {
            err.println("index-docs-corpus failed: invalid documentation corpus or index state.");
            return GuidanceCommandResult.failure("index-docs-corpus: invalid-input");
        }
    }

    private static void renderOutput(
            final PrintWriter out,
            final ParsedArguments parsedArguments,
            final int documentCount,
            final PersistentExampleSupport.IndexingPhase indexingPhase,
            final ResidentDiagnosticsSnapshot indexingDiagnostics,
            final List<PersistentExampleSupport.SearchPhase> searchPhases) {
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS + ": example-id=" + EXAMPLE_ID);
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS + ": docs-root-mode=" + parsedArguments.docsRootMode());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS
                + ": markdown-input=source-utf8-text-not-markdown-parser-feature");
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS
                + ": dynamization=" + parsedArguments.dynamizationConfiguration().strategyLine());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS
                + ": ingest-mode=" + parsedArguments.ingestMode().token());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS + ": document-count=" + documentCount);
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS + ": phase=first-open");
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS + ": first-open-generation=" + indexingPhase.generation());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS
                + ": first-open-added-documents=" + indexingPhase.addedDocuments());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS
                + ": first-open-deleted-documents=" + indexingPhase.deletedDocuments());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS
                + ": first-open-active-barrels=" + indexingDiagnostics.manifest().activeBarrelCount());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS
                + ": first-open-manifest-live-documents="
                + indexingDiagnostics.manifest().liveDocumentCount());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS
                + ": first-open-manifest-deleted-documents="
                + indexingDiagnostics.manifest().deletedDocumentCount());
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS + ": dynamization-last-trigger="
                + dynamizationMessage(
                        indexingDiagnostics.messages(),
                        "resident.dynamization.last-trigger",
                        "not available"));
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS + ": dynamization-last-publication="
                + dynamizationMessage(
                        indexingDiagnostics.messages(),
                        "resident.dynamization.last-publication",
                        "not available"));
        out.println(GuidanceText.COMMAND_INDEX_DOCS_CORPUS + ": phase=reopen-open");
        for (int index = 0; index < searchPhases.size(); index++) {
            SearchHitRenderer.renderSearchPhaseOutput(
                    out,
                    GuidanceText.COMMAND_INDEX_DOCS_CORPUS,
                    "exact-probe-" + index,
                    searchPhases.get(index),
                    true);
        }
    }

    private static String dynamizationMessage(
            final List<DiagnosticMessage> messages,
            final String messageCode,
            final String fallback) {
        for (final DiagnosticMessage message : messages) {
            if (messageCode.equals(message.code())) {
                return message.message();
            }
        }
        return fallback;
    }

    private static ParsedArguments parseArguments(final String[] args, final PrintWriter err) {
        Path indexPath = null;
        Path docsRoot = null;
        String docsRootMode = "default";
        DynamizationConfiguration dynamizationConfiguration = defaultDynamization();
        boolean explicitDynamization = false;
        IngestMode ingestMode = DEFAULT_INGEST_MODE;
        boolean explicitIngestMode = false;

        int index = 1;
        while (index < args.length) {
            final String optionToken = args[index];
            if (optionToken == null || optionToken.isBlank()) {
                err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                return null;
            }

            final String option;
            final String value;
            final int equalsIndex = optionToken.indexOf('=');
            if (equalsIndex >= 0) {
                if (equalsIndex == 0 || equalsIndex == optionToken.length() - 1) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                option = optionToken.substring(0, equalsIndex);
                value = optionToken.substring(equalsIndex + 1);
                index += 1;
            } else {
                if (index + 1 >= args.length) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                option = optionToken;
                value = args[index + 1];
                index += 2;
            }

            if (value == null || value.isBlank()) {
                err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                return null;
            }

            if (GuidanceText.OPTION_INDEX_PATH.equals(option)) {
                if (indexPath != null) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                indexPath = parsePath(value, err);
                if (indexPath == null) {
                    return null;
                }
            } else if (GuidanceText.OPTION_DOCS_PATH.equals(option)) {
                if (docsRoot != null) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                docsRoot = parsePath(value, err);
                if (docsRoot == null) {
                    return null;
                }
                docsRootMode = "supplied";
            } else if (GuidanceText.OPTION_DYNAMIZATION.equals(option)) {
                if (explicitDynamization) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                dynamizationConfiguration = parseDynamization(value, err);
                if (dynamizationConfiguration == null) {
                    return null;
                }
                explicitDynamization = true;
            } else if (GuidanceText.OPTION_INGEST_MODE.equals(option)) {
                if (explicitIngestMode) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                ingestMode = parseIngestMode(value, err);
                if (ingestMode == null) {
                    return null;
                }
                explicitIngestMode = true;
            } else {
                err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                return null;
            }
        }

        if (indexPath == null) {
            err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
            return null;
        }
        if (docsRoot == null) {
            docsRoot = resolveDefaultDocsRoot();
            if (docsRoot == null) {
                err.println("Default guidance documentation root was not found.");
                return null;
            }
        } else if (!Files.exists(docsRoot)) {
            err.println("Supplied guidance documentation root does not exist.");
            return null;
        } else if (!Files.isDirectory(docsRoot)) {
            err.println("Supplied guidance documentation root must be a directory.");
            return null;
        }
        return new ParsedArguments(indexPath, docsRoot, docsRootMode, dynamizationConfiguration, ingestMode);
    }

    private static DynamizationConfiguration parseDynamization(final String value, final PrintWriter err) {
        final String[] values = value.split(",");
        String strategy = null;
        Integer strategyArity = null;

        for (final String entry : values) {
            if (entry == null || entry.isBlank()) {
                err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                return null;
            }
            if (entry.startsWith(STRATEGY_KEY)) {
                if (strategy != null) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                strategy = entry.substring(STRATEGY_KEY.length());
            } else if (entry.startsWith(STRATEGY_ARITY_KEY)) {
                if (strategyArity != null) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                final String rawArity = entry.substring(STRATEGY_ARITY_KEY.length());
                if (rawArity == null || rawArity.isBlank()) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
                try {
                    strategyArity = Integer.valueOf(rawArity);
                } catch (final NumberFormatException numberFormatException) {
                    err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                    return null;
                }
            } else {
                err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                return null;
            }
        }

        if (strategy == null) {
            err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
            return null;
        }
        if (STRATEGY_K_MERGE.equals(strategy)) {
            if (strategyArity == null || strategyArity.intValue() < MINIMUM_K_MERGE_ARITY) {
                err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                return null;
            }
            return new DynamizationConfiguration(
                    DynamizationStrategy.K_MERGE_CAPACITY,
                    strategyArity,
                    STRATEGY_KEY + strategy + "," + STRATEGY_ARITY_KEY + strategyArity);
        }
        if (STRATEGY_GALAMBOS_1998.equals(strategy)) {
            if (strategyArity != null) {
                err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
                return null;
            }
            return new DynamizationConfiguration(
                    DynamizationStrategy.GALAMBOS_1998,
                    null,
                    STRATEGY_KEY + strategy);
        }
        err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
        return null;
    }

    private static IngestMode parseIngestMode(final String value, final PrintWriter err) {
        if (value == null || value.isBlank()) {
            err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
            return null;
        }
        final String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (INGEST_MODE_BUFFERED.equals(normalized)) {
            return IngestMode.BUFFERED;
        }
        if (INGEST_MODE_SINGLE.equals(normalized)) {
            return IngestMode.SINGLE;
        }
        err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
        return null;
    }

    private static DynamizationConfiguration defaultDynamization() {
        final int defaultArity = PersistentExampleSupport.documentationCorpusKMergeArity();
        return new DynamizationConfiguration(
                DynamizationStrategy.K_MERGE_CAPACITY,
                defaultArity,
                STRATEGY_KEY + STRATEGY_K_MERGE + "," + STRATEGY_ARITY_KEY + defaultArity);
    }

    private static PersistentExampleSupport.DocumentationCorpusIndexingExecution executeDocumentationCorpusIndexing(
            final Path indexPath,
            final List<DocumentInput> documentInputs,
            final DynamizationConfiguration dynamizationConfiguration,
            final IngestMode ingestMode) throws IOException {
        if (dynamizationConfiguration.strategy() == DynamizationStrategy.GALAMBOS_1998) {
            return PersistentExampleSupport.indexDocumentationCorpusAndCloseWithGalambos1998Dynamization(
                    indexPath,
                    documentInputs,
                    ingestMode.useAssemblerBuffering());
        }
        return PersistentExampleSupport.indexDocumentationCorpusAndCloseWithKMergeCapacityDynamization(
                indexPath,
                documentInputs,
                dynamizationConfiguration.kMergeArity(),
                ingestMode.useAssemblerBuffering());
    }

    private static Path parsePath(final String value, final PrintWriter err) {
        try {
            return Path.of(value);
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println(GuidanceText.USAGE_INDEX_DOCS_CORPUS);
            return null;
        }
    }

    static Path resolveDefaultDocsRoot() {
        final Path cwd = Path.of(System.getProperty("user.dir"));
        final Path repositoryMode = cwd.resolve("guidance-examples").resolve("docs");
        if (Files.isDirectory(repositoryMode)) {
            return repositoryMode;
        }
        final Path moduleMode = cwd.resolve("docs");
        if (Files.isDirectory(moduleMode)) {
            return moduleMode;
        }
        return null;
    }

    private record ParsedArguments(
            Path indexPath,
            Path docsRoot,
            String docsRootMode,
            DynamizationConfiguration dynamizationConfiguration,
            IngestMode ingestMode) {
    }

    private record DynamizationConfiguration(
            DynamizationStrategy strategy,
            Integer kMergeArity,
            String strategyLine) {
    }

    private enum DynamizationStrategy {
        K_MERGE_CAPACITY,
        GALAMBOS_1998
    }

    private enum IngestMode {
        BUFFERED(INGEST_MODE_BUFFERED, true),
        SINGLE(INGEST_MODE_SINGLE, false);

        private final String token;
        private final boolean useAssemblerBuffering;

        IngestMode(final String token, final boolean useAssemblerBuffering) {
            this.token = token;
            this.useAssemblerBuffering = useAssemblerBuffering;
        }

        String token() {
            return this.token;
        }

        boolean useAssemblerBuffering() {
            return this.useAssemblerBuffering;
        }
    }
}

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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadiness;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.resident.ResidentDiagnosticsSnapshot;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Runnable K11l document-server-backed documentation demo command.
 *
 * <p>The command uses only supported public/facade APIs: source documents are stored through
 * {@link DocumentServerSourceKeyRuntime}, indexed through
 * {@link DocumentServerIndexFromSourceRuntime}, searched through the resident kernel public API,
 * and materialized through the K11k facade. It intentionally does not add an HTTP
 * index-from-source route because K11k route binding remains deferred until a safe route owner can
 * validate both source and target-index authority.</p>
 */
final class DocumentServerDocumentationDemoCommand implements GuidanceCommand {

    private static final String EXAMPLE_ID = "GE-DOCSERVER-DOCS-DEMO-001";
    private static final String DEMO_MARKER_FILE = ".egothor-guidance-document-server-demo";
    private static final String DOCUMENT_STORE_DIR = "document-store";
    private static final String TARGET_INDEX_DIR = "target-index";
    private static final String AUDIT_DIR = "audit";
    private static final String TEMP_DIR = "tmp";
    private static final String DOMAIN = "kds-k11l-demo";
    private static final String POLICY = sha256Text("k11l-demo-policy".getBytes(StandardCharsets.UTF_8));
    private static final String KEY_REALM = sha256Text("k11l-demo-key-realm".getBytes(StandardCharsets.UTF_8));
    private static final String ISSUER = "egothor-guidance-demo";
    private static final String AUDIENCE = "egothor-document-server";
    private static final String KEY_ID = "guidance-demo-document-token-key";
    private static final String FILE_ENTRY_ID = "fle-k11l-demo-main";
    private static final String KEY_POLICY_ID = PersistentExampleSupport.KEY_POLICY_ID;
    private static final String FIELD_NAME = PersistentExampleSupport.INDEX_BODY_FIELD_NAME;
    private static final String KNOWN_QUERY = "metadata";
    private static final String MARKDOWN_EXTENSION = ".md";
    private static final String REPOSITORY_DOCS_ROOT = "docs";
    private static final String GUIDANCE_DOCS_ROOT = "guidance-examples/docs";
    private static final String ROOT_README = "README.md";
    private static final String GUIDANCE_README = "guidance-examples/README.md";
    private static final String GUIDANCE_CATALOG =
            "guidance-examples/src/main/resources/org/egothor/examples/example-catalog.md";
    private static final int MAX_SELECTED_DOCUMENTS = 256;
    private static final int MAX_SELECTED_FILE_BYTES = 1_000_000;
    private static final int MAX_SELECTED_CORPUS_BYTES = 4_000_000;
    private static final int MAX_SOURCE_PAYLOAD_BYTES = 1_000_000;
    private static final int MAX_SOURCE_MAPPINGS = 256;
    private static final int MAX_DISPLAYED_CORPUS_ENTRIES = 12;
    private static final int MAX_DISPLAYED_RESULT_CARDS = 8;
    private static final int MAX_DISPLAY_FIELD_CHARS = 160;
    private static final long AUTHORITY_GENERATION = 12L;
    private static final Instant DEMO_NOW = Instant.parse("2026-06-30T08:15:00Z");
    private static final Clock DEMO_CLOCK = Clock.fixed(DEMO_NOW, ZoneOffset.UTC);
    private static final List<String> EXCLUDED_CORPUS_SEGMENTS = List.of(
            ".git",
            ".gradle",
            ".codex",
            ".agents",
            "build",
            "site",
            "tmp",
            "temp",
            "target",
            "node_modules");
    private static final List<String> EXCLUDED_CORPUS_PREFIXES = List.of(
            "guidance-examples/build/",
            "guidance-examples/site/");
    private static final List<String> STORE_PERMISSIONS = List.of("DOCUMENT_STORE");
    private static final List<String> INDEX_PERMISSIONS = List.of("DOCUMENT_INDEX_FROM_SOURCE");
    private static final List<String> MATERIALIZE_PERMISSIONS = List.of(
            "DOCUMENT_MATERIALIZE_RESULT",
            "DOCUMENT_READ_METADATA",
            "DOCUMENT_READ_SNIPPET");

    private final int maxSelectedDocuments;

    DocumentServerDocumentationDemoCommand() {
        this(MAX_SELECTED_DOCUMENTS);
    }

    DocumentServerDocumentationDemoCommand(final int maxSelectedDocuments) {
        if (maxSelectedDocuments <= 0 || maxSelectedDocuments > MAX_SELECTED_DOCUMENTS) {
            throw new IllegalArgumentException("Selected documentation corpus file-count bound is unsupported.");
        }
        this.maxSelectedDocuments = maxSelectedDocuments;
    }

    @Override
    public String name() {
        return GuidanceText.COMMAND_DOCUMENT_SERVER_DOCS_DEMO;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_DOCUMENT_SERVER_DOCS_DEMO;
    }

    @Override
    public GuidanceCommandResult execute(final String[] args, final PrintWriter out, final PrintWriter err) {
        final ParsedArguments parsedArguments = parseArguments(args, err);
        if (parsedArguments == null) {
            return GuidanceCommandResult.failure("document-server-docs-demo: invalid arguments");
        }
        try {
            final DemoRoot demoRoot = prepareDemoRoot(parsedArguments.demoRoot());
            final List<DemoDocument> documents = loadSelectedCorpus(parsedArguments, maxSelectedDocuments);
            final LocalAuthority authority = LocalAuthority.create();
            try (DocumentServerVerificationReadiness readiness = DocumentServerVerificationReadiness.fixedDescriptor(
                    authority.descriptorJson(),
                    DocumentServerVerificationMaterialSourceKind.EXTERNALLY_MOUNTED,
                    ISSUER,
                    AUDIENCE,
                    DEMO_CLOCK)) {
                readiness.probe();
                final DocumentServerSourceKeyRuntime.AuditSink auditSink =
                        DocumentServerSourceKeyRuntime.appendOnlyAuditFile(demoRoot.auditPath());
                final DocumentServerSourceKeyRuntime.Configuration configuration =
                        new DocumentServerSourceKeyRuntime.Configuration(
                                demoRoot.documentStoreRoot(),
                                DOMAIN,
                                POLICY,
                                MAX_SOURCE_PAYLOAD_BYTES,
                                32,
                                16,
                                3,
                                List.of("finance"),
                                2);
                final DocumentServerSourceKeyRuntime sourceRuntime =
                        new DocumentServerSourceKeyRuntime(configuration, readiness, auditSink);
                final DocumentServerIndexFromSourceRuntime indexRuntime =
                        new DocumentServerIndexFromSourceRuntime(
                                configuration,
                                readiness,
                                auditSink,
                                MAX_SOURCE_MAPPINGS);
                final DemoExecution execution = executeDemo(
                        demoRoot,
                        documents,
                        authority,
                        sourceRuntime,
                        indexRuntime);
                renderOutput(out, parsedArguments, demoRoot, documents, execution, maxSelectedDocuments);
            }
            return GuidanceCommandResult.success("document-server-docs-demo");
        } catch (final IOException ioException) {
            err.println("document-server-docs-demo failed: " + ioException.getClass().getSimpleName());
            return GuidanceCommandResult.failure("document-server-docs-demo: io-failure");
        } catch (final IllegalArgumentException | IllegalStateException runtimeException) {
            err.println("document-server-docs-demo failed: invalid demo root, corpus, or state.");
            return GuidanceCommandResult.failure("document-server-docs-demo: invalid-input");
        }
    }

    private static DemoExecution executeDemo(
            final DemoRoot demoRoot,
            final List<DemoDocument> documents,
            final LocalAuthority authority,
            final DocumentServerSourceKeyRuntime sourceRuntime,
            final DocumentServerIndexFromSourceRuntime indexRuntime) throws IOException {
        final String storeToken = authority.token(STORE_PERMISSIONS, "jti-k11l-store");
        final String indexToken = authority.token(INDEX_PERMISSIONS, "jti-k11l-index");
        final String materializeToken = authority.token(MATERIALIZE_PERMISSIONS, "jti-k11l-materialize");
        final List<StoredDocumentSummary> storedSummaries = new ArrayList<>(documents.size());
        final List<IndexSummary> indexSummaries = new ArrayList<>(documents.size());
        try (ResidentTankerKernel kernel =
                PersistentExampleSupport.openDocumentationCorpusTargetIndex(demoRoot.targetIndexRoot())) {
            final DocumentServerIndexFromSourceRuntime.TargetIndexWriter writer = documentInput -> {
                kernel.applyMutations(List.of(new AddDocument(documentInput)));
                return DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.succeeded();
            };
            for (int index = 0; index < documents.size(); index++) {
                final DemoDocument document = documents.get(index);
                final DocumentServerSourceKeyRuntime.OperationResult stored = sourceRuntime.store(
                        storeRequest(document, index),
                        storeToken,
                        "request-k11l-store-" + index,
                        "correlation-k11l-store");
                if (!"SUCCEEDED".equals(stored.status())) {
                    throw new IllegalStateException("Document-server demo source storage failed.");
                }
                storedSummaries.add(new StoredDocumentSummary(document.relativePath(), sourceKeyFingerprint(document)));
                final String materializationToken = DocumentServerIndexFromSourceRuntime.materializationToken(
                        DOMAIN, document.sourceKey(), FILE_ENTRY_ID);
                final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexed =
                        indexRuntime.indexCurrent(
                                indexCurrentRequest(document, materializationToken),
                                indexToken,
                                "request-k11l-index-" + index,
                                "correlation-k11l-index",
                                writer);
                if (!"SUCCEEDED".equals(indexed.status())) {
                    throw new IllegalStateException("Document-server demo index-from-source failed.");
                }
                indexSummaries.add(new IndexSummary(document.relativePath(), indexed.indexed()));
            }
            final long generation = kernel.commit();
            final ResidentDiagnosticsSnapshot diagnostics = kernel.diagnostics();
            final PersistentExampleSupport.IndexingPhase indexingPhase =
                    new PersistentExampleSupport.IndexingPhase(generation, documents.size(), 0L);
            final int activeBarrels = diagnostics.manifest().activeBarrelCount();
            final PersistentExampleSupport.SearchPhase searchPhase =
                    PersistentExampleSupport.reopenAndSearchDocumentationCorpus(
                            demoRoot.targetIndexRoot(),
                            List.of(KNOWN_QUERY))
                            .get(0);
            final List<ResultCardSummary> resultCards = materializeHits(
                    indexRuntime,
                    materializeToken,
                    searchPhase.result().hits());
            return new DemoExecution(storedSummaries, indexSummaries, indexingPhase, activeBarrels, searchPhase, resultCards);
        }
    }

    private static List<ResultCardSummary> materializeHits(
            final DocumentServerIndexFromSourceRuntime indexRuntime,
            final String materializeToken,
            final List<SearchHit> hits) {
        final List<ResultCardSummary> cards = new ArrayList<>(hits.size());
        final int displayedCount = Math.min(hits.size(), MAX_DISPLAYED_RESULT_CARDS);
        for (int index = 0; index < displayedCount; index++) {
            final DocumentServerIndexFromSourceRuntime.MaterializationResult result = indexRuntime.materialize(
                    materializationRequest(hits.get(index)),
                    materializeToken,
                    "request-k11l-materialize-" + index,
                    "correlation-k11l-materialize");
            if (!"MATERIALIZED".equals(result.status())) {
                cards.add(ResultCardSummary.denied(result.status(), result.reason()));
            } else {
                cards.add(ResultCardSummary.materialized(result.metadata()));
            }
        }
        return List.copyOf(cards);
    }

    private static DocumentServerSourceKeyRuntime.StoreRequest storeRequest(
            final DemoDocument document,
            final int index) {
        return new DocumentServerSourceKeyRuntime.StoreRequest(
                document.sourceKey(),
                "ivn-k11l-demo-" + index,
                FILE_ENTRY_ID,
                "fvn-k11l-demo-" + index,
                document.contentBytes());
    }

    private static DocumentServerIndexFromSourceRuntime.IndexCurrentRequest indexCurrentRequest(
            final DemoDocument document,
            final String materializationToken) {
        return new DocumentServerIndexFromSourceRuntime.IndexCurrentRequest(
                document.sourceKey(),
                FILE_ENTRY_ID,
                KEY_POLICY_ID,
                documentKeyHash(materializationToken),
                FIELD_NAME);
    }

    private static DocumentServerIndexFromSourceRuntime.MaterializationRequest materializationRequest(
            final SearchHit hit) {
        return new DocumentServerIndexFromSourceRuntime.MaterializationRequest(hit.documentKey(), FILE_ENTRY_ID);
    }

    private static void renderOutput(
            final PrintWriter out,
            final ParsedArguments parsedArguments,
            final DemoRoot demoRoot,
            final List<DemoDocument> documents,
            final DemoExecution execution,
            final int maxSelectedDocuments) {
        out.println(namePrefix() + ": example-id=" + EXAMPLE_ID);
        out.println(namePrefix() + ": boundary=guidance-examples-supported-facade");
        out.println(namePrefix() + ": seed-boundary=in-process-document-store-facade-not-http");
        out.println(namePrefix() + ": route-backed-index-from-source=deferred");
        out.println(namePrefix() + ": direct-raw-variant=index-docs-corpus");
        out.println(namePrefix() + ": demo-root=" + demoRoot.root());
        out.println(namePrefix() + ": docs-root-mode=" + parsedArguments.docsRootMode());
        out.println(namePrefix() + ": document-store-dir=" + DOCUMENT_STORE_DIR);
        out.println(namePrefix() + ": target-index-dir=" + TARGET_INDEX_DIR);
        out.println(namePrefix() + ": audit-dir=" + AUDIT_DIR);
        out.println(namePrefix() + ": temporary-dir=" + TEMP_DIR);
        out.println(namePrefix() + ": corpus-count=" + documents.size());
        out.println(namePrefix() + ": corpus-max-files=" + maxSelectedDocuments);
        out.println(namePrefix() + ": corpus-max-file-bytes=" + MAX_SELECTED_FILE_BYTES);
        out.println(namePrefix() + ": corpus-max-total-bytes=" + MAX_SELECTED_CORPUS_BYTES);
        out.println(namePrefix() + ": corpus-file-allow-list=markdown");
        out.println(namePrefix() + ": corpus-root-count=" + parsedArguments.corpusRoots().size());
        out.println(namePrefix() + ": corpus-displayed-count="
                + Math.min(documents.size(), MAX_DISPLAYED_CORPUS_ENTRIES));
        for (int index = 0; index < documents.size() && index < MAX_DISPLAYED_CORPUS_ENTRIES; index++) {
            out.println(namePrefix() + "-corpus[" + index + "]: id=" + safeField(documents.get(index).relativePath())
                    + ", bytes=" + documents.get(index).contentBytes().length);
        }
        out.println(namePrefix() + ": stored-count=" + execution.storedDocuments().size());
        for (int index = 0; index < execution.storedDocuments().size() && index < MAX_DISPLAYED_CORPUS_ENTRIES;
                index++) {
            final StoredDocumentSummary summary = execution.storedDocuments().get(index);
            out.println(namePrefix() + "-source[" + index + "]: id=" + safeField(summary.relativePath())
                    + ", source-key-fingerprint=" + summary.sourceKeyFingerprint());
        }
        out.println(namePrefix() + ": indexed-count=" + execution.indexSummaries().size());
        for (int index = 0; index < execution.indexSummaries().size() && index < MAX_DISPLAYED_CORPUS_ENTRIES;
                index++) {
            final IndexSummary summary = execution.indexSummaries().get(index);
            out.println(namePrefix() + "-index[" + index + "]: id=" + safeField(summary.relativePath())
                    + ", trusted-ds-document=" + summary.indexed());
        }
        out.println(namePrefix() + ": first-open-generation=" + execution.indexingPhase().generation());
        out.println(namePrefix() + ": first-open-added-documents=" + execution.indexingPhase().addedDocuments());
        out.println(namePrefix() + ": first-open-deleted-documents=" + execution.indexingPhase().deletedDocuments());
        out.println(namePrefix() + ": first-open-active-barrels=" + execution.activeBarrels());
        out.println(namePrefix() + ": query-term=" + execution.searchPhase().queryTerm());
        out.println(namePrefix() + ": result-count=" + execution.searchPhase().result().hits().size());
        out.println(namePrefix() + ": result-card-display-limit=" + MAX_DISPLAYED_RESULT_CARDS);
        out.println(namePrefix() + ": displayed-result-card-count=" + execution.resultCards().size());
        for (int index = 0; index < execution.resultCards().size(); index++) {
            renderResultCard(out, index, execution.resultCards().get(index));
        }
        out.println(namePrefix() + ": output-status=demonstration-only-not-production-evidence");
        out.println(namePrefix() + ": cleanup=delete-demo-root-when-finished");
    }

    private static void renderResultCard(
            final PrintWriter out,
            final int index,
            final ResultCardSummary card) {
        out.println(namePrefix() + "-result-card[" + index + "]: status=" + card.status()
                + ", reason=" + card.reason()
                + ", source-key-fingerprint=" + card.sourceKeyFingerprint()
                + ", title=" + card.titleStatus()
                + ", url=" + card.urlStatus()
                + ", display-url=" + card.displayUrlStatus()
                + ", stored-at=" + card.storedAtStatus()
                + ", content-type=" + card.contentTypeStatus()
                + ", source-type=" + card.sourceTypeStatus()
                + ", description=" + card.descriptionStatus()
                + ", snippet-status=" + card.snippetStatus()
                + ", snippet-reason=" + card.snippetReason()
                + ", snippet-text=" + card.snippetTextStatus());
    }

    private static ParsedArguments parseArguments(final String[] args, final PrintWriter err) {
        Path demoRoot = null;
        List<CorpusRoot> corpusRoots = null;
        String docsRootMode = "default";
        int index = 1;
        while (index < args.length) {
            final String optionToken = args[index];
            if (optionToken == null || optionToken.isBlank()) {
                err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
                return null;
            }
            final String option;
            final String value;
            final int equalsIndex = optionToken.indexOf('=');
            if (equalsIndex >= 0) {
                if (equalsIndex == 0 || equalsIndex == optionToken.length() - 1) {
                    err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
                    return null;
                }
                option = optionToken.substring(0, equalsIndex);
                value = optionToken.substring(equalsIndex + 1);
                index++;
            } else {
                if (index + 1 >= args.length) {
                    err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
                    return null;
                }
                option = optionToken;
                value = args[index + 1];
                index += 2;
            }
            if (value == null || value.isBlank()) {
                err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
                return null;
            }
            if (GuidanceText.OPTION_DEMO_ROOT.equals(option)) {
                if (demoRoot != null) {
                    err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
                    return null;
                }
                demoRoot = parsePath(value, err);
                if (demoRoot == null) {
                    return null;
                }
            } else if (GuidanceText.OPTION_DOCS_PATH.equals(option)) {
                if (corpusRoots != null) {
                    err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
                    return null;
                }
                final Path docsRoot = parsePath(value, err);
                docsRootMode = "supplied";
                if (docsRoot == null) {
                    return null;
                }
                final Path normalizedDocsRoot = docsRoot.toAbsolutePath().normalize();
                if (!validateSuppliedCorpusRoot(normalizedDocsRoot, err)) {
                    return null;
                }
                corpusRoots = List.of(new CorpusRoot(normalizedDocsRoot, "", false));
            } else {
                err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
                return null;
            }
        }
        if (demoRoot == null) {
            err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
            return null;
        }
        if (corpusRoots == null) {
            final Path repositoryRoot = resolveDefaultRepositoryRoot();
            if (repositoryRoot == null) {
                err.println("Default repository documentation roots were not found.");
                return null;
            }
            corpusRoots = defaultCorpusRoots(repositoryRoot);
            if (corpusRoots.isEmpty()) {
                err.println("Default repository documentation roots were not found.");
                return null;
            }
        }
        return new ParsedArguments(demoRoot, corpusRoots, docsRootMode);
    }

    private static boolean validateSuppliedCorpusRoot(final Path docsRoot, final PrintWriter err) {
        if (!Files.exists(docsRoot)) {
            err.println("Supplied guidance documentation root does not exist.");
            return false;
        }
        if (!Files.isDirectory(docsRoot)) {
            err.println("Supplied guidance documentation root must be a directory.");
            return false;
        }
        return true;
    }

    private static Path resolveDefaultRepositoryRoot() {
        Path candidate = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        while (candidate != null) {
            if (Files.isRegularFile(candidate.resolve("settings.gradle"))
                    && Files.isDirectory(candidate.resolve(REPOSITORY_DOCS_ROOT))
                    && Files.isDirectory(candidate.resolve("guidance-examples"))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }
        return null;
    }

    private static List<CorpusRoot> defaultCorpusRoots(final Path repositoryRoot) {
        final List<CorpusRoot> roots = new ArrayList<>(5);
        addDirectoryRoot(roots, repositoryRoot, REPOSITORY_DOCS_ROOT);
        addDirectoryRoot(roots, repositoryRoot, GUIDANCE_DOCS_ROOT);
        addFileRoot(roots, repositoryRoot, ROOT_README);
        addFileRoot(roots, repositoryRoot, GUIDANCE_README);
        addFileRoot(roots, repositoryRoot, GUIDANCE_CATALOG);
        return List.copyOf(roots);
    }

    private static void addDirectoryRoot(
            final List<CorpusRoot> roots,
            final Path repositoryRoot,
            final String repositoryRelativePath) {
        final Path path = repositoryRoot.resolve(repositoryRelativePath).normalize();
        if (Files.isDirectory(path)) {
            roots.add(new CorpusRoot(path, repositoryRelativePath, false));
        }
    }

    private static void addFileRoot(
            final List<CorpusRoot> roots,
            final Path repositoryRoot,
            final String repositoryRelativePath) {
        final Path path = repositoryRoot.resolve(repositoryRelativePath).normalize();
        if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            roots.add(new CorpusRoot(path, repositoryRelativePath, true));
        }
    }

    private static Path parsePath(final String value, final PrintWriter err) {
        try {
            return Path.of(value);
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println(GuidanceText.USAGE_DOCUMENT_SERVER_DOCS_DEMO);
            return null;
        }
    }

    private static DemoRoot prepareDemoRoot(final Path root) throws IOException {
        final Path normalized = root.toAbsolutePath().normalize();
        if (Files.exists(normalized) && !Files.isDirectory(normalized)) {
            throw new IllegalArgumentException("Demo root must be a directory.");
        }
        if (looksLikeRepositoryRoot(normalized)) {
            throw new IllegalArgumentException("Demo root must not be the repository root.");
        }
        final Path marker = normalized.resolve(DEMO_MARKER_FILE);
        if (Files.exists(normalized) && hasAnyEntry(normalized)) {
            throw new IllegalArgumentException("Demo root must be missing or empty before running this demo.");
        }
        Files.createDirectories(normalized);
        Files.writeString(marker, "egothor-guidance-document-server-demo-v1\n", StandardCharsets.UTF_8);
        final DemoRoot demoRoot = new DemoRoot(
                normalized,
                normalized.resolve(DOCUMENT_STORE_DIR),
                normalized.resolve(TARGET_INDEX_DIR),
                normalized.resolve(AUDIT_DIR).resolve("document-server-audit.jsonl"),
                normalized.resolve(TEMP_DIR));
        Files.createDirectories(demoRoot.documentStoreRoot());
        Files.createDirectories(demoRoot.targetIndexRoot());
        Files.createDirectories(demoRoot.auditPath().getParent());
        Files.createDirectories(demoRoot.temporaryRoot());
        return demoRoot;
    }

    private static boolean looksLikeRepositoryRoot(final Path path) {
        return Files.exists(path.resolve("settings.gradle"))
                && Files.exists(path.resolve("gradlew"))
                && Files.isDirectory(path.resolve("guidance-examples"));
    }

    private static boolean hasAnyEntry(final Path path) throws IOException {
        try (java.util.stream.Stream<Path> entries = Files.list(path)) {
            final java.util.Iterator<Path> iterator = entries.iterator();
            return iterator.hasNext();
        }
    }

    private static List<DemoDocument> loadSelectedCorpus(
            final ParsedArguments parsedArguments,
            final int maxSelectedDocuments) throws IOException {
        final List<CorpusFile> files = collectCorpusFiles(parsedArguments.corpusRoots(), maxSelectedDocuments);
        if (files.isEmpty()) {
            throw new IllegalStateException("Selected documentation corpus contains no Markdown files.");
        }
        final List<DemoDocument> documents = new ArrayList<>(files.size());
        long totalBytes = 0L;
        boolean knownQueryFound = false;
        for (final CorpusFile file : files) {
            final long size = Files.size(file.path());
            if (size <= 0L || size > MAX_SELECTED_FILE_BYTES) {
                throw new IllegalArgumentException("Selected documentation corpus file exceeds demo bounds.");
            }
            totalBytes = Math.addExact(totalBytes, size);
            if (totalBytes > MAX_SELECTED_CORPUS_BYTES) {
                throw new IllegalArgumentException("Selected documentation corpus exceeds total byte bounds.");
            }
            final String content = Files.readString(file.path(), StandardCharsets.UTF_8);
            if (content.contains(KNOWN_QUERY)) {
                knownQueryFound = true;
            }
            documents.add(new DemoDocument(file.repositoryRelativePath(), sourceKey(file), content));
        }
        if (!knownQueryFound) {
            throw new IllegalArgumentException("Selected documentation corpus misses the known query term.");
        }
        return List.copyOf(documents);
    }

    private static List<CorpusFile> collectCorpusFiles(final List<CorpusRoot> roots, final int maxSelectedDocuments)
            throws IOException {
        final List<CorpusFile> files = new ArrayList<>(Math.min(maxSelectedDocuments, 64));
        for (final CorpusRoot root : roots) {
            if (Files.isSymbolicLink(root.path())) {
                throw new IllegalArgumentException("Documentation corpus root must not be a symbolic link.");
            }
            if (root.singleFile()) {
                addCorpusFile(files, root.path(), root.repositoryRelativePath(), maxSelectedDocuments);
            } else {
                collectDirectoryCorpusFiles(files, root, maxSelectedDocuments);
            }
        }
        files.sort(Comparator.comparing(CorpusFile::repositoryRelativePath));
        validateNoDuplicateCorpusPaths(files);
        return List.copyOf(files);
    }

    private static void collectDirectoryCorpusFiles(
            final List<CorpusFile> files,
            final CorpusRoot root,
            final int maxSelectedDocuments)
            throws IOException {
        try (Stream<Path> stream = Files.walk(root.path())) {
            final Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext()) {
                final Path path = iterator.next();
                if (Files.isSymbolicLink(path)) {
                    throw new IllegalArgumentException("Documentation corpus must not contain symbolic links.");
                }
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                if (!isMarkdownFile(path)) {
                    continue;
                }
                final Path relative = root.path().relativize(path);
                final String repositoryRelativePath = joinRelative(root.repositoryRelativePath(), relative);
                if (isExcludedCorpusPath(repositoryRelativePath)) {
                    continue;
                }
                addCorpusFile(files, path, repositoryRelativePath, maxSelectedDocuments);
            }
        }
    }

    private static void addCorpusFile(
            final List<CorpusFile> files,
            final Path path,
            final String repositoryRelativePath,
            final int maxSelectedDocuments) {
        if (isExcludedCorpusPath(repositoryRelativePath) || !isMarkdownFile(path)) {
            return;
        }
        if (files.size() >= maxSelectedDocuments) {
            throw new IllegalArgumentException("Selected documentation corpus exceeds file-count bounds.");
        }
        files.add(new CorpusFile(path, repositoryRelativePath));
    }

    private static boolean isMarkdownFile(final Path path) {
        final Path fileName = path.getFileName();
        if (fileName == null) {
            return false;
        }
        final String name = fileName.toString();
        return name.endsWith(MARKDOWN_EXTENSION)
                && !"AGENTS.md".equals(name)
                && !"outline.md".equals(name);
    }

    private static boolean isExcludedCorpusPath(final String repositoryRelativePath) {
        final String normalized = repositoryRelativePath.replace('\\', '/');
        for (final String prefix : EXCLUDED_CORPUS_PREFIXES) {
            if (normalized.startsWith(prefix)) {
                return true;
            }
        }
        final String[] segments = normalized.split("/");
        for (final String segment : segments) {
            if (segment.isEmpty()) {
                return true;
            }
            if (segment.startsWith(".")) {
                return true;
            }
            if (EXCLUDED_CORPUS_SEGMENTS.contains(segment)) {
                return true;
            }
        }
        return false;
    }

    private static String joinRelative(final String prefix, final Path relativePath) {
        final String normalizedRelative = normalizeRelativePath(relativePath);
        if (prefix.isBlank()) {
            return normalizedRelative;
        }
        return prefix + '/' + normalizedRelative;
    }

    private static String normalizeRelativePath(final Path relativePath) {
        return relativePath.toString().replace('\\', '/');
    }

    private static void validateNoDuplicateCorpusPaths(final List<CorpusFile> files) {
        String previous = null;
        for (final CorpusFile file : files) {
            if (file.repositoryRelativePath().equals(previous)) {
                throw new IllegalArgumentException("Selected documentation corpus contains duplicate paths.");
            }
            previous = file.repositoryRelativePath();
        }
    }

    private static String sourceKey(final CorpusFile file) {
        return "repo-doc:" + file.repositoryRelativePath();
    }

    private static TermHash documentKeyHash(final String materializationToken) {
        final byte[] preimage = DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(
                KEY_POLICY_ID,
                materializationToken);
        final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        return hashFunction.hash(PersistentExampleSupport.KEY_HASH_ANCHOR, preimage, 0, preimage.length);
    }

    private static String sourceKeyFingerprint(final DemoDocument document) {
        return sha256Text(document.sourceKey().getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256Text(final byte[] bytes) {
        return "sha256:" + sha256Hex(bytes);
    }

    private static String namePrefix() {
        return GuidanceText.COMMAND_DOCUMENT_SERVER_DOCS_DEMO;
    }

    private static String safeField(final String value) {
        if (value.length() <= MAX_DISPLAY_FIELD_CHARS) {
            return value;
        }
        return value.substring(0, MAX_DISPLAY_FIELD_CHARS - 12) + "...truncated";
    }

    private static String sha256Hex(final byte[] bytes) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] hashed = digest.digest(bytes);
            final StringBuilder builder = new StringBuilder(hashed.length * 2);
            for (final byte value : hashed) {
                final int unsigned = Byte.toUnsignedInt(value);
                if (unsigned < 0x10) {
                    builder.append('0');
                }
                builder.append(Integer.toHexString(unsigned));
            }
            return builder.toString();
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java platform.", exception);
        }
    }

    private record ParsedArguments(Path demoRoot, List<CorpusRoot> corpusRoots, String docsRootMode) {
    }

    private record DemoRoot(Path root, Path documentStoreRoot, Path targetIndexRoot, Path auditPath, Path temporaryRoot) {
    }

    private record CorpusRoot(Path path, String repositoryRelativePath, boolean singleFile) {
    }

    private record CorpusFile(Path path, String repositoryRelativePath) {
    }

    private record DemoDocument(String relativePath, String sourceKey, String content) {

        byte[] contentBytes() {
            return content.getBytes(StandardCharsets.UTF_8);
        }
    }

    private record StoredDocumentSummary(String relativePath, String sourceKeyFingerprint) {
    }

    private record IndexSummary(String relativePath, boolean indexed) {
    }

    private record DemoExecution(
            List<StoredDocumentSummary> storedDocuments,
            List<IndexSummary> indexSummaries,
            PersistentExampleSupport.IndexingPhase indexingPhase,
            int activeBarrels,
            PersistentExampleSupport.SearchPhase searchPhase,
            List<ResultCardSummary> resultCards) {
    }

    private record ResultCardSummary(
            String status,
            String reason,
            String sourceKeyFingerprint,
            String titleStatus,
            String urlStatus,
            String displayUrlStatus,
            String storedAtStatus,
            String contentTypeStatus,
            String sourceTypeStatus,
            String descriptionStatus,
            String snippetStatus,
            String snippetReason,
            String snippetTextStatus) {

        static ResultCardSummary denied(final String status, final String reason) {
            return new ResultCardSummary(
                    status,
                    reason,
                    "unavailable",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "UNAVAILABLE");
        }

        static ResultCardSummary materialized(final DocumentServerSourceKeyRuntime.Metadata metadata) {
            final DocumentServerSourceKeyRuntime.ResultCardMetadata resultCard = metadata.resultCard();
            return new ResultCardSummary(
                    "MATERIALIZED",
                    "NONE",
                    metadata.sourceKeyFingerprint(),
                    resultCard.title().status(),
                    resultCard.url().status(),
                    resultCard.displayUrl().status(),
                    resultCard.storedAt().status(),
                    resultCard.contentType().status(),
                    resultCard.sourceType().status(),
                    resultCard.description().status(),
                    resultCard.snippetStatus(),
                    resultCard.snippetReason(),
                    resultCard.snippetText().status());
        }
    }

    private static final class LocalAuthority {

        private final KeyPair keyPair;
        private final String descriptorJson;

        private LocalAuthority(final KeyPair keyPair, final String descriptorJson) {
            this.keyPair = keyPair;
            this.descriptorJson = descriptorJson;
        }

        static LocalAuthority create() {
            final KeyPair keyPair = keyPair();
            return new LocalAuthority(keyPair, descriptorJson(keyPair));
        }

        String descriptorJson() {
            return descriptorJson;
        }

        String token(final List<String> permissions, final String tokenId) {
            final String header = "{\"alg\":\"EdDSA\",\"kid\":\"" + json(KEY_ID) + "\",\"typ\":\"JWT\"}";
            final String payload = claimsJson(permissions, tokenId);
            final String signingInput = base64Url(header.getBytes(StandardCharsets.UTF_8))
                    + '.'
                    + base64Url(payload.getBytes(StandardCharsets.UTF_8));
            return signingInput + '.' + base64Url(sign(signingInput, keyPair));
        }

        private static KeyPair keyPair() {
            try {
                final KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
                return generator.generateKeyPair();
            } catch (final GeneralSecurityException exception) {
                throw new IllegalStateException("Ed25519 is required by the Java platform.", exception);
            }
        }

        private static String descriptorJson(final KeyPair keyPair) {
            final String publicKey = base64Url(keyPair.getPublic().getEncoded());
            final String publicFingerprint = sha256Text(keyPair.getPublic().getEncoded());
            return "{"
                    + "\"kid\":\"" + json(KEY_ID) + "\","
                    + "\"alg\":\"EdDSA\","
                    + "\"purpose\":\"document-server-token-signing\","
                    + "\"iss\":\"" + json(ISSUER) + "\","
                    + "\"aud\":\"" + json(AUDIENCE) + "\","
                    + "\"publicKeyX509\":\"" + publicKey + "\","
                    + "\"publicKeyFingerprint\":\"" + publicFingerprint + "\","
                    + "\"providerId\":\"guidance-demo\","
                    + "\"providerFingerprint\":\"" + publicFingerprint + "\","
                    + "\"source\":\"EXTERNALLY_MOUNTED\","
                    + "\"status\":\"ACTIVE\","
                    + "\"claimBoundary\":\"egothor-document-server authorization token signing\","
                    + "\"policyFingerprint\":\"" + POLICY + "\","
                    + "\"authorityGeneration\":" + AUTHORITY_GENERATION + ','
                    + "\"keyRealmFingerprint\":\"" + KEY_REALM + "\""
                    + '}';
        }

        private static String claimsJson(final List<String> permissions, final String tokenId) {
            final Instant issuedAt = DEMO_CLOCK.instant();
            final Instant expiresAt = issuedAt.plus(Duration.ofMinutes(15L));
            final StringBuilder builder = new StringBuilder(768);
            builder.append('{');
            appendString(builder, "iss", ISSUER);
            appendString(builder, "aud", AUDIENCE);
            appendString(builder, "sub", "sub-k11l-demo");
            appendNumber(builder, "iat", issuedAt.getEpochSecond());
            appendNumber(builder, "nbf", issuedAt.getEpochSecond());
            appendNumber(builder, "exp", expiresAt.getEpochSecond());
            appendString(builder, "jti", tokenId);
            appendStringArray(builder, "dsd", List.of(DOMAIN));
            appendStringArray(builder, "dsp", permissions);
            appendString(builder, "clr", "SECRET");
            appendNumber(builder, "clrr", 3L);
            appendStringArray(builder, "cmp", List.of("finance"));
            appendString(builder, "itg", "STANDARD");
            appendNumber(builder, "itgr", 2L);
            appendString(builder, "aal", "HIGH");
            appendString(builder, "amr", "LOCAL_DEMO");
            appendString(builder, "apid", "guidance-demo-authority");
            appendString(builder, "pver", "v1");
            appendString(builder, "pfp", POLICY);
            appendNumber(builder, "agen", AUTHORITY_GENERATION);
            appendString(builder, "krf", KEY_REALM);
            appendString(builder, "sdom", "sec-domain-k11l-demo");
            appendString(builder, "rdp", "redacted");
            appendString(builder, "sid", "sid-k11l-demo");
            appendString(builder, "ctx", "authctx-k11l-demo");
            builder.append('}');
            return builder.toString();
        }

        private static byte[] sign(final String signingInput, final KeyPair keyPair) {
            try {
                final Signature signature = Signature.getInstance("Ed25519");
                signature.initSign(keyPair.getPrivate());
                signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
                return signature.sign();
            } catch (final GeneralSecurityException exception) {
                throw new IllegalStateException("Document-server demo token signing failed.", exception);
            }
        }

        private static void appendString(final StringBuilder builder, final String name, final String value) {
            appendCommaIfNeeded(builder);
            builder.append('"').append(name).append("\":\"").append(json(value)).append('"');
        }

        private static void appendNumber(final StringBuilder builder, final String name, final long value) {
            appendCommaIfNeeded(builder);
            builder.append('"').append(name).append("\":").append(value);
        }

        private static void appendStringArray(
                final StringBuilder builder,
                final String name,
                final List<String> values) {
            appendCommaIfNeeded(builder);
            builder.append('"').append(name).append("\":[");
            for (int index = 0; index < values.size(); index++) {
                if (index > 0) {
                    builder.append(',');
                }
                builder.append('"').append(json(values.get(index))).append('"');
            }
            builder.append(']');
        }

        private static void appendCommaIfNeeded(final StringBuilder builder) {
            if (builder.length() > 1 && builder.charAt(builder.length() - 1) != '{') {
                builder.append(',');
            }
        }

        private static String json(final String value) {
            final StringBuilder builder = new StringBuilder(value.length() + 8);
            for (int index = 0; index < value.length(); index++) {
                final char character = value.charAt(index);
                switch (character) {
                    case '"' -> builder.append("\\\"");
                    case '\\' -> builder.append("\\\\");
                    case '\b' -> builder.append("\\b");
                    case '\f' -> builder.append("\\f");
                    case '\n' -> builder.append("\\n");
                    case '\r' -> builder.append("\\r");
                    case '\t' -> builder.append("\\t");
                    default -> {
                        if (character < 0x20) {
                            builder.append("\\u00");
                            final String hex = Integer.toHexString(character);
                            if (hex.length() == 1) {
                                builder.append('0');
                            }
                            builder.append(hex);
                        } else {
                            builder.append(character);
                        }
                    }
                }
            }
            return builder.toString();
        }

        private static String base64Url(final byte[] bytes) {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }
    }
}

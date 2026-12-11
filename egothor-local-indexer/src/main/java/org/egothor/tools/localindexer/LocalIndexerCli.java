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

package org.egothor.tools.localindexer;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.Console;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.IngestWorkspace;
import org.egothor.kernel.ingest.LexicalVariantKind;
import org.egothor.kernel.ingest.LexicalVariantProducer;
import org.egothor.kernel.ingest.LexicalVariantSink;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.ingest.WeightSemantics;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;
import org.egothor.kernel.resident.ResidentPersistentOpenOptions;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Standalone command-line entry point for indexing local files into EGOTHOR targets.
 *
 * <p>The command accepts local root mappings, derives deterministic canonical public URLs, and
 * builds document keys from those URLs. In server upload mode, it sends original source bytes and
 * safe source descriptors to the backend {@code /v1/indexes/{indexId}/document-sources:stream}
 * route; backend authorization, extraction, enrichment, audit, and mutation policy remain
 * authoritative. In direct local-directory mode, it builds a persistent resident index through
 * public kernel APIs without contacting {@code egothor-server}.</p>
 *
 * <p>Direct mode currently indexes {@code text/plain} source content with the documented
 * {@code plain-text} or {@code plain-text-lowercase} analyzer subset. The lowercase mode mirrors the
 * analyzer runtime's deterministic one-code-point lowercase behavior and does not implement full
 * Unicode case folding. Direct extraction for Markdown, HTML, PDF, DOC, DOCX, and ODT remains future
 * work.</p>
 *
 * <p>This class is stateless and thread-safe. All mutable command state is confined to one
 * invocation. Credential material is read only from explicitly selected noninteractive sources and
 * is never written to resume state or reports.</p>
 */
public final class LocalIndexerCli {

    private static final int EXIT_SUCCESS = 0;
    private static final int EXIT_USAGE = 2;
    private static final int EXIT_FAILED = 1;
    private static final String MEDIA_TYPE = "application/vnd.egothor.document-source-stream.v1";
    private static final String CANONICAL_URL_KEY_STRATEGY = "CANONICAL_PUBLIC_URL_UTF8_V1";
    private static final String URL_SHA256_KEY_STRATEGY = "URL_SHA256_UTF8_V1";
    private static final String COMMAND_IDENTITY = "index";
    private static final String ROUTE_IDENTITY = "/v1/indexes/{indexId}/document-sources:stream";
    private static final String STREAM_VERSION = "EGDS_V1";
    private static final String BODY_FIELD_NAME = "body";
    private static final int BODY_FIELD_ID = 1;
    private static final String DIRECT_ANALYZER_NAME = "egothor-local-indexer-direct-plain-text-lowercase-v1";
    private static final String DIRECT_COMPATIBILITY_ID = "egothor-local-indexer-direct-v1";
    private static final AnalyzerId DOCUMENT_KEY_HASH_ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 0L);
    private static final Fnv1aTermHashFunction DIRECT_TERM_HASH_FUNCTION = new Fnv1aTermHashFunction();
    private static final IngestProfile DIRECT_INGEST_PROFILE = IngestProfile.defaultProfile();
    private static final ResidentBarrelConfig DIRECT_BARREL_CONFIG = new ResidentBarrelConfig(16_384, 65_536, 64);

    private LocalIndexerCli() {
        throw new AssertionError("No instances of LocalIndexerCli are allowed.");
    }

    /**
     * Runs the local indexer process.
     *
     * @param args command-line arguments
     */
    public static void main(final String[] args) {
        final int status = run(args, System.in, System.out, System.err, HttpClient.newHttpClient());
        if (status != EXIT_SUCCESS) {
            System.exit(status);
        }
    }

    static int run(
            final String[] args,
            final InputStream input,
            final PrintStream output,
            final PrintStream error,
            final HttpClient client) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(error, "error");
        Objects.requireNonNull(client, "client");
        try {
            final CliOptions options = CliOptions.parse(args);
            if (options.help) {
                usage(output);
                return EXIT_SUCCESS;
            }
            if (options.targetKind == TargetKind.LOCAL_DIRECTORY) {
                final SourcePlanner planner = new SourcePlanner(options);
                final List<SourceDocument> documents = planner.plan();
                final List<SourceDocument> selected = documents;
                if (!options.dryRun) {
                    final LocalDirectoryIndexer indexer = new LocalDirectoryIndexer(options);
                    indexer.build(selected);
                }
                Reporter.report(
                        options,
                        documents,
                        selected,
                        planner.discoveredFiles(),
                        planner.skippedFiles(),
                        planner.diagnostics(),
                        output);
                return EXIT_SUCCESS;
            }
            final ResumeState state = ResumeState.load(options);
            final SourcePlanner planner = new SourcePlanner(options);
            final List<SourceDocument> documents = planner.plan();
            final List<SourceDocument> selected = state.selectForUpload(documents);
            if (options.dryRun) {
                Reporter.report(
                        options,
                        documents,
                        selected,
                        planner.discoveredFiles(),
                        planner.skippedFiles(),
                        planner.diagnostics(),
                        output);
                return EXIT_SUCCESS;
            }
            final String token = CredentialLoader.load(options, input);
            final SourceUploader uploader = new SourceUploader(client, options, token);
            for (final SourceDocument document : selected) {
                final UploadResult result = uploader.upload(document);
                state.record(document, result);
                if (options.statePath != null || options.resumePath != null) {
                    state.store(state.targetPath(options));
                }
                if (result.status == DocumentUploadStatus.REJECTED) {
                    error.println("egothor-local-indexer: document rejected: "
                            + document.clientRecordId + " reason=" + result.reason);
                }
            }
            Reporter.report(
                    options,
                    documents,
                    selected,
                    planner.discoveredFiles(),
                    planner.skippedFiles(),
                    planner.diagnostics(),
                    output);
            return EXIT_SUCCESS;
        } catch (final RequestFailureException exception) {
            error.println("egothor-local-indexer: " + exception.getMessage());
            return EXIT_FAILED;
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            error.println("egothor-local-indexer: " + exception.getMessage());
            error.println("Use --help for usage.");
            return EXIT_USAGE;
        } catch (final IOException exception) {
            error.println("egothor-local-indexer: " + exception.getMessage());
            return EXIT_FAILED;
        } catch (final InterruptedException exception) {
            restoreInterruptStatus();
            error.println("egothor-local-indexer: interrupted.");
            return EXIT_FAILED;
        }
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    private static void restoreInterruptStatus() {
        Thread.currentThread().interrupt();
    }

    private static void usage(final PrintStream output) {
        output.println("EGOTHOR local directory raw-source indexer");
        output.println();
        output.println("Usage:");
        output.println("  egothor-local-indexer index --server <url> --index <indexId>"
                + " --map <localRoot>=<publicBaseUrl> [options]");
        output.println("  egothor-local-indexer index --target local-directory --target-directory <path>"
                + " --source-root <path> --default-base-url <url> [options]");
        output.println();
        output.println("Options:");
        output.println("  --config <path>                         Load supported YAML configuration first.");
        output.println("  --target <server|local-directory>       Explicit target mode, default server.");
        output.println("  --target-directory <path>               Direct-mode persistent index directory.");
        output.println("  --local-index-id <id>                   Direct-mode diagnostic index id.");
        output.println("  --replace-existing                      Replace existing direct-mode target contents.");
        output.println("  --analyzer <plain-text|plain-text-lowercase>");
        output.println("  --source-root <path>                    Source root used with --default-base-url.");
        output.println("  --default-base-url <url>                Default public URL prefix for source root.");
        output.println("  --url-alias <relativePath>=<url>        More specific URL prefix under source root.");
        output.println("  --map <localRoot>=<publicBaseUrl>       Repeatable root mapping.");
        output.println("  --file-map <localFile>=<publicUrl>     Repeatable exact file mapping.");
        output.println("  --include <glob>                       Repeatable include glob.");
        output.println("  --exclude <glob>                       Repeatable exclude glob; overrides includes.");
        output.println("  --follow-symlinks                      Follow symlinks with cycle detection.");
        output.println("  --dry-run                              Plan and report without uploading.");
        output.println("  --report <text|json>                   Report format, default text.");
        output.println("  --gzip <auto|on|off>                   Whole-request gzip policy, default auto.");
        output.println("  --state <path>                         Write local resume state.");
        output.println("  --resume <path>                        Resume from local state.");
        output.println("  --bearer-env <name>                    Read bearer/API token from environment.");
        output.println("  --bearer-file <path>                   Read bearer/API token from file.");
        output.println("  --stdin-token                          Read bearer/API token from standard input.");
        output.println("  --metadata-profile <name> --key-policy <canonical-url|url-sha256-or-canonical-url>");
        output.println("  --fail-on-unsupported-content-type --show-skipped");
        output.println("  --max-files <count> --max-total-bytes <bytes> --max-file-bytes <bytes>");
        output.println("  --max-depth <count> --max-diagnostics <count>");
    }

    private enum TargetKind {
        SERVER,
        LOCAL_DIRECTORY
    }

    private record CliOptions(
            boolean help,
            TargetKind targetKind,
            URI server,
            String indexId,
            Path targetDirectory,
            String localIndexId,
            boolean replaceExisting,
            String analyzer,
            List<RootMap> rootMaps,
            List<FileMap> fileMaps,
            List<UrlAlias> urlAliases,
            List<String> includes,
            List<String> excludes,
            boolean followSymlinks,
            boolean dryRun,
            String report,
            String gzip,
            Path statePath,
            Path resumePath,
            String bearerEnv,
            Path bearerFile,
            boolean stdinToken,
            long maxFiles,
            long maxTotalBytes,
            long maxFileBytes,
            int maxDepth,
            int maxDiagnostics,
            String metadataProfile,
            String keyPolicy,
            boolean failOnUnsupportedContentType,
            boolean showSkipped) {

        static CliOptions parse(final String[] args) {
            if (args.length == 0 || "--help".equals(args[0]) || "-h".equals(args[0])) {
                return empty(true);
            }
            if (!"index".equals(args[0])) {
                throw new IllegalArgumentException("First argument must be index.");
            }
            final ConfigDefaults defaults = ConfigDefaults.load(configPath(args));
            TargetKind targetKind = defaults.targetKind;
            URI server = defaults.server;
            String indexId = defaults.indexId;
            Path targetDirectory = defaults.targetDirectory;
            String localIndexId = defaults.localIndexId;
            boolean replaceExisting = defaults.replaceExisting;
            String analyzer = defaults.analyzer;
            Path sourceRoot = defaults.sourceRoot;
            URI defaultBaseUrl = defaults.defaultBaseUrl;
            final ArrayList<RootMap> rootMaps = new ArrayList<>();
            final ArrayList<FileMap> fileMaps = new ArrayList<>();
            final ArrayList<UrlAlias> urlAliases = new ArrayList<>(defaults.urlAliases);
            final ArrayList<String> includes = new ArrayList<>(defaults.includes);
            final ArrayList<String> excludes = new ArrayList<>(defaults.excludes);
            boolean followSymlinks = defaults.followSymlinks;
            boolean dryRun = defaults.dryRun;
            String report = defaults.report;
            String gzip = defaults.gzip;
            Path statePath = defaults.statePath;
            Path resumePath = defaults.resumePath;
            String bearerEnv = defaults.bearerEnv;
            Path bearerFile = defaults.bearerFile;
            boolean stdinToken = defaults.stdinToken;
            long maxFiles = defaults.maxFiles;
            long maxTotalBytes = defaults.maxTotalBytes;
            long maxFileBytes = defaults.maxFileBytes;
            int maxDepth = defaults.maxDepth;
            int maxDiagnostics = defaults.maxDiagnostics;
            String metadataProfile = defaults.metadataProfile;
            String keyPolicy = defaults.keyPolicy;
            boolean failOnUnsupportedContentType = defaults.failOnUnsupportedContentType;
            boolean showSkipped = defaults.showSkipped;
            int index = 1;
            while (index < args.length) {
                final String option = args[index];
                switch (option) {
                    case "--config" -> index++;
                    case "--target" -> {
                        index++;
                        targetKind = targetKind(value(args, index, option));
                    }
                    case "--target-directory" -> {
                        index++;
                        targetDirectory = Path.of(value(args, index, option));
                    }
                    case "--local-index-id" -> {
                        index++;
                        localIndexId = value(args, index, option);
                    }
                    case "--replace-existing" -> replaceExisting = true;
                    case "--analyzer" -> {
                        index++;
                        analyzer = value(args, index, option);
                    }
                    case "--server" -> {
                        index++;
                        server = URI.create(value(args, index, option));
                    }
                    case "--index" -> {
                        index++;
                        indexId = value(args, index, option);
                    }
                    case "--map" -> {
                        index++;
                        rootMaps.add(RootMap.parse(value(args, index, option)));
                    }
                    case "--source-root" -> {
                        index++;
                        sourceRoot = Path.of(value(args, index, option));
                    }
                    case "--default-base-url" -> {
                        index++;
                        defaultBaseUrl = normalizedBaseUrl(value(args, index, option));
                    }
                    case "--url-alias" -> {
                        index++;
                        urlAliases.add(UrlAlias.parse(value(args, index, option)));
                    }
                    case "--file-map" -> {
                        index++;
                        fileMaps.add(FileMap.parse(value(args, index, option)));
                    }
                    case "--include" -> {
                        index++;
                        includes.add(value(args, index, option));
                    }
                    case "--exclude" -> {
                        index++;
                        excludes.add(value(args, index, option));
                    }
                    case "--follow-symlinks" -> followSymlinks = true;
                    case "--dry-run" -> dryRun = true;
                    case "--report" -> {
                        index++;
                        report = value(args, index, option);
                    }
                    case "--gzip" -> {
                        index++;
                        gzip = value(args, index, option);
                    }
                    case "--state" -> {
                        index++;
                        statePath = Path.of(value(args, index, option));
                    }
                    case "--resume" -> {
                        index++;
                        resumePath = Path.of(value(args, index, option));
                    }
                    case "--bearer-env" -> {
                        index++;
                        bearerEnv = value(args, index, option);
                    }
                    case "--bearer-file" -> {
                        index++;
                        bearerFile = Path.of(value(args, index, option));
                    }
                    case "--stdin-token" -> stdinToken = true;
                    case "--max-files" -> {
                        index++;
                        maxFiles = positiveLong(value(args, index, option), option);
                    }
                    case "--max-total-bytes" -> {
                        index++;
                        maxTotalBytes = positiveLong(value(args, index, option), option);
                    }
                    case "--max-file-bytes" -> {
                        index++;
                        maxFileBytes = positiveLong(value(args, index, option), option);
                    }
                    case "--max-depth" -> {
                        index++;
                        maxDepth = positiveInt(value(args, index, option), option);
                    }
                    case "--max-diagnostics" -> {
                        index++;
                        maxDiagnostics = positiveInt(value(args, index, option), option);
                    }
                    case "--metadata-profile" -> {
                        index++;
                        metadataProfile = value(args, index, option);
                    }
                    case "--key-policy" -> {
                        index++;
                        keyPolicy = value(args, index, option);
                    }
                    case "--fail-on-unsupported-content-type" -> failOnUnsupportedContentType = true;
                    case "--show-skipped" -> showSkipped = true;
                    default -> throw new IllegalArgumentException("Unknown option: " + option);
                }
                index++;
            }
            if ((sourceRoot == null) != (defaultBaseUrl == null)) {
                throw new IllegalArgumentException("--source-root and --default-base-url must be provided together.");
            }
            if (sourceRoot != null) {
                rootMaps.add(new RootMap(sourceRoot.toAbsolutePath().normalize(), normalizedBaseUrl(defaultBaseUrl.toString())));
            }
            validateAliases(urlAliases, sourceRoot);
            if (rootMaps.isEmpty() && fileMaps.isEmpty()) {
                throw new IllegalArgumentException("At least one source mapping is required.");
            }
            if (targetKind == TargetKind.SERVER && (server == null || indexId == null)) {
                throw new IllegalArgumentException("--server and --index are required for server target mode.");
            }
            if (targetKind == TargetKind.LOCAL_DIRECTORY) {
                if (targetDirectory == null) {
                    throw new IllegalArgumentException("--target-directory is required for local-directory target mode.");
                }
                validateDirectAnalyzer(analyzer);
            }
            if (!List.of("text", "json").contains(report) || !List.of("auto", "on", "off").contains(gzip)) {
                throw new IllegalArgumentException("Report or gzip option is invalid.");
            }
            if (!List.of("canonical-url", "url-sha256-or-canonical-url").contains(keyPolicy)) {
                throw new IllegalArgumentException("Unsupported key policy: " + keyPolicy);
            }
            return new CliOptions(false, targetKind, server, indexId, targetDirectory, localIndexId,
                    replaceExisting, analyzer,
                    List.copyOf(rootMaps), List.copyOf(fileMaps), List.copyOf(urlAliases),
                    List.copyOf(includes), List.copyOf(excludes), followSymlinks, dryRun, report, gzip,
                    statePath, resumePath, bearerEnv, bearerFile, stdinToken, maxFiles, maxTotalBytes,
                    maxFileBytes, maxDepth, maxDiagnostics, metadataProfile, keyPolicy,
                    failOnUnsupportedContentType, showSkipped);
        }

        private static CliOptions empty(final boolean help) {
            return new CliOptions(help, TargetKind.SERVER, null, "", null, "local-index", false,
                    "plain-text-lowercase", List.of(), List.of(), List.of(), List.of(), List.of(), false,
                    false, "text", "auto", null, null, null, null, false, 0L, 0L, 0L, 0, 0,
                    "web-public-v1", "canonical-url", false, false);
        }

        private static Path configPath(final String[] args) {
            int index = 1;
            while (index < args.length) {
                if ("--config".equals(args[index])) {
                    index++;
                    return Path.of(value(args, index, "--config"));
                }
                index++;
            }
            return null;
        }

        private static TargetKind targetKind(final String value) {
            if ("server".equals(value)) {
                return TargetKind.SERVER;
            }
            if ("local-directory".equals(value) || "direct".equals(value)) {
                return TargetKind.LOCAL_DIRECTORY;
            }
            throw new IllegalArgumentException("Unsupported target kind: " + value);
        }

        private static void validateDirectAnalyzer(final String analyzer) {
            if (!"plain-text".equals(analyzer) && !"plain-text-lowercase".equals(analyzer)) {
                throw new IllegalArgumentException(
                        "Direct local-directory mode supports only plain-text or plain-text-lowercase analyzers.");
            }
        }

        private static void validateAliases(final List<UrlAlias> aliases, final Path sourceRoot) {
            if (!aliases.isEmpty() && sourceRoot == null) {
                throw new IllegalArgumentException("URL aliases require a source root.");
            }
        }

        private static String value(final String[] args, final int index, final String option) {
            if (index >= args.length) {
                throw new IllegalArgumentException(option + " requires a value.");
            }
            return args[index];
        }

        private static long positiveLong(final String value, final String option) {
            final long parsed;
            try {
                parsed = Long.parseLong(value);
            } catch (final NumberFormatException exception) {
                throw new IllegalArgumentException(option + " must be a positive integer value: " + value, exception);
            }
            if (parsed <= 0L) {
                throw new IllegalArgumentException(option + " must be positive: " + value);
            }
            return parsed;
        }

        private static int positiveInt(final String value, final String option) {
            final int parsed;
            try {
                parsed = Integer.parseInt(value);
            } catch (final NumberFormatException exception) {
                throw new IllegalArgumentException(option + " must be a positive integer value: " + value, exception);
            }
            if (parsed <= 0) {
                throw new IllegalArgumentException(option + " must be positive: " + value);
            }
            return parsed;
        }
    }

    private record ConfigDefaults(
            TargetKind targetKind,
            URI server,
            String indexId,
            Path targetDirectory,
            String localIndexId,
            boolean replaceExisting,
            String analyzer,
            Path sourceRoot,
            URI defaultBaseUrl,
            List<UrlAlias> urlAliases,
            List<String> includes,
            List<String> excludes,
            boolean followSymlinks,
            boolean dryRun,
            String report,
            String gzip,
            Path statePath,
            Path resumePath,
            String bearerEnv,
            Path bearerFile,
            boolean stdinToken,
            long maxFiles,
            long maxTotalBytes,
            long maxFileBytes,
            int maxDepth,
            int maxDiagnostics,
            String metadataProfile,
            String keyPolicy,
            boolean failOnUnsupportedContentType,
            boolean showSkipped) {

        static ConfigDefaults load(final Path path) {
            if (path == null) {
                return empty();
            }
            try {
                return SmallYamlConfigParser.parse(path);
            } catch (final IOException exception) {
                throw new IllegalArgumentException("Unable to read YAML configuration.", exception);
            }
        }

        static ConfigDefaults empty() {
            return new ConfigDefaults(
                    TargetKind.SERVER,
                    null,
                    null,
                    null,
                    "local-index",
                    false,
                    "plain-text-lowercase",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    false,
                    false,
                    "text",
                    "auto",
                    null,
                    null,
                    null,
                    null,
                    false,
                    100_000L,
                    1_073_741_824L,
                    20_971_520L,
                    64,
                    100,
                    "web-public-v1",
                    "canonical-url",
                    false,
                    false);
        }
    }

    private static final class SmallYamlConfigParser {

        private SmallYamlConfigParser() {
        }

        static ConfigDefaults parse(final Path path) throws IOException {
            TargetKind targetKind = TargetKind.SERVER;
            URI server = null;
            String indexId = null;
            Path targetDirectory = null;
            String localIndexId = "local-index";
            boolean replaceExisting = false;
            String analyzer = "plain-text-lowercase";
            Path sourceRoot = null;
            URI defaultBaseUrl = null;
            final ArrayList<UrlAlias> urlAliases = new ArrayList<>();
            final ArrayList<String> includes = new ArrayList<>();
            final ArrayList<String> excludes = new ArrayList<>();
            boolean followSymlinks = false;
            boolean dryRun = false;
            String report = "text";
            String gzip = "auto";
            Path statePath = null;
            Path resumePath = null;
            String bearerEnv = null;
            Path bearerFile = null;
            boolean stdinToken = false;
            long maxFiles = 100_000L;
            long maxTotalBytes = 1_073_741_824L;
            long maxFileBytes = 20_971_520L;
            int maxDepth = 64;
            int maxDiagnostics = 100;
            String metadataProfile = "web-public-v1";
            String keyPolicy = "canonical-url";
            boolean failOnUnsupportedContentType = false;
            boolean showSkipped = false;
            String section = "";
            String nested = "";
            String list = "";
            final UrlAliasBuilder aliasBuilder = new UrlAliasBuilder();
            boolean aliasActive = false;
            final List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (final String rawLine : lines) {
                final String line = stripComment(rawLine);
                if (line.isBlank()) {
                    continue;
                }
                final int indent = indentation(line);
                final String text = line.stripLeading();
                if (indent == 0) {
                    if (aliasActive) {
                        urlAliases.add(aliasBuilder.build());
                        aliasBuilder.reset();
                        aliasActive = false;
                    }
                    section = requireSection(text);
                    nested = "";
                    list = "";
                    continue;
                }
                if ("urlAliases".equals(section)) {
                    if (text.startsWith("- ")) {
                        if (aliasActive) {
                            urlAliases.add(aliasBuilder.build());
                        }
                        aliasBuilder.reset();
                        aliasActive = true;
                        applyAliasField(aliasBuilder, text.substring(2));
                    } else if (aliasActive) {
                        applyAliasField(aliasBuilder, text);
                    } else {
                        throw new IllegalArgumentException("urlAliases must contain list entries.");
                    }
                    continue;
                }
                if (indent == 2 && text.endsWith(":")) {
                    nested = text.substring(0, text.length() - 1);
                    list = nested;
                    continue;
                }
                if (text.startsWith("- ")) {
                    final String value = scalar(text.substring(2));
                    if ("source".equals(section) && "include".equals(list)) {
                        includes.add(value);
                    } else if ("source".equals(section) && "exclude".equals(list)) {
                        excludes.add(value);
                    } else {
                        throw new IllegalArgumentException("Unsupported YAML list entry.");
                    }
                    continue;
                }
                final KeyValue pair = keyValue(text);
                if ("target".equals(section) && "kind".equals(pair.key)) {
                    targetKind = CliOptions.targetKind(pair.value);
                } else if ("server".equals(section) && "baseUrl".equals(pair.key)) {
                    server = URI.create(pair.value);
                } else if ("server".equals(section) && "authentication".equals(nested) && "env".equals(pair.key)) {
                    bearerEnv = pair.value;
                } else if ("server".equals(section) && "authentication".equals(nested) && "kind".equals(pair.key)) {
                    if (!"bearer-env".equals(pair.value)) {
                        throw new IllegalArgumentException("Only bearer-env authentication is supported in YAML.");
                    }
                } else if ("index".equals(section) && "id".equals(pair.key)) {
                    indexId = pair.value;
                } else if ("localDirectory".equals(section) && "path".equals(pair.key)) {
                    targetDirectory = Path.of(pair.value);
                } else if ("localDirectory".equals(section) && "indexId".equals(pair.key)) {
                    localIndexId = pair.value;
                } else if ("localDirectory".equals(section) && "replaceExisting".equals(pair.key)) {
                    replaceExisting = booleanValue(pair.value, pair.key);
                } else if ("localDirectory".equals(section) && "analyzer".equals(nested) && "tokenizer".equals(pair.key)) {
                    if (!"PLAIN_TEXT".equals(pair.value) && !"plain-text".equals(pair.value)) {
                        throw new IllegalArgumentException("Direct analyzer tokenizer must be PLAIN_TEXT.");
                    }
                } else if ("localDirectory".equals(section) && "analyzer".equals(nested) && "filters".equals(pair.key)) {
                    analyzer = analyzerFromYamlFilters(pair.value);
                } else if ("localDirectory".equals(section) && "analyzer".equals(pair.key)) {
                    analyzer = pair.value;
                } else if ("source".equals(section) && "root".equals(pair.key)) {
                    sourceRoot = Path.of(pair.value);
                } else if ("source".equals(section) && "defaultBaseUrl".equals(pair.key)) {
                    defaultBaseUrl = normalizedBaseUrl(pair.value);
                } else if ("source".equals(section) && "followSymlinks".equals(pair.key)) {
                    followSymlinks = booleanValue(pair.value, pair.key);
                } else if ("ingest".equals(section) && "mode".equals(pair.key)) {
                    if (!"upload-source".equals(pair.value)) {
                        throw new IllegalArgumentException("Only upload-source ingest mode is supported.");
                    }
                } else if ("ingest".equals(section) && "dryRun".equals(pair.key)) {
                    dryRun = booleanValue(pair.value, pair.key);
                } else if ("ingest".equals(section) && "metadataProfile".equals(pair.key)) {
                    metadataProfile = pair.value;
                } else if ("ingest".equals(section) && "keyPolicy".equals(pair.key)) {
                    keyPolicy = pair.value;
                } else if ("ingest".equals(section) && "maxFileBytes".equals(pair.key)) {
                    maxFileBytes = CliOptions.positiveLong(pair.value, "ingest.maxFileBytes");
                } else if ("ingest".equals(section) && "maxFiles".equals(pair.key)) {
                    maxFiles = CliOptions.positiveLong(pair.value, "ingest.maxFiles");
                } else if ("ingest".equals(section) && "maxTotalBytes".equals(pair.key)) {
                    maxTotalBytes = CliOptions.positiveLong(pair.value, "ingest.maxTotalBytes");
                } else if ("ingest".equals(section) && "maxDepth".equals(pair.key)) {
                    maxDepth = CliOptions.positiveInt(pair.value, "ingest.maxDepth");
                } else if ("ingest".equals(section) && "failOnUnsupportedContentType".equals(pair.key)) {
                    failOnUnsupportedContentType = booleanValue(pair.value, pair.key);
                } else if ("ingest".equals(section) && "gzip".equals(pair.key)) {
                    gzip = pair.value;
                } else if ("report".equals(section) && "format".equals(pair.key)) {
                    report = pair.value;
                } else if ("report".equals(section) && "maxFailures".equals(pair.key)) {
                    maxDiagnostics = CliOptions.positiveInt(pair.value, "report.maxFailures");
                } else if ("report".equals(section) && "showSkipped".equals(pair.key)) {
                    showSkipped = booleanValue(pair.value, pair.key);
                } else if ("resume".equals(section) && "state".equals(pair.key)) {
                    statePath = Path.of(pair.value);
                } else if ("resume".equals(section) && "resume".equals(pair.key)) {
                    resumePath = Path.of(pair.value);
                } else {
                    throw new IllegalArgumentException("Unsupported YAML configuration field: " + section + "." + pair.key);
                }
                list = "";
            }
            if (aliasActive) {
                urlAliases.add(aliasBuilder.build());
            }
            return new ConfigDefaults(targetKind, server, indexId, targetDirectory, localIndexId, replaceExisting,
                    analyzer, sourceRoot, defaultBaseUrl, List.copyOf(urlAliases),
                    List.copyOf(includes), List.copyOf(excludes), followSymlinks, dryRun, report, gzip,
                    statePath, resumePath, bearerEnv, bearerFile, stdinToken, maxFiles, maxTotalBytes,
                    maxFileBytes, maxDepth, maxDiagnostics, metadataProfile, keyPolicy,
                    failOnUnsupportedContentType, showSkipped);
        }

        private static String analyzerFromYamlFilters(final String value) {
            if (value.isBlank() || "[]".equals(value) || "none".equals(value)) {
                return "plain-text";
            }
            if ("LOWERCASE".equals(value) || "[LOWERCASE]".equals(value) || "lowercase".equals(value)) {
                return "plain-text-lowercase";
            }
            throw new IllegalArgumentException("Direct analyzer filters support only LOWERCASE.");
        }

        private static String requireSection(final String text) {
            if (!text.endsWith(":")) {
                throw new IllegalArgumentException("Top-level YAML entries must be sections.");
            }
            return text.substring(0, text.length() - 1);
        }

        private static void applyAliasField(final UrlAliasBuilder builder, final String text) {
            final KeyValue pair = keyValue(text);
            if ("localPath".equals(pair.key)) {
                builder.localPath = pair.value;
            } else if ("baseUrl".equals(pair.key)) {
                builder.baseUrl = pair.value;
            } else {
                throw new IllegalArgumentException("Unsupported urlAliases field: " + pair.key);
            }
        }

        private static KeyValue keyValue(final String text) {
            final int separator = text.indexOf(':');
            if (separator <= 0) {
                throw new IllegalArgumentException("YAML entry must use key: value syntax.");
            }
            return new KeyValue(text.substring(0, separator).trim(), scalar(text.substring(separator + 1)));
        }

        private static String scalar(final String value) {
            final String trimmed = value.trim();
            if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                return trimmed.substring(1, trimmed.length() - 1);
            }
            if (trimmed.length() >= 2 && trimmed.startsWith("'") && trimmed.endsWith("'")) {
                return trimmed.substring(1, trimmed.length() - 1);
            }
            return trimmed;
        }

        private static int indentation(final String line) {
            int count = 0;
            while (count < line.length() && line.charAt(count) == ' ') {
                count++;
            }
            return count;
        }

        private static String stripComment(final String line) {
            final int comment = line.indexOf('#');
            if (comment < 0) {
                return line;
            }
            return line.substring(0, comment);
        }
    }

    private record KeyValue(String key, String value) {
    }

    private static final class UrlAliasBuilder {
        private String localPath = "";
        private String baseUrl = "";

        void reset() {
            localPath = "";
            baseUrl = "";
        }

        UrlAlias build() {
            if (localPath.isBlank() || baseUrl.isBlank()) {
                throw new IllegalArgumentException("Each URL alias must define localPath and baseUrl.");
            }
            return UrlAlias.from(localPath, baseUrl);
        }
    }

    private record RootMap(Path root, URI baseUrl) {
        static RootMap parse(final String value) {
            final int separator = value.indexOf('=');
            if (separator <= 0 || separator == value.length() - 1) {
                throw new IllegalArgumentException("--map must use <localRoot>=<publicBaseUrl>.");
            }
            final URI base = normalizedBaseUrl(value.substring(separator + 1));
            return new RootMap(Path.of(value.substring(0, separator)).toAbsolutePath().normalize(), base);
        }
    }

    private record FileMap(Path file, URI url) {
        static FileMap parse(final String value) {
            final int separator = value.indexOf('=');
            if (separator <= 0 || separator == value.length() - 1) {
                throw new IllegalArgumentException("--file-map must use <localFile>=<publicUrl>.");
            }
            return new FileMap(
                    Path.of(value.substring(0, separator)).toAbsolutePath().normalize(),
                    URI.create(value.substring(separator + 1)));
        }
    }

    private record UrlAlias(String localPath, URI baseUrl) {
        static UrlAlias parse(final String value) {
            final int separator = value.indexOf('=');
            if (separator <= 0 || separator == value.length() - 1) {
                throw new IllegalArgumentException("--url-alias must use <localPath>=<publicBaseUrl>.");
            }
            return from(value.substring(0, separator), value.substring(separator + 1));
        }

        static UrlAlias from(final String localPath, final String baseUrl) {
            final Path normalized = Path.of(localPath).normalize();
            if (normalized.isAbsolute() || normalized.startsWith("..") || normalized.toString().isBlank()) {
                throw new IllegalArgumentException("URL alias localPath must be relative to the source root.");
            }
            return new UrlAlias(normalizeRelative(normalized), normalizedBaseUrl(baseUrl));
        }

        boolean matches(final String relativePath) {
            return relativePath.equals(localPath) || relativePath.startsWith(localPath + '/');
        }

        String suffix(final String relativePath) {
            if (relativePath.equals(localPath)) {
                return "";
            }
            return relativePath.substring(localPath.length() + 1);
        }
    }

    private record SourceDocument(
            Path path,
            String relativePath,
            URI sourceUrl,
            String documentKey,
            String clientRecordId,
            long size,
            FileTime lastModified,
            String contentType) {
    }

    private static final class SourcePlanner {

        private final CliOptions options;
        private final ArrayList<String> diagnostics = new ArrayList<>();
        private final ArrayList<PathMatcher> includeMatchers;
        private final ArrayList<PathMatcher> excludeMatchers;
        private long discoveredFiles;
        private long skippedFiles;

        SourcePlanner(final CliOptions options) {
            this.options = options;
            final FileSystem fileSystem = FileSystems.getDefault();
            this.includeMatchers = matchers(fileSystem, options.includes);
            this.excludeMatchers = matchers(fileSystem, options.excludes);
        }

        List<SourceDocument> plan() throws IOException {
            final ArrayList<SourceDocument> documents = new ArrayList<>();
            for (final RootMap map : options.rootMaps) {
                walkRoot(map, documents);
            }
            for (final FileMap map : options.fileMaps) {
                addFileMap(map, documents);
            }
            documents.sort(Comparator.comparing(SourceDocument::documentKey));
            enforceLimitsAndDuplicates(documents);
            return List.copyOf(documents);
        }

        long discoveredFiles() {
            return discoveredFiles;
        }

        long skippedFiles() {
            return skippedFiles;
        }

        List<String> diagnostics() {
            return List.copyOf(diagnostics);
        }

        private void walkRoot(final RootMap map, final ArrayList<SourceDocument> documents) throws IOException {
            if (!Files.isDirectory(map.root, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("Mapped root is not a directory: " + map.root);
            }
            final HashSet<Path> visitedDirectories = new HashSet<>();
            walkDirectory(map, map.root, 0, visitedDirectories, documents);
        }

        private void walkDirectory(
                final RootMap map,
                final Path directory,
                final int depth,
                final Set<Path> visitedDirectories,
                final ArrayList<SourceDocument> documents) throws IOException {
            if (depth > options.maxDepth || isHidden(directory, map.root)) {
                return;
            }
            if (options.followSymlinks) {
                final Path real = directory.toRealPath();
                if (!visitedDirectories.add(real)) {
                    diagnostic("SYMLINK_CYCLE " + directory);
                    return;
                }
            }
            final ArrayList<Path> children = new ArrayList<>();
            try (java.util.stream.Stream<Path> stream = Files.list(directory)) {
                stream.forEach(children::add);
            }
            children.sort(Comparator.comparing(path -> normalizeRelative(map.root.relativize(path))));
            for (final Path child : children) {
                if (Files.isSymbolicLink(child) && !options.followSymlinks) {
                    diagnostic("SYMLINK_SKIPPED " + child);
                } else if (isDirectory(child)) {
                    if (insideRoot(map, child)) {
                        walkDirectory(map, child, depth + 1, visitedDirectories, documents);
                    } else {
                        diagnostic("OUTSIDE_ROOT_SYMLINK_SKIPPED " + child);
                    }
                } else {
                    try {
                        addRootFile(map, child, documents);
                    } catch (final IOException exception) {
                        diagnostic("FILE_SKIPPED " + child);
                    }
                }
            }
        }

        private void addRootFile(
                final RootMap map,
                final Path file,
                final ArrayList<SourceDocument> documents) throws IOException {
            if (!insideRoot(map, file)) {
                diagnostic("OUTSIDE_ROOT_SYMLINK_SKIPPED " + file);
                return;
            }
            if (!isRegularFile(file)) {
                diagnostic("SPECIAL_FILE_SKIPPED " + file);
                return;
            }
            discoveredFiles++;
            if (isHidden(file, map.root)) {
                diagnostic("HIDDEN_FILE_SKIPPED " + normalizeRelative(map.root.relativize(file)));
                return;
            }
            final String relative = normalizeRelative(map.root.relativize(file));
            if (!included(relative)) {
                diagnostic("FILTERED_FILE_SKIPPED " + relative);
                return;
            }
            final URI sourceUrl = sourceUrl(map, relative);
            addDocument(file, relative, sourceUrl, documents);
        }

        private URI sourceUrl(final RootMap map, final String relative) {
            UrlAlias selected = null;
            for (final UrlAlias alias : options.urlAliases) {
                if (alias.matches(relative)
                        && (selected == null || alias.localPath.length() > selected.localPath.length())) {
                    selected = alias;
                }
            }
            if (selected == null) {
                return URI.create(map.baseUrl + encodePath(relative));
            }
            final String suffix = selected.suffix(relative);
            if (suffix.isEmpty()) {
                return selected.baseUrl;
            }
            return URI.create(selected.baseUrl + encodePath(suffix));
        }

        private void addFileMap(final FileMap map, final ArrayList<SourceDocument> documents) throws IOException {
            if (!isRegularFile(map.file)) {
                diagnostic("FILE_MAP_SKIPPED " + map.file);
                return;
            }
            discoveredFiles++;
            addDocument(map.file, map.file.getFileName().toString(), map.url, documents);
        }

        private void addDocument(
                final Path file,
                final String relative,
                final URI sourceUrl,
                final ArrayList<SourceDocument> documents) throws IOException {
            final long size = Files.size(file);
            if (size > options.maxFileBytes) {
                diagnostic("FILE_TOO_LARGE " + relative);
                return;
            }
            final String contentType = contentType(file);
            if (options.failOnUnsupportedContentType && "application/octet-stream".equals(contentType)) {
                throw new IllegalArgumentException("Unsupported content type for selected source file: " + relative);
            }
            final FileTime lastModified = lastModifiedTime(file);
            final String key = documentKey(sourceUrl, options.keyPolicy);
            final String clientRecordId = "doc-" + sha256Hex(key);
            documents.add(new SourceDocument(file, relative, sourceUrl, key, clientRecordId, size, lastModified, contentType));
        }

        private FileTime lastModifiedTime(final Path file) throws IOException {
            if (options.followSymlinks) {
                return Files.getLastModifiedTime(file);
            }
            return Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS);
        }

        private boolean isDirectory(final Path path) {
            if (options.followSymlinks) {
                return Files.isDirectory(path);
            }
            return Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
        }

        private boolean isRegularFile(final Path path) {
            if (options.followSymlinks) {
                return Files.isRegularFile(path);
            }
            return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
        }

        private boolean insideRoot(final RootMap map, final Path path) throws IOException {
            if (!options.followSymlinks || !Files.isSymbolicLink(path)) {
                return true;
            }
            return path.toRealPath().startsWith(map.root.toRealPath());
        }

        private void enforceLimitsAndDuplicates(final List<SourceDocument> documents) {
            final HashSet<String> urls = new HashSet<>();
            final HashSet<String> keys = new HashSet<>();
            long totalBytes = 0L;
            for (final SourceDocument document : documents) {
                if (!urls.add(document.sourceUrl.toString()) || !keys.add(document.documentKey)) {
                    throw new IllegalArgumentException("Duplicate canonical URL or document key detected.");
                }
                totalBytes += document.size;
                if (documents.size() > options.maxFiles || totalBytes > options.maxTotalBytes) {
                    throw new IllegalArgumentException("Traversal limit exceeded.");
                }
            }
        }

        private boolean included(final String relative) {
            final Path matchPath = Path.of(relative);
            for (final PathMatcher matcher : excludeMatchers) {
                if (matcher.matches(matchPath)) {
                    return false;
                }
            }
            if (includeMatchers.isEmpty()) {
                return true;
            }
            for (final PathMatcher matcher : includeMatchers) {
                if (matcher.matches(matchPath)) {
                    return true;
                }
            }
            return false;
        }

        private void diagnostic(final String value) {
            skippedFiles++;
            if (diagnostics.size() < options.maxDiagnostics) {
                diagnostics.add(value);
            }
        }
    }

    private static final class SourceUploader {

        private static final int MAX_REJECTION_REASON_LENGTH = 96;
        private static final Pattern REJECTION_REASON = Pattern.compile("[A-Z0-9_]+");

        private final HttpClient client;
        private final CliOptions options;
        private final String token;

        SourceUploader(final HttpClient client, final CliOptions options, final String token) {
            this.client = client;
            this.options = options;
            this.token = token;
        }

        UploadResult upload(final SourceDocument document) throws IOException, InterruptedException {
            final byte[] body = frame(document, Files.readAllBytes(document.path), options);
            final boolean gzip = "on".equals(options.gzip) || ("auto".equals(options.gzip) && body.length > 1024);
            final byte[] requestBody = gzip ? gzip(body) : body;
            final URI endpoint = options.server.resolve("/v1/indexes/" + options.indexId + "/document-sources:stream");
            final HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint)
                    .header("Content-Type", MEDIA_TYPE)
                    .header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(requestBody));
            if (gzip) {
                builder.header("Content-Encoding", "gzip");
            }
            final HttpResponse<String> response = client.send(
                    builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 202 && response.statusCode() != 207) {
                throw new RequestFailureException("Backend source upload failed with HTTP status "
                        + response.statusCode() + '.');
            }
            return parseResult(document, response.body());
        }

        private UploadResult parseResult(final SourceDocument document, final String body) throws IOException {
            final String marker = "\"clientRecordId\":" + quote(document.clientRecordId);
            final int markerIndex = body.indexOf(marker);
            if (markerIndex < 0) {
                throw new RequestFailureException("Backend source upload response did not include the document result.");
            }
            final int recordStart = body.lastIndexOf('{', markerIndex);
            final int recordEnd = body.indexOf('}', markerIndex);
            if (recordStart < 0 || recordEnd < 0 || recordEnd <= recordStart) {
                throw new RequestFailureException("Backend source upload response was malformed.");
            }
            final String record = body.substring(recordStart, recordEnd + 1);
            if (record.contains("\"status\":\"ACCEPTED\"")) {
                return new UploadResult(DocumentUploadStatus.ACCEPTED, "OK");
            }
            if (record.contains("\"status\":\"REJECTED\"")) {
                return new UploadResult(DocumentUploadStatus.REJECTED, rejectionReason(record));
            }
            throw new RequestFailureException("Backend source upload response did not include a final document status.");
        }

        private String rejectionReason(final String record) {
            final String marker = "\"reason\":";
            final int reasonIndex = record.indexOf(marker);
            if (reasonIndex < 0) {
                return "REJECTED";
            }
            final int valueStart = reasonIndex + marker.length();
            if (valueStart >= record.length() || record.charAt(valueStart) != '"') {
                return "REJECTED";
            }
            final int valueEnd = record.indexOf('"', valueStart + 1);
            if (valueEnd <= valueStart + 1 || valueEnd - valueStart - 1 > MAX_REJECTION_REASON_LENGTH) {
                return "REJECTED";
            }
            final String reason = record.substring(valueStart + 1, valueEnd);
            return REJECTION_REASON.matcher(reason).matches() ? reason : "REJECTED";
        }
    }

    private enum DocumentUploadStatus {
        ACCEPTED,
        REJECTED
    }

    private record UploadResult(DocumentUploadStatus status, String reason) {
    }

    private static final class LocalDirectoryIndexer {

        private final CliOptions options;

        LocalDirectoryIndexer(final CliOptions options) {
            this.options = options;
        }

        void build(final List<SourceDocument> documents) throws IOException {
            prepareTargetDirectory();
            final AnalyzerProfileDescriptor analyzer = analyzerDescriptor(options.analyzer);
            final ResidentPersistentOpenOptions openOptions = directOpenOptions(analyzer);
            final ArrayList<DocumentMutation> mutations = new ArrayList<>(documents.size());
            for (final SourceDocument document : documents) {
                mutations.add(new AddDocument(documentInput(document)));
            }
            try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                    options.targetDirectory.toAbsolutePath().normalize(),
                    openOptions)) {
                if (!mutations.isEmpty()) {
                    kernel.applyMutations(List.copyOf(mutations));
                }
            }
        }

        private void prepareTargetDirectory() throws IOException {
            final Path target = options.targetDirectory.toAbsolutePath().normalize();
            validateTargetSafety(target);
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.isSymbolicLink(target)) {
                    throw new IllegalArgumentException("Direct target directory must not be a symbolic link.");
                }
                if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IllegalArgumentException("Direct target path is not a directory: " + target);
                }
                if (!isDirectoryEmpty(target)) {
                    if (!options.replaceExisting) {
                        throw new IllegalArgumentException(
                                "Direct target directory is not empty; set replaceExisting explicitly to replace it.");
                    }
                    deleteDirectoryContents(target);
                }
            }
            Files.createDirectories(target);
        }

        private void validateTargetSafety(final Path target) {
            final Path absoluteRoot = target.getRoot();
            if (absoluteRoot != null && absoluteRoot.equals(target)) {
                throw new IllegalArgumentException("Direct target directory must not be the filesystem root.");
            }
            final Path repositoryRoot = Path.of("").toAbsolutePath().normalize();
            if (target.equals(repositoryRoot)) {
                throw new IllegalArgumentException("Direct target directory must not be the repository root.");
            }
            for (final RootMap map : options.rootMaps) {
                final Path source = map.root.toAbsolutePath().normalize();
                if (target.equals(source) || target.startsWith(source) || source.startsWith(target)) {
                    throw new IllegalArgumentException(
                            "Direct target directory must not overlap a configured source root.");
                }
            }
            for (final FileMap map : options.fileMaps) {
                final Path source = map.file.toAbsolutePath().normalize();
                if (source.equals(target) || source.startsWith(target)) {
                    throw new IllegalArgumentException(
                            "Direct target directory must not contain a configured source file mapping.");
                }
            }
        }

        private static boolean isDirectoryEmpty(final Path directory) throws IOException {
            try (java.util.stream.Stream<Path> stream = Files.list(directory)) {
                return stream.findAny().isEmpty();
            }
        }

        private static void deleteDirectoryContents(final Path directory) throws IOException {
            final ArrayList<Path> paths = new ArrayList<>();
            try (java.util.stream.Stream<Path> stream = Files.walk(directory)) {
                stream.forEach(paths::add);
            }
            paths.sort(Comparator.reverseOrder());
            for (final Path path : paths) {
                if (!path.equals(directory)) {
                    Files.delete(path);
                }
            }
        }

        private DocumentInput documentInput(final SourceDocument document) throws IOException {
            if (!"text/plain".equals(document.contentType)) {
                throw new IllegalArgumentException(
                        "Direct local-directory mode currently supports only text/plain files: "
                                + document.relativePath);
            }
            final byte[] textBytes = Files.readString(document.path, StandardCharsets.UTF_8)
                    .getBytes(StandardCharsets.UTF_8);
            if (textBytes.length != document.size) {
                throw new IOException("Source file changed while reading: " + document.path);
            }
            final DocumentKey key = directDocumentKey(document.documentKey, options.keyPolicy);
            final String metadata = "sourceUrl=" + document.sourceUrl
                    + "\nsourceLabel=" + sourceLabel(document.relativePath)
                    + "\nrelativePath=" + document.relativePath
                    + "\ncontentType=" + document.contentType
                    + "\nmetadataProfile=" + options.metadataProfile;
            return DocumentInput.withDocumentKeyAndMetadata(
                    document.clientRecordId,
                    List.of(new DocumentField(BODY_FIELD_NAME, textBytes)),
                    key,
                    DocumentMetadata.utf8(metadata));
        }
    }

    private enum LocalLowercaseVariantProducer implements LexicalVariantProducer {
        INSTANCE;

        @Override
        public void produceVariants(
                final IngestWorkspace workspace,
                final byte[] sourceBytes,
                final int offset,
                final int length,
                final int maxEvidenceWeight,
                final LexicalVariantSink sink) {
            Objects.requireNonNull(workspace, "workspace");
            Objects.requireNonNull(sourceBytes, "sourceBytes");
            Objects.requireNonNull(sink, "sink");
            if (offset < 0 || length <= 0 || offset > sourceBytes.length - length) {
                throw new IndexOutOfBoundsException("Token slice is outside the source byte array or empty.");
            }
            if (maxEvidenceWeight <= 0) {
                throw new IllegalArgumentException("maxEvidenceWeight must be positive: " + maxEvidenceWeight);
            }
            final byte[] lower = lowercaseLikeAnalyzerRuntime(sourceBytes, offset, length);
            sink.acceptVariant(
                    lower,
                    0,
                    lower.length,
                    LexicalVariantKind.PRIMARY.ordinal(),
                    maxEvidenceWeight,
                    WeightSemantics.EXACT.ordinal());
        }
    }

    private static byte[] lowercaseLikeAnalyzerRuntime(
            final byte[] sourceBytes,
            final int offset,
            final int length) {
        final String token = new String(sourceBytes, offset, length, StandardCharsets.UTF_8);
        final StringBuilder builder = new StringBuilder(token.length());
        int index = 0;
        while (index < token.length()) {
            final int codePoint = token.codePointAt(index);
            // Mirrors the analyzer runtime's deterministic one-code-point lowercase semantics.
            builder.appendCodePoint(Character.toLowerCase(codePoint));
            index += Character.charCount(codePoint);
        }
        return builder.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static final class RequestFailureException extends IOException {

        private static final long serialVersionUID = 1L;

        RequestFailureException(final String message) {
            super(message);
        }
    }

    private static final class ResumeState {

        private static final String VERSION = "EGOTHOR_LOCAL_INDEXER_STATE_V2";
        private final StateIdentity identity;
        private final LinkedHashMap<String, StateRecord> records = new LinkedHashMap<>();

        ResumeState(final StateIdentity identity) {
            this.identity = identity;
        }

        static ResumeState load(final CliOptions options) throws IOException {
            final StateIdentity expectedIdentity = StateIdentity.from(options);
            final ResumeState state = new ResumeState(expectedIdentity);
            final Path path = options.resumePath;
            if (path == null || !Files.exists(path)) {
                return state;
            }
            try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                final String line = reader.readLine();
                if ("EGOTHOR_LOCAL_INDEXER_STATE_V1".equals(line)) {
                    throw new IllegalArgumentException(
                            "Resume state version is unsupported; create a new state file for this CLI version.");
                }
                if (!VERSION.equals(line)) {
                    throw new IllegalArgumentException("Resume state version is unsupported.");
                }
                final StateIdentity actualIdentity = StateIdentity.read(reader);
                actualIdentity.requireSame(expectedIdentity);
                String recordLine = reader.readLine();
                while (recordLine != null) {
                    if (!recordLine.startsWith("doc\t")) {
                        throw new IllegalArgumentException("Resume state contains an unsupported record.");
                    }
                    final String[] parts = recordLine.split("\t", -1);
                    if (parts.length != 7) {
                        throw new IllegalArgumentException("Resume state contains a malformed document record.");
                    }
                    state.addRecord(parts);
                    recordLine = reader.readLine();
                }
            }
            return state;
        }

        private void addRecord(final String[] parts) {
            records.put(parts[1], new StateRecord(parts[1], parts[2], parts[3],
                    Long.parseLong(parts[4]), Long.parseLong(parts[5]), parts[6]));
        }

        List<SourceDocument> selectForUpload(final List<SourceDocument> documents) {
            final ArrayList<SourceDocument> selected = new ArrayList<>();
            for (final SourceDocument document : documents) {
                final StateRecord record = records.get(document.documentKey);
                if (record == null) {
                    selected.add(document);
                } else if ("ACCEPTED".equals(record.status)) {
                    record.requireSame(document);
                } else if (!"REJECTED".equals(record.status)) {
                    selected.add(document);
                }
            }
            return List.copyOf(selected);
        }

        void record(final SourceDocument document, final UploadResult result) {
            records.put(document.documentKey, new StateRecord(
                    document.documentKey,
                    document.sourceUrl.toString(),
                    document.relativePath,
                    document.size,
                    document.lastModified.toMillis(),
                    result.status.name()));
        }

        Path targetPath(final CliOptions options) {
            if (options.statePath != null) {
                return options.statePath;
            }
            return options.resumePath;
        }

        void store(final Path path) throws IOException {
            final Path absolute = path.toAbsolutePath();
            final Path parent = absolute.getParent() == null ? Path.of(".").toAbsolutePath() : absolute.getParent();
            Files.createDirectories(parent);
            final Path temporary = Files.createTempFile(parent, ".egothor-local-indexer-", ".state.tmp");
            boolean moved = false;
            try {
                final byte[] bytes = serialize().getBytes(StandardCharsets.UTF_8);
                try (FileChannel channel = FileChannel.open(
                        temporary,
                        StandardOpenOption.WRITE,
                        StandardOpenOption.TRUNCATE_EXISTING)) {
                    final ByteBuffer buffer = ByteBuffer.wrap(bytes);
                    while (buffer.hasRemaining()) {
                        channel.write(buffer);
                    }
                    channel.force(true);
                }
                try {
                    Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (final AtomicMoveNotSupportedException exception) {
                    Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
                }
                moved = true;
            } finally {
                if (!moved) {
                    Files.deleteIfExists(temporary);
                }
            }
        }

        private String serialize() {
            final StringBuilder builder = new StringBuilder(256 + (records.size() * 160));
            builder.append(VERSION).append('\n');
            identity.write(builder);
            for (final StateRecord record : records.values()) {
                record.append(builder);
            }
            return builder.toString();
        }
    }

    private record StateIdentity(
            String server,
            String indexId,
            String command,
            String route,
            String mediaType,
            String streamVersion,
            String keyStrategy,
            String mappingFingerprint,
            String runIdentity) {

        static StateIdentity from(final CliOptions options) {
            final String serverText = normalizedServer(options.server);
            final String mappingFingerprint = LocalIndexerCli.mappingFingerprint(options);
            final String runIdentity = sha256Hex(serverText + '\n'
                    + options.indexId + '\n'
                    + COMMAND_IDENTITY + '\n'
                    + ROUTE_IDENTITY + '\n'
                    + MEDIA_TYPE + '\n'
                    + STREAM_VERSION + '\n'
                    + LocalIndexerCli.keyStrategy(options.keyPolicy) + '\n'
                    + mappingFingerprint);
            return new StateIdentity(
                    serverText,
                    options.indexId,
                    COMMAND_IDENTITY,
                    ROUTE_IDENTITY,
                    MEDIA_TYPE,
                    STREAM_VERSION,
                    LocalIndexerCli.keyStrategy(options.keyPolicy),
                    mappingFingerprint,
                    runIdentity);
        }

        static StateIdentity read(final BufferedReader reader) throws IOException {
            final LinkedHashMap<String, String> fields = new LinkedHashMap<>();
            for (int index = 0; index < 9; index++) {
                final String line = reader.readLine();
                if (line == null) {
                    throw new IllegalArgumentException("Resume state identity header is incomplete.");
                }
                final String[] parts = line.split("\t", -1);
                if (parts.length != 2) {
                    throw new IllegalArgumentException("Resume state identity header is malformed.");
                }
                fields.put(parts[0], parts[1]);
            }
            return new StateIdentity(
                    required(fields, "server"),
                    required(fields, "indexId"),
                    required(fields, "command"),
                    required(fields, "route"),
                    required(fields, "mediaType"),
                    required(fields, "streamVersion"),
                    required(fields, "keyStrategy"),
                    required(fields, "mappingFingerprint"),
                    required(fields, "runIdentity"));
        }

        void requireSame(final StateIdentity expected) {
            if (!equals(expected)) {
                throw new IllegalStateException("Resume state identity does not match current server, index, route, or mappings.");
            }
        }

        void write(final StringBuilder builder) {
            appendField(builder, "server", server);
            appendField(builder, "indexId", indexId);
            appendField(builder, "command", command);
            appendField(builder, "route", route);
            appendField(builder, "mediaType", mediaType);
            appendField(builder, "streamVersion", streamVersion);
            appendField(builder, "keyStrategy", keyStrategy);
            appendField(builder, "mappingFingerprint", mappingFingerprint);
            appendField(builder, "runIdentity", runIdentity);
        }

        private static String required(final Map<String, String> fields, final String name) {
            final String value = fields.get(name);
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException("Resume state identity header is missing " + name + '.');
            }
            return value;
        }
    }

    private record StateRecord(
            String key,
            String url,
            String relativePath,
            long size,
            long lastModifiedMillis,
            String status) {

        void requireSame(final SourceDocument document) {
            if (!key.equals(document.documentKey)
                    || !url.equals(document.sourceUrl.toString())
                    || !relativePath.equals(document.relativePath)
                    || size != document.size
                    || lastModifiedMillis != document.lastModified.toMillis()) {
                throw new IllegalStateException("Accepted input changed since the resume state was written.");
            }
        }

        void append(final StringBuilder builder) {
            appendField(builder, "doc", key);
            builder.setLength(builder.length() - 1);
            appendValue(builder, url);
            appendValue(builder, relativePath);
            appendValue(builder, Long.toString(size));
            appendValue(builder, Long.toString(lastModifiedMillis));
            appendValue(builder, status);
            builder.append('\n');
        }
    }

    private static final class CredentialLoader {

        static String load(final CliOptions options, final InputStream input) throws IOException {
            if (options.stdinToken) {
                final Console console = System.console();
                if (console != null) {
                    final char[] secret = console.readPassword();
                    return new String(secret);
                }
                return new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8)).readLine();
            }
            if (options.bearerFile != null) {
                return Files.readString(options.bearerFile, StandardCharsets.UTF_8).trim();
            }
            if (options.bearerEnv != null) {
                final String value = System.getenv(options.bearerEnv);
                if (value != null && !value.isBlank()) {
                    return value.trim();
                }
            }
            final String bearer = System.getenv("EGOTHOR_BEARER_TOKEN");
            if (bearer != null && !bearer.isBlank()) {
                return bearer.trim();
            }
            final String apiKey = System.getenv("EGOTHOR_API_KEY");
            if (apiKey != null && !apiKey.isBlank()) {
                return apiKey.trim();
            }
            throw new IllegalArgumentException("No bearer/API credential source was provided.");
        }
    }

    private static final class Reporter {

        static void report(
                final CliOptions options,
                final List<SourceDocument> documents,
                final List<SourceDocument> selected,
                final long discoveredFiles,
                final long skippedFiles,
                final List<String> diagnostics,
                final PrintStream output) {
            long total = 0L;
            for (final SourceDocument document : selected) {
                total += document.size;
            }
            if ("json".equals(options.report)) {
                output.println("{\"discovered\":" + discoveredFiles
                        + ",\"targetMode\":" + quote(targetModeLabel(options))
                        + ",\"documents\":" + documents.size()
                        + ",\"selected\":" + selected.size()
                        + ",\"skipped\":" + skippedFiles
                        + ",\"totalBytes\":" + total
                        + ",\"documentKeyStrategy\":" + quote(keyStrategy(options.keyPolicy))
                        + ",\"dryRun\":" + options.dryRun + "}");
                return;
            }
            output.println("targetMode=" + targetModeLabel(options));
            output.println("discovered=" + discoveredFiles);
            output.println("documents=" + documents.size());
            output.println("selected=" + selected.size());
            output.println("skipped=" + skippedFiles);
            output.println("totalBytes=" + total);
            output.println("documentKeyStrategy=" + keyStrategy(options.keyPolicy));
            if (options.targetKind == TargetKind.LOCAL_DIRECTORY) {
                output.println("analyzer=" + options.analyzer);
            }
            if (options.dryRun) {
                output.println("mutations=0");
            }
            final int limit = Math.min(selected.size(), 20);
            for (int index = 0; index < limit; index++) {
                final SourceDocument document = selected.get(index);
                output.println(document.path + " -> " + document.sourceUrl
                        + " key=" + document.documentKey + " bytes=" + document.size);
            }
            if (options.showSkipped && !diagnostics.isEmpty()) {
                final int diagnosticsLimit = Math.min(diagnostics.size(), options.maxDiagnostics);
                for (int index = 0; index < diagnosticsLimit; index++) {
                    output.println("skipped[" + index + "]=" + diagnostics.get(index));
                }
            }
        }
    }

    private static ArrayList<PathMatcher> matchers(final FileSystem fileSystem, final List<String> patterns) {
        final ArrayList<PathMatcher> matchers = new ArrayList<>(patterns.size());
        for (final String pattern : patterns) {
            matchers.add(fileSystem.getPathMatcher("glob:" + pattern));
        }
        return matchers;
    }

    private static String normalizedServer(final URI server) {
        String text = server.normalize().toString();
        while (text.endsWith("/") && text.length() > 1) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    private static String mappingFingerprint(final CliOptions options) {
        final ArrayList<String> entries = new ArrayList<>();
        for (final RootMap map : options.rootMaps) {
            entries.add("map\t" + map.root + '\t' + map.baseUrl);
        }
        for (final FileMap map : options.fileMaps) {
            entries.add("fileMap\t" + map.file + '\t' + map.url);
        }
        for (final UrlAlias alias : options.urlAliases) {
            entries.add("urlAlias\t" + alias.localPath + '\t' + alias.baseUrl);
        }
        for (final String include : options.includes) {
            entries.add("include\t" + include);
        }
        for (final String exclude : options.excludes) {
            entries.add("exclude\t" + exclude);
        }
        entries.add("followSymlinks\t" + options.followSymlinks);
        entries.add("metadataProfile\t" + options.metadataProfile);
        entries.add("keyPolicy\t" + options.keyPolicy);
        entries.sort(Comparator.naturalOrder());
        final StringBuilder builder = new StringBuilder(entries.size() * 64);
        for (final String entry : entries) {
            builder.append(entry).append('\n');
        }
        return "sha256:" + sha256Hex(builder.toString());
    }

    private static String documentKey(final URI sourceUrl, final String keyPolicy) {
        final String canonicalUrl = sourceUrl.toString();
        if ("canonical-url".equals(keyPolicy)) {
            return canonicalUrl;
        }
        if ("url-sha256-or-canonical-url".equals(keyPolicy)) {
            return "url-sha256:" + sha256Hex(canonicalUrl);
        }
        throw new IllegalArgumentException("Unsupported key policy: " + keyPolicy);
    }

    private static String keyStrategy(final String keyPolicy) {
        if ("canonical-url".equals(keyPolicy)) {
            return CANONICAL_URL_KEY_STRATEGY;
        }
        if ("url-sha256-or-canonical-url".equals(keyPolicy)) {
            return URL_SHA256_KEY_STRATEGY;
        }
        throw new IllegalArgumentException("Unsupported key policy: " + keyPolicy);
    }

    private static String targetModeLabel(final CliOptions options) {
        if (options.targetKind == TargetKind.LOCAL_DIRECTORY) {
            return "local-directory";
        }
        return "server";
    }

    private static AnalyzerProfileDescriptor analyzerDescriptor(final String analyzer) {
        final List<TokenFilterDescriptor> filters;
        if ("plain-text".equals(analyzer)) {
            filters = List.of();
        } else if ("plain-text-lowercase".equals(analyzer)) {
            filters = List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED));
        } else {
            throw new IllegalArgumentException("Unsupported direct analyzer: " + analyzer);
        }
        return new AnalyzerProfileDescriptor(
                DIRECT_ANALYZER_NAME + '-' + analyzer,
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        "64",
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "delimiter",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "delimiter",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "delimiter")),
                filters,
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static ResidentPersistentOpenOptions directOpenOptions(final AnalyzerProfileDescriptor analyzer) {
        final SchemaSnapshot schema = directSchema(analyzer);
        return ResidentPersistentOpenOptions.defaults(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        BODY_FIELD_NAME,
                        BODY_FIELD_ID,
                        analyzer.analyzerId(),
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        directVariantProducer(analyzer)))),
                DIRECT_TERM_HASH_FUNCTION,
                DIRECT_INGEST_PROFILE,
                DIRECT_BARREL_CONFIG,
                schema,
                ResidentPersistentCompatibilityMetadata.derive(
                        schema,
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        DIRECT_COMPATIBILITY_ID,
                        DIRECT_INGEST_PROFILE,
                        DIRECT_BARREL_CONFIG));
    }

    private static SchemaSnapshot directSchema(final AnalyzerProfileDescriptor analyzer) {
        final AnalyzerId analyzerId = analyzer.analyzerId();
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(BODY_FIELD_ID),
                        BODY_FIELD_NAME,
                        analyzerId,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH))),
                List.of(),
                List.of(analyzer));
    }

    private static LexicalVariantProducer directVariantProducer(final AnalyzerProfileDescriptor analyzer) {
        if (analyzer.filters().isEmpty()) {
            return IdentityVariantProducer.INSTANCE;
        }
        return LocalLowercaseVariantProducer.INSTANCE;
    }

    private static DocumentKey directDocumentKey(final String documentKey, final String keyPolicy) {
        final String strategy = keyStrategy(keyPolicy);
        final byte[] normalized = documentKey.getBytes(StandardCharsets.UTF_8);
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(strategy, normalized);
        final TermHash hash = DIRECT_TERM_HASH_FUNCTION.hash(
                DOCUMENT_KEY_HASH_ANALYZER_ID,
                preimage,
                0,
                preimage.length);
        return DocumentKey.of(strategy, normalized, hash);
    }

    private static void appendField(final StringBuilder builder, final String name, final String value) {
        builder.append(name);
        appendValue(builder, value);
        builder.append('\n');
    }

    private static void appendValue(final StringBuilder builder, final String value) {
        if (value.indexOf('\t') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Resume state value contains an unsupported control character.");
        }
        builder.append('\t').append(value);
    }

    private static String sha256Hex(final String value) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            final StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (final byte current : bytes) {
                final int unsigned = current & 0xff;
                final char high = Character.forDigit((unsigned >>> 4) & 0xf, 16);
                final char low = Character.forDigit(unsigned & 0xf, 16);
                builder.append(high).append(low);
            }
            return builder.toString();
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    private static boolean isHidden(final Path path, final Path root) throws IOException {
        if (path.equals(root)) {
            return false;
        }
        final Path name = path.getFileName();
        return (name != null && name.toString().startsWith(".")) || Files.isHidden(path);
    }

    private static String normalizeRelative(final Path relative) {
        return relative.toString().replace('\\', '/');
    }

    private static String encodePath(final String relative) {
        final String[] segments = relative.split("/");
        final StringBuilder builder = new StringBuilder(relative.length() + 16);
        for (int index = 0; index < segments.length; index++) {
            if (index > 0) {
                builder.append('/');
            }
            encodeSegment(segments[index], builder);
        }
        return builder.toString();
    }

    private static void encodeSegment(final String segment, final StringBuilder builder) {
        final byte[] bytes = segment.getBytes(StandardCharsets.UTF_8);
        for (final byte value : bytes) {
            final int unsigned = value & 0xff;
            if ((unsigned >= 'A' && unsigned <= 'Z')
                    || (unsigned >= 'a' && unsigned <= 'z')
                    || (unsigned >= '0' && unsigned <= '9')
                    || unsigned == '-' || unsigned == '.' || unsigned == '_' || unsigned == '~') {
                builder.append((char) unsigned);
            } else {
                builder.append('%')
                        .append(Character.toUpperCase(Character.forDigit((unsigned >>> 4) & 0xf, 16)))
                        .append(Character.toUpperCase(Character.forDigit(unsigned & 0xf, 16)));
            }
        }
    }

    private static String contentType(final Path file) throws IOException {
        final String probed = Files.probeContentType(file);
        if (probed != null && !probed.isBlank()) {
            return probed;
        }
        final String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (name.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        if (name.endsWith(".doc")) {
            return "application/msword";
        }
        if (name.endsWith(".odt")) {
            return "application/vnd.oasis.opendocument.text";
        }
        if (name.endsWith(".html") || name.endsWith(".htm")) {
            return "text/html";
        }
        if (name.endsWith(".md") || name.endsWith(".markdown")) {
            return "text/markdown";
        }
        if (name.endsWith(".txt")) {
            return "text/plain";
        }
        return "application/octet-stream";
    }

    private static URI normalizedBaseUrl(final String value) {
        URI base = URI.create(value);
        if (base.getScheme() == null) {
            throw new IllegalArgumentException("Public base URL is invalid.");
        }
        if (base.getQuery() != null || base.getFragment() != null) {
            throw new IllegalArgumentException("Public base URL must not include query or fragment components.");
        }
        final String scheme = base.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("Public base URL must use http or https.");
        }
        String text = base.toString();
        if (!text.endsWith("/")) {
            text = text + '/';
        }
        return URI.create(text);
    }

    private static boolean booleanValue(final String value, final String fieldName) {
        if ("true".equals(value)) {
            return true;
        }
        if ("false".equals(value)) {
            return false;
        }
        throw new IllegalArgumentException(fieldName + " must be true or false.");
    }

    private static byte[] frame(final SourceDocument document, final byte[] payload, final CliOptions options) throws IOException {
        if (payload.length != document.size) {
            throw new IOException("Source file changed while reading: " + document.path);
        }
        final String descriptor = "{\"clientRecordId\":\"" + document.clientRecordId + "\""
                + ",\"documentKey\":" + quote(document.documentKey)
                + ",\"documentKeyStrategy\":\"" + keyStrategy(options.keyPolicy) + "\""
                + ",\"sourceUrl\":" + quote(document.sourceUrl.toString())
                + ",\"contentType\":" + quote(document.contentType)
                + ",\"contentLength\":" + document.size
                + ",\"lastModified\":" + quote(Instant.ofEpochMilli(document.lastModified.toMillis()).toString())
                + ",\"seedMetadata\":{\"source\":\"egothor-local-indexer\""
                + ",\"metadataProfile\":" + quote(options.metadataProfile)
                + ",\"relativePath\":" + quote(document.relativePath)
                + ",\"sourceLabel\":" + quote(sourceLabel(document.relativePath))
                + "}}";
        final byte[] descriptorBytes = descriptor.getBytes(StandardCharsets.UTF_8);
        final ByteArrayOutputStream output = new ByteArrayOutputStream(descriptorBytes.length + payload.length + 18);
        output.write(new byte[] {'E', 'G', 'D', 'S', 1, '\n'});
        final ByteBuffer header = ByteBuffer.allocate(Integer.BYTES + Long.BYTES).order(ByteOrder.BIG_ENDIAN);
        header.putInt(descriptorBytes.length);
        header.putLong(payload.length);
        output.write(header.array());
        output.write(descriptorBytes);
        output.write(payload);
        return output.toByteArray();
    }

    private static String sourceLabel(final String relativePath) {
        final int separator = relativePath.lastIndexOf('/');
        if (separator < 0 || separator == relativePath.length() - 1) {
            return relativePath;
        }
        return relativePath.substring(separator + 1);
    }

    private static byte[] gzip(final byte[] bytes) throws IOException {
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(buffer)) {
            gzip.write(bytes);
        }
        return buffer.toByteArray();
    }

    private static String quote(final String value) {
        final StringBuilder builder = new StringBuilder(value.length() + 2);
        builder.append('"');
        for (int index = 0; index < value.length(); index++) {
            final char ch = value.charAt(index);
            if (ch == '"' || ch == '\\') {
                builder.append('\\').append(ch);
            } else if (ch < 0x20) {
                throw new IllegalArgumentException("String contains an unsupported control character.");
            } else {
                builder.append(ch);
            }
        }
        builder.append('"');
        return builder.toString();
    }
}

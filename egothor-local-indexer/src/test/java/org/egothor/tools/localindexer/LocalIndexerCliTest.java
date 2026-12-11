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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.QueryStringSearchOptions;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class LocalIndexerCliTest {

    private static final String BODY_FIELD_NAME = "body";
    private static final int BODY_FIELD_ID = 1;
    private static final Fnv1aTermHashFunction HASH = new Fnv1aTermHashFunction();
    private static final IngestProfile INGEST_PROFILE = IngestProfile.defaultProfile();
    private static final ResidentBarrelConfig BARREL_CONFIG = new ResidentBarrelConfig(16_384, 65_536, 64);

    @TempDir
    private Path temporaryDirectory;

    @Test
    void dryRunDerivesEncodedUrlsAndSkipsHiddenFiles() throws IOException {
        final Path root = temporaryDirectory.resolve("docs");
        Files.createDirectories(root);
        Files.writeString(root.resolve("My File.pdf"), "%PDF-test", StandardCharsets.UTF_8);
        Files.writeString(root.resolve(".hidden.pdf"), "%PDF-hidden", StandardCharsets.UTF_8);
        final ByteArrayOutputStream output = new ByteArrayOutputStream();

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/base/",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(output, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        final String text = output.toString(StandardCharsets.UTF_8);
        assertEquals(0, status);
        assertTrue(text.contains("documents=1"), text);
        assertTrue(text.contains("https://docs.example.test/base/My%20File.pdf"), text);
        assertFalse(text.contains(".hidden.pdf"), text);
    }

    @Test
    void yamlConfigDerivesDefaultAndLongestAliasUrlsWithoutUploadingDuringDryRun() throws IOException {
        final Path root = temporaryDirectory.resolve("yaml");
        final Path docs = root.resolve("docs");
        final Path api = docs.resolve("api");
        Files.createDirectories(api);
        Files.writeString(root.resolve("root.pdf"), "%PDF-root", StandardCharsets.UTF_8);
        Files.writeString(docs.resolve("Guide.pdf"), "%PDF-guide", StandardCharsets.UTF_8);
        Files.writeString(api.resolve("Open API.pdf"), "%PDF-api", StandardCharsets.UTF_8);
        final Path config = temporaryDirectory.resolve("local-index.yaml");
        Files.writeString(
                config,
                """
                server:
                  baseUrl: "https://egothor.example.test"
                  authentication:
                    kind: "bearer-env"
                    env: "EGOTHOR_ROOT_API_KEY"
                index:
                  id: "idx-docs"
                source:
                  root: "%s"
                  defaultBaseUrl: "https://example.org/"
                urlAliases:
                  - localPath: "docs"
                    baseUrl: "https://docs.example.org/"
                  - localPath: "docs/api"
                    baseUrl: "https://example.org/reference/api/"
                ingest:
                  mode: "upload-source"
                  metadataProfile: "web-public-v1"
                  keyPolicy: "url-sha256-or-canonical-url"
                  dryRun: true
                  maxFileBytes: 10485760
                report:
                  format: "text"
                  maxFailures: 50
                  showSkipped: true
                """.formatted(root.toString().replace("\\", "\\\\")),
                StandardCharsets.UTF_8);
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final FakeClient client = new FakeClient();

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--config", config.toString()
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(output, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                client);

        final String text = output.toString(StandardCharsets.UTF_8);
        assertEquals(0, status);
        assertEquals(0, client.calls);
        assertTrue(text.contains("documents=3"), text);
        assertTrue(text.contains("https://example.org/root.pdf"), text);
        assertTrue(text.contains("https://docs.example.org/Guide.pdf"), text);
        assertTrue(text.contains("https://example.org/reference/api/Open%20API.pdf"), text);
    }

    @Test
    void explicitServerTargetYamlRemainsCompatibleWithUploadSourceMode() throws IOException {
        final Path root = temporaryDirectory.resolve("explicit-server");
        Files.createDirectories(root);
        Files.writeString(root.resolve("root.pdf"), "%PDF-root", StandardCharsets.UTF_8);
        final Path config = temporaryDirectory.resolve("explicit-server.yaml");
        Files.writeString(
                config,
                """
                target:
                  kind: "server"
                server:
                  baseUrl: "https://egothor.example.test"
                index:
                  id: "idx-docs"
                source:
                  root: "%s"
                  defaultBaseUrl: "https://example.org/"
                ingest:
                  dryRun: true
                """.formatted(root.toString().replace("\\", "\\\\")),
                StandardCharsets.UTF_8);
        final ByteArrayOutputStream output = new ByteArrayOutputStream();

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--config", config.toString()
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(output, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        final String text = output.toString(StandardCharsets.UTF_8);
        assertEquals(0, status);
        assertTrue(text.contains("targetMode=server"), text);
        assertTrue(text.contains("documents=1"), text);
    }

    @Test
    void directModeDryRunDoesNotCreateTargetAndReportsKeys() throws IOException {
        final Path root = temporaryDirectory.resolve("direct-dry-run");
        final Path target = temporaryDirectory.resolve("direct-target");
        Files.createDirectories(root);
        Files.writeString(root.resolve("Alpha File.txt"), "Alpha BETA", StandardCharsets.UTF_8);
        final ByteArrayOutputStream output = new ByteArrayOutputStream();

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--target", "local-directory",
                        "--target-directory", target.toString(),
                        "--source-root", root.toString(),
                        "--default-base-url", "https://docs.example.test/",
                        "--key-policy", "url-sha256-or-canonical-url",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(output, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        final String text = output.toString(StandardCharsets.UTF_8);
        assertEquals(0, status);
        assertFalse(Files.exists(target));
        assertTrue(text.contains("targetMode=local-directory"), text);
        assertTrue(text.contains("documentKeyStrategy=URL_SHA256_UTF8_V1"), text);
        assertTrue(text.contains("key=url-sha256:"), text);
        assertTrue(text.contains("mutations=0"), text);
    }

    @Test
    void directModeBuildsPersistentTextIndexAndSearchesCaseInsensitively() throws IOException {
        final Path root = temporaryDirectory.resolve("direct-build-source");
        final Path target = temporaryDirectory.resolve("direct-build-target");
        Files.createDirectories(root);
        Files.writeString(root.resolve("guide.txt"), "Alpha BETA guidance", StandardCharsets.UTF_8);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--target", "local-directory",
                        "--target-directory", target.toString(),
                        "--source-root", root.toString(),
                        "--default-base-url", "https://docs.example.test/",
                        "--analyzer", "plain-text-lowercase"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(0, status);
        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(target, directOpenOptions())) {
            final SearchOptions options = SearchOptions.defaults().withQueryStringOptions(
                    QueryStringSearchOptions.strictDefaultField(BODY_FIELD_NAME));
            assertEquals(1L, reopened.search("alpha", 10, options).totalHits());
            assertEquals(1L, reopened.search("ALPHA", 10, options).totalHits());
            assertEquals(1L, reopened.search("BeTa", 10, options).totalHits());
        }
    }

    @Test
    void directModeLowercaseMatchesAnalyzerRuntimeCodePointSemantics() throws IOException {
        final Path root = temporaryDirectory.resolve("direct-unicode-source");
        final Path target = temporaryDirectory.resolve("direct-unicode-target");
        Files.createDirectories(root);
        Files.writeString(root.resolve("city.txt"), "\u0130STANBUL guide", StandardCharsets.UTF_8);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--target", "local-directory",
                        "--target-directory", target.toString(),
                        "--source-root", root.toString(),
                        "--default-base-url", "https://docs.example.test/",
                        "--analyzer", "plain-text-lowercase"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(0, status);
        assertEquals("i", lowercaseLikeAnalyzerRuntime("\u0130"));
        assertNotEquals("i", "\u0130".toLowerCase(java.util.Locale.ROOT));
        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(target, directOpenOptions())) {
            final SearchOptions options = SearchOptions.defaults().withQueryStringOptions(
                    QueryStringSearchOptions.strictDefaultField(BODY_FIELD_NAME));
            assertEquals(1L, reopened.search("istanbul", 10, options).totalHits());
            assertEquals(1L, reopened.search("\u0130STANBUL", 10, options).totalHits());
        }
    }

    @Test
    void directModeYamlParsesTargetAndRejectsUnsupportedAnalyzer() throws IOException {
        final Path root = temporaryDirectory.resolve("direct-yaml");
        final Path target = temporaryDirectory.resolve("direct-yaml-target");
        Files.createDirectories(root);
        Files.writeString(root.resolve("guide.txt"), "Alpha", StandardCharsets.UTF_8);
        final Path config = temporaryDirectory.resolve("direct-yaml.yaml");
        Files.writeString(
                config,
                """
                target:
                  kind: "local-directory"
                localDirectory:
                  path: "%s"
                  indexId: "site-index"
                  replaceExisting: false
                  analyzer:
                    tokenizer: "PLAIN_TEXT"
                    filters: "LOWERCASE"
                source:
                  root: "%s"
                  defaultBaseUrl: "https://example.org/"
                ingest:
                  dryRun: true
                """.formatted(
                        target.toString().replace("\\", "\\\\"),
                        root.toString().replace("\\", "\\\\")),
                StandardCharsets.UTF_8);
        final ByteArrayOutputStream output = new ByteArrayOutputStream();

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--config", config.toString()
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(output, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(0, status);
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("analyzer=plain-text-lowercase"));

        final Path invalid = temporaryDirectory.resolve("direct-invalid-yaml.yaml");
        Files.writeString(
                invalid,
                """
                target:
                  kind: "local-directory"
                localDirectory:
                  path: "%s"
                  analyzer: "plain-text-stoplist"
                source:
                  root: "%s"
                  defaultBaseUrl: "https://example.org/"
                ingest:
                  dryRun: true
                """.formatted(
                        target.toString().replace("\\", "\\\\"),
                        root.toString().replace("\\", "\\\\")),
                StandardCharsets.UTF_8);

        final int invalidStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--config", invalid.toString()
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(2, invalidStatus);
    }

    @Test
    void directModeRejectsUnsafeTargetOverlap() throws IOException {
        final Path root = temporaryDirectory.resolve("direct-unsafe");
        Files.createDirectories(root);
        Files.writeString(root.resolve("guide.txt"), "Alpha", StandardCharsets.UTF_8);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--target", "local-directory",
                        "--target-directory", root.toString(),
                        "--source-root", root.toString(),
                        "--default-base-url", "https://docs.example.test/"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(2, status);
    }

    @Test
    void directModeRejectsExactFileMapInsideTargetWhenReplacing() throws IOException {
        final Path target = temporaryDirectory.resolve("direct-file-map-target");
        final Path source = target.resolve("source.txt");
        Files.createDirectories(target);
        Files.writeString(source, "Alpha", StandardCharsets.UTF_8);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--target", "local-directory",
                        "--target-directory", target.toString(),
                        "--file-map", source + "=https://docs.example.test/source.txt",
                        "--replace-existing"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(2, status);
        assertTrue(Files.exists(source));
    }

    @Test
    void directModeRejectsExactFileMapEqualToTarget() throws IOException {
        final Path source = temporaryDirectory.resolve("direct-file-map-equal.txt");
        Files.writeString(source, "Alpha", StandardCharsets.UTF_8);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--target", "local-directory",
                        "--target-directory", source.toString(),
                        "--file-map", source + "=https://docs.example.test/source.txt",
                        "--replace-existing"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(2, status);
        assertTrue(Files.exists(source));
    }

    @Test
    void directModeAcceptsSafeExactFileMapOutsideTarget() throws IOException {
        final Path source = temporaryDirectory.resolve("direct-safe-file-map.txt");
        final Path target = temporaryDirectory.resolve("direct-safe-file-map-target");
        Files.writeString(source, "Alpha", StandardCharsets.UTF_8);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--target", "local-directory",
                        "--target-directory", target.toString(),
                        "--file-map", source + "=https://docs.example.test/source.txt",
                        "--analyzer", "plain-text-lowercase"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(0, status);
        assertTrue(Files.exists(target));
    }

    @Test
    void yamlAliasTraversalIsRejectedBeforeUpload() throws IOException {
        final Path root = temporaryDirectory.resolve("unsafe-alias");
        Files.createDirectories(root);
        Files.writeString(root.resolve("a.pdf"), "%PDF-a", StandardCharsets.UTF_8);
        final Path config = temporaryDirectory.resolve("unsafe-alias.yaml");
        Files.writeString(
                config,
                """
                server:
                  baseUrl: "https://egothor.example.test"
                index:
                  id: "idx"
                source:
                  root: "%s"
                  defaultBaseUrl: "https://example.org/"
                urlAliases:
                  - localPath: "../escape"
                    baseUrl: "https://escape.example.org/"
                ingest:
                  dryRun: true
                """.formatted(root.toString().replace("\\", "\\\\")),
                StandardCharsets.UTF_8);
        final FakeClient client = new FakeClient();

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--config", config.toString()
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                client);

        assertEquals(2, status);
        assertEquals(0, client.calls);
    }

    @Test
    void skippedSummaryReportsTrueCountWhileDiagnosticsRemainBounded() throws IOException {
        final Path root = temporaryDirectory.resolve("skipped-count");
        Files.createDirectories(root);
        for (int index = 0; index < 7; index++) {
            Files.writeString(root.resolve("skip-" + index + ".txt"), "skip", StandardCharsets.UTF_8);
        }
        final ByteArrayOutputStream output = new ByteArrayOutputStream();

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--include", "*.pdf",
                        "--max-diagnostics", "3",
                        "--show-skipped",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(output, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        final String text = output.toString(StandardCharsets.UTF_8);
        assertEquals(0, status);
        assertTrue(text.contains("discovered=7"), text);
        assertTrue(text.contains("documents=0"), text);
        assertTrue(text.contains("skipped=7"), text);
        assertEquals(3, occurrences(text, "skipped["));
    }

    @Test
    void yamlNumericLimitsUsePositiveValidation() throws IOException {
        final Path root = temporaryDirectory.resolve("yaml-numbers");
        Files.createDirectories(root);
        Files.writeString(root.resolve("a.pdf"), "%PDF-a", StandardCharsets.UTF_8);
        final String[][] invalidCases = {
                {"maxFileBytes-zero", "ingest:\n  dryRun: true\n  maxFileBytes: 0\n", "ingest.maxFileBytes"},
                {"maxFiles-negative", "ingest:\n  dryRun: true\n  maxFiles: -1\n", "ingest.maxFiles"},
                {"maxTotalBytes-malformed", "ingest:\n  dryRun: true\n  maxTotalBytes: abc\n", "ingest.maxTotalBytes"},
                {"maxDepth-overflow", "ingest:\n  dryRun: true\n  maxDepth: 999999999999999999999\n", "ingest.maxDepth"},
                {"maxFailures-zero", "ingest:\n  dryRun: true\nreport:\n  maxFailures: 0\n", "report.maxFailures"}
        };

        for (final String[] invalidCase : invalidCases) {
            final Path config = temporaryDirectory.resolve(invalidCase[0] + ".yaml");
            Files.writeString(config, yamlConfig(root, invalidCase[1]), StandardCharsets.UTF_8);
            final CliRunResult result = runIndexWithConfig(config);

            assertEquals(2, result.status(), invalidCase[0]);
            assertEquals(0, result.clientCalls(), invalidCase[0]);
            assertTrue(result.errorText().contains(invalidCase[2]), result.errorText());
        }

        final Path valid = temporaryDirectory.resolve("valid-numbers.yaml");
        Files.writeString(
                valid,
                yamlConfig(
                        root,
                        """
                        ingest:
                          dryRun: true
                          maxFileBytes: 100
                          maxFiles: 10
                          maxTotalBytes: 1000
                          maxDepth: 4
                        report:
                          maxFailures: 5
                        """),
                StandardCharsets.UTF_8);
        final int validStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--config", valid.toString()
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(0, validStatus);
    }

    @Test
    void publicBaseUrlsRejectQueryAndFragmentComponents() throws IOException {
        final Path root = temporaryDirectory.resolve("base-url-validation");
        Files.createDirectories(root);
        Files.writeString(root.resolve("a.pdf"), "%PDF-a", StandardCharsets.UTF_8);

        assertEquals(2, dryRunStatus(
                "--source-root", root.toString(),
                "--default-base-url", "https://docs.example.test/base?x=1"));
        assertEquals(2, dryRunStatus(
                "--map", root + "=https://docs.example.test/base#fragment"));
        assertEquals(2, dryRunStatus(
                "--source-root", root.toString(),
                "--default-base-url", "https://docs.example.test/base/",
                "--url-alias", "docs=https://alias.example.test/base?x=1"));
        assertEquals(0, dryRunStatus(
                "--source-root", root.toString(),
                "--default-base-url", "https://docs.example.test/base/"));
    }

    @Test
    void urlSha256KeyPolicyDerivesHashedDocumentKeyFromLogicalUrl() throws IOException {
        final Path root = temporaryDirectory.resolve("hashed-key");
        final Path state = temporaryDirectory.resolve("hashed-key.state");
        Files.createDirectories(root);
        Files.writeString(root.resolve("Guide.pdf"), "%PDF-guide", StandardCharsets.UTF_8);
        final String sourceUrl = "https://docs.example.test/Guide.pdf";
        final String documentKey = "url-sha256:" + sha256Hex(sourceUrl);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--source-root", root.toString(),
                        "--default-base-url", "https://docs.example.test/",
                        "--key-policy", "url-sha256-or-canonical-url",
                        "--state", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient(ResponsePlan.accepted(documentKey)));

        final String stateText = Files.readString(state, StandardCharsets.UTF_8);
        assertEquals(0, status);
        assertTrue(stateText.contains(documentKey), stateText);
        assertTrue(stateText.contains(sourceUrl), stateText);
        assertTrue(stateText.contains("URL_SHA256_UTF8_V1"), stateText);
    }

    @Test
    void failOnUnsupportedContentTypeStopsBeforeUpload() throws IOException {
        final Path root = temporaryDirectory.resolve("unsupported");
        Files.createDirectories(root);
        Files.writeString(root.resolve("payload.unknown-egothor-test"), "bytes", StandardCharsets.UTF_8);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--source-root", root.toString(),
                        "--default-base-url", "https://docs.example.test/",
                        "--fail-on-unsupported-content-type",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(2, status);
    }

    @Test
    void malformedGlobFailsBeforeTraversal() throws IOException {
        final Path root = temporaryDirectory.resolve("docs");
        Files.createDirectories(root);

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--include", "["
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(2, status);
    }

    @Test
    void readmeDocumentsResumeAndRawSourceBoundariesWithoutQualificationClaims() throws IOException {
        final Path readme = Path.of("README.md");
        final String text = Files.readString(readme, StandardCharsets.UTF_8);

        assertTrue(text.contains("document-sources:stream"));
        assertTrue(text.contains("application/vnd.egothor.document-source-stream.v1"));
        assertTrue(text.contains("Resume"));
        assertTrue(text.contains("does not contain credentials"));
        assertTrue(text.contains("raw file"));
        assertTrue(text.contains("raw file bytes"));
        assertTrue(text.contains("browser frontend does not index arbitrary local directories"));
        assertFalse(text.contains("FIPS validation claim"));
        assertFalse(text.contains("release ready"));
    }

    @Test
    void helpAndJsonDryRunAreAvailable() throws IOException {
        final Path root = temporaryDirectory.resolve("json");
        Files.createDirectories(root);
        Files.writeString(root.resolve("a.odt"), "a", StandardCharsets.UTF_8);
        final ByteArrayOutputStream helpOutput = new ByteArrayOutputStream();
        final ByteArrayOutputStream jsonOutput = new ByteArrayOutputStream();

        final int helpStatus = LocalIndexerCli.run(
                new String[] {"--help"},
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(helpOutput, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());
        final int jsonStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--dry-run",
                        "--report", "json"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(jsonOutput, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(0, helpStatus);
        assertEquals(0, jsonStatus);
        assertTrue(helpOutput.toString(StandardCharsets.UTF_8).contains("egothor-local-indexer index"));
        assertTrue(jsonOutput.toString(StandardCharsets.UTF_8).contains("\"dryRun\":true"));
    }

    @Test
    void symlinksAreSkippedByDefaultAndFollowedExplicitlyWithCycleDetection() throws IOException {
        final Path root = temporaryDirectory.resolve("links");
        final Path nested = root.resolve("nested");
        final Path target = root.resolve("target.pdf");
        final Path link = root.resolve("linked.pdf");
        final Path cycle = nested.resolve("cycle");
        Files.createDirectories(nested);
        Files.writeString(target, "%PDF-target", StandardCharsets.UTF_8);
        try {
            Files.createSymbolicLink(link, target.getFileName());
            Files.createSymbolicLink(cycle, root);
        } catch (final UnsupportedOperationException | IOException exception) {
            assumeTrue(false, "Symbolic links are not available in this test environment.");
        }

        final ByteArrayOutputStream defaultOutput = new ByteArrayOutputStream();
        final int defaultStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(defaultOutput, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        final ByteArrayOutputStream followedOutput = new ByteArrayOutputStream();
        final int followedStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--follow-symlinks",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(followedOutput, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(0, defaultStatus);
        assertEquals(0, followedStatus);
        assertTrue(defaultOutput.toString(StandardCharsets.UTF_8).contains("documents=1"));
        assertTrue(followedOutput.toString(StandardCharsets.UTF_8).contains("documents=2"));
    }

    @Test
    void resumeSkipsAcceptedDocumentsAndRejectsChangedAcceptedInput() throws IOException {
        final Path root = temporaryDirectory.resolve("resume");
        final Path state = temporaryDirectory.resolve("resume.state");
        Files.createDirectories(root);
        Files.writeString(root.resolve("a.docx"), "a", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("b.docx"), "b", StandardCharsets.UTF_8);
        final FakeClient firstClient = new FakeClient(
                ResponsePlan.accepted("https://docs.example.test/a.docx"),
                ResponsePlan.ioFailure());

        final int first = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--state", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("secret-token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                firstClient);

        assertEquals(1, first);
        assertEquals(2, firstClient.calls);
        final String stateText = Files.readString(state, StandardCharsets.UTF_8);
        assertTrue(stateText.contains("ACCEPTED"), stateText);
        assertFalse(stateText.contains("secret-token"), stateText);

        final FakeClient secondClient = new FakeClient(
                ResponsePlan.accepted("https://docs.example.test/b.docx"));
        final int second = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--resume", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("secret-token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                secondClient);

        assertEquals(0, second);
        assertEquals(1, secondClient.calls);

        Files.writeString(root.resolve("a.docx"), "changed", StandardCharsets.UTF_8);
        final int changed = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--resume", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("secret-token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());
        assertEquals(2, changed);
    }

    @Test
    void stateIdentityMismatchFailsBeforeUpload() throws IOException {
        final Path root = temporaryDirectory.resolve("identity");
        final Path state = temporaryDirectory.resolve("identity.state");
        Files.createDirectories(root);
        Files.writeString(root.resolve("a.pdf"), "%PDF-a", StandardCharsets.UTF_8);

        final int first = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor-a.example.test/",
                        "--index", "idx-a",
                        "--map", root + "=https://docs.example.test/",
                        "--state", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient(ResponsePlan.accepted("https://docs.example.test/a.pdf")));

        assertEquals(0, first);
        assertEquals(2, resumeWithChangedIdentity(root, state, "https://egothor-b.example.test/", "idx-a",
                "https://docs.example.test/"));
        assertEquals(2, resumeWithChangedIdentity(root, state, "https://egothor-a.example.test/", "idx-b",
                "https://docs.example.test/"));
        assertEquals(2, resumeWithChangedIdentity(root, state, "https://egothor-a.example.test/", "idx-a",
                "https://other.example.test/"));
    }

    @Test
    void oldV1ResumeStateIsRejectedBeforeTraversalOrUpload() throws IOException {
        final Path missingRoot = temporaryDirectory.resolve("missing-root");
        final Path state = temporaryDirectory.resolve("old-v1.state");
        Files.writeString(
                state,
                "EGOTHOR_LOCAL_INDEXER_STATE_V1\n"
                        + "doc\thttps://docs.example.test/a.pdf\thttps://docs.example.test/a.pdf\ta.pdf\t1\t1\tACCEPTED\n",
                StandardCharsets.UTF_8);
        final FakeClient client = new FakeClient(ResponsePlan.accepted("https://docs.example.test/a.pdf"));
        final ByteArrayOutputStream error = new ByteArrayOutputStream();

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", missingRoot + "=https://docs.example.test/",
                        "--resume", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(error, true, StandardCharsets.UTF_8),
                client);

        final String errorText = error.toString(StandardCharsets.UTF_8);
        assertEquals(2, status);
        assertEquals(0, client.calls);
        assertTrue(errorText.contains("Resume state version is unsupported"), errorText);
        assertFalse(errorText.contains("missing-root"), errorText);
    }

    @Test
    void requestLevelFailureDoesNotRecordRejectedAndResumeResendsDocument() throws IOException {
        final Path root = temporaryDirectory.resolve("request-failure");
        final Path state = temporaryDirectory.resolve("request-failure.state");
        Files.createDirectories(root);
        Files.writeString(root.resolve("a.pdf"), "%PDF-a", StandardCharsets.UTF_8);

        final FakeClient failingClient = new FakeClient(ResponsePlan.httpFailure(401));
        final int first = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--state", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                failingClient);

        assertEquals(1, first);
        assertEquals(1, failingClient.calls);
        if (Files.exists(state)) {
            assertFalse(Files.readString(state, StandardCharsets.UTF_8).contains("REJECTED"));
        }

        final FakeClient resumeClient = new FakeClient(ResponsePlan.accepted("https://docs.example.test/a.pdf"));
        final int resumed = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--resume", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                resumeClient);

        assertEquals(0, resumed);
        assertEquals(1, resumeClient.calls);
    }

    @Test
    void perDocumentRejectionIsRecordedAndSkippedByDefault() throws IOException {
        final Path root = temporaryDirectory.resolve("rejected");
        final Path state = temporaryDirectory.resolve("rejected.state");
        Files.createDirectories(root);
        Files.writeString(root.resolve("bad.bin"), "bad", StandardCharsets.UTF_8);
        final ByteArrayOutputStream errors = new ByteArrayOutputStream();

        final int first = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--state", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(errors, true, StandardCharsets.UTF_8),
                new FakeClient(ResponsePlan.rejected("https://docs.example.test/bad.bin", "UNSUPPORTED_CONTENT_TYPE")));

        assertEquals(0, first);
        assertTrue(errors.toString(StandardCharsets.UTF_8).contains("reason=UNSUPPORTED_CONTENT_TYPE"));
        assertTrue(Files.readString(state, StandardCharsets.UTF_8).contains("REJECTED"));
        final FakeClient resumeClient = new FakeClient(ResponsePlan.accepted("https://docs.example.test/bad.bin"));
        final int resumed = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--resume", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                resumeClient);
        assertEquals(0, resumed);
        assertEquals(0, resumeClient.calls);
    }

    @Test
    void perDocumentRejectionOnlyPrintsBoundedDiagnosticTokens() throws IOException {
        final String baseUrl = "https://docs.example.test/";
        final String longestReason = "A".repeat(96);
        for (final String file : List.of("a.pdf", "b.pdf", "c.pdf", "d.pdf")) {
            Files.writeString(temporaryDirectory.resolve(file), "bad", StandardCharsets.UTF_8);
        }
        final ByteArrayOutputStream errors = new ByteArrayOutputStream();
        final int result = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", temporaryDirectory + "=" + baseUrl,
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(errors, true, StandardCharsets.UTF_8),
                new FakeClient(
                        ResponsePlan.rejected(baseUrl + "a.pdf", longestReason),
                        ResponsePlan.rejected(baseUrl + "b.pdf", longestReason + "A"),
                        ResponsePlan.rejected(baseUrl + "c.pdf", ""),
                        ResponsePlan.rejected(baseUrl + "d.pdf", "not a diagnostic token")));

        assertEquals(0, result);
        final List<String> reasons = errors.toString(StandardCharsets.UTF_8).lines()
                .map(line -> line.substring(line.indexOf(" reason=") + " reason=".length()))
                .toList();
        assertEquals(List.of(longestReason, "REJECTED", "REJECTED", "REJECTED"), reasons);
    }

    @Test
    void fileMapIncludeExcludeDuplicatesAndLimitsAreEnforced() throws IOException {
        final Path root = temporaryDirectory.resolve("mapping");
        final Path exact = temporaryDirectory.resolve("exact.pdf");
        Files.createDirectories(root);
        Files.writeString(root.resolve("keep.pdf"), "keep", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("drop.pdf"), "drop", StandardCharsets.UTF_8);
        Files.writeString(exact, "exact", StandardCharsets.UTF_8);

        final ByteArrayOutputStream includeOutput = new ByteArrayOutputStream();
        final int includeStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--include", "*.pdf",
                        "--exclude", "drop.pdf",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(includeOutput, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());
        final String includeText = includeOutput.toString(StandardCharsets.UTF_8);
        assertEquals(0, includeStatus);
        assertTrue(includeText.contains("documents=1"), includeText);
        assertTrue(includeText.contains("keep.pdf"), includeText);
        assertFalse(includeText.contains("drop.pdf"), includeText);

        final ByteArrayOutputStream fileMapOutput = new ByteArrayOutputStream();
        final int fileMapStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--file-map", exact + "=https://docs.example.test/exact.pdf",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(fileMapOutput, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());
        assertEquals(0, fileMapStatus);
        assertTrue(fileMapOutput.toString(StandardCharsets.UTF_8).contains("https://docs.example.test/exact.pdf"));

        final int duplicateStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--file-map", exact + "=https://docs.example.test/same.pdf",
                        "--file-map", root.resolve("keep.pdf") + "=https://docs.example.test/same.pdf",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());
        assertEquals(2, duplicateStatus);

        final int limitStatus = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--max-files", "1",
                        "--dry-run"
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());
        assertEquals(2, limitStatus);
    }

    @Test
    void stdinTokenTakesPrecedenceAndCredentialsAreRedactedFromState() throws IOException {
        final Path root = temporaryDirectory.resolve("credentials");
        final Path state = temporaryDirectory.resolve("credentials.state");
        final Path bearerFile = temporaryDirectory.resolve("token.txt");
        Files.createDirectories(root);
        Files.writeString(root.resolve("a.pdf"), "%PDF-a", StandardCharsets.UTF_8);
        Files.writeString(bearerFile, "file-token\n", StandardCharsets.UTF_8);
        final FakeClient client = new FakeClient(ResponsePlan.accepted("https://docs.example.test/a.pdf"));

        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--map", root + "=https://docs.example.test/",
                        "--state", state.toString(),
                        "--bearer-file", bearerFile.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("stdin-token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                client);

        assertEquals(0, status);
        assertEquals("Bearer stdin-token", client.authorizations.get(0));
        final String stateText = Files.readString(state, StandardCharsets.UTF_8);
        assertFalse(stateText.contains("stdin-token"), stateText);
        assertFalse(stateText.contains("file-token"), stateText);
        assertFalse(stateText.contains("%PDF-a"), stateText);
    }

    @Test
    void followedSymlinkUsesTargetAttributesForAcceptedInputChecks() throws IOException {
        final Path target = temporaryDirectory.resolve("target.pdf");
        final Path link = temporaryDirectory.resolve("linked.pdf");
        final Path state = temporaryDirectory.resolve("link.state");
        Files.writeString(target, "same", StandardCharsets.UTF_8);
        try {
            Files.createSymbolicLink(link, target.getFileName());
        } catch (final UnsupportedOperationException | IOException exception) {
            assumeTrue(false, "Symbolic links are not available in this test environment.");
        }
        final FileTime firstTime = FileTime.fromMillis(1_700_000_000_000L);
        Files.setLastModifiedTime(target, firstTime);

        final int first = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--file-map", link + "=https://docs.example.test/linked.pdf",
                        "--follow-symlinks",
                        "--state", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient(ResponsePlan.accepted("https://docs.example.test/linked.pdf")));

        assertEquals(0, first);
        Files.writeString(target, "same", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(target, FileTime.fromMillis(firstTime.toMillis() + 10_000L));

        final int changed = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", "https://egothor.example.test",
                        "--index", "idx",
                        "--file-map", link + "=https://docs.example.test/linked.pdf",
                        "--follow-symlinks",
                        "--resume", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());

        assertEquals(2, changed);
    }

    private static int resumeWithChangedIdentity(
            final Path root,
            final Path state,
            final String server,
            final String indexId,
            final String publicBaseUrl) {
        final FakeClient client = new FakeClient(ResponsePlan.accepted(publicBaseUrl + "a.pdf"));
        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--server", server,
                        "--index", indexId,
                        "--map", root + "=" + publicBaseUrl,
                        "--resume", state.toString(),
                        "--stdin-token"
                },
                new ByteArrayInputStream("token\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                client);
        assertEquals(0, client.calls);
        return status;
    }

    private static String yamlConfig(final Path root, final String tail) {
        return """
                server:
                  baseUrl: "https://egothor.example.test"
                index:
                  id: "idx"
                source:
                  root: "%s"
                  defaultBaseUrl: "https://docs.example.test/"
                %s
                """.formatted(root.toString().replace("\\", "\\\\"), tail);
    }

    private static int dryRunStatus(final String... options) {
        final ArrayList<String> args = new ArrayList<>();
        args.add("index");
        args.add("--server");
        args.add("https://egothor.example.test");
        args.add("--index");
        args.add("idx");
        args.addAll(Arrays.asList(options));
        args.add("--dry-run");
        return LocalIndexerCli.run(
                args.toArray(String[]::new),
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new FakeClient());
    }

    private static int occurrences(final String text, final String needle) {
        int count = 0;
        int index = text.indexOf(needle);
        while (index >= 0) {
            count++;
            index = text.indexOf(needle, index + needle.length());
        }
        return count;
    }

    private static ResidentPersistentOpenOptions directOpenOptions() {
        final AnalyzerProfileDescriptor analyzer = directAnalyzer();
        final SchemaSnapshot schema = directSchema(analyzer);
        return ResidentPersistentOpenOptions.defaults(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        BODY_FIELD_NAME,
                        BODY_FIELD_ID,
                        analyzer.analyzerId(),
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        TestLowercaseVariantProducer.INSTANCE))),
                HASH,
                INGEST_PROFILE,
                BARREL_CONFIG,
                schema,
                ResidentPersistentCompatibilityMetadata.derive(
                        schema,
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "egothor-local-indexer-direct-v1",
                        INGEST_PROFILE,
                        BARREL_CONFIG));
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

    private static AnalyzerProfileDescriptor directAnalyzer() {
        return new AnalyzerProfileDescriptor(
                "egothor-local-indexer-direct-plain-text-lowercase-v1-plain-text-lowercase",
                FormatTokenizerDescriptor.plainText("1", java.util.Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                        "64",
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                        "delimiter",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                        "delimiter",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                        "delimiter")),
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static String lowercaseLikeAnalyzerRuntime(final String token) {
        final StringBuilder builder = new StringBuilder(token.length());
        int index = 0;
        while (index < token.length()) {
            final int codePoint = token.codePointAt(index);
            builder.appendCodePoint(Character.toLowerCase(codePoint));
            index += Character.charCount(codePoint);
        }
        return builder.toString();
    }

    private enum TestLowercaseVariantProducer implements LexicalVariantProducer {
        INSTANCE;

        @Override
        public void produceVariants(
                final IngestWorkspace workspace,
                final byte[] sourceBytes,
                final int offset,
                final int length,
                final int maxEvidenceWeight,
                final LexicalVariantSink sink) {
            if (offset < 0 || length <= 0 || offset > sourceBytes.length - length) {
                throw new IndexOutOfBoundsException("Token slice is outside the source byte array or empty.");
            }
            final String original = new String(sourceBytes, offset, length, StandardCharsets.UTF_8);
            final byte[] lower = lowercaseLikeAnalyzerRuntime(original).getBytes(StandardCharsets.UTF_8);
            sink.acceptVariant(
                    lower,
                    0,
                    lower.length,
                    LexicalVariantKind.PRIMARY.ordinal(),
                    maxEvidenceWeight,
                    WeightSemantics.EXACT.ordinal());
        }
    }

    private static final class FakeClient extends HttpClient {

        private final List<ResponsePlan> plans;
        private final ArrayList<String> authorizations = new ArrayList<>();
        private int calls;

        FakeClient(final ResponsePlan... plans) {
            this.plans = List.of(plans);
        }

        @Override
        public <T> HttpResponse<T> send(
                final HttpRequest request,
                final HttpResponse.BodyHandler<T> responseBodyHandler) throws IOException {
            this.calls++;
            this.authorizations.add(request.headers().firstValue("Authorization").orElse(""));
            final ResponsePlan plan;
            if (this.calls <= plans.size()) {
                plan = plans.get(this.calls - 1);
            } else {
                plan = ResponsePlan.accepted("https://docs.example.test/unused-" + this.calls + ".pdf");
            }
            if (plan.failure) {
                throw new IOException("simulated stream failure");
            }
            @SuppressWarnings("unchecked")
            final HttpResponse<T> response = (HttpResponse<T>) new SimpleResponse(
                    request,
                    plan.statusCode,
                    plan.body);
            return response;
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                final HttpRequest request,
                final HttpResponse.BodyHandler<T> responseBodyHandler) {
            throw new UnsupportedOperationException("Not used by tests.");
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                final HttpRequest request,
                final HttpResponse.BodyHandler<T> responseBodyHandler,
                final HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
            throw new UnsupportedOperationException("Not used by tests.");
        }

        @Override
        public Optional<CookieHandler> cookieHandler() {
            return Optional.empty();
        }

        @Override
        public Optional<Duration> connectTimeout() {
            return Optional.empty();
        }

        @Override
        public Redirect followRedirects() {
            return Redirect.NEVER;
        }

        @Override
        public Optional<ProxySelector> proxy() {
            return Optional.empty();
        }

        @Override
        public SSLContext sslContext() {
            try {
                return SSLContext.getInstance("TLS");
            } catch (final java.security.NoSuchAlgorithmException exception) {
                throw new IllegalStateException("TLS context unavailable.", exception);
            }
        }

        @Override
        public SSLParameters sslParameters() {
            return new SSLParameters();
        }

        @Override
        public Optional<Authenticator> authenticator() {
            return Optional.empty();
        }

        @Override
        public HttpClient.Version version() {
            return HttpClient.Version.HTTP_1_1;
        }

        @Override
        public Optional<Executor> executor() {
            return Optional.empty();
        }
    }

    private record ResponsePlan(int statusCode, String body, boolean failure) {

        static ResponsePlan accepted(final String documentKey) {
            final String clientRecordId = "doc-" + sha256Hex(documentKey);
            return new ResponsePlan(
                    202,
                    "{\"acceptedCount\":1,\"rejectedCount\":0,\"resultRecords\":["
                            + "{\"clientRecordId\":\"" + clientRecordId + "\",\"status\":\"ACCEPTED\"}]}",
                    false);
        }

        static ResponsePlan rejected(final String documentKey, final String reason) {
            final String clientRecordId = "doc-" + sha256Hex(documentKey);
            return new ResponsePlan(
                    207,
                    "{\"acceptedCount\":0,\"rejectedCount\":1,\"closedReasonCode\":\"END_OF_STREAM\",\"resultRecords\":["
                            + "{\"clientRecordId\":\"" + clientRecordId + "\",\"status\":\"REJECTED\","
                            + "\"reason\":\"" + reason + "\",\"sourceStatus\":\"RECEIVED\","
                            + "\"extractionStatus\":\"NOT_ATTEMPTED\"}]}",
                    false);
        }

        static ResponsePlan httpFailure(final int statusCode) {
            return new ResponsePlan(statusCode, "{\"error\":\"redacted\"}", false);
        }

        static ResponsePlan ioFailure() {
            return new ResponsePlan(0, "", true);
        }
    }

    private record SimpleResponse(HttpRequest request, int statusCode, String body) implements HttpResponse<String> {

        @Override
        public int statusCode() {
            return statusCode;
        }

        @Override
        public Optional<HttpResponse<String>> previousResponse() {
            return Optional.empty();
        }

        @Override
        public HttpHeaders headers() {
            return HttpHeaders.of(java.util.Map.of(), (name, value) -> true);
        }

        @Override
        public URI uri() {
            return request.uri();
        }

        @Override
        public HttpClient.Version version() {
            return HttpClient.Version.HTTP_1_1;
        }

        @Override
        public Optional<SSLSession> sslSession() {
            return Optional.empty();
        }
    }

    private static String sha256Hex(final String value) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            final StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (final byte current : bytes) {
                final int unsigned = current & 0xff;
                builder
                        .append(Character.forDigit((unsigned >>> 4) & 0xf, 16))
                        .append(Character.forDigit(unsigned & 0xf, 16));
            }
            return builder.toString();
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    private static CliRunResult runIndexWithConfig(final Path config) {
        final ByteArrayOutputStream error = new ByteArrayOutputStream();
        final FakeClient client = new FakeClient();
        final int status = LocalIndexerCli.run(
                new String[] {
                        "index",
                        "--config", config.toString()
                },
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(error, true, StandardCharsets.UTF_8),
                client);
        return new CliRunResult(status, client.calls, error.toString(StandardCharsets.UTF_8));
    }

    private record CliRunResult(int status, int clientCalls, String errorText) {
    }
}

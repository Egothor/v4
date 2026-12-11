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

package org.egothor.server.internal.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.cli.ServerCommandLineOptions;
import org.egothor.server.internal.cli.ServerCommandLineParser;
import org.junit.jupiter.api.Test;

/**
 * Static validation for Theta Appendix A deployment packaging examples.
 */
final class DeploymentPackagingExamplesTest {

    private static final Path REPOSITORY_ROOT = repositoryRoot();
    private static final Path CONTAINER_DIRECTORY = REPOSITORY_ROOT.resolve("packaging").resolve("container");
    private static final Path DEPLOYMENTS_DIRECTORY = REPOSITORY_ROOT.resolve("packaging").resolve("deployments");
    private static final Path SERVER_PROPERTIES = CONTAINER_DIRECTORY.resolve("server.properties.example");
    private static final Path DOCUMENT_SERVER_BACKEND_PROPERTIES =
            DEPLOYMENTS_DIRECTORY.resolve("server-document-server.properties.example");
    private static final Path DOCUMENT_SERVER_TOKEN_SCRIPT =
            DEPLOYMENTS_DIRECTORY.resolve("document-server-token.mjs");
    private static final Path DOCUMENT_SERVER_DOCS_INDEX_SCRIPT =
            DEPLOYMENTS_DIRECTORY.resolve("document-server-docs-index.mjs");
    private static final Path DOCUMENT_SERVER_SEARCH_VERIFY_SCRIPT =
            DEPLOYMENTS_DIRECTORY.resolve("document-server-search-verify.mjs");
    private static final Path DOCUMENT_SERVER_DEMO_RESET_SCRIPT =
            DEPLOYMENTS_DIRECTORY.resolve("document-server-demo-reset.mjs");
    private static final Path DOCUMENT_SERVER_DEMO_SMOKE_SCRIPT =
            DEPLOYMENTS_DIRECTORY.resolve("document-server-demo-smoke.mjs");
    private static final Path CONTAINERFILE = CONTAINER_DIRECTORY.resolve("Containerfile");
    private static final Path NGINX_EXAMPLE = CONTAINER_DIRECTORY.resolve("reverse-proxy-nginx.example.conf");
    private static final Path COMPOSE_EXAMPLE = CONTAINER_DIRECTORY.resolve("compose.example.yaml");
    private static final List<Path> PACKAGING_TEXT_FILES = List.of(
            REPOSITORY_ROOT.resolve(".dockerignore"),
            REPOSITORY_ROOT.resolve("docs/search-server/deployment-architecture.md"),
            REPOSITORY_ROOT.resolve("docs/search-server/deployment.md"),
            CONTAINER_DIRECTORY.resolve("README.md"),
            DEPLOYMENTS_DIRECTORY.resolve("README.md"),
            SERVER_PROPERTIES,
            DOCUMENT_SERVER_BACKEND_PROPERTIES,
            DEPLOYMENTS_DIRECTORY.resolve("document-server.properties.example"),
            DOCUMENT_SERVER_TOKEN_SCRIPT,
            DOCUMENT_SERVER_DOCS_INDEX_SCRIPT,
            DOCUMENT_SERVER_SEARCH_VERIFY_SCRIPT,
            DOCUMENT_SERVER_DEMO_RESET_SCRIPT,
            DOCUMENT_SERVER_DEMO_SMOKE_SCRIPT,
            CONTAINERFILE,
            NGINX_EXAMPLE,
            COMPOSE_EXAMPLE);
    private static final String WILDCARD_BIND = "0" + ".0.0.0";

    @Test
    void containerPropertiesLoadWithProductionPosture() {
        final ServerCommandLineOptions options = new ServerCommandLineParser().parse(new String[] {
                "--config",
                SERVER_PROPERTIES.toString()
        });
        final EgothorServerConfiguration configuration = new ServerConfigurationLoader().load(options);

        assertEquals(Path.of("/var/lib/egothor"), configuration.serverRoot());
        assertEquals(EgothorServerRuntimeMode.PRODUCTION, configuration.runtimeMode());
        assertEquals(EgothorAccessControlMode.REQUIRED, configuration.accessControlMode());
        assertEquals(WILDCARD_BIND, configuration.bindHost());
        assertEquals("wildcard", configuration.bindHostKind());
        assertEquals(8080, configuration.port());
        assertTrue(configuration.trustedProxy().enabled());
        assertEquals(2, configuration.trustedProxy().trustedSourceBoundaries().size());
        assertTrue(configuration.trustedProxy().trustedSourceBoundaries().contains("loopback"));
        assertTrue(configuration.trustedProxy().trustedSourceBoundaries().contains("10.89.24.0/24"));
        assertTrue(configuration.operationalLogs().enabled());
        assertEquals(Path.of("/var/log/egothor/egothor-runtime-%g.log"),
                configuration.operationalLogs().filePattern());
        assertEquals(32, configuration.indexQuotas().maxAutoStartedIndexes());
    }

    @Test
    void documentServerDeploymentBackendPropertiesUseEndpointOnlyConfiguration() {
        final ServerCommandLineOptions options = new ServerCommandLineParser().parse(new String[] {
                "--config",
                DOCUMENT_SERVER_BACKEND_PROPERTIES.toString()
        });
        final EgothorServerConfiguration configuration = new ServerConfigurationLoader().load(options);

        assertTrue(configuration.documentServerVerificationExport().enabled());
        assertEquals(Path.of("/var/lib/egothor-document-server-verification/public-verification.json"),
                configuration.documentServerVerificationExport().exportPath());
        assertTrue(configuration.documentServerIndexFromSource().enabled());
        assertEquals("http://egothor-document-server:8081",
                configuration.documentServerIndexFromSource().baseUri().toString());
        assertEquals(Duration.ofMillis(2_000L), configuration.documentServerIndexFromSource().connectTimeout());
        assertEquals(Duration.ofMillis(10_000L), configuration.documentServerIndexFromSource().requestTimeout());
        assertEquals(131_072, configuration.documentServerIndexFromSource().maxRequestBytes());
        assertEquals(1_048_576, configuration.documentServerIndexFromSource().maxResponseBytes());
    }

    @Test
    void packagingExamplesAvoidForbiddenRuntimePosturesAndSecretMaterial() throws IOException {
        final String properties = Files.readString(SERVER_PROPERTIES, StandardCharsets.UTF_8);
        assertFalse(properties.contains("access.mode=DEVELOPMENT_INSECURE"));
        for (final Path file : PACKAGING_TEXT_FILES) {
            final String content = Files.readString(file, StandardCharsets.UTF_8);
            assertFalse(content.contains("trustedProxy.trustedSources=0.0.0.0/0"), file.toString());
            assertFalse(content.contains("trustedProxy.trustedSources=::/0"), file.toString());
            assertFalse(content.contains("BEGIN PRIVATE KEY"), file.toString());
            assertFalse(content.contains("BEGIN RSA PRIVATE KEY"), file.toString());
            assertFalse(content.contains("password="), file.toString());
            assertFalse(content.contains("secret="), file.toString());
            assertFalse(content.contains("apiKey="), file.toString());
            assertFalse(content.contains("Bearer eyJ"), file.toString());
        }
    }

    @Test
    void documentServerSearchVerifierUsesOrdinaryBackendHeldMaterializationByDefault() throws IOException {
        final String content = Files.readString(DOCUMENT_SERVER_SEARCH_VERIFY_SCRIPT, StandardCharsets.UTF_8);

        assertFalse(content.contains("documentServerFileEntryId"));
        assertFalse(content.contains("EGOTHOR_DOCUMENT_SERVER_FILE_ENTRY_ID"));
        assertFalse(content.contains("defaultFileEntryId"));
        assertFalse(content.contains("defaultFileEntryId = 'main'"));
        assertTrue(content.contains("defaultQuery = 'rendered'"));
        assertTrue(content.contains(
                "defaultExpectedPath = 'guidance-examples/docs/troubleshooting/metadata-is-not-rendered.md'"));
        assertTrue(content.contains(
                "sourceKeyLookupHashDomainSeparator = 'egothor-kappa-source-key-lookup-hash-v1'"));
        assertTrue(content.contains("sourceKeyLookupFingerprint(sourceKeyPrefix + expectedPath"));
        assertTrue(content.contains("Backend search returned NOT_REQUESTED document-server result-card state."));
        assertTrue(content.contains("card?.state !== 'MATERIALIZED'"));
        assertTrue(content.contains("Backend search did not return the expected docs-index corpus result-card fingerprint."));
        assertTrue(content.contains("looksLikeCompactBearerToken(value)"));
        assertTrue(content.contains("lower.includes('fileentry')"));
        assertTrue(content.contains("--use-caller-document-server-token"));
        assertTrue(content.contains("Advanced compatibility mode; ordinary verification omits it."));
        assertTrue(content.contains("if (callerTokenMode)"));
        assertTrue(content.contains("payload.documentServerToken = documentServerToken;"));
        assertFalse(content.contains("Required short-lived document-server token with materialization permission."));
    }

    @Test
    void documentServerDocsIndexReportsKappaSourceKeyLookupFingerprints() throws IOException {
        final String content = Files.readString(DOCUMENT_SERVER_DOCS_INDEX_SCRIPT, StandardCharsets.UTF_8);

        assertTrue(content.contains("defaultDocumentServerDomain = 'default'"));
        assertTrue(content.contains(
                "sourceKeyLookupHashDomainSeparator = 'egothor-kappa-source-key-lookup-hash-v1'"));
        assertTrue(content.contains("sourceKeyFingerprint: sourceKeyLookupFingerprint(sourceKey, defaultDocumentServerDomain)"));
    }

    @Test
    void documentServerSmokeRunsIndexingBeforeOrdinarySearchVerificationWithoutPassingToken() throws IOException {
        final String content = Files.readString(DOCUMENT_SERVER_DEMO_SMOKE_SCRIPT, StandardCharsets.UTF_8);
        final int indexCall = content.indexOf("await runDocsIndex(configuration, backendCredential, documentServerToken);");
        final int verifyCall = content.indexOf("await runSearchVerify(configuration, backendCredential);");
        final String verifyFunction = functionBody(content, "async function runSearchVerify");
        final String indexFunction = functionBody(content, "async function runDocsIndex");

        assertTrue(indexCall >= 0);
        assertTrue(verifyCall >= 0);
        assertTrue(indexCall < verifyCall);
        assertTrue(content.contains("'egothor-document-server',"));
        assertTrue(content.indexOf("'egothor-document-server',") < content.indexOf("'egothor-backend',"));
        assertFalse(verifyFunction.contains("documentServerToken"));
        assertFalse(verifyFunction.contains("EGOTHOR_DOCUMENT_SERVER_TOKEN"));
        assertTrue(indexFunction.contains("EGOTHOR_DOCUMENT_SERVER_TOKEN"));
    }

    @Test
    void documentServerDeploymentRunbookDocumentsOrdinarySearchVerification() throws IOException {
        final String content = Files.readString(DEPLOYMENTS_DIRECTORY.resolve("README.md"), StandardCharsets.UTF_8);

        assertTrue(content.contains("ordinary backend-held default-domain materialization"));
        assertTrue(content.contains("does not require `EGOTHOR_DOCUMENT_SERVER_TOKEN`"));
        assertTrue(content.contains("does not send `documentServerToken`"));
        assertTrue(content.contains("does not send `documentServerFileEntryId`"));
        assertTrue(content.contains("fails if expected cards are `NOT_REQUESTED`, `DENIED`,"));
        assertFalse(content.contains("short-lived-document-server-token-with-materialization"));
        assertFalse(content.contains("passes the document-server token only in the backend search request"));
        assertFalse(content.contains("default kds-default"));
        assertFalse(content.contains("File entry id; default main"));
    }

    @Test
    void containerfileUsesApplicationDistributionWithoutHttpClientTools() throws IOException {
        final String content = Files.readString(CONTAINERFILE, StandardCharsets.UTF_8);

        assertTrue(content.contains("ARG EGOTHOR_JDK_IMAGE=docker.io/library/eclipse-temurin:25-jdk"));
        assertTrue(content.contains("ARG EGOTHOR_JRE_IMAGE=docker.io/library/eclipse-temurin:25-jre"));
        assertTrue(content.contains("FROM ${EGOTHOR_JDK_IMAGE} AS build"));
        assertTrue(content.contains(":egothor-server:installDist"));
        assertTrue(content.contains("COPY --from=build"));
        assertTrue(content.contains("USER 10001:10001"));
        assertTrue(content.contains("ENTRYPOINT [\"/opt/egothor/bin/egothor-server\"]"));
        assertFalse(content.contains("curl"));
        assertFalse(content.contains("wget"));
        assertFalse(content.contains("ADD "));
    }

    @Test
    void nginxExampleOverwritesCanonicalTrustedProxyHeaders() throws IOException {
        final String content = Files.readString(NGINX_EXAMPLE, StandardCharsets.UTF_8);

        assertTrue(content.contains("proxy_set_header X-Egothor-Client-Cert-Verified SUCCESS;"));
        assertTrue(content.contains("proxy_set_header X-Egothor-Client-Cert-Fingerprint-Sha256 "
                + "$egothor_client_cert_sha256;"));
        assertTrue(content.contains("proxy_pass http://127.0.0.1:8080;"));
        assertFalse(content.contains("$http_x_egothor_client_cert"));
        assertFalse(content.contains("$ssl_client_fingerprint;"));
    }

    @Test
    void composeExampleUsesSameNetworkNamespaceProxy() throws IOException {
        final String content = Files.readString(COMPOSE_EXAMPLE, StandardCharsets.UTF_8);
        final String egothorSection = composeServiceSection(content, "egothor", "reverse-proxy");
        final String reverseProxySection = composeServiceSection(content, "reverse-proxy", null);

        assertTrue(content.contains("network_mode: \"service:egothor\""));
        assertTrue(egothorSection.contains("ports:"));
        assertTrue(egothorSection.contains("\"443:443\""));
        assertFalse(reverseProxySection.contains("ports:"));
        assertTrue(content.contains("read_only: true"));
        assertTrue(content.contains("/var/lib/egothor"));
        assertTrue(content.contains("/var/log/egothor"));
    }

    private static String composeServiceSection(
            final String content,
            final String serviceName,
            final String nextServiceName) {
        final String marker = "\n  " + serviceName + ":\n";
        final int start = content.indexOf(marker);
        if (start < 0) {
            throw new IllegalStateException("Missing compose service: " + serviceName);
        }
        final int sectionStart = start + 1;
        final int sectionEnd;
        if (nextServiceName == null) {
            final int volumesStart = content.indexOf("\nvolumes:", sectionStart);
            sectionEnd = volumesStart < 0 ? content.length() : volumesStart;
        } else {
            final String nextMarker = "\n  " + nextServiceName + ":\n";
            final int nextStart = content.indexOf(nextMarker, sectionStart + marker.length());
            if (nextStart < 0) {
                throw new IllegalStateException("Missing compose service: " + nextServiceName);
            }
            sectionEnd = nextStart;
        }
        return content.substring(sectionStart, sectionEnd);
    }

    private static String functionBody(final String content, final String signature) {
        final int start = content.indexOf(signature);
        if (start < 0) {
            throw new IllegalStateException("Missing function: " + signature);
        }
        final int nextFunction = content.indexOf("\nasync function ", start + signature.length());
        if (nextFunction < 0) {
            return content.substring(start);
        }
        return content.substring(start, nextFunction);
    }

    private static Path repositoryRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("settings.gradle"))
                    && Files.isDirectory(current.resolve("egothor-server"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Repository root could not be located.");
    }
}

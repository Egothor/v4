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

package org.egothor.server.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.internal.bootstrap.ServerStateBootstrapResult;
import org.egothor.server.internal.bootstrap.T19EvidenceReportService;
import org.egothor.server.internal.identity.FileIdentityRepository;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for launcher-level execution guardrails.
 */
final class EgothorServerLauncherTest {

    private static final String LOOPBACK_BIND = EgothorServerConfiguration.DEFAULT_BIND_HOST;
    private static final String WILDCARD_BIND = "0" + ".0.0.0";

    @TempDir
    private Path temporaryDirectory;

    /**
     * Verifies help exits without requiring configuration or starting lifecycle.
     */
    @Test
    void helpDoesNotStartApplication() {
        final LauncherResult result = run("--help");

        assertEquals(0, result.exitCode);
        assertTrue(result.output.contains("EGOTHOR server runtime"));
        assertTrue(result.output.contains("--bind-host <host>"));
        assertTrue(result.output.contains("--create-local-admin"));
        assertFalse(result.output.contains("EGOTHOR server is ready."));
        assertTrue(result.error.isEmpty());
    }

    /**
     * Verifies console mode is rejected in production.
     */
    @Test
    void consoleRejectedInProduction() {
        final LauncherResult result = run(
                "--server-root", "/srv/egothor",
                "--runtime-mode", "PRODUCTION",
                "--access-mode", "REQUIRED",
                "--console");

        assertEquals(2, result.exitCode);
        assertTrue(result.error.contains("--console is allowed only with runtimeMode DEVELOPMENT"));
    }

    /**
     * Verifies console and daemon are mutually exclusive launcher modes.
     */
    @Test
    void consoleAndDaemonAreMutuallyExclusive() {
        final LauncherResult result = run(
                "--server-root", "/srv/egothor",
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--console",
                "--daemon");

        assertEquals(2, result.exitCode);
        assertTrue(result.error.contains("mutually exclusive"));
    }

    /**
     * Verifies missing configuration file diagnostics do not expose the raw path.
     */
    @Test
    void missingConfigPathIsRedacted() {
        final Path missingConfig = temporaryDirectory.resolve("private").resolve("server.properties");

        final LauncherResult result = run("--config", missingConfig.toString());

        assertEquals(2, result.exitCode);
        assertTrue(result.error.contains("Configuration file does not exist or is not a regular file."));
        assertFalse(result.error.contains(missingConfig.toString()));
        assertFalse(result.error.contains("private"));
    }

    /**
     * Verifies malformed configuration file diagnostics do not expose the raw path.
     */
    @Test
    void malformedConfigPathIsRedacted() throws IOException {
        final Path config = temporaryDirectory.resolve("malformed-server.properties");
        Files.writeString(config, "server.root=\\u12\n", StandardCharsets.UTF_8);

        final LauncherResult result = run("--config", config.toString());

        assertEquals(2, result.exitCode);
        assertTrue(result.error.contains("Malformed Java properties configuration."));
        assertFalse(result.error.contains(config.toString()));
        assertFalse(result.error.contains("malformed-server.properties"));
    }

    /**
     * Verifies CLI clean-install bootstrap creates state without exposing caller-owned secret material.
     */
    @Test
    void initBootstrapsCleanStateAndRedactsCallerOwnedSecret() {
        final Path serverRoot = temporaryDirectory.resolve("clean-state");
        final String tokenSuffix = "owner-supplied-token-suffix";

        final LauncherResult result = runWithInput(
                tokenSuffix + "\n",
                "--init",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "DEVELOPMENT_INSECURE",
                "--bootstrap-token-stdin");

        assertEquals(0, result.exitCode);
        assertTrue(Files.isDirectory(serverRoot.resolve("catalog")));
        assertTrue(Files.isDirectory(serverRoot.resolve("security")));
        assertTrue(Files.isDirectory(serverRoot.resolve("indexes")));
        assertTrue(Files.isDirectory(serverRoot.resolve("audit")));
        assertTrue(Files.isDirectory(serverRoot.resolve("pipelines")));
        assertTrue(Files.exists(serverRoot.resolve("security/identity.json")));
        assertTrue(Files.exists(serverRoot.resolve("audit/bootstrap-provenance.json")));
        assertTrue(result.output.contains("EGOTHOR server state initialized."));
        assertTrue(result.output.contains("secretMaterial=redacted"));
        assertFalse(result.output.contains(tokenSuffix));
        assertFalse(result.error.contains(tokenSuffix));
    }

    /**
     * Verifies daemon mode assembles and binds the route-backed HTTP runtime.
     *
     * @throws IOException if an HTTP probe fails unexpectedly
     */
    @Test
    void daemonStartsRouteBackedHttpServerAndReleasesPort() throws IOException {
        final Path serverRoot = temporaryDirectory.resolve("daemon-http-state");
        final String tokenSuffix = "owner-supplied-token-suffix";
        final LauncherResult bootstrap = runWithInput(
                tokenSuffix + "\n",
                "--init",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--bootstrap-token-stdin");
        final String rootApiKey = outputValue(bootstrap.output, "apiKeyCredentialId") + "." + tokenSuffix;
        final int port = freeLoopbackPort();

        final LauncherResult daemon = runWithInputAndBlocker(
                "",
                application -> {
                    assertHttpStatus(port, "GET", "/v1/health/live", null, null, 200);
                    assertHttpStatus(port, "GET", "/v1/health/ready", null, null, 200);
                    assertHttpStatus(port, "GET", "/v1/health/ready?details=true", null, null, 401);
                    assertHttpStatus(port, "GET", "/v1/security/permissions", null, null, 401);
                    assertHttpStatus(port, "POST", "/v1/auth/session", rootApiKey, "", 200);
                    assertHttpStatus(port, "GET", "/v1/security/permissions", rootApiKey, null, 200);
                    application.stop();
                },
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--bind-host", LOOPBACK_BIND,
                "--port", Integer.toString(port),
                "--daemon");

        assertEquals(0, daemon.exitCode);
        assertFalse(daemon.output.contains(tokenSuffix));
        assertFalse(daemon.error.contains(tokenSuffix));
        assertPortCanBeRebound(port);
    }

    /**
     * Verifies the local browser administrator helper provisions an MFA-backed account that can use
     * the existing browser-login route.
     *
     * @throws IOException if an HTTP probe fails unexpectedly
     */
    @Test
    void createLocalAdminProvisionsExistingBrowserLoginFlow() throws IOException {
        final Path serverRoot = temporaryDirectory.resolve("local-admin-state");
        final String tokenSuffix = "owner-supplied-token-suffix";
        final String password = "correct horse battery staple";
        final LauncherResult bootstrap = runWithInput(
                tokenSuffix + "\n",
                "--init",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--bootstrap-token-stdin");

        final LauncherResult localAdmin = runWithInput(
                password + "\n",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--create-local-admin",
                "--local-admin-username", "admin",
                "--local-admin-password-stdin");
        final String totpSecret = outputValue(localAdmin.output, "totpProvisioningSecret");
        final String totpCode = totpCode(decodeBase32(totpSecret), Instant.now());
        final int port = freeLoopbackPort();

        final LauncherResult daemon = runWithInputAndBlocker(
                "",
                application -> {
                    final HttpResponse login = request(
                            port,
                            "POST",
                            "/v1/auth/local:login",
                            null,
                            "{\"username\":\"admin\",\"password\":\"" + password
                                    + "\",\"totpCode\":\"" + totpCode + "\"}");
                    assertEquals(200, login.status, login.body);
                    assertTrue(login.body.contains("\"state\":\"AUTHENTICATED\""), login.body);
                    assertFalse(login.body.contains(password), login.body);
                    assertFalse(login.body.contains(totpSecret), login.body);
                    application.stop();
                },
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--bind-host", LOOPBACK_BIND,
                "--port", Integer.toString(port),
                "--daemon");

        assertEquals(0, bootstrap.exitCode);
        assertEquals(0, localAdmin.exitCode);
        assertEquals(0, daemon.exitCode);
        assertTrue(localAdmin.output.contains("EGOTHOR local browser administrator initialized."));
        assertTrue(localAdmin.output.contains("passwordMaterial=redacted"));
        assertFalse(localAdmin.output.contains(password));
        assertFalse(localAdmin.error.contains(password));
        assertFalse(daemon.output.contains(password));
        assertFalse(daemon.error.contains(password));
        assertPortCanBeRebound(port);
    }

    @Test
    void createLocalUserCanSignInWithoutAdministratorRole() throws IOException {
        final Path serverRoot = temporaryDirectory.resolve("local-user-state");
        final String password = "ordinary user private password";
        final String subjectId = "sub-00000000-0000-0000-0000-000000000101";
        assertEquals(0, runWithInput("owner-supplied-token-suffix\n",
                "--init", "--server-root", serverRoot.toString(), "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED", "--bootstrap-token-stdin").exitCode);
        final FileIdentityRepository repository = new FileIdentityRepository(serverRoot);
        repository.createSubject(new IdentitySubjectRecord(
                subjectId, true, "Ordinary reader", "Demo browser account", "default", "PUBLIC", 0,
                List.of(), "LOW", 0, List.of(), List.of(), List.of(), null, Map.of()));
        final LauncherResult localUser = runWithInput(password + "\n",
                "--server-root", serverRoot.toString(), "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED", "--create-local-user",
                "--local-user-subject-id", subjectId, "--local-user-username", "reader",
                "--local-user-password-stdin");
        assertEquals(0, localUser.exitCode);
        assertTrue(repository.load().subject(subjectId).roleIds().isEmpty());
        final String totpSecret = outputValue(localUser.output, "totpProvisioningSecret");
        final String totpCode = totpCode(decodeBase32(totpSecret), Instant.now());
        final int port = freeLoopbackPort();
        final LauncherResult daemon = runWithInputAndBlocker("", application -> {
            final HttpResponse login = request(port, "POST", "/v1/auth/local:login", null,
                    "{\"username\":\"reader\",\"password\":\"" + password
                            + "\",\"totpCode\":\"" + totpCode + "\"}");
            assertEquals(200, login.status, login.body);
            assertFalse(login.body.contains(password));
            application.stop();
        }, "--server-root", serverRoot.toString(), "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED", "--bind-host", LOOPBACK_BIND,
                "--port", Integer.toString(port), "--daemon");
        assertEquals(0, daemon.exitCode);
    }

    /**
     * Verifies the local browser administrator helper requires prior clean bootstrap state.
     */
    @Test
    void createLocalAdminBeforeBootstrapFailsWithoutSecretDisclosure() {
        final Path serverRoot = temporaryDirectory.resolve("local-admin-before-bootstrap");
        final String password = "pre-bootstrap-password";

        final LauncherResult result = runWithInput(
                password + "\n",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--create-local-admin",
                "--local-admin-username", "admin",
                "--local-admin-password-stdin");

        assertEquals(2, result.exitCode);
        assertTrue(result.error.contains("run clean bootstrap first"));
        assertNoLocalAdminSecretMaterial(result, password);
    }

    /**
     * Verifies the local browser administrator helper does not issue another one-time TOTP secret
     * for an already initialized local username.
     */
    @Test
    void createLocalAdminRerunRejectsExistingUsernameWithoutFreshSecret() {
        final Path serverRoot = temporaryDirectory.resolve("local-admin-rerun-state");
        bootstrapState(serverRoot);
        final String firstPassword = "first local admin password";
        final String secondPassword = "second local admin password";
        final LauncherResult firstCreate = createLocalAdmin(serverRoot, "admin", firstPassword);
        final String firstTotpSecret = outputValue(firstCreate.output, "totpProvisioningSecret");

        final LauncherResult rerun = createLocalAdmin(serverRoot, "admin", secondPassword);

        assertEquals(0, firstCreate.exitCode);
        assertEquals(2, rerun.exitCode);
        assertTrue(rerun.error.contains("already initialized"));
        assertNoLocalAdminSecretMaterial(rerun, firstPassword);
        assertNoLocalAdminSecretMaterial(rerun, secondPassword);
        assertFalse(rerun.output.contains(firstTotpSecret));
        assertFalse(rerun.error.contains(firstTotpSecret));
    }

    /**
     * Verifies the local browser administrator helper requires an explicit username before it
     * mutates identity state.
     */
    @Test
    void createLocalAdminMissingUsernameFailsWithoutMutatingState() {
        final Path serverRoot = temporaryDirectory.resolve("local-admin-missing-username");
        bootstrapState(serverRoot);
        final String password = "missing username password";

        final LauncherResult missingUsername = runWithInput(
                password + "\n",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--create-local-admin",
                "--local-admin-password-stdin");
        final LauncherResult validCreate = createLocalAdmin(serverRoot, "admin", password);

        assertEquals(2, missingUsername.exitCode);
        assertTrue(missingUsername.error.contains("--local-admin-username"));
        assertNoLocalAdminSecretMaterial(missingUsername, password);
        assertEquals(0, validCreate.exitCode);
        assertTrue(validCreate.output.contains("EGOTHOR local browser administrator initialized."));
    }

    /**
     * Verifies the local browser administrator helper requires explicit password-stdin mode before
     * it mutates identity state.
     */
    @Test
    void createLocalAdminMissingPasswordStdinFailsWithoutMutatingState() {
        final Path serverRoot = temporaryDirectory.resolve("local-admin-missing-password-stdin");
        bootstrapState(serverRoot);
        final String password = "password stdin later succeeds";

        final LauncherResult missingPasswordStdin = run(
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--create-local-admin",
                "--local-admin-username", "admin");
        final LauncherResult validCreate = createLocalAdmin(serverRoot, "admin", password);

        assertEquals(2, missingPasswordStdin.exitCode);
        assertTrue(missingPasswordStdin.error.contains("--local-admin-password-stdin"));
        assertNoLocalAdminSecretMaterial(missingPasswordStdin, password);
        assertEquals(0, validCreate.exitCode);
        assertTrue(validCreate.output.contains("EGOTHOR local browser administrator initialized."));
    }

    /**
     * Verifies blank and out-of-bounds local administrator passwords fail without echoing the raw
     * password input or issuing one-time TOTP material.
     */
    @Test
    void createLocalAdminInvalidPasswordFailsWithoutSecretDisclosure() {
        final Path blankPasswordRoot = temporaryDirectory.resolve("local-admin-blank-password");
        final Path longPasswordRoot = temporaryDirectory.resolve("local-admin-long-password");
        final String longPassword = "oversized-local-admin-password-".repeat(12);
        bootstrapState(blankPasswordRoot);
        bootstrapState(longPasswordRoot);

        final LauncherResult blankPassword = runWithInput(
                "\n",
                "--server-root", blankPasswordRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--create-local-admin",
                "--local-admin-username", "admin",
                "--local-admin-password-stdin");
        final LauncherResult longPasswordResult = createLocalAdmin(longPasswordRoot, "admin", longPassword);
        final LauncherResult validAfterBlank = createLocalAdmin(blankPasswordRoot, "admin", "valid password after blank");
        final LauncherResult validAfterLong = createLocalAdmin(longPasswordRoot, "admin", "valid password after long");

        assertEquals(2, blankPassword.exitCode);
        assertTrue(blankPassword.error.contains("password is missing or invalid"));
        assertNoLocalAdminSecretMaterial(blankPassword, "totpProvisioningSecret");
        assertEquals(2, longPasswordResult.exitCode);
        assertTrue(longPasswordResult.error.contains("password is missing or invalid"));
        assertNoLocalAdminSecretMaterial(longPasswordResult, longPassword);
        assertEquals(0, validAfterBlank.exitCode);
        assertEquals(0, validAfterLong.exitCode);
    }

    /**
     * Verifies production listener posture rejects wildcard binding unless a terminating reverse
     * proxy confines exposure before the loopback listener.
     */
    @Test
    void productionRejectsWildcardHttpBindHost() {
        final LauncherResult result = run(
                "--server-root", temporaryDirectory.resolve("prod-http").toString(),
                "--runtime-mode", "PRODUCTION",
                "--access-mode", "REQUIRED",
                "--bind-host", WILDCARD_BIND,
                "--daemon");

        assertEquals(2, result.exitCode);
        assertTrue(result.error.contains("server.bindHost"));
    }

    /**
     * Verifies bootstrap refuses destructive reinitialization with a deterministic safe diagnostic.
     */
    @Test
    void initRefusesNonEmptyStateRootWithoutDisclosingRawPath() throws IOException {
        final Path serverRoot = temporaryDirectory.resolve("existing-state");
        Files.createDirectories(serverRoot);
        Files.writeString(serverRoot.resolve("marker.txt"), "existing\n", StandardCharsets.UTF_8);

        final LauncherResult result = runWithInput(
                "owner-supplied-token-suffix\n",
                "--init",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "DEVELOPMENT_INSECURE",
                "--bootstrap-token-stdin");

        assertEquals(2, result.exitCode);
        assertTrue(result.error.contains("bootstrap refused"));
        assertFalse(result.error.contains(serverRoot.toString()));
        assertFalse(result.output.contains("owner-supplied-token-suffix"));
        assertFalse(result.error.contains("owner-supplied-token-suffix"));
    }

    /**
     * Verifies generated T19 evidence remains local, bounded, and redacted.
     */
    @Test
    void t19EvidenceReportIsLocalBoundedAndRedacted() throws IOException {
        Files.createDirectories(temporaryDirectory.resolve("catalog"));
        Files.createDirectories(temporaryDirectory.resolve("indexes/idx-report"));
        Files.createDirectories(temporaryDirectory.resolve("audit"));
        Files.writeString(temporaryDirectory.resolve("catalog/catalog.json"), "{\"catalog\":true}\n",
                StandardCharsets.UTF_8);
        Files.writeString(temporaryDirectory.resolve("indexes/idx-report/index-local.json"), "{\"index\":true}\n",
                StandardCharsets.UTF_8);
        Files.writeString(temporaryDirectory.resolve("audit/segment-000.jsonl"), "{\"audit\":true}\n",
                StandardCharsets.UTF_8);
        final Path report = new T19EvidenceReportService().write(
                temporaryDirectory,
                "eefd94cef14c04c0650b36c84cfd1dacc1bf9958",
                "t19-clean-install-smoke",
                new ServerStateBootstrapResult(
                        "sub-11111111-1111-1111-1111-111111111111",
                        "root-admin",
                        "api-key-11111111-1111-1111-1111-111111111111",
                        "api-key-bootstrap-verifier"),
                "attempted:1/opened:1/skipped-offline:1");
        final String content = Files.readString(report, StandardCharsets.UTF_8);
        final String checksum = Files.readString(report.resolveSibling("t19-local-evidence.json.sha256"),
                StandardCharsets.UTF_8);

        assertTrue(report.startsWith(temporaryDirectory.resolve("egothor-server/build/theta-evidence/t19")));
        assertTrue(content.contains("\"evidenceClass\": \"T19_LOCAL_SMOKE\""));
        assertTrue(content.contains("\"secretMaterial\": \"redacted\""));
        assertTrue(content.contains("\"latencyAllocationSmoke\""));
        assertTrue(content.contains("\"operationCount\": 64"));
        assertTrue(content.contains("\"elapsedNanos\":"));
        assertTrue(content.contains("\"memoryBeforeBytes\":"));
        assertTrue(content.contains("\"storageAccounting\""));
        assertTrue(content.contains("\"catalogConfigBytes\":"));
        assertTrue(content.contains("\"indexLocalConfigBytes\":"));
        assertTrue(content.contains("\"auditSegmentBytes\":"));
        assertTrue(content.contains("\"evidenceReportBytes\":"));
        assertTrue(content.contains("\"generatedArtifactCount\": 2"));
        assertTrue(content.contains("\"safeRelativePaths\""));
        assertTrue(content.contains("egothor-server/build/theta-evidence/t19/t19-local-evidence.json"));
        assertTrue(content.contains("not backup, migration, replay"));
        assertTrue(content.contains("local smoke diagnostics only"));
        assertTrue(content.contains("not capacity-planning evidence"));
        assertFalse(content.contains("plain-secret-material"));
        assertFalse(content.contains("owner-supplied-token-suffix"));
        assertFalse(content.contains(temporaryDirectory.toString()));
        assertFalse(content.contains("Exception"));
        assertTrue(checksum.endsWith("  t19-local-evidence.json\n"));
    }

    private static LauncherResult run(final String... args) {
        return runWithInput("", args);
    }

    private static LauncherResult runWithInput(final String inputText, final String... args) {
        return runWithInputAndBlocker(inputText, application -> { }, args);
    }

    private static LauncherResult runWithInputAndBlocker(
            final String inputText,
            final EgothorServerLauncher.DaemonBlocker daemonBlocker,
            final String... args) {
        final ByteArrayOutputStream outputBytes = new ByteArrayOutputStream();
        final ByteArrayOutputStream errorBytes = new ByteArrayOutputStream();
        final PrintStream output = new PrintStream(outputBytes, true, StandardCharsets.UTF_8);
        final PrintStream error = new PrintStream(errorBytes, true, StandardCharsets.UTF_8);
        final int exitCode = EgothorServerLauncher.run(
                args,
                new ByteArrayInputStream(inputText.getBytes(StandardCharsets.UTF_8)),
                output,
                error,
                daemonBlocker,
                name -> "test-password");

        return new LauncherResult(
                exitCode,
                outputBytes.toString(StandardCharsets.UTF_8),
                errorBytes.toString(StandardCharsets.UTF_8));
    }

    private static String outputValue(final String output, final String key) {
        final String prefix = key + "=";
        for (final String line : output.split("\\R")) {
            if (line.startsWith(prefix)) {
                return line.substring(prefix.length());
            }
        }
        throw new AssertionError("Missing launcher output key: " + key);
    }

    private static void assertNoLocalAdminSecretMaterial(
            final LauncherResult result,
            final String password) {
        assertFalse(result.output.contains("EGOTHOR local browser administrator initialized."));
        assertFalse(result.output.contains("totpProvisioningSecret="));
        assertFalse(result.error.contains("totpProvisioningSecret="));
        assertFalse(result.output.contains("one-time-totp-provisioning-secret-output"));
        assertFalse(result.error.contains("one-time-totp-provisioning-secret-output"));
        assertFalse(result.output.contains("localCredentialId="));
        assertFalse(result.error.contains("localCredentialId="));
        assertFalse(result.output.contains("Local browser administrator"));
        assertFalse(result.error.contains("Local browser administrator"));
        assertFalse(result.output.contains(password));
        assertFalse(result.error.contains(password));
    }

    private LauncherResult bootstrapState(final Path serverRoot) {
        final LauncherResult result = runWithInput(
                "owner-supplied-token-suffix\n",
                "--init",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--bootstrap-token-stdin");
        assertEquals(0, result.exitCode);
        return result;
    }

    private LauncherResult createLocalAdmin(
            final Path serverRoot,
            final String username,
            final String password) {
        return runWithInput(
                password + "\n",
                "--server-root", serverRoot.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--create-local-admin",
                "--local-admin-username", username,
                "--local-admin-password-stdin");
    }

    private static int freeLoopbackPort() throws IOException {
        try (ServerSocket socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            return socket.getLocalPort();
        }
    }

    private static void assertHttpStatus(
            final int port,
            final String method,
            final String path,
            final String apiKey,
            final String body,
            final int expectedStatus) {
        final HttpResponse response = request(port, method, path, apiKey, body);

        assertEquals(expectedStatus, response.status);
        assertFalse(response.body.contains("owner-supplied-token-suffix"));
        assertFalse(response.body.contains("Exception"));
    }

    private static HttpResponse request(
            final int port,
            final String method,
            final String path,
            final String apiKey,
            final String body) {
        try {
            final HttpURLConnection connection = (HttpURLConnection) URI.create(
                    "http://" + LOOPBACK_BIND + ":" + port + path).toURL().openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(5_000);
            connection.setReadTimeout(5_000);
            if (apiKey != null) {
                connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            if (body != null) {
                final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setRequestProperty("Content-Length", Integer.toString(bytes.length));
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }
            final int status = connection.getResponseCode();
            final byte[] responseBytes = status >= 400
                    ? connection.getErrorStream().readAllBytes()
                    : connection.getInputStream().readAllBytes();
            connection.disconnect();
            return new HttpResponse(status, new String(responseBytes, StandardCharsets.UTF_8));
        } catch (final IOException exception) {
            throw new AssertionError("HTTP probe failed.", exception);
        }
    }

    private static String totpCode(final byte[] seed, final Instant instant) {
        try {
            final long counter = instant.getEpochSecond() / 30L;
            final ByteBuffer buffer = ByteBuffer.allocate(Long.BYTES);
            buffer.putLong(counter);
            final Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(seed, "HmacSHA1"));
            final byte[] digest = mac.doFinal(buffer.array());
            final int offset = digest[digest.length - 1] & 0x0f;
            final int binary = ((digest[offset] & 0x7f) << 24)
                    | ((digest[offset + 1] & 0xff) << 16)
                    | ((digest[offset + 2] & 0xff) << 8)
                    | (digest[offset + 3] & 0xff);
            final String digits = Integer.toString(binary % 1_000_000);
            return "0".repeat(6 - digits.length()) + digits;
        } catch (final java.security.GeneralSecurityException exception) {
            throw new AssertionError("Test TOTP generation failed.", exception);
        }
    }

    private static byte[] decodeBase32(final String value) {
        int buffer = 0;
        int bitsLeft = 0;
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        for (int index = 0; index < value.length(); index++) {
            final int decoded = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(value.charAt(index));
            if (decoded < 0) {
                throw new AssertionError("Invalid Base32 test character.");
            }
            buffer = (buffer << 5) | decoded;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output.write((buffer >> (bitsLeft - 8)) & 0xff);
                bitsLeft -= 8;
            }
        }
        return output.toByteArray();
    }

    private static void assertPortCanBeRebound(final int port) throws IOException {
        try (ServerSocket socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
        }
    }

    private record HttpResponse(int status, String body) {
    }

    private record LauncherResult(int exitCode, String output, String error) {
    }
}

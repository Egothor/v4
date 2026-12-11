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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorBrowserSessionConfiguration;
import org.egothor.server.configuration.EgothorOperationalLogConfiguration;
import org.egothor.server.configuration.EgothorRecoveryDeliveryProviderKind;
import org.egothor.server.configuration.EgothorRecoverySmtpAuthMode;
import org.egothor.server.configuration.EgothorRecoverySmtpTlsMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.configuration.EgothorTrustedProxyConfiguration;
import org.egothor.server.internal.cli.ServerCommandLineOptions;
import org.egothor.server.internal.cli.ServerCommandLineParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for Java properties configuration loading and validation.
 */
final class ServerConfigurationLoaderTest {

    private static final String LOOPBACK_BIND = EgothorServerConfiguration.DEFAULT_BIND_HOST;
    private static final String WILDCARD_BIND = "0" + ".0.0.0";

    @TempDir
    private Path temporaryDirectory;

    /**
     * Verifies Java properties file loading.
     *
     * @throws IOException if the temporary properties file cannot be written
     */
    @Test
    void propertiesFileLoadingWorks() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                server.port=9090
                server.bindHost=localhost
                """);

        final EgothorServerConfiguration configuration = load("--config", configPath.toString());

        assertEquals(Path.of("/srv/egothor"), configuration.serverRoot());
        assertEquals(EgothorServerRuntimeMode.DEVELOPMENT, configuration.runtimeMode());
        assertEquals(EgothorAccessControlMode.REQUIRED, configuration.accessControlMode());
        assertEquals(9090, configuration.port());
        assertEquals("localhost", configuration.bindHost());
    }

    /**
     * Verifies command-line arguments override properties.
     *
     * @throws IOException if the temporary properties file cannot be written
     */
    @Test
    void commandLineOverridesProperties() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/from-file
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                server.port=9090
                server.bindHost=localhost
                keys.source=env:FILE_KEY
                """);

        final EgothorServerConfiguration configuration = load(
                "--config", configPath.toString(),
                "--server-root", "/srv/from-cli",
                "--port", "7070",
                "--bind-host", LOOPBACK_BIND,
                "--key-source", "kms:prod/egothor",
                "--runtime-mode", "PRODUCTION",
                "--access-mode", "REQUIRED");

        assertEquals(Path.of("/srv/from-cli"), configuration.serverRoot());
        assertEquals(7070, configuration.port());
        assertEquals(LOOPBACK_BIND, configuration.bindHost());
        assertEquals("kms:prod/egothor", configuration.keySource());
        assertEquals(EgothorServerRuntimeMode.PRODUCTION, configuration.runtimeMode());
    }

    /**
     * Verifies properties override the explicit built-in port default.
     *
     * @throws IOException if the temporary properties file cannot be written
     */
    @Test
    void propertiesOverrideDefaults() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                server.port=8181
                """);

        final EgothorServerConfiguration configuration = load("--config", configPath.toString());

        assertEquals(8181, configuration.port());
    }

    @Test
    void indexQuotaPropertiesAreLoadedWithSafeDefaultsAndSummary() throws IOException {
        final EgothorServerConfiguration defaults = load(
                "--server-root", "/srv/egothor",
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED");
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                index.maxAutoStartedIndexes=7
                index.maxOwnedIndexesPerSubject=11
                index.maxAutoStartedOwnedIndexesPerSubject=5
                """);

        final EgothorServerConfiguration configured = load("--config", configPath.toString());

        assertEquals(32, defaults.indexQuotas().maxAutoStartedIndexes());
        assertEquals(128, defaults.indexQuotas().maxOwnedIndexesPerSubject());
        assertEquals(16, defaults.indexQuotas().maxAutoStartedOwnedIndexesPerSubject());
        assertEquals(7, configured.indexQuotas().maxAutoStartedIndexes());
        assertEquals(11, configured.indexQuotas().maxOwnedIndexesPerSubject());
        assertEquals(5, configured.indexQuotas().maxAutoStartedOwnedIndexesPerSubject());
        assertTrue(configured.safeOperationalSummary().contains("indexQuotas.maxAutoStartedIndexes=7"));
    }

    @Test
    void documentServerIndexFromSourceUsesEndpointConfigurationOnly() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                document-server.index-from-source.enabled=true
                document-server.index-from-source.baseUri=http://127.0.0.1:8081
                document-server.index-from-source.connectTimeoutMillis=1500
                document-server.index-from-source.requestTimeoutMillis=3000
                document-server.index-from-source.limits.maxRequestBytes=4096
                document-server.index-from-source.limits.maxResponseBytes=8192
                """);

        final EgothorServerConfiguration configuration = load("--config", configPath.toString());

        assertTrue(configuration.documentServerIndexFromSource().enabled());
        assertEquals("http://127.0.0.1:8081", configuration.documentServerIndexFromSource().baseUri().toString());
        assertEquals(Duration.ofMillis(1500L), configuration.documentServerIndexFromSource().connectTimeout());
        assertEquals(Duration.ofMillis(3000L), configuration.documentServerIndexFromSource().requestTimeout());
        assertEquals(4_096, configuration.documentServerIndexFromSource().maxRequestBytes());
        assertEquals(8_192, configuration.documentServerIndexFromSource().maxResponseBytes());
        assertFalse(configuration.safeOperationalSummary().contains("8081"));
    }

    @Test
    void documentServerIndexFromSourceRejectsBackendLocalStorageConfiguration() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                document-server.index-from-source.enabled=true
                document-server.index-from-source.baseUri=http://127.0.0.1:8081
                document-server.index-from-source.storage.root=/srv/document-store
                """);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load("--config", configPath.toString()));

        assertTrue(exception.getMessage().contains("document-server.index-from-source.storage.root"));
    }

    /**
     * Verifies server.root is required.
     */
    @Test
    void serverRootIsRequired() {
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load("--runtime-mode", "DEVELOPMENT", "--access-mode", "REQUIRED"));

        assertTrue(exception.getMessage().contains("server.root"));
    }

    /**
     * Verifies port defaults to 8080 when not configured.
     */
    @Test
    void portDefaultsTo8080() {
        final EgothorServerConfiguration configuration = load(
                "--server-root", "/srv/egothor",
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED");

        assertEquals(8080, configuration.port());
        assertEquals(LOOPBACK_BIND, configuration.bindHost());
        assertEquals("loopback", configuration.bindHostKind());
    }

    @Test
    void developmentAllowsExplicitWildcardBindHost() {
        final EgothorServerConfiguration configuration = load(
                "--server-root", "/srv/egothor",
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--bind-host", WILDCARD_BIND);

        assertEquals(WILDCARD_BIND, configuration.bindHost());
        assertEquals("wildcard", configuration.bindHostKind());
    }

    @Test
    void productionRejectsWildcardBindHostWithoutTrustedProxyBoundary() {
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load(
                        "--server-root", "/srv/egothor",
                        "--runtime-mode", "PRODUCTION",
                        "--access-mode", "REQUIRED",
                        "--bind-host", WILDCARD_BIND));

        assertTrue(exception.getMessage().contains("server.bindHost"));
    }

    @Test
    void productionAllowsWildcardBindHostWithTrustedProxyNetworkBoundary() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                server.bindHost=0.0.0.0
                trustedProxy.enabled=true
                trustedProxy.trustedSources=loopback,10.89.24.0/24
                trustedProxy.externalProviderId=trusted-proxy-mtls
                """);

        final EgothorServerConfiguration configuration = load("--config", configPath.toString());

        assertEquals(WILDCARD_BIND, configuration.bindHost());
        assertEquals("wildcard", configuration.bindHostKind());
        assertEquals(2, configuration.trustedProxy().trustedSourceBoundaries().size());
    }

    @Test
    void productionRejectsWildcardBindHostWithOnlyLoopbackTrustedProxyBoundary() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                server.bindHost=0.0.0.0
                trustedProxy.enabled=true
                trustedProxy.trustedSources=loopback
                trustedProxy.externalProviderId=trusted-proxy-mtls
                """);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load("--config", configPath.toString()));

        assertTrue(exception.getMessage().contains("server.bindHost"));
    }

    /**
     * Verifies invalid port values are rejected.
     */
    @Test
    void portValidationRejectsOutOfRangeValues() {
        assertInvalidPort("0");
        assertInvalidPort("-1");
        assertInvalidPort("65536");
    }

    /**
     * Verifies runtime-mode parsing accepts supported values.
     */
    @Test
    void runtimeModeParsingWorks() {
        assertEquals(EgothorServerRuntimeMode.DEVELOPMENT, EgothorServerRuntimeMode.parse("development"));
        assertEquals(EgothorServerRuntimeMode.PRODUCTION, EgothorServerRuntimeMode.parse("PRODUCTION"));
    }

    /**
     * Verifies access-mode parsing accepts supported values.
     */
    @Test
    void accessModeParsingWorks() {
        assertEquals(EgothorAccessControlMode.DEVELOPMENT_INSECURE,
                EgothorAccessControlMode.parse("development_insecure"));
        assertEquals(EgothorAccessControlMode.REQUIRED, EgothorAccessControlMode.parse("REQUIRED"));
    }

    /**
     * Verifies production rejects development-insecure access mode.
     */
    @Test
    void productionRejectsDevelopmentInsecure() {
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load(
                        "--server-root", "/srv/egothor",
                        "--runtime-mode", "PRODUCTION",
                        "--access-mode", "DEVELOPMENT_INSECURE"));

        assertTrue(exception.getMessage().contains("DEVELOPMENT_INSECURE"));
    }

    /**
     * Verifies development permits development-insecure access mode.
     */
    @Test
    void developmentAllowsDevelopmentInsecure() {
        final EgothorServerConfiguration configuration = load(
                "--server-root", "/srv/egothor",
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "DEVELOPMENT_INSECURE");

        assertEquals(EgothorAccessControlMode.DEVELOPMENT_INSECURE, configuration.accessControlMode());
    }

    /**
     * Verifies key-source references are accepted but not resolved.
     */
    @Test
    void keySourceReferenceIsAccepted() {
        final EgothorServerConfiguration configuration = load(
                "--server-root", "/srv/egothor",
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--key-source", "zeroecho:finance-confidential");

        assertEquals("zeroecho:finance-confidential", configuration.keySource());
        assertEquals("zeroecho", configuration.keySourceKind());
    }

    @Test
    void productionDefaultsToBoundedOperationalLogRotation() {
        final EgothorServerConfiguration configuration = load(
                "--server-root", temporaryDirectory.toString(),
                "--runtime-mode", "PRODUCTION",
                "--access-mode", "REQUIRED");

        assertTrue(configuration.operationalLogs().enabled());
        assertEquals(16_777_216, configuration.operationalLogs().maxFileBytes());
        assertEquals(8, configuration.operationalLogs().rotatedFileCount());
    }

    @Test
    void browserSessionConfigurationLoadsWithSafeDefaultsAndBounds() throws IOException {
        final EgothorServerConfiguration defaults = load(
                "--server-root", temporaryDirectory.toString(),
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED");
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                browserSession.enabled=false
                browserSession.lifetimeSeconds=3600
                browserSession.maxSessions=64
                browserSession.sameSite=Strict
                browserSession.secureCookies=true
                """);

        final EgothorServerConfiguration configured = load("--config", configPath.toString());

        assertTrue(defaults.browserSessions().enabled());
        assertEquals(EgothorBrowserSessionConfiguration.DEFAULT_SESSION_LIFETIME,
                defaults.browserSessions().sessionLifetime());
        assertEquals(Duration.ofSeconds(3600), configured.browserSessions().sessionLifetime());
        assertEquals(64, configured.browserSessions().maxSessions());
        assertEquals("Strict", configured.browserSessions().sameSite());
        assertTrue(configured.browserSessions().secureCookies());
        assertTrue(configured.safeOperationalSummary().contains("browserSession.maxSessions=64"));
    }

    @Test
    void federatedBranchLimitsLoadAndRejectUnrunnableConfiguration() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                federatedSearch.globalActiveBranches=8
                federatedSearch.globalQueuedBranches=32
                federatedSearch.perRequestBranches=3
                """);
        final EgothorServerConfiguration configured = load("--config", configPath.toString());
        assertEquals(8, configured.federatedSearch().globalActiveBranches());
        assertEquals(32, configured.federatedSearch().globalQueuedBranches());
        assertEquals(3, configured.federatedSearch().perRequestBranches());
        assertTrue(configured.safeOperationalSummary().contains("federatedSearch.globalActiveBranches=8"));
        final Path invalid = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                federatedSearch.globalActiveBranches=2
                federatedSearch.perRequestBranches=4
                """);
        assertThrows(IllegalArgumentException.class, () -> load("--config", invalid.toString()));
    }

    @Test
    void recoverySmtpRelayConfigurationLoadsWithoutLeakingSecretsInSummary() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                recovery.delivery.provider=smtp-relay
                recovery.delivery.smtp.host=relay.internal.example
                recovery.delivery.smtp.port=587
                recovery.delivery.smtp.tlsMode=STARTTLS_REQUIRED
                recovery.delivery.smtp.authMode=USERNAME_PASSWORD
                recovery.delivery.smtp.username=egothor-recovery
                recovery.delivery.smtp.password=super-secret-relay-password
                recovery.delivery.smtp.fromAddress=recovery@example.test
                recovery.delivery.smtp.replyToAddress=helpdesk@example.test
                recovery.delivery.smtp.connectTimeoutMillis=2000
                recovery.delivery.smtp.readTimeoutMillis=3000
                recovery.delivery.smtp.writeTimeoutMillis=4000
                recovery.delivery.smtp.subject=EGOTHOR recovery
                """);

        final EgothorServerConfiguration configuration = load("--config", configPath.toString());

        assertEquals(EgothorRecoveryDeliveryProviderKind.SMTP_RELAY,
                configuration.recoveryDelivery().providerKind());
        assertEquals(EgothorRecoverySmtpTlsMode.STARTTLS_REQUIRED,
                configuration.recoveryDelivery().smtpTlsMode());
        assertEquals(EgothorRecoverySmtpAuthMode.USERNAME_PASSWORD,
                configuration.recoveryDelivery().smtpAuthMode());
        assertTrue(configuration.recoveryDelivery().smtpRelayConfigured());
        assertTrue(configuration.safeOperationalSummary().contains("recoveryDelivery.providerConfigured=true"));
        assertFalse(configuration.safeOperationalSummary().contains("relay.internal.example"));
        assertFalse(configuration.safeOperationalSummary().contains("egothor-recovery"));
        assertFalse(configuration.safeOperationalSummary().contains("super-secret-relay-password"));
        assertFalse(configuration.safeOperationalSummary().contains("recovery@example.test"));
        assertFalse(configuration.recoveryDelivery().toString().contains("relay.internal.example"));
        assertFalse(configuration.recoveryDelivery().toString().contains("super-secret-relay-password"));
        assertFalse(configuration.recoveryDelivery().toString().contains("recovery@example.test"));
    }

    @Test
    void incompleteRecoverySmtpRelayConfigurationDoesNotEnableDelivery() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                recovery.delivery.provider=smtp-relay
                recovery.delivery.smtp.host=relay.internal.example
                """);

        final EgothorServerConfiguration configuration = load("--config", configPath.toString());

        assertEquals(EgothorRecoveryDeliveryProviderKind.SMTP_RELAY,
                configuration.recoveryDelivery().providerKind());
        assertFalse(configuration.recoveryDelivery().smtpRelayConfigured());
        assertTrue(configuration.safeOperationalSummary().contains("recoveryDelivery.providerConfigured=false"));
    }

    @Test
    void recoverySmtpRelayConfigurationRejectsInjectionAndInvalidFields() throws IOException {
        final Path injectedSubject = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                recovery.delivery.provider=smtp-relay
                recovery.delivery.smtp.host=relay.internal.example
                recovery.delivery.smtp.fromAddress=recovery@example.test
                recovery.delivery.smtp.subject=Recovery\\nBcc: attacker@example.test
                """);
        final Path invalidFrom = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=DEVELOPMENT
                access.mode=REQUIRED
                recovery.delivery.provider=smtp-relay
                recovery.delivery.smtp.host=relay.internal.example
                recovery.delivery.smtp.fromAddress=not-an-address
                """);

        assertThrows(IllegalArgumentException.class, () -> load("--config", injectedSubject.toString()));
        assertThrows(IllegalArgumentException.class, () -> load("--config", invalidFrom.toString()));
    }

    @Test
    void productionRejectsInsecureBrowserSessionCookies() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                operationalLogs.enabled=true
                browserSession.secureCookies=false
                """);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load("--config", configPath.toString()));

        assertTrue(exception.getMessage().contains("Secure browser-session cookies"));
    }

    @Test
    void productionRejectsDisabledOperationalLogRotation() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                operationalLogs.enabled=false
                """);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load("--config", configPath.toString()));

        assertTrue(exception.getMessage().contains("operational log"));
    }

    @Test
    void invalidOperationalLogRotationConfigurationIsRejected() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                operationalLogs.maxFileBytes=0
                operationalLogs.rotatedFileCount=1
                """);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load("--config", configPath.toString()));

        assertTrue(exception.getMessage().contains("operationalLogs.maxFileBytes"));
    }

    @Test
    void invalidOperationalLogFilePatternsAreRejected() {
        assertInvalidOperationalLogPattern(Path.of("logs"));
        assertInvalidOperationalLogPattern(Path.of("logs").resolve("..").resolve("egothor-runtime-%g.log"));
        assertInvalidOperationalLogPattern(Path.of("logs").resolve("egothor-runtime.log"));
        assertInvalidOperationalLogPattern(Path.of("logs").resolve("egothor-runtime-%u.log"));
        assertInvalidOperationalLogPattern(Path.of("logs\n").resolve("egothor-runtime-%g.log"));

        final EgothorOperationalLogConfiguration configuration = new EgothorOperationalLogConfiguration(
                true,
                Path.of("logs").resolve("egothor-runtime-%g.log"),
                4_096,
                2,
                true);

        assertTrue(configuration.enabled());
    }

    @Test
    void trustedProxyRequiresTrustedSourcesWhenEnabled() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                trustedProxy.enabled=true
                """);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load("--config", configPath.toString()));

        assertTrue(exception.getMessage().contains("trustedProxy.trustedSources"));
    }

    @Test
    void trustedProxyConfigurationAcceptsLoopbackBoundary() throws IOException {
        final Path configPath = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                trustedProxy.enabled=true
                trustedProxy.trustedSources=loopback
                trustedProxy.externalProviderId=trusted-proxy-mtls
                """);

        final EgothorServerConfiguration configuration = load("--config", configPath.toString());

        assertTrue(configuration.trustedProxy().enabled());
        assertEquals("trusted-proxy-mtls", configuration.trustedProxy().externalProviderId());
        assertEquals(1, configuration.trustedProxy().trustedSourceBoundaries().size());
    }

    @Test
    void trustedProxyRejectsHostnamesAndWildcardCidrSources() {
        assertInvalidTrustedProxySource("localhost");
        assertInvalidTrustedProxySource("example.com");
        assertInvalidTrustedProxySource("proxy.internal");
        assertInvalidTrustedProxySource("127.0.0.1.example");
        assertInvalidTrustedProxySource("0.0.0.0/0");
        assertInvalidTrustedProxySource("::/0");
        assertInvalidTrustedProxySource("10.0.0.0/8");
        assertInvalidTrustedProxySource("fd00::/8");
    }

    @Test
    void trustedProxyAcceptsLiteralAndNarrowCidrSources() {
        final String exactIpv4 = ipv4Literal(127, 0, 0, 1);
        final String exactIpv6 = ipv6LoopbackLiteral();
        final String cidrIpv4 = ipv4Literal(192, 0, 2, 0) + "/24";
        final String cidrIpv6 = ipv6DocumentationPrefix() + "/64";
        final EgothorTrustedProxyConfiguration configuration = new EgothorTrustedProxyConfiguration(
                true,
                List.of(exactIpv4, exactIpv6, cidrIpv4, cidrIpv6, "loopback"),
                "trusted-proxy-mtls");

        assertTrue(configuration.trusts(InetAddress.ofLiteral(exactIpv4)));
        assertTrue(configuration.trusts(InetAddress.ofLiteral(exactIpv6)));
        assertTrue(configuration.trusts(InetAddress.ofLiteral(ipv4Literal(192, 0, 2, 99))));
        assertTrue(configuration.trusts(InetAddress.ofLiteral(ipv6DocumentationPrefix() + "1")));
        assertTrue(configuration.trusts(InetAddress.getLoopbackAddress()));
    }

    @Test
    void productionRejectsWildcardTrustedProxySources() throws IOException {
        final Path ipv4Config = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                trustedProxy.enabled=true
                trustedProxy.trustedSources=0.0.0.0/0
                """);
        assertThrows(IllegalArgumentException.class, () -> load("--config", ipv4Config.toString()));

        final Path ipv6Config = writeConfig("""
                server.root=/srv/egothor
                server.runtimeMode=PRODUCTION
                access.mode=REQUIRED
                trustedProxy.enabled=true
                trustedProxy.trustedSources=::/0
                """);
        assertThrows(IllegalArgumentException.class, () -> load("--config", ipv6Config.toString()));
    }

    /**
     * Verifies blank key-source values are rejected when provided.
     */
    @Test
    void blankKeySourceIsRejectedWhenProvided() {
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new EgothorServerConfiguration(
                        Path.of("/srv/egothor"),
                        EgothorServerRuntimeMode.DEVELOPMENT,
                        8080,
                        "   ",
                        EgothorAccessControlMode.REQUIRED));

        assertTrue(exception.getMessage().contains("keys.source"));
    }

    private EgothorServerConfiguration load(final String... args) {
        final ServerCommandLineOptions options = new ServerCommandLineParser().parse(args);
        return new ServerConfigurationLoader().load(options);
    }

    private Path writeConfig(final String content) throws IOException {
        final Path configPath = temporaryDirectory.resolve("server.properties");
        Files.writeString(configPath, content, StandardCharsets.UTF_8);
        return configPath;
    }

    private static void assertInvalidOperationalLogPattern(final Path pattern) {
        assertThrows(
                IllegalArgumentException.class,
                () -> new EgothorOperationalLogConfiguration(true, pattern, 4_096, 2, true));
    }

    private static void assertInvalidTrustedProxySource(final String source) {
        assertThrows(
                IllegalArgumentException.class,
                () -> new EgothorTrustedProxyConfiguration(true, List.of(source), "trusted-proxy-mtls"));
    }

    private static String ipv4Literal(
            final int first,
            final int second,
            final int third,
            final int fourth) {
        return first + "." + second + "." + third + "." + fourth;
    }

    private static String ipv6LoopbackLiteral() {
        return ":" + ":" + "1";
    }

    private static String ipv6DocumentationPrefix() {
        return "fd00" + ":" + "1234" + ":" + "5678" + ":" + "9abc" + ":" + ":";
    }

    private void assertInvalidPort(final String port) {
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> load(
                        "--server-root", "/srv/egothor",
                        "--runtime-mode", "DEVELOPMENT",
                        "--access-mode", "REQUIRED",
                        "--port", port));
        assertTrue(exception.getMessage().contains("server.port"));
    }
}

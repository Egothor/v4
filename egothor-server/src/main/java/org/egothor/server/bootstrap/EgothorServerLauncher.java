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

import java.io.InputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.bootstrap.ServerStateBootstrapResult;
import org.egothor.server.internal.bootstrap.ServerStateBootstrapService;
import org.egothor.server.internal.cli.ServerCommandLineOptions;
import org.egothor.server.internal.cli.ServerCommandLineParser;
import org.egothor.server.internal.config.ServerConfigurationLoader;
import org.egothor.server.internal.console.DevelopmentConsole;
import org.egothor.server.internal.identity.IdentityRepositoryFormatException;
import org.egothor.server.internal.identity.LocalBrowserAdminBootstrapService;
import org.egothor.server.internal.identity.LocalBrowserAdminBootstrapService.LocalBrowserAdminBootstrapResult;
import org.egothor.server.internal.lifecycle.ServerDaemonRunner;
import org.egothor.server.internal.secrets.EnvironmentSecretProvider;
import org.egothor.server.lifecycle.EgothorServerApplication;

/**
 * Command-line bootstrap entry point for the EGOTHOR backend server.
 *
 * <p>The launcher parses explicit command-line arguments, loads an optional Java properties
 * configuration file, validates the resulting immutable configuration, and executes the selected
 * foreground, development-console, daemon, or clean-bootstrap mode. Foreground and daemon modes use
 * the supported route-backed HTTP runtime assembly.</p>
 *
 * <p>This class is stateless and thread-safe. The {@link #main(String[])} method may terminate the
 * JVM with a non-zero process status for invalid input. Tests use the package-level runner to avoid
 * process termination.</p>
 */
public final class EgothorServerLauncher {

    private static final int EXIT_SUCCESS = 0;
    private static final int EXIT_USAGE = 2;
    private static final Logger LOGGER = Logger.getLogger(EgothorServerLauncher.class.getName());

    private EgothorServerLauncher() {
        throw new AssertionError("No instances of EgothorServerLauncher are allowed.");
    }

    /**
     * Starts the EGOTHOR server launcher.
     *
     * @param args command-line arguments; must not be {@code null}
     */
    public static void main(final String[] args) {
        final int exitCode = run(args, System.in, System.out, System.err);
        if (exitCode != EXIT_SUCCESS) {
            System.exit(exitCode);
        }
    }

    static int run(
            final String[] args,
            final InputStream input,
            final PrintStream output,
            final PrintStream error) {
        return run(
                args,
                input,
                output,
                error,
                application -> new ServerDaemonRunner(LOGGER).blockUntilShutdown(application));
    }

    static int run(
            final String[] args,
            final InputStream input,
            final PrintStream output,
            final PrintStream error,
            final DaemonBlocker daemonBlocker) {
        return run(args, input, output, error, daemonBlocker, System::getenv);
    }

    static int run(
            final String[] args,
            final InputStream input,
            final PrintStream output,
            final PrintStream error,
            final DaemonBlocker daemonBlocker,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(error, "error");
        Objects.requireNonNull(daemonBlocker, "daemonBlocker");
        Objects.requireNonNull(environment, "environment");

        try {
            final ServerCommandLineOptions options = new ServerCommandLineParser().parse(args);
            if (options.helpRequested()) {
                printUsage(output);
                return EXIT_SUCCESS;
            }

            validateExecutionMode(options);

            final EgothorServerConfiguration configuration = new ServerConfigurationLoader().load(options);
            if (options.consoleRequested() && configuration.runtimeMode() != EgothorServerRuntimeMode.DEVELOPMENT) {
                throw new IllegalArgumentException("--console is allowed only with runtimeMode DEVELOPMENT.");
            }

            if (options.initRequested()) {
                return runBootstrap(options, configuration, input, output, environment);
            }
            if (options.createLocalAdminRequested()) {
                return runCreateLocalAdmin(options, configuration, input, output, environment);
            }
            if (options.createLocalUserRequested()) {
                return runCreateLocalUser(options, configuration, input, output, environment);
            }
            if (options.consoleRequested()) {
                return runConsole(configuration, input, output, environment);
            }
            if (options.daemonRequested()) {
                return runDaemon(configuration, daemonBlocker, environment);
            }
            return runForeground(configuration, output, environment);
        } catch (final IllegalArgumentException
                | IllegalStateException
                | IdentityRepositoryFormatException
                | UncheckedIOException exception) {
            error.println("egothor-server: " + exception.getMessage());
            error.println("Use --help for usage.");
            return EXIT_USAGE;
        }
    }

    private static void validateExecutionMode(final ServerCommandLineOptions options) {
        if (options.consoleRequested() && options.daemonRequested()) {
            throw new IllegalArgumentException("--console and --daemon are mutually exclusive.");
        }
        if (options.initRequested() && (options.consoleRequested() || options.daemonRequested())) {
            throw new IllegalArgumentException("--init cannot be combined with --console or --daemon.");
        }
        if (options.createLocalAdminRequested() && (options.consoleRequested()
                || options.daemonRequested()
                || options.initRequested() || options.createLocalUserRequested())) {
            throw new IllegalArgumentException("--create-local-admin cannot be combined with another execution mode.");
        }
        if (options.createLocalUserRequested() && (options.consoleRequested()
                || options.daemonRequested() || options.initRequested())) {
            throw new IllegalArgumentException("--create-local-user cannot be combined with another execution mode.");
        }
        if (options.bootstrapTokenStdin() && !options.initRequested()) {
            throw new IllegalArgumentException("--bootstrap-token-stdin requires --init.");
        }
        if (options.localAdminPasswordStdin() && !options.createLocalAdminRequested()) {
            throw new IllegalArgumentException("--local-admin-password-stdin requires --create-local-admin.");
        }
        if (options.localAdminUsername().isPresent() && !options.createLocalAdminRequested()) {
            throw new IllegalArgumentException("--local-admin-username requires --create-local-admin.");
        }
        if ((options.localUserSubjectId().isPresent() || options.localUserUsername().isPresent()
                || options.localUserPasswordStdin()) && !options.createLocalUserRequested()) {
            throw new IllegalArgumentException("Local user options require --create-local-user.");
        }
    }

    private static int runBootstrap(
            final ServerCommandLineOptions options,
            final EgothorServerConfiguration configuration,
            final InputStream input,
            final PrintStream output,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        if (!options.bootstrapTokenStdin()) {
            throw new IllegalArgumentException("--init requires --bootstrap-token-stdin.");
        }
        final ServerStateBootstrapResult result = new ServerStateBootstrapService(
                Clock.systemUTC(),
                new SecureRandom(),
                environment)
                .initialize(configuration, input);
        output.println("EGOTHOR server state initialized.");
        output.println("rootSubjectId=" + result.subjectId());
        output.println("rootRoleId=" + result.roleId());
        output.println("apiKeyCredentialId=" + result.credentialId());
        output.println("apiKeyTokenFormat=" + result.credentialId() + ".<caller-supplied-token-suffix>");
        output.println("verificationSecretRef=" + result.verificationSecretRef());
        output.println("secretMaterial=redacted");
        return EXIT_SUCCESS;
    }

    private static int runCreateLocalAdmin(
            final ServerCommandLineOptions options,
            final EgothorServerConfiguration configuration,
            final InputStream input,
            final PrintStream output,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        if (!options.localAdminPasswordStdin()) {
            throw new IllegalArgumentException("--create-local-admin requires --local-admin-password-stdin.");
        }
        final String username = options.localAdminUsername()
                .orElseThrow(() -> new IllegalArgumentException("--create-local-admin requires --local-admin-username."));
        final LocalBrowserAdminBootstrapResult result = new LocalBrowserAdminBootstrapService(
                Clock.systemUTC(),
                new SecureRandom(),
                environment)
                .create(configuration, username, input);
        output.println("EGOTHOR local browser administrator initialized.");
        output.println("subjectId=" + result.subjectId());
        output.println("username=" + result.username());
        output.println("localCredentialId=" + result.credentialId());
        output.println("totpProvisioningSecret=" + result.totpProvisioningSecret());
        output.println("passwordMaterial=redacted");
        output.println("secretMaterial=one-time-totp-provisioning-secret-output");
        return EXIT_SUCCESS;
    }

    private static int runCreateLocalUser(
            final ServerCommandLineOptions options,
            final EgothorServerConfiguration configuration,
            final InputStream input,
            final PrintStream output,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        if (!options.localUserPasswordStdin()) {
            throw new IllegalArgumentException("--create-local-user requires --local-user-password-stdin.");
        }
        final String subjectId = options.localUserSubjectId()
                .orElseThrow(() -> new IllegalArgumentException("--create-local-user requires --local-user-subject-id."));
        final String username = options.localUserUsername()
                .orElseThrow(() -> new IllegalArgumentException("--create-local-user requires --local-user-username."));
        final LocalBrowserAdminBootstrapResult result = new LocalBrowserAdminBootstrapService(
                Clock.systemUTC(), new SecureRandom(), environment)
                .createUser(configuration, subjectId, username, input);
        output.println("EGOTHOR local browser user credential initialized.");
        output.println("subjectId=" + result.subjectId());
        output.println("username=" + result.username());
        output.println("localCredentialId=" + result.credentialId());
        output.println("totpProvisioningSecret=" + result.totpProvisioningSecret());
        output.println("passwordMaterial=redacted");
        output.println("secretMaterial=one-time-totp-provisioning-secret-output");
        return EXIT_SUCCESS;
    }

    private static int runForeground(
            final EgothorServerConfiguration configuration,
            final PrintStream output,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        try (EgothorServerApplication application = EgothorServerApplication.routeBackedHttp(
                configuration, environment::getenv)) {
            application.start();
            output.println(application.readinessSnapshot().message());
            application.stop();
            return EXIT_SUCCESS;
        }
    }

    private static int runConsole(
            final EgothorServerConfiguration configuration,
            final InputStream input,
            final PrintStream output,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        try (EgothorServerApplication application = EgothorServerApplication.routeBackedHttp(
                configuration, environment::getenv)) {
            application.start();
            final PrintWriter writer = new PrintWriter(output, true, StandardCharsets.UTF_8);
            new DevelopmentConsole(input, writer).run(application);
            return EXIT_SUCCESS;
        }
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    private static int runDaemon(
            final EgothorServerConfiguration configuration,
            final DaemonBlocker daemonBlocker,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        try (EgothorServerApplication application = EgothorServerApplication.routeBackedHttp(
                configuration, environment::getenv)) {
            application.start();
            daemonBlocker.blockUntilShutdown(application);
            return EXIT_SUCCESS;
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            if (LOGGER.isLoggable(Level.INFO)) {
                LOGGER.log(Level.INFO, "EGOTHOR server daemon interrupted.");
            }
            return EXIT_SUCCESS;
        }
    }

    private static void printUsage(final PrintStream output) {
        output.println("EGOTHOR server runtime");
        output.println();
        output.println("Usage:");
        output.println("  egothor-server --init --server-root <path> --runtime-mode <DEVELOPMENT|PRODUCTION>"
                + " --access-mode <DEVELOPMENT_INSECURE|REQUIRED> --bootstrap-token-stdin [options]");
        output.println("  egothor-server --config <path> --create-local-admin --local-admin-username <name>"
                + " --local-admin-password-stdin");
        output.println("  egothor-server --config <path> --create-local-user --local-user-subject-id <id>"
                + " --local-user-username <name> --local-user-password-stdin");
        output.println("  egothor-server --config <path> [--daemon]");
        output.println("  egothor-server --server-root <path> --runtime-mode <DEVELOPMENT|PRODUCTION>"
                + " --access-mode <DEVELOPMENT_INSECURE|REQUIRED> [options]");
        output.println();
        output.println("Options:");
        output.println("  --config <path>           Load Java properties configuration.");
        output.println("  --server-root <path>      Set required persistent server root.");
        output.println("  --port <port>             Set HTTP listener port, default 8080.");
        output.println("  --bind-host <host>        Set HTTP listener bind host, default 127.0.0.1.");
        output.println("  --key-source <value>      Set non-secret future key-source reference.");
        output.println("  --runtime-mode <mode>     DEVELOPMENT or PRODUCTION.");
        output.println("  --access-mode <mode>      DEVELOPMENT_INSECURE or REQUIRED.");
        output.println("  --daemon                  Start route-backed HTTP server and wait for shutdown.");
        output.println("  --console                 Start DEVELOPMENT-only console.");
        output.println("  --init                    Initialize a clean server root and root admin access.");
        output.println("  --bootstrap-token-stdin   Read caller-owned bootstrap token suffix from stdin.");
        output.println("  EGOTHOR_ZEROECHO_KEYRING_PASSWORD must be set for bootstrap and server runtime.");
        output.println("  --create-local-admin      Provision one local browser administrator after bootstrap.");
        output.println("  --local-admin-username    Set the local browser administrator username.");
        output.println("  --local-admin-password-stdin");
        output.println("                            Read the local browser administrator password from stdin.");
        output.println("  --create-local-user      Attach a local browser credential to an existing subject.");
        output.println("  --local-user-subject-id  Existing ordinary subject id.");
        output.println("  --local-user-username    Local browser username for that subject.");
        output.println("  --local-user-password-stdin");
        output.println("                            Read the local browser user password from stdin.");
        output.println("  --help                    Print this help text without starting.");
        output.println();
        output.println("Properties keys:");
        output.println("  server.root, server.runtimeMode, server.bindHost, server.port, keys.source, access.mode");
        output.println("  operationalLogs.enabled, operationalLogs.filePattern, operationalLogs.maxFileBytes");
        output.println("  operationalLogs.rotatedFileCount, operationalLogs.append");
        output.println("  trustedProxy.enabled, trustedProxy.trustedSources, trustedProxy.externalProviderId");
        output.println("  index.maxAutoStartedIndexes, index.maxOwnedIndexesPerSubject");
        output.println("  index.maxAutoStartedOwnedIndexesPerSubject");
    }

    @FunctionalInterface
    interface DaemonBlocker {

        void blockUntilShutdown(EgothorServerApplication application) throws InterruptedException;
    }
}

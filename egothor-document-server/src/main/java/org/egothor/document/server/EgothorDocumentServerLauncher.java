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

package org.egothor.document.server;

import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Command-line launcher for the EGOTHOR document-server HTTP daemon.
 */
public final class EgothorDocumentServerLauncher {

    private static final int EXIT_SUCCESS = 0;
    private static final int EXIT_USAGE = 2;
    private static final Logger LOGGER = Logger.getLogger(EgothorDocumentServerLauncher.class.getName());

    private EgothorDocumentServerLauncher() {
        throw new AssertionError("No instances of EgothorDocumentServerLauncher are allowed.");
    }

    /**
     * Starts the launcher.
     *
     * @param args command-line arguments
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
        return run(args, input, output, error, EgothorDocumentServerLauncher::blockUntilShutdown);
    }

    static int run(
            final String[] args,
            final InputStream input,
            final PrintStream output,
            final PrintStream error,
            final DaemonBlocker blocker) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(error, "error");
        Objects.requireNonNull(blocker, "blocker");
        try {
            final Options options = Options.parse(args);
            if (options.helpRequested()) {
                printUsage(output);
                return EXIT_SUCCESS;
            }
            final EgothorDocumentServerConfiguration configuration =
                    new DocumentServerConfigurationLoader().load(options.configPath());
            if (options.daemonRequested()) {
                return runDaemon(configuration, blocker);
            }
            return runForeground(configuration, output);
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            error.println("egothor-document-server: " + exception.getMessage());
            error.println("Use --help for usage.");
            return EXIT_USAGE;
        }
    }

    private static int runForeground(
            final EgothorDocumentServerConfiguration configuration,
            final PrintStream output) {
        try (EgothorDocumentServerApplication application = new EgothorDocumentServerApplication(configuration)) {
            application.start();
            output.println(application.probeReadiness().toString());
            application.stop();
            return EXIT_SUCCESS;
        }
    }

    @SuppressWarnings("PMD.DoNotUseThreads")
    private static int runDaemon(
            final EgothorDocumentServerConfiguration configuration,
            final DaemonBlocker blocker) {
        try (EgothorDocumentServerApplication application = new EgothorDocumentServerApplication(configuration)) {
            application.start();
            blocker.block(application);
            return EXIT_SUCCESS;
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            if (LOGGER.isLoggable(Level.INFO)) {
                LOGGER.log(Level.INFO, "EGOTHOR document-server daemon interrupted.");
            }
            return EXIT_SUCCESS;
        }
    }

    private static void blockUntilShutdown(final EgothorDocumentServerApplication application)
            throws InterruptedException {
        Objects.requireNonNull(application, "application");
        new CountDownLatch(1).await();
    }

    private static void printUsage(final PrintStream output) {
        output.println("EGOTHOR document-server runtime");
        output.println();
        output.println("Usage:");
        output.println("  egothor-document-server --config <path> [--daemon]");
        output.println();
        output.println("Options:");
        output.println("  --config <path>           Load Java properties configuration.");
        output.println("  --daemon                  Start HTTP server and wait for shutdown.");
        output.println("  --help                    Print this help text without starting.");
    }

    @FunctionalInterface
    interface DaemonBlocker {

        void block(EgothorDocumentServerApplication application) throws InterruptedException;
    }

    record Options(Path configPath, boolean daemonRequested, boolean helpRequested) {

        Options {
            if (!helpRequested) {
                configPath = Objects.requireNonNull(configPath, "configPath");
            }
        }

        static Options parse(final String[] args) {
            Path configPath = null;
            boolean daemon = false;
            boolean help = false;
            int index = 0;
            while (index < args.length) {
                final String argument = args[index];
                if ("--help".equals(argument)) {
                    help = true;
                } else if ("--daemon".equals(argument)) {
                    daemon = true;
                } else if ("--config".equals(argument)) {
                    final int valueIndex = index + 1;
                    if (valueIndex >= args.length) {
                        throw new IllegalArgumentException("--config requires a path.");
                    }
                    configPath = Path.of(args[valueIndex]);
                    index = valueIndex;
                } else {
                    throw new IllegalArgumentException("Unknown command-line option.");
                }
                index++;
            }
            if (!help && configPath == null) {
                throw new IllegalArgumentException("--config is required.");
            }
            return new Options(configPath, daemon, help);
        }
    }
}

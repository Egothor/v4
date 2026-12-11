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

package org.egothor.server.internal.console;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import org.egothor.server.lifecycle.EgothorServerApplication;
import org.egothor.server.lifecycle.EgothorServerReadinessSnapshot;

/**
 * Development-only foreground console for the T3 server shell.
 *
 * <p>The console is intentionally not a production administration interface. It exposes only safe
 * lifecycle inspection commands and does not implement catalog, index, document, search, security,
 * audit, key, or diagnostic operations.</p>
 */
public final class DevelopmentConsole {

    private final BufferedReader input;
    private final PrintWriter output;

    /**
     * Creates a development console.
     *
     * @param input command input stream; must not be {@code null}
     * @param output command output writer; must not be {@code null}
     */
    public DevelopmentConsole(final InputStream input, final PrintWriter output) {
        this.input = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(input, "input"),
                StandardCharsets.UTF_8));
        this.output = Objects.requireNonNull(output, "output");
    }

    /**
     * Runs the console until {@code stop}, {@code exit}, or end-of-input.
     *
     * @param application started application shell; must not be {@code null}
     * @throws UncheckedIOException if console input fails
     */
    public void run(final EgothorServerApplication application) {
        Objects.requireNonNull(application, "application");
        output.println("EGOTHOR development console. Type 'help' for commands.");
        try {
            String line = input.readLine();
            while (line != null) {
                final boolean continueRunning = executeCommand(application, line.trim());
                if (!continueRunning) {
                    return;
                }
                line = input.readLine();
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read development console input.", exception);
        } finally {
            application.stop();
        }
    }

    private boolean executeCommand(final EgothorServerApplication application, final String commandText) {
        final String command = commandText.toLowerCase(Locale.ROOT);
        switch (command) {
            case "", "help" -> printHelp();
            case "status" -> output.println("state=" + application.lifecycleState());
            case "ready" -> printReadiness(application.readinessSnapshot());
            case "stop", "exit" -> {
                output.println("Stopping EGOTHOR server shell.");
                application.stop();
                return false;
            }
            default -> output.println("Unknown development console command.");
        }
        return true;
    }

    private void printHelp() {
        output.println("Commands:");
        output.println("  help   - Show this command list.");
        output.println("  status - Show lifecycle state.");
        output.println("  ready  - Show readiness state.");
        output.println("  stop   - Stop the shell and exit.");
        output.println("  exit   - Stop the shell and exit.");
    }

    private void printReadiness(final EgothorServerReadinessSnapshot readinessSnapshot) {
        output.println("ready=" + readinessSnapshot.ready()
                + ", state=" + readinessSnapshot.state()
                + ", message=" + readinessSnapshot.message());
    }
}

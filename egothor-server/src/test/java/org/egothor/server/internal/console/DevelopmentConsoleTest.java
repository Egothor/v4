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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.lifecycle.EgothorServerApplication;
import org.egothor.server.lifecycle.EgothorServerLifecycleState;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the development-only console command loop.
 */
final class DevelopmentConsoleTest {

    /**
     * Verifies safe minimal console commands.
     */
    @Test
    void consoleCommandsWork() {
        final String input = "help\nstatus\nready\nexit\n";
        final ByteArrayInputStream inputStream = new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8));
        final ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        final PrintWriter writer = new PrintWriter(outputStream, true, StandardCharsets.UTF_8);
        final EgothorServerApplication application = new EgothorServerApplication(configuration());

        application.start();
        new DevelopmentConsole(inputStream, writer).run(application);

        final String output = outputStream.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Commands:"));
        assertTrue(output.contains("state=RUNNING"));
        assertTrue(output.contains("ready=true"));
        assertTrue(output.contains("Stopping EGOTHOR server shell."));
        assertSame(EgothorServerLifecycleState.STOPPED, application.lifecycleState());
    }

    /**
     * Verifies unknown command diagnostics do not echo the raw command text.
     */
    @Test
    void unknownCommandDoesNotEchoRawInput() {
        final String unknownCommand = "kms:prod/egothor/finance-confidential";
        final String input = unknownCommand + "\nexit\n";
        final ByteArrayInputStream inputStream = new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8));
        final ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        final PrintWriter writer = new PrintWriter(outputStream, true, StandardCharsets.UTF_8);
        final EgothorServerApplication application = new EgothorServerApplication(configuration());

        application.start();
        new DevelopmentConsole(inputStream, writer).run(application);

        final String output = outputStream.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Unknown development console command."));
        assertFalse(output.contains(unknownCommand));
        assertFalse(output.contains("finance-confidential"));
        assertSame(EgothorServerLifecycleState.STOPPED, application.lifecycleState());
    }

    private static EgothorServerConfiguration configuration() {
        return new EgothorServerConfiguration(
                Path.of("/srv/egothor"),
                EgothorServerRuntimeMode.DEVELOPMENT,
                8080,
                "",
                EgothorAccessControlMode.DEVELOPMENT_INSECURE);
    }
}

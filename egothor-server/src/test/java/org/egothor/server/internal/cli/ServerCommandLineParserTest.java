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

package org.egothor.server.internal.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for explicit T3 launcher command-line parsing.
 */
final class ServerCommandLineParserTest {

    /**
     * Verifies all required T3 argument forms parse without dependency-based command discovery.
     */
    @Test
    void parsesSupportedArguments() {
        final ServerCommandLineOptions options = new ServerCommandLineParser().parse(new String[] {
                "--config", "server.properties",
                "--server-root", "root",
                "--port", "9090",
                "--key-source", "env:EGOTHOR_TERM_HASH_KEY",
                "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "REQUIRED",
                "--daemon"
        });

        assertEquals("server.properties", options.configPath().orElseThrow().toString());
        assertEquals("root", options.serverRoot().orElseThrow().toString());
        assertEquals(9090, options.port().orElseThrow());
        assertEquals("env:EGOTHOR_TERM_HASH_KEY", options.keySource().orElseThrow());
        assertEquals(EgothorServerRuntimeMode.DEVELOPMENT, options.runtimeMode().orElseThrow());
        assertEquals(EgothorAccessControlMode.REQUIRED, options.accessControlMode().orElseThrow());
        assertTrue(options.daemonRequested());
        assertFalse(options.consoleRequested());
    }

    /**
     * Verifies help parsing does not require a configuration file or server root.
     */
    @Test
    void parsesHelp() {
        final ServerCommandLineOptions options = new ServerCommandLineParser().parse(new String[] {"--help"});

        assertTrue(options.helpRequested());
        assertTrue(options.configPath().isEmpty());
    }

    /**
     * Verifies unknown arguments fail clearly.
     */
    @Test
    void rejectsUnknownArgument() {
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ServerCommandLineParser().parse(new String[] {"--unknown"}));

        assertTrue(exception.getMessage().contains("Unknown argument"));
    }

    /**
     * Verifies value-taking options require a following value.
     */
    @Test
    void rejectsMissingValue() {
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ServerCommandLineParser().parse(new String[] {"--config"}));

        assertTrue(exception.getMessage().contains("requires a value"));
    }
}

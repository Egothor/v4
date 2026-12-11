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

package org.egothor.server.internal.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.internal.cli.ServerCommandLineParser;
import org.egothor.server.internal.config.ServerConfigurationLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Verifies encrypted-keyring bootstrap and its fail-closed boundaries. */
final class ServerStateBootstrapServiceTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void initializeCreatesStateAndRejectsRepeatedBootstrap() {
        final Path root = temporaryDirectory.resolve("state");
        final EgothorServerConfiguration configuration = configuration(root);
        final ServerStateBootstrapService service = new ServerStateBootstrapService(
                Clock.systemUTC(), new SecureRandom(), name -> "test-password");
        assertEquals("root-admin", service.initialize(configuration, input()).roleId());
        assertThrows(IllegalStateException.class, () -> service.initialize(configuration, input()));
    }

    @Test
    void initializeRejectsMissingKeyringPassword() {
        final Path root = temporaryDirectory.resolve("missing-password");
        final ServerStateBootstrapService service = new ServerStateBootstrapService(
                Clock.systemUTC(), new SecureRandom(), name -> null);
        assertThrows(IllegalStateException.class, () -> service.initialize(configuration(root), input()));
        assertFalse(Files.exists(root.resolve("security/bootstrap-zeroecho.keyring")));
    }

    private static EgothorServerConfiguration configuration(final Path root) {
        return new ServerConfigurationLoader().load(new ServerCommandLineParser().parse(new String[] {
                "--server-root", root.toString(), "--runtime-mode", "DEVELOPMENT",
                "--access-mode", "DEVELOPMENT_INSECURE"
        }));
    }

    private static ByteArrayInputStream input() {
        return new ByteArrayInputStream("test-token-suffix\n".getBytes(StandardCharsets.UTF_8));
    }
}

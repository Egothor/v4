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

package org.egothor.server.internal.http;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.egothor.server.internal.bootstrap.ServerStateBootstrapService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Covers keyring ownership within route-backed runtime composition. */
final class HttpRuntimeAssemblyTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void createOwnsKeyringServiceAndAcceptsReadinessSupplier() {
        final EgothorServerConfiguration configuration = configuration();
        new ServerStateBootstrapService(Clock.systemUTC(), new SecureRandom(), name -> "test-password")
                .initialize(configuration,
                        new ByteArrayInputStream("test-token\n".getBytes(StandardCharsets.UTF_8)));
        final HttpRuntimeAssembly assembly = HttpRuntimeAssembly.create(
                configuration, Logger.getLogger("test.keyring-assembly"), Clock.systemUTC(),
                name -> "test-password");
        assertFalse(assembly.services().isEmpty());
        assembly.useReadinessSupplier(() -> null);
        assertThrows(NullPointerException.class, () -> assembly.useReadinessSupplier(null));
        assembly.services().getFirst().stop();
    }

    @Test
    void createRejectsInvalidConfiguration() {
        assertThrows(NullPointerException.class,
                () -> HttpRuntimeAssembly.create(null, Logger.getLogger("test"), Clock.systemUTC()));
        assertThrows(NullPointerException.class,
                () -> HttpRuntimeAssembly.create(null, Logger.getLogger("test"), Clock.systemUTC(),
                        name -> "test-password"));
    }

    private EgothorServerConfiguration configuration() {
        return new EgothorServerConfiguration(
                temporaryDirectory.resolve("state"), EgothorServerRuntimeMode.DEVELOPMENT,
                8081, "localhost", EgothorAccessControlMode.REQUIRED);
    }
}

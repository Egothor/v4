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

package org.egothor.server.internal.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.internal.bootstrap.ServerStateBootstrapService;
import org.egothor.server.internal.cli.ServerCommandLineParser;
import org.egothor.server.internal.config.ServerConfigurationLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Verifies browser administrator provisioning against the encrypted keyring. */
final class LocalBrowserAdminBootstrapServiceTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void createAddsAdministratorAndRejectsDuplicate() {
        final EgothorServerConfiguration configuration = configuration();
        new ServerStateBootstrapService(Clock.systemUTC(), new SecureRandom(), name -> "test-password")
                .initialize(configuration, input("test-token-suffix\n"));
        final LocalBrowserAdminBootstrapService service = new LocalBrowserAdminBootstrapService(
                Clock.systemUTC(), new SecureRandom(), name -> "test-password");
        assertEquals("admin", service.create(configuration, "admin", input("correct horse battery staple\n"))
                .username());
        assertThrows(IdentityRepositoryFormatException.class,
                () -> service.create(configuration, "../bad", input("correct horse battery staple\n")));
        assertThrows(IllegalStateException.class,
                () -> service.create(configuration, "admin", input("correct horse battery staple\n")));
    }

    @Test
    void createUserAttachesCredentialWithoutGrantingAdminRole() {
        final EgothorServerConfiguration configuration = configuration();
        new ServerStateBootstrapService(Clock.systemUTC(), new SecureRandom(), name -> "test-password")
                .initialize(configuration, input("test-token-suffix\n"));
        final FileIdentityRepository repository = new FileIdentityRepository(configuration.serverRoot());
        final String subjectId = "sub-00000000-0000-0000-0000-000000000101";
        repository.createSubject(new IdentitySubjectRecord(
                subjectId, true, "Demo reader", "Demo reader account", "default", "PUBLIC", 0,
                List.of(), "LOW", 0, List.of(), List.of(), List.of(), null, Map.of()));
        final LocalBrowserAdminBootstrapService service = new LocalBrowserAdminBootstrapService(
                Clock.systemUTC(), new SecureRandom(), name -> "test-password");

        final LocalBrowserAdminBootstrapService.LocalBrowserAdminBootstrapResult result = service.createUser(
                configuration, subjectId, "reader", input("correct horse battery staple\n"));

        assertEquals(subjectId, result.subjectId());
        assertEquals("reader", result.username());
        assertTrue(repository.load().subject(subjectId).roleIds().isEmpty());
        assertThrows(IllegalStateException.class,
                () -> service.createUser(configuration, subjectId, "reader-again",
                        input("correct horse battery staple\n")));
        repository.disableLocalPasswordCredential(result.credentialId());
        assertThrows(IllegalStateException.class,
                () -> service.createUser(configuration, subjectId, "reader-after-disable",
                        input("correct horse battery staple\n")));
        assertThrows(IllegalStateException.class,
                () -> service.createUser(configuration, "sub-00000000-0000-0000-0000-000000000102", "missing",
                        input("correct horse battery staple\n")));
        final String rootSubjectId = repository.load().subjects().stream()
                .filter(subject -> subject.roleIds().contains("root-admin"))
                .findFirst().orElseThrow().subjectId();
        assertThrows(IllegalStateException.class,
                () -> service.createUser(configuration, rootSubjectId, "admin-again",
                        input("correct horse battery staple\n")));
    }

    private EgothorServerConfiguration configuration() {
        return new ServerConfigurationLoader().load(new ServerCommandLineParser().parse(new String[] {
                "--server-root", temporaryDirectory.resolve("state").toString(),
                "--runtime-mode", "DEVELOPMENT", "--access-mode", "DEVELOPMENT_INSECURE"
        }));
    }

    private static ByteArrayInputStream input(final String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}

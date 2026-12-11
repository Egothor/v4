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

package org.egothor.server.internal.documentserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadiness;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadinessReport;
import org.egothor.server.configuration.EgothorDocumentServerVerificationExportConfiguration;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyStatus;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.secrets.ZeroEchoSecretProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class DocumentServerVerificationMaterialExportServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-07T12:00:00Z"), ZoneOffset.UTC);
    private static final String KEY_ID = DocumentServerTokenIssuerService.DEFAULT_KEY_ID;

    @TempDir
    private Path temporaryDirectory;

    @Test
    void configuredExportWritesPublicDescriptorAcceptedByReadinessFacade() throws Exception {
        final Fixture fixture = fixture();
        final Path exportPath = temporaryDirectory.resolve("public-verification-material.json");
        final DocumentServerVerificationMaterialExportService service =
                fixture.exportService(exportPath);

        service.exportConfigured();

        final String descriptor = Files.readString(exportPath, StandardCharsets.UTF_8);
        assertTrue(descriptor.contains("\"source\":\"SERVER_EXPORTED\""));
        assertTrue(descriptor.contains("\"kid\":\"" + KEY_ID + "\""));
        assertFalse(descriptor.contains("privateKey"));
        assertFalse(descriptor.contains("seed"));
        assertFalse(descriptor.contains("secret"));
        assertFalse(descriptor.contains("bearer"));
        assertFalse(descriptor.contains("tokenValue"));
        try (DocumentServerVerificationReadiness readiness = DocumentServerVerificationReadiness.fixedDescriptor(
                descriptor,
                DocumentServerVerificationMaterialSourceKind.SERVER_EXPORTED,
                DocumentServerTokenIssuerService.DEFAULT_ISSUER,
                DocumentServerTokenIssuerService.DEFAULT_AUDIENCE,
                CLOCK)) {
            final DocumentServerVerificationReadinessReport report = readiness.probe();
            assertTrue(report.ready());
            assertEquals(KEY_ID, report.keyId());
        }
    }

    @Test
    void configuredExportLeavesNoSameDirectoryTemporaryFileAfterSuccess() throws Exception {
        final Fixture fixture = fixture();
        final Path exportPath = temporaryDirectory.resolve("public-verification-material.json");

        fixture.exportService(exportPath).exportConfigured();

        try (java.util.stream.Stream<Path> children = Files.list(temporaryDirectory)) {
            assertFalse(children
                    .map(path -> path.getFileName().toString())
                    .anyMatch(name -> name.endsWith(".tmp")));
        }
    }

    @Test
    void configuredExportFailsClosedWhenParentIsUnavailable() {
        final Fixture fixture = fixture();
        final Path exportPath = temporaryDirectory.resolve("missing-parent").resolve("material.json");

        assertThrows(IllegalStateException.class, () -> fixture.exportService(exportPath).exportConfigured());
        assertFalse(Files.exists(exportPath));
    }

    private Fixture fixture() {
        final ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(
                temporaryDirectory.resolve("zeroecho.keyring"), "test-password".toCharArray());
        final DocumentServerTokenSigningKeyService signingKeyService = new DocumentServerTokenSigningKeyService(provider);
        final DocumentServerTokenSigningKeyResult generated = signingKeyService.generateProviderOwned(
                DocumentServerTokenSigningKeyService.KEY_PURPOSE,
                KEY_ID);
        assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS, generated.status());
        return new Fixture(signingKeyService);
    }

    private static IdentityRepositorySnapshot snapshot() {
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111",
                7L,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private record Fixture(DocumentServerTokenSigningKeyService signingKeyService) {

        DocumentServerVerificationMaterialExportService exportService(final Path exportPath) {
            return new DocumentServerVerificationMaterialExportService(
                    EgothorDocumentServerVerificationExportConfiguration.configured(exportPath),
                    signingKeyService,
                    DocumentServerVerificationMaterialExportServiceTest::snapshot,
                    CLOCK);
        }
    }
}

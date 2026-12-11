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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class DocumentServerSupportabilitySummaryTest {

    private static final String POLICY_FINGERPRINT =
            "sha256:0000000000000000000000000000000000000000000000000000000000000000";

    @TempDir
    private Path temporaryDirectory;

    @Test
    void disabledSourceKeyRoutesReportClosedStatesWithoutPaths() {
        final Path materialPath = temporaryDirectory.resolve("verification-material.json").toAbsolutePath();
        final EgothorDocumentServerConfiguration configuration = configurationWithoutSourceKeyRoutes(materialPath);

        final DocumentServerSupportabilitySummary summary = DocumentServerSupportabilitySummary.from(configuration);
        final String text = summary.safeSummary();

        assertEquals(
                DocumentServerSupportabilitySummary.DiagnosticState.CONFIGURED_REDACTED,
                summary.verificationMaterialPathState());
        assertEquals(DocumentServerSupportabilitySummary.DiagnosticState.DISABLED, summary.sourceKeyRouteState());
        assertEquals(
                DocumentServerSupportabilitySummary.DiagnosticState.NOT_CONFIGURED,
                summary.sourceKeyStorageRootState());
        assertEquals(
                DocumentServerSupportabilitySummary.DiagnosticState.NOT_CONFIGURED,
                summary.sourceKeyAuditSinkState());
        assertEquals(
                DocumentServerSupportabilitySummary.DiagnosticState.ROUTE_NOT_EXPOSED,
                summary.cleanupMaintenanceRouteState());
        assertEquals(DocumentServerSupportabilitySummary.DiagnosticState.DEFERRED, summary.supportBundleArchiveState());
        assertTrue(text.contains("sourceKeyRoutes=DISABLED"));
        assertFalse(text.contains(materialPath.toString()));
        assertFalse(text.contains(materialPath.getFileName().toString()));
    }

    @Test
    void enabledSourceKeyRoutesReportRedactedPostureAndBoundedLimits() {
        final Path materialPath = temporaryDirectory.resolve("verification-material.json").toAbsolutePath();
        final Path storageRoot = temporaryDirectory.resolve("source-store-root").toAbsolutePath();
        final Path auditPath = temporaryDirectory.resolve("audit").resolve("document-server.jsonl").toAbsolutePath();
        final EgothorDocumentServerConfiguration configuration =
                configurationWithSourceKeyRoutes(materialPath, storageRoot, auditPath);

        final DocumentServerSupportabilitySummary summary = DocumentServerSupportabilitySummary.from(configuration);
        final String text = summary.safeSummary();

        assertEquals(DocumentServerSupportabilitySummary.DiagnosticState.ENABLED, summary.sourceKeyRouteState());
        assertEquals(
                DocumentServerSupportabilitySummary.DiagnosticState.CONFIGURED_REDACTED,
                summary.sourceKeyStorageRootState());
        assertEquals(
                DocumentServerSupportabilitySummary.DiagnosticState.CONFIGURED_REDACTED,
                summary.sourceKeyAuditSinkState());
        assertEquals(DocumentServerSupportabilitySummary.DiagnosticState.BOUNDED, summary.sourceKeyRuntimeLimitState());
        assertEquals(65_536, summary.maxPayloadBytes());
        assertEquals(64, summary.maxVersionCount());
        assertEquals(16, summary.maxSnippetTokenCount());
        assertTrue(text.contains("sourceKeyRoutes=ENABLED"));
        assertTrue(text.contains("maxPayloadBytes=65536"));
        assertFalse(text.contains(materialPath.toString()));
        assertFalse(text.contains(storageRoot.toString()));
        assertFalse(text.contains(auditPath.toString()));
        assertFalse(text.contains(materialPath.getFileName().toString()));
        assertFalse(text.contains(storageRoot.getFileName().toString()));
        assertFalse(text.contains(auditPath.getFileName().toString()));
    }

    private static EgothorDocumentServerConfiguration configurationWithoutSourceKeyRoutes(final Path materialPath) {
        return new EgothorDocumentServerConfiguration(
                EgothorDocumentServerConfiguration.DEFAULT_BIND_HOST,
                EgothorDocumentServerConfiguration.DEFAULT_PORT,
                verificationPolicy(materialPath));
    }

    private static EgothorDocumentServerConfiguration configurationWithSourceKeyRoutes(
            final Path materialPath,
            final Path storageRoot,
            final Path auditPath) {
        return new EgothorDocumentServerConfiguration(
                EgothorDocumentServerConfiguration.DEFAULT_BIND_HOST,
                EgothorDocumentServerConfiguration.DEFAULT_PORT,
                verificationPolicy(materialPath),
                EgothorDocumentServerSourceKeyRoutesConfiguration.enabled(
                        new DocumentServerSourceKeyRuntime.Configuration(
                                storageRoot,
                                DocumentServerSourceKeyRuntime.DEFAULT_DOCUMENT_STORE_DOMAIN,
                                POLICY_FINGERPRINT,
                                65_536,
                                64,
                                16,
                                0,
                                List.of(),
                                0),
                        auditPath));
    }

    private static org.egothor.documentstore.kappa.DocumentServerVerificationPolicy verificationPolicy(
            final Path materialPath) {
        return EgothorDocumentServerConfiguration.verificationPolicy(
                materialPath,
                DocumentServerVerificationMaterialSourceKind.SERVER_EXPORTED,
                "egothor-server",
                "egothor-document-server",
                true,
                3,
                Duration.ofMillis(1L),
                Duration.ofMillis(2L));
    }
}

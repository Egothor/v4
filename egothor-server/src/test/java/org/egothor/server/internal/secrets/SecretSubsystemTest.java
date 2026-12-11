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

package org.egothor.server.internal.secrets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.attribute.GroupPrincipal;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.catalog.CatalogOfflineReason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for T5 key-reference parsing, providers, verification, redaction, and offline mapping.
 */
final class SecretSubsystemTest {

    @TempDir
    private Path temporaryDirectory;

    /**
     * Verifies supported reference schemes parse and redact safely.
     */
    @Test
    void keyReferenceParsesSupportedKindsAndRedacts() {
        assertEquals(KeyReferenceKind.ENVIRONMENT, KeyReference.parse("env:EGOTHOR_TERM_HASH_KEY").kind());
        assertEquals(KeyReferenceKind.LOCAL_FILE, KeyReference.parse("file:/etc/egothor/key").kind());
        assertEquals(KeyReferenceKind.KMS, KeyReference.parse("kms:prod/egothor/finance").kind());
        assertEquals(KeyReferenceKind.ZEROECHO, KeyReference.parse("zeroecho:finance-confidential").kind());
        assertEquals(KeyReferenceKind.TEST_IN_MEMORY, KeyReference.parse("memory:test-key").kind());
        assertEquals(KeyReferenceKind.UNAVAILABLE, KeyReference.parse("unavailable:finance-confidential").kind());

        final KeyReference reference = KeyReference.parse("file:/etc/egothor/keys/term-hash.key");

        assertEquals("file:<redacted>", reference.toString());
        assertEquals("file:<redacted>", reference.redactedDisplay());
        assertFalse(reference.toString().contains("/etc/egothor"));
    }

    /**
     * Verifies unsafe references are rejected.
     */
    @Test
    void keyReferenceRejectsUnsafeInput() {
        assertThrows(SecretProviderException.class, () -> KeyReference.parse(""));
        assertThrows(SecretProviderException.class, () -> KeyReference.parse("env:BAD\nNAME"));
        assertThrows(SecretProviderException.class, () -> KeyReference.parse("raw:secret"));
        assertThrows(SecretProviderException.class, () -> KeyReference.parse("literal:secret"));
        assertThrows(SecretProviderException.class, () -> KeyReference.parse("base64:c2VjcmV0"));
        assertThrows(SecretProviderException.class, () -> KeyReference.parse("hex:736563726574"));
        assertThrows(SecretProviderException.class, () -> KeyReference.parse("env:" + "A".repeat(600)));
    }

    /**
     * Verifies deterministic explicit registry behavior.
     */
    @Test
    void providerRegistryRejectsDuplicatesAndUnsupportedKinds() {
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(new UnavailableSecretProvider());

        assertThrows(SecretProviderException.class, () -> registry.register(new UnavailableSecretProvider()));
        assertThrows(SecretProviderException.class, () -> registry.provider(KeyReferenceKind.KMS));
    }

    /**
     * Verifies production-facing defaults do not include the test-in-memory provider.
     */
    @Test
    void defaultRegistryDoesNotResolveTestInMemoryReferences() {
        final SecretResolutionService service = new SecretResolutionService(SecretProviderRegistry.defaults(name -> null));

        try (KeyAvailability availability = service.resolve(
                "term-key",
                KeyReference.parse("memory:test-key"),
                KeyVerificationRecord.none())) {
            assertEquals(KeyAvailabilityStatus.UNSUPPORTED_PROVIDER, availability.status());
        }
    }

    /**
     * Verifies explicit test defaults can resolve test-in-memory references.
     */
    @Test
    void testDefaultsResolveExplicitTestInMemoryReferences() {
        final SecretProviderRegistry registry = SecretProviderRegistry.testDefaults(
                name -> null,
                Map.of("test-key", "test-secret".getBytes(StandardCharsets.UTF_8)));
        final SecretResolutionService service = new SecretResolutionService(registry);

        try (KeyAvailability availability = service.resolve(
                "term-key",
                KeyReference.parse("memory:test-key"),
                KeyVerificationRecord.none())) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, availability.status());
            assertArrayEquals("test-secret".getBytes(StandardCharsets.UTF_8), availability.secret().copyBytes());
        }
    }

    /**
     * Verifies invalid verification context is rejected before provider resolution.
     */
    @Test
    void invalidKeyReferenceIdRejectedBeforeProviderResolution() {
        final CountingProvider provider = new CountingProvider(WipeableSecret.copyOf(
                "secret".getBytes(StandardCharsets.UTF_8)));
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(provider);
        final SecretResolutionService service = new SecretResolutionService(registry);

        assertThrows(SecretProviderException.class, () -> service.resolve(
                "",
                KeyReference.parse("unavailable:test"),
                KeyVerificationRecord.none()));
        assertEquals(0, provider.resolveCount());
    }

    /**
     * Verifies unexpected verification failures wipe loaded secrets before propagating.
     */
    @Test
    void uncheckedVerificationFailureWipesLoadedSecret() {
        final WipeableSecret secret = WipeableSecret.copyOf("secret".getBytes(StandardCharsets.UTF_8));
        final CountingProvider provider = new CountingProvider(secret);
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(provider);
        final SecretResolutionService service = new SecretResolutionService(
                registry,
                (verification, keyReferenceId, loadedSecret) -> {
                    throw new IllegalArgumentException("synthetic verification failure");
                });

        assertThrows(IllegalArgumentException.class, () -> service.resolve(
                "term-key",
                KeyReference.parse("unavailable:test"),
                KeyVerificationRecord.none()));
        assertTrue(secret.isDestroyed());
        assertEquals(1, provider.resolveCount());
    }

    /**
     * Verifies successful resolution transfers ownership without premature close.
     */
    @Test
    void successfulResolutionTransfersSecretOwnership() {
        final WipeableSecret secret = WipeableSecret.copyOf("secret".getBytes(StandardCharsets.UTF_8));
        final CountingProvider provider = new CountingProvider(secret);
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(provider);
        final SecretResolutionService service = new SecretResolutionService(registry);

        try (KeyAvailability availability = service.resolve(
                "term-key",
                KeyReference.parse("unavailable:test"),
                KeyVerificationRecord.none())) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, availability.status());
            assertFalse(secret.isDestroyed());
        }
        assertTrue(secret.isDestroyed());
    }

    /**
     * Verifies failed verification closes the loaded secret.
     */
    @Test
    void failedVerificationClosesLoadedSecret() {
        final WipeableSecret secret = WipeableSecret.copyOf("wrong-secret".getBytes(StandardCharsets.UTF_8));
        final CountingProvider provider = new CountingProvider(secret);
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(provider);
        final String tag;
        try (WipeableSecret expected = WipeableSecret.copyOf("correct-secret".getBytes(StandardCharsets.UTF_8))) {
            tag = KeyVerificationRecord.hmacConfirmationTag("term-key", expected);
        }
        final SecretResolutionService service = new SecretResolutionService(registry);

        try (KeyAvailability availability = service.resolve(
                "term-key",
                KeyReference.parse("unavailable:test"),
                new KeyVerificationRecord(KeyVerificationMethod.HMAC_CONFIRMATION_TAG, tag))) {
            assertEquals(KeyAvailabilityStatus.INCORRECT, availability.status());
        }
        assertTrue(secret.isDestroyed());
    }

    /**
     * Verifies availability diagnostics are constrained to safe codes.
     */
    @Test
    void availabilityDiagnosticsAreSafeCodes() {
        final KeyAvailability availability = KeyAvailability.unavailable(
                "term-key",
                KeyReference.parse("file:/etc/egothor/keys/term-hash.key"),
                KeyAvailabilityStatus.INVALID_REFERENCE,
                KeyAvailabilityDiagnostic.INVALID_REFERENCE);

        assertEquals(KeyAvailabilityDiagnostic.INVALID_REFERENCE, availability.diagnostic());
        assertFalse(availability.toString().contains("/etc/egothor"));
    }

    /**
     * Verifies the environment provider through a testable abstraction.
     */
    @Test
    void environmentProviderReadsAndReportsUnavailable() {
        final EnvironmentSecretProvider provider =
                new EnvironmentSecretProvider(name -> "EGOTHOR_TERM_HASH_KEY".equals(name) ? "env-secret" : null);

        try (KeyAvailability available = provider.resolve(
                "term-key",
                KeyReference.parse("env:EGOTHOR_TERM_HASH_KEY"));
                KeyAvailability unavailable = provider.resolve(
                        "term-key",
                        KeyReference.parse("env:MISSING_KEY"))) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, available.status());
            assertArrayEquals("env-secret".getBytes(StandardCharsets.UTF_8), available.secret().copyBytes());
            assertEquals(KeyAvailabilityStatus.UNAVAILABLE, unavailable.status());
        }
    }

    /**
     * Verifies local file provider success and fail-closed cases.
     */
    @Test
    void localFileProviderReadsValidSecretAndRejectsInvalidFiles() throws IOException {
        final Path secretFile = temporaryDirectory.resolve("term.key");
        Files.writeString(secretFile, " file-secret \n", StandardCharsets.UTF_8);
        final LocalFileSecretProvider provider = new LocalFileSecretProvider();

        try (KeyAvailability available =
                provider.resolve("term-key", KeyReference.parse("file:" + secretFile))) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, available.status());
            assertArrayEquals("file-secret".getBytes(StandardCharsets.UTF_8), available.secret().copyBytes());
        }

        final KeyAvailability missing = provider.resolve(
                "term-key",
                KeyReference.parse("file:" + temporaryDirectory.resolve("missing.key")));
        final KeyAvailability directory = provider.resolve("term-key", KeyReference.parse("file:" + temporaryDirectory));
        final Path empty = temporaryDirectory.resolve("empty.key");
        Files.writeString(empty, "", StandardCharsets.UTF_8);
        final KeyAvailability emptyResult = provider.resolve("term-key", KeyReference.parse("file:" + empty));
        final Path oversized = temporaryDirectory.resolve("oversized.key");
        Files.write(oversized, new byte[(int) LocalFileSecretProvider.MAX_SECRET_FILE_BYTES + 1]);
        final KeyAvailability oversizedResult = provider.resolve("term-key", KeyReference.parse("file:" + oversized));

        assertEquals(KeyAvailabilityStatus.UNAVAILABLE, missing.status());
        assertEquals(KeyAvailabilityStatus.UNAVAILABLE, directory.status());
        assertEquals(KeyAvailabilityStatus.UNAVAILABLE, emptyResult.status());
        assertEquals(KeyAvailabilityStatus.INVALID_REFERENCE, oversizedResult.status());
        assertFalse(oversizedResult.toString().contains(oversized.toString()));
    }

    /**
     * Verifies successful monitored import deletes the source before invoking the provider.
     */
    @Test
    void monitoredImportDeletesSourceBeforeProviderImport() throws IOException {
        assumeTrue(supportsSecurePosixImport(temporaryDirectory));
        final Path importDirectory = createImportDirectory("success-imports");
        final Path importFile = writeImportFile(importDirectory, "term-key.bin", "import-secret");
        final DeletionOrderImportProvider provider = new DeletionOrderImportProvider(importFile, false);
        final MonitoredKeyImportService service = new MonitoredKeyImportService(importDirectory, 1024L);

        final MonitoredKeyImportResult result =
                service.importFile("term-key.bin", provider, "term-key", "AES-256");

        assertEquals(MonitoredKeyImportStatus.SUCCESS, result.status());
        assertEquals(MonitoredKeyImportDiagnostic.SUCCESS, result.diagnostic());
        assertEquals(1, provider.importCalls());
        assertTrue(provider.sourceMissingAtImport());
        assertFalse(Files.exists(importFile));
        assertFalse(result.toString().contains("import-secret"));
    }

    /**
     * Verifies filename-only validation rejects unsafe request values before provider import.
     */
    @Test
    void monitoredImportRejectsUnsafeFilenamesBeforeProviderImport() throws IOException {
        final Path importDirectory = createImportDirectory("filename-imports");
        final DeletionOrderImportProvider provider =
                new DeletionOrderImportProvider(importDirectory.resolve("unused.bin"), false);
        final MonitoredKeyImportService service = new MonitoredKeyImportService(importDirectory, 1024L);

        assertThrows(SecretProviderException.class,
                () -> service.importFile(importDirectory.resolve("term-key.bin").toString(), provider, "key", "AES"));
        assertThrows(SecretProviderException.class,
                () -> service.importFile("nested/term-key.bin", provider, "key", "AES"));
        assertThrows(SecretProviderException.class,
                () -> service.importFile("nested\\term-key.bin", provider, "key", "AES"));
        assertThrows(SecretProviderException.class,
                () -> service.importFile("..", provider, "key", "AES"));
        assertThrows(SecretProviderException.class,
                () -> service.importFile("term..key.bin", provider, "key", "AES"));
        assertEquals(0, provider.importCalls());
    }

    /**
     * Verifies symlink and non-regular import candidates are rejected.
     */
    @Test
    void monitoredImportRejectsSymlinkAndNonRegularCandidates() throws IOException {
        assumeTrue(supportsSecurePosixImport(temporaryDirectory));
        final Path importDirectory = createImportDirectory("type-imports");
        final Path target = writeImportFile(importDirectory, "target.bin", "import-secret");
        final Path symlink = importDirectory.resolve("link.bin");
        try {
            Files.createSymbolicLink(symlink, target.getFileName());
        } catch (final UnsupportedOperationException | IOException exception) {
            assumeTrue(false, "Symbolic links are unavailable in this test environment.");
        }
        final Path nestedDirectory = importDirectory.resolve("nested.bin");
        Files.createDirectory(nestedDirectory);
        setOwnerOnlyDirectoryPermissions(nestedDirectory);
        final DeletionOrderImportProvider provider = new DeletionOrderImportProvider(target, false);
        final MonitoredKeyImportService service = new MonitoredKeyImportService(importDirectory, 1024L);

        final MonitoredKeyImportResult symlinkResult =
                service.importFile("link.bin", provider, "key-link", "AES-256");
        final MonitoredKeyImportResult directoryResult =
                service.importFile("nested.bin", provider, "key-directory", "AES-256");

        assertEquals(MonitoredKeyImportStatus.REJECTED, symlinkResult.status());
        assertEquals(MonitoredKeyImportDiagnostic.IMPORT_FILE_SYMLINK_REJECTED, symlinkResult.diagnostic());
        assertEquals(MonitoredKeyImportStatus.REJECTED, directoryResult.status());
        assertEquals(MonitoredKeyImportDiagnostic.IMPORT_FILE_NOT_REGULAR, directoryResult.diagnostic());
        assertEquals(0, provider.importCalls());
    }

    /**
     * Verifies size and permission controls reject files before provider import.
     */
    @Test
    void monitoredImportRejectsOversizedAndOverpermissiveFiles() throws IOException {
        assumeTrue(supportsSecurePosixImport(temporaryDirectory));
        final Path importDirectory = createImportDirectory("control-imports");
        final Path oversized = importDirectory.resolve("oversized.bin");
        Files.write(oversized, new byte[] {1, 2, 3, 4, 5});
        setOwnerOnlyFilePermissions(oversized);
        final Path overpermissive = importDirectory.resolve("public.bin");
        Files.writeString(overpermissive, "import-secret", StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(overpermissive, Set.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.GROUP_READ));
        final DeletionOrderImportProvider provider = new DeletionOrderImportProvider(oversized, false);
        final MonitoredKeyImportService sizeLimitedService = new MonitoredKeyImportService(importDirectory, 4L);
        final MonitoredKeyImportService permissionService = new MonitoredKeyImportService(importDirectory, 1024L);

        final MonitoredKeyImportResult oversizedResult =
                sizeLimitedService.importFile("oversized.bin", provider, "key-oversized", "AES-256");
        final MonitoredKeyImportResult permissionResult =
                permissionService.importFile("public.bin", provider, "key-public", "AES-256");

        assertEquals(MonitoredKeyImportStatus.REJECTED, oversizedResult.status());
        assertEquals(MonitoredKeyImportDiagnostic.IMPORT_FILE_TOO_LARGE, oversizedResult.diagnostic());
        assertEquals(MonitoredKeyImportStatus.REJECTED, permissionResult.status());
        assertEquals(MonitoredKeyImportDiagnostic.IMPORT_FILE_PERMISSION_REJECTED, permissionResult.diagnostic());
        assertEquals(0, provider.importCalls());
    }

    /**
     * Verifies ownership policy rejects a mismatched import directory and file group when testable.
     */
    @Test
    void monitoredImportRejectsOwnerOrGroupMismatchWhenTestable() throws IOException {
        assumeTrue(supportsSecurePosixImport(temporaryDirectory));
        final Path importDirectory = createImportDirectory("owner-imports");
        final Path importFile = writeImportFile(importDirectory, "owner.bin", "import-secret");
        assumeTrue(trySetDifferentCommonGroup(importDirectory, importFile),
                "No alternate group can be set in this test environment.");
        final DeletionOrderImportProvider provider = new DeletionOrderImportProvider(importFile, false);
        final MonitoredKeyImportService service = new MonitoredKeyImportService(importDirectory, 1024L);

        final MonitoredKeyImportResult result = service.importFile("owner.bin", provider, "owner-key", "AES-256");

        assertEquals(MonitoredKeyImportStatus.REJECTED, result.status());
        assertEquals(MonitoredKeyImportDiagnostic.IMPORT_FILE_OWNER_REJECTED, result.diagnostic());
        assertEquals(0, provider.importCalls());
    }

    /**
     * Verifies a delete failure after read prevents provider import.
     */
    @Test
    void monitoredImportDeleteFailurePreventsProviderImport() throws IOException {
        assumeTrue(supportsSecurePosixImport(temporaryDirectory));
        final Path importDirectory = createImportDirectory("delete-failure-imports");
        final Path importFile = writeImportFile(importDirectory, "delete-fails.bin", "import-secret");
        final DeletionOrderImportProvider provider = new DeletionOrderImportProvider(importFile, false);
        final MonitoredKeyImportService service = new MonitoredKeyImportService(importDirectory, 1024L);

        Files.setPosixFilePermissions(importDirectory, Set.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_EXECUTE));
        try {
            final MonitoredKeyImportResult result =
                    service.importFile("delete-fails.bin", provider, "delete-key", "AES-256");

            assumeTrue(result.diagnostic() == MonitoredKeyImportDiagnostic.IMPORT_FILE_DELETE_FAILED,
                    "This platform/user can delete from an owner-read-execute directory.");
            assertEquals(MonitoredKeyImportStatus.FAILED, result.status());
            assertEquals(0, provider.importCalls());
            assertTrue(Files.exists(importFile));
        } finally {
            setOwnerOnlyDirectoryPermissions(importDirectory);
        }
    }

    /**
     * Verifies provider failure after deletion leaves no source file and returns no success status.
     */
    @Test
    void monitoredImportProviderFailureDeletesSourceButDoesNotSucceed() throws IOException {
        assumeTrue(supportsSecurePosixImport(temporaryDirectory));
        final Path importDirectory = createImportDirectory("provider-failure-imports");
        final Path importFile = writeImportFile(importDirectory, "provider-fails.bin", "import-secret");
        final DeletionOrderImportProvider provider = new DeletionOrderImportProvider(importFile, true);
        final MonitoredKeyImportService service = new MonitoredKeyImportService(importDirectory, 1024L);

        final MonitoredKeyImportResult result =
                service.importFile("provider-fails.bin", provider, "provider-key", "AES-256");

        assertEquals(MonitoredKeyImportStatus.FAILED, result.status());
        assertEquals(MonitoredKeyImportDiagnostic.PROVIDER_IMPORT_FAILED, result.diagnostic());
        assertEquals(1, provider.importCalls());
        assertTrue(provider.sourceMissingAtImport());
        assertFalse(Files.exists(importFile));
        assertNull(result.lifecycleResult());
        assertFalse(result.toString().contains("import-secret"));
    }

    /**
     * Verifies test, unavailable, KMS, and ZeroEcho provider boundaries.
     */
    @Test
    void testUnavailableAndUnsupportedProvidersReturnExpectedStatuses() {
        final Map<String, byte[]> secrets = Map.of("test-key", "test-secret".getBytes(StandardCharsets.UTF_8));
        final TestInMemorySecretProvider memory = new TestInMemorySecretProvider(secrets);
        final UnavailableSecretProvider unavailable = new UnavailableSecretProvider();
        final UnsupportedSecretProvider kms = new UnsupportedSecretProvider(KeyReferenceKind.KMS);
        final UnsupportedSecretProvider zeroecho = new UnsupportedSecretProvider(KeyReferenceKind.ZEROECHO);

        try (KeyAvailability memoryResult =
                memory.resolve("term-key", KeyReference.parse("memory:test-key"))) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, memoryResult.status());
            assertArrayEquals("test-secret".getBytes(StandardCharsets.UTF_8), memoryResult.secret().copyBytes());
        }
        assertEquals(KeyAvailabilityStatus.UNAVAILABLE,
                unavailable.resolve("term-key", KeyReference.parse("unavailable:finance")).status());
        assertEquals(KeyAvailabilityStatus.UNSUPPORTED_PROVIDER,
                kms.resolve("term-key", KeyReference.parse("kms:prod/finance")).status());
        assertEquals(KeyAvailabilityStatus.UNSUPPORTED_PROVIDER,
                zeroecho.resolve("term-key", KeyReference.parse("zeroecho:finance")).status());
    }

    /**
     * Verifies production ZeroEcho provider discovery and stateful keyring-backed lifecycle behavior.
     */
    @Test
    void zeroEchoProviderLifecyclePersistsAndRedacts() {
        final Path keyringPath = temporaryDirectory.resolve("zeroecho").resolve("keyring.txt");
        final ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(
                keyringPath, "test-password".toCharArray());
        final SecretProviderRegistry registry = SecretProviderRegistry.defaults(
                name -> "test-password", keyringPath);
        final SecretLifecycleCapabilities capabilities = provider.lifecycleCapabilities();

        final SecretLifecycleResult generated = provider.generate("zero-generated", "AES-256");
        final SecretLifecycleResult generatedDescription =
                provider.describe("zero-generated", KeyReference.parse("zeroecho:zero-generated"));
        final SecretLifecycleResult unsupportedGeneration = provider.generate("zero-unsupported", "RSA");
        final byte[] importedBytes = new byte[32];
        Arrays.fill(importedBytes, (byte) 7);
        final SecretLifecycleResult imported;
        try (WipeableSecret importedSecret = WipeableSecret.copyOf(importedBytes)) {
            Arrays.fill(importedBytes, (byte) 0);
            imported = provider.importSecret("zero-imported", "AES-256", importedSecret);
        }
        final SecretLifecycleResult mismatchedImport;
        try (WipeableSecret mismatchedSecret = WipeableSecret.copyOf(new byte[32])) {
            mismatchedImport = provider.importSecret("zero-mismatch", "AES-128", mismatchedSecret);
        }
        final KeyAvailability importedAvailability =
                provider.resolve("zero-imported", KeyReference.parse("zeroecho:zero-imported"));
        final byte[] resolvedImportedBytes = importedAvailability.secret().copyBytes();
        final SecretLifecycleResult deleted =
                provider.delete("zero-generated", KeyReference.parse("zeroecho:zero-generated"));
        final SecretLifecycleResult deletedDescription =
                provider.describe("zero-generated", KeyReference.parse("zeroecho:zero-generated"));
        final KeyAvailability deletedAvailability =
                provider.resolve("zero-generated", KeyReference.parse("zeroecho:zero-generated"));

        assertTrue(provider.availableAlgorithmIds().contains("AES"));
        assertEquals(KeyReferenceKind.ZEROECHO, registry.provider(KeyReferenceKind.ZEROECHO).kind());
        assertTrue(capabilities.generateSupported());
        assertTrue(capabilities.importSupported());
        assertTrue(capabilities.deleteSupported());
        assertTrue(capabilities.metadataSupported());
        assertFalse(capabilities.disableSupported());
        assertEquals(SecretLifecycleStatus.SUCCESS, generated.status());
        assertEquals("zeroecho:<redacted>", generated.reference().redactedDisplay());
        assertEquals("AES", generated.metadata().get("algorithmId"));
        assertEquals("256", generated.metadata().get("keySizeBits"));
        assertEquals(SecretLifecycleStatus.SUCCESS, generatedDescription.status());
        assertEquals("ACTIVE", generatedDescription.metadata().get("providerState"));
        assertEquals(SecretLifecycleStatus.UNSUPPORTED, unsupportedGeneration.status());
        assertEquals(SecretLifecycleStatus.SUCCESS, imported.status());
        assertEquals(SecretLifecycleStatus.FAILED, mismatchedImport.status());
        assertEquals(KeyAvailabilityStatus.AVAILABLE, importedAvailability.status());
        assertEquals(32, resolvedImportedBytes.length);
        Arrays.fill(resolvedImportedBytes, (byte) 0);
        importedAvailability.close();
        assertEquals(SecretLifecycleStatus.SUCCESS, deleted.status());
        assertEquals(SecretLifecycleStatus.FAILED, deletedDescription.status());
        assertEquals(KeyAvailabilityStatus.UNAVAILABLE, deletedAvailability.status());
        deletedAvailability.close();
        assertFalse(generated.toString().contains(keyringPath.toString()));
        assertFalse(imported.toString().contains("zeroecho/keyring"));
        assertFalse(importedAvailability.toString().contains("BwcH"));
        registry.close();
        provider.close();
    }

    /**
     * Verifies the deterministic test provider has real stateful lifecycle behavior.
     */
    @Test
    void testInMemoryLifecycleTransitionsAreStatefulAndSafe() {
        final TestInMemorySecretProvider provider = new TestInMemorySecretProvider(Map.of());
        final KeyReference generatedReference = KeyReference.parse("memory:generated-key");
        final KeyReference importedReference = KeyReference.parse("memory:imported-key");

        final SecretLifecycleResult generated = provider.generate("generated-key", "AES-256");
        final SecretLifecycleResult generatedDescription = provider.describe("generated-key", generatedReference);
        final SecretLifecycleResult imported;
        try (WipeableSecret importedSecret =
                WipeableSecret.copyOf("imported-secret".getBytes(StandardCharsets.UTF_8))) {
            imported = provider.importSecret("imported-key", "AES-256", importedSecret);
        }
        final SecretLifecycleResult importedDescription = provider.describe("imported-key", importedReference);
        final SecretLifecycleResult disabled = provider.disable("generated-key", generatedReference);
        final SecretLifecycleResult disabledDescription = provider.describe("generated-key", generatedReference);
        final KeyAvailability disabledAvailability = provider.resolve("generated-key", generatedReference);
        final SecretLifecycleResult deleted = provider.delete("imported-key", importedReference);
        final SecretLifecycleResult deletedDescription = provider.describe("imported-key", importedReference);
        final KeyAvailability deletedAvailability = provider.resolve("imported-key", importedReference);
        final UnsupportedSecretProvider unsupported = new UnsupportedSecretProvider(KeyReferenceKind.ZEROECHO);

        assertEquals(SecretLifecycleStatus.SUCCESS, generated.status());
        assertEquals("ACTIVE", generated.metadata().get("providerState"));
        assertEquals(SecretLifecycleStatus.SUCCESS, generatedDescription.status());
        assertEquals("ACTIVE", generatedDescription.metadata().get("providerState"));
        assertEquals(SecretLifecycleStatus.SUCCESS, imported.status());
        assertEquals("ACTIVE", imported.metadata().get("providerState"));
        assertEquals(SecretLifecycleStatus.SUCCESS, importedDescription.status());
        assertEquals("ACTIVE", importedDescription.metadata().get("providerState"));
        assertEquals(SecretLifecycleStatus.SUCCESS, disabled.status());
        assertEquals("DISABLED", disabled.metadata().get("providerState"));
        assertEquals(SecretLifecycleStatus.SUCCESS, disabledDescription.status());
        assertEquals("DISABLED", disabledDescription.metadata().get("providerState"));
        assertEquals(KeyAvailabilityStatus.UNAVAILABLE, disabledAvailability.status());
        assertEquals(SecretLifecycleStatus.SUCCESS, deleted.status());
        assertEquals("DELETED", deleted.metadata().get("providerState"));
        assertEquals(SecretLifecycleStatus.FAILED, deletedDescription.status());
        assertEquals(KeyAvailabilityStatus.UNAVAILABLE, deletedAvailability.status());
        assertEquals(SecretLifecycleStatus.UNSUPPORTED,
                unsupported.generate("zero-key", "AES-256").status());
        try (WipeableSecret unsupportedSecret = WipeableSecret.copyOf(new byte[] {1})) {
            assertEquals(SecretLifecycleStatus.UNSUPPORTED,
                    unsupported.importSecret("zero-key", "AES-256", unsupportedSecret).status());
        }
        assertEquals(SecretLifecycleStatus.UNSUPPORTED,
                unsupported.disable("zero-key", KeyReference.parse("zeroecho:zero-key")).status());
        assertEquals(SecretLifecycleStatus.UNSUPPORTED,
                unsupported.delete("zero-key", KeyReference.parse("zeroecho:zero-key")).status());
        assertEquals(SecretLifecycleStatus.UNSUPPORTED,
                unsupported.describe("zero-key", KeyReference.parse("zeroecho:zero-key")).status());
        assertFalse(generated.toString().contains("imported-secret"));
        assertFalse(disabledAvailability.toString().contains("generated-key:AES-256"));
        assertFalse(deletedAvailability.toString().contains("imported-secret"));
    }

    /**
     * Verifies wipeable secret lifecycle and redaction.
     */
    @Test
    void wipeableSecretCopiesAndDestroysOwnedBytes() {
        final byte[] input = "secret".getBytes(StandardCharsets.UTF_8);
        final WipeableSecret secret = WipeableSecret.copyOf(input);
        Arrays.fill(input, (byte) 0);

        assertArrayEquals("secret".getBytes(StandardCharsets.UTF_8), secret.copyBytes());
        assertFalse(secret.toString().contains("secret"));
        secret.close();
        assertTrue(secret.isDestroyed());
        assertThrows(SecretProviderException.class, secret::copyBytes);
    }

    /**
     * Verifies HMAC confirmation tag behavior and safe failure diagnostics.
     */
    @Test
    void hmacConfirmationTagVerifiesMatchingSecretAndRejectsWrongSecret() {
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(new TestInMemorySecretProvider(Map.of(
                "good", "correct-secret".getBytes(StandardCharsets.UTF_8),
                "bad", "wrong-secret".getBytes(StandardCharsets.UTF_8))));
        final SecretResolutionService service = new SecretResolutionService(registry);
        final String tag;
        try (WipeableSecret expectedSecret =
                WipeableSecret.copyOf("correct-secret".getBytes(StandardCharsets.UTF_8))) {
            tag = KeyVerificationRecord.hmacConfirmationTag("term-key", expectedSecret);
        }
        final KeyVerificationRecord verification = new KeyVerificationRecord(
                KeyVerificationMethod.HMAC_CONFIRMATION_TAG,
                tag);

        try (KeyAvailability available =
                service.resolve("term-key", KeyReference.parse("memory:good"), verification);
                KeyAvailability incorrect =
                        service.resolve("term-key", KeyReference.parse("memory:bad"), verification)) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, available.status());
            assertEquals(KeyAvailabilityStatus.INCORRECT, incorrect.status());
            assertFalse(incorrect.toString().contains(tag));
            assertFalse(verification.toString().contains(tag));
            assertTrue(verification.toString().contains("value=<redacted>"));
        }
    }

    /**
     * Verifies NONE and unsupported verification boundaries.
     */
    @Test
    void noneAndUnsupportedVerificationMethodsHaveNarrowStatuses() {
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(new TestInMemorySecretProvider(Map.of(
                "test-key",
                "secret".getBytes(StandardCharsets.UTF_8))));
        final SecretResolutionService service = new SecretResolutionService(registry);

        try (KeyAvailability none = service.resolve(
                "term-key",
                KeyReference.parse("memory:test-key"),
                KeyVerificationRecord.none());
                KeyAvailability unsupported = service.resolve(
                        "term-key",
                        KeyReference.parse("memory:test-key"),
                        new KeyVerificationRecord(KeyVerificationMethod.PROVIDER_ASSERTED_KEY_ID, "provider-key"))) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, none.status());
            assertEquals(KeyAvailabilityStatus.VERIFICATION_UNSUPPORTED, unsupported.status());
        }
    }

    /**
     * Verifies offline reason mapping for later catalog state handling.
     */
    @Test
    void availabilityStatusesMapToOfflineReasons() {
        assertEquals(CatalogOfflineReason.KEY_UNAVAILABLE,
                SecretAvailabilityMapper.toOfflineReason(KeyAvailabilityStatus.UNAVAILABLE));
        assertEquals(CatalogOfflineReason.KEY_INCORRECT,
                SecretAvailabilityMapper.toOfflineReason(KeyAvailabilityStatus.INCORRECT));
        assertEquals(CatalogOfflineReason.CONFIGURATION_MISMATCH,
                SecretAvailabilityMapper.toOfflineReason(KeyAvailabilityStatus.INVALID_REFERENCE));
        assertEquals(CatalogOfflineReason.UNSUPPORTED_DERIVATION,
                SecretAvailabilityMapper.toOfflineReason(KeyAvailabilityStatus.UNSUPPORTED_PROVIDER));
        assertEquals(null, SecretAvailabilityMapper.toOfflineReason(KeyAvailabilityStatus.AVAILABLE));
    }

    private Path createImportDirectory(final String name) throws IOException {
        final Path directory = temporaryDirectory.resolve(name);
        Files.createDirectory(directory);
        setOwnerOnlyDirectoryPermissions(directory);
        return directory;
    }

    private static Path writeImportFile(
            final Path importDirectory,
            final String filename,
            final String content) throws IOException {
        final Path file = importDirectory.resolve(filename);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        setOwnerOnlyFilePermissions(file);
        return file;
    }

    private static void setOwnerOnlyDirectoryPermissions(final Path directory) throws IOException {
        if (Files.getFileAttributeView(directory, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            Files.setPosixFilePermissions(directory, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE));
        }
    }

    private static void setOwnerOnlyFilePermissions(final Path file) throws IOException {
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            Files.setPosixFilePermissions(file, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE));
        }
    }

    private static boolean supportsSecurePosixImport(final Path directory) throws IOException {
        if (Files.getFileAttributeView(directory, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) == null) {
            return false;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            return stream instanceof SecureDirectoryStream<Path>;
        }
    }

    private static boolean trySetDifferentCommonGroup(final Path importDirectory, final Path importFile)
            throws IOException {
        final PosixFileAttributeView directoryView =
                Files.getFileAttributeView(importDirectory, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        final PosixFileAttributeView fileView =
                Files.getFileAttributeView(importFile, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (directoryView == null || fileView == null) {
            return false;
        }
        final GroupPrincipal original = directoryView.readAttributes().group();
        final String[] candidates = {"root", "nogroup", "nobody", "daemon", "staff", "users"};
        for (final String candidate : candidates) {
            final GroupPrincipal group;
            try {
                group = importDirectory.getFileSystem()
                        .getUserPrincipalLookupService()
                        .lookupPrincipalByGroupName(candidate);
            } catch (final IOException exception) {
                continue;
            }
            if (original.equals(group)) {
                continue;
            }
            try {
                directoryView.setGroup(group);
                return true;
            } catch (final IOException | SecurityException exception) {
                continue;
            }
        }
        return false;
    }

    private static final class DeletionOrderImportProvider implements SecretProvider {

        private final Path sourcePath;
        private final boolean failImport;
        private int importCalls;
        private boolean sourceMissingAtImport;

        DeletionOrderImportProvider(final Path sourcePath, final boolean failImport) {
            this.sourcePath = sourcePath;
            this.failImport = failImport;
        }

        @Override
        public KeyReferenceKind kind() {
            return KeyReferenceKind.TEST_IN_MEMORY;
        }

        @Override
        public KeyAvailability resolve(final String keyReferenceId, final KeyReference reference) {
            throw new UnsupportedOperationException("Deletion-order provider does not resolve keys.");
        }

        @Override
        public SecretLifecycleResult importSecret(
                final String keyReferenceId,
                final String algorithmId,
                final WipeableSecret secret) {
            importCalls++;
            sourceMissingAtImport = !Files.exists(sourcePath);
            final byte[] copy = secret.copyBytes();
            try {
                if (failImport) {
                    throw new SecretProviderException("Synthetic provider import failure.");
                }
                return SecretLifecycleResult.success(
                        keyReferenceId,
                        KeyReference.parse("memory:" + keyReferenceId),
                        Map.of("algorithmId", algorithmId, "providerState", "IMPORTED"));
            } finally {
                Arrays.fill(copy, (byte) 0);
            }
        }

        int importCalls() {
            return importCalls;
        }

        boolean sourceMissingAtImport() {
            return sourceMissingAtImport;
        }
    }

    private static final class CountingProvider implements SecretProvider {

        private final WipeableSecret secret;
        private int resolveCount;

        CountingProvider(final WipeableSecret secret) {
            this.secret = secret;
        }

        @Override
        public KeyReferenceKind kind() {
            return KeyReferenceKind.UNAVAILABLE;
        }

        @Override
        public KeyAvailability resolve(final String keyReferenceId, final KeyReference reference) {
            resolveCount++;
            return KeyAvailability.available(keyReferenceId, reference, secret);
        }

        int resolveCount() {
            return resolveCount;
        }
    }
}

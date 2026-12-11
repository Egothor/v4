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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Arrays;
import java.util.Map;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenKeySource;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenResolvedSigningKey;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenResolvedSigningKeyResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyDiagnostic;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyStatus;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenVerificationMaterial;
import org.egothor.server.internal.secrets.KeyAvailability;
import org.egothor.server.internal.secrets.KeyAvailabilityStatus;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.SecretLifecycleResult;
import org.egothor.server.internal.secrets.SecretLifecycleStatus;
import org.egothor.server.internal.secrets.SecretProviderException;
import org.egothor.server.internal.secrets.TestInMemorySecretProvider;
import org.egothor.server.internal.secrets.WipeableSecret;
import org.egothor.server.internal.secrets.ZeroEchoSecretProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import zeroecho.core.storage.KeyringPassword;
import zeroecho.core.storage.KeyringStore;

final class DocumentServerTokenSigningKeyServiceTest {

    private static final String PURPOSE = DocumentServerTokenSigningKeyService.KEY_PURPOSE;
    private static final String KEY_ID = "document-token-signing-primary";
    private static final String TEST_KEYRING_PASSWORD = "test-keyring-password";
    private static final byte[] SIGNING_INPUT =
            "eyJalg\":\"EdDSA\"}.eyJsub\":\"subject-a\"}".getBytes(StandardCharsets.UTF_8);

    @TempDir
    private Path temporaryDirectory;

    @Test
    void zeroEchoProviderGeneratedKeyProducesSafeVerificationMaterialAndSigns() throws Exception {
        final DocumentServerTokenSigningKeyService service = service();

        final DocumentServerTokenSigningKeyResult generated = service.generateProviderOwned(PURPOSE, KEY_ID);
        final DocumentServerTokenVerificationMaterial material = generated.verificationMaterial();
        final DocumentServerTokenResolvedSigningKeyResult resolvedResult = service.resolveSigningKey(PURPOSE, KEY_ID);

        assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS, generated.status());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.SUCCESS, generated.diagnostic());
        assertEquals(KEY_ID, generated.keyId());
        assertEquals("zeroecho:<redacted>", generated.privateKeyReference().redactedDisplay());
        assertEquals(KEY_ID, material.keyId());
        assertEquals("EdDSA", material.jwsAlgorithm());
        assertEquals(PURPOSE, material.keyPurpose());
        assertEquals("zeroecho", material.providerId());
        assertEquals(DocumentServerTokenKeySource.PROVIDER_GENERATED, material.source());
        assertTrue(material.publicKeyFingerprint().startsWith("sha256:"));
        assertEquals(material.publicKeyFingerprint(), fingerprint(material.x509SubjectPublicKeyInfo()));
        assertArrayEquals(material.x509SubjectPublicKeyInfo(), material.x509SubjectPublicKeyInfo());
        assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS, resolvedResult.status());
        try (DocumentServerTokenResolvedSigningKey signingKey = resolvedResult.signingKey()) {
            final byte[] detachedSignature = signingKey.sign(SIGNING_INPUT);
            try {
                assertTrue(verify(material.x509SubjectPublicKeyInfo(), SIGNING_INPUT, detachedSignature));
                assertEquals(material.publicKeyFingerprint(),
                        signingKey.verificationMaterial().publicKeyFingerprint());
                assertFalse(signingKey.toString().contains("private key"));
                assertFalse(signingKey.toString().contains("BEGIN"));
            } finally {
                Arrays.fill(detachedSignature, (byte) 0);
            }
        }
    }

    @Test
    void externalInjectionAcceptsOnlyValidEd25519Pair() throws Exception {
        final DocumentServerTokenSigningKeyService service = service();
        final KeyPair keyPair = generateKeyPair();
        final DocumentServerTokenSigningKeyResult imported;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(keyPair.getPrivate().getEncoded())) {
            imported = service.importExternallyInjected(
                    PURPOSE,
                    "document-token-imported",
                    privateMaterial,
                    keyPair.getPublic().getEncoded());
        }

        final DocumentServerTokenResolvedSigningKeyResult resolved =
                service.resolveSigningKey(PURPOSE, "document-token-imported");

        assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS, imported.status());
        assertEquals(DocumentServerTokenKeySource.EXTERNALLY_INJECTED, imported.verificationMaterial().source());
        try (DocumentServerTokenResolvedSigningKey signingKey = resolved.signingKey()) {
            final byte[] signature = signingKey.sign(SIGNING_INPUT);
            try {
                assertTrue(verify(keyPair.getPublic(), SIGNING_INPUT, signature));
            } finally {
                Arrays.fill(signature, (byte) 0);
            }
        }
    }

    @Test
    void externalInjectionRejectsInvalidPrivateOrPublicMaterial() throws Exception {
        final DocumentServerTokenSigningKeyService service = service();
        final KeyPair first = generateKeyPair();
        final KeyPair second = generateKeyPair();
        final DocumentServerTokenSigningKeyResult mismatched;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(first.getPrivate().getEncoded())) {
            mismatched = service.importExternallyInjected(
                    PURPOSE,
                    "document-token-mismatch",
                    privateMaterial,
                    second.getPublic().getEncoded());
        }
        final DocumentServerTokenSigningKeyResult malformed;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(new byte[] {1, 2, 3})) {
            malformed = service.importExternallyInjected(
                    PURPOSE,
                    "document-token-malformed",
                    privateMaterial,
                    first.getPublic().getEncoded());
        }

        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, mismatched.status());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_MATERIAL, mismatched.diagnostic());
        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, malformed.status());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_MATERIAL, malformed.diagnostic());
    }

    @Test
    void providerImportValidatesEd25519PairBeforeStorage() throws Exception {
        final ZeroEchoSecretProvider provider = provider();
        final KeyPair first = generateKeyPair();
        final KeyPair second = generateKeyPair();
        final SecretLifecycleResult mismatched;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(first.getPrivate().getEncoded())) {
            mismatched = provider.importEd25519KeyPair(
                    "provider-mismatch",
                    privateMaterial,
                    second.getPublic().getEncoded());
        }
        final SecretLifecycleResult matching;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(first.getPrivate().getEncoded())) {
            matching = provider.importEd25519KeyPair(
                    "provider-matching",
                    privateMaterial,
                    first.getPublic().getEncoded());
        }

        assertEquals(SecretLifecycleStatus.FAILED, mismatched.status());
        assertEd25519Absent(provider, "provider-mismatch");
        assertEquals(SecretLifecycleStatus.SUCCESS, matching.status());
        assertEd25519Present(provider, "provider-matching");
    }

    @Test
    void providerImportRejectsMalformedAndUnsupportedMaterialBeforeStorage() throws Exception {
        final ZeroEchoSecretProvider provider = provider();
        final KeyPair ed25519 = generateKeyPair();
        final KeyPair rsa = generateRsaKeyPair();
        final SecretLifecycleResult malformedPrivate;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(new byte[] {1, 2, 3})) {
            malformedPrivate = provider.importEd25519KeyPair(
                    "malformed-private",
                    privateMaterial,
                    ed25519.getPublic().getEncoded());
        }
        final SecretLifecycleResult malformedPublic;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(ed25519.getPrivate().getEncoded())) {
            malformedPublic = provider.importEd25519KeyPair(
                    "malformed-public",
                    privateMaterial,
                    new byte[] {4, 5, 6});
        }
        final SecretLifecycleResult unsupportedAlgorithm;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(rsa.getPrivate().getEncoded())) {
            unsupportedAlgorithm = provider.importEd25519KeyPair(
                    "unsupported-algorithm",
                    privateMaterial,
                    rsa.getPublic().getEncoded());
        }

        assertEquals(SecretLifecycleStatus.FAILED, malformedPrivate.status());
        assertEquals(SecretLifecycleStatus.FAILED, malformedPublic.status());
        assertEquals(SecretLifecycleStatus.FAILED, unsupportedAlgorithm.status());
        assertEd25519Absent(provider, "malformed-private");
        assertEd25519Absent(provider, "malformed-public");
        assertEd25519Absent(provider, "unsupported-algorithm");
    }

    @Test
    void providerImportRejectsMismatchWithoutReplacingExistingAlias() throws Exception {
        final ZeroEchoSecretProvider provider = provider();
        final KeyPair original = generateKeyPair();
        final KeyPair replacementPrivate = generateKeyPair();
        final KeyPair replacementPublic = generateKeyPair();
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(original.getPrivate().getEncoded())) {
            assertEquals(SecretLifecycleStatus.SUCCESS, provider.importEd25519KeyPair(
                    "existing-provider-key",
                    privateMaterial,
                    original.getPublic().getEncoded()).status());
        }
        final byte[] originalPublic = provider.resolvePublicKeyMaterial(
                "existing-provider-key",
                KeyReference.parse("zeroecho:existing-provider-key"),
                "Ed25519");

        final SecretLifecycleResult rejected;
        try (WipeableSecret privateMaterial =
                WipeableSecret.copyOf(replacementPrivate.getPrivate().getEncoded())) {
            rejected = provider.importEd25519KeyPair(
                    "existing-provider-key",
                    privateMaterial,
                    replacementPublic.getPublic().getEncoded());
        }

        assertEquals(SecretLifecycleStatus.FAILED, rejected.status());
        assertArrayEquals(originalPublic, provider.resolvePublicKeyMaterial(
                "existing-provider-key",
                KeyReference.parse("zeroecho:existing-provider-key"),
                "Ed25519"));
        assertTrue(signingKeyVerifies(provider, "existing-provider-key", original.getPublic()));
    }

    @Test
    void duplicateGenerateAndImportRejectWithoutReplacingExistingMaterial() throws Exception {
        final DocumentServerTokenSigningKeyService service = service();
        final KeyPair injected = generateKeyPair();
        final DocumentServerTokenSigningKeyResult generated =
                service.generateProviderOwned(PURPOSE, "duplicate-key");
        final DocumentServerTokenVerificationMaterial original = generated.verificationMaterial();

        final DocumentServerTokenSigningKeyResult duplicateGenerate =
                service.generateProviderOwned(PURPOSE, "duplicate-key");
        final DocumentServerTokenSigningKeyResult duplicateImport;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(injected.getPrivate().getEncoded())) {
            duplicateImport = service.importExternallyInjected(
                    PURPOSE,
                    "duplicate-key",
                    privateMaterial,
                    injected.getPublic().getEncoded());
        }
        final DocumentServerTokenResolvedSigningKeyResult resolved =
                service.resolveSigningKey(PURPOSE, "duplicate-key");

        assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS, generated.status());
        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, duplicateGenerate.status());
        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, duplicateImport.status());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.PROVIDER_REJECTED, duplicateGenerate.diagnostic());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.PROVIDER_REJECTED, duplicateImport.diagnostic());
        try (DocumentServerTokenResolvedSigningKey signingKey = resolved.signingKey()) {
            final byte[] signature = signingKey.sign(SIGNING_INPUT);
            try {
                assertTrue(verify(original.x509SubjectPublicKeyInfo(), SIGNING_INPUT, signature));
                assertFalse(verify(injected.getPublic(), SIGNING_INPUT, signature));
            } finally {
                Arrays.fill(signature, (byte) 0);
            }
        }
    }

    @Test
    void partialAndIncompatibleExistingAliasesFailClosedWithoutRepair() throws Exception {
        final Path keyringPath = keyringPath();
        final ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(
                keyringPath, TEST_KEYRING_PASSWORD.toCharArray());
        final DocumentServerTokenSigningKeyService service = new DocumentServerTokenSigningKeyService(provider);
        final KeyPair privateOnly = generateKeyPair();
        final KeyPair publicOnly = generateKeyPair();
        writePrivateOnly(keyringPath, "private-only-key", privateOnly);
        writePublicOnly(keyringPath, "public-only-key", publicOnly);
        try (WipeableSecret aes = WipeableSecret.copyOf(new byte[32])) {
            assertEquals(SecretLifecycleStatus.SUCCESS, provider.importSecret("incompatible-key", "AES-256", aes)
                    .status());
        }
        final KeyPair injected = generateKeyPair();

        final DocumentServerTokenSigningKeyResult privateOnlyGenerate =
                service.generateProviderOwned(PURPOSE, "private-only-key");
        final DocumentServerTokenSigningKeyResult publicOnlyGenerate =
                service.generateProviderOwned(PURPOSE, "public-only-key");
        final DocumentServerTokenSigningKeyResult incompatibleGenerate =
                service.generateProviderOwned(PURPOSE, "incompatible-key");
        final DocumentServerTokenSigningKeyResult privateOnlyImport;
        final DocumentServerTokenSigningKeyResult publicOnlyImport;
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(injected.getPrivate().getEncoded())) {
            privateOnlyImport = service.importExternallyInjected(
                    PURPOSE,
                    "private-only-key",
                    privateMaterial,
                    injected.getPublic().getEncoded());
        }
        try (WipeableSecret privateMaterial = WipeableSecret.copyOf(injected.getPrivate().getEncoded())) {
            publicOnlyImport = service.importExternallyInjected(
                    PURPOSE,
                    "public-only-key",
                    privateMaterial,
                    injected.getPublic().getEncoded());
        }

        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, privateOnlyGenerate.status());
        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, publicOnlyGenerate.status());
        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, incompatibleGenerate.status());
        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, privateOnlyImport.status());
        assertEquals(DocumentServerTokenSigningKeyStatus.FAILED, publicOnlyImport.status());
        assertEd25519PrivatePresent(provider, "private-only-key");
        assertPublicUnavailable(provider, "private-only-key");
        assertPrivateUnavailable(provider, "public-only-key");
        assertArrayEquals(publicOnly.getPublic().getEncoded(), provider.resolvePublicKeyMaterial(
                "public-only-key",
                KeyReference.parse("zeroecho:public-only-key"),
                "Ed25519"));
        try (KeyAvailability availability =
                provider.resolve("incompatible-key", KeyReference.parse("zeroecho:incompatible-key"))) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, availability.status());
        }
    }

    @Test
    void unrelatedPurposeUnsafeKidAndUnsupportedProviderFailClosed() {
        final DocumentServerTokenSigningKeyService zeroEchoService = service();
        final DocumentServerTokenSigningKeyService memoryService =
                new DocumentServerTokenSigningKeyService(new TestInMemorySecretProvider(Map.of()));

        final DocumentServerTokenSigningKeyResult wrongPurpose =
                zeroEchoService.generateProviderOwned("api-key-signing", KEY_ID);
        final DocumentServerTokenSigningKeyResult unsafeKid =
                zeroEchoService.generateProviderOwned(PURPOSE, "../bad");
        final DocumentServerTokenSigningKeyResult unsupported =
                memoryService.generateProviderOwned(PURPOSE, KEY_ID);

        assertEquals(DocumentServerTokenSigningKeyStatus.REJECTED, wrongPurpose.status());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.INVALID_PURPOSE, wrongPurpose.diagnostic());
        assertEquals(DocumentServerTokenSigningKeyStatus.REJECTED, unsafeKid.status());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_ID, unsafeKid.diagnostic());
        assertEquals(DocumentServerTokenSigningKeyStatus.UNAVAILABLE, unsupported.status());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.UNSUPPORTED_PROVIDER, unsupported.diagnostic());
        assertFalse(unsupported.toString().contains("test-provider"));
    }

    @Test
    void kidAliasesRejectPathLikeDotAndWhitespaceValues() {
        final DocumentServerTokenSigningKeyService service = service();
        final String overlong = "a".repeat(65);
        final String[] unsafe = {
                ".",
                "..",
                "...",
                "a..b",
                ".leading",
                "trailing.",
                "a/b",
                "a\\b",
                " leading",
                "trailing ",
                "with space",
                "line\nbreak",
                "tab\tvalue",
                overlong
        };

        for (final String keyId : unsafe) {
            final DocumentServerTokenSigningKeyResult result = service.generateProviderOwned(PURPOSE, keyId);
            assertEquals(DocumentServerTokenSigningKeyStatus.REJECTED, result.status());
            assertEquals(DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_ID, result.diagnostic());
            assertNoSensitiveMaterial(result.toString());
        }
        assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS,
                service.generateProviderOwned(PURPOSE, "safe-key_1").status());
        assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS,
                service.generateProviderOwned(PURPOSE, "document.server.key.1").status());
    }

    @Test
    void missingMaterialAndClosedSigningKeyFailClosedWithoutPrivateMaterialDisclosure() {
        final DocumentServerTokenSigningKeyService service = service();

        final DocumentServerTokenResolvedSigningKeyResult missing =
                service.resolveSigningKey(PURPOSE, "missing-document-token-key");
        final DocumentServerTokenSigningKeyResult generated =
                service.generateProviderOwned(PURPOSE, "close-test-key");
        final DocumentServerTokenResolvedSigningKeyResult resolved =
                service.resolveSigningKey(PURPOSE, "close-test-key");

        assertEquals(DocumentServerTokenSigningKeyStatus.UNAVAILABLE, missing.status());
        assertEquals(DocumentServerTokenSigningKeyDiagnostic.KEY_UNAVAILABLE, missing.diagnostic());
        assertFalse(missing.toString().contains("zeroecho:missing-document-token-key"));
        assertEquals(DocumentServerTokenSigningKeyStatus.SUCCESS, generated.status());
        final DocumentServerTokenResolvedSigningKey signingKey = resolved.signingKey();
        signingKey.close();
        assertThrows(SecretProviderException.class, () -> signingKey.sign(SIGNING_INPUT));
        assertFalse(generated.toString().contains("BEGIN"));
        assertFalse(generated.toString().contains("PRIVATE"));
        assertFalse(generated.safeDiagnostics().toString().contains("BEGIN"));
    }

    @Test
    void wrongPublicVerificationMaterialRejectsSignature() throws Exception {
        final DocumentServerTokenSigningKeyService service = service();
        final KeyPair wrongPair = generateKeyPair();
        final DocumentServerTokenSigningKeyResult generated =
                service.generateProviderOwned(PURPOSE, "wrong-public-test");
        final DocumentServerTokenResolvedSigningKeyResult resolved =
                service.resolveSigningKey(PURPOSE, "wrong-public-test");

        try (DocumentServerTokenResolvedSigningKey signingKey = resolved.signingKey()) {
            final byte[] signature = signingKey.sign(SIGNING_INPUT);
            try {
                assertFalse(verify(wrongPair.getPublic(), SIGNING_INPUT, signature));
                assertFalse(generated.verificationMaterial().toString().contains("PRIVATE"));
            } finally {
                Arrays.fill(signature, (byte) 0);
            }
        }
    }

    private DocumentServerTokenSigningKeyService service() {
        return new DocumentServerTokenSigningKeyService(provider());
    }

    private ZeroEchoSecretProvider provider() {
        return new ZeroEchoSecretProvider(keyringPath(), TEST_KEYRING_PASSWORD.toCharArray());
    }

    private Path keyringPath() {
        return temporaryDirectory.resolve("zeroecho").resolve("document-token-keyring.txt");
    }

    private static KeyPair generateKeyPair() throws Exception {
        final KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
        return generator.generateKeyPair();
    }

    private static KeyPair generateRsaKeyPair() throws Exception {
        final KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        return generator.generateKeyPair();
    }

    private static boolean verify(
            final byte[] publicX509,
            final byte[] input,
            final byte[] detachedSignature) throws Exception {
        final java.security.KeyFactory keyFactory = java.security.KeyFactory.getInstance("Ed25519");
        final PublicKey publicKey =
                keyFactory.generatePublic(new java.security.spec.X509EncodedKeySpec(publicX509));
        return verify(publicKey, input, detachedSignature);
    }

    private static boolean verify(
            final PublicKey publicKey,
            final byte[] input,
            final byte[] detachedSignature) throws Exception {
        final Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(publicKey);
        verifier.update(input);
        return verifier.verify(detachedSignature);
    }

    private static String fingerprint(final byte[] material) throws Exception {
        final java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        final byte[] hash = digest.digest(material);
        final char[] output = new char[hash.length * 2];
        final char[] hex = "0123456789abcdef".toCharArray();
        for (int index = 0; index < hash.length; index++) {
            final int value = hash[index] & 0xff;
            output[index * 2] = hex[value >>> 4];
            output[index * 2 + 1] = hex[value & 0x0f];
        }
        return "sha256:" + new String(output);
    }

    private static void writePrivateOnly(
            final Path keyringPath,
            final String alias,
            final KeyPair keyPair) throws Exception {
        try (KeyringPassword password = new KeyringPassword(TEST_KEYRING_PASSWORD.toCharArray());
                KeyringStore store = KeyringStore.create(keyringPath, password)) {
            store.putPrivate(alias, "Ed25519", keyPair.getPrivate());
        }
    }

    private static void writePublicOnly(
            final Path keyringPath,
            final String alias,
            final KeyPair keyPair) throws Exception {
        try (KeyringPassword password = new KeyringPassword(TEST_KEYRING_PASSWORD.toCharArray());
                KeyringStore store = KeyringStore.open(keyringPath, password)) {
            store.putPublic(alias, "Ed25519", keyPair.getPublic());
        }
    }

    private static void assertEd25519Absent(
            final ZeroEchoSecretProvider provider,
            final String alias) {
        assertPrivateUnavailable(provider, alias);
        assertPublicUnavailable(provider, alias);
    }

    private static void assertEd25519Present(
            final ZeroEchoSecretProvider provider,
            final String alias) {
        assertEd25519PrivatePresent(provider, alias);
        final byte[] publicMaterial = provider.resolvePublicKeyMaterial(
                alias,
                KeyReference.parse("zeroecho:" + alias),
                "Ed25519");
        assertTrue(publicMaterial.length > 0);
        Arrays.fill(publicMaterial, (byte) 0);
    }

    private static void assertEd25519PrivatePresent(
            final ZeroEchoSecretProvider provider,
            final String alias) {
        try (KeyAvailability availability =
                provider.resolvePrivateKeyMaterial(alias, KeyReference.parse("zeroecho:" + alias), "Ed25519")) {
            assertEquals(KeyAvailabilityStatus.AVAILABLE, availability.status());
        }
    }

    private static void assertPrivateUnavailable(
            final ZeroEchoSecretProvider provider,
            final String alias) {
        try (KeyAvailability availability =
                provider.resolvePrivateKeyMaterial(alias, KeyReference.parse("zeroecho:" + alias), "Ed25519")) {
            assertEquals(KeyAvailabilityStatus.UNAVAILABLE, availability.status());
        }
    }

    private static void assertPublicUnavailable(
            final ZeroEchoSecretProvider provider,
            final String alias) {
        assertThrows(SecretProviderException.class,
                () -> provider.resolvePublicKeyMaterial(alias, KeyReference.parse("zeroecho:" + alias), "Ed25519"));
    }

    private static boolean signingKeyVerifies(
            final ZeroEchoSecretProvider provider,
            final String alias,
            final PublicKey publicKey) throws Exception {
        try (KeyAvailability availability =
                provider.resolvePrivateKeyMaterial(alias, KeyReference.parse("zeroecho:" + alias), "Ed25519")) {
            final byte[] privateEncoded = availability.secret().copyBytes();
            try {
                final java.security.KeyFactory keyFactory = java.security.KeyFactory.getInstance("Ed25519");
                final java.security.PrivateKey privateKey =
                        keyFactory.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(privateEncoded));
                final Signature signer = Signature.getInstance("Ed25519");
                signer.initSign(privateKey);
                signer.update(SIGNING_INPUT);
                final byte[] signature = signer.sign();
                try {
                    return verify(publicKey, SIGNING_INPUT, signature);
                } finally {
                    Arrays.fill(signature, (byte) 0);
                }
            } finally {
                Arrays.fill(privateEncoded, (byte) 0);
            }
        }
    }

    private static void assertNoSensitiveMaterial(final String text) {
        assertFalse(text.contains("BEGIN"));
        assertFalse(text.contains("PRIVATE"));
        assertFalse(text.contains("secret"));
        assertFalse(text.contains("tokenValue"));
    }
}

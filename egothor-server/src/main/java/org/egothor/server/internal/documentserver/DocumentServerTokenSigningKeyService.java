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

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.egothor.server.internal.secrets.KeyAvailability;
import org.egothor.server.internal.secrets.KeyAvailabilityStatus;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.SecretLifecycleResult;
import org.egothor.server.internal.secrets.SecretLifecycleStatus;
import org.egothor.server.internal.secrets.SecretProvider;
import org.egothor.server.internal.secrets.SecretProviderException;
import org.egothor.server.internal.secrets.WipeableSecret;
import org.egothor.server.internal.secrets.ZeroEchoSecretProvider;

final class DocumentServerTokenSigningKeyService {

    static final String KEY_PURPOSE = "document-server-token-signing";
    static final String KEY_ALGORITHM = "Ed25519";
    static final String JWS_ALGORITHM = "EdDSA";
    static final String CLAIM_BOUNDARY = "egothor-document-server authorization token signing";

    private static final int MAX_KEY_ID_LENGTH = 64;
    private static final int MAX_SIGNING_INPUT_BYTES = 65_536;
    private static final byte[] SIGNING_PROBE =
            "egothor-document-server-token-signing-key-probe".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final SecretProvider provider;

    DocumentServerTokenSigningKeyService(final SecretProvider provider) {
        this.provider = Objects.requireNonNull(provider, "provider");
    }

    DocumentServerTokenSigningKeyResult generateProviderOwned(
            final String keyPurpose,
            final String keyId) {
        final Request request = validateRequest(keyPurpose, keyId);
        if (request.diagnostic() != DocumentServerTokenSigningKeyDiagnostic.SUCCESS) {
            return request.result(DocumentServerTokenSigningKeyStatus.REJECTED);
        }
        final ZeroEchoSecretProvider zeroEcho = zeroEchoProvider();
        if (zeroEcho == null) {
            return unavailable(request.keyId(), DocumentServerTokenSigningKeyDiagnostic.UNSUPPORTED_PROVIDER);
        }

        final SecretLifecycleResult lifecycle = zeroEcho.generateEd25519KeyPair(request.keyId());
        if (lifecycle.status() != SecretLifecycleStatus.SUCCESS) {
            return failed(request.keyId(), DocumentServerTokenSigningKeyDiagnostic.PROVIDER_REJECTED);
        }
        return materialResult(zeroEcho, request.keyId(), DocumentServerTokenKeySource.PROVIDER_GENERATED);
    }

    DocumentServerTokenSigningKeyResult importExternallyInjected(
            final String keyPurpose,
            final String keyId,
            final WipeableSecret privatePkcs8,
            final byte[] publicX509) {
        final Request request = validateRequest(keyPurpose, keyId);
        if (request.diagnostic() != DocumentServerTokenSigningKeyDiagnostic.SUCCESS) {
            return request.result(DocumentServerTokenSigningKeyStatus.REJECTED);
        }
        final ZeroEchoSecretProvider zeroEcho = zeroEchoProvider();
        if (zeroEcho == null) {
            return unavailable(request.keyId(), DocumentServerTokenSigningKeyDiagnostic.UNSUPPORTED_PROVIDER);
        }

        final byte[] privateCopy;
        final byte[] publicCopy;
        if (privatePkcs8 == null || publicX509 == null) {
            return failed(request.keyId(), DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_MATERIAL);
        }
        try {
            privateCopy = privatePkcs8.copyBytes();
            publicCopy = publicX509.clone();
        } catch (final SecretProviderException exception) {
            return failed(request.keyId(), DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_MATERIAL);
        }
        try {
            validateSigningPair(privateCopy, publicCopy);
            final SecretLifecycleResult lifecycle;
            try (WipeableSecret importSecret = WipeableSecret.copyOf(privateCopy)) {
                lifecycle = zeroEcho.importEd25519KeyPair(request.keyId(), importSecret, publicCopy);
            }
            if (lifecycle.status() != SecretLifecycleStatus.SUCCESS) {
                return failed(request.keyId(), DocumentServerTokenSigningKeyDiagnostic.PROVIDER_REJECTED);
            }
            return materialResult(zeroEcho, request.keyId(), DocumentServerTokenKeySource.EXTERNALLY_INJECTED);
        } catch (final SecretProviderException exception) {
            return failed(request.keyId(), DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_MATERIAL);
        } finally {
            wipe(privateCopy);
            wipe(publicCopy);
        }
    }

    DocumentServerTokenResolvedSigningKeyResult resolveSigningKey(
            final String keyPurpose,
            final String keyId) {
        final Request request = validateRequest(keyPurpose, keyId);
        if (request.diagnostic() != DocumentServerTokenSigningKeyDiagnostic.SUCCESS) {
            return DocumentServerTokenResolvedSigningKeyResult.failed(
                    DocumentServerTokenSigningKeyStatus.REJECTED,
                    request.diagnostic(),
                    safeKeyId(request.keyId()));
        }
        final ZeroEchoSecretProvider zeroEcho = zeroEchoProvider();
        if (zeroEcho == null) {
            return DocumentServerTokenResolvedSigningKeyResult.failed(
                    DocumentServerTokenSigningKeyStatus.UNAVAILABLE,
                    DocumentServerTokenSigningKeyDiagnostic.UNSUPPORTED_PROVIDER,
                    request.keyId());
        }

        final KeyReference reference = keyReference(request.keyId());
        final PrivateKey privateKey;
        try (KeyAvailability availability =
                zeroEcho.resolvePrivateKeyMaterial(request.keyId(), reference, KEY_ALGORITHM)) {
            if (availability.status() != KeyAvailabilityStatus.AVAILABLE) {
                return DocumentServerTokenResolvedSigningKeyResult.failed(
                        DocumentServerTokenSigningKeyStatus.UNAVAILABLE,
                        DocumentServerTokenSigningKeyDiagnostic.KEY_UNAVAILABLE,
                        request.keyId());
            }
            final byte[] privateEncoded = availability.secret().copyBytes();
            try {
                privateKey = privateKey(privateEncoded);
            } catch (final GeneralSecurityException exception) {
                return DocumentServerTokenResolvedSigningKeyResult.failed(
                        DocumentServerTokenSigningKeyStatus.FAILED,
                        DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_MATERIAL,
                        request.keyId());
            } finally {
                wipe(privateEncoded);
            }
        }

        final DocumentServerTokenVerificationMaterial material;
        try {
            material = verificationMaterial(
                    zeroEcho,
                    request.keyId(),
                    DocumentServerTokenKeySource.PROVIDER_RESOLVED);
        } catch (final SecretProviderException exception) {
            return DocumentServerTokenResolvedSigningKeyResult.failed(
                    DocumentServerTokenSigningKeyStatus.UNAVAILABLE,
                    DocumentServerTokenSigningKeyDiagnostic.KEY_UNAVAILABLE,
                    request.keyId());
        }
        return DocumentServerTokenResolvedSigningKeyResult.success(
                request.keyId(),
                new DocumentServerTokenResolvedSigningKey(request.keyId(), privateKey, material));
    }

    DocumentServerTokenPublicVerificationMaterialResult resolveVerificationMaterial(
            final String keyPurpose,
            final String keyId) {
        final Request request = validateRequest(keyPurpose, keyId);
        if (request.diagnostic() != DocumentServerTokenSigningKeyDiagnostic.SUCCESS) {
            return DocumentServerTokenPublicVerificationMaterialResult.failed(
                    DocumentServerTokenSigningKeyStatus.REJECTED,
                    request.diagnostic(),
                    request.keyId());
        }
        final ZeroEchoSecretProvider zeroEcho = zeroEchoProvider();
        if (zeroEcho == null) {
            return DocumentServerTokenPublicVerificationMaterialResult.failed(
                    DocumentServerTokenSigningKeyStatus.UNAVAILABLE,
                    DocumentServerTokenSigningKeyDiagnostic.UNSUPPORTED_PROVIDER,
                    request.keyId());
        }
        try {
            return DocumentServerTokenPublicVerificationMaterialResult.success(
                    request.keyId(),
                    verificationMaterial(zeroEcho, request.keyId(), DocumentServerTokenKeySource.PROVIDER_RESOLVED));
        } catch (final SecretProviderException exception) {
            return DocumentServerTokenPublicVerificationMaterialResult.failed(
                    DocumentServerTokenSigningKeyStatus.UNAVAILABLE,
                    DocumentServerTokenSigningKeyDiagnostic.KEY_UNAVAILABLE,
                    request.keyId());
        }
    }

    private DocumentServerTokenSigningKeyResult materialResult(
            final ZeroEchoSecretProvider zeroEcho,
            final String keyId,
            final DocumentServerTokenKeySource source) {
        try {
            final DocumentServerTokenVerificationMaterial material = verificationMaterial(zeroEcho, keyId, source);
            return new DocumentServerTokenSigningKeyResult(
                    DocumentServerTokenSigningKeyStatus.SUCCESS,
                    DocumentServerTokenSigningKeyDiagnostic.SUCCESS,
                    KEY_PURPOSE,
                    keyId,
                    keyReference(keyId),
                    material,
                    safeDiagnostics(keyId, material));
        } catch (final SecretProviderException exception) {
            return failed(keyId, DocumentServerTokenSigningKeyDiagnostic.KEY_UNAVAILABLE);
        }
    }

    private DocumentServerTokenVerificationMaterial verificationMaterial(
            final ZeroEchoSecretProvider zeroEcho,
            final String keyId,
            final DocumentServerTokenKeySource source) {
        final byte[] publicEncoded = zeroEcho.resolvePublicKeyMaterial(keyId, keyReference(keyId), KEY_ALGORITHM);
        try {
            validatePublicKey(publicEncoded);
            final String fingerprint = fingerprint(publicEncoded);
            return new DocumentServerTokenVerificationMaterial(
                    keyId,
                    JWS_ALGORITHM,
                    KEY_PURPOSE,
                    KeyReferenceKind.ZEROECHO.scheme(),
                    "zeroecho:" + fingerprint,
                    fingerprint,
                    publicEncoded,
                    source,
                    "ACTIVE",
                    CLAIM_BOUNDARY);
        } catch (final GeneralSecurityException exception) {
            throw new SecretProviderException("Public verification material is invalid.", exception);
        } finally {
            wipe(publicEncoded);
        }
    }

    private ZeroEchoSecretProvider zeroEchoProvider() {
        if (provider instanceof ZeroEchoSecretProvider zeroEcho) {
            return zeroEcho;
        }
        return null;
    }

    private static void validateSigningPair(final byte[] privatePkcs8, final byte[] publicX509) {
        try {
            final PrivateKey privateKey = privateKey(privatePkcs8);
            final PublicKey publicKey = publicKey(publicX509);
            final byte[] signature = sign(privateKey, SIGNING_PROBE);
            try {
                if (!verify(publicKey, SIGNING_PROBE, signature)) {
                    throw new SecretProviderException("Document-server signing key pair is inconsistent.");
                }
            } finally {
                wipe(signature);
            }
        } catch (final GeneralSecurityException exception) {
            throw new SecretProviderException("Document-server signing key material is invalid.", exception);
        }
    }

    private static void validatePublicKey(final byte[] publicX509) throws GeneralSecurityException {
        publicKey(publicX509);
    }

    private static PrivateKey privateKey(final byte[] privatePkcs8)
            throws NoSuchAlgorithmException, InvalidKeySpecException {
        return KeyFactory.getInstance(KEY_ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(privatePkcs8));
    }

    private static PublicKey publicKey(final byte[] publicX509)
            throws NoSuchAlgorithmException, InvalidKeySpecException {
        return KeyFactory.getInstance(KEY_ALGORITHM).generatePublic(new X509EncodedKeySpec(publicX509));
    }

    private static byte[] sign(final PrivateKey privateKey, final byte[] input) throws GeneralSecurityException {
        final Signature signature = Signature.getInstance(KEY_ALGORITHM);
        signature.initSign(privateKey);
        signature.update(input);
        return signature.sign();
    }

    private static boolean verify(
            final PublicKey publicKey,
            final byte[] input,
            final byte[] detachedSignature) throws GeneralSecurityException {
        final Signature signature = Signature.getInstance(KEY_ALGORITHM);
        signature.initVerify(publicKey);
        signature.update(input);
        return signature.verify(detachedSignature);
    }

    private static Request validateRequest(final String keyPurpose, final String keyId) {
        final String checkedKeyId;
        try {
            checkedKeyId = requireKeyId(keyId);
        } catch (final SecretProviderException exception) {
            return new Request("invalid", DocumentServerTokenSigningKeyDiagnostic.INVALID_KEY_ID);
        }
        final String checkedPurpose;
        if (keyPurpose == null) {
            return new Request(checkedKeyId, DocumentServerTokenSigningKeyDiagnostic.INVALID_PURPOSE);
        }
        try {
            checkedPurpose = requireText(keyPurpose, "keyPurpose", MAX_KEY_ID_LENGTH);
        } catch (final SecretProviderException exception) {
            return new Request(checkedKeyId, DocumentServerTokenSigningKeyDiagnostic.INVALID_PURPOSE);
        }
        if (!KEY_PURPOSE.equals(checkedPurpose)) {
            return new Request(checkedKeyId, DocumentServerTokenSigningKeyDiagnostic.INVALID_PURPOSE);
        }
        return new Request(checkedKeyId, DocumentServerTokenSigningKeyDiagnostic.SUCCESS);
    }

    private static String requireKeyId(final String value) {
        return ZeroEchoSecretProvider.requireSafeProviderKeyAlias(value);
    }

    private static String requireText(final String value, final String fieldName, final int maxLength) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty() || text.length() > maxLength) {
            throw new SecretProviderException(fieldName + " is invalid.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new SecretProviderException(fieldName + " is invalid.");
            }
        }
        return text;
    }

    private static KeyReference keyReference(final String keyId) {
        return KeyReference.parse(KeyReferenceKind.ZEROECHO.scheme() + ':' + keyId);
    }

    private static String fingerprint(final byte[] material) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return "sha256:" + hex(digest.digest(material));
        } catch (final NoSuchAlgorithmException exception) {
            throw new SecretProviderException("SHA-256 is unavailable.", exception);
        }
    }

    private static String hex(final byte[] bytes) {
        final char[] output = new char[bytes.length * 2];
        for (int index = 0; index < bytes.length; index++) {
            final int value = bytes[index] & 0xff;
            output[index * 2] = HEX[value >>> 4];
            output[index * 2 + 1] = HEX[value & 0x0f];
        }
        return new String(output);
    }

    private static Map<String, String> safeDiagnostics(
            final String keyId,
            final DocumentServerTokenVerificationMaterial material) {
        final LinkedHashMap<String, String> diagnostics = new LinkedHashMap<>();
        diagnostics.put("keyPurpose", KEY_PURPOSE);
        diagnostics.put("keyId", keyId);
        diagnostics.put("algorithm", JWS_ALGORITHM);
        diagnostics.put("providerId", material.providerId());
        diagnostics.put("publicKeyFingerprint", material.publicKeyFingerprint());
        diagnostics.put("status", material.keyStatus());
        return Map.copyOf(diagnostics);
    }

    private static DocumentServerTokenSigningKeyResult unavailable(
            final String keyId,
            final DocumentServerTokenSigningKeyDiagnostic diagnostic) {
        return new DocumentServerTokenSigningKeyResult(
                DocumentServerTokenSigningKeyStatus.UNAVAILABLE,
                diagnostic,
                KEY_PURPOSE,
                safeKeyId(keyId),
                null,
                null,
                Map.of("keyPurpose", KEY_PURPOSE, "status", "UNAVAILABLE"));
    }

    private static DocumentServerTokenSigningKeyResult failed(
            final String keyId,
            final DocumentServerTokenSigningKeyDiagnostic diagnostic) {
        return new DocumentServerTokenSigningKeyResult(
                DocumentServerTokenSigningKeyStatus.FAILED,
                diagnostic,
                KEY_PURPOSE,
                safeKeyId(keyId),
                null,
                null,
                Map.of("keyPurpose", KEY_PURPOSE, "status", "FAILED"));
    }

    private static String safeKeyId(final String keyId) {
        if (keyId == null || keyId.isBlank()) {
            return "invalid";
        }
        if (keyId.length() > MAX_KEY_ID_LENGTH) {
            return "invalid";
        }
        return keyId;
    }

    private static void wipe(final byte[] material) {
        if (material != null) {
            Arrays.fill(material, (byte) 0);
        }
    }

    private record Request(String keyId, DocumentServerTokenSigningKeyDiagnostic diagnostic) {

        private DocumentServerTokenSigningKeyResult result(final DocumentServerTokenSigningKeyStatus status) {
            return new DocumentServerTokenSigningKeyResult(
                    status,
                    diagnostic,
                    KEY_PURPOSE,
                    safeKeyId(keyId),
                    null,
                    null,
                    Map.of("keyPurpose", KEY_PURPOSE, "status", status.name()));
        }
    }

    enum DocumentServerTokenSigningKeyStatus {
        SUCCESS,
        REJECTED,
        UNAVAILABLE,
        FAILED
    }

    enum DocumentServerTokenSigningKeyDiagnostic {
        SUCCESS,
        INVALID_PURPOSE,
        INVALID_KEY_ID,
        UNSUPPORTED_PROVIDER,
        PROVIDER_REJECTED,
        KEY_UNAVAILABLE,
        INVALID_KEY_MATERIAL
    }

    enum DocumentServerTokenKeySource {
        PROVIDER_GENERATED,
        EXTERNALLY_INJECTED,
        PROVIDER_RESOLVED
    }

    record DocumentServerTokenSigningKeyResult(
            DocumentServerTokenSigningKeyStatus status,
            DocumentServerTokenSigningKeyDiagnostic diagnostic,
            String keyPurpose,
            String keyId,
            KeyReference privateKeyReference,
            DocumentServerTokenVerificationMaterial verificationMaterial,
            Map<String, String> safeDiagnostics) {

        DocumentServerTokenSigningKeyResult {
            status = Objects.requireNonNull(status, "status");
            diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
            keyPurpose = requireText(keyPurpose, "keyPurpose", MAX_KEY_ID_LENGTH);
            keyId = safeKeyId(keyId);
            safeDiagnostics = Map.copyOf(Objects.requireNonNull(safeDiagnostics, "safeDiagnostics"));
        }

        @Override
        public String toString() {
            final String reference = privateKeyReference == null
                    ? "absent"
                    : privateKeyReference.redactedDisplay();
            return "DocumentServerTokenSigningKeyResult[status=" + status
                    + ",diagnostic=" + diagnostic
                    + ",keyPurpose=" + keyPurpose
                    + ",keyId=" + keyId
                    + ",privateKeyReference=" + reference + ']';
        }
    }

    static final class DocumentServerTokenVerificationMaterial {

        private final String keyId;
        private final String jwsAlgorithm;
        private final String keyPurpose;
        private final String providerId;
        private final String providerFingerprint;
        private final String publicKeyFingerprint;
        private final byte[] x509SubjectPublicKeyInfo;
        private final DocumentServerTokenKeySource source;
        private final String keyStatus;
        private final String claimBoundary;

        DocumentServerTokenVerificationMaterial(
                final String keyId,
                final String jwsAlgorithm,
                final String keyPurpose,
                final String providerId,
                final String providerFingerprint,
                final String publicKeyFingerprint,
                final byte[] x509SubjectPublicKeyInfo,
                final DocumentServerTokenKeySource source,
                final String keyStatus,
                final String claimBoundary) {
            this.keyId = requireKeyId(keyId);
            this.jwsAlgorithm = requireText(jwsAlgorithm, "jwsAlgorithm", MAX_KEY_ID_LENGTH);
            this.keyPurpose = requireText(keyPurpose, "keyPurpose", MAX_KEY_ID_LENGTH);
            this.providerId = requireText(providerId, "providerId", MAX_KEY_ID_LENGTH);
            this.providerFingerprint = requireText(providerFingerprint, "providerFingerprint", 96);
            this.publicKeyFingerprint = requireText(publicKeyFingerprint, "publicKeyFingerprint", 96);
            this.x509SubjectPublicKeyInfo =
                    Objects.requireNonNull(x509SubjectPublicKeyInfo, "x509SubjectPublicKeyInfo").clone();
            this.source = Objects.requireNonNull(source, "source");
            this.keyStatus = requireText(keyStatus, "keyStatus", 32);
            this.claimBoundary = requireText(claimBoundary, "claimBoundary", 128);
        }

        String keyId() {
            return keyId;
        }

        String jwsAlgorithm() {
            return jwsAlgorithm;
        }

        String keyPurpose() {
            return keyPurpose;
        }

        String providerId() {
            return providerId;
        }

        String providerFingerprint() {
            return providerFingerprint;
        }

        String publicKeyFingerprint() {
            return publicKeyFingerprint;
        }

        byte[] x509SubjectPublicKeyInfo() {
            return x509SubjectPublicKeyInfo.clone();
        }

        DocumentServerTokenKeySource source() {
            return source;
        }

        String keyStatus() {
            return keyStatus;
        }

        String claimBoundary() {
            return claimBoundary;
        }

        @Override
        public String toString() {
            return "DocumentServerTokenVerificationMaterial[keyId=" + keyId
                    + ",jwsAlgorithm=" + jwsAlgorithm
                    + ",keyPurpose=" + keyPurpose
                    + ",providerId=" + providerId
                    + ",publicKeyFingerprint=" + publicKeyFingerprint
                    + ",source=" + source
                    + ",keyStatus=" + keyStatus + ']';
        }
    }

    record DocumentServerTokenResolvedSigningKeyResult(
            DocumentServerTokenSigningKeyStatus status,
            DocumentServerTokenSigningKeyDiagnostic diagnostic,
            String keyId,
            DocumentServerTokenResolvedSigningKey signingKey) {

        DocumentServerTokenResolvedSigningKeyResult {
            status = Objects.requireNonNull(status, "status");
            diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
            keyId = safeKeyId(keyId);
        }

        static DocumentServerTokenResolvedSigningKeyResult success(
                final String keyId,
                final DocumentServerTokenResolvedSigningKey signingKey) {
            return new DocumentServerTokenResolvedSigningKeyResult(
                    DocumentServerTokenSigningKeyStatus.SUCCESS,
                    DocumentServerTokenSigningKeyDiagnostic.SUCCESS,
                    keyId,
                    signingKey);
        }

        static DocumentServerTokenResolvedSigningKeyResult failed(
                final DocumentServerTokenSigningKeyStatus status,
                final DocumentServerTokenSigningKeyDiagnostic diagnostic,
                final String keyId) {
            return new DocumentServerTokenResolvedSigningKeyResult(status, diagnostic, keyId, null);
        }

        @Override
        public String toString() {
            return "DocumentServerTokenResolvedSigningKeyResult[status=" + status
                    + ",diagnostic=" + diagnostic
                    + ",keyId=" + keyId + ']';
        }
    }

    record DocumentServerTokenPublicVerificationMaterialResult(
            DocumentServerTokenSigningKeyStatus status,
            DocumentServerTokenSigningKeyDiagnostic diagnostic,
            String keyId,
            DocumentServerTokenVerificationMaterial verificationMaterial) {

        DocumentServerTokenPublicVerificationMaterialResult {
            status = Objects.requireNonNull(status, "status");
            diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
            keyId = safeKeyId(keyId);
        }

        static DocumentServerTokenPublicVerificationMaterialResult success(
                final String keyId,
                final DocumentServerTokenVerificationMaterial verificationMaterial) {
            return new DocumentServerTokenPublicVerificationMaterialResult(
                    DocumentServerTokenSigningKeyStatus.SUCCESS,
                    DocumentServerTokenSigningKeyDiagnostic.SUCCESS,
                    keyId,
                    Objects.requireNonNull(verificationMaterial, "verificationMaterial"));
        }

        static DocumentServerTokenPublicVerificationMaterialResult failed(
                final DocumentServerTokenSigningKeyStatus status,
                final DocumentServerTokenSigningKeyDiagnostic diagnostic,
                final String keyId) {
            return new DocumentServerTokenPublicVerificationMaterialResult(status, diagnostic, keyId, null);
        }
    }

    static final class DocumentServerTokenResolvedSigningKey implements AutoCloseable {

        private final String keyId;
        private final PrivateKey privateKey;
        private final DocumentServerTokenVerificationMaterial verificationMaterial;
        private boolean closed;

        DocumentServerTokenResolvedSigningKey(
                final String keyId,
                final PrivateKey privateKey,
                final DocumentServerTokenVerificationMaterial verificationMaterial) {
            this.keyId = requireKeyId(keyId);
            this.privateKey = Objects.requireNonNull(privateKey, "privateKey");
            this.verificationMaterial = Objects.requireNonNull(verificationMaterial, "verificationMaterial");
        }

        byte[] sign(final byte[] signingInput) {
            if (closed) {
                throw new SecretProviderException("Document-server signing key is closed.");
            }
            final byte[] input = Objects.requireNonNull(signingInput, "signingInput").clone();
            if (input.length == 0 || input.length > MAX_SIGNING_INPUT_BYTES) {
                throw new SecretProviderException("Document-server signing input is invalid.");
            }
            try {
                return DocumentServerTokenSigningKeyService.sign(privateKey, input);
            } catch (final GeneralSecurityException exception) {
                throw new SecretProviderException("Document-server signing failed.", exception);
            } finally {
                wipe(input);
            }
        }

        DocumentServerTokenVerificationMaterial verificationMaterial() {
            return verificationMaterial;
        }

        @Override
        public void close() {
            closed = true;
        }

        @Override
        public String toString() {
            return "DocumentServerTokenResolvedSigningKey[keyId=" + keyId
                    + ",verificationFingerprint=" + verificationMaterial.publicKeyFingerprint()
                    + ",privateKey=redacted]";
        }
    }
}
